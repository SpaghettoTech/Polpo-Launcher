package io.github.spaghettotech.polpo;

import android.animation.ValueAnimator;
import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.drawable.GradientDrawable;
import android.view.View;
import android.view.animation.PathInterpolator;
import android.widget.FrameLayout;

/** A small display that plays a transition with the code of the real one. */
@SuppressLint("ViewConstructor")
final class SideStageView extends FrameLayout {

    private final View home, page;
    private final Path path = new Path();
    private String style = "parallax";
    private int side = 1;
    private float t = 0f;
    private ValueAnimator run;

    SideStageView(Context c, int bg, int text, int accent, float corner, String icon) {
        super(c);
        float d = getResources().getDisplayMetrics().density;
        GradientDrawable g = new GradientDrawable();
        g.setColor(SidePage.mix(bg, 0xFF000000, 0.35f));
        g.setCornerRadius(corner);
        setBackground(g);
        setClipToOutline(true);
        home = new Mini(c, SidePage.mix(bg, text, 0.1f), text, accent, null, d);
        page = new Mini(c, SidePage.mix(bg, accent, 0.3f), text, accent, icon, d);
        addView(home, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        addView(page, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
    }

    /** Shows one moment of a transition. */
    void still(String style, int side, float at) {
        this.style = SideMotion.resolve(style);
        this.side = side;
        t = at;
        place();
    }

    /** There and back, with a pause in between. */
    void play(String style, int side, float speed) {
        this.style = SideMotion.resolve(style);
        this.side = side;
        if (run != null)
            run.cancel();
        PathInterpolator ease = new PathInterpolator(0.2f, 0.75f, 0.25f, 1f);
        float move = 360f * speed, rest = 650f, all = move * 2 + rest;
        boolean off = SideMotion.NONE.equals(this.style);
        run = ValueAnimator.ofFloat(0f, all);
        run.setInterpolator(null);
        run.setDuration(Math.round(all));
        run.addUpdateListener(a -> {
            float at = (float) a.getAnimatedValue();
            t = at < move ? ease.getInterpolation(at / move)
                    : at < move + rest ? 1f : 1f - ease.getInterpolation(Math.min(1f, (at - move - rest) / move));
            if (off)
                t = at > 200f && at < all - 200f ? 1f : 0f;
            place();
        });
        run.start();
    }

    private void place() {
        home.setTranslationZ(SideMotion.homeOnTop(style) ? 1f : 0f);
        SideMotion.apply(home, page, style, side, t);
        invalidate();
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        super.onLayout(changed, l, t, r, b);
        if (changed)
            place();
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        if (run != null)
            run.cancel();
    }

    @Override
    protected boolean drawChild(Canvas c, View child, long time) {
        if (child != page || t <= 0f || t >= 1f)
            return super.drawChild(c, child, time);
        SideMotion.under(c, child, style, side, t, getWidth(), getHeight());
        if (!SideMotion.masked(style)) {
            boolean more = super.drawChild(c, child, time);
            SideMotion.over(c, style, t, getWidth(), getHeight());
            return more;
        }
        SideMotion.mask(c, path, style, side, t, getWidth(), getHeight(), () -> super.drawChild(c, child, time));
        return true;
    }

    /** A schematic screen: the home with its rows, or one large sign. */
    private static final class Mini extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final int bg, text, accent;
        private final SidePage.Glyph icon;

        Mini(Context c, int bg, int text, int accent, String icon, float d) {
            super(c);
            this.bg = bg;
            this.text = text;
            this.accent = accent;
            this.icon = icon == null ? null : new SidePage.Glyph(icon, text, d);
        }

        @Override
        protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight(), u = Math.min(w, h) / 20f;
            p.setColor(bg);
            c.drawRect(0, 0, w, h, p);
            if (icon != null) {
                int s = Math.round(5 * u), x = Math.round(w / 2), y = Math.round(h / 2);
                icon.setBounds(x - s, y - s, x + s, y + s);
                icon.draw(c);
                return;
            }
            p.setColor(SidePage.mix(bg, text, 0.5f));
            for (int i = 0; i < 4; i++)
                c.drawRoundRect(2 * u, (3 + i * 3) * u, 2 * u + w * (i % 2 == 0 ? 0.42f : 0.3f), (4 + i * 3) * u,
                        u / 2, u / 2, p);
            p.setColor(accent);
            c.drawRoundRect(2 * u, h - 4 * u, w * 0.6f, h - 2.6f * u, u / 2, u / 2, p);
            p.setColor(SidePage.mix(bg, text, 0.3f));
            for (int i = 0; i < 3; i++)
                c.drawRoundRect(w - 6 * u, (3 + i * 5) * u, w - 2 * u, (7 + i * 5) * u, u, u, p);
        }
    }

    /** The classic music screen in small. */
    static final class Player extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final int style, bg, text;
        private final MusicDeck.Colors colors;
        private final SidePage.Glyph play, note;
        private android.graphics.Bitmap device;

