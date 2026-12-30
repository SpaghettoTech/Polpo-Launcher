package io.github.spaghettotech.polpo;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.drawable.GradientDrawable;
import android.util.AttributeSet;
import android.view.Gravity;
import androidx.appcompat.widget.AppCompatTextView;

/**
 * Circular media play/pause control.
 *
 * <p>The icon is drawn geometrically instead of using a font glyph, so the
 * triangle/bars are always optically centred inside the circle regardless of
 * the device font. Both the circle and the icon use the launcher text colour,
 * which is kept in sync by {@link #setTextColor(int)} (the global text-colour
 * sweep calls it like it does for every other TextView).</p>
 */
public class MediaPlayPauseView extends AppCompatTextView {
    private final Path trianglePath = new Path();

    private boolean playing = false;
    private int iconColor = Color.WHITE;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

    public MediaPlayPauseView(Context context) {
        super(context);
        init();
    }

    public MediaPlayPauseView(Context context, AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    public MediaPlayPauseView(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init();
    }

    private void init() {
        setGravity(Gravity.CENTER);
        setIncludeFontPadding(false);
        setPadding(0, 0, 0, 0);
        setText("");
        paint.setStyle(Paint.Style.FILL);
        applyBackground();
    }

    public void setPlaying(boolean playing) {
        if (this.playing != playing) {
            this.playing = playing;
            invalidate();
        }
    }

    public boolean isPlaying() {
        return playing;
    }

    @Override
    public void setTextColor(int color) {
        iconColor = color;
        applyBackground();
        invalidate();
    }

    private void applyBackground() {
        int r = Color.red(iconColor);
        int g = Color.green(iconColor);
        int b = Color.blue(iconColor);
        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.OVAL);
        bg.setColor(Color.argb(45, r, g, b));
        bg.setStroke(dp(2), iconColor);
        setBackground(bg);
    }

    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        // Deliberately no super.onDraw(): the view paints a geometric icon,
        // never a text glyph.
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) {
            return;
        }
        float cx = w / 2f;
        float cy = h / 2f;
        paint.setColor(iconColor);

        if (playing) {
            float barW = w * 0.11f;
            float barH = h * 0.36f;
            float gap = w * 0.11f;
            float top = cy - barH / 2f;
            float bottom = cy + barH / 2f;
            float left = cx - gap / 2f - barW;
            float right = cx + gap / 2f;
            float radius = barW / 2f;
            canvas.drawRoundRect(left, top, left + barW, bottom, radius, radius, paint);
            canvas.drawRoundRect(right, top, right + barW, bottom, radius, radius, paint);
        } else {
            float size = Math.min(w, h) * 0.30f;
            // A triangle looks visually left-heavy; nudge it slightly right.
            float tipX = cx + size * 0.72f;
            float baseX = cx - size * 0.52f;
            Path path = trianglePath;
            path.reset();
            path.moveTo(baseX, cy - size);
            path.lineTo(baseX, cy + size);
            path.lineTo(tipX, cy);
            path.close();
            canvas.drawPath(path, paint);
        }
    }
}
