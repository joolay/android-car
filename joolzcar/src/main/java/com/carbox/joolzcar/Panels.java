package com.carbox.joolzcar;

import android.content.Context;
import android.graphics.Color;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.function.Supplier;

/**
 * Shows one panel at a time over the home screen, in a dimmed scrim. v0.1: closes only on tapping the
 * scrim or the × — the shared 8-second auto-close countdown ring (see the design notes) is a follow-up.
 */
final class Panels {
    private static FrameLayout root;
    private static View current;

    private Panels() {
    }

    static void attach(FrameLayout r) {
        root = r;
    }

    static Context ctx() {
        return root.getContext();
    }

    static boolean open() {
        return current != null;
    }

    static void close() {
        if (root != null && current != null) root.removeView(current);
        current = null;
    }

    /** builder returns the panel's own card view (use panel() to build one). */
    static void show(Supplier<View> builder) {
        close();
        Context c = root.getContext();
        FrameLayout scrim = new FrameLayout(c);
        scrim.setBackgroundColor(Color.argb(140, 0, 0, 0));
        scrim.setLayoutParams(new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        scrim.setOnClickListener(v -> close());
        View card = builder.get();
        FrameLayout.LayoutParams cp = (FrameLayout.LayoutParams) card.getLayoutParams();
        if (cp == null) cp = new FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER);
        scrim.addView(card, cp);
        root.addView(scrim);
        current = scrim;
    }

    /** A titled card with a × close button, w/h in dp. */
    static View panel(String title, View body, int w, int h) {
        Context c = ctx();
        LinearLayout outer = Ui.col(c);
        outer.setBackground(Ui.card(c, Ui.panel(c), 14, true));
        outer.setPadding(Ui.dp(c, 16), Ui.dp(c, 12), Ui.dp(c, 16), Ui.dp(c, 16));
        outer.setLayoutParams(new FrameLayout.LayoutParams(Ui.dp(c, w), h > 0 ? Ui.dp(c, h) : Ui.WRAP));

        LinearLayout head = Ui.row(c);
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView t = Ui.text(c, title, 17, Ui.text(c), true);
        head.addView(t, new LinearLayout.LayoutParams(0, Ui.WRAP, 1));
        TextView x = Ui.text(c, "✕", 16, Ui.sub(c), false);
        x.setPadding(Ui.dp(c, 8), Ui.dp(c, 4), Ui.dp(c, 4), Ui.dp(c, 4));
        x.setOnClickListener(v -> close());
        head.addView(x);
        outer.addView(head);

        android.widget.ScrollView scroll = new android.widget.ScrollView(c);
        scroll.addView(body, new LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP));
        outer.addView(scroll, Ui.top(c, 10));

        return outer;
    }
}
