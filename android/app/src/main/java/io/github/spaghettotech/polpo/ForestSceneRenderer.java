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
 * Ultra-detailed 2D Forest dynamic wallpaper renderer.
 * Features organic multi-layered trees (Taiga, Sakura, Oaks & Birches, Bamboo, Mythic),
 * rich forest floor with mossy mounds, roots, ferns, and mushrooms,
 * animated fauna (majestic stag with multi-point antlers, winding sparkling brook, or lush flora log),
 * atmospheric particles (fireflies, swirling leaves/petals, glowing spores, volumetric god-rays),
 * full weather support including violent storm with lightning,
 * and zero per-frame allocations.
 */
public class ForestSceneRenderer {

    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint starPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint cloudPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rayPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private final Path pathA = new Path();
    private final Path pathB = new Path();
    private final Path pathC = new Path();
    private final RectF rectA = new RectF();
    private final RectF rectB = new RectF();

    // Cached Shaders & State
    private int cachedW = -1, cachedH = -1;
    private int cachedWeather = -1, cachedStyle = -1;
    private Integer cachedSkyCol = null, cachedTreeCol = null, cachedFoliageCol = null;
    private LinearGradient cachedSkyGradient;
    private LinearGradient cachedFloorGradient;
    private LinearGradient cachedGodRayGradient;
    private RadialGradient cachedSunGlow;
    private RadialGradient cachedMoonGlow;

    // Particles (Fireflies / Petals / Spores)
    private static final int MAX_PARTICLES = 40;
    private final float[] pX = new float[MAX_PARTICLES];
    private final float[] pY = new float[MAX_PARTICLES];
    private final float[] pSpeed = new float[MAX_PARTICLES];
    private final float[] pPhase = new float[MAX_PARTICLES];
    private final float[] pSize = new float[MAX_PARTICLES];
    private boolean particlesInit = false;

    // Precipitation (Snow / Rain / Storm)
    private static final int MAX_WEATHER_PARTS = 90;
    private final float[] wX = new float[MAX_WEATHER_PARTS];
    private final float[] wY = new float[MAX_WEATHER_PARTS];
    private final float[] wSpeed = new float[MAX_WEATHER_PARTS];
    private boolean weatherInit = false;

    // Lightning for storm (weather == 4 or 5)
    private float lightningTimer = 0f;
    private float lightningAlpha = 0f;

    public ForestSceneRenderer() {
        fillPaint.setStyle(Paint.Style.FILL);
        strokePaint.setStyle(Paint.Style.STROKE);
        glowPaint.setStyle(Paint.Style.FILL);
        starPaint.setStyle(Paint.Style.FILL);
        cloudPaint.setStyle(Paint.Style.FILL);
        rayPaint.setStyle(Paint.Style.FILL);
    }

    private void checkRebuildShaders(int w, int h, int weather, int style,
                                     Integer customSky, Integer customTree, Integer customFoliage) {
        boolean dirty = (w != cachedW || h != cachedH || weather != cachedWeather || style != cachedStyle ||
                !equalsInt(customSky, cachedSkyCol) || !equalsInt(customTree, cachedTreeCol) || !equalsInt(customFoliage, cachedFoliageCol));

        if (!dirty) return;

        cachedW = w;
        cachedH = h;
        cachedWeather = weather;
        cachedStyle = style;
        cachedSkyCol = customSky;
        cachedTreeCol = customTree;
        cachedFoliageCol = customFoliage;

        // 1. Sky Gradient
        int skyTop, skyBot;
        if (customSky != null) {
            skyBot = customSky;
            skyTop = darken(customSky, 0.35f);
        } else if (weather == DynamicWallpaperRenderer.LWEATHER_SUNSET) { // 1: Tramonto Boschivo
            if (style == DynamicWallpaperRenderer.LSTYLE_SYNTHWAVE) {
                skyTop = 0xFF2A0845;
                skyBot = 0xFFFF007F;
            } else if (style == DynamicWallpaperRenderer.LSTYLE_CYBER) {
                skyTop = 0xFF0D0221;
                skyBot = 0xFFFF3864;
            } else {
                skyTop = 0xFF2D112C;
                skyBot = 0xFFFF7A45;
            }
        } else if (weather == DynamicWallpaperRenderer.LWEATHER_STARRY) { // 2: Notte Stellata
            skyTop = 0xFF030712;
            skyBot = (style == DynamicWallpaperRenderer.LSTYLE_CYBER) ? 0xFF06283D : 0xFF0C192C;
        } else if (weather == DynamicWallpaperRenderer.LWEATHER_SNOW) { // 3: Innevato
            skyTop = 0xFF1E293B;
            skyBot = 0xFF64748B;
        } else if (weather == DynamicWallpaperRenderer.LWEATHER_STORM) { // 4: Pioggia
            skyTop = 0xFF090D16;
            skyBot = 0xFF1E293B;
        } else if (weather == DynamicWallpaperRenderer.LWEATHER_AURORA) { // 5: Tempesta Violenta
            skyTop = 0xFF020408;
            skyBot = 0xFF0F172A;
        } else { // 0: Mattina con Raggi Solari
            if (style == DynamicWallpaperRenderer.LSTYLE_CYBER) {
                skyTop = 0xFF002244;
                skyBot = 0xFF00B4D8;
            } else {
                skyTop = 0xFF0F3A66;
                skyBot = 0xFF74B9FF;
            }
        }
        cachedSkyGradient = new LinearGradient(0, 0, 0, h * 0.70f, skyTop, skyBot, Shader.TileMode.CLAMP);

        // 2. Forest Floor Gradient
        float floorY = h * 0.68f;
        int floorTop, floorBot;
        if (customTree != null) {
            floorTop = darken(customTree, 0.45f);
            floorBot = darken(floorTop, 0.3f);
        } else if (style == DynamicWallpaperRenderer.LSTYLE_CYBER) {
            floorTop = 0xFF00382B;
            floorBot = 0xFF00140F;
        } else if (style == DynamicWallpaperRenderer.LSTYLE_SYNTHWAVE) {
            floorTop = 0xFF2A0845;
            floorBot = 0xFF100020;
        } else {
            if (weather == DynamicWallpaperRenderer.LWEATHER_SNOW) {
                floorTop = 0xFFE2E8F0;
                floorBot = 0xFF94A3B8;
            } else {
                floorTop = 0xFF1B4332; // Rich deep moss green
                floorBot = 0xFF081C15;
            }
        }
        cachedFloorGradient = new LinearGradient(0, floorY, 0, h, floorTop, floorBot, Shader.TileMode.CLAMP);

        // 3. Volumetric God Ray Gradient
        int rayColor = (weather == DynamicWallpaperRenderer.LWEATHER_SUNSET) ? 0x33FFB703 : 0x2AFFFBEB;
        if (weather == DynamicWallpaperRenderer.LWEATHER_STARRY) {
            rayColor = 0x187DD3FC;
        }
        cachedGodRayGradient = new LinearGradient(w * 0.25f, 0, w * 0.75f, h * 0.9f, rayColor, 0x00000000, Shader.TileMode.CLAMP);

        // 4. Celestial Glow
        float cx = w * 0.76f;
        float cy = h * 0.20f;
        float r = Math.min(w, h) * 0.088f;
        cachedSunGlow = new RadialGradient(cx, cy, r * 3.5f,
                new int[]{0xD0FFE082, 0x55FF9E00, 0x00FF9E00}, new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP);
        cachedMoonGlow = new RadialGradient(cx, cy, r * 3.0f,
                new int[]{0xA0E2E8F0, 0x2564748B, 0x00000000}, new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP);
    }

