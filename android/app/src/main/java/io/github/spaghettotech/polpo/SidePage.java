package io.github.spaghettotech.polpo;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.HashMap;

/** One full-screen side screen: colours, type, icons and life cycle. */
@SuppressLint("ViewConstructor")
abstract class SidePage extends FrameLayout {

    static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT, WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;

    static SidePage create(int kind, Context c, SideScreens.Host host, int side) {
        switch (kind) {
            case SideScreens.MUSIC:
                return new SideMusicPage(c, host, side);
            case SideScreens.NOTIFICATIONS:
                return new SideNotificationsPage(c, host, side);
            case SideScreens.SEARCH:
                return new SideSearchPage(c, host, side);
            case SideScreens.WEATHER:
                return new SideWeatherPage(c, host, side);
            case SideScreens.CALENDAR:
                return new SideCalendarPage(c, host, side);
            default:
                return new SideNotesPage(c, host, side);
        }
    }

    final SideScreens.Host host;
    /** +1 lies on the right of the home, -1 on its left. */
    final int side;
    final float d;
    boolean awake = false;
    int top, bottom, ime, leftEdge, rightEdge;

    SideSurface surface;
    int bg, text, sub, faint, line, card, accent, onAccent, link;
    Typeface face;

    SidePage(Context c, SideScreens.Host host, int side) {
        super(c);
        this.host = host;
        this.side = side;
        d = getResources().getDisplayMetrics().density;
        setClickable(true); // nothing falls through to the home
        setWillNotDraw(false);
    }

    /** Creates the views from scratch with the current colours. */
    final void rebuild() {
        text = host.text() | 0xFF000000;
        surface = host.surface(side < 0 ? 0 : 1);
        bg = surface.color;
        if (contrast(text, bg) < 3f)
            text = luminance(bg) > 0.4f ? 0xFF15171B : 0xFFF2F4F8;
        accent = host.accent() | 0xFF000000;
        if (contrast(accent, bg) < 2.2f)
            accent = text;
        link = accent; // the accent, as dark or light as small type needs
        for (int i = 0; i < 8 && contrast(link, bg) < 4f; i++)
            link = mix(link, text, 0.18f);
        onAccent = luminance(accent) > 0.36f ? 0xFF0B0D12 : Color.WHITE;
        // Secondary inks are mixed, not transparent: they stay readable.
        sub = mix(bg, text, 0.68f);
        faint = mix(bg, text, 0.40f);
        // On a picture they let it through, like the cards on the windows.
        line = surface.plain() ? mix(bg, text, 0.13f) : alpha(text, 0x2B);
        card = surface.plain() ? mix(bg, text, 0.075f) : alpha(text, 0x1A);
        if (surface.raw != null) { // the person's own picture: more ink, and sheets of glass in the colour of the theme
            sub = mix(bg, text, 0.80f);
            faint = mix(bg, text, 0.52f);
            card = alpha(pure(), 0x70);
        }
        face = host.face();
        setBackground(surface.drawable());
        above = null;
        removeAllViews();
        build();
        applyInsets();
        refresh();
    }

    /** The wallpaper behind the glass changed; the views stay. */
    final void repaint() {
        if (surface == null || surface.plain())
            return;
        SideSurface now = host.surface(side < 0 ? 0 : 1);
        if (now.raw != null && now.image == surface.image)
            return;
        if (now.raw != surface.raw) {
            rebuild(); // the parts of the page took the picture too
            return;
        }
        // On the display a moving wallpaper only counts when the text needs it.
        if (now.plain() || (awake ? contrast(text, now.color) < 3.5f
                : contrast(now.color, surface.color) > 1.25f)) {
            rebuild(); // another brightness needs other inks
            return;
        }
        surface = now;
        setBackground(now.drawable());
        above = null;
        repainted();
        invalidate();
    }

    /** A page made before the first blurred frame of the wallpaper takes it now. */
    final void catchUp() {
        if (surface != null && surface.seeThrough() && GlassEffect.enabled && GlassEffect.hasBackdrop())
            rebuild();
    }

    /** Sheets that cover the screen take the surface again. */
    void repainted() {
    }

    /** False while the screen is on its way: nothing in it moves then. */
    void still(boolean on) {
    }

    abstract void build();

    /** Shows the current data. Called often: cheap when nothing changed. */
    abstract void refresh();

    void applyInsets() {
    }

