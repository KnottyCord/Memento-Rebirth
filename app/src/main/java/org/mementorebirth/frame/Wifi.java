package org.mementorebirth.frame;

import android.content.Context;
import android.net.wifi.WifiConfiguration;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.util.Log;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.util.List;

/**
 * Wi-Fi rescue from a USB key, the stock app's WifiSetup.txt (doc 2): line 1 the network name,
 * line 2 the password. Read only; the key is never changed. Works without the stock app.
 */
final class Wifi {
    static final File USB = new File("/storage/external_storage");

    private Wifi() {}

    /** Joins the network named in WifiSetup.txt on any USB key; returns its name, or null if nothing to do. */
    static String setupFromUsb(Context c) {
        File[] keys = USB.listFiles();
        if (keys == null) return null;
        for (File key : keys) {
            File f = new File(key, "WifiSetup.txt");
            if (!f.isFile()) continue;
            try {
                String[] lines = read(f);
                if (lines[0].isEmpty()) continue;
                return join(c, lines[0], lines[1]) ? lines[0] : null;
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

    /** True if it had to change something (not already on this network). */
    private static boolean join(Context c, String ssid, String password) {
        WifiManager wm = (WifiManager) c.getSystemService(Context.WIFI_SERVICE);
        String quoted = "\"" + ssid + "\"";
        WifiInfo now = wm.getConnectionInfo();
        if (now != null && quoted.equals(now.getSSID()) && now.getIpAddress() != 0) return false;
        if (!wm.isWifiEnabled()) wm.setWifiEnabled(true);
        List<WifiConfiguration> saved = wm.getConfiguredNetworks();
        if (saved != null) for (WifiConfiguration w : saved) if (quoted.equals(w.SSID)) wm.removeNetwork(w.networkId);
        WifiConfiguration w = new WifiConfiguration();
        w.SSID = quoted;
        if (password.isEmpty()) w.allowedKeyManagement.set(WifiConfiguration.KeyMgmt.NONE);
        else w.preSharedKey = "\"" + password + "\"";
        int id = wm.addNetwork(w);
        if (id < 0) return false;
        wm.enableNetwork(id, true);
        wm.saveConfiguration();
        Log.i(MainActivity.TAG, "Wi-Fi from USB key: " + ssid);
        return true;
    }
}
