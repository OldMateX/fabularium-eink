package com.luxlunae.fabularium;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.preference.PreferenceManager;

/**
 * Settings under "User Input" (swipe, volume keys) and the Play list-view switch under
 * "App Appearance". (Was: all under "Game Behaviour".)
 * Defaults here MUST match android:defaultValue in res/xml/preferences.xml.
 */
public final class GamePrefs {

    /** Key kept from the old "Gesture shortcuts" switch so the saved on/off value survives the rename. */
    public static final String KEY_SWIPE_TRAVEL = "pref_gestures_enabled";
    public static final String KEY_VOLUME_PAGING = "pref_volume_paging";   // "Volume key pagination" (was "Volume Key Scrolling"; key kept so the saved value survives)
    /** ← NEW: Play tab as a one-game-per-row list (cover left, full title right) instead of the grid. */
    public static final String KEY_LIST_VIEW = "pref_list_view";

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

    /** ← NEW: Play tab shows one game per row, cover on the left and the whole title beside it. Off = the grid. */
    public static boolean isListView(Context c) {
        return prefs(c).getBoolean(KEY_LIST_VIEW, false);
    }

    private static SharedPreferences prefs(Context c) {
        return PreferenceManager.getDefaultSharedPreferences(c);
    }
}
