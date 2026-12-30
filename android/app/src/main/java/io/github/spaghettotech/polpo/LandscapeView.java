package io.github.spaghettotech.polpo;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.os.SystemClock;
import android.view.View;

/** The window on the landscape. Moves only while it is asked to. */
@SuppressLint("ViewConstructor")
final class LandscapeView extends View {

    private final Landscape.Ask ask = new Landscape.Ask();
    private Landscape scene;
    private int madeW, madeH;
    private volatile String wanted = "";
    private boolean moving = false;
    private int utcOffset = Integer.MIN_VALUE; // seconds; unset for a picture with a fixed hour
    private float time = 20f;
    private long last = 0L, checked = 0L;
    private float round;
    private boolean squareTop = false;
    // One frame waits at a time, however often the view is asked to redraw.
    private final Runnable next = this::invalidate, repaint = this::paint;

    LandscapeView(Context c, int bg, int text, int accent, float corner) {
        super(c);
        ask.bg = bg | 0xFF000000;
        ask.text = text | 0xFF000000;
        ask.accent = accent | 0xFF000000;
        round = corner;
        setBackgroundColor(SidePage.mix(ask.bg, ask.text, 0.1f)); // until the first picture is painted
        setOutlineProvider(new android.view.ViewOutlineProvider() {
            @Override
            public void getOutline(View v, android.graphics.Outline o) {
                o.setRoundRect(0, squareTop ? -Math.round(round) : 0, v.getWidth(), v.getHeight(), round);
            }
        });
        setClipToOutline(true);
    }

    /** Colours and corners of the card it stands on; under a title bar the top is square. */
    void dress(int bg, int text, int accent, float corner, boolean squareTop) {
        ask.bg = bg | 0xFF000000;
        ask.text = text | 0xFF000000;
        ask.accent = accent | 0xFF000000;
        setBackgroundColor(SidePage.mix(ask.bg, ask.text, 0.1f));
        if (corner != round || squareTop != this.squareTop) {
            round = corner;
            this.squareTop = squareTop;
            invalidateOutline();
        }
    }

    /** A still picture, for the settings. */
    LandscapeView still(int place, float hour, int kind) {
        ask.place = place;
        ask.hour = hour;
        ask.kind = kind;
        ask.moon = 0.4f;
        return this;
    }

    void show(int place, int code, float wind, int utcOffset, float rise, float set) {
        ask.place = place;
        ask.kind = Landscape.kind(code);
        ask.ice = Landscape.ice(code);
        ask.force = Landscape.force(code);
        ask.wind = Float.isNaN(wind) ? 8f : wind;
        ask.moon = Landscape.moonNow();
        this.utcOffset = utcOffset;
        if (rise >= 0 && set > rise) {
            ask.rise = rise;
            ask.set = set;
        }
        setContentDescription(Landscape.LABELS[place] + " under the present sky");
        ask();
    }

    void move(boolean on) {
        if (moving == on)
            return;
        moving = on;
        last = 0L;
        removeCallbacks(next);
        if (on) {
            ask();
            invalidate();
        }
    }

    private void ask() {
        removeCallbacks(repaint);
        postDelayed(repaint, 50L);
    }

    private void paint() {
        if (getWidth() == 0 || getHeight() == 0)
            return;
        checked = SystemClock.uptimeMillis();
        if (utcOffset != Integer.MIN_VALUE)
            ask.hour = Math.floorMod(System.currentTimeMillis() / 1000L + utcOffset, 86_400L) / 3600f;
        // The scene keeps its proportions: low and tall cards look at a part of it.
        int w = getWidth(), h = getHeight();
        ask.width = Math.max(w, Math.round(h / 1.3f));
        ask.height = Math.max(h, Math.round(w * 0.6f));

        String key = ask.key() + "," + ask.force + "," + ask.wind;
        if (key.equals(wanted))
            return;
        wanted = key;
        Landscape.Ask mine = new Landscape.Ask();
        mine.place = ask.place;
        mine.kind = ask.kind;
        mine.ice = ask.ice;
        mine.bg = ask.bg;
        mine.text = ask.text;
        mine.accent = ask.accent;
        mine.width = ask.width;
        mine.height = ask.height;
        mine.hour = ask.hour;
        mine.rise = ask.rise;
        mine.set = ask.set;
        mine.wind = ask.wind;
        mine.force = ask.force;
        mine.moon = ask.moon;
        StillBlur.run(() -> {
            if (!key.equals(wanted))
                return; // another picture was asked for meanwhile
            Landscape made;
            try {
                made = new Landscape(mine);
            } catch (OutOfMemoryError e) {
                return; // the plain card stays
            }
            post(() -> {
                if (!key.equals(wanted) || !isAttachedToWindow()) {
                    made.release();
                    return;
                }
                scene = made; // the old pictures may still be on their way to the display
                madeW = mine.width;
                madeH = mine.height;
                invalidate();
            });
        });
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        removeCallbacks(repaint);
        // A new card gets its size in two steps; while it is resized the picture only stretches.
        postDelayed(repaint, scene == null ? 50L : 140L);
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        ask();
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        removeCallbacks(next);
        removeCallbacks(repaint);
        scene = null;
        wanted = "";
    }

    @Override
    protected void onVisibilityChanged(View changed, int visibility) {
        super.onVisibilityChanged(changed, visibility);
        if (visibility == VISIBLE && moving)
            invalidate();
    }

    @Override
    protected void onDraw(Canvas c) {
        if (scene == null)
            return;
        long now = SystemClock.uptimeMillis();
        if (moving) {
            if (last > 0)
                time += Math.min(100, now - last) / 1000f;
            last = now;
        }
        if (madeW != getWidth() || madeH != getHeight()) {
            float s = Math.max(1f, Math.max(getWidth() / (float) madeW, getHeight() / (float) madeH));
            c.save();
            // A low card shows the horizon rather than the ground.
            c.translate((getWidth() - madeW * s) / 2f, (getHeight() - madeH * s) * 0.62f);
            c.scale(s, s);
            scene.draw(c, time);
            c.restore();
        } else
            scene.draw(c, time);
        removeCallbacks(next);
        if (!moving || !isShown())
            return;
        if (now - checked > 60_000L)
            paint();
        postDelayed(next, 1000L / scene.pace());
    }
}
