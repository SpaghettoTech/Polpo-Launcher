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
 * Ultra-detailed 2D Alpine Mountains dynamic wallpaper renderer.
 * Features multi-tiered mountain massifs with two-tone rock facets, natural snow couloirs and glaciers,
 * dense taiga foothills, lush alpine meadows with edelweiss,
 * roaring glacial waterfall, scenic cable car, soaring golden eagle, or mirror reflection lake,
 * drifting valley mist ribbons, complete weather system (Enrosadira sunset, violent storm with lightning),
 * and zero per-frame allocations.
 */
public class MountainsSceneRenderer {

    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint starPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mistPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint waterPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private final Path pathA = new Path();
    private final Path pathB = new Path();
    private final Path pathC = new Path();
    private final RectF rectA = new RectF();
    private final RectF rectB = new RectF();

    // Cached Shaders & State
    private int cachedW = -1, cachedH = -1;
    private int cachedWeather = -1, cachedStyle = -1;
    private Integer cachedSkyCol = null, cachedRockCol = null, cachedSnowCol = null;
    private LinearGradient cachedSkyGradient;
    private LinearGradient cachedLakeGradient;
    private RadialGradient cachedSunGlow;
    private RadialGradient cachedMoonGlow;

    // Cable car state
    private float cableCarPos = 0.35f;
    private boolean cableCarRight = true;

    // Eagle state
    private float eagleProgress = 0f;

    // Weather & Mist particles
    private static final int MAX_PARTICLES = 85;
    private final float[] partX = new float[MAX_PARTICLES];
    private final float[] partY = new float[MAX_PARTICLES];
    private final float[] partSpeed = new float[MAX_PARTICLES];
    private boolean particlesInit = false;

    // Lightning
    private float lightningTimer = 0f;
    private float lightningAlpha = 0f;

    public MountainsSceneRenderer() {
        fillPaint.setStyle(Paint.Style.FILL);
        strokePaint.setStyle(Paint.Style.STROKE);
        glowPaint.setStyle(Paint.Style.FILL);
        starPaint.setStyle(Paint.Style.FILL);
        mistPaint.setStyle(Paint.Style.FILL);
        waterPaint.setStyle(Paint.Style.FILL);
    }

    private void checkRebuildShaders(int w, int h, int weather, int style,
                                     Integer customSky, Integer customRock, Integer customSnow) {
        boolean dirty = (w != cachedW || h != cachedH || weather != cachedWeather || style != cachedStyle ||
                !equalsInt(customSky, cachedSkyCol) || !equalsInt(customRock, cachedRockCol) || !equalsInt(customSnow, cachedSnowCol));

        if (!dirty) return;

        cachedW = w;
        cachedH = h;
        cachedWeather = weather;
        cachedStyle = style;
        cachedSkyCol = customSky;
        cachedRockCol = customRock;
        cachedSnowCol = customSnow;

        // 1. Sky Gradient:
        // weather: 0=Sereno Alpino, 1=Tramonto (Enrosadira), 2=Notte Stellata, 3=Innevato, 4=Pioggia/Tempesta, 5=Tempesta Violenta
        int skyTop, skyBot;
        if (customSky != null) {
            skyBot = customSky;
            skyTop = darken(customSky, 0.35f);
        } else if (weather == 1) { // Enrosadira (Dolomite Rose Glow)
            if (style == DynamicWallpaperRenderer.LSTYLE_SYNTHWAVE) {
                skyTop = 0xFF2A0845;
                skyBot = 0xFFFF007F;
            } else if (style == DynamicWallpaperRenderer.LSTYLE_CYBER) {
                skyTop = 0xFF140152;
                skyBot = 0xFFFF0055;
            } else {
                skyTop = 0xFF2E114D; // Deep violet alpine twilight
                skyBot = 0xFFFF758F; // Radiant Enrosadira rose coral
            }
        } else if (weather == 2) { // Notte Stellata
            skyTop = 0xFF020617;
            skyBot = (style == DynamicWallpaperRenderer.LSTYLE_CYBER) ? 0xFF06283D : 0xFF0F172A;
        } else if (weather == 3) { // Paesaggio Innevato
            skyTop = 0xFF1E293B;
            skyBot = 0xFF64748B;
        } else if (weather == 4) { // Pioggia & Temporale
            skyTop = 0xFF0A0F1A;
            skyBot = 0xFF1E293B;
        } else if (weather == 5) { // Tempesta Violenta
            skyTop = 0xFF020408;
            skyBot = 0xFF0E1724;
        } else { // 0: Sereno Alpino
            if (style == DynamicWallpaperRenderer.LSTYLE_CYBER) {
                skyTop = 0xFF002244;
                skyBot = 0xFF00B4D8;
            } else {
                skyTop = 0xFF0C4A6E;
                skyBot = 0xFF7DD3FC;
            }
        }
        cachedSkyGradient = new LinearGradient(0, 0, 0, h * 0.70f, skyTop, skyBot, Shader.TileMode.CLAMP);

        // 2. Lake Reflection Gradient
        float lakeY = h * 0.78f;
        int lakeTop = (style == DynamicWallpaperRenderer.LSTYLE_CYBER) ? 0xFF005F73 : 0xFF0369A1;
        int lakeBot = darken(lakeTop, 0.40f);
        cachedLakeGradient = new LinearGradient(0, lakeY, 0, h, lakeTop, lakeBot, Shader.TileMode.CLAMP);

        // 3. Sun/Moon Glow
        float cx = w * 0.76f;
        float cy = h * 0.18f;
        float r = Math.min(w, h) * 0.088f;
        cachedSunGlow = new RadialGradient(cx, cy, r * 3.5f,
                new int[]{0xD0FFE082, 0x55FF9E00, 0x00FF9E00}, new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP);
        cachedMoonGlow = new RadialGradient(cx, cy, r * 2.8f,
                new int[]{0x99D9ED92, 0x221E6091, 0x00000000}, new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP);
    }

