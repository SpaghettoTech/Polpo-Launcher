package io.github.spaghettotech.polpo;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;

/** The forecast: the hours and the days, the path of the sun, or the week in columns. */
@SuppressLint("ViewConstructor")
final class SideWeatherPage extends SidePage {

    private ScrollView scroll;
    private LinearLayout page, lead; // on a wide screen the present stands at the left of all the rest
    private String shown;
    private int style;
    private LandscapeView window;
    private boolean halted = false; // the screen is on its way

    SideWeatherPage(Context c, SideScreens.Host host, int side) {
        super(c, host, side);
    }

    @Override
    void build() {
        shown = null;
        window = null;
        scroll = new ScrollView(getContext());
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setClipToPadding(false);
        scroll.setFillViewport(true);
        style = SideStyles.of(host.prefs(), SideScreens.WEATHER);
        page = column();
        page.setClipChildren(false);
        scroll.addView(page, new LayoutParams(MATCH, WRAP));
        lead = flat() ? column() : page;
        if (lead == page) {
            addView(scroll, new LayoutParams(MATCH, MATCH));
            return;
        }
        lead.setClipChildren(false);
        addView(pair(lead, scroll, style == SideStyles.WEEK ? 0.36f : 0.44f), new LayoutParams(MATCH, MATCH));
    }

    @Override
    void applyInsets() {
        if (scroll != null)
            scroll.setPadding(0, top + dp(20), 0, foot() + dp(8));
        if (lead != null && lead != page)
            lead.setPadding(0, top + dp(20), 0, foot() + dp(8));
    }

    @Override
    void onWake() {
        host.askWeather(false);
        moveWindow();
    }

    @Override
    void onSleep() {
        moveWindow();
    }

    @Override
    void still(boolean on) {
        halted = on;
        moveWindow();
    }

    private void moveWindow() {
        if (window != null)
            window.move(awake && !halted);
    }

    @Override
    void refresh() {
        if (page == null)
            return;
        JSONObject w = host.weather();
        String status = host.weatherStatus();
        String key = host.weatherAt() + "|" + status + "|" + host.weatherCity() + "|" + host.canLocate() + "|"
                + (style == SideStyles.SUN ? System.currentTimeMillis() / 300_000L // the sun moves on
                        : Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) + "|" + (w == null);
        if (key.equals(shown))
            return;
        shown = key;
        page.removeAllViews();
        lead.removeAllViews();
        lead.setVisibility(w == null ? GONE : VISIBLE);
        if (w == null) {
            boolean ask = !host.canLocate();
            page.addView(message("part", ask ? "Where are you?" : "No forecast yet",
                    ask ? "The forecast needs the position of the phone."
                            : status.isEmpty() ? "Loading the forecast." : status + ".",
                    ask ? "Allow location" : "Try again", () -> {
                        if (ask)
                            host.permission(1207, android.Manifest.permission.ACCESS_FINE_LOCATION,
                                    android.Manifest.permission.ACCESS_COARSE_LOCATION);
                        else
                            host.askWeather(true);
                    }), lp(MATCH, 0, 1f, dp(26), 0, dp(26), dp(60)));
            return;
        }
        try {
            show(w, status);
        } catch (Exception e) {
            page.removeAllViews();
            if (lead != page)
                lead.setVisibility(GONE);
            page.addView(message("cloud", "No forecast", "The answer of the weather service was not complete.",
                    "Try again", () -> host.askWeather(true)), lp(MATCH, 0, 1f, dp(26), 0, dp(26), dp(60)));
        }
    }

    private static int round(double v) {
        return (int) Math.round(v);
    }

    /** Local time of the place, "2026-05-01T14:00". */
    private static int firstHour(JSONArray time, String now) {
        String hour = now.length() >= 13 ? now.substring(0, 13) : now;
        int at = 0;
        for (int i = 0; i < time.length(); i++)
            if (time.optString(i).compareTo(hour) <= 0)
                at = i;
        return at;
    }

    private void show(JSONObject w, String status) throws Exception {
        JSONObject cur = w.getJSONObject("current"), hourly = w.getJSONObject("hourly"),
                daily = w.getJSONObject("daily");
        // The hour comes from the clock, in the time zone of the place.
        SimpleDateFormat iso = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm", Locale.US);
        iso.setTimeZone(new java.util.SimpleTimeZone(w.optInt("utc_offset_seconds") * 1000, "place"));
        String now = iso.format(new Date());
        JSONArray time = hourly.getJSONArray("time");
        int at = firstHour(time, now);
        if (style == SideStyles.LANDSCAPE) {
            landscape(w, cur, hourly, daily, at, status);
            return;
        }

        LinearLayout head = row();
        LinearLayout where = column();
        String city = host.weatherCity();
        where.addView(single(strong(city.isEmpty() ? "Here" : city, 23f, text)));
        String updated = android.text.format.DateFormat.getTimeFormat(getContext())
                .format(new Date(host.weatherAt()));
        where.addView(single(label(status.isEmpty() ? "Updated " + updated : status + ", " + updated, 14f, sub)),
                lp(MATCH, WRAP, 0, 0, dp(4), 0, 0));
        head.addView(where, lp(0, WRAP, 1f, 0, 0, 0, 0));
        head.addView(square("reload", "Update", false, () -> host.askWeather(true)));
        lead.addView(head, lp(MATCH, WRAP, 0, dp(22), 0, dp(18), 0));

        switch (style) {
            case SideStyles.SUN:
                sunPath(cur, hourly, daily, at, now);
                break;
            case SideStyles.WEEK:
                week(cur, hourly, daily, at);
                break;
            default:
                forecast(cur, hourly, daily, at);
        }
        page.addView(label("Data from Open-Meteo", 12f, faint), lp(MATCH, WRAP, 0, dp(24), dp(18), dp(24), dp(4)));
    }

