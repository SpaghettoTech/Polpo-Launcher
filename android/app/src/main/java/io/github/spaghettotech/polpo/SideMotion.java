package io.github.spaghettotech.polpo;

import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
import android.view.View;

/**
 * Transitions between the home and a side screen (1.24.0). Everything is a
 * function of the progress, so the same code follows the finger, finishes the
 * swipe and plays the preview in the settings.
 */
final class SideMotion {

    static final String AUTO = "auto";
    static final String NONE = "none";

    static final String[] VALUES = { AUTO, "slide", "parallax", "depth", "cards", "cube",
            "flip", "zoom", "fade", "iris", "strips", "turn", "swing", "shutter", "wipe", NONE };
    static final String[] LABELS = { "Theme", "Slide", "Parallax", "Depth", "Cards", "Cube",
            "Flip", "Zoom", "Fade", "Iris", "Strips", "Page", "Door", "Shutter", "Wipe", "Off" };
    static final String[] NOTES = {
            "Follows the theme: special themes bring their own, the others use Parallax.",
            "The two screens move together, with a narrow gap between them.",
            "The new screen glides over the home, which follows more slowly.",
            "The home steps back into the dark while the new screen comes in.",
            "The home is thrown off like a card, the new screen settles underneath.",
            "The screens are two faces of a turning cube.",
            "The home turns over and shows the new screen on its back.",
            "You move through the home into the new screen.",
            "One screen dissolves into the other, with a slight drift.",
            "Opens as a circle that starts from the edge of the display.",
            "The new screen arrives in bands, one after the other.",
            "The home turns like the page of a book.",
            "The new screen swings shut like a door on the edge of the display.",
            "Two halves close from above and below and meet in the middle.",
            "A slanted edge sweeps across and uncovers the new screen.",
            "No motion: the screen changes at once." };

    private static final int BANDS = 7;

    private SideMotion() {
    }

    static String normalize(String value) {
        for (String v : VALUES)
            if (v.equals(value))
                return v;
        return AUTO;
    }

    static int indexOf(String value) {
        for (int i = 0; i < VALUES.length; i++)
            if (VALUES[i].equals(value))
                return i;
        return 0;
    }

    static String resolve(String style) {
        if (!AUTO.equals(style))
            return style;
        int skin = LcdSkin.active;
        return skin == LcdSkin.POCKET ? "strips" : LcdSkin.cyber(skin) ? "wipe"
                : skin == LcdSkin.CHRONO ? "slide"
                        : skin == LcdSkin.MALL ? "cards"
                                : skin == LcdSkin.COMIC ? "flip"
                                        : LcdSkin.sheet(skin) ? "turn" : "parallax";
    }

    /** The home lies above the side screen in this style. */
    static boolean homeOnTop(String style) {
        return "cards".equals(style) || "turn".equals(style);
    }

    /** Darkness over whatever lies below, 0..1. */
    static float shade(String style, float t) {
        switch (style) {
            case "parallax":
                return 0.45f * t;
            case "depth":
                return 0.65f * t;
            case "swing":
            case "shutter":
            case "iris":
                return 0.5f * t;
            case "wipe":
                return 0.3f * t;
            default:
                return 0f;
        }
    }

    /** One screen covers the other, so a glass one would show both at once. */
    static boolean covers(String style) {
        switch (style) {
            case "parallax":
            case "depth":
            case "cards":
            case "iris":
            case "strips":
            case "turn":
            case "swing":
            case "shutter":
            case "wipe":
                return true;
            default:
                return false;
        }
    }

    private static final Paint dark = new Paint();
    private static final Paint edge = new Paint();
    private static final Paint light = new Paint(Paint.ANTI_ALIAS_FLAG);

