package com.carbox.joolzcar;

import android.app.Activity;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.view.View;

import java.io.ByteArrayOutputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Self-diagnostics so JoolzCar can be built on and checked without being on the box: crash reports and
 * on-screen screenshots, both sent to a private ntfy.sh topic (same free, no-account approach as Car
 * Launcher's crash reports) and collected from there into the repo's "joolzcar-diag" branch by
 * .github/workflows/joolzcar-diag.yml. Nothing here is a diagnostic hack for one bug hunt (those get
 * removed once the bug is found, as 0.3-0.5's did) — this is meant to stay, the same way Car Launcher's
 * crash/log pipeline stayed.
 *
 * Screenshots are plain View.draw() captures — they show every tab, panel and card correctly, but the
 * live map/navigation surface itself (its own GL-rendered layer) won't show through this; good enough for
 * checking the chrome built on top of it, which is almost everything this pipeline exists to catch.
 */
final class Remote {
    private static final String TOPIC = "joolzcar-dev-f3a9c21b5e7d";
    private static final int MAX_DIM = 1000; // ntfy's free tier caps attachments at a few MB; this keeps PNGs small
    private static final long PERIODIC_MS = 120_000;

    private static final Handler clock = new Handler(Looper.getMainLooper());
    private static Runnable periodic;
    private static long lastShot = 0;
    private static final long MIN_GAP_MS = 4_000; // never spam the topic faster than this, even if hooks fire together

    private Remote() {
    }

    // ---------------- crash reports ----------------

    /** Call once, early in onCreate() — install-twice is harmless (replaces its own previous handler). */
    static void installCrashHandler(Context appCtx) {
        Context app = appCtx.getApplicationContext();
        Thread.UncaughtExceptionHandler prev = Thread.getDefaultUncaughtExceptionHandler();
        if (prev instanceof Handler_) return;
        Thread.setDefaultUncaughtExceptionHandler(new Handler_(app, prev));
    }

    private static final class Handler_ implements Thread.UncaughtExceptionHandler {
        final Context app;
        final Thread.UncaughtExceptionHandler prev;

        Handler_(Context app, Thread.UncaughtExceptionHandler prev) {
            this.app = app;
            this.prev = prev;
        }

        @Override
        public void uncaughtException(Thread t, Throwable e) {
            try {
                reportCrash(app, t.getName(), e);
            } catch (Throwable ignored) {
            }
            if (prev != null) prev.uncaughtException(t, e);
        }
    }

    /** Also usable directly for a caught-but-noteworthy error, not just a true crash. */
    static void reportCrash(Context c, String where, Throwable e) {
        java.io.StringWriter sw = new java.io.StringWriter();
        e.printStackTrace(new java.io.PrintWriter(sw));
        String trace = sw.toString();
        if (trace.length() > 3500) trace = trace.substring(0, 3500) + "\n…";
        Trace.event("CRASH in " + where + ": " + e);
        String body = "Device: " + Build.MANUFACTURER + " " + Build.MODEL + " · Android " + Build.VERSION.RELEASE
                + "\nWhere: " + where + "\n\n" + trace;
        sendText("JoolzCar crash " + About.version(c), body, "warning");
    }

    private static void sendText(String title, String body, String tags) {
        Net.bg(() -> {
            try {
                HttpURLConnection h = (HttpURLConnection) new URL("https://ntfy.sh/" + TOPIC).openConnection();
                h.setRequestMethod("POST");
                h.setDoOutput(true);
                h.setConnectTimeout(10000);
                h.setReadTimeout(15000);
                h.setRequestProperty("Title", title);
                h.setRequestProperty("Tags", tags);
                h.setRequestProperty("Content-Type", "text/plain; charset=utf-8");
                try (OutputStream o = h.getOutputStream()) {
                    o.write(body.getBytes(StandardCharsets.UTF_8));
                }
                h.getResponseCode();
                h.disconnect();
            } catch (Exception ignored) {
                // best-effort — nothing else waits on this
            }
        });
    }

    // ---------------- screenshots ----------------

    /** Captures the given root view right now and sends it. Call after layout has actually settled
     * (post a short delay after opening something new) or the capture can catch a half-built frame. */
    static void screenshot(View root, String label) {
        long now = System.currentTimeMillis();
        if (now - lastShot < MIN_GAP_MS) return;
        lastShot = now;
        int w = root.getWidth(), vh = root.getHeight();
        if (w <= 0 || vh <= 0) return;
        Bitmap full;
        try {
            full = Bitmap.createBitmap(w, vh, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(full);
            root.draw(c);
        } catch (Throwable t) {
            return; // never let a diagnostic capture crash the app it's trying to help debug
        }
        Bitmap scaled = full;
        if (Math.max(w, vh) > MAX_DIM) {
            float scale = MAX_DIM / (float) Math.max(w, vh);
            scaled = Bitmap.createScaledBitmap(full, Math.round(w * scale), Math.round(vh * scale), true);
        }
        final Bitmap toSend = scaled;
        Context app = root.getContext().getApplicationContext();
        Net.bg(() -> {
            try {
                ByteArrayOutputStream png = new ByteArrayOutputStream();
                toSend.compress(Bitmap.CompressFormat.PNG, 100, png);
                byte[] bytes = png.toByteArray();
                String name = label + "-" + new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(new Date()) + ".png";
                HttpURLConnection h = (HttpURLConnection) new URL("https://ntfy.sh/" + TOPIC).openConnection();
                h.setRequestMethod("PUT");
                h.setDoOutput(true);
                h.setConnectTimeout(15000);
                h.setReadTimeout(30000);
                h.setRequestProperty("Filename", name);
                h.setRequestProperty("Title", "Screenshot: " + label);
                h.setRequestProperty("Message", About.version(app) + " · " + bytes.length / 1024 + " KB");
                h.setFixedLengthStreamingMode(bytes.length);
                try (OutputStream o = h.getOutputStream()) {
                    o.write(bytes);
                }
                h.getResponseCode();
                h.disconnect();
            } catch (Exception ignored) {
            }
        });
    }

    /** Every two minutes while the app is on screen — a passive safety net alongside the tab-open hooks,
     * so an idle home-screen regression doesn't need a tab change to be noticed. */
    static void startPeriodicCapture(Activity a, View root) {
        stopPeriodicCapture();
        periodic = () -> {
            if (!a.isFinishing() && !a.isDestroyed()) screenshot(root, "idle");
            clock.postDelayed(periodic, PERIODIC_MS);
        };
        clock.postDelayed(periodic, PERIODIC_MS);
    }

    static void stopPeriodicCapture() {
        if (periodic != null) clock.removeCallbacks(periodic);
        periodic = null;
    }
}
