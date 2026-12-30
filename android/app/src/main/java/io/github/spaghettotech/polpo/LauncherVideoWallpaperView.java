package io.github.spaghettotech.polpo;

import android.content.ComponentCallbacks2;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.SurfaceTexture;
import android.media.MediaPlayer;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.Surface;
import android.view.TextureView;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;

/**
 * Video wallpaper rendered inside the launcher window.
 *
 * <p>Why not the system live wallpaper: when the home window shows the system
 * wallpaper, unlocking the phone first reveals whatever the wallpaper window
 * has drawn (often still the lock-screen image) until the codec has produced a
 * frame again. Images were instant because they are drawn by the launcher's
 * own ImageView. This view gives videos the same path: the frame is part of
 * the launcher window, so it is on screen in the very first frame after an
 * unlock.
 *
 * <p>How it stays instant and never freezes:
 * <ul>
 * <li>The {@link SurfaceTexture} is retained when the window is stopped (the
 * framework destroys TextureView hardware resources on stop) and re-attached
 * on the next draw: the decoder keeps its output surface and the last frame is
 * shown immediately, with no re-prepare.</li>
 * <li>A poster image (first frame, or the frame captured when the screen went
 * off) covers the view whenever no video frame is available: cold start, a
 * new surface, a codec error. It is hidden only after the first video frame
 * has actually been rendered.</li>
 * <li>The player is prepared asynchronously, muted, never requests audio
 * focus, is paused (not released) while the launcher is in the background and
 * released only after a long stop or under memory pressure.</li>
 * <li>Errors (including codec reclaim and media server death) recreate the
 * player with back-off, resuming at the last position; after repeated
 * failures the poster stays as a still fallback.</li>
 * <li>A watchdog restarts playback when the position stops advancing.</li>
 * </ul>
 */
public class LauncherVideoWallpaperView extends FrameLayout implements TextureView.SurfaceTextureListener {

    private static final String TAG = "PolpoVideoWall";
    private static final long RELEASE_AFTER_STOP_MS = 3 * 60_000L;
    private static final long WATCHDOG_MS = 1_000L;
    private static final int MAX_ERRORS = 4;

    private TextureView texture;
    private final ImageView poster;
    private final Handler handler = new Handler(Looper.getMainLooper());

    private MediaPlayer player;
    private SurfaceTexture savedTexture;
    private Surface surface;
    private String videoPath;
    private boolean prepared;
    private boolean wantPlaying;
    private boolean hasFrame;
    private boolean torndown;
    private int generation;
    private int errorCount;
    private int resumePositionMs;
    private int videoW;
    private int videoH;
    private int lastWatchPos = -1;
    private int stallTicks;
    private int lastWatchSerial;
    private long lastFrameSeenMs, createdMs, noPictureLimitMs = 3_000L;
    private Bitmap posterBitmap;
    // True while the poster is the exact frame the paused video shows.
    private boolean posterCurrent;

    // ── GPU background blur (1.18.7) ──
    // Sigma in view pixels; 0 without glass = the decoder renders straight
    // into the TextureView. Otherwise it renders into the GL renderer's input
    // surface and the renderer presents the frame, blurred if asked.
    private float gpuBlurSigma;
    private GlVideoBlurRenderer glRenderer;
    private Surface glInput;
    private Bitmap posterBlurred;
    private float posterBlurredSigma;
    private Bitmap posterBlurredFor;
    private int posterBlurGen;

