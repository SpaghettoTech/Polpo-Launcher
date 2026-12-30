package io.github.spaghettotech.polpo;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;

/** Push-pin glyph for widget headers: filled when pinned, outlined when free. */
public class PinGlyphDrawable extends Drawable {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final float density;
    private boolean pinned;
    private int color;

    public PinGlyphDrawable(float density) {
        this.density = density;
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
    }

    public void setState(boolean pinned, int color) {
        this.pinned = pinned;
        this.color = color;
        invalidateSelf();
    }

    @Override
    public void draw(Canvas canvas) {
        Rect b = getBounds();
        float size = Math.min(b.width(), b.height()) * 0.62f;
        float cx = b.exactCenterX();
        float cy = b.exactCenterY();
        int save = canvas.save();
        canvas.translate(cx, cy);
        // A free pin leans over; a pinned one stands straight.
        canvas.rotate(pinned ? 0f : 40f);
        float u = size / 10f;
        path.reset();
        // Head (cap), body and collar of the pin, pointing down.
        path.moveTo(-2.2f * u, -5f * u);
        path.lineTo(2.2f * u, -5f * u);
        path.lineTo(1.6f * u, -1.2f * u);
        path.lineTo(3.4f * u, 0.8f * u);
        path.lineTo(-3.4f * u, 0.8f * u);
        path.lineTo(-1.6f * u, -1.2f * u);
        path.close();
        paint.setColor(color);
        paint.setStrokeWidth(Math.max(1f, 1.3f * density));
        paint.setStyle(pinned ? Paint.Style.FILL_AND_STROKE : Paint.Style.STROKE);
        canvas.drawPath(path, paint);
        paint.setStyle(Paint.Style.STROKE);
        canvas.drawLine(0f, 0.8f * u, 0f, 5.2f * u, paint);
        canvas.restoreToCount(save);
    }

    @Override
    public void setAlpha(int alpha) {
    }

    @Override
    public void setColorFilter(ColorFilter cf) {
    }

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
