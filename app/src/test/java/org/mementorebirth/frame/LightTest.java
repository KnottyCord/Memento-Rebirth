package org.mementorebirth.frame;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class LightTest {
    private static final int[] CURVE = Config.DEFAULT_CURVE;  // the stock curve on our frame

    @Test
    public void bandsMatchTheStockTable() {
        assertEquals(170, Light.target(20000, CURVE, 0));
        assertEquals(170, Light.target(50000, CURVE, 0));   // brighter than the table: clamped
        assertEquals(100, Light.target(2000, CURVE, 0));
        assertEquals(-255, Light.target(0, CURVE, 0));      // dark: off
    }

    @Test
    public void interpolatesBetweenBands() {
        // 26 lux sits between 20 (-110) and 50 (-10): 20% of the way, as measured on the frame.
        assertEquals(-90, Light.target(26, CURVE, 0));
        assertEquals(75, Light.target(750, CURVE, 0));      // halfway between 500 (65) and 1000 (85)
    }

    @Test
    public void offsetShiftsButNeverTurnsOffOrOverflows() {
        assertEquals(130, Light.target(2000, CURVE, 30));
        assertEquals(180, Light.target(20000, CURVE, 60));  // max 180
        assertEquals(-240, Light.target(1, CURVE, -100));   // dim, not off
        assertEquals(-255, Light.target(0, CURVE, 100));    // still off when dark
    }
}
