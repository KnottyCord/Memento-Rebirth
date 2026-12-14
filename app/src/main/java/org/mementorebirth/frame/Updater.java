package org.mementorebirth.frame;

import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.Socket;
import java.net.URL;
import java.security.KeyStore;
import java.security.MessageDigest;
import java.security.cert.Certificate;
import java.security.cert.CertificateFactory;
import java.util.Collections;
import java.util.Locale;

import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;
import javax.net.ssl.TrustManagerFactory;

/**
 * Self-update from the project's public GitHub releases. Checks once a day, downloads a newer
 * APK into the app's private folder and checks its SHA-256. Installing it needs root: the
 * loop in boot.sh installs files/update.apk (GUIDE.md, Self-update from GitHub). Android itself refuses an APK that is not
 * signed with the same key as the installed app.
 */
final class Updater implements Runnable {
    static final String LATEST = "https://api.github.com/repos/KnottyCord/Memento-Rebirth/releases/latest";
    private static final long DAY_MS = 24 * 3600 * 1000L, HOUR_MS = 3600 * 1000L;

    private final MainActivity app;
    private final File ready;
    private volatile int statusId = R.string.upd_not_checked;
    private volatile String statusArg = "";
    volatile String latest = "";

    /** The last result, in the frame's current language. */
    String status() { return app.str(statusId, statusArg); }

    /** True while checking or downloading: the page waits for the result. */
    boolean busy() { return statusId == R.string.upd_checking || statusId == R.string.upd_downloading; }

    /** Downloaded and checked, waiting for boot.sh to install it (within a minute): its version, else null. */
    String installing() { return statusId == R.string.upd_ready ? latest : null; }

    private void set(int id, String arg) {
        statusArg = arg;
        statusId = id;
    }

    Updater(MainActivity app) {
        this.app = app;
        ready = new File(app.getFilesDir(), "update.apk");
    }

    /** Checks now on its own thread, then again every day. */
    void start() {
        Thread t = new Thread(this, "updater");
        t.setDaemon(true);
        t.start();
    }

    void checkSoon() {
        new Thread(new Runnable() {
            @Override
            public void run() {
                check();
            }
        }, "update-check").start();
    }

    @Override
    public void run() {
        while (true) {
            boolean ok = check();
            try {
                Thread.sleep(ok ? DAY_MS : HOUR_MS);  // a failure at boot is usually the clock not set yet
            } catch (InterruptedException e) {
                return;
            }
        }
    }

    /** False when the check itself failed (no network, clock not set), so it is retried sooner. */
    synchronized boolean check() {
        try {
            set(R.string.upd_checking, "");
            JSONObject rel = new JSONObject(new String(get(LATEST), "UTF-8"));
            String tag = rel.getString("tag_name");
            latest = tag.replaceFirst("^[vV]", "");
            if (compare(latest, app.versionName()) <= 0) {
                set(R.string.upd_up_to_date, app.versionName());
                return true;
            }
            JSONArray assets = rel.getJSONArray("assets");
            String apkUrl = null, sha = null, shaUrl = null;
            for (int i = 0; i < assets.length(); i++) {
                JSONObject a = assets.getJSONObject(i);
                String n = a.getString("name");
                if (n.endsWith(".apk")) {
                    apkUrl = a.getString("browser_download_url");
                    String digest = a.optString("digest", "");  // "sha256:<hex>", set by GitHub
                    if (digest.startsWith("sha256:")) sha = digest.substring(7);
                } else if (n.endsWith(".apk.sha256")) {
                    shaUrl = a.getString("browser_download_url");
                }
            }
            if (sha == null && shaUrl != null) sha = new String(get(shaUrl), "US-ASCII").trim().split("\\s+")[0];
            if (apkUrl == null || sha == null) {
                set(R.string.upd_no_apk, latest);
                return true;
            }
            if (ready.isFile() && sha.equalsIgnoreCase(sha256(ready))) {
                set(R.string.upd_ready, latest);
                return true;
            }
            set(R.string.upd_downloading, latest);
            File part = new File(app.getFilesDir(), "update.part");
            download(apkUrl, part);
            if (!sha.equalsIgnoreCase(sha256(part))) {
                part.delete();
                set(R.string.upd_bad_sha, latest);
                return true;
            }
            if (!part.renameTo(ready)) throw new IOException("rename failed");
            // Android's installer (pm, run by boot.sh) reads it as another user: private files fail.
            ready.setReadable(true, false);
            set(R.string.upd_ready, latest);
            Log.i(MainActivity.TAG, "update " + latest + " ready");
            return true;
        } catch (Exception e) {
            String m = String.valueOf(e.getMessage());
            if (m.startsWith("HTTP 404 from api.github.com")) set(R.string.upd_no_release, app.versionName());
            else set(R.string.upd_failed, m);
            Log.w(MainActivity.TAG, "update check", e);
            return false;
        }
    }

