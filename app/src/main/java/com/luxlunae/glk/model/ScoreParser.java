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

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * NEW: reads the score, maximum score, turns and rank out of what a game prints, for
 * the [stats] in GameData/&lt;game&gt;/info.ini (see PlayStats). Two sources:
 *
 * 1. The STATUS LINE (the text grid at the top): only LABELLED numbers are read,
 *      "Score: 25   Moves: 103"     "Score 5/100   Turns: 12"     "Turn 7"
 *    An unlabelled "25/103" is left alone: in some games that's score/turns, in others
 *    score/maximum, and guessing wrong would store nonsense.
 *
 * 2. The game's reply to SCORE (story text), e.g.
 *      "You have so far scored 0 out of a possible 30, in 4 turns, giving you the rank of
 *       a fumbling peasant."                                   (Inform; Savoir-Faire)
 *      "Your score is 35 (total of 350 points), in 81 moves. This gives you the rank of
 *       Amateur Adventurer."                                   (Infocom)
 *      "In 12 moves, you have achieved a score of 5 points out of a possible 100."  (TADS)
 *    The rank is what follows "rank of" / "title of" / "ranked as", up to the full stop,
 *    with a leading "a" / "an" dropped ("fumbling peasant"). Turns and rank are only looked
 *    for in the same line as the score and the line after, so a stray "3 moves" elsewhere
 *    in the text isn't taken as the turn count.
 *
 * Plain Java (no Android classes) so it can be tested on a PC.
 */
public final class ScoreParser {

    /** What was found. Fields the text didn't mention are null. */
    public static final class Result {
        @Nullable
        public Integer score;
        @Nullable
        public Integer maxScore;
        @Nullable
        public Integer turns;
        @Nullable
        public String rank;
        /**
         * Status line only: an UNLABELLED whole number at the right-hand end of a row, e.g. Lost Pig's
         * " Gnome Room          6". Not used on its own (it could be score, turns or the time): PlayStats
         * only trusts it once a reply to SCORE has shown that it is the score (see PlayStats.onStoryText).
         */
        @Nullable
        public Integer trailing;
        /** The line(s) of the score reply, as printed (null for the status line). */
        @Nullable
        public String reply;

        public boolean isEmpty() {
            return score == null && maxScore == null && turns == null && rank == null && trailing == null;
        }

        @Override
        public String toString() {
            return "score=" + score + " max=" + maxScore + " turns=" + turns + " rank=" + rank;
        }
    }

    // --- status line ---------------------------------------------------------

    /** "Score: 25", "Score 5/100", "Score: 5 of 100", "SCORE:-3". */
    private static final Pattern STATUS_SCORE = Pattern.compile(
            "(?i)\\bscore\\s*:?\\s*(-?\\d+)(?:\\s*(?:/|of|out\\s+of)\\s*(\\d+))?");
    /** "Moves: 103", "Turns: 12", "Turn 7", "MOVES:5". */
    private static final Pattern STATUS_TURNS = Pattern.compile(
            "(?i)\\b(?:moves?|turns?)\\s*:?\\s*(\\d+)\\b");

    /** A number after a gap of 2+ spaces at the end of a status row: "Gnome Room          6". */
    private static final Pattern STATUS_TRAILING = Pattern.compile(
            "(?m)\\S[^\\n]*?\\s{2,}(-?\\d+)[ \\t]*$");

    // --- score reply ---------------------------------------------------------

