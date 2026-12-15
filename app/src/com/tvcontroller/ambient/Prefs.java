package com.tvcontroller.ambient;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.Calendar;

/** Settings. Times and toggles are ints; video and sound choices are strings. */
final class Prefs {
    static final String DAY = "day", NIGHT = "night";

    static final String DAY_FROM = "dayFrom";       // minutes after midnight
    static final String NIGHT_FROM = "nightFrom";
    static final String FORCE = "force";            // 0 auto, 1 day, 2 night
    static final String VOLUME = "volume";          // 0..100
    static final String SLEEP = "sleep";            // index into SLEEP_MIN
    static final String AUTOSTART = "autostart";    // 1 on, 0 off
    static final String DAY_BRIGHT = "dayBright";   // 5..100 percent
    static final String NIGHT_BRIGHT = "nightBright";
    static final String SEASON = "season";          // index into SEASONS; 0 follows the calendar

    /** Season settings. Clips tagged with a season in their name, like "Snowy creek [winter]", play only then. */
    static final String[] SEASONS = {"auto", "spring", "summer", "autumn", "winter", "all"};

    /** Choice keys, e.g. "day.video". Values: ROTATE, DAILY, OFF, or a file name. */
    static final String ROTATE = "rotate", DAILY = "daily", OFF = "off";
    /** Sound only: use the video's own sound when it has one, otherwise the recordings. */
    static final String MATCH = "match";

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
            case VOLUME: def = 100; break;
            case DAY_BRIGHT: def = 100; break;
            case NIGHT_BRIGHT: def = 40; break;
            case AUTOSTART: def = 1; break;
            default: def = 0;
        }
        return sp(c).getInt(key, def);
    }

    static void put(Context c, String key, int v) {
        sp(c).edit().putInt(key, v).apply();
    }

    static String choice(Context c, String mode, String kind) {
        return sp(c).getString(mode + "." + kind, "sound".equals(kind) ? MATCH : ROTATE);
    }

    static void setChoice(Context c, String mode, String kind, String v) {
        sp(c).edit().putString(mode + "." + kind, v).apply();
    }

    /** The season to play: "spring", "summer", "autumn" or "winter", or null to play every clip. */
    static String season(Context c) {
        int s = get(c, SEASON);
        if (s == SEASONS.length - 1) return null;
        if (s > 0) return SEASONS[s];
        int month = Calendar.getInstance().get(Calendar.MONTH);   // 0 = January
        return SEASONS[1 + ((month + 10) % 12) / 3];               // Mar-May spring ... Dec-Feb winter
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
