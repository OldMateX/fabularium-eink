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

import java.util.Locale;

/**
 * NEW: reading and writing the text size multipliers ("1.2" = 1.2 × normal) used by
 *   Settings → App Appearance → GUI text size
 *   Settings → User Input → Command board text size
 * Plain Java (no Android classes) so it can be tested on a PC. TextSizePreference is the
 * Settings row with the ▼ [1.2] ▲ dialog; GuiFont and CommandBoardConfig read the value.
 *
 * Older versions stored these settings as percentages ("120"). A stored number of 10 or
 * more is read as a percentage, so nobody's setting jumps to 120 × after updating.
 */
public final class Multiplier {

    /** Step for the ▼ / ▲ buttons. */
    public static final float STEP = 0.1f;

    private Multiplier() {
    }

    /**
     * The multiplier in a stored setting, clamped to [min, max].
     * Accepts "1.2", "1,2" (decimal comma), "×1.2", and old percentages ("120" → 1.2).
     * Empty / not a number → def.
     */
    public static float parse(@Nullable String s, float def, float min, float max) {
        float v = def;
        if (s != null) {
            String t = s.trim().replace(',', '.').replace("×", "").replace("x", "").replace("X", "").trim();
            if (!t.isEmpty()) {
                try {
                    v = Float.parseFloat(t);
                    if (v >= 10f) {
                        v /= 100f;   // old percentage setting
                    }
                } catch (NumberFormatException e) {
                    v = def;
                }
            }
        }
        if (Float.isNaN(v) || v <= 0f) {
            v = def;
        }
        return clamp(round2(v), min, max);
    }

    /** v one step up (up = true) or down, snapped to the 0.1 grid, clamped to [min, max]. */
    public static float step(float v, boolean up, float min, float max) {
        float snapped = Math.round(v * 10f) / 10f;                 // 1.25 → 1.3 first, then step
        float n = up ? snapped + STEP : snapped - STEP;
        if (Math.abs(snapped - v) > 0.001f) {
            n = up ? (float) Math.ceil(v * 10f - 0.001f) / 10f : (float) Math.floor(v * 10f + 0.001f) / 10f;   // 1.25 ▲ → 1.3, ▼ → 1.2
        }
        return clamp(round2(n), min, max);
    }

    /** How a multiplier is stored and shown: "1.2", "2.0", "1.25" (at least one decimal, at most two). */
    @NonNull
    public static String format(float v) {
        String s = String.format(Locale.ROOT, "%.2f", round2(v));
        if (s.endsWith("0")) {
            s = s.substring(0, s.length() - 1);   // "1.20" → "1.2", "2.00" → "2.0"
        }
        return s;
    }

    public static float clamp(float v, float min, float max) {
        return Math.max(min, Math.min(max, v));
    }

    /** Rounds to 2 decimals so float noise (1.2000001) never shows or builds up. */
    private static float round2(float v) {
        return Math.round(v * 100f) / 100f;
    }
}
