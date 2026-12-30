package io.github.spaghettotech.polpo;

import android.service.wallpaper.WallpaperService;
import android.view.SurfaceHolder;
import android.view.Surface;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.media.MediaPlayer;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;

public class PolpoWallpaperService extends WallpaperService {

    private static final String TAG = "PolpoWallpaper";
    public static final String ACTION_RELOAD_WALLPAPER = "polpo.RELOAD_WALLPAPER";
    public static final String ACTION_PAUSE_WALLPAPER = "polpo.PAUSE_WALLPAPER";
    public static final String ACTION_RESUME_WALLPAPER = "polpo.RESUME_WALLPAPER";

    // ── Video wallpaper outside the launcher (Recents, transparent apps) ──
    // The launcher draws the video itself while it is in front (instant
    // unlock). Everywhere else the system shows this engine, which plays the
    // same video muted on its own surface, but only while the launcher is
    // NOT in front and the keyguard is not showing, so a single decoder is
    // active at a time.
    private static volatile boolean sLauncherInFront = false;
    private static final java.util.Set<WallEngine> sEngines =
            java.util.Collections.newSetFromMap(new java.util.WeakHashMap<>());

    /** Called by MainActivity from onResume (true) and onPause (false). */
    public static void setLauncherInFront(boolean inFront) {
        if (sLauncherInFront == inFront)
            return;
        sLauncherInFront = inFront;
        WallEngine[] list;
        synchronized (sEngines) {
            list = sEngines.toArray(new WallEngine[0]);
        }
        for (WallEngine e : list) {
            if (e != null)
                e.onLauncherFrontChanged();
        }
    }

    @Override
    public Engine onCreateEngine() {
        WallEngine e = new WallEngine();
        synchronized (sEngines) {
            sEngines.add(e);
        }
        return e;
    }

    private class WallEngine extends Engine {

        private MediaPlayer mediaPlayer;
        private Bitmap bitmap;
        private volatile boolean surfaceReady = false;
        private boolean isVideo = false;
        private boolean isPrepared = false;
        private volatile boolean isPausedByApp = false;
        private String currentUriStr = null;
        private final Handler handler = new Handler(Looper.getMainLooper());
        private DynamicWallpaperRenderer dynamicRenderer = null;
        private volatile boolean isDynamicMode = false;
        // The animated scenes are drawn with a software canvas. They used to
        // be rendered on the main looper, which is also Polpo Launcher's UI
        // thread: every 33 ms the launcher lost a large slice of each frame,
        // so scrolling anywhere in the home stuttered whenever the Polpo Launcher
        // live wallpaper was active. Frames are now rendered on a dedicated
        // background thread; renderLock serialises the renderer configuration
        // and every surface lock between that thread and the main thread.
        private final Object renderLock = new Object();
        private android.os.HandlerThread renderThread = null;
        private Handler renderHandler = null;

        private Handler renderHandler() {
            if (renderHandler == null) {
                renderThread = new android.os.HandlerThread("polpo-wallpaper",
                        android.os.Process.THREAD_PRIORITY_DISPLAY);
                renderThread.start();
                renderHandler = new Handler(renderThread.getLooper());
            }
            return renderHandler;
        }

        // Render-thread only: scheduled start of the current frame.
        private long loopStartMs = 0L;

        private final Runnable dynamicLoopRunnable = new Runnable() {
            @Override
            public void run() {
                if (!surfaceReady || !isVisible() || !isDynamicMode || isPausedByApp) return;
                long startMs = android.os.SystemClock.uptimeMillis();
                lastSceneMs = startMs;
                if (startMs - loopStartMs > 33L)
                    loopStartMs = startMs; // first frame or after a pause
                synchronized (renderLock) {
                    if (!surfaceReady || !isDynamicMode || dynamicRenderer == null)
                        return;
                    Canvas c = null;
                    try {
                        c = lockSurfaceCanvas(getSurfaceHolder());
                        if (c != null) {
                            dynamicRenderer.draw(c, c.getWidth(), c.getHeight(), System.currentTimeMillis());
                        }
                    } catch (Exception ignored) {
                    } finally {
                        if (c != null) {
                            try { getSurfaceHolder().unlockCanvasAndPost(c); } catch (Exception ignored) {}
                        }
                    }
                }
                if (surfaceReady && isVisible() && isDynamicMode && !isPausedByApp) {
                    // 1.18.5: fixed rate (~30 fps), never slowed down while
                    // the user touches or drags. The next frame is timed
                    // from the start of this one, so the drawing time does
                    // not stretch the interval; motion follows real time.
                    long now = android.os.SystemClock.uptimeMillis();
                    long next = loopStartMs + 33L;
                    if (next <= now)
                        next = now + 4L; // late: catch up without a burst
                    loopStartMs = next;
                    // One chain only: a start from outside may have come
                    // in while this frame was drawn.
                    renderHandler().removeCallbacks(this);
                    renderHandler().postAtTime(this, next);
                }
            }
        };

        private volatile long lastSceneMs = 0L;

        /** While it can be seen: a scene that stands still is started again. */
        private final Runnable watchRunnable = new Runnable() {
            @Override
            public void run() {
                if (!isVisible())
                    return;
                if (isDynamicMode && surfaceReady && isInteractive()
                        && android.os.SystemClock.uptimeMillis() - lastSceneMs > 700L) {
                    isPausedByApp = false;
                    renderHandler().removeCallbacks(dynamicLoopRunnable);
                    renderHandler().post(dynamicLoopRunnable);
                }
                if (evPath != null)
                    watchEngineVideo();
                handler.postDelayed(this, 1_000L);
            }
        };

        private int evWatchPos = -1, evStill = 0;

        /** Playback behind other apps that never started or stands still. */
        private void watchEngineVideo() {
            if (!surfaceReady || sLauncherInFront || !isInteractive() || isKeyguardShowing()) {
                evWatchPos = -1;
                evStill = 0;
                return;
            }
            int pos = -1;
            try {
                if (evPlayer != null && evPrepared && evPlayer.isPlaying())
                    pos = evPlayer.getCurrentPosition();
            } catch (Exception ignored) {
            }
            if (pos >= 0 && pos != evWatchPos) {
                evStill = 0;
            } else if (++evStill == 1) {
                if (pos < 0 && evErrors == 0)
                    updateEngineVideo();
            } else if (evStill >= (evFailed ? 20 : 8)) {
                evStill = 0;
                evFailed = false;
                evErrors = 0;
                releaseEnginePlayer(true);
                updateEngineVideo();
            }
            evWatchPos = pos;
        }

