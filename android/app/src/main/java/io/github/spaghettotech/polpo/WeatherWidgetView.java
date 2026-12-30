package io.github.spaghettotech.polpo;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.view.View;

import java.util.Random;

/**
 * Animated weather for the home weather widget. The view has no background of
 * its own: the sun or moon, clouds, rain, snow, fog and lightning are drawn on
 * the same card as every other widget, with plain Canvas calls (no bitmaps, no
 * emoji). They are flat (1.31.0) and stand beside the text, so the card scales
 * to any size. It repaints at a capped rate, only while it is visible and the
 * launcher is in front.
 */
public class WeatherWidgetView extends View {

    public static final int KIND_CLEAR = 0;
    public static final int KIND_PARTLY = 1;
    public static final int KIND_CLOUDY = 2;
    public static final int KIND_FOG = 3;
    public static final int KIND_RAIN = 4;
    public static final int KIND_SNOW = 5;
    public static final int KIND_STORM = 6;
    public static final int KIND_UNKNOWN = 7;

    private static final long FRAME_MS = 33L, CALM_FRAME_MS = 66L;

    private final float density;
    private final Random random = new Random(7);
    private final long startMs = SystemClock.uptimeMillis();

    private final Paint bodyPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rayPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint cloudPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dropPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint flakePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint starPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint boltPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint tempPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint labelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint smallPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint chipPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path cloudPath = new Path();
    private final Path boltPath = new Path();
    private final RectF tmpRect = new RectF();

    // Particles, stored as fractions of the view so a resize keeps the scene.
    private float[] dropPhase = new float[0];
    private float[] starX = new float[0];
    private float[] starY = new float[0];

    // One frame waits at a time, however often the data or the colours change.
    private final Runnable nextFrame = this::invalidate;

    private void nextFrame(long ms) {
        removeCallbacks(nextFrame);
        postDelayed(nextFrame, ms);
    }

    // Over a landscape (1.36.0): only the words, at the foot of the picture.
    private boolean overLand = false;
    private int landLight, landDark;
    private android.graphics.LinearGradient foot;
    private float footTop = -1f, footEnd = -1f;

    /** The words stand on a landscape: its lightest and its darkest colour. */
    void overLandscape(int bg, int text) {
        boolean dark = SidePage.luminance(bg) < SidePage.luminance(text);
        int l = (dark ? text : bg) | 0xFF000000, d = SidePage.mix((dark ? bg : text) | 0xFF000000, 0xFF000000, 0.25f);
        if (overLand && l == landLight && d == landDark)
            return;
        overLand = true;
        landLight = l;
        landDark = d;
        footEnd = -1f;
        invalidate();
    }

    private void drawOnLand(Canvas c, int w, int h) {
        float pad = Math.max(dp(10), Math.min(dp(16), Math.min(w, h) * 0.09f));
        float temp = Math.max(dp(22), Math.min(dp(46), Math.min(h * 0.34f, w * 0.2f)));
        float small = Math.max(dp(10), Math.min(dp(13), temp * 0.34f)), big = small * 1.12f;
        float top = Math.max(0f, h - pad - temp * 1.9f);
        if (top != footTop || h != footEnd) {
            footTop = top;
            footEnd = h;
            foot = new android.graphics.LinearGradient(0, top, 0, h, new int[] { alpha(landDark, 0),
                    alpha(landDark, 0xA0), alpha(landDark, 0xD2) }, new float[] { 0f, 0.5f, 1f },
                    android.graphics.Shader.TileMode.CLAMP);
        }
        bodyPaint.setColor(0xFF000000);
        bodyPaint.setShader(foot);
        c.drawRect(0, top, w, h, bodyPaint);
        bodyPaint.setShader(null);
        tempPaint.setTextSize(temp);
        tempPaint.setColor(landLight);
        labelPaint.setTextSize(big);
        labelPaint.setColor(landLight);
        smallPaint.setTextSize(small);
        smallPaint.setColor(alpha(landLight, 0xD8));
        float base = h - pad, x = pad + tempPaint.measureText(tempText) + dp(9);
        c.drawText(tempText, pad, base, tempPaint);
        // High and low at the end, where they fit beside the words.
        float end = w - pad;
        String sub = !messageText.isEmpty() ? messageText : cityText;
        float words = Math.max(labelPaint.measureText(conditionText), smallPaint.measureText(sub));
        if (messageText.isEmpty() && !rangeText.isEmpty()) {
            float r = smallPaint.measureText(rangeText);
            if (x + words + dp(12) + r <= end) {
                c.drawText(rangeText, end - r, base, smallPaint);
                end -= r + dp(12);
            } else if (sub.isEmpty())
                sub = rangeText;
        }
        if (end - x < dp(28))
            return;
        c.drawText(ellipsize(conditionText, labelPaint, end - x), x, sub.isEmpty() ? base : base - small * 1.35f,
                labelPaint);
        c.drawText(ellipsize(sub, smallPaint, end - x), x, base, smallPaint);
    }

