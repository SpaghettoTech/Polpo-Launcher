package io.github.spaghettotech.polpo;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Picture;
import android.os.SystemClock;
import android.view.View;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** The window on the landscape. Moves only while it is asked to. */
@SuppressLint("ViewConstructor")
final class LandscapeView extends View implements CalendarArt.Frost {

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
    private final Runnable next = this::step, repaint = this::paint;
    /** The drawing commands of the last frame. They are prepared on a thread of their own. */
    private Picture ready;
    private Landscape readyOf;
    private int readyW, readyH;
    private boolean busy = false;
    /** The scene, small and blurred, for the frosted glass that lies on it. */
    private Bitmap frost;
    private Landscape frostOf;
    private float frostScale;
    private Runnable frosted;
    /** Pixels of the pictures the scene is made of; a whole screen gets by with fewer than it has. */
    private static final float MOST = 2_000_000f;
    private static final ExecutorService HAND = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "landscapes");
        t.setPriority(Thread.NORM_PRIORITY - 1);
        t.setDaemon(true);
        return t;
    });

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

    /** A weather and an hour chosen by hand; below 0 the hour is the present one. */
    LandscapeView mood(int place, int code, float hour) {
        return mood(place, code, hour, 7f, 19f);
    }

    /** @param rise the real sunrise and sunset, used with the present hour only */
    LandscapeView mood(int place, int code, float hour, float rise, float set) {
        float wind = code >= 95 ? 36f : code >= 71 && code <= 77 ? 12f : code >= 51 ? 18f : 9f;
        boolean now = hour < 0;
        ask.rise = 7f;
        ask.set = 19f;
        show(place, code, wind, now ? java.util.TimeZone.getDefault().getOffset(System.currentTimeMillis()) / 1000
                : Integer.MIN_VALUE, now ? rise : -1f, set);
        if (!now)
            ask.hour = hour;
        return this;
    }

    /** Colours, what is in the sky and which star; see Landscape.TONES, HEAVENS and ORBS. */
    LandscapeView sky(int tone, int heaven, int orb) {
        ask.tone = tone;
        ask.heaven = heaven;
        ask.orb = orb;
        ask();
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

    /** Keeps a blurred picture of the scene; told is called when there is a new one. */
    LandscapeView frosted(Runnable told) {
        frosted = told;
        return this;
    }

    @Override
    public Bitmap frost() {
        return frost;
    }

    /** From the blurred picture to this view. */
    @Override
    public boolean frostMatrix(Matrix m) {
        if (frost == null || getWidth() == 0)
            return false;
        float w = frost.getWidth() / frostScale, h = frost.getHeight() / frostScale;
        float s = Math.max(1f, Math.max(getWidth() / w, getHeight() / h));
        m.setScale(s / frostScale, s / frostScale);
        m.postTranslate((getWidth() - w * s) / 2f, (getHeight() - h * s) * 0.62f);
        return true;
    }

    private Bitmap soften(Picture p, int w, int h, float k) {
        try {
            Bitmap b = Bitmap.createBitmap(Math.max(8, Math.round(w * k)), Math.max(8, Math.round(h * k)),
                    Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(b);
            c.scale(k, k);
            c.drawPicture(p);
            CalendarArt.soften(b, 5);
            return b;
        } catch (Throwable e) {
            return null; // the glass stays a plain sheet
        }
    }

    void move(boolean on) {
        if (moving == on)
            return;
        moving = on;
        last = 0L;
        removeCallbacks(next);
        if (on) {
            ask();
            step();
        }
    }

    /** While the home and a side screen change places both are pictures: a new moment would draw them again. */
    static long holdUntil = 0L;

    /** The next moment. */
    private void step() {
        removeCallbacks(next);
        if (ready != null && android.os.SystemClock.uptimeMillis() < holdUntil) {
            last = 0L;
            postDelayed(next, 40L);
            return;
        }
        long now = SystemClock.uptimeMillis();
        if (moving) {
            if (last > 0)
                time += Math.min(100, now - last) / 1000f;
            last = now;
        }
        prepare();
    }

    private void prepare() {
        final Landscape of = scene;
        if (of == null || busy)
            return; // the one on its way asks again when it finds another scene
        busy = true;
        final float t = time;
        final int w = madeW, h = madeH;
        HAND.execute(() -> {
            Picture p = new Picture();
            try {
                of.draw(p.beginRecording(w, h), t);
            } catch (Throwable e) {
                p = null; // the frame before stays
            }
            final Picture made = p;
            if (made != null)
                made.endRecording();
            final float k = 128f / Math.max(w, h);
            final boolean fresh = made != null && frosted != null && frostOf != of;
            final Bitmap soft = fresh ? soften(made, w, h, k) : null;
            post(() -> {
                busy = false;
                if (scene == null)
                    return;
                if (fresh && soft != null) {
                    frost = soft;
                    frostOf = of;
                    frostScale = k;
                    frosted.run();
                }
                if (made != null) {
                    ready = made;
                    readyOf = of;
                    readyW = w;
                    readyH = h;
                    invalidate();
                }
                if (scene != of)
                    prepare();
            });
        });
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
        float much = (float) ask.width * ask.height;
        if (much > MOST) {
            float k = (float) Math.sqrt(MOST / much);
            ask.width = Math.round(ask.width * k);
            ask.height = Math.round(ask.height * k);
        }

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
        mine.tone = ask.tone;
        mine.heaven = ask.heaven;
        mine.orb = ask.orb;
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
                prepare();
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
        ready = null;
        readyOf = null;
        frostOf = null;
        busy = false;
        wanted = "";
    }

    @Override
    protected void onVisibilityChanged(View changed, int visibility) {
        super.onVisibilityChanged(changed, visibility);
        if (visibility == VISIBLE && moving)
            step();
    }

    @Override
    protected void onDraw(Canvas c) {
        if (ready == null || scene == null)
            return;
        if (readyW != getWidth() || readyH != getHeight()) {
            float s = Math.max(1f, Math.max(getWidth() / (float) readyW, getHeight() / (float) readyH));
            c.save();
            // A low card shows the horizon rather than the ground.
            c.translate((getWidth() - readyW * s) / 2f, (getHeight() - readyH * s) * 0.62f);
            c.scale(s, s);
            c.drawPicture(ready);
            c.restore();
        } else
            c.drawPicture(ready);
        removeCallbacks(next);
        // The next one is asked for only from here: a view nobody sees stops by itself.
        if (!moving || !isShown())
            return;
        long now = SystemClock.uptimeMillis();
        if (now - checked > 60_000L)
            paint();
        postDelayed(next, Math.max(8L, last + 1000L / readyOf.pace() - now));
    }
}