    private TextView degrees(double v, float sp) {
        TextView t = label(round(v) + "\u00b0", sp, text);
        t.setTypeface(weight(200));
        t.setLetterSpacing(-0.05f);
        t.setSingleLine(true);
        return t;
    }

    /** With enough height the measures stand below the present, at the left. */
    private boolean beside() {
        return lead != page && large();
    }

    private void card(View v, int height, int above) {
        page.addView(v, lp(MATCH, height, 0, dp(18), dp(page.getChildCount() == 0 ? 0 : above), dp(18), 0));
    }

    private String[] dayNames(JSONArray date, boolean brief) throws Exception {
        SimpleDateFormat in = new SimpleDateFormat("yyyy-MM-dd", Locale.US),
                name = new SimpleDateFormat(brief ? "EEE" : "EEEE", Locale.ENGLISH);
        String[] out = new String[Math.min(7, date.length())];
        for (int i = 0; i < out.length; i++)
            out[i] = i == 0 ? "Today" : name.format(in.parse(date.getString(i)));
        return out;
    }

    // ── Landscape ───────────────────────────────────────────────────────────

    private void landscape(JSONObject w, JSONObject cur, JSONObject hourly, JSONObject daily, int at, String status)
            throws Exception {
        if (window == null)
            window = new LandscapeView(getContext(), bg, text, accent, host.corner(22));
        String up = text(daily, "sunrise"), down = text(daily, "sunset");
        window.show(Landscape.valid(host.prefs().getInt(Landscape.KEY, 0)), host.weatherCode(),
                (float) cur.optDouble("wind_speed_10m", Double.NaN), w.optInt("utc_offset_seconds"),
                up == null ? -1 : minutes(up) / 60f, down == null ? -1 : minutes(down) / 60f);
        int tall = getResources().getDisplayMetrics().heightPixels;
        if (lead != page)
            lead.addView(window, lp(MATCH, 0, 1f, dp(18), 0, dp(18), 0));
        else
            card(window, Math.max(dp(210), Math.round(tall * 0.415f)), 0);
        moveWindow();

        JSONArray max = daily.getJSONArray("temperature_2m_max"), min = daily.getJSONArray("temperature_2m_min");
        LinearLayout big = row();
        big.addView(degrees(host.weatherTemp(), 62f));
        LinearLayout where = column();
        String city = host.weatherCity();
        where.addView(single(strong(city.isEmpty() ? "Here" : city, 18f, text)));
        where.addView(single(label(host.weatherName(host.weatherCode(), host.weatherDay()), 14f, sub)),
                lp(MATCH, WRAP, 0, 0, dp(3), 0, 0));
        big.addView(where, lp(0, WRAP, 1f, dp(16), 0, dp(8), 0));
        LinearLayout ends = column();
        ends.setGravity(Gravity.END);
        ends.addView(label("High " + round(max.getDouble(0)) + "\u00b0", 14f, text), lp(WRAP, WRAP, 0, 0, 0, 0, 0));
        ends.addView(label("Low " + round(min.getDouble(0)) + "\u00b0", 14f, sub), lp(WRAP, WRAP, 0, 0, dp(5), 0, 0));
        big.addView(ends);
        lead.addView(big, lp(MATCH, WRAP, 0, dp(22), dp(10), dp(24), dp(4)));
        page.addView(new Strip(hourly, at), lp(MATCH, dp(80), 0, dp(18), 0, dp(18), dp(6)));

        measures(cur, hourly, daily, at);
        page.addView(strong("Next days", 16f, text), lp(MATCH, WRAP, 0, dp(22), dp(20), dp(22), dp(2)));
        days(daily);
        LinearLayout end = row();
        String updated = android.text.format.DateFormat.getTimeFormat(getContext()).format(new Date(host.weatherAt()));
        end.addView(label((status.isEmpty() ? "Updated " + updated : status + ", " + updated)
                + "\nData from Open-Meteo", 12.5f, sub), lp(0, WRAP, 1f, dp(4), 0, 0, 0));
        end.addView(textButton("Update", () -> host.askWeather(true)));
        page.addView(end, lp(MATCH, WRAP, 0, dp(18), dp(14), dp(14), 0));
    }

