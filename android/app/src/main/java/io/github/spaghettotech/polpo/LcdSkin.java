package io.github.spaghettotech.polpo;

import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.AdaptiveIconDrawable;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;

/**
 * The three retro skins (1.20.0, {@link #MALL} since 1.21.0). Unlike the other themes, which only
 * change colours, a skin also changes shapes, type, icons, photos, widgets,
 * sliders and the home background.
 *
 * <ul>
 * <li>{@link #POCKET}: green handheld console. Four shades, chunky pixels,
 * stepped corners.</li>
 * <li>{@link #CHRONO}: digital watch. Grey-green glass, seven-segment digits
 * over their unlit "ghosts", chamfered bezel.</li>
 * <li>{@link #MALL}: a 1990s American mall. Cream paper with brush strokes,
 * marker lettering, ink outlines with hard shadows, pop-art pictures. Not an
 * LCD: it shares the machinery, see {@link #lcd()}.</li>
 * <li>{@link #COMIC}, {@link #cyber cyberpunk}, {@link #ANALOG},
 * {@link #PAPER}, {@link #GLASS} (1.22.0): drawn
 * by {@link SkinArt}.</li>
 * </ul>
 *
 * Everything heavy (icons, photos, textures) is rendered once into a bitmap;
 * nothing here animates by itself.
 */
final class LcdSkin {

    static final int NONE = 0;
    static final int POCKET = 1;
    static final int CHRONO = 2;
    /** Blue display of 1.20.0, replaced by MALL; only met in old settings. */
    private static final int RETIRED_BACKLIT = 3;
    static final int MALL = 4;
    static final int COMIC = 5;
    static final int CYBER_VIOLET = 6;
    static final int CYBER_EMBER = 7;
    static final int CYBER_ACID = 8;
    /** Theme of 1.22.0, removed in 1.22.1; {@link #valid} turns it into PAPER. */
    static final int ANALOG = 9;
    static final int PAPER = 10;
    /** Theme of 1.22.0, removed in 1.22.1; {@link #valid} turns it into PAPER. */
    static final int GLASS = 11;
    /** PAPER on cream sheets (1.27.0). */
    static final int PAPER_CREAM = 12;
    /** Dark sheets of 1.27.0, removed in 1.28.0; {@link #valid} turns it into PAPER_CREAM. */
    private static final int PAPER_DARK = 13;
    private static final int LAST = PAPER_CREAM;

    /** Skin on screen, or NONE. Written on the UI thread, read anywhere. */
    static volatile int active = NONE;
    /** Draw app icons and pictures with the LCD's own shades. */
    static volatile boolean pictures = true;

    static float density = 3f;

    /** Private-use glyph of the LCD fonts: every dot or segment lit. */
    static final char GHOST = '\uE000';

    // Shades from the empty glass (0) to a fully lit pixel (3).
    private static final int[][] SHADES = {
            { 0xFF000000, 0xFF555555, 0xFFAAAAAA, 0xFFFFFFFF },
            { 0xFFA9C92B, 0xFF7E9E12, 0xFF306230, 0xFF0F380F },
            { 0xFFC9D1BF, 0xFFA3AC9A, 0xFF5A6359, 0xFF141A17 },
            { 0xFFFBF1DC, 0xFFE2D3B4, 0xFF7A3FA0, 0xFF2A1A5E },
            { 0xFFFBF1DC, 0xFFE2D3B4, 0xFF7A3FA0, 0xFF2A1A5E },
            { 0xFFFFFFFF, 0xFFD5DADF, 0xFFD3261A, 0xFF141414 },
            { 0xFF0B0C10, 0xFF23272E, 0xFF9B7BFF, 0xFF74D2EE },
            { 0xFF0D0B0A, 0xFF2B2622, 0xFFFF6B2C, 0xFFFFB067 },
            { 0xFF0A0C0B, 0xFF232A26, 0xFFF0509A, 0xFFB6E35C },
            { 0xFF0B0D0F, 0xFF3A4249, 0xFFF2A24A, 0xFFE9EDEF },
            { 0xFFFDFCF9, 0xFFC9C6BE, 0xFF1D2733, 0xFF1D2733 },
            { 0xFF2C3640, 0xFF5A656F, 0xFFFFFFFF, 0xFFFFFFFF },
            { 0xFFFDF6E7, 0xFFD9CCB0, 0xFF3B2B1E, 0xFF3B2B1E } };

    // Extra inks of MALL.
    static final int TEAL = 0xFF0B7F86;
    static final int PURPLE = 0xFF7A3FA0;
    static final int PINK = 0xFFD63A58;
    static final int YELLOW = 0xFFFFC84A;
    static final int CREAM = 0xFFFFF8E8;

    private LcdSkin() {
    }

    static boolean on() {
        return active != NONE;
    }