    private int kind = KIND_UNKNOWN;
    private boolean isDay = true;
    private int ice = 0;
    private boolean animating = true;
    private int surface = 0xFF101418;
    private boolean lightSurface = false;
    private int textColor = Color.WHITE;

    private String tempText = "--\u00B0";
    private String conditionText = "Weather";
    private String cityText = "";
    private String rangeText = "";
    private String detailText = "";
    private String updatedText = "";
    private String messageText = "";


    public WeatherWidgetView(Context context) {
        super(context);
        density = context.getResources().getDisplayMetrics().density;
        rayPaint.setStyle(Paint.Style.STROKE);
        rayPaint.setStrokeCap(Paint.Cap.ROUND);
        dropPaint.setStyle(Paint.Style.STROKE);
        dropPaint.setStrokeCap(Paint.Cap.ROUND);
        boltPaint.setStyle(Paint.Style.FILL);
        tempPaint.setFakeBoldText(false);
        setClickable(true);
        setFocusable(true);
        seedParticles();
    }

    /** Maps an Open-Meteo WMO weather code to a scene kind. */
    public static int kindForCode(int code) {
        if (code < 0)
            return KIND_UNKNOWN;
        if (code == 0)
            return KIND_CLEAR;
        if (code == 1 || code == 2)
            return KIND_PARTLY;
        if (code == 3)
            return KIND_CLOUDY;
        if (code == 45 || code == 48)
            return KIND_FOG;
        if ((code >= 71 && code <= 77) || code == 85 || code == 86)
            return KIND_SNOW;
        if (code >= 95)
            return KIND_STORM;
        if ((code >= 51 && code <= 67) || (code >= 80 && code <= 82))
            return KIND_RAIN;
        return KIND_CLOUDY;
    }

    private float topRadius = 0f;
    private float bottomRadius = 0f;
    private final Path clipPath = new Path();
    private final float[] clipRadii = new float[8];
    private int clipW = -1;
    private int clipH = -1;

    /** Rounds the scene like the widget window (top and bottom corners). */
    public void setCornerRadii(float top, float bottom) {
        if (top == topRadius && bottom == bottomRadius)
            return;
        topRadius = Math.max(0f, top);
        bottomRadius = Math.max(0f, bottom);
        clipW = -1;
        invalidate();
    }

    public void setTypeface(Typeface tf) {
        Typeface base = tf != null ? tf : Typeface.DEFAULT;
        tempPaint.setTypeface(Typeface.create(base, Typeface.BOLD));
        labelPaint.setTypeface(Typeface.create(base, Typeface.BOLD));
        smallPaint.setTypeface(base);
        invalidate();
    }

    /** Text colour of the widgets and colour of the card behind this view. */
    public void setColors(int textColor, int surface) {
        this.textColor = textColor;
        this.surface = surface | 0xFF000000;
        lightSurface = Color.luminance(this.surface) > 0.4f;
        invalidate();
    }

    public void setData(int code, boolean isDay, String temp, String condition, String city,
            String range, String details, String updated, String message) {
        this.kind = kindForCode(code);
        this.ice = Landscape.ice(code);
        this.isDay = isDay;
        this.tempText = temp != null ? temp : "--\u00B0";
        this.conditionText = condition != null ? condition : "";
        this.cityText = city != null ? city : "";
        this.rangeText = range != null ? range : "";
        this.detailText = details != null ? details : "";
        this.updatedText = updated != null ? updated : "";
        this.messageText = message != null ? message : "";
        setContentDescription(conditionText + " " + tempText + " " + cityText);
        invalidate();
    }

    public void setAnimating(boolean animating) {
        if (this.animating == animating)
            return;
        this.animating = animating;
        if (animating)
            invalidate();
    }

    private void seedParticles() {
        dropPhase = new float[8];
        for (int i = 0; i < dropPhase.length; i++)
            dropPhase[i] = random.nextFloat() * 0.15f;
        int stars = 26;
        starX = new float[stars];
        starY = new float[stars];
        for (int i = 0; i < stars; i++) {
            starX[i] = random.nextFloat();
            starY[i] = random.nextFloat() * 0.75f;
        }
    }

    private float dp(float v) {
        return v * density;
    }

    private static int alpha(int color, int a) {
        return (color & 0x00FFFFFF) | (Math.max(0, Math.min(255, a)) << 24);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0)
            return;
        float t = (SystemClock.uptimeMillis() - startMs) / 1000f;
        if (overLand) {
            drawOnLand(canvas, w, h);
            return;
        }
        if (LcdSkin.on()) {
            if (LcdSkin.modern()) {
                SkinFace.weather(canvas, w, h, kind, isDay, tempText, conditionText, rangeText, messageText, cityText,
                        detailText, smallPaint.getTypeface());
                return;
            }
            middle = LcdSkin.lcd() ? 0f : middle(w, h);
            if (!LcdSkin.lcd())
                drawMallScene(canvas, w, h, t);
            else
                drawLcdScene(canvas, w, h, t);
            drawText(canvas, w, h);
            if (animating && isShown())
                nextFrame(LCD_FRAME_MS);
            return;
        }
        int clipSave = -1;
        if (topRadius > 0f || bottomRadius > 0f) {
            if (w != clipW || h != clipH) {
                clipRadii[0] = clipRadii[1] = clipRadii[2] = clipRadii[3] = topRadius;
                clipRadii[4] = clipRadii[5] = clipRadii[6] = clipRadii[7] = bottomRadius;
                clipPath.reset();
                tmpRect.set(0, 0, w, h);
                clipPath.addRoundRect(tmpRect, clipRadii, Path.Direction.CW);
                clipW = w;
                clipH = h;
            }
            clipSave = canvas.save();
            canvas.clipPath(clipPath);
        }

