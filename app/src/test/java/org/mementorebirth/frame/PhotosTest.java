package org.mementorebirth.frame;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class PhotosTest {

    @Test
    public void sampleSizeNeverDecodesBelowScreenSize() {
        assertEquals(1, Photos.sampleSize(1920, 1080, 1920, 1080));
        assertEquals(2, Photos.sampleSize(3840, 2160, 1920, 1080));  // 4K landscape
        assertEquals(2, Photos.sampleSize(6000, 4000, 1920, 1080));  // 24 MP: 3000x2000 >= 1620x1080
        assertEquals(2, Photos.sampleSize(3000, 4000, 1920, 1080));  // portrait: height limits
        assertEquals(1, Photos.sampleSize(800, 600, 1920, 1080));    // small photos stay as they are
        assertEquals(8, Photos.sampleSize(16000, 9000, 1920, 1080));
    }

    @Test
    public void onlyPhotosAreListed() {
        assertTrue(Photos.isPhoto("IMG_0001.JPG"));
        assertTrue(Photos.isPhoto("party.jpeg"));
        assertTrue(Photos.isPhoto("scan.png"));
        assertFalse(Photos.isPhoto("._IMG_0001.jpg"));
        assertFalse(Photos.isPhoto("notes.txt"));
        assertFalse(Photos.isPhoto("dsc_2394.thumb.png"));  // stock thumbnail
        assertFalse(Photos.isPhoto("dsc_2394.jpg.lum"));
        assertFalse(Photos.isPhoto(".."));
    }

    @Test
    public void webServerCannotLeaveThePhotoFolder() {
        assertNull(Photos.find("../../data/system/packages.jpg"));
        assertNull(Photos.find("sub/dir.jpg"));
        assertNull(Photos.find("SetupData.json"));
    }

    @Test
    public void uploadNamesAreSafe() {
        assertEquals("IMG_1234.jpg", Photos.safeName("IMG_1234.jpg"));
        assertEquals("evil.jpg", Photos.safeName("../../evil.jpg"));
        assertEquals("evil.jpg", Photos.safeName("C:\\x\\evil.jpg"));
        assertEquals("No_l_.jpg", Photos.safeName("No\u00ebl .jpg"));
        assertNull(Photos.safeName("notes.txt"));
        assertNull(Photos.safeName(".jpg"));
        assertEquals("a-2.jpg", Photos.withSuffix("a.jpg", 2));
        assertEquals("dsc_2394.thumb.png", Photos.stockThumbName("dsc_2394.jpg"));
    }
}
