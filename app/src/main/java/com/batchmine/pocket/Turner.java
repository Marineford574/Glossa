package com.batchmine.pocket;

import android.app.Activity;
import android.content.SharedPreferences;
import android.text.Layout;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

/**
 * Turning the page of a book like paper (24 Dec 2026): a tap at the left or right edge, or the volume keys. The text moves on by exactly
 * what was on the screen: the first line that was cut off or not there yet comes to the top.
 */
final class Turner {
    interface Page {
        /** {top, bottom} of the part of the list you can see. */
        int[] seen();
        /** How wide the empty room beside the text is: all of it turns the page. */
        default int margin() { return 0; }
        /** The bars away: the text has the whole screen. */
        void clear();
        /** There is no more text this way: the page or chapter after (before) it, opened at its start (end). */
        void beyond(boolean forward);
        /** The volume keys are for the sound now (it is read aloud). */
        boolean sounds();
    }

    static final String TAP = "rd_tap", KEYS = "rd_vol";
    private static final int EDGE = 32;

    private final Activity a;
    private final SharedPreferences sp;
    private final ListView list;
    private final Page page;
    private float x0, y0;
    private int side;                                                          // the edge the finger went down on: -1 left, 1 right, 0 none

    Turner(Activity a, SharedPreferences sp, ListView list, Page page) { this.a = a; this.sp = sp; this.list = list; this.page = page; }

    boolean key(KeyEvent e) {
        int k = e.getKeyCode();
        if (k != KeyEvent.KEYCODE_VOLUME_DOWN && k != KeyEvent.KEYCODE_VOLUME_UP && k != KeyEvent.KEYCODE_PAGE_DOWN && k != KeyEvent.KEYCODE_PAGE_UP) return false;
        boolean volume = k == KeyEvent.KEYCODE_VOLUME_DOWN || k == KeyEvent.KEYCODE_VOLUME_UP;
        if (volume && (!sp.getBoolean(KEYS, true) || page.sounds())) return false;
        if (e.getAction() == KeyEvent.ACTION_DOWN && e.getRepeatCount() == 0) turn(k == KeyEvent.KEYCODE_VOLUME_DOWN || k == KeyEvent.KEYCODE_PAGE_DOWN);
        return true;                                                            // (the key's release too, or the phone shows its volume)
    }

    /** Looks at every touch first; true: it was a turn, and nothing else may take it. */
    boolean touch(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: {
                side = 0;
                if (!sp.getBoolean(TAP, true)) return false;
                int[] at = new int[2];
                list.getLocationInWindow(at);
                x0 = e.getX(); y0 = e.getY();
                float y = y0 - at[1];
                int[] s = page.seen();
                if (y < Math.max(0, s[0]) || y > s[1]) return false;
                int edge = Math.max(Ui.dp(a, EDGE), page.margin());
                float x = x0 - at[0];
                side = x >= 0 && x < edge ? -1 : x <= list.getWidth() && x > list.getWidth() - edge ? 1 : 0;
                return false;
            }
            case MotionEvent.ACTION_MOVE:
                int slop = ViewConfiguration.get(a).getScaledTouchSlop();
                if (Math.abs(e.getX() - x0) > slop || Math.abs(e.getY() - y0) > slop) side = 0;
                return false;
            case MotionEvent.ACTION_UP:
                int to = side;
                side = 0;
                if (to == 0 || e.getEventTime() - e.getDownTime() > ViewConfiguration.getLongPressTimeout()) return false;
                turn(to > 0);
                return true;
            default: side = 0; return false;                                    // a second finger, or taken away
        }
    }

    void turn(boolean forward) {
        int[] s = page.seen();
        if (!list.canScrollList(forward ? 1 : -1)) { page.beyond(forward); return; }
        int by = forward ? firstCut(s[0], s[1]) : -(list.getHeight() - Ui.dp(a, 40));
        page.clear();
        scroll(list, by - (forward ? Ui.dp(a, 10) : 0));
        if (!forward) even();
    }

    /** Scrolls at once. A ListView moves at most by its height without the padding in one go, and the padding here is as high as the bars. */
    static void scroll(ListView l, int by) {
        int step = Math.max(20, (l.getHeight() - l.getPaddingTop() - l.getPaddingBottom()) / 2);
        for (int left = Math.abs(by), d = by < 0 ? -1 : 1; left > 0 && l.canScrollList(d); left -= step) l.scrollListBy(d * Math.min(step, left));
    }

    /** The top of the first line that does not stand whole above BOTTOM; about a screen when no line says. */
    private int firstCut(int top, int bottom) {
        for (int c = 0; c < list.getChildCount(); c++) {
            View v = list.getChildAt(c);
            if (!(v instanceof TextView) || v.getBottom() <= top) continue;
            Layout l = ((TextView) v).getLayout();
            if (l == null) continue;
            int y = v.getTop() + ((TextView) v).getTotalPaddingTop();
            for (int k = 0; k < l.getLineCount(); k++) if (y + l.getLineBottom(k) > bottom && y + l.getLineTop(k) > top + Ui.dp(a, 60)) return y + l.getLineTop(k);
        }
        return Math.max(Ui.dp(a, 60), bottom - top - Ui.dp(a, 40));
    }

    /** After going back: no half line at the top. */
    private void even() {
        for (int c = 0; c < list.getChildCount(); c++) {
            View v = list.getChildAt(c);
            Layout l = v instanceof TextView ? ((TextView) v).getLayout() : null;
            if (l == null || v.getBottom() <= 0) continue;
            int y = v.getTop() + ((TextView) v).getTotalPaddingTop();
            for (int k = 0; k < l.getLineCount(); k++) {
                int t = y + l.getLineTop(k), b = y + l.getLineBottom(k);
                if (t < 0 && b > 0) { scroll(list, t - Ui.dp(a, 4)); return; }
                if (t >= 0) return;
            }
        }
    }

    static void rows(LinearLayout g, SharedPreferences sp) {
        Ui.switchRow(g, "Tap the edge to turn the page", "Right edge: on. Left edge: back. Words in the middle open as before.", sp.getBoolean(TAP, true), (b, on) -> sp.edit().putBoolean(TAP, on).apply());
        Ui.switchRow(g, "Volume keys turn the page", "While the book is read aloud they change the volume.", sp.getBoolean(KEYS, true), (b, on) -> sp.edit().putBoolean(KEYS, on).apply());
    }
}