        // Generation counter: incremented on every reload so stale async callbacks are ignored
        private int generation = 0;
        private int videoRetryCount = 0;
        private final android.graphics.Matrix renderMatrix = new android.graphics.Matrix();
        private final Paint renderPaint = new Paint(Paint.FILTER_BITMAP_FLAG);

        // ── Engine video (Recents / behind transparent apps) ────────────────
        private String evPath = null;          // local video file, null = not in engine-video mode
        private MediaPlayer evPlayer = null;
        private boolean evPrepared = false;
        private int evGen = 0;
        private int evErrors = 0;
        // A software canvas was locked on the current surface: Android keeps
        // it connected as a CPU producer, so a decoder can no longer attach.
        private boolean evSurfaceCpu = false;
        // The current surface already shows a video frame (or the poster).
        private boolean evHasContent = false;
        // The surface was asked to be rebuilt (format toggle) to free it.
        private boolean evRecreateRequested = false;
        private boolean evFailed = false;      // playback impossible on this surface: still poster
        private String evPosterKey = null;     // poster drawn by canvas in the fallback
        private int surfaceFormat = android.graphics.PixelFormat.RGBA_8888;
        private static final long EV_RELEASE_DELAY_MS = 6_000L;

        // While the launcher is in front the engine decoder is kept prepared
        // (paused, invisible): opening Recents then starts the video at once
        // instead of showing a still frame while a new decoder prepares.
        private static final long EV_WARM_DELAY_MS = 1_200L;

        private final Runnable evReleaseRunnable = () -> releaseEnginePlayer(true);
        private final Runnable evWarmRunnable = () -> {
            if (evPath != null && evPlayer == null && surfaceReady && !evFailed
                    && !evSurfaceCpu && sLauncherInFront && isInteractive())
                createEnginePlayer(false);
        };
        private final Runnable evUpdateRunnable = this::updateEngineVideo;

        private Canvas lockSurfaceCanvas(SurfaceHolder holder) {
            if (holder == null)
                return null;
            Canvas c = holder.lockCanvas();
            if (c != null)
                evSurfaceCpu = true;
            return c;
        }

        void onLauncherFrontChanged() {
            handler.removeCallbacks(evUpdateRunnable);
            if (Looper.myLooper() == Looper.getMainLooper())
                updateEngineVideo(); // pause at once: one active decoder
            else
                handler.post(evUpdateRunnable);
        }

        private long evShownStamp = 0L;

        private boolean isInteractive() {
            try {
                android.os.PowerManager pm = (android.os.PowerManager) getSystemService(POWER_SERVICE);
                return pm == null || pm.isInteractive();
            } catch (Exception e) {
                return true;
            }
        }

        private boolean isKeyguardShowing() {
            try {
                android.app.KeyguardManager km = (android.app.KeyguardManager) getSystemService(KEYGUARD_SERVICE);
                return km != null && km.isKeyguardLocked();
            } catch (Exception e) {
                return false;
            }
        }

        /**
         * Decides, from the current state, whether the engine video plays,
         * holds a still frame or is released. Main thread only.
         */
        private void updateEngineVideo() {
            if (evPath == null)
                return;
            if (!surfaceReady) {
                pauseEnginePlayer();
                return;
            }
            boolean visible = isVisible();
            boolean wantPlay = visible && !sLauncherInFront && !isKeyguardShowing();
            if (evSurfaceCpu || evFailed) {
                if (wantPlay && !evFailed && !evRecreateRequested) {
                    // Rebuild the surface so the decoder can attach to a
                    // fresh one; onSurfaceCreated() comes back here.
                    evRecreateRequested = true;
                    surfaceFormat = surfaceFormat == android.graphics.PixelFormat.RGBA_8888
                            ? android.graphics.PixelFormat.RGBX_8888
                            : android.graphics.PixelFormat.RGBA_8888;
                    try {
                        getSurfaceHolder().setFormat(surfaceFormat);
                    } catch (Exception e) {
                        evFailed = true;
                    }
                    return;
                }
                if (!evHasContent)
                    drawEnginePoster();
                return;
            }
            handler.removeCallbacks(evReleaseRunnable);
            if (wantPlay) {
                if (evPlayer == null) {
                    createEnginePlayer(true);
                } else if (evPrepared) {
                    try {
                        if (!evPlayer.isPlaying()) {
                            // Start first, then align on the nearest key
                            // frame of the launcher's position: a fast seek,
                            // so the hand-off shows motion at once instead
                            // of a still frame while an exact seek decodes.
                            evPlayer.start();
                            int pos = LauncherVideoWallpaperView.sharedPositionFor(evPath);
                            if (pos >= 0)
                                seekEngineFast(pos);
                        }
                    } catch (Exception e) {
                        engineVideoError("start: " + e.getMessage());
                    }
                }
                // else: starts in onPrepared
            } else {
                // Keep the still frame equal to where the launcher stopped:
                // the lock screen then shows the exact picture the launcher
                // shows after unlock. Rendered while visible, or while the
                // screen is off (never while an app is being opened).
                long stamp = LauncherVideoWallpaperView.sharedStamp();
                boolean stale = stamp > evShownStamp || !evHasContent;
                if (stale && (visible || !isInteractive())) {
                    evShownStamp = stamp;
                    if (evPlayer == null) {
                        createEnginePlayer(false);
                        return;
                    }
                    if (evPrepared) {
                        int pos = LauncherVideoWallpaperView.sharedPositionFor(evPath);
                        if (pos >= 0)
                            seekEngine(pos);
                    }
                }
                pauseEnginePlayer();
                handler.removeCallbacks(evWarmRunnable);
                if (sLauncherInFront && isInteractive()) {
                    // The launcher plays its own copy: keep this decoder
                    // prepared and paused (one active decoder at a time) so
                    // the hand-off to Recents is instant. The warm-up waits
                    // a moment so it never competes with the launcher's own
                    // resume.
                    if (evPlayer == null && !evFailed)
                        handler.postDelayed(evWarmRunnable, EV_WARM_DELAY_MS);
                } else if (evPlayer != null) {
                    handler.postDelayed(evReleaseRunnable, EV_RELEASE_DELAY_MS);
                }
            }
        }

        private void seekEngineFast(int pos) {
            if (evPlayer == null)
                return;
            try {
                int cur = evPlayer.getCurrentPosition();
                if (Math.abs(cur - pos) < 250)
                    return;
                if (Build.VERSION.SDK_INT >= 26)
                    evPlayer.seekTo(pos, MediaPlayer.SEEK_CLOSEST_SYNC);
                else
                    evPlayer.seekTo(pos);
            } catch (Exception ignored) {
            }
        }

        private void seekEngine(int pos) {
            if (evPlayer == null)
                return;
            try {
                if (Build.VERSION.SDK_INT >= 26)
                    evPlayer.seekTo(pos, MediaPlayer.SEEK_CLOSEST);
                else
                    evPlayer.seekTo(pos);
            } catch (Exception ignored) {
            }
        }

