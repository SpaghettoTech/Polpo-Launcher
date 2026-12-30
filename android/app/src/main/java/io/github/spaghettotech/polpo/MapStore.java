package io.github.spaghettotech.polpo;

import android.net.Uri;
import android.webkit.WebResourceResponse;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Keeps the parts of the map that are the same everywhere (library, style,
 * icons, letters) on the phone. The web cache is shared by all pages and is
 * emptied whenever the browser closes, so the map used to download all of it
 * again. The tiles, which say where one has looked, are not kept.
 */
final class MapStore {
    static final String LIBRARY = "https://unpkg.com/maplibre-gl@4.7.1/dist/maplibre-gl.js";
    static final String LIBRARY_CSS = "https://unpkg.com/maplibre-gl@4.7.1/dist/maplibre-gl.css";
    private static final String LIBRARY_SHA = "be9633c4d870e26fb37f1cfe5c5a77181667114003ea16207ac7850d8da8add1";
    private static final String LIBRARY_CSS_SHA = "576b085fdd9487a65a19215328c1e086c07ce5bf6da09b666b3806d3d008dae9";
    private static final String MAPS = "https://tiles.openfreemap.org/";
    private static final long DAY = 24L * 3600_000L;

    private final File dir;
    private final Map<String, Object> locks = new HashMap<>();
    private final ExecutorService fetcher = Executors.newFixedThreadPool(2, r -> {
        Thread t = new Thread(r, "map-store");
        t.setDaemon(true);
        t.setPriority(Thread.MIN_PRIORITY + 1);
        return t;
    });

    MapStore(File dir) {
        this.dir = dir;
    }

    static String styleUrl(boolean dark) {
        return MAPS + "styles/" + (dark ? "dark" : "liberty");
    }

    /** Fetches what every map needs, so that the first one does not wait for it. */
    void prepare(boolean dark) {
        for (String url : new String[] { LIBRARY, LIBRARY_CSS, styleUrl(dark) })
            if (!file(url).exists())
                fetcher.execute(() -> load(url));
    }

    void close() {
        fetcher.shutdown();
    }

    /** The answer for the page, or null when it should ask the network itself. */
    WebResourceResponse answer(Uri uri, String method) {
        String url = uri.toString();
        if (!"GET".equalsIgnoreCase(method) || !kept(url))
            return null;
        byte[] data = load(url);
        if (data == null)
            return null;
        Map<String, String> headers = new HashMap<>();
        headers.put("Access-Control-Allow-Origin", "*");
        headers.put("Cache-Control", "no-store");
        String type = type(url);
        return new WebResourceResponse(type, type.startsWith("text") || type.endsWith("json") ? "UTF-8" : null,
                200, "OK", headers, new ByteArrayInputStream(data));
    }

    private static boolean kept(String url) {
        return url.equals(LIBRARY) || url.equals(LIBRARY_CSS) || url.equals(MAPS + "planet")
                || url.startsWith(MAPS + "styles/") || url.startsWith(MAPS + "sprites/")
                || url.startsWith(MAPS + "fonts/");
    }

    private static String type(String url) {
        if (url.endsWith(".js"))
            return "text/javascript";
        if (url.endsWith(".css"))
            return "text/css";
        if (url.endsWith(".png"))
            return "image/png";
        return url.endsWith(".pbf") ? "application/x-protobuf" : "application/json";
    }

    private File file(String url) {
        return new File(dir, url.substring("https://".length()).replaceAll("[^A-Za-z0-9.@-]", "_"));
    }

    private byte[] load(String url) {
        Object lock;
        synchronized (locks) {
            lock = locks.computeIfAbsent(url, k -> new Object());
        }
        // The page and prepare() may ask for the same part together.
        synchronized (lock) {
            File f = file(url);
            byte[] old = null;
            try {
                if (f.exists())
                    old = Files.readAllBytes(f.toPath());
            } catch (IOException ignored) {
            }
            long age = System.currentTimeMillis() - f.lastModified();
            if (old != null && url.startsWith(MAPS)) {
                // The planet file names the tiles of the week: never an old one.
                boolean planet = url.endsWith("/planet");
                if (age < 0 || age > (planet ? DAY : 14 * DAY)) {
                    if (!planet) {
                        f.setLastModified(System.currentTimeMillis()); // one refresh is enough
                        try {
                            fetcher.execute(() -> fetch(url));
                        } catch (java.util.concurrent.RejectedExecutionException ignored) {
                        }
                        return old;
                    }
                    byte[] now = fetch(url);
                    return now != null ? now : old;
                }
            }
            return old != null ? old : fetch(url);
        }
    }

    private byte[] fetch(String url) {
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(url).openConnection();
            c.setConnectTimeout(8000);
            c.setReadTimeout(12000);
            if (c.getResponseCode() != 200)
                return null;
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            try (InputStream in = c.getInputStream()) {
                byte[] b = new byte[16384];
                for (int n; (n = in.read(b)) != -1;)
                    out.write(b, 0, n);
            }
            byte[] data = out.toByteArray();
            String sha = url.equals(LIBRARY) ? LIBRARY_SHA : url.equals(LIBRARY_CSS) ? LIBRARY_CSS_SHA : null;
            if (data.length == 0 || sha != null && !sha.equals(sha256(data)))
                return null;
            save(file(url), data);
            return data;
        } catch (Exception e) {
            return null;
        }
    }

    private void save(File f, byte[] data) {
        File part = null;
        try {
            dir.mkdirs();
            part = File.createTempFile("part", null, dir);
            try (FileOutputStream out = new FileOutputStream(part)) {
                out.write(data);
            }
            if (part.renameTo(f))
                part = null;
        } catch (IOException ignored) {
            // It is only fetched again next time.
        } finally {
            if (part != null)
                part.delete();
        }
    }

    private static String sha256(byte[] data) throws Exception {
        StringBuilder s = new StringBuilder();
        for (byte b : MessageDigest.getInstance("SHA-256").digest(data))
            s.append(String.format("%02x", b));
        return s.toString();
    }
}
