package io.github.spaghettotech.polpo;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import io.github.spaghettotech.polpo.MoonPhaseCalculator;
import io.github.spaghettotech.polpo.MoonPhaseCalculator.MoonData;

/**
 * High-performance rendering engine for Polpo Launcher dynamic wallpapers:
 * - Dynamic Weather Wallpaper (real-time weather, day/night cycle, rain/sun/storm/fog/snow)
 * - 3D Rotating Moon Phase Wallpaper (astronomical phase terminator + continuous axial rotation)
 */
public class DynamicWallpaperRenderer {

    public static final int TYPE_WEATHER = 0;
    public static final int TYPE_MOON = 1;
    public static final int TYPE_SEA = 2;
    public static final int TYPE_MOUNTAINS = 3;
    public static final int TYPE_FOREST = 4;
    public static final int TYPE_DESERT = 5;
    public static final int TYPE_CLIFF_LIGHTHOUSE = 6;

    // Landscape Weather
    public static final int LWEATHER_CLEAR = 0;        // Sereno Soleggiato
    public static final int LWEATHER_SUNSET = 1;       // Tramonto Dorato
    public static final int LWEATHER_STARRY = 2;       // Notte Stellata & Stelle Cadenti
    public static final int LWEATHER_SNOW = 3;         // Paesaggio Innevato
    public static final int LWEATHER_STORM = 4;        // Pioggia & Temporale
    public static final int LWEATHER_AURORA = 5;       // Aurora Boreale

    // Landscape Visual Styles
    public static final int LSTYLE_NATURAL = 0;        // Naturale Realistico
    public static final int LSTYLE_CYBER = 1;          // Cyberpunk Neon
    public static final int LSTYLE_SYNTHWAVE = 2;      // Retro Synthwave 80s
    public static final int LSTYLE_MINIMAL = 3;        // Minimalist Dark

    // Weather Visual Styles
    public static final int WEATHER_STYLE_CYBER = 0;       // Terminal Neon Cyberpunk
    public static final int WEATHER_STYLE_NATURAL = 1;     // Realistic Atmospheric
    public static final int WEATHER_STYLE_SYNTHWAVE = 2;   // 80s Retro Synthwave
    public static final int WEATHER_STYLE_MINIMAL = 3;     // Sleek Monochrome Dark

    // Weather Time Cycle
    public static final int WEATHER_CYCLE_AUTO = 0;
    public static final int WEATHER_CYCLE_FORCE_DAY = 1;
    public static final int WEATHER_CYCLE_FORCE_NIGHT = 2;

    // Moon Tints
    public static final int MOON_TINT_SILVER = 0;          // Classic Pearl Silver
    public static final int MOON_TINT_GREEN = 1;           // Terminal Neon Green (0x00FF88)
    public static final int MOON_TINT_CYAN = 2;            // Cyber Ice Cyan
    public static final int MOON_TINT_BLOOD = 3;           // Blood Moon Crimson
    public static final int MOON_TINT_AMETHYST = 4;        // Cyber Amethyst Purple

    // Moon Rotation Speeds
    public static final int MOON_SPEED_ZEN = 0;            // Ultra slow (0.04 rad/s)
    public static final int MOON_SPEED_NORMAL = 1;         // Smooth visible (0.12 rad/s)
    public static final int MOON_SPEED_FAST = 2;           // Orbit fast (0.28 rad/s)
    public static final int MOON_SPEED_PAUSED = 3;         // 0 rad/s

    // Moon Detail Levels
    public static final int MOON_DETAIL_CYBER = 0;         // Futuristic Vector lines
    public static final int MOON_DETAIL_SHADED = 1;        // Smooth Shaded Basins
    public static final int MOON_DETAIL_MINIMAL = 2;       // Clean Minimalist

    private int currentType = TYPE_WEATHER;

    // ── Weather State ──────────────────────────────────────────────────────────
    private int weatherCode = 0;                           // WMO code (0=clear, etc.)
    private float weatherTemp = 20.0f;
    private boolean isDay = true;
    private int weatherStyle = WEATHER_STYLE_CYBER;
    private float weatherSpeed = 1.0f;
    private int weatherParticleDensity = 1;                // 0=low, 1=medium, 2=high
    private int weatherCycleMode = WEATHER_CYCLE_AUTO;
    private boolean weatherShowHud = true;
    private int hudTextColor = 0xFFE8E8E8;                 // follows the launcher text colour
    private double currentLatitude = 45.0;                 // default mid-latitude
    private Integer customWeatherSkyColor = null;
    private Integer customWeatherRainColor = null;

    // ── Moon State ─────────────────────────────────────────────────────────────
    private int moonTint = MOON_TINT_SILVER;
    private Integer customMoonColor = null;
    private int moonSpeed = MOON_SPEED_NORMAL;
    private int moonDetail = MOON_DETAIL_CYBER;
    private boolean moonShowRings = true;
    private boolean moonShowStars = true;
    private boolean moonShowHud = true;
    private float moonRotationAngle = 0.0f;                // continuously updated (radians)
    private MoonPhaseCalculator.MoonData currentMoonData = null;

    // ── Shared Landscape Systems & Renderers ──────────────────────────────────
    private final ShootingStarSystem shootingStarSystem = new ShootingStarSystem();
    private final AuroraRenderer auroraRenderer = new AuroraRenderer();
    private final SeaSceneRenderer seaRenderer = new SeaSceneRenderer();
    private final MountainsSceneRenderer mountainsRenderer = new MountainsSceneRenderer();
    private final ForestSceneRenderer forestRenderer = new ForestSceneRenderer();
    private final DesertSceneRenderer desertRenderer = new DesertSceneRenderer();
    private final CliffLighthouseSceneRenderer cliffRenderer = new CliffLighthouseSceneRenderer();

    // ── Sea State ──────────────────────────────────────────────────────────────
    private int seaWeather = LWEATHER_CLEAR;
    private int seaStyle = LSTYLE_NATURAL;
    private int seaPlants = 0;
    private int seaWaves = 1;
    private int seaSpecial = 0;
    private float seaSpeed = 1.0f;
    private Integer customSeaSkyColor = null;
    private Integer customSeaWaterColor = null;
    private Integer customSeaAccentColor = null;

    // ── Mountains State ────────────────────────────────────────────────────────
    private int mountainsWeather = LWEATHER_CLEAR;
    private int mountainsStyle = LSTYLE_NATURAL;
    private int mountainsPlants = 0;
    private int mountainsSpecial = 0;
    private boolean mountainsFog = true;
    private float mountainsSpeed = 1.0f;
    private Integer customMountainsSkyColor = null;
    private Integer customMountainsRockColor = null;
    private Integer customMountainsSnowColor = null;

    // ── Forest State ───────────────────────────────────────────────────────────
    private int forestWeather = LWEATHER_CLEAR;
    private int forestStyle = LSTYLE_NATURAL;
    private int forestTrees = 0;
    private int forestParticles = 0;
    private int forestFauna = 0;
    private float forestSpeed = 1.0f;
    private Integer customForestSkyColor = null;
    private Integer customForestTreeColor = null;
    private Integer customForestFoliageColor = null;

    // ── Desert State ───────────────────────────────────────────────────────────
    private int desertWeather = LWEATHER_CLEAR;
    private int desertStyle = LSTYLE_NATURAL;
    private int desertPlants = 0;
    private int desertLandmark = 0;
    private int desertDynamics = 0;
    private float desertSpeed = 1.0f;
    private Integer customDesertSkyColor = null;
    private Integer customDesertDuneColor = null;
    private Integer customDesertAccentColor = null;

    // ── Cliff & Lighthouse State ───────────────────────────────────────────────
    private int cliffWeather = LWEATHER_STORM;
    private int cliffStyle = LSTYLE_NATURAL;
    private int cliffPlants = 0;
    private int cliffSpecial = 0;
    private float cliffSpeed = 1.0f;
    private Integer customCliffSkyColor = null;
    private Integer customCliffRockColor = null;
    private Integer customCliffBeamColor = null;

    // ── Reusable Graphics Objects (Zero Allocation in Draw Loop) ───────────────
    private final Paint bgPaint = new Paint();
    private final Paint paintFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint paintStroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint paintGlow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint shadowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path tempPath = new Path();
    private final RectF tempRect = new RectF();
    private final RectF moonOvalRect = new RectF();
    private final Random random = new Random(42);

    // ── Zero-Allocation Shader Caches (Zero GC pauses at 60fps) ────────────────
    private LinearGradient cachedSkyGradient = null;
    private int cachedSkyTop = 0, cachedSkyBottom = 0, cachedSkyHeight = 0;

    private RadialGradient cachedSunGlow = null;
    private float cachedSunGlowCx = 0, cachedSunGlowCy = 0, cachedSunGlowR = 0;

    private RadialGradient cachedMoonNightGlow = null;
    private float cachedMoonNightGlowCx = 0, cachedMoonNightGlowCy = 0, cachedMoonNightGlowR = 0;

    private LinearGradient cachedCosmicBg = null;
    private int cachedCosmicW = 0, cachedCosmicH = 0;

    private RadialGradient cachedMoonAtmosphereGlow = null;
    private float cachedMoonGlowCx = 0, cachedMoonGlowCy = 0, cachedMoonGlowR = 0;
    private int cachedMoonGlowTint = 0;

    private RadialGradient cachedMoonBaseGrad = null;
    private float cachedMoonBaseCx = 0, cachedMoonBaseCy = 0, cachedMoonBaseR = 0;

    private RadialGradient cachedMoonLimbGrad = null;
    private float cachedMoonLimbCx = 0, cachedMoonLimbCy = 0, cachedMoonLimbR = 0;

    private LinearGradient cachedGroundGrad = null;
    private float cachedGroundHorizonY = 0;
    private int cachedGroundH = 0, cachedGroundTop = 0, cachedGroundBot = 0;

    private final int[] moonGlowColors = new int[3];
    private static final float[] MOON_GLOW_STOPS = new float[]{ 0.6f, 0.85f, 1.0f };
    private static final int[] MOON_LIMB_COLORS = new int[]{ 0x00000000, 0x11000000, 0x99000000 };
    private static final float[] MOON_LIMB_STOPS = new float[]{ 0.65f, 0.88f, 1.0f };

