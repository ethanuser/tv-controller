package com.tvcontroller.ambient;

import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;
import android.media.MediaPlayer;

import java.io.File;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** Something that plays continuously at an adjustable gain (0 to 1). */
abstract class Player {
    abstract void start();
    abstract void setGain(float g);
    abstract void release();

    /** Streams a generated Source through an AudioTrack on its own thread. */
    static final class Synth extends Player implements Runnable {
        static final int RATE = 44100;
        private final Source src;
        private volatile float target;
        private volatile boolean running = true;
        private float gain;

        Synth(Source src) { this.src = src; }

        @Override void start() {
            Thread th = new Thread(this, "ambient-synth");
            th.setPriority(Thread.MAX_PRIORITY);
            th.start();
        }

        @Override void setGain(float g) { target = g; }

        @Override void release() { running = false; }

        @Override public void run() {
            int min = AudioTrack.getMinBufferSize(RATE, AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_PCM_16BIT);
            AudioTrack at = new AudioTrack(AudioManager.STREAM_MUSIC, RATE, AudioFormat.CHANNEL_OUT_STEREO,
                    AudioFormat.ENCODING_PCM_16BIT, Math.max(min * 2, 32768), AudioTrack.MODE_STREAM);
            final int n = 1024;
            float[] l = new float[n], r = new float[n];
            short[] out = new short[n * 2];
            try {
                at.play();
                while (running) {
                    src.render(l, r, n);
                    float tg = target;
                    for (int i = 0; i < n; i++) {
                        gain += (tg - gain) * 0.0005f;
                        out[2 * i] = (short) (soft(l[i] * gain) * 32000);
                        out[2 * i + 1] = (short) (soft(r[i] * gain) * 32000);
                    }
                    at.write(out, 0, out.length);
                }
            } finally {
                try { at.pause(); at.flush(); at.stop(); } catch (Exception ignored) { }
                at.release();
            }
        }

        /** Gentle limiter so loud moments round off instead of clipping. */
        private static float soft(float x) {
            if (x > 3) return 1;
            if (x < -3) return -1;
            return x * (27 + x * x) / (27 + 9 * x * x);
        }
    }

    /** Plays the user's own recordings from a folder, shuffled, looping forever. */
    static final class Files extends Player {
        private final List<File> files;
        private MediaPlayer mp;
        private int idx;
        private float gain;
        private boolean released;

        Files(File[] f) {
            files = Arrays.asList(f);
            Collections.shuffle(files);
        }

        @Override void start() { play(0); }

        private void play(int i) {
            if (released) return;
            idx = i;
            try {
                mp = new MediaPlayer();
                mp.setAudioStreamType(AudioManager.STREAM_MUSIC);
                mp.setDataSource(files.get(i).getPath());
                mp.setLooping(files.size() == 1);
                mp.setOnCompletionListener(m -> { m.release(); mp = null; play((idx + 1) % files.size()); });
                mp.prepare();
                mp.setVolume(gain, gain);
                mp.start();
            } catch (Exception e) {
                if (mp != null) mp.release();
                mp = null;
                if (files.size() > 1 && i + 1 < files.size()) play(i + 1);
            }
        }

        @Override void setGain(float g) {
            gain = g;
            if (mp != null) try { mp.setVolume(g, g); } catch (IllegalStateException ignored) { }
        }

        @Override void release() {
            released = true;
            if (mp != null) { mp.release(); mp = null; }
        }

        static File[] find(File dir) {
            if (dir == null) return new File[0];
            File[] f = dir.listFiles((d, name) -> name.toLowerCase().matches(".*\\.(mp3|m4a|aac|ogg|opus|wav|flac)$"));
            return f == null ? new File[0] : f;
        }
    }
}