    public void draw(Canvas canvas, int width, int height, long timeMs, float dt,
                     int weather, int style, int treeType, int particles, int fauna, float speed,
                     Integer customSky, Integer customTree, Integer customFoliage,
                     ShootingStarSystem shootingStarSystem, AuroraRenderer auroraRenderer) {
        if (width <= 0 || height <= 0) return;

        float timeSec = (timeMs / 1000f) * speed;

        checkRebuildShaders(width, height, weather, style, customSky, customTree, customFoliage);

        // 1. Sky Background
        fillPaint.setShader(cachedSkyGradient);
        canvas.drawRect(0, 0, width, height, fillPaint);
        fillPaint.setShader(null);

        // 2. Stars for Night
        if (weather == DynamicWallpaperRenderer.LWEATHER_STARRY) {
            drawStars(canvas, width, height * 0.65f, timeSec);
            shootingStarSystem.updateAndDraw(canvas, width, (int) (height * 0.50f), dt, style, customFoliage);
        }

        // 3. Sun or Moon
        if (weather != DynamicWallpaperRenderer.LWEATHER_STORM && weather != DynamicWallpaperRenderer.LWEATHER_AURORA) {
            drawCelestial(canvas, width, height, weather, timeSec);
        }

        // 4. Layered Atmospheric Clouds / Fog
        drawAtmosphericClouds(canvas, width, height, timeSec, weather, style);

        // 5. Distant Silhouetted Mountain & Forest Ridges
        drawDistantMountainRidges(canvas, width, height, style);

        // 6. Forest Floor Base with Organic Undulating Hills
        drawForestFloor(canvas, width, height, weather);

        // 7. Midground Forest Trees (According to treeType)
        drawForestTrees(canvas, width, height, timeSec, style, treeType, weather, customTree, customFoliage);

        // 8. Volumetric God Rays (if particles == 3 or weather == 0)
        if (particles == 3 || weather == 0) {
            drawGodRays(canvas, width, height, timeSec);
        }

        // 9. Fauna / Scene Hero Element
        if (fauna == 0) {
            drawMajesticStag(canvas, width, height, timeSec, style);
        } else if (fauna == 1) {
            drawSparklingBrook(canvas, width, height, timeSec, style);
        } else if (fauna == 2) {
            drawMossyLogAndMushrooms(canvas, width, height, timeSec, style);
        }

        // 10. Foreground Framing Trees (Left & Right trunks with overhanging foliage)
        drawForegroundFraming(canvas, width, height, timeSec, style, treeType, customTree, customFoliage);

        // 11. Foreground Floor Flora (Ferns, Moss, Wildflowers)
        drawForegroundFlora(canvas, width, height, timeSec, style, weather);

        // 12. Particles System (Fireflies, Falling Petals/Leaves, Rising Spores)
        if (particles == 0) {
            drawFireflies(canvas, width, height, timeSec, style);
        } else if (particles == 1) {
            drawSwirlingPetalsOrLeaves(canvas, width, height, timeSec, dt * speed, treeType, customFoliage);
        } else if (particles == 2) {
            drawRisingSpores(canvas, width, height, timeSec, style);
        }

        // 13. Weather Precipitation (Snow, Rain, or Tempesta Violenta)
        if (weather == DynamicWallpaperRenderer.LWEATHER_SNOW) {
            drawSnow(canvas, width, height, timeSec, dt);
        } else if (weather == DynamicWallpaperRenderer.LWEATHER_STORM) {
            drawRain(canvas, width, height, timeSec, dt, false);
        } else if (weather == DynamicWallpaperRenderer.LWEATHER_AURORA) { // Repurposed as Tempesta Violenta!
            drawRain(canvas, width, height, timeSec, dt, true);
            drawLightning(canvas, width, height, dt, timeSec);
        }
    }

    private void drawStars(Canvas canvas, int width, float maxHeight, float timeSec) {
        starPaint.setColor(0xFFFFFFFF);
        for (int i = 0; i < 65; i++) {
            float sx = (i * 137.5f) % width;
            float sy = (i * 73.1f) % maxHeight;
            float tw = (float) (Math.sin(timeSec * 2.2f + i * 1.8f) * 0.5 + 0.5);
            starPaint.setAlpha((int) (tw * 190 + 65));
            canvas.drawCircle(sx, sy, 1.0f + (i % 3) * 0.8f, starPaint);
        }
    }

