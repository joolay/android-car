package com.carbox.joolzcar;

import android.Manifest;
import android.app.Activity;
import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Home screen: the live map (with turn-by-turn navigation) is always the background. The bottom tab bar,
 * settings gear and the Map tab's tool columns (five buttons a side, from the design notes) are real.
 *
 * Tabs share one 8-second-after-last-touch auto-close timer (design notes). Pinning a tab (the pin icon,
 * top right, replacing the settings gear while a tab is open) keeps it open past the timeout. Tapping the
 * map background while another tab is open switches to Map instead of just closing it; if that tab was
 * pinned, Map hands back to it on the next timeout — otherwise the timeout just closes to no tab open.
 */
public final class MainActivity extends Activity {
    static MainActivity I;
    private FrameLayout root;
    private MapTab map;
    private LinearLayout leftTools, rightTools;
    private View exitNav;
    private View pinIcon;
    private View settingsGear;

    private static final long AUTO_CLOSE_MS = 8000;
    private final android.os.Handler autoClose = new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable autoCloseRunnable = this::onAutoCloseTimeout;
    private final java.util.Map<String, Boolean> pinned = new java.util.HashMap<>();
    private String currentTab = null; // null, "Map", "Spotify", "Phone", "Assistant", "Apps"
    private String previousTab = null; // set only by switchToMapFromTab(), for the timeout hand-back
    private boolean previousPinned = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        I = this;
        Prefs.init(this); // first: installCrashReporter()/showLastCrash() both need it, however early a crash hits
        // temporary (12/2026): find the open-on-launch crash with no ADB/network on the box to rely on. If the
        // last run never reached a safe checkpoint (see Trace.checkpoint calls below), show its log on screen.
        String lastBootLog = Prefs.str("jc_boot_log", null);
        boolean lastBootSafe = Prefs.flag("jc_boot_complete", true);
        Prefs.put("jc_boot_complete", false);
        installCrashReporter();
        Trace.checkpoint("onCreate start, " + About.version(this));

        root = new FrameLayout(this);
        root.setBackgroundColor(Ui.bg(this));
        Panels.attach(root);
        Trace.checkpoint("root view ready");

        map = MapTab.create(this, root);
        Trace.checkpoint("MapTab.create() returned");