    /** What the side screen throws on the home: darkness, and a soft shadow along its edge. */
    static void under(Canvas c, View page, String style, int side, float t, int w, int h) {
        float shade = shade(style, t);
        if (shade > 0f) {
            dark.setColor(Math.round(shade * 255) << 24);
            c.drawRect(0, 0, w, h, dark);
        }
        if (!"parallax".equals(style) && !"depth".equals(style))
            return;
        if (edge.getShader() == null)
            edge.setShader(new LinearGradient(0, 0, 1, 0, 0x00000000, 0x66000000, Shader.TileMode.CLAMP));
        float wide = w * 0.07f;
        int save = c.save();
        c.translate(side > 0 ? page.getTranslationX() : page.getTranslationX() + w, 0);
        c.scale(side * wide, 1f); // darkest at the edge, whichever side it is
        c.translate(-1f, 0);
        c.drawRect(0, 0, 1, h, edge);
        c.restoreToCount(save);
    }

    /** Darkness on a side screen that is still covered by the home. */
    static void over(Canvas c, String style, float t, int w, int h) {
        if (!homeOnTop(style))
            return;
        dark.setColor(Math.round(0.45f * (1f - t) * 255) << 24);
        c.drawRect(0, 0, w, h, dark);
    }

    /**
     * Places both screens.
     *
     * @param side +1 when the side screen is on the right, -1 on the left
     * @param t    0 is the home, 1 the side screen
     */
    static void apply(View home, View page, String style, int side, float t) {
        float w = home.getWidth(), h = home.getHeight();
        rest(home);
        rest(page);
        page.setPivotX(w / 2f); // may not be laid out yet
        page.setPivotY(h / 2f);
        if (w <= 0)
            return;
        if (t <= 0f) {
            page.setTranslationX(side * w * 2f);
            return;
        }
        if (t >= 1f) {
            // Out of the display: the hidden home costs no drawing.
            home.setTranslationX(-side * w * 2f);
            return;
        }
        switch (style) {
            case "parallax":
                home.setTranslationX(-side * t * w * 0.3f);
                page.setTranslationX(side * (1f - t) * w);
                break;
            case "depth":
                scale(home, 1f - 0.14f * t);
                home.setTranslationX(-side * t * w * 0.04f);
                page.setTranslationX(side * (1f - t) * w);
                break;
            case "cards":
                home.setPivotY(h * 1.15f);
                home.setTranslationX(-side * t * w * 1.1f);
                home.setRotation(-side * t * 9f);
                scale(page, 1.08f - 0.08f * t); // larger, so its edges never show
                break;
            case "cube": {
                float cam = home.getResources().getDisplayMetrics().density * 9000f;
                home.setCameraDistance(cam);
                page.setCameraDistance(cam);
                home.setPivotX(side > 0 ? w : 0f);
                page.setPivotX(side > 0 ? 0f : w);
                home.setTranslationX(-side * t * w);
                page.setTranslationX(side * (1f - t) * w);
                home.setRotationY(-side * 90f * t);
                page.setRotationY(side * 90f * (1f - t));
                // Turning takes room: the cube steps back while it does.
                float back = 1f - 0.14f * (float) Math.sin(Math.PI * t);
                scale(home, back);
                scale(page, back);
                break;
            }
            case "flip": {
                float cam = home.getResources().getDisplayMetrics().density * 9000f;
                home.setCameraDistance(cam);
                page.setCameraDistance(cam);
                float s = 1f - 0.24f * (float) Math.sin(Math.PI * t);
                scale(home, s);
                scale(page, s);
                if (t < 0.5f) {
                    home.setRotationY(-side * 180f * t);
                    page.setAlpha(0f);
                } else {
                    home.setAlpha(0f);
                    page.setRotationY(side * 180f * (1f - t));
                }
                break;
            }
            case "zoom":
                scale(home, 1f + 0.35f * t);
                scale(page, 0.8f + 0.2f * t);
                page.setAlpha(part(t, 0.1f, 0.7f, false)); // the home stays solid behind it
                break;
            case "fade":
                page.setTranslationX(side * (1f - t) * w * 0.12f);
                page.setAlpha(part(t, 0f, 0.8f, false));
                break;
            case "turn": {
                home.setCameraDistance(home.getResources().getDisplayMetrics().density * 9000f);
                home.setPivotX(side > 0 ? 0f : w);
                home.setRotationY(-side * 90f * t);
                home.setAlpha(part(t, 0.85f, 1f, true));
                page.setTranslationX(side * (1f - t) * w * 0.06f);
                break;
            }
            case "swing":
                page.setCameraDistance(home.getResources().getDisplayMetrics().density * 9000f);
                page.setPivotX(side > 0 ? w : 0f);
                page.setRotationY(side * 90f * (1f - t));
                break;
            case "shutter":
            case "iris":
                break; // drawn by mask()
            case "wipe":
                home.setTranslationX(-side * t * w * 0.12f);
                break;
            case "strips":
                break; // drawn by mask()
            default: {
                float gap = w * 0.05f;
                home.setTranslationX(-side * t * (w + gap));
                page.setTranslationX(side * (1f - t) * (w + gap));
                break;
            }
        }
    }

