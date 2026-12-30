package io.github.spaghettotech.polpo;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.PorterDuff;
import android.graphics.SurfaceTexture;
import android.opengl.GLES20;
import android.opengl.GLUtils;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import android.view.Choreographer;
import android.view.TextureView;

/**
 * Blurred animated scene used as the wallpaper layer while the background
 * blur is on (1.18.7).
 *
 * <p>Everything runs on this view's own render thread, paced by that
 * thread's Choreographer: the scene is drawn small by its own renderer
 * (procedural, time-based), uploaded as a texture and blurred and stretched
 * by {@link GlBlurPipeline} on the GPU, then presented. The picture on screen
 * is always the newest scene frame (no cross-fade, no worker queue), and the
 * UI thread does no work for it, so drags and scrolls cannot delay it.
 */
public class GpuBlurSceneView extends TextureView implements TextureView.SurfaceTextureListener {

    private static final String TAG = "PolpoSceneGl";

    private final Context appCtx;
    private HandlerThread thread;
    private Handler gl;
    private final Handler main = new Handler(Looper.getMainLooper());

    // UI thread copies the scene settings into `staging`; the render thread
    // copies them over under the lock before drawing.
    private final Object configLock = new Object();
    private DynamicWallpaperRenderer staging;
    private boolean configDirty;

    private volatile float sigma;      // screen pixels
    private volatile int downscale = 4; // scene drawn at 1/downscale
    private volatile boolean running;
    private volatile boolean hasFrame;
    private SurfaceTexture surfaceTexture;
    private int surfW, surfH;

    // Render thread only.
    private GlBlurPipeline pipe;
    private GlBlurPipeline.Egl egl;
    private DynamicWallpaperRenderer scene;
    private Bitmap sceneBmp;
    private Canvas sceneCanvas;
    private int sceneTex;
    private int texW, texH;
    private long lastFrameNs;
    private float costEmaMs = 8f;
    private boolean frameCallbackPosted;
    private boolean glOk;

    /** Called on the UI thread after the first frame is on screen. */
    public interface FirstFrameListener {
        void onFirstFrame();
    }

    private FirstFrameListener firstFrameListener;

    public GpuBlurSceneView(Context context) {
        super(context);
        appCtx = context.getApplicationContext();
        setOpaque(true);
        setSurfaceTextureListener(this);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        setClickable(false);
        setFocusable(false);
    }

    public void setFirstFrameListener(FirstFrameListener l) {
        firstFrameListener = l;
    }

    public boolean hasFrame() {
        return hasFrame && !GlVideoBlurRenderer.sFailed;
    }

    /** UI thread: copies the scene settings for the next frames. */
    public void setScene(DynamicWallpaperRenderer source, float sigmaPx, int div) {
        if (source == null)
            return;
        synchronized (configLock) {
            if (staging == null)
                staging = new DynamicWallpaperRenderer(appCtx);
            staging.copyConfigFrom(source);
            configDirty = true;
        }
        sigma = sigmaPx;
        downscale = Math.max(2, Math.min(10, div));
    }

    /** UI thread: start / stop drawing (launcher in front and blur on). */
    public void setRunning(boolean value) {
        if (running == value)
            return;
        running = value;
        if (value) {
            boolean fresh = thread == null;
            startThread();
            final SurfaceTexture st = surfaceTexture;
            if (fresh && st != null && isAvailable())
                gl.post(() -> attach(st));
        }
        if (gl != null)
            gl.post(this::scheduleFrame);
    }

    private long lastUpdateMs = 0L, healedMs = 0L;

    /**
     * Called about once a second while the home is on the display. A frame
     * that was never taken over blocks the render thread for good, and a lost
     * GL context never comes back: first a new draw, then a new renderer.
     */
    public void heal() {
        long now = SystemClock.uptimeMillis();
        if (!running || !isShown() || getWindowVisibility() != VISIBLE || !isAvailable()) {
            lastUpdateMs = now;
            return;
        }
        long still = now - lastUpdateMs;
        if (still < 700L)
            return;
        invalidate();
        final Handler h = gl;
        if (h != null)
            h.post(() -> {
                Choreographer.getInstance().removeFrameCallback(frameCallback);
                frameCallbackPosted = false;
                scheduleFrame();
            });
        if (still > 2_500L && now - healedMs > 5_000L) {
            healedMs = now;
            Log.w(TAG, "scene stood still: new renderer");
            // The last frame stays on the display meanwhile.
            boolean had = hasFrame;
            releaseAll();
            hasFrame = had;
            synchronized (configLock) {
                configDirty = staging != null;
            }
            setRunning(true);
        }
    }

