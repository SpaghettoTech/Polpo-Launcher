package io.github.spaghettotech.polpo;

import android.annotation.SuppressLint;
import android.app.Notification;
import android.content.Context;
import android.text.format.DateUtils;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** All notifications on one screen: by app, as a deck, along the day or as tiles. */
@SuppressLint("ViewConstructor")
final class SideNotificationsPage extends SidePage {

    private static final int ALL = 0, MESSAGES = 1, OTHER = 2;

    private LinearLayout filters, list;
    private ImageView past, clear;
    private int style;
    private String front; // the card on top of the deck
    private ScrollView scroll;
    private int filter = ALL;
    private boolean history = false;
    private String shown;
    private String replyKey; // the notification with the open answer field
    private final Set<String> gone = new HashSet<>();
    private final Set<String> open = new HashSet<>();

    SideNotificationsPage(Context c, SideScreens.Host host, int side) {
        super(c, host, side);
    }

    private final Runnable clock = new Runnable() {
        @Override
        public void run() {
            shown = null;
            if (replyKey == null)
                refresh();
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
        replyKey = null;
        shown = null;
        history = false;
    }

    @Override
    void build() {
        shown = null;
        style = SideStyles.of(host.prefs(), SideScreens.NOTIFICATIONS);
        LinearLayout all = column();
        past = square("clock", "History", false, () -> {
            history = !history;
            replyKey = null;
            shown = null;
            refresh();
            scroll.scrollTo(0, 0);
        });
        clear = square("close", "Clear all", false, this::clearAll);
        all.addView(head("Notifications", "", past, clear), lp(MATCH, WRAP, 0, 0, 0, 0, dp(6)));
        filters = column();
        all.addView(filters, lp(MATCH, WRAP, 0, dp(18), dp(12), dp(18), dp(4)));

        scroll = new ScrollView(getContext());
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setClipToPadding(false);
        scroll.setFillViewport(true);
        list = column();
        list.setClipChildren(false);
        scroll.addView(list, new LayoutParams(MATCH, WRAP));
        if (flat())
            all = pair(all, scroll, large() ? 0.27f : 0.31f);
        else
            all.addView(scroll, lp(MATCH, 0, 1f, 0, 0, 0, 0));
        addView(all, new LayoutParams(MATCH, MATCH));
    }

    @Override
    void applyInsets() {
        if (scroll == null)
            return;
        ((View) scroll.getParent()).setPadding(0, top + dp(22), 0, ime > bottom ? ime : 0);
        scroll.setPadding(0, 0, 0, ime > bottom ? dp(12) : foot() + dp(8));
    }

    @Override
    boolean veiled() {
        return ime <= bottom; // the answer field stands right above the keyboard
    }

    private void clearAll() {
        if (history)
            host.clearHistory();
        else {
            // They leave one after the other, then the system removes them.
            int n = 0;
            for (int i = 0; i < list.getChildCount(); i++)
                list.getChildAt(i).animate().translationX(side * -getWidth()).alpha(0f)
                        .setStartDelay(Math.min(8, n++) * 24L).setDuration(200).start();
            postDelayed(host::clearAll, 180L);
        }
        replyKey = null;
        shown = null;
        postDelayed(this::refresh, 700L);
    }

    @Override
    boolean back() {
        if (replyKey != null) {
            replyKey = null;
            hideKeyboard();
            shown = null;
            refresh();
            return true;
        }
        if (history) {
            history = false;
            shown = null;
            refresh();
            return true;
        }
        return false;
    }

    private static boolean message(NotificationInfo n) {
        return n.isMessaging() || n.notification != null
                && Notification.CATEGORY_MESSAGE.equals(n.notification.category);
    }

    @Override
    void refresh() {
        if (list == null || replyKey != null && shown != null)
            return; // an answer is being written
        List<NotificationInfo> live = host.notifications();
        List<NotificationInfo> all = history ? host.history() : live;
        List<NotificationInfo> items = new ArrayList<>();
        int messages = 0, clearable = 0;
        Set<String> present = new HashSet<>(), apps = new java.util.LinkedHashSet<>();
        if (all != null)
            for (NotificationInfo n : all) {
                present.add(n.sbnKey);
                if (!history && (gone.contains(n.sbnKey) || n.isMusic()))
                    continue;
                boolean blank = (n.title == null || n.title.isEmpty()) && (n.text == null || n.text.isEmpty());
                if (blank)
                    continue;
                items.add(n);
                apps.add(nameOf(n));
                if (message(n))
                    messages++;
                if (!n.isOngoing)
                    clearable++;
            }
        if (!history)
            gone.retainAll(present);
        StringBuilder key = new StringBuilder().append(history).append(filter).append(live == null);
        for (NotificationInfo n : items)
            key.append('|').append(n.sbnKey).append(n.postTime).append(n.title).append(n.text);
        if (key.toString().equals(shown))
            return;
        shown = key.toString();

        boolean off = live == null && !history;
        int total = items.size();
        headTitle.setText(history ? "History" : style == SideStyles.TIMELINE ? "Today so far" : "Notifications");
        // Who wrote, not how many.
        String sources = String.join(", ", apps);
        headNote.setText(off ? "No access yet" : history ? "What you dismissed" : total == 0 ? "Nothing new"
                : style == SideStyles.GROUPS ? sources
                        : style == SideStyles.DECK ? "Newest in front"
                                : style == SideStyles.TIMELINE
                                        ? new java.text.SimpleDateFormat("EEEE d MMMM", java.util.Locale.ENGLISH)
                                                .format(new java.util.Date())
                                        : "One tile for each app");
        clear.setVisibility(clearable > 0 || history && total > 0 ? VISIBLE : GONE);
        past.setImageDrawable(new Glyph(history ? "bell" : "clock", text, d));
        past.setContentDescription(history ? "Current notifications" : "History");

        filters.removeAllViews();
        boolean sort = messages > 0 && messages < total || filter != ALL;
        filters.setVisibility(sort ? VISIBLE : GONE);
        if (sort)
            filters.addView(segments(new String[] { "All", "Messages", "Other" },
                    filter, f -> {
                        filter = f;
                        shown = null;
                        refresh();
                        scroll.scrollTo(0, 0);
                    }));

        list.removeAllViews();
        list.setGravity(Gravity.TOP);
        if (off) {
            empty(message("bell", "Notifications are off",
                    "Allow the notification access to read and answer them here.", "Allow access",
                    host::fixNotifications));
            return;
        }
        Map<String, List<NotificationInfo>> groups = new LinkedHashMap<>();
        for (NotificationInfo n : items) {
            if (filter == MESSAGES && !message(n) || filter == OTHER && message(n))
                continue;
            List<NotificationInfo> g = groups.get(n.appPackage);
            if (g == null)
                groups.put(n.appPackage, g = new ArrayList<>());
            g.add(n);
        }
        if (groups.isEmpty()) {
            empty(message("bell", history ? "No history yet" : "All clear",
                    history ? "Dismissed notifications will be kept here."
                            : "New notifications appear here as they arrive.",
                    null, null));
            return;
        }
        List<NotificationInfo> flat = new ArrayList<>();
        for (List<NotificationInfo> g : groups.values())
            flat.addAll(g);
        flat.sort((a, b) -> Long.compare(b.postTime, a.postTime));
        switch (style) {
            case SideStyles.DECK:
                deck(flat);
                break;
            case SideStyles.TIMELINE:
                timeline(flat);
                break;
            case SideStyles.MOSAIC:
                mosaic(groups);
                break;
            default:
                groups(groups);
        }
        // On a wide screen the first card begins as high as the title.
        if (flat() && list.getChildCount() > 0)
            ((LinearLayout.LayoutParams) list.getChildAt(0).getLayoutParams()).topMargin = 0;
    }

    private void again() {
        shown = null;
        refresh();
    }

    private void empty(View v) {
        list.addView(v, lp(MATCH, 0, 1f, dp(24), 0, dp(24), dp(60)));
    }

    private ImageView appIcon(String pkg) {
        ImageView i = new ImageView(getContext());
        i.setImageDrawable(host.appIcon(pkg));
        return i;
    }

    private static String titleOf(NotificationInfo n) {
        return n.title != null && !n.title.isEmpty() ? n.title : n.text;
    }

    /** The longest text the app gave, or null when the title says it all. */
    private static CharSequence bodyOf(NotificationInfo n) {
        if (n.title == null || n.title.isEmpty())
            return null;
        CharSequence body = n.text;
        if (n.notification != null && n.notification.extras != null) {
            CharSequence big = n.notification.extras.getCharSequence(Notification.EXTRA_BIG_TEXT);
            if (big != null && big.length() > (body == null ? 0 : body.length()))
                body = big.toString();
        }
        return body == null || body.length() == 0 ? null : body;
    }

    private static String nameOf(NotificationInfo n) {
        return n.appLabel != null ? n.appLabel : n.appPackage;
    }

    private TextView bodyText(CharSequence s, float sp, int lines, int color) {
        TextView t = label(s, sp, color);
        t.setMaxLines(lines);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        t.setLineSpacing(0, 1.2f);
        return t;
    }

    /** How far a download or a delivery is, or null. */
    private View progress(NotificationInfo n) {
        if (n.notification == null || n.notification.extras == null)
            return null;
        int max = n.notification.extras.getInt(Notification.EXTRA_PROGRESS_MAX, 0);
        if (max <= 0 || n.notification.extras.getBoolean(Notification.EXTRA_PROGRESS_INDETERMINATE))
            return null;
        Slider s = new Slider(getContext(), accent, alpha(text, 0x22)).seam();
        s.handle = false;
        s.set(n.notification.extras.getInt(Notification.EXTRA_PROGRESS, 0) / (float) max);
        s.setEnabled(false);
        s.setClickable(false);
        s.setTag(R.id.tag_own_swipe, null);
        return s;
    }

    // ── Groups ──────────────────────────────────────────────────────────────

    private void groups(Map<String, List<NotificationInfo>> of) {
        LinearLayout[] cols = new LinearLayout[flat() ? Math.max(1, Math.min(of.size(), columns(0.7f, 400f))) : 1];
        if (cols.length == 1) {
            for (Map.Entry<String, List<NotificationInfo>> e : of.entrySet())
                list.addView(group(e.getKey(), e.getValue()), lp(MATCH, WRAP, 0, dp(18), dp(10), dp(18), 0));
            return;
        }
        LinearLayout r = row();
        r.setGravity(Gravity.TOP);
        r.setClipChildren(false);
        int[] tall = new int[cols.length];
        for (int i = 0; i < cols.length; i++) {
            (cols[i] = column()).setClipChildren(false);
            r.addView(cols[i], lp(0, WRAP, 1f, i == 0 ? 0 : dp(12), 0, 0, 0));
        }
        for (Map.Entry<String, List<NotificationInfo>> e : of.entrySet()) {
            int c = 0;
            for (int i = 1; i < cols.length; i++)
                if (tall[i] < tall[c])
                    c = i;
            cols[c].addView(group(e.getKey(), e.getValue()), lp(MATCH, WRAP, 0, 0, tall[c] == 0 ? 0 : dp(12), 0, 0));
            tall[c] += 1 + 2 * Math.min(3, e.getValue().size());
        }
        list.addView(r, lp(MATCH, WRAP, 0, dp(18), dp(10), dp(18), 0));
    }

    private View group(String pkg, List<NotificationInfo> of) {
        LinearLayout g = cardColumn(0, 6);
        LinearLayout h = row();
        h.addView(appIcon(pkg), lp(dp(30), dp(30), 0, 0, 0, dp(12), 0));
        h.addView(single(strong(nameOf(of.get(0)), 15f, text)), lp(0, WRAP, 1f, 0, 0, dp(8), 0));
        g.addView(h, lp(MATCH, dp(46), 0, dp(16), 0, dp(16), 0));
        boolean all = open.contains(pkg) || of.size() <= 3;
        for (int k = 0; k < of.size() && (all || k < 3); k++) {
            if (k > 0)
                g.addView(rule(), lp(MATCH, Math.max(1, dp(1)), 0, dp(16), 0, dp(16), 0));
            g.addView(new Item(of.get(k), entry(of.get(k))), lp(MATCH, WRAP, 0, 0, 0, 0, 0));
        }
        if (!all)
            g.addView(textButton("Show all", () -> {
                open.add(pkg);
                again();
            }), lp(WRAP, WRAP, 0, dp(6), 0, 0, 0));
        return g;
    }

    private View entry(NotificationInfo n) {
        LinearLayout c = column();
        c.setPadding(dp(16), dp(10), dp(16), dp(11));
        LinearLayout h = row();
        h.addView(single(strong(titleOf(n), 15.5f, text)), lp(0, WRAP, 1f, 0, 0, dp(10), 0));
        h.addView(label(age(n.postTime), 13f, faint));
        c.addView(h);
        CharSequence body = bodyOf(n);
        if (body != null)
            c.addView(bodyText(body, 15f, 4, sub), lp(MATCH, WRAP, 0, 0, dp(3), 0, 0));
        View p = progress(n);
        if (p != null)
            c.addView(p, lp(MATCH, dp(18), 0, 0, dp(2), 0, 0));
        actions(c, n, true, 3);
        c.setBackground(pressable(null, 0));
        c.setOnClickListener(v -> host.openNotification(n));
        return c;
    }

    // ── Deck ────────────────────────────────────────────────────────────────

    private void deck(List<NotificationInfo> all) {
        int at = 0;
        for (int i = 0; i < all.size(); i++)
            if (all.get(i).sbnKey != null && all.get(i).sbnKey.equals(front))
                at = i;
        // What follows the front card lies right behind it.
        List<NotificationInfo> order = new ArrayList<>();
        for (int i = 0; i < all.size(); i++)
            order.add(all.get((at + i) % all.size()));
        FrameLayout pile = new FrameLayout(getContext());
        boolean writing = replyKey != null && replyKey.equals(order.get(0).sbnKey); // room for the keyboard
        int behind = writing ? 0 : Math.min(flat() && !large() ? 1 : 4, order.size() - 1), step = dp(56), lap = surface.plain() ? dp(26) : 0;
        for (int k = behind; k >= 1; k--) {
            final NotificationInfo n = order.get(k);
            LinearLayout c = row();
            c.setGravity(Gravity.TOP);
            c.setPadding(dp(16), dp(13), dp(16), 0);
            c.addView(appIcon(n.appPackage), lp(dp(29), dp(29), 0, 0, 0, dp(12), 0));
            TextView t = single(strong(titleOf(n), 15f, mix(sub, text, 0.5f)));
            t.setGravity(Gravity.CENTER_VERTICAL);
            c.addView(t, lp(0, dp(29), 1f, 0, 0, dp(10), 0));
            TextView w = label(age(n.postTime), 13f, faint);
            w.setGravity(Gravity.CENTER_VERTICAL);
            c.addView(w, lp(WRAP, dp(29), 0, 0, 0, 0, 0));
            c.setBackground(pressable(topOnly(k), 18));
            if (surface.plain())
                c.setElevation((5 - k) * 0.8f * d);
            c.setOnClickListener(v -> {
                front = n.sbnKey;
                again();
            });
            LayoutParams p = new LayoutParams(MATCH, step + lap);
            p.setMargins(dp(18 + 7 * k), (behind - k) * step, dp(18 + 7 * k), 0);
            pile.addView(c, p);
        }
        final NotificationInfo n = order.get(0);
        LinearLayout c = column();
        c.setPadding(dp(20), dp(20), dp(20), dp(18));
        LinearLayout h = row();
        h.addView(appIcon(n.appPackage), lp(dp(48), dp(48), 0, 0, 0, dp(14), 0));
        LinearLayout words = column();
        words.addView(single(strong(titleOf(n), 20f, text)));
        String age = age(n.postTime);
        words.addView(single(label(nameOf(n) + ", " + (Character.isDigit(age.charAt(0)) ? age + " ago" : age), 14.5f,
                sub)), lp(MATCH, WRAP, 0, 0, dp(4), 0, 0));
        h.addView(words, lp(0, WRAP, 1f, 0, 0, 0, 0));
        c.addView(h);
        CharSequence body = bodyOf(n);
        TextView t = bodyText(body == null ? "" : body, 19f, 12, text);
        t.setMinHeight(dp(writing ? 0 : flat() && !large() ? 56 : 130));
        c.addView(t, lp(MATCH, WRAP, 0, 0, dp(18), 0, 0));
        View p = progress(n);
        if (p != null)
            c.addView(p, lp(MATCH, dp(18), 0, 0, 0, 0, dp(4)));
        actions(c, n, true, 3);
        c.setBackground(pressable(panel(card, 20), 20));
        c.setOnClickListener(v -> host.openNotification(n));
        Item top = new Item(n, c);
        if (surface.plain()) {
            c.setBackground(pressable(panel(solid(text, 0.02f), 20), 20));
            c.setElevation(5 * d);
            top.setClipChildren(false);
            top.setElevation(5 * d);
        }
        LayoutParams tp = new LayoutParams(MATCH, WRAP);
        tp.setMargins(dp(18), behind * step, dp(18), dp(8));
        pile.addView(top, tp);
        pile.setClipChildren(false);
        list.addView(pile, lp(MATCH, WRAP, 0, 0, dp(12), 0, 0));

        if (all.size() < 2 || writing)
            return;
        LinearLayout icons = row();
        icons.setGravity(Gravity.CENTER);
        for (int i = 0; i < Math.min(7, all.size()); i++) {
            final NotificationInfo x = all.get(i);
            ImageView v = appIcon(x.appPackage);
            v.setAlpha(i == at ? 1f : 0.42f);
            v.setPadding(dp(6), dp(6), dp(6), dp(6));
            v.setContentDescription(nameOf(x) + ", " + titleOf(x));
            v.setOnClickListener(q -> {
                front = x.sbnKey;
                again();
            });
            icons.addView(v, lp(dp(46), dp(46), 0, 0, 0, 0, 0));
        }
        list.addView(icons, lp(MATCH, WRAP, 0, dp(18), dp(14), dp(18), 0));
    }

    /** The upper end of a card that goes on below the next one. */
    private android.graphics.drawable.Drawable topOnly(int depth) {
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
        float r = host.corner(18);
        g.setCornerRadii(new float[] { r, r, r, r, 0, 0, 0, 0 });
        g.setColor(surface.plain() ? mix(solid(text, 0.02f), bg, 0.13f * depth) : alpha(text, 0x18 - 3 * depth));
        g.setStroke(Math.max(1, dp(0.75f)), alpha(text, 0x14));
        return g;
    }

    // ── Timeline ────────────────────────────────────────────────────────────

    private static String part(long at) {
        long ms = System.currentTimeMillis();
        if (ms - at < 30 * 60_000L)
            return "Now";
        java.util.Calendar c = java.util.Calendar.getInstance();
        int now = c.get(java.util.Calendar.HOUR_OF_DAY);
        c.setTimeInMillis(at);
        int h = c.get(java.util.Calendar.HOUR_OF_DAY);
        if (DateUtils.isToday(at))
            return h < 5 ? "Tonight" : h < 12 ? now < 12 ? "Earlier this morning" : "This morning"
                    : h < 18 ? "This afternoon" : "This evening";
        if (DateUtils.isToday(at + DateUtils.DAY_IN_MILLIS))
            return "Yesterday";
        return new java.text.SimpleDateFormat("EEEE d MMMM", java.util.Locale.ENGLISH).format(new java.util.Date(at));
    }

    private void timeline(List<NotificationInfo> all) {
        String part = null;
        java.text.DateFormat time = android.text.format.DateFormat.getTimeFormat(getContext());
        for (int i = 0; i < all.size(); i++) {
            NotificationInfo n = all.get(i);
            String now = part(n.postTime);
            boolean recent = "Now".equals(now);
            if (!now.equals(part)) {
                LinearLayout h = row();
                h.addView(new Strand(null, i > 0, true, recent), lp(dp(38), MATCH, 0, 0, 0, dp(18), 0));
                TextView t = strong(now, 18f, text);
                t.setPadding(0, dp(part == null ? 4 : 18), 0, dp(10));
                h.addView(t, lp(0, WRAP, 1f, 0, 0, 0, 0));
                list.addView(h, lp(MATCH, WRAP, 0, dp(18), 0, dp(24), 0));
                part = now;
            }
            LinearLayout r = row();
            r.setGravity(Gravity.TOP);
            r.addView(new Strand(host.appIcon(n.appPackage), true, i < all.size() - 1, recent),
                    lp(dp(38), MATCH, 0, 0, 0, dp(18), 0));
            LinearLayout c = column();
            LinearLayout h = row();
            h.addView(single(strong(titleOf(n), 15.5f, text)), lp(0, WRAP, 1f, 0, 0, dp(10), 0));
            h.addView(label(time.format(new java.util.Date(n.postTime)), 13f, faint));
            c.addView(h);
            CharSequence body = bodyOf(n);
            if (body != null)
                c.addView(bodyText(body, 15f, 4, sub), lp(MATCH, WRAP, 0, 0, dp(3), 0, 0));
            View p = progress(n);
            if (p != null)
                c.addView(p, lp(MATCH, dp(18), 0, 0, dp(2), 0, 0));
            actions(c, n, false, 3);
            c.setPadding(0, dp(4), 0, dp(18));
            c.setMinimumHeight(dp(60));
            c.setBackground(pressable(null, 8));
            c.setOnClickListener(v -> host.openNotification(n));
            r.addView(new Item(n, c), lp(0, WRAP, 1f, 0, 0, 0, 0));
            list.addView(r, lp(MATCH, WRAP, 0, dp(18), 0, dp(24), 0));
        }
    }

    /** A stretch of the line, with the icon that hangs on it. */
    private final class Strand extends View {
        private final android.graphics.drawable.Drawable icon;
        private final boolean above, below, lit;
        private final android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);

        Strand(android.graphics.drawable.Drawable icon, boolean above, boolean below, boolean lit) {
            super(SideNotificationsPage.this.getContext());
            this.icon = icon;
            this.above = above;
            this.below = below;
            this.lit = lit;
        }

        @Override
        protected void onDraw(android.graphics.Canvas c) {
            float x = getWidth() / 2f, h = getHeight(), size = 38 * d, w = d;
            p.setColor(lit ? accent : mix(bg, text, 0.24f));
            if (icon == null) {
                float y = lit ? h / 2f : 0;
                c.drawRect(x - w, above ? 0 : y, x + w, h, p);
                if (lit)
                    c.drawCircle(x, y, 5.5f * d, p);
                return;
            }
            // The line stops short of the icon, which may have holes.
            float t = 2 * d;
            if (above)
                c.drawRect(x - w, 0, x + w, t, p);
            if (below)
                c.drawRect(x - w, t + size + 2 * d, x + w, h, p);
            icon.setBounds(0, Math.round(t), Math.round(size), Math.round(t + size));
            icon.draw(c);
        }
    }

