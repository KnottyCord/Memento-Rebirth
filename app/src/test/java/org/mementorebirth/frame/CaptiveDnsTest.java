package org.mementorebirth.frame;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

import java.io.ByteArrayOutputStream;
import java.util.Arrays;

public class CaptiveDnsTest {
    private static final byte[] IP = {(byte) 192, (byte) 168, 43, 1};

    private static byte[] query(String name, int type) {
        ByteArrayOutputStream q = new ByteArrayOutputStream();
        q.write(0xab); q.write(0xcd); q.write(1); q.write(0);  // id, recursion desired
        q.write(0); q.write(1);
        for (int i = 0; i < 6; i++) q.write(0);
        for (String l : name.split("\\.")) { q.write(l.length()); q.write(l.getBytes(), 0, l.length()); }
        q.write(0); q.write(0); q.write(type); q.write(0); q.write(1);
        return q.toByteArray();
    }

    @Test
    public void everyNameIsTheFrame() {
        byte[] q = query("connectivitycheck.gstatic.com", 1);
        byte[] r = CaptiveDns.reply(q, q.length, IP);
        assertEquals((byte) 0xab, r[0]);
        assertEquals(1, r[7]);  // one answer
        assertArrayEquals(IP, Arrays.copyOfRange(r, r.length - 4, r.length));
        assertEquals(q.length + 16, r.length);
    }

    @Test
    public void otherTypesGetNoAnswerAndJunkIsIgnored() {
        byte[] q = query("captive.apple.com", 28);  // AAAA
        byte[] r = CaptiveDns.reply(q, q.length, IP);
        assertEquals(0, r[7]);
        assertEquals(q.length, r.length);
        assertNull(CaptiveDns.reply(q, 20, IP));  // cut short
        q[2] |= 0x80;
        assertNull(CaptiveDns.reply(q, q.length, IP));  // a response, not a question
    }
}
