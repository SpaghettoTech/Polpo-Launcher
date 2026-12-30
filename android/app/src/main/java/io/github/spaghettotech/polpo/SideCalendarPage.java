package io.github.spaghettotech.polpo;

import android.Manifest;
import android.annotation.SuppressLint;
import android.content.ContentUris;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.net.Uri;
import android.os.Build;
import android.provider.CalendarContract;
import android.view.Gravity;
import android.view.View;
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

/** The calendar: a month with the agenda of a day, or one day hour by hour. */
@SuppressLint("ViewConstructor")
final class SideCalendarPage extends SidePage {

    private static final long JULIAN = 2440588L;

    private static final class Event {
        long id, begin, end;
        int first, last, tone; // days since 1970
        boolean allDay, work;
        String title, place;
    }

    private ScrollView scroll;
    private LinearLayout page, grid, agenda;
    private FrameLayout stage; // what a change of month or week moves
    private int style;
    private YearMonth showing = YearMonth.now();
    private LocalDate chosen = LocalDate.now(), seenToday = LocalDate.now();
    private List<Event> events = new ArrayList<>();
    private LinearLayout sheet, list; // the choice of the calendars
    private boolean choosing = false;
    private int request = 0;
    private boolean allowed;

    SideCalendarPage(Context c, SideScreens.Host host, int side) {
        super(c, host, side);
    }

    private final Runnable clock = new Runnable() {
        @Override
        public void run() {
            refresh(); // moves the "now" line and the day at midnight
            postDelayed(this, 60_000L);
        }
    };

    @Override
    void onWake() {
        removeCallbacks(clock);
        postDelayed(clock, 60_000L);
    }

    @Override
    void onSleep() {
        removeCallbacks(clock);
    }

    @Override
    void build() {
        drawn = null;
        scroll = new ScrollView(getContext());
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setClipToPadding(false);
        scroll.setFillViewport(true);
        page = column();
        style = SideStyles.of(host.prefs(), SideScreens.CALENDAR);
        LinearLayout head;
        String step = style == SideStyles.DAYS ? "week" : style == SideStyles.YEAR ? "year" : "month";
        if (style == SideStyles.DAY)
            head = head("", "", square("calendar", "Calendars", false, this::openSheet),
                    square("plus", "New event", false, this::insert));
        else
            head = head("", "", square("left", "Previous " + step, false, () -> move(-1)),
                    square("right", "Next " + step, false, () -> move(1)),
                    square("plus", "New event", false, this::insert));
        View words = (View) headTitle.getParent();
        words.setOnClickListener(v -> toToday());
        page.addView(head, lp(MATCH, WRAP, 0, 0, 0, 0, dp(18)));
        stage = new FrameLayout(getContext());
        stage.setClipChildren(false);
        grid = column();
        grid.setClipChildren(false);
        stage.addView(grid, new LayoutParams(MATCH, WRAP));
        page.addView(stage, lp(MATCH, WRAP, 0, 0, 0, 0, 0));
        agenda = column();
        agenda.setClipChildren(false);
        page.setClipChildren(false);
        page.addView(agenda, lp(MATCH, 0, 1f, 0, 0, 0, 0));
        scroll.addView(page, new LayoutParams(MATCH, WRAP));
        addView(scroll, new LayoutParams(MATCH, MATCH));

        sheet = column();
        sheet.setBackground(cover());
        sheet.setClickable(true);
        LinearLayout bar = row();
        bar.addView(icon("back", text, 24, 48, "Back to the calendar", this::closeSheet));
        bar.addView(strong("Calendars", 22f, text), lp(0, WRAP, 1f, dp(6), 0, 0, 0));
        sheet.addView(bar, lp(MATCH, dp(56), 0, dp(8), 0, dp(8), 0));
        ScrollView all = new ScrollView(getContext());
        all.setVerticalScrollBarEnabled(false);
        list = column();
        all.addView(list, new LayoutParams(MATCH, WRAP));
        sheet.addView(all, lp(MATCH, 0, 1f, 0, 0, 0, 0));
        sheet.setVisibility(choosing ? VISIBLE : GONE);
        addView(sheet, new LayoutParams(MATCH, MATCH));
        if (choosing)
            showCalendars();
        show();
    }

