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

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.luxlunae.glk.GLKConstants;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * NEW: reads commandboard.ini and gives CommandBoardView the boards to draw.
 *
 * File location: the Fabularium folder, next to fab.ini and keyboards.ini. It's copied
 * from assets by MainActivity.copyCoreAssets() and reset by "Reset config files".
 *
 * File format:
 *   [ NAME ]                    starts a board (the name can contain spaces: "COMMAND 2LINE")
 *   < LAYOUT 7x3 >              columns x rows ('x' or 'X'). Optional: without it the board is
 *                               7 columns wide with as many rows as the buttons need.
 *   "give"|"give "|"take"|"take "||14|10
 *     field 1  primary label     shown large; tap
 *     field 2  primary code      sent on tap. Ends in /n = send it and press Enter,
 *                                otherwise it's added to the command line ("give " then type a noun)
 *     field 3  secondary label   shown small under the primary label (may be empty)
 *     field 4  secondary code    sent on long press (may be empty = no long press)
 *     field 5  (unused, same as keyboards.ini)
 *     field 6  primary text size in sp   (default: from the keyboard_CxR.xml, else 14)
 *     field 7  secondary text size in sp (default: from the keyboard_CxR.xml, else 10)
 *   ; or #                      comment to end of line (not inside quotes)
 *
 * ← NEW: special codes (field 2 or 4). Whole code, any case, no "/n":
 *   previous   fills the command line with your previous command (like the Up key)
 *   next       fills it with the next command, then what you were typing (like Down)
 *   enter      presses Enter (sends the command line as it is)
 *   Neither sends Enter; you can edit a recalled command before sending it.
 *   To type the actual word, add /n ("next/n" sends "next" and Enter) or a space ("next ").
 *
 * Text inside quotes is kept exactly, including trailing spaces: "give " must stay "give ".
 *
 * If the Fabularium folder has no copy, the one built into the app is used (parse(Context)).
 * If neither can be read the list is empty, which turns the feature off.
 *
 * Settings → User Input has a switch (KEY_ON) and a layout list (KEY_BOARD). See GLKModel.
 */
public final class CommandBoardConfig {

    public static final String INI_NAME = "commandboard.ini";

    // ← NEW: Settings → User Input → Command board / Command board layout
    /** Switch. Off = no command board in any game, whatever fab.ini says. */
    public static final String KEY_ON = "pref_command_board";
    public static final boolean DEF_ON = true;
    /** Board name, or USE_FAB_INI ("") to use fab.ini's "commandboard" line (out of the box: the first board). */
    public static final String KEY_BOARD = "pref_command_board_name";
    public static final String USE_FAB_INI = "";
    // ← removed: KEY_TEXT_SIZE / textSizePercent() (Settings → Command board text size).
    //   Button text sizes come only from commandboard.ini fields 6 and 7 again.

    /** Defaults for fields 6 / 7 and for a board without a LAYOUT line. */
    static final int DEF_PRIMARY_SP = 14, DEF_SECONDARY_SP = 10, DEF_COLS = 7;   // ← NEW: named instead of literals
    /** Size limits so a typo ("140") can't make a button fill the screen. */
    static final int MIN_SP = 6, MAX_SP = 48;                                   // ← NEW

    /** Code suffix meaning "send, then press Enter". */
    private static final String ENTER_SUFFIX = "/n";

    /** One button in the grid. */
    public static final class Button {
        @NonNull public final String primaryLabel;
        @NonNull public final String primaryCode;    // may end with /n
        @NonNull public final String secondaryLabel; // empty if none
        @NonNull public final String secondaryCode;  // may end with /n; empty = no long press
        public final int primarySizeSp;
        public final int secondarySizeSp;

        Button(@NonNull String primaryLabel, @NonNull String primaryCode,
               @NonNull String secondaryLabel, @NonNull String secondaryCode,
               int primarySizeSp, int secondarySizeSp) {
            this.primaryLabel = primaryLabel;
            this.primaryCode = primaryCode;
            this.secondaryLabel = secondaryLabel;
            this.secondaryCode = secondaryCode;
            this.primarySizeSp = primarySizeSp;
            this.secondarySizeSp = secondarySizeSp;
        }

