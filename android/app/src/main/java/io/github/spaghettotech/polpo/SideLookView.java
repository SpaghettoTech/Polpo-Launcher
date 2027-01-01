package io.github.spaghettotech.polpo;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;
import android.view.View;

/** One look of a side screen in small, for the settings. Drawn on 100 x 205 units. */
@SuppressLint("ViewConstructor")
final class SideLookView extends View {

    private final int kind, style, bg, text, accent, card, sub, faint;
    private final float round;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private Canvas c;

    SideLookView(Context context, int kind, int style, int bg, int text, int accent, float round) {
        super(context);
        this.kind = kind;
        this.style = style;
        this.bg = bg | 0xFF000000;
        this.text = text | 0xFF000000;
        this.accent = accent | 0xFF000000;
        this.round = Math.min(1f, round);
        card = mix(this.bg, this.text, 0.1f);
        sub = mix(this.bg, this.text, 0.5f);
        faint = mix(this.bg, this.text, 0.25f);
    }

    private static int mix(int a, int b, float t) {
        return SidePage.mix(a, b, t);
    }

    private void box(float x, float y, float w, float h, float r, int color) {
        p.setColor(color);
        r *= round;
        c.drawRoundRect(x, y, x + w, y + h, r, r, p);
    }

    /** A line of writing. */
    private void bar(float x, float y, float w, float h, int color) {
        p.setColor(color);
        c.drawRoundRect(x, y, x + w, y + h, h / 2, h / 2, p);
    }

    private void head(int keys, boolean main) {
        bar(8, 16, 38, 7, text);
        bar(8, 27, 24, 3, sub);
        for (int i = 0; i < keys; i++)
            box(81 - 13 * i, 16, 11, 11, 3.5f, main && i == 0 ? accent : card);
    }

    private void entry(float y, int color) {
        box(7, y, 86, 17, 5, mix(card, color, 0.22f));
        bar(12, y + 5, 12, 3, text);
        bar(30, y + 5, 32, 3, text);
        bar(30, y + 10.5f, 22, 2.4f, sub);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        c = canvas;
        c.drawColor(bg);
        c.save();
        c.scale(getWidth() / 100f, getWidth() / 100f);
        switch (kind) {
            case SideScreens.CALENDAR:
                calendar();
                break;
            case SideScreens.NOTIFICATIONS:
                notifications();
                break;
            case SideScreens.SEARCH:
                search();
                break;
            case SideScreens.WEATHER:
                weather();
                break;
            default:
                notes();
        }
        c.restore();
    }

    /** Peaks and water between two heights, going out into the background. */
    private void land(float x, float y, float w, float h) {
        c.save();
        c.clipRect(x, y, x + w, y + h);
        p.setColor(mix(bg, text, 0.30f));
        c.drawRect(x, y, x + w, y + h, p);
        p.setColor(mix(bg, accent, 0.45f));
        c.drawCircle(x + w * 0.76f, y + h * 0.34f, w * 0.09f, p);
        float low = y + h * 0.66f;
        for (int i = 0; i < 2; i++) {
            p.setColor(mix(bg, text, i == 0 ? 0.52f : 0.70f));
            path.rewind();
            path.moveTo(x, low);
            path.lineTo(x + w * (i == 0 ? 0.36f : 0.14f), y + h * (i == 0 ? 0.26f : 0.50f));
            path.lineTo(x + w * (i == 0 ? 0.62f : 0.42f), low);
            path.lineTo(x + w * (i == 0 ? 0.78f : 0.70f), y + h * 0.52f);
            path.lineTo(x + w, low);
            path.close();
            c.drawPath(path, p);
        }
        p.setColor(mix(bg, text, 0.42f));
        c.drawRect(x, low, x + w, y + h, p);
        c.restore();
    }

    private void fade(float x, float y, float w, float h) {
        p.setShader(new android.graphics.LinearGradient(0, y, 0, y + h, SidePage.alpha(bg, 0), bg,
                android.graphics.Shader.TileMode.CLAMP));
        c.drawRect(x, y, x + w, y + h, p);
        p.setShader(null);
    }

    private void planned(float x, float y, float w, int color) {
        box(x, y, 1.6f, 9, 0.8f, color);
        bar(x + 5, y + 1, w * 0.42f, 3, text);
        bar(x + 5, y + 6, w * 0.26f, 2.2f, sub);
        bar(x + w - 11, y + 3, 11, 2.4f, sub);
    }