    // ── Mosaic ──────────────────────────────────────────────────────────────

    private void mosaic(Map<String, List<NotificationInfo>> groups) {
        LinearLayout r = null;
        boolean first = true;
        int each = flat() && large() ? 3 : 2;
        for (Map.Entry<String, List<NotificationInfo>> e : groups.entrySet()) {
            String pkg = e.getKey();
            List<NotificationInfo> of = e.getValue();
            if (open.contains(pkg) && of.size() > 1) {
                r = null;
                list.addView(group(pkg, of), lp(MATCH, WRAP, 0, dp(18), dp(10), dp(18), 0));
            } else if (first)
                list.addView(tile(pkg, of, true), lp(MATCH, WRAP, 0, dp(18), dp(10), dp(18), 0));
            else {
                if (r == null) {
                    r = row();
                    r.setGravity(Gravity.TOP);
                    r.setClipChildren(false);
                    list.addView(r, lp(MATCH, dp(164), 0, dp(18), dp(10), dp(18), 0));
                }
                r.addView(tile(pkg, of, false), lp(0, MATCH, 1f, r.getChildCount() == 0 ? 0 : dp(10), 0, 0, 0));
                if (r.getChildCount() == each)
                    r = null;
            }
            first = false;
        }
        while (r != null && r.getChildCount() < each)
            r.addView(new View(getContext()), lp(0, MATCH, 1f, dp(10), 0, 0, 0));
    }

