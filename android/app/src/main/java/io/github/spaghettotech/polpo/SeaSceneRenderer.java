package io.github.spaghettotech.polpo;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;

/**
 * Ultra-detailed 2D Sea & Ocean dynamic wallpaper renderer.
 * Features multi-tiered ocean waves with depth gradients and foam lace,
 * specular sunlight/moonlight columns, distant volcanic sea stacks,
 * authentic tropical palms on sandy cay, shallow kelp reef with swimming fish,
 * majestic sailing ship, leaping dolphin pod, glowing bioluminescence,
 * complete weather system (golden sunset, violent storm with lightning),
 * and zero per-frame allocations.
 */
public class SeaSceneRenderer {

    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint starPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint cloudPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint foamPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private final Path pathA = new Path();
    private final Path pathB = new Path();
    private final Path pathC = new Path();
    private final RectF rectA = new RectF();
    private final RectF rectB = new RectF();

    // Cached Shaders & State
    private int cachedW = -1, cachedH = -1;
    private int cachedWeather = -1, cachedStyle = -1;
    private Integer cachedSkyCol = null, cachedWaterCol = null, cachedAccentCol = null;
    private LinearGradient cachedSkyGradient;
    private LinearGradient cachedOceanGradient;
    private RadialGradient cachedSunGlow;
    private RadialGradient cachedMoonGlow;

    // Animation states
    private float dolphinTimer = 0f;
    private float boatX = 0.55f;

    // Pre-allocated wave sampling points
    private static final int MAX_WAVE_PTS = 80;

    // Precipitation & Spray particles
    private static final int MAX_PARTICLES = 85;
    private final float[] partX = new float[MAX_PARTICLES];
    private final float[] partY = new float[MAX_PARTICLES];
    private final float[] partSpeed = new float[MAX_PARTICLES];
    private boolean particlesInit = false;

    // Lightning
    private float lightningTimer = 0f;
    private float lightningAlpha = 0f;

    public SeaSceneRenderer() {
        fillPaint.setStyle(Paint.Style.FILL);
        strokePaint.setStyle(Paint.Style.STROKE);
        glowPaint.setStyle(Paint.Style.FILL);
        starPaint.setStyle(Paint.Style.FILL);
        cloudPaint.setStyle(Paint.Style.FILL);
        foamPaint.setStyle(Paint.Style.FILL);
    }