        private void createEnginePlayer(final boolean playWhenReady) {
            final String path = evPath;
            if (path == null || evPlayer != null)
                return;
            Surface surface = getSurfaceHolder().getSurface();
            if (surface == null || !surface.isValid())
                return;
            final int myGen = ++evGen;
            MediaPlayer mp = new MediaPlayer();
            try {
                mp.setDataSource(path);
                mp.setSurface(surface);
                mp.setLooping(true);
                mp.setVolume(0f, 0f);
                mp.setScreenOnWhilePlaying(false);
                mp.setVideoScalingMode(MediaPlayer.VIDEO_SCALING_MODE_SCALE_TO_FIT_WITH_CROPPING);
            } catch (Exception e) {
                releasePlayerSync(mp);
                engineVideoError("setup: " + e.getMessage());
                return;
            }
            mp.setOnPreparedListener(p -> {
                if (myGen != evGen || evPlayer != p) {
                    new Thread(() -> releasePlayerSync(p)).start();
                    return;
                }
                evPrepared = true;
                try {
                    p.setVideoScalingMode(MediaPlayer.VIDEO_SCALING_MODE_SCALE_TO_FIT_WITH_CROPPING);
                } catch (Exception ignored) {
                }
                int pos = LauncherVideoWallpaperView.sharedPositionFor(path);
                if (pos < 0) {
                    try {
                        SharedPreferences prefs = getSharedPreferences("polpo_prefs", MODE_PRIVATE);
                        if (path.equals(prefs.getString("wallpaper_video_poster_src", "")))
                            pos = prefs.getInt("wallpaper_video_poster_pos", 0);
                    } catch (Exception ignored) {
                    }
                }
                // Seeking a prepared, paused player renders that frame, so
                // the surface is never left blank.
                seekEngine(Math.max(0, pos));
                updateEngineVideo();
            });
            mp.setOnInfoListener((p, what, extra) -> {
                if (what == MediaPlayer.MEDIA_INFO_VIDEO_RENDERING_START && myGen == evGen) {
                    evHasContent = true;
                    evErrors = 0;
                }
                return false;
            });
            mp.setOnSeekCompleteListener(p -> {
                if (myGen == evGen)
                    evHasContent = true;
            });
            // Seamless-loop fallback for decoders that stop at the end.
            mp.setOnCompletionListener(p -> {
                if (myGen != evGen || !evPrepared)
                    return;
                try {
                    p.seekTo(0);
                    p.start();
                } catch (Exception ignored) {
                }
            });
            mp.setOnErrorListener((p, what, extra) -> {
                if (myGen == evGen)
                    engineVideoError("decoder " + what + "/" + extra);
                return true;
            });
            evPlayer = mp;
            evPrepared = false;
            try {
                mp.prepareAsync();
            } catch (Exception e) {
                engineVideoError("prepare: " + e.getMessage());
            }
        }

        private void engineVideoError(String why) {
            Log.w(TAG, "engine video: " + why);
            releaseEnginePlayer(false);
            evErrors++;
            if (evErrors <= 3) {
                handler.postDelayed(evUpdateRunnable, 800L * evErrors);
            } else {
                // Give up on this surface: keep the saved still frame.
                evFailed = true;
                if (!evHasContent)
                    drawEnginePoster();
            }
        }

        private void pauseEnginePlayer() {
            if (evPlayer == null || !evPrepared)
                return;
            try {
                if (evPlayer.isPlaying()) {
                    evPlayer.pause();
                    LauncherVideoWallpaperView.publishSharedPosition(evPath, evPlayer.getCurrentPosition());
                    evShownStamp = LauncherVideoWallpaperView.sharedStamp();
                }
            } catch (Exception ignored) {
            }
        }

        /** Frees the decoder; the surface keeps showing its last frame. */
        private void releaseEnginePlayer(boolean keepPosition) {
            handler.removeCallbacks(evReleaseRunnable);
            handler.removeCallbacks(evWarmRunnable);
            final MediaPlayer old = evPlayer;
            if (old == null)
                return;
            if (keepPosition && evPrepared) {
                try {
                    if (old.isPlaying())
                        old.pause();
                    LauncherVideoWallpaperView.publishSharedPosition(evPath, old.getCurrentPosition());
                    evShownStamp = LauncherVideoWallpaperView.sharedStamp();
                } catch (Exception ignored) {
                }
            }
            evGen++;
            evPlayer = null;
            evPrepared = false;
            new Thread(() -> releasePlayerSync(old)).start();
        }

        /** Canvas fallback: the still frame the launcher saved. */
        private void drawEnginePoster() {
            File poster = new File(getFilesDir(), "video_wallpaper_poster.jpg");
            if (!poster.exists())
                return;
            SharedPreferences prefs = getSharedPreferences("polpo_prefs", MODE_PRIVATE);
            String key = "poster#" + prefs.getLong("wallpaper_video_poster_ts", 0L);
            if (key.equals(evPosterKey) && bitmap != null && !bitmap.isRecycled()) {
                renderBitmap(getSurfaceHolder());
                evHasContent = true;
                return;
            }
            evPosterKey = key;
            evHasContent = true;
            drawImage(Uri.fromFile(poster), generation, 0);
        }

        private void leaveEngineVideoMode() {
            if (evPath == null)
                return;
            releaseEnginePlayer(true);
            evPath = null;
            evPosterKey = null;
        }

        private final Runnable reloadRunnable = this::reloadWallpaperNow;

