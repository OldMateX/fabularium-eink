package com.luxlunae.fabularium;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.luxlunae.glk.GLKConstants;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Parses commandboard.ini and provides the board layout data to CommandBoardView.
 *
 * File location: Fabularium root folder (same as fab.ini, keyboards.ini).
 * Copied from assets on first run; never overwritten afterwards.
 */
public final class CommandBoardConfig {

    public static final String INI_NAME = "commandboard.ini";

    /** One button in the grid. */
    public static class Button {
        @NonNull public final String primaryLabel;
        @NonNull public final String primaryCode;   // may end with /n
        @NonNull public final String secondaryLabel; // empty if none
        @NonNull public final String secondaryCode;  // may end with /n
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

        /** True if the code should be sent + Enter. */
        public boolean primarySendsEnter() {
            return primaryCode.endsWith("/n");
        }

        /** The text to send (without the /n suffix). */
        @NonNull
        public String primaryText() {
            return primarySendsEnter() ? primaryCode.substring(0, primaryCode.length() - 2) : primaryCode;
        }

        public boolean secondarySendsEnter() {
            return !secondaryCode.isEmpty() && secondaryCode.endsWith("/n");
        }

        @NonNull
        public String secondaryText() {
            if (secondaryCode.isEmpty()) return "";
            return secondarySendsEnter() ? secondaryCode.substring(0, secondaryCode.length() - 2) : secondaryCode;
        }
    }

    /** A parsed board section. */
    public static class Board {
        @NonNull public final String name;
        public final int cols;
        public final int rows;
        @NonNull public final List<Button> buttons;

        Board(@NonNull String name, int cols, int rows, @NonNull List<Button> buttons) {
            this.name = name;
            this.cols = cols;
            this.rows = rows;
            this.buttons = buttons;
        }
    }

    private CommandBoardConfig() {
    }

    /**
     * Reads commandboard.ini from the Fabularium folder.
     *
     * @return the parsed boards, or an empty list if the file is missing/unreadable.
     */
    @NonNull
    public static List<Board> parse(@NonNull Context c) {
        List<Board> boards = new ArrayList<>();
        File ini;
        try {
            ini = new File(GLKConstants.getDir(c, null), INI_NAME);
        } catch (IOException | SecurityException e) {
            return boards;
        }
        if (!ini.isFile()) {
            return boards;
        }

        String currentBoardName = null;
        int currentCols = 0, currentRows = 0;
        List<Button> currentButtons = null;

        try (BufferedReader r = new BufferedReader(new FileReader(ini))) {
            String line;
            while ((line = r.readLine()) != null) {
                // Strip comments
                int cut = indexOfComment(line);
                if (cut >= 0) {
                    line = line.substring(0, cut);
                }
                line = line.trim();
                if (line.isEmpty()) {
                    continue;
                }

                // Board section header: [ NAME ]
                if (line.startsWith("[") && line.endsWith("]")) {
                    // Save previous board
                    if (currentBoardName != null && currentButtons != null) {
                        boards.add(new Board(currentBoardName, currentCols, currentRows, currentButtons));
                    }
                    currentBoardName = line.substring(1, line.length() - 1).trim();
                    currentCols = 0;
                    currentRows = 0;
                    currentButtons = new ArrayList<>();
                    continue;
                }

                // Layout directive: < LAYOUT cols x rows >
                if (line.startsWith("<") && line.endsWith(">")) {
                    String inner = line.substring(1, line.length() - 1).trim().toUpperCase(Locale.ROOT);
                    if (inner.startsWith("LAYOUT")) {
                        String dims = inner.substring(6).trim(); // "7x3"
                        int xIdx = dims.indexOf('x');
                        if (xIdx > 0) {
                            try {
                                currentCols = Integer.parseInt(dims.substring(0, xIdx).trim());
                                currentRows = Integer.parseInt(dims.substring(xIdx + 1).trim());
                            } catch (NumberFormatException ignored) {
                            }
                        }
                    }
                    continue;
                }

                // Button line: "label"|"code"|"label"|"code"||size|size
                if (line.startsWith("\"") && currentButtons != null) {
                    Button btn = parseButtonLine(line);
                    if (btn != null) {
                        currentButtons.add(btn);
                    }
                }
            }
            // Save last board
            if (currentBoardName != null && currentButtons != null) {
                boards.add(new Board(currentBoardName, currentCols, currentRows, currentButtons));
            }
        } catch (IOException e) {
            FabLogger.warn("CommandBoardConfig: couldn't read " + ini.getAbsolutePath());
        }
        return boards;
    }

    /**
     * Finds the board matching the given name (case-insensitive).
     */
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
     * Parses a single button line:
     * "primary label"|"primary code"|"secondary label"|"secondary code"||primary_size|secondary_size
     */
    @Nullable
    private static Button parseButtonLine(@NonNull String line) {
        List<String> fields = splitPipeFields(line);
        if (fields.size() < 4) {
            return null;
        }

        String primaryLabel = fields.get(0);
        String primaryCode = fields.get(1);
        String secondaryLabel = fields.get(2);
        String secondaryCode = fields.get(3);
        int primarySize = 14;
        int secondarySize = 10;

        if (fields.size() >= 6) {
            try { primarySize = Integer.parseInt(fields.get(5).trim()); } catch (NumberFormatException ignored) {}
        }
        if (fields.size() >= 7) {
            try { secondarySize = Integer.parseInt(fields.get(6).trim()); } catch (NumberFormatException ignored) {}
        }

        return new Button(primaryLabel, primaryCode, secondaryLabel, secondaryCode, primarySize, secondarySize);
    }

    /**
     * Splits a pipe-delimited line, respecting quoted strings.
     * "give"|"give "|"take"|"take "||14|10
     * → ["give", "give ", "take", "take ", "", "14", "10"]
     */
    @NonNull
    private static List<String> splitPipeFields(@NonNull String line) {
        List<String> fields = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean inQuotes = false;

        for (int i = 0; i < line.length(); i++) {
            char ch = line.charAt(i);
            if (ch == '"') {
                inQuotes = !inQuotes;
            } else if (ch == '|' && !inQuotes) {
                fields.add(current.toString().trim());
                current.setLength(0);
            } else {
                current.append(ch);
            }
        }
        fields.add(current.toString().trim());
        return fields;
    }

    /** Position of the first ';' or '#', or -1. */
    private static int indexOfComment(@NonNull String line) {
        // Don't treat # inside quotes as a comment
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