        middle = middle(w, h);
        drawScene(canvas, w, h, t);
        drawText(canvas, w, h);
        if (clipSave >= 0)
            canvas.restoreToCount(clipSave);

        if (animating && isShown())
            nextFrame(kind == KIND_RAIN || kind == KIND_SNOW || kind == KIND_STORM ? FRAME_MS : CALM_FRAME_MS);
    }

    // ── Flat art (1.31.0) ──
    // One picture beside the text, like a weather icon: plain shapes in plain
    // colours. No light, no shading, no glow, nothing behind the text.

    /** How far the picture and the text move down to stand in the middle of a tall card. */
    private float middle = 0f;

    private float middle(int w, int h) {
        if (h < dp(96))
            return 0f;
        float pad = Math.max(dp(10), Math.min(w, h) * 0.08f);
        float temp = Math.max(dp(20), Math.min(h * 0.38f, w * 0.22f));
        float label = Math.max(dp(10), Math.min(temp * 0.34f, dp(15))), small = Math.max(dp(9), label * 0.82f);
        tempPaint.setTextSize(temp);
        float block = (cityText.isEmpty() ? 0f : small + dp(4)) - tempPaint.getFontMetrics().ascent * 0.92f
                + label + dp(6) + small + dp(4);
        return Math.max(0f, (h - pad * 1.8f - small - dp(13) - block) / 2f);
    }

    /** Half the size of the picture. */
    private float artSize(int w, int h) {
        return h < dp(96) ? Math.min(h * 0.36f, dp(34)) : Math.min(Math.min(h * 0.25f, w * 0.19f), dp(50));
    }

    private float artX(int w, int h) {
        return w - Math.max(dp(10), Math.min(w, h) * 0.08f) - artSize(w, h) * 1.12f;
    }

    private void drawScene(Canvas c, int w, int h, float t) {
        float u = artSize(w, h), cx = artX(w, h);
        float cy = h < dp(96) ? h / 2f : Math.max(dp(10), Math.min(w, h) * 0.08f) + u + middle;
        int sun = lightSurface ? 0xFFF2A21C : 0xFFFFC548;
        int moon = lightSurface ? 0xFF6F7DB0 : 0xFFE3E8FA;
        int front = lightSurface ? 0xFFA9B8CA : 0xFFE6EBF2, back = lightSurface ? 0xFF8496AC : 0xFF9FAEC2;
        int water = lightSurface ? 0xFF2F7FD6 : 0xFF69B1FF;
        float sway = u * 0.05f * (float) Math.sin(t * 0.7f);
        if (kind == KIND_CLEAR || kind == KIND_UNKNOWN || kind == KIND_PARTLY) {
            boolean clear = kind != KIND_PARTLY;
            float x = clear ? cx : cx + u * 0.34f, y = clear ? cy : cy - u * 0.30f, r = u * (clear ? 0.50f : 0.38f);
            if (isDay)
                drawSun(c, x, y, r, sun, t);
            else {
                bodyPaint.setColor(moon);
                drawMoon(c, x, y, r * 1.22f);
                drawStars(c, cx, cy, u, moon, t);
            }
            if (!clear)
                drawCloud(c, cx - u * 0.16f + sway, cy + u * 0.34f, u * 0.80f, front);
            return;
        }
        boolean falls = kind == KIND_RAIN || kind == KIND_SNOW || kind == KIND_STORM;
        float y = falls || kind == KIND_FOG ? cy - u * 0.20f : cy + u * 0.16f;
        if (falls)
            drawFall(c, cx, y + u * 0.34f, u, water, t);
        if (kind == KIND_CLOUDY)
            drawCloud(c, cx + u * 0.42f - sway, y - u * 0.34f, u * 0.58f, back);
        drawCloud(c, cx - (kind == KIND_CLOUDY ? u * 0.12f : 0f) + sway, y, u * 0.86f, kind == KIND_STORM ? back : front);
        if (kind == KIND_STORM)
            drawBolt(c, cx, y + u * 0.10f, u, sun, t);
        if (kind == KIND_FOG) {
            rayPaint.setColor(back);
            rayPaint.setStrokeWidth(u * 0.11f);
            for (int i = 0; i < 2; i++) {
                float drift = u * 0.10f * (float) Math.sin(t * 0.6f + i * 2.2f), ly = y + u * (0.64f + i * 0.26f);
                c.drawLine(cx - u * (0.72f - i * 0.24f) + drift, ly, cx + u * (0.52f + i * 0.20f) + drift, ly, rayPaint);
            }
        }
    }

    private void drawSun(Canvas c, float cx, float cy, float r, int color, float t) {
        rayPaint.setColor(color);
        rayPaint.setStrokeWidth(r * 0.20f);
        for (int i = 0; i < 8; i++) {
            double a = i * Math.PI / 4 + t * 0.12;
            float cos = (float) Math.cos(a), sin = (float) Math.sin(a);
            c.drawLine(cx + cos * r * 1.42f, cy + sin * r * 1.42f, cx + cos * r * 1.80f, cy + sin * r * 1.80f, rayPaint);
        }
        bodyPaint.setColor(color);
        c.drawCircle(cx, cy, r, bodyPaint);
    }

    private final Path moonPath = new Path();

    private void drawMoon(Canvas c, float cx, float cy, float r) {
        int color = bodyPaint.getColor();
        bodyPaint.setColor(alpha(color, 0x3A));
        c.drawCircle(cx, cy, r, bodyPaint);
        bodyPaint.setColor(color);
        Landscape.lit(moonPath, cx, cy, r, Landscape.moonNow());
        c.drawPath(moonPath, bodyPaint);
    }

    private void drawStars(Canvas c, float cx, float cy, float u, int color, float t) {
        for (int i = 0; i < 3; i++) {
            starPaint.setColor(alpha(color, Math.round(150 + 90 * (float) Math.sin(t * 1.4f + i * 2.1f))));
            c.drawCircle(cx + u * (i == 0 ? 0.88f : i == 1 ? 0.74f : -0.86f), cy + u * (i == 0 ? 0.50f : i == 1 ? -0.86f : -0.62f),
                    u * (i == 0 ? 0.065f : 0.05f), starPaint);
        }
    }

    /** Flat base, three round tops; {@code s} is half the width. */
    private void drawCloud(Canvas c, float x, float y, float s, int color) {
        cloudPath.rewind();
        cloudPath.addCircle(x - s * 0.52f, y + s * 0.06f, s * 0.36f, Path.Direction.CW);
        cloudPath.addCircle(x + s * 0.02f, y - s * 0.20f, s * 0.52f, Path.Direction.CW);
        cloudPath.addCircle(x + s * 0.60f, y + s * 0.08f, s * 0.34f, Path.Direction.CW);
        tmpRect.set(x - s * 0.88f, y - s * 0.08f, x + s * 0.94f, y + s * 0.42f);
        cloudPath.addRoundRect(tmpRect, s * 0.25f, s * 0.25f, Path.Direction.CW);
        cloudPaint.setColor(color);
        c.drawPath(cloudPath, cloudPaint);
    }

    /** Rain or snow out of the cloud: a few drops, each on its own beat. */
    private void drawFall(Canvas c, float cx, float top, float u, int water, float t) {
        int n = kind == KIND_STORM ? 4 : 5;
        dropPaint.setStrokeWidth(u * 0.085f);
        for (int i = 0; i < n; i++) {
            // Freezing rain is part flakes, hail is part stones as fast as the drops.
            boolean snow = kind == KIND_SNOW || ice == 1 && i % 2 == 0, stone = ice == 2 && i % 3 == 0;
            float p = (dropPhase[i] + i * 0.21f + t * (snow ? 0.32f : 1.05f)) % 1f;
            float x = cx + u * (-0.60f + 1.2f * i / (n - 1)) + (snow ? u * 0.05f * (float) Math.sin(t * 1.6f + i) : -p * u * 0.12f);
            float y = top + p * u * 0.72f;
            // In from the cloud, out before the end.
            int a = Math.round(255 * Math.min(1f, Math.min(p, 1f - p) * 5f));
            if (snow || stone) {
                flakePaint.setColor(alpha(lightSurface ? 0xFF6E9BCB : 0xFFFFFFFF, a));
                c.drawCircle(x, y, u * (stone ? 0.105f : 0.075f), flakePaint);
            } else {
                dropPaint.setColor(alpha(water, a));
                c.drawLine(x, y, x - u * 0.04f, y + u * 0.20f, dropPaint);
            }
        }
    }

    private void drawBolt(Canvas c, float cx, float y, float u, int color, float t) {
        // On the cloud all the time; it goes out for a blink now and then.
        float cycle = t % 4.5f;
        boolean off = cycle > 0.10f && cycle < 0.18f || cycle > 0.30f && cycle < 0.36f;
        boltPath.rewind();
        boltPath.moveTo(cx + u * 0.12f, y);
        boltPath.lineTo(cx - u * 0.22f, y + u * 0.50f);
        boltPath.lineTo(cx - u * 0.01f, y + u * 0.50f);
        boltPath.lineTo(cx - u * 0.12f, y + u * 0.96f);
        boltPath.lineTo(cx + u * 0.28f, y + u * 0.36f);
        boltPath.lineTo(cx + u * 0.06f, y + u * 0.36f);
        boltPath.lineTo(cx + u * 0.20f, y);
        boltPath.close();
        boltPaint.setColor(off ? alpha(color, 0x50) : color);
        c.drawPath(boltPath, boltPaint);
    }

    // LCD skins: the same weather as pixel sprites, at 6 fps.
    private static final long LCD_FRAME_MS = 166L;
    private LcdSkin.Raster raster;
    private static final String[] PX_SUN = {
            "     ###     ", "   #######   ", "  #########  ", " ########### ", " ########### ",
            "#############", "#############", "#############", " ########### ", " ########### ",
            "  #########  ", "   #######   ", "     ###     " };
    private static final String[] PX_CLOUD = {
            "        #####         ", "      ##ooooo##       ", "     #ooooooooo#      ",
            "  ####oooooooooo###   ", " #oooooooooooooooo.#  ", "#oooooooooooooooooo.# ",
            "#ooooooooooooooooo..# ", "#oooooooooooooo....#  ", " #................#   ", "  ################    " };
    private static final String[] PX_BOLT = {
            "    ###", "   ### ", "  ###  ", " ######", "   ### ", "  ###  ", " ##    ", "##     ", "#      " };
    private static final String[] PX_FLAKE = { "# #", " # ", "# #" };

    private final Paint mallPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path mallPath = new Path();

    /** Cut-out paper weather: flat colours, ink outlines, a hard shadow. */
    private void drawMallScene(Canvas c, int w, int h, float t) {
        float u = Math.min(h * 0.40f, dp(38)); // radius of the picture
        float cx = w - u * 1.15f - dp(6), cy = h < dp(96) ? h / 2f : u * 1.15f + dp(4) + middle;
        Paint p = mallPaint;
        p.setStrokeJoin(Paint.Join.ROUND);
        p.setStrokeCap(Paint.Cap.ROUND);
        boolean sky = kind == KIND_CLEAR || kind == KIND_PARTLY || kind == KIND_UNKNOWN;
        boolean calm = LcdSkin.painted(LcdSkin.active);
        if (sky && isDay && calm) {
            // Plain sun: a disc and eight fine rays, turning very slowly.
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(u * 0.075f);
            p.setColor(tone(LcdSkin.YELLOW));
            for (int i = 0; i < 8; i++) {
                double a = Math.PI * i / 4 + t * 0.05;
                float ca = (float) Math.cos(a), sa = (float) Math.sin(a);
                c.drawLine(cx + ca * u * 0.70f, cy + sa * u * 0.70f, cx + ca * u * 0.90f, cy + sa * u * 0.90f, p);
            }
            mallPath.reset();
            mallPath.addCircle(cx, cy, u * 0.48f, Path.Direction.CW);
            inkFill(c, LcdSkin.YELLOW);
        } else if (sky && isDay) {
            c.save();
            c.rotate((float) Math.sin(t * 0.9f) * 9f, cx, cy);
            mallPath.reset();
            for (int i = 0; i < 24; i++) {
                double a = Math.PI * i / 12;
                float r = u * (i % 2 == 0 ? 0.98f : 0.66f);
                float x = cx + (float) Math.cos(a) * r, y = cy + (float) Math.sin(a) * r;
                if (i == 0)
                    mallPath.moveTo(x, y);
                else
                    mallPath.lineTo(x, y);
            }
            mallPath.close();
            cutOut(c, 0xFFFF7F6B);
            mallPath.reset();
            mallPath.addCircle(cx, cy, u * 0.52f, Path.Direction.CW);
            inkFill(c, LcdSkin.YELLOW);
            c.restore();
        } else if (sky) {
            for (int i = 0; i < 3 && !calm; i += 2)
                LcdSkin.drawConfetti(c, p, 2, cx - u * (1.15f - i * 0.2f),
                        cy + u * (i - 1) * 0.72f, u * (0.20f + 0.05f * (float) Math.sin(t * 2 + i * 2)),
                        tone(i == 0 ? LcdSkin.PINK : 0xFF2BB5B0));
            mallPath.reset();
            mallPath.addCircle(cx, cy, u * 0.70f, Path.Direction.CW);
            cutOut(c, SidePage.mix(LcdSkin.paper(), LcdSkin.ink(), 0.30f));
            Landscape.lit(mallPath, cx, cy, u * 0.70f, Landscape.moonNow());
            inkFill(c, LcdSkin.YELLOW);
        }
        if (kind != KIND_CLEAR && kind != KIND_UNKNOWN) {
            float sway = (float) Math.sin(t * 0.8f) * u * 0.06f;
            boolean wet = kind == KIND_RAIN || kind == KIND_STORM || kind == KIND_SNOW;
            float y = kind == KIND_PARTLY ? cy + u * 0.38f : wet ? cy - u * 0.22f : cy;
            if (wet) {
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(u * 0.11f);
                for (int i = 0; i < 4; i++) {
                    float f = (t * (kind == KIND_SNOW ? 0.35f : 1.1f) + i * 0.37f) % 1f;
                    float x = cx - u * 0.62f + i * u * 0.42f - f * u * 0.14f, yy = y + u * (0.42f + f * 0.62f);
                    p.setColor(tone(i % 2 == 0 ? 0xFF2BB5B0 : LcdSkin.PURPLE));
                    if (kind == KIND_SNOW)
                        c.drawCircle(x, yy, u * 0.05f, p);
                    else
                        c.drawLine(x, yy, x - u * 0.07f, yy + u * 0.2f, p);
                }
            }
            float x = cx + sway;
            mallPath.reset();
            mallPath.addCircle(x - u * 0.45f, y + u * 0.08f, u * 0.33f, Path.Direction.CW);
            Path puff = new Path();
            puff.addCircle(x, y - u * 0.16f, u * 0.47f, Path.Direction.CW);
            mallPath.op(puff, Path.Op.UNION);
            puff.reset();
            puff.addCircle(x + u * 0.49f, y + u * 0.09f, u * 0.32f, Path.Direction.CW);
            mallPath.op(puff, Path.Op.UNION);
            puff.reset();
            puff.addRoundRect(x - u * 0.78f, y + u * 0.05f, x + u * 0.81f, y + u * 0.41f,
                    u * 0.18f, u * 0.18f, Path.Direction.CW);
            mallPath.op(puff, Path.Op.UNION);
            cutOut(c, kind == KIND_STORM ? 0xFFC3A2E3 : kind == KIND_RAIN ? 0xFFBFE6E2 : 0xFFFFFFFF);
            if (kind == KIND_FOG) {
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(u * 0.10f);
                p.setColor(tone(0xFF2BB5B0));
                for (int i = 0; i < 2; i++)
                    c.drawLine(cx - u * 0.7f + i * u * 0.2f - sway, y + u * (0.62f + i * 0.24f),
                            cx + u * 0.5f + i * u * 0.2f - sway, y + u * (0.62f + i * 0.24f), p);
            }
            if (kind == KIND_STORM && (t % 2.4f) < 1.7f) {
                mallPath.reset();
                mallPath.moveTo(cx + u * 0.10f, y + u * 0.12f);
                mallPath.lineTo(cx - u * 0.24f, y + u * 0.68f);
                mallPath.lineTo(cx, y + u * 0.62f);
                mallPath.lineTo(cx - u * 0.12f, y + u * 1.12f);
                mallPath.lineTo(cx + u * 0.32f, y + u * 0.46f);
                mallPath.lineTo(cx + u * 0.08f, y + u * 0.50f);
                mallPath.close();
                inkFill(c, LcdSkin.YELLOW);
            }
        }
    }

    /** Colours of the scene in the painted skins. */
    private static int tone(int color) {
        int skin = LcdSkin.active;
        if (!LcdSkin.painted(skin))
            return color;
        boolean sun = color == LcdSkin.YELLOW, light = color == 0xFFFFFFFF || color == 0xFFBFE6E2 || color == 0xFFC3A2E3;
        if (skin == LcdSkin.COMIC)
            return sun ? SkinArt.YELLOW : light ? color == 0xFFFFFFFF ? color : 0xFFD5DADF : 0xFF3F4A56;
        if (LcdSkin.sheet(skin))
            return sun ? 0xFFEBA24A : light ? color == 0xFFFFFFFF ? 0xFFFFFDF8 : 0xFFB9CFC4 : 0xFF4F8780;
        if (skin == LcdSkin.GLASS)
            return sun ? 0xFFFFD27A : light ? 0xFFFFFFFF : 0xFFC9DAFF;
        return LcdSkin.shade(skin, sun ? 2 : 3);
    }

    /** Shape in the material of the painted skins; false for the others. */
    private boolean material(Canvas c, int color) {
        int skin = LcdSkin.active;
        if (!LcdSkin.painted(skin))
            return false;
        color = tone(color);
        if (LcdSkin.sheet(skin))
            SkinArt.softShadow(c, mallPath, 1.5f, 3);
        boolean line = LcdSkin.cyber(skin);
        mallPaint.setStyle(Paint.Style.FILL);
        mallPaint.setColor(line ? LcdSkin.mix(LcdSkin.paper(), color, 0.10f) : skin == LcdSkin.GLASS ? LcdSkin.alpha(color, 0xF0) : color);
        c.drawPath(mallPath, mallPaint);
        if (!LcdSkin.sheet(skin)) {
            mallPaint.setStyle(Paint.Style.STROKE);
            mallPaint.setStrokeWidth(dp(skin == LcdSkin.COMIC ? 1.8f : line ? 1.5f : 0.8f));
            mallPaint.setColor(skin == LcdSkin.COMIC ? LcdSkin.ink() : skin == LcdSkin.GLASS ? 0xE6FFFFFF : color);
            c.drawPath(mallPath, mallPaint);
        }
        return true;
    }

    private void cutOut(Canvas c, int color) {
        if (material(c, color))
            return;
        float o = dp(2.2f);
        c.save();
        c.translate(o, o);
        mallPaint.setStyle(Paint.Style.FILL_AND_STROKE);
        mallPaint.setStrokeWidth(dp(1.6f));
        mallPaint.setColor(LcdSkin.ink());
        c.drawPath(mallPath, mallPaint);
        c.restore();
        inkFill(c, color);
    }

    private void inkFill(Canvas c, int color) {
        if (material(c, color))
            return;
        mallPaint.setStyle(Paint.Style.FILL);
        mallPaint.setColor(color);
        c.drawPath(mallPath, mallPaint);
        mallPaint.setStyle(Paint.Style.STROKE);
        mallPaint.setStrokeWidth(dp(1.6f));
        mallPaint.setColor(LcdSkin.ink());
        c.drawPath(mallPath, mallPaint);
    }

    /** The disc in a light shade, its lit part in full. */
    private static void pixelMoon(LcdSkin.Raster r, int cx, int cy) {
        float phase = Landscape.south ? 1f - Landscape.moonNow() : Landscape.moonNow();
        float edge = (float) Math.cos(2 * Math.PI * phase);
        for (int y = -6; y <= 6; y++) {
            float half = (float) Math.sqrt(6.4f * 6.4f - y * y);
            for (int x = -6; x <= 6; x++) {
                if (Math.abs(x) > half)
                    continue;
                boolean on = phase < 0.5f ? x >= edge * half : x <= -edge * half;
                r.dot(cx + x, cy + y, on ? 3 : 1);
            }
        }
    }

    private void drawLcdScene(Canvas canvas, int w, int h, float t) {
        if (raster == null)
            raster = new LcdSkin.Raster();
        LcdSkin.Raster r = raster;
        r.prepare(w, h, Math.max(3, Math.round(Math.max(dp(1.8f), Math.min(w, h) / 46f))), LcdSkin.active);
        int step = (int) (t * 6f);
        boolean small = r.h < 32;
        int cx = r.w - 13;
        int cy = small ? r.h / 2 : 12;
        if (!isDay && kind != KIND_RAIN && kind != KIND_STORM) {
            // Short cards print the text beside the sky: keep the stars off it.
            float sky = small ? Math.min(r.w * 0.55f, 26f) : r.w * 0.55f;
            for (int i = 0; i < (small ? 7 : 14); i++) {
                boolean bright = (step / 3 + i * 5) % 7 != 0;
                r.dot((int) (r.w - sky + starX[i] * sky), (int) (starY[i] * r.h), bright ? 2 : 1);
            }
        }
        if (kind == KIND_CLEAR || kind == KIND_PARTLY || kind == KIND_UNKNOWN) {
            if (isDay)
                r.sprite(PX_SUN, cx - 6, cy - 6);
            else
                pixelMoon(r, cx, cy);
            if (isDay) {
                // Rays alternate between straight and diagonal.
                boolean a = (step / 3) % 2 == 0;
                for (int k = 8; k < (a ? 11 : 10); k++) {
                    r.dot(cx, cy - k, 3);
                    r.dot(cx, cy + k, 3);
                    r.dot(cx - k, cy, 3);
                    r.dot(cx + k, cy, 3);
                }
                for (int k = 6; k < (a ? 8 : 9); k++) {
                    r.dot(cx - k, cy - k, 3);
                    r.dot(cx + k, cy - k, 3);
                    r.dot(cx - k, cy + k, 3);
                    r.dot(cx + k, cy + k, 3);
                }
            }
        }
        if (kind != KIND_CLEAR && kind != KIND_UNKNOWN) {
            int sway = (int) Math.round(Math.sin(t * 0.8f) * 2);
            int x = r.w - 24 + sway;
            int y = kind == KIND_PARTLY ? cy + 2 : Math.max(1, cy - 8);
            if (kind == KIND_CLOUDY || kind == KIND_FOG)
                r.sprite(PX_CLOUD, x - 9 - 2 * sway, y + 5);
            r.sprite(PX_CLOUD, x, y);
            int under = y + 11;
            int depth = Math.max(4, r.h - under - (small ? 0 : 6));
            if (kind == KIND_RAIN || kind == KIND_STORM) {
                for (int i = 0; i < 6; i++) {
                    int d = (step * 2 + i * 7) % depth;
                    int px = x + 3 + i * 3 - d / 4;
                    r.dot(px, under + d, 3);
                    r.dot(px, under + d + 1, 3);
                }
            } else if (kind == KIND_SNOW) {
                for (int i = 0; i < 4; i++) {
                    int d = (step / 2 + i * 5) % depth;
                    r.sprite(PX_FLAKE, x + 1 + i * 5 + (d / 3) % 2, under + d);
                }
            } else if (kind == KIND_FOG) {
                for (int j = 0; j < 3; j++)
                    for (int i = 0; i < 22; i++)
                        if ((i + step / 3 + j * 3) % 7 != 0)
                            r.dot(x - 2 + i, under + 6 + j * 3, 2);
            }
            if (kind == KIND_STORM && step % 14 < 5 && step % 14 != 2)
                r.sprite(PX_BOLT, x + 7, under - 1);
        }
        r.draw(canvas);
    }

    private void drawText(Canvas c, int w, int h) {
        float pad = Math.max(dp(10), Math.min(w, h) * 0.08f);
        boolean lcd = LcdSkin.on();
        int light = lcd ? LcdSkin.ink() : textColor;
        int soft = lcd ? LcdSkin.ink() : alpha(textColor, Math.round(Color.alpha(textColor) * 0.85f));

        boolean compact = h < dp(96);
        float tempSize = Math.max(dp(20), Math.min(h * (compact ? 0.48f : 0.38f), w * 0.22f));
        tempPaint.setTextSize(tempSize);
        tempPaint.setColor(light);
        float labelSize = Math.max(dp(10), Math.min(tempSize * 0.34f, dp(15)));
        labelPaint.setTextSize(labelSize);
        labelPaint.setColor(light);
        float smallSize = Math.max(dp(9), labelSize * 0.82f);
        smallPaint.setTextSize(smallSize);
        smallPaint.setColor(soft);

        float maxTextW = w - pad * 2;
        float y = pad + middle;
        if (!cityText.isEmpty() && !compact) {
            y += smallSize;
            c.drawText(ellipsize(cityText.toUpperCase(java.util.Locale.ROOT), smallPaint, maxTextW * 0.7f),
                    pad, y, smallPaint);
            y += dp(4);
        }
        Paint.FontMetrics fm = tempPaint.getFontMetrics();
        y += -fm.ascent * 0.92f;
        c.drawText(tempText, pad, y, tempPaint);
        float tempRight = pad + tempPaint.measureText(tempText);

        if (compact) {
            // One line beside the temperature: condition, then range.
            float x = tempRight + dp(10);
            float avail = w - x - pad;
            if (!lcd)
                avail = Math.max(dp(40) + 1, artX(w, h) - artSize(w, h) * 1.12f - dp(6) - x);
            if (!LcdSkin.lcd() && lcd)
                avail = Math.max(dp(40) + 1, avail - (LcdSkin.active == LcdSkin.ANALOG
                        ? Math.min(h * 0.80f, dp(92)) + dp(6) : Math.min(h * 0.75f, dp(64))
                        + (LcdSkin.cyber(LcdSkin.active) ? dp(6) : 0f)));
            else if (lcd && raster != null && avail - 20 * raster.cell > dp(40))
                avail -= 20 * raster.cell - pad;
            if (avail > dp(40)) {
                c.drawText(ellipsize(conditionText, labelPaint, avail), x, y - tempSize * 0.42f,
                        labelPaint);
                String sub = !messageText.isEmpty() ? messageText
                        : (!rangeText.isEmpty() ? rangeText : cityText);
                c.drawText(ellipsize(sub, smallPaint, avail), x, y - tempSize * 0.42f + smallSize + dp(3),
                        smallPaint);
            }
            return;
        }

        y += labelSize + dp(6);
        c.drawText(ellipsize(conditionText, labelPaint, maxTextW), pad, y, labelPaint);
        String line2 = !messageText.isEmpty() ? messageText : rangeText;
        if (!line2.isEmpty() && y + smallSize + dp(4) < h - pad * 0.5f) {
            y += smallSize + dp(4);
            c.drawText(ellipsize(line2, smallPaint, maxTextW), pad, y, smallPaint);
        }
        // Bottom row: details on the left, update time on the right.
        float bottom = h - pad * 0.8f;
        if (bottom - smallSize > y + dp(4)) {
            if (!detailText.isEmpty()) {
                float chipW = Math.min(maxTextW * 0.72f, smallPaint.measureText(detailText) + dp(14));
                chipPaint.setColor(lcd ? LcdSkin.paper() : alpha(textColor, 0x18));
                tmpRect.set(pad - dp(5), bottom - smallSize - dp(5), pad - dp(5) + chipW,
                        bottom + dp(5));
                c.drawRoundRect(tmpRect, dp(9), dp(9), chipPaint);
                c.drawText(ellipsize(detailText, smallPaint, chipW - dp(12)), pad + dp(2), bottom, smallPaint);
            }
            if (!updatedText.isEmpty()) {
                float uw = smallPaint.measureText(updatedText);
                if (uw < maxTextW * 0.4f)
                    c.drawText(updatedText, w - pad - uw, bottom, smallPaint);
            }
        }
    }

    private static String ellipsize(String text, Paint paint, float maxWidth) {
        if (text == null || text.isEmpty() || maxWidth <= 0)
            return "";
        if (paint.measureText(text) <= maxWidth)
            return text;
        String ell = "\u2026";
        int end = text.length();
        while (end > 0 && paint.measureText(text, 0, end) + paint.measureText(ell) > maxWidth)
            end--;
        return end <= 0 ? "" : text.substring(0, end) + ell;
    }

    @Override
    protected void onVisibilityChanged(View changedView, int visibility) {
        super.onVisibilityChanged(changedView, visibility);
        if (visibility == VISIBLE && animating)
            invalidate();
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        invalidate();
    }
}