        /** ← NEW: what a tap does: type text (the usual), or one of the special codes above. */
        @NonNull
        public Action primaryAction() {
            return actionOf(primaryCode);
        }

        /** ← NEW: what a long press does. */
        @NonNull
        public Action secondaryAction() {
            return actionOf(secondaryCode);
        }

        /** True if the tap code should be sent and then Enter pressed. */
        public boolean primarySendsEnter() {
            return primaryCode.endsWith(ENTER_SUFFIX);
        }

        /** The text to send on tap (without the /n). */
        @NonNull
        public String primaryText() {
            return stripEnter(primaryCode);
        }

        /** True if there is something to do on a long press. */
        public boolean hasSecondary() {                    // ← NEW: used by the view
            return !secondaryCode.isEmpty();
        }

        public boolean secondarySendsEnter() {
            return secondaryCode.endsWith(ENTER_SUFFIX);
        }

        @NonNull
        public String secondaryText() {
            return stripEnter(secondaryCode);
        }

        @NonNull
        private static String stripEnter(@NonNull String code) {
            return code.endsWith(ENTER_SUFFIX) ? code.substring(0, code.length() - ENTER_SUFFIX.length()) : code;
        }
    }

    /** One board section. */
    public static final class Board {
        @NonNull public final String name;
        public final int cols;
        public final int rows;
        @NonNull public final List<Button> buttons;

        Board(@NonNull String name, int cols, int rows, @NonNull List<Button> buttons) {
            this.name = name;
            this.cols = cols;
            this.rows = rows;
            this.buttons = Collections.unmodifiableList(buttons);
        }
    }

    private CommandBoardConfig() {
    }

    // ------------------------------------------------------------------
    // Reading
    // ------------------------------------------------------------------

