package org.mementorebirth.frame;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Albums are labels: a photo can be in several, files never move, deleting an album keeps its
 * photos. What the frame shows: an album in its scheduled dates and hours takes over (every one
 * in season, mixed); otherwise the albums turned on for the frame, mixed; otherwise every photo.
 * Stored as JSON in the settings ("albums"), the albums turned on as "showAlbums".
 */
final class Albums {
    static final class Album {
        String id, name;
        Set<String> photos = new LinkedHashSet<>();
        String from = "", to = "";  // every year, "MM-DD" (both or neither)
        int hFrom = -1, hTo = -1;   // every day, hours 0 to 23 (both or neither)

        boolean scheduled() { return !from.isEmpty() || hFrom >= 0; }

        /** In its dates (from and to included) and hours (from included, to excluded); both may wrap. */
        boolean inSeason(int month, int day, int hour) {
            if (!scheduled() || photos.isEmpty()) return false;
            if (!from.isEmpty()) {
                int md = month * 100 + day, a = md(from), b = md(to);
                if (a <= b ? md < a || md > b : md < a && md > b) return false;
            }
            if (hFrom >= 0 && hFrom != hTo) {
                if (hFrom < hTo ? hour < hFrom || hour >= hTo : hour < hFrom && hour >= hTo) return false;
            }
            return true;
        }

        private static int md(String s) { return Integer.parseInt(s.substring(0, 2)) * 100 + Integer.parseInt(s.substring(3)); }
    }

    /** Photo ids to show, or null for every photo. */
    static Set<String> showing(List<Album> albums, Set<String> turnedOn, int month, int day, int hour) {
        Set<String> season = new HashSet<>(), chosen = new HashSet<>();
        for (Album a : albums) {
            if (a.inSeason(month, day, hour)) season.addAll(a.photos);
            if (turnedOn.contains(a.id)) chosen.addAll(a.photos);
        }
        return !season.isEmpty() ? season : !chosen.isEmpty() ? chosen : null;
    }

    static Set<String> showing(Config cfg) {
        Calendar c = Calendar.getInstance();
        return showing(load(cfg), cfg.showAlbums(), c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH), c.get(Calendar.HOUR_OF_DAY));
    }

    static synchronized List<Album> load(Config cfg) {
        List<Album> out = new ArrayList<>();
        try {
            JSONArray all = new JSONArray(cfg.albumsJson());
            for (int i = 0; i < all.length(); i++) {
                JSONObject o = all.getJSONObject(i);
                Album a = new Album();
                a.id = o.getString("id");
                a.name = o.getString("name");
                JSONArray p = o.optJSONArray("photos");
                if (p != null) for (int j = 0; j < p.length(); j++) a.photos.add(p.getString(j));
                a.from = o.optString("from", "");
                a.to = o.optString("to", "");
                a.hFrom = o.optInt("hFrom", -1);
                a.hTo = o.optInt("hTo", -1);
                out.add(a);
            }
        } catch (JSONException e) {
            // nothing saved yet (or unreadable): no albums
        }
        return out;
    }

    static synchronized void save(Config cfg, List<Album> albums) {
        try {
            cfg.edit().putString("albums", toJson(albums, -1, -1, -1).toString()).apply();
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }

    /** For the web page; with a date, each album says whether it is in season now ("on"). */
    static JSONArray toJson(List<Album> albums, int month, int day, int hour) throws JSONException {
        JSONArray out = new JSONArray();
        for (Album a : albums) {
            JSONObject o = new JSONObject().put("id", a.id).put("name", a.name).put("photos", new JSONArray(a.photos))
                    .put("from", a.from).put("to", a.to).put("hFrom", a.hFrom).put("hTo", a.hTo);
            if (month > 0) o.put("on", a.inSeason(month, day, hour));
            out.put(o);
        }
        return out;
    }

    /** A photo deleted (to == null) or moved to the USB key: every album follows. */
    static synchronized void rename(Config cfg, String from, String to) {
        List<Album> all = load(cfg);
        boolean changed = false;
        for (Album a : all) {
            if (a.photos.remove(from)) {
                changed = true;
                if (to != null) a.photos.add(to);
            }
        }
        if (changed) save(cfg, all);
    }

    /** "MM-DD" with a real month and day, or "". */
    static String monthDay(String s) {
        if (s == null || !s.matches("\\d\\d-\\d\\d")) return "";
        int m = Integer.parseInt(s.substring(0, 2)), d = Integer.parseInt(s.substring(3));
        return m >= 1 && m <= 12 && d >= 1 && d <= 31 ? s : "";
    }
}
