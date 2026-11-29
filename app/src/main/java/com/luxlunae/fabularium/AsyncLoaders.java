/*
 * Copyright (C) 2018 Tim Cadogan-Cowper.
 *
 * This file is part of Fabularium.
 *
 * Fabularium is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with Fabularium; if not, write to the Free Software
 * Foundation, Inc., 51 Franklin Street, Fifth Floor, Boston, MA  02110-1301, USA.
 */
package com.luxlunae.fabularium;

import android.content.Context;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.os.AsyncTask;
import android.util.LruCache;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.luxlunae.glk.GLKConstants;
import com.luxlunae.glk.GLKUtils;

import java.io.File;
import java.io.IOException;
import java.lang.ref.WeakReference;

/**
 * Loads game cover images off the main thread and shows them as the TOP compound
 * drawable of a TextView (the Play/Create grid cells and the About pop-up).
 *
 * Two modes:
 *  - Grid:  square, exactly w x h pixels (size comes from CoverSize / cover-size.ini).
 *  - Full:  the cover's real pixel size, shrunk only if wider than the TextView
 *           (About pop-up), keeping its aspect ratio.
 *
 * Which file is used (cover-eink.png in e-ink mode, else the colour cover) is decided by
 * EinkCover.displayCover().
 * Decoded bitmaps are cached per file AND per size, so the grid and the About
 * pop-up never share (and resize) each other's images.
 */
public class AsyncLoaders {

    /** Cache key suffix meaning "full-size" (About pop-up). */
    private static final String FULL = "full";

    /**
     * Decoded covers keyed by "path@size". Measured in KB and capped at 1/8 of the
     * app's memory; least-recently-used covers are dropped first.
     */
    private static final LruCache<String, Bitmap> sCache =
            new LruCache<String, Bitmap>((int) (Runtime.getRuntime().maxMemory() / 1024 / 8)) {
                @Override
                protected int sizeOf(String key, Bitmap b) {
                    return Math.max(1, b.getByteCount() / 1024);
                }
            };

    // ------------------------------------------------------------------
    // Public entry points
    // ------------------------------------------------------------------

    /**
     * Grid cell (Play tab): square cover, exactly w x h pixels.
     * Shows defaultIcon until the cover has loaded (or forever, if the game has no cover).
     *
     * @param ifid     the game's IFID (used to avoid reloading the same game into a recycled cell)
     * @param filePath path of the game file; its name picks the gamedata sub-folder
     */
    public static void loadBitmap(@NonNull String ifid, @NonNull String filePath, @NonNull TextView tv,
                                  @NonNull Context c, @NonNull Bitmap defaultIcon, int w, int h) {
        load(ifid, filePath, tv, c, defaultIcon, w, h, false);
    }

    /**
     * About pop-up: cover at its real size, or the width of the text area if that's smaller.
     * Shows defaultIcon (at its own size) until the cover has loaded.
     */
    public static void loadFullCover(@NonNull String ifid, @NonNull String filePath, @NonNull TextView tv,
                                     @NonNull Context c, @NonNull Bitmap defaultIcon) {
        load(ifid, filePath, tv, c, defaultIcon, defaultIcon.getWidth(), defaultIcon.getHeight(), true);
    }

    /**
     * Create tab: show a fixed icon (Inform / TADS) at exactly w x h pixels.
     * Nothing is loaded from disk; any loader still attached to a recycled cell is cancelled.
     */
    public static void loadBitmap(@NonNull TextView tv, @NonNull Context c, @NonNull Bitmap icon, int w, int h) {
        BitmapWorkerTask old = getBitmapWorkerTask(tv);
        if (old != null) {
            old.cancel(true);
        }
        BitmapDrawable d = new BitmapDrawable(c.getResources(), icon);
        d.setBounds(0, 0, w, h);   // explicit bounds: intrinsic size depends on bitmap density and was unreliable
        setCover(tv, d);   // ← was setCompoundDrawables(null, d, null, null): top only
    }

    // ------------------------------------------------------------------
    // Loading
    // ------------------------------------------------------------------

