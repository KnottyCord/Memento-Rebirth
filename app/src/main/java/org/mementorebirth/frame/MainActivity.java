package org.mementorebirth.frame;

import android.app.Activity;
import android.app.AlarmManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Point;
import android.graphics.Typeface;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.WriterException;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;

import java.io.File;
import java.io.IOException;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.SocketException;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Enumeration;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** HOME screen: splash, fullscreen slideshow, backlight from the light sensor, LAN web server. */
public class MainActivity extends Activity {
    static final String TAG = "MementoRebirth";
    static final String HOST = "memento-rebirth";  // the frame's network name, set by boot.sh
    static final int PORT = 8080;
    private static final long FADE_MS = 1000, INFO_MS = 10000;
    private static final long BOOT_MAX_MS = 60000;  // give up waiting for Wi-Fi after this

    Config config;
    Updater updater;
    Wifi wifi;
    Weather weather;
    Overlay overlay;
    LivePlayer live;
    private String updatedTo;  // set for the first start after an update
    private Runnable playLive;
    private Mdns mdns;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private HandlerThread decoderThread;
    private Handler decoder;
    private WebServer web;
    private Light light;

    private ImageView front, back;   // two stacked views so photos cross-fade
    private View dim;                // black layer: dims below the lowest backlight level
    private View splash;
    private ImageView qr;
    private TextView connect, countdown, byline, version;
    private String usbNote = "";
    private String qrText;
    private volatile long splashUntil;  // read by the light thread too
    private boolean waitingForIp = true;
    private int screenW, screenH;
    private volatile boolean resumed;
    private volatile String current = "";
    private List<File> queue = new ArrayList<>();  // decoder thread only

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        // Fullscreen theme only: immersive mode pops a "swipe down to exit" hint nobody can tap.
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        config = new Config(this);

