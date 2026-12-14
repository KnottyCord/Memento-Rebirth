package org.mementorebirth.frame;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.nio.file.Files;
import java.util.Arrays;

public class LiveTest {
    private static byte[] motionPhoto(int jpegLength) throws Exception {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        b.write(new byte[]{(byte) 0xFF, (byte) 0xD8});
        b.write("<x:xmpmeta><rdf:Description GCamera:MotionPhoto=\"1\"/></x:xmpmeta>".getBytes("US-ASCII"));
        while (b.size() < jpegLength - 2) b.write(0x55);
        b.write(new byte[]{(byte) 0xFF, (byte) 0xD9});
        b.write(new byte[]{0, 0, 0, 0x18});
        b.write("ftypmp42".getBytes("US-ASCII"));
        b.write(new byte[200]);
        return b.toByteArray();
    }

    @Test
    public void findsTheVideoInsideASamsungOrGoogleMotionPhoto() throws Exception {
        File dir = Files.createTempDirectory("live").toFile();
        File motion = new File(dir, "20261214_120000.jpg"), still = new File(dir, "plain.jpg");
        Files.write(motion.toPath(), motionPhoto(5000));
        Files.write(still.toPath(), new byte[]{(byte) 0xFF, (byte) 0xD8, 1, 2, 3, (byte) 0xFF, (byte) 0xD9});
        Live.Clip c = Live.find(motion);
        assertNotNull(c);
        assertEquals(5000, c.offset);
        assertEquals(motion.length() - 5000, c.length);
        assertNull(Live.find(still));
        Live.check(Arrays.asList(motion, still));
        assertTrue(Live.isLive(motion));
        assertFalse(Live.isLive(still));
    }

    @Test
    public void pairsAnApplePhotoWithItsVideo() throws Exception {
        File dir = Files.createTempDirectory("live").toFile();
        File photo = new File(dir, "IMG_1234.JPG"), video = new File(dir, "IMG_1234.MOV"), alone = new File(dir, "IMG_9.JPG");
        Files.write(photo.toPath(), new byte[10]);
        Files.write(video.toPath(), new byte[20]);
        Files.write(alone.toPath(), new byte[10]);
        Live.Clip c = Live.find(photo);
        assertEquals(video, c.file);
        assertEquals("video/quicktime", c.mime);
        assertNull(Live.find(alone));
        Live.check(Arrays.asList(photo, alone));
        assertTrue(Live.isLive(photo));
        assertFalse(Live.isLive(alone));
        assertTrue(Live.isVideo("clip.MP4"));
        assertFalse(Live.isVideo("._IMG_1234.MOV"));
    }

    private static byte[] box(String type, byte[] body) throws Exception {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        int n = 8 + body.length;
        b.write(new byte[]{(byte) (n >>> 24), (byte) (n >>> 16), (byte) (n >>> 8), (byte) n});
        b.write(type.getBytes("US-ASCII"));
        b.write(body);
        return b.toByteArray();
    }

    @Test
    public void tellsHevcClipsFromH264Ones() throws Exception {
        File dir = Files.createTempDirectory("live").toFile();
        for (String codec : new String[]{"hvc1", "avc1"}) {
            ByteArrayOutputStream mp4 = new ByteArrayOutputStream();
            mp4.write(box("ftyp", "qt  ".getBytes("US-ASCII")));
            mp4.write(box("mdat", "hvc1 is not a sample entry here".getBytes("US-ASCII")));  // only moov counts
            mp4.write(box("moov", box("trak", box("stsd", codec.getBytes("US-ASCII")))));
            File f = new File(dir, codec + ".mov");
            Files.write(f.toPath(), mp4.toByteArray());
            Live.Clip c = new Live.Clip(f, 0, f.length(), "video/quicktime");
            assertEquals(codec.equals("hvc1"), Live.hevc(c));
        }
    }
}