    @Override
    void applyInsets() {
        if (scroll == null)
            return;
        scroll.setPadding(0, top + dp(20), 0, foot() + dp(8));
        sheet.setPadding(0, top + dp(6), 0, foot());
    }

    private void toToday() {
        chosen = LocalDate.now();
        showing = YearMonth.now();
        refresh();
    }

    private void move(int by) {
        if (style == SideStyles.DAY || style == SideStyles.DAYS) {
            chosen = chosen.plusWeeks(by);
            showing = YearMonth.from(chosen);
        } else if (style == SideStyles.YEAR) {
            showing = showing.plusYears(by);
            chosen = showing.getYear() == LocalDate.now().getYear() ? LocalDate.now() : showing.atDay(1);
            showing = YearMonth.from(chosen);
        } else {
            showing = showing.plusMonths(by);
            chosen = showing.equals(YearMonth.now()) ? LocalDate.now() : showing.atDay(1);
        }
        refresh();
        grid.setTranslationX(by * dp(28));
        grid.setAlpha(0.2f);
        grid.animate().translationX(0f).alpha(1f).setDuration(200).start();
    }

    @Override
    void repainted() {
        if (sheet != null)
            sheet.setBackground(cover());
    }

    @Override
    boolean back() {
        if (choosing) {
            closeSheet();
            return true;
        }
        if (chosen.equals(LocalDate.now()) && showing.equals(YearMonth.now()))
            return false;
        chosen = LocalDate.now();
        showing = YearMonth.now();
        refresh();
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

    // ── Both looks ──────────────────────────────────────────────────────────

    private String drawn;

    private void show() {
        LocalDate now = LocalDate.now();
        StringBuilder key = new StringBuilder().append(now).append(chosen).append(showing).append(allowed)
                .append(System.currentTimeMillis() / 60_000L);
        for (Event e : events)
            key.append('|').append(e.id).append(e.begin).append(e.end).append(e.tone).append(e.title)
                    .append(e.place);
        if (key.toString().equals(drawn))
            return;
        drawn = key.toString();
        boolean home = chosen.equals(now) && showing.equals(YearMonth.from(now));
        grid.removeAllViews();
        agenda.removeAllViews();
        if (style == SideStyles.DAY) {
            headTitle.setText(chosen.format(DateTimeFormatter.ofPattern("EEEE", Locale.ENGLISH)));
            int n = on(chosen).size();
            String day = chosen.format(DateTimeFormatter.ofPattern("d MMMM", Locale.ENGLISH));
            headNote.setText(!home ? day + ", tap for today" : !allowed ? day
                    : day + (n == 0 ? ", nothing planned" : n == 1 ? ", 1 event" : ", " + n + " events"));
            showWeek(now);
        } else if (style == SideStyles.DAYS) {
            LocalDate a = monday(), b = a.plusDays(6);
            DateTimeFormatter full = DateTimeFormatter.ofPattern("d MMMM", Locale.ENGLISH);
            boolean here = !now.isBefore(a) && !now.isAfter(b);
            home = here;
            headTitle.setText("Week " + chosen.get(WeekFields.of(Locale.getDefault()).weekOfWeekBasedYear()));
            headNote.setText((a.getMonth() == b.getMonth() ? String.valueOf(a.getDayOfMonth()) : a.format(full)) + " to "
                    + b.format(full) + (here ? "" : ", tap for today"));
            showDays(now);
        } else if (style == SideStyles.YEAR) {
            home = showing.getYear() == now.getYear();
            headTitle.setText(String.valueOf(showing.getYear()));
            headNote.setText(home ? "Busier days are stronger" : "Tap for today");
            showYear(now);
        } else {
            headTitle.setText(showing.format(DateTimeFormatter.ofPattern("LLLL", Locale.ENGLISH)));
            headNote.setText(home ? String.valueOf(showing.getYear()) : showing.getYear() + ", tap for today");
            showMonth(now);
        }
        headNote.setTextColor(home ? sub : link);
        ((View) headTitle.getParent()).setContentDescription(headTitle.getText() + ", " + headNote.getText());
        if (!allowed)
            ask();
        else if (style == SideStyles.DAY)
            showHours(now);
        else if (style == SideStyles.DAYS)
            agenda.addView(textButton("Calendars", this::openSheet), lp(WRAP, WRAP, 0, dp(16), dp(8), 0, 0));
        else
            showAgenda(now);
    }

    private void ask() {
        LinearLayout c = cardColumn(20, 20);
        c.addView(strong("Your events go here", 21f, text));
        TextView b = label("Allow the calendar to see them in the month and in the agenda.", 15f, sub);
        b.setLineSpacing(0, 1.2f);
        c.addView(b, lp(MATCH, WRAP, 0, 0, dp(8), 0, 0));
        c.addView(mainButton("Allow calendar", () -> host.permission(1209, Manifest.permission.READ_CALENDAR)),
                lp(WRAP, WRAP, 0, 0, dp(18), 0, 0));
        agenda.addView(c, lp(MATCH, WRAP, 0, dp(18), dp(16), dp(18), 0));
    }

    private void choose(LocalDate day) {
        chosen = day;
        boolean other = !YearMonth.from(day).equals(showing);
        showing = YearMonth.from(day);
        if (other && style != SideStyles.YEAR)
            refresh();
        else
            show();
    }

    private String says(LocalDate day) {
        int n = on(day).size();
        return day.format(DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.ENGLISH))
                + (n == 0 ? "" : ", " + n + (n == 1 ? " event" : " events"));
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

    private static String clock(long ms, Context c) {
        return android.text.format.DateFormat.getTimeFormat(c).format(new java.util.Date(ms));
    }

    /** Covers more than one day in one piece. */
    private static boolean spans(Event e) {
        return e.last > e.first && (e.allDay || e.end - e.begin >= 86_400_000L);
    }

    // ── Month ───────────────────────────────────────────────────────────────

    private void showMonth(LocalDate now) {
        LinearLayout box = cardColumn(6, 10);
        LinearLayout names = row();
        for (int i = 0; i < 7; i++) {
            TextView t = label(weekStart().plus(i).name().substring(0, 1), 12.5f, faint);
            t.setGravity(Gravity.CENTER);
            names.addView(t, lp(0, dp(26), 1f, 0, 0, 0, 0));
        }
        box.addView(names);
        LocalDate day = gridStart();
        int weeks = day.plusDays(35).isAfter(showing.atEndOfMonth()) ? 5 : 6;
        if (day.plusDays(28).isAfter(showing.atEndOfMonth()))
            weeks = 4;
        for (int w = 0; w < weeks; w++, day = day.plusDays(7))
            box.addView(new Week(day, now), lp(MATCH, dp(56), 0, 0, 0, 0, 0));
        grid.addView(box, lp(MATCH, WRAP, 0, dp(18), 0, dp(18), 0));
    }

    /** Seven days; an event over several days lies across them as one bar. */
    private final class Week extends LinearLayout {
        private final int from;
        private final List<Event> bars = new ArrayList<>();
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF box = new RectF();

        Week(LocalDate first, LocalDate now) {
            super(SideCalendarPage.this.getContext());
            from = (int) first.toEpochDay();
            int busy = 0; // one bar for a day, the rest are marks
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
            float w = getWidth() / 7f, r = Math.min(host.corner(6), 6 * d);
            for (Event e : bars) {
                int a = Math.max(0, e.first - from), b = Math.min(6, e.last - from);
                box.set(a * w + (e.first >= from ? 4 * d : -6 * d), 35 * d,
                        (b + 1) * w - (e.last <= from + 6 ? 4 * d : -6 * d), 48 * d);
                int color = mix(bg, tone(e.tone), 0.55f);
                p.setColor(color);
                c.drawRoundRect(box, r, r, p);
                p.setColor(inkOn(color));
                p.setTypeface(weight(500));
                p.setTextSize(10.5f * d);
                float room = box.width() - 14 * d;
                CharSequence s = android.text.TextUtils.ellipsize(e.title, new android.text.TextPaint(p), room,
                        android.text.TextUtils.TruncateAt.END);
                c.drawText(s.toString(), Math.max(box.left, 0) + 7 * d,
                        box.centerY() - (p.ascent() + p.descent()) / 2f, p);
            }
        }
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
            p.setTextSize(16.5f * d);
            p.setTypeface(isToday || isChosen ? weight(700) : face);
            setContentDescription(says(day));
            setOnClickListener(v -> choose(this.day));
        }

        @Override
        protected void onDraw(Canvas c) {
            float x = getWidth() / 2f, y = 18 * d, r = 17 * d, k = Math.min(r, host.corner(13));
            int ink = isToday ? link : inside ? text : faint;
            if (isChosen) {
                p.setColor(isToday ? accent : text);
                c.drawRoundRect(x - r, y - r, x + r, y + r, k, k, p);
                ink = isToday ? onAccent : bg;
            }
            p.setColor(ink);
            c.drawText(String.valueOf(day.getDayOfMonth()), x, y - (p.ascent() + p.descent()) / 2f, p);
            int n = marks.length;
            float w = n == 1 ? 15 * d : 8 * d, gap = 3 * d, l = x - (n * w + (n - 1) * gap) / 2f,
                    t = (low ? 50.5f : 40f) * d;
            for (int i = 0; i < n; i++) {
                p.setColor(inside ? marks[i] : mix(bg, marks[i], 0.5f));
                c.drawRoundRect(l + i * (w + gap), t, l + i * (w + gap) + w, t + 3.5f * d, 1.75f * d, 1.75f * d, p);
            }
        }
    }

