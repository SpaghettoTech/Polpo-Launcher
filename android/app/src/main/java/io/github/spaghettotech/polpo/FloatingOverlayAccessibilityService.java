package io.github.spaghettotech.polpo;

import android.accessibilityservice.AccessibilityService;
import android.content.Intent;
import android.graphics.Rect;
import android.os.Build;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityWindowInfo;

/**
 * Accessibility service used as a trusted overlay host.
 *
 * Android 12+ clamps any SYSTEM_ALERT_WINDOW (TYPE_APPLICATION_OVERLAY)
 * window that is not touchable to alpha 0.8, so floating panels rendered
 * inside that host appear washed out compared to the launcher home.
 * A TYPE_ACCESSIBILITY_OVERLAY window is a trusted overlay: it is not
 * clamped, it does not block touches that land outside its (non touchable)
 * surface, and it can still take IME focus while a panel needs the keyboard.
 *
 * The window list is used for one thing only: reading the on-screen bounds of
 * the software keyboard. When a floating panel sits above another app whose
 * keyboard is up, the overlay host is not focused and therefore does not
 * receive IME insets; the keyboard boundary has to come from the accessibility
 * window list. No window content is read, stored or forwarded.
 */
public class FloatingOverlayAccessibilityService extends AccessibilityService {

    public static final String ACTION_STATE_CHANGED =
            "polpo.FLOATING_OVERLAY_A11Y_STATE_CHANGED";

    /** Set when the switch went off while the app was running: the user did it. */
    static final String PREF_USER_OFF = "solid_windows_user_off";

    private static volatile FloatingOverlayAccessibilityService instance = null;
    private static volatile boolean windowListAvailable = false;
    // The window list is queried from layout and touch paths. A short cache
    // avoids repeated accessibility binder round-trips during a drag or an
    // IME animation while staying responsive to keyboard show/hide.
    private static final long IME_CACHE_MS = 120L;
    private static volatile Rect cachedImeBounds = null;
    private static volatile long cachedImeAtMs = 0L;

    public static boolean isConnected() {
        return instance != null;
    }

