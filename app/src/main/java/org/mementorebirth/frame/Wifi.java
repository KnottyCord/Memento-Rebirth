package org.mementorebirth.frame;

import android.content.Context;
import android.net.wifi.ScanResult;
import android.net.wifi.SupplicantState;
import android.net.wifi.WifiConfiguration;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.os.SystemClock;
import android.util.Log;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Wi-Fi: the current network, searching and switching networks from the web page, the stock
 * app's WifiSetup.txt rescue from a USB key, and a hotspot of its own when no Wi-Fi works.
 */
final class Wifi implements Runnable {
    static final File USB = new File("/storage/external_storage");
    static final String AP_SSID = "Memento-Rebirth";
    static final String AP_IP = "192.168.43.1";  // Android 4.4's hotspot address
    // ponytail: fixed timings; 2 min covers a slow router after a power cut
    private static final long NO_WIFI_MS = 120000, AP_RETRY_MS = 600000, JOIN_MS = 60000;

    private final Context c;
    private final WifiManager wm;
    private final Config cfg;
    private volatile long lastConnected = SystemClock.elapsedRealtime(), apSince;
    private volatile boolean apOn, joining;
    private volatile List<ScanResult> lastScan = new ArrayList<>();  // the hotspot can't search: show what was around before
    volatile String joinResult = "";  // ok / failed:<ssid>, shown on the page
    private volatile String joined;
    private volatile long joinedUntil;

    /** The network just joined, for two minutes (the frame then says so with its new code), else null. */
    String joinedRecently() { return SystemClock.elapsedRealtime() < joinedUntil ? joined : null; }

    Wifi(Context c, Config cfg) {
        this.c = c;
        this.cfg = cfg;
        wm = (WifiManager) c.getSystemService(Context.WIFI_SERVICE);
    }

    void start() {
        apOn = apState() == AP_ENABLED;  // the app restarted (update) while the hotspot was on
        apSince = SystemClock.elapsedRealtime();
        Thread t = new Thread(this, "wifi");
        t.setDaemon(true);
        t.start();
    }

    boolean hotspotOn() { return apOn; }

    /** Name of the network the frame is on, or null. */
    String ssid() {
        WifiInfo i = wm.getConnectionInfo();
        if (i == null || i.getIpAddress() == 0 || i.getSupplicantState() != SupplicantState.COMPLETED) return null;
        String s = i.getSSID();
        return s != null && s.startsWith("\"") && s.endsWith("\"") ? s.substring(1, s.length() - 1) : s;
    }

    /** Signal 0 to 4. */
    int level() {
        WifiInfo i = wm.getConnectionInfo();
        return i == null ? 0 : WifiManager.calculateSignalLevel(i.getRssi(), 5);
    }

    void scan() { wm.startScan(); }

    /** Networks in range, strongest first, one entry per name. */
    List<ScanResult> networks() {
        List<ScanResult> all = wm.getScanResults();
        if (all != null && !all.isEmpty()) lastScan = all;
        else all = lastScan;
        Map<String, ScanResult> best = new HashMap<>();
        if (all != null) for (ScanResult r : all) {
            if (r.SSID == null || r.SSID.isEmpty() || r.SSID.equals(AP_SSID)) continue;
            ScanResult b = best.get(r.SSID);
            if (b == null || r.level > b.level) best.put(r.SSID, r);
        }
        List<ScanResult> out = new ArrayList<>(best.values());
        Collections.sort(out, new Comparator<ScanResult>() {
            @Override
            public int compare(ScanResult a, ScanResult b) { return b.level - a.level; }
        });
        return out;
    }

    static boolean secure(ScanResult r) {
        return r.capabilities.contains("WPA") || r.capabilities.contains("WEP");
    }

