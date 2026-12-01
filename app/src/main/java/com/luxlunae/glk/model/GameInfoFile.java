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

package com.luxlunae.glk.model;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * NEW: the per-game info file, GameData/&lt;game file name&gt;/info.ini, e.g.
 * GameData/advent.z5/info.ini (next to the game's cover.png and saves).
 *
 * <pre>
 * [game]          ← for reference only: ifid, format, file. Changes here are ignored.
 * [metadata]      ← title, author, headline, ... Written by the library; YOUR EDITS ARE
 *                   READ BACK (on library refresh, or when you open the game's Info).
 * [stats]         ← play time, turns, score, rank, ... Kept by Fabularium while you play.
 * </pre>
 *
 * Plain "key = value" lines, UTF-8. "#" or ";" starts a comment line. A value can't hold a
 * line break, so long text (the description) is written with "\n" for each new line (and
 * "\\" for a real backslash).
 *
 * Both processes use this class: the library (main process) writes [game] / [metadata],
 * the game (":GLKActivity" process) writes [stats]. Each one loads the file, changes only
 * its own section and saves, so neither wipes out the other's part. Saving writes a
 * temporary file and renames it over the old one, so a crash mid-write can't leave half a file.
 *
 * Plain Java (no Android classes) so it can be tested on a PC.
 */
public final class GameInfoFile {

    public static final String FILE_NAME = "info.ini";

    public static final String GAME = "game";
    public static final String METADATA = "metadata";
    public static final String STATS = "stats";

    private static final Charset UTF8 = Charset.forName("UTF-8");   // StandardCharsets needs API 19 at compile time on some setups; this always works

    /** section name → (key → value), both in file order. Keys and section names are lower case. */
    private final LinkedHashMap<String, LinkedHashMap<String, String>> mSections = new LinkedHashMap<>();

    public GameInfoFile() {
        // Fixed order for the three known sections, so a new file always reads game → metadata → stats
        mSections.put(GAME, new LinkedHashMap<String, String>());
        mSections.put(METADATA, new LinkedHashMap<String, String>());
        mSections.put(STATS, new LinkedHashMap<String, String>());
    }

    // ------------------------------------------------------------------
    // Reading
    // ------------------------------------------------------------------

    /** Loads f. A missing or unreadable file gives an empty GameInfoFile (never null). */
    @NonNull
    public static GameInfoFile load(@NonNull File f) {
        GameInfoFile g = new GameInfoFile();
        if (!f.isFile()) {
            return g;
        }
        BufferedReader r = null;
        try {
            r = new BufferedReader(new InputStreamReader(new FileInputStream(f), UTF8));
            List<String> lines = new ArrayList<>();
            String line;
            while ((line = r.readLine()) != null) {
                lines.add(line);
            }
            g.parse(lines);
        } catch (IOException e) {
            // Unreadable: treat as empty. The next save rewrites it.
        } finally {
            if (r != null) {
                try {
                    r.close();
                } catch (IOException ignored) {
                }
            }
        }
        return g;
    }

    /** Parses the lines of an info.ini (also used by the tests). */
    public void parse(@NonNull List<String> lines) {
        String section = METADATA;   // keys before any [section] header count as metadata
        boolean first = true;
        for (String raw : lines) {
            String line = raw;
            if (first) {
                first = false;
                if (line.startsWith("﻿")) {
                    line = line.substring(1);   // UTF-8 BOM written by Windows Notepad
                }
            }
            line = line.trim();
            if (line.isEmpty() || line.startsWith("#") || line.startsWith(";")) {
                continue;
            }
            if (line.startsWith("[") && line.endsWith("]")) {
                section = line.substring(1, line.length() - 1).trim().toLowerCase(Locale.ROOT);
                continue;
            }
            int eq = line.indexOf('=');
            if (eq <= 0) {
                continue;   // not key = value: ignore rather than fail
            }
            String key = line.substring(0, eq).trim().toLowerCase(Locale.ROOT);
            String value = unescape(line.substring(eq + 1).trim());
            section(section).put(key, value);
        }
    }

    /** The value, or null if the key isn't in the file. An empty value comes back as "". */
    @Nullable
    public String get(@NonNull String section, @NonNull String key) {
        LinkedHashMap<String, String> s = mSections.get(section);
        return (s == null) ? null : s.get(key.toLowerCase(Locale.ROOT));
    }

    /** True if the file has this key (even with an empty value). */
    public boolean has(@NonNull String section, @NonNull String key) {
        return get(section, key) != null;
    }

    /** A whole number, or def if missing / not a number. */
    public long getLong(@NonNull String section, @NonNull String key, long def) {
        String v = get(section, key);
        if (v == null) {
            return def;
        }
        try {
            return Long.parseLong(v.trim());
        } catch (NumberFormatException e) {
            return def;
        }
    }

    // ------------------------------------------------------------------
    // Changing
    // ------------------------------------------------------------------

    /** Sets a value. null is written as an empty value ("author = "), so the key stays visible to fill in. */
    public void set(@NonNull String section, @NonNull String key, @Nullable String value) {
        section(section).put(key.toLowerCase(Locale.ROOT), value == null ? "" : value);
    }

    /** Removes a key (no-op if it isn't there). */
    public void remove(@NonNull String section, @NonNull String key) {
        LinkedHashMap<String, String> s = mSections.get(section);
        if (s != null) {
            s.remove(key.toLowerCase(Locale.ROOT));
        }
    }

    @NonNull
    private LinkedHashMap<String, String> section(@NonNull String name) {
        LinkedHashMap<String, String> s = mSections.get(name);
        if (s == null) {
            s = new LinkedHashMap<>();
            mSections.put(name, s);
        }
        return s;
    }

    // ------------------------------------------------------------------
    // Writing
    // ------------------------------------------------------------------

    /** The whole file as text: explanatory header, then each non-empty section. */
    @NonNull
    public String toText(@NonNull String gameName) {
        StringBuilder sb = new StringBuilder();
        sb.append("# Fabularium game info for ").append(gameName).append('\n');
        sb.append("#\n");
        sb.append("# [metadata]  You can edit these. Fabularium reads your changes back when the\n");
        sb.append("#             library is refreshed, or when you open this game's Info.\n");
        sb.append("#             Leave a value empty for \"unknown\". Write \\n for a new line.\n");
        sb.append("# [stats]     Kept by Fabularium while you play (play time, turns, score, rank).\n");
        sb.append("# [game]      For reference only; changes here are ignored.\n");
        for (Map.Entry<String, LinkedHashMap<String, String>> s : mSections.entrySet()) {
            if (s.getValue().isEmpty()) {
                continue;
            }
            sb.append('\n').append('[').append(s.getKey()).append("]\n");
            for (Map.Entry<String, String> kv : s.getValue().entrySet()) {
                sb.append(kv.getKey()).append(" = ").append(escape(kv.getValue())).append('\n');
            }
        }
        return sb.toString();
    }

    /**
     * Saves to f (creating its folder if needed): writes f.tmp, then renames it over f.
     * Returns false if it couldn't be written (no permission, card removed, ...).
     */
    public boolean save(@NonNull File f, @NonNull String gameName) {
        File dir = f.getParentFile();
        if (dir != null && !dir.isDirectory() && !dir.mkdirs()) {
            return false;
        }
        File tmp = new File(f.getPath() + ".tmp");
        Writer w = null;
        try {
            w = new OutputStreamWriter(new FileOutputStream(tmp), UTF8);
            w.write(toText(gameName));
            w.close();
            w = null;
            // File.renameTo won't replace an existing file on every filesystem (e.g. some SD cards): delete first
            if (!tmp.renameTo(f)) {
                if (!f.delete() || !tmp.renameTo(f)) {
                    tmp.delete();
                    return false;
                }
            }
            return true;
        } catch (IOException e) {
            tmp.delete();
            return false;
        } finally {
            if (w != null) {
                try {
                    w.close();
                } catch (IOException ignored) {
                }
            }
        }
    }

    // ------------------------------------------------------------------
    // Escaping: one value per line
    // ------------------------------------------------------------------

    /** Line breaks → "\n", backslash → "\\", carriage returns dropped. */
    @NonNull
    static String escape(@NonNull String v) {
        StringBuilder sb = new StringBuilder(v.length() + 8);
        for (int i = 0; i < v.length(); i++) {
            char c = v.charAt(i);
            if (c == '\\') {
                sb.append("\\\\");
            } else if (c == '\n') {
                sb.append("\\n");
            } else if (c != '\r') {
                sb.append(c);
            }
        }
        return sb.toString().trim();
    }

    /** The reverse of escape(). A lone backslash before anything else is kept as is. */
    @NonNull
    static String unescape(@NonNull String v) {
        StringBuilder sb = new StringBuilder(v.length());
        for (int i = 0; i < v.length(); i++) {
            char c = v.charAt(i);
            if (c == '\\' && i + 1 < v.length()) {
                char n = v.charAt(i + 1);
                if (n == 'n') {
                    sb.append('\n');
                    i++;
                    continue;
                } else if (n == '\\') {
                    sb.append('\\');
                    i++;
                    continue;
                }
            }
            sb.append(c);
        }
        return sb.toString();
    }
}
