package io.github.spaghettotech.polpo;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;

/**
 * Drawing of the 1.22.0 skins: comic book, cyberpunk (three colourings),
 * analog equipment, paper and glass. {@link LcdSkin} decides which skin is on
 * and owns the shared machinery; this class only paints. The clock and the
 * weather of these skins are in {@link SkinFace}.
 *
 * Live surfaces are a few rounded rectangles each: no bitmaps, no blur
 * filters, nothing allocated while drawing.
 */
final class SkinArt {

    // Comic inks.
    static final int RED = 0xFFD3261A;
    static final int BLUE = 0xFF1F56B5;
    static final int GREEN = 0xFF12775A;
    static final int YELLOW = 0xFFF6C90E;
    // Equipment parts.
    static final int LIGHT_KEY = 0xFFDDE0E0;
    static final int DARK_KEY = 0xFF363C41;
    static final int LABEL = 0xFF23292E;
    static final int ENGRAVED = 0xFF39424A;
    static final int LEGEND = 0xFFE9EDEF;
    static final int AMBER = 0xFFF2A24A;
    private static final int METAL_TOP = 0xFFBDC4C9;
    private static final int METAL_FOOT = 0xFFABB4BA;
    // Paper and glass.
    static final int SLATE = 0xFF2C3640;

    private SkinArt() {
    }

    private static float dp(float v) {
        return LcdSkin.dp(v);
    }

    static int a(int color, int alpha) {
        return LcdSkin.alpha(color, alpha);
    }

    private static final Matrix unit = new Matrix();
    private static final Paint live = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static final RectF box = new RectF();
    private static final RectF ring = new RectF();

    static android.content.res.Resources res;
    private static final Paint partPaint = new Paint(Paint.FILTER_BITMAP_FLAG);

    // ── Live surfaces ───────────────────────────────────────────────────────

    /** Filled rounded rectangle, grown by g and moved down by y. */
    private static void plain(Canvas c, RectF r, float rad, float g, float y, int color) {
        live.setShader(null);
        live.setStyle(Paint.Style.FILL);
        live.setColor(color);
        ring.set(r.left - g, r.top - g + y, r.right + g, r.bottom + g + y);
        c.drawRoundRect(ring, rad + g, rad + g, live);
    }

    /** Vertical gradient over r; s is a unit-high shader. */
    private static void shaded(Canvas c, RectF r, float rad, Shader s) {
        unit.setScale(1f, Math.max(1f, r.height()));
        unit.postTranslate(0f, r.top);
        s.setLocalMatrix(unit);
        live.setStyle(Paint.Style.FILL);
        live.setColor(0xFFFFFFFF);
        live.setShader(s);
        c.drawRoundRect(r, rad, rad, live);
        live.setShader(null);
    }

    private static Shader ramp(int... colors) {
        return new LinearGradient(0, 0, 0, 1, colors, null, Shader.TileMode.CLAMP);
    }

    private static final Shader DISPLAY = new LinearGradient(0, 0, 0, 1,
            new int[] { 0xFF020303, 0xFF0A0C0E, 0xFF101316 }, new float[] { 0f, 0.10f, 1f }, Shader.TileMode.CLAMP);
    private static final Shader METAL = ramp(METAL_TOP, METAL_FOOT);
    private static final Shader EDGE = new LinearGradient(0, 0, 0, 1,
            new int[] { 0x52FFFFFF, 0x1CFFFFFF, 0x14FFFFFF }, new float[] { 0f, 0.35f, 1f }, Shader.TileMode.CLAMP);

    /** Black display set flush into the metal; r is the glass itself. */
    static void display(Canvas c, RectF r) {
        float rad = dp(5);
        plain(c, r, rad, dp(1), dp(1.2f), 0x8CFFFFFF);
        plain(c, r, rad, dp(1), dp(-0.8f), 0xFF6F7980);
        plain(c, r, rad, dp(1), 0, 0xFF59626A);
        shaded(c, r, rad, DISPLAY);
    }

    /** Matte key standing a little out of the metal. */
    static void cap(Canvas c, RectF r, int color) {
        float rad = dp(4.5f);
        box.set(r);
        box.inset(dp(1), dp(1));
        box.bottom -= dp(1.5f);
        boolean dark = luma(color) < 0x80;
        plain(c, box, rad, dp(1.2f), dp(1.6f), 0x30141A1E);
        plain(c, box, rad, dp(0.4f), dp(1.4f), 0x38141A1E);
        plain(c, box, rad, dp(0.8f), 0, dark ? 0xFF1C2125 : 0xFF6A747B);
        plain(c, box, rad, 0, 0, color | 0xFF000000);
    }

    private static int luma(int c) {
        return (((c >> 16) & 0xFF) * 3 + ((c >> 8) & 0xFF) * 6 + (c & 0xFF)) / 10;
    }

    /** Text on a key of the given level, see LcdSkin.keyFill. */
    static int legend(int level) {
        return level == 0 ? LABEL : level == 1 ? AMBER : LEGEND;
    }

    /** Soft shadow of a paper sheet, or its contact line. */
    private static int sheetShadow(int skin, boolean contact) {
        return contact ? 0x243C3223 : 0x073C3223;
    }

    /** What lies under a window or card: its shadow. Painted before the fill. */
    static void under(Canvas c, Path outline, boolean plate) {
        int skin = LcdSkin.active;
        if (!LcdSkin.sheet(skin) && !(skin == LcdSkin.ANALOG && plate))
            return;
        outline.computeBounds(box, true);
        if (LcdSkin.sheet(skin)) {
            for (int i = 0; i < 4; i++)
                plain(c, box, 0, dp(3.6f - i * 1.1f), dp(3.2f - i * 0.8f), sheetShadow(skin, false));
            plain(c, box, 0, dp(0.4f), dp(0.5f), sheetShadow(skin, true));
        } else {
            plain(c, box, dp(6), dp(1.4f), dp(1.2f), 0x30141A1E);
            plain(c, box, dp(6), dp(0.7f), 0, 0xFF4A535A);
        }
    }