    public void draw(Canvas canvas, int width, int height, long timeMs, float dt,
                     int weather, int style, int plants, int special, int fog, float speed,
                     Integer customSky, Integer customRock, Integer customSnow,
                     ShootingStarSystem shootingStarSystem, AuroraRenderer auroraRenderer) {
        if (width <= 0 || height <= 0) return;

        float timeSec = (timeMs / 1000f) * speed;

        checkRebuildShaders(width, height, weather, style, customSky, customRock, customSnow);

        // 1. Sky Base
        fillPaint.setShader(cachedSkyGradient);
        canvas.drawRect(0, 0, width, height, fillPaint);
        fillPaint.setShader(null);

        // 2. Stars for Night Weather
        if (weather == 2) {
            drawStars(canvas, width, height * 0.55f, timeSec);
            shootingStarSystem.updateAndDraw(canvas, width, (int) (height * 0.45f), dt, style, customSnow);
        }

        // 3. Sun or Moon
        if (weather != 4 && weather != 5) {
            drawCelestial(canvas, width, height, weather);
        }

        // 4. Far Distant Range (Tier 1 - Jagged Hazy Silhouettes)
        drawFarMountainRange(canvas, width, height, style);

        // 5. Mid Mountain Range (Tier 2 - More defined peaks)
        drawMidMountainRange(canvas, width, height, style, customRock);

        // 6. Near Main Mountain Massif (Tier 3 - Craggy, Two-Tone Facets, Snow Couloirs)
        drawMainMountainMassif(canvas, width, height, style, weather, customRock, customSnow);

        // 7. Special Element: Waterfall (drawn on mountain rock face)
        if (special == 0) {
            drawGlacialWaterfall(canvas, width, height, timeSec);
        }

        // 8. Foothill Conifer Forest Belt / Alpine Plants
        drawPlantBelt(canvas, width, height, timeSec, style, plants, weather);

        // 9. Alpine Meadow & Valley Floor
        drawAlpineMeadow(canvas, width, height, style, plants, weather);

        // 10. Special Element: Mirror Lake
        if (special == 3) {
            drawMirrorReflectionLake(canvas, width, height, timeSec);
        }

        // 11. Special Element: Aerial Cable Car
        if (special == 1) {
            drawAerialCableCar(canvas, width, height, dt * speed);
        }

        // 12. Special Element: Soaring Golden Eagle
        if (special == 2) {
            drawSoaringEagle(canvas, width, height, timeSec, dt * speed);
        }

        // 13. Drifting Valley Mist Ribbons (if fog == 1 or rainy)
        if (fog == 1 || weather == 3 || weather == 4) {
            drawValleyMist(canvas, width, height, timeSec);
        }

        // 14. Weather Precipitation (Snow, Rain, or Tempesta Violenta)
        if (weather == 3) {
            drawSnow(canvas, width, height, timeSec, dt);
        } else if (weather == 4) {
            drawRain(canvas, width, height, timeSec, dt, false);
        } else if (weather == 5) {
            drawRain(canvas, width, height, timeSec, dt, true);
            drawLightning(canvas, width, height, dt, timeSec);
        }
    }

