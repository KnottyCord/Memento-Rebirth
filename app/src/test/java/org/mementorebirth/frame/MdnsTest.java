package org.mementorebirth.frame;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

import org.junit.Test;

import java.io.ByteArrayOutputStream;
import java.util.Arrays;

public class MdnsTest {
    private static final byte[] IP = {(byte) 192, (byte) 168, 1, 51};

    private static byte[] query(String name, int type) {
        ByteArrayOutputStream q = new ByteArrayOutputStream();
        q.write(0x12); q.write(0x34);           // id
        q.write(0); q.write(0);                 // flags: query
        q.write(0); q.write(1);                 // one question
        for (int i = 0; i < 6; i++) q.write(0);
        for (String label : name.split("\\.")) {
            q.write(label.length());
            q.write(label.getBytes(), 0, label.length());
        }
        q.write(0);
        q.write(0); q.write(type);
        q.write(0); q.write(1);
        return q.toByteArray();
    }

    @Test
    public void answersOurNameWithTheFrameAddress() {
        byte[] q = query("Memento-Rebirth.local", 1);  // names are not case sensitive
        byte[] r = Mdns.answer(q, q.length, IP, false);
        assertNotNull(r);
        assertEquals(1, r[7]);                                     // one answer
        assertArrayEquals(IP, Arrays.copyOfRange(r, r.length - 4, r.length));
    }

    @Test
    public void oneShotQueriesGetTheirIdAndQuestionBack() {
        byte[] q = query("memento-rebirth.local", 1);
        byte[] r = Mdns.answer(q, q.length, IP, true);
        assertEquals(0x12, r[0]);
        assertEquals(0x34, r[1]);
        assertEquals(1, r[5]);
    }

    @Test
    public void ignoresOtherNamesTypesAndResponses() {
        byte[] other = query("printer.local", 1);
        assertNull(Mdns.answer(other, other.length, IP, false));
        byte[] aaaa = query("memento-rebirth.local", 28);
        assertNull(Mdns.answer(aaaa, aaaa.length, IP, false));
        byte[] resp = query("memento-rebirth.local", 1);
        resp[2] = (byte) 0x84;
        assertNull(Mdns.answer(resp, resp.length, IP, false));
        assertNull(Mdns.answer(new byte[5], 5, IP, false));
    }
}