    void onWake() {
    }

    void onSleep() {
    }

    void release() {
    }

    /** Back inside the screen; false when there is nothing to leave. */
    boolean back() {
        return false;
    }

    final void wake() {
        awake = true;
        refresh();
        onWake();
    }

    final void sleep() {
        awake = false;
        hideKeyboard();
        onSleep();
    }

    /** On its side the parts of a page stand beside each other. */
    final boolean flat() {
        android.content.res.Configuration c = getResources().getConfiguration();
        return c.screenWidthDp > c.screenHeightDp * 1.15f;
    }

    /** True when the page paints up to the edges of the screen by itself. */
    boolean toTheEdges() {
        return false;
    }

    /** The widest a column of text and cards gets; the rest stays free at its sides. */
    int widest() {
        return dp(flat() ? 1220 : 680);
    }

    /** Two parts beside each other, the left one with its share of the width; the space between is that of the cards. */
    final LinearLayout pair(View left, View right, float share) {
        LinearLayout r = new LinearLayout(getContext());
        r.setBaselineAligned(false);
        r.setClipChildren(false);
        r.addView(left, lp(0, MATCH, share, 0, 0, 0, 0));
        r.addView(right, lp(0, MATCH, 1f - share, dp(-16), 0, 0, 0));
        return r;
    }

    /** How many columns of about this width fit in a share of a wide page. */
    final int columns(float share, float each) {
        android.content.res.Configuration c = getResources().getConfiguration();
        return Math.max(1, Math.round(Math.min(c.screenWidthDp - 40, 1220) * share / each));
    }

    /** A wide screen with room above and below too. */
    final boolean large() {
        return getResources().getConfiguration().smallestScreenWidthDp >= 600;
    }

    @Override
    protected void onMeasure(int ws, int hs) {
        boolean all = toTheEdges();
        int w = MeasureSpec.getSize(ws), free = all ? 0 : Math.max(0, w - leftEdge - rightEdge - widest()) / 2;
        int l = all ? 0 : leftEdge + free, r = all ? 0 : rightEdge + free;
        if (getPaddingLeft() != l || getPaddingRight() != r)
            setPadding(l, 0, r, 0);
        super.onMeasure(ws, hs);
    }

    final void setInsets(int top, int bottom, int ime, int leftEdge, int rightEdge) {
        if (this.leftEdge != leftEdge || this.rightEdge != rightEdge) {
            this.leftEdge = leftEdge;
            this.rightEdge = rightEdge;
            requestLayout();
        } else if (this.top == top && this.bottom == bottom && this.ime == ime)
            return;
        this.top = top;
        this.bottom = bottom;
        this.ime = ime;
        applyInsets();
        invalidate();
    }

    /** Free height below: the keyboard, or the system bar. */
    int foot() {
        return Math.max(ime > bottom ? ime : 0, bottom + dp(12));
    }

    @Override
    protected void dispatchDraw(Canvas c) {
        super.dispatchDraw(c);
        if (veiled())
            veil(c);
    }

    /** Bright behind the status bar / behind the navigation bar. */
    boolean brightTop() {
        return luminance(bg) > 0.4f;
    }

    boolean brightBottom() {
        return luminance(bg) > 0.4f;
    }

    /** Scrolled content fades out below the system bars. */
    boolean veiled() {
        return true;
    }

    private final Paint veilPaint = new Paint();
    private android.graphics.Shader above, under;
    private int veilKey;

    private void veil(Canvas c) {
        if (surface == null || surface.seeThrough())
            return;
        float soft = 14 * d, h = getHeight(), low = h - foot();
        if (surface.live) {
            surface.veil(c, getWidth(), getHeight(), 0, top + soft, soft, true);
            surface.veil(c, getWidth(), getHeight(), low - soft, h, soft, false);
            return;
        }
        int key = java.util.Arrays.hashCode(new int[] { bg, top, getHeight(), foot() });
        if (above == null || key != veilKey) {
            veilKey = key;
            above = surface.fade(getWidth(), getHeight(), top, top + soft, true);
            under = surface.fade(getWidth(), getHeight(), low - soft, low, false);
        }
        veilPaint.setShader(above);
        c.drawRect(0, 0, getWidth(), top + soft, veilPaint);
        veilPaint.setShader(under);
        c.drawRect(0, low - soft, getWidth(), h, veilPaint);
    }

