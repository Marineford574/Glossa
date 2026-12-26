package com.batchmine.pocket;

import android.app.Activity;
import android.app.Dialog;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.SeekBar;
import android.widget.TextView;

import java.util.List;
import java.util.function.Consumer;

/** Choosing a TV, and what can be set while it plays (24 Dec 2026). */
final class TvSheet {
    private TvSheet() { }

    /** The list of TVs in the home network; the one that is tapped is connected and given to THEN. */
    static void choose(Activity a, Consumer<Tv.Screen> then) {
        LinearLayout l = Ui.col(a);
        l.setPadding(Ui.dp(a, 16), 0, Ui.dp(a, 16), Ui.dp(a, 20));
        TextView says = Ui.hint(a, "Looking for TVs in your home network…");
        LinearLayout found = Ui.col(a);
        ProgressBar turn = new ProgressBar(a);
        l.addView(says);
        l.addView(found);
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(Ui.dp(a, 32), Ui.dp(a, 32));
        tl.gravity = Gravity.CENTER_HORIZONTAL; tl.topMargin = Ui.dp(a, 12);
        l.addView(turn, tl);
        Dialog d = Ui.sheet(a, "Play on the TV", l, false);
        CastScreen.Finder[] f = new CastScreen.Finder[1];
        boolean[] busy = new boolean[1], gone = new boolean[1];
        d.setOnDismissListener(x -> { gone[0] = true; if (f[0] != null) f[0].stop(); });
        CastScreen.open(a, cast -> {
            if (gone[0] || a.isFinishing()) return;
            if (cast == null) { turn.setVisibility(View.GONE); says.setText("This phone cannot send to a TV: that needs Google Play services."); return; }
            Runnable draw = () -> {
                if (busy[0] || f[0] == null) return;
                found.removeAllViews();
                for (androidx.mediarouter.media.MediaRouter.RouteInfo r : f[0].found()) found.addView(row(a, r.getName(), r.getDescription(), () -> {
                    if (busy[0]) return;
                    busy[0] = true;
                    says.setText("Connecting to " + r.getName() + "…");
                    found.removeAllViews();
                    turn.setVisibility(View.VISIBLE);
                    f[0].connect(r, s -> {
                        busy[0] = false;
                        if (s == null) { if (!gone[0]) says.setText(r.getName() + " did not answer. Is it on? Tap it to try again."); f[0].stop(); if (!gone[0]) { Ui.dismiss(d); Ui.alert(a, "Play on the TV", r.getName() + " did not answer. Switch it on and try again."); } return; }
                        if (a.isFinishing()) { s.leave(); return; }
                        Ui.dismiss(d);
                        then.accept(s);
                    });
                }));
            };
            f[0] = new CastScreen.Finder(a, cast, draw);
            draw.run();
            says.postDelayed(() -> { if (!gone[0] && !busy[0] && found.getChildCount() == 0) says.setText("No TV found yet. It must be on, have Google Cast (Chromecast, Google TV and many others), and be in the same Wi-Fi as the phone."); }, 9000);
        });
    }

    static View row(Activity a, String name, String about, Runnable tap) {
        LinearLayout r = Ui.row(a);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setMinimumHeight(Ui.dp(a, 56));
        r.setBackground(Ui.press(0, 0, Ui.dp(a, 12)));
        r.addView(Ui.icon(a, R.drawable.ic_pl_tv, 24, Ui.TEXT));
        LinearLayout t = Ui.col(a);
        t.setPadding(Ui.dp(a, 14), Ui.dp(a, 6), 0, Ui.dp(a, 6));
        t.addView(Ui.text(a, name, 16, Ui.TEXT));
        if (about != null && !about.trim().isEmpty() && !about.equals(name)) t.addView(Ui.text(a, about, 13, Ui.DIM));
        r.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        r.setOnClickListener(v -> tap.run());
        return r;
    }

    /** While it plays there: its subtitles, its sound, back to the phone. */
    static void playing(Activity a, Runnable back) {
        Tv t = Tv.now;
        if (t == null) return;
        LinearLayout l = Ui.col(a);
        l.setPadding(Ui.dp(a, 16), 0, Ui.dp(a, 16), Ui.dp(a, 20));
        Dialog[] d = new Dialog[1];
        if (t.hasSubs()) {
            TextView h = Ui.text(a, "Subtitles on the TV", 14, Ui.DIM);
            h.setPadding(0, Ui.dp(a, 4), 0, Ui.dp(a, 6));
            l.addView(h);
            Menu.radios(l, Tv.SUB_NAMES, null, App.get().prefs().getInt(Tv.SUBS, 1), k -> { if (Tv.now != null) Tv.now.sub(k); });
        }
        TextView h2 = Ui.text(a, "Sound of the TV", 14, Ui.DIM);
        h2.setPadding(0, Ui.dp(a, 14), 0, Ui.dp(a, 2));
        l.addView(h2);
        SeekBar s = new SeekBar(a);
        s.setContentDescription("Sound of the TV");
        s.setMax(100);
        s.setProgressTintList(android.content.res.ColorStateList.valueOf(Ui.ACCENT));
        s.setThumbTintList(android.content.res.ColorStateList.valueOf(Ui.ACCENT));
        s.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(Ui.mix(Ui.CARD, Ui.TEXT, 0.5f)));
        s.setProgress((int) Math.round(t.volume() * 100));
        s.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar b, int v, boolean me) { }
            @Override public void onStartTrackingTouch(SeekBar b) { }
            @Override public void onStopTrackingTouch(SeekBar b) { if (Tv.now != null) Tv.now.volume(b.getProgress() / 100.0); }
        });
        l.addView(s, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(a, 48)));
        LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bl.topMargin = Ui.dp(a, 14);
        l.addView(Kit.textButton(a, "Go on here on the phone", "Go on here on the phone", true, v -> { Ui.dismiss(d[0]); if (Tv.now != null) back.run(); }), bl);
        d[0] = Ui.sheet(a, "On " + t.name(), Ui.scroll(a, l), false);
        Guide.on(d[0], "tvplaying");
    }
}