    private void checkRebuildShaders(int w, int h, int weather, int style,
            Integer customSky, Integer customWater, Integer customAccent,
            float horizonY) {
        boolean dirty = (w != cachedW || h != cachedH || weather != cachedWeather || style != cachedStyle ||
                !equalsInt(customSky, cachedSkyCol) || !equalsInt(customWater, cachedWaterCol)
                || !equalsInt(customAccent, cachedAccentCol));

        if (!dirty)
            return;

        cachedW = w;
        cachedH = h;
        cachedWeather = weather;
        cachedStyle = style;
        cachedSkyCol = customSky;
        cachedWaterCol = customWater;
        cachedAccentCol = customAccent;

        // 1. Sky Gradient:
        // weather: 0=Sereno Soleggiato, 1=Tramonto Dorato, 2=Notte Stellata, 3=Paesaggio Innevato, 4=Pioggia/Tempesta, 5=Tempesta Violenta
        int skyTop, skyBot;
        if (customSky != null) {
            skyBot = customSky;
            skyTop = darken(customSky, 0.35f);
        } else if (weather == 1) { // Tramonto Dorato
            if (style == DynamicWallpaperRenderer.LSTYLE_SYNTHWAVE) {
                skyTop = 0xFF2A0845;
                skyBot = 0xFFFF007F;
            } else if (style == DynamicWallpaperRenderer.LSTYLE_CYBER) {
                skyTop = 0xFF190033;
                skyBot = 0xFFFF0055;
            } else {
                skyTop = 0xFF2B0A3D;
                skyBot = 0xFFFF7A42;
            }
        } else if (weather == 2) { // Notte Stellata
            skyTop = 0xFF020617;
            skyBot = (style == DynamicWallpaperRenderer.LSTYLE_CYBER) ? 0xFF07273D : 0xFF0C1D36;
        } else if (weather == 3) { // Paesaggio Innevato
            skyTop = 0xFF1F2937;
            skyBot = 0xFF64748B;
        } else if (weather == 4) { // Pioggia & Temporale
            skyTop = 0xFF0A0F1A;
            skyBot = 0xFF1E2836;
        } else if (weather == 5) { // Tempesta Violenta
            skyTop = 0xFF020408;
            skyBot = 0xFF0F172A;
        } else { // 0: Sereno Soleggiato
            if (style == DynamicWallpaperRenderer.LSTYLE_CYBER) {
                skyTop = 0xFF002244;
                skyBot = 0xFF00B4D8;
            } else {
                skyTop = 0xFF0284C7;
                skyBot = 0xFF70D6FF;
            }
        }
        cachedSkyGradient = new LinearGradient(0, 0, 0, horizonY + 30f, skyTop, skyBot, Shader.TileMode.CLAMP);

        // 2. Ocean Gradient
        int oceanTop, oceanBot;
        if (customWater != null) {
            oceanTop = customWater;
            oceanBot = darken(customWater, 0.35f);
        } else if (style == DynamicWallpaperRenderer.LSTYLE_CYBER) {
            oceanTop = 0xFF005F73;
            oceanBot = 0xFF001219;
        } else if (style == DynamicWallpaperRenderer.LSTYLE_SYNTHWAVE) {
            oceanTop = 0xFF4A0E4E;
            oceanBot = 0xFF150024;
        } else {
            if (weather == 1) { // Tramonto
                oceanTop = 0xFF581845;
                oceanBot = 0xFF1A061F;
            } else if (weather == 2) { // Notte
                oceanTop = 0xFF0C2744;
                oceanBot = 0xFF030A14;
            } else if (weather == 4 || weather == 5) { // Tempesta
                oceanTop = 0xFF0F2027;
                oceanBot = 0xFF050B0E;
            } else { // Giorno Sereno
                oceanTop = 0xFF0284C7;
                oceanBot = 0xFF033F63;
            }
        }
        cachedOceanGradient = new LinearGradient(0, horizonY, 0, h, oceanTop, oceanBot, Shader.TileMode.CLAMP);

        // 3. Sun/Moon Glow
        float cx = w * 0.75f;
        float cy = (weather == 1) ? horizonY * 0.65f : horizonY * 0.35f;
        float r = w * 0.086f;
        cachedSunGlow = new RadialGradient(cx, cy, r * 3.5f,
                new int[]{0xD0FFE082, 0x55FF9E00, 0x00FF9E00}, new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP);
        cachedMoonGlow = new RadialGradient(cx, cy, r * 2.8f,
                new int[]{0x99D9ED92, 0x221E6091, 0x00000000}, new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP);
    }

    public void draw(Canvas canvas, int width, int height, long timeMs, float dt,
            int weather, int style, int plants, int waves, int special, float speed,
            Integer customSky, Integer customWater, Integer customAccent,
            ShootingStarSystem shootingStarSystem, AuroraRenderer auroraRenderer) {
        if (width <= 0 || height <= 0)
            return;

        float timeSec = (timeMs / 1000f) * speed;
        float horizonY = height * 0.46f;

        checkRebuildShaders(width, height, weather, style, customSky, customWater, customAccent, horizonY);

        // 1. Sky Base
        fillPaint.setShader(cachedSkyGradient);
        canvas.drawRect(0, 0, width, horizonY + 30f, fillPaint);
        fillPaint.setShader(null);

        // 2. Stars for Night Weather
        if (weather == 2) {
            drawStars(canvas, width, horizonY, timeSec);
            shootingStarSystem.updateAndDraw(canvas, width, (int) horizonY, dt, style, customAccent);
        }

        // 3. Sun or Moon
        if (weather != 4 && weather != 5) {
            drawCelestial(canvas, width, horizonY, weather);
        }

        // 4. Multi-layered Atmospheric Ocean Clouds
        drawAtmosphericClouds(canvas, width, horizonY, timeSec, weather, style);

        // 5. Distant Rugged Sea Stacks & Islands
        drawDistantSeaStacks(canvas, width, horizonY, style);

        // 6. Base Ocean Surface
        fillPaint.setShader(cachedOceanGradient);
        canvas.drawRect(0, horizonY, width, height, fillPaint);
        fillPaint.setShader(null);

        // 7. Active Dynamic Waves & Specular Sunlight Column
        drawOceanWaves(canvas, width, height, horizonY, timeSec, weather, style, waves, customAccent);

        // 8. Special Animated Hero Elements:
        // 0=Delfini, 1=Barca a Vela, 2=Bioluminescenza, 3=Gabbiani
        if (special == 0) {
            drawDolphinPod(canvas, width, height, horizonY, timeSec, dt * speed, style);
        } else if (special == 1) {
            drawMajesticSailingShip(canvas, width, height, horizonY, timeSec, dt * speed, style, waves);
        } else if (special == 2) {
            drawBioluminescence(canvas, width, height, horizonY, timeSec, style, customAccent);
        } else if (special == 3) {
            drawSeagulls(canvas, width, horizonY, timeSec);
        }

        // 9. Shoreline & Marine Flora:
        // 0=Palme, 1=Alghe Kelp, 2=Flora Costiera, 3=Nessuna
        if (plants == 0) {
            drawTropicalPalms(canvas, width, height, timeSec, style, customAccent);
        } else if (plants == 1) {
            drawShallowReefKelp(canvas, width, height, horizonY, timeSec, style, customAccent);
        } else if (plants == 2) {
            drawCoastalDuneFlora(canvas, width, height, timeSec, style, customAccent);
        }

        // 10. Weather Precipitation (Snow, Rain, or Tempesta Violenta)
        if (weather == 3) {
            drawSnow(canvas, width, height, timeSec, dt);
        } else if (weather == 4) {
            drawRain(canvas, width, height, timeSec, dt, false);
        } else if (weather == 5) {
            drawRain(canvas, width, height, timeSec, dt, true);
            drawLightning(canvas, width, height, dt, timeSec);
        }
    }

