package org.mementorebirth.frame;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.file.Files;

public class StorageTest {
    private static File file(File dir, String name, String content) throws Exception {
        File f = new File(dir, name);
        FileOutputStream out = new FileOutputStream(f);
        out.write(content.getBytes("UTF-8"));
        out.close();
        return f;
    }

    @Test
    public void copiesAndChecksNeverOverwrites() throws Exception {
        File from = Files.createTempDirectory("frame").toFile(), to = Files.createTempDirectory("usb").toFile();
        File a = file(from, "a.jpg", "photo A");
        File copied = Storage.transfer(a, to);
        assertEquals("a.jpg", copied.getName());
        assertEquals(Storage.crc(a), Storage.crc(copied));
        assertTrue(a.exists());                                        // a copy never touches the original

        assertEquals("a.jpg", Storage.transfer(a, to).getName());      // same file again: already there
        assertEquals(1, to.list().length);

        File other = file(Files.createTempDirectory("frame2").toFile(), "a.jpg", "another photo");
        assertEquals("a-2.jpg", Storage.transfer(other, to).getName()); // same name, different photo
        assertEquals("photo A", new String(Files.readAllBytes(copied.toPath()), "UTF-8"));
    }
}