    /** Every measure of the moment, three in a row between hairlines. */
    private void measures(JSONObject cur, JSONObject hourly, JSONObject daily, int at) {
        java.util.List<View> all = new java.util.ArrayList<>();
        measure(all, "Feels like", cur.optDouble("apparent_temperature", Double.NaN), "\u00b0", -1);
        double v = cur.optDouble("relative_humidity_2m", Double.NaN);
        measure(all, "Humidity", v, "%", (float) v / 100f);
        JSONArray chance = hourly.optJSONArray("precipitation_probability");
        v = chance == null ? Double.NaN : chance.optDouble(at, Double.NaN);
        measure(all, "Chance of rain", v, "%", (float) v / 100f);
        v = cur.optDouble("wind_speed_10m", Double.NaN);
        double dir = cur.optDouble("wind_direction_10m", Double.NaN);
        String[] rose = { "N", "NE", "E", "SE", "S", "SW", "W", "NW" };
        measure(all, "Wind", v, " km/h" + (Double.isNaN(dir) ? "" : " " + rose[(int) Math.round(dir / 45) % 8]), -1);
        measure(all, "Gusts", cur.optDouble("wind_gusts_10m", Double.NaN), " km/h", -1);
        v = cur.optDouble("cloud_cover", Double.NaN);
        measure(all, "Clouds", v, "%", (float) v / 100f);
        v = first(daily, "precipitation_sum");
        if (!Double.isNaN(v))
            all.add(fact("Rain today", String.format(Locale.US, v < 10 ? "%.1f" : "%.0f", v), " mm", -1));
        v = cur.optDouble("uv_index", Double.NaN);
        measure(all, "UV index", v, v < 3 ? " low" : v < 6 ? " medium" : v < 8 ? " high" : " very high", -1);
        measure(all, "Pressure", cur.optDouble("pressure_msl", Double.NaN), " hPa", -1);
        v = cur.optDouble("visibility", Double.NaN);
        measure(all, "Visibility", v >= 1000 ? v / 1000 : v, v >= 1000 ? " km" : " m", -1);
        measure(all, "Dew point", cur.optDouble("dew_point_2m", Double.NaN), "\u00b0", -1);
        String up = text(daily, "sunrise"), down = text(daily, "sunset");
        if (up != null)
            all.add(fact("Sunrise", clock(up), "", -1));
        if (down != null)
            all.add(fact("Sunset", clock(down), "", -1));
        if (up != null && down != null && minutes(down) > minutes(up))
            all.add(fact("Daylight", (minutes(down) - minutes(up)) / 60 + "", " h " + (minutes(down) - minutes(up)) % 60
                    + " min", -1));
        float moon = Landscape.moonNow();
        String[] phase = { "New", "Crescent", "First quarter", "Gibbous", "Full", "Gibbous", "Last quarter", "Crescent" };
        TextView name = single(strong(phase[Math.round(moon * 8) % 8], 16f, text));
        all.add(box("Moon", name, Math.round((1 - (float) Math.cos(2 * Math.PI * moon)) * 50) / 100f));
        for (int i = 0; i < all.size(); i += 3) {
            page.addView(rule(), lp(MATCH, Math.max(1, dp(1)), 0, dp(18), 0, dp(18), 0));
            LinearLayout r = row();
            r.setGravity(Gravity.TOP);
            for (int j = i; j < i + 3; j++) {
                if (j > i) {
                    View side = new View(getContext());
                    side.setBackgroundColor(line);
                    r.addView(side, lp(Math.max(1, dp(1)), dp(68), 0, 0, 0, 0, 0));
                }
                r.addView(j < all.size() ? all.get(j) : new View(getContext()),
                        lp(0, j < all.size() ? dp(68) : 1, 1f, 0, 0, 0, 0));
            }
            page.addView(r, lp(MATCH, WRAP, 0, dp(18), 0, dp(18), 0));
        }
        page.addView(rule(), lp(MATCH, Math.max(1, dp(1)), 0, dp(18), 0, dp(18), 0));
    }

    private void measure(java.util.List<View> all, String name, double v, String unit, float share) {
        if (!Double.isNaN(v))
            all.add(fact(name, String.valueOf(round(v)), unit, share));
    }

    private View fact(String name, String value, String unit, float share) {
        android.text.SpannableString s = new android.text.SpannableString(value + unit);
        if (unit.length() > 1) {
            int a = value.length(), b = s.length();
            s.setSpan(new android.text.style.RelativeSizeSpan(0.66f), a, b, 0);
            s.setSpan(new android.text.style.ForegroundColorSpan(sub), a, b, 0);
        }
        return box(name, single(strong("", 19f, text)), share, s);
    }

    private View box(String name, TextView value, float share, CharSequence... words) {
        if (words.length > 0)
            value.setText(words[0]);
        value.setAutoSizeTextTypeUniformWithConfiguration(11, words.length > 0 ? 19 : 16, 1,
                android.util.TypedValue.COMPLEX_UNIT_SP);
        value.setGravity(Gravity.CENTER_VERTICAL);
        value.setFontFeatureSettings("tnum");
        LinearLayout c = column();
        c.setPadding(dp(10), dp(9), dp(8), 0);
        c.addView(single(label(name, 12.5f, sub)));
        c.addView(value, lp(MATCH, dp(25), 0, 0, dp(2), 0, 0));
        if (share >= 0) {
            FrameLayout bar = new FrameLayout(getContext());
            bar.setBackground(fill(line, 2));
            View on = new View(getContext());
            on.setBackground(fill(accent, 2));
            on.setPivotX(0f);
            on.setScaleX(Math.max(0f, Math.min(1f, share)));
            bar.addView(on, new LayoutParams(MATCH, MATCH));
            c.addView(bar, lp(MATCH, dp(3), 0, 0, dp(4), dp(6), 0));
        }
        return c;
    }

    /** The next hours in one low curve. */
    private final class Strip extends View {
        private final float[] v = new float[8];
        private final String[] hour = new String[8];
        private int n = 0;
        private float lo = 99, hi = -99;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path curve = new Path(), under = new Path();

        Strip(JSONObject h, int at) {
            super(SideWeatherPage.this.getContext());
            JSONArray t = h.optJSONArray("temperature_2m"), time = h.optJSONArray("time");
            for (int i = at; t != null && time != null && i < t.length() && n < 8; i += 2) {
                v[n] = n == 0 ? host.weatherTemp() : (float) t.optDouble(i, 0);
                lo = Math.min(lo, v[n]);
                hi = Math.max(hi, v[n]);
                hour[n] = n == 0 ? "Now" : clock(time.optString(i).substring(11)).replace(":00", "");
                n++;
            }
            setContentDescription("Temperature of the next hours");
        }