        Point size = new Point();
        getWindowManager().getDefaultDisplay().getRealSize(size);  // 1920x1080 on the frame
        screenW = size.x;
        screenH = size.y;

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);
        back = photoView();
        front = photoView();
        root.addView(back);
        root.addView(front);
        weather = new Weather(this);
        live = new LivePlayer(this);  // a live photo's movement, over the still
        root.addView(live.view);
        overlay = new Overlay(this);  // clock, weather, rain and snow: above the photos, dimmed with them
        root.addView(overlay);
        dim = new View(this);
        dim.setBackgroundColor(Color.BLACK);
        dim.setAlpha(0f);
        root.addView(dim);
        splash = buildSplash();
        root.addView(splash);
        setContentView(root);

        // Splash: stays up until Wi-Fi has an IP (at most BOOT_MAX_MS), plus INFO_MS, then photos.
        splashUntil = SystemClock.uptimeMillis() + BOOT_MAX_MS;
        // After an update: say so on the splash (the frame restarted on its own a moment ago).
        String last = config.lastVersion();
        if (!last.isEmpty() && !last.equals(versionName())) updatedTo = versionName();
        config.edit().putString("lastVersion", versionName()).apply();

        decoderThread = new HandlerThread("decoder");
        decoderThread.start();
        decoder = new Handler(decoderThread.getLooper());
        light = new Light(this);
        updater = new Updater(this);
        updater.start();
        weather.start();

        wifi = new Wifi(this, config);
        wifi.start();
        mdns = new Mdns(this);
        mdns.start();
        new CaptiveDns().start();
        // Wi-Fi rescue from a USB key, like the stock app (GUIDE.md, Wi-Fi from a USB key): at start and when a key is plugged in.
        checkUsbKey();
        IntentFilter usb = new IntentFilter(Intent.ACTION_MEDIA_MOUNTED);
        usb.addDataScheme("file");
        registerReceiver(usbReceiver, usb);

        web = new WebServer(PORT, this);
        try {
            web.start(5000, true);
        } catch (IOException e) {
            Log.e(TAG, "web server failed to start on port " + PORT, e);
        }
    }

    private ImageView photoView() {
        ImageView v = new ImageView(this);
        v.setScaleType(ImageView.ScaleType.FIT_CENTER);
        v.setBackgroundColor(Color.BLACK);  // opaque, so the photo behind never shows through
        return v;
    }

    private TextView text(String s, float sizePx, int color) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextColor(color);
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX, sizePx);
        t.setGravity(Gravity.CENTER);
        return t;
    }

    /** Logo, name, author, version, and how to reach the frame from a phone. */
    private View buildSplash() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER);
        box.setBackgroundColor(0xF00C0E11);  // brand colors: see the tokens in assets/index.html

        ImageView logo = new ImageView(this);
        logo.setImageResource(R.drawable.logo);
        box.addView(logo, new LinearLayout.LayoutParams(screenH / 4, screenH / 4));
        TextView title = text("Memento Rebirth", screenH / 13f, 0xFFECEFF2);
        title.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
        box.addView(title);
        byline = text("", screenH / 34f, 0xFF3CC2B6);
        box.addView(byline);
        version = text("", screenH / 44f, 0xFF8A939D);
        box.addView(version);

        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        int q = screenH / 4;
        qr = new ImageView(this);
        LinearLayout.LayoutParams qp = new LinearLayout.LayoutParams(q, q);
        qp.rightMargin = screenH / 30;
        row.addView(qr, qp);
        connect = text("", screenH / 30f, Color.WHITE);
        connect.setGravity(Gravity.LEFT | Gravity.CENTER_VERTICAL);
        connect.setMaxWidth(screenW * 2 / 3);  // long hotspot text wraps instead of running off the screen
        row.addView(connect);
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        rp.topMargin = screenH / 18;
        box.addView(row, rp);
        countdown = text("", screenH / 40f, 0xFF8A939D);
        countdown.setPadding(0, screenH / 30, 0, 0);
        box.addView(countdown);
        return box;
    }

    private final BroadcastReceiver usbReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context c, Intent i) {
            checkUsbKey();
        }
    };

    private void checkUsbKey() {
        new Thread("usb") {
            @Override
            public void run() {
                String ssid = wifi.setupFromUsb();
                if (ssid != null) {
                    usbNote = str(R.string.wifi_from_usb, ssid);
                    showInfo();
                }
            }
        }.start();
    }

    private Resources res;
    private String resLang;

    /** Text in the language chosen on the web page. Any thread. */
    synchronized String str(int id, Object... args) {
        return localized().getString(id, args);
    }

    private synchronized Resources localized() {
        String lang = config.lang();
        if (!lang.equals(resLang)) {
            Configuration c = new Configuration(getResources().getConfiguration());
            c.locale = new Locale(lang);
            res = createConfigurationContext(c).getResources();
            resLang = lang;
        }
        return res;
    }

    String versionName() {
        try {
            return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (Exception e) {
            return "?";
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        resumed = true;
        ui.post(tick);
        decoder.post(nextSlide);
        light.resume();
    }

    @Override
    protected void onPause() {
        resumed = false;
        ui.removeCallbacks(playLive);
        live.stop();
        ui.removeCallbacks(tick);
        decoder.removeCallbacks(nextSlide);
        light.pause();
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        web.stop();
        mdns.shutdown();
        unregisterReceiver(usbReceiver);
        light.stop();
        decoderThread.quit();
        super.onDestroy();
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        if (e.getAction() == KeyEvent.ACTION_DOWN) {
            Log.i(TAG, "key " + e.getKeyCode());  // a USB keyboard or IR remote, if one is plugged in
            showInfo();
        }
        // Back would close the home screen; swallow it. Everything else goes on as usual.
        return e.getKeyCode() == KeyEvent.KEYCODE_BACK || super.dispatchKeyEvent(e);
    }

    /** Shows the splash (with the address and code) for 10 seconds. Any thread. */
    void showInfo() { showInfo(INFO_MS); }

    void showInfo(final long ms) {
        ui.post(new Runnable() {
            @Override
            public void run() {
                splashUntil = SystemClock.uptimeMillis() + ms;
                ui.removeCallbacks(tick);
                ui.post(tick);
            }
        });
    }

    /** Hides the splash now (the web page's "Hide info on frame"). Any thread. */
    void hideInfo() {
        ui.post(new Runnable() {
            @Override
            public void run() {
                splashUntil = 0;
                waitingForIp = false;
                ui.removeCallbacks(tick);
                ui.post(tick);
            }
        });
    }

    /** Seconds the splash stays up, 0 when hidden. While the frame runs its hotspot it stays up. */
    int infoSeconds() {
        if (wifi != null && wifi.hotspotOn()) return 3600;
        if (updater != null && updater.installing() != null) return 3600;  // says why it is about to restart
        return (int) Math.max(0, (splashUntil - SystemClock.uptimeMillis() + 999) / 1000);
    }

    /** Black layer over the photos, 0 (none) to 1 (black). Any thread. */
    void setDim(final float alpha) {
        ui.post(new Runnable() {
            @Override
            public void run() {
                dim.setAlpha(alpha);
            }
        });
    }

    /** Inside the sleep hours set on the web page. */
    /** Screen off (dark room) or asleep: the overlay stops its rain and snow. */
    boolean screenDark() { return light != null && light.isOff() || sleeping(); }

    boolean sleeping() {
        if (!config.sleepOn()) return false;
        int h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY), from = config.sleepFrom(), to = config.sleepTo();
        return from <= to ? h >= from && h < to : h >= from || h < to;
    }

    void setTimeZone(String id) {
        if (!id.equals(java.util.TimeZone.getDefault().getID())) {
            ((AlarmManager) getSystemService(ALARM_SERVICE)).setTimeZone(id);
            Log.i(TAG, "time zone " + id);
        }
    }

    String current() { return current; }

    /** No port in the address once boot.sh redirects port 80 (GUIDE.md, The boot hook). */
    static String port() {
        return "1".equals(sysprop("rebirth.port80")) ? "" : ":" + PORT;
    }

    static String sysprop(String key) {
        try {
            return (String) Class.forName("android.os.SystemProperties").getMethod("get", String.class).invoke(null, key);
        } catch (Exception e) {
            return "";
        }
    }

    /** Once a second: refresh the splash while it is up. */
    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            String ip = ipAddress();
            if (waitingForIp && ip != null) {
                waitingForIp = false;
                splashUntil = Math.min(splashUntil, SystemClock.uptimeMillis() + INFO_MS);
            }
            boolean visible = infoSeconds() > 0;  // always while the hotspot is on: the only way to reach the frame
            if (visible) {
                byline.setText(str(R.string.by_author));
                version.setText(str(R.string.version, versionName()));
                String link;
                String installing = updater.installing();
                if (installing != null) {  // the frame restarts in a moment: say so
                    connect.setText(str(R.string.updating, installing));
                    link = null;
                } else if (updatedTo != null) {  // just restarted into a new version
                    connect.setText(str(R.string.updated, updatedTo));
                    link = null;
                } else if (wifi.hotspotOn()) {  // no Wi-Fi: join the frame's own hotspot (the QR code joins it)
                    String pw = config.hotspotPassword();
                    boolean open = config.hotspotOpen();
                    connect.setText((open ? str(R.string.hotspot_open, Wifi.AP_SSID) : str(R.string.hotspot, Wifi.AP_SSID, pw))
                            + "\n" + str(R.string.then_open, "http://" + Wifi.AP_IP + port()));
                    link = open ? "WIFI:T:nopass;S:" + Wifi.AP_SSID + ";;" : "WIFI:T:WPA;S:" + Wifi.AP_SSID + ";P:" + pw + ";;";
                } else if (ip == null) {
                    connect.setText(str(R.string.connecting));
                    link = null;
                } else if (wifi.joinedRecently() != null) {  // just set up from a phone: scan to open
                    connect.setText(str(R.string.joined, wifi.joinedRecently()));
                    link = "http://" + ip + port() + "/" + (config.requireCode() ? "?k=" + config.code() : "");
                } else {
                    connect.setText(str(R.string.open_on_phone) + "\n" + "http://" + Mdns.NAME + port()
                            + (config.requireCode() ? "\n\n" + str(R.string.access_code, config.code()) : "")
                            + (usbNote.isEmpty() ? "" : "\n\n" + usbNote));
                    link = "http://" + ip + port() + "/" + (config.requireCode() ? "?k=" + config.code() : "");
                }
                if (link == null) {
                    qr.setVisibility(View.GONE);
                } else {
                    if (!link.equals(qrText)) {
                        qr.setImageBitmap(qrCode(link, qr.getLayoutParams().width));
                        qrText = link;
                    }
                    qr.setVisibility(View.VISIBLE);
                }
                long left = (splashUntil - SystemClock.uptimeMillis() + 999) / 1000;
                countdown.setText(waitingForIp || wifi.hotspotOn() || installing != null ? "" : localized().getQuantityString(R.plurals.photos_in, (int) left, (int) left));
            }
            splash.setVisibility(visible ? View.VISIBLE : View.GONE);
            ui.postDelayed(this, 1000);
        }
    };

    static Bitmap qrCode(String text, int size) {
        try {
            BitMatrix m = new QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, size, size);
            Bitmap b = Bitmap.createBitmap(size, size, Bitmap.Config.RGB_565);
            for (int y = 0; y < size; y++)
                for (int x = 0; x < size; x++) b.setPixel(x, y, m.get(x, y) ? Color.BLACK : Color.WHITE);
            return b;
        } catch (WriterException e) {
            return null;
        }
    }

    /**
     * Photos for the slideshow: the folder minus the ones skipped on the web page, limited to the
     * albums showing now (Albums.showing, null for all). Never empty while photos exist: if every
     * photo of those albums is skipped or gone, everything else shows.
     */
    List<File> slideshowPhotos(Set<String> showing) {
        List<File> all = Photos.list();
        Set<String> hidden = config.hidden();
        List<File> out = new ArrayList<>(all.size());
        for (File f : all) {
            String id = Photos.id(f);
            if (!hidden.contains(id) && (showing == null || showing.contains(id))) out.add(f);
        }
        return out.isEmpty() && showing != null ? slideshowPhotos(null) : out;
    }

    private Set<String> lastShowing;  // decoder thread only

    /** Decoder thread: decode the next photo, hand it to the UI, schedule the one after. */
    private final Runnable nextSlide = new Runnable() {
        @Override
        public void run() {
            if (!resumed) return;
            long slideMs = Math.max(5, config.slideSeconds()) * 1000L;
            if (light.isOff() && !current.isEmpty()) {  // screen off: pause, like the stock app
                decoder.postDelayed(this, 1000);
                return;
            }
            Set<String> showing = Albums.showing(config);
            if (showing == null ? lastShowing != null : !showing.equals(lastShowing)) {
                queue.clear();  // an album came into or out of season, or the choice changed: start over
                lastShowing = showing;
            }
            if (queue.isEmpty()) {
                queue = slideshowPhotos(showing);  // re-read each round so new photos show up
                if (config.shuffle()) Collections.shuffle(queue);
                else Collections.reverse(queue);  // taken from the end: in name order
            }
            if (queue.isEmpty()) {
                decoder.postDelayed(this, slideMs);  // no photos yet: look again later
                return;
            }
            display(queue.remove(queue.size() - 1));
            decoder.postDelayed(this, slideMs);
        }
    };

    /** Shows this photo now (from the web page), then the slideshow goes on from there. */
    void showNow(final File f) {
        decoder.post(new Runnable() {
            @Override
            public void run() {
                decoder.removeCallbacks(nextSlide);
                display(f);
                decoder.postDelayed(nextSlide, Math.max(5, config.slideSeconds()) * 1000L);
            }
        });
    }

    private void display(File f) {
        try {
            Bitmap d = Photos.decode(f, screenW, screenH);
            final Bitmap b = Photos.needsFill(d.getWidth(), d.getHeight()) ? Photos.fill(d, screenW, screenH) : d;
            Live.Clip found = config.livePhotos() ? Live.find(f) : null;
            final Live.Clip clip = found != null && !Live.hevc(found) ? found : null;
            current = Photos.id(f);
            ui.post(new Runnable() {
                @Override
                public void run() {
                    show(b);
                    if (clip != null) {  // once the still is in, it moves (not with the screen off)
                        playLive = new Runnable() {
                            @Override
                            public void run() { if (!screenDark()) live.play(clip); }
                        };
                        ui.postDelayed(playLive, FADE_MS);
                    }
                }
            });
        } catch (IOException | OutOfMemoryError e) {
            Log.w(TAG, "skipping " + f, e);
        }
    }

    private void show(Bitmap b) {
        ui.removeCallbacks(playLive);
        live.stop();
        ImageView next = back;
        back = front;
        front = next;
        Drawable old = next.getDrawable();
        next.setImageBitmap(b);
        next.setAlpha(0f);
        next.bringToFront();
        live.view.bringToFront();
        overlay.bringToFront();  // keep the order: photo, widgets, night dimming, splash
        dim.bringToFront();
        splash.bringToFront();
        next.animate().alpha(1f).setDuration(FADE_MS);
        if (old instanceof BitmapDrawable) {
            final Bitmap oldBitmap = ((BitmapDrawable) old).getBitmap();
            // Free it once no frame can still be drawing it.
            ui.postDelayed(new Runnable() {
                @Override
                public void run() {
                    oldBitmap.recycle();
                }
            }, FADE_MS * 2);
        }
    }

    /** First IPv4 address of an interface that is up (Wi-Fi client or hotspot), or null. */
    static String ipAddress() {
        try {
            Enumeration<NetworkInterface> all = NetworkInterface.getNetworkInterfaces();
            if (all == null) return null;
            for (NetworkInterface ni : Collections.list(all)) {
                if (!ni.isUp() || ni.isLoopback()) continue;
                for (InetAddress a : Collections.list(ni.getInetAddresses())) {
                    if (a instanceof Inet4Address) return a.getHostAddress();
                }
            }
        } catch (SocketException e) {
            Log.w(TAG, "no network interfaces", e);
        }
        return null;
    }
}
