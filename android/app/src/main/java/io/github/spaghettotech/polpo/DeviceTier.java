package io.github.spaghettotech.polpo;

import android.app.ActivityManager;
import android.content.Context;

/**
 * Rough performance class of the phone (1.18.1), computed once.
 *
 * <p>Low-end: Android's low-RAM flag, under 3 GB of RAM, a small per-app heap
 * or at most 4 CPU cores. On such phones Polpo Launcher lowers costs that are
 * barely visible: a smaller Glass backdrop and a lower Glass frame rate,
 * cheaper text glow and decorative animation steps. The look stays the same.
 */
public final class DeviceTier {

    private static Boolean lowEnd = null;

    private DeviceTier() {
    }

    public static boolean isLowEnd(Context context) {
        Boolean cached = lowEnd;
        if (cached != null)
            return cached;
        boolean low = false;
        try {
            ActivityManager am = context != null
                    ? (ActivityManager) context.getApplicationContext().getSystemService(Context.ACTIVITY_SERVICE)
                    : null;
            if (am != null) {
                if (am.isLowRamDevice())
                    low = true;
                if (am.getMemoryClass() <= 128)
                    low = true;
                ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
                am.getMemoryInfo(mi);
                if (mi.totalMem > 0 && mi.totalMem < 3L * 1024L * 1024L * 1024L)
                    low = true;
            }
            if (Runtime.getRuntime().availableProcessors() <= 4)
                low = true;
        } catch (Throwable ignored) {
        }
        lowEnd = low;
        return low;
    }
}