    private void drawStars(Canvas canvas, int width, float horizonY, float timeSec) {
        starPaint.setColor(0xFFFFFFFF);
        for (int i = 0; i < 65; i++) {
            float sx = (i * 137.5f) % width;
            float sy = (i * 67.3f) % (horizonY * 0.90f);
            float tw = (float) (Math.sin(timeSec * 2.2f + i * 1.6f) * 0.5 + 0.5);
            starPaint.setAlpha((int) (tw * 190 + 65));
            canvas.drawCircle(sx, sy, 1.0f + (i % 3) * 0.8f, starPaint);
        }
    }

    private void drawCelestial(Canvas canvas, int width, float horizonY, int weather) {
        boolean isNight = (weather == 2);
        float cx = width * 0.75f;
        float cy = (weather == 1) ? horizonY * 0.65f : horizonY * 0.35f;
        float r = width * 0.086f;

        if (isNight) {
            glowPaint.setShader(cachedMoonGlow);
            canvas.drawCircle(cx, cy, r * 2.8f, glowPaint);
            glowPaint.setShader(null);

            fillPaint.setColor(0xFFF1F5F9);
            canvas.drawCircle(cx, cy, r, fillPaint);
            fillPaint.setColor(0x2A334155);
            canvas.drawCircle(cx - r * 0.28f, cy - r * 0.22f, r * 0.24f, fillPaint);
            canvas.drawCircle(cx + r * 0.32f, cy + r * 0.16f, r * 0.28f, fillPaint);
        } else {
            glowPaint.setShader(cachedSunGlow);
            canvas.drawCircle(cx, cy, r * 3.5f, glowPaint);
            glowPaint.setShader(null);

            fillPaint.setColor((weather == 1) ? 0xFFFFB703 : 0xFFFFFBEB);
            canvas.drawCircle(cx, cy, r, fillPaint);
            fillPaint.setColor((weather == 1) ? 0xFFFFD166 : 0xFFFFFFFF);
            canvas.drawCircle(cx, cy, r * 0.72f, fillPaint);
        }
    }

    private void drawAtmosphericClouds(Canvas canvas, int width, float horizonY, float timeSec, int weather, int style) {
        int cloudCol = (weather == 1) ? 0x55FF9E7D : 0x33CBD5E1;
        if (weather == 4 || weather == 5) {
            cloudCol = 0x661E293B;
        }
        cloudPaint.setColor(cloudCol);

        for (int i = 0; i < 4; i++) {
            float cx = ((i * 240f + timeSec * 16f) % (width + 360f)) - 180f;
            float cy = horizonY * 0.32f + (i * 24f);
            float rw = 150f + (i * 28f);
            float rh = 34f + (i * 6f);

            rectA.set(cx - rw, cy - rh, cx + rw, cy + rh);
            canvas.drawOval(rectA, cloudPaint);
            rectA.set(cx - rw * 0.35f, cy - rh * 1.3f, cx + rw * 0.35f, cy + rh * 0.4f);
            canvas.drawOval(rectA, cloudPaint);
        }
    }

