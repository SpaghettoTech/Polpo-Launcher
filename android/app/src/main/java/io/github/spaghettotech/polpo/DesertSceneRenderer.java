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
 * Ultra-detailed 2D Desert dynamic wallpaper renderer.
 * Features sweeping barchan sand dunes with knife-edge crests and wind ripples,
 * grand limestone pyramids of Giza, ancient sandstone temple ruins, crystal turquoise oasis lagoon,
 * animated marching camel caravan, bouncing tumbleweeds, saguaro cacti and yucca rosettes,
 * blowing sand dust ribbons, complete weather system (fiery sunset, haboob sandstorm, violent storm with lightning),
 * and zero per-frame allocations.
 */
public class DesertSceneRenderer {

    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint starPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint miragePaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private final Path pathA = new Path();
    private final Path pathB = new Path();
    private final Path pathC = new Path();
    private final RectF rectA = new RectF();
    private final RectF rectB = new RectF();

    // Cached Shaders & State
    private int cachedW = -1, cachedH = -1;
    private int cachedWeather = -1, cachedStyle = -1;
    private Integer cachedSkyCol = null, cachedDuneCol = null, cachedAccentCol = null;
    private LinearGradient cachedSkyGradient;
    private LinearGradient cachedSandGradient;
    private RadialGradient cachedSunGlow;
    private RadialGradient cachedMoonGlow;

    // Caravan state
    private float caravanPos = 0.15f;

    // Tumbleweed state
    private static final int TUMBLE_COUNT = 3;
    private final float[] tumbleX = new float[TUMBLE_COUNT];
    private final float[] tumbleY = new float[TUMBLE_COUNT];
    private final float[] tumbleRot = new float[TUMBLE_COUNT];
    private boolean tumbleInit = false;

    // Sand / Dust particles
    private static final int MAX_PARTICLES = 85;
    private final float[] partX = new float[MAX_PARTICLES];
    private final float[] partY = new float[MAX_PARTICLES];
    private final float[] partSpeed = new float[MAX_PARTICLES];
    private boolean particlesInit = false;

    // Lightning
    private float lightningTimer = 0f;
    private float lightningAlpha = 0f;

    public DesertSceneRenderer() {
        fillPaint.setStyle(Paint.Style.FILL);
        strokePaint.setStyle(Paint.Style.STROKE);
        glowPaint.setStyle(Paint.Style.FILL);
        starPaint.setStyle(Paint.Style.FILL);
        miragePaint.setStyle(Paint.Style.FILL);
    }

