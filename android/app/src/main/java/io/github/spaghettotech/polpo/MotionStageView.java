package io.github.spaghettotech.polpo;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;

/** Small stage where a miniature window plays the chosen motion (1.22.0). */
final class MotionStageView extends FrameLayout {

    private final Mini mini;
    private int accent;

    MotionStageView(Context context) {
        super(context);
        mini = new Mini(context);
        float d = getResources().getDisplayMetrics().density;
        addView(mini, new LayoutParams(Math.round(150 * d), Math.round(112 * d), Gravity.CENTER));
        setClipToOutline(true);
    }

    void setColors(int text, int accent, int window, int floor, float corner) {
        this.accent = accent;
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(floor);
        bg.setCornerRadius(corner);
        setBackground(bg);
        mini.set(text, accent, window | 0xFF000000);
    }

    private final Runnable back = this::comeBack;
    private float speed = 1f;

    /** Plays an entrance, or an exit after which the window comes back. */
    void play(String style, boolean leaves, int side, float speed) {
        if (!isAttachedToWindow() || mini.getWidth() == 0)
            return;
        this.speed = speed;
        removeCallbacks(back);
        WindowMotion.cancel(mini);
        mini.setVisibility(VISIBLE);
        if (leaves)
            WindowMotion.play(mini, style, false, side, speed, accent, mini.outline(), null, () -> {
                mini.setVisibility(INVISIBLE);
                postDelayed(back, 420L);
            });
        else {
            mini.setVisibility(INVISIBLE);
            postDelayed(() -> {
                mini.setVisibility(VISIBLE);
                WindowMotion.play(mini, style, true, side, speed, accent, mini.outline(), null, null);
            }, 160L);
        }
    }

    private void comeBack() {
        mini.setVisibility(VISIBLE);
        WindowMotion.play(mini, "smooth", true, 1, speed, accent, mini.outline(), null, null);
    }

    @Override
    protected void onDetachedFromWindow() {
        removeCallbacks(back);
        WindowMotion.cancel(mini);
        super.onDetachedFromWindow();
    }

    /** The miniature: a title bar and a few lines of text. */
    private static final class Mini extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();
        private final RectF r = new RectF();
        private int text, accent, window;

        Mini(Context c) {
            super(c);
        }

        void set(int text, int accent, int window) {
            this.text = text;
            this.accent = accent;
            this.window = window;
            invalidate();
        }

        Path outline() {
            float d = getResources().getDisplayMetrics().density;
            r.set(d, d, getWidth() - d, getHeight() - d);
            path.reset();
            if (LcdSkin.on())
                LcdSkin.framePath(LcdSkin.active, path, r, false);
            else
                path.addRoundRect(r, 12 * d, 12 * d, Path.Direction.CW);
            return path;
        }

