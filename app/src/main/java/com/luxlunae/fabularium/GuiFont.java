/*
 * Copyright (C) 2026 OldMateX (Fabularium e-ink fork).
 *
 * This file is part of Fabularium.
 *
 * Fabularium is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 */

package com.luxlunae.fabularium;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Typeface;
import android.util.AttributeSet;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.CheckedTextView;
import android.widget.EditText;
import android.widget.RadioButton;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.preference.PreferenceManager;

/**
 * NEW: Settings → App Appearance → GUI font.
 *
 * "Device font" (the default, first in the list): Fabularium's own screens use the device font.
 * ← was a separate "Choose GUI font" switch that greyed the list out while off; it's gone.
 * A font picked: every piece of text in the library screens (toolbar, tabs, Play/Create lists,
 * menus, Settings, pop-ups) uses the chosen family. Bold / italic text keeps its style,
 * using the family's real Bold / Italic / Bold Italic files.
 * Game screens are not touched: they use Typography → Story / Fixed-width font.
 *
 * How it reaches everything (no global hacks):
 *   1. install(activity), called BEFORE super.onCreate(): a LayoutInflater factory
 *      that sets the font on each text view as it's inflated. Pop-ups, menus and
 *      Settings sub-screens inflate through copies of the activity's inflater, so they
 *      get it too. On AppCompat activities the factory hands creation to AppCompat
 *      first, so tinting etc. is unchanged.
 *   2. attach(activity), called from onResume(): re-walks the window on every layout,
 *      for text views made in code rather than inflated (toolbar title, tab labels).
 * GUI text size (NEW): see textSizeMultiplier() / wrapScale() below.
 *
 * Changing the setting recreates the screens (MainActivity's stamp, PreferencesActivity's
 * listener), so nothing needs to be "un-applied".
 */
public final class GuiFont {

    private GuiFont() {
    }

    /** The chosen family's four typefaces, or null for the device font (chosen, or font missing). */
    @Nullable
    public static Typeface[] current(@NonNull Context c) {
        SharedPreferences p = PreferenceManager.getDefaultSharedPreferences(c);
        migrate(p);
        return FontLibrary.load(c, p.getString(FontLibrary.KEY_GUI, FontLibrary.DEF_GUI));   // "" → null → device font
    }

    /**
     * ← NEW: one-off tidy-up for the removed "Choose GUI font" switch. If it was off, the
     * device font was in use, so store that choice in the list; then forget the switch.
     * (Without this, an old stored "Linux Biolinum" would suddenly switch on.)
     */
    public static void migrate(@NonNull SharedPreferences p) {
        if (!p.contains(FontLibrary.KEY_GUI_ON)) {
            return;
        }
        SharedPreferences.Editor e = p.edit();
        if (!p.getBoolean(FontLibrary.KEY_GUI_ON, false)) {
            e.putString(FontLibrary.KEY_GUI, FontLibrary.DEVICE_FONT);
        }
        e.remove(FontLibrary.KEY_GUI_ON).commit();   // commit: the value is read straight after
    }

    /** Changes whenever the GUI font or GUI text size changes (MainActivity recreates itself on a change). */
    @NonNull
    public static String stamp(@NonNull Context c) {
        SharedPreferences p = PreferenceManager.getDefaultSharedPreferences(c);
        migrate(p);
        return p.getString(FontLibrary.KEY_GUI, FontLibrary.DEF_GUI)
                + "@" + textSizeMultiplier(c);   // size is part of the stamp too
    }

    // ------------------------------------------------------------------
    // ← NEW: GUI text size (App Appearance → GUI text size (%))
    //
    // Done by scaling Android's own "font size" (Configuration.fontScale) for Fabularium's
    // library screens only, so every sp-sized text (toolbar, tabs, lists, menus, Settings,
    // pop-ups) grows or shrinks together and keeps its proportions. Covers, icons, margins
    // (dp) don't change. It multiplies the device's font size setting rather than replacing it.
    // GLKActivity (game screen) never calls this, so game text keeps Typography's sizes.
    // ------------------------------------------------------------------

    /**
     * The GUI text size multiplier, clamped to 0.5–2.0. Bad / empty input = 1.0.
     * ← was textSizePercent() (whole-number %). Old "120" values read as 1.2 (Multiplier.parse).
     */
    public static float textSizeMultiplier(@NonNull Context c) {
        String v = PreferenceManager.getDefaultSharedPreferences(c)
                .getString(FontLibrary.KEY_GUI_SIZE, Multiplier.format(FontLibrary.DEF_GUI_SIZE));
        return Multiplier.parse(v, FontLibrary.DEF_GUI_SIZE, FontLibrary.MIN_GUI_SIZE, FontLibrary.MAX_GUI_SIZE);
    }

    /**
     * fontScale to use for the library screens, or 0 ("not set": keep the device's) at 1.0.
     * For PreferencesActivity, which already builds an override Configuration.
     */
    public static float fontScale(@NonNull Context base) {
        float m = textSizeMultiplier(base);
        if (Math.abs(m - 1f) < 0.001f) {
            return 0f;
        }
        return base.getResources().getConfiguration().fontScale * m;
    }