    /** -1, 0 or 1, comparing "1.10" and "1.9" as numbers part by part. */
    static int compare(String a, String b) {
        String[] x = a.split("\\."), y = b.split("\\.");
        for (int i = 0; i < Math.max(x.length, y.length); i++) {
            int p = i < x.length ? num(x[i]) : 0, q = i < y.length ? num(y[i]) : 0;
            if (p != q) return p < q ? -1 : 1;
        }
        return 0;
    }

    private static int num(String s) {
        try {
            return Integer.parseInt(s.replaceAll("[^0-9].*$", ""));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    static String sha256(File f) throws Exception {
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        InputStream in = new java.io.FileInputStream(f);
        try {
            byte[] buf = new byte[65536];
            for (int n; (n = in.read(buf)) > 0; ) md.update(buf, 0, n);
        } finally {
            in.close();
        }
        StringBuilder s = new StringBuilder();
        for (byte b : md.digest()) s.append(String.format(Locale.US, "%02x", b));
        return s.toString();
    }

    byte[] get(String url) throws Exception {  // also used by Weather
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        fetch(url, out);
        return out.toByteArray();
    }

    private void download(String url, File to) throws Exception {
        OutputStream out = new FileOutputStream(to);
        try {
            fetch(url, out);
        } finally {
            out.close();
        }
    }

    /** HTTPS GET following redirects (GitHub sends downloads to another host). */
    private void fetch(String url, OutputStream out) throws Exception {
        for (int hop = 0; hop < 5; hop++) {
            HttpsURLConnection c = (HttpsURLConnection) new URL(url).openConnection();
            c.setSSLSocketFactory(tls());
            c.setInstanceFollowRedirects(false);
            c.setConnectTimeout(20000);
            c.setReadTimeout(60000);
            c.setRequestProperty("User-Agent", "memento-rebirth/" + app.versionName());
            c.setRequestProperty("Accept", "application/vnd.github+json, application/octet-stream");
            int code = c.getResponseCode();
            if (code / 100 == 3) {
                url = c.getHeaderField("Location");
                c.disconnect();
                continue;
            }
            if (code != HttpURLConnection.HTTP_OK) throw new IOException("HTTP " + code + " from " + new URL(url).getHost());
            InputStream in = c.getInputStream();
            try {
                byte[] buf = new byte[65536];
                for (int n; (n = in.read(buf)) > 0; ) out.write(buf, 0, n);
            } finally {
                in.close();
                c.disconnect();
            }
            return;
        }
        throw new IOException("too many redirects");
    }

    private SSLSocketFactory tls;

    /**
     * TLS 1.2 with modern cipher suites, trusting the system roots plus the ones GitHub
     * uses that 4.4 lacks (res/raw/github_roots.pem: ISRG Root X1, USERTrust ECC and RSA).
     */
    private synchronized SSLSocketFactory tls() throws Exception {
        if (tls != null) return tls;
        KeyStore ks = KeyStore.getInstance(KeyStore.getDefaultType());
        ks.load(null, null);
        KeyStore system = KeyStore.getInstance("AndroidCAStore");
        system.load(null, null);
        for (String alias : Collections.list(system.aliases())) ks.setCertificateEntry(alias, system.getCertificate(alias));
        InputStream roots = app.getResources().openRawResource(R.raw.github_roots);
        int i = 0;
        for (Certificate cert : CertificateFactory.getInstance("X.509").generateCertificates(roots)) {
            ks.setCertificateEntry("rebirth-" + i++, cert);
        }
        roots.close();
        TrustManagerFactory tmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
        tmf.init(ks);
        // Conscrypt (BoringSSL) inside the app: 4.4's own TLS has no cipher suite GitHub accepts.
        SSLContext ctx = SSLContext.getInstance("TLSv1.2", org.conscrypt.Conscrypt.newProvider());
        ctx.init(null, tmf.getTrustManagers(), null);
        tls = new Tls12(ctx.getSocketFactory());
        return tls;
    }

    /** Turns TLS 1.2 on for every socket (Android 4.4 supports it but leaves it off). */
    private static final class Tls12 extends SSLSocketFactory {
        private final SSLSocketFactory d;

        Tls12(SSLSocketFactory d) { this.d = d; }

        private static Socket on(Socket s) {
            if (s instanceof SSLSocket) ((SSLSocket) s).setEnabledProtocols(new String[]{"TLSv1.2"});
            return s;
        }

        @Override public String[] getDefaultCipherSuites() { return d.getDefaultCipherSuites(); }
        @Override public String[] getSupportedCipherSuites() { return d.getSupportedCipherSuites(); }
        @Override public Socket createSocket(Socket s, String h, int p, boolean a) throws IOException { return on(d.createSocket(s, h, p, a)); }
        @Override public Socket createSocket(String h, int p) throws IOException { return on(d.createSocket(h, p)); }
        @Override public Socket createSocket(String h, int p, InetAddress l, int lp) throws IOException { return on(d.createSocket(h, p, l, lp)); }
        @Override public Socket createSocket(InetAddress h, int p) throws IOException { return on(d.createSocket(h, p)); }
        @Override public Socket createSocket(InetAddress h, int p, InetAddress l, int lp) throws IOException { return on(d.createSocket(h, p, l, lp)); }
    }
}
