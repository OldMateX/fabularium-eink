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

package com.luxlunae.fabularium.play;

import android.content.Context;
import android.text.Layout;
import android.text.Spanned;
import android.text.style.StyleSpan;
import android.util.AttributeSet;

import androidx.appcompat.widget.AppCompatTextView;

/**
 * NEW: one row of the List view. The title can take as many lines as it needs, but the
 * authors under it are cut off with "…" after MAX_AUTHOR_LINES. The authors are the part
 * of the text carrying a StyleSpan (see GameSelectorFragment.setViewValue).
 */
public class GameRowView extends AppCompatTextView {

    private static final int MAX_AUTHOR_LINES = 3;

    public GameRowView(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        setMaxLines(Integer.MAX_VALUE);   // rows are reused: forget the last game's limit
        super.onMeasure(widthMeasureSpec, heightMeasureSpec);

        // How many lines the title takes depends on the width, so only now can we tell
        Layout layout = getLayout();
        CharSequence text = getText();
        if (layout == null || !(text instanceof Spanned)) {
            return;
        }
        Spanned spanned = (Spanned) text;
        StyleSpan[] authors = spanned.getSpans(0, spanned.length(), StyleSpan.class);
        if (authors.length == 0) {
            return;
        }
        int maxLines = layout.getLineForOffset(spanned.getSpanStart(authors[0])) + MAX_AUTHOR_LINES;
        if (layout.getLineCount() > maxLines) {
            setMaxLines(maxLines);
            super.onMeasure(widthMeasureSpec, heightMeasureSpec);
        }
    }
}