        @Override
        protected void onDraw(Canvas c) {
            if (n < 2)
                return;
            float l = 6 * d, step = (getWidth() - 2 * l) / (n - 1), base = 60 * d;
            curve.rewind();
            for (int i = 0; i < n; i++) {
                float x = l + i * step, y = 42 * d - (v[i] - lo) / Math.max(1f, hi - lo) * 20 * d;
                if (i == 0)
                    curve.moveTo(x, y);
                else {
                    float py = 42 * d - (v[i - 1] - lo) / Math.max(1f, hi - lo) * 20 * d;
                    curve.cubicTo(x - step / 2, py, x - step / 2, y, x, y);
                }
            }
            under.rewind();
            under.addPath(curve);
            under.lineTo(l + (n - 1) * step, base);
            under.lineTo(l, base);
            under.close();
            p.setStyle(Paint.Style.FILL);
            p.setColor(alpha(accent, 0x22));
            c.drawPath(under, p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(2.2f * d);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setColor(accent);
            c.drawPath(curve, p);
            p.setStyle(Paint.Style.FILL);
            for (int i = 0; i < n; i++) {
                float x = l + i * step, y = 42 * d - (v[i] - lo) / Math.max(1f, hi - lo) * 20 * d;
                p.setTextAlign(i == 0 ? Paint.Align.LEFT : i == n - 1 ? Paint.Align.RIGHT : Paint.Align.CENTER);
                if (i == 0)
                    x -= l / 2;
                else if (i == n - 1)
                    x += l / 2;
                p.setTypeface(weight(600));
                p.setTextSize(13 * d);
                p.setColor(text);
                c.drawText(round(v[i]) + "\u00b0", x, y - 8 * d, p);
                p.setTypeface(face);
                p.setTextSize(12 * d);
                p.setColor(sub);
                c.drawText(hour[i], x, 76 * d, p);
            }
        }
    }

    // ── Forecast ────────────────────────────────────────────────────────────

    private void forecast(JSONObject cur, JSONObject hourly, JSONObject daily, int at) throws Exception {
        int code = host.weatherCode();
        boolean day = host.weatherDay();
        LinearLayout big = row();
        big.addView(degrees(host.weatherTemp(), 104f), lp(0, WRAP, 1f, 0, 0, 0, 0));
        big.addView(icon(weatherIcon(code, day), accent, 92, 92, host.weatherName(code, day), null));
        lead.addView(big, lp(MATCH, WRAP, 0, dp(20), dp(12), dp(30), 0));
        JSONArray max = daily.getJSONArray("temperature_2m_max"), min = daily.getJSONArray("temperature_2m_min");
        lead.addView(strong(host.weatherName(code, day), 19f, text), lp(MATCH, WRAP, 0, dp(24), dp(4), dp(24), 0));
        TextView words = label("High " + round(max.getDouble(0)) + "\u00b0, low " + round(min.getDouble(0))
                + "\u00b0. " + rainWords(hourly, at), 15f, sub);
        words.setLineSpacing(0, 1.2f);
        lead.addView(words, lp(MATCH, WRAP, 0, dp(24), dp(5), dp(24), 0));

        LinearLayout box = cardColumn(0, 14);
        box.addView(new Hours(getContext(), hourly, at), lp(MATCH, dp(182), 0, 0, 0, 0, 0));
        card(box, WRAP, 18);

        double lo = 99, hi = -99;
        String[] names = dayNames(daily.getJSONArray("time"), false);
        for (int i = 0; i < names.length; i++) {
            lo = Math.min(lo, min.optDouble(i, lo));
            hi = Math.max(hi, max.optDouble(i, hi));
        }
        JSONArray codes = daily.getJSONArray("weather_code"),
                rain = daily.optJSONArray("precipitation_probability_max");
        LinearLayout days = cardColumn(16, 4);
        for (int i = 0; i < names.length; i++) {
            if (i > 0)
                days.addView(rule());
            LinearLayout r = row();
            r.addView(single(label(names[i], 15.5f, text)), lp(dp(92), WRAP, 0, 0, 0, 0, 0));
            r.addView(icon(weatherIcon(codes.optInt(i), true), text, 23, 26, null, null));
            int p = rain != null ? rain.optInt(i, 0) : 0;
            TextView chance = label(p >= 10 ? p + "%" : "", 13f, sub);
            chance.setGravity(Gravity.CENTER);
            r.addView(chance, lp(dp(42), WRAP, 0, 0, 0, 0, 0));
            TextView a = label(round(min.optDouble(i)) + "\u00b0", 15f, sub);
            a.setGravity(Gravity.END);
            r.addView(a, lp(dp(32), WRAP, 0, 0, 0, dp(10), 0));
            r.addView(new Range(getContext(), (float) ((min.optDouble(i) - lo) / Math.max(1, hi - lo)),
                    (float) ((max.optDouble(i) - lo) / Math.max(1, hi - lo)), false), lp(0, dp(20), 1f, 0, 0, 0, 0));
            TextView b = strong(round(max.optDouble(i)) + "\u00b0", 15f, text);
            b.setGravity(Gravity.END);
            r.addView(b, lp(dp(36), WRAP, 0, 0, 0, 0, 0));
            days.addView(r, lp(MATCH, dp(46), 0, 0, 0, 0, 0));
        }
        card(days, WRAP, 10);
        facts(cur, daily, beside() ? 8 : 20);
    }

    // ── Sun path ────────────────────────────────────────────────────────────

    private static int minutes(String t) {
        try {
            return Integer.parseInt(t.substring(0, 2)) * 60 + Integer.parseInt(t.substring(3, 5));
        } catch (Exception e) {
            return -1;
        }
    }

