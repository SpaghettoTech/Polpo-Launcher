package io.github.spaghettotech.polpo;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.widget.TextView;

/**
 * Notification-history icon (a clock face with a counter-clockwise arrow).
 *
 * The old U+23F1 glyph is drawn as a coloured emoji on many Android builds,
 * so it ignored the colour of the "Notifications" label next to it. This
 * drawable paints the icon itself with the host TextView's current text
 * colour: whatever colour is applied to the button (the Notifications label
 * colour) is the colour of the icon.
 */
public class HistoryGlyphDrawable extends Drawable {

    private final TextView host;
    private final float density;
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path arrow = new Path();
    private final RectF oval = new RectF();
    private int alpha = 255;

    public HistoryGlyphDrawable(TextView host, float density) {
        this.host = host;
        this.density = density;
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeCap(Paint.Cap.ROUND);
        stroke.setStrokeJoin(Paint.Join.ROUND);
        fill.setStyle(Paint.Style.FILL);
    }

    /** Installs the icon on a TextView, replacing its text glyph. */
    public static HistoryGlyphDrawable apply(TextView tv) {
        if (tv == null)
            return null;
        tv.setText("");
        float density = tv.getResources().getDisplayMetrics().density;
        tv.setMinWidth(Math.round(44 * density));
        tv.setMinimumWidth(Math.round(44 * density));
        tv.setMinHeight(Math.round(40 * density));
        tv.setMinimumHeight(Math.round(40 * density));
        HistoryGlyphDrawable d;
        if (tv.getForeground() instanceof HistoryGlyphDrawable) {
            d = (HistoryGlyphDrawable) tv.getForeground();
        } else {
            d = new HistoryGlyphDrawable(tv, density);
            tv.setForeground(d);
        }
        d.invalidateSelf();
        return d;
    }

    @Override
    public void draw(Canvas canvas) {
        Rect b = getBounds();
        if (b.isEmpty())
            return;
        int color = host != null ? host.getCurrentTextColor() : 0xFFFFFFFF;
        int a = Math.round(((color >>> 24) & 0xFF) * (alpha / 255f));
        color = (color & 0x00FFFFFF) | (a << 24);
        stroke.setColor(color);
        fill.setColor(color);

        float size = Math.min(13f * density, Math.min(b.width(), b.height()) * 0.9f);
        float cx = b.exactCenterX();
        float cy = b.exactCenterY();
        float r = size / 2f;
        float sw = Math.max(1f, 1.5f * density);
        stroke.setStrokeWidth(sw);

        // Open circle: a gap at the upper left where the arrow starts.
        oval.set(cx - r, cy - r, cx + r, cy + r);
        canvas.drawArc(oval, 225f + 28f, 360f - 40f, false, stroke);

        // Arrow head at the gap, pointing counter-clockwise.
        double ang = Math.toRadians(225f + 28f);
        float ax = cx + (float) (Math.cos(ang) * r);
        float ay = cy + (float) (Math.sin(ang) * r);
        float h = 3.2f * density;
        arrow.reset();
        arrow.moveTo(ax - h * 0.95f, ay - h * 0.15f);
        arrow.lineTo(ax + h * 0.35f, ay - h * 0.95f);
        arrow.lineTo(ax + h * 0.25f, ay + h * 0.55f);
        arrow.close();
        canvas.drawPath(arrow, fill);

        // Clock hands.
        canvas.drawLine(cx, cy, cx, cy - r * 0.55f, stroke);
        canvas.drawLine(cx, cy, cx + r * 0.42f, cy + r * 0.22f, stroke);
    }

    @Override
    public void setAlpha(int alpha) {
        this.alpha = alpha;
        invalidateSelf();
    }

    @Override
    public void setColorFilter(ColorFilter colorFilter) {
        stroke.setColorFilter(colorFilter);
        fill.setColorFilter(colorFilter);
        invalidateSelf();
    }

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
