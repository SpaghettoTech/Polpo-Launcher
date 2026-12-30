package io.github.spaghettotech.polpo;

import android.graphics.Bitmap;
import android.graphics.SurfaceTexture;
import android.opengl.GLES11Ext;
import android.opengl.GLES20;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import android.view.Surface;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * Video wallpaper with the background blur done on the GPU (1.18.7).
 *
 * <p>The decoder writes into an input {@link SurfaceTexture} owned by this
 * renderer (an external OES texture on its own GL thread). For every decoded
 * frame the GL thread runs {@link GlBlurPipeline} and presents the blurred
 * picture into the wallpaper TextureView's own SurfaceTexture. Nothing runs
 * on the UI thread and nothing is read back, so a drag or a scroll can no
 * longer delay or slow the wallpaper. The Glass backdrop over the video gets
 * a tiny unblurred copy (about 1/8 of the screen) read back on this thread,
 * only while glass surfaces ask for it.
 */
final class GlVideoBlurRenderer implements SurfaceTexture.OnFrameAvailableListener {

    private static final String TAG = "PolpoVideoGl";

    /** Set after a GL setup failure: the caller falls back to the CPU path. */
    static volatile boolean sFailed;

    interface Callback {
        /** Main thread: the decoder may now render into {@code input}. */
        void onInputSurface(GlVideoBlurRenderer r, Surface input);

        /** Main thread: GL is not usable on this device. */
        void onGlFailed(GlVideoBlurRenderer r);
    }

    private final SurfaceTexture output;
    private final Callback callback;
    private final HandlerThread thread;
    private final Handler gl;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final GlBlurPipeline pipe = new GlBlurPipeline();
    private final GlBlurPipeline.Egl egl = new GlBlurPipeline.Egl();
    private final float[] texM = new float[16];

    private volatile float sigma;
    private volatile boolean released;
    private volatile int viewW, viewH, videoW, videoH;
    private int oesTex;
    private SurfaceTexture input;
    private Surface inputSurface;
    private boolean haveFrame;
    private int windowRetries, takeRetries;

    // Glass readback (GL thread writes, UI thread reads under the lock).
    private final Object glassLock = new Object();
    private volatile long glassWantedAt;
    private volatile int glassW, glassH;
    private ByteBuffer glassRgba, glassFlip;
    private Bitmap glassBmp;
    private boolean glassFresh;
    private long glassReadAt; // GL thread

    GlVideoBlurRenderer(SurfaceTexture output, int viewW, int viewH, float sigma, Callback cb) {
        this.output = output;
        this.callback = cb;
        this.viewW = viewW;
        this.viewH = viewH;
        this.sigma = sigma;
        thread = new HandlerThread("polpo-videogl", android.os.Process.THREAD_PRIORITY_DISPLAY);
        thread.start();
        gl = new Handler(thread.getLooper());
        gl.post(this::setup);
    }

    SurfaceTexture output() {
        return output;
    }

    void setSigma(float s) {
        if (Math.abs(s - sigma) < 0.01f)
            return;
        sigma = s;
        gl.post(this::redraw);
    }

    void setViewSize(int w, int h) {
        if (w == viewW && h == viewH)
            return;
        viewW = w;
        viewH = h;
        gl.post(this::redraw);
    }

    /** Frames are never presented larger than the video itself. */
    void setVideoSize(int w, int h) {
        if (w <= 0 || h <= 0 || w == videoW && h == videoH)
            return;
        videoW = w;
        videoH = h;
        gl.post(this::redraw);
    }

    /** The queue of the output takes the size with the next frame. */
    private void fitOutput(int ow, int oh) {
        int w = viewW, h = viewH, vw = videoW;
        if (w <= 0 || h <= 0 || vw <= 0)
            return;
        float k = Math.min(1f, vw / (float) w);
        w = Math.max(16, Math.round(w * k));
        h = Math.max(16, Math.round(h * k));
        if (w != ow || h != oh)
            output.setDefaultBufferSize(w, h);
    }