    // ── Small parts ─────────────────────────────────────────────────────────

    /** The surface again, for a sheet as large as the screen. */
    final Drawable cover() {
        return surface.seeThrough() ? new android.graphics.drawable.ColorDrawable(bg) : surface.drawable();
    }

    final int dp(float v) {
        return Math.round(v * d);
    }

    final TextView label(CharSequence s, float sp, int color) {
        TextView v = new TextView(getContext());
        v.setText(s);
        v.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        v.setTextColor(color);
        v.setTypeface(face);
        v.setIncludeFontPadding(false);
        return v;
    }

    final TextView strong(CharSequence s, float sp, int color) {
        TextView v = label(s, sp, color);
        v.setTypeface(weight(600));
        return v;
    }

    /** One line that ends with an ellipsis. */
    static TextView single(TextView v) {
        v.setSingleLine(true);
        v.setEllipsize(TextUtils.TruncateAt.END);
        return v;
    }

    final Typeface weight(int w) {
        if (Build.VERSION.SDK_INT >= 28)
            return Typeface.create(face, w, false);
        return w >= 600 ? Typeface.create(face, Typeface.BOLD) : face;
    }

    final LinearLayout column() {
        LinearLayout v = new LinearLayout(getContext());
        v.setOrientation(LinearLayout.VERTICAL);
        return v;
    }

    final LinearLayout row() {
        LinearLayout v = new LinearLayout(getContext());
        v.setGravity(Gravity.CENTER_VERTICAL);
        v.setBaselineAligned(false);
        return v;
    }