    private void sunPath(JSONObject cur, JSONObject hourly, JSONObject daily, int at, String now) throws Exception {
        String up = text(daily, "sunrise"), down = text(daily, "sunset");
        int a = up == null ? -1 : minutes(up), b = down == null ? -1 : minutes(down);
        FrameLayout sky = new FrameLayout(getContext());
        sky.addView(new Sky(a, b, minutes(now.substring(11))), new LayoutParams(MATCH, MATCH));
        LinearLayout mid = column();
        mid.setGravity(Gravity.CENTER_HORIZONTAL);
        mid.addView(degrees(host.weatherTemp(), 82f), lp(WRAP, WRAP, 0, 0, 0, 0, 0));
        mid.addView(label(host.weatherName(host.weatherCode(), host.weatherDay()), 16f, sub),
                lp(WRAP, WRAP, 0, 0, 0, 0, 0));
        sky.addView(mid, new LayoutParams(WRAP, WRAP, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL));
        ((LayoutParams) mid.getLayoutParams()).bottomMargin = dp(14);
        lead.addView(sky, lead == page || large() ? lp(MATCH, dp(lead == page ? 226 : 340), 0, dp(18), dp(6), dp(18), 0)
                : lp(MATCH, 0, 1f, dp(18), dp(6), dp(18), 0));
        LinearLayout r = row();
        r.addView(label(up == null ? "" : clock(up), 14.5f, sub));
        TextView light = label(b > a && a >= 0 ? (b - a) / 60 + " h " + (b - a) % 60 + " min of light" : "", 14.5f, sub);
        light.setGravity(Gravity.CENTER);
        r.addView(light, lp(0, WRAP, 1f, 0, 0, 0, 0));
        r.addView(label(down == null ? "" : clock(down), 14.5f, sub));
        lead.addView(r, lp(MATCH, WRAP, 0, dp(26), dp(12), dp(26), 0));

        JSONArray t = hourly.getJSONArray("temperature_2m"), time = hourly.getJSONArray("time"),
                k = hourly.optJSONArray("weather_code"), sun = hourly.optJSONArray("is_day");
        LinearLayout next = raise(row(), panel(card, 18));
        next.setPadding(dp(6), dp(14), dp(6), dp(14));
        for (int i = 0; i < 6; i++) {
            int h = at + i * 3;
            if (h >= t.length())
                break;
            boolean day = sun == null || sun.optInt(h, 1) == 1;
            next.addView(cell(i == 0 ? "Now" : clock(time.optString(h).substring(11)),
                    weatherIcon(k == null ? 0 : k.optInt(h), day),
                    round(i == 0 ? host.weatherTemp() : t.optDouble(h)) + "\u00b0", null),
                    lp(0, WRAP, 1f, 0, 0, 0, 0));
        }
        card(next, WRAP, 18);
        TextView rain = label(rainWords(hourly, at), 15f, sub);
        page.addView(rain, lp(MATCH, WRAP, 0, dp(24), dp(14), dp(24), 0));
        facts(cur, daily, 4);
        days(daily);
    }

    private LinearLayout cell(String over, String icon, String strong, String under) {
        LinearLayout c = column();
        c.setGravity(Gravity.CENTER_HORIZONTAL);
        c.addView(single(label(over, 13.5f, sub)), lp(WRAP, WRAP, 0, 0, 0, 0, 0));
        c.addView(icon(icon, text, 23, 26, null, null), lp(dp(26), dp(26), 0, 0, dp(12), 0, dp(11)));
        c.addView(strong(strong, 16.5f, text), lp(WRAP, WRAP, 0, 0, 0, 0, 0));
        if (under != null)
            c.addView(label(under, 14f, sub), lp(WRAP, WRAP, 0, 0, dp(4), 0, 0));
        return c;
    }

    private void days(JSONObject daily) throws Exception {
        String[] names = dayNames(daily.getJSONArray("time"), true);
        JSONArray max = daily.getJSONArray("temperature_2m_max"), min = daily.getJSONArray("temperature_2m_min"),
                codes = daily.getJSONArray("weather_code");
        LinearLayout r = raise(row(), panel(card, 18));
        r.setPadding(dp(6), dp(14), dp(6), dp(14));
        for (int i = 1; i < names.length; i++)
            r.addView(cell(names[i], weatherIcon(codes.optInt(i), true), round(max.optDouble(i)) + "\u00b0",
                    round(min.optDouble(i)) + "\u00b0"), lp(0, WRAP, 1f, 0, 0, 0, 0));
        card(r, WRAP, 10);
    }

    /** The way of the sun from its rise to its set, and where it is now. */
    private final class Sky extends View {
        private final int up, down, now;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path way = new Path(), gone = new Path(), under = new Path();
        private final float[] at = new float[2];

        Sky(int up, int down, int now) {
            super(SideWeatherPage.this.getContext());
            this.up = up;
            this.down = down;
            this.now = now;
        }

        @Override
        protected void onSizeChanged(int w, int h, int ow, int oh) {
            float base = h - 2 * d, l = 24 * d, r = w - 24 * d, high = base - 30 * d;
            way.rewind();
            way.moveTo(l, base);
            // Half an ellipse, as wide as the card.
            way.arcTo(l, base - high, r, base + high, 180, 180, false);
            float share = up < 0 || down <= up ? -1f : (now - up) / (float) (down - up);
            android.graphics.PathMeasure m = new android.graphics.PathMeasure(way, false);
            gone.rewind();
            under.rewind();
            if (share <= 0f || share >= 1f) {
                at[0] = share <= 0f ? l : r;
                at[1] = base;
            } else {
                m.getSegment(0, m.getLength() * share, gone, true);
                m.getPosTan(m.getLength() * share, at, null);
                under.addPath(gone);
                under.lineTo(at[0], base);
                under.lineTo(l, base);
                under.close();
            }
            glow = new android.graphics.LinearGradient(0, base - high, 0, base, alpha(accent, 0x4A), alpha(accent, 0),
                    android.graphics.Shader.TileMode.CLAMP);
        }

        private android.graphics.Shader glow;

