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
import android.widget.Toast;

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
    private TextView tripText;
    private View speedSign;

    private static final long AUTO_CLOSE_MS = 8000;
    private final android.os.Handler autoClose = new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable autoCloseRunnable = this::onAutoCloseTimeout;
    private final android.os.Handler homeTicker = new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable homeTickerRunnable = this::tickHomeChrome;
    private final java.util.Map<String, Boolean> pinned = new java.util.HashMap<>();
    private String currentTab = null; // null, "Map", "Spotify", "Phone", "Assistant", "Apps"
    private String previousTab = null; // set only by switchToMapFromTab(), for the timeout hand-back
    private boolean previousPinned = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        I = this;
        Prefs.init(this);
        Remote.installCrashHandler(this);
        Remote.startCommandListener(this, this::handleRemoteCommand);

        root = new FrameLayout(this);
        root.setBackgroundColor(Ui.bg(this));
        Panels.attach(root);

        map = MapTab.create(this, root);

        CompassBorder compassBorder = new CompassBorder(this);
        compassBorder.attach(map);
        root.addView(compassBorder, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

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

        settingsGear = clockDock(); // the "clock marker" top right (design notes) — tap opens Settings for now
        View pinWrap = pinIconWithRing();
        pinWrap.setVisibility(View.GONE);
        root.addView(settingsGear, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.TOP | Gravity.END) {{ topMargin = Ui.dp(MainActivity.this, 10); rightMargin = Ui.dp(MainActivity.this, 10); }});
        root.addView(pinWrap, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.TOP | Gravity.END) {{ topMargin = Ui.dp(MainActivity.this, 10); rightMargin = Ui.dp(MainActivity.this, 10); }});
        pinIcon = pinWrap; // field keeps the whole wrapper — show/hide together; colour updates target the icon inside

        tripText = tripText();
        root.addView(tripText, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.TOP | Gravity.CENTER_HORIZONTAL) {{ topMargin = Ui.dp(MainActivity.this, 12); }});

        speedSign = speedSign();
        root.addView(speedSign, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM | Gravity.START) {{ bottomMargin = Ui.dp(MainActivity.this, 70); leftMargin = Ui.dp(MainActivity.this, 14); }});

        root.addView(tabBar(), new FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL) {{ bottomMargin = Ui.dp(MainActivity.this, 14); }});

        setContentView(root);
        Updater.start(this);
        requestLocation();
        homeTicker.post(homeTickerRunnable);
        Remote.startPeriodicCapture(this, root);
    }

    @Override
    protected void onDestroy() {
        homeTicker.removeCallbacks(homeTickerRunnable);
        Remote.stopPeriodicCapture();
        Remote.stopCommandListener();
        map.onDestroy();
        super.onDestroy();
    }

    /** Lets this build keep being checked without needing to be on the box — see Remote's own notes. */
    private void captureSoon(String label) {
        root.postDelayed(() -> Remote.screenshot(root, label), 400);
    }

    /** Acts on a command received over Remote's live channel. Unrecognised commands are just logged. */
    private void handleRemoteCommand(String cmd) {
        if ("screenshot".equals(cmd) || "shot".equals(cmd)) {
            Remote.screenshot(root, "manual");
        } else if ("home".equals(cmd)) {
            closeCurrentTab();
            captureSoon("home");
        } else if (cmd.startsWith("tab:")) {
            openTab(cmd.substring(4).trim());
        } else if ("logs".equals(cmd)) {
            Remote.sendLogs(this);
        } else if ("dump".equals(cmd)) {
            Remote.sendDump(root, currentTab == null ? "home" : currentTab);
        } else if ("update".equals(cmd)) {
            Updater.check(this, false);
        } else {
            Trace.event("Unknown remote command: " + cmd);
        }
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

    private TextView clockReadout;

    /** The "clock marker" top right (design notes) — time only for now; tap opens Settings, where the
     * full control panel (weather, Wi-Fi, Bluetooth, Tailscale) is meant to live eventually. */
    private View clockDock() {
        clockReadout = Ui.text(this, "--:--", 15, Ui.text(this), true);
        clockReadout.setPadding(Ui.dp(this, 12), Ui.dp(this, 8), Ui.dp(this, 12), Ui.dp(this, 8));
        clockReadout.setBackground(Ui.card(this, Ui.panel(this), 10, true));
        clockReadout.setOnClickListener(v -> SettingsPanels.show(this));
        return clockReadout;
    }

    /** Top-right icon shown only while a tab is open (replaces the clock dock there), with the shared
     * 8-second countdown ring behind it (design notes, 14/12/2026). Tap to pin/unpin. */
    private View pinIconWithRing() {
        FrameLayout wrap = new FrameLayout(this);
        int size = Ui.dp(this, 40);
        wrap.addView(new AutoCloseRing(this), new FrameLayout.LayoutParams(size, size, Gravity.CENTER));
        TextView p = Ui.text(this, "📌", 16, Ui.sub(this), false);
        p.setGravity(Gravity.CENTER);
        p.setWidth(size);
        p.setHeight(size);
        p.setBackground(Ui.card(this, Ui.panel(this), 10, true));
        p.setOnClickListener(v -> togglePinCurrent());
        wrap.addView(p, new FrameLayout.LayoutParams(size, size, Gravity.CENTER));
        pinIconText = p;
        return wrap;
    }

    private TextView pinIconText;

    /** The current-trip text (top centre, design notes) — distance and elapsed time, Personal by default.
     * Tap opens the Personal/Business + Logbook/Reset trip popup. */
    private TextView tripText() {
        TextView t = Ui.text(this, "", 12, Ui.sub(this), false);
        t.setPadding(Ui.dp(this, 10), Ui.dp(this, 4), Ui.dp(this, 10), Ui.dp(this, 4));
        t.setOnClickListener(v -> showTripPopup());
        return t;
    }

    private void showTripPopup() {
        LinearLayout b = Ui.col(this);
        LinearLayout modeRow = Ui.row(this);
        View personal = Ui.button(this, "Personal", !Trip.business(), () -> {
            Trip.setBusiness(false);
            showTripPopup();
        });
        View business = Ui.button(this, "Business", Trip.business(), () -> {
            Trip.setBusiness(true);
            showTripPopup();
        });
        modeRow.addView(personal, new LinearLayout.LayoutParams(0, Ui.WRAP, 1));
        modeRow.addView(Ui.gap(this, 8, 0));
        modeRow.addView(business, new LinearLayout.LayoutParams(0, Ui.WRAP, 1));
        b.addView(modeRow);
        b.addView(Ui.text(this, Trip.km() + " · " + Trip.elapsed(), 15, Ui.text(this), true), Ui.top(this, 12));

        LinearLayout actionRow = Ui.row(this);
        actionRow.addView(Ui.button(this, "Logbook", false, () ->
                Toast.makeText(this, "Logbook isn't built yet", Toast.LENGTH_SHORT).show()), new LinearLayout.LayoutParams(0, Ui.WRAP, 1));
        actionRow.addView(Ui.gap(this, 8, 0));
        actionRow.addView(Ui.button(this, "Reset trip", false, () -> {
            Trip.reset();
            Panels.close();
        }), new LinearLayout.LayoutParams(0, Ui.WRAP, 1));
        b.addView(actionRow, Ui.top(this, 10));

        Panels.show(() -> Panels.panel("Current trip", b, 260, 0));
    }

    /** The speed-limit sign (bottom left, above the tool column) — plain sign normally, a red over-limit
     * dial once actually over the limit by the margin (design notes). Hidden while the limit is unknown. */
    private View speedSign() {
        TextView s = Ui.text(this, "", 14, Ui.text(this), true);
        s.setGravity(Gravity.CENTER);
        s.setWidth(Ui.dp(this, 44));
        s.setHeight(Ui.dp(this, 44));
        s.setVisibility(View.GONE);
        return s;
    }

    private void tickHomeChrome() {
        java.text.SimpleDateFormat time = new java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault());
        clockReadout.setText(time.format(new java.util.Date()));

        if (currentTab == null) tripText.setText(Trip.km() + " · " + Trip.elapsed());

        int limit = SpeedLimit.kmh;
        TextView sign = (TextView) speedSign;
        if (limit <= 0) {
            sign.setVisibility(View.GONE);
        } else {
            boolean over = SpeedLimit.over(map.speedKmh());
            sign.setVisibility(View.VISIBLE);
            sign.setText(over ? String.valueOf(Math.round(map.speedKmh())) : String.valueOf(limit));
            android.graphics.drawable.GradientDrawable d = new android.graphics.drawable.GradientDrawable();
            d.setShape(android.graphics.drawable.GradientDrawable.OVAL);
            d.setColor(over ? 0xFFD23B3B : Ui.panel(this));
            d.setStroke(Ui.dp(this, over ? 1 : 3), over ? 0x00000000 : 0xFFD23B3B);
            sign.setBackground(d);
            sign.setTextColor(over ? 0xFFFFFFFF : Ui.text(this));
        }

        homeTicker.postDelayed(homeTickerRunnable, 1000);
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
            if ("Apps".equals(name)) openAppsTab();
            else Panels.show(() -> buildStub(name), this::switchToMapFromTab);
        }
        currentTab = name;
        updatePinIcon();
        restartAutoClose();
        captureSoon("tab-" + name);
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
        captureSoon("home");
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
        captureSoon("home");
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
        boolean isPinned = open && Boolean.TRUE.equals(pinned.get(currentTab));
        if (open) pinIconText.setTextColor(isPinned ? Ui.accent(this) : Ui.sub(this));
        AutoClose.setPaused(!open || isPinned); // no ring progress while closed or pinned
    }

    private void restartAutoClose() {
        autoClose.removeCallbacks(autoCloseRunnable);
        if (currentTab != null) autoClose.postDelayed(autoCloseRunnable, AUTO_CLOSE_MS);
        AutoClose.touch();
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

    /** Separate from buildStub() since its left/right card picks its own width and needs to re-show
     * itself (same scrim-tap behaviour) whenever the selected category or Edit mode changes. */
    private void openAppsTab() {
        Panels.show(() -> Panels.panel("Apps", AppsTab.build(this, this::closeCurrentTab, this::openAppsTab), 790, 440, this::closeCurrentTab),
                this::switchToMapFromTab);
        captureSoon("tab-Apps");
    }

}
