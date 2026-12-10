package com.tvcontroller.ambient;

import android.media.AudioManager;
import android.media.MediaPlayer;
import android.os.Handler;

import java.io.File;
import java.util.Collections;
import java.util.List;

/**
 * Plays a list of recordings forever, crossfading into the next one a few seconds
 * before each ends. A single recording crossfades into a fresh copy of itself, so
 * loops have no gap or jump.
 */
final class AudioDeck {
    private static final int XFADE_MS = 5000, TICK_MS = 100;

    private final Handler h;
    private List<File> list = Collections.emptyList();
    private int idx;
    private MediaPlayer cur, old;
    private float curFade, oldFade, gain;

    AudioDeck(Handler h) { this.h = h; }

    void play(List<File> files) {
        stop();
        list = files;
        idx = 0;
        if (!list.isEmpty()) {
            crossTo(0);
            h.post(tick);
        }
    }

    void skip(int dir) {
        if (list.isEmpty()) return;
        idx = (idx + dir + list.size()) % list.size();
        crossTo(idx);
    }

    String current() { return list.isEmpty() ? null : Library.name(list.get(idx)); }

    /** Overall level 0..1; fades are applied on top. */
    void setGain(float g) { gain = g; }

    void stop() {
        h.removeCallbacks(tick);
        if (cur != null) cur.release();
        if (old != null) old.release();
        cur = old = null;
        list = Collections.emptyList();
    }

    private void crossTo(int i) {
        if (old != null) old.release();
        old = cur;
        oldFade = curFade;
        cur = open(list.get(i));
        curFade = 0;
    }

    private MediaPlayer open(File f) {
        MediaPlayer mp = new MediaPlayer();
        try {
            mp.setAudioStreamType(AudioManager.STREAM_MUSIC);
            mp.setDataSource(f.getPath());
            mp.prepare();
            mp.setVolume(0, 0);
            mp.setOnCompletionListener(m -> { if (m == cur) skip(1); });
            mp.start();
            return mp;
        } catch (Exception e) {
            mp.release();
            return null;
        }
    }

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            float step = (float) TICK_MS / XFADE_MS;
            if (cur == null && !list.isEmpty() && old == null) skip(1);  // unreadable file: move on
            if (cur != null) {
                try {
                    int dur = cur.getDuration(), pos = cur.getCurrentPosition();
                    if (old == null && dur > 2 * XFADE_MS && pos >= dur - XFADE_MS) skip(1);
                } catch (IllegalStateException ignored) { }
            }
            curFade = Math.min(1, curFade + step);
            oldFade -= step;
            if (cur != null) cur.setVolume(curFade * curFade * gain, curFade * curFade * gain);
            if (old != null) {
                if (oldFade <= 0) { old.release(); old = null; }
                else old.setVolume(oldFade * oldFade * gain, oldFade * oldFade * gain);
            }
            h.postDelayed(this, TICK_MS);
        }
    };
}
