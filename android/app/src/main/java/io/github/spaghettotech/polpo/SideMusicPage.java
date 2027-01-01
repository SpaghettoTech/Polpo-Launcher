package io.github.spaghettotech.polpo;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.drawable.Drawable;
import android.media.AudioManager;
import android.media.MediaDescription;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/** Full-screen player: cover, position, transport, volume and what is next. */
@SuppressLint("ViewConstructor")
final class SideMusicPage extends SidePage {

    static final String KEY_STYLE = "side_music_style";

    private int style;
    private MusicDeck deck;
    /** Shelf or Pane: the whole screen, below the names at the top. */
    private MusicScene scene;
    private LinearLayout body, idle, transport, queueBox;
    private Card card;
    private TextView source, title, artist, elapsed, left;
    private ImageView play;
    private Slider seek, volume;
    private MediaController controller;
    private MediaController watched;
    private long duration;
    private boolean playing;
    private String artKey, queueKey, actionKey;
    private Bitmap art;
    /** Shown while no player holds it any more. */
    private LastTrack saved;
    private MusicResume starting;
    private long startAt;
    private TextView state;
    private LinearLayout shortcuts;
    private String shortcutKey, idleKey;

    SideMusicPage(Context c, SideScreens.Host host, int side) {
        super(c, host, side);
    }

