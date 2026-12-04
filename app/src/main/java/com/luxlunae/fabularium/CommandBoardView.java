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
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.AbsoluteSizeSpan;
import android.util.AttributeSet;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.luxlunae.glk.GLKActivity;
import com.luxlunae.glk.GLKUtils;
import com.luxlunae.glk.view.keyboard.GLKKeyboard;

import java.util.List;

/**
 * NEW: the command board, a grid of verb / direction buttons laid over the top of the
 * game screen. GLKActivity adds it as an overlay (addContentView), so it never changes
 * the built-in keyboard or the system keyboard; all three can be on screen at once.
 * Double-tap on the story text shows / hides it (GLKTextBufferV → GLKActivity.toggleCommandBoard()).
 *
 * Each button shows its primary label (field 1, size field 6) with the secondary label
 * (field 3, size field 7) underneath. Tap sends the primary code, long press the secondary.
 * A code ending in /n is sent and Enter pressed; otherwise it's added to the command line.
 *
 * E-ink: black on white, 1dp black outlines, pressed = inverted (white on black), no
 * ripple, no animation, no shadow. Plain TextViews rather than Buttons so the Material
 * button style (ripple, elevation, minimum size, all caps) never applies.
 *
 * ← CHANGED from the first version: GridLayout → rows of LinearLayouts (GridLayout's
 * weighted specs need API 21 and minSdk is 19; zero-height weighted rows also collapsed
 * inside a wrap_content grid), secondary labels shown, field 7 used, pressed state inverted.
 */
public class CommandBoardView extends LinearLayout {

    /** Smallest button height. Big enough for a finger; 3 rows ≈ 1.5cm on the Tab Ultra. */
    private static final int MIN_BUTTON_DP = 44;

    public CommandBoardView(@NonNull Context context) {
        super(context);
        init();
    }

