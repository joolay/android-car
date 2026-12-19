package com.carbox.joolzcar;

/**
 * Shared state for the 8-second auto-close countdown ring (design notes, 14/12/2026): every pin/x icon on
 * an auto-closing page shows one, filling clockwise from empty to full as the shared timeout approaches,
 * and restarting on any touch. MainActivity owns the actual timer (it already resets it on every touch via
 * dispatchTouchEvent and can pause it for a pinned tab) — this class just publishes that state so any
 * AutoCloseRing can read it without MainActivity having to track each ring instance directly.
 */
final class AutoClose {
    static final long DURATION_MS = 8000;
    private static volatile long lastTouchAt = System.currentTimeMillis();
    private static volatile boolean paused = false; // true while the current tab is pinned, or none is open

    private AutoClose() {
    }

    static void touch() {
        lastTouchAt = System.currentTimeMillis();
    }

    static void setPaused(boolean p) {
        paused = p;
        if (!p) touch();
    }

    /** 0 (just touched) to 1 (about to time out); 0 whenever paused, so rings just show empty. */
    static float progress() {
        if (paused) return 0f;
        long elapsed = System.currentTimeMillis() - lastTouchAt;
        return Math.max(0f, Math.min(1f, elapsed / (float) DURATION_MS));
    }
}
