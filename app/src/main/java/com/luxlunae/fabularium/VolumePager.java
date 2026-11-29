package com.luxlunae.fabularium;

import android.app.Dialog;
import android.graphics.Rect;
import android.text.Layout;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.Window;
import android.webkit.WebView;
import android.widget.AbsListView;
import android.widget.GridView;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * "Volume Key Scrolling": volume down / up pages down / up through the biggest
 * scrollable thing on screen, one screenful at a time, with no animation (e-ink).
 *
 * Lists and grids page by exactly the rows that fit on screen. Text pages so the
 * line cut off at the bottom becomes the new top line: nothing is skipped and no
 * line is ever shown cut in half.
 *
 * Activities call handle() from dispatchKeyEvent(); dialogs call attach().
 */
public final class VolumePager {

    /** Custom views that know how to page themselves (e.g. the game's text window). */
    public interface Pageable {
        void pageBy(int direction);   // +1 = down, -1 = up
    }

    private VolumePager() {
    }

    /**
     * @return true if the key was used for paging (DOWN, repeats and UP are all swallowed
     *         so the system volume bar never appears); false to let the system have it.
     */
    public static boolean handle(@Nullable View root, @NonNull KeyEvent event) {
        int code = event.getKeyCode();
        if (code != KeyEvent.KEYCODE_VOLUME_DOWN && code != KeyEvent.KEYCODE_VOLUME_UP) {
            return false;
        }
        if (root == null || !GamePrefs.isVolumePaging(root.getContext())) {
            return false;
        }
        View target = findTarget(root);
        if (target == null) {
            return false;   // nothing scrollable on screen: volume keys keep their normal job
        }
        if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) {
            page(target, code == KeyEvent.KEYCODE_VOLUME_DOWN ? 1 : -1);   // one page per press, not per auto-repeat
        }
        return true;
    }

    /** Dialogs get their own key events (the activity never sees them), so hook them here. */
    public static void attach(@NonNull final Dialog dialog) {
        dialog.setOnKeyListener((d, keyCode, event) -> {
            Window w = dialog.getWindow();
            return w != null && handle(w.getDecorView(), event);
        });
    }

    // ------------------------------------------------------------------
    // Finding what to page
    // ------------------------------------------------------------------

    private static boolean isPageable(View v) {
        return v instanceof Pageable || v instanceof AbsListView
                || v instanceof ScrollView || v instanceof WebView;
    }

    /** Biggest pageable view actually on screen (skips hidden ViewPager tabs). */
    @Nullable
    private static View findTarget(@NonNull View root) {
        View[] best = {null};
        int[] bestArea = {0};
        walk(root, best, bestArea, new Rect());
        return best[0];
    }

    private static void walk(View v, View[] best, int[] bestArea, Rect r) {
        if (v.getVisibility() != View.VISIBLE) {
            return;
        }
        if (isPageable(v)) {
            if (v.getGlobalVisibleRect(r)) {   // false when the view is entirely off screen
                int area = r.width() * r.height();
                if (area > bestArea[0]) {
                    bestArea[0] = area;
                    best[0] = v;
                }
            }
            return;   // don't look inside it (list rows etc.)
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                walk(g.getChildAt(i), best, bestArea, r);
            }
        }
    }

    // ------------------------------------------------------------------
    // Paging
    // ------------------------------------------------------------------

    private static void page(View v, int dir) {
        if (v instanceof Pageable) {
            ((Pageable) v).pageBy(dir);
        } else if (v instanceof AbsListView) {
            pageList((AbsListView) v, dir);
        } else if (v instanceof ScrollView) {
            pageScroll((ScrollView) v, dir);
        } else if (v instanceof WebView) {
            if (dir > 0) {
                ((WebView) v).pageDown(false);
            } else {
                ((WebView) v).pageUp(false);
            }
        }
    }

    /** Grids (Play, Create) and lists (Explore, Settings): page by the whole rows that fit. */
    private static void pageList(AbsListView list, int dir) {
        int count = list.getCount();
        int n = list.getChildCount();
        if (count == 0 || n == 0) {
            return;
        }
        int cols = (list instanceof GridView) ? Math.max(1, ((GridView) list).getNumColumns()) : 1;
        int first = list.getFirstVisiblePosition();
        int last = first + n - 1;
        int top = list.getPaddingTop();
        int bottom = list.getHeight() - list.getPaddingBottom();

        // First row fully on screen, and first row NOT fully on screen (cut off, or just below)
        int firstFull = rowStart(first, cols) + (list.getChildAt(0).getTop() < top ? cols : 0);
        int nextRow = rowStart(last, cols) + (list.getChildAt(n - 1).getBottom() > bottom ? 0 : cols);
        int perPage = Math.max(cols, nextRow - firstFull);   // e.g. 3 rows x 4 games = 12

        int target = (dir > 0) ? nextRow : firstFull - perPage;
        target = Math.max(0, Math.min(target, count - 1));
        list.setSelection(rowStart(target, cols));   // jumps (no animation); row goes to the top
    }

    private static int rowStart(int pos, int cols) {
        return pos - (pos % cols);
    }

    /** About/metadata pop-up and other ScrollViews: page a screen, snapped to text lines. */
    private static void pageScroll(ScrollView sv, int dir) {
        if (sv.getChildCount() == 0) {
            return;
        }
        int padTop = sv.getPaddingTop();
        int viewport = sv.getHeight() - padTop - sv.getPaddingBottom();
        int y = sv.getScrollY();
        int target = y + dir * viewport;

        TextView tv = findText(sv.getChildAt(0));
        if (tv != null && tv.getLayout() != null) {
            int textTop = topWithin(tv, sv) + tv.getTotalPaddingTop();   // first line, in scroll coordinates
            target = snapToLines(tv.getLayout(), textTop, y + padTop, viewport, dir) - padTop;
        }
        sv.scrollTo(0, Math.max(0, target));   // ScrollView clamps the bottom end itself
    }

    /**
     * Works out the next screen's top edge so whole lines fill the screen.
     * Down: the line cut off at the bottom (or the one after the last full line) becomes the top.
     * Up: the current top line becomes the bottom.
     *
     * @param textTop  where the layout's first line sits, in the same coordinates as winTop
     * @param winTop   top edge of the visible area now
     * @param viewport height of the visible area
     * @return new top edge (caller clamps to the scroll range)
     */
    public static int snapToLines(@NonNull Layout layout, int textTop, int winTop, int viewport, int dir) {
        int lines = layout.getLineCount();
        if (lines == 0 || viewport <= 0) {
            return winTop + dir * viewport;
        }
        if (dir > 0) {
            int edge = winTop + viewport - textTop;   // bottom of screen, in layout coordinates
            int line = layout.getLineForVertical(Math.max(0, edge - 1));
            int newTop = textTop + (layout.getLineBottom(line) <= edge
                    ? layout.getLineBottom(line)      // last line fully visible: start after it
                    : layout.getLineTop(line));       // last line cut off: start on it
            return (newTop > winTop) ? newTop : winTop + viewport;   // one line taller than the screen: plain page
        } else {
            int edge = winTop - viewport - textTop;   // where a plain page-up would put the top
            if (edge <= 0) {
                return winTop - viewport;             // reaches the start: caller clamps to 0
            }
            int line = layout.getLineForVertical(edge);
            if (layout.getLineTop(line) < edge && line < lines - 1) {
                line++;                               // that line would be cut in half: start on the next one
            }
            int newTop = textTop + layout.getLineTop(line);
            return (newTop < winTop) ? newTop : winTop - viewport;
        }
    }

    @Nullable
    private static TextView findText(View v) {
        if (v instanceof TextView && v.getVisibility() == View.VISIBLE) {
            return (TextView) v;
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                TextView t = findText(g.getChildAt(i));
                if (t != null) {
                    return t;
                }
            }
        }
        return null;
    }

    /** v's top edge measured inside ancestor's (unscrolled) content. */
    private static int topWithin(View v, View ancestor) {
        int y = 0;
        View cur = v;
        while (cur != null && cur != ancestor) {
            y += cur.getTop();
            ViewParent p = cur.getParent();
            cur = (p instanceof View) ? (View) p : null;
        }
        return y;
    }
}
