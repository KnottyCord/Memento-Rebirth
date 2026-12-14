package org.mementorebirth.frame;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Point;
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
import android.widget.TextView;

import java.io.File;
import java.io.IOException;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.SocketException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.List;

/** HOME screen: fullscreen slideshow of /sdcard/Photos, IP overlay, LAN web server. */
public class MainActivity extends Activity {
    static final String TAG = "MementoRebirth";
    static final int PORT = 8080;
    // ponytail: fixed timings; they become settings with the web UI in version 2
    static final long SLIDE_MS = 15000, FADE_MS = 1000;
    private static final long OVERLAY_MS = 10000;
    private static final long BOOT_MAX_MS = 60000;  // give up waiting for Wi-Fi after this

    /** Name of the photo on screen now, for the web app. */
    static volatile String showing;

    private final Handler ui = new Handler(Looper.getMainLooper());
    private HandlerThread decoderThread;
    private Handler decoder;
    private WebServer web;

    private ImageView front, back;   // two stacked views so photos cross-fade
    private TextView overlay;
    private long overlayUntil;
    private boolean waitingForIp = true;
    private int screenW, screenH;
    private volatile boolean resumed;
    private volatile int photoCount;
    private List<File> queue = new ArrayList<>();  // decoder thread only

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

        Point size = new Point();
        getWindowManager().getDefaultDisplay().getRealSize(size);  // 1920x1080 on the frame
        screenW = size.x;
        screenH = size.y;

        FrameLayout stage = new FrameLayout(this);
        back = photoView();
        front = photoView();
        stage.addView(back);
        stage.addView(front);

        overlay = new TextView(this);
        overlay.setTextColor(Color.WHITE);
        overlay.setTextSize(TypedValue.COMPLEX_UNIT_SP, 28);
        overlay.setBackgroundColor(0xB0000000);
        int pad = screenH / 40;
        overlay.setPadding(pad * 2, pad, pad * 2, pad);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM | Gravity.LEFT);
        lp.setMargins(pad * 2, pad * 2, pad * 2, pad * 2);

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);
        root.addView(stage);
        root.addView(overlay, lp);
        setContentView(root);

        // Boot screen: stays up until Wi-Fi has an IP (at most BOOT_MAX_MS), then the photos.
        overlayUntil = SystemClock.uptimeMillis() + BOOT_MAX_MS;

        decoderThread = new HandlerThread("decoder");
        decoderThread.start();
        decoder = new Handler(decoderThread.getLooper());

        web = new WebServer(this, PORT);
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

    @Override
    protected void onResume() {
        super.onResume();
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN
                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
        resumed = true;
        ui.post(tick);
        decoder.post(nextSlide);
    }

    @Override
    protected void onPause() {
        resumed = false;
        ui.removeCallbacks(tick);
        decoder.removeCallbacks(nextSlide);
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        web.stop();
        decoderThread.quit();
        super.onDestroy();
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        if (e.getAction() == KeyEvent.ACTION_DOWN) {
            Log.i(TAG, "key " + e.getKeyCode());  // tells us which keycodes the frame's buttons send
            overlayUntil = SystemClock.uptimeMillis() + OVERLAY_MS;
            ui.removeCallbacks(tick);
            ui.post(tick);
        }
        // Back would close the home screen; swallow it. Everything else goes on as usual.
        return e.getKeyCode() == KeyEvent.KEYCODE_BACK || super.dispatchKeyEvent(e);
    }

    /** Once a second: refresh the overlay while it is up. Only a key press brings it back. */
    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            String ip = ipAddress();
            if (waitingForIp && ip != null) {
                waitingForIp = false;
                overlayUntil = Math.min(overlayUntil, SystemClock.uptimeMillis() + OVERLAY_MS);
            }
            boolean visible = SystemClock.uptimeMillis() < overlayUntil;
            if (visible) {
                overlay.setText("Memento Rebirth\n"
                        + (ip == null ? "No network" : "IP " + ip + "    http://" + ip + ":" + PORT)
                        + "\n" + photoCount + " photos");
            }
            overlay.setVisibility(visible ? View.VISIBLE : View.GONE);
            ui.postDelayed(this, 1000);
        }
    };

    /** Decoder thread: decode the next photo, hand it to the UI, schedule the one after. */
    private final Runnable nextSlide = new Runnable() {
        @Override
        public void run() {
            if (!resumed) return;
            if (queue.isEmpty()) {
                queue = Photos.list();  // re-read each round so new photos show up
                photoCount = queue.size();
                Collections.shuffle(queue);
            }
            if (queue.isEmpty()) {
                decoder.postDelayed(this, SLIDE_MS);  // no photos yet: look again later
                return;
            }
            final File f = queue.remove(queue.size() - 1);
            try {
                final Bitmap b = Photos.decode(f, screenW, screenH);
                ui.post(new Runnable() {
                    @Override
                    public void run() {
                        show(b);
                        showing = f.getName();
                    }
                });
                decoder.postDelayed(this, SLIDE_MS);
            } catch (IOException | OutOfMemoryError e) {
                Log.w(TAG, "skipping " + f, e);
                decoder.postDelayed(this, 1000);
            }
        }
    };

    private void show(Bitmap b) {
        ImageView next = back;
        back = front;
        front = next;
        Drawable old = next.getDrawable();
        next.setImageBitmap(b);
        next.setAlpha(0f);
        next.bringToFront();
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
