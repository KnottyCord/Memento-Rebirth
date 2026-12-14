package org.mementorebirth.frame;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class AlbumsTest {
    private static Albums.Album album(String id, String from, String to, int hFrom, int hTo, String... photos) {
        Albums.Album a = new Albums.Album();
        a.id = id;
        a.name = id;
        a.from = from;
        a.to = to;
        a.hFrom = hFrom;
        a.hTo = hTo;
        a.photos.addAll(Arrays.asList(photos));
        return a;
    }

    @Test
    public void datesAndHoursWrap() {
        Albums.Album winter = album("w", "12-01", "02-28", -1, -1, "a");
        assertTrue(winter.inSeason(12, 1, 0));
        assertTrue(winter.inSeason(1, 15, 12));
        assertTrue(winter.inSeason(2, 28, 23));
        assertFalse(winter.inSeason(3, 1, 12));
        assertFalse(winter.inSeason(11, 30, 12));

        Albums.Album autumn = album("a", "09-22", "12-20", -1, -1, "b");
        assertTrue(autumn.inSeason(10, 5, 9));
        assertFalse(autumn.inSeason(12, 21, 9));

        Albums.Album night = album("n", "", "", 22, 6, "c");  // every day, 22:00 to 6:00
        assertTrue(night.inSeason(5, 5, 23));
        assertTrue(night.inSeason(5, 5, 5));
        assertFalse(night.inSeason(5, 5, 6));
        assertFalse(night.inSeason(5, 5, 12));

        Albums.Album mornings = album("m", "", "", 6, 11, "d");
        assertTrue(mornings.inSeason(5, 5, 6));
        assertFalse(mornings.inSeason(5, 5, 11));

        assertFalse(album("x", "", "", -1, -1, "e").inSeason(5, 5, 5));   // no schedule
        assertFalse(album("y", "01-01", "12-31", -1, -1).inSeason(5, 5, 5)); // no photos
    }

    @Test
    public void seasonBeatsChosenBeatsAll() {
        List<Albums.Album> all = Arrays.asList(
                album("autumn", "09-22", "12-20", -1, -1, "leaf.jpg", "pumpkin.jpg"),
                album("family", "", "", -1, -1, "kids.jpg", "leaf.jpg"));
        Set<String> none = Collections.emptySet(), family = new HashSet<>(Collections.singletonList("family"));

        assertEquals(new HashSet<>(Arrays.asList("leaf.jpg", "pumpkin.jpg")), Albums.showing(all, family, 10, 1, 12));
        assertEquals(new HashSet<>(Arrays.asList("kids.jpg", "leaf.jpg")), Albums.showing(all, family, 6, 1, 12));
        assertNull(Albums.showing(all, none, 6, 1, 12));
    }

    @Test
    public void monthDayIsChecked() {
        assertEquals("09-22", Albums.monthDay("09-22"));
        assertEquals("", Albums.monthDay("13-01"));
        assertEquals("", Albums.monthDay("9-22"));
        assertEquals("", Albums.monthDay(null));
    }
}