    /** Turns the screen off like the power button. False when it cannot. */
    static boolean lockScreen() {
        FloatingOverlayAccessibilityService service = instance;
        if (service == null || android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.P)
            return false;
        try {
            return service.performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN);
        } catch (Throwable t) {
            return false;
        }
    }

    private static volatile long aliveCheckedAtMs = 0L;
    private static volatile boolean aliveResult = false;

    /**
     * True only when the system really still holds a live connection to the
     * service. A static instance alone is not enough: on Android 11 and on
     * several ROMs the binding can be dropped (process killed, "malfunctioning"
     * state) while the object or the Settings switch still look enabled.
     * getServiceInfo() goes through the accessibility connection and returns
     * null once that connection is gone. The probe is cached briefly so UI
     * code can call it freely.
     */
    public static boolean isAlive() {
        FloatingOverlayAccessibilityService service = instance;
        if (service == null)
            return false;
        long now = android.os.SystemClock.uptimeMillis();
        if (now - aliveCheckedAtMs < 2000L)
            return aliveResult;
        boolean alive;
        try {
            alive = service.getServiceInfo() != null;
        } catch (Throwable t) {
            alive = false;
        }
        aliveResult = alive;
        aliveCheckedAtMs = now;
        return alive;
    }

    private static void resetAliveCache() {
        aliveCheckedAtMs = 0L;
        aliveResult = false;
    }

    /**
     * True when the last {@link #getImeBoundsOnScreen()} call could actually
     * enumerate the screen windows. In that case a null IME result means
     * "no keyboard on screen" instead of "information unavailable".
     */
    public static boolean isWindowListAvailable() {
        return windowListAvailable;
    }

    /**
     * WindowManager bound to this service's TYPE_ACCESSIBILITY_OVERLAY
     * window token. Must be used to add/update/remove the overlay host when
     * the service is enabled.
     */
    public static WindowManager getOverlayWindowManager() {
        FloatingOverlayAccessibilityService service = instance;
        if (service == null)
            return null;
        try {
            return (WindowManager) service.getSystemService(WINDOW_SERVICE);
        } catch (Throwable t) {
            return null;
        }
    }

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        instance = this;
        resetAliveCache();
        rememberUserOff(false);
        notifyStateChanged();
    }

    /**
     * A force stop kills the process before any callback, so an unbind that
     * does arrive with the switch off means it was turned off in Settings.
     * Automatic recovery must respect that choice.
     */
    private void rememberUserOff(boolean off) {
        try {
            android.content.SharedPreferences p =
                    getSharedPreferences("polpo_prefs", MODE_PRIVATE);
            if (p.getBoolean(PREF_USER_OFF, false) != off)
                p.edit().putBoolean(PREF_USER_OFF, off).apply();
        } catch (Throwable ignored) {
        }
    }

    private boolean isSwitchedOn() {
        String flat = android.provider.Settings.Secure.getString(getContentResolver(),
                "enabled_accessibility_services");
        return flat != null && flat.contains(getClass().getName())
                && flat.contains(getPackageName() + "/");
    }

    /**
     * Bounds of the software keyboard window in screen coordinates, or null
     * when no IME is on screen (or when the window list is unavailable).
     */
    public static Rect getImeBoundsOnScreen() {
        FloatingOverlayAccessibilityService service = instance;
        if (service == null)
            return null;
        long now = android.os.SystemClock.uptimeMillis();
        long age = now - cachedImeAtMs;
        if (age < IME_CACHE_MS)
            return cachedImeBounds;
        if (age < IME_ASYNC_WINDOW_MS && windowListAvailable) {
            // Recent enough: answer from the cache and refresh it off the UI
            // thread. getWindows() plus getRoot() are two accessibility binder
            // round-trips; doing them synchronously from draw, layout and
            // touch paths cost whole frames while scrolling or dragging.
            refreshImeBoundsAsync(service);
            return cachedImeBounds;
        }
        Rect result = readImeBounds(service);
        cachedImeBounds = result;
        cachedImeAtMs = now;
        return result;
    }

    // Past this age the cached keyboard state is considered unknown and is
    // read synchronously again.
    private static final long IME_ASYNC_WINDOW_MS = 1000L;
    private static volatile boolean imeRefreshPending = false;
    private static java.util.concurrent.ExecutorService imeExecutor = null;

    private static synchronized java.util.concurrent.ExecutorService imeExecutor() {
        if (imeExecutor == null)
            imeExecutor = java.util.concurrent.Executors.newSingleThreadExecutor();
        return imeExecutor;
    }

    private static void refreshImeBoundsAsync(final FloatingOverlayAccessibilityService service) {
        if (imeRefreshPending)
            return;
        imeRefreshPending = true;
        try {
            imeExecutor().execute(() -> {
                try {
                    long started = android.os.SystemClock.uptimeMillis();
                    Rect r = readImeBounds(service);
                    // A synchronous read that happened meanwhile is newer.
                    if (cachedImeAtMs <= started) {
                        cachedImeBounds = r;
                        cachedImeAtMs = android.os.SystemClock.uptimeMillis();
                    }
                } finally {
                    imeRefreshPending = false;
                }
            });
        } catch (Throwable t) {
            imeRefreshPending = false;
        }
    }

    private static Rect readImeBounds(FloatingOverlayAccessibilityService service) {
        try {
            java.util.List<AccessibilityWindowInfo> windows = service.getWindows();
            windowListAvailable = windows != null;
            if (windows == null)
                return null;
            int screenH = service.getResources().getDisplayMetrics().heightPixels;
            for (AccessibilityWindowInfo w : windows) {
                if (w == null || w.getType() != AccessibilityWindowInfo.TYPE_INPUT_METHOD)
                    continue;
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    // The touchable region is exactly the keyboard area: it
                    // excludes the IME elevation shadow and is empty while a
                    // dismissed IME window lingers in the window list with no
                    // surface. Using raw window bounds in that state made the
                    // launcher believe the keyboard was still up and clamped
                    // the floating panel to the former IME zone forever.
                    android.graphics.Region region = new android.graphics.Region();
                    w.getRegionInScreen(region);
                    if (region.isEmpty())
                        continue;
                    // A dismissed IME can stay listed with the same touchable
                    // region until its window is torn down. Its accessibility
                    // root, however, disappears as soon as the input view is
                    // detached. Requiring a live root avoids treating that
                    // lingering window as an on-screen keyboard.
                    android.view.accessibility.AccessibilityNodeInfo imeRoot = w.getRoot();
                    if (imeRoot == null)
                        continue;
                    imeRoot.recycle();
                    Rect r = region.getBounds();
                    if (r.width() > 0 && r.height() > 0)
                        return r;
                } else {
                    Rect r = new Rect();
                    w.getBoundsInScreen(r);
                    if (r.width() <= 0 || r.height() <= 0)
                        continue;
                    // A dismissed IME can stay listed with full-screen bounds.
                    // A real keyboard only covers the lower part of the screen.
                    if (screenH > 0 && r.top < screenH * 0.35f)
                        continue;
                    // A hidden IME can also linger with keyboard-sized bounds;
                    // only a window with a live root is really on screen.
                    android.view.accessibility.AccessibilityNodeInfo legacyRoot = w.getRoot();
                    if (legacyRoot == null)
                        continue;
                    legacyRoot.recycle();
                    // Legacy bounds include the shadow above the keys.
                    int shadow = Math.round(16
                            * service.getResources().getDisplayMetrics().density);
                    r.top = Math.max(0, r.top - shadow);
                    return r;
                }
            }
        } catch (Throwable ignored) {
            windowListAvailable = false;
        }
        return null;
    }

    @Override
    public boolean onUnbind(Intent intent) {
        if (!isSwitchedOn())
            rememberUserOff(true);
        instance = null;
        resetAliveCache();
        windowListAvailable = false;
        cachedImeBounds = null;
        cachedImeAtMs = 0L;
        notifyStateChanged();
        // Ask the system to reuse this service object on the next bind. Some
        // ROMs unbind the accessibility service after a long idle period;
        // without this the static instance stays null even though the
        // permission is still granted, until the user toggles it.
        return true;
    }

    @Override
    public void onRebind(Intent intent) {
        super.onRebind(intent);
        instance = this;
        resetAliveCache();
        windowListAvailable = false;
        cachedImeBounds = null;
        cachedImeAtMs = 0L;
        notifyStateChanged();
    }

    @Override
    public void onDestroy() {
        instance = null;
        resetAliveCache();
        windowListAvailable = false;
        cachedImeBounds = null;
        cachedImeAtMs = 0L;
        notifyStateChanged();
        super.onDestroy();
    }

    private void notifyStateChanged() {
        try {
            Intent intent = new Intent(ACTION_STATE_CHANGED);
            intent.setPackage(getPackageName());
            sendBroadcast(intent);
        } catch (Throwable ignored) {
        }
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        // The window list is read on demand for the keyboard boundary; no
        // accessibility event content is needed or stored.
    }

    @Override
    public void onInterrupt() {
    }
}