    private View tile(String pkg, List<NotificationInfo> of, boolean wide) {
        final NotificationInfo n = of.get(0);
        LinearLayout c = column();
        c.setPadding(dp(16), dp(15), dp(16), dp(15));
        LinearLayout h = row();
        h.addView(appIcon(pkg), lp(dp(34), dp(34), 0, 0, 0, dp(12), 0));
        h.addView(wide ? single(strong(nameOf(n), 15f, text)) : new View(getContext()), lp(0, WRAP, 1f, 0, 0, 0, 0));
        h.addView(label(age(n.postTime), 13f, sub));
        c.addView(h, lp(MATCH, dp(34), 0, 0, 0, 0, 0));
        if (!wide)
            c.addView(new View(getContext()), lp(1, 0, 1f, 0, 0, 0, 0));
        TextView title = strong(titleOf(n), wide ? 18f : 15.5f, text);
        title.setMaxLines(wide || of.size() == 1 ? 2 : 1);
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        c.addView(title, lp(MATCH, WRAP, 0, 0, dp(14), 0, 0));
        View p = progress(n);
        if (p != null)
            c.addView(p, lp(MATCH, dp(18), 0, 0, 0, 0, 0));
        CharSequence body = bodyOf(n);
        if (body != null)
            c.addView(bodyText(body, wide ? 15f : 13.5f, wide ? 4 : of.size() > 1 ? 1 : 2, sub), lp(MATCH, WRAP, 0, 0, dp(3), 0, 0));
        if (wide)
            actions(c, n, true, 2);
        if (of.size() > 1)
            c.addView(label("Tap to see all", 13f, sub),
                    lp(MATCH, WRAP, 0, 0, dp(8), 0, 0));
        c.setMinimumHeight(dp(wide ? 150 : 138));
        c.setBackground(pressable(null, 18));
        c.setOnClickListener(v -> {
            if (of.size() == 1) {
                host.openNotification(n);
                return;
            }
            open.add(pkg);
            again();
        });
        Item i = new Item(n, c);
        i.of = of;
        raise(i, panel(wide ? tint(accent, 0.2f) : card, 18));
        ((LayoutParams) c.getLayoutParams()).height = wide ? WRAP : MATCH;
        return i;
    }

