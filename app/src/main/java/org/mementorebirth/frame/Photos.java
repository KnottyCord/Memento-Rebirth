package org.mementorebirth.frame;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Rect;
import android.media.ExifInterface;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * The photos: the frame's folder plus the Photos folder of any USB key. A photo's id is its
 * name inside the frame's folder, or "usb/<key>/<name>" on a USB key.
 */
final class Photos {
    static final File DIR = new File("/sdcard/Photos");
    static final String USB_PREFIX = "usb/";
    private static final String[] EXT = {".jpg", ".jpeg", ".png", ".gif", ".bmp", ".webp"};

    private Photos() {}

    /** Every photo: the frame's folder, then each USB key's Photos folder, each sorted by name. */
    static List<File> list() {
        List<File> out = listDir(DIR);
        for (File key : usbKeys()) out.addAll(withoutCopies(out, listDir(new File(key, "Photos"))));
        return out;
    }

    /** USB photos minus copies of photos already listed (same name and size, as Copy to USB makes). */
    static List<File> withoutCopies(List<File> listed, List<File> usb) {
        java.util.Set<String> have = new java.util.HashSet<>();
        for (File f : listed) have.add(f.getName() + "|" + f.length());
        List<File> out = new ArrayList<>();
        for (File f : usb) if (!have.contains(f.getName() + "|" + f.length())) out.add(f);
        return out;
    }

    static List<File> listDir(File dir) {
        List<File> out = new ArrayList<>();
        File[] files = dir.listFiles();
        if (files != null) for (File f : files) if (f.isFile() && isPhoto(f.getName())) out.add(f);
        Collections.sort(out);
        return out;
    }

    /** Mounted USB keys (folders like /storage/external_storage/sda1 that can be listed). */
    static List<File> usbKeys() {
        List<File> out = new ArrayList<>();
        File[] keys = Wifi.USB.listFiles();
        if (keys != null) for (File k : keys) {
            if (k.isDirectory() && k.getName().matches("sd[a-z][0-9]*") && k.list() != null) out.add(k);
        }
        Collections.sort(out);
        return out;
    }

    /** The id of a photo file (see the class comment). */
    static String id(File f) {
        File dir = f.getParentFile();
        if (dir.equals(DIR)) return f.getName();
        return USB_PREFIX + dir.getParentFile().getName() + "/" + f.getName();
    }

    static boolean onUsb(String id) { return id.startsWith(USB_PREFIX); }

    static boolean isPhoto(String name) {
        String n = name.toLowerCase(Locale.US);
        if (n.startsWith(".")) return false;  // hidden files, e.g. macOS "._IMG_1234.jpg"
        if (n.contains(".thumb.")) return false;  // the stock app's low quality thumbnails
        for (String e : EXT) if (n.endsWith(e)) return true;
        return false;
    }

    /** The photo with this id, or null. Rejects anything that could leave the photo folders ("../x"). */
    static File find(String id) {
        File dir = DIR;
        String name = id;
        if (onUsb(id)) {
            String[] p = id.substring(USB_PREFIX.length()).split("/", -1);
            if (p.length != 2 || !p[0].matches("sd[a-z][0-9]*")) return null;
            dir = new File(new File(Wifi.USB, p[0]), "Photos");
            name = p[1];
        }
        if (name.indexOf('/') >= 0 || name.indexOf('\\') >= 0 || !isPhoto(name)) return null;
        File f = new File(dir, name);
        return f.isFile() ? f : null;
    }

    /** The stock app's thumbnail of a photo: "dsc_2394.jpg" has "dsc_2394.thumb.png". */
    static String stockThumbName(String name) {
        int dot = name.lastIndexOf('.');
        return (dot > 0 ? name.substring(0, dot) : name) + ".thumb.png";
    }

    /** A safe file name for an upload (letters, digits, dot, dash, underscore), or null if not a photo. */
    static String safeName(String original) {
        String n = cleanName(original);
        return isPhoto(n) ? n : null;
    }

    /** Only the file name, with letters, digits, dot, dash and underscore. */
    static String cleanName(String original) {
        String n = original.replace('\\', '/');
        n = n.substring(n.lastIndexOf('/') + 1);
        n = n.replaceAll("[^A-Za-z0-9._-]", "_").replaceAll("^[._]+", "");
        return n.length() > 80 ? n.substring(n.length() - 80) : n;
    }

    /** "a.jpg", 2 gives "a-2.jpg". */
    static String withSuffix(String name, int i) {
        int dot = name.lastIndexOf('.');
        return name.substring(0, dot) + "-" + i + name.substring(dot);
    }

    /**
     * Largest power of two that still decodes at least as many pixels as the photo will use
     * once fitted inside reqW x reqH. A 6000x4000 photo on a 1920x1080 screen gives 2.
     */
    static int sampleSize(int w, int h, int reqW, int reqH) {
        int s = 1;
        while (w / (s * 2) >= reqW || h / (s * 2) >= reqH) s *= 2;
        return s;
    }