    /**
     * score and maximum:
     *   scored 0 out of a possible 30 | score is 35 (total of 350 points) |
     *   score of 5 points out of a possible 100 | score is 5 of a possible 100 |
     *   score is 12 out of a maximum of 50 | scored 3 points out of 10
     */
    private static final Pattern REPLY_SCORE_MAX = Pattern.compile(
            "(?i)\\b(?:scored|score\\s+is|score\\s+of|score\\s+was|score\\s*:)\\s*(-?\\d+)\\s*(?:points?)?\\s*,?\\s*\\(?\\s*"
                    + "(?:out\\s+of|of|total\\s+of)\\s+(?:a\\s+)?(?:possible|maximum(?:\\s+of)?|total\\s+of)?\\s*(\\d+)");
    /** "Grunk have 6 out of 7 so far." / "You have 3 points out of a possible 10 so far." */
    private static final Pattern REPLY_SCORE_SO_FAR = Pattern.compile(
            "(?i)\\b(-?\\d+)\\s+(?:points?\\s+)?out\\s+of\\s+(?:a\\s+possible\\s+)?(\\d+)(?:\\s+points?)?\\s+so\\s+far\\b");
    /**
     * score only, TADS wording: "You have achieved a score of 0 points out of a possible [picture] in 24 turns."
     * (In HTML TADS games the maximum can be a picture, so there is no number to read after "out of".)
     */
    private static final Pattern REPLY_SCORE_OF = Pattern.compile(
            "(?i)\\b(?:achieved\\s+)?(?:a\\s+)?score\\s+of\\s+(-?\\d+)\\b");
    /** score only: "Your score is 5." / "You have scored 10 points." */
    private static final Pattern REPLY_SCORE_ONLY = Pattern.compile(
            "(?i)\\b(?:your\\s+score\\s+is|you\\s+have\\s+(?:so\\s+far\\s+)?scored|you've\\s+scored|you\\s+scored)\\s+(-?\\d+)\\b");
    /** "in 4 turns", "in 81 moves", "In 12 moves," "in a total of 9 turns", "1 turn". */
    private static final Pattern REPLY_TURNS = Pattern.compile(
            "(?i)\\b(\\d+)\\s+(?:turns?|moves?)\\b");
    /** "the rank of a fumbling peasant." / "the title of Novice" / "ranked as Expert". */
    private static final Pattern REPLY_RANK = Pattern.compile(
            "(?i)\\b(?:rank(?:ing)?|title)\\s+of\\s+([^.!\\n]+)|\\branked\\s+(?:as\\s+)?([^.!\\n]+)");

    /**
     * Arthur: The Quest for Excalibur has four scores (chivalry, wisdom, experience, quest). Its SCORE reply is
     *   "You have three chivalry points, five wisdom points, one experience point, and twelve quest points."
     * (the game prints the numbers as WORDS: "one hundred and ten"; digits are read too).
     *   Not to be mixed up with its notices "[You have earned two quest points.]", which are changes, not totals.
     * Only the QUEST points count for progress (the game's own bars run 0 to 100, so 100 is the maximum).
     */
    private static final Pattern REPLY_QUEST = Pattern.compile(
            "(?i)\\byou\\s+have\\b(?!\\s+(?:earned|lost)\\b)[^.]*?\\bquest\\s+points?\\b");
    /** Arthur's rank: "...worthy of the rank of Earl." (ends at a full stop, comma, ! ? ; or the end of the line) */
    private static final Pattern ARTHUR_RANK = Pattern.compile("(?i)\\brank\\s+of\\s+([^.,!?;\\n]+)");
    /** The maximum for the quest points: the game's bars are percentages. */
    public static final int QUEST_MAX = 100;
    /** "[You have earned 2 chivalry points, 1 wisdom point, and 3 quest points.]" / "... earned 5 wisdom points and lost 1 chivalry point]" */
    private static final Pattern QUEST_NOTICE = Pattern.compile("(?i)\\[\\s*you\\s+have\\s+([^\\]]*)\\]");
    private static final int MAX_RANK_LENGTH = 80;   // anything longer is probably not a rank

    private ScoreParser() {
    }

    /** Score / max / turns from the status line text (rows joined with \n). Never null. */
    @NonNull
    public static Result parseStatus(@Nullable String text) {
        Result r = new Result();
        if (text == null || text.isEmpty()) {
            return r;
        }
        Matcher m = STATUS_SCORE.matcher(text);
        if (m.find()) {
            r.score = toInt(m.group(1));
            r.maxScore = toInt(m.group(2));
        }
        m = STATUS_TURNS.matcher(text);
        if (m.find()) {
            r.turns = toInt(m.group(1));
        }
        if (r.score == null && r.turns == null) {
            m = STATUS_TRAILING.matcher(text);
            if (m.find()) {
                r.trailing = toInt(m.group(1));
            }
        }
        return r;
    }