    private static void load(@NonNull String ifid, @NonNull String filePath, @NonNull TextView tv,
                             @NonNull Context c, @NonNull Bitmap placeholder, int w, int h, boolean full) {
        if (!cancelPotentialWork(ifid, tv)) {
            return;   // this exact game is already loading into this view
        }

        // Cache hit: show immediately, no placeholder (avoids a double refresh on e-ink)
        File cover = findCover(c, filePath);
        if (cover != null) {
            Bitmap cached = sCache.get(cacheKey(cover, w, full));
            if (cached != null) {
                show(tv, cached, w, h, full);
                return;
            }
        }

        // Cache miss (or no cover at all): placeholder now, real cover when decoded
        BitmapWorkerTask task = new BitmapWorkerTask(c, tv, ifid, filePath, w, h, full);
        AsyncDrawable ph = new AsyncDrawable(c.getResources(), placeholder, task);
        ph.setBounds(0, 0, w, h);
        setCover(tv, ph);   // ← was setCompoundDrawables(null, ph, null, null): top only
        task.execute();
    }

    /**
     * The cover to show: cover-eink.png in e-ink mode (if up to date), otherwise the colour
     * cover. See EinkCover.displayCover(). (Was: EinkCover.jpg, else cover.png, in every mode.)
     */
    @Nullable
    private static File findCover(@NonNull Context c, @NonNull String filePath) {
        return EinkCover.displayCover(c, filePath);
    }

    @NonNull
    private static String cacheKey(@NonNull File cover, int size, boolean full) {
        // lastModified: a regenerated cover-eink.png (same path) must not reuse the old bitmap
        return cover.getAbsolutePath() + "#" + cover.lastModified() + "@" + (full ? FULL : String.valueOf(size));
    }

    /**
     * Decodes a cover for the About pop-up at (close to) full size. Only images more than
     * twice as wide as the screen are subsampled, to keep memory sane; they'll be shrunk
     * to fit anyway.
     */
    @Nullable
    private static Bitmap decodeFull(@NonNull String path, int screenWidth) {
        try {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(path, o);
            int sample = 1;
            while (o.outWidth / (sample * 2) >= screenWidth) {
                sample *= 2;
            }
            o.inJustDecodeBounds = false;
            o.inSampleSize = sample;
            return BitmapFactory.decodeFile(path, o);
        } catch (OutOfMemoryError e) {
            FabLogger.warn("AsyncLoaders: out of memory decoding " + path);
            return null;
        }
    }

    // ------------------------------------------------------------------
    // Showing
    // ------------------------------------------------------------------

    /** Puts the bitmap on top of the TextView at the right size. A new Drawable per view, so bounds are never shared. */
    private static void show(@NonNull final TextView tv, @NonNull final Bitmap b, final int w, final int h, final boolean full) {
        BitmapDrawable d = new BitmapDrawable(tv.getResources(), b);
        if (!full) {
            d.setBounds(0, 0, w, h);   // grid: exact square from CoverSize
        } else {
            int avail = tv.getWidth() - tv.getPaddingLeft() - tv.getPaddingRight();
            if (avail <= 0) {
                // Pop-up not laid out yet: try again once it is
                tv.post(() -> {
                    if (tv.getWidth() > 0) {
                        show(tv, b, w, h, true);
                    }
                });
                return;
            }
            int dw = Math.min(b.getWidth(), avail);                // real size, or text width if smaller
            int dh = Math.round(b.getHeight() * (dw / (float) b.getWidth()));   // keep aspect ratio
            d.setBounds(0, 0, dw, dh);
        }
        setCover(tv, d);   // ← was setCompoundDrawables(null, d, null, null): top only
    }

    // ------------------------------------------------------------------
    // Task bookkeeping (adapted from developer.android.com "Processing bitmaps off the UI thread")
    // ------------------------------------------------------------------

