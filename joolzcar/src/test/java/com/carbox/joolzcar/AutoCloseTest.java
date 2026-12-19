package com.carbox.joolzcar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** Plain JUnit (no Robolectric needed — AutoClose touches no Android API) for the shared countdown-ring
 * state, since a wrong read here means every pin/✕ ring on the box shows the wrong thing. */
public class AutoCloseTest {
    @Test
    public void freshlyTouchedIsNearZero() {
        AutoClose.setPaused(false);
        AutoClose.touch();
        assertTrue("just-touched progress should be ~0, was " + AutoClose.progress(), AutoClose.progress() < 0.05f);
    }

    @Test
    public void pausedIsAlwaysZero_evenLongAfterATouch() throws InterruptedException {
        AutoClose.setPaused(false);
        AutoClose.touch();
        Thread.sleep(50);
        AutoClose.setPaused(true);
        assertEquals(0f, AutoClose.progress(), 0f);
    }

    @Test
    public void unpausingCountsAsATouch() {
        AutoClose.setPaused(true);
        AutoClose.setPaused(false); // design: coming off pause restarts the 8s window, doesn't jump to full
        assertTrue(AutoClose.progress() < 0.05f);
    }
}
