package io.github.spaghettotech.polpo;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.Rect;
import android.graphics.RectF;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.SystemClock;

/**
 * Produces the blurred wallpaper frames used by {@link GlassEffect} (1.18.1).
 *
 * <p>All the heavy work runs on one background thread, never on the UI
 * thread: compositing a tiny (about 1/8 of the screen) copy of the wallpaper,
 * the blur and the write into a frame bitmap. The UI thread only
 * <ul>
 * <li>for static wallpapers: draws the still layers into small bitmaps when
 * they change (rare);</li>
 * <li>for a video wallpaper: copies the current frame from the TextureView
 * straight into a tiny bitmap (a GPU scale + very small readback);</li>
 * <li>for an animated scene: copies the scene settings. The scene is then
 * drawn a second time, at 1/8 size, by its own renderer on the worker - the
 * scenes are procedural, so no pixels have to be read back at all;</li>
 * <li>swaps the finished frame in ({@link GlassEffect#publishSlot}), with a
 * cross-fade when frames come slower than the display refreshes.</li>
 * </ul>
 * One job is in flight at a time, so every buffer has a single writer.
 */
final class GlassBackdropEngine {

    static final int SRC_NONE = 0;
    static final int SRC_SCENE = 1;
    static final int SRC_VIDEO = 2;

    /**
     * Where finished frames go: the Glass backdrop ({@link #GLASS}) or the
     * full-screen background blur ({@link BackgroundBlurView}). UI thread.
     */
    interface Sink {
        int acquireWriteSlot(int bw, int bh);

        Bitmap slotBitmap(int slot);

        void publishSlot(int slot, int winW, int winH, long fadeMs);

        boolean accepting();
    }

    static final Sink GLASS = new Sink() {
        @Override
        public int acquireWriteSlot(int bw, int bh) {
            return GlassEffect.acquireWriteSlot(bw, bh);
        }

        @Override
        public Bitmap slotBitmap(int slot) {
            return GlassEffect.slotBitmap(slot);
        }

        @Override
        public void publishSlot(int slot, int winW, int winH, long fadeMs) {
            GlassEffect.publishSlot(slot, winW, winH, fadeMs);
        }

        @Override
        public boolean accepting() {
            return GlassEffect.enabled;
        }
    };

    private final Sink sink;
    private final String threadName;
    private final int threadPriority;

    GlassBackdropEngine() {
        this(GLASS, "polpo-glass");
    }

    GlassBackdropEngine(Sink sink, String threadName) {
        this(sink, threadName, android.os.Process.THREAD_PRIORITY_DEFAULT
                + android.os.Process.THREAD_PRIORITY_LESS_FAVORABLE);
    }

    GlassBackdropEngine(Sink sink, String threadName, int threadPriority) {
        this.sink = sink;
        this.threadName = threadName;
        this.threadPriority = threadPriority;
    }

    interface Listener {
        /** UI thread: a job finished; {@code workMs} is its worker time. */
        void onGlassFrameDone(boolean published, long workMs);
    }

    private final Handler main = new Handler(Looper.getMainLooper());
    private HandlerThread thread;
    private Handler worker;
    private boolean busy; // UI thread only
    private int generation;

    // Still layers (UI thread writes them only while no job runs).
    private Bitmap under, over;
    private Canvas underCanvas, overCanvas;
    private boolean hasUnder, hasOver;
    private int baseColor = Color.BLACK;

    // Video frame (UI thread writes it only while no job runs).
    private Bitmap videoFrame;
    private final RectF videoRect = new RectF();

    // Scene renderer owned by the worker; configured on the UI thread
    // between jobs.
    private DynamicWallpaperRenderer scene;

    // Worker buffers.
    private Bitmap compose;
    private Canvas composeCanvas;
    private int[] px, scratch;
    private final Paint filterPaint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Rect dstRect = new Rect();

    private Handler worker() {
        if (worker == null) {
            thread = new HandlerThread(threadName, threadPriority);
            thread.start();
            worker = new Handler(thread.getLooper());
        }
        return worker;
    }

    boolean isBusy() {
        return busy;
    }

    /** Drops results of jobs already running (glass off, wallpaper changed). */
    void invalidatePending() {
        generation++;
    }

    void release() {
        generation++;
        if (thread != null) {
            final HandlerThread t = thread;
            worker.post(t::quitSafely);
        }
        thread = null;
        worker = null;
        busy = false;
        under = over = compose = videoFrame = null;
        underCanvas = overCanvas = composeCanvas = null;
        px = scratch = null;
        scene = null;
    }

    // ── Still layers ────────────────────────────────────────────────────────

