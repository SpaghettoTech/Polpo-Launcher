package io.github.spaghettotech.polpo;

import android.os.SystemClock;
import android.view.MotionEvent;

/**
 * Process-wide record of the last moment the user touched, scrolled or
 * flung something in Polpo Launcher (launcher home, floating windows, overlay).
 *
 * Background work that is not urgent (blur captures, notification list
 * rebuilds, animated wallpaper frames, decorative glow updates) checks it and
 * steps aside while a scroll or fling is running, so the UI thread and the
 * GPU are free for the scrolling content. On slower Android 11 devices those
 * jobs landing in the middle of a fling were the visible stutter.
 */
public final class ScrollActivityTracker {

    private static volatile long lastInteractionMs = 0L;

    private ScrollActivityTracker() {
    }

    // Finger-gesture state, main thread only. A tap (or the touch that opens
    // a floating window) is not a scroll: only a finger that really moved
    // beyond the touch slop, and the fling frames that follow it, count.
    private static float downX;
    private static float downY;
    private static boolean fingerDown;
    private static boolean fingerMoved;
    private static long lastGestureMs = 0L;
    private static int touchSlopPx = 24;
    // How long after a real drag ended scroll callbacks still count as the
    // fling of that drag (programmatic scrolls outside it are ignored).
    private static final long FLING_WINDOW_MS = 2_500L;

    /** Sets the touch slop (pixels) used to tell a tap from a drag. */
    public static void setTouchSlop(int px) {
        if (px > 0)
            touchSlopPx = px;
    }

    /**
     * Records a touch event: only a drag (finger moved past the slop) marks
     * the UI as busy. Taps, long presses and the touch that opens a panel do
     * not pause the animated wallpaper or the other deferred work.
     */
    public static void noteTouch(MotionEvent ev) {
        if (ev == null)
            return;
        switch (ev.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = ev.getRawX();
                downY = ev.getRawY();
                fingerDown = true;
                fingerMoved = false;
                break;
            case MotionEvent.ACTION_MOVE:
                if (!fingerMoved) {
                    float dx = ev.getRawX() - downX;
                    float dy = ev.getRawY() - downY;
                    if (dx * dx + dy * dy > (float) touchSlopPx * touchSlopPx)
                        fingerMoved = true;
                }
                if (fingerMoved) {
                    lastGestureMs = SystemClock.uptimeMillis();
                    note();
                }
                break;
            case MotionEvent.ACTION_POINTER_DOWN:
                // Pinch / multi-finger gestures are always manipulations.
                fingerMoved = true;
                lastGestureMs = SystemClock.uptimeMillis();
                note();
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (fingerMoved) {
                    lastGestureMs = SystemClock.uptimeMillis();
                    note();
                }
                fingerDown = false;
                fingerMoved = false;
                break;
            default:
                break;
        }
    }

    /**
     * A view scrolled. Counts only while a finger drags or during the fling
     * that follows a drag: programmatic scrolls (terminal output following
     * the last line, a panel opening and scrolling to its content) do not
     * freeze the wallpaper.
     */
    public static void noteScrollChanged() {
        if ((fingerDown && fingerMoved)
                || SystemClock.uptimeMillis() - lastGestureMs < FLING_WINDOW_MS)
            note();
    }

    /** Records a touch, scroll or fling step. Cheap: one volatile write. */
    public static void note() {
        lastInteractionMs = SystemClock.uptimeMillis();
    }

    /** Milliseconds since the last recorded interaction. */
    public static long sinceLastMs() {
        long last = lastInteractionMs;
        if (last == 0L)
            return Long.MAX_VALUE;
        return SystemClock.uptimeMillis() - last;
    }

    /** True while the user interacted within the given window. */
    public static boolean isActive(long windowMs) {
        return sinceLastMs() < windowMs;
    }

    /**
     * How long to wait before the given quiet window has elapsed; 0 when it
     * already has.
     */
    public static long remainingMs(long windowMs) {
        long since = sinceLastMs();
        return since >= windowMs ? 0L : windowMs - since;
    }
}
