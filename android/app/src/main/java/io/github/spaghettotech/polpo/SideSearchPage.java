package io.github.spaghettotech.polpo;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.webkit.Profile;
import androidx.webkit.ProfileStore;
import androidx.webkit.WebViewCompat;
import androidx.webkit.WebViewFeature;

import org.json.JSONArray;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Web search with its own shortcuts; the results open inside the screen. Keeps no history. */
@SuppressLint({ "ViewConstructor", "SetJavaScriptEnabled" })
final class SideSearchPage extends SidePage {

    private static final String KEY_LINKS = "side_search_links",
            KEY_LIVE = "side_search_live";

    private LinearLayout main, start, lead, links, below, browser, bar;
    private LinearLayout engines;
    private TextView title;
    private boolean choosing = false; // the engines are open below the field of the tiles
    private int style;
    private ScrollView scroll;
    private EditText field, address;
    private ImageView wipe, goBack, goForward;
    private FrameLayout frame;
    private View progress;
    private WebView web;
    private boolean adding = false, editing = false;
    private int asked = 0;
    private final Runnable ask = this::suggest;

    SideSearchPage(Context c, SideScreens.Host host, int side) {
        super(c, host, side);
    }

    @Override
    void build() {
        String typed = field != null ? field.getText().toString() : "";
        host.prefs().edit().remove("side_search_recent").apply(); // 1.24.0 kept a list
        style = SideStyles.of(host.prefs(), SideScreens.SEARCH);
        title = null;
        start = column();
        start.setClipChildren(false);
        scroll = new ScrollView(getContext());
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setClipToPadding(false);

        field = field("", 17f);
        field.setSingleLine(true);
        field.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        field.setImeOptions(EditorInfo.IME_ACTION_SEARCH | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        field.setText(typed);
        field.setOnEditorActionListener((v, id, e) -> {
            go(field.getText().toString());
            return true;
        });
        wipe = icon("close", sub, 17, 44, "Clear", () -> {
            field.setText("");
            showKeyboard(field);
        });
        field.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {
            }

            @Override
            public void onTextChanged(CharSequence s, int a, int b, int c) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                typed();
            }
        });
        engines = column();
        engines.setClipChildren(false);
        links = column();
        links.setClipChildren(false);
        below = column();
        // On a wide screen the search stands at the left, the sites at the right.
        lead = flat() ? column() : null;
        if (lead == null)
            (main = column()).addView(scroll, lp(MATCH, 0, 1f, 0, 0, 0, 0));
        else {
            lead.setClipChildren(false);
            main = pair(lead, scroll, 0.44f);
            if (style == SideStyles.FOCUS)
                start.setGravity(Gravity.CENTER_VERTICAL);
        }
        scroll.addView(start, new LayoutParams(MATCH, WRAP));
        if (style == SideStyles.PROMPT)
            buildPrompt();
        else if (style == SideStyles.TILES)
            buildTiles();
        else if (style == SideStyles.POSTER)
            buildPoster();
        else
            buildFocus();
        addView(main, new LayoutParams(MATCH, MATCH));

        browser = column();
        bar = row();
        bar.setBackgroundColor(bg);
        bar.addView(icon("close", text, 22, 46, "Close the page", this::closeWeb));
        address = field("", 14f);
        address.setSingleLine(true);
        address.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        address.setImeOptions(EditorInfo.IME_ACTION_GO | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        address.setSelectAllOnFocus(true);
        address.setPadding(dp(12), 0, dp(12), 0);
        address.setBackground(fill(card, 10));
        address.setOnFocusChangeListener((v, on) -> {
            if (web != null)
                address.setText(on ? web.getUrl() : name(web.getUrl()));
        });
        address.setOnEditorActionListener((v, id, e) -> {
            go(address.getText().toString());
            return true;
        });
        bar.addView(address, lp(0, dp(40), 1f, 0, 0, dp(2), 0));
        goBack = icon("left", text, 22, 40, "Back", () -> {
            if (web != null && web.canGoBack())
                web.goBack();
        });
        goForward = icon("right", text, 22, 40, "Forward", () -> {
            if (web != null && web.canGoForward())
                web.goForward();
        });
        bar.addView(goBack);
        bar.addView(goForward);
        bar.addView(icon("reload", text, 21, 42, "Reload", () -> {
            if (web != null)
                web.reload();
        }));
        bar.addView(icon("up", text, 21, 42, "Open in the browser", () -> {
            if (web != null && web.getUrl() != null)
                host.open(new Intent(Intent.ACTION_VIEW, Uri.parse(web.getUrl())));
        }));
        browser.addView(bar, lp(MATCH, dp(54), 0, dp(4), 0, dp(4), 0));
        progress = new View(getContext());
        progress.setBackgroundColor(accent);
        progress.setPivotX(0f);
        browser.addView(progress, lp(MATCH, dp(2), 0, 0, 0, 0, 0));
        frame = new FrameLayout(getContext());
        browser.addView(frame, lp(MATCH, 0, 1f, 0, 0, 0, 0));
        addView(browser, new LayoutParams(MATCH, MATCH));
        if (web != null) {
            if (web.getParent() != null)
                ((android.view.ViewGroup) web.getParent()).removeView(web);
            frame.addView(web, new LayoutParams(MATCH, MATCH));
        }
        showWeb(web != null);
        showEngines();
        showLinks();
        typed();
    }

    /** One question, one field, the sites near the thumb. */
    private void buildFocus() {
        LinearLayout to = lead != null ? lead : start;
        to.addView(new View(getContext()), lp(1, 0, 1f, 0, 0, 0, 0));
        title = strong("What are you\nlooking for?", 40f, text);
        title.setLetterSpacing(-0.025f);
        title.setLineSpacing(0, 1.02f);
        to.addView(title, lp(MATCH, WRAP, 0, dp(lead != null ? 20 : 24), dp(lead != null ? 0 : 16), dp(18), dp(24)));
        LinearLayout box = raise(row(), panel(card, 20));
        box.addView(icon("search", sub, 22, 56, null, null));
        field.setHint("Words or address");
        box.addView(field, lp(0, dp(66), 1f, 0, 0, 0, 0));
        box.addView(wipe);
        ImageView go = icon("go", onAccent, 23, 52, "Search", () -> go(field.getText().toString()));
        go.setBackground(pressable(fill(accent, 15), 15));
        box.addView(go, lp(dp(52), dp(52), 0, 0, 0, dp(7), 0));
        to.addView(box, lp(MATCH, WRAP, 0, dp(18), 0, dp(18), dp(12)));
        to.addView(engines, lp(MATCH, WRAP, 0, dp(18), 0, dp(18), 0));
        to.addView(new View(getContext()), lp(1, 0, 1.3f, 0, 0, 0, 0));
        start.addView(links, lp(MATCH, WRAP, 0, dp(18), dp(lead != null ? 0 : 18), dp(18), 0));
        start.addView(below, lp(MATCH, WRAP, 0, dp(26), dp(8), dp(26), 0));
    }

    /** The field on top, the sites as large tiles. */
    private void buildTiles() {
        LinearLayout box = raise(row(), panel(card, 18));
        box.addView(icon("search", sub, 22, 56, null, null));
        box.addView(field, lp(0, dp(60), 1f, 0, 0, 0, 0));
        box.addView(wipe);
        if (lead == null)
            box.addView(icon("down", sub, 21, 52, "Search engine", () -> {
                choosing = !choosing;
                showEngines();
            }));
        LinearLayout to = lead != null ? lead : start;
        to.addView(box, lp(MATCH, WRAP, 0, dp(18), 0, dp(18), 0));
        to.addView(engines, lp(MATCH, WRAP, 0, dp(18), dp(10), dp(18), 0));
        start.addView(links, lp(MATCH, WRAP, 0, dp(18), dp(6), dp(18), 0));
        start.addView(below, lp(MATCH, WRAP, 0, dp(26), dp(8), dp(26), 0));
    }

    /** The sites in large type, the field at the foot of the page. */
    private void buildPoster() {
        start.addView(links, lp(MATCH, WRAP, 0, dp(24), 0, dp(24), 0));
        start.addView(below, lp(MATCH, WRAP, 0, dp(24), dp(8), dp(24), 0));
        main.setClipChildren(false);
        LinearLayout to = lead != null ? lead : main;
        if (lead != null)
            lead.addView(new View(getContext()), lp(1, 0, 1f, 0, 0, 0, 0));
        to.addView(engines, lp(MATCH, WRAP, 0, dp(18), dp(6), dp(18), dp(10)));
        LinearLayout box = raise(row(), panel(tint(text, 0.09f), 20));
        box.addView(icon("search", sub, 22, 56, null, null));
        field.setHint("Words or address");
        box.addView(field, lp(0, dp(62), 1f, 0, 0, 0, 0));
        box.addView(wipe);
        box.setOnClickListener(v -> showKeyboard(field));
        to.addView(box, lp(MATCH, WRAP, 0, dp(18), 0, dp(18), lead != null ? 0 : dp(10)));
    }

    private static final android.graphics.Typeface MONO = android.graphics.Typeface.MONOSPACE;

    private TextView mono(String s, float sp, int color) {
        TextView v = single(label(s, sp, color));
        v.setTypeface(MONO);
        return v;
    }

    /** A command line, like the one of the home. */
    private void buildPrompt() {
        LinearLayout to = lead != null ? lead : start;
        to.addView(mono("root@" + host.prefs().getString("username", "polpo") + ":~/web", 14f, sub),
                lp(MATCH, WRAP, 0, dp(24), dp(4), dp(24), dp(12)));
        to.addView(rule(), lp(MATCH, Math.max(1, dp(1)), 0, dp(24), 0, dp(24), dp(16)));
        title = label("Private session. Nothing is kept after the page is closed.", 14f, sub);
        title.setTypeface(MONO);
        title.setLineSpacing(0, 1.3f);
        to.addView(title, lp(MATCH, WRAP, 0, dp(24), 0, dp(24), dp(14)));
        start.addView(links, lp(MATCH, WRAP, 0, dp(24), 0, dp(24), 0));
        to.addView(engines, lp(MATCH, WRAP, 0, dp(24), dp(lead != null ? 4 : 16), dp(24), 0));
        if (lead != null)
            lead.addView(new View(getContext()), lp(1, 0, 1f, 0, 0, 0, 0));
        start.addView(below, lp(MATCH, WRAP, 0, dp(24), dp(6), dp(24), 0));
        if (lead == null)
            to = main;
        to.addView(rule(), lp(MATCH, Math.max(1, dp(1)), 0, dp(24), 0, dp(24), 0));
        LinearLayout box = row();
        box.addView(mono("web \u203a ", 18f, link));
        field.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 18f);
        field.setTypeface(MONO);
        field.setHint("");
        field.setContentDescription("Words, an address or the number of a site");
        box.addView(field, lp(0, dp(58), 1f, dp(4), 0, 0, 0));
        box.addView(wipe);
        box.setOnClickListener(v -> showKeyboard(field));
        to.addView(box, lp(MATCH, WRAP, 0, dp(24), 0, dp(10), 0));
    }

    @Override
    void applyInsets() {
        if (scroll == null)
            return;
        boolean line = lead == null && (style == SideStyles.PROMPT || style == SideStyles.POSTER);
        if (lead != null)
            lead.setPadding(0, top + dp(20), 0, foot() + dp(12));
        scroll.setPadding(0, top + dp(20), 0, line ? dp(12) : foot() + dp(12));
        main.setPadding(0, 0, 0, line ? foot() : 0);
        if (style == SideStyles.FOCUS && title != null)
            title.setVisibility(ime > bottom ? GONE : VISIBLE); // room for the suggestions
        browser.setPadding(0, top, 0, Math.max(ime, bottom));
    }

    @Override
    boolean veiled() {
        return web == null && (lead != null || style != SideStyles.PROMPT && style != SideStyles.POSTER);
    }

    @Override
    void refresh() {
    }

    @Override
    void onWake() {
        if (web != null)
            web.onResume();
        showEngines(); // may have changed in the settings
    }

    @Override
    void onSleep() {
        removeCallbacks(ask);
        if (web != null)
            web.onPause();
    }

    @Override
    void release() {
        closeWeb();
    }

    @Override
    boolean back() {
        if (web != null) {
            if (address.isFocused())
                hideKeyboard();
            else if (web.canGoBack())
                web.goBack();
            else
                closeWeb();
            return true;
        }
        if (adding || editing) {
            adding = editing = false;
            hideKeyboard();
            showLinks();
            return true;
        }
        if (field.length() > 0) {
            field.setText("");
            hideKeyboard();
            return true;
        }
        return false;
    }

    // ── Search ──────────────────────────────────────────────────────────────

    private void go(String raw) {
        String q = raw.trim();
        if (q.isEmpty())
            return;
        String url;
        List<String> sites = links();
        if (style == SideStyles.PROMPT && q.matches("\\d{1,2}") && Integer.parseInt(q) >= 1
                && Integer.parseInt(q) <= sites.size())
            url = "https://" + sites.get(Integer.parseInt(q) - 1);
        else if (q.matches("(?i)https?://\\S+"))
            url = q;
        else if (!q.contains(" ") && q.matches("(?i)[\\w-]+(\\.[\\w-]+)*\\.[a-z]{2,}(:\\d+)?([/?#]\\S*)?"))
            url = "https://" + q;
        else
            url = host.searchUrl(q);
        hideKeyboard();
        open(url);
    }

    private void open(String url) {
        if (web == null) {
            try {
                web = makeWeb();
            } catch (Throwable t) {
                // No WebView on this phone: the browser app takes over.
                web = null;
                host.open(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
                return;
            }
            frame.addView(web, new LayoutParams(MATCH, MATCH));
        }
        showWeb(true);
        address.setText(name(url));
        web.loadUrl(url);
    }

    private void showWeb(boolean on) {
        browser.setVisibility(on ? VISIBLE : GONE);
        main.setVisibility(on ? GONE : VISIBLE);
        progress.setScaleX(0f);
        invalidate();
    }

    private void closeWeb() {
        hideKeyboard();
        WebView w = web;
        web = null;
        if (w != null) {
            if (frame != null)
                frame.removeView(w);
            w.stopLoading();
            w.clearHistory();
            w.clearFormData();
            w.clearCache(true);
            forget(w);
            w.destroy();
        }
        if (browser != null) {
            showWeb(false);
            field.setText("");
        }
    }

    private static String name(String url) {
        String h = url == null ? null : Uri.parse(url).getHost();
        return h == null ? "" : h.startsWith("www.") ? h.substring(4) : h;
    }

    private void showArrows() {
        if (web == null)
            return;
        goBack.setAlpha(web.canGoBack() ? 1f : 0.3f);
        goForward.setAlpha(web.canGoForward() ? 1f : 0.3f);
        if (!address.isFocused())
            address.setText(name(web.getUrl()));
    }

    // Cookies and site data live in a store of their own, so emptying it
    // leaves the sign-ins of the other launcher windows alone.
    private static final String STORE = "side_search";

    private static boolean separate() {
        return WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE);
    }

    /** Nothing of the visit stays on the phone. */
    private static void forget(WebView w) {
        try {
            if (!separate())
                return;
            Profile p = ProfileStore.getInstance().getOrCreateProfile(STORE);
            p.getCookieManager().removeAllCookies(null);
            p.getCookieManager().flush();
            p.getWebStorage().deleteAllData();
            p.getGeolocationPermissions().clearAll();
        } catch (Exception ignored) {
        }
    }

    private WebView makeWeb() {
        WebView w = new WebView(getContext());
        if (separate()) {
            WebViewCompat.setProfile(w, STORE);
            forget(w); // also what a killed process left behind
        }
        w.setBackgroundColor(bg);
        WebSettings s = w.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setCacheMode(WebSettings.LOAD_NO_CACHE);
        s.setSaveFormData(false);
        s.setBuiltInZoomControls(true);
        s.setDisplayZoomControls(false);
        s.setUseWideViewPort(true);
        s.setLoadWithOverviewMode(true);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        s.setSupportMultipleWindows(false);
        w.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                String scheme = r.getUrl().getScheme();
                if ("http".equalsIgnoreCase(scheme) || "https".equalsIgnoreCase(scheme))
                    return false;
                // Calls, mail and maps go to their app, only after a tap.
                if (r.hasGesture() && ("tel".equalsIgnoreCase(scheme) || "mailto".equalsIgnoreCase(scheme)
                        || "geo".equalsIgnoreCase(scheme) || "market".equalsIgnoreCase(scheme)))
                    host.open(new Intent(Intent.ACTION_VIEW, r.getUrl()));
                return true;
            }

            @Override
            public void doUpdateVisitedHistory(WebView v, String url, boolean reload) {
                showArrows();
            }

            @Override
            public void onPageCommitVisible(WebView v, String url) {
                // Pages without a colour of their own are written for white.
                v.setBackgroundColor(0xFFFFFFFF);
            }

            @Override
            public void onPageFinished(WebView v, String url) {
                showArrows();
            }

            @Override
            public boolean onRenderProcessGone(WebView v, android.webkit.RenderProcessGoneDetail detail) {
                if (v == web)
                    closeWeb();
                return true; // keeps the launcher alive
            }
        });
        w.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onProgressChanged(WebView v, int p) {
                progress.setAlpha(p >= 100 ? 0f : 1f);
                progress.setScaleX(p / 100f);
            }
        });
        w.setDownloadListener((url, agent, disposition, type, length) -> host
                .open(new Intent(Intent.ACTION_VIEW, Uri.parse(url))));
        return w;
    }

    // ── Start page ──────────────────────────────────────────────────────────

    private void showEngines() {
        if (engines == null)
            return;
        engines.removeAllViews();
        final String[] all = host.engines();
        final int now = host.engine();
        if (style == SideStyles.TILES) {
            field.setHint("Search with " + all[now]);
            engines.setVisibility(choosing || lead != null ? VISIBLE : GONE);
            if (!choosing && lead == null)
                return;
        }
        if (style == SideStyles.PROMPT) {
            TextView h = mono("Engine", 14f, text);
            engines.addView(h, lp(MATCH, WRAP, 0, 0, 0, 0, dp(8)));
        }
        LinearLayout r = row();
        View picked = null;
        for (int i = 0; i < all.length; i++) {
            final int k = i;
            boolean on = i == now;
            TextView t = style == SideStyles.PROMPT
                    ? mono(all[i].toLowerCase(Locale.ROOT).replace(" search", ""), 14f, on ? onAccent : sub)
                    : single(on ? strong(all[i], 14f, text) : label(all[i], 14f, sub));
            t.setGravity(Gravity.CENTER);
            boolean line = style == SideStyles.PROMPT;
            t.setPadding(dp(line ? 8 : 14), 0, dp(line ? 8 : 14), 0);
            android.graphics.drawable.GradientDrawable g = fill(on ? line ? accent : alpha(text, 0x1F) : 0, 11);
            if (line)
                g.setCornerRadius(0);
            t.setBackground(pressable(g, line ? 0 : 11));
            t.setSelected(on);
            t.setOnClickListener(v -> {
                host.setEngine(k);
                choosing = false;
                showEngines();
            });
            if (on)
                picked = t;
            r.addView(t, lp(WRAP, dp(line ? 32 : 38), 0, 0, 0, dp(line ? 6 : 0), 0));
        }
        HorizontalScrollView hs = new HorizontalScrollView(getContext());
        hs.setHorizontalScrollBarEnabled(false);
        hs.addView(r);
        if (style != SideStyles.PROMPT) {
            raise(hs, panel(card, 14));
            hs.setPadding(dp(4), dp(4), dp(4), dp(4));
        } else
            hs.setOutlineProvider(android.view.ViewOutlineProvider.BOUNDS);
        hs.setClipToOutline(true);
        engines.addView(hs, new LinearLayout.LayoutParams(MATCH, WRAP));
        final View seen = picked;
        if (seen != null)
            hs.post(() -> hs.scrollTo(Math.max(0, seen.getRight() + dp(40) - hs.getWidth()), 0));
    }

    private void typed() {
        String q = field.getText().toString().trim();
        wipe.setVisibility(field.length() > 0 ? VISIBLE : INVISIBLE);
        links.setVisibility(q.isEmpty() || style == SideStyles.PROMPT && q.matches("\\d{1,2}") ? VISIBLE : GONE);
        removeCallbacks(ask);
        asked++;
        showBelow(q, null);
        if (q.length() > 1 && live())
            postDelayed(ask, 220L);
    }

    private boolean live() {
        return host.prefs().getBoolean(KEY_LIVE, false);
    }

    private void showBelow(String q, List<String> found) {
        below.removeAllViews();
        if (found != null && !found.isEmpty()) {
            below.addView(heading("Suggestions"), lp(MATCH, WRAP, 0, 0, dp(14), 0, dp(6)));
            for (String r : found)
                below.addView(line("search", r));
        }
        if (q.isEmpty()) {
            LinearLayout r = row();
            LinearLayout words = column();
            words.addView(label("Live suggestions", 14.5f, text));
            TextView note = label(live() ? "What you type is sent to DuckDuckGo while you write."
                    : "Nothing leaves the phone until you search.", 13f, sub);
            note.setLineSpacing(0, 1.15f);
            words.addView(note, lp(MATCH, WRAP, 0, 0, dp(3), 0, 0));
            r.addView(words, lp(0, WRAP, 1f, 0, 0, dp(12), 0));
            r.addView(strong(live() ? "On" : "Off", 14.5f, live() ? link : sub));
            if (style == SideStyles.PROMPT)
                for (TextView t : new TextView[] { (TextView) words.getChildAt(0), note, (TextView) r.getChildAt(1) })
                    t.setTypeface(MONO);
            r.setBackground(pressable(null, 6));
            r.setPadding(0, dp(12), 0, dp(10));
            r.setOnClickListener(v -> {
                host.prefs().edit().putBoolean(KEY_LIVE, !live()).apply();
                typed();
            });
            below.addView(r);
        }
    }

    private View line(String icon, String s) {
        LinearLayout r = row();
        r.addView(icon(icon, sub, 19, 19, null, null));
        r.addView(single(label(s, 16f, text)), lp(0, WRAP, 1f, dp(14), 0, 0, 0));
        r.setBackground(pressable(null, 6));
        r.setMinimumHeight(dp(46));
        r.setOnClickListener(v -> go(s));
        r.setLayoutParams(new LinearLayout.LayoutParams(MATCH, WRAP));
        return r;
    }

    private void suggest() {
        final String q = field.getText().toString().trim();
        final int request = asked;
        StillBlur.run(() -> {
            List<String> out = new ArrayList<>();
            HttpURLConnection c = null;
            try {
                c = (HttpURLConnection) new URL("https://duckduckgo.com/ac/?type=list&q=" + Uri.encode(q))
                        .openConnection();
                c.setConnectTimeout(3000);
                c.setReadTimeout(3000);
                ByteArrayOutputStream b = new ByteArrayOutputStream();
                try (InputStream in = c.getInputStream()) {
                    byte[] buf = new byte[4096];
                    int n;
                    while ((n = in.read(buf)) > 0 && b.size() < 65536)
                        b.write(buf, 0, n);
                }
                JSONArray a = new JSONArray(b.toString("UTF-8")).optJSONArray(1);
                for (int i = 0; a != null && i < a.length() && out.size() < 6; i++)
                    out.add(a.getString(i));
            } catch (Exception ignored) {
            } finally {
                if (c != null)
                    c.disconnect();
            }
            post(() -> {
                if (request != asked || !awake)
                    return;
                showBelow(q, out);
            });
        });
    }

    private List<String> read(String key) {
        List<String> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(host.prefs().getString(key, "[]"));
            for (int i = 0; i < a.length(); i++)
                out.add(a.getString(i));
        } catch (Exception ignored) {
        }
        return out;
    }

    private void write(String key, List<String> all) {
        host.prefs().edit().putString(key, new JSONArray(all).toString()).apply();
    }

    // ── Shortcuts ───────────────────────────────────────────────────────────

    private List<String> links() {
        if (host.prefs().contains(KEY_LINKS))
            return read(KEY_LINKS);
        List<String> out = new ArrayList<>();
        out.add("wikipedia.org");
        out.add("youtube.com");
        out.add("maps.google.com");
        out.add("news.google.com");
        return out;
    }

    private void showLinks() {
        links.removeAllViews();
        List<String> all = links();
        LinearLayout into = links;
        if (style == SideStyles.TILES)
            tiles(all);
        else if (style == SideStyles.PROMPT)
            numbers(all);
        else if (style == SideStyles.POSTER)
            poster(all);
        else
            into = grid(all);
        if (!adding)
            return;
        LinearLayout f = row();
        f.setBackground(fill(alpha(text, 0x14), 12));
        EditText e = field("Site address", 16f);
        if (style == SideStyles.PROMPT)
            e.setTypeface(MONO);
        e.setSingleLine(true);
        e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        e.setImeOptions(EditorInfo.IME_ACTION_DONE);
        Runnable save = () -> {
            String s = e.getText().toString().trim().replaceFirst("(?i)^https?://", "").replaceFirst("/$", "");
            if (!s.contains(".") || s.contains(" ")) {
                e.setError("Not an address");
                return;
            }
            List<String> now = links();
            now.remove(s);
            now.add(s);
            write(KEY_LINKS, now);
            adding = false;
            hideKeyboard();
            showLinks();
        };
        e.setOnEditorActionListener((v, id, ev) -> {
            save.run();
            return true;
        });
        f.addView(e, lp(0, dp(50), 1f, dp(16), 0, 0, 0));
        f.addView(textButton("Add", save));
        into.addView(f, lp(MATCH, WRAP, 0, dp(into == links ? 0 : 6), dp(8), dp(into == links ? 0 : 6), 0));
        showKeyboard(e);
    }

    /** maps.google.com is "Maps", bbc.co.uk is "Bbc". */
    private static String siteName(String url) {
        String[] parts = name("https://" + url).split("\\.");
        String n = parts.length > 0 ? parts[0] : url;
        return n.isEmpty() ? url : n.substring(0, 1).toUpperCase(Locale.ROOT) + n.substring(1);
    }

    private void toggleAdd() {
        adding = !adding;
        editing = false;
        if (!adding)
            hideKeyboard();
        showLinks();
    }

    private void toggleEdit() {
        editing = !editing;
        adding = false;
        showLinks();
    }

    /** What a tap on a site does, for all looks. */
    private void act(View v, String url, String name) {
        v.setContentDescription(editing ? "Remove " + name : name);
        v.setOnClickListener(x -> {
            if (!editing) {
                open("https://" + url);
                return;
            }
            List<String> now = links();
            now.remove(url);
            write(KEY_LINKS, now);
            editing = !now.isEmpty();
            showLinks();
        });
        v.setOnLongClickListener(x -> {
            toggleEdit();
            return true;
        });
    }

    // Focus: small squares in one card.

    private LinearLayout grid(List<String> all) {
        LinearLayout box = cardColumn(8, 10);
        if (editing) {
            LinearLayout h = row();
            h.addView(label("Tap a site to remove it", 14f, sub), lp(0, WRAP, 1f, dp(10), 0, 0, 0));
            h.addView(textButton("Done", this::toggleEdit));
            box.addView(h);
        }
        LinearLayout r = null;
        int cells = all.size() + (all.size() < 12 ? 1 : 0);
        for (int i = 0; i < (cells + 3) / 4 * 4; i++) {
            if (i % 4 == 0) {
                r = row();
                box.addView(r, lp(MATCH, WRAP, 0, 0, 0, 0, 0));
            }
            View c = i < all.size() ? site(all.get(i), i) : i < cells ? add() : new View(getContext());
            r.addView(c, lp(0, i < cells ? WRAP : 1, 1f, 0, 0, 0, 0));
        }
        links.addView(box, lp(MATCH, WRAP, 0, 0, 0, 0, 0));
        return box;
    }

    private LinearLayout cell(View mark, String name) {
        LinearLayout c = column();
        c.setGravity(Gravity.CENTER_HORIZONTAL);
        c.setPadding(dp(3), dp(8), dp(3), dp(8));
        c.addView(mark, lp(dp(50), dp(50), 0, 0, 0, 0, dp(8)));
        TextView t = single(label(name, 13f, sub));
        t.setGravity(Gravity.CENTER);
        c.addView(t);
        c.setBackground(pressable(null, 12));
        return c;
    }

    private View site(String url, int i) {
        String n = siteName(url);
        int color = editing ? mix(bg, text, 0.18f) : tone(new int[] { 1, 0, 2, 4, 2, 1, 0, 4 }[i % 8]);
        View mark;
        if (editing)
            mark = icon("close", text, 20, 50, null, null);
        else {
            TextView t = strong(n.substring(0, 1), 21f, inkOn(color));
            t.setGravity(Gravity.CENTER);
            mark = t;
        }
        mark.setBackground(fill(color, 14));
        LinearLayout c = cell(mark, n);
        act(c, url, n);
        return c;
    }

    private View add() {
        ImageView p = icon("plus", text, 21, 50, null, null);
        p.setBackground(fill(alpha(text, 0x17), 14));
        LinearLayout c = cell(p, "Add");
        c.setOnClickListener(v -> toggleAdd());
        return c;
    }

    // Tiles: the first site wide, the others in pairs.

    private void tiles(List<String> all) {
        LinearLayout h = row();
        h.addView(strong("Your sites", 18f, text), lp(0, WRAP, 1f, dp(6), 0, 0, 0));
        if (!all.isEmpty())
            h.addView(textButton(editing ? "Done" : "Edit", this::toggleEdit));
        links.addView(h, lp(MATCH, dp(48), 0, 0, 0, 0, 0));
        LinearLayout r = null;
        for (int i = 0; i < all.size(); i++) {
            if (i == 0) {
                links.addView(tile(all.get(0), 0, true), lp(MATCH, dp(150), 0, 0, 0, 0, dp(10)));
                continue;
            }
            boolean left = i % 2 == 1;
            if (left) {
                r = row();
                r.setClipChildren(false);
                links.addView(r, lp(MATCH, dp(118), 0, 0, 0, 0, dp(10)));
            }
            r.addView(tile(all.get(i), i, false), lp(0, MATCH, 1f, left ? 0 : dp(5), 0, left ? dp(5) : 0, 0));
            if (left && i == all.size() - 1)
                r.addView(new View(getContext()), lp(0, 1, 1f, dp(5), 0, 0, 0));
        }
        if (all.size() >= 12)
            return;
        LinearLayout a = raise(row(), pressable(panel(card, 18), 18));
        a.addView(icon("plus", text, 22, 56, null, null));
        a.addView(label("Add a site", 15.5f, text));
        a.setOnClickListener(v -> toggleAdd());
        links.addView(a, lp(MATCH, dp(56), 0, 0, 0, 0, 0));
    }

    private View tile(String url, int i, boolean wide) {
        String n = siteName(url);
        int tone = tone(new int[] { 0, 1, 2, 4, 2, 3, 0 }[i % 7]);
        FrameLayout f = new FrameLayout(getContext());
        Letter back = new Letter(panel(tint(tone, wide ? 0.4f : 0.26f), 18), n.substring(0, 1),
                alpha(tone, wide ? 0x78 : 0x58));
        raise(f, pressable(back, 18));
        LinearLayout c = column();
        c.setPadding(dp(16), dp(15), dp(16), 0);
        LinearLayout h = row();
        h.addView(single(strong(n, wide ? 20f : 16.5f, text)), lp(0, WRAP, 1f, 0, 0, 0, 0));
        if (editing)
            h.addView(icon("close", text, 20, 20, null, null));
        c.addView(h);
        c.addView(single(label(name("https://" + url), 13.5f, mix(sub, text, 0.35f))),
                lp(MATCH, WRAP, 0, 0, dp(4), 0, 0));
        f.addView(c);
        act(f, url, n);
        return f;
    }

    /** A card with the initial of the site cut off by its corner. */
    private final class Letter extends android.graphics.drawable.LayerDrawable {
        private final String letter;
        private final android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.Path clip = new android.graphics.Path();

        Letter(android.graphics.drawable.Drawable card, String letter, int color) {
            super(new android.graphics.drawable.Drawable[] { card });
            this.letter = letter;
            p.setColor(color);
            p.setTypeface(weight(800));
            p.setTextAlign(android.graphics.Paint.Align.RIGHT);
        }

        @Override
        public void draw(android.graphics.Canvas c) {
            super.draw(c);
            android.graphics.Rect b = getBounds();
            float r = host.corner(18);
            clip.rewind();
            clip.addRoundRect(b.left, b.top, b.right, b.bottom, r, r, android.graphics.Path.Direction.CW);
            int save = c.save();
            c.clipPath(clip);
            p.setTextSize(b.height() * 1.12f);
            c.drawText(letter, b.right + 6 * d, b.bottom + b.height() * 0.06f, p);
            c.restoreToCount(save);
        }
    }

    // Poster: every site a line of large type, between hairlines.

    private void poster(List<String> all) {
        LinearLayout h = row();
        h.addView(label(editing ? "Tap a site to remove it" : "Your sites", 15f, sub), lp(0, WRAP, 1f, 0, 0, 0, 0));
        if (!all.isEmpty())
            h.addView(textButton(editing ? "Done" : "Edit", this::toggleEdit));
        links.addView(h, lp(MATCH, dp(44), 0, 0, 0, dp(-10), 0));
        // Fewer sites may be larger; many of them still fit the page.
        float size = all.size() <= 6 ? 45f : all.size() <= 8 ? 36f : 28f;
        for (int i = 0; i < all.size(); i++) {
            String url = all.get(i), n = siteName(url);
            links.addView(rule());
            LinearLayout r = row();
            TextView big = single(strong(n, size, i == 0 ? link : text));
            big.setTypeface(weight(700));
            big.setLetterSpacing(-0.04f);
            big.setIncludeFontPadding(true);
            r.addView(big, lp(0, WRAP, 1f, 0, 0, dp(10), 0));
            if (editing)
                r.addView(icon("close", text, 22, 30, null, null));
            else {
                TextView a = single(label(name("https://" + url), 13f, sub));
                a.setMaxWidth(dp(132));
                r.addView(a);
            }
            r.setPadding(0, dp(4), 0, dp(4));
            r.setBackground(pressable(null, 0));
            act(r, url, n);
            links.addView(r, lp(MATCH, WRAP, 0, 0, 0, 0, 0));
        }
        links.addView(rule());
        if (all.size() < 12) {
            TextView a = textButton("Add a site", this::toggleAdd);
            a.setPadding(0, 0, dp(12), 0);
            links.addView(a, lp(WRAP, dp(48), 0, 0, 0, 0, 0));
        }
    }

    // Prompt: numbers, names and addresses.

    private void numbers(List<String> all) {
        LinearLayout h = row();
        h.addView(mono("Sites", 14f, text), lp(0, WRAP, 1f, 0, 0, 0, 0));
        TextView side = mono(editing ? "done" : "open with the number", 13f, editing ? link : faint);
        if (editing)
            side.setOnClickListener(v -> toggleEdit());
        side.setGravity(Gravity.CENTER);
        h.addView(side, lp(WRAP, dp(40), 0, 0, 0, 0, 0));
        links.addView(h);
        for (int i = 0; i < all.size(); i++) {
            LinearLayout r = row();
            r.addView(mono(editing ? "x" : String.valueOf(i + 1), 14.5f, link), lp(dp(44), WRAP, 0, 0, 0, 0, 0));
            r.addView(mono(siteName(all.get(i)).toLowerCase(Locale.ROOT), 14.5f, text));
            TextView a = mono(name("https://" + all.get(i)), 14f, faint);
            a.setGravity(Gravity.END);
            r.addView(a, lp(0, WRAP, 1f, dp(14), 0, 0, 0));
            r.setBackground(pressable(null, 4));
            act(r, all.get(i), siteName(all.get(i)));
            links.addView(r, lp(MATCH, dp(40), 0, 0, 0, 0, 0));
        }
        if (all.size() >= 12)
            return;
        LinearLayout r = row();
        r.addView(mono("+", 14.5f, link), lp(dp(44), WRAP, 0, 0, 0, 0, 0));
        r.addView(mono("add a site", 14.5f, text));
        r.setBackground(pressable(null, 4));
        r.setOnClickListener(v -> toggleAdd());
        links.addView(r, lp(MATCH, dp(40), 0, 0, 0, 0, 0));
    }
}
