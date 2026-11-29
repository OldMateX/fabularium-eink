package com.luxlunae.fabularium;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.luxlunae.glk.GLKConstants;

import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.util.Arrays;
import java.util.zip.CRC32;
import java.util.zip.DeflaterOutputStream;

/**
 * E-ink versions of game covers: the in-app equivalent of MakeEinkCovers.ps1.
 *
 * For each game folder in GameData, cover.png (or cover.jpg / Cover.png / Cover.jpg)
 * is turned into cover-eink.png next to it. The source cover is never changed.
 *
 * The conversion repeats the script's ImageMagick pipeline:
 *
 *   magick cover -colorspace Gray -normalize -dither FloydSteinberg -remap gray14.pgm out
 *
 *   1. Greyscale:  Rec. 709 weights on the sRGB values (ImageMagick 7's default);
 *                  transparent areas are flattened onto white first.
 *   2. Normalize:  contrast stretch; darkest 2% of pixels -> black, brightest 1% -> white
 *                  (ImageMagick's -normalize).
 *   3. Dither:     Floyd–Steinberg error diffusion (7/16, 3/16, 5/16, 1/16), serpentine
 *                  (alternate rows run right-to-left, as ImageMagick does).
 *   4. Remap:      every pixel snaps to the nearest of the 14 palette shades.
 *
 * Checked against an ImageMagick 7 output from the script: same average brightness (152.1)
 * and a mean difference of 0.5/255 once both are blurred to remove the dither pattern.
 *
 * Output is an 8-bit greyscale PNG (lossless), unlike the script's JPG: JPG compression
 * smears the dither and brings back in-between greys.
 *
 * Which file is shown: cover-eink.png in e-ink mode (if it exists and is not older than
 * the colour cover), otherwise the colour cover. Old EinkCover.jpg / CoverEink.jpg files
 * are ignored.
 */
public final class EinkCover {

    /** Output file name, in the same folder as the colour cover. */
    public static final String EINK_NAME = "cover-eink.png";

    /** Source covers, tried in this order (the app itself only ever writes cover.png). */
    private static final String[] SOURCE_NAMES = {"cover.png", "cover.jpg", "Cover.png", "Cover.jpg"};

    /** The 14 e-ink shades: black, 12 greys 17 apart (34..221), white. Same as the script. */
    private static final int[] PALETTE = {0, 34, 51, 68, 85, 102, 119, 136, 153, 170, 187, 204, 221, 255};

    /** ImageMagick -normalize clip points: fraction of pixels forced to black / to white. */
    private static final double BLACK_CLIP = 0.02;
    private static final double WHITE_CLIP = 0.01;

    /** Covers larger than this (either side, in pixels) are decoded at half size or less, to avoid running out of memory. */
    private static final int MAX_SIDE = 4096;

    /** Counts for the summary dialog. */
    public static final class Result {
        public int processed;   // new or refreshed cover-eink.png written
        public int skipped;     // no colour cover, or e-ink version already up to date
        public int failed;      // couldn't read the cover or write the output
    }

    /** Called from the background thread after each folder (done = folders finished so far). */
    public interface ProgressListener {
        void onProgress(int done, int total);
    }

    private EinkCover() {
    }

    // ==================================================================
    // Which cover to display
    // ==================================================================

    /**
     * The cover file to show for a game, or null if it has none.
     * E-ink mode: cover-eink.png if present and up to date, else the colour cover.
     * Otherwise: always the colour cover.
     *
     * @param gameFilePath path of the game file; its name picks the GameData sub-folder
     */
    @Nullable
    public static File displayCover(@NonNull Context c, @NonNull String gameFilePath) {
        File dir = gameDataDir(c, gameFilePath);
        if (dir == null) {
            return null;
        }
        File src = findSource(dir);
        if (ThemePrefs.isEInk(c)) {
            File eink = new File(dir, EINK_NAME);
            if (eink.isFile() && !isStale(eink, src)) {
                return eink;
            }
        }
        return src;
    }

    /** GameData/<game file name, lower case>/ — the same folder rule as the rest of the app. Null if unavailable. */
    @Nullable
    public static File gameDataDir(@NonNull Context c, @NonNull String gameFilePath) {
        try {
            String folder = new File(gameFilePath).getName().toLowerCase();
            return new File(GLKConstants.getDir(c, GLKConstants.SUBDIR.GAMEDATA), folder);
        } catch (IOException | SecurityException e) {
            return null;
        }
    }

    /** First existing colour cover in the folder, or null. */
    @Nullable
    public static File findSource(@NonNull File dir) {
        for (String name : SOURCE_NAMES) {
            File f = new File(dir, name);
            if (f.isFile()) {
                return f;
            }
        }
        return null;
    }

