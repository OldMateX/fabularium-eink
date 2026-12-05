package com.luxlunae.fabularium;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.view.Window;
import android.view.WindowManager;

import androidx.preference.PreferenceManager;

/**
 * Single source of truth for the "Dark mode" and "E-ink mode" settings.
 * Every activity reads them from here so the defaults can't drift apart.
 */
public final class ThemePrefs {

    public static final String KEY_DARK = "pref_dark_mode";
    public static final String KEY_EINK = "pref_eink_mode";
    public static final String KEY_HIDE_STATUS_BAR = "pref_hide_status_bar";

    private ThemePrefs() {
    }

    public static boolean isDark(Context c) {
        return prefs(c).getBoolean(KEY_DARK, false);
    }

    public static boolean isEInk(Context c) {
        return prefs(c).getBoolean(KEY_EINK, false);
    }

    public static boolean hideStatusBar(Context c) {
        return prefs(c).getBoolean(KEY_HIDE_STATUS_BAR, false);
    }

    /** Hides the system status bar on this window if the setting is on. Never shows it. */
    public static void applyStatusBar(Context c, Window window) {
        if (hideStatusBar(c)) {
            window.addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
        }
    }

    /** Changes whenever either setting changes. Activities compare it in onResume(). */
    public static String stamp(Context c) {
        return isDark(c) + "|" + isEInk(c);
    }

    /**
     * For activities that are NOT AppCompatActivity: AppCompatDelegate.setDefaultNightMode()
     * never reaches them, so they pass this to applyOverrideConfiguration() in attachBaseContext().
     * Only the night bits are set, so orientation, screen size, font size etc. still follow the system.
     */
    public static Configuration nightOverride(Context c) {
        Configuration cfg = new Configuration();
        cfg.fontScale = 0f;   // 0 = "not set"; new Configuration() defaults to 1.0, which would override the user's font size
        cfg.uiMode = isDark(c) ? Configuration.UI_MODE_NIGHT_YES : Configuration.UI_MODE_NIGHT_NO;
        return cfg;
    }

    private static SharedPreferences prefs(Context c) {
        return PreferenceManager.getDefaultSharedPreferences(c);
    }
}