    private void checkRebuildShaders(int w, int h, int weather, int style,
                                     Integer customSky, Integer customDune, Integer customAccent) {
        boolean dirty = (w != cachedW || h != cachedH || weather != cachedWeather || style != cachedStyle ||
                !equalsInt(customSky, cachedSkyCol) || !equalsInt(customDune, cachedDuneCol) || !equalsInt(customAccent, cachedAccentCol));

        if (!dirty) return;

        cachedW = w;
        cachedH = h;
        cachedWeather = weather;
        cachedStyle = style;
        cachedSkyCol = customSky;
        cachedDuneCol = customDune;
        cachedAccentCol = customAccent;

        // 1. Sky Gradient:
        // weather: 0=Sole Cocente & Miraggi, 1=Tramonto Infuocato, 2=Notte Stellata, 3=Paesaggio Innevato, 4=Tempesta di Sabbia (Haboob), 5=Tempesta Violenta
        int skyTop, skyBot;
        if (customSky != null) {
            skyBot = customSky;
            skyTop = darken(customSky, 0.35f);
        } else if (weather == 1) { // Tramonto Infuocato
            if (style == DynamicWallpaperRenderer.LSTYLE_SYNTHWAVE) {
                skyTop = 0xFF2A0845;
                skyBot = 0xFFFF007F;
            } else if (style == DynamicWallpaperRenderer.LSTYLE_CYBER) {
                skyTop = 0xFF0B091A;
                skyBot = 0xFFFF0055;
            } else {
                skyTop = 0xFF3D081B; // Deep fiery plum
                skyBot = 0xFFFF6200; // Brilliant sunset orange
            }
        } else if (weather == 2) { // Notte Stellata
            skyTop = 0xFF020617;
            skyBot = (style == DynamicWallpaperRenderer.LSTYLE_CYBER) ? 0xFF0B192C : 0xFF0F172A;
        } else if (weather == 3) { // Paesaggio Innevato
            skyTop = 0xFF1E293B;
            skyBot = 0xFF64748B;
        } else if (weather == 4) { // Tempesta di Sabbia (Haboob)
            skyTop = 0xFF3E2723; // Murky ochre sepia
            skyBot = 0xFF8D6E63;
        } else if (weather == 5) { // Tempesta Violenta
            skyTop = 0xFF020408;
            skyBot = 0xFF0E1724;
        } else { // 0: Sole Cocente & Miraggi
            if (style == DynamicWallpaperRenderer.LSTYLE_CYBER) {
                skyTop = 0xFF002244;
                skyBot = 0xFF00B4D8;
            } else {
                skyTop = 0xFF0284C7; // Blazing desert cobalt
                skyBot = 0xFFBAE6FD;
            }
        }
        cachedSkyGradient = new LinearGradient(0, 0, 0, h * 0.65f, skyTop, skyBot, Shader.TileMode.CLAMP);

        // 2. Sand Dune Depth Gradient
        float horizonY = h * 0.42f;
        int sandTop, sandBot;
        if (customDune != null) {
            sandTop = customDune;
            sandBot = darken(customDune, 0.45f);
        } else if (style == DynamicWallpaperRenderer.LSTYLE_CYBER) {
            sandTop = 0xFF704214;
            sandBot = 0xFF2B1400;
        } else if (style == DynamicWallpaperRenderer.LSTYLE_SYNTHWAVE) {
            sandTop = 0xFF6A040F;
            sandBot = 0xFF1A0008;
        } else {
            if (weather == 1) { // Tramonto
                sandTop = 0xFFC05621;
                sandBot = 0xFF4A1505;
            } else if (weather == 2) { // Notte
                sandTop = 0xFF1E293B;
                sandBot = 0xFF090D16;
            } else if (weather == 3) { // Neve nel Deserto
                sandTop = 0xFFE2E8F0;
                sandBot = 0xFF94A3B8;
            } else { // Giorno Soleggiato
                sandTop = 0xFFE09F3E; // Radiant warm golden sand
                sandBot = 0xFF7A431D;
            }
        }
        cachedSandGradient = new LinearGradient(0, horizonY, 0, h, sandTop, sandBot, Shader.TileMode.CLAMP);

        // 3. Sun/Moon Glow
        float cx = w * 0.72f;
        float cy = (weather == 1) ? horizonY * 0.68f : horizonY * 0.35f;
        float r = w * 0.092f;
        cachedSunGlow = new RadialGradient(cx, cy, r * 3.8f,
                new int[]{0xE0FFE082, 0x66FF9E00, 0x00FF9E00}, new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP);
        cachedMoonGlow = new RadialGradient(cx, cy, r * 2.8f,
                new int[]{0x99D9ED92, 0x221E6091, 0x00000000}, new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP);
    }

