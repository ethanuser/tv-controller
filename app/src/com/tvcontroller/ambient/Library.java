package com.tvcontroller.ambient;

import android.content.Context;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/**
 * The media on the TV, in the app's own storage:
 *   files/day/video, files/day/sound, files/night/video, files/night/sound
 * Files are shown by name, so "Forest creek.mp4" appears as "Forest creek".
 */
final class Library {
    static final String VIDEO = "video", SOUND = "sound";

    private Library() { }

    /** The files for the current season: untagged ones plus those tagged with the season. */
    static List<File> list(Context c, String mode, String kind) {
        List<File> all = listAll(c, mode, kind), out = new ArrayList<>();
        String season = Prefs.season(c);
        for (File f : all) if (inSeason(f.getName(), season)) out.add(f);
        return out.isEmpty() ? all : out;
    }

    /** Untagged names play all year; "Snowy creek [winter].mp4" plays only in winter. */
    static boolean inSeason(String fileName, String season) {
        int a = fileName.lastIndexOf('['), b = fileName.lastIndexOf(']');
        if (season == null || a < 0 || b < a) return true;
        for (String t : fileName.substring(a + 1, b).toLowerCase().split("[ ,]+"))
            if (t.equals(season) || (t.equals("fall") && season.equals("autumn"))) return true;
        return false;
    }

    static List<File> listAll(Context c, String mode, String kind) {
        File dir = new File(c.getExternalFilesDir(mode), kind);
        File[] f = dir.listFiles((d, n) -> !n.startsWith(".") &&
                n.toLowerCase().matches(".*\\.(mp4|mkv|webm|mov|m4a|mp3|aac|ogg|opus|wav|flac)$"));
        List<File> out = new ArrayList<>(f == null ? Collections.emptyList() : Arrays.asList(f));
        Collections.sort(out);
        return out;
    }

    static String name(File f) {
        String n = f.getName();
        int dot = n.lastIndexOf('.');
        if (dot > 0) n = n.substring(0, dot);
        return n.replaceAll("\\s*\\[[^\\]]*\\]$", "");
    }

    /**
     * The play order for a choice. ROTATE plays everything in a shuffled order. DAILY plays one item
     * per day, going through all of them in a shuffled order before any repeats. A file name plays
     * just that file. OFF, or an empty folder, gives an empty list.
     */
    static List<File> order(Context c, String mode, String kind) {
        List<File> all = list(c, mode, kind);
        String choice = Prefs.choice(c, mode, kind);
        if (all.isEmpty() || Prefs.OFF.equals(choice)) return Collections.emptyList();
        if (Prefs.ROTATE.equals(choice) || Prefs.MATCH.equals(choice)) {
            List<File> s = new ArrayList<>(all);
            Collections.shuffle(s);
            return s;
        }
        if (Prefs.DAILY.equals(choice)) {
            long day = localDay();
            int n = all.size();
            List<File> s = new ArrayList<>(all);
            Collections.shuffle(s, new Random(day / n * 31 + kind.hashCode() + mode.hashCode()));
            return Collections.singletonList(s.get((int) (day % n)));
        }
        // A clip picked by name plays even out of season.
        for (File f : listAll(c, mode, kind)) if (f.getName().equals(choice)) return Collections.singletonList(f);
        return all.isEmpty() ? all : Collections.singletonList(all.get(0));
    }

    /** Days since 1970 in local time, so "today" changes at local midnight. */
    static long localDay() {
        Calendar cal = Calendar.getInstance();
        long ms = cal.getTimeInMillis() + cal.get(Calendar.ZONE_OFFSET) + cal.get(Calendar.DST_OFFSET);
        return ms / 86_400_000L;
    }

    /** The choices to cycle through in settings: Rotate, New each day, each file, Off. */
    static List<String> choices(Context c, String mode, String kind) {
        List<String> out = new ArrayList<>();
        List<File> all = list(c, mode, kind);
        if (SOUND.equals(kind)) out.add(Prefs.MATCH);
        if (all.size() > 1) {
            out.add(Prefs.ROTATE);
            out.add(Prefs.DAILY);
        }
        for (File f : all) out.add(f.getName());
        out.add(Prefs.OFF);
        return out;
    }

    static String label(String choice) {
        switch (choice) {
            case Prefs.ROTATE: return "Rotate";
            case Prefs.DAILY: return "New each day";
            case Prefs.OFF: return "Off";
            case Prefs.MATCH: return "Match video";
            default: return name(new File(choice));
        }
    }
}
