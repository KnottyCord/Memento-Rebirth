package org.mementorebirth.frame;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Matrix;
import android.media.ExifInterface;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/** The photo folder. Read-only: nothing in this app writes to or deletes from it. */
final class Photos {
    static final File DIR = new File("/sdcard/Photos");
    private static final String[] EXT = {".jpg", ".jpeg", ".png", ".gif", ".bmp", ".webp"};

    private Photos() {}

    /** Photo files in DIR, sorted by name. Empty if the folder is missing. */
    static List<File> list() {
        List<File> out = new ArrayList<>();
        File[] files = DIR.listFiles();
        if (files != null) for (File f : files) if (f.isFile() && isPhoto(f.getName())) out.add(f);
        Collections.sort(out);
        return out;
    }

    static boolean isPhoto(String name) {
        String n = name.toLowerCase(Locale.US);
        if (n.startsWith(".")) return false;  // hidden files, e.g. macOS "._IMG_1234.jpg"
        if (n.contains(".thumb.")) return false;  // the stock app's low quality thumbnails
        for (String e : EXT) if (n.endsWith(e)) return true;
        return false;
    }

    /** The photo called {@code name} directly inside DIR, or null. Rejects paths like "../x". */
    static File find(String name) {
        if (name.indexOf('/') >= 0 || !isPhoto(name)) return null;
        File f = new File(DIR, name);
        return f.isFile() ? f : null;
    }

    /** The stock app's thumbnail of a photo: "dsc_2394.jpg" has "dsc_2394.thumb.png". */
    static String stockThumbName(String name) {
        int dot = name.lastIndexOf('.');
        return (dot > 0 ? name.substring(0, dot) : name) + ".thumb.png";
    }

    /** A safe file name for an upload (letters, digits, dot, dash, underscore), or null if not a photo. */
    static String safeName(String original) {
        String n = original.replace('\\', '/');
        n = n.substring(n.lastIndexOf('/') + 1);
        n = n.replaceAll("[^A-Za-z0-9._-]", "_").replaceAll("^[._]+", "");
        if (n.length() > 80) n = n.substring(n.length() - 80);
        return isPhoto(n) ? n : null;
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
