package org.mementorebirth.frame;

import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.PipedInputStream;
import java.io.PipedOutputStream;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TimeZone;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import fi.iki.elonen.NanoHTTPD;

/**
 * The web page on the LAN. Every request needs the access code shown on the frame
 * (from the QR code or typed once, then kept in a cookie).
 */
final class WebServer extends NanoHTTPD {
    private final MainActivity app;
    private final File thumbs;

    WebServer(int port, MainActivity app) {
        super(port);
        this.app = app;
        thumbs = new File(app.getCacheDir(), "thumbs");
        thumbs.mkdirs();
    }

    @Override
    public Response serve(IHTTPSession s) {
        try {
            return route(s);
        } catch (Exception e) {
            Log.w(MainActivity.TAG, "web " + s.getUri(), e);
            return text(Response.Status.INTERNAL_ERROR, "Error: " + e.getMessage());
        }
    }

    private Response route(IHTTPSession s) throws Exception {
        String uri = s.getUri();
        Map<String, String> files = new HashMap<>();
        if (s.getMethod() == Method.POST) s.parseBody(files);
        Map<String, String> q = s.getParms();
        // On the frame's own hotspot (only there is it 192.168.43.1, and only there does CaptiveDns
        // send other names here): a phone checking for internet is sent to the Wi-Fi setup page.
        String host = s.getHeaders().get("host");
        boolean onHotspot = host != null && host.startsWith(Wifi.AP_IP);
        if (host != null && !onHotspot && !host.startsWith(MainActivity.HOST) && !host.matches("[0-9.:]+|localhost.*")) {
            Log.i(MainActivity.TAG, "hotspot: " + host + uri + " sent to the setup page");
            Response r = newFixedLengthResponse(Response.Status.FOUND, MIME_PLAINTEXT, "");
            r.addHeader("Location", "http://" + Wifi.AP_IP + "/");
            return r;
        }
        if (onHotspot && uri.equals("/") && !q.containsKey("full")) return setup();
        if (uri.startsWith("/weather/") && uri.matches("/weather/[a-z-]+\\.png")) {  // the page shows the same icons
            Response r = asset(app.getAssets().open(uri.substring(1)), "image/png");
            r.addHeader("Cache-Control", "max-age=604800");
            return r;
        }
        if (uri.equals("/logo.png")) return asset(app.getResources().openRawResource(R.drawable.logo), "image/png");
        if (uri.startsWith("/ui/")) return ui(uri.substring(4));

        // The access code is optional (Settings); off, the home Wi-Fi password is the protection.
        String code = app.config.code();
        if (uri.equals("/") && q.containsKey("k") && (!app.config.requireCode() || code.equals(q.get("k")))) {
            // from the QR code: remember the code and clean the URL
            Response r = newFixedLengthResponse(Response.Status.REDIRECT_SEE_OTHER, MIME_PLAINTEXT, "");
            r.addHeader("Location", "/");
            if (app.config.requireCode()) r.addHeader("Set-Cookie", "k=" + code + "; Max-Age=315360000; Path=/");
            return r;
        }
        if (app.config.requireCode() && !(onHotspot && uri.startsWith("/api/wifi"))) {  // the hotspot has its own password
            String given = q.containsKey("k") ? q.get("k") : s.getCookies().read("k");
            if (given != null) {  // while locked, even the right code is refused
                if (locked()) return text(Response.Status.FORBIDDEN, app.str(R.string.err_locked));
                if (!code.equals(given)) wrongCode();
            }
            if (!code.equals(s.getCookies().read("k"))) {
                if (uri.equals("/")) return login();
                return text(Response.Status.UNAUTHORIZED, app.str(R.string.err_code_needed));
            }
        }

        if (uri.equals("/")) return asset(app.getAssets().open("index.html"), "text/html; charset=utf-8");
        if (uri.startsWith("/photo/")) return photo(uri.substring(7), "1".equals(q.get("dl")));
        if (uri.equals("/photos.zip")) return zipAll();
        if (uri.startsWith("/thumb/")) return thumb(uri.substring(7), THUMB);
        if (uri.startsWith("/motion/")) return motion(uri.substring(8), s.getHeaders().get("range"));
        if (uri.startsWith("/view/")) return thumb(uri.substring(6), VIEW);
        if (uri.equals("/api/state")) return json(state());
        if (uri.equals("/api/wifi")) return json(wifi());
        if (s.getMethod() != Method.POST) return text(Response.Status.NOT_FOUND, app.str(R.string.err_not_found));

        String name = q.get("n");
        File f = name == null ? null : Photos.find(name);
        switch (uri) {
            case "/api/upload": return upload(files.get("photo"), q.get("photo"), "1".equals(q.get("show")), q.get("album"));
            case "/api/album": return album(q);
            case "/api/effect":  // the web page's "Try rain" and "Try snow"
                app.overlay.test("snow".equals(q.get("kind")) ? Weather.SNOW : Weather.RAIN);
                return ok();
            case "/api/show":
                if (f == null) break;
                app.showNow(f);
                return ok();
            case "/api/hide":
                if (f == null) break;
                Set<String> hidden = app.config.hidden();
                if ("1".equals(q.get("on"))) hidden.add(name); else hidden.remove(name);
                app.config.edit().putStringSet("hidden", hidden).apply();
                return ok();
            case "/api/rotate":
                if (f == null) break;
                if (!name.toLowerCase(java.util.Locale.US).matches(".*\\.jpe?g$")) {
                    return text(Response.Status.BAD_REQUEST, app.str(R.string.err_rotate_jpeg));
                }
                Photos.rotate(f, !"left".equals(q.get("dir")));
                forgetPreviews(name);
                Storage.deleteStockExtras(f);  // the stock thumbnail would still show it the old way
                if (name.equals(app.current())) app.showNow(f);
                return ok();
            case "/api/delete":
                return delete(f);
            case "/api/deleteAll":  // giving the frame away: every photo stored on the frame
                if (!"all".equals(q.get("confirm"))) break;
                for (File p : Photos.listDir(Photos.DIR)) delete(p);
                return ok();
            case "/api/settings":
                return settings(q);
            case "/api/wifi/scan":
                app.wifi.scan();
                return ok();
            case "/api/wifi/join":
                String ssid = q.get("ssid");
                if (ssid == null || ssid.isEmpty()) break;
                app.wifi.join(ssid, q.containsKey("password") ? q.get("password") : "");
                return ok();
            case "/api/storage":
                if (!Storage.start(app.config, "move".equals(q.get("action")))) {
                    return text(Response.Status.CONFLICT, app.str(R.string.err_no_usb));
                }
                return ok();
            case "/api/update":
                app.updater.checkSoon();
                return ok();
            case "/api/info":
                if ("0".equals(q.get("on"))) app.hideInfo(); else app.showInfo();
                return ok();
            case "/api/timezone":
                String tz = q.get("id");
                for (String id : TimeZone.getAvailableIDs()) if (id.equals(tz)) app.setTimeZone(tz);
                return ok();
        }
        return text(Response.Status.NOT_FOUND, app.str(R.string.err_not_found));
    }