    /** A display made of pixels or segments (not MALL). */
    static boolean lcd() {
        return active == POCKET || active == CHRONO;
    }

    /** Stored skin number to one that exists. */
    static int valid(int stored) {
        return stored == RETIRED_BACKLIT ? MALL : stored == PAPER_DARK ? PAPER_CREAM : stored == ANALOG || stored == GLASS ? PAPER : stored < NONE || stored > LAST ? NONE : stored;
    }

    static boolean cyber(int skin) {
        return skin >= CYBER_VIOLET && skin <= CYBER_ACID;
    }

    /** The paper skins: same layout, other sheets and inks. */
    static boolean sheet(int skin) {
        return skin == PAPER || skin == PAPER_CREAM;
    }

    /** Modern skins with a light background: the system bars get dark icons. */
    static boolean light() {
        return active == ANALOG || active == PAPER || active == PAPER_CREAM;
    }

    /** Skins painted by SkinArt. */
    static boolean painted(int skin) {
        return skin >= COMIC;
    }

    /** Skins with a layout of their own: no title bars on widgets, flush menu and command bar. */
    static boolean modern() {
        return active >= CYBER_VIOLET;
    }

    /** Value of the launcher_font setting that belongs to a skin. */
    static String font(int skin) {
        return skin == POCKET ? "font:lcd_pocket" : skin == CHRONO ? "font:lcd_chrono"
                : skin == COMIC || skin == ANALOG ? "sans-serif-condensed" : sheet(skin) ? "serif"
                        : skin == GLASS ? "sans-serif" : cyber(skin) ? "font:chakrapetch" : "font:retro_mall";
    }

    /** Lettering of the skin on screen, for words painted in the background. */
    static android.graphics.Typeface face = null;

    static boolean retired(int stored) {
        return stored == RETIRED_BACKLIT || stored == ANALOG || stored == GLASS || stored == PAPER_DARK;
    }

    /** Skins whose edges come with the material instead of a drawn line. */
    static boolean edged() {
        return active >= ANALOG;
    }

    /** Fine dividing line of the cyberpunk skins. */
    static int hairline(int skin) {
        return shade(skin, 1);
    }

    /** Fill and text of the main button of a group. */
    static int keyBg() {
        return active == MALL ? PINK : active == COMIC ? SkinArt.RED : active == ANALOG ? SkinArt.DARK_KEY : ink();
    }

    /** Fill of a widget key: 0 plain, 1 secondary, 2 main. */
    static int keyFill(int level) {
        if (level == 2)
            return keyBg();
        if (active == MALL)
            return level == 1 ? YELLOW : CREAM;
        if (active == COMIC)
            return level == 1 ? 0xFFE9EAEC : 0xFFFFFFFF;
        if (active == ANALOG)
            return level == 1 ? SkinArt.DARK_KEY : SkinArt.LIGHT_KEY;
        if (sheet(active))
            return alpha(ink(), level == 1 ? 0x14 : 0x00);
        if (active == GLASS)
            return level == 1 ? 0x38FFFFFF : 0x1CFFFFFF;
        if (cyber(active))
            return level == 1 ? 0xFF20252D : 0xFF181B21;
        return alpha(ink(), level == 1 ? 0x2E : 0x0E);
    }

    static int keyFg() {
        return modern() || lcd() ? paper() : active == MALL ? CREAM : 0xFFFFFFFF;
    }

    /** Lettering of a widget key. */
    static int keyText(int level) {
        return active == ANALOG ? SkinArt.legend(level) : level == 2 ? keyFg()
                : cyber(active) && level == 0 ? 0xFFE6EAF0 : ink();
    }

    /** Outline of a widget key. */
    static int keyLine(int level) {
        return !cyber(active) ? ink() : level == 2 ? ink() : hairline(active);
    }

    /** Metal, paper or glass margin around the content of a frame, in dp. */
    static float rim(boolean foot) {
        return active == ANALOG ? foot ? 11 : 8 : sheet(active) ? foot ? 8 : 5 : active == GLASS ? foot ? 8 : 2 : 0;
    }

    static int shade(int skin, int level) {
        return SHADES[skin][Math.max(0, Math.min(3, level))];
    }

    static int ink() {
        return shade(active, 3);
    }

    static int paper() {
        return shade(active, 0);
    }

    /** Title bars are printed in reverse: lit bar, glass-coloured text. */
    static int titleBg(int skin) {
        if (cyber(skin))
            return 0xFF14171C;
        if (skin >= ANALOG)
            return 0x00FFFFFF & shade(skin, 0);
        return skin == COMIC ? 0xFF141414 : skin == MALL ? TEAL : skin == CHRONO ? 0xFF1B1E21 : shade(skin, 3);
    }

