package io.github.spaghettotech.polpo;

import android.graphics.Bitmap;
import android.graphics.Color;

import androidx.core.graphics.ColorUtils;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Builds a complete Polpo Launcher theme from the colours of a wallpaper frame.
 *
 * <p>The frame is reduced to 64x64 and quantised into a 4-bit-per-channel
 * histogram; similar buckets are merged into swatches. The light or dark mode
 * follows the average luminance (unless forced), surfaces are tinted neutrals
 * of the dominant hue, the accent is the most vibrant well-represented swatch
 * and every text colour is pushed in lightness until it reaches its contrast
 * target on every surface (body text 7:1, secondary text and accents 4.5:1).
 * The output has the same keys as the curated presets.
 */
final class WallpaperThemeGenerator {

    static final int MODE_AUTO = -1;
    static final int MODE_DARK = 0;
    static final int MODE_LIGHT = 1;

    private WallpaperThemeGenerator() {
    }

    private static final class Swatch {
        long r, g, b;
        int count;
        float[] hsl;

        int color() {
            return Color.rgb((int) (r / Math.max(1, count)), (int) (g / Math.max(1, count)),
                    (int) (b / Math.max(1, count)));
        }
    }

    /**
     * @param sample   wallpaper frame (any size), or null
     * @param fallback colours to use when there is no frame (e.g. the system
     *                 WallpaperColors), or null
     */
    static JSONObject generate(Bitmap sample, int[] fallback, int mode, String name) throws JSONException {
        List<Swatch> swatches = sample != null ? quantize(sample) : new ArrayList<>();
        if (swatches.isEmpty() && fallback != null) {
            int weight = 60;
            for (int c : fallback) {
                if (c == 0)
                    continue;
                Swatch s = new Swatch();
                s.count = weight;
                s.r = (long) Color.red(c) * weight;
                s.g = (long) Color.green(c) * weight;
                s.b = (long) Color.blue(c) * weight;
                swatches.add(s);
                weight = Math.max(10, weight / 2);
            }
        }
        if (swatches.isEmpty())
            return null;

        long total = 0;
        double lumSum = 0;
        for (Swatch s : swatches) {
            s.hsl = new float[3];
            ColorUtils.colorToHSL(s.color(), s.hsl);
            total += s.count;
            lumSum += ColorUtils.calculateLuminance(s.color()) * s.count;
        }
        double avgLum = lumSum / Math.max(1, total);
        boolean dark = mode == MODE_DARK || (mode == MODE_AUTO && avgLum < 0.35);

        Swatch dominant = swatches.get(0);

        // Accent: vibrant, mid lightness, with a real share of the image.
        Swatch accent = null;
        double best = 0;
        for (Swatch s : swatches) {
            double share = (double) s.count / total;
            if (share < 0.004 || s.hsl[1] < 0.20f || s.hsl[2] < 0.14f || s.hsl[2] > 0.90f)
                continue;
            double lw = 1.0 - Math.min(1.0, Math.abs(s.hsl[2] - 0.5f) * 1.5);
            double score = s.hsl[1] * s.hsl[1] * (0.25 + lw) * (0.3 + Math.sqrt(share));
            if (score > best) {
                best = score;
                accent = s;
            }
        }
        float accentHue;
        float accentSat;
        if (accent != null) {
            accentHue = accent.hsl[0];
            accentSat = accent.hsl[1];
        } else if (dominant.hsl[1] >= 0.10f) {
            accentHue = dominant.hsl[0];
            accentSat = 0.6f;
        } else {
            accentHue = 200f;
            accentSat = 0.55f;
        }

        // Secondary (info / second glow): another hue from the image, or an
        // analogous neighbour of the accent.
        Swatch info = null;
        best = 0;
        for (Swatch s : swatches) {
            if (s == accent || s.hsl[1] < 0.18f)
                continue;
            double share = (double) s.count / total;
            if (share < 0.003 || hueDistance(s.hsl[0], accentHue) < 45f)
                continue;
            double score = s.hsl[1] * (0.3 + Math.sqrt(share));
            if (score > best) {
                best = score;
                info = s;
            }
        }
        float infoHue = info != null ? info.hsl[0] : (accentHue + 45f) % 360f;
        float infoSat = info != null ? info.hsl[1] : accentSat;

        // Surfaces: tinted neutrals of the dominant hue (accent hue when the
        // image is essentially grey).
        float surfHue = dominant.hsl[1] >= 0.10f ? dominant.hsl[0] : accentHue;
        float surfSat = dark ? clamp(dominant.hsl[1] * 0.55f, 0.05f, 0.32f)
                : clamp(dominant.hsl[1] * 0.45f, 0.05f, 0.30f);
        float textSat = Math.min(dark ? 0.16f : 0.24f, surfSat);

        int bg, hd, cd, fw, wb, dv, rd, tx, sb, s2;
        if (dark) {
            bg = hsl(surfHue, surfSat, 0.075f);
            hd = hsl(surfHue, surfSat, 0.105f);
            cd = hsl(surfHue, surfSat, 0.135f);
            fw = hsl(surfHue, surfSat, 0.095f);
            wb = hsl(surfHue, surfSat * 0.9f, 0.23f);
            dv = hsl(surfHue, surfSat * 0.9f, 0.26f);
            rd = hsl(surfHue, surfSat, 0.32f);
            tx = hsl(surfHue, textSat, 0.92f);
            sb = hsl(surfHue, textSat, 0.74f);
            s2 = hsl(surfHue, textSat, 0.63f);
        } else {
            bg = hsl(surfHue, surfSat, 0.935f);
            hd = hsl(surfHue, surfSat, 0.97f);
            cd = hsl(surfHue, surfSat, 0.90f);
            fw = hsl(surfHue, surfSat, 0.98f);
            wb = hsl(surfHue, surfSat * 0.9f, 0.80f);
            dv = hsl(surfHue, surfSat * 0.9f, 0.78f);
            rd = hsl(surfHue, surfSat, 0.78f);
            tx = hsl(surfHue, textSat, 0.11f);
            sb = hsl(surfHue, textSat, 0.29f);
            s2 = hsl(surfHue, textSat, 0.37f);
        }
        int[] surfaces = { bg, hd, cd, fw };
        tx = ensureContrast(tx, surfaces, 7.0, dark);
        sb = ensureContrast(sb, surfaces, 4.5, dark);
        s2 = ensureContrast(s2, surfaces, 4.5, dark);

        int primary = ensureContrast(hsl(accentHue, clamp(accentSat, 0.45f, 0.90f), dark ? 0.66f : 0.42f),
                surfaces, 4.5, dark);
        int infoColor = ensureContrast(hsl(infoHue, clamp(infoSat, 0.40f, 0.85f), dark ? 0.70f : 0.38f),
                surfaces, 4.5, dark);
        int ok = ensureContrast(hsl(140f, 0.5f, dark ? 0.68f : 0.32f), surfaces, 4.5, dark);
        int accent2 = hsl(accentHue, clamp(accentSat, 0.40f, 0.85f), dark ? 0.55f : 0.55f);

        int onAccent = dark ? hsl(accentHue, 0.5f, 0.08f) : hsl(accentHue, 0.3f, 0.98f);
        if (ColorUtils.calculateContrast(onAccent, primary | 0xFF000000) < 4.5) {
            double cw = ColorUtils.calculateContrast(Color.WHITE, primary | 0xFF000000);
            double ck = ColorUtils.calculateContrast(Color.BLACK, primary | 0xFF000000);
            onAccent = cw >= ck ? Color.WHITE : Color.BLACK;
        }

        return buildSnapshot(dark, bg, hd, cd, fw, wb, dv, rd, tx, sb, s2, primary, primary, infoColor,
                accent2, ok, onAccent, name,
                "Generated from your wallpaper: " + (dark ? "dark" : "light")
                        + " surfaces tinted by its dominant colour, accent from its most vivid tone.",
                true);
    }