    private void calendar() {
        if (style == SideStyles.MONTH) {
            land(0, 0, 100, 112);
            fade(0, 50, 100, 62.5f);
            bar(8, 14, 40, 7, text);
            box(5, 42, 90, 78, 8, mix(bg, text, 0.12f));
            for (int w = 0; w < 5; w++)
                for (int i = 0; i < 7; i++) {
                    float x = 14 + i * 12f, y = 53 + w * 14f;
                    boolean now = w == 3 && i == 3;
                    if (now)
                        box(x - 4.5f, y - 4.5f, 9, 9, 4.5f, accent);
                    bar(x - 2, y - 1.3f, 4, 2.6f, now ? bg : w == 0 && i < 2 ? faint : text);
                }
            for (int i = 0; i < 4; i++)
                planned(8, 132 + i * 17, 84, i == 1 ? accent : sub);
            return;
        }
        if (style == SideStyles.DAYS) {
            bar(8, 14, 44, 7, text);
            for (int i = 0; i < 2; i++) {
                land(i == 0 ? -8 : 78, 50, 30, 78);
                fade(i == 0 ? -8 : 78, 80, 30, 48);
            }
            path.rewind();
            float r = 8 * round;
            path.addRoundRect(20, 40, 80, 140, r, r, Path.Direction.CW);
            c.save();
            c.clipPath(path);
            land(20, 40, 60, 74);
            fade(20, 74, 60, 34);
            p.setColor(bg);
            c.drawRect(20, 108, 80, 140, p);
            digits("31", 25, 45, 17, 0xFFFFFFFF);
            for (int i = 0; i < 3; i++) {
                bar(26, 106 + i * 10, 24, 2.8f, text);
                bar(64, 106 + i * 10, 10, 2.4f, sub);
            }
            c.restore();
            for (int i = 0; i < 7; i++) {
                if (i == 3)
                    box(45, 162, 10, 16, 5, accent);
                bar(12.5f + i * 12, 169, 5, 3, i == 3 ? bg : text);
            }
            return;
        }
        if (style == SideStyles.YEAR) {
            bar(8, 14, 30, 5, text);
            bar(8, 23, 22, 2.6f, sub);
            digits("31", 10, 42, 62, 0);
            for (int i = 0; i < 3; i++)
                planned(8, 122 + i * 17, 84, i == 1 ? accent : sub);
            for (int i = 0; i < 28; i++) {
                float n = Math.max(0, 1 - Math.abs(i - 21) / 4f), h = 4 + 9 * n * n;
                box(8 + i * 3, 188 - h, 1, h, 0.5f, i == 21 ? accent : n > 0 ? sub : faint);
            }
            return;
        }
        land(0, 0, 100, 206);
        p.setShader(new android.graphics.LinearGradient(0, 0, 0, 120, SidePage.alpha(bg, 0xD0), SidePage.alpha(bg, 0x20),
                android.graphics.Shader.TileMode.CLAMP));
        c.drawRect(0, 0, 100, 206, p);
        p.setShader(null);
        bar(8, 14, 38, 7, text);
        for (int i = 0; i < 7; i++) {
            if (i == 3)
                box(45, 30, 10, 16, 5, accent);
            bar(12.5f + i * 12, 37, 5, 3, i == 3 ? bg : text);
        }
        bar(17, 56, 1.4f, 138, text);
        float[] at = { 58, 108, 158 }, high = { 16, 16, 30 };
        for (int i = 0; i < 3; i++) {
            box(24, at[i], 69, high[i], 5, mix(bg, text, 0.12f));
            bar(29, at[i] + 4, 30, 3, text);
            bar(29, at[i] + 9.5f, 18, 2.4f, sub);
        }
        p.setColor(accent);
        c.drawCircle(17.7f, 92, 3.6f, p);
    }

    /** A number; without a colour it is a window on the landscape. */
    private void digits(String s, float x, float y, float high, int color) {
        p.setTypeface(Typeface.DEFAULT_BOLD);
        p.setTextSize(high * 1.4f);
        p.setTextAlign(Paint.Align.LEFT);
        if (color != 0) {
            p.setColor(color);
            c.drawText(s, x, y + high, p);
            return;
        }
        path.rewind();
        p.getTextPath(s, 0, s.length(), x, y + high, path);
        c.save();
        c.clipPath(new Path(path));
        land(0, y - 4, 100, high + 8);
        c.restore();
    }

