#!/usr/bin/env python3
"""Serve the frame's web pages from a PC, for working on them without the frame.

Mirrors WebServer.java (routes, JSON, POST actions) over a local photo folder. Uploads,
deletes and rotations really change that folder, so point it at a copy. Settings, skipped
photos and Wi-Fi are kept in memory. Pillow, if installed, makes real previews and rotations.

    python3 tools/webui_dev.py PHOTO_DIR [PORT]      then open http://localhost:8080
    http://localhost:8080/__setup                     the page phones see on the frame's hotspot
    Turn "Require an access code" on in Settings to see the sign-in page (code 1234).
"""
import email.parser
import email.policy
import io
import json
import mimetypes
import os
import shutil
import sys
import time
import zipfile
from http.server import ThreadingHTTPServer, BaseHTTPRequestHandler
from urllib.parse import parse_qs, quote, unquote, urlsplit

ASSETS = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "app", "src", "main", "assets")
LOGO = os.path.join(ASSETS, "..", "res", "drawable-nodpi", "logo.png")
EXT = (".jpg", ".jpeg", ".png", ".gif", ".bmp", ".webp")
PHOTOS = os.path.abspath(sys.argv[1] if len(sys.argv) > 1 else ".")
PORT = int(sys.argv[2]) if len(sys.argv) > 2 else 8080

try:
    from PIL import Image, ImageOps
except ImportError:
    Image = None

S = {  # what the frame keeps in Config
    "lang": "en", "livePhotos": True, "slide": 15, "shuffle": True, "brightnessOffset": 0, "offThreshold": 3, "sleepOn": False,
    "sleepFrom": 23, "sleepTo": 7, "requireCode": False, "code": "1234", "saveTo": "frame",
    "hotspotOpen": True, "usbWhenFull": False,
    "clock": "off", "clockFont": "thin", "clock24": False, "clockDate": True, "clockPos": "br", "weatherOn": False,
    "weatherPos": "bl", "forecast": False, "effects": False, "units": "c", "clockSize": "m", "weatherSize": "m",
}
PLACE = {"place": "", "lat": "", "lon": ""}
hidden, own = set(), set()
ALBUMS, SHOW = [], set()  # Albums.java: labels, with optional yearly dates and daily hours


def in_season(a):  # Album.inSeason
    if not (a["from"] or a["hFrom"] >= 0) or not a["photos"]:
        return False
    t = time.localtime()
    if a["from"]:
        md, x, y = t.tm_mon * 100 + t.tm_mday, int(a["from"].replace("-", "")), int(a["to"].replace("-", ""))
        if (md < x or md > y) if x <= y else (md < x and md > y):
            return False
    if a["hFrom"] >= 0 and a["hFrom"] != a["hTo"]:
        h, x, y = t.tm_hour, a["hFrom"], a["hTo"]
        if (h < x or h >= y) if x < y else (h < x and h >= y):
            return False
    return True
current = [None]
WIFI = {"ssid": "Home", "level": 3, "hotspot": False, "result": "", "networks": [
    {"ssid": "Home", "ip": "192.168.1.51", "level": 3, "secure": True},
    {"ssid": "Neighbour 5G", "ip": "", "level": 1, "secure": True},
    {"ssid": "Cafe guest", "ip": "", "level": 2, "secure": False},
    {"ssid": "Upstairs", "ip": "", "level": 2, "secure": True}, {"ssid": "Printer", "ip": "", "level": 1, "secure": True},
    {"ssid": "Garage", "ip": "", "level": 1, "secure": True}, {"ssid": "Street", "ip": "", "level": 0, "secure": False}]}


def names():
    if not os.path.isdir(PHOTOS):
        return []
    return sorted(n for n in os.listdir(PHOTOS) if not n.startswith(".") and n.lower().endswith(EXT))


def companion(name):  # Live.companion: an Apple Live Photo's video next to it (Samsung's inside isn't mirrored)
    base = os.path.splitext(name)[0].lower()
    for n in os.listdir(PHOTOS):
        if os.path.splitext(n)[0].lower() == base and n.lower().endswith((".mov", ".mp4")):
            return os.path.join(PHOTOS, n)
    return None


def find(name):  # Photos.find: a photo directly in the folder, nothing else
    return os.path.join(PHOTOS, name) if "/" not in name and name in names() else None


