package com.carbox.joolzcar;

import android.content.Context;
import android.graphics.drawable.Drawable;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.List;

/**
 * Apps tab (design notes, 14/12/2026): left card = categories, right card = the chosen category's apps,
 * scrolling. Categories: Favourites, Driving, Media, Chat, Home, Tools, All apps. Edit toggles the right
 * card into a tick-list to add/remove apps from the selected category (not "All apps", which is everyone,
 * always). Not yet built: renaming/adding/deleting categories beyond this fixed seven — the design notes'
 * "+ New / Rename / Delete" category editor is a later pass.
 */
final class AppsTab {
    private static String selected = AppCatalog.ALL_APPS;
    private static boolean editMode = false;

    private AppsTab() {
    }

    static View build(Context c, Runnable onClose, Runnable refresh) {
        LinearLayout row = Ui.row(c);
        row.setLayoutParams(new FrameLayout.LayoutParams(Ui.dp(c, 760), Ui.dp(c, 380)));

        LinearLayout left = Ui.col(c);
        left.setBackground(Ui.card(c, Ui.panel2(c), 12, true));
        left.setPadding(Ui.dp(c, 8), Ui.dp(c, 8), Ui.dp(c, 8), Ui.dp(c, 8));
        ScrollView leftScroll = new ScrollView(c);
        leftScroll.addView(left, new LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP));
        for (int i = 0; i < AppCatalog.CATEGORIES.length; i++) {
            String cat = AppCatalog.CATEGORIES[i];
            boolean on = cat.equals(selected);
            TextView item = Ui.text(c, cat, 14, on ? Ui.text(c) : Ui.sub(c), on);
            item.setPadding(Ui.dp(c, 10), Ui.dp(c, 10), Ui.dp(c, 10), Ui.dp(c, 10));
            if (on) item.setBackground(Ui.card(c, Ui.panel(c), 8, false));
            item.setOnClickListener(v -> {
                selected = cat;
                editMode = false;
                refresh.run();
            });
            left.addView(item, Ui.top(c, i == 0 ? 0 : 2));
        }
        if (!AppCatalog.ALL_APPS.equals(selected)) {
            View editBtn = Ui.button(c, editMode ? "Done" : "Edit", editMode, () -> {
                editMode = !editMode;
                refresh.run();
            });
            left.addView(editBtn, Ui.top(c, 14));
        }

        LinearLayout right = Ui.col(c);
        ScrollView rightScroll = new ScrollView(c);
        rightScroll.addView(right, new LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP));

        boolean editing = editMode && !AppCatalog.ALL_APPS.equals(selected);
        List<AppCatalog.App> shown = editing ? AppCatalog.all(c) : AppCatalog.in(c, selected);
        if (shown.isEmpty()) {
            right.addView(Ui.text(c, "No apps in " + selected + " yet" + (AppCatalog.ALL_APPS.equals(selected) ? "." : " — tap Edit to add some."),
                    13, Ui.sub(c), false), Ui.top(c, 10));
        }
        for (AppCatalog.App a : shown) {
            right.addView(appRow(c, a, editing, onClose, refresh), Ui.top(c, 2));
        }

        row.addView(leftScroll, new LinearLayout.LayoutParams(Ui.dp(c, 190), Ui.MATCH));
        row.addView(Ui.gap(c, 12, 0));
        row.addView(rightScroll, new LinearLayout.LayoutParams(0, Ui.MATCH, 1));
        return row;
    }

    private static View appRow(Context c, AppCatalog.App a, boolean editing, Runnable onClose, Runnable refresh) {
        LinearLayout item = Ui.row(c);
        item.setGravity(Gravity.CENTER_VERTICAL);
        item.setPadding(Ui.dp(c, 8), Ui.dp(c, 8), Ui.dp(c, 8), Ui.dp(c, 8));

        ImageView icon = new ImageView(c);
        Drawable d = a.icon;
        if (d != null) icon.setImageDrawable(d);
        item.addView(icon, new LinearLayout.LayoutParams(Ui.dp(c, 32), Ui.dp(c, 32)));

        TextView label = Ui.text(c, a.label, 14, Ui.text(c), false);
        label.setPadding(Ui.dp(c, 10), 0, 0, 0);
        item.addView(label, new LinearLayout.LayoutParams(0, Ui.WRAP, 1));

        if (editing) {
            boolean in = AppCatalog.isIn(selected, a);
            TextView tick = Ui.text(c, in ? "\u2713" : "+", 16, in ? Ui.accent(c) : Ui.sub(c), in);
            tick.setPadding(Ui.dp(c, 10), Ui.dp(c, 4), Ui.dp(c, 10), Ui.dp(c, 4));
            item.addView(tick);
            item.setOnClickListener(v -> {
                AppCatalog.setIn(selected, a, !in);
                refresh.run();
            });
        } else {
            item.setOnClickListener(v -> {
                if (AppCatalog.launch(c, a)) onClose.run();
            });
        }
        return item;
    }
}
