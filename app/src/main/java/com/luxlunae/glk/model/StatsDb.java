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

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.File;

/**
 * NEW: statistics.sqlite3, in the Fabularium folder (next to fab.ini, above GameData). Shaped like KOReader's
 * statistics.sqlite3 so a tracker can read both the same way. Written by Fabularium (any of its processes; writes
 * are rare), only read by others. info.ini keeps the same numbers in a readable form for troubleshooting.
 *
 * <pre>
 * game          one row per game, keyed by ifid: title, authors, headline, series, language, file,
 *               estimated_minutes, total_play_time (seconds), times_played, last_open (Unix s), score (this
 *               playthrough), high_score (best of any), max_score (the most there is), rank, turns
 * play_session  one row per time the game screen was in front: id_game, start_time (Unix s), duration (s),
 *               turns and score at the end
 * score_sample  the score (and rank, turns) over time: a row when a session ends, and about every half hour inside a long one
 * finished_at   (game) when the game was finished, Unix s: copied from info.ini [stats] finished_at ("yyyy-MM-dd HH:mm") if present
 * </pre>
 * Times are Unix seconds, like KOReader's. The schema carries a version (user_version) from day one.
 */
public final class StatsDb implements PlayStats.Sink {

    public static final String FILE_NAME = "statistics.sqlite3";
    private static final int VERSION = 2;

    /** The widget / tracker app that wants to hear about it (Tale Tally). */
    public static final String STATS_LISTENER_PACKAGE = "io.github.oldmatex.taletally";
    /** Sent to {@link #STATS_LISTENER_PACKAGE} (explicitly, so its manifest receiver gets it too) when a play session ends. Extra "ifid". */
    public static final String ACTION_STATS_UPDATED = "io.github.oldmatex.fabularium.eink.action.STATS_UPDATED";
    /** Send this to Fabularium (explicitly, setPackage) to bring the database up to date from every game's info.ini. */
    public static final String ACTION_REFRESH_STATS = "io.github.oldmatex.fabularium.eink.action.REFRESH_STATS";

    @NonNull
    private final Context mContext;
    @NonNull
    private final File mDbFile;
    @NonNull
    private final File mInfoFile;
    @NonNull
    private final String mGameName;

    public StatsDb(@NonNull Context context, @NonNull File rootDir, @NonNull File infoFile, @NonNull String gameName) {
        mContext = context.getApplicationContext();
        mDbFile = new File(rootDir, FILE_NAME);
        mInfoFile = infoFile;
        mGameName = gameName;
    }

    private static final class Helper extends SQLiteOpenHelper {
        Helper(Context c, File f) {
            super(c, f.getAbsolutePath(), null, VERSION);
        }

        @Override
        public void onCreate(SQLiteDatabase db) {
            for (String sql : SCHEMA) {
                db.execSQL(sql);
            }
        }

