package io.github.spaghettotech.polpo;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.AdaptiveIconDrawable;
import android.graphics.drawable.Drawable;
import android.os.Build;

/**
 * App icons in the colours of the theme (1.37.0). The symbol of an icon is its
 * monochrome layer where the app has one (Android 13), else what stands out
 * from the icon's own background, in two or more tones so that it stays
 * recognisable. Safe on any thread.
 */
final class AppIconArt {
    static final int REAL = 0, TILE = 1, SOLID = 2, SYMBOL = 3;
    static final String[] LABELS = { "Original", "Tile", "Solid", "Symbol" };

    private static final int N = 144;

    private AppIconArt() {
    }

    static Bitmap draw(Drawable raw, int look, int size, int bg, int text, int accent) {
        bg |= 0xFF000000;
        text |= 0xFF000000;
        accent |= 0xFF000000;
        int tile, ink;
        if (look == SOLID) {
            tile = accent;
            ink = contrast(bg, tile) >= contrast(text, tile) ? bg : text;
            if (contrast(ink, tile) < 3)
                ink = contrast(0xFFFFFFFF, tile) >= contrast(0xFF101010, tile) ? 0xFFFFFFFF : 0xFF101010;
        } else if (look == TILE) {
            tile = SidePage.mix(bg, accent, 0.17f);
            if (contrast(accent, bg) < 1.3f)
                tile = SidePage.mix(bg, text, 0.14f);
            ink = accent;
            for (int i = 1; i <= 8 && contrast(ink, tile) < 4.2f; i++)
                ink = SidePage.mix(accent, text, i / 8f);
        } else {
            tile = 0;
            ink = accent;
            for (int i = 1; i <= 8 && contrast(ink, bg) < 4.2f; i++)
                ink = SidePage.mix(accent, text, i / 8f);
        }
        Bitmap out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        float edge = size * 0.02f;
        if (tile != 0) {
            p.setColor(tile);
            float r = size * 0.28f;
            c.drawRoundRect(new RectF(edge, edge, size - edge, size - edge), r, r, p);
        }

        float[] tone = symbol(raw);
        // The visible part of the symbol fills the same share of every tile.
        int l = N, t = N, r = -1, b = -1, lit = 0;
        for (int y = 0; y < N; y++)
            for (int x = 0; x < N; x++)
                if (tone[y * N + x] > 0.22f) {
                    l = Math.min(l, x);
                    r = Math.max(r, x);
                    t = Math.min(t, y);
                    b = Math.max(b, y);
                    lit++;
                }
        if (r < l) {
            l = t = 0;
            r = b = N - 1;
        }
        int w = r - l + 1, h = b - t + 1;
        float full = lit / (float) (w * h), side = size * (look == SYMBOL ? 0.86f : full > 0.80f ? 0.50f : 0.57f);
        float k = side / Math.max(w, h);
        int[] px = new int[N * N];
        int rgb = ink & 0xFFFFFF;
        for (int i = 0; i < px.length; i++)
            px[i] = Math.round(255 * Math.min(1f, tone[i])) << 24 | rgb;
        Bitmap art = Bitmap.createBitmap(px, N, N, Bitmap.Config.ARGB_8888);
        c.drawBitmap(art, new Rect(l, t, r + 1, b + 1),
                new RectF((size - w * k) / 2, (size - h * k) / 2, (size + w * k) / 2, (size + h * k) / 2), p);
        art.recycle();
        return out;
    }

    /** How strongly each pixel belongs to the symbol, 0 to 1. */
    private static float[] symbol(Drawable raw) {
        float[] out = new float[N * N];
        if (raw instanceof AdaptiveIconDrawable) {
            AdaptiveIconDrawable a = (AdaptiveIconDrawable) raw;
            if (Build.VERSION.SDK_INT >= 33 && a.getMonochrome() != null) {
                int[] px = layer(a.getMonochrome(), true);
                if (share(px) > 0.01f) {
                    for (int i = 0; i < px.length; i++)
                        out[i] = Color.alpha(px[i]) / 255f;
                    return out;
                }
            }
            if (a.getForeground() != null && !plain(a.getBackground())) {
                int[] px = layer(a.getForeground(), true);
                float s = share(px);
                if (s > 0.01f && s < 0.72f) {
                    tones(px, out);
                    return out;
                }
            }
        }
        // A finished picture: its symbol is what differs from the colour it stands on.
        int[] px = whole(raw);
        float[] votes = new float[4096], sum = new float[4096 * 3];
        for (int y = 0; y < N; y++) {
            int first = -1, last = -1;
            for (int x = 0; x < N; x++)
                if (Color.alpha(px[y * N + x]) > 210) {
                    if (first < 0)
                        first = x;
                    last = x;
                }
            if (first < 0)
                continue;
            for (int d = 3; d < 9; d++)
                for (int e = 0; e < 2; e++) {
                    int x = e == 0 ? first + d : last - d;
                    if (x < first || x > last)
                        continue;
                    int c = px[y * N + x], key = (Color.red(c) >> 4) << 8 | (Color.green(c) >> 4) << 4 | Color.blue(c) >> 4;
                    votes[key]++;
                    sum[key * 3] += Color.red(c);
                    sum[key * 3 + 1] += Color.green(c);
                    sum[key * 3 + 2] += Color.blue(c);
                }
        }
        int best = 0;
        for (int i = 1; i < votes.length; i++)
            if (votes[i] > votes[best])
                best = i;
        float n = Math.max(1, votes[best]), R = sum[best * 3] / n, G = sum[best * 3 + 1] / n, B = sum[best * 3 + 2] / n;
        float max = 0;
        for (int i = 0; i < px.length; i++) {
            float dr = Color.red(px[i]) - R, dg = Color.green(px[i]) - G, db = Color.blue(px[i]) - B;
            out[i] = (float) Math.sqrt(0.30f * dr * dr + 0.55f * dg * dg + 0.15f * db * db) * Color.alpha(px[i]) / 255f;
            max = Math.max(max, out[i]);
        }
        max = Math.max(24f, max * 0.8f);
        int lit = 0, seen = 0;
        for (int i = 0; i < out.length; i++) {
            float v = out[i] / max;
            out[i] = v < 0.16f ? 0 : Math.min(1f, 0.30f + 0.75f * (v - 0.16f) / 0.6f) * Math.min(1f, (v - 0.16f) / 0.08f);
            if (out[i] > 0.3f)
                lit++;
            if (Color.alpha(px[i]) > 128)
                seen++;
        }
        // No plain ground (a photo, a gradient): the whole picture in tones.
        if (lit > seen * 0.70f || lit < seen * 0.01f)
            tones(px, out);
        return out;
    }