    /**
     * Builds a complete theme from five key colours ("Create your theme"):
     * background, surface (panels, cards, windows), text, accent and
     * secondary accent. Every other colour target is derived from them with
     * the same rules as the wallpaper themes; text colours are adjusted in
     * lightness only as much as needed to keep a 4.5:1 contrast.
     */
    static JSONObject generateFromColors(int background, int surface, int text, int accentColor,
            int secondary, int mode, String name) throws JSONException {
        int bgC = background | 0xFF000000;
        int surfC = surface | 0xFF000000;
        boolean dark = mode == MODE_DARK
                || (mode == MODE_AUTO && ColorUtils.calculateLuminance(bgC) < 0.35);
        int bg = bgC;
        int cd = surfC;
        int hd = ColorUtils.blendARGB(bg, cd, 0.5f);
        int fw = ColorUtils.blendARGB(bg, cd, 0.33f);
        int txRaw = text | 0xFF000000;
        int wb = ColorUtils.blendARGB(cd, txRaw, dark ? 0.16f : 0.18f);
        int dv = ColorUtils.blendARGB(cd, txRaw, dark ? 0.20f : 0.20f);
        int rd = ColorUtils.blendARGB(bg, txRaw, dark ? 0.24f : 0.20f);
        int[] surfaces = { bg, hd, cd, fw };
        int tx = ensureContrast(txRaw, surfaces, 4.5, dark);
        int sb = ensureContrast(ColorUtils.blendARGB(tx, bg, 0.24f), surfaces, 4.5, dark);
        int s2 = ensureContrast(ColorUtils.blendARGB(tx, bg, 0.36f), surfaces, 4.5, dark);
        int accRaw = accentColor | 0xFF000000;
        int primaryText = ensureContrast(accRaw, surfaces, 4.5, dark);
        int infoColor = secondary | 0xFF000000;
        float[] ah = new float[3];
        ColorUtils.colorToHSL(accRaw, ah);
        int ok = ensureContrast(hsl(140f, 0.5f, dark ? 0.68f : 0.32f), surfaces, 4.5, dark);
        int accent2 = ColorUtils.blendARGB(accRaw, infoColor, 0.35f);
        int onAccent = dark ? hsl(ah[0], 0.5f, 0.08f) : hsl(ah[0], 0.3f, 0.98f);
        if (ColorUtils.calculateContrast(onAccent, accRaw) < 4.5) {
            double cw = ColorUtils.calculateContrast(Color.WHITE, accRaw);
            double ck = ColorUtils.calculateContrast(Color.BLACK, accRaw);
            onAccent = cw >= ck ? Color.WHITE : Color.BLACK;
        }
        JSONObject root = buildSnapshot(dark, bg, hd, cd, fw, wb, dv, rd, tx, sb, s2, primaryText, accRaw,
                infoColor, accent2, ok, onAccent, name,
                "Created from five colours: " + (dark ? "dark" : "light")
                        + " theme, every other colour derived automatically.",
                false);
        root.put("generated_from_colors", true);
        JSONObject keys = new JSONObject();
        keys.put("background", hex(background));
        keys.put("surface", hex(surface));
        keys.put("text", hex(text));
        keys.put("accent", hex(accentColor));
        keys.put("secondary", hex(secondary));
        keys.put("mode", mode);
        root.put("key_colors", keys);
        return root;
    }