    static int titleFg(int skin) {
        if (cyber(skin))
            return mix(shade(skin, 3), 0xFFFFFFFF, 0.65f);
        return skin == ANALOG ? SkinArt.LABEL : sheet(skin) ? shade(skin, 3) : skin == MALL ? CREAM : skin == CHRONO ? 0xFFE8ECDF
                : skin >= COMIC ? 0xFFFFFFFF : shade(skin, 0);
    }

    /** Bar with name and pin shown over a widget while it is being arranged. */
    static int toolsBg() {
        return sheet(active) ? ink() : active == GLASS ? 0xF22C3640 : active == ANALOG ? SkinArt.DARK_KEY : titleBg(active);
    }

    static int toolsFg() {
        return sheet(active) ? paper() : active == GLASS ? 0xFFFFFFFF : active == ANALOG ? SkinArt.LEGEND : titleFg(active);
    }

    static float dp(float v) {
        return v * density;
    }

    static int alpha(int color, int a) {
        return (color & 0x00FFFFFF) | (a << 24);
    }

    // ── Shapes ──────────────────────────────────────────────────────────────

    /** Corner radius of plain rounded surfaces under the current skin. */
    static float corner(float normalPx) {
        if (painted(active))
            return Math.min(normalPx, dp(active == GLASS ? 14 : active == ANALOG ? 4 : active == COMIC ? 0 : sheet(active) ? 1 : 2));
        if (!lcd())
            return normalPx;
        return active == CHRONO ? Math.min(normalPx, dp(2)) : 0f;
    }

    /** Outline of a window, card or button. */
    static void framePath(int skin, Path p, RectF r, boolean small) {
        p.reset();
        if (skin == POCKET) {
            // Two pixel steps on each corner.
            float s = Math.min(dp(small ? 2f : 3f), Math.min(r.width(), r.height()) / 6f);
            float l = r.left, t = r.top, rr = r.right, b = r.bottom;
            p.moveTo(l + 2 * s, t);
            p.lineTo(rr - 2 * s, t);
            p.lineTo(rr - 2 * s, t + s);
            p.lineTo(rr - s, t + s);
            p.lineTo(rr - s, t + 2 * s);
            p.lineTo(rr, t + 2 * s);
            p.lineTo(rr, b - 2 * s);
            p.lineTo(rr - s, b - 2 * s);
            p.lineTo(rr - s, b - s);
            p.lineTo(rr - 2 * s, b - s);
            p.lineTo(rr - 2 * s, b);
            p.lineTo(l + 2 * s, b);
            p.lineTo(l + 2 * s, b - s);
            p.lineTo(l + s, b - s);
            p.lineTo(l + s, b - 2 * s);
            p.lineTo(l, b - 2 * s);
            p.lineTo(l, t + 2 * s);
            p.lineTo(l + s, t + 2 * s);
            p.lineTo(l + s, t + s);
            p.lineTo(l + 2 * s, t + s);
            p.close();
        } else if (skin == CHRONO) {
            float c = Math.min(dp(small ? 5f : 11f), Math.min(r.width(), r.height()) / 4f);
            p.moveTo(r.left + c, r.top);
            p.lineTo(r.right - c, r.top);
            p.lineTo(r.right, r.top + c);
            p.lineTo(r.right, r.bottom - c);
            p.lineTo(r.right - c, r.bottom);
            p.lineTo(r.left + c, r.bottom);
            p.lineTo(r.left, r.bottom - c);
            p.lineTo(r.left, r.top + c);
            p.close();
        } else if (cyber(skin)) {
            // One cut corner. Kept convex: other shapes are slow to clip.
            float c = Math.min(dp(small ? 7f : 12f), Math.min(r.width(), r.height()) / 3f);
            p.moveTo(r.left, r.top);
            p.lineTo(r.right, r.top);
            p.lineTo(r.right, r.bottom - c);
            p.lineTo(r.right - c, r.bottom);
            p.lineTo(r.left, r.bottom);
            p.close();
        } else if (skin == ANALOG) {
            // Room for the rim of the display or the shadow of the plate.
            float in = small ? 0f : dp(2), c = dp(small ? 4.5f : 5f);
            p.addRoundRect(r.left + in, r.top + in, r.right - in, r.bottom - in - (small ? 0f : dp(0.6f)), c, c, Path.Direction.CW);
        } else if (skin == COMIC) {
            float gap = small ? 0f : dp(SHADOW);
            p.addRect(r.left, r.top, r.right - gap, r.bottom - gap, Path.Direction.CW);
        } else if (sheet(skin)) {
            if (small)
                p.addRect(r, Path.Direction.CW);
            else
                p.addRect(r.left + dp(5), r.top + dp(3), r.right - dp(5), r.bottom - dp(8), Path.Direction.CW);
        } else if (skin == GLASS) {
            float c = Math.min(dp(small ? 12 : 24), Math.min(r.width(), r.height()) / 2f);
            p.addRoundRect(r, c, c, Path.Direction.CW);
        } else {
            // Windows and cards leave room for their hard shadow.
            float gap = small ? 0f : dp(SHADOW);
            RectF q = new RectF(r.left, r.top, r.right - gap, r.bottom - gap);
            float c = Math.min(dp(small ? 9f : 14f), Math.min(q.width(), q.height()) / 2f);
            p.addRoundRect(q, c, c, Path.Direction.CW);
        }
    }