        @Override
        protected void onDraw(Canvas c) {
            float base = getHeight() - 2 * d;
            p.setStyle(Paint.Style.FILL);
            p.setColor(0xFF000000);
            p.setShader(glow);
            c.drawPath(under, p);
            p.setShader(null);
            p.setColor(line);
            c.drawRect(0, base - d / 2, getWidth(), base + d / 2, p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeWidth(2.5f * d);
            p.setColor(mix(bg, text, 0.28f));
            p.setPathEffect(new android.graphics.DashPathEffect(new float[] { 0.1f, 9 * d }, 0));
            c.drawPath(way, p);
            p.setPathEffect(null);
            p.setColor(accent);
            p.setStrokeWidth(3 * d);
            c.drawPath(gone, p);
            p.setStyle(Paint.Style.FILL);
            if (up < 0)
                return;
            boolean night = at[1] == base;
            p.setColor(night ? mix(bg, accent, 0.5f) : alpha(accent, 0x50));
            c.drawCircle(at[0], at[1], (night ? 6 : 22) * d, p);
            if (!night) {
                p.setColor(accent);
                c.drawCircle(at[0], at[1], 11 * d, p);
            }
        }
    }

    // ── Week ────────────────────────────────────────────────────────────────

    private void week(JSONObject cur, JSONObject hourly, JSONObject daily, int at) throws Exception {
        LinearLayout now = row();
        now.addView(degrees(host.weatherTemp(), 66f));
        LinearLayout words = column();
        TextView name = strong(host.weatherName(host.weatherCode(), host.weatherDay()), 17f, text);
        words.addView(name);
        TextView rain = label(rainWords(hourly, at), 14.5f, sub);
        words.addView(rain, lp(MATCH, WRAP, 0, 0, dp(4), 0, 0));
        now.addView(words, lp(0, WRAP, 1f, dp(18), 0, 0, 0));
        lead.addView(now, lp(MATCH, WRAP, 0, dp(22), dp(14), dp(22), dp(18)));

        String[] names = dayNames(daily.getJSONArray("time"), true);
        JSONArray max = daily.getJSONArray("temperature_2m_max"), min = daily.getJSONArray("temperature_2m_min"),
                codes = daily.getJSONArray("weather_code"),
                chance = daily.optJSONArray("precipitation_probability_max");
        double lo = 99, hi = -99;
        for (int i = 0; i < names.length; i++) {
            lo = Math.min(lo, min.optDouble(i, lo));
            hi = Math.max(hi, max.optDouble(i, hi));
        }
        LinearLayout cols = row();
        cols.setClipChildren(false);
        for (int i = 0; i < names.length; i++) {
            LinearLayout c = raise(column(), panel(i == 0 ? tint(text, 0.09f) : card, 16));
            c.setGravity(Gravity.CENTER_HORIZONTAL);
            c.setPadding(0, dp(13), 0, dp(13));
            c.addView(single(i == 0 ? strong(names[i], 13.5f, text) : label(names[i], 13.5f, sub)),
                    lp(WRAP, WRAP, 0, 0, 0, 0, 0));
            String what = weatherIcon(codes.optInt(i), true);
            c.addView(icon(what, i == 0 ? accent : text, 24, 26, null, null),
                    lp(dp(26), dp(26), 0, 0, dp(11), 0, dp(8)));
            Range bar = new Range(getContext(), (float) ((min.optDouble(i) - lo) / Math.max(1, hi - lo)),
                    (float) ((max.optDouble(i) - lo) / Math.max(1, hi - lo)), true);
            bar.low = round(min.optDouble(i)) + "\u00b0";
            bar.high = round(max.optDouble(i)) + "\u00b0";
            c.addView(bar, lp(MATCH, 0, 1f, 0, 0, 0, 0));
            c.addView(label((chance == null ? 0 : chance.optInt(i)) + "%", 13f, faint), lp(WRAP, WRAP, 0, 0, dp(6), 0, 0));
            c.setContentDescription(names[i] + ", " + host.weatherName(codes.optInt(i), true) + ", " + bar.high + " to "
                    + bar.low);
            cols.addView(c, lp(0, MATCH, i == 0 ? 1.32f : 1f, i == 0 ? 0 : dp(5), 0, 0, 0));
        }
        card(cols, dp(lead == page || large() ? 400 : 290), 0);
        LinearLayout box = cardColumn(0, 14);
        box.addView(new Hours(getContext(), hourly, at), lp(MATCH, dp(182), 0, 0, 0, 0, 0));
        card(box, WRAP, 10);
        facts(cur, daily, beside() ? 8 : 20);
    }

    /** "14:00" as the phone writes the time. */
    private String clock(String t) {
        if (android.text.format.DateFormat.is24HourFormat(getContext()) || t.length() < 5)
            return t;
        int h = Integer.parseInt(t.substring(0, 2));
        String m = t.substring(3, 5);
        return (h % 12 == 0 ? 12 : h % 12) + ("00".equals(m) ? "" : ":" + m) + (h < 12 ? " AM" : " PM");
    }

    private String rainWords(JSONObject hourly, int at) {
        JSONArray p = hourly.optJSONArray("precipitation_probability"), t = hourly.optJSONArray("time"),
                k = hourly.optJSONArray("weather_code");
        if (p == null || t == null)
            return "";
        for (int i = at; i < Math.min(at + 12, p.length()); i++)
            if (p.optInt(i) >= 50) {
                String what = k != null && "snow".equals(weatherIcon(k.optInt(i), true)) ? "Snow" : "Rain";
                return i == at ? what + " likely now." : what + " likely around " + clock(t.optString(i).substring(11)) + ".";
            }
        return "No rain expected in the next 12 hours.";
    }