    /**
     * Shared output: the same keys as the curated presets. {@code primary}
     * is used where the accent is read as text (cursor, accent labels) and
     * {@code accentFill} for fills, borders, glow and selection.
     */
    private static JSONObject buildSnapshot(boolean dark, int bg, int hd, int cd, int fw, int wb, int dv,
            int rd, int tx, int sb, int s2, int primary, int accentFill, int infoColor, int accent2,
            int ok, int onAccent, String name, String description, boolean fromWallpaper)
            throws JSONException {
        int aTop = dark ? 0xEB : 0xF0, aSide = dark ? 0xCC : 0xDD, aHdr = dark ? 0xE6 : 0xF0;
        int aInp = dark ? 0xF0 : 0xF5, aCard = dark ? 0xE6 : 0xF0, aCmd = dark ? 0xE6 : 0xF2;
        int aBb = dark ? 0x8C : 0x99, aFw = dark ? 0xE6 : 0xEB, aCb = dark ? 0x59 : 0x66;
        int aSel = dark ? 0x66 : 0x40;

        JSONObject s = new JSONObject();
        s.put("is_dark_mode", dark);
        s.put("custom_text_color", tx);
        s.put("custom_subtext_color", sb);
        s.put("custom_subtext2_color", s2);
        s.put("custom_top_bar_color", a(aTop, bg));
        s.put("custom_sidebar_color", a(aSide, bg));
        s.put("custom_sidebar_header_color", a(aHdr, hd));
        s.put("custom_input_bar_color", a(aInp, hd));
        s.put("custom_notif_bg_color", a(aCard, cd));
        s.put("custom_notif_section_color", 0);
        s.put("custom_command_button_color", a(aCmd, cd));
        s.put("button_border_color", a(aBb, accentFill));
        s.put("custom_history_bg_color", a(aHdr, hd));
        s.put("custom_floating_window_color", a(aFw, fw));
        s.put("float_win_custom_bg_color", a(aFw, fw));
        s.put("float_win_custom_border_color", wb);
        s.put("custom_card_border_color", a(aCb, accentFill));
        s.put("custom_divider_color", dv);
        s.put("div_color_mode", 0);
        s.put("custom_selection_color", a(aSel, accentFill));
        s.put("custom_cursor_color", primary);
        s.put("custom_media_card_color", a(aCmd, cd));
        s.put("custom_enter_button_color", accentFill);
        s.put("use_custom_glow_colors", true);
        s.put("custom_glow_color1", accentFill);
        s.put("custom_glow_color2", infoColor);
        s.put("weather_light_theme_colors", false);
        s.put("custom_map_base_color", bg);
        s.put("custom_map_road_color", rd);
        s.put("custom_map_label_color", tx);
        s.put("text_element_color_0", primary);
        s.put("text_element_color_6", tx);
        s.put("text_element_color_11", onAccent);
        s.put("text_element_color_12", tx);
        s.put("text_element_color_13", sb);
        s.put("text_element_color_17", primary);
        s.put("text_element_color_21", ok);

        JSONObject palette = new JSONObject();
        palette.put("background", hex(bg));
        palette.put("primary", hex(accentFill));
        palette.put("accent", hex(accent2));
        palette.put("info", hex(infoColor));

        JSONObject root = new JSONObject();
        root.put("format", "polpo-theme");
        root.put("version", 1);
        root.put("name", name);
        if (fromWallpaper)
            root.put("generated_from_wallpaper", true);
        root.put("description", description);
        root.put("settings", s);
        root.put("palette", palette);
        return root;
    }

