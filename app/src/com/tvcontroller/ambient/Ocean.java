package com.tvcontroller.ambient;

/**
 * Endless surf. Each wave is filtered noise that swells as it approaches, breaks,
 * then washes out with a fizz of foam. The filter opens with the wave's energy,
 * so a breaking wave is both louder and brighter, like real surf.
 */
final class Ocean implements Source {
    private static final int MAX = 8;
    private final float sr;
    private final double[] start = new double[MAX], atk = new double[MAX], dec = new double[MAX];
    private final float[] peak = new float[MAX], pan = new float[MAX];
    private final boolean[] on = new boolean[MAX];
    private double t, nextWave = 0.3;
    private float l1, l2, r1, r2;   // two-pole lowpass per channel
    private float hl, hr;           // lowpass used to derive foam hiss
    private float rl, rr;           // low rumble
    private int seed = 0x2545F491;

    Ocean(float sr) { this.sr = sr; }

    private float white() {
        seed ^= seed << 13; seed ^= seed >>> 17; seed ^= seed << 5;
        return seed * (1f / 2147483648f);
    }

    private float rf(float a, float b) { return a + (b - a) * (white() * 0.5f + 0.5f); }

    private void spawn() {
        for (int w = 0; w < MAX; w++) {
            if (on[w]) continue;
            on[w] = true;
            start[w] = t;
            atk[w] = rf(1.8f, 3.6f);
            dec[w] = rf(1.3f, 2.8f);
            peak[w] = rf(0.45f, 1.0f);
            pan[w] = rf(-0.6f, 0.6f);
            break;
        }
        // Waves come in loose sets: mostly spaced out, sometimes close together.
        nextWave = t + (rf(0, 1) < 0.2f ? rf(3f, 4.5f) : rf(6f, 11f));
    }

    @Override
    public void render(float[] L, float[] R, int n) {
        final double dt = 1.0 / sr;
        int i = 0;
        while (i < n) {
            int blk = Math.min(32, n - i);
            if (t >= nextWave) spawn();
            float eL = 0.07f, eR = 0.07f, fL = 0, fR = 0;  // a little constant wash
            for (int w = 0; w < MAX; w++) {
                if (!on[w]) continue;
                double x = t - start[w];
                float e, foam;
                if (x < atk[w]) {
                    double p = x / atk[w];
                    e = (float) (peak[w] * p * p * p);
                    foam = 0;
                } else {
                    double y = x - atk[w];
                    e = (float) (peak[w] * Math.exp(-y / dec[w]));
                    foam = (float) (peak[w] * Math.exp(-y / (dec[w] * 0.6)));
                    if (y > dec[w] * 7) on[w] = false;
                }
                float gl = 1f - 0.45f * Math.max(0, pan[w]);
                float gr = 1f - 0.45f * Math.max(0, -pan[w]);
                eL += e * gl; eR += e * gr; fL += foam * gl; fR += foam * gr;
            }
            float aL = coef(180f + 2600f * Math.min(eL, 1.3f));
            float aR = coef(180f + 2600f * Math.min(eR, 1.3f));
            for (int k = 0; k < blk; k++, i++) {
                float n1 = white(), n2 = white();
                float nl = n1, nr = 0.55f * n1 + 0.83f * n2;
                l1 += aL * (nl - l1); l2 += aL * (l1 - l2);
                r1 += aR * (nr - r1); r2 += aR * (r1 - r2);
                hl += 0.25f * (nl - hl); hr += 0.25f * (nr - hr);
                rl += 0.012f * (nl - rl); rr += 0.012f * (nr - rr);
                L[i] = l2 * eL * 2.2f + (nl - hl) * fL * 0.05f + rl * 2.5f;
                R[i] = r2 * eR * 2.2f + (nr - hr) * fR * 0.05f + rr * 2.5f;
            }
            t += blk * dt;
        }
    }

    private float coef(float fc) { return (float) (1 - Math.exp(-2 * Math.PI * fc / sr)); }
}
