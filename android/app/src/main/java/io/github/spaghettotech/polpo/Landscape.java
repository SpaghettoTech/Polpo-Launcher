package io.github.spaghettotech.polpo;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Shader;

/**
 * A place under the weather and the light of one moment, in tones of the theme.
 * What stands still is painted once into pictures (off the main thread); what
 * moves is drawn over them. Units: the picture is 376 wide.
 */
final class Landscape {

    static final int CITY = 0, MOUNTAIN = 1, SEA = 2, FOREST = 3, DESERT = 4, HILLS = 5, LAKE = 6, VOLCANO = 7,
            ARCTIC = 8, JAPAN = 9, BEACH = 10;
    static final String[] LABELS = { "City", "Mountain", "Sea", "Forest", "Desert", "Hills", "Lake", "Volcano",
            "Arctic", "Japan", "Beach" };

    /** A stored place, or the first one when it is not known. */
    static int valid(int place) {
        return place >= 0 && place < LABELS.length ? place : CITY;
    }

    static final String KEY = "side_weather_place";
    static final int CLEAR = 0, PARTLY = 1, CLOUDY = 2, FOG = 3, RAIN = 4, SNOW = 5, STORM = 6;
    static final float W = 376f;

    /** What is asked for. */
    static final class Ask {
        int place, kind, bg, text, accent, width, height;
        /** In the rain: 0 nothing, 1 ice crystals (freezing rain), 2 hail. */
        int ice;
        /** A sky of one's own (the Vibes widget): colours, what is in it, which star; 0 is the usual. */
        int tone, heaven, orb;
        /** Hours of the day; wind in km/h; strength of rain or snow, 0.4 to 1.4. */
        float hour, rise = 7f, set = 19f, wind = 8f, force = 1f, moon = 0.35f;

        String key() {
            return place + "," + kind + "," + ice + "," + tone + "," + heaven + "," + orb + "," + bg + "," + text + "," + accent + "," + width + "," + height + ","
                    + Math.round(hour * 6) + "," + Math.round(rise * 6) + "," + Math.round(set * 6) + ","
                    + Math.round(moon * 28);
        }
    }

    static final String[] TONES = { "Theme colours", "True colours", "Rose", "Fire", "Violet", "Emerald", "Gold", "Ice",
            "Candy" };
    /** Zenith and horizon by day, the same by night, light, darkest tone. */
    private static final int[][] TONE = { null,
            { 0xFF2F7FC4, 0xFFCFE6F2, 0xFF060B1E, 0xFF24365E, 0xFFFF9A4A, 0xFF0E1A24 },
            { 0xFFC26A93, 0xFFFBD3DC, 0xFF1C0E22, 0xFF5E2F52, 0xFFFF7FA6, 0xFF1E1020 },
            { 0xFF8E2B2A, 0xFFFFB067, 0xFF14070C, 0xFF6E231E, 0xFFFF5A2C, 0xFF1A0A0A },
            { 0xFF6A54C0, 0xFFDCCBFA, 0xFF0D0822, 0xFF43306F, 0xFFB98BFF, 0xFF130C22 },
            { 0xFF1F7F74, 0xFFCDEFD6, 0xFF03130F, 0xFF1B5145, 0xFF58E0A0, 0xFF071914 },
            { 0xFFB7812E, 0xFFFCE7B4, 0xFF140D05, 0xFF5F4220, 0xFFFFC547, 0xFF1C1408 },
            { 0xFF6FA9CC, 0xFFF0FAFF, 0xFF08141F, 0xFF35566E, 0xFF9FE3FF, 0xFF0C1A24 },
            { 0xFF3FA7B8, 0xFFFFC2DC, 0xFF140B2A, 0xFF6A3573, 0xFFFF86C8, 0xFF170F26 } };
    static final String[] HEAVENS = { "Simple sky", "Milky Way", "Aurora", "Meteors", "Rainbow", "Nebula" };
    private static final int MILKY = 1, AURORA = 2, METEORS = 3, RAINBOW = 4, NEBULA = 5;
    static final String[] ORBS = { "Sun and moon", "Full moon", "Crescent", "Two moons", "Ringed planet", "Giant planet",
            "Eclipse", "Comet", "No star" };
    private static final int FULL = 1, CRESCENT = 2, TWO = 3, RINGED = 4, GIANT = 5, ECLIPSE = 6, COMET = 7, NONE = 8;

    static int kind(int code) {
        if (code <= 1)
            return CLEAR;
        if (code == 2)
            return PARTLY;
        if (code == 3)
            return CLOUDY;
        if (code == 45 || code == 48)
            return FOG;
        if (code >= 95)
            return STORM;
        return code >= 71 && code <= 77 || code == 85 || code == 86 ? SNOW : RAIN;
    }

    static int ice(int code) {
        return code == 56 || code == 57 || code == 66 || code == 67 ? 1 : code == 96 || code == 99 ? 2 : 0;
    }

    static float force(int code) {
        switch (code) {
            case 51: case 56: case 61: case 66: case 71: case 77: case 80: case 85:
                return 0.55f;
            case 55: case 57: case 65: case 67: case 75: case 82: case 86: case 99:
                return 1.35f;
            default:
                return 1f;
        }
    }

    /** 0 and 1 new, 0.5 full. */
    static float moonNow() {
        double days = System.currentTimeMillis() / 86_400_000d - 10962.76; // new moon of 6 January 2000
        return (float) (((days / 29.530588) % 1 + 1) % 1);
    }

    /** South of the equator the moon is seen the other way round. */
    static boolean south = false;

    /** The lit part of the moon: half the disc and the ellipse of the terminator. */
    static void lit(Path path, float x, float y, float r, float phase) {
        if (south)
            phase = 1f - phase;
        boolean grows = phase < 0.5f;
        float in = (float) Math.cos(2 * Math.PI * phase) * r, a = Math.max(0.01f, Math.abs(in));
        path.rewind();
        path.addArc(x - r, y - r, x + r, y + r, grows ? -90 : 90, 180);
        path.arcTo(x - a, y - r, x + a, y + r, grows ? 90 : -90, in > 0 ? -180 : 180, false);
        path.close();
    }

    // ── The light ───────────────────────────────────────────────────────────