    /** Material of a window or card, over its flat colour. */
    static void surface(Canvas c, Path outline, Paint paint, boolean plate) {
        int skin = LcdSkin.active;
        if (skin == LcdSkin.COMIC) {
            LcdSkin.drawShadow(c, outline, paint, LcdSkin.ink());
            return;
        }
        if (skin != LcdSkin.ANALOG && skin != LcdSkin.GLASS)
            return;
        outline.computeBounds(box, true);
        if (skin == LcdSkin.GLASS) {
            pane(c, box, Math.min(dp(24), Math.min(box.width(), box.height()) / 2f));
        } else if (plate) {
            shaded(c, box, dp(6), METAL);
            live.setColor(0x73FFFFFF);
            c.drawRect(box.left + dp(6), box.top + dp(0.4f), box.right - dp(6), box.top + dp(1.2f), live);
        } else {
            ring.set(box);
            display(c, new RectF(ring));
        }
    }

    /** Polished edge of a glass pane: brighter where the light comes from. */
    static void pane(Canvas c, RectF r, float rad) {
        float line = Math.max(1f, dp(0.6f));
        ring.set(r);
        ring.inset(line / 2, line / 2);
        unit.setScale(1f, Math.max(1f, Math.min(ring.height(), dp(120))));
        unit.postTranslate(0f, ring.top);
        EDGE.setLocalMatrix(unit);
        live.setStyle(Paint.Style.STROKE);
        live.setStrokeWidth(line);
        live.setColor(0xFFFFFFFF);
        live.setShader(EDGE);
        c.drawRoundRect(ring, rad, rad, live);
        live.setShader(null);
        live.setStyle(Paint.Style.FILL);
    }

    /** Material of a key, over its flat colour. */
    static void key(Canvas c, Path outline, RectF r) {
    }

    /** Soft shadow outside a shape, from widening faint strokes. */
    static void softShadow(Canvas c, Path p, float drop, int steps) {
        int save = c.save();
        c.clipOutPath(p);
        live.setShader(null);
        live.setStyle(Paint.Style.STROKE);
        live.setStrokeWidth(dp(1));
        live.setColor(0x700A0E14);
        c.drawPath(p, live);
        c.translate(0, dp(drop));
        live.setColor(0x260A0E14);
        for (int i = 0; i < steps; i++) {
            live.setStrokeWidth(dp(1.5f + i * 2f));
            c.drawPath(p, live);
        }
        c.restoreToCount(save);
    }

    private static final float[] segments = new float[64];

    /**
     * Strokes a path; plain polygons as separate lines, which the GPU draws
     * several times faster than an outline.
     */
    static void stroke(Canvas c, Path p, Paint paint) {
        float[] at = p.approximate(0.5f);
        int n = 0;
        if (at.length <= 30 && at.length >= 6) {
            for (int i = 3; i + 2 < at.length; i += 3) {
                if (at[i] == at[i - 3])
                    continue;
                segments[n++] = at[i - 2];
                segments[n++] = at[i - 1];
                segments[n++] = at[i + 1];
                segments[n++] = at[i + 2];
            }
            Paint.Cap cap = paint.getStrokeCap();
            // Opaque lines overlap at the corners, faint ones only meet.
            paint.setStrokeCap(paint.getAlpha() == 255 ? Paint.Cap.ROUND : Paint.Cap.BUTT);
            c.drawLines(segments, 0, n, paint);
            paint.setStrokeCap(cap);
        } else {
            c.drawPath(p, paint);
        }
    }

    // Skeletons of the digits in a box 0.70 wide and 1 high.
    private static final Path[] DIGITS = new Path[10];
    private static final Paint tube = new Paint(Paint.ANTI_ALIAS_FLAG);

    private static Path digit(int n) {
        if (DIGITS[n] != null)
            return DIGITS[n];
        float l = 0.14f, r = 0.56f, t = 0.14f, m = 0.5f, b = 0.86f;
        float[][][] lines = {
                { { l, m, l, t, r, t, r, b, l, b, l, m } }, { { 0.20f, t, 0.40f, t, 0.40f, 1f } },
                { { 0f, t, r, t, r, m, l, m, l, b, 0.70f, b } }, { { 0f, t, r, t, r, b, 0f, b }, { 0.10f, m, r, m } },
                { { l, 0f, l, m, r, m }, { r, 0f, r, 1f } }, { { 0.70f, t, l, t, l, m, r, m, r, b, 0f, b } },
                { { 0.70f, t, l, t, l, b, r, b, r, m, l, m } }, { { 0f, t, r, t, r, 1f } },
                { { l, m, l, t, r, t, r, b, l, b, l, m }, { l, m, r, m } }, { { 0f, b, r, b, r, t, l, t, l, m, r, m } } };
        Path p = new Path();
        for (float[] q : lines[n]) {
            p.moveTo(q[0], q[1]);
            for (int i = 2; i < q.length; i += 2)
                p.lineTo(q[i], q[i + 1]);
            if (q[0] == q[q.length - 2] && q[1] == q[q.length - 1])
                p.close();
        }
        return DIGITS[n] = p;
    }

    private static final android.graphics.PathEffect ROUND = new android.graphics.CornerPathEffect(0.17f);

    /** Digits built from five parallel lines, over a width, on a baseline. */
    static void lines(Canvas c, String s, float x, float base, float width, float h, int color, int ground) {
        tube.setStyle(Paint.Style.STROKE);
        tube.setStrokeCap(Paint.Cap.BUTT);
        tube.setPathEffect(ROUND);
        float cell = width / Math.max(1, s.length()), w = Math.min(cell * 0.92f, h * 0.76f);
        for (int i = 0; i < s.length(); i++) {
            int n = s.charAt(i) - '0';
            if (n < 0 || n > 9)
                continue;
            int save = c.save();
            c.translate(x + cell * i + (cell - w) / 2f, base - h);
            c.scale(w / 0.70f, h);
            boolean fine = h > dp(42);
            for (int k = 0; k < (fine ? 5 : 3); k++) {
                tube.setStrokeWidth(fine ? 0.27f - k * 0.056f : 0.26f - k * 0.10f);
                tube.setColor(k % 2 == 0 ? color : ground);
                c.drawPath(digit(n), tube);
            }
            c.restoreToCount(save);
        }
    }

