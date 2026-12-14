package org.mementorebirth.frame;

import android.os.StatFs;
import android.util.Log;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.List;
import java.util.Set;
import java.util.zip.CRC32;

/**
 * Storage on the frame and on USB keys: where new photos go, and copying or moving the frame's
 * photos to a USB key. A move only deletes a photo from the frame after its copy on the key has
 * been read back and matches.
 */
final class Storage {
    // ponytail: fixed margin; below it new photos go to a USB key if one is plugged in
    static final long LOW_SPACE = 300L * 1024 * 1024;

    // The running copy or move, shown on the web page. One at a time.
    static volatile String job = "";          // "", "copy" or "move"
    static volatile int jobDone, jobTotal, jobFailed;
    static volatile String jobError = "";

    private Storage() {}

    static long free(File dir) {
        try {
            StatFs s = new StatFs(dir.getPath());
            return (long) s.getAvailableBlocks() * s.getBlockSize();
        } catch (IllegalArgumentException e) {
            return 0;
        }
    }

    static long total(File dir) {
        try {
            StatFs s = new StatFs(dir.getPath());
            return (long) s.getBlockCount() * s.getBlockSize();
        } catch (IllegalArgumentException e) {
            return 0;
        }
    }

    /** True if the app can write on this key (Android 4.4 may only let it read). */
    static boolean writable(File key) {
        File d = new File(key, "Photos");
        if (!d.isDirectory() && !d.mkdirs()) return false;
        return d.canWrite();
    }

    /** First USB key the app can write on, or null. */
    static File writableKey() {
        for (File k : Photos.usbKeys()) if (writable(k)) return k;
        return null;
    }

    /** New photos: on the USB key if chosen or if the frame is nearly full, else on the frame. */
    static File uploadDir(Config cfg, long size) {
        File key = writableKey();
        boolean full = cfg.usbWhenFull() && free(Photos.DIR.getParentFile()) - size < LOW_SPACE;
        if (key != null && ("usb".equals(cfg.saveTo()) || full)) {
            return new File(key, "Photos");
        }
        return Photos.DIR;
    }

    /** The stock app's thumbnail and luminance files next to a photo on the frame. */
    static void deleteStockExtras(File f) {
        if (!f.getParentFile().equals(Photos.DIR)) return;
        new File(Photos.DIR, Photos.stockThumbName(f.getName())).delete();
        new File(Photos.DIR, f.getName() + ".lum").delete();
    }

    /** Copies (or moves) every photo on the frame to the first writable USB key, in the background. */
    static synchronized boolean start(final Config cfg, final boolean move) {
        if (!job.isEmpty()) return false;
        final File key = writableKey();
        if (key == null) return false;
        final List<File> photos = Photos.listDir(Photos.DIR);
        job = move ? "move" : "copy";
        jobDone = jobFailed = 0;
        jobTotal = photos.size();
        jobError = "";
        new Thread("storage") {
            @Override
            public void run() {
                try {
                    long need = 0;
                    for (File f : photos) need += f.length();
                    if (need > free(key)) {
                        jobError = "space";
                        return;
                    }
                    File dir = new File(key, "Photos");
                    dir.mkdirs();
                    for (File f : photos) {
                        try {
                            File dest = transfer(f, dir);
                            if (move) {
                                remap(cfg, Photos.id(f), Photos.id(dest));
                                if (f.delete()) deleteStockExtras(f);
                            }
                            jobDone++;
                        } catch (IOException e) {
                            jobFailed++;
                            Log.w(MainActivity.TAG, "storage " + f, e);
                        }
                    }
                } finally {
                    job = "";
                }
            }
        }.start();
        return true;
    }

    /** Copies f into dir and checks the copy; an identical file already there counts as copied. */
    static File transfer(File f, File dir) throws IOException {
        long sum = crc(f);
        File dest = new File(dir, f.getName());
        for (int i = 2; dest.exists(); i++) {
            if (dest.length() == f.length() && crc(dest) == sum) return dest;  // copied before
            dest = new File(dir, Photos.withSuffix(f.getName(), i));
        }
        InputStream in = new FileInputStream(f);
        OutputStream out = new FileOutputStream(dest);
        try {
            byte[] buf = new byte[65536];
            for (int n; (n = in.read(buf)) > 0; ) out.write(buf, 0, n);
        } finally {
            in.close();
            out.close();
        }
        if (dest.length() != f.length() || crc(dest) != sum) {
            dest.delete();
            throw new IOException("copy does not match: " + dest);
        }
        return dest;
    }

    static long crc(File f) throws IOException {
        CRC32 c = new CRC32();
        InputStream in = new FileInputStream(f);
        try {
            byte[] buf = new byte[65536];
            for (int n; (n = in.read(buf)) > 0; ) c.update(buf, 0, n);
        } finally {
            in.close();
        }
        return c.getValue();
    }

    /** A moved photo keeps its "added here" and "skipped" marks. */
    private static synchronized void remap(Config cfg, String from, String to) {
        Set<String> own = cfg.uploaded(), hidden = cfg.hidden();
        if (own.remove(from)) own.add(to);
        if (hidden.remove(from)) hidden.add(to);
        cfg.edit().putStringSet("uploaded", own).putStringSet("hidden", hidden).apply();
        Albums.rename(cfg, from, to);
    }
}
