package com.carbox.joolzcar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.location.Location;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

/** Needs Robolectric only for Context (Prefs wraps SharedPreferences) — the distance/time math itself is
 * plain Java. Checked here because a bug would silently log the wrong distance or elapsed time on the box. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33)
public class TripTest {
    @Before
    public void setUp() {
        Prefs.init(RuntimeEnvironment.getApplication());
        Trip.setBusiness(false);
        Trip.reset();
    }

    private static Location at(double lat, double lon, float speedKmh) {
        Location l = new Location("test");
        l.setLatitude(lat);
        l.setLongitude(lon);
        l.setSpeed(speedKmh / 3.6f); // Location.setSpeed is m/s
        return l;
    }

    @Test
    public void firstFixEstablishesPositionWithoutAddingDistance() {
        Trip.onLocation(at(-26.2041, 28.0473, 40));
        assertEquals(0f, Trip.meters(), 0.01f);
    }

    @Test
    public void accumulatesRealMovementBetweenFixes() {
        Trip.onLocation(at(-26.2041, 28.0473, 40));
        Trip.onLocation(at(-26.2050, 28.0473, 40)); // ~0.0009 deg north, ~100m
        assertTrue("expected roughly 90-110m, got " + Trip.meters(), Trip.meters() > 80f && Trip.meters() < 120f);
    }

    @Test
    public void ignoresParkedGpsJitter() {
        Trip.onLocation(at(-26.2041, 28.0473, 40));
        Trip.onLocation(at(-26.2042, 28.0474, 2)); // under the 1.0 m/s moving threshold — a parked car's jitter
        assertEquals(0f, Trip.meters(), 0.01f);
    }

    @Test
    public void dropsImplausibleJumps() {
        Trip.onLocation(at(-26.2041, 28.0473, 40));
        Trip.onLocation(at(-27.0, 28.0473, 40)); // ~88km in one fix — a cold-fix/tunnel-exit jump, not real driving
        assertEquals(0f, Trip.meters(), 0.01f);
    }

    @Test
    public void resetZeroesBothModesIndependently() {
        Trip.onLocation(at(-26.2041, 28.0473, 40));
        Trip.onLocation(at(-26.2050, 28.0473, 40));
        assertTrue(Trip.meters() > 0);
        Trip.reset();
        assertEquals(0f, Trip.meters(), 0.01f);

        Trip.setBusiness(true);
        assertEquals(0f, Trip.meters(), 0.01f); // business trip is a separate counter, untouched by the above
    }
}