    /** Canvas for the layers under the animated one, cleared to {@code base}. */
    Canvas beginUnder(int bw, int bh, int base) {
        if (under == null || under.getWidth() != bw || under.getHeight() != bh) {
            under = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888);
            underCanvas = new Canvas(under);
        }
        baseColor = base | 0xFF000000;
        underCanvas.drawColor(baseColor, PorterDuff.Mode.SRC);
        hasUnder = true;
        return underCanvas;
    }

    /** Canvas for the layers over the animated one (dim, custom overlay), cleared. */
    Canvas beginOver(int bw, int bh) {
        if (over == null || over.getWidth() != bw || over.getHeight() != bh) {
            over = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888);
            overCanvas = new Canvas(over);
        }
        overCanvas.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR);
        return overCanvas;
    }

    void setHasOver(boolean value) {
        hasOver = value;
    }

    // ── Animated sources (UI thread, only while !busy) ──────────────────────

    /** Bitmap the video frame is copied into: {@code fw x fh}. */
    Bitmap videoFrameBitmap(int fw, int fh) {
        fw = Math.max(1, fw);
        fh = Math.max(1, fh);
        if (videoFrame == null || videoFrame.getWidth() != fw || videoFrame.getHeight() != fh)
            videoFrame = Bitmap.createBitmap(fw, fh, Bitmap.Config.ARGB_8888);
        return videoFrame;
    }

    /** Where the copied video frame lies, in window pixels. */
    void setVideoRect(float l, float t, float r, float b) {
        videoRect.set(l, t, r, b);
    }

    /** Copies the scene settings for the next job. */
    void configureScene(android.content.Context ctx, DynamicWallpaperRenderer source) {
        if (scene == null)
            scene = new DynamicWallpaperRenderer(ctx);
        scene.copyConfigFrom(source);
    }

    // ── Jobs ────────────────────────────────────────────────────────────────

    /**
     * Starts a job: composite + blur on the worker, then
     * {@link GlassEffect#publishSlot} on the UI thread.
     *
     * @param winW,winH window size the frame covers
     * @param fadeMs    cross-fade duration, 0 for an instant swap
     */
    boolean submit(final int src, final int bw, final int bh, final int winW, final int winH,
            final int radius, final long fadeMs, final Listener listener) {
        if (busy || bw <= 0 || bh <= 0)
            return false;
        final int slot = sink.acquireWriteSlot(bw, bh);
        final Bitmap target = sink.slotBitmap(slot);
        if (target == null)
            return false;
        final int gen = generation;
        final boolean withUnder = hasUnder && under != null;
        final boolean withOver = hasOver && over != null;
        final Bitmap frame = src == SRC_VIDEO ? videoFrame : null;
        final DynamicWallpaperRenderer sceneRef = src == SRC_SCENE ? scene : null;
        final int base = baseColor;
        busy = true;
        worker().post(() -> {
            long t0 = SystemClock.uptimeMillis();
            boolean ok = false;
            try {
                ok = render(src, bw, bh, winW, winH, radius, withUnder, withOver, frame, sceneRef, base,
                        target);
            } catch (Throwable ignored) {
            }
            final boolean done = ok;
            final long work = SystemClock.uptimeMillis() - t0;
            main.post(() -> {
                busy = false;
                boolean published = false;
                if (done && gen == generation && sink.accepting()) {
                    sink.publishSlot(slot, winW, winH, fadeMs);
                    published = true;
                }
                if (listener != null)
                    listener.onGlassFrameDone(published, work);
            });
        });
        return true;
    }

    // Worker thread.
    private boolean render(int src, int bw, int bh, int winW, int winH, int radius,
            boolean withUnder, boolean withOver, Bitmap frame, DynamicWallpaperRenderer sceneR,
            int base, Bitmap target) {
        if (compose == null || compose.getWidth() != bw || compose.getHeight() != bh) {
            compose = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888);
            composeCanvas = new Canvas(compose);
            px = new int[bw * bh];
            scratch = new int[bw * bh];
        }
        Canvas c = composeCanvas;
        if (withUnder) {
            if (under.getWidth() == bw && under.getHeight() == bh) {
                c.drawBitmap(under, 0, 0, null);
            } else {
                // Size just changed (adaptive resolution): stretch until the
                // still layers are redrawn at the new size.
                dstRect.set(0, 0, bw, bh);
                c.drawBitmap(under, null, dstRect, filterPaint);
            }
        }
        else
            c.drawColor(base, PorterDuff.Mode.SRC);
        float sx = bw / (float) winW;
        float sy = bh / (float) winH;
        if (src == SRC_SCENE && sceneR != null) {
            int sc = c.save();
            c.scale(sx, sy);
            c.clipRect(0, 0, winW, winH);
            sceneR.draw(c, winW, winH, System.currentTimeMillis());
            c.restoreToCount(sc);
        } else if (src == SRC_VIDEO && frame != null && !frame.isRecycled()) {
            int sc = c.save();
            c.scale(sx, sy);
            c.drawBitmap(frame, null, videoRect, filterPaint);
            c.restoreToCount(sc);
        }
        if (withOver) {
            if (over.getWidth() == bw && over.getHeight() == bh) {
                c.drawBitmap(over, 0, 0, null);
            } else {
                dstRect.set(0, 0, bw, bh);
                c.drawBitmap(over, null, dstRect, filterPaint);
            }
        }
        compose.getPixels(px, 0, bw, 0, 0, bw, bh);
        GlassEffect.blur(px, scratch, bw, bh, radius);
        if (target.isRecycled())
            return false;
        target.setPixels(px, 0, bw, 0, 0, bw, bh);
        return true;
    }

    static final Rect TMP = new Rect();
}