    // ── GL thread ───────────────────────────────────────────────────────────

    private void setup() {
        if (released)
            return;
        boolean ok = false;
        try {
            ok = egl.init() && pipe.init();
            if (ok) {
                int[] t = new int[1];
                GLES20.glGenTextures(1, t, 0);
                oesTex = t[0];
                GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, oesTex);
                GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MIN_FILTER,
                        GLES20.GL_LINEAR);
                GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MAG_FILTER,
                        GLES20.GL_LINEAR);
                GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_S,
                        GLES20.GL_CLAMP_TO_EDGE);
                GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_T,
                        GLES20.GL_CLAMP_TO_EDGE);
                input = new SurfaceTexture(oesTex);
                input.setOnFrameAvailableListener(this, gl);
                inputSurface = new Surface(input);
            }
        } catch (Throwable t) {
            Log.w(TAG, "setup failed", t);
            ok = false;
        }
        if (!ok) {
            sFailed = true;
            teardownGl();
            main.post(() -> {
                if (!released)
                    callback.onGlFailed(this);
            });
            return;
        }
        tryWindow();
        final Surface s = inputSurface;
        main.post(() -> {
            if (!released)
                callback.onInputSurface(this, s);
        });
    }

    /** The output may still be held by the previous producer: retry for a while. */
    private boolean tryWindow() {
        if (released)
            return false;
        if (egl.createWindow(output)) {
            windowRetries = 0;
            return true;
        }
        if (windowRetries++ < 60)
            gl.postDelayed(this::redraw, 50);
        return false;
    }

    @Override
    public void onFrameAvailable(SurfaceTexture st) {
        if (released || st != input)
            return;
        try {
            egl.makePbufferCurrent();
            input.updateTexImage();
            input.getTransformMatrix(texM);
            haveFrame = true;
            takeRetries = 0;
        } catch (Throwable t) {
            // The picture stays in the queue: once that is full the decoder
            // waits and no other call would come. Try again.
            if (takeRetries++ < 40)
                gl.postDelayed(() -> onFrameAvailable(st), 100);
            return;
        }
        draw();
    }

    private void redraw() {
        if (released || !haveFrame) {
            if (!released && egl.window == android.opengl.EGL14.EGL_NO_SURFACE)
                tryWindow();
            return;
        }
        draw();
    }

    private void draw() {
        if (released)
            return;
        if (!tryWindow())
            return;
        if (!egl.makeWindowCurrent()) {
            egl.destroyWindow();
            if (windowRetries++ < 60)
                gl.postDelayed(this::redraw, 50);
            return;
        }
        int ow = egl.windowWidth();
        int oh = egl.windowHeight();
        if (ow <= 0 || oh <= 0)
            return;
        // Pyramid base = the output buffer; sigma is in view pixels.
        fitOutput(ow, oh);
        float s = sigma;
        int vw = Math.max(1, viewW);
        float scale = ow / (float) vw;
        pipe.configure(ow, oh, s * scale);
        long now = SystemClock.uptimeMillis();
        // Copies at the pace the glass is drawn at, whatever the video has.
        if (now - glassWantedAt < 600L && glassW > 0 && glassH > 0 && now - glassReadAt >= 26L) {
            glassReadAt = now;
            readGlass();
        }
        egl.makeWindowCurrent();
        pipe.render(GlBlurPipeline.SRC_OES, oesTex, texM, ow, oh);
        if (!egl.swap())
            egl.destroyWindow();
    }

    private void readGlass() {
        int w = glassW, h = glassH;
        int bytes = w * h * 4;
        if (glassRgba == null || glassRgba.capacity() < bytes) {
            glassRgba = ByteBuffer.allocateDirect(bytes).order(ByteOrder.nativeOrder());
            glassFlip = ByteBuffer.allocateDirect(bytes).order(ByteOrder.nativeOrder());
        }
        glassRgba.clear();
        if (!pipe.readSource(GlBlurPipeline.SRC_OES, oesTex, texM, w, h, glassRgba))
            return;
        synchronized (glassLock) {
            if (glassBmp == null || glassBmp.getWidth() != w || glassBmp.getHeight() != h)
                glassBmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            glassFlip.clear();
            GlBlurPipeline.readbackToBitmap(glassRgba, w, h, glassBmp, glassFlip);
            glassFresh = true;
        }
    }

    // ── UI thread: Glass backdrop ───────────────────────────────────────────

    /**
     * Copies the latest unblurred tiny frame into {@code dst}. The first
     * request only arms the readback (returns false).
     */
    boolean copyGlassFrame(Bitmap dst, android.graphics.Paint paint) {
        if (dst == null)
            return false;
        glassWantedAt = SystemClock.uptimeMillis();
        glassW = dst.getWidth();
        glassH = dst.getHeight();
        synchronized (glassLock) {
            if (!glassFresh || glassBmp == null)
                return false;
            android.graphics.Canvas c = new android.graphics.Canvas(dst);
            android.graphics.Rect d = new android.graphics.Rect(0, 0, dst.getWidth(), dst.getHeight());
            c.drawBitmap(glassBmp, null, d, paint);
            return true;
        }
    }

    /**
     * Unblurred copy of the current frame ({@code w x h}), for the poster
     * kept when the screen goes off. Waits up to 300 ms for the GL thread.
     */
    Bitmap captureUnblurred(final int w, final int h) {
        if (released || w <= 0 || h <= 0)
            return null;
        final Bitmap[] out = new Bitmap[1];
        final CountDownLatch latch = new CountDownLatch(1);
        gl.post(() -> {
            try {
                if (!released && haveFrame) {
                    egl.makePbufferCurrent();
                    ByteBuffer rgba = ByteBuffer.allocateDirect(w * h * 4).order(ByteOrder.nativeOrder());
                    ByteBuffer flip = ByteBuffer.allocateDirect(w * h * 4).order(ByteOrder.nativeOrder());
                    if (pipe.readSource(GlBlurPipeline.SRC_OES, oesTex, texM, w, h, rgba)) {
                        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
                        GlBlurPipeline.readbackToBitmap(rgba, w, h, b, flip);
                        out[0] = b;
                    }
                }
            } catch (Throwable ignored) {
            } finally {
                latch.countDown();
            }
        });
        try {
            latch.await(300, TimeUnit.MILLISECONDS);
        } catch (InterruptedException ignored) {
        }
        return out[0];
    }

    // ── Release ─────────────────────────────────────────────────────────────

    /**
     * Releases everything and disconnects from the output, waiting (up to
     * 500 ms) so the next producer can connect to it at once.
     */
    void release() {
        if (released)
            return;
        released = true;
        final CountDownLatch latch = new CountDownLatch(1);
        gl.removeCallbacksAndMessages(null);
        gl.post(() -> {
            try {
                teardownGl();
            } finally {
                latch.countDown();
            }
        });
        try {
            latch.await(500, TimeUnit.MILLISECONDS);
        } catch (InterruptedException ignored) {
        }
        thread.quitSafely();
    }

    private void teardownGl() {
        try {
            if (input != null)
                input.setOnFrameAvailableListener(null);
        } catch (Throwable ignored) {
        }
        try {
            if (inputSurface != null)
                inputSurface.release();
        } catch (Throwable ignored) {
        }
        try {
            if (input != null)
                input.release();
        } catch (Throwable ignored) {
        }
        inputSurface = null;
        input = null;
        try {
            egl.makePbufferCurrent();
            pipe.release();
            if (oesTex != 0)
                GLES20.glDeleteTextures(1, new int[] { oesTex }, 0);
        } catch (Throwable ignored) {
        }
        oesTex = 0;
        try {
            egl.release();
        } catch (Throwable ignored) {
        }
    }
}
