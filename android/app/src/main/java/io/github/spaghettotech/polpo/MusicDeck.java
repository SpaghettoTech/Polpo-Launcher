package io.github.spaghettotech.polpo;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;

/**
 * The names of the music screens, and one of them: a speaker with a ring of
 * light (rebuilt in 1.26.0; Shelf and Pane are in MusicScene).
 *
 * <p>The materials come from renders of 3D models without a colour
 * (design/music-decks). Each part gets a colour of the theme, the light of the
 * render multiplies it and the gloss is added on top. That happens once, on a
 * worker thread. While the music plays the device itself is never drawn again.
 *
 * <p>It carries all of its controls: the keys in the glass, the ring, the
 * lights in the cloth. Nothing of the page lies beside it.
 */
@SuppressLint("ViewConstructor")
final class MusicDeck extends FrameLayout {

    static final int CLASSIC = 0, SHELF = 1, PANE = 2, ORBIT = 3;
    static final String[] LABELS = { "Classic", "Shelf", "Pane", "Orbit" };
    static final String[] NOTES = {
            "The cover runs on under the controls. The line between them is the song.",
            "The covers stand in a row with their reflection. Leaf through them to change the song, tap the one in front to pause.",
            "A record on frosted glass, with the cover as its label. Swipe the record to change the song, tap it to pause.",
            "The ring of light is the song, the lights in the cloth are the volume. The keys are in the glass." };

    interface Listener {
        void previous();

        /** The song before this one, also when this one is well under way. */
        default void back() {
            previous();
        }

        void toggle();

        void next();

        void seek(float at, boolean done);

        void volume(float at, boolean done);

        /** Winds while a skip key is held. */
        void jump(long by);

        /** The player's own action at one end, or ten seconds. */
        void end(boolean right);
    }

    /** The colours a player is painted with, all taken from the theme. */
    static final class Colors {
        final int bg, text, accent;
        final int body, ring, onCloth;

        Colors(int bg, int text, int accent) {
            this.bg = bg | 0xFF000000;
            this.text = text | 0xFF000000;
            this.accent = accent | 0xFF000000;
            boolean light = SidePage.luminance(this.bg) > 0.4f;
            body = SidePage.mix(this.bg, this.text, light ? 0.10f : 0.24f);
            ring = SidePage.mix(this.bg, this.text, light ? 0.30f : 0.26f);
            onCloth = ink(body, 0.45f);
        }

        /** Dark or light, whichever reads better once the light fell on it. */
        private static int ink(int on, float lit) {
            int seen = SidePage.mix(0xFF000000, on, lit);
            return SidePage.contrast(0xFF0E1116, seen) >= SidePage.contrast(0xFFFFFFFF, seen) ? 0xFF0E1116
                    : 0xFFFFFFFF;
        }

    }

    // Sizes in units of the width of the device; the renders have a margin.
    private static final float PAD = 0.05f;
    private static final int LIT = 0xFFF1F4F7;

    // What a finger can take hold of.
    private static final int NONE = 0, RING = 1, LAMPS = 2;
    private int grab = NONE;
    private float loud = 0.5f;

    private final Listener listener;
    private final Colors ink;
    private final ImageView plate;
    private float k; // pixels per unit
    private float left, top;

    private long at, duration;
    private boolean playing;
    private float held = -1f;
    private Bitmap art;

    private ImageView playKey;
    /** Previous, play, next. */
    private ImageView[] keys;
    private final ImageView[] ends = new ImageView[2];
    private int endInk;
    private final Typeface type;
    private ImageView face, shine;
    private Ring ring;
    private Lamps lamps;
    private ImageView less, more;

    MusicDeck(Context c, Typeface type, Colors colors, Listener l) {
        super(c);
        listener = l;
        ink = colors;
        this.type = type;
        plate = image();
        face = image();
        shine = image();
        shine.setScaleType(ImageView.ScaleType.FIT_XY);
        ring = new Ring(c);
        addView(ring);
        lamps = new Lamps(c);
        addView(lamps);
        keys(LIT, 2);
        ends(ink.onCloth, 2);
        less = key("minus", "Quieter", SidePage.alpha(ink.onCloth, 0xC8), 2, () -> step(-1));
        more = key("plus", "Louder", SidePage.alpha(ink.onCloth, 0xC8), 2, () -> step(1));
    }

