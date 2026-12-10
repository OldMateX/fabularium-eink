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

import java.io.File;
import java.util.Locale;

/**
 * NEW: keeps the [stats] of GameData/&lt;game&gt;/info.ini up to date while a game runs:
 * play time, times played, last played, turns, score, maximum score and rank.
 *
 * Play time counts only while the game screen is showing (start() on resume, stop() on
 * pause). Score / turns / maximum come from the status line (onStatusText) and from the
 * game's reply to SCORE (onStoryText), both read by ScoreParser. Values only ever change
 * when the game prints something new, and the file is only rewritten when a value changed
 * (and at most every SAVE_INTERVAL_MS while playing, plus always on stop()).
 *
 * Only [stats] is touched: it re-reads the file before saving so edits the user made to
 * [metadata] (or the library wrote meanwhile) are kept.
 *
 * Plain Java (no Android classes); the clock is passed in so it can be tested on a PC.
 */
public final class PlayStats {

    private static final long SAVE_INTERVAL_MS = 30_000L;
    /** How often (while playing) a row is written to statistics.sqlite3: every few minutes is plenty. */
    static final long RECORD_INTERVAL_MS = 5 * 60_000L;
    /** Every this many records (about half an hour) the score is also logged as a score_sample. */
    static final int SAMPLE_EVERY = 6;
    /** No input for this long (the game just sits there) = the player left: the session ends at the last input. */
    static final long IDLE_CAP_MS = 5 * 60_000L;

    /** One look at the numbers, for the statistics database (see StatsDb). Seconds are Unix seconds. */
    public static final class Snapshot {
        public long sessionStartSec, sessionSeconds, totalSeconds, timesPlayed, lastOpenSec;
        @Nullable
        public Integer score, highScore, maxScore, turns;
        @Nullable
        public String rank;
        /** Also log a score_sample row (when a score is known). */
        public boolean sample;
        /** The session has ended (the game left the screen, or the player went idle). */
        public boolean ended;
    }

    /** Receives a Snapshot every few minutes while playing and when the game leaves the screen. Must never throw. */
    public interface Sink {
        void record(@NonNull Snapshot s);
    }

    @NonNull
    private final File mFile;
    @NonNull
    private final String mGameName;

    private long mPlaySeconds;          // total, as saved
    private long mTimesPlayed;
    private long mSessionStartMs = -1;  // -1 = not running
    private long mSessionStartWallMs;
    private long mLastRecordMs;
    private long mLastActivityMs;       // when the game last waited for the player (each turn)
    private int mRecords;
    @Nullable
    private Sink mSink;
    @Nullable
    private Integer mHighScore;         // best score of any playthrough
    private long mLastSaveMs;
    private boolean mDirty;

    @Nullable
    private Integer mScore, mMaxScore, mTurns;
    @Nullable
    private String mRank;
    @Nullable
    private Integer mStatusNumber;           // the unlabelled number at the end of the status line, last seen
    private boolean mStatusNumberIsScore;    // a reply to SCORE has shown that number is the score (this session)

    public PlayStats(@NonNull File infoFile, @NonNull String gameName) {
        mFile = infoFile;
        mGameName = gameName;
        GameInfoFile g = GameInfoFile.load(infoFile);
        mPlaySeconds = Math.max(0, g.getLong(GameInfoFile.STATS, "playtime_seconds", 0));
        mTimesPlayed = Math.max(0, g.getLong(GameInfoFile.STATS, "times_played", 0));
        mScore = intOrNull(g, "score");
        mHighScore = intOrNull(g, "high_score");
        if (mScore != null && (mHighScore == null || mScore > mHighScore)) {
            mHighScore = mScore;
        }
        mMaxScore = intOrNull(g, "max_score");
        mTurns = intOrNull(g, "turns");
        String rank = g.get(GameInfoFile.STATS, "rank");
        mRank = (rank == null || rank.isEmpty()) ? null : rank;
    }

    /** The game screen came to the front. Safe to call twice. */
    public synchronized void start(long nowMs) {
        start(nowMs, System.currentTimeMillis());
    }

    /** As start(nowMs), with the wall-clock time the session began (for the statistics database). */
    public synchronized void start(long nowMs, long wallClockMs) {
        if (mSessionStartMs < 0) {
            mSessionStartMs = nowMs;
            mSessionStartWallMs = wallClockMs;
            mLastSaveMs = nowMs;
            mLastRecordMs = nowMs;
            mLastActivityMs = nowMs;
            mRecords = 0;
            record(0, wallClockMs, false, false);   // the row exists from the start: a crash keeps the session (and its start)
        }
    }

