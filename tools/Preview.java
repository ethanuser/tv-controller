package com.tvcontroller.ambient;

import java.io.DataOutputStream;
import java.io.FileOutputStream;
import java.io.BufferedOutputStream;

/**
 * Renders the built-in sounds to WAV files on the Mac so they can be heard and
 * level-checked without the TV. Run via ./preview.sh
 */
public class Preview {
    public static void main(String[] a) throws Exception {
        int secs = a.length > 1 ? Integer.parseInt(a[1]) : 60;
        render(new Birds(44100), a[0] + "/birds.wav", secs);
        render(new Ocean(44100), a[0] + "/ocean.wav", secs);
    }

    static void render(Source s, String path, int secs) throws Exception {
        int n = 44100 * secs, blk = 1024;
        float[] l = new float[blk], r = new float[blk];
        short[] pcm = new short[n * 2];
        double sum = 0, peak = 0;
        int clipped = 0;
        for (int i = 0; i < n; i += blk) {
            int m = Math.min(blk, n - i);
            s.render(l, r, m);
            for (int k = 0; k < m; k++) {
                float x = soft(l[k] * 0.8f), y = soft(r[k] * 0.8f);  // 80% = default volume
                sum += x * x + y * y;
                peak = Math.max(peak, Math.max(Math.abs(x), Math.abs(y)));
                if (Math.abs(x) > 0.95 || Math.abs(y) > 0.95) clipped++;
                pcm[2 * (i + k)] = (short) (x * 32000);
                pcm[2 * (i + k) + 1] = (short) (y * 32000);
            }
        }
        double rms = Math.sqrt(sum / (2.0 * n));
        System.out.printf("%-28s rms %.3f (%.1f dBFS)  peak %.3f  near-clip %.3f%%%n", path.replaceAll(".*/", ""),
                rms, 20 * Math.log10(rms), peak, 100.0 * clipped / n);
        try (DataOutputStream o = new DataOutputStream(new BufferedOutputStream(new FileOutputStream(path)))) {
            int bytes = pcm.length * 2;
            o.writeBytes("RIFF"); o.writeInt(Integer.reverseBytes(36 + bytes)); o.writeBytes("WAVEfmt ");
            o.writeInt(Integer.reverseBytes(16)); o.writeShort(Short.reverseBytes((short) 1)); o.writeShort(Short.reverseBytes((short) 2));
            o.writeInt(Integer.reverseBytes(44100)); o.writeInt(Integer.reverseBytes(44100 * 4));
            o.writeShort(Short.reverseBytes((short) 4)); o.writeShort(Short.reverseBytes((short) 16));
            o.writeBytes("data"); o.writeInt(Integer.reverseBytes(bytes));
            for (short v : pcm) o.writeShort(Short.reverseBytes(v));
        }
    }

    private static float soft(float x) {
        if (x > 3) return 1;
        if (x < -3) return -1;
        return x * (27 + x * x) / (27 + 9 * x * x);
    }
}
