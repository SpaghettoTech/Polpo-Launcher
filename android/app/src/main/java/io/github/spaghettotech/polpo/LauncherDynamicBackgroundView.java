package io.github.spaghettotech.polpo;

import android.content.Context;
import android.graphics.Canvas;
import android.util.AttributeSet;
import android.view.Choreographer;
import android.view.View;

/**
 * Custom View that hosts and animates the Dynamic Wallpaper (Weather or Rotating Moon).
 * Runs an efficient frame loop with Choreographer when visible,
 * and completely suspends when invisible or when the launcher is backgrounded.
 */
public class LauncherDynamicBackgroundView extends View implements Choreographer.FrameCallback {

    public static final int MODE_WEATHER = DynamicWallpaperRenderer.TYPE_WEATHER;
    public static final int MODE_MOON = DynamicWallpaperRenderer.TYPE_MOON;
    public static final int MODE_SEA = DynamicWallpaperRenderer.TYPE_SEA;
    public static final int MODE_MOUNTAINS = DynamicWallpaperRenderer.TYPE_MOUNTAINS;
    public static final int MODE_FOREST = DynamicWallpaperRenderer.TYPE_FOREST;
    public static final int MODE_DESERT = DynamicWallpaperRenderer.TYPE_DESERT;
    public static final int MODE_CLIFF_LIGHTHOUSE = DynamicWallpaperRenderer.TYPE_CLIFF_LIGHTHOUSE;

    private DynamicWallpaperRenderer renderer;
    private boolean isRunning = false;
    private boolean isPaused = false;
    // The live-wallpaper service already renders at ~30 fps. Matching that
    // pace here halves CPU/GPU work (and battery) compared with the previous
    // 60 fps loop, with no visible difference for these slow ambient scenes.
    private static final long FRAME_DELAY_MS = 33L;
    // A full-screen RenderEffect has to be recomputed for every new wallpaper
    // frame. While blur is active the scene is therefore frozen on its current
    // frame: the blurred layer is cached once and the launcher stops paying a
    // blur pass per frame. The animation resumes as soon as blur is turned off.
    private boolean isBlurred = false;

    public LauncherDynamicBackgroundView(Context context) {
        super(context);
        init(context);
    }

    public LauncherDynamicBackgroundView(Context context, AttributeSet attrs) {
        super(context, attrs);
        init(context);
    }

    public LauncherDynamicBackgroundView(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init(context);
    }

    private void init(Context context) {
        renderer = new DynamicWallpaperRenderer(context);
    }

    public DynamicWallpaperRenderer getRenderer() {
        return renderer;
    }

    public void setMode(int mode) {
        if (renderer != null) {
            renderer.setType(mode);
            invalidate();
        }
    }

    public int getMode() {
        return renderer != null ? renderer.getType() : MODE_WEATHER;
    }

    public void setPaused(boolean paused) {
        if (this.isPaused == paused) return;
        this.isPaused = paused;
        if (paused) {
            stopAnimation();
        } else if (getVisibility() == VISIBLE && isAttachedToWindow()) {
            invalidate();
            startAnimation();
        }
    }

    public boolean isPaused() {
        return isPaused;
    }

    /** True while the scene is animating on screen (not paused or frozen). */
    public boolean isAnimating() {
        return isRunning && !isPaused && !isBlurred && getVisibility() == VISIBLE && isAttachedToWindow();
    }

    /**
     * True while the scene would animate but is not drawn because a blurred
     * copy covers it (background blur): the scene time still runs.
     */
    public boolean isFrozenByBlur() {
        return isBlurred && !isPaused && getVisibility() == VISIBLE && isAttachedToWindow();
    }

    private long lastTickMs = 0L, lastDrawMs = 0L;

    /**
     * Called about once a second while the home is on the display: a scene
     * that should move but has not is started again, whatever stopped it.
     */
    public void heal() {
        if (isPaused || isBlurred || getVisibility() != VISIBLE || !isAttachedToWindow()
                || getWindowVisibility() != VISIBLE)
            return;
        long now = android.os.SystemClock.uptimeMillis();
        if (now - lastTickMs > 500L) {
            stopAnimation();
            startAnimation();
        }
        if (now - lastDrawMs > 500L)
            invalidate();
    }

    public void startAnimation() {
        if (isPaused || isBlurred) return;
        if (!isRunning && getVisibility() == VISIBLE && isAttachedToWindow()) {
            isRunning = true;
            Choreographer.getInstance().removeFrameCallback(this);
            Choreographer.getInstance().postFrameCallback(this);
        }
    }

    public void stopAnimation() {
        isRunning = false;
        Choreographer.getInstance().removeFrameCallback(this);
    }

    /**
     * Freezes the scene while a full-screen blur is applied so the blurred
     * layer can be cached, and resumes the animation when blur is removed.
     */
    public void setBlurred(boolean blurred) {
        if (isBlurred == blurred)
            return;
        isBlurred = blurred;
        if (blurred) {
            stopAnimation();
            // Draw the frame the blur will cache. If the view is not attached
            // yet this is a no-op and the first real draw happens later.
            invalidate();
        } else if (!isPaused && getVisibility() == VISIBLE && isAttachedToWindow()) {
            startAnimation();
        }
    }

    @Override
    public void doFrame(long frameTimeNanos) {
        if (!isRunning || isPaused) return;
        lastTickMs = android.os.SystemClock.uptimeMillis();
        // 1.18.5: the scene never slows down. Its motion follows real time
        // (DynamicWallpaperRenderer), and the frame rate no longer drops
        // while the user drags, scrolls or touches, on any phone: the old
        // 15-20 fps steps during drags read as a slow, choppy wallpaper.
        invalidate();
        // Delay the next frame explicitly instead of waking on every vsync.
        // A little under the frame interval, so the callback lands on the
        // vsync that ends it (about 30 fps at 60 / 90 Hz) instead of
        // sometimes slipping one more vsync.
        Choreographer.getInstance().postFrameCallbackDelayed(this, FRAME_DELAY_MS - 8L);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        lastDrawMs = android.os.SystemClock.uptimeMillis();
        if (renderer != null) {
            renderer.draw(canvas, getWidth(), getHeight(), System.currentTimeMillis());
        }
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (getVisibility() == VISIBLE && !isPaused) {
            startAnimation();
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        stopAnimation();
    }

    @Override
    protected void onVisibilityChanged(View changedView, int visibility) {
        super.onVisibilityChanged(changedView, visibility);
        if (changedView == this) {
            if (visibility == VISIBLE && !isPaused) {
                startAnimation();
            } else {
                stopAnimation();
            }
        }
    }

    @Override
    public void onWindowVisibilityChanged(int visibility) {
        super.onWindowVisibilityChanged(visibility);
        if (visibility == VISIBLE && !isPaused) {
            startAnimation();
        } else {
            stopAnimation();
        }
    }
}
