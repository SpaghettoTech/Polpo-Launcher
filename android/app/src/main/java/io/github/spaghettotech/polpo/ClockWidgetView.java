package io.github.spaghettotech.polpo;

import android.app.AlarmManager;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.os.Build;
import android.text.format.DateFormat;
import android.util.DisplayMetrics;
import android.view.View;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;

/**
 * Home-screen clock widget, drawn by hand so the type is sized to the card
 * with no clipping and no ellipsis.
 *
 * <p>Digital: large tabular time (colon in the accent colour, AM/PM and
 * optional seconds small beside the minutes), a thin accent rule and a
 * spaced caps date line, plus the next alarm when one is set. Wide cards put
 * the date on the right of the time, tall and square cards stack it below,
 * small cards keep only the time.</p>
 *
 * <p>Analog: a themed face with 12 ticks, round-capped hands and an optional
 * accent seconds hand, square-fitted and centred, with a compact date below
 * or inside the face when there is room.</p>
 *
 * <p>The view ticks itself on the minute boundary (or every second when the
 * seconds are shown) and only while it is visible. All layout work happens
 * when the size, the text or the style changes; onDraw does not allocate.</p>
 */
public class ClockWidgetView extends View {

    private static final float REF = 100f;
    private static final float SMALL_RATIO = 0.30f;
    private static final float DATE_SPACING = 0.16f;
    private static final float ALARM_SPACING = 0.06f;
    private static final String[] TWO_DIGITS = new String[60];

    static {
        for (int i = 0; i < 60; i++)
            TWO_DIGITS[i] = (i < 10 ? "0" : "") + i;
    }

    private final Paint timePaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
    private final Paint colonPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
    private final Paint smallPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
    private final Paint datePaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
    private final Paint alarmPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
    private final Paint rulePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glyphPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint facePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ringPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint majorTickPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint minorTickPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint hourHandPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint minuteHandPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint secondHandPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint capPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint capAccentPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private final Rect bounds = new Rect();
    private final Calendar calendar = Calendar.getInstance();
    private final float[] glyphLines = new float[16];
    private final float[] majorTicks = new float[16];
    private final float[] minorTicks = new float[32];

    private Typeface baseTypeface = Typeface.DEFAULT;
    private int textColor = Color.WHITE;
    private int subColor = Color.LTGRAY;
    private int accentColor = Color.CYAN;
    private boolean analog = false;
    private boolean showSeconds = false;

    // Current strings (minute resolution).
    private String hours = "--";
    private String minutes = "--";
    private String ampm = "";
    private String date = "";
    private String alarm = "";
    private String signature = "";
    private int currentSecond = 0;

    // ── Digital layout ──
    private boolean layoutValid = false;
    private boolean drawDate;
    private boolean drawAlarm;
    private boolean drawRule;
    private float hoursX, colonX, minutesX, suffixX, timeBaseline, colonBaseline;
    private float ampmBaseline, secondsBaseline;
    private float ruleX1, ruleY1, ruleX2, ruleY2;
    private float dateX, dateBaseline;
    private float alarmTextX, alarmBaseline;

    // ── Analog layout ──
    private float faceCx, faceCy, faceR;
    private float hourLen, minuteLen, secondLen, secondTail, capR, capAccentR;

