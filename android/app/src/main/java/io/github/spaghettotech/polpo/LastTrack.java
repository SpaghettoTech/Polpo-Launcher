package io.github.spaghettotech.polpo;

import android.content.ComponentName;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSession;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import java.io.File;
import java.io.FileOutputStream;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The last thing that played, kept on the phone (1.28.0), so the music screen
 * has it ready after its app was closed or the phone restarted.
 *
 * <p>It only listens to the players' own events: nothing runs in between.
 * UI thread, except the picture.
 */
final class LastTrack {

    private static final String FILE = "last_track";
    private static final Object ART = new Object();

    String pkg, title, artist;
    long duration, at;
    /** Changes with the picture; 0 without one. */
    int art;
    /** The position was chosen by hand, after its player was gone. */
    boolean moved;

    /** Told after every change while the music screen is open. */
    static Runnable changed;

    private static LastTrack known;

    static LastTrack get(Context c) {
        if (known == null) {
            SharedPreferences p = c.getSharedPreferences(FILE, Context.MODE_PRIVATE);
            LastTrack t = new LastTrack();
            t.pkg = p.getString("pkg", null);
            t.title = p.getString("title", null);
            t.artist = p.getString("artist", "");
            t.duration = p.getLong("duration", 0);
            t.at = p.getLong("at", 0);
            t.art = p.getInt("art", 0);
            known = t;
        }
        return known.title == null || known.pkg == null ? null : known;
    }

    private void save(Context c) {
        c.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().putString("pkg", pkg).putString("title", title)
                .putString("artist", artist).putLong("duration", duration).putLong("at", at).putInt("art", art)
                .apply();
    }

    void moveTo(Context c, long at) {
        this.at = Math.max(0, duration > 0 ? Math.min(duration, at) : at);
        save(c);
    }

    // ── Reading a player ────────────────────────────────────────────────────

    static String first(String... all) {
        for (String s : all)
            if (s != null && !s.trim().isEmpty())
                return s.trim();
        return null;
    }

