package org.mementorebirth.frame;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Base64;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

import javax.crypto.Cipher;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.SecretKeySpec;

/** Settings, kept in the app's preferences. Starts from the stock app's own settings. */
final class Config {
    static final File STOCK_FILE = new File("/sdcard/SetupData.json");
    // Stock "Brighter" curve, used if the stock settings cannot be read (GUIDE.md, This frame's settings).
    static final int[] DEFAULT_CURVE = {170, 145, 100, 85, 65, 50, 26, -10, -110, -180, -255};

    private final SharedPreferences p;

    Config(Context c) {
        p = c.getSharedPreferences("rebirth", Context.MODE_PRIVATE);
        if (!p.contains("code")) {
            SharedPreferences.Editor e = p.edit()
                    .putString("code", String.format(Locale.US, "%04d", new SecureRandom().nextInt(10000)));
            importStock(e);
            e.apply();
        }
    }

    String code() { return p.getString("code", ""); }
    /** Off by default: the home Wi-Fi password is the protection; can be turned on in Settings. */
    boolean requireCode() { return p.getBoolean("requireCode", false); }
    /** Hotspot without a password (Settings, Wi-Fi). On by default: it is a setup Wi-Fi, up only while no Wi-Fi works. */
    boolean hotspotOpen() { return p.getBoolean("hotspotOpen", true); }
    /** New photos go to a USB key when the frame is nearly full (Settings, Storage). */
    boolean usbWhenFull() { return p.getBoolean("usbWhenFull", true); }
    /** Where new photos go: "frame" or "usb" (a USB key, when one is plugged in). */
    String saveTo() { return "usb".equals(p.getString("saveTo", "frame")) ? "usb" : "frame"; }

    /** The frame's own hotspot password, made once (no look-alike characters). */
    String hotspotPassword() {
        String pw = p.getString("apPass", null);
        if (pw == null) {
            String chars = "abcdefghjkmnpqrstuvwxyz23456789";
            StringBuilder b = new StringBuilder();
            SecureRandom r = new SecureRandom();
            for (int i = 0; i < 8; i++) b.append(chars.charAt(r.nextInt(chars.length())));
            pw = b.toString();
            p.edit().putString("apPass", pw).apply();
        }
        return pw;
    }

    /** "en" or "fr": the frame's screen and the web page. */
    String lang() { return "fr".equals(p.getString("lang", "en")) ? "fr" : "en"; }
    int slideSeconds() { return p.getInt("slide", 30); }
    boolean shuffle() { return p.getBoolean("shuffle", true); }
    int brightnessOffset() { return p.getInt("brightnessOffset", 0); }
    /** Index 0 to 10 into Light.OFF_LUX; 0 means "only when completely dark". */
    int offThreshold() { return p.getInt("offThreshold", 0); }
    boolean sleepOn() { return p.getBoolean("sleepOn", false); }
    int sleepFrom() { return p.getInt("sleepFrom", 22); }
    int sleepTo() { return p.getInt("sleepTo", 7); }
    int[] curve() { return parseInts(p.getString("curve", null), DEFAULT_CURVE); }
    Set<String> hidden() { return new HashSet<>(p.getStringSet("hidden", new HashSet<String>())); }
    Set<String> uploaded() { return new HashSet<>(p.getStringSet("uploaded", new HashSet<String>())); }
    /** Albums (see Albums), and the ones turned on for the frame. */
    String albumsJson() { return p.getString("albums", "[]"); }