    private boolean attached = false;
    private boolean aggregatedVisible = false;
    private boolean ticking = false;

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            refresh();
            scheduleTick();
        }
    };

    public ClockWidgetView(Context context) {
        super(context);
        timePaint.setFontFeatureSettings("tnum");
        colonPaint.setFontFeatureSettings("tnum");
        smallPaint.setFontFeatureSettings("tnum");
        alarmPaint.setFontFeatureSettings("tnum");
        datePaint.setLetterSpacing(DATE_SPACING);
        alarmPaint.setLetterSpacing(ALARM_SPACING);
        timePaint.setLetterSpacing(-0.01f);
        rulePaint.setStyle(Paint.Style.STROKE);
        rulePaint.setStrokeCap(Paint.Cap.ROUND);
        glyphPaint.setStyle(Paint.Style.STROKE);
        glyphPaint.setStrokeCap(Paint.Cap.ROUND);
        facePaint.setStyle(Paint.Style.FILL);
        ringPaint.setStyle(Paint.Style.STROKE);
        majorTickPaint.setStyle(Paint.Style.STROKE);
        majorTickPaint.setStrokeCap(Paint.Cap.ROUND);
        minorTickPaint.setStyle(Paint.Style.STROKE);
        minorTickPaint.setStrokeCap(Paint.Cap.ROUND);
        hourHandPaint.setStyle(Paint.Style.STROKE);
        hourHandPaint.setStrokeCap(Paint.Cap.ROUND);
        minuteHandPaint.setStyle(Paint.Style.STROKE);
        minuteHandPaint.setStrokeCap(Paint.Cap.ROUND);
        secondHandPaint.setStyle(Paint.Style.STROKE);
        secondHandPaint.setStrokeCap(Paint.Cap.ROUND);
        capPaint.setStyle(Paint.Style.FILL);
        capAccentPaint.setStyle(Paint.Style.FILL);
        applyTypefaces();
        applyColors();
        refresh();
    }

    // ─── Public API ──────────────────────────────────────────────────────

    public void setStyle(Typeface typeface, int text, int sub, int accent) {
        baseTypeface = typeface != null ? typeface : Typeface.DEFAULT;
        textColor = text;
        subColor = sub;
        accentColor = accent;
        applyTypefaces();
        applyColors();
        layoutValid = false;
        invalidate();
    }

    public void setAnalog(boolean value) {
        if (analog == value)
            return;
        analog = value;
        layoutValid = false;
        invalidate();
    }

    public boolean isAnalog() {
        return analog;
    }

    public void setShowSeconds(boolean value) {
        if (showSeconds == value)
            return;
        showSeconds = value;
        layoutValid = false;
        refresh();
        if (ticking)
            scheduleTick();
        invalidate();
    }

    /** Re-reads the time, the date and the next alarm. */
    public void refresh() {
        Context ctx = getContext();
        long nowMs = System.currentTimeMillis();
        Date now = new Date(nowMs);
        calendar.setTimeInMillis(nowMs);
        Locale locale = Locale.getDefault();
        boolean is24 = DateFormat.is24HourFormat(ctx);
        int hour = calendar.get(Calendar.HOUR_OF_DAY);
        int minute = calendar.get(Calendar.MINUTE);
        currentSecond = calendar.get(Calendar.SECOND);
        String newHours;
        String newAmpm;
        if (is24) {
            newHours = TWO_DIGITS[hour];
            newAmpm = "";
        } else {
            int h12 = hour % 12 == 0 ? 12 : hour % 12;
            newHours = String.valueOf(h12);
            newAmpm = new SimpleDateFormat("a", locale).format(now).toUpperCase(locale);
        }
        String newMinutes = TWO_DIGITS[minute];
        String weekday = stripDot(new SimpleDateFormat("EEE", locale).format(now));
        String dayMonth = stripDot(new SimpleDateFormat("d MMM", locale).format(now));
        String newDate = (weekday + " · " + dayMonth).toUpperCase(locale);
        String newAlarm = nextAlarmLabel(ctx, nowMs, is24, locale);
        String sig = newHours + "|" + newMinutes + "|" + newAmpm + "|" + newDate + "|" + newAlarm;
        if (!sig.equals(signature)) {
            signature = sig;
            hours = newHours;
            minutes = newMinutes;
            ampm = newAmpm;
            date = newDate;
            alarm = newAlarm;
            layoutValid = false;
            String spoken = newHours + ":" + newMinutes
                    + (newAmpm.isEmpty() ? "" : " " + newAmpm) + ", " + weekday + " " + dayMonth
                    + (newAlarm.isEmpty() ? "" : ", alarm " + newAlarm);
            setContentDescription(spoken);
            invalidate();
        } else if (showSeconds || analog) {
            invalidate();
        }
    }

    // ─── Ticking ─────────────────────────────────────────────────────────

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        attached = true;
        updateTicking();
    }

    @Override
    protected void onDetachedFromWindow() {
        attached = false;
        updateTicking();
        super.onDetachedFromWindow();
    }

    @Override
    public void onVisibilityAggregated(boolean isVisible) {
        super.onVisibilityAggregated(isVisible);
        aggregatedVisible = isVisible;
        updateTicking();
    }

    private void updateTicking() {
        boolean active = attached && aggregatedVisible;
        if (active == ticking)
            return;
        ticking = active;
        if (active) {
            refresh();
            scheduleTick();
        } else {
            removeCallbacks(tick);
        }
    }

    private void scheduleTick() {
        removeCallbacks(tick);
        if (!ticking)
            return;
        long now = System.currentTimeMillis();
        long delay = showSeconds ? 1000L - (now % 1000L) + 15L : 60_000L - (now % 60_000L) + 40L;
        postDelayed(tick, delay);
    }

    // ─── Layout ──────────────────────────────────────────────────────────

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        layoutValid = false;
    }

    private void ensureLayout() {
        if (layoutValid)
            return;
        layoutValid = true;
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0)
            return;
        if (analog)
            layoutAnalog(w, h);
        else
            layoutDigital(w, h);
    }

    private void applyTypefaces() {
        Typeface light = baseTypeface;
        Typeface medium = baseTypeface;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            light = Typeface.create(baseTypeface, 300, false);
            medium = Typeface.create(baseTypeface, 500, false);
            if (LcdSkin.active == LcdSkin.MALL || LcdSkin.active == LcdSkin.COMIC
                    || LcdSkin.active == LcdSkin.ANALOG)
                light = medium = Typeface.create(baseTypeface, 700, false);
        }
        timePaint.setTypeface(light);
        colonPaint.setTypeface(light);
        smallPaint.setTypeface(medium);
        datePaint.setTypeface(medium);
        alarmPaint.setTypeface(medium);
    }

    private void applyColors() {
        timePaint.setColor(textColor);
        colonPaint.setColor(accentColor);
        smallPaint.setColor(subColor);
        datePaint.setColor(subColor);
        alarmPaint.setColor(subColor);
        rulePaint.setColor(accentColor);
        glyphPaint.setColor(accentColor);
        facePaint.setColor(withAlpha(textColor, 0x12));
        ringPaint.setColor(withAlpha(textColor, 0x45));
        majorTickPaint.setColor(textColor);
        minorTickPaint.setColor(withAlpha(textColor, 0x80));
        hourHandPaint.setColor(textColor);
        minuteHandPaint.setColor(textColor);
        secondHandPaint.setColor(accentColor);
        capPaint.setColor(textColor);
        capAccentPaint.setColor(accentColor);
    }

    private float measureSpaced(Paint p, String s) {
        if (s == null || s.isEmpty())
            return 0f;
        // measureText counts the letter spacing after the last glyph too.
        return p.measureText(s) - p.getLetterSpacing() * p.getTextSize();
    }

    private void layoutDigital(int w, int h) {
        DisplayMetrics dm = getResources().getDisplayMetrics();
        float dens = dm.density;
        float pad = clamp(Math.min(w, h) * 0.08f, 6f * dens, 18f * dens);
        float aw = w - 2f * pad - (LcdSkin.painted(LcdSkin.active) ? 14f * dens : 0f);
        float ah = h - 2f * pad;
        if (aw <= 0 || ah <= 0)
            return;
        float minSec = 9f * dm.scaledDensity;
        boolean hasSuffix = !ampm.isEmpty() || showSeconds;

        // Metrics per pixel of text size.
        timePaint.setTextSize(REF);
        colonPaint.setTextSize(REF);
        smallPaint.setTextSize(REF * SMALL_RATIO);
        float hoursW1 = timePaint.measureText(hours) / REF;
        float colonW1 = colonPaint.measureText(":") / REF;
        float minutesW1 = timePaint.measureText(minutes) / REF;
        float suffixColW = 0f;
        if (!ampm.isEmpty())
            suffixColW = smallPaint.measureText(ampm);
        if (showSeconds)
            suffixColW = Math.max(suffixColW, smallPaint.measureText("00"));
        float suffixW1 = hasSuffix ? (0.07f * REF + suffixColW) / REF : 0f;
        float tW1 = hoursW1 + colonW1 + minutesW1 + suffixW1;
        timePaint.getTextBounds("0123456789", 0, 10, bounds);
        float dTop1 = bounds.top / REF;
        float dBot1 = bounds.bottom / REF;
        float dH1 = dBot1 - dTop1;

        datePaint.setTextSize(REF);
        float dateW1 = measureSpaced(datePaint, date) / REF;
        datePaint.getTextBounds("0ABDEFGHMNOS", 0, 12, bounds);
        float dateTop1 = bounds.top / REF;
        float dateH1 = (bounds.bottom - bounds.top) / REF;

        alarmPaint.setTextSize(REF);
        alarmPaint.getTextBounds("0123456789", 0, 10, bounds);
        float aTop1 = bounds.top / REF;
        float aH1 = (bounds.bottom - bounds.top) / REF;
        float glyph1 = aH1 * 1.2f;
        float alarmW1 = alarm.isEmpty() ? 0f
                : glyph1 + 0.45f + measureSpaced(alarmPaint, alarm) / REF;
        final float alarmScale = 0.95f;

        boolean hasDate = !date.isEmpty();
        boolean hasAlarm = !alarm.isEmpty();
        float timeOnly = Math.min(aw / tW1, ah / dH1);
        boolean wideCard = aw / ah >= (LcdSkin.on() ? 3.2f : 2.0f);

        // Candidates in order of preference: [mode(0 stacked,1 wide), date, alarm].
        int[][] order = wideCard
                ? new int[][] { { 1, 1, 1 }, { 1, 1, 0 }, { 0, 1, 1 }, { 0, 1, 0 } }
                : new int[][] { { 0, 1, 1 }, { 0, 1, 0 }, { 1, 1, 1 }, { 1, 1, 0 } };
        int mode = -1;
        float s = timeOnly;
        float sec = 0f;
        boolean useDate = false;
        boolean useAlarm = false;
        for (int[] c : order) {
            boolean d = c[1] == 1 && hasDate;
            boolean a = c[2] == 1 && hasAlarm;
            if (!d)
                continue;
            if (c[2] == 1 && !hasAlarm)
                continue;
            float rightW1 = Math.max(dateW1, a ? alarmScale * alarmW1 : 0f);
            float[] fit;
            if (c[0] == 0) {
                float k = 0.75f + 0.09f + 0.7f + dateH1 + (a ? 0.55f + alarmScale * aH1 : 0f);
                fit = fitStacked(aw, ah, tW1, dH1, k, rightW1, minSec);
            } else {
                float rightH1 = dateH1 + (a ? 0.6f + alarmScale * aH1 : 0f);
                float gapsW1 = 0.9f + 0.09f + 0.9f;
                fit = fitWide(aw, ah, tW1, dH1, gapsW1 + rightW1, rightH1, minSec);
            }
            if (fit != null && fit[0] >= timeOnly * (LcdSkin.on() && c[0] == 0 ? 0.42f : 0.55f)) {
                mode = c[0];
                s = fit[0];
                sec = fit[1];
                useDate = true;
                useAlarm = a;
                break;
            }
        }

        drawDate = useDate;
        drawAlarm = useAlarm;
        drawRule = useDate;
        timePaint.setTextSize(s);
        colonPaint.setTextSize(s);
        smallPaint.setTextSize(s * SMALL_RATIO);
        datePaint.setTextSize(Math.max(1f, sec));
        alarmPaint.setTextSize(Math.max(1f, sec * alarmScale));
        float timeW = tW1 * s;
        float hoursW = hoursW1 * s;
        float colonW = colonW1 * s;
        float minutesW = minutesW1 * s;
        float ruleT = Math.max(dens, 0.09f * sec);
        rulePaint.setStrokeWidth(ruleT);

        float cy = h / 2f;
        float timeLeft;
        if (mode == 0) {
            float k = 0.75f * sec + ruleT + 0.7f * sec + dateH1 * sec
                    + (useAlarm ? 0.55f * sec + alarmScale * aH1 * sec : 0f);
            float contentH = dH1 * s + k;
            float top = (h - contentH) / 2f;
            timeBaseline = top - dTop1 * s;
            timeLeft = (w - timeW) / 2f;
            float timeBottom = top + dH1 * s;
            float ruleW = clamp(timeW * 0.16f, 14f * dens, aw);
            float ruleY = timeBottom + 0.75f * sec + ruleT / 2f;
            ruleX1 = (w - ruleW) / 2f;
            ruleX2 = ruleX1 + ruleW;
            ruleY1 = ruleY;
            ruleY2 = ruleY;
            float dateTop = ruleY + ruleT / 2f + 0.7f * sec;
            dateBaseline = dateTop - dateTop1 * sec;
            dateX = (w - measureSpaced(datePaint, date)) / 2f;
            if (useAlarm) {
                float aSize = sec * alarmScale;
                float alarmTop = dateTop + dateH1 * sec + 0.55f * sec;
                alarmBaseline = alarmTop - aTop1 * aSize;
                float aw2 = alarmW1 * aSize;
                layoutAlarmGlyph((w - aw2) / 2f, alarmTop, aSize, aH1, glyph1);
            }
        } else if (mode == 1) {
            float rightW = Math.max(measureSpaced(datePaint, date),
                    useAlarm ? alarmW1 * sec * alarmScale : 0f);
            float groupW = timeW + 0.9f * sec + ruleT + 0.9f * sec + rightW;
            timeLeft = (w - groupW) / 2f;
            timeBaseline = cy - (dTop1 + dBot1) / 2f * s;
            float rx = timeLeft + timeW + 0.9f * sec + ruleT / 2f;
            float halfRule = dH1 * s * 0.42f;
            ruleX1 = rx;
            ruleX2 = rx;
            ruleY1 = cy - halfRule;
            ruleY2 = cy + halfRule;
            float blockX = rx + ruleT / 2f + 0.9f * sec;
            float rightH = dateH1 * sec + (useAlarm ? 0.6f * sec + alarmScale * aH1 * sec : 0f);
            float blockTop = cy - rightH / 2f;
            dateBaseline = blockTop - dateTop1 * sec;
            dateX = blockX;
            if (useAlarm) {
                float aSize = sec * alarmScale;
                float alarmTop = blockTop + dateH1 * sec + 0.6f * sec;
                alarmBaseline = alarmTop - aTop1 * aSize;
                layoutAlarmGlyph(blockX, alarmTop, aSize, aH1, glyph1);
            }
        } else {
            timeLeft = (w - timeW) / 2f;
            timeBaseline = cy - (dTop1 + dBot1) / 2f * s;
        }

        hoursX = timeLeft;
        colonX = hoursX + hoursW;
        minutesX = colonX + colonW;
        suffixX = minutesX + minutesW + 0.07f * s;
        // Centre the colon on the digits: most fonts sit it a little low.
        colonPaint.getTextBounds(":", 0, 1, bounds);
        float colonMid = (bounds.top + bounds.bottom) / 2f;
        float digitMid = (dTop1 + dBot1) / 2f * s;
        colonBaseline = timeBaseline + (digitMid - colonMid);
        float digitTop = timeBaseline + dTop1 * s;
        smallPaint.getTextBounds("0AMP", 0, 4, bounds);
        float smallTop = bounds.top;
        ampmBaseline = digitTop - smallTop;
        secondsBaseline = timeBaseline;
    }

    /** Fits the stacked layout; returns {timeSize, secondarySize} or null. */
    private float[] fitStacked(float aw, float ah, float tW1, float dH1, float k,
            float rightW1, float minSec) {
        final float p = 0.2f;
        float s = Math.min(aw / tW1, ah / (dH1 + p * k));
        if (rightW1 > 0)
            s = Math.min(s, aw / (p * rightW1));
        float sec = p * s;
        if (sec >= minSec)
            return new float[] { s, sec };
        sec = minSec;
        if (rightW1 * sec > aw)
            return null;
        s = Math.min(aw / tW1, (ah - k * sec) / dH1);
        if (s < 2.2f * sec)
            return null;
        return new float[] { s, sec };
    }

    /** Fits the side-by-side layout; returns {timeSize, secondarySize} or null. */
    private float[] fitWide(float aw, float ah, float tW1, float dH1, float extraW1,
            float rightH1, float minSec) {
        final float p = 0.26f;
        float s = Math.min(aw / (tW1 + p * extraW1), ah / dH1);
        s = Math.min(s, ah / (p * rightH1));
        float sec = p * s;
        if (sec >= minSec)
            return new float[] { s, sec };
        sec = minSec;
        if (rightH1 * sec > ah)
            return null;
        s = Math.min((aw - sec * extraW1) / tW1, ah / dH1);
        if (s < 2.2f * sec)
            return null;
        return new float[] { s, sec };
    }

    /** Small alarm-clock glyph (ring, two hands, two bells) before the time. */
    private void layoutAlarmGlyph(float x, float top, float size, float aH1, float glyph1) {
        float capH = aH1 * size;
        float g = glyph1 * size;
        float cx = x + g / 2f;
        float cyy = top + capH / 2f + capH * 0.06f;
        float r = g * 0.40f;
        glyphPaint.setStrokeWidth(Math.max(1f, g * 0.11f));
        glyphCx = cx;
        glyphCy = cyy;
        glyphR = r;
        // hands
        glyphLines[0] = cx;
        glyphLines[1] = cyy;
        glyphLines[2] = cx;
        glyphLines[3] = cyy - r * 0.55f;
        glyphLines[4] = cx;
        glyphLines[5] = cyy;
        glyphLines[6] = cx + r * 0.42f;
        glyphLines[7] = cyy;
        // bells
        float b0 = r * 1.18f;
        float b1 = r * 1.45f;
        double a1 = Math.toRadians(-135);
        double a2 = Math.toRadians(-45);
        glyphLines[8] = cx + (float) Math.cos(a1) * b0;
        glyphLines[9] = cyy + (float) Math.sin(a1) * b0;
        glyphLines[10] = cx + (float) Math.cos(a1) * b1;
        glyphLines[11] = cyy + (float) Math.sin(a1) * b1;
        glyphLines[12] = cx + (float) Math.cos(a2) * b0;
        glyphLines[13] = cyy + (float) Math.sin(a2) * b0;
        glyphLines[14] = cx + (float) Math.cos(a2) * b1;
        glyphLines[15] = cyy + (float) Math.sin(a2) * b1;
        alarmTextX = x + g + 0.45f * size;
    }

    private float glyphCx, glyphCy, glyphR;

    private void layoutAnalog(int w, int h) {
        DisplayMetrics dm = getResources().getDisplayMetrics();
        float dens = dm.density;
        float pad = clamp(Math.min(w, h) * 0.07f, 6f * dens, 16f * dens);
        float aw = w - 2f * pad;
        float ah = h - 2f * pad;
        if (aw <= 0 || ah <= 0)
            return;
        float minSec = 9f * dm.scaledDensity;
        float dFull = Math.min(aw, ah);
        drawDate = false;
        drawAlarm = false;
        drawRule = false;

        datePaint.setTextSize(REF);
        datePaint.getTextBounds("0ABDEFGHMNOS", 0, 12, bounds);
        float dateTop1 = bounds.top / REF;
        float dateH1 = (bounds.bottom - bounds.top) / REF;
        float dateW1 = measureSpaced(datePaint, date) / REF;

        float diameter = dFull;
        float cx = w / 2f;
        float cy = h / 2f;
        if (!date.isEmpty()) {
            // Date below the face when the card is tall enough for it.
            float sec = Math.max(minSec, dFull * 0.075f);
            float below = sec * (0.8f + dateH1);
            float d2 = Math.min(aw, ah - below);
            if (d2 >= dFull * 0.8f && dateW1 * sec <= aw) {
                sec = Math.max(minSec, Math.min(sec, d2 * 0.08f));
                below = sec * (0.8f + dateH1);
                d2 = Math.min(aw, ah - below);
                diameter = d2;
                float top = (h - (d2 + below)) / 2f;
                cy = top + d2 / 2f;
                datePaint.setTextSize(sec);
                float dateTop = top + d2 + 0.8f * sec;
                dateBaseline = dateTop - dateTop1 * sec;
                dateX = (w - measureSpaced(datePaint, date)) / 2f;
                drawDate = true;
            } else {
                // Inside the face, between the centre and the 6 o'clock tick.
                float r = dFull / 2f;
                float inner = Math.max(minSec, r * 0.11f);
                if (inner <= r * 0.16f && dateW1 * inner <= r * 0.95f) {
                    datePaint.setTextSize(inner);
                    float mid = cy + r * 0.42f;
                    dateBaseline = mid - (dateTop1 + dateTop1 + dateH1) / 2f * inner;
                    dateX = (w - measureSpaced(datePaint, date)) / 2f;
                    drawDate = true;
                }
            }
        }

        float r = diameter / 2f;
        faceCx = cx;
        faceCy = cy;
        faceR = r;
        ringPaint.setStrokeWidth(Math.max(dens, r * 0.012f));
        majorTickPaint.setStrokeWidth(Math.max(dens * 1.5f, r * 0.035f));
        minorTickPaint.setStrokeWidth(Math.max(dens, r * 0.018f));
        float outer = r * 0.86f;
        float majorIn = outer - r * 0.14f;
        float minorIn = outer - r * 0.075f;
        int mj = 0;
        int mn = 0;
        for (int i = 0; i < 12; i++) {
            double a = Math.toRadians(i * 30 - 90);
            float cos = (float) Math.cos(a);
            float sin = (float) Math.sin(a);
            if (i % 3 == 0) {
                majorTicks[mj++] = cx + cos * majorIn;
                majorTicks[mj++] = cy + sin * majorIn;
                majorTicks[mj++] = cx + cos * outer;
                majorTicks[mj++] = cy + sin * outer;
            } else {
                minorTicks[mn++] = cx + cos * minorIn;
                minorTicks[mn++] = cy + sin * minorIn;
                minorTicks[mn++] = cx + cos * outer;
                minorTicks[mn++] = cy + sin * outer;
            }
        }
        hourLen = r * 0.48f;
        minuteLen = r * 0.70f;
        secondLen = r * 0.78f;
        secondTail = r * 0.16f;
        hourHandPaint.setStrokeWidth(Math.max(dens * 2f, r * 0.055f));
        minuteHandPaint.setStrokeWidth(Math.max(dens * 1.5f, r * 0.036f));
        secondHandPaint.setStrokeWidth(Math.max(dens, r * 0.013f));
        capR = Math.max(dens * 2.5f, r * 0.05f);
        capAccentR = capR * 0.45f;
    }

    // ─── Drawing ─────────────────────────────────────────────────────────

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        ensureLayout();
        if (getWidth() <= 0 || getHeight() <= 0)
            return;
        if (analog)
            drawAnalog(canvas);
        else if (LcdSkin.modern())
            SkinFace.clock(canvas, getWidth(), getHeight(), hours, minutes, ampm, showSeconds ? currentSecond : -1,
                    alarm, baseTypeface);
        else
            drawDigital(canvas);
    }

    /** Unlit segments (or dots) behind the digits of the LCD skins. */
    private void drawGhosts(Canvas canvas) {
        int ghost = withAlpha(textColor, 0x16);
        String two = "" + LcdSkin.GHOST + LcdSkin.GHOST;
        timePaint.clearShadowLayer();
        timePaint.setColor(ghost);
        canvas.drawText(hours.length() == 1 ? two.substring(1) : two, hoursX, timeBaseline, timePaint);
        canvas.drawText(two, minutesX, timeBaseline, timePaint);
        timePaint.setColor(textColor);
        if (showSeconds) {
            int keep = smallPaint.getColor();
            smallPaint.setColor(ghost);
            canvas.drawText(two, suffixX, secondsBaseline, smallPaint);
            smallPaint.setColor(keep);
        }
        // Reflective glass casts a small shadow.
        float d = getResources().getDisplayMetrics().density;
        timePaint.setShadowLayer(1.2f * d, 2f * d, 2f * d, withAlpha(textColor, 0x38));
    }

    /** Hard offset print behind the digits of the mall skin. */
    private void drawOffsetPrint(Canvas canvas) {
        float o = Math.max(getResources().getDisplayMetrics().density * 1.5f, timePaint.getTextSize() * 0.055f);
        timePaint.clearShadowLayer();
        timePaint.setColor(0xFF2BB5B0);
        canvas.drawText(hours, hoursX + o, timeBaseline + o, timePaint);
        canvas.drawText(minutes, minutesX + o, timeBaseline + o, timePaint);
        timePaint.setColor(textColor);
    }

    private void drawDigital(Canvas canvas) {
        if (LcdSkin.active == LcdSkin.CHRONO)
            drawGhosts(canvas);
        else if (LcdSkin.active == LcdSkin.MALL)
            drawOffsetPrint(canvas);
        else
            timePaint.clearShadowLayer();
        canvas.drawText(hours, hoursX, timeBaseline, timePaint);
        canvas.drawText(minutes, minutesX, timeBaseline, timePaint);
        canvas.drawText(":", colonX, colonBaseline, colonPaint);
        if (!ampm.isEmpty())
            canvas.drawText(ampm, suffixX, ampmBaseline, smallPaint);
        if (showSeconds)
            canvas.drawText(TWO_DIGITS[currentSecond], suffixX, secondsBaseline, smallPaint);
        if (drawRule)
            canvas.drawLine(ruleX1, ruleY1, ruleX2, ruleY2, rulePaint);
        if (drawDate)
            canvas.drawText(date, dateX, dateBaseline, datePaint);
        if (drawAlarm) {
            canvas.drawCircle(glyphCx, glyphCy, glyphR, glyphPaint);
            canvas.drawLines(glyphLines, glyphPaint);
            canvas.drawText(alarm, alarmTextX, alarmBaseline, alarmPaint);
        }
    }

    private void drawAnalog(Canvas canvas) {
        if (faceR <= 0)
            return;
        float cx = faceCx;
        float cy = faceCy;
        canvas.drawCircle(cx, cy, faceR - ringPaint.getStrokeWidth() / 2f, facePaint);
        canvas.drawCircle(cx, cy, faceR - ringPaint.getStrokeWidth() / 2f, ringPaint);
        canvas.drawLines(minorTicks, minorTickPaint);
        canvas.drawLines(majorTicks, majorTickPaint);
        if (drawDate)
            canvas.drawText(date, dateX, dateBaseline, datePaint);

        calendar.setTimeInMillis(System.currentTimeMillis());
        int hour = calendar.get(Calendar.HOUR);
        int minute = calendar.get(Calendar.MINUTE);
        int second = calendar.get(Calendar.SECOND);
        float secF = showSeconds ? second : 0f;
        float minuteAngle = (minute + secF / 60f) * 6f;
        float hourAngle = (hour + minute / 60f) * 30f;

        canvas.save();
        canvas.rotate(hourAngle, cx, cy);
        canvas.drawLine(cx, cy, cx, cy - hourLen, hourHandPaint);
        canvas.restore();
        canvas.save();
        canvas.rotate(minuteAngle, cx, cy);
        canvas.drawLine(cx, cy, cx, cy - minuteLen, minuteHandPaint);
        canvas.restore();
        canvas.drawCircle(cx, cy, capR, capPaint);
        if (showSeconds) {
            canvas.save();
            canvas.rotate(second * 6f, cx, cy);
            canvas.drawLine(cx, cy + secondTail, cx, cy - secondLen, secondHandPaint);
            canvas.restore();
            canvas.drawCircle(cx, cy, capAccentR, capAccentPaint);
        }
    }

    // ─── Helpers ─────────────────────────────────────────────────────────

    private static String nextAlarmLabel(Context ctx, long nowMs, boolean is24, Locale locale) {
        try {
            AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
            if (am == null)
                return "";
            AlarmManager.AlarmClockInfo info = am.getNextAlarmClock();
            if (info == null)
                return "";
            long at = info.getTriggerTime();
            if (at <= nowMs || at - nowMs > 7L * 24L * 3600_000L)
                return "";
            String pattern = is24 ? "HH:mm" : "h:mm a";
            if (at - nowMs > 20L * 3600_000L)
                pattern = "EEE " + pattern;
            return stripDot(new SimpleDateFormat(pattern, locale).format(new Date(at)))
                    .toUpperCase(locale);
        } catch (Exception e) {
            return "";
        }
    }

    private static String stripDot(String s) {
        if (s == null)
            return "";
        return s.replace(".", "").trim();
    }

    private static float clamp(float v, float lo, float hi) {
        if (hi < lo)
            return lo;
        return Math.max(lo, Math.min(hi, v));
    }

    private static int withAlpha(int color, int alpha) {
        return (color & 0x00FFFFFF) | ((alpha & 0xFF) << 24);
    }
}