    /** Drawable from a painter; the skins' small parts are built from these. */
    abstract static class Part extends Drawable {
        final Rect pad = new Rect();
        final RectF r = new RectF();

        Part padding(int l, int t, int right, int b) {
            pad.set(l, t, right, b);
            return this;
        }

        @Override
        public boolean getPadding(Rect out) {
            out.set(pad);
            return (pad.left | pad.top | pad.right | pad.bottom) != 0;
        }

        View host() {
            Object cb = getCallback();
            return cb instanceof View ? (View) cb : null;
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

    /** Sunk display behind part of a window or widget. */
    static final class Display extends Part {
        @Override
        public void draw(Canvas c) {
            r.set(getBounds());
            r.inset(dp(1), dp(1));
            r.bottom -= dp(1);
            display(c, r);
        }
    }

    /** One line along an edge or the middle of a view. */
    static final class Rule extends Part {
        private final int color, gravity;
        private final float width, start, end;

        /** gravity: Gravity.TOP, BOTTOM or CENTER_VERTICAL; insets in dp. */
        Rule(int color, float width, int gravity, float start, float end) {
            this.color = color;
            this.width = width;
            this.gravity = gravity;
            this.start = start;
            this.end = end;
        }

        @Override
        public void draw(Canvas c) {
            Rect b = getBounds();
            float h = Math.max(1f, dp(width));
            float y = gravity == Gravity.TOP ? b.top : gravity == Gravity.BOTTOM ? b.bottom - h : b.exactCenterY() - h / 2;
            live.setShader(null);
            live.setStyle(Paint.Style.FILL);
            live.setColor(color);
            c.drawRect(b.left + dp(start), Math.round(y), b.right - dp(end), Math.round(y) + h, live);
        }
    }

    /** Joint between two metal plates: a dark line and its lit edge. */
    static final class Seam extends Part {
        @Override
        public void draw(Canvas c) {
            Rect b = getBounds();
            boolean tall = b.height() > b.width();
            float half = Math.max(1f, (tall ? b.width() : b.height()) / 2f);
            live.setShader(null);
            live.setStyle(Paint.Style.FILL);
            live.setColor(0x8C23292E);
            c.drawRect(b.left, b.top, tall ? b.left + half : b.right, tall ? b.bottom : b.top + half, live);
            live.setColor(0x59FFFFFF);
            c.drawRect(tall ? b.left + half : b.left, tall ? b.top : b.top + half, b.right, b.bottom, live);
        }
    }

    /**
     * The side menu and the command bar: one part inside the padding of a
     * full-width view, grown by the given margins (dp).
     */
    static final class Strip extends Part {
        static final int SIDE = 0, INPUT = 1;
        private final int kind, skin = LcdSkin.active, fill;
        private final float gl, gt, gr, gb;
        private final Path p = new Path();

        Strip(int kind, int fill, float gl, float gt, float gr, float gb) {
            this.kind = kind;
            this.fill = fill;
            this.gl = gl;
            this.gt = gt;
            this.gr = gr;
            this.gb = gb;
        }

        @Override
        public void draw(Canvas c) {
            Rect b = getBounds();
            View v = host();
            if (v == null)
                return;
            float bottom = b.bottom - v.getPaddingBottom();
            if (kind == SIDE && v instanceof ViewGroup) {
                // The pane ends with its last button.
                float last = 0f;
                ViewGroup g = (ViewGroup) v;
                for (int i = 0; i < g.getChildCount(); i++)
                    if (g.getChildAt(i).getVisibility() == View.VISIBLE)
                        last = Math.max(last, g.getChildAt(i).getBottom());
                bottom = Math.min(bottom, last);
                if (last <= 0f)
                    return;
            }
            r.set(b.left + v.getPaddingLeft() - dp(gl), b.top + v.getPaddingTop() - dp(gt),
                    b.right - v.getPaddingRight() + dp(gr), bottom + dp(gb));
            if (skin == LcdSkin.GLASS) {
                float rad = Math.min(dp(24), Math.min(r.width(), r.height()) / 2f);
                if (kind == INPUT)
                    rad = r.height() / 2f;
                int f = fill | 0xFF000000;
                if (GlassEffect.activeFor(v)) {
                    GlassEffect.track(v);
                    GlassEffect.drawBackdrop(c, v, null, r, rad);
                    f = a(fill, GlassEffect.capAlpha);
                } else {
                    f = a(fill, 0x8C);
                }
                live.setShader(null);
                live.setStyle(Paint.Style.FILL);
                live.setColor(f);
                c.drawRoundRect(r, rad, rad, live);
                pane(c, r, rad);
            } else if (skin == LcdSkin.ANALOG) {
                display(c, r);
            } else if (LcdSkin.sheet(skin)) {
                live.setShader(null);
                live.setStyle(Paint.Style.FILL);
                live.setColor(LcdSkin.shade(skin, 3));
                c.drawRect(r.left, r.top, r.right, r.top + dp(1.25f), live);
            } else {
                float line = dp(1);
                r.inset(line / 2, line / 2);
                LcdSkin.framePath(skin, p, r, false);
                live.setShader(null);
                live.setStyle(Paint.Style.FILL);
                live.setColor(fill | 0xFF000000);
                c.drawPath(p, live);
                live.setStyle(Paint.Style.STROKE);
                live.setStrokeWidth(line);
                live.setColor(LcdSkin.shade(skin, 1));
                stroke(c, p, live);
                live.setStyle(Paint.Style.FILL);
            }
        }
    }

    /** Title bars: one flat tone and one fine line, or the skin's material. */
    static final class Bar extends Part {
        private final int color;
        private final int skin = LcdSkin.active;

        Bar(int color) {
            this.color = color;
        }

        @Override
        public void draw(Canvas c) {
            Rect b = getBounds();
            live.setShader(null);
            live.setStyle(Paint.Style.FILL);
            // Glass, paper and metal continue behind the title.
            if (!LcdSkin.edged()) {
                live.setColor(color);
                c.drawRect(b, live);
            }
            if (LcdSkin.cyber(skin)) {
                live.setColor(LcdSkin.shade(skin, 1));
                c.drawRect(b.left, b.bottom - dp(1), b.right, b.bottom, live);
            } else if (LcdSkin.sheet(skin)) {
                live.setColor(LcdSkin.shade(skin, 3));
                c.drawRect(b.left + dp(16), b.bottom - dp(1.25f), b.right - dp(16), b.bottom, live);
            }
        }
    }

    // ── Line icons ──────────────────────────────────────────────────────────

    private static final String CLOUD = "M7 18.5h10a4 4 0 0 0 .6-7.95A6 6 0 0 0 6.2 11.3 3.65 3.65 0 0 0 7 18.5z";
    private static final String CLOUD_UP = "M7 15h10a4 4 0 0 0 .6-7.95A6 6 0 0 0 6.2 7.8 3.65 3.65 0 0 0 7 15z";

    private static String ring(float x, float y, float r) {
        return "M" + (x - r) + " " + y + "a" + r + " " + r + " 0 1 0 " + 2 * r + " 0a" + r + " " + r + " 0 1 0 " + -2 * r + " 0z";
    }

    private static String data(String name) {
        switch (name) {
            case "go": return "M5 12h13M13 6.5l5.5 5.5-5.5 5.5";
            case "tel": return "M7 4l3 4-2 2.5c1 2.5 3 4.5 5.5 5.5L16 14l4 3-1.5 3C11 20.5 3.5 13 4 5.5z";
            case "mail": return "M4 6.5h16v11H4zM4 7.5l8 6 8-6";
            case "web": return ring(12, 12, 8) + "M4 12h16M12 4c5 5 5 11 0 16M12 4c-5 5-5 11 0 16";
            case "cam": return "M4 8h4l1.5-2.5h5L16 8h4v11H4z" + ring(12, 13, 3.4f);
            case "msg": return "M4 5.5h16v11h-10l-4 3.5v-3.5h-2z";
            case "img": return "M4 5h16v14H4zM4 16l5-5 4 4 2.5-2.5L20 17" + ring(15.5f, 8.8f, 1.2f);
            case "cal": return "M4 6h16v14H4zM4 10.5h16M8 3.5v4M16 3.5v4";
            case "clock": return ring(12, 12, 8) + "M12 7.5V12l3 2";
            case "person": return ring(12, 8.5f, 3.5f) + "M5 20c.5-4 3.5-6 7-6s6.5 2 7 6";
            case "tune": return "M4 7h9M17 7h3M4 17h3M11 17h9" + ring(15, 7, 2) + ring(9, 17, 2);
            case "pin": return "M12 21c-4-4.5-6.5-8-6.5-11a6.5 6.5 0 0 1 13 0c0 3-2.5 6.5-6.5 11z" + ring(12, 10, 2.3f);
            case "note": return "M9 18V6l10-2v12" + ring(6.5f, 18, 2.5f) + ring(16.5f, 16, 2.5f);
            case "bag": return "M5 8h14l-1 12H6zM9 8V6.5a3 3 0 0 1 6 0V8";
            case "folder": return "M3.5 6h6l2 2.5h9V19h-17z";
            case "calc": return "M6 3.5h12v17H6zM6 9h12M9.5 13h.01M14.5 13h.01M9.5 17h.01M14.5 17h.01";
            case "doc": return "M6 3.5h8l4 4v13H6zM9 12h6M9 16h6";
            case "video": return "M3.5 6h17v12h-17zM10.5 9.5l4 2.5-4 2.5z";
            case "search": return ring(10.5f, 10.5f, 6) + "M15 15l5 5";
            case "prompt": return "M5 7l5 5-5 5M12.5 17H19";
            case "sun": return ring(12, 12, 4) + "M12 3v2M12 19v2M3 12h2M19 12h2M5.6 5.6l1.4 1.4M17 17l1.4 1.4M5.6 18.4L7 17M17 7l1.4-1.4";
            case "moon": return "M19.5 14.2A8 8 0 1 1 10 4.5a6.4 6.4 0 0 0 9.5 9.7z";
            case "partly": return "M8.2 7.9a3.6 3.6 0 0 1 6.3-.4M11.5 2.5v1.5M5.7 4.9l1 1M17.3 4.9l-1 1" + CLOUD;
            case "cloud": return CLOUD;
            case "rain": return CLOUD_UP + "M8.5 18l-1 2.5M12.5 18l-1 2.5M16.5 18l-1 2.5";
            case "snow": return CLOUD_UP + "M8 18.5h.01M12 18.5h.01M16 18.5h.01M10 21h.01M14 21h.01";
            case "fog": return CLOUD_UP + "M5 18h14M8 21h8";
            case "storm": return CLOUD_UP + "M12.5 15.5l-2.5 3h3.5l-2.5 3";
            default: return ring(12, 12, 8);
        }
    }

    private static final java.util.HashMap<String, Path> GLYPHS = new java.util.HashMap<>();

    /** Line icon in a 24 unit box. */
    static synchronized Path glyph(String name) {
        Path p = GLYPHS.get(name);
        if (p == null) {
            p = androidx.core.graphics.PathParser.createPathFromPathData(data(name));
            GLYPHS.put(name, p);
        }
        return p;
    }

    /** Draws a line icon centred on x, y; width is the line in 24ths of size. */
    static void glyph(Canvas c, String name, float x, float y, float size, float width, int color, Paint p) {
        int save = c.save();
        c.translate(x - size / 2, y - size / 2);
        c.scale(size / 24f, size / 24f);
        p.setShader(null);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeJoin(Paint.Join.ROUND);
        p.setStrokeWidth(width);
        p.setColor(color);
        c.drawPath(glyph(name), p);
        p.setStyle(Paint.Style.FILL);
        c.restoreToCount(save);
    }

    /** Line icon over a view, in its text colour. */
    static final class Glyph extends Part {
        private final String name;
        private final float size, width;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

        Glyph(String name, float size, float width) {
            this.name = name;
            this.size = size;
            this.width = width;
        }

        @Override
        public void draw(Canvas c) {
            Rect b = getBounds();
            View v = host();
            int color = v instanceof android.widget.TextView ? ((android.widget.TextView) v).getCurrentTextColor() : LcdSkin.ink();
            glyph(c, name, b.exactCenterX(), b.exactCenterY(), dp(size), width, color, p);
        }
    }

    private static final String[][] APPS = {
            { "tel", "dialer", ".phone", "incallui" }, { "person", "contacts" }, { "msg", "messaging", ".mms", ".sms" },
            { "mail", ".gm", "email", ".mail", "outlook" }, { "web", "chrome", "browser", "firefox", "opera", "webview" },
            { "cam", "camera", "GoogleCamera" }, { "img", "photos", "gallery" }, { "cal", "calendar" },
            { "clock", "deskclock", "clockpackage", ".clock" }, { "tune", "com.android.settings" }, { "pin", "apps.maps", "waze" },
            { "bag", "com.android.vending", "appstore", "samsungapps" }, { "folder", "documentsui", "nbu.files", "myfiles", "filemanager" },
            { "calc", "calculator" }, { "video", "youtube" }, { "note", "apps.youtube.music", "music" },
            { "doc", "apps.docs", ".keep", ".notes" }, { "search", "googlequicksearchbox" }, { "prompt", "spaghettotech.polpo" } };

    /** Line icon that stands for a well-known app, or null. */
    static String glyphOf(String pkg) {
        if (pkg == null)
            return null;
        if (pkg.contains("music"))
            return "note";
        for (String[] row : APPS)
            for (int i = 1; i < row.length; i++)
                if (pkg.contains(row[i]) && !(row[i].equals(".phone") && !pkg.endsWith(".phone")))
                    return row[0];
        return null;
    }

    // ── Switches and sliders ────────────────────────────────────────────────

    /** Switch or radio button of the painted skins, centred on cx, cy. */
    static void indicator(Canvas c, float cx, float cy, boolean toggle, boolean on, int accent) {
        int skin = LcdSkin.active, ink = LcdSkin.ink();
        live.setShader(null);
        live.setStyle(Paint.Style.FILL);
        float h = dp(18), w = toggle ? dp(34) : h;
        box.set(cx - w / 2, cy - h / 2, cx + w / 2, cy + h / 2);
        if (skin == LcdSkin.ANALOG) {
            if (toggle) {
                // Slide switch: a key in its slot, the lamp shows when it is on.
                RectF slot = ring2;
                slot.set(box);
                slot.inset(dp(0.5f), dp(0.5f));
                plain(c, slot, dp(3.5f), dp(1), 0, 0xFF59626A);
                plain(c, slot, dp(3.5f), 0, 0, on ? 0xFF3A2A16 : 0xFF050607);
                if (on)
                    plain(c, tiny(slot.left + dp(5), cy - dp(3.5f), slot.left + dp(8), cy + dp(3.5f)), dp(1), 0, 0, AMBER);
                float kw = dp(16), kx = on ? slot.right - kw - dp(1.5f) : slot.left + dp(1.5f);
                RectF key = tiny(kx, slot.top + dp(1.5f), kx + kw, slot.bottom - dp(1.5f));
                plain(c, key, dp(2.5f), 0, 0, 0xFFD3D7D8);
                live.setColor(0xFF8B959B);
                for (int i = -1; i <= 1; i++)
                    c.drawRect(kx + kw / 2 + i * dp(3) - dp(0.5f), cy - dp(3.5f), kx + kw / 2 + i * dp(3) + dp(0.5f), cy + dp(3.5f), live);
            } else {
                circle(c, cx, cy, dp(8.5f), 0xFF59626A);
                circle(c, cx, cy, dp(7.5f), 0xFF050607);
                circle(c, cx, cy, dp(4), on ? AMBER : 0xFF23292E);
            }
            return;
        }
        if (skin == LcdSkin.GLASS) {
            plain(c, box, h / 2, 0, 0, on && toggle ? 0xF2FFFFFF : 0x33FFFFFF);
            if (toggle)
                circle(c, on ? box.right - h / 2 : box.left + h / 2, cy, h / 2 - dp(3), on ? SLATE : 0xFFFFFFFF);
            else if (on)
                circle(c, cx, cy, dp(4.5f), 0xFFFFFFFF);
            return;
        }
        if (LcdSkin.sheet(skin)) {
            float line = dp(1.25f);
            if (on && toggle)
                plain(c, box, h / 2, 0, 0, ink);
            live.setStyle(Paint.Style.STROKE);
            live.setStrokeWidth(line);
            live.setColor(on ? ink : a(ink, 0x90));
            box.inset(line / 2, line / 2);
            c.drawRoundRect(box, h / 2, h / 2, live);
            if (toggle)
                circle(c, on ? cx + w / 2 - h / 2 : cx - w / 2 + h / 2, cy, dp(on ? 5.5f : 4.5f), on ? LcdSkin.paper() : a(ink, 0xB0));
            else if (on)
                circle(c, cx, cy, dp(4.5f), ink);
            return;
        }
        boolean cyber = LcdSkin.cyber(skin);
        int main = LcdSkin.keyBg();
        float rad = cyber ? dp(2) : h / 2;
        live.setColor(!on || !toggle ? cyber ? a(ink, 0x0C) : 0xFFFFFFFF : cyber ? a(ink, 0x38) : main);
        c.drawRoundRect(box, rad, rad, live);
        live.setStyle(Paint.Style.STROKE);
        float line = dp(skin == LcdSkin.COMIC ? 2 : 1);
        live.setStrokeWidth(line);
        live.setColor(!cyber || on ? ink : a(ink, 0x60));
        box.inset(line / 2, line / 2);
        c.drawRoundRect(box, rad, rad, live);
        live.setStyle(Paint.Style.FILL);
        if (!toggle && !on)
            return;
        float kx = !toggle ? cx : on ? cx + w / 2 - h / 2 : cx - w / 2 + h / 2, r = toggle ? h / 2 - dp(3) : h / 2 - dp(5);
        if (cyber) {
            live.setColor(on ? ink : a(ink, 0x80));
            c.drawRect(kx - r, cy - r, kx + r, cy + r, live);
        } else {
            circle(c, kx, cy, r, toggle ? on ? 0xFFFFFFFF : ink : main);
        }
    }

    private static final RectF ring2 = new RectF(), tiny = new RectF();

    private static RectF tiny(float l, float t, float r, float b) {
        tiny.set(l, t, r, b);
        return tiny;
    }

    private static void circle(Canvas c, float x, float y, float r, int color) {
        live.setShader(null);
        live.setStyle(Paint.Style.FILL);
        live.setColor(color);
        c.drawCircle(x, y, r, live);
    }

    /** Slider of the painted skins. */
    static void slider(Canvas c, float left, float right, float cy, float f, boolean dragging) {
        int skin = LcdSkin.active, ink = LcdSkin.ink();
        float x = left + (right - left) * f;
        live.setShader(null);
        live.setStyle(Paint.Style.FILL);
        if (skin == LcdSkin.ANALOG) {
            // Fader: slot, lit strip, printed scale and a key-like handle.
            live.setColor(a(LEGEND, 0x66));
            for (int i = 0; i <= 10; i++) {
                float tx = left + (right - left) * i / 10f;
                c.drawRect(tx - dp(0.5f), cy + dp(12), tx + dp(0.5f), cy + dp(i % 5 == 0 ? 17 : 15), live);
            }
            RectF slot = tiny(left - dp(2), cy - dp(2.5f), right + dp(2), cy + dp(2.5f));
            plain(c, slot, dp(2.5f), dp(1), 0, 0xFF59626A);
            plain(c, slot, dp(2.5f), 0, 0, 0xFF020304);
            if (x > left + dp(1))
                plain(c, tiny(left, cy - dp(1), x, cy + dp(1)), dp(1), 0, 0, AMBER);
            float kw = dp(dragging ? 8 : 7), kh = dp(dragging ? 11.5f : 10.5f);
            RectF key = tiny(x - kw, cy - kh, x + kw, cy + kh);
            plain(c, key, dp(2.5f), dp(1), dp(0.6f), 0xFF000000);
            plain(c, key, dp(2.5f), 0, 0, 0xFFD3D7D8);
            live.setColor(0xFF39424A);
            c.drawRect(x - dp(0.75f), cy - kh + dp(3), x + dp(0.75f), cy + kh - dp(3), live);
            return;
        }
        boolean cyber = LcdSkin.cyber(skin), paper = LcdSkin.sheet(skin), glass = skin == LcdSkin.GLASS;
        float half = dp(cyber ? 1 : paper ? 0.7f : 2), rad = cyber ? 0 : half;
        live.setColor(a(ink, glass ? 0x48 : 0x38));
        c.drawRoundRect(left, cy - half, right, cy + half, rad, rad, live);
        live.setColor(cyber || glass || paper ? ink : LcdSkin.keyBg());
        c.drawRoundRect(left, cy - half, x, cy + half, rad, rad, live);
        if (paper) {
            circle(c, x, cy, dp(dragging ? 8 : 6.5f), ink);
        } else if (glass) {
            circle(c, x, cy + dp(0.8f), dp(dragging ? 11 : 9.5f), 0x30000000);
            circle(c, x, cy, dp(dragging ? 10.5f : 9), 0xFFFFFFFF);
        } else if (cyber) {
            live.setColor(LcdSkin.paper());
            c.drawRect(x - dp(4), cy - dp(9), x + dp(4), cy + dp(9), live);
            live.setColor(ink);
            c.drawRect(x - dp(2), cy - dp(dragging ? 9 : 7), x + dp(2), cy + dp(dragging ? 9 : 7), live);
        } else {
            float r = dp(dragging ? 10 : 8);
            circle(c, x, cy, r, 0xFFFFFFFF);
            live.setStyle(Paint.Style.STROKE);
            live.setStrokeWidth(dp(2));
            live.setColor(ink);
            c.drawCircle(x, cy, r, live);
            live.setStyle(Paint.Style.FILL);
        }
    }

    // ── Backgrounds ─────────────────────────────────────────────────────────

    /** Wallpaper of a skin; mini is the strip on its menu card. */
    static Bitmap background(int skin, int w, int h, boolean mini) {
        Bitmap b = Bitmap.createBitmap(Math.max(1, w), Math.max(1, h), Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        if (skin == LcdSkin.COMIC)
            screen(c, w, h);
        else if (LcdSkin.sheet(skin)) {
            // One grain, printed in the tone of the page.
            Paint p = new Paint(Paint.FILTER_BITMAP_FLAG);
            if (skin == LcdSkin.PAPER_CREAM)
                p.setColorFilter(grain(0xFFF3E9D3, 1.1f));
            picture(c, R.drawable.pa_bg, w, h, mini, 0.4f, p);
        } else
            picture(c, R.drawable.cy_bg, w, h, mini, 0f, new Paint(Paint.FILTER_BITMAP_FLAG));
        return b;
    }

    /** Moves the mean colour of pa_bg to another page colour and keeps its grain. */
    private static android.graphics.ColorFilter grain(int page, float k) {
        return new android.graphics.ColorMatrixColorFilter(new float[] {
                k, 0, 0, 0, (page >> 16 & 0xFF) - 242.3f * k,
                0, k, 0, 0, (page >> 8 & 0xFF) - 238.4f * k,
                0, 0, k, 0, (page & 0xFF) - 233.0f * k,
                0, 0, 0, 1, 0 });
    }

    /** Picture scaled to cover; at is the strip shown on a card. */
    private static void picture(Canvas c, int id, int w, int h, boolean mini, float at, Paint p) {
        android.graphics.BitmapFactory.Options o = new android.graphics.BitmapFactory.Options();
        o.inScaled = false;
        Bitmap b = android.graphics.BitmapFactory.decodeResource(res, id, o);
        float k = Math.max(w / (float) b.getWidth(), mini ? 0f : h / (float) b.getHeight());
        float top = mini ? -at * b.getHeight() * k : h - b.getHeight() * k, left = (w - b.getWidth() * k) / 2f;
        c.drawBitmap(b, null, new RectF(left, top, left + b.getWidth() * k, top + b.getHeight() * k), p);
        b.recycle();
    }

    /** Fine printing screen fading in towards the lower right corner. */
    private static void screen(Canvas c, int w, int h) {
        c.drawColor(0xFFF6F4EE);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(0xFFC9CDD2);
        float step = dp(7), rowH = step * 0.866f;
        int row = 0;
        for (float y = 0; y < h + step; y += rowH, row++)
            for (float x = (row & 1) * step / 2; x < w + step; x += step) {
                float g = (x / w * 0.55f + y / h * 0.85f) - 0.52f;
                if (g > 0.02f)
                    c.drawCircle(x, y, Math.min(step * 0.40f, step * 0.52f * g), p);
            }
    }

    // ── Icons and photos ────────────────────────────────────────────────────

    /** App icon of the painted skins: a line icon, or the glyph mask (diff over max). */
    static Bitmap icon(int skin, float[] diff, float max, int n, String name) {
        boolean cyber = LcdSkin.cyber(skin);
        int ink = LcdSkin.shade(skin, 3), glyph = skin == LcdSkin.ANALOG ? 0xFFDFE4E6 : cyber ? 0xFFE8ECF2 : ink;
        Bitmap out = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        RectF q = new RectF();
        float in = n * 0.10f, u = n / 50f;
        if (skin == LcdSkin.ANALOG) {
            q.set(u, u, n - u, n - 2.5f * u);
            float r = 5 * u;
            p.setColor(0x38141A1E);
            c.drawRoundRect(q.left - 0.8f * u, q.top + u, q.right + 0.8f * u, q.bottom + 2.2f * u, r, r, p);
            p.setColor(0xFF1C2125);
            c.drawRoundRect(q.left - 0.8f * u, q.top - 0.8f * u, q.right + 0.8f * u, q.bottom + 0.8f * u, r, r, p);
            p.setColor(DARK_KEY);
            c.drawRoundRect(q, r, r, p);
            in = n * 0.14f;
        } else if (skin == LcdSkin.GLASS) {
            float line = 0.7f * u;
            q.set(line / 2, line / 2, n - line / 2, n - line / 2);
            p.setColor(0x2BFFFFFF);
            c.drawRoundRect(q, 17 * u, 17 * u, p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(line);
            p.setShader(new LinearGradient(0, 0, 0, n, 0x59FFFFFF, 0x1AFFFFFF, Shader.TileMode.CLAMP));
            c.drawRoundRect(q, 17 * u, 17 * u, p);
            p.setShader(null);
            in = n * 0.14f;
        } else if (LcdSkin.sheet(skin)) {
            in = 0f;
        } else {
            float line = n * (cyber ? 0.020f : 0.045f), sh = cyber ? 0f : n * 0.05f;
            q.set(line / 2, line / 2, n - sh - line / 2, n - sh - line / 2);
            Path tile = new Path();
            if (cyber) {
                float cut = n * 0.16f;
                tile.moveTo(q.left, q.top);
                tile.lineTo(q.right, q.top);
                tile.lineTo(q.right, q.bottom - cut);
                tile.lineTo(q.right - cut, q.bottom);
                tile.lineTo(q.left, q.bottom);
                tile.close();
            } else {
                tile.addRect(q, Path.Direction.CW);
                p.setColor(ink);
                c.drawRect(q.left + sh, q.top + sh, q.right + sh + line / 2, q.bottom + sh + line / 2, p);
            }
            p.setColor(cyber ? 0xFF181B21 : 0xFFFFFFFF);
            c.drawPath(tile, p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(line);
            p.setColor(cyber ? 0xFF2F343D : ink);
            c.drawPath(tile, p);
        }
        p.setStyle(Paint.Style.FILL);
        if (name != null) {
            float size = n * (LcdSkin.sheet(skin) ? 0.92f : 0.50f), mid = n / 2f - (skin == LcdSkin.COMIC ? n * 0.025f : 0f);
            glyph(c, name, mid, mid, size, skin == LcdSkin.COMIC ? 2f : LcdSkin.sheet(skin) ? 1.25f : 1.5f, glyph, p);
            return out;
        }
        int[] px = new int[n * n];
        for (int i = 0; i < px.length; i++) {
            float v = diff[i] / max;
            float d = Math.max(0f, Math.min(1f, (v - 0.52f) / 0.10f)), l = Math.max(0f, Math.min(1f, (v - 0.20f) / 0.10f));
            px[i] = a(glyph, Math.round(255 * Math.max(d, l * 0.30f)));
        }
        Bitmap art = Bitmap.createBitmap(px, n, n, Bitmap.Config.ARGB_8888);
        c.drawBitmap(art, null, new RectF(in, in, n - in, n - in), partPaint);
        return out;
    }

    private static final int[] INKS = { 0xFF141414, 0xFF3F4A56, 0xFF87919B, 0xFFD5DADF, 0xFFFFFFFF };

    /** One pixel of a converted photo; v is its brightness, 0 to 1. */
    static int photo(int skin, float v, int x, int y) {
        if (skin == LcdSkin.COMIC)
            return LcdSkin.halftone(INKS, v, x, y);
        if (LcdSkin.sheet(skin))
            return LcdSkin.mix(LcdSkin.shade(skin, 3), LcdSkin.shade(skin, 0), v);
        if (LcdSkin.cyber(skin)) {
            int bg = LcdSkin.shade(skin, 0), ink = LcdSkin.shade(skin, 3), hot = LcdSkin.shade(skin, 2);
            int mid = LcdSkin.mix(LcdSkin.mix(bg, hot, 0.45f), LcdSkin.mix(bg, ink, 0.45f), v);
            return v < 0.5f ? LcdSkin.mix(bg, mid, v * 2f) : LcdSkin.mix(mid, LcdSkin.mix(ink, 0xFFFFFFFF, 0.45f), v * 2f - 1f);
        }
        if (skin == LcdSkin.GLASS)
            return LcdSkin.mix(0xFF1A2026, 0xFFF4F6F8, v);
        // Amber display.
        return v < 0.55f ? LcdSkin.mix(0xFF0A0805, 0xFFA85C12, v / 0.55f)
                : v < 0.85f ? LcdSkin.mix(0xFFA85C12, 0xFFFFB347, (v - 0.55f) / 0.30f)
                        : LcdSkin.mix(0xFFFFB347, 0xFFFFF0D2, (v - 0.85f) / 0.15f);
    }

    // ── Theme cards and start screens ───────────────────────────────────────

    /** Sample of a skin on its card in the theme menu. */
    static void card(Canvas c, int skin, String name, boolean selected, float w, float h, Paint text) {
        int ink = LcdSkin.shade(skin, 3);
        float pad = dp(14);
        RectF q = new RectF(pad, dp(12), w - pad, h - dp(12));
        int on = 0xFFFFFFFF, soft = 0xADFFFFFF;
        if (skin == LcdSkin.GLASS) {
            float rad = dp(18);
            plain(c, q, rad, 0, 0, 0x57222A32);
            pane(c, q, rad);
        } else if (LcdSkin.sheet(skin)) {
            for (int i = 0; i < 4; i++)
                plain(c, q, 0, dp(3.6f - i * 1.1f), dp(3.2f - i * 0.8f), sheetShadow(skin, false));
            plain(c, q, 0, 0, 0, LcdSkin.shade(skin, 0));
            on = ink;
            soft = a(ink, 0x9E);
        } else if (skin == LcdSkin.ANALOG) {
            q.right = w - pad - dp(66);
            display(c, q);
            on = LEGEND;
            soft = AMBER;
            float kh = (q.height() + dp(1)) / 2f - dp(3);
            RectF k = new RectF(w - pad - dp(54), q.top - dp(1), w - pad, q.top - dp(1) + kh);
            cap(c, k, LIGHT_KEY);
            glyph(c, "sun", k.centerX(), k.centerY(), dp(18), 1.5f, LABEL, live);
            k.offset(0, kh + dp(6));
            cap(c, k, DARK_KEY);
            glyph(c, "go", k.centerX(), k.centerY(), dp(18), 1.6f, LEGEND, live);
        } else {
            on = 0xFFE8ECF2;
            soft = ink;
            q.left = dp(2);
        }
        float x = q.left + dp(16);
        text.setTextSize(dp(12));
        text.setColor(soft);
        c.drawText(name, x, q.top + dp(21), text);
        if (selected)
            c.drawText("On", q.right - dp(14) - text.measureText("On"), q.top + dp(21), text);
        float size = Math.min(dp(38), h * 0.40f), base = q.bottom - dp(14);
        if (skin == LcdSkin.ANALOG) {
            float dh = size * 0.78f, cw = dh * 0.80f;
            lines(c, "12", x, base, cw * 2, dh, on, 0xFF0A0C0E);
            live.setShader(null);
            live.setColor(on);
            float sq = dh * 0.10f, m = x + cw * 2 + dh * 0.14f;
            c.drawRect(m - sq / 2, base - dh * 0.70f, m + sq / 2, base - dh * 0.70f + sq, live);
            c.drawRect(m - sq / 2, base - dh * 0.30f, m + sq / 2, base - dh * 0.30f + sq, live);
            lines(c, "45", x + cw * 2 + dh * 0.28f, base, cw * 2, dh, on, 0xFF0A0C0E);
        } else {
            Typeface keep = text.getTypeface();
            if (skin == LcdSkin.GLASS)
                text.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
            text.setTextSize(size);
            text.setColor(on);
            c.drawText("12:45", x - dp(1), base, text);
            if (LcdSkin.cyber(skin)) {
                text.setColor(ink);
                c.drawText(":", x - dp(1) + text.measureText("12"), base, text);
                glyph(c, "moon", q.right - dp(30), base - size * 0.36f, dp(28), 1.4f, LcdSkin.shade(skin, 2), live);
            } else {
                glyph(c, "sun", q.right - dp(30), base - size * 0.36f, dp(28), 1.4f, on, live);
            }
            text.setTypeface(keep);
        }
    }

    /** Start screen of the painted skins; t in milliseconds. */
    static void boot(Canvas c, int skin, String name, Paint text, float w, float h, long t) {
        float f = Math.max(0f, Math.min(1f, (t - 60) / 520f));
        float e = 1f - (1f - f) * (1f - f) * (1f - f);
        text.setTextSize(dp(30));
        text.setLetterSpacing(LcdSkin.sheet(skin) || skin == LcdSkin.GLASS ? 0f : 0.06f);
        float tw = text.measureText(name), x = (w - tw) / 2f, y = h * 0.46f;
        int color = LcdSkin.shade(skin, 3);
        if (skin == LcdSkin.ANALOG || skin == LcdSkin.GLASS) {
            // A display lights up in the metal; a pane comes forward.
            float pw = Math.max(tw + dp(72), w * 0.62f), ph = dp(112), k = skin == LcdSkin.GLASS ? 0.90f + 0.10f * e : 1f;
            RectF q = new RectF((w - pw * k) / 2f, y - dp(10) - ph * k / 2f, (w + pw * k) / 2f, y - dp(10) + ph * k / 2f);
            if (skin == LcdSkin.ANALOG) {
                display(c, q);
                live.setColor(AMBER);
                c.drawRect(x, y + dp(16), x + tw * e, y + dp(17.5f), live);
            } else {
                plain(c, q, dp(24), 0, 0, a(0xFF222A32, Math.round(0x66 * e)));
                pane(c, q, dp(24));
            }
        } else {
            // A fine line runs under the title.
            live.setShader(null);
            live.setStyle(Paint.Style.FILL);
            live.setColor(a(color, 0x38));
            c.drawRect(x, y + dp(18), x + tw, y + dp(19), live);
            live.setColor(skin == LcdSkin.COMIC ? RED : color);
            c.drawRect(x, y + dp(17.5f), x + tw * e, y + dp(19), live);
        }
        float shown = Math.max(0f, Math.min(1f, (t - 160) / 300f));
        text.setColor(a(color, Math.round(255 * shown)));
        c.drawText(name, x, y, text);
        text.setLetterSpacing(0f);
    }
}