    // ── Particles and Entities ────────────────────────────────────────────────
    private static class RainDrop {
        float x, y;
        float speed;
        float length;
        float alpha;
        float splashRadius = 0;
        boolean isSplashing = false;
    }

    private static class Star {
        float xNorm, yNorm; // 0..1 relative coords
        float size;
        float twinkleSpeed;
        float phase;
    }

    private static class Cloud {
        float xNorm, yNorm;
        float widthNorm;
        float speed;
        float alpha;
        int style;
    }

    private static class Snowflake {
        float x, y;
        float size;
        float speedY;
        float swaySpeed;
        float swayWidth;
        float swayOffset;
    }

    private final List<RainDrop> rainDrops = new ArrayList<>();
    private final List<Star> stars = new ArrayList<>();
    private final List<Cloud> clouds = new ArrayList<>();
    private final List<Snowflake> snowflakes = new ArrayList<>();

    // Lightning effect
    private boolean lightningActive = false;
    private float lightningAlpha = 0.0f;
    private float lightningTimer = 0.0f;
    private final List<float[]> lightningBranches = new ArrayList<>();

    // Solar / Celestial Animation
    private float sunRayRotation = 0.0f;
    private long lastFrameTime = 0L;

    // ── 3D Lunar Feature Model ─────────────────────────────────────────────────
    private static class LunarFeature {
        final String name;
        final float lat;    // latitude in radians (-pi/2 to pi/2)
        final float lon;    // longitude in radians (-pi to pi)
        final float radius; // relative radius (fraction of Moon radius)
        final boolean isBrightCrater; // e.g. Tycho/Copernicus with rays

        LunarFeature(String name, float degLat, float degLon, float radius, boolean isBrightCrater) {
            this.name = name;
            this.lat = (float) Math.toRadians(degLat);
            this.lon = (float) Math.toRadians(degLon);
            this.radius = radius;
            this.isBrightCrater = isBrightCrater;
        }
    }

    private final List<LunarFeature> lunarFeatures = new ArrayList<>();

    public DynamicWallpaperRenderer(Context context) {
        initLunarGeography();
        initStars();
        initClouds();
        initParticles(1080, 1920);

        String launcherFont = context.getSharedPreferences("polpo_prefs", Context.MODE_PRIVATE)
                .getString("launcher_font", "monospace");
        if (launcherFont == null || launcherFont.isEmpty())
            launcherFont = "monospace";
        textPaint.setTypeface(Typeface.create(launcherFont, Typeface.NORMAL));
        currentMoonData = MoonPhaseCalculator.calculate(System.currentTimeMillis(), currentLatitude);
    }

    private void initLunarGeography() {
        lunarFeatures.clear();
        // Visible Near Side Major Basins (Maria)
        lunarFeatures.add(new LunarFeature("Oceanus Procellarum", 18.0f, -57.0f, 0.38f, false));
        lunarFeatures.add(new LunarFeature("Mare Imbrium", 32.0f, -15.0f, 0.28f, false));
        lunarFeatures.add(new LunarFeature("Mare Serenitatis", 28.0f, 17.0f, 0.19f, false));
        lunarFeatures.add(new LunarFeature("Mare Tranquillitatis", 8.0f, 31.0f, 0.22f, false));
        lunarFeatures.add(new LunarFeature("Mare Crisium", 17.0f, 59.0f, 0.15f, false));
        lunarFeatures.add(new LunarFeature("Mare Fecunditatis", -7.0f, 51.0f, 0.18f, false));
        lunarFeatures.add(new LunarFeature("Mare Nectaris", -15.0f, 35.0f, 0.13f, false));
        lunarFeatures.add(new LunarFeature("Mare Nubium", -21.0f, -16.0f, 0.19f, false));
        lunarFeatures.add(new LunarFeature("Mare Humorum", -24.0f, -38.0f, 0.14f, false));
        lunarFeatures.add(new LunarFeature("Mare Frigoris", 56.0f, -1.0f, 0.12f, false));

        // Far Side Major Basins
        lunarFeatures.add(new LunarFeature("Mare Moscoviense", 27.0f, 147.0f, 0.16f, false));
        lunarFeatures.add(new LunarFeature("Mare Ingenii", -33.0f, 163.0f, 0.15f, false));
        lunarFeatures.add(new LunarFeature("South Pole-Aitken", -53.0f, -169.0f, 0.34f, false));
        lunarFeatures.add(new LunarFeature("Tsiolkovskiy", -20.0f, 129.0f, 0.12f, false));
        lunarFeatures.add(new LunarFeature("Hertzsprung", 1.0f, -128.0f, 0.20f, false));
        lunarFeatures.add(new LunarFeature("Korolev", -4.0f, -157.0f, 0.18f, false));

        // Prominent Impact Craters with Ray Systems
        lunarFeatures.add(new LunarFeature("Tycho", -43.0f, -11.0f, 0.055f, true));
        lunarFeatures.add(new LunarFeature("Copernicus", 9.0f, -20.0f, 0.065f, true));
        lunarFeatures.add(new LunarFeature("Kepler", 8.0f, -38.0f, 0.045f, true));
        lunarFeatures.add(new LunarFeature("Aristarchus", 23.0f, -47.0f, 0.045f, true));
        lunarFeatures.add(new LunarFeature("Plato", 51.0f, -9.0f, 0.05f, false));
        lunarFeatures.add(new LunarFeature("Gassendi", -17.0f, -40.0f, 0.045f, false));
        lunarFeatures.add(new LunarFeature("Jackson", 22.0f, -163.0f, 0.05f, true));
    }

    private void initStars() {
        stars.clear();
        for (int i = 0; i < 90; i++) {
            Star s = new Star();
            s.xNorm = random.nextFloat();
            s.yNorm = random.nextFloat();
            s.size = 1.0f + random.nextFloat() * 2.2f;
            s.twinkleSpeed = 1.2f + random.nextFloat() * 2.5f;
            s.phase = random.nextFloat() * 6.28f;
            stars.add(s);
        }
    }

    private void initClouds() {
        clouds.clear();
        for (int i = 0; i < 8; i++) {
            Cloud c = new Cloud();
            c.xNorm = random.nextFloat() * 1.5f - 0.25f;
            c.yNorm = 0.06f + (i * 0.065f) + random.nextFloat() * 0.08f;
            c.widthNorm = 0.32f + random.nextFloat() * 0.38f;
            c.speed = 0.006f + random.nextFloat() * 0.014f;
            c.alpha = 0.20f + random.nextFloat() * 0.35f;
            c.style = i % 3;
            clouds.add(c);
        }
    }

    private void initParticles(int w, int h) {
        int dropCount = (weatherParticleDensity == 0) ? 45 : (weatherParticleDensity == 1 ? 80 : 130);
        rainDrops.clear();
        for (int i = 0; i < dropCount; i++) {
            RainDrop rd = new RainDrop();
            rd.x = random.nextFloat() * (w + 200) - 100;
            rd.y = random.nextFloat() * h;
            rd.speed = (h * 0.55f) + random.nextFloat() * (h * 0.45f);
            rd.length = 18f + random.nextFloat() * 26f;
            rd.alpha = 0.35f + random.nextFloat() * 0.55f;
            rainDrops.add(rd);
        }

        int snowCount = (weatherParticleDensity == 0) ? 35 : (weatherParticleDensity == 1 ? 65 : 105);
        snowflakes.clear();
        for (int i = 0; i < snowCount; i++) {
            Snowflake sf = new Snowflake();
            sf.x = random.nextFloat() * w;
            sf.y = random.nextFloat() * h;
            sf.size = 2.0f + random.nextFloat() * 4.5f;
            sf.speedY = (h * 0.04f) + random.nextFloat() * (h * 0.08f);
            sf.swaySpeed = 1.2f + random.nextFloat() * 2.0f;
            sf.swayWidth = 15f + random.nextFloat() * 30f;
            sf.swayOffset = random.nextFloat() * 6.28f;
            snowflakes.add(sf);
        }
    }

    /**
     * Copies the scene configuration (not the animation state) of another
     * renderer. Used by the Glass backdrop, which draws a second, tiny copy
     * of the scene on its own thread. Call while this renderer is not drawing.
     */
    public void copyConfigFrom(DynamicWallpaperRenderer o) {
        if (o == null || o == this)
            return;
        currentType = o.currentType;
        weatherCode = o.weatherCode;
        weatherTemp = o.weatherTemp;
        isDay = o.isDay;
        weatherStyle = o.weatherStyle;
        weatherSpeed = o.weatherSpeed;
        if (weatherParticleDensity != o.weatherParticleDensity) {
            weatherParticleDensity = o.weatherParticleDensity;
            initParticles(1080, 1920);
        }
        weatherCycleMode = o.weatherCycleMode;
        weatherShowHud = o.weatherShowHud;
        hudTextColor = o.hudTextColor;
        currentLatitude = o.currentLatitude;
        customWeatherSkyColor = o.customWeatherSkyColor;
        customWeatherRainColor = o.customWeatherRainColor;
        moonTint = o.moonTint;
        customMoonColor = o.customMoonColor;
        moonSpeed = o.moonSpeed;
        moonDetail = o.moonDetail;
        moonShowRings = o.moonShowRings;
        moonShowStars = o.moonShowStars;
        moonShowHud = o.moonShowHud;
        if (o.currentMoonData != null)
            currentMoonData = o.currentMoonData;
        seaWeather = o.seaWeather;
        seaStyle = o.seaStyle;
        seaPlants = o.seaPlants;
        seaWaves = o.seaWaves;
        seaSpecial = o.seaSpecial;
        seaSpeed = o.seaSpeed;
        customSeaSkyColor = o.customSeaSkyColor;
        customSeaWaterColor = o.customSeaWaterColor;
        customSeaAccentColor = o.customSeaAccentColor;
        mountainsWeather = o.mountainsWeather;
        mountainsStyle = o.mountainsStyle;
        mountainsPlants = o.mountainsPlants;
        mountainsSpecial = o.mountainsSpecial;
        mountainsFog = o.mountainsFog;
        mountainsSpeed = o.mountainsSpeed;
        customMountainsSkyColor = o.customMountainsSkyColor;
        customMountainsRockColor = o.customMountainsRockColor;
        customMountainsSnowColor = o.customMountainsSnowColor;
        forestWeather = o.forestWeather;
        forestStyle = o.forestStyle;
        forestTrees = o.forestTrees;
        forestParticles = o.forestParticles;
        forestFauna = o.forestFauna;
        forestSpeed = o.forestSpeed;
        customForestSkyColor = o.customForestSkyColor;
        customForestTreeColor = o.customForestTreeColor;
        customForestFoliageColor = o.customForestFoliageColor;
        desertWeather = o.desertWeather;
        desertStyle = o.desertStyle;
        desertPlants = o.desertPlants;
        desertLandmark = o.desertLandmark;
        desertDynamics = o.desertDynamics;
        desertSpeed = o.desertSpeed;
        customDesertSkyColor = o.customDesertSkyColor;
        customDesertDuneColor = o.customDesertDuneColor;
        customDesertAccentColor = o.customDesertAccentColor;
        cliffWeather = o.cliffWeather;
        cliffStyle = o.cliffStyle;
        cliffPlants = o.cliffPlants;
        cliffSpecial = o.cliffSpecial;
        cliffSpeed = o.cliffSpeed;
        customCliffSkyColor = o.customCliffSkyColor;
        customCliffRockColor = o.customCliffRockColor;
        customCliffBeamColor = o.customCliffBeamColor;
    }

