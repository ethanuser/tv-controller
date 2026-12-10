package com.tvcontroller.ambient;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.format.DateFormat;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.File;
import java.util.Calendar;

/**
 * Full-screen ambient player. Picks day or night from the clock, crossfades between them,
 * and shows a small settings panel on OK or Menu. Back exits to the Fire TV home screen.
 */
public class MainActivity extends Activity {
    private static final long FADE_MS = 3000;

    private final Handler h = new Handler(Looper.getMainLooper());
    private SceneView scene;
    private TextView hud;
    private LinearLayout panel;
    private Row[] rows;
    private int sel;

    private Player cur, old;
    private float curFade, oldFade;
    private String mode;
    private long sleepAt;
    private boolean quiet;   // sleep timer fired, or paused with play/pause

    private final class Row {
        final String key;
        final View view;
        final TextView value;
        Row(String key, String icon, String label) {
            this.key = key;
            LinearLayout v = new LinearLayout(MainActivity.this);
            v.setGravity(Gravity.CENTER_VERTICAL);
            v.setPadding(dp(16), dp(10), dp(16), dp(10));
            TextView ic = text(icon + "\uFE0E", 20, 0xFFB8BEC6);
            ic.setGravity(Gravity.CENTER);
            v.addView(ic, new LinearLayout.LayoutParams(dp(28), -2));
            TextView l = text(label, 20, 0xFFE6E8EB);
            l.setPadding(dp(14), 0, 0, 0);
            value = text("", 20, 0xFFFFFFFF);
            value.setGravity(Gravity.END);
            v.addView(l, new LinearLayout.LayoutParams(0, -2, 1));
            v.addView(value, new LinearLayout.LayoutParams(dp(170), -2));
            view = v;
        }
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN | WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);
        scene = new SceneView(this);
        root.addView(scene, new FrameLayout.LayoutParams(-1, -1));

