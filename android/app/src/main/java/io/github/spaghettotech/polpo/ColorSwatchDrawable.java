package io.github.spaghettotech.polpo;

import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Matrix;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;

/**
 * Colour swatch for the colour editors. Translucent colours sit on a
 * checkerboard so their opacity is visible, and an optional "before" colour
 * fills the left half so the user sees the change they are making.
 */
public class ColorSwatchDrawable extends Drawable {
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint check = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF box = new RectF();
    private final RectF ringRect = new RectF();
    private final Matrix checkerMatrix = new Matrix();
    private BitmapShader checkerShader;
    private Bitmap checkerShaderBitmap;
    private final float density;
    private int color;
    private Integer before;
    private boolean circle;
    private float radiusDp = 8f;
    private int ringColor = 0x40FFFFFF;
    private float ringDp = 1f;
    private int selectedColor = 0;

    public ColorSwatchDrawable(int color, boolean circle, float density) {
        this.color = color;
        this.circle = circle;
        this.density = density;
        ring.setStyle(Paint.Style.STROKE);
    }

    public ColorSwatchDrawable setColor(int c) {
        color = c;
        invalidateSelf();
        return this;
    }

    public ColorSwatchDrawable setBefore(Integer c) {
        before = c;
        invalidateSelf();
        return this;
    }

    public ColorSwatchDrawable setRadiusDp(float r) {
        radiusDp = r;
        invalidateSelf();
        return this;
    }

    public ColorSwatchDrawable setRing(int c, float widthDp) {
        ringColor = c;
        ringDp = widthDp;
        invalidateSelf();
        return this;
    }

    /** Draws an outer selection ring in this colour (0 = none). */
    public ColorSwatchDrawable setSelected(int c) {
        selectedColor = c;
        invalidateSelf();
        return this;
    }

    /**
     * The checkerboard is a repeating 2x2-cell bitmap shader: one draw call
     * instead of one rectangle per cell, and no path clip. A path clip forces
     * the renderer onto its slow clipping path on every frame a list of
     * swatches scrolls.
     */
    private static Bitmap checkerBitmap;
    private static int checkerCell = -1;

    private static synchronized Bitmap checker(int cell) {
        if (checkerBitmap == null || checkerCell != cell) {
            Bitmap b = Bitmap.createBitmap(cell * 2, cell * 2, Bitmap.Config.ARGB_8888);
            b.eraseColor(0xFFE8E8E8);
            Canvas c = new Canvas(b);
            Paint p = new Paint();
            p.setColor(0xFFB8B8B8);
            c.drawRect(0, 0, cell, cell, p);
            c.drawRect(cell, cell, cell * 2, cell * 2, p);
            checkerBitmap = b;
            checkerCell = cell;
        }
        return checkerBitmap;
    }

    @Override
    public void draw(Canvas canvas) {
        Rect b = getBounds();
        if (b.isEmpty())
            return;
        float inset = selectedColor != 0 ? 3f * density : 0f;
        box.set(b.left + inset, b.top + inset, b.right - inset, b.bottom - inset);
        float r = circle ? Math.min(box.width(), box.height()) / 2f : radiusDp * density;

        if (Color.alpha(color) < 255 || (before != null && Color.alpha(before) < 255)) {
            int cell = Math.max(3, Math.round(5f * density));
            Bitmap cb = checker(cell);
            if (checkerShader == null || checkerShaderBitmap != cb) {
                checkerShader = new BitmapShader(cb, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT);
                checkerShaderBitmap = cb;
            }
            checkerMatrix.setTranslate(box.left, box.top);
            checkerShader.setLocalMatrix(checkerMatrix);
            check.setShader(checkerShader);
            canvas.drawRoundRect(box, r, r, check);
        }
        fill.setStyle(Paint.Style.FILL);
        if (before != null) {
            int save = canvas.save();
            canvas.clipRect(box.left, box.top, box.centerX(), box.bottom);
            fill.setColor(before);
            canvas.drawRoundRect(box, r, r, fill);
            canvas.restoreToCount(save);
            save = canvas.save();
            canvas.clipRect(box.centerX(), box.top, box.right, box.bottom);
            fill.setColor(color);
            canvas.drawRoundRect(box, r, r, fill);
            canvas.restoreToCount(save);
        } else {
            fill.setColor(color);
            canvas.drawRoundRect(box, r, r, fill);
        }

        if (ringDp > 0f && Color.alpha(ringColor) > 0) {
            float w = ringDp * density;
            ring.setStrokeWidth(w);
            ring.setColor(ringColor);
            ringRect.set(box.left + w / 2f, box.top + w / 2f,
                    box.right - w / 2f, box.bottom - w / 2f);
            float rad = Math.max(0f, r - w / 2f);
            canvas.drawRoundRect(ringRect, rad, rad, ring);
        }
        if (selectedColor != 0) {
            float w = 1.8f * density;
            ring.setStrokeWidth(w);
            ring.setColor(selectedColor);
            ringRect.set(b.left + w / 2f, b.top + w / 2f,
                    b.right - w / 2f, b.bottom - w / 2f);
            float rad = circle ? Math.min(ringRect.width(), ringRect.height()) / 2f : r + inset - w / 2f;
            canvas.drawRoundRect(ringRect, rad, rad, ring);
        }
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
