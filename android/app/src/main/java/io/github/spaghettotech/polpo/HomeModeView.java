package io.github.spaghettotech.polpo;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.view.View;

/** A small picture of one of the two homes, in the colours of the theme. */
final class HomeModeView extends View {
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private final int mode, ground, text, accent;
    private final boolean chosen;
    private final float dp;

    HomeModeView(Context c, int mode, int ground, int text, int accent, boolean chosen) {
        super(c);
        this.mode = mode;
        this.ground = ground | 0xFF000000;
        this.text = text | 0xFF000000;
        this.accent = accent | 0xFF000000;
        this.chosen = chosen;
        dp = getResources().getDisplayMetrics().density;
    }

    private static int fade(int color, int alpha) {
        return color & 0xFFFFFF | alpha << 24;
    }

    private float ox, oy, u;

    /** A rounded bar; the picture is 100 wide and 200 high. */
    private void box(Canvas c, float x, float y, float w, float h, float round, int color) {
        p.setColor(color);
        r.set(ox + x * u, oy + y * u, ox + (x + w) * u, oy + (y + h) * u);
        c.drawRoundRect(r, round * u, round * u, p);
    }

    private void word(Canvas c, String s, float x, float y, float size, int color) {
        p.setColor(color);
        p.setTextSize(size * u);
        c.drawText(s, ox + x * u, oy + y * u, p);
    }

    @Override
    protected void onDraw(Canvas c) {
        float edge = 2.5f * dp, w = getWidth() - 2 * edge, h = getHeight() - 2 * edge;
        u = Math.min(w / 100f, h / 200f);
        ox = (getWidth() - 100 * u) / 2f;
        oy = (getHeight() - 200 * u) / 2f;
        p.setStyle(Paint.Style.FILL);
        box(c, 0, 0, 100, 200, 9, ground);
        box(c, 0, 0, 100, 200, 9, fade(text, 0x0C));
        int card = fade(text, 0x1E), soft = fade(text, 0x80), line = fade(text, 0x46);
        if (mode == HomeMode.TERMINAL) {
            p.setTypeface(Typeface.MONOSPACE);
            word(c, "root@polpo:~", 7, 14, 6, accent);
            box(c, 82, 9.5f, 11, 3, 1.5f, soft);
            box(c, 0, 20, 100, .8f, 0, line);
            for (int i = 0; i < 3; i++) {
                box(c, 6, 27 + i * 17, 60, 14, 2, card);
                box(c, 10, 31 + i * 17, 24 - i * 4, 2.4f, 1.2f, accent);
                box(c, 10, 36 + i * 17, 46 - i * 9, 2.2f, 1.1f, soft);
            }
            box(c, 0, 82, 72, .8f, 0, line);
            word(c, "\u276F weather", 6, 95, 6, text);
            box(c, 6, 101, 52, 2.2f, 1.1f, soft);
            box(c, 6, 107, 40, 2.2f, 1.1f, soft);
            word(c, "\u276F call mum", 6, 121, 6, text);
            box(c, 6, 127, 34, 2.2f, 1.1f, soft);
            box(c, 72, 20, .8f, 160, 0, line);
            word(c, "10:24", 77, 33, 6.4f, text);
            box(c, 73, 40, 27, .8f, 0, line);
            for (int i = 0; i < 8; i++) {
                box(c, 77, 46 + i * 15.5f, 19, 11.5f, 2, card);
                box(c, 80.5f, 50.6f + i * 15.5f, 12, 2.2f, 1.1f, soft);
            }
            // The typing bar follows the round corners at the bottom.
            c.save();
            c.clipRect(ox, oy + 180 * u, ox + 100 * u, oy + 200 * u);
            box(c, 0, 160, 100, 40, 9, fade(text, 0x12));
            c.restore();
            word(c, "\u276F", 7, 192.4f, 7, accent);
            box(c, 15, 185, 1, 9.5f, 0, text);
            box(c, 84, 184, 10, 11, 2, accent);
        } else {
            p.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
            box(c, 6, 12, 88, 36, 6, card);
            p.setTextAlign(Paint.Align.CENTER);
            word(c, "10:24", 50, 34.5f, 20, text);
            p.setTextAlign(Paint.Align.LEFT);
            box(c, 38, 40, 24, 2.2f, 1.1f, soft);
            box(c, 6, 53, 42, 42, 6, card);
            p.setColor(accent);
            c.drawCircle(ox + 20 * u, oy + 67 * u, 6.5f * u, p);
            box(c, 12, 82, 16, 4.4f, 2.2f, text);
            box(c, 12, 88.5f, 24, 2.2f, 1.1f, soft);
            box(c, 52, 53, 42, 42, 6, card);
            box(c, 57, 58, 15, 2.6f, 1.3f, accent);
            for (int i = 0; i < 15; i++)
                box(c, 57.5f + i % 5 * 6.8f, 65.5f + i / 5 * 8f, 4, 4, 2, i == 7 ? accent : fade(text, 0x50));
            box(c, 6, 100, 88, 29, 6, card);
            box(c, 11, 105, 19, 19, 3.5f, accent);
            box(c, 35, 107, 32, 2.8f, 1.4f, text);
            box(c, 35, 113, 22, 2.2f, 1.1f, soft);
            box(c, 35, 120, 50, 1.6f, .8f, fade(text, 0x40));
            box(c, 35, 120, 21, 1.6f, .8f, accent);
            box(c, 6, 169, 88, 22, 8, card);
            for (int i = 0; i < 5; i++)
                box(c, 12 + i * 16.2f, 174.4f, 11, 11, 3.6f, i == 1 ? accent : soft);
        }
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth((chosen ? 2f : 1f) * dp);
        p.setColor(chosen ? accent : fade(text, 0x50));
        r.set(ox, oy, ox + 100 * u, oy + 200 * u);
        c.drawRoundRect(r, 9 * u, 9 * u, p);
        p.setStyle(Paint.Style.FILL);
    }
}