    // ── Public Setters ─────────────────────────────────────────────────────────

    public void setType(int type) {
        this.currentType = type;
    }

    public int getType() {
        return currentType;
    }

    public void setWeatherData(int code, float temp, boolean dayTime, double lat) {
        this.weatherCode = code;
        this.weatherTemp = temp;
        this.isDay = dayTime;
        this.currentLatitude = lat;
        this.currentMoonData = MoonPhaseCalculator.calculate(System.currentTimeMillis(), currentLatitude);
    }

    public void setWeatherStyle(int style) { this.weatherStyle = style; }
    public int getWeatherStyle() { return weatherStyle; }

    public void setWeatherSpeed(float speed) { this.weatherSpeed = Math.max(0.2f, speed); }
    public float getWeatherSpeed() { return weatherSpeed; }

    public void setWeatherParticleDensity(int density) {
        this.weatherParticleDensity = density;
        initParticles(1080, 1920);
    }
    public int getWeatherParticleDensity() { return weatherParticleDensity; }

    public void setWeatherCycleMode(int mode) { this.weatherCycleMode = mode; }
    public int getWeatherCycleMode() { return weatherCycleMode; }

    public void setWeatherShowHud(boolean show) { this.weatherShowHud = show; }
    public boolean isWeatherShowHud() { return weatherShowHud; }

    /** Colour used by every text glyph the wallpaper paints (weather/moon HUD). */
    public void setHudTextColor(int color) { this.hudTextColor = color; }
    public int getHudTextColor() { return hudTextColor; }

    public void setCustomWeatherColors(Integer skyColor, Integer rainColor) {
        this.customWeatherSkyColor = skyColor;
        this.customWeatherRainColor = rainColor;
    }
    public Integer getCustomWeatherSkyColor() { return customWeatherSkyColor; }
    public Integer getCustomWeatherRainColor() { return customWeatherRainColor; }

    public void setMoonTint(int tint) { this.moonTint = tint; }
    public int getMoonTint() { return moonTint; }

    public void setCustomMoonColor(Integer color) { this.customMoonColor = color; }
    public Integer getCustomMoonColor() { return customMoonColor; }

    public void setMoonSpeed(int speed) { this.moonSpeed = speed; }
    public int getMoonSpeed() { return moonSpeed; }

    public void setMoonDetail(int detail) { this.moonDetail = detail; }
    public int getMoonDetail() { return moonDetail; }

    public void setMoonShowRings(boolean show) { this.moonShowRings = show; }
    public boolean isMoonShowRings() { return moonShowRings; }

    public void setMoonShowStars(boolean show) { this.moonShowStars = show; }
    public boolean isMoonShowStars() { return moonShowStars; }

    public void setMoonShowHud(boolean show) { this.moonShowHud = show; }
    public boolean isMoonShowHud() { return moonShowHud; }

    public void updateLocation(double lat) {
        this.currentLatitude = lat;
        this.currentMoonData = MoonPhaseCalculator.calculate(System.currentTimeMillis(), currentLatitude);
    }

    // ── Sea Getters & Setters ──
    public void setSeaConfig(int weather, int style, int plants, int waves, int special, float speed) {
        this.seaWeather = weather;
        this.seaStyle = style;
        this.seaPlants = plants;
        this.seaWaves = waves;
        this.seaSpecial = special;
        this.seaSpeed = Math.max(0.2f, speed);
    }
    public void setSeaColors(Integer sky, Integer water, Integer accent) {
        this.customSeaSkyColor = sky;
        this.customSeaWaterColor = water;
        this.customSeaAccentColor = accent;
    }
    public int getSeaWeather() { return seaWeather; }
    public void setSeaWeather(int weather) { this.seaWeather = weather; }
    public int getSeaStyle() { return seaStyle; }
    public void setSeaStyle(int style) { this.seaStyle = style; }
    public int getSeaPlants() { return seaPlants; }
    public void setSeaPlants(int plants) { this.seaPlants = plants; }
    public int getSeaWaves() { return seaWaves; }
    public void setSeaWaves(int waves) { this.seaWaves = waves; }
    public int getSeaSpecial() { return seaSpecial; }
    public void setSeaSpecial(int special) { this.seaSpecial = special; }
    public float getSeaSpeed() { return seaSpeed; }
    public void setSeaSpeed(float speed) { this.seaSpeed = Math.max(0.2f, speed); }
    public Integer getCustomSeaSkyColor() { return customSeaSkyColor; }
    public Integer getCustomSeaWaterColor() { return customSeaWaterColor; }
    public Integer getCustomSeaAccentColor() { return customSeaAccentColor; }

    // ── Mountains Getters & Setters ──
    public void setMountainsConfig(int weather, int style, int plants, int special, boolean fog, float speed) {
        this.mountainsWeather = weather;
        this.mountainsStyle = style;
        this.mountainsPlants = plants;
        this.mountainsSpecial = special;
        this.mountainsFog = fog;
        this.mountainsSpeed = Math.max(0.2f, speed);
    }
    public void setMountainsColors(Integer sky, Integer rock, Integer snow) {
        this.customMountainsSkyColor = sky;
        this.customMountainsRockColor = rock;
        this.customMountainsSnowColor = snow;
    }
    public int getMountainsWeather() { return mountainsWeather; }
    public void setMountainsWeather(int weather) { this.mountainsWeather = weather; }
    public int getMountainsStyle() { return mountainsStyle; }
    public void setMountainsStyle(int style) { this.mountainsStyle = style; }
    public int getMountainsPlants() { return mountainsPlants; }
    public void setMountainsPlants(int plants) { this.mountainsPlants = plants; }
    public int getMountainsSpecial() { return mountainsSpecial; }
    public void setMountainsSpecial(int special) { this.mountainsSpecial = special; }
    public boolean isMountainsFog() { return mountainsFog; }
    public void setMountainsFog(boolean fog) { this.mountainsFog = fog; }
    public float getMountainsSpeed() { return mountainsSpeed; }
    public void setMountainsSpeed(float speed) { this.mountainsSpeed = Math.max(0.2f, speed); }
    public Integer getCustomMountainsSkyColor() { return customMountainsSkyColor; }
    public Integer getCustomMountainsRockColor() { return customMountainsRockColor; }
    public Integer getCustomMountainsSnowColor() { return customMountainsSnowColor; }

    // ── Forest Getters & Setters ──
    public void setForestConfig(int weather, int style, int trees, int particles, int fauna, float speed) {
        this.forestWeather = weather;
        this.forestStyle = style;
        this.forestTrees = trees;
        this.forestParticles = particles;
        this.forestFauna = fauna;
        this.forestSpeed = Math.max(0.2f, speed);
    }
    public void setForestColors(Integer sky, Integer tree, Integer foliage) {
        this.customForestSkyColor = sky;
        this.customForestTreeColor = tree;
        this.customForestFoliageColor = foliage;
    }
    public int getForestWeather() { return forestWeather; }
    public void setForestWeather(int weather) { this.forestWeather = weather; }
    public int getForestStyle() { return forestStyle; }
    public void setForestStyle(int style) { this.forestStyle = style; }
    public int getForestTrees() { return forestTrees; }
    public void setForestTrees(int trees) { this.forestTrees = trees; }
    public int getForestParticles() { return forestParticles; }
    public void setForestParticles(int particles) { this.forestParticles = particles; }
    public int getForestFauna() { return forestFauna; }
    public void setForestFauna(int fauna) { this.forestFauna = fauna; }
    public float getForestSpeed() { return forestSpeed; }
    public void setForestSpeed(float speed) { this.forestSpeed = Math.max(0.2f, speed); }
    public Integer getCustomForestSkyColor() { return customForestSkyColor; }
    public Integer getCustomForestTreeColor() { return customForestTreeColor; }
    public Integer getCustomForestFoliageColor() { return customForestFoliageColor; }

    // ── Desert Getters & Setters ──
    public void setDesertConfig(int weather, int style, int plants, int landmark, int dynamics, float speed) {
        this.desertWeather = weather;
        this.desertStyle = style;
        this.desertPlants = plants;
        this.desertLandmark = landmark;
        this.desertDynamics = dynamics;
        this.desertSpeed = Math.max(0.2f, speed);
    }
    public void setDesertColors(Integer sky, Integer dune, Integer accent) {
        this.customDesertSkyColor = sky;
        this.customDesertDuneColor = dune;
        this.customDesertAccentColor = accent;
    }
    public int getDesertWeather() { return desertWeather; }
    public void setDesertWeather(int weather) { this.desertWeather = weather; }
    public int getDesertStyle() { return desertStyle; }
    public void setDesertStyle(int style) { this.desertStyle = style; }
    public int getDesertPlants() { return desertPlants; }
    public void setDesertPlants(int plants) { this.desertPlants = plants; }
    public int getDesertLandmark() { return desertLandmark; }
    public void setDesertLandmark(int landmark) { this.desertLandmark = landmark; }
    public int getDesertDynamics() { return desertDynamics; }
    public void setDesertDynamics(int dynamics) { this.desertDynamics = dynamics; }
    public float getDesertSpeed() { return desertSpeed; }
    public void setDesertSpeed(float speed) { this.desertSpeed = Math.max(0.2f, speed); }
    public Integer getCustomDesertSkyColor() { return customDesertSkyColor; }
    public Integer getCustomDesertDuneColor() { return customDesertDuneColor; }
    public Integer getCustomDesertAccentColor() { return customDesertAccentColor; }