    /**
     * Cancels a different game's loader still attached to this (recycled) view.
     *
     * @return false if this exact game is already loading here (nothing to do), true otherwise
     */
    private static boolean cancelPotentialWork(@NonNull String ifid, @NonNull TextView tv) {
        BitmapWorkerTask task = getBitmapWorkerTask(tv);
        if (task != null) {
            if (ifid.equals(task.ifid)) {
                return false;
            }
            task.cancel(true);
        }
        return true;
    }

    // ← NEW: cover position. Grid cells and the About pop-up keep the cover on top;
    // Play list-view rows (game_selector_row.xml, tagged R.id.cover_left) put it on the left.

    /** True if this TextView wants its cover on the left (list-view row). */
    private static boolean coverOnLeft(@NonNull TextView tv) {
        return tv.getTag(R.id.cover_left) != null;
    }

    /** Puts the cover drawable in the view's cover slot (left or top). Bounds must already be set. */
    private static void setCover(@NonNull TextView tv, @Nullable Drawable d) {
        if (coverOnLeft(tv)) {
            tv.setCompoundDrawables(d, null, null, null);
        } else {
            tv.setCompoundDrawables(null, d, null, null);
        }
    }

    /** The loader attached to the view's cover drawable, if it's still a placeholder. */
    @Nullable
    private static BitmapWorkerTask getBitmapWorkerTask(@Nullable TextView tv) {
        if (tv != null) {
            Drawable top = tv.getCompoundDrawables()[coverOnLeft(tv) ? 0 : 1];   // ← was always [1] (top)
            if (top instanceof AsyncDrawable) {
                return ((AsyncDrawable) top).getBitmapWorkerTask();
            }
        }
        return null;
    }

    /** Placeholder drawable that remembers which loader will replace it. */
    private static class AsyncDrawable extends BitmapDrawable {
        @NonNull
        private final WeakReference<BitmapWorkerTask> taskRef;

        AsyncDrawable(@NonNull Resources res, @NonNull Bitmap bitmap, @NonNull BitmapWorkerTask task) {
            super(res, bitmap);
            taskRef = new WeakReference<>(task);
        }

        @Nullable
        BitmapWorkerTask getBitmapWorkerTask() {
            return taskRef.get();
        }
    }

    /** Finds, decodes and caches one cover in the background, then shows it if the view still wants it. */
    private static class BitmapWorkerTask extends AsyncTask<Void, Void, Bitmap> {
        @NonNull
        private final WeakReference<TextView> tvRef;   // weak: a scrolled-away cell can be freed
        @NonNull
        private final Context appContext;              // application context: never leaks an activity
        @NonNull
        final String ifid;
        @NonNull
        private final String filePath;
        private final int width;
        private final int height;
        private final boolean full;
        private final int screenWidth;

        BitmapWorkerTask(@NonNull Context c, @NonNull TextView tv, @NonNull String ifid,
                         @NonNull String filePath, int w, int h, boolean full) {
            this.appContext = c.getApplicationContext();
            this.tvRef = new WeakReference<>(tv);
            this.ifid = ifid;
            this.filePath = filePath;
            this.width = w;
            this.height = h;
            this.full = full;
            this.screenWidth = c.getResources().getDisplayMetrics().widthPixels;
        }

        @Nullable
        @Override
        protected Bitmap doInBackground(Void... unused) {
            File cover = findCover(appContext, filePath);
            if (cover == null) {
                return null;   // no cover: the placeholder stays
            }
            String key = cacheKey(cover, width, full);
            Bitmap b = sCache.get(key);
            if (b == null) {
                b = full ? decodeFull(cover.getAbsolutePath(), screenWidth)
                         : GLKUtils.getBitmapFromFile(cover.getAbsolutePath(), width, height);
                if (b != null) {
                    sCache.put(key, b);
                }
            }
            return b;
        }

        @Override
        protected void onPostExecute(@Nullable Bitmap b) {
            if (isCancelled() || b == null) {
                return;
            }
            TextView tv = tvRef.get();
            if (tv != null && getBitmapWorkerTask(tv) == this) {   // view not recycled for another game meanwhile
                show(tv, b, width, height, full);
            }
        }
    }
}
