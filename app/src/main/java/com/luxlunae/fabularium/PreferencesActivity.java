/*
 * Copyright (C) 2018 Tim Cadogan-Cowper.
 *
 * This file is part of Fabularium.
 *
 * Fabularium is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with Fabularium; if not, write to the Free Software
 * Foundation, Inc., 51 Franklin Street, Fifth Floor, Boston, MA  02110-1301, USA.
 */
package com.luxlunae.fabularium;

import androidx.annotation.NonNull;   // ← NEW (font list helpers)
import androidx.annotation.Nullable;
import android.annotation.SuppressLint;
import android.app.Activity;
import androidx.appcompat.app.AppCompatDelegate;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.os.Parcel;
import android.os.Parcelable;
import android.preference.CheckBoxPreference;
import android.preference.ListPreference;
import android.preference.Preference;
import android.preference.PreferenceCategory;
import android.preference.PreferenceFragment;
import android.preference.PreferenceGroup;
import android.preference.PreferenceManager;
import android.preference.PreferenceScreen;
import android.preference.SwitchPreference;
import android.util.TypedValue;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import java.util.Map;

public class PreferencesActivity extends Activity {
    public static final String KEY_PREF_BYTE_ORDER = "pref_byteOrder";
    // ← was "pref_defaultCharset", which never matched the key in preferences.xml ("pref_defCharset"),
    //   so the Default Character Encoding setting was ignored and games always got UTF-8.
    public static final String KEY_PREF_DEFAULT_CHARSET = "pref_defCharset";
    public static final String KEY_PREF_CURSOR_WIDTH = "pref_cursorWidth";
    public static final String KEY_PREF_VSCROLLBAR_WIDTH = "pref_vscrollbarWidth";
    public static final String KEY_PREF_VSCROLLBAR_START_COLOR = "pref_vscrollbarStartColor";
    public static final String KEY_PREF_VSCROLLBAR_END_COLOR = "pref_vscrollbarEndColor";
    public static final String KEY_PREF_VSCROLLBAR_GRAD_ORIENT = "pref_vscrollbarGradOrient";
    public static final String KEY_PREF_HSCROLLBAR_HEIGHT = "pref_hscrollbarHeight";
    public static final String KEY_PREF_HSCROLLBAR_START_COLOR = "pref_hscrollbarStartColor";
    public static final String KEY_PREF_HSCROLLBAR_END_COLOR = "pref_hscrollbarEndColor";
    public static final String KEY_PREF_HSCROLLBAR_GRAD_ORIENT = "pref_hscrollbarGradOrient";
    public static final String KEY_PREF_BORDER_STYLE = "pref_borderStyle";
    public static final String KEY_PREF_BORDER_COLOR = "pref_borderColor";
    public static final String KEY_PREF_BORDER_HEIGHT = "pref_borderHeight";
    public static final String KEY_PREF_BORDER_WIDTH = "pref_borderWidth";
    public static final String KEY_PREF_SERVER_URL = "pref_serverURL";
    public static final String KEY_PREF_BUILTIN_KEYBOARD = "pref_useBuiltinKeyboard";
    public static final String KEY_PREF_HTML_ENABLE_JS = "pref_htmlEnableJavascript";
    public static final String KEY_PREF_HTML_ENABLE_DOM = "pref_htmlEnableDomStorageAPI";
    public static final String KEY_PREF_HTML_ENABLE_ZOOM = "pref_htmlEnableZoomControls";
    public static final String KEY_PREF_HTML_DISPLAY_ZOOM = "pref_htmlDisplayZoomControls";
    public static final String KEY_PREF_HTML_LOAD_OVEVIEW = "pref_htmlLoadWithOverview";
    public static final String KEY_PREF_HTML_USE_WIDE_VIEWPORT = "pref_htmlUseWideViewport";
    public static final String KEY_PREF_DEFAULT_FONT_SIZE_TEXT_BUF = "pref_defaultFontSizeBUF";
    public static final String KEY_PREF_DEFAULT_FONT_SIZE_TEXT_GRID = "pref_defaultFontSizeGRID";
    public static final String KEY_PREF_DEFAULT_AUTO_RESIZE_LARGE_IMAGES = "pref_autoResizeLargeImages";
    public static final String KEY_PREF_DEFAULT_LEADING_TEXT_BUF = "pref_defaultLeadingBUF";
    public static final String KEY_PREF_DEFAULT_LEADING_TEXT_GRID = "pref_defaultLeadingGRID";
    /** ← NEW: Typography → Letter spacing, in em ("0.05"). Story text only (text buffer windows). */
    public static final String KEY_PREF_LETTER_SPACING_TEXT_BUF = "pref_letterSpacingBUF";
    public static final String KEY_PREF_ENABLE_GRAPHICS = "pref_enableGraphics";
    public static final String KEY_PREF_ENABLE_SOUNDS = "pref_enableSounds";
    public static final String KEY_PREF_ENABLE_HYPERLINKS = "pref_enableHyperlinks";
    public static final String KEY_PREF_ENABLE_DATETIME = "pref_enableDateTime";
    public static final String KEY_PREF_ENABLE_TIMER = "pref_enableTimer";
    public static final String KEY_PREF_SHOW_RAW_HTML = "pref_showRawHTML";
    public static final String KEY_PREF_ENABLE_TTS = "pref_enableTTS";
    public static final String KEY_PREF_TTS_RATE = "pref_ttsRate";
    public static final String KEY_PREF_TTS_PITCH = "pref_ttsPitch";
    public static final String KEY_PREF_LOCALE = "pref_locale";
    public static final String KEY_PREF_DEFAULT_LMARGIN_WIN = "pref_defaultLMarginWIN";
    public static final String KEY_PREF_DEFAULT_RMARGIN_WIN = "pref_defaultRMarginWIN";
    public static final String KEY_PREF_DEFAULT_TMARGIN_WIN = "pref_defaultTMarginWIN";
    public static final String KEY_PREF_DEFAULT_BMARGIN_WIN = "pref_defaultBMarginWIN";
    public static final String KEY_PREF_WIN_BGCOLOR = "pref_winBGColor";
    public static final String KEY_PREF_DEFAULT_LMARGIN_BUF = "pref_defaultLMarginBUF";
    public static final String KEY_PREF_DEFAULT_RMARGIN_BUF = "pref_defaultRMarginBUF";
    public static final String KEY_PREF_DEFAULT_TMARGIN_BUF = "pref_defaultTMarginBUF";
    public static final String KEY_PREF_DEFAULT_BMARGIN_BUF = "pref_defaultBMarginBUF";
    public static final String KEY_PREF_DEFAULT_LMARGIN_GRID = "pref_defaultLMarginGRID";
    public static final String KEY_PREF_DEFAULT_RMARGIN_GRID = "pref_defaultRMarginGRID";
    public static final String KEY_PREF_DEFAULT_TMARGIN_GRID = "pref_defaultTMarginGRID";
    public static final String KEY_PREF_DEFAULT_BMARGIN_GRID = "pref_defaultBMarginGRID";
    public static final String KEY_PREF_SYNC_SCREEN_BACKGROUND = "pref_syncScreenBackground";
    public static final String KEY_PREF_TEXTBUF_WIDTH_MULTIPLIER = "pref_textBufWidthMultiplier";
    public static final String KEY_PREF_TEXTBUF_HEIGHT_MULTIPLIER = "pref_textBufHeightMultiplier";
    public static final String KEY_PREF_TEXTGRID_WIDTH_MULTIPLIER = "pref_textGridWidthMultiplier";
    public static final String KEY_PREF_TEXTGRID_HEIGHT_MULTIPLIER = "pref_textGridHeightMultiplier";
    public static final String KEY_PREF_GRAPHICS_WIDTH_MULTIPLIER = "pref_graphicsWidthMultiplier";
    public static final String KEY_PREF_GRAPHICS_HEIGHT_MULTIPLIER = "pref_graphicsHeightMultiplier";
    public static final String KEY_PREF_TEXT_FILE_EXTS = "pref_fileMgmtTextFileExts";
    public static final String KEY_PREF_COPY_GAME_FILE_ON_INSTALL = "pref_fileMgmtCopyGameFileOnInstall";
    public static final String KEY_PREF_APP_PATH = "pref_fileMgmtAppPath";
    public static final String KEY_PREF_GAME_PATH = "pref_fileMgmtGamePath";
    public static final String KEY_PREF_GAME_DATA_PATH = "pref_fileMgmtGameDataPath";
    public static final String KEY_PREF_PROJECTS_PATH = "pref_fileMgmtProjectsPath";
    public static final String KEY_PREF_LIB_PATH = "pref_fileMgmtLibPath";
    public static final String KEY_PREF_INCLUDE_PATH = "pref_fileMgmtIncludePath";
    public static final String KEY_PREF_FONTS_PATH = "pref_fileMgmtFontsPath";