    // ── Cliff & Lighthouse Getters & Setters ──
    public void setCliffConfig(int weather, int style, int plants, int special, float speed) {
        this.cliffWeather = weather;
        this.cliffStyle = style;
        this.cliffPlants = plants;
        this.cliffSpecial = special;
        this.cliffSpeed = Math.max(0.2f, speed);
    }
    public void setCliffColors(Integer sky, Integer rock, Integer beam) {
        this.customCliffSkyColor = sky;
        this.customCliffRockColor = rock;
        this.customCliffBeamColor = beam;
    }
    public int getCliffWeather() { return cliffWeather; }
    public void setCliffWeather(int weather) { this.cliffWeather = weather; }
    public int getCliffStyle() { return cliffStyle; }
    public void setCliffStyle(int style) { this.cliffStyle = style; }
    public int getCliffPlants() { return cliffPlants; }
    public void setCliffPlants(int plants) { this.cliffPlants = plants; }
    public int getCliffSpecial() { return cliffSpecial; }
    public void setCliffSpecial(int special) { this.cliffSpecial = special; }
    public float getCliffSpeed() { return cliffSpeed; }
    public void setCliffSpeed(float speed) { this.cliffSpeed = Math.max(0.2f, speed); }
    public Integer getCustomCliffSkyColor() { return customCliffSkyColor; }
    public Integer getCustomCliffRockColor() { return customCliffRockColor; }
    public Integer getCustomCliffBeamColor() { return customCliffBeamColor; }

    // ── Main Render Dispatcher ─────────────────────────────────────────────────

    // 1.18.5: scene clock. The scenes compute "seconds" as a float from the
    // time they are given; with the epoch time (about 1.8e12 ms) a float only
    // holds steps of ~131 s, so every wave, cloud drift, twinkle, sway, beam
    // and aurora computed from it stood still and jumped every two minutes,
    // and only the particle effects moved. The scenes now get the time
    // relative to a process-wide origin, wrapped every 4 hours (float steps
    // stay under 1 ms), so every caller (launcher view, blur worker, live
    // wallpaper) sees the same moment and all motion follows real time.
    private static final long ANIM_ORIGIN_MS = System.currentTimeMillis();
    private static final long ANIM_WRAP_MS = 4L * 60L * 60L * 1000L;
    // Largest step a frame may advance the particle effects: a longer gap
    // (wallpaper hidden, phone stalled) jumps at most this far. Gaps up to it
    // are applied in full, so a lower frame rate never means slower motion.
    private static final float MAX_DT = 0.25f;

    static long sceneClockMs(long wallTimeMs) {
        long t = (wallTimeMs - ANIM_ORIGIN_MS) % ANIM_WRAP_MS;
        return t < 0 ? t + ANIM_WRAP_MS : t;
    }

    public void draw(Canvas canvas, int width, int height, long wallTimeMs) {
        if (width <= 0 || height <= 0) return;

        // Elapsed real time since this renderer's previous frame: the motion
        // of every particle is time-based, whatever the frame rate.
        float dt = 0.016f;
        if (lastFrameTime > 0L) {
            dt = (wallTimeMs - lastFrameTime) / 1000.0f;
            if (dt < 0f) dt = 0f;
            else if (dt > MAX_DT) dt = MAX_DT;
        }
        lastFrameTime = wallTimeMs;
        long timeMs = sceneClockMs(wallTimeMs);

        if (currentMoonData == null) {
            currentMoonData = MoonPhaseCalculator.calculate(wallTimeMs, currentLatitude);
        }

        switch (currentType) {
            case TYPE_WEATHER:
                drawWeatherWallpaper(canvas, width, height, timeMs, dt);
                break;
            case TYPE_MOON:
                drawMoonWallpaper(canvas, width, height, timeMs, dt);
                break;
            case TYPE_SEA:
                seaRenderer.draw(canvas, width, height, timeMs, dt,
                        seaWeather, seaStyle, seaPlants, seaWaves, seaSpecial, seaSpeed,
                        customSeaSkyColor, customSeaWaterColor, customSeaAccentColor,
                        shootingStarSystem, auroraRenderer);
                break;
            case TYPE_MOUNTAINS:
                mountainsRenderer.draw(canvas, width, height, timeMs, dt,
                        mountainsWeather, mountainsStyle, mountainsPlants, mountainsSpecial, mountainsFog ? 1 : 0, mountainsSpeed,
                        customMountainsSkyColor, customMountainsRockColor, customMountainsSnowColor,
                        shootingStarSystem, auroraRenderer);
                break;
            case TYPE_FOREST:
                forestRenderer.draw(canvas, width, height, timeMs, dt,
                        forestWeather, forestStyle, forestTrees, forestParticles, forestFauna, forestSpeed,
                        customForestSkyColor, customForestTreeColor, customForestFoliageColor,
                        shootingStarSystem, auroraRenderer);
                break;
            case TYPE_DESERT:
                desertRenderer.draw(canvas, width, height, timeMs, dt,
                        desertWeather, desertStyle, desertPlants, desertLandmark, desertDynamics, desertSpeed,
                        customDesertSkyColor, customDesertDuneColor, customDesertAccentColor,
                        shootingStarSystem, auroraRenderer);
                break;
            case TYPE_CLIFF_LIGHTHOUSE:
                cliffRenderer.draw(canvas, width, height, timeMs, dt,
                        cliffWeather, cliffStyle, cliffPlants, cliffSpecial, cliffSpeed,
                        customCliffSkyColor, customCliffRockColor, customCliffBeamColor,
                        shootingStarSystem, auroraRenderer);
                break;
            default:
                drawWeatherWallpaper(canvas, width, height, timeMs, dt);
                break;
        }
    }

    // ═════════════════════════════════════════════════════════════════════════════
    // WALLPAPER 1: DYNAMIC WEATHER RENDERER
    // ═════════════════════════════════════════════════════════════════════════════

    private void drawWeatherWallpaper(Canvas canvas, int width, int height, long timeMs, float dt) {
        // Resolve day/night condition
        boolean effectiveDay = isDay;
        if (weatherCycleMode == WEATHER_CYCLE_FORCE_DAY) effectiveDay = true;
        else if (weatherCycleMode == WEATHER_CYCLE_FORCE_NIGHT) effectiveDay = false;

        // Condition classification
        boolean isThunder = (weatherCode >= 95);
        boolean isRain = (weatherCode >= 51 && weatherCode <= 67) || (weatherCode >= 80 && weatherCode <= 82) || isThunder;
        boolean isSnow = (weatherCode >= 71 && weatherCode <= 77) || (weatherCode == 85 || weatherCode == 86);
        boolean isFog = (weatherCode == 45 || weatherCode == 48);
        boolean isCloudy = (weatherCode == 3);
        boolean isPartlyCloudy = (weatherCode == 1 || weatherCode == 2);
        boolean isClear = (weatherCode == 0);

        // 1. Draw atmospheric background gradient
        drawWeatherSky(canvas, width, height, effectiveDay, isRain, isThunder, isFog, isSnow);

        // 2. Stars (if night and not completely covered by rain/storm/overcast)
        if (!effectiveDay && !isRain && !isThunder && !isCloudy) {
            drawStarfield(canvas, width, height, timeMs, isPartlyCloudy ? 0.35f : 0.7f);
        }

        // 3. Celestial Body (Sun or Moon) - Positioned on the LEFT
        // When it rains, thunderstorms, or is overcast, thick storm clouds completely cover the sun/moon
        float celestialX = width * 0.22f;
        float celestialY = height * 0.18f;
        float celestialRadius = Math.min(width, height) * 0.11f;

        boolean celestialCoveredByClouds = isRain || isThunder || isCloudy;

        if (!celestialCoveredByClouds) {
            if (effectiveDay) {
                drawSun(canvas, celestialX, celestialY, celestialRadius, dt);
            } else {
                drawNightMoon(canvas, celestialX, celestialY, celestialRadius);
            }
        }

        // 4. Background cloud layer
        drawClouds(canvas, width, height, dt, true, isCloudy || isRain || isThunder, isFog);

        // 5. Weather phenomenon effects
        if (isFog) {
            drawFogWaves(canvas, width, height, timeMs);
        }

        if (isRain || isThunder) {
            drawRain(canvas, width, height, dt, isThunder);
        } else if (isSnow) {
            drawSnow(canvas, width, height, dt);
        } else if (isClear && effectiveDay) {
            drawSunnyLightMotes(canvas, width, height, timeMs);
        }

        // 6. Foreground cloud layer
        drawClouds(canvas, width, height, dt, false, isCloudy || isRain || isThunder, isFog);

        // 7. Atmospheric ground layer (fills the bottom half of the display)
        drawGroundAtmosphere(canvas, width, height, effectiveDay, isRain, isThunder, isFog, isSnow, timeMs, dt);

        // 8. Thunderstorm lightning strike
        if (isThunder) {
            handleLightning(canvas, width, height, dt);
        }

        // 9. Weather Telemetry HUD (bottom)
        if (weatherShowHud) {
            drawWeatherHud(canvas, width, height, effectiveDay);
        }
    }

