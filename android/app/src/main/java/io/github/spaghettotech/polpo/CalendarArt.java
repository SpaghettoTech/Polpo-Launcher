package io.github.spaghettotech.polpo;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.util.LruCache;
import android.view.View;
import android.view.ViewParent;

/** What the calendars are made of: still landscapes, shades over them and frosted glass. */
final class CalendarArt {

    private CalendarArt() {
    }

    /** The moment every landscape of the calendars shows: a low sun and a few clouds. */
    static final float HOUR = 17.7f;
    static final int CODE = 2;

    // ── Still pictures ──────────────────────────────────────────────────────

    /** Colours of the pictures: the theme and a tone of Landscape.TONES. */
    static final class Look {
        final int bg, text, accent, tone;

        Look(int bg, int text, int accent, int tone) {
            this.bg = bg | 0xFF000000;
            this.text = text | 0xFF000000;
            this.accent = accent | 0xFF000000;
            this.tone = tone;
        }

        String key() {
            return bg + "," + text + "," + accent + "," + tone;
        }
    }

    private static final LruCache<String, Bitmap> MADE = new LruCache<String, Bitmap>(24 << 20) {
        @Override
        protected int sizeOf(String key, Bitmap b) {
            return b.getByteCount();
        }
    };

    interface Got {
        void picture(Bitmap b);
    }

    /** The place as LandscapeView shows it on a card of this size. Answers at once when it is known. */
    static void still(View on, Look look, int place, int w, int h, boolean blurred, Got got) {
        if (w <= 0 || h <= 0)
            return;
        final float k = Math.min(1f, blurred ? 200f / Math.max(w, h) : (float) Math.sqrt(520_000f / (w * (float) h)));
        final int iw = Math.max(8, Math.round(w * k)), ih = Math.max(8, Math.round(h * k));
        final String key = look.key() + "," + place + "," + iw + "," + ih + "," + blurred;
        Bitmap b = MADE.get(key);
        if (b != null) {
            got.picture(b);
            return;
        }
        StillBlur.run(() -> {
            Bitmap known = MADE.get(key);
            final Bitmap made = known != null ? known : paint(look, place, iw, ih, blurred);
            if (made == null)
                return;
            MADE.put(key, made);
            on.post(() -> got.picture(made));
        });
    }

    private static Bitmap paint(Look look, int place, int w, int h, boolean blurred) {
        try {
            Landscape.Ask a = new Landscape.Ask();
            a.place = place;
            a.kind = Landscape.kind(CODE);
            a.bg = look.bg;
            a.text = look.text;
            a.accent = look.accent;
            a.tone = look.tone;
            a.hour = HOUR;
            a.wind = 9f;
            a.moon = Landscape.moonNow();
            a.width = Math.max(w, Math.round(h / 1.3f));
            a.height = Math.max(h, Math.round(w * 0.6f));
            Landscape l = new Landscape(a);
            Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(b);
            c.translate((w - a.width) / 2f, (h - a.height) * 0.62f);
            l.draw(c, 20f);
            l.release();
            if (blurred)
                soften(b, 14);
            return b;
        } catch (Throwable e) {
            return null; // the plain colour stays
        }
    }

    /** Blurs a small picture in its place. */
    static void soften(Bitmap b, int radius) {
        int w = b.getWidth(), h = b.getHeight();
        int[] px = new int[w * h];
        b.getPixels(px, 0, w, 0, 0, w, h);
        GlassEffect.blur(px, w, h, radius);
        for (int i = 0; i < px.length; i++)
            px[i] |= 0xFF000000;
        b.setPixels(px, 0, w, 0, 0, w, h);
    }

    /** A still landscape that fills its view and appears softly. */
    @SuppressLint("ViewConstructor")
    static final class Still extends View {
        private final Look look;
        private final boolean blurred;
        private int place;
        private Bitmap now, before;
        private float in = 1f;
        private String asked = "";
        private final Paint p = new Paint(Paint.FILTER_BITMAP_FLAG);
        private final Matrix m = new Matrix();
        /** The person's own picture in place of a landscape. */
        Bitmap own;
        /** The size the picture is made for; the view may show a part of it. */
        int wantW, wantH;

        Still(Context c, Look look, int place, boolean blurred) {
            super(c);
            this.look = look;
            this.place = place;
            this.blurred = blurred;
        }

        void place(int place) {
            this.place = place;
            ask();
        }

        private void ask() {
            int w = wantW > 0 ? wantW : getWidth(), h = wantH > 0 ? wantH : getHeight();
            String key = place + "," + w + "," + h;
            if (own != null) {
                if (now != own) {
                    now = own;
                    invalidate();
                }
                return;
            }
            if (w <= 0 || h <= 0 || key.equals(asked))
                return;
            asked = key;
            boolean[] waited = { false };
            still(this, look, place, w, h, blurred, b -> {
                if (!key.equals(asked) || b == now)
                    return;
                before = now;
                now = b;
                if (!waited[0] && before == null || !isShown()) {
                    in = 1f;
                    before = null;
                    invalidate();
                    return;
                }
                in = 0f;
                new SoftClock(getContext(), 260f, t -> {
                    in = t;
                    if (t >= 1f)
                        before = null;
                    invalidate();
                }).start();
            });
            waited[0] = true;
        }

        @Override
        protected void onSizeChanged(int w, int h, int ow, int oh) {
            if (now == null || wantW == 0)
                ask();
        }

        private void draw(Canvas c, Bitmap b, float a) {
            float w = getWidth(), h = getHeight(), s = Math.max(w / b.getWidth(), h / b.getHeight());
            if (wantW > 0) // a column that opens uncovers more of the same picture
                s = Math.max(s, wantW / (float) b.getWidth());
            m.setScale(s, s);
            m.postTranslate((w - b.getWidth() * s) / 2f, (h - b.getHeight() * s) * 0.62f);
            p.setAlpha(Math.round(255 * a));
            c.drawBitmap(b, m, p);
        }