    private void keys(int color, int shape) {
        keys = new ImageView[] { key("prev", "Previous", color, shape, () -> listener.previous()),
                key("play", "Play", color, shape, () -> listener.toggle()),
                key("next", "Next", color, shape, () -> listener.next()) };
        playKey = keys[1];
        winds(keys[0], -10_000L);
        winds(keys[2], 10_000L);
    }

    private void ends(int color, int shape) {
        endInk = color;
        ends[0] = key("off", "", color, shape, () -> listener.end(false));
        ends[1] = key("off", "", color, shape, () -> listener.end(true));
    }

    /** Held down, a skip key winds instead. */
    @SuppressLint("ClickableViewAccessibility")
    private void winds(View v, long by) {
        v.setOnLongClickListener(x -> {
            if (duration <= 0)
                return false;
            new Runnable() {
                @Override
                public void run() {
                    if (!v.isPressed() || !v.isAttachedToWindow())
                        return;
                    listener.jump(by);
                    v.postDelayed(this, 450L);
                }
            }.run();
            return true;
        });
    }

    private void step(int by) {
        listener.volume(Math.max(0f, Math.min(1f, loud + by / 15f)), true);
    }

    /** The two outer keys; without an icon they skip ten seconds. */
    void setEnds(Drawable left, String leftSays, Drawable right, String rightSays) {
        if (ends[0] == null)
            return;
        Drawable[] icon = { left, right };
        String[] says = { leftSays, rightSays };
        for (int i = 0; i < 2; i++) {
            if (icon[i] != null)
                icon[i].setTint(endInk);
            else
                icon[i] = new Mark(i == 0 ? "-10" : "+10", type, endInk);
            ends[i].setImageDrawable(icon[i]);
            ends[i].setContentDescription(says[i]);
        }
    }

    private ImageView image() {
        ImageView v = new ImageView(getContext());
        v.setScaleType(ImageView.ScaleType.FIT_XY);
        addView(v);
        return v;
    }

    /** @param shape 0 fills its place, 1 is a round key, 2 has no edge */
    private ImageView key(String icon, String says, int color, int shape, Runnable tap) {
        ImageView v = image();
        v.setScaleType(ImageView.ScaleType.FIT_CENTER);
        v.setImageDrawable(new SidePage.Glyph(icon, color, getResources().getDisplayMetrics().density));
        v.setContentDescription(says);
        GradientDrawable mask = new GradientDrawable();
        mask.setColor(0xFFFFFFFF);
        if (shape == 1)
            mask.setShape(GradientDrawable.OVAL);
        v.setBackground(new RippleDrawable(ColorStateList.valueOf(SidePage.alpha(color, 0x33)), null,
                shape == 2 ? null : mask));
        v.setOnClickListener(x -> tap.run());
        return v;
    }

    // ── State ───────────────────────────────────────────────────────────────

    void set(boolean playing, long duration) {
        this.duration = duration;
        if (playing != this.playing) {
            playKey.setImageDrawable(new SidePage.Glyph(playing ? "pause" : "play", LIT,
                    getResources().getDisplayMetrics().density));
            playKey.setContentDescription(playing ? "Pause" : "Play");
        }
        this.playing = playing;
        move();
    }

    void setArt(Bitmap b) {
        art = b;
        round();
    }

    void setPosition(long at) {
        if (held >= 0f)
            return;
        this.at = at;
        move();
    }

    /** The volume of the phone, 0..1. */
    void setVolume(float v) {
        if (grab == LAMPS || Math.abs(v - loud) < 0.001f)
            return;
        loud = v;
        place();
    }

    /** The volume where it can be seen. */
    private void place() {
        if (k <= 0f)
            return;
        lamps.invalidate();
    }

    private float part() {
        return held >= 0f ? held : duration > 0 ? Math.max(0f, Math.min(1f, at / (float) duration)) : 0f;
    }

    /** Puts what follows the song in its place. Changes nothing by itself. */
    private void move() {
        if (k > 0f)
            ring.set(part());
    }

    // ── Places ──────────────────────────────────────────────────────────────