    // ponytail: one shared counter, not per client; enough for a home network.
    private long wrongSince;
    private int wrong;

    /** True after 10 wrong access codes, until 10 minutes after the first of them. */
    private synchronized boolean locked() {
        if (System.currentTimeMillis() - wrongSince > 600000) wrong = 0;
        return wrong >= 10;
    }

    private synchronized void wrongCode() {
        if (wrong == 0) wrongSince = System.currentTimeMillis();
        wrong++;
    }

    /** The code entry page, in the frame's language. */
    private Response login() throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        copy(app.getAssets().open("login.html"), b);
        String html = b.toString("UTF-8").replace("__LANG__", app.config.lang());
        return newFixedLengthResponse(Response.Status.OK, "text/html; charset=utf-8", html);
    }

    /** Only the Wi-Fi choice; once the frame is on the home network, the phone is sent to the full page there. */
    private Response setup() throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        copy(app.getAssets().open("setup.html"), b);
        String html = b.toString("UTF-8").replace("__LANG__", app.config.lang())
                .replace("__HOME__", "http://" + Mdns.NAME + MainActivity.port()).replace("__PORT__", MainActivity.port());
        return newFixedLengthResponse(Response.Status.OK, "text/html; charset=utf-8", html);
    }

    private Thread liveCheck;

    private JSONObject state() throws JSONException {
        Config c = app.config;
        Calendar now = Calendar.getInstance();
        Set<String> hidden = c.hidden(), own = c.uploaded();
        JSONArray photos = new JSONArray();
        long bytes = 0;
        final List<File> all = Photos.list();
        for (File f : all) {
            String n = Photos.id(f);
            bytes += f.length();
            JSONObject o = new JSONObject().put("n", n).put("own", own.contains(n)).put("hidden", hidden.contains(n))
                    .put("t", f.lastModified() / 1000);  // changes when the file does: fresh thumbnails
            if (Live.isLive(f)) o.put("live", true);
            photos.put(o);
        }
        if (liveCheck == null || !liveCheck.isAlive()) {  // new or changed files: find which ones move, once
            liveCheck = new Thread("live-check") {
                @Override
                public void run() { Live.check(all); }
            };
            liveCheck.setPriority(Thread.MIN_PRIORITY);
            liveCheck.start();
        }
        return new JSONObject()
                .put("version", app.versionName())
                .put("current", app.current())
                .put("info", app.infoSeconds())
                .put("bytes", bytes)
                .put("update", new JSONObject().put("latest", app.updater.latest).put("status", app.updater.status()).put("busy", app.updater.busy())
                        .put("installing", app.updater.installing() != null))
                .put("photos", photos)
                .put("albums", Albums.toJson(Albums.load(c), now.get(Calendar.MONTH) + 1, now.get(Calendar.DAY_OF_MONTH), now.get(Calendar.HOUR_OF_DAY)))
                .put("showAlbums", new JSONArray(c.showAlbums()))
                .put("settings", new JSONObject()
                        .put("lang", c.lang())
                        .put("slide", c.slideSeconds()).put("shuffle", c.shuffle())
                        .put("brightnessOffset", c.brightnessOffset()).put("offThreshold", c.offThreshold())
                        .put("sleepOn", c.sleepOn()).put("sleepFrom", c.sleepFrom()).put("sleepTo", c.sleepTo())
                        .put("requireCode", c.requireCode()).put("code", c.code()).put("saveTo", c.saveTo())
                        .put("hotspotOpen", c.hotspotOpen()).put("usbWhenFull", c.usbWhenFull())
                        .put("clock", c.clock()).put("clockFont", c.clockFont()).put("clock24", c.clock24())
                        .put("clockDate", c.clockDate()).put("clockPos", c.clockPos()).put("weatherOn", c.weatherOn())
                        .put("weatherPos", c.weatherPos()).put("forecast", c.forecast()).put("effects", c.effects())
                        .put("units", c.fahrenheit() ? "f" : "c").put("clockSize", c.clockSize()).put("weatherSize", c.weatherSize()).put("livePhotos", c.livePhotos()))
                .put("weather", weatherNow(c))
                .put("storage", storage())
                .put("status", status());
    }

    /** The place and the latest weather, for the page (temperature in the chosen units). */
    private JSONObject weatherNow(Config c) throws JSONException {
        JSONObject o = new JSONObject().put("place", c.place()).put("lat", c.lat()).put("lon", c.lon());
        Weather.Now n = app.weather.now;
        if (n != null) o.put("temp", Weather.degrees(n.temp, c.fahrenheit())).put("code", n.code).put("icon", Weather.icon(n.code, n.day))
                .put("at", n.at);
        return o;
    }

    private JSONObject wifi() throws JSONException {
        JSONArray nets = new JSONArray();
        for (android.net.wifi.ScanResult r : app.wifi.networks()) {
            nets.put(new JSONObject().put("ssid", r.SSID).put("ip", app.config.lastIp(r.SSID))
                    .put("level", android.net.wifi.WifiManager.calculateSignalLevel(r.level, 5)).put("secure", Wifi.secure(r)));
        }
        String ssid = app.wifi.ssid();
        return new JSONObject().put("ssid", ssid == null ? "" : ssid).put("level", app.wifi.level())
                .put("hotspot", app.wifi.hotspotOn()).put("result", app.wifi.joinResult).put("networks", nets);
    }

    private static JSONObject storage() throws JSONException {
        JSONArray keys = new JSONArray();
        for (File k : Photos.usbKeys()) {
            keys.put(new JSONObject().put("name", k.getName()).put("free", Storage.free(k)).put("total", Storage.total(k))
                    .put("writable", Storage.writable(k)).put("photos", Photos.listDir(new File(k, "Photos")).size()));
        }
        File sd = Photos.DIR.getParentFile();
        return new JSONObject().put("free", Storage.free(sd)).put("total", Storage.total(sd)).put("usb", keys)
                .put("job", Storage.job).put("done", Storage.jobDone).put("jobTotal", Storage.jobTotal)
                .put("failed", Storage.jobFailed).put("error", Storage.jobError);
    }

    // CPU use between two page refreshes, from /proc/stat (all cores together).
    private long lastIdle, lastTotal;

    private synchronized JSONObject status() throws JSONException {
        int cpu = -1;
        try {
            String[] p = readLine("/proc/stat").trim().split("\\s+");
            long idle = Long.parseLong(p[4]) + Long.parseLong(p[5]), total = 0;
            for (int i = 1; i < p.length; i++) total += Long.parseLong(p[i]);
            if (lastTotal > 0 && total > lastTotal) cpu = (int) (100 - 100 * (idle - lastIdle) / (total - lastTotal));
            lastIdle = idle;
            lastTotal = total;
        } catch (Exception ignored) {
            // unknown
        }
        android.app.ActivityManager.MemoryInfo m = new android.app.ActivityManager.MemoryInfo();
        ((android.app.ActivityManager) app.getSystemService(android.content.Context.ACTIVITY_SERVICE)).getMemoryInfo(m);
        int temp = -1;
        try {
            temp = Integer.parseInt(readLine("/sys/class/thermal/thermal_zone0/temp").trim());
            if (temp > 1000) temp /= 1000;  // some kernels report millidegrees
        } catch (Exception ignored) {
            // no sensor
        }
        return new JSONObject().put("cpu", cpu).put("appMb", android.os.Debug.getPss() / 1024)
                .put("freeMb", m.availMem / (1024 * 1024)).put("tempC", temp)
                .put("uptimeH", android.os.SystemClock.elapsedRealtime() / 3600000);
    }

    private static String readLine(String path) throws IOException {
        java.io.BufferedReader r = new java.io.BufferedReader(new java.io.FileReader(path));
        try {
            return r.readLine();
        } finally {
            r.close();
        }
    }

    private Response settings(Map<String, String> q) {
        SharedPreferences.Editor e = app.config.edit();
        putInt(e, q, "slide", 5, 86400);
        putInt(e, q, "brightnessOffset", -100, 100);
        putInt(e, q, "offThreshold", 0, 10);
        putInt(e, q, "sleepFrom", 0, 23);
        putInt(e, q, "sleepTo", 0, 23);
        if ("en".equals(q.get("lang")) || "fr".equals(q.get("lang"))) e.putString("lang", q.get("lang"));
        if (q.containsKey("shuffle")) e.putBoolean("shuffle", "1".equals(q.get("shuffle")));
        if (q.containsKey("sleepOn")) e.putBoolean("sleepOn", "1".equals(q.get("sleepOn")));
        if (q.containsKey("hotspotOpen")) e.putBoolean("hotspotOpen", "1".equals(q.get("hotspotOpen")));
        if (q.containsKey("usbWhenFull")) e.putBoolean("usbWhenFull", "1".equals(q.get("usbWhenFull")));
        if (q.containsKey("requireCode")) e.putBoolean("requireCode", "1".equals(q.get("requireCode")));
        if ("usb".equals(q.get("saveTo")) || "frame".equals(q.get("saveTo"))) e.putString("saveTo", q.get("saveTo"));
        // On-screen widgets (Overlay)
        pick(e, q, "clock", "off", "digital", "analog");
        pick(e, q, "clockFont", "thin", "light", "regular", "bold", "condensed", "serif", "mono", "android", "classic");
        pick(e, q, "clockPos", "tl", "tr", "bl", "br");
        pick(e, q, "weatherPos", "tl", "tr", "bl", "br");
        pick(e, q, "units", "c", "f");
        pick(e, q, "clockSize", "s", "m", "l");
        pick(e, q, "weatherSize", "s", "m", "l");
        for (String b : new String[]{"clock24", "clockDate", "weatherOn", "forecast", "effects", "livePhotos"}) {
            if (q.containsKey(b)) e.putBoolean(b, "1".equals(q.get(b)));
        }
        if ("".equals(q.get("lat"))) e.remove("lat").remove("lon").remove("place");  // place forgotten
        else if (q.containsKey("lat") && q.containsKey("lon")) {  // a place picked on the page (Open-Meteo geocoding)
            try {
                double lat = Double.parseDouble(q.get("lat")), lon = Double.parseDouble(q.get("lon"));
                if (Math.abs(lat) <= 90 && Math.abs(lon) <= 180) {
                    String name = q.get("place") == null ? "" : q.get("place").trim();
                    e.putString("lat", String.valueOf(lat)).putString("lon", String.valueOf(lon))
                            .putString("place", name.length() > 60 ? name.substring(0, 60) : name);
                }
            } catch (NumberFormatException ignored) {
                // not a place
            }
        }
        e.apply();
        if (q.containsKey("lat")) app.weather.now = null;  // another place (or none): not its old weather
        app.weather.refreshSoon();
        app.overlay.postInvalidate();
        return ok();
    }

    private static void pick(SharedPreferences.Editor e, Map<String, String> q, String key, String... allowed) {
        for (String a : allowed) if (a.equals(q.get(key))) e.putString(key, a);
    }

    private static void putInt(SharedPreferences.Editor e, Map<String, String> q, String key, int min, int max) {
        try {
            if (q.containsKey(key)) e.putInt(key, Math.max(min, Math.min(max, Integer.parseInt(q.get(key).trim()))));
        } catch (NumberFormatException ignored) {
            // leave the setting as it was
        }
    }

    /** Saves an uploaded photo (frame or USB key, see Storage.uploadDir), never over an existing file. */
    private Response upload(String tmpPath, String original, boolean show, String album) throws IOException {
        if (tmpPath == null || original == null) return text(Response.Status.BAD_REQUEST, app.str(R.string.err_no_photo));
        if (Live.isVideo(Photos.cleanName(original))) return uploadVideo(tmpPath, Photos.cleanName(original));
        String name = Photos.safeName(original);
        if (name == null) return text(Response.Status.BAD_REQUEST, app.str(R.string.err_not_photo, original));
        File dir = Storage.uploadDir(app.config, new File(tmpPath).length());
        dir.mkdirs();
        File dest = new File(dir, name);
        for (int i = 2; dest.exists(); i++) dest = new File(dir, Photos.withSuffix(name, i));
        copy(new FileInputStream(tmpPath), new FileOutputStream(dest));
        Set<String> own = app.config.uploaded();
        own.add(Photos.id(dest));
        app.config.edit().putStringSet("uploaded", own).apply();
        if (album != null && !album.isEmpty()) {
            Map<String, String> add = new HashMap<>();
            add.put("action", "add");
            add.put("id", album);
            add.put("photos", Photos.id(dest));
            album(add);
        }
        if (show) app.showNow(dest);
        return ok();
    }

    /**
     * Albums (see Albums): action create (name, photos), rename (id, name), delete (id),
     * add / remove (id, photos), schedule (id, from, to as MM-DD, hFrom, hTo), show (id, on).
     * photos: photo ids, one per line.
     */
    private Response album(Map<String, String> q) {
        synchronized (Albums.class) {
            List<Albums.Album> all = Albums.load(app.config);
            String action = String.valueOf(q.get("action")), name = q.get("name") == null ? "" : q.get("name").trim();
            Albums.Album a = null;
            for (Albums.Album x : all) if (x.id.equals(q.get("id"))) a = x;
            Set<String> show = app.config.showAlbums();
            if (name.length() > 40) name = name.substring(0, 40);
            if (action.equals("create")) {
                if (name.isEmpty()) return text(Response.Status.BAD_REQUEST, app.str(R.string.err_album_name));
                a = new Albums.Album();
                a.id = Long.toString(System.currentTimeMillis(), 36);
                a.name = name;
                all.add(a);
                action = "add";
            } else if (a == null) {
                return text(Response.Status.NOT_FOUND, app.str(R.string.err_not_found));
            }
            List<String> ids = new ArrayList<>();
            if (q.get("photos") != null) for (String p : q.get("photos").split("\n")) if (!p.trim().isEmpty()) ids.add(p.trim());
            switch (action) {
                case "rename":
                    if (name.isEmpty()) return text(Response.Status.BAD_REQUEST, app.str(R.string.err_album_name));
                    a.name = name;
                    break;
                case "delete":
                    all.remove(a);
                    show.remove(a.id);
                    break;
                case "add":
                    a.photos.addAll(ids);
                    break;
                case "remove":
                    a.photos.removeAll(ids);
                    break;
                case "schedule":
                    a.from = Albums.monthDay(q.get("from"));
                    a.to = Albums.monthDay(q.get("to"));
                    if (a.from.isEmpty() || a.to.isEmpty()) a.from = a.to = "";
                    a.hFrom = hour(q.get("hFrom"));
                    a.hTo = hour(q.get("hTo"));
                    if (a.hFrom < 0 || a.hTo < 0) a.hFrom = a.hTo = -1;
                    break;
                case "show":
                    if ("1".equals(q.get("on"))) show.add(a.id); else show.remove(a.id);
                    break;
                default:
                    return text(Response.Status.BAD_REQUEST, "?");
            }
            Albums.save(app.config, all);
            app.config.edit().putStringSet("showAlbums", show).apply();
            return ok();
        }
    }

    private static int hour(String s) {
        try {
            int h = Integer.parseInt(s.trim());
            return h >= 0 && h <= 23 ? h : -1;
        } catch (RuntimeException e) {
            return -1;
        }
    }

    /** Deletes a photo for good (asked to confirm on the page), with its thumbnails. */
    private synchronized Response delete(File f) {
        if (f == null) return text(Response.Status.NOT_FOUND, app.str(R.string.err_not_found));
        String n = Photos.id(f);
        if (!f.delete()) return text(Response.Status.INTERNAL_ERROR, app.str(R.string.err_not_found));
        Storage.deleteStockExtras(f);
        File video = Live.companion(f);  // an Apple Live Photo's movement goes with it
        if (video != null && !video.delete()) Log.w(MainActivity.TAG, "could not delete " + video);
        forgetPreviews(n);
        Set<String> own = app.config.uploaded(), hidden = app.config.hidden();
        own.remove(n);
        hidden.remove(n);
        app.config.edit().putStringSet("uploaded", own).putStringSet("hidden", hidden).apply();
        Albums.rename(app.config, n, null);
        return ok();
    }

    /**
     * The movement of an Apple Live Photo (IMG_1234.MOV for IMG_1234.JPG): saved next to its
     * photo, under the same name, so they pair (Live.companion); not a photo of its own.
     */
    private Response uploadVideo(String tmpPath, String name) throws IOException {
        String base = name.substring(0, name.lastIndexOf('.'));
        File dir = null;
        for (File p : Photos.list()) {
            String n = p.getName();
            if (n.lastIndexOf('.') == base.length() && n.regionMatches(true, 0, base, 0, base.length())) dir = p.getParentFile();
        }
        if (dir == null) dir = Storage.uploadDir(app.config, new File(tmpPath).length());  // its photo may come next
        dir.mkdirs();
        copy(new FileInputStream(tmpPath), new FileOutputStream(new File(dir, name)));
        return ok();
    }

    /** A live photo's movement, with byte ranges (Safari asks for them before playing a video). */
    private Response motion(String id, String range) throws IOException {
        File f = Photos.find(id);
        Live.Clip c = f == null ? null : Live.find(f);
        if (c == null) return text(Response.Status.NOT_FOUND, app.str(R.string.err_not_found));
        long start = 0, end = c.length - 1;
        if (range != null && range.startsWith("bytes=")) {
            String[] p = range.substring(6).split("-", 2);
            try {
                if (p[0].trim().isEmpty()) start = Math.max(0, c.length - Long.parseLong(p[1].trim()));  // the last N bytes
                else {
                    start = Long.parseLong(p[0].trim());
                    if (p.length > 1 && !p[1].trim().isEmpty()) end = Math.min(end, Long.parseLong(p[1].trim()));
                }
            } catch (NumberFormatException e) {
                range = null;
                start = 0;
            }
            if (start > end) {
                Response r = newFixedLengthResponse(Response.Status.RANGE_NOT_SATISFIABLE, MIME_PLAINTEXT, "");
                r.addHeader("Content-Range", "bytes */" + c.length);
                return r;
            }
        }
        FileInputStream in = new FileInputStream(c.file);
        for (long skip = c.offset + start; skip > 0; ) {
            long n = in.skip(skip);
            if (n <= 0) break;
            skip -= n;
        }
        boolean part = range != null && range.startsWith("bytes=");
        Response r = newFixedLengthResponse(part ? Response.Status.PARTIAL_CONTENT : Response.Status.OK, c.mime, in, end - start + 1);
        r.addHeader("Accept-Ranges", "bytes");
        if (part) r.addHeader("Content-Range", "bytes " + start + "-" + end + "/" + c.length);
        r.addHeader("Cache-Control", "max-age=86400");
        return r;
    }

    /** The original file, full quality; with dl=1 the browser saves it instead of showing it. */
    private Response photo(String name, boolean download) throws IOException {
        File f = Photos.find(name);
        if (f == null) return text(Response.Status.NOT_FOUND, app.str(R.string.err_not_found));
        Response r = newFixedLengthResponse(Response.Status.OK, getMimeTypeForFile(f.getName()), new FileInputStream(f), f.length());
        r.addHeader("Cache-Control", "max-age=86400");
        if (download) r.addHeader("Content-Disposition", "attachment; filename=\"" + f.getName() + "\"");
        return r;
    }

    /** Every photo, originals included, in one ZIP made on the fly (no copy on the frame). */
    // ponytail: no Zip64 on Android 4.4, so this breaks past 4 GB; split the ZIP if a frame gets there.
    private Response zipAll() throws IOException {
        final List<File> all = Photos.list();
        final PipedInputStream in = new PipedInputStream(65536);
        final PipedOutputStream pipe = new PipedOutputStream(in);
        new Thread("zip") {
            @Override
            public void run() {
                try {
                    ZipOutputStream z = new ZipOutputStream(pipe);
                    z.setLevel(0);  // photos don't compress; spare the CPU
                    byte[] buf = new byte[65536];
                    for (File f : all) {
                        z.putNextEntry(new ZipEntry(Photos.id(f)));
                        InputStream fi = new FileInputStream(f);
                        try {
                            for (int n; (n = fi.read(buf)) > 0; ) z.write(buf, 0, n);
                        } finally {
                            fi.close();
                        }
                        z.closeEntry();
                    }
                    z.close();
                } catch (IOException e) {  // the browser gave up: stop quietly
                    try { pipe.close(); } catch (IOException ignored) { }
                }
            }
        }.start();
        Response r = newChunkedResponse(Response.Status.OK, "application/zip", in);
        r.addHeader("Content-Disposition", "attachment; filename=\"frame-photos.zip\"");
        return r;
    }

    // Preview sizes: the grid, and the phone viewer (sharp on a phone, a few hundred KB instead of MB).
    private static final int THUMB = 400, VIEW = 1600;

    /**
     * A smaller copy, made once and kept in our cache. For the grid, the stock thumbnail when
     * there is one. Downloads always get the original.
     */
    // ponytail: the cache grows with every photo viewed (~300 KB each); Android empties app caches when storage runs low.
    private Response thumb(String name, int size) throws IOException {
        File f = Photos.find(name);
        if (f == null) return text(Response.Status.NOT_FOUND, app.str(R.string.err_not_found));
        String id = Photos.id(f);
        File t = new File(f.getParentFile(), Photos.stockThumbName(f.getName()));
        String mime = "image/png";
        // Our own thumbnail for photos added here (the stock one may ignore a rotation) and on USB keys.
        if (size != THUMB || !t.isFile() || Photos.onUsb(id) || app.config.uploaded().contains(id)) {
            t = thumbFile(id, size);
            mime = "image/jpeg";
            synchronized (this) {  // one decode at a time: 2 GB of RAM
                if (!t.isFile()) {
                    Bitmap b = Photos.decode(f, size, size);
                    FileOutputStream out = new FileOutputStream(t);
                    b.compress(Bitmap.CompressFormat.JPEG, 80, out);
                    out.close();
                    b.recycle();
                }
            }
        }
        Response r = newFixedLengthResponse(Response.Status.OK, mime, new FileInputStream(t), t.length());
        r.addHeader("Cache-Control", "max-age=604800");
        return r;
    }

    private File thumbFile(String id, int size) {
        return new File(thumbs, id.replace('/', '_') + (size == THUMB ? "" : "." + size) + ".jpg");
    }

    private void forgetPreviews(String id) {
        thumbFile(id, THUMB).delete();
        thumbFile(id, VIEW).delete();
    }

    private static void copy(InputStream in, OutputStream out) throws IOException {
        try {
            byte[] buf = new byte[65536];
            for (int n; (n = in.read(buf)) > 0; ) out.write(buf, 0, n);
        } finally {
            in.close();
            out.close();
        }
    }

    private static Response asset(InputStream in, String mime) throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        copy(in, b);
        return newFixedLengthResponse(Response.Status.OK, mime, new java.io.ByteArrayInputStream(b.toByteArray()), b.size());
    }

    /** The pages' font and icon: public like the logo, since the sign-in and hotspot pages use them too. */
    private Response ui(String name) {
        if (!name.matches("[a-z0-9-]+\\.(woff2|svg)")) return text(Response.Status.NOT_FOUND, app.str(R.string.err_not_found));
        try {
            Response r = asset(app.getAssets().open("ui/" + name), name.endsWith(".svg") ? "image/svg+xml" : "font/woff2");
            r.addHeader("Cache-Control", "max-age=604800");
            return r;
        } catch (IOException e) {
            return text(Response.Status.NOT_FOUND, app.str(R.string.err_not_found));
        }
    }

    private static Response json(JSONObject o) {
        Response r = newFixedLengthResponse(Response.Status.OK, "application/json", o.toString());
        r.addHeader("Cache-Control", "no-store");
        return r;
    }

    private static Response ok() { return text(Response.Status.OK, "ok"); }

    private static Response text(Response.Status st, String msg) {
        return newFixedLengthResponse(st, MIME_PLAINTEXT, msg);
    }
}