    private void drawCelestial(Canvas canvas, int width, int height, int weather, float timeSec) {
        boolean isNight = (weather == DynamicWallpaperRenderer.LWEATHER_STARRY);
        float cx = width * 0.76f;
        float cy = height * 0.18f;
        float r = Math.min(width, height) * 0.088f;

        if (isNight) {
            glowPaint.setShader(cachedMoonGlow);
            canvas.drawCircle(cx, cy, r * 3.0f, glowPaint);
            glowPaint.setShader(null);

            fillPaint.setColor(0xFFF1F5F9);
            canvas.drawCircle(cx, cy, r, fillPaint);

            // Shaded realistic craters
            fillPaint.setColor(0x2A334155);
            canvas.drawCircle(cx - r * 0.28f, cy - r * 0.22f, r * 0.24f, fillPaint);
            canvas.drawCircle(cx + r * 0.32f, cy + r * 0.16f, r * 0.28f, fillPaint);
            canvas.drawCircle(cx - r * 0.12f, cy + r * 0.35f, r * 0.19f, fillPaint);
        } else {
            glowPaint.setShader(cachedSunGlow);
            canvas.drawCircle(cx, cy, r * 3.5f, glowPaint);
            glowPaint.setShader(null);

            fillPaint.setColor((weather == DynamicWallpaperRenderer.LWEATHER_SUNSET) ? 0xFFFFB703 : 0xFFFFFBEB);
            canvas.drawCircle(cx, cy, r, fillPaint);
            fillPaint.setColor((weather == DynamicWallpaperRenderer.LWEATHER_SUNSET) ? 0xFFFFD166 : 0xFFFFFFFF);
            canvas.drawCircle(cx, cy, r * 0.75f, fillPaint);
        }
    }

    private void drawAtmosphericClouds(Canvas canvas, int width, int height, float timeSec, int weather, int style) {
        int cloudCol = (weather == DynamicWallpaperRenderer.LWEATHER_SUNSET) ? 0x44FF9E7D : 0x33CBD5E1;
        if (weather == DynamicWallpaperRenderer.LWEATHER_STORM || weather == DynamicWallpaperRenderer.LWEATHER_AURORA) {
            cloudCol = 0x661E293B;
        }
        cloudPaint.setColor(cloudCol);

        for (int i = 0; i < 4; i++) {
            float cx = ((i * 260f + timeSec * 16f) % (width + 380f)) - 190f;
            float cy = height * 0.16f + (i * 28f);
            float rw = 150f + (i * 30f);
            float rh = 36f + (i * 8f);

            rectA.set(cx - rw, cy - rh, cx + rw, cy + rh);
            canvas.drawOval(rectA, cloudPaint);
            rectA.set(cx - rw * 0.4f, cy - rh * 1.3f, cx + rw * 0.4f, cy + rh * 0.5f);
            canvas.drawOval(rectA, cloudPaint);
        }
    }

    private void drawDistantMountainRidges(Canvas canvas, int width, int height, int style) {
        fillPaint.setColor((style == DynamicWallpaperRenderer.LSTYLE_CYBER) ? 0x44001F18 : 0x330D2619);

        pathA.reset();
        pathA.moveTo(0, height * 0.70f);
        pathA.lineTo(0, height * 0.48f);
        pathA.cubicTo(width * 0.25f, height * 0.42f, width * 0.45f, height * 0.54f, width * 0.70f, height * 0.44f);
        pathA.cubicTo(width * 0.85f, height * 0.38f, width * 0.95f, height * 0.46f, width, height * 0.43f);
        pathA.lineTo(width, height * 0.70f);
        pathA.close();
        canvas.drawPath(pathA, fillPaint);

        // Distant pine tree crowns on ridge
        fillPaint.setColor((style == DynamicWallpaperRenderer.LSTYLE_CYBER) ? 0x55002D24 : 0x44143D27);
        for (int i = 0; i < 22; i++) {
            float rx = i * (width / 21f);
            float ry = height * 0.46f + (float) Math.sin(i * 1.7f) * (height * 0.05f);
            float treeH = 18f + (i % 3) * 8f;

            pathA.reset();
            pathA.moveTo(rx, ry - treeH);
            pathA.lineTo(rx - 8f, ry);
            pathA.lineTo(rx + 8f, ry);
            pathA.close();
            canvas.drawPath(pathA, fillPaint);
        }
    }

    private void drawForestFloor(Canvas canvas, int width, int height, int weather) {
        float floorY = height * 0.68f;

        fillPaint.setShader(cachedFloorGradient);
        pathA.reset();
        pathA.moveTo(0, height);
        pathA.lineTo(0, floorY + 25f);
        pathA.cubicTo(width * 0.30f, floorY - 20f, width * 0.65f, floorY + 45f, width, floorY + 10f);
        pathA.lineTo(width, height);
        pathA.close();
        canvas.drawPath(pathA, fillPaint);
        fillPaint.setShader(null);

        // Secondary undulating terrain mound
        fillPaint.setColor(darken(cachedFloorGradient != null ? 0xFF143728 : 0xFF0D2619, 0.85f));
        pathA.reset();
        pathA.moveTo(0, height);
        pathA.lineTo(0, height * 0.82f);
        pathA.cubicTo(width * 0.40f, height * 0.86f, width * 0.75f, height * 0.78f, width, height * 0.84f);
        pathA.lineTo(width, height);
        pathA.close();
        canvas.drawPath(pathA, fillPaint);
    }

    private final float[][] sakuraNodes = new float[6][4];

