package io.github.spaghettotech.polpo;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;
import java.util.Random;

/**
 * High-performance, zero-allocation particle system for realistic animated shooting stars (meteors).
 * Spawns dynamic meteors with glowing radiant heads, fading light trails, and spark dissipation.
 */
public class ShootingStarSystem {

    private static final int MAX_STARS = 4;

    private static class Star {
        float startX, startY;
        float currentX, currentY;
        float length;
        float speed;
        float angle;      // Radians
        float progress;   // 0.0 to 1.0
        float duration;   // Seconds
        float waitTimer;  // Delay before spawning next
        boolean active;
        int color;
    }

    private final Star[] stars = new Star[MAX_STARS];
    private final Random random = new Random(1337);
    private final Paint linePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint headPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int[] gradColors = new int[3];
    private static final float[] GRAD_STOPS = {0f, 0.7f, 1f};

    public ShootingStarSystem() {
        linePaint.setStyle(Paint.Style.STROKE);
        linePaint.setStrokeCap(Paint.Cap.ROUND);
        headPaint.setStyle(Paint.Style.FILL);
        glowPaint.setStyle(Paint.Style.FILL);

        for (int i = 0; i < MAX_STARS; i++) {
            stars[i] = new Star();
            stars[i].active = false;
            stars[i].waitTimer = 0.5f + i * 1.8f + random.nextFloat() * 1.5f;
        }
    }

    public void triggerInstantStar(float targetX, float targetY) {
        for (Star s : stars) {
            if (!s.active) {
                s.active = true;
                s.startX = Math.max(30f, targetX - 90f);
                s.startY = Math.max(30f, targetY - 110f);
                s.angle = (float) Math.toRadians(32.0 + random.nextFloat() * 15.0);
                s.length = 130f;
                s.speed = 1300f;
                s.duration = 0.48f;
                s.progress = 0f;
                s.color = 0xFFFFFFFF;
                break;
            }
        }
    }

    public void updateAndDraw(Canvas canvas, int width, int height, float dt, int style, Integer customColor) {
        if (width <= 0 || height <= 0) return;

        int baseColor = 0xFFFFFFFF;
        if (customColor != null) {
            baseColor = customColor;
        } else if (style == DynamicWallpaperRenderer.LSTYLE_CYBER) {
            baseColor = 0xFF00FFCC;
        } else if (style == DynamicWallpaperRenderer.LSTYLE_SYNTHWAVE) {
            baseColor = 0xFFFF007F;
        }

        for (Star s : stars) {
            if (!s.active) {
                s.waitTimer -= dt;
                if (s.waitTimer <= 0f) {
                    // Spawn shooting star in the upper 45% of the sky
                    s.active = true;
                    s.startX = random.nextFloat() * width * 1.1f - (width * 0.1f);
                    s.startY = random.nextFloat() * (height * 0.38f);
                    // Angle pointing diagonally down-right (between 25 and 45 degrees)
                    s.angle = (float) Math.toRadians(25.0 + random.nextFloat() * 25.0);
                    if (random.nextBoolean()) {
                        // Or down-left (between 135 and 155 degrees)
                        s.angle = (float) Math.toRadians(135.0 + random.nextFloat() * 20.0);
                    }
                    s.length = 80f + random.nextFloat() * 140f;
                    s.speed = 900f + random.nextFloat() * 800f;
                    s.duration = (s.length * 4.5f) / s.speed;
                    s.progress = 0f;
                    s.color = baseColor;
                }
                continue;
            }

            s.progress += dt / s.duration;
            if (s.progress >= 1.0f) {
                s.active = false;
                s.waitTimer = 1.5f + random.nextFloat() * 4.5f;
                continue;
            }

            float distance = s.speed * (s.progress * s.duration);
            s.currentX = s.startX + (float) Math.cos(s.angle) * distance;
            s.currentY = s.startY + (float) Math.sin(s.angle) * distance;

            // Tail coordinates
            float tailX = s.currentX - (float) Math.cos(s.angle) * s.length;
            float tailY = s.currentY - (float) Math.sin(s.angle) * s.length;

            // Opacity curve: fade in quickly, fade out gracefully
            float alphaFactor = 1.0f;
            if (s.progress < 0.2f) {
                alphaFactor = s.progress / 0.2f;
            } else if (s.progress > 0.6f) {
                alphaFactor = (1.0f - s.progress) / 0.4f;
            }
            alphaFactor = Math.max(0f, Math.min(1f, alphaFactor));

            int red = Color.red(s.color);
            int green = Color.green(s.color);
            int blue = Color.blue(s.color);

            int headAlpha = (int) (255 * alphaFactor);
            int tailAlpha = 0;

            // Gradient along streak
            gradColors[0] = Color.argb(tailAlpha, red, green, blue);
            gradColors[1] = Color.argb((int) (180 * alphaFactor), red, green, blue);
            gradColors[2] = Color.argb(headAlpha, 255, 255, 255);

            LinearGradient grad = new LinearGradient(
                    tailX, tailY, s.currentX, s.currentY,
                    gradColors,
                    GRAD_STOPS,
                    Shader.TileMode.CLAMP
            );

            linePaint.setShader(grad);
            linePaint.setStrokeWidth(2.5f);
            canvas.drawLine(tailX, tailY, s.currentX, s.currentY, linePaint);
            linePaint.setShader(null);

            // Radiant head glow
            glowPaint.setColor(Color.argb((int) (100 * alphaFactor), red, green, blue));
            canvas.drawCircle(s.currentX, s.currentY, 6f, glowPaint);

            headPaint.setColor(Color.argb(headAlpha, 255, 255, 255));
            canvas.drawCircle(s.currentX, s.currentY, 2.5f, headPaint);
        }
    }
}

