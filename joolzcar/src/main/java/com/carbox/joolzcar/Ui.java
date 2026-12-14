package com.carbox.joolzcar;

import android.content.Context;
import android.content.res.Resources;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Small view-building and layout helpers; theme colours. No XML layouts, plain Java views throughout. */
final class Ui {
    static final Handler ui = new Handler(Looper.getMainLooper());
    static final int WRAP = LinearLayout.LayoutParams.WRAP_CONTENT;
    static final int MATCH = LinearLayout.LayoutParams.MATCH_PARENT;

    private Ui() {
    }

    static int color(Context c, int resId) {
        return c.getResources().getColor(resId, c.getTheme());
    }

    static int bg(Context c) {
        return color(c, R.color.bg);
    }

    static int panel(Context c) {
        return color(c, R.color.panel);
    }

    static int panel2(Context c) {
        return color(c, R.color.panel2);
    }

    static int text(Context c) {
        return color(c, R.color.text);
    }

    static int sub(Context c) {
        return color(c, R.color.sub);
    }

    static int accent(Context c) {
        return color(c, R.color.accent);
    }

    static int border(Context c) {
        return color(c, R.color.border);
    }

    static int dp(Context c, float v) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, c.getResources().getDisplayMetrics());
    }

    static LinearLayout col(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    static LinearLayout row(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.HORIZONTAL);
        return l;
    }

    static View gap(Context c, int dp, float weight) {
        View v = new View(c);
        LinearLayout.LayoutParams p = weight > 0 ? new LinearLayout.LayoutParams(0, 0, weight) : new LinearLayout.LayoutParams(dp(c, dp), dp(c, dp));
        v.setLayoutParams(p);
        return v;
    }

    static LinearLayout.LayoutParams top(Context c, float dp) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(MATCH, WRAP);
        p.topMargin = dp(c, dp);
        return p;
    }

    static TextView text(Context c, CharSequence s, float sp, int color, boolean bold) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(t.getTypeface(), android.graphics.Typeface.BOLD);
        return t;
    }

    /** Rounded card background. */
    static GradientDrawable card(Context c, int fill, float radiusDp, boolean stroke) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fill);
        d.setCornerRadius(dp(c, radiusDp));
        if (stroke) d.setStroke(Math.max(1, dp(c, 1)), border(c));
        return d;
    }

    static View button(Context c, String label, boolean primary, Runnable click) {
        TextView b = new TextView(c);
        b.setText(label);
        b.setGravity(Gravity.CENTER);
        b.setTextSize(14);
        b.setPadding(dp(c, 14), dp(c, 10), dp(c, 14), dp(c, 10));
        b.setTextColor(primary ? Color.WHITE : text(c));
        b.setBackground(card(c, primary ? accent(c) : panel2(c), 10, !primary));
        b.setOnClickListener(v -> click.run());
        return b;
    }

    static boolean dark(Context c) {
        int mode = c.getResources().getConfiguration().uiMode & android.content.res.Configuration.UI_MODE_NIGHT_MASK;
        return mode == android.content.res.Configuration.UI_MODE_NIGHT_YES;
    }
}