    public void draw(Canvas canvas, int width, int height, long timeMs, float dt,
                     int weather, int style, int plants, int landmark, int dynamics, float speed,
                     Integer customSky, Integer customDune, Integer customAccent,
                     ShootingStarSystem shootingStarSystem, AuroraRenderer auroraRenderer) {
        if (width <= 0 || height <= 0) return;

        float timeSec = (timeMs / 1000f) * speed;
        float horizonY = height * 0.42f;

        checkRebuildShaders(width, height, weather, style, customSky, customDune, customAccent);

        // 1. Sky Base
        fillPaint.setShader(cachedSkyGradient);
        canvas.drawRect(0, 0, width, height, fillPaint);
        fillPaint.setShader(null);

        // 2. Stars for Night Weather
        if (weather == 2) {
            drawStars(canvas, width, horizonY, timeSec);
            shootingStarSystem.updateAndDraw(canvas, width, (int) horizonY, dt, style, customAccent);
        }

        // 3. Blazing Desert Sun or Crescent Moon
        if (weather != 4 && weather != 5) {
            drawCelestial(canvas, width, horizonY, weather);
        }

        // 4. Distant Stratified Mesas & Atmospheric Haze
        drawDistantMesas(canvas, width, horizonY, style);

        // 5. Desert Landmark (Pyramids, Temple Ruins, Oasis, or Mesa Horizon)
        if (landmark == 0) {
            drawGrandPyramids(canvas, width, horizonY, weather, style);
        } else if (landmark == 1) {
            drawAncientTempleRuins(canvas, width, horizonY, style);
        } else if (landmark == 2) {
            drawTurquoiseOasis(canvas, width, horizonY, timeSec, style);
        }

        // 6. Multi-Tiered Sweeping Sand Dunes (Windward Face + Shadowed Slip Face + Ripples)
        drawSweepingSandDunes(canvas, width, height, horizonY, timeSec, weather, style, customDune);

        // 7. Desert Dynamics:
        // 0=Cammelli, 1=Calore/Miraggio, 2=Polvere Sabbia
        if (dynamics == 0) {
            drawCamelCaravan(canvas, width, height, horizonY, timeSec, dt * speed);
        } else if (dynamics == 1) {
            drawHeatMirage(canvas, width, horizonY, timeSec);
        }
        if (dynamics == 2 || weather == 4) {
            drawSandDustStorm(canvas, width, height, timeSec, dt, weather == 4);
        }

        // 8. Desert Flora:
        // 0=Cactus & Yucca, 1=Oasi Palme, 2=Tumbleweed, 3=Dune Pure
        if (plants == 0) {
            drawSaguaroAndYucca(canvas, width, height, timeSec, style, customAccent);
        } else if (plants == 1) {
            drawOasisPalms(canvas, width, height, timeSec, style, customAccent);
        } else if (plants == 2) {
            drawRollingTumbleweed(canvas, width, height, horizonY, dt * speed);
        }

        // 9. Weather Precipitation (Snow, Haboob Sandstorm, or Tempesta Violenta)
        if (weather == 3) {
            drawSnow(canvas, width, height, timeSec, dt);
        } else if (weather == 5) {
            drawRain(canvas, width, height, timeSec, dt);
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
        float cx = width * 0.72f;
        float cy = (weather == 1) ? horizonY * 0.68f : horizonY * 0.35f;
        float r = width * 0.092f;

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
            canvas.drawCircle(cx, cy, r * 3.8f, glowPaint);
            glowPaint.setShader(null);

            fillPaint.setColor((weather == 1) ? 0xFFFFB703 : 0xFFFFFBEB);
            canvas.drawCircle(cx, cy, r, fillPaint);
            fillPaint.setColor((weather == 1) ? 0xFFFFD166 : 0xFFFFFFFF);
            canvas.drawCircle(cx, cy, r * 0.72f, fillPaint);
        }
    }

    private void drawDistantMesas(Canvas canvas, int width, float horizonY, int style) {
        fillPaint.setColor((style == DynamicWallpaperRenderer.LSTYLE_CYBER) ? 0x442B1400 : 0x338D6E63);

        // Stratified Flat-Topped Mesa 1
        pathA.reset();
        pathA.moveTo(width * 0.08f, horizonY);
        pathA.lineTo(width * 0.12f, horizonY - 32f);
        pathA.lineTo(width * 0.28f, horizonY - 32f);
        pathA.lineTo(width * 0.32f, horizonY);
        pathA.close();
        canvas.drawPath(pathA, fillPaint);

        // Butte 2 on Right
        pathA.reset();
        pathA.moveTo(width * 0.82f, horizonY);
        pathA.lineTo(width * 0.85f, horizonY - 45f);
        pathA.lineTo(width * 0.92f, horizonY - 45f);
        pathA.lineTo(width * 0.95f, horizonY);
        pathA.close();
        canvas.drawPath(pathA, fillPaint);
    }