    /**
     * The LAST score reply in a piece of story text, or an empty Result if there isn't one.
     * (Last, so if the text holds two replies the newer one wins.)
     */
    @NonNull
    public static Result parseReply(@Nullable String text) {
        Result r = new Result();
        if (text == null || text.isEmpty()) {
            return r;
        }

        // Arthur's four-part score: the quest points are the score (checked first; nothing else prints this)
        Matcher q = REPLY_QUEST.matcher(text);
        int qAt = -1, qEnd = -1;
        while (q.find()) {
            String[] w = words(q.group());
            int idx = -1;
            for (int i = 0; i < w.length - 1; i++) {
                if (w[i].equals("quest") && w[i + 1].startsWith("point")) {
                    idx = i;
                }
            }
            Integer v = idx > 0 ? numberBefore(w, idx) : null;
            if (v != null) {
                r.score = v;
                r.maxScore = QUEST_MAX;
                qAt = q.start();
                qEnd = q.end();
            }
        }
        if (qAt >= 0) {
            // The rank comes in the same reply: "...you have proven yourself worthy of the rank of king."
            String after = text.substring(qEnd, Math.min(text.length(), qEnd + 600));
            Matcher rk = ARTHUR_RANK.matcher(after);
            if (rk.find()) {
                r.rank = cleanRank(rk.group(1));
            }
            r.reply = text.substring(qAt, Math.min(text.length(), qEnd + (rk.find(0) ? rk.end() : 0))).replaceAll("\\s+", " ").trim();
            return r;
        }

        // Find the last score mention, with a maximum if possible
        int at = -1, end = -1;
        Matcher m = REPLY_SCORE_MAX.matcher(text);
        while (m.find()) {
            r.score = toInt(m.group(1));
            r.maxScore = toInt(m.group(2));
            at = m.start();
            end = m.end();
        }
        Matcher m3 = REPLY_SCORE_SO_FAR.matcher(text);
        while (m3.find()) {
            if (m3.start() > at) {   // a later "N out of M so far" beats an earlier match
                r.score = toInt(m3.group(1));
                r.maxScore = toInt(m3.group(2));
                at = m3.start();
                end = m3.end();
            }
        }
        Matcher m2 = REPLY_SCORE_ONLY.matcher(text);
        while (m2.find()) {
            if (m2.start() > end) {   // a later score-only sentence beats an earlier one with a maximum
                r.score = toInt(m2.group(1));
                r.maxScore = null;
                at = m2.start();
                end = m2.end();
            }
        }
        if (at < 0) {
            Matcher m4 = REPLY_SCORE_OF.matcher(text);
            while (m4.find()) {   // the last one wins
                r.score = toInt(m4.group(1));
                r.maxScore = null;
                at = m4.start();
                end = m4.end();
            }
        }
        if (at < 0) {
            return r;   // no score reply
        }

        // The reply = the line it's in, plus the next line (Infocom puts the rank there)
        int lineStart = text.lastIndexOf('\n', at) + 1;
        int lineEnd = text.indexOf('\n', end);
        if (lineEnd < 0) {
            lineEnd = text.length();
        } else {
            int next = text.indexOf('\n', lineEnd + 1);
            String nextLine = text.substring(lineEnd + 1, next < 0 ? text.length() : next);
            if (!nextLine.trim().isEmpty() && REPLY_RANK.matcher(nextLine).find()) {
                lineEnd = (next < 0) ? text.length() : next;   // only take the next line if it has the rank
            }
        }
        String reply = text.substring(lineStart, lineEnd);

        m = REPLY_TURNS.matcher(reply);
        if (m.find()) {
            r.turns = toInt(m.group(1));
        }
        m = REPLY_RANK.matcher(reply);
        if (m.find()) {
            String rank = (m.group(1) != null) ? m.group(1) : m.group(2);
            r.rank = cleanRank(rank);
        }
        r.reply = reply.replaceAll("\\s+", " ").trim();
        return r;
    }

    /**
     * Arthur's score notices ("[You have earned 2 quest points.]", "[You have lost 1 quest point.]"):
     * the net change in QUEST points in this text, or null if there is none.
     */
    @Nullable
    public static Integer questChange(@Nullable String text) {
        if (text == null || text.isEmpty()) {
            return null;
        }
        Integer total = null;
        Matcher n = QUEST_NOTICE.matcher(text);
        while (n.find()) {
            String[] w = words(n.group(1));
            int sign = 1;
            for (int i = 0; i < w.length; i++) {
                if (w[i].equals("earned")) {
                    sign = 1;
                } else if (w[i].equals("lost")) {
                    sign = -1;
                } else if (w[i].equals("quest") && i + 1 < w.length && w[i + 1].startsWith("point")) {
                    Integer v = numberBefore(w, i);
                    if (v != null) {
                        total = (total == null ? 0 : total) + sign * Math.abs(v);
                    }
                }
            }
        }
        return total;
    }

