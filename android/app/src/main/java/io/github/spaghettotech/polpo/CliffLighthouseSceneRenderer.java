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
 * Ultra-detailed 2D Atlantic Cliff & Lighthouse dynamic wallpaper renderer.
 * Features dramatic sheer basalt cliffs with crags, geological strata, and crashing surf,
 * majestic historic masonry lighthouse with detailed lantern room and railing,
 * rotating volumetric Fresnel beam sweeping the ocean,
 * windswept maritime flora (bent pines, sea thrift, wild heather),
 * wheeling articulated seagulls, dynamic breaking waves,
 * complete weather system (night storm with lightning, starry night, sunset, snow, morning),
 * and zero per-frame allocations.
 */
public class CliffLighthouseSceneRenderer {

    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint beamPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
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
    private Integer cachedSkyCol = null, cachedRockCol = null, cachedBeamCol = null;
    private LinearGradient cachedSkyGradient;
    private LinearGradient cachedOceanGradient;
    private RadialGradient cachedLanternGlow;
    private RadialGradient cachedMoonGlow;

    // Light beam rotation
    private float beamAngleRad = 0f;

    // Precipitation & Spray particles
    private static final int MAX_PARTICLES = 85;
    private final float[] partX = new float[MAX_PARTICLES];
    private final float[] partY = new float[MAX_PARTICLES];
    private final float[] partSpeed = new float[MAX_PARTICLES];
    private boolean particlesInit = false;

    // Lightning
    private float lightningTimer = 0f;
    private float lightningAlpha = 0f;

    public CliffLighthouseSceneRenderer() {
        fillPaint.setStyle(Paint.Style.FILL);
        strokePaint.setStyle(Paint.Style.STROKE);
        beamPaint.setStyle(Paint.Style.FILL);
        glowPaint.setStyle(Paint.Style.FILL);
        starPaint.setStyle(Paint.Style.FILL);
        cloudPaint.setStyle(Paint.Style.FILL);
        foamPaint.setStyle(Paint.Style.FILL);
    }

    private void checkRebuildShaders(int w, int h, int weather, int style,
                                     Integer customSky, Integer customRock, Integer customBeam) {
        boolean dirty = (w != cachedW || h != cachedH || weather != cachedWeather || style != cachedStyle ||
                !equalsInt(customSky, cachedSkyCol) || !equalsInt(customRock, cachedRockCol) || !equalsInt(customBeam, cachedBeamCol));

        if (!dirty) return;

        cachedW = w;
        cachedH = h;
        cachedWeather = weather;
        cachedStyle = style;
        cachedSkyCol = customSky;
        cachedRockCol = customRock;
        cachedBeamCol = customBeam;

        // 1. Sky Gradient:
        // weather: 0=Tempesta Notturna, 1=Notte Stellata, 2=Tramonto Oceanico, 3=Innevato, 4=Mattina con Gabbiani, 5=Tempesta Violenta
        int skyTop, skyBot;
        if (customSky != null) {
            skyBot = customSky;
            skyTop = darken(customSky, 0.35f);
        } else if (weather == 2) { // Tramonto Oceanico
            if (style == DynamicWallpaperRenderer.LSTYLE_SYNTHWAVE) {
                skyTop = 0xFF2A0845;
                skyBot = 0xFFFF007F;
            } else {
                skyTop = 0xFF2B0C3F;
                skyBot = 0xFFFF6E40;
            }
        } else if (weather == 1) { // Notte Stellata
            skyTop = 0xFF020617;
            skyBot = (style == DynamicWallpaperRenderer.LSTYLE_CYBER) ? 0xFF051C2C : 0xFF0B192C;
        } else if (weather == 3) { // Innevato Mare del Nord
            skyTop = 0xFF0F172A;
            skyBot = 0xFF475569;
        } else if (weather == 4) { // Mattina con Gabbiani
            skyTop = 0xFF0369A1;
            skyBot = 0xFFBAE6FD;
        } else if (weather == 5) { // Tempesta Violenta
            skyTop = 0xFF020408;
            skyBot = 0xFF0B1320;
        } else { // 0: Tempesta Notturna
            skyTop = 0xFF030712;
            skyBot = 0xFF0F172A;
        }
        cachedSkyGradient = new LinearGradient(0, 0, 0, h * 0.70f, skyTop, skyBot, Shader.TileMode.CLAMP);

        // 2. Churning Ocean Gradient
        float horizonY = h * 0.48f;
        int oceanTop = (style == DynamicWallpaperRenderer.LSTYLE_CYBER) ? 0xFF003844 : 0xFF0A192F;
        int oceanBot = darken(oceanTop, 0.40f);
        cachedOceanGradient = new LinearGradient(0, horizonY, 0, h, oceanTop, oceanBot, Shader.TileMode.CLAMP);

        // 3. Lantern Room Glow
        int beamTint = (customBeam != null) ? customBeam : 0xFFFFFBEB;
        cachedLanternGlow = new RadialGradient(0, 0, 52f,
                new int[]{Color.argb(230, Color.red(beamTint), Color.green(beamTint), Color.blue(beamTint)),
                          Color.argb(70, Color.red(beamTint), Color.green(beamTint), Color.blue(beamTint)),
                          0x00000000},
                new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP);

        // 4. Moon
        float cx = w * 0.75f;
        float cy = (weather == 2) ? horizonY * 0.65f : horizonY * 0.35f;
        float r = w * 0.082f;
        cachedMoonGlow = new RadialGradient(cx, cy, r * 2.8f,
                new int[]{0x99D9ED92, 0x221E6091, 0x00000000}, new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP);
    }

