package org.mementorebirth.frame;

import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Weather for the on-screen widgets, from Open-Meteo (open-meteo.com: free for non-commercial
 * use, no account or key). Fetched every 30 minutes while a widget or the rain and snow effect
 * needs it, for the place chosen on the web page. Codes are WMO weather codes.
 */
final class Weather implements Runnable {
    static final class Now {
        double temp;        // \u00b0C
        int code;
        boolean day;
        String[] dates = new String[0];  // the next days, "yyyy-MM-dd"
        int[] codes = new int[0];
        double[] max = new double[0], min = new double[0];
        long at;            // when fetched (System.currentTimeMillis)
    }

    static final int NONE = 0, RAIN = 1, SNOW = 2;
    private static final long EVERY_MS = 30 * 60 * 1000L, RETRY_MS = 5 * 60 * 1000L;

    private final MainActivity app;
    volatile Now now;
    private Thread thread;

    Weather(MainActivity app) { this.app = app; }

    void start() {
        thread = new Thread(this, "weather");
        thread.setDaemon(true);
        thread.start();
    }

    /** The place or the widgets changed: fetch now. */
    void refreshSoon() {
        if (thread != null) thread.interrupt();
    }

    @Override
    public void run() {
        while (true) {
            long wait = EVERY_MS;
            Config c = app.config;
            if (c.needsWeather() && !c.lat().isEmpty()) {
                try {
                    now = parse(new String(app.updater.get(url(c.lat(), c.lon())), "UTF-8"));
                } catch (Exception e) {
                    Log.w(MainActivity.TAG, "weather", e);
                    wait = RETRY_MS;
                }
            }
            try {
                Thread.sleep(wait);
            } catch (InterruptedException e) {
                // refreshSoon(): go round again
            }
        }
    }

    static String url(String lat, String lon) {
        return "https://api.open-meteo.com/v1/forecast?latitude=" + lat + "&longitude=" + lon
                + "&current=temperature_2m,weather_code,is_day&daily=weather_code,temperature_2m_max,temperature_2m_min"
                + "&forecast_days=4&timezone=auto";
    }

    static Now parse(String json) throws Exception {
        JSONObject o = new JSONObject(json), cur = o.getJSONObject("current"), daily = o.getJSONObject("daily");
        Now n = new Now();
        n.temp = cur.getDouble("temperature_2m");
        n.code = cur.getInt("weather_code");
        n.day = cur.optInt("is_day", 1) == 1;
        JSONArray t = daily.getJSONArray("time"), w = daily.getJSONArray("weather_code"),
                hi = daily.getJSONArray("temperature_2m_max"), lo = daily.getJSONArray("temperature_2m_min");
        int days = Math.max(0, t.length() - 1);  // the first one is today
        n.dates = new String[days];
        n.codes = new int[days];
        n.max = new double[days];
        n.min = new double[days];
        for (int i = 0; i < days; i++) {
            n.dates[i] = t.getString(i + 1);
            n.codes[i] = w.getInt(i + 1);
            n.max[i] = hi.getDouble(i + 1);
            n.min[i] = lo.getDouble(i + 1);
        }
        n.at = System.currentTimeMillis();
        return n;
    }

    /** Rain, snow or nothing for this code. */
    static int effect(int code) {
        if ((code >= 71 && code <= 77) || code == 85 || code == 86) return SNOW;
        if ((code >= 51 && code <= 67) || (code >= 80 && code <= 82) || code >= 95) return RAIN;
        return NONE;
    }

    /** 1 light, 2 moderate, 3 heavy (how many drops or flakes). */
    static int intensity(int code) {
        switch (code) {
            case 55: case 57: case 63: case 66: case 73: case 81: case 95: return 2;
            case 65: case 67: case 75: case 82: case 86: case 96: case 99: return 3;
            default: return 1;
        }
    }

    /**
     * The icon for this code: assets/weather/<name>.png, from Meteocons by Bas Milius (MIT,
     * github.com/basmilius/weather-icons, "fill" style), converted from SVG for Android 4.4.
     */
    static String icon(int code, boolean day) {
        String dn = day ? "day" : "night";
        if (code == 0) return "clear-" + dn;
        if (code == 1 || code == 2) return "partly-cloudy-" + dn;
        if (code == 3) return "overcast";
        if (code == 45 || code == 48) return "fog";
        if (code >= 51 && code <= 55) return "drizzle";
        if (code == 56 || code == 57 || code == 66 || code == 67) return "sleet";
        if (code >= 61 && code <= 65) return "rain";
        if (code >= 80 && code <= 82) return "partly-cloudy-" + dn + "-rain";
        if (code >= 71 && code <= 77) return "snow";
        if (code == 85 || code == 86) return "partly-cloudy-" + dn + "-snow";
        if (code == 95) return "thunderstorms";
        if (code >= 96) return "thunderstorms-rain";
        return "overcast";
    }

    /** "8\u00b0" or "47\u00b0", rounded, with a real minus sign. */
    static String degrees(double celsius, boolean fahrenheit) {
        long v = Math.round(fahrenheit ? celsius * 9 / 5 + 32 : celsius);
        return (v < 0 ? "\u2212" + (-v) : String.valueOf(v)) + "\u00b0";
    }
}