    @Override
    public void finish() {
        super.finish();
        overridePendingTransition(0, 0);
    }   

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(newBase);
        // Plain Activity, so AppCompatDelegate.setDefaultNightMode() never reaches it.
        // Force day/night resources from the Dark mode setting (re-read on every recreate()).
        android.content.res.Configuration cfg = ThemePrefs.nightOverride(newBase);
        cfg.fontScale = GuiFont.fontScale(newBase);   // ← NEW: GUI text size (0 at 100% = keep the device's)
        applyOverrideConfiguration(cfg);              // ← was applyOverrideConfiguration(ThemePrefs.nightOverride(newBase))
    }

    // Volume Key Scrolling on the main settings list
    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        if (VolumePager.handle(getWindow().getDecorView(), event)) {
            return true;
        }
        return super.dispatchKeyEvent(event);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        boolean eink = ThemePrefs.isEInk(this);   // was a local read with default TRUE (everywhere else: false)
        setTheme(eink ? R.style.Theme_Fabularium_EInk : R.style.Theme_Fabularium);

        GuiFont.install(this);   // ← NEW: GUI font (if chosen) for Settings and its pop-ups. Before super.onCreate().
        super.onCreate(savedInstanceState);
        ThemePrefs.applyStatusBar(this, getWindow());

        TypedValue tv = new TypedValue();
        getTheme().resolveAttribute(android.R.attr.colorBackground, tv, true);
        if (tv.type >= TypedValue.TYPE_FIRST_COLOR_INT && tv.type <= TypedValue.TYPE_LAST_COLOR_INT) {
            getWindow().getDecorView().setBackgroundColor(tv.data);
        } else if (tv.resourceId != 0) {
            getWindow().getDecorView().setBackgroundResource(tv.resourceId);
        }

        getFragmentManager().beginTransaction()
                .replace(android.R.id.content, new SettingsFragment())
                .commit();
    }

    // ← NEW: GUI font for anything Settings builds in code rather than inflates
    @Override
    protected void onResume() {
        super.onResume();
        GuiFont.attach(this);
    }

    public static ParcelableSharedPrefs getReadOnlyPrefs(Context c) {
        return new ParcelableSharedPrefs(PreferenceManager.getDefaultSharedPreferences(c));
    }

    public static class ParcelableSharedPrefs implements Parcelable {
        public static final Creator<ParcelableSharedPrefs> CREATOR = new Creator<ParcelableSharedPrefs>() {
            @Override
            public ParcelableSharedPrefs createFromParcel(Parcel in) {
                return new ParcelableSharedPrefs(in);
            }

            @Override
            public ParcelableSharedPrefs[] newArray(int size) {
                return new ParcelableSharedPrefs[size];
            }
        };

        @Nullable
        private Bundle mPrefs;

        ParcelableSharedPrefs(SharedPreferences pref) {
            String key;
            Object val;
            try {
                Map<String, ?> prefs = pref.getAll();
                mPrefs = new Bundle();
                for (Map.Entry<String, ?> entry : prefs.entrySet()) {
                    key = entry.getKey();
                    val = entry.getValue();
                    if (val != null) {
                        if (val instanceof String) {
                            mPrefs.putString(key, (String) val);
                        } else if (val instanceof Integer) {
                            mPrefs.putInt(key, (int) val);
                        } else if (val instanceof Boolean) {
                            mPrefs.putBoolean(key, (boolean) val);
                        }
                    }
                }
            } catch (NullPointerException e) {
                mPrefs = null;
            }
        }

        @SuppressLint("ParcelClassLoader")
        ParcelableSharedPrefs(Parcel in) {
            mPrefs = in.readBundle();
        }

        public boolean getBoolean(String key, boolean defValue) {
            if (mPrefs == null) return defValue;
            if (mPrefs.containsKey(key)) return mPrefs.getBoolean(key);
            return defValue;
        }

        public String getString(String key, String defValue) {
            if (mPrefs == null) return defValue;
            if (mPrefs.containsKey(key)) return mPrefs.getString(key);
            return defValue;
        }

        @Override
        public int describeContents() { return 0; }

        @Override
        public void writeToParcel(Parcel out, int flags) {
            if (mPrefs != null) out.writeBundle(mPrefs);
        }
    }

    public static class SettingsFragment extends PreferenceFragment implements SharedPreferences.OnSharedPreferenceChangeListener {

        @Override
        public void onCreate(Bundle savedInstanceState) {
            super.onCreate(savedInstanceState);
            addPreferencesFromResource(R.xml.preferences);

            styleCategories(getPreferenceScreen());   // ← was a loop that only went two levels deep
            rememberWrittenSummaries(getPreferenceScreen());   // ← NEW: before any summary is overwritten

            findPreference("pref_dark_mode").setOnPreferenceChangeListener((pref, newValue) -> {
                AppCompatDelegate.setDefaultNightMode(
                    (Boolean) newValue ? AppCompatDelegate.MODE_NIGHT_YES : AppCompatDelegate.MODE_NIGHT_NO);
                getActivity().recreate();
                return true;
            });

            findPreference("pref_eink_mode").setOnPreferenceChangeListener((pref, newValue) -> {
                getActivity().recreate();
                return true;
            });

            // Hide status bar: change this screen and the open sub-screen straight away
            findPreference(ThemePrefs.KEY_HIDE_STATUS_BAR).setOnPreferenceChangeListener((pref, newValue) -> {
                int full = android.view.WindowManager.LayoutParams.FLAG_FULLSCREEN;
                int flags = (Boolean) newValue ? full : 0;
                getActivity().getWindow().setFlags(flags, full);
                for (android.app.Dialog d : openSubScreens(getPreferenceScreen(), new java.util.ArrayList<>())) {
                    d.getWindow().setFlags(flags, full);
                }
                return true;
            });

            // ← NEW: font drop-downs. Filled from FontLibrary each time Settings opens, so
            //   fonts copied into the Fonts folder show up without restarting the app.
            setUpFontList(FontLibrary.KEY_STORY, false, true);    // Typography → Story font: any full font
            setUpFontList(FontLibrary.KEY_MONO, true, true);      // Typography → Fixed-width font: fixed-width only
            GuiFont.migrate(getPreferenceManager().getSharedPreferences());   // ← NEW: old "Choose GUI font" switch → list value
            setUpFontList(FontLibrary.KEY_GUI, false, false);     // App Appearance → GUI font: "Device font" + any full font
            // Rebuild Settings with the new GUI font straight away (MainActivity follows via its stamp)
            Preference.OnPreferenceChangeListener rebuild = (pref, newValue) -> {
                if (pref instanceof ListPreference) {
                    ((ListPreference) pref).setValue((String) newValue);   // save first, then recreate reads it
                    updateFontSummary((ListPreference) pref, pref.getKey().equals(FontLibrary.KEY_GUI)
                            ? getString(R.string.gui_font_device) : getString(R.string.font_use_fab_ini));
                } else if (pref instanceof SliderPreference) {
                    ((SliderPreference) pref).setValue((String) newValue);   // ← NEW: letter spacing slider
                } else if (pref instanceof TextSizePreference) {
                    ((TextSizePreference) pref).setValue((String) newValue);   // ← NEW: ×1.2 dialog: save first, too
                } else if (pref instanceof android.preference.EditTextPreference) {
                    // ← NEW: GUI text size: save before recreate() reads it
                    ((android.preference.EditTextPreference) pref).setText((String) newValue);
                }
                getActivity().recreate();
                return true;
            };
            // ← removed: findPreference(KEY_GUI_ON)... The "Choose GUI font" switch is gone ("Device font" is in the list).
            // ← NEW: GUI text size. Rebuild Settings at the new size (MainActivity follows via its stamp).
            findPreference(FontLibrary.KEY_GUI_SIZE).setOnPreferenceChangeListener(rebuild);
            findPreference(FontLibrary.KEY_GUI).setOnPreferenceChangeListener(rebuild);

            setUpCommandBoardList();   // ← NEW: User Input → Command board layout
        }

        /**
         * ← NEW: fills User Input → Command board layout with the boards in commandboard.ini,
         * plus "Use fab.ini setting" (value "") at the top. Re-read each time Settings opens,
         * so boards added to the file show up without restarting.
         */
        private void setUpCommandBoardList() {
            Preference p = findPreference(CommandBoardConfig.KEY_BOARD);
            if (!(p instanceof ListPreference)) {
                return;
            }
            ListPreference lp = (ListPreference) p;
            java.util.List<String> entries = new java.util.ArrayList<>();
            java.util.List<String> values = new java.util.ArrayList<>();
            entries.add(getString(R.string.command_board_use_fab_ini));
            values.add(CommandBoardConfig.USE_FAB_INI);
            for (String n : CommandBoardConfig.names(getActivity())) {
                entries.add(n);
                values.add(n);
            }
            lp.setEntries(entries.toArray(new CharSequence[0]));
            lp.setEntryValues(values.toArray(new CharSequence[0]));
            updateCommandBoardSummary(lp);
        }

        /** ← NEW: summary = chosen board, "Use fab.ini setting", or a note if the board isn't in the file any more. */
        private void updateCommandBoardSummary(@NonNull ListPreference lp) {
            String v = lp.getValue();
            if (v == null || v.isEmpty()) {
                lp.setSummary(R.string.command_board_use_fab_ini);
            } else if (lp.findIndexOfValue(v) < 0) {
                lp.setSummary(getString(R.string.command_board_not_found, v));
            } else {
                lp.setSummary(v);
            }
        }

        /**
         * ← NEW: fills one font ListPreference with family names (never "Bold" etc.).
         * @param monoOnly     list only fixed-width families
         * @param fabIniChoice add "Fabularium default" at the top (value "") for the game fonts;
         *                     otherwise (GUI font) ← NEW: "Device font" at the top (value "")
         */
        private void setUpFontList(@NonNull String key, boolean monoOnly, boolean fabIniChoice) {
            Preference p = findPreference(key);
            if (!(p instanceof ListPreference)) {
                return;
            }
            ListPreference lp = (ListPreference) p;
            java.util.List<String> names = FontLibrary.names(getActivity(), monoOnly);
            String fabIni = getString(R.string.font_use_fab_ini);
            java.util.List<String> entries = new java.util.ArrayList<>();
            java.util.List<String> values = new java.util.ArrayList<>();
            if (fabIniChoice) {
                entries.add(fabIni);
                values.add(FontLibrary.USE_FAB_INI);
            } else {
                entries.add(getString(R.string.gui_font_device));   // ← NEW: replaces the old on/off switch
                values.add(FontLibrary.DEVICE_FONT);
            }
            entries.addAll(names);
            values.addAll(names);
            lp.setEntries(entries.toArray(new CharSequence[0]));
            lp.setEntryValues(values.toArray(new CharSequence[0]));
            updateFontSummary(lp, fabIniChoice ? fabIni : getString(R.string.gui_font_device));
            if (fabIniChoice) {
                // Game fonts: just update the summary (no rebuild needed; read when a game starts)
                lp.setOnPreferenceChangeListener((pref, newValue) -> {
                    ((ListPreference) pref).setValue((String) newValue);
                    updateFontSummary((ListPreference) pref, fabIni);
                    return false;   // already saved by setValue()
                });
            }
        }

        /** ← NEW: summary = chosen family, or a note if it isn't in the Fonts folder (then fab.ini / device font is used). */
        private void updateFontSummary(@NonNull ListPreference lp, @Nullable String fabIniLabel) {
            String v = lp.getValue();
            if (v == null || v.isEmpty()) {
                lp.setSummary(fabIniLabel);
            } else if (lp.findIndexOfValue(v) < 0) {
                boolean gui = FontLibrary.KEY_GUI.equals(lp.getKey());   // ← was "fabIniLabel != null" (the GUI list now has a label too)
                lp.setSummary(getString(R.string.font_not_found, v,
                        gui ? getString(R.string.font_fallback_device) : getString(R.string.font_fallback_fab_ini)));
            } else {
                lp.setSummary(v);
            }
        }

        @Override
        public View onCreateView(LayoutInflater inflater, ViewGroup container, Bundle savedInstanceState) {
            View view = super.onCreateView(inflater, container, savedInstanceState);
            if (view != null) {
                TypedValue tv = new TypedValue();
                getActivity().getTheme().resolveAttribute(android.R.attr.colorBackground, tv, true);
                if (tv.type >= TypedValue.TYPE_FIRST_COLOR_INT && tv.type <= TypedValue.TYPE_LAST_COLOR_INT) {
                    view.setBackgroundColor(tv.data);
                } else if (tv.resourceId != 0) {
                    view.setBackgroundResource(tv.resourceId);
                }
            }
            return view;
        }

        @Override
        public void onResume() {
            super.onResume();
            getPreferenceScreen().getSharedPreferences().registerOnSharedPreferenceChangeListener(this);
            updateSummaries(getPreferenceScreen());   // ← was a loop that only went one level deep

            paintListBackgrounds(getView());

            // A sub-screen reopened by a rebuild (font / theme change) skips onPreferenceTreeClick
            getView().post(() -> {
                if (getActivity() != null) {
                    for (android.app.Dialog d : openSubScreens(getPreferenceScreen(), new java.util.ArrayList<>())) {
                        ThemePrefs.applyStatusBar(getActivity(), d.getWindow());
                    }
                }
            });
        }

        /**
         * ← NEW: gives every category heading the e-ink layout (pref_category_eink), at any depth.
         * The old loop stopped at two levels, which would miss the categories now inside
         * Typography → Margins & Background and Advanced → Windows.
         */
        private void styleCategories(@NonNull PreferenceGroup group) {
            for (int i = 0; i < group.getPreferenceCount(); i++) {
                Preference p = group.getPreference(i);
                if (p instanceof PreferenceCategory) {
                    p.setLayoutResource(R.layout.pref_category_eink);
                }
                if (p instanceof PreferenceGroup) {
                    styleCategories((PreferenceGroup) p);   // categories and sub-menus can hold more of either
                }
            }
        }

        /** ← NEW: keys of text settings that have an explanation in preferences.xml (android:summary). */
        private final java.util.Set<String> mWrittenSummaries = new java.util.HashSet<>();

        /**
         * ← NEW: records which text settings come with a written explanation, so updatePreference()
         * keeps it instead of replacing it with the bare value (e.g. Border color, Root path, Default
         * Character Encoding). Number settings with no explanation (margins, sizes) still show their value.
         */
        private void rememberWrittenSummaries(@NonNull PreferenceGroup group) {
            for (int i = 0; i < group.getPreferenceCount(); i++) {
                Preference p = group.getPreference(i);
                if (p instanceof PreferenceGroup) {
                    rememberWrittenSummaries((PreferenceGroup) p);
                } else if (p instanceof android.preference.EditTextPreference && p.getKey() != null
                        && p.getSummary() != null && p.getSummary().length() > 0) {
                    mWrittenSummaries.add(p.getKey());
                }
            }
        }

        /**
         * ← NEW: shows each setting's current value as its summary, at every depth. The old loop
         * only reached one level down, so settings inside sub-menus of sub-menus (Typography →
         * Margins & Background, Advanced → Windows …) would have shown no value.
         * Groups (sub-menus, categories) are walked into, not given a summary themselves.
         */
        private void updateSummaries(@NonNull PreferenceGroup group) {
            for (int i = 0; i < group.getPreferenceCount(); ++i) {
                Preference p = group.getPreference(i);
                if (p instanceof PreferenceGroup) {
                    updateSummaries((PreferenceGroup) p);
                } else {
                    updatePreference(p, p.getKey());   // skips switches / checkboxes itself
                }
            }
        }

        @Override
        public void onPause() {
            super.onPause();
            getPreferenceScreen().getSharedPreferences()
                    .unregisterOnSharedPreferenceChangeListener(this);
        }

        @Override
        public void onSharedPreferenceChanged(SharedPreferences sharedPreferences, String key) {
            updatePreference(findPreference(key), key);
        }

        private void updatePreference(@Nullable Preference preference, String key) {
            if (preference == null || preference instanceof CheckBoxPreference || preference instanceof SwitchPreference) {
                return;
            }
            if (key == null) {
                return;   // a note with no setting behind it (Typography's explanation): keep its text
            }
            if (preference instanceof ListPreference) {
                ListPreference listPreference = (ListPreference) preference;
                // ← NEW: font lists keep their own summary ("… not in Fonts folder" when the font is missing)
                if (FontLibrary.KEY_STORY.equals(key) || FontLibrary.KEY_MONO.equals(key)) {
                    updateFontSummary(listPreference, getString(R.string.font_use_fab_ini));
                    return;
                }
                if (FontLibrary.KEY_GUI.equals(key)) {
                    updateFontSummary(listPreference, getString(R.string.gui_font_device));   // ← was null
                    return;
                }
                if (CommandBoardConfig.KEY_BOARD.equals(key)) {   // ← NEW
                    updateCommandBoardSummary(listPreference);
                    return;
                }
                listPreference.setSummary(listPreference.getEntry());
                return;
            }
            // ← NEW: GUI text size shows as e.g. "120%" (the value actually used, after clamping to 50–200)
            // ← CHANGED: GUI text size and Command board text size are TextSizePreference rows
            //   (▼ ×1.2 ▲), which keep their own "×1.2" summary. (Were "120%" set here.)
            if (preference instanceof TextSizePreference || preference instanceof SliderPreference) {   // ← NEW: slider keeps its own "0.05 em" summary
                return;
            }
            if (mWrittenSummaries.contains(key)) {
                return;   // ← NEW: keep its written explanation (see rememberWrittenSummaries)
            }
            SharedPreferences sharedPrefs = getPreferenceManager().getSharedPreferences();
            preference.setSummary(sharedPrefs.getString(key, "Default"));
        }

        /** The sub-screen dialogs under {@code group} that are showing now. */
        private java.util.List<android.app.Dialog> openSubScreens(android.preference.PreferenceGroup group,
                                                                  java.util.List<android.app.Dialog> found) {
            for (int i = 0; i < group.getPreferenceCount(); i++) {
                Preference p = group.getPreference(i);
                if (p instanceof PreferenceScreen) {
                    android.app.Dialog d = ((PreferenceScreen) p).getDialog();
                    if (d != null && d.isShowing() && d.getWindow() != null) {
                        found.add(d);
                    }
                }
                if (p instanceof android.preference.PreferenceGroup) {
                    openSubScreens((android.preference.PreferenceGroup) p, found);
                }
            }
            return found;
        }

        /**
         * Called when the user taps a nested PreferenceScreen (e.g. "Windows",
         * "Typography"). The framework opens a new Dialog window for the sub-screen.
         * We post a delayed task to walk that dialog's view tree and force the
         * ListView background, because the Boox Flow's e-ink driver ignores
         * theme backgrounds for dialog-internal ListViews.
         */
        @Override
        public boolean onPreferenceTreeClick(PreferenceScreen preferenceScreen, Preference preference) {
            super.onPreferenceTreeClick(preferenceScreen, preference);

            if (preference instanceof PreferenceScreen) {
                // The nested screen opens in its OWN dialog window,
                // NOT inside the activity's window. We must walk
                // the dialog's decor view, not the activity's.
                final android.app.Dialog dialog =
                    ((PreferenceScreen) preference).getDialog();
                if (dialog != null) {
                    VolumePager.attach(dialog);   // sub-screens are dialogs: the activity never sees their keys
                    ThemePrefs.applyStatusBar(getActivity(), dialog.getWindow());   // nor do they inherit full screen
                    getView().postDelayed(new Runnable() {
                        @Override
                        public void run() {
                            if (dialog.getWindow() != null) {
                                paintListBackgrounds(
                                    dialog.getWindow().getDecorView());
                            }
                        }
                    }, 300);
                }
            }
            return true;
        }   
        
        /**
         * Recursively walks a view tree and forces every ListView to have
         * the theme's colorBackground. Brute-force fix for e-ink devices
         * where the platform ignores theme attributes on dialog ListViews.
         */
        /**
         * Recursively walks a view tree and forces backgrounds AND text
         * colours on every relevant view. Brute-force fix for e-ink
         * devices (especially Boox) where the platform ignores theme
         * attributes on dialog ListViews and TextViews.
         */
        private void paintListBackgrounds(View view) {
            if (view == null) return;

            // Determine correct colours based on current night mode
            boolean isNight = (getResources().getConfiguration().uiMode
                & android.content.res.Configuration.UI_MODE_NIGHT_MASK)
                == android.content.res.Configuration.UI_MODE_NIGHT_YES;   

            int bgColor = isNight ? 0xFF000000 : 0xFFFFFFFF;
            int textColor = isNight ? 0xFFFFFFFF : 0xFF000000;
            int secondaryTextColor = isNight ? 0xFFCCCCCC : 0xFF333333;

            if (view instanceof android.widget.ListView) {
                view.setBackgroundColor(bgColor);
            }
            if (view instanceof android.widget.FrameLayout) {
                view.setBackgroundColor(bgColor);
            }
            if (view instanceof android.widget.TextView) {
                android.widget.TextView tv = (android.widget.TextView) view;
                // Force readable text on any TextView in the dialog
                int currentColor = tv.getCurrentTextColor();
                // If text is the same as background (invisible), fix it
                if (currentColor == bgColor) {
                    tv.setTextColor(textColor);
                }
            }
            if (view instanceof android.widget.EditText) {
                android.widget.EditText et = (android.widget.EditText) view;
                int currentColor = et.getCurrentTextColor();
                if (currentColor == bgColor) {
                    et.setTextColor(textColor);
                }
            }
            if (view instanceof ViewGroup) {
                ViewGroup group = (ViewGroup) view;
                for (int i = 0; i < group.getChildCount(); i++) {
                    paintListBackgrounds(group.getChildAt(i));
                }
            }
        }   
    }   
}   