    private void showAgenda(LocalDate now) {
        List<Event> of = on(chosen);
        String name = chosen.equals(now) ? "Today" : chosen.equals(now.plusDays(1)) ? "Tomorrow"
                : chosen.format(DateTimeFormatter.ofPattern("EEEE d", Locale.ENGLISH));
        LinearLayout h = row();
        h.addView(strong(name, 19f, text));
        h.addView(single(label(of.isEmpty() ? "nothing planned" : of.size() == 1 ? "1 event" : of.size() + " events",
                15f, sub)), lp(0, WRAP, 1f, dp(10), 0, dp(6), 0));
        TextView which = textButton("Calendars", this::openSheet);
        h.addView(which);
        agenda.addView(h, lp(MATCH, WRAP, 0, dp(24), dp(12), dp(14), dp(2)));
        long ms = System.currentTimeMillis();
        for (Event e : of)
            agenda.addView(entry(e, null, !e.allDay && e.end < ms), lp(MATCH, WRAP, 0, dp(18), 0, dp(18), dp(8)));

        List<Event> next = new ArrayList<>();
        long after = chosen.toEpochDay();
        for (Event e : events)
            if (e.first > after)
                next.add(e);
        next.sort((a, b) -> a.first != b.first ? Integer.compare(a.first, b.first)
                : a.allDay != b.allDay ? (a.allDay ? -1 : 1) : Long.compare(a.begin, b.begin));
        if (next.isEmpty())
            return;
        agenda.addView(strong("Coming up", 16f, text), lp(MATCH, WRAP, 0, dp(24), dp(12), dp(24), dp(10)));
        LinearLayout box = cardColumn(0, 4);
        for (int i = 0; i < Math.min(6, next.size()); i++) {
            if (i > 0)
                box.addView(rule(), lp(MATCH, Math.max(1, dp(1)), 0, dp(16), 0, dp(16), 0));
            View v = entry(next.get(i), now, false);
            v.setBackground(pressable(null, 0));
            v.setElevation(0f);
            box.addView(v, lp(MATCH, WRAP, 0, 0, 0, 0, 0));
        }
        agenda.addView(box, lp(MATCH, WRAP, 0, dp(18), 0, dp(18), 0));
    }