    private void drawGrandPyramids(Canvas canvas, int width, float horizonY, int weather, int style) {
        // Great Pyramid of Khufu (Center)
        float px = width * 0.38f;
        float py = horizonY + 15f;
        float pw = width * 0.38f;
        float ph = width * 0.32f;

        // Shadow Face (Left)
        int shadowStone = (weather == 1) ? 0xFF8C2F00 : 0xFFB07D38;
        fillPaint.setColor(darken(shadowStone, 0.75f));
        pathA.reset();
        pathA.moveTo(px, py - ph);
        pathA.lineTo(px - pw * 0.5f, py);
        pathA.lineTo(px - pw * 0.05f, py);
        pathA.close();
        canvas.drawPath(pathA, fillPaint);

        // Lit Face (Right)
        int litStone = (weather == 1) ? 0xFFFF9E00 : 0xFFE9C46A;
        fillPaint.setColor(litStone);
        pathB.reset();
        pathB.moveTo(px, py - ph);
        pathB.lineTo(px - pw * 0.05f, py);
        pathB.lineTo(px + pw * 0.5f, py);
        pathB.close();
        canvas.drawPath(pathB, fillPaint);

        // Gilded Pyramidion Capstone
        fillPaint.setColor(0xFFFFE082);
        pathC.reset();
        pathC.moveTo(px, py - ph);
        pathC.lineTo(px - 14f, py - ph + 22f);
        pathC.lineTo(px + 14f, py - ph + 22f);
        pathC.close();
        canvas.drawPath(pathC, fillPaint);

        // Second Pyramid (Khafre - In Distance Right)
        float p2x = width * 0.68f;
        float p2y = horizonY + 10f;
        float p2w = width * 0.26f;
        float p2h = width * 0.22f;

        fillPaint.setColor(darken(shadowStone, 0.70f));
        pathA.reset();
        pathA.moveTo(p2x, p2y - p2h);
        pathA.lineTo(p2x - p2w * 0.5f, p2y);
        pathA.lineTo(p2x, p2y);
        pathA.close();
        canvas.drawPath(pathA, fillPaint);

        fillPaint.setColor(darken(litStone, 0.90f));
        pathB.reset();
        pathB.moveTo(p2x, p2y - p2h);
        pathB.lineTo(p2x, p2y);
        pathB.lineTo(p2x + p2w * 0.5f, p2y);
        pathB.close();
        canvas.drawPath(pathB, fillPaint);
    }

    private void drawAncientTempleRuins(Canvas canvas, int width, float horizonY, int style) {
        float rx = width * 0.25f;
        float ry = horizonY + 20f;

        int stoneCol = 0xFFD4A373;
        fillPaint.setColor(stoneCol);

        // Colonnade Pillars
        for (int p = 0; p < 4; p++) {
            float px = rx + p * 38f;
            float ph = 60f + (p % 2) * 15f;

            // Fluted Pillar
            rectA.set(px - 7f, ry - ph, px + 7f, ry);
            canvas.drawRect(rectA, fillPaint);

            // Capital
            rectB.set(px - 11f, ry - ph - 6f, px + 11f, ry - ph);
            canvas.drawRect(rectB, fillPaint);
        }

        // Intact Architrave resting on pillars 1 & 2
        fillPaint.setColor(darken(stoneCol, 0.90f));
        rectA.set(rx - 12f, ry - 66f, rx + 48f, ry - 58f);
        canvas.drawRect(rectA, fillPaint);
    }

