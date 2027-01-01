package io.github.spaghettotech.polpo;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.Intent;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.text.format.DateUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/** Notes as cards, as an archive or as a diary, with a full-page editor. */
@SuppressLint("ViewConstructor")
final class SideNotesPage extends SidePage {

    private LinearLayout main, lead, cards, editor, find, undo;
    private ScrollView scroll, paper, index; // index: the names of the notes beside the open one
    private View write;
    private TextView stamp;
    private int style;
    private boolean seeking = false;
    private EditText query, body;
    private ImageView glass, pin;
    private MainActivity.NoteInfo editing, removed;
    private boolean fresh; // the open note was never stored
    private String stored = "";
    private String shown;
    private Reader reader;
    private String reading; // id of the note on the page

    SideNotesPage(Context c, SideScreens.Host host, int side) {
        super(c, host, side);
    }

    private final Runnable save = this::store;
    private final Runnable hideUndo = () -> {
        removed = null;
        undo.setVisibility(GONE);
    };

    @Override
    void onSleep() {
        store();
        removeCallbacks(hideUndo);
        if (undo != null)
            hideUndo.run();
    }

    @Override
    void build() {
        String typed = body != null && editing != null ? body.getText().toString() : null;
        shown = null;
        reader = null;
        main = column();
        main.setClipChildren(false);
        style = SideStyles.of(host.prefs(), SideScreens.NOTES);
        glass = square("search", "Search notes", false, () -> {
            seeking = !seeking;
            find.setVisibility(seeking ? VISIBLE : GONE);
            if (seeking)
                showKeyboard(query);
            else {
                query.setText("");
                hideKeyboard();
            }
        });
        lead = main;
        String name = SideStyles.labels(SideScreens.NOTES)[style].replace("Cards", "Notes").replace("Reader", "Notes");
        if (flat())
            (lead = column()).addView(head(name, ""), lp(MATCH, WRAP, 0, 0, 0, 0, 0));
        else
            main.addView(head(name, "", glass,
                square("plus", "New note", true, () -> edit(null))), lp(MATCH, WRAP, 0, 0, 0, 0, 0));

        find = row();
        raise(find, panel(card, 14));
        find.setVisibility(seeking || flat() ? VISIBLE : GONE);
        find.addView(icon("search", sub, 19, 44, null, null));
        query = field("Search notes", 16f);
        query.setSingleLine(true);
        query.setInputType(InputType.TYPE_CLASS_TEXT);
        query.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_DONE);
        query.addTextChangedListener(new Watch(() -> {
            shown = null;
            refresh();
        }));
        find.addView(query, lp(0, dp(46), 1f, 0, 0, dp(12), 0));
        lead.setClipChildren(false);
        lead.addView(find, lp(MATCH, WRAP, 0, dp(18), dp(14), dp(18), 0));
        index = null;
        write = null;
        if (lead != main) {
            write = wordKey("New note", true, () -> edit(null));
            write.setMinimumHeight(dp(46));
            lead.addView(write, lp(MATCH, dp(46), 0, dp(18), dp(10), dp(18), 0));
            index = new ScrollView(getContext());
            index.setVerticalScrollBarEnabled(false);
            index.setOutlineProvider(android.view.ViewOutlineProvider.BOUNDS);
            index.setClipToOutline(true);
            lead.addView(index, lp(MATCH, 0, 1f, dp(18), dp(14), dp(18), 0));
        }

        scroll = new ScrollView(getContext());
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setClipToPadding(false);
        scroll.setFillViewport(true);
        cards = column();
        cards.setClipChildren(false);
        scroll.addView(cards, new LayoutParams(MATCH, WRAP));
        if (lead != main) {
            main = pair(lead, scroll, large() ? 0.27f : 0.31f);
            addView(main, new LayoutParams(MATCH, MATCH));
        } else {
            main.addView(scroll, lp(MATCH, 0, 1f, 0, dp(12), 0, 0));
            addView(main, new LayoutParams(MATCH, MATCH));
        }

        undo = row();
        undo.setBackground(fill(mix(bg, text, 0.9f), 12));
        undo.addView(label("Note deleted", 15f, bg), lp(0, WRAP, 1f, dp(18), 0, 0, 0));
        TextView back = textButton("Undo", () -> {
            if (removed != null)
                host.restoreNote(removed);
            removeCallbacks(hideUndo);
            hideUndo.run();
            shown = null;
            refresh();
        });
        back.setTextColor(contrast(accent, mix(bg, text, 0.9f)) > 3f ? accent : bg);
        undo.addView(back, lp(WRAP, WRAP, 0, 0, 0, dp(8), 0));
        undo.setVisibility(GONE);
        addView(undo, new LayoutParams(flat() ? dp(420) : MATCH, dp(52), Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL));

