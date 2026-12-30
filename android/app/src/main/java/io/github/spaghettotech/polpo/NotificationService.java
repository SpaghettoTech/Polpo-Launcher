package io.github.spaghettotech.polpo;

import android.app.Notification;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;
import android.util.Log;

import java.util.ArrayList;
import java.util.List;

/**
 * Notification Listener Service – captures active notifications in real-time.
 */
public class NotificationService extends NotificationListenerService {

    private static final String TAG = "polpo:Notif";
    private static volatile NotificationService instance;
    private static volatile Callback callback;
    private static final List<NotificationInfo> history = java.util.Collections.synchronizedList(new ArrayList<>());
    private static final String PREFS = "notification_history";
    private static final Object fileLock = new Object();
    private final android.os.Handler mainHandler = new android.os.Handler(android.os.Looper.getMainLooper());
    private final java.util.concurrent.ExecutorService saveExecutor = java.util.concurrent.Executors.newSingleThreadExecutor();
    private static volatile boolean historyLoaded = false;

    public interface Callback {
        void onNotificationsChanged();
    }

    public static void setCallback(Callback cb) {
        callback = cb;
    }

    public static NotificationService getInstance() {
        return instance;
    }

    @Override
    public void onCreate() {
        super.onCreate();
        instance = this;
        Log.d(TAG, "NotificationService created");
        // Load history off the main thread to avoid blocking startup
        new Thread(this::loadHistory).start();
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        if (savePending) saveHistory();
        mainHandler.removeCallbacksAndMessages(null);
        saveExecutor.shutdown();
        instance = null;
        lastAliveResult = false;
        lastAliveCheckMs = 0L;
        notifyCallback();
    }

    @Override
    public void onConfigurationChanged(android.content.res.Configuration c) {
        super.onConfigurationChanged(c);
        labels.clear(); // the language may be another one
    }

    @Override
    public void onNotificationPosted(StatusBarNotification sbn) {
        forgetActive();
        List<NotificationInfo> parsed = parseSbn(sbn);
        if (parsed.isEmpty()) return;

        boolean changed = false;
        synchronized (history) {
            for (NotificationInfo n : parsed) {
                if (!n.isOngoing) {
                    changed = true;
                    // Remove only TRUE duplicates:
                    // 1. Same key + same postTime  → exact duplicate (e.g. service restart replaying the same event)
                    // 2. Same content (pkg + title + text) → content duplicate regardless of key
                    //
                    // We deliberately do NOT remove by sbnKey alone. Messaging apps (WhatsApp,
                    // Telegram, etc.) reuse the same sbnKey for every message in a conversation:
                    // removing all entries with the same key would wipe older messages that are
                    // no longer in the notification's current EXTRA_MESSAGES window.
                    history.removeIf(existing ->
                        (java.util.Objects.equals(existing.sbnKey, n.sbnKey) && existing.postTime == n.postTime) ||
                        (!n.isMessaging() && java.util.Objects.equals(existing.appPackage, n.appPackage) &&
                         java.util.Objects.equals(existing.title, n.title) &&
                         java.util.Objects.equals(existing.text, n.text))
                    );
                    history.add(0, n);
                }
            }
            // Ensure strictly sorted by post time descending
            if (changed)
                history.sort((a, b) -> Long.compare(b.postTime, a.postTime));
        }

        // Ongoing notifications (downloads, players, navigation) can update
        // every second and are not part of the history: nothing to save.
        if (changed)
            scheduleSaveHistory();
        notifyCallback();
    }

    @Override
    public void onNotificationRemoved(StatusBarNotification sbn) {
        forgetActive();
        notifyCallback();
    }

    @Override
    public void onListenerConnected() {
        super.onListenerConnected();
        instance = this;
        lastAliveResult = true;
        lastAliveCheckMs = android.os.SystemClock.uptimeMillis();
        Log.d(TAG, "NotificationService connected");
        forgetActive();
        // Reading and merging up to 1000 saved notifications held the UI
        // thread for the whole time at every start.
        new Thread(this::fillHistory, "polpo-history").start();

        LastTrack.attach(this, new android.content.ComponentName(this, NotificationService.class));

        // Notify immediately and then twice more to handle slow activity resumes
        notifyCallback();
        mainHandler.postDelayed(this::notifyCallback, 500);
        mainHandler.postDelayed(this::notifyCallback, 2000);
    }