    // ── Answers and actions ─────────────────────────────────────────────────

    /** @param keys buttons with a background instead of plain words */
    private void actions(LinearLayout c, NotificationInfo n, boolean keys, int most) {
        Notification.Action[] all = n.notification != null ? n.notification.actions : null;
        if (all == null || all.length == 0)
            return;
        LinearLayout r = row();
        boolean answers = false;
        int used = 0;
        for (final Notification.Action a : all) {
            if (a == null || a.title == null || a.title.length() == 0 || used == most)
                continue;
            android.app.RemoteInput[] in = a.getRemoteInputs();
            final boolean reply = in != null && in.length > 0;
            if (reply && answers)
                continue;
            answers |= reply;
            used++;
            Runnable tap = () -> {
                if (reply) {
                    replyKey = n.sbnKey;
                    front = n.sbnKey;
                    again();
                    return;
                }
                try {
                    a.actionIntent.send();
                } catch (Exception ignored) {
                }
            };
            if (keys) {
                TextView b = wordKey(a.title.toString(), reply, tap);
                b.setPadding(dp(14), 0, dp(14), 0);
                r.addView(b, lp(WRAP, dp(36), 0, 0, 0, dp(8), 0));
                continue;
            }
            TextView b = single(strong(a.title, 14.5f, link));
            b.setGravity(Gravity.CENTER_VERTICAL);
            b.setPadding(0, 0, dp(22), 0);
            b.setMaxWidth(dp(150));
            b.setOnClickListener(v -> tap.run());
            r.addView(b, lp(WRAP, dp(40), 0, 0, 0, 0, 0));
        }
        if (n.sbnKey != null && n.sbnKey.equals(replyKey) && answers) {
            LinearLayout f = row();
            f.setBackground(fill(alpha(text, 0x1A), 14));
            EditText e = field("Reply to " + titleOf(n), 15.5f);
            e.setMaxLines(4);
            e.setInputType(android.text.InputType.TYPE_CLASS_TEXT
                    | android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
                    | android.text.InputType.TYPE_TEXT_FLAG_AUTO_CORRECT);
            e.setImeOptions(EditorInfo.IME_ACTION_SEND);
            Runnable send = () -> {
                String s = e.getText().toString().trim();
                if (s.isEmpty())
                    return;
                if (!host.reply(n, s)) {
                    e.setError("Not sent");
                    return;
                }
                replyKey = null;
                hideKeyboard();
                again();
            };
            e.setOnEditorActionListener((v, id, ev) -> {
                send.run();
                return true;
            });
            f.addView(e, lp(0, WRAP, 1f, dp(15), dp(10), dp(8), dp(10)));
            ImageView go = icon("go", onAccent, 20, 40, "Send", send);
            go.setBackground(pressable(fill(accent, 11), 11));
            f.addView(go, lp(dp(40), dp(40), 0, 0, dp(5), dp(5), dp(5)));
            c.addView(f, lp(MATCH, WRAP, 0, 0, dp(12), 0, 0));
            showKeyboard(e);
        } else if (used > 0) {
            // Long words scroll instead of being cut.
            android.widget.HorizontalScrollView hs = new android.widget.HorizontalScrollView(getContext());
            hs.setHorizontalScrollBarEnabled(false);
            hs.addView(r);
            c.addView(hs, lp(MATCH, WRAP, 0, 0, dp(keys ? 12 : 2), 0, keys ? dp(2) : -dp(6)));
        }
    }

