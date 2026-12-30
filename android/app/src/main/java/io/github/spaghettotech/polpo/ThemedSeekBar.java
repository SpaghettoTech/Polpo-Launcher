package io.github.spaghettotech.polpo;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.widget.SeekBar;

import java.util.ArrayList;

/**
 * Slider painted entirely in the launcher's colours.
 *
 * The stock SeekBar takes its colours from the AppCompat theme accent, so
 * every slider (opacity, sizes, the colour picker's HSV bars...) stayed the
 * default teal whatever palette the user picked. This view draws its own
 * track and thumb:
 *
 * - MODE_NORMAL: rounded track tinted with the accent, filled part in the
 *   accent, round accent thumb with a contrasting ring.
 * - MODE_HUE / MODE_SAT / MODE_VAL / MODE_ALPHA: colour-picker bars whose
 *   track shows the real gradient for the current colour, and whose thumb is
 *   filled with the colour being picked. Linked bars repaint each other as
 *   soon as one of them moves.
 */
public class ThemedSeekBar extends SeekBar {

    public static final int MODE_NORMAL = 0;
    public static final int MODE_HUE = 1;
    public static final int MODE_SAT = 2;
    public static final int MODE_VAL = 3;
    public static final int MODE_ALPHA = 4;

    private final int mode;
    private int accent;
    private int trackColor;
    private final float density;
    private final Paint trackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint thumbPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ringPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint shadowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final RectF fillRect = new RectF(); // reused: no allocation per frame
    private ArrayList<ThemedSeekBar> group = null;
    private ThemedSeekBar hueBar, satBar, valBar, alphaBar;
    private int lastDrawnProgress = Integer.MIN_VALUE;
    private Paint checkerPaint = null;
    private LinearGradient cachedGradient = null;
    private int[] cachedGradientColors = null;
    private float cachedGradientLeft = Float.NaN;
    private float cachedGradientRight = Float.NaN;
    private boolean dragging = false;

    public ThemedSeekBar(Context context, int mode, int accent, int trackColor) {
        super(context);
        this.mode = mode;
        this.accent = accent;
        this.trackColor = trackColor;
        this.density = context.getResources().getDisplayMetrics().density;
        // The stock drawables are replaced by our own painting. An empty
        // progress drawable keeps the measuring logic of AbsSeekBar intact.
        setProgressDrawable(new ColorDrawable(Color.TRANSPARENT));
        GradientDrawable thumb = new GradientDrawable();
        thumb.setShape(GradientDrawable.OVAL);
        thumb.setColor(Color.TRANSPARENT);
        int t = dp(mode == MODE_NORMAL ? 20 : 24);
        thumb.setSize(t, t);
        setThumb(thumb);
        setSplitTrack(false);
        setBackground(null);
        setMinimumHeight(dp(mode == MODE_NORMAL ? 34 : 38));
        super.setPadding(dp(14), dp(6), dp(14), dp(6));
        shadowPaint.setColor(0x40000000);
        ringPaint.setStyle(Paint.Style.STROKE);
    }

    private int dp(float v) {
        return Math.round(v * density);
    }

    /** Never let callers shrink the side padding below the thumb radius. */
    @Override
    public void setPadding(int left, int top, int right, int bottom) {
        int min = dp(mode == MODE_NORMAL ? 12 : 14);
        super.setPadding(Math.max(min, left), top, Math.max(min, right), bottom);
    }

    @Override
    public void setPaddingRelative(int start, int top, int end, int bottom) {
        int min = dp(mode == MODE_NORMAL ? 12 : 14);
        super.setPaddingRelative(Math.max(min, start), top, Math.max(min, end), bottom);
    }

    public void setColors(int accent, int trackColor) {
        this.accent = accent;
        this.trackColor = trackColor;
        invalidate();
    }

