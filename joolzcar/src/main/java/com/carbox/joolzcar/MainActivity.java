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
 */
public final class MainActivity extends Activity {
    static MainActivity I;
    private FrameLayout root;
    private MapTab map;
    private LinearLayout leftTools, rightTools;
    private View exitNav;
    private boolean toolsShown = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        I = this;
        Prefs.init(this);
        Trace.event("JoolzCar " + About.version(this) + " started");

        root = new FrameLayout(this);
        root.setBackgroundColor(Ui.bg(this));
        Panels.attach(root);

        map = MapTab.create(this, root);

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

        root.addView(settingsGear(), new FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.TOP | Gravity.END) {{ topMargin = Ui.dp(MainActivity.this, 10); rightMargin = Ui.dp(MainActivity.this, 10); }});

        root.addView(tabBar(), new FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL) {{ bottomMargin = Ui.dp(MainActivity.this, 14); }});

        setContentView(root);
        Updater.start(this);
        requestLocation();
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

    private View tabBar() {
        LinearLayout bar = Ui.row(this);
        bar.setBackground(Ui.card(this, Ui.panel(this), 18, true));
        bar.setPadding(Ui.dp(this, 10), Ui.dp(this, 8), Ui.dp(this, 10), Ui.dp(this, 8));
        bar.addView(tab("Map", this::toggleMapTools));
        bar.addView(tab("Spotify", () -> stub("Spotify")));
        bar.addView(tab("☎", () -> stub("Phone"))); // green circular phone icon, per the design notes — simple glyph for now
        bar.addView(tab("Assistant", () -> stub("Assistant")));
        bar.addView(tab("Apps", () -> stub("Apps")));
        return bar;
    }

    private void toggleMapTools() {
        Panels.close();
        toolsShown = !toolsShown;
        leftTools.setVisibility(toolsShown ? View.VISIBLE : View.GONE);
        rightTools.setVisibility(toolsShown ? View.VISIBLE : View.GONE);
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

    private void stub(String name) {
        Panels.show(() -> {
            LinearLayout b = Ui.col(this);
            b.addView(Ui.text(this, "Not built yet.", 13, Ui.sub(this), false));
            return Panels.panel(name, b, 420, 0);
        });
    }
}