    private void drawTurquoiseOasis(Canvas canvas, int width, float horizonY, float timeSec, int style) {
        float ox = width * 0.42f;
        float oy = horizonY + 25f;

        // Lush green grass ring
        fillPaint.setColor(0xFF2D6A4F);
        rectA.set(ox - 75f, oy - 15f, ox + 75f, oy + 25f);
        canvas.drawOval(rectA, fillPaint);

        // Crystal turquoise spring lagoon
        fillPaint.setColor(0xFF00B4D8);
        rectB.set(ox - 65f, oy - 10f, ox + 65f, oy + 18f);
        canvas.drawOval(rectB, fillPaint);

        // Water shimmers
        strokePaint.setColor(0xCCFFFFFF);
        strokePaint.setStrokeWidth(1.8f);
        float sx = ox + (float) Math.sin(timeSec * 2.5f) * 15f;
        canvas.drawLine(sx - 20f, oy + 4f, sx + 20f, oy + 4f, strokePaint);
    }

    private void drawSweepingSandDunes(Canvas canvas, int width, int height, float horizonY,
                                      float timeSec, int weather, int style, Integer customDune) {
        int duneCount = 5;
        int baseDune = (customDune != null) ? customDune : 0xFFE09F3E;

        for (int d = 0; d < duneCount; d++) {
            float prog = (float) d / (duneCount - 1);
            float layerY = horizonY + (height - horizonY) * (0.10f + prog * 0.85f);
            float crestX = width * (0.35f + ((d * 0.28f) % 0.45f));
            float dipY = layerY + 35f + prog * 45f;

            // 1. Windward Face (Lighter golden sand)
            float depthFactor = 0.55f + prog * 0.45f;
            int windwardCol = Color.argb(
                    255,
                    (int) (Color.red(baseDune) * depthFactor),
                    (int) (Color.green(baseDune) * depthFactor),
                    (int) (Color.blue(baseDune) * depthFactor)
            );
            fillPaint.setColor(windwardCol);

            pathA.reset();
            pathA.moveTo(0, height);
            pathA.lineTo(0, layerY + 20f);
            pathA.cubicTo(crestX * 0.5f, layerY - 15f, crestX * 0.8f, layerY - 8f, crestX, layerY);
            pathA.lineTo(crestX, height);
            pathA.close();
            canvas.drawPath(pathA, fillPaint);

            // 2. Steep Shadowed Slip Face
            fillPaint.setColor(darken(windwardCol, 0.75f));
            pathB.reset();
            pathB.moveTo(crestX, layerY);
            pathB.cubicTo(crestX + (width - crestX) * 0.35f, dipY, width * 0.85f, dipY - 10f, width, layerY + 25f);
            pathB.lineTo(width, height);
            pathB.lineTo(crestX, height);
            pathB.close();
            canvas.drawPath(pathB, fillPaint);

            // 3. Delicate Wind Ripple Striations
            if (d >= 2) {
                strokePaint.setColor(darken(windwardCol, 0.88f));
                strokePaint.setStrokeWidth(1.5f);
                for (int r = 0; r < 5; r++) {
                    float ry = layerY + 20f + r * 16f;
                    canvas.drawLine(crestX - 45f, ry, crestX + 65f, ry + 12f, strokePaint);
                }
            }
        }
    }

