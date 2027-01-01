package io.github.spaghettotech.polpo;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.media.session.MediaController;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.animation.PathInterpolator;
import android.webkit.WebView;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.SeekBar;

import org.json.JSONObject;

import java.util.List;

/**
 * The two optional home screens on the left and on the right of the main one
 * (1.24.0): the swipe, the transition and the life of the screens. A screen is
 * built the first time it is reached and does nothing while it is not shown.
 */
final class SideScreens extends FrameLayout {

    static final int OFF = 0, MUSIC = 1, NOTIFICATIONS = 2, SEARCH = 3, WEATHER = 4, CALENDAR = 5, NOTES = 6;
    static final String[] LABELS = { "Off", "Music player", "Notifications", "Web search", "Weather",
            "Calendar", "Notes" };
    static final String[] ICONS = { "off", "music", "bell", "search", "part", "calendar", "note" };

    /** What the screens need from the launcher. */
    interface Host {
        SharedPreferences prefs();

        int text();

        int accent();

        /** What the widgets and the windows are made of right now. */
        SideSurface surface(int side);

        Typeface face();

        float corner(int dp);

        Drawable appIcon(String pkg);

        List<AppInfo> apps();

        void open(Intent intent);

        boolean launch(String pkg);

        // Music
        MediaController media();

        /** The player of one app, or null. */
        MediaController media(String pkg);

        /** The launcher is in front. */
        boolean onScreen();

        NotificationInfo mediaNotification();

        void mediaKey(int code);

        void openPlayer();

        // Notifications: null while the access is off or not answering.
        List<NotificationInfo> notifications();

        List<NotificationInfo> history();

        void clearHistory();

        void clearAll();

        void fixNotifications();

        void openNotification(NotificationInfo n);

        void dismiss(NotificationInfo n, java.util.function.Consumer<Boolean> done);

        boolean reply(NotificationInfo n, String message);

        // Search
        String[] engines();

        int engine();

        void setEngine(int index);

        String searchUrl(String query);

        // Weather
        JSONObject weather();

        String weatherCity();

        long weatherAt();

        int weatherCode();

        boolean weatherDay();

        float weatherTemp();

        String weatherStatus();

        String weatherName(int code, boolean day);

        void askWeather(boolean force);

        boolean canLocate();

        // Notes
        List<MainActivity.NoteInfo> notes();

        void storeNote(MainActivity.NoteInfo n, String text);

        void removeNote(MainActivity.NoteInfo n);

        void restoreNote(MainActivity.NoteInfo n);

        void notesChanged();

        void permission(int request, String... names);

        /** The side screens moved: 0 is the home at rest. */
        void sideMoved(int screen, boolean moving);

        /** An animated wallpaper is on the home. */
        boolean wallpaperMoves();

        /** One of the layers the wallpaper is made of. */
        boolean isWallpaper(View v);

        /** The home is back at rest. */
        void homeArrived();

        /** The colours behind the system bars are different now. */
        void barsChanged();

        void cancelHomeTouch(MotionEvent ev);
    }

    private final Host host;
    private final View home;
    private final SidePage[] pages = new SidePage[2]; // 0 left, 1 right
    private final int[] kinds = new int[2];
    private String motion = SideMotion.AUTO;
    private float speed = 1f;

    private float pos = 0f; // -1 left screen, 0 home, +1 right screen
    private int current = 0;
    private boolean awake = false, resumed = true;
    private ValueAnimator settle;
    private String playing = "slide";

    private final int slop, minFling;
    private VelocityTracker tracker;
    private float downX, downY, grabX, grabPos;
    private long downAt;
    private boolean tracking, dragging, decided, blockedLeft, blockedRight, onWidget;
    private int dragSide;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private int insetTop, insetBottom, insetIme, insetLeft, insetRight;

    SideScreens(android.content.Context c, Host host, View home) {
        super(c);
        this.host = host;
        this.home = home;
        ViewConfiguration vc = ViewConfiguration.get(c);
        slop = vc.getScaledTouchSlop();
        minFling = Math.round(220 * getResources().getDisplayMetrics().density);
        setWillNotDraw(true);
        setVisibility(INVISIBLE); // laid out in advance, drawn only when needed
        setClipChildren(false);
        setOutlineProvider(null);
        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(this, (v, insets) -> {
            androidx.core.graphics.Insets bars = insets.getInsets(
                    androidx.core.view.WindowInsetsCompat.Type.systemBars()
                            | androidx.core.view.WindowInsetsCompat.Type.displayCutout());
            insetTop = bars.top;
            insetBottom = bars.bottom;
            insetLeft = bars.left;
            insetRight = bars.right;
            insetIme = insets.getInsets(androidx.core.view.WindowInsetsCompat.Type.ime()).bottom;
            for (SidePage p : pages)
                if (p != null)
                    p.setInsets(insetTop, insetBottom, insetIme, insetLeft, insetRight);
            return insets;
        });
    }