    private void drawForestTrees(Canvas canvas, int width, int height, float timeSec, int style,
                                 int treeType, int weather, Integer customTree, Integer customFoliage) {
        float floorY = height * 0.68f;

        if (treeType == 0) {
            // Taiga Pini: Majestic Evergreen Pines with layered needle branches
            int trunkCol = (customTree != null) ? customTree : 0xFF3D2314;
            int needleCol = (customFoliage != null) ? customFoliage : 0xFF0D472B;

            for (int i = 0; i < 5; i++) {
                float tx = width * (0.12f + i * 0.20f);
                float ty = floorY + (i % 2) * 35f;
                float th = height * 0.46f + (i % 3) * 45f;
                float trunkW = 16f + (i % 2) * 6f;

                // Thick textured trunk
                strokePaint.setColor(trunkCol);
                strokePaint.setStrokeWidth(trunkW);
                canvas.drawLine(tx, ty, tx, ty - th * 0.40f, strokePaint);

                // Tiered triangular pine boughs
                fillPaint.setColor(needleCol);
                int tiers = 7;
                float tierStep = (th * 0.82f) / tiers;

                for (int t = 0; t < tiers; t++) {
                    float bY = (ty - th) + t * tierStep;
                    float bW = 28f + t * 14f;
                    float sway = (float) Math.sin(timeSec * 2.0f + t * 0.8f + i) * (3f + t * 0.8f);

                    pathA.reset();
                    pathA.moveTo(tx + sway, bY - 18f);
                    pathA.lineTo(tx - bW + sway, bY + 16f);
                    pathA.lineTo(tx + bW + sway, bY + 16f);
                    pathA.close();
                    canvas.drawPath(pathA, fillPaint);

                    // Snow on boughs if winter
                    if (weather == DynamicWallpaperRenderer.LWEATHER_SNOW) {
                        fillPaint.setColor(0xEEFFFFFF);
                        pathB.reset();
                        pathB.moveTo(tx + sway, bY - 18f);
                        pathB.lineTo(tx - bW * 0.6f + sway, bY - 2f);
                        pathB.lineTo(tx + bW * 0.6f + sway, bY - 2f);
                        pathB.close();
                        canvas.drawPath(pathB, fillPaint);
                        fillPaint.setColor(needleCol);
                    }
                }
            }
        } else if (treeType == 1) {
            // Sakura: Japanese Cherry Blossom with spreading boughs & fluffy pink cloud canopy
            int trunkCol = (customTree != null) ? customTree : 0xFF2B1810;
            int pinkDark = (customFoliage != null) ? customFoliage : 0xFFE91E63;
            int pinkMid = 0xFFFF4081;
            int pinkLight = 0xFFFF80AB;

            float cx = width * 0.42f;
            float cy = floorY + 40f;

            // Grand gnarled curving trunk
            strokePaint.setColor(trunkCol);
            strokePaint.setStrokeWidth(32f);
            pathA.reset();
            pathA.moveTo(cx, cy);
            pathA.cubicTo(cx - 30f, cy - height * 0.18f, cx + 25f, cy - height * 0.32f, cx - 15f, cy - height * 0.45f);
            canvas.drawPath(pathA, strokePaint);

            // Major spreading branches
            strokePaint.setStrokeWidth(16f);
            canvas.drawLine(cx - 10f, cy - height * 0.30f, cx - width * 0.28f, cy - height * 0.40f, strokePaint);
            canvas.drawLine(cx + 8f, cy - height * 0.32f, cx + width * 0.32f, cy - height * 0.44f, strokePaint);
            strokePaint.setStrokeWidth(9f);
            canvas.drawLine(cx - width * 0.20f, cy - height * 0.38f, cx - width * 0.38f, cy - height * 0.48f, strokePaint);
            canvas.drawLine(cx + width * 0.22f, cy - height * 0.40f, cx + width * 0.40f, cy - height * 0.50f, strokePaint);

            // Layered lush cloud-like cherry blossom blobs (zero per-frame allocation)
            sakuraNodes[0][0] = cx - width * 0.30f; sakuraNodes[0][1] = cy - height * 0.44f; sakuraNodes[0][2] = 85f; sakuraNodes[0][3] = 55f;
            sakuraNodes[1][0] = cx - width * 0.15f; sakuraNodes[1][1] = cy - height * 0.50f; sakuraNodes[1][2] = 95f; sakuraNodes[1][3] = 65f;
            sakuraNodes[2][0] = cx;                 sakuraNodes[2][1] = cy - height * 0.54f; sakuraNodes[2][2] = 110f; sakuraNodes[2][3] = 75f;
            sakuraNodes[3][0] = cx + width * 0.18f; sakuraNodes[3][1] = cy - height * 0.52f; sakuraNodes[3][2] = 100f; sakuraNodes[3][3] = 70f;
            sakuraNodes[4][0] = cx + width * 0.32f; sakuraNodes[4][1] = cy - height * 0.46f; sakuraNodes[4][2] = 90f; sakuraNodes[4][3] = 60f;
            sakuraNodes[5][0] = cx - 20f;           sakuraNodes[5][1] = cy - height * 0.40f; sakuraNodes[5][2] = 80f; sakuraNodes[5][3] = 50f;

            for (float[] node : sakuraNodes) {
                float nx = node[0];
                float ny = node[1];
                float nw = node[2];
                float nh = node[3];

                fillPaint.setColor(pinkDark);
                rectA.set(nx - nw, ny - nh, nx + nw, ny + nh);
                canvas.drawOval(rectA, fillPaint);

                fillPaint.setColor(pinkMid);
                rectA.set(nx - nw * 0.85f, ny - nh * 0.9f, nx + nw * 0.85f, ny + nh * 0.7f);
                canvas.drawOval(rectA, fillPaint);

                fillPaint.setColor(pinkLight);
                rectA.set(nx - nw * 0.60f, ny - nh * 1.0f, nx + nw * 0.60f, ny + nh * 0.3f);
                canvas.drawOval(rectA, fillPaint);
            }
        } else if (treeType == 2) {
            // Betulle & Querce: Massive Ancient Oak + Silver Paper Birches
            int oakTrunk = (customTree != null) ? customTree : 0xFF3E1F0A;
            int oakLeaves = (customFoliage != null) ? customFoliage : 0xFF2D6A4F;

            // 1. Massive Ancient Oak on Left
            strokePaint.setColor(oakTrunk);
            strokePaint.setStrokeWidth(38f);
            pathA.reset();
            pathA.moveTo(width * 0.18f, floorY + 50f);
            pathA.cubicTo(width * 0.22f, floorY - height * 0.15f, width * 0.12f, floorY - height * 0.30f, width * 0.20f, floorY - height * 0.46f);
            canvas.drawPath(pathA, strokePaint);

            strokePaint.setStrokeWidth(18f);
            canvas.drawLine(width * 0.17f, floorY - height * 0.28f, width * 0.38f, floorY - height * 0.40f, strokePaint);
            canvas.drawLine(width * 0.15f, floorY - height * 0.35f, 0f, floorY - height * 0.42f, strokePaint);

            // Oak Crown
            fillPaint.setColor(darken(oakLeaves, 0.75f));
            rectA.set(-20f, floorY - height * 0.60f, width * 0.46f, floorY - height * 0.28f);
            canvas.drawOval(rectA, fillPaint);
            fillPaint.setColor(oakLeaves);
            rectA.set(20f, floorY - height * 0.58f, width * 0.42f, floorY - height * 0.32f);
            canvas.drawOval(rectA, fillPaint);
            fillPaint.setColor(0xFF52B788);
            rectA.set(width * 0.10f, floorY - height * 0.59f, width * 0.34f, floorY - height * 0.38f);
            canvas.drawOval(rectA, fillPaint);

            // 2. Silver Birches on Right
            for (int b = 0; b < 3; b++) {
                float bx = width * (0.64f + b * 0.14f);
                float by = floorY + 30f + b * 15f;
                float bh = height * 0.48f + b * 25f;

                strokePaint.setColor(0xFFF8FAFC);
                strokePaint.setStrokeWidth(12f);
                canvas.drawLine(bx, by, bx, by - bh, strokePaint);

                // Black horizontal bark lenticels
                strokePaint.setColor(0xFF0F172A);
                strokePaint.setStrokeWidth(2.2f);
                for (float y = by - bh * 0.9f; y < by; y += 22f) {
                    canvas.drawLine(bx - 6f, y, bx + 6f, y, strokePaint);
                }

                // Golden birch leaf canopy
                fillPaint.setColor(0xFFD97706);
                rectA.set(bx - 42f, by - bh - 25f, bx + 42f, by - bh + 60f);
                canvas.drawOval(rectA, fillPaint);
                fillPaint.setColor(0xFFF59E0B);
                rectA.set(bx - 32f, by - bh - 20f, bx + 32f, by - bh + 45f);
                canvas.drawOval(rectA, fillPaint);
            }
        } else if (treeType == 3) {
            // Bambù Orientale: Elegant Jointed Stalks with Lanceolate Leaf Sprays
            int stalkCol = (customTree != null) ? customTree : 0xFF15803D;
            int leafCol = (customFoliage != null) ? customFoliage : 0xFF22C55E;

            for (int b = 0; b < 16; b++) {
                float bx = width * (0.05f + b * 0.062f);
                float by = floorY + 60f;
                float bh = height * 0.58f + (b % 4) * 35f;
                float sway = (float) Math.sin(timeSec * 2.2f + b * 0.7f) * 18f;

                // Culm stalk
                strokePaint.setColor(stalkCol);
                strokePaint.setStrokeWidth(8.5f);
                pathA.reset();
                pathA.moveTo(bx, by);
                pathA.quadTo(bx + sway * 0.4f, by - bh * 0.5f, bx + sway, by - bh);
                canvas.drawPath(pathA, strokePaint);

                // Joint rings & leaves
                strokePaint.setColor(0xFF14532D);
                strokePaint.setStrokeWidth(2.8f);
                fillPaint.setColor(leafCol);

                for (float f = 0.20f; f < 0.98f; f += 0.12f) {
                    float ny = by - bh * f;
                    float nx = bx + sway * f;
                    canvas.drawLine(nx - 7f, ny, nx + 7f, ny, strokePaint);

                    if (f > 0.40f) {
                        pathB.reset();
                        pathB.moveTo(nx + 6f, ny);
                        pathB.quadTo(nx + 28f, ny - 10f, nx + 38f + sway * 0.2f, ny - 4f);
                        pathB.quadTo(nx + 24f, ny + 6f, nx + 6f, ny);
                        pathB.close();
                        canvas.drawPath(pathB, fillPaint);
                    }
                }
            }
        } else if (treeType == 4) {
            // Alberi Magici Eterei: Great Sacred Tree with glowing cascading bioluminescent tendrils
            int trunkCol = (customTree != null) ? customTree : 0xFF1E1B4B;
            int tendrilCol = (customFoliage != null) ? customFoliage : 0xFF00F5D4;

            float cx = width * 0.50f;
            float cy = floorY + 50f;

            strokePaint.setColor(trunkCol);
            strokePaint.setStrokeWidth(42f);
            canvas.drawLine(cx, cy, cx, cy - height * 0.42f, strokePaint);

            strokePaint.setStrokeWidth(16f);
            canvas.drawLine(cx, cy - height * 0.38f, cx - width * 0.35f, cy - height * 0.48f, strokePaint);
            canvas.drawLine(cx, cy - height * 0.38f, cx + width * 0.35f, cy - height * 0.48f, strokePaint);

            // Cascading glowing tendrils
            strokePaint.setColor(tendrilCol);
            strokePaint.setStrokeWidth(2.5f);

            for (int v = 0; v < 30; v++) {
                float vx = cx - width * 0.40f + v * (width * 0.80f / 29f);
                float vy = cy - height * 0.48f + (float) Math.sin(v * 0.9f) * 16f;
                float vh = height * 0.32f + (v % 5) * 25f;
                float sway = (float) Math.sin(timeSec * 2.5f + v * 0.7f) * 18f;

                pathA.reset();
                pathA.moveTo(vx, vy);
                pathA.quadTo(vx + sway * 0.5f, vy + vh * 0.55f, vx + sway, vy + vh);
                canvas.drawPath(pathA, strokePaint);

                // Luminous teardrop pearls
                fillPaint.setColor(0xFFFFFFFF);
                canvas.drawCircle(vx + sway, vy + vh, 2.5f, fillPaint);
            }
        }
    }