    static final float SHADOW = 4f;

    /** Solid offset shadow of a MALL window or card. */
    static void drawShadow(Canvas c, Path shape, Paint paint, int color) {
        int save = c.save();
        c.clipOutPath(shape);
        c.translate(dp(SHADOW), dp(SHADOW));
        paint.setShader(null);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(color);
        c.drawPath(shape, paint);
        c.restoreToCount(save);
    }

    /** Glass texture and inner line over an already filled window shape. */
    static void drawSurface(Canvas c, Path shape, Path inner, Paint paint, boolean plate) {
        int skin = active;
        if (skin == MALL) {
            drawShadow(c, shape, paint, ink());
            return;
        }
        if (painted(skin)) {
            SkinArt.surface(c, shape, paint, plate);
            return;
        }
        Shader tex = texture(skin);
        paint.setStyle(Paint.Style.FILL);
        if (tex != null) {
            paint.setColor(0xFFFFFFFF);
            paint.setShader(tex);
            c.drawPath(shape, paint);
            paint.setShader(null);
        }
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(dp(1));
        paint.setColor(skin == POCKET ? shade(skin, 1) : alpha(shade(skin, 3), 0x70));
        c.drawPath(inner, paint);
    }

    private static final Shader[] textures = new Shader[LAST + 1];
    private static float textureDensity = 0f;

    /** Tiled pixel grid of the console. */
    static synchronized Shader texture(int skin) {
        if (skin != POCKET)
            return null;
        if (textureDensity != density) {
            java.util.Arrays.fill(textures, null);
            textureDensity = density;
        }
        if (textures[skin] != null)
            return textures[skin];
        Bitmap bmp;
        Paint p = new Paint();
        int cell = Math.max(3, Math.round(dp(2.5f)));
        bmp = Bitmap.createBitmap(cell, cell, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        p.setColor(0x140F380F);
        c.drawRect(cell - 1, 0, cell, cell, p);
        c.drawRect(0, cell - 1, cell - 1, cell, p);
        textures[skin] = new BitmapShader(bmp, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT);
        return textures[skin];
    }

    // ── Mall: brush strokes ─────────────────────────────────────────────────

    /** Text on the bar of a widget. */
    static int barText() {
        return titleFg(active);
    }

    /** Colours of widget bars, in turn; every one carries barText(). */
    static int barColor(int index) {
        if (lcd() || painted(active))
            return titleBg(active);
        int[] c = { TEAL, PURPLE, PINK };
        return c[Math.floorMod(index, c.length)];
    }

    /** One dry-brush stroke along a wave, from many offset bristles. */
    private static void brush(Canvas c, Paint p, float x0, float x1, float y, float amp,
            float waves, float width, float slope, int color, long seed) {
        java.util.Random rnd = new java.util.Random(seed);
        int hairs = 26, steps = 90;
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeJoin(Paint.Join.ROUND);
        Path path = new Path();
        for (int i = 0; i < hairs; i++) {
            float k = (i / (hairs - 1f) - 0.5f) * 2f;
            // Outer bristles start late, lift early and leave gaps.
            float from = Math.abs(k) * 0.05f * rnd.nextFloat() + 0.02f * rnd.nextFloat();
            float to = 1f - (0.04f + 0.13f * Math.abs(k)) * rnd.nextFloat();
            float dry = 0.62f + 0.38f * rnd.nextFloat();
            path.reset();
            boolean down = false;
            for (int s = 0; s <= steps; s++) {
                float t = s / (float) steps;
                boolean ink = t >= from && t <= to && !(t > dry && t < dry + 0.10f && (i % 3) == 0);
                if (!ink) {
                    down = false;
                    continue;
                }
                float a = (float) (t * waves * 2 * Math.PI);
                float px = x0 + (x1 - x0) * t - k * width * 0.22f;
                float py = y + slope * t + (float) Math.sin(a) * amp + k * width / 2f;
                if (down)
                    path.lineTo(px, py);
                else
                    path.moveTo(px, py);
                down = true;
            }
            p.setStrokeWidth(width / hairs * (1.15f + 0.8f * rnd.nextFloat()));
            p.setColor(color);
            c.drawPath(path, p);
        }
        p.setStyle(Paint.Style.FILL);
    }

    /** Teal swash with a purple zigzag over it, as on a 1990s paper cup. */
    static void drawSwash(Canvas c, float l, float t, float w, float h, boolean faded) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        int teal = faded ? 0xFF86D3CE : 0xFF1FA9A8, purple = faded ? 0xFFB79AD6 : PURPLE;
        brush(c, p, l - w * 0.06f, l + w * 1.04f, t + h * 0.56f, h * 0.17f, 1.15f, h * 0.44f, -h * 0.12f, teal, 7);
        brush(c, p, l + w * 0.03f, l + w * 0.97f, t + h * 0.56f, h * 0.20f, 3.1f, h * 0.10f, -h * 0.12f, purple, 21);
    }

