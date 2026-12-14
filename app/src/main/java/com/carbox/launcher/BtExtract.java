package com.carbox.launcher;

import android.content.Context;
import android.content.pm.ActivityInfo;
import android.content.pm.ApplicationInfo;
import android.content.pm.ComponentInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

/**
 * TEMPORARY, one time: sends the code of the box's own phone app (BT Phone, com.carsyso.*) the same
 * way as the logs (ntfy.sh, collected into the "crashes" branch under logs/), to work out how it
 * drives the second Bluetooth chip. Only the manifest, code and native libraries go, not the pictures.
 */
final class BtExtract {
    private static final String DONE = "btx_sent", SENT = "btx_parts"; // SENT: parts already uploaded
    private static final int PART = 2000000, MAX_PARTS = 40; // ntfy.sh: 2 MB a file, 20 MB held at a time
    private static int tries;

    private BtExtract() {
    }

    static void start(Context c) {
        if (Prefs.flag(DONE, false)) return;
        final Context app = c.getApplicationContext();
        Ui.ui.postDelayed(() -> run(app), 45000);
    }

    private static void run(Context app) {
        Net.bg(() -> {
            try {
                Progress.show(app, "Preparing BT Phone app", -1);
                send(app);
                Progress.hide();
                Prefs.put(DONE, true);
                Trace.event(app, "BT Phone app sent");
                Ui.ui.post(() -> android.widget.Toast.makeText(app, "BT Phone app sent", android.widget.Toast.LENGTH_LONG).show());
            } catch (Exception e) { // no internet yet: again in a minute, and at the next start
                Trace.event(app, "BT Phone app not sent: " + e);
                Progress.hide();
                if (tries < 9) Ui.ui.post(() -> android.widget.Toast.makeText(app, "BT Phone app: stopped, carrying on in a minute",
                        android.widget.Toast.LENGTH_LONG).show());
                if (++tries < 10) Ui.ui.postDelayed(() -> run(app), 60000);
            }
        });
    }

    private static void send(Context app) throws Exception {
        // kept until every part is away, so a later try carries on with the same bytes
        File zip = new File(app.getFilesDir(), "btphone.zip");
        if (!zip.exists()) {
            pack(app, zip);
            Prefs.put(SENT, 0);
        }
        int parts = (int) Math.min(MAX_PARTS, (zip.length() + PART - 1) / PART);
        long total = Math.min(zip.length(), (long) parts * PART);
        try (java.io.RandomAccessFile in = new java.io.RandomAccessFile(zip, "r")) {
            byte[] buf = new byte[65536];
            for (int i = Prefs.num(SENT, 0); i < parts; i++) {
                long from = (long) i * PART;
                int size = (int) Math.min(PART, total - from);
                in.seek(from);
                Progress.show(app, "Sending BT Phone app, part " + (i + 1) + " of " + parts, (int) (from * 100 / total));
                java.net.HttpURLConnection h = (java.net.HttpURLConnection) new java.net.URL("https://ntfy.sh/" + About.TOPIC).openConnection();
                h.setRequestMethod("PUT");
                h.setDoOutput(true);
                h.setConnectTimeout(20000);
                h.setReadTimeout(180000);
                h.setRequestProperty("Filename", "btphone-part" + (i + 1) + "of" + parts + ".bin");
                h.setRequestProperty("Title", "BT Phone app");
                h.setFixedLengthStreamingMode(size);
                try (OutputStream o = h.getOutputStream()) {
                    for (int n, todo = size; todo > 0 && (n = in.read(buf, 0, Math.min(buf.length, todo))) > 0; todo -= n)
                        o.write(buf, 0, n);
                }
                int code = h.getResponseCode();
                h.disconnect();
                if (code < 200 || code >= 300) throw new IOException("ntfy answered " + code);
                Prefs.put(SENT, i + 1);
                tries = 0;
                Trace.event(app, "BT Phone app part " + (i + 1) + " of " + parts + " sent");
            }
        }
        //noinspection ResultOfMethodCallIgnored
        zip.delete();
    }

