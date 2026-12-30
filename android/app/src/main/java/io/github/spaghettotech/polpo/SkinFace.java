package io.github.spaghettotech.polpo;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Clock and weather of the cyberpunk, analog, paper and glass skins: type,
 * space and one line icon. Laid out from the size of the card on every draw;
 * they change once a minute (or second), never by themselves.
 */
final class SkinFace {

    private static final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
    private static final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static final RectF arc = new RectF();
    private static final Typeface LIGHT = Typeface.create("sans-serif-light", Typeface.NORMAL);
    private static final Typeface MEDIUM = Typeface.create("sans-serif-medium", Typeface.NORMAL);
    private static final Typeface ITALIC = Typeface.create(Typeface.SERIF, Typeface.ITALIC);

    private SkinFace() {
    }

    private static float dp(float v) {
        return LcdSkin.dp(v);
    }

    /** Lettering for secondary words. */
    static Typeface quiet(Typeface base) {
        return LcdSkin.sheet(LcdSkin.active) ? ITALIC : base;
    }

    /** Lettering for titles. */
    static Typeface title(Typeface base) {
        return LcdSkin.active == LcdSkin.GLASS ? MEDIUM : base;
    }

    /** Lettering for large figures. */
    static Typeface figures(Typeface base) {
        return LcdSkin.active == LcdSkin.GLASS ? LIGHT : base;
    }

    /** Main text of a card. */
    static int text() {
        return LcdSkin.active == LcdSkin.ANALOG ? SkinArt.LEGEND : LcdSkin.cyber(LcdSkin.active) ? 0xFFE8ECF2 : LcdSkin.ink();
    }

    /** Secondary text of a card. */
    static int soft() {
        int s = LcdSkin.active;
        return s == LcdSkin.GLASS ? 0xB8FFFFFF : LcdSkin.sheet(s) ? LcdSkin.alpha(LcdSkin.ink(), 0xA6) : s == LcdSkin.ANALOG ? 0xFF98A2A8
                : s == LcdSkin.COMIC ? 0xFF3E444B : 0xFF8B929D;
    }

    /** Colour of times and other small facts. */
    static int accent() {
        int s = LcdSkin.active;
        return s == LcdSkin.ANALOG ? SkinArt.AMBER : s == LcdSkin.COMIC ? SkinArt.RED : LcdSkin.cyber(s) ? LcdSkin.ink() : soft();
    }

    /** Fine rule between rows. */
    static int rule() {
        int s = LcdSkin.active;
        return s == LcdSkin.GLASS ? 0x24FFFFFF : LcdSkin.sheet(s) ? LcdSkin.alpha(LcdSkin.ink(), 0x38) : s == LcdSkin.ANALOG ? 0xFF262C31
                : s == LcdSkin.COMIC ? 0xFF141414 : 0xFF23272E;
    }

    /** Side margin of a card, in dp. */
    static float margin() {
        return LcdSkin.active == LcdSkin.GLASS ? 20 : LcdSkin.active == LcdSkin.ANALOG ? 15 : 18;
    }

    private static void say(Canvas c, String s, float x, float y, float size, Typeface f, int color) {
        p.setTypeface(f);
        p.setTextSize(size);
        p.setColor(color);
        c.drawText(s, x, y, p);
    }

    private static float width(String s, float size, Typeface f) {
        p.setTypeface(f);
        p.setTextSize(size);
        return p.measureText(s);
    }

    private static String fit(String s, float size, Typeface f, float room) {
        if (width(s, size, f) <= room)
            return s;
        int n = p.breakText(s, true, Math.max(0f, room - p.measureText("\u2026")), null);
        return n <= 0 ? "" : s.substring(0, n).trim() + "\u2026";
    }

