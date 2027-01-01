package io.github.spaghettotech.polpo;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.view.View;

/**
 * A miniature of one retro skin for the theme menu and, full screen, the short
 * power-on screen shown while a skin is being applied.
 */
final class LcdPreviewView extends View {

    private static final String[] CRITTER = {
            "  #     #  ",
            "   #   #   ",
            "  #######  ",
            " ## ### ## ",
            "###########",
            "# ####### #",
            "# #     # #",
            "   ## ##   " };

    static final long BOOT_MS = 900L;

    private final int skin;
    private final String name;
    private final boolean boot;
    private boolean selected = false;
    private long bootStart = 0L;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final RectF rect = new RectF();
    private final Path path2 = new Path();

    LcdPreviewView(Context context, int skin, String name, Typeface face, boolean boot) {
        super(context);
        this.skin = skin;
        // The modern skins do not shout.
        this.name = skin >= LcdSkin.CYBER_VIOLET ? name : name.toUpperCase(java.util.Locale.ROOT);
        this.boot = boot;
        text.setTypeface(face);
        setContentDescription(name);
    }

    void setChosen(boolean value) {
        selected = value;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas c) {
        if (boot)
            drawBoot(c);
        else
            drawPreview(c);
    }

    private android.graphics.Bitmap swash = null;

    /** The grounds of the cards, kept: making one takes longer than a picture of the display. */
    private static final android.util.LruCache<String, android.graphics.Bitmap> GROUNDS = new android.util.LruCache<>(12);
    private boolean asked = false;

