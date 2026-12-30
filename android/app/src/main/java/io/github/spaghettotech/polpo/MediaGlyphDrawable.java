package io.github.spaghettotech.polpo;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.widget.TextView;

/**
 * Geometric media transport icon (play, pause, previous, next).
 *
 * The Unicode glyphs used before (U+25B6, U+23EE, U+23ED) have an emoji
 * presentation on most Android builds, so they were drawn as coloured emoji
 * and ignored the launcher's text colour. This drawable paints the shape
 * itself and always uses the host TextView's current text colour, so every
 * theme change (which calls setTextColor) recolours the icon automatically.
 */
public class MediaGlyphDrawable extends Drawable {

    public static final int PLAY = 0;
    public static final int PAUSE = 1;
    public static final int PREV = 2;
    public static final int NEXT = 3;

    private final TextView host;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private int type;
    private float sizeFraction = 0.42f;
    private int alpha = 255;

    public MediaGlyphDrawable(TextView host, int type) {
        this.host = host;
        this.type = type;
        paint.setStyle(Paint.Style.FILL);
        paint.setStrokeJoin(Paint.Join.ROUND);
    }

    /** Installs the icon on a TextView, clearing any text glyph it showed. */
    public static MediaGlyphDrawable apply(TextView tv, int type, float sizeFraction) {
        if (tv == null)
            return null;
        tv.setText("");
        MediaGlyphDrawable d;
        if (tv.getForeground() instanceof MediaGlyphDrawable) {
            d = (MediaGlyphDrawable) tv.getForeground();
            d.setType(type);
        } else {
            d = new MediaGlyphDrawable(tv, type);
            tv.setForeground(d);
        }
        d.sizeFraction = sizeFraction;
        d.invalidateSelf();
        return d;
    }

    public void setType(int type) {
        if (this.type != type) {
            this.type = type;
            invalidateSelf();
        }
    }

    public int getType() {
        return type;
    }

    @Override
    public void draw(Canvas canvas) {
        Rect b = getBounds();
        if (b.width() <= 0 || b.height() <= 0)
            return;
        int color = host != null ? host.getCurrentTextColor() : 0xFFFFFFFF;
        int a = Math.round(((color >>> 24) & 0xFF) * (alpha / 255f));
        paint.setColor((color & 0x00FFFFFF) | (a << 24));

        float s = Math.min(b.width(), b.height()) * sizeFraction;
        float cx = b.exactCenterX();
        float cy = b.exactCenterY();
        float half = s / 2f;
        float r = Math.max(1f, s * 0.08f);
        path.reset();
        switch (type) {
            case PAUSE: {
                float barW = s * 0.30f;
                float gap = s * 0.22f;
                canvas.drawRoundRect(cx - gap / 2f - barW, cy - half, cx - gap / 2f, cy + half, r, r, paint);
                canvas.drawRoundRect(cx + gap / 2f, cy - half, cx + gap / 2f + barW, cy + half, r, r, paint);
                return;
            }
            case PREV: {
                float barW = s * 0.16f;
                float left = cx - half;
                canvas.drawRoundRect(left, cy - half, left + barW, cy + half, r, r, paint);
                path.moveTo(cx + half, cy - half);
                path.lineTo(left + barW + s * 0.04f, cy);
                path.lineTo(cx + half, cy + half);
                path.close();
                canvas.drawPath(path, paint);
                return;
            }
            case NEXT: {
                float barW = s * 0.16f;
                float right = cx + half;
                canvas.drawRoundRect(right - barW, cy - half, right, cy + half, r, r, paint);
                path.moveTo(cx - half, cy - half);
                path.lineTo(right - barW - s * 0.04f, cy);
                path.lineTo(cx - half, cy + half);
                path.close();
                canvas.drawPath(path, paint);
                return;
            }
            case PLAY:
            default: {
                // Optical centring: a triangle looks left-heavy when its box
                // is centred, so shift it right by a small fraction.
                float shift = s * 0.08f;
                path.moveTo(cx - half * 0.86f + shift, cy - half);
                path.lineTo(cx + half + shift, cy);
                path.lineTo(cx - half * 0.86f + shift, cy + half);
                path.close();
                canvas.drawPath(path, paint);
            }
        }
    }

    @Override
    public void setAlpha(int alpha) {
        this.alpha = alpha;
        invalidateSelf();
    }

    @Override
    public void setColorFilter(ColorFilter colorFilter) {
        paint.setColorFilter(colorFilter);
        invalidateSelf();
    }

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