    public void draw(Canvas canvas, int width, int height, long timeMs, float dt,
                     int weather, int style, int plants, int special, float speed,
                     Integer customSky, Integer customRock, Integer customBeam,
                     ShootingStarSystem shootingStarSystem, AuroraRenderer auroraRenderer) {
        if (width <= 0 || height <= 0) return;

        float timeSec = (timeMs / 1000f) * speed;
        float horizonY = height * 0.48f;

        checkRebuildShaders(width, height, weather, style, customSky, customRock, customBeam);

        // 1. Atmospheric Sky Base
        fillPaint.setShader(cachedSkyGradient);
        canvas.drawRect(0, 0, width, height, fillPaint);
        fillPaint.setShader(null);

        // 2. Stars for Night Weather (0, 1, 5)
        if (weather == 0 || weather == 1 || weather == 5) {
            drawStars(canvas, width, horizonY, timeSec);
            if (weather == 1) {
                shootingStarSystem.updateAndDraw(canvas, width, (int) horizonY, dt, style, customBeam);
            }
        }

        // 3. Celestial Body (Sun or Moon)
        drawCelestial(canvas, width, horizonY, weather);

        // 4. Layered Storm / Sea Clouds
        drawSeaClouds(canvas, width, horizonY, timeSec, weather, style, special);

        // 5. Active Ocean Waves
        drawOceanAndWaves(canvas, width, height, horizonY, timeSec, style, weather, special);

        // 6. Dramatic Basalt Sea Cliff (Left ~42% of Screen)
        drawBasaltSeaCliff(canvas, width, height, style, customRock);

        // 7. Crashing Surf & Foam Geysers at Cliff Base
        drawCrashingSurf(canvas, width, height, timeSec, weather, special);

        // 8. Cliff-Top Vegetation (Pines, Grass & Flowers, or Rock)
        drawCliffTopVegetation(canvas, width, height, timeSec, style, plants);

        // 9. Majestic Masonry Lighthouse
        drawHistoricLighthouse(canvas, width, height, timeSec, dt * speed, style, customBeam);

        // 10. Special Animated Elements (Seagulls, Fast Scud Clouds)
        if (special == 1 || weather == 4) {
            drawWheelingSeagulls(canvas, width, horizonY, timeSec);
        }

        // 11. Weather Precipitation (Snow, Rain, or Tempesta Violenta with Lightning)
        if (weather == 3) {
            drawSnow(canvas, width, height, timeSec, dt);
        } else if (weather == 0) {
            drawRain(canvas, width, height, timeSec, dt, false);
        } else if (weather == 5) {
            drawRain(canvas, width, height, timeSec, dt, true);
            drawLightning(canvas, width, height, dt, timeSec);
        }
    }