    @Override
    protected void onMeasure(int ws, int hs) {
        int w = MeasureSpec.getSize(ws), h = MeasureSpec.getSize(hs), all = w;
        setMeasuredDimension(w, MeasureSpec.getMode(hs) == MeasureSpec.EXACTLY ? h
                : MeasureSpec.getMode(hs) == MeasureSpec.AT_MOST ? Math.min(h, all) : all);
    }

    /** A key around a centre, with its icon in the middle. */
    private void key(ImageView v, float x, float y, float reach, float icon) {
        int p = Math.round((reach - icon) * k);
        v.setPadding(p, p, p, p);
        put(v, x - reach, y - reach, x + reach, y + reach);
    }

    private void put(View v, float x0, float y0, float x1, float y1) {
        int l = Math.round(left + x0 * k), t = Math.round(top + y0 * k);
        int r = Math.round(left + x1 * k), b = Math.round(top + y1 * k);
        v.measure(MeasureSpec.makeMeasureSpec(r - l, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(b - t, MeasureSpec.EXACTLY));
        v.layout(l, t, r, b);
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        float w = r - l, h = b - t;
        float was = k;
        k = Math.min(w / (1 + 2 * PAD), h / (1 + 2 * PAD));
        if (k <= 1f)
            return;
        left = (w - k) / 2f;
        top = (h - k) / 2f;
        put(plate, -PAD, -PAD, 1 + PAD, 1 + PAD);
        put(face, 0.203f, 0.203f, 0.797f, 0.797f);
        put(shine, 0.203f, 0.203f, 0.797f, 0.797f);
        put(ring, 0.10f, 0.10f, 0.90f, 0.90f);
        put(lamps, 0f, 0.5f, 1f, 1f);
        key(keys[0], 0.5f - 0.145f, 0.665f, 0.068f, 0.036f);
        key(keys[1], 0.5f, 0.685f, 0.078f, 0.047f);
        key(keys[2], 0.5f + 0.145f, 0.665f, 0.068f, 0.036f);
        key(ends[0], 0.5f - ARC, 0.5f, 0.066f, 0.028f);
        key(ends[1], 0.5f + ARC, 0.5f, 0.066f, 0.028f);
        float x = ARC * (float) Math.cos(Math.toRadians(26)), y = ARC * (float) Math.sin(Math.toRadians(26));
        key(less, 0.5f - x, 0.5f + y, 0.062f, 0.024f);
        key(more, 0.5f + x, 0.5f + y, 0.062f, 0.024f);
        if (was != k) {
            dress();
            round();
        }
        move();
        place();
    }

    // ── Paint shop ──────────────────────────────────────────────────────────

    private int job = 0;

    /** Prepares the picture away from the display. */
    private void dress() {
        final int mine = ++job;
        final int width = Math.round(k * (1 + 2 * PAD));
        final Context c = getContext().getApplicationContext();
        StillBlur.run(() -> {
            try {
                final Bitmap base = plate(c, ink, width, false);
                post(() -> {
                    if (mine == job)
                        plate.setImageBitmap(base);
                });
            } catch (Throwable ignored) {
                // Out of memory: the controls stay usable without the picture.
            }
        });
    }

    private int coverJob = 0;

    /** The cover as a disc under the glass. */
    private void round() {
        if (k <= 1f)
            return;
        final int mine = ++coverJob;
        final Bitmap src = art;
        final int size = Math.round(0.594f * k);
        StillBlur.run(() -> {
            try {
                final Bitmap out = disc(src, size, ink);
                final Bitmap over = shine.getDrawable() == null ? sheen(size) : null;
                post(() -> {
                    if (mine != coverJob)
                        return;
                    face.setImageBitmap(out);
                    if (over != null)
                        shine.setImageBitmap(over);
                });
            } catch (Throwable ignored) {
            }
        });
    }

    private static Bitmap disc(Bitmap src, int size, Colors ink) {
        Bitmap out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        float r = size / 2f;
        if (src != null) {
            Bitmap b = src.getConfig() == Bitmap.Config.HARDWARE ? src.copy(Bitmap.Config.ARGB_8888, false) : src;
            // Halved until it is near the size: a large cover would sparkle.
            while (Math.min(b.getWidth(), b.getHeight()) >= size * 2)
                b = Bitmap.createScaledBitmap(b, b.getWidth() / 2, b.getHeight() / 2, true);
            float s = size / (float) Math.min(b.getWidth(), b.getHeight());
            Matrix m = new Matrix();
            m.setScale(s, s);
            m.postTranslate((size - b.getWidth() * s) / 2f, (size - b.getHeight() * s) / 2f);
            BitmapShader x = new BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            x.setLocalMatrix(m);
            p.setShader(x);
            c.drawCircle(r, r, r - 0.5f, p);
            p.setShader(null);
        } else {
            p.setColor(SidePage.mix(ink.bg, ink.accent, 0.35f));
            c.drawCircle(r, r, r - 0.5f, p);
            SidePage.Glyph g = new SidePage.Glyph("music", SidePage.alpha(ink.text, 0xB0), size / 200f);
            int q = Math.round(r * 0.3f), m = Math.round(r);
            g.setBounds(m - q, m - q, m + q, m + q);
            g.draw(c);
        }
        return out;
    }

    /** Glass over the cover: a window reflected at the top, darker rims. */
    private static Bitmap sheen(int size) {
        Bitmap out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        float r = size / 2f;
        p.setShader(new android.graphics.RadialGradient(r, r, r, new int[] { 0, 0, 0x70000000 },
                new float[] { 0f, 0.88f, 1f }, Shader.TileMode.CLAMP));
        c.drawCircle(r, r, r - 0.5f, p);
        // The keys are lit in the lower part of the glass.
        p.setShader(new android.graphics.LinearGradient(0, r * 0.95f, 0, r * 1.75f, 0, 0xC4000000,
                Shader.TileMode.CLAMP));
        c.drawCircle(r, r, r - 0.5f, p);
        Path window = new Path(), away = new Path();
        window.addCircle(r, r, r * 0.965f, Path.Direction.CW);
        away.addCircle(r * 1.55f, r * 1.75f, r * 1.60f, Path.Direction.CW);
        window.op(away, Path.Op.DIFFERENCE);
        p.setShader(new android.graphics.LinearGradient(r * 0.3f, r * 0.2f, r * 1.1f, r * 1.2f, 0x52FFFFFF,
                0x08FFFFFF, Shader.TileMode.CLAMP));
        c.drawPath(window, p);
        return out;
    }

    private static Bitmap load(Context c, int res, int width) {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inScaled = false;
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeResource(c.getResources(), res, o);
        o.inJustDecodeBounds = false;
        o.inSampleSize = 1;
        while (o.outWidth / (o.inSampleSize * 2) >= width)
            o.inSampleSize *= 2;
        return BitmapFactory.decodeResource(c.getResources(), res, o);
    }

    private static void lay(Canvas c, Bitmap b, PorterDuff.Mode mode) {
        Paint p = new Paint(Paint.FILTER_BITMAP_FLAG);
        p.setXfermode(new PorterDuffXfermode(mode));
        c.drawBitmap(b, null, new RectF(0, 0, c.getWidth(), c.getHeight()), p);
    }

    /**
     * The device in the colours of the theme. Worker thread.
     *
     * @param whole also the parts that move, for a still preview
     */
    static Bitmap plate(Context c, Colors ink, int width, boolean whole) {
        Bitmap out = Bitmap.createBitmap(width, width, Bitmap.Config.ARGB_8888);
        Canvas on = new Canvas(out);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        float k = width / (1 + 2 * PAD);
        on.drawColor(ink.body);
        on.save();
        on.translate(PAD * k, PAD * k);
        on.scale(k, k);
        p.setColor(ink.ring);
        on.drawCircle(0.5f, 0.5f, 0.367f, p);
        p.setColor(ink.body);
        on.drawCircle(0.5f, 0.5f, 0.346f, p);
        p.setColor(SidePage.mix(ink.bg, ink.accent, 0.35f));
        on.drawCircle(0.5f, 0.5f, 0.300f, p);
        on.restore();
        lay(on, load(c, R.drawable.deck_speaker_d, width), PorterDuff.Mode.MULTIPLY);
        lay(on, load(c, R.drawable.deck_speaker_s, width), PorterDuff.Mode.ADD);
        if (whole)
            finish(on, ink, k);
        return out;
    }

    private static void finish(Canvas on, Colors ink, float k) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        on.translate(PAD * k, PAD * k);
        int s = Math.round(0.594f * k);
        on.drawBitmap(disc(null, s, ink), 0.203f * k, 0.203f * k, p);
        on.drawBitmap(sheen(s), 0.203f * k, 0.203f * k, p);
        glow(on, p, 0.5f * k, 0.5f * k, k, 0.38f, lamp(ink));
        lamps(on, p, 0.5f * k, 0.5f * k, k, 0.6f, lamp(ink));
        on.scale(k, k);
        glyph(on, "prev", LIT, 0.355f, 0.665f, 0.036f);
        glyph(on, "pause", LIT, 0.5f, 0.685f, 0.047f);
        glyph(on, "next", LIT, 0.645f, 0.665f, 0.036f);
    }

