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
 * score_sample  the score over time: a row when a session ends, and about every half hour inside a long one
 * </pre>
 * Times are Unix seconds, like KOReader's. The schema carries a version (user_version) from day one.
 */
public final class StatsDb implements PlayStats.Sink {

    public static final String FILE_NAME = "statistics.sqlite3";
    private static final int VERSION = 1;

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
            // version 1 is the first; later versions add steps here (only ever add columns / tables)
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
                    "score integer, high_score integer, max_score integer, rank text, turns integer)",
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
                    "score integer NOT NULL, max_score integer, turns integer, " +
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
                    db.insertWithOnConflict("score_sample", null, v, SQLiteDatabase.CONFLICT_IGNORE);
                }
                db.setTransactionSuccessful();
            } finally {
                db.endTransaction();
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
