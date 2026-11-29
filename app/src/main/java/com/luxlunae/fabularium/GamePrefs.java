package com.luxlunae.fabularium;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.preference.PreferenceManager;

/**
 * Settings under "Game Behaviour" that change how input works (not how things look).
 * Defaults here MUST match android:defaultValue in res/xml/preferences.xml.
 */
public final class GamePrefs {

    /** Key kept from the old "Gesture shortcuts" switch so the saved on/off value survives the rename. */
    public static final String KEY_SWIPE_TRAVEL = "pref_gestures_enabled";
    public static final String KEY_VOLUME_PAGING = "pref_volume_paging";

    private GamePrefs() {
    }

    /** Swipe on the game text to send n / ne / e / se / s / sw / w / nw. */
    public static boolean isSwipeTravel(Context c) {
        return prefs(c).getBoolean(KEY_SWIPE_TRAVEL, true);
    }

    /** Volume down / up pages down / up through whatever is on screen. */
    public static boolean isVolumePaging(Context c) {
        return prefs(c).getBoolean(KEY_VOLUME_PAGING, true);
    }

    private static SharedPreferences prefs(Context c) {
        return PreferenceManager.getDefaultSharedPreferences(c);
    }
}
