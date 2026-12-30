package io.github.spaghettotech.polpo;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;

/**
 * High-detail 2D Aurora Borealis (Northern Lights) engine.
 * Generates layered undulating curtains with vertical shimmering light rays,
 * realistic emerald-green to violet/magenta spectral transition,
 * dynamic harmonic ripple physics, and zero per-frame allocations.
 */
public class AuroraRenderer {

    private final Paint curtainPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rayPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path ribbonPath = new Path();

    private int cachedW = -1, cachedH = -1, cachedStyle = -1;
    private Integer cachedAccent = null;
    private LinearGradient cachedCurtainGrad1 = null;
    private LinearGradient cachedCurtainGrad2 = null;

    public AuroraRenderer() {
        curtainPaint.setStyle(Paint.Style.FILL);
        rayPaint.setStyle(Paint.Style.STROKE);
    }

    private void checkRebuildGradients(int w, int h, int style, Integer customAccent) {
        if (w == cachedW && h == cachedH && style == cachedStyle && equalsInt(customAccent, cachedAccent)) {
            return;
        }
        cachedW = w;
        cachedH = h;
        cachedStyle = style;
        cachedAccent = customAccent;

        int mid1, mid2;
        if (customAccent != null) {
            mid1 = Color.argb(160, Color.red(customAccent), Color.green(customAccent), Color.blue(customAccent));
            mid2 = Color.argb(140, Math.min(255, Color.red(customAccent) + 60),
                                      Color.green(customAccent),
                                      Math.min(255, Color.blue(customAccent) + 80));
        } else if (style == DynamicWallpaperRenderer.LSTYLE_CYBER) {
            mid1 = 0xAA00FFCC; // Vivid Electric Cyan
            mid2 = 0x88FF00AA; // Neon Violet
        } else if (style == DynamicWallpaperRenderer.LSTYLE_SYNTHWAVE) {
            mid1 = 0xAAFF007F; // Hot Pink
            mid2 = 0x8800F5D4; // Neon Turquoise
        } else {
            // Realistic Northern Lights: Emerald green base rising to purple/magenta tips
            mid1 = 0xB300FF88; // Luminous Emerald
            mid2 = 0x998B5CF6; // Violet/Magenta
        }

        float curtainTop = h * 0.04f;
        float curtainBot = h * 0.52f;

        cachedCurtainGrad1 = new LinearGradient(
                0, curtainTop, 0, curtainBot,
                new int[]{0x00000000, mid2, mid1, 0x00000000},
                new float[]{0f, 0.30f, 0.72f, 1f},
                Shader.TileMode.CLAMP
        );

        cachedCurtainGrad2 = new LinearGradient(
                0, curtainTop + 20f, 0, curtainBot + 40f,
                new int[]{0x00000000, mid1, mid2, 0x00000000},
                new float[]{0f, 0.28f, 0.68f, 1f},
                Shader.TileMode.CLAMP
        );
    }

    public void drawAurora(Canvas canvas, int width, int height, float timeSec, int style, Integer customAccent) {
        if (width <= 0 || height <= 0) return;

        checkRebuildGradients(width, height, style, customAccent);

        float skyH = height * 0.50f;

        // Curtain Layer 1: Sweeping background curtain
        curtainPaint.setShader(cachedCurtainGrad1);
        drawCurtainRibbon(canvas, width, skyH, timeSec * 0.35f, 28f, 0.0028f, height * 0.08f, skyH * 0.75f);

        // Curtain Layer 2: Main vibrant undulation
        curtainPaint.setShader(cachedCurtainGrad2);
        drawCurtainRibbon(canvas, width, skyH, timeSec * 0.55f + 2.4f, 38f, 0.0038f, height * 0.14f, skyH * 0.65f);

        // Shimmering Vertical Light Rays (Pillars of light)
        rayPaint.setStrokeWidth(2.5f);
        int rayBaseCol = (customAccent != null) ? customAccent :
                ((style == DynamicWallpaperRenderer.LSTYLE_CYBER) ? 0x00FFCC : 0x55FFAA);

        for (int r = 0; r < 24; r++) {
            float rx = ((r * 48f + timeSec * 14f) % (width + 60f)) - 30f;
            float sway = (float) Math.sin(rx * 0.0035f + timeSec * 0.5f) * 32f;
            float topY = height * 0.08f + (float) Math.sin(r * 1.7f + timeSec) * 20f;
            float botY = topY + skyH * 0.55f;

            float pulse = (float) (Math.sin(timeSec * 2.2f + r * 1.3f) * 0.5 + 0.5);
            rayPaint.setColor(Color.argb((int) (pulse * 90 + 30), Color.red(rayBaseCol), Color.green(rayBaseCol), Color.blue(rayBaseCol)));

            canvas.drawLine(rx, topY, rx + sway * 0.4f, botY, rayPaint);
        }

        curtainPaint.setShader(null);
    }

    private void drawCurtainRibbon(Canvas canvas, int width, float skyH, float t, float waveAmp,
                                   float freq, float baseY, float curtainHeight) {
        ribbonPath.reset();

        int steps = 28;
        float dx = (float) width / steps;

        for (int i = 0; i <= steps; i++) {
            float x = i * dx;
            float y = baseY
                    + (float) Math.sin(x * freq + t) * waveAmp
                    + (float) Math.sin(x * freq * 2.3f - t * 0.7f) * (waveAmp * 0.45f);
            if (i == 0) ribbonPath.moveTo(x, y);
            else ribbonPath.lineTo(x, y);
        }

        for (int i = steps; i >= 0; i--) {
            float x = i * dx;
            float y = baseY + curtainHeight
                    + (float) Math.sin(x * freq * 1.5f + t * 0.6f) * (waveAmp * 0.65f);
            ribbonPath.lineTo(x, y);
        }
        ribbonPath.close();

        canvas.drawPath(ribbonPath, curtainPaint);
    }

    private static boolean equalsInt(Integer a, Integer b) {
        if (a == null && b == null) return true;
        if (a == null || b == null) return false;
        return a.intValue() == b.intValue();
    }
}
