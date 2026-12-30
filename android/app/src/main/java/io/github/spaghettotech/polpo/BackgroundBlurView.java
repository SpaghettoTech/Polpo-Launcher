package io.github.spaghettotech.polpo;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.view.Choreographer;
import android.view.View;

/**
 * Full-screen background blur (1.18.2) for every wallpaper type and every
 * API level: a small blurred copy of the wallpaper produced on a worker
 * thread by a {@link GlassBackdropEngine}, stretched over the wallpaper
 * layers (below the custom colour / grain overlay).
 *
 * <p>Same frame model as the Glass backdrop: three small bitmaps rotate (the
 * current frame, the previous one and the one being written) and over an
 * animated wallpaper the newest frame cross-fades in at display rate, so the
 * blurred background keeps moving smoothly even when frames are produced at
 * a lower rate than the screen refreshes. UI thread only.
 */
public class BackgroundBlurView extends View implements GlassBackdropEngine.Sink {

    private static final int SLOTS = 3;
    private final Bitmap[] slotBmp = new Bitmap[SLOTS];
    private int cur = -1;
    private int prev = -1;
    private float mix = 1f;
    private long fadeStartNs;
    private long fadeDurNs;
    private boolean fading;
    private boolean accepting = true;
    private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Rect dst = new Rect();

    private final Choreographer.FrameCallback fader = new Choreographer.FrameCallback() {
        @Override
        public void doFrame(long frameTimeNanos) {
            if (!fading)
                return;
            float m = (frameTimeNanos - fadeStartNs) / (float) Math.max(1L, fadeDurNs);
            if (m >= 1f || prev < 0) {
                mix = 1f;
                prev = -1;
                fading = false;
            } else {
                mix = Math.max(0f, m);
                Choreographer.getInstance().postFrameCallback(this);
            }
            invalidate();
        }
    };

    public BackgroundBlurView(Context context) {
        super(context);
        setWillNotDraw(false);
        setClickable(false);
        setFocusable(false);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    /** Frames are only shown while this is true (blur on, not torn down). */
    public void setAccepting(boolean value) {
        accepting = value;
    }

    /** True once a blurred frame covers the view. */
    public boolean hasFrame() {
        return cur >= 0 && slotBmp[cur] != null;
    }

    /** Drops the frames (blur off, wallpaper changed). */
    public void clearFrames(boolean release) {
        boolean had = cur >= 0;
        cur = -1;
        prev = -1;
        mix = 1f;
        fading = false;
        Choreographer.getInstance().removeFrameCallback(fader);
        if (release) {
            for (int i = 0; i < SLOTS; i++)
                slotBmp[i] = null;
        }
        if (had)
            invalidate();
    }

    // ── GlassBackdropEngine.Sink ────────────────────────────────────────────

    @Override
    public int acquireWriteSlot(int bw, int bh) {
        int slot = 0;
        for (int i = 0; i < SLOTS; i++) {
            if (i != cur && i != prev) {
                slot = i;
                break;
            }
        }
        Bitmap b = slotBmp[slot];
        if (b == null || b.isRecycled() || b.getWidth() != bw || b.getHeight() != bh) {
            b = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888);
            slotBmp[slot] = b;
        }
        return slot;
    }

    @Override
    public Bitmap slotBitmap(int slot) {
        return slot >= 0 && slot < SLOTS ? slotBmp[slot] : null;
    }

    @Override
    public void publishSlot(int slot, int winW, int winH, long fadeMs) {
        if (slot < 0 || slot >= SLOTS || slotBmp[slot] == null)
            return;
        Bitmap b = slotBmp[slot];
        Bitmap old = cur >= 0 ? slotBmp[cur] : null;
        boolean sameSize = old != null && old.getWidth() == b.getWidth() && old.getHeight() == b.getHeight();
        if (fadeMs > 0 && cur >= 0 && cur != slot && sameSize) {
            prev = cur;
            mix = 0f;
            fadeStartNs = System.nanoTime();
            fadeDurNs = fadeMs * 1_000_000L;
            if (!fading) {
                fading = true;
                Choreographer.getInstance().postFrameCallback(fader);
            }
        } else {
            prev = -1;
            mix = 1f;
            fading = false;
        }
        try {
            b.prepareToDraw();
        } catch (Throwable ignored) {
        }
        cur = slot;
        invalidate();
    }

    @Override
    public boolean accepting() {
        return accepting && isAttachedToWindow() && getVisibility() == VISIBLE;
    }

    // ── Drawing ─────────────────────────────────────────────────────────────

    @Override
    protected void onDraw(Canvas canvas) {
        if (cur < 0 || slotBmp[cur] == null)
            return;
        dst.set(0, 0, getWidth(), getHeight());
        Bitmap p = (prev >= 0 && mix < 1f) ? slotBmp[prev] : null;
        if (p != null) {
            paint.setAlpha(255);
            canvas.drawBitmap(p, null, dst, paint);
            int a = Math.round(mix * 255f);
            if (a > 0) {
                paint.setAlpha(a);
                canvas.drawBitmap(slotBmp[cur], null, dst, paint);
                paint.setAlpha(255);
            }
        } else {
            canvas.drawBitmap(slotBmp[cur], null, dst, paint);
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        fading = false;
        Choreographer.getInstance().removeFrameCallback(fader);
    }

    @Override
    public boolean hasOverlappingRendering() {
        return false;
    }
}
