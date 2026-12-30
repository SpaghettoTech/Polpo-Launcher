package io.github.spaghettotech.polpo;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ResolveInfo;
import android.media.browse.MediaBrowser;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.KeyEvent;

import java.util.List;

/**
 * Starts the last track again (1.28.0). Android has no single way that every
 * player obeys, so each one is tried and checked: the player if it is still
 * there, its background service, the media key, the player once more. It never
 * opens the app (1.29.0): if nothing plays, a short message says so.
 */
final class MusicResume {

    interface Owner {
        /** The player of the app, or null. */
        MediaController player(String pkg);

        void key(int code);

        /** False once the screen is gone: then nothing is said. */
        boolean here();

        /** The player that started, or null when none did. */
        void done(MediaController player);
    }

    private static final int PLAYER = 0, SERVICE = 1, KEY = 2, AGAIN = 3;

    private final Context c;
    private final Owner owner;
    private final String pkg;
    private final Handler h = new Handler(Looper.getMainLooper());
    private MediaBrowser browser;
    private int step = -1;
    private long until;
    private boolean over = false;

    MusicResume(Context c, Owner owner, String pkg) {
        this.c = c;
        this.owner = owner;
        this.pkg = pkg;
        h.post(this::next);
    }

    void stop() {
        over = true;
        h.removeCallbacksAndMessages(null);
        release();
    }

    private void release() {
        MediaBrowser b = browser;
        browser = null;
        try {
            if (b != null)
                b.disconnect();
        } catch (Exception ignored) {
        }
    }

    private void await(long ms) {
        until = SystemClock.uptimeMillis() + ms;
        h.removeCallbacks(look);
        h.postDelayed(look, 150L);
    }

    private final Runnable look = new Runnable() {
        @Override
        public void run() {
            if (over)
                return;
            MediaController p = owner.player(pkg);
            if (p != null && LastTrack.playing(p.getPlaybackState())) {
                over = true;
                // The service stands on its own a moment after it started.
                h.postDelayed(MusicResume.this::release, 3000L);
                owner.done(p);
            } else if (SystemClock.uptimeMillis() >= until)
                next();
            else
                h.postDelayed(this, 150L);
        }
    };

    private void next() {
        if (over)
            return;
        step++;
        if (step == PLAYER || step == AGAIN) {
            // The second time: a player that only woke up in the meantime.
            MediaController p = owner.player(pkg);
            if (p == null) {
                next();
                return;
            }
            p.getTransportControls().play();
            await(step == PLAYER ? 1500L : 2500L);
        } else if (step == SERVICE) {
            if (!connect())
                next();
        } else if (step == KEY) {
            release();
            if (!keyIsOurs()) {
                next();
                return;
            }
            owner.key(KeyEvent.KEYCODE_MEDIA_PLAY);
            await(2500L);
        } else {
            stop();
            if (owner.here())
                android.widget.Toast.makeText(c, "The player did not start.", android.widget.Toast.LENGTH_SHORT)
                        .show();
            owner.done(null);
        }
    }

    private boolean connect() {
        try {
            List<ResolveInfo> all = c.getPackageManager().queryIntentServices(
                    new Intent("android.media.browse.MediaBrowserService").setPackage(pkg), 0);
            if (all.isEmpty())
                return false;
            Bundle recent = new Bundle();
            recent.putBoolean("android.service.media.extra.RECENT", true);
            browser = new MediaBrowser(c.getApplicationContext(), new ComponentName(pkg, all.get(0).serviceInfo.name),
                    new MediaBrowser.ConnectionCallback() {
                        @Override
                        public void onConnected() {
                            if (over || browser == null || step != SERVICE)
                                return;
                            try {
                                MediaController m = new MediaController(c, browser.getSessionToken());
                                m.getTransportControls().prepare();
                                m.getTransportControls().play();
                                await(3500L);
                            } catch (Exception e) {
                                next();
                            }
                        }

                        @Override
                        public void onConnectionFailed() {
                            if (!over && step == SERVICE)
                                next();
                        }
                    }, recent);
            browser.connect();
            await(3000L);
            return true;
        } catch (Exception e) {
            release();
            return false;
        }
    }

    /** The key goes to the player Android remembers: only if it is this one. */
    private boolean keyIsOurs() {
        if (Build.VERSION.SDK_INT < 33)
            return true;
        try {
            return pkg.equals(((MediaSessionManager) c.getSystemService(Context.MEDIA_SESSION_SERVICE))
                    .getMediaKeyEventSessionPackageName());
        } catch (Exception e) {
            return false;
        }
    }
}