    /** The most useful first (manifests and code, then native libraries, then the rest), so a part upload still helps. */
    private static void pack(Context app, File zip) throws Exception {
        PackageManager pm = app.getPackageManager();
        List<String> names = new ArrayList<>();
        names.add("com.carsyso.bluetooth");
        for (ApplicationInfo a : pm.getInstalledApplications(0))
            if (a.packageName.startsWith("com.carsyso.") && !names.contains(a.packageName)) names.add(a.packageName);
        File tmp = new File(zip.getPath() + ".tmp");
        StringBuilder info = new StringBuilder();
        try (ZipOutputStream z = new ZipOutputStream(new FileOutputStream(tmp))) {
            for (int pass = 0; pass < 3; pass++) {
                for (String p : names) {
                    try {
                        add(z, pm, p, info, pass);
                    } catch (PackageManager.NameNotFoundException e) {
                        if (pass == 0) info.append(p).append(": not found\n");
                    }
                }
                if (pass != 1) { // early, in case only the first parts arrive; again with the file list
                    z.putNextEntry(new ZipEntry(pass == 0 ? "info.txt" : "files.txt"));
                    z.write(info.toString().getBytes("UTF-8"));
                    z.closeEntry();
                }
            }
        }
        if (!tmp.renameTo(zip)) throw new IOException("could not keep the packed file");
    }

    private static void add(ZipOutputStream z, PackageManager pm, String p, StringBuilder info, int pass) throws Exception {
        PackageInfo i = pm.getPackageInfo(p, PackageManager.GET_ACTIVITIES | PackageManager.GET_SERVICES
                | PackageManager.GET_RECEIVERS | PackageManager.GET_PROVIDERS | PackageManager.GET_PERMISSIONS);
        File apk = new File(i.applicationInfo.sourceDir);
        if (pass == 0) {
            info.append("== ").append(p).append(' ').append(i.versionName).append(" uid=").append(i.applicationInfo.uid)
                    .append(" shared=").append(i.sharedUserId).append(' ').append(apk).append(' ').append(apk.length()).append('\n');
            if (i.requestedPermissions != null) for (String s : i.requestedPermissions) info.append("uses ").append(s).append('\n');
            list(info, "activity", i.activities);
            list(info, "service", i.services);
            list(info, "receiver", i.receivers);
            list(info, "provider", i.providers);
        }
        if (pass < 2) try (ZipFile f = new ZipFile(apk)) {
            for (Enumeration<? extends ZipEntry> en = f.entries(); en.hasMoreElements(); ) {
                ZipEntry e = en.nextElement();
                String n = e.getName();
                boolean wanted = pass == 0 ? n.equals("AndroidManifest.xml") || n.endsWith(".dex") : n.startsWith("lib/");
                if (!wanted) continue;
                z.putNextEntry(new ZipEntry(p + "/" + n));
                try (InputStream in = f.getInputStream(e)) {
                    copy(in, z);
                }
                z.closeEntry();
            }
            return;
        }
        if (pass != 2) return;
        // built-in apps often keep their code and libraries beside the apk, not inside it
        File dir = apk.getParentFile();
        if (dir != null && dir.getPath().contains(p.substring(p.lastIndexOf('.') + 1))) beside(z, dir, p + "/dir", apk, info);
        else if (dir != null) beside(z, new File(dir, "oat"), p + "/oat", apk, info);
    }

    private static void beside(ZipOutputStream z, File f, String as, File apk, StringBuilder info) throws IOException {
        if (f.isDirectory()) {
            File[] fs = f.listFiles();
            if (fs != null) for (File x : fs) beside(z, x, as + "/" + x.getName(), apk, info);
        } else if (f.isFile() && !f.equals(apk)) {
            info.append("file ").append(f).append(' ').append(f.length()).append('\n');
            try (InputStream in = new FileInputStream(f)) {
                z.putNextEntry(new ZipEntry(as));
                copy(in, z);
                z.closeEntry();
            } catch (java.io.FileNotFoundException ignored) { // not readable
            }
        }
    }

    private static void list(StringBuilder info, String kind, ComponentInfo[] all) {
        if (all == null) return;
        for (ComponentInfo x : all) {
            info.append(kind).append(' ').append(x.name).append(x.exported ? " exported" : "");
            if (x instanceof ActivityInfo && ((ActivityInfo) x).permission != null) info.append(" needs ").append(((ActivityInfo) x).permission);
            if (x instanceof android.content.pm.ServiceInfo && ((android.content.pm.ServiceInfo) x).permission != null)
                info.append(" needs ").append(((android.content.pm.ServiceInfo) x).permission);
            info.append('\n');
        }
    }

    private static void copy(InputStream in, OutputStream out) throws IOException {
        byte[] buf = new byte[65536];
        for (int n; (n = in.read(buf)) > 0; ) out.write(buf, 0, n);
    }
}