    /** The ground of a card; made apart the first time, the plain colour stands in for it. */
    private void fillCard(Canvas c, int w, int h) {
        String key = skin + "/" + w + "/" + h;
        android.graphics.Bitmap b = GROUNDS.get(key);
        if (b != null) {
            c.drawBitmap(b, 0, 0, null);
            return;
        }
        c.drawColor(LcdSkin.shade(skin, 0));
        if (asked || w <= 0 || h <= 0)
            return;
        asked = true;
        StillBlur.run(() -> {
            android.graphics.Bitmap made = null;
            try {
                made = ground(w, h);
            } catch (Throwable ignored) {
                // the plain colour stays
            }
            final android.graphics.Bitmap done = made;
            new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> {
                if (done == null)
                    return;
                GROUNDS.put(key, done);
                asked = false;
                invalidate();
            });
        });
    }

    private android.graphics.Bitmap ground(int w, int h) {
        if (LcdSkin.painted(skin))
            return SkinArt.background(skin, w, h, true);
        android.graphics.Bitmap b = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.RGB_565);
        Canvas c = new Canvas(b);
        c.drawColor(LcdSkin.shade(skin, 0));
        LcdSkin.drawSwash(c, w * 0.42f, h * 0.20f, w * 0.60f, h * 0.78f, false);
        return b;
    }

    private void fillGlass(Canvas c, float w, float h) {
        if (!boot && (LcdSkin.painted(skin) || skin == LcdSkin.MALL)) {
            fillCard(c, (int) w, (int) h);
            return;
        }
        if (LcdSkin.painted(skin)) {
            if (swash == null || swash.getWidth() != (int) w || swash.getHeight() != (int) h)
                swash = SkinArt.background(skin, (int) w, (int) h, false);
            c.drawBitmap(swash, 0, 0, null);
            return;
        }
        if (skin == LcdSkin.MALL) {
            if (swash == null || swash.getWidth() != (int) w || swash.getHeight() != (int) h) {
                swash = LcdSkin.mallBackground((int) w, (int) h);
            }
            c.drawBitmap(swash, 0, 0, null);
            return;
        }
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(LcdSkin.shade(skin, 0));
        c.drawRect(0, 0, w, h, paint);
        Shader tex = LcdSkin.texture(skin);
        if (tex != null) {
            paint.setColor(0xFFFFFFFF);
            paint.setShader(tex);
            c.drawRect(0, 0, w, h, paint);
            paint.setShader(null);
        }
    }

    private void drawPreview(Canvas c) {
        float w = getWidth(), h = getHeight();
        boolean painted = LcdSkin.painted(skin);
        paint.setStyle(Paint.Style.FILL); // the outline of the last drawing left it on lines
        float line = LcdSkin.dp(painted ? selected ? 2f : 1f : selected ? 3f : 2f);
        int ink = LcdSkin.shade(skin, 3);
        rect.set(line / 2, line / 2, w - line / 2, h - line / 2);
        if (skin >= LcdSkin.CYBER_VIOLET) {
            path.reset();
            path.addRoundRect(rect, LcdSkin.dp(6), LcdSkin.dp(6), Path.Direction.CW);
        } else {
            LcdSkin.framePath(skin, path, rect, false);
        }
        int save = c.save();
        c.clipPath(path);
        fillGlass(c, w, h);
        if (skin >= LcdSkin.CYBER_VIOLET) {
            SkinArt.card(c, skin, name, selected, w, h, text);
            c.restoreToCount(save);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(line);
            paint.setColor(selected ? LcdSkin.sheet(skin) ? ink : LcdSkin.cyber(skin) ? ink : 0xFFE9EDEF : 0x40808890);
            c.drawPath(path, paint);
            paint.setStyle(Paint.Style.FILL);
            return;
        }
        float bar = LcdSkin.dp(22);
        paint.setColor(LcdSkin.titleBg(skin));
        c.drawRect(0, 0, w, bar, paint);
        float pad = LcdSkin.dp(13);
        text.setTextSize(LcdSkin.dp(12));
        text.setColor(LcdSkin.titleFg(skin));
        c.drawText(name, pad, bar - LcdSkin.dp(6.5f), text);
        if (selected)
            c.drawText("ON", w - pad - text.measureText("ON"), bar - LcdSkin.dp(6.5f), text);
        float size = Math.min(LcdSkin.dp(38), w * 0.17f);
        text.setTextSize(size);
        float mid = bar + (h - bar) / 2f;
        float base = mid + size * 0.35f;
        if (skin == LcdSkin.MALL) {
            text.setColor(0xFF2BB5B0);
            c.drawText("12:45", pad + LcdSkin.dp(2.5f), base + LcdSkin.dp(2.5f), text);
        }
        if (skin == LcdSkin.CHRONO) {
            text.setColor(LcdSkin.alpha(ink, 0x18));
            String g = "" + LcdSkin.GHOST + LcdSkin.GHOST;
            c.drawText(g + " " + g, pad, base, text);
        }
        text.setColor(ink);
        c.drawText("12:45", pad, base, text);
        float artR = w - pad;
        paint.setColor(ink);
        if (skin == LcdSkin.POCKET) {
            float px = LcdSkin.dp(3.4f);
            float x0 = artR - 11 * px, y0 = mid - 4 * px;
            for (int y = 0; y < CRITTER.length; y++)
                for (int x = 0; x < 11; x++)
                    if (CRITTER[y].charAt(x) == '#')
                        c.drawRect(x0 + x * px, y0 + y * px, x0 + (x + 1) * px, y0 + (y + 1) * px, paint);
        } else if (skin == LcdSkin.CHRONO) {
            text.setTextSize(LcdSkin.dp(12));
            String[] rows = { "ALARM", "CHRONO", "24H" };
            for (int i = 0; i < rows.length; i++)
                c.drawText(rows[i], artR - text.measureText(rows[i]),
                        mid + LcdSkin.dp(4 + (i - 1) * 16), text);
        }
        c.restoreToCount(save);
        if (skin == LcdSkin.MALL || skin == LcdSkin.COMIC)
            LcdSkin.drawShadow(c, path, paint, ink);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(line);
        paint.setColor(!painted || skin == LcdSkin.COMIC ? ink : selected ? LcdSkin.shade(skin, 2) : 0x40808890);
        c.drawPath(path, paint);
    }

    /** Mall start screen: the name lands letter by letter, like a shop sign. */
    private void drawSign(Canvas c, float w, float h, long t) {
        text.setTextSize(LcdSkin.dp(40));
        text.setTextSize(Math.min(LcdSkin.dp(72), LcdSkin.dp(40) * w * 0.80f / Math.max(1f, text.measureText(name))));
        text.setFakeBoldText(true);
        float x = (w - text.measureText(name)) / 2f, y = h * 0.42f;
        for (int i = 0; i < name.length(); i++) {
            float f = Math.max(0f, Math.min(1f, (t - 80 - i * 45) / 170f));
            if (f > 0f) {
                float drop = (1f - f) * (1f - f) * -LcdSkin.dp(60), o = LcdSkin.dp(4) * f;
                text.setColor(LcdSkin.barColor(i));
                c.drawText(name, i, i + 1, x + o, y + drop + o, text);
                text.setColor(LcdSkin.shade(skin, 3));
                c.drawText(name, i, i + 1, x, y + drop, text);
            }
            x += text.measureText(name, i, i + 1);
        }
        text.setFakeBoldText(false);
        if (t < BOOT_MS)
            postInvalidateDelayed(16);
    }

    private void drawBoot(Canvas c) {
        float w = getWidth(), h = getHeight();
        if (bootStart == 0L)
            bootStart = SystemClock.uptimeMillis();
        long t = SystemClock.uptimeMillis() - bootStart;
        fillGlass(c, w, h);
        if (skin == LcdSkin.MALL) {
            drawSign(c, w, h, t);
            return;
        }
        if (LcdSkin.painted(skin)) {
            SkinArt.boot(c, skin, name, text, w, h, t);
            if (t < BOOT_MS)
                postInvalidateDelayed(16);
            return;
        }
        int ink = LcdSkin.shade(skin, 3);
        text.setTextSize(Math.min(LcdSkin.dp(34), w / (name.length() + 1f) / 0.66f));
        float cw = text.measureText("0");
        float x = (w - cw * name.length()) / 2f, y = h * 0.46f;
        // Segment test first (every cell lit), then the name is typed.
        boolean test = t < 220;
        int typed = test ? 0 : (int) Math.min(name.length(), (t - 220) / 35L);
        for (int i = 0; i < name.length(); i++) {
            if (test || skin != LcdSkin.POCKET) {
                text.setColor(LcdSkin.alpha(ink, test ? 0xD0 : 0x18));
                c.drawText(String.valueOf(LcdSkin.GHOST), x + i * cw, y, text);
            }
            if (i < typed) {
                text.setColor(ink);
                c.drawText(name, i, i + 1, x + i * cw, y, text);
            }
        }
        int blocks = 14;
        float bw = Math.min(LcdSkin.dp(240), w * 0.7f) / blocks, bh = LcdSkin.dp(12);
        float bx = (w - bw * blocks) / 2f, by = y + LcdSkin.dp(30);
        int lit = test ? blocks : (int) ((t - 220) * blocks / (BOOT_MS - 320));
        for (int i = 0; i < blocks; i++) {
            paint.setColor(LcdSkin.alpha(ink, i < lit ? 0xFF : 0x20));
            c.drawRect(bx + i * bw, by, bx + (i + 1) * bw - LcdSkin.dp(2), by + bh, paint);
        }
        if (t < BOOT_MS)
            postInvalidateDelayed(35);
    }
}
