package org.mementorebirth.frame;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class UpdaterTest {
    @Test
    public void comparesVersionsAsNumbers() {
        assertEquals(1, Updater.compare("1.10", "1.9"));
        assertEquals(0, Updater.compare("1.0", "1"));
        assertEquals(-1, Updater.compare("1.0", "1.0.1"));
        assertEquals(1, Updater.compare("2.0-beta", "1.9"));
    }
}
