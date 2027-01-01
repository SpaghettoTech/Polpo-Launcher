package io.github.spaghettotech.polpo;

import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.ComposeShader;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.PorterDuff;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;

/**
 * What a side screen is made of (1.26.0): the same material as the widgets and
 * the floating windows. A plain theme is a colour. With Glass, or a theme with
 * a texture, it is one ready picture, so showing it costs one image however it
 * was made. The glass takes the newest blurred frame of the wallpaper each time
 * it is drawn (1.30.0), so an animated wallpaper goes on behind it.
 */
final class SideSurface {

    /** Average colour: what the inks on top are measured against. */
    final int color;
    /** Fill where no picture exists; translucent over a system wallpaper. */
    final int fill;
    final Bitmap image;
    /** The person's own picture without the colour of the theme over it, or null. */
    final Bitmap raw;
    /** Glass: follows the wallpaper. */
    final boolean live;

    SideSurface(int fill, Bitmap image) {
        this(fill, image, false);
    }

    /** The person's own background: the picture as it is shown, and as it was before. */
    SideSurface(int fill, Bitmap image, Bitmap raw) {
        this(fill, image, false, raw);
    }

    SideSurface(int fill, Bitmap image, boolean live) {
        this(fill, image, live, null);
    }

    private SideSurface(int fill, Bitmap image, boolean live, Bitmap raw) {
        this.raw = raw;
        this.live = live && image != null;
        this.fill = fill;
        this.image = image;
        color = image == null ? fill | 0xFF000000 : average(image);
    }

    boolean plain() {
        return image == null && Color.alpha(fill) == 255;
    }

    /** Lets the home show through, so the two must not lie on each other. */
    boolean seeThrough() {
        return image == null && Color.alpha(fill) < 255;
    }

    private static int average(Bitmap b) {
        long r = 0, g = 0, l = 0;
        int n = 0;
        for (int y = 0; y < 12; y++)
            for (int x = 0; x < 8; x++, n++) {
                int c = b.getPixel((2 * x + 1) * b.getWidth() / 16, (2 * y + 1) * b.getHeight() / 24);
                r += Color.red(c);
                g += Color.green(c);
                l += Color.blue(c);
            }
        return Color.rgb((int) (r / n), (int) (g / n), (int) (l / n));
    }

    private Shader shader(int w, int h) {
        BitmapShader s = new BitmapShader(image, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
        Matrix m = new Matrix();
        m.setScale(w / (float) image.getWidth(), h / (float) image.getHeight());
        s.setLocalMatrix(m);
        return s;
    }

    /** The surface, appearing or going between two heights of the screen. */
    Shader fade(int w, int h, float y0, float y1, boolean goes) {
        int a = image == null ? color : 0xFFFFFFFF, z = a & 0xFFFFFF;
        LinearGradient g = new LinearGradient(0, y0, 0, y1, goes ? a : z, goes ? z : a, Shader.TileMode.CLAMP);
        return image == null ? g : new ComposeShader(shader(w, h), g, PorterDuff.Mode.DST_IN);
    }

    Drawable drawable() {
        Drawable d = new Art();
        if (live)
            GlassEffect.live(d);
        return d;
    }

    private final Paint still = new Paint(Paint.FILTER_BITMAP_FLAG);

    private void drawLive(Canvas c, int w, int h) {
        if (GlassEffect.drawWhole(c, w, h)) {
            still.setShader(null);
            still.setColor(fill);
        } else
            still.setShader(shader(w, h));
        c.drawRect(0, 0, w, h, still);
    }

    private final Paint edge = new Paint();

    /** The living surface again over y0..y1, going out towards one side. */
    void veil(Canvas c, int w, int h, float y0, float y1, float soft, boolean goes) {
        int save = c.saveLayer(0, y0, w, y1, null);
        drawLive(c, w, h);
        edge.setXfermode(new android.graphics.PorterDuffXfermode(PorterDuff.Mode.DST_IN));
        edge.setShader(goes ? new LinearGradient(0, y1 - soft, 0, y1, 0xFF000000, 0, Shader.TileMode.CLAMP)
                : new LinearGradient(0, y0, 0, y0 + soft, 0, 0xFF000000, Shader.TileMode.CLAMP));
        c.drawRect(0, y0, w, y1, edge);
        c.restoreToCount(save);
    }

    private final class Art extends Drawable {
        private final Paint p = new Paint(Paint.FILTER_BITMAP_FLAG);

        @Override
        protected void onBoundsChange(android.graphics.Rect b) {
            if (image != null && !b.isEmpty())
                p.setShader(shader(b.width(), b.height()));
            else
                p.setColor(fill);
        }

        @Override
        public void draw(Canvas c) {
            if (live)
                drawLive(c, getBounds().width(), getBounds().height());
            else
                c.drawRect(getBounds(), p);
        }

        @Override
        public void setAlpha(int alpha) {
        }

        @Override
        public void setColorFilter(ColorFilter f) {
        }

        @Override
        public int getOpacity() {
            return seeThrough() ? PixelFormat.TRANSLUCENT : PixelFormat.OPAQUE;
        }
    }
}
