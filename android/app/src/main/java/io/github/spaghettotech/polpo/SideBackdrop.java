package io.github.spaghettotech.polpo;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;

/**
 * The person's own picture behind the side screens (1.46.0): the wallpaper or
 * a photo, blurred once and kept small. The colour of the theme lies over it,
 * as thick as the words need and no thicker.
 */
final class SideBackdrop {

    /** Settings: whose background, how soft, and the photo. */
    static final String KEY = "side_background", KEY_BLUR = "side_background_blur", KEY_PHOTO = "side_background_photo";
    static final int OWN = 0, WALLPAPER = 1, PHOTO = 2;
    static final String[] LABELS = { "Its own", "Wallpaper", "Photo" };
    static final String[] BLURS = { "Light", "Medium", "Strong" };
    private static final int LONG = 360;
    private static final int[] RADIUS = { 3, 8, 17 };

    private SideBackdrop() {
    }

    // Each side has its own background; what 1.46.0 stored for both is where the two start from.

    static String key(String what, int side) {
        return what + (side == 0 ? "_left" : "_right");
    }

    static int whose(android.content.SharedPreferences p, int side) {
        return p.getInt(key(KEY, side), p.getInt(KEY, OWN));
    }

    static int blur(android.content.SharedPreferences p, int side) {
        return p.getInt(key(KEY_BLUR, side), p.getInt(KEY_BLUR, 1));
    }

    static String photo(android.content.SharedPreferences p, int side) {
        return p.getString(key(KEY_PHOTO, side), p.getString(KEY_PHOTO, ""));
    }

    /** The picture filling a screen of these proportions, blurred. Background thread. */
    static Bitmap blurred(Bitmap src, int w, int h, int blur) {
        float k = LONG / (float) Math.max(w, h);
        int bw = Math.max(8, Math.round(w * k)), bh = Math.max(8, Math.round(h * k));
        Bitmap b = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888);
        // Halved step by step: details that are lost do not flicker.
        Bitmap cur = src;
        while (cur.getWidth() >= bw * 4 && cur.getHeight() >= bh * 4)
            cur = Bitmap.createScaledBitmap(cur, cur.getWidth() / 2, cur.getHeight() / 2, true);
        float s = Math.max(bw / (float) cur.getWidth(), bh / (float) cur.getHeight());
        int cw = Math.max(1, Math.round(bw / s)), ch = Math.max(1, Math.round(bh / s));
        int x = (cur.getWidth() - cw) / 2, y = (cur.getHeight() - ch) / 2;
        Canvas c = new Canvas(b);
        c.drawColor(0xFF000000);
        c.drawBitmap(cur, new Rect(x, y, x + cw, y + ch), new Rect(0, 0, bw, bh), new Paint(Paint.FILTER_BITMAP_FLAG));
        CalendarArt.soften(b, RADIUS[Math.max(0, Math.min(RADIUS.length - 1, blur))]);
        return b;
    }

    /** The same picture under the colour of the theme: text can be read on every part of it. */
    static Bitmap veiled(Bitmap raw, int bg, int text) {
        int w = raw.getWidth(), h = raw.getHeight(), n = (h + 7) / 8;
        int[] v = new int[w * h];
        raw.getPixels(v, 0, w, 0, 0, w, h);
        bg |= 0xFF000000;
        text |= 0xFF000000;
        float good = Math.min(6.5f, SidePage.contrast(text, bg) * 0.8f);
        float[] need = new float[n];
        for (int i = 0; i < n; i++) {
            need[i] = 0.34f;
            for (int x = 0; x < w; x += 6)
                while (need[i] < 0.94f && SidePage.contrast(text, SidePage.mix(v[Math.min(h - 1, i * 8) * w + x], bg, need[i])) < good)
                    need[i] += 0.02f;
        }
        // Without steps, and nowhere thinner than it must be.
        final int r = 5;
        float[] wide = new float[n], soft = new float[n];
        for (int i = 0; i < n; i++)
            for (int j = -r; j <= r; j++)
                wide[i] = Math.max(wide[i], need[Math.max(0, Math.min(n - 1, i + j))]);
        for (int i = 0; i < n; i++) {
            for (int j = -r; j <= r; j++)
                soft[i] += wide[Math.max(0, Math.min(n - 1, i + j))];
            soft[i] /= 2 * r + 1;
        }
        for (int y = 0; y < h; y++) {
            float f = y / 8f;
            int i = Math.min(n - 1, (int) f), j = Math.min(n - 1, i + 1);
            float a = soft[i] + (soft[j] - soft[i]) * (f - i);
            for (int x = 0; x < w; x++)
                v[y * w + x] = SidePage.mix(v[y * w + x], bg, a) | 0xFF000000;
        }
        return Bitmap.createBitmap(v, w, h, Bitmap.Config.ARGB_8888);
    }
}