        leftTools = toolColumn(Gravity.START);
        rightTools = toolColumn(Gravity.END);
        buildLeftTools();
        buildRightTools();
        leftTools.setVisibility(View.GONE);
        rightTools.setVisibility(View.GONE);
        root.addView(leftTools, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER_VERTICAL | Gravity.START) {{ leftMargin = Ui.dp(MainActivity.this, 10); }});
        root.addView(rightTools, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER_VERTICAL | Gravity.END) {{ rightMargin = Ui.dp(MainActivity.this, 10); }});

        exitNav = exitNavButton();
        exitNav.setVisibility(View.GONE);
        root.addView(exitNav, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.TOP | Gravity.START) {{ topMargin = Ui.dp(MainActivity.this, 10); leftMargin = Ui.dp(MainActivity.this, 10); }});

        settingsGear = settingsGear();
        pinIcon = pinIcon();
        pinIcon.setVisibility(View.GONE);
        root.addView(settingsGear, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.TOP | Gravity.END) {{ topMargin = Ui.dp(MainActivity.this, 10); rightMargin = Ui.dp(MainActivity.this, 10); }});
        root.addView(pinIcon, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.TOP | Gravity.END) {{ topMargin = Ui.dp(MainActivity.this, 10); rightMargin = Ui.dp(MainActivity.this, 10); }});

        root.addView(tabBar(), new FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL) {{ bottomMargin = Ui.dp(MainActivity.this, 14); }});

        setContentView(root);
        Trace.checkpoint("setContentView done");
        Updater.start(this);
        requestLocation();

        if (lastBootLog != null && !lastBootSafe) showLastBootLog(lastBootLog);
    }

    // Temporary (12/2026): shows the previous run's checkpoint log if it never reached a safe point —
    // so the crash can be read straight off the box's screen with no ADB. Remove once the crash is found.
    private void showLastBootLog(String log) {
        root.post(() -> {
            TextView tv = new TextView(this);
            tv.setText(log);
            tv.setTextIsSelectable(true);
            tv.setTextColor(0xFF000000);
            tv.setTextSize(12);
            int pad = Ui.dp(this, 16);
            tv.setPadding(pad, pad, pad, pad);
            android.widget.ScrollView sv = new android.widget.ScrollView(this);
            sv.addView(tv);
            new android.app.AlertDialog.Builder(this)
                    .setTitle("JoolzCar didn't finish starting last time")
                    .setView(sv)
                    .setPositiveButton("OK", null)
                    .show();
        });
    }

    private void requestLocation() {
        java.util.List<String> perms = new java.util.ArrayList<>();
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            perms.add(Manifest.permission.ACCESS_FINE_LOCATION);
            perms.add(Manifest.permission.ACCESS_COARSE_LOCATION);
        }
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            perms.add(Manifest.permission.POST_NOTIFICATIONS);
        }
        if (!perms.isEmpty()) requestPermissions(perms.toArray(new String[0]), MapTab.REQ_LOCATION);
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == MapTab.REQ_LOCATION) map.onLocationGranted();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, android.content.Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == MapTab.REQ_VOICE) map.onVoiceResult(data);
    }

    /** Catches every touch anywhere on screen (map, tool buttons, panels) to restart the shared auto-close timer. */
    @Override
    public boolean dispatchTouchEvent(android.view.MotionEvent ev) {
        if (ev.getAction() == android.view.MotionEvent.ACTION_DOWN && currentTab != null) restartAutoClose();
        return super.dispatchTouchEvent(ev);
    }

    @Override
    protected void onStart() {
        super.onStart();
        map.onStart();
    }

    @Override
    protected void onResume() {
        super.onResume();
        map.onResume();
    }

    @Override
    protected void onPause() {
        map.onPause();
        super.onPause();
    }

    @Override
    protected void onStop() {
        map.onStop();
        super.onStop();
    }

    @Override
    protected void onDestroy() {
        map.onDestroy();
        super.onDestroy();
    }

    private LinearLayout toolColumn(int side) {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        return col;
    }

    private View toolButton(String label, Runnable click) {
        return toolButton(label, click, null);
    }

    private View toolButton(String label, Runnable click, Runnable longClick) {
        TextView t = Ui.text(this, label, 16, Ui.text(this), false);
        t.setGravity(Gravity.CENTER);
        t.setWidth(Ui.dp(this, 40));
        t.setHeight(Ui.dp(this, 40));
        t.setBackground(Ui.card(this, Ui.panel(this), 10, true));
        t.setOnClickListener(v -> click.run());
        if (longClick != null) t.setOnLongClickListener(v -> {
            longClick.run();
            return true;
        });
        return t;
    }

    private void buildLeftTools() {
        // Long-press H/W to search and set that location — there's no separate Settings field for it.
        leftTools.addView(toolButton("H", map::goHome, map::setHomeViaSearch), Ui.top(this, 0));
        leftTools.addView(toolButton("W", map::goWork, map::setWorkViaSearch), Ui.top(this, 8));
        leftTools.addView(toolButton("?", map::whereTo), Ui.top(this, 8));
        leftTools.addView(toolButton("⛽", map::nearbyPicker), Ui.top(this, 8)); // fuel pump glyph — opens the category picker
        leftTools.addView(toolButton("📍", map::spotsMenu), Ui.top(this, 8)); // pin glyph — save or browse saved spots
    }

    private void buildRightTools() {
        rightTools.addView(toolButton("N", map::toggleHeadingUp), Ui.top(this, 0));
        rightTools.addView(toolButton("◎", map::recentre), Ui.top(this, 8)); // recentre target glyph
        rightTools.addView(toolButton("+", map::zoomIn), Ui.top(this, 8));
        rightTools.addView(toolButton("−", map::zoomOut), Ui.top(this, 8));
        rightTools.addView(toolButton("🚦", map::toggleTraffic), Ui.top(this, 8)); // traffic light glyph
    }

    private View exitNavButton() {
        TextView t = Ui.text(this, "✕ Stop", 14, Ui.text(this), true);
        t.setPadding(Ui.dp(this, 14), Ui.dp(this, 8), Ui.dp(this, 14), Ui.dp(this, 8));
        t.setBackground(Ui.card(this, Ui.panel(this), 18, true));
        t.setOnClickListener(v -> {
            map.stopNavigating();
            exitNav.setVisibility(View.GONE);
        });
        return t;
    }

    private View settingsGear() {
        TextView g = Ui.text(this, "⚙", 18, Ui.sub(this), false);
        g.setPadding(Ui.dp(this, 10), Ui.dp(this, 8), Ui.dp(this, 10), Ui.dp(this, 8));
        g.setBackground(Ui.card(this, Ui.panel(this), 10, true));
        g.setOnClickListener(v -> SettingsPanels.show(this));
        return g;
    }

    /** Top-right icon shown only while a tab is open (replaces the settings gear there). Tap to pin/unpin. */
    private View pinIcon() {
        TextView p = Ui.text(this, "📌", 16, Ui.sub(this), false);
        p.setPadding(Ui.dp(this, 10), Ui.dp(this, 8), Ui.dp(this, 10), Ui.dp(this, 8));
        p.setBackground(Ui.card(this, Ui.panel(this), 10, true));
        p.setOnClickListener(v -> togglePinCurrent());
        return p;
    }

    private View tabBar() {
        LinearLayout bar = Ui.row(this);
        bar.setBackground(Ui.card(this, Ui.panel(this), 18, true));
        bar.setPadding(Ui.dp(this, 10), Ui.dp(this, 8), Ui.dp(this, 10), Ui.dp(this, 8));
        bar.addView(tab("Map", () -> selectTab("Map")));
        bar.addView(tab("Spotify", () -> selectTab("Spotify")));
        bar.addView(tab("☎", () -> selectTab("Phone"))); // green circular phone icon, per the design notes — simple glyph for now
        bar.addView(tab("Assistant", () -> selectTab("Assistant")));
        bar.addView(tab("Apps", () -> selectTab("Apps")));
        return bar;
    }

    /** Tab bar tap: open it, or close it if it's already the open one. */
    private void selectTab(String name) {
        if (name.equals(currentTab)) closeCurrentTab();
        else openTab(name);
    }

    /** Opens a tab outright — an explicit choice, so any pending timeout hand-back is dropped. */
    private void openTab(String name) {
        previousTab = null;
        previousPinned = false;
        if ("Map".equals(name)) {
            Panels.close();
            showMapTools(true);
        } else {
            Panels.closeRight(); // leaving Map (if we were there) — drop its right card too
            map.closeWhereTo();
            showMapTools(false);
            Panels.show(() -> buildStub(name), this::switchToMapFromTab);
        }
        currentTab = name;
        updatePinIcon();
        restartAutoClose();
    }

    /** Tapping the map background while another tab is open: switch to Map instead of just closing it. */
    private void switchToMapFromTab() {
        if (currentTab == null || "Map".equals(currentTab)) {
            Panels.close();
            return;
        }
        previousTab = currentTab;
        previousPinned = Boolean.TRUE.equals(pinned.get(currentTab));
        Panels.close();
        showMapTools(true);
        currentTab = "Map";
        updatePinIcon();
        restartAutoClose();
    }

    /** Closes whatever tab is open — popup, full right card, or Map tools — back to no tab open. */
    private void closeCurrentTab() {
        Panels.close();
        Panels.closeRight();
        map.closeWhereTo();
        showMapTools(false);
        currentTab = null;
        previousTab = null;
        previousPinned = false;
        updatePinIcon();
        autoClose.removeCallbacks(autoCloseRunnable);
    }

    private void showMapTools(boolean show) {
        leftTools.setVisibility(show ? View.VISIBLE : View.GONE);
        rightTools.setVisibility(show ? View.VISIBLE : View.GONE);
    }

    private void togglePinCurrent() {
        if (currentTab == null) return;
        pinned.put(currentTab, !Boolean.TRUE.equals(pinned.get(currentTab)));
        updatePinIcon();
    }

    private void updatePinIcon() {
        boolean open = currentTab != null;
        pinIcon.setVisibility(open ? View.VISIBLE : View.GONE);
        settingsGear.setVisibility(open ? View.GONE : View.VISIBLE);
        if (open) {
            boolean isPinned = Boolean.TRUE.equals(pinned.get(currentTab));
            ((TextView) pinIcon).setTextColor(isPinned ? Ui.accent(this) : Ui.sub(this));
        }
    }

    private void restartAutoClose() {
        autoClose.removeCallbacks(autoCloseRunnable);
        if (currentTab != null) autoClose.postDelayed(autoCloseRunnable, AUTO_CLOSE_MS);
    }

    /** Fires 8 seconds after the last touch while a tab is open. */
    private void onAutoCloseTimeout() {
        if (currentTab == null) return;
        if (Boolean.TRUE.equals(pinned.get(currentTab))) return; // pinned tabs stay open past the timeout
        if ("Map".equals(currentTab) && previousTab != null) {
            String back = previousTab;
            boolean backPinned = previousPinned;
            previousTab = null;
            previousPinned = false;
            if (backPinned) {
                openTab(back);
                return;
            }
        }
        closeCurrentTab();
    }

    /** MapTab calls this once guidance actually starts, so the Stop button appears without needing the Map tab tapped. */
    void onGuidanceStarted() {
        exitNav.setVisibility(View.VISIBLE);
    }

    private View tab(String label, Runnable click) {
        TextView t = Ui.text(this, label, 14, Ui.text(this), false);
        t.setPadding(Ui.dp(this, 16), Ui.dp(this, 8), Ui.dp(this, 16), Ui.dp(this, 8));
        t.setOnClickListener(v -> click.run());
        return t;
    }

    private View buildStub(String name) {
        LinearLayout b = Ui.col(this);
        b.addView(Ui.text(this, "Not built yet.", 13, Ui.sub(this), false));
        return Panels.panel(name, b, 420, 0, this::closeCurrentTab);
    }

    // Temporary: JoolzCar has no crash-report storage yet, and the box's ADB is unavailable. Sends straight
    // to the ntfy topic Car Launcher's crash reports already use, so crashes.yml picks it up with no changes.
    // Runs the POST synchronously on the crashing thread (best effort, 4s timeout) since the process is
    // about to die and a background thread may never get to run. Remove once the open-crash is found.
    private void installCrashReporter() {
        final Thread.UncaughtExceptionHandler prev = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((t, e) -> {
            try {
                java.io.StringWriter sw = new java.io.StringWriter();
                e.printStackTrace(new java.io.PrintWriter(sw));
                String trace = sw.toString();
                if (trace.length() > 3500) trace = trace.substring(0, 3500) + "\n…";
                String body = "Device: " + Build.MANUFACTURER + " " + Build.MODEL + " · Android " + Build.VERSION.RELEASE
                        + "\n" + trace;
                java.net.HttpURLConnection c = (java.net.HttpURLConnection)
                        new java.net.URL("https://ntfy.sh/carlauncher-crash-4d6dd33614e4914e").openConnection();
                c.setRequestMethod("POST");
                c.setDoOutput(true);
                c.setConnectTimeout(4000);
                c.setReadTimeout(4000);
                c.setRequestProperty("Title", "JoolzCar crash " + About.version(this));
                c.setRequestProperty("Tags", "warning");
                c.getOutputStream().write(body.getBytes("UTF-8"));
                c.getResponseCode();
                c.disconnect();
            } catch (Throwable ignored) {
            }
            if (prev != null) prev.uncaughtException(t, e);
        });
    }
}