        hud = text("", 22, 0xFF9AA0A8);
        hud.setAlpha(0);
        FrameLayout.LayoutParams hp = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.START);
        hp.setMargins(dp(48), dp(36), 0, 0);
        root.addView(hud, hp);

        panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(12), dp(12), dp(12), dp(12));
        panel.setBackground(round(0xEE16181C, 16));
        rows = new Row[]{
                new Row(Prefs.DAY_FROM, "☀", "Day from"),
                new Row(Prefs.NIGHT_FROM, "☾", "Night from"),
                new Row(Prefs.FORCE, "◐", "Mode"),
                new Row(Prefs.DAY_SCREEN, "▣", "Day screen"),
                new Row(Prefs.VOLUME, "♪", "Volume"),
                new Row(Prefs.SLEEP, "◷", "Night sleep timer"),
                new Row(Prefs.AUTOSTART, "↻", "Open when TV turns on"),
        };
        for (Row r : rows) panel.addView(r.view);
        TextView hint = text("◀ ▶  change        Back  close", 15, 0xFF7C828A);
        hint.setGravity(Gravity.CENTER);
        hint.setPadding(0, dp(10), 0, dp(2));
        panel.addView(hint);
        panel.setVisibility(View.GONE);
        root.addView(panel, new FrameLayout.LayoutParams(dp(560), -2, Gravity.CENTER));

        setContentView(root);
        WatchService.start(this, false);
    }

    @Override
    protected void onResume() {
        super.onResume();
        mode = null;
        quiet = false;
        tick.run();
        h.post(fader);
        showHud();
    }

    @Override
    protected void onPause() {
        h.removeCallbacksAndMessages(null);
        if (cur != null) cur.release();
        if (old != null) old.release();
        cur = old = null;
        super.onPause();
    }

    // ---- day/night switching ----

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            h.removeCallbacks(this);
            String m = Prefs.mode(MainActivity.this);
            if (!m.equals(mode)) switchTo(m);
            if (sleepAt > 0 && !quiet && System.currentTimeMillis() >= sleepAt) setQuiet(true);
            h.postDelayed(this, 15000);
        }
    };

    private void switchTo(String m) {
        mode = m;
        if (old != null) old.release();
        old = cur;
        oldFade = curFade;
        cur = makePlayer(m);
        curFade = 0;
        cur.setGain(0);
        cur.start();
        setQuiet(false);
        armSleep();
        applyScreen();
    }

    private Player makePlayer(String m) {
        File[] own = Player.Files.find(getExternalFilesDir(m));
        if (own.length > 0) return new Player.Files(own);
        return new Player.Synth(Prefs.DAY.equals(m) ? new Birds(Player.Synth.RATE) : new Ocean(Player.Synth.RATE));
    }

    private void armSleep() {
        int mins = Prefs.SLEEP_MIN[Prefs.get(this, Prefs.SLEEP)];
        sleepAt = Prefs.NIGHT.equals(mode) && mins > 0 ? System.currentTimeMillis() + mins * 60_000L : 0;
    }

    /** Quiet fades the sound out and lets the TV's own sleep setting turn it off. */
    private void setQuiet(boolean q) {
        quiet = q;
        if (q) getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        else getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    }

    private void applyScreen() {
        boolean night = Prefs.NIGHT.equals(mode);
        scene.setScene(!night && Prefs.get(this, Prefs.DAY_SCREEN) == 0);
        WindowManager.LayoutParams lp = getWindow().getAttributes();
        lp.screenBrightness = night ? 0.01f : WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE;
        getWindow().setAttributes(lp);
    }

    private final Runnable fader = new Runnable() {
        @Override public void run() {
            float step = 50f / FADE_MS;
            float vol = Prefs.get(MainActivity.this, Prefs.VOLUME) / 100f;
            float target = quiet ? 0 : 1;
            curFade += Math.max(-step, Math.min(step, target - curFade));
            if (cur != null) cur.setGain(curFade * curFade * vol);
            if (old != null) {
                oldFade -= step;
                if (oldFade <= 0) { old.release(); old = null; }
                else old.setGain(oldFade * oldFade * vol);
            }
            h.postDelayed(this, 50);
        }
    };

    // ---- remote control ----

    @Override
    public boolean onKeyDown(int code, KeyEvent e) {
        boolean open = panel.getVisibility() == View.VISIBLE;
        switch (code) {
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
                if (open) change(1); else showPanel(true);
                return true;
            case KeyEvent.KEYCODE_MENU:
                showPanel(!open);
                return true;
            case KeyEvent.KEYCODE_DPAD_UP:
            case KeyEvent.KEYCODE_DPAD_DOWN:
                if (open) {
                    sel = (sel + (code == KeyEvent.KEYCODE_DPAD_UP ? rows.length - 1 : 1)) % rows.length;
                    renderRows();
                } else showHud();
                return true;
            case KeyEvent.KEYCODE_DPAD_LEFT:
            case KeyEvent.KEYCODE_DPAD_RIGHT:
                if (open) change(code == KeyEvent.KEYCODE_DPAD_LEFT ? -1 : 1); else showHud();
                return true;
            case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE:
                setQuiet(!quiet);
                if (!quiet) armSleep();
                showHud();
                return true;
        }
        return super.onKeyDown(code, e);
    }

    @Override
    public void onBackPressed() {
        if (panel.getVisibility() == View.VISIBLE) showPanel(false);
        else super.onBackPressed();
    }

    private void showPanel(boolean show) {
        panel.setVisibility(show ? View.VISIBLE : View.GONE);
        if (show) {
            hud.animate().cancel();
            hud.setAlpha(0);
            renderRows();
        }
    }

    private void change(int dir) {
        String k = rows[sel].key;
        int v = Prefs.get(this, k);
        switch (k) {
            case Prefs.DAY_FROM:
            case Prefs.NIGHT_FROM: v = (v + dir * 15 + 1440) % 1440; break;
            case Prefs.FORCE: v = (v + dir + 3) % 3; break;
            case Prefs.VOLUME: v = Math.max(0, Math.min(100, v + dir * 10)); break;
            case Prefs.SLEEP: v = (v + dir + Prefs.SLEEP_MIN.length) % Prefs.SLEEP_MIN.length; break;
            default: v = 1 - v;  // toggles
        }
        Prefs.put(this, k, v);
        if (k.equals(Prefs.SLEEP)) armSleep();
        renderRows();
        tick.run();
        applyScreen();
    }

    private void renderRows() {
        for (int i = 0; i < rows.length; i++) {
            Row r = rows[i];
            String v = format(r.key, Prefs.get(this, r.key));
            r.value.setText(i == sel ? "‹  " + v + "  ›" : v);
            r.view.setBackground(i == sel ? round(0x33FFFFFF, 10) : null);
        }
    }

    private String format(String k, int v) {
        switch (k) {
            case Prefs.DAY_FROM:
            case Prefs.NIGHT_FROM: return clock(v / 60, v % 60);
            case Prefs.FORCE: return new String[]{"Auto", "Day", "Night"}[v];
            case Prefs.DAY_SCREEN: return v == 0 ? "Sky" : "Black";
            case Prefs.VOLUME: return v + "%";
            case Prefs.SLEEP: {
                int m = Prefs.SLEEP_MIN[v];
                return m == 0 ? "Off" : m < 60 ? m + " min" : (m / 60) + " h";
            }
            default: return v == 1 ? "On" : "Off";
        }
    }

    private void showHud() {
        if (panel.getVisibility() == View.VISIBLE) return;
        Calendar c = Calendar.getInstance();
        String icon = (Prefs.NIGHT.equals(mode) ? "☾" : "☀") + "\uFE0E";
        String state = quiet ? "   ❚❚" : "";
        hud.setText(icon + "   " + clock(c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE)) + state);
        hud.animate().cancel();
        hud.setAlpha(1);
        hud.animate().alpha(0).setStartDelay(4000).setDuration(1200).start();
    }

    // ---- helpers ----

    private String clock(int hh, int mm) {
        if (DateFormat.is24HourFormat(this)) return String.format("%02d:%02d", hh, mm);
        int h12 = hh % 12 == 0 ? 12 : hh % 12;
        return String.format("%d:%02d %s", h12, mm, hh < 12 ? "AM" : "PM");
    }

    private TextView text(String s, int sp, int color) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        return t;
    }

    private GradientDrawable round(int color, int radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(radiusDp));
        return g;
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
