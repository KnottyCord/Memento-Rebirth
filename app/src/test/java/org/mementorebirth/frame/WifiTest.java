package org.mementorebirth.frame;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import java.io.File;
import java.io.FileOutputStream;

public class WifiTest {
    private static String[] read(String content) throws Exception {
        File f = File.createTempFile("WifiSetup", ".txt");
        FileOutputStream out = new FileOutputStream(f);
        out.write(content.getBytes("UTF-8"));
        out.close();
        try {
            return Wifi.read(f);
        } finally {
            f.delete();
        }
    }

    @Test
    public void readsNameAndPasswordLikeTheStockApp() throws Exception {
        String[] l = read("\uFEFFMy Home WiFi\r\nsecret pass\r\nFrame name\r\n");  // Notepad: BOM and CRLF
        assertEquals("My Home WiFi", l[0]);   // spaces in the name are kept
        assertEquals("secret pass", l[1]);
        assertEquals("", read("OpenNetwork")[1]);  // no password line: open network
        assertEquals("", read("")[0]);
    }
}
