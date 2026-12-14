package org.mementorebirth.frame;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

import org.junit.Test;

public class WeatherTest {
    // The shape of an Open-Meteo answer (values made up).
    private static final String JSON = "{\"current\":{\"time\":\"2026-12-14T14:30\",\"temperature_2m\":-3.6,\"weather_code\":73,\"is_day\":0},"
            + "\"daily\":{\"time\":[\"2026-12-14\",\"2026-12-15\",\"2026-12-16\",\"2026-12-17\"],\"weather_code\":[73,3,61,0],"
            + "\"temperature_2m_max\":[-1.0,2.5,4.0,-6.2],\"temperature_2m_min\":[-8.0,-4.1,1.0,-12.9]}}";

    @Test
    public void parsesNowAndTheNextThreeDays() throws Exception {
        Weather.Now n = Weather.parse(JSON);
        assertEquals(-3.6, n.temp, 0.001);
        assertEquals(73, n.code);
        assertFalse(n.day);
        assertArrayEquals(new String[]{"2026-12-15", "2026-12-16", "2026-12-17"}, n.dates);
        assertArrayEquals(new int[]{3, 61, 0}, n.codes);
        assertEquals(-12.9, n.min[2], 0.001);
    }

    @Test
    public void codesBecomeEffectsIconsAndDegrees() {
        assertEquals(Weather.SNOW, Weather.effect(73));
        assertEquals(Weather.SNOW, Weather.effect(86));
        assertEquals(Weather.RAIN, Weather.effect(61));
        assertEquals(Weather.RAIN, Weather.effect(95));
        assertEquals(Weather.NONE, Weather.effect(3));
        assertEquals(Weather.NONE, Weather.effect(45));
        assertEquals(3, Weather.intensity(75));
        assertEquals(1, Weather.intensity(61));
        assertEquals("clear-day", Weather.icon(0, true));
        assertEquals("clear-night", Weather.icon(0, false));
        assertEquals("snow", Weather.icon(71, true));
        assertEquals("partly-cloudy-night-rain", Weather.icon(81, false));
        assertEquals("thunderstorms-rain", Weather.icon(99, true));
        assertEquals("\u22124\u00b0", Weather.degrees(-3.6, false));
        assertEquals("26\u00b0", Weather.degrees(-3.6, true));
        assertEquals("0\u00b0", Weather.degrees(-0.4, false));
    }
}