    /** Small loose shapes: squiggle, triangle, ring, dots. */
    static void drawConfetti(Canvas c, Paint p, int kind, float x, float y, float s, int color) {
        p.setShader(null);
        p.setColor(color);
        p.setStrokeWidth(s * 0.17f);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeJoin(Paint.Join.ROUND);
        p.setStyle(Paint.Style.STROKE);
        Path q = new Path();
        switch (kind) {
            case 0:
                q.moveTo(x - s, y);
                for (int i = 0; i < 4; i++)
                    q.lineTo(x - s + (i + 1) * s * 0.5f, y + (i % 2 == 0 ? -s * 0.4f : s * 0.1f));
                c.drawPath(q, p);
                break;
            case 1:
                q.moveTo(x, y - s * 0.6f);
                q.lineTo(x + s * 0.6f, y + s * 0.45f);
                q.lineTo(x - s * 0.6f, y + s * 0.3f);
                q.close();
                c.drawPath(q, p);
                break;
            case 2:
                c.drawCircle(x, y, s * 0.42f, p);
                break;
            default:
                p.setStyle(Paint.Style.FILL);
                for (int i = 0; i < 9; i++)
                    c.drawCircle(x + (i % 3 - 1) * s * 0.42f, y + (i / 3 - 1) * s * 0.42f, s * 0.10f, p);
                break;
        }
        p.setStyle(Paint.Style.FILL);
    }

    /** Painted home background of any skin that is not an LCD. */
    static Bitmap background(int skin, int w, int h, android.graphics.Typeface face) {
        return skin == MALL ? mallBackground(w, h) : SkinArt.background(skin, w, h, false);
    }

