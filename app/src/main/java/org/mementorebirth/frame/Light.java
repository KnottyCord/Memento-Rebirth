package org.mementorebirth.frame;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.IBinder;
import android.os.Parcel;
import android.util.Log;

/**
 * Backlight from the light sensor, the way the stock app does it (GUIDE.md, Brightness algorithm): lux from the
 * TSL2591 through the "image.player" service, backlight through the Settings app's
 * BrightnessService, 30 updates a second, 4 s average, smooth ramps, off in the dark.
 */
final class Light implements Runnable {
    // Lux bands, brightest first, and the stock tables that go with them (GUIDE.md, Brightness algorithm).
    static final int[] LUX = {20000, 12000, 2000, 1000, 500, 250, 100, 50, 20, 1, 0};
    static final int[] STEP = {10, 10, 10, 10, 10, 10, 8, 6, 5, 4, 3};    // change needed to start a ramp
    static final int[] OFF_LUX = {0, 1, 3, 5, 10, 25, 35, 50, 75, 100, 100};  // "off threshold" setting
    static final int OFF = -255, MIN_BACKLIGHT = 4, MAX = 180;
    static final int INFO_LEVEL = 40;  // the connection info must be readable, even in a dark room
    private static final int INVALID_LUX = 20480000, TICK_MS = 33, WINDOW = 120;
    private static final float DT = TICK_MS / 1000f, DARK_SECONDS = 120f;

    private final MainActivity app;
    private final HandlerThread thread = new HandlerThread("light");
    private Handler h;
    private IBinder sensor;
    private volatile IBinder backlight;

    private final int[] window = new int[WINDOW];
    private int filled, next;
    private float zeroSeconds, belowSeconds, aboveSeconds, invalidSeconds = 1f;
    private boolean belowThreshold, ramping;
    private float current = 160;  // the stock app leaves the backlight at its maximum when paused
    private int applied = Integer.MIN_VALUE;
    private volatile boolean off;

    private final ServiceConnection conn = new ServiceConnection() {
        @Override
        public void onServiceConnected(ComponentName n, IBinder b) {
            backlight = b;
            applied = Integer.MIN_VALUE;  // push the current level again
        }

        @Override
        public void onServiceDisconnected(ComponentName n) {
            backlight = null;
        }
    };

    Light(MainActivity app) {
        this.app = app;
        thread.start();
        h = new Handler(thread.getLooper());
        Intent i = new Intent("com.android.settings.BrightnessService.BIND").setPackage("com.android.settings");
        if (!app.bindService(i, conn, Context.BIND_AUTO_CREATE)) Log.w(MainActivity.TAG, "no BrightnessService");
    }

    void resume() {
        h.removeCallbacks(this);
        h.post(new Runnable() {
            @Override
            public void run() {  // the stock app set the backlight to its maximum while we were away
                current = 160;
                applied = Integer.MIN_VALUE;
                ramping = true;
            }
        });
        h.post(this);
    }
    void pause() { h.removeCallbacks(this); }

    void stop() {
        h.removeCallbacks(this);
        app.unbindService(conn);
        thread.quit();
    }

    /** True once the backlight is off (dark room or sleep hours): the slideshow pauses. */
    boolean isOff() { return off; }

    /** Stock table value for this lux, interpolated between the two nearest bands. */
    static float interp(int lux, int[] table) {
        lux = Math.max(0, Math.min(lux, LUX[0]));
        int i = 10;
        while (i > 0 && LUX[i] < lux) i--;
        if (i == 10) return table[10];
        float r = Math.min(1f, (float) (lux - LUX[i + 1]) / (LUX[i] - LUX[i + 1]));
        return table[i] * r + table[i + 1] * (1 - r);
    }

    /** Brightness for the averaged lux: -255 is off, 4 to 180 is the backlight, in between dims the picture. */
    static int target(int lux, int[] curve, int offset) {
        int t = Math.round(interp(lux, curve));
        return t <= OFF ? OFF : Math.max(-240, Math.min(MAX, t + offset));
    }

