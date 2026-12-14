package com.carbox.joolzcar;

import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/**
 * Settings → left card lists categories, right card shows the chosen one (design notes, 14/12/2026). Most
 * categories are stubs for now ("Coming soon") — Diagnostics is the one built out this pass, since it's what
 * proves the BT Phone route and the update channel both work before the rest of the app is built on them.
 */
final class SettingsPanels {
    private static final String[] CATEGORIES = {
            "Theme", "Map & navigation", "Notifications", "Prayer times", "Voice assistant",
            "Break reminder", "Phone", "Spotify", "Diagnostics"
    };
    private static int selected = CATEGORIES.length - 1; // open on Diagnostics first, since that's what's built

    private SettingsPanels() {
    }

    static void show(Context c) {
        Panels.show(() -> build(c));
    }

    private static View build(Context c) {
        LinearLayout row = Ui.row(c);
        row.setLayoutParams(new android.widget.FrameLayout.LayoutParams(Ui.dp(c, 760), Ui.dp(c, 420), Gravity.CENTER));

        // left card: categories
        LinearLayout left = Ui.col(c);
        left.setBackground(Ui.card(c, Ui.panel2(c), 12, true));
        left.setPadding(Ui.dp(c, 8), Ui.dp(c, 8), Ui.dp(c, 8), Ui.dp(c, 8));
        ScrollView leftScroll = new ScrollView(c);
        leftScroll.addView(left, new LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP));
        for (int i = 0; i < CATEGORIES.length; i++) {
            int idx = i;
            TextView item = Ui.text(c, CATEGORIES[i], 14, idx == selected ? Ui.text(c) : Ui.sub(c), idx == selected);
            item.setPadding(Ui.dp(c, 10), Ui.dp(c, 10), Ui.dp(c, 10), Ui.dp(c, 10));
            if (idx == selected) item.setBackground(Ui.card(c, Ui.panel(c), 8, false));
            item.setOnClickListener(v -> {
                selected = idx;
                reopen(c);
            });
            left.addView(item, Ui.top(c, i == 0 ? 0 : 2));
        }

        // right card: chosen category's content
        LinearLayout right = Ui.col(c);
        right.setBackground(Ui.card(c, Ui.panel(c), 12, true));
        right.setPadding(Ui.dp(c, 16), Ui.dp(c, 14), Ui.dp(c, 16), Ui.dp(c, 14));
        ScrollView rightScroll = new ScrollView(c);
        rightScroll.addView(right, new LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP));
        right.addView(content(c, CATEGORIES[selected]));

        row.addView(leftScroll, new LinearLayout.LayoutParams(Ui.dp(c, 220), Ui.MATCH));
        row.addView(Ui.gap(c, 12, 0));
        row.addView(rightScroll, new LinearLayout.LayoutParams(0, Ui.MATCH, 1));

        LinearLayout outer = Ui.col(c);
        LinearLayout head = Ui.row(c);
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = Ui.text(c, "Settings", 18, Ui.text(c), true);
        head.addView(title, new LinearLayout.LayoutParams(0, Ui.WRAP, 1));
        TextView x = Ui.text(c, "✕", 18, Ui.sub(c), false);
        x.setPadding(Ui.dp(c, 8), Ui.dp(c, 4), Ui.dp(c, 4), Ui.dp(c, 4));
        x.setOnClickListener(v -> Panels.close());
        head.addView(x);
        outer.addView(head);
        outer.addView(row, Ui.top(c, 10));
        outer.setLayoutParams(new android.widget.FrameLayout.LayoutParams(Ui.dp(c, 780), Ui.WRAP, Gravity.CENTER));
        return outer;
    }

    private static void reopen(Context c) {
        Panels.show(() -> build(c));
    }

    private static View content(Context c, String category) {
        if ("Diagnostics".equals(category)) return Diagnostics.content(c);
        LinearLayout b = Ui.col(c);
        b.addView(Ui.text(c, category, 16, Ui.text(c), true));
        b.addView(Ui.text(c, "Coming soon.", 13, Ui.sub(c), false), Ui.top(c, 6));
        return b;
    }
}
