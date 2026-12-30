package io.github.spaghettotech.polpo;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.view.animation.LinearInterpolator;

/**
 * Motion of the floating windows (1.22.0). One clock drives position, clip and
 * a drawing laid over the window; the drawing may also erase parts of the
 * window, which lives in its own layer while it moves. At rest nothing is left
 * behind: no layer, no clip, no overlay.
 */
final class WindowMotion {

    static final String AUTO = "auto";
    static final String NONE = "none";

    /** Stored values; the first six exist since 1.x and keep their names. */
    static final String[] VALUES = { AUTO, "smooth", "zoom", "slide", "fold", "iris",
            "vacuum", "comic", "cyber_glitch", "neon_scan", "hologram", "pixels",
            "swing", "drop", "lift", "roll", "wipe", "blinds", NONE };
    static final String[] LABELS = { "Theme", "Smooth", "Pop", "Slide", "Fold", "Iris",
            "Vacuum", "Comic", "Glitch", "CRT", "Hologram", "Pixels",
            "Swing", "Drop", "Lift", "Roll", "Wipe", "Blinds", "Off" };
    static final String[] NOTES = {
            "Follows the theme: special themes bring their own motion, the others use Smooth.",
            "A soft rise that settles without a bounce.",
            "Springs up a little past its size and settles.",
            "Comes in from the side and brakes softly.",
            "Unfolds from its top edge like a sheet of paper.",
            "Opens as a circle from the centre, like a camera lens.",
            "Pours out of the screen edge through a funnel and is sucked back into it.",
            "Slams onto the page out of printed dots.",
            "A short signal fault: thin torn lines, then a clean picture.",
            "Old television: a bright line that opens into the picture.",
            "Lines of light build the window from the bottom up.",
            "Builds up block by block.",
            "Hangs from its top edge and swings until it is still.",
            "Falls into place and bounces once.",
            "Rises from lying flat, like a card picked up from a table.",
            "Unrolls downwards like a blind.",
            "A slanted edge with a line of light uncovers it.",
            "Slats open one after the other, from the top.",
            "No motion: windows appear and disappear at once." };

    private WindowMotion() {
    }

    static String normalize(String value) {
        for (String v : VALUES)
            if (v.equals(value))
                return v;
        return AUTO;
    }

    static int indexOf(String value) {
        for (int i = 0; i < VALUES.length; i++)
            if (VALUES[i].equals(value))
                return i;
        return 0;
    }

    /** The style really played: "Theme" depends on the skin that is on. */
    static String resolve(String style) {
        if (!AUTO.equals(style))
            return style;
        int skin = LcdSkin.active;
        return skin == LcdSkin.POCKET ? "pixels" : skin == LcdSkin.CHRONO ? "neon_scan"
                : skin == LcdSkin.MALL ? "zoom" : skin == LcdSkin.COMIC ? "slide"
                        : LcdSkin.sheet(skin) ? "lift" : skin == LcdSkin.ANALOG ? "iris"
                                : LcdSkin.cyber(skin) ? "wipe" : skin == LcdSkin.GLASS ? "zoom" : "smooth";
    }

    /** Milliseconds of an entrance at normal speed. */
    private static long time(String style) {
        switch (style) {
            case "zoom":
                return 380;
            case "slide":
                return 320;
            case "swing":
                return 620;
            case "drop":
                return 480;
            case "lift":
                return 400;
            case "roll":
            case "wipe":
                return 340;
            case "blinds":
                return 380;
            case "fold":
                return 360;
            case "comic":
                return 340;
            case "cyber_glitch":
                return 280;
            case "neon_scan":
                return 330;
            case "hologram":
                return 420;
            case "iris":
            case "vacuum":
            case "pixels":
                return 320;
            default:
                return 230;
        }
    }

