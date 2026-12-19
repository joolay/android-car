package com.carbox.joolzcar;

import android.app.Activity;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Self-diagnostics so JoolzCar can be built on and checked without being on the box: crash reports,
 * on-screen screenshots, a text dump of what's actually on screen, and a live command channel — all sent
 * to/read from a private ntfy.sh topic (same free, no-account approach as Car Launcher's crash reports),
 * collected into the repo's "joolzcar-diag" branch by .github/workflows/joolzcar-diag.yml. Nothing here is
 * a diagnostic hack for one bug hunt (those get removed once the bug is found, as 0.3-0.5's did) — this is
 * meant to stay, the same way Car Launcher's crash/log pipeline stayed.
 *
 * The command channel is the closest thing to a remote control this setup can offer without a server
 * anywhere Claude and the box can both reach: it's a second ntfy topic, kept open as a live JSON stream
 * (ntfy's own push mechanism, not polling), that JoolzCar reads commands off of and acts on immediately —
 * screenshot now, open a tab, dump what's on screen as text, force a log send, force an update check.
 *
 * Screenshots are plain View.draw() captures — they show every tab, panel and card correctly, but the
 * live map/navigation surface itself (its own GL-rendered layer) won't show through this; good enough for
 * checking the chrome built on top of it, which is almost everything this pipeline exists to catch.
 */
final class Remote {
    private static final String TOPIC = "joolzcar-dev-f3a9c21b5e7d";
    private static final String CMD_TOPIC = TOPIC + "-cmd";
    private static final int MAX_DIM = 1000; // ntfy's free tier caps attachments at a few MB; this keeps PNGs small
    private static final long PERIODIC_MS = 120_000;

    private static final Handler clock = new Handler(Looper.getMainLooper());
    private static Runnable periodic;
    private static long lastShot = 0;
    private static final long MIN_GAP_MS = 4_000; // never spam the topic faster than this, even if hooks fire together
    private static volatile boolean listening;

    private Remote() {
    }

    /** What a received command is run against — kept generic so Remote doesn't need to know MainActivity's
     * internals; MainActivity supplies the actual actions. */
    interface Commands {
        void run(String command);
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

    // ---------------- live command channel ----------------

    /** Opens a long-lived connection to ntfy's own JSON stream (push, not polling) and runs whatever
     * arrives against `sink` on the main thread. Reconnects on its own if the connection drops. Call once
     * from onCreate(); stopCommandListener() on onDestroy(). */
    static void startCommandListener(Activity a, Commands sink) {
        if (listening) return;
        listening = true;
        Net.bg(() -> {
            while (listening) {
                try {
                    HttpURLConnection h = (HttpURLConnection) new URL("https://ntfy.sh/" + CMD_TOPIC + "/json").openConnection();
                    h.setConnectTimeout(15000);
                    h.setReadTimeout(0); // this is a streaming connection — it blocks until a message arrives or it drops
                    try (BufferedReader r = new BufferedReader(new InputStreamReader(h.getInputStream(), StandardCharsets.UTF_8))) {
                        String line;
                        while (listening && (line = r.readLine()) != null) {
                            if (line.isEmpty()) continue;
                            try {
                                org.json.JSONObject o = new org.json.JSONObject(line);
                                if (!"message".equals(o.optString("event"))) continue;
                                String cmd = o.optString("message", "").trim();
                                if (cmd.isEmpty()) continue;
                                Ui.ui.post(() -> {
                                    if (a.isFinishing() || a.isDestroyed()) return;
                                    Trace.event("Remote command: " + cmd);
                                    try {
                                        sink.run(cmd);
                                    } catch (Throwable t) {
                                        reportCrash(a, "command:" + cmd, t);
                                    }
                                });
                            } catch (Exception ignored) {
                                // not a JSON line we understand — ignore and keep reading
                            }
                        }
                    }
                    h.disconnect();
                } catch (Exception ignored) {
                    // dropped/couldn't connect — fall through to the backoff below and try again
                }
                if (listening) {
                    try {
                        Thread.sleep(5000);
                    } catch (InterruptedException ignored) {
                    }
                }
            }
        });
    }

    static void stopCommandListener() {
        listening = false;
    }

    /** For the `logs` command: the rolling event log as a text report, same topic as everything else. */
    static void sendLogs(Context c) {
        sendText("JoolzCar logs " + About.version(c), Trace.recent(), "memo");
    }

    /** For the `dump` command: every TextView under `root` with its text, color and visibility — catches
     * exactly the "it's there but you can't see it" class of bug (wrong color, zero alpha, GONE) that a
     * screenshot alone still needs a human eye to notice. */
    static void sendDump(View root, String label) {
        StringBuilder b = new StringBuilder();
        dumpInto(root, 0, b);
        sendText("JoolzCar dump: " + label, b.length() == 0 ? "(nothing found)" : b.toString(), "mag");
    }

    private static void dumpInto(View v, int depth, StringBuilder b) {
        String indent = "  ".repeat(depth);
        String vis = v.getVisibility() == View.VISIBLE ? "VISIBLE" : v.getVisibility() == View.GONE ? "GONE" : "INVISIBLE";
        if (v instanceof TextView) {
            CharSequence t = ((TextView) v).getText();
            String text = t == null ? "" : t.toString();
            if (text.length() > 60) text = text.substring(0, 60) + "…";
            b.append(indent).append("TextView \"").append(text).append("\" color=#")
                    .append(Integer.toHexString(((TextView) v).getCurrentTextColor()))
                    .append(" alpha=").append(v.getAlpha()).append(" ").append(vis)
                    .append(" ").append(v.getWidth()).append("x").append(v.getHeight()).append('\n');
        } else if (vis.equals("VISIBLE") && (v.getWidth() == 0 || v.getHeight() == 0) && v instanceof ViewGroup && ((ViewGroup) v).getChildCount() > 0) {
            b.append(indent).append(v.getClass().getSimpleName()).append(" ").append(vis).append(" ZERO-SIZE (likely the bug)\n");
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) dumpInto(g.getChildAt(i), depth + 1, b);
        }
    }
}
