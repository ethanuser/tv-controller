package com.tvcontroller.ambient;

import java.util.ArrayList;
import java.util.Random;

/**
 * A small generated dawn chorus. Each bird has its own fixed song (whistle, trill,
 * chirps, warble or coo) that it repeats with slight variation, in bouts with pauses,
 * from its own spot in the stereo field. Distant birds are quieter and more reverberant.
 * Every few minutes a bird leaves and a new one arrives, so it never settles into a loop.
 */
final class Birds implements Source {
    private static final int TABLE = 4096;
    private static final float[] SIN = new float[TABLE + 1];
    static {
        for (int i = 0; i <= TABLE; i++) SIN[i] = (float) Math.sin(2 * Math.PI * i / TABLE);
    }

    /** Sine of a phase measured in cycles. */
    private static float sin(double cycles) {
        double f = cycles - Math.floor(cycles);
        float x = (float) (f * TABLE);
        int i = (int) x;
        if (i >= TABLE) i = TABLE - 1;
        float fr = x - i;
        return SIN[i] + (SIN[i + 1] - SIN[i]) * fr;
    }

    private static final class Note {
        double start; float dur, f0, f1, vr, vd, amp, gl, gr, send, h2;
        double ph, vph;
    }

    private static final class Bird {
        float[][] song;            // each: offset, dur, f0, f1, vibRate, vibDepth, amp
        float gl, gr, send, gain, h2, meanGap, length;
        double next;
        int boutLeft;
    }

    private final float sr;
    private final Random rnd = new Random();
    private final ArrayList<Bird> birds = new ArrayList<>();
    private final ArrayList<Note> notes = new ArrayList<>();
    private double t, nextSwap;

    // Small Freeverb-style room, fed in mono, out in stereo.
    private final float[][] comb = new float[8][];
    private final int[] combIdx = new int[8];
    private final float[] combFilt = new float[8];
    private final float[][] ap = new float[4][];
    private final int[] apIdx = new int[4];
    private float b1, b2, b3, b4;  // breeze filters
    private int seed = 0x1234567;

    Birds(float sr) {
        this.sr = sr;
        int[] cl = {1116, 1188, 1277, 1356};
        int[] al = {556, 441};
        float s = sr / 44100f;
        for (int c = 0; c < 4; c++) {
            comb[c] = new float[(int) (cl[c] * s)];
            comb[c + 4] = new float[(int) ((cl[c] + 23) * s)];
        }
        for (int a = 0; a < 2; a++) {
            ap[a] = new float[(int) (al[a] * s)];
            ap[a + 2] = new float[(int) ((al[a] + 23) * s)];
        }
        int count = 5 + rnd.nextInt(2);
        for (int i = 0; i < count; i++) birds.add(makeBird());
        nextSwap = rf(150, 300);
    }

    private float rf(float a, float b) { return a + (b - a) * rnd.nextFloat(); }

    private float white() {
        seed ^= seed << 13; seed ^= seed >>> 17; seed ^= seed << 5;
        return seed * (1f / 2147483648f);
    }

    private Bird makeBird() {
        // Weighted toward songbirds; the low coo is rarer.
        int[] types = {0, 0, 1, 1, 2, 2, 3, 3, 4};
        int type = types[rnd.nextInt(types.length)];
        ArrayList<float[]> song = new ArrayList<>();
        float off = 0, h2;
        switch (type) {
            case 0: { // clear whistled phrase
                int n = 2 + rnd.nextInt(3);
                float base = rf(2000, 3600);
                for (int k = 0; k < n; k++) {
                    float d = rf(0.16f, 0.38f), f0 = base * rf(0.85f, 1.2f);
                    song.add(new float[]{off, d, f0, f0 * rf(0.85f, 1.2f), rf(5, 9), rf(0, 40), 1f});
                    off += d + rf(0.05f, 0.14f);
                }
                h2 = 0.08f;
                break;
            }
            case 1: { // fast trill
                int n = 10 + rnd.nextInt(14);
                float base = rf(4200, 6200), drift = rf(-0.25f, 0.15f), ratio = rf(0.7f, 0.82f);
                float d = rf(0.035f, 0.06f), gap = rf(0.01f, 0.025f);
                for (int k = 0; k < n; k++) {
                    float f0 = base * (1 + drift * k / n);
                    float amp = 0.6f + 0.4f * (float) Math.sin(Math.PI * k / n);
                    song.add(new float[]{off, d, f0, f0 * ratio, 0, 0, amp});
                    off += d + gap;
                }
                h2 = 0.12f;
                break;
            }
            case 2: { // rising chirps
                int n = 3 + rnd.nextInt(5);
                float base = rf(2800, 4400), up = rf(1.25f, 1.6f), d = rf(0.06f, 0.1f), gap = rf(0.08f, 0.17f);
                for (int k = 0; k < n; k++) {
                    float f0 = base * rf(0.95f, 1.05f);
                    song.add(new float[]{off, d, f0, f0 * up, 0, 0, 1f});
                    off += d + gap;
                }
                h2 = 0.2f;
                break;
            }
            case 3: { // warble
                int n = 1 + rnd.nextInt(2);
                for (int k = 0; k < n; k++) {
                    float d = rf(0.6f, 1.3f), f = rf(2900, 4200);
                    song.add(new float[]{off, d, f, f * rf(0.9f, 1.1f), rf(9, 17), rf(250, 650), 1f});
                    off += d + rf(0.15f, 0.4f);
                }
                h2 = 0.1f;
                break;
            }
            default: { // soft low coo
                int n = 3 + rnd.nextInt(3);
                float base = rf(420, 620), d = rf(0.25f, 0.5f), gap = rf(0.12f, 0.3f);
                for (int k = 0; k < n; k++) {
                    song.add(new float[]{off, d, base, base * 0.94f, 4, 8, k == 0 ? 0.7f : 1f});
                    off += d + gap;
                }
                h2 = 0.3f;
                break;
            }
        }
        Bird b = new Bird();
        b.song = song.toArray(new float[0][]);
        b.length = off;
        b.h2 = h2;
        b.gain = rnd.nextFloat() < 0.4f ? rf(0.55f, 1f) : rf(0.15f, 0.45f);
        float pan = rf(-0.8f, 0.8f);
        b.gl = (float) Math.cos((pan + 1) * Math.PI / 4);
        b.gr = (float) Math.sin((pan + 1) * Math.PI / 4);
        b.send = 0.15f + 0.6f * (1 - b.gain);
        b.meanGap = rf(5, 16);
        b.next = t + rf(0.5f, 8f);
        b.boutLeft = 1 + rnd.nextInt(3);
        return b;
    }