    // ── SurfaceTextureListener (UI thread) ──────────────────────────────────

    @Override
    public void onSurfaceTextureAvailable(SurfaceTexture st, int w, int h) {
        surfaceTexture = st;
        surfW = w;
        surfH = h;
        startThread();
        final SurfaceTexture s = st;
        gl.post(() -> attach(s));
    }

    @Override
    public void onSurfaceTextureSizeChanged(SurfaceTexture st, int w, int h) {
        surfW = w;
        surfH = h;
    }

    @Override
    public boolean onSurfaceTextureDestroyed(SurfaceTexture st) {
        hasFrame = false;
        surfaceTexture = null;
        if (gl != null) {
            final java.util.concurrent.CountDownLatch latch = new java.util.concurrent.CountDownLatch(1);
            gl.post(() -> {
                try {
                    if (egl != null)
                        egl.destroyWindow();
                } finally {
                    latch.countDown();
                }
            });
            try {
                latch.await(300, java.util.concurrent.TimeUnit.MILLISECONDS);
            } catch (InterruptedException ignored) {
            }
        }
        return true;
    }

    @Override
    public void onSurfaceTextureUpdated(SurfaceTexture st) {
        lastUpdateMs = SystemClock.uptimeMillis();
        if (!hasFrame) {
            hasFrame = true;
            if (firstFrameListener != null)
                firstFrameListener.onFirstFrame();
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        releaseAll();
    }

    /** Stops the render thread and frees GL resources. */
    public void releaseAll() {
        running = false;
        hasFrame = false;
        HandlerThread t = thread;
        Handler h = gl;
        thread = null;
        gl = null;
        if (h != null) {
            h.removeCallbacksAndMessages(null);
            final java.util.concurrent.CountDownLatch latch = new java.util.concurrent.CountDownLatch(1);
            h.post(() -> {
                try {
                    Choreographer.getInstance().removeFrameCallback(frameCallback);
                } catch (Throwable ignored) {
                }
                frameCallbackPosted = false;
                try {
                    teardownGl();
                } finally {
                    latch.countDown();
                }
            });
            try {
                latch.await(300, java.util.concurrent.TimeUnit.MILLISECONDS);
            } catch (InterruptedException ignored) {
            }
            t.quitSafely();
        }
    }

    // ── Render thread ───────────────────────────────────────────────────────

    private void startThread() {
        if (thread != null)
            return;
        thread = new HandlerThread("polpo-scenegl", android.os.Process.THREAD_PRIORITY_DISPLAY);
        thread.start();
        gl = new Handler(thread.getLooper());
    }

    private void attach(SurfaceTexture st) {
        if (GlVideoBlurRenderer.sFailed)
            return;
        try {
            if (egl == null) {
                egl = new GlBlurPipeline.Egl();
                pipe = new GlBlurPipeline();
                glOk = egl.init() && pipe.init();
                if (!glOk) {
                    GlVideoBlurRenderer.sFailed = true;
                    teardownGl();
                    return;
                }
            }
            egl.destroyWindow();
            egl.createWindow(st);
        } catch (Throwable t) {
            Log.w(TAG, "attach failed", t);
            GlVideoBlurRenderer.sFailed = true;
            teardownGl();
            return;
        }
        scheduleFrame();
    }

    private final Choreographer.FrameCallback frameCallback = new Choreographer.FrameCallback() {
        @Override
        public void doFrame(long frameTimeNanos) {
            frameCallbackPosted = false;
            if (!running || egl == null || !glOk)
                return;
            // 1.18.9: a blurred background needs no more than ~30 fps. Every
            // new frame of this TextureView makes the whole launcher window
            // recomposite, so on 90/120 Hz screens running it every vsync
            // took GPU time from scrolling, drags and Glass. Slower phones
            // still drop to ~22 fps (motion is time-based either way).
            long minGapNs = costEmaMs < 14f ? 30_000_000L : 45_000_000L;
            if (lastFrameNs == 0L || frameTimeNanos - lastFrameNs >= minGapNs - 2_000_000L) {
                lastFrameNs = frameTimeNanos;
                long t0 = SystemClock.uptimeMillis();
                renderFrame();
                costEmaMs = costEmaMs * 0.85f + (SystemClock.uptimeMillis() - t0) * 0.15f;
            }
            scheduleFrame();
        }
    };

    private void scheduleFrame() {
        if (!running || frameCallbackPosted || egl == null || !glOk)
            return;
        frameCallbackPosted = true;
        // Sleep through the refreshes that would be skipped anyway (three out
        // of four at 120 Hz) instead of waking this thread on each of them.
        long gapMs = costEmaMs < 14f ? 30L : 45L;
        long since = lastFrameNs == 0L ? gapMs : (System.nanoTime() - lastFrameNs) / 1_000_000L;
        long wait = Math.max(0L, gapMs - since - 9L);
        Choreographer.getInstance().postFrameCallbackDelayed(frameCallback, wait);
    }

    private void renderFrame() {
        if (egl.window == android.opengl.EGL14.EGL_NO_SURFACE) {
            SurfaceTexture st = surfaceTexture;
            if (st == null || !egl.createWindow(st))
                return;
        }
        if (!egl.makeWindowCurrent()) {
            egl.destroyWindow();
            return;
        }
        int ow = egl.windowWidth();
        int oh = egl.windowHeight();
        if (ow <= 0 || oh <= 0)
            return;
        synchronized (configLock) {
            if (configDirty && staging != null) {
                if (scene == null)
                    scene = new DynamicWallpaperRenderer(appCtx);
                scene.copyConfigFrom(staging);
                configDirty = false;
            }
        }
        if (scene == null)
            return;
        int div = downscale;
        int bw = Math.max(8, ow / div);
        int bh = Math.max(8, oh / div);
        if (sceneBmp == null || sceneBmp.getWidth() != bw || sceneBmp.getHeight() != bh) {
            sceneBmp = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888);
            sceneCanvas = new Canvas(sceneBmp);
        }
        Canvas c = sceneCanvas;
        c.drawColor(Color.BLACK, PorterDuff.Mode.SRC);
        int sc = c.save();
        c.scale(bw / (float) ow, bh / (float) oh);
        c.clipRect(0, 0, ow, oh);
        try {
            scene.draw(c, ow, oh, System.currentTimeMillis());
        } catch (Throwable ignored) {
        }
        c.restoreToCount(sc);
        if (sceneTex == 0) {
            int[] t = new int[1];
            GLES20.glGenTextures(1, t, 0);
            sceneTex = t[0];
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, sceneTex);
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR);
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR);
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE);
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE);
            texW = texH = 0;
        }
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, sceneTex);
        if (texW != bw || texH != bh) {
            GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, sceneBmp, 0);
            texW = bw;
            texH = bh;
        } else {
            GLUtils.texSubImage2D(GLES20.GL_TEXTURE_2D, 0, 0, 0, sceneBmp);
        }
        // The pyramid starts at the small scene: sigma in its pixels.
        pipe.configure(bw, bh, sigma * bw / (float) Math.max(1, getWidthSafe(ow)));
        pipe.render(GlBlurPipeline.SRC_2D, sceneTex, pipe.flipYMatrix(), ow, oh);
        if (!egl.swap())
            egl.destroyWindow();
    }

    private int getWidthSafe(int fallback) {
        int w = surfW;
        return w > 0 ? w : fallback;
    }

    private void teardownGl() {
        try {
            if (egl != null) {
                egl.makePbufferCurrent();
                if (pipe != null)
                    pipe.release();
                if (sceneTex != 0)
                    GLES20.glDeleteTextures(1, new int[] { sceneTex }, 0);
                egl.release();
            }
        } catch (Throwable ignored) {
        }
        sceneTex = 0;
        egl = null;
        pipe = null;
        glOk = false;
        sceneBmp = null;
        sceneCanvas = null;
    }
}