    public LauncherVideoWallpaperView(Context context) {
        super(context);
        setClipChildren(true);
        addTexture();
        poster = new ImageView(context);
        poster.setScaleType(ImageView.ScaleType.FIT_XY);
        addView(poster, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
    }

    private void addTexture() {
        texture = new TextureView(getContext());
        texture.setOpaque(true);
        texture.setSurfaceTextureListener(this);
        addView(texture, 0, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
    }

    // ── Public API ──────────────────────────────────────────────────────────

    /**
     * Sets the video. {@code posterFrame} is shown until the first video frame
     * is rendered; {@code startMs} is where playback starts (the position the
     * poster was captured at).
     */
    public void setVideo(String path, Bitmap posterFrame, int startMs) {
        torndown = false;
        if (posterFrame != null)
            setPoster(posterFrame);
        if (path != null && path.equals(videoPath) && player != null)
            return;
        releasePlayer(false);
        if (path == null || !path.equals(videoPath)) {
            videoW = 0;
            videoH = 0;
            if (posterFrame == null) {
                posterBitmap = null;
                poster.setImageDrawable(null);
            }
        }
        videoPath = path;
        errorCount = 0;
        noPictureLimitMs = 3_000L;
        resumePositionMs = Math.max(0, startMs);
        hasFrame = false;
        showPoster(true);
        if (videoPath != null && surface != null)
            createPlayer();
    }

    public String getVideoPath() {
        return videoPath;
    }

    /** Replaces the poster; the aspect ratio is used until the video size is known. */
    public void setPoster(Bitmap bmp) {
        setPoster(bmp, false);
    }

    /**
     * @param current true when {@code bmp} is the frame on screen right now
     *                (captured while paused): it can then safely cover the
     *                texture after a window restart.
     */
    public void setPoster(Bitmap bmp, boolean current) {
        if (bmp == null)
            return;
        posterCurrent = current;
        posterBitmap = bmp;
        applyPosterImage();
        if (!hasFrame)
            showPoster(true);
        if (videoW <= 0 || videoH <= 0)
            requestLayout();
    }

    public Bitmap getPosterBitmap() {
        return posterBitmap;
    }

    /**
     * 1.18.7: background blur of the video, on the GPU. {@code sigma} is in
     * screen pixels; 0 turns it off. Returns false when GL is not available
     * (the caller keeps its CPU fallback).
     */
    public boolean setGpuBlur(float sigma) {
        boolean want = sigma > 0.3f && !GlVideoBlurRenderer.sFailed;
        float next = want ? sigma : 0f;
        if (next != gpuBlurSigma) {
            boolean was = usesGl();
            gpuBlurSigma = next;
            if (was != usesGl())
                switchOutput();
            else {
                if (glRenderer != null)
                    glRenderer.setSigma(next);
                applyPosterImage();
            }
        }
        return want || sigma <= 0.3f;
    }

    /**
     * 1.31.0: the glass needs a small copy of every frame. Asking the
     * TextureView for it stops the UI and the render thread until the GPU is
     * done, many times a second, which is what made swipes stutter. With the
     * frames going through the GL renderer (also without a blur) the copy is
     * made on its own thread and nobody waits.
     */
    public void setGlassCopies(boolean on) {
        if (on == glassCopies)
            return;
        boolean was = usesGl();
        glassCopies = on;
        if (was != usesGl())
            switchOutput();
    }

    private boolean glassCopies;

    private boolean usesGl() {
        return (gpuBlurSigma > 0f || glassCopies) && !GlVideoBlurRenderer.sFailed;
    }

    /** True when a copy for the glass costs the UI thread next to nothing. */
    public boolean hasFreeCopies() {
        return glRenderer != null;
    }

    /**
     * Another surface for the decoder: recreates the player at the same
     * position (switching surfaces on a live codec fails on some devices).
     * The poster covers the switch.
     */
    private void switchOutput() {
        releasePlayer(true);
        releaseGlRenderer();
        hasFrame = false;
        applyPosterImage();
        showPoster(true);
        if (videoPath != null && surface != null && !torndown)
            createPlayer();
    }

    public boolean isGpuBlurActive() {
        return gpuBlurSigma > 0f && !GlVideoBlurRenderer.sFailed;
    }

    private void releaseGlRenderer() {
        GlVideoBlurRenderer r = glRenderer;
        glRenderer = null;
        glInput = null;
        if (r != null)
            r.release();
    }

    /** Poster: the original, or a once-blurred copy while the blur is on. */
    private void applyPosterImage() {
        final Bitmap src = posterBitmap;
        if (src == null || src.isRecycled()) {
            return;
        }
        final float sigma = gpuBlurSigma;
        if (sigma <= 0f) {
            poster.setImageBitmap(src);
            return;
        }
        if (posterBlurred != null && posterBlurredFor == src && Math.abs(posterBlurredSigma - sigma) < 0.01f) {
            poster.setImageBitmap(posterBlurred);
            return;
        }
        // Until the blurred copy is ready keep whatever is shown, unless it
        // is a poster of another picture.
        if (posterBlurredFor != src)
            poster.setImageBitmap(src);
        final int gen = ++posterBlurGen;
        int pw = poster.getWidth() > 0 ? poster.getWidth() : getWidth();
        final float scale = pw > 0 ? pw / (float) src.getWidth() : 1f;
        StillBlur.run(() -> {
            final Bitmap b = StillBlur.blur(src, sigma, scale);
            handler.post(() -> {
                if (gen != posterBlurGen || b == null || posterBitmap != src || gpuBlurSigma <= 0f)
                    return;
                posterBlurred = b;
                posterBlurredFor = src;
                posterBlurredSigma = sigma;
                poster.setImageBitmap(b);
            });
        });
    }

    /** Surface the decoder renders into, or null while not ready yet. */
    private Surface decoderSurface() {
        if (surface == null)
            return null;
        if (!usesGl())
            return surface;
        if (glRenderer == null) {
            int tw = texture.getWidth() > 0 ? texture.getWidth() : getWidth();
            int th = texture.getHeight() > 0 ? texture.getHeight() : getHeight();
            glRenderer = new GlVideoBlurRenderer(savedTexture, tw, th, gpuBlurSigma,
                    new GlVideoBlurRenderer.Callback() {
                        @Override
                        public void onInputSurface(GlVideoBlurRenderer r, Surface input) {
                            if (r != glRenderer)
                                return;
                            glInput = input;
                            if (player == null && videoPath != null && !torndown)
                                createPlayer();
                        }

                        @Override
                        public void onGlFailed(GlVideoBlurRenderer r) {
                            if (r != glRenderer)
                                return;
                            releaseGlRenderer();
                            // Back to the direct path; the caller notices
                            // through isGpuBlurActive() and blurs on the CPU.
                            gpuBlurSigma = 0f;
                            applyPosterImage();
                            if (player == null && videoPath != null && !torndown)
                                createPlayer();
                        }
                    });
            glRenderer.setVideoSize(videoW, videoH);
        }
        return glInput;
    }

    // ── Position shared with the wallpaper engine ──
    // The live-wallpaper engine plays the same video in Recents and behind
    // transparent apps. Whoever pauses publishes where it stopped, so the
    // other one continues from there instead of jumping back.
    private static volatile String sSharedPath;
    private static volatile int sSharedPosMs;
    private static volatile long sSharedStamp;
    private long ownPublishStamp;

    public static void publishSharedPosition(String path, int posMs) {
        if (path == null || posMs < 0)
            return;
        sSharedPath = path;
        sSharedPosMs = posMs;
        sSharedStamp = android.os.SystemClock.elapsedRealtime();
    }

    /** When the shared position was last published (elapsedRealtime). */
    public static long sharedStamp() {
        return sSharedStamp;
    }

    /** Last published position for {@code path}, or -1. */
    public static int sharedPositionFor(String path) {
        String p = sSharedPath;
        return (path != null && path.equals(p)) ? sSharedPosMs : -1;
    }

    /** Whether the host asked for playback (it may still be starting). */
    public boolean isWanted() {
        return wantPlaying;
    }

    /** The launcher is in front: play. */
    public void onHostResume() {
        wantPlaying = true;
        handler.removeCallbacks(releaseRunnable);
        if (videoPath == null)
            return;
        // The engine played the video meanwhile (Recents): continue from it.
        // 1.18.3: playback restarts at once from where this player is and
        // jumps to the engine's position on the nearest key frame (fast),
        // only when they really differ. Still playing (a pause that never
        // reached onStop): no seek at all, the video simply goes on.
        if (sSharedStamp > ownPublishStamp && videoPath.equals(sSharedPath)) {
            int pos = sSharedPosMs;
            ownPublishStamp = sSharedStamp;
            resumePositionMs = pos;
            if (player != null && prepared) {
                try {
                    if (!player.isPlaying()) {
                        player.start();
                        if (Math.abs(player.getCurrentPosition() - pos) > 400) {
                            if (Build.VERSION.SDK_INT >= 26)
                                player.seekTo(pos, MediaPlayer.SEEK_CLOSEST_SYNC);
                            else
                                player.seekTo(pos);
                        }
                    }
                } catch (Exception ignored) {
                }
            }
        }
        if (player == null) {
            if (surface != null)
                createPlayer();
        } else if (prepared && surface != null) {
            startSafely();
        }
        startWatchdog();
    }

    /**
     * The launcher is losing focus (Recents opening, a dialog on top) but is
     * still on screen during the transition: keep playing and only publish
     * the position, so the wallpaper engine can start from it. The video is
     * paused in {@link #onHostPause()} once the launcher is really hidden.
     */
    public void onHostPauseKeepPlaying() {
        if (player != null && prepared) {
            try {
                resumePositionMs = player.getCurrentPosition();
                publishSharedPosition(videoPath, resumePositionMs);
                ownPublishStamp = sSharedStamp;
            } catch (Exception ignored) {
            }
        }
    }

    /** The launcher left the foreground or the screen is going off: pause. */
    public void onHostPause() {
        wantPlaying = false;
        stopWatchdog();
        if (player != null && prepared) {
            try {
                if (player.isPlaying())
                    player.pause();
                resumePositionMs = player.getCurrentPosition();
                publishSharedPosition(videoPath, resumePositionMs);
                ownPublishStamp = sSharedStamp;
            } catch (Exception ignored) {
            }
        }
    }

    /** The launcher window is hidden: keep the player prepared for a while. */
    public void onHostStop() {
        wantPlaying = false;
        stopWatchdog();
        handler.removeCallbacks(releaseRunnable);
        handler.postDelayed(releaseRunnable, RELEASE_AFTER_STOP_MS);
    }

    public void onTrimMemory(int level) {
        if (!wantPlaying && level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND)
            releasePlayer(true);
    }

    /** Releases everything; the view can be reused with {@link #setVideo}. */
    public void release() {
        torndown = true;
        stopWatchdog();
        handler.removeCallbacksAndMessages(null);
        releasePlayer(false);
        releaseGlRenderer();
        videoPath = null;
        hasFrame = false;
        if (surface != null) {
            try {
                surface.release();
            } catch (Exception ignored) {
            }
            surface = null;
        }
        if (savedTexture != null) {
            try {
                savedTexture.release();
            } catch (Exception ignored) {
            }
            savedTexture = null;
        }
    }

    /**
     * Copies the frame on screen, scaled so it holds about as many pixels as
     * the screen. Returns null when no frame is available.
     */
    public Bitmap captureFrame() {
        if (!hasFrame || !texture.isAvailable())
            return null;
        int w = texture.getWidth();
        int h = texture.getHeight();
        if (w <= 0 || h <= 0)
            return null;
        float budget = Math.max(1f, (float) getWidth() * getHeight());
        float scale = (float) Math.min(1.0, Math.sqrt(budget / ((double) w * h)));
        if (glRenderer != null) {
            // The TextureView shows the blurred frame: copy the sharp one
            // from the GL thread, so the stored poster stays unblurred.
            return glRenderer.captureUnblurred(Math.max(1, Math.round(w * scale)),
                    Math.max(1, Math.round(h * scale)));
        }
        try {
            return texture.getBitmap(Math.max(1, Math.round(w * scale)), Math.max(1, Math.round(h * scale)));
        } catch (Throwable t) {
            return null;
        }
    }

    private Bitmap glassFrame;
    private final android.graphics.Paint glassPaint =
            new android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG);

    /**
     * Glass mode: draws the frame on screen into {@code canvas} (this view's
     * coordinates; the canvas is already scaled down by {@code scale}) for
     * the blurred backdrop. Reuses one small bitmap; UI thread.
     */
    public void drawForGlass(android.graphics.Canvas canvas, float scale) {
        int vw = getWidth(), vh = getHeight();
        if (vw <= 0 || vh <= 0)
            return;
        canvas.save();
        canvas.clipRect(0, 0, vw, vh);
        try {
            boolean drawn = false;
            if (hasFrame && texture.isAvailable() && texture.getWidth() > 0 && texture.getHeight() > 0) {
                int tw = Math.max(1, Math.round(texture.getWidth() * scale));
                int th = Math.max(1, Math.round(texture.getHeight() * scale));
                if (glassFrame == null || glassFrame.getWidth() != tw || glassFrame.getHeight() != th)
                    glassFrame = Bitmap.createBitmap(tw, th, Bitmap.Config.ARGB_8888);
                Bitmap got = texture.getBitmap(glassFrame);
                if (got != null) {
                    canvas.translate(texture.getLeft(), texture.getTop());
                    canvas.scale(texture.getWidth() / (float) tw, texture.getHeight() / (float) th);
                    canvas.drawBitmap(got, 0, 0, glassPaint);
                    drawn = true;
                }
            }
            if (!drawn && poster.getVisibility() == VISIBLE) {
                canvas.translate(poster.getLeft(), poster.getTop());
                poster.draw(canvas);
            }
        } catch (Throwable ignored) {
        } finally {
            canvas.restore();
        }
    }

    // Incremented for every decoded frame: the Glass backdrop only copies a
    // frame when a new one has arrived.
    private volatile int frameSerial;

    public int getFrameSerial() {
        return frameSerial;
    }

    /** True while a decoded video frame is on screen. */
    public boolean hasVideoFrame() {
        return hasFrame && texture.isAvailable() && texture.getWidth() > 0 && texture.getHeight() > 0;
    }

    /**
     * Glass mode: copies the frame on screen into {@code dst} (a small bitmap,
     * any size) and writes where the texture lies in this view into
     * {@code outRect}. UI thread. Returns false when there is no frame.
     */
    public boolean grabGlassFrame(Bitmap dst, android.graphics.Rect outRect) {
        if (dst == null || !hasVideoFrame())
            return false;
        if (glRenderer != null) {
            // Tiny unblurred copy read back on the GL thread: no GPU wait on
            // the UI thread.
            if (!glRenderer.copyGlassFrame(dst, glassPaint))
                return false;
            outRect.set(texture.getLeft(), texture.getTop(), texture.getRight(), texture.getBottom());
            return true;
        }
        try {
            Bitmap got = texture.getBitmap(dst);
            if (got == null)
                return false;
        } catch (Throwable t) {
            return false;
        }
        outRect.set(texture.getLeft(), texture.getTop(), texture.getRight(), texture.getBottom());
        return true;
    }

    /** Size of the (centre-cropped) texture in this view, for sizing {@link #grabGlassFrame}. */
    public int getTextureWidth() {
        return texture.getWidth();
    }

    public int getTextureHeight() {
        return texture.getHeight();
    }

    public int getCurrentPositionMs() {
        if (player != null && prepared) {
            try {
                return player.getCurrentPosition();
            } catch (Exception ignored) {
            }
        }
        return resumePositionMs;
    }

    // ── Layout: centre-crop by oversizing both children equally ────────────

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int w = MeasureSpec.getSize(widthMeasureSpec);
        int h = MeasureSpec.getSize(heightMeasureSpec);
        setMeasuredDimension(w, h);
        int[] size = cropSize(w, h);
        int cw = MeasureSpec.makeMeasureSpec(size[0], MeasureSpec.EXACTLY);
        int ch = MeasureSpec.makeMeasureSpec(size[1], MeasureSpec.EXACTLY);
        texture.measure(cw, ch);
        poster.measure(cw, ch);
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        int w = r - l;
        int h = b - t;
        int[] size = cropSize(w, h);
        int left = (w - size[0]) / 2;
        int top = (h - size[1]) / 2;
        texture.layout(left, top, left + size[0], top + size[1]);
        poster.layout(left, top, left + size[0], top + size[1]);
        if (glRenderer != null)
            glRenderer.setViewSize(size[0], size[1]);
    }