    static void clock(Canvas c, int w, int h, String hours, String minutes, String ampm, int second, String alarm, Typeface base) {
        int skin = LcdSkin.active, text = text(), soft = soft();
        boolean analog = skin == LcdSkin.ANALOG, cyber = LcdSkin.cyber(skin);
        p.setLetterSpacing(0f);
        p.setFontFeatureSettings("lnum");
        float pad = Math.min(dp(margin()), Math.min(w, h) * 0.16f), room = w - 2 * pad;
        Date now = new Date();
        Locale l = Locale.getDefault();
        float small = Math.max(dp(10.5f), Math.min(dp(13.5f), h * 0.12f));
        Typeface q = quiet(base);
        String date = new SimpleDateFormat(cyber ? "EEE d MMM" : skin == LcdSkin.GLASS ? "EEEE d MMMM" : "EEEE, d MMMM", l).format(now);
        if (cyber)
            date = date.replace(".", "").toUpperCase(l);
        if (width(date, small, q) > room)
            date = new SimpleDateFormat("EEE d MMM", l).format(now);
        boolean dated = h > dp(76);
        String next = alarm == null || alarm.isEmpty() ? "" : cyber ? alarm.toUpperCase(l) : alarm;
        float gap = dated ? Math.max(dp(8), h * 0.13f) : 0f, dateH = dated ? small * 0.74f : 0f;
        float tall = h - 2 * pad - dateH - gap;
        String side = ampm.isEmpty() ? second < 0 ? "" : two(second) : ampm;
        if (analog) {
            // Digits of five parallel lines, colon of two squares.
            int n = hours.length() + minutes.length();
            float sideW = side.isEmpty() ? 0f : 0.42f;
            float dh = Math.min(Math.min(tall, h * (dated ? 0.46f : 0.7f)), room / (n * 0.80f + 0.30f + sideW)), cell = dh * 0.80f;
            float full = dh * (n * 0.80f + 0.30f + sideW), x = (w - full) / 2f;
            float top = (h - dateH - gap - dh) / 2f, foot = top + dateH + gap + dh;
            if (dated)
                say(c, date, (w - width(date, small, q)) / 2f, top + dateH, small, q, text);
            SkinArt.lines(c, hours, x, foot, cell * hours.length(), dh, text, 0xFF0B0D0F);
            x += cell * hours.length() + dh * 0.15f;
            float sq = dh * 0.10f;
            line.setStyle(Paint.Style.FILL);
            line.setColor(text);
            c.drawRect(x - sq / 2, foot - dh * 0.70f, x + sq / 2, foot - dh * 0.60f, line);
            c.drawRect(x - sq / 2, foot - dh * 0.38f, x + sq / 2, foot - dh * 0.28f, line);
            x += dh * 0.15f;
            SkinArt.lines(c, minutes, x, foot, cell * minutes.length(), dh, text, 0xFF0B0D0F);
            x += cell * minutes.length() + dh * 0.08f;
            float ss = Math.min(dh * 0.26f, dp(20));
            if (!side.isEmpty())
                say(c, side, x, foot, ss, base, SkinArt.AMBER);
            if (!ampm.isEmpty() && second >= 0)
                say(c, two(second), x, foot - ss * 1.2f, ss, base, soft);
            if (!next.isEmpty() && foot + small * 1.5f < h - dp(6))
                say(c, next, (w - width(next, small, q)) / 2f, foot + small * 1.5f, small, q, SkinArt.AMBER);
            return;
        }
        Typeface big = figures(base);
        String time = hours + ":" + minutes;
        p.setLetterSpacing(LcdSkin.sheet(skin) || skin == LcdSkin.GLASS ? -0.03f : 0f);
        float at100 = width(time, 100f, big), capH = 0.72f;
        float sideW = side.isEmpty() ? 0f : 0.42f;
        float s = Math.min(Math.min(tall, h * (dated ? 0.40f : 0.62f)) / capH, room / (at100 / 100f + sideW));
        float top = (h - dateH - gap - s * capH) / 2f, foot = top + dateH + gap + s * capH;
        float x = pad - s * 0.04f, wide = at100 * s / 100f;
        say(c, time, x, foot, s, big, text);
        if (cyber) {
            float before = width(hours, s, big);
            say(c, ":", x + before, foot, s, big, LcdSkin.ink());
        }
        p.setLetterSpacing(0f);
        float ss = Math.max(dp(11), s * 0.24f);
        if (!side.isEmpty())
            say(c, side, x + wide + s * 0.08f, foot, ss, q, soft);
        if (!ampm.isEmpty() && second >= 0)
            say(c, two(second), x + wide + s * 0.08f, foot - ss * 1.2f, ss, q, soft);
        if (dated) {
            say(c, date, pad, top + dateH, small, q, soft);
            float dw = p.measureText(date), nw = width(next, small, q);
            if (!next.isEmpty() && dw + nw + dp(12) < room)
                say(c, next, w - pad - nw, top + dateH, small, q, accent());
        }
    }