    private void drawGroundAtmosphere(Canvas canvas, int width, int height, boolean day,
                                      boolean rain, boolean thunder, boolean fog, boolean snow,
                                      long timeMs, float dt) {
        float timeSec = (timeMs / 1000f) * weatherSpeed;

        // 1. Sleek horizon landscape contours in lower area (height * 0.72f to height)
        float horizonY = height * 0.72f;

        // Ground base subtle atmospheric gradient
        int groundTopClr;
        int groundBotClr;
        if (weatherStyle == WEATHER_STYLE_CYBER) {
            groundTopClr = thunder ? 0x2A150030 : (day ? 0x22002A3A : 0x22001525);
            groundBotClr = thunder ? 0x66080015 : (day ? 0x55001220 : 0x66020A12);
        } else if (weatherStyle == WEATHER_STYLE_SYNTHWAVE) {
            groundTopClr = 0x28200540;
            groundBotClr = 0x6615002A;
        } else {
            groundTopClr = day ? (rain ? 0x25182535 : 0x20203545) : 0x250A1018;
            groundBotClr = day ? (rain ? 0x550A1520 : 0x550D1A26) : 0x66040810;
        }

        if (cachedGroundGrad == null || cachedGroundHorizonY != horizonY || cachedGroundH != height
                || cachedGroundTop != groundTopClr || cachedGroundBot != groundBotClr) {
            cachedGroundHorizonY = horizonY;
            cachedGroundH = height;
            cachedGroundTop = groundTopClr;
            cachedGroundBot = groundBotClr;
            cachedGroundGrad = new LinearGradient(0, horizonY, 0, height,
                    groundTopClr, groundBotClr, Shader.TileMode.CLAMP);
        }
        paintFill.setStyle(Paint.Style.FILL);
        paintFill.setShader(cachedGroundGrad);
        canvas.drawRect(0, horizonY, width, height, paintFill);
        paintFill.setShader(null);

        // 2. Distant topographic horizon contour
        tempPath.reset();
        tempPath.moveTo(0, height);
        tempPath.lineTo(0, horizonY);
        float freq1 = 0.0022f;
        for (float x = 0; x <= width; x += 24) {
            float y = horizonY + (float) Math.sin((x * freq1) + (timeSec * 0.15f)) * 24f
                    + (float) Math.cos((x * 0.004f) + 1.2f) * 12f;
            tempPath.lineTo(x, y);
        }
        tempPath.lineTo(width, height);
        tempPath.close();

        int hillClr1;
        if (weatherStyle == WEATHER_STYLE_CYBER) {
            hillClr1 = Color.argb(30, 0, 255, 136);
        } else if (weatherStyle == WEATHER_STYLE_SYNTHWAVE) {
            hillClr1 = Color.argb(35, 255, 0, 128);
        } else {
            hillClr1 = day ? Color.argb(28, 70, 110, 140) : Color.argb(25, 20, 35, 55);
        }
        paintFill.setColor(hillClr1);
        canvas.drawPath(tempPath, paintFill);

        // 3. Foreground horizon contour
        float horizonY2 = height * 0.82f;
        tempPath.reset();
        tempPath.moveTo(0, height);
        tempPath.lineTo(0, horizonY2);
        float freq2 = 0.0035f;
        for (float x = 0; x <= width; x += 20) {
            float y = horizonY2 + (float) Math.sin((x * freq2) - (timeSec * 0.22f) + 2.0f) * 16f
                    + (float) Math.sin((x * 0.006f) + 0.5f) * 8f;
            tempPath.lineTo(x, y);
        }
        tempPath.lineTo(width, height);
        tempPath.close();

        int hillClr2;
        if (weatherStyle == WEATHER_STYLE_CYBER) {
            hillClr2 = Color.argb(45, 0, 200, 255);
        } else if (weatherStyle == WEATHER_STYLE_SYNTHWAVE) {
            hillClr2 = Color.argb(45, 120, 40, 200);
        } else {
            hillClr2 = day ? Color.argb(35, 40, 75, 105) : Color.argb(32, 12, 22, 38);
        }
        paintFill.setColor(hillClr2);
        canvas.drawPath(tempPath, paintFill);

        // 4. Style-specific perspective grid lines
        if (weatherStyle == WEATHER_STYLE_CYBER) {
            paintStroke.setStyle(Paint.Style.STROKE);
            paintStroke.setStrokeWidth(1.2f);
            paintStroke.setColor(0x1E00FF88);
            for (int i = 1; i <= 4; i++) {
                float lineY = horizonY + (height - horizonY) * (i / 4.5f);
                canvas.drawLine(0, lineY, width, lineY, paintStroke);
            }
            float vanishingX = width * 0.5f;
            for (int i = -4; i <= 4; i++) {
                float startX = vanishingX + (i * (width / 7.0f));
                canvas.drawLine(vanishingX, horizonY, startX, height, paintStroke);
            }
        } else if (weatherStyle == WEATHER_STYLE_SYNTHWAVE) {
            paintStroke.setStyle(Paint.Style.STROKE);
            paintStroke.setStrokeWidth(1.4f);
            paintStroke.setColor(0x28FF007F);
            for (int i = 1; i <= 5; i++) {
                float lineY = horizonY + (height - horizonY) * (i / 5.2f);
                canvas.drawLine(0, lineY, width, lineY, paintStroke);
            }
            float vanishingX = width * 0.5f;
            for (int i = -5; i <= 5; i++) {
                float startX = vanishingX + (i * (width / 6.0f));
                canvas.drawLine(vanishingX, horizonY, startX, height, paintStroke);
            }
        }

        // 5. Phenomenon-Specific Ground Interaction
        if (rain || thunder) {
            // Expanding rain puddle ripples on the ground
            paintStroke.setStyle(Paint.Style.STROKE);
            paintStroke.setStrokeWidth(1.2f);
            for (int i = 0; i < 6; i++) {
                float phase = (timeSec * 1.5f + (i * 1.25f)) % 3.0f;
                float progress = phase / 3.0f;
                if (progress < 0.95f) {
                    float rx = ((i * 187.3f) % (width * 0.85f)) + (width * 0.08f);
                    float ry = horizonY + ((i * 79.5f) % (height - horizonY - 40));
                    float radiusX = 14f + progress * 36f;
                    float radiusY = radiusX * 0.35f;
                    int alpha = (int) ((1f - progress) * (thunder ? 110 : 75));
                    paintStroke.setColor(Color.argb(alpha, 120, 210, 255));
                    tempRect.set(rx - radiusX, ry - radiusY, rx + radiusX, ry + radiusY);
                    canvas.drawOval(tempRect, paintStroke);
                }
            }
        } else if (snow) {
            // Soft glowing snow ground drift particles
            paintFill.setStyle(Paint.Style.FILL);
            for (int i = 0; i < 18; i++) {
                float seed = i * 61.9f;
                float px = (float) ((Math.sin(timeSec * 0.4f + seed) * 0.5f + 0.5f) * width);
                float py = horizonY + (float) ((Math.cos(timeSec * 0.3f + seed * 2f) * 0.5f + 0.5f) * (height - horizonY));
                float pr = 1.8f + (float) Math.sin(timeSec + seed) * 0.8f;
                int alpha = 40 + (int) (Math.sin(timeSec * 2f + seed) * 20);
                paintFill.setColor(Color.argb(alpha, 220, 240, 255));
                canvas.drawCircle(px, py, pr, paintFill);
            }
        } else if (!day) {
            // Night: ambient ground fireflies / cyber motes
            paintFill.setStyle(Paint.Style.FILL);
            int moteClr = (weatherStyle == WEATHER_STYLE_CYBER) ? 0x00FF88 : 0x88CCFF;
            for (int i = 0; i < 16; i++) {
                float seed = i * 47.1f;
                float px = (float) ((Math.sin(timeSec * 0.35f + seed) * 0.5f + 0.5f) * width);
                float py = horizonY + (float) ((Math.cos(timeSec * 0.28f + seed * 1.8f) * 0.5f + 0.5f) * (height - horizonY));
                float pr = 1.5f + (float) Math.sin(timeSec * 1.5f + seed) * 0.7f;
                int alpha = (int) (45 + Math.sin(timeSec * 3f + seed) * 35);
                paintFill.setColor(Color.argb(Math.max(10, alpha), Color.red(moteClr), Color.green(moteClr), Color.blue(moteClr)));
                canvas.drawCircle(px, py, pr, paintFill);
            }
        }
    }

    private void drawWeatherSky(Canvas canvas, int width, int height, boolean day,
                                boolean rain, boolean thunder, boolean fog, boolean snow) {
        int colorTop;
        int colorBottom;

        if (weatherStyle == WEATHER_STYLE_CYBER) {
            if (thunder) {
                colorTop = 0xFF0D021A;
                colorBottom = 0xFF2A0845;
            } else if (rain) {
                colorTop = 0xFF05111E;
                colorBottom = 0xFF0B2538;
            } else if (fog) {
                colorTop = 0xFF0A1218;
                colorBottom = 0xFF1C2B36;
            } else if (day) {
                colorTop = 0xFF04192B;
                colorBottom = 0xFF0A4B5C;
            } else {
                colorTop = 0xFF030712;
                colorBottom = 0xFF0F172A;
            }
        } else if (weatherStyle == WEATHER_STYLE_SYNTHWAVE) {
            if (day) {
                colorTop = 0xFF2B0A3D;
                colorBottom = 0xFFFF5E7E;
            } else {
                colorTop = 0xFF0C0221;
                colorBottom = 0xFF350B5E;
            }
        } else if (weatherStyle == WEATHER_STYLE_MINIMAL) {
            colorTop = 0xFF050505;
            colorBottom = day ? 0xFF1C1E24 : 0xFF101216;
        } else {
            // Natural Ambient
            if (thunder) {
                colorTop = 0xFF1E232A;
                colorBottom = 0xFF3A4454;
            } else if (rain) {
                colorTop = 0xFF1C2833;
                colorBottom = 0xFF34495E;
            } else if (fog) {
                colorTop = 0xFF2C3E50;
                colorBottom = 0xFF7F8C8D;
            } else if (day) {
                colorTop = 0xFF1A5276;
                colorBottom = 0xFF5DADE2;
            } else {
                colorTop = 0xFF0B1021;
                colorBottom = 0xFF1A233A;
            }
        }

        if (customWeatherSkyColor != null) {
            int bot = customWeatherSkyColor;
            int top = Color.argb(255, Math.max(0, Color.red(bot) / 4),
                                      Math.max(0, Color.green(bot) / 4),
                                      Math.max(0, Color.blue(bot) / 4));
            colorTop = top;
            colorBottom = bot;
        }

        if (cachedSkyGradient == null || cachedSkyTop != colorTop || cachedSkyBottom != colorBottom || cachedSkyHeight != height) {
            cachedSkyTop = colorTop;
            cachedSkyBottom = colorBottom;
            cachedSkyHeight = height;
            cachedSkyGradient = new LinearGradient(0, 0, 0, height, colorTop, colorBottom, Shader.TileMode.CLAMP);
        }
        bgPaint.setShader(cachedSkyGradient);
        canvas.drawRect(0, 0, width, height, bgPaint);
    }