    private void call(Bird b) {
        float pitch = rf(0.96f, 1.04f), tempo = rf(0.94f, 1.08f);
        for (float[] s : b.song) {
            Note n = new Note();
            n.start = t + s[0] * tempo;
            n.dur = s[1] * tempo;
            n.f0 = s[2] * pitch; n.f1 = s[3] * pitch;
            n.vr = s[4]; n.vd = s[5];
            n.amp = 0.42f * b.gain * s[6] * rf(0.85f, 1f);
            n.gl = b.gl; n.gr = b.gr; n.send = b.send; n.h2 = b.h2;
            notes.add(n);
        }
        if (b.boutLeft > 0) {
            b.boutLeft--;
            b.next = t + b.length * tempo + rf(0.6f, 2.5f);
        } else {
            b.boutLeft = 1 + rnd.nextInt(4);
            b.next = t + b.length * tempo - b.meanGap * Math.log(1 - rnd.nextFloat() * 0.95f);
        }
    }

    @Override
    public void render(float[] L, float[] R, int n) {
        final double dt = 1.0 / sr;
        int i = 0;
        while (i < n) {
            int blk = Math.min(64, n - i);
            for (Bird b : birds) if (t >= b.next) call(b);
            if (t >= nextSwap) {
                birds.remove(rnd.nextInt(birds.size()));
                birds.add(makeBird());
                nextSwap = t + rf(150, 300);
            }
            float breezeAmp = 0.7f + 0.3f * (float) Math.sin(t * 0.31) * (float) Math.sin(t * 0.073 + 1);
            for (int k = 0; k < blk; k++, i++) {
                double tt = t + k * dt;
                float dl = 0, dr = 0, wet = 0;
                for (int j = notes.size() - 1; j >= 0; j--) {
                    Note no = notes.get(j);
                    double x = (tt - no.start) / no.dur;
                    if (x < 0) continue;
                    if (x >= 1) { notes.remove(j); continue; }
                    float s = sin(x * 0.5);
                    float env = s * s;
                    float f = no.f0 + (no.f1 - no.f0) * (float) x + no.vd * sin(no.vph);
                    no.vph += no.vr / sr;
                    no.ph += f / sr;
                    float v = (sin(no.ph) + no.h2 * sin(no.ph * 2)) * env * no.amp;
                    dl += v * no.gl; dr += v * no.gr; wet += v * no.send;
                }
                // Gentle breeze bed, low and slowly breathing.
                float w = white();
                b1 += 0.03f * (w - b1); b2 += 0.03f * (b1 - b2);
                float w2 = white();
                b3 += 0.03f * (w2 - b3); b4 += 0.03f * (b3 - b4);
                float bl = b2 * 1.6f * breezeAmp, br = b4 * 1.6f * breezeAmp;

                float in = wet * 0.12f, ol = 0, or = 0;
                for (int c = 0; c < 8; c++) {
                    float[] buf = comb[c];
                    float o = buf[combIdx[c]];
                    combFilt[c] = o * 0.7f + combFilt[c] * 0.3f;
                    buf[combIdx[c]] = in + combFilt[c] * 0.8f;
                    if (++combIdx[c] >= buf.length) combIdx[c] = 0;
                    if (c < 4) ol += o; else or += o;
                }
                for (int a = 0; a < 4; a++) {
                    float[] buf = ap[a];
                    float bo = buf[apIdx[a]];
                    float x = a < 2 ? ol : or;
                    float y = -x + bo;
                    buf[apIdx[a]] = x + bo * 0.5f;
                    if (++apIdx[a] >= buf.length) apIdx[a] = 0;
                    if (a < 2) ol = y; else or = y;
                }
                L[i] = dl + ol + bl;
                R[i] = dr + or + br;
            }
            t += blk * dt;
        }
    }
}