    private void fillHistory() {
        // What was on the phone when the history was emptied stays out of it.
        final long clearedAt = getSharedPreferences(PREFS, MODE_PRIVATE).getLong("cleared_at", 0L);
        // Ensure history is loaded OUTSIDE synchronized(history) to avoid lock-order deadlock with fileLock
        if (!historyLoaded) {
            loadHistory();
        }

        synchronized (history) {
            // Initial history population with current active notifications
            try {
                StatusBarNotification[] active = getActiveNotifications();
                if (active != null) {
                    for (StatusBarNotification sbn : active) {
                        List<NotificationInfo> parsed = parseSbn(sbn);
                        for (NotificationInfo n : parsed) {
                            if (!n.isOngoing && n.postTime > clearedAt) {
                                // Same safe deduplication as onNotificationPosted:
                                // only remove exact duplicates, preserve older messages.
                                history.removeIf(existing ->
                                    (java.util.Objects.equals(existing.sbnKey, n.sbnKey) && existing.postTime == n.postTime) ||
                                    (!n.isMessaging() && java.util.Objects.equals(existing.appPackage, n.appPackage) &&
                                     java.util.Objects.equals(existing.title, n.title) &&
                                     java.util.Objects.equals(existing.text, n.text)));
                                history.add(n);
                            }
                        }
                    }
                    history.sort((a, b) -> Long.compare(b.postTime, a.postTime));
                }
            } catch (Exception e) {
                Log.e(TAG, "Failed to populate history on connect", e);
            }
        }
        mainHandler.post(this::notifyCallback);
    }

