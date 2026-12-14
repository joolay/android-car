package com.carbox.joolzcar;

import android.app.Activity;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Home screen. v0.1: a flat graphite background stands in for the live map (real map comes once the
 * Maps API key is wired in); the bottom tab bar and a settings gear are real. Tapping Map just closes
 * whatever's open, matching the design notes (no tab is highlighted on the home screen, the map is always
 * the background).
 */
public final class MainActivity extends Activity {
    static MainActivity I;
    private FrameLayout root;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        I = this;
        Prefs.init(this);
        Trace.event("JoolzCar " + About.version(this) + " started");

        root = new FrameLayout(this);
        root.setBackgroundColor(Ui.bg(this));
        Panels.attach(root);

        // placeholder for the live map
        TextView mapPlaceholder = Ui.text(this, "Map goes here", 14, Ui.sub(this), false);
        mapPlaceholder.setGravity(Gravity.CENTER);
        root.addView(mapPlaceholder, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        root.addView(settingsGear(), new FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.TOP | Gravity.END) {{ topMargin = Ui.dp(MainActivity.this, 10); rightMargin = Ui.dp(MainActivity.this, 10); }});

        root.addView(tabBar(), new FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL) {{ bottomMargin = Ui.dp(MainActivity.this, 14); }});

        setContentView(root);
        Updater.start(this);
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
        bar.addView(tab("Map", () -> Panels.close()));
        bar.addView(tab("Spotify", () -> stub("Spotify")));
        bar.addView(tab("☎", () -> stub("Phone"))); // green circular phone icon, per the design notes — simple glyph for now
        bar.addView(tab("Assistant", () -> stub("Assistant")));
        bar.addView(tab("Apps", () -> stub("Apps")));
        return bar;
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