    /** Home background: cream paper, one large swash, a few loose shapes. */
    static Bitmap mallBackground(int w, int h) {
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.RGB_565);
        Canvas c = new Canvas(b);
        c.drawColor(shade(MALL, 0));
        float band = Math.min(h * 0.36f, w * 0.75f);
        drawSwash(c, 0, h * 0.58f - band / 2f, w, band, true);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        int[] col = { 0xFFF59BAA, 0xFFFFD98A, 0xFF86D3CE, 0xFFB79AD6 };
        float[][] at = { { .13f, .21f }, { .55f, .14f }, { .86f, .27f }, { .38f, .33f }, { .68f, .37f },
                { .18f, .84f }, { .52f, .80f }, { .83f, .86f }, { .34f, .93f } };
        for (int i = 0; i < at.length; i++)
            drawConfetti(c, p, i % 4, at[i][0] * w, at[i][1] * h, dp(17), col[(i * 3 + 1) % 4]);
        return b;
    }

    // ── Pictures ────────────────────────────────────────────────────────────

    private static final int[] BAYER = { 0, 8, 2, 10, 12, 4, 14, 6, 3, 11, 1, 9, 15, 7, 13, 5 };

    private static float lum(int c) {
        return (0.2126f * Color.red(c) + 0.7152f * Color.green(c) + 0.0722f * Color.blue(c)) / 255f;
    }

    static int mix(int a, int b, float t) {
        return Color.rgb(Math.round(Color.red(a) + (Color.red(b) - Color.red(a)) * t),
                Math.round(Color.green(a) + (Color.green(b) - Color.green(a)) * t),
                Math.round(Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t));
    }

    /**
     * App icon as LCD pixels: whatever differs from the icon's own background
     * is lit, so every icon becomes a glyph on a small glass tile.
     */
    static Bitmap icon(Drawable raw, int skin, String pkg) {
        String known = painted(skin) ? SkinArt.glyphOf(pkg) : null;
        if (known != null)
            return SkinArt.icon(skin, null, 1f, 168, known);
        final int n = painted(skin) ? 168 : skin == MALL ? 144 : skin == CHRONO ? 32 : 24;
        final int up = skin >= MALL ? 1 : 4; // supersampling
        final int s = n * up;
        Bitmap big = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888);
        Canvas bc = new Canvas(big);
        if (raw instanceof AdaptiveIconDrawable) {
            // The layers without the round mask, cropped to the visible part.
            AdaptiveIconDrawable a = (AdaptiveIconDrawable) raw;
            int extra = s / 5;
            for (Drawable layer : new Drawable[] { a.getBackground(), a.getForeground() }) {
                if (layer == null)
                    continue;
                Rect old = layer.copyBounds();
                layer.setBounds(-extra, -extra, s + extra, s + extra);
                layer.draw(bc);
                layer.setBounds(old);
            }
        } else {
            Rect old = raw.copyBounds();
            raw.setBounds(0, 0, s, s);
            raw.draw(bc);
            raw.setBounds(old);
        }
        int[] src = new int[s * s];
        big.getPixels(src, 0, s, 0, 0, s, s);
        big.recycle();

        // Average each cell, alpha-weighted.
        float[][] cell = new float[n * n][4];
        for (int y = 0; y < s; y++) {
            for (int x = 0; x < s; x++) {
                int p = src[y * s + x];
                float[] q = cell[(y / up) * n + x / up];
                float a = Color.alpha(p) / 255f;
                q[0] += Color.red(p) * a;
                q[1] += Color.green(p) * a;
                q[2] += Color.blue(p) * a;
                q[3] += a;
            }
        }
        for (float[] q : cell) {
            if (q[3] > 0f)
                for (int i = 0; i < 3; i++)
                    q[i] /= q[3];
            q[3] /= up * up;
        }
        // Background: the most common colour along the edge of the artwork.
        java.util.HashMap<Integer, float[]> votes = new java.util.HashMap<>();
        for (int y = 0; y < n; y++) {
            int first = -1, last = -1;
            for (int x = 0; x < n; x++) {
                if (cell[y * n + x][3] > 0.8f) {
                    if (first < 0)
                        first = x;
                    last = x;
                }
            }
            for (int k = 0; k < 2 && first >= 0; k++) {
                float[] q = cell[y * n + (k == 0 ? first : last)];
                int key = (((int) q[0] >> 5) << 10) | (((int) q[1] >> 5) << 5) | ((int) q[2] >> 5);
                float[] v = votes.get(key);
                if (v == null) {
                    v = new float[4];
                    votes.put(key, v);
                }
                v[0]++;
                v[1] += q[0];
                v[2] += q[1];
                v[3] += q[2];
            }
        }
        float bgR = 255, bgG = 255, bgB = 255, best = 0;
        for (float[] v : votes.values()) {
            if (v[0] > best) {
                best = v[0];
                bgR = v[1] / v[0];
                bgG = v[2] / v[0];
                bgB = v[3] / v[0];
            }
        }
        float[] diff = new float[n * n];
        float max = 0f;
        for (int i = 0; i < diff.length; i++) {
            float[] q = cell[i];
            float dr = q[0] - bgR, dg = q[1] - bgG, db = q[2] - bgB;
            diff[i] = (float) Math.sqrt(0.30f * dr * dr + 0.55f * dg * dg + 0.15f * db * db) * q[3];
            max = Math.max(max, diff[i]);
        }
        max = Math.max(max * 0.85f, 24f);
        if (skin == MALL)
            return sticker(diff, max, n, bgR, bgG, bgB);
        if (painted(skin))
            return SkinArt.icon(skin, diff, max, n, null);

        int[] out = new int[n * n];
        for (int y = 0; y < n; y++) {
            for (int x = 0; x < n; x++) {
                float v = Math.min(1f, diff[y * n + x] / max);
                float t = (BAYER[(y & 3) * 4 + (x & 3)] + 0.5f) / 16f;
                int level;
                if (skin == CHRONO)
                    level = v > 0.42f ? 3 : (v > 0.20f ? 1 : 0);
                else
                    level = Math.min(3, (int) (v * 3f + 0.30f + t * 0.4f));
                // Tile outline, corners left open.
                boolean ex = x == 0 || x == n - 1, ey = y == 0 || y == n - 1;
                if (ex && ey)
                    level = -1;
                else if (ex || ey)
                    level = skin == CHRONO ? 2 : 3;
                out[y * n + x] = level < 0 ? 0 : shade(skin, level);
            }
        }
        return upscale(out, n, n, 6, skin);
    }

    /** Same icon, same colour: a number from the artwork, not from its place. */
    private static int pick(float[] diff, float max, float r, float g, float b) {
        int sum = (int) (r / 8) * 7 + (int) (g / 8) * 5 + (int) (b / 8) * 3;
        for (int i = 0; i < diff.length; i += 97)
            sum += diff[i] > max * 0.4f ? i : 0;
        return sum;
    }

    /** MALL icon: the glyph in ink on a bright round-cornered sticker. */
    private static Bitmap sticker(float[] diff, float max, int n, float r, float g, float b) {
        int[] tiles = { 0xFF5CC8C2, 0xFFFF8FA3, YELLOW, 0xFFC3A2E3 };
        int tile = tiles[Math.floorMod(pick(diff, max, r, g, b), tiles.length)];
        int[] px = new int[n * n];
        for (int i = 0; i < px.length; i++) {
            float v = diff[i] / max;
            // Two flat inks with a soft edge instead of shades of grey.
            float dark = Math.max(0f, Math.min(1f, (v - 0.52f) / 0.10f));
            float light = Math.max(0f, Math.min(1f, (v - 0.20f) / 0.10f));
            px[i] = mix(mix(tile, CREAM, light), shade(MALL, 3), dark);
        }
        Bitmap art = Bitmap.createBitmap(px, n, n, Bitmap.Config.ARGB_8888);
        Bitmap out = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        float line = n * 0.045f, sh = n * 0.05f, rad = n * 0.24f;
        RectF q = new RectF(line / 2, line / 2, n - sh - line / 2, n - sh - line / 2);
        RectF s = new RectF(q);
        s.offset(sh, sh);
        p.setColor(shade(MALL, 3));
        c.drawRoundRect(s, rad, rad, p);
        Path clip = new Path();
        clip.addRoundRect(q, rad, rad, Path.Direction.CW);
        BitmapShader shader = new BitmapShader(art, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
        android.graphics.Matrix m = new android.graphics.Matrix();
        float in = n * 0.02f;
        m.setRectToRect(new RectF(0, 0, n, n), new RectF(q.left + in, q.top + in, q.right - in, q.bottom - in),
                android.graphics.Matrix.ScaleToFit.FILL);
        shader.setLocalMatrix(m);
        p.setColor(0xFFFFFFFF);
        p.setShader(shader);
        c.drawPath(clip, p);
        p.setShader(null);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(line);
        p.setColor(shade(MALL, 3));
        c.drawPath(clip, p);
        return out;
    }

    // Pop-art ramp for photos, dark to light.
    private static final int[] POP = { 0xFF2A1A5E, 0xFF7A3FA0, 0xFFE8506E, 0xFFFFB84A, 0xFFFFF3D6 };

    /** Flat inks joined by round halftone dots, like a printed poster. */
    static int halftone(int[] inks, float v, int x, int y) {
        float f = Math.max(0f, Math.min(0.9999f, v)) * (inks.length - 1);
        int i = (int) f;
        // 45 degree screen, about 5 pixels between dots.
        double a = (x + y) * 0.88, b = (x - y) * 0.88;
        float dot = (float) (0.5 + 0.25 * (Math.cos(a) + Math.cos(b)));
        float edge = Math.max(0f, Math.min(1f, (f - i - dot) * 3f + 0.5f));
        return mix(inks[i], inks[i + 1], edge);
    }

    /** Longest side of the converted widget photo. */
    static int photoSide(int skin) {
        return painted(skin) && skin != COMIC ? 900 : skin >= MALL ? 480 : 150;
    }

    /** Cells to square blocks, with the skin's gap between dots. */
    private static Bitmap upscale(int[] cells, int w, int h, int k, int skin) {
        Bitmap bmp = Bitmap.createBitmap(w * k, h * k, Bitmap.Config.ARGB_8888);
        int[] px = new int[w * k * h * k];
        int glass = shade(skin, 0);
        for (int y = 0; y < h * k; y++) {
            for (int x = 0; x < w * k; x++) {
                int c = cells[(y / k) * w + x / k];
                boolean gap = x % k == k - 1 || y % k == k - 1;
                if (gap && c != 0 && skin != CHRONO)
                    c = mix(c, glass, 0.25f);
                px[y * w * k + x] = c;
            }
        }
        bmp.setPixels(px, 0, w * k, 0, 0, w * k, h * k);
        return bmp;
    }

    /** Photo in four dithered shades, like an old handheld camera. */
    static Bitmap photo(Bitmap src, int longSide, int skin) {
        if (skin == GLASS)
            return src; // seen through clear glass
        Bitmap cur = src;
        if (cur.getConfig() == null || cur.getConfig() == Bitmap.Config.HARDWARE)
            cur = src.copy(Bitmap.Config.ARGB_8888, false);
        float f = Math.min(1f, longSide / (float) Math.max(src.getWidth(), src.getHeight()));
        int w = Math.max(1, Math.round(src.getWidth() * f));
        int h = Math.max(1, Math.round(src.getHeight() * f));
        // Halve first: one big bilinear step would skip most pixels.
        while (cur.getWidth() > w * 2 && cur.getHeight() > h * 2)
            cur = Bitmap.createScaledBitmap(cur, cur.getWidth() / 2, cur.getHeight() / 2, true);
        Bitmap small = Bitmap.createScaledBitmap(cur, w, h, true);
        int[] px = new int[w * h];
        small.getPixels(px, 0, w, 0, 0, w, h);
        int[] hist = new int[256];
        float[] l = new float[px.length];
        for (int i = 0; i < px.length; i++) {
            float a = Color.alpha(px[i]) / 255f;
            l[i] = lum(px[i]) * a + (1f - a);
            hist[Math.min(255, (int) (l[i] * 255f))]++;
        }
        // Stretch the contrast, ignoring the darkest and brightest 2%.
        int lo = 0, hi = 255, cut = px.length / 50, acc = 0;
        while (lo < 255 && (acc += hist[lo]) < cut)
            lo++;
        acc = 0;
        while (hi > 0 && (acc += hist[hi]) < cut)
            hi--;
        float base = lo / 255f, span = Math.max(0.15f, (hi - lo) / 255f);
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                float v = Math.max(0f, Math.min(1f, (l[y * w + x] - base) / span));
                if (skin >= MALL) {
                    px[y * w + x] = skin == MALL ? halftone(POP, v, x, y) : SkinArt.photo(skin, v, x, y);
                    continue;
                }
                v = 1f - v; // a lit pixel is dark
                float t = (BAYER[(y & 3) * 4 + (x & 3)] + 0.5f) / 16f;
                px[y * w + x] = shade(skin, Math.min(3, (int) (v * 3f + t)));
            }
        }
        Bitmap out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        out.setPixels(px, 0, w, 0, 0, w, h);
        return out;
    }

    /** Album art and similar pictures; the original when it cannot be read. */
    static Drawable picture(android.content.res.Resources res, Drawable d, int longSide) {
        int skin = active;
        if (d == null || skin == NONE || !pictures)
            return d;
        try {
            Bitmap b;
            if (d instanceof BitmapDrawable && ((BitmapDrawable) d).getBitmap() != null) {
                b = ((BitmapDrawable) d).getBitmap();
            } else {
                int w = Math.max(1, Math.min(256, d.getIntrinsicWidth()));
                int h = Math.max(1, Math.min(256, d.getIntrinsicHeight()));
                b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
                d.setBounds(0, 0, w, h);
                d.draw(new Canvas(b));
            }
            BitmapDrawable out = new BitmapDrawable(res, photo(b, skin >= MALL ? 256 : longSide, skin));
            out.setFilterBitmap(skin >= MALL);
            return out;
        } catch (Throwable t) {
            return d;
        }
    }

    // ── Dot raster for animated scenes ──────────────────────────────────────

    /** Tiny pixel canvas drawn at a whole-number scale. */
    static final class Raster {
        int w;
        int h;
        int cell;
        private int skin;
        private int[] px = new int[0];
        private Bitmap bmp;
        private final Paint paint = new Paint();
        private final Paint gapPaint = new Paint();
        private final Rect dst = new Rect();

        void prepare(int viewW, int viewH, int cellPx, int skin) {
            int nw = (viewW + cellPx - 1) / cellPx;
            int nh = (viewH + cellPx - 1) / cellPx;
            if (bmp == null || nw != w || nh != h || cellPx != cell || skin != this.skin) {
                w = nw;
                h = nh;
                cell = cellPx;
                this.skin = skin;
                px = new int[w * h];
                bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
                gapPaint.setShader(null);
                if (skin != CHRONO) {
                    Bitmap g = Bitmap.createBitmap(cell, cell, Bitmap.Config.ARGB_8888);
                    Canvas gc = new Canvas(g);
                    Paint p = new Paint();
                    p.setColor(alpha(shade(skin, 0), 0x50));
                    int t = Math.max(1, cell / 7);
                    gc.drawRect(cell - t, 0, cell, cell, p);
                    gc.drawRect(0, cell - t, cell - t, cell, p);
                    gapPaint.setShader(new BitmapShader(g, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT));
                }
            }
            // Paint filters bitmaps by default: the pixels must stay hard.
            paint.setFilterBitmap(false);
            java.util.Arrays.fill(px, 0);
        }

        void dot(int x, int y, int level) {
            if (x >= 0 && y >= 0 && x < w && y < h)
                px[y * w + x] = shade(skin, level);
        }

        /** '#' lit, '+' mid, '.' faint, 'o' glass (hides what is behind). */
        void sprite(String[] s, int x, int y) {
            for (int j = 0; j < s.length; j++) {
                for (int i = 0; i < s[j].length(); i++) {
                    char c = s[j].charAt(i);
                    if (c != ' ')
                        dot(x + i, y + j, c == '#' ? 3 : c == '+' ? 2 : c == '.' ? 1 : 0);
                }
            }
        }

        void draw(Canvas c) {
            bmp.setPixels(px, 0, w, 0, 0, w, h);
            dst.set(0, 0, w * cell, h * cell);
            c.drawBitmap(bmp, null, dst, paint);
            if (gapPaint.getShader() != null)
                c.drawRect(dst, gapPaint);
        }
    }
}