    /**
     * Plays one transition.
     *
     * @param side  +1 for the right side of the screen, -1 for the dock side
     * @param speed time factor, 1 is normal
     * @param shape outline of the window, null for a plain rectangle
     * @param frame called after every step, may be null
     * @param end   called when it finished, not when it was cancelled
     */
    static void play(View v, String chosen, boolean enter, int side, float speed, int accent,
            Path shape, Runnable frame, Runnable end) {
        cancel(v);
        final String style = resolve(chosen);
        rest(v);
        if (NONE.equals(style) || !ValueAnimator.areAnimatorsEnabled()) {
            if (end != null)
                end.run();
            return;
        }
        final Fx fx = hasFx(style) ? new Fx(style, enter, accent, shape, v) : null;
        if (fx != null)
            v.getOverlay().add(fx);
        v.setLayerType(View.LAYER_TYPE_HARDWARE, null);
        int[] at = new int[2];
        v.getLocationOnScreen(at);
        final float screenX = at[0];
        ValueAnimator a = ValueAnimator.ofFloat(0f, 1f);
        a.setInterpolator(new LinearInterpolator());
        a.setDuration(Math.max(60L, Math.round(time(style) * (enter ? 1f : 0.72f) * speed)));
        a.addUpdateListener(x -> {
            float t = (float) x.getAnimatedValue();
            step(v, style, t, enter, side, screenX);
            if (fx != null)
                fx.at(t);
            if (frame != null)
                frame.run();
        });
        a.addListener(new AnimatorListenerAdapter() {
            private boolean cancelled;

            @Override
            public void onAnimationCancel(Animator animation) {
                cancelled = true;
            }

            @Override
            public void onAnimationEnd(Animator animation) {
                v.setTag(R.id.tag_window_motion, null);
                if (fx != null)
                    v.getOverlay().remove(fx);
                v.setLayerType(View.LAYER_TYPE_NONE, null);
                if (!cancelled && !enter && end != null)
                    end.run();
                rest(v);
                if (!cancelled && enter && end != null)
                    end.run();
            }
        });
        v.setTag(R.id.tag_window_motion, a);
        step(v, style, 0f, enter, side, screenX);
        a.start();
    }

    /** Stops whatever moves the window and puts it at rest. */
    static void cancel(View v) {
        if (v == null)
            return;
        v.animate().cancel();
        Object a = v.getTag(R.id.tag_window_motion);
        if (a instanceof ValueAnimator)
            ((ValueAnimator) a).cancel();
    }

    private static void rest(View v) {
        v.setPivotX(v.getWidth() / 2f);
        v.setPivotY(v.getHeight() / 2f);
        v.setTranslationX(0f);
        v.setTranslationY(0f);
        v.setScaleX(1f);
        v.setScaleY(1f);
        v.setRotation(0f);
        v.setRotationX(0f);
        v.setRotationY(0f);
        v.setAlpha(1f);
        v.setClipBounds(null);
    }

    private static float out(float t, int power) {
        return 1f - (float) Math.pow(1f - t, power);
    }

    private static float clamp(float v) {
        return Math.max(0f, Math.min(1f, v));
    }

    /** Repeatable noise in -1..1. */
    private static float noise(int i) {
        int h = i * 374761393 + 668265263;
        h = (h ^ (h >>> 13)) * 1274126177;
        return ((h >>> 16) & 0xFFFF) / 32767.5f - 1f;
    }

    private static final Rect clip = new Rect();