    /**
     * The system unbound the listener (doze, OEM process cleanup, access
     * re-grant). Drop the stale instance so the launcher's safety net can
     * request a rebind instead of showing an empty notification list forever.
     */
    @Override
    public void onListenerDisconnected() {
        super.onListenerDisconnected();
        Log.w(TAG, "NotificationService disconnected");
        LastTrack.detach(this);
        forgetActive();
        instance = null;
        lastAliveResult = false;
        lastAliveCheckMs = 0L;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            try {
                requestRebind(new android.content.ComponentName(this, NotificationService.class));
            } catch (Throwable ignored) {
            }
        }
        notifyCallback();
    }

    private void notifyCallback() {
        Callback cb = callback;
        if (cb != null) {
            if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) {
                cb.onNotificationsChanged();
            } else {
                mainHandler.post(cb::onNotificationsChanged);
            }
        }
        // The broadcast covers floating windows over other apps, when no
        // callback is set. With a callback it only caused a second refresh,
        // and with nothing on screen the launcher ignores it.
        if (cb != null || !MainActivity.wantsNotificationUpdates()) return;
        android.content.Intent intent = new android.content.Intent("polpo.NOTIF_UPDATE");
        intent.setPackage(getPackageName());
        sendBroadcast(intent);
    }

    public List<NotificationInfo> getHistory() {
        synchronized (history) {
            return new ArrayList<>(history);
        }
    }

    /** Empties the history and leaves the current notifications alone. */
    public void clearSavedHistory() {
        synchronized (history) {
            historyLoaded = true;
            history.clear();
        }
        getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                .putLong("cleared_at", System.currentTimeMillis()).apply();
        saveHistory();
        notifyCallback();
    }

    public void deleteFromHistory(String sbnKey, long postTime) {
        boolean stillHasKey = false;
        synchronized (history) {
            history.removeIf(n -> java.util.Objects.equals(n.sbnKey, sbnKey) && n.postTime == postTime);
            for (NotificationInfo n : history) {
                if (java.util.Objects.equals(n.sbnKey, sbnKey)) {
                    stillHasKey = true;
                    break;
                }
            }
        }
        if (!stillHasKey && sbnKey != null && !sbnKey.isEmpty()) {
            recentlyDismissedKeys.put(sbnKey, System.currentTimeMillis());
            try {
                cancelNotification(sbnKey);
            } catch (Throwable ignored) {}
        }
        saveHistory();
        notifyCallback();
    }

    // Saving rewrites the whole history file: a burst of messages is written
    // once. After a kill in between, the notifications still active are read
    // again when the listener reconnects.
    private final Runnable saveHistoryRunnable = this::saveHistory;
    private boolean savePending = false;

    private void scheduleSaveHistory() {
        if (savePending) return;
        savePending = true;
        mainHandler.postDelayed(saveHistoryRunnable, 3000);
    }

    /** Kept out of the phone backup: messages and codes stay on this phone. */
    private android.util.AtomicFile historyFile() {
        java.io.File file = new java.io.File(getNoBackupFilesDir(), "notification_history.json");
        java.io.File old = new java.io.File(getFilesDir(), "notification_history.json");
        if (old.exists() && (file.exists() ? !old.delete() : !old.renameTo(file)))
            Log.w(TAG, "The old history file could not be moved");
        return new android.util.AtomicFile(file);
    }

    private void saveHistory() {
        savePending = false;
        mainHandler.removeCallbacks(saveHistoryRunnable);
        if (saveExecutor.isShutdown()) return;
        saveExecutor.execute(() -> {
            synchronized (fileLock) {
                // Never replace a file that has not been read yet.
                if (!historyLoaded) loadHistory();
                final List<NotificationInfo> toSave;
                synchronized (history) {
                    if (history.size() > 1000) {
                        history.subList(1000, history.size()).clear();
                    }
                    toSave = new ArrayList<>(history);
                }
                android.util.AtomicFile file = historyFile();
                java.io.FileOutputStream fos = null;
                try {
                    org.json.JSONArray array = new org.json.JSONArray();
                    for (NotificationInfo n : toSave) {
                        array.put(n.toJson());
                    }
                    fos = file.startWrite();
                    fos.write(array.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
                    file.finishWrite(fos);
                    Log.d(TAG, "History saved: " + toSave.size() + " items");
                } catch (Exception e) {
                    if (fos != null) file.failWrite(fos);
                    Log.e(TAG, "Error saving history", e);
                }
            }
        });
    }

    private void loadHistory() {
        synchronized (fileLock) {
            try {
                android.util.AtomicFile file = historyFile();
                if (!file.getBaseFile().exists()) {
                    Log.d(TAG, "No history file found to load");
                    historyLoaded = true;
                    return;
                }

                StringBuilder sb = new StringBuilder();
                try (java.io.FileInputStream fis = file.openRead();
                     java.io.BufferedReader reader = new java.io.BufferedReader(
                             new java.io.InputStreamReader(fis, java.nio.charset.StandardCharsets.UTF_8))) {
                    String line;
                    while ((line = reader.readLine()) != null) sb.append(line);
                }

                org.json.JSONArray array = new org.json.JSONArray(sb.toString());
                List<NotificationInfo> loaded = new ArrayList<>(array.length());
                for (int i = 0; i < array.length(); i++) {
                    loaded.add(NotificationInfo.fromJson(array.getJSONObject(i)));
                }
                synchronized (history) {
                    if (!historyLoaded) {
                        historyLoaded = true;
                        if (history.isEmpty()) {
                            history.addAll(loaded);
                        } else {
                            for (NotificationInfo n : loaded) {
                                boolean exists = false;
                                for (NotificationInfo existing : history) {
                                    if (java.util.Objects.equals(existing.sbnKey, n.sbnKey) && existing.postTime == n.postTime) {
                                        exists = true;
                                        break;
                                    }
                                }
                                if (!exists) history.add(n);
                            }
                            history.sort((a, b) -> Long.compare(b.postTime, a.postTime));
                        }
                    }
                }
                Log.d(TAG, "History loaded: " + loaded.size() + " items");
            } catch (Exception e) {
                Log.e(TAG, "Error loading history", e);
                historyLoaded = true; // unreadable: start again
            }
        }
    }

    private List<NotificationInfo> parseSbn(StatusBarNotification sbn) {
        List<NotificationInfo> result = new ArrayList<>();
        try {
            Notification n = sbn.getNotification();
            if (n == null) return result;

            if ((n.flags & Notification.FLAG_GROUP_SUMMARY) != 0) return result;

            Bundle extras = n.extras;
            if (extras == null) return result;

            String pkg = sbn.getPackageName();
            String sbnKey = sbn.getKey();
            String appLabel = getAppLabel(pkg);

            CharSequence titleCs = extras.getCharSequence(Notification.EXTRA_TITLE);
            CharSequence textCs = extras.getCharSequence(Notification.EXTRA_TEXT);
            String title = titleCs != null ? titleCs.toString() : "";
            String text = textCs != null ? textCs.toString() : "";

            android.os.Parcelable[] messages = extras.getParcelableArray(Notification.EXTRA_MESSAGES);
            CharSequence[] lines = extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES);

            boolean isOngoing = (n.flags & Notification.FLAG_ONGOING_EVENT) != 0 
                    || (n.flags & Notification.FLAG_NO_CLEAR) != 0;

            boolean addedMultiple = false;
            if (messages != null && messages.length > 0) {
                for (int i = 0; i < messages.length; i++) {
                    if (messages[i] instanceof android.os.Bundle) {
                        android.os.Bundle msgBundle = (android.os.Bundle) messages[i];
                        CharSequence msgText = msgBundle.getCharSequence("text");
                        CharSequence sender = msgBundle.getCharSequence("sender");
                        String mTitle = sender != null ? sender.toString() : title;
                        String mText = msgText != null ? msgText.toString() : "";
                        long msgTime = msgBundle.getLong("time", 0);
                        long finalTime = msgTime > 0 ? msgTime : sbn.getPostTime() + i;
                        if (!mText.isEmpty()) {
                            result.add(new NotificationInfo(sbnKey, pkg, appLabel, mTitle, mText, finalTime, n, isOngoing));
                            addedMultiple = true;
                        }
                    }
                }
            } else if (lines != null && lines.length > 0) {
                for (int i = 0; i < lines.length; i++) {
                    if (lines[i] != null && !lines[i].toString().isEmpty()) {
                        result.add(new NotificationInfo(sbnKey, pkg, appLabel, title, lines[i].toString(), sbn.getPostTime() + i, n, isOngoing));
                        addedMultiple = true;
                    }
                }
            }

            if (!addedMultiple && (!title.isEmpty() || !text.isEmpty())) {
                result.add(new NotificationInfo(sbnKey, pkg, appLabel, title, text, sbn.getPostTime(), n, isOngoing));
            }
        } catch (Exception e) {
            Log.e(TAG, "Parse SBN error", e);
        }
        return result;
    }

    private static final java.util.concurrent.ConcurrentHashMap<String, Long> recentlyDismissedKeys =
            new java.util.concurrent.ConcurrentHashMap<>();

    /**
     * True when the system still holds a live listener binding. The static
     * instance alone is not enough: after a day in the background some ROMs
     * unbind the listener without destroying the service, leaving a stale
     * object that silently returns no notifications until the user toggles
     * notification access. The probe is cached so the UI can call this often.
     */
    public static boolean isAlive() {
        NotificationService service = instance;
        if (service == null)
            return false;
        long now = android.os.SystemClock.uptimeMillis();
        if (now - lastAliveCheckMs < 5000L)
            return lastAliveResult;
        boolean alive;
        try {
            // No keys, no content: it only asks whether the binding lives.
            alive = service.getActiveNotifications(new String[0]) != null;
        } catch (Throwable t) {
            alive = false;
        }
        lastAliveResult = alive;
        lastAliveCheckMs = now;
        if (!alive)
            instance = null;
        return alive;
    }

    private static volatile long lastAliveCheckMs = 0L;
    private static volatile boolean lastAliveResult = false;

    /**
     * Directly queries the system for active notifications and converts them to NotificationInfo.
     */
    public List<NotificationInfo> getActiveNotificationsInfo() {
        final int turn;
        synchronized (activeLock) {
            if (activeKnown != null && android.os.SystemClock.uptimeMillis() - activeReadMs < 10_000L)
                return new ArrayList<>(activeKnown);
            turn = activeTurn;
        }
        List<NotificationInfo> result = new ArrayList<>();
        try {
            StatusBarNotification[] active = getActiveNotifications();
            if (active == null) return result;

            long now = System.currentTimeMillis();
            // Prune old bookkeeping entries. Active queries are never filtered
            // by this map: the launcher must always mirror the real phone
            // notification state, even if a key is re-posted quickly.
            recentlyDismissedKeys.entrySet().removeIf(entry -> (now - entry.getValue()) > 5000);

            for (StatusBarNotification sbn : active) {
                if (sbn == null) continue;
                result.addAll(parseSbn(sbn));
            }
        } catch (Exception e) {
            Log.e(TAG, "getActiveNotificationsInfo error", e);
        }
        
        // Sort by post time descending
        result.sort((a, b) -> Long.compare(b.postTime, a.postTime));

        synchronized (activeLock) {
            // Something that changed while reading makes this list old.
            if (turn == activeTurn) {
                activeKnown = new ArrayList<>(result);
                activeReadMs = android.os.SystemClock.uptimeMillis();
            }
        }
        return result;
    }

    // One change on the phone made the strip, the widgets, the side screens
    // and the media window each read every notification from the system, with
    // its pictures, on the UI thread. It is read once now, until the next
    // change (1.29.0).
    private final Object activeLock = new Object();
    private List<NotificationInfo> activeKnown = null;
    private long activeReadMs = 0L;
    private int activeTurn = 0;

    private void forgetActive() {
        synchronized (activeLock) {
            activeKnown = null;
            activeTurn++;
        }
    }

    public boolean dismissNotification(String key, String pkg) {
        if (key == null || key.isEmpty())
            return false;

        // Find the live notification first: ongoing/persistent notifications
        // cannot be removed by a listener, so a swipe must leave them visible.
        StatusBarNotification target = null;
        try {
            StatusBarNotification[] active = getActiveNotifications();
            if (active != null) {
                for (StatusBarNotification sbn : active) {
                    if (sbn != null && key.equals(sbn.getKey())) {
                        target = sbn;
                        break;
                    }
                }
            }
        } catch (Throwable t) {
            Log.e(TAG, "Error querying notification before dismiss: " + key, t);
        }

        if (target != null) {
            Notification notification = target.getNotification();
            if (notification != null
                    && ((notification.flags & Notification.FLAG_ONGOING_EVENT) != 0
                            || (notification.flags & Notification.FLAG_NO_CLEAR) != 0)) {
                // A persistent notification: the system will keep it. Do not
                // pretend it was dismissed, otherwise the card would vanish
                // and only come back after the next refresh.
                return false;
            }
        }

        try {
            cancelNotification(key);
        } catch (Throwable t) {
            Log.e(TAG, "Error cancelling notification by key: " + key, t);
        }
        if (target != null) {
            try {
                cancelNotification(target.getPackageName(), target.getTag(), target.getId());
            } catch (Throwable ignored) {
            }
        }

        try {
            StatusBarNotification[] now = getActiveNotifications();
            if (now != null && pkg != null && !pkg.isEmpty()) {
                // Pass 2: if this was the last child, cancel the group summary
                // as well. On modern Android and Xiaomi HyperOS/MIUI,
                // dismissing child notifications can otherwise leave the app
                // notification lingering in the shade.
                boolean hasOtherChildren = false;
                List<StatusBarNotification> summaries = new ArrayList<>();
                for (StatusBarNotification sbn : now) {
                    if (sbn == null) continue;
                    if (!pkg.equals(sbn.getPackageName())) continue;

                    Notification notif = sbn.getNotification();
                    boolean isSummary = notif != null && (notif.flags & Notification.FLAG_GROUP_SUMMARY) != 0;
                    String sKey = sbn.getKey();
                    boolean isTargetKey = key.equals(sKey);

                    if (isSummary) {
                        summaries.add(sbn);
                    } else if (!isTargetKey) {
                        hasOtherChildren = true;
                    }
                }

                if (!hasOtherChildren) {
                    for (StatusBarNotification sum : summaries) {
                        String sumKey = sum.getKey();
                        if (sumKey != null) {
                            recentlyDismissedKeys.put(sumKey, System.currentTimeMillis());
                            try {
                                cancelNotification(sumKey);
                            } catch (Throwable ignored) {
                            }
                        }
                        try {
                            cancelNotification(sum.getPackageName(), sum.getTag(), sum.getId());
                        } catch (Throwable ignored) {
                        }
                    }
                }
            }
        } catch (Exception e) {
            Log.e(TAG, "Error in dismissNotification: " + key, e);
        }

        // Confirm the system actually removed it. Cancel is asynchronous and
        // some OEM ROMs silently ignore it for protected notifications.
        boolean gone = !isNotificationActive(key);
        for (int attempt = 0; attempt < 8 && !gone; attempt++) {
            try {
                Thread.sleep(80);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
            gone = !isNotificationActive(key);
        }

        forgetActive();
        if (gone) {
            recentlyDismissedKeys.put(key, System.currentTimeMillis());
            synchronized (history) {
                history.removeIf(n -> key.equals(n.sbnKey));
            }
            saveHistory();
        }
        return gone;
    }

    /** Returns true while the system still reports this notification key as active. */
    private boolean isNotificationActive(String key) {
        try {
            StatusBarNotification[] active = getActiveNotifications();
            if (active != null) {
                for (StatusBarNotification sbn : active) {
                    if (sbn != null && key.equals(sbn.getKey()))
                        return true;
                }
            }
        } catch (Throwable t) {
            Log.e(TAG, "Error checking notification state: " + key, t);
        }
        return false;
    }

    private final java.util.concurrent.ConcurrentHashMap<String, String> labels =
            new java.util.concurrent.ConcurrentHashMap<>();

    private String getAppLabel(String pkg) {
        String known = labels.get(pkg);
        if (known != null)
            return known;
        try {
            PackageManager pm = getPackageManager();
            ApplicationInfo ai = pm.getApplicationInfo(pkg, 0);
            String label = pm.getApplicationLabel(ai).toString();
            labels.put(pkg, label);
            return label;
        } catch (Exception e) {
            return pkg;
        }
    }
}