    private void facts(JSONObject cur, JSONObject daily, int most) {
        java.util.List<String[]> all = new java.util.ArrayList<>();
        add(all, "Feels like", cur, "apparent_temperature", "\u00b0", "");
        double wind = cur.optDouble("wind_speed_10m", Double.NaN), dir = cur.optDouble("wind_direction_10m", Double.NaN);
        if (!Double.isNaN(wind)) {
            String[] rose = { "north", "north-east", "east", "south-east", "south", "south-west", "west",
                    "north-west" };
            all.add(new String[] { "Wind", round(wind) + " km/h",
                    Double.isNaN(dir) ? "" : "from " + rose[(int) Math.round(dir / 45) % 8] });
        }
        double dew = cur.optDouble("dew_point_2m", Double.NaN);
        add(all, "Humidity", cur, "relative_humidity_2m", "%",
                Double.isNaN(dew) ? "" : "dew point " + round(dew) + "\u00b0");
        double uv = cur.optDouble("uv_index", Double.NaN), top = first(daily, "uv_index_max");
        if (!Double.isNaN(uv))
            all.add(new String[] { "UV index", String.valueOf(round(uv)),
                    Double.isNaN(top) ? "" : (top < 3 ? "low" : top < 6 ? "moderate" : top < 8 ? "high" : "very high") });
        String[] sun = { text(daily, "sunrise"), text(daily, "sunset") };
        if (sun[0] != null)
            all.add(new String[] { "Sunrise", clock(sun[0]), "" });
        if (sun[1] != null)
            all.add(new String[] { "Sunset", clock(sun[1]), "" });
        double sum = first(daily, "precipitation_sum");
        if (!Double.isNaN(sum))
            all.add(new String[] { "Rain today", String.format(Locale.US, sum < 10 ? "%.1f mm" : "%.0f mm", sum), "" });
        add(all, "Pressure", cur, "pressure_msl", " hPa", "");
        double see = cur.optDouble("visibility", Double.NaN);
        if (!Double.isNaN(see))
            all.add(new String[] { "Visibility", see >= 1000 ? round(see / 1000) + " km" : round(see) + " m", "" });
        // The two everyone looks for come first; the short list has the best four.
        LinearLayout r = null;
        int n = Math.min(most, all.size());
        for (int i = 0; i < n; i++) {
            boolean left = i % 2 == 0;
            if (left) {
                r = row();
                r.setClipChildren(false);
                if (beside() && style != SideStyles.SUN)
                    lead.addView(r, lp(MATCH, WRAP, 0, dp(18), dp(i == 0 ? 18 : 10), dp(18), 0));
                else
                    card(r, WRAP, 10);
            }
            String[] f = all.get(i);
            LinearLayout c = cardColumn(16, 14);
            c.addView(icon(mark(f[0]), link, 20, 21, null, null));
            c.addView(single(strong(f[1], 18.5f, text)), lp(MATCH, WRAP, 0, 0, dp(11), 0, 0));
            c.addView(single(label(f[2].isEmpty() ? f[0] : f[0] + ", " + f[2], 14f, sub)),
                    lp(MATCH, WRAP, 0, 0, dp(4), 0, 0));
            r.addView(c, lp(0, WRAP, 1f, left ? 0 : dp(5), 0, left ? dp(5) : 0, 0));
        }
        if (n % 2 == 1)
            r.addView(new View(getContext()), lp(0, 1, 1f, dp(5), 0, 0, 0));
    }

    private static String mark(String name) {
        switch (name) {
            case "Wind":
                return "wind";
            case "Humidity":
                return "drop";
            case "Rain today":
                return "rain";
            case "UV index":
            case "Sunrise":
                return "sun";
            case "Sunset":
                return "moon";
            case "Visibility":
                return "fog";
            case "Pressure":
                return "gauge";
            default:
                return "heat";
        }
    }

    private static void add(java.util.List<String[]> all, String name, JSONObject o, String key, String unit,
            String note) {
        double v = o.optDouble(key, Double.NaN);
        if (!Double.isNaN(v))
            all.add(new String[] { name, round(v) + unit, note });
    }

    private static double first(JSONObject o, String key) {
        JSONArray a = o.optJSONArray(key);
        return a == null ? Double.NaN : a.optDouble(0, Double.NaN);
    }

    private static String text(JSONObject o, String key) {
        JSONArray a = o.optJSONArray(key);
        String s = a == null ? "" : a.optString(0);
        return s.length() >= 16 ? s.substring(11, 16) : null;
    }

    /** The span of one day on the scale of the week, lying or standing. */
    private final class Range extends View {
        private final float a, b;
        private final boolean stands;
        private String low, high;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private android.graphics.Shader shade;

        Range(Context c, float a, float b, boolean stands) {
            super(c);
            this.a = a;
            this.b = b;
            this.stands = stands;
        }

        @Override
        protected void onSizeChanged(int w, int h, int ow, int oh) {
            // The ends of the scale have a colour of their own.
            int cold = mix(bg, sub, 0.75f);
            shade = stands ? new android.graphics.LinearGradient(0, h - 24 * d, 0, 24 * d, cold, accent,
                    android.graphics.Shader.TileMode.CLAMP)
                    : new android.graphics.LinearGradient(0, 0, w, 0, cold, accent,
                            android.graphics.Shader.TileMode.CLAMP);
        }

        @Override
        protected void onDraw(Canvas c) {
            float t = 2.5f * d;
            if (!stands) {
                float y = getHeight() / 2f, w = getWidth() - 2 * t;
                p.setColor(line);
                c.drawRoundRect(0, y - t, getWidth(), y + t, t, t, p);
                p.setColor(0xFF000000);
                p.setShader(shade);
                c.drawRoundRect(w * a, y - t, Math.max(w * a + 4 * t, w * b + 2 * t), y + t, t, t, p);
                p.setShader(null);
                return;
            }
            float x = getWidth() / 2f, top = 24 * d, room = getHeight() - 48 * d, r = 6 * d,
                    y0 = top + room * (1 - b), y1 = Math.max(y0 + 2 * r, top + room * (1 - a));
            p.setColor(0xFF000000);
            p.setShader(shade);
            c.drawRoundRect(x - r, y0, x + r, y1, r, r, p);
            p.setShader(null);
            p.setTextAlign(Paint.Align.CENTER);
            p.setTypeface(weight(700));
            p.setTextSize(15 * d);
            p.setColor(text);
            c.drawText(high, x + 2 * d, y0 - 8 * d, p);
            p.setTypeface(face);
            p.setTextSize(13.5f * d);
            p.setColor(sub);
            c.drawText(low, x + 2 * d, y1 + 18 * d, p);
        }
    }

