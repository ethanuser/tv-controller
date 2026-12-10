package com.tvcontroller.ambient;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.text.format.DateFormat;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.SurfaceView;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.Calendar;
import java.util.List;

/**
 * Full-screen ambient player. Picks day or night from the clock and plays that mode's
 * videos and recordings. Remote: OK or Menu opens settings, rewind and fast-forward skip,
 * play/pause pauses, Back leaves.
 */
public class MainActivity extends Activity {
    private static final long FADE_MS = 3000;

    private final Handler h = new Handler(Looper.getMainLooper());
    private VideoDeck video;
    private View dim;        // black layer whose opacity sets the brightness
    private AudioDeck sound;
    private TextView hud;
    private LinearLayout panel;
    private Row[] rows;
    private int sel;

    private String mode;
    private float fade, fadeTarget = 1;   // master sound fade 0..1
    private float layer = 1;              // recordings vs the clip's own sound, 1 = recordings
    private long sleepAt;
    private boolean quiet;   // paused, or the sleep timer has fired

    /** One settings line: an icon, a label and a value changed with left and right. */
    private final class Row {
        final String key, mode, kind;   // mode and kind are set for video/sound choice rows
        final View view;
        final TextView value;

        Row(String icon, String label, String key, String mode, String kind) {
            this.key = key;
            this.mode = mode;
            this.kind = kind;
            LinearLayout v = new LinearLayout(MainActivity.this);
            v.setGravity(Gravity.CENTER_VERTICAL);
            v.setPadding(dp(14), dp(6), dp(14), dp(6));
            TextView ic = text(icon + "︎", 18, 0xFFB8BEC6);
            ic.setGravity(Gravity.CENTER);
            v.addView(ic, new LinearLayout.LayoutParams(dp(26), -2));
            TextView l = text(label, 18, 0xFFE6E8EB);
            l.setPadding(dp(12), 0, 0, 0);
            v.addView(l, new LinearLayout.LayoutParams(0, -2, 1));
            value = text("", 18, 0xFFFFFFFF);
            value.setGravity(Gravity.END);
            value.setSingleLine(true);
            value.setEllipsize(TextUtils.TruncateAt.END);
            v.addView(value, new LinearLayout.LayoutParams(dp(250), -2));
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
        SurfaceView surface = new SurfaceView(this);
        root.addView(surface, new FrameLayout.LayoutParams(-1, -1));
        View veil = new View(this);
        veil.setBackgroundColor(Color.BLACK);
        root.addView(veil, new FrameLayout.LayoutParams(-1, -1));
        video = new VideoDeck(h, surface, veil);
        sound = new AudioDeck(h);
        dim = new View(this);
        dim.setBackgroundColor(Color.BLACK);
        dim.setAlpha(0);
        root.addView(dim, new FrameLayout.LayoutParams(-1, -1));

        hud = text("", 20, 0xFFD0D4DA);
        hud.setShadowLayer(dp(6), 0, 0, 0xCC000000);
        hud.setLineSpacing(dp(4), 1);
        hud.setAlpha(0);
        FrameLayout.LayoutParams hp = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.START);
        hp.setMargins(dp(48), dp(36), 0, 0);
        root.addView(hud, hp);

        panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(10), dp(10), dp(10), dp(10));
        panel.setBackground(round(0xEE16181C, 16));
        String D = Prefs.DAY, N = Prefs.NIGHT, V = Library.VIDEO, S = Library.SOUND;
        rows = new Row[]{
                new Row("☀", "Day starts", Prefs.DAY_FROM, null, null),
                new Row("☀", "Day video", null, D, V),
                new Row("☀", "Day sound", null, D, S),
                new Row("☀", "Day brightness", Prefs.DAY_BRIGHT, null, null),
                new Row("☾", "Night starts", Prefs.NIGHT_FROM, null, null),
                new Row("☾", "Night video", null, N, V),
                new Row("☾", "Night sound", null, N, S),
                new Row("☾", "Night brightness", Prefs.NIGHT_BRIGHT, null, null),
                new Row("◐", "Mode", Prefs.FORCE, null, null),
                new Row("♪", "Volume", Prefs.VOLUME, null, null),
                new Row("◷", "Sleep timer at night", Prefs.SLEEP, null, null),
                new Row("↻", "Open when TV turns on", Prefs.AUTOSTART, null, null),
        };
        for (Row r : rows) panel.addView(r.view);
        TextView hint = text("◀ ▶  change          ↩  close", 14, 0xFF7C828A);
        hint.setGravity(Gravity.CENTER);
        hint.setPadding(0, dp(8), 0, dp(2));
        panel.addView(hint);
        panel.setVisibility(View.GONE);
        root.addView(panel, new FrameLayout.LayoutParams(dp(600), -2, Gravity.CENTER));

