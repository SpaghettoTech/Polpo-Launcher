package io.github.spaghettotech.polpo;

import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Matrix;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.view.View;

import java.util.WeakHashMap;

/**
 * "Glass" theme modifier: translucent home surfaces showing a frosted blur of
 * the wallpaper behind them. Works on every API level (no RenderEffect).
 *
 * <p>MainActivity keeps one small blurred snapshot of the wallpaper layers
 * (image, video, animated scene, custom background overlay) in
 * {@link #backdrop}. Each glass surface draws, inside its own shape, the
 * region of that snapshot that lies under it on screen (a bitmap shader
 * mapped to window coordinates), then its normal fill with the alpha capped
 * to the glass opacity. Nested glass surfaces skip the backdrop and only get
 * the alpha cap, so a button on a glass sidebar is not "cut out" of it.
 *
 * <p>Everything here runs on the UI thread. Drawing allocates nothing: the
 * shader's local matrix is changed per draw on one shared instance.
 */
public final class GlassEffect {

    private GlassEffect() {
    }

    /** Glass mode on. */
    public static boolean enabled = false;
    /** Max alpha of a glass surface fill (0..255). */
    public static int capAlpha = 200;
    /** The activity window decor: only views drawn there are glass. */
    public static View homeDecor = null;

    // ── Backdrop frames (1.18.1) ──
    // Three small bitmaps rotate: "cur" is the newest blurred frame, "prev"
    // the one before it, the third is written by the producer thread while
    // the other two may still be drawn. Over an animated wallpaper the newest
    // frame cross-fades in over the previous one at display rate, so the
    // frosted glass moves continuously even when frames are produced at a
    // lower rate than the screen refreshes.
    private static final int SLOTS = 3;
    private static final Bitmap[] SLOT_BMP = new Bitmap[SLOTS];
    private static final BitmapShader[] SLOT_SHADER = new BitmapShader[SLOTS];
    private static int cur = -1;
    private static int prev = -1;
    private static float mix = 1f;
    private static long fadeStartNs = 0L;
    private static long fadeDurNs = 0L;
    private static boolean fading = false;
    private static Bitmap backdrop = null; // == SLOT_BMP[cur]
    private static BitmapShader shader = null; // == SLOT_SHADER[cur]
    private static float scaleX = 1f, scaleY = 1f;
    private static final Paint PAINT = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private static final Matrix MATRIX = new Matrix();
    private static final int[] LOC = new int[2];
    private static final Path TMP_PATH = new Path();
    private static final RectF TMP_RECT = new RectF();

    /**
     * Hosts that draw a backdrop: [0] last window position (packed x,y),
     * [1] the pre-draw pass that measured it.
     */
    private static final WeakHashMap<View, long[]> TRACKED = new WeakHashMap<>();
    // Incremented by every checkMoved() (once per frame, before drawing).
    private static long movePass = 0L;

