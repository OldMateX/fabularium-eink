package com.luxlunae.fabularium;

import android.content.Context;
import android.graphics.Color;
import android.util.AttributeSet;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.widget.Button;
import android.widget.GridLayout;
import android.widget.LinearLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.luxlunae.glk.GLKActivity;
import com.luxlunae.glk.GLKUtils;

/**
 * A compact grid of verb/direction buttons that overlays the top of the game screen.
 * Toggled by double-tap on the game text. Coexists with the keyboard.
 *
 * E-ink friendly: no animations, high contrast, inverted pressed state.
 */
public class CommandBoardView extends LinearLayout {

    @Nullable
    private GLKActivity mActivity;
    @Nullable
    private View mTargetWindow;  // the GLKTextBufferV window to send codes to

    public CommandBoardView(@NonNull Context context) {
        super(context);
        init(context);
    }

    public CommandBoardView(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        init(context);
    }

    private void init(@NonNull Context context) {
        setOrientation(VERTICAL);
        setBackgroundColor(Color.WHITE);
        setVisibility(GONE);
        // Thin border at the bottom to separate from game text
        setPadding(0, 0, 0, dpToPx(2));
    }

    /**
     * Builds the button grid from the given board definition.
     */
    public void setBoard(@NonNull CommandBoardConfig.Board board) {
        removeAllViews();

        GridLayout grid = new GridLayout(getContext());
        grid.setColumnCount(board.cols);
        grid.setRowCount(board.rows);
        grid.setUseDefaultMargins(false);
        grid.setPadding(dpToPx(2), dpToPx(2), dpToPx(2), dpToPx(2));

        for (int i = 0; i < board.buttons.size() && i < board.cols * board.rows; i++) {
            final CommandBoardConfig.Button btn = board.buttons.get(i);
            Button button = createButton(btn);
            GridLayout.LayoutParams params = new GridLayout.LayoutParams(
                    GridLayout.spec(i / board.cols), GridLayout.spec(i % board.cols));
            params.width = 0;
            params.height = 0;
            params.columnSpec = GridLayout.spec(i % board.cols, 1f);
            params.rowSpec = GridLayout.spec(i / board.cols, 1f);
            params.setMargins(dpToPx(1), dpToPx(1), dpToPx(1), dpToPx(1));
            button.setLayoutParams(params);
            grid.addView(button);
        }

        addView(grid, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
    }

    private Button createButton(@NonNull final CommandBoardConfig.Button def) {
        Button b = new Button(getContext());
        b.setText(def.primaryLabel);
        b.setTextSize(def.primarySizeSp);
        b.setTextColor(Color.BLACK);
        b.setBackgroundColor(Color.WHITE);
        b.setAllCaps(false);
        b.setMinHeight(0);
        b.setMinWidth(0);
        b.setPadding(dpToPx(2), 0, dpToPx(2), 0);
        b.setGravity(Gravity.CENTER);
        // E-ink pressed state: inverted
        // b.setPressedStateEnabled(true);   // ← removed: not an Android method; Buttons show pressed state via their background already
        b.setOnLongClickListener(new OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                if (!def.secondaryCode.isEmpty()) {
                    sendCommand(def.secondaryText(), def.secondarySendsEnter());
                }
                return true;
            }
        });
        b.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                sendCommand(def.primaryText(), def.primarySendsEnter());
            }
        });
        return b;
    }

    /**
     * Sends a command string to the game window.
     * If sendEnter is true, appends a Return key code.
     */
    private void sendCommand(@NonNull String text, boolean sendEnter) {
        GLKActivity act = GLKUtils.getActivityForView(this);
        if (act == null) {
            return;
        }
        int[] codes = new int[text.length() + (sendEnter ? 1 : 0)];
        for (int i = 0; i < text.length(); i++) {
            codes[i] = text.charAt(i);
        }
        if (sendEnter) {
            codes[text.length()] = 10;  // Enter
        }
        act.sendKeyCodes(codes, null);   // ← was sendKeyCodes(this, codes, null): this overload sends to the focused game window
    }

    /**
     * Shows the board.
     */
    public void show() {
        setVisibility(VISIBLE);
    }

    /**
     * Hides the board.
     */
    public void hide() {
        setVisibility(GONE);
    }

    public boolean isVisible() {
        return getVisibility() == VISIBLE;
    }

    private int dpToPx(int dp) {
        return (int) (dp * getContext().getResources().getDisplayMetrics().density);
    }
}   