    /**
     * For MainActivity.attachBaseContext(): the same context with fontScale scaled, or the
     * context unchanged at 1.0. (createConfigurationContext is the AppCompat-safe way; it
     * doesn't fight AppCompat's own dark-mode handling the way applyOverrideConfiguration can.)
     */
    @NonNull
    public static Context wrapScale(@NonNull Context base) {
        float scale = fontScale(base);
        if (scale == 0f) {
            return base;
        }
        android.content.res.Configuration cfg = new android.content.res.Configuration(base.getResources().getConfiguration());
        cfg.fontScale = scale;
        return base.createConfigurationContext(cfg);
    }

    // ------------------------------------------------------------------
    // 1. Inflater factory
    // ------------------------------------------------------------------

    /** Call at the top of onCreate(), BEFORE super.onCreate(). Does nothing if the device font is chosen. */
    public static void install(@NonNull Activity a) {
        final Typeface[] tf = current(a);
        if (tf == null) {
            return;
        }
        final AppCompatDelegate delegate = (a instanceof AppCompatActivity) ? ((AppCompatActivity) a).getDelegate() : null;
        LayoutInflater inflater = a.getLayoutInflater();
        if (inflater.getFactory2() != null || inflater.getFactory() != null) {
            return;   // someone got there first: fall back to attach() only
        }
        try {
            inflater.setFactory2(new LayoutInflater.Factory2() {
                @Override
                public View onCreateView(@Nullable View parent, @NonNull String name, @NonNull Context context, @NonNull AttributeSet attrs) {
                    View v = null;
                    if (delegate != null) {
                        v = delegate.createView(parent, name, context, attrs);   // AppCompat widgets, as without us
                    }
                    if (v == null) {
                        v = createTextView(name, context, attrs);                // plain framework text widgets
                    }
                    if (v instanceof TextView) {
                        apply((TextView) v, tf);
                    }
                    return v;   // null = let the inflater create it as normal (layouts etc.)
                }

                @Override
                public View onCreateView(@NonNull String name, @NonNull Context context, @NonNull AttributeSet attrs) {
                    return onCreateView(null, name, context, attrs);
                }
            });
        } catch (IllegalStateException e) {
            // factory already set: attach() still covers the activity's own window
        }
    }

    /** Framework text widgets we create ourselves so we can set their font. Everything else: null. */
    @Nullable
    private static View createTextView(@NonNull String name, @NonNull Context c, @NonNull AttributeSet attrs) {
        String n = name.startsWith("android.widget.") ? name.substring(15) : name;
        switch (n) {
            case "TextView":
                return new TextView(c, attrs);
            case "Button":
                return new Button(c, attrs);
            case "EditText":
                return new EditText(c, attrs);
            case "CheckedTextView":
                return new CheckedTextView(c, attrs);
            case "CheckBox":
                return new CheckBox(c, attrs);
            case "RadioButton":
                return new RadioButton(c, attrs);
            default:
                return null;
        }
    }

    // ------------------------------------------------------------------
    // 2. Window walker
    // ------------------------------------------------------------------

    /** Call from onResume(). Safe to call repeatedly: hooks each window once. */
    public static void attach(@NonNull Activity a) {
        final Typeface[] tf = current(a);
        if (tf == null) {
            return;
        }
        final View root = a.getWindow().getDecorView();
        if (root.getTag(R.id.gui_font_hooked) != null) {
            return;
        }
        root.setTag(R.id.gui_font_hooked, Boolean.TRUE);
        applyTree(root, tf);
        root.getViewTreeObserver().addOnGlobalLayoutListener(new ViewTreeObserver.OnGlobalLayoutListener() {
            @Override
            public void onGlobalLayout() {
                applyTree(root, tf);   // new rows / tabs / toolbar title; already-done views are skipped
            }
        });
    }

    private static void applyTree(@NonNull View v, @NonNull Typeface[] tf) {
        if (v instanceof TextView) {
            apply((TextView) v, tf);
        } else if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                applyTree(g.getChildAt(i), tf);
            }
        }
    }

    /**
     * Sets the family's matching style on one text view. Skips views already using one of
     * our typefaces (so the layout walker settles instead of looping) and monospace views
     * (e.g. code), which should stay fixed-width.
     */
    private static void apply(@NonNull TextView tv, @NonNull Typeface[] tf) {
        Typeface cur = tv.getTypeface();
        for (Typeface t : tf) {
            if (cur == t) return;
        }
        if (cur != null && (cur.equals(Typeface.MONOSPACE)
                || cur.equals(Typeface.create(Typeface.MONOSPACE, cur.getStyle())))) {
            return;
        }
        int style = (cur != null) ? cur.getStyle() : Typeface.NORMAL;
        int idx;
        switch (style) {
            case Typeface.BOLD:
                idx = FontFileInfo.BOLD;
                break;
            case Typeface.ITALIC:
                idx = FontFileInfo.ITALIC;
                break;
            case Typeface.BOLD_ITALIC:
                idx = FontFileInfo.BOLD_ITALIC;
                break;
            default:
                idx = FontFileInfo.REGULAR;
                break;
        }
        tv.setTypeface(tf[idx]);
    }
}
