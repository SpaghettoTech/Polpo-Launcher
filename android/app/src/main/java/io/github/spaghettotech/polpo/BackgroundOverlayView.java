package io.github.spaghettotech.polpo;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.graphics.SweepGradient;
import android.util.AttributeSet;
import android.view.View;

import java.util.Random;

/**
 * Full-screen launcher background overlay.
 *
 * It paints one solid colour or a two-colour gradient and can add a monochrome
 * film-grain layer on top. The colours carry their own alpha, so the wallpaper
 * underneath stays visible exactly as much as the user chooses.
 *
 * Besides the four basic gradient directions the view supports an arbitrary
 * linear angle and a sweep (conic) gradient, a movable radial centre, a
 * transition midpoint, a spread factor, and adjustable grain size/contrast.
 */
public class BackgroundOverlayView extends View {

    public static final int GRADIENT_VERTICAL = 0;
    public static final int GRADIENT_HORIZONTAL = 1;
    public static final int GRADIENT_DIAGONAL = 2;
    public static final int GRADIENT_RADIAL = 3;
    public static final int GRADIENT_ANGLE = 4;
    public static final int GRADIENT_SWEEP = 5;

    private int color1 = Color.TRANSPARENT;
    private int color2 = Color.TRANSPARENT;
    private boolean twoColors = false;
    private int gradient = GRADIENT_VERTICAL;
    private int grain = 0;

    private int angleDegrees = 45;
    private int centerXPercent = 50;
    private int centerYPercent = 50;
    private int balancePercent = 50;
    private int spreadPercent = 100;
    private int grainSizePx = 2;
    private int grainContrastPercent = 50;

    private final Paint backgroundPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint noisePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private Shader backgroundShader = null;
    private Shader noiseShader = null;
    private int noiseShaderSize = -1;
    private Bitmap noiseBitmap = null;
    private int noiseBitmapContrast = -1;

    public BackgroundOverlayView(Context context) {
        super(context);
        init();
    }

