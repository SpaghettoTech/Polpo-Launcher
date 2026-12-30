package io.github.spaghettotech.polpo;

import android.content.Context;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/**
 * All the settings in one zip file: preferences, notes, saved themes, wallpaper
 * and pictures. Restoring unpacks beside the live files; the change happens at
 * the next start of the process, before anything has read the settings, so the
 * running launcher cannot write its old values over them.
 */
final class SettingsBackup {

    static final String MIME = "application/zip";

    private static final String FORMAT = "polpo-backup";
    private static final String INFO = "backup.json", PREFS = "prefs/", FILES = "files/", LOCAL = "local/";
    private static final String PENDING = "restore_pending";
    private static final long MAX_BYTES = 2L << 30;

    private SettingsBackup() {
    }

    // ─── Save ────────────────────────────────────────────────────────────────

    static void write(Context c, OutputStream target) throws Exception {
        try (ZipOutputStream zip = new ZipOutputStream(target)) {
            JSONObject info = new JSONObject();
            info.put("format", FORMAT).put("version", 1).put("package", c.getPackageName())
                    .put("data", c.getDataDir().getPath());
            zip.putNextEntry(new ZipEntry(INFO));
            zip.write(info.toString().getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
            addAll(zip, PREFS, prefsDir(c));
            addAll(zip, FILES, c.getFilesDir());
            addAll(zip, LOCAL, c.getNoBackupFilesDir());
        }
    }

    private static void addAll(ZipOutputStream zip, String place, File dir) throws IOException {
        File[] list = dir.listFiles();
        if (list == null)
            return;
        for (File f : list) {
            if (!f.isFile() || !wanted(place, f.getName()))
                continue;
            zip.putNextEntry(new ZipEntry(place + f.getName()));
            try (InputStream in = new FileInputStream(f)) {
                copy(in, zip, Long.MAX_VALUE);
            }
            zip.closeEntry();
        }
    }

    /** The launcher's own files only; past notifications stay on the phone. */
    private static boolean wanted(String place, String name) {
        if (name.startsWith("notification_history"))
            return false;
        if (PREFS.equals(place))
            return name.equals("polpo_prefs.xml") || name.equals("last_track.xml");
        return !name.startsWith("asked_") && !name.startsWith("profile") && !name.startsWith("androidx.")
                && !name.startsWith("com.google") && !name.endsWith(".tmp") && !name.endsWith(".part");
    }

    // ─── Restore ─────────────────────────────────────────────────────────────

    /** Unpacks a backup for the next start. Throws when the file is not one. */
    static void prepare(Context c, InputStream source) throws Exception {
        File part = new File(c.getNoBackupFilesDir(), PENDING + ".part"), ready = pending(c);
        delete(part);
        delete(ready);
        try {
            unpack(c, source, part);
            if (!part.renameTo(ready))
                throw new IOException("rename");
        } finally {
            delete(part);
        }
    }

    private static void unpack(Context c, InputStream source, File part) throws Exception {
        String oldPackage = null, oldData = null;
        boolean settings = false;
        long left = MAX_BYTES;
        try (ZipInputStream zip = new ZipInputStream(source)) {
            for (ZipEntry e; (e = zip.getNextEntry()) != null;) {
                String path = e.getName();
                if (oldPackage == null) { // the description is always first
                    JSONObject info = INFO.equals(path) ? new JSONObject(text(zip)) : new JSONObject();
                    if (!FORMAT.equals(info.optString("format")) || info.optInt("version") != 1)
                        throw new IOException("not a backup");
                    oldPackage = info.getString("package");
                    oldData = info.getString("data");
                    continue;
                }
                String place = path.startsWith(PREFS) ? PREFS : path.startsWith(FILES) ? FILES
                        : path.startsWith(LOCAL) ? LOCAL : null;
                String name = place == null ? "" : path.substring(place.length());
                if (name.isEmpty() || name.startsWith(".") || name.indexOf('/') >= 0 || name.indexOf('\\') >= 0
                        || !wanted(place, name))
                    continue;
                File dir = new File(part, place), to = new File(dir, name);
                if (!dir.isDirectory() && !dir.mkdirs())
                    throw new IOException("folder");
                try (OutputStream out = new FileOutputStream(to)) {
                    if (PREFS.equals(place)) {
                        out.write(moved(text(zip), oldPackage, oldData, c).getBytes(StandardCharsets.UTF_8));
                        settings |= name.equals("polpo_prefs.xml");
                    } else {
                        left -= copy(zip, out, left);
                    }
                }
            }
        }
        if (!settings)
            throw new IOException("no settings inside");
    }

    /** The same settings for this copy of the app: its folders, its permissions still to be asked. */
    private static String moved(String xml, String oldPackage, String oldData, Context c) {
        String data = c.getDataDir().getPath();
        return xml.replace(oldData + "/", data + "/")
                .replace("/data/data/" + oldPackage + "/", data + "/")
                .replaceAll("(?<![A-Za-z0-9_.])" + java.util.regex.Pattern.quote(oldPackage) + "(?![A-Za-z0-9_])",
                        c.getPackageName())
                .replaceAll("\\s*<(?:boolean|long|int) name=\"(?:perm_watch_[^\"]*|floating_overlay_a11y_prompted)\""
                        + "[^>]*/>", "");
    }

    /** At the start of the process: puts a prepared backup in place. */
    static void finish(Context c) {
        File ready = pending(c);
        if (!ready.isDirectory())
            return;
        File prefs = prefsDir(c);
        prefs.mkdirs();
        moveAll(new File(ready, FILES), c.getFilesDir());
        moveAll(new File(ready, LOCAL), c.getNoBackupFilesDir());
        moveAll(new File(ready, PREFS), prefs);
        delete(ready);
    }

    private static void moveAll(File from, File to) {
        File[] list = from.listFiles();
        if (list == null)
            return;
        for (File f : list) {
            new File(to, f.getName() + ".bak").delete(); // else Android would prefer it to the new file
            f.renameTo(new File(to, f.getName()));
        }
    }

    private static File pending(Context c) {
        return new File(c.getNoBackupFilesDir(), PENDING);
    }

    private static File prefsDir(Context c) {
        return new File(c.getDataDir(), "shared_prefs");
    }

    private static String text(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        copy(in, out, 32L << 20);
        return new String(out.toByteArray(), StandardCharsets.UTF_8);
    }

    private static long copy(InputStream in, OutputStream out, long max) throws IOException {
        byte[] buffer = new byte[64 * 1024];
        long total = 0;
        for (int n; (n = in.read(buffer)) > 0;) {
            total += n;
            if (total > max)
                throw new IOException("too large");
            out.write(buffer, 0, n);
        }
        return total;
    }

    private static void delete(File f) {
        File[] list = f.listFiles();
        if (list != null)
            for (File x : list)
                delete(x);
        f.delete();
    }
}
