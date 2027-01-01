package io.github.spaghettotech.polpo;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.TimeAnimator;
import android.content.Context;
import android.provider.Settings;
import android.view.animation.AnimationUtils;

/**
 * The clock of a movement. It starts with the first picture on the display, and
 * a late picture slows it for a moment: the movement never skips a part, as one
 * that follows the time of day does when the phone is busy.
 */
final class SoftClock extends TimeAnimator {

    interface Step {
        void at(float t);
    }

    /** Longest step between two pictures, in milliseconds: one missed at 60 a second is made up for in part. */
    private static final float MOST = 26f;
    /** All the delay one movement may gather: on a slow phone it must not become a slow one. */
    private float left = 110f;
    private static int running = 0;

    private long before = -1L;
    private float t = 0f;

    /** Something moves: work that can wait does. Main thread only. */
    static boolean busy() {
        return running > 0;
    }

    SoftClock(Context c, float ms, Step step) {
        float scale = Settings.Global.getFloat(c.getContentResolver(), Settings.Global.ANIMATOR_DURATION_SCALE, 1f);
        final float all = Math.max(1f, ms * scale);
        setTimeListener((a, total, delta) -> {
            long now = AnimationUtils.currentAnimationTimeMillis();
            if (before >= 0L) {
                float gone = Math.max(0L, now - before), kept = Math.min(Math.max(0f, gone - MOST), left);
                left -= kept;
                t = Math.min(1f, t + (gone - kept) / all);
            }
            before = now;
            ScrollActivityTracker.note(); // the background work waits
            step.at(t);
            if (t >= 1f && isStarted())
                end();
        });
        addListener(new AnimatorListenerAdapter() {
            private boolean on;

            @Override
            public void onAnimationStart(Animator a) {
                if (!on)
                    running++;
                on = true;
            }

            @Override
            public void onAnimationEnd(Animator a) {
                if (on)
                    running--;
                on = false;
            }
        });
    }
}
