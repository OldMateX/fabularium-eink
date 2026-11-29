package com.luxlunae.fabularium;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;
import androidx.preference.PreferenceManager;

import com.luxlunae.glk.GLKConstants;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.IOException;
import java.util.Locale;

/**
 * Size of the (square) cover images in the Play and Create grids.
 *
 * Which size:  Settings → Game Behaviour → Cover size (small / medium / large).
 * What each size means: cover-size.ini in the Fabularium folder (copied from
 * assets/cover-size.ini on first run). Built-in 30 / 60 / 120 dp are used if
 * the file or a line in it is missing or unreadable.
 */
public final class CoverSize {

    /** Preference key; values are "small", "medium" or "large" (see res/values/arrays.xml). */
    public static final String KEY = "pref_cover_size";
    /** File name, both in assets/ and in the Fabularium folder. */
    public static final String INI_NAME = "cover-size.ini";

    // Built-in sizes in dp. "large" is what the grids always used before.
    private static final int DEF_SMALL = 30;
    private static final int DEF_MEDIUM = 60;
    private static final int DEF_LARGE = 120;

    // Clamp user values so a typo can't produce invisible or screen-filling covers.
    private static final int MIN_DP = 16;
    private static final int MAX_DP = 600;

    private CoverSize() {
    }

    /** Current cover side length in dp. */
    public static int dp(@NonNull Context c) {
        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(c);
        String choice = prefs.getString(KEY, "large");   // default must match res/xml/preferences.xml
        int[] sizes = readIni(c);
        switch (choice) {
            case "small":
                return sizes[0];
            case "medium":
                return sizes[1];
            default:
                return sizes[2];
        }
    }

    /** Current cover side length in real screen pixels. */
    public static int px(@NonNull Context c) {
        return Math.round(dp(c) * c.getResources().getDisplayMetrics().density);
    }

    /** Changes whenever the effective size changes (setting OR ini edit); MainActivity compares it in onResume(). */
    @NonNull
    public static String stamp(@NonNull Context c) {
        return String.valueOf(dp(c));
    }

    /**
     * Reads small / medium / large from cover-size.ini.
     * Format: "key = number" per line; ';' or '#' starts a comment.
     *
     * @return {small, medium, large} in dp, each falling back to its built-in value
     */
    @NonNull
    private static int[] readIni(@NonNull Context c) {
        int[] sizes = {DEF_SMALL, DEF_MEDIUM, DEF_LARGE};
        File ini;
        try {
            ini = new File(GLKConstants.getDir(c, null), INI_NAME);
        } catch (IOException | SecurityException e) {
            return sizes;   // Fabularium folder not available: use built-ins
        }
        if (!ini.isFile()) {
            return sizes;   // not copied yet (first run) or deleted by the user
        }
        try (BufferedReader r = new BufferedReader(new FileReader(ini))) {
            String line;
            while ((line = r.readLine()) != null) {
                // Strip comments, then split "key = value"
                int cut = indexOfComment(line);
                if (cut >= 0) {
                    line = line.substring(0, cut);
                }
                int eq = line.indexOf('=');
                if (eq < 0) {
                    continue;
                }
                String key = line.substring(0, eq).trim().toLowerCase(Locale.ROOT);
                int value;
                try {
                    value = Integer.parseInt(line.substring(eq + 1).trim());
                } catch (NumberFormatException e) {
                    continue;   // keep the built-in value for this size
                }
                value = Math.max(MIN_DP, Math.min(MAX_DP, value));
                if (key.equals("small")) {
                    sizes[0] = value;
                } else if (key.equals("medium")) {
                    sizes[1] = value;
                } else if (key.equals("large")) {
                    sizes[2] = value;
                }
            }
        } catch (IOException | SecurityException e) {
            FabLogger.warn("CoverSize: couldn't read " + ini.getAbsolutePath() + ", using built-in sizes.");
        }
        return sizes;
    }

    /** Position of the first ';' or '#', or -1. */
    private static int indexOfComment(@NonNull String line) {
        int a = line.indexOf(';');
        int b = line.indexOf('#');
        if (a < 0) {
            return b;
        }
        if (b < 0) {
            return a;
        }
        return Math.min(a, b);
    }
}