    private int[] cropSize(int w, int h) {
        int vw = videoW, vh = videoH;
        if ((vw <= 0 || vh <= 0) && posterBitmap != null && !posterBitmap.isRecycled()) {
            vw = posterBitmap.getWidth();
            vh = posterBitmap.getHeight();
        }
        if (vw <= 0 || vh <= 0 || w <= 0 || h <= 0)
            return new int[] { Math.max(w, 0), Math.max(h, 0) };
        float scale = Math.max((float) w / vw, (float) h / vh);
        return new int[] { Math.max(w, Math.round(vw * scale)), Math.max(h, Math.round(vh * scale)) };
    }

    // ── Surface ─────────────────────────────────────────────────────────────

    @Override
    public void onSurfaceTextureAvailable(SurfaceTexture st, int width, int height) {
        if (savedTexture != null && savedTexture != st && !savedTexture.isReleased()) {
            // Window restarted: re-attach the retained texture so the decoder
            // keeps its surface and the last frame is shown at once.
            try {
                texture.setSurfaceTexture(savedTexture);
                if (posterCurrent && posterBitmap != null) {
                    // Some GPUs lose the retained buffer on re-attach: cover it
                    // with the identical still until the next frame arrives.
                    hasFrame = false;
                    showPoster(true);
                }
                if (player != null && prepared && wantPlaying)
                    startSafely();
                return;
            } catch (Exception e) {
                Log.w(TAG, "re-attach failed: " + e.getMessage());
                try {
                    savedTexture.release();
                } catch (Exception ignored) {
                }
                savedTexture = null;
            }
        }
        if (savedTexture == st && surface != null)
            return;
        savedTexture = st;
        if (surface != null) {
            try {
                surface.release();
            } catch (Exception ignored) {
            }
        }
        surface = new Surface(st);
        hasFrame = false;
        showPoster(true);
        if (player != null) {
            // A brand-new surface: recreate the player on it at the same
            // position (switching surfaces on a live codec fails on some
            // devices).
            releasePlayer(true);
        }
        // The GL renderer presented into the old texture: start a new one.
        releaseGlRenderer();
        if (videoPath != null)
            createPlayer();
    }