    private void drawDistantSeaStacks(Canvas canvas, int width, float horizonY, int style) {
        fillPaint.setColor((style == DynamicWallpaperRenderer.LSTYLE_CYBER) ? 0x55011627 : 0x441B263B);

        // Distant island on left
        pathA.reset();
        pathA.moveTo(width * 0.05f, horizonY);
        pathA.cubicTo(width * 0.12f, horizonY - 32f, width * 0.22f, horizonY - 42f, width * 0.34f, horizonY);
        pathA.close();
        canvas.drawPath(pathA, fillPaint);

        // Volcanic sea stack on right
        pathA.reset();
        pathA.moveTo(width * 0.80f, horizonY);
        pathA.lineTo(width * 0.83f, horizonY - 55f);
        pathA.lineTo(width * 0.85f, horizonY - 48f);
        pathA.lineTo(width * 0.87f, horizonY - 60f);
        pathA.lineTo(width * 0.90f, horizonY);
        pathA.close();
        canvas.drawPath(pathA, fillPaint);
    }

    private void drawOceanWaves(Canvas canvas, int width, int height, float horizonY,
                                float timeSec, int weather, int style, int waveConfig, Integer customAccent) {
        int waveCount = 7;
        float baseAmp = (waveConfig == 0) ? 10f : ((waveConfig == 2 || weather == 5) ? 30f : 18f);
        float sunColX = width * 0.75f;

        for (int w = 0; w < waveCount; w++) {
            float prog = (float) w / (waveCount - 1);
            float layerY = horizonY + (height - horizonY) * (0.06f + prog * 0.90f);
            float amp = baseAmp * (0.4f + prog * 1.6f);
            float freq = 0.0038f - prog * 0.0014f;
            float phase = timeSec * (1.2f + prog * 0.7f) + w * 1.4f;

            pathA.reset();
            pathA.moveTo(0, height);
            pathA.lineTo(0, layerY);

            int pts = Math.min(MAX_WAVE_PTS, 60);
            float stepX = (float) width / pts;
            for (int i = 0; i <= pts; i++) {
                float x = i * stepX;
                float y = layerY + (float) (Math.sin(x * freq + phase) * amp);
                pathA.lineTo(x, y);
            }
            pathA.lineTo(width, height);
            pathA.close();

            float depthFactor = 0.35f + prog * 0.65f;
            int waveCol = Color.argb(
                    (int) (180 + prog * 70),
                    (int) (12 * depthFactor),
                    (int) (55 * depthFactor),
                    (int) (95 * depthFactor)
            );
            fillPaint.setColor(waveCol);
            canvas.drawPath(pathA, fillPaint);

            // Specular sunlight/moonlight reflection highlights
            strokePaint.setColor((weather == 1) ? 0xAAFFD166 : 0x88FFFFFF);
            strokePaint.setStrokeWidth(2.0f + prog * 2.2f);
            float glX = sunColX + (float) Math.sin(timeSec * 3f + w) * 20f;
            if (glX >= 0 && glX <= width) {
                float glY = layerY + (float) Math.sin(glX * freq + phase) * amp;
                canvas.drawLine(glX - 25f - prog * 15f, glY, glX + 25f + prog * 15f, glY, strokePaint);
            }

            // White foam lace on crests
            if (w >= 3) {
                foamPaint.setColor(0xDDFFFFFF);
                foamPaint.setStrokeWidth(1.8f + prog * 1.8f);
                pathB.reset();
                for (int i = 0; i <= pts; i++) {
                    float x = i * stepX;
                    float y = layerY + (float) (Math.sin(x * freq + phase) * amp);
                    if (i == 0) pathB.moveTo(x, y - 2f);
                    else pathB.lineTo(x, y - 2f);
                }
                canvas.drawPath(pathB, foamPaint);
            }
        }
    }

    private void drawDolphinPod(Canvas canvas, int width, int height, float horizonY,
                                float timeSec, float dtSpeed, int style) {
        dolphinTimer += dtSpeed;
        if (dolphinTimer > 5.5f) {
            dolphinTimer = 0f;
        }

        if (dolphinTimer < 2.0f) {
            float t = dolphinTimer / 2.0f;
            float jumpH = height * 0.16f;
            float seaY = horizonY + height * 0.22f;
            float startX = width * 0.30f;
            float spanX = width * 0.32f;

            // Leader Dolphin
            drawSingleDolphin(canvas, startX, seaY, t, spanX, jumpH, 32f, style);

            // Calf Companion
            if (dolphinTimer > 0.22f) {
                float t2 = (dolphinTimer - 0.22f) / 1.78f;
                drawSingleDolphin(canvas, startX - 45f, seaY + 16f, t2, spanX * 0.85f, jumpH * 0.80f, 24f, style);
            }
        }
    }

