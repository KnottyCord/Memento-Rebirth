package org.mementorebirth.frame;

import android.net.Uri;
import android.text.TextUtils;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.util.List;

import fi.iki.elonen.NanoHTTPD;

/** LAN web page: frame IP and the photo list. Read-only for now; uploads come in version 2. */
final class WebServer extends NanoHTTPD {

    WebServer(int port) {
        super(port);
    }

    @Override
    public Response serve(IHTTPSession session) {
        String uri = session.getUri();
        if (uri.startsWith("/photos/")) return photo(uri.substring("/photos/".length()));
        if (!uri.equals("/")) return notFound();

        String ip = MainActivity.ipAddress();
        List<File> photos = Photos.list();
        StringBuilder h = new StringBuilder()
                .append("<!doctype html><meta charset=utf-8>")
                .append("<meta name=viewport content='width=device-width,initial-scale=1'>")
                .append("<title>Memento Rebirth</title>")
                .append("<style>body{font-family:sans-serif;max-width:40em;margin:2em auto;padding:0 1em}")
                .append("li{margin:.3em 0}</style>")
                .append("<h1>Memento Rebirth</h1>")
                .append("<p>Frame IP: <b>").append(ip == null ? "no network" : ip).append("</b></p>")
                .append("<h2>").append(photos.size()).append(" photos in ")
                .append(TextUtils.htmlEncode(Photos.DIR.getPath())).append("</h2><ol>");
        for (File f : photos) {
            h.append("<li><a href='/photos/").append(Uri.encode(f.getName())).append("'>")
                    .append(TextUtils.htmlEncode(f.getName())).append("</a> (")
                    .append(f.length() / 1024).append(" KB)");
        }
        h.append("</ol>");
        return newFixedLengthResponse(Response.Status.OK, "text/html; charset=utf-8", h.toString());
    }

    private Response photo(String name) {
        File f = Photos.find(name);
        if (f == null) return notFound();
        try {
            return newFixedLengthResponse(Response.Status.OK, getMimeTypeForFile(f.getName()),
                    new FileInputStream(f), f.length());
        } catch (FileNotFoundException e) {
            return notFound();
        }
    }

    private static Response notFound() {
        return newFixedLengthResponse(Response.Status.NOT_FOUND, MIME_PLAINTEXT, "Not found");
    }
}