    /**
     * Moves the frame to another network. If it does not connect within a minute (wrong
     * password), the frame goes back to the network it was on. Runs in the background.
     */
    void join(final String ssid, final String password) {
        if (joining) return;
        joining = true;
        joinResult = "";
        new Thread("wifi-join") {
            @Override
            public void run() {
                try {
                    if (apOn) setHotspot(false);
                    WifiInfo before = wm.getConnectionInfo();
                    int previous = before == null ? -1 : before.getNetworkId();
                    if (!wm.isWifiEnabled()) wm.setWifiEnabled(true);
                    waitFor(15000, new Check() { public boolean ok() { return wm.isWifiEnabled(); } });
                    int id = add(ssid, password);
                    if (id < 0) {
                        joinResult = "failed:" + ssid;
                        return;
                    }
                    wm.enableNetwork(id, true);
                    boolean ok = waitFor(JOIN_MS, new Check() { public boolean ok() { return ssid.equals(ssid()); } });
                    if (ok) {
                        wm.saveConfiguration();
                        joinResult = "ok";
                        joined = ssid;
                        joinedUntil = SystemClock.elapsedRealtime() + 120000;
                        // The phone's setup page closes when the hotspot goes: the new code opens the frame.
                        if (c instanceof MainActivity) ((MainActivity) c).showInfo(120000);
                        lastConnected = SystemClock.elapsedRealtime();
                    } else {
                        wm.removeNetwork(id);
                        if (previous >= 0) wm.enableNetwork(previous, true);
                        wm.saveConfiguration();
                        joinResult = "failed:" + ssid;
                    }
                    Log.i(MainActivity.TAG, "Wi-Fi join " + ssid + ": " + joinResult);
                } finally {
                    joining = false;
                }
            }
        }.start();
    }

    /** Adds (or replaces) a saved network; returns its id, or -1. */
    private int add(String ssid, String password) {
        String quoted = "\"" + ssid + "\"";
        List<WifiConfiguration> saved = wm.getConfiguredNetworks();
        if (saved != null) for (WifiConfiguration w : saved) if (quoted.equals(w.SSID)) wm.removeNetwork(w.networkId);
        WifiConfiguration w = new WifiConfiguration();
        w.SSID = quoted;
        if (password.isEmpty()) w.allowedKeyManagement.set(WifiConfiguration.KeyMgmt.NONE);
        else w.preSharedKey = "\"" + password + "\"";
        return wm.addNetwork(w);
    }

    /** Every 10 s: hotspot after 2 minutes without Wi-Fi; from the hotspot, retry Wi-Fi every 10 minutes. */
    @Override
    public void run() {
        while (true) {
            try {
                Thread.sleep(10000);
                long now = SystemClock.elapsedRealtime();
                String on = ssid();
                if (on != null) {
                    lastConnected = now;
                    String ip = MainActivity.ipAddress();  // routers usually give the frame the same one again
                    if (ip != null && !ip.equals(cfg.lastIp(on))) cfg.edit().putString("ip:" + on, ip).apply();
                }
                if (joining) continue;
                // Turning the hotspot on switches Wi-Fi off, and Android remembers that across restarts.
                if (!apOn && !wm.isWifiEnabled() && apState() != AP_ENABLED) wm.setWifiEnabled(true);
                if (!apOn && now - lastConnected > NO_WIFI_MS) {
                    Log.i(MainActivity.TAG, "no Wi-Fi for 2 minutes: hotspot");
                    setHotspot(true);
                } else if (apOn && now - apSince > AP_RETRY_MS && !hotspotHasClients() && hasSavedNetworks()) {
                    Log.i(MainActivity.TAG, "hotspot: trying Wi-Fi again");
                    setHotspot(false);
                    lastConnected = SystemClock.elapsedRealtime();  // two minutes to connect before the hotspot returns
                }
            } catch (InterruptedException e) {
                return;
            } catch (Exception e) {
                Log.w(MainActivity.TAG, "wifi", e);
            }
        }
    }

    private boolean hasSavedNetworks() {
        List<WifiConfiguration> saved = wm.getConfiguredNetworks();
        return saved != null && !saved.isEmpty();
    }

    /** True when a phone is connected to the hotspot (so it is not switched off under it). */
    private static boolean hotspotHasClients() {
        try {
            BufferedReader r = new BufferedReader(new FileReader("/proc/net/arp"));
            try {
                for (String l; (l = r.readLine()) != null; ) {
                    String[] p = l.trim().split("\\s+");
                    if (p.length >= 3 && p[0].startsWith("192.168.43.") && "0x2".equals(p[2])) return true;
                }
            } finally {
                r.close();
            }
        } catch (IOException ignored) {
            // no table: no clients
        }
        return false;
    }