    /** Called each turn: if the player was away for IDLE_CAP_MS, the old session ends at the last input and a new one starts now. */
    private void noteActivity(long nowMs, long wallClockMs) {
        if (mSessionStartMs < 0) {
            return;
        }
        if (nowMs - mLastActivityMs > IDLE_CAP_MS) {
            long endMs = mLastActivityMs;
            long endWall = wallClockMs - (nowMs - endMs);
            long seconds = Math.max(0, (endMs - mSessionStartMs) / 1000);
            mPlaySeconds += seconds;
            mSessionStartMs = -1;
            mDirty = true;
            save(endWall);
            record(seconds, endWall, true, true);
            start(nowMs, wallClockMs);
        }
        mLastActivityMs = nowMs;
    }

    /** Where to also record sessions and score samples (statistics.sqlite3); null for none. */
    public synchronized void setSink(@Nullable Sink sink) {
        mSink = sink;
    }

    /** Call once per play session (game launch), not on every resume. */
    public synchronized void countNewSession() {
        mTimesPlayed++;
        mDirty = true;
    }

    /** The game screen went to the background / closed: adds the time and saves. */
    public synchronized void stop(long nowMs, long wallClockMs) {
        boolean ran = mSessionStartMs >= 0;
        long sessionSeconds = 0;
        if (ran) {
            // asleep with the game open: the time after the last input doesn't count
            long endMs = (nowMs - mLastActivityMs > IDLE_CAP_MS) ? mLastActivityMs : nowMs;
            wallClockMs -= (nowMs - endMs);
            sessionSeconds = Math.max(0, (endMs - mSessionStartMs) / 1000);
            mPlaySeconds += sessionSeconds;
            mSessionStartMs = -1;
            mDirty = true;
        }
        save(wallClockMs);
        if (ran) {
            record(sessionSeconds, wallClockMs, true, true);   // the closing row of this session (+ a score sample)
        }
    }

    /** Sends the numbers to the sink (if any): this session so far, and the totals. */
    private void record(long sessionSeconds, long wallClockMs, boolean sample, boolean ended) {
        Sink sink = mSink;
        if (sink == null) {
            return;
        }
        Snapshot s = new Snapshot();
        s.sessionStartSec = mSessionStartWallMs / 1000;
        s.sessionSeconds = sessionSeconds;
        // mPlaySeconds already includes the session once it has stopped; while running it does not
        s.totalSeconds = mPlaySeconds + (mSessionStartMs >= 0 ? sessionSeconds : 0);
        s.timesPlayed = mTimesPlayed;
        s.lastOpenSec = wallClockMs / 1000;
        s.score = mScore;
        s.highScore = mHighScore;
        s.maxScore = mMaxScore;
        s.turns = mTurns;
        s.rank = mRank;
        s.sample = sample;
        s.ended = ended;
        try {
            sink.record(s);
        } catch (Throwable ignored) {
            // statistics must never break the game
        }
    }

    /** While playing: every RECORD_INTERVAL_MS write a row; every SAMPLE_EVERY-th one also logs the score. */
    private void maybeRecord(long nowMs, long wallClockMs) {
        if (mSink != null && mSessionStartMs >= 0 && nowMs - mLastRecordMs >= RECORD_INTERVAL_MS) {
            mLastRecordMs = nowMs;
            mRecords++;
            record(Math.max(0, (nowMs - mSessionStartMs) / 1000), wallClockMs, mRecords % SAMPLE_EVERY == 0, false);
        }
    }

    /** Text of the status line (all rows of the text grid, joined with \n). */
    public synchronized void onStatusText(@Nullable String text, long nowMs, long wallClockMs) {
        noteActivity(nowMs, wallClockMs);
        ScoreParser.Result r = ScoreParser.parseStatus(text);
        mStatusNumber = r.trailing;
        if (mStatusNumberIsScore && r.score == null && r.trailing != null) {
            r.score = r.trailing;   // a status line like "Gnome Room      6", known to be the score
        }
        apply(r, false);
        maybeSave(nowMs, wallClockMs);
    }