    private View entry(Event e, LocalDate now, boolean past) {
        LinearLayout r = row();
        LinearLayout time = column();
        if (now != null) {
            LocalDate day = LocalDate.ofEpochDay(e.first);
            boolean near = ChronoUnit.DAYS.between(now, day) < 7;
            time.setPadding(0, 0, dp(8), 0);
            time.addView(single(strong(day.equals(now.plusDays(1)) ? "Tomorrow"
                    : day.format(DateTimeFormatter.ofPattern(near ? "EEE d" : "d MMM", Locale.ENGLISH)), 14f, text)));
            time.addView(single(label(e.allDay ? "All day" : clock(e.begin, getContext()), 13f, sub)),
                    lp(WRAP, WRAP, 0, 0, dp(4), 0, 0));
        } else {
            LocalDate starts = Instant.ofEpochMilli(e.begin).atZone(ZoneId.systemDefault()).toLocalDate();
            boolean before = !e.allDay && starts.isBefore(chosen);
            time.addView(single(strong(e.allDay ? "All day" : before ? "Earlier" : clock(e.begin, getContext()), 14f,
                    past ? sub : text)));
            if (!e.allDay && e.end > e.begin)
                time.addView(single(label(clock(e.end, getContext()), 13f, sub)),
                        lp(WRAP, WRAP, 0, 0, dp(4), 0, 0));
        }
        r.addView(time, lp(dp(now != null ? 92 : 80), WRAP, 0, 0, 0, 0, 0));
        LinearLayout what = column();
        TextView t = strong(e.title, 16f, past ? sub : text);
        t.setMaxLines(2);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        what.addView(t);
        if (e.place != null && !e.place.trim().isEmpty())
            what.addView(single(label(e.place.trim(), 14f, sub)), lp(MATCH, WRAP, 0, 0, dp(4), 0, 0));
        r.addView(what, lp(0, WRAP, 1f, 0, 0, 0, 0));
        r.setPadding(dp(16), dp(11), dp(14), dp(11));
        r.setMinimumHeight(dp(58));
        raise(r, pressable(panel(tint(tone(e.tone), past ? 0.07f : 0.2f), 16), 16));
        r.setOnClickListener(v -> openEvent(e));
        return r;
    }