    private void drawCamelCaravan(Canvas canvas, int width, int height, float horizonY, float timeSec, float dtSpeed) {
        caravanPos += dtSpeed * 0.015f;
        if (caravanPos > 1.15f) caravanPos = -0.15f;

        float baseY = horizonY + (height - horizonY) * 0.28f;
        int camelCol = 0xFF5D4037;

        for (int c = 0; c < 3; c++) {
            float cx = (caravanPos * width) - (c * 42f);
            float stride = (float) Math.sin(timeSec * 4.0f + c * 1.5f) * 6f;

            // Camel Body & Hump
            fillPaint.setColor(camelCol);
            rectA.set(cx - 14f, baseY - 24f, cx + 14f, baseY - 8f);
            canvas.drawRoundRect(rectA, 6f, 6f, fillPaint);

            // Hump
            canvas.drawCircle(cx, baseY - 26f, 8f, fillPaint);

            // Long Curved Neck & Head
            strokePaint.setColor(camelCol);
            strokePaint.setStrokeWidth(3.5f);
            canvas.drawLine(cx + 12f, baseY - 16f, cx + 22f, baseY - 35f, strokePaint);
            canvas.drawCircle(cx + 24f, baseY - 35f, 3.5f, fillPaint);

            // Stride Legs
            strokePaint.setStrokeWidth(2.5f);
            canvas.drawLine(cx - 8f, baseY - 8f, cx - 10f + stride, baseY + 6f, strokePaint);
            canvas.drawLine(cx + 8f, baseY - 8f, cx + 10f - stride, baseY + 6f, strokePaint);
        }
    }

    private void drawHeatMirage(Canvas canvas, int width, float horizonY, float timeSec) {
        miragePaint.setColor(0x25BAE6FD);

        for (int m = 0; m < 4; m++) {
            float my = horizonY + 10f + m * 8f;
            float sway = (float) Math.sin(timeSec * 4.0f + m) * 18f;

            rectA.set(width * 0.15f + sway, my, width * 0.85f + sway, my + 4f);
            canvas.drawRect(rectA, miragePaint);
        }
    }

    private void drawSandDustStorm(Canvas canvas, int width, int height, float timeSec, float dt, boolean isHaboob) {
        if (!particlesInit) initParticles(width, height);

        strokePaint.setColor(isHaboob ? 0x99D4A373 : 0x55E9C46A);
        strokePaint.setStrokeWidth(isHaboob ? 2.2f : 1.5f);

        float speedMult = isHaboob ? 850f : 450f;

        for (int i = 0; i < MAX_PARTICLES; i++) {
            partX[i] += dt * speedMult * partSpeed[i];
            partY[i] += (float) Math.sin(timeSec * 3f + i) * 45f * dt; // 1.18.5: per second (was 1.5 per frame at ~30 fps)

            if (partX[i] > width) {
                partX[i] = -20f;
                partY[i] = (float) (Math.random() * height);
            }
            canvas.drawLine(partX[i], partY[i], partX[i] + 28f, partY[i] + 2f, strokePaint);
        }
    }

    private void drawSaguaroAndYucca(Canvas canvas, int width, int height, float timeSec,
                                    int style, Integer customAccent) {
        float cx = width * 0.82f;
        float cy = height * 0.78f;
        float ch = height * 0.35f;

        int cactusCol = (customAccent != null) ? customAccent : 0xFF2D6A4F;

        // Main Trunk
        fillPaint.setColor(cactusCol);
        rectA.set(cx - 14f, cy - ch, cx + 14f, cy);
        canvas.drawRoundRect(rectA, 12f, 12f, fillPaint);

        // Left Arm
        pathA.reset();
        pathA.moveTo(cx - 10f, cy - ch * 0.55f);
        pathA.lineTo(cx - 38f, cy - ch * 0.55f);
        pathA.lineTo(cx - 38f, cy - ch * 0.80f);
        strokePaint.setColor(cactusCol);
        strokePaint.setStrokeWidth(16f);
        canvas.drawPath(pathA, strokePaint);

        // Right Arm
        pathB.reset();
        pathB.moveTo(cx + 10f, cy - ch * 0.40f);
        pathB.lineTo(cx + 35f, cy - ch * 0.40f);
        pathB.lineTo(cx + 35f, cy - ch * 0.68f);
        canvas.drawPath(pathB, strokePaint);

        // Yucca Rosette (Spiky succulent at base)
        strokePaint.setColor(0xFF52B788);
        strokePaint.setStrokeWidth(2.5f);
        float yx = width * 0.22f;
        float yy = height * 0.85f;
        for (int a = -60; a <= 60; a += 15) {
            float rad = (float) Math.toRadians(a - 90);
            canvas.drawLine(yx, yy, yx + (float) Math.cos(rad) * 28f, yy + (float) Math.sin(rad) * 28f, strokePaint);
        }
    }

