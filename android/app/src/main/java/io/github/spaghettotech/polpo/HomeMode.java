package io.github.spaghettotech.polpo;

import android.content.SharedPreferences;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.Iterator;
import java.util.Map;

/**
 * The two homes one can start from. Each is only a set of the switches and
 * places that Customisation offers one by one, so everything can be mixed
 * afterwards. What is on the home while a mode is left is kept for it, and is
 * there again when one comes back.
 */
final class HomeMode {
    static final int TERMINAL = 0, MODERN = 1;
    static final String[] NAMES = { "Terminal", "Modern" };
    static final String PREF = "home_mode", ASK = "home_mode_ask", KEPT = "home_mode_kept_",
            BEFORE = "home_mode_before_";

    private static final String[] PARTS = { "element_visible_", "layout_", "shape_", "show_div_", "lines_",
            "widget_enabled_", "widget_pinned_", "widget_x_", "widget_y_", "widget_w_", "widget_h_", "widget_ref_" };
    private static final String[] WHOLE = { "widget_hide_header", "widget_hide_app_names", "widget_icon_max",
            "side_screen_left", "side_screen_right", "swipe_up_apps_enabled" };

    private HomeMode() {
    }

    /** True for a setting that belongs to the home and not to the look or the content. */
    static boolean owns(String key) {
        if (key.startsWith("layout_home_shape") || key.startsWith("layout_bar_")
                || key.startsWith("shape_") && key.contains("float_win_"))
            return false; // the kind of screen, the editor's own bar, window sizes
        for (String p : PARTS)
            if (key.startsWith(p))
                return true;
        for (String w : WHOLE)
            if (key.equals(w))
                return true;
        return false;
    }

    /** Everything the home is made of, in one text. */
    static String pack(SharedPreferences prefs, boolean font) {
        JSONObject out = new JSONObject();
        try {
            for (Map.Entry<String, ?> e : prefs.getAll().entrySet()) {
                Object v = e.getValue();
                if (!owns(e.getKey()) && !(font && e.getKey().equals("launcher_font")))
                    continue;
                // The kind goes in front: JSON does not tell 1 from 1.0.
                String kind = v instanceof Float ? "f" : v instanceof Integer ? "i" : v instanceof Boolean ? "b"
                        : v instanceof String ? "s" : null;
                if (kind != null)
                    out.put(e.getKey(), kind + v);
            }
        } catch (JSONException ignored) {
        }
        return out.toString();
    }

    /** Puts a packed home in place of the one there is. False when the text is not one. */
    static boolean unpack(SharedPreferences prefs, SharedPreferences.Editor edit, String text, boolean font) {
        if (text == null)
            return false;
        try {
            JSONObject in = new JSONObject(text);
            if (in.length() == 0)
                return false;
            clear(prefs, edit);
            for (Iterator<String> it = in.keys(); it.hasNext();) {
                String key = it.next(), v = in.getString(key), rest = v.substring(1);
                if (!owns(key) && !(font && key.equals("launcher_font")))
                    continue;
                switch (v.charAt(0)) {
                    case 'f':
                        edit.putFloat(key, Float.parseFloat(rest));
                        break;
                    case 'i':
                        edit.putInt(key, Integer.parseInt(rest));
                        break;
                    case 'b':
                        edit.putBoolean(key, Boolean.parseBoolean(rest));
                        break;
                    default:
                        edit.putString(key, rest);
                }
            }
            return true;
        } catch (JSONException | RuntimeException e) {
            return false;
        }
    }

    static void clear(SharedPreferences prefs, SharedPreferences.Editor edit) {
        for (String key : prefs.getAll().keySet())
            if (owns(key))
                edit.remove(key);
    }

    /**
     * The places of the Modern home in dp, {x, y, w, h} each: clock, weather,
     * calendar, music, favourite apps. The apps stand at the bottom, where the
     * thumb is; what is left over stays free above them, for the gestures of
     * the home.
     */
    static float[][] modern(float wide, float tall, float top, float bottom) {
        float side = wide >= 600f ? 28f : 16f, gap = wide >= 600f ? 16f : 12f;
        float x = side, w = wide - 2 * side, y = top + 14f, low = tall - bottom - 14f;
        float[] h = { 128f, 184f, 116f, 96f };
        float all = h[0] + h[1] + h[2] + h[3] + 2 * gap, room = low - y - Math.max(56f, (low - y) * 0.09f);
        float grow = Math.max(0.6f, Math.min(wide >= 600f ? 1.5f : 1.22f, room / all));
        for (int i = 0; i < h.length; i++)
            h[i] *= grow;
        float half = (w - gap) / 2f, y1 = y + h[0] + gap, y2 = y1 + h[1] + gap;
        return new float[][] { { x, y, w, h[0] }, { x, y1, half, h[1] }, { x + half + gap, y1, half, h[1] },
                { x, y2, w, h[2] }, { x, low - h[3], w, h[3] } };
    }
}