def state():
    ns = names()
    if current[0] not in ns:
        current[0] = ns[0] if ns else None
    du = shutil.disk_usage(PHOTOS)
    return {
        "version": "dev", "current": current[0], "info": 0,
        "bytes": sum(os.path.getsize(os.path.join(PHOTOS, n)) for n in ns),
        "update": {"latest": "", "status": "You have the latest version (dev)", "busy": False, "installing": False},
        "photos": [dict({"n": n, "own": n in own, "hidden": n in hidden, "t": int(os.path.getmtime(os.path.join(PHOTOS, n)))},
                         **({"live": True} if companion(n) else {})) for n in ns],
        "albums": [dict(a, on=in_season(a)) for a in ALBUMS], "showAlbums": sorted(SHOW),
        "settings": S,
        "weather": dict(PLACE, **({"temp": "8\u00b0", "code": 51, "icon": "drizzle", "at": int(time.time() * 1000)} if PLACE["place"] else {})),
        "storage": {"free": du.free, "total": du.total, "usb": [], "job": "", "done": 0, "jobTotal": 0, "failed": 0, "error": ""},
        "status": {"cpu": 12, "appMb": 41, "freeMb": 870, "tempC": 52, "uptimeH": 5},
    }


class Handler(BaseHTTPRequestHandler):
    def send(self, code, body, mime="text/plain; charset=utf-8", headers=()):
        if isinstance(body, str):
            body = body.encode()
        self.send_response(code)
        self.send_header("Content-Type", mime)
        self.send_header("Content-Length", str(len(body)))
        self.send_header("Cache-Control", "no-store")
        for k, v in headers:
            self.send_header(k, v)
        self.end_headers()
        self.wfile.write(body)

    def file(self, path, mime=None, headers=()):
        if not path or not os.path.isfile(path):
            return self.send(404, "Not found")
        with open(path, "rb") as f:
            self.send(200, f.read(), mime or mimetypes.guess_type(path)[0] or "application/octet-stream", headers)

    def page(self, name):
        with open(os.path.join(ASSETS, name), encoding="utf-8") as f:
            html = f.read().replace("__LANG__", S["lang"]).replace("__HOME__", "http://localhost:%d" % PORT).replace("__PORT__", ":%d" % PORT)
        self.send(200, html, "text/html; charset=utf-8")

    def cookie(self):
        for part in (self.headers.get("Cookie") or "").split(";"):
            k, _, v = part.strip().partition("=")
            if k == "k":
                return v
        return None

    def do_GET(self):
        u = urlsplit(self.path)
        path, q = unquote(u.path), {k: v[0] for k, v in parse_qs(u.query).items()}
        if path == "/__setup":
            return self.page("setup.html")
        if path.startswith("/weather/") and path.endswith(".png") and ".." not in path:
            return self.file(os.path.join(ASSETS, path[1:]), "image/png")
        if path == "/logo.png":
            return self.file(LOGO, "image/png")
        if path.startswith("/ui/") and ".." not in path:
            return self.file(os.path.join(ASSETS, "ui", path[4:]), "font/woff2" if path.endswith(".woff2") else None)
        if path == "/" and "k" in q and (not S["requireCode"] or q["k"] == S["code"]):
            return self.send(303, "", headers=[("Location", "/"), ("Set-Cookie", "k=%s; Max-Age=315360000; Path=/" % S["code"])])
        if S["requireCode"] and self.cookie() != S["code"]:
            return self.page("login.html") if path == "/" else self.send(401, "Access code needed")
        if path == "/":
            return self.page("index.html")
        if path.startswith("/photo/"):
            f = find(path[7:])
            dl = [("Content-Disposition", 'attachment; filename="%s"' % quote(path[7:]))] if q.get("dl") == "1" else []
            return self.file(f, None, dl)
        if path in ("/photos.zip",):
            buf = io.BytesIO()
            with zipfile.ZipFile(buf, "w", zipfile.ZIP_STORED) as z:
                for n in names():
                    z.write(os.path.join(PHOTOS, n), n)
            return self.send(200, buf.getvalue(), "application/zip", [("Content-Disposition", 'attachment; filename="frame-photos.zip"')])
        if path.startswith("/thumb/") or path.startswith("/view/"):
            return self.preview(find(path.split("/", 2)[2]), 400 if path.startswith("/thumb/") else 1600)
        if path.startswith("/motion/"):
            v = companion(path[8:]) if find(path[8:]) else None
            return self.file(v, "video/mp4" if v and v.lower().endswith(".mp4") else "video/quicktime")
        if path == "/api/state":
            return self.send(200, json.dumps(state()), "application/json")
        if path == "/api/wifi":
            return self.send(200, json.dumps(WIFI), "application/json")
        self.send(404, "Not found")

    def preview(self, f, size):
        if not f:
            return self.send(404, "Not found")
        if Image is None:
            return self.file(f)
        im = ImageOps.exif_transpose(Image.open(f)).convert("RGB")
        im.thumbnail((size, size))
        buf = io.BytesIO()
        im.save(buf, "JPEG", quality=80)
        self.send(200, buf.getvalue(), "image/jpeg")

    def do_POST(self):
        u = urlsplit(self.path)
        path = u.path
        body = self.rfile.read(int(self.headers.get("Content-Length") or 0))
        q = {k: v[0] for k, v in parse_qs(u.query).items()}
        ctype = self.headers.get("Content-Type") or ""
        if ctype.startswith("application/x-www-form-urlencoded"):
            q.update({k: v[0] for k, v in parse_qs(body.decode(), keep_blank_values=True).items()})
        if S["requireCode"] and self.cookie() != S["code"]:
            return self.send(401, "Access code needed")
        f = find(q["n"]) if "n" in q else None
        ok = lambda: self.send(200, "ok")
        if path == "/api/upload":
            msg = email.parser.BytesParser(policy=email.policy.default).parsebytes(b"Content-Type: " + ctype.encode() + b"\r\n\r\n" + body)
            for part in msg.iter_parts():
                name = os.path.basename(part.get_filename() or "")
                if not name.lower().endswith(EXT):
                    return self.send(400, "%s is not a photo" % name)
                dest, i = name, 2
                while os.path.exists(os.path.join(PHOTOS, dest)):
                    stem, ext = os.path.splitext(name)
                    dest, i = "%s-%d%s" % (stem, i, ext), i + 1
                with open(os.path.join(PHOTOS, dest), "wb") as out:
                    out.write(part.get_content())
                own.add(dest)
                for a in ALBUMS:
                    if a["id"] == q.get("album"):
                        a["photos"].append(dest)
                if q.get("show") == "1":
                    current[0] = dest
            return ok()
        if path == "/api/show" and f:
            current[0] = q["n"]
            return ok()
        if path == "/api/hide" and f:
            (hidden.add if q.get("on") == "1" else hidden.discard)(q["n"])
            return ok()
        if path == "/api/rotate" and f:
            if Image is None or not q["n"].lower().endswith((".jpg", ".jpeg")):
                return self.send(400, "Only JPEG photos can be rotated")
            im = ImageOps.exif_transpose(Image.open(f))
            im.rotate(-90 if q.get("dir") != "left" else 90, expand=True).save(f, quality=95)
            return ok()
        if path == "/api/delete":
            if not f:
                return self.send(404, "Not found")
            os.remove(f)
            own.discard(q["n"]), hidden.discard(q["n"])
            for a in ALBUMS:
                a["photos"] = [n for n in a["photos"] if n != q["n"]]
            return ok()
        if path == "/api/deleteAll" and q.get("confirm") == "all":
            for n in names():
                os.remove(os.path.join(PHOTOS, n))
            return ok()
        if path == "/api/settings":
            if "lat" in q:
                PLACE.update(place=q.get("place", ""), lat=q["lat"], lon=q.get("lon", ""))
            for k, v in q.items():
                if k in S and k != "code":
                    S[k] = (v == "1") if isinstance(S[k], bool) else int(v) if isinstance(S[k], int) else v
            return ok()
        if path == "/api/album":
            return self.album(q)
        if path == "/api/wifi/join" and q.get("ssid"):
            WIFI["result"] = "ok"
            return ok()
        if path == "/api/storage":
            return self.send(409, "No USB key plugged in")
        if path in ("/api/wifi/scan", "/api/update", "/api/info", "/api/timezone", "/api/effect"):
            return ok()
        self.send(404, "Not found")

    def album(self, q):  # WebServer.album
        act, name = q.get("action"), (q.get("name") or "").strip()[:40]
        ids = [n.strip() for n in (q.get("photos") or "").split("\n") if n.strip()]
        a = next((x for x in ALBUMS if x["id"] == q.get("id")), None)
        if act == "create":
            if not name:
                return self.send(400, "Give the album a name.")
            a = {"id": "%x" % int(time.time() * 1000), "name": name, "photos": [], "from": "", "to": "", "hFrom": -1, "hTo": -1}
            ALBUMS.append(a)
            act = "add"
        elif not a:
            return self.send(404, "Not found")
        if act == "rename" and name:
            a["name"] = name
        elif act == "delete":
            ALBUMS.remove(a), SHOW.discard(a["id"])
        elif act == "add":
            a["photos"] += [n for n in ids if n not in a["photos"]]
        elif act == "remove":
            a["photos"] = [n for n in a["photos"] if n not in ids]
        elif act == "schedule":
            ok_md = lambda v: v if v and len(v) == 5 and v[2] == "-" else ""
            a["from"], a["to"] = ok_md(q.get("from")), ok_md(q.get("to"))
            if not (a["from"] and a["to"]):
                a["from"] = a["to"] = ""
            a["hFrom"], a["hTo"] = int(q.get("hFrom", -1)), int(q.get("hTo", -1))
            if a["hFrom"] < 0 or a["hTo"] < 0:
                a["hFrom"] = a["hTo"] = -1
        elif act == "show":
            (SHOW.add if q.get("on") == "1" else SHOW.discard)(a["id"])
        else:
            return self.send(400, "?")
        return self.send(200, "ok")

    def log_message(self, *a):
        pass


if __name__ == "__main__":
    print("Memento Rebirth pages on http://localhost:%d  (photos: %s)" % (PORT, PHOTOS))
    ThreadingHTTPServer(("127.0.0.1", PORT), Handler).serve_forever()