    private void drawOasisPalms(Canvas canvas, int width, int height, float timeSec,
                               int style, Integer customAccent) {
        float px = width * 0.78f;
        float py = height * 0.80f;
        float ph = height * 0.38f;

        // Curved Palm Trunk
        strokePaint.setColor(0xFF4A2E1B);
        strokePaint.setStrokeWidth(14f);
        pathA.reset();
        pathA.moveTo(px, py);
        pathA.quadTo(px - 25f, py - ph * 0.5f, px - 15f, py - ph);
        canvas.drawPath(pathA, strokePaint);

        // Date Palm Fronds
        int leafCol = (customAccent != null) ? customAccent : 0xFF2D6A4F;
        strokePaint.setColor(leafCol);
        strokePaint.setStrokeWidth(3.0f);

        for (int a = -80; a <= 80; a += 20) {
            float rad = (float) Math.toRadians(a - 90 + Math.sin(timeSec * 2f + a) * 5f);
            float fx = (px - 15f) + (float) Math.cos(rad) * 65f;
            float fy = (py - ph) + (float) Math.sin(rad) * 65f + 15f;
            canvas.drawLine(px - 15f, py - ph, fx, fy, strokePaint);
        }
    }

    private void drawRollingTumbleweed(Canvas canvas, int width, int height, float horizonY, float dtSpeed) {
        if (!tumbleInit) {
            for (int t = 0; t < TUMBLE_COUNT; t++) {
                tumbleX[t] = (float) (Math.random() * width);
                tumbleY[t] = horizonY + (height - horizonY) * (0.50f + t * 0.18f);
                tumbleRot[t] = 0f;
            }
            tumbleInit = true;
        }

        strokePaint.setColor(0xFF8D6E63);
        strokePaint.setStrokeWidth(1.6f);

        for (int t = 0; t < TUMBLE_COUNT; t++) {
            tumbleX[t] += dtSpeed * (60f + t * 25f);
            tumbleRot[t] += dtSpeed * 180f;

            if (tumbleX[t] > width + 40f) {
                tumbleX[t] = -40f;
            }

            canvas.save();
            canvas.translate(tumbleX[t], tumbleY[t]);
            canvas.rotate(tumbleRot[t]);

            // Tangled ball of dry desert brush
            canvas.drawCircle(0, 0, 14f, strokePaint);
            canvas.drawLine(-12f, -8f, 12f, 8f, strokePaint);
            canvas.drawLine(-8f, 12f, 8f, -12f, strokePaint);
            canvas.drawLine(-14f, 0, 14f, 0, strokePaint);

            canvas.restore();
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

    private void drawRain(Canvas canvas, int width, int height, float timeSec, float dt) {
        if (!particlesInit) initParticles(width, height);

        strokePaint.setColor(0xCCBAE6FD);
        strokePaint.setStrokeWidth(2.2f);

        for (int i = 0; i < MAX_PARTICLES; i++) {
            partY[i] += dt * 750f * partSpeed[i];
            if (partY[i] > height) {
                partY[i] = -30f;
                partX[i] = (float) (Math.random() * width);
            }
            canvas.drawLine(partX[i], partY[i], partX[i] - 22f, partY[i] + 34f, strokePaint);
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

            float lx = width * 0.45f;
            pathA.reset();
            pathA.moveTo(lx, 0);
            pathA.lineTo(lx - 25f, height * 0.12f);
            pathA.lineTo(lx + 18f, height * 0.24f);
            pathA.lineTo(lx - 30f, height * 0.38f);
            pathA.lineTo(lx + 8f, height * 0.50f);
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