    private final MediaController.Callback callback = new MediaController.Callback() {
        @Override
        public void onPlaybackStateChanged(PlaybackState state) {
            refresh();
        }

        @Override
        public void onMetadataChanged(MediaMetadata metadata) {
            refresh();
        }

        @Override
        public void onQueueChanged(List<MediaSession.QueueItem> queue) {
            refresh();
        }

        @Override
        public void onSessionDestroyed() {
            post(SideMusicPage.this::refresh);
        }
    };

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            showPosition();
            if (awake && playing)
                postDelayed(this, 500L);
        }
    };

    @Override
    void build() {
        artKey = queueKey = actionKey = shortcutKey = idleKey = null;
        art = null;
        style = Math.max(0, Math.min(MusicDeck.LABELS.length - 1, host.prefs().getInt(KEY_STYLE, 0)));
        deck = null;
        scene = null;
        play = null;
        if (style == MusicDeck.SHELF || style == MusicDeck.PANE) {
            scene = new MusicScene(getContext(), style == MusicDeck.PANE, face, bg, text, host.accent(), hand());
            if (surface.raw != null)
                scene.own(surface.image, surface.raw, pure());
            addView(scene, new LayoutParams(MATCH, MATCH));
        }
        final int on = scene != null ? scene.ink() : text;

        body = column();
        LinearLayout head = row();
        LinearLayout from = column();
        state = label("", 12f, scene != null ? scene.softInk() : sub);
        from.addView(state);
        source = single(strong("", 15f, on));
        from.addView(source, lp(MATCH, WRAP, 0, 0, dp(3), 0, 0));
        head.addView(from, lp(0, WRAP, 1f, 0, 0, 0, 0));
        shortcuts = row();
        head.addView(shortcuts);
        head.addView(icon("up", on, 24, 48, "Open the player", host::openPlayer));
        body.addView(head, lp(MATCH, WRAP, 0, dp(26), 0, dp(14), 0));

        seek = new Slider(getContext(), text, alpha(text, 0x4D)).seam();
        seek.setContentDescription("Position");
        seek.listener = (v, done) -> {
            showTimes((long) (duration * v));
            if (done)
                seekTo((long) (duration * v));
        };
        volume = new Slider(getContext(), alpha(text, 0x59), alpha(text, 0x21)).bar(
                LcdSkin.on() && !LcdSkin.modern() ? host.corner(17) : dp(17), new Glyph("vol", text, d));
        volume.setContentDescription("Volume");
        volume.listener = (v, done) -> setVolume(v);
        title = single(strong("", 24f, text));
        title.setEllipsize(android.text.TextUtils.TruncateAt.MARQUEE);
        title.setMarqueeRepeatLimit(1);
        title.setSelected(true);
        artist = single(label("", 16f, sub));
        elapsed = label("", 12f, sub);
        left = label("", 12f, sub);
        elapsed.setFontFeatureSettings("tnum");
        left.setFontFeatureSettings("tnum");
        transport = row();
        card = null;
        if (style == MusicDeck.CLASSIC) {
            card = new Card(getContext());
            FrameLayout room = new FrameLayout(getContext());
            room.addView(card, new LayoutParams(MATCH, WRAP, Gravity.CENTER));
            body.addView(room, lp(MATCH, 0, 1f, dp(18), dp(12), dp(18), dp(10)));
        } else if (scene == null) {
            deck = new MusicDeck(getContext(), face, new MusicDeck.Colors(bg, text, host.accent()), hand());
            for (TextView v : new TextView[] { title, artist, elapsed })
                v.setGravity(Gravity.CENTER_HORIZONTAL);
        }
        if (deck != null && flat()) {
            LinearLayout both = row(), words = column();
            both.addView(deck, lp(0, MATCH, 1f, dp(4), 0, dp(4), 0));
            words.addView(title, lp(MATCH, WRAP, 0, dp(26), 0, dp(26), 0));
            words.addView(artist, lp(MATCH, WRAP, 0, dp(26), dp(5), dp(26), dp(12)));
            words.addView(elapsed, lp(MATCH, WRAP, 0, dp(26), 0, dp(26), 0));
            both.addView(words, lp(0, WRAP, 1f, 0, 0, 0, 0));
            body.addView(both, lp(MATCH, 0, 1f, 0, 0, 0, 0));
        } else if (deck != null) {
            // The speaker has no display: the words stand below it.
            body.addView(new View(getContext()), lp(MATCH, 0, 1f, 0, 0, 0, 0));
            body.addView(deck, lp(MATCH, WRAP, 0, dp(4), 0, dp(4), dp(14)));
            for (TextView v : new TextView[] { title, artist, elapsed })
                v.setGravity(Gravity.CENTER_HORIZONTAL);
            body.addView(title, lp(MATCH, WRAP, 0, dp(26), 0, dp(26), 0));
            body.addView(artist, lp(MATCH, WRAP, 0, dp(26), dp(5), dp(26), dp(12)));
            body.addView(elapsed, lp(MATCH, WRAP, 0, dp(26), 0, dp(26), 0));
            body.addView(new View(getContext()), lp(MATCH, 0, 1f, 0, 0, 0, 0));
        }

        queueBox = column();
        if (!flat())
            body.addView(queueBox, lp(MATCH, WRAP, 0, dp(26), dp(8), dp(26), 0));
        addView(body, new LayoutParams(MATCH, MATCH));
        idle = column();
        idle.setPadding(dp(26), 0, dp(26), 0);
        addView(idle, new LayoutParams(MATCH, MATCH));
    }

    /** What the player on the screen can ask for. */
    private MusicDeck.Listener hand() {
        return new MusicDeck.Listener() {
            @Override
            public void previous() {
                skipTo(false);
            }

            @Override
            public void back() {
                // Many players only begin the song again when it is some seconds in.
                PlaybackState st = controller != null ? controller.getPlaybackState() : null;
                if (st != null && (st.getActions() & PlaybackState.ACTION_SEEK_TO) != 0 && LastTrack.position(st) > 2_000L)
                    controller.getTransportControls().seekTo(0);
                previous();
            }

            @Override
            public void toggle() {
                playPause();
            }

            @Override
            public void next() {
                skipTo(true);
            }

            @Override
            public void seek(float at, boolean done) {
                seek.listener.moved(at, done);
            }

            @Override
            public void volume(float at, boolean done) {
                setVolume(at);
                if (done)
                    showPosition(); // the step the phone really took
            }

            @Override
            public void jump(long by) {
                SideMusicPage.this.jump(by);
            }

            @Override
            public void end(boolean right) {
                Runnable r = endTap[right ? 1 : 0];
                if (r != null)
                    r.run();
            }
        };
    }

    @Override
    void still(boolean on) {
        if (scene != null)
            scene.run(!on && awake);
    }

    @Override
    boolean veiled() {
        return false;
    }

    @Override
    void applyInsets() {
        if (body == null)
            return;
        int l = toTheEdges() ? leftEdge : 0, r = toTheEdges() ? rightEdge : 0;
        body.setPadding(l, top + dp(12), r, foot());
        idle.setPadding(l + dp(26), top + dp(20), r + dp(26), foot());
        if (scene != null) {
            scene.setFoot(bottom + dp(12));
            scene.setEdges(top, leftEdge, rightEdge);
            head();
        }
    }

    /** On its side the scene keeps a place for the name of the player. */
    private void head() {
        float[] at = scene.head();
        if (at != null)
            body.setPadding(Math.round(at[0]), Math.round(at[1]), Math.round(at[2]), foot());
    }

    @Override
    boolean toTheEdges() {
        return scene != null;
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        post(this::applyInsets);
    }

    @Override
    int widest() {
        return flat() ? dp(900) : super.widest();
    }

    private AudioManager audio() {
        return (AudioManager) getContext().getSystemService(Context.AUDIO_SERVICE);
    }

    @Override
    void onWake() {
        LastTrack.changed = this::refresh;
        if (scene != null)
            scene.run(true);
        removeCallbacks(tick);
        post(tick);
    }

    @Override
    void onSleep() {
        LastTrack.changed = null;
        if (starting != null)
            starting.stop();
        starting = null;
        removeCallbacks(tick);
        if (scene != null)
            scene.run(false);
        watch(null);
    }

    private void watch(MediaController c) {
        if (watched != null && c != null && watched.getSessionToken().equals(c.getSessionToken()))
            return;
        try {
            if (watched != null)
                watched.unregisterCallback(callback);
            watched = c;
            if (c != null)
                c.registerCallback(callback);
        } catch (Exception e) {
            watched = null;
        }
    }

    @Override
    void refresh() {
        if (body == null)
            return;
        controller = host.media();
        LastTrack last = LastTrack.get(getContext());
        String t = controller != null ? LastTrack.title(controller.getMetadata()) : null;
        // A paused player of another app is not the last thing heard.
        if (t != null && last != null && !last.pkg.equals(controller.getPackageName())
                && !LastTrack.playing(controller.getPlaybackState()))
            t = null;
        // Players that stop forget the place: the saved one is right.
        if (t != null && last != null && last.at > 0 && t.equals(last.title)
                && last.pkg.equals(controller.getPackageName())
                && !LastTrack.playing(controller.getPlaybackState())
                && LastTrack.position(controller.getPlaybackState()) <= 0)
            t = null;
        if (t == null)
            controller = null;
        if (awake)
            watch(controller);
        MediaMetadata meta = controller != null ? controller.getMetadata() : null;
        NotificationInfo n = host.mediaNotification();
        if (n != null && !n.appPackage.equals(
                controller != null ? controller.getPackageName() : last != null ? last.pkg : n.appPackage))
            n = null;
        saved = controller == null ? last : null;
        if (saved != null)
            t = saved.title;
        else if (t == null && n != null)
            t = LastTrack.first(n.title);
        boolean any = t != null;
        body.setVisibility(any ? VISIBLE : GONE);
        if (scene != null)
            scene.setVisibility(any ? VISIBLE : GONE);
        idle.setVisibility(any ? GONE : VISIBLE);
        if (!any) {
            playing = false;
            setArt(null, "");
            buildIdle();
            return;
        }
        buildShortcuts();
        String who = saved != null ? saved.artist : LastTrack.by(meta, t, n != null ? n.text : null);
        setText(title, t);
        setText(artist, who);
        String pkg = controller != null ? controller.getPackageName()
                : saved != null ? saved.pkg : n != null ? n.appPackage : null;
        setText(source, appName(pkg, n));

        PlaybackState st = controller != null ? controller.getPlaybackState() : null;
        boolean was = playing;
        playing = LastTrack.playing(st);
        setText(state, starting != null ? "Starting" : playing ? "Playing from" : saved != null ? "Last played in" : "Paused in");
        duration = saved != null ? saved.duration
                : meta != null ? Math.max(0, meta.getLong(MediaMetadata.METADATA_KEY_DURATION)) : 0;
        seek.setEnabled(duration > 0);
        seek.handle = duration > 0;
        buildTransport(st, pkg);
        if (play != null && play.getTag() != (Object) playing) {
            play.setTag(playing);
            play.setImageDrawable(new Glyph(playing ? "pause" : "play", text, d));
            play.setContentDescription(playing ? "Pause" : "Play");
        }
        if (deck != null)
            deck.set(playing, duration);
        if (scene != null)
            scene.set(t, who, playing, duration);
        showPosition();
        buildQueue(st);
        if (saved != null)
            loadSavedArt(saved);
        else
            loadArt(meta, n, t + "|" + who);
        if (playing && !was && awake) {
            removeCallbacks(tick);
            post(tick);
        }
    }

    private static void setText(TextView v, String s) {
        if (!s.contentEquals(v.getText()))
            v.setText(s);
    }

    private String appName(String pkg, NotificationInfo n) {
        for (AppInfo a : host.apps())
            if (a.packageName != null && a.packageName.equals(pkg))
                return a.label;
        if (n != null && n.appLabel != null)
            return n.appLabel;
        try {
            android.content.pm.PackageManager pm = getContext().getPackageManager();
            return pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString();
        } catch (Exception e) {
            return pkg != null ? pkg : "This phone";
        }
    }

    private void showPosition() {
        if (elapsed == null || idle.getVisibility() == VISIBLE)
            return;
        AudioManager am = audio();
        if (am != null) {
            float now = am.getStreamVolume(AudioManager.STREAM_MUSIC)
                    / (float) Math.max(1, am.getStreamMaxVolume(AudioManager.STREAM_MUSIC));
            volume.set(now);
            if (deck != null)
                deck.setVolume(now);
            if (scene != null)
                scene.setVolume(now);
        }
        if (seek.held || deck != null && deck.isHeld() || scene != null && scene.isHeld())
            return;
        PlaybackState st = controller != null ? controller.getPlaybackState() : null;
        // A player that is coming back says zero at first.
        long at = starting != null && startAt > 0 ? startAt : saved != null ? saved.at : LastTrack.position(st);
        if (duration > 0)
            at = Math.min(duration, at);
        if (deck != null)
            deck.setPosition(at);
        if (scene != null)
            scene.setPosition(at);
        seek.set(duration > 0 ? at / (float) duration : 0f);
        showTimes(at);
    }

    private static String time(long ms) {
        long s = Math.max(0, ms) / 1000;
        return s >= 3600 ? String.format(Locale.US, "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60)
                : String.format(Locale.US, "%d:%02d", s / 60, s % 60);
    }

    /** The player's own actions (like, shuffle) at the ends, else ten seconds. */
    private void buildTransport(PlaybackState st, String pkg) {
        List<PlaybackState.CustomAction> own = st != null ? st.getCustomActions() : null;
        StringBuilder key = new StringBuilder().append(pkg);
        if (own != null)
            for (PlaybackState.CustomAction a : own)
                key.append('|').append(a.getAction()).append(a.getIcon());
        if (key.toString().equals(actionKey))
            return;
        actionKey = key.toString();
        Drawable[] icon = new Drawable[2];
        String[] says = { "Back ten seconds", "Forward ten seconds" };
        endTap[0] = () -> jump(-10_000L);
        endTap[1] = () -> jump(10_000L);
        List<PlaybackState.CustomAction> found = new ArrayList<>();
        List<Drawable> icons = new ArrayList<>();
        for (int i = 0; own != null && i < own.size() && found.size() < 2; i++) {
            try {
                icons.add(getContext().getPackageManager().getResourcesForApplication(pkg)
                        .getDrawable(own.get(i).getIcon(), null).mutate());
                found.add(own.get(i));
            } catch (Exception ignored) {
            }
        }
        for (int i = 0; found.size() == 2 && i < 2; i++) {
            final PlaybackState.CustomAction a = found.get(i);
            icon[i] = icons.get(i);
            says[i] = String.valueOf(a.getName());
            endTap[i] = () -> {
                if (controller != null)
                    controller.getTransportControls().sendCustomAction(a, a.getExtras());
            };
        }
        if (deck != null) {
            deck.setEnds(icon[0], says[0], icon[1], says[1]);
            return;
        }
        if (scene != null) {
            scene.setEnds(icon[0], says[0], icon[1], says[1]);
            return;
        }
        transport.removeAllViews();
        play = icon("play", text, 46, 72, "Play", this::playPause);
        View[] all = { end(0, icon[0], says[0]), icon("prev", text, 34, 56, "Previous", () -> skipTo(false)), play,
                icon("next", text, 34, 56, "Next", () -> skipTo(true)), end(1, icon[1], says[1]) };
        for (int i = 0; i < all.length; i++) {
            if (i > 0)
                transport.addView(new View(getContext()), lp(0, 1, 1f, 0, 0, 0, 0));
            transport.addView(all[i]);
        }
    }

    /** What the two outer keys do. */
    private final Runnable[] endTap = new Runnable[2];

    private View end(int i, Drawable icon, String says) {
        Runnable tap = () -> endTap[i].run();
        if (icon != null) {
            icon.setTint(text);
            ImageView v = icon("off", text, 24, 48, says, tap);
            v.setImageDrawable(icon);
            return v;
        }
        TextView v = strong(i == 0 ? "-10" : "+10", 15f, text);
        v.setGravity(Gravity.CENTER);
        v.setLayoutParams(new LinearLayout.LayoutParams(dp(48), dp(48)));
        v.setBackground(new android.graphics.drawable.RippleDrawable(
                android.content.res.ColorStateList.valueOf(alpha(text, 0x26)), null, null));
        v.setContentDescription(says);
        v.setOnClickListener(x -> tap.run());
        return v;
    }

    private void jump(long by) {
        if (duration <= 0)
            return;
        long to = Math.max(0, Math.min(duration, (long) (seek.value() * duration) + by));
        seek.set(to / (float) duration);
        if (deck != null)
            deck.setPosition(to);
        if (scene != null)
            scene.setPosition(to);
        showTimes(to);
        seekTo(to);
    }

    private void setVolume(float v) {
        AudioManager am = audio();
        if (am == null)
            return;
        int step = Math.round(v * am.getStreamMaxVolume(AudioManager.STREAM_MUSIC));
        try {
            if (step != am.getStreamVolume(AudioManager.STREAM_MUSIC))
                am.setStreamVolume(AudioManager.STREAM_MUSIC, step, 0);
        } catch (SecurityException ignored) {
            // Do not disturb forbids it.
        }
    }

    private void showTimes(long at) {
        if (style == MusicDeck.ORBIT) {
            setText(elapsed, duration > 0 ? time(at) + " / " + time(duration) : time(at));
            return;
        }
        setText(elapsed, time(at));
        setText(left, duration > 0 ? "-" + time(duration - at) : "Live");
    }

    private void playPause() {
        if (starting != null)
            return;
        if (controller == null && saved == null)
            host.mediaKey(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE); // only its notification is known
        else if (playing)
            controller.getTransportControls().pause();
        else
            resume(null);
    }

    private void skipTo(boolean next) {
        if (controller != null) {
            skip(controller, next);
        } else if (saved != null) {
            if (starting == null)
                resume(p -> skip(p, next));
        } else
            host.mediaKey(next ? KeyEvent.KEYCODE_MEDIA_NEXT : KeyEvent.KEYCODE_MEDIA_PREVIOUS);
    }

    private static void skip(MediaController c, boolean next) {
        if (next)
            c.getTransportControls().skipToNext();
        else
            c.getTransportControls().skipToPrevious();
    }

    private void seekTo(long at) {
        if (controller != null)
            controller.getTransportControls().seekTo(at);
        else if (saved != null) {
            saved.moved = true;
            saved.moveTo(getContext(), at); // it will start from there
            showPosition();
        }
    }

    /** Starts what is on the screen, whatever is left of its player. */
    private void resume(java.util.function.Consumer<MediaController> then) {
        final boolean gone = saved != null;
        final String name = gone ? saved.title : LastTrack.title(controller.getMetadata());
        final long at = gone ? saved.at : 0;
        startAt = at;
        final boolean moved = gone && saved.moved;
        starting = new MusicResume(getContext(), new MusicResume.Owner() {
            @Override
            public MediaController player(String pkg) {
                return host.media(pkg);
            }

            @Override
            public void key(int code) {
                host.mediaKey(code);
            }

            @Override
            public boolean here() {
                return awake && host.onScreen();
            }

            @Override
            public void done(MediaController p) {
                starting = null;
                if (p != null && then != null)
                    then.accept(p);
                else if (p != null && gone) {
                    back(p, name, at, moved);
                    // Some players know the track only a moment later.
                    postDelayed(() -> back(p, name, at, moved), 1200L);
                }
                refresh();
            }
        }, gone ? saved.pkg : controller.getPackageName());
        refresh();
    }

    /** A player that began the track again returns to where it was. */
    static void back(MediaController p, String name, long at, boolean moved) {
        long now = LastTrack.position(p.getPlaybackState());
        if (name.equals(LastTrack.title(p.getMetadata()))
                && (moved ? Math.abs(now - at) > 6_000L : at > 15_000L && now < 5_000L))
            p.getTransportControls().seekTo(at);
    }

    private void buildQueue(PlaybackState st) {
        List<MediaSession.QueueItem> queue = null;
        try {
            queue = controller != null ? controller.getQueue() : null;
        } catch (Exception ignored) {
        }
        if (scene != null) {
            // The neighbours are in the picture: no list below it.
            int at = -1;
            for (int i = 0; queue != null && st != null && i < queue.size(); i++)
                if (queue.get(i).getQueueId() == st.getActiveQueueItemId())
                    at = i;
            // The place in the queue is told before the new title: until then the old one counts.
            if (at >= 0 && !titled(queue, at))
                at = titled(queue, at - 1) ? at - 1 : titled(queue, at + 1) ? at + 1 : at;
            scene.setAround(at >= 0 ? song(queue, at, -1) : null, at >= 0 ? song(queue, at, 1) : null);
            return;
        }
        List<MediaSession.QueueItem> next = new ArrayList<>();
        int room = getHeight() > 0 && getHeight() < dp(700) ? 0 : 2;
        if (queue != null && st != null && room > 0) {
            int at = -1;
            for (int i = 0; i < queue.size(); i++)
                if (queue.get(i).getQueueId() == st.getActiveQueueItemId())
                    at = i;
            for (int i = at + 1; at >= 0 && i < queue.size() && next.size() < room; i++)
                if (queue.get(i).getDescription().getTitle() != null)
                    next.add(queue.get(i));
        }
        StringBuilder key = new StringBuilder("q");
        for (MediaSession.QueueItem q : next)
            key.append(q.getQueueId()).append(q.getDescription().getTitle());
        if (key.toString().equals(queueKey))
            return;
        queueKey = key.toString();
        queueBox.removeAllViews();
        if (next.isEmpty())
            return;
        queueBox.addView(heading("Up next"), lp(MATCH, WRAP, 0, 0, dp(6), 0, dp(2)));
        for (final MediaSession.QueueItem q : next) {
            MediaDescription m = q.getDescription();
            LinearLayout r = row();
            r.addView(single(label(m.getTitle(), 15f, text)), lp(0, WRAP, 1f, 0, 0, dp(12), 0));
            if (m.getSubtitle() != null) {
                TextView by = single(label(m.getSubtitle(), 14f, sub));
                by.setMaxWidth(dp(130));
                r.addView(by);
            }
            r.setBackground(pressable(null, 6));
            r.setOnClickListener(v -> {
                if (controller != null)
                    controller.getTransportControls().skipToQueueItem(q.getQueueId());
            });
            queueBox.addView(r, lp(MATCH, dp(40), 0, 0, 0, 0, 0));
        }
    }

    private boolean titled(List<MediaSession.QueueItem> queue, int at) {
        CharSequence t = at < 0 || at >= queue.size() ? null : queue.get(at).getDescription().getTitle();
        return t != null && t.toString().contentEquals(title.getText());
    }

    /** The song beside a place in the queue, and the one behind it. */
    private static MusicScene.Song song(List<MediaSession.QueueItem> queue, int at, int by) {
        MusicScene.Song near = null;
        for (int i = 2; i > 0; i--) {
            int j = at + i * by;
            if (j < 0 || j >= queue.size())
                continue;
            MediaDescription m = queue.get(j).getDescription();
            MusicScene.Song s = m.getTitle() != null ? new MusicScene.Song(m.getTitle().toString(), m.getIconBitmap()) : null;
            if (s != null)
                s.further = near;
            near = s;
        }
        return near;
    }

    // ── Cover ───────────────────────────────────────────────────────────────

    private void loadArt(MediaMetadata meta, NotificationInfo n, String key) {
        Bitmap b = LastTrack.picture(meta);
        if (b == null && n != null && n.notification != null && n.notification.getLargeIcon() != null) {
            try {
                Drawable x = n.notification.getLargeIcon().loadDrawable(getContext());
                if (x instanceof android.graphics.drawable.BitmapDrawable)
                    b = ((android.graphics.drawable.BitmapDrawable) x).getBitmap();
            } catch (Exception ignored) {
            }
        }
        setArt(b, key + (b != null ? "|" + b.getWidth() + "x" + b.getHeight() + "@" + b.getGenerationId() : ""));
    }

    private void loadSavedArt(LastTrack t) {
        final String key = "saved|" + t.pkg + t.title + t.artist + t.art;
        if (key.equals(artKey) || key.equals(asked))
            return;
        if (t.art == 0) {
            setArt(null, key);
            return;
        }
        asked = key;
        final Context c = getContext().getApplicationContext();
        StillBlur.run(() -> {
            final Bitmap b = LastTrack.picture(c);
            post(() -> {
                if (!key.equals(asked))
                    return;
                asked = null;
                if (saved != null)
                    setArt(b, key);
            });
        });
    }

    /** The picture being read. */
    private String asked;

    private void setArt(Bitmap b, String key) {
        if (Objects.equals(key, artKey))
            return;
        artKey = key;
        art = b;
        if (card != null)
            card.set(b);
        if (deck != null)
            deck.setArt(b);
        if (scene != null)
            scene.setArt(b);
    }

    // ── Apps ────────────────────────────────────────────────────────────────

    private static final String[] FIRST = { "com.google.android.apps.youtube.music", "com.google.android.youtube",
            "com.spotify.music" };

    /** Music apps, the best known first. The same ones wherever they appear. */
    private List<AppInfo> known = null;
    private int knownFor;

    private List<AppInfo> players(int most) {
        String[] marks = { "youtube", "spotify", "soundcloud", "deezer", "tidal", "music", "audio", "podcast",
                "player", "vlc", "radio" };
        List<AppInfo> found = new ArrayList<>(), all = host.apps();
        // Asked at every arrival: searched again only when the apps changed.
        int now = all.hashCode();
        if (known != null && now == knownFor)
            return known.size() > most ? new ArrayList<>(known.subList(0, most)) : known;
        for (String p : FIRST)
            for (AppInfo a : all)
                if (p.equals(a.packageName))
                    found.add(a);
        for (String m : marks)
            for (AppInfo a : all)
                if (a.packageName != null && !found.contains(a)
                        && (a.packageName.toLowerCase(Locale.ROOT) + " " + a.lowerLabel).contains(m))
                    found.add(a);
        known = found;
        knownFor = now;
        return found.size() > most ? new ArrayList<>(found.subList(0, most)) : found;
    }

    private static String key(List<AppInfo> of) {
        StringBuilder k = new StringBuilder();
        for (AppInfo a : of)
            k.append(a.packageName).append('|');
        return k.toString();
    }

    /** One tap to the music apps, always at the top. */
    private void buildShortcuts() {
        List<AppInfo> found = players(3);
        String key = key(found);
        if (key.equals(shortcutKey))
            return;
        shortcutKey = key;
        shortcuts.removeAllViews();
        for (final AppInfo a : found) {
            ImageView i = icon("off", text, 26, 44, "Open " + a.label, () -> host.launch(a.packageName));
            i.setImageDrawable(host.appIcon(a.packageName));
            shortcuts.addView(i);
        }
    }

    private void buildIdle() {
        boolean off = host.notifications() == null;
        List<AppInfo> found = players(5);
        String key = off + key(found);
        if (key.equals(idleKey))
            return;
        idleKey = key;
        idle.removeAllViews();
        LinearLayout m = off ? message("music", "Music access is off",
                "Allow the notification access to see and control what plays.", "Allow access", host::fixNotifications)
                : message("music", "Nothing played yet",
                        "Pick an app. The last track then stays here, ready to start again.", null, null);
        idle.addView(m, lp(MATCH, 0, 1f, 0, 0, 0, 0));
        for (final AppInfo a : found) {
            idle.addView(rule());
            LinearLayout r = row();
            ImageView i = new ImageView(getContext());
            i.setImageDrawable(host.appIcon(a.packageName));
            r.addView(i, lp(dp(34), dp(34), 0, 0, 0, dp(16), 0));
            r.addView(single(label(a.label, 16f, text)), lp(0, WRAP, 1f, 0, 0, 0, 0));
            r.addView(icon("up", sub, 20, 32, null, null));
            r.setBackground(pressable(null, 0));
            r.setOnClickListener(v -> host.launch(a.packageName));
            idle.addView(r, lp(MATCH, dp(60), 0, 0, 0, 0, 0));
        }
    }

    /**
     * The classic player: one card. The cover runs on, soft, under the
     * controls, and the seam between the two is the line of the song.
     */
    private final class Card extends FrameLayout {
        private final ImageView image, under;
        private final LinearLayout panel;
        private int job = 0;
        private boolean beside;

        Card(Context c) {
            super(c);
            setBackground(fill(mix(pure(), text, 0.10f), 20));
            setClipToOutline(true);
            under = new ImageView(c);
            under.setScaleType(ImageView.ScaleType.FIT_XY);
            addView(under);
            image = new ImageView(c);
            image.setBackgroundColor(mix(pure(), text, 0.16f));
            image.setOnClickListener(v -> host.openPlayer());
            image.setContentDescription("Cover, opens the player");
            addView(image);
            panel = column();
            LinearLayout times = row();
            left.setGravity(Gravity.END);
            times.addView(elapsed, lp(0, WRAP, 1f, 0, 0, 0, 0));
            times.addView(left);
            panel.addView(times, lp(MATCH, WRAP, 0, dp(18), dp(14), dp(18), 0));
            panel.addView(title, lp(MATCH, WRAP, 0, dp(18), dp(12), dp(18), 0));
            panel.addView(artist, lp(MATCH, WRAP, 0, dp(18), dp(4), dp(18), 0));
            panel.addView(transport, lp(MATCH, dp(76), 0, dp(8), dp(4), dp(8), 0));
            panel.addView(volume, lp(MATCH, dp(40), 0, dp(18), 0, dp(18), dp(14)));
            addView(panel);
            addView(seek);
            set(null);
        }

        void set(Bitmap b) {
            final int mine = ++job;
            if (b == null) {
                image.setScaleType(ImageView.ScaleType.FIT_CENTER);
                image.setImageDrawable(new Glyph("music", faint, d));
                under.setImageDrawable(null);
                requestLayout();
                return;
            }
            image.setPadding(0, 0, 0, 0);
            image.setScaleType(ImageView.ScaleType.CENTER_CROP);
            image.setImageBitmap(b);
            image.setAlpha(0.4f);
            image.animate().alpha(1f).setDuration(260).start();
            final int veil = alpha(pure(), 0xB4);
            StillBlur.run(() -> {
                try {
                    final Bitmap soft = mirrored(b, veil);
                    post(() -> {
                        if (mine == job)
                            under.setImageBitmap(soft);
                    });
                } catch (Throwable ignored) {
                    // The plain card stays.
                }
            });
        }

        @Override
        protected void onMeasure(int ws, int hs) {
            int w = MeasureSpec.getSize(ws), tall = MeasureSpec.getSize(hs);
            beside = MeasureSpec.getMode(hs) != MeasureSpec.UNSPECIFIED && w > tall * 1.4f;
            if (beside) {
                int side = Math.min(tall, w / 2), rest = MeasureSpec.makeMeasureSpec(w - side, MeasureSpec.EXACTLY);
                int full = MeasureSpec.makeMeasureSpec(tall, MeasureSpec.EXACTLY);
                if (art == null) {
                    int pad = side * 3 / 10;
                    image.setPadding(pad, pad, pad, pad);
                }
                image.measure(MeasureSpec.makeMeasureSpec(side, MeasureSpec.EXACTLY), full);
                under.measure(rest, full);
                panel.measure(rest, MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
                seek.measure(rest, MeasureSpec.makeMeasureSpec(dp(36), MeasureSpec.EXACTLY));
                setMeasuredDimension(w, tall);
                return;
            }
            int exact = MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY);
            panel.measure(exact, MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
            int low = panel.getMeasuredHeight(), all = w + low;
            if (MeasureSpec.getMode(hs) != MeasureSpec.UNSPECIFIED)
                all = Math.min(all, MeasureSpec.getSize(hs));
            int high = Math.max(0, all - low);
            if (art == null) {
                int pad = Math.min(w, high) * 3 / 10;
                image.setPadding(pad, pad, pad, pad);
            }
            image.measure(exact, MeasureSpec.makeMeasureSpec(high, MeasureSpec.EXACTLY));
            under.measure(exact, MeasureSpec.makeMeasureSpec(low, MeasureSpec.EXACTLY));
            seek.measure(exact, MeasureSpec.makeMeasureSpec(dp(36), MeasureSpec.EXACTLY));
            setMeasuredDimension(w, all);
        }

        @Override
        protected void onLayout(boolean changed, int l, int t, int r, int b) {
            if (beside) {
                int x = image.getMeasuredWidth(), h = b - t, y = Math.max(0, (h - panel.getMeasuredHeight()) / 2);
                image.layout(0, 0, x, h);
                under.layout(x, 0, r - l, h);
                panel.layout(x, y, r - l, y + panel.getMeasuredHeight());
                seek.layout(x, y - dp(14), r - l, y + dp(22));
                return;
            }
            int w = r - l, seam = image.getMeasuredHeight();
            image.layout(0, 0, w, seam);
            under.layout(0, seam, w, b - t);
            panel.layout(0, seam, w, seam + panel.getMeasuredHeight());
            seek.layout(0, seam - dp(18), w, seam + dp(18));
        }
    }

    /** The lower part of the cover, upside down and soft, in the colour of the theme. */
    private static Bitmap mirrored(Bitmap b, int veil) {
        Bitmap src = b.getConfig() == Bitmap.Config.HARDWARE ? b.copy(Bitmap.Config.ARGB_8888, false) : b;
        while (Math.min(src.getWidth(), src.getHeight()) >= 128)
            src = Bitmap.createScaledBitmap(src, src.getWidth() / 2, src.getHeight() / 2, true);
        int w = 48, h = 36;
        Bitmap out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);
        c.drawColor(veil | 0xFF000000);
        c.scale(1f, -1f, 0f, h / 2f);
        c.drawBitmap(src, new android.graphics.Rect(0, src.getHeight() / 4, src.getWidth(), src.getHeight()),
                new android.graphics.Rect(0, 0, w, h), new Paint(Paint.FILTER_BITMAP_FLAG));
        int[] px = new int[w * h];
        out.getPixels(px, 0, w, 0, 0, w, h);
        GlassEffect.blur(px, w, h, 3);
        out.setPixels(px, 0, w, 0, 0, w, h);
        new Canvas(out).drawColor(veil);
        return out;
    }
}
