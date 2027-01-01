package io.github.spaghettotech.polpo;

import android.Manifest;
import android.annotation.SuppressLint;
import android.content.ContentUris;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.net.Uri;
import android.os.Build;
import android.provider.CalendarContract;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.time.temporal.WeekFields;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** The calendar over a landscape: a month, a day by the hour, a week of cards, or one large date. */
@SuppressLint("ViewConstructor")
final class SideCalendarPage extends SidePage {

    private static final long JULIAN = 2440588L;

    private static final class Event {
        long id, begin, end;
        int first, last, tone; // days since 1970
        boolean allDay, work;
        String title, place;
    }

    private FrameLayout frame; // everything but the choice of the calendars
    private LinearLayout page, grid, agenda, strips;
    private ScrollView scroll;
    private LandscapeView scene;
    private CalendarArt.Shade shade;
    private CalendarArt.Still haze;
    private CalendarArt.Look look;
    private final List<View> glasses = new ArrayList<>();
    private Fan fan;
    private Columns columns;
    private Numeral numeral;
    private YearLine year;
    private int style;
    private boolean wide, large, halted;
    private YearMonth showing = YearMonth.now();
    private LocalDate chosen = LocalDate.now(), seenToday = LocalDate.now();
    private List<Event> events = new ArrayList<>();
    private LinearLayout sheet, list; // the choice of the calendars
    private boolean choosing = false;
    private int request = 0;
    private boolean allowed;

    /** Colours of the landscapes; the place has a key for each style. */
    static final String KEY_TONE = "side_calendar_tone", KEY_PLACE = "side_calendar_place_";
    private static final int[] PLACES = { 1, 6, 1, 10 };
    /** One place for each day of the week, from Monday. */
    private static final int[] DAYS = { 1, 9, 6, 10, 3, 2, 5 };

    static int place(android.content.SharedPreferences prefs, int style) {
        return Landscape.valid(prefs.getInt(KEY_PLACE + style, PLACES[style]));
    }

    static int tones(android.content.SharedPreferences prefs) {
        return Math.max(0, Math.min(Landscape.TONES.length - 1, prefs.getInt(KEY_TONE, 0)));
    }

    SideCalendarPage(Context c, SideScreens.Host host, int side) {
        super(c, host, side);
    }

    private final Runnable clock = new Runnable() {
        @Override
        public void run() {
            refresh(); // moves the point of now and the day at midnight
            postDelayed(this, 60_000L);
        }
    };

    @Override
    void onWake() {
        removeCallbacks(clock);
        postDelayed(clock, 60_000L);
        moveScenes();
    }

    @Override
    void onSleep() {
        removeCallbacks(clock);
        moveScenes();
    }

    @Override
    void still(boolean on) {
        halted = on;
        moveScenes();
    }

    private void moveScenes() {
        boolean on = awake && !halted;
        if (scene != null)
            scene.move(on);
        if (fan != null)
            fan.live(on);
        if (columns != null)
            columns.live(on);
        if (numeral != null)
            numeral.move(on);
    }

    @Override
    boolean toTheEdges() {
        return true;
    }

    @Override
    boolean veiled() {
        return false;
    }

    private LandscapeView landscape(int place) {
        LandscapeView v = new LandscapeView(getContext(), bg, text, accent, 0f);
        v.mood(place, CalendarArt.CODE, CalendarArt.HOUR).sky(look.tone, 0, 0);
        v.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        return v;
    }

    /** False before the first layout, and while the screen has turned but the page has not yet. */
    private boolean measured() {
        android.util.DisplayMetrics m = getResources().getDisplayMetrics();
        return getHeight() > 0 && getWidth() > 0 && getWidth() > getHeight() == m.widthPixels > m.heightPixels;
    }