    private static String two(int n) {
        return n < 10 ? "0" + n : String.valueOf(n);
    }

    private static final android.graphics.Path moon = new android.graphics.Path();
    private static final String[] ICONS = { "sun", "partly", "cloud", "fog", "rain", "snow", "storm", "cloud" };

    static String weatherIcon(int kind, boolean day) {
        return kind == WeatherWidgetView.KIND_CLEAR && !day ? "moon" : ICONS[Math.max(0, Math.min(ICONS.length - 1, kind))];
    }

    static void weather(Canvas c, int w, int h, int kind, boolean day, String temp, String label, String range,
            String message, String city, String detail, Typeface base) {
        int skin = LcdSkin.active, text = text(), soft = soft();
        boolean analog = skin == LcdSkin.ANALOG, cyber = LcdSkin.cyber(skin);
        p.setLetterSpacing(0f);
        p.setFontFeatureSettings("lnum");
        float pad = Math.min(dp(margin()), w * 0.09f), right = w - pad;
        Typeface q = quiet(base), t = title(base);
        // "H 11°  L 1°  ·  Feels 2°": high and low, then the rest.
        String[] parts = range.split("\u00B7");
        String hilo = parts[0].trim().replace("H ", "").replaceFirst("\\s+L ", " / ");
        String feels = parts.length > 1 ? parts[1].trim() : "";
        String under = !message.isEmpty() ? message : !hilo.isEmpty() ? hilo : city;
        boolean tall = h > dp(132);
        float row = tall ? Math.min(h * 0.62f, dp(110)) : h, mid = row / 2f + (tall ? dp(4) : 0f);
        float ts = Math.min(dp(skin == LcdSkin.GLASS ? 46 : 42), Math.min(row * 0.52f, w * 0.20f));
        float x = pad - (skin == LcdSkin.GLASS ? dp(2) : 0f);
        p.setLetterSpacing(-0.02f);
        say(c, temp, x, mid + ts * 0.36f, ts, figures(base), cyber ? LcdSkin.ink() : text);
        x += p.measureText(temp) + dp(14);
        p.setLetterSpacing(0f);
        float icon = Math.min(dp(34), row * 0.42f), ix = right - icon / 2f;
        if (w < dp(150)) {
            icon = 0f;
        } else if (!day && kind == WeatherWidgetView.KIND_CLEAR) {
            // The moon of tonight: a fine ring, the lit part full.
            float r = icon * 0.40f;
            line.setStyle(Paint.Style.STROKE);
            line.setStrokeWidth(icon * 1.4f / 24f);
            line.setColor(cyber ? LcdSkin.shade(skin, 2) : text);
            c.drawCircle(ix, mid, r, line);
            line.setStyle(Paint.Style.FILL);
            Landscape.lit(moon, ix, mid, r, Landscape.moonNow());
            c.drawPath(moon, line);
        } else {
            SkinArt.glyph(c, weatherIcon(kind, day), ix, mid, icon, 1.4f,
                    cyber ? LcdSkin.shade(skin, 2) : text, line);
        }
        float room = right - icon - dp(10) - x;
        if (room > dp(34)) {
            say(c, fit(label, dp(15), t, room), x, mid - dp(3), dp(15), t, analog ? SkinArt.AMBER : text);
            say(c, fit(under, dp(13), q, room), x, mid + dp(15), dp(13), q, analog ? text : soft);
        }
        if (!tall)
            return;
        String[] rows = { city, feels, detail };
        float y = row + dp(10);
        for (String s : rows) {
            if (s == null || s.isEmpty() || y + dp(16) > h - dp(8))
                continue;
            line.setStyle(Paint.Style.FILL);
            if (y == row + dp(10)) {
                line.setColor(rule());
                c.drawRect(pad, y - dp(2), right, y - dp(2) + Math.max(1f, dp(0.75f)), line);
            }
            y += dp(18);
            say(c, fit(s, dp(12.5f), q, right - pad), pad, y, dp(12.5f), q, soft);
        }
    }
}