    private void drawSun(Canvas canvas, float cx, float cy, float r, float dt) {
        sunRayRotation += dt * 15.0f * weatherSpeed;
        if (sunRayRotation > 360f) sunRayRotation -= 360f;

        // Cached Outer glow
        if (cachedSunGlow == null || cachedSunGlowCx != cx || cachedSunGlowCy != cy || cachedSunGlowR != r) {
            cachedSunGlowCx = cx;
            cachedSunGlowCy = cy;
            cachedSunGlowR = r;
            cachedSunGlow = new RadialGradient(cx, cy, r * 2.5f,
                    0x66FFD700, 0x00FF8800, Shader.TileMode.CLAMP);
        }
        paintGlow.setShader(cachedSunGlow);
        canvas.drawCircle(cx, cy, r * 2.5f, paintGlow);
        paintGlow.setShader(null);

        // Rotating corona rays
        paintStroke.setStyle(Paint.Style.STROKE);
        paintStroke.setStrokeWidth(2.5f);
        paintStroke.setColor(0x88FFA726);

        int rayCount = 12;
        for (int i = 0; i < rayCount; i++) {
            float angle = (float) Math.toRadians(sunRayRotation + (i * (360f / rayCount)));
            float rInner = r * 1.15f;
            float rOuter = r * (1.35f + (i % 2 == 0 ? 0.25f : 0.12f));
            float x1 = cx + (float) Math.cos(angle) * rInner;
            float y1 = cy + (float) Math.sin(angle) * rInner;
            float x2 = cx + (float) Math.cos(angle) * rOuter;
            float y2 = cy + (float) Math.sin(angle) * rOuter;
            canvas.drawLine(x1, y1, x2, y2, paintStroke);
        }

        // Sun disc
        paintFill.setStyle(Paint.Style.FILL);
        int sunCoreColor = (weatherStyle == WEATHER_STYLE_SYNTHWAVE) ? 0xFFFF007F : 0xFFFFEE58;
        paintFill.setColor(sunCoreColor);
        canvas.drawCircle(cx, cy, r, paintFill);

        // Synthwave horizontal scanlines on the sun
        if (weatherStyle == WEATHER_STYLE_SYNTHWAVE) {
            paintStroke.setStyle(Paint.Style.STROKE);
            paintStroke.setStrokeWidth(3.0f);
            paintStroke.setColor(0xFF2B0A3D);
            for (int i = 1; i <= 5; i++) {
                float yScan = cy + (r * 0.2f * i);
                if (yScan < cy + r) {
                    float dx = (float) Math.sqrt(r * r - (yScan - cy) * (yScan - cy));
                    canvas.drawLine(cx - dx, yScan, cx + dx, yScan, paintStroke);
                }
            }
        }
    }

    private void drawNightMoon(Canvas canvas, float cx, float cy, float r) {
        // Cached Soft aura
        if (cachedMoonNightGlow == null || cachedMoonNightGlowCx != cx || cachedMoonNightGlowCy != cy || cachedMoonNightGlowR != r) {
            cachedMoonNightGlowCx = cx;
            cachedMoonNightGlowCy = cy;
            cachedMoonNightGlowR = r;
            cachedMoonNightGlow = new RadialGradient(cx, cy, r * 2.2f,
                    0x33B0BEC5, 0x00FFFFFF, Shader.TileMode.CLAMP);
        }
        paintGlow.setShader(cachedMoonNightGlow);
        canvas.drawCircle(cx, cy, r * 2.2f, paintGlow);
        paintGlow.setShader(null);

        // Night Moon disc
        paintFill.setStyle(Paint.Style.FILL);
        paintFill.setColor(0xFFECEFF1);
        canvas.drawCircle(cx, cy, r, paintFill);

        // Stylized crescent cutout
        paintFill.setColor(0xFF030712);
        canvas.drawCircle(cx + (r * 0.45f), cy - (r * 0.15f), r * 0.92f, paintFill);

        // Subtle glowing edge
        paintStroke.setStyle(Paint.Style.STROKE);
        paintStroke.setStrokeWidth(2.0f);
        paintStroke.setColor(0x88CFD8DC);
        canvas.drawCircle(cx, cy, r, paintStroke);
    }

    private void drawClouds(Canvas canvas, int width, int height, float dt,
                            boolean isBackLayer, boolean dense, boolean fog) {
        paintFill.setStyle(Paint.Style.FILL);

        int count = isBackLayer ? 4 : 4;
        for (int i = 0; i < count; i++) {
            int idx = isBackLayer ? i : (i + 4);
            if (idx >= clouds.size()) break;
            Cloud c = clouds.get(idx);

            // Animate drift
            c.xNorm += c.speed * dt * weatherSpeed;
            if (c.xNorm > 1.25f) c.xNorm = -0.35f;

            float cx = c.xNorm * width;
            float cy = c.yNorm * height;
            float cw = c.widthNorm * width * (dense ? 1.35f : 1.0f);
            float ch = cw * 0.38f;

            int alpha = (int) (c.alpha * (dense ? 230 : (fog ? 160 : 100)));
            int cloudColor;
            if (weatherStyle == WEATHER_STYLE_CYBER) {
                cloudColor = isBackLayer ? Color.argb(alpha, 15, 30, 48) : Color.argb(alpha, 25, 50, 75);
            } else if (weatherStyle == WEATHER_STYLE_SYNTHWAVE) {
                cloudColor = isBackLayer ? Color.argb(alpha, 60, 20, 80) : Color.argb(alpha, 120, 40, 140);
            } else {
                cloudColor = isBackLayer ? Color.argb(alpha, 40, 50, 65) : Color.argb(alpha, 70, 85, 105);
            }

            paintFill.setColor(cloudColor);

            // Draw stylized fluffy cloud with overlapping circles and rounded base
            tempRect.set(cx - cw * 0.5f, cy, cx + cw * 0.5f, cy + ch * 0.7f);
            canvas.drawRoundRect(tempRect, ch * 0.35f, ch * 0.35f, paintFill);
            canvas.drawCircle(cx - cw * 0.22f, cy + ch * 0.1f, ch * 0.55f, paintFill);
            canvas.drawCircle(cx + cw * 0.05f, cy - ch * 0.12f, ch * 0.68f, paintFill);
            canvas.drawCircle(cx + cw * 0.26f, cy + ch * 0.15f, ch * 0.48f, paintFill);
        }
    }

    private void drawRain(Canvas canvas, int width, int height, float dt, boolean isThunder) {
        paintStroke.setStyle(Paint.Style.STROKE);
        float slant = (isThunder ? 0.30f : 0.12f);

        for (RainDrop rd : rainDrops) {
            rd.y += rd.speed * dt * weatherSpeed;
            rd.x += (rd.speed * slant) * dt * weatherSpeed;

            if (rd.y >= height - 30) {
                // Splash ring
                if (!rd.isSplashing) {
                    rd.isSplashing = true;
                    rd.splashRadius = 1.0f;
                }
                rd.splashRadius += dt * 40.0f;
                int splashAlpha = (int) (Math.max(0, 1.0f - (rd.splashRadius / 15.0f)) * 120);
                if (splashAlpha > 0) {
                    paintStroke.setStrokeWidth(1.2f);
                    paintStroke.setColor(Color.argb(splashAlpha, 100, 210, 255));
                    tempRect.set(rd.x - rd.splashRadius, height - 15 - (rd.splashRadius * 0.3f),
                            rd.x + rd.splashRadius, height - 15 + (rd.splashRadius * 0.3f));
                    canvas.drawOval(tempRect, paintStroke);
                }

                if (rd.y > height || rd.splashRadius > 15.0f) {
                    rd.y = -random.nextFloat() * 100f;
                    rd.x = random.nextFloat() * (width + 200) - 100;
                    rd.isSplashing = false;
                }
            } else {
                paintStroke.setStrokeWidth(isThunder ? 2.2f : 1.6f);
                int rainColor;
                if (customWeatherRainColor != null) {
                    rainColor = Color.argb((int) (rd.alpha * 240),
                            Color.red(customWeatherRainColor),
                            Color.green(customWeatherRainColor),
                            Color.blue(customWeatherRainColor));
                } else {
                    rainColor = (weatherStyle == WEATHER_STYLE_CYBER)
                            ? Color.argb((int) (rd.alpha * 240), 0, 255, 200)
                            : Color.argb((int) (rd.alpha * 200), 160, 215, 255);
                }
                paintStroke.setColor(rainColor);
                canvas.drawLine(rd.x, rd.y, rd.x - (rd.length * slant), rd.y - rd.length, paintStroke);
            }
        }
    }

    private void drawSnow(Canvas canvas, int width, int height, float dt) {
        paintFill.setStyle(Paint.Style.FILL);
        paintFill.setColor(0xDDFFFFFF);

        for (Snowflake sf : snowflakes) {
            sf.y += sf.speedY * dt * weatherSpeed;
            sf.swayOffset += sf.swaySpeed * dt * weatherSpeed;
            float currentX = sf.x + (float) Math.sin(sf.swayOffset) * sf.swayWidth;

            if (sf.y > height + 20) {
                sf.y = -20;
                sf.x = random.nextFloat() * width;
            }

            canvas.drawCircle(currentX, sf.y, sf.size, paintFill);
        }
    }

    private void drawFogWaves(Canvas canvas, int width, int height, long timeMs) {
        paintFill.setStyle(Paint.Style.FILL);
        float timeSec = (timeMs / 1000f) * weatherSpeed;

        for (int layer = 0; layer < 4; layer++) {
            tempPath.reset();
            float baseY = height * (0.45f + layer * 0.12f);
            tempPath.moveTo(0, height);
            tempPath.lineTo(0, baseY);

            float freq = 0.003f + (layer * 0.0015f);
            float speed = 0.8f + (layer * 0.4f);
            float amplitude = 22f + (layer * 8f);

            for (float x = 0; x <= width; x += 30) {
                float y = baseY + (float) Math.sin((x * freq) + (timeSec * speed)) * amplitude;
                tempPath.lineTo(x, y);
            }
            tempPath.lineTo(width, height);
            tempPath.close();

            int alpha = (weatherStyle == WEATHER_STYLE_CYBER) ? 35 : 45;
            paintFill.setColor(Color.argb(alpha, 140, 180, 210));
            canvas.drawPath(tempPath, paintFill);
        }
    }