    /** Android 4.4's hidden setWifiApEnabled; the frame's Wi-Fi chip does hotspots (GUIDE.md, Hidden USB commands of the stock app: WifiHost.txt). */
    synchronized void setHotspot(boolean on) {
        try {
            if (on) {
                networks();  // remember what is around: the setup page lists it
                wm.setWifiEnabled(false);
                waitFor(15000, new Check() { public boolean ok() { return wm.getWifiState() == WifiManager.WIFI_STATE_DISABLED; } });
                WifiConfiguration ap = new WifiConfiguration();
                ap.SSID = AP_SSID;
                if (cfg.hotspotOpen()) {
                    ap.allowedKeyManagement.set(WifiConfiguration.KeyMgmt.NONE);
                } else {
                    ap.preSharedKey = cfg.hotspotPassword();
                    ap.allowedKeyManagement.set(4);  // KeyMgmt.WPA2_PSK, hidden on 4.4
                }
                ap.allowedAuthAlgorithms.set(WifiConfiguration.AuthAlgorithm.OPEN);
                WifiManager.class.getMethod("setWifiApEnabled", WifiConfiguration.class, boolean.class).invoke(wm, ap, true);
                apSince = SystemClock.elapsedRealtime();
            } else {
                WifiManager.class.getMethod("setWifiApEnabled", WifiConfiguration.class, boolean.class).invoke(wm, null, false);
                // Android 4.4 ignores "Wi-Fi on" while the hotspot is still shutting down: wait for it.
                waitFor(20000, new Check() { public boolean ok() { return apState() == AP_DISABLED || apState() == AP_FAILED; } });
                wm.setWifiEnabled(true);
                waitFor(20000, new Check() { public boolean ok() { return wm.isWifiEnabled(); } });
                if (!wm.isWifiEnabled()) wm.setWifiEnabled(true);  // once more, in case it was still ignored
            }
            apOn = on;
        } catch (Exception e) {
            Log.w(MainActivity.TAG, "hotspot " + on, e);
            wm.setWifiEnabled(true);  // never leave the frame with no Wi-Fi and no hotspot
            lastConnected = SystemClock.elapsedRealtime();
        }
    }

    // WifiManager.WIFI_AP_STATE_* values, hidden on 4.4
    private static final int AP_DISABLED = 11, AP_ENABLED = 13, AP_FAILED = 14;

    private int apState() {
        try {
            return (Integer) WifiManager.class.getMethod("getWifiApState").invoke(wm);
        } catch (Exception e) {
            return AP_FAILED;
        }
    }

    private interface Check { boolean ok(); }

    private static boolean waitFor(long ms, Check c) {
        long end = SystemClock.elapsedRealtime() + ms;
        while (SystemClock.elapsedRealtime() < end) {
            if (c.ok()) return true;
            SystemClock.sleep(1000);
        }
        return c.ok();
    }

    /** Joins the network named in WifiSetup.txt on any USB key; returns its name, or null if nothing to do. */
    String setupFromUsb() {
        File[] keys = USB.listFiles();
        if (keys == null) return null;
        for (File key : keys) {
            File f = new File(key, "WifiSetup.txt");
            if (!f.isFile()) continue;
            try {
                String[] lines = read(f);
                if (lines[0].isEmpty() || lines[0].equals(ssid())) continue;
                join(lines[0], lines[1]);
                return lines[0];
            } catch (IOException e) {
                Log.w(MainActivity.TAG, "WifiSetup.txt", e);
            }
        }
        return null;
    }

    /** First two lines, whole (spaces in a network name are fine), without line endings. */
    static String[] read(File f) throws IOException {
        BufferedReader r = new BufferedReader(new InputStreamReader(new FileInputStream(f), "UTF-8"));
        try {
            String a = r.readLine(), b = r.readLine();
            if (a != null && a.startsWith("﻿")) a = a.substring(1);  // Notepad's byte order mark
            return new String[]{a == null ? "" : a, b == null ? "" : b};
        } finally {
            r.close();
        }
    }
}
