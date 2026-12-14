#!/usr/bin/env python3
"""Serve the frame's web app from a PC, for working on the UI without the frame.

Mirrors WebServer.java: the same routes and the same /api/frame JSON, read from a local
photo folder. Read-only, like the frame. The "photo on screen" changes every 15 s.

    python3 tools/webui_dev.py PHOTO_DIR [PORT]     then open http://localhost:8080
"""
import io
import json
import mimetypes
import os
import random
import shutil
import sys
import time
from http.server import ThreadingHTTPServer, BaseHTTPRequestHandler
from urllib.parse import unquote, urlsplit

WEB = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "app", "src", "main", "assets", "web")
EXT = (".jpg", ".jpeg", ".png", ".gif", ".bmp", ".webp")
SLIDE_S = 15
PHOTOS = sys.argv[1] if len(sys.argv) > 1 else "."
PORT = int(sys.argv[2]) if len(sys.argv) > 2 else 8080

try:
    from PIL import Image, ImageOps
except ImportError:  # thumbnails fall back to the original file
    Image = None


def photos():
    if not os.path.isdir(PHOTOS):
        return []
    names = [n for n in os.listdir(PHOTOS)
             if not n.startswith(".") and n.lower().endswith(EXT) and os.path.isfile(os.path.join(PHOTOS, n))]
    return sorted(names)


def find(name):  # same rule as Photos.find: no sub-folders, photo extensions only
    return os.path.join(PHOTOS, name) if "/" not in name and name in photos() else None


def frame():
    names = photos()
    used = sum(os.path.getsize(os.path.join(PHOTOS, n)) for n in names)
    du = shutil.disk_usage(PHOTOS if os.path.isdir(PHOTOS) else ".")
    showing = random.Random(int(time.time() // SLIDE_S)).choice(names) if names else None
    return {
        "version": "dev", "ip": "127.0.0.1", "port": PORT, "folder": "/sdcard/Photos",
        "showing": showing, "slideSeconds": SLIDE_S, "fadeSeconds": 1,
        "storage": {"free": du.free, "total": du.total, "photos": used},
        "photos": [{"name": n, "size": os.path.getsize(os.path.join(PHOTOS, n)),
                    "modified": int(os.path.getmtime(os.path.join(PHOTOS, n)) * 1000)} for n in names],
    }


class Handler(BaseHTTPRequestHandler):
    def send(self, code, body, mime, cache="no-store"):
        self.send_response(code)
        self.send_header("Content-Type", mime)
        self.send_header("Content-Length", str(len(body)))
        self.send_header("Cache-Control", cache)
        self.end_headers()
        self.wfile.write(body)

    def do_GET(self):
        path = unquote(urlsplit(self.path).path)
        if path == "/":
            return self.file(os.path.join(WEB, "index.html"))
        if path.startswith("/assets/") and ".." not in path:
            return self.file(os.path.join(WEB, path[len("/assets/"):]))
        if path == "/api/frame":
            return self.send(200, json.dumps(frame()).encode(), "application/json; charset=utf-8")
        if path.startswith("/photos/") and find(path[8:]):
            return self.file(find(path[8:]))
        if path.startswith("/thumbs/") and find(path[8:]):
            return self.thumb(find(path[8:]))
        self.send(404, b"Not found", "text/plain")

    def file(self, f):
        if not os.path.isfile(f):
            return self.send(404, b"Not found", "text/plain")
        mime = "font/woff2" if f.endswith(".woff2") else mimetypes.guess_type(f)[0] or "application/octet-stream"
        with open(f, "rb") as fh:
            self.send(200, fh.read(), mime, "no-cache")

    def thumb(self, f):
        if Image is None:
            return self.file(f)
        im = ImageOps.exif_transpose(Image.open(f)).convert("RGB")
        im.thumbnail((640, 640))
        buf = io.BytesIO()
        im.save(buf, "JPEG", quality=82)
        self.send(200, buf.getvalue(), "image/jpeg", "max-age=86400")

    def log_message(self, *a):
        pass


if __name__ == "__main__":
    print(f"Memento Rebirth web app on http://localhost:{PORT}  (photos: {os.path.abspath(PHOTOS)})")
    ThreadingHTTPServer(("127.0.0.1", PORT), Handler).serve_forever()
