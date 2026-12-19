package com.carbox.joolzcar;

import android.location.Location;

/**
 * The current-trip distance/time shown in small text at the top of the map (design notes, 13-14/12/2026):
 * Personal (default) or Business, with a Logbook and a Reset trip side by side when tapped. Distance is
 * accumulated from GPS fixes while actually moving (a parked car's GPS jitters a few metres on its own,
 * which would otherwise add up over a long stop); time is wall-clock since the trip's last reset. Both
 * persist across restarts so a trip isn't lost if the box loses power mid-drive — only Reset trip clears it.
 *
 * Logbook itself (the saved list of past trips) isn't built yet — Reset trip just starts a fresh one for now.
 */
final class Trip {
    private static Location last;

    private Trip() {
    }

    static boolean business() {
        return Prefs.flag("trip_business", false);
    }

    static void setBusiness(boolean business) {
        Prefs.put("trip_business", business);
    }

    private static String distKey() {
        return business() ? "trip_business_m" : "trip_personal_m";
    }

    private static String startKey() {
        return business() ? "trip_business_start" : "trip_personal_start";
    }

    static float meters() {
        return Prefs.flt(distKey(), 0f);
    }

    static long startedAt() {
        long s = Prefs.lng(startKey(), 0L);
        if (s == 0L) {
            s = System.currentTimeMillis();
            Prefs.put(startKey(), s);
        }
        return s;
    }

    /** Call on every GPS fix while driving — adds the distance moved since the last fix. */
    static void onLocation(Location loc) {
        startedAt(); // make sure a start time exists even before the first real movement
        if (last != null && loc.getSpeed() > 1.0f) { // ignore a parked car's GPS jitter
            float meters = last.distanceTo(loc);
            if (meters > 0 && meters < 500) { // drop obvious GPS jumps (tunnel exits, cold fixes)
                Prefs.put(distKey(), meters() + meters);
            }
        }
        last = loc;
    }

    /** "Reset trip" — starts a fresh trip in the currently selected mode (Logbook isn't built yet). */
    static void reset() {
        Prefs.put(distKey(), 0f);
        Prefs.put(startKey(), System.currentTimeMillis());
        last = null;
    }

    static String km() {
        float km = meters() / 1000f;
        return km < 10 ? String.format("%.1f km", km) : String.format("%.0f km", km);
    }

    static String elapsed() {
        long ms = System.currentTimeMillis() - startedAt();
        long mins = Math.max(0, ms / 60000);
        long h = mins / 60, m = mins % 60;
        return h > 0 ? h + "h " + m + "m" : m + "m";
    }
}
