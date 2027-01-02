package com.batchmine.pocket;

import android.app.Activity;
import android.app.Dialog;
import android.content.res.Configuration;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.text.method.LinkMovementMethod;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;

import com.batchmine.pocket.core.Json;
import com.batchmine.pocket.core.PcLink;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Remote for the PC (2 Jan 2027: a screen of the app; before, it was the PC's own web page in a frame, slow to load and with Glossa's guides over it).
 *
 * It shows what Glossa's Player or mpv plays on the PC: the lines around the one being said, their words coloured and tappable (word card → Make card),
 * and everything the PC lets a phone do. Nothing plays: the episodes to go on with, a tap starts one on the PC. It asks /api/pocket/now about twice a
 * second while it is on the screen, on a thread of its own, and sends its orders there (the PC's side: mine_part_pocketvideo.py).
 */
final class Remote {
    private static final int QUICK = 500, IDLE = 2000, AWAY = 4000;          // ms between two questions: something plays / nothing does / the PC is not there
    private static final int HOLD = 1500;                                     // so long the screen keeps showing what was just asked for, until the PC has done it

    private final Activity a;
    private final Dialog d;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private HandlerThread thread;
    private Handler net;
    private long since = -1;
    private String want = "";                                                 // "player" or "mpv" when both are open and you chose
    private Map<String, Object> st = new LinkedHashMap<>();
    private String shown = "";                                                // which page is on the screen: "play", "idle", "away"
    private long pausedHold, volHold;
    private double volume = -1;

    private FrameLayout page;
    private TextView title, pos, dur, speed, vol;
    private ImageView play;
    private SeekBar bar;
    private boolean dragging;
    private TextView full, star, other, more;
    private ScrollView scroll;
    private LinearLayout list;
    private String drawn = "";                                                // the lines that are in the list now
    private long live = -2, touched;
    private final List<Row> rows = new ArrayList<>();
    private Colourer col;
    private String colLang = "";
    private final Map<String, CharSequence> words = new HashMap<>();

    private static final class Row { long id; LinearLayout box; TextView text, tr; ImageView star; Map<String, Object> line; boolean marked; }

    private Remote(Activity a) {
        this.a = a;
        d = new Dialog(a, android.R.style.Theme_DeviceDefault_NoActionBar);
    }

    static void open(Activity a) {
        if (App.get().pc() == null) { Ui.toast(a, "Link the PC first (Settings → PC link)"); return; }
        new Remote(a).show();
    }

    private void show() {
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout box = new LinearLayout(a) {
            @Override protected void onWindowVisibilityChanged(int v) { super.onWindowVisibilityChanged(v); if (v == VISIBLE) start(); else stop(); }       // in the pocket it asks nothing
            @Override protected void onConfigurationChanged(Configuration c) { super.onConfigurationChanged(c); String was = shown; shown = ""; if (!was.isEmpty()) turn(was); }
        };
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackgroundColor(Ui.BG);
        LinearLayout top = Ui.row(a);
        top.setTag("sheethead");
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(Ui.dp(a, 20), Ui.dp(a, 6), Ui.dp(a, 8), Ui.dp(a, 4));
        LinearLayout says = Ui.col(a);
        TextView h = Ui.text(a, "Remote", 18, Ui.TEXT);
        h.setTypeface(Ui.bold());
        says.addView(h);
        title = Ui.oneLine(Ui.text(a, "Asking the PC…", 13, Ui.DIM));
        says.addView(title);
        top.addView(says, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        top.addView(Kit.iconButton(a, R.drawable.ic_pl_close, "Close", false, v -> d.dismiss()));
        box.addView(top);
        page = new FrameLayout(a);
        box.addView(page, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        d.setContentView(box);
        Ui.edges(box);
        d.setOnKeyListener((x, code, e) -> {                                  // the phone's volume keys turn the PC louder and quieter
            if (code != KeyEvent.KEYCODE_VOLUME_UP && code != KeyEvent.KEYCODE_VOLUME_DOWN || !"play".equals(shown)) return false;
            if (e.getAction() == KeyEvent.ACTION_DOWN) louder(code == KeyEvent.KEYCODE_VOLUME_UP ? 5 : -5);
            return true;
        });
        d.setOnDismissListener(x -> stop());
        if (d.getWindow() != null) d.getWindow().setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        d.show();
        Guide.on(d, "remote");
    }

    // ---------------------------------------------------------------- asking the PC
    private void start() {
        if (net != null) return;
        since = -1;
        thread = new HandlerThread("remote");
        thread.start();
        net = new Handler(thread.getLooper());
        net.post(this::ask);
    }

    private void stop() {
        if (net != null) net.removeCallbacksAndMessages(null);
        if (thread != null) thread.quitSafely();
        net = null;
        thread = null;
    }

    private void ask() {
        PcLink pc = App.get().pc();
        int wait = AWAY;
        Map<String, Object> got = null;
        String why = "";
        if (pc != null) try {
            got = pc.get("/api/pocket/now?fast=1&since=" + since + (want.isEmpty() ? "" : "&src=" + want), 4000);
            since = (long) Json.num(got.get("v"), -1);
            wait = Json.bool(got.get("connected"), false) ? QUICK : IDLE;
        } catch (IOException | RuntimeException e) { since = -1; why = MainActivity.explain(e); }
        final Map<String, Object> r = got;
        final String no = why;
        ui.post(() -> { if (d.isShowing()) took(r, no); });
        again(wait);
    }

    private void again(int ms) {
        Handler h = net;
        if (h == null) return;
        h.removeCallbacksAndMessages("ask");
        h.postAtTime(this::ask, "ask", android.os.SystemClock.uptimeMillis() + ms);
    }

    private void took(Map<String, Object> r, String why) {
        if (r == null) { title.setText("The PC does not answer"); awake(false); turn("away"); return; }
        if (!Json.bool(r.get("connected"), false)) {
            if (!want.isEmpty()) { want = ""; since = -1; }                     // the one you chose was closed: whatever else is open
            title.setText("Nothing plays on the PC");
            awake(false);
            turn("idle");
            return;
        }
        if (Json.bool(r.get("same"), false)) { st.putAll(Json.obj(r.get("ctl"))); st.put("both", r.get("both")); }
        else st = new LinkedHashMap<>(r);
        long now = System.currentTimeMillis();
        if (now > volHold) volume = Json.num(st.get("volume"), -1);
        if (now < pausedHold) st.put("paused", heldPause);
        title.setText(("mpv".equals(st.get("src")) ? "mpv · " : "") + Json.str(st.get("title"), ""));
        turn("play");
        draw();
        awake(!paused());
    }

    private boolean heldPause;
    private boolean paused() { return Json.bool(st.get("paused"), false); }
    /** A Glossa before this remote says less about itself and takes fewer orders. */
    private boolean knows(String what) { return st.get(what) != null; }

    private void awake(boolean on) {
        if (d.getWindow() == null) return;
        if (on) d.getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); else d.getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    }

    // ---------------------------------------------------------------- orders
    private void send(String what, Object value) { Map<String, Object> m = new LinkedHashMap<>(); m.put(what, value); send(m); }

    private void send(Map<String, Object> m) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("m", m);
        body.put("src", Json.str(st.get("src"), "player"));
        post(body, null);
    }

    private void post(Map<String, Object> body, Runnable done) {
        PcLink pc = App.get().pc();
        Handler h = net;
        if (pc == null || h == null) return;
        h.post(() -> {
            try { pc.post("/api/pocket/now", body, 4000); if (done != null) ui.post(done); }
            catch (IOException | RuntimeException e) { ui.post(() -> { if (d.isShowing()) Ui.toast(a, "The PC did not take that: " + MainActivity.explain(e)); }); }
            again(300);
        });
    }

    private void pause() {
        heldPause = !paused();
        pausedHold = System.currentTimeMillis() + HOLD;
        st.put("paused", heldPause);
        drawPlay();
        send("do", "play");
    }

    private void louder(int by) {
        if (volume < 0) return;
        volume = Math.max(0, Math.min("mpv".equals(st.get("src")) ? 130 : 100, volume + by));
        volHold = System.currentTimeMillis() + HOLD;
        st.put("mute", false);
        drawVolume();
        if (knows("delay")) send("dvol", by); else send("do", by > 0 ? "volUp" : "volDown");
    }

    private void mark(Row r) {
        r.marked = !r.marked;
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("mark", r.id);
        m.put("on", r.marked);
        if (r.line.get("e") != null) m.put("e", r.line.get("e"));
        style();
        send(m);
        Ui.toast(a, r.marked ? "Starred on the PC, for a card later" : "Star taken off");
    }

    // ---------------------------------------------------------------- the pages
    private void turn(String to) {
        if (to.equals(shown)) return;
        shown = to;
        page.removeAllViews();
        rows.clear(); drawn = ""; live = -2;
        page.addView("play".equals(to) ? player() : idle("away".equals(to)));
        if ("play".equals(to) && !st.isEmpty()) draw();
    }

    private View player() {
        boolean wide = a.getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE;
        LinearLayout l = wide ? Ui.row(a) : Ui.col(a);
        scroll = new ScrollView(a) {
            @Override public boolean dispatchTouchEvent(MotionEvent e) { touched = System.currentTimeMillis(); return super.dispatchTouchEvent(e); }
        };
        scroll.setVerticalScrollBarEnabled(false);
        list = Ui.col(a);
        list.setPadding(Ui.dp(a, 8), Ui.dp(a, 8), Ui.dp(a, 8), Ui.dp(a, 24));
        scroll.addView(list);
        LinearLayout c = Ui.col(a);
        c.setPadding(Ui.dp(a, 16), Ui.dp(a, 8), Ui.dp(a, 16), Ui.dp(a, 14));
        controls(c);
        if (wide) {
            l.addView(scroll, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1.2f));
            ScrollView s = new ScrollView(a);
            s.addView(c);
            l.addView(s, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        } else {
            l.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
            c.setBackgroundColor(Ui.CARD);
            l.addView(c);
        }
        return l;
    }

    private void controls(LinearLayout c) {
        LinearLayout seek = Ui.row(a);
        seek.setGravity(Gravity.CENTER_VERTICAL);
        pos = Ui.text(a, "0:00", 12, Ui.DIM); dur = Ui.text(a, "", 12, Ui.DIM);
        bar = new SeekBar(a);
        bar.setMax(1000);
        bar.setContentDescription("Place in the video");
        bar.setProgressTintList(android.content.res.ColorStateList.valueOf(Ui.ACCENT));
        bar.setThumbTintList(android.content.res.ColorStateList.valueOf(Ui.ACCENT));
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int p, boolean user) { if (user) pos.setText(Ui.time(p / 1000.0 * Json.num(st.get("dur"), 0))); }
            @Override public void onStartTrackingTouch(SeekBar s) { dragging = true; }
            @Override public void onStopTrackingTouch(SeekBar s) {
                send("frac", s.getProgress() / 1000.0);
                touched = 0;
                ui.postDelayed(() -> dragging = false, 900);                 // until the PC is there the bar stays where you put it
            }
        });
        seek.addView(pos);
        seek.addView(bar, new LinearLayout.LayoutParams(0, Ui.dp(a, 40), 1f));
        seek.addView(dur);
        c.addView(seek);

        LinearLayout big = Ui.row(a);
        big.setGravity(Gravity.CENTER);
        big.addView(button(R.drawable.ic_pl_prev, "Line before", 52, false, v -> { touched = 0; send("do", "prevLine"); }));
        big.addView(button(R.drawable.ic_pl_rew, "5 seconds back", 52, false, v -> send("rel", -5.0)));
        play = (ImageView) button(R.drawable.ic_pl_pause, "Pause", 68, true, v -> pause());
        big.addView(play);
        big.addView(button(R.drawable.ic_pl_ffw, "5 seconds on", 52, false, v -> send("rel", 5.0)));
        big.addView(button(R.drawable.ic_pl_next, "Line after", 52, false, v -> { touched = 0; send("do", "nextLine"); }));
        c.addView(big);

        LinearLayout two = Ui.row(a);
        speed = Ui.text(a, "1×", 14, Ui.TEXT); vol = Ui.text(a, "", 14, Ui.TEXT);
        speed.setContentDescription("Speed, back to normal");
        speed.setOnClickListener(v -> send("speed", 1));
        vol.setContentDescription("Sound off or on");
        vol.setOnClickListener(v -> send("do", "mute"));
        two.addView(stepper("Slower", speed, "Faster", v -> send("dspeed", -0.1), v -> send("dspeed", 0.1)), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        LinearLayout.LayoutParams vp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        vp.leftMargin = Ui.dp(a, 10);
        two.addView(stepper("Quieter", vol, "Louder", v -> louder(-5), v -> louder(5)), vp);
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tp.topMargin = Ui.dp(a, 10);
        c.addView(two, tp);

        Flow f = new Flow(a, 8);
        f.setPadding(0, Ui.dp(a, 10), 0, 0);
        f.addView(Kit.assist(a, "↻ Again", "Hear this line again", false, v -> { touched = 0; send("do", "replay"); }));
        star = Kit.assist(a, "☆ Star", "Star this line, for a card later", false, v -> { for (Row r : rows) if (r.id == live) { mark(r); return; } Ui.toast(a, "No line yet"); });
        f.addView(star);
        full = Kit.assist(a, "Full screen", "Full screen on the PC, and back", false, v -> send("do", "full"));
        f.addView(full);
        other = Kit.assist(a, "To mpv", "Control the other player that is open on the PC", false, v -> { want = "mpv".equals(st.get("src")) ? "player" : "mpv"; since = -1; again(0); });
        f.addView(other);
        more = Kit.assist(a, "More", "Episodes, subtitles, auto-pause", false, v -> more());
        f.addView(more);
        c.addView(f);
    }

    private View button(int icon, String says, int size, boolean main, View.OnClickListener l) {
        View v = Kit.iconButton(a, icon, says, main, l);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(Ui.dp(a, size), Ui.dp(a, size));
        p.leftMargin = p.rightMargin = Ui.dp(a, 5);
        v.setLayoutParams(p);
        int in = Ui.dp(a, main ? 18 : 13);
        v.setPadding(in, in, in, in);
        return v;
    }

    private View stepper(String less, TextView value, String plus, View.OnClickListener down, View.OnClickListener up) {
        LinearLayout r = Ui.row(a);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setBackground(Ui.round(Kit.soft(), Ui.dp(a, Ui.RB)));
        r.addView(Kit.textButton(a, "−", less, false, down), new LinearLayout.LayoutParams(Ui.dp(a, 48), Ui.dp(a, 44)));
        value.setGravity(Gravity.CENTER);
        Ui.oneLine(value);
        r.addView(value, new LinearLayout.LayoutParams(0, Ui.dp(a, 44), 1f));
        r.addView(Kit.textButton(a, "+", plus, false, up), new LinearLayout.LayoutParams(Ui.dp(a, 48), Ui.dp(a, 44)));
        return r;
    }

    // ---------------------------------------------------------------- what plays
    private void draw() {
        double at = Json.num(st.get("pos"), 0), all = Json.num(st.get("dur"), 0);
        if (!dragging) { pos.setText(Ui.time(at)); bar.setProgress(all > 0 ? (int) Math.round(at / all * 1000) : 0); }
        dur.setText(all > 0 ? Ui.time(all) : "");
        drawPlay();
        drawVolume();
        speed.setText("Speed " + String.format(java.util.Locale.ROOT, "%.2f", Json.num(st.get("speed"), 1)).replaceFirst("\\.?0+$", "") + "×");
        full.setVisibility(Json.bool(st.get("full_ok"), false) ? View.VISIBLE : View.GONE);
        full.setText(Json.bool(st.get("full"), false) ? "Leave full screen" : "Full screen");
        other.setVisibility(Json.bool(st.get("both"), false) ? View.VISIBLE : View.GONE);
        other.setText("mpv".equals(st.get("src")) ? "To the Player" : "To mpv");
        more.setVisibility(knows("delay") ? View.VISIBLE : View.GONE);
        lines();
    }

    private void drawPlay() {
        if (play == null) return;
        play.setImageResource(paused() ? R.drawable.ic_pl_play : R.drawable.ic_pl_pause);
        play.setContentDescription(paused() ? "Play" : "Pause");
    }

    private void drawVolume() { if (vol != null) vol.setText(Json.bool(st.get("mute"), false) ? "Sound off" : volume < 0 ? "Volume" : "Volume " + Math.round(volume) + " %"); }

    private void lines() {
        List<Object> ls = Json.arr(st.get("lines"));
        StringBuilder key = new StringBuilder(Json.str(st.get("path"), ""));
        for (Object o : ls) { Map<String, Object> l = Json.obj(o); key.append('|').append(Json.num(l.get("id"), 0)).append(PcBar.text(l)).append(Json.obj(l.get("s")).get("text")).append(l.get("marked")).append(Json.num(Json.obj(l.get("p")).get("start"), 0)); }
        long now = PcBar.live(st);
        boolean fresh = !key.toString().equals(drawn);
        if (fresh) {
            drawn = key.toString();
            String lang = Json.str(st.get("lang"), App.get().lang());
            if (!lang.equals(colLang)) { colLang = lang; col = new Colourer(lang); words.clear(); }
            list.removeAllViews();
            rows.clear();
            for (Object o : ls) list.addView(row(Json.obj(o)).box);
            if (ls.isEmpty()) {
                TextView none = Ui.hint(a, "This video has no subtitles in the language you learn, so no lines stand here. The buttons work all the same.");
                none.setPadding(Ui.dp(a, 12), Ui.dp(a, 24), Ui.dp(a, 12), 0);
                list.addView(none);
            }
            colour();
        }
        if (fresh || now != live) { live = now; style(); toLive(); }
    }

    private Row row(Map<String, Object> l) {
        Row r = new Row();
        r.id = (long) Json.num(l.get("id"), -2);
        r.line = l;
        r.marked = Json.bool(l.get("marked"), false);
        r.box = Ui.row(a);
        r.box.setGravity(Gravity.CENTER_VERTICAL);
        double at = Json.num(Json.obj(l.get("p")).get("start"), 0);
        TextView t = Ui.text(a, Ui.time(at), 12, Ui.DIM);
        t.setGravity(Gravity.CENTER);
        t.setMinimumHeight(Ui.dp(a, 48)); t.setMinHeight(Ui.dp(a, 48));
        t.setContentDescription("Play from " + Ui.time(at));
        t.setOnClickListener(v -> { touched = 0; send("to", at); });
        r.box.addView(t, new LinearLayout.LayoutParams(Ui.dp(a, 52), ViewGroup.LayoutParams.MATCH_PARENT));
        LinearLayout says = Ui.col(a);
        says.setPadding(0, Ui.dp(a, 7), 0, Ui.dp(a, 7));
        CharSequence had = words.get(PcBar.text(l));
        r.text = Ui.text(a, had != null ? had : PcBar.text(l), 16, Ui.TEXT);
        r.text.setLineSpacing(0, 1.2f);
        r.text.setMovementMethod(LinkMovementMethod.getInstance());
        says.addView(r.text);
        r.tr = Ui.text(a, Json.str(Json.obj(l.get("s")).get("text"), "").replaceAll("<[^>]+>", ""), 14, Ui.DIM);
        r.tr.setPadding(0, Ui.dp(a, 3), 0, 0);
        says.addView(r.tr);
        r.box.addView(says, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        r.star = Ui.icon(a, R.drawable.ic_pl_star, 18, Ui.ACCENT);
        r.star.setContentDescription("Starred");
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(Ui.dp(a, 18), Ui.dp(a, 18));
        sp.leftMargin = sp.rightMargin = Ui.dp(a, 8);
        r.box.addView(r.star, sp);
        rows.add(r);
        return r;
    }

    /** The line being said stands out: bigger, on a ground of its own, with its translation. */
    private void style() {
        for (Row r : rows) {
            boolean on = r.id == live;
            r.box.setBackground(on ? Ui.round(Ui.tonal(), Ui.dp(a, 14)) : null);
            r.text.setTextSize(on ? 20 : 16);
            r.text.setAlpha(on ? 1f : 0.62f);
            r.tr.setVisibility(on && r.tr.getText().length() > 0 ? View.VISIBLE : View.GONE);
            r.star.setVisibility(r.marked ? View.VISIBLE : View.INVISIBLE);
            if (on) star.setText(IconSpan.of(a, r.marked ? "★ Starred" : "☆ Star"));
        }
    }

    /** Brings the line being said to the middle, unless a finger was on the list just now. */
    private void toLive() {
        if (System.currentTimeMillis() - touched < 5000) return;
        final ScrollView s = scroll;
        s.post(() -> { for (Row r : rows) if (r.id == live) { s.smoothScrollTo(0, Math.max(0, r.box.getTop() - (s.getHeight() - r.box.getHeight()) / 2)); return; } });
    }

    private void colour() {
        final Colourer c = col;
        final List<Row> todo = new ArrayList<>();
        for (Row r : rows) if (!words.containsKey(PcBar.text(r.line))) todo.add(r);
        if (todo.isEmpty()) return;
        App.get().bg(() -> {                                                  // the colours need the dictionaries: off the screen's thread
            for (Row r : todo) {
                String s = PcBar.text(r.line);
                CharSequence cs = c.spans(s, (word, from, to, text) -> look(r, word));
                App.get().post(() -> { if (c != col) return; words.put(s, cs); r.text.setText(cs); });
            }
        });
    }

    /** A word's card. The PC waits meanwhile and plays on afterwards, if this paused it. */
    private void look(Row was, String word) {
        PcLink pc = App.get().pc();
        if (pc == null) return;
        Map<String, Object> line = was.line;
        for (Row r : rows) if (PcBar.text(r.line).equals(PcBar.text(was.line)) && (r.id == live || line == was.line)) line = r.line;      // (the words are kept by their text: take the line as it is now)
        final boolean stopped = !paused();
        if (stopped) pause();
        Cards.Request q = PcBar.request(st, line, pc.base);
        WordSheet.show(a, q.lang, word, q, () -> {
            words.clear();
            if (col != null) col.forget();
            if ("play".equals(shown)) colour();
            if (a instanceof MainActivity) ((MainActivity) a).syncQuietly();
        }, () -> { if (stopped && d.isShowing() && paused()) pause(); });
    }

    // ---------------------------------------------------------------- what is needed less often
    private void more() {
        LinearLayout l = Ui.col(a);
        l.setPadding(Ui.dp(a, 16), 0, Ui.dp(a, 16), Ui.dp(a, 20));
        boolean mpv = "mpv".equals(st.get("src"));
        Dialog[] s = {null};
        LinearLayout g = Ui.group(a);
        if (Json.bool(st.get("prev"), false)) Ui.srow(g, "Episode before", null, null, v -> { Ui.dismiss(s[0]); send("do", "prevEp"); });
        if (Json.bool(st.get("next"), false)) Ui.srow(g, "Next episode", null, null, v -> { Ui.dismiss(s[0]); send("do", "nextEp"); });
        TextView at = Ui.text(a, delay(), 14, Ui.TEXT);
        at.setGravity(Gravity.CENTER);
        LinearLayout t = Ui.row(a);
        t.addView(Kit.textButton(a, "−", "Subtitles earlier", false, v -> shift(-0.1, at)));
        t.addView(at, new LinearLayout.LayoutParams(Ui.dp(a, 60), ViewGroup.LayoutParams.WRAP_CONTENT));
        t.addView(Kit.textButton(a, "+", "Subtitles later", false, v -> shift(0.1, at)));
        Ui.srow(g, "Subtitle timing", "− when they come too late, + when they come too early", t, null);
        if (!mpv) {
            sw(g, "Subtitles on the PC", null, Json.bool(st.get("subs"), true), "subHide");
            sw(g, "Translation on the PC", null, Json.bool(st.get("tr"), false), "tr");
            sw(g, "Auto-pause", "Stops after the lines chosen on the PC", !"off".equals(Json.str(st.get("auto"), "off")), "pauseMode");
            sw(g, "Repeat this line", "Over and over, to say it along", Json.bool(st.get("loop"), false), "loop");
        }
        l.addView(g);
        s[0] = Ui.sheet(a, "More on the PC", Ui.scroll(a, l), false);
    }

    private void sw(LinearLayout g, String name, String hint, boolean on, String order) { Ui.switchRow(g, name, hint, on, (b, now) -> send("do", order)); }

    private void shift(double by, TextView at) {
        st.put("delay", Math.round((Json.num(st.get("delay"), 0) + by) * 10) / 10.0);
        at.setText(delay());
        send("delay", by);
    }

    private String delay() { double x = Json.num(st.get("delay"), 0); return String.format(java.util.Locale.ROOT, x > 0 ? "+%.1f s" : "%.1f s", x == 0 ? 0.0 : x); }

    // ---------------------------------------------------------------- nothing plays
    private View idle(boolean away) {
        LinearLayout l = Ui.col(a);
        l.setPadding(Ui.dp(a, 16), 0, Ui.dp(a, 16), Ui.dp(a, 24));
        if (away) {
            l.addView(Kit.empty(a, R.drawable.ic_q_screen, "The PC does not answer", "Is it on, with Glossa running and Phone access switched on? Is the phone on the same Wi-Fi, or on Tailscale? This page looks again by itself.", null, null));
            return Ui.scroll(a, l);
        }
        List<PcVideos.Item> next = new ArrayList<>();
        Map<PcVideos.Item, PcVideos.Series> of = new HashMap<>();
        String lang = App.get().lang();
        for (PcVideos.Series s : PcVideos.series(lang)) {
            if (next.size() >= 6 || s.eps.isEmpty() || s.finished()) continue;
            PcVideos.Item i = s.next();
            next.add(i);
            of.put(i, s);
        }
        if (next.isEmpty()) {
            l.addView(Kit.empty(a, R.drawable.ic_q_screen, "Nothing plays on the PC", "Start a video there, in Glossa's Player or in mpv. Its lines and buttons then stand here.", null, null));
            PcVideos.refresh(lang, false, () -> { if (d.isShowing() && "idle".equals(shown) && !PcVideos.series(lang).isEmpty()) { shown = ""; turn("idle"); } });
            return Ui.scroll(a, l);
        }
        Kit.add(l, Kit.sectionHead(a, "Play on the PC", null, null), 4);
        for (PcVideos.Item i : next) {
            FrameLayout pic = new FrameLayout(a);
            ImageView im = new ImageView(a);
            im.setScaleType(ImageView.ScaleType.CENTER_CROP);
            pic.addView(im, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            pic.setBackground(Ui.round(Kit.soft(), Ui.dp(a, 8)));
            pic.setClipToOutline(true);
            PcPics.into(im, of.get(i).frame(i));
            String name = SeriesPage.shown(of.get(i).name), sub = i.label() + (i.pos > 5 ? " · from " + Ui.time(i.pos) : "");
            LinearLayout r = Kit.pictureRow(a, Kit.sized(pic, 84, 48), name, sub.equals(name) ? "" : sub, null, v -> playThere(i.id), null);
            r.setContentDescription("Play " + name + ", " + i.label() + " on the PC");
            Ui.add(l, r, 8);
        }
        return Ui.scroll(a, l);
    }

    private void playThere(String id) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("open", id);
        post(body, () -> { if (d.isShowing() && !"play".equals(shown)) title.setText("Starting on the PC…"); });
    }

    /** An episode's menu: "Play on the PC". The remote opens with it. */
    static void play(Activity a, String id) {
        if (App.get().pc() == null) { Ui.toast(a, "Link the PC first (Settings → PC link)"); return; }
        Remote r = new Remote(a);
        r.show();
        r.start();
        r.playThere(id);
    }
}