    private final Ask o;
    private final float h, k, H, day, gold, sx, sy, R;
    private final boolean up, grey, wet;
    private final int D, L, A, top, mid, hor;
    private final Shader sky, glow, haze;
    private Bitmap land, middle, front, mist;
    private final Bitmap[] clouds;
    private final float[][] cloudAt; // x, y, half width
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG), pic = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Path path = new Path();

    Landscape(Ask ask) {
        o = ask;
        k = o.width / W;
        h = o.height / k;
        int[] tone = o.tone > 0 && o.tone < TONE.length ? TONE[o.tone] : null;
        A = tone != null ? tone[4] : o.accent;
        boolean dark = SidePage.luminance(o.bg) < SidePage.luminance(o.text);
        D = tone != null ? tone[5] : mx(dark ? o.bg : o.text, 0xFF000000, 0.25f);
        L = tone != null ? mx(0xFFFFFFFF, tone[1], 0.18f) : dark ? o.text : o.bg;
        wet = o.kind == RAIN || o.kind == STORM;
        grey = o.kind >= CLOUDY;
        float hr = o.hour, light = Math.max(1f, o.set - o.rise);
        up = hr > o.rise && hr < o.set;
        float away = Math.min(Math.min(Math.abs(hr - o.rise), Math.abs(hr - o.set)),
                Math.min(24 - Math.abs(hr - o.set), 24 - Math.abs(hr - o.rise)));
        float el = up ? (float) Math.sin((hr - o.rise) / light * Math.PI) : -Math.min(1f, away / 3f);
        day = sm(-0.35f, 0.45f, el) * (o.orb == ECLIPSE && up ? 0.42f : 1f);
        gold = (float) Math.exp(-Math.pow((el - 0.08) / 0.3, 2)) * (grey ? 0.3f : 1f);
        float dim = grey ? 0.75f : 1f;
        int t = mx(mx(D, L, 0.05f), mx(D, L, 0.70f * dim), day), b = mx(mx(D, L, 0.24f), mx(D, L, dim), day);
        if (tone != null) {
            int dull = mx(mx(D, L, 0.16f), mx(D, L, 0.62f), day);
            t = mx(mx(tone[2], tone[0], day), dull, grey ? 0.50f : 0f);
            b = mx(mx(tone[3], tone[1], day), dull, grey ? 0.42f : 0f);
        }
        hor = mx(b, mx(A, L, 0.18f), gold * 0.78f);
        top = mx(t, A, gold * 0.14f);
        mid = mx(top, hor, 0.42f);
        H = h * HORIZON[valid(o.place)];
        sky = new LinearGradient(0, 0, 0, H, new int[] { top, mid, hor }, new float[] { 0f, 0.55f, 1f },
                Shader.TileMode.CLAMP);
        float way = up ? (hr - o.rise) / light : ((hr - o.set + 24) % 24) / Math.max(1f, 24 - light);
        R = W * (up ? 0.052f : 0.046f);
        sx = W * (0.10f + 0.80f * way);
        sy = H - (float) Math.sin(way * Math.PI) * H * 0.80f;
        float seen = grey ? 0.16f : 1f;
        glow = new RadialGradient(sx, sy, W * (up ? 0.55f : 0.3f), new int[] {
                css(up ? mx(A, L, 0.55f) : L, (up ? 0.75f : 0.26f) * seen),
                css(up ? mx(A, L, 0.3f) : L, (up ? 0.22f : 0.08f) * seen), css(up ? mx(A, L, 0.3f) : L, 0) },
                new float[] { 0f, 0.25f, 1f }, Shader.TileMode.CLAMP);
        haze = new LinearGradient(0, -1, 0, 1, new int[] { css(hor, 0), hor, css(hor, 0) }, null,
                Shader.TileMode.CLAMP);

        float[][] at;
        if (o.kind == PARTLY)
            at = new float[][] { { 0.30f, 0.24f, 0.30f, 3 }, { 1.0f, 0.40f, 0.26f, 8 }, { 1.5f, 0.17f, 0.22f, 21 } };
        else if (grey) {
            at = new float[9][];
            for (int i = 0; i < 9; i++)
                at[i] = new float[] { i * 0.21f, 0.06f + 0.09f * (i % 4), 0.34f + 0.05f * (i % 3), 30 + i };
        } else
            at = new float[0][];
        cloudAt = at;
        clouds = new Bitmap[at.length];
        for (int i = 0; i < at.length; i++)
            clouds[i] = cloud(at[i][2] * W, (int) at[i][3]);

        land = Bitmap.createBitmap(o.width, o.height, Bitmap.Config.ARGB_8888);
        front = Bitmap.createBitmap(o.width, o.height, Bitmap.Config.ARGB_8888);
        Canvas back = new Canvas(land), near = new Canvas(front);
        back.scale(k, k);
        near.scale(k, k);
        switch (o.place) {
            case MOUNTAIN:
                mountain(back, near);
                break;
            case SEA:
                sea(back, near);
                break;
            case FOREST:
                forest(back, near);
                break;
            case DESERT:
                desert(back, near);
                break;
            case HILLS:
                hills(back, near);
                break;
            case LAKE:
                lake(back, near);
                break;
            case VOLCANO:
                volcano(back, near);
                break;
            case ARCTIC:
                arctic(back, near);
                break;
            case JAPAN:
                japan(back, near);
                break;
            case BEACH:
                beach(back, near);
                break;
            default:
                city(back, near);
        }
        makeWeather();
    }

    static int mx(int a, int b, float t) {
        return SidePage.mix(a, b, Math.max(0f, Math.min(1f, t)));
    }

    private static int css(int c, float a) {
        return SidePage.alpha(c, Math.round(255 * Math.max(0f, Math.min(1f, a))));
    }

    private static float sm(float a, float b, float x) {
        x = Math.max(0f, Math.min(1f, (x - a) / (b - a)));
        return x * x * (3 - 2 * x);
    }

    /** The same numbers for the same seed, on every phone. */
    private static final class Dice {
        private int s;

        Dice(int seed) {
            s = seed;
        }

        float next() {
            s += 0x6D2B79F5;
            int t = (s ^ s >>> 15) * (1 | s);
            t = t + (t ^ t >>> 7) * (61 | t) ^ t;
            return ((t ^ t >>> 14) >>> 8) / 16777216f;
        }
    }

    /** Where the sky ends, in parts of the height. */
    private static final float[] HORIZON = { 0.72f, 0.72f, 0.60f, 0.72f, 0.66f, 0.66f, 0.58f, 0.70f, 0.58f, 0.64f, 0.56f };

    private static final class Noise {
        private final float[] v = new float[512];

        Noise(int seed) {
            Dice d = new Dice(seed);
            for (int i = 0; i < 512; i++)
                v[i] = d.next();
        }

        float at(float x, int octaves) {
            float s = 0, a = 0.5f;
            for (int i = 0; i < octaves; i++) {
                int n = (int) Math.floor(x);
                float f = x - n;
                f = f * f * (3 - 2 * f);
                s += a * (v[n & 511] * (1 - f) + v[n + 1 & 511] * f);
                x *= 2.03f;
                a *= 0.5f;
            }
            return s;
        }
    }

    private interface Line {
        float y(float x);
    }

    /** The colour of the land: q = 0 at the horizon, 1 in front. */
    private int near(float q) {
        return mx(mx(hor, mx(D, A, 0.10f), 0.30f + 0.62f * q), D, (1 - day) * 0.30f * (0.4f + q));
    }

    private void shape(Canvas c, Line f, float y0, float y1, int a, int b) {
        path.rewind();
        path.moveTo(0, h + 1);
        for (float x = 0; x <= W + 1; x += 1f)
            path.lineTo(x, Math.min(h + 1, f.y(x)));
        path.lineTo(W + 1, h + 1);
        path.close();
        p.setColor(0xFF000000);
        p.setShader(new LinearGradient(0, y0, 0, y1, a, b, Shader.TileMode.CLAMP));
        c.drawPath(path, p);
        p.setShader(null);
    }

    private void haze(Canvas c, float y, float half, float a) {
        c.save();
        c.translate(0, y);
        c.scale(1, half);
        p.setColor(css(0, a));
        p.setShader(haze);
        c.drawRect(0, -1, W, 1, p);
        p.setShader(null);
        c.restore();
    }

    private Bitmap cloud(float s, int seed) {
        float z = 0.55f; // soft anyway
        Bitmap b = Bitmap.createBitmap(Math.max(1, Math.round(2.8f * s * z)), Math.max(1, Math.round(1.1f * s * z)),
                Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        c.scale(z, z);
        c.translate(1.4f * s, 0.6f * s);
        int lit = mx(mx(D, L, 0.38f), mx(L, A, gold * 0.35f), day * (grey ? 0.62f : 0.95f)),
                dk = mx(hor, D, grey ? 0.38f : 0.22f);
        for (int pass = 0; pass < 2; pass++) {
            Dice q = new Dice(seed);
            for (int i = 0; i < 26; i++) {
                float u = q.next() * 2 - 1, x = u * s, r = s * (0.16f + 0.24f * q.next()) * (1 - 0.55f * u * u),
                        y = -q.next() * s * 0.20f * (1 - u * u) + (pass == 1 ? -r * 0.20f : r * 0.10f);
                int col = pass == 1 ? lit : dk;
                p.setColor(0xFF000000);
                p.setShader(new RadialGradient(0, 0, Math.max(0.1f, r), new int[] { css(col, pass == 1 ? 0.42f : 0.5f),
                        css(col, 0.22f), css(col, 0) }, new float[] { 0f, 0.55f, 1f }, Shader.TileMode.CLAMP));
                c.save();
                c.translate(x, y);
                c.scale(1, 0.58f);
                c.drawCircle(0, 0, r, p);
                c.restore();
            }
        }
        p.setShader(null);
        return b;
    }

    // ── Mountain ────────────────────────────────────────────────────────────

    private static final float[][] PEAKS = { { -.05f, .60f }, { .13f, .47f }, { .24f, .53f }, { .46f, .235f },
            { .60f, .41f }, { .70f, .35f }, { .86f, .52f }, { 1.06f, .44f } };

    private static float peaks(float u) {
        for (int i = 0; i < PEAKS.length - 1; i++)
            if (u <= PEAKS[i + 1][0]) {
                float f = (u - PEAKS[i][0]) / (PEAKS[i + 1][0] - PEAKS[i][0]);
                return PEAKS[i][1] + (PEAKS[i + 1][1] - PEAKS[i][1]) * f;
            }
        return 0.5f;
    }

    private void mountain(Canvas c, Canvas fore) {
        Noise far = new Noise(3), n = new Noise(12), n2 = new Noise(71), n3 = new Noise(33);
        shape(c, x -> {
            float u = x / W * 3.2f, rg = 1 - Math.abs(2 * far.at(u * 0.9f + 40, 5) - 1);
            return h * 0.72f - h * 0.24f * (rg * 0.75f + far.at(u, 6) * 0.35f);
        }, h * 0.45f, h * 0.72f, near(0.02f), mx(near(0.02f), hor, 0.6f));
        Line edge = x -> h * (peaks(x / W) + (n.at(x / W * 16, 5) - 0.48f) * 0.075f);
        int base = near(0.30f), rock = near(0.55f), snow = mx(mx(hor, L, 0.72f), D, (1 - day) * 0.42f),
                shaded = mx(snow, rock, 0.42f);
        shape(c, edge, h * 0.25f, h * 0.80f, base, mx(base, hor, 0.55f));
        // Faces turned to the light or away from it, snow high up.
        // Painted at half the size: a quarter of the work, and the edges come out soft.
        int z = o.width > 420 ? 2 : 1, cols = o.width / z + 1;
        int from = Math.round(o.height * 0.2f / z), rows = Math.round(o.height * 0.80f / z) - from;
        float k = this.k / z;
        int[] px = new int[cols * rows];
        boolean left = sx < W / 2;
        for (int X = 0; X < cols; X++) {
            float x = X / k, u = x / W, y0 = edge.y(x);
            for (int Y = Math.max(0, (int) (y0 * k) - from); Y < rows; Y++) {
                float y = (Y + from) / k, d = Math.max(0f, (y - y0) / h);
                float uu = u + (n3.at(y / h * 13 + u * 5 + 7, 5) - 0.485f) * 0.34f * Math.min(1f, d * 5);
                int s = 1;
                for (int i = 0; i < PEAKS.length - 1; i++)
                    if (uu >= PEAKS[i][0] && uu < PEAKS[i + 1][0])
                        s = PEAKS[i + 1][1] > PEAKS[i][1] ? 1 : -1;
                boolean shade = s > 0 == left;
                float f = n2.at((x + (y - y0) * 0.42f * s) / W * 15 + 3, 4)
                        + 0.35f * n3.at((x * 0.6f + y * 1.2f) / W * 30, 3) - 0.17f;
                float on = sm(0.455f, 0.485f, f), hi = (h * 0.60f - y) / (h * 0.34f),
                        sn = hi > 0 ? sm(-0.012f, 0.012f, 0.40f + hi * 0.42f - f) * Math.min(1f, 0.3f + hi * 2) : 0f,
                        rk = Math.max(on * 0.5f, shade ? 0.28f : 0f) * Math.max(0f, 1 - d * 2.4f) * (1 - sn),
                        a = sn + rk;
                if (a < 0.004f)
                    continue;
                int col = mx(rock, mx(snow, shaded, shade ? 1f : on), sn / a);
                px[Y * cols + X] = css(col, a * Math.min(1f, (y - y0) * k + 0.5f));
            }
        }
        Bitmap b = Bitmap.createBitmap(px, cols, rows, Bitmap.Config.ARGB_8888);
        c.save();
        c.scale(1 / k, 1 / k);
        c.drawBitmap(b, 0, from, pic);
        c.restore();
        b.recycle();
        haze(c, h * 0.74f, h * 0.13f, 0.75f);
        trees(c, 0.80f, 0.050f, 0.62f, 11, 5f);
        haze(c, h * 0.86f, h * 0.06f, 0.35f);
        trees(fore, 0.92f, 0.085f, 0.95f, 17, 3.4f);
    }

    private void fir(Canvas c, float x, float y, float s, int col, Dice q) {
        int m = 9;
        path.rewind();
        path.moveTo(x, y - s);
        for (int i = 1; i <= m; i++) {
            float f = i / (float) m, ww = s * 0.19f * (float) Math.pow(f, 0.85) * (0.8f + 0.4f * q.next());
            path.lineTo(x + ww, y - s + s * f * 0.95f + s * 0.02f);
            path.lineTo(x + ww * 0.45f, y - s + s * f * 0.95f - s * 0.012f);
        }
        path.lineTo(x + s * 0.02f, y + s * 0.1f);
        path.lineTo(x - s * 0.02f, y + s * 0.1f);
        for (int i = m; i >= 1; i--) {
            float f = i / (float) m, ww = s * 0.19f * (float) Math.pow(f, 0.85) * (0.8f + 0.4f * q.next());
            path.lineTo(x - ww * 0.45f, y - s + s * f * 0.95f - s * 0.012f);
            path.lineTo(x - ww, y - s + s * f * 0.95f + s * 0.02f);
        }
        path.close();
        p.setColor(col);
        c.drawPath(path, p);
    }

    private void trees(Canvas c, float base, float size, float q, int seed, float gap) {
        Noise n = new Noise(seed);
        Dice z = new Dice(seed);
        Line f = x -> h * (base - (n.at(Math.max(0, x) / W * 2.4f, 4) - 0.5f) * 0.16f);
        int col = near(q);
        shape(c, f, h * (base - 0.08f), h, col, mx(col, D, 0.25f));
        for (float x = -8; x < W + 8; x += gap * (0.6f + 0.9f * z.next()))
            fir(c, x, f.y(x) + 2, h * size * (0.55f + 0.8f * z.next()), col, z);
    }

    // ── Forest ──────────────────────────────────────────────────────────────

    private void forest(Canvas c, Canvas f) {
        Noise n = new Noise(4);
        shape(c, x -> h * (0.60f - 0.20f * n.at(x / W * 2, 4)), h * 0.44f, h * 0.66f, near(0.05f),
                mx(near(0.05f), hor, 0.55f));
        trees(c, 0.60f, 0.045f, 0.20f, 23, 3.2f);
        haze(c, h * 0.63f, h * 0.08f, 0.62f);
        trees(c, 0.70f, 0.085f, 0.40f, 31, 5f);
        haze(c, h * 0.74f, h * 0.09f, 0.50f);
        middle = Bitmap.createBitmap(o.width, o.height, Bitmap.Config.ARGB_8888);
        Canvas m = new Canvas(middle);
        m.scale(k, k);
        trees(m, 0.81f, 0.15f, 0.66f, 47, 9f);
        Dice z = new Dice(6);
        float[][] big = { { -.02f, .86f }, { .07f, .62f }, { .155f, .44f }, { .845f, .50f }, { .93f, .72f },
                { 1.02f, .92f } };
        for (float[] b : big)
            fir(f, b[0] * W, h * 1.02f, h * b[1], near(1f), z);
        trees(f, 0.99f, 0.10f, 1f, 59, 7f);
    }

    // ── Sea ─────────────────────────────────────────────────────────────────

    private int water;

    /** The water from the horizon to the front. */
    private void fill(Canvas c, float tint) {
        water = mx(hor, D, 0.20f);
        int deep = mx(mx(D, top, 0.55f), A, tint);
        p.setColor(0xFF000000);
        p.setShader(new LinearGradient(0, H, 0, h, water, deep, Shader.TileMode.CLAMP));
        c.drawRect(0, H, W, h + 1, p);
        p.setShader(null);
    }

    private void sea(Canvas c, Canvas f) {
        Noise n = new Noise(8), m = new Noise(19);
        shape(c, x -> x < W * 0.62f ? h * 2 : H - h * 0.115f * sm(0.62f, 0.80f, x / W)
                * (0.75f + 0.5f * n.at(x / W * 9, 5)), 0, 1, near(0.22f), near(0.22f));
        fill(c, 0.05f);
        Dice z = new Dice(14);
        for (int i = 0; i < 480; i++)
            wave(c, z, 0f, i);

        Line cl = x -> {
            float u = x / W;
            return u > 0.40f ? h * 2 : h * (0.80f - 0.205f * (1 - sm(0.10f, 0.40f, u))
                    + 0.05f * (m.at(u * 13, 5) - 0.5f) + 0.24f * sm(0.33f, 0.40f, u));
        };
        int rc = near(0.86f);
        shape(f, cl, h * 0.55f, h * 0.92f, rc, mx(rc, D, 0.45f));
        Dice q = new Dice(77);
        for (int i = 0; i < 220; i++) {
            float x = q.next() * W * 0.37f, y = cl.y(x) + q.next() * h * 0.2f;
            p.setColor(css(q.next() > 0.6f ? mx(rc, hor, 0.30f) : D, 0.22f));
            float ww = 1 + q.next() * 2, hh = 3 + q.next() * 12;
            f.drawRect(x, y, x + ww, y + hh, p);
        }
        float x = W * 0.135f, y = cl.y(x) + 3, t = h * 0.155f, s = sx / W > 0.3f ? -1 : 1;
        lampX = x;
        lampY = y - t * 0.83f;
        path.rewind();
        path.moveTo(x - t * 0.115f, y);
        path.lineTo(x - t * 0.07f, y - t * 0.74f);
        path.lineTo(x + t * 0.07f, y - t * 0.74f);
        path.lineTo(x + t * 0.115f, y);
        path.close();
        p.setColor(mx(near(0.35f), L, 0.30f * day + 0.1f));
        f.drawPath(path, p);
        path.rewind();
        path.moveTo(x + s * t * 0.115f, y);
        path.lineTo(x + s * t * 0.07f, y - t * 0.74f);
        path.lineTo(x, y - t * 0.74f);
        path.lineTo(x, y);
        path.close();
        p.setColor(css(D, 0.28f));
        f.drawPath(path, p);
        p.setColor(near(1f));
        f.drawRect(x - t * 0.105f, y - t * 0.77f, x + t * 0.105f, y - t * 0.735f, p);
        f.drawRect(x - t * 0.055f, y - t * 0.90f, x + t * 0.055f, y - t * 0.76f, p);
        path.rewind();
        path.moveTo(x - t * 0.075f, y - t * 0.90f);
        path.quadTo(x, y - t * 1.05f, x + t * 0.075f, y - t * 0.90f);
        path.close();
        f.drawPath(path, p);
        if (day < 0.75f) {
            p.setColor(css(mx(A, L, 0.6f), 1 - day));
            f.drawRect(x - t * 0.035f, lampY - t * 0.045f, x + t * 0.035f, lampY + t * 0.045f, p);
        }
        beam = new LinearGradient(0, 0, W * 0.8f, 0, css(mx(A, L, 0.6f), 0.34f * (1 - day)), css(A, 0),
                Shader.TileMode.CLAMP);
    }

    private float lampX, lampY;
    private Shader beam;

    private void wave(Canvas c, Dice z, float t, int i) {
        float f = (float) Math.pow(z.next(), 1.7), y = H + f * (h - H) + 1, l = (3 + f * 34) * (0.5f + z.next()),
                x = z.next() * W * 1.2f + (float) Math.sin(t * 0.9f + i) * f * 16 - W * 0.1f, b = z.next();
        p.setColor(css(b > 0.5f ? mx(water, L, 0.45f * day + 0.08f) : D, (b > 0.5f ? 0.20f : 0.16f)
                * (0.6f + 0.4f * (float) Math.sin(t * 1.4f + i))));
        c.drawRect(x, y, x + l, y + 0.6f + f * 1.5f, p);
    }

    // ── City ────────────────────────────────────────────────────────────────

    private final java.util.ArrayList<Float> rooms = new java.util.ArrayList<>(), masts = new java.util.ArrayList<>();
    private static final int FLAT = 0, ROUND = 1, SAIL = 2, STEP = 3, MAST = 4;

    private void tower(Canvas c, float x, float ww, float hh, float q, int crown, int seed, float warm) {
        float ground = h * 0.80f, y = ground - hh;
        int col = near(q);
        Dice z = new Dice(seed);
        Path b = new Path();
        b.moveTo(x, ground);
        if (crown == ROUND) {
            b.lineTo(x, y + ww * 0.35f);
            b.quadTo(x + ww * 0.5f, y - ww * 0.22f, x + ww, y + ww * 0.35f);
        } else if (crown == SAIL) {
            b.lineTo(x, y + ww * 0.75f);
            b.quadTo(x + ww * 0.45f, y + ww * 0.05f, x + ww, y);
        } else if (crown == STEP) {
            float[][] s = { { 0, .55f }, { .13f, .55f }, { .13f, .22f }, { .27f, .22f }, { .27f, 0 }, { .73f, 0 },
                    { .73f, .22f }, { .87f, .22f }, { .87f, .55f }, { 1, .55f } };
            for (float[] e : s)
                b.lineTo(x + ww * e[0], y + ww * e[1]);
        } else {
            b.lineTo(x, y);
            b.lineTo(x + ww, y);
        }
        b.lineTo(x + ww, ground);
        b.close();
        p.setColor(0xFF000000);
        p.setShader(new LinearGradient(0, y, 0, ground, col, mx(col, hor, 0.42f * (1 - q * 0.6f)),
                Shader.TileMode.CLAMP));
        c.drawPath(b, p);
        p.setShader(null);
        c.save();
        c.clipPath(b);
        p.setColor(css(mx(hor, L, 0.3f), 0.20f * day * (1 - q * 0.4f)));
        float l = sx < W / 2 ? x : x + ww * 0.62f;
        c.drawRect(l, y - 9, l + ww * 0.38f, ground, p);
        float st = q > 0.6f ? 3.1f : 2.5f, lt = (1 - day) * 0.8f + gold * 0.15f;
        for (float yy = y + 4; yy < ground; yy += st + 1)
            for (float xx = x + 1.6f; xx < x + ww - 1.6f; xx += st) {
                float v = z.next();
                if (v < lt * warm * 1.3f)
                    p.setColor(css(mx(A, L, 0.35f + 0.4f * z.next()), 0.45f + 0.5f * z.next()));
                else
                    p.setColor(css(v > 0.6f ? hor : D, 0.12f));
                c.drawRect(xx, yy, xx + st * 0.55f, yy + st * 0.62f, p);
                if (q > 0.45f && v > 0.93f && rooms.size() < 600) {
                    rooms.add(xx);
                    rooms.add(yy);
                    rooms.add(st);
                }
            }
        c.restore();
        if (crown == SAIL || crown == MAST) {
            p.setColor(col);
            float mx = x + ww * (crown == MAST ? 0.48f : 0.90f);
            c.drawRect(mx, y - ww * 0.8f, mx + 1.1f, y + ww * 0.05f, p);
            masts.add(mx + 0.55f);
            masts.add(y - ww * 0.8f);
        }
    }

    private void city(Canvas c, Canvas f) {
        Noise n = new Noise(15);
        shape(c, x -> h * (0.655f - 0.17f * n.at(x / W * 2.6f + 2, 5)), h * 0.48f, h * 0.70f, near(0.06f),
                mx(near(0.06f), hor, 0.5f));
        shape(c, x -> h * (0.70f - 0.13f * n.at(x / W * 3.4f + 31, 5)), h * 0.56f, h * 0.74f, near(0.18f),
                mx(near(0.18f), hor, 0.45f));
        haze(c, h * 0.70f, h * 0.08f, 0.5f);
        Dice z = new Dice(3);
        for (float x = -4; x < W; x += W * 0.036f * (1 + z.next() * 0.4f)) {
            float d = (float) Math.exp(-Math.pow((x / W - 0.52) / 0.26, 2)), ww = W * (0.030f + 0.02f * z.next()),
                    hh = h * (0.035f + 0.05f * z.next() + 0.10f * d * z.next());
            tower(c, x, ww, hh, 0.26f, FLAT, 900 + (int) x, 0.4f);
        }
        haze(c, h * 0.76f, h * 0.07f, 0.42f);
        float[][] all = { { .27f, .052f, .155f, FLAT }, { .325f, .050f, .225f, STEP }, { .385f, .056f, .29f, MAST },
                { .455f, .050f, .235f, FLAT }, { .515f, .066f, .405f, ROUND }, { .592f, .046f, .255f, STEP },
                { .645f, .062f, .43f, SAIL }, { .715f, .052f, .275f, FLAT }, { .775f, .048f, .185f, STEP },
                { .215f, .045f, .105f, FLAT }, { .83f, .05f, .12f, FLAT } };
        for (int i = 0; i < all.length; i++)
            tower(c, all[i][0] * W, all[i][1] * W, all[i][2] * h, 0.52f + 0.08f * (i % 3), (int) all[i][3], 50 + i,
                    0.42f);
        Dice m = new Dice(8);
        for (float x = -6; x < W; x += W * 0.05f * (0.7f + m.next() * 0.6f)) {
            float ww = W * (0.045f + 0.03f * m.next()), hh = h * (0.03f + 0.05f * m.next());
            tower(c, x, ww, hh, 0.80f, FLAT, 300 + (int) x, 0.5f);
        }
        int gr = near(0.96f);
        shape(c, x -> h * (0.815f - 0.03f * n.at(x / W * 7 + 60, 4)), h * 0.79f, h, gr, mx(gr, D, 0.5f));
        Dice s = new Dice(21);
        if (day < 0.6f)
            for (int i = 0; i < 150; i++) {
                float q = s.next();
                p.setColor(css(mx(A, L, 0.5f * s.next()), (1 - day) * (0.25f + 0.6f * s.next())));
                float x = s.next() * W, y = h * (0.82f + 0.15f * q);
                c.drawRect(x, y, x + 1 + q, y + 1 + q * 0.6f, p);
            }
        palm(c, W * 0.30f, h * 0.88f, h * 0.11f, 6, 0.95f);
        palm(c, W * 0.80f, h * 0.88f, h * 0.13f, 7, 0.95f);
        palm(c, W * 0.86f, h * 0.89f, h * 0.10f, 2, 0.95f);
        palm(f, W * 0.085f, h * 1.02f, h * 0.56f, 4, 1f);
        palm(f, W * 0.165f, h * 1.02f, h * 0.40f, 9, 1f);
        palm(f, W * 0.93f, h * 1.02f, h * 0.47f, 14, 1f);
    }

    /** A curved trunk and long, hanging fronds. */
    private void palm(Canvas c, float x, float b, float hh, int seed, float q) {
        palm(c, x, b, hh, seed, q, 0f);
    }

    /** @param lean how far the trunk leans, in parts of its height */
    private void palm(Canvas c, float x, float b, float hh, int seed, float q, float lean) {
        Dice z = new Dice(seed);
        float bend = (z.next() - 0.5f) * hh * 0.13f + lean * hh, tx = x + bend, ty = b - hh, px = x, py = b;
        p.setColor(near(q));
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);
        for (int i = 1; i <= 14; i++) {
            float f = i / 14f, X = x + bend * f * f, Y = b - hh * f;
            p.setStrokeWidth(hh * (0.028f - 0.013f * f));
            c.drawLine(px, py, X, Y, p);
            px = X;
            py = Y;
        }
        for (int i = 0; i < 17; i++) {
            float a = (float) -Math.PI * (-0.18f + 1.36f * i / 16f) + (z.next() - 0.5f) * 0.12f,
                    l = hh * (0.20f + 0.06f * z.next()), co = (float) Math.cos(a), si = (float) Math.sin(a),
                    ex = tx + co * l, ey = ty + si * l * 0.75f + l * 0.42f, mx = tx + co * l * 0.62f,
                    my = ty + si * l * 0.95f - l * 0.06f;
            p.setStrokeWidth(Math.max(0.6f, hh * 0.006f));
            path.rewind();
            path.moveTo(tx, ty);
            path.quadTo(mx, my, ex, ey);
            c.drawPath(path, p);
            p.setStrokeWidth(Math.max(0.5f, hh * 0.0045f));
            for (int j = 2; j <= 15; j++) {
                float f = j / 15f, g = 1 - f, X = g * g * tx + 2 * g * f * mx + f * f * ex,
                        Y = g * g * ty + 2 * g * f * my + f * f * ey,
                        ll = l * 0.20f * (float) Math.sin(Math.PI * Math.min(1, f * 0.9f + 0.1f));
                c.drawLine(X, Y, X + co * ll * 0.7f, Y + ll * 0.75f, p);
                c.drawLine(X, Y, X + co * ll * 0.9f, Y - ll * 0.05f, p);
            }
        }
        p.setStyle(Paint.Style.FILL);
    }

    // ── Desert ──────────────────────────────────────────────────────────────

    /** Sand keeps the light longer than any other ground. */
    private int sand(float q) {
        int lit = mx(mx(hor, A, 0.30f), L, 0.12f);
        return mx(mx(lit, D, 0.10f + 0.30f * q), D, (1 - day) * (0.40f + 0.14f * q));
    }

    /** One row of dunes: crests in x and height, the side away from the sun in the shade. */
    private void dunes(Canvas c, float[][] at, float base, float q, float deep) {
        boolean left = sx < W / 2;
        int lit = sand(q), low = mx(lit, D, 0.16f), shade = mx(lit, D, (grey ? 0.20f : 0.42f) * (0.6f + 0.4f * day));
        Line crest = x -> h * (base - rise(at, x / W));
        shape(c, crest, h * (base - 0.16f), h * (base + deep), lit, low);
        for (int i = 0; i < at.length; i++) {
            float px = at[i][0], end = left ? i + 1 < at.length ? (px + at[i + 1][0]) / 2 : 1.2f
                    : i > 0 ? (px + at[i - 1][0]) / 2 : -0.2f;
            float x0 = px * W, y0 = crest.y(x0), x1 = end * W, w = Math.abs(x1 - x0);
            path.rewind();
            path.moveTo(x0, y0);
            for (int j = 1; j <= 40; j++) {
                float x = x0 + (x1 - x0) * j / 40f;
                path.lineTo(x, crest.y(x) - 0.3f);
            }
            // The edge winds down from the crest to the foot, like an S.
            float d = left ? 1 : -1, foot = y0 + at[i][1] * h * 0.9f + h * deep * 0.75f;
            path.quadTo(x0 + d * w * 0.62f, y0 + (foot - y0) * 0.80f, x0 + d * w * 0.10f, foot);
            path.cubicTo(x0 - d * w * 0.45f, foot - (foot - y0) * 0.36f, x0 + d * w * 0.42f, y0 + (foot - y0) * 0.36f, x0,
                    y0);
            path.close();
            p.setColor(0xFF000000);
            p.setShader(new LinearGradient(0, y0, 0, foot, shade, css(shade, 0), Shader.TileMode.CLAMP));
            c.drawPath(path, p);
            p.setShader(null);
        }
    }

    private static float rise(float[][] at, float u) {
        float best = 0f;
        for (float[] a : at) {
            float d = (u - a[0]) / a[2];
            if (Math.abs(d) >= 1)
                continue;
            // Sharp on top, soft at the foot.
            float e = 1 - Math.abs(d);
            best = Math.max(best, a[1] * (e * e * (3 - 2 * e) * 0.55f + e * 0.45f));
        }
        return best;
    }

    private static final float[][] CARAVAN = { { .08f, .050f, .42f }, { .52f, .105f, .50f }, { .97f, .07f, .40f } };

    private void desert(Canvas c, Canvas f) {
        Noise n = new Noise(27);
        // Table mountains far away.
        float[][] table = { { .10f, .085f, .060f }, { .20f, .040f, .034f }, { .37f, .030f, .072f }, { .60f, .11f, .048f }, { .90f, .07f, .066f } };
        shape(c, x -> {
            float u = x / W + 0.012f * (n.at(x / W * 30, 3) - 0.5f), up = 0f;
            for (float[] m : table) {
                float a = Math.abs(u - m[0]);
                up = Math.max(up, m[2] * (0.72f * sm(m[1] + 0.012f, m[1], a) + 0.28f * sm(m[1] * 1.9f, m[1], a)));
            }
            return h * (0.668f - up - 0.004f * n.at(u * 40, 3));
        }, h * 0.52f, h * 0.68f, near(0.12f), mx(near(0.10f), hor, 0.65f));
        haze(c, h * 0.665f, h * 0.06f, 0.6f);
        dunes(c, new float[][] { { .20f, .055f, .30f }, { .44f, .035f, .22f }, { .72f, .075f, .34f } }, 0.70f, 0.05f, 0.10f);
        haze(c, h * 0.72f, h * 0.05f, 0.40f);
        dunes(c, CARAVAN, 0.79f, 0.35f, 0.14f);
        Bitmap b = Bitmap.createBitmap(o.width, o.height, Bitmap.Config.ARGB_8888);
        Canvas m = new Canvas(b);
        m.scale(k, k);
        dunes(m, new float[][] { { .22f, .10f, .55f }, { .86f, .055f, .50f } }, 0.93f, 0.75f, 0.12f);
        ripples(m, 0.93f);
        middle = b;
        palm(f, W * 0.86f, h * 1.02f, h * 0.36f, 4, 1f);
        palm(f, W * 0.94f, h * 1.02f, h * 0.27f, 9, 1f);
        palm(f, W * 0.78f, h * 1.02f, h * 0.20f, 14, 1f);
    }

    /** Fine lines the wind draws on the sand. */
    private void ripples(Canvas c, float base) {
        Dice z = new Dice(31);
        p.setStyle(Paint.Style.STROKE);
        for (int i = 0; i < 26; i++) {
            float f = i / 26f, y = h * (base - 0.01f + 0.10f * f), x = z.next() * W * 0.8f - W * 0.1f, l = W * (0.15f + 0.35f * z.next());
            path.rewind();
            path.moveTo(x, y);
            path.cubicTo(x + l * 0.3f, y - 2.5f, x + l * 0.6f, y + 2.5f, x + l, y - 1);
            p.setStrokeWidth(0.5f + 0.8f * f);
            p.setColor(css(D, 0.13f));
            c.drawPath(path, p);
        }
        p.setStyle(Paint.Style.FILL);
    }

    /** Camels that walk along the crest of the middle dune. */
    private void caravan(Canvas c, float t) {
        float s = h * 0.030f, all = W * 1.5f;
        p.setColor(mx(near(1f), D, 0.35f));
        for (int i = 0; i < 5; i++) {
            float x = (t * 3.2f + W * 0.55f - i * s * 2.5f + all) % all - W * 0.2f;
            if (x < -s * 2 || x > W + s * 2)
                continue;
            float y = h * (0.79f - rise(CARAVAN, x / W)), e = 2f,
                    tilt = (h * (0.79f - rise(CARAVAN, (x + e) / W)) - h * (0.79f - rise(CARAVAN, (x - e) / W))) / (2 * e);
            c.save();
            c.translate(x, y + s * 0.06f);
            c.rotate((float) Math.toDegrees(Math.atan(tilt)) * 0.6f);
            float w = t * 2.6f + i * 1.9f, nod = 0.03f * (float) Math.sin(w * 2);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeWidth(s * 0.085f);
            for (int j = 0; j < 4; j++) {
                float at = s * (j < 2 ? -0.38f : 0.34f) + s * 0.06f * (j % 2), swing = s * 0.17f * (float) Math.sin(w + j * 1.6f);
                c.drawLine(at, -s * 0.62f, at + swing * 0.45f, -s * 0.32f, p);
                c.drawLine(at + swing * 0.45f, -s * 0.32f, at + swing, 0, p);
            }
            c.drawLine(-s * 0.52f, -s * 0.80f, -s * 0.60f, -s * 0.48f, p);
            p.setStrokeWidth(s * 0.15f);
            path.rewind();
            path.moveTo(s * 0.45f, -s * 0.74f);
            path.quadTo(s * 0.74f, -s * (0.56f + nod), s * 0.80f, -s * (1.12f + nod));
            c.drawPath(path, p);
            p.setStyle(Paint.Style.FILL);
            box.set(s * 0.72f, -s * (1.24f + nod), s * 1.06f, -s * (1.06f + nod));
            c.drawOval(box, p);
            path.rewind();
            path.moveTo(-s * 0.55f, -s * 0.66f);
            path.cubicTo(-s * 0.55f, -s * 1.02f, -s * 0.22f, -s * 0.92f, -s * 0.12f, -s * 1.16f);
            path.cubicTo(0, -s * 1.38f, s * 0.14f, -s * 0.98f, s * 0.42f, -s * 0.92f);
            path.cubicTo(s * 0.62f, -s * 0.84f, s * 0.58f, -s * 0.56f, s * 0.36f, -s * 0.54f);
            path.cubicTo(s * 0.05f, -s * 0.44f, -s * 0.35f, -s * 0.48f, -s * 0.55f, -s * 0.66f);
            path.close();
            c.drawPath(path, p);
            if (i % 2 == 0) {
                // A rider in a long cloak.
                path.rewind();
                path.moveTo(-s * 0.26f, -s * 0.98f);
                path.quadTo(-s * 0.10f, -s * 1.72f, s * 0.02f, -s * 1.72f);
                path.quadTo(s * 0.14f, -s * 1.70f, s * 0.20f, -s * 1.02f);
                path.close();
                c.drawPath(path, p);
                c.drawCircle(s * 0.02f, -s * 1.76f, s * 0.13f, p);
            }
            c.restore();
        }
    }

    /** Sand that the wind lifts from the crests. */
    private void sand(Canvas c, float t) {
        if (wet || o.kind == SNOW)
            return;
        Dice q = new Dice(55);
        float v = 22f + o.wind * 2.2f, much = Math.min(1f, 0.35f + o.wind * 0.02f);
        int col = mx(sand(0f), L, 0.35f);
        p.setStrokeCap(Paint.Cap.ROUND);
        for (int i = 0; i < 90; i++) {
            float a = q.next(), b = q.next(), z = q.next(), x = (a * W * 1.3f + t * v * (0.5f + z)) % (W * 1.3f) - W * 0.15f,
                    y = h * (0.70f + 0.28f * b) + 5 * (float) Math.sin(t * 0.8f + i) - h * 0.03f * z, l = (3 + 12 * z) * (0.6f + b);
            p.setStrokeWidth(0.5f + 0.6f * b);
            p.setColor(css(col, 0.30f * much * (0.5f + 0.5f * (float) Math.sin(t * 0.9f + i * 2.1f))));
            c.drawLine(x, y, x + l, y - l * 0.04f, p);
        }
    }

    // ── Hills ───────────────────────────────────────────────────────────────

    private float homeX, homeY;

    private void cypress(Canvas c, float x, float y, float s, int col) {
        path.rewind();
        path.moveTo(x, y - s);
        path.cubicTo(x + s * 0.10f, y - s * 0.72f, x + s * 0.13f, y - s * 0.22f, x + s * 0.045f, y - s * 0.03f);
        path.lineTo(x + s * 0.015f, y + s * 0.03f);
        path.lineTo(x - s * 0.015f, y + s * 0.03f);
        path.lineTo(x - s * 0.045f, y - s * 0.03f);
        path.cubicTo(x - s * 0.13f, y - s * 0.22f, x - s * 0.10f, y - s * 0.72f, x, y - s);
        path.close();
        p.setColor(col);
        c.drawPath(path, p);
        // The side in the light.
        c.save();
        c.clipPath(path);
        p.setColor(css(hor, 0.20f * day * (grey ? 0.4f : 1f)));
        float d = sx < x ? -1 : 1;
        c.drawRect(Math.min(x + d * s * 0.03f, x + d * s), y - s, Math.max(x + d * s * 0.03f, x + d * s), y, p);
        c.restore();
    }

    /** A house with a roof, a small tower and windows that are lit at night. */
    private void house(Canvas c, float x, float y, float s, float q, boolean tower) {
        int wall = mx(near(q * 0.55f), L, 0.22f * day + 0.05f), roof = mx(near(q), A, 0.22f * day), dark = mx(wall, D, 0.30f);
        boolean left = sx < x;
        p.setColor(wall);
        c.drawRect(x - s * 0.55f, y - s * 0.42f, x + s * 0.40f, y + 1, p);
        p.setColor(dark);
        c.drawRect(left ? x + s * 0.12f : x - s * 0.55f, y - s * 0.42f, left ? x + s * 0.40f : x - s * 0.28f, y + 1, p);
        path.rewind();
        path.moveTo(x - s * 0.62f, y - s * 0.40f);
        path.lineTo(x - s * 0.40f, y - s * 0.62f);
        path.lineTo(x + s * 0.26f, y - s * 0.62f);
        path.lineTo(x + s * 0.47f, y - s * 0.40f);
        path.close();
        p.setColor(roof);
        c.drawPath(path, p);
        if (tower) {
            p.setColor(wall);
            c.drawRect(x + s * 0.40f, y - s * 0.78f, x + s * 0.70f, y + 1, p);
            p.setColor(dark);
            c.drawRect(left ? x + s * 0.57f : x + s * 0.40f, y - s * 0.78f, left ? x + s * 0.70f : x + s * 0.53f, y + 1, p);
            path.rewind();
            path.moveTo(x + s * 0.35f, y - s * 0.77f);
            path.lineTo(x + s * 0.55f, y - s * 0.93f);
            path.lineTo(x + s * 0.75f, y - s * 0.77f);
            path.close();
            p.setColor(roof);
            c.drawPath(path, p);
        }
        p.setColor(dark);
        c.drawRect(x - s * 0.24f, y - s * 0.74f, x - s * 0.15f, y - s * 0.58f, p);
        homeX = x - s * 0.195f;
        homeY = y - s * 0.75f;
        float night = 1 - day;
        for (int i = 0; i < 4; i++) {
            float wx = x - s * 0.42f + i * s * (i == 3 ? 0.31f : 0.22f), wy = y - s * (i == 3 ? 0.60f : 0.28f);
            if (i == 3 && !tower)
                break;
            p.setColor(mx(mx(D, wall, 0.25f), mx(A, L, 0.55f), night * 0.95f));
            c.drawRect(wx, wy, wx + s * 0.075f, wy + s * 0.12f, p);
        }
    }

    private void hills(Canvas c, Canvas f) {
        Noise a = new Noise(41), b = new Noise(18), d = new Noise(63), e = new Noise(90);
        shape(c, x -> h * (0.62f - 0.10f * a.at(x / W * 2.2f, 3)), h * 0.52f, h * 0.66f, near(0.04f),
                mx(near(0.04f), hor, 0.6f));
        haze(c, h * 0.62f, h * 0.05f, 0.5f);
        shape(c, x -> h * (0.67f - 0.09f * b.at(x / W * 1.9f + 4, 3)), h * 0.58f, h * 0.72f, near(0.14f),
                mx(near(0.12f), hor, 0.5f));
        Dice z = new Dice(4);
        for (int i = 0; i < 26; i++) {
            float x = W * z.next(), y = h * (0.67f - 0.09f * b.at(x / W * 1.9f + 4, 3));
            cypress(c, x, y + 1, h * (0.012f + 0.012f * z.next()), near(0.26f));
        }
        haze(c, h * 0.69f, h * 0.05f, 0.45f);

        // The hill with the house, its fields in stripes and the row of cypresses.
        Line hill = x -> {
            float u = x / W;
            return h * (0.80f - 0.155f * (float) Math.exp(-Math.pow((u - 0.66) / 0.30, 2)) - 0.03f * d.at(u * 3, 2));
        };
        int green = mx(near(0.34f), A, 0.10f * day);
        shape(c, hill, h * 0.62f, h * 0.86f, mx(green, hor, 0.12f), mx(green, D, 0.12f));
        p.setStyle(Paint.Style.STROKE);
        p.setColor(0xFF000000);
        Shader dark = new LinearGradient(W * 0.50f, 0, W * 0.80f, 0, css(D, 0), css(D, 0.24f), Shader.TileMode.CLAMP),
                pale = new LinearGradient(W * 0.50f, 0, W * 0.80f, 0, css(hor, 0), css(hor, 0.26f), Shader.TileMode.CLAMP);
        for (int j = 1; j < 24; j++) {
            path.rewind();
            for (int i = 0; i <= 50; i++) {
                float x = W * (0.50f + 0.52f * i / 50f), y = hill.y(Math.min(W, x)) + h * 0.0085f * j * (0.55f + 0.55f * i / 50f)
                        + h * 0.012f;
                if (i == 0)
                    path.moveTo(x, y);
                else
                    path.lineTo(x, y);
            }
            p.setStrokeWidth(h * 0.0042f);
            p.setShader(j % 2 == 0 ? dark : pale);
            c.drawPath(path, p);
        }
        p.setShader(null);
        // The white road climbs to the house.
        path.rewind();
        path.moveTo(W * 0.16f, h * 0.90f);
        path.cubicTo(W * 0.48f, h * 0.86f, W * 0.22f, h * 0.79f, W * 0.44f, h * 0.755f);
        path.cubicTo(W * 0.62f, h * 0.725f, W * 0.52f, h * 0.68f, W * 0.625f, h * 0.647f);
        p.setColor(css(mx(hor, L, 0.35f), 0.55f + 0.2f * day));
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeWidth(2.6f);
        c.drawPath(path, p);
        android.graphics.PathMeasure way = new android.graphics.PathMeasure(path, false);
        p.setStyle(Paint.Style.FILL);
        float hx = W * 0.665f;
        house(c, hx, hill.y(hx) + 1.5f, h * 0.062f, 0.62f, true);
        cypress(c, hx - h * 0.050f, hill.y(hx - h * 0.050f) + 1, h * 0.068f, near(0.62f));
        cypress(c, hx + h * 0.058f, hill.y(hx + h * 0.058f) + 1, h * 0.078f, near(0.66f));
        cypress(c, hx + h * 0.078f, hill.y(hx + h * 0.078f) + 1, h * 0.056f, near(0.62f));
        float[] at = new float[2];
        for (int i = 13; i >= 1; i--) {
            way.getPosTan(way.getLength() * (1 - i / 15f), at, null);
            float s = h * (0.030f + 0.050f * (at[1] / h - 0.64f) / 0.24f);
            cypress(c, at[0] - 3 - s * 0.08f, at[1] + 1, s, near(0.55f + 0.3f * (at[1] / h - 0.64f) / 0.24f));
        }

        shape(c, x -> h * (0.90f - 0.075f * e.at(x / W * 1.7f + 9, 3) - 0.05f * sm(0.45f, 0f, x / W)), h * 0.80f, h, near(0.72f),
                mx(near(0.85f), D, 0.3f));
        // Tall grass and ears of wheat, close to the eye.
        Dice g = new Dice(12);
        int front = near(1f), ear = mx(front, A, 0.30f * day + 0.06f);
        cypress(f, W * 0.065f, h * 1.0f, h * 0.42f, front);
        cypress(f, W * 0.165f, h * 1.0f, h * 0.30f, front);
        shape(f, x -> h * (0.965f - 0.012f * e.at(x / W * 5, 3)), h * 0.95f, h, front, D);
        p.setStyle(Paint.Style.STROKE);
        for (int i = 0; i < 240; i++) {
            float x = g.next() * W * 1.04f - W * 0.02f, s = h * (0.035f + 0.075f * g.next()), lean = (g.next() - 0.4f) * s * 0.30f, y = h * 0.985f;
            p.setStrokeWidth(0.8f);
            p.setColor(i % 3 == 0 ? ear : front);
            path.rewind();
            path.moveTo(x, y);
            path.quadTo(x, y - s * 0.6f, x + lean, y - s);
            f.drawPath(path, p);
            if (i % 3 == 0) {
                p.setStrokeWidth(2.1f);
                f.drawLine(x + lean, y - s, x + lean * 1.25f, y - s * 1.13f, p);
            }
        }
        p.setStyle(Paint.Style.FILL);
    }

    // ── Smoke ───────────────────────────────────────────────────────────────

    private Bitmap puff;

    private void smoke(Canvas c, float t, float x, float y, float tall, float a, int n) {
        if (puff == null || o.kind == STORM)
            return;
        float lean = 0.25f + Math.min(50f, o.wind) * 0.03f;
        for (int i = 0; i < n; i++) {
            float f = (t * 0.10f + i / (float) n) % 1f, r = tall * (0.06f + 0.30f * f),
                    px = x + tall * lean * f * f + tall * 0.06f * (float) Math.sin(t * 0.7f + i * 2 + f * 5), py = y - tall * f;
            pic.setAlpha(Math.round(255 * a * Math.min(1f, f * 6) * (1 - f)));
            box.set(px - r, py - r, px + r, py + r);
            c.drawBitmap(puff, null, box, pic);
        }
        pic.setAlpha(255);
    }

    private void makePuff(int col) {
        puff = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888);
        p.setColor(0xFF000000);
        p.setShader(new RadialGradient(32, 32, 32, new int[] { css(col, 0.75f), css(col, 0.38f), css(col, 0) },
                new float[] { 0f, 0.5f, 1f }, Shader.TileMode.CLAMP));
        new Canvas(puff).drawCircle(32, 32, 32, p);
        p.setShader(null);
    }

    // ── Lake ────────────────────────────────────────────────────────────────

    /** The land above the water, upside down. */
    private Bitmap upside;

    private void reflect(float high) {
        int z = 2, w = o.width / z, t = Math.max(1, Math.round(high * k / z));
        upside = Bitmap.createBitmap(w, t, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(upside);
        c.scale(k / z, k / z);
        // The sky lies on the water too.
        p.setColor(0xFF000000);
        p.setShader(new LinearGradient(0, 0, 0, high, new int[] { hor, mid, top }, null, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, W, high, p);
        p.setShader(null);
        c.save();
        c.translate(0, H);
        c.scale(1, -1);
        place.setScale(1 / k, 1 / k);
        c.drawBitmap(land, place, pic);
        c.restore();
        // Darker towards the eye.
        p.setColor(0xFF000000);
        p.setShader(new LinearGradient(0, 0, 0, high, css(D, 0.16f), css(D, 0.46f), Shader.TileMode.CLAMP));
        c.drawRect(0, 0, W, high, p);
        p.setShader(null);
    }

    private final android.graphics.Rect cut = new android.graphics.Rect();

    /** The reflection, broken by small waves. */
    private void mirror(Canvas c, float t) {
        if (upside == null)
            return;
        int n = 46, w = upside.getWidth(), tall = upside.getHeight();
        float rough = 0.5f + Math.min(50f, o.wind) * 0.06f + (wet ? 0.8f : 0f), deep = h - H + 1;
        for (int i = 0; i < n; i++) {
            float a = i / (float) n, b = (i + 1f) / n, g = a * a * 0.65f + a * 0.35f, g1 = b * b * 0.65f + b * 0.35f,
                    move = rough * (0.4f + 5f * a) * (float) Math.sin(t * 1.5f + i * 1.35f + 2 * Math.sin(i * 0.7f));
            cut.set(0, Math.round(g * tall), w, Math.max(Math.round(g * tall) + 1, Math.round(g1 * tall)));
            box.set(-4 + move * 0.5f - 3 * a, H + g * deep, W + 4 + move * 0.5f + 3 * a, H + g1 * deep + 0.5f);
            c.drawBitmap(upside, cut, box, pic);
        }
        // A bright line where the water touches the land.
        p.setColor(css(L, 0.10f + 0.22f * day));
        c.drawRect(0, H - 0.3f, W, H + 0.7f, p);
    }

    private void lake(Canvas c, Canvas f) {
        Noise far = new Noise(52), n = new Noise(7), m = new Noise(28);
        int snow = mx(mx(hor, L, 0.65f), D, (1 - day) * 0.45f);
        Line back = x -> {
            float u = x / W * 3f, rg = 1 - Math.abs(2 * far.at(u + 11, 5) - 1);
            return h * (0.555f - 0.27f * (rg * 0.8f + 0.2f * far.at(u * 2, 4)) * (0.55f + 0.45f * sm(0.95f, 0.45f, x / W)));
        };
        int rock = near(0.22f);
        shape(c, back, h * 0.28f, h * 0.58f, rock, mx(rock, hor, 0.62f));
        // Snow in the gullies, less of it further down.
        for (float x = 0; x < W; x += 0.9f) {
            float y = back.y(x), l = h * 0.11f * Math.max(0f, m.at(x / W * 26, 4) - 0.22f) * sm(0.50f, 0.34f, y / h) * 2.4f;
            if (l < 0.5f)
                continue;
            p.setColor(mx(rock, snow, 0.85f));
            path.rewind();
            path.moveTo(x - 0.4f, y);
            path.lineTo(x + 0.9f, y);
            path.lineTo(x + 0.9f + l * 0.25f, y + l);
            path.lineTo(x - 0.4f + l * 0.25f, y + l);
            path.close();
            c.drawPath(path, p);
        }
        haze(c, h * 0.55f, h * 0.10f, 0.6f);
        slope(c, x -> h * (0.575f - 0.13f * sm(0.42f, -0.05f, x / W) - 0.10f * sm(0.70f, 1.05f, x / W) - 0.03f * n.at(x / W * 5, 3)),
                0.036f, 0.44f, 61, 3f);
        float hx = W * 0.74f;
        house(c, hx, h * 0.574f, h * 0.045f, 0.75f, false);
        slope(c, x -> h * (0.592f - 0.05f * sm(0.30f, 0f, x / W) - 0.035f * sm(0.80f, 1f, x / W)), 0.045f, 0.66f, 15,
                7f);
        c.save();
        c.clipRect(0, H, W, h + 1);
        fill(c, 0.04f);
        c.restore();
        reflect(h - H);

        // A jetty with a moored boat, reeds at both sides.
        int wood = near(1f), lit = mx(wood, hor, 0.22f);
        path.rewind();
        path.moveTo(W * 0.60f, h * 1.01f);
        path.lineTo(W * 0.545f, h * 0.785f);
        path.lineTo(W * 0.600f, h * 0.785f);
        path.lineTo(W * 0.80f, h * 1.01f);
        path.close();
        middle = Bitmap.createBitmap(o.width, o.height, Bitmap.Config.ARGB_8888);
        Canvas j = new Canvas(middle);
        j.scale(k, k);
        p.setColor(wood);
        for (int i = 0; i < 4; i++) {
            float q = i / 3f, y = h * (0.79f + 0.19f * q), w = 1.6f + 3f * q;
            j.drawRect(W * (0.547f + 0.046f * q) - w / 2, y - h * 0.028f * (1 + q), W * (0.547f + 0.046f * q) + w / 2, y + h * 0.05f, p);
            j.drawRect(W * (0.603f + 0.165f * q) - w / 2, y - h * 0.028f * (1 + q), W * (0.603f + 0.165f * q) + w / 2, y + h * 0.05f, p);
        }
        p.setColor(lit);
        j.drawPath(path, p);
        p.setColor(css(D, 0.55f));
        for (int i = 0; i < 20; i++) {
            float q = (float) Math.pow(i / 20f, 1.5), y = h * (0.785f + 0.225f * q);
            j.drawRect(W * (0.545f + 0.055f * q), y, W * (0.600f + 0.20f * q), y + 0.4f + 1.1f * q, p);
        }
        Dice g = new Dice(19);
        shape(f, x -> h * (1.0f - 0.05f * sm(0.34f, 0f, x / W) - 0.03f * sm(0.85f, 1f, x / W)), h * 0.95f, h, wood, D);
        p.setStyle(Paint.Style.STROKE);
        for (int i = 0; i < 90; i++) {
            float u = g.next(), x = i % 4 == 0 ? W * (0.87f + 0.15f * u) : W * 0.34f * u * u, s = h * (0.07f + 0.15f * g.next())
                    * (i % 4 == 0 ? 0.6f : 1.1f - x / W * 1.6f), lean = (g.next() - 0.4f) * s * 0.35f;
            p.setColor(wood);
            p.setStrokeWidth(1f);
            path.rewind();
            path.moveTo(x, h * 1.01f);
            path.quadTo(x, h - s * 0.6f, x + lean, h - s);
            f.drawPath(path, p);
            if (i % 5 == 1) {
                p.setStrokeWidth(2.8f);
                f.drawLine(x + lean * 0.8f, h - s * 0.96f, x + lean * 0.62f, h - s * 0.80f, p);
            }
        }
        p.setStyle(Paint.Style.FILL);
    }

    /** Firs on a line of the land. */
    private void slope(Canvas c, Line f, float size, float q, int seed, float gap) {
        Dice z = new Dice(seed);
        int col = near(q);
        shape(c, f, h * 0.45f, h * 0.62f, col, mx(col, D, 0.15f));
        for (float x = -6; x < W + 6; x += gap * (0.6f + 0.9f * z.next()))
            fir(c, x, f.y(Math.max(0, Math.min(W, x))) + 2, h * size * (0.55f + 0.8f * z.next()), col, z);
    }

    // ── Volcano ─────────────────────────────────────────────────────────────

    private static final float CONE = 0.55f, CRATER = 0.305f;

    private float cone(float x, Noise n) {
        float u = x / W - CONE, a = Math.abs(u), rim = 0.052f;
        if (a < rim)
            return h * (CRATER + 0.010f * (1 - a / rim) + 0.006f * n.at(x * 0.5f, 2));
        return h * (CRATER + 0.43f * (1 - (float) Math.exp(-(a - rim) * 4.1f)) + (n.at(x / W * 24, 4) - 0.47f) * 0.020f);
    }

    private Shader halo;
    private final java.util.ArrayList<Path> lava = new java.util.ArrayList<>();

    private void volcano(Canvas c, Canvas f) {
        Noise n = new Noise(36), a = new Noise(5), r = new Noise(81);
        shape(c, x -> h * (0.70f - 0.13f * a.at(x / W * 2.4f + 8, 4)), h * 0.55f, h * 0.74f, near(0.08f),
                mx(near(0.08f), hor, 0.55f));
        haze(c, h * 0.68f, h * 0.06f, 0.45f);
        int rock = near(0.42f);
        shape(c, x -> cone(x, n), h * 0.30f, h * 0.80f, rock, mx(rock, hor, 0.50f));
        // Gullies run down from the rim; one side has the light.
        Dice z = new Dice(64);
        boolean left = sx < CONE * W;
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);
        c.save();
        Path body = new Path();
        body.moveTo(0, h);
        for (float x = 0; x <= W; x += 1f)
            body.lineTo(x, cone(x, n) + 0.5f);
        body.lineTo(W, h);
        body.close();
        c.clipPath(body);
        for (int i = 0; i < 150; i++) {
            float u = z.next() * 1.8f - 0.9f, d0 = z.next() * 0.55f, d1 = d0 + 0.12f + 0.3f * z.next();
            boolean lit = u < 0 == left;
            path.rewind();
            for (int j = 0; j <= 14; j++) {
                float d = d0 + (d1 - d0) * j / 14f, off = Math.signum(u) * (0.012f + 0.05f * Math.abs(u)) + u * 0.62f * d * (0.55f + d),
                        x = W * (CONE + off) + 2.2f * (float) Math.sin(j * 0.9f + i), y = h * (CRATER + 0.010f + 0.40f * d);
                if (j == 0)
                    path.moveTo(x, y);
                else
                    path.lineTo(x, y);
            }
            p.setStrokeWidth(0.8f + 2.2f * z.next());
            p.setColor(css(lit ? mx(hor, L, 0.2f) : D, (lit ? 0.16f * day + 0.02f : 0.15f) * (1 - d0)));
            c.drawPath(path, p);
        }
        c.restore();
        halo = new RadialGradient(0, 0, 1, new int[] { css(mx(A, L, 0.30f), 0.55f), css(mx(A, L, 0.20f), 0.20f), css(A, 0) },
                new float[] { 0f, 0.35f, 1f }, Shader.TileMode.CLAMP);
        // Where the lava runs; it glows in the moving part.
        float[][] run = { { -0.018f, -0.10f, 0.26f }, { 0.014f, 0.055f, 0.34f }, { 0.036f, 0.17f, 0.20f } };
        for (int i = 0; i < run.length; i++) {
            Path q = new Path();
            for (int j = 0; j <= 30; j++) {
                float d = j / 30f, x = W * (CONE + run[i][0] + (run[i][1] - run[i][0]) * d * (0.4f + 0.6f * d))
                        + W * 0.012f * (float) Math.sin(d * 11 + i * 2) * d, y = Math.max(cone(x, n), h * (CRATER + 0.008f + run[i][2] * d));
                if (j == 0)
                    q.moveTo(x, y);
                else
                    q.lineTo(x, y);
            }
            lava.add(q);
        }
        p.setStyle(Paint.Style.FILL);
        haze(c, h * 0.75f, h * 0.10f, 0.60f);
        trees(c, 0.82f, 0.030f, 0.66f, 29, 2.6f);
        haze(c, h * 0.86f, h * 0.05f, 0.28f);
        shape(f, x -> h * (0.965f - 0.07f * r.at(x / W * 5, 4)), h * 0.90f, h, near(0.95f), D);
        palm(f, W * 0.07f, h * 1.02f, h * 0.50f, 4, 1f);
        palm(f, W * 0.17f, h * 1.02f, h * 0.34f, 9, 1f);
        palm(f, W * 0.27f, h * 1.02f, h * 0.22f, 2, 1f);
        palm(f, W * 0.95f, h * 1.02f, h * 0.40f, 14, 1f);
        palm(f, W * 0.86f, h * 1.02f, h * 0.25f, 7, 1f);
    }

    /** Smoke from the crater, sparks, and lava that breathes. */
    private void eruption(Canvas c, float t) {
        float x = W * CONE, y = h * (CRATER + 0.006f), night = 1 - day * 0.72f, beat = 0.75f + 0.25f * (float) Math.sin(t * 1.3f);
        int hot = mx(A, L, 0.30f), core = mx(A, 0xFFFFFFFF, 0.70f);
        float lean = 0.10f + Math.min(50f, o.wind) * 0.012f;
        if (puff != null)
            for (int i = 0; i < 30; i++) {
                float f = (t * 0.045f + i / 30f) % 1f, r = W * (0.030f + 0.17f * (float) Math.pow(f, 0.8)),
                        px = x + W * lean * 3.2f * f * f + W * 0.035f * (float) Math.sin(i * 2.4f + t * 0.35f) * (0.3f + f),
                        py = y - h * 0.30f * (float) Math.pow(f, 0.72);
                pic.setAlpha(Math.round(255 * 0.62f * Math.min(1f, f * 9) * (1 - f)));
                box.set(px - r, py - r * 0.9f, px + r, py + r * 0.9f);
                c.drawBitmap(puff, null, box, pic);
            }
        pic.setAlpha(255);
        // The light of the crater on the smoke.
        c.save();
        c.translate(x + W * lean * 0.1f, y - h * 0.02f);
        c.scale(W * 0.26f, W * 0.24f);
        p.setColor(css(0, night * beat));
        p.setShader(halo);
        c.drawCircle(0, 0, 1, p);
        p.setShader(null);
        c.restore();
        Dice q = new Dice(23);
        for (int i = 0; i < 46; i++) {
            float a = q.next(), b = q.next(), f = (t * (0.32f + 0.2f * b) + q.next()) % 1f,
                    dx = (a - 0.45f) * W * 0.24f * f + W * lean * f * f, up = h * (0.05f + 0.10f * b) * 4 * f * (1 - f * 0.86f) * 0.62f;
            p.setColor(css(mx(hot, core, 1 - f), night * (1 - f)));
            c.drawCircle(x + (a - 0.5f) * W * 0.05f + dx, y - up, (0.5f + 0.9f * b) * (1.2f - 0.6f * f), p);
        }
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeJoin(Paint.Join.ROUND);
        for (int i = 0; i < lava.size(); i++) {
            float g = night * (0.72f + 0.28f * (float) Math.sin(t * (0.9f + 0.3f * i) + i * 2));
            Path way = lava.get(i);
            p.setColor(css(A, 0.13f * g));
            p.setStrokeWidth(11f);
            c.drawPath(way, p);
            p.setStrokeWidth(6f);
            c.drawPath(way, p);
            p.setColor(css(hot, 0.85f * g));
            p.setStrokeWidth(2.1f);
            c.drawPath(way, p);
            p.setColor(css(core, 0.8f * g));
            p.setStrokeWidth(0.8f);
            c.drawPath(way, p);
        }
        p.setStrokeWidth(1.8f);
        p.setColor(css(core, 0.85f * night * beat));
        c.drawLine(x - W * 0.040f, y + 0.6f, x + W * 0.040f, y + 0.6f, p);
        p.setStyle(Paint.Style.FILL);
    }

    // ── Arctic ──────────────────────────────────────────────────────────────

    private Bitmap curtain;
    private static final int FOLDS = 72;
    private final float[] fold = new float[(FOLDS + 1) * 4];
    private final int[] light = new int[(FOLDS + 1) * 2];
    private int ice, iceDark;

    private void arctic(Canvas c, Canvas f) {
        Noise n = new Noise(66), m = new Noise(9);
        ice = mx(mx(hor, L, 0.74f), D, (1 - day) * 0.46f);
        iceDark = mx(mx(ice, top, 0.55f), D, 0.22f);
        int far = mx(near(0.10f), ice, 0.45f);
        Line edge = x -> {
            float u = x / W * 3.4f, rg = 1 - Math.abs(2 * n.at(u + 21, 5) - 1);
            return H - h * (0.030f + 0.12f * rg * rg * (0.5f + 0.5f * sm(0.1f, 0.6f, x / W)));
        };
        shape(c, edge, h * 0.44f, H, far, mx(far, hor, 0.5f));
        for (float x = 0; x < W; x += 0.9f) {
            float y = edge.y(x), l = (H - y) * m.at(x / W * 30, 4) * 0.9f;
            p.setColor(mx(far, iceDark, 0.40f));
            path.rewind();
            path.moveTo(x - 0.6f, y + 0.4f);
            path.lineTo(x + 0.8f, y + 0.4f);
            path.lineTo(x + 0.8f + l * 0.3f, y + l);
            path.lineTo(x - 0.6f + l * 0.3f, y + l);
            path.close();
            c.drawPath(path, p);
        }
        haze(c, H - h * 0.005f, h * 0.045f, 0.55f);
        fill(c, 0.12f);
        Dice z = new Dice(14);
        for (int i = 0; i < 320; i++)
            wave(c, z, 0f, i);
        // The shore of ice at the front.
        Line shore = x -> h * (0.955f - 0.055f * sm(0.62f, 0.05f, x / W) - 0.012f * m.at(x / W * 7, 3));
        path.rewind();
        shape(f, x -> shore.y(x) + h * 0.022f, h * 0.90f, h, iceDark, mx(iceDark, D, 0.4f));
        shape(f, shore, h * 0.88f, h, ice, mx(ice, iceDark, 0.55f));
        p.setStyle(Paint.Style.STROKE);
        for (int i = 0; i < 9; i++) {
            float x = W * z.next(), y = shore.y(x) + h * 0.02f + h * 0.05f * z.next(), l = W * 0.12f * (0.5f + z.next());
            p.setColor(css(iceDark, 0.45f));
            p.setStrokeWidth(0.8f);
            path.rewind();
            path.moveTo(x, y);
            path.quadTo(x + l * 0.5f, y - 3, x + l, y + 1);
            f.drawPath(path, p);
        }
        p.setStyle(Paint.Style.FILL);
        makeCurtain();
    }

    private void makeCurtain() {
        int green = mx(A, L, 0.18f);
        curtain = Bitmap.createBitmap(4, 128, Bitmap.Config.ARGB_8888);
        p.setColor(0xFF000000);
        p.setShader(new LinearGradient(0, 0, 0, 128, new int[] { css(green, 0), css(green, 0.30f), css(mx(A, L, 0.45f), 0.95f),
                css(green, 0) }, new float[] { 0f, 0.45f, 0.90f, 1f }, Shader.TileMode.CLAMP));
        new Canvas(curtain).drawRect(0, 0, 4, 128, p);
        p.setShader(null);
    }

    /** Curtains of light on clear nights. */
    private void aurora(Canvas c, float t) {
        float seen = (1 - sm(0.10f, 0.45f, day)) * (grey ? 0.22f : o.kind == PARTLY ? 0.8f : 1f);
        if (o.heaven == AURORA)
            seen = Math.max(grey ? 0.35f : 0.55f, seen); // asked for, so always there
        if (seen < 0.02f)
            return;
        for (int j = 0; j < 3; j++) {
            for (int i = 0; i <= FOLDS; i++) {
                float u = i / (float) FOLDS, foot = H * (0.62f - 0.17f * j + 0.10f * (float) Math.sin(u * 4.6f + t * 0.16f + j * 2.1f)
                        + 0.035f * (float) Math.sin(u * 13f - t * 0.42f + j)), tall = H * (0.36f + 0.09f * (float) Math.sin(u * 7 + t * 0.3f + j * 3)),
                        glow = 0.36f + 0.28f * (float) Math.sin(u * 9 - t * 0.55f + j * 1.7f) + 0.16f * (float) Math.sin(u * 47 + t * 0.9f + j)
                                + 0.10f * (float) Math.sin(u * 83 - t * 1.3f);
                fold[i * 2] = fold[(FOLDS + 1 + i) * 2] = W * u;
                fold[i * 2 + 1] = foot - tall;
                fold[(FOLDS + 1 + i) * 2 + 1] = foot;
                light[i] = light[FOLDS + 1 + i] = css(0xFFFFFF, seen * glow * (0.95f - 0.22f * j));
            }
            c.drawBitmapMesh(curtain, FOLDS, 1, fold, 0, light, 0, pic);
        }
    }

    /** x, distance (0 far, 1 near), size, shape. */
    private static final float[][] BERGS = { { 0.18f, 0.06f, 0.10f, 0 }, { 0.80f, 0.16f, 0.17f, 1 }, { 0.40f, 0.30f, 0.12f, 2 },
            { 1.10f, 0.42f, 0.09f, 0 } };
    private static final float[][] ICE = {
            { -.50f, 0, -.42f, -.30f, -.20f, -.52f, -.06f, -.95f, .10f, -.78f, .24f, -.46f, .42f, -.34f, .50f, 0 },
            { -.50f, 0, -.47f, -.38f, -.26f, -.44f, -.12f, -.72f, .06f, -1.02f, .17f, -.66f, .40f, -.56f, .50f, 0 },
            { -.50f, 0, -.44f, -.46f, -.10f, -.52f, .12f, -.50f, .20f, -.34f, .40f, -.26f, .46f, -.12f, .50f, 0 } };

    private void bergs(Canvas c, float t) {
        for (float[] b : BERGS) {
            float all = W * 1.5f, s = Math.min(b[2] * W * 1.9f, b[2] * h * 3.1f), x = ((b[0] * W + t * (0.6f + 1.6f * b[1])) % all + all) % all - W * 0.2f,
                    y = H + (h - H) * b[1] + h * 0.012f + (0.5f + b[1] * 1.6f) * (float) Math.sin(t * 0.8f + b[0] * 9);
            float[] q = ICE[(int) b[3]];
            c.save();
            c.translate(x, y);
            c.rotate(0.7f * (float) Math.sin(t * 0.55f + b[0] * 5));
            // Its image in the water first.
            c.save();
            c.scale(1, -0.55f);
            berg(q, s);
            p.setColor(css(ice, 0.20f));
            c.drawPath(path, p);
            c.restore();
            berg(q, s);
            p.setColor(0xFF000000);
            p.setShader(null);
            p.setColor(ice);
            c.drawPath(path, p);
            c.save();
            c.clipPath(path);
            p.setColor(iceDark);
            boolean left = sx < W / 2;
            float d = left ? 1 : -1;
            path.rewind();
            path.moveTo(q[6 + (left ? 2 : 0)] * s - d * s * 0.02f, -s * 1.1f);
            path.lineTo(d * s * 0.07f, -s * 0.55f);
            path.lineTo(-d * s * 0.02f, -s * 0.30f);
            path.lineTo(d * s * 0.12f, 2);
            path.lineTo(d * s, 2);
            path.lineTo(d * s, -s * 1.1f);
            path.close();
            c.drawPath(path, p);
            p.setColor(css(mx(A, top, 0.5f), 0.30f));
            c.drawRect(-s, -s * 0.045f, s, 1, p);
            c.restore();
            c.restore();
        }
    }

    private void berg(float[] q, float s) {
        path.rewind();
        path.moveTo(q[0] * s, q[1] * s);
        for (int i = 2; i < q.length; i += 2)
            path.lineTo(q[i] * s, q[i + 1] * s);
        path.close();
    }

    /** A few penguins on the ice; one of them always looks around. */
    private void penguins(Canvas c, float t) {
        float[][] at = { { 0.13f, 0.905f, 1f }, { 0.195f, 0.915f, 1.08f }, { 0.245f, 0.910f, 0.95f }, { 0.36f, 0.932f, 1.12f },
                { 0.215f, 0.940f, 0.62f } };
        int dark = mx(D, near(1f), 0.25f), belly = mx(ice, L, 0.35f);
        for (int i = 0; i < at.length; i++) {
            float s = h * 0.040f * at[i][2], beat = (t * 0.35f + i * 0.31f) % 1f,
                    lean = beat < 0.35f ? 5f * (float) Math.sin(beat / 0.35f * Math.PI * 4) : 0f, d = Math.sin(t * 0.4f + i * 2.2f) > 0 ? 1 : -1;
            c.save();
            c.translate(at[i][0] * W, at[i][1] * h);
            p.setColor(css(iceDark, 0.55f));
            box.set(-s * 0.40f, -s * 0.05f, s * 0.40f, s * 0.07f);
            c.drawOval(box, p);
            c.rotate(lean);
            p.setColor(dark);
            path.rewind();
            path.moveTo(0, -s);
            path.cubicTo(s * 0.20f, -s, s * 0.17f, -s * 0.76f, s * 0.24f, -s * 0.60f);
            path.cubicTo(s * 0.36f, -s * 0.30f, s * 0.24f, 0, 0, 0);
            path.cubicTo(-s * 0.24f, 0, -s * 0.36f, -s * 0.30f, -s * 0.24f, -s * 0.60f);
            path.cubicTo(-s * 0.17f, -s * 0.76f, -s * 0.20f, -s, 0, -s);
            path.close();
            c.drawPath(path, p);
            path.rewind();
            path.moveTo(d * s * 0.10f, -s * 0.90f);
            path.lineTo(d * s * 0.30f, -s * 0.845f);
            path.lineTo(d * s * 0.10f, -s * 0.80f);
            path.close();
            c.drawPath(path, p);
            p.setColor(belly);
            box.set(-s * 0.15f + d * s * 0.05f, -s * 0.66f, s * 0.15f + d * s * 0.05f, -s * 0.05f);
            c.drawOval(box, p);
            c.restore();
        }
    }

    // ── Japan ───────────────────────────────────────────────────────────────

    private void roof(Canvas c, float x, float y, float w, float s) {
        path.rewind();
        path.moveTo(x - w, y - s * 0.10f);
        path.quadTo(x - w * 0.55f, y - s * 0.12f, x - w * 0.42f, y - s);
        path.lineTo(x + w * 0.42f, y - s);
        path.quadTo(x + w * 0.55f, y - s * 0.12f, x + w, y - s * 0.10f);
        path.quadTo(x + w * 0.6f, y + s * 0.22f, x, y + s * 0.22f);
        path.quadTo(x - w * 0.6f, y + s * 0.22f, x - w, y - s * 0.10f);
        path.close();
        c.drawPath(path, p);
    }

    private void pagoda(Canvas c, float x, float y, float s) {
        int roof = near(0.80f), wall = mx(near(0.5f), A, 0.28f);
        float at = y, w = s * 0.17f, tall = s * 0.155f;
        for (int i = 0; i < 5; i++) {
            float body = w * 0.56f;
            p.setColor(wall);
            c.drawRect(x - body, at - tall, x + body, at + 1, p);
            p.setColor(css(D, 0.28f));
            c.drawRect(sx < x ? x : x - body, at - tall, sx < x ? x + body : x, at + 1, p);
            float lit = 1 - day;
            if (lit > 0.2f) {
                p.setColor(css(mx(A, L, 0.55f), lit));
                for (int j = -1; j <= 1; j++)
                    c.drawRect(x + j * body * 0.58f - body * 0.14f, at - tall * 0.52f, x + j * body * 0.58f + body * 0.14f, at - tall * 0.16f, p);
            }
            p.setColor(roof);
            roof(c, x, at - tall * 0.72f, w, tall * 0.42f);
            at -= tall;
            w *= 0.89f;
        }
        c.drawRect(x - s * 0.006f, at - s * 0.24f, x + s * 0.006f, at, p);
        for (int i = 0; i < 6; i++)
            c.drawRect(x - s * 0.018f, at - s * (0.05f + 0.025f * i), x + s * 0.018f, at - s * (0.04f + 0.025f * i), p);
    }

    private void torii(Canvas c, float x, float y, float s, int col) {
        p.setColor(col);
        for (int d = -1; d <= 1; d += 2) {
            path.rewind();
            path.moveTo(x + d * s * 0.30f, y - s * 0.88f);
            path.lineTo(x + d * s * 0.37f, y - s * 0.88f);
            path.lineTo(x + d * s * 0.42f, y);
            path.lineTo(x + d * s * 0.33f, y);
            path.close();
            c.drawPath(path, p);
        }
        c.drawRect(x - s * 0.44f, y - s * 0.72f, x + s * 0.44f, y - s * 0.65f, p);
        c.drawRect(x - s * 0.035f, y - s * 0.88f, x + s * 0.035f, y - s * 0.66f, p);
        path.rewind();
        path.moveTo(x - s * 0.62f, y - s * 1.06f);
        path.quadTo(x, y - s * 0.93f, x + s * 0.62f, y - s * 1.06f);
        path.lineTo(x + s * 0.57f, y - s * 0.90f);
        path.quadTo(x, y - s * 0.82f, x - s * 0.57f, y - s * 0.90f);
        path.close();
        c.drawPath(path, p);
    }

    private void japan(Canvas c, Canvas f) {
        Noise n = new Noise(44), m = new Noise(10), g = new Noise(35);
        // The great mountain, white above a ragged line.
        float mx0 = 0.42f;
        Line fuji = x -> {
            float a = Math.abs(x / W - mx0), rim = 0.045f;
            return a < rim ? h * (0.262f + 0.004f * n.at(x * 0.4f, 2))
                    : h * (0.262f + 0.40f * (1 - (float) Math.exp(-(a - rim) * 3.1f)) + 0.003f * n.at(x * 0.3f, 2));
        };
        int blue = near(0.16f), snow = mx(mx(hor, L, 0.80f), D, (1 - day) * 0.42f), shade = mx(snow, blue, 0.45f);
        shape(c, fuji, h * 0.26f, h * 0.62f, blue, mx(blue, hor, 0.72f));
        boolean left = sx < mx0 * W;
        for (float x = W * 0.12f; x < W * 0.74f; x += 0.8f) {
            float u = x / W - mx0, y = fuji.y(x), tip = h * (0.355f + 0.075f * m.at(x / W * 30, 3) - 0.035f + 0.02f * (float) Math.sin(x * 0.35f));
            if (y > tip)
                continue;
            p.setColor((u < 0) == left ? snow : shade);
            // Streaks follow the slope.
            path.rewind();
            path.moveTo(x - 0.5f, y);
            path.lineTo(x + 0.9f, y);
            path.lineTo(x + 0.7f + u * (tip - y) * 0.9f, tip);
            path.lineTo(x - 0.3f + u * (tip - y) * 0.9f, tip);
            path.close();
            c.drawPath(path, p);
        }
        haze(c, h * 0.585f, h * 0.13f, 0.75f);
        shape(c, x -> h * (0.63f - 0.075f * g.at(x / W * 3, 4)), h * 0.55f, h * 0.65f, near(0.24f), mx(near(0.22f), hor, 0.5f));
        haze(c, h * 0.63f, h * 0.035f, 0.5f);
        Line bank = x -> h * (0.648f - 0.075f * sm(0.52f, 0.92f, x / W) - 0.012f * g.at(x / W * 6 + 9, 3));
        pagoda(c, W * 0.80f, bank.y(W * 0.80f) + 2, h * 0.215f);
        // Round crowns of trees around it.
        Dice z = new Dice(71);
        int tree = near(0.62f), bloom = mx(mx(A, L, 0.55f), D, 0.10f + (1 - day) * 0.45f);
        shape(c, bank, h * 0.56f, h * 0.66f, tree, mx(tree, D, 0.2f));
        for (int i = 0; i < 210; i++) {
            float x = W * (0.50f + 0.53f * z.next()), y = bank.y(Math.min(W, x)) - h * 0.004f + h * 0.02f * z.next();
            if (Math.abs(x - W * 0.80f) < h * 0.022f && y < bank.y(W * 0.80f) + h * 0.004f)
                continue;
            float r = h * (0.005f + 0.007f * z.next());
            p.setColor(i % 4 == 0 ? mx(bloom, tree, 0.35f + 0.3f * z.next()) : mx(tree, hor, 0.10f * z.next()));
            c.drawCircle(x, y, r, p);
        }
        c.save();
        c.clipRect(0, H, W, h + 1);
        fill(c, 0.05f);
        c.restore();
        reflect(h - H);

        // The gate stands in the water, with its image below it.
        int red = mx(mx(A, D, 0.18f), D, (1 - day) * 0.40f);
        middle = Bitmap.createBitmap(o.width, o.height, Bitmap.Config.ARGB_8888);
        Canvas w = new Canvas(middle);
        w.scale(k, k);
        float tx = W * 0.30f, ty = h * 0.800f, ts = h * 0.150f;
        w.save();
        w.translate(0, 2 * ty);
        w.scale(1, -1);
        torii(w, tx, ty, ts, css(mx(red, D, 0.35f), 0.42f));
        w.restore();
        torii(w, tx, ty, ts, red);
        p.setColor(css(L, 0.25f));
        for (int d = -1; d <= 1; d += 2)
            w.drawRect(tx + d * ts * 0.375f - ts * 0.09f, ty - 0.4f, tx + d * ts * 0.375f + ts * 0.09f, ty + 0.5f, p);

        // A branch in bloom reaches in from above.
        branch(f, W * 1.03f, h * 0.035f, (float) Math.toRadians(168), W * 0.34f, 5.2f, 4, new Dice(8), near(1f), 0);
        branch(f, W * 1.03f, h * 0.20f, (float) Math.toRadians(192), W * 0.20f, 3.6f, 3, new Dice(21), near(1f), 0);
        branch(f, W * 1.03f, h * 0.035f, (float) Math.toRadians(168), W * 0.34f, 5.2f, 4, new Dice(8), 0, bloom);
        branch(f, W * 1.03f, h * 0.20f, (float) Math.toRadians(192), W * 0.20f, 3.6f, 3, new Dice(21), 0, bloom);
    }

    /** Once for the wood, once for the flowers over it: the other colour is 0. */
    private void branch(Canvas c, float x, float y, float a, float l, float w, int more, Dice z, int wood, int bloom) {
        int n = 6;
        for (int i = 0; i < n; i++) {
            a += (z.next() - 0.5f) * 0.42f;
            float x1 = x + (float) Math.cos(a) * l / n, y1 = y + (float) Math.sin(a) * l / n;
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeWidth(w * (1 - 0.5f * i / n));
            p.setColor(wood);
            if (wood != 0)
                c.drawLine(x, y, x1, y1, p);
            p.setStyle(Paint.Style.FILL);
            x = x1;
            y = y1;
            if (more > 0 && i > 0)
                branch(c, x, y, a + (z.next() > 0.5f ? 1 : -1) * (0.45f + 0.5f * z.next()), l * (0.34f + 0.2f * z.next()), w * 0.52f,
                        more - 1, z, wood, bloom);
            if (more < 3)
                for (int j = 0; j < 1; j++) {
                    float r = 1.4f + 1.9f * z.next(), fx = x + (z.next() - 0.5f) * 11, fy = y + (z.next() - 0.5f) * 10;
                    int col = mx(bloom, z.next() > 0.5f ? L : A, 0.25f * z.next());
                    float turn = z.next() * 6;
                    if (z.next() > (more == 0 ? 0.42f : 0.30f) || bloom == 0)
                        continue;
                    p.setColor(css(col, 0.94f));
                    for (int q = 0; q < 5; q++)
                        c.drawCircle(fx + (float) Math.cos(turn + q * 1.2566f) * r * 0.62f, fy + (float) Math.sin(turn + q * 1.2566f) * r * 0.62f,
                                r * 0.52f, p);
                    p.setColor(css(mx(A, D, 0.25f), 0.8f));
                    c.drawCircle(fx, fy, r * 0.22f, p);
                }
        }
    }

    /** Petals come loose and drift down on the wind. */
    private void petals(Canvas c, float t) {
        if (o.kind == SNOW)
            return;
        Dice q = new Dice(38);
        int bloom = mx(mx(A, L, 0.60f), D, (1 - day) * 0.35f);
        float lean = 0.35f + Math.min(50f, o.wind) * 0.035f;
        for (int i = 0; i < 38; i++) {
            float a = q.next(), b = q.next(), z = q.next(), y = (b * h * 1.1f + t * h * (0.030f + 0.035f * z)) % (h * 1.1f) - h * 0.05f,
                    x = ((a * W * 1.5f - y * lean + 9 * (float) Math.sin(t * (0.8f + z) + i)) % (W * 1.3f) + W * 1.3f) % (W * 1.3f) - W * 0.1f,
                    turn = t * (1f + z * 1.6f) + i, r = 1.5f + 1.7f * z;
            c.save();
            c.translate(x, y);
            c.rotate((float) Math.toDegrees(turn));
            c.scale(1, 0.35f + 0.65f * Math.abs((float) Math.sin(turn * 1.4f)));
            p.setColor(css(mx(bloom, A, 0.25f * b), 0.55f + 0.4f * z));
            path.rewind();
            path.moveTo(-r, 0);
            path.quadTo(0, -r, r, -r * 0.18f);
            path.lineTo(r * 0.72f, 0);
            path.lineTo(r, r * 0.18f);
            path.quadTo(0, r, -r, 0);
            path.close();
            c.drawPath(path, p);
            c.restore();
        }
    }

    /** A rowing boat tied to the jetty. */
    private void moored(Canvas c, float t) {
        float s = h * 0.085f, rough = 0.6f + Math.min(50f, o.wind) * 0.03f;
        c.save();
        c.translate(W * 0.455f, h * 0.835f + 1.1f * rough * (float) Math.sin(t * 1.2f));
        c.rotate(1.6f * rough * (float) Math.sin(t * 0.9f + 1) - 2f);
        p.setColor(css(D, 0.30f));
        box.set(-s * 0.60f, s * 0.05f, s * 0.60f, s * 0.24f);
        c.drawOval(box, p);
        p.setColor(near(1f));
        path.rewind();
        path.moveTo(-s * 0.68f, -s * 0.16f);
        path.quadTo(0, s * 0.02f, s * 0.72f, -s * 0.20f);
        path.quadTo(s * 0.55f, s * 0.17f, s * 0.36f, s * 0.17f);
        path.lineTo(-s * 0.42f, s * 0.17f);
        path.quadTo(-s * 0.60f, s * 0.12f, -s * 0.68f, -s * 0.16f);
        path.close();
        c.drawPath(path, p);
        p.setColor(css(mx(hor, L, 0.2f), 0.18f + 0.30f * day));
        path.rewind();
        path.moveTo(-s * 0.68f, -s * 0.16f);
        path.quadTo(0, s * 0.02f, s * 0.72f, -s * 0.20f);
        path.quadTo(0, s * 0.10f, -s * 0.66f, -s * 0.10f);
        path.close();
        c.drawPath(path, p);
        p.setStyle(Paint.Style.STROKE);
        p.setColor(near(1f));
        p.setStrokeWidth(1.5f);
        c.drawLine(-s * 0.05f, -s * 0.06f, -s * 0.62f, s * 0.20f, p);
        p.setStyle(Paint.Style.FILL);
        c.restore();
    }

    // ── What moves ──────────────────────────────────────────────────────────

    private Shader ray;
    private float[] fall, star;
    private Bitmap flake;

    private void makeWeather() {
        Dice q = new Dice(99);
        int n = o.kind == SNOW ? Math.round(210 * o.force) : wet ? Math.round(240 * o.force) : 0;
        fall = new float[n * 3];
        for (int i = 0; i < fall.length; i++)
            fall[i] = q.next();
        if (o.kind == SNOW) {
            flake = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888);
            p.setColor(0xFF000000);
            p.setShader(new RadialGradient(16, 16, 16, new int[] { css(mx(L, 0xFFFFFFFF, 0.5f), 0.92f), css(L, 0.7f),
                    css(L, 0) }, new float[] { 0f, 0.5f, 1f }, Shader.TileMode.CLAMP));
            new Canvas(flake).drawCircle(16, 16, 16, p);
            p.setShader(null);
        }
        if (o.kind == FOG || o.place != CITY && o.place != SEA) {
            // A soft bank that drifts through the valley.
            mist = Bitmap.createBitmap(256, 96, Bitmap.Config.ARGB_8888);
            Canvas m = new Canvas(mist);
            Dice z = new Dice(12);
            int col = mx(hor, L, 0.12f * day);
            for (int i = 0; i < 26; i++) {
                float u = z.next() * 2 - 1, r = 26 + 20 * z.next();
                p.setColor(0xFF000000);
                p.setShader(new RadialGradient(0, 0, r, new int[] { css(col, 0.30f), css(col, 0.12f), css(col, 0) },
                        new float[] { 0f, 0.5f, 1f }, Shader.TileMode.CLAMP));
                m.save();
                m.translate(128 + u * 82, 50 + (z.next() - 0.5f) * 22 * (1 - u * u));
                m.scale(1, 0.62f);
                m.drawCircle(0, 0, r, p);
                m.restore();
            }
            p.setShader(null);
        }
        if (o.place == VOLCANO)
            makePuff(mx(mx(hor, D, 0.42f), top, 0.25f));
        else if (o.place == HILLS || o.place == LAKE || o.place == BEACH)
            makePuff(mx(hor, L, 0.45f));
        makeHeaven();
        if (up && !grey && o.orb != ECLIPSE && o.orb != NONE)
            ray = new RadialGradient(0, 0, W * 0.62f, css(mx(A, L, 0.7f), 0.17f), css(mx(A, L, 0.7f), 0),
                    Shader.TileMode.CLAMP);
        Dice r = new Dice(5);
        star = new float[day < 0.5f && !grey ? o.heaven == MILKY || o.heaven == NEBULA ? 720 : 330 : 0];
        for (int i = 0; i < star.length; i++)
            star[i] = r.next();
    }

    /** Frames a second that this weather needs. */
    int pace() {
        return wet || o.kind == SNOW ? 40 : 30;
    }

    // ── A sky of one's own ──────────────────────────────────────────────────

    private Bitmap veil; // Milky Way or nebula, half the size
    private Shader bow, corona, ball, tail;
    private float ox, oy, or; // the chosen star

    private void soft(Canvas c, float x, float y, float r, int col, float a) {
        p.setColor(0xFF000000);
        p.setShader(new RadialGradient(x, y, Math.max(1f, r), new int[] { css(col, a), css(col, a * 0.4f), css(col, 0) },
                new float[] { 0f, 0.5f, 1f }, Shader.TileMode.CLAMP));
        c.drawCircle(x, y, r, p);
        p.setShader(null);
    }

    private void makeHeaven() {
        if (o.heaven == AURORA && curtain == null)
            makeCurtain();
        Dice z = new Dice(o.heaven == MILKY ? 51 : 77);
        if (o.heaven == MILKY || o.heaven == NEBULA) {
            float s = Math.min(k, 1.5f);
            veil = Bitmap.createBitmap(Math.max(1, Math.round(W * s)), Math.max(1, Math.round(H * s)), Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(veil);
            c.scale(s, s);
            int warm = mx(A, L, 0.35f), cold = mx(mx(A, top, 0.35f), L, 0.45f);
            if (o.heaven == MILKY) {
                // A band from the lower left to the upper right, with dark dust in it.
                c.translate(W * 0.5f, H * 0.46f);
                c.rotate((float) -Math.toDegrees(Math.atan2(H * 0.9f, W)));
                float len = (float) Math.hypot(W, H) * 0.62f, wide = H * 0.13f;
                for (int i = 0; i < 90; i++) {
                    float u = z.next() * 2 - 1, v = (z.next() + z.next() + z.next()) / 1.5f - 1;
                    soft(c, u * len, v * wide, wide * (0.35f + 0.65f * z.next()), i % 3 == 0 ? warm : cold,
                            0.10f + 0.10f * (1 - Math.abs(u)));
                }
                for (int i = 0; i < 26; i++) {
                    float u = z.next() * 2 - 1;
                    soft(c, u * len, (float) Math.sin(u * 5) * wide * 0.16f + (z.next() - 0.5f) * wide * 0.35f,
                            wide * (0.12f + 0.25f * z.next()), top, 0.42f);
                }
                for (int i = 0; i < 1500; i++) {
                    float u = z.next() * 2 - 1, v = (z.next() + z.next() + z.next() + z.next()) / 2f - 1;
                    p.setColor(css(i % 9 == 0 ? warm : L, 0.25f + 0.65f * z.next()));
                    c.drawCircle(u * len, v * wide * 1.7f, 0.25f + 0.55f * z.next() * z.next(), p);
                }
            } else {
                int[] col = { A, mx(A, 0xFF6A7BFF, 0.55f), mx(A, 0xFFFF6FA8, 0.5f), cold };
                Noise n = new Noise(19), m = new Noise(83);
                for (int i = 0; i < 230; i++) {
                    float x = W * (z.next() * 1.1f - 0.05f), y = H * (0.02f + 0.80f * z.next()),
                            d = n.at(x / W * 4 + 3, 4) * 0.55f + m.at(y / H * 4 + x / W * 2, 4) * 0.55f;
                    float a = sm(0.44f, 0.72f, d);
                    if (a > 0.03f)
                        soft(c, x, y, W * (0.04f + 0.10f * z.next()), col[Math.min(3, (int) (m.at(x / W * 3 + y / H * 2, 3) * 4.4f))],
                                a * 0.26f);
                }
                for (int i = 0; i < 9; i++) {
                    float x = W * z.next(), y = H * 0.75f * z.next();
                    soft(c, x, y, 5f + 5f * z.next(), L, 0.55f);
                    p.setColor(L);
                    c.drawCircle(x, y, 0.9f, p);
                }
            }
        } else if (o.heaven == RAINBOW) {
            int[] hue = { 0xFFE5484D, 0xFFF2883A, 0xFFF5D044, 0xFF56B870, 0xFF3F9BE0, 0xFF5D62C9, 0xFF9A5BC0 };
            float r1 = W * 0.60f, band = W * 0.085f;
            int[] col = new int[11];
            float[] at = new float[11];
            float a = (0.20f + 0.32f * day) * (o.kind == FOG ? 0.6f : 1f);
            for (int i = 0; i < 7; i++) {
                col[8 - i] = css(mx(hue[i], L, 0.12f), a);
                at[8 - i] = (r1 - band * (0.12f + 0.76f * i / 6f)) / r1;
            }
            col[1] = css(hue[6], 0);
            col[0] = css(L, 0);
            at[0] = 0f;
            at[1] = (r1 - band) / r1;
            col[9] = css(hue[0], 0);
            at[9] = (r1 - 0.01f * band) / r1;
            col[10] = css(hue[0], 0);
            at[10] = 1f;
            bow = new RadialGradient(W * 0.54f, H * 1.04f, r1, col, at, Shader.TileMode.CLAMP);
        }
        // By day the sun stays where it is and the chosen star stands on the other side.
        or = W * (o.orb == GIANT ? 0.20f : o.orb == RINGED ? 0.088f : o.orb == ECLIPSE ? 0.075f : 0.058f);
        boolean own = o.orb == GIANT || o.orb == RINGED || up && (o.orb == FULL || o.orb == CRESCENT || o.orb == TWO)
                || o.orb == COMET;
        ox = !own ? sx : up && sx < W / 2 ? W * 0.71f : W * 0.29f;
        oy = !own ? Math.min(sy, H * 0.62f) : o.orb == GIANT ? H * 0.50f : H * 0.36f;
        if (o.orb == RINGED || o.orb == GIANT || o.orb == TWO)
            ball = new RadialGradient(-0.45f, -0.5f, 1.65f, new int[] { css(L, 0.30f), css(D, 0f), css(D, 0.40f), css(D, 0.88f) },
                    new float[] { 0f, 0.38f, 0.66f, 1f }, Shader.TileMode.CLAMP);
        if (o.orb == ECLIPSE)
            corona = new RadialGradient(0, 0, or * 4.2f, new int[] { css(mx(L, A, 0.12f), 0.95f), css(mx(L, A, 0.12f), 0.95f),
                    css(mx(A, L, 0.45f), 0.34f), css(A, 0.10f), css(A, 0) }, new float[] { 0f, 0.235f, 0.36f, 0.62f, 1f },
                    Shader.TileMode.CLAMP);
        if (o.orb == COMET)
            tail = new LinearGradient(0, 0, W * 0.48f, 0, css(mx(L, A, 0.25f), 0.62f), css(A, 0), Shader.TileMode.CLAMP);
    }

    private void heaven(Canvas c, float t) {
        float veiled = grey ? 0.40f : 1f;
        if (veil != null) {
            pic.setAlpha(Math.round(255 * veiled * Math.max(o.heaven == NEBULA ? 0.55f : 0.40f, 1 - day * 1.3f)
                    * (0.92f + 0.08f * (float) Math.sin(t * 0.35f))));
            box.set(0, 0, W, H);
            c.drawBitmap(veil, null, box, pic);
            pic.setAlpha(255);
        }
        if (bow != null) {
            p.setColor(css(0, 0.88f + 0.12f * (float) Math.sin(t * 0.4f)));
            p.setShader(bow);
            c.drawCircle(W * 0.54f, H * 1.04f, W * 0.60f, p);
            p.setShader(null);
        }
        if (o.heaven == METEORS)
            for (int i = 0; i < 7; i++) {
                float w = 2.6f + 0.55f * i, f = (t + i * 1.37f) % w / 1.1f;
                if (f >= 1f)
                    continue;
                Dice q = new Dice(900 + i * 131 + (int) ((t + i * 1.37f) / w) * 17);
                float x = W * (1.15f - 0.95f * q.next()) - f * W * 0.42f, y = H * (-0.05f + 0.45f * q.next()) + f * H * 0.36f,
                        big = 0.7f + 0.9f * q.next(), a = veiled * (float) Math.sin(Math.PI * f) * (0.95f - 0.25f * day);
                p.setStrokeCap(Paint.Cap.ROUND);
                for (int n = 0; n < 12; n++) {
                    p.setColor(css(n < 3 ? L : mx(L, A, 0.45f), (1 - n / 12f) * a));
                    p.setStrokeWidth((1.7f - n * 0.12f) * big);
                    c.drawLine(x + n * 6f * big, y - n * 3.4f * big, x + (n + 1) * 6f * big, y - (n + 1) * 3.4f * big, p);
                }
            }
    }

    private void orb(Canvas c, float t) {
        if (o.orb == 0) {
            body(c);
            return;
        }
        if (up && o.orb != ECLIPSE && o.orb != NONE)
            body(c);
        float seen = (grey ? 0.55f : 1f) * (up ? 0.86f : 1f);
        switch (o.orb) {
            case FULL:
                moon(c, ox, oy, or, 0.5f, seen);
                break;
            case CRESCENT:
                moon(c, ox, oy, or, 0.13f, seen);
                break;
            case TWO:
                moon(c, ox, oy, or * 1.25f, 0.32f, seen);
                globe(c, ox + W * 0.21f, oy - H * 0.13f + 2f * (float) Math.sin(t * 0.12f), or * 0.62f, t, seen);
                break;
            case GIANT:
                globe(c, ox, oy, or, t, seen);
                break;
            case RINGED:
                c.save();
                c.translate(ox, oy);
                c.rotate(-19f);
                rings(c, true, seen);
                globe(c, 0, 0, or, t, seen);
                rings(c, false, seen);
                c.restore();
                break;
            case ECLIPSE:
                c.save();
                c.translate(ox, oy);
                float beat = 1f + 0.035f * (float) Math.sin(t * 0.7f);
                c.scale(beat, beat);
                p.setColor(css(0, seen));
                p.setShader(corona);
                c.drawCircle(0, 0, or * 4.2f, p);
                for (int i = 0; i < 14; i++) {
                    double a = i * 0.4488 + 0.25 * Math.sin(i * 7.1) + t * 0.012, w = 0.10 + 0.05 * Math.sin(i * 3.3);
                    float l = or * (2.0f + 0.9f * (float) Math.sin(i * 5.7f + t * 0.3f));
                    path.rewind();
                    path.moveTo((float) Math.cos(a - w) * or, (float) Math.sin(a - w) * or);
                    path.lineTo((float) Math.cos(a) * l, (float) Math.sin(a) * l);
                    path.lineTo((float) Math.cos(a + w) * or, (float) Math.sin(a + w) * or);
                    path.close();
                    c.drawPath(path, p);
                }
                p.setShader(null);
                c.restore();
                p.setColor(mx(D, 0xFF000000, 0.55f));
                c.drawCircle(ox, oy, or, p);
                p.setColor(css(L, 0.95f * seen));
                c.drawCircle(ox + or * 0.72f, oy - or * 0.70f, or * 0.12f, p);
                p.setColor(css(L, 0.25f * seen));
                c.drawCircle(ox + or * 0.72f, oy - or * 0.70f, or * 0.30f, p);
                break;
            case COMET:
                c.save();
                c.translate(ox + 5f * (float) Math.sin(t * 0.05f), oy + 3f * (float) Math.sin(t * 0.07f));
                c.rotate(-28f);
                p.setColor(css(0, seen));
                p.setShader(tail);
                for (int i = 0; i < 3; i++) {
                    float w = or * (0.75f - 0.2f * i), bend = or * (0.5f * i - 0.4f + 0.12f * (float) Math.sin(t * 0.5f + i));
                    path.rewind();
                    path.moveTo(0, -or * 0.10f);
                    path.quadTo(W * 0.20f, -w * 0.5f + bend * 0.3f, W * 0.48f, -w + bend);
                    path.lineTo(W * 0.48f, w * 0.6f + bend);
                    path.quadTo(W * 0.20f, w * 0.35f + bend * 0.3f, 0, or * 0.10f);
                    path.close();
                    c.drawPath(path, p);
                }
                p.setShader(null);
                for (int i = 0; i < 6; i++) {
                    p.setColor(css(mx(L, A, 0.15f), 0.13f * seen));
                    c.drawCircle(0, 0, or * (0.62f - 0.09f * i), p);
                }
                p.setColor(css(mx(L, 0xFFFFFFFF, 0.5f), seen));
                c.drawCircle(0, 0, or * 0.15f, p);
                c.restore();
                break;
            default:
        }
    }

    private void rings(Canvas c, boolean behind, float seen) {
        float[] at = { 1.42f, 1.62f, 1.80f, 2.04f, 2.18f }, w = { 0.10f, 0.17f, 0.08f, 0.13f, 0.03f },
                a = { 0.45f, 0.85f, 0.55f, 0.75f, 0.5f };
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.BUTT);
        for (int i = 0; i < at.length; i++) {
            c.save();
            c.scale(1, 0.27f);
            box.set(-at[i] * or, -at[i] * or, at[i] * or, at[i] * or);
            p.setStrokeWidth(w[i] * or);
            p.setColor(css(mx(mx(A, L, 0.62f), hor, 0.12f * i), a[i] * seen * (behind ? 0.75f : 1f)));
            c.drawArc(box, behind ? 180 : 0, 180, false, p);
            c.restore();
        }
        p.setStyle(Paint.Style.FILL);
    }

    /** A planet with bands of cloud, lit from the upper left. */
    private void globe(Canvas c, float x, float y, float r, float t, float seen) {
        int base = mx(A, L, 0.42f), dark = mx(A, D, 0.30f);
        c.save();
        c.translate(x, y);
        c.scale(r, r);
        path.rewind();
        path.addCircle(0, 0, 1, Path.Direction.CW);
        c.clipPath(path);
        p.setColor(mx(hor, base, 0.55f + 0.45f * seen));
        c.drawCircle(0, 0, 1.05f, p);
        c.rotate(-12f);
        for (int i = 0; i < 9; i++) {
            float at = -0.86f + i * 0.215f, tall = 0.045f + 0.045f * (float) Math.abs(Math.sin(i * 2.7f)),
                    m = 0.02f * (float) Math.sin(t * 0.10f + i * 1.3f);
            p.setColor(css(i % 3 == 1 ? L : dark, i % 3 == 1 ? 0.28f : 0.20f + 0.14f * (i % 2)));
            path.rewind();
            path.moveTo(-1.1f, at + m);
            path.cubicTo(-0.4f, at + tall + m, 0.4f, at - tall * 0.4f - m, 1.1f, at + m);
            path.lineTo(1.1f, at + tall * 2 + m);
            path.cubicTo(0.4f, at + tall * 1.5f, -0.4f, at + tall * 3 - m, -1.1f, at + tall * 2);
            path.close();
            c.drawPath(path, p);
        }
        float spot = (t * 0.02f + 0.35f) % 1f * 3f - 1.5f;
        p.setColor(css(dark, 0.42f));
        box.set(spot - 0.20f, 0.24f, spot + 0.20f, 0.42f);
        c.drawOval(box, p);
        c.rotate(12f);
        p.setColor(0xFF000000);
        p.setShader(ball);
        c.drawCircle(0, 0, 1.05f, p);
        p.setShader(null);
        c.restore();
    }

    private void moon(Canvas c, float x, float y, float r, float phase, float seen) {
        p.setColor(css(mx(mid, L, 0.07f), up ? 0.25f : seen));
        c.drawCircle(x, y, r, p);
        for (int i = 0; i < 5 && !up; i++) {
            p.setColor(css(L, 0.035f * seen));
            c.drawCircle(x, y, r * (1.25f + 0.28f * i), p);
        }
        lit(path, x, y, r, phase);
        p.setColor(css(L, seen));
        c.drawPath(path, p);
        c.save();
        c.clipPath(path);
        Dice s = new Dice(9);
        for (int i = 0; i < 9; i++) {
            p.setColor(css(D, 0.10f + 0.08f * s.next()));
            float cx = x + (s.next() - 0.5f) * r * 1.6f, cy = y + (s.next() - 0.5f) * r * 1.6f;
            c.drawCircle(cx, cy, r * (0.12f + 0.25f * s.next()), p);
        }
        c.restore();
    }

    private void body(Canvas c) {
        if (grey)
            return; // only its light comes through
        float seen = 1f;
        if (up) {
            p.setColor(css(mx(mx(L, 0xFFFFFFFF, 0.55f), A, 0.10f + 0.12f * gold), seen));
            c.drawCircle(sx, sy, R, p);
            return;
        }
        int behind = mx(mid, L, 0.07f);
        p.setColor(css(behind, seen));
        c.drawCircle(sx, sy, R, p);
        lit(path, sx, sy, R, o.moon);
        p.setColor(css(L, seen));
        c.drawPath(path, p);
        c.save();
        c.clipPath(path);
        Dice s = new Dice(9);
        for (int i = 0; i < 9; i++) {
            p.setColor(css(D, 0.10f + 0.08f * s.next()));
            float x = sx + (s.next() - 0.5f) * R * 1.6f, y = sy + (s.next() - 0.5f) * R * 1.6f;
            c.drawCircle(x, y, R * (0.12f + 0.25f * s.next()), p);
        }
        c.restore();
    }

    private final Matrix place = new Matrix();

    /** @param t seconds */
    void draw(Canvas c, float t) {
        c.save();
        c.scale(k, k);
        p.setColor(0xFF000000);
        p.setShader(sky);
        c.drawRect(0, 0, W, h + 1, p);
        p.setShader(null);
        for (int i = 0; i + 2 < star.length; i += 3) {
            p.setColor(css(L, (1 - day * 2) * (0.25f + 0.6f * star[i + 2]) * (0.62f + 0.38f
                    * (float) Math.sin(t * (1.2f + star[i + 2] * 1.6f) + i))));
            c.drawCircle(star[i] * W, star[i + 1] * H * 0.8f, 0.4f + star[i + 2] * 0.8f, p);
        }
        p.setColor(0xFF000000);
        p.setShader(glow);
        c.drawRect(0, 0, W, h, p);
        p.setShader(null);
        heaven(c, t);
        shootingStar(c, t);
        rays(c, t);
        orb(c, t);
        plane(c, t);
        float drift = 6f + Math.min(60f, o.wind) * 0.42f;
        for (int i = 0; i < clouds.length; i++) {
            float s = cloudAt[i][2] * W, x = ((cloudAt[i][0] * W + t * drift * (0.65f + 0.4f * (i % 3))) % (W * 1.9f))
                    - W * 0.45f, y = cloudAt[i][1] * h + 2.5f * (float) Math.sin(t * 0.35f + i);
            float swell = 1f + 0.06f * (float) Math.sin(t * 0.28f + i * 1.9f);
            place.setScale(2.8f * s * swell / clouds[i].getWidth(), 1.1f * s / swell / clouds[i].getHeight());
            place.postTranslate(x - 1.4f * s, y - 0.6f * s);
            c.drawBitmap(clouds[i], place, pic);
        }
        if (curtain != null)
            aurora(c, t);
        birds(c, t);
        if (o.place == BEACH)
            gulls(c, t);
        // The eye moves a little from side to side: what is near moves more.
        float look = (float) Math.sin(t * 0.21f);
        c.save();
        c.scale(1.05f, 1.05f, W / 2, h);
        c.translate(look * W * 0.007f, 0);
        place.setScale(1 / k, 1 / k);
        c.drawBitmap(land, place, pic);
        if (o.place == SEA || o.place == BEACH) {
            sparkle(c, t);
            swell(c, t);
            boat(c, t);
        } else if (o.place == CITY)
            street(c, t);
        else if (o.place == DESERT)
            caravan(c, t);
        else if (o.place == HILLS) {
            smoke(c, t, homeX, homeY, h * 0.10f, 0.45f, 9);
            banks(c, t, 0.72f, o.kind == FOG ? 0.9f : 0.35f, 0);
        } else if (o.place == LAKE) {
            mirror(c, t);
            sparkle(c, t);
            smoke(c, t, homeX, homeY, h * 0.09f, 0.45f, 9);
            banks(c, t, 0.565f, o.kind == FOG ? 0.9f : 0.5f, 0);
        } else if (o.place == VOLCANO) {
            eruption(c, t);
            banks(c, t, 0.76f, o.kind == FOG ? 0.9f : 0.5f, 0);
        } else if (o.place == ARCTIC) {
            sparkle(c, t);
            swell(c, t);
            bergs(c, t);
        } else if (o.place == JAPAN) {
            mirror(c, t);
            sparkle(c, t);
            banks(c, t, 0.60f, o.kind == FOG ? 0.9f : 0.45f, 0);
        } else
            banks(c, t, o.place == MOUNTAIN ? 0.75f : 0.70f, o.kind == FOG ? 0.9f : 0.5f, 0);
        c.restore();
        c.save();
        c.scale(1.05f, 1.05f, W / 2, h);
        c.translate(look * W * 0.013f, 0);
        if (o.place == LAKE)
            moored(c, t);
        if (o.place == FOREST)
            sway(c, middle, t, 0.7f, 1.7f);
        else if (middle != null) {
            place.setScale(1 / k, 1 / k);
            c.drawBitmap(middle, place, pic);
        }
        if (o.place == BEACH) {
            surf(c, t);
            resting(c, t);
            fire(c, t);
        }
        if (o.place == FOREST)
            banks(c, t, 0.86f, o.kind == FOG ? 0.8f : 0.4f, 3);
        c.restore();
        c.save();
        c.scale(1.05f, 1.05f, W / 2, h);
        c.translate(look * W * 0.021f, 0);
        if (o.place == SEA) {
            place.setScale(1 / k, 1 / k);
            c.drawBitmap(front, place, pic);
            foam(c, t);
        } else if (o.place == ARCTIC) {
            place.setScale(1 / k, 1 / k);
            c.drawBitmap(front, place, pic);
            penguins(c, t);
        } else
            sway(c, front, t, o.place == MOUNTAIN ? 1.8f : o.place == CITY || o.place == VOLCANO ? 1.5f
                    : o.place == HILLS ? 2.2f : o.place == LAKE ? 1.6f : o.place == JAPAN ? 0.5f : 1.1f, 0f);
        if (o.place == FOREST || o.place == MOUNTAIN || o.place == HILLS)
            motes(c, t);
        else if (o.place == DESERT)
            sand(c, t);
        else if (o.place == JAPAN)
            petals(c, t);
        if (o.place == SEA && day < 0.75f) {
            c.save();
            c.translate(lampX, lampY);
            c.rotate((float) Math.toDegrees(Math.sin(t * 0.75f) * 0.62f - 0.12f));
            p.setColor(0xFF000000);
            p.setShader(beam);
            path.rewind();
            path.moveTo(0, -1);
            path.lineTo(W * 0.8f, -h * 0.045f);
            path.lineTo(W * 0.8f, h * 0.045f);
            path.lineTo(0, 1);
            path.close();
            c.drawPath(path, p);
            p.setShader(null);
            c.restore();
        }
        c.restore();
        if (o.kind == FOG) {
            for (int i = 0; i < 4; i++)
                haze(c, h * (0.48f + 0.14f * i) + (float) Math.sin(t * 0.3f + i) * 7, h * 0.12f, 0.42f);
            banks(c, t * 1.3f, 0.52f, 1f, 1);
            banks(c, t * 1.8f, 0.72f, 1f, 2);
        }
        if (wet)
            rain(c, t);
        else if (o.kind == SNOW)
            snow(c, t);
        c.restore();
    }

    // ── Beach ───────────────────────────────────────────────────────────────

    private int sand, wetSand;
    private float fireX, fireY, fireS;
    private Shader ember;

    /** Where the dry sand begins. */
    private float shore(float x) {
        float u = x / W;
        return h * (0.775f + 0.030f * (float) Math.sin(u * 3.1f + 0.4f) - 0.045f * u);
    }

    private void beach(Canvas c, Canvas f) {
        Noise n = new Noise(41), m = new Noise(17);
        // A headland on one side, an island on the other.
        shape(c, x -> {
            float u = x / W;
            return H - h * 0.085f * sm(0.34f, 0.0f, u) * (0.7f + 0.6f * n.at(u * 9, 5))
                    - h * 0.030f * sm(0.16f, 0f, Math.abs(u - 0.70f)) * (0.7f + 0.6f * n.at(u * 14, 4));
        }, H - h * 0.10f, H, near(0.16f), mx(near(0.14f), hor, 0.45f));
        haze(c, H, h * 0.03f, 0.45f);
        fill(c, 0.05f);
        Dice z = new Dice(14);
        for (int i = 0; i < 420; i++)
            wave(c, z, 0f, i);

        sand = mx(mx(mx(hor, L, 0.30f), A, 0.24f), D, 0.10f + (1 - day) * 0.62f);
        wetSand = mx(sand, D, 0.30f);
        middle = Bitmap.createBitmap(o.width, o.height, Bitmap.Config.ARGB_8888);
        Canvas g = new Canvas(middle);
        g.scale(k, k);
        shape(g, this::shore, h * 0.76f, h * 0.82f, mx(wetSand, water, 0.35f), wetSand);
        shape(g, x -> shore(x) + h * 0.040f, h * 0.80f, h, sand, mx(sand, D, 0.34f));
        // Wind marks, grains, footprints that lead to the fire.
        p.setStyle(Paint.Style.STROKE);
        for (int i = 0; i < 34; i++) {
            float q = (float) Math.pow(z.next(), 0.8), y = h * (0.835f + 0.165f * q), x = z.next() * W * 1.1f - W * 0.1f,
                    l = W * (0.08f + 0.22f * z.next());
            p.setStrokeWidth(0.5f + 1.1f * q);
            p.setColor(css(i % 3 == 0 ? L : D, i % 3 == 0 ? 0.05f + 0.13f * day : 0.13f));
            path.rewind();
            path.moveTo(x, y);
            path.cubicTo(x + l * 0.3f, y - 2.2f, x + l * 0.6f, y + 2.2f, x + l, y - 0.6f);
            g.drawPath(path, p);
        }
        p.setStyle(Paint.Style.FILL);
        for (int i = 0; i < 260; i++) {
            float q = z.next(), y = h * (0.835f + 0.165f * q);
            p.setColor(css(z.next() > 0.5f ? L : D, 0.16f));
            g.drawCircle(z.next() * W, y, 0.3f + 0.6f * q, p);
        }
        fireS = Math.min(h * 0.17f, W * 0.20f);
        fireX = W * 0.46f;
        fireY = Math.min(h * 0.925f, h - fireS * 0.22f);
        for (int i = 0; i < 9; i++) {
            float q = i / 8f, x = fireX + W * 0.10f + W * 0.30f * (1 - q), y = fireY + h * 0.03f - h * 0.075f * (1 - q), v = 1.2f + 1.7f * q;
            p.setColor(css(D, 0.20f));
            box.set(x - v * 1.5f, y - v * 0.55f + (i % 2) * v * 1.6f, x + v * 1.5f, y + v * 0.55f + (i % 2) * v * 1.6f);
            g.drawOval(box, p);
        }
        // Stones in a ring and a log to sit on.
        int dark = near(0.95f);
        float s = fireS;
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setColor(mx(dark, sand, 0.26f));
        p.setStrokeWidth(s * 0.15f);
        g.drawLine(fireX - s * 1.75f, fireY + s * 0.02f, fireX - s * 0.88f, fireY + s * 0.10f, p);
        p.setStyle(Paint.Style.FILL);
        p.setColor(mx(sand, dark, 0.45f));
        g.drawCircle(fireX - s * 0.88f, fireY + s * 0.10f, s * 0.062f, p);
        p.setColor(css(D, 0.30f));
        box.set(fireX - s * 0.62f, fireY - s * 0.05f, fireX + s * 0.62f, fireY + s * 0.17f);
        g.drawOval(box, p);
        for (int i = 0; i < 12; i++) {
            double a = i * Math.PI / 6 + 0.2;
            float x = fireX + (float) Math.cos(a) * s * 0.52f, y = fireY + s * 0.05f + (float) Math.sin(a) * s * 0.10f, v = s * (0.060f + 0.022f * z.next());
            p.setColor(mx(dark, sand, 0.10f + 0.22f * z.next()));
            box.set(x - v * 1.2f, y - v * 0.85f, x + v * 1.2f, y + v * 0.75f);
            g.drawOval(box, p);
        }
        ember = new RadialGradient(0, 0, 1, new int[] { css(mx(A, L, 0.35f), 0.80f), css(A, 0.30f), css(A, 0) },
                new float[] { 0f, 0.36f, 1f }, Shader.TileMode.CLAMP);

        float tall = Math.min(h * 0.66f, W * 0.95f);
        palm(f, W * 0.04f, h * 1.01f, tall, 4, 1f, 0.17f);
        palm(f, W * -0.02f, h * 1.01f, tall * 0.70f, 9, 1f, 0.30f);
        palm(f, W * 0.99f, h * 1.01f, tall * 0.84f, 14, 1f, -0.18f);
    }

    /** The last of each wave runs up the sand and slips back. */
    private void surf(Canvas c, float t) {
        int white = mx(mx(L, 0xFFFFFFFF, 0.4f * day), D, (1 - day) * 0.30f);
        float rough = 0.8f + Math.min(50f, o.wind) * 0.012f;
        for (int j = 0; j < 2; j++) {
            float beat = t * 0.55f + j * 3.1f, run = 0.5f + 0.5f * (float) Math.sin(beat), back = (float) Math.cos(beat) > 0 ? 1f : 0.55f;
            path.rewind();
            path.moveTo(-4, shore(0) - h * 0.012f);
            for (int i = 0; i <= 44; i++) {
                float x = W * i / 44f * 1.02f - 2;
                path.lineTo(x, foot(x, t, run, j, rough));
            }
            path.lineTo(W + 4, shore(W) - h * 0.012f);
            path.close();
            int film = mx(water, L, 0.18f + 0.20f * day);
            p.setColor(0xFF000000);
            p.setShader(new LinearGradient(0, h * 0.745f, 0, h * 0.815f, css(film, 0), css(film, 0.46f), Shader.TileMode.CLAMP));
            c.drawPath(path, p);
            p.setShader(null);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeCap(Paint.Cap.ROUND);
            path.rewind();
            for (int i = 0; i <= 88; i++) {
                float x = W * i / 88f * 1.02f - 2, y = foot(x, t, run, j, rough);
                if (i == 0)
                    path.moveTo(x, y);
                else
                    path.lineTo(x, y);
            }
            p.setColor(css(white, 0.85f * back));
            p.setStrokeWidth(1.2f + h * 0.0035f);
            c.drawPath(path, p);
            c.save();
            c.translate(0, -h * 0.010f - 1.5f);
            p.setColor(css(white, 0.34f * back));
            p.setStrokeWidth(0.9f);
            c.drawPath(path, p);
            c.restore();
            p.setStyle(Paint.Style.FILL);
            Dice q = new Dice(70 + j);
            for (int i = 0; i < 46; i++) {
                float x = q.next() * W, y = foot(x, t, run, j, rough) - h * 0.020f * q.next();
                p.setColor(css(white, 0.55f * back * q.next()));
                c.drawCircle(x, y, 0.5f + 1.0f * q.next(), p);
            }
        }
    }

    private float foot(float x, float t, float run, int j, float rough) {
        float u = x / W;
        return shore(x) + h * rough * (0.044f * run - 0.010f + 0.007f * (float) Math.sin(u * 9 + j * 2 + t * 0.21f)
                + 0.004f * (float) Math.sin(u * 23 - t * 0.33f + j));
    }

    private void fire(Canvas c, float t) {
        float s = fireS * (wet ? 0.72f : 1f), x = fireX, y = fireY + fireS * 0.04f,
                beat = 0.86f + 0.09f * (float) Math.sin(t * 9.1f) + 0.05f * (float) Math.sin(t * 14.7f + 1);
        float wind = 0.05f + Math.min(50f, o.wind) * 0.006f;
        smoke(c, t * 1.6f, x + s * wind, y - s * 0.95f, h * 0.24f, wet ? 0.50f : 0.26f, 9);
        // Its light on the sand and in the air, strong in the dark.
        c.save();
        c.translate(x, y);
        c.scale(s * 3.3f * beat, s * 0.95f * beat);
        p.setColor(css(0, 0.28f + 0.62f * (1 - day)));
        p.setShader(ember);
        c.drawCircle(0, 0, 1, p);
        c.restore();
        c.save();
        c.translate(x, y - s * 0.45f);
        c.scale(s * 2.0f * beat, s * 1.7f * beat);
        p.setColor(css(0, 0.16f + 0.44f * (1 - day)));
        c.drawCircle(0, 0, 1, p);
        p.setShader(null);
        c.restore();
        int out = mx(A, 0xFFFF5A1E, 0.30f), mid = mx(A, 0xFFFFD070, 0.55f), in = mx(0xFFFFF4D0, L, 0.2f);
        for (int layer = 0; layer < 3; layer++) {
            float size = layer == 0 ? 1f : layer == 1 ? 0.70f : 0.42f;
            p.setColor(css(layer == 0 ? out : layer == 1 ? mid : in, layer == 0 ? 0.92f : 0.95f));
            path.rewind();
            for (int i = 0; i < 5; i++) {
                float at = (i - 2) / 2f, tall = s * size * (1.0f - 0.50f * at * at) * (0.80f + 0.16f * (float) Math.sin(t * (6.3f + i) + i * 2.1f)
                        + 0.10f * (float) Math.sin(t * 11.3f + i * 4.7f)), w = s * size * 0.20f, fx = x + at * s * 0.30f * size,
                        tip = fx - at * s * 0.13f * size + tall * wind + s * 0.07f * size * (float) Math.sin(t * 5.1f + i * 1.7f);
                path.moveTo(fx - w, y - s * 0.05f);
                path.cubicTo(fx - w * 1.35f, y - tall * 0.42f, tip - w * 0.10f, y - tall * 0.58f, tip, y - tall);
                path.cubicTo(tip + w * 0.35f, y - tall * 0.62f, fx + w * 1.45f, y - tall * 0.40f, fx + w, y - s * 0.05f);
                path.quadTo(fx, y + s * 0.05f, fx - w, y - s * 0.05f);
                path.close();
            }
            c.drawPath(path, p);
        }
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeWidth(fireS * 0.030f);
        p.setColor(css(mx(A, L, 0.3f), 0.45f * (1 - day) * beat));
        c.drawLine(fireX - fireS * 1.70f, fireY - fireS * 0.035f, fireX - fireS * 0.90f, fireY + fireS * 0.045f, p);
        // The wood it burns.
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);
        float[][] logs = { { -.42f, .06f, .26f, -.20f }, { .42f, .06f, -.26f, -.20f }, { -.30f, .09f, .34f, .03f } };
        for (float[] l : logs) {
            p.setColor(near(1f));
            p.setStrokeWidth(fireS * 0.085f);
            c.drawLine(x + l[0] * fireS, y + l[1] * fireS, x + l[2] * fireS, y + l[3] * fireS, p);
            p.setColor(css(mid, 0.35f + 0.3f * beat));
            p.setStrokeWidth(fireS * 0.016f);
            c.drawLine(x + l[0] * fireS * 0.5f, y + l[1] * fireS - fireS * 0.055f, x + l[2] * fireS * 0.6f, y + l[3] * fireS * 0.8f - fireS * 0.03f, p);
        }
        p.setStyle(Paint.Style.FILL);
        Dice q = new Dice(88);
        for (int i = 0; i < 26; i++) {
            float a = q.next(), b = q.next(), f = (t * (0.22f + 0.24f * b) + q.next()) % 1f,
                    px = x + (a - 0.5f) * s * 0.5f + s * f * (wind * 3 + 0.22f * (float) Math.sin(t * 2.1f + i * 1.9f)), py = y - s * (0.45f + 2.0f * f);
            p.setColor(css(mx(mid, out, f), (1 - f) * (0.55f + 0.45f * (1 - day))));
            c.drawCircle(px, py, (0.5f + 0.9f * b) * (1.2f - 0.7f * f), p);
        }
    }

    /** Large birds that glide in wide turns, with a few beats now and then. */
    private void gulls(Canvas c, float t) {
        if (o.kind == STORM)
            return;
        int body = mx(near(0.75f), L, 0.12f + 0.10f * (1 - day)), tip = near(1f);
        for (int i = 0; i < 6; i++) {
            float near = 0.55f + 0.45f * ((i * 3) % 5) / 4f, s = Math.min(W, h * 0.9f) * 0.040f * near, way = i % 3 == 1 ? -1 : 1,
                    all = W * 1.5f, x = (i * 97f + t * (9f + 7f * near)) % all - W * 0.25f;
            if (way < 0)
                x = W - x;
            float y = H * (0.30f + 0.105f * i) + H * 0.05f * (float) Math.sin(t * 0.37f + i * 1.9f),
                    glide = sm(0.15f, 0.55f, (float) Math.sin(t * 0.6f + i * 2.3f)),
                    flap = 0.35f + (float) Math.sin(t * 5.6f + i * 1.7f) * 0.75f * (1 - glide);
            c.save();
            c.translate(x, y);
            c.rotate(way * 7f * (float) Math.sin(t * 0.37f + i * 1.9f + 1.2f));
            c.scale(way * s, s);
            for (int side = -1; side <= 1; side += 2) {
                float up = flap * (side < 0 ? 1f : 0.88f);
                p.setColor(body);
                path.rewind();
                path.moveTo(side * 0.06f - 0.10f, 0.02f);
                path.quadTo(side * 0.34f, -0.36f * up - 0.12f, side * 0.62f, -0.34f * up);
                path.quadTo(side * 0.95f, -0.28f * up, side * 1.22f, 0.02f - 0.12f * up);
                path.quadTo(side * 0.88f, -0.10f * up, side * 0.60f, -0.16f * up + 0.02f);
                path.quadTo(side * 0.32f, -0.12f * up + 0.06f, side * 0.06f + 0.10f, 0.14f);
                path.close();
                c.drawPath(path, p);
                p.setColor(tip);
                path.rewind();
                path.moveTo(side * 0.93f, -0.225f * up);
                path.quadTo(side * 1.08f, -0.20f * up, side * 1.22f, 0.02f - 0.12f * up);
                path.quadTo(side * 1.06f, -0.12f * up, side * 0.93f, -0.225f * up);
                path.close();
                c.drawPath(path, p);
            }
            p.setColor(body);
            path.rewind();
            path.moveTo(-0.36f, 0.10f);
            path.quadTo(-0.10f, -0.06f, 0.24f, 0.00f);
            path.quadTo(0.36f, 0.02f, 0.40f, 0.07f);
            path.quadTo(0.20f, 0.18f, -0.06f, 0.16f);
            path.close();
            c.drawPath(path, p);
            c.restore();
        }
    }

    /** Three gulls on the wet sand; one of them pecks. */
    private void resting(Canvas c, float t) {
        float[][] at = { { 0.67f, 0.050f, 1f, -1 }, { 0.82f, 0.060f, 0.92f, 1 }, { 0.235f, 0.052f, 0.86f, 1 } };
        int white = mx(mx(L, 0xFFFFFFFF, 0.4f), D, (1 - day) * 0.42f), wing = mx(white, near(0.8f), 0.55f), dark = near(1f);
        for (int i = 0; i < at.length; i++) {
            float x = W * at[i][0], y = shore(x) + h * at[i][1], s = Math.min(W * 0.075f, h * 0.060f) * at[i][2],
                    nod = i == 1 ? sm(0.72f, 0.95f, (float) Math.sin(t * 0.8f)) : 0f, turn = 0.03f * (float) Math.sin(t * 0.9f + i * 2);
            c.save();
            c.translate(x, y);
            p.setColor(css(D, 0.22f));
            box.set(-s * 0.42f, -s * 0.05f, s * 0.42f, s * 0.05f);
            c.drawOval(box, p);
            c.scale(at[i][3] * s, s);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(0.035f);
            p.setColor(mx(A, D, 0.20f));
            c.drawLine(-0.03f, -0.24f, -0.03f, 0f, p);
            c.drawLine(0.07f, -0.24f, 0.07f, 0f, p);
            p.setStyle(Paint.Style.FILL);
            c.rotate(nod * 34f, 0.02f, -0.25f);
            p.setColor(white);
            path.rewind();
            path.moveTo(-0.44f, -0.34f);
            path.cubicTo(-0.22f, -0.52f, 0.06f, -0.56f, 0.17f, -0.66f + turn);
            path.cubicTo(0.18f, -0.84f + turn, 0.42f, -0.84f + turn, 0.41f, -0.66f + turn);
            path.cubicTo(0.40f, -0.42f, 0.30f, -0.18f, 0.02f, -0.19f);
            path.cubicTo(-0.20f, -0.20f, -0.32f, -0.28f, -0.44f, -0.34f);
            path.close();
            c.drawPath(path, p);
            p.setColor(wing);
            path.rewind();
            path.moveTo(-0.56f, -0.33f);
            path.cubicTo(-0.30f, -0.50f, -0.04f, -0.55f, 0.13f, -0.47f);
            path.cubicTo(0.10f, -0.30f, -0.14f, -0.26f, -0.56f, -0.33f);
            path.close();
            c.drawPath(path, p);
            p.setColor(dark);
            path.rewind();
            path.moveTo(-0.62f, -0.33f);
            path.quadTo(-0.44f, -0.42f, -0.28f, -0.41f);
            path.quadTo(-0.36f, -0.32f, -0.62f, -0.33f);
            path.close();
            c.drawPath(path, p);
            c.drawCircle(0.31f, -0.70f + turn, 0.022f, p);
            p.setColor(mx(A, D, 0.05f));
            path.rewind();
            path.moveTo(0.39f, -0.73f + turn);
            path.lineTo(0.56f, -0.67f + turn);
            path.lineTo(0.40f, -0.65f + turn);
            path.close();
            c.drawPath(path, p);
            c.restore();
        }
    }

    // ── Life ────────────────────────────────────────────────────────────────

    private static final int MX = 14, MY = 8;
    private final float[] mesh = new float[(MX + 1) * (MY + 1) * 2];

    /** Trees and palms lean with the wind, the higher the more, and the gust travels across. */
    private void sway(Canvas c, Bitmap b, float t, float much, float phase) {
        float wind = Math.min(55f, o.wind), a = (0.024f + wind * 0.0010f) * much;
        int n = 0;
        for (int j = 0; j <= MY; j++) {
            float up = 1f - j / (float) MY, lift = up * (0.45f + 0.55f * up);
            for (int i = 0; i <= MX; i++) {
                float x = W * i / MX, w = t * (1.1f + wind * 0.018f) - x / W * 3.4f + phase;
                float g = (float) (Math.sin(w) + 0.45 * Math.sin(w * 2.3 + 1.2) + 0.2 * Math.sin(w * 4.1 + x));
                mesh[n++] = x + h * a * lift * (g + 0.4f) ;
                mesh[n++] = h * j / MY + h * a * lift * 0.10f * g;
            }
        }
        c.drawBitmapMesh(b, MX, MY, mesh, 0, null, 0, pic);
    }

    /** Mist on its way through the valley. */
    private void banks(Canvas c, float t, float y, float a, int seed) {
        if (mist == null || o.kind == STORM)
            return;
        float speed = 5f + Math.min(40f, o.wind) * 0.35f;
        for (int i = 0; i < 4; i++) {
            float w = W * (0.62f + 0.16f * ((i + seed) % 3)), all = W + w,
                    x = (i * all * 0.27f + seed * 71 + t * speed * (0.7f + 0.22f * i)) % all - w,
                    cy = h * y + h * 0.045f * (i % 2 == 0 ? 1 : -1) + 3f * (float) Math.sin(t * 0.4f + i);
            pic.setAlpha(Math.round(255 * a * (0.72f + 0.28f * (float) Math.sin(t * 0.5f + i * 2))));
            box.set(x, cy - w * 0.15f, x + w, cy + w * 0.15f);
            c.drawBitmap(mist, null, box, pic);
        }
        pic.setAlpha(255);
    }

    /** Faint beams that turn round the sun. */
    private void rays(Canvas c, float t) {
        if (ray == null)
            return;
        c.save();
        c.translate(sx, sy);
        p.setColor(0xFF000000);
        p.setShader(ray);
        for (int i = 0; i < 11; i++) {
            float a = i * 0.5712f + t * 0.045f, w = 0.085f + 0.05f * (float) Math.sin(t * 0.6f + i * 2.4f), r = W * 0.62f;
            path.rewind();
            path.moveTo(0, 0);
            path.lineTo((float) Math.cos(a - w) * r, (float) Math.sin(a - w) * r);
            path.lineTo((float) Math.cos(a + w) * r, (float) Math.sin(a + w) * r);
            path.close();
            c.drawPath(path, p);
        }
        p.setShader(null);
        c.restore();
    }

    private void shootingStar(Canvas c, float t) {
        if (star.length == 0)
            return;
        float f = t % 7f;
        if (f > 0.9f)
            return;
        Dice q = new Dice(400 + (int) (t / 7f));
        f /= 0.9f;
        float x = W * (0.15f + 0.6f * q.next()) + f * W * 0.34f, y = H * (0.06f + 0.3f * q.next()) + f * H * 0.17f;
        p.setStrokeCap(Paint.Cap.ROUND);
        for (int i = 0; i < 8; i++) {
            p.setColor(css(L, (1 - i / 8f) * 0.9f * (float) Math.sin(Math.PI * f)));
            p.setStrokeWidth(1.6f - i * 0.16f);
            c.drawLine(x - i * 5f, y - i * 2.1f, x - i * 5f - 5f, y - i * 2.1f - 2.1f, p);
        }
    }

    /** At night an airliner crosses the city with its lights blinking. */
    private void plane(Canvas c, float t) {
        if (o.place != CITY || day > 0.45f || o.kind == FOG || o.kind == STORM)
            return;
        float f = (t + 9f) % 34f / 26f;
        if (f > 1f)
            return;
        float x = W * (1.05f - 1.1f * f), y = H * (0.34f - 0.16f * f);
        p.setColor(css(L, 0.55f));
        c.drawCircle(x, y, 0.9f, p);
        if (t % 1.1f < 0.16f) {
            p.setColor(css(L, 0.25f));
            c.drawCircle(x + 2, y, 4.2f, p);
            p.setColor(L);
            c.drawCircle(x + 2, y, 1.5f, p);
        }
    }

    /** A flock by day, unless the weather is bad. */
    private void birds(Canvas c, float t) {
        if (day < 0.4f || o.kind > CLOUDY || o.place == ARCTIC || o.place == BEACH)
            return;
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setColor(css(near(0.9f), 0.85f));
        for (int flock = 0; flock < 2; flock++) {
            float f = (t + flock * 13f) % 27f / 21f;
            if (f > 1f)
                continue;
            float way = flock == 0 ? 1 : -1, x0 = W * (flock == 0 ? -0.15f + 1.35f * f : 1.15f - 1.35f * f),
                    y0 = H * (0.40f + 0.17f * flock) + H * 0.10f * (float) Math.sin(f * 5f + flock);
            for (int i = 0; i < 6 - flock * 2; i++) {
                int side = i % 2 == 0 ? 1 : -1, row = (i + 1) / 2;
                float s = 5.4f - flock * 1.6f - row * 0.4f, x = x0 - way * row * s * 2.1f + 2 * (float) Math.sin(t + i),
                        y = y0 + side * row * s * 1.05f + 1.5f * (float) Math.sin(t * 1.7f + i * 2);
                float beat = t * 7.5f + i * 1.3f;
                // They glide for a moment now and then.
                float flap = (float) Math.sin(beat) * ((t * 0.7f + i * 0.4f) % 3f < 1f ? 0.25f : 1f);
                p.setStrokeWidth(1.15f - flock * 0.25f);
                path.rewind();
                path.moveTo(x - s, y - s * 0.55f * flap);
                path.quadTo(x - s * 0.45f, y - s * 0.42f * flap - s * 0.18f, x, y);
                path.quadTo(x + s * 0.45f, y - s * 0.42f * flap - s * 0.18f, x + s, y - s * 0.55f * flap);
                c.drawPath(path, p);
            }
        }
        p.setStyle(Paint.Style.FILL);
    }

    /** Windows go on and off, beacons blink, cars drive along the avenue. */
    private void street(Canvas c, float t) {
        float night = 1 - day;
        for (int i = 0; i + 2 < rooms.size(); i += 3) {
            float s = rooms.get(i + 2), beat = (t / (5f + i % 7) + i * 0.37f) % 1f;
            float on = sm(0f, 0.04f, beat) * (1 - sm(0.52f, 0.56f, beat)) * (night * 0.95f + gold * 0.2f);
            if (on < 0.03f)
                continue;
            p.setColor(css(mx(A, L, 0.35f + 0.1f * (i % 5)), on));
            c.drawRect(rooms.get(i), rooms.get(i + 1), rooms.get(i) + s * 0.55f, rooms.get(i + 1) + s * 0.62f, p);
        }
        for (int i = 0; i + 1 < masts.size(); i += 2) {
            float b = (float) Math.pow(0.5 + 0.5 * Math.sin(t * 2.2f + i), 3) * (0.35f + 0.65f * night);
            p.setColor(css(mx(A, L, 0.25f), 0.30f * b));
            c.drawCircle(masts.get(i), masts.get(i + 1), 4.5f, p);
            p.setColor(css(mx(A, L, 0.35f), b));
            c.drawCircle(masts.get(i), masts.get(i + 1), 1.4f, p);
        }
        for (int lane = 0; lane < 2; lane++) {
            boolean right = lane == 0;
            float y = h * (0.852f + 0.022f * lane);
            p.setColor(css(D, 0.30f));
            c.drawRect(0, y - 1.5f, W, y + 2.4f, p);
            for (int i = 0; i < 11; i++) {
                float v = 15f + (i * 7 % 5) * 1.2f, all = W * 1.2f,
                        x = (i * all / 11f + (i * 37 % 13) + t * 22f + 6f * (float) Math.sin(t * 0.3f + i)) % all - W * 0.1f;
                if (!right)
                    x = W - x;
                int light = right ? mx(L, 0xFFFFFFFF, 0.3f) : mx(A, L, 0.12f);
                float d = right ? 1 : -1;
                p.setColor(css(near(0.6f), 0.9f * day));
                c.drawRoundRect(x - 3, y - 1.7f, x + 3, y + 1f, 1, 1, p);
                p.setColor(css(light, 0.20f * night));
                c.drawRect(Math.min(x, x + d * v), y - 0.8f, Math.max(x, x + d * v), y + 1f, p);
                p.setColor(css(light, 0.35f + 0.6f * night));
                c.drawCircle(x + d * 2.6f, y, 1.25f, p);
            }
        }
    }

    /** Long waves that roll towards the shore. */
    private void swell(Canvas c, float t) {
        float rough = (o.place == SEA ? 0.7f : 0.35f) + Math.min(50f, o.wind) * (o.place == SEA ? 0.03f : 0.02f);
        p.setStyle(Paint.Style.STROKE);
        for (int j = 0; j < 11; j++) {
            float f = (j / 11f + t * 0.035f) % 1f, g = (float) Math.pow(f, 1.7), y = H + g * (h - H) * 1.05f + 1.5f,
                    amp = (0.4f + 4.2f * g) * rough, len = 16f + 85f * g;
            float a = (float) Math.sin(Math.PI * Math.min(1f, f * 1.05f));
            path.rewind();
            for (int i = 0; i <= 44; i++) {
                float x = W * i / 44f, u = x / len + t * 0.75f + j * 2.1f,
                        yy = y - amp * (float) (Math.sin(u) * 0.7 + Math.sin(u * 0.37 + j) * 0.6);
                if (i == 0)
                    path.moveTo(x, yy);
                else
                    path.lineTo(x, yy);
            }
            p.setStrokeWidth(0.7f + 3.2f * g);
            p.setColor(css(D, 0.20f * a));
            c.save();
            c.translate(0, 1.2f + 2.6f * g);
            c.drawPath(path, p);
            c.restore();
            p.setStrokeWidth(0.5f + 1.3f * g);
            p.setColor(css(mx(water, L, 0.35f + 0.45f * day), (0.16f + 0.30f * day) * a));
            c.drawPath(path, p);
        }
        p.setStyle(Paint.Style.FILL);
    }

    /** A sailing boat that rides the waves along the horizon. */
    private void boat(Canvas c, float t) {
        float all = W * 1.3f, x = W * 1.12f - (t * 5.5f + W * 0.42f) % all, s = h * 0.085f,
                rough = 0.6f + Math.min(50f, o.wind) * 0.035f, y = H + h * 0.055f + 1.3f * rough * (float) Math.sin(t * 1.4f);
        c.save();
        c.translate(x, y);
        c.rotate(2.6f * rough * (float) Math.sin(t * 1.05f + 0.6f) - 2f);
        p.setColor(near(0.95f));
        path.rewind();
        path.moveTo(-s * 0.42f, 0);
        path.lineTo(s * 0.40f, 0);
        path.lineTo(s * 0.28f, s * 0.15f);
        path.lineTo(-s * 0.30f, s * 0.15f);
        path.close();
        c.drawPath(path, p);
        c.drawRect(-0.4f, -s, 0.4f, 0, p);
        p.setColor(mx(near(0.3f), L, 0.25f + 0.5f * day));
        path.rewind();
        path.moveTo(-s * 0.05f, -s * 0.97f);
        path.quadTo(-s * 0.42f, -s * 0.45f, -s * 0.44f, -s * 0.09f);
        path.lineTo(-s * 0.05f, -s * 0.09f);
        path.close();
        path.moveTo(s * 0.05f, -s * 0.86f);
        path.quadTo(s * 0.30f, -s * 0.4f, s * 0.34f, -s * 0.09f);
        path.lineTo(s * 0.05f, -s * 0.09f);
        path.close();
        c.drawPath(path, p);
        if (day < 0.5f) {
            p.setColor(css(mx(A, L, 0.6f), 0.25f));
            c.drawCircle(0, -s, 4, p);
            p.setColor(mx(A, L, 0.6f));
            c.drawCircle(0, -s, 1.3f, p);
        }
        c.restore();
    }

    /** The sea breaks at the foot of the cliff. */
    private void foam(Canvas c, float t) {
        int col = mx(L, 0xFFFFFFFF, 0.3f * day);
        Dice q = new Dice(61);
        for (int i = 0; i < 80; i++) {
            float beat = (t * 0.42f + q.next()) % 1f, u = q.next(), a = q.next(), b = q.next();
            float y = h * (0.74f + 0.25f * u), x = W * (0.335f + 0.05f * u) + (a - 0.4f) * 13;
            float jump = 4f * beat * (1 - beat);
            p.setColor(css(col, (0.20f + 0.45f * day) * (1 - beat)));
            c.drawCircle(x + beat * 9 * (0.3f + b), y - jump * (3 + 13 * a), (0.45f + 0.9f * b) * (1 + beat), p);
        }
    }

    /** Fireflies by night, seeds and leaves on the wind by day. */
    private void motes(Canvas c, float t) {
        if (wet || o.kind == SNOW || o.kind == FOG)
            return;
        Dice q = new Dice(87);
        boolean night = day < 0.35f;
        for (int i = 0; i < 22; i++) {
            float a = q.next(), b = q.next(), z = q.next();
            if (night) {
                if (o.place == MOUNTAIN)
                    return;
                float x = W * (0.12f + 0.76f * a) + 15 * (float) Math.sin(t * (0.35f + 0.3f * z) + i),
                        y = h * (0.66f + 0.30f * b) + 9 * (float) Math.sin(t * (0.5f + 0.25f * a) + i * 2),
                        on = (float) Math.pow(Math.max(0, Math.sin(t * (0.9f + z * 0.6f) + i * 1.7f)), 1.5);
                p.setColor(css(mx(A, L, 0.45f), 0.20f * on));
                c.drawCircle(x, y, 5f, p);
                p.setColor(css(mx(A, L, 0.65f), on));
                c.drawCircle(x, y, 1.5f, p);
            } else {
                float v = 9f + o.wind * 0.9f, x = (a * W * 1.2f + t * v * (0.6f + 0.7f * z)) % (W * 1.2f) - W * 0.1f,
                        y = h * (0.45f + 0.5f * b) + 11 * (float) Math.sin(t * (0.7f + 0.4f * z) + i),
                        turn = t * (1.5f + z * 2) + i;
                c.save();
                c.translate(x, y);
                c.rotate((float) Math.toDegrees(turn));
                c.scale(1, 0.3f + 0.7f * Math.abs((float) Math.sin(turn * 1.3f)));
                p.setColor(css(i % 3 == 0 ? mx(A, L, 0.2f) : near(0.9f), 0.75f));
                box.set(-1.6f - z, -0.9f, 1.6f + z, 0.9f);
                c.drawOval(box, p);
                c.restore();
            }
        }
    }

    private void sparkle(Canvas c, float t) {
        Dice z = new Dice(41);
        for (int i = 0; i < 70; i++)
            wave(c, z, t, i);
        if (o.kind > CLOUDY)
            return;
        int col = up ? mx(A, L, 0.55f) : L;
        for (int i = 0; i < 150; i++) {
            float f = (float) Math.pow(z.next(), 1.3), y = H + f * (h - H), sp = R * (0.45f + f * 2.3f),
                    x = sx + (z.next() + z.next() - 1) * sp, l = (2 + f * 15) * (0.4f + z.next());
            p.setColor(css(col, (0.62f - 0.40f * f) * (grey ? 0.35f : 1f) * (0.55f + 0.45f
                    * (float) Math.sin(t * 2.1f + i * 1.7f))));
            c.drawRect(x - l / 2, y, x + l / 2, y + 0.8f + f * 1.3f, p);
        }
    }

    private void rain(Canvas c, float t) {
        int col = mx(L, hor, 0.2f);
        float lean = 0.07f + Math.min(60f, o.wind) * 0.008f + 0.03f * (float) Math.sin(t * 0.55f);
        // Every drop that lands leaves a ring.
        Dice s = new Dice(33);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(0.8f);
        for (int i = 0; i < Math.round(34 * o.force); i++) {
            float beat = t * 1.5f + s.next(), f = beat % 1f, a = s.next(), b = s.next(),
                    x = (a + 0.61f * (int) beat) % 1f * W, y = h * (0.84f + 0.155f * b), r = (1.5f + 7f * f) * (0.5f + b);
            p.setColor(css(col, 0.55f * (1 - f)));
            box.set(x - r, y - r * 0.28f, x + r, y + r * 0.28f);
            c.drawOval(box, p);
        }
        p.setStyle(Paint.Style.FILL);
        p.setStrokeCap(Paint.Cap.ROUND);
        for (int i = 0; i + 2 < fall.length; i += 3) {
            if (o.ice > 0 && i % 6 == 0) {
                ice(c, i, t, lean);
                continue;
            }
            float z = 0.35f + 0.65f * fall[i], l = h * 0.055f * z,
                    y = (fall[i + 1] * h * 1.2f + t * h * (1.3f + z)) % (h * 1.2f) - h * 0.1f,
                    x = (fall[i + 2] * W * 1.25f - y * lean + W) % (W * 1.1f);
            p.setColor(css(col, 0.12f + 0.30f * z * z));
            p.setStrokeWidth(0.5f + 0.8f * z);
            c.drawLine(x, y, x - l * lean, y + l, p);
        }
        if (o.ice == 2)
            hop(c, t);
        if (o.kind != STORM)
            return;
        float f = t % 4.3f;
        if (f > 0.42f || f > 0.12f && f < 0.2f)
            return;
        Dice q = new Dice(1000 + (int) (t / 4.3f));
        float a = f < 0.12f ? 1f : 0.7f * (1 - (f - 0.2f) / 0.22f), x = W * (0.2f + 0.6f * q.next()), y = h * 0.16f;
        p.setColor(css(L, 0.26f * a));
        c.drawRect(0, 0, W, h, p);
        path.rewind();
        path.moveTo(x, y);
        while (y < H * 0.86f) {
            x += (q.next() - 0.5f) * W * 0.09f;
            y += h * (0.02f + 0.045f * q.next());
            path.lineTo(x, y);
        }
        p.setStyle(Paint.Style.STROKE);
        p.setColor(css(L, 0.28f * a));
        p.setStrokeWidth(4.5f);
        c.drawPath(path, p);
        p.setColor(css(mx(L, 0xFFFFFFFF, 0.6f), a));
        p.setStrokeWidth(1.3f);
        c.drawPath(path, p);
        p.setStyle(Paint.Style.FILL);
    }

    /** Hail comes down fast and round; frozen drops turn and glint on their way. */
    private void ice(Canvas c, int i, float t, float lean) {
        boolean hail = o.ice == 2;
        float z = 0.35f + 0.65f * fall[i], way = h * 1.1f,
                y = (fall[i + 1] * way + t * h * (hail ? 1.7f + z : 0.38f + 0.3f * z)) % way - h * 0.05f,
                x = (fall[i + 2] * W * 1.25f - y * lean * (hail ? 0.6f : 1f) + W) % (W * 1.1f);
        int col = mx(L, 0xFFFFFFFF, 0.5f);
        if (hail) {
            p.setColor(css(col, 0.45f + 0.5f * z));
            c.drawCircle(x, y, 1f + 2.1f * z * z, p);
            return;
        }
        float r = 1.6f + 2.6f * z, turn = t * (0.8f + z) + i;
        p.setColor(css(col, (0.4f + 0.5f * z) * (0.7f + 0.3f * (float) Math.sin(t * 3f + i))));
        p.setStrokeWidth(0.5f + 0.4f * z);
        for (int k = 0; k < 3; k++) {
            float dx = (float) Math.cos(turn + k * Math.PI / 3) * r, dy = (float) Math.sin(turn + k * Math.PI / 3) * r;
            c.drawLine(x - dx, y - dy, x + dx, y + dy, p);
        }
    }

    /** Hailstones jump off the ground. */
    private void hop(Canvas c, float t) {
        int col = mx(L, 0xFFFFFFFF, 0.5f);
        for (int i = 0; i + 2 < fall.length && i < 90; i += 3) {
            float beat = t * 1.9f + fall[i] * 7f, f = beat % 1f;
            float x = (fall[i + 2] + 0.37f * (int) beat) % 1f * W + (fall[i + 1] - 0.5f) * 14f * f;
            float y = h * (0.80f + 0.19f * fall[i + 1]) - h * 0.05f * 4f * f * (1f - f);
            p.setColor(css(col, 0.85f * (1f - f)));
            c.drawCircle(x, y, 1f + 1.2f * fall[i], p);
        }
    }

    private final android.graphics.RectF box = new android.graphics.RectF();

    private void snow(Canvas c, float t) {
        for (int i = 0; i + 2 < fall.length; i += 3) {
            float z = fall[i] * fall[i], y = (fall[i + 1] * h * 1.1f + t * h * (0.07f + 0.17f * z)) % (h * 1.1f)
                    - h * 0.05f, r = (0.7f + 2.3f * z) * 1.5f,
                    x = (fall[i + 2] * W + (float) Math.sin(t * 0.8f + i) * (6 + 9 * z) + 9 * (float) Math.sin(t * 0.33f) * z - y * o.wind * 0.004f + 2 * W) % W;
            box.set(x - r, y - r, x + r, y + r);
            c.drawBitmap(flake, null, box, pic);
        }
    }

    void release() {
        for (Bitmap b : new Bitmap[] { land, middle, front, mist, flake, upside, puff, curtain, veil })
            if (b != null)
                b.recycle();
        for (Bitmap b : clouds)
            b.recycle();
    }
}