    /** 0..1 while t runs from a to b, or 1..0 when it goes down. */
    private static float part(float t, float a, float b, boolean down) {
        float k = Math.max(0f, Math.min(1f, (t - a) / (b - a)));
        return down ? 1f - k : k;
    }

    static boolean masked(String style) {
        return "iris".equals(style) || "strips".equals(style)
                || "shutter".equals(style) || "wipe".equals(style);
    }

    /** Draws a masked side screen; {@code draw} paints its whole content. */
    static void mask(Canvas c, Path p, String style, int side, float t, int w, int h, Runnable draw) {
        if ("iris".equals(style)) {
            float reach = (float) Math.hypot(w, h * 0.5f) * 1.02f;
            p.rewind();
            p.addCircle(side > 0 ? w : 0f, h * 0.5f, Math.max(1f, reach * t), Path.Direction.CW);
            int save = c.save();
            c.clipPath(p);
            draw.run();
            c.restoreToCount(save);
            return;
        }
        if ("shutter".equals(style)) {
            for (int i = 0; i < 2; i++) {
                int save = c.save();
                c.translate(0, (i == 0 ? -1 : 1) * (1f - t) * h / 2f);
                c.clipRect(0, i * h / 2, w, i == 0 ? h / 2 : h);
                draw.run();
                c.restoreToCount(save);
            }
            return;
        }
        if ("wipe".equals(style)) {
            float lean = w * 0.38f, x = (1f - t) * (w + lean);
            float top = side > 0 ? x : w - x, low = side > 0 ? x - lean : w - x + lean, far = side > 0 ? w * 2f : -w;
            p.rewind();
            p.moveTo(top, 0);
            p.lineTo(far, 0);
            p.lineTo(far, h);
            p.lineTo(low, h);
            p.close();
            int save = c.save();
            c.clipPath(p);
            draw.run();
            c.restoreToCount(save);
            light.setStrokeWidth(Math.max(1f, w / 180f));
            light.setColor(Math.round(150 * (float) Math.sin(Math.PI * t)) << 24 | 0xFFFFFF);
            c.drawLine(top, 0, low, h, light);
            return;
        }
        for (int i = 0; i < BANDS; i++) {
            // The bands in the middle start first.
            float wait = Math.abs(i - (BANDS - 1) / 2f) / ((BANDS - 1) / 2f) * 0.45f;
            float k = Math.max(0f, Math.min(1f, (t - wait) / 0.55f));
            if (k <= 0f)
                continue;
            k = 1f - (1f - k) * (1f - k);
            int save = c.save();
            c.clipRect(0, h * i / BANDS, w, h * (i + 1) / BANDS);
            c.translate(side * (1f - k) * w, 0);
            draw.run();
            c.restoreToCount(save);
        }
    }

    private static void scale(View v, float s) {
        v.setScaleX(s);
        v.setScaleY(s);
    }

    static void rest(View v) {
        v.setPivotX(v.getWidth() / 2f);
        v.setPivotY(v.getHeight() / 2f);
        v.setTranslationX(0f);
        v.setScaleX(1f);
        v.setScaleY(1f);
        v.setRotation(0f);
        v.setRotationY(0f);
        v.setAlpha(1f);
    }
}
