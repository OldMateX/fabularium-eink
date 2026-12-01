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
import android.content.res.TypedArray;
import android.preference.DialogPreference;
import android.util.AttributeSet;
import android.view.View;
import android.widget.EditText;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * NEW: a Settings row for a text size multiplier, e.g. "GUI text size  ×1.2".
 * Tapping it opens   ▼  [ 1.2 ]  ▲   (layout/pref_text_size.xml):
 *   ▼ / ▲ change it by 0.1, and the box can be typed in (1.25 is fine).
 *   OK saves, Cancel doesn't. Out-of-range values are pulled back into range.
 *
 * Stored as a string ("1.2") under the row's key, so the settings sent to the game
 * process (ParcelableSharedPrefs) carry it as is. Reading: Multiplier.parse(), which also
 * understands the old percentage values ("120").
 *
 * XML (xml/preferences.xml, with xmlns:app="http://schemas.android.com/apk/res-auto"):
 *   <com.luxlunae.fabularium.TextSizePreference
 *       android:key="..." android:defaultValue="1.0" app:tspMin="0.5" app:tspMax="2.0" ... />
 *
 * Uses the framework android.preference classes like the rest of Settings.
 */
public class TextSizePreference extends DialogPreference {

    private float mMin = 0.5f;
    private float mMax = 2.0f;
    private float mDefault = 1.0f;
    private float mValue = 1.0f;

    /** The box in the open dialog (null while closed). */
    @Nullable
    private EditText mEdit;

    public TextSizePreference(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        TypedArray a = context.obtainStyledAttributes(attrs, R.styleable.TextSizePreference);
        mMin = a.getFloat(R.styleable.TextSizePreference_tspMin, mMin);
        mMax = a.getFloat(R.styleable.TextSizePreference_tspMax, mMax);
        a.recycle();
        setDialogLayoutResource(R.layout.pref_text_size);
        setPositiveButtonText(android.R.string.ok);
        setNegativeButtonText(android.R.string.cancel);
    }

    // ------------------------------------------------------------------
    // Value
    // ------------------------------------------------------------------

    @Override
    protected Object onGetDefaultValue(@NonNull TypedArray a, int index) {
        String d = a.getString(index);
        mDefault = Multiplier.parse(d, 1.0f, mMin, mMax);
        return d;
    }

    @Override
    protected void onSetInitialValue(boolean restorePersistedValue, @Nullable Object defaultValue) {
        String s = restorePersistedValue ? getPersistedString(null) : (String) defaultValue;
        mValue = Multiplier.parse(s, mDefault, mMin, mMax);
        if (!restorePersistedValue) {
            persistString(Multiplier.format(mValue));
        }
        updateSummary();
    }

    /** The current multiplier. */
    public float getValue() {
        return mValue;
    }

    /** Saves a new value (string as stored, e.g. "1.2") and updates the summary. */
    public void setValue(@Nullable String s) {
        mValue = Multiplier.parse(s, mDefault, mMin, mMax);
        persistString(Multiplier.format(mValue));
        updateSummary();
    }

    /** Summary: "×1.2". Kept up to date here; PreferencesActivity leaves this row alone. */
    private void updateSummary() {
        setSummary("×" + Multiplier.format(mValue));
    }

    // ------------------------------------------------------------------
    // Dialog
    // ------------------------------------------------------------------

    @Override
    protected void onBindDialogView(@NonNull View view) {
        super.onBindDialogView(view);
        mEdit = view.findViewById(R.id.et_value);
        if (mEdit != null) {
            mEdit.setText(Multiplier.format(mValue));
        }
        View minus = view.findViewById(R.id.btn_minus);
        View plus = view.findViewById(R.id.btn_plus);
        if (minus != null) {
            minus.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    stepBy(false);
                }
            });
        }
        if (plus != null) {
            plus.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    stepBy(true);
                }
            });
        }
    }

    /** ▼ / ▲: start from what's in the box (so typing then stepping works), move 0.1. */
    private void stepBy(boolean up) {
        if (mEdit == null) {
            return;
        }
        float cur = Multiplier.parse(mEdit.getText().toString(), mValue, mMin, mMax);
        mEdit.setText(Multiplier.format(Multiplier.step(cur, up, mMin, mMax)));
        mEdit.setSelection(mEdit.getText().length());
    }

    @Override
    protected void onDialogClosed(boolean positiveResult) {
        super.onDialogClosed(positiveResult);
        if (positiveResult && mEdit != null) {
            String newValue = Multiplier.format(Multiplier.parse(mEdit.getText().toString(), mValue, mMin, mMax));
            if (callChangeListener(newValue)) {   // PreferencesActivity's listener may rebuild Settings
                setValue(newValue);
            }
        }
        mEdit = null;
    }
}