    private void drawStars(Canvas canvas, int width, float horizonY, float timeSec) {
        starPaint.setColor(0xFFFFFFFF);
        for (int i = 0; i < 55; i++) {
            float sx = (i * 139.7f) % width;
            float sy = (i * 67.3f) % (horizonY * 0.90f);
            float tw = (float) (Math.sin(timeSec * 2.5f + i * 1.5f) * 0.5 + 0.5);
            starPaint.setAlpha((int) (tw * 190 + 60));
            canvas.drawCircle(sx, sy, 1.0f + (i % 3) * 0.8f, starPaint);
        }
    }

    private void drawCelestial(Canvas canvas, int width, float horizonY, int weather) {
        boolean isNight = (weather == 0 || weather == 1 || weather == 5);
        float cx = width * 0.75f;
        float cy = (weather == 2) ? horizonY * 0.65f : horizonY * 0.35f;
        float r = width * 0.082f;

        if (isNight) {
            glowPaint.setShader(cachedMoonGlow);
            canvas.drawCircle(cx, cy, r * 2.8f, glowPaint);
            glowPaint.setShader(null);

            fillPaint.setColor(0xFFF1F5F9);
            canvas.drawCircle(cx, cy, r, fillPaint);

            // Realistic craters
            fillPaint.setColor(0x28334155);
            canvas.drawCircle(cx - r * 0.28f, cy - r * 0.22f, r * 0.24f, fillPaint);
            canvas.drawCircle(cx + r * 0.32f, cy + r * 0.16f, r * 0.28f, fillPaint);
            canvas.drawCircle(cx - r * 0.12f, cy + r * 0.35f, r * 0.19f, fillPaint);
        } else {
            fillPaint.setColor((weather == 2) ? 0xFFFFB703 : 0xFFFFFBEB);
            canvas.drawCircle(cx, cy, r, fillPaint);
            fillPaint.setColor((weather == 2) ? 0xFFFFD166 : 0xFFFFFFFF);
            canvas.drawCircle(cx, cy, r * 0.72f, fillPaint);
        }
    }

    private void drawSeaClouds(Canvas canvas, int width, float horizonY, float timeSec,
                               int weather, int style, int special) {
        int cloudCol = (weather == 2) ? 0x55FF9E7D : 0x33CBD5E1;
        if (weather == 0 || weather == 5) {
            cloudCol = 0x661E293B;
        }
        cloudPaint.setColor(cloudCol);

        float speedMult = (special == 2) ? 2.5f : 1.0f;
        int cloudCount = (special == 2) ? 6 : 4;

        for (int i = 0; i < cloudCount; i++) {
            float cx = ((i * 220f + timeSec * 18f * speedMult) % (width + 360f)) - 180f;
            float cy = horizonY * 0.32f + (i * 24f);
            float rw = 140f + (i * 28f);
            float rh = 34f + (i * 6f);

            rectA.set(cx - rw, cy - rh, cx + rw, cy + rh);
            canvas.drawOval(rectA, cloudPaint);
            rectA.set(cx - rw * 0.35f, cy - rh * 1.3f, cx + rw * 0.35f, cy + rh * 0.4f);
            canvas.drawOval(rectA, cloudPaint);
        }
    }

