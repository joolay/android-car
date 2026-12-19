package com.carbox.joolzcar;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.Handler;
import android.os.Looper;
import android.view.View;

/**
 * The countdown ring drawn behind a pin or × icon (design notes, 14/12/2026): fills clockwise from empty
 * to full as the shared 8-second auto-close timeout approaches, and restarts on any touch. Reads its
 * progress from AutoClose, so it works the same way wherever it's placed — wrap any icon in a FrameLayout
 * with one of these as the first (bottom) child, matched to the icon's size.
 */
final class AutoCloseRing extends View {
    private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF oval = new RectF();
    private final Handler clock = new Handler(Looper.getMainLooper());
    private final Runnable everyTick = this::tick;

    AutoCloseRing(Context c) {
        super(c);
        setWillNotDraw(false);
        track.setStyle(Paint.Style.STROKE);
        track.setStrokeWidth(Ui.dp(c, 2));
        track.setColor(Ui.border(c));
        fill.setStyle(Paint.Style.STROKE);
        fill.setStrokeWidth(Ui.dp(c, 2));
        fill.setStrokeCap(Paint.Cap.ROUND);
        fill.setColor(Ui.accent(c));
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        clock.post(everyTick);
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        clock.removeCallbacks(everyTick);
    }

    private void tick() {
        invalidate();
        clock.postDelayed(everyTick, 150);
    }

    @Override
    public boolean onTouchEvent(android.view.MotionEvent e) {
        return false; // purely decorative — never steals the tap meant for the icon on top of it
    }

    @Override
    protected void onDraw(Canvas c) {
        super.onDraw(c);
        int w = getWidth(), h = getHeight();
        if (w == 0 || h == 0) return;
        float inset = track.getStrokeWidth() / 2f + Ui.dp(getContext(), 1);
        oval.set(inset, inset, w - inset, h - inset);
        c.drawOval(oval, track);
        float sweep = 360f * AutoClose.progress();
        if (sweep > 1f) c.drawArc(oval, -90, sweep, false, fill);
    }
}