    // On-screen widgets (Overlay); all off by default. Positions: tl, tr, bl, br.
    String clock() { return p.getString("clock", "off"); }            // off, digital, analog
    String clockFont() { return p.getString("clockFont", "thin"); }
    boolean clock24() { return p.getBoolean("clock24", "fr".equals(lang())); }
    boolean clockDate() { return p.getBoolean("clockDate", true); }
    String clockPos() { return p.getString("clockPos", "br"); }
    boolean weatherOn() { return p.getBoolean("weatherOn", false); }
    String weatherPos() { return p.getString("weatherPos", "bl"); }
    boolean forecast() { return p.getBoolean("forecast", false); }
    boolean effects() { return p.getBoolean("effects", false); }      // rain and snow on the screen
    boolean fahrenheit() { return "f".equals(p.getString("units", "c")); }
    String widgetSize() { return p.getString("widgetSize", "m"); }    // s, m, l: before separate sizes
    /** The version that ran last time: a different one means the app was just updated. */
    String lastVersion() { return p.getString("lastVersion", ""); }
    /**
     * Width over height of the picture that shows through the mat: the size the stock app had
     * photos sent at (3240 x 2160 on the 25" frame), 3:2 if unknown.
     */
    float visibleAspect() {
        int w = p.getInt("photoW", 3240), h = p.getInt("photoH", 2160);
        return Math.max(w, h) / (float) Math.min(w, h);
    }
    String clockSize() { return p.getString("clockSize", widgetSize()); }
    String weatherSize() { return p.getString("weatherSize", widgetSize()); }
    String place() { return p.getString("place", ""); }
    String lat() { return p.getString("lat", ""); }
    String lon() { return p.getString("lon", ""); }
    boolean needsWeather() { return weatherOn() || effects(); }
    /** Live photos (Samsung and Google Motion Photos, Apple Live Photos) move once when they come up. */
    boolean livePhotos() { return p.getBoolean("livePhotos", true); }
    Set<String> showAlbums() { return new HashSet<>(p.getStringSet("showAlbums", new HashSet<String>())); }

    SharedPreferences.Editor edit() { return p.edit(); }

    /** The frame's last address on a network ("" if never on it): the setup page tries it after a move. */
    String lastIp(String ssid) { return p.getString("ip:" + ssid, ""); }

    /** One-time copy of the stock app's slideshow and light settings, so nothing changes. */
    private static void importStock(SharedPreferences.Editor e) {
        try {
            byte[] raw = new byte[(int) STOCK_FILE.length()];
            FileInputStream in = new FileInputStream(STOCK_FILE);
            try {
                int n = 0;
                while (n < raw.length) n += Math.max(0, in.read(raw, n, raw.length - n));
            } finally {
                in.close();
            }
            String text = new String(raw, "UTF-8").trim();
            JSONObject j = new JSONObject(text.startsWith("{") ? text
                    : decryptStock(Base64.decode(text.replace(' ', '+'), Base64.DEFAULT)));
            e.putInt("slide", j.optInt("DisplayTime", 30));
            e.putBoolean("shuffle", j.optBoolean("ShuffleOn", true));
            e.putInt("offThreshold", Math.max(0, Math.min(10, j.optInt("OffThresholdOffset", 0))));
            int w = j.optInt("Width", 0), h = j.optInt("Height", 0);  // the size Memento sent photos at
            if (w > 0 && h > 0) e.putInt("photoW", w).putInt("photoH", h);
            JSONArray b = j.optJSONArray("Brightness");
            if (b != null && b.length() == 11) {
                StringBuilder s = new StringBuilder();
                for (int i = 0; i < 11; i++) s.append(i == 0 ? "" : ",").append(b.getInt(i));
                e.putString("curve", s.toString());
            }
            Log.i(MainActivity.TAG, "imported stock settings");
        } catch (Exception ex) {  // missing or unreadable: keep the defaults
            Log.w(MainActivity.TAG, "stock settings not imported", ex);
        }
    }

    /**
     * The stock app stores SetupData.json as AES-256-CBC, key and IV from PBKDF2-SHA1
     * (password "otnemeM", salt "emarftramS", 1000 rounds), text in UTF-16LE (GUIDE.md, This frame's settings).
     */
    static String decryptStock(byte[] data) throws GeneralSecurityException, IOException {
        byte[] k = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA1")
                .generateSecret(new PBEKeySpec("otnemeM".toCharArray(), "emarftramS".getBytes("US-ASCII"), 1000, 384))
                .getEncoded();
        Cipher c = Cipher.getInstance("AES/CBC/PKCS5Padding");
        c.init(Cipher.DECRYPT_MODE, new SecretKeySpec(Arrays.copyOf(k, 32), "AES"),
                new IvParameterSpec(Arrays.copyOfRange(k, 32, 48)));
        return new String(c.doFinal(data), "UTF-16LE");
    }

    static int[] parseInts(String s, int[] fallback) {
        if (s == null) return fallback;
        String[] parts = s.split(",");
        if (parts.length != fallback.length) return fallback;
        int[] out = new int[parts.length];
        try {
            for (int i = 0; i < parts.length; i++) out[i] = Integer.parseInt(parts[i].trim());
        } catch (NumberFormatException ex) {
            return fallback;
        }
        return out;
    }
}