    private void drawSunnyLightMotes(Canvas canvas, int width, int height, long timeMs) {
        paintFill.setStyle(Paint.Style.FILL);
        float t = timeMs / 1000f;

        for (int i = 0; i < 32; i++) {
            float seed = i * 97.3f;
            float x = (float) ((Math.sin(t * 0.3f + seed) * 0.5f + 0.5f) * width);
            float y = (float) ((Math.cos(t * 0.25f + seed * 1.5f) * 0.5f + 0.5f) * height * 0.92f);
            float r = 2.0f + (float) Math.sin(t + seed) * 1.5f;

            paintFill.setColor(0x33FFEB3B);
            canvas.drawCircle(x, y, r * 2f, paintFill);
            paintFill.setColor(0x88FFF9C4);
            canvas.drawCircle(x, y, r, paintFill);
        }
    }

    private void handleLightning(Canvas canvas, int width, int height, float dt) {
        lightningTimer -= dt;
        if (lightningTimer <= 0f) {
            // Trigger new lightning strike every 3.5 to 7 seconds
            lightningActive = true;
            lightningAlpha = 0.85f;
            lightningTimer = 3.5f + random.nextFloat() * 4.0f;
            generateLightningBolt(width, height);
        }

        if (lightningActive) {
            // Ambient sky flash
            int flashAlpha = (int) (lightningAlpha * 140);
            paintFill.setStyle(Paint.Style.FILL);
            paintFill.setColor(Color.argb(flashAlpha, 230, 240, 255));
            canvas.drawRect(0, 0, width, height, paintFill);

            // Draw jagged branches
            paintStroke.setStyle(Paint.Style.STROKE);
            paintStroke.setColor(Color.argb((int) (lightningAlpha * 255), 255, 255, 255));
            paintStroke.setStrokeWidth(3.5f);

            for (float[] branch : lightningBranches) {
                canvas.drawLine(branch[0], branch[1], branch[2], branch[3], paintStroke);
            }

            lightningAlpha -= dt * 3.8f;
            if (lightningAlpha <= 0f) {
                lightningActive = false;
                lightningBranches.clear();
            }
        }
    }

    private void generateLightningBolt(int width, int height) {
        lightningBranches.clear();
        float startX = width * (0.25f + random.nextFloat() * 0.5f);
        float startY = height * 0.12f;

        float currX = startX;
        float currY = startY;

        while (currY < height * 0.65f) {
            float nextY = currY + 25f + random.nextFloat() * 35f;
            float nextX = currX + (random.nextFloat() * 70f - 35f);
            lightningBranches.add(new float[]{ currX, currY, nextX, nextY });

            // Branching offshoot
            if (random.nextFloat() < 0.35f) {
                float forkX = nextX + (random.nextFloat() * 60f - 30f);
                float forkY = nextY + 20f + random.nextFloat() * 30f;
                lightningBranches.add(new float[]{ nextX, nextY, forkX, forkY });
            }

            currX = nextX;
            currY = nextY;
        }
    }

    private void drawWeatherHud(Canvas canvas, int width, int height, boolean day) {
        String condName = getWeatherConditionName(weatherCode);
        String text = String.format(java.util.Locale.ENGLISH,
                "WEATHER // %d°C • %s • %s [30M SYNC]",
                Math.round(weatherTemp),
                condName.toUpperCase(java.util.Locale.ROOT),
                day ? "DAY" : "NIGHT");

        textPaint.setTextSize(24f);
        textPaint.setColor((hudTextColor & 0x00FFFFFF) | 0xCC000000);
        canvas.drawText(text, 36f, height - 36f, textPaint);
    }

    private String getWeatherConditionName(int code) {
        if (code == 0) return "Sereno";
        if (code == 1 || code == 2) return "Variabile";
        if (code == 3) return "Nuvoloso";
        if (code == 45 || code == 48) return "Nebbia";
        if (code >= 51 && code <= 55) return "Pioviggine";
        if (code >= 61 && code <= 65) return "Pioggia";
        if (code >= 71 && code <= 77) return "Neve";
        if (code >= 80 && code <= 82) return "Rovescio";
        if (code >= 95) return "Tempesta";
        return "Meteo";
    }

    // ═════════════════════════════════════════════════════════════════════════════
    // WALLPAPER 2: 3D ROTATING MOON PHASE RENDERER
    // ═════════════════════════════════════════════════════════════════════════════

    private void drawMoonWallpaper(Canvas canvas, int width, int height, long timeMs, float dt) {
        // Deep space cosmic background (cached)
        if (cachedCosmicBg == null || cachedCosmicW != width || cachedCosmicH != height) {
            cachedCosmicW = width;
            cachedCosmicH = height;
            cachedCosmicBg = new LinearGradient(0, 0, width, height,
                    0xFF02040A, 0xFF080D1A, Shader.TileMode.CLAMP);
        }
        bgPaint.setShader(cachedCosmicBg);
        canvas.drawRect(0, 0, width, height, bgPaint);

        // Twinkling Starfield
        if (moonShowStars) {
            drawStarfield(canvas, width, height, timeMs, 1.0f);
        }

        // Update 3D Moon axial rotation
        float rotSpeedRadPerSec = 0.12f;
        if (moonSpeed == MOON_SPEED_ZEN) rotSpeedRadPerSec = 0.04f;
        else if (moonSpeed == MOON_SPEED_FAST) rotSpeedRadPerSec = 0.28f;
        else if (moonSpeed == MOON_SPEED_PAUSED) rotSpeedRadPerSec = 0.0f;

        moonRotationAngle += rotSpeedRadPerSec * dt;
        if (moonRotationAngle > (float) (Math.PI * 2.0)) {
            moonRotationAngle -= (float) (Math.PI * 2.0);
        }

        // Center and Radius for Moon
        float cx = width * 0.50f;
        float cy = height * 0.44f;
        float radius = Math.min(width, height) * 0.32f;

        // Resolve Color Palette
        int primaryTint = getMoonPrimaryColor();
        int darkSideColor = 0xFF080B10; // Earthshine base

        // 1. Outer Holographic Corona / Aura
        drawMoonAtmosphericGlow(canvas, cx, cy, radius, primaryTint);

        // 2. Sci-Fi Cybernetic Orbital Ring (Behind Moon portion)
        if (moonShowRings) {
            drawOrbitalRing(canvas, cx, cy, radius, primaryTint, true, timeMs);
        }

        // 3. Render 3D Moon Sphere
        canvas.save();
        tempPath.reset();
        tempPath.addCircle(cx, cy, radius, Path.Direction.CW);
        canvas.clipPath(tempPath);

        // 3a. Base 3D Sphere Surface
        drawMoonSphereBase(canvas, cx, cy, radius);

        // 3b. 3D Rotating Lunar Craters & Maria Features
        drawRotatingLunarFeatures(canvas, cx, cy, radius, primaryTint);

        // 3c. Fixed Astronomical Phase Terminator & Shadow Mask
        drawMoonPhaseTerminator(canvas, cx, cy, radius, darkSideColor);

        // 3d. 3D Spherical Limb Darkening Shading
        drawMoonLimbShading(canvas, cx, cy, radius);

        canvas.restore();

        // 4. Moon Rim Accent
        paintStroke.setStyle(Paint.Style.STROKE);
        paintStroke.setStrokeWidth(1.8f);
        paintStroke.setColor(Color.argb(120, Color.red(primaryTint), Color.green(primaryTint), Color.blue(primaryTint)));
        canvas.drawCircle(cx, cy, radius, paintStroke);

        // 5. Sci-Fi Cybernetic Orbital Ring (Front Moon portion)
        if (moonShowRings) {
            drawOrbitalRing(canvas, cx, cy, radius, primaryTint, false, timeMs);
        }

        // 6. Optional Lunar HUD
        if (moonShowHud) {
            drawMoonHud(canvas, width, height);
        }
    }

    private int getMoonPrimaryColor() {
        if (customMoonColor != null) {
            return customMoonColor;
        }
        switch (moonTint) {
            case MOON_TINT_GREEN: return 0xFF00FF88;
            case MOON_TINT_CYAN: return 0xFF00E5FF;
            case MOON_TINT_BLOOD: return 0xFFFF3366;
            case MOON_TINT_AMETHYST: return 0xFFB388FF;
            default: return 0xFFE0E6ED; // Silver
        }
    }

    private void drawMoonAtmosphericGlow(Canvas canvas, float cx, float cy, float r, int tintColor) {
        int rA = Color.argb(45, Color.red(tintColor), Color.green(tintColor), Color.blue(tintColor));
        if (cachedMoonAtmosphereGlow == null || cachedMoonGlowCx != cx || cachedMoonGlowCy != cy || cachedMoonGlowR != r || cachedMoonGlowTint != tintColor) {
            cachedMoonGlowCx = cx;
            cachedMoonGlowCy = cy;
            cachedMoonGlowR = r;
            cachedMoonGlowTint = tintColor;
            moonGlowColors[0] = rA;
            moonGlowColors[1] = 0x15000000;
            moonGlowColors[2] = 0x00000000;
            cachedMoonAtmosphereGlow = new RadialGradient(cx, cy, r * 1.55f,
                    moonGlowColors, MOON_GLOW_STOPS, Shader.TileMode.CLAMP);
        }
        paintGlow.setShader(cachedMoonAtmosphereGlow);
        canvas.drawCircle(cx, cy, r * 1.55f, paintGlow);
        paintGlow.setShader(null);
    }

    private void drawMoonSphereBase(Canvas canvas, float cx, float cy, float r) {
        // Base textured regolith color (cached)
        if (cachedMoonBaseGrad == null || cachedMoonBaseCx != cx || cachedMoonBaseCy != cy || cachedMoonBaseR != r) {
            cachedMoonBaseCx = cx;
            cachedMoonBaseCy = cy;
            cachedMoonBaseR = r;
            cachedMoonBaseGrad = new RadialGradient(cx - r * 0.15f, cy - r * 0.15f, r * 1.2f,
                    0xFFD4DCE6, 0xFF8A95A5, Shader.TileMode.CLAMP);
        }
        paintFill.setStyle(Paint.Style.FILL);
        paintFill.setShader(cachedMoonBaseGrad);
        canvas.drawCircle(cx, cy, r, paintFill);
        paintFill.setShader(null);
    }

