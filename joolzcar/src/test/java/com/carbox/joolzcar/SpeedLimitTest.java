package com.carbox.joolzcar;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** Plain JUnit (no Robolectric needed — parse() touches no Android API) for the Overpass maxspeed tag
 * parsing, since a wrong reading here would silently show the wrong limit on the road. */
public class SpeedLimitTest {
    @Test
    public void plainKmh() {
        assertEquals(60, SpeedLimit.parse("60"));
        assertEquals(120, SpeedLimit.parse("120"));
    }

    @Test
    public void mphConverted() {
        assertEquals(97, SpeedLimit.parse("60 mph")); // 60 * 1.609 rounded
    }

    @Test
    public void zaImplicitLimits() {
        assertEquals(60, SpeedLimit.parse("ZA:urban"));
        assertEquals(100, SpeedLimit.parse("ZA:rural"));
    }

    @Test
    public void otherCountryUrbanDefaultsTo50() {
        assertEquals(50, SpeedLimit.parse("GB:urban"));
    }

    @Test
    public void motorwayTag() {
        assertEquals(120, SpeedLimit.parse("ZA:motorway"));
    }

    @Test
    public void blankOrJunkIsUnknown() {
        assertEquals(0, SpeedLimit.parse(""));
        assertEquals(0, SpeedLimit.parse(null));
        assertEquals(0, SpeedLimit.parse("signals"));
    }
}
