package io.github.spaghettotech.polpo;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.res.ColorStateList;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Outline;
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
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Choreographer;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

/**
 * The players of the music screen: a cassette player with a display, a
 * turntable and a speaker with a ring of light (rebuilt in 1.26.0).
 *
 * <p>The materials come from renders of 3D models without a colour
 * (design/music-decks). Each part gets a colour of the theme, the light of the
 * render multiplies it and the gloss is added on top. That happens once, on a
 * worker thread. While the music plays only small pictures turn, so the device
 * itself is never drawn again.
 *
 * <p>Since 1.30.0 each device carries all of its controls: faders, keys, the
 * line on its display, the arm, the lights in the cloth. Nothing of the page
 * lies beside it.
 */
@SuppressLint("ViewConstructor")
final class MusicDeck extends FrameLayout {

    static final int CLASSIC = 0, CASSETTE = 1, TURNTABLE = 2, ORBIT = 3;
    static final String[] LABELS = { "Classic", "Cassette", "Turntable", "Orbit" };
    static final String[] NOTES = {
            "The cover runs on under the controls. The line between them is the song.",
            "Drag on the display to move in the song. Hold a skip key to wind the tape.",
            "Move the arm, or the line on the display, to move in the song. The fader is the volume.",
            "The ring of light is the song, the lights in the cloth are the volume. The keys are in the glass." };

    interface Listener {
        void previous();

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
        final int body, shell, paper, onPaper, lcd, onLcd, key, onKey, ring, onBody, onCloth;

        Colors(int bg, int text, int accent) {
            this.bg = bg | 0xFF000000;
            this.text = text | 0xFF000000;
            this.accent = accent | 0xFF000000;
            boolean light = SidePage.luminance(this.bg) > 0.4f;
            body = SidePage.mix(this.bg, this.text, light ? 0.10f : 0.24f);
            shell = SidePage.mix(this.bg, this.text, light ? 0.26f : 0.36f);
            paper = SidePage.mix(this.accent, 0xFFFFFFFF, 0.62f);
            onPaper = ink(paper, 0.8f);
            lcd = SidePage.mix(this.accent, 0xFFFFFFFF, light ? 0.45f : 0.12f);
            onLcd = ink(lcd, 0.72f);
            key = SidePage.mix(this.bg, this.text, light ? 0.03f : 0.72f);
            onKey = ink(key, 0.8f);
            ring = SidePage.mix(this.bg, this.text, light ? 0.30f : 0.26f);
            onBody = ink(body, 0.8f);
            onCloth = ink(body, 0.45f);
        }

        /** Dark or light, whichever reads better once the light fell on it. */
        private static int ink(int on, float lit) {
            int seen = SidePage.mix(0xFF000000, on, lit);
            return SidePage.contrast(0xFF0E1116, seen) >= SidePage.contrast(0xFFFFFFFF, seen) ? 0xFF0E1116
                    : 0xFFFFFFFF;
        }

        String id() {
            return bg + "|" + text + "|" + accent;
        }
    }

    // Sizes in units of the width of the device; the renders have a margin.
    private static final float PAD = 0.05f;
    private static final float CX = 0.43f, CY = 0.52f, AX = 0.885f, AY = 0.17f; // record, arm
    private static final float REEL = 0.15f, REEL_Y = 0.71f;
    private static final float KEY_Y = 1.285f; // round keys of the turntable
    private static final float[] KEY_X = { 0.13f, 0.30f, 0.50f, 0.70f, 0.87f };
    private static final float[] KEY_R = { 0.045f, 0.056f, 0.072f, 0.056f, 0.045f };
    private static final int GLASS = 0xFF16181C, LIT = 0xFFF1F4F7;
    private static final int STEEL = 0xFFC6C9CE;

    // What a finger can take hold of.
    private static final int NONE = 0, BAR = 1, ARM = 2, RING = 3, FADER = 4, LAMPS = 5;
    private int grab = NONE;
    private float grabOff;
    private float loud = 0.5f;

    private final int style;
    private final Listener listener;
    private final Colors ink;
    private final ImageView plate;
    private float k; // pixels per unit
    private float left, top;

