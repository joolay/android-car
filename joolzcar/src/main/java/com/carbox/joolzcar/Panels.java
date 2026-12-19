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
 * Shows one panel at a time over the home screen, in a dimmed scrim. The scrim tap and the × both close
 * by default; a caller (MainActivity, for its tab panels) can override either — see show() and panel().
 * The shared 8-second auto-close timer lives in MainActivity, since it has to cover the Map tools too.
 */
final class Panels {
    private static FrameLayout root;
    private static View current;
    private static View currentRight;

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

    /** builder returns the panel's own card view (use panel() to build one). Scrim tap closes. */
    static void show(Supplier<View> builder) {
        show(builder, null);
    }

    /** onBackgroundTap, if given, runs instead of the default close() when the scrim itself is tapped. */
    static void show(Supplier<View> builder, Runnable onBackgroundTap) {
        close();
        Context c = root.getContext();
        FrameLayout scrim = new FrameLayout(c);
        scrim.setBackgroundColor(Color.argb(140, 0, 0, 0));
        scrim.setLayoutParams(new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        scrim.setOnClickListener(v -> {
            if (onBackgroundTap != null) onBackgroundTap.run();
            else close();
        });
        View card = builder.get();
        FrameLayout.LayoutParams cp = (FrameLayout.LayoutParams) card.getLayoutParams();
        if (cp == null) cp = new FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER);
        scrim.addView(card, cp);
        root.addView(scrim);
        current = scrim;
    }

    static boolean rightOpen() {
        return currentRight != null;
    }

    static void closeRight() {
        if (root != null && currentRight != null) root.removeView(currentRight);
        currentRight = null;
    }

    /**
     * A full-height card docked to the right screen edge, no dimmed scrim — the style used for the
     * calendar's full right card and the Spotify side cards (sits beside the map, doesn't block it).
     * builder returns the card itself (use rightCard() to build one). Independent of the scrim popup
     * shown by show()/panel(), so the two can be open together if a caller ever needs that.
     */
    static void showRight(Supplier<View> builder) {
        closeRight();
        View card = builder.get();
        Context c = root.getContext();
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(Ui.WRAP, FrameLayout.LayoutParams.MATCH_PARENT, Gravity.END);
        lp.topMargin = Ui.dp(c, 10);
        lp.bottomMargin = Ui.dp(c, 10);
        lp.rightMargin = Ui.dp(c, 10);
        root.addView(card, lp);
        currentRight = card;
    }

    /** A titled, full-height right-edge card (max 220dp wide, per the design notes). × calls closeRight(). */
    static View rightCard(String title, View body, Runnable onClose) {
        Context c = ctx();
        LinearLayout outer = Ui.col(c);
        outer.setBackground(Ui.card(c, Ui.panel(c), 14, true));
        outer.setPadding(Ui.dp(c, 14), Ui.dp(c, 12), Ui.dp(c, 14), Ui.dp(c, 14));
        outer.setLayoutParams(new FrameLayout.LayoutParams(Ui.dp(c, 220), FrameLayout.LayoutParams.MATCH_PARENT));

        LinearLayout head = Ui.row(c);
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView t = Ui.text(c, title, 16, Ui.text(c), true);
        head.addView(t, new LinearLayout.LayoutParams(0, Ui.WRAP, 1));
        head.addView(closeIcon(c, onClose, PanelsClose.RIGHT));
        outer.addView(head);

        android.widget.ScrollView scroll = new android.widget.ScrollView(c);
        scroll.addView(body, new LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP));
        outer.addView(scroll, new LinearLayout.LayoutParams(Ui.MATCH, 0, 1) {{ topMargin = Ui.dp(c, 10); }});

        return outer;
    }

    /** A titled card with a × close button, w/h in dp. × calls close(). */
    static View panel(String title, View body, int w, int h) {
        return panel(title, body, w, h, null);
    }

    /** onClose, if given, runs instead of the default close() when × is tapped. */
    static View panel(String title, View body, int w, int h, Runnable onClose) {
        Context c = ctx();
        LinearLayout outer = Ui.col(c);
        outer.setBackground(Ui.card(c, Ui.panel(c), 14, true));
        outer.setPadding(Ui.dp(c, 16), Ui.dp(c, 12), Ui.dp(c, 16), Ui.dp(c, 16));
        outer.setLayoutParams(new FrameLayout.LayoutParams(Ui.dp(c, w), h > 0 ? Ui.dp(c, h) : Ui.WRAP));

        LinearLayout head = Ui.row(c);
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView t = Ui.text(c, title, 17, Ui.text(c), true);
        head.addView(t, new LinearLayout.LayoutParams(0, Ui.WRAP, 1));
        head.addView(closeIcon(c, onClose, PanelsClose.SCRIM));
        outer.addView(head);

        android.widget.ScrollView scroll = new android.widget.ScrollView(c);
        scroll.addView(body, new LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP));
        outer.addView(scroll, Ui.top(c, 10));

        return outer;
    }

    private enum PanelsClose {SCRIM, RIGHT}

    /** The × itself, with the shared 8-second countdown ring behind it (design notes, 14/12/2026). */
    private static View closeIcon(Context c, Runnable onClose, PanelsClose which) {
        FrameLayout wrap = new FrameLayout(c);
        int size = Ui.dp(c, 28);
        AutoCloseRing ring = new AutoCloseRing(c);
        wrap.addView(ring, new FrameLayout.LayoutParams(size, size, Gravity.CENTER));
        TextView x = Ui.text(c, "✕", 16, Ui.sub(c), false);
        x.setGravity(Gravity.CENTER);
        x.setWidth(size);
        x.setHeight(size);
        x.setOnClickListener(v -> {
            if (onClose != null) onClose.run();
            else if (which == PanelsClose.RIGHT) closeRight();
            else close();
        });
        wrap.addView(x, new FrameLayout.LayoutParams(size, size, Gravity.CENTER));
        return wrap;
    }
}
