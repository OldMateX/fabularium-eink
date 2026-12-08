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

package com.luxlunae.fabularium.play;

import android.content.Context;
import android.text.SpannableStringBuilder;
import android.graphics.Typeface;
import android.text.Spanned;
import android.text.style.RelativeSizeSpan;
import android.text.style.StyleSpan;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.luxlunae.glk.GLKConstants;
import com.luxlunae.glk.model.GameInfoFile;
import com.luxlunae.glk.model.PlayStats;

import java.io.File;
import java.io.IOException;

/**
 * NEW: connects the library's metadata (the IFictionRecord in the database) to each
 * game's GameData/&lt;game file&gt;/info.ini (see GameInfoFile).
 *
 *   write()     database → file    (when metadata is first scanned, edited, or downloaded)
 *   readBack()  file → record       (library refresh, and when you open a game's Info):
 *                                   edits made to [metadata] in the file win; the caller
 *                                   then saves the record to the database.
 *   appendStats()                   adds the [stats] to the Info pop-up.
 *
 * Every method swallows I/O problems (no permission, card removed): the info file is a
 * convenience and must never stop the library or a game from working.
 */
final class GameInfoSync {

    /** [metadata] keys, in file order. */
    private static final String[] KEYS = {"title", "author", "headline", "genre", "first_published", "language", "series", "description"};

    /** Extra [metadata] key that only lives in info.ini (not in the library database). */
    static final String ESTIMATED_MINUTES = "estimated_minutes";

    private GameInfoSync() {
    }

    /** GameData/&lt;game file name, lower case&gt;/info.ini (same folder rule as cover.png); null if GameData is unreachable. */
    @Nullable
    static File infoFile(@NonNull Context c, @NonNull IFictionRecord ifr) {
        if (ifr.file_path == null) {
            return null;
        }
        try {
            return new File(GLKConstants.getDir(c, GLKConstants.SUBDIR.GAMEDATA) + "/"
                    + new File(ifr.file_path).getName().toLowerCase() + "/", GameInfoFile.FILE_NAME);
        } catch (IOException | SecurityException e) {
            return null;
        }
    }

    /**
     * Writes the record into info.ini. overwrite=false only fills in what the file doesn't
     * have yet (so a user's edit survives a refresh); true replaces the [metadata] (after
     * the metadata was edited in the app or downloaded).
     */
    static void write(@NonNull Context c, @NonNull IFictionRecord ifr, boolean overwrite) {
        try {
            File f = infoFile(c, ifr);
            if (f == null) {
                return;
            }
            GameInfoFile g = GameInfoFile.load(f);
            String[] vals = values(ifr);
            boolean changed = !f.isFile();
            for (int i = 0; i < KEYS.length; i++) {
                if (overwrite || !g.has(GameInfoFile.METADATA, KEYS[i])) {
                    String old = g.get(GameInfoFile.METADATA, KEYS[i]);
                    String now = vals[i] == null ? "" : vals[i].trim();
                    if (!now.equals(old)) {
                        g.set(GameInfoFile.METADATA, KEYS[i], now);
                        changed = true;
                    }
                }
            }
            // Not stored in the library: a rough total play time (in minutes) you can type in; Readblio
            // uses it for "about N min left" and a progress bar. Only added if missing, never overwritten.
            if (!g.has(GameInfoFile.METADATA, ESTIMATED_MINUTES)) {
                g.set(GameInfoFile.METADATA, ESTIMATED_MINUTES, "");
                changed = true;
            }
            // [game]: reference only
            String ifid = (ifr.ifids != null && ifr.ifids.length > 0) ? ifr.ifids[0] : "";
            if (!ifid.equals(g.get(GameInfoFile.GAME, "ifid"))
                    || !String.valueOf(ifr.format).equals(g.get(GameInfoFile.GAME, "format"))) {
                g.set(GameInfoFile.GAME, "ifid", ifid);
                g.set(GameInfoFile.GAME, "format", String.valueOf(ifr.format));
                g.set(GameInfoFile.GAME, "file", new File(ifr.file_path).getName());
                changed = true;
            }
            if (changed) {
                g.save(f, new File(ifr.file_path).getName());
            }
        } catch (RuntimeException ignored) {
            // never let the info file break the library
        }
    }

