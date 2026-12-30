package io.github.spaghettotech.polpo;

/**
 * Model class representing a captured notification.
 * {@code sbnKey} is the unique stable key provided by {@link android.service.notification.StatusBarNotification#getKey()}.
 */
public class NotificationInfo {
    public final String sbnKey;      // unique key from StatusBarNotification.getKey()
    public final String appPackage;
    public final String appLabel;
    public final String title;
    public final String text;
    public final long postTime;
    public final android.app.Notification notification;
    public final boolean isOngoing;

    public NotificationInfo(String sbnKey, String appPackage, String appLabel,
                            String title, String text, long postTime,
                            android.app.Notification notification, boolean isOngoing) {
        this.sbnKey = sbnKey;
        this.appPackage = appPackage;
        this.appLabel = appLabel;
        this.title = title;
        this.text = text;
        this.postTime = postTime;
        this.notification = notification;
        this.isOngoing = isOngoing;
    }

    /** Constructor for historical items loaded from storage (no active Notification object) */
    public NotificationInfo(String sbnKey, String appPackage, String appLabel,
                            String title, String text, long postTime, boolean isOngoing) {
        this(sbnKey, appPackage, appLabel, title, text, postTime, null, isOngoing);
    }

    public org.json.JSONObject toJson() throws org.json.JSONException {
        org.json.JSONObject json = new org.json.JSONObject();
        json.put("key", sbnKey);
        json.put("pkg", appPackage);
        json.put("label", appLabel);
        json.put("title", title);
        json.put("text", text);
        json.put("time", postTime);
        json.put("ongoing", isOngoing);
        return json;
    }

    public static NotificationInfo fromJson(org.json.JSONObject json) throws org.json.JSONException {
        return new NotificationInfo(
            json.getString("key"),
            json.getString("pkg"),
            json.getString("label"),
            json.getString("title"),
            json.getString("text"),
            json.getLong("time"),
            json.getBoolean("ongoing")
        );
    }

    /** Returns true if this is a messaging/chat app notification */
    public boolean isMessaging() {
        if (appPackage == null) return false;
        return appPackage.contains("whatsapp")
                || appPackage.contains("instagram")
                || appPackage.contains("telegram")
                || appPackage.contains("messenger")
                || appPackage.contains("mms")
                || appPackage.contains("sms")
                || appPackage.contains("messag")
                || appPackage.contains("signal")
                || appPackage.contains("viber");
    }

    /** Returns true if this is a music/media playback notification */
    public boolean isMusic() {
        if (notification == null || notification.extras == null) return false;
        String template = notification.extras.getString(android.app.Notification.EXTRA_TEMPLATE);
        if (template != null && template.contains("MediaStyle")) return true;
        return notification.extras.containsKey(android.app.Notification.EXTRA_MEDIA_SESSION);
    }
}