    private void icon(float x, float y, float s, int i) {
        box(x, y, s, s, s * 0.3f, new int[] { accent, mix(accent, text, 0.55f), mix(bg, accent, 0.55f), sub }[i % 4]);
    }

    private void notifications() {
        head(2, false);
        switch (style) {
            case SideStyles.GROUPS:
                float y = 38;
                for (int i = 0; i < 3; i++) {
                    float h = i == 0 ? 60 : i == 1 ? 46 : 32;
                    box(7, y, 86, h, 6, card);
                    icon(12, y + 5, 9, i);
                    bar(25, y + 8, 26, 3, text);
                    bar(12, y + 20, 30, 3, text);
                    bar(12, y + 26, 60, 2.4f, sub);
                    if (i == 0) {
                        box(12, y + 34, 20, 9, 3, accent);
                        box(35, y + 34, 24, 9, 3, faint);
                    }
                    if (i < 2)
                        bar(12, y + h - 8, 42, 2.4f, sub);
                    y += h + 4;
                }
                return;
            case SideStyles.DECK:
                for (int i = 3; i >= 1; i--) {
                    float x = 7 + 2.5f * i, t = 38 + (3 - i) * 15;
                    box(x, t, 100 - 2 * x, 30, 6, mix(card, bg, 0.2f * i));
                    icon(x + 4, t + 4, 7.5f, i);
                    bar(x + 15, t + 6, 30, 3, sub);
                }
                box(6, 83, 88, 88, 7, mix(card, text, 0.05f));
                icon(12, 89, 14, 0);
                bar(31, 91, 28, 4, text);
                bar(31, 98, 36, 2.6f, sub);
                for (int i = 0; i < 3; i++)
                    bar(12, 111 + i * 8, i == 2 ? 40 : 70, 3, text);
                box(12, 151, 76, 13, 4.5f, faint);
                box(77, 152.5f, 10, 10, 3, accent);
                for (int i = 0; i < 4; i++)
                    icon(27 + i * 12.5f, 179, 9, i);
                return;
            case SideStyles.TIMELINE:
                bar(12.4f, 45, 1.2f, 155, faint);
                bar(12.4f, 45, 1.2f, 42, accent);
                for (int i = 0; i < 5; i++) {
                    float t = 46 + i * 31;
                    p.setColor(bg);
                    c.drawRect(7, t - 1.5f, 19, t + 13.5f, p);
                    icon(7, t, 12, i);
                    bar(26, t + 1, 28, 3.4f, text);
                    bar(26, t + 8, 60, 2.4f, sub);
                    bar(26, t + 13, 44, 2.4f, sub);
                }
                return;
            default:
                box(7, 38, 86, 54, 6, mix(card, accent, 0.22f));
                icon(12, 43, 10, 0);
                bar(12, 61, 26, 4, text);
                bar(12, 69, 62, 2.6f, sub);
                box(12, 77, 20, 9, 3, accent);
                for (int i = 0; i < 4; i++) {
                    float x = i % 2 == 0 ? 7 : 51.5f, t = 96 + i / 2 * 49;
                    box(x, t, 41.5f, 45, 6, card);
                    icon(x + 5, t + 5, 10, i + 1);
                    bar(x + 5, t + 30, 24, 3, text);
                    bar(x + 5, t + 36, 18, 2.4f, sub);
                }
        }
    }