    // ── Settings ────────────────────────────────────────────────────────────

    void configure(int left, int right, String motion, float speed) {
        this.motion = SideMotion.normalize(motion);
        this.speed = speed;
        int[] want = { left, right };
        for (int i = 0; i < 2; i++) {
            if (kinds[i] == want[i])
                continue;
            kinds[i] = want[i];
            if (current == (i == 0 ? -1 : 1))
                goHome(false);
            drop(i);
        }
    }

    /** Builds the screens in a quiet moment, so the first swipe is immediate. */
    void prepare() {
        removeCallbacks(prepareLater);
        postDelayed(prepareLater, 1200L);
    }

    private final Runnable prepareLater = () -> {
        if (ScrollActivityTracker.isActive(500)) {
            prepare();
            return;
        }
        // One in each quiet moment.
        boolean first = pages[0] == null && ensure(-1);
        if (first)
            prepare();
        else
            ensure(1);
    };

    boolean uses(int kind) {
        return kinds[0] == kind || kinds[1] == kind;
    }

    boolean isShown(int kind) {
        SidePage p = page(current);
        return awake && p != null && kinds[current < 0 ? 0 : 1] == kind;
    }

    private void drop(int i) {
        if (pages[i] != null) {
            pages[i].sleep();
            pages[i].release();
            removeView(pages[i]);
            pages[i] = null;
        }
    }

    /** Colours, font or shapes changed: the screens are drawn again. */
    void restyle() {
        for (int i = 0; i < 2; i++) {
            if (pages[i] == null)
                continue;
            boolean front = current == (i == 0 ? -1 : 1);
            if (!front && settle == null && !dragging)
                drop(i);
            else
                pages[i].rebuild();
        }
    }

    /** Another size of the screen, or another background behind all of them. */
    void reshape() {
        for (SidePage p : pages)
            if (p != null)
                p.rebuild();
    }

    /** One side has another background. */
    void rebuildSide(int i) {
        if (pages[i] != null)
            pages[i].rebuild();
    }

    /** A setting of one kind changed its layout. */
    void rebuild(int kind) {
        for (int i = 0; i < 2; i++)
            if (pages[i] != null && kinds[i] == kind)
                pages[i].rebuild();
    }

    /**
     * New data of one kind. The visible screen takes it at once, the others in
     * a quiet moment, so that a swipe finds them ready.
     */
    void refresh(int kind) {
        for (int i = 0; i < 2; i++)
            if (pages[i] != null && kinds[i] == kind) {
                if (awake && current == (i == 0 ? -1 : 1) && !moving())
                    pages[i].refresh();
                else
                    later();
            }
    }

    /** The wallpaper behind the glass, or the time, may be another one. */
    void later() {
        stale = true;
        removeCallbacks(catchUp);
        postDelayed(catchUp, 900L);
    }

    private boolean stale = false;

    private final Runnable catchUp = () -> {
        if (!resumed || moving())
            return; // the next arrival or start asks again
        if (ScrollActivityTracker.isActive(400)) {
            later();
            return;
        }
        stale = false;
        for (int i = 0; i < 2; i++)
            if (pages[i] != null) {
                pages[i].repaint();
                pages[i].refresh();
            }
    };

    private boolean moving() {
        return dragging || settle != null;
    }

    boolean isOpen() {
        return current != 0 || pos != 0f;
    }

    boolean brightTop() {
        SidePage p = page(current);
        return p != null && p.brightTop();
    }

    boolean brightBottom() {
        SidePage p = page(current);
        return p != null && p.brightBottom();
    }

    // ── Life ────────────────────────────────────────────────────────────────

    void onResume() {
        resumed = true;
        later();
        SidePage p = page(current);
        if (p != null && !awake) {
            awake = true;
            p.wake();
        }
    }

    void onPause() {
        resumed = false;
        SidePage p = page(current);
        if (p != null && awake) {
            awake = false;
            p.sleep();
        }
    }

