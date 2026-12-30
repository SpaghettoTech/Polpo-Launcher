package io.github.spaghettotech.polpo;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;

/**
 * Small state indicators for the customisation panel rows: a switch for
 * on/off options and a radio dot for single-choice lists. They replace the
 * old text prefixes (a check mark or an empty circle in front of the label),
 * which looked like plain text and did not use the accent colour.
 */
public class PanelIndicatorDrawable extends Drawable {

    public static final int SWITCH = 0;
    public static final int RADIO = 1;

    private final int kind;
    private final boolean on;
    private final int accent;
    private final int idle;
    private final float density;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();

    public PanelIndicatorDrawable(int kind, boolean on, int accent, int idle, float density) {
        this.kind = kind;
        this.on = on;
        this.accent = accent;
        this.idle = idle;
        this.density = density;
    }

    private float dp(float v) {
        return v * density;
    }

    @Override
    public int getIntrinsicWidth() {
        return Math.round(dp(kind == SWITCH ? 36 : 18));
    }

    @Override
    public int getIntrinsicHeight() {
        return Math.round(dp(kind == SWITCH ? 20 : 18));
    }

    private static int withAlpha(int color, int alpha) {
        return (color & 0x00FFFFFF) | ((alpha & 0xFF) << 24);
    }

    @Override
    public void draw(Canvas canvas) {
        android.graphics.Rect b = getBounds();
        float cx = b.exactCenterX();
        float cy = b.exactCenterY();
        if (LcdSkin.painted(LcdSkin.active)) {
            SkinArt.indicator(canvas, cx, cy, kind == SWITCH, on, accent);
            return;
        }
        if (LcdSkin.lcd()) {
            drawLcd(canvas, cx, cy);
            return;
        }
        if (kind == SWITCH) {
            float w = dp(34);
            float h = dp(18);
            rect.set(cx - w / 2f, cy - h / 2f, cx + w / 2f, cy + h / 2f);
            float r = h / 2f;
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(on ? withAlpha(accent, 0x70) : withAlpha(idle, 0x22));
            canvas.drawRoundRect(rect, r, r, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dp(1.2f));
            paint.setColor(on ? withAlpha(accent, 0xFF) : withAlpha(idle, 0x70));
            canvas.drawRoundRect(rect, r, r, paint);
            float knobR = h / 2f - dp(3);
            float kx = on ? rect.right - dp(3) - knobR : rect.left + dp(3) + knobR;
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(on ? withAlpha(accent, 0xFF) : withAlpha(idle, 0xB0));
            canvas.drawCircle(kx, cy, knobR, paint);
        } else {
            float r = dp(8);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dp(1.6f));
            paint.setColor(on ? withAlpha(accent, 0xFF) : withAlpha(idle, 0x80));
            canvas.drawCircle(cx, cy, r, paint);
            if (on) {
                paint.setStyle(Paint.Style.FILL);
                canvas.drawCircle(cx, cy, r - dp(3.6f), paint);
            }
        }
    }

    /** Square slide switch and check box of the LCD skins. */
    private void drawLcd(Canvas canvas, float cx, float cy) {
        float w = dp(kind == SWITCH ? 32 : 16);
        float h = dp(16);
        rect.set(cx - w / 2f, cy - h / 2f, cx + w / 2f, cy + h / 2f);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(dp(2));
        paint.setColor(withAlpha(idle, on ? 0xFF : 0x90));
        canvas.drawRect(rect, paint);
        if (kind == RADIO && !on)
            return;
        paint.setStyle(Paint.Style.FILL);
        float in = dp(4);
        float knob = h - 2 * in;
        if (kind == RADIO)
            canvas.drawRect(rect.left + in, rect.top + in, rect.right - in, rect.bottom - in, paint);
        else if (on)
            canvas.drawRect(cx - dp(4), rect.top + in, rect.right - in, rect.bottom - in, paint);
        else
            canvas.drawRect(rect.left + in, rect.top + in, rect.left + in + knob, rect.bottom - in, paint);
    }

    @Override
    public void setAlpha(int alpha) {
        paint.setAlpha(alpha);
    }

    @Override
    public void setColorFilter(ColorFilter colorFilter) {
        paint.setColorFilter(colorFilter);
    }

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