    /** True if the colour cover has been replaced since the e-ink version was made. */
    private static boolean isStale(@NonNull File eink, @Nullable File src) {
        return src != null && src.lastModified() > eink.lastModified();
    }

    /** True if the folder has a colour cover and its e-ink version is missing or out of date. */
    public static boolean needsUpdate(@NonNull File dir) {
        File src = findSource(dir);
        if (src == null) {
            return false;
        }
        File eink = new File(dir, EINK_NAME);
        return !eink.isFile() || isStale(eink, src);
    }

    // ==================================================================
    // Creating e-ink covers (call these from a background thread)
    // ==================================================================

    /**
     * "Create E-ink Covers": every folder in GameData. Folders whose e-ink cover is
     * already up to date are skipped, like the script's "SKIP (exists)", except that a
     * cover replaced since then IS redone.
     */
    @NonNull
    public static Result createAll(@NonNull Context c, @Nullable ProgressListener listener) {
        Result r = new Result();
        File[] dirs;
        try {
            File root = new File(GLKConstants.getDir(c, GLKConstants.SUBDIR.GAMEDATA));
            dirs = root.listFiles(File::isDirectory);
        } catch (IOException | SecurityException e) {
            FabLogger.error("EinkCover: cannot access the GameData folder.");
            dirs = null;
        }
        if (dirs == null) {
            return r;
        }
        Arrays.sort(dirs);   // predictable order (matches a folder listing)
        for (int i = 0; i < dirs.length; i++) {
            File dir = dirs[i];
            if (findSource(dir) == null || !needsUpdate(dir)) {
                r.skipped++;
            } else if (createFor(dir)) {
                r.processed++;
            } else {
                r.failed++;
                FabLogger.warn("EinkCover: failed for " + dir.getName());
            }
            if (listener != null) {
                listener.onProgress(i + 1, dirs.length);
            }
        }
        return r;
    }

    /**
     * Makes (or remakes) cover-eink.png for one game folder, whether or not it's up to date.
     * Used by the per-game "Create E-ink Cover" and when a new cover is downloaded.
     *
     * @return false if there's no colour cover or the conversion failed
     */
    public static boolean createFor(@NonNull File dir) {
        File src = findSource(dir);
        return src != null && convertFile(src, new File(dir, EINK_NAME));
    }

    /** Decode -> convert -> write. Writes to a temp file first so a half-written PNG is never displayed. */
    private static boolean convertFile(@NonNull File src, @NonNull File dst) {
        Bitmap bmp;
        try {
            // Read the size first; subsample only if huge
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(src.getAbsolutePath(), o);
            if (o.outWidth <= 0 || o.outHeight <= 0) {
                return false;   // not a readable image
            }
            int sample = 1;
            while (Math.max(o.outWidth, o.outHeight) / sample > MAX_SIDE) {
                sample *= 2;
            }
            o.inJustDecodeBounds = false;
            o.inSampleSize = sample;
            o.inPreferredConfig = Bitmap.Config.ARGB_8888;
            bmp = BitmapFactory.decodeFile(src.getAbsolutePath(), o);
        } catch (OutOfMemoryError e) {
            return false;
        }
        if (bmp == null) {
            return false;
        }

        int w = bmp.getWidth();
        int h = bmp.getHeight();
        byte[] grey;
        try {
            int[] argb = new int[w * h];
            bmp.getPixels(argb, 0, w, 0, 0, w, h);
            bmp.recycle();
            grey = toEinkGray(argb, w, h);
        } catch (OutOfMemoryError e) {
            bmp.recycle();
            return false;
        }

        File tmp = new File(dst.getParentFile(), dst.getName() + ".tmp");
        try (OutputStream out = new BufferedOutputStream(new FileOutputStream(tmp))) {
            writeGrayPng(out, grey, w, h);
        } catch (IOException | SecurityException e) {
            //noinspection ResultOfMethodCallIgnored
            tmp.delete();
            return false;
        }
        //noinspection ResultOfMethodCallIgnored
        dst.delete();                 // renameTo won't overwrite on every filesystem
        return tmp.renameTo(dst);
    }

    // ==================================================================
    // The conversion itself (plain Java, no Android classes)
    // ==================================================================