    /** Pose at t (0..1). Entrances end, and exits start, exactly at rest. */
    private static void step(View v, String style, float t, boolean enter, int side, float screenX) {
        float d = v.getResources().getDisplayMetrics().density;
        float w = v.getWidth(), h = v.getHeight();
        switch (style) {
            case "zoom": {
                float s;
                if (enter) {
                    double q = Math.exp(-6.5 * t) * (1 - t);
                    s = 1f - 0.45f * (float) (q * Math.cos(11 * t));
                    float wob = 0.015f * (float) (q * Math.sin(17 * t));
                    v.setScaleX(s + wob);
                    v.setScaleY(s - wob);
                    v.setAlpha(clamp(t * 5f));
                } else {
                    // A short swell before it bursts.
                    s = 1f + 0.05f * (float) Math.sin(Math.min(1f, t * 2.2f) * Math.PI) - 0.45f * t * t * t;
                    v.setScaleX(s);
                    v.setScaleY(s);
                    v.setAlpha(clamp((1f - t) * 2.4f));
                }
                break;
            }
            case "slide": {
                float e = enter ? 1f - out(t, 4) : t * t * t;
                float over = enter ? (float) Math.sin(t * Math.PI) * 0.018f * (t > 0.5f ? 1 : 0) * (1 - t) * 4 : 0f;
                v.setTranslationX(side * w * (e * 0.95f - over));
                v.setRotation(side * 1.2f * e);
                v.setAlpha(clamp((1f - e) * 3f));
                break;
            }
            case "fold": {
                v.setCameraDistance(d * 2600);
                v.setPivotY(0f);
                float e = enter ? (float) (Math.exp(-5.5 * t) * Math.cos(8.5 * t)) * (1 - t) : t * t;
                v.setRotationX(-88f * e);
                v.setAlpha(clamp(enter ? t * 6f : (1f - t) * 5f));
                break;
            }
            case "vacuum": {
                float p = enter ? 1f - out(t, 2) : t;
                float ex = p * p * (3 - 2 * p), ey = clamp(p * 1.5f);
                ey = ey * ey * (3 - 2 * ey);
                v.setPivotX(0f);
                v.setPivotY(h * 0.16f);
                v.setTranslationX(-(screenX + 2 * d) * ex * ex);
                v.setScaleX(1f - 0.95f * ex * ex);
                v.setScaleY(1f - 0.45f * ey); // the funnel does the rest
                v.setAlpha(clamp((1f - p) * 5f));
                break;
            }
            case "comic": {
                if (enter) {
                    float e = clamp(t / 0.55f);
                    float s = 1.16f - 0.16f * e * e;
                    if (t > 0.55f)
                        s -= 0.02f * (float) Math.sin((t - 0.55f) / 0.45f * Math.PI);
                    v.setScaleX(s);
                    v.setScaleY(s);
                    v.setRotation(-2.5f * (1f - e));
                } else {
                    v.setScaleX(1f + 0.12f * t);
                    v.setScaleY(1f + 0.12f * t);
                    v.setRotation(2f * t * t);
                    v.setAlpha(clamp((1f - t) * 4f));
                }
                break;
            }
            case "cyber_glitch": {
                float wild = enter ? (1f - t) * (1f - t) : t * t;
                int k = (int) (t * 13f);
                v.setTranslationX(wild * noise(k * 7 + 1) * 9 * d);
                v.setTranslationY(wild * noise(k * 7 + 2) * 2 * d);
                v.setScaleX(1f + wild * 0.02f * noise(k * 7 + 3));
                v.setScaleY(Math.max(0.05f, 1f - (enter ? 0f : wild * wild * 0.8f) + wild * 0.02f * noise(k * 7 + 4)));
                boolean drop = wild > 0.12f && noise(k * 7 + 5) > 0.35f;
                v.setAlpha(drop ? 0.6f : clamp(enter ? 0.45f + t * 2f : (1f - t) * 4f));
                break;
            }
            case "neon_scan": {
                float p = enter ? t : 1f - t;
                float ew = out(clamp(p / 0.34f), 3), eh = out(clamp((p - 0.28f) / 0.72f), 4);
                float hw = Math.max(2 * d, w / 2f * ew), hh = Math.max(1.6f * d, h / 2f * eh);
                clip.set(Math.round(w / 2f - hw), Math.round(h / 2f - hh), Math.round(w / 2f + hw), Math.round(h / 2f + hh));
                v.setClipBounds(p >= 1f ? null : clip);
                break;
            }
            case "hologram": {
                float e = enter ? 1f - out(t, 3) : t * t;
                v.setTranslationY(10 * d * e);
                v.setAlpha(clamp(enter ? t * 5f : (1f - t) * 4f));
                break;
            }
            case "swing": {
                v.setPivotY(0f);
                float e = enter ? (float) (Math.exp(-3.6 * t) * Math.cos(12 * t)) * (1 - t) : t * t;
                v.setRotation(side * (enter ? 8f : -9f) * e);
                v.setTranslationY(enter ? -14 * d * (1f - out(clamp(t * 3f), 3)) : h * 0.22f * t * t * t);
                v.setAlpha(clamp(enter ? t * 7f : (1f - t) * 3f));
                break;
            }
            case "drop": {
                float far = Math.min(h * 0.5f, 220 * d);
                if (enter) {
                    // Falls for the first part, then one low bounce.
                    float y = t < 0.5f ? 1f - t * t * 4f
                            : 0.09f * (1f - (float) Math.pow((t - 0.75f) / 0.25f, 2));
                    v.setTranslationY(-far * y);
                    v.setAlpha(clamp(t * 6f));
                } else {
                    v.setTranslationY(far * t * t * t - 9 * d * (float) Math.sin(Math.min(1f, t * 2f) * Math.PI));
                    v.setAlpha(clamp((1f - t) * 3f));
                }
                break;
            }
            case "lift": {
                v.setCameraDistance(d * 2600);
                v.setPivotY(h);
                float e = enter ? 1f - out(t, 4) : t * t;
                v.setRotationX(52f * e);
                v.setTranslationY(70 * d * e);
                v.setScaleX(1f - 0.1f * e);
                v.setScaleY(1f - 0.1f * e);
                v.setAlpha(clamp(enter ? t * 5f : (1f - t) * 3f));
                break;
            }
            case "roll": {
                float p = enter ? out(t, 3) : 1f - t * t;
                clip.set(0, 0, Math.round(w), Math.round(h * p));
                v.setClipBounds(p >= 1f ? null : clip);
                break;
            }
            case "iris":
            case "wipe":
            case "blinds":
            case "pixels": {
                float p = enter ? t : 1f - t, s = 0.94f + 0.06f * out(p, 3);
                v.setScaleX(s);
                v.setScaleY(s);
                break;
            }
            default: {
                float e = enter ? 1f - out(t, 5) : t * t;
                float s = 1f - (enter ? 0.10f : 0.06f) * e;
                v.setScaleX(s);
                v.setScaleY(s);
                v.setTranslationY((enter ? 22 : 12) * d * e);
                v.setAlpha(clamp(enter ? t * 3f : 1f - t * t));
                break;
            }
        }
    }