    /** Links the colour-picker bars so each one can draw the live gradient. */
    public static void link(SeekBar hue, SeekBar sat, SeekBar val, SeekBar alpha) {
        ArrayList<ThemedSeekBar> g = new ArrayList<>();
        for (SeekBar sb : new SeekBar[] { hue, sat, val, alpha })
            if (sb instanceof ThemedSeekBar)
                g.add((ThemedSeekBar) sb);
        for (ThemedSeekBar t : g) {
            t.group = g;
            t.hueBar = hue instanceof ThemedSeekBar ? (ThemedSeekBar) hue : null;
            t.satBar = sat instanceof ThemedSeekBar ? (ThemedSeekBar) sat : null;
            t.valBar = val instanceof ThemedSeekBar ? (ThemedSeekBar) val : null;
            t.alphaBar = alpha instanceof ThemedSeekBar ? (ThemedSeekBar) alpha : null;
            t.invalidate();
        }
    }

    private static float frac(SeekBar sb, float fallback) {
        if (sb == null)
            return fallback;
        int min = sb.getMin();
        int range = Math.max(1, sb.getMax() - min);
        return Math.max(0f, Math.min(1f, (sb.getProgress() - min) / (float) range));
    }

    private float hue() {
        return frac(hueBar, 0f) * 360f;
    }

    private float sat() {
        return frac(satBar, 1f);
    }

    private float val() {
        return frac(valBar, 1f);
    }

    private int alphaValue() {
        return Math.round(frac(alphaBar, 1f) * 255f);
    }

    private int pickedColor() {
        int rgb = Color.HSVToColor(new float[] { hue(), sat(), val() });
        return rgb;
    }

    @Override
    public boolean onTouchEvent(android.view.MotionEvent event) {
        int action = event.getActionMasked();
        if (action == android.view.MotionEvent.ACTION_DOWN)
            dragging = true;
        else if (action == android.view.MotionEvent.ACTION_UP
                || action == android.view.MotionEvent.ACTION_CANCEL)
            dragging = false;
        boolean handled = super.onTouchEvent(event);
        invalidate();
        return handled;
    }