    private void drawSingleDolphin(Canvas canvas, float startX, float baseY, float t,
                                   float spanX, float jumpH, float size, int style) {
        float curX = startX + t * spanX;
        float curY = baseY - 4.0f * jumpH * t * (1.0f - t);

        float vy = -4.0f * jumpH * (1.0f - 2.0f * t);
        float vx = spanX;
        float angleDeg = (float) Math.toDegrees(Math.atan2(vy, vx));

        canvas.save();
        canvas.translate(curX, curY);
        canvas.rotate(angleDeg);

        // Smooth streamlined body
        pathA.reset();
        pathA.moveTo(-size, 0);
        pathA.cubicTo(-size * 0.5f, -size * 0.45f, size * 0.45f, -size * 0.40f, size, -size * 0.05f);
        pathA.cubicTo(size * 0.65f, size * 0.28f, -size * 0.25f, size * 0.30f, -size, 0);
        pathA.close();

        fillPaint.setColor(0xFF334155);
        canvas.drawPath(pathA, fillPaint);

        // Dorsal fin
        pathB.reset();
        pathB.moveTo(-size * 0.10f, -size * 0.35f);
        pathB.cubicTo(-size * 0.05f, -size * 0.65f, size * 0.08f, -size * 0.72f, size * 0.14f, -size * 0.68f);
        pathB.cubicTo(size * 0.14f, -size * 0.50f, size * 0.18f, -size * 0.36f, size * 0.24f, -size * 0.30f);
        pathB.close();
        canvas.drawPath(pathB, fillPaint);

        // Flukes (Tail fin)
        pathC.reset();
        pathC.moveTo(-size * 0.95f, 0);
        pathC.lineTo(-size * 1.30f, -size * 0.35f);
        pathC.lineTo(-size * 1.18f, 0);
        pathC.lineTo(-size * 1.30f, size * 0.35f);
        pathC.close();
        canvas.drawPath(pathC, fillPaint);

        canvas.restore();
    }

    private void drawMajesticSailingShip(Canvas canvas, int width, int height, float horizonY,
                                         float timeSec, float dtSpeed, int style, int waves) {
        boatX += dtSpeed * 0.016f;
        if (boatX > 1.15f)
            boatX = -0.15f;

        float bx = boatX * width;
        float baseAmp = (waves == 0) ? 8f : 16f;
        float by = horizonY + height * 0.16f + (float) Math.sin(timeSec * 2.2f + boatX * 8f) * baseAmp;
        float pitchDeg = (float) (Math.cos(timeSec * 2.2f + boatX * 8f) * 7.5f);

        canvas.save();
        canvas.translate(bx, by);
        canvas.rotate(pitchDeg);

        float s = Math.min(width, height) * 0.085f;

        // Wooden Hull
        pathA.reset();
        pathA.moveTo(-s * 1.2f, -s * 0.15f);
        pathA.lineTo(-s * 0.9f, s * 0.45f);
        pathA.lineTo(s * 1.1f, s * 0.45f);
        pathA.lineTo(s * 1.4f, -s * 0.15f);
        pathA.close();

        fillPaint.setColor(0xFF4A2810);
        canvas.drawPath(pathA, fillPaint);

        // Waterline stripe
        strokePaint.setColor(0xFFF1F5F9);
        strokePaint.setStrokeWidth(2.5f);
        canvas.drawLine(-s * 1.05f, s * 0.12f, s * 1.25f, s * 0.12f, strokePaint);

        // Mast
        strokePaint.setColor(0xFF2D1808);
        strokePaint.setStrokeWidth(3.5f);
        canvas.drawLine(0, s * 0.4f, 0, -s * 2.4f, strokePaint);

        // Mainsail (Billowed white canvas)
        pathB.reset();
        pathB.moveTo(-s * 0.05f, -s * 2.2f);
        pathB.cubicTo(-s * 0.55f, -s * 1.3f, -s * 0.50f, -s * 0.6f, -s * 0.95f, -s * 0.15f);
        pathB.lineTo(-s * 0.05f, -s * 0.25f);
        pathB.close();

        fillPaint.setColor(0xFFF8FAFC);
        canvas.drawPath(pathB, fillPaint);

        // Jib foresail
        pathC.reset();
        pathC.moveTo(s * 0.08f, -s * 2.0f);
        pathC.cubicTo(s * 0.65f, -s * 1.1f, s * 0.95f, -s * 0.5f, s * 1.55f, -s * 0.3f);
        pathC.lineTo(s * 0.08f, -s * 0.25f);
        pathC.close();

        fillPaint.setColor(0xFFE2E8F0);
        canvas.drawPath(pathC, fillPaint);

        // Pennant flag
        pathA.reset();
        pathA.moveTo(0, -s * 2.4f);
        pathA.lineTo(-s * 0.55f + (float) Math.sin(timeSec * 6f) * (s * 0.1f), -s * 2.45f);
        pathA.lineTo(0, -s * 2.3f);
        pathA.close();
        fillPaint.setColor(0xFFEF4444);
        canvas.drawPath(pathA, fillPaint);

        canvas.restore();
    }