    private void drawRotatingLunarFeatures(Canvas canvas, float cx, float cy, float r, int tintColor) {
        // Render each lunar feature mapped onto the rotating 3D sphere
        for (LunarFeature feature : lunarFeatures) {
            // Projected longitude at current rotation
            float currentLon = (float) ((feature.lon + moonRotationAngle) % (2.0 * Math.PI));
            if (currentLon > Math.PI) currentLon -= (float) (2.0 * Math.PI);
            else if (currentLon < -Math.PI) currentLon += (float) (2.0 * Math.PI);

            // Depth z along line of sight (z > 0 means visible front hemisphere)
            float cosLat = (float) Math.cos(feature.lat);
            float sinLat = (float) Math.sin(feature.lat);
            float cosLon = (float) Math.cos(currentLon);
            float sinLon = (float) Math.sin(currentLon);

            float z = cosLat * cosLon;
            if (z <= 0.05f) continue; // Behind the sphere

            // Orthographic projection
            float px = cx + (r * cosLat * sinLon);
            float py = cy - (r * sinLat);

            // Foreshortening along rotation axis
            float radX = (feature.radius * r) * Math.max(0.12f, cosLon);
            float radY = (feature.radius * r);

            tempRect.set(px - radX, py - radY, px + radX, py + radY);

            if (feature.isBrightCrater) {
                // Bright crater like Tycho or Copernicus with ray lines
                paintFill.setStyle(Paint.Style.FILL);
                paintFill.setColor(0xEEFFFFFF);
                canvas.drawOval(tempRect, paintFill);

                if (moonDetail != MOON_DETAIL_MINIMAL) {
                    paintStroke.setStyle(Paint.Style.STROKE);
                    paintStroke.setStrokeWidth(1.2f);
                    paintStroke.setColor(0x88FFFFFF);
                    // Radial rays radiating outwards across lunar surface
                    for (int k = 0; k < 6; k++) {
                        float rayAngle = (float) (k * (Math.PI / 3.0));
                        float rayLen = radY * 3.5f * z;
                        canvas.drawLine(px, py, px + (float) Math.cos(rayAngle) * rayLen,
                                py + (float) Math.sin(rayAngle) * rayLen, paintStroke);
                    }
                }
            } else {
                // Basaltic dark mare basin
                int mareColor = (moonDetail == MOON_DETAIL_CYBER)
                        ? Color.argb(160, 25, 38, 55)
                        : Color.argb(190, 70, 78, 90);
                paintFill.setStyle(Paint.Style.FILL);
                paintFill.setColor(mareColor);
                canvas.drawOval(tempRect, paintFill);

                if (moonDetail == MOON_DETAIL_CYBER) {
                    // Stylized cybernetic vector contour
                    paintStroke.setStyle(Paint.Style.STROKE);
                    paintStroke.setStrokeWidth(1.2f);
                    paintStroke.setColor(Color.argb(80, Color.red(tintColor), Color.green(tintColor), Color.blue(tintColor)));
                    canvas.drawOval(tempRect, paintStroke);
                }
            }
        }
    }

    /**
     * Renders the fixed astronomical phase terminator over the rotating 3D moon sphere.
     * The light direction is locked to the real lunar phase while surface rotates beneath!
     */
    private void drawMoonPhaseTerminator(Canvas canvas, float cx, float cy, float r, int darkColor) {
        if (currentMoonData == null) return;

        double phase = currentMoonData.phase; // 0.0 .. 1.0
        boolean isSouthern = currentMoonData.isSouthern;

        // Phase angle in radians
        double alpha = phase * 2.0 * Math.PI;
        // Illuminated fraction k = (1 - cos(alpha)) / 2
        // Terminator semi-minor axis b = r * cos(alpha)
        float b = (float) (r * Math.cos(alpha));

        // Waxing vs Waning
        boolean isWaxing = phase < 0.5;
        // In Southern Hemisphere, illumination is horizontally mirrored
        if (isSouthern) isWaxing = !isWaxing;

        tempPath.reset();

        // Build the shadow polygon/path that covers the dark fraction of the lunar disc
        if (isWaxing) {
            // Shadow covers the LEFT side of the moon
            tempPath.moveTo(cx, cy - r);
            // Outer circular arc on left side from Top to Bottom
            moonOvalRect.set(cx - r, cy - r, cx + r, cy + r);
            tempPath.arcTo(moonOvalRect, 270f, -180f, false);

            // Elliptical terminator line returning from Bottom to Top
            moonOvalRect.set(cx - Math.abs(b), cy - r, cx + Math.abs(b), cy + r);
            if (b >= 0) {
                // Crescent phase: terminator curves into the right hemisphere
                tempPath.arcTo(moonOvalRect, 90f, -180f, false);
            } else {
                // Gibbous phase: terminator curves into the left hemisphere
                tempPath.arcTo(moonOvalRect, 90f, 180f, false);
            }
        } else {
            // Waning: Shadow covers the RIGHT side of the moon
            tempPath.moveTo(cx, cy - r);
            // Outer circular arc on right side from Top to Bottom
            moonOvalRect.set(cx - r, cy - r, cx + r, cy + r);
            tempPath.arcTo(moonOvalRect, 270f, 180f, false);

            // Elliptical terminator line returning from Bottom to Top
            moonOvalRect.set(cx - Math.abs(b), cy - r, cx + Math.abs(b), cy + r);
            if (b >= 0) {
                // Crescent phase: terminator curves into the left hemisphere
                tempPath.arcTo(moonOvalRect, 90f, 180f, false);
            } else {
                // Gibbous phase: terminator curves into the right hemisphere
                tempPath.arcTo(moonOvalRect, 90f, -180f, false);
            }
        }
        tempPath.close();

        // Fill the shadow mask with "Earthshine" darkness (92% opacity dark charcoal)
        // This ensures the rotating craters on the dark side remain subtly discernable!
        shadowPaint.setStyle(Paint.Style.FILL);
        shadowPaint.setColor(0xED05070B);
        canvas.drawPath(tempPath, shadowPaint);

        // Soft penumbra blur stroke along the terminator line
        paintStroke.setStyle(Paint.Style.STROKE);
        paintStroke.setStrokeWidth(5.0f);
        paintStroke.setColor(0x55000000);
        canvas.drawPath(tempPath, paintStroke);
    }

    private void drawMoonLimbShading(Canvas canvas, float cx, float cy, float r) {
        // 3D Spherical edge shading to give full depth volume (cached)
        if (cachedMoonLimbGrad == null || cachedMoonLimbCx != cx || cachedMoonLimbCy != cy || cachedMoonLimbR != r) {
            cachedMoonLimbCx = cx;
            cachedMoonLimbCy = cy;
            cachedMoonLimbR = r;
            cachedMoonLimbGrad = new RadialGradient(cx, cy, r,
                    MOON_LIMB_COLORS, MOON_LIMB_STOPS, Shader.TileMode.CLAMP);
        }
        paintFill.setStyle(Paint.Style.FILL);
        paintFill.setShader(cachedMoonLimbGrad);
        canvas.drawCircle(cx, cy, r, paintFill);
        paintFill.setShader(null);
    }

    private void drawOrbitalRing(Canvas canvas, float cx, float cy, float r, int tintColor,
                                 boolean drawBehind, long timeMs) {
        float ringW = r * 2.5f;
        float ringH = r * 0.65f;
        float tiltDeg = -22.0f;

        canvas.save();
        canvas.translate(cx, cy);
        canvas.rotate(tiltDeg);

        tempRect.set(-ringW * 0.5f, -ringH * 0.5f, ringW * 0.5f, ringH * 0.5f);

        paintStroke.setStyle(Paint.Style.STROKE);
        paintStroke.setStrokeWidth(2.0f);
        int ringAlpha = drawBehind ? 50 : 130;
        paintStroke.setColor(Color.argb(ringAlpha, Color.red(tintColor), Color.green(tintColor), Color.blue(tintColor)));

        // Draw upper half (behind) or lower half (in front)
        if (drawBehind) {
            canvas.drawArc(tempRect, 180f, 180f, false, paintStroke);
        } else {
            canvas.drawArc(tempRect, 0f, 180f, false, paintStroke);

            // Sci-fi segmented holographic tick marks on front ring
            float timePulse = (float) Math.sin((timeMs / 1000.0) * 2.0);
            paintStroke.setStrokeWidth(3.5f);
            paintStroke.setColor(Color.argb(180, Color.red(tintColor), Color.green(tintColor), Color.blue(tintColor)));
            canvas.drawArc(tempRect, 35f + timePulse * 15f, 25f, false, paintStroke);
            canvas.drawArc(tempRect, 120f - timePulse * 15f, 30f, false, paintStroke);
        }

        canvas.restore();
    }

    private void drawStarfield(Canvas canvas, int width, int height, long timeMs, float alphaFactor) {
        paintFill.setStyle(Paint.Style.FILL);
        float timeSec = timeMs / 1000.0f;

        for (Star s : stars) {
            float twinkle = (float) (Math.sin(timeSec * s.twinkleSpeed + s.phase) * 0.5 + 0.5);
            int alpha = (int) (twinkle * 220 * alphaFactor);
            paintFill.setColor(Color.argb(alpha, 255, 255, 255));

            float sx = s.xNorm * width;
            float sy = s.yNorm * height;
            canvas.drawCircle(sx, sy, s.size, paintFill);
        }
    }

    private void drawMoonHud(Canvas canvas, int width, int height) {
        if (currentMoonData == null || currentMoonData.phaseName == null) return;
        textPaint.setTextSize(24f);
        textPaint.setColor((hudTextColor & 0x00FFFFFF) | 0xCC000000);

        String line1 = String.format(java.util.Locale.ENGLISH,
                "LUNAR // %s • %s ILLUMINATA",
                currentMoonData.phaseName.toUpperCase(java.util.Locale.ROOT),
                currentMoonData.getFormattedIllumination());

        String line2 = String.format(java.util.Locale.ENGLISH,
                "AGE: %.1f DAYS • HEMISPHERE: %s • ROT: 3D LIVE",
                currentMoonData.moonAgeDays,
                currentMoonData.isSouthern ? "SOUTH" : "NORTH");

        canvas.drawText(line1, 36f, height - 60f, textPaint);
        textPaint.setColor((hudTextColor & 0x00FFFFFF) | 0x88000000);
        textPaint.setTextSize(19f);
        canvas.drawText(line2, 36f, height - 32f, textPaint);
    }
}