        Player(Context c, int style, int bg, int text, int accent) {
            super(c);
            this.style = style;
            this.bg = bg | 0xFF000000;
            this.text = text | 0xFF000000;
            colors = new MusicDeck.Colors(this.bg, this.text, accent);
            float d = getResources().getDisplayMetrics().density;
            play = new SidePage.Glyph("pause", this.text, d);
            note = new SidePage.Glyph("music", this.text, d);
        }

        @Override
        protected void onSizeChanged(int w, int h, int ow, int oh) {
            if (style == MusicDeck.CLASSIC || w <= 0)
                return;
            final Context c = getContext().getApplicationContext();
            StillBlur.run(() -> {
                try {
                    final android.graphics.Bitmap b = style == MusicDeck.ORBIT ? MusicDeck.plate(c, colors, w, true)
                            : MusicScene.still(c, style == MusicDeck.PANE, bg, text, colors.accent, w, h);
                    post(() -> {
                        device = b;
                        invalidate();
                    });
                } catch (Throwable ignored) {
                }
            });
        }

        @Override
        protected void onDraw(Canvas c) {
            float u = getWidth() / 360f, w = getWidth(), h = getHeight();
            c.drawColor(bg);
            if (style == MusicDeck.CLASSIC) {
                // One card: the cover, the seam, the controls.
                float l = 18 * u, s = w - 2 * l, low = s * 0.78f, t = (h - s - low) / 2, y = t + s;
                c.save();
                shape.rewind();
                shape.addRoundRect(l, t, l + s, y + low, 24 * u, 24 * u, android.graphics.Path.Direction.CW);
                c.clipPath(shape);
                p.setColor(SidePage.mix(bg, text, 0.12f));
                c.drawRect(l, t, l + s, y + low, p);
                p.setColor(SidePage.mix(bg, colors.accent, 0.45f));
                c.drawRect(l, t, l + s, y, p);
                icon(c, note, w / 2, t + s / 2, 50 * u);
                p.setColor(SidePage.mix(bg, text, 0.35f));
                c.drawRect(l, y - 2.5f * u, l + s, y + 2.5f * u, p);
                p.setColor(text);
                c.drawRect(l, y - 2.5f * u, l + s * 0.4f, y + 2.5f * u, p);
                c.drawCircle(l + s * 0.4f, y, 10 * u, p);
                c.drawRoundRect(l + 18 * u, y + 36 * u, l + s * 0.62f, y + 56 * u, 8 * u, 8 * u, p);
                icon(c, play, w / 2, y + 120 * u, 34 * u);
                p.setColor(SidePage.mix(bg, text, 0.28f));
                c.drawRoundRect(l + 18 * u, y + 184 * u, l + s - 18 * u, y + 218 * u, 17 * u, 17 * u, p);
                c.restore();
                return;
            }
            boolean words = style == MusicDeck.ORBIT;
            float tall = w, t = words ? (h - tall - 90 * u) / 2 : 0;
            if (device != null)
                c.drawBitmap(device, 0, t, null);
            if (!words)
                return;
            p.setColor(text);
            c.drawRoundRect(w * 0.24f, t + tall + 12 * u, w * 0.76f, t + tall + 32 * u, 8 * u, 8 * u, p);
            p.setColor(SidePage.mix(bg, text, 0.5f));
            c.drawRoundRect(w * 0.32f, t + tall + 48 * u, w * 0.68f, t + tall + 62 * u, 6 * u, 6 * u, p);
        }

        private final android.graphics.Path shape = new android.graphics.Path();

        private static void icon(Canvas c, SidePage.Glyph g, float x, float y, float r) {
            g.setBounds(Math.round(x - r), Math.round(y - r), Math.round(x + r), Math.round(y + r));
            g.draw(c);
        }
    }

    /** One of the three screens in the settings. */
    static final class Phone extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final SidePage.Glyph icon;
        private final int text, accent;
        private final boolean chosen, used;
        private final float corner, d;

        Phone(Context c, String icon, boolean used, boolean chosen, int text, int accent, float corner) {
            super(c);
            d = getResources().getDisplayMetrics().density;
            this.used = used;
            this.chosen = chosen;
            this.text = text;
            this.accent = accent;
            this.corner = corner;
            this.icon = new SidePage.Glyph(icon, SidePage.alpha(text, used ? 0xFF : 0x80), d);
        }

        @Override
        protected void onDraw(Canvas c) {
            float in = 1.5f * d;
            p.setStyle(Paint.Style.FILL);
            p.setColor(SidePage.alpha(chosen ? accent : text, chosen ? 0x2E : used ? 0x18 : 0x0A));
            c.drawRoundRect(in, in, getWidth() - in, getHeight() - in, corner, corner, p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth((chosen ? 2 : 1) * d);
            p.setColor(chosen ? accent : SidePage.alpha(text, 0x55));
            c.drawRoundRect(in, in, getWidth() - in, getHeight() - in, corner, corner, p);
            int s = Math.round(14 * d), x = getWidth() / 2, y = getHeight() / 2;
            icon.setBounds(x - s, y - s, x + s, y + s);
            icon.draw(c);
        }
    }
}
