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
        if (uri.equals("/logo.png")) return asset(app.getResources().openRawResource(R.drawable.logo), "image/png");

        String code = app.config.code();
        String given = q.containsKey("k") ? q.get("k") : s.getCookies().read("k");
        if (given != null) {  // while locked, even the right code is refused
            if (locked()) return text(Response.Status.FORBIDDEN, app.str(R.string.err_locked));
            if (!code.equals(given)) wrongCode();
        }
        if (uri.equals("/") && code.equals(q.get("k"))) {  // from the QR code: remember it and clean the URL
            Response r = newFixedLengthResponse(Response.Status.REDIRECT_SEE_OTHER, MIME_PLAINTEXT, "");
            r.addHeader("Location", "/");
            r.addHeader("Set-Cookie", "k=" + code + "; Max-Age=315360000; Path=/");
            return r;
        }
        if (!code.equals(s.getCookies().read("k"))) {
            if (uri.equals("/")) return login();
            return text(Response.Status.UNAUTHORIZED, app.str(R.string.err_code_needed));
        }

        if (uri.equals("/")) return asset(app.getAssets().open("index.html"), "text/html; charset=utf-8");
        if (uri.startsWith("/photo/")) return photo(uri.substring(7), "1".equals(q.get("dl")));
        if (uri.equals("/photos.zip")) return zipAll();
        if (uri.startsWith("/thumb/")) return thumb(uri.substring(7));
        if (uri.equals("/api/state")) return json(state());
        if (s.getMethod() != Method.POST) return text(Response.Status.NOT_FOUND, app.str(R.string.err_not_found));

        String name = q.get("n");
        File f = name == null ? null : Photos.find(name);
        switch (uri) {
            case "/api/upload": return upload(files.get("photo"), q.get("photo"), "1".equals(q.get("show")));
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
                if (f == null || !app.config.uploaded().contains(name)) {
                    return text(Response.Status.FORBIDDEN, app.str(R.string.err_rotate_own));
                }
                if (!name.toLowerCase(java.util.Locale.US).matches(".*\\.jpe?g$")) {
                    return text(Response.Status.BAD_REQUEST, app.str(R.string.err_rotate_jpeg));
                }
                Photos.rotate(f, !"left".equals(q.get("dir")));
                new File(thumbs, name + ".jpg").delete();
                if (name.equals(app.current())) app.showNow(f);
                return ok();
            case "/api/delete":
                return delete(f);
            case "/api/settings":
                return settings(q);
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

    private JSONObject state() throws JSONException {
        Config c = app.config;
        Set<String> hidden = c.hidden(), own = c.uploaded();
        JSONArray photos = new JSONArray();
        long bytes = 0;
        for (File f : Photos.list()) {
            String n = f.getName();
            bytes += f.length();
            photos.put(new JSONObject().put("n", n).put("own", own.contains(n)).put("hidden", hidden.contains(n))
                    .put("t", f.lastModified() / 1000));  // changes when the file does: fresh thumbnails
        }
        return new JSONObject()
                .put("version", app.versionName())
                .put("current", app.current())
                .put("info", app.infoSeconds())
                .put("bytes", bytes)
                .put("update", new JSONObject().put("latest", app.updater.latest).put("status", app.updater.status()))
                .put("photos", photos)
                .put("settings", new JSONObject()
                        .put("lang", c.lang())
                        .put("slide", c.slideSeconds()).put("shuffle", c.shuffle())
                        .put("brightnessOffset", c.brightnessOffset()).put("offThreshold", c.offThreshold())
                        .put("sleepOn", c.sleepOn()).put("sleepFrom", c.sleepFrom()).put("sleepTo", c.sleepTo()));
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
        e.apply();
        return ok();
    }

    private static void putInt(SharedPreferences.Editor e, Map<String, String> q, String key, int min, int max) {
        try {
            if (q.containsKey(key)) e.putInt(key, Math.max(min, Math.min(max, Integer.parseInt(q.get(key).trim()))));
        } catch (NumberFormatException ignored) {
            // leave the setting as it was
        }
    }

    /** Saves an uploaded photo into the photo folder, never over an existing file. */
    private Response upload(String tmpPath, String original, boolean show) throws IOException {
        if (tmpPath == null || original == null) return text(Response.Status.BAD_REQUEST, app.str(R.string.err_no_photo));
        String name = Photos.safeName(original);
        if (name == null) return text(Response.Status.BAD_REQUEST, app.str(R.string.err_not_photo, original));
        File dest = new File(Photos.DIR, name);
        for (int i = 2; dest.exists(); i++) dest = new File(Photos.DIR, Photos.withSuffix(name, i));
        Photos.DIR.mkdirs();
        copy(new FileInputStream(tmpPath), new FileOutputStream(dest));
        Set<String> own = app.config.uploaded();
        own.add(dest.getName());
        app.config.edit().putStringSet("uploaded", own).apply();
        if (show) app.showNow(dest);
        return ok();
    }

    /** Deletes only photos added through this page; the frame's original photos can only be hidden. */
    private Response delete(File f) {
        Set<String> own = app.config.uploaded();
        if (f == null || !own.contains(f.getName())) return text(Response.Status.FORBIDDEN, app.str(R.string.err_delete_own));
        String n = f.getName();
        f.delete();
        // The stock app's thumbnail and luminance files for it, and our own thumbnail.
        new File(Photos.DIR, Photos.stockThumbName(n)).delete();
        new File(Photos.DIR, n + ".lum").delete();
        new File(thumbs, n + ".jpg").delete();
        own.remove(n);
        app.config.edit().putStringSet("uploaded", own).apply();
        return ok();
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
                        z.putNextEntry(new ZipEntry(f.getName()));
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

    /** Small preview: the stock thumbnail if there is one, else one we make once and keep in our cache. */
    private Response thumb(String name) throws IOException {
        File f = Photos.find(name);
        if (f == null) return text(Response.Status.NOT_FOUND, app.str(R.string.err_not_found));
        File t = new File(Photos.DIR, Photos.stockThumbName(f.getName()));
        String mime = "image/png";
        // Our own thumbnail for photos added here: the stock one may ignore a rotation made here.
        if (!t.isFile() || app.config.uploaded().contains(f.getName())) {
            t = new File(thumbs, f.getName() + ".jpg");
            mime = "image/jpeg";
            synchronized (this) {  // one decode at a time: 2 GB of RAM
                if (!t.isFile()) {
                    Bitmap b = Photos.decode(f, 400, 400);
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
