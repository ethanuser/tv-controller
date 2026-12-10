package com.tvcontroller.ambient;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.Calendar;

/** Settings, all stored as ints. */
final class Prefs {
    static final String DAY = "day", NIGHT = "night";

    static final String DAY_FROM = "dayFrom";       // minutes after midnight
    static final String NIGHT_FROM = "nightFrom";
    static final String FORCE = "force";            // 0 auto, 1 day, 2 night
    static final String DAY_SCREEN = "dayScreen";   // 0 scene, 1 black
    static final String VOLUME = "volume";          // 0..100
    static final String SLEEP = "sleep";            // index into SLEEP_MIN
    static final String AUTOSTART = "autostart";    // 1 on, 0 off

    static final int[] SLEEP_MIN = {0, 30, 60, 120, 240, 480};

    private Prefs() { }

    private static SharedPreferences sp(Context c) {
        return c.getSharedPreferences("ambient", Context.MODE_PRIVATE);
    }

    static int get(Context c, String key) {
        int def;
        switch (key) {
            case DAY_FROM: def = 7 * 60; break;
            case NIGHT_FROM: def = 20 * 60; break;
            case VOLUME: def = 80; break;
            case AUTOSTART: def = 1; break;
            default: def = 0;
        }
        return sp(c).getInt(key, def);
    }

    static void put(Context c, String key, int v) {
        sp(c).edit().putInt(key, v).apply();
    }

    static String mode(Context c) {
        int force = get(c, FORCE);
        if (force == 1) return DAY;
        if (force == 2) return NIGHT;
        Calendar cal = Calendar.getInstance();
        int m = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE);
        int d = get(c, DAY_FROM), n = get(c, NIGHT_FROM);
        boolean day = d < n ? (m >= d && m < n) : (m >= d || m < n);
        return day ? DAY : NIGHT;
    }
}
