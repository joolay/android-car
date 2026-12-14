package com.carbox.launcher;

import android.content.Context;
import android.graphics.PixelFormat;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

/**
 * A small card at the top of the screen for anything that takes a while, so you can see it is still working.
 * Drawn over other apps when that is allowed, otherwise on the launcher. Safe to call from any thread.
 */
final class Progress {
    private static View card;
    private static TextView label;
    private static ProgressBar bar;
    private static boolean window; // shown as its own window (over other apps)

    private Progress() {
    }

    /** percent 0..100, or -1 when there is no telling how long it takes. */
    static void show(Context c, String title, int percent) {
        final Context app = c.getApplicationContext();
        Ui.ui.post(() -> {
            try {
                if (card == null) add(app);
                if (card == null) return; // nowhere to draw it yet
                label.setText(percent < 0 ? title + "…" : title + " · " + percent + "%");
                bar.setIndeterminate(percent < 0);
                if (percent >= 0) bar.setProgress(percent);
            } catch (Exception e) {
                Trace.event(app, "progress card: " + e);
            }
        });
    }

    static void hide() {
        Ui.ui.post(() -> {
            if (card == null) return;
            try {
                if (window) ((WindowManager) card.getContext().getSystemService(Context.WINDOW_SERVICE)).removeView(card);
                else ((ViewGroup) card.getParent()).removeView(card);
            } catch (Exception ignored) {
            }
            card = null;
        });
    }

    private static void add(Context app) {
        window = BackButtonService.overlay(app);
        Context c = window ? app : MainActivity.I;
        if (c == null) return;
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setBackground(Ui.round(0xF217171A, 14));
        l.setPadding(Ui.u(16), Ui.u(12), Ui.u(16), Ui.u(10));
        label = Ui.text(c, "", 15, 0xFFFAFAF9, true);
        l.addView(label);
        bar = new ProgressBar(c, null, android.R.attr.progressBarStyleHorizontal);
        bar.setMax(100);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(-1, Ui.u(8));
        blp.topMargin = Ui.u(8);
        l.addView(bar, blp);
        if (window) {
            WindowManager.LayoutParams lp = new WindowManager.LayoutParams(Ui.u(320), -2,
                    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
                    PixelFormat.TRANSLUCENT);
            lp.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
            lp.y = Ui.u(10);
            ((WindowManager) app.getSystemService(Context.WINDOW_SERVICE)).addView(l, lp);
        } else {
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(Ui.u(320), -2, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
            lp.topMargin = Ui.u(10);
            MainActivity.I.addContentView(l, lp);
        }
        card = l;
    }
}
