package com.batchmine.pocket;

import android.app.Dialog;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.text.TextUtils;
import android.text.method.LinkMovementMethod;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.batchmine.pocket.core.Json;
import com.batchmine.pocket.core.PcLink;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * "On your PC" (21 Dec 2026): a strip above the tabs while a video is open on the PC, in Glossa's Player or in mpv. It shows the line being said,
 * goes 5 s back / on, pauses, and "Mine" takes the line apart into its words (word card → Make card). A tap on the text opens the
 * whole Remote.
 *
 * It asks /api/pocket/now (Glossa's Player, else mpv; asking changes nothing on the PC). A Glossa before linux74 does not have it: then
 * it uses /api/remote/state, which knows only the Player.
 */
final class PcBar {
    private static final int PLAYING = 1500, IDLE = 10000, AWAY = 15000, SOON = 2000;    // ms between two questions: something plays / nothing plays / no PC / it just missed one

    private final MainActivity a;
    final LinearLayout view;
    private final TextView line, where;
    private final ImageView play;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private HandlerThread thread;                                          // its own thread: a PC that is off must not hold up the app's work
    private Handler net;
    private boolean on;
    private long since = -1;
    private volatile boolean older;                                        // the PC has no /api/pocket/now
    /** Whether the PC answers: not asked yet, it does, it does not, it does not take the link. For the sign at the top (22 Dec 2026). */
    static final int ASKING = 0, HERE = 1, GONE = 2, REFUSED = 3;
    static int reach = ASKING;
    private int missed;
    Runnable changed = () -> { };
    private Map<String, Object> state = new LinkedHashMap<>();             // the last full answer (its lines), with the newest position laid over it

    PcBar(MainActivity a) {
        this.a = a;
        view = Ui.col(a);
        view.setBackgroundColor(Ui.tonal());
        view.setPadding(Ui.dp(a, 16), Ui.dp(a, 8), Ui.dp(a, 8), Ui.dp(a, 4));
        view.setVisibility(View.GONE);
        LinearLayout top = Ui.row(a);
        top.setGravity(Gravity.CENTER_VERTICAL);
        line = Ui.text(a, "", 15, Ui.TEXT);
        line.setMaxLines(2);
        line.setEllipsize(TextUtils.TruncateAt.END);
        top.addView(line, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView mine = Kit.textButton(a, "Mine", "Mine this line: its words, to make a card", true, v -> mine());
        LinearLayout.LayoutParams mp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        mp.leftMargin = Ui.dp(a, 8); mp.rightMargin = Ui.dp(a, 8);
        top.addView(mine, mp);
        view.addView(top);
        LinearLayout low = Ui.row(a);
        low.setGravity(Gravity.CENTER_VERTICAL);
        where = Ui.text(a, "", 12, Ui.DIM);
        where.setSingleLine(true);
        where.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        low.addView(where, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        low.addView(Kit.iconButton(a, R.drawable.ic_pl_rew, "5 seconds back on the PC", false, v -> send("rel", -5.0)), size());
        play = (ImageView) Kit.iconButton(a, R.drawable.ic_pl_pause, "Pause on the PC", false, v -> send("do", "play"));
        low.addView(play, size());
        low.addView(Kit.iconButton(a, R.drawable.ic_pl_ffw, "5 seconds on, on the PC", false, v -> send("rel", 5.0)), size());
        view.addView(low);
        view.setOnClickListener(v -> Remote.open(a));
        view.setContentDescription("Playing on your PC. Tap for the whole remote");
    }

    private LinearLayout.LayoutParams size() { return new LinearLayout.LayoutParams(Ui.dp(a, 44), Ui.dp(a, 44)); }

    /** The screen is in front: ask the PC. */
    void start() {
        if (on) return;
        on = true;
        since = -1;
        thread = new HandlerThread("pc-bar");
        thread.start();
        net = new Handler(thread.getLooper());
        older = false;
        net.post(this::ask);
    }

    /** Asks again now. */
    void again() { if (net != null) again(0); }

    /** The screen was left: no more questions. */
    void stop() {
        on = false;
        if (net != null) net.removeCallbacksAndMessages(null);
        if (thread != null) thread.quitSafely();
        net = null;
        thread = null;
    }

    private void ask() {
        PcLink pc = App.get().pc();
        int wait = AWAY;
        Map<String, Object> got = null;
        int now = GONE;
        if (pc != null) try {
            if (!older) try { got = pc.get("/api/pocket/now?since=" + since, 4000); }
            catch (IOException e) {
                String m = String.valueOf(e.getMessage());
                if (!m.equals("unknown") && !m.equals("not found") && !m.contains("too old")) throw e;
                older = true;
            }
            if (got == null) got = pc.get("/api/remote/state?since=" + since, 4000);
            wait = Json.bool(got.get("connected"), false) ? PLAYING : IDLE;
            since = (long) Json.num(got.get("v"), -1);
            now = HERE;
        } catch (IOException | RuntimeException e) {
            since = -1;
            String m = String.valueOf(e.getMessage());
            now = m.contains("did not accept the link") ? REFUSED : e.getClass() == IOException.class && (m.contains("answered ") || m.contains("too old")) ? HERE : GONE;
        }        // no PC, or an older one: the strip stays away, nothing is said
        final Map<String, Object> r = got;
        missed = now == GONE ? missed + 1 : 0;
        final int is = now == GONE && missed == 1 && reach == HERE ? HERE : now;       // one lost answer on a weak Wi-Fi is not "off" yet: asked again at once
        if (is != now) wait = SOON;
        ui.post(() -> {
            if (!on) return;
            took(r);
            if (reach != is) { reach = is; changed.run(); }
        });
        again(wait);
    }

    private void again(int ms) {
        Handler h = net;                                                   // (stop() on the screen's thread clears it)
        if (h == null) return;
        h.removeCallbacksAndMessages(null);
        h.postDelayed(this::ask, ms);
    }

    private void took(Map<String, Object> r) {
        if (r == null || !Json.bool(r.get("connected"), false)) { view.setVisibility(View.GONE); return; }
        if (Json.bool(r.get("same"), false)) state.putAll(Json.obj(r.get("ctl")));
        else state = new LinkedHashMap<>(r);
        Map<String, Object> l = lineOf(state, live(state));
        String text = text(l);
        line.setText(text.isEmpty() ? "No line yet" : text);
        double dur = Json.num(state.get("dur"), 0);
        where.setText(("mpv".equals(state.get("src")) ? "mpv on your PC · " : "On your PC · ") + Ui.time(Json.num(state.get("pos"), 0)) + (dur > 0 ? " / " + Ui.time(dur) : "") + " · " + Json.str(state.get("title"), ""));
        paused(Json.bool(state.get("paused"), false));
        view.setVisibility(View.VISIBLE);
    }

    private void paused(boolean p) {
        play.setImageResource(p ? R.drawable.ic_pl_play : R.drawable.ic_pl_pause);
        play.setContentDescription(p ? "Play on the PC" : "Pause on the PC");
    }

    // ---------------------------------------------------------------- the lines of an answer
    static long live(Map<String, Object> st) { return (long) Json.num(st.get("live"), -1); }

    /** The line with this id, or an empty map. */
    static Map<String, Object> lineOf(Map<String, Object> st, long id) {
        for (Object o : Json.arr(st.get("lines"))) if ((long) Json.num(Json.obj(o).get("id"), -2) == id) return Json.obj(o);
        return new LinkedHashMap<>();
    }

    static String text(Map<String, Object> line) { return clean(Json.obj(line.get("p")).get("text")); }

    private static String clean(Object s) { return Json.str(s, "").replaceAll("<[^>]+>", "").replaceAll("\\s+", " ").trim(); }

    /** What a card of this line needs. A file on the PC is a video card: the PC cuts its sound and picture. A web video has no file: a text card. */
    static Cards.Request request(Map<String, Object> st, Map<String, Object> line, String base) {
        Cards.Request r = new Cards.Request();
        r.lang = Json.str(st.get("lang"), App.get().lang());
        r.sentence = text(line);
        r.translation = clean(Json.obj(line.get("s")).get("text"));
        r.title = Json.str(st.get("title"), "");
        String path = Json.str(st.get("path"), "");
        if (Json.bool(st.get("file"), false) && !path.isEmpty()) {
            Map<String, Object> p = Json.obj(line.get("p"));
            r.kind = "video";
            r.videoName = path.substring(Math.max(path.lastIndexOf('/'), path.lastIndexOf('\\')) + 1);
            r.video = base + "/";                                          // an address, not a file of the phone: Cards.make then leaves the card to the PC
            r.start = Json.num(p.get("start"), 0);
            r.end = Json.num(p.get("end"), 0);
        }
        return r;
    }

    // ---------------------------------------------------------------- orders to the PC
    private void send(String what, Object value) {
        PcLink pc = App.get().pc();
        Handler h = net;
        if (pc == null || h == null) return;
        if ("do".equals(what)) { boolean p = !Json.bool(state.get("paused"), false); state.put("paused", p); paused(p); }     // shown at once
        Map<String, Object> m = new LinkedHashMap<>(), body = new LinkedHashMap<>();
        m.put(what, value);
        body.put("m", m);
        body.put("src", Json.str(state.get("src"), "player"));
        final String to = older ? "/api/remote/cmd" : "/api/pocket/now";
        h.post(() -> {
            try { pc.post(to, body, 4000); }
            catch (IOException e) { ui.post(() -> { if (on) Ui.toast(a, "The PC did not take that: " + MainActivity.explain(e)); }); }
            again(900);                                                    // the Player picks an order up within about a second
        });
    }

    /** The line, big, its words coloured; a word opens its card. The PC waits meanwhile and plays on afterwards (if this paused it). */
    private void mine() {
        PcLink pc = App.get().pc();
        final Map<String, Object> st = state;
        if (pc == null || text(lineOf(st, live(st))).isEmpty()) { Ui.toast(a, "No line on the PC yet"); return; }
        final boolean stopped = !Json.bool(st.get("paused"), false);
        if (stopped) send("do", "play");
        final long[] at = {live(st)};
        LinearLayout box = Ui.col(a);
        box.setPadding(Ui.dp(a, 18), 0, Ui.dp(a, 18), Ui.dp(a, 18));
        TextView big = Ui.text(a, "", 22, Ui.TEXT), tr = Ui.text(a, "", 15, Ui.DIM);
        big.setLineSpacing(0, 1.3f);
        big.setMovementMethod(LinkMovementMethod.getInstance());
        big.setPadding(0, Ui.dp(a, 4), 0, Ui.dp(a, 10));
        box.addView(big);
        Ui.add(box, tr, 10);
        Ui.add(box, Ui.hint(a, "Tap a word to look it up and make a card."), 10);
        final Colourer col = new Colourer(Json.str(st.get("lang"), App.get().lang()));
        final Runnable[] draw = {null};
        draw[0] = () -> {
            final Map<String, Object> l = lineOf(st, at[0]);
            final long id = at[0];
            final String s = text(l);
            big.setText(s);
            String t = clean(Json.obj(l.get("s")).get("text"));
            tr.setText(t);
            tr.setVisibility(t.isEmpty() ? View.GONE : View.VISIBLE);
            App.get().bg(() -> {                                            // the colours need the dictionaries: off the screen's thread
                CharSequence cs = col.spans(s, (word, from, to, text) -> {
                    Cards.Request r = request(st, l, pc.base);
                    WordSheet.show(a, r.lang, word, r, () -> { col.forget(); draw[0].run(); a.syncQuietly(); });
                });
                App.get().post(() -> { if (at[0] == id) big.setText(cs); });
            });
        };
        box.addView(Ui.buttons(a, Ui.button(a, "‹ Line before", v -> step(st, at, -1, draw[0])), Ui.button(a, "Line after ›", v -> step(st, at, 1, draw[0]))));
        draw[0].run();
        Dialog d = Ui.sheet(a, "Mine this line", box, false);
        d.setOnDismissListener(x -> { if (stopped && on && Json.bool(state.get("paused"), false)) send("do", "play"); });
    }

    private void step(Map<String, Object> st, long[] at, int by, Runnable draw) {
        List<Object> all = Json.arr(st.get("lines"));
        for (Object o : all) if ((long) Json.num(Json.obj(o).get("id"), -2) == at[0] + by) { at[0] += by; draw.run(); return; }
        Ui.toast(a, by < 0 ? "That is the earliest line here" : "That is the last line here");
    }
}