    private void drawGodRays(Canvas canvas, int width, int height, float timeSec) {
        rayPaint.setShader(cachedGodRayGradient);

        for (int r = 0; r < 5; r++) {
            float pulse = (float) (Math.sin(timeSec * 1.5f + r * 1.2f) * 0.35 + 0.65);
            rayPaint.setAlpha((int) (pulse * 180));

            float topX = width * (0.10f + r * 0.18f);
            float botX = topX + width * 0.32f;

            pathA.reset();
            pathA.moveTo(topX, 0);
            pathA.lineTo(topX + 65f, 0);
            pathA.lineTo(botX + 130f, height);
            pathA.lineTo(botX, height);
            pathA.close();
            canvas.drawPath(pathA, rayPaint);
        }
        rayPaint.setShader(null);
    }

    private void drawMajesticStag(Canvas canvas, int width, int height, float timeSec, int style) {
        float sx = width * 0.64f;
        float sy = height * 0.73f;
        float breath = (float) (Math.sin(timeSec * 2.2f) * 2.4f);

        int stagCol = (style == DynamicWallpaperRenderer.LSTYLE_CYBER) ? 0xFF00ADB5 : 0xFF78350F;
        fillPaint.setColor(stagCol);

        // Body torso
        pathA.reset();
        pathA.moveTo(sx - 28f, sy - 30f + breath);
        pathA.quadTo(sx, sy - 36f + breath, sx + 28f, sy - 28f + breath);
        pathA.quadTo(sx + 26f, sy - 10f, sx, sy - 8f);
        pathA.quadTo(sx - 26f, sy - 10f, sx - 28f, sy - 30f + breath);
        pathA.close();
        canvas.drawPath(pathA, fillPaint);

        // Jointed Legs
        strokePaint.setColor(stagCol);
        strokePaint.setStrokeWidth(4.0f);
        canvas.drawLine(sx - 20f, sy - 10f, sx - 22f, sy + 2f, strokePaint);
        canvas.drawLine(sx - 12f, sy - 10f, sx - 11f, sy + 2f, strokePaint);
        canvas.drawLine(sx + 16f, sy - 10f, sx + 20f, sy + 2f, strokePaint);
        canvas.drawLine(sx + 24f, sy - 10f, sx + 28f, sy + 2f, strokePaint);

        // Muscular Neck
        pathA.reset();
        pathA.moveTo(sx - 22f, sy - 28f + breath);
        pathA.quadTo(sx - 26f, sy - 44f, sx - 35f, sy - 60f);
        pathA.lineTo(sx - 24f, sy - 62f);
        pathA.quadTo(sx - 15f, sy - 44f, sx - 11f, sy - 28f + breath);
        pathA.close();
        canvas.drawPath(pathA, fillPaint);

        // Head & Muzzle
        pathA.reset();
        pathA.moveTo(sx - 35f, sy - 60f);
        pathA.lineTo(sx - 48f, sy - 62f);
        pathA.lineTo(sx - 46f, sy - 68f);
        pathA.lineTo(sx - 28f, sy - 70f);
        pathA.lineTo(sx - 24f, sy - 62f);
        pathA.close();
        canvas.drawPath(pathA, fillPaint);

        // Ears
        pathA.reset();
        pathA.moveTo(sx - 26f, sy - 70f);
        pathA.lineTo(sx - 22f, sy - 80f);
        pathA.lineTo(sx - 18f, sy - 69f);
        pathA.close();
        canvas.drawPath(pathA, fillPaint);

        // Majestic 12-Tined Antlers
        strokePaint.setColor(0xFFF1F5F9);
        strokePaint.setStrokeWidth(2.8f);

        // Left Antler Beam
        canvas.drawLine(sx - 30f, sy - 70f, sx - 45f, sy - 100f, strokePaint);
        canvas.drawLine(sx - 34f, sy - 78f, sx - 48f, sy - 80f, strokePaint);
        canvas.drawLine(sx - 39f, sy - 88f, sx - 52f, sy - 92f, strokePaint);
        canvas.drawLine(sx - 43f, sy - 95f, sx - 38f, sy - 104f, strokePaint);

        // Right Antler Beam
        canvas.drawLine(sx - 27f, sy - 70f, sx - 15f, sy - 100f, strokePaint);
        canvas.drawLine(sx - 24f, sy - 78f, sx - 10f, sy - 80f, strokePaint);
        canvas.drawLine(sx - 19f, sy - 88f, sx - 8f, sy - 92f, strokePaint);
        canvas.drawLine(sx - 17f, sy - 95f, sx - 22f, sy - 104f, strokePaint);
    }

