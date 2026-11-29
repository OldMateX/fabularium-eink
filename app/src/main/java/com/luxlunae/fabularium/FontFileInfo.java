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

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.IOException;
import java.io.InputStream;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;

/**
 * NEW: reads just enough of a .ttf / .otf file to sort it into font families.
 * Plain Java (no Android classes), so it can be tested on a PC.
 *
 * What it reads from the font's own tables (so file names don't matter):
 *   - family   : 'name' table, name ID 1. This is the "style-linking" family: the
 *                four files Regular / Bold / Italic / Bold Italic of one font share it,
 *                while e.g. "Roboto Light" gets its own family. Exactly what we need
 *                for "full font = regular + bold + italic + bold-italic".
 *   - bold/italic : 'OS/2' fsSelection, 'head' macStyle, subfamily (ID 2) and full name (ID 4);
 *                   any one of them saying bold / italic is enough.
 *   - mono     : 'post' isFixedPitch, or 'OS/2' PANOSE proportion = 9 (monospaced).
 *
 * Font collections (.ttc) and anything unreadable return null and are skipped.
 */
public final class FontFileInfo {

    /** Style slot of a file inside its family: 0 regular, 1 bold, 2 italic, 3 bold italic. */
    public static final int REGULAR = 0, BOLD = 1, ITALIC = 2, BOLD_ITALIC = 3;

    @NonNull
    public final String family;
    public final int style;        // REGULAR / BOLD / ITALIC / BOLD_ITALIC
    public final boolean mono;     // fixed-width font

    private FontFileInfo(@NonNull String family, int style, boolean mono) {
        this.family = family;
        this.style = style;
        this.mono = mono;
    }