    private static boolean hasFx(String style) {
        switch (style) {
            case "fold":
            case "vacuum":
            case "roll":
            case "wipe":
            case "blinds":
            case "iris":
            case "comic":
            case "cyber_glitch":
            case "neon_scan":
            case "hologram":
            case "pixels":
                return true;
            default:
                return false;
        }
    }

    /** What is drawn over, or erased from, the moving window. */
    private static final class Fx extends Drawable {
        private final String style;
        private final boolean enter;
        private final int accent;
        private final Path shape;
        private final float d;
        private float t;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path q = new Path();
        private final PorterDuffXfermode erase = new PorterDuffXfermode(PorterDuff.Mode.CLEAR);

        Fx(String style, boolean enter, int accent, Path shape, View v) {
            this.style = style;
            this.enter = enter;
            this.accent = accent | 0xFF000000;
            this.shape = shape;
            d = v.getResources().getDisplayMetrics().density;
            setBounds(0, 0, v.getWidth(), v.getHeight());
        }

        void at(float time) {
            t = time;
            invalidateSelf();
        }

        // "pixels": one bitmap pixel per block, so small blocks cost no more than large ones.
        private final PorterDuffXfermode cut = new PorterDuffXfermode(PorterDuff.Mode.DST_OUT);
        private float cell;
        private float[] when;
        private int[] goneNow, litNow;
        private Bitmap gone, lit;

        private void makePixels(float w, float h) {
            cell = Math.max(2 * d, Math.min(3 * d, Math.max(w, h) / 150f));
            int cols = Math.max(1, (int) Math.ceil(w / cell)), rows = Math.max(1, (int) Math.ceil(h / cell));
            when = new float[cols * rows];
            for (int i = 0; i < when.length; i++) // Loosely from the bottom up.
                when[i] = 0.55f * (1f - (i / cols) / (float) rows) + 0.40f * (noise(i) + 1f) / 2f;
            goneNow = new int[when.length];
            litNow = new int[when.length];
            gone = Bitmap.createBitmap(cols, rows, Bitmap.Config.ARGB_8888);
            lit = Bitmap.createBitmap(cols, rows, Bitmap.Config.ARGB_8888);
        }