    static LinearLayout.LayoutParams lp(int w, int h, float weight, int l, int t, int r, int b) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(w, h, weight);
        p.setMargins(l, t, r, b);
        return p;
    }

    final GradientDrawable fill(int color, int cornerDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(host.corner(cornerDp));
        return g;
    }

    final Drawable pressable(Drawable base, int cornerDp) {
        return new RippleDrawable(ColorStateList.valueOf(alpha(text, 0x26)), base, fill(0xFFFFFFFF, cornerDp));
    }

    /** A line icon with a full-size touch target. */
    final ImageView icon(String name, int color, float sizeDp, float boxDp, String says, Runnable tap) {
        ImageView v = new ImageView(getContext());
        v.setImageDrawable(new Glyph(name, color, d));
        int pad = dp((boxDp - sizeDp) / 2f);
        v.setPadding(pad, pad, pad, pad);
        v.setLayoutParams(new LinearLayout.LayoutParams(dp(boxDp), dp(boxDp)));
        v.setContentDescription(says);
        if (tap != null) {
            v.setBackground(new RippleDrawable(ColorStateList.valueOf(alpha(text, 0x26)), null, null));
            v.setOnClickListener(x -> tap.run());
        }
        return v;
    }

    // ── The parts every style is made of ────────────────────────────────────

    /** Five tones of the theme, all between its accent, its text and its background. */
    final int tone(int i) {
        switch (Math.floorMod(i, 5)) {
            case 0:
                return accent;
            case 1:
                return mix(text, accent, 0.45f);
            case 2:
                return mix(bg, accent, 0.62f);
            case 3:
                return sub;
            default:
                return mix(bg, sub, 0.62f);
        }
    }

    /** The colour of the theme itself; over a picture of the person's own, bg is what the two give together. */
    final int pure() {
        return surface.raw != null ? surface.fill | 0xFF000000 : bg;
    }

    /** A card with a breath of a tone; lets a picture behind it through. */
    final int tint(int color, float t) {
        if (surface.raw != null)
            return alpha(mix(pure(), color, t * 0.7f), 0xA0);
        return surface.plain() ? mix(card, color, t) : alpha(mix(text, color, 0.8f), Math.round(26 + 170 * t));
    }

    /** The same card without transparency, for cards that lie on each other. */
    final int solid(int color, float t) {
        return mix(mix(pure(), text, 0.085f), color, t);
    }

    /** The ink that can be read on a colour. */
    final int inkOn(int color) {
        int dark = luminance(text) < luminance(bg) ? text : bg, light = dark == text ? bg : text;
        if (contrast(dark, color) < 3f && contrast(light, color) < 3f)
            return luminance(color) > 0.36f ? 0xFF0B0D12 : Color.WHITE;
        return contrast(dark, color) >= contrast(light, color) ? dark : light;
    }

    /** A card: its colour, a hairline and, on a plain background, a soft shadow. */
    final Drawable panel(int color, int cornerDp) {
        GradientDrawable g = fill(color, cornerDp);
        // An opaque edge on an opaque card, or the system drops its shadow.
        g.setStroke(Math.max(1, dp(0.75f)), Color.alpha(color) == 255 ? mix(color, text, 0.07f) : alpha(text, 0x14));
        return g;
    }

    final <T extends View> T raise(T v, Drawable back) {
        v.setBackground(back);
        if (surface.plain())
            v.setElevation(2.5f * d);
        return v;
    }

    final LinearLayout cardColumn(int padH, int padV) {
        LinearLayout c = raise(column(), panel(card, 18));
        c.setPadding(dp(padH), dp(padV), dp(padH), dp(padV));
        return c;
    }

    /** A square key of the header. */
    final ImageView square(String icon, String says, boolean main, Runnable tap) {
        ImageView v = icon(icon, main ? onAccent : text, 21, 42, says, tap);
        raise(v, pressable(main ? fill(accent, 13) : panel(card, 13), 13));
        v.setLayoutParams(lp(dp(42), dp(42), 0, dp(8), 0, 0, 0));
        return v;
    }

    TextView headTitle, headNote;

    /** Large title, one line below it, square keys on the right. */
    final LinearLayout head(String title, String note, View... keys) {
        LinearLayout h = row();
        LinearLayout words = column();
        headTitle = single(strong(title, 31f, text));
        headTitle.setLetterSpacing(-0.02f);
        headTitle.setAutoSizeTextTypeUniformWithConfiguration(16, 31, 1, TypedValue.COMPLEX_UNIT_SP);
        headTitle.setGravity(Gravity.CENTER_VERTICAL);
        words.addView(headTitle, lp(MATCH, dp(40), 0, 0, 0, 0, 0));
        headNote = single(label(note, 15f, sub));
        words.addView(headNote, lp(MATCH, WRAP, 0, 0, dp(1), 0, 0));
        if (flat()) {
            // In the narrow part at the left the keys go below the words.
            h.setOrientation(LinearLayout.VERTICAL);
            h.setGravity(Gravity.START);
            h.addView(words, lp(MATCH, WRAP, 0, 0, 0, 0, 0));
            LinearLayout r = row();
            r.setClipChildren(false);
            for (View k : keys) {
                ((LinearLayout.LayoutParams) k.getLayoutParams()).setMargins(0, 0, dp(8), 0);
                r.addView(k);
            }
            h.setClipChildren(false);
            if (keys.length > 0)
                h.addView(r, lp(WRAP, WRAP, 0, 0, dp(16), 0, 0));
            h.setPadding(dp(18), 0, dp(18), 0);
            return h;
        }
        h.addView(words, lp(0, WRAP, 1f, 0, 0, dp(6), 0));
        for (View k : keys)
            h.addView(k);
        h.setPadding(dp(22), 0, dp(18), 0);
        return h;
    }

    interface Pick {
        void at(int index);
    }

    /** One of a few, side by side in one card. */
    final LinearLayout segments(String[] names, int on, Pick pick) {
        LinearLayout r = raise(row(), panel(card, 14));
        r.setPadding(dp(4), dp(4), dp(4), dp(4));
        for (int i = 0; i < names.length; i++) {
            final int k = i;
            boolean now = i == on;
            TextView t = single(now ? strong(names[i], 14f, text) : label(names[i], 14f, sub));
            t.setGravity(Gravity.CENTER);
            t.setPadding(dp(4), 0, dp(4), 0);
            t.setBackground(pressable(now ? fill(alpha(text, 0x1F), 11) : null, 11));
            t.setSelected(now);
            t.setOnClickListener(v -> pick.at(k));
            // Longer names get more of the width.
            r.addView(t, lp(0, dp(38), 3f + names[i].length(), 0, 0, 0, 0));
        }
        return r;
    }

    /** A filled or quiet key with a word on it. */
    final TextView wordKey(String s, boolean main, Runnable tap) {
        TextView v = single(strong(s, 14f, main ? onAccent : text));
        v.setGravity(Gravity.CENTER);
        v.setPadding(dp(17), 0, dp(17), 0);
        v.setBackground(pressable(fill(main ? accent : alpha(text, 0x1A), 11), 11));
        v.setOnClickListener(x -> tap.run());
        return v;
    }

    final TextView chip(String s, boolean on, Runnable tap) {
        TextView v = label(s, 13f, on ? bg : sub);
        v.setTypeface(weight(on ? 600 : 500));
        v.setGravity(Gravity.CENTER);
        v.setSingleLine(true);
        v.setPadding(dp(14), 0, dp(14), 0);
        v.setBackground(pressable(fill(on ? text : card, 10), 10));
        v.setSelected(on);
        v.setOnClickListener(x -> tap.run());
        v.setLayoutParams(lp(WRAP, dp(36), 0, 0, 0, dp(8), 0));
        return v;
    }

    final TextView textButton(String s, Runnable tap) {
        TextView v = strong(s, 14f, link);
        v.setGravity(Gravity.CENTER_VERTICAL);
        v.setPadding(dp(10), 0, dp(10), 0);
        v.setMinHeight(dp(44));
        v.setSingleLine(true);
        v.setBackground(pressable(null, 8));
        v.setOnClickListener(x -> tap.run());
        return v;
    }

    /** The one important action of an empty screen. */
    final TextView mainButton(String s, Runnable tap) {
        TextView v = strong(s, 15f, onAccent);
        v.setGravity(Gravity.CENTER);
        v.setPadding(dp(22), 0, dp(22), 0);
        v.setMinHeight(dp(50));
        v.setBackground(pressable(fill(accent, 14), 14));
        v.setOnClickListener(x -> tap.run());
        return v;
    }

    final TextView heading(String s) {
        TextView v = strong(s, 13f, sub);
        v.setPadding(0, 0, 0, 0);
        return v;
    }

    final View rule() {
        View v = new View(getContext());
        v.setBackgroundColor(line);
        v.setLayoutParams(new LinearLayout.LayoutParams(MATCH, Math.max(1, dp(1))));
        return v;
    }

    final EditText field(String hint, float sp) {
        EditText e = new Field(getContext());
        e.setBackground(null);
        e.setHint(hint);
        e.setHintTextColor(faint);
        e.setTextColor(text);
        e.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        e.setTypeface(face);
        e.setPadding(0, 0, 0, 0);
        e.setHighlightColor(alpha(accent, 0x55));
        if (Build.VERSION.SDK_INT >= 29) {
            GradientDrawable caret = fill(accent, 0);
            caret.setSize(dp(2), dp(sp));
            e.setTextCursorDrawable(caret);
        }
        return e;
    }

    final void showKeyboard(EditText e) {
        e.requestFocus();
        e.post(() -> {
            InputMethodManager m = (InputMethodManager) getContext().getSystemService(Context.INPUT_METHOD_SERVICE);
            if (m != null)
                m.showSoftInput(e, InputMethodManager.SHOW_IMPLICIT);
        });
    }

    final void hideKeyboard() {
        View f = findFocus();
        if (f == null)
            return;
        f.clearFocus();
        InputMethodManager m = (InputMethodManager) getContext().getSystemService(Context.INPUT_METHOD_SERVICE);
        if (m != null && getWindowToken() != null)
            m.hideSoftInputFromWindow(getWindowToken(), 0);
    }

    /** A large sentence and one action, for a screen that has nothing yet. */
    final LinearLayout message(String icon, String title, String body, String action, Runnable tap) {
        LinearLayout c = column();
        c.setGravity(Gravity.CENTER_VERTICAL);
        ImageView i = icon(icon, faint, 64, 64, null, null);
        c.addView(i, lp(dp(64), dp(64), 0, 0, 0, 0, dp(22)));
        TextView t = strong(title, 30f, text);
        t.setLineSpacing(0, 1.05f);
        c.addView(t);
        TextView b = label(body, 16f, sub);
        b.setLineSpacing(0, 1.25f);
        c.addView(b, lp(MATCH, WRAP, 0, 0, dp(10), 0, 0));
        if (action != null)
            c.addView(mainButton(action, tap), lp(WRAP, WRAP, 0, 0, dp(24), 0, 0));
        return c;
    }

    static int alpha(int color, int a) {
        return (color & 0xFFFFFF) | (a << 24);
    }

    static int mix(int a, int b, float t) {
        return Color.rgb(Math.round(Color.red(a) + (Color.red(b) - Color.red(a)) * t),
                Math.round(Color.green(a) + (Color.green(b) - Color.green(a)) * t),
                Math.round(Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t));
    }

    static float luminance(int c) {
        return Color.luminance(c | 0xFF000000);
    }

    static float contrast(int a, int b) {
        float x = luminance(a), y = luminance(b);
        return (Math.max(x, y) + 0.05f) / (Math.min(x, y) + 0.05f);
    }

    // ── Icons ───────────────────────────────────────────────────────────────

    /** Line icons on a 24 x 24 grid; a leading '#' means filled. */
    static final class Glyph extends Drawable {

        private static final HashMap<String, String> ART = new HashMap<>();
        static {
            ART.put("prev", "#M6 5h2v14H6zM19 5.500v13L9.500 12z");
            ART.put("next", "#M16 5h2v14h-2zM5 5.500v13L14.500 12z");
            ART.put("play", "#M7.500 4.500v15L20 12z");
            ART.put("pause", "#M6.500 5h3.600v14H6.500zM13.900 5h3.600v14h-3.600z");
            ART.put("search", "M17.500 11a6.500 6.500 0 1 1-13 0a6.500 6.500 0 1 1 13 0M15.800 15.800L20.500 20.500");
            ART.put("plus", "M12 5v14M5 12h14");
            ART.put("minus", "M5 12h14");
            ART.put("vol", "M4 10v4h3l4 3.500v-11L7 10zM15 9.500a4 4 0 0 1 0 5M17.500 7a7.500 7.500 0 0 1 0 10");
            ART.put("left", "M14.500 6l-6 6 6 6");
            ART.put("right", "M9.500 6l6 6-6 6");
            ART.put("down", "M6 9.500l6 6 6-6");
            ART.put("back", "M20 12H5M11 6l-6 6 6 6");
            ART.put("close", "M6 6l12 12M18 6L6 18");
            ART.put("clock", "M20 12a8 8 0 1 1-16 0a8 8 0 1 1 16 0M12 7.500V12l3 2");
            ART.put("up", "M7 17L17 7M9 7h8v8");
            ART.put("reload", "M19 12a7 7 0 1 1-2.200-5.100M17.500 3v4.200h-4.200");
            ART.put("trash", "M5 7h14M10 7V4.500h4V7M7 7l.8 12.500h8.400L17 7M10.500 11v5M13.500 11v5");
            ART.put("share", "M12 14.500V4M8 7.500L12 3.500l4 4M6 11.500v8h12v-8");
            ART.put("pin", "M9 4h6l-1 6 3 3H7l3-3zM12 13v7");
            ART.put("bell", "M6 16.500V11a6 6 0 0 1 12 0v5.500l1.500 1.500h-15zM10 20.500h4");
            ART.put("note", "M6 4h12v11l-5 5H6zM18 15h-5v5M9 8.500h6M9 12h4");
            ART.put("music", "M9 17.500V6l10-2v11.500M9 17.500a2.500 2.500 0 1 1-5 0a2.500 2.500 0 1 1 5 0M19 15.500a2.500 2.500 0 1 1-5 0a2.500 2.500 0 1 1 5 0");
            ART.put("calendar", "M5 6h14v14H5zM5 10.500h14M8.500 3.500V7M15.500 3.500V7");
            ART.put("home", "M5 11l7-6.500 7 6.500v8.500h-4.500v-5h-5v5H5z");
            ART.put("off", "M20 12a8 8 0 1 1-16 0a8 8 0 1 1 16 0M6.500 17.500l11-11");
            ART.put("sun", "M16 12a4 4 0 1 1-8 0a4 4 0 1 1 8 0M12 3v2.300M12 18.700V21M3 12h2.300M18.700 12H21M5.600 5.600l1.700 1.700M16.700 16.700l1.700 1.700M5.600 18.400l1.700-1.700M16.700 7.300l1.700-1.700");
            ART.put("moon", "M19 14.500A7.500 7.500 0 0 1 9.500 5a7.500 7.500 0 1 0 9.500 9.500z");
            ART.put("cloud", "M7 18.500h10a4 4 0 0 0 .6-7.950A5.500 5.500 0 0 0 7 9.900 4.300 4.300 0 0 0 7 18.500z");
            ART.put("part", "M9 19.500h8.500a3.300 3.300 0 0 0 .4-6.580A4.600 4.600 0 0 0 9 12.500a3.500 3.500 0 0 0 0 7zM5.200 11.700A4 4 0 1 1 12 7.700M9 1.800v1.600M3.500 4.200l1.100 1.100M1.700 9.500h1.600");
            ART.put("partnight", "M9 19.500h8.500a3.300 3.300 0 0 0 .4-6.580A4.600 4.600 0 0 0 9 12.500a3.500 3.500 0 0 0 0 7zM4.800 12A5.500 5.500 0 0 1 9.500 3.200a5 5 0 0 0 4.500 5.300");
            ART.put("rain", "M7 14.500h10a3.600 3.600 0 0 0 .5-7.150A5 5 0 0 0 7.500 6.600 4 4 0 0 0 7 14.500zM8.500 17.500l-1 3M12.500 17.500l-1 3M16.500 17.500l-1 3");
            ART.put("snow", "M7 14.500h10a3.600 3.600 0 0 0 .5-7.150A5 5 0 0 0 7.500 6.600 4 4 0 0 0 7 14.500zM8 17.800v.1M12 17.800v.1M16 17.800v.1M10 20.600v.1M14 20.600v.1");
            ART.put("storm", "M7 14.500h10a3.600 3.600 0 0 0 .5-7.150A5 5 0 0 0 7.500 6.600 4 4 0 0 0 7 14.500zM12.500 12l-2.500 4.500h4L11.500 21");
            ART.put("theme", "M20 12a8 8 0 1 1-16 0a8 8 0 1 1 16 0M12 4v16M12 8h6.500M12 12h8M12 16h6.500");
            ART.put("drop", "M12 3.500c3.500 4 6 6.800 6 10a6 6 0 0 1-12 0c0-3.200 2.500-6 6-10zM9 14a3 3 0 0 0 3 3");
            ART.put("image", "M4 5h16v14H4zM4 16l5-5 4 4 2.500-2.500L20 17M15.500 9v.1");
            ART.put("motion", "M4 7h9M4 12h6M4 17h9M14 7.500l4.500 4.500-4.500 4.500");
            ART.put("layout", "M4 4h16v16H4zM15 4v16M4 11h11");
            ART.put("widgets", "M4 4h7v7H4zM13.500 4H20v4h-6.500zM13.500 10.500H20V20h-6.500zM4 13.500h7V20H4z");
            ART.put("sides", "M8 4h8v16H8zM4.500 7v10M19.500 7v10");
            ART.put("button", "M7 8h10a4 4 0 0 1 0 8H7a4 4 0 0 1 0-8zM9 12h6");
            ART.put("window", "M4 5h16v14H4zM4 9h16M17 7v.1");
            ART.put("hand", "M12 20V5M7 10l5-5 5 5M5 20h14");
            ART.put("info", "M20 12a8 8 0 1 1-16 0a8 8 0 1 1 16 0M12 11v5.500M12 7.800v.1");
            ART.put("wind", "M3 9h10.500a2.500 2.500 0 1 0-2.300-3.500M3 13h15a2.500 2.500 0 1 1-2.300 3.500M3 17h7");
            ART.put("heat", "M10 14V5.500a2 2 0 0 1 4 0V14a4 4 0 1 1-4 0zM12 10v7");
            ART.put("gauge", "M5.500 17.500a8 8 0 1 1 13 0M12 13.500l3.500-4");
            ART.put("go", "M4.500 12H19M13 6l6 6-6 6");
            ART.put("fog", "M7 13.500h10a3.600 3.600 0 0 0 .5-7.150A5 5 0 0 0 7.500 5.600 4 4 0 0 0 7 13.500zM5 17h14M7.500 20.300h9");
        }

        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path source, scaled = new Path();
        private final float density;
        private float stroke = 0f;

        /** A line of a given width instead of the usual one. */
        void setStroke(float width) {
            paint.setStrokeWidth(stroke = width);
        }

        Glyph(String name, int color, float density) {
            this.density = density;
            String art = ART.get(name);
            if (art == null)
                art = "M12 12h.1";
            boolean solid = art.startsWith("#");
            source = androidx.core.graphics.PathParser.createPathFromPathData(solid ? art.substring(1) : art);
            paint.setColor(color);
            paint.setStyle(solid ? Paint.Style.FILL : Paint.Style.STROKE);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
        }

        @Override
        protected void onBoundsChange(Rect b) {
            float s = Math.min(b.width(), b.height()) / 24f;
            Matrix m = new Matrix();
            m.setScale(s, s);
            m.postTranslate(b.left + (b.width() - 24 * s) / 2f, b.top + (b.height() - 24 * s) / 2f);
            source.transform(m, scaled);
            // Large icons get a finer line.
            paint.setStrokeWidth(stroke > 0f ? stroke : Math.max(1.5f * density, Math.min(1.6f * s, 2.6f * density)));
        }

        @Override
        public void draw(Canvas c) {
            c.drawPath(scaled, paint);
        }

        @Override
        public void setAlpha(int a) {
            paint.setAlpha(a);
        }

        @Override
        public void setColorFilter(ColorFilter f) {
            paint.setColorFilter(f);
        }

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }

    static String weatherIcon(int code, boolean day) {
        if (code <= 0)
            return day ? "sun" : "moon";
        if (code <= 2)
            return day ? "part" : "partnight";
        if (code == 3)
            return "cloud";
        if (code == 45 || code == 48)
            return "fog";
        if (code >= 71 && code <= 77 || code == 85 || code == 86)
            return "snow";
        if (code >= 95)
            return "storm";
        return "rain";
    }

    // ── Slider ──────────────────────────────────────────────────────────────

    /** Thin line with a round handle; used for the position and the volume. */
    @SuppressLint("ClickableViewAccessibility")
    static final class Slider extends View {
        interface Listener {
            void moved(float value, boolean done);
        }

        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final float d;
        private final int on, off;
        private float value;
        boolean held, handle = true;
        Listener listener;
        /** Free length at both ends of the line. */
        private float inset;
        private float round = -1f;
        private Glyph mark;
        private final RectF box = new RectF();
        private final Path shape = new Path();

        Slider(Context c, int on, int off) {
            super(c);
            this.on = on;
            this.off = off;
            d = getResources().getDisplayMetrics().density;
            inset = 7 * d;
            setTag(R.id.tag_own_swipe, 3);
            setClickable(true);
        }

        /** From edge to edge, as the seam between two parts. */
        Slider seam() {
            inset = 0f;
            return this;
        }

        /** A bar that fills up, with its icon inside. */
        Slider bar(float corner, Glyph icon) {
            inset = 0f;
            round = corner;
            mark = icon;
            return this;
        }

        void set(float v) {
            v = Math.max(0f, Math.min(1f, v));
            if (held || Math.abs(v - value) < 0.0004f)
                return;
            value = v;
            invalidate();
        }

        float value() {
            return value;
        }

        @Override
        protected void onDraw(Canvas c) {
            float r = (held ? 9 : 7) * d, y = getHeight() / 2f, w = getWidth() - 2 * inset, x0 = inset;
            if (mark != null) {
                float half = 17 * d;
                box.set(0, y - half, getWidth(), y + half);
                shape.rewind();
                shape.addRoundRect(box, Math.min(round, half), Math.min(round, half), Path.Direction.CW);
                int save = c.save();
                c.clipPath(shape);
                p.setColor(off);
                c.drawRect(box, p);
                p.setColor(on);
                c.drawRect(0, box.top, w * value, box.bottom, p);
                c.restoreToCount(save);
                int m = Math.round(10 * d), x = Math.round(20 * d), v = Math.round(y);
                mark.setBounds(x - m, v - m, x + m, v + m);
                mark.draw(c);
                return;
            }
            float x = x0 + w * value, t = 2 * d;
            p.setColor(off);
            c.drawRoundRect(x0, y - t, x0 + w, y + t, t, t, p);
            p.setColor(on);
            if (value > 0f)
                c.drawRoundRect(x0, y - t, x, y + t, t, t, p);
            if (handle)
                c.drawCircle(x, y, r, p);
        }

        @Override
        public boolean onTouchEvent(android.view.MotionEvent e) {
            if (!isEnabled())
                return false;
            int a = e.getActionMasked();
            if (a == android.view.MotionEvent.ACTION_CANCEL) {
                held = false;
                invalidate();
                return true;
            }
            getParent().requestDisallowInterceptTouchEvent(true);
            held = a != android.view.MotionEvent.ACTION_UP;
            value = Math.max(0f, Math.min(1f, (e.getX() - inset) / Math.max(1f, getWidth() - 2 * inset)));
            if (listener != null)
                listener.moved(value, !held);
            invalidate();
            return true;
        }
    }
}
