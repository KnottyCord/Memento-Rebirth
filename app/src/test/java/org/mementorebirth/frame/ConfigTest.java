package org.mementorebirth.frame;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;

import org.junit.Test;

import java.util.Base64;

public class ConfigTest {
    // Made with the stock app's scheme (AES-256-CBC, PBKDF2-SHA1, UTF-16LE) from a small sample:
    // {"DisplayTime":30,"ShuffleOn":true,"OffThresholdOffset":5,"Brightness":[170,...,-255]}
    private static final String SAMPLE = "HZbO9TJr0fqkxPNMx2O9BPyn4BFK9DjRF0iRl3XURn7pWXiIhTrAfvDynSxdQwN+V3+RAoPY4YrUckzUkKGKkE5rvJv6dQ2J+0QYDw76i8PKdGtgvKCM6RiaRVJflY/UMB4gkGYaDgMF3M0X6/+6hd0welKJm973y8prUjKdiBWQESbRHWfi/R8+Cah/NKqho1x/HsV5Cwh6GsRgDG+z8toU+vee5/g22E5A04W5hvfyOym65wtSghIixLcuToxbTlOPXX3fBZOmAbYtkocf1UNjVJ1w8SYAcYy63HELV+/dSlL51QmUzFAWA0CZ5l1v";

    @Test
    public void decryptsStockSettings() throws Exception {
        String json = Config.decryptStock(Base64.getDecoder().decode(SAMPLE));
        assertEquals("{\"DisplayTime\":30,\"ShuffleOn\":true,\"OffThresholdOffset\":5,"
                + "\"Brightness\":[170,145,100,85,65,50,26,-10,-110,-180,-255]}", json);
    }

    @Test
    public void curveFallsBackWhenMalformed() {
        assertArrayEquals(Config.DEFAULT_CURVE, Config.parseInts("1,2,3", Config.DEFAULT_CURVE));
        assertArrayEquals(Config.DEFAULT_CURVE, Config.parseInts("a,b,c,d,e,f,g,h,i,j,k", Config.DEFAULT_CURVE));
        assertEquals(5, Config.parseInts("5,0,0,0,0,0,0,0,0,0,0", Config.DEFAULT_CURVE)[0]);
    }
}
