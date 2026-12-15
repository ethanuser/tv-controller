package com.tvcontroller.ambient;

import android.media.MediaPlayer;
import android.os.Handler;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.View;

import java.io.File;
import java.util.Collections;
import java.util.List;

/**
 * Plays a list of videos forever without sound. Between clips, and when a single clip
 * loops, the picture dips gently to black and back so there is never a hard cut.
 */
final class VideoDeck implements SurfaceHolder.Callback {
    private static final int DIP_MS = 1800, TICK_MS = 250;

    private final Handler h;
    private final SurfaceView surface;
    private final View veil;   // black cover used for the dip
    private List<File> list = Collections.emptyList();
    private int idx;
    private MediaPlayer mp;
    private File playing;
    private boolean ready, switching, paused, clipHasSound;
    private float soundGain;   // level for the clip's own sound; 0 keeps it muted
    private Runnable pending;

    VideoDeck(Handler h, SurfaceView surface, View veil) {
        this.h = h;
        this.surface = surface;
        this.veil = veil;
        surface.getHolder().addCallback(this);
    }

    void play(List<File> files) {
        h.removeCallbacks(tick);
        list = files;
        idx = 0;
        paused = false;
        if (list.isEmpty()) {
            cover(() -> release());
            return;
        }
        go(0);
        h.post(tick);
    }

    void skip(int dir) {
        if (list.isEmpty()) return;
        idx = (idx + dir + list.size()) % list.size();
        go(idx);
    }

    String current() { return list.isEmpty() ? null : Library.name(list.get(idx)); }

    boolean hasVideo() { return !list.isEmpty(); }

    /** Runs when a new clip has loaded, once clipHasSound() is known. */
    Runnable onClip;

    /** True when the clip on screen has its own sound track. */
    boolean clipHasSound() { return clipHasSound; }

    void setSoundGain(float g) {
        soundGain = g;
        applyVolume();
    }

    /** The clip's sound follows the picture: it fades with the dip to black. */
    private void applyVolume() {
        if (mp == null) return;
        float v = soundGain * (1 - veil.getAlpha());
        try { mp.setVolume(v, v); } catch (IllegalStateException ignored) { }
    }

    /** Pause fades to black and holds; resume fades back in. */
    void setPaused(boolean p) {
        if (p == paused || list.isEmpty()) return;
        paused = p;
        if (p) cover(() -> { if (mp != null) try { mp.pause(); } catch (IllegalStateException ignored) { } });
        else {
            if (mp != null) try { mp.start(); } catch (IllegalStateException ignored) { }
            reveal();
        }
    }

    void stop() {
        h.removeCallbacks(tick);
        veil.animate().cancel();
        veil.setAlpha(1);
        release();
        list = Collections.emptyList();
    }

    private void go(int i) {
        File f = list.get(i);
        switching = true;
        cover(() -> {
            if (f.equals(playing) && mp != null) {
                try { mp.seekTo(0); mp.start(); } catch (IllegalStateException e) { open(f); }
                switching = false;
                reveal();
            } else {
                open(f);
            }
        });
    }

    private void open(File f) {
        if (!ready) {   // surface not there yet; try again once it is
            pending = () -> open(f);
            return;
        }
        release();
        playing = f;
        MediaPlayer m = new MediaPlayer();
        mp = m;
        try {
            m.setDisplay(surface.getHolder());
            m.setDataSource(f.getPath());
            m.setVolume(0, 0);
            m.setOnPreparedListener(p -> {
                if (p != mp) return;
                clipHasSound = false;
                try {
                    for (MediaPlayer.TrackInfo t : p.getTrackInfo())
                        if (t.getTrackType() == MediaPlayer.TrackInfo.MEDIA_TRACK_TYPE_AUDIO) clipHasSound = true;
                } catch (Exception ignored) { }
                if (onClip != null) onClip.run();
                applyVolume();
                p.start();
                switching = false;
                if (!paused) h.postDelayed(this::reveal, 150);   // let the first frame land
            });
            m.setOnCompletionListener(p -> { if (p == mp && !switching) skip(1); });
            m.setOnErrorListener((p, what, extra) -> { if (p == mp) { switching = false; h.postDelayed(() -> skip(1), 1000); } return true; });
            m.prepareAsync();
        } catch (Exception e) {
            switching = false;
            h.postDelayed(() -> skip(1), 1000);
        }
    }

    private void release() {
        if (mp != null) { mp.release(); mp = null; }
        playing = null;
        clipHasSound = false;
    }

    private void cover(Runnable then) {
        veil.animate().cancel();
        veil.animate().alpha(1).setDuration((long) (DIP_MS * (1 - veil.getAlpha())))
                .setUpdateListener(a -> applyVolume()).withEndAction(then).start();
    }

    private void reveal() {
        veil.animate().cancel();
        veil.animate().alpha(0).setDuration(DIP_MS).setUpdateListener(a -> applyVolume()).start();
    }

    /** Start the dip a little before the clip ends, so the last frame is never a freeze. */
    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (mp != null && !switching && !paused) {
                try {
                    int dur = mp.getDuration(), pos = mp.getCurrentPosition();
                    if (dur > 3 * DIP_MS && pos >= dur - DIP_MS - 300) skip(1);
                } catch (IllegalStateException ignored) { }
            }
            h.postDelayed(this, TICK_MS);
        }
    };

    @Override public void surfaceCreated(SurfaceHolder holder) {
        ready = true;
        if (pending != null) { Runnable p = pending; pending = null; p.run(); }
    }

    @Override public void surfaceChanged(SurfaceHolder holder, int format, int w, int hgt) { }

    @Override public void surfaceDestroyed(SurfaceHolder holder) {
        ready = false;
        release();
    }
}
