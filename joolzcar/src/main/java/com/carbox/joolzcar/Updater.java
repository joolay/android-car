package com.carbox.joolzcar;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageInstaller;
import android.widget.EditText;

import java.io.File;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/**
 * Updates JoolzCar from its own GitHub releases, tagged jc-v<ver>-alpha with asset JoolzCar.apk — never the
 * plain v<ver>-alpha tags Car Launcher uses from the same repo, so the two apps can never be mistaken for
 * updates of each other (see the project notes: this was flagged before JoolzCar's first release).
 */
final class Updater {
    private static final String REPO = "joolay/android-car", TAG_PREFIX = "jc-v", ASSET = "JoolzCar.apk";
    static final String KEY = "upd_key", AUTO = "upd_auto";
    private static final String ACTION = "com.carbox.joolzcar.INSTALL_RESULT";
    private static boolean busy, receiver;
    private static String status = "";

    private Updater() {
    }

    static void start(Context c) {
        final Context app = c.getApplicationContext();
        Ui.ui.postDelayed(new Runnable() {
            @Override
            public void run() {
                if (Prefs.flag(AUTO, true)) check(app, false);
                Ui.ui.postDelayed(this, 6 * 3600 * 1000L);
            }
        }, 20000);
    }

    private static int[] ver(String tag) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile(java.util.regex.Pattern.quote(TAG_PREFIX) + "(\\d+)\\.(\\d+)").matcher(tag == null ? "" : tag);
        return m.find() ? new int[]{Integer.parseInt(m.group(1)), Integer.parseInt(m.group(2))} : null;
    }

    private static int[] verName(String name) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(\\d+)\\.(\\d+)").matcher(name == null ? "" : name);
        return m.find() ? new int[]{Integer.parseInt(m.group(1)), Integer.parseInt(m.group(2))} : new int[]{0, 0};
    }

    private static boolean newer(int[] a, int[] b) {
        return a[0] != b[0] ? a[0] > b[0] : a[1] > b[1];
    }

    private static HttpURLConnection open(String url, String key, String accept) throws Exception {
        HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
        h.setInstanceFollowRedirects(false);
        h.setConnectTimeout(20000);
        h.setReadTimeout(60000);
        if (key != null && !key.isEmpty()) h.setRequestProperty("Authorization", "Bearer " + key);
        h.setRequestProperty("Accept", accept);
        h.setRequestProperty("X-GitHub-Api-Version", "2022-11-28");
        return h;
    }

    static void check(Context c, boolean byHand) {
        final Context app = c.getApplicationContext();
        String key = Prefs.str(KEY, "").trim();
        if (key.isEmpty()) {
            say(app, "Updates need a GitHub key: Settings → Diagnostics → GitHub key", byHand);
            return;
        }
        if (busy) return;
        busy = true;
        Net.bg(() -> {
            try {
                status = "Checking…";
                // Only JoolzCar's own tags: scan a page of releases rather than assume the newest release is ours
                // (Car Launcher releases from this same repo too).
                HttpURLConnection h = open("https://api.github.com/repos/" + REPO + "/releases?per_page=20", key, "application/vnd.github+json");
                int code = h.getResponseCode();
                if (code == 401 || code == 403 || code == 404) {
                    status = "The GitHub key doesn't work (" + code + ")";
                    say(app, status, byHand);
                    return;
                }
                org.json.JSONArray a = new org.json.JSONArray(read(h.getInputStream()));
                org.json.JSONObject best = null;
                int[] bestVer = null;
                for (int i = 0; i < a.length(); i++) {
                    org.json.JSONObject r = a.getJSONObject(i);
                    int[] v = ver(r.optString("tag_name"));
                    if (v != null && (bestVer == null || newer(v, bestVer))) {
                        best = r;
                        bestVer = v;
                    }
                }
                if (best == null) {
                    status = "No JoolzCar releases yet";
                    say(app, status, byHand);
                    return;
                }
                String tag = best.optString("tag_name");
                int[] mine = verName(About.version(app));
                Prefs.put("upd_checked", System.currentTimeMillis());
                if (!newer(bestVer, mine)) {
                    status = "Up to date (" + About.version(app) + ")";
                    say(app, status, byHand);
                    return;
                }
                org.json.JSONArray assets = best.optJSONArray("assets");
                long id = -1;
                if (assets != null) for (int i = 0; i < assets.length(); i++) {
                    org.json.JSONObject as = assets.getJSONObject(i);
                    if (ASSET.equals(as.optString("name"))) id = as.optLong("id");
                }
                if (id < 0) {
                    status = tag + " has no " + ASSET;
                    say(app, status, byHand);
                    return;
                }
                status = "Downloading " + tag + "…";
                say(app, status, byHand);
                File apk = new File(app.getCacheDir(), "update.apk");
                HttpURLConnection d = open("https://api.github.com/repos/" + REPO + "/releases/assets/" + id, key, "application/octet-stream");
                int dc = d.getResponseCode();
                if (dc / 100 == 3) {
                    String loc = d.getHeaderField("Location");
                    d.disconnect();
                    d = open(loc, null, "application/octet-stream");
                    dc = d.getResponseCode();
                }
                if (dc != 200) {
                    status = "Download failed (" + dc + ")";
                    say(app, status, byHand);
                    return;
                }
                try (InputStream in = d.getInputStream(); OutputStream out = new java.io.FileOutputStream(apk)) {
                    byte[] buf = new byte[65536];
                    for (int n; (n = in.read(buf)) > 0; ) out.write(buf, 0, n);
                }
                status = tag + " downloaded · tap Install";
                Trace.event("Update " + tag + " downloaded");
                final String t = tag;
                Ui.ui.post(() -> ask(app, apk, t, byHand));
            } catch (Exception e) {
                status = "Couldn't check: no connection?";
                say(app, status, byHand);
            } finally {
                busy = false;
            }
        });
    }

    private static String read(InputStream in) throws Exception {
        java.io.ByteArrayOutputStream b = new java.io.ByteArrayOutputStream();
        byte[] buf = new byte[16384];
        for (int n; (n = in.read(buf)) > 0; ) b.write(buf, 0, n);
        return b.toString("UTF-8");
    }

    private static void say(Context c, String s, boolean show) {
        if (show) Ui.ui.post(() -> android.widget.Toast.makeText(c, s, android.widget.Toast.LENGTH_LONG).show());
    }

    private static void ask(Context c, File apk, String tag, boolean byHand) {
        Panels.show(() -> {
            Context x = Panels.ctx();
            android.widget.LinearLayout b = Ui.col(x);
            b.addView(Ui.text(x, "JoolzCar " + tag.replace(TAG_PREFIX, "").replace("-alpha", "") + " is ready. Install it now?", 16, Ui.text(x), true));
            b.addView(Ui.text(x, "Android will ask you to confirm; JoolzCar restarts as the new version.", 13, Ui.sub(x), false), Ui.top(x, 8));
            android.widget.LinearLayout btns = Ui.row(x);
            btns.addView(Ui.button(x, "Install now", true, () -> {
                Panels.close();
                install(c, apk, tag);
            }));
            btns.addView(Ui.gap(x, 10, 1));
            btns.addView(Ui.button(x, "Later", false, Panels::close));
            b.addView(btns, Ui.top(x, 16));
            return Panels.panel("Update available", b, 480, 0);
        });
    }

    static void install(Context c, File apk, String tag) {
        if (!c.getPackageManager().canRequestPackageInstalls()) {
            status = tag + " is ready: allow JoolzCar to install apps, then tap Install";
            android.widget.Toast.makeText(c, "Allow JoolzCar to install its update", android.widget.Toast.LENGTH_LONG).show();
            try {
                c.startActivity(new Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        android.net.Uri.parse("package:" + c.getPackageName())).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            } catch (Exception ignored) {
            }
            return;
        }
        try {
            listen(c);
            PackageInstaller pi = c.getPackageManager().getPackageInstaller();
            PackageInstaller.SessionParams p = new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
            p.setAppPackageName(c.getPackageName());
            int id = pi.createSession(p);
            try (PackageInstaller.Session s = pi.openSession(id)) {
                try (OutputStream o = s.openWrite("update.apk", 0, apk.length()); InputStream in = new java.io.FileInputStream(apk)) {
                    byte[] buf = new byte[65536];
                    for (int n; (n = in.read(buf)) > 0; ) o.write(buf, 0, n);
                    s.fsync(o);
                }
                Intent done = new Intent(ACTION).setPackage(c.getPackageName());
                android.app.PendingIntent pend = android.app.PendingIntent.getBroadcast(c, id, done,
                        android.app.PendingIntent.FLAG_UPDATE_CURRENT | android.app.PendingIntent.FLAG_MUTABLE);
                s.commit(pend.getIntentSender());
            }
            status = "Installing " + tag + "…";
            Trace.event("Installing update " + tag);
        } catch (Exception e) {
            status = "Couldn't install " + tag + ": " + e.getMessage();
        }
    }

    private static void listen(Context c) {
        if (receiver) return;
        receiver = true;
        BroadcastReceiver r = new BroadcastReceiver() {
            @Override
            public void onReceive(Context x, Intent in) {
                int st = in.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
                if (st == PackageInstaller.STATUS_PENDING_USER_ACTION) {
                    Intent confirm = in.getParcelableExtra(Intent.EXTRA_INTENT);
                    if (confirm != null) x.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                } else if (st != PackageInstaller.STATUS_SUCCESS) {
                    status = "Update not installed: " + in.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE);
                    Trace.event(status);
                }
            }
        };
        IntentFilter f = new IntentFilter(ACTION);
        if (android.os.Build.VERSION.SDK_INT >= 33) c.registerReceiver(r, f, Context.RECEIVER_NOT_EXPORTED);
        else c.registerReceiver(r, f);
    }

    /** GitHub key field + auto-check toggle, for Settings → Diagnostics. */
    static android.view.View settingsContent(Context c) {
        android.widget.LinearLayout b = Ui.col(c);
        b.addView(Ui.text(c, "Updates", 15, Ui.text(c), true));
        b.addView(Ui.text(c, "JoolzCar updates itself from your GitHub releases. The repo is private, so it needs a read-only GitHub key "
                + "(github.com → Settings → Developer settings → Fine-grained tokens, Contents: Read-only).", 12, Ui.sub(c), false), Ui.top(c, 4));
        EditText key = new EditText(c);
        key.setText(Prefs.str(KEY, ""));
        key.setHint("GitHub key (github_pat_…)");
        key.setTextColor(Ui.text(c));
        key.setHintTextColor(Ui.sub(c));
        key.addTextChangedListener(new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int d) {
            }

            public void onTextChanged(CharSequence s, int a, int b, int d) {
            }

            public void afterTextChanged(android.text.Editable s) {
                Prefs.put(KEY, s.toString().trim());
            }
        });
        b.addView(key, Ui.top(c, 8));
        android.widget.LinearLayout row = Ui.row(c);
        row.setGravity(android.view.Gravity.CENTER_VERTICAL);
        row.addView(Ui.text(c, "Check automatically", 13, Ui.text(c), false), new android.widget.LinearLayout.LayoutParams(0, Ui.WRAP, 1));
        android.widget.Switch sw = new android.widget.Switch(c);
        sw.setChecked(Prefs.flag(AUTO, true));
        sw.setOnCheckedChangeListener((v, on) -> Prefs.put(AUTO, on));
        row.addView(sw);
        b.addView(row, Ui.top(c, 8));
        long at = Prefs.lng("upd_checked", 0);
        String st = !status.isEmpty() ? status : at > 0 ? "Last checked a while ago" : "Not checked yet";
        b.addView(Ui.text(c, "This version: " + About.version(c) + " · " + st, 12, Ui.sub(c), false), Ui.top(c, 8));
        b.addView(Ui.button(c, "Check now", true, () -> check(c, true)), Ui.top(c, 8));
        return b;
    }
}