        @Override
        public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
            // only ever add columns / tables
            if (oldVersion < 2) {
                db.execSQL("ALTER TABLE game ADD COLUMN finished_at integer");
                db.execSQL("ALTER TABLE score_sample ADD COLUMN rank text");
            }
        }
    }

    /** The version-1 tables (also what the tests/tools run). */
    static final String[] SCHEMA = {
            "CREATE TABLE game (" +
                    "id integer PRIMARY KEY autoincrement, " +
                    "ifid text NOT NULL UNIQUE, " +
                    "title text, authors text, headline text, series text, language text, file text, " +
                    "estimated_minutes integer, " +
                    "total_play_time integer NOT NULL DEFAULT 0, " +
                    "times_played integer NOT NULL DEFAULT 0, " +
                    "last_open integer NOT NULL DEFAULT 0, " +
                    "score integer, high_score integer, max_score integer, rank text, turns integer, " +
                    "finished_at integer)",
            "CREATE TABLE play_session (" +
                    "id integer PRIMARY KEY autoincrement, " +
                    "id_game integer NOT NULL, " +
                    "start_time integer NOT NULL DEFAULT 0, " +
                    "duration integer NOT NULL DEFAULT 0, " +
                    "turns integer, score integer, " +
                    "UNIQUE (id_game, start_time), " +
                    "FOREIGN KEY(id_game) REFERENCES game(id))",
            "CREATE INDEX play_session_start_time ON play_session(start_time)",
            "CREATE TABLE score_sample (" +
                    "id_game integer NOT NULL, " +
                    "id_session integer, " +
                    "time integer NOT NULL, " +
                    "score integer NOT NULL, max_score integer, turns integer, rank text, " +
                    "UNIQUE (id_game, time), " +
                    "FOREIGN KEY(id_game) REFERENCES game(id))",
            "CREATE INDEX score_sample_time ON score_sample(time)"
    };

    @Override
    public void record(@NonNull PlayStats.Snapshot s) {
        SQLiteDatabase db = null;
        try {
            db = new Helper(mContext, mDbFile).getWritableDatabase();
            db.beginTransaction();
            try {
                long gameId = upsertGame(db, s);
                long sessionId = upsertSession(db, gameId, s);
                if (s.sample && s.score != null) {
                    ContentValues v = new ContentValues();
                    v.put("id_game", gameId);
                    v.put("id_session", sessionId);
                    v.put("time", s.lastOpenSec);
                    v.put("score", s.score);
                    v.put("max_score", s.maxScore);
                    v.put("turns", s.turns);
                    v.put("rank", s.rank);
                    db.insertWithOnConflict("score_sample", null, v, SQLiteDatabase.CONFLICT_IGNORE);
                }
                db.setTransactionSuccessful();
            } finally {
                db.endTransaction();
            }
            if (s.ended) {
                notifyUpdated();
            }
        } catch (RuntimeException e) {
            // statistics must never break the game (locked file, full disk, ...): the next record() tries again
        } finally {
            if (db != null) {
                db.close();
            }
        }
    }

    private long upsertGame(@NonNull SQLiteDatabase db, @NonNull PlayStats.Snapshot s) {
        GameInfoFile info = GameInfoFile.load(mInfoFile);
        String ifid = clean(info.get(GameInfoFile.GAME, "ifid"));
        if (ifid == null) {
            ifid = "file:" + mGameName;
        }
        ContentValues v = new ContentValues();
        // what the user can edit in info.ini [metadata] is copied in each time (so edits reach the database)
        v.put("title", clean(info.get(GameInfoFile.METADATA, "title")));
        v.put("authors", clean(info.get(GameInfoFile.METADATA, "author")));
        v.put("headline", clean(info.get(GameInfoFile.METADATA, "headline")));
        v.put("series", clean(info.get(GameInfoFile.METADATA, "series")));
        v.put("language", clean(info.get(GameInfoFile.METADATA, "language")));
        v.put("file", clean(info.get(GameInfoFile.GAME, "file")));
        v.put("estimated_minutes", asInt(info.get(GameInfoFile.METADATA, "estimated_minutes")));
        v.put("total_play_time", s.totalSeconds);
        v.put("times_played", s.timesPlayed);
        v.put("last_open", s.lastOpenSec);
        v.put("score", s.score);
        v.put("max_score", s.maxScore);
        v.put("rank", s.rank);
        v.put("turns", s.turns);
        Long finished = parseDate(info.get(GameInfoFile.STATS, "finished_at"));
        if (finished != null) {
            v.put("finished_at", finished);
        }

        Long id = null;
        Integer oldHigh = null;
        try (Cursor c = db.rawQuery("SELECT id, high_score FROM game WHERE ifid = ?", new String[]{ifid})) {
            if (c.moveToFirst()) {
                id = c.getLong(0);
                oldHigh = c.isNull(1) ? null : c.getInt(1);
            }
        }
        Integer high = s.highScore;
        if (oldHigh != null && (high == null || oldHigh > high)) {
            high = oldHigh;   // never lower the best score
        }
        v.put("high_score", high);
        if (id == null) {
            v.put("ifid", ifid);
            return db.insertOrThrow("game", null, v);
        }
        db.update("game", v, "id = ?", new String[]{String.valueOf(id)});
        return id;
    }

    private long upsertSession(@NonNull SQLiteDatabase db, long gameId, @NonNull PlayStats.Snapshot s) {
        ContentValues v = new ContentValues();
        v.put("duration", s.sessionSeconds);
        v.put("turns", s.turns);
        v.put("score", s.score);
        String[] key = {String.valueOf(gameId), String.valueOf(s.sessionStartSec)};
        if (db.update("play_session", v, "id_game = ? AND start_time = ?", key) == 0) {
            v.put("id_game", gameId);
            v.put("start_time", s.sessionStartSec);
            return db.insertOrThrow("play_session", null, v);
        }
        try (Cursor c = db.rawQuery("SELECT id FROM play_session WHERE id_game = ? AND start_time = ?", key)) {
            return c.moveToFirst() ? c.getLong(0) : -1;
        }
    }

    private void notifyUpdated() {
        try {
            GameInfoFile info = GameInfoFile.load(mInfoFile);
            mContext.sendBroadcast(new android.content.Intent(ACTION_STATS_UPDATED)
                    .setPackage(STATS_LISTENER_PACKAGE)
                    .putExtra("ifid", info.get(GameInfoFile.GAME, "ifid")));
        } catch (RuntimeException ignored) {
            // nobody listening is fine
        }
    }

    @Nullable
    private static Long parseDate(@Nullable String s) {
        if (s == null || s.trim().isEmpty()) {
            return null;
        }
        try {
            java.util.Date d = new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.US).parse(s.trim());
            return d == null ? null : d.getTime() / 1000;
        } catch (java.text.ParseException e) {
            return null;
        }
    }

    /**
     * Brings the database up to date from the info.ini of every game in GameData, without playing: adds games that
     * aren't in it yet (with their saved totals), and copies the metadata you edited (title, headline, series, ...)
     * and finished_at into the rows that are. Totals of games already in the database are left alone (the database
     * is the record). Safe to run any time, from any thread; runs in the background when started with syncAllAsync.
     */
    public static void syncAll(@NonNull Context context) {
        SQLiteDatabase db = null;
        try {
            File root = new File(com.luxlunae.glk.GLKConstants.getDir(context, null));
            File data = new File(com.luxlunae.glk.GLKConstants.getDir(context, com.luxlunae.glk.GLKConstants.SUBDIR.GAMEDATA));
            File[] dirs = data.listFiles();
            if (dirs == null) {
                return;
            }
            db = new Helper(context.getApplicationContext(), new File(root, FILE_NAME)).getWritableDatabase();
            db.beginTransaction();
            try {
                for (File dir : dirs) {
                    File f = new File(dir, GameInfoFile.FILE_NAME);
                    if (dir.isDirectory() && f.isFile()) {
                        syncOne(db, GameInfoFile.load(f), dir.getName());
                    }
                }
                db.setTransactionSuccessful();
            } finally {
                db.endTransaction();
            }
        } catch (java.io.IOException | RuntimeException e) {
            // the next run tries again
        } finally {
            if (db != null) {
                db.close();
            }
        }
    }

    private static void syncOne(@NonNull SQLiteDatabase db, @NonNull GameInfoFile info, @NonNull String folderName) {
        String ifid = clean(info.get(GameInfoFile.GAME, "ifid"));
        if (ifid == null) {
            return;   // only games with a known id (the folder name isn't a safe key)
        }
        ContentValues v = new ContentValues();
        v.put("title", clean(info.get(GameInfoFile.METADATA, "title")));
        v.put("authors", clean(info.get(GameInfoFile.METADATA, "author")));
        v.put("headline", clean(info.get(GameInfoFile.METADATA, "headline")));
        v.put("series", clean(info.get(GameInfoFile.METADATA, "series")));
        v.put("language", clean(info.get(GameInfoFile.METADATA, "language")));
        v.put("file", clean(info.get(GameInfoFile.GAME, "file")));
        v.put("estimated_minutes", asInt(info.get(GameInfoFile.METADATA, "estimated_minutes")));
        Long finished = parseDate(info.get(GameInfoFile.STATS, "finished_at"));
        if (finished != null) {
            v.put("finished_at", finished);
        }
        Long id = null;
        try (Cursor c = db.rawQuery("SELECT id FROM game WHERE ifid = ?", new String[]{ifid})) {
            if (c.moveToFirst()) {
                id = c.getLong(0);
            }
        }
        if (id != null) {
            db.update("game", v, "id = ?", new String[]{String.valueOf(id)});
            return;
        }
        // a game not in the database yet: start it from the totals in its info.ini
        v.put("ifid", ifid);
        v.put("total_play_time", info.getLong(GameInfoFile.STATS, "playtime_seconds", 0));
        v.put("times_played", info.getLong(GameInfoFile.STATS, "times_played", 0));
        Long last = parseDate(info.get(GameInfoFile.STATS, "last_played"));
        v.put("last_open", last == null ? 0 : last);
        v.put("score", asInt(info.get(GameInfoFile.STATS, "score")));
        v.put("high_score", asInt(info.get(GameInfoFile.STATS, "high_score")));
        v.put("max_score", asInt(info.get(GameInfoFile.STATS, "max_score")));
        v.put("rank", clean(info.get(GameInfoFile.STATS, "rank")));
        v.put("turns", asInt(info.get(GameInfoFile.STATS, "turns")));
        db.insert("game", null, v);
    }

    /** syncAll on a background thread. */
    public static void syncAllAsync(@NonNull Context context) {
        final Context app = context.getApplicationContext();
        new Thread(() -> syncAll(app), "StatsDb-sync").start();
    }

    @Nullable
    private static String clean(@Nullable String s) {
        return (s == null || s.trim().isEmpty()) ? null : s.trim();
    }

    @Nullable
    private static Integer asInt(@Nullable String s) {
        try {
            return (s == null || s.trim().isEmpty()) ? null : Integer.valueOf(s.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