    // --- numbers written as words (Arthur prints "one hundred and ten") --------

    private static final String[] ONES = {"zero", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten",
            "eleven", "twelve", "thirteen", "fourteen", "fifteen", "sixteen", "seventeen", "eighteen", "nineteen"};
    private static final String[] TENS = {"", "", "twenty", "thirty", "forty", "fifty", "sixty", "seventy", "eighty", "ninety"};

    /** Lower-case words and numbers of a text ("twenty-three" gives "twenty", "three"). */
    private static String[] words(String s) {
        String t = s.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", " ").trim();
        return t.isEmpty() ? new String[0] : t.split(" ");
    }

    /** Value of one number word or digit string, or -1 if the token is not a number. */
    private static int tokenValue(String t) {
        if (t.matches("\\d{1,6}")) {
            return Integer.parseInt(t);
        }
        for (int i = 0; i < ONES.length; i++) {
            if (ONES[i].equals(t)) {
                return i;
            }
        }
        for (int i = 2; i < TENS.length; i++) {
            if (TENS[i].equals(t)) {
                return i * 10;
            }
        }
        return t.equals("hundred") ? 100 : -1;
    }

    /**
     * The number written just before word [end]: "... and one hundred and ten chivalry points" read at "chivalry" gives 110.
     * Takes the run of number words (and "and") immediately before; "no" means 0; "minus"/"negative" before it makes it negative.
     * Null if there is no number there.
     */
    @Nullable
    private static Integer numberBefore(@NonNull String[] w, int end) {
        if (end > 0 && w[end - 1].equals("no")) {
            return 0;
        }
        int j = end - 1;
        while (j >= 0 && (tokenValue(w[j]) >= 0 || w[j].equals("and"))) {
            j--;
        }
        int start = j + 1;
        while (start < end && w[start].equals("and")) {
            start++;   // an "and" that belongs to the list, not the number
        }
        if (start >= end) {
            return null;
        }
        if (end - start == 1 && w[start].matches("\\d+")) {
            return tokenValue(w[start]) * (start > 0 && (w[start - 1].equals("minus") || w[start - 1].equals("negative")) ? -1 : 1);
        }
        long total = 0, current = 0;
        for (int i = start; i < end; i++) {
            if (w[i].equals("and")) {
                continue;
            }
            int v = tokenValue(w[i]);
            if (v == 100) {
                current = Math.max(1, current) * 100;
            } else if (v < 0) {
                return null;
            } else {
                current += v;
            }
        }
        total += current;
        boolean negative = start > 0 && (w[start - 1].equals("minus") || w[start - 1].equals("negative"));
        return (int) (negative ? -total : total);
    }

    /** "earl" gives "Earl", "lord of the manor" gives "Lord of the Manor" (small words stay lower case, except first). */
    @Nullable
    static String titleCase(@Nullable String s) {
        if (s == null) {
            return null;
        }
        String[] w = s.split(" ");
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < w.length; i++) {
            String t = w[i];
            if (t.isEmpty()) {
                continue;
            }
            boolean small = i > 0 && (t.equals("of") || t.equals("the") || t.equals("and") || t.equals("de") || t.equals("von"));
            if (b.length() > 0) {
                b.append(' ');
            }
            b.append(small ? t : t.substring(0, 1).toUpperCase(Locale.ROOT) + t.substring(1));
        }
        return b.toString();
    }

    /** "a fumbling peasant" → "Fumbling Peasant"; trims quotes / commas; null if empty or too long. */
    @Nullable
    static String cleanRank(@Nullable String s) {
        if (s == null) {
            return null;
        }
        String t = s.replaceAll("\\s+", " ").trim();
        t = t.replaceAll("^[\"'“‘]+|[\"'”’,;:]+$", "").trim();
        String lower = t.toLowerCase(Locale.ROOT);
        if (lower.startsWith("a ")) {
            t = t.substring(2).trim();
        } else if (lower.startsWith("an ")) {
            t = t.substring(3).trim();
        }
        if (t.isEmpty() || t.length() > MAX_RANK_LENGTH) {
            return null;
        }
        return titleCase(t);   // every rank in Title Case: "earl" gives "Earl" (capitals already there are kept)
    }

    @Nullable
    private static Integer toInt(@Nullable String s) {
        if (s == null) {
            return null;
        }
        try {
            return Integer.valueOf(s);
        } catch (NumberFormatException e) {
            return null;   // absurdly long number
        }
    }
}