    @Override
    protected synchronized void onDraw(Canvas canvas) {
        int w = getWidth();
        int h = getHeight();
        int pl = getPaddingLeft();
        int pr = getPaddingRight();
        int avail = Math.max(1, w - pl - pr);
        float cy = h / 2f;
        float f = frac(this, 0f);
        // Colour bars need their linked siblings to know the colour; an
        // unlinked bar (e.g. a lone opacity slider) is drawn as a normal one.
        boolean colourMode = mode != MODE_NORMAL && group != null;
        float trackH = colourMode ? dp(10) : dp(5);
        rect.set(pl, cy - trackH / 2f, pl + avail, cy + trackH / 2f);
        float radius = trackH / 2f;

        if (!colourMode && LcdSkin.painted(LcdSkin.active)) {
            SkinArt.slider(canvas, pl, pl + avail, cy, f, dragging);
            return;
        }
        if (!colourMode && LcdSkin.lcd()) {
            // LCD skins: a row of blocks, like an old volume bar.
            int blocks = Math.max(8, Math.min(24, avail / dp(9)));
            float bw = avail / (float) blocks;
            float bh = dp(dragging ? 8 : 6);
            int lit = Math.round(f * blocks);
            trackPaint.setShader(null);
            for (int i = 0; i < blocks; i++) {
                trackPaint.setColor(i < lit ? accent : trackColor);
                canvas.drawRect(pl + i * bw, cy - bh, pl + (i + 1) * bw - dp(2), cy + bh, trackPaint);
            }
            return;
        }
        if (!colourMode) {
            trackPaint.setShader(null);
            trackPaint.setColor(trackColor);
            canvas.drawRoundRect(rect, radius, radius, trackPaint);
            fillPaint.setShader(null);
            fillPaint.setColor(accent);
            RectF filled = fillRect;
            filled.set(rect.left, rect.top, rect.left + avail * f, rect.bottom);
            if (filled.width() > 0f)
                canvas.drawRoundRect(filled, radius, radius, fillPaint);
        } else {
            int[] colors;
            float hu = hue();
            float s = sat();
            float v = val();
            switch (mode) {
                case MODE_HUE:
                    colors = new int[] { 0xFFFF0000, 0xFFFFFF00, 0xFF00FF00, 0xFF00FFFF,
                            0xFF0000FF, 0xFFFF00FF, 0xFFFF0000 };
                    break;
                case MODE_SAT:
                    colors = new int[] { Color.HSVToColor(new float[] { hu, 0f, v }),
                            Color.HSVToColor(new float[] { hu, 1f, v }) };
                    break;
                case MODE_VAL:
                    colors = new int[] { 0xFF000000,
                            Color.HSVToColor(new float[] { hu, s, 1f }) };
                    break;
                case MODE_ALPHA:
                default:
                    int rgb = pickedColor() & 0x00FFFFFF;
                    colors = new int[] { rgb, 0xFF000000 | rgb };
                    drawChecker(canvas, radius);
                    break;
            }
            // Re-use the gradient while the colours and track are unchanged:
            // a drag on one bar redraws its siblings on every move event.
            if (cachedGradient == null || cachedGradientLeft != rect.left
                    || cachedGradientRight != rect.right
                    || !java.util.Arrays.equals(cachedGradientColors, colors)) {
                cachedGradient = new LinearGradient(rect.left, 0, rect.right, 0,
                        colors, null, Shader.TileMode.CLAMP);
                cachedGradientColors = colors;
                cachedGradientLeft = rect.left;
                cachedGradientRight = rect.right;
            }
            trackPaint.setShader(cachedGradient);
            canvas.drawRoundRect(rect, radius, radius, trackPaint);
            // Hairline frame so a dark gradient stays visible on a dark sheet.
            ringPaint.setStrokeWidth(Math.max(1f, density * 0.8f));
            ringPaint.setColor((trackColor & 0x00FFFFFF) | 0x80000000);
            canvas.drawRoundRect(rect, radius, radius, ringPaint);
        }

        // Thumb.
        float tx = pl + avail * f;
        float tr = colourMode ? dp(dragging ? 12 : 10.5f) : dp(dragging ? 10 : 8);
        canvas.drawCircle(tx, cy + dp(1), tr + dp(1), shadowPaint);
        int fill;
        if (!colourMode) {
            fill = accent;
        } else if (mode == MODE_HUE) {
            fill = Color.HSVToColor(new float[] { hue(), 1f, 1f });
        } else if (mode == MODE_ALPHA) {
            fill = (alphaValue() << 24) | (pickedColor() & 0x00FFFFFF);
        } else {
            fill = pickedColor();
        }
        thumbPaint.setColor(0xFF000000 | fill);
        canvas.drawCircle(tx, cy, tr, thumbPaint);
        int ring = contrastRing(colourMode ? fill : accent);
        ringPaint.setStrokeWidth(dp(2));
        ringPaint.setColor(ring);
        canvas.drawCircle(tx, cy, tr - dp(1), ringPaint);
        if (dragging) {
            ringPaint.setStrokeWidth(dp(1.5f));
            ringPaint.setColor((accent & 0x00FFFFFF) | 0x55000000);
            canvas.drawCircle(tx, cy, tr + dp(5), ringPaint);
        }

        int p = getProgress();
        if (p != lastDrawnProgress) {
            lastDrawnProgress = p;
            if (group != null)
                for (ThemedSeekBar peer : group)
                    if (peer != this)
                        peer.invalidate();
        }
    }

    private void drawChecker(Canvas canvas, float radius) {
        if (checkerPaint == null) {
            int cell = Math.max(2, dp(4));
            Bitmap bmp = Bitmap.createBitmap(cell * 2, cell * 2, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(bmp);
            c.drawColor(0xFFBDBDBD);
            Paint p = new Paint();
            p.setColor(0xFF7A7A7A);
            c.drawRect(0, 0, cell, cell, p);
            c.drawRect(cell, cell, cell * 2, cell * 2, p);
            checkerPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
            checkerPaint.setShader(new BitmapShader(bmp, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT));
        }
        canvas.drawRoundRect(rect, radius, radius, checkerPaint);
    }

    private static int contrastRing(int color) {
        double r = Color.red(color) / 255.0, g = Color.green(color) / 255.0, b = Color.blue(color) / 255.0;
        double lum = 0.2126 * r + 0.7152 * g + 0.0722 * b;
        return lum > 0.62 ? 0xE6202020 : 0xF2FFFFFF;
    }
}
