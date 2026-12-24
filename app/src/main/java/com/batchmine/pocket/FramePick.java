package com.batchmine.pocket;

import android.app.Activity;
import android.app.Dialog;
import android.net.Uri;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.function.DoubleConsumer;

/** The picture for a card of a video line: five from the line, tap the one you want (24 Dec 2026). */
final class FramePick {
    private FramePick() { }

    /** A video on the phone (a streamed one's card, and its picture, is made on the PC; a podcast has none). */
    static boolean offered(Cards.Request r) {
        if (!r.kind.equals("video") || r.video.isEmpty() || r.video.startsWith("http") || r.end <= r.start) return false;
        String f = r.videoName.isEmpty() ? r.video : r.videoName;
        return !f.matches("(?i).*\\.(mp3|m4a|opus|ogg|wav|aac|flac)") && !App.get().prefs().contains("vpod_" + r.videoName);
    }

    /** Five moments from just after the start of the line to just before its end. */
    static double[] times(double from, double to) {
        double in = Math.min(0.15, (to - from) / 10), a = from + in, step = (to - in - a) / 4;
        return new double[]{a, a + step, a + 2 * step, a + 3 * step, a + 4 * step};
    }

    static void show(Activity a, Cards.Request r, double from, double to, double now, DoubleConsumer then) {
        App app = App.get();
        LinearLayout l = Ui.col(a);
        l.setPadding(Ui.dp(a, 16), 0, Ui.dp(a, 16), Ui.dp(a, 16));
        TextView wait = Ui.hint(a, "Taking the pictures…");
        l.addView(wait);
        Dialog d = Ui.sheet(a, "Picture for the card", Ui.scroll(a, l), true);
        Uri u = Uri.parse(r.video);
        double[] at = times(from, to);
        app.bg(() -> {
            int[] n = {0};
            MediaCut.frames(a, u, at, (t, b) -> {
                n[0]++;
                app.post(() -> {
                    if (!d.isShowing()) return;
                    ImageView v = new ImageView(a);
                    v.setImageBitmap(b);
                    v.setAdjustViewBounds(true);
                    v.setBackground(Ui.round(Ui.CARD, Ui.dp(a, 12)));
                    v.setClipToOutline(true);
                    v.setContentDescription("The picture at " + Ui.time(t) + (Math.abs(t - now) < 0.05 ? ", chosen" : ""));
                    v.setOnClickListener(x -> { Buzz.tick(x); then.accept(t); Ui.dismiss(d); });
                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    lp.bottomMargin = Ui.dp(a, 10);
                    l.addView(v, lp);
                });
            });
            app.post(() -> { if (n[0] == 0) wait.setText("No picture can be taken from this video."); else wait.setVisibility(View.GONE); });
        });
    }
}