    /**
     * Decodes {@code f} upright (EXIF rotation applied) and no bigger than what fits in
     * reqW x reqH, so a 4K or 24 MP photo costs at most one screen of memory once shown.
     */
    static Bitmap decode(File f, int reqW, int reqH) throws IOException {
        int rotation = exifRotation(f);
        boolean sideways = rotation % 180 != 0;

        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(f.getPath(), o);
        if (o.outWidth <= 0 || o.outHeight <= 0) throw new IOException("not an image: " + f);
        int w = sideways ? o.outHeight : o.outWidth;
        int h = sideways ? o.outWidth : o.outHeight;

        o.inJustDecodeBounds = false;
        o.inSampleSize = sampleSize(w, h, reqW, reqH);
        Bitmap b = BitmapFactory.decodeFile(f.getPath(), o);
        if (b == null) throw new IOException("decode failed: " + f);

        int bw = sideways ? b.getHeight() : b.getWidth();
        int bh = sideways ? b.getWidth() : b.getHeight();
        float scale = Math.min(1f, Math.min((float) reqW / bw, (float) reqH / bh));
        if (scale == 1f && rotation == 0) return b;

        Matrix m = new Matrix();
        m.postScale(scale, scale);
        m.postRotate(rotation);
        Bitmap out = Bitmap.createBitmap(b, 0, 0, b.getWidth(), b.getHeight(), m, true);
        if (out != b) b.recycle();
        return out;
    }

    /** EXIF orientation after turning a quarter turn right (or left): 1, 6, 3, 8 are upright, 90, 180, 270. */
    static int turn(int orientation, boolean right) {
        int[] cycle = {ExifInterface.ORIENTATION_NORMAL, ExifInterface.ORIENTATION_ROTATE_90,
                ExifInterface.ORIENTATION_ROTATE_180, ExifInterface.ORIENTATION_ROTATE_270};
        int i = 0;
        while (i < 4 && cycle[i] != orientation) i++;
        if (i == 4) i = 0;  // missing or mirrored: start from upright
        return cycle[(i + (right ? 1 : 3)) % 4];
    }

    /** Writes the new orientation tag into the JPEG itself (photos added through the page only). */
    static void rotate(File f, boolean right) throws IOException {
        ExifInterface e = new ExifInterface(f.getPath());
        int o = e.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL);
        e.setAttribute(ExifInterface.TAG_ORIENTATION, String.valueOf(turn(o, right)));
        e.saveAttributes();
    }

    /**
     * True when a photo of this size does not fill a 3:2 frame, like vertical phone photos.
     * Memento's cloud turned every photo into a 3240x2160 picture with blurred sides; the
     * photos it sent are exactly 3:2 and are shown as they are.
     */
    static boolean needsFill(int w, int h) {
        return Math.abs(w * 2 - h * 3) > h * 3 / 50;  // more than 2% away from 3:2
    }

    /**
     * The cloud's look for photos that are not 3:2: the photo whole in the middle of a 3:2
     * picture, the rest filled with the same photo zoomed in and blurred. Recycles {@code b}.
     */
    static Bitmap fill(Bitmap b, int boxW, int boxH) {
        int h = Math.min(boxH, boxW * 2 / 3), w = h * 3 / 2;
        Bitmap out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);
        Paint smooth = new Paint(Paint.FILTER_BITMAP_FLAG);
        // Background: zoom to cover, shrink to 1/16, blur the tiny copy, then stretch it back.
        float cover = Math.max((float) w / b.getWidth(), (float) h / b.getHeight());
        int cw = Math.round(w / cover), ch = Math.round(h / cover);
        int cx = (b.getWidth() - cw) / 2, cy = (b.getHeight() - ch) / 2;
        Bitmap tiny = Bitmap.createBitmap(Math.max(1, w / 16), Math.max(1, h / 16), Bitmap.Config.ARGB_8888);
        new Canvas(tiny).drawBitmap(b, new Rect(cx, cy, cx + cw, cy + ch),
                new Rect(0, 0, tiny.getWidth(), tiny.getHeight()), smooth);
        blur(tiny, 2);
        blur(tiny, 2);
        c.drawBitmap(tiny, null, new Rect(0, 0, w, h), smooth);
        tiny.recycle();
        // The photo itself, whole and centered.
        float fit = Math.min((float) w / b.getWidth(), (float) h / b.getHeight());
        int fw = Math.round(b.getWidth() * fit), fh = Math.round(b.getHeight() * fit);
        c.drawBitmap(b, null, new Rect((w - fw) / 2, (h - fh) / 2, (w + fw) / 2, (h + fh) / 2), smooth);
        b.recycle();
        return out;
    }

    /** Box blur of radius r, in place (only used on a tiny bitmap). */
    private static void blur(Bitmap t, int r) {
        int w = t.getWidth(), h = t.getHeight();
        int[] p = new int[w * h], q = new int[w * h];
        t.getPixels(p, 0, w, 0, 0, w, h);
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int rr = 0, gg = 0, bb = 0, n = 0;
                for (int dy = -r; dy <= r; dy++) {
                    for (int dx = -r; dx <= r; dx++) {
                        int xx = Math.min(w - 1, Math.max(0, x + dx)), yy = Math.min(h - 1, Math.max(0, y + dy));
                        int c = p[yy * w + xx];
                        rr += (c >> 16) & 255; gg += (c >> 8) & 255; bb += c & 255; n++;
                    }
                }
                q[y * w + x] = 0xFF000000 | (rr / n) << 16 | (gg / n) << 8 | (bb / n);
            }
        }
        t.setPixels(q, 0, w, 0, 0, w, h);
    }

    private static int exifRotation(File f) {
        try {
            int o = new ExifInterface(f.getPath())
                    .getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL);
            if (o == ExifInterface.ORIENTATION_ROTATE_90) return 90;
            if (o == ExifInterface.ORIENTATION_ROTATE_180) return 180;
            if (o == ExifInterface.ORIENTATION_ROTATE_270) return 270;
        } catch (IOException ignored) {
            // no EXIF: show as stored
        }
        return 0;
    }
}
