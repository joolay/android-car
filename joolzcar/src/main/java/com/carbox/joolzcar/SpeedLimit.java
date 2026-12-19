package com.carbox.joolzcar;

import android.location.Location;
import android.os.SystemClock;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

/**
 * The speed limit of the road you're on, from OpenStreetMap's Overpass API (free, no account) — ported
 * from Car Launcher's SpeedLimit. Looked up while actually driving, at most every 15s or 150m. 0 = unknown
 * (the speed sign just hides). The design notes' over-limit margin (default 5 km/h, Settings later) decides
 * when the red over-limit dial shows instead of the plain sign.
 */
final class SpeedLimit {
    static volatile int kmh; // current limit in km/h, 0 = unknown — read from the UI thread each tick
    private static Location lastAsked;
    private static long lastAt;
    private static boolean busy;

    private SpeedLimit() {
    }

    /** Call on every GPS fix — throttles its own network calls, safe to call often. */
    static void check(Location here, float speedKmh) {
        if (busy || speedKmh < 2f) return;
        long now = SystemClock.elapsedRealtime();
        if (lastAsked != null && now - lastAt < 15000 && lastAsked.distanceTo(here) < 150) return;
        busy = true;
        lastAsked = here;
        lastAt = now;
        double la = here.getLatitude(), lo = here.getLongitude();
        Net.bg(() -> fetch(la, lo));
    }

    private static void fetch(double la, double lo) {
        String q = String.format(Locale.US,
                "[out:json][timeout:8];way(around:20,%.6f,%.6f)[highway][maxspeed];out tags 3;", la, lo);
        String url = "https://overpass-api.de/api/interpreter?data=" + java.net.URLEncoder.encode(q, StandardCharsets.UTF_8);
        int found = 0;
        try {
            HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
            c.setConnectTimeout(8000);
            c.setReadTimeout(8000);
            if (c.getResponseCode() == 200) {
                StringBuilder sb = new StringBuilder();
                try (BufferedReader r = new BufferedReader(new InputStreamReader(c.getInputStream(), StandardCharsets.UTF_8))) {
                    String line;
                    while ((line = r.readLine()) != null) sb.append(line);
                }
                JSONArray els = new JSONObject(sb.toString()).optJSONArray("elements");
                if (els != null) for (int i = 0; i < els.length(); i++) {
                    JSONObject tg = els.getJSONObject(i).optJSONObject("tags");
                    int v = tg == null ? 0 : parse(tg.optString("maxspeed"));
                    if (v > 0) {
                        found = v;
                        break;
                    }
                }
            }
            c.disconnect();
        } catch (Exception ignored) {
            // keep the last known limit on a network hiccup
            busy = false;
            return;
        }
        final int result = found;
        if (result > 0) Ui.ui.post(() -> kmh = result);
        busy = false;
    }

    /** "60", "60 mph", "ZA:urban" … → km/h. */
    static int parse(String s) {
        if (s == null || s.isEmpty()) return 0;
        String l = s.toLowerCase(Locale.ROOT).trim();
        if (l.endsWith("urban") && !l.endsWith("rural")) return l.contains("za") || l.contains("de") || l.contains("fr") ? 60 : 50;
        if (l.endsWith("rural")) return l.contains("za") ? 100 : 80;
        if (l.endsWith("motorway")) return 120;
        try {
            String n = l.replaceAll("[^0-9.]", "");
            if (n.isEmpty()) return 0;
            float v = Float.parseFloat(n);
            return Math.round(l.contains("mph") ? v * 1.609f : v);
        } catch (Exception e) {
            return 0;
        }
    }

    /** How far over the limit counts as speeding (km/h) — a fixed 5 km/h margin for now (Settings later). */
    static int margin() {
        return (int) Prefs.lng("speed_margin", 5);
    }

    static boolean over(float speedKmh) {
        return kmh > 0 && speedKmh > kmh + margin();
    }
}