        editor = column();
        editor.setBackground(cover());
        editor.setClickable(true);
        LinearLayout bar = row();
        bar.addView(icon("back", text, 24, 48, "Back to the notes", this::close));
        stamp = label("", 13f, sub);
        bar.addView(stamp, lp(0, WRAP, 1f, dp(6), 0, 0, 0));
        pin = icon("pin", text, 22, 46, "Pin", () -> {
            if (editing == null)
                return;
            editing.pinned = !editing.pinned;
            store();
            host.notesChanged();
            showPin();
        });
        bar.addView(pin);
        bar.addView(icon("share", text, 22, 46, "Share", () -> {
            String s = body.getText().toString();
            if (!s.trim().isEmpty())
                host.open(Intent.createChooser(new Intent(Intent.ACTION_SEND).setType("text/plain")
                        .putExtra(Intent.EXTRA_TEXT, s), null));
        }));
        bar.addView(icon("trash", text, 22, 46, "Delete", () -> {
            MainActivity.NoteInfo n = editing;
            boolean kept = !fresh;
            removeCallbacks(save);
            editing = null;
            close();
            if (n != null && kept)
                delete(n);
        }));
        editor.addView(bar, lp(MATCH, dp(56), 0, dp(8), 0, dp(8), 0));
        paper = new ScrollView(getContext());
        paper.setFillViewport(true);
        paper.setVerticalScrollBarEnabled(false);
        body = field("Write something", 19f);
        body.setGravity(Gravity.TOP);
        body.setLineSpacing(0, 1.32f);
        body.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES | InputType.TYPE_TEXT_FLAG_AUTO_CORRECT);
        body.setPadding(dp(26), dp(12), dp(26), dp(40));
        paper.addView(body, new LayoutParams(MATCH, WRAP));
        editor.addView(paper, lp(MATCH, 0, 1f, 0, 0, 0, 0));
        addView(editor, new LayoutParams(MATCH, MATCH));
        editor.setVisibility(editing != null ? VISIBLE : GONE);
        if (typed != null) {
            body.setText(typed);
            showPin();
            showStamp();
        }
        body.addTextChangedListener(new Watch(() -> {
            if (editing == null)
                return;
            removeCallbacks(save);
            postDelayed(save, 700L);
            showStamp();
        }));
    }

    @Override
    void applyInsets() {
        if (scroll == null)
            return;
        main.setPadding(0, top + dp(22), 0, 0);
        scroll.setPadding(0, dp(lead == main ? 4 : 0), 0, foot() + dp(12));
        if (lead != main)
            lead.setPadding(0, 0, 0, foot() + dp(12));
        // On a wide screen the lines of a note stay as long as they are good to read.
        int free = flat() ? Math.max(0, Math.min(getResources().getConfiguration().screenWidthDp - 60, 1220) - 760) / 2 : 0;
        editor.setPadding(dp(free), top + dp(6), dp(free), Math.max(ime, bottom));
        ((LayoutParams) undo.getLayoutParams()).setMargins(dp(20), 0, dp(20), foot() + dp(12));
        undo.requestLayout();
    }

    @Override
    boolean veiled() {
        return editing == null;
    }

    @Override
    void repainted() {
        if (editor != null)
            editor.setBackground(cover());
    }

    @Override
    boolean back() {
        if (editing != null) {
            close();
            return true;
        }
        if (flat() && query.length() > 0) {
            query.setText("");
            hideKeyboard();
            return true;
        }
        if (seeking) {
            seeking = false;
            find.setVisibility(GONE);
            query.setText("");
            hideKeyboard();
            return true;
        }
        return false;
    }

    @Override
    void refresh() {
        if (cards == null || editing != null)
            return;
        List<MainActivity.NoteInfo> all = new ArrayList<>(host.notes());
        all.sort((a, b) -> style != SideStyles.JOURNAL && a.pinned != b.pinned ? (a.pinned ? -1 : 1) : Long.compare(b.timestamp, a.timestamp));
        String q = query.getText().toString().trim().toLowerCase(Locale.ROOT);
        StringBuilder key = new StringBuilder(q).append(LocalDay.now());
        for (MainActivity.NoteInfo n : all)
            key.append('|').append(n.id).append(n.timestamp).append(n.pinned).append(n.text.hashCode());
        if (key.toString().equals(shown))
            return;
        shown = key.toString();
        long newest = 0;
        for (MainActivity.NoteInfo n : all)
            newest = Math.max(newest, n.timestamp);
        headNote.setText(all.isEmpty() ? "Nothing written yet" : "Last written " + (DateUtils.isToday(newest) ? "at " + date(newest)
                : DateUtils.isToday(newest + DateUtils.DAY_IN_MILLIS) ? "yesterday" : "on " + date(newest)));
        glass.setVisibility(all.isEmpty() ? GONE : VISIBLE);
        if (write != null) {
            find.setVisibility(all.isEmpty() ? GONE : VISIBLE);
            write.setVisibility(all.isEmpty() ? GONE : VISIBLE);
            index.removeAllViews();
        }
        cards.removeAllViews();
        if (all.isEmpty()) {
            cards.addView(message("note", "A blank page", "Ideas, lists, things to remember. They are saved as you write.",
                    "Write a note", () -> edit(null)), lp(MATCH, 0, 1f, dp(24), 0, dp(24), dp(40)));
            return;
        }
        List<MainActivity.NoteInfo> found = new ArrayList<>();
        for (MainActivity.NoteInfo n : all)
            if (q.isEmpty() || n.text.toLowerCase(Locale.ROOT).contains(q))
                found.add(n);
        if (found.isEmpty())
            cards.addView(label("No note with these words.", 15f, sub), lp(MATCH, WRAP, 0, dp(24), dp(16), dp(24), 0));
        else if (style == SideStyles.INDEX)
            archive(found);
        else if (style == SideStyles.JOURNAL)
            diary(found);
        else if (style == SideStyles.READER)
            cards.addView(reader = new Reader(found), lp(MATCH, 0, 1f, 0, 0, 0, 0));
        else
            columns(found);
    }

    /** Title and text of a note; a long first line is text, not a title. */
    private static String[] parts(MainActivity.NoteInfo n) {
        String s = n.text.trim();
        int cut = s.indexOf('\n');
        String first = cut > 0 ? s.substring(0, cut).trim() : s, rest = cut > 0 ? s.substring(cut).trim() : "";
        return !rest.isEmpty() && first.length() <= 60 ? new String[] { first, rest } : new String[] { "", s };
    }

    private void open(View v, MainActivity.NoteInfo n) {
        v.setOnClickListener(x -> edit(n));
        v.setOnLongClickListener(x -> {
            n.pinned = !n.pinned;
            host.notesChanged();
            shown = null;
            refresh();
            return true;
        });
    }

    private TextView lines(String s, float sp, int color, int most, float gap) {
        TextView t = label(s, sp, color);
        t.setMaxLines(most);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        t.setLineSpacing(0, gap);
        return t;
    }

    // ── Cards ───────────────────────────────────────────────────────────────

    private void columns(List<MainActivity.NoteInfo> all) {
        LinearLayout r = row();
        r.setGravity(Gravity.TOP);
        r.setClipChildren(false);
        LinearLayout[] cols = new LinearLayout[flat() ? Math.max(2, Math.min(all.size(), columns(0.7f, 285f))) : 2];
        for (int i = 0; i < cols.length; i++) {
            (cols[i] = column()).setClipChildren(false);
            r.addView(cols[i], lp(0, WRAP, 1f, i == 0 ? 0 : dp(10), 0, 0, 0));
        }
        float[] tall = new float[cols.length];
        for (MainActivity.NoteInfo n : all) {
            int c = 0;
            for (int i = 1; i < cols.length; i++)
                if (tall[i] < tall[c])
                    c = i;
            cols[c].addView(card(n), lp(MATCH, WRAP, 0, 0, 0, 0, dp(10)));
            tall[c] += 3f + Math.min(9, n.text.length() / 19f + n.text.split("\n", 10).length);
        }
        cards.addView(r, lp(MATCH, WRAP, 0, dp(18), dp(4), dp(18), 0));
    }

    private View card(MainActivity.NoteInfo n) {
        LinearLayout c = column();
        c.setPadding(dp(16), dp(16), dp(16), dp(14));
        raise(c, pressable(panel(n.pinned ? tint(accent, 0.2f) : card, 18), 18));
        String[] s = parts(n);
        if (!s[0].isEmpty()) {
            TextView t = strong(s[0], 17f, text);
            t.setMaxLines(2);
            t.setEllipsize(android.text.TextUtils.TruncateAt.END);
            c.addView(t, lp(MATCH, WRAP, 0, 0, 0, 0, dp(7)));
        }
        c.addView(lines(s[1], s[0].isEmpty() ? 16.5f : 15f, s[0].isEmpty() ? text : sub, 8, 1.24f));
        LinearLayout f = row();
        f.addView(label(date(n.timestamp), 13f, faint), lp(0, WRAP, 1f, 0, 0, 0, 0));
        if (n.pinned)
            f.addView(icon("pin", link, 15, 15, "Pinned", null));
        c.addView(f, lp(MATCH, WRAP, 0, 0, dp(12), 0, 0));
        open(c, n);
        return c;
    }

    // ── Index ───────────────────────────────────────────────────────────────

    private void archive(List<MainActivity.NoteInfo> all) {
        FrameLayout pile = new FrameLayout(getContext());
        int step = dp(78), tab = dp(31);
        for (int i = 0; i < all.size(); i++) {
            MainActivity.NoteInfo n = all.get(i);
            boolean last = i == all.size() - 1;
            String[] s = parts(n);
            LinearLayout c = column();
            Folder back = new Folder(n.pinned ? solid(accent, 0.22f) : solid(tone(new int[] { 3, 1, 4, 2 }[i % 4]), 0.13f),
                    new float[] { 0f, 0.34f, 0.67f, 0.1f, 0.44f, 0.2f, 0.57f }[i % 7], tab, last);
            c.setBackground(back);
            c.setPadding(0, 0, 0, dp(18));
            LinearLayout tabs = row();
            View before = new View(getContext());
            tabs.addView(before, lp(0, 1, back.at, 0, 0, 0, 0));
            TextView when = single(label(date(n.timestamp), 13.5f, sub));
            when.setGravity(Gravity.CENTER);
            tabs.addView(when, lp(0, MATCH, 0.33f, 0, 0, 0, 0));
            tabs.addView(new View(getContext()), lp(0, 1, 0.67f - back.at, 0, 0, 0, 0));
            c.addView(tabs, lp(MATCH, tab, 0, 0, 0, 0, 0));
            LinearLayout h = row();
            h.addView(single(strong(s[0].isEmpty() ? s[1].replace('\n', ' ') : s[0], 16.5f, text)),
                    lp(0, WRAP, 1f, 0, 0, dp(10), 0));
            if (n.pinned)
                h.addView(icon("pin", text, 16, 16, "Pinned", null));
            c.addView(h, lp(MATCH, dp(46), 0, dp(18), 0, dp(18), 0));
            if (last) {
                // The card in front shows its text, and closes the box below.
                if (!s[0].isEmpty() || s[1].length() > 30)
                    c.addView(lines(s[1], 15.5f, sub, 12, 1.3f), lp(MATCH, WRAP, 0, dp(18), 0, dp(18), 0));
                c.setMinimumHeight(dp(230));
            }
            open(c, n);
            LayoutParams p = new LayoutParams(MATCH, last ? WRAP : step + tab + dp(24));
            p.topMargin = i * step;
            pile.addView(c, p);
        }
        cards.addView(pile, lp(MATCH, WRAP, 0, dp(18), dp(6), dp(18), 0));
    }

    /** An archive card: a tab, and the card below it. */
    private final class Folder extends android.graphics.drawable.Drawable {
        final float at;
        private final int tab;
        private final android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.Path shape = new android.graphics.Path();
        private final int color;

        private final boolean last;

        Folder(int color, float at, int tab, boolean last) {
            this.last = last;
            this.color = color;
            this.at = at;
            this.tab = tab;
        }

        @Override
        protected void onBoundsChange(android.graphics.Rect b) {
            float r = Math.min(host.corner(13), tab * 0.45f), l = b.width() * at, e = l + b.width() * 0.33f;
            shape.rewind();
            shape.addRoundRect(0, tab, b.width(), last ? b.height() - 1 : b.height() + r, r, r, android.graphics.Path.Direction.CW);
            android.graphics.Path top = new android.graphics.Path();
            top.addRoundRect(l, 0, e, tab + 2 * r, r, r, android.graphics.Path.Direction.CW);
            shape.op(top, android.graphics.Path.Op.UNION);
            if (at == 0f || e >= b.width() - 1) {
                // Flush with the side: no notch where the two meet.
                top.rewind();
                top.addRect(at == 0f ? 0 : b.width() - r, tab - r, at == 0f ? r : b.width(), tab + r,
                        android.graphics.Path.Direction.CW);
                shape.op(top, android.graphics.Path.Op.UNION);
            }
        }

        @Override
        public void draw(android.graphics.Canvas c) {
            int save = c.save();
            c.clipRect(getBounds());
            c.translate(getBounds().left, getBounds().top);
            // A soft edge on the card behind, made of a few thin lines.
            p.setStyle(android.graphics.Paint.Style.STROKE);
            for (int i = 4; i > 0; i--) {
                p.setStrokeWidth(i * 2.4f * d);
                p.setColor(0x0D000000);
                c.drawPath(shape, p);
            }
            p.setStyle(android.graphics.Paint.Style.FILL);
            p.setColor(color);
            c.drawPath(shape, p);
            p.setStyle(android.graphics.Paint.Style.STROKE);
            p.setStrokeWidth(Math.max(1f, 0.75f * d));
            p.setColor(alpha(text, 0x14));
            c.drawPath(shape, p);
            c.restoreToCount(save);
        }

        @Override
        public void setAlpha(int a) {
        }

        @Override
        public void setColorFilter(android.graphics.ColorFilter f) {
        }

        @Override
        public int getOpacity() {
            return android.graphics.PixelFormat.TRANSLUCENT;
        }
    }

    // ── Reader ──────────────────────────────────────────────────────────────

    /** One note as large as the page; its neighbours look in at the sides. */
    private final class Reader extends LinearLayout {
        private final List<MainActivity.NoteInfo> all;
        private final FrameLayout stage;
        private final LinearLayout names;
        private final android.widget.HorizontalScrollView strip;
        private final java.util.Map<Integer, View> pages = new java.util.HashMap<>();
        private int at = 0;
        private float x0, y0, from, pos; // pos: the page in the middle, with fractions
        private boolean drags = false;
        private android.view.VelocityTracker speed;
        private android.animation.ValueAnimator run;

        Reader(List<MainActivity.NoteInfo> all) {
            super(SideNotesPage.this.getContext());
            this.all = all;
            setOrientation(VERTICAL);
            setClipChildren(false);
            stage = new FrameLayout(getContext()) {
                @Override
                public boolean onInterceptTouchEvent(android.view.MotionEvent e) {
                    return drag(e);
                }

                @SuppressLint("ClickableViewAccessibility")
                @Override
                public boolean onTouchEvent(android.view.MotionEvent e) {
                    drag(e);
                    return true;
                }

                @Override
                protected void onSizeChanged(int w, int h, int ow, int oh) {
                    post(Reader.this::place);
                }
            };
            stage.setClipChildren(false);
            addView(stage, lp(MATCH, 0, 1f, 0, dp(2), 0, 0));
            strip = new android.widget.HorizontalScrollView(getContext());
            strip.setHorizontalScrollBarEnabled(false);
            strip.setClipToPadding(false);
            strip.setPadding(dp(18), 0, dp(10), 0);
            if (index != null) {
                names = column();
                index.addView(names, new LayoutParams(MATCH, WRAP));
            } else {
                names = row();
                strip.addView(names, new LayoutParams(WRAP, WRAP));
                addView(strip, lp(MATCH, WRAP, 0, 0, dp(16), 0, 0));
            }
            for (int i = 0; i < all.size(); i++)
                if (all.get(i).id.equals(reading))
                    at = i;
            pos = at;
            land();
        }

        private float step() {
            return stage.getWidth() - dp(36) + dp(12);
        }

        private void go(int to, float v) {
            to = Math.max(0, Math.min(all.size() - 1, to));
            if (run != null)
                run.cancel();
            run = android.animation.ValueAnimator.ofFloat(pos, to);
            float way = Math.abs(to - pos);
            run.setDuration(Math.round(Math.max(110, Math.min(280, 280 * Math.min(1f, way) - Math.abs(v) * 0.03f))));
            run.setInterpolator(new android.view.animation.DecelerateInterpolator(1.8f));
            run.addUpdateListener(a -> {
                pos = (float) a.getAnimatedValue();
                place();
            });
            run.start();
            if (to != at) {
                at = to;
                land();
            }
        }

        /** The note in the middle has changed. */
        private void land() {
            reading = all.get(at).id;
            // At the ends the finger goes on to the home.
            stage.setTag(R.id.tag_own_swipe, (at > 0 ? 1 : 0) | (at < all.size() - 1 ? 2 : 0));
            names.removeAllViews();
            for (int i = 0; i < all.size(); i++) {
                final int k = i;
                String[] s = parts(all.get(i));
                String n = (s[0].isEmpty() ? s[1].replace('\n', ' ') : s[0]).trim();
                TextView c = chip(n.length() > 24 ? n.substring(0, 23).trim() + "\u2026" : n, i == at, () -> go(k, 0));
                if (index != null) {
                    c.setGravity(Gravity.CENTER_VERTICAL);
                    c.setEllipsize(android.text.TextUtils.TruncateAt.END);
                    c.setLayoutParams(lp(MATCH, dp(40), 0, 0, 0, 0, dp(6)));
                }
                names.addView(c);
            }
            if (index != null) {
                index.post(() -> {
                    View c = names.getChildAt(at);
                    if (c != null)
                        index.smoothScrollTo(0, c.getTop() - (index.getHeight() - c.getHeight()) / 2);
                });
                place();
                return;
            }
            strip.post(() -> {
                View c = names.getChildAt(at);
                if (c != null)
                    strip.smoothScrollTo(c.getLeft() - (strip.getWidth() - c.getWidth()) / 2 + dp(18), 0);
            });
            place();
        }

        /** Only the page in the middle and the one on each side exist. */
        private void place() {
            if (stage.getWidth() == 0)
                return;
            int near = Math.round(pos);
            java.util.Iterator<java.util.Map.Entry<Integer, View>> it = pages.entrySet().iterator();
            while (it.hasNext()) {
                java.util.Map.Entry<Integer, View> e = it.next();
                if (Math.abs(e.getKey() - near) > 1) {
                    stage.removeView(e.getValue());
                    it.remove();
                }
            }
            for (int i = Math.max(0, near - 1); i <= Math.min(all.size() - 1, near + 1); i++) {
                View v = pages.get(i);
                if (v == null) {
                    pages.put(i, v = sheet(all.get(i)));
                    FrameLayout.LayoutParams f = new FrameLayout.LayoutParams(MATCH, MATCH);
                    f.setMargins(dp(18), dp(4), dp(18), dp(4));
                    stage.addView(v, f);
                }
                float off = i - pos, side = Math.min(1f, Math.abs(off));
                v.setTranslationX(off * step());
                v.setScaleX(1f - 0.05f * side);
                v.setScaleY(1f - 0.05f * side);
                v.setAlpha(1f - 0.35f * side);
            }
        }

        private View sheet(MainActivity.NoteInfo n) {
            LinearLayout c = raise(column(), panel(n.pinned ? tint(accent, 0.2f) : card, 22));
            c.setPadding(dp(flat() && large() ? 44 : 24), dp(20), dp(flat() && large() ? 44 : 24), dp(20));
            LinearLayout h = row();
            h.addView(label(date(n.timestamp), 14f, sub), lp(0, WRAP, 1f, 0, 0, 0, 0));
            android.widget.ImageView pinned = icon("pin", n.pinned ? link : faint, 19, 40, n.pinned ? "Unpin" : "Pin",
                    () -> {
                        n.pinned = !n.pinned;
                        host.notesChanged();
                        shown = null;
                        refresh();
                    });
            h.addView(pinned, lp(dp(40), dp(40), 0, 0, 0, dp(-10), 0));
            c.addView(h);
            String[] s = parts(n);
            ScrollView all = new ScrollView(getContext());
            all.setVerticalScrollBarEnabled(false);
            all.setFillViewport(true);
            LinearLayout words = column();
            if (!s[0].isEmpty()) {
                TextView t = strong(s[0], 33f, text);
                t.setLetterSpacing(-0.02f);
                t.setLineSpacing(0, 1.04f);
                words.addView(t, lp(MATCH, WRAP, 0, 0, dp(10), 0, dp(14)));
            }
            // A thought in a few words stands large on its page.
            TextView t = label(s[1], s[0].isEmpty() && s[1].length() < 90 ? 27f : 18.5f, text);
            t.setLineSpacing(0, 1.36f);
            words.addView(t, lp(MATCH, WRAP, 0, 0, s[0].isEmpty() ? dp(10) : 0, 0, dp(12)));
            words.setOnClickListener(v -> edit(n));
            all.addView(words, new FrameLayout.LayoutParams(MATCH, WRAP));
            c.addView(all, lp(MATCH, 0, 1f, 0, 0, 0, 0));
            LinearLayout keys = row();
            keys.addView(wordKey("Edit", true, () -> edit(n)), lp(WRAP, dp(44), 0, 0, 0, dp(10), 0));
            keys.addView(wordKey("Share", false, () -> host.open(Intent.createChooser(new Intent(Intent.ACTION_SEND)
                    .setType("text/plain").putExtra(Intent.EXTRA_TEXT, n.text), null))), lp(WRAP, dp(44), 0, 0, 0, 0, 0));
            keys.addView(new View(getContext()), lp(0, 1, 1f, 0, 0, 0, 0));
            keys.addView(icon("trash", sub, 21, 44, "Delete", () -> delete(n)));
            c.addView(keys, lp(MATCH, WRAP, 0, 0, dp(12), 0, 0));
            return c;
        }

        private boolean drag(android.view.MotionEvent e) {
            switch (e.getActionMasked()) {
                case android.view.MotionEvent.ACTION_DOWN:
                    x0 = e.getX();
                    y0 = e.getY();
                    drags = false;
                    if (run != null && run.isRunning()) {
                        run.cancel();
                        drags = true;
                    }
                    from = pos;
                    if (speed != null)
                        speed.recycle();
                    speed = android.view.VelocityTracker.obtain();
                    speed.addMovement(e);
                    return drags;
                case android.view.MotionEvent.ACTION_MOVE:
                    if (speed != null)
                        speed.addMovement(e);
                    float dx = e.getX() - x0, dy = e.getY() - y0;
                    if (!drags && Math.abs(dx) > android.view.ViewConfiguration.get(getContext()).getScaledTouchSlop()
                            && Math.abs(dx) > Math.abs(dy) * 1.2f) {
                        drags = true;
                        x0 = e.getX();
                        dx = 0;
                        stage.getParent().requestDisallowInterceptTouchEvent(true);
                    }
                    if (drags) {
                        float p = from - dx / step(), last = all.size() - 1;
                        pos = p < 0 ? p * 0.3f : p > last ? last + (p - last) * 0.3f : p;
                        place();
                    }
                    return drags;
                case android.view.MotionEvent.ACTION_UP:
                case android.view.MotionEvent.ACTION_CANCEL:
                    if (drags) {
                        float v = 0;
                        if (speed != null) {
                            speed.computeCurrentVelocity(1000);
                            v = speed.getXVelocity();
                        }
                        int start = Math.round(from);
                        go(Math.abs(v) > 500 * d ? start + (v < 0 ? 1 : -1) : Math.round(pos), v / d);
                    }
                    drags = false;
                    if (speed != null)
                        speed.recycle();
                    speed = null;
                    return false;
                default:
                    return drags;
            }
        }
    }

    // ── Journal ─────────────────────────────────────────────────────────────

    private void diary(List<MainActivity.NoteInfo> all) {
        String day = null, month = null;
        java.text.SimpleDateFormat key = new java.text.SimpleDateFormat("yyyyMMdd", Locale.US),
                months = new java.text.SimpleDateFormat("MMMM yyyy", Locale.ENGLISH),
                number = new java.text.SimpleDateFormat("d", Locale.ENGLISH),
                name = new java.text.SimpleDateFormat("EEE", Locale.ENGLISH);
        for (MainActivity.NoteInfo n : all) {
            java.util.Date at = new java.util.Date(n.timestamp);
            boolean newMonth = !months.format(at).equals(month), newDay = !key.format(at).equals(day);
            month = months.format(at);
            day = key.format(at);
            if (newMonth)
                cards.addView(strong(month, 15f, sub),
                        lp(MATCH, WRAP, 0, dp(24), dp(cards.getChildCount() == 0 ? 6 : 22), dp(24), dp(10)));
            cards.addView(rule(), lp(MATCH, Math.max(1, dp(1)), 0, dp(newDay || newMonth ? 18 : 88), 0, dp(18), 0));
            LinearLayout r = row();
            r.setGravity(Gravity.TOP);
            LinearLayout when = column();
            if (newDay) {
                TextView big = label(number.format(at), 32f, text);
                big.setTypeface(weight(300));
                when.addView(big);
                when.addView(label(name.format(at), 14f, sub), lp(WRAP, WRAP, 0, 0, dp(3), 0, 0));
            }
            r.addView(when, lp(dp(66), WRAP, 0, 0, 0, 0, 0));
            LinearLayout c = column();
            String[] s = parts(n);
            LinearLayout h = row();
            if (!s[0].isEmpty() || s[1].length() <= 60) {
                TextView t = strong(s[0].isEmpty() ? s[1] : s[0], 18f, text);
                t.setMaxLines(2);
                t.setEllipsize(android.text.TextUtils.TruncateAt.END);
                h.addView(t, lp(0, WRAP, 1f, 0, 0, dp(8), 0));
            } else
                h.addView(lines(s[1], 16f, text, 4, 1.28f), lp(0, WRAP, 1f, 0, 0, dp(8), 0));
            if (n.pinned)
                h.addView(icon("pin", link, 16, 16, "Pinned", null));
            c.addView(h);
            if (!s[0].isEmpty())
                c.addView(lines(s[1].replaceAll("\\s*\n\\s*", ", "), 15f, sub, 3, 1.35f),
                        lp(MATCH, WRAP, 0, 0, dp(7), 0, 0));
            r.addView(c, lp(0, WRAP, 1f, 0, dp(6), 0, 0));
            r.setPadding(dp(22), dp(14), dp(22), dp(18));
            r.setBackground(pressable(null, 0));
            open(r, n);
            cards.addView(r);
        }
    }

    private static final class LocalDay {
        static long now() {
            return java.time.LocalDate.now().toEpochDay();
        }
    }

    private String date(long at) {
        if (DateUtils.isToday(at))
            return android.text.format.DateFormat.getTimeFormat(getContext()).format(new java.util.Date(at));
        if (DateUtils.isToday(at + DateUtils.DAY_IN_MILLIS))
            return "Yesterday";
        boolean old = System.currentTimeMillis() - at > 300 * DateUtils.DAY_IN_MILLIS;
        return new java.text.SimpleDateFormat(old ? "d MMM yyyy" : "d MMM", Locale.ENGLISH)
                .format(new java.util.Date(at));
    }

    // ── Editor ──────────────────────────────────────────────────────────────

    private void edit(MainActivity.NoteInfo n) {
        hideKeyboard();
        fresh = n == null;
        stored = fresh ? "" : n.text;
        MainActivity.NoteInfo open = fresh
                ? new MainActivity.NoteInfo(UUID.randomUUID().toString(), System.currentTimeMillis(), "") : n;
        editing = null; // the watcher must not see the first text as an edit
        body.setText(stored);
        body.setSelection(body.length());
        editing = open;
        showPin();
        showStamp();
        editor.setVisibility(VISIBLE);
        editor.setAlpha(0f);
        editor.setTranslationY(dp(24));
        editor.animate().alpha(1f).translationY(0f).setDuration(170).start();
        paper.scrollTo(0, 0);
        invalidate();
        if (fresh)
            showKeyboard(body);
    }

    private void showPin() {
        if (editing != null) {
            pin.setImageDrawable(new Glyph("pin", editing.pinned ? accent : faint, d));
            pin.setContentDescription(editing.pinned ? "Unpin" : "Pin");
        }
    }

    private void showStamp() {
        int n = body.length();
        stamp.setText((fresh || editing == null ? "New note" : date(editing.timestamp)) + " \u00b7 " + n
                + (n == 1 ? " character" : " characters"));
    }

    private void store() {
        removeCallbacks(save);
        if (editing == null || body == null)
            return;
        String s = body.getText().toString();
        if (s.equals(stored) || fresh && s.trim().isEmpty())
            return;
        if (fresh) {
            editing.text = s;
            editing.timestamp = System.currentTimeMillis();
            fresh = false;
            host.restoreNote(editing);
        } else if (!s.trim().isEmpty())
            host.storeNote(editing, s);
        else
            return; // emptied: decided when the page is closed
        stored = s;
    }

    private void close() {
        store();
        MainActivity.NoteInfo n = editing;
        boolean emptied = n != null && !fresh && body.getText().toString().trim().isEmpty();
        editing = null;
        hideKeyboard();
        editor.animate().alpha(0f).translationY(dp(24)).setDuration(140)
                .withEndAction(() -> {
                    if (editing == null)
                        editor.setVisibility(GONE);
                }).start();
        if (emptied)
            delete(n);
        shown = null;
        refresh();
        invalidate();
    }

    private void delete(MainActivity.NoteInfo n) {
        host.removeNote(n);
        removed = n;
        undo.setVisibility(VISIBLE);
        removeCallbacks(hideUndo);
        postDelayed(hideUndo, 6000L);
        shown = null;
        refresh();
    }

    private static final class Watch implements TextWatcher {
        private final Runnable run;

        Watch(Runnable run) {
            this.run = run;
        }

        @Override
        public void beforeTextChanged(CharSequence s, int a, int b, int c) {
        }

        @Override
        public void onTextChanged(CharSequence s, int a, int b, int c) {
        }

        @Override
        public void afterTextChanged(Editable e) {
            run.run();
        }
    }
}