    private void letter(String s, float x, float y, float size, int color, Paint.Align align) {
        p.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));
        p.setTextAlign(align);
        p.setTextSize(size);
        p.setColor(color);
        c.drawText(s, x, y, p);
    }

    private void tile(String s, float x, float y, float w, float h, int color, float share) {
        box(x, y, w, h, 6, mix(card, color, share));
        path.rewind();
        path.addRoundRect(x, y, x + w, y + h, 6 * round, 6 * round, Path.Direction.CW);
        c.save();
        c.clipPath(path);
        letter(s, x + w + 1, y + h + 2, h * 1.12f, mix(card, color, share + 0.3f), Paint.Align.RIGHT);
        c.restore();
        bar(x + 5, y + 6, 20, 3.4f, text);
        bar(x + 5, y + 12, 15, 2.2f, sub);
    }

    private void search() {
        if (style == SideStyles.FOCUS) {
            bar(9, 56, 56, 8, text);
            bar(9, 69, 46, 8, text);
            box(7, 86, 86, 16, 6, card);
            bar(14, 93, 26, 3, sub);
            box(79, 88, 12, 12, 4, accent);
            box(7, 106, 86, 11, 4, card);
            box(9, 108, 22, 7, 3, faint);
            box(7, 147, 86, 46, 6, card);
            int[] t = { mix(text, accent, 0.45f), accent, mix(bg, accent, 0.6f), sub };
            for (int i = 0; i < 8; i++) {
                float x = 12 + i % 4 * 21.3f, y = 152 + i / 4 * 20;
                box(x, y, 12, 12, 4, i == 7 ? faint : t[(i + i / 4) % 4]);
                bar(x + 1.5f, y + 14, 9, 1.8f, sub);
            }
            return;
        }
        if (style == SideStyles.TILES) {
            box(7, 15, 86, 15, 6, card);
            bar(15, 21, 34, 3, sub);
            bar(9, 39, 26, 4, text);
            tile("Y", 7, 49, 86, 40, accent, 0.45f);
            tile("W", 7, 93, 41.5f, 32, text, 0.24f);
            tile("M", 51.5f, 93, 41.5f, 32, accent, 0.2f);
            tile("N", 7, 129, 41.5f, 32, sub, 0.24f);
            tile("R", 51.5f, 129, 41.5f, 32, accent, 0.2f);
            box(7, 165, 86, 15, 6, card);
            bar(14, 171, 24, 3, text);
            return;
        }
        if (style == SideStyles.POSTER) {
            bar(9, 17, 22, 3, sub);
            String[] n = { "Wikipedia", "YouTube", "Maps", "News", "Reddit" };
            for (int i = 0; i < n.length; i++) {
                bar(9, 28 + i * 24, 82, 0.8f, faint);
                letter(n[i], 8, 46 + i * 24, 16, i == 0 ? accent : text, Paint.Align.LEFT);
            }
            bar(9, 148, 82, 0.8f, faint);
            box(7, 176, 86, 17, 6, mix(card, text, 0.08f));
            bar(15, 183, 30, 3, sub);
            return;
        }
        p.setTextAlign(Paint.Align.LEFT);
        p.setTypeface(Typeface.MONOSPACE);
        p.setTextSize(6f);
        p.setColor(sub);
        c.drawText("root:~/web", 9, 21, p);
        bar(9, 27, 82, 0.8f, faint);
        String[] n = { "wikipedia", "youtube", "maps", "news", "reddit", "github" };
        for (int i = 0; i < n.length; i++) {
            p.setColor(accent);
            c.drawText(String.valueOf(i + 1), 9, 44 + i * 13, p);
            p.setColor(text);
            c.drawText(n[i], 21, 44 + i * 13, p);
        }
        p.setColor(accent);
        c.drawRect(9, 127, 36, 136, p);
        p.setColor(bg);
        c.drawText("google", 11.5f, 133.5f, p);
        bar(9, 178, 82, 0.8f, faint);
        p.setTextSize(7.5f);
        p.setColor(accent);
        c.drawText("web \u203a", 9, 191, p);
        c.drawRect(38, 184, 42, 193, p);
    }

    private void degrees(float x, float y, float size, Paint.Align align) {
        p.setTypeface(Typeface.create("sans-serif-thin", Typeface.NORMAL));
        p.setTextAlign(align);
        p.setTextSize(size);
        p.setColor(text);
        c.drawText("11\u00b0", x, y, p);
    }

    private void curve(float x, float y, float w, float h) {
        path.rewind();
        path.moveTo(x, y + h * 0.4f);
        path.cubicTo(x + w * 0.25f, y + h * 0.5f, x + w * 0.3f, y + h, x + w * 0.45f, y + h * 0.95f);
        path.cubicTo(x + w * 0.62f, y + h * 0.9f, x + w * 0.62f, y, x + w * 0.76f, y);
        path.cubicTo(x + w * 0.88f, y, x + w * 0.9f, y + h * 0.5f, x + w, y + h * 0.5f);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(1.7f);
        p.setColor(accent);
        c.drawPath(path, p);
        p.setStyle(Paint.Style.FILL);
    }

    private void glyph(String name, float x, float y, float s, int color) {
        // Drawn large and scaled down, so that its line fits the small picture.
        SidePage.Glyph g = new SidePage.Glyph(name, color, 0.1f);
        g.setBounds(0, 0, 240, 240);
        c.save();
        c.translate(x, y);
        c.scale(s / 240f, s / 240f);
        g.setStroke(18f);
        g.draw(c);
        c.restore();
    }

    private void weather() {
        if (style == SideStyles.LANDSCAPE) {
            box(7, 13, 86, 82, 6, mix(bg, accent, 0.42f));
            path.rewind();
            path.addRoundRect(7, 13, 93, 95, 6 * round, 6 * round, Path.Direction.CW);
            c.save();
            c.clipPath(path);
            p.setColor(mix(accent, text, 0.6f));
            c.drawCircle(68, 34, 6, p);
            float[][] land = { { 7, 74, 26, 52, 36, 62, 52, 34, 66, 58, 78, 50, 93, 66 },
                    { 7, 78, 24, 72, 44, 80, 62, 73, 80, 78, 93, 74 } };
            for (int i = 0; i < 2; i++) {
                path.rewind();
                path.moveTo(7, 95);
                for (int k = 0; k < land[i].length; k += 2)
                    path.lineTo(land[i][k], land[i][k + 1]);
                path.lineTo(93, 95);
                path.close();
                p.setColor(mix(mix(bg, accent, 0.42f), mix(bg, text, 0.12f), i == 0 ? 0.55f : 0.95f));
                c.drawPath(path, p);
            }
            c.restore();
            degrees(7, 118, 21, Paint.Align.LEFT);
            bar(45, 104, 26, 3.6f, text);
            bar(45, 111, 18, 2.4f, sub);
            curve(9, 126, 82, 11);
            for (int i = 0; i < 9; i++) {
                float x = 8 + i % 3 * 29.5f, y = 144 + i / 3 * 17;
                if (i % 3 == 0)
                    bar(7, y, 86, 0.7f, faint);
                bar(x + 1, y + 4, 12, 2, sub);
                bar(x + 1, y + 9, 9, 3.2f, text);
            }
            return;
        }
        bar(8, 15, 28, 5, text);
        bar(8, 23, 20, 2.6f, sub);
        box(82, 14, 11, 11, 3.5f, card);
        if (style == SideStyles.FORECAST) {
            degrees(7, 58, 34, Paint.Align.LEFT);
            glyph("rain", 65, 32, 25, accent);
            bar(8, 67, 36, 3.6f, text);
            bar(8, 74, 52, 2.6f, sub);
            box(7, 83, 86, 38, 6, card);
            curve(12, 91, 76, 15);
            for (int i = 0; i < 5; i++)
                bar(13 + i * 16, 114, 7, 2, sub);
            box(7, 125, 86, 68, 6, card);
            for (int i = 0; i < 5; i++) {
                bar(12, 132 + i * 12.5f, 14, 2.8f, text);
                bar(44, 132.4f + i * 12.5f, 34, 2, faint);
                bar(50 + i * 2 % 6, 132.4f + i * 12.5f, 22, 2, accent);
                bar(82, 132 + i * 12.5f, 6, 2.8f, text);
            }
            return;
        }
        if (style == SideStyles.SUN) {
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(1.8f);
            p.setColor(faint);
            c.drawArc(12, 44, 88, 124, 180, 180, false, p);
            p.setColor(accent);
            c.drawArc(12, 44, 88, 124, 180, 135, false, p);
            p.setStyle(Paint.Style.FILL);
            bar(6, 83.6f, 88, 0.8f, faint);
            float x = 50 + (float) Math.cos(Math.toRadians(45)) * 38, y = 84 - (float) Math.sin(Math.toRadians(45)) * 40;
            p.setColor(mix(bg, accent, 0.4f));
            c.drawCircle(x, y, 7, p);
            p.setColor(accent);
            c.drawCircle(x, y, 3.8f, p);
            degrees(51, 76, 24, Paint.Align.CENTER);
            box(7, 100, 86, 28, 6, card);
            for (int i = 0; i < 5; i++) {
                bar(13 + i * 16.5f, 105, 7, 2, sub);
                glyph(i % 2 == 0 ? "cloud" : "rain", 12.5f + i * 16.5f, 109, 8, text);
                bar(14 + i * 16.5f, 120, 5, 2.8f, text);
            }
            for (int i = 0; i < 4; i++) {
                float l = i % 2 == 0 ? 7 : 51.5f, t = 132 + i / 2 * 31;
                box(l, t, 41.5f, 27, 6, card);
                box(l + 5, t + 5, 5, 5, 2, accent);
                bar(l + 5, t + 14, 18, 3.2f, text);
                bar(l + 5, t + 20, 12, 2.2f, sub);
            }
            return;
        }
        degrees(7, 51, 24, Paint.Align.LEFT);
        bar(48, 37, 30, 3.6f, text);
        bar(48, 44, 38, 2.6f, sub);
        float[] top = { 0f, 0.2f, 0.28f, 0.36f, 0.28f, 0.2f, 0.1f }, end = { 0.7f, 0.76f, 0.9f, 1f, 0.84f, 0.6f, 0.68f };
        for (int i = 0; i < 7; i++) {
            float x = 7 + i * 12.4f;
            box(x, 60, 10.8f, 92, 4.5f, i == 0 ? mix(card, text, 0.1f) : card);
            bar(x + 2.4f, 65, 6, 2, i == 0 ? text : sub);
            p.setShader(new android.graphics.LinearGradient(0, 82, 0, 140, accent, sub,
                    android.graphics.Shader.TileMode.CLAMP));
            bar(x + 3.9f, 80 + top[i] * 60, 3, (end[i] - top[i]) * 60, 0xFF000000);
            p.setShader(null);
        }
        box(7, 156, 86, 37, 6, card);
        bar(12, 162, 26, 3, text);
        curve(12, 171, 76, 14);
    }

    private void note(float x, float y, float w, float h, int lines, boolean pinned) {
        box(x, y, w, h, 6, pinned ? mix(card, accent, 0.2f) : card);
        bar(x + 5, y + 6, w * 0.5f, 3.4f, text);
        for (int i = 0; i < lines; i++)
            bar(x + 5, y + 14 + i * 6, w * (i % 2 == 0 ? 0.72f : 0.56f), 2.4f, sub);
        bar(x + 5, y + h - 8, 9, 2, faint);
    }

    private void notes() {
        head(2, true);
        if (style == SideStyles.CARDS) {
            note(7, 38, 41.5f, 50, 4, true);
            note(51.5f, 38, 41.5f, 44, 3, true);
            note(7, 92, 41.5f, 42, 3, false);
            note(51.5f, 86, 41.5f, 38, 2, false);
            note(7, 138, 41.5f, 36, 2, false);
            note(51.5f, 128, 41.5f, 48, 4, false);
            return;
        }
        if (style == SideStyles.INDEX) {
            float[] at = { 0, 0.34f, 0.67f, 0.1f, 0.44f, 0.2f };
            for (int i = 0; i < 6; i++) {
                float y = 38 + i * 20;
                int color = mix(card, i < 2 ? accent : i % 2 == 0 ? sub : accent, i < 2 ? 0.26f : 0.12f);
                box(7 + 86 * at[i], y, 28, 18, 4, color);
                box(7, y + 8, 86, i == 5 ? 54 : 34, 4, color);
                bar(7 + 86 * at[i] + 8, y + 3.4f, 12, 2, sub);
                bar(12, y + 13.5f, 24 + i * 7 % 20, 3.2f, text);
            }
            bar(12, 160, 68, 2.4f, sub);
            bar(12, 167, 48, 2.4f, sub);
            return;
        }
        if (style == SideStyles.READER) {
            box(-20, 42, 23, 122, 6, card);
            box(97, 42, 23, 122, 6, card);
            box(7, 38, 86, 130, 7, mix(card, accent, 0.2f));
            bar(14, 47, 18, 2.4f, sub);
            bar(14, 60, 46, 6.5f, text);
            for (int i = 0; i < 5; i++)
                bar(14, 78 + i * 8, i == 4 ? 34 : 70 - i % 2 * 9, 2.8f, text);
            box(14, 151, 20, 10, 3.5f, accent);
            box(37, 151, 21, 10, 3.5f, faint);
            for (int i = 0; i < 4; i++)
                box(7 + i * 24, 175, 22, 11, 4, i == 0 ? text : card);
            return;
        }
        for (int i = 0; i < 5; i++) {
            float y = 40 + i * 31;
            bar(7, y, 86, 0.8f, faint);
            p.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
            p.setTextAlign(Paint.Align.LEFT);
            p.setTextSize(10.5f);
            p.setColor(text);
            c.drawText(String.valueOf(29 - i * 2), 8, y + 14.5f, p);
            bar(8, y + 18, 7, 2, sub);
            bar(27, y + 7, 26 + i * 9 % 20, 3.6f, text);
            bar(27, y + 15, 62, 2.4f, sub);
            bar(27, y + 21, 40, 2.4f, sub);
        }
    }
}
