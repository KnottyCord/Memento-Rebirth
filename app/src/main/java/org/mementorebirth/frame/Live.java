package org.mementorebirth.frame;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.charset.Charset;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Live photos: the few seconds of movement some phones keep with a photo.
 * Samsung and Google (Motion Photos) put an MP4 at the end of the JPEG itself, announced in
 * its XMP ("MotionPhoto", older "MicroVideo"). Apple (Live Photos) keeps a separate video with
 * the same name: IMG_1234.JPG and IMG_1234.MOV in the same folder.
 */
final class Live {
    private static final Charset ASCII = Charset.forName("US-ASCII");
    private static final int HEAD = 96 * 1024;  // EXIF and XMP live in the first few dozen KB
    private static final Map<String, Boolean> known = new ConcurrentHashMap<>();

    static final class Clip {
        final File file;
        final long offset, length;
        final String mime;

        Clip(File file, long offset, long length, String mime) {
            this.file = file;
            this.offset = offset;
            this.length = length;
            this.mime = mime;
        }
    }

    /** The movement of this photo, or null. Reads the file: not for long lists (see isLive). */
    static Clip find(File photo) {
        File v = companion(photo);
        if (v != null) return new Clip(v, 0, v.length(), v.getName().toLowerCase(Locale.US).endsWith(".mov") ? "video/quicktime" : "video/mp4");
        long at = embedded(photo);
        return at > 0 ? new Clip(photo, at, photo.length() - at, "video/mp4") : null;
    }

    /** Whether this photo moves, as found by the last check(); false while not checked yet. */
    static boolean isLive(File photo) { return Boolean.TRUE.equals(known.get(key(photo))); }

    /**
     * Finds which photos move, remembered per file version so each file is read once. Each folder
     * is listed once for Apple videos; JPEGs read only their first 96 KB. Run off the UI thread.
     */
    static void check(List<File> photos) {
        Map<File, Set<String>> videos = new HashMap<>();
        for (File p : photos) {
            String k = key(p);
            if (known.containsKey(k)) continue;
            File dir = p.getParentFile();
            Set<String> v = videos.get(dir);
            if (v == null) {
                v = new HashSet<>();
                String[] names = dir == null ? null : dir.list();
                if (names != null) for (String n : names) if (isVideo(n)) v.add(base(n));
                videos.put(dir, v);
            }
            known.put(k, v.contains(base(p.getName())) || announcesMotion(p));
        }
    }

    private static String base(String name) {
        int dot = name.lastIndexOf('.');
        return (dot > 0 ? name.substring(0, dot) : name).toLowerCase(Locale.US);
    }

    private static String key(File f) { return f.getPath() + "|" + f.length() + "|" + f.lastModified(); }

    /** The video next to an Apple Live Photo (same name, .mov or .mp4, any case), or null. */
    static File companion(File photo) {
        String n = photo.getName();
        int dot = n.lastIndexOf('.');
        if (dot <= 0) return null;
        String base = n.substring(0, dot);
        File[] around = photo.getParentFile() == null ? null : photo.getParentFile().listFiles();
        if (around == null) return null;
        for (File f : around) {
            String m = f.getName();
            if (m.length() == base.length() + 4 && m.regionMatches(true, 0, base, 0, base.length())) {
                String ext = m.substring(base.length()).toLowerCase(Locale.US);
                if ((ext.equals(".mov") || ext.equals(".mp4")) && f.isFile()) return f;
            }
        }
        return null;
    }

    static boolean isVideo(String name) {
        String n = name.toLowerCase(Locale.US);
        return !n.startsWith(".") && (n.endsWith(".mov") || n.endsWith(".mp4"));
    }

    /** A JPEG whose XMP says it carries a video (Samsung, Google). */
    private static boolean announcesMotion(File f) {
        String n = f.getName().toLowerCase(Locale.US);
        if (!n.endsWith(".jpg") && !n.endsWith(".jpeg")) return false;
        String head = read(f, 0, HEAD);
        return head != null && (head.contains("MotionPhoto") || head.contains("MicroVideo"));
    }

    /** Where the MP4 inside a Motion Photo starts (its "ftyp" box), or -1. */
    static long embedded(File f) {
        if (!announcesMotion(f)) return -1;
        try {
            RandomAccessFile r = new RandomAccessFile(f, "r");
            try {
                byte[] buf = new byte[1 << 16];
                // The video follows the JPEG: look for the first "ftyp" after the metadata.
                for (long pos = 1024; pos < r.length(); pos += buf.length - 8) {
                    r.seek(pos);
                    int n = r.read(buf);
                    for (int i = 4; i + 4 <= n; i++) {
                        if (buf[i] == 'f' && buf[i + 1] == 't' && buf[i + 2] == 'y' && buf[i + 3] == 'p') return pos + i - 4;
                    }
                    if (n < buf.length) break;
                }
            } finally {
                r.close();
            }
        } catch (IOException e) {
            // unreadable: no movement
        }
        return -1;
    }

    /**
     * Whether the clip is HEVC (H.265, the default on recent iPhones): this frame's player crashes
     * on it (tested), so the frame keeps those photos still; browsers can still play them.
     * Looks for the "hvc1" / "hev1" sample entry inside the "moov" box only.
     */
    static boolean hevc(Clip c) {
        try {
            RandomAccessFile r = new RandomAccessFile(c.file, "r");
            try {
                long pos = c.offset, end = c.offset + c.length;
                while (pos + 8 <= end) {
                    r.seek(pos);
                    long size = r.readInt() & 0xFFFFFFFFL;
                    int type = r.readInt();
                    if (size == 1) size = r.readLong();  // 64-bit size
                    else if (size == 0) size = end - pos;  // to the end
                    if (size < 8) return false;
                    if (type == 0x6D6F6F76 && size < (8 << 20)) {  // "moov", read it whole
                        byte[] b = new byte[(int) size];
                        r.seek(pos);
                        r.readFully(b);
                        String s = new String(b, ASCII);
                        return s.contains("hvc1") || s.contains("hev1");
                    }
                    pos += size;
                }
            } finally {
                r.close();
            }
        } catch (IOException e) {
            return true;  // unreadable: don't try it on the frame
        }
        return false;
    }

    private static String read(File f, long at, int max) {
        try {
            RandomAccessFile r = new RandomAccessFile(f, "r");
            try {
                byte[] b = new byte[(int) Math.min(max, Math.max(0, r.length() - at))];
                r.seek(at);
                r.readFully(b);
                return new String(b, ASCII);
            } finally {
                r.close();
            }
        } catch (IOException e) {
            return null;
        }
    }
}