        @Override
        protected void onDraw(Canvas c) {
            c.drawColor(SidePage.mix(look.bg, look.text, 0.12f));
            if (before != null && in < 1f)
                draw(c, before, 1f);
            if (now != null)
                draw(c, now, in);
        }
    }

    // ── Shades ──────────────────────────────────────────────────────────────

    /** One colour over a picture, stronger where the writing stands. */
    @SuppressLint("ViewConstructor")
    static final class Shade extends View {
        private final int color;
        final boolean across;
        private final float[] at, much;
        private final Paint p = new Paint();

        /** @param stops place and strength in turns, both 0 to 1 */
        Shade(Context c, int color, boolean across, float... stops) {
            super(c);
            this.color = color;
            this.across = across;
            at = new float[stops.length / 2];
            much = new float[at.length];
            for (int i = 0; i < at.length; i++) {
                at[i] = stops[2 * i];
                much[i] = stops[2 * i + 1];
            }
        }

        /** How strong it is at a part of its length. */
        float at(float f) {
            if (f <= at[0])
                return much[0];
            for (int i = 1; i < at.length; i++)
                if (f <= at[i])
                    return much[i - 1] + (much[i] - much[i - 1]) * (f - at[i - 1]) / Math.max(0.0001f, at[i] - at[i - 1]);
            return much[much.length - 1];
        }

        @Override
        protected void onSizeChanged(int w, int h, int ow, int oh) {
            int[] c = new int[at.length];
            for (int i = 0; i < c.length; i++)
                c[i] = SidePage.alpha(color, Math.round(255 * much[i]));
            p.setShader(new LinearGradient(0, 0, across ? w : 0, across ? 0 : h, c, at, Shader.TileMode.CLAMP));
        }

        @Override
        protected void onDraw(Canvas c) {
            c.drawRect(0, 0, getWidth(), getHeight(), p);
        }
    }

    // ── Glass ───────────────────────────────────────────────────────────────

    /** Where a view stands inside the page, whatever the page itself is doing. */
    static void spot(View v, View page, float[] out) {
        out[0] = out[1] = 0f;
        for (View x = v; x != null && x != page;) {
            out[0] += x.getX();
            out[1] += x.getY();
            ViewParent up = x.getParent();
            x = up instanceof View ? (View) up : null;
            if (x != null && x != page) {
                out[0] -= x.getScrollX();
                out[1] -= x.getScrollY();
            }
        }
    }

    /** What shines through the glass: a small blurred picture and where it lies. */
    interface Frost {
        Bitmap frost();

        /** From the picture to the view it belongs to. */
        boolean frostMatrix(Matrix m);
    }

    /** Frosted glass over a landscape: its blurred picture, a breath of the theme and a bright edge. */
    static final class Glass extends Drawable {
        private final View on, page;
        private final View behind;
        private final Frost frost;
        private final Shade shade;
        private final int bg, edge;
        private final float tint, round, line;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final Matrix m = new Matrix();
        private final float[] a = new float[2], b = new float[2];
        private Bitmap of;
        private BitmapShader shader;

        /** @param shade what lies between the picture and the glass, or null */
        Glass(View on, View page, View behind, Frost frost, Shade shade, int bg, int text, float tint, float round, float density) {
            this.on = on;
            this.page = page;
            this.behind = behind;
            this.frost = frost;
            this.shade = shade;
            this.bg = bg | 0xFF000000;
            this.tint = tint;
            this.round = round;
            line = Math.max(1f, density);
            edge = SidePage.luminance(bg) > 0.4f ? 0x73FFFFFF : 0x24FFFFFF;
        }

        @Override
        public void draw(Canvas c) {
            float w = getBounds().width(), h = getBounds().height(), r = Math.min(round, Math.min(w, h) / 2f);
            Bitmap f = frost.frost();
            p.setStyle(Paint.Style.FILL);
            if (f != null && frost.frostMatrix(m)) {
                if (f != of) {
                    of = f;
                    shader = new BitmapShader(f, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
                }
                spot(behind, page, a);
                spot(on, page, b);
                m.postTranslate(a[0] - b[0], a[1] - b[1]);
                shader.setLocalMatrix(m);
                p.setColor(0xFF000000);
                p.setShader(shader);
                c.drawRoundRect(0, 0, w, h, r, r, p);
                p.setShader(null);
                // What the shade does to the landscape around the glass happens under it too.
                float mid = shade == null ? 0f : shade.across ? (b[0] - a[0] + w / 2) / Math.max(1, behind.getWidth())
                        : (b[1] - a[1] + h / 2) / Math.max(1, behind.getHeight());
                p.setColor(SidePage.alpha(bg, Math.round(255 * (1f - (1f - tint) * (1f - 0.8f * (shade == null ? 0f : shade.at(mid)))))));
            } else
                p.setColor(bg);
            c.drawRoundRect(0, 0, w, h, r, r, p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(line);
            p.setColor(edge);
            c.drawRoundRect(line / 2, line / 2, w - line / 2, h - line / 2, r - line / 2, r - line / 2, p);
        }

        @Override
        public void getOutline(Outline o) {
            float r = Math.min(round, Math.min(getBounds().width(), getBounds().height()) / 2f);
            o.setRoundRect(getBounds(), r);
            o.setAlpha(0.7f);
        }

        @Override
        public void setAlpha(int alpha) {
        }

        @Override
        public void setColorFilter(ColorFilter f) {
        }

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }
}
