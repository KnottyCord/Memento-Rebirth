package org.mementorebirth.frame;

import android.graphics.Matrix;
import android.graphics.SurfaceTexture;
import android.media.MediaPlayer;
import android.util.Log;
import android.view.Surface;
import android.view.TextureView;

import java.io.FileInputStream;

/**
 * Plays a live photo's movement once over the still, without sound, then fades back to the
 * still. A TextureView (unlike a SurfaceView) fades and sits between the photo and the widgets.
 * UI thread only.
 */
final class LivePlayer implements TextureView.SurfaceTextureListener {
    private static final long FADE_MS = 400;

    final TextureView view;
    private final MainActivity app;
    private SurfaceTexture texture;
    private MediaPlayer player;
    private Live.Clip waiting;

    LivePlayer(MainActivity app) {
        this.app = app;
        view = new TextureView(app);
        view.setSurfaceTextureListener(this);
        view.setAlpha(0f);
    }

    boolean playing() { return player != null; }

    void play(Live.Clip clip) {
        if (player != null) {  // another one still going: drop it now
            player.release();
            player = null;
        }
        waiting = null;
        if (texture == null) {
            waiting = clip;  // starts when the view has its surface
            return;
        }
        FileInputStream in = null;
        try {
            final MediaPlayer mp = new MediaPlayer();
            player = mp;
            in = new FileInputStream(clip.file);
            mp.setDataSource(in.getFD(), clip.offset, clip.length);
            mp.setSurface(new Surface(texture));
            mp.setVolume(0f, 0f);
            mp.setOnVideoSizeChangedListener(new MediaPlayer.OnVideoSizeChangedListener() {
                @Override
                public void onVideoSizeChanged(MediaPlayer m, int w, int h) { fit(w, h); }
            });
            mp.setOnPreparedListener(new MediaPlayer.OnPreparedListener() {
                @Override
                public void onPrepared(MediaPlayer m) {
                    if (player != m) return;
                    fit(m.getVideoWidth(), m.getVideoHeight());
                    m.start();
                    view.animate().alpha(1f).setDuration(FADE_MS);
                    app.overlay.live(true);
                }
            });
            mp.setOnCompletionListener(new MediaPlayer.OnCompletionListener() {
                @Override
                public void onCompletion(MediaPlayer m) { stop(); }
            });
            mp.setOnErrorListener(new MediaPlayer.OnErrorListener() {
                @Override
                public boolean onError(MediaPlayer m, int what, int extra) {
                    Log.w(MainActivity.TAG, "live photo: player error " + what + "/" + extra);
                    stop();
                    return true;
                }
            });
            mp.prepareAsync();
        } catch (Exception e) {
            Log.w(MainActivity.TAG, "live photo " + clip.file, e);
            stop();
        } finally {
            try {
                if (in != null) in.close();  // the player keeps its own copy of the descriptor
            } catch (java.io.IOException ignored) {
                // nothing to do
            }
        }
    }

    /** Back to the still: fade the movement out, then free the player. */
    void stop() {
        waiting = null;
        app.overlay.live(false);
        final MediaPlayer mp = player;
        player = null;
        if (mp == null) return;
        view.animate().alpha(0f).setDuration(FADE_MS);
        view.postDelayed(new Runnable() {  // not withEndAction: it is skipped if the fade is interrupted
            @Override
            public void run() { mp.release(); }
        }, FADE_MS + 50);
    }

    /** Fit the video inside the screen, centered, like the photo (a TextureView stretches it otherwise). */
    private void fit(int w, int h) {
        int vw = view.getWidth(), vh = view.getHeight();
        if (w <= 0 || h <= 0 || vw <= 0 || vh <= 0) return;
        float s = Math.min((float) vw / w, (float) vh / h);
        Matrix m = new Matrix();
        m.setScale(w * s / vw, h * s / vh, vw / 2f, vh / 2f);
        view.setTransform(m);
    }

    @Override
    public void onSurfaceTextureAvailable(SurfaceTexture st, int w, int h) {
        texture = st;
        if (waiting != null) play(waiting);
    }

    @Override
    public boolean onSurfaceTextureDestroyed(SurfaceTexture st) {
        stop();
        texture = null;
        return true;
    }

    @Override
    public void onSurfaceTextureSizeChanged(SurfaceTexture st, int w, int h) { }

    @Override
    public void onSurfaceTextureUpdated(SurfaceTexture st) { }
}