    /** 24 hours: a line for the temperature, bars for the chance of rain. */
    @SuppressLint("ClickableViewAccessibility")
    private final class Hours extends View {
        private final int n;
        private final float[] temp;
        private final int[] rain;
        private final String[] hour, icons, names;
        private int at = 0;
        private float x0, y0;
        private float lo = 99, hi = -99;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path curve = new Path(), area = new Path();
        private final java.util.HashMap<String, Glyph> marks = new java.util.HashMap<>();

        Hours(Context c, JSONObject h, int from) {
            super(c);
            JSONArray t = h.optJSONArray("temperature_2m"), r = h.optJSONArray("precipitation_probability"),
                    k = h.optJSONArray("weather_code"), sun = h.optJSONArray("is_day"), time = h.optJSONArray("time");
            n = t == null || time == null ? 0 : Math.max(0, Math.min(25, t.length() - from));
            temp = new float[n];
            rain = new int[n];
            hour = new String[n];
            icons = new String[n];
            names = new String[n];
            for (int i = 0; i < n; i++) {
                temp[i] = (float) t.optDouble(from + i, i > 0 ? temp[i - 1] : 0);
                rain[i] = r == null ? 0 : r.optInt(from + i, 0);
                hour[i] = clock(time.optString(from + i).substring(11));
                int code = k == null ? 0 : k.optInt(from + i);
                boolean day = sun == null || sun.optInt(from + i, 1) == 1;
                icons[i] = weatherIcon(code, day);
                names[i] = host.weatherName(code, day);
                lo = Math.min(lo, temp[i]);
                hi = Math.max(hi, temp[i]);
            }
            p.setTypeface(face);
            setContentDescription("Temperature and rain for the next 24 hours");
        }

        private float x(int i) {
            return 24 * d + (getWidth() - 48 * d) * i / Math.max(1, n - 1);
        }

        private float y(int i) {
            return 62 * d + 48 * d * (1f - (temp[i] - lo) / Math.max(1f, hi - lo));
        }

        @Override
        protected void onDraw(Canvas c) {
            if (n < 2)
                return;
            // What the chosen hour says.
            p.setStyle(Paint.Style.FILL);
            p.setTextAlign(Paint.Align.LEFT);
            p.setTypeface(weight(600));
            p.setTextSize(16 * d);
            p.setColor(text);
            String when = at == 0 ? "Now" : hour[at];
            c.drawText(when, 18 * d, 16 * d, p);
            float w = p.measureText(when);
            p.setTypeface(face);
            p.setColor(sub);
            c.drawText(Math.round(temp[at]) + "\u00b0, " + names[at].toLowerCase(Locale.ROOT) + ", rain " + rain[at]
                    + "%", 18 * d + w + 10 * d, 16 * d, p);

            float base = 150 * d, bar = Math.min(8 * d, (getWidth() - 40 * d) / n * 0.6f);
            p.setColor(line);
            c.drawRect(20 * d, base, getWidth() - 20 * d, base + Math.max(1f, d), p);
            curve.rewind();
            curve.moveTo(x(0), y(0));
            for (int i = 1; i < n; i++) {
                float mid = (x(i - 1) + x(i)) / 2f;
                curve.cubicTo(mid, y(i - 1), mid, y(i), x(i), y(i));
            }
            area.rewind();
            area.addPath(curve);
            area.lineTo(x(n - 1), base);
            area.lineTo(x(0), base);
            area.close();
            p.setColor(alpha(accent, 0x24));
            c.drawPath(area, p);
            for (int i = 0; i < n; i++) {
                float h = 30 * d * rain[i] / 100f;
                p.setColor(i == at ? sub : mix(bg, sub, 0.7f));
                if (rain[i] >= 5)
                    c.drawRoundRect(x(i) - bar / 2, base - h, x(i) + bar / 2, base, 2 * d, 2 * d, p);
            }
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(3 * d);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setColor(accent);
            c.drawPath(curve, p);
            p.setStyle(Paint.Style.FILL);
            p.setColor(mix(bg, text, 0.2f));
            c.drawRect(x(at) - 0.5f * d, y(at), x(at) + 0.5f * d, base, p);
            p.setColor(text);
            c.drawCircle(x(at), y(at), 5.5f * d, p);

            p.setTextSize(12 * d);
            p.setTextAlign(Paint.Align.CENTER);
            for (int i = 0; i < n; i += 4) {
                Glyph g = marks.get(icons[i]);
                if (g == null)
                    marks.put(icons[i], g = new Glyph(icons[i], sub, d));
                int gx = Math.round(x(i)), s = dp(10);
                g.setBounds(gx - s, dp(27), gx + s, dp(27) + 2 * s);
                g.draw(c);
                p.setColor(sub);
                c.drawText(i == 0 ? "Now" : hour[i], x(i), 172 * d, p);
            }
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            int a = e.getActionMasked();
            if (a == MotionEvent.ACTION_DOWN) {
                x0 = e.getX();
                y0 = e.getY();
                return true;
            }
            int slop = ViewConfiguration.get(getContext()).getScaledTouchSlop();
            if (a == MotionEvent.ACTION_UP && Math.hypot(e.getX() - x0, e.getY() - y0) < slop && n > 1) {
                at = Math.max(0, Math.min(n - 1,
                        Math.round((e.getX() - 24 * d) / (getWidth() - 48 * d) * (n - 1))));
                invalidate();
            }
            return true;
        }
    }
}
