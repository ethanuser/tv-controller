package com.tvcontroller.ambient;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.os.SystemClock;
import android.view.View;

/** Day: a slow, muted morning sky with a soft sun glow. Night: pure black. */
final class SceneView extends View {
    private final Paint sky = new Paint(), glow = new Paint();
    private final long t0 = SystemClock.uptimeMillis();
    private boolean on;

    SceneView(Context c) { super(c); }

    void setScene(boolean on) {
        this.on = on;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas c) {
        if (!on) {
            c.drawColor(Color.BLACK);
            return;
        }
        int w = getWidth(), h = getHeight();
        float t = (SystemClock.uptimeMillis() - t0) / 1000f;
        float p = (float) (Math.sin(t * 2 * Math.PI / 120) + 1) / 2;
        int top = mix(0xFF1B3346, 0xFF22403A, p);
        int bottom = mix(0xFF4C6E5E, 0xFF7A8F68, p);
        sky.setShader(new LinearGradient(0, 0, 0, h, top, bottom, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, sky);
        float gx = w * (0.68f + 0.04f * (float) Math.sin(t * 2 * Math.PI / 300));
        float gy = h * (0.30f - 0.05f * p);
        glow.setShader(new RadialGradient(gx, gy, h * 0.55f, 0x38FFE6B0, 0x00FFE6B0, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, glow);
        postInvalidateDelayed(80);
    }

    private static int mix(int a, int b, float p) {
        int r = (int) (Color.red(a) + (Color.red(b) - Color.red(a)) * p);
        int g = (int) (Color.green(a) + (Color.green(b) - Color.green(a)) * p);
        int bl = (int) (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * p);
        return Color.rgb(r, g, bl);
    }
}