    public CommandBoardView(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    private void init() {
        setOrientation(VERTICAL);
        setBackgroundColor(Color.WHITE);
        setVisibility(GONE);   // hidden until the first double-tap
        setClickable(true);    // ← NEW: taps in the gaps between buttons stop here, not on the story text underneath
        int p = dpToPx(2);
        setPadding(p, p, p, 0);
    }

    /** Builds the buttons for a board: board.rows rows of board.cols equal-width cells. */
    public void setBoard(@NonNull CommandBoardConfig.Board board) {
        removeAllViews();
        // NEW: key sizes and outlines from res/xml/keyboard_<cols>x<rows>.xml, if that file matches the board
        List<List<GLKKeyboard.Key>> layout = GLKKeyboard.rowsFor(getContext(), board.cols, board.rows);
        int n = Math.min(board.buttons.size(), board.cols * board.rows);   // extra buttons are ignored
        for (int r = 0; r * board.cols < n; r++) {
            LinearLayout row = new LinearLayout(getContext());
            row.setOrientation(HORIZONTAL);
            int totalWidth = 0, totalGap = 0;
            for (int c = 0; c < board.cols; c++) {
                int i = r * board.cols + c;
                GLKKeyboard.Key key = (layout != null) ? layout.get(r).get(c) : null;
                View cell = (i < n) ? createButton(board.buttons.get(i), key) : new View(getContext());   // blank filler keeps columns aligned
                LayoutParams lp = new LayoutParams(0, LayoutParams.MATCH_PARENT, (key != null) ? key.width : 1f);
                int m = dpToPx(1);
                int gap = (key != null) ? key.gap : 0;
                lp.setMargins(m + gap, m, m, m);
                row.addView(cell, lp);
                if (key != null) {
                    totalWidth += key.width;
                    totalGap += gap;
                }
            }
            if (layout != null) {   // widths are shares of the screen, as on the keyboard
                int screen = getResources().getDisplayMetrics().widthPixels;
                row.setWeightSum(Math.max(totalWidth, screen - totalGap));
            }
            addView(row, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        }

        // Solid 1dp black rule under the board, separating it from the story text (AGENTS.md: rules, not shadows)
        View rule = new View(getContext());
        rule.setBackgroundColor(Color.BLACK);
        LayoutParams lp = new LayoutParams(LayoutParams.MATCH_PARENT, Math.max(1, dpToPx(1)));
        lp.topMargin = dpToPx(2);
        addView(rule, lp);
    }

    /** One button: two-line label, outlined, inverted while pressed. */
    @NonNull
    private TextView createButton(@NonNull final CommandBoardConfig.Button def, @Nullable GLKKeyboard.Key key) {
        TextView b = new TextView(getContext());
        b.setText(label(def, key));
        b.setGravity(Gravity.CENTER);
        b.setIncludeFontPadding(false);
        b.setMinHeight((key != null) ? key.height : dpToPx(MIN_BUTTON_DP));
        int p = dpToPx(2);
        b.setPadding(p, p, p, p);
        b.setSingleLine(false);
        b.setMaxLines(def.secondaryLabel.isEmpty() ? 1 : 2);

        // Pressed = white text on black; otherwise black on white. Applies to both lines.
        b.setTextColor(new ColorStateList(
                new int[][]{new int[]{android.R.attr.state_pressed}, new int[0]},
                new int[]{Color.WHITE, Color.BLACK}));
        b.setBackground(background(key));   // setBackground: API 16, fine for minSdk 19

        b.setClickable(true);
        b.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                sendCommand(def.primaryAction(), def.primaryText(), def.primarySendsEnter());   // ← was sendCommand(text, enter)
            }
        });
        if (def.hasSecondary()) {
            b.setOnLongClickListener(new OnLongClickListener() {
                @Override
                public boolean onLongClick(View v) {
                    v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);   // the e-ink screen gives no other cue
                    sendCommand(def.secondaryAction(), def.secondaryText(), def.secondarySendsEnter());
                    return true;   // consumed: no tap afterwards
                }
            });
        }
        return b;
    }

    /** "give" at field 6's size, then a new line and "take" at field 7's size (sp, straight from commandboard.ini). */
    @NonNull
    private CharSequence label(@NonNull CommandBoardConfig.Button def, @Nullable GLKKeyboard.Key key) {
        SpannableStringBuilder s = new SpannableStringBuilder(def.primaryLabel);
        s.setSpan(new AbsoluteSizeSpan(textPx(def.primarySizeSp, (key != null) ? key.labelSize : null, CommandBoardConfig.DEF_PRIMARY_SP)), 0, s.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        if (!def.secondaryLabel.isEmpty()) {
            int start = s.length();
            s.append('\n').append(def.secondaryLabel);
            s.setSpan(new AbsoluteSizeSpan(textPx(def.secondarySizeSp, (key != null) ? key.hintLabelSize : null, CommandBoardConfig.DEF_SECONDARY_SP)), start, s.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        return s;
    }

    /**
     * A commandboard.ini size (sp) in pixels. ← CHANGED: no multiplier any more; the
     * numbers in fields 6 / 7 are used as written (e.g. 28|20 for twice the default).
     */
    private int textPx(int iniSp, @Nullable Integer layoutPx, int defaultSp) {
        if (iniSp > 0) {
            return spToPx(iniSp);
        }
        return (layoutPx != null) ? layoutPx : spToPx(defaultSp);
    }

    private int spToPx(int sp) {
        return Math.round(sp * getResources().getDisplayMetrics().scaledDensity);
    }

    /** White with an outline (1dp black unless the layout says otherwise); solid black while pressed. No fade. */
    @NonNull
    private StateListDrawable background(@Nullable GLKKeyboard.Key key) {
        GradientDrawable normal = new GradientDrawable();
        normal.setColor(Color.WHITE);
        if (key == null || key.borderWidth < 0) {
            normal.setStroke(Math.max(1, dpToPx(1)), Color.BLACK);
        } else if (key.borderWidth > 0) {
            normal.setStroke(key.borderWidth, key.borderColor);
        }
        int radius = (key != null) ? key.cornerRadius : 0;
        normal.setCornerRadius(radius);

        GradientDrawable pressed = new GradientDrawable();
        pressed.setColor(Color.BLACK);
        pressed.setCornerRadius(radius);

        StateListDrawable d = new StateListDrawable();
        d.addState(new int[]{android.R.attr.state_pressed}, pressed);
        d.addState(new int[0], normal);
        d.setEnterFadeDuration(0);   // instant switch: fades ghost on e-ink
        d.setExitFadeDuration(0);
        return d;
    }

    /**
     * Sends text to the focused game window as if typed, then Enter if sendEnter.
     * Same route as the built-in keyboard (GLKActivity.sendKeyCodes), so input is echoed,
     * goes into command history, and works with either keyboard showing.
     */
    private void sendCommand(@NonNull CommandBoardConfig.Action action, @NonNull String text, boolean sendEnter) {
        GLKActivity act = GLKUtils.getActivityForView(this);
        // ← NEW: special codes. previous / next = the Up / Down command history; enter = Return.
        if (act != null && action != CommandBoardConfig.Action.TEXT) {
            switch (action) {
                case PREVIOUS:
                    act.recallCommand(true);
                    break;
                case NEXT:
                    act.recallCommand(false);
                    break;
                default:   // ENTER
                    act.sendKeyCodesAndSyncIme(new int[]{'\n'});
                    break;
            }
            return;
        }
        if (act == null || (text.isEmpty() && !sendEnter)) {
            return;
        }
        // ← CHANGED: code points, not chars, so a symbol outside the BMP isn't split in two.
        //   (Loop rather than String.codePoints(), which needs API 24.)
        int count = text.codePointCount(0, text.length());
        int[] codes = new int[count + (sendEnter ? 1 : 0)];
        for (int i = 0, k = 0; i < text.length(); k++) {
            int cp = text.codePointAt(i);
            codes[k] = cp;
            i += Character.charCount(cp);
        }
        if (sendEnter) {
            codes[count] = '\n';   // 10 = Return (GLKUtils.translateKeyToGLKCode)
        }
        // ← CHANGED: was act.sendKeyCodes(codes, null). That added the text but didn't tell the
        //   system keyboard, so typing a noun after "examine " wiped it. This also re-syncs it.
        act.sendKeyCodesAndSyncIme(codes);   // focused window (the story window while it waits for a command)
    }

    public void show() {
        setVisibility(VISIBLE);
    }

    public void hide() {
        setVisibility(GONE);
    }

    public boolean isShowing() {   // ← renamed from isVisible(), which reads like View's own visibility methods
        return getVisibility() == VISIBLE;
    }

    /** Shows the board if hidden, hides it if shown. Returns true if it's now showing. */
    public boolean toggle() {
        if (isShowing()) {
            hide();
        } else {
            show();
        }
        return isShowing();
    }

    private int dpToPx(int dp) {
        return Math.round(dp * getResources().getDisplayMetrics().density);
    }
}