    /**
     * False if info.ini names a different IFID: another game with the same file name shares
     * this folder, so a game new to the database mustn't take its metadata. A file with no
     * IFID (e.g. written by hand) counts as this game's.
     */
    static boolean isForGame(@NonNull Context c, @NonNull IFictionRecord ifr) {
        try {
            File f = infoFile(c, ifr);
            if (f == null || !f.isFile()) {
                return false;
            }
            String ifid = GameInfoFile.load(f).get(GameInfoFile.GAME, "ifid");
            if (ifid == null || ifid.isEmpty() || ifr.ifids == null) {
                return true;
            }
            for (String s : ifr.ifids) {
                if (ifid.equalsIgnoreCase(s)) {
                    return true;
                }
            }
            return false;
        } catch (RuntimeException e) {
            return false;
        }
    }

    /**
     * Copies edited [metadata] values from info.ini into ifr. Keys missing from the file
     * are left alone; an empty value means "unknown" (null) - except the title, which
     * can't be blank. Returns true if anything changed (caller saves ifr to the database).
     */
    static boolean readBack(@NonNull Context c, @NonNull IFictionRecord ifr) {
        try {
            File f = infoFile(c, ifr);
            if (f == null || !f.isFile()) {
                return false;
            }
            GameInfoFile g = GameInfoFile.load(f);
            boolean changed = false;
            String[] cur = values(ifr);
            for (int i = 0; i < KEYS.length; i++) {
                String v = g.get(GameInfoFile.METADATA, KEYS[i]);
                if (v == null) {
                    continue;
                }
                v = v.trim();
                if (KEYS[i].equals("title") && v.isEmpty()) {
                    continue;
                }
                String now = cur[i] == null ? "" : cur[i].trim();
                if (!v.equals(now)) {
                    set(ifr, KEYS[i], v.isEmpty() ? null : v);
                    changed = true;
                }
            }
            return changed;
        } catch (RuntimeException e) {
            return false;
        }
    }

    /** Adds "Play stats" (time, turns, score, rank) to the Info pop-up, if the game has been played. */
    static void appendStats(@NonNull Context c, @NonNull IFictionRecord ifr, @NonNull SpannableStringBuilder sb) {
        try {
            File f = infoFile(c, ifr);
            if (f == null || !f.isFile()) {
                return;
            }
            GameInfoFile g = GameInfoFile.load(f);
            long secs = g.getLong(GameInfoFile.STATS, "playtime_seconds", 0);
            String score = g.get(GameInfoFile.STATS, "score");
            String turns = g.get(GameInfoFile.STATS, "turns");
            long times = g.getLong(GameInfoFile.STATS, "times_played", 0);
            if (secs <= 0 && times <= 0 && score == null && turns == null) {
                return;   // never played
            }
            int start = sb.length();
            sb.append("\n\nPlay stats\n");
            sb.setSpan(new RelativeSizeSpan(1.1f), start + 2, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            sb.setSpan(new StyleSpan(Typeface.BOLD), start + 2, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            sb.append("Play time:   ").append(PlayStats.formatDuration(secs));
            if (times > 0) {
                sb.append("  (").append(String.valueOf(times)).append(times == 1 ? " session)" : " sessions)");
            }
            if (turns != null && !turns.isEmpty()) {
                sb.append("\nTurns:       ").append(turns);
            }
            if (score != null && !score.isEmpty()) {
                String max = g.get(GameInfoFile.STATS, "max_score");
                sb.append("\nScore:       ").append(score);
                if (max != null && !max.isEmpty()) {
                    sb.append(" out of ").append(max);
                }
            }
            String rank = g.get(GameInfoFile.STATS, "rank");
            if (rank != null && !rank.isEmpty()) {
                sb.append("\nRank:        ").append(rank);
            }
            String last = g.get(GameInfoFile.STATS, "last_played");
            if (last != null && !last.isEmpty()) {
                sb.append("\nLast played: ").append(last);
            }
        } catch (RuntimeException ignored) {
        }
    }

    // ------------------------------------------------------------------

    @NonNull
    private static String[] values(@NonNull IFictionRecord r) {
        return new String[]{r.title, r.author, r.headline, r.genre, r.firstpublished, r.language, r.series, r.description};
    }

    private static void set(@NonNull IFictionRecord r, @NonNull String key, @Nullable String v) {
        switch (key) {
            case "title": r.title = v; break;
            case "author": r.author = v; break;
            case "headline": r.headline = v; break;
            case "genre": r.genre = v; break;
            case "first_published": r.firstpublished = v; break;
            case "language": r.language = v; break;
            case "series": r.series = v; break;
            case "description": r.description = v; break;
            default: break;
        }
    }
}
