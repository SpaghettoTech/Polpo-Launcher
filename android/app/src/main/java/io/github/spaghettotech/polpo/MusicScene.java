package io.github.spaghettotech.polpo;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.os.SystemClock;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.MotionEvent;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;

import java.util.ArrayList;
import java.util.List;

/**
 * Two music screens drawn in one piece (1.41.0).
 *
 * <p>Shelf: the covers stand in a row with their reflection; the present one
 * looks at you, the others are turned aside. A finger leafs through them.
 *
 * <p>Pane: a sheet of frosted glass over the blurred cover, with a record
 * that turns while it plays (the cover is its label) and all the controls.
 *
 * <p>Everything is drawn in units of 1/412 of the width, in the colours and the
 * font of the theme. At rest nothing is drawn again but the time.
 */
@SuppressLint("ViewConstructor")
final class MusicScene extends View {

    private final boolean pane;
    private final MusicDeck.Listener listener;
    private final Typeface face, bold;
    private final int B, T, A, onA;
    private final boolean dark;

    private float k = 1f, W = 412f, h = 915f, S = 1f; // pixels per unit, size in units, stretch of the heights
    private int foot;

    private String title = "", artist = "";
    private long duration, at, atWhen;
    private boolean playing, running;
    private float loud = 0.5f;

    /** A song beside the present one. */
    static final class Song {
        String title;
        Bitmap art;
        /** The one after it, on the same side. */
        Song further;

        Song(String title, Bitmap art) {
            this.title = title;
            this.art = art;
        }
    }

