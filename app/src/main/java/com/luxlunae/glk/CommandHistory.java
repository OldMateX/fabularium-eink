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

package com.luxlunae.glk;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * NEW: command history, like Gargoyle and most interpreters. While the game is waiting
 * for a command, the Up arrow brings back the previous command and Down goes forward
 * again. Going past the newest entry restores whatever you'd half-typed before pressing Up.
 *
 * Fed by GLKTextBufferV.sendKey(): every command you send with Return is remembered
 * (typed, swiped or from the command board). Blank lines and an immediate repeat of the
 * last command aren't stored twice. Holds the last MAX commands.
 *
 * One history per game: GLKActivity calls reset() when a game starts. It isn't saved,
 * so it starts empty each time you open a game (same as Gargoyle).
 *
 * Plain Java (no Android classes), so it can be tested on a PC. Only touched on the UI thread.
 */
public final class CommandHistory {

    /** How many commands to remember. */
    public static final int MAX = 100;

    private static final List<String> sCommands = new ArrayList<>();
    /** Position while browsing: 0..size-1 = an old command, size = back at the line being typed. */
    private static int sPos = 0;
    /** What was on the input line when you first pressed Up, restored when you come back down. */
    @NonNull
    private static String sDraft = "";

    private CommandHistory() {
    }

    /** Forget everything (a new game is starting). */
    public static void reset() {
        sCommands.clear();
        sPos = 0;
        sDraft = "";
    }

    /** ← NEW: true while autosave types its command, which the player shouldn't see in history. */
    private static boolean sPaused;

    public static void setPaused(boolean paused) {
        sPaused = paused;
    }

    /** Remember a command that was just sent with Return, and stop browsing. */
    public static void add(@Nullable String cmd) {
        if (sPaused) {
            return;
        }
        if (cmd != null && !cmd.trim().isEmpty()) {
            int n = sCommands.size();
            if (n == 0 || !sCommands.get(n - 1).equals(cmd)) {   // "look", "look" → stored once
                sCommands.add(cmd);
                if (sCommands.size() > MAX) {
                    sCommands.remove(0);
                }
            }
        }
        sPos = sCommands.size();
        sDraft = "";
    }

    /**
     * Up arrow. @param current what's on the input line now (kept as the draft the first time).
     * @return the older command to show, or null if there's nothing older (leave the line alone).
     */
    @Nullable
    public static String older(@NonNull String current) {
        if (sCommands.isEmpty() || sPos == 0) {
            return null;
        }
        if (sPos >= sCommands.size()) {
            sPos = sCommands.size();
            sDraft = current;   // leaving the line being typed: keep it for later
        }
        sPos--;
        return sCommands.get(sPos);
    }

    /**
     * Down arrow.
     * @return the newer command to show, the saved draft once you're past the newest,
     *         or null if you're already at the line being typed (leave it alone).
     */
    @Nullable
    public static String newer() {
        if (sPos >= sCommands.size()) {
            return null;
        }
        sPos++;
        return (sPos == sCommands.size()) ? sDraft : sCommands.get(sPos);
    }
}