    private void drawBioluminescence(Canvas canvas, int width, int height, float horizonY,
                                     float timeSec, int style, Integer customAccent) {
        int glowCol = (customAccent != null) ? customAccent : 0xFF00F5D4;
        strokePaint.setColor(glowCol);

        for (int i = 0; i < 35; i++) {
            float wy = horizonY + (height - horizonY) * (0.30f + ((i * 19.3f) % 0.65f));
            float wx = ((i * 85f + timeSec * 40f) % (width + 100f)) - 50f;
            float pulse = (float) (Math.sin(timeSec * 3.5f + i * 1.8f) * 0.5 + 0.5);

            strokePaint.setColor(Color.argb((int) (pulse * 190 + 50), Color.red(glowCol), Color.green(glowCol), Color.blue(glowCol)));
            strokePaint.setStrokeWidth(2.5f + pulse * 2.5f);
            canvas.drawLine(wx, wy, wx + 35f, wy + (float) Math.sin(wx * 0.06f) * 5f, strokePaint);
        }
    }

    private void drawSeagulls(Canvas canvas, int width, float horizonY, float timeSec) {
        strokePaint.setColor(0xFFFFFFFF);
        strokePaint.setStrokeWidth(2.2f);

        for (int i = 0; i < 6; i++) {
            float gx = ((i * 160f + timeSec * (28f + i * 8f)) % (width + 120f)) - 60f;
            float gy = horizonY * 0.24f + (i * 28f) + (float) Math.sin(timeSec * 2.0f + i) * 14f;
            float flap = (float) Math.sin(timeSec * 6.5f + i * 1.8f);
            float span = 14f + (i % 3) * 4f;

            pathA.reset();
            pathA.moveTo(gx - span, gy + flap * 5f);
            pathA.quadTo(gx - span * 0.5f, gy - 4f - flap * 3f, gx, gy);
            pathA.quadTo(gx + span * 0.5f, gy - 4f - flap * 3f, gx + span, gy + flap * 5f);
            canvas.drawPath(pathA, strokePaint);
        }
    }

    private void drawTropicalPalms(Canvas canvas, int width, int height, float timeSec,
                                   int style, Integer customAccent) {
        float px = width * 0.12f;
        float trunkH = height * 0.42f;

        // Sandy Cay Promontory in bottom-left
        fillPaint.setColor(0xFFD4A373);
        pathA.reset();
        pathA.moveTo(0, height);
        pathA.lineTo(0, height - trunkH * 0.35f);
        pathA.cubicTo(width * 0.12f, height - trunkH * 0.38f, width * 0.22f, height - trunkH * 0.25f, width * 0.30f, height);
        pathA.close();
        canvas.drawPath(pathA, fillPaint);

        drawSinglePalm(canvas, px, height - trunkH * 0.32f, trunkH, 50f, timeSec, 0, customAccent);
        drawSinglePalm(canvas, px - 35f, height - trunkH * 0.28f, trunkH * 0.78f, -25f, timeSec, 1.4f, customAccent);
    }

    private static final float[] PALM_ANGLES = { -75f, -45f, -15f, 15f, 45f, 75f, 105f, 135f };