    private long at, duration;
    private boolean playing, running, posted;
    private float turn; // seconds of movement
    private long last;
    private float held = -1f;
    private Bitmap art;

    // Cassette
    private ImageView tapeL, tapeR, hubL, hubR, glass, down, sticker;
    private FrameLayout window;
    private TextView name, by, clock, whole, paper;
    private TextView vol;
    private Bars bars;
    private ImageView fader;
    private ImageView playKey;
    /** Previous, play, next. */
    private ImageView[] keys;
    private final ImageView[] ends = new ImageView[2];
    private int endInk;
    private final Typeface type;
    // Turntable
    private ImageView label, arm;
    // Orbit
    private ImageView face, shine;
    private Ring ring;
    private Lamps lamps;
    private ImageView less, more;

    MusicDeck(Context c, int style, Typeface type, Colors colors, Listener l) {
        super(c);
        this.style = style;
        listener = l;
        ink = colors;
        this.type = type;
        plate = image();
        Resources r = getResources();
        if (style == CASSETTE) {
            window = new FrameLayout(c);
            window.setOutlineProvider(new ViewOutlineProvider() {
                @Override
                public void getOutline(View v, Outline o) {
                    o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), 0.050f * k);
                }
            });
            window.setClipToOutline(true);
            addView(window);
            tapeL = image(window);
            tapeR = image(window);
            hubL = image(window);
            hubR = image(window);
            sticker = image();
            sticker.setScaleType(ImageView.ScaleType.CENTER_CROP);
            paper = words(type, true, ink.onPaper);
            glass = image();
            glass.setAlpha(0.45f);
            name = words(type, true, ink.onLcd);
            by = words(type, false, ink.onLcd);
            clocks(type, ink.onLcd, ink.onLcd);
            bars = new Bars(c, ink.onLcd);
            addView(bars);
            vol = words(type, true, SidePage.alpha(ink.onBody, 0xC8));
            vol.setText("VOL");
            vol.setLetterSpacing(0.06f);
            fader = image();
            down = image();
            down.setVisibility(INVISIBLE);
            keys(ink.onKey, 0);
        } else if (style == TURNTABLE) {
            label = image();
            fader = image();
            name = words(type, true, LIT);
            by = words(type, false, SidePage.mix(GLASS, LIT, 0.66f));
            clocks(type, LIT, SidePage.mix(GLASS, LIT, 0.66f));
            bars = new Bars(c, lamp(ink));
            addView(bars);
            keys(ink.onKey, 1);
            ends(ink.onKey, 1);
            arm = image();
        } else {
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
    }

    private void clocks(Typeface type, int color, int second) {
        clock = words(type, false, color);
        clock.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        clock.setFontFeatureSettings("tnum");
        clock.setEllipsize(null);
        whole = words(type, false, second);
        whole.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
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

    private static float tall(int style) {
        return style == CASSETTE ? 1.50f : style == TURNTABLE ? 1.42f : 1f;
    }

    /** Height for a width of 1, margins included. */
    static float ratio(int style) {
        return (tall(style) + 2 * PAD) / (1 + 2 * PAD);
    }

    private ImageView image() {
        return image(this);
    }

    private ImageView image(FrameLayout in) {
        ImageView v = new ImageView(getContext());
        v.setScaleType(ImageView.ScaleType.FIT_XY);
        in.addView(v);
        return v;
    }

    private TextView words(Typeface t, boolean strong, int color) {
        TextView v = new TextView(getContext());
        v.setTypeface(strong ? Typeface.create(t, Typeface.BOLD) : t);
        v.setTextColor(color);
        v.setIncludeFontPadding(false);
        v.setSingleLine(true);
        v.setEllipsize(TextUtils.TruncateAt.END);
        v.setGravity(Gravity.CENTER_VERTICAL);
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

    private static void put(TextView v, String s) {
        if (!s.contentEquals(v.getText()))
            v.setText(s);
    }

    void set(String title, String artist, boolean playing, long duration) {
        this.duration = duration;
        if (name != null) {
            put(name, title);
            put(by, artist);
            put(whole, duration > 0 ? time(duration) : "Live");
        }
        if (playing != this.playing) {
            playKey.setImageDrawable(new SidePage.Glyph(playing ? "pause" : "play", style == ORBIT ? LIT : ink.onKey,
                    getResources().getDisplayMetrics().density));
            playKey.setContentDescription(playing ? "Pause" : "Play");
        }
        if (style == CASSETTE) {
            put(paper, title);
            down.setVisibility(playing ? VISIBLE : INVISIBLE);
        }
        this.playing = playing;
        beat();
    }

    void setArt(Bitmap b) {
        art = b;
        if (style == CASSETTE)
            sticker.setImageBitmap(b);
        else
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
        if (grab == FADER || grab == LAMPS || Math.abs(v - loud) < 0.001f)
            return;
        loud = v;
        place();
    }

    /** The volume where it can be seen. */
    private void place() {
        if (k <= 0f)
            return;
        if (style == CASSETTE)
            fader.setTranslationX(loud * 0.64f * k);
        else if (style == TURNTABLE)
            fader.setTranslationY(-loud * 0.235f * k);
        else
            lamps.invalidate();
    }

    private float part() {
        return held >= 0f ? held : duration > 0 ? Math.max(0f, Math.min(1f, at / (float) duration)) : 0f;
    }

    /** Puts what follows the song in its place. Changes nothing by itself. */
    private void move() {
        if (k <= 0f)
            return;
        float p = part();
        if (clock != null) {
            put(clock, time(held >= 0f ? (long) (held * duration) : at));
            bars.set(p);
        }
        if (style == CASSETTE) {
            // The tape keeps its area while it changes side.
            float r0 = 0.055f, r1 = 0.19f, a = r0 * r0, b = r1 * r1;
            scale(tapeL, (float) Math.sqrt(a + (b - a) * (1 - p)) / 0.2f);
            scale(tapeR, (float) Math.sqrt(a + (b - a) * p) / 0.2f);
        } else if (style == TURNTABLE)
            arm.setRotation(duration > 0 ? 10.2f + 24f * p : 16f);
        else
            ring.set(p);
    }

    private static void scale(View v, float s) {
        // Less than a tenth of a pixel is not worth a frame.
        if (Math.abs(v.getScaleX() - s) < 0.0006f)
            return;
        v.setScaleX(s);
        v.setScaleY(s);
    }

    private static String time(long ms) {
        long s = Math.max(0, ms) / 1000;
        return s >= 3600 ? String.format(java.util.Locale.US, "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60)
                : String.format(java.util.Locale.US, "%d:%02d", s / 60, s % 60);
    }

    /** Moves only while it can be seen. */
    void run(boolean on) {
        running = on;
        beat();
    }

    private final Choreographer.FrameCallback frame = new Choreographer.FrameCallback() {
        @Override
        public void doFrame(long now) {
            posted = false;
            if (!running || !playing || !isShown())
                return;
            // Thirty steps a second are enough for slow reels.
            if (now - last >= 30_000_000L) {
                turn += last == 0 ? 0f : Math.min(0.1f, (now - last) / 1e9f);
                last = now;
                if (style == TURNTABLE)
                    label.setRotation(turn * 200f % 360f);
                else {
                    hubL.setRotation(-turn * 75f % 360f);
                    hubR.setRotation(-turn * 75f % 360f);
                }
            }
            beat();
        }
    };

    private void beat() {
        if (posted || style == ORBIT || !running || !playing)
            return;
        posted = true;
        Choreographer.getInstance().postFrameCallback(frame);
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        beat();
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        Choreographer.getInstance().removeFrameCallback(frame);
        posted = false;
    }

    // ── Places ──────────────────────────────────────────────────────────────

    @Override
    protected void onMeasure(int ws, int hs) {
        int w = MeasureSpec.getSize(ws), h = MeasureSpec.getSize(hs), all = Math.round(w * ratio(style));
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

    private void size(TextView v, float s) {
        if (Math.abs(v.getTextSize() - s * k) > 0.5f)
            v.setTextSize(TypedValue.COMPLEX_UNIT_PX, s * k);
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        float w = r - l, h = b - t, tall = tall(style);
        float was = k;
        k = Math.min(w / (1 + 2 * PAD), h / (tall + 2 * PAD));
        if (k <= 1f)
            return;
        left = (w - k) / 2f;
        top = (h - tall * k) / 2f;
        put(plate, -PAD, -PAD, 1 + PAD, tall + PAD);
        if (style == CASSETTE) {
            size(name, 0.058f);
            size(by, 0.042f);
            size(clock, 0.105f);
            size(whole, 0.040f);
            size(paper, 0.046f);
            put(name, 0.105f, 0.095f, 0.58f, 0.175f);
            put(by, 0.105f, 0.170f, 0.58f, 0.235f);
            put(clock, 0.56f, 0.090f, 0.895f, 0.215f);
            put(bars, 0.105f, 0.262f, 0.76f, 0.315f);
            put(whole, 0.76f, 0.255f, 0.895f, 0.322f);
            put(sticker, 0.155f, 0.528f, 0.245f, 0.618f);
            put(paper, 0.268f, 0.528f, 0.845f, 0.618f);
            put(window, 0.272f, 0.654f, 0.728f, 0.766f);
            float x = 0.5f - 0.272f, y = REEL_Y - 0.654f;
            inside(tapeL, x - REEL, y, 0.2f);
            inside(tapeR, x + REEL, y, 0.2f);
            inside(hubL, x - REEL, y, 0.05f);
            inside(hubR, x + REEL, y, 0.05f);
            put(glass, 0.07f, 0.40f, 0.93f, 1.05f);
            float kw = 0.86f / 3;
            put(down, 0.07f + kw - 0.01f, 1.09f, 0.07f + 2 * kw + 0.01f, 1.28f);
            // Only the well of the keys: the rim around it has another colour.
            down.setClipBounds(new android.graphics.Rect(0, Math.round(0.013f * k), down.getWidth(),
                    Math.round(0.177f * k)));
            int px = Math.round((kw - 0.095f) / 2 * k), py = Math.round(0.0275f * k);
            for (int i = 0; i < 3; i++) {
                keys[i].setPadding(px, py, px, py);
                put(keys[i], 0.07f + i * kw + 0.006f, 1.11f, 0.07f + (i + 1) * kw - 0.006f, 1.26f);
            }
            size(vol, 0.036f);
            put(vol, 0.082f, 1.345f, 0.19f, 1.425f);
            put(fader, 0.245f - 0.08f, 1.385f - 0.08f, 0.245f + 0.08f, 1.385f + 0.08f);
        } else if (style == TURNTABLE) {
            size(name, 0.048f);
            size(by, 0.034f);
            size(clock, 0.058f);
            size(whole, 0.034f);
            put(name, 0.105f, 1.014f, 0.68f, 1.073f);
            put(by, 0.105f, 1.073f, 0.68f, 1.117f);
            put(clock, 0.69f, 1.012f, 0.895f, 1.075f);
            put(whole, 0.69f, 1.073f, 0.895f, 1.117f);
            put(bars, 0.105f, 1.123f, 0.895f, 1.153f);
            put(fader, AX - 0.08f, 0.915f - 0.08f, AX + 0.08f, 0.915f + 0.08f);
            ImageView[] row = { ends[0], keys[0], keys[1], keys[2], ends[1] };
            for (int i = 0; i < 5; i++)
                key(row[i], KEY_X[i], KEY_Y, KEY_R[i] + (i == 2 ? 0f : 0.012f), i == 2 ? 0.036f
                        : i % 4 == 0 ? 0.024f : 0.030f);
            put(label, CX - 0.138f, CY - 0.138f, CX + 0.138f, CY + 0.138f);
            put(arm, AX - 0.09f, AY - 0.17f, AX + 0.09f, AY + 0.62f);
            arm.setPivotX(0.09f * k);
            arm.setPivotY(0.17f * k);
        } else {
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
        }
        if (was != k) {
            dress();
            round();
        }
        move();
        place();
    }

    private void inside(View v, float x, float y, float r) {
        int s = Math.round(2 * r * k);
        v.measure(MeasureSpec.makeMeasureSpec(s, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(s, MeasureSpec.EXACTLY));
        int l = Math.round((x - r) * k), t = Math.round((y - r) * k);
        v.layout(l, t, l + s, t + s);
        v.setPivotX(s / 2f);
        v.setPivotY(s / 2f);
    }

    // ── Paint shop ──────────────────────────────────────────────────────────

    private int job = 0;

    /** Prepares every picture away from the display, then shows them together. */
    private void dress() {
        final int mine = ++job;
        final float k = this.k;
        final Context c = getContext().getApplicationContext();
        StillBlur.run(() -> {
            try {
                final Bitmap base = plate(c, style, ink, Math.round(k * (1 + 2 * PAD)), false);
                final Bitmap one, two, three, four, grip = style == ORBIT ? null : grip(c, style, k);
                if (style == CASSETTE) {
                    one = part(c, R.drawable.deck_tape_d, R.drawable.deck_tape_s, Math.round(0.4f * k), 0xFF4A3024);
                    two = part(c, R.drawable.deck_reel_d, R.drawable.deck_reel_s, Math.round(0.1f * k), 0xFFF1EEE6);
                    three = part(c, 0, R.drawable.deck_glass_s, Math.round(0.86f * k), 0);
                    four = part(c, R.drawable.deck_walkdown_d, R.drawable.deck_walkdown_s,
                            Math.round((0.86f / 3 + 0.02f) * k), ink.key);
                } else if (style == TURNTABLE) {
                    one = part(c, R.drawable.deck_arm_d, R.drawable.deck_arm_s, Math.round(0.18f * k), 0xFF26282C);
                    two = three = four = null;
                } else
                    one = two = three = four = null;
                post(() -> {
                    if (mine != job)
                        return;
                    plate.setImageBitmap(base);
                    if (fader != null)
                        fader.setImageBitmap(grip);
                    if (style == CASSETTE) {
                        tapeL.setImageBitmap(one);
                        tapeR.setImageBitmap(one);
                        hubL.setImageBitmap(two);
                        hubR.setImageBitmap(two);
                        glass.setImageBitmap(three);
                        down.setImageBitmap(four);
                    } else if (style == TURNTABLE)
                        arm.setImageBitmap(one);
                });
            } catch (Throwable ignored) {
                // Out of memory: the controls stay usable without the picture.
            }
        });
    }

    private static Bitmap grip(Context c, int style, float k) {
        return style == CASSETTE ? part(c, R.drawable.deck_capw_d, R.drawable.deck_capw_s, Math.round(0.16f * k), STEEL)
                : part(c, R.drawable.deck_cap_d, R.drawable.deck_cap_s, Math.round(0.16f * k), STEEL);
    }

    private int coverJob = 0;

    /** The cover as a disc: on the record, or under the glass. */
    private void round() {
        if (style == CASSETTE || k <= 1f)
            return;
        final int mine = ++coverJob;
        final Bitmap src = art;
        final int size = Math.round((style == TURNTABLE ? 0.276f : 0.594f) * k);
        final ImageView to = style == TURNTABLE ? label : face;
        StillBlur.run(() -> {
            try {
                final Bitmap out = disc(src, size, style == TURNTABLE, ink);
                final Bitmap over = style == ORBIT && shine.getDrawable() == null ? sheen(size) : null;
                post(() -> {
                    if (mine != coverJob)
                        return;
                    to.setImageBitmap(out);
                    if (over != null)
                        shine.setImageBitmap(over);
                });
            } catch (Throwable ignored) {
            }
        });
    }

    private static Bitmap disc(Bitmap src, int size, boolean record, Colors ink) {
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
            p.setColor(record ? ink.paper : SidePage.mix(ink.bg, ink.accent, 0.35f));
            c.drawCircle(r, r, r - 0.5f, p);
            if (record) {
                // Printed lines, so the turning can be seen.
                p.setColor(SidePage.alpha(ink.onPaper, 0xB0));
                c.drawRect(r * 0.62f, r * 0.40f, r * 1.38f, r * 0.46f, p);
                c.drawRect(r * 0.74f, r * 0.54f, r * 1.26f, r * 0.58f, p);
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(r * 0.015f);
                c.drawCircle(r, r, r * 0.9f, p);
                p.setStyle(Paint.Style.FILL);
            } else {
                SidePage.Glyph g = new SidePage.Glyph("music", SidePage.alpha(ink.text, 0xB0), size / 200f);
                int q = Math.round(r * 0.3f), m = Math.round(r);
                g.setBounds(m - q, m - q, m + q, m + q);
                g.draw(c);
            }
        }
        if (record) {
            p.setColor(0x59000000);
            c.drawCircle(r, r, r * 0.068f, p);
            p.setShader(new android.graphics.LinearGradient(0, r * 0.95f, 0, r * 1.05f, 0xFFF4F5F6, 0xFF8D9197,
                    Shader.TileMode.CLAMP));
            p.setColor(0xFFFFFFFF);
            c.drawCircle(r, r, r * 0.046f, p);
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

    /** One render in one colour. */
    private static Bitmap part(Context c, int light, int gloss, int width, int color) {
        Bitmap s = load(c, gloss, width);
        int h = Math.max(1, Math.round(width * s.getHeight() / (float) s.getWidth()));
        Bitmap out = Bitmap.createBitmap(Math.max(1, width), h, Bitmap.Config.ARGB_8888);
        Canvas on = new Canvas(out);
        if (light != 0) {
            on.drawColor(color);
            lay(on, load(c, light, width), PorterDuff.Mode.MULTIPLY);
        }
        lay(on, s, PorterDuff.Mode.ADD);
        return out;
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
    static Bitmap plate(Context c, int style, Colors ink, int width, boolean whole) {
        int light = style == CASSETTE ? R.drawable.deck_walk_d
                : style == TURNTABLE ? R.drawable.deck_table_d : R.drawable.deck_speaker_d;
        int gloss = style == CASSETTE ? R.drawable.deck_walk_s
                : style == TURNTABLE ? R.drawable.deck_table_s : R.drawable.deck_speaker_s;
        Bitmap out = Bitmap.createBitmap(width, Math.round(width * ratio(style)), Bitmap.Config.ARGB_8888);
        Canvas on = new Canvas(out);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        float k = width / (1 + 2 * PAD);
        on.drawColor(ink.body);
        on.save();
        on.translate(PAD * k, PAD * k);
        on.scale(k, k);
        if (style == CASSETTE) {
            box(on, p, 0.068f, 0.068f, 0.932f, 0.352f, 0.030f, ink.lcd);
            box(on, p, 0.068f, 0.398f, 0.932f, 1.052f, 0.047f, SidePage.mix(ink.shell, 0xFF000000, 0.35f));
            box(on, p, 0.100f, 0.470f, 0.900f, 0.980f, 0.024f, ink.shell);
            box(on, p, 0.135f, 0.505f, 0.865f, 0.835f, 0.014f, ink.paper);
            box(on, p, 0.262f, 0.644f, 0.738f, 0.776f, 0.060f, ink.shell);
            box(on, p, 0.272f, 0.654f, 0.728f, 0.766f, 0.050f, 0xFF26282D);
            box(on, p, 0.062f, 1.102f, 0.938f, 1.268f, 0.026f, ink.key);
        } else if (style == TURNTABLE) {
            p.setColor(0xFF1B1B1D);
            on.drawCircle(CX, CY, 0.415f, p);
            box(on, p, 0.068f, 0.998f, 0.932f, 1.167f, 0.024f, GLASS);
            p.setColor(ink.key);
            for (int i = 0; i < 5; i++)
                on.drawCircle(KEY_X[i], KEY_Y, KEY_R[i], p);
        } else {
            p.setColor(ink.ring);
            on.drawCircle(0.5f, 0.5f, 0.367f, p);
            p.setColor(ink.body);
            on.drawCircle(0.5f, 0.5f, 0.346f, p);
            p.setColor(SidePage.mix(ink.bg, ink.accent, 0.35f));
            on.drawCircle(0.5f, 0.5f, 0.300f, p);
        }
        on.restore();
        lay(on, load(c, light, width), PorterDuff.Mode.MULTIPLY);
        lay(on, load(c, gloss, width), PorterDuff.Mode.ADD);
        if (whole)
            finish(c, on, style, ink, k);
        return out;
    }

    private static void box(Canvas c, Paint p, float l, float t, float r, float b, float round, int color) {
        p.setColor(color);
        c.drawRoundRect(l, t, r, b, round, round, p);
    }

    private static void finish(Context c, Canvas on, int style, Colors ink, float k) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        on.translate(PAD * k, PAD * k);
        if (style == CASSETTE) {
            Bitmap hub = part(c, R.drawable.deck_reel_d, R.drawable.deck_reel_s, Math.round(0.1f * k), 0xFFF1EEE6);
            on.save();
            Path w = new Path();
            w.addRoundRect(0.272f * k, 0.654f * k, 0.728f * k, 0.766f * k, 0.05f * k, 0.05f * k,
                    Path.Direction.CW);
            on.clipPath(w);
            p.setColor(0xFF4A3024);
            on.drawCircle((0.5f - REEL) * k, REEL_Y * k, 0.15f * k, p);
            on.drawCircle((0.5f + REEL) * k, REEL_Y * k, 0.12f * k, p);
            for (int i = -1; i <= 1; i += 2)
                on.drawBitmap(hub, (0.5f + i * REEL - 0.05f) * k, (REEL_Y - 0.05f) * k, p);
            on.restore();
            float cap = 0.08f * k;
            on.drawBitmap(grip(c, style, k), 0.63f * k - cap, 1.385f * k - cap, p);
            on.scale(k, k);
            for (int i = 0; i < 3; i++)
                glyph(on, i == 0 ? "prev" : i == 1 ? "pause" : "next", ink.onKey, 0.07f + (i + 0.5f) * 0.86f / 3, 1.185f,
                        0.045f);
            box(on, p, 0.105f, 0.115f, 0.46f, 0.150f, 0.01f, ink.onLcd);
            box(on, p, 0.105f, 0.180f, 0.36f, 0.205f, 0.01f, SidePage.alpha(ink.onLcd, 0xA0));
            box(on, p, 0.66f, 0.105f, 0.895f, 0.205f, 0.01f, ink.onLcd);
            box(on, p, 0.105f, 0.270f, 0.895f, 0.305f, 0.006f, SidePage.alpha(ink.onLcd, 0x38));
            box(on, p, 0.105f, 0.270f, 0.44f, 0.305f, 0.006f, ink.onLcd);
        } else if (style == TURNTABLE) {
            on.drawBitmap(disc(null, Math.round(0.276f * k), true, ink), (CX - 0.138f) * k, (CY - 0.138f) * k, p);
            Bitmap arm = part(c, R.drawable.deck_arm_d, R.drawable.deck_arm_s, Math.round(0.18f * k), 0xFF26282C);
            on.save();
            on.rotate(19f, AX * k, AY * k);
            on.drawBitmap(arm, (AX - 0.09f) * k, (AY - 0.17f) * k, p);
            on.restore();
            float cap = 0.08f * k;
            on.drawBitmap(grip(c, style, k), AX * k - cap, 0.78f * k - cap, p);
            on.scale(k, k);
            box(on, p, 0.105f, 1.030f, 0.48f, 1.060f, 0.008f, LIT);
            box(on, p, 0.105f, 1.080f, 0.36f, 1.102f, 0.008f, SidePage.alpha(LIT, 0xA0));
            box(on, p, 0.105f, 1.132f, 0.895f, 1.142f, 0.005f, SidePage.alpha(lamp(ink), 0x40));
            box(on, p, 0.105f, 1.132f, 0.40f, 1.142f, 0.005f, lamp(ink));
            for (int i = 1; i < 4; i++)
                glyph(on, i == 1 ? "prev" : i == 2 ? "pause" : "next", ink.onKey, KEY_X[i], KEY_Y, i == 2 ? 0.040f : 0.032f);
        } else {
            int s = Math.round(0.594f * k);
            on.drawBitmap(disc(null, s, false, ink), 0.203f * k, 0.203f * k, p);
            on.drawBitmap(sheen(s), 0.203f * k, 0.203f * k, p);
            glow(on, p, 0.5f * k, 0.5f * k, k, 0.38f, lamp(ink));
            lamps(on, p, 0.5f * k, 0.5f * k, k, 0.6f, lamp(ink));
            on.scale(k, k);
            glyph(on, "prev", LIT, 0.355f, 0.665f, 0.036f);
            glyph(on, "pause", LIT, 0.5f, 0.685f, 0.047f);
            glyph(on, "next", LIT, 0.645f, 0.665f, 0.036f);
        }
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

    // ── The song on a display: blocks, or a fine line ───────────────────────

    private final class Bars extends View {
        private static final int N = 34;
        private final Paint p = new Paint();
        private final int color;
        private int lit = -1;

        Bars(Context c, int color) {
            super(c);
            this.color = color;
            p.setAntiAlias(style == TURNTABLE);
            setContentDescription("Position");
        }

        void set(float part) {
            // One step of the line is one pixel.
            int n = Math.round(part * (style == CASSETTE ? N : getWidth()));
            if (n == lit)
                return;
            lit = n;
            invalidate();
        }

        @Override
        protected void onDraw(Canvas c) {
            if (style == TURNTABLE) {
                float y = getHeight() / 2f, t = 0.004f * k, r = (held >= 0f ? 0.013f : 0.009f) * k;
                p.setColor(SidePage.alpha(color, 0x48));
                c.drawRoundRect(0, y - t, getWidth(), y + t, t, t, p);
                p.setColor(color);
                c.drawRoundRect(0, y - t, lit, y + t, t, t, p);
                if (duration > 0)
                    c.drawCircle(Math.max(r, Math.min(getWidth() - r, lit)), y, r, p);
                return;
            }
            float w = getWidth() / (float) N;
            for (int i = 0; i < N; i++) {
                p.setColor(i < lit ? color : SidePage.alpha(color, 0x26));
                c.drawRect(i * w, 0, (i + 0.7f) * w, getHeight(), p);
            }
        }
    }

    // ── Under the finger ────────────────────────────────────────────────────

    /** The part of the device at a point of this view. */
    private int zone(float px, float py) {
        float x = (px - left) / Math.max(1f, k), y = (py - top) / Math.max(1f, k);
        boolean song = duration > 0;
        if (style == CASSETTE)
            return x > 0.17f && x < 0.97f && y > 1.29f && y < 1.48f ? FADER
                    : song && x > 0.06f && x < 0.94f && y > 0.235f && y < 0.375f ? BAR : NONE;
        if (style == TURNTABLE) {
            if (x > 0.80f && x < 0.97f && y > 0.62f && y < 0.98f)
                return FADER;
            if (!song)
                return NONE;
            if (x > 0.06f && x < 0.94f && y > 0.985f && y < 1.18f)
                return BAR;
            // Along the arm, more generous at its head.
            double a = Math.toRadians(arm.getRotation() + 1.7f);
            double dx = x - AX, dy = y - AY, along = -dx * Math.sin(a) + dy * Math.cos(a);
            double off = Math.abs(dx * Math.cos(a) + dy * Math.sin(a));
            return along > 0.20 && along < 0.66 && off < (along > 0.42 ? 0.085 : 0.05) ? ARM : NONE;
        }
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
            case BAR:
                return style == CASSETTE ? (x - 0.105f) / 0.655f : (x - 0.105f) / 0.79f;
            case ARM:
                return (float) ((Math.toDegrees(Math.atan2(AX - x, y - AY)) - 11.9) / 24);
            case FADER:
                return style == CASSETTE ? (x - 0.245f) / 0.64f : (0.915f - y) / 0.235f;
            case LAMPS:
                return (float) (140 - Math.toDegrees(Math.atan2(y - 0.5f, x - 0.5f))) / 100f;
            default:
                return (float) ((Math.toDegrees(Math.atan2(y - 0.5f, x - 0.5f)) + 450) % 360 / 360);
        }
    }

    private void redraw() {
        move();
        if (bars != null)
            bars.invalidate();
        if (ring != null)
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
            // A part taken near its place does not jump under the finger.
            float is = grab == FADER ? loud : part(), at = value(e.getX(), e.getY());
            grabOff = grab == ARM || grab == FADER && Math.abs(is - at) < 0.16f ? is - at : 0f;
        }
        if (grab == NONE)
            return super.onTouchEvent(e);
        boolean sound = grab == FADER || grab == LAMPS, end = a == MotionEvent.ACTION_UP;
        if (a == MotionEvent.ACTION_CANCEL) {
            grab = NONE;
            held = -1f;
            redraw();
            return true;
        }
        float v = value(e.getX(), e.getY()) + grabOff;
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