    // ── Week ────────────────────────────────────────────────────────────────

    private void showDays(LocalDate now) {
        LocalDate day = monday();
        long ms = System.currentTimeMillis();
        for (int i = 0; i < 7; i++, day = day.plusDays(1)) {
            final LocalDate at = day;
            boolean today = day.equals(now), past = day.isBefore(now);
            LinearLayout c = raise(row(), pressable(panel(today ? tint(accent, 0.2f) : card, 18), 18));
            c.setPadding(dp(15), dp(today ? 15 : 10), dp(12), dp(today ? 15 : 10));
            LinearLayout date = column();
            TextView n = label(String.valueOf(day.getDayOfMonth()), today ? 38f : 25f, past ? sub : text);
            n.setTypeface(weight(today ? 600 : 400));
            date.addView(n);
            date.addView(label(day.format(DateTimeFormatter.ofPattern("EEE", Locale.ENGLISH)), 13f, today ? link : sub),
                    lp(WRAP, WRAP, 0, 0, dp(3), 0, 0));
            c.addView(date, lp(dp(60), WRAP, 0, 0, 0, 0, 0));
            LinearLayout of = column();
            List<Event> all = on(day);
            int most = today ? 5 : 3;
            for (int k = 0; k < Math.min(all.size(), all.size() > most ? most - 1 : most); k++) {
                Event e = all.get(k);
                boolean over = past || !e.allDay && e.end < ms;
                LinearLayout r = row();
                r.addView(single(strong(e.title, 14.5f, over ? sub : text)), lp(0, WRAP, 1f, 0, 0, dp(8), 0));
                if (!e.allDay)
                    r.addView(label(clock(e.begin, getContext()), 13f, over ? sub : mix(sub, text, 0.4f)));
                r.setPadding(dp(12), 0, dp(12), 0);
                r.setBackground(pressable(fill(over ? alpha(text, 0x12) : tint(tone(e.tone), 0.36f), 9), 9));
                r.setOnClickListener(v -> openEvent(e));
                of.addView(r, lp(MATCH, dp(today ? 40 : 34), 0, 0, k == 0 ? 0 : dp(5), 0, 0));
            }
            if (all.size() > most)
                of.addView(label((all.size() - most + 1) + " more", 13f, link), lp(WRAP, WRAP, 0, dp(12), dp(7), 0, 0));
            if (all.isEmpty())
                of.addView(label(allowed ? "Free" : "", 14f, faint), lp(WRAP, WRAP, 0, dp(12), 0, 0, 0));
            of.setGravity(Gravity.CENTER_VERTICAL);
            c.addView(of, lp(0, WRAP, 1f, 0, 0, 0, 0));
            c.setMinimumHeight(dp(today ? 96 : 66));
            c.setContentDescription(says(day));
            c.setOnClickListener(v -> openDay(at));
            grid.addView(c, lp(MATCH, WRAP, 0, dp(18), i == 0 ? 0 : dp(8), dp(18), 0));
        }
    }

