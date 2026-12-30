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

    static final int CITY = 0, MOUNTAIN = 1, SEA = 2, FOREST = 3;
    static final String[] LABELS = { "City", "Mountain", "Sea", "Forest" };
    static final String KEY = "side_weather_place";
    static final int CLEAR = 0, PARTLY = 1, CLOUDY = 2, FOG = 3, RAIN = 4, SNOW = 5, STORM = 6;
    static final float W = 376f;

    /** What is asked for. */
    static final class Ask {
        int place, kind, bg, text, accent, width, height;
        /** In the rain: 0 nothing, 1 ice crystals (freezing rain), 2 hail. */
        int ice;
        /** Hours of the day; wind in km/h; strength of rain or snow, 0.4 to 1.4. */
        float hour, rise = 7f, set = 19f, wind = 8f, force = 1f, moon = 0.35f;

        String key() {
            return place + "," + kind + "," + ice + "," + bg + "," + text + "," + accent + "," + width + "," + height + ","
                    + Math.round(hour * 6) + "," + Math.round(rise * 6) + "," + Math.round(set * 6) + ","
                    + Math.round(moon * 28);
        }
    }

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
        A = o.accent;
        boolean dark = SidePage.luminance(o.bg) < SidePage.luminance(o.text);
        D = mx(dark ? o.bg : o.text, 0xFF000000, 0.25f);
        L = dark ? o.text : o.bg;
        wet = o.kind == RAIN || o.kind == STORM;
        grey = o.kind >= CLOUDY;
        float hr = o.hour, light = Math.max(1f, o.set - o.rise);
        up = hr > o.rise && hr < o.set;
        float away = Math.min(Math.min(Math.abs(hr - o.rise), Math.abs(hr - o.set)),
                Math.min(24 - Math.abs(hr - o.set), 24 - Math.abs(hr - o.rise)));
        float el = up ? (float) Math.sin((hr - o.rise) / light * Math.PI) : -Math.min(1f, away / 3f);
        day = sm(-0.35f, 0.45f, el);
        gold = (float) Math.exp(-Math.pow((el - 0.08) / 0.3, 2)) * (grey ? 0.3f : 1f);
        float dim = grey ? 0.75f : 1f;
        int t = mx(mx(D, L, 0.05f), mx(D, L, 0.70f * dim), day), b = mx(mx(D, L, 0.24f), mx(D, L, dim), day);
        hor = mx(b, mx(A, L, 0.18f), gold * 0.78f);
        top = mx(t, A, gold * 0.14f);
        mid = mx(top, hor, 0.42f);
        H = h * (o.place == SEA ? 0.60f : 0.72f);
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

    private void sea(Canvas c, Canvas f) {
        Noise n = new Noise(8), m = new Noise(19);
        shape(c, x -> x < W * 0.62f ? h * 2 : H - h * 0.115f * sm(0.62f, 0.80f, x / W)
                * (0.75f + 0.5f * n.at(x / W * 9, 5)), 0, 1, near(0.22f), near(0.22f));
        water = mx(hor, D, 0.20f);
        int deep = mx(mx(D, top, 0.55f), A, 0.05f);
        p.setColor(0xFF000000);
        p.setShader(new LinearGradient(0, H, 0, h, water, deep, Shader.TileMode.CLAMP));
        c.drawRect(0, H, W, h + 1, p);
        p.setShader(null);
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
        Dice z = new Dice(seed);
        float bend = (z.next() - 0.5f) * hh * 0.13f, tx = x + bend, ty = b - hh, px = x, py = b;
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
        if (o.kind == FOG || o.place == MOUNTAIN || o.place == FOREST) {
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
        if (up && !grey)
            ray = new RadialGradient(0, 0, W * 0.62f, css(mx(A, L, 0.7f), 0.17f), css(mx(A, L, 0.7f), 0),
                    Shader.TileMode.CLAMP);
        Dice r = new Dice(5);
        star = new float[day < 0.5f && !grey ? 330 : 0];
        for (int i = 0; i < star.length; i++)
            star[i] = r.next();
    }

    /** Frames a second that this weather needs. */
    int pace() {
        return wet || o.kind == SNOW ? 40 : 30;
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
        shootingStar(c, t);
        rays(c, t);
        body(c);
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
        birds(c, t);
        // The eye moves a little from side to side: what is near moves more.
        float look = (float) Math.sin(t * 0.21f);
        c.save();
        c.scale(1.05f, 1.05f, W / 2, h);
        c.translate(look * W * 0.007f, 0);
        place.setScale(1 / k, 1 / k);
        c.drawBitmap(land, place, pic);
        if (o.place == SEA) {
            sparkle(c, t);
            swell(c, t);
            boat(c, t);
        } else if (o.place == CITY)
            street(c, t);
        else
            banks(c, t, o.place == MOUNTAIN ? 0.75f : 0.70f, o.kind == FOG ? 0.9f : 0.5f, 0);
        c.restore();
        c.save();
        c.scale(1.05f, 1.05f, W / 2, h);
        c.translate(look * W * 0.013f, 0);
        if (middle != null)
            sway(c, middle, t, 0.7f, 1.7f);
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
        } else
            sway(c, front, t, o.place == MOUNTAIN ? 1.8f : o.place == CITY ? 1.5f : 1.1f, 0f);
        if (o.place == FOREST || o.place == MOUNTAIN)
            motes(c, t);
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
        if (day < 0.4f || o.kind > CLOUDY)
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
        float rough = 0.7f + Math.min(50f, o.wind) * 0.03f;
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
                if (o.place != FOREST)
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
        for (Bitmap b : new Bitmap[] { land, middle, front, mist, flake })
            if (b != null)
                b.recycle();
        for (Bitmap b : clouds)
            b.recycle();
    }
}