    /** Reads a font file on disk. Returns null if it isn't a font we can use. */
    @Nullable
    public static FontFileInfo read(@NonNull java.io.File f) {
        try (RandomAccessFile raf = new RandomAccessFile(f, "r")) {
            return parse(new Src() {
                @Override
                public int u8(long pos) throws IOException {
                    raf.seek(pos);
                    int b = raf.read();
                    if (b < 0) throw new IOException("EOF");
                    return b;
                }

                @Override
                public void bytes(long pos, byte[] out) throws IOException {
                    raf.seek(pos);
                    raf.readFully(out);
                }
            });
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    /** Reads a font from a stream (used for the built-in fonts in assets/). Returns null if unusable. */
    @Nullable
    public static FontFileInfo read(@NonNull InputStream in) {
        try {
            java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[16384];
            int n;
            while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
            final byte[] data = bos.toByteArray();
            return parse(new Src() {
                @Override
                public int u8(long pos) throws IOException {
                    if (pos < 0 || pos >= data.length) throw new IOException("EOF");
                    return data[(int) pos] & 0xFF;
                }

                @Override
                public void bytes(long pos, byte[] out) throws IOException {
                    if (pos < 0 || pos + out.length > data.length) throw new IOException("EOF");
                    System.arraycopy(data, (int) pos, out, 0, out.length);
                }
            });
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    // ------------------------------------------------------------------
    // sfnt parsing
    // ------------------------------------------------------------------

    /** Random access to the font bytes (file or memory). */
    private interface Src {
        int u8(long pos) throws IOException;

        void bytes(long pos, byte[] out) throws IOException;
    }

    private static int u16(Src s, long p) throws IOException {
        return (s.u8(p) << 8) | s.u8(p + 1);
    }

    private static long u32(Src s, long p) throws IOException {
        return ((long) u16(s, p) << 16) | u16(s, p + 2);
    }

    @Nullable
    private static FontFileInfo parse(@NonNull Src s) throws IOException {
        long tag = u32(s, 0);
        // 0x00010000 = TrueType, 'OTTO' = CFF OpenType, 'true' = old Apple TrueType. ('ttcf' collections: skipped.)
        if (tag != 0x00010000L && tag != 0x4F54544FL && tag != 0x74727565L) {
            return null;
        }
        int numTables = u16(s, 4);
        long name = -1, os2 = -1, head = -1, post = -1;
        long os2Len = 0;
        for (int i = 0; i < numTables; i++) {
            long rec = 12 + 16L * i;
            long t = u32(s, rec);
            long off = u32(s, rec + 8);
            long len = u32(s, rec + 12);
            if (t == 0x6E616D65L) name = off;                       // 'name'
            else if (t == 0x4F532F32L) { os2 = off; os2Len = len; } // 'OS/2'
            else if (t == 0x68656164L) head = off;                  // 'head'
            else if (t == 0x706F7374L) post = off;                  // 'post'
        }
        if (name < 0) {
            return null;
        }
        String family = readName(s, name, 1);
        if (family == null || family.trim().isEmpty()) {
            return null;
        }

        // Bold / italic: a file counts as bold (or italic) if ANY of the three places a font
        // records it says so. Some fonts fill in only one of them correctly: e.g. the built-in
        // LinBiolinum_RBI.otf is marked only "Bold" in OS/2, head and its subfamily.
        boolean bold = false, italic = false;
        if (os2 >= 0 && os2Len >= 64) {
            int fsSelection = u16(s, os2 + 62);
            italic = (fsSelection & 0x01) != 0;
            bold = (fsSelection & 0x20) != 0;
        }
        if (head >= 0) {
            int macStyle = u16(s, head + 44);
            bold |= (macStyle & 0x01) != 0;
            italic |= (macStyle & 0x02) != 0;
        }
        // Subfamily (ID 2, e.g. "Bold Italic") and full name (ID 4, e.g. "Linux Biolinum O Bold
        // Oblique"). The built-in LinBiolinum_RBI.otf is only marked italic in its full name.
        for (int id = 2; id <= 4; id += 2) {
            String nm = readName(s, name, id);
            if (nm != null) {
                String l = nm.toLowerCase(java.util.Locale.ROOT);
                bold |= l.contains("bold");
                italic |= l.contains("italic") || l.contains("oblique");
            }
        }
        int style = bold ? (italic ? BOLD_ITALIC : BOLD) : (italic ? ITALIC : REGULAR);

        boolean mono = false;
        if (post >= 0) {
            mono = u32(s, post + 12) != 0;                          // isFixedPitch
        }
        if (!mono && os2 >= 0 && os2Len >= 42) {
            int familyType = s.u8(os2 + 32);                         // PANOSE bFamilyType
            int proportion = s.u8(os2 + 32 + 3);                     // PANOSE bProportion
            mono = familyType == 2 && proportion == 9;               // Latin text, monospaced
        }
        return new FontFileInfo(family.trim(), style, mono);
    }

    /**
     * One string from the 'name' table (ID 1 = family, 2 = subfamily). Preference: Windows
     * Unicode English (US), then any Windows Unicode, then Unicode platform, then Mac Roman.
     */
    @Nullable
    private static String readName(@NonNull Src s, long name, int wantedId) throws IOException {
        int count = u16(s, name + 2);
        long strings = name + u16(s, name + 4);
        String best = null;
        int bestScore = -1;
        for (int i = 0; i < count; i++) {
            long r = name + 6 + 12L * i;
            int platform = u16(s, r);
            int encoding = u16(s, r + 2);
            int language = u16(s, r + 4);
            int nameId = u16(s, r + 6);
            int len = u16(s, r + 8);
            int off = u16(s, r + 10);
            if (nameId != wantedId || len == 0) {
                continue;
            }
            int score;
            boolean utf16;
            if (platform == 3 && (encoding == 1 || encoding == 0 || encoding == 10)) {
                score = (language == 0x0409) ? 4 : 3;
                utf16 = true;
            } else if (platform == 0) {
                score = 2;
                utf16 = true;
            } else if (platform == 1 && encoding == 0) {
                score = 1;
                utf16 = false;
            } else {
                continue;
            }
            if (score > bestScore) {
                byte[] b = new byte[len];
                s.bytes(strings + off, b);
                best = new String(b, utf16 ? StandardCharsets.UTF_16BE : StandardCharsets.ISO_8859_1);
                bestScore = score;
            }
        }
        return best;
    }
}
