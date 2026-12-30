package io.github.spaghettotech.polpo;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;

import java.io.File;
import java.io.FileOutputStream;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * One-shot blur of a still picture (1.18.7): the static wallpaper and the
 * video poster are blurred ONCE on a background thread at the chosen
 * strength and then shown like any other image. Nothing runs per frame, so
 * drags and scrolls cost exactly what they cost without the blur.
 *
 * <p>The result is small (each pixel covers 2-8 screen pixels, depending on
 * the strength: the picture is blurred anyway) and is stretched with
 * bilinear filtering, the same way the previous per-frame copy was.
 */
final class StillBlur {

    private static final ExecutorService EXEC = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "polpo-stillblur");
        t.setPriority(Thread.NORM_PRIORITY - 1);
        return t;
    });

    private StillBlur() {
    }

    static void run(Runnable r) {
        EXEC.execute(r);
    }

    /**
     * Blurs {@code src} as it looks on screen: {@code displayScale} screen
     * pixels per source pixel, a Gaussian of {@code sigmaScreen} screen
     * pixels. Same aspect ratio as {@code src}. Background thread.
     */
    static Bitmap blur(Bitmap src, float sigmaScreen, float displayScale) {
        if (src == null || src.isRecycled() || sigmaScreen <= 0.3f || displayScale <= 0f)
            return null;
        int div = Math.max(2, Math.min(8, Math.round(sigmaScreen / 3f)));
        float small = displayScale / div;
        int w = Math.max(8, Math.round(src.getWidth() * small));
        int h = Math.max(8, Math.round(src.getHeight() * small));
        Bitmap out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);
        Paint p = new Paint(Paint.FILTER_BITMAP_FLAG);
        // Downscale in halving steps (each one a proper 2x2 average) so fine
        // detail does not alias before the blur.
        Bitmap cur = src;
        while (cur.getWidth() / 2 >= w * 2 && cur.getHeight() / 2 >= h * 2) {
            Bitmap half = Bitmap.createScaledBitmap(cur, cur.getWidth() / 2, cur.getHeight() / 2, true);
            if (cur != src)
                cur.recycle();
            cur = half;
        }
        c.drawBitmap(cur, null, new Rect(0, 0, w, h), p);
        if (cur != src)
            cur.recycle();
        int[] px = new int[w * h];
        out.getPixels(px, 0, w, 0, 0, w, h);
        float sigmaSmall = sigmaScreen / div;
        int radius = Math.max(1, Math.round(sigmaSmall - 0.5f));
        GlassEffect.blur(px, w, h, radius);
        for (int i = 0; i < px.length; i++)
            px[i] |= 0xFF000000;
        out.setPixels(px, 0, w, 0, 0, w, h);
        return out;
    }

    /** Cached result for {@code key}, or null. Background thread. */
    static Bitmap readCache(File dir, String key) {
        try {
            File f = new File(dir, fileName(key));
            if (!f.exists() || f.length() == 0)
                return null;
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inPreferredConfig = Bitmap.Config.ARGB_8888;
            return BitmapFactory.decodeFile(f.getAbsolutePath(), o);
        } catch (Throwable t) {
            return null;
        }
    }

    /** Stores the result; only the latest one is kept. Background thread. */
    static void writeCache(File dir, String key, Bitmap bmp) {
        if (bmp == null)
            return;
        try {
            if (!dir.exists())
                dir.mkdirs();
            String name = fileName(key);
            File[] old = dir.listFiles();
            if (old != null) {
                for (File f : old) {
                    if (!f.getName().equals(name))
                        f.delete();
                }
            }
            File tmp = new File(dir, name + ".tmp");
            try (FileOutputStream os = new FileOutputStream(tmp)) {
                bmp.compress(Bitmap.CompressFormat.JPEG, 92, os);
            }
            tmp.renameTo(new File(dir, name));
        } catch (Throwable ignored) {
        }
    }

    private static String fileName(String key) {
        return "bg_" + Integer.toHexString(key.hashCode()) + "_" + key.length() + ".jpg";
    }
}