    private int madeFor = 0;

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        if (madeFor > 0 && Math.abs(w - madeFor) > w * 0.04f) // a window beside another one
            post(this::rebuild);
    }

    /** Height and width of the page in pixels, before the first layout too. */
    private int tall() {
        return measured() ? getHeight() : getResources().getDisplayMetrics().heightPixels;
    }

    private int broad() {
        return measured() ? getWidth() : getResources().getDisplayMetrics().widthPixels;
    }

    /** The one gap between the parts on a wide screen. */
    private int gap() {
        return dp(large ? 32 : 22);
    }

    /** Free width at both sides of a column on a tall screen. */
    private int side(int dp) {
        return dp(dp) + Math.max(0, (Math.round(broad() / d) - 620) / 2) * Math.round(d);
    }

    @Override
    void build() {
        madeFor = broad();
        drawn = null;
        scene = null;
        shade = null;
        haze = null;
        fan = null;
        columns = null;
        numeral = null;
        year = null;
        scroll = null;
        strips = null;
        glasses.clear();
        android.content.res.Configuration size = getResources().getConfiguration();
        wide = flat();
        large = Math.min(size.screenWidthDp, size.screenHeightDp) >= 600;
        style = SideStyles.of(host.prefs(), SideScreens.CALENDAR);
        look = new CalendarArt.Look(bg, text, accent, tones(host.prefs()));
        frame = new FrameLayout(getContext());
        addView(frame, new LayoutParams(MATCH, MATCH));
        grid = column();
        grid.setClipChildren(false);
        agenda = column();
        page = column();
        page.setClipChildren(false);
        page.setClipToPadding(false);
        if (style != SideStyles.YEAR && surface.raw == null)
            setBackgroundColor(bg); // the landscape goes out into this colour
        if (style == SideStyles.DAY)
            buildDay();
        else if (style == SideStyles.DAYS)
            buildWeek();
        else if (style == SideStyles.YEAR)
            buildDate();
        else
            buildMonth();

        sheet = column();
        sheet.setBackground(cover());
        sheet.setClickable(true);
        LinearLayout bar = row();
        bar.addView(icon("back", text, 24, 48, "Back to the calendar", this::closeSheet));
        bar.addView(strong("Calendars", 22f, text), lp(0, WRAP, 1f, dp(6), 0, 0, 0));
        sheet.addView(bar, lp(MATCH, dp(56), 0, side(8), 0, side(8), 0));
        ScrollView all = new ScrollView(getContext());
        all.setVerticalScrollBarEnabled(false);
        list = column();
        all.addView(list, new LayoutParams(MATCH, WRAP));
        sheet.addView(all, lp(MATCH, 0, 1f, side(0), 0, side(0), 0));
        sheet.setVisibility(choosing ? VISIBLE : GONE);
        addView(sheet, new LayoutParams(MATCH, MATCH));
        if (choosing)
            showCalendars();
        show();
        moveScenes();
    }

    /** The landscape on the whole page or on its upper part, with the shade on it. */
    private void back(int height, CalendarArt.Shade over) {
        if (surface.raw != null)
            return; // the person's own picture is there already
        scene = landscape(place(host.prefs(), style)).frosted(this::repaintGlass);
        FrameLayout b = new FrameLayout(getContext());
        LayoutParams at = new LayoutParams(MATCH, height);
        if (height != MATCH) // the peaks stand above the sheet of the month
            at.topMargin = -Math.round(tall() * 0.05f);
        b.addView(scene, at);
        shade = over;
        b.addView(over, new LayoutParams(at));
        frame.addView(b, new LayoutParams(MATCH, MATCH));
    }

    /** The person's own picture under the glass: the background of the page itself. */
    private final CalendarArt.Frost own = new CalendarArt.Frost() {
        @Override
        public android.graphics.Bitmap frost() {
            return surface.image;
        }

        @Override
        public boolean frostMatrix(android.graphics.Matrix m) {
            m.setScale(getWidth() / (float) surface.image.getWidth(), getHeight() / (float) surface.image.getHeight());
            return getWidth() > 0;
        }
    };

    private void repaintGlass() {
        for (View v : glasses)
            v.invalidate();
        if (track != null)
            track.invalidate();
    }

    private <T extends View> T glass(T v, float tint, int cornerDp, boolean press) {
        CalendarArt.Glass g = surface.raw != null
                ? new CalendarArt.Glass(v, this, this, own, null, pure(), text, tint * 0.6f, host.corner(cornerDp), d)
                : new CalendarArt.Glass(v, this, scene, scene, shade, bg, text, tint, host.corner(cornerDp), d);
        v.setBackground(press ? pressable(g, cornerDp) : g);
        v.setElevation(7 * d);
        glasses.add(v);
        return v;
    }

    /** The two lines at the top; a tap goes back to today. */
    private LinearLayout titles(float sp) {
        LinearLayout words = column();
        headTitle = single(strong("", sp, text));
        headTitle.setLetterSpacing(-0.02f);
        headTitle.setAutoSizeTextTypeUniformWithConfiguration(18, Math.round(sp), 1, TypedValue.COMPLEX_UNIT_SP);
        headTitle.setGravity(Gravity.CENTER_VERTICAL);
        words.addView(headTitle, lp(MATCH, dp(sp * 1.32f), 0, 0, 0, 0, 0));
        headNote = single(label("", 15f, text));
        if (wide && style == SideStyles.DAYS) { // beside each other: the height belongs to the cards
            words.setOrientation(LinearLayout.HORIZONTAL);
            words.setGravity(Gravity.BOTTOM);
            headTitle.setAutoSizeTextTypeWithDefaults(TextView.AUTO_SIZE_TEXT_TYPE_NONE);
            headTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
            headTitle.setLayoutParams(lp(WRAP, WRAP, 0, 0, 0, 0, 0));
            words.setBaselineAligned(true);
            words.addView(headNote, lp(0, WRAP, 1f, dp(16), 0, 0, 0));
        } else
            words.addView(headNote, lp(MATCH, WRAP, 0, dp(1), 0, 0, 0));
        words.setOnClickListener(v -> toToday());
        return words;
    }

    /** Plain icons; the outer ones reach the margin with their line, not with their touch area. */
    private LinearLayout keys(boolean steps, String step) {
        LinearLayout r = row();
        if (steps) {
            r.addView(icon("left", text, 22, 44, "Previous " + step, () -> move(-1)));
            r.addView(icon("right", text, 22, 44, "Next " + step, () -> move(1)));
        }
        if (!steps || wide)
            r.addView(icon("calendar", text, 22, 44, "Calendars", this::openSheet));
        r.addView(icon("plus", text, 22, 44, "New event", this::insert));
        return r;
    }

    private LinearLayout header(float sp, boolean steps, String step) {
        LinearLayout h = row();
        h.setGravity(Gravity.TOP);
        h.addView(titles(sp), lp(0, WRAP, 1f, 0, 0, dp(6), 0));
        h.addView(keys(steps, step), lp(WRAP, WRAP, 0, 0, dp(2), wide ? -dp(11) : 0, 0));
        return h;
    }

    private ScrollView scroller(View in) {
        ScrollView s = new ScrollView(getContext());
        s.setVerticalScrollBarEnabled(false);
        s.setFillViewport(true);
        s.setClipToPadding(false);
        s.addView(in, new LayoutParams(MATCH, WRAP));
        return s;
    }

    private void buildMonth() {
        if (wide) {
            back(MATCH, new CalendarArt.Shade(getContext(), bg, true, 0f, 0.88f, 0.36f, 0.56f, 0.75f, 0f));
            LinearLayout both = row();
            both.setClipChildren(false);
            both.setClipToPadding(false);
            LinearLayout left = column();
            left.addView(titles(large ? 44f : 34f));
            agenda.setGravity(Gravity.BOTTOM);
            ScrollView s = scroller(agenda);
            s.setVerticalFadingEdgeEnabled(true);
            s.setFadingEdgeLength(dp(20));
            left.addView(s, lp(MATCH, 0, 1f, 0, dp(large ? 24 : 10), 0, dp(large ? 24 : 6)));
            left.addView(keys(true, "month"), lp(WRAP, WRAP, 0, -dp(11), 0, 0, 0));
            both.addView(left, lp(Math.max(dp(236), Math.min(dp(360), Math.round(broad() * 0.29f))), MATCH, 0, 0, 0, 0, 0));
            glass(grid, 0.62f, 26, false);
            grid.setPadding(gap() / 2, dp(large ? 20 : 8), gap() / 2, dp(large ? 18 : 6));
            both.addView(grid, lp(0, MATCH, 1f, gap(), 0, 0, 0));
            page.addView(both, lp(MATCH, 0, 1f, 0, 0, 0, 0));
            frame.addView(page, new LayoutParams(MATCH, MATCH));
            return;
        }
        back(Math.round(tall() * 0.56f),
                new CalendarArt.Shade(getContext(), bg, false, 0f, 0.40f, 0.36f, 0.06f, 0.70f, 0.40f, 0.95f, 1f));
        page.addView(header(38f, true, "month"), lp(MATCH, WRAP, 0, side(26), 0, side(12), Math.round(tall() * 0.058f)));
        glass(grid, 0.62f, 28, false);
        grid.setPadding(dp(14), dp(12), dp(14), dp(10));
        page.addView(grid, lp(MATCH, WRAP, 0, side(16), 0, side(16), 0));
        page.addView(agenda, lp(MATCH, WRAP, 0, side(28), dp(22), side(28), 0));
        scroll = scroller(page);
        final View behind = scene != null ? (View) scene.getParent() : null;
        scroll.setOnScrollChangeListener((v, x, y, ox, oy) -> {
            if (behind != null)
                behind.setTranslationY(-y * 0.45f);
            repaintGlass();
        });
        frame.addView(scroll, new LayoutParams(MATCH, MATCH));
    }

    private void buildDay() {
        if (wide)
            back(MATCH, new CalendarArt.Shade(getContext(), bg, false, 0f, 0.78f, 0.62f, 0.20f, 1f, 0f));
        else
            back(MATCH, new CalendarArt.Shade(getContext(), bg, false, 0f, 0.86f, 0.26f, 0.62f, 0.62f, 0.24f, 0.8f, 0f));
        strips = new Strip();
        if (wide) {
            FrameLayout h = new FrameLayout(getContext());
            h.addView(header(large ? 44f : 34f, false, ""), new LayoutParams(MATCH, WRAP));
            h.addView(strips, new LayoutParams(Math.min(dp(large ? 420 : 312), Math.round(broad() * 0.42f)), WRAP,
                    Gravity.CENTER_HORIZONTAL));
            page.addView(h, lp(MATCH, WRAP, 0, 0, 0, 0, 0));
        } else {
            page.addView(header(38f, false, ""), lp(MATCH, WRAP, 0, side(26), 0, side(12), dp(16)));
            page.addView(strips, lp(MATCH, WRAP, 0, side(16), 0, side(16), dp(10)));
        }
        grid.addView(agenda, lp(MATCH, WRAP, 0, 0, 0, 0, 0));
        scroll = scroller(grid);
        scroll.setClipToPadding(true);
        scroll.setVerticalFadingEdgeEnabled(true);
        scroll.setFadingEdgeLength(dp(18));
        scroll.setOnScrollChangeListener((v, x, y, ox, oy) -> repaintGlass());
        page.addView(scroll, lp(MATCH, 0, 1f, 0, 0, 0, 0));
        frame.addView(page, new LayoutParams(MATCH, MATCH));
    }

    private void buildWeek() {
        if (surface.raw == null) {
            haze = new CalendarArt.Still(getContext(), look, dayPlace(chosen), true);
            frame.addView(haze, new LayoutParams(MATCH, MATCH));
            frame.addView(wide ? new CalendarArt.Shade(getContext(), bg, false, 0f, 0.64f, 1f, 0.64f)
                : new CalendarArt.Shade(getContext(), bg, false, 0f, 0.66f, 0.35f, 0.36f, 0.70f, 0.72f, 0.96f, 1f),
                    new LayoutParams(MATCH, MATCH));
        }
        if (wide) {
            page.addView(header(large ? 44f : 34f, true, "week"), lp(MATCH, WRAP, 0, 0, 0, 0, dp(large ? 24 : 12)));
            columns = new Columns();
            page.addView(columns, lp(MATCH, 0, 1f, 0, 0, 0, 0));
            page.addView(agenda, lp(MATCH, WRAP, 0, 0, 0, 0, 0));
        } else {
            page.addView(header(38f, false, ""), lp(MATCH, WRAP, 0, side(26), 0, side(12), dp(18)));
            fan = new Fan();
            page.addView(fan, lp(MATCH, 0, 1f, 0, 0, 0, 0));
            strips = new Strip();
            page.addView(strips, lp(MATCH, WRAP, 0, side(16), dp(6), side(16), dp(10)));
            agenda.setGravity(Gravity.CENTER);
            page.addView(agenda, lp(MATCH, WRAP, 0, side(26), 0, side(26), 0));
        }
        frame.addView(page, new LayoutParams(MATCH, MATCH));
    }

    private void buildDate() {
        page.setClipChildren(true);
        numeral = new Numeral();
        year = new YearLine();
        ScrollView s = scroller(agenda);
        s.setVerticalFadingEdgeEnabled(true);
        s.setFadingEdgeLength(dp(18));
        if (wide) {
            LinearLayout both = row();
            both.addView(numeral, lp(0, MATCH, 1.18f, 0, 0, 0, 0));
            LinearLayout right = column();
            right.addView(header(large ? 44f : 34f, false, ""), lp(MATCH, WRAP, 0, 0, 0, 0, dp(large ? 28 : 8)));
            agenda.setGravity(Gravity.BOTTOM);
            right.addView(s, lp(MATCH, 0, 1f, 0, 0, 0, 0));
            both.addView(right, lp(0, MATCH, 1f, gap() * 2, 0, 0, 0));
            page.addView(both, lp(MATCH, 0, 1f, 0, 0, 0, dp(large ? 26 : 8)));
            page.addView(year, lp(MATCH, WRAP, 0, 0, 0, 0, 0));
        } else {
            page.addView(header(26f, false, ""), lp(MATCH, WRAP, 0, side(28), 0, side(12), 0));
            page.addView(numeral, lp(MATCH, 0, 1.1f, 0, 0, 0, 0));
            page.addView(s, lp(MATCH, 0, 0.84f, side(28), 0, side(28), dp(8)));
            page.addView(year, lp(MATCH, WRAP, 0, side(24), 0, side(24), dp(14)));
        }
        frame.addView(page, new LayoutParams(MATCH, MATCH));
    }

    @Override
    void applyInsets() {
        if (sheet == null)
            return;
        sheet.setPadding(leftEdge, top + dp(6), rightEdge, foot());
        if (wide) {
            int m = dp(large ? 34 : 22);
            page.setPadding(leftEdge + m, Math.max(m, top + dp(8)), rightEdge + m, Math.max(m, bottom + dp(8)));
        } else if (style == SideStyles.MONTH)
            scroll.setPadding(leftEdge, top + dp(18), rightEdge, foot() + dp(12));
        else
            page.setPadding(leftEdge, top + dp(18), rightEdge, foot() + dp(4));
    }

    private void toToday() {
        go(LocalDate.now());
    }

    /** Another day by hand: the parts that can move there do. */
    private void go(LocalDate day) {
        int by = Long.signum(ChronoUnit.DAYS.between(chosen, day));
        boolean far = !YearMonth.from(day).equals(showing);
        LocalDate before = monday();
        chosen = day;
        showing = YearMonth.from(day);
        boolean week = !monday().equals(before);
        refresh();
        if (style == SideStyles.MONTH && far)
            slide(grid, by);
        if (week && strips != null)
            slide(strips, by);
        if (week && columns != null)
            slide(columns, by);
        if (style == SideStyles.DAY && by != 0)
            slide(grid, by);
    }

    private void slide(View v, int by) {
        ViewGroup g = v == grid && style == SideStyles.MONTH ? (ViewGroup) grid : null;
        if (g != null) { // the glass stays, what is written on it moves
            for (int i = 1; i < g.getChildCount(); i++)
                slideOne(g.getChildAt(i), by);
            return;
        }
        slideOne(v, by);
    }

    private void slideOne(View v, int by) {
        final float from = by * dp(30);
        v.setTranslationX(from);
        v.setAlpha(0.15f);
        new SoftClock(getContext(), 240f, t -> {
            float e = 1f - (1f - t) * (1f - t) * (1f - t);
            v.setTranslationX(from * (1f - e));
            v.setAlpha(0.15f + 0.85f * e);
        }).start();
    }

    private void move(int by) {
        LocalDate now = LocalDate.now();
        if (style != SideStyles.MONTH) {
            go(chosen.plusWeeks(by));
            return;
        }
        YearMonth to = showing.plusMonths(by);
        go(to.equals(YearMonth.from(now)) ? now : to.atDay(1));
    }

    @Override
    void repainted() {
        if (sheet != null)
            sheet.setBackground(cover());
        if (style != SideStyles.YEAR && surface.raw == null)
            setBackgroundColor(bg);
    }

    @Override
    boolean back() {
        if (choosing) {
            closeSheet();
            return true;
        }
        if (chosen.equals(LocalDate.now()) && showing.equals(YearMonth.now()))
            return false;
        toToday();
        return true;
    }

    private DayOfWeek weekStart() {
        return WeekFields.of(Locale.getDefault()).getFirstDayOfWeek();
    }

    /** The first day of the week of the chosen day. */
    private LocalDate monday() {
        return chosen.minusDays((chosen.getDayOfWeek().getValue() - weekStart().getValue() + 7) % 7);
    }

    private LocalDate gridStart() {
        LocalDate f = showing.atDay(1);
        return f.minusDays((f.getDayOfWeek().getValue() - weekStart().getValue() + 7) % 7);
    }

    @Override
    void refresh() {
        if (grid == null)
            return;
        LocalDate now = LocalDate.now();
        if (!now.equals(seenToday)) {
            if (chosen.equals(seenToday)) {
                chosen = now;
                showing = YearMonth.from(now);
            }
            seenToday = now;
        }
        allowed = getContext().checkSelfPermission(Manifest.permission.READ_CALENDAR)
                == PackageManager.PERMISSION_GRANTED;
        show();
        if (!allowed)
            return;
        if (choosing)
            showCalendars(); // an account may have been added meanwhile
        // One reading for the grid and for what comes after the chosen day.
        final boolean year = style == SideStyles.YEAR;
        final long from = year ? showing.atDay(1).withDayOfYear(1).toEpochDay()
                : Math.min(gridStart().toEpochDay(), monday().toEpochDay());
        final long to = year ? from + 366 : Math.max(gridStart().plusDays(42).toEpochDay(), chosen.toEpochDay() + 45);
        final int mine = ++request;
        StillBlur.run(() -> {
            List<Event> found = read(from, to);
            post(() -> {
                if (mine == request) {
                    events = found;
                    show();
                }
            });
        });
    }

    private List<Event> read(long from, long to) {
        List<Event> out = new ArrayList<>();
        java.util.Set<Long> off = new java.util.HashSet<>();
        java.util.Map<Long, Integer> tones = new java.util.HashMap<>();
        for (Source c : sources()) {
            tones.put(c.id, c.tone);
            if (!c.on)
                off.add(c.id);
        }
        read(CalendarContract.Instances.CONTENT_BY_DAY_URI, from, to, off, tones, out);
        // The calendars of a separate work profile, where the company allows it.
        if (Build.VERSION.SDK_INT >= 29 && host.prefs().getBoolean(KEY_WORK, true))
            read(CalendarContract.Instances.ENTERPRISE_CONTENT_BY_DAY_URI, from, to, null, null, out);
        out.sort((a, b) -> a.allDay != b.allDay ? (a.allDay ? -1 : 1) : Long.compare(a.begin, b.begin));
        return out;
    }

    /** @param off calendars left out; null reads the work profile */
    private void read(Uri from0, long from, long to, java.util.Set<Long> off, java.util.Map<Long, Integer> tones,
            List<Event> out) {
        Uri uri = from0.buildUpon()
                .appendPath(String.valueOf(from + JULIAN)).appendPath(String.valueOf(to + JULIAN)).build();
        String[] want = { CalendarContract.Instances.EVENT_ID, CalendarContract.Instances.TITLE,
                CalendarContract.Instances.BEGIN, CalendarContract.Instances.END,
                CalendarContract.Instances.ALL_DAY, CalendarContract.Instances.EVENT_LOCATION,
                CalendarContract.Instances.START_DAY, CalendarContract.Instances.END_DAY,
                CalendarContract.Instances.CALENDAR_ID };
        if (off == null)
            want = java.util.Arrays.copyOf(want, 8);
        try (Cursor c = getContext().getContentResolver().query(uri, want, null, null, null)) {
            while (c != null && c.moveToNext()) {
                if (off != null && off.contains(c.getLong(8)))
                    continue;
                Event e = new Event();
                e.work = off == null;
                e.id = c.getLong(0);
                e.title = c.getString(1);
                if (e.title == null || e.title.trim().isEmpty())
                    e.title = "No title";
                e.begin = c.getLong(2);
                e.end = c.getLong(3);
                e.allDay = c.getInt(4) == 1;
                e.place = c.getString(5);
                e.first = (int) (c.getInt(6) - JULIAN);
                e.last = (int) (c.getInt(7) - JULIAN);
                Integer tone = tones == null ? null : tones.get(c.getLong(8));
                e.tone = tone == null ? 3 : tone; // the work profile stays neutral
                out.add(e);
            }
        } catch (Exception ignored) {
        }
    }

    // ── Accounts ────────────────────────────────────────────────────────────

    private static final String KEY_ON = "side_calendar_on", KEY_OFF = "side_calendar_off",
            KEY_WORK = "side_calendar_work";

    private static final class Source {
        long id;
        String name, account, type;
        int tone;
        boolean on, synced;
    }

    /** Every calendar of every account of the phone. */
    private List<Source> sources() {
        List<Source> out = new ArrayList<>();
        int shown = 0;
        java.util.Set<String> on = host.prefs().getStringSet(KEY_ON, new java.util.HashSet<>()),
                off = host.prefs().getStringSet(KEY_OFF, new java.util.HashSet<>());
        String[] want = { CalendarContract.Calendars._ID, CalendarContract.Calendars.CALENDAR_DISPLAY_NAME,
                CalendarContract.Calendars.ACCOUNT_NAME, CalendarContract.Calendars.ACCOUNT_TYPE,
                CalendarContract.Calendars.VISIBLE,
                CalendarContract.Calendars.SYNC_EVENTS };
        try (Cursor c = getContext().getContentResolver().query(CalendarContract.Calendars.CONTENT_URI, want, null,
                null, CalendarContract.Calendars.ACCOUNT_NAME + ", " + CalendarContract.Calendars._ID)) {
            while (c != null && c.moveToNext()) {
                Source x = new Source();
                x.id = c.getLong(0);
                x.account = c.getString(2) == null ? "" : c.getString(2);
                x.name = c.getString(1) == null ? x.account : c.getString(1);
                x.type = c.getString(3) == null ? "" : c.getString(3);
                x.synced = c.getInt(5) == 1 || CalendarContract.ACCOUNT_TYPE_LOCAL.equals(x.type);
                // Until it is chosen here, a calendar follows the calendar app.
                String key = String.valueOf(x.id);
                x.on = on.contains(key) || !off.contains(key) && c.getInt(4) == 1;
                // Tones of the theme, the strongest for the calendars in use.
                x.tone = x.on ? shown++ : 4;
                out.add(x);
            }
        } catch (Exception ignored) {
        }
        return out;
    }

    private void choose(Source c, boolean want) {
        java.util.Set<String> on = new java.util.HashSet<>(
                host.prefs().getStringSet(KEY_ON, new java.util.HashSet<>())),
                off = new java.util.HashSet<>(host.prefs().getStringSet(KEY_OFF, new java.util.HashSet<>()));
        String key = String.valueOf(c.id);
        on.remove(key);
        off.remove(key);
        (want ? on : off).add(key);
        host.prefs().edit().putStringSet(KEY_ON, on).putStringSet(KEY_OFF, off).apply();
        if (want && !c.synced) {
            // The phone never downloaded its events: ask for them.
            if (getContext().checkSelfPermission(Manifest.permission.WRITE_CALENDAR)
                    != PackageManager.PERMISSION_GRANTED)
                host.permission(1210, Manifest.permission.WRITE_CALENDAR);
            else
                StillBlur.run(() -> {
                    try {
                        android.content.ContentValues v = new android.content.ContentValues();
                        v.put(CalendarContract.Calendars.SYNC_EVENTS, 1);
                        getContext().getContentResolver().update(ContentUris.withAppendedId(
                                CalendarContract.Calendars.CONTENT_URI, c.id), v, null, null);
                    } catch (Exception ignored) {
                    }
                });
        }
        refresh();
    }

    private void openSheet() {
        choosing = true;
        showCalendars();
        sheet.setVisibility(VISIBLE);
        sheet.setAlpha(0f);
        sheet.setTranslationY(dp(24));
        sheet.animate().alpha(1f).translationY(0f).setDuration(170).start();
    }

    private void closeSheet() {
        choosing = false;
        sheet.animate().alpha(0f).translationY(dp(24)).setDuration(140).withEndAction(() -> {
            if (!choosing)
                sheet.setVisibility(GONE);
        }).start();
    }

    private void showCalendars() {
        list.removeAllViews();
        String account = null;
        for (final Source c : sources()) {
            if (!c.account.equals(account)) {
                account = c.account;
                boolean local = CalendarContract.ACCOUNT_TYPE_LOCAL.equals(c.type);
                list.addView(single(strong(local ? "On this phone" : account, 14f, sub)),
                        lp(MATCH, WRAP, 0, dp(26), dp(22), dp(26), dp(4)));
            }
            list.addView(source(c.name, !c.synced && c.on ? "Not synced yet" : null, tone(c.tone), c.on,
                    () -> choose(c, !c.on)));
        }
        if (Build.VERSION.SDK_INT >= 29) {
            boolean on = host.prefs().getBoolean(KEY_WORK, true);
            list.addView(strong("Work profile", 14f, sub), lp(MATCH, WRAP, 0, dp(26), dp(22), dp(26), dp(4)));
            list.addView(source("Work profile calendars", "Shown if this phone has one and the company allows it",
                    tone(3), on, () -> {
                        host.prefs().edit().putBoolean(KEY_WORK, !on).apply();
                        refresh();
                    }));
        }
        TextView note = label("Missing an address? Add it to the phone, work addresses too, and turn on its "
                + "calendar sync. Its events then appear here.", 14f, sub);
        note.setLineSpacing(0, 1.2f);
        list.addView(note, lp(MATCH, WRAP, 0, dp(26), dp(26), dp(26), 0));
        list.addView(mainButton("Add an account", () -> host.open(new Intent(
                android.provider.Settings.ACTION_ADD_ACCOUNT).putExtra(android.provider.Settings.EXTRA_AUTHORITIES,
                        new String[] { CalendarContract.AUTHORITY }))),
                lp(WRAP, WRAP, 0, dp(26), dp(16), dp(26), dp(6)));
        list.addView(textButton("Account sync settings", () -> host.open(new Intent(
                android.provider.Settings.ACTION_SYNC_SETTINGS))), lp(WRAP, WRAP, 0, dp(16), 0, dp(26), dp(20)));
    }

    private View source(String name, String note, int color, boolean on, Runnable tap) {
        LinearLayout r = row();
        View mark = new View(getContext());
        android.graphics.drawable.GradientDrawable g = fill(on ? color : 0, 5);
        g.setStroke(dp(2), on ? color : faint);
        mark.setBackground(g);
        r.addView(mark, lp(dp(20), dp(20), 0, 0, 0, dp(16), 0));
        LinearLayout w = column();
        w.addView(single(label(name, 16f, on ? text : sub)));
        if (note != null)
            w.addView(label(note, 13f, sub), lp(MATCH, WRAP, 0, 0, dp(3), 0, 0));
        r.addView(w, lp(0, WRAP, 1f, 0, 0, dp(10), 0));
        r.addView(strong(on ? "On" : "Off", 14f, on ? link : sub));
        r.setPadding(dp(26), dp(8), dp(26), dp(8));
        r.setMinimumHeight(dp(54));
        r.setBackground(pressable(null, 0));
        r.setSelected(on);
        r.setOnClickListener(v -> tap.run());
        r.setLayoutParams(new LinearLayout.LayoutParams(MATCH, WRAP));
        return r;
    }

    private List<Event> on(LocalDate day) {
        List<Event> out = new ArrayList<>();
        long k = day.toEpochDay();
        for (Event e : events)
            if (e.first <= k && e.last >= k)
                out.add(e);
        return out;
    }

    // ── All looks ───────────────────────────────────────────────────────────

    private String drawn;

    private static String say(LocalDate day, String pattern) {
        return day.format(DateTimeFormatter.ofPattern(pattern, Locale.ENGLISH));
    }

    private void show() {
        LocalDate now = LocalDate.now();
        StringBuilder key = new StringBuilder().append(now).append(allowed).append(System.currentTimeMillis() / 60_000L);
        for (Event e : events)
            key.append('|').append(e.id).append(e.begin).append(e.end).append(e.tone).append(e.title)
                    .append(e.place);
        String data = key.toString();
        key.append(chosen).append(showing);
        if (key.toString().equals(drawn))
            return;
        drawn = key.toString();
        boolean home = chosen.equals(now);
        if (style == SideStyles.DAY) {
            headTitle.setText(say(chosen, "EEEE"));
            headNote.setText(say(chosen, "d MMMM") + (home ? "" : ", tap for today"));
            showStrip(now);
            showHours(now);
        } else if (style == SideStyles.DAYS) {
            LocalDate a = monday(), b = a.plusDays(6);
            long weeks = ChronoUnit.WEEKS.between(LocalDate.from(now).minusDays((now.getDayOfWeek().getValue()
                    - weekStart().getValue() + 7) % 7), a);
            headTitle.setText(weeks == 0 ? "This week" : weeks == 1 ? "Next week" : weeks == -1 ? "Last week"
                    : "Week " + chosen.get(WeekFields.of(Locale.getDefault()).weekOfWeekBasedYear()));
            headNote.setText((a.getMonth() == b.getMonth() ? String.valueOf(a.getDayOfMonth()) : say(a, "d MMMM")) + " to "
                    + say(b, "d MMMM") + (weeks == 0 ? "" : ", tap for today"));
            if (haze != null)
                haze.place(dayPlace(chosen));
            if (fan != null) {
                showStrip(now);
                fan.show(data);
            } else
                columns.show(data);
            showNext(now);
        } else if (style == SideStyles.YEAR) {
            headTitle.setText(say(chosen, "EEEE"));
            headNote.setText(say(chosen, "MMMM yyyy") + (home ? "" : ", tap for today"));
            numeral.show(chosen);
            year.show(now);
            agenda.removeAllViews();
            showAgenda(now);
        } else {
            home &= showing.equals(YearMonth.from(now));
            headTitle.setText(say(showing.atDay(1), "LLLL"));
            headNote.setText(home ? String.valueOf(showing.getYear()) : showing.getYear() + ", tap for today");
            grid.removeAllViews();
            showMonth(now);
            agenda.removeAllViews();
            showAgenda(now);
        }
        ((View) headTitle.getParent()).setContentDescription(headTitle.getText() + ", " + headNote.getText());
    }

    /** What stands in the place of the events until the phone lets them be read. */
    private void ask(LinearLayout into) {
        into.addView(strong("Your events go here", 20f, text));
        TextView b = label("Allow the calendar to see them.", 15f, sub);
        into.addView(b, lp(MATCH, WRAP, 0, 0, dp(6), 0, 0));
        into.addView(mainButton("Allow calendar", () -> host.permission(1209, Manifest.permission.READ_CALENDAR)),
                lp(WRAP, WRAP, 0, 0, dp(14), 0, 0));
    }

    private String says(LocalDate day) {
        int n = on(day).size();
        return say(day, "EEEE d MMMM") + (n == 0 ? "" : ", " + n + (n == 1 ? " event" : " events"));
    }

    private void openEvent(Event e) {
        if (e.work && Build.VERSION.SDK_INT >= 29) {
            try {
                CalendarContract.startViewCalendarEventInManagedProfile(getContext(), e.id, e.begin, e.end,
                        e.allDay, 0);
            } catch (Exception ignored) {
            }
            return;
        }
        host.open(new Intent(Intent.ACTION_VIEW,
                ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, e.id))
                        .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, e.begin)
                        .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, e.end));
    }

    /** The day in the calendar app. */
    private void openDay(LocalDate day) {
        Uri.Builder at = CalendarContract.CONTENT_URI.buildUpon().appendPath("time");
        ContentUris.appendId(at, day.atTime(12, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli());
        host.open(new Intent(Intent.ACTION_VIEW, at.build()));
    }

    private static String clock(long ms, Context c) {
        return android.text.format.DateFormat.getTimeFormat(c).format(new java.util.Date(ms));
    }

    private String when(Event e, LocalDate day) {
        if (e.allDay)
            return "All day";
        LocalDate starts = Instant.ofEpochMilli(e.begin).atZone(ZoneId.systemDefault()).toLocalDate();
        return starts.isBefore(day) ? "Earlier" : clock(e.begin, getContext());
    }

    private static boolean past(Event e) {
        return !e.allDay && e.end < System.currentTimeMillis();
    }

    /** Covers more than one day in one piece. */
    private static boolean spans(Event e) {
        return e.last > e.first && (e.allDay || e.end - e.begin >= 86_400_000L);
    }

    // ── Agenda: a thin line, a title and an hour ────────────────────────────

    private void showAgenda(LocalDate now) {
        if (!allowed) {
            ask(agenda);
            return;
        }
        boolean date = style == SideStyles.YEAR;
        List<Event> of = on(chosen);
        if (!date)
            agenda.addView(strong(name(chosen, now), 20f, text), lp(MATCH, WRAP, 0, 0, 0, 0, dp(4)));
        for (Event e : of)
            agenda.addView(entry(e, chosen));
        if (of.isEmpty())
            agenda.addView(label("Nothing planned", 15f, sub), lp(MATCH, WRAP, 0, 0, dp(date ? 0 : 4), 0, dp(6)));
        List<Event> next = new ArrayList<>();
        long after = chosen.toEpochDay();
        for (Event e : events)
            if (e.first > after && e.first < after + 60)
                next.add(e);
        next.sort((a, b) -> a.first != b.first ? Integer.compare(a.first, b.first)
                : a.allDay != b.allDay ? (a.allDay ? -1 : 1) : Long.compare(a.begin, b.begin));
        int day = -1, most = date || wide ? Math.max(1, (large ? date ? 5 : 6 : date ? 4 : 3) - of.size()) : 6;
        for (int i = 0; i < Math.min(most, next.size()); i++) {
            Event e = next.get(i);
            LocalDate at = LocalDate.ofEpochDay(e.first);
            if (e.first != day)
                agenda.addView(label(name(at, now), 14f, sub), lp(MATCH, WRAP, 0, 0, dp(14), 0, dp(2)));
            day = e.first;
            agenda.addView(entry(e, at));
        }
        if (!date && !wide)
            agenda.addView(textButton("Calendars", this::openSheet), lp(WRAP, WRAP, 0, -dp(10), dp(12), 0, 0));
    }

    private String name(LocalDate day, LocalDate now) {
        long far = ChronoUnit.DAYS.between(now, day);
        return far == 0 ? "Today" : far == 1 ? "Tomorrow" : far == -1 ? "Yesterday"
                : say(day, far > 0 && far < 7 ? "EEEE d" : "EEEE d MMMM");
    }

    private View entry(Event e, LocalDate day) {
        boolean past = past(e);
        LinearLayout r = row();
        View mark = new View(getContext());
        mark.setBackground(fill(alpha(tone(e.tone), past ? 0x59 : 0xFF), 2));
        r.addView(mark, lp(dp(3), dp(34), 0, 0, 0, dp(14), 0));
        LinearLayout what = column();
        what.addView(single(strong(e.title, 16.5f, past ? mix(sub, text, 0.35f) : text)));
        if (e.place != null && !e.place.trim().isEmpty())
            what.addView(single(label(e.place.trim(), 13f, sub)), lp(MATCH, WRAP, 0, 0, dp(3), 0, 0));
        r.addView(what, lp(0, WRAP, 1f, 0, 0, dp(12), 0));
        r.addView(label(when(e, day), 14f, sub));
        r.setMinimumHeight(dp(wide && !large ? 48 : 56));
        r.setBackground(pressable(null, 8));
        r.setOnClickListener(v -> openEvent(e));
        r.setLayoutParams(new LinearLayout.LayoutParams(MATCH, WRAP));
        return r;
    }

    // ── Month ───────────────────────────────────────────────────────────────

    private void showMonth(LocalDate now) {
        LinearLayout names = row();
        for (int i = 0; i < 7; i++) {
            TextView t = label(weekStart().plus(i).name().substring(0, 1), 12.5f, sub);
            t.setGravity(Gravity.CENTER);
            names.addView(t, lp(0, MATCH, 1f, 0, 0, 0, 0));
        }
        grid.addView(names, lp(MATCH, dp(wide && large ? 34 : 24), 0, 0, 0, 0, 0));
        LocalDate day = gridStart();
        int weeks = day.plusDays(35).isAfter(showing.atEndOfMonth()) ? 5 : 6;
        if (day.plusDays(28).isAfter(showing.atEndOfMonth()))
            weeks = 4;
        int height = Math.max(dp(48), Math.min(dp(large ? 76 : 63), Math.round((tall() * 0.40f - dp(40)) / weeks)));
        for (int w = 0; w < weeks; w++, day = day.plusDays(7))
            grid.addView(new Week(day, now), wide ? lp(MATCH, 0, 1f, 0, 0, 0, 0) : lp(MATCH, height, 0, 0, 0, 0, 0));
    }

    /** Seven days; an event over several days lies across them as one line. */
    private final class Week extends LinearLayout {
        private final int from;
        private final List<Event> bars = new ArrayList<>();
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

        Week(LocalDate first, LocalDate now) {
            super(SideCalendarPage.this.getContext());
            from = (int) first.toEpochDay();
            int busy = 0; // one line for a day, the rest are points
            for (Event e : events)
                if (spans(e) && e.first <= from + 6 && e.last >= from) {
                    int mask = 0;
                    for (int i = Math.max(0, e.first - from); i <= Math.min(6, e.last - from); i++)
                        mask |= 1 << i;
                    if ((busy & mask) == 0) {
                        busy |= mask;
                        bars.add(e);
                    }
                }
            for (int i = 0; i < 7; i++) {
                List<Event> of = on(first.plusDays(i));
                of.removeAll(bars);
                addView(new Day(first.plusDays(i), now, of, (busy >> i & 1) == 1), lp(0, MATCH, 1f, 0, 0, 0, 0));
            }
        }

        @Override
        protected void dispatchDraw(Canvas c) {
            super.dispatchDraw(c);
            float w = getWidth() / 7f, y = marksAt(getHeight()), t = 2.5f * d;
            for (Event e : bars) {
                int a = Math.max(0, e.first - from), b = Math.min(6, e.last - from);
                p.setColor(alpha(tone(e.tone), 0xA0));
                c.drawRoundRect(a * w + (e.first >= from ? w * 0.28f : -t), y - t,
                        (b + 1) * w - (e.last <= from + 6 ? w * 0.28f : -t), y + t, t, t, p);
            }
        }
    }

    private float round(int height) {
        return Math.min((large && wide ? 23 : 20) * d, height * 0.335f);
    }

    /** The height of the points below a number. */
    private float marksAt(int height) {
        float r = round(height);
        return (height - r * 2 - 9 * d) / 2f + r * 2 + 6.5f * d;
    }

    private final class Day extends View {
        private final LocalDate day;
        private final boolean isToday, isChosen, inside, low;
        private final int[] marks;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

        Day(LocalDate day, LocalDate now, List<Event> of, boolean low) {
            super(SideCalendarPage.this.getContext());
            this.day = day;
            this.low = low;
            isToday = day.equals(now);
            isChosen = day.equals(chosen);
            inside = YearMonth.from(day).equals(showing);
            marks = new int[Math.min(3, of.size())];
            for (int i = 0; i < marks.length; i++)
                marks[i] = tone(of.get(i).tone);
            p.setTextAlign(Paint.Align.CENTER);
            p.setTypeface(isToday || isChosen ? weight(700) : face);
            setContentDescription(says(day));
            setSelected(isChosen);
            setOnClickListener(v -> go(this.day));
        }

        @Override
        protected void onDraw(Canvas c) {
            float r = round(getHeight()), x = getWidth() / 2f, y = (getHeight() - r * 2 - 9 * d) / 2f + r,
                    k = Math.min(r, host.corner(24));
            int ink = isToday ? link : text;
            if (isChosen) {
                p.setColor(isToday ? accent : text);
                c.drawRoundRect(x - r, y - r, x + r, y + r, k, k, p);
                ink = isToday ? onAccent : bg;
            }
            p.setTextSize(Math.min((large && wide ? 20 : 17) * d, r * 1.05f));
            p.setColor(inside || isChosen ? ink : alpha(ink, 0x66));
            c.drawText(String.valueOf(day.getDayOfMonth()), x, y - (p.ascent() + p.descent()) / 2f, p);
            if (low)
                return;
            int n = marks.length;
            float my = marksAt(getHeight()), step = 8 * d;
            for (int i = 0; i < n; i++) {
                p.setColor(alpha(marks[i], inside ? 0xFF : 0x66));
                c.drawCircle(x + (i - (n - 1) / 2f) * step, my, 2.5f * d, p);
            }
        }
    }

    // ── The seven days in one line ──────────────────────────────────────────

    private void showStrip(LocalDate now) {
        strips.removeAllViews();
        LocalDate day = monday();
        for (int i = 0; i < 7; i++, day = day.plusDays(1)) {
            final LocalDate at = day;
            boolean is = day.equals(chosen), today = day.equals(now);
            int ink = is ? today ? onAccent : bg : today ? link : text;
            LinearLayout c = column();
            c.setGravity(Gravity.CENTER);
            c.addView(label(day.getDayOfWeek().name().substring(0, 1), 11.5f, alpha(ink, 0xB4)),
                    lp(WRAP, WRAP, 0, 0, 0, 0, 0));
            TextView n = label(String.valueOf(day.getDayOfMonth()), 17f, ink);
            if (is || today)
                n.setTypeface(weight(700));
            c.addView(n, lp(WRAP, WRAP, 0, 0, dp(3), 0, dp(3)));
            View mark = new View(getContext());
            if (!on(day).isEmpty())
                mark.setBackground(fill(is ? ink : accent, 2));
            c.addView(mark, lp(dp(4), dp(4), 0, 0, 0, 0, 0));
            c.setBackground(pressable(is ? fill(today ? accent : text, 21) : null, 21));
            FrameLayout cell = new FrameLayout(getContext());
            cell.addView(c, new LayoutParams(dp(42), dp(62), Gravity.CENTER));
            cell.setContentDescription(says(day));
            cell.setSelected(is);
            cell.setOnClickListener(v -> go(at));
            strips.addView(cell, lp(0, dp(62), 1f, 0, 0, 0, 0));
        }
    }

    /** A swipe on it is another week. */
    private final class Strip extends LinearLayout {
        private final Side hand = new Side(this, by -> move(by));

        Strip() {
            super(SideCalendarPage.this.getContext());
            setTag(R.id.tag_own_swipe, 3);
        }

        @Override
        public boolean onInterceptTouchEvent(MotionEvent e) {
            return hand.takes(e);
        }

        @SuppressLint("ClickableViewAccessibility")
        @Override
        public boolean onTouchEvent(MotionEvent e) {
            hand.takes(e);
            return true;
        }
    }

    interface Turn {
        void by(int step);
    }

    /** A drag to the side: follows the finger if it is asked to, then one step or none. */
    private static class Side {
        private final View on;
        private final Turn turn;
        private final int slop;
        private float x0, y0;
        private boolean held, given;
        private VelocityTracker speed;

        Side(View on, Turn turn) {
            this.on = on;
            this.turn = turn;
            slop = ViewConfiguration.get(on.getContext()).getScaledTouchSlop();
        }

        void drag(float dx) {
        }

        /** @param by 0 when it goes back to where it was */
        void end(int by) {
            if (by != 0)
                turn.by(by);
        }

        boolean takes(MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    x0 = e.getX();
                    y0 = e.getY();
                    held = given = false;
                    speed = VelocityTracker.obtain();
                    break;
                case MotionEvent.ACTION_MOVE:
                    if (given || speed == null)
                        return false;
                    float dx = e.getX() - x0, dy = e.getY() - y0;
                    if (!held && Math.abs(dy) > slop && Math.abs(dy) > Math.abs(dx))
                        given = true;
                    if (!held && !given && Math.abs(dx) > slop) {
                        held = true;
                        x0 += Math.signum(dx) * slop;
                        on.getParent().requestDisallowInterceptTouchEvent(true);
                    }
                    if (held)
                        drag(e.getX() - x0);
                    break;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    if (held) {
                        speed.computeCurrentVelocity(1000);
                        float v = speed.getXVelocity(), gone = e.getX() - x0,
                                dp = on.getResources().getDisplayMetrics().density;
                        int by = 0;
                        if (e.getActionMasked() == MotionEvent.ACTION_UP) {
                            if (Math.abs(v) > 260 * dp)
                                by = v < 0 ? 1 : -1;
                            else if (Math.abs(gone) > 64 * dp)
                                by = gone < 0 ? 1 : -1;
                            if (by != 0 && gone * by > 0)
                                by = 0; // thrown back
                        }
                        end(by);
                    }
                    if (speed != null)
                        speed.recycle();
                    speed = null;
                    boolean was = held;
                    held = false;
                    return was;
            }
            if (speed != null)
                speed.addMovement(e);
            return held;
        }
    }

    // ── Day ─────────────────────────────────────────────────────────────────

    private Track track;

    private void showHours(LocalDate now) {
        int y = scroll.getScrollY();
        grid.removeAllViews();
        agenda.removeAllViews();
        glasses.clear();
        track = null;
        List<Event> timed = new ArrayList<>();
        long from = chosen.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli(), to = chosen.plusDays(1)
                .atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli();
        LinearLayout whole = wide ? row() : column();
        whole.setClipChildren(false);
        whole.setClipToPadding(false);
        for (Event e : on(chosen)) {
            if (!e.allDay && (e.begin > from || e.end < to)) {
                timed.add(e);
                continue;
            }
            TextView t = single(strong(e.title, 15f, text));
            t.setGravity(Gravity.CENTER_VERTICAL);
            t.setPadding(dp(18), 0, dp(18), 0);
            glass(t, 0.6f, 18, true);
            t.setElevation(4 * d);
            t.setContentDescription(e.title + ", all day");
            t.setOnClickListener(v -> openEvent(e));
            whole.addView(t, wide ? lp(0, dp(40), 1f, whole.getChildCount() == 0 ? 0 : dp(10), 0, 0, 0)
                    : lp(MATCH, dp(40), 0, 0, whole.getChildCount() == 0 ? 0 : dp(8), 0, 0));
        }
        if (whole.getChildCount() > 0)
            grid.addView(whole, wide ? lp(MATCH, WRAP, 0, 0, dp(16), 0, 0)
                    : lp(MATCH, WRAP, 0, side(20) + dp(72), dp(10), side(20), dp(2)));
        if (!allowed) {
            LinearLayout c = glass(column(), 0.66f, 22, false);
            c.setPadding(dp(20), dp(18), dp(20), dp(18));
            ask(c);
            grid.addView(c, lp(wide ? dp(340) : MATCH, WRAP, 0, wide ? 0 : side(20), dp(18), wide ? 0 : side(20), 0));
            return;
        }
        track = new Track(timed, from, chosen.equals(now));
        grid.addView(track, lp(MATCH, WRAP, 1f, 0, 0, 0, 0));
        scroll.post(() -> scroll.scrollTo(0, y));
    }

    /** The hours along a line, downwards or across, with the events as sheets of glass beside it. */
    private final class Track extends ViewGroup {
        private final List<Event> of;
        private final int[][] at; // from, to (minutes), lane, lanes
        private final int now, lo, hi;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private RadialGradient glow;
        private boolean covered; // an event lies where the hour of now would stand
        private int lanes = 1;

        Track(List<Event> of, long from, boolean today) {
            super(SideCalendarPage.this.getContext());
            this.of = of;
            setWillNotDraw(false);
            setClipChildren(false);
            now = today ? LocalTime.now().toSecondOfDay() / 60 : -1;
            at = new int[of.size()][];
            int a0 = now >= 0 ? Math.min(9, Math.max(0, now / 60)) : 9, b0 = now >= 0 ? Math.max(22, now / 60 + 1) : 22;
            for (int i = 0; i < at.length; i++) {
                Event e = of.get(i);
                int a = (int) Math.max(0, (e.begin - from) / 60_000L);
                int b = (int) Math.min(24 * 60, (e.end - from) / 60_000L);
                at[i] = new int[] { a, Math.max(a + 1, b), 0, 1 };
                a0 = Math.min(a0, a / 60);
                b0 = Math.max(b0, Math.min(24, (b + 59) / 60));
            }
            lo = a0;
            hi = b0;
            for (Event e : of) {
                boolean past = past(e);
                LinearLayout c = column();
                c.addView(single(strong(e.title, wide && !large ? 15f : 16.5f, past ? mix(sub, text, 0.6f) : text)));
                String place = e.place == null ? "" : e.place.trim();
                c.addView(single(label(when(e, chosen) + (place.isEmpty() ? "" : ", " + place), 13f,
                        past ? mix(sub, text, 0.3f) : mix(sub, text, 0.45f))), lp(MATCH, WRAP, 0, 0, dp(2), 0, 0));
                glass(c, past ? 0.56f : 0.62f, 18, true);
                c.setContentDescription(e.title + ", " + when(e, chosen) + (place.isEmpty() ? "" : ", " + place));
                c.setOnClickListener(v -> openEvent(e));
                addView(c);
            }
        }

        private float start() {
            return wide ? 0f : 14 * d;
        }

        private float along(int minute) {
            float whole = wide ? getMeasuredWidth() : getMeasuredHeight() - 28 * d;
            return start() + (minute - lo * 60) * whole / ((hi - lo) * 60f);
        }

        /** Where the line lies: from the left edge, or from the top. */
        private float line() {
            return wide ? (large ? 64 : 42) * d : side(20) + 51 * d;
        }

        private float least() {
            return wide ? (large ? 172 : 136) * d : 54 * d;
        }

        /** Length of a sheet on the display: short events stay readable. */
        private float length(int i) {
            return Math.max(least(), along(at[i][1]) - along(at[i][0]) - 5 * d);
        }

        private float head(int i) {
            float a = along(at[i][0]);
            return Math.max(0, Math.min(a, (wide ? getMeasuredWidth() : getMeasuredHeight()) - length(i)));
        }

        /** Sheets that would touch each other stand side by side. */
        private void share() {
            lanes = 1;
            for (int i = 0, end; i < at.length; i = end) {
                float until = head(i) + length(i);
                List<Float> cols = new ArrayList<>();
                for (end = i; end < at.length && (end == i || head(end) < until); end++) {
                    int c = 0;
                    while (c < cols.size() && cols.get(c) + 4 * d > head(end))
                        c++;
                    float to = head(end) + length(end);
                    if (c == cols.size())
                        cols.add(to);
                    else
                        cols.set(c, to);
                    at[end][2] = c;
                    until = Math.max(until, to);
                }
                for (int k = i; k < end; k++)
                    at[k][3] = cols.size();
                lanes = Math.max(lanes, cols.size());
            }
        }

        private float sheets() {
            return line() + (wide ? (large ? 54 : 34) : 21) * d;
        }

        private float thick() { // of a lane, across the line
            float room = getMeasuredHeight() - sheets() - 10 * d;
            return Math.max(54 * d, Math.min((large ? 92 : 64) * d, (room + 12 * d) / lanes - 12 * d));
        }

        @Override
        protected void onMeasure(int ws, int hs) {
            int w = MeasureSpec.getSize(ws), want;
            if (wide) {
                setMeasuredDimension(w, 0);
                share();
                want = Math.round(sheets() + lanes * 66 * d);
            } else
                want = Math.round((hi - lo) * 44 * d + 28 * d);
            setMeasuredDimension(w, MeasureSpec.getMode(hs) == MeasureSpec.EXACTLY ? MeasureSpec.getSize(hs) : want);
            share();
            for (int i = 0; i < at.length; i++) {
                float a = length(i), b = wide ? thick() : (w - sheets() - side(20) + 8 * d) / at[i][3] - 8 * d;
                boolean low = (wide ? b : a) < 64 * d;
                getChildAt(i).setPadding(dp(18), dp(low ? 7 : 13), dp(12), 0);
                getChildAt(i).measure(MeasureSpec.makeMeasureSpec(Math.round(wide ? a : b), MeasureSpec.EXACTLY),
                        MeasureSpec.makeMeasureSpec(Math.round(wide ? b : a), MeasureSpec.EXACTLY));
            }
        }

        @Override
        protected void onLayout(boolean changed, int l, int t, int r, int b) {
            covered = false;
            for (int i = 0; i < at.length; i++) {
                View v = getChildAt(i);
                float a = head(i), s = sheets() + at[i][2] * (wide ? thick() + 12 * d : v.getMeasuredWidth() + 8 * d);
                int x = Math.round(wide ? a : s), y = Math.round(wide ? s : a);
                v.layout(x, y, x + v.getMeasuredWidth(), y + v.getMeasuredHeight());
                if (now >= 0 && at[i][2] == 0 && a - (wide ? 26 : 12) * d < along(now)
                        && a + length(i) + (wide ? 26 : 12) * d > along(now))
                    covered = true;
            }
        }

        /** The ink that can be read on the landscape at a place of this view. */
        private int ink(float x, float y) {
            if (scene == null)
                return text;
            android.graphics.Bitmap f = scene.frost();
            if (f == null || getHeight() == 0)
                return text;
            float[] me = new float[2];
            CalendarArt.spot(this, SideCalendarPage.this, me);
            android.graphics.Matrix m = new android.graphics.Matrix(), back = new android.graphics.Matrix();
            if (!scene.frostMatrix(m) || !m.invert(back))
                return text;
            float[] pt = { me[0] + x, me[1] + y };
            float strong = shade.at(pt[1] / Math.max(1, scene.getHeight()));
            back.mapPoints(pt);
            int c = f.getPixel(Math.max(0, Math.min(f.getWidth() - 1, (int) pt[0])),
                    Math.max(0, Math.min(f.getHeight() - 1, (int) pt[1])));
            c = mix(c, bg, strong);
            if (contrast(text, c) >= 2.8f)
                return text;
            int light = luminance(text) > luminance(bg) ? text : bg, dark = light == text ? bg : text;
            return contrast(light, c) >= contrast(dark, c) ? light : dark;
        }

        private String hour(int h) {
            h %= 24;
            if (android.text.format.DateFormat.is24HourFormat(getContext()))
                return h + ":00";
            return (h % 12 == 0 ? 12 : h % 12) + (h < 12 ? " AM" : " PM");
        }

        private void word(Canvas c, String s, float x, float y, Paint.Align align, int color) {
            p.setTextAlign(align);
            p.setColor(color);
            c.drawText(s, x, y - (p.ascent() + p.descent()) / 2f, p);
        }

        @Override
        protected void onDraw(Canvas c) {
            float l = line(), a = along(lo * 60), b = along(hi * 60), n = now < 0 ? a : along(now), t = d;
            // The line, in short pieces so that it can be seen on every part of the landscape.
            for (int i = 0; i < 24; i++) {
                float s = a + (b - a) * i / 24f, e = a + (b - a) * (i + 1) / 24f;
                p.setColor(alpha(ink(wide ? s : l, wide ? l : s), 0x70));
                if (wide)
                    c.drawRect(s, l - t, e, l + t, p);
                else
                    c.drawRect(l - t, s, l + t, e, p);
            }
            if (now >= 0) {
                p.setColor(accent);
                if (wide)
                    c.drawRect(a, l - t, n, l + t, p);
                else
                    c.drawRect(l - t, a, l + t, n, p);
            }
            float each = (b - a) / (hi - lo);
            int step = each >= 74 * d ? 1 : each >= 58 * d ? 2 : 3;
            p.setTypeface(face);
            p.setTextSize(13 * d);
            for (int h = lo; h <= hi; h++) {
                float s = along(h * 60);
                boolean named = h % step == 0;
                if (wide) {
                    p.setColor(alpha(ink(s, l), 0x90));
                    float x = Math.max(t, Math.min(getWidth() - t, s));
                    c.drawRect(x - t * 0.75f, l - (named ? 9 : 5) * d, x + t * 0.75f, l, p);
                }
                if (!named || now >= 0 && covered && Math.abs(s - n) < (wide ? 44 : 15) * d)
                    continue; // the hour of now stands there
                if (wide) {
                    boolean first = s < 18 * d, last = s > getWidth() - 18 * d;
                    word(c, hour(h), first ? 0 : last ? getWidth() : s, l - 21 * d,
                            first ? Paint.Align.LEFT : last ? Paint.Align.RIGHT : Paint.Align.CENTER, ink(s, l - 21 * d));
                } else
                    word(c, hour(h), l - 13 * d, s, Paint.Align.RIGHT, ink(l - 30 * d, s));
            }
            for (int i = 0; i < at.length; i++) {
                float s = along(at[i][0]);
                if (wide) { // a stem from the hour to its sheet
                    s = Math.max(t, Math.min(getWidth() - 20 * d, s));
                    p.setColor(alpha(ink(s, l + 14 * d), 0x70));
                    c.drawRect(s, l, s + 1.5f * d, getChildAt(i).getTop() + 20 * d, p);
                } else {
                    p.setColor(ink(l, s));
                    c.drawCircle(l, Math.min(s + 14 * d, getHeight() - 6 * d), 4 * d, p);
                }
            }
            if (now < 0)
                return;
            float x = wide ? n : l, y = wide ? l : n;
            if (glow == null)
                glow = new RadialGradient(0, 0, 24 * d, new int[] { alpha(accent, 0x66), alpha(accent, 0x4D), alpha(accent, 0) },
                        new float[] { 0f, 0.3f, 1f }, Shader.TileMode.CLAMP);
            c.save();
            c.translate(x, y);
            p.setColor(0xFF000000);
            p.setShader(glow);
            c.drawCircle(0, 0, 24 * d, p);
            p.setShader(null);
            c.restore();
            p.setColor(accent);
            c.drawCircle(x, y, 7.5f * d, p);
            p.setTypeface(weight(700));
            p.setTextSize(15 * d);
            String s = new java.text.SimpleDateFormat(android.text.format.DateFormat.is24HourFormat(getContext())
                    ? "H:mm" : "h:mm", Locale.ENGLISH).format(new java.util.Date());
            if (wide) {
                float half = p.measureText(s) / 2f, at = Math.max(half, Math.min(getWidth() - half, x));
                word(c, s, at, covered ? l - 21 * d : l + 24 * d, Paint.Align.CENTER, ink(at, covered ? l - 21 * d : l + 24 * d));
            } else if (covered) {
                p.setTextSize(14 * d);
                word(c, s, l - 13 * d, y, Paint.Align.RIGHT, ink(l - 30 * d, y));
            } else
                word(c, s, sheets() + 8 * d, y, Paint.Align.LEFT, ink(sheets() + 24 * d, y));
        }
    }

    // ── Week ────────────────────────────────────────────────────────────────

    private int dayPlace(LocalDate day) {
        return DAYS[day.getDayOfWeek().getValue() - 1];
    }

    /** One line below the cards: what comes next, or the way to let the events be read. */
    private void showNext(LocalDate now) {
        agenda.removeAllViews();
        if (!allowed) {
            agenda.addView(mainButton("Allow calendar", () -> host.permission(1209, Manifest.permission.READ_CALENDAR)),
                    lp(WRAP, WRAP, 0, 0, dp(12), 0, dp(4)));
            return;
        }
        if (wide)
            return;
        Event next = null;
        long ms = System.currentTimeMillis();
        for (Event e : events)
            if (!e.allDay && e.begin > ms && (next == null || e.begin < next.begin))
                next = e;
        TextView t = single(label("", 14f, sub));
        t.setGravity(Gravity.CENTER);
        if (next != null) {
            final Event e = next;
            LocalDate day = LocalDate.ofEpochDay(e.first);
            t.setText("Up next: " + e.title + ", " + (day.equals(now) ? "" : say(day, ChronoUnit.DAYS.between(now, day) < 7
                    ? "EEE " : "d MMM ")) + clock(e.begin, getContext()));
            t.setOnClickListener(v -> openEvent(e));
        }
        agenda.addView(t, lp(MATCH, dp(44), 0, 0, 0, 0, 0));
    }

    /** One day as a card: its landscape, a large number and what is planned. */
    private final class Leaf extends FrameLayout {
        final LocalDate day;
        final CalendarArt.Still still;
        private final TextView number;
        private LinearLayout words;
        private View over;
        private LandscapeView live;
        private int w, h;

        Leaf(LocalDate day) {
            super(SideCalendarPage.this.getContext());
            this.day = day;
            still = new CalendarArt.Still(getContext(), look, dayPlace(day), false);
            still.own = surface.raw;
            addView(still, new LayoutParams(MATCH, MATCH));
            number = strong(String.valueOf(day.getDayOfMonth()), 40f, Color.WHITE);
            number.setLetterSpacing(-0.03f);
            number.setShadowLayer(12 * d, 0, 2 * d, 0x66000000);
            number.setPadding(dp(16), dp(12), dp(20), dp(16)); // room for the shadow
            addView(number, new LayoutParams(WRAP, WRAP));
            final float r = host.corner(26);
            setOutlineProvider(new android.view.ViewOutlineProvider() {
                @Override
                public void getOutline(View v, android.graphics.Outline o) {
                    o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), r);
                }
            });
            setClipToOutline(true);
            setElevation(9 * d);
            setContentDescription(says(day));
        }

        /** The size its writing is laid out for; the card itself may still be on its way there. */
        void fill(int w, int h, boolean open, float numberSp) {
            this.w = w;
            this.h = h;
            boolean small = wide && !large;
            int pad = dp(open ? (small ? 16 : 22) : small ? 12 : 16);
            number.setTextSize(TypedValue.COMPLEX_UNIT_SP, numberSp);
            LayoutParams n = (LayoutParams) number.getLayoutParams();
            n.leftMargin = pad - dp(16);
            n.topMargin = dp(small ? 6 : 12) - dp(12);
            number.setLayoutParams(n);
            if (words != null)
                removeView(words);
            words = column();
            List<Event> of = on(day);
            words.addView(single(strong(say(day, open ? "EEEE" : "EEE"), open ? (small ? 17f : 21f) : small ? 14f : 16f,
                    day.equals(LocalDate.now()) ? link : text)), lp(MATCH, WRAP, 0, 0, 0, 0, dp(small ? 4 : 8)));
            int line = dp(small ? 30 : 40), top;
            if (open) {
                int most = Math.max(1, (int) ((h * (small ? 0.50f : 0.52f) - dp(small ? 24 : 40)) / line));
                int n0 = of.size() > most ? most - 1 : of.size();
                for (int i = 0; i < n0; i++) {
                    Event e = of.get(i);
                    boolean past = past(e);
                    words.addView(rule());
                    LinearLayout r = row();
                    r.addView(single(label(e.title, 15f, past ? sub : text)), lp(0, WRAP, 1f, 0, 0, dp(8), 0));
                    r.addView(label(when(e, day), 13.5f, sub));
                    r.setBackground(pressable(null, 0));
                    r.setOnClickListener(v -> openEvent(e));
                    words.addView(r, lp(MATCH, line, 0, 0, 0, 0, 0));
                }
                if (of.size() > n0) {
                    words.addView(rule());
                    TextView t = label((of.size() - n0) + " more", 14f, link);
                    t.setGravity(Gravity.CENTER_VERTICAL);
                    words.addView(t, lp(MATCH, line, 0, 0, 0, 0, 0));
                }
                if (of.isEmpty() && allowed) {
                    words.addView(rule());
                    TextView t = label("Nothing planned", 15f, sub);
                    t.setGravity(Gravity.CENTER_VERTICAL);
                    words.addView(t, lp(MATCH, line, 0, 0, 0, 0, 0));
                }
                int rows = Math.max(1, Math.min(most, of.size()));
                top = Math.min(Math.round(h * 0.66f), h - rows * (line + 1) - dp(small ? 40 : 58));
            } else {
                int each = dp(small ? 33 : 58), most = Math.max(1, (int) (h * 0.32f / each));
                for (int i = 0; i < Math.min(of.size(), of.size() > most ? Math.max(1, most - 1) : most); i++) {
                    TextView t = label(of.get(i).title, small ? 11.5f : 13.5f, text);
                    t.setMaxLines(2);
                    t.setEllipsize(android.text.TextUtils.TruncateAt.END);
                    words.addView(t);
                    if (!small)
                        words.addView(label(when(of.get(i), day), 12.5f, sub), lp(WRAP, WRAP, 0, 0, dp(2), 0, 0));
                    ((LinearLayout.LayoutParams) words.getChildAt(words.getChildCount() - 1).getLayoutParams())
                            .bottomMargin = dp(small ? 4 : 10);
                }
                if (of.size() > most)
                    words.addView(label((of.size() - Math.max(1, most - 1)) + " more", small ? 11.5f : 12.5f, link));
                top = Math.round(h * (small ? 0.54f : 0.62f));
            }
            LayoutParams p = new LayoutParams(w - pad * 2, WRAP);
            p.leftMargin = pad;
            p.topMargin = Math.max(dp(small ? 56 : 90), top);
            // The landscape goes out where the writing begins.
            float from = p.topMargin / (float) h;
            if (over != null)
                removeView(over);
            over = new CalendarArt.Shade(getContext(), pure(), false, 0f, 0f, Math.max(0.05f, from - 0.30f), 0f,
                    from + 0.04f, 0.88f, 1f, 0.97f);
            addView(over, indexOfChild(number), new LayoutParams(MATCH, MATCH));
            addView(words, p);
        }

        /** The day in front moves; the others are still pictures. */
        void live(boolean on) {
            if (on && live == null && w > 0 && still.own == null) {
                live = landscape(dayPlace(day));
                live.setBackground(null);
                addView(live, 1, new LayoutParams(MATCH, MATCH));
            }
            if (live != null)
                live.move(on);
        }

        void rest() {
            if (live != null)
                removeView(live);
            live = null;
        }
    }

    /** A card with its reflection in the floor. */
    private final class Mirror extends FrameLayout {
        final Leaf leaf;
        private final Paint fade = new Paint();
        private final int high;

        Mirror(Leaf leaf, int w, int h, int under) {
            super(leaf.getContext());
            this.leaf = leaf;
            high = h;
            setClipChildren(false);
            addView(leaf, new LayoutParams(w, h));
            fade.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_IN));
            fade.setShader(new LinearGradient(0, h + 7 * d, 0, h + 7 * d + under, 0x4D000000, 0, Shader.TileMode.CLAMP));
        }

        @Override
        protected void dispatchDraw(Canvas c) {
            super.dispatchDraw(c);
            float gap = 7 * d;
            int all = c.saveLayer(0, high + gap, getWidth(), getHeight(), null);
            c.save();
            c.scale(1f, -1f, 0f, high + gap / 2f);
            drawChild(c, leaf, getDrawingTime());
            c.restore();
            c.drawRect(0, high + gap, getWidth(), getHeight(), fade);
            c.restoreToCount(all);
        }
    }

    /** The days one behind the other, turned towards the one in front. One swipe, one day. */
    private final class Fan extends ViewGroup {
        private final java.util.TreeMap<LocalDate, Mirror> cards = new java.util.TreeMap<>();
        private LocalDate middle = chosen;
        private String data = "";
        private float at = 0f; // how far the row has moved, in cards
        private int cardW, cardH, under;
        private boolean on = false;
        private SoftClock runs;
        private final Side hand;

        Fan() {
            super(SideCalendarPage.this.getContext());
            setClipChildren(false);
            setTag(R.id.tag_own_swipe, 3);
            setChildrenDrawingOrderEnabled(true);
            hand = new Side(this, null) {
                @Override
                void drag(float dx) {
                    if (runs != null)
                        runs.cancel();
                    on(false);
                    at = Math.max(-1f, Math.min(1f, -dx / (cardW * 0.8f)));
                    arrange();
                }

                @Override
                void end(int by) {
                    glide(by);
                }
            };
        }

        private void on(boolean now) {
            LandscapeView.holdUntil = now ? 0L : android.os.SystemClock.uptimeMillis() + 400L;
        }

        private void glide(int by) {
            final float from = at;
            runs = new SoftClock(getContext(), 170f + 170f * Math.abs(by - from), t -> {
                float e = 1f - (1f - t) * (1f - t) * (1f - t);
                on(false);
                at = from + (by - from) * e;
                arrange();
                if (t >= 1f) {
                    on(true);
                    if (by != 0) {
                        LocalDate to = middle.plusDays(by);
                        middle = to;
                        at = 0f;
                        boolean week = !SideCalendarPage.this.monday().equals(mondayOf(to));
                        chosen = to;
                        showing = YearMonth.from(to);
                        refresh();
                        if (week)
                            slideOne(strips, by);
                    }
                }
            });
            runs.start();
        }

        void live(boolean on) {
            this.on = on;
            for (java.util.Map.Entry<LocalDate, Mirror> e : cards.entrySet())
                if (e.getKey().equals(middle))
                    e.getValue().leaf.live(on);
                else
                    e.getValue().leaf.rest();
        }

        /** New events or another day in the middle. */
        void show(String data) {
            if (!data.equals(this.data)) {
                this.data = data;
                for (Mirror m : cards.values())
                    if (cardW > 0)
                        m.leaf.fill(cardW, cardH, true, 76f);
            }
            if (!chosen.equals(middle)) {
                long far = ChronoUnit.DAYS.between(middle, chosen);
                if (Math.abs(far) == 1 && cardW > 0) {
                    fillCards();
                    glide((int) far);
                    return;
                }
                middle = chosen;
                at = 0f;
                setAlpha(0.2f);
                animate().alpha(1f).setDuration(220).start();
            }
            fillCards();
        }

        private void fillCards() {
            if (cardW == 0)
                return;
            int n = getWidth() > cardW * 2.4f ? 3 : 2;
            for (java.util.Iterator<LocalDate> i = cards.keySet().iterator(); i.hasNext();) {
                LocalDate k = i.next();
                if (Math.abs(ChronoUnit.DAYS.between(middle, k)) > n) {
                    removeView(cards.get(k));
                    i.remove();
                }
            }
            for (int i : new int[] { 0, 1, -1, 2, -2, 3, -3 }) {
                LocalDate day = middle.plusDays(i);
                if (Math.abs(i) > n || cards.containsKey(day))
                    continue;
                Leaf l = new Leaf(day);
                l.fill(cardW, cardH, true, 76f);
                l.setOnClickListener(v -> {
                    if (day.equals(middle))
                        openDay(day);
                    else
                        go(day);
                });
                Mirror m = new Mirror(l, cardW, cardH, under);
                m.setCameraDistance(3600 * d);
                cards.put(day, m);
                addView(m);
            }
            live(on);
            arrange();
        }

        private void arrange() {
            for (java.util.Map.Entry<LocalDate, Mirror> e : cards.entrySet()) {
                float u = ChronoUnit.DAYS.between(middle, e.getKey()) - at, a = Math.abs(u), s = Math.signum(u);
                Mirror m = e.getValue();
                float one = Math.min(1f, a), more = Math.max(0f, a - 1f);
                m.setPivotX(cardW / 2f);
                m.setPivotY(cardH / 2f);
                m.setTranslationX(s * cardW * (0.66f * one + 0.30f * more));
                m.setRotationY(-s * (36f * one + 4f * Math.min(1f, more)));
                float k = 1f - 0.16f * one - 0.13f * more;
                m.setScaleX(k);
                m.setScaleY(k);
                m.setAlpha(a <= 1f ? 1f : Math.max(0f, 1f - 0.42f * more));
                m.setLayerType(a > 0.02f ? LAYER_TYPE_HARDWARE : LAYER_TYPE_NONE, null);
                m.leaf.setImportantForAccessibility(a < 0.5f ? IMPORTANT_FOR_ACCESSIBILITY_AUTO
                        : IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
            }
            invalidate();
        }

        @Override
        protected int getChildDrawingOrder(int count, int i) {
            Integer[] o = new Integer[count];
            for (int k = 0; k < count; k++)
                o[k] = k;
            java.util.Arrays.sort(o, (a, b) -> Float.compare(far(b), far(a)));
            return o[i];
        }

        private float far(int child) {
            return Math.abs(ChronoUnit.DAYS.between(middle, ((Mirror) getChildAt(child)).leaf.day) - at);
        }

        @Override
        protected void onMeasure(int ws, int hs) {
            int w = MeasureSpec.getSize(ws), h = MeasureSpec.getSize(hs);
            setMeasuredDimension(w, h);
            for (int i = 0; i < getChildCount(); i++)
                getChildAt(i).measure(MeasureSpec.makeMeasureSpec(cardW, MeasureSpec.EXACTLY),
                        MeasureSpec.makeMeasureSpec(cardH + under, MeasureSpec.EXACTLY));
        }

        @Override
        protected void onSizeChanged(int w, int h, int ow, int oh) {
            int high = Math.round(h * 0.80f), broad = Math.round(Math.min(w * 0.66f, high * 0.64f));
            high = Math.min(high, Math.round(broad * 1.72f));
            if (high == cardH && broad == cardW)
                return;
            cardW = broad;
            cardH = high;
            under = Math.max(dp(20), Math.min(h - high, Math.round(high * 0.24f)));
            cards.clear();
            removeAllViews();
            post(this::fillCards);
        }

        @Override
        protected void onLayout(boolean changed, int l, int t, int r, int b) {
            int x = (r - l - cardW) / 2, y = Math.max(0, (b - t - cardH - under) / 2);
            for (int i = 0; i < getChildCount(); i++)
                getChildAt(i).layout(x, y, x + cardW, y + cardH + under);
        }

        @Override
        public boolean onInterceptTouchEvent(MotionEvent e) {
            return hand.takes(e);
        }

        @SuppressLint("ClickableViewAccessibility")
        @Override
        public boolean onTouchEvent(MotionEvent e) {
            hand.takes(e);
            return true;
        }
    }

    /** The seven days beside each other; the chosen one is open. */
    private final class Columns extends ViewGroup {
        private final Leaf[] leaves = new Leaf[7];
        private LocalDate first;
        private int open = -1, before = -1;
        private float t = 1f;
        private String data = "";
        private boolean on = false;

        Columns() {
            super(SideCalendarPage.this.getContext());
            setClipChildren(false);
        }

        private int gap() {
            return dp(large ? 12 : 8);
        }

        private float openW() {
            float share = large ? 2.9f : 3.1f;
            return (getWidth() - 6 * gap()) * share / (share + 6f);
        }

        private float slimW() {
            return (getWidth() - 6 * gap() - openW()) / 6f;
        }

        void live(boolean on) {
            this.on = on;
            for (int i = 0; i < 7; i++)
                if (leaves[i] != null && i == open && t >= 1f)
                    leaves[i].live(on);
                else if (leaves[i] != null && i != open)
                    leaves[i].rest();
        }

        private void write(int i) {
            leaves[i].fill(Math.round(i == open ? openW() : slimW()), getHeight(), i == open,
                    i == open ? (large ? 84f : 52f) : large ? 38f : 27f);
        }

        void show(String data) {
            if (getWidth() == 0)
                return;
            LocalDate a = monday();
            int now = (int) ChronoUnit.DAYS.between(a, chosen);
            boolean fresh = !a.equals(first) || leaves[0] == null, news = fresh || !data.equals(this.data);
            this.data = data;
            first = a;
            int was = open;
            open = now;
            if (fresh) {
                removeAllViews();
                for (int k = 0; k < 7; k++) {
                    final LocalDate day = a.plusDays(k);
                    leaves[k] = new Leaf(day);
                    leaves[k].still.wantW = Math.round(openW());
                    leaves[k].still.wantH = getHeight();
                    leaves[k].setOnClickListener(v -> {
                        if (day.equals(chosen))
                            openDay(day);
                        else
                            go(day);
                    });
                    addView(leaves[k]);
                }
            }
            for (int i = 0; i < 7; i++)
                if (news || i == open || i == was)
                    write(i);
            if (fresh || was == open) {
                t = 1f;
                requestLayout();
                live(on);
                return;
            }
            before = was;
            leaves[was].rest();
            new SoftClock(getContext(), 300f, x -> {
                t = 1f - (1f - x) * (1f - x) * (1f - x);
                for (int i : new int[] { before, open }) {
                    leaves[i].words.setAlpha(t);
                    leaves[i].number.setAlpha(t);
                }
                requestLayout();
                if (x >= 1f)
                    live(on);
            }).start();
        }

        @Override
        protected void onSizeChanged(int w, int h, int ow, int oh) {
            leaves[0] = null;
            first = null;
            post(() -> show(data));
        }

        private float widthOf(int i) {
            float o = openW(), s = slimW();
            return i == open ? s + (o - s) * t : i == before && t < 1f ? o + (s - o) * t : s;
        }

        @Override
        protected void onMeasure(int ws, int hs) {
            setMeasuredDimension(MeasureSpec.getSize(ws), MeasureSpec.getSize(hs));
        }

        @Override
        protected void onLayout(boolean changed, int l, int top, int r, int b) {
            float x = 0;
            for (int i = 0; i < getChildCount(); i++) {
                float w = widthOf(i);
                int a = Math.round(x), z = Math.round(x + w);
                View v = getChildAt(i);
                v.measure(MeasureSpec.makeMeasureSpec(z - a, MeasureSpec.EXACTLY),
                        MeasureSpec.makeMeasureSpec(b - top, MeasureSpec.EXACTLY));
                v.layout(a, 0, z, b - top);
                x += w + gap();
            }
        }
    }

    private LocalDate mondayOf(LocalDate day) {
        return day.minusDays((day.getDayOfWeek().getValue() - weekStart().getValue() + 7) % 7);
    }

    // ── Date ────────────────────────────────────────────────────────────────

    /** The number of the day as a window on a landscape. A swipe on it is the next day. */
    private final class Numeral extends FrameLayout {
        private final LandscapeView window; // null with the person's own picture
        private LocalDate day = chosen;
        private float dx = 0f;
        private final Path a = new Path(), b = new Path(), all = new Path();
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF box = new RectF();
        private SoftClock runs;
        private final Side hand;

        Numeral() {
            super(SideCalendarPage.this.getContext());
            setTag(R.id.tag_own_swipe, 3);
            if (surface.raw != null) {
                window = null;
                CalendarArt.Still mine = new CalendarArt.Still(getContext(), look, 0, false);
                mine.own = surface.raw;
                addView(mine, new LayoutParams(MATCH, MATCH));
            } else {
                window = landscape(SideCalendarPage.place(host.prefs(), style));
                window.setBackground(null);
                addView(window, new LayoutParams(MATCH, MATCH));
            }
            p.setTypeface(weight(700));
            p.setTextSize(200f);
            p.setLetterSpacing(-0.05f);
            hand = new Side(this, null) {
                @Override
                void drag(float x) {
                    if (runs != null)
                        runs.cancel();
                    place(x);
                }

                @Override
                void end(int by) {
                    glide(by, true);
                }
            };
        }

        void move(boolean on) {
            if (window != null)
                window.move(on);
        }

        private void glide(int by, boolean tell) {
            final float from = dx, to = -by * getWidth();
            runs = new SoftClock(getContext(), 180f + 160f * Math.abs(to - from) / Math.max(1, getWidth()), t -> {
                float e = 1f - (1f - t) * (1f - t) * (1f - t);
                if (t < 1f) {
                    place(from + (to - from) * e);
                    return;
                }
                if (by != 0 && tell) {
                    day = day.plusDays(by);
                    place(0f);
                    chosen = day;
                    showing = YearMonth.from(day);
                    refresh();
                } else
                    place(0f);
            });
            runs.start();
        }

        void show(LocalDate to) {
            if (to.equals(day))
                return;
            if (runs != null)
                runs.cancel();
            day = to;
            place(0f);
        }

        /** The outline of a number, as large as the place allows, all numbers of one height. */
        private void outline(LocalDate of, Path into, float x) {
            String s = String.valueOf(of.getDayOfMonth());
            p.getTextPath("0", 0, 1, 0, 0, into);
            into.computeBounds(box, true);
            float digit = box.height();
            p.getTextPath("30", 0, 2, 0, 0, into);
            into.computeBounds(box, true);
            float k = Math.min((getHeight() - (wide ? 8 : 44) * d) / digit,
                    (getWidth() - (wide ? 8 : 2 * side(28) / d) * d) / box.width());
            p.getTextPath(s, 0, s.length(), 0, 0, into);
            into.computeBounds(box, true);
            android.graphics.Matrix m = new android.graphics.Matrix();
            m.setScale(k, k);
            m.postTranslate((wide ? 0 : (getWidth() - box.width() * k) / 2f) - box.left * k + x,
                    getHeight() / 2f - box.centerY() * k);
            into.transform(m);
        }

        private void place(float x) {
            dx = x;
            if (getWidth() == 0)
                return;
            outline(day, a, x);
            all.set(a);
            if (x != 0f) {
                outline(day.plusDays(x < 0 ? 1 : -1), b, x < 0 ? x + getWidth() : x - getWidth());
                all.addPath(b);
            }
            setContentDescription(says(day));
            invalidate();
        }

        @Override
        protected void onSizeChanged(int w, int h, int ow, int oh) {
            super.onSizeChanged(w, h, ow, oh);
            place(0f);
        }

        @Override
        protected void dispatchDraw(Canvas c) {
            c.save();
            c.clipPath(all);
            c.drawColor(mix(bg, text, 0.55f)); // until the landscape is there
            super.dispatchDraw(c);
            // Enough of the ink that the edge of the number is seen in the brightest sky.
            c.drawColor(alpha(text, window == null ? 0x73 : look.tone == 0 ? 0x38 : 0x14));
            c.restore();
        }

        @Override
        public boolean onInterceptTouchEvent(MotionEvent e) {
            return hand.takes(e);
        }

        @SuppressLint("ClickableViewAccessibility")
        @Override
        public boolean onTouchEvent(MotionEvent e) {
            hand.takes(e);
            return true;
        }
    }

    /** The whole year as a thin line; the finger runs along it to another date. */
    private final class YearLine extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private boolean[] busy = new boolean[366];
        private LocalDate today = LocalDate.now();
        private boolean held = false;

        YearLine() {
            super(SideCalendarPage.this.getContext());
            setTag(R.id.tag_own_swipe, 3);
        }

        void show(LocalDate now) {
            today = now;
            busy = new boolean[366];
            int zero = (int) chosen.withDayOfYear(1).toEpochDay();
            for (Event e : events)
                for (int i = Math.max(0, e.first - zero); i <= Math.min(365, e.last - zero); i++)
                    busy[i] = true;
            setContentDescription("The year " + chosen.getYear() + ", " + says(chosen) + ". Drag to another date");
            invalidate();
        }

        @Override
        protected void onMeasure(int w, int h) {
            setMeasuredDimension(MeasureSpec.getSize(w), dp(large ? 76 : wide ? 56 : 66));
        }

        private float at(int dayOfYear) {
            return d + (dayOfYear - 0.5f) / chosen.lengthOfYear() * (getWidth() - 2 * d);
        }

        @Override
        protected void onDraw(Canvas c) {
            int days = chosen.lengthOfYear(), n = Math.max(24, Math.round(getWidth() / (6 * d)));
            float low = getHeight() - (large ? 30 : 26) * d, me = at(chosen.getDayOfYear()), w = getWidth() - 2 * d;
            for (int i = 0; i < n; i++) {
                float x = d + w * (i + 0.5f) / n, near = Math.max(0f, 1f - Math.abs(x - me) / (44 * d));
                boolean any = false;
                for (int k = i * days / n; k < (i + 1) * days / n; k++)
                    any |= busy[k];
                float h = (7 + 15 * near * near) * d;
                p.setColor(alpha(any ? link : text, Math.round(255 * Math.min(1f, (any ? 0.62f : 0.24f) + 0.3f * near))));
                c.drawRoundRect(x - d, low - h, x + d, low, d, d, p);
            }
            p.setColor(accent);
            c.drawRoundRect(me - 1.4f * d, low - 29 * d, me + 1.4f * d, low, 1.4f * d, 1.4f * d, p);
            if (today.getYear() == chosen.getYear() && !today.equals(chosen)) {
                p.setColor(link);
                c.drawCircle(at(today.getDayOfYear()), low + 4 * d, 2 * d, p);
            }
            p.setTextAlign(Paint.Align.CENTER);
            boolean longer = w / 12 > 44 * d;
            for (int m = 1; m <= 12; m++) {
                boolean is = m == chosen.getMonthValue();
                p.setTypeface(is ? weight(700) : face);
                p.setTextSize((is && !longer ? 16 : 13.5f) * d);
                p.setColor(is ? text : sub);
                String s = say(LocalDate.of(2024, m, 1), "LLL");
                c.drawText(longer ? s : s.substring(0, 1), d + w * (m - 0.5f) / 12, getHeight() - 5 * d, p);
            }
        }

        @SuppressLint("ClickableViewAccessibility")
        @Override
        public boolean onTouchEvent(MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    held = true;
                    getParent().requestDisallowInterceptTouchEvent(true);
                    // falls through
                case MotionEvent.ACTION_MOVE:
                    if (!held)
                        return true;
                    int k = Math.round((e.getX() - d) / (getWidth() - 2 * d) * chosen.lengthOfYear() + 0.5f);
                    LocalDate to = chosen.withDayOfYear(Math.max(1, Math.min(chosen.lengthOfYear(), k)));
                    if (!to.equals(chosen)) {
                        chosen = to;
                        showing = YearMonth.from(to);
                        performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);
                        SideCalendarPage.this.show();
                    }
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    held = false;
            }
            return true;
        }
    }

    private void insert() {
        LocalTime t = chosen.equals(LocalDate.now()) ? LocalTime.now().plusHours(1).withMinute(0) : LocalTime.of(9, 0);
        long at = chosen.atTime(t).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
        host.open(new Intent(Intent.ACTION_INSERT, CalendarContract.Events.CONTENT_URI)
                .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, at)
                .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, at + 3_600_000L));
    }
}
