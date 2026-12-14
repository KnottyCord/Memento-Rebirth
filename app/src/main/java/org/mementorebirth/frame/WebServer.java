package org.mementorebirth.frame;

import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.List;

import fi.iki.elonen.NanoHTTPD;

/**
 * LAN web app. Read-only: it lists and shows the photos but never changes the photo folder.
 *
 * <pre>
 * /                 the web app (assets/web/index.html)
 * /assets/...       its fonts and icons (assets/web/...)
 * /api/frame        frame status and photo list, JSON
 * /photos/NAME      the original photo
 * /thumbs/NAME      a small JPEG of the photo, made once and kept in the app's cache
 * </pre>
 */
final class WebServer extends NanoHTTPD {
    static final int THUMB_PX = 640;  // fits a grid tile at 2x pixel density

    private final Context context;
    private final File thumbDir;
    private final String version;

    WebServer(Context context, int port) {
        super(port);
        this.context = context.getApplicationContext();
        thumbDir = new File(context.getCacheDir(), "thumbs");
        String v;
        try {
            v = context.getPackageManager().getPackageInfo(context.getPackageName(), 0).versionName;
        } catch (PackageManager.NameNotFoundException e) {
            v = "?";
        }
        version = v;
    }

    @Override
    public Response serve(IHTTPSession session) {
        String uri = session.getUri();
        if (uri.equals("/")) return asset("index.html", "no-cache");
        if (uri.startsWith("/assets/")) return asset(uri.substring("/assets/".length()), "max-age=604800");
        if (uri.equals("/api/frame")) return json(frame());
        if (uri.startsWith("/photos/")) return photo(uri.substring("/photos/".length()));
        if (uri.startsWith("/thumbs/")) return thumb(uri.substring("/thumbs/".length()));
        return notFound();
    }

    private Response asset(String path, String cache) {
        if (path.isEmpty() || path.contains("..")) return notFound();
        try {
            InputStream in = context.getAssets().open("web/" + path);
            Response r = newChunkedResponse(Response.Status.OK, mime(path), in);
            r.addHeader("Cache-Control", cache);
            return r;
        } catch (IOException e) {
            return notFound();
        }
    }

    private static String mime(String path) {
        if (path.endsWith(".html")) return "text/html; charset=utf-8";
        if (path.endsWith(".svg")) return "image/svg+xml";
        if (path.endsWith(".woff2")) return "font/woff2";
        return getMimeTypeForFile(path);
    }

    private JSONObject frame() {
        JSONObject o = new JSONObject();
        try {
            List<File> photos = Photos.list();
            JSONArray list = new JSONArray();
            long used = 0;
            for (File f : photos) {
                list.put(new JSONObject()
                        .put("name", f.getName())
                        .put("size", f.length())
                        .put("modified", f.lastModified()));
                used += f.length();
            }
            o.put("version", version)
                    .put("ip", MainActivity.ipAddress() == null ? JSONObject.NULL : MainActivity.ipAddress())
                    .put("port", MainActivity.PORT)
                    .put("folder", Photos.DIR.getPath())
                    .put("showing", MainActivity.showing == null ? JSONObject.NULL : MainActivity.showing)
                    .put("slideSeconds", MainActivity.SLIDE_MS / 1000)
                    .put("fadeSeconds", MainActivity.FADE_MS / 1000)
                    .put("storage", new JSONObject()
                            .put("free", Photos.DIR.getUsableSpace())
                            .put("total", Photos.DIR.getTotalSpace())
                            .put("photos", used))
                    .put("photos", list);
        } catch (JSONException e) {
            Log.w(MainActivity.TAG, "json", e);  // only thrown for NaN numbers; we have none
        }
        return o;
    }

    private static Response json(JSONObject o) {
        Response r = newFixedLengthResponse(Response.Status.OK, "application/json; charset=utf-8", o.toString());
        r.addHeader("Cache-Control", "no-store");
        return r;
    }

    private Response photo(String name) {
        File f = Photos.find(name);
        return f == null ? notFound() : file(f, getMimeTypeForFile(f.getName()));
    }

    // ponytail: old thumbnails stay in the cache until Android clears it; prune if it ever matters
    private Response thumb(String name) {
        File f = Photos.find(name);
        if (f == null) return notFound();
        File t = new File(thumbDir, f.lastModified() + "-" + f.getName() + ".jpg");
        if (!t.isFile() && !makeThumb(f, t)) return notFound();
        return file(t, "image/jpeg");
    }

    /** One decode at a time, so a gallery full of thumbnails never competes with the slideshow for memory. */
    private static synchronized boolean makeThumb(File photo, File thumb) {
        if (thumb.isFile()) return true;  // another request made it while we waited
        File dir = thumb.getParentFile();
        if (!dir.isDirectory() && !dir.mkdirs()) return false;
        File tmp = new File(dir, thumb.getName() + ".tmp");
        Bitmap b = null;
        try {
            b = Photos.decode(photo, THUMB_PX, THUMB_PX);
            OutputStream out = new FileOutputStream(tmp);
            try {
                b.compress(Bitmap.CompressFormat.JPEG, 82, out);
            } finally {
                out.close();
            }
            return tmp.renameTo(thumb);
        } catch (IOException | OutOfMemoryError e) {
            Log.w(MainActivity.TAG, "no thumbnail for " + photo, e);
            tmp.delete();
            return false;
        } finally {
            if (b != null) b.recycle();
        }
    }

    private static Response file(File f, String mime) {
        try {
            Response r = newFixedLengthResponse(Response.Status.OK, mime, new FileInputStream(f), f.length());
            r.addHeader("Cache-Control", "max-age=86400");  // the web app adds ?v=<modified> to the URL
            return r;
        } catch (IOException e) {
            return notFound();
        }
    }

    private static Response notFound() {
        return newFixedLengthResponse(Response.Status.NOT_FOUND, MIME_PLAINTEXT, "Not found");
    }
}
