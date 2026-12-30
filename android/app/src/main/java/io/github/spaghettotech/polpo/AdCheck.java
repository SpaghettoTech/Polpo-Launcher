package io.github.spaghettotech.polpo;

import android.net.Uri;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Asks AdGuard whether a host only serves ads. A page never waits long for
 * the answer: what comes too late counts from the next request on.
 */
final class AdCheck {
    private static final long WAIT_MS = 600;

    private final Map<String, Boolean> known = new ConcurrentHashMap<>();
    private final Map<String, Future<?>> asked = new ConcurrentHashMap<>();
    private volatile long offUntil = 0L;
    // Few threads: each keeps its connection, and a kept one answers at once.
    private final ExecutorService lookups = Executors.newFixedThreadPool(4, r -> {
        Thread t = new Thread(r, "ad-check");
        t.setDaemon(true);
        return t;
    });

    void close() {
        lookups.shutdown();
    }

    /** Starts the question without waiting, which also opens the connection. */
    void ask(String host, boolean family) {
        if (host != null && !known.containsKey(host) && System.currentTimeMillis() >= offUntil)
            question(host, family);
    }

    boolean blocked(String host, boolean family) {
        Boolean b = known.get(host);
        if (b != null)
            return b;
        if (System.currentTimeMillis() < offUntil)
            return false;
        Future<?> f = question(host, family);
        if (f == null)
            return false;
        try {
            f.get(WAIT_MS, TimeUnit.MILLISECONDS);
        } catch (TimeoutException late) {
            return false;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (Exception ignored) {
        }
        return Boolean.TRUE.equals(known.get(host));
    }

    private Future<?> question(String host, boolean family) {
        try {
            return asked.computeIfAbsent(host, h -> lookups.submit(() -> {
                try {
                    known.put(h, lookup(h, family));
                } catch (Exception e) {
                    // Not reachable: pages should not wait for it again soon.
                    offUntil = System.currentTimeMillis() + 30_000L;
                } finally {
                    asked.remove(h);
                }
            }));
        } catch (java.util.concurrent.RejectedExecutionException closed) {
            return null;
        }
    }

    private static boolean lookup(String host, boolean family) throws Exception {
        URL url = new URL((family ? "https://dns-family.adguard.com" : "https://dns.adguard.com")
                + "/resolve?name=" + Uri.encode(host) + "&type=A");
        HttpURLConnection c = (HttpURLConnection) url.openConnection();
        c.setConnectTimeout(3000);
        c.setReadTimeout(3000);
        c.setRequestProperty("Accept", "application/dns-json");
        if (c.getResponseCode() != 200)
            throw new java.io.IOException("answer " + c.getResponseCode());
        // Read to the end and not disconnected, so the connection is reused.
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (InputStream in = c.getInputStream()) {
            byte[] b = new byte[4096];
            for (int n; (n = in.read(b)) != -1;)
                out.write(b, 0, n);
        }
        JSONObject json = new JSONObject(out.toString("UTF-8"));
        if (json.optInt("Status") == 3)
            return true;
        JSONArray answers = json.optJSONArray("Answer");
        for (int i = 0; answers != null && i < answers.length(); i++) {
            String data = answers.getJSONObject(i).optString("data", "");
            if (data.equals("0.0.0.0") || data.equals("::") || data.startsWith("94.140.14.")
                    || data.startsWith("94.140.15."))
                return true;
        }
        return false;
    }
}
