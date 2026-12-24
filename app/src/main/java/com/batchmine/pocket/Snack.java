package com.batchmine.pocket;

import android.app.Activity;
import android.app.Dialog;
import android.view.Gravity;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;

/** A strip at the bottom that says what happened and offers one or two things to do about it; it goes by itself (24 Dec 2026). A window of its own, so it also shows over a sheet. */
final class Snack {
    private Snack() { }

    private static Dialog now;
    static int STAYS = 9000;

    static void show(Activity a, String says, String one, Runnable first, String two, Runnable second) {
        hide();
        if (Ui.gone(a)) return;
        Dialog d = new Dialog(a, android.R.style.Theme_DeviceDefault_NoActionBar);
        LinearLayout box = Kit.bigText(a) ? Ui.col(a) : Ui.row(a);
        box.setGravity(Gravity.CENTER_VERTICAL);
        box.setPadding(Ui.dp(a, 16), Ui.dp(a, 6), Ui.dp(a, 6), Ui.dp(a, 6));
        int bg = Ui.mix(Ui.BG, Ui.TEXT, 0.88f);
        box.setBackground(Ui.round(bg, Ui.dp(a, 14)));
        TextView t = Ui.text(a, says, 14, Ui.BG);
        t.setPadding(0, Ui.dp(a, 8), Ui.dp(a, 8), Ui.dp(a, 8));
        box.addView(t, new LinearLayout.LayoutParams(box.getOrientation() == LinearLayout.HORIZONTAL ? 0 : ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, box.getOrientation() == LinearLayout.HORIZONTAL ? 1f : 0));
        LinearLayout bs = Ui.row(a);
        bs.setGravity(Gravity.END);
        for (int k = 0; k < 2; k++) {
            String s = k == 0 ? one : two;
            Runnable r = k == 0 ? first : second;
            if (s == null) continue;
            TextView b = Ui.text(a, s, 14, Ui.BG);
            b.setTypeface(Ui.bold());
            b.setGravity(Gravity.CENTER);
            b.setMinHeight(Ui.dp(a, 48));
            b.setMinWidth(Ui.dp(a, 56));
            b.setPadding(Ui.dp(a, 12), 0, Ui.dp(a, 12), 0);
            b.setBackground(Ui.press(0, 0, Ui.dp(a, 10)));
            b.setOnClickListener(v -> { Ui.dismiss(d); r.run(); });
            bs.addView(b);
        }
        box.addView(bs);
        LinearLayout out = Ui.col(a);
        out.setPadding(Ui.dp(a, 12), 0, Ui.dp(a, 12), Ui.dp(a, 12));
        out.addView(box);
        d.setContentView(out);
        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0));
            int wide = a.getResources().getDisplayMetrics().widthPixels, cap = Ui.dp(a, 560);
            w.setLayout(Math.min(wide, cap), ViewGroup.LayoutParams.WRAP_CONTENT);
            w.setGravity(Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
            w.addFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL);      // the screen under it works on
            w.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        }
        t.setAccessibilityLiveRegion(android.view.View.ACCESSIBILITY_LIVE_REGION_POLITE);
        try { d.show(); } catch (RuntimeException e) { Ui.toast(App.get(), says); return; }
        now = d;
        int stays = STAYS;
        if (android.os.Build.VERSION.SDK_INT >= 29) {                    // longer for whoever asked their phone for more time
            android.view.accessibility.AccessibilityManager am = a.getSystemService(android.view.accessibility.AccessibilityManager.class);
            if (am != null) stays = am.getRecommendedTimeoutMillis(STAYS, android.view.accessibility.AccessibilityManager.FLAG_CONTENT_CONTROLS | android.view.accessibility.AccessibilityManager.FLAG_CONTENT_TEXT);
        }
        App.get().ui.postDelayed(() -> { if (now == d) hide(); }, stays);
    }

    static void hide() { Dialog d = now; now = null; if (d != null) Ui.dismiss(d); }
}