    private void drawSparklingBrook(Canvas canvas, int width, int height, float timeSec, int style) {
        float startX = width * 0.18f;
        float groundY = height * 0.70f;

        // Winding water channel
        fillPaint.setColor((style == DynamicWallpaperRenderer.LSTYLE_CYBER) ? 0xFF00ADB5 : 0xFF0284C7);
        pathA.reset();
        pathA.moveTo(startX, groundY);
        pathA.cubicTo(width * 0.38f, groundY + 35f, width * 0.22f, height * 0.88f, width * 0.48f, height);
        pathA.lineTo(width * 0.80f, height);
        pathA.cubicTo(width * 0.48f, height * 0.88f, width * 0.58f, groundY + 35f, startX + 55f, groundY);
        pathA.close();
        canvas.drawPath(pathA, fillPaint);

        // River stones along edges
        fillPaint.setColor(0xFF334155);
        for (int s = 0; s < 14; s++) {
            float sy = groundY + s * (height * 0.30f / 13f);
            float sx = (width * 0.28f) + (float) Math.sin(s * 0.9f) * 75f;
            rectA.set(sx - 12f, sy - 7f, sx + 12f, sy + 7f);
            canvas.drawOval(rectA, fillPaint);
        }

        // Shimmering water ripples
        strokePaint.setColor(0xEEFFFFFF);
        strokePaint.setStrokeWidth(2.2f);
        for (int r = 0; r < 10; r++) {
            float ry = groundY + 16f + r * 24f;
            float sway = (float) Math.sin(timeSec * 5.0f + r * 1.5f) * 18f;
            float rx = width * 0.35f + (r * 14f) + sway;
            canvas.drawLine(rx - 25f, ry, rx + 25f, ry, strokePaint);
        }
    }