    /** What was heard on these screens, the newest last. */
    private static final List<Song> heard = new ArrayList<>();
    private static Song undone; // left by going back: it comes next
    private Song before, next; // from the player's queue
    /** Two covers on the left, the present one, two on the right. */
    private final Sleeve[] row = { new Sleeve(), new Sleeve(), new Sleeve(), new Sleeve(), new Sleeve() };
    private final Drawable[] ends = new Drawable[2];
    private final String[] endSays = { "Back ten seconds", "Forward ten seconds" };

    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG),
            pic = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
    private final TextPaint tp = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final RectF box = new RectF();
    private final SidePage.Glyph play, pause, prev, skip, note;
    private final Drawable playIn, pauseIn;

    MusicScene(Context c, boolean pane, Typeface face, int bg, int text, int accent, MusicDeck.Listener l) {
        super(c);
        this.pane = pane;
        this.face = face;
        bold = Typeface.create(face, Typeface.BOLD);
        listener = l;
        B = bg | 0xFF000000;
        T = text | 0xFF000000;
        A = accent | 0xFF000000;
        dark = SidePage.luminance(B) < SidePage.luminance(T);
        onA = SidePage.contrast(A, 0xFF14110C) >= SidePage.contrast(A, 0xFFFFFFFF) ? 0xFF14110C : 0xFFFFFFFF;
        float d = getResources().getDisplayMetrics().density;
        play = new SidePage.Glyph("play", T, d);
        pause = new SidePage.Glyph("pause", T, d);
        prev = new SidePage.Glyph("prev", T, d);
        skip = new SidePage.Glyph("next", T, d);
        note = new SidePage.Glyph("music", T, d);
        int in = pane ? B : onA;
        playIn = new SidePage.Glyph("play", in, d);
        pauseIn = new SidePage.Glyph("pause", in, d);
        android.content.res.Configuration size = getResources().getConfiguration();
        flat = size.screenWidthDp > size.screenHeightDp * 1.15f;
        setBackgroundColor(B);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
    }

    /** For what stands on it. */
    int ink() {
        return T;
    }

    int softInk() {
        return al(T, 0.76f);
    }

    private static int mx(int a, int b, float f) {
        return SidePage.mix(a, b, cl(f, 0f, 1f));
    }

    private static int al(int c, float a) {
        return SidePage.alpha(c, Math.round(255 * cl(a, 0f, 1f)));
    }

    private static float cl(float v, float a, float b) {
        return Math.max(a, Math.min(b, v));
    }

    // ── State ───────────────────────────────────────────────────────────────

    void set(String title, String artist, boolean playing, long duration) {
        if (!title.equals(this.title) || !artist.equals(this.artist)) {
            if (!this.title.isEmpty() && !title.equals(this.title)) {
                boolean told = way != 0 && SystemClock.uptimeMillis() - wayAt < 4000,
                        back = told ? way < 0 : title.equals(row[1].name) && !title.equals(row[3].name);
                way = 0;
                Song now = new Song(this.title, row[2].source);
                Song past = heard.isEmpty() ? null : heard.get(heard.size() - 1);
                if (back && past != null && past.title.equals(title)) {
                    heard.remove(heard.size() - 1);
                    undone = now;
                } else if (back)
                    undone = now;
                else {
                    heard.add(now);
                    if (heard.size() > 12)
                        heard.remove(0);
                    undone = null;
                }
                // The cover that arrives is the one that stood beside it.
                Sleeve from = row[back ? 1 : 3];
                Bitmap known = title.equals(from.name) ? from.source : null;
                slide = cl(slide + (back ? -1f : 1f), -1f, 1f);
                target = 0f;
                before = next = null;
                if (known != null || wide == null)
                    row[2].set(known);
                else {
                    // Its cover is not here yet: the light of the last one stays meanwhile.
                    row[2].source = row[2].wanted = null;
                    row[2].look = plain();
                }
                lent = known != null;
                artOf = lent ? title : null;
            }
            this.title = title;
            this.artist = artist;
            row[2].name = title;
            around();
            if (queued != 0) {
                // One more swipe waited for this song.
                boolean on = queued > 0;
                queued -= on ? 1 : -1;
                post(() -> leaf(on));
            }
        }
        if (playing != this.playing) {
            at = position();
            atWhen = SystemClock.uptimeMillis();
        }
        this.playing = playing;
        this.duration = duration;
        setContentDescription(title + (artist.isEmpty() ? "" : ", " + artist) + (playing ? ", playing" : ", paused"));
        kick();
    }

    /** The songs next to this one, as far as the player tells. */
    void setAround(Song before, Song next) {
        this.before = before;
        this.next = next;
        around();
        kick();
    }

    private void around() {
        int n = heard.size();
        Song past = n > 0 ? heard.get(n - 1) : null, b = before, f = next;
        if (past != null && (b == null || b.title.equals(past.title) && b.art == null))
            b = past;
        if (undone != null && (f == null || f.title.equals(undone.title) && f.art == null))
            f = undone;
        put(row[1], b);
        put(row[0], b == null ? null : b == past ? n > 1 ? heard.get(n - 2) : null : b.further);
        put(row[3], f);
        put(row[4], f != null ? f.further : null);
    }

    private static void put(Sleeve s, Song o) {
        s.name = o != null ? o.title : "";
        s.set(o != null ? o.art : null);
    }

    void setArt(Bitmap b) {
        if (b == null && lent)
            return; // the cover it had beside the last one stays until its own comes
        row[2].set(b, lent || title.equals(artOf));
        if (b == null && wide != plain().wide)
            present(plain()); // a song without a cover
        lent = false;
        artOf = title;
        kick();
    }

    void setPosition(long at) {
        if (isHeld())
            return;
        this.at = at;
        atWhen = SystemClock.uptimeMillis();
        kick();
    }

    void setVolume(float v) {
        if (grab == VOL || Math.abs(v - loud) < 0.001f)
            return;
        loud = v;
        invalidate();
    }

    void setEnds(Drawable l, String saysL, Drawable r, String saysR) {
        ends[0] = l;
        ends[1] = r;
        endSays[0] = saysL;
        endSays[1] = saysR;
        for (Drawable x : ends)
            if (x != null)
                x.setTint(T);
        invalidate();
    }

    void setFoot(int pixels) {
        foot = pixels;
        size(getWidth(), getHeight());
        invalidate();
    }

    void run(boolean on) {
        running = on;
        removeCallbacks(frame);
        waiting = false;
        last = 0;
        if (on)
            kick();
    }

    private long position() {
        long now = at + (playing && atWhen > 0 ? SystemClock.uptimeMillis() - atWhen : 0);
        return duration > 0 ? Math.min(duration, now) : now;
    }

    private float part() {
        if (grab == SEEK)
            return held;
        return duration > 0 ? cl(position() / (float) duration, 0f, 1f) : 0f;
    }

    private long shown() {
        return grab == SEEK ? (long) (held * duration) : position();
    }

    private static String time(long ms) {
        long s = Math.max(0, ms) / 1000;
        return s >= 3600 ? String.format(java.util.Locale.US, "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60)
                : String.format(java.util.Locale.US, "%d:%02d", s / 60, s % 60);
    }

    // ── Movement ────────────────────────────────────────────────────────────

    /** Where the row stands, in covers: below zero the next one comes in. */
    private float slide, target;
    private long asked, wayAt; // when a finger asked for another song
    private int way, queued; // the side it asked for; swipes that wait for the song before
    private boolean lent;
    private String artOf; // the song whose cover is in the middle
    private float press, grown; // the pressed key, the held bar
    private float drift;
    private float spin, angle; // of the record: its speed from 0 to 1, where it stands
    private long last;
    private boolean waiting;
    private final Runnable frame = this::beat;

    private boolean moving() {
        return Math.abs(slide - target) > 0.002f || target != 0f || Math.abs(press - (grab == PLAY ? 1f : 0f)) > 0.01f
                || Math.abs(grown - (grab == SEEK ? 1f : 0f)) > 0.01f || wash < 1f
                || pane && Math.abs(spin - (playing ? 1f : 0f)) > 0.004f;
    }

    private void kick() {
        invalidate();
        if (!running)
            return;
        if (waiting)
            removeCallbacks(frame);
        waiting = true;
        postOnAnimation(frame);
    }

    private void beat() {
        waiting = false;
        long now = SystemClock.uptimeMillis();
        float dt = last == 0 ? 0.016f : Math.min(0.05f, (now - last) / 1000f);
        if (last > 0 && playing)
            drift += Math.min(0.5f, (now - last) / 1000f);
        last = now;
        if (target != 0f && now - asked > 2500) {
            target = 0f; // the player stayed on its song
            queued = 0;
        }
        if (grab != COVER || !dragged) {
            slide += (target - slide) * (1f - (float) Math.exp(-dt * 13f));
            if (Math.abs(slide - target) <= 0.002f)
                slide = target;
        }
        press += ((grab == PLAY ? 1f : 0f) - press) * Math.min(1f, dt * 20f);
        grown += ((grab == SEEK ? 1f : 0f) - grown) * Math.min(1f, dt * 14f);
        wash = Math.min(1f, wash + dt * 2.2f);
        if (pane) {
            spin += ((playing ? 1f : 0f) - spin) * (1f - (float) Math.exp(-dt * 3f));
            if (Math.abs(spin - (playing ? 1f : 0f)) <= 0.004f)
                spin = playing ? 1f : 0f;
            angle = (angle + dt * spin * 60f) % 360f; // a turn in six seconds
        }
        if (wash >= 1f)
            old = null;
        invalidate();
        if (!running || !isShown()) {
            last = 0;
            return;
        }
        if (moving()) {
            waiting = true;
            postOnAnimation(frame);
        } else if (playing) {
            // Only the time goes on; on the pane the record turns, at 60 pictures a second at most.
            waiting = true;
            if (pane)
                postOnAnimationDelayed(frame, 10);
            else
                postDelayed(frame, 250);
        } else
            last = 0;
    }

    @Override
    protected void onVisibilityChanged(View changed, int visibility) {
        super.onVisibilityChanged(changed, visibility);
        if (visibility == VISIBLE && running)
            kick();
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        removeCallbacks(frame);
        waiting = false;
        last = 0;
    }

    @Override
    protected void onSizeChanged(int w, int hh, int ow, int oh) {
        size(w, hh);
        press();
        kick();
    }

    // The places of things, in units.
    private float coverW, coverY, barX0, barX1, barY, keyY, keyGap, volX0, volX1, volY, sheetX, sheetW, sheetY, sheetH, titleY;
    private float CX, MID, side, headY; // middle of the cover and of the controls, where the covers end
    private int headRoom, edgeL, edgeR;
    /** On its side the cover stands beside the controls. */
    private boolean flat;

    /** Where the name of the player goes, in pixels: left, top, right; null when it stays above. */
    float[] head() {
        return flat && k > 0f ? new float[] { (barX0 - 26) * k, headY * k, getWidth() - (barX1 + 26) * k } : null;
    }

    void setEdges(int top, int left, int right) {
        headRoom = top;
        edgeL = left;
        edgeR = right;
        size(getWidth(), getHeight());
        press();
        invalidate();
    }

    /** Wide and low: 412 units are enough for the height. */
    private void across(int w, int hh) {
        float d = getResources().getDisplayMetrics().density;
        k = Math.min(1.35f * d, Math.min((w - edgeL - edgeR) / 700f, hh / 400f));
        W = w / k;
        h = hh / k;
        S = 1f;
        float l = edgeL / k, r = W - edgeR / k, up = headRoom / k, low = h - Math.max(foot / k, 16f);
        if (pane) {
            sheetW = Math.min(r - l - 48, 820);
            sheetH = Math.min(low - up - 6, 352);
            sheetX = l + (r - l - sheetW) / 2;
            sheetY = up + Math.max(0f, (low - up - sheetH) / 2);
            coverW = sheetH - 36;
            CX = sheetX + 18 + coverW / 2;
            coverY = sheetY + 18 + coverW / 2;
            side = sheetX + 18 + coverW + 9;
            barX0 = side + 27;
            barX1 = sheetX + sheetW - 28;
            float z = sheetH / 352;
            headY = sheetY + 12;
            titleY = sheetY + 112 * z;
            barY = sheetY + 180 * z;
            keyY = sheetY + 246 * z;
            volY = sheetY + 312 * z;
            keyGap = (barX1 - barX0 + 10) / 3;
            volX0 = barX0 + 34;
            volX1 = barX1 - 34;
        } else {
            float tall = Math.min(low - up, 352), y = up + (low - up - tall) / 2, z = tall / 352;
            side = l + (r - l) * 0.55f;
            CX = l + (side - l) / 2;
            coverW = 236 * z;
            coverY = y + 152 * z;
            float mid = side + (r - side) / 2, half = Math.min((r - side) / 2 - 24, 210);
            barX0 = mid - half;
            barX1 = mid + half;
            headY = y;
            titleY = y + 104 * z;
            barY = y + 172 * z;
            keyY = y + 254 * z;
            volY = y + 326 * z;
            keyGap = 84;
            volX0 = barX0 + 34;
            volX1 = barX1 - 34;
        }
        MID = (barX0 + barX1) / 2;
        lit = null;
        down = null;
    }

    private void size(int w, int hh) {
        if (w <= 0 || hh <= 0)
            return;
        if (flat) {
            across(w, hh);
            return;
        }
        k = Math.min(w / 412f, hh / 700f);
        W = w / k;
        h = hh / k;
        S = (h - Math.max(0f, foot / k - 16f)) / 915f;
        float z = Math.min(1f, S);
        CX = MID = W / 2;
        side = W;
        if (pane) {
            sheetW = Math.min(W - 44, 400);
            sheetX = (W - sheetW) / 2;
            sheetY = 126 * S;
            coverW = Math.min(sheetW - 36, h - foot / k - 24 - sheetY - 18 - 344 * S);
            sheetH = 18 + coverW + 344 * S;
            coverY = sheetY + 18 + coverW / 2;
            float y = sheetY + 18 + coverW;
            titleY = y + 48 * S;
            barX0 = sheetX + 26;
            barX1 = sheetX + sheetW - 26;
            barY = y + 124 * S;
            keyY = y + 208 * S;
            keyGap = (barX1 - barX0 + 10) / 3;
            volY = y + 280 * S;
            volX0 = barX0 + 34;
            volX1 = barX1 - 34;
        } else {
            coverW = 264 * z;
            coverY = 296 * S;
            titleY = 556 * S;
            barX0 = 40;
            barX1 = W - 40;
            barY = 642 * S;
            keyY = 752 * S;
            keyGap = 84;
            volY = 850 * S;
            volX0 = 74;
            volX1 = W - 74;
        }
    }

    // ── Covers ──────────────────────────────────────────────────────────────

    /** Everything made from one cover. It moves from place to place with its song. */
    private static final class Look {
        Bitmap source, square, raw, wide;
        BitmapShader shader;
        int glow;
        float frost;
    }

    /** The last covers of this screen, the newest at the end. */
    private final ArrayList<Look> looks = new ArrayList<>();
    private Look plain;
    private boolean now; // without the other thread: for the small picture
    private static final java.util.concurrent.ExecutorService WORK = java.util.concurrent.Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "covers");
        t.setPriority(Thread.NORM_PRIORITY - 1);
        t.setDaemon(true);
        return t;
    });

    private Look known(Bitmap b) {
        for (int i = looks.size() - 1; i >= 0; i--) {
            Look l = looks.get(i);
            if (l.source == b || same(l.source, b)) {
                looks.add(looks.remove(i));
                return l;
            }
        }
        return null;
    }

    private static boolean same(Bitmap a, Bitmap b) {
        try {
            return a != null && b != null && a.sameAs(b);
        } catch (Throwable e) {
            return false;
        }
    }

    private void keep(Look l) {
        looks.add(l);
        if (looks.size() > 12)
            looks.remove(0);
    }

    private Look plain() {
        if (plain == null)
            plain = make(blank());
        return plain;
    }

    /** Runs on the other thread too: it touches nothing of the view but its colours. */
    private Look make(Bitmap b) {
        Look l = new Look();
        l.source = b;
        Bitmap src = b.getConfig() == Bitmap.Config.HARDWARE ? b.copy(Bitmap.Config.ARGB_8888, false) : b;
        int s = Math.min(src.getWidth(), src.getHeight()), to = Math.max(560, Math.min(s, 860));
        l.square = Bitmap.createBitmap(to, to, Bitmap.Config.ARGB_8888);
        int x = (src.getWidth() - s) / 2, y = (src.getHeight() - s) / 2;
        Canvas c = new Canvas(l.square);
        c.drawColor(B);
        c.drawBitmap(src, new Rect(x, y, x + s, y + s), new Rect(0, 0, to, to), new Paint(Paint.FILTER_BITMAP_FLAG));
        l.square.setHasMipMap(true); // the ones turned aside are narrow
        l.shader = new BitmapShader(l.square, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
        colours(l);
        l.square.prepareToDraw();
        return l;
    }

    /** A cover in its place; without a picture a plain one in the colours of the theme. */
    private final class Sleeve {
        Bitmap source, wanted;
        Look look;
        String name = "";

        void set(Bitmap b) {
            set(b, false);
        }

        /** @param same the cover here is of this song already, only smaller */
        void set(Bitmap b, boolean same) {
            if (look != null && b == wanted)
                return;
            wanted = b;
            source = b;
            Look l = b == null ? plain() : known(b);
            if (l != null) {
                use(l);
                return;
            }
            if (now) {
                keep(l = make(b));
                use(l);
                return;
            }
            // What stood here belongs to another song. Its light stays until the new one is ready.
            if (!same || look == null) {
                look = plain();
                if (raw == null && this == row[2])
                    present(look);
            }
            WORK.execute(() -> {
                Look made;
                try {
                    made = make(b);
                } catch (Throwable e) {
                    return; // the plain one stays
                }
                post(() -> {
                    if (known(b) == null)
                        keep(made);
                    for (Sleeve s : row)
                        if (s.wanted == b)
                            s.use(made);
                    kick();
                });
            });
        }

        void use(Look l) {
            if (look == l)
                return;
            look = l;
            if (this == row[2])
                present(l);
        }
    }

    /** The light of the present cover comes in over that of the last one. */
    private void present(Look l) {
        glow = l.glow;
        if (own != null) { // the person's own picture stays whatever plays
            wide = own;
            raw = ownRaw;
            return;
        }
        frost = l.frost;
        if (wide != null && wide != l.wide) {
            old = wide;
            wash = 0f;
        }
        wide = l.wide;
        raw = l.raw;
        lit = null;
    }

    private Bitmap own, ownRaw;
    private int sheet; // the theme in the glass

    /** The person's own background in place of the blurred cover. */
    void own(Bitmap shown, Bitmap raw, int sheet) {
        this.sheet = sheet;
        own = shown;
        ownRaw = raw;
        frost = dark ? 0.40f : 0.46f;
        for (int y = 0; y < 24; y++)
            for (int x = 0; x < 12; x++)
                while (frost < 0.92f && SidePage.contrast(T, mx(raw.getPixel(x * raw.getWidth() / 12,
                        y * raw.getHeight() / 24), sheet, frost)) < 5.5f)
                    frost += 0.03f;
    }

    private Bitmap blank;

    private Bitmap blank() {
        if (blank == null) {
            blank = Bitmap.createBitmap(360, 360, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(blank);
            Paint q = new Paint(Paint.DITHER_FLAG);
            q.setShader(new LinearGradient(40, 0, 300, 360, mx(B, mx(A, T, 0.10f), 0.62f), mx(B, A, 0.26f), Shader.TileMode.CLAMP));
            c.drawRect(0, 0, 360, 360, q);
            note.setBounds(125, 125, 235, 235);
            note.setAlpha(150);
            note.draw(c);
            note.setAlpha(255);
        }
        return blank;
    }

    /** The cover without its shapes: light for the screen around it. */
    private Bitmap wide, old, raw;
    private float wash = 1f;
    private int glow = 0xFF808080;
    private float frost;
    private static final int BW = 60, BH = 132;

    private void colours(Look o) {
        Bitmap one = Bitmap.createScaledBitmap(o.square, 60, 60, true);
        int[] px = new int[3600];
        one.getPixels(px, 0, 60, 0, 0, 60, 60);
        long r = 0, g = 0, b = 0;
        for (int c : px) {
            r += c >> 16 & 255;
            g += c >> 8 & 255;
            b += c & 255;
        }
        int glow = 0xFF000000 | (int) (r / 3600) << 16 | (int) (g / 3600) << 8 | (int) (b / 3600);
        // Enough of the theme over the glass for the words to be read.
        float frost = dark ? 0.54f : 0.60f;
        while (frost < 0.92f && SidePage.contrast(T, mx(glow, B, frost)) < 5.5f)
            frost += 0.03f;
        int[] v = new int[BW * BH];
        for (int y = 0; y < BH; y++)
            for (int x = 0; x < BW; x++)
                v[y * BW + x] = px[Math.min(59, y * 60 / BH) * 60 + Math.min(59, 16 + x * 28 / BW)];
        rich(v);
        for (int i = 0; i < 3; i++) {
            blur(v, BW, BH, 1, BW, 6);
            blur(v, BH, BW, BW, 1, 6);
        }
        o.glow = glow;
        o.frost = frost;
        o.raw = Bitmap.createBitmap(v, BW, BH, Bitmap.Config.ARGB_8888);
        veil(v);
        o.wide = Bitmap.createBitmap(v, BW, BH, Bitmap.Config.ARGB_8888);
    }

    /** A little more colour: the blur takes some away. */
    private static void rich(int[] v) {
        for (int i = 0; i < v.length; i++) {
            int c = v[i], r = c >> 16 & 255, g = c >> 8 & 255, b = c & 255;
            float l = 0.3f * r + 0.59f * g + 0.11f * b;
            v[i] = 0xFF000000 | Math.round(cl(l + (r - l) * 1.25f, 0, 255)) << 16
                    | Math.round(cl(l + (g - l) * 1.25f, 0, 255)) << 8 | Math.round(cl(l + (b - l) * 1.25f, 0, 255));
        }
    }

    /**
     * The colour of the theme over the blurred cover: thin around the cover,
     * thicker where words stand, so that one fades into the other.
     */
    private void veil(int[] v) {
        float[] at = { 0f, 0.14f, 0.32f, 0.50f, 0.64f, 0.84f, 1f },
                much = pane || flat ? dark ? new float[] { 0.42f, 0.30f, 0.16f, 0.16f, 0.24f, 0.40f, 0.56f }
                        : new float[] { 0.46f, 0.34f, 0.20f, 0.20f, 0.28f, 0.42f, 0.56f }
                        : dark ? new float[] { 0.46f, 0.30f, 0.20f, 0.40f, 0.70f, 0.84f, 0.74f }
                                : new float[] { 0.50f, 0.36f, 0.26f, 0.46f, 0.72f, 0.84f, 0.74f };
        float[] need = new float[BH], wide = new float[BH];
        for (int y = 0; y < BH; y++) {
            float t = y / (BH - 1f);
            int i = 0;
            while (i < at.length - 2 && t > at[i + 1])
                i++;
            float f = cl((t - at[i]) / (at[i + 1] - at[i]), 0f, 1f);
            need[y] = much[i] + (much[i + 1] - much[i]) * f * f * (3 - 2 * f);
            if (t < 0.11f || !pane && !flat && t > 0.54f)
                for (int x = 0; x < BW; x += 4)
                    while (need[y] < 0.94f && SidePage.contrast(T, mx(v[y * BW + x], B, need[y])) < 5.5f)
                        need[y] += 0.02f;
        }
        // Without steps, and nowhere thinner than it must be.
        final int R = 9;
        for (int y = 0; y < BH; y++)
            for (int j = -R; j <= R; j++)
                wide[y] = Math.max(wide[y], need[Math.max(0, Math.min(BH - 1, y + j))]);
        for (int y = 0; y < BH; y++) {
            float sum = 0;
            for (int j = -R; j <= R; j++)
                sum += wide[Math.max(0, Math.min(BH - 1, y + j))];
            for (int x = 0; x < BW; x++)
                v[y * BW + x] = mx(v[y * BW + x], B, sum / (2 * R + 1));
        }
        if (!flat || pane)
            return;
        // The words stand at the right.
        float most = 0f;
        for (int x = BW * 55 / 100; x < BW; x++)
            for (int y = 0; y < BH; y += 2)
                while (most < 0.94f && SidePage.contrast(T, mx(v[y * BW + x], B, most)) < 5.5f)
                    most += 0.02f;
        for (int x = 0; x < BW; x++) {
            float f = cl((x / (BW - 1f) - 0.34f) / 0.24f, 0f, 1f), a = Math.max(most, 0.5f) * f * f * (3 - 2 * f);
            for (int y = 0; y < BH; y++)
                v[y * BW + x] = mx(v[y * BW + x], B, a);
        }
    }

    private void backdrop(Canvas c) {
        float dx = 6 * (float) Math.sin(drift * 0.2f), dy = 4 * (float) Math.cos(drift * 0.16f);
        if (wash < 1f && old != null)
            picture(c, old, -10 + dx, -6 + dy, W + 10 + dx, h + 6 + dy, 1f);
        picture(c, wide, -10 + dx, -6 + dy, W + 10 + dx, h + 6 + dy, wash < 1f && old != null ? wash : 1f);
    }

    /** A running mean over n places a step apart, on every line. */
    private static void blur(int[] v, int n, int lines, int step, int line, int r) {
        int[] tmp = new int[n];
        for (int l = 0; l < lines; l++) {
            int o = l * line, a = 0, b = 0, c = 0, m = 2 * r + 1;
            for (int i = -r; i <= r; i++) {
                int q = v[o + Math.max(0, Math.min(n - 1, i)) * step];
                a += q >> 16 & 255;
                b += q >> 8 & 255;
                c += q & 255;
            }
            for (int i = 0; i < n; i++) {
                tmp[i] = 0xFF000000 | a / m << 16 | b / m << 8 | c / m;
                int in = v[o + Math.min(n - 1, i + r + 1) * step], ex = v[o + Math.max(0, i - r) * step];
                a += (in >> 16 & 255) - (ex >> 16 & 255);
                b += (in >> 8 & 255) - (ex >> 8 & 255);
                c += (in & 255) - (ex & 255);
            }
            for (int i = 0; i < n; i++)
                v[o + i * step] = tmp[i];
        }
    }

    // ── Drawing ─────────────────────────────────────────────────────────────

    @Override
    protected void onDraw(Canvas c) {
        for (Sleeve s : row)
            if (s.look == null)
                s.set(null);
        c.save();
        c.scale(k, k);
        if (pane)
            pane(c);
        else
            shelf(c);
        c.restore();
    }

    private void words(Canvas c, String s, float x, float y, float size, boolean strong, int col, Paint.Align a, float room) {
        if (s.isEmpty())
            return;
        tp.setTypeface(strong ? bold : face);
        tp.setFakeBoldText(strong && !bold.isBold());
        tp.setTextSize(size);
        tp.setColor(col);
        tp.setTextAlign(a);
        if (room > 0) {
            float w = tp.measureText(s);
            if (w > room) {
                tp.setTextSize(Math.max(size * 0.78f, size * room / w));
                s = TextUtils.ellipsize(s, tp, room, TextUtils.TruncateAt.END).toString();
            }
        }
        c.drawText(s, x, y, tp);
    }

    private void glyph(Canvas c, Drawable g, float x, float y, float r) {
        g.setBounds(Math.round((x - r) * 8), Math.round((y - r) * 8), Math.round((x + r) * 8), Math.round((y + r) * 8));
        c.save();
        c.scale(0.125f, 0.125f);
        g.draw(c);
        c.restore();
    }

    private void bar(Canvas c, float x0, float x1, float y, float tall, int col) {
        p.setColor(col);
        c.drawRoundRect(x0, y - tall / 2, Math.max(x0, x1), y + tall / 2, tall / 2, tall / 2, p);
    }

    private void loudness(Canvas c) {
        int soft = al(T, 0.20f), ink = al(T, 0.80f);
        for (int i = 0; i < 2; i++) {
            float x = i == 0 ? volX0 - 28 : volX1 + 21, u = 0.86f;
            path.rewind();
            path.moveTo(x - 7 * u, volY - 3 * u);
            path.lineTo(x - 3.5f * u, volY - 3 * u);
            path.lineTo(x + u, volY - 7 * u);
            path.lineTo(x + u, volY + 7 * u);
            path.lineTo(x - 3.5f * u, volY + 3 * u);
            path.lineTo(x - 7 * u, volY + 3 * u);
            path.close();
            p.setColor(ink);
            c.drawPath(path, p);
            if (i == 1) {
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(1.4f);
                p.setStrokeCap(Paint.Cap.ROUND);
                for (int j = 0; j < 2; j++) {
                    float r = 4.4f + 3.6f * j;
                    box.set(x + 1 - r, volY - r, x + 1 + r, volY + r);
                    c.drawArc(box, -46, 92, false, p);
                }
                p.setStyle(Paint.Style.FILL);
            }
        }
        float x = volX0 + (volX1 - volX0) * loud;
        bar(c, volX0, volX1, volY, 4, soft);
        bar(c, volX0, x, volY, 4, ink);
        p.setColor(mx(mx(B, glow, pane ? 0.3f : 0f), T, 0.86f));
        c.drawCircle(x, volY, grab == VOL ? 8.5f : 6, p);
    }

    private float endX(int i) {
        return pane ? barX1 - (i == 0 ? 58 : 12) : flat ? MID + (i == 0 ? -160 : 160) : i == 0 ? 38 : W - 38;
    }

    private float endY() {
        return pane ? titleY + 4 : keyY;
    }

    private void ends(Canvas c) {
        for (int i = 0; i < 2; i++) {
            float x = endX(i), y = endY();
            if (grab == (i == 0 ? END_L : END_R)) {
                p.setColor(al(T, 0.14f));
                c.drawCircle(x, y, 22, p);
            }
            if (ends[i] != null)
                glyph(c, ends[i], x, y, 11);
            else
                words(c, i == 0 ? "-10" : "+10", x, y + 5.2f, 14.5f, true, al(T, 0.86f), Paint.Align.CENTER, 0);
        }
    }

    // ── Shelf ───────────────────────────────────────────────────────────────

    private final Matrix m = new Matrix();
    private static final android.graphics.PorterDuffXfermode OUT = new android.graphics.PorterDuffXfermode(
            android.graphics.PorterDuff.Mode.DST_OUT);
    private static final int MX = 20, MY = 4;
    private final float[] mesh = new float[(MX + 1) * (MY + 1) * 2];

    /**
     * One cover seen from the front, turned by an angle, standing on the shelf.
     */
    private void slab(Canvas c, Sleeve s, float x, float w, float turn, float size, float a0) {
        float co = (float) Math.cos(turn), si = (float) Math.sin(turn), far = 760f * w / 264f, floor = coverY + coverW / 2 * size;
        for (int side = 0; side < 2; side++) {
            float up = side == 0 ? -1f : 1f, gap = side == 0 ? 0f : 1.5f;
            for (int j = 0, o = 0; j <= MY; j++)
                for (int i = 0; i <= MX; i++, o += 2) {
                    float u = i / (float) MX - 0.5f, z = far / (far + u * w * si) * size;
                    mesh[o] = x + u * w * co * z;
                    mesh[o + 1] = floor + (z - size) * w / 2 + gap + up * w * z * (1f - j / (float) MY);
                }
            if (side == 1) {
                // The reflection hides what stands behind it.
                int a = MY * (MX + 1) * 2, b = a + MX * 2;
                path.rewind();
                path.moveTo(mesh[a], mesh[a + 1]);
                path.lineTo(mesh[b], mesh[b + 1]);
                path.lineTo(mesh[MX * 2], mesh[MX * 2 + 1]);
                path.lineTo(mesh[0], mesh[1]);
                path.close();
                p.setColor(0xFF000000);
                p.setXfermode(OUT);
                c.drawPath(path, p);
                p.setXfermode(null);
            }
            pic.setAlpha(Math.round((side == 0 ? 255 : 76) * a0));
            c.drawBitmapMesh(s.look.square, MX, MY, mesh, 0, null, 0, pic);
        }
        pic.setAlpha(255);
    }

    /**
     * The lights of the shelf as small pictures, stretched where they are
     * needed. As gradients they brought down the emulator's renderer now and
     * then, and this way they cost nothing while the covers move.
     */
    private Bitmap down, aside, line, spot;

    private interface Shade {
        int at(float x, float y);
    }

    private static Bitmap paint(int w, int hh, Shade s) {
        int[] v = new int[w * hh];
        for (int y = 0; y < hh; y++)
            for (int x = 0; x < w; x++)
                v[y * w + x] = s.at(w == 1 ? 0f : x / (w - 1f), hh == 1 ? 0f : y / (hh - 1f));
        return Bitmap.createBitmap(v, w, hh, Bitmap.Config.ARGB_8888);
    }

    private static float round(float x, float y) {
        float f = Math.max(0f, 1f - (float) Math.hypot(x * 2 - 1, y * 2 - 1));
        return f * f * (3 - 2 * f);
    }

    private void picture(Canvas c, Bitmap b, float x0, float y0, float x1, float y1, float a) {
        pic.setAlpha(Math.round(255 * a));
        box.set(x0, y0, x1, y1);
        c.drawBitmap(b, null, box, pic);
        pic.setAlpha(255);
    }

    private void lights() {
        down = paint(1, 48, (x, y) -> al(B, y));
        aside = paint(48, 1, (x, y) -> al(B, 0.9f * (1f - x)));
        line = paint(48, 1, (x, y) -> al(A, 0.25f + 0.75f * x));
        spot = paint(48, 48, (x, y) -> al(A, 0.80f * round(x, y)));
    }

    private void shelf(Canvas c) {
        float bottom = coverY + coverW / 2;
        if (down == null)
            lights();
        backdrop(c);
        float low = bottom + 84 * S;
        // The row on a sheet of its own: its ends dissolve into what lies behind.
        c.saveLayer(0, 0, side, low, null);
        // The furthest first.
        for (int far = 5; far >= 0; far--)
            for (int i = 0; i < 5; i++) {
                float f = i - 2 + slide, a = Math.abs(f);
                if (Math.round(a * 2) != far || a > 2.4f)
                    continue;
                float e = cl(f, -1f, 1f), w = coverW, u = w / 264f;
                slab(c, row[i], CX + (e * 166 + (f - e) * 66) * u, w, -e * 1.02f, 1f - Math.abs(e) * 0.10f - (a - Math.abs(e)) * 0.06f,
                        cl(2f - a, 0f, 1f));
            }
        pic.setXfermode(OUT);
        picture(c, down, 0, bottom, side, low - 3, 1f);
        p.setColor(0xFF000000);
        p.setXfermode(OUT);
        c.drawRect(0, low - 3.5f, side, low + 2, p); // no line where the sheet ends
        p.setXfermode(null);
        picture(c, aside, 0, 0, 86, low, 1f);
        c.save();
        c.scale(-1, 1, side / 2, 0);
        picture(c, aside, 0, 0, 86, low, 1f);
        c.restore();
        pic.setXfermode(null);
        c.restore();

        words(c, title, MID, titleY, 26, true, T, Paint.Align.CENTER, flat ? barX1 - barX0 : W - 56);
        words(c, artist, MID, titleY + 28, 16, false, al(T, 0.70f), Paint.Align.CENTER, flat ? barX1 - barX0 : W - 80);

        float v = part(), x = barX0 + (barX1 - barX0) * v, tall = 3 + 3 * grown;
        bar(c, barX0, barX1, barY, tall, al(T, 0.18f));
        if (duration > 0) {
            if (x > barX0 + 0.5f)
                picture(c, line, barX0, barY - tall / 2, x, barY + tall / 2, 1f);
            float r = 17 + 5 * grown;
            picture(c, spot, x - r, barY - r, x + r, barY + r, playing ? 1f : 0.45f);
            p.setColor(dark ? 0xFFFFFFFF : A);
            c.drawCircle(x, barY, 6 + 3 * grown, p);
        }
        words(c, time(shown()), barX0, barY + 32, 13, false, al(T, 0.74f), Paint.Align.LEFT, 0);
        if (duration > 0)
            words(c, time(duration), barX1, barY + 32, 13, false, al(T, 0.74f), Paint.Align.RIGHT, 0);

        p.setColor(al(T, dark ? 0.07f : 0.06f));
        c.drawRoundRect(MID - 126, keyY - 38, MID + 126, keyY + 38, 38, 38, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(1);
        p.setColor(al(T, 0.12f));
        c.drawRoundRect(MID - 126, keyY - 38, MID + 126, keyY + 38, 38, 38, p);
        p.setStyle(Paint.Style.FILL);
        for (int i = -1; i <= 1; i += 2)
            if (grab == (i < 0 ? PREV : NEXT)) {
                p.setColor(al(T, 0.12f));
                c.drawCircle(MID + i * keyGap, keyY, 30, p);
            }
        p.setColor(A);
        c.drawCircle(MID, keyY, 31 - 2 * press, p);
        glyph(c, playing ? pauseIn : playIn, MID, keyY, 15.5f);
        glyph(c, prev, MID - keyGap, keyY, 14.5f);
        glyph(c, skip, MID + keyGap, keyY, 14.5f);
        ends(c);
        loudness(c);
    }

    // ── Pane ────────────────────────────────────────────────────────────────

    private Bitmap dusk, vinyl;
    private float duskFor, vinylFor;

    private void dusk() {
        duskFor = h + S + sheetW;
        dusk = Bitmap.createBitmap(Math.round((sheetW + 60) / 3), Math.round((sheetH + 60) / 3), Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(dusk);
        c.scale(1 / 3f, 1 / 3f);
        Paint q = new Paint(Paint.ANTI_ALIAS_FLAG);
        q.setColor(al(0xFF000000, dark ? 0.020f : 0.011f));
        for (int i = 0; i < 12; i++) {
            float o = 26 - i * 2.2f;
            c.drawRoundRect(30 - o, 30 - o, 30 + sheetW + o, 30 + sheetH + o, 38 + o, 38 + o, q);
        }
    }

    /** How much of the record its label takes. */
    private static final float LABEL = 0.50f;

    /** The black of the record with its grooves and the light on them. Drawn once: only the label turns. */
    private static Bitmap vinyl(float r, float k) {
        int n = Math.max(8, Math.round(2 * r * k));
        Bitmap vinyl = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(vinyl);
        float u = n / 2f, px = Math.max(1f, k);
        c.translate(u, u);
        Paint q = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
        q.setColor(0xFF0E0E10);
        c.drawCircle(0, 0, u - 0.5f, q);
        q.setStyle(Paint.Style.STROKE);
        // Grooves, with a wider gap where one song ends.
        java.util.Random z = new java.util.Random(5);
        float in = u * (LABEL + 0.055f), out = u * 0.965f;
        for (float a = in; a < out; a += 1.35f * px) {
            float f = (a - in) / (out - in);
            boolean gap = Math.abs(f - 0.30f) < 0.012f || Math.abs(f - 0.63f) < 0.012f;
            q.setStrokeWidth(0.55f * px);
            q.setColor(gap ? 0xFF060607 : SidePage.alpha(0xFFFFFFFF, 10 + z.nextInt(16)));
            c.drawCircle(0, 0, a, q);
        }
        // Light that falls on it from two sides, with a breath of the cover's place in the room.
        q.setStyle(Paint.Style.FILL);
        int[] col = { 0x00FFFFFF, 0x00FFFFFF, 0x3CFFFFFF, 0x00FFFFFF, 0x00FFFFFF, 0x00FFFFFF, 0x2CFFFFFF, 0x00FFFFFF, 0x00FFFFFF };
        float[] at = { 0f, 0.07f, 0.125f, 0.19f, 0.5f, 0.565f, 0.625f, 0.69f, 1f };
        q.setColor(0xFF000000); // the grooves left it nearly clear
        q.setShader(new android.graphics.SweepGradient(0, 0, col, at));
        c.save();
        c.rotate(-90);
        c.drawCircle(0, 0, out, q);
        c.restore();
        q.setShader(null);
        // The raised edge.
        q.setStyle(Paint.Style.STROKE);
        q.setStrokeWidth(1.1f * px);
        q.setColor(0x38FFFFFF);
        c.drawCircle(0, 0, u - 1.1f * px, q);
        q.setColor(0xFF08080A);
        q.setStrokeWidth(2.2f * px);
        c.drawCircle(0, 0, u * LABEL + 1.4f * px, q);
        return vinyl;
    }

    private float pressing;

    /** Has the record made apart, before the screen is first seen. */
    private void press() {
        final float r = coverW / 2, by = k, want = r * by;
        if (!pane || now || want <= 0 || Math.abs(pressing - want) <= 0.5f || vinyl != null && Math.abs(vinylFor - want) <= 0.5f)
            return;
        pressing = want;
        WORK.execute(() -> {
            Bitmap b;
            try {
                b = vinyl(r, by);
            } catch (Throwable e) {
                return; // drawn when it is needed
            }
            b.prepareToDraw();
            post(() -> {
                if (pressing != want)
                    return;
                pressing = 0f;
                vinyl = b;
                vinylFor = want;
            });
        });
    }

    private void record(Canvas c, Sleeve s, float x, float y, float r) {
        if (vinyl == null || Math.abs(vinylFor - r * k) > 0.5f) {
            vinyl = vinyl(r, k);
            vinylFor = r * k;
        }
        picture(c, vinyl, x - r, y - r, x + r, y + r, 1f);
        BitmapShader sh = s.look.shader;
        float l = r * LABEL, z = 2 * l / s.look.square.getWidth();
        m.setScale(z, z);
        m.postTranslate(-l, -l);
        m.postRotate(angle);
        m.postTranslate(x, y);
        sh.setLocalMatrix(m);
        pic.setShader(sh);
        c.drawCircle(x, y, l, pic);
        pic.setShader(null);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(0.8f);
        p.setColor(0x33FFFFFF);
        c.drawCircle(x, y, l - 0.4f, p);
        p.setStyle(Paint.Style.FILL);
        // The hole for the pin.
        p.setColor(0xFF0E0E10);
        c.drawCircle(x, y, 5.6f, p);
        p.setColor(mx(glow, B, 0.45f));
        c.drawCircle(x, y, 3.4f, p);
    }

    private Shader lit, rim, shine;
    private float litFor;

    private void pane(Canvas c) {
        final float R = 38;
        backdrop(c);

        if (lit == null || litFor != h + S) {
            litFor = h + S;
            lit = new BitmapShader(raw, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            m.setScale((W + 120) / raw.getWidth(), (h + 120) / raw.getHeight());
            m.postTranslate(-60, -60);
            lit.setLocalMatrix(m);
            shine = new LinearGradient(sheetX, sheetY, sheetX + sheetW * 0.7f, sheetY + sheetH * 0.7f, 0x1FFFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP);
            rim = new LinearGradient(sheetX, sheetY, sheetX + sheetW, sheetY + sheetH, new int[] { 0x8CFFFFFF, 0x14FFFFFF, 0x47FFFFFF },
                    new float[] { 0f, 0.4f, 1f }, Shader.TileMode.CLAMP);
        }
        // A soft shadow, the glass, its light and its edge.
        if (dusk == null || duskFor != h + S + sheetW)
            dusk();
        picture(c, dusk, sheetX - 30, sheetY - 18, sheetX + sheetW + 30, sheetY + sheetH + 42, 1f);
        box.set(sheetX, sheetY, sheetX + sheetW, sheetY + sheetH);
        pic.setShader(lit);
        c.drawRoundRect(box, R, R, pic);
        pic.setShader(null);
        p.setColor(al(own != null ? sheet : B, frost));
        c.drawRoundRect(box, R, R, p);
        p.setColor(0xFF000000);
        p.setShader(shine);
        c.drawRoundRect(box, R, R, p);
        p.setShader(rim);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(1.2f);
        box.inset(0.6f, 0.6f);
        c.drawRoundRect(box, R, R, p);
        p.setStyle(Paint.Style.FILL);
        p.setShader(null);

        c.save();
        if (slide != 0f) {
            path.rewind();
            path.addRoundRect(sheetX + 1.2f, sheetY + 1.2f, sheetX + sheetW - 1.2f, sheetY + sheetH - 1.2f, R - 1, R - 1, Path.Direction.CW);
            c.clipPath(path);
        }
        for (int i = 1; i <= 3; i++) {
            float f = i - 2 + slide;
            if (Math.abs(f) >= 1f)
                continue;
            if (flat) {
                // Beside the words there is no room to roll: one gives way to the other.
                int a = Math.round(255 * cl(1.15f - 1.5f * Math.abs(f), 0f, 1f));
                if (a > 0) {
                    float x = CX + f * 90, r = coverW / 2 + 2;
                    boolean thin = a < 255;
                    if (thin)
                        c.saveLayerAlpha(x - r, coverY - r, x + r, coverY + r, a);
                    record(c, row[i], x, coverY, coverW / 2);
                    if (thin)
                        c.restore();
                }
                continue;
            }
            record(c, row[i], CX + f * sheetW, coverY, coverW / 2);
        }
        c.restore();

        float room = barX1 - barX0 - 92;
        words(c, title, barX0, titleY, 25, true, T, Paint.Align.LEFT, room);
        words(c, artist, barX0, titleY + 27, 16, false, al(T, 0.78f), Paint.Align.LEFT, room);
        ends(c);

        float x = barX0 + (barX1 - barX0) * part(), tall = 34 + 6 * grown, t0 = barY - tall / 2, t1 = barY + tall / 2;
        path.rewind();
        path.addRoundRect(barX0, t0, barX1, t1, tall / 2, tall / 2, Path.Direction.CW);
        p.setColor(al(T, 0.14f));
        c.drawPath(path, p);
        times(c, T);
        if (duration > 0 && x > barX0) {
            c.save();
            c.clipRect(barX0, t0, x, t1);
            p.setColor(A);
            c.drawPath(path, p);
            times(c, onA);
            c.restore();
        }

        float half = keyGap / 2 - 5, u = Math.min(1f, S) * 30;
        for (int i = -1; i <= 1; i++) {
            float cx = MID + i * keyGap, shrink = i == 0 ? 2 * press : 0;
            boolean down = grab == (i < 0 ? PREV : NEXT) && i != 0;
            p.setColor(al(T, i == 0 ? 0.92f : down ? 0.24f : 0.12f));
            float r = i == 0 ? u : 22;
            c.drawRoundRect(cx - half + shrink, keyY - u + shrink, cx + half - shrink, keyY + u - shrink, r, r, p);
            glyph(c, i < 0 ? prev : i > 0 ? skip : playing ? pauseIn : playIn, cx, keyY, i == 0 ? 16.5f : 14.5f);
        }
        loudness(c);
    }

    private void times(Canvas c, int col) {
        words(c, time(shown()), barX0 + 15, barY + 4.6f, 13, true, col, Paint.Align.LEFT, 0);
        if (duration > 0)
            words(c, time(duration), barX1 - 15, barY + 4.6f, 13, true, col, Paint.Align.RIGHT, 0);
    }

    // ── The finger ──────────────────────────────────────────────────────────

    private static final int NONE = 0, SEEK = 1, PLAY = 2, PREV = 3, NEXT = 4, VOL = 5, COVER = 6, END_L = 7, END_R = 8;
    private int grab = NONE;
    private boolean dragged;
    private float held, downX, downY, slop;

    private static boolean near(float x, float y, float bx, float by, float r) {
        return Math.hypot(x - bx, y - by) < r;
    }

    private int zone(float x, float y) {
        if (pane) {
            if (Math.abs(y - keyY) < 34 && x > barX0 - 6 && x < barX1 + 6)
                return x < MID - keyGap / 2 ? PREV : x < MID + keyGap / 2 ? PLAY : NEXT;
        } else {
            if (near(x, y, MID, keyY, 40))
                return PLAY;
            if (Math.abs(y - keyY) < 38 && Math.abs(x - MID) < 126)
                return x < MID ? PREV : NEXT;
        }
        for (int i = 0; i < 2; i++)
            if (near(x, y, endX(i), endY(), 26))
                return i == 0 ? END_L : END_R;
        if (Math.abs(y - barY) < 25 && x > barX0 - 14 && x < barX1 + 14)
            return duration > 0 ? SEEK : NONE;
        if (Math.abs(y - volY) < 24 && x > volX0 - 40 && x < volX1 + 40)
            return VOL;
        if (Math.abs(y - coverY) < coverW / 2 && (!pane || Math.abs(x - CX) < coverW / 2) && (!flat || x < side))
            return COVER;
        return NONE;
    }

    /** True where a drag to the side is not a change of screen. */
    boolean ownsTouch(float x, float y) {
        int z = zone(x / k, y / k);
        return z == SEEK || z == VOL || z == COVER;
    }

    boolean isHeld() {
        return grab == SEEK;
    }

    private float step() {
        return pane ? sheetW : 190f * coverW / 264f;
    }

    private void loudness(float v, boolean done) {
        loud = cl(v, 0f, 1f);
        listener.volume(loud, done);
        invalidate();
    }

    private void pull(float x, boolean done) {
        held = cl((x - barX0) / (barX1 - barX0), 0f, 0.999f);
        listener.seek(held, done);
        invalidate();
    }

    @SuppressLint("ClickableViewAccessibility") // the actions below stand in for the places
    @Override
    public boolean onTouchEvent(MotionEvent e) {
        float x = e.getX() / k, y = e.getY() / k;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                slop = android.view.ViewConfiguration.get(getContext()).getScaledTouchSlop() / k;
                grab = zone(x, y);
                if (grab == NONE)
                    return false;
                dragged = false;
                downX = x;
                downY = y;
                held = duration > 0 ? cl(position() / (float) duration, 0f, 1f) : 0f;
                kick();
                return true;
            case MotionEvent.ACTION_MOVE:
                if (!dragged && Math.hypot(x - downX, y - downY) > slop) {
                    if (grab != SEEK && grab != VOL && grab != COVER || Math.abs(y - downY) > Math.abs(x - downX)) {
                        grab = NONE; // the finger went elsewhere
                        kick();
                        return true;
                    }
                    dragged = true;
                    if (getParent() != null)
                        getParent().requestDisallowInterceptTouchEvent(true);
                }
                if (!dragged)
                    return true;
                if (grab == SEEK)
                    pull(x, false);
                else if (grab == VOL)
                    loudness((x - volX0) / (volX1 - volX0), false);
                else if (grab == COVER) {
                    // The row gives way a little, then it goes: never a place in between.
                    float way = x - downX, much = Math.max(0f, Math.abs(way) - slop);
                    slide = target != 0f ? slide : Math.signum(way) * Math.min(0.2f, much / step());
                    if (much > 26) {
                        grab = NONE;
                        leaf(way < 0);
                    }
                    kick();
                }
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                int was = grab;
                boolean up = e.getActionMasked() == MotionEvent.ACTION_UP;
                // A quick finger may leave without a word of where it went.
                if (!dragged && Math.hypot(x - downX, y - downY) > slop) {
                    if (was == COVER && Math.abs(x - downX) > Math.abs(y - downY))
                        dragged = true;
                    else if (was != SEEK && was != VOL)
                        was = NONE;
                }
                if (up && was == SEEK) {
                    pull(x, true);
                    at = (long) (held * duration);
                    atWhen = SystemClock.uptimeMillis();
                } else if (up && was == VOL)
                    loudness((x - volX0) / (volX1 - volX0), true);
                else if (up && was == COVER && dragged) {
                    if (up && Math.abs(x - downX) > 8)
                        leaf(x < downX);
                } else if (up && !dragged)
                    tap(was, x);
                grab = NONE;
                dragged = false;
                kick();
                return true;
            default:
                return grab != NONE;
        }
    }

    /** Another song: the row moves at once, the player follows. */
    private void leaf(boolean forward) {
        if (target != 0f) {
            queued = Math.max(-3, Math.min(3, queued + (forward ? 1 : -1)));
            return;
        }
        target = forward ? -1f : 1f;
        asked = SystemClock.uptimeMillis();
        side(forward);
        if (forward)
            listener.next();
        else
            listener.back();
        kick();
    }

    private void side(boolean forward) {
        way = forward ? 1 : -1;
        wayAt = SystemClock.uptimeMillis();
    }

    private void tap(int z, float x) {
        if (z == PLAY)
            listener.toggle();
        else if (z == PREV || z == NEXT) {
            side(z == NEXT);
            if (z == NEXT)
                listener.next();
            else
                listener.previous();
        } else if (z == END_L || z == END_R)
            listener.end(z == END_R);
        else if (z == COVER) {
            if (Math.abs(x - CX) <= coverW / 2)
                listener.toggle();
            else
                leaf(x > CX);
        } else
            return;
        playSoundEffect(android.view.SoundEffectConstants.CLICK);
    }

    @Override
    public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo n) {
        super.onInitializeAccessibilityNodeInfo(n);
        n.setClickable(true);
        n.addAction(new AccessibilityNodeInfo.AccessibilityAction(AccessibilityNodeInfo.ACTION_CLICK, playing ? "Pause" : "Play"));
        n.addAction(new AccessibilityNodeInfo.AccessibilityAction(R.id.scene_previous, "Previous"));
        n.addAction(new AccessibilityNodeInfo.AccessibilityAction(R.id.scene_next, "Next"));
        n.addAction(new AccessibilityNodeInfo.AccessibilityAction(R.id.scene_louder, "Louder"));
        n.addAction(new AccessibilityNodeInfo.AccessibilityAction(R.id.scene_quieter, "Quieter"));
        n.addAction(new AccessibilityNodeInfo.AccessibilityAction(R.id.scene_end_left, endSays[0]));
        n.addAction(new AccessibilityNodeInfo.AccessibilityAction(R.id.scene_end_right, endSays[1]));
    }

    @Override
    public boolean performAccessibilityAction(int action, Bundle args) {
        if (action == AccessibilityNodeInfo.ACTION_CLICK)
            listener.toggle();
        else if (action == R.id.scene_previous)
            listener.previous();
        else if (action == R.id.scene_next)
            listener.next();
        else if (action == R.id.scene_louder || action == R.id.scene_quieter)
            loudness(loud + (action == R.id.scene_louder ? 1 : -1) / 15f, true);
        else if (action == R.id.scene_end_left || action == R.id.scene_end_right)
            listener.end(action == R.id.scene_end_right);
        else
            return super.performAccessibilityAction(action, args);
        return true;
    }

    // ── In small ────────────────────────────────────────────────────────────

    /** A cover that does not exist, in the colours of the theme. */
    private Bitmap sample(int i) {
        Bitmap b = Bitmap.createBitmap(300, 300, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Paint q = new Paint(Paint.ANTI_ALIAS_FLAG);
        q.setShader(new LinearGradient(0, 0, 60, 300, mx(A, B, 0.55f), mx(A, T, 0.20f), Shader.TileMode.CLAMP));
        c.drawRect(0, 0, 300, 300, q);
        q.setShader(null);
        if (i == 0)
            for (int j = 0; j < 4; j++) {
                q.setColor(mx(j % 2 == 0 ? T : A, B, 0.10f + 0.16f * j));
                c.drawCircle(150, 170, 112 - j * 27, q);
                c.drawRect(38 + j * 27, 170, 262 - j * 27, 300, q);
            }
        else {
            q.setColor(mx(A, T, 0.62f));
            c.drawCircle(195, 130, 66, q);
            q.setColor(mx(B, A, 0.24f));
            c.drawCircle(110, 270, 112, q);
        }
        return b;
    }

    /** A still picture of the screen for the settings. */
    static Bitmap still(Context c, boolean pane, int bg, int text, int accent, int width, int height) {
        MusicScene s = new MusicScene(c, pane, Typeface.DEFAULT, bg, text, accent, null);
        int w = Math.max(width, 412), hh = Math.round(height * (w / (float) width));
        s.now = true;
        s.flat = false;
        s.size(w, hh);
        s.title = "Title";
        s.artist = "Artist";
        s.duration = 252_000;
        s.at = 96_000;
        s.playing = true;
        s.angle = -14f;
        s.loud = 0.6f;
        for (int i = 0; i < 5; i++)
            s.row[i].set(s.sample(i % 2));
        Bitmap b = Bitmap.createBitmap(w, hh, Bitmap.Config.ARGB_8888);
        Canvas on = new Canvas(b);
        on.drawColor(s.B);
        s.onDraw(on);
        return w == width ? b : Bitmap.createScaledBitmap(b, width, height, true);
    }
}
