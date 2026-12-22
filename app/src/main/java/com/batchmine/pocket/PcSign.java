package com.batchmine.pocket;

import android.app.Activity;
import android.widget.TextView;

import com.batchmine.pocket.core.PcLink;

import java.io.IOException;

/** The small "PC on / PC off" sign outside the main screens (the reader). It asks the PC now and then while its screen is open; a tap asks at once. */
final class PcSign {
    private static final int EVERY = 20000, SOON = 3000;
    final TextView view;
    private final Activity a;
    private boolean on, asking;
    private int missed;
    private final Runnable ask = this::ask;

    PcSign(Activity a) {
        this.a = a;
        view = Ui.pill(a, "", Ui.DIM, Ui.CARD2);
        view.setPadding(Ui.dp(a, 10), Ui.dp(a, 4), Ui.dp(a, 10), Ui.dp(a, 4));
        view.setOnClickListener(v -> { Ui.toast(a, says(PcBar.reach)); missed = 0; view.removeCallbacks(ask); ask(); });
        paint();
    }

    void start() { on = true; view.removeCallbacks(ask); view.post(ask); }
    void stop() { on = false; view.removeCallbacks(ask); }

    private static String says(int is) {
        return is == PcBar.HERE ? "Connected to the PC" : is == PcBar.GONE ? "The PC does not answer. Looking again…" : is == PcBar.REFUSED ? "The PC did not accept the link: copy it again there (Settings → Phone access)" : "Looking for the PC…";
    }

    private void paint() {
        if (App.get().pc() == null) { view.setVisibility(android.view.View.GONE); return; }
        boolean here = PcBar.reach == PcBar.HERE;
        android.text.SpannableString t = new android.text.SpannableString((here ? "● " : "○ ") + (here ? "PC on" : PcBar.reach == PcBar.GONE ? "PC off" : PcBar.reach == PcBar.REFUSED ? "Link again" : "PC…"));
        if (here) t.setSpan(new android.text.style.ForegroundColorSpan(Ui.good()), 0, 1, 0);
        view.setText(t);
        view.setContentDescription(says(PcBar.reach));
        view.setVisibility(android.view.View.VISIBLE);
    }

    private void ask() {
        PcLink pc = App.get().pc();
        if (pc == null || asking || !on) return;
        asking = true;
        Thread t = new Thread(() -> {                         // its own thread: a PC that is off must not hold up the app's work
            int now;
            try { pc.get("/api/remote/state?since=-1", 4000); now = PcBar.HERE; }
            catch (IOException | RuntimeException e) {
                String m = String.valueOf(e.getMessage());
                now = m.contains("did not accept the link") ? PcBar.REFUSED : e.getClass() == IOException.class && (m.contains("answered ") || m.contains("too old")) ? PcBar.HERE : PcBar.GONE;
            }
            int is = now;
            App.get().post(() -> {
                asking = false;
                missed = is == PcBar.GONE ? missed + 1 : 0;
                boolean once = is == PcBar.GONE && missed == 1 && PcBar.reach == PcBar.HERE;           // one lost answer is not "off" yet
                if (!once) PcBar.reach = is;
                if (a.isFinishing()) return;
                paint();
                if (on) view.postDelayed(ask, once ? SOON : EVERY);
            });
        }, "pc-sign");
        t.setDaemon(true);
        t.start();
    }
}
