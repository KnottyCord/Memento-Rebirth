package org.mementorebirth.frame;

import android.content.Context;
import android.net.wifi.WifiManager;
import android.util.Log;

import java.io.ByteArrayOutputStream;
import java.net.DatagramPacket;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.MulticastSocket;
import java.util.Locale;

/**
 * Answers "memento-rebirth.local" on the network (multicast DNS), so phones can open the page
 * by name: Android does not look up short names like "memento-rebirth" through the router.
 * Only A (IPv4) questions for our own name are answered; everything else is ignored.
 */
final class Mdns extends Thread {
    static final String NAME = MainActivity.HOST + ".local";
    private static final int PORT = 5353;
    private final WifiManager.MulticastLock lock;
    private volatile boolean running = true;
    private MulticastSocket socket;

    Mdns(Context c) {
        super("mdns");
        setDaemon(true);
        lock = ((WifiManager) c.getSystemService(Context.WIFI_SERVICE)).createMulticastLock("mdns");
        lock.setReferenceCounted(false);
    }

    void shutdown() {
        running = false;
        if (socket != null) socket.close();
        lock.release();
    }

    @Override
    public void run() {
        InetAddress group;
        try {
            group = InetAddress.getByName("224.0.0.251");
        } catch (Exception e) {
            return;
        }
        while (running) {
            try {
                lock.acquire();
                socket = new MulticastSocket(null);
                socket.setReuseAddress(true);
                socket.bind(new InetSocketAddress(PORT));
                socket.joinGroup(group);
                byte[] buf = new byte[1500];
                while (running) {
                    DatagramPacket p = new DatagramPacket(buf, buf.length);
                    socket.receive(p);
                    String ip = MainActivity.ipAddress();
                    if (ip == null) continue;
                    byte[] reply = answer(buf, p.getLength(), InetAddress.getByName(ip).getAddress(), p.getPort() != PORT);
                    if (reply == null) continue;
                    // Normal mDNS clients get a multicast answer; one-shot queries (other source port) a direct one.
                    if (p.getPort() == PORT) socket.send(new DatagramPacket(reply, reply.length, group, PORT));
                    else socket.send(new DatagramPacket(reply, reply.length, p.getAddress(), p.getPort()));
                }
            } catch (Exception e) {
                if (!running) return;
                Log.w(MainActivity.TAG, "mdns", e);
                if (socket != null) socket.close();
                try {
                    Thread.sleep(10000);  // Wi-Fi changed or not up yet: try again
                } catch (InterruptedException ie) {
                    return;
                }
            }
        }
    }

    /** The reply to a query that asks for our name's IPv4 address, or null. */
    static byte[] answer(byte[] q, int len, byte[] ip, boolean legacy) {
        if (len < 12 || (q[2] & 0x80) != 0) return null;  // too short, or itself a response
        int questions = ((q[4] & 0xff) << 8) | (q[5] & 0xff);
        int at = 12;
        for (int i = 0; i < questions; i++) {
            StringBuilder name = new StringBuilder();
            int start = at;
            while (at < len && q[at] != 0) {
                int l = q[at] & 0xff;
                if (l > 63 || at + 1 + l > len) return null;  // compressed or broken: not for us
                if (name.length() > 0) name.append('.');
                name.append(new String(q, at + 1, l, java.nio.charset.Charset.forName("US-ASCII")));
                at += 1 + l;
            }
            at++;
            if (at + 4 > len) return null;
            int type = ((q[at] & 0xff) << 8) | (q[at + 1] & 0xff);
            at += 4;
            if (!name.toString().toLowerCase(Locale.US).equals(NAME) || (type != 1 && type != 255)) continue;
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            out.write(legacy ? q[0] : 0);  // a one-shot query gets its own ID back
            out.write(legacy ? q[1] : 0);
            out.write(0x84);  // response, authoritative
            out.write(0);
            out.write(0); out.write(legacy ? 1 : 0);  // the question again for one-shot queries
            out.write(0); out.write(1);               // one answer
            out.write(0); out.write(0); out.write(0); out.write(0);
            if (legacy) {
                out.write(q, start, at - start);
            }
            out.write(q, start, at - 4 - start);      // the name, as asked
            out.write(0); out.write(1);               // type A
            out.write(legacy ? 0 : 0x80); out.write(1);  // class IN (cache flush for multicast)
            out.write(0); out.write(0); out.write(0); out.write(120);  // valid 2 minutes
            out.write(0); out.write(4);
            out.write(ip, 0, 4);
            return out.toByteArray();
        }
        return null;
    }
}