    void onDestroy() {
        if (settle != null)
            settle.cancel();
        drop(0);
        drop(1);
    }

    /** Back: first inside the screen, then to the home. */
    boolean onBack() {
        if (!isOpen())
            return false;
        SidePage p = page(current);
        if (p == null || !p.back())
            goHome(true);
        return true;
    }

    void goHome(boolean animated) {
        if (!isOpen())
            return;
        dragging = false;
        if (animated && !SideMotion.NONE.equals(SideMotion.resolve(motion)))
            settleTo(0, 0f);
        else {
            if (settle != null)
                settle.cancel();
            place(0f);
            arrive(0);
        }
    }

    private SidePage page(int screen) {
        return screen == 0 ? null : pages[screen < 0 ? 0 : 1];
    }

    private boolean ensure(int side) {
        int i = side < 0 ? 0 : 1;
        if (kinds[i] == OFF)
            return false;
        if (pages[i] == null) {
            SidePage p = SidePage.create(kinds[i], getContext(), host, side);
            pages[i] = p;
            p.setInsets(insetTop, insetBottom, insetIme, insetLeft, insetRight);
            addView(p, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
            p.rebuild();
        }
        return true;
    }

    // ── Motion ──────────────────────────────────────────────────────────────

    private void begin(int side) {
        playing = SideMotion.resolve(motion);
        ensure(side);
        setVisibility(VISIBLE);
        for (int i = 0; i < 2; i++)
            if (pages[i] != null)
                pages[i].setVisibility(i == (side < 0 ? 0 : 1) ? VISIBLE : INVISIBLE);
        SidePage p = page(side);
        if (p != null) {
            p.catchUp();
            // Glass over the other screen would show both at once.
            if (p.surface.seeThrough() && SideMotion.covers(playing))
                playing = "slide";
            p.still(true);
        }
        setTranslationZ(SideMotion.homeOnTop(playing) ? -1f : 0f);
        // From here on both screens are pictures: a step of the swipe moves
        // them and draws nothing again. A moving wallpaper stays out of the
        // pictures, so its frames do not draw the rest again either.
        if (host.wallpaperMoves() && home instanceof ViewGroup)
            layers((ViewGroup) home, true);
        else
            layer(home, true);
        if (p != null && p.surface.live)
            layers(p, false);
        else
            layer(p, true);
        host.sideMoved(current, true);
    }

    /** Views that are pictures on their own until the swipe ends. */
    private final java.util.ArrayList<View> pictures = new java.util.ArrayList<>();

    private void layers(ViewGroup of, boolean home) {
        for (int i = 0; i < of.getChildCount(); i++) {
            View v = of.getChildAt(i);
            if (v.getVisibility() != VISIBLE || v.getWidth() <= 0 || v.getLayerType() != LAYER_TYPE_NONE
                    || home && host.isWallpaper(v))
                continue;
            v.setLayerType(LAYER_TYPE_HARDWARE, null);
            pictures.add(v);
        }
    }

    private static void layer(View v, boolean on) {
        int type = on ? LAYER_TYPE_HARDWARE : LAYER_TYPE_NONE;
        if (v != null && v.getLayerType() != type)
            v.setLayerType(type, null);
    }

    private void place(float p) {
        ScrollActivityTracker.note(); // the background work waits
        LandscapeView.holdUntil = android.os.SystemClock.uptimeMillis() + 300L;
        pos = p;
        int side = p < 0f ? -1 : p > 0f ? 1 : dragSide != 0 ? dragSide : 1;
        SidePage page = page(side);
        if (page != null)
            SideMotion.apply(home, page, playing, side, Math.abs(p));
        else
            SideMotion.rest(home);
        invalidate();
    }

    void catchUp() {
        for (SidePage p : pages)
            if (p != null)
                p.catchUp();
    }

    private void arrive(int screen) {
        settle = null;
        LandscapeView.holdUntil = 0L;
        int before = current;
        current = screen;
        if (before != screen) {
            SidePage old = page(before);
            if (old != null) {
                if (awake)
                    old.sleep();
                awake = false;
            }
        }
        setTranslationZ(0f);
        layer(home, false);
        for (SidePage p : pages)
            layer(p, false);
        if (page(screen) != null)
            page(screen).catchUp();
        for (View v : pictures)
            layer(v, false);
        pictures.clear();
        if (page(screen) != null)
            page(screen).still(false);
        if (screen == 0) {
            SideMotion.rest(home);
            setVisibility(INVISIBLE);
        } else if (!awake) {
            awake = true;
            page(screen).wake();
        }
        host.sideMoved(screen, false);
        if (stale)
            later();
        if (screen == 0)
            host.homeArrived();
    }

    private void settleTo(int screen, float velocity) {
        if (settle != null)
            settle.cancel();
        int side = screen != 0 ? screen : pos < 0f ? -1 : 1;
        if (page(side) == null || !SideScreens.this.isAttachedToWindow()
                || getVisibility() != VISIBLE)
            begin(side);
        dragSide = side;
        final float from = pos;
        final float to = screen;
        float left = Math.abs(to - from);
        if (left < 0.002f || !ValueAnimator.areAnimatorsEnabled()) {
            place(to);
            arrive(screen);
            return;
        }
        float w = Math.max(1, home.getWidth());
        float ms = (150f + 210f * left) * speed;
        // A fast throw keeps its speed.
        if (Math.abs(velocity) > minFling)
            ms = Math.min(ms, Math.max(110f * speed, 2.6f * left * w / Math.abs(velocity) * 1000f));
        final PathInterpolator soft = new PathInterpolator(0.2f, 0.75f, 0.25f, 1f);
        SoftClock a = new SoftClock(getContext(), ms, t -> place(from + (to - from) * soft.getInterpolation(t)));
        a.addListener(new AnimatorListenerAdapter() {
            private boolean cancelled;

            @Override
            public void onAnimationCancel(Animator animation) {
                cancelled = true;
            }

            @Override
            public void onAnimationEnd(Animator animation) {
                if (!cancelled)
                    arrive(screen);
            }
        });
        settle = a;
        a.start();
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        if (isOpen())
            post(() -> place(pos));
    }

    @Override
    protected boolean drawChild(Canvas c, View child, long time) {
        float t = Math.abs(pos);
        int side = pos < 0f ? -1 : 1;
        if (child != page(side) || t <= 0f || t >= 1f)
            return super.drawChild(c, child, time);
        SideMotion.under(c, child, playing, side, t, getWidth(), getHeight());
        if (!SideMotion.masked(playing)) {
            boolean more = super.drawChild(c, child, time);
            SideMotion.over(c, playing, t, getWidth(), getHeight());
            return more;
        }
        SideMotion.mask(c, path, playing, side, t, getWidth(), getHeight(), () -> super.drawChild(c, child, time));
        return true;
    }

    // ── Touch ───────────────────────────────────────────────────────────────

    /**
     * Sees every touch of the launcher window before the views do.
     *
     * @param free false while a window, an editor or a mode owns the display
     * @return true when the event belongs to the swipe between the screens
     */
    boolean onTouch(MotionEvent ev, boolean free) {
        int action = ev.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            dragging = false;
            decided = false;
            tracking = free && (kinds[0] != OFF || kinds[1] != OFF || isOpen());
            if (!tracking)
                return false;
            downX = ev.getRawX();
            downY = ev.getRawY();
            downAt = ev.getEventTime();
            if (tracker != null)
                tracker.recycle();
            tracker = VelocityTracker.obtain();
            tracker.addMovement(ev);
            if (settle != null) {
                // Caught while it was still moving.
                settle.cancel();
                settle = null;
                dragging = decided = true;
                dragSide = pos < 0f ? -1 : 1;
                grabX = downX;
                grabPos = pos;
                return true;
            }
            blockedLeft = blockedRight = onWidget = false;
            View under = current == 0 ? home : page(current);
            if (under instanceof ViewGroup)
                scan((ViewGroup) under, downX, downY);
            if (current != 0) {
                // A page in the browser takes the swipes, except from the edge.
                SidePage p = page(current);
                float edge = 26 * getResources().getDisplayMetrics().density;
                if (p != null && (current > 0 ? downX < edge : downX > getWidth() - edge))
                    blockedLeft = blockedRight = false;
            }
            return false;
        }
        if (!tracking)
            return false;
        if (tracker != null)
            tracker.addMovement(ev);
        if (action == MotionEvent.ACTION_POINTER_DOWN && !dragging) {
            tracking = false;
            return false;
        }
        float dx = ev.getRawX() - downX, dy = ev.getRawY() - downY;
        if (!decided && (action == MotionEvent.ACTION_MOVE || action == MotionEvent.ACTION_UP)
                && Math.max(Math.abs(dx), Math.abs(dy)) > slop) {
            decided = true;
            boolean toRight = dx < 0; // the finger goes left, the right screen comes
            int side = current != 0 ? current : toRight ? 1 : -1;
            boolean allowed = Math.abs(dx) > Math.abs(dy) * 1.15f
                    && !(toRight ? blockedLeft : blockedRight)
                    && !(onWidget && ev.getEventTime() - downAt > 320L)
                    && (current != 0 ? toRight != (current > 0) : kinds[toRight ? 1 : 0] != OFF);
            if (!allowed) {
                tracking = false;
                return false;
            }
            host.cancelHomeTouch(ev);
            dragging = true;
            dragSide = side;
            begin(side);
            // Counted from the edge of the dead zone, not from this event: a
            // busy moment can deliver the whole swipe in one piece.
            grabX = downX + Math.signum(dx) * slop;
            grabPos = pos;
            if (SideMotion.NONE.equals(playing)) {
                tracking = false;
                int target = current != 0 ? 0 : side;
                place(target);
                arrive(target);
                swallow = action != MotionEvent.ACTION_UP;
                dragging = false;
                return true;
            }
            place(pos);
        }
        if (!dragging)
            return false;
        float w = Math.max(1, home.getWidth());
        if (action == MotionEvent.ACTION_MOVE || action == MotionEvent.ACTION_UP) {
            float p = grabPos - (ev.getRawX() - grabX) / w;
            place(dragSide > 0 ? Math.max(0f, Math.min(1f, p)) : Math.max(-1f, Math.min(0f, p)));
        }
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            float v = 0f;
            if (tracker != null) {
                tracker.computeCurrentVelocity(1000);
                v = tracker.getXVelocity();
                tracker.recycle();
                tracker = null;
            }
            dragging = tracking = false;
            boolean open;
            if (action == MotionEvent.ACTION_UP && Math.abs(v) > minFling)
                open = dragSide > 0 ? v < 0 : v > 0;
            else
                open = Math.abs(pos) > (current == 0 ? 0.35f : 0.65f);
            settleTo(open ? dragSide : 0, v);
        }
        return true;
    }

    private boolean swallow = false;

    /** The rest of a gesture that already changed the screen at once. */
    boolean swallows(MotionEvent ev) {
        if (!swallow)
            return false;
        int a = ev.getActionMasked();
        if (a == MotionEvent.ACTION_DOWN) {
            swallow = false;
            return false;
        }
        if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL)
            swallow = false;
        return true;
    }

    /** Which horizontal directions belong to something under the finger. */
    private void scan(ViewGroup g, float x, float y) {
        int[] at = new int[2];
        for (int i = g.getChildCount() - 1; i >= 0; i--) {
            View c = g.getChildAt(i);
            if (c == null || c.getVisibility() != VISIBLE || c.getAlpha() <= 0.01f || c.getWidth() <= 0)
                continue;
            c.getLocationOnScreen(at);
            if (x < at[0] || x >= at[0] + c.getWidth() * c.getScaleX()
                    || y < at[1] || y >= at[1] + c.getHeight() * c.getScaleY())
                continue;
            Object own = c.getTag(R.id.tag_own_swipe);
            if (own instanceof Integer) {
                blockedRight |= ((Integer) own & 1) != 0;
                blockedLeft |= ((Integer) own & 2) != 0;
            }
            if (c.getTag(R.id.tag_widget_type) != null)
                onWidget = true;
            Object tag = c.getTag();
            if (c instanceof WebView || c instanceof SeekBar || "widget_grip".equals(tag)
                    || "widget_header".equals(tag) || c instanceof EditText && c.isFocused() && current == 0
                            && ((EditText) c).length() > 0) {
                blockedLeft = blockedRight = true;
                return;
            }
            if (c instanceof MusicDeck && ((MusicDeck) c).ownsTouch(x - at[0], y - at[1])
                    || c instanceof MusicScene && ((MusicScene) c).ownsTouch(x - at[0], y - at[1]))
                blockedLeft = blockedRight = true;
            blockedRight |= c.canScrollHorizontally(-1);
            blockedLeft |= c.canScrollHorizontally(1);
            if (c instanceof ViewGroup)
                scan((ViewGroup) c, x, y);
            // The view on top decides, unless it is only an empty layer.
            if (c.isClickable() || onWidget || blockedLeft || blockedRight)
                return;
        }
    }
}