    private void drawMossyLogAndMushrooms(Canvas canvas, int width, int height, float timeSec, int style) {
        float lx = width * 0.38f;
        float ly = height * 0.74f;

        // Fallen mossy log trunk
        fillPaint.setColor(0xFF3E1F0A);
        rectA.set(lx - 100f, ly - 16f, lx + 100f, ly + 16f);
        canvas.drawRoundRect(rectA, 10f, 10f, fillPaint);

        // Velvet green moss top coating
        fillPaint.setColor(0xFF15803D);
        rectA.set(lx - 95f, ly - 18f, lx + 95f, ly - 6f);
        canvas.drawRoundRect(rectA, 8f, 8f, fillPaint);

        // Shelf fungi
        fillPaint.setColor(0xFFD97706);
        rectA.set(lx - 50f, ly + 2f, lx - 26f, ly + 10f);
        canvas.drawOval(rectA, fillPaint);
        rectA.set(lx + 35f, ly - 2f, lx + 60f, ly + 6f);
        canvas.drawOval(rectA, fillPaint);

        // Fly Agaric Mushrooms (Amanita muscaria)
        for (int m = 0; m < 4; m++) {
            float mx = lx - 75f + m * 26f;
            float my = ly + 18f;

            // White Stipe
            fillPaint.setColor(0xFFF8FAFC);
            canvas.drawRect(mx - 3.5f, my - 14f, mx + 3.5f, my, fillPaint);

            // Red Cap
            fillPaint.setColor(0xFFDC2626);
            rectA.set(mx - 12f, my - 25f, mx + 12f, my - 8f);
            canvas.drawOval(rectA, fillPaint);

            // White Dots
            fillPaint.setColor(0xFFFFFFFF);
            canvas.drawCircle(mx - 5f, my - 18f, 1.8f, fillPaint);
            canvas.drawCircle(mx + 5f, my - 17f, 2.0f, fillPaint);
            canvas.drawCircle(mx, my - 21f, 1.6f, fillPaint);
        }
    }

    private void drawForegroundFraming(Canvas canvas, int width, int height, float timeSec,
                                      int style, int treeType, Integer customTree, Integer customFoliage) {
        int trunkCol = (customTree != null) ? customTree : 0xFF2A150A;
        int leafCol = (customFoliage != null) ? customFoliage : 0xFF14532D;

        strokePaint.setColor(trunkCol);

        // Left foreground trunk frame
        strokePaint.setStrokeWidth(55f);
        canvas.drawLine(-15f, height, width * 0.08f, 0, strokePaint);

        // Right foreground trunk frame
        strokePaint.setStrokeWidth(48f);
        canvas.drawLine(width + 15f, height, width * 0.92f, 0, strokePaint);

        // Overhanging lush foliage canopy at top
        fillPaint.setColor(darken(leafCol, 0.70f));
        rectA.set(-50f, -40f, width * 0.45f, height * 0.18f);
        canvas.drawOval(rectA, fillPaint);
        rectA.set(width * 0.55f, -40f, width + 50f, height * 0.20f);
        canvas.drawOval(rectA, fillPaint);

        fillPaint.setColor(leafCol);
        rectA.set(-30f, -30f, width * 0.40f, height * 0.15f);
        canvas.drawOval(rectA, fillPaint);
        rectA.set(width * 0.60f, -30f, width + 30f, height * 0.16f);
        canvas.drawOval(rectA, fillPaint);
    }

    private void drawForegroundFlora(Canvas canvas, int width, int height, float timeSec, int style, int weather) {
        if (weather == DynamicWallpaperRenderer.LWEATHER_SNOW) return;

        strokePaint.setColor(0xFF16A34A);
        strokePaint.setStrokeWidth(2.2f);

        // Fern fronds radiating from forest floor
        for (int f = 0; f < 8; f++) {
            float fx = (f * (width / 7f)) + 15f;
            float fy = height * 0.85f + (f % 3) * 20f;
            float sway = (float) Math.sin(timeSec * 2.0f + f) * 12f;

            pathA.reset();
            pathA.moveTo(fx, fy);
            pathA.quadTo(fx + 12f + sway * 0.5f, fy - 30f, fx + 24f + sway, fy - 52f);
            canvas.drawPath(pathA, strokePaint);
        }

        // Wildflowers
        fillPaint.setColor(0xFFFFD166);
        for (int w = 0; w < 12; w++) {
            float wx = (w * 87.3f) % width;
            float wy = height * 0.82f + (w % 4) * 25f;
            canvas.drawCircle(wx, wy, 3.2f, fillPaint);
        }
    }

    private void drawFireflies(Canvas canvas, int width, int height, float timeSec, int style) {
        if (!particlesInit) initParticles(width, height);

        for (int i = 0; i < 28; i++) {
            float fx = (pX[i] + (float) Math.sin(timeSec * 1.6f + pPhase[i]) * 50f) % width;
            if (fx < 0) fx += width;
            float fy = (pY[i] + (float) Math.cos(timeSec * 1.3f + pPhase[i]) * 40f) % (height * 0.88f);
            if (fy < 0) fy += (height * 0.88f);

            float pulse = (float) (Math.sin(timeSec * 4.2f + pPhase[i]) * 0.5 + 0.5);

            glowPaint.setColor(Color.argb((int) (pulse * 95), 167, 243, 208));
            canvas.drawCircle(fx, fy, 11f * pulse + 4f, glowPaint);

            fillPaint.setColor(Color.argb((int) (pulse * 235 + 20), 254, 240, 138));
            canvas.drawCircle(fx, fy, 2.8f, fillPaint);
        }
    }