    /**
     * UI thread: a slot bitmap of the given size the producer may write now
     * (neither the current nor the previous frame). Returns its index.
     */
    public static int acquireWriteSlot(int bw, int bh) {
        int slot = 0;
        for (int i = 0; i < SLOTS; i++) {
            if (i != cur && i != prev) {
                slot = i;
                break;
            }
        }
        Bitmap b = SLOT_BMP[slot];
        if (b == null || b.isRecycled() || b.getWidth() != bw || b.getHeight() != bh) {
            b = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888);
            SLOT_BMP[slot] = b;
            SLOT_SHADER[slot] = new BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
        }
        return slot;
    }

    /** The bitmap of a slot returned by {@link #acquireWriteSlot}. */
    public static Bitmap slotBitmap(int slot) {
        return slot >= 0 && slot < SLOTS ? SLOT_BMP[slot] : null;
    }

    /**
     * UI thread: shows the frame written into {@code slot}. With
     * {@code fadeMs > 0} it cross-fades in over the previous frame.
     */
    public static void publishSlot(int slot, int winW, int winH, long fadeMs) {
        if (slot < 0 || slot >= SLOTS || SLOT_BMP[slot] == null)
            return;
        Bitmap b = SLOT_BMP[slot];
        boolean sameSize = backdrop != null && backdrop.getWidth() == b.getWidth()
                && backdrop.getHeight() == b.getHeight();
        if (fadeMs > 0 && cur >= 0 && cur != slot && sameSize) {
            prev = cur;
            mix = 0f;
            fadeStartNs = System.nanoTime();
            fadeDurNs = fadeMs * 1_000_000L;
            startFader();
        } else {
            prev = -1;
            mix = 1f;
            fading = false;
        }
        // Start the texture upload now, off the next frame's critical path
        // (HWUI uploads it asynchronously on the render thread).
        try {
            b.prepareToDraw();
        } catch (Throwable ignored) {
        }
        cur = slot;
        backdrop = b;
        shader = SLOT_SHADER[slot];
        scaleX = winW / (float) b.getWidth();
        scaleY = winH / (float) b.getHeight();
        invalidateTracked();
    }

    public static void clearBackdrop() {
        boolean had = backdrop != null;
        backdrop = null;
        shader = null;
        cur = -1;
        prev = -1;
        mix = 1f;
        fading = false;
        if (had)
            invalidateTracked();
    }

    /** While the whole home slides, its glass and the wallpaper move as one. */
    public static boolean frozen = false;

    /** UI thread: a copy of the blurred wallpaper with {@code fill} over it. */
    public static Bitmap snapshot(int fill) {
        Bitmap b = backdrop;
        if (b == null || b.isRecycled())
            return null;
        Bitmap out = Bitmap.createBitmap(b.getWidth(), b.getHeight(), Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);
        c.drawColor(fill | 0xFF000000);
        c.drawBitmap(b, 0, 0, null);
        c.drawColor(fill);
        return out;
    }

    public static boolean hasBackdrop() {
        return backdrop != null;
    }

    /** Frees the frame bitmaps (glass turned off). */
    public static void releaseFrames() {
        clearBackdrop();
        for (int i = 0; i < SLOTS; i++) {
            SLOT_BMP[i] = null;
            SLOT_SHADER[i] = null;
        }
    }

    // Cross-fade driver: one vsync callback while a fade runs.
    private static final android.view.Choreographer.FrameCallback FADER =
            new android.view.Choreographer.FrameCallback() {
                @Override
                public void doFrame(long frameTimeNanos) {
                    if (!fading)
                        return;
                    long dur = Math.max(1L, fadeDurNs);
                    float m = (frameTimeNanos - fadeStartNs) / (float) dur;
                    if (m >= 1f || prev < 0 || !enabled) {
                        mix = 1f;
                        prev = -1;
                        fading = false;
                    } else {
                        mix = Math.max(0f, m);
                        android.view.Choreographer.getInstance().postFrameCallback(this);
                    }
                    invalidateTracked();
                }
            };

    private static void startFader() {
        if (fading)
            return;
        fading = true;
        android.view.Choreographer.getInstance().postFrameCallback(FADER);
    }

    /** True when glass applies to a view right now (on the home window). */
    public static boolean activeFor(View host) {
        return enabled && host != null && homeDecor != null && host.getRootView() == homeDecor;
    }

    public static void track(View host) {
        if (host != null && !TRACKED.containsKey(host))
            TRACKED.put(host, new long[] { Long.MIN_VALUE, -1L });
    }

    public static void untrack(View host) {
        if (host != null)
            TRACKED.remove(host);
    }

    public static void clearTracked() {
        TRACKED.clear();
    }

    // The home while a side screen covers it or slides over it: its surfaces
    // keep their picture, only the live ones below follow the wallpaper.
    private static View resting = null;
    private static boolean missed = false;
    /** Full-screen backgrounds that show the backdrop itself (side screens). */
    private static final java.util.Set<Drawable> LIVE =
            java.util.Collections.newSetFromMap(new WeakHashMap<>());

    public static void setResting(View root) {
        resting = root;
        if (root == null && missed) {
            missed = false;
            invalidateTracked();
        }
    }

    private static boolean rests(View v) {
        if (resting == null)
            return false;
        Object p = v;
        while (p instanceof View) {
            if (p == resting)
                return true;
            p = ((View) p).getParent();
        }
        return false;
    }

    static void live(Drawable d) {
        LIVE.add(d);
    }

    private static View shownHost(Drawable d) {
        Object h = d != null ? d.getCallback() : null;
        return h instanceof View && ((View) h).isAttachedToWindow() && ((View) h).isShown() ? (View) h : null;
    }

    public static void invalidateTracked() {
        // Hidden surfaces (a GONE panel, a closed section) are skipped: they
        // are redrawn by the framework anyway when they become visible.
        for (View v : TRACKED.keySet()) {
            if (v == null || !v.isAttachedToWindow() || !v.isShown())
                continue;
            if (rests(v))
                missed = true;
            else
                v.invalidate();
        }
        for (Drawable d : LIVE) {
            View host = shownHost(d);
            if (host != null)
                host.invalidate();
        }
    }

    /** Draws the whole backdrop over 0,0 .. w,h. False when there is none. */
    static boolean drawWhole(Canvas canvas, float w, float h) {
        if (shader == null || backdrop == null)
            return false;
        MATRIX.setScale(w / backdrop.getWidth(), h / backdrop.getHeight());
        TMP_RECT.set(0, 0, w, h);
        BitmapShader before = prev >= 0 && mix < 1f ? SLOT_SHADER[prev] : null;
        if (before != null) {
            before.setLocalMatrix(MATRIX);
            fillShape(canvas, before, 255, null, TMP_RECT, 0f);
        }
        shader.setLocalMatrix(MATRIX);
        int a = before != null ? Math.round(mix * 255f) : 255;
        if (a > 0)
            fillShape(canvas, shader, a, null, TMP_RECT, 0f);
        return true;
    }

    /** True when at least one glass surface is on screen. */
    public static boolean anyTrackedShown() {
        for (View v : TRACKED.keySet()) {
            if (v != null && v.isAttachedToWindow() && v.isShown() && !rests(v))
                return true;
        }
        for (Drawable d : LIVE)
            if (shownHost(d) != null)
                return true;
        return false;
    }

    /**
     * Called before each frame (pre-draw): a glass surface that moved on
     * screen (scrolling list, dragged window or widget) is redrawn so its
     * backdrop stays aligned with the wallpaper.
     */
    public static void checkMoved() {
        if (frozen || !enabled || backdrop == null || TRACKED.isEmpty())
            return;
        long pass = ++movePass;
        for (java.util.Map.Entry<View, long[]> e : TRACKED.entrySet()) {
            View v = e.getKey();
            if (v == null || !v.isAttachedToWindow() || v.getVisibility() != View.VISIBLE)
                continue;
            v.getLocationInWindow(LOC);
            long packed = (((long) LOC[0]) << 32) | (LOC[1] & 0xFFFFFFFFL);
            long[] last = e.getValue();
            // The draw of this same frame reuses the position measured here
            // instead of walking the view tree again for every surface.
            last[1] = pass;
            if (last[0] != packed) {
                last[0] = packed;
                v.invalidate();
            }
        }
    }

    /** Alpha to draw a fill of alpha {@code a} with in glass mode. */
    public static int cap(int a) {
        return Math.min(a, capAlpha);
    }

    /**
     * Draws the frosted backdrop for {@code host} into {@code canvas} (in the
     * host's background coordinates), clipped to {@code path} or, when null,
     * to {@code rect} with corner {@code radius}.
     */
    public static boolean drawBackdrop(Canvas canvas, View host, Path path, RectF rect, float radius) {
        if (shader == null || backdrop == null || !activeFor(host))
            return false;
        long[] cached = TRACKED.get(host);
        if (cached != null && cached[1] == movePass && cached[0] != Long.MIN_VALUE) {
            LOC[0] = (int) (cached[0] >> 32);
            LOC[1] = (int) cached[0];
        } else {
            host.getLocationInWindow(LOC);
        }
        // A view scrolled inside its parent draws its background translated
        // by the scroll offset, so background (0,0) is the visible top-left.
        MATRIX.setScale(scaleX, scaleY);
        MATRIX.postTranslate(-LOC[0], -LOC[1]);
        BitmapShader prevShader = (prev >= 0 && mix < 1f) ? SLOT_SHADER[prev] : null;
        if (prevShader != null) {
            prevShader.setLocalMatrix(MATRIX);
            fillShape(canvas, prevShader, 255, path, rect, radius);
            int a = Math.round(mix * 255f);
            if (a > 0) {
                shader.setLocalMatrix(MATRIX);
                fillShape(canvas, shader, a, path, rect, radius);
            }
        } else {
            shader.setLocalMatrix(MATRIX);
            fillShape(canvas, shader, 255, path, rect, radius);
        }
        return true;
    }

    private static void fillShape(Canvas canvas, Shader s, int alpha, Path path, RectF rect, float radius) {
        PAINT.setShader(s);
        PAINT.setAlpha(alpha);
        if (path != null && !path.isEmpty())
            canvas.drawPath(path, PAINT);
        else if (rect != null) {
            if (radius > 0f)
                canvas.drawRoundRect(rect, radius, radius, PAINT);
            else
                canvas.drawRect(rect, PAINT);
        }
        PAINT.setShader(null);
        PAINT.setAlpha(255);
    }

    /** Fill alpha of a supported drawable, or -1. */
    static int fillAlphaOf(Drawable d) {
        if (d instanceof ColorDrawable)
            return Color.alpha(((ColorDrawable) d).getColor());
        if (d instanceof GradientDrawable) {
            if (Build.VERSION.SDK_INT >= 24) {
                android.content.res.ColorStateList c = ((GradientDrawable) d).getColor();
                if (c != null)
                    return Color.alpha(c.getDefaultColor());
                return 255; // gradient fill
            }
            return 255;
        }
        return -1;
    }

    /** Fill colour of a supported drawable, or null. */
    static Integer fillColorOf(Drawable d) {
        if (d instanceof GlassDrawable)
            d = ((GlassDrawable) d).inner;
        if (d instanceof ColorDrawable)
            return ((ColorDrawable) d).getColor();
        if (d instanceof GradientDrawable && Build.VERSION.SDK_INT >= 24) {
            android.content.res.ColorStateList c = ((GradientDrawable) d).getColor();
            return c != null ? c.getDefaultColor() : null;
        }
        return null;
    }

    /**
     * Wraps a plain (colour / gradient) background so it becomes glass. The
     * wrapper delegates bounds, state, padding and outline to the original.
     */
    public static final class GlassDrawable extends Drawable implements Drawable.Callback {
        final Drawable inner;
        private final View host;
        boolean backdropOn;

        GlassDrawable(Drawable inner, View host, boolean backdropOn) {
            this.inner = inner;
            this.host = host;
            this.backdropOn = backdropOn;
            inner.setCallback(this);
        }

        public Drawable getInner() {
            return inner;
        }

        @Override
        public void draw(Canvas canvas) {
            boolean active = activeFor(host);
            if (active && backdropOn) {
                Rect b = getBounds();
                TMP_RECT.set(b);
                Path p = null;
                float radius = 0f;
                if (inner instanceof GradientDrawable && Build.VERSION.SDK_INT >= 24) {
                    GradientDrawable g = (GradientDrawable) inner;
                    float[] radii = null;
                    try {
                        radii = g.getCornerRadii();
                    } catch (Exception ignored) {
                    }
                    if (g.getShape() == GradientDrawable.OVAL) {
                        TMP_PATH.reset();
                        TMP_PATH.addOval(TMP_RECT, Path.Direction.CW);
                        p = TMP_PATH;
                    } else if (radii != null && radii.length == 8) {
                        TMP_PATH.reset();
                        TMP_PATH.addRoundRect(TMP_RECT, radii, Path.Direction.CW);
                        p = TMP_PATH;
                    } else {
                        radius = g.getCornerRadius();
                    }
                }
                drawBackdrop(canvas, host, p, TMP_RECT, radius);
            }
            int a = active ? fillAlphaOf(inner) : -1;
            if (a > capAlpha && a > 0) {
                int prev = Build.VERSION.SDK_INT >= 19 ? inner.getAlpha() : 255;
                int mod = Math.max(0, Math.min(255, Math.round(prev * (capAlpha / (float) a))));
                inner.setCallback(null);
                inner.setAlpha(mod);
                inner.draw(canvas);
                inner.setAlpha(prev);
                inner.setCallback(this);
            } else {
                inner.draw(canvas);
            }
        }

        @Override
        protected void onBoundsChange(Rect bounds) {
            inner.setBounds(bounds);
        }

        @Override
        protected boolean onStateChange(int[] state) {
            return inner.setState(state);
        }

        @Override
        public boolean isStateful() {
            return inner.isStateful();
        }

        @Override
        public boolean getPadding(Rect padding) {
            return inner.getPadding(padding);
        }

        @Override
        public void getOutline(Outline outline) {
            inner.getOutline(outline);
        }

        @Override
        public int getIntrinsicWidth() {
            return inner.getIntrinsicWidth();
        }

        @Override
        public int getIntrinsicHeight() {
            return inner.getIntrinsicHeight();
        }

        @Override
        public void setAlpha(int alpha) {
            inner.setAlpha(alpha);
        }

        @Override
        public int getAlpha() {
            return Build.VERSION.SDK_INT >= 19 ? inner.getAlpha() : 255;
        }

        @Override
        public void setColorFilter(ColorFilter colorFilter) {
            inner.setColorFilter(colorFilter);
        }

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }

        @Override
        public void setHotspot(float x, float y) {
            inner.setHotspot(x, y);
        }

        @Override
        public void jumpToCurrentState() {
            inner.jumpToCurrentState();
        }

        @Override
        public boolean setVisible(boolean visible, boolean restart) {
            inner.setVisible(visible, restart);
            return super.setVisible(visible, restart);
        }

        @Override
        public void invalidateDrawable(Drawable who) {
            invalidateSelf();
        }

        @Override
        public void scheduleDrawable(Drawable who, Runnable what, long when) {
            scheduleSelf(what, when);
        }

        @Override
        public void unscheduleDrawable(Drawable who, Runnable what) {
            unscheduleSelf(what);
        }
    }

    // ── Blur ────────────────────────────────────────────────────────────────

    /**
     * In-place blur of an ARGB buffer: three box passes per axis, a close
     * approximation of a gaussian. Worker thread; ~1-2 ms for the small
     * snapshot sizes used here.
     */
    public static void blur(int[] px, int w, int h, int radius) {
        blur(px, null, w, h, radius);
    }

    /** Same, with a caller-owned scratch buffer (no allocation per frame). */
    public static void blur(int[] px, int[] scratch, int w, int h, int radius) {
        if (radius < 1 || w < 2 || h < 2)
            return;
        int[] tmp = (scratch != null && scratch.length >= px.length) ? scratch : new int[px.length];
        for (int pass = 0; pass < 3; pass++) {
            boxH(px, tmp, w, h, radius);
            boxV(tmp, px, w, h, radius);
        }
    }

    private static void boxH(int[] src, int[] dst, int w, int h, int r) {
        int mul = 65536 / (r * 2 + 1);
        for (int y = 0; y < h; y++) {
            int row = y * w;
            int sa = 0, sr = 0, sg = 0, sb = 0;
            for (int i = -r; i <= r; i++) {
                int c = src[row + Math.min(w - 1, Math.max(0, i))];
                sa += c >>> 24;
                sr += (c >> 16) & 0xFF;
                sg += (c >> 8) & 0xFF;
                sb += c & 0xFF;
            }
            for (int x = 0; x < w; x++) {
                dst[row + x] = (((sa * mul) >>> 16) << 24) | (((sr * mul) >>> 16) << 16) | (((sg * mul) >>> 16) << 8) | ((sb * mul) >>> 16);
                int out = src[row + Math.max(0, x - r)];
                int in = src[row + Math.min(w - 1, x + r + 1)];
                sa += (in >>> 24) - (out >>> 24);
                sr += ((in >> 16) & 0xFF) - ((out >> 16) & 0xFF);
                sg += ((in >> 8) & 0xFF) - ((out >> 8) & 0xFF);
                sb += (in & 0xFF) - (out & 0xFF);
            }
        }
    }

    private static void boxV(int[] src, int[] dst, int w, int h, int r) {
        int mul = 65536 / (r * 2 + 1);
        for (int x = 0; x < w; x++) {
            int sa = 0, sr = 0, sg = 0, sb = 0;
            for (int i = -r; i <= r; i++) {
                int c = src[Math.min(h - 1, Math.max(0, i)) * w + x];
                sa += c >>> 24;
                sr += (c >> 16) & 0xFF;
                sg += (c >> 8) & 0xFF;
                sb += c & 0xFF;
            }
            for (int y = 0; y < h; y++) {
                dst[y * w + x] = (((sa * mul) >>> 16) << 24) | (((sr * mul) >>> 16) << 16) | (((sg * mul) >>> 16) << 8) | ((sb * mul) >>> 16);
                int out = src[Math.max(0, y - r) * w + x];
                int in = src[Math.min(h - 1, y + r + 1) * w + x];
                sa += (in >>> 24) - (out >>> 24);
                sr += ((in >> 16) & 0xFF) - ((out >> 16) & 0xFF);
                sg += ((in >> 8) & 0xFF) - ((out >> 8) & 0xFF);
                sb += (in & 0xFF) - (out & 0xFF);
            }
        }
    }
}