        private final BroadcastReceiver reloadReceiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                if (intent == null) return;
                String action = intent.getAction();
                if (ACTION_PAUSE_WALLPAPER.equals(action)) {
                    isPausedByApp = true;
                    renderHandler().removeCallbacks(dynamicLoopRunnable);
                    if (mediaPlayer != null && isPrepared) {
                        try { if (mediaPlayer.isPlaying()) mediaPlayer.pause(); } catch (Exception ignored) {}
                    }
                } else if (ACTION_RESUME_WALLPAPER.equals(action)) {
                    isPausedByApp = false;
                    if (surfaceReady && isVisible()) {
                        if (isDynamicMode) {
                            renderHandler().removeCallbacks(dynamicLoopRunnable);
                            renderHandler().post(dynamicLoopRunnable);
                        } else if (isVideo && mediaPlayer != null && isPrepared) {
                            try { if (!mediaPlayer.isPlaying()) mediaPlayer.start(); } catch (Exception ignored) {}
                        }
                    }
                } else {
                    Log.d(TAG, "Reload wallpaper broadcast received");
                    reloadWallpaper();
                }
            }
        };

        private final SharedPreferences.OnSharedPreferenceChangeListener prefListener =
                (prefs, key) -> {
                    if (key != null && (key.startsWith("weather_") || key.startsWith("moon_") || key.startsWith("custom_")
                            || key.startsWith("sea_") || key.startsWith("mountains_") || key.startsWith("forest_")
                            || key.startsWith("desert_") || key.startsWith("cliff_")
                            || "wallpaper_uri_raw".equals(key) || "launcher_wallpaper_mode".equals(key) || "wallpaper_uri".equals(key)
                            || "wallpaper_video_poster_ts".equals(key))) {
                        reloadWallpaper();
                    }
                };

        @Override
        public void onCreate(SurfaceHolder surfaceHolder) {
            super.onCreate(surfaceHolder);
            surfaceHolder.setFormat(surfaceFormat);
            try {
                IntentFilter filter = new IntentFilter();
                filter.addAction(ACTION_RELOAD_WALLPAPER);
                filter.addAction(ACTION_PAUSE_WALLPAPER);
                filter.addAction(ACTION_RESUME_WALLPAPER);
                // Private app broadcasts only: never expose the receiver.
                androidx.core.content.ContextCompat.registerReceiver(
                        PolpoWallpaperService.this, reloadReceiver, filter,
                        androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED);
            } catch (Exception e) {
                Log.w(TAG, "Error registering reload receiver: " + e.getMessage());
            }

            try {
                SharedPreferences prefs = getSharedPreferences("polpo_prefs", MODE_PRIVATE);
                prefs.registerOnSharedPreferenceChangeListener(prefListener);
            } catch (Exception e) {
                Log.w(TAG, "Error registering pref listener: " + e.getMessage());
            }
        }

        private void reloadWallpaper() {
            // Debounce rapid reload calls to avoid saturating hardware codecs
            handler.removeCallbacks(reloadRunnable);
            handler.postDelayed(reloadRunnable, 300);
        }

        private void reloadWallpaperNow() {
            // Bump generation: all in-flight async callbacks from previous load will no-op
            generation++;
            final int myGen = generation;

            currentUriStr = null;
            isVideo = false;
            isDynamicMode = false;
            isPrepared = false;
            isPausedByApp = false;
            renderHandler().removeCallbacks(dynamicLoopRunnable);

            // Take ownership of old resources
            final MediaPlayer oldPlayer = mediaPlayer;
            mediaPlayer = null;
            final Bitmap oldBitmap = bitmap;
            bitmap = null;

            // Release old resources on background thread, then trigger draw
            new Thread(() -> {
                releasePlayerSync(oldPlayer);
                recycleBitmapSync(oldBitmap);
                handler.post(() -> {
                    if (generation == myGen) {
                        draw(myGen);
                    }
                });
            }).start();
        }

        // ── Surface lifecycle ───────────────────────────────────────────────

        @Override
        public void onSurfaceCreated(SurfaceHolder holder) {
            super.onSurfaceCreated(holder);
            holder.setFormat(surfaceFormat);
            surfaceReady = true;
            // A new surface has no producer attached and no content yet.
            evSurfaceCpu = false;
            evHasContent = false;
            evRecreateRequested = false;
            evFailed = false;
            evErrors = 0;
            if (evPath != null) {
                // The old player rendered into the previous surface.
                releaseEnginePlayer(true);
                updateEngineVideo();
                return;
            }

            Surface surface = holder.getSurface();
            if (isVideo && mediaPlayer != null && isPrepared && surface != null && surface.isValid()) {
                try {
                    mediaPlayer.setSurface(surface);
                    if (!mediaPlayer.isPlaying()) {
                        mediaPlayer.start();
                    }
                    return;
                } catch (Exception e) {
                    Log.w(TAG, "Reattaching surface failed: " + e.getMessage());
                    reloadWallpaper();
                    return;
                }
            }
            draw(generation);
        }

        @Override
        public void onSurfaceChanged(SurfaceHolder holder, int format, int width, int height) {
            super.onSurfaceChanged(holder, format, width, height);
            if (isDynamicMode) {
                return;
            }
            if (evPath != null) {
                if (evPlayer == null && evSurfaceCpu && bitmap != null && !bitmap.isRecycled())
                    renderBitmap(holder);
                updateEngineVideo();
                return;
            }
            if (!isVideo) {
                if (bitmap != null && !bitmap.isRecycled()) {
                    renderBitmap(holder);
                } else {
                    draw(generation);
                }
            } else if (mediaPlayer != null && isPrepared) {
                try {
                    Surface surface = holder.getSurface();
                    if (surface != null && surface.isValid()) {
                        mediaPlayer.setSurface(surface);
                    }
                } catch (Exception ignored) {
                }
            } else if (mediaPlayer == null) {
                draw(generation);
            }
        }

        @Override
        public void onSurfaceDestroyed(SurfaceHolder holder) {
            // Wait for a frame in progress on the render thread before the
            // surface goes away.
            synchronized (renderLock) {
                surfaceReady = false;
            }
            super.onSurfaceDestroyed(holder);
            if (evPath != null)
                releaseEnginePlayer(true);
            if (mediaPlayer != null) {
                try {
                    if (mediaPlayer.isPlaying()) mediaPlayer.pause();
                } catch (Exception ignored) {}
                // Do NOT call setSurface(null) here: causes native codec errors on many devices
            }
        }

        @Override
        public void onVisibilityChanged(boolean visible) {
            handler.removeCallbacks(watchRunnable);
            if (visible)
                handler.postDelayed(watchRunnable, 1_000L);
            if (evPath != null) {
                updateEngineVideo();
                return;
            }
            // The launcher only pauses the engine while the screen goes off:
            // becoming visible again (screen on, Recents) always resumes it,
            // also when the launcher was not opened in between.
            if (visible)
                isPausedByApp = false;
            if (visible && !isPausedByApp) {
                if (isDynamicMode) {
                    renderHandler().removeCallbacks(dynamicLoopRunnable);
                    renderHandler().post(dynamicLoopRunnable);
                } else if (isVideo) {
                    if (mediaPlayer != null && isPrepared) {
                        try {
                            if (!mediaPlayer.isPlaying()) {
                                mediaPlayer.start();
                            }
                        } catch (Exception e) {
                            Log.w(TAG, "onVisibilityChanged resume error: " + e.getMessage());
                            reloadWallpaper();
                        }
                    } else if (mediaPlayer == null) {
                        reloadWallpaperNow();
                    }
                } else {
                    draw(generation);
                }
            } else {
                renderHandler().removeCallbacks(dynamicLoopRunnable);
                if (mediaPlayer != null && isPrepared) {
                    try {
                        if (mediaPlayer.isPlaying()) {
                            mediaPlayer.pause();
                        }
                    } catch (Exception ignored) {}
                }
            }
        }

        @Override
        public void onDestroy() {
            super.onDestroy();
            generation++; // prevent any pending callbacks from firing
            handler.removeCallbacksAndMessages(null);
            synchronized (sEngines) {
                sEngines.remove(this);
            }
            releaseEnginePlayer(true);
            if (renderHandler != null) {
                renderHandler.removeCallbacksAndMessages(null);
                try { renderThread.quitSafely(); } catch (Exception ignored) {}
            }
            try { unregisterReceiver(reloadReceiver); } catch (Exception ignored) {}
            try {
                SharedPreferences prefs = getSharedPreferences("polpo_prefs", MODE_PRIVATE);
                prefs.unregisterOnSharedPreferenceChangeListener(prefListener);
            } catch (Exception ignored) {}

            final MediaPlayer oldPlayer = mediaPlayer;
            mediaPlayer = null;
            final Bitmap oldBitmap = bitmap;
            bitmap = null;
            new Thread(() -> {
                releasePlayerSync(oldPlayer);
                recycleBitmapSync(oldBitmap);
            }).start();
        }

        // ── Core draw dispatcher ────────────────────────────────────────────

        private void draw(int myGen) {
            synchronized (renderLock) {
                drawLocked(myGen);
            }
        }

        private void drawLocked(int myGen) {
            if (!surfaceReady) return;
            if (myGen != generation) return;

            SharedPreferences prefs = getSharedPreferences("polpo_prefs", MODE_PRIVATE);
            String mode = prefs.getString("launcher_wallpaper_mode", "default");
            boolean stillEngineVideo = "custom".equals(mode) && prefs.getBoolean("wallpaper_is_video", false);
            if (!stillEngineVideo && evPath != null)
                leaveEngineVideoMode();

            boolean isDyn = "weather".equals(mode) || "moon".equals(mode) || "sea".equals(mode)
                    || "mountains".equals(mode) || "forest".equals(mode) || "desert".equals(mode)
                    || "cliff_lighthouse".equals(mode);

            if (isDyn) {
                currentUriStr = mode;
                isVideo = false;
                isDynamicMode = true;
                if (dynamicRenderer == null) {
                    dynamicRenderer = new DynamicWallpaperRenderer(PolpoWallpaperService.this);
                }
                if ("weather".equals(mode)) {
                    dynamicRenderer.setType(DynamicWallpaperRenderer.TYPE_WEATHER);
                } else if ("moon".equals(mode)) {
                    dynamicRenderer.setType(DynamicWallpaperRenderer.TYPE_MOON);
                } else if ("sea".equals(mode)) {
                    dynamicRenderer.setType(DynamicWallpaperRenderer.TYPE_SEA);
                } else if ("mountains".equals(mode)) {
                    dynamicRenderer.setType(DynamicWallpaperRenderer.TYPE_MOUNTAINS);
                } else if ("forest".equals(mode)) {
                    dynamicRenderer.setType(DynamicWallpaperRenderer.TYPE_FOREST);
                } else if ("desert".equals(mode)) {
                    dynamicRenderer.setType(DynamicWallpaperRenderer.TYPE_DESERT);
                } else if ("cliff_lighthouse".equals(mode)) {
                    dynamicRenderer.setType(DynamicWallpaperRenderer.TYPE_CLIFF_LIGHTHOUSE);
                }

                // Weather config
                dynamicRenderer.setWeatherStyle(prefs.getInt("weather_wall_style", DynamicWallpaperRenderer.WEATHER_STYLE_CYBER));
                dynamicRenderer.setWeatherSpeed(prefs.getFloat("weather_wall_speed", 1.0f));
                dynamicRenderer.setWeatherParticleDensity(prefs.getInt("weather_wall_particles", 1));
                dynamicRenderer.setWeatherCycleMode(prefs.getInt("weather_wall_cycle", DynamicWallpaperRenderer.WEATHER_CYCLE_AUTO));
                dynamicRenderer.setWeatherShowHud(prefs.getBoolean("weather_wall_hud", true));
                // Never fall back to a theme accent here: when the user has
                // not picked a custom text colour the HUD uses the same
                // neutral default as the launcher text.
                dynamicRenderer.setHudTextColor(prefs.contains("custom_text_color")
                        ? prefs.getInt("custom_text_color", 0xFFE8E8E8) : 0xFFE8E8E8);
                if (prefs.contains("custom_weather_sky_color")) {
                    dynamicRenderer.setCustomWeatherColors(prefs.getInt("custom_weather_sky_color", 0),
                            prefs.contains("custom_weather_rain_color") ? prefs.getInt("custom_weather_rain_color", 0) : null);
                } else {
                    dynamicRenderer.setCustomWeatherColors(null,
                            prefs.contains("custom_weather_rain_color") ? prefs.getInt("custom_weather_rain_color", 0) : null);
                }
                float lat = prefs.getFloat("weather_last_lat", 45.4642f);
                int lastCode = prefs.getInt("weather_last_code", 0);
                float lastTemp = prefs.getFloat("weather_last_temp", 20f);
                int hour = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY);
                // Same day/night as the launcher while its reading is recent.
                boolean day = System.currentTimeMillis()
                        - prefs.getLong("weather_last_fetch_time", 0L) < 60 * 60_000L
                                ? prefs.getBoolean("weather_last_is_day", hour >= 6 && hour < 20)
                                : hour >= 6 && hour < 20;
                dynamicRenderer.setWeatherData(lastCode, lastTemp, day, lat);

                // Moon config
                dynamicRenderer.setMoonTint(prefs.getInt("moon_wall_tint", DynamicWallpaperRenderer.MOON_TINT_SILVER));
                dynamicRenderer.setMoonSpeed(prefs.getInt("moon_wall_speed", DynamicWallpaperRenderer.MOON_SPEED_NORMAL));
                dynamicRenderer.setMoonDetail(prefs.getInt("moon_wall_detail", DynamicWallpaperRenderer.MOON_DETAIL_CYBER));
                dynamicRenderer.setMoonShowRings(prefs.getBoolean("moon_wall_rings", true));
                dynamicRenderer.setMoonShowStars(prefs.getBoolean("moon_wall_stars", true));
                dynamicRenderer.setMoonShowHud(prefs.getBoolean("moon_wall_hud", true));
                dynamicRenderer.setCustomMoonColor(
                        prefs.contains("custom_moon_color") ? prefs.getInt("custom_moon_color", 0) : null);

                // Sea config
                dynamicRenderer.setSeaConfig(
                        prefs.getInt("sea_weather", DynamicWallpaperRenderer.LWEATHER_CLEAR),
                        prefs.getInt("sea_style", DynamicWallpaperRenderer.LSTYLE_NATURAL),
                        prefs.getInt("sea_plants", 0),
                        prefs.getInt("sea_waves", 1),
                        prefs.getInt("sea_special", 0),
                        prefs.getFloat("sea_speed", 1.0f)
                );
                dynamicRenderer.setSeaColors(
                        prefs.contains("custom_sea_sky_color") ? prefs.getInt("custom_sea_sky_color", 0) : null,
                        prefs.contains("custom_sea_water_color") ? prefs.getInt("custom_sea_water_color", 0) : null,
                        prefs.contains("custom_sea_accent_color") ? prefs.getInt("custom_sea_accent_color", 0) : null
                );

                // Mountains config
                dynamicRenderer.setMountainsConfig(
                        prefs.getInt("mountains_weather", DynamicWallpaperRenderer.LWEATHER_CLEAR),
                        prefs.getInt("mountains_style", DynamicWallpaperRenderer.LSTYLE_NATURAL),
                        prefs.getInt("mountains_plants", 0),
                        prefs.getInt("mountains_special", 0),
                        prefs.getBoolean("mountains_fog", true),
                        prefs.getFloat("mountains_speed", 1.0f)
                );
                dynamicRenderer.setMountainsColors(
                        prefs.contains("custom_mountains_sky_color") ? prefs.getInt("custom_mountains_sky_color", 0) : null,
                        prefs.contains("custom_mountains_rock_color") ? prefs.getInt("custom_mountains_rock_color", 0) : null,
                        prefs.contains("custom_mountains_snow_color") ? prefs.getInt("custom_mountains_snow_color", 0) : null
                );

                // Forest config
                dynamicRenderer.setForestConfig(
                        prefs.getInt("forest_weather", DynamicWallpaperRenderer.LWEATHER_CLEAR),
                        prefs.getInt("forest_style", DynamicWallpaperRenderer.LSTYLE_NATURAL),
                        prefs.getInt("forest_trees", 0),
                        prefs.getInt("forest_particles", 0),
                        prefs.getInt("forest_fauna", 0),
                        prefs.getFloat("forest_speed", 1.0f)
                );
                dynamicRenderer.setForestColors(
                        prefs.contains("custom_forest_sky_color") ? prefs.getInt("custom_forest_sky_color", 0) : null,
                        prefs.contains("custom_forest_tree_color") ? prefs.getInt("custom_forest_tree_color", 0) : null,
                        prefs.contains("custom_forest_foliage_color") ? prefs.getInt("custom_forest_foliage_color", 0) : null
                );

                // Desert config
                dynamicRenderer.setDesertConfig(
                        prefs.getInt("desert_weather", DynamicWallpaperRenderer.LWEATHER_CLEAR),
                        prefs.getInt("desert_style", DynamicWallpaperRenderer.LSTYLE_NATURAL),
                        prefs.getInt("desert_plants", 0),
                        prefs.getInt("desert_landmark", 0),
                        prefs.getInt("desert_dynamics", 0),
                        prefs.getFloat("desert_speed", 1.0f)
                );
                dynamicRenderer.setDesertColors(
                        prefs.contains("custom_desert_sky_color") ? prefs.getInt("custom_desert_sky_color", 0) : null,
                        prefs.contains("custom_desert_dune_color") ? prefs.getInt("custom_desert_dune_color", 0) : null,
                        prefs.contains("custom_desert_accent_color") ? prefs.getInt("custom_desert_accent_color", 0) : null
                );

                // Cliff & Lighthouse config
                dynamicRenderer.setCliffConfig(
                        prefs.getInt("cliff_weather", DynamicWallpaperRenderer.LWEATHER_STORM),
                        prefs.getInt("cliff_style", DynamicWallpaperRenderer.LSTYLE_NATURAL),
                        prefs.getInt("cliff_plants", 0),
                        prefs.getInt("cliff_special", 0),
                        prefs.getFloat("cliff_speed", 1.0f)
                );
                dynamicRenderer.setCliffColors(
                        prefs.contains("custom_cliff_sky_color") ? prefs.getInt("custom_cliff_sky_color", 0) : null,
                        prefs.contains("custom_cliff_rock_color") ? prefs.getInt("custom_cliff_rock_color", 0) : null,
                        prefs.contains("custom_cliff_beam_color") ? prefs.getInt("custom_cliff_beam_color", 0) : null
                );

                dynamicRenderer.updateLocation(lat);

                renderHandler().removeCallbacks(dynamicLoopRunnable);
                renderHandler().post(dynamicLoopRunnable);
                return;
            }

            isDynamicMode = false;
            renderHandler().removeCallbacks(dynamicLoopRunnable);

            String uriStr = prefs.getString("wallpaper_uri_raw", null);

            if (uriStr == null || !"custom".equals(mode)) {
                currentUriStr = null;
                isVideo = false;
                int solidBg = prefs.contains("custom_solid_bg_color") ? prefs.getInt("custom_solid_bg_color", Color.BLACK) : Color.BLACK;
                drawSolidColor(solidBg);
                return;
            }

            // Video wallpapers are played by the launcher itself (instant
            // after unlock). Here, behind other apps, in Recents and on a lock
            // screen that uses this wallpaper, show the still frame the
            // launcher saved (the frame on screen when it was last left), so
            // no second hardware decoder is held and nothing can stall.
            if (prefs.getBoolean("wallpaper_is_video", false)) {
                File poster = new File(getFilesDir(), "video_wallpaper_poster.jpg");
                String vpath = null;
                try {
                    Uri vu = Uri.parse(uriStr);
                    if ("file".equals(vu.getScheme()))
                        vpath = vu.getPath();
                } catch (Exception ignored) {
                }
                // 1.18: play the video here too while the launcher is not in
                // front (Recents, transparent apps). The surface keeps the
                // last decoded frame, so nothing is drawn by canvas.
                if (vpath != null && new File(vpath).canRead()) {
                    if (mediaPlayer != null) {
                        handler.post(this::reloadWallpaperNow);
                        return;
                    }
                    if (!vpath.equals(evPath)) {
                        releaseEnginePlayer(false);
                        evPath = vpath;
                        evErrors = 0;
                        evFailed = false;
                        evPosterKey = null;
                        if (evSurfaceCpu) {
                            // The surface still shows the previous (image)
                            // wallpaper and a decoder cannot attach to it
                            // until it is rebuilt: show the new video's still
                            // frame right away, so Recents changes at once.
                            evHasContent = false;
                            drawEnginePoster();
                        }
                    } else if (evPlayer == null && evSurfaceCpu) {
                        // Fallback still: refresh it when a newer poster exists.
                        evHasContent = false;
                    }
                    currentUriStr = "enginevideo:" + vpath;
                    isVideo = false;
                    handler.post(evUpdateRunnable);
                    return;
                }
                if (vpath != null && vpath.equals(prefs.getString("wallpaper_video_poster_src", ""))
                        && poster.exists()) {
                    if (mediaPlayer != null) {
                        // A player from an earlier load still owns the surface.
                        handler.post(this::reloadWallpaperNow);
                        return;
                    }
                    String key = "poster:" + uriStr + "#" + prefs.getLong("wallpaper_video_poster_ts", 0L);
                    if (key.equals(currentUriStr)) {
                        if (bitmap != null && !bitmap.isRecycled())
                            renderBitmapLocked(getSurfaceHolder());
                        return;
                    }
                    currentUriStr = key;
                    isVideo = false;
                    drawImage(Uri.fromFile(poster), myGen, 0);
                    return;
                }
            }

            // Same URI already loaded — just ensure playback or redraw
            if (uriStr.equals(currentUriStr)) {
                if (isVideo) {
                    if (mediaPlayer != null && isPrepared) {
                        try {
                            if (!mediaPlayer.isPlaying()) mediaPlayer.start();
                        } catch (Exception e) {
                            Log.w(TAG, "resume failed, reloading: " + e.getMessage());
                            reloadWallpaper();
                        }
                    }
                    // else: still preparing, will start in onPrepared
                } else if (bitmap != null && !bitmap.isRecycled()) {
                    renderBitmap(getSurfaceHolder());
                }
                return;
            }

            // New URI — load fresh
            currentUriStr = uriStr;

            try {
                Uri uri = Uri.parse(uriStr);
                boolean detectedVideo = prefs.getBoolean("wallpaper_is_video", false);

                if (!detectedVideo) {
                    String type = null;
                    try { type = getContentResolver().getType(uri); } catch (Exception ignored) {}
                    if (type != null && type.startsWith("video/")) detectedVideo = true;
                }

                if (!detectedVideo) {
                    String seg = uri.getLastPathSegment();
                    if (seg != null) {
                        String lp = seg.toLowerCase(java.util.Locale.ROOT);
                        if (lp.endsWith(".mp4") || lp.endsWith(".mkv") || lp.endsWith(".webm")
                                || lp.endsWith(".3gp") || lp.endsWith(".mov") || lp.endsWith(".avi")) {
                            detectedVideo = true;
                        }
                    }
                }

                if (!detectedVideo) {
                    android.media.MediaMetadataRetriever r = null;
                    try {
                        r = new android.media.MediaMetadataRetriever();
                        if ("file".equals(uri.getScheme()) && uri.getPath() != null) {
                            r.setDataSource(uri.getPath());
                        } else {
                            r.setDataSource(getApplicationContext(), uri);
                        }
                        String hv = r.extractMetadata(
                                android.media.MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO);
                        detectedVideo = "yes".equals(hv);
                    } catch (Exception ignored) {
                    } finally {
                        if (r != null) {
                            try { r.release(); } catch (Exception ignored) {}
                        }
                    }
                }

                isVideo = detectedVideo;
                if (isVideo) {
                    playVideo(uri, myGen);
                } else {
                    drawImage(uri, myGen, 0);
                }

            } catch (Exception e) {
                Log.e(TAG, "draw() error: " + e.getMessage());
                // Do NOT fall back to black
            }
        }

        // ── Video ───────────────────────────────────────────────────────────

        private void playVideo(Uri uri, int myGen) {
            final MediaPlayer oldPlayer = mediaPlayer;
            mediaPlayer = null;
            isPrepared = false;

            Surface surface = getSurfaceHolder().getSurface();
            if (surface == null || !surface.isValid()) {
                Log.w(TAG, "playVideo: Surface not ready, will retry on next surface event");
                currentUriStr = null;
                new Thread(() -> releasePlayerSync(oldPlayer)).start();
                return;
            }

            new Thread(() -> {
                releasePlayerSync(oldPlayer);
                handler.post(() -> {
                    if (myGen != generation) return;
                    startNewPlayer(uri, myGen);
                });
            }).start();
        }

        private void startNewPlayer(Uri uri, int myGen) {
            if (myGen != generation) return;

            Surface surface = getSurfaceHolder().getSurface();
            if (surface == null || !surface.isValid()) {
                Log.w(TAG, "startNewPlayer: surface lost, aborting");
                currentUriStr = null;
                return;
            }

            MediaPlayer mp = null;
            try {
                mp = new MediaPlayer();

                boolean dataSourceSet = false;
                if ("file".equals(uri.getScheme()) && uri.getPath() != null) {
                    File file = new File(uri.getPath());
                    if (file.exists() && file.canRead()) {
                        try {
                            mp.setDataSource(file.getAbsolutePath());
                            dataSourceSet = true;
                        } catch (Exception e) {
                            Log.w(TAG, "setDataSource via path failed: " + e.getMessage());
                        }
                    }
                }
                if (!dataSourceSet) {
                    mp.setDataSource(getApplicationContext(), uri);
                }

                // Attach surface AFTER data source is configured
                mp.setSurface(surface);
                mp.setLooping(true);
                mp.setVolume(0f, 0f);
                mp.setScreenOnWhilePlaying(false);

                mp.setOnPreparedListener(prepared -> {
                    if (myGen != generation || mediaPlayer != prepared) {
                        new Thread(() -> releasePlayerSync(prepared)).start();
                        return;
                    }
                    isPrepared = true;
                    videoRetryCount = 0;
                    if (!surfaceReady || !isVisible() || isPausedByApp) {
                        return;
                    }
                    try {
                        Surface s = getSurfaceHolder().getSurface();
                        if (s != null && s.isValid()) {
                            prepared.setSurface(s);
                        }
                        prepared.start();
                    } catch (Exception e) {
                        Log.e(TAG, "start() error: " + e.getMessage());
                    }
                });

                // Looping fallback for devices where hardware decoder stalls on seamless loop
                mp.setOnCompletionListener(completed -> {
                    if (myGen != generation || mediaPlayer != completed) return;
                    try {
                        if (isPrepared) {
                            completed.seekTo(0);
                            completed.start();
                        }
                    } catch (Exception e) {
                        Log.w(TAG, "loop restart error: " + e.getMessage());
                    }
                });

                mp.setOnErrorListener((errMp, what, extra) -> {
                    Log.e(TAG, "MediaPlayer error: " + what + "/" + extra + " gen=" + myGen);
                    if (myGen != generation) return true;
                    final MediaPlayer stale = mediaPlayer;
                    mediaPlayer = null;
                    isPrepared = false;
                    isVideo = false;
                    currentUriStr = null;
                    new Thread(() -> {
                        releasePlayerSync(stale);
                        if (videoRetryCount < 3) {
                            videoRetryCount++;
                            handler.postDelayed(() -> {
                                if (myGen == generation && surfaceReady) {
                                    draw(myGen);
                                }
                            }, 1200);
                        } else {
                            Log.e(TAG, "MediaPlayer: max video retries reached, stopping retry loop");
                        }
                    }).start();
                    return true;
                });

                mediaPlayer = mp;
                mp.prepareAsync();

            } catch (Exception e) {
                Log.e(TAG, "startNewPlayer error: " + e.getMessage());
                final MediaPlayer failedMp = mp;
                mediaPlayer = null;
                isPrepared = false;
                new Thread(() -> releasePlayerSync(failedMp)).start();
                if (videoRetryCount < 3) {
                    videoRetryCount++;
                    handler.postDelayed(() -> {
                        if (myGen == generation && surfaceReady) {
                            currentUriStr = null;
                            isVideo = false;
                            draw(myGen);
                        }
                    }, 1000);
                }
            }
        }

        // ── Image ───────────────────────────────────────────────────────────

        private InputStream openUriStream(Uri uri) throws Exception {
            if ("file".equals(uri.getScheme()) && uri.getPath() != null) {
                return new FileInputStream(new File(uri.getPath()));
            }
            return getContentResolver().openInputStream(uri);
        }

        private void drawImage(Uri uri, int myGen, int attempt) {
            final SurfaceHolder holder = getSurfaceHolder();

            new Thread(() -> {
                Bitmap bmp = null;
                try {
                    BitmapFactory.Options opts = new BitmapFactory.Options();
                    opts.inJustDecodeBounds = true;
                    try (InputStream p = openUriStream(uri)) {
                        BitmapFactory.decodeStream(p, null, opts);
                    }
                    int tw = holder.getSurfaceFrame().width();
                    int th = holder.getSurfaceFrame().height();
                    if (tw == 0 || th == 0) { tw = 1080; th = 1920; }
                    opts.inSampleSize = calcInSampleSize(opts, tw, th);
                    opts.inJustDecodeBounds = false;
                    opts.inPreferredConfig = Bitmap.Config.RGB_565;
                    try (InputStream f = openUriStream(uri)) {
                        bmp = BitmapFactory.decodeStream(f, null, opts);
                    }
                } catch (Exception | OutOfMemoryError e) {
                    Log.e(TAG, "drawImage decode error (attempt " + attempt + "): " + e.getMessage());
                }
                final Bitmap finalBmp = bmp;
                handler.post(() -> {
                    if (myGen != generation) {
                        recycleBitmapSync(finalBmp);
                        return; // stale
                    }
                    if (finalBmp == null) {
                        if (attempt < 4 && surfaceReady) {
                            long delay = (attempt + 1) * 1200L;
                            Log.w(TAG, "drawImage: null bitmap, retrying in " + delay + "ms");
                            handler.postDelayed(() -> {
                                if (myGen == generation && surfaceReady) drawImage(uri, myGen, attempt + 1);
                            }, delay);
                        } else {
                            Log.e(TAG, "drawImage: giving up after " + attempt + " attempts");
                            // Do NOT paint black — keep whatever was visible
                        }
                        return;
                    }
                    if (bitmap != null && !bitmap.isRecycled()) bitmap.recycle();
                    bitmap = finalBmp;
                    renderBitmap(holder);
                });
            }).start();
        }

        private void renderBitmap(SurfaceHolder holder) {
            synchronized (renderLock) {
                renderBitmapLocked(holder);
            }
        }

        private void renderBitmapLocked(SurfaceHolder holder) {
            if (!surfaceReady || holder == null) return;
            Canvas canvas = null;
            try {
                canvas = lockSurfaceCanvas(holder);
                if (canvas == null) return;
                canvas.drawColor(Color.BLACK);
                if (bitmap != null && !bitmap.isRecycled()) {
                    float cw = canvas.getWidth(), ch = canvas.getHeight();
                    float bw = bitmap.getWidth(), bh = bitmap.getHeight();
                    float scale = Math.max(cw / bw, ch / bh);
                    renderMatrix.reset();
                    renderMatrix.postScale(scale, scale);
                    renderMatrix.postTranslate((cw - bw * scale) / 2f, (ch - bh * scale) / 2f);
                    canvas.drawBitmap(bitmap, renderMatrix, renderPaint);
                }
            } catch (Exception e) {
                Log.e(TAG, "renderBitmap: " + e.getMessage());
            } finally {
                if (canvas != null) {
                    try { holder.unlockCanvasAndPost(canvas); } catch (Exception ignored) {}
                }
            }
        }

        // ── Helpers ─────────────────────────────────────────────────────────

        private void drawSolidColor(int color) {
            synchronized (renderLock) {
                drawSolidColorLocked(color);
            }
        }

        private void drawSolidColorLocked(int color) {
            if (!surfaceReady) return;
            Canvas canvas = null;
            try {
                canvas = lockSurfaceCanvas(getSurfaceHolder());
                if (canvas != null) canvas.drawColor(color);
            } catch (Exception ignored) {}
            finally {
                if (canvas != null) {
                    try { getSurfaceHolder().unlockCanvasAndPost(canvas); } catch (Exception ignored) {}
                }
            }
        }

        /** Fully releases a MediaPlayer synchronously. Safe to call from any thread. */
        private void releasePlayerSync(MediaPlayer mp) {
            if (mp == null) return;
            try { mp.setOnPreparedListener(null); } catch (Exception ignored) {}
            try { mp.setOnCompletionListener(null); } catch (Exception ignored) {}
            try { mp.setOnErrorListener(null); } catch (Exception ignored) {}
            try { mp.setSurface(null); } catch (Exception ignored) {}
            try { if (mp.isPlaying()) mp.stop(); } catch (Exception ignored) {}
            try { mp.reset(); } catch (Exception ignored) {}
            try { mp.release(); } catch (Exception ignored) {}
        }

        /** Recycles a bitmap safely. Safe to call from any thread. */
        private void recycleBitmapSync(Bitmap bmp) {
            if (bmp != null && !bmp.isRecycled()) {
                try { bmp.recycle(); } catch (Exception ignored) {}
            }
        }

        private int calcInSampleSize(BitmapFactory.Options opts, int rw, int rh) {
            int h = opts.outHeight, w = opts.outWidth, s = 1;
            if (h > rh || w > rw) {
                int hh = h / 2, hw = w / 2;
                while ((hh / s) >= rh && (hw / s) >= rw) s *= 2;
            }
            return s;
        }
    }
}