    private void drawSwirlingPetalsOrLeaves(Canvas canvas, int width, int height, float timeSec,
                                           float dtSpeed, int treeType, Integer customFoliage) {
        if (!particlesInit) initParticles(width, height);

        boolean isSakura = (treeType == 1);
        int col = isSakura ? 0xFFFF80AB : (customFoliage != null ? customFoliage : 0xFFF59E0B);
        fillPaint.setColor(col);

        for (int i = 0; i < 32; i++) {
            pY[i] += dtSpeed * 60f * pSpeed[i];
            pX[i] += dtSpeed * 45f + (float) Math.sin(timeSec * 2.8f + i) * 2.5f;

            if (pY[i] > height) {
                pY[i] = -20f;
                pX[i] = (float) (Math.random() * width);
            }
            if (pX[i] > width) {
                pX[i] = -20f;
            }

            float rot = (timeSec * 3.2f + i) % 6.28f;
            float rw = 5.0f + (float) Math.sin(rot) * 2.8f;
            float rh = 3.2f + (float) Math.cos(rot) * 1.8f;

            rectA.set(pX[i] - rw, pY[i] - rh, pX[i] + rw, pY[i] + rh);
            canvas.drawOval(rectA, fillPaint);
        }
    }

    private void drawRisingSpores(Canvas canvas, int width, int height, float timeSec, int style) {
        if (!particlesInit) initParticles(width, height);

        fillPaint.setStyle(Paint.Style.FILL);
        for (int i = 0; i < 32; i++) {
            float sy = (pY[i] - timeSec * 35f * pSpeed[i]) % height;
            if (sy < 0) sy += height;
            float sx = (pX[i] + (float) Math.sin(timeSec * 2.0f + i) * 35f) % width;
            if (sx < 0) sx += width;

            float pulse = (float) (Math.sin(timeSec * 3.2f + i) * 0.5 + 0.5);
            fillPaint.setColor(Color.argb((int) (pulse * 190 + 40), 56, 189, 248));
            canvas.drawCircle(sx, sy, 2.4f + pulse * 2.0f, fillPaint);
        }
    }

    private void drawSnow(Canvas canvas, int width, int height, float timeSec, float dt) {
        if (!weatherInit) initWeather(width, height);

        fillPaint.setColor(0xEEFFFFFF);
        for (int i = 0; i < MAX_WEATHER_PARTS; i++) {
            wY[i] += dt * 65f * wSpeed[i];
            wX[i] += (float) Math.sin(timeSec * 2.2f + i) * 42f * dt; // 1.18.5: per second (was 1.4 per frame at ~30 fps)

            if (wY[i] > height) {
                wY[i] = -12f;
                wX[i] = (float) (Math.random() * width);
            }
            canvas.drawCircle(wX[i], wY[i], 1.8f + (i % 3) * 1.1f, fillPaint);
        }
    }

    private void drawRain(Canvas canvas, int width, int height, float timeSec, float dt, boolean isViolent) {
        if (!weatherInit) initWeather(width, height);

        strokePaint.setColor(isViolent ? 0xCCBAE6FD : 0x8894A3B8);
        strokePaint.setStrokeWidth(isViolent ? 2.2f : 1.6f);

        float fallSpeed = isViolent ? 750f : 500f;
        float slant = isViolent ? 18f : 8f;
        float streakLen = isViolent ? 32f : 20f;

        for (int i = 0; i < MAX_WEATHER_PARTS; i++) {
            wY[i] += dt * fallSpeed * wSpeed[i];
            if (wY[i] > height) {
                wY[i] = -30f;
                wX[i] = (float) (Math.random() * width);
            }
            canvas.drawLine(wX[i], wY[i], wX[i] - slant, wY[i] + streakLen, strokePaint);
        }
    }

    private void drawLightning(Canvas canvas, int width, int height, float dt, float timeSec) {
        lightningTimer += dt;
        if (lightningTimer > 3.8f) {
            lightningTimer = 0f;
            lightningAlpha = 1.0f;
        }

        if (lightningAlpha > 0.05f) {
            lightningAlpha = Math.max(0f, lightningAlpha - dt * 2.8f);
            if (lightningAlpha <= 0f) return;

            // Bright screen illumination flash
            fillPaint.setColor(Color.argb((int) (lightningAlpha * 160), 255, 255, 255));
            canvas.drawRect(0, 0, width, height, fillPaint);

            // Forked lightning bolt
            strokePaint.setColor(Color.argb((int) (lightningAlpha * 255), 255, 255, 255));
            strokePaint.setStrokeWidth(3.5f);

            float lx = width * 0.45f;
            pathA.reset();
            pathA.moveTo(lx, 0);
            pathA.lineTo(lx - 25f, height * 0.12f);
            pathA.lineTo(lx + 15f, height * 0.22f);
            pathA.lineTo(lx - 35f, height * 0.38f);
            pathA.lineTo(lx + 5f, height * 0.52f);
            canvas.drawPath(pathA, strokePaint);

            // Fork branch
            strokePaint.setStrokeWidth(2.0f);
            pathB.reset();
            pathB.moveTo(lx - 25f, height * 0.12f);
            pathB.lineTo(lx - 60f, height * 0.25f);
            canvas.drawPath(pathB, strokePaint);
        }
    }

    private void initParticles(int width, int height) {
        for (int i = 0; i < MAX_PARTICLES; i++) {
            pX[i] = (float) (Math.random() * width);
            pY[i] = (float) (Math.random() * height);
            pSpeed[i] = 0.8f + (float) Math.random() * 0.9f;
            pPhase[i] = (float) (Math.random() * 6.28);
            pSize[i] = 2.0f + (float) Math.random() * 2.5f;
        }
        particlesInit = true;
    }

    private void initWeather(int width, int height) {
        for (int i = 0; i < MAX_WEATHER_PARTS; i++) {
            wX[i] = (float) (Math.random() * width);
            wY[i] = (float) (Math.random() * height);
            wSpeed[i] = 1.0f + (float) Math.random() * 1.6f;
        }
        weatherInit = true;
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