    @Override
    public void run() {
        h.postDelayed(this, TICK_MS);
        int lux = readLux();
        if (lux == INVALID_LUX || lux < 0) {  // -1: stopped (the stock app stops it when paused): restart once a second
            invalidSeconds += DT;
            if (invalidSeconds >= 1f) {
                invalidSeconds = 0;
                try { call(21); } catch (Exception ignored) { sensor = null; }  // 21 = sensor start
            }
            return;
        }
        invalidSeconds = 0;
        // A dark room must stay dark for 2 minutes before the screen goes off.
        if (lux == 0 && zeroSeconds < DARK_SECONDS) {
            zeroSeconds += DT;
            lux = 1;
        } else if (lux != 0) {
            zeroSeconds = 0;
        }
        window[next] = lux;
        next = (next + 1) % WINDOW;
        if (filled < WINDOW) filled++;
        long sum = 0;
        for (int i = 0; i < filled; i++) sum += window[i];
        int avg = (int) (sum / filled);

        Config cfg = app.config;
        int threshold = OFF_LUX[Math.max(0, Math.min(10, cfg.offThreshold()))];
        if (threshold > 0) {  // optional: off below a set light level, after 2 s
            if (avg < threshold) { belowSeconds += DT; aboveSeconds = 0; }
            else if (avg > threshold) { aboveSeconds += DT; belowSeconds = 0; }
            if (belowSeconds > 2) belowThreshold = true;
            if (aboveSeconds > 2) belowThreshold = false;
        } else {
            belowThreshold = false;
        }

        int target = belowThreshold || app.sleeping() ? OFF : target(avg, cfg.curve(), cfg.brightnessOffset());
        if (app.infoSeconds() > 0) target = Math.max(target, INFO_LEVEL);
        float diff = target - current;
        if (!ramping && Math.abs(diff) >= Math.round(interp(avg, STEP))) ramping = true;
        if (ramping) {
            float step = Math.min(Math.abs(diff), Math.abs(diff) / 32f + (target == OFF ? 0.5f : 0.375f));
            current += Math.signum(diff) * step;
            if (Math.abs(target - current) < 0.5f) {
                current = target;
                ramping = false;
            }
        }
        apply(Math.round(current));
    }

    private void apply(int v) {
        if (v == applied) return;
        IBinder b = backlight;
        if (b == null) return;
        int level = v <= OFF ? 0 : Math.max(MIN_BACKLIGHT, v);
        Parcel d = Parcel.obtain(), r = Parcel.obtain();
        try {
            d.writeInt(level);
            b.transact(3, d, r, 0);  // BrightnessService: 3 = set
            applied = v;
            off = v <= OFF;
            app.setDim(v >= MIN_BACKLIGHT ? 0f : Math.min(1f, v / (float) OFF));
        } catch (Exception e) {
            Log.w(MainActivity.TAG, "backlight", e);
        } finally {
            d.recycle();
            r.recycle();
        }
    }

    private int readLux() {
        try {
            if (sensor == null) {
                sensor = (IBinder) Class.forName("android.os.ServiceManager")
                        .getMethod("getService", String.class).invoke(null, "image.player");
            }
            return sensor == null ? INVALID_LUX : call(23);  // image.player: 23 = lux
        } catch (Exception e) {
            sensor = null;
            return INVALID_LUX;
        }
    }

    private int call(int code) throws Exception {
        if (sensor == null) throw new IllegalStateException("no image.player");
        Parcel d = Parcel.obtain(), r = Parcel.obtain();
        try {
            d.writeInterfaceToken("android.ui.IImagePlayerService");
            sensor.transact(code, d, r, 0);
            return r.readInt();
        } finally {
            d.recycle();
            r.recycle();
        }
    }
}