        setContentView(root);
        WatchService.start(this, false);
    }

    @Override
    protected void onResume() {
        super.onResume();
        mode = null;
        quiet = false;
        fade = 0;
        tick.run();
        h.post(fader);
        showHud(false);
    }

    @Override
    protected void onPause() {
        h.removeCallbacksAndMessages(null);
        video.stop();
        sound.stop();
        super.onPause();
    }

    // ---- day/night ----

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
        boolean first = mode == null;
        mode = m;
        if (first) load();
        else {
            // Fade the old mode's sound out first, then bring in the new mode.
            fadeTarget = 0;
            h.postDelayed(this::load, FADE_MS);
        }
        armSleep();
    }

    private void load() {
        video.play(Library.order(this, mode, Library.VIDEO));
        sound.play(Library.order(this, mode, Library.SOUND));
        setQuiet(false);
        applyBrightness();
    }

    private void reload(String m, String kind) {
        if (!m.equals(mode)) return;
        if (Library.VIDEO.equals(kind)) video.play(Library.order(this, mode, kind));
        else sound.play(Library.order(this, mode, kind));
        applyBrightness();
    }

    private void armSleep() {
        int mins = Prefs.SLEEP_MIN[Prefs.get(this, Prefs.SLEEP)];
        sleepAt = Prefs.NIGHT.equals(mode) && mins > 0 ? System.currentTimeMillis() + mins * 60_000L : 0;
    }

    /** Quiet fades sound and picture out and lets the TV's own sleep setting turn it off. */
    private void setQuiet(boolean q) {
        quiet = q;
        fadeTarget = q ? 0 : 1;
        video.setPaused(q);
        if (q) getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        else getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    }

    /**
     * Brightness for the current mode. The picture is darkened with a black layer, which always
     * works, and the backlight is asked to dim too, which takes effect only if the TV allows it.
     */
    private void applyBrightness() {
        boolean night = Prefs.NIGHT.equals(mode);
        float pct = Prefs.get(this, night ? Prefs.NIGHT_BRIGHT : Prefs.DAY_BRIGHT) / 100f;
        dim.animate().cancel();
        dim.animate().alpha(1 - pct).setDuration(1500).start();
        WindowManager.LayoutParams lp = getWindow().getAttributes();
        boolean black = night && !video.hasVideo();
        lp.screenBrightness = black ? 0.01f
                : pct >= 1 ? WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE : Math.max(0.05f, pct);
        getWindow().setAttributes(lp);
    }

    private final Runnable fader = new Runnable() {
        @Override public void run() {
            float step = 100f / FADE_MS;
            fade += Math.max(-step, Math.min(step, fadeTarget - fade));
            float vol = fade * Prefs.get(MainActivity.this, Prefs.VOLUME) / 100f;
            // With "Match video", a clip that has its own sound plays it and the recordings fade out.
            boolean own = mode != null && Prefs.MATCH.equals(Prefs.choice(MainActivity.this, mode, Library.SOUND))
                    && video.clipHasSound();
            layer += Math.max(-step, Math.min(step, (own ? 0 : 1) - layer));
            sound.setGain(vol * layer);
            video.setSoundGain(vol * (1 - layer));
            h.postDelayed(this, 100);
        }
    };

    // ---- remote ----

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
                } else showHud(true);
                return true;
            case KeyEvent.KEYCODE_DPAD_LEFT:
            case KeyEvent.KEYCODE_DPAD_RIGHT:
                if (open) change(code == KeyEvent.KEYCODE_DPAD_LEFT ? -1 : 1); else showHud(true);
                return true;
            case KeyEvent.KEYCODE_MEDIA_FAST_FORWARD:
            case KeyEvent.KEYCODE_MEDIA_NEXT:
            case KeyEvent.KEYCODE_MEDIA_REWIND:
            case KeyEvent.KEYCODE_MEDIA_PREVIOUS: {
                int dir = code == KeyEvent.KEYCODE_MEDIA_REWIND || code == KeyEvent.KEYCODE_MEDIA_PREVIOUS ? -1 : 1;
                video.skip(dir);
                sound.skip(dir);
                if (quiet) { setQuiet(false); armSleep(); }
                showHud(true);
                return true;
            }
            case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE:
            case KeyEvent.KEYCODE_MEDIA_PLAY:
            case KeyEvent.KEYCODE_MEDIA_PAUSE:
                setQuiet(!quiet);
                if (!quiet) armSleep();
                showHud(false);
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
        Row r = rows[sel];
        if (r.kind != null) {
            List<String> opts = Library.choices(this, r.mode, r.kind);
            int i = opts.indexOf(Prefs.choice(this, r.mode, r.kind));
            String next = opts.get(((i < 0 ? 0 : i) + dir + opts.size()) % opts.size());
            Prefs.setChoice(this, r.mode, r.kind, next);
            reload(r.mode, r.kind);
        } else {
            int v = Prefs.get(this, r.key);
            switch (r.key) {
                case Prefs.DAY_FROM:
                case Prefs.NIGHT_FROM: v = (v + dir * 15 + 1440) % 1440; break;
                case Prefs.FORCE: v = (v + dir + 3) % 3; break;
                case Prefs.VOLUME: v = Math.max(0, Math.min(100, v + dir * 5)); break;
                case Prefs.DAY_BRIGHT:
                case Prefs.NIGHT_BRIGHT: v = Math.max(5, Math.min(100, v + dir * 5)); break;
                case Prefs.SLEEP: v = (v + dir + Prefs.SLEEP_MIN.length) % Prefs.SLEEP_MIN.length; break;
                default: v = 1 - v;
            }
            Prefs.put(this, r.key, v);
            if (r.key.equals(Prefs.SLEEP)) armSleep();
            tick.run();
            applyBrightness();
        }
        renderRows();
    }

    private void renderRows() {
        for (int i = 0; i < rows.length; i++) {
            Row r = rows[i];
            String v = r.kind != null ? choiceLabel(r) : format(r.key, Prefs.get(this, r.key));
            r.value.setText(i == sel ? "‹  " + v + "  ›" : v);
            r.view.setBackground(i == sel ? round(0x33FFFFFF, 10) : null);
        }
    }

    private String choiceLabel(Row r) {
        if (Library.list(this, r.mode, r.kind).isEmpty()) return "None on TV";
        return Library.label(Prefs.choice(this, r.mode, r.kind));
    }

    private String format(String k, int v) {
        switch (k) {
            case Prefs.DAY_FROM:
            case Prefs.NIGHT_FROM: return clock(v / 60, v % 60);
            case Prefs.FORCE: return new String[]{"Auto", "Day", "Night"}[v];
            case Prefs.VOLUME:
            case Prefs.DAY_BRIGHT:
            case Prefs.NIGHT_BRIGHT: return v + "%";
            case Prefs.SLEEP: {
                int m = Prefs.SLEEP_MIN[v];
                return m == 0 ? "Off" : m < 60 ? m + " min" : (m / 60) + " h";
            }
            default: return v == 1 ? "On" : "Off";
        }
    }

    /** Top-left overlay: mode and clock, plus what's playing when asked. */
    private void showHud(boolean names) {
        if (panel.getVisibility() == View.VISIBLE) return;
        Calendar c = Calendar.getInstance();
        StringBuilder s = new StringBuilder();
        s.append(Prefs.NIGHT.equals(mode) ? "☾" : "☀").append("︎   ")
                .append(clock(c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE)));
        if (quiet) s.append("     ❚❚");
        if (names) {
            if (video.current() != null) s.append("\n▣︎   ").append(video.current());
            if (sound.current() != null) s.append("\n♪︎   ").append(sound.current());
        }
        hud.setText(s);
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