    /** New story text; looked at for a reply to SCORE. */
    public synchronized void onStoryText(@Nullable String text, long nowMs, long wallClockMs) {
        noteActivity(nowMs, wallClockMs);
        ScoreParser.Result r = ScoreParser.parseReply(text);
        // If the unlabelled number on the status line equals the score the game just reported (and isn't just the
        // turn count), the status line shows the score: follow it from now on, so the score stays current without
        // the player typing SCORE.
        if (r.score != null && mStatusNumber != null && mStatusNumber.equals(r.score)
                && (r.turns == null || !r.turns.equals(mStatusNumber) || r.score == 0)) {
            mStatusNumberIsScore = true;
        }
        apply(r, true);
        // Arthur tells you each time you earn or lose quest points: keep the running total between SCORE replies
        // (a SCORE reply, handled above, sets it exactly; the game starts at 0)
        if (r.score == null) {
            Integer change = ScoreParser.questChange(text);
            if (change != null && change != 0) {
                mScore = Math.max(0, (mScore == null ? 0 : mScore) + change);
                if (mHighScore == null || mScore > mHighScore) {
                    mHighScore = mScore;
                }
                if (mMaxScore == null) {
                    mMaxScore = ScoreParser.QUEST_MAX;
                }
                mDirty = true;
            }
        }
        maybeSave(nowMs, wallClockMs);
    }

    private void apply(@NonNull ScoreParser.Result r, boolean fromReply) {
        if (r.isEmpty()) {
            return;
        }
        if (r.score != null && !r.score.equals(mScore)) {
            mScore = r.score;
            mDirty = true;
        }
        if (mScore != null && (mHighScore == null || mScore > mHighScore)) {
            mHighScore = mScore;   // the best of any playthrough: it stays when a new playthrough starts again from 0
            mDirty = true;
        }
        // A maximum is only known from some status lines / replies: never erase a known one
        if (r.maxScore != null && !r.maxScore.equals(mMaxScore)) {
            mMaxScore = r.maxScore;
            mDirty = true;
        }
        if (r.turns != null && !r.turns.equals(mTurns)) {
            mTurns = r.turns;
            mDirty = true;
        }
        // The rank only appears in the reply; it changes as the score does
        if (fromReply && r.rank != null && !r.rank.equals(mRank)) {
            mRank = r.rank;
            mDirty = true;
        }
    }

    private void maybeSave(long nowMs, long wallClockMs) {
        if (mDirty && nowMs - mLastSaveMs >= SAVE_INTERVAL_MS) {
            save(wallClockMs);
            mLastSaveMs = nowMs;
        }
        maybeRecord(nowMs, wallClockMs);
    }

    /** Writes [stats] now (if anything changed). */
    public synchronized void save(long wallClockMs) {
        if (!mDirty) {
            return;
        }
        GameInfoFile g = GameInfoFile.load(mFile);   // keep whatever else is in the file
        g.set(GameInfoFile.STATS, "playtime", formatDuration(mPlaySeconds));
        g.set(GameInfoFile.STATS, "playtime_seconds", String.valueOf(mPlaySeconds));
        g.set(GameInfoFile.STATS, "times_played", String.valueOf(mTimesPlayed));
        g.set(GameInfoFile.STATS, "last_played", formatDate(wallClockMs));
        setOrRemove(g, "turns", mTurns);
        setOrRemove(g, "score", mScore);
        setOrRemove(g, "high_score", mHighScore);
        setOrRemove(g, "max_score", mMaxScore);
        if (mRank != null) {
            g.set(GameInfoFile.STATS, "rank", mRank);
        } else {
            g.remove(GameInfoFile.STATS, "rank");
        }
        if (g.save(mFile, mGameName)) {
            mDirty = false;
        }
    }

    // --- display helpers (also used by the Info pop-up) -----------------------

    /** 3725 → "1h 2m", 125 → "2m", 40 → "under a minute". */
    @NonNull
    public static String formatDuration(long seconds) {
        long m = seconds / 60;
        long h = m / 60;
        m %= 60;
        if (h > 0) {
            return h + "h " + m + "m";
        }
        return (m > 0) ? m + "m" : "under a minute";
    }

    /** Local date and time, e.g. "2026-12-02 08:39". */
    @NonNull
    static String formatDate(long ms) {
        return new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(new java.util.Date(ms));
    }

    private static void setOrRemove(@NonNull GameInfoFile g, @NonNull String key, @Nullable Integer v) {
        if (v != null) {
            g.set(GameInfoFile.STATS, key, String.valueOf(v));
        } else {
            g.remove(GameInfoFile.STATS, key);
        }
    }

    @Nullable
    private static Integer intOrNull(@NonNull GameInfoFile g, @NonNull String key) {
        String v = g.get(GameInfoFile.STATS, key);
        if (v == null || v.isEmpty()) {
            return null;
        }
        try {
            return Integer.valueOf(v.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