    /** An icon on a canvas scaled to the width of the device. */
    private static void glyph(Canvas c, String name, int color, float x, float y, float r) {
        c.save();
        c.translate(x - r, y - r);
        c.scale(r / 100f, r / 100f);
        SidePage.Glyph g = new SidePage.Glyph(name, color, 1f);
        g.setBounds(0, 0, 200, 200);
        g.draw(c);
        c.restore();
    }

    // ── Light ───────────────────────────────────────────────────────────────

    /** The accent as a lamp: never darker than the ring it shines from. */
    private static int lamp(Colors ink) {
        int c = ink.accent;
        for (int i = 0; i < 6 && SidePage.luminance(c) < 0.30f; i++)
            c = SidePage.mix(c, 0xFFFFFFFF, 0.14f);
        return c;
    }

    private static void glow(Canvas c, Paint p, float x, float y, float k, float part, int color) {
        if (part <= 0f)
            return;
        RectF r = new RectF(x - 0.356f * k, y - 0.356f * k, x + 0.356f * k, y + 0.356f * k);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);
        // Many faint rings make one even halo, without the cost of a blur.
        p.setColor(SidePage.alpha(color, 0x0B));
        for (int i = 0; i < 9; i++) {
            p.setStrokeWidth((0.100f - i * 0.0085f) * k);
            c.drawArc(r, -90, 360 * part, false, p);
        }
        p.setColor(color);
        p.setStrokeWidth(0.018f * k);
        c.drawArc(r, -90, 360 * part, false, p);
        p.setColor(0x80FFFFFF);
        p.setStrokeWidth(0.007f * k);
        c.drawArc(r, -90, 360 * part, false, p);
        p.setStyle(Paint.Style.FILL);
    }

    private static final float ARC = 0.432f;
    private static final int LAMPS_ALL = 19;

    /** Small lights behind the cloth, from 140 to 40 degrees below the glass. */
    private static void lamps(Canvas c, Paint p, float x, float y, float k, float part, int color) {
        float lit = part * LAMPS_ALL;
        for (int i = 0; i < LAMPS_ALL; i++) {
            double a = Math.toRadians(140 - 100f * i / (LAMPS_ALL - 1));
            float cx = x + (float) Math.cos(a) * ARC * k, cy = y + (float) Math.sin(a) * ARC * k;
            float on = Math.max(0f, Math.min(1f, lit - i));
            p.setColor(0x59000000);
            c.drawCircle(cx, cy, 0.0072f * k, p);
            if (on <= 0f)
                continue;
            p.setColor(SidePage.alpha(color, Math.round(0x16 * on)));
            for (int j = 0; j < 4; j++)
                c.drawCircle(cx, cy, (0.024f - j * 0.004f) * k, p);
            p.setColor(SidePage.alpha(color, Math.round(255 * on)));
            c.drawCircle(cx, cy, 0.0085f * k, p);
            p.setColor(SidePage.alpha(0xFFFFFFFF, Math.round(0xA0 * on)));
            c.drawCircle(cx, cy, 0.004f * k, p);
        }
    }

    /** The volume of the speaker. */
    private final class Lamps extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final int color = lamp(ink);

        Lamps(Context c) {
            super(c);
            setContentDescription("Volume");
        }

        @Override
        protected void onDraw(Canvas c) {
            lamps(c, p, getWidth() / 2f, 0f, k, loud, color);
        }
    }

    /** A short word used as an icon. */
    private static final class Mark extends Drawable {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final String s;

        Mark(String s, Typeface t, int color) {
            this.s = s;
            p.setTypeface(Typeface.create(t, Typeface.BOLD));
            p.setColor(color);
            p.setTextAlign(Paint.Align.CENTER);
        }

        @Override
        public void draw(Canvas c) {
            android.graphics.Rect b = getBounds();
            p.setTextSize(b.height() * 0.62f);
            c.drawText(s, b.exactCenterX(), b.exactCenterY() - (p.ascent() + p.descent()) / 2f, p);
        }

        @Override
        public void setAlpha(int a) {
            p.setAlpha(a);
        }

        @Override
        public void setColorFilter(android.graphics.ColorFilter f) {
            p.setColorFilter(f);
        }

        @Override
        public int getOpacity() {
            return android.graphics.PixelFormat.TRANSLUCENT;
        }
    }

    /** The lit part of the ring. Also where the finger moves the song. */
    private final class Ring extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final int color = lamp(ink);
        private float value = -1f;

        Ring(Context c) {
            super(c);
            setContentDescription("Position");
        }

        void set(float v) {
            // One step is about a pixel of the ring.
            if (Math.abs(v - value) < 0.0005f)
                return;
            value = v;
            invalidate();
        }

        @Override
        protected void onDraw(Canvas c) {
            float x = getWidth() / 2f;
            glow(c, p, x, x, k, value, color);
            if (duration > 0) {
                double a = Math.PI * 2 * value - Math.PI / 2;
                p.setColor(0xFFFFFFFF);
                c.drawCircle(x + (float) Math.cos(a) * 0.356f * k, x + (float) Math.sin(a) * 0.356f * k,
                        (held >= 0f ? 0.024f : 0.015f) * k, p);
            }
        }
    }

    // ── Under the finger ────────────────────────────────────────────────────

    /** The part of the device at a point of this view. */
    private int zone(float px, float py) {
        float x = (px - left) / Math.max(1f, k), y = (py - top) / Math.max(1f, k);
        boolean song = duration > 0;
        double r = Math.hypot(x - 0.5f, y - 0.5f);
        if (song && r > 0.29f && r < 0.394f)
            return RING;
        return r >= 0.394f && r < 0.51f && y - 0.5f > 0.25f ? LAMPS : NONE;
    }

    /** True where a drag moves a part of the device and not the screens. */
    boolean ownsTouch(float x, float y) {
        return zone(x, y) != NONE;
    }

    boolean isHeld() {
        return held >= 0f;
    }

    private static float clamp(float v) {
        return Math.max(0f, Math.min(1f, v));
    }

    /** The value a point stands for on the part that is held. */
    private float value(float px, float py) {
        float x = (px - left) / k, y = (py - top) / k;
        switch (grab) {
            case LAMPS:
                return (float) (140 - Math.toDegrees(Math.atan2(y - 0.5f, x - 0.5f))) / 100f;
            default:
                return (float) ((Math.toDegrees(Math.atan2(y - 0.5f, x - 0.5f)) + 450) % 360 / 360);
        }
    }

    private void redraw() {
        move();
        ring.invalidate();
    }

    @Override
    @SuppressLint("ClickableViewAccessibility")
    public boolean onTouchEvent(MotionEvent e) {
        int a = e.getActionMasked();
        if (a == MotionEvent.ACTION_DOWN) {
            grab = k > 1f ? zone(e.getX(), e.getY()) : NONE;
            if (grab == NONE)
                return super.onTouchEvent(e);
        }
        if (grab == NONE)
            return super.onTouchEvent(e);
        boolean sound = grab == LAMPS, end = a == MotionEvent.ACTION_UP;
        if (a == MotionEvent.ACTION_CANCEL) {
            grab = NONE;
            held = -1f;
            redraw();
            return true;
        }
        float v = value(e.getX(), e.getY());
        // Never jumps from the end to the start under the finger.
        if (grab == RING && held >= 0f && Math.abs(v - held) > 0.5f)
            v = held > 0.5f ? 1f : 0f;
        v = clamp(v);
        if (sound) {
            loud = v;
            place();
            if (end)
                grab = NONE;
            listener.volume(v, end);
            return true;
        }
        held = v;
        if (end) {
            at = (long) (v * duration);
            held = -1f;
            grab = NONE;
        }
        redraw();
        listener.seek(v, end);
        return true;
    }
}