    public BackgroundOverlayView(Context context, AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    public BackgroundOverlayView(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init();
    }

    private void init() {
        setWillNotDraw(false);
        setClickable(false);
        setFocusable(false);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    /**
     * Applies the current customisation.
     *
     * @param firstColor            first background colour (ARGB)
     * @param secondColor           second background colour (ARGB)
     * @param useTwoColors          true for a gradient, false for a solid colour
     * @param gradientMode          one of the GRADIENT_* constants
     * @param grainLevel            0..100
     * @param angle                 linear/sweep angle in degrees (0..360)
     * @param centerX               radial/sweep centre X, 0..100 %
     * @param centerY               radial/sweep centre Y, 0..100 %
     * @param balance               gradient midpoint, 5..95 %
     * @param spread                gradient spread, 10..200 %
     * @param grainSize             grain pixel size, 1..8
     * @param grainContrast         grain contrast, 0..100 %
     */
    public void setConfig(int firstColor, int secondColor, boolean useTwoColors,
            int gradientMode, int grainLevel,
            int angle, int centerX, int centerY, int balance, int spread,
            int grainSize, int grainContrast) {
        color1 = firstColor;
        color2 = secondColor;
        twoColors = useTwoColors;
        gradient = Math.max(GRADIENT_VERTICAL, Math.min(GRADIENT_SWEEP, gradientMode));
        grain = clamp(grainLevel, 0, 100);
        angleDegrees = clamp(angle, 0, 360);
        centerXPercent = clamp(centerX, 0, 100);
        centerYPercent = clamp(centerY, 0, 100);
        balancePercent = clamp(balance, 5, 95);
        spreadPercent = clamp(spread, 10, 200);
        grainSizePx = clamp(grainSize, 1, 8);
        int newContrast = clamp(grainContrast, 0, 100);
        if (newContrast != grainContrastPercent) {
            grainContrastPercent = newContrast;
            noiseBitmap = null;
            noiseShader = null;
            noiseBitmapContrast = -1;
            noiseShaderSize = -1;
        }
        buildShader();
        invalidate();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        buildShader();
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    private static int blendColors(int a, int b, float t) {
        int alpha = Math.round(Color.alpha(a) + (Color.alpha(b) - Color.alpha(a)) * t);
        int red = Math.round(Color.red(a) + (Color.red(b) - Color.red(a)) * t);
        int green = Math.round(Color.green(a) + (Color.green(b) - Color.green(a)) * t);
        int blue = Math.round(Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t);
        return Color.argb(alpha, red, green, blue);
    }

    private void buildShader() {
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) {
            backgroundShader = null;
            return;
        }

        int second = twoColors ? color2 : color1;
        if (!twoColors || color1 == second) {
            backgroundShader = new LinearGradient(0, 0, 0, h,
                    color1, second, Shader.TileMode.CLAMP);
            return;
        }

        float balance = balancePercent / 100f;
        float spread = spreadPercent / 100f;
        int blended = blendColors(color1, second, 0.5f);
        int[] colors = { color1, blended, second };
        float[] positions = { 0f, balance, 1f };

        float cx = w * (centerXPercent / 100f);
        float cy = h * (centerYPercent / 100f);

        switch (gradient) {
            case GRADIENT_HORIZONTAL: {
                float half = w * 0.5f * spread;
                backgroundShader = new LinearGradient(cx - half, cy, cx + half, cy,
                        colors, positions, Shader.TileMode.CLAMP);
                break;
            }
            case GRADIENT_DIAGONAL: {
                float half = (w + h) * 0.5f * spread;
                backgroundShader = new LinearGradient(cx - half, cy - half, cx + half, cy + half,
                        colors, positions, Shader.TileMode.CLAMP);
                break;
            }
            case GRADIENT_RADIAL: {
                float radius = Math.max(w, h) * 0.72f * spread;
                backgroundShader = new RadialGradient(cx, cy, radius,
                        colors, positions, Shader.TileMode.CLAMP);
                break;
            }
            case GRADIENT_ANGLE: {
                double radians = Math.toRadians(angleDegrees);
                float dx = (float) Math.cos(radians);
                float dy = (float) Math.sin(radians);
                float half = (Math.abs(w * dx) + Math.abs(h * dy)) * 0.5f * spread;
                backgroundShader = new LinearGradient(cx - dx * half, cy - dy * half,
                        cx + dx * half, cy + dy * half,
                        colors, positions, Shader.TileMode.CLAMP);
                break;
            }
            case GRADIENT_SWEEP: {
                // A sweep gradient loops back to the first colour to avoid a
                // hard seam where the circle closes.
                SweepGradient sweep = new SweepGradient(cx, cy,
                        new int[] { color1, second, color1 },
                        new float[] { 0f, balance, 1f });
                Matrix matrix = new Matrix();
                matrix.setRotate(angleDegrees, cx, cy);
                sweep.setLocalMatrix(matrix);
                backgroundShader = sweep;
                break;
            }
            case GRADIENT_VERTICAL:
            default: {
                float half = h * 0.5f * spread;
                backgroundShader = new LinearGradient(cx, cy - half, cx, cy + half,
                        colors, positions, Shader.TileMode.CLAMP);
                break;
            }
        }
    }

    private Bitmap getNoiseBitmap() {
        if (noiseBitmap != null && noiseBitmapContrast == grainContrastPercent) {
            return noiseBitmap;
        }
        noiseBitmapContrast = grainContrastPercent;
        final int size = 160;
        Bitmap bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        int[] pixels = new int[size * size];
        Random random = new Random(0xF1A0C4E5L);
        int range = 20 + Math.round(grainContrastPercent / 100f * 200f);
        int base = 128 - range / 2;
        for (int i = 0; i < pixels.length; i++) {
            int v = base + random.nextInt(range + 1);
            v = Math.max(0, Math.min(255, v));
            pixels[i] = Color.argb(255, v, v, v);
        }
        bmp.setPixels(pixels, 0, size, 0, 0, size, size);
        noiseBitmap = bmp;
        noiseShader = null;
        noiseShaderSize = -1;
        return bmp;
    }

    private Shader getNoiseShader() {
        if (noiseShader != null && noiseShaderSize == grainSizePx) {
            return noiseShader;
        }
        android.graphics.BitmapShader shader = new android.graphics.BitmapShader(
                getNoiseBitmap(), Shader.TileMode.REPEAT, Shader.TileMode.REPEAT);
        Matrix matrix = new Matrix();
        matrix.setScale(grainSizePx, grainSizePx);
        shader.setLocalMatrix(matrix);
        noiseShader = shader;
        noiseShaderSize = grainSizePx;
        return noiseShader;
    }

    private int lcdSkin = LcdSkin.NONE;
    private Shader lcdShade = null;
    private int lcdShadeKey = 0;
    private android.graphics.Bitmap mallPaper = null;

    /** Shows the opaque glass of an LCD skin instead of the colour layer. */
    public void setLcd(int skin) {
        if (lcdSkin == skin)
            return;
        lcdSkin = skin;
        lcdShade = null;
        mallPaper = null;
        invalidate();
    }

    private final int[] here = new int[2], there = new int[2];

    /** Repeats the wallpaper behind a view, so that its loose parts hide what lies under it. */
    void patch(Canvas canvas, android.view.View over) {
        if (lcdSkin == LcdSkin.NONE || mallPaper == null)
            return;
        getLocationInWindow(here);
        over.getLocationInWindow(there);
        int save = canvas.save();
        canvas.clipRect(0, 0, over.getWidth(), over.getHeight());
        canvas.drawBitmap(mallPaper, here[0] - there[0], here[1] - there[1], null);
        canvas.restoreToCount(save);
    }

    private void drawLcd(Canvas canvas, int w, int h) {
        if (lcdSkin >= LcdSkin.MALL) {
            // Painted once: far too much detail to draw every frame.
            if (mallPaper == null || mallPaper.getWidth() != w || mallPaper.getHeight() != h)
                mallPaper = LcdSkin.background(lcdSkin, w, h, LcdSkin.face);
            canvas.drawBitmap(mallPaper, 0, 0, null);
            return;
        }
        int key = (w * 31 + h) * 4 + lcdSkin;
        if (lcdShade == null || key != lcdShadeKey) {
            int base = LcdSkin.shade(lcdSkin, 0);
            lcdShade = new LinearGradient(0, 0, w, h,
                    LcdSkin.mix(base, 0xFFFFFFFF, 0.10f), LcdSkin.mix(base, 0xFF000000, 0.12f),
                    Shader.TileMode.CLAMP);
            lcdShadeKey = key;
        }
        backgroundPaint.setShader(lcdShade);
        canvas.drawRect(0, 0, w, h, backgroundPaint);
        Shader texture = LcdSkin.texture(lcdSkin);
        if (texture != null) {
            backgroundPaint.setShader(texture);
            canvas.drawRect(0, 0, w, h, backgroundPaint);
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) {
            return;
        }
        if (lcdSkin != LcdSkin.NONE) {
            drawLcd(canvas, w, h);
            return;
        }
        // A fully transparent colour layer still cost a full-screen blended
        // rectangle on every frame the root is redrawn: skip it.
        boolean visibleColour = Color.alpha(color1) != 0 || (twoColors && Color.alpha(color2) != 0);
        if (backgroundShader != null && visibleColour) {
            backgroundPaint.setShader(backgroundShader);
            canvas.drawRect(0, 0, w, h, backgroundPaint);
        }
        if (grain > 0) {
            noisePaint.setShader(getNoiseShader());
            // Grain is a subtle texture: at 100% it covers about 30% of the
            // pixels' brightness, never enough to hide the background colour.
            noisePaint.setAlpha(Math.round(grain / 100f * 78f));
            canvas.drawRect(0, 0, w, h, noisePaint);
        }
    }
}