    /** The day in the calendar app. */
    private void openDay(LocalDate day) {
        Uri.Builder at = CalendarContract.CONTENT_URI.buildUpon().appendPath("time");
        ContentUris.appendId(at, day.atTime(12, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli());
        host.open(new Intent(Intent.ACTION_VIEW, at.build()));
    }

    // ── Year ────────────────────────────────────────────────────────────────

    private void showYear(LocalDate now) {
        LocalDate first = showing.atDay(1).withDayOfYear(1);
        int[] busy = new int[first.lengthOfYear()];
        int zero = (int) first.toEpochDay();
        for (Event e : events)
            for (int i = Math.max(0, e.first - zero); i <= Math.min(busy.length - 1, e.last - zero); i++)
                busy[i]++;
        LinearLayout r = null;
        for (int m = 1; m <= 12; m++) {
            if (m % 3 == 1) {
                r = row();
                r.setClipChildren(false);
                grid.addView(r, lp(MATCH, WRAP, 0, dp(18), m == 1 ? 0 : dp(9), dp(18), 0));
            }
            YearMonth month = YearMonth.of(first.getYear(), m);
            boolean is = month.equals(YearMonth.from(chosen));
            LinearLayout c = raise(column(), pressable(panel(is ? tint(accent, 0.2f) : card, 16), 16));
            c.setPadding(dp(11), dp(10), dp(11), dp(11));
            c.addView(strong(month.format(DateTimeFormatter.ofPattern("LLL", Locale.ENGLISH)), 13.5f, text),
                    lp(WRAP, WRAP, 0, 0, 0, 0, dp(8)));
            c.addView(new Small(month, busy, now), lp(MATCH, WRAP, 0, 0, 0, 0, 0));
            r.addView(c, lp(0, WRAP, 1f, m % 3 == 1 ? 0 : dp(9), 0, 0, 0));
        }
    }

    /** One month of the year: a square for each day, stronger with more events. */
    @SuppressLint("ClickableViewAccessibility")
    private final class Small extends View {
        private final YearMonth month;
        private final int[] busy;
        private final LocalDate now;
        private final int lead;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

        Small(YearMonth month, int[] busy, LocalDate now) {
            super(SideCalendarPage.this.getContext());
            this.month = month;
            this.busy = busy;
            this.now = now;
            lead = (month.atDay(1).getDayOfWeek().getValue() - weekStart().getValue() + 7) % 7;
            setContentDescription(month.format(DateTimeFormatter.ofPattern("LLLL", Locale.ENGLISH)));
        }

        private float cell() {
            return getMeasuredWidth() / 7f;
        }

        @Override
        protected void onMeasure(int w, int h) {
            int width = MeasureSpec.getSize(w);
            setMeasuredDimension(width, Math.round(width / 7f * 6));
        }

        @Override
        protected void onDraw(Canvas c) {
            float s = cell(), g = 1.4f * d, r = Math.min(host.corner(4), s * 0.3f);
            for (int i = 1; i <= month.lengthOfMonth(); i++) {
                LocalDate day = month.atDay(i);
                int k = lead + i - 1, n = busy[day.getDayOfYear() - 1];
                float x = k % 7 * s, y = k / 7 * s;
                p.setColor(n == 0 ? line : mix(bg, accent, n == 1 ? 0.42f : n == 2 ? 0.68f : 1f));
                c.drawRoundRect(x + g, y + g, x + s - g, y + s - g, r, r, p);
                if (day.equals(now) || day.equals(chosen)) {
                    p.setStyle(Paint.Style.STROKE);
                    p.setStrokeWidth(1.6f * d);
                    p.setColor(day.equals(chosen) ? text : link);
                    c.drawRoundRect(x + g / 2, y + g / 2, x + s - g / 2, y + s - g / 2, r + g / 2, r + g / 2, p);
                    p.setStyle(Paint.Style.FILL);
                }
            }
        }

        @Override
        public boolean onTouchEvent(android.view.MotionEvent e) {
            if (e.getActionMasked() == android.view.MotionEvent.ACTION_DOWN)
                return true;
            if (e.getActionMasked() == android.view.MotionEvent.ACTION_UP) {
                int i = (int) (e.getY() / cell()) * 7 + Math.max(0, Math.min(6, (int) (e.getX() / cell()))) - lead + 1;
                choose(month.atDay(Math.max(1, Math.min(month.lengthOfMonth(), i))));
            }
            return true;
        }
    }

    // ── Day ─────────────────────────────────────────────────────────────────

    private void showWeek(LocalDate now) {
        LinearLayout r = raise(row(), panel(card, 18));
        r.setPadding(dp(2), dp(5), dp(2), dp(5));
        r.addView(icon("left", sub, 17, 26, "Previous week", () -> move(-1)), lp(dp(26), dp(62), 0, 0, 0, 0, 0));
        LocalDate day = chosen.minusDays((chosen.getDayOfWeek().getValue() - weekStart().getValue() + 7) % 7);
        for (int i = 0; i < 7; i++, day = day.plusDays(1)) {
            final LocalDate at = day;
            boolean is = day.equals(chosen), today = day.equals(now);
            LinearLayout c = column();
            c.setGravity(Gravity.CENTER);
            c.addView(label(day.getDayOfWeek().name().substring(0, 1), 12.5f, is ? bg : today ? link : sub),
                    lp(WRAP, WRAP, 0, 0, 0, 0, 0));
            c.addView(strong(String.valueOf(day.getDayOfMonth()), 18f, is ? bg : today ? link : text),
                    lp(WRAP, WRAP, 0, 0, dp(5), 0, dp(6)));
            int n = Math.min(3, on(day).size());
            View mark = new View(getContext());
            if (n > 0)
                mark.setBackground(fill(is ? bg : accent, 2));
            c.addView(mark, lp(dp(5 + 6 * n), dp(3), 0, 0, 0, 0, 0));
            c.setBackground(pressable(is ? fill(text, 13) : null, 13));
            c.setContentDescription(says(day));
            c.setOnClickListener(v -> choose(at));
            r.addView(c, lp(0, dp(66), 1f, 0, 0, 0, 0));
        }
        r.addView(icon("right", sub, 17, 26, "Next week", () -> move(1)), lp(dp(26), dp(62), 0, 0, 0, 0, 0));
        grid.addView(r, lp(MATCH, WRAP, 0, dp(18), 0, dp(18), 0));
    }

    private void showHours(LocalDate now) {
        List<Event> timed = new ArrayList<>();
        long from = chosen.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli(), to = chosen.plusDays(1)
                .atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli();
        for (Event e : on(chosen)) {
            if (!e.allDay && (e.begin > from || e.end < to)) {
                timed.add(e);
                continue;
            }
            TextView t = single(strong(e.title, 15f, text));
            t.setGravity(Gravity.CENTER_VERTICAL);
            t.setPadding(dp(14), 0, dp(14), 0);
            raise(t, pressable(panel(tint(tone(e.tone), 0.24f), 12), 12));
            t.setContentDescription(e.title + ", all day");
            t.setOnClickListener(v -> openEvent(e));
            agenda.addView(t, lp(MATCH, dp(40), 0, dp(72), dp(agenda.getChildCount() == 0 ? 14 : 6), dp(22), 0));
        }
        agenda.addView(new Hours(timed, from, chosen.equals(now)), lp(MATCH, WRAP, 0, 0, dp(14), 0, 0));
    }

    /** The hours as lines, the events as blocks that share the width where they overlap. */
    private final class Hours extends android.view.ViewGroup {
        private final int first, last, now;
        private final int[][] at; // from, to (minutes), column, columns
        private final float hour = 62 * d;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

        Hours(List<Event> of, long from, boolean today) {
            super(SideCalendarPage.this.getContext());
            setWillNotDraw(false);
            now = today ? LocalTime.now().toSecondOfDay() / 60 : -1;
            at = new int[of.size()][];
            // From the first event or the present hour to the evening.
            int lo = now >= 0 ? Math.max(0, now - 60) : of.isEmpty() ? 8 * 60 : 24 * 60, hi = Math.max(20 * 60, now);
            for (int i = 0; i < at.length; i++) {
                Event e = of.get(i);
                int a = (int) Math.max(0, (e.begin - from) / 60_000L);
                int b = (int) Math.min(24 * 60, (e.end - from) / 60_000L);
                at[i] = new int[] { a, Math.max(b, a + 46), 0, 1 }; // short ones stay readable
                lo = Math.min(lo, a);
                hi = Math.max(hi, at[i][1]);
            }
            // At least as many hours as fill the screen.
            int end24 = (hi + 59) / 60, start = lo / 60;
            last = Math.max(end24, Math.min(24, start + 11));
            first = Math.min(start, last - 11);
            // Groups that touch each other are split into columns.
            for (int i = 0, end = 0; i < at.length; i = end) {
                int until = at[i][1];
                List<Integer> cols = new ArrayList<>();
                for (end = i; end < at.length && (end == i || at[end][0] < until); end++) {
                    int c = 0;
                    while (c < cols.size() && cols.get(c) > at[end][0])
                        c++;
                    if (c == cols.size())
                        cols.add(at[end][1]);
                    else
                        cols.set(c, at[end][1]);
                    at[end][2] = c;
                    until = Math.max(until, at[end][1]);
                }
                for (int k = i; k < end; k++)
                    at[k][3] = cols.size();
            }
            long ms = System.currentTimeMillis();
            for (int i = 0; i < at.length; i++) {
                Event e = of.get(i);
                boolean small = at[i][1] - at[i][0] < 50, past = e.end < ms;
                LinearLayout c = column();
                c.setPadding(dp(12), dp(small ? 6 : 9), dp(8), 0);
                c.addView(single(strong(e.title, 15f, past ? sub : text)));
                String place = e.place == null ? "" : e.place.trim();
                c.addView(single(label(clock(e.begin, getContext()) + (place.isEmpty() ? "" : ", " + place), 13f,
                        sub)), lp(MATCH, WRAP, 0, 0, dp(2), 0, 0));
                raise(c, pressable(panel(tint(tone(e.tone), past ? 0.1f : 0.3f), 12), 12));
                c.setOnClickListener(v -> openEvent(e));
                addView(c);
            }
            p.setTextSize(13 * d);
        }

        private float y(int minute) {
            return 10 * d + (minute - first * 60) * hour / 60f;
        }

        @Override
        protected void onMeasure(int w, int h) {
            int width = MeasureSpec.getSize(w);
            setMeasuredDimension(width, Math.round(y(last * 60) + 14 * d));
            for (int i = 0; i < at.length; i++) {
                float room = (width - 76 * d - 18 * d) / at[i][3];
                getChildAt(i).measure(MeasureSpec.makeMeasureSpec(Math.round(room - 6 * d), MeasureSpec.EXACTLY),
                        MeasureSpec.makeMeasureSpec(Math.round((at[i][1] - at[i][0]) * hour / 60f - 3 * d),
                                MeasureSpec.EXACTLY));
            }
        }

        @Override
        protected void onLayout(boolean changed, int l, int t, int r, int b) {
            for (int i = 0; i < at.length; i++) {
                View v = getChildAt(i);
                float room = (r - l - 76 * d - 18 * d) / at[i][3];
                int x = Math.round(76 * d + at[i][2] * room), y = Math.round(y(at[i][0]) + 1.5f * d);
                v.layout(x, y, x + v.getMeasuredWidth(), y + v.getMeasuredHeight());
            }
        }

        @Override
        protected void onDraw(Canvas c) {
            p.setTypeface(face);
            for (int i = first; i <= last; i++) {
                float y = y(i * 60);
                p.setColor(line);
                c.drawRect(72 * d, y, getWidth() - 22 * d, y + Math.max(1f, d), p);
                if (now >= 0 && Math.abs(now - i * 60) < 16)
                    continue; // the time of now stands there
                p.setColor(faint);
                c.drawText(hour(i), 22 * d, y - (p.ascent() + p.descent()) / 2f, p);
            }
        }

        private String hour(int h) {
            h %= 24;
            if (android.text.format.DateFormat.is24HourFormat(getContext()))
                return h + ":00";
            return (h % 12 == 0 ? 12 : h % 12) + (h < 12 ? " AM" : " PM");
        }

        @Override
        protected void dispatchDraw(Canvas c) {
            super.dispatchDraw(c);
            if (now < 0)
                return;
            float y = y(now);
            p.setColor(accent);
            c.drawRoundRect(72 * d, y - d, getWidth() - 22 * d, y + d, d, d, p);
            p.setTypeface(weight(700));
            p.setColor(link);
            c.drawText(new java.text.SimpleDateFormat(android.text.format.DateFormat.is24HourFormat(getContext())
                    ? "H:mm" : "h:mm", Locale.ENGLISH).format(new java.util.Date()), 22 * d, y - (p.ascent() + p.descent()) / 2f, p);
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