    /**
     * Reads commandboard.ini from the Fabularium folder.
     * ← NEW: if it isn't there (not copied yet, or deleted), reads the copy built into the
     * app instead, so the board works straight after installing. To turn the board off,
     * use the Settings switch or "commandboard off" in fab.ini rather than deleting the file.
     *
     * @return the boards in file order, or an empty list if neither copy can be read.
     */
    @NonNull
    public static List<Board> parse(@NonNull Context c) {
        File ini = null;
        try {
            ini = new File(GLKConstants.getDir(c, null), INI_NAME);
        } catch (IOException | SecurityException e) {
            // no storage access: fall through to the built-in copy
        }
        if (ini != null && ini.isFile()) {
            return parse(ini);
        }
        List<Board> boards = new ArrayList<>();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(c.getAssets().open(INI_NAME), StandardCharsets.UTF_8))) {
            parse(r, boards);
        } catch (IOException e) {
            FabLogger.warn("CommandBoardConfig: no " + INI_NAME + " in the Fabularium folder or the app");
        }
        return boards;
    }

    /** ← NEW: board names in file order, for the Settings list. */
    @NonNull
    public static List<String> names(@NonNull Context c) {
        List<String> l = new ArrayList<>();
        for (Board b : parse(c)) {
            l.add(b.name);
        }
        return l;
    }

    /** ← NEW: the file-only part, split out so it can be tested without Android. */
    @NonNull
    static List<Board> parse(@NonNull File ini) {
        List<Board> boards = new ArrayList<>();
        if (!ini.isFile()) {
            return boards;   // no file = feature off
        }
        // ← was FileReader (platform charset). The file has UTF-8 arrows (⇑), so say so explicitly.
        try (BufferedReader r = new BufferedReader(new InputStreamReader(new FileInputStream(ini), StandardCharsets.UTF_8))) {
            parse(r, boards);
        } catch (IOException e) {
            FabLogger.warn("CommandBoardConfig: couldn't read " + ini.getAbsolutePath());
        }
        return boards;
    }

    /** Parses lines from r, adding finished boards to out. */
    static void parse(@NonNull BufferedReader r, @NonNull List<Board> out) throws IOException {
        String name = null;
        int cols = 0, rows = 0;
        List<Button> buttons = null;
        boolean first = true;

        String line;
        while ((line = r.readLine()) != null) {
            if (first) {
                first = false;
                if (!line.isEmpty() && line.charAt(0) == '﻿') {
                    line = line.substring(1);   // ← NEW: Windows editors (Notepad) may add a BOM
                }
            }
            int cut = indexOfComment(line);
            if (cut >= 0) {
                line = line.substring(0, cut);
            }
            line = line.trim();
            if (line.isEmpty()) {
                continue;
            }

            // [ NAME ]
            if (line.startsWith("[") && line.endsWith("]")) {
                addBoard(out, name, cols, rows, buttons);
                name = line.substring(1, line.length() - 1).trim();
                cols = 0;
                rows = 0;
                buttons = new ArrayList<>();
                continue;
            }

            // < LAYOUT cols x rows >
            if (line.startsWith("<") && line.endsWith(">")) {
                String inner = line.substring(1, line.length() - 1).trim().toUpperCase(Locale.ROOT);
                if (inner.startsWith("LAYOUT")) {
                    String dims = inner.substring(6).trim();   // "7X3" (upper-cased above)
                    int xIdx = dims.indexOf('X');              // ← was indexOf('x'): never found after toUpperCase, so LAYOUT was always ignored
                    if (xIdx > 0) {
                        try {
                            cols = Integer.parseInt(dims.substring(0, xIdx).trim());
                            rows = Integer.parseInt(dims.substring(xIdx + 1).trim());
                        } catch (NumberFormatException e) {
                            FabLogger.warn("CommandBoardConfig: bad layout '" + line + "' in [" + name + "]");
                            cols = rows = 0;
                        }
                    }
                }
                continue;
            }

            // "label"|"code"|"label"|"code"||size|size
            if (line.startsWith("\"") && buttons != null) {
                Button b = parseButtonLine(line);
                if (b != null) {
                    buttons.add(b);
                }
            }
        }
        addBoard(out, name, cols, rows, buttons);
    }

    /**
     * Adds a finished board. ← NEW: boards with no buttons are skipped, and a missing or
     * bad LAYOUT becomes "7 columns, as many rows as needed" instead of a 0x0 grid.
     */
    private static void addBoard(@NonNull List<Board> out, @Nullable String name, int cols, int rows,
                                 @Nullable List<Button> buttons) {
        if (name == null || buttons == null || buttons.isEmpty()) {
            return;
        }
        if (cols <= 0) {
            cols = Math.min(DEF_COLS, buttons.size());
            rows = 0;
        }
        if (rows <= 0) {
            rows = (buttons.size() + cols - 1) / cols;
        }
        out.add(new Board(name, cols, rows, buttons));
    }

    /** The board with this name (case-insensitive), or null. */
    @Nullable
    public static Board findBoard(@NonNull List<Board> boards, @NonNull String name) {
        for (Board b : boards) {
            if (b.name.equalsIgnoreCase(name.trim())) {
                return b;
            }
        }
        return null;
    }

    /**
     * ← NEW: what fab.ini's "commandboard" setting picks.
     *   null / "on"  → the first board in the file
     *   "off"        → null (feature off)
     *   a name       → that board, or the first board if there's no such name (logged)
     * Also null if the file has no boards.
     */
    @Nullable
    public static Board choose(@NonNull List<Board> boards, @Nullable String setting) {
        if (boards.isEmpty()) {
            return null;
        }
        if (setting == null || setting.trim().isEmpty() || setting.trim().equalsIgnoreCase("on")) {
            return boards.get(0);
        }
        if (setting.trim().equalsIgnoreCase("off")) {
            return null;
        }
        Board b = findBoard(boards, setting);
        if (b == null) {
            FabLogger.warn("CommandBoardConfig: no board [" + setting + "] in " + INI_NAME + "; using [" + boards.get(0).name + "]");
            return boards.get(0);
        }
        return b;
    }

    // ------------------------------------------------------------------
    // Line parsing
    // ------------------------------------------------------------------

    /** ← NEW: what a button does. TEXT = type the code (and Enter if it ends in /n). */
    public enum Action {TEXT, PREVIOUS, NEXT, ENTER}

    /** ← NEW: the special action for a code ("previous", "next", "enter", any case), or TEXT. */
    @NonNull
    static Action actionOf(@NonNull String code) {
        String c = code.trim();   // trimmed only here: "next " (with a space) is still the word to type
        if (!c.equals(code)) {
            return Action.TEXT;
        }
        if (c.equalsIgnoreCase("previous")) {
            return Action.PREVIOUS;
        } else if (c.equalsIgnoreCase("next")) {
            return Action.NEXT;
        } else if (c.equalsIgnoreCase("enter")) {
            return Action.ENTER;
        }
        return Action.TEXT;
    }

    /** One button line, or null if it has fewer than 2 fields (no tap code). */
    @Nullable
    static Button parseButtonLine(@NonNull String line) {
        List<String> f = splitPipeFields(line);
        if (f.size() < 2 || f.get(1).isEmpty()) {   // ← was < 4: a tap-only button ("look"|"look/n") is fine
            return null;
        }
        return new Button(f.get(0), f.get(1),
                f.size() > 2 ? f.get(2) : "",
                f.size() > 3 ? f.get(3) : "",
                size(f, 5),
                size(f, 6));
    }

    /** Field i as a text size in sp, clamped; 0 (use the layout's default) if absent, empty or not a number. */
    private static int size(@NonNull List<String> f, int i) {
        if (f.size() <= i || f.get(i).isEmpty()) {
            return 0;
        }
        try {
            return Math.max(MIN_SP, Math.min(MAX_SP, Integer.parseInt(f.get(i))));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /**
     * Splits a pipe-delimited line, respecting quotes.
     * "give"|"give "|"take"|"take "||14|10 → [give, "give ", take, "take ", "", 14, 10]
     *
     * ← CHANGED: each field is trimmed OUTSIDE its quotes only. The old version trimmed after
     * removing the quotes, so "give " became "give" and tapping give then typing "lamp" sent
     * "givelamp".
     */
    @NonNull
    static List<String> splitPipeFields(@NonNull String line) {
        List<String> fields = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        boolean inQuotes = false;
        for (int i = 0; i < line.length(); i++) {
            char ch = line.charAt(i);
            if (ch == '"') {
                inQuotes = !inQuotes;
                cur.append(ch);              // keep quotes for now; unquote() removes them
            } else if (ch == '|' && !inQuotes) {
                fields.add(unquote(cur.toString()));
                cur.setLength(0);
            } else {
                cur.append(ch);
            }
        }
        fields.add(unquote(cur.toString()));
        return fields;
    }

    /** Trims the raw field, then removes one pair of surrounding quotes, keeping what's inside as is. */
    @NonNull
    private static String unquote(@NonNull String raw) {
        String s = raw.trim();
        if (s.length() >= 2 && s.charAt(0) == '"' && s.charAt(s.length() - 1) == '"') {
            return s.substring(1, s.length() - 1);
        }
        return s.replace("\"", "");   // unbalanced / no quotes: bare text
    }

    /** Position of the first ';' or '#' outside quotes, or -1. */
    private static int indexOfComment(@NonNull String line) {
        boolean inQuotes = false;
        for (int i = 0; i < line.length(); i++) {
            char ch = line.charAt(i);
            if (ch == '"') {
                inQuotes = !inQuotes;
            } else if (!inQuotes && (ch == ';' || ch == '#')) {
                return i;
            }
        }
        return -1;
    }
}