    /** Coverage of the layer, light parts full and dark parts fainter. */
    private static void tones(int[] px, float[] out) {
        int[] many = new int[256];
        int all = 0;
        for (int c : px)
            if (Color.alpha(c) > 128) {
                many[lum(c)]++;
                all++;
            }
        int lo = 0, hi = 255, count = 0;
        for (; lo < 255 && (count += many[lo]) < all * 0.04f; lo++)
            ;
        count = 0;
        for (; hi > 0 && (count += many[hi]) < all * 0.04f; hi--)
            ;
        float span = hi - lo;
        for (int i = 0; i < px.length; i++) {
            float v = span < 28 ? 1f : Math.max(0f, Math.min(1f, (lum(px[i]) - lo) / span));
            out[i] = Color.alpha(px[i]) / 255f * (0.36f + 0.64f * v);
        }
    }

    /** True when the symbol stands on one colour, so that it can be told apart from it. */
    private static boolean plain(Drawable back) {
        if (back == null)
            return false;
        int[] px = layer(back, false), lo = { 255, 255, 255 }, hi = { 0, 0, 0 };
        for (int i = 0; i < px.length; i += 7) {
            if (Color.alpha(px[i]) < 200)
                return false;
            int[] v = { Color.red(px[i]), Color.green(px[i]), Color.blue(px[i]) };
            for (int j = 0; j < 3; j++) {
                lo[j] = Math.min(lo[j], v[j]);
                hi[j] = Math.max(hi[j], v[j]);
            }
        }
        return Math.max(hi[0] - lo[0], Math.max(hi[1] - lo[1], hi[2] - lo[2])) < 34;
    }

    private static int lum(int c) {
        return (54 * Color.red(c) + 183 * Color.green(c) + 19 * Color.blue(c)) >> 8;
    }

    private static float share(int[] px) {
        int n = 0;
        for (int c : px)
            if (Color.alpha(c) > 128)
                n++;
        return n / (float) px.length;
    }

    /** The visible part of an adaptive icon's layer. */
    private static int[] layer(Drawable d, boolean clip) {
        Bitmap b = Bitmap.createBitmap(N, N, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        int extra = N / 4;
        Rect old = d.copyBounds();
        d.setBounds(-extra, -extra, N + extra, N + extra);
        d.draw(c);
        d.setBounds(old);
        if (clip) {
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            p.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_IN));
            Bitmap m = Bitmap.createBitmap(N, N, Bitmap.Config.ARGB_8888);
            new Canvas(m).drawRoundRect(new RectF(0, 0, N, N), N * 0.42f, N * 0.42f, new Paint(Paint.ANTI_ALIAS_FLAG));
            c.drawBitmap(m, 0, 0, p);
            m.recycle();
        }
        int[] px = new int[N * N];
        b.getPixels(px, 0, N, 0, 0, N, N);
        b.recycle();
        return px;
    }

    private static int[] whole(Drawable d) {
        if (d instanceof AdaptiveIconDrawable) {
            AdaptiveIconDrawable a = (AdaptiveIconDrawable) d;
            int[] back = a.getBackground() != null ? layer(a.getBackground(), true) : new int[N * N],
                    fore = a.getForeground() != null ? layer(a.getForeground(), true) : new int[N * N];
            for (int i = 0; i < back.length; i++) {
                float f = Color.alpha(fore[i]) / 255f;
                if (f > 0)
                    back[i] = Math.max(Color.alpha(back[i]), Color.alpha(fore[i])) << 24
                            | (Color.alpha(back[i]) == 0 ? fore[i] : SidePage.mix(back[i] | 0xFF000000,
                                    fore[i] | 0xFF000000, f)) & 0xFFFFFF;
            }
            return back;
        }
        Bitmap b = Bitmap.createBitmap(N, N, Bitmap.Config.ARGB_8888);
        Rect old = d.copyBounds();
        d.setBounds(0, 0, N, N);
        d.draw(new Canvas(b));
        d.setBounds(old);
        int[] px = new int[N * N];
        b.getPixels(px, 0, N, 0, 0, N, N);
        b.recycle();
        return px;
    }

    private static float contrast(int a, int b) {
        double x = light(a), y = light(b);
        return (float) ((Math.max(x, y) + 0.05) / (Math.min(x, y) + 0.05));
    }

    private static double light(int c) {
        return 0.2126 * line(Color.red(c)) + 0.7152 * line(Color.green(c)) + 0.0722 * line(Color.blue(c));
    }

    private static double line(int v) {
        double x = v / 255.0;
        return x <= 0.03928 ? x / 12.92 : Math.pow((x + 0.055) / 1.055, 2.4);
    }
}
