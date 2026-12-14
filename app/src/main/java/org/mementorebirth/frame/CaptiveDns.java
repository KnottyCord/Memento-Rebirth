package org.mementorebirth.frame;

import android.util.Log;

import java.io.ByteArrayOutputStream;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;

/**
 * On the frame's own hotspot, every name points to the frame. A phone that joins checks for
 * internet (connectivitycheck.gstatic.com, captive.apple.com...), lands on our web server, which
 * sends it to the Wi-Fi settings, and the phone opens that page by itself ("Sign in to network").
 * boot.sh sends the hotspot's DNS (port 53) here, and its web traffic (port 80) to the web server,
 * whatever address it goes to; these ports need no root.
 */
final class CaptiveDns extends Thread {
    static final int PORT = 8053;
    // Android takes a private answer (like 192.168.43.1) as "no internet" and never shows the page,
    // so names point to an address reserved for examples (TEST-NET-1); the phone sends it to the
    // frame, its gateway, and boot.sh hands the connection to our web server.
    static final String ANSWER = "192.0.2.1";

    CaptiveDns() {
        super("captive-dns");
        setDaemon(true);
    }

    @Override
    public void run() {
        try {
            DatagramSocket socket = new DatagramSocket(PORT);
            byte[] ip = InetAddress.getByName(ANSWER).getAddress(), buf = new byte[512];
            while (true) {
                DatagramPacket p = new DatagramPacket(buf, buf.length);
                socket.receive(p);
                byte[] reply = reply(buf, p.getLength(), ip);
                Log.i(MainActivity.TAG, "hotspot dns: " + (reply == null ? "ignored" : name(buf)));
                if (reply != null) socket.send(new DatagramPacket(reply, reply.length, p.getAddress(), p.getPort()));
            }
        } catch (Exception e) {
            Log.w(MainActivity.TAG, "captive dns", e);
        }
    }

    /** The name asked, for the log. */
    static String name(byte[] q) {
        StringBuilder s = new StringBuilder();
        for (int at = 12; at < q.length && q[at] > 0; at += 1 + q[at]) {
            if (s.length() > 0) s.append('.');
            s.append(new String(q, at + 1, Math.min(q[at], q.length - at - 1), java.nio.charset.Charset.forName("US-ASCII")));
        }
        return s.toString();
    }

    /** An A question gets {@code ip}; any other type an empty answer (so phones don't wait); junk null. */
    static byte[] reply(byte[] q, int len, byte[] ip) {
        if (len < 12 || (q[2] & 0x80) != 0 || q[4] != 0 || q[5] != 1) return null;
        int at = 12;
        while (at < len && q[at] != 0) {
            if ((q[at] & 0xc0) != 0) return null;  // compressed name in a question: not a real query
            at += 1 + (q[at] & 0xff);
        }
        at += 5;  // the 0 ending the name, type, class
        if (at > len) return null;
        boolean a = q[at - 4] == 0 && q[at - 3] == 1;
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(q[0]); out.write(q[1]);       // same id
        out.write(0x81); out.write(0x80);       // response, no error
        out.write(0); out.write(1);             // the question
        out.write(0); out.write(a ? 1 : 0);     // the answer
        for (int i = 0; i < 4; i++) out.write(0);
        out.write(q, 12, at - 12);
        if (a) {
            out.write(0xc0); out.write(12);     // the name in the question
            out.write(0); out.write(1); out.write(0); out.write(1);  // A, IN
            out.write(0); out.write(0); out.write(0); out.write(0);  // TTL 0: forgotten on the home Wi-Fi
            out.write(0); out.write(4);
            out.write(ip, 0, 4);
        }
        return out.toByteArray();
    }
}
