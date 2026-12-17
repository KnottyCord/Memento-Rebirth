package org.mementorebirth.frame;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.view.View;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Random;

/**
 * On-screen widgets over the photos, all set on the web page and off by default: a digital or
 * analog clock with the date, the weather now and for the next days, and rain or snow falling
 * while it rains or snows outside. White with a soft shadow, small, in a chosen corner; the
 * whole layer moves a few pixels every minute so nothing stays put on the panel.
 */
final class Overlay extends View {
    private final MainActivity app;
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG), line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Map<String, Typeface> fonts = new HashMap<>();
    private final Map<String, Bitmap> icons = new HashMap<>();
    private final Paint smooth = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
    private final Random rnd = new Random();
    private final float[] used = new float[4];  // height taken in each corner: tl, tr, bl, br

    // Rain or snow: one entry per drop or flake.
    private static final int MAX = 220;
    private final float[] px = new float[MAX], py = new float[MAX], speed = new float[MAX], size = new float[MAX], phase = new float[MAX];
    private Bitmap flake;
    private final Paint sprite = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final RectF box = new RectF();
    private int kind = Weather.NONE, count;
    private long lastFrame;
    private volatile boolean live;  // a live photo is moving: the LIVE badge shows
    private volatile int testKind;
    private volatile long testUntil;

    Overlay(MainActivity app) {
        super(app);
        this.app = app;
        text.setColor(0xFFFFFFFF);
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeCap(Paint.Cap.ROUND);
    }

    void live(boolean on) {
        live = on;
        postInvalidate();
    }

    /** Rain or snow for 20 seconds, to see what it looks like (the web page's Try buttons). */
    void test(int k) {
        testKind = k;
        testUntil = SystemClock.uptimeMillis() + 20000;
        postInvalidate();
    }

    /** Clock fonts: Android's own (Roboto, Droid, and the KitKat and older lock screen clocks). */
    private Typeface font(String name) {
        Typeface t = fonts.get(name);
        if (t != null) return t;
        switch (name) {
            case "light": t = Typeface.create("sans-serif-light", Typeface.NORMAL); break;
            case "regular": t = Typeface.DEFAULT; break;
            case "bold": t = Typeface.DEFAULT_BOLD; break;
            case "condensed": t = Typeface.create("sans-serif-condensed", Typeface.NORMAL); break;
            case "serif": t = Typeface.SERIF; break;
            case "mono": t = Typeface.MONOSPACE; break;
            case "android": t = fromFile("/system/fonts/AndroidClock.ttf"); break;
            case "classic": t = fromFile("/system/fonts/Clockopia.ttf"); break;
            default: t = Typeface.create("sans-serif-thin", Typeface.NORMAL);
        }
        fonts.put(name, t);
        return t;
    }

    private static Typeface fromFile(String path) {
        return new File(path).isFile() ? Typeface.createFromFile(path) : Typeface.create("sans-serif-thin", Typeface.NORMAL);
    }

    @Override
    protected void onDraw(Canvas c) {
        Config cfg = app.config;
        int w = getWidth(), h = getHeight();
        long now = System.currentTimeMillis();
        float unit = unit("m", h), clockUnit = unit(cfg.clockSize(), h), weatherUnit = unit(cfg.weatherSize(), h);
        boolean asleep = app.screenDark();

        Weather.Now wx = app.weather.now;
        if (wx != null && now - wx.at > 3 * 3600 * 1000L) wx = null;  // too old to show

        // Rain and snow: under the widgets, only while the screen is on.
        int k = SystemClock.uptimeMillis() < testUntil ? testKind
                : cfg.effects() && wx != null ? Weather.effect(wx.code) : Weather.NONE;
        int n = k == Weather.NONE || asleep ? 0
                : (k == Weather.SNOW ? new int[]{70, 130, 200} : new int[]{60, 120, 200})[(wx == null || testKind == k && SystemClock.uptimeMillis() < testUntil ? 2 : Weather.intensity(wx.code)) - 1];
        if (k != kind || n != count) start(k, n, w, h);
        if (count > 0) fall(c, w, h);

        // Widgets: the whole layer drifts a few pixels each minute.
        int minute = (int) (now / 60000);
        c.save();
        c.translate((minute * 7) % 13 - 6, (minute * 5) % 13 - 6);
        used[0] = used[1] = used[2] = used[3] = 0;
        Locale loc = "fr".equals(cfg.lang()) ? Locale.FRENCH : Locale.ENGLISH;
        shadow(clockUnit);
        if ("digital".equals(cfg.clock())) digital(c, cfg, clockUnit, loc, now, w, h);
        else if ("analog".equals(cfg.clock())) analog(c, cfg, clockUnit, loc, now, w, h);
        shadow(weatherUnit);
        if (cfg.weatherOn() && wx != null) weather(c, cfg, wx, weatherUnit, loc, w, h);
        shadow(unit);
        if (live) liveBadge(c, unit, w, h);
        c.restore();

        if (count > 0) postInvalidateDelayed(33);           // about 30 frames a second
        else postInvalidateDelayed(1000 - now % 1000);      // next second
    }

    /** Text size unit for a widget size: s, m or l. */
    private static float unit(String size, int h) {
        return h * ("s".equals(size) ? 0.045f : "l".equals(size) ? 0.08f : 0.06f);
    }

    private void shadow(float unit) { text.setShadowLayer(unit * 0.18f, 0, unit * 0.03f, 0xAA000000); }

    /**
     * Where a block of this size goes in its corner, below (or above) what is already there.
     * Only the middle of the 16:9 panel shows through the frame's mat (3:2 on the 25" frame: the
     * photos' 3240 x 2160 of 3840 x 2160, Config.visibleAspect): corners are taken inside that,
     * or widgets end up behind the mat.
     */
    private float[] place(String pos, float bw, float bh, float unit, int w, int h) {
        int i = "tl".equals(pos) ? 0 : "tr".equals(pos) ? 1 : "bl".equals(pos) ? 2 : 3;
        float vw = Math.min(w, h * app.config.visibleAspect()), x0 = (w - vw) / 2, m = h * 0.045f;
        float x = i % 2 == 0 ? x0 + m : x0 + vw - m - bw;
        float y = i < 2 ? m + used[i] : h - m - used[i] - bh;
        used[i] += bh + unit * 0.5f;
        return new float[]{x, y};
    }

    private static boolean right(String pos) { return pos.endsWith("r"); }

    private String date(Locale loc, long now) {
        return new SimpleDateFormat(loc == Locale.FRENCH ? "EEEE d MMMM" : "EEEE, MMMM d", loc).format(new Date(now));
    }

    private void digital(Canvas c, Config cfg, float unit, Locale loc, long now, int w, int h) {
        String time = new SimpleDateFormat(cfg.clock24() ? "H:mm" : "h:mm", loc).format(new Date(now));
        String ampm = cfg.clock24() ? "" : new SimpleDateFormat("a", Locale.ENGLISH).format(new Date(now));
        String day = cfg.clockDate() ? date(loc, now) : "";
        text.setTypeface(font(cfg.clockFont()));
        float big = unit * 2.2f;
        text.setTextSize(big);
        float tw = text.measureText(time);
        text.setTextSize(big * 0.3f);
        float aw = ampm.isEmpty() ? 0 : text.measureText(ampm) + unit * 0.2f;
        text.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
        text.setTextSize(unit * 0.55f);
        float dw = text.measureText(day);
        float bw = Math.max(tw + aw, dw), bh = big * 0.78f + (day.isEmpty() ? 0 : unit * 0.95f);
        float[] p = place(cfg.clockPos(), bw, bh, unit, w, h);
        boolean r = right(cfg.clockPos());
        float x = r ? p[0] + bw - tw - aw : p[0], base = p[1] + big * 0.75f;
        text.setTypeface(font(cfg.clockFont()));
        text.setTextSize(big);
        c.drawText(time, x, base, text);
        if (aw > 0) {
            text.setTextSize(big * 0.3f);
            c.drawText(ampm, x + tw + unit * 0.2f, base, text);
        }
        if (!day.isEmpty()) {
            text.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
            text.setTextSize(unit * 0.55f);
            c.drawText(day, r ? p[0] + bw - dw : p[0], p[1] + bh - unit * 0.15f, text);
        }
    }

    private void analog(Canvas c, Config cfg, float unit, Locale loc, long now, int w, int h) {
        float d = unit * 3.4f, rad = d / 2;
        String day = cfg.clockDate() ? date(loc, now) : "";
        text.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
        text.setTextSize(unit * 0.5f);
        float dw = text.measureText(day), bw = Math.max(d, dw), bh = d + (day.isEmpty() ? 0 : unit * 0.9f);
        float[] p = place(cfg.clockPos(), bw, bh, unit, w, h);
        boolean r = right(cfg.clockPos());
        float cx = r ? p[0] + bw - rad : p[0] + rad, cy = p[1] + rad;
        Calendar cal = Calendar.getInstance();
        cal.setTimeInMillis(now);
        float min = cal.get(Calendar.MINUTE) + cal.get(Calendar.SECOND) / 60f, hr = cal.get(Calendar.HOUR) + min / 60f;
        // Each stroke twice: a soft dark halo (shadows don't work on lines here), then white.
        for (int pass = 0; pass < 2; pass++) {
            boolean halo = pass == 0;
            line.setColor(halo ? 0x55000000 : 0xEEFFFFFF);
            float extra = halo ? unit * 0.08f : 0;
            line.setStrokeWidth(unit * 0.05f + extra);
            c.drawCircle(cx, cy, rad, line);
            for (int i = 0; i < 12; i++) {
                double a = Math.PI * i / 6;
                float in = rad * (i % 3 == 0 ? 0.80f : 0.87f), out = rad * 0.93f;
                line.setStrokeWidth((i % 3 == 0 ? unit * 0.07f : unit * 0.04f) + extra);
                c.drawLine(cx + (float) Math.sin(a) * in, cy - (float) Math.cos(a) * in,
                        cx + (float) Math.sin(a) * out, cy - (float) Math.cos(a) * out, line);
            }
            hand(c, cx, cy, hr / 12f, rad * 0.5f, unit * 0.11f + extra);
            hand(c, cx, cy, min / 60f, rad * 0.76f, unit * 0.07f + extra);
        }
        if (!day.isEmpty()) {
            text.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
            text.setTextSize(unit * 0.5f);
            c.drawText(day, cx - dw / 2, p[1] + bh - unit * 0.12f, text);
        }
    }

    private void hand(Canvas c, float cx, float cy, float turn, float len, float width) {
        double a = turn * 2 * Math.PI;
        line.setStrokeWidth(width);
        c.drawLine(cx, cy, cx + (float) Math.sin(a) * len, cy - (float) Math.cos(a) * len, line);
    }

    private void weather(Canvas c, Config cfg, Weather.Now wx, float unit, Locale loc, int w, int h) {
        boolean f = cfg.fahrenheit(), r = right(cfg.weatherPos());
        String temp = Weather.degrees(wx.temp, f), where = cfg.place();
        float big = unit * 1.5f, ic = unit * 2.1f, col = unit * 2.3f;
        text.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
        text.setTextSize(big);
        float tw = text.measureText(temp);
        text.setTextSize(unit * 0.5f);
        float ww = text.measureText(where);
        int days = cfg.forecast() ? Math.min(3, wx.dates.length) : 0;
        float row = ic + unit * 0.2f + tw;
        float bw = Math.max(Math.max(row, ww), days * col),
                bh = ic + (where.isEmpty() ? 0 : unit * 0.6f) + (days > 0 ? unit * 2.6f : 0);
        float[] p = place(cfg.weatherPos(), bw, bh, unit, w, h);
        float x = r ? p[0] + bw - row : p[0];
        icon(c, Weather.icon(wx.code, wx.day), x, p[1], ic);
        text.setTextSize(big);
        c.drawText(temp, x + ic + unit * 0.2f, p[1] + ic / 2 + big * 0.36f, text);
        float y = p[1] + ic;
        if (!where.isEmpty()) {
            text.setTextSize(unit * 0.5f);
            y += unit * 0.45f;
            c.drawText(where, r ? p[0] + bw - ww : p[0], y, text);
        }
        if (days == 0) return;
        float x0 = r ? p[0] + bw - days * col : p[0];
        SimpleDateFormat in = new SimpleDateFormat("yyyy-MM-dd", Locale.US), out = new SimpleDateFormat("EEE", loc);
        text.setTextSize(unit * 0.45f);
        for (int i = 0; i < days; i++) {
            String name;
            try {
                name = out.format(in.parse(wx.dates[i])).replace(".", "");
            } catch (java.text.ParseException e) {
                name = "";
            }
            float mid = x0 + col * i + col / 2, s = unit * 1.3f;
            c.drawText(name, mid - text.measureText(name) / 2, y + unit * 0.75f, text);
            icon(c, Weather.icon(wx.codes[i], true), mid - s / 2, y + unit * 0.85f, s);
            String t = Weather.degrees(wx.max[i], f) + " / " + Weather.degrees(wx.min[i], f);
            c.drawText(t, mid - text.measureText(t) / 2, y + unit * 2.55f, text);
        }
    }

    /** Apple's sign for a live photo: a dot in two rings, and LIVE. */
    private void liveBadge(Canvas c, float unit, int w, int h) {
        text.setTypeface(Typeface.DEFAULT_BOLD);
        text.setTextSize(unit * 0.42f);
        float r = unit * 0.32f, tw = text.measureText("LIVE"), bw = r * 2 + unit * 0.25f + tw, bh = r * 2;
        float[] p = place("tl", bw, bh, unit, w, h);
        float cx = p[0] + r, cy = p[1] + r;
        line.setColor(0xEEFFFFFF);
        line.setStyle(Paint.Style.FILL);
        c.drawCircle(cx, cy, r * 0.3f, line);
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeWidth(unit * 0.05f);
        c.drawCircle(cx, cy, r * 0.62f, line);
        line.setPathEffect(new android.graphics.DashPathEffect(new float[]{unit * 0.05f, unit * 0.07f}, 0));
        c.drawCircle(cx, cy, r, line);
        line.setPathEffect(null);
        c.drawText("LIVE", p[0] + r * 2 + unit * 0.25f, cy + text.getTextSize() * 0.36f, text);
    }

    // ---- Rain and snow ----

    private void start(int k, int n, int w, int h) {
        kind = k;
        count = Math.min(n, MAX);
        for (int i = 0; i < count; i++) {
            px[i] = rnd.nextFloat() * w;
            py[i] = rnd.nextFloat() * h;
            phase[i] = rnd.nextFloat() * 6.283f;
            if (k == Weather.SNOW) {
                // Depth 0 (far: tiny, slow, faint) to 1 (near: big, soft, faster); mostly far ones.
                float depth = (float) Math.pow(rnd.nextFloat(), 1.6);
                size[i] = depth;
                speed[i] = h * (0.035f + 0.085f * depth);
            } else {
                float depth = 0.5f + rnd.nextFloat() * 0.5f;
                size[i] = depth;
                speed[i] = depth * h * 1.3f;
            }
        }
        lastFrame = SystemClock.uptimeMillis();
    }

    /** A soft round flake: white in the middle, fading out, drawn at any size. */
    private Bitmap flake() {
        if (flake == null) {
            int s = 64;
            flake = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888);
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            p.setShader(new android.graphics.RadialGradient(s / 2f, s / 2f, s / 2f,
                    new int[]{0xFFFFFFFF, 0xCCFFFFFF, 0x00FFFFFF}, new float[]{0f, 0.45f, 1f}, android.graphics.Shader.TileMode.CLAMP));
            new Canvas(flake).drawCircle(s / 2f, s / 2f, s / 2f, p);
        }
        return flake;
    }

    private void fall(Canvas c, int w, int h) {
        long t = SystemClock.uptimeMillis();
        float dt = Math.min(0.1f, (t - lastFrame) / 1000f);
        lastFrame = t;
        boolean snow = kind == Weather.SNOW;
        float wind = (float) Math.sin(t / 7000.0) * h * 0.02f;  // a slow gust, now left, now right
        for (int i = 0; i < count; i++) {
            py[i] += speed[i] * dt;
            px[i] += snow ? ((float) Math.sin(t / 1000.0 * (0.6 + size[i] * 0.5) + phase[i]) * h * (0.012f + 0.02f * size[i]) + wind * (0.3f + size[i])) * dt
                    : -speed[i] * 0.18f * dt;
            if (px[i] > w + 50) px[i] -= w + 100;
            if (py[i] > h + 40) {
                py[i] = -40;
                px[i] = rnd.nextFloat() * (w + 100);
            }
            if (px[i] < -50) px[i] += w + 100;
            float d = size[i];
            if (snow) {
                float r = h * (0.0025f + 0.010f * d * d);
                sprite.setAlpha((int) (90 + 150 * d));
                box.set(px[i] - r, py[i] - r, px[i] + r, py[i] + r);
                c.drawBitmap(flake(), null, box, sprite);
            } else {
                line.setStyle(Paint.Style.STROKE);
                line.setStrokeWidth(Math.max(1, h * 0.0016f * d));
                line.setColor(((int) (45 + 70 * d) << 24) | 0xDDE8FF);
                float len = h * 0.035f * d;
                c.drawLine(px[i], py[i], px[i] - len * 0.18f, py[i] + len, line);
            }
        }
        line.setStyle(Paint.Style.STROKE);
    }

    /** A weather icon (192 px PNG, see Weather.icon), drawn size x size at (x, y). */
    private void icon(Canvas c, String name, float x, float y, float size) {
        Bitmap b = icons.get(name);
        if (b == null && !icons.containsKey(name)) {
            try {
                java.io.InputStream in = app.getAssets().open("weather/" + name + ".png");
                b = BitmapFactory.decodeStream(in);
                in.close();
            } catch (java.io.IOException e) {
                b = null;
            }
            icons.put(name, b);
        }
        if (b != null) c.drawBitmap(b, null, new RectF(x, y, x + size, y + size), smooth);
    }
}
