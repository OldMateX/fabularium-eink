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

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Paint;

import androidx.annotation.NonNull;

/**
 * Makes game pictures easier to see on e-ink: greyscale, with the darkest and lightest
 * parts stretched out to black and white, then a little extra contrast.
 * Transparent areas stay transparent.
 */
public final class ImageContrast {

    /** Settings values for pref_image_contrast. */
    public static final String KEY = "pref_image_contrast";
    public static final String AUTO = "auto";   // on in E-ink mode only
    public static final String ON = "on";
    public static final String OFF = "off";

    /** Extra contrast about mid-grey, after the stretch. 1.0 = none. */
    static final float CONTRAST = 1.25f;
    /** Share of pixels (each end) ignored when finding the darkest and lightest tones. */
    private static final float CLIP = 0.02f;
    /** Never stretch a range narrower than this (stops flat images turning to noise). */
    private static final int MIN_RANGE = 32;

    private ImageContrast() {
    }

    /**
     * The tone range {low, high} (0-255) to stretch to black and white.
     * Pixels that are mostly transparent are ignored.
     */
    @NonNull
    static int[] levels(@NonNull int[] pixels) {
        int[] hist = new int[256];
        int n = 0;
        for (int p : pixels) {
            if ((p >>> 24) < 128) {
                continue;
            }
            int lum = (299 * ((p >> 16) & 0xFF) + 587 * ((p >> 8) & 0xFF) + 114 * (p & 0xFF)) / 1000;
            hist[lum]++;
            n++;
        }
        if (n == 0) {
            return new int[]{0, 255};
        }
        int clip = (int) (n * CLIP);
        int lo = 0, acc = 0;
        while (lo < 255 && acc + hist[lo] <= clip) {
            acc += hist[lo++];
        }
        int hi = 255;
        acc = 0;
        while (hi > 0 && acc + hist[hi] <= clip) {
            acc += hist[hi--];
        }
        if (hi - lo < MIN_RANGE) {
            int mid = (hi + lo) / 2;
            lo = Math.max(0, mid - MIN_RANGE / 2);
            hi = Math.min(255, lo + MIN_RANGE);
            lo = hi - MIN_RANGE;
        }
        return new int[]{lo, hi};
    }

    /** Output tone (0-255, unclamped) for input tone v, as the colour matrix will compute it. */
    static float map(float v, int lo, int hi) {
        float stretched = (v - lo) * 255f / (hi - lo);
        return (stretched - 128f) * CONTRAST + 128f;
    }

    /**
     * Returns a high-contrast greyscale copy and recycles src, or returns src unchanged
     * if there isn't enough memory.
     */
    @NonNull
    public static Bitmap apply(@NonNull Bitmap src) {
        try {
            int w = src.getWidth(), h = src.getHeight();
            int[] pixels = new int[w * h];
            src.getPixels(pixels, 0, w, 0, 0, w, h);
            int[] lv = levels(pixels);
            pixels = null;

            // v = (gray - lo) * s, then (v - 128) * CONTRAST + 128, as one matrix
            float s = 255f / (lv[1] - lv[0]);
            float k = s * CONTRAST;
            float off = -lv[0] * k + 128f * (1f - CONTRAST);
            float[] m = {
                    0.299f * k, 0.587f * k, 0.114f * k, 0, off,
                    0.299f * k, 0.587f * k, 0.114f * k, 0, off,
                    0.299f * k, 0.587f * k, 0.114f * k, 0, off,
                    0, 0, 0, 1, 0};
            Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
            paint.setColorFilter(new ColorMatrixColorFilter(new ColorMatrix(m)));

            Bitmap out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            new Canvas(out).drawBitmap(src, 0, 0, paint);
            src.recycle();
            return out;
        } catch (OutOfMemoryError e) {
            GLKLogger.warn("ImageContrast: out of memory, showing the picture as it is.");
            return src;
        }
    }
}