    @Override
    public void onSurfaceTextureSizeChanged(SurfaceTexture st, int width, int height) {
    }

    @Override
    public boolean onSurfaceTextureDestroyed(SurfaceTexture st) {
        // Keep the texture (and the decoder bound to it) across window stops.
        if (!torndown && st == savedTexture)
            return false;
        if (st == savedTexture) {
            savedTexture = null;
            if (surface != null) {
                try {
                    surface.release();
                } catch (Exception ignored) {
                }
                surface = null;
            }
        }
        return true;
    }

    @Override
    public void onSurfaceTextureUpdated(SurfaceTexture st) {
        frameSerial++;
        posterCurrent = false;
        if (!hasFrame) {
            hasFrame = true;
            errorCount = 0;
            // One more frame so the texture is composited before the poster goes.
            handler.post(() -> {
                if (hasFrame)
                    showPoster(false);
            });
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        release();
    }

    // ── Player ──────────────────────────────────────────────────────────────

    private void createPlayer() {
        if (videoPath == null || surface == null || player != null || torndown)
            return;
        final Surface out = decoderSurface();
        if (out == null)
            return; // the GL renderer calls back when its input is ready
        final int gen = ++generation;
        createdMs = android.os.SystemClock.uptimeMillis();
        prepared = false;
        MediaPlayer mp = new MediaPlayer();
        try {
            mp.setDataSource(videoPath);
            mp.setSurface(out);
            mp.setLooping(true);
            mp.setVolume(0f, 0f);
            mp.setScreenOnWhilePlaying(false);
            mp.setOnPreparedListener(p -> {
                if (gen != generation || p != player)
                    return;
                prepared = true;
                if (resumePositionMs > 0) {
                    try {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
                            p.seekTo(resumePositionMs, MediaPlayer.SEEK_CLOSEST);
                        else
                            p.seekTo(resumePositionMs);
                    } catch (Exception ignored) {
                    }
                }
                if (wantPlaying)
                    startSafely();
            });
            mp.setOnVideoSizeChangedListener((p, w, h) -> {
                if (gen != generation || w <= 0 || h <= 0)
                    return;
                if (w != videoW || h != videoH) {
                    videoW = w;
                    videoH = h;
                    if (glRenderer != null)
                        glRenderer.setVideoSize(w, h);
                    requestLayout();
                }
            });
            mp.setOnCompletionListener(p -> {
                // Only reached where looping is not honoured by the decoder.
                if (gen != generation || p != player)
                    return;
                try {
                    p.seekTo(0);
                    if (wantPlaying)
                        p.start();
                } catch (Exception e) {
                    recover(gen, "loop: " + e.getMessage());
                }
            });
            mp.setOnErrorListener((p, what, extra) -> {
                recover(gen, "error " + what + "/" + extra);
                return true;
            });
            player = mp;
            mp.prepareAsync();
        } catch (Exception e) {
            player = null;
            releaseAsync(mp);
            recover(gen, "create: " + e.getMessage());
        }
    }

    private void startSafely() {
        if (player == null || !prepared)
            return;
        try {
            if (!player.isPlaying())
                player.start();
        } catch (Exception e) {
            recover(generation, "start: " + e.getMessage());
        }
    }

    /**
     * New output for the decoder: a queue that is full of pictures nobody
     * took over never moves again, also not for the next player.
     */
    private void freshSurface() {
        releasePlayer(true);
        releaseGlRenderer();
        if (surface != null)
            surface.release();
        surface = null;
        // No longer the retained one: its view lets go of it when removed.
        savedTexture = null;
        removeView(texture);
        addTexture(); // onSurfaceTextureAvailable() creates the player
    }

    private void recover(int gen, String why) {
        if (gen != generation)
            return;
        Log.w(TAG, "recovering video wallpaper: " + why);
        releasePlayer(true);
        hasFrame = false;
        showPoster(true);
        errorCount++;
        stallTicks = 0;
        lastWatchPos = -1;
        lastFrameSeenMs = android.os.SystemClock.uptimeMillis();
        if (errorCount > MAX_ERRORS) {
            Log.e(TAG, "video wallpaper: too many errors, keeping the still frame");
            return;
        }
        final int myGen = generation;
        handler.postDelayed(() -> {
            if (myGen == generation && player == null && videoPath != null && !torndown)
                createPlayer();
        }, 600L * errorCount);
    }

    private void releasePlayer(boolean keepPosition) {
        final MediaPlayer old = player;
        player = null;
        generation++;
        if (old != null && keepPosition && prepared) {
            try {
                resumePositionMs = old.getCurrentPosition();
            } catch (Exception ignored) {
            }
        }
        prepared = false;
        releaseAsync(old);
    }

    private static void releaseAsync(final MediaPlayer mp) {
        if (mp == null)
            return;
        try {
            mp.setOnPreparedListener(null);
            mp.setOnCompletionListener(null);
            mp.setOnErrorListener(null);
            mp.setOnVideoSizeChangedListener(null);
        } catch (Exception ignored) {
        }
        // release() can block for tens of milliseconds in the media server.
        new Thread(() -> {
            try {
                mp.reset();
            } catch (Exception ignored) {
            }
            try {
                mp.release();
            } catch (Exception ignored) {
            }
        }, "polpo-video-release").start();
    }

    private final Runnable releaseRunnable = () -> {
        if (!wantPlaying)
            releasePlayer(true);
    };

    private void showPoster(boolean show) {
        poster.setVisibility(show && posterBitmap != null ? View.VISIBLE : View.INVISIBLE);
    }

    // ── Watchdog ────────────────────────────────────────────────────────────

    private final Runnable watchdog = new Runnable() {
        @Override
        public void run() {
            if (!wantPlaying || torndown)
                return;
            long now = android.os.SystemClock.uptimeMillis();
            if (player != null && prepared) {
                // The decoder may go on while its pictures no longer arrive:
                // a frame nobody took over, or a lost GL context.
                boolean seen = isShown() && getWindowVisibility() == VISIBLE && texture.isAvailable();
                if (!seen || frameSerial != lastWatchSerial) {
                    lastWatchSerial = frameSerial;
                    lastFrameSeenMs = now;
                } else if (now - lastFrameSeenMs >= WATCHDOG_MS) {
                    texture.invalidate();
                    if (now - lastFrameSeenMs >= noPictureLimitMs) {
                        lastFrameSeenMs = now;
                        // Some videos really hold a picture for long: each
                        // new start waits longer than the one before.
                        noPictureLimitMs = Math.min(60_000L, noPictureLimitMs * 2);
                        freshSurface();
                        recover(generation, "no new pictures");
                        handler.postDelayed(this, WATCHDOG_MS);
                        return;
                    }
                }
                if (hasFrame && poster.getVisibility() == VISIBLE)
                    showPoster(false);
                try {
                    int pos = player.getCurrentPosition();
                    boolean playing = player.isPlaying();
                    if (!playing) {
                        player.start();
                        stallTicks++;
                    } else if (pos == lastWatchPos) {
                        stallTicks++;
                    } else {
                        stallTicks = 0;
                    }
                    lastWatchPos = pos;
                } catch (Exception e) {
                    stallTicks = 99;
                }
                if (stallTicks >= 4) {
                    stallTicks = 0;
                    lastWatchPos = -1;
                    recover(generation, "stalled");
                }
            } else if (player != null) {
                if (now - createdMs > 8_000L)
                    recover(generation, "not ready");
            } else if (surface != null && videoPath != null
                    && (errorCount <= MAX_ERRORS || now - createdMs > 20_000L)) {
                // Also after giving up: the decoder may be free again.
                createPlayer();
            }
            handler.postDelayed(this, WATCHDOG_MS);
        }
    };

    private void startWatchdog() {
        stallTicks = 0;
        lastWatchPos = -1;
        lastFrameSeenMs = android.os.SystemClock.uptimeMillis();
        handler.removeCallbacks(watchdog);
        handler.postDelayed(watchdog, WATCHDOG_MS);
    }

    private void stopWatchdog() {
        handler.removeCallbacks(watchdog);
    }
}
