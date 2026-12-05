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

import android.content.Context;
import android.content.res.AssetManager;
import android.graphics.Typeface;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.luxlunae.glk.GLKConstants;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * NEW: the font families the user can pick in Settings, and loading them.
 *
 * A "full font" is a family with all four files: Regular, Bold, Italic, Bold Italic.
 * The list is:
 *   1. the fonts built into the app (assets/fonts): Linux Libertine (serif),
 *      Linux Biolinum (sans), Liberation Mono (fixed width), and (NEW) Atkinson Hyperlegible Next, Illinois Mono,
 *      Libron, Poppins, Sourcerer and the NV fonts (Ancizar Sans / Serif, Bitter,
 *      Bitter R, Charis Literacy, Disleksio R, Lodestar). A built-in family only shows up if all
 *      four of its files are in assets/fonts;
 *   2. every full font found in the Fonts folder (Fabularium-Eink/Fonts, or the path set in
 *      Settings → Files & Folders → Fonts path). Families are worked out from each
 *      file's own internal name (FontFileInfo), so file names don't matter.
 * Families missing any of the four styles are left out.
 *
 * Used by:
 *   - Settings → Typography → Story font / Fixed-width font (game screens; GLKModel)
 *   - Settings → App Appearance → GUI font (Fabularium's own screens; GuiFont)
 */
public final class FontLibrary {

    // ---- Preference keys and defaults ----
    /** Typography → Story font: proportional font for game story text. "" = use fab.ini. */
    public static final String KEY_STORY = "pref_game_story_font";
    /** Typography → Fixed-width font: status bars, maps, grids. "" = use fab.ini. */
    public static final String KEY_MONO = "pref_game_mono_font";
    /**
     * OLD switch "Choose GUI font". ← No longer in Settings: the GUI font list now has
     * "Device font" at the top instead. Only read once, by GuiFont.migrate(), so someone who
     * had the switch off keeps the device font.
     */
    public static final String KEY_GUI_ON = "pref_gui_font_enabled";
    /** App Appearance → GUI font. "" (DEVICE_FONT) = the device font. */
    public static final String KEY_GUI = "pref_gui_font";
    /** ← NEW: GUI font value meaning "the device font" (the list's first entry). */
    public static final String DEVICE_FONT = "";

    /**
     * App Appearance → GUI text size, as a multiplier: "1.2" = 1.2 × normal.
     * ← was a whole-number percentage (100 = normal); old values are still read (Multiplier.parse).
     * Text only; covers etc. keep their size.
     */
    public static final String KEY_GUI_SIZE = "pref_gui_text_size";
    public static final float DEF_GUI_SIZE = 1.0f, MIN_GUI_SIZE = 0.5f, MAX_GUI_SIZE = 2.0f;   // ← were 100 / 50 / 200 (%)

    /** Value meaning "don't override, use the fonts set in fab.ini" = Fabularium's default fonts. */
    public static final String USE_FAB_INI = "";
    public static final String DEF_STORY = USE_FAB_INI;        // ← was "Gargoyle Serif". Now Fabularium's own default: whatever fab.ini sets
                                                               //   (out of the box: the device's serif font for story text)
    public static final String DEF_MONO = USE_FAB_INI;         // fab.ini's monofont: Liberation Mono out of the box
    public static final String DEF_GUI = DEVICE_FONT;          // ← was "Linux Biolinum" (only used when the switch was on).
                                                               //   Now the device font until you pick one.

    /** One selectable family. files[] holds asset paths (built-in) or absolute paths (Fonts folder). */
    public static final class Family {
        @NonNull
        public final String name;
        public final boolean builtIn;
        public final boolean mono;
        @NonNull
        final String[] files = new String[4];   // index = FontFileInfo.REGULAR / BOLD / ITALIC / BOLD_ITALIC

        Family(@NonNull String name, boolean builtIn, boolean mono) {
            this.name = name;
            this.builtIn = builtIn;
            this.mono = mono;
        }

        boolean isComplete() {
            for (String f : files) {
                if (f == null) return false;
            }
            return true;
        }
    }

    private FontLibrary() {
    }

    // ------------------------------------------------------------------
    // Listing
    // ------------------------------------------------------------------

    private static List<Family> sCache;
    private static String sCacheKey;

    /** Built-in families first, then the Fonts folder's full families A–Z. Cached until the folder changes. */
    @NonNull
    public static synchronized List<Family> families(@NonNull Context c) {
        File dir = fontsDir(c);
        File[] files = (dir != null) ? dir.listFiles() : null;
        StringBuilder key = new StringBuilder(dir != null ? dir.getAbsolutePath() : "-");
        if (files != null) {
            for (File f : files) {
                key.append('|').append(f.getName()).append(':').append(f.lastModified()).append(':').append(f.length());
            }
        }
        if (sCache != null && key.toString().equals(sCacheKey)) {
            return sCache;
        }

        // ← NEW: only built-in fonts whose files are really in assets/fonts (a family whose files
        //   haven't been added yet is left out of the lists instead of failing when picked)
        List<Family> out = new ArrayList<>();
        java.util.Set<String> inAssets = assetFonts(c);
        for (Family b : builtIns()) {
            boolean all = true;
            for (String path : b.files) {
                all &= (path != null && inAssets.contains(path.substring(path.indexOf('/') + 1)));
            }
            if (all) out.add(b);
        }
        Map<String, Family> found = new LinkedHashMap<>();
        if (files != null) {
            for (File f : files) {
                String n = f.getName().toLowerCase(Locale.ROOT);
                if (!f.isFile() || !(n.endsWith(".ttf") || n.endsWith(".otf"))) {
                    continue;
                }
                FontFileInfo info = FontFileInfo.read(f);
                if (info == null) {
                    continue;
                }
                Family fam = found.get(info.family);
                if (fam == null) {
                    fam = new Family(info.family, false, info.mono);
                    found.put(info.family, fam);
                }
                if (fam.files[info.style] == null) {      // first file wins if a style is duplicated
                    fam.files[info.style] = f.getAbsolutePath();
                }
            }
        }
        List<Family> folder = new ArrayList<>();
        for (Family fam : found.values()) {
            if (fam.isComplete() && find(out, fam.name) == null) {   // full fonts only; built-in names win
                folder.add(fam);
            }
        }
        Collections.sort(folder, (a, b) -> a.name.compareToIgnoreCase(b.name));
        out.addAll(folder);

        sCache = Collections.unmodifiableList(out);
        sCacheKey = key.toString();
        return sCache;
    }

    /** The family with this name, or null if it isn't installed (or isn't a full font). */
    @Nullable
    public static Family find(@NonNull Context c, @Nullable String name) {
        if (name == null || name.isEmpty()) return null;
        return find(families(c), name);
    }

    @Nullable
    private static Family find(@NonNull List<Family> list, @NonNull String name) {
        for (Family f : list) {
            if (f.name.equalsIgnoreCase(name)) return f;
        }
        return null;
    }

    /** ← NEW: the file names in assets/fonts. */
    @NonNull
    private static java.util.Set<String> assetFonts(@NonNull Context c) {
        java.util.Set<String> set = new java.util.HashSet<>();
        try {
            String[] names = c.getAssets().list("fonts");
            if (names != null) {
                Collections.addAll(set, names);
            }
        } catch (java.io.IOException ignored) {
        }
        return set;
    }

    @NonNull
    private static List<Family> builtIns() {
        List<Family> l = new ArrayList<>();
        l.add(builtIn("Linux Libertine", false,
                "fonts/LinLibertine_R.otf", "fonts/LinLibertine_RB.otf", "fonts/LinLibertine_RI.otf", "fonts/LinLibertine_RBI.otf"));
        l.add(builtIn("Linux Biolinum", false,
                "fonts/LinBiolinum_R.otf", "fonts/LinBiolinum_RB.otf", "fonts/LinBiolinum_RI.otf", "fonts/LinBiolinum_RBI.otf"));
        l.add(builtIn("Liberation Mono", true,
                "fonts/LiberationMono-Regular.ttf", "fonts/LiberationMono-Bold.ttf", "fonts/LiberationMono-Italic.ttf", "fonts/LiberationMono-BoldItalic.ttf"));
        // ← NEW: more built-in fonts (files in app/src/main/assets/fonts; licences in open_source_licences.html).
        //   Names are the fonts' own family names. Illinois Mono is fixed width, so it is also in the Fixed-width list.
        l.add(builtIn("Atkinson Hyperlegible Next", false,   // ← NEW: the original Braille Institute / Google Fonts release (OFL)
                "fonts/AtkinsonHyperlegibleNext-Regular.ttf", "fonts/AtkinsonHyperlegibleNext-Bold.ttf", "fonts/AtkinsonHyperlegibleNext-Italic.ttf", "fonts/AtkinsonHyperlegibleNext-BoldItalic.ttf"));
        l.add(builtIn("Illinois Mono", true,
                "fonts/IllinoisMono-Regular.ttf", "fonts/IllinoisMono-Bold.ttf", "fonts/IllinoisMono-Italic.ttf", "fonts/IllinoisMono-BoldItalic.ttf"));
        l.add(builtIn("Libron", false,
                "fonts/Libron-Regular.ttf", "fonts/Libron-Bold.ttf", "fonts/Libron-Italic.ttf", "fonts/Libron-BoldItalic.ttf"));
        l.add(builtIn("Poppins", false,
                "fonts/Poppins-Regular.ttf", "fonts/Poppins-Bold.ttf", "fonts/Poppins-Italic.ttf", "fonts/Poppins-BoldItalic.ttf"));
        l.add(builtIn("Sourcerer", false,
                "fonts/Sourcerer-Regular.ttf", "fonts/Sourcerer-Bold.ttf", "fonts/Sourcerer-Italic.ttf", "fonts/Sourcerer-BoldItalic.ttf"));
        // ← CHANGED: only the NV fonts that are really in assets/fonts (was also Jost and
        //   NinePoint, which were removed; added Bitter R and Disleksio R). To add one, put its four
        //   files in assets/fonts as NV_<Name with underscores>-Regular / -Bold / -Italic / -BoldItalic.ttf
        //   and add its name here (and its licence to open_source_licences.html).
        for (String nv : new String[]{"Ancizar Sans", "Ancizar Serif", "Bitter", "Bitter R", "Charis Literacy", "Disleksio R", "Lodestar"}) {
            String f = "fonts/NV_" + nv.replace(' ', '_');   // e.g. fonts/NV_Charis_Literacy
            l.add(builtIn("NV " + nv, false, f + "-Regular.ttf", f + "-Bold.ttf", f + "-Italic.ttf", f + "-BoldItalic.ttf"));
        }
        return l;
    }

    @NonNull
    private static Family builtIn(@NonNull String name, boolean mono, String r, String b, String i, String z) {
        Family f = new Family(name, true, mono);
        f.files[FontFileInfo.REGULAR] = r;
        f.files[FontFileInfo.BOLD] = b;
        f.files[FontFileInfo.ITALIC] = i;
        f.files[FontFileInfo.BOLD_ITALIC] = z;
        return f;
    }

    @Nullable
    private static File fontsDir(@NonNull Context c) {
        try {
            return new File(GLKConstants.getDir(c, GLKConstants.SUBDIR.FONTS));
        } catch (Exception e) {   // IOException / SecurityException: no storage access
            return null;
        }
    }

    // ------------------------------------------------------------------
    // Settings lists
    // ------------------------------------------------------------------

    /**
     * Names for a Settings drop-down. monoOnly = only fixed-width families (for the
     * fixed-width font). Only the family name is shown, never "Bold" etc.
     */
    @NonNull
    public static List<String> names(@NonNull Context c, boolean monoOnly) {
        List<String> l = new ArrayList<>();
        for (Family f : families(c)) {
            if (!monoOnly || f.mono) l.add(f.name);
        }
        return l;
    }

    // ------------------------------------------------------------------
    // Loading
    // ------------------------------------------------------------------

    private static final Map<String, Typeface[]> sLoaded = new HashMap<>();

    /**
     * The four typefaces of a family, indexed REGULAR / BOLD / ITALIC / BOLD_ITALIC,
     * or null if any file can't be loaded. Cached per process.
     */
    @Nullable
    public static synchronized Typeface[] load(@NonNull Context c, @NonNull Family fam) {
        String key = fam.name + "|" + android.text.TextUtils.join("|", fam.files);   // (String.join needs API 26; minSdk is 19)
        Typeface[] t = sLoaded.get(key);
        if (t != null) return t;
        AssetManager am = c.getAssets();
        t = new Typeface[4];
        try {
            for (int i = 0; i < 4; i++) {
                t[i] = fam.builtIn ? Typeface.createFromAsset(am, fam.files[i]) : Typeface.createFromFile(fam.files[i]);
                if (t[i] == null) return null;
            }
        } catch (RuntimeException e) {   // missing / corrupt file
            return null;
        }
        sLoaded.put(key, t);
        return t;
    }

    /** Convenience: load by family name. Null if not installed or unreadable. */
    @Nullable
    public static Typeface[] load(@NonNull Context c, @Nullable String name) {
        Family f = find(c, name);
        return (f != null) ? load(c, f) : null;
    }

    /**
     * Game screens: the fab.ini font ids to override, e.g. "propr" → Story font Regular,
     * "monoz" → Fixed-width Bold Italic. Empty if both are set to "Use fab.ini" or the
     * chosen fonts aren't installed. Used by GLKModel.readConfigFile().
     */
    @NonNull
    public static Map<String, Typeface> gameOverrides(@NonNull Context c, @Nullable String story, @Nullable String mono) {
        Map<String, Typeface> m = new HashMap<>();
        put(m, "prop", load(c, story));
        Family mf = find(c, mono);
        if (mf != null && mf.mono) {             // fixed-width slot only ever gets a fixed-width font
            put(m, "mono", load(c, mf));
        }
        return m;
    }

    private static void put(@NonNull Map<String, Typeface> m, @NonNull String prefix, @Nullable Typeface[] t) {
        if (t == null) return;
        m.put(prefix + "r", t[FontFileInfo.REGULAR]);
        m.put(prefix + "b", t[FontFileInfo.BOLD]);
        m.put(prefix + "i", t[FontFileInfo.ITALIC]);
        m.put(prefix + "z", t[FontFileInfo.BOLD_ITALIC]);
    }
}