    static String title(MediaMetadata m) {
        return m == null ? null : first(m.getString(MediaMetadata.METADATA_KEY_TITLE),
                m.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE));
    }

    /** Artist and album on one line, never null. */
    static String by(MediaMetadata m, String title, String other) {
        String who = first(m != null ? m.getString(MediaMetadata.METADATA_KEY_ARTIST) : null,
                m != null ? m.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST) : null, other);
        String album = first(m != null ? m.getString(MediaMetadata.METADATA_KEY_ALBUM) : null);
        if (who == null)
            who = "";
        if (album != null && !album.equals(title) && !album.equals(who))
            who = who.isEmpty() ? album : who + " \u00b7 " + album;
        return who;
    }

    static Bitmap picture(MediaMetadata m) {
        if (m != null)
            for (String k : new String[] { MediaMetadata.METADATA_KEY_ALBUM_ART, MediaMetadata.METADATA_KEY_ART,
                    MediaMetadata.METADATA_KEY_DISPLAY_ICON }) {
                Bitmap b = m.getBitmap(k);
                if (b != null)
                    return b;
            }
        return null;
    }

    static boolean playing(PlaybackState s) {
        return s != null && (s.getState() == PlaybackState.STATE_PLAYING
                || s.getState() == PlaybackState.STATE_BUFFERING);
    }

    static long position(PlaybackState s) {
        if (s == null)
            return 0;
        long at = s.getPosition();
        if (s.getState() == PlaybackState.STATE_PLAYING && s.getLastPositionUpdateTime() > 0)
            at += (long) ((SystemClock.elapsedRealtime() - s.getLastPositionUpdateTime()) * s.getPlaybackSpeed());
        return Math.max(0, at);
    }

    /** What plays, else the player of the last track, else one with a title. */
    static MediaController pick(Context c, List<MediaController> all) {
        LastTrack last = get(c);
        MediaController best = null;
        int rank = -1;
        for (MediaController m : all) {
            PlaybackState s = m.getPlaybackState();
            boolean named = title(m.getMetadata()) != null;
            int r = s != null && s.getState() == PlaybackState.STATE_PLAYING ? 4
                    : playing(s) ? 3
                    : named && last != null && m.getPackageName().equals(last.pkg) ? 2 : named ? 1 : 0;
            if (r > rank) {
                rank = r;
                best = m;
            }
        }
        return best;
    }

    // ── Keeping it ──────────────────────────────────────────────────────────

    private static final Map<MediaSession.Token, Ear> EARS = new HashMap<>();
    private static MediaSessionManager.OnActiveSessionsChangedListener sessions;

    /** The notification access is there: from now on every player is heard. */
    static void attach(Context context, ComponentName listener) {
        final Context c = context.getApplicationContext();
        detach(c);
        try {
            MediaSessionManager m = (MediaSessionManager) c.getSystemService(Context.MEDIA_SESSION_SERVICE);
            sessions = list -> hear(c, list);
            m.addOnActiveSessionsChangedListener(sessions, listener, new Handler(Looper.getMainLooper()));
            hear(c, m.getActiveSessions(listener));
        } catch (Exception e) {
            sessions = null;
        }
    }

    static void detach(Context c) {
        try {
            if (sessions != null)
                ((MediaSessionManager) c.getSystemService(Context.MEDIA_SESSION_SERVICE))
                        .removeOnActiveSessionsChangedListener(sessions);
        } catch (Exception ignored) {
        }
        sessions = null;
        for (Ear e : EARS.values())
            e.stop();
        EARS.clear();
    }

    private static void hear(Context c, List<MediaController> list) {
        Map<MediaSession.Token, Ear> old = new HashMap<>(EARS);
        EARS.clear();
        if (list != null)
            for (MediaController m : list) {
                Ear e = old.remove(m.getSessionToken());
                if (e == null) {
                    e = new Ear(c, m);
                    m.registerCallback(e, new Handler(Looper.getMainLooper()));
                    e.note();
                }
                EARS.put(m.getSessionToken(), e);
            }
        for (Ear e : old.values()) {
            e.end();
            e.stop();
        }
        tell();
    }

    private static void tell() {
        if (changed != null)
            changed.run();
    }

    private static final class Ear extends MediaController.Callback {
        private final Context c;
        private final MediaController m;
        private PlaybackState state;

        Ear(Context c, MediaController m) {
            this.c = c;
            this.m = m;
            state = m.getPlaybackState();
        }

        void stop() {
            try {
                m.unregisterCallback(this);
            } catch (Exception ignored) {
            }
        }

        @Override
        public void onPlaybackStateChanged(PlaybackState s) {
            PlaybackState was = state;
            state = s;
            // Some players go back to zero when they stop: keep the real place.
            if (was != null && was.getState() == PlaybackState.STATE_PLAYING && !playing(s)
                    && (s == null || s.getPosition() <= 0))
                place(position(was));
            else
                note();
        }

        @Override
        public void onMetadataChanged(MediaMetadata d) {
            note();
        }

        void end() {
            if (state != null && state.getState() == PlaybackState.STATE_PLAYING)
                place(position(state));
        }

        private boolean mine() {
            LastTrack t = get(c);
            return t != null && t.pkg.equals(m.getPackageName());
        }

        private void place(long at) {
            if (mine())
                known.moveTo(c, at);
        }

        void note() {
            MediaMetadata d = m.getMetadata();
            String name = title(d);
            if (name == null)
                return;
            boolean on = playing(state);
            LastTrack t = get(c);
            // Something that never played is not the last track.
            if (!on && !(mine() && name.equals(t.title)))
                return;
            LastTrack n = new LastTrack();
            n.pkg = m.getPackageName();
            n.title = name;
            n.artist = by(d, name, null);
            n.duration = Math.max(0, d.getLong(MediaMetadata.METADATA_KEY_DURATION));
            boolean same = mine() && name.equals(t.title) && n.artist.equals(t.artist);
            long at = position(state);
            n.at = same && !on && at <= 0 ? t.at : n.duration > 0 ? Math.min(n.duration, at) : at;
            Bitmap b = picture(d);
            n.art = b == null ? same ? t.art : 0 : print(b);
            boolean draw = b != null && (t == null || n.art != t.art);
            known = n;
            n.save(c);
            if (draw)
                keep(c, b, n.art);
        }
    }

    /** A few pixels tell two covers apart. */
    private static int print(Bitmap b) {
        int h = b.getWidth() * 31 + b.getHeight();
        if (b.getConfig() != Bitmap.Config.HARDWARE)
            for (int i = 0; i < 64; i++)
                h = h * 31 + b.getPixel((i % 8 * 2 + 1) * b.getWidth() / 16, (i / 8 * 2 + 1) * b.getHeight() / 16);
        else
            h = h * 31 + b.getGenerationId();
        return h == 0 ? 1 : h;
    }

    private static File file(Context c) {
        return new File(c.getFilesDir(), "last_track.jpg");
    }

    private static void keep(Context c, Bitmap b, int id) {
        StillBlur.run(() -> {
            synchronized (ART) {
                File to = file(c), part = new File(to.getPath() + ".part");
                try {
                    Bitmap s = b.getConfig() == Bitmap.Config.HARDWARE ? b.copy(Bitmap.Config.ARGB_8888, false) : b;
                    float k = 800f / Math.max(s.getWidth(), s.getHeight());
                    if (k < 1f)
                        s = Bitmap.createScaledBitmap(s, Math.max(1, Math.round(s.getWidth() * k)),
                                Math.max(1, Math.round(s.getHeight() * k)), true);
                    try (FileOutputStream o = new FileOutputStream(part)) {
                        s.compress(Bitmap.CompressFormat.JPEG, 90, o);
                    }
                    if (!part.renameTo(to))
                        part.delete();
                } catch (Throwable ignored) {
                    part.delete();
                }
            }
        });
    }

    /** Worker thread. */
    static Bitmap picture(Context c) {
        synchronized (ART) {
            try {
                return BitmapFactory.decodeFile(file(c).getPath());
            } catch (Throwable e) {
                return null;
            }
        }
    }
}