        @Override
        protected void onDraw(Canvas c) {
            float d = getResources().getDisplayMetrics().density, w = getWidth(), h = getHeight();
            Path o = outline();
            p.setStyle(Paint.Style.FILL);
            p.setColor(window);
            c.drawPath(o, p);
            if (LcdSkin.on())
                LcdSkin.drawSurface(c, o, o, p, true);
            int save = c.save();
            c.clipPath(o);
            p.setStyle(Paint.Style.FILL);
            p.setShader(null);
            p.setColor(LcdSkin.on() ? LcdSkin.titleBg(LcdSkin.active) : LcdSkin.alpha(accent, 0x38));
            c.drawRect(0, 0, w, 26 * d, p);
            p.setColor(LcdSkin.on() ? LcdSkin.titleFg(LcdSkin.active) : text);
            c.drawRoundRect(14 * d, 11 * d, 62 * d, 16 * d, 2.5f * d, 2.5f * d, p);
            c.drawCircle(w - 20 * d, 13.5f * d, 3.5f * d, p);
            p.setColor(LcdSkin.alpha(text, 0x60));
            float[] len = { 0.70f, 0.82f, 0.55f };
            for (int i = 0; i < 3; i++)
                c.drawRoundRect(14 * d, (38 + i * 13) * d, 14 * d + (w - 32 * d) * len[i], (43 + i * 13) * d,
                        2.5f * d, 2.5f * d, p);
            p.setColor(accent);
            c.drawRoundRect(14 * d, 82 * d, 62 * d, 98 * d, 5 * d, 5 * d, p);
            c.restoreToCount(save);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(1.6f * d);
            p.setColor(LcdSkin.on() ? LcdSkin.ink() : LcdSkin.alpha(text, 0x80));
            c.drawPath(o, p);
        }
    }

    /** One style in the grid: a pictogram of the motion and its name. */
    static final class Cell extends View {
        private final String style, label;
        private final boolean chosen;
        private final int text, accent;
        private final float corner, d;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path q = new Path();
        private final RectF r = new RectF();

        Cell(Context c, String style, String label, Typeface face, boolean chosen, int text, int accent, float corner) {
            super(c);
            this.style = style;
            this.label = label;
            this.chosen = chosen;
            this.text = text;
            this.accent = accent;
            this.corner = corner;
            d = getResources().getDisplayMetrics().density;
            p.setTypeface(chosen ? Typeface.create(face, Typeface.BOLD) : face);
            setClickable(true);
            setSelected(chosen);
            setContentDescription(label + (chosen ? ", selected" : ""));
        }

        private void box(Canvas c, float l, float t, float rr, float b, int alpha, boolean fill) {
            p.setStyle(fill ? Paint.Style.FILL : Paint.Style.STROKE);
            p.setColor(LcdSkin.alpha(accent, alpha));
            r.set(l * d, t * d, rr * d, b * d);
            c.drawRoundRect(r, 2.5f * d, 2.5f * d, p);
        }

        private void line(Canvas c, float x0, float y0, float x1, float y1) {
            c.drawLine(x0 * d, y0 * d, x1 * d, y1 * d, p);
        }

        @Override
        protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight();
            r.set(d, d, w - d, h - d);
            p.setStyle(Paint.Style.FILL);
            p.setColor(chosen ? LcdSkin.alpha(accent, 0x30) : LcdSkin.alpha(text, 0x0E));
            c.drawRoundRect(r, corner, corner, p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth((chosen ? 2f : 1f) * d);
            p.setColor(chosen ? accent : LcdSkin.alpha(text, 0x40));
            c.drawRoundRect(r, corner, corner, p);

            p.setStyle(Paint.Style.FILL);
            p.setColor(text);
            p.setTextAlign(Paint.Align.CENTER);
            p.setTextSize(12 * getResources().getDisplayMetrics().scaledDensity);
            float tw = p.measureText(label);
            if (tw > w - 8 * d)
                p.setTextSize(p.getTextSize() * (w - 8 * d) / tw);
            c.drawText(label, w / 2f, h - 8 * d, p);

            // Pictogram, 44 x 34 dp.
            c.save();
            c.translate(w / 2f - 22 * d, 7 * d);
            p.setStrokeWidth(1.7f * d);
            p.setStrokeCap(Paint.Cap.ROUND);
            switch (style) {
                case WindowMotion.AUTO:
                    p.setStyle(Paint.Style.FILL);
                    int[] dots = { accent, LcdSkin.alpha(accent, 0x90), LcdSkin.alpha(text, 0x90) };
                    for (int i = 0; i < 3; i++) {
                        p.setColor(dots[i]);
                        c.drawCircle((13 + i * 9) * d, (i == 1 ? 12 : 21) * d, 6.5f * d, p);
                    }
                    break;
                case "smooth":
                    box(c, 12, 15, 32, 31, 0x50, false);
                    box(c, 9, 4, 35, 25, 0xFF, false);
                    break;
                case "zoom":
                    box(c, 15, 11, 29, 21, 0xFF, true);
                    box(c, 8, 4, 36, 28, 0xFF, false);
                    line(c, 3, 2, 5, 4);
                    line(c, 41, 2, 39, 4);
                    line(c, 3, 30, 5, 28);
                    line(c, 41, 30, 39, 28);
                    break;
                case "slide":
                    box(c, 4, 5, 26, 27, 0xFF, false);
                    line(c, 31, 10, 42, 10);
                    line(c, 31, 16, 38, 16);
                    line(c, 31, 22, 42, 22);
                    break;
                case "fold":
                    p.setStyle(Paint.Style.STROKE);
                    p.setColor(accent);
                    line(c, 8, 4, 36, 4);
                    line(c, 8, 4, 12, 17);
                    line(c, 36, 4, 32, 17);
                    line(c, 12, 17, 32, 17);
                    line(c, 12, 17, 7, 29);
                    line(c, 32, 17, 37, 29);
                    line(c, 7, 29, 37, 29);
                    break;
                case "iris":
                    box(c, 6, 3, 38, 29, 0x60, false);
                    p.setStyle(Paint.Style.FILL);
                    p.setColor(accent);
                    c.drawCircle(22 * d, 16 * d, 9 * d, p);
                    break;
                case "vacuum":
                    q.reset();
                    q.moveTo(4 * d, 14 * d);
                    q.cubicTo(18 * d, 14 * d, 20 * d, 3 * d, 40 * d, 3 * d);
                    q.lineTo(40 * d, 29 * d);
                    q.cubicTo(20 * d, 29 * d, 18 * d, 18 * d, 4 * d, 18 * d);
                    q.close();
                    p.setStyle(Paint.Style.STROKE);
                    p.setColor(accent);
                    c.drawPath(q, p);
                    break;
                case "comic":
                    q.reset();
                    for (int i = 0; i < 20; i++) {
                        double a = Math.PI * i / 10;
                        float k = i % 2 == 0 ? 1f : 0.62f;
                        float x = (22 + (float) Math.cos(a) * 20 * k) * d, y = (16 + (float) Math.sin(a) * 14.5f * k) * d;
                        if (i == 0)
                            q.moveTo(x, y);
                        else
                            q.lineTo(x, y);
                    }
                    q.close();
                    p.setStyle(Paint.Style.STROKE);
                    p.setColor(accent);
                    c.drawPath(q, p);
                    break;
                case "cyber_glitch":
                    box(c, 9, 3, 33, 10, 0xFF, true);
                    box(c, 14, 12, 40, 18, 0x90, true);
                    box(c, 5, 20, 30, 29, 0xFF, true);
                    break;
                case "neon_scan":
                    box(c, 6, 3, 38, 29, 0x60, false);
                    box(c, 10, 14.5f, 34, 17.5f, 0xFF, true);
                    break;
                case "hologram":
                    q.reset();
                    q.moveTo(14 * d, 3 * d);
                    q.lineTo(32 * d, 7 * d);
                    q.lineTo(32 * d, 25 * d);
                    q.lineTo(14 * d, 29 * d);
                    q.close();
                    p.setStyle(Paint.Style.STROKE);
                    p.setColor(accent);
                    c.drawPath(q, p);
                    for (int i = 0; i < 4; i++)
                        line(c, 18, 10 + i * 4, 28, 11 + i * 3.4f);
                    break;
                case "swing":
                    line(c, 22, 2, 22, 5);
                    c.save();
                    c.rotate(-13, 22 * d, 3 * d);
                    box(c, 9, 6, 35, 27, 0xFF, false);
                    c.restore();
                    break;
                case "drop":
                    box(c, 9, 13, 35, 28, 0xFF, false);
                    p.setColor(accent);
                    line(c, 15, 3, 15, 8);
                    line(c, 22, 1, 22, 8);
                    line(c, 29, 3, 29, 8);
                    break;
                case "lift":
                    q.reset();
                    q.moveTo(13 * d, 8 * d);
                    q.lineTo(31 * d, 8 * d);
                    q.lineTo(38 * d, 26 * d);
                    q.lineTo(6 * d, 26 * d);
                    q.close();
                    p.setStyle(Paint.Style.STROKE);
                    p.setColor(accent);
                    c.drawPath(q, p);
                    break;
                case "roll":
                    box(c, 9, 3, 35, 22, 0xFF, false);
                    box(c, 7, 21, 37, 27, 0xFF, true);
                    break;
                case "wipe":
                    box(c, 6, 3, 38, 29, 0x60, false);
                    q.reset();
                    q.moveTo(6 * d, 3 * d);
                    q.lineTo(27 * d, 3 * d);
                    q.lineTo(17 * d, 29 * d);
                    q.lineTo(6 * d, 29 * d);
                    q.close();
                    p.setStyle(Paint.Style.FILL);
                    p.setColor(accent);
                    c.drawPath(q, p);
                    break;
                case "blinds":
                    for (int i = 0; i < 4; i++)
                        box(c, 7, 3 + i * 7, 37, 8.6f + i * 7 - i * 1.2f, 0xFF, true);
                    break;
                case "pixels":
                    p.setStyle(Paint.Style.FILL);
                    p.setColor(accent);
                    int[] rows = { 0b010010, 0b101001, 0b011110, 0b111111, 0b111111 };
                    for (int y = 0; y < 5; y++)
                        for (int x = 0; x < 6; x++)
                            if ((rows[y] >> x & 1) != 0)
                                c.drawRect((7 + x * 5) * d, (3 + y * 5.2f) * d, (11.3f + x * 5) * d, (7.5f + y * 5.2f) * d, p);
                    break;
                default:
                    p.setStyle(Paint.Style.STROKE);
                    p.setColor(LcdSkin.alpha(text, 0xA0));
                    c.drawCircle(22 * d, 16 * d, 11 * d, p);
                    line(c, 14.5f, 23.5f, 29.5f, 8.5f);
                    break;
            }
            c.restore();
        }
    }
}