    private static List<Swatch> quantize(Bitmap src) {
        List<Swatch> out = new ArrayList<>();
        Bitmap bmp = src;
        try {
            if (bmp.getConfig() == Bitmap.Config.HARDWARE)
                bmp = bmp.copy(Bitmap.Config.ARGB_8888, false);
            if (bmp == null)
                return out;
            Bitmap small = Bitmap.createScaledBitmap(bmp, 64, 64, true);
            int[] px = new int[64 * 64];
            small.getPixels(px, 0, 64, 0, 0, 64, 64);
            if (small != bmp && small != src)
                small.recycle();
            Swatch[] buckets = new Swatch[4096];
            for (int p : px) {
                if (Color.alpha(p) < 128)
                    continue;
                int r = Color.red(p), g = Color.green(p), b = Color.blue(p);
                int idx = ((r >> 4) << 8) | ((g >> 4) << 4) | (b >> 4);
                Swatch s = buckets[idx];
                if (s == null)
                    s = buckets[idx] = new Swatch();
                s.r += r;
                s.g += g;
                s.b += b;
                s.count++;
            }
            List<Swatch> raw = new ArrayList<>();
            for (Swatch s : buckets)
                if (s != null)
                    raw.add(s);
            Collections.sort(raw, (x, y) -> Integer.compare(y.count, x.count));
            // Greedy merge of perceptually close buckets.
            for (Swatch s : raw) {
                int c = s.color();
                Swatch into = null;
                for (Swatch k : out) {
                    int kc = k.color();
                    int dr = Color.red(c) - Color.red(kc), dg = Color.green(c) - Color.green(kc),
                            db = Color.blue(c) - Color.blue(kc);
                    if (dr * dr + dg * dg + db * db < 28 * 28) {
                        into = k;
                        break;
                    }
                }
                if (into != null) {
                    into.r += s.r;
                    into.g += s.g;
                    into.b += s.b;
                    into.count += s.count;
                } else if (out.size() < 24) {
                    out.add(s);
                }
            }
            Collections.sort(out, (x, y) -> Integer.compare(y.count, x.count));
        } catch (Throwable ignored) {
        } finally {
            if (bmp != src && bmp != null)
                bmp.recycle();
        }
        return out;
    }

    /** Moves the lightness away from the surfaces until every pair passes. */
    private static int ensureContrast(int color, int[] surfaces, double min, boolean darkSurfaces) {
        float[] hsl = new float[3];
        ColorUtils.colorToHSL(color, hsl);
        for (int i = 0; i < 100; i++) {
            int c = ColorUtils.HSLToColor(hsl);
            if (minContrast(c, surfaces) >= min)
                return c;
            hsl[2] = clamp(hsl[2] + (darkSurfaces ? 0.01f : -0.01f), 0f, 1f);
            if (hsl[2] <= 0f || hsl[2] >= 1f) {
                // Fully light/dark and still short: drop saturation.
                hsl[1] = Math.max(0f, hsl[1] - 0.1f);
            }
        }
        return darkSurfaces ? Color.WHITE : Color.BLACK;
    }

    private static double minContrast(int c, int[] surfaces) {
        double m = Double.MAX_VALUE;
        for (int s : surfaces)
            m = Math.min(m, ColorUtils.calculateContrast(c | 0xFF000000, s | 0xFF000000));
        return m;
    }

    private static float hueDistance(float a, float b) {
        float d = Math.abs(a - b) % 360f;
        return d > 180f ? 360f - d : d;
    }

    private static int hsl(float h, float s, float l) {
        return ColorUtils.HSLToColor(new float[] { ((h % 360f) + 360f) % 360f, clamp(s, 0f, 1f), clamp(l, 0f, 1f) });
    }

    private static int a(int alpha, int color) {
        return (alpha << 24) | (color & 0xFFFFFF);
    }

    private static float clamp(float v, float lo, float hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    private static String hex(int c) {
        return String.format(Locale.US, "#%06X", c & 0xFFFFFF);
    }
}