        @Override
        public void draw(Canvas c) {
            float w = getBounds().width(), h = getBounds().height();
            float open = enter ? t : 1f - t;
            int save = c.save();
            p.setXfermode(null);
            p.setStyle(Paint.Style.FILL);
            switch (style) {
                case "iris": {
                    q.reset();
                    q.setFillType(Path.FillType.INVERSE_WINDING);
                    float e = enter ? out(open, 2) : open * open * (3 - 2 * open);
                    q.addCircle(w / 2f, h / 2f, (float) Math.hypot(w, h) / 2f * e, Path.Direction.CW);
                    c.clipRect(0, 0, w, h);
                    p.setXfermode(erase);
                    c.drawPath(q, p);
                    p.setXfermode(null);
                    clipShape(c);
                    p.setStyle(Paint.Style.STROKE);
                    p.setStrokeWidth(2 * d);
                    p.setColor(LcdSkin.alpha(accent, Math.round(220 * clamp((1f - open) * 3f))));
                    c.drawCircle(w / 2f, h / 2f, (float) Math.hypot(w, h) / 2f * e, p);
                    break;
                }
                case "vacuum": {
                    // The side towards the edge narrows first: a funnel.
                    float s = 1f - (enter ? out(open, 2) : open), n = clamp(s * 1.8f), f = clamp(s * 1.5f - 0.5f);
                    if (s <= 0f)
                        break;
                    float mid = h * 0.16f, t0 = mid * n, b0 = h - (h - mid) * n, t1 = mid * f, b1 = h - (h - mid) * f;
                    q.reset();
                    q.setFillType(Path.FillType.INVERSE_WINDING);
                    q.moveTo(0, t0);
                    q.cubicTo(w * 0.5f, t0, w * 0.4f, t1, w, t1);
                    q.lineTo(w, b1);
                    q.cubicTo(w * 0.4f, b1, w * 0.5f, b0, 0, b0);
                    q.close();
                    c.clipRect(0, 0, w, h);
                    p.setXfermode(erase);
                    c.drawPath(q, p);
                    break;
                }
                case "roll": {
                    float e = enter ? out(t, 3) : 1f - t * t, y = h * e, r = Math.min(26 * d, h * 0.2f) * clamp((1f - e) * 6f);
                    clipShape(c);
                    // The part still rolled up: dark, light, dark.
                    if (r > 0f) {
                        p.setColor(0xFF000000);
                        p.setShader(new android.graphics.LinearGradient(0, y - r, 0, y,
                                new int[] { 0x00000000, 0x48000000, 0x14FFFFFF, 0x3CFFFFFF, 0x10000000, 0x58000000 },
                                new float[] { 0f, 0.14f, 0.34f, 0.5f, 0.72f, 1f }, android.graphics.Shader.TileMode.CLAMP));
                        c.drawRect(0, y - r, w, y, p);
                        p.setShader(null);
                    }
                    break;
                }
                case "wipe": {
                    float e = enter ? out(open, 2) : open * open * (3 - 2 * open), lean = h * 0.3f, x = (w + lean) * e;
                    q.reset();
                    q.moveTo(x, 0);
                    q.lineTo(w + lean, 0);
                    q.lineTo(w + lean, h);
                    q.lineTo(x - lean, h);
                    q.close();
                    c.clipRect(0, 0, w, h);
                    p.setXfermode(erase);
                    c.drawPath(q, p);
                    p.setXfermode(null);
                    clipShape(c);
                    p.setStrokeWidth(2.5f * d);
                    p.setColor(LcdSkin.alpha(accent, Math.round(255 * clamp((1f - open) * 4f))));
                    c.drawLine(x, 0, x - lean, h, p);
                    break;
                }
                case "blinds": {
                    int n = Math.max(4, Math.round(h / (34 * d)));
                    float slat = h / n;
                    p.setXfermode(erase);
                    for (int i = 0; i < n; i++) {
                        float k = clamp((open - 0.5f * i / n) / 0.5f);
                        k = k * k * (3 - 2 * k);
                        if (k < 1f)
                            c.drawRect(0, (i + k) * slat, w, (i + 1) * slat + 0.5f, p);
                    }
                    break;
                }
                case "pixels": {
                    if (gone == null)
                        makePixels(w, h);
                    int cols = gone.getWidth(), rows = gone.getHeight();
                    for (int i = 0; i < when.length; i++) {
                        goneNow[i] = when[i] < open ? 0 : 0xFF000000;
                        // Pixels that have just landed are still lit.
                        litNow[i] = when[i] < open && when[i] >= open - 0.05f ? accent : 0;
                    }
                    gone.setPixels(goneNow, 0, cols, 0, 0, cols, rows);
                    lit.setPixels(litNow, 0, cols, 0, 0, cols, rows);
                    RectF all = new RectF(0, 0, cols * cell, rows * cell);
                    p.setFilterBitmap(false);
                    p.setColor(0xFF000000);
                    p.setXfermode(cut);
                    c.drawBitmap(gone, null, all, p);
                    p.setXfermode(null);
                    clipShape(c);
                    c.drawBitmap(lit, null, all, p);
                    break;
                }
                case "comic": {
                    float k = clamp(enter ? t / 0.6f : 1f - t);
                    if (k >= 1f)
                        break;
                    // Printing dots grow until they touch.
                    float cell = Math.max(13 * d, Math.max(w, h) / 34f);
                    q.reset();
                    q.setFillType(Path.FillType.INVERSE_WINDING);
                    int row = 0;
                    for (float y = 0; y < h + cell; y += cell * 0.5f, row++)
                        for (float x = (row & 1) * cell * 0.5f; x < w + cell; x += cell)
                            q.addCircle(x, y, cell * 0.54f * k + 0.1f, Path.Direction.CW);
                    c.clipRect(0, 0, w, h);
                    p.setXfermode(erase);
                    c.drawPath(q, p);
                    break;
                }
                case "cyber_glitch": {
                    float wild = 1f - open;
                    int k = (int) (t * 13f);
                    clipShape(c);
                    int n = Math.round(9 * wild);
                    for (int i = 0; i < n; i++) {
                        float y = (noise(k * 31 + i * 3) + 1f) / 2f * h, bh = (1 + 1.5f * (noise(k * 31 + i * 3 + 1) + 1f)) * d;
                        float x = noise(k * 31 + i * 3 + 2) * w * 0.6f;
                        int col = i % 3 == 0 ? 0xFFFFFFFF : accent;
                        p.setColor(LcdSkin.alpha(col, 0xB0));
                        c.drawRect(x, y, x + w * 0.45f, y + bh, p);
                    }
                    if (n > 3) {
                        // Torn strips: the picture is missing there.
                        p.setXfermode(erase);
                        for (int i = 0; i < 3; i++) {
                            float y = (noise(k * 17 + i) + 1f) / 2f * h;
                            c.drawRect(0, y, w, y + 5 * d * wild + d, p);
                        }
                    }
                    break;
                }
                case "neon_scan": {
                    clipShape(c);
                    float light = clamp(1.25f - open * 1.25f);
                    p.setColor(LcdSkin.alpha(0xFFFFFFFF, Math.round(150 * light * light)));
                    c.drawRect(0, 0, w, h, p);
                    float hh = h / 2f * out(clamp((open - 0.28f) / 0.72f), 4);
                    p.setColor(LcdSkin.alpha(accent, Math.round(230 * clamp((1f - open) * 3f))));
                    c.drawRect(0, h / 2f - hh, w, h / 2f - hh + 3 * d, p);
                    c.drawRect(0, h / 2f + hh - 3 * d, w, h / 2f + hh, p);
                    break;
                }
                case "hologram": {
                    // Built from the bottom: above the beam only thin lines exist.
                    float e = enter ? out(open, 2) : open, beam = h * (1f - e), s = 1f - open;
                    p.setXfermode(erase);
                    float step = 4 * d;
                    for (float y = 0; y < beam; y += step)
                        c.drawRect(0, y, w, Math.min(beam, y + step * clamp(0.72f + s * 0.3f)), p);
                    p.setXfermode(null);
                    clipShape(c);
                    p.setColor(LcdSkin.alpha(accent, Math.round(0x2C * clamp(s * 1.6f))));
                    c.drawRect(0, beam, w, h, p);
                    p.setColor(LcdSkin.alpha(accent, Math.round(0x50 * clamp(s * 4f))));
                    c.drawRect(0, beam, w, beam + 14 * d, p);
                    p.setColor(LcdSkin.alpha(0xFFFFFFFF, Math.round(0xD0 * clamp(s * 4f))));
                    c.drawRect(0, beam, w, beam + 1.5f * d, p);
                    break;
                }
                default: { // fold: the sheet catches less light while it stands
                    clipShape(c);
                    float e = enter ? (float) Math.exp(-5.5 * t) * (1 - t) : t * t;
                    p.setColor(LcdSkin.alpha(0xFF000000, Math.round(0x90 * clamp(e))));
                    c.drawRect(0, 0, w, h, p);
                    break;
                }
            }
            c.restoreToCount(save);
        }

        private void clipShape(Canvas c) {
            if (shape != null && !shape.isEmpty())
                c.clipPath(shape);
        }

        @Override
        public void setAlpha(int alpha) {
        }

        @Override
        public void setColorFilter(android.graphics.ColorFilter f) {
        }

        @Override
        public int getOpacity() {
            return android.graphics.PixelFormat.TRANSLUCENT;
        }
    }
}