    /**
     * Greyscale -> normalize -> Floyd–Steinberg dither to the 14-shade palette.
     *
     * @param argb pixels as 0xAARRGGBB, row by row (Bitmap.getPixels layout)
     * @return one byte per pixel, each one of the PALETTE values
     */
    @NonNull
    public static byte[] toEinkGray(@NonNull int[] argb, int w, int h) {
        int n = w * h;
        float[] g = new float[n];

        // 1. Greyscale (-colorspace Gray): Rec. 709 on sRGB values, transparency flattened onto white
        for (int i = 0; i < n; i++) {
            int p = argb[i];
            float a = ((p >>> 24) & 0xFF) / 255f;
            float r = ((p >> 16) & 0xFF) * a + 255f * (1 - a);
            float gr = ((p >> 8) & 0xFF) * a + 255f * (1 - a);
            float b = (p & 0xFF) * a + 255f * (1 - a);
            g[i] = 0.2126f * r + 0.7152f * gr + 0.0722f * b;
        }

        // 2. Normalize: the value 2% of pixels are darker than -> 0, 1% brighter than -> 255
        float[] sorted = g.clone();
        Arrays.sort(sorted);
        float black = sorted[(int) (BLACK_CLIP * n)];
        float white = sorted[Math.min(n - 1, (int) ((1 - WHITE_CLIP) * n))];
        if (white - black > 1e-3f) {   // a flat, single-colour image is left alone
            float scale = 255f / (white - black);
            for (int i = 0; i < n; i++) {
                g[i] = Math.max(0f, Math.min(255f, (g[i] - black) * scale));
            }
        }

        // 3 + 4. Serpentine Floyd–Steinberg, snapping each pixel to the nearest palette shade
        byte[] out = new byte[n];
        for (int y = 0; y < h; y++) {
            boolean ltr = (y % 2 == 0);   // even rows left-to-right, odd rows right-to-left
            int d = ltr ? 1 : -1;
            for (int k = 0; k < w; k++) {
                int x = ltr ? k : w - 1 - k;
                int i = y * w + x;
                float old = g[i];
                int q = nearest(old);
                out[i] = (byte) q;
                float err = old - q;
                // Spread the error to pixels not yet visited (mirrored on right-to-left rows)
                if (x + d >= 0 && x + d < w) {
                    g[i + d] += err * 7f / 16f;            // next pixel in this row
                }
                if (y + 1 < h) {
                    int below = i + w;
                    if (x - d >= 0 && x - d < w) {
                        g[below - d] += err * 3f / 16f;    // below, behind
                    }
                    g[below] += err * 5f / 16f;            // directly below
                    if (x + d >= 0 && x + d < w) {
                        g[below + d] += err * 1f / 16f;    // below, ahead
                    }
                }
            }
        }
        return out;
    }

    /** Closest palette shade to v (v may be slightly outside 0..255 because of diffused error). */
    private static int nearest(float v) {
        int best = PALETTE[0];
        float bestDist = Math.abs(v - best);
        for (int i = 1; i < PALETTE.length; i++) {
            float dist = Math.abs(v - PALETTE[i]);
            if (dist < bestDist) {
                bestDist = dist;
                best = PALETTE[i];
            }
        }
        return best;
    }

    /**
     * Minimal PNG writer for 8-bit greyscale (Android's Bitmap.compress can only write colour
     * PNGs, which are 3x bigger for the same picture). No filtering; zlib deflate.
     */
    public static void writeGrayPng(@NonNull OutputStream out, @NonNull byte[] grey, int w, int h) throws IOException {
        out.write(new byte[]{(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n'});   // PNG signature

        // IHDR: width, height, bit depth 8, colour type 0 (greyscale), compression/filter/interlace 0
        ByteArrayOutputStream ihdr = new ByteArrayOutputStream();
        writeInt(ihdr, w);
        writeInt(ihdr, h);
        ihdr.write(new byte[]{8, 0, 0, 0, 0});
        writeChunk(out, "IHDR", ihdr.toByteArray());

        // IDAT: each row is a filter-type byte (0 = none) followed by the row's pixels, all deflated
        ByteArrayOutputStream raw = new ByteArrayOutputStream();
        try (DeflaterOutputStream z = new DeflaterOutputStream(raw)) {
            for (int y = 0; y < h; y++) {
                z.write(0);
                z.write(grey, y * w, w);
            }
        }
        writeChunk(out, "IDAT", raw.toByteArray());

        writeChunk(out, "IEND", new byte[0]);
    }

    /** One PNG chunk: length, type, data, CRC of type+data. */
    private static void writeChunk(@NonNull OutputStream out, @NonNull String type, @NonNull byte[] data) throws IOException {
        byte[] t = type.getBytes("US-ASCII");
        writeInt(out, data.length);
        out.write(t);
        out.write(data);
        CRC32 crc = new CRC32();
        crc.update(t);
        crc.update(data);
        writeInt(out, (int) crc.getValue());
    }

    /** Big-endian 32-bit int, as PNG requires. */
    private static void writeInt(@NonNull OutputStream out, int v) throws IOException {
        out.write((v >>> 24) & 0xFF);
        out.write((v >>> 16) & 0xFF);
        out.write((v >>> 8) & 0xFF);
        out.write(v & 0xFF);
    }
}
