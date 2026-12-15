package com.carbox.joolzcar;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;
import android.view.MotionEvent;
import android.view.View;

import com.google.android.gms.maps.model.LatLng;

/**
 * The home screen's compass ring (design notes, 13-14/12/2026): a faint border right at the screen edge,
 * N E S W at the clock 12/3/6/9 positions (amber once lit, see below), a plain tick at each of the other
 * 8 clock hours, and a small Qibla marker — the whole ring turns with the car's heading when heading-up
 * is on, so N always points the way the car is actually facing. The same 12 marks double as a seconds
 * indicator: starting from N, one more lights amber every 5 seconds and they all go dark together at the
 * top of the next minute, rather than a separate seconds ring (his call, 14/12/2026).
 *
 * Purely decorative — never intercepts a touch, so it can sit on top of the map and under the tab bar,
 * tool columns and gear/pin icons without affecting any of them.
 */
final class CompassBorder extends View {
    private static final String[] LETTERS = {"N", null, null, "E", null, null, "S", null, null, "W", null, null};
    private static final double KAABA_LAT = 21.4225, KAABA_LNG = 39.8262;

    private MapTab map; // read-only: current heading and last fix

    private final Paint borderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint tickPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint litPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint letterPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint qiblaPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final Handler clock = new Handler(Looper.getMainLooper());
    private final Runnable everySecond = this::tickNow;

    CompassBorder(Context c) {
        super(c);
        setWillNotDraw(false);

        borderPaint.setStyle(Paint.Style.STROKE);
        borderPaint.setStrokeWidth(Ui.dp(c, 1));
        borderPaint.setColor(Ui.border(c));

        tickPaint.setStyle(Paint.Style.STROKE);
        tickPaint.setStrokeWidth(Ui.dp(c, 2));
        tickPaint.setColor(Ui.sub(c));

        litPaint.setStyle(Paint.Style.STROKE);
        litPaint.setStrokeWidth(Ui.dp(c, 2));
        litPaint.setColor(Ui.accent(c));

        letterPaint.setTextSize(Ui.dp(c, 11));
        letterPaint.setTextAlign(Paint.Align.CENTER);
        letterPaint.setTypeface(Typeface.DEFAULT_BOLD);

        qiblaPaint.setTextSize(Ui.dp(c, 15));
        qiblaPaint.setTextAlign(Paint.Align.CENTER);
    }

    /** Call once, right after construction — gives the ring something to read heading and location from. */
    void attach(MapTab m) {
        this.map = m;
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        clock.post(everySecond);
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        clock.removeCallbacks(everySecond);
    }

    private void tickNow() {
        invalidate();
        clock.postDelayed(everySecond, 1000);
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        return false; // decorative only — never steals a touch from the map or buttons beneath/above it
    }

    @Override
    protected void onDraw(Canvas c) {
        super.onDraw(c);
        int w = getWidth(), h = getHeight();
        if (w == 0 || h == 0) return;

        float inset = Ui.dp(getContext(), 6);
        rect.set(inset, inset, w - inset, h - inset);
        c.drawRoundRect(rect, Ui.dp(getContext(), 10), Ui.dp(getContext(), 10), borderPaint);

        float cx = w / 2f, cy = h / 2f;
        float heading = map != null ? map.bearing() : 0f;
        int litUpTo = (int) ((System.currentTimeMillis() / 1000 % 60) / 5); // 0..11 — this minute's progress

        for (int i = 0; i < 12; i++) {
            float angle = i * 30f - heading; // 0deg = up (N), clockwise; the whole ring turns with heading
            float[] p = edgePoint(cx, cy, w, h, inset, angle);
            boolean lit = i <= litUpTo;
            String letter = LETTERS[i];
            if (letter != null) {
                letterPaint.setColor(lit ? litPaint.getColor() : tickPaint.getColor());
                c.drawText(letter, p[0], p[1] + letterPaint.getTextSize() / 3, letterPaint);
            } else {
                drawTick(c, cx, cy, p[0], p[1], lit ? litPaint : tickPaint);
            }
        }

        LatLng here = map != null ? map.currentLocation() : null;
        if (here != null) {
            float qiblaAngle = (float) qiblaBearing(here) - heading;
            float[] q = edgePoint(cx, cy, w, h, inset, qiblaAngle);
            qiblaPaint.setColor(Ui.accent(getContext()));
            c.drawText("🕋", q[0], q[1] + qiblaPaint.getTextSize() / 3, qiblaPaint); // 🕋
        }
    }

    private void drawTick(Canvas c, float cx, float cy, float edgeX, float edgeY, Paint p) {
        float dx = edgeX - cx, dy = edgeY - cy;
        float len = (float) Math.hypot(dx, dy);
        if (len == 0) return;
        float ux = dx / len, uy = dy / len;
        float tickLen = Ui.dp(getContext(), 7);
        c.drawLine(edgeX - ux * tickLen, edgeY - uy * tickLen, edgeX, edgeY, p);
    }

    /** Projects a clock angle (0 = up/N, clockwise) onto the rounded-rect border — so every mark sits right
     * at the screen edge on this 800x480 box, not on a circle that would cut the corners short. */
    private float[] edgePoint(float cx, float cy, float w, float h, float inset, float angleDeg) {
        double rad = Math.toRadians(angleDeg);
        double dx = Math.sin(rad), dy = -Math.cos(rad);
        float halfW = w / 2f - inset, halfH = h / 2f - inset;
        double scale = Math.abs(dx) * halfH > Math.abs(dy) * halfW ? halfW / Math.abs(dx) : halfH / Math.abs(dy);
        return new float[]{(float) (cx + dx * scale), (float) (cy + dy * scale)};
    }

    /** Great-circle initial bearing from here to the Kaaba, 0-360, standard formula. */
    private static double qiblaBearing(LatLng from) {
        double lat1 = Math.toRadians(from.latitude), lon1 = Math.toRadians(from.longitude);
        double lat2 = Math.toRadians(KAABA_LAT), lon2 = Math.toRadians(KAABA_LNG);
        double dLon = lon2 - lon1;
        double y = Math.sin(dLon) * Math.cos(lat2);
        double x = Math.cos(lat1) * Math.sin(lat2) - Math.sin(lat1) * Math.cos(lat2) * Math.cos(dLon);
        return (Math.toDegrees(Math.atan2(y, x)) + 360) % 360;
    }
}
