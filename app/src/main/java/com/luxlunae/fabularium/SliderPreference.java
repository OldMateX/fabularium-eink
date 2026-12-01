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

import android.content.Context;
import android.content.res.ColorStateList;
import android.content.res.TypedArray;
import android.graphics.Color;
import android.os.Build;
import android.preference.DialogPreference;
import android.util.AttributeSet;
import android.view.View;
import android.widget.SeekBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.Locale;

/**
 * NEW: a Settings row whose value is picked with a slider, e.g. "Letter spacing  0.05 em".
 * Tapping it opens a dialog (layout/pref_slider.xml) with the value above a SeekBar.
 * OK saves, Cancel doesn't.
 *
 * Stored as a string ("0.05") like the other number settings (e.g. Story line spacing), so
 * GLKModel reads it the same way (verifyFloat) and it reaches the game process unchanged.
 *
 * XML (xml/preferences.xml, with xmlns:app="http://schemas.android.com/apk/res-auto"):
 *   <com.luxlunae.fabularium.SliderPreference
 *       android:key="..." android:defaultValue="0.0"
 *       app:sliderMin="0.0" app:sliderMax="0.3" app:sliderStep="0.01" app:sliderUnit="em" />
 *
 * Framework android.preference classes, like the rest of Settings.
 */
public class SliderPreference extends DialogPreference {

    private float mMin = 0f;
    private float mMax = 1f;
    private float mStep = 0.1f;
    @NonNull
    private String mUnit = "";
    private float mDefault = 0f;
    private float mValue = 0f;

    /** The open dialog's views (null while closed). */
    @Nullable
    private SeekBar mBar;
    @Nullable
    private TextView mLabel;

    public SliderPreference(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        TypedArray a = context.obtainStyledAttributes(attrs, R.styleable.SliderPreference);
        mMin = a.getFloat(R.styleable.SliderPreference_sliderMin, mMin);
        mMax = a.getFloat(R.styleable.SliderPreference_sliderMax, mMax);
        mStep = a.getFloat(R.styleable.SliderPreference_sliderStep, mStep);
        String unit = a.getString(R.styleable.SliderPreference_sliderUnit);
        a.recycle();
        if (unit != null) {
            mUnit = unit;
        }
        if (mStep <= 0f) {
            mStep = 0.01f;
        }
        setDialogLayoutResource(R.layout.pref_slider);
        setPositiveButtonText(android.R.string.ok);
        setNegativeButtonText(android.R.string.cancel);
    }

    // ------------------------------------------------------------------
    // Value
    // ------------------------------------------------------------------

    @Override
    protected Object onGetDefaultValue(@NonNull TypedArray a, int index) {
        String d = a.getString(index);
        mDefault = parse(d, mMin);
        return d;
    }

    @Override
    protected void onSetInitialValue(boolean restorePersistedValue, @Nullable Object defaultValue) {
        String s = restorePersistedValue ? getPersistedString(null) : (String) defaultValue;
        mValue = parse(s, mDefault);
        if (!restorePersistedValue) {
            persistString(format(mValue));
        }
        updateSummary();
    }

    public float getValue() {
        return mValue;
    }

    /** Saves a new value (e.g. "0.05") and updates the summary. */
    public void setValue(@Nullable String s) {
        mValue = parse(s, mDefault);
        persistString(format(mValue));
        updateSummary();
    }

    /** Summary, e.g. "0.05 em". Kept up to date here; PreferencesActivity leaves this row alone. */
    private void updateSummary() {
        setSummary(label(mValue));
    }

    // ------------------------------------------------------------------
    // Dialog
    // ------------------------------------------------------------------

    @Override
    protected void onBindDialogView(@NonNull View view) {
        super.onBindDialogView(view);
        mLabel = view.findViewById(R.id.slider_value);
        mBar = view.findViewById(R.id.slider_bar);
        if (mBar == null) {
            return;
        }
        if (Build.VERSION.SDK_INT >= 21) {
            // E-ink: black track and thumb instead of the theme's accent colour
            ColorStateList black = ColorStateList.valueOf(Color.BLACK);
            mBar.setProgressTintList(black);
            mBar.setThumbTintList(black);   // (the unfilled track keeps the theme's light colour, so the fill stays visible)
        }
        mBar.setMax(steps(mMax));
        mBar.setProgress(steps(mValue));
        showLabel(mValue);
        mBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                showLabel(fromSteps(progress));
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {
            }
        });
    }

    private void showLabel(float v) {
        if (mLabel != null) {
            mLabel.setText(label(v));
        }
    }

    @Override
    protected void onDialogClosed(boolean positiveResult) {
        super.onDialogClosed(positiveResult);
        if (positiveResult && mBar != null) {
            String newValue = format(fromSteps(mBar.getProgress()));
            if (callChangeListener(newValue)) {
                setValue(newValue);
            }
        }
        mBar = null;
        mLabel = null;
    }

    // ------------------------------------------------------------------
    // Number handling
    // ------------------------------------------------------------------

    /** Number of steps from mMin to v (the SeekBar works in whole steps). */
    private int steps(float v) {
        return Math.round((clamp(v) - mMin) / mStep);
    }

    private float fromSteps(int n) {
        return clamp(mMin + n * mStep);
    }

    private float clamp(float v) {
        return Math.max(mMin, Math.min(mMax, v));
    }

    /** A stored string as a number in range, snapped to the step. Empty / bad → def. */
    private float parse(@Nullable String s, float def) {
        float v = def;
        if (s != null && !s.trim().isEmpty()) {
            try {
                v = Float.parseFloat(s.trim().replace(',', '.'));
            } catch (NumberFormatException e) {
                v = def;
            }
        }
        if (Float.isNaN(v)) {
            v = def;
        }
        return fromSteps(steps(v));
    }

    /** As stored: "0.05" (Locale.ROOT, so always a '.' decimal point). */
    @NonNull
    private static String format(float v) {
        return String.format(Locale.ROOT, "%.2f", v);
    }

    /** As shown: "0.05 em". */
    @NonNull
    private String label(float v) {
        return mUnit.isEmpty() ? format(v) : format(v) + " " + mUnit;
    }
}