    private void drawStars(Canvas canvas, int width, float maxHeight, float timeSec) {
        starPaint.setColor(0xFFFFFFFF);
        for (int i = 0; i < 65; i++) {
            float sx = (i * 137.5f) % width;
            float sy = (i * 63.1f) % maxHeight;
            float tw = (float) (Math.sin(timeSec * 2.2f + i * 1.7f) * 0.5 + 0.5);
            starPaint.setAlpha((int) (tw * 190 + 65));
            canvas.drawCircle(sx, sy, 1.0f + (i % 3) * 0.8f, starPaint);
        }
    }

    private void drawCelestial(Canvas canvas, int width, int height, int weather) {
        boolean isNight = (weather == 2);
        float cx = width * 0.76f;
        float cy = height * 0.18f;
        float r = Math.min(width, height) * 0.088f;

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
            canvas.drawCircle(cx, cy, r * 0.75f, fillPaint);
        }
    }

    private void drawFarMountainRange(Canvas canvas, int width, int height, int style) {
        fillPaint.setColor((style == DynamicWallpaperRenderer.LSTYLE_CYBER) ? 0x44001F33 : 0x331E293B);

        pathA.reset();
        pathA.moveTo(0, height * 0.65f);
        pathA.lineTo(0, height * 0.38f);
        pathA.lineTo(width * 0.20f, height * 0.28f);
        pathA.lineTo(width * 0.42f, height * 0.34f);
        pathA.lineTo(width * 0.65f, height * 0.24f);
        pathA.lineTo(width * 0.85f, height * 0.32f);
        pathA.lineTo(width, height * 0.26f);
        pathA.lineTo(width, height * 0.65f);
        pathA.close();
        canvas.drawPath(pathA, fillPaint);
    }

    private void drawMidMountainRange(Canvas canvas, int width, int height, int style, Integer customRock) {
        int rockMid = (customRock != null) ? darken(customRock, 0.70f) : 0xFF2A3441;
        fillPaint.setColor(rockMid);

        pathA.reset();
        pathA.moveTo(0, height * 0.70f);
        pathA.lineTo(0, height * 0.45f);
        pathA.lineTo(width * 0.15f, height * 0.35f);
        pathA.lineTo(width * 0.35f, height * 0.48f);
        pathA.lineTo(width * 0.55f, height * 0.32f);
        pathA.lineTo(width * 0.78f, height * 0.44f);
        pathA.lineTo(width, height * 0.36f);
        pathA.lineTo(width, height * 0.70f);
        pathA.close();
        canvas.drawPath(pathA, fillPaint);
    }

    private void drawMainMountainMassif(Canvas canvas, int width, int height, int style,
                                       int weather, Integer customRock, Integer customSnow) {
        int baseRock = (customRock != null) ? customRock : 0xFF1E2631;
        int litRock = (weather == 1) ? 0xFF8B3A48 : darken(baseRock, 1.25f);
        int shadowRock = darken(baseRock, 0.75f);
        int snowCol = (customSnow != null) ? customSnow : 0xFFF8FAFC;

        // Peak 1: Mighty Left Summit
        float p1x = width * 0.28f;
        float p1y = height * 0.24f;

        // Shadow Face (Left)
        fillPaint.setColor(shadowRock);
        pathA.reset();
        pathA.moveTo(-width * 0.10f, height * 0.72f);
        pathA.lineTo(width * 0.12f, height * 0.44f);
        pathA.lineTo(p1x, p1y);
        pathA.lineTo(width * 0.32f, height * 0.48f);
        pathA.lineTo(width * 0.25f, height * 0.72f);
        pathA.close();
        canvas.drawPath(pathA, fillPaint);

        // Lit Face (Right)
        fillPaint.setColor(litRock);
        pathB.reset();
        pathB.moveTo(p1x, p1y);
        pathB.lineTo(width * 0.45f, height * 0.42f);
        pathB.lineTo(width * 0.52f, height * 0.72f);
        pathB.lineTo(width * 0.25f, height * 0.72f);
        pathB.lineTo(width * 0.32f, height * 0.48f);
        pathB.close();
        canvas.drawPath(pathB, fillPaint);

        // Snow Cap on Peak 1 (Glacial Couloirs)
        fillPaint.setColor(snowCol);
        pathC.reset();
        pathC.moveTo(p1x, p1y);
        pathC.lineTo(p1x - 35f, p1y + 60f);
        pathC.lineTo(p1x - 15f, p1y + 75f);
        pathC.lineTo(p1x, p1y + 55f);
        pathC.lineTo(p1x + 25f, p1y + 80f);
        pathC.lineTo(p1x + 45f, p1y + 55f);
        pathC.close();
        canvas.drawPath(pathC, fillPaint);

        // Peak 2: Grand Right Cathedral Peak
        float p2x = width * 0.75f;
        float p2y = height * 0.28f;

        fillPaint.setColor(shadowRock);
        pathA.reset();
        pathA.moveTo(width * 0.45f, height * 0.72f);
        pathA.lineTo(width * 0.60f, height * 0.46f);
        pathA.lineTo(p2x, p2y);
        pathA.lineTo(width * 0.78f, height * 0.52f);
        pathA.lineTo(width * 0.72f, height * 0.72f);
        pathA.close();
        canvas.drawPath(pathA, fillPaint);

        fillPaint.setColor(litRock);
        pathB.reset();
        pathB.moveTo(p2x, p2y);
        pathB.lineTo(width * 0.90f, height * 0.48f);
        pathB.lineTo(width * 1.10f, height * 0.72f);
        pathB.lineTo(width * 0.72f, height * 0.72f);
        pathB.lineTo(width * 0.78f, height * 0.52f);
        pathB.close();
        canvas.drawPath(pathB, fillPaint);

        // Snow Cap on Peak 2
        fillPaint.setColor(snowCol);
        pathC.reset();
        pathC.moveTo(p2x, p2y);
        pathC.lineTo(p2x - 30f, p2y + 50f);
        pathC.lineTo(p2x - 10f, p2y + 65f);
        pathC.lineTo(p2x + 15f, p2y + 45f);
        pathC.lineTo(p2x + 35f, p2y + 70f);
        pathC.close();
        canvas.drawPath(pathC, fillPaint);
    }

    private void drawGlacialWaterfall(Canvas canvas, int width, int height, float timeSec) {
        float startX = width * 0.34f;
        float startY = height * 0.44f;
        float endY = height * 0.72f;

        // Cascade stream path
        waterPaint.setColor(0xCCBAE6FD);
        pathA.reset();
        pathA.moveTo(startX, startY);
        pathA.lineTo(startX + 8f, startY + 45f);
        pathA.lineTo(startX + 4f, startY + 110f);
        pathA.lineTo(startX + 14f, endY);
        pathA.lineTo(startX - 6f, endY);
        pathA.lineTo(startX - 2f, startY + 110f);
        pathA.lineTo(startX, startY);
        pathA.close();
        canvas.drawPath(pathA, waterPaint);

        // Animated foam ripples along cascade
        strokePaint.setColor(0xFFFFFFFF);
        strokePaint.setStrokeWidth(2.0f);
        for (int i = 0; i < 6; i++) {
            float fy = startY + ((i * 32f + timeSec * 160f) % (endY - startY));
            canvas.drawLine(startX - 5f, fy, startX + 9f, fy, strokePaint);
        }

        // Billowing plunge pool spray mist at base
        mistPaint.setColor(0x55E2E8F0);
        float pulse = (float) (Math.sin(timeSec * 3.5f) * 6f);
        rectA.set(startX - 25f - pulse, endY - 18f, startX + 25f + pulse, endY + 14f);
        canvas.drawOval(rectA, mistPaint);
    }

    private void drawPlantBelt(Canvas canvas, int width, int height, float timeSec,
                              int style, int plants, int weather) {
        float beltY = height * 0.70f;

        if (plants == 0) {
            // Pini Taiga: Dense conifer foothills
            int pineCol = (weather == 3) ? 0xFF1E3A2A : 0xFF0D3B22;
            fillPaint.setColor(pineCol);

            for (int i = 0; i < 24; i++) {
                float px = i * (width / 23f);
                float py = beltY + (i % 3) * 12f;
                float th = 28f + (i % 4) * 14f;
                float tw = 12f + (i % 3) * 5f;

                pathA.reset();
                pathA.moveTo(px, py - th);
                pathA.lineTo(px - tw, py);
                pathA.lineTo(px + tw, py);
                pathA.close();
                canvas.drawPath(pathA, fillPaint);
            }
        } else if (plants == 1) {
            // Larici Dorati: Radiant golden autumn larches
            fillPaint.setColor(0xFFD97706);
            for (int i = 0; i < 20; i++) {
                float px = i * (width / 19f);
                float py = beltY + (i % 2) * 15f;
                float th = 32f + (i % 3) * 12f;
                float tw = 10f + (i % 2) * 4f;

                pathA.reset();
                pathA.moveTo(px, py - th);
                pathA.lineTo(px - tw, py);
                pathA.lineTo(px + tw, py);
                pathA.close();
                canvas.drawPath(pathA, fillPaint);
            }
        }
    }

    private void drawAlpineMeadow(Canvas canvas, int width, int height, int style, int plants, int weather) {
        float meadowY = height * 0.72f;

        // Rich Green Alpine Meadow Turf
        int turfCol = (weather == 3) ? 0xFFE2E8F0 : ((style == DynamicWallpaperRenderer.LSTYLE_CYBER) ? 0xFF00382B : 0xFF1B4332);
        fillPaint.setColor(turfCol);

        pathA.reset();
        pathA.moveTo(0, height);
        pathA.lineTo(0, meadowY);
        pathA.cubicTo(width * 0.35f, meadowY - 15f, width * 0.65f, meadowY + 25f, width, meadowY - 5f);
        pathA.lineTo(width, height);
        pathA.close();
        canvas.drawPath(pathA, fillPaint);

        // Alpine Wildflowers (if plants == 2: Fiori Alpini)
        if (plants == 2 && weather != 3) {
            // Edelweiss (White stars) & Rhododendron (Pink clusters)
            for (int f = 0; f < 30; f++) {
                float fx = (f * 43.7f) % width;
                float fy = meadowY + 20f + (f % 5) * 22f;

                if (f % 2 == 0) {
                    fillPaint.setColor(0xFFFFFFFF);
                    canvas.drawCircle(fx, fy, 2.8f, fillPaint);
                } else {
                    fillPaint.setColor(0xFFFF80AB);
                    canvas.drawCircle(fx, fy, 3.2f, fillPaint);
                }
            }
        }
    }

    private void drawMirrorReflectionLake(Canvas canvas, int width, int height, float timeSec) {
        float lakeY = height * 0.80f;

        fillPaint.setShader(cachedLakeGradient);
        pathA.reset();
        pathA.moveTo(width * 0.15f, lakeY);
        pathA.cubicTo(width * 0.40f, lakeY - 18f, width * 0.70f, lakeY - 10f, width * 0.90f, lakeY + 25f);
        pathA.cubicTo(width * 0.75f, height * 0.95f, width * 0.30f, height * 0.96f, width * 0.15f, lakeY);
        pathA.close();
        canvas.drawPath(pathA, fillPaint);
        fillPaint.setShader(null);

        // Inverted peak reflection silhouettes
        fillPaint.setColor(0x440F172A);
        pathB.reset();
        pathB.moveTo(width * 0.32f, lakeY + 5f);
        pathB.lineTo(width * 0.42f, lakeY + 55f);
        pathB.lineTo(width * 0.52f, lakeY + 5f);
        pathB.close();
        canvas.drawPath(pathB, fillPaint);

        // Shimmering water ripple lines
        strokePaint.setColor(0xAAFFFFFF);
        strokePaint.setStrokeWidth(1.8f);
        for (int r = 0; r < 5; r++) {
            float ry = lakeY + 12f + r * 15f;
            float rx = width * 0.35f + (float) Math.sin(timeSec * 3f + r) * 20f;
            canvas.drawLine(rx - 25f, ry, rx + 25f, ry, strokePaint);
        }
    }

    private void drawAerialCableCar(Canvas canvas, int width, int height, float dtSpeed) {
        cableCarPos += (cableCarRight ? 1 : -1) * dtSpeed * 0.08f;
        if (cableCarPos > 0.80f) cableCarRight = false;
        else if (cableCarPos < 0.20f) cableCarRight = true;

        float c1x = width * 0.10f;
        float c1y = height * 0.46f;
        float c2x = width * 0.90f;
        float c2y = height * 0.34f;

        // Steel Cables
        strokePaint.setColor(0xFF475569);
        strokePaint.setStrokeWidth(2.0f);
        canvas.drawLine(c1x, c1y, c2x, c2y, strokePaint);
        canvas.drawLine(c1x, c1y + 6f, c2x, c2y + 6f, strokePaint);

        // Gondola Position
        float gx = c1x + (c2x - c1x) * cableCarPos;
        float gy = c1y + (c2y - c1y) * cableCarPos;

        // Gondola Hanger Arm
        strokePaint.setColor(0xFF1E293B);
        strokePaint.setStrokeWidth(2.5f);
        canvas.drawLine(gx, gy, gx, gy + 18f, strokePaint);

        // Gondola Cabin (Classic Red Alpine Cable Car)
        fillPaint.setColor(0xFFDC2626);
        rectA.set(gx - 14f, gy + 18f, gx + 14f, gy + 36f);
        canvas.drawRoundRect(rectA, 4f, 4f, fillPaint);

        // Windows
        fillPaint.setColor(0xFFBAE6FD);
        rectA.set(gx - 11f, gy + 22f, gx + 11f, gy + 28f);
        canvas.drawRect(rectA, fillPaint);
    }

    private void drawSoaringEagle(Canvas canvas, int width, int height, float timeSec, float dtSpeed) {
        eagleProgress += dtSpeed * 0.04f;
        if (eagleProgress > 1.2f) eagleProgress = -0.2f;

        float ex = eagleProgress * width;
        float ey = height * 0.22f + (float) Math.sin(timeSec * 1.5f) * 16f;

        strokePaint.setColor(0xFF1E293B);
        strokePaint.setStrokeWidth(3.0f);

        // Majestic W-curved wingspan
        float flap = (float) Math.sin(timeSec * 3.5f) * 6f;
        float span = 28f;

        pathA.reset();
        pathA.moveTo(ex - span, ey + flap);
        pathA.cubicTo(ex - span * 0.5f, ey - 8f - flap, ex, ey - 2f, ex, ey);
        pathA.cubicTo(ex, ey - 2f, ex + span * 0.5f, ey - 8f - flap, ex + span, ey + flap);
        canvas.drawPath(pathA, strokePaint);

        // Body fusiform
        fillPaint.setColor(0xFF1E293B);
        rectA.set(ex - 3f, ey - 4f, ex + 3f, ey + 6f);
        canvas.drawOval(rectA, fillPaint);
    }

    private void drawValleyMist(Canvas canvas, int width, int height, float timeSec) {
        mistPaint.setColor(0x33CBD5E1);

        for (int m = 0; m < 3; m++) {
            float my = height * 0.52f + m * 45f;
            float mx = ((m * 240f + timeSec * 15f) % (width + 360f)) - 180f;

            rectA.set(mx - 160f, my - 22f, mx + 160f, my + 22f);
            canvas.drawOval(rectA, mistPaint);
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
        float slant = isViolent ? 20f : 10f;
        float streakLen = isViolent ? 32f : 20f;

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
        if (lightningTimer > 3.6f) {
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

            float lx = width * 0.52f;
            pathA.reset();
            pathA.moveTo(lx, 0);
            pathA.lineTo(lx - 25f, height * 0.12f);
            pathA.lineTo(lx + 20f, height * 0.24f);
            pathA.lineTo(lx - 30f, height * 0.38f);
            pathA.lineTo(lx + 6f, height * 0.50f);
            canvas.drawPath(pathA, strokePaint);

            strokePaint.setStrokeWidth(2.0f);
            pathB.reset();
            pathB.moveTo(lx - 25f, height * 0.12f);
            pathB.lineTo(lx - 60f, height * 0.26f);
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
                Math.min(255, Math.max(0, (int) (Color.red(color) * factor))),
                Math.min(255, Math.max(0, (int) (Color.green(color) * factor))),
                Math.min(255, Math.max(0, (int) (Color.blue(color) * factor)))
        );
    }

    private static boolean equalsInt(Integer a, Integer b) {
        if (a == null && b == null) return true;
        if (a == null || b == null) return false;
        return a.intValue() == b.intValue();
    }
}