    /** One notification or the pile of an app; a swipe away from the home dismisses it. */
    private final class Item extends FrameLayout {
        private final NotificationInfo n;
        private List<NotificationInfo> of;
        private final int slop = ViewConfiguration.get(getContext()).getScaledTouchSlop();
        private float x0, y0;
        private boolean swiping;
        private VelocityTracker speed;

        Item(NotificationInfo n, View look) {
            super(SideNotificationsPage.this.getContext());
            this.n = n;
            of = java.util.Collections.singletonList(n);
            addView(look, new LayoutParams(MATCH, WRAP));
            setTag(R.id.tag_own_swipe, side > 0 ? 2 : 1);
        }

        @Override
        public boolean onInterceptTouchEvent(MotionEvent e) {
            if (history || n.isOngoing || n.sbnKey != null && n.sbnKey.equals(replyKey))
                return false;
            if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
                x0 = e.getRawX();
                y0 = e.getRawY();
                swiping = false;
                if (speed != null)
                    speed.recycle();
                speed = VelocityTracker.obtain();
            }
            if (speed != null)
                speed.addMovement(e);
            if (e.getActionMasked() == MotionEvent.ACTION_MOVE) {
                float dx = (e.getRawX() - x0) * -side;
                if (dx > slop && dx > Math.abs(e.getRawY() - y0) * 1.2f) {
                    swiping = true;
                    x0 = e.getRawX();
                    getParent().requestDisallowInterceptTouchEvent(true);
                }
            }
            return swiping;
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            if (!swiping)
                return false;
            // Raw positions: the card moves under the finger.
            MotionEvent raw = MotionEvent.obtain(e);
            raw.setLocation(e.getRawX(), e.getRawY());
            if (speed != null)
                speed.addMovement(raw);
            raw.recycle();
            float dx = Math.max(0f, (e.getRawX() - x0) * -side);
            int a = e.getActionMasked();
            if (a == MotionEvent.ACTION_MOVE) {
                setTranslationX(-side * dx);
                setAlpha(1f - 0.7f * Math.min(1f, dx / Math.max(1, getWidth())));
            } else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) {
                float v = 0f;
                if (speed != null) {
                    speed.computeCurrentVelocity(1000);
                    v = speed.getXVelocity() * -side;
                    speed.recycle();
                    speed = null;
                }
                swiping = false;
                if (a == MotionEvent.ACTION_UP && (dx > getWidth() * 0.35f || dx > dp(24) && v > 500 * d))
                    animate().translationX(-side * getWidth() * 1.1f).alpha(0f).setDuration(150)
                            .withEndAction(this::leave).start();
                else
                    animate().translationX(0f).alpha(1f).setDuration(180).start();
            }
            return true;
        }

        private void leave() {
            for (NotificationInfo x : of)
                if (!x.isOngoing)
                    gone.add(x.sbnKey);
            again();
            for (NotificationInfo x : of)
                if (!x.isOngoing)
                    host.dismiss(x, ok -> {
                        if (!ok) {
                            // The system kept it: it comes back instead of vanishing.
                            gone.remove(x.sbnKey);
                            again();
                        }
                    });
        }
    }

    private static String age(long at) {
        long m = Math.max(0, System.currentTimeMillis() - at) / 60_000L;
        if (m < 1)
            return "now";
        if (m < 60)
            return m + " min";
        if (m < 24 * 60)
            return m / 60 + " h";
        return DateUtils.isToday(at + DateUtils.DAY_IN_MILLIS) ? "Yesterday" : m / 1440 + " d";
    }
}