    private void drawSinglePalm(Canvas canvas, float rootX, float rootY, float height,
                                float leanX, float timeSec, float phase, Integer customAccent) {
        float sway = (float) Math.sin(timeSec * 1.8f + phase) * 16f;
        float crownX = rootX + leanX + sway;
        float crownY = rootY - height;

        // Trunk
        strokePaint.setColor(0xFF4A2E1B);
        strokePaint.setStrokeWidth(12f);
        pathA.reset();
        pathA.moveTo(rootX, rootY);
        pathA.cubicTo(rootX + leanX * 0.3f, rootY - height * 0.5f,
                rootX + leanX * 0.7f, rootY - height * 0.85f,
                crownX, crownY);
        canvas.drawPath(pathA, strokePaint);

        // Coconuts
        fillPaint.setColor(0xFF332014);
        canvas.drawCircle(crownX - 5f, crownY + 8f, 7f, fillPaint);
        canvas.drawCircle(crownX + 4f, crownY + 10f, 6.5f, fillPaint);

        // Palm Fronds (Realistic Arcs with Pinnae Leaflets)
        int frondCol = (customAccent != null) ? customAccent : 0xFF2E7D32;
        strokePaint.setColor(frondCol);
        strokePaint.setStrokeWidth(3.0f);

        for (int a = 0; a < PALM_ANGLES.length; a++) {
            float rad = (float) Math.toRadians(PALM_ANGLES[a] + Math.sin(timeSec * 2.2f + a) * 6f);
            float frondLen = 75f + (a % 3) * 15f;
            float fx = crownX + (float) Math.cos(rad) * frondLen;
            float fy = crownY + (float) Math.sin(rad) * frondLen + (frondLen * 0.35f);

            pathA.reset();
            pathA.moveTo(crownX, crownY);
            pathA.quadTo(crownX + (float) Math.cos(rad) * (frondLen * 0.6f), crownY + (float) Math.sin(rad) * (frondLen * 0.4f), fx, fy);
            canvas.drawPath(pathA, strokePaint);

            // Leaflets along frond
            strokePaint.setStrokeWidth(1.2f);
            for (float p = 0.25f; p < 0.95f; p += 0.14f) {
                float lx = crownX + (fx - crownX) * p;
                float ly = crownY + (fy - crownY) * p;
                canvas.drawLine(lx, ly, lx + 12f * (float) Math.sin(rad), ly + 12f * (float) Math.cos(rad), strokePaint);
                canvas.drawLine(lx, ly, lx - 12f * (float) Math.sin(rad), ly - 12f * (float) Math.cos(rad), strokePaint);
            }
            strokePaint.setStrokeWidth(3.0f);
        }
    }

    private void drawShallowReefKelp(Canvas canvas, int width, int height, float horizonY,
                                     float timeSec, int style, Integer customAccent) {
        float reefY = height * 0.72f;

        // Shallow reef seabed
        fillPaint.setColor(0xDD064E3B);
        pathA.reset();
        pathA.moveTo(0, height);
        pathA.lineTo(0, reefY + 40f);
        pathA.cubicTo(width * 0.3f, reefY, width * 0.7f, reefY + 80f, width, reefY + 30f);
        pathA.lineTo(width, height);
        pathA.close();
        canvas.drawPath(pathA, fillPaint);

        // Swaying Kelp Stems
        int kelpCol = (customAccent != null) ? customAccent : 0xFF78350F;
        strokePaint.setColor(kelpCol);
        strokePaint.setStrokeWidth(4.5f);

        for (int k = 0; k < 7; k++) {
            float kx = width * (0.10f + k * 0.13f);
            float baseH = height * 0.36f + (k % 3) * 35f;

            pathA.reset();
            pathA.moveTo(kx, height);
            for (float y = height; y >= height - baseH; y -= 20f) {
                float waveSway = (float) Math.sin(timeSec * 2.2f + y * 0.012f + k * 1.2f)
                        * (20f + (height - y) * 0.05f);
                pathA.lineTo(kx + waveSway, y);
            }
            canvas.drawPath(pathA, strokePaint);
        }

        // Swimming Reef Fish
        fillPaint.setColor(0xFFF59E0B);
        for (int f = 0; f < 4; f++) {
            float fishX = ((f * 120f + timeSec * 38f) % (width + 60f)) - 30f;
            float fishY = reefY + 30f + (f * 22f) + (float) Math.sin(timeSec * 3f + f) * 6f;

            rectA.set(fishX - 9f, fishY - 4.5f, fishX + 9f, fishY + 4.5f);
            canvas.drawOval(rectA, fillPaint);
        }
    }

