package io.github.spaghettotech.polpo;

/**
 * Model class representing an installed application.
 */
public class AppInfo {
    public final String label;
    /**
     * Pre-computed lower-case label. Command search and the floating app list
     * run on every keystroke, so lower-casing hundreds of labels there was
     * allocating a new string per app per character typed.
     */
    public final String lowerLabel;
    public final String packageName;
    public final long installTime;

    public AppInfo(String label, String packageName, long installTime) {
        this.label = label != null ? label : "";
        this.lowerLabel = this.label.toLowerCase(java.util.Locale.ROOT);
        this.packageName = packageName;
        this.installTime = installTime;
    }

    @Override
    public String toString() {
        return label;
    }

    public boolean isMessaging() {
        if (packageName == null) return false;
        String lower = packageName.toLowerCase(java.util.Locale.ROOT);
        return lower.contains("whatsapp")
                || lower.contains("instagram")
                || lower.contains("telegram")
                || lower.contains("messenger")
                || lower.contains("mms")
                || lower.contains("sms")
                || lower.contains("messag")
                || lower.contains("signal")
                || lower.contains("viber");
    }

    public boolean isMaps() {
        if (packageName == null) return false;
        String lower = packageName.toLowerCase(java.util.Locale.ROOT);
        return lower.contains("maps")
                || lower.contains("waze")
                || lower.contains("navigation");
    }
}