    private void drawOceanAndWaves(Canvas canvas, int width, int height, float horizonY,
                                   float timeSec, int style, int weather, int special) {
        // Base Deep Ocean
        fillPaint.setShader(cachedOceanGradient);
        canvas.drawRect(0, horizonY, width, height, fillPaint);
        fillPaint.setShader(null);

        // Layered Dynamic Ocean Waves
        int waveCount = 7;
        float baseAmp = (weather == 0 || weather == 5 || special == 0) ? 24f : 12f;

        for (int w = 0; w < waveCount; w++) {
            float prog = (float) w / (waveCount - 1);
            float layerY = horizonY + (height - horizonY) * (0.08f + prog * 0.88f);
            float amp = baseAmp * (0.4f + prog * 1.6f);
            float freq = 0.004f - prog * 0.0015f;
            float phase = timeSec * (1.2f + prog * 0.8f) + w * 1.5f;

            pathA.reset();
            pathA.moveTo(0, height);
            pathA.lineTo(0, layerY);

            int pts = 50;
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
                    (int) (15 * depthFactor),
                    (int) (35 * depthFactor),
                    (int) (65 * depthFactor)
            );
            fillPaint.setColor(waveCol);
            canvas.drawPath(pathA, fillPaint);

            // White foam lace on foreground crests
            if (w >= 3) {
                strokePaint.setColor(0xCCFFFFFF);
                strokePaint.setStrokeWidth(1.8f + prog * 2.2f);
                pathB.reset();
                for (int i = 0; i <= pts; i++) {
                    float x = i * stepX;
                    float y = layerY + (float) (Math.sin(x * freq + phase) * amp);
                    if (i == 0) pathB.moveTo(x, y - 2f);
                    else pathB.lineTo(x, y - 2f);
                }
                canvas.drawPath(pathB, strokePaint);
            }
        }
    }

    private void drawBasaltSeaCliff(Canvas canvas, int width, int height, int style, Integer customRock) {
        float cliffW = width * 0.44f;
        float cliffTopY = height * 0.58f;

        int baseRock = (customRock != null) ? customRock : 0xFF1E242B;
        fillPaint.setColor(baseRock);

        // Rugged Cliff Face Path with Crags & Strata
        pathA.reset();
        pathA.moveTo(0, height);
        pathA.lineTo(0, cliffTopY);
        pathA.lineTo(cliffW * 0.72f, cliffTopY);
        pathA.lineTo(cliffW * 0.88f, cliffTopY + 18f); // Craggy promontory point
        pathA.lineTo(cliffW, cliffTopY + 45f);
        pathA.cubicTo(cliffW * 0.95f, cliffTopY + 120f, cliffW * 0.82f, height * 0.78f, cliffW * 0.88f, height * 0.88f);
        pathA.lineTo(cliffW * 0.75f, height);
        pathA.close();
        canvas.drawPath(pathA, fillPaint);

        // Layered Geological Rock Strata & 3D Shading Facets
        fillPaint.setColor(darken(baseRock, 0.75f));
        pathB.reset();
        pathB.moveTo(cliffW * 0.40f, cliffTopY + 30f);
        pathB.lineTo(cliffW * 0.88f, cliffTopY + 18f);
        pathB.lineTo(cliffW, cliffTopY + 45f);
        pathB.cubicTo(cliffW * 0.95f, cliffTopY + 120f, cliffW * 0.82f, height * 0.78f, cliffW * 0.88f, height * 0.88f);
        pathB.lineTo(cliffW * 0.55f, height);
        pathB.lineTo(cliffW * 0.35f, height * 0.82f);
        pathB.close();
        canvas.drawPath(pathB, fillPaint);

        // Basalt Rock Fissure Lines
        strokePaint.setColor(0xFF0F1318);
        strokePaint.setStrokeWidth(2.2f);
        canvas.drawLine(cliffW * 0.55f, cliffTopY + 50f, cliffW * 0.62f, cliffTopY + 180f, strokePaint);
        canvas.drawLine(cliffW * 0.72f, cliffTopY + 90f, cliffW * 0.76f, height * 0.85f, strokePaint);
        canvas.drawLine(cliffW * 0.30f, cliffTopY + 80f, cliffW * 0.42f, height * 0.80f, strokePaint);
    }

    private void drawCrashingSurf(Canvas canvas, int width, int height, float timeSec, int weather, int special) {
        float cliffBaseX = width * 0.44f * 0.85f;
        float cliffBaseY = height * 0.90f;

        foamPaint.setColor(0xDDFFFFFF);

        // Explosive white foam explosion
        float crashPulse = (float) (Math.sin(timeSec * 3.5f) * 0.5 + 0.5);
        float foamRadius = 26f + crashPulse * 28f;

        rectA.set(cliffBaseX - foamRadius * 1.4f, cliffBaseY - foamRadius,
                  cliffBaseX + foamRadius * 1.4f, cliffBaseY + foamRadius * 0.8f);
        canvas.drawOval(rectA, foamPaint);

        // Spouting sea spray plumes up the rock
        if (special == 0 || weather == 0 || weather == 5) {
            strokePaint.setColor(0xEEFFFFFF);
            strokePaint.setStrokeWidth(2.5f);
            for (int p = 0; p < 7; p++) {
                float px = cliffBaseX - 35f + p * 12f;
                float sprayH = 40f + (p % 3) * 35f + crashPulse * 45f;
                canvas.drawLine(px, cliffBaseY, px - 10f, cliffBaseY - sprayH, strokePaint);
            }
        }
    }

    private void drawCliffTopVegetation(Canvas canvas, int width, int height, float timeSec,
                                       int style, int plants) {
        float cliffW = width * 0.44f;
        float cliffTopY = height * 0.58f;

        if (plants == 0) {
            // Grass & Sea Thrift Flowers
            fillPaint.setColor(0xFF2D6A4F);
            rectA.set(0, cliffTopY - 8f, cliffW * 0.85f, cliffTopY + 4f);
            canvas.drawRect(rectA, fillPaint);

            strokePaint.setColor(0xFF52B788);
            strokePaint.setStrokeWidth(2.0f);
            for (int g = 0; g < 25; g++) {
                float gx = g * (cliffW * 0.80f / 24f);
                float sway = (float) Math.sin(timeSec * 3.0f + g) * 8f;
                canvas.drawLine(gx, cliffTopY, gx + sway, cliffTopY - 14f, strokePaint);
            }

            // Pink Sea Thrift Pom-Poms
            fillPaint.setColor(0xFFFF80AB);
            for (int f = 0; f < 8; f++) {
                float fx = (f * 29.3f) % (cliffW * 0.75f);
                canvas.drawCircle(fx, cliffTopY - 12f, 3.5f, fillPaint);
            }
        } else if (plants == 1) {
            // Windswept Maritime Pines (bent dramatically right by sea gales)
            int trunkCol = 0xFF3D2314;
            int needleCol = 0xFF143D27;

            for (int p = 0; p < 2; p++) {
                float px = cliffW * (0.18f + p * 0.28f);
                float py = cliffTopY;
                float ph = 55f + p * 15f;

                // Gnarled wind-bent trunk
                strokePaint.setColor(trunkCol);
                strokePaint.setStrokeWidth(8.0f);
                pathA.reset();
                pathA.moveTo(px, py);
                pathA.quadTo(px + 15f, py - ph * 0.5f, px + 35f, py - ph);
                canvas.drawPath(pathA, strokePaint);

                // Asymmetric flattened wind-blown canopy
                fillPaint.setColor(needleCol);
                rectA.set(px + 15f, py - ph - 18f, px + 65f, py - ph + 12f);
                canvas.drawOval(rectA, fillPaint);
            }
        } else {
            // Bare Rock with Lichen
            fillPaint.setColor(0xFF854D0E);
            for (int l = 0; l < 6; l++) {
                float lx = (l * 31.7f) % (cliffW * 0.78f);
                canvas.drawCircle(lx, cliffTopY - 2f, 4.5f, fillPaint);
            }
        }
    }

    private void drawHistoricLighthouse(Canvas canvas, int width, int height, float timeSec,
                                        float dtSpeed, int style, Integer customBeam) {
        float cliffW = width * 0.44f;
        float baseCenterX = cliffW * 0.48f;
        float baseY = height * 0.58f;

        float towerH = 140f;
        float baseW = 38f;
        float topW = 26f;

        // 1. Granite Foundation Block
        fillPaint.setColor(0xFF334155);
        rectA.set(baseCenterX - baseW * 0.65f, baseY - 12f, baseCenterX + baseW * 0.65f, baseY);
        canvas.drawRect(rectA, fillPaint);

        // 2. Conical Masonry Tower Shaft
        pathA.reset();
        pathA.moveTo(baseCenterX - baseW * 0.5f, baseY - 12f);
        pathA.lineTo(baseCenterX - topW * 0.5f, baseY - towerH);
        pathA.lineTo(baseCenterX + topW * 0.5f, baseY - towerH);
        pathA.lineTo(baseCenterX + baseW * 0.5f, baseY - 12f);
        pathA.close();

        // White base coat
        fillPaint.setColor(0xFFF8FAFC);
        canvas.drawPath(pathA, fillPaint);

        // Red horizontal bands (Classic Maritime Daymark)
        fillPaint.setColor(0xFFDC2626);
        rectA.set(baseCenterX - baseW * 0.55f, baseY - towerH * 0.72f, baseCenterX + baseW * 0.55f, baseY - towerH * 0.48f);
        canvas.save();
        canvas.clipPath(pathA);
        canvas.drawRect(rectA, fillPaint);
        canvas.restore();

        // Arched entrance door
        fillPaint.setColor(0xFF1E293B);
        rectA.set(baseCenterX - 5f, baseY - 32f, baseCenterX + 5f, baseY - 12f);
        canvas.drawRoundRect(rectA, 4f, 4f, fillPaint);

        // Windows
        fillPaint.setColor(0xFF0F172A);
        canvas.drawRect(baseCenterX - 3.5f, baseY - towerH * 0.62f, baseCenterX + 3.5f, baseY - towerH * 0.54f, fillPaint);
        canvas.drawRect(baseCenterX - 3.5f, baseY - towerH * 0.85f, baseCenterX + 3.5f, baseY - towerH * 0.77f, fillPaint);

        // 3. Cantilevered Observation Gallery Platform & Iron Railing
        float galleryY = baseY - towerH;
        fillPaint.setColor(0xFF1E293B);
        rectA.set(baseCenterX - topW * 0.75f, galleryY - 6f, baseCenterX + topW * 0.75f, galleryY);
        canvas.drawRect(rectA, fillPaint);

        // Railing posts
        strokePaint.setColor(0xFF0F172A);
        strokePaint.setStrokeWidth(1.8f);
        canvas.drawLine(baseCenterX - topW * 0.72f, galleryY - 14f, baseCenterX + topW * 0.72f, galleryY - 14f, strokePaint);
        canvas.drawLine(baseCenterX - topW * 0.70f, galleryY, baseCenterX - topW * 0.70f, galleryY - 14f, strokePaint);
        canvas.drawLine(baseCenterX + topW * 0.70f, galleryY, baseCenterX + topW * 0.70f, galleryY - 14f, strokePaint);
        canvas.drawLine(baseCenterX, galleryY, baseCenterX, galleryY - 14f, strokePaint);

        // 4. Glass Lantern Room & Fresnel Lens
        float lanternH = 26f;
        float lanternY = galleryY - 6f;
        fillPaint.setColor(0x8894A3B8);
        rectA.set(baseCenterX - topW * 0.52f, lanternY - lanternH, baseCenterX + topW * 0.52f, lanternY);
        canvas.drawRect(rectA, fillPaint);

        // Glowing Core Fresnel Light
        int beamCol = (customBeam != null) ? customBeam : 0xFFFFFBEB;
        fillPaint.setColor(beamCol);
        canvas.drawCircle(baseCenterX, lanternY - lanternH * 0.5f, 6.5f, fillPaint);

        // 5. Conical Copper Lantern Roof & Finial
        fillPaint.setColor(0xFF0F766E);
        pathA.reset();
        pathA.moveTo(baseCenterX - topW * 0.58f, lanternY - lanternH);
        pathA.lineTo(baseCenterX, lanternY - lanternH - 18f);
        pathA.lineTo(baseCenterX + topW * 0.58f, lanternY - lanternH);
        pathA.close();
        canvas.drawPath(pathA, fillPaint);

        // Finial spike
        strokePaint.setColor(0xFF0D9488);
        strokePaint.setStrokeWidth(2.0f);
        canvas.drawLine(baseCenterX, lanternY - lanternH - 18f, baseCenterX, lanternY - lanternH - 28f, strokePaint);

        // 6. Volumetric Sweeping Fresnel Light Beam
        beamAngleRad += dtSpeed * 0.85f;
        float beamCenterY = lanternY - lanternH * 0.5f;

        float sweepCos = (float) Math.cos(beamAngleRad);
        float sweepSin = (float) Math.sin(beamAngleRad);

        // Only draw main beam when pointing towards the visible hemisphere
        float beamLen = width * 1.1f;
        float spreadW = 85f;

        float tipX = baseCenterX + sweepCos * beamLen;
        float tipY = beamCenterY + sweepSin * (beamLen * 0.35f);

        float perpX = -sweepSin * spreadW;
        float perpY = sweepCos * spreadW;

        pathA.reset();
        pathA.moveTo(baseCenterX, beamCenterY);
        pathA.lineTo(tipX + perpX, tipY + perpY);
        pathA.lineTo(tipX - perpX, tipY - perpY);
        pathA.close();

        int beamAlpha = (int) (Math.max(0.15f, (sweepCos * 0.5f + 0.5f)) * 140);
        beamPaint.setColor(Color.argb(beamAlpha, Color.red(beamCol), Color.green(beamCol), Color.blue(beamCol)));
        canvas.drawPath(pathA, beamPaint);

        // Lantern Radial Glow
        canvas.save();
        canvas.translate(baseCenterX, beamCenterY);
        glowPaint.setShader(cachedLanternGlow);
        canvas.drawCircle(0, 0, 48f, glowPaint);
        glowPaint.setShader(null);
        canvas.restore();
    }

    private void drawWheelingSeagulls(Canvas canvas, int width, float horizonY, float timeSec) {
        strokePaint.setColor(0xFFFFFFFF);
        strokePaint.setStrokeWidth(2.2f);

        for (int i = 0; i < 6; i++) {
            float gx = ((i * 150f + timeSec * (30f + i * 8f)) % (width + 120f)) - 60f;
            float gy = horizonY * 0.25f + (i * 26f) + (float) Math.sin(timeSec * 2.0f + i) * 14f;
            float flap = (float) Math.sin(timeSec * 6.0f + i * 1.5f);
            float span = 14f + (i % 3) * 4f;

            pathA.reset();
            pathA.moveTo(gx - span, gy + flap * 5f);
            pathA.quadTo(gx - span * 0.5f, gy - 4f - flap * 3f, gx, gy);
            pathA.quadTo(gx + span * 0.5f, gy - 4f - flap * 3f, gx + span, gy + flap * 5f);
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

            float lx = width * 0.70f;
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
                Math.max(0, (int) (Color.blue(color) * factor))
        );
    }

    private static boolean equalsInt(Integer a, Integer b) {
        if (a == null && b == null) return true;
        if (a == null || b == null) return false;
        return a.intValue() == b.intValue();
    }
}