    private void drawCoastalDuneFlora(Canvas canvas, int width, int height, float timeSec,
                                     int style, Integer customAccent) {
        float duneY = height * 0.78f;

        fillPaint.setColor(0xFFD4A373);
        pathA.reset();
        pathA.moveTo(0, height);
        pathA.lineTo(0, duneY);
        pathA.cubicTo(width * 0.35f, duneY - 20f, width * 0.65f, duneY + 25f, width, duneY - 10f);
        pathA.lineTo(width, height);
        pathA.close();
        canvas.drawPath(pathA, fillPaint);

        strokePaint.setColor(0xFF606C38);
        strokePaint.setStrokeWidth(2.0f);
        for (int g = 0; g < 30; g++) {
            float gx = (g * 36f) % width;
            float gy = duneY + (g % 5) * 8f;
            float gh = 45f + (g % 4) * 22f;
            float bend = (float) Math.sin(timeSec * 3f + g) * 16f;

            pathA.reset();
            pathA.moveTo(gx, gy);
            pathA.quadTo(gx + bend * 0.4f, gy - gh * 0.6f, gx + bend, gy - gh);
            canvas.drawPath(pathA, strokePaint);
        }
    }

    private void drawSnow(Canvas canvas, int width, int height, float timeSec, float dt) {
        if (!particlesInit) initParticles(width, height);

        fillPaint.setColor(0xEEFFFFFF);
        for (int i = 0; i < MAX_PARTICLES; i++) {
            partY[i] += dt * 65f * partSpeed[i];
            partX[i] += (float) Math.sin(timeSec * 2.2f + i) * 42f * dt; // 1.18.5: per second (was 1.4 per frame at ~30 fps)

            if (partY[i] > height) {
                partY[i] = -12f;
                partX[i] = (float) (Math.random() * width);
            }
            canvas.drawCircle(partX[i], partY[i], 1.8f + (i % 3) * 1.1f, fillPaint);
        }
    }

    private void drawRain(Canvas canvas, int width, int height, float timeSec, float dt, boolean isViolent) {
        if (!particlesInit) initParticles(width, height);

        strokePaint.setColor(isViolent ? 0xCCBAE6FD : 0x8894A3B8);
        strokePaint.setStrokeWidth(isViolent ? 2.2f : 1.6f);

        float fallSpeed = isViolent ? 750f : 520f;
        float slant = isViolent ? 22f : 10f;
        float streakLen = isViolent ? 34f : 22f;

        for (int i = 0; i < MAX_PARTICLES; i++) {
            partY[i] += dt * fallSpeed * partSpeed[i];
            if (partY[i] > height) {
                partY[i] = -30f;
                partX[i] = (float) (Math.random() * width);
            }
            canvas.drawLine(partX[i], partY[i], partX[i] - slant, partY[i] + streakLen, strokePaint);
        }
    }

    private void drawLightning(Canvas canvas, int width, int height, float dt, float timeSec) {
        lightningTimer += dt;
        if (lightningTimer > 3.5f) {
            lightningTimer = 0f;
            lightningAlpha = 1.0f;
        }

        if (lightningAlpha > 0.05f) {
            lightningAlpha = Math.max(0f, lightningAlpha - dt * 2.6f);
            if (lightningAlpha <= 0f) return;

            fillPaint.setColor(Color.argb((int) (lightningAlpha * 160), 255, 255, 255));
            canvas.drawRect(0, 0, width, height, fillPaint);

            strokePaint.setColor(Color.argb((int) (lightningAlpha * 255), 255, 255, 255));
            strokePaint.setStrokeWidth(3.5f);

            float lx = width * 0.48f;
            pathA.reset();
            pathA.moveTo(lx, 0);
            pathA.lineTo(lx - 28f, height * 0.14f);
            pathA.lineTo(lx + 20f, height * 0.26f);
            pathA.lineTo(lx - 32f, height * 0.42f);
            pathA.lineTo(lx + 8f, height * 0.50f);
            canvas.drawPath(pathA, strokePaint);

            strokePaint.setStrokeWidth(2.0f);
            pathB.reset();
            pathB.moveTo(lx - 28f, height * 0.14f);
            pathB.lineTo(lx - 65f, height * 0.28f);
            canvas.drawPath(pathB, strokePaint);
        }
    }

    private void initParticles(int width, int height) {
        for (int i = 0; i < MAX_PARTICLES; i++) {
            partX[i] = (float) (Math.random() * width);
            partY[i] = (float) (Math.random() * height);
            partSpeed[i] = 1.0f + (float) Math.random() * 1.6f;
        }
        particlesInit = true;
    }

    private static int darken(int color, float factor) {
        return Color.argb(
                Color.alpha(color),
                Math.max(0, (int) (Color.red(color) * factor)),
                Math.max(0, (int) (Color.green(color) * factor)),
                Math.max(0, (int) (Color.blue(color) * factor)));
    }

    private static boolean equalsInt(Integer a, Integer b) {
        if (a == null && b == null)
            return true;
        if (a == null || b == null)
            return false;
        return a.intValue() == b.intValue();
    }
}
