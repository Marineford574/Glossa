package com.batchmine.pocket;

import android.app.Activity;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.batchmine.pocket.core.Dictionaries;
import com.batchmine.pocket.core.Json;
import com.batchmine.pocket.core.OneNew;
import com.batchmine.pocket.core.PcLink;
import com.batchmine.pocket.core.SubLang;
import com.batchmine.pocket.core.Subs;
import com.batchmine.pocket.core.WordStore;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * The clip digest (25 Dec 2026): short clips of your own videos, each with one word that is new to you, one after the other over the whole
 * screen. Swipe up for the next one, tap to keep the word. The clips come from the subtitles on the phone, and from the PC's videos when it
 * answers (its list of common words you do not have yet, looked up in its sentence search).
 */
public final class Swipe extends Activity implements Guide.Host {
    /** One clip with its new word. */
    static final class Item {
        final Clips.Clip clip;
        final String word, key;                              // as it stands in the line; the name it goes by here
        String lemma, meaning = "";
        boolean kept, asked;
        Item(Clips.Clip c, String word, String key) { clip = c; this.word = word; this.key = key.toLowerCase(Locale.ROOT); lemma = word.toLowerCase(Locale.ROOT); }
    }

    private static final int VIDEOS = 60, MOST = 80, FROM_PC = 14;

    // ---------------------------------------------------------------- finding them (off the screen's thread)
    /** Which word of a text is new to you: its name (a base form), or "". Asked once for each word. */
    static final class Fresh {
        private final App app = App.get();
        private final String lang;
        private final WordStore ws;
        private final Map<String, String> memo = new HashMap<>();
        Fresh(String lang) { this.lang = lang; ws = app.store(lang); }

        String of(String w) {
            return memo.computeIfAbsent(w, x -> {
                Set<String> c = app.dicts.candidates(x, lang);
                String s = ws.state(c, x, app.dicts.listed(c, lang));
                if (!s.equals("u") && !s.equals("e")) return "";
                String base = x.toLowerCase(Locale.ROOT);
                for (String k : c) base = k;                                          // the last one is a base form (the word itself comes first)
                return base;
            });
        }

        List<String> in(String text) {
            List<String> out = new ArrayList<>();
            for (int[] r : Subs.words(text)) { String k = of(text.substring(r[0], r[1])); if (!k.isEmpty()) out.add(k); }
            return out;
        }
    }

    /** The subtitles of V in LANG among the files ALL, or null. */
    static File subsOf(File v, File[] all, String lang) {
        String stem = v.getName().replaceAll("\\.[^.]+$", "") + ".";
        File plain = null;
        for (File s : all) {
            String n = s.getName().toLowerCase(Locale.ROOT);
            if (!s.getName().startsWith(stem) || !n.matches(".*\\.(srt|vtt|ass|ssa)")) continue;
            String l = SubLang.guess(s.getName());
            if (l.equals(lang)) return s;
            if (l.equals("sub") && plain == null) plain = s;                          // the name does not say: the video's own language
        }
        return plain;
    }

    /** Clips of the videos on the phone. LATER: words you were shown lately. */
    static List<Item> here(String lang, Set<String> later) {
        App app = App.get();
        File[] all = app.videoDir().listFiles();
        if (all == null) return new ArrayList<>();
        List<File> vs = new ArrayList<>();
        for (File v : all) {
            String l = app.prefs().getString("vlang_" + v.getName(), "");
            if (Player.isVideo(v.getName()) && (l.isEmpty() || l.equals(lang)) && !(Stream.isStream(v) && PcVideos.offline)) vs.add(v);
        }
        vs.sort((x, y) -> Long.compare(y.lastModified(), x.lastModified()));
        if (vs.size() > VIDEOS) vs = vs.subList(0, VIDEOS);
        Fresh f = new Fresh(lang);
        List<OneNew.Clip> cs = new ArrayList<>();
        List<String> names = new ArrayList<>();
        List<Item> its = new ArrayList<>();
        for (File v : vs) {
            File sf = subsOf(v, all, lang);
            if (sf == null) continue;
            try {
                List<Subs.Cue> cues = Subs.parse(Subs.decode(Files.readAllBytes(sf.toPath()), lang));
                List<List<String>> fresh = new ArrayList<>();
                for (Subs.Cue c : cues) fresh.add(f.in(c.text));
                float late = app.prefs().getFloat("delay_" + v.getName(), 0f);
                for (OneNew.Clip o : OneNew.of(cues, fresh)) {
                    String line = cues.get(o.line).text, shown = "";
                    for (int[] r : Subs.words(line)) { String w = line.substring(r[0], r[1]); if (shown.isEmpty() && f.of(w).equals(o.word)) shown = w; }
                    Clips.Clip c = new Clips.Clip();
                    c.text = line.replaceAll("\\s+", " ").trim(); c.name = MainActivity.titleOf(v); c.file = v;
                    c.start = o.start + late; c.end = o.end + late;
                    c.hl.add(shown.toLowerCase(Locale.ROOT));
                    cs.add(o); names.add(v.getName()); its.add(new Item(c, shown, o.word));
                }
            } catch (IOException | RuntimeException ignored) { /* a file that cannot be read is left out */ }
        }
        List<Item> out = new ArrayList<>();
        for (int i : OneNew.order(cs, names, later)) if (out.size() < MOST) out.add(its.get(i));
        return out;
    }

    /** The PC's common words you do not have yet, best first; empty when it does not know them. */
    static List<String> wanted(PcLink pc, String lang) throws IOException {
        List<String> out = new ArrayList<>();
        for (Object o : Json.arr(pc.get("/api/missing?lang=" + PcLink.enc(lang), 30000).get("rows"))) { String w = Json.str(Json.obj(o).get("w"), ""); if (!w.isEmpty()) out.add(w); }
        return out;
    }

    /** The best line with W in the PC's videos in which nothing else is new, or null. */
    static Item there(PcLink pc, String lang, String w) throws IOException {
        List<Clips.Clip> cs = Clips.pc(Json.arr(pc.get("/api/pocket/search?limit=40&lang=" + PcLink.enc(lang) + "&q=" + PcLink.enc(w), 30000).get("results")));
        cs.removeIf(c -> c.unknown > 0 || Subs.words(c.text).size() < 4);
        if (cs.isEmpty()) return null;
        Clips.Clip c = Clips.mix(cs, 1).get(0);
        for (int[] r : Subs.words(c.text)) { String x = c.text.substring(r[0], r[1]); if (c.hl.contains(x.toLowerCase(Locale.ROOT))) { Item i = new Item(c, x, w); i.lemma = w; return i; } }
        return null;
    }

    // ---------------------------------------------------------------- the screen
    static void open(Activity a) { a.startActivity(new android.content.Intent(a, Swipe.class)); }

    private final App app = App.get();
    private final Handler h = new Handler(Looper.getMainLooper());
    private String lang;
    private WordStore ws;
    private Film film;
    private FrameLayout page;
    private LinearLayout words;
    private TextView line, mean, where, keep, hint, note;
    private View buttons, end;
    private final List<Item> items = new ArrayList<>();
    private final Set<String> have = new HashSet<>();
    private List<String> todo = new ArrayList<>();           // words the PC is still to be asked for
    private int at = -1, until, broken;
    private boolean converted, looking = true, asking, held;
    private volatile String why = "";

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        lang = app.lang();
        ws = app.store(lang);
        getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        getWindow().setStatusBarColor(0xFF000000);
        getWindow().setNavigationBarColor(0xFF000000);
        page = new FrameLayout(this);
        page.setBackgroundColor(0xFF000000);
        LinearLayout col = Ui.col(this);
        LinearLayout top = Ui.row(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(Ui.dp(this, 8), Ui.dp(this, 8), Ui.dp(this, 8), 0);
        android.widget.ImageView x = Ui.icon(this, R.drawable.ic_pl_close, 22, 0xFFFFFFFF);
        x.setPadding(Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12));
        x.setContentDescription("Close");
        x.setOnClickListener(v -> finish());
        top.addView(x, new LinearLayout.LayoutParams(Ui.dp(this, 48), Ui.dp(this, 48)));
        where = Ui.text(this, "", 13, 0xFFB8B8B8);
        where.setMaxLines(2);
        where.setPadding(Ui.dp(this, 6), 0, Ui.dp(this, 8), 0);
        top.addView(where, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        col.addView(top);
        film = new Film(this);
        col.addView(film, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        words = Ui.col(this);
        words.setPadding(Ui.dp(this, 20), Ui.dp(this, 14), Ui.dp(this, 20), Ui.dp(this, 10));
        line = Ui.text(this, "", 22, 0xFFFFFFFF);
        line.setGravity(Gravity.CENTER_HORIZONTAL);
        words.addView(line);
        mean = Ui.text(this, "", 15, 0xFFC9CBD2);
        mean.setGravity(Gravity.CENTER_HORIZONTAL);
        mean.setMaxLines(4);
        mean.setEllipsize(android.text.TextUtils.TruncateAt.END);
        mean.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 10));
        words.addView(mean);
        keep = pill("Tap to keep the word", false, v -> keep());
        LinearLayout r = Ui.row(this);
        r.setGravity(Gravity.CENTER);
        r.addView(keep);
        words.addView(r);
        Flow f = new Flow(this, 8);
        f.setPadding(0, Ui.dp(this, 10), 0, 0);
        f.addView(pill("Word card", false, v -> card()));
        f.addView(pill("I know it", false, v -> known()));
        f.addView(pill("Slower", false, v -> slower((TextView) v)));
        f.addView(pill("Open the video here", false, v -> video()));
        buttons = f;
        words.addView(f);
        hint = Ui.text(this, "Swipe up for the next one", 12, 0xFF8E929C);
        hint.setGravity(Gravity.CENTER_HORIZONTAL);
        hint.setPadding(0, Ui.dp(this, 10), 0, 0);
        words.addView(hint);
        words.setVisibility(View.GONE);
        col.addView(words);
        page.addView(col, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        note = Ui.text(this, "Looking for clips with one new word…", 16, 0xFFDDDDDD);
        note.setGravity(Gravity.CENTER);
        note.setPadding(Ui.dp(this, 32), 0, Ui.dp(this, 32), 0);
        page.addView(note, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        setContentView(page);
        Ui.edges(page);
        film.exo.onReady = () -> broken = 0;
        film.exo.onEnd = this::again;
        film.exo.onFail = e -> fail(Exo.away(e));
        film.exo.onDeaf = (what, kind) -> fail(false);
        find();
    }

    private TextView pill(String s, boolean on, View.OnClickListener l) {
        TextView t = Ui.text(this, s, 14, on ? Ui.ON_ACC : 0xFFFFFFFF);
        t.setTypeface(Ui.medium());
        t.setGravity(Gravity.CENTER);
        t.setMinHeight(Ui.dp(this, 44));
        t.setPadding(Ui.dp(this, 18), Ui.dp(this, 8), Ui.dp(this, 18), Ui.dp(this, 8));
        t.setBackground(Ui.press(on ? Ui.ACCENT : 0xFF2A2C33, 0, Ui.dp(this, 99)));
        t.setOnClickListener(l);
        return t;
    }

    private void find() {
        Set<String> later = new HashSet<>(Arrays.asList(app.prefs().getString("swipe_seen_" + lang, "").split("\n")));
        app.bg(() -> {
            List<Item> mine = here(lang, later);
            app.post(() -> { add(mine); if (!mine.isEmpty() && app.pc() == null) looking = false; });
            PcLink pc = app.pc();
            if (pc != null) try {
                List<String> ws = wanted(pc, lang);
                List<String> first = new ArrayList<>(), rest = new ArrayList<>();
                for (String w : ws.subList(0, Math.min(ws.size(), 300))) (later.contains(w.toLowerCase(Locale.ROOT)) ? rest : first).add(w);
                Collections.shuffle(first.subList(0, Math.min(first.size(), 60)));                // not the same ones each day
                first.addAll(rest);
                app.post(() -> { todo = first; more(); });
                return;
            } catch (IOException | RuntimeException e) { why = MainActivity.explain(e); }
            app.post(() -> { looking = false; show(); });
        });
    }

    /** A few more from the PC, when the end comes near. */
    private void more() {
        if (asking || isFinishing()) return;
        PcLink pc = app.pc();
        if (todo.isEmpty() || pc == null) { looking = false; show(); return; }
        asking = true;
        List<String> now = new ArrayList<>();
        while (!todo.isEmpty() && now.size() < FROM_PC) { String w = todo.remove(0); if (!have.contains(w.toLowerCase(Locale.ROOT))) now.add(w); }
        app.bg(() -> {
            for (String w : now) {
                if (isFinishing()) return;
                try { Item i = there(pc, lang, w); if (i != null) app.post(() -> add(Collections.singletonList(i))); }
                catch (IOException | RuntimeException e) { why = MainActivity.explain(e); app.post(() -> todo.clear()); break; }
            }
            app.post(() -> { asking = false; if (items.size() - at < 6) more(); });
        });
    }

    private void add(List<Item> l) {
        if (isFinishing()) return;
        boolean waits = at < 0 || at >= items.size();
        for (Item i : l) if (have.add(i.key)) items.add(i);
        if (waits && Math.max(0, at) < items.size()) go(Math.max(0, at));
    }

    // ---------------------------------------------------------------- one clip
    void go(int k) {
        if (k < 0 || k > items.size()) return;
        boolean on = k > at;
        at = k;
        converted = false;
        h.removeCallbacksAndMessages(null);
        if (at >= items.size()) { film.pause(); show(); if (!asking && looking) more(); return; }
        Item i = items.get(at);
        seen(i.key);
        play(i.clip.uri());
        show();
        words.setTranslationY(Ui.dp(this, on ? 60 : -60)); words.setAlpha(0.2f);
        words.animate().translationY(0).alpha(1f).setDuration(180).start();
        if (!i.asked) { i.asked = true; app.bg(() -> look(i)); }
        if (looking && items.size() - at < 6) more();
    }

    /** What the word means, from the dictionaries here. */
    private void look(Item i) {
        Dictionaries.Result r = app.dicts.lookup(i.word, lang, i.clip.text);
        StringBuilder b = new StringBuilder();
        if (r.found()) for (String g : r.hits.get(0).glosses) { if (b.length() > 90) break; b.append(b.length() > 0 ? " · " : "").append(g.replaceAll("\\s+", " ").trim()); }
        app.post(() -> { if (r.found()) i.lemma = r.lemma(); i.meaning = b.toString(); if (at < items.size() && at >= 0 && items.get(at) == i) show(); });
    }

    private void play(Uri u) {
        int[] s = span();
        until = s[1];
        film.open(u, s[0], lang, -1);
        film.speed(slow ? 0.75f : 1f);
        if (!held) film.start();
        tick();
    }

    private int[] span() {
        Clips.Clip c = items.get(at).clip;
        boolean one = c.item != null && c.file == null || c.end - c.start < 3;             // a single line: with a moment of what is around it
        return new int[]{(int) (Math.max(0, c.start - (one ? 1.2 : 0.3)) * 1000), (int) ((c.end + (one ? 1.2 : 0.4)) * 1000)};
    }

    private void tick() {
        h.removeCallbacksAndMessages(null);
        h.postDelayed(() -> {
            if (isFinishing() || at < 0 || at >= items.size()) return;
            if (film.isPlaying() && film.exo.ready() && film.getCurrentPosition() >= until) again(); else tick();
        }, 80);
    }

    /** It is said again until you swipe on, after a breath. */
    private void again() {
        film.pause();
        h.removeCallbacksAndMessages(null);
        h.postDelayed(() -> { if (held || at < 0 || at >= items.size()) return; film.seekTo(span()[0]); film.start(); tick(); }, 900);
    }

    /** It does not play: one of the PC's is asked for converted, else it is left out. */
    private void fail(boolean away) {
        if (at < 0 || at >= items.size()) return;
        Clips.Clip c = items.get(at).clip;
        String id = c.file == null ? Json.str(c.item.get("id"), "") : Stream.isStream(c.file) ? Convert.pcId(c.file) : "";
        if (!away && !converted && id != null && !id.isEmpty() && app.pc() != null) { converted = true; play(Convert.stream(id, 720, lang)); return; }
        items.remove(at);
        at--;
        if (++broken > 5) { items.subList(at + 1, items.size()).clear(); looking = false; why = away ? "The PC does not answer." : "These videos cannot be played on this phone."; }
        go(at + 1);
    }

    // ---------------------------------------------------------------- what you do with it
    /** Keeps the word (the Saved list), or lets it go again. */
    void keep() {
        if (at < 0 || at >= items.size()) return;
        Item i = items.get(at);
        i.kept = !i.kept;
        if (i.kept) {
            Map<String, Object> it = new LinkedHashMap<>();
            it.put("word", i.lemma); it.put("surface", i.word); it.put("sentence", i.clip.text); it.put("source", i.clip.name); it.put("t", System.currentTimeMillis());
            ws.saveWord(it);
        } else ws.unsave(i.lemma);
        Buzz.tick(keep);
        show();
    }

    private void known() {
        if (at < 0 || at >= items.size()) return;
        Item i = items.get(at);
        ws.markKnown(new LinkedHashSet<>(Arrays.asList(i.word.toLowerCase(Locale.ROOT), i.lemma.toLowerCase(Locale.ROOT))));
        Ui.toast(this, "“" + i.lemma + "”: known");
        items.remove(at);
        at--;
        go(at + 1);
    }

    private void card() {
        if (at < 0 || at >= items.size()) return;
        Item i = items.get(at);
        hold(true);
        WordSheet.show(this, lang, i.word, i.clip.card(lang), null, () -> hold(false));
    }

    private boolean slow;

    private void slower(TextView t) {
        slow = !slow;
        film.speed(slow ? 0.75f : 1f);
        t.setTextColor(slow ? Ui.ON_ACC : 0xFFFFFFFF);
        t.setBackground(Ui.press(slow ? Ui.ACCENT : 0xFF2A2C33, 0, Ui.dp(this, 99)));
    }

    private void video() {
        if (at < 0 || at >= items.size()) return;
        Clips.Clip c = items.get(at).clip;
        if (c.file != null) Stream.open(this, c.file, c.start, null); else Stream.play(this, c.item, c.start, null, null);
    }

    private void hold(boolean on) {
        held = on;
        if (at < 0 || at >= items.size() || isFinishing()) return;
        if (on) { film.pause(); h.removeCallbacksAndMessages(null); } else { film.start(); tick(); }
    }

    /** The last words shown: they come later the next time. */
    private void seen(String w) {
        LinkedHashSet<String> s = new LinkedHashSet<>(Arrays.asList(app.prefs().getString("swipe_seen_" + lang, "").split("\n")));
        s.remove(""); s.remove(w); s.add(w);
        while (s.size() > 300) s.remove(s.iterator().next());
        app.prefs().edit().putString("swipe_seen_" + lang, String.join("\n", s)).apply();
    }

    // ---------------------------------------------------------------- what is drawn
    private void show() {
        if (isFinishing()) return;
        boolean clip = at >= 0 && at < items.size();
        words.setVisibility(clip ? View.VISIBLE : View.GONE);
        film.setVisibility(clip ? View.VISIBLE : View.INVISIBLE);
        note.setVisibility(clip ? View.GONE : View.VISIBLE);
        if (!clip) {
            where.setText("");
            int kept = 0;
            for (Item i : items) if (i.kept) kept++;
            note.setText(looking ? "Looking for clips with one new word…"
                    : items.isEmpty() ? "No clips yet. They are made from the subtitles of your videos: short scenes in which one word is new to you. Copy or stream a video with subtitles"
                        + (app.pc() == null ? ", or link the PC, whose videos count too." : ".") + (why.isEmpty() ? "" : "\n\n" + why)
                    : "That was the last one." + (kept == 0 ? "" : "\n\nYou kept " + kept + (kept == 1 ? " word" : " words") + ": Words tab, under Saved.") + (why.isEmpty() ? "" : "\n\n" + why));
            return;
        }
        Item i = items.get(at);
        SpannableString s = new SpannableString(i.clip.text);
        for (int[] r : Subs.words(i.clip.text)) if (i.clip.text.substring(r[0], r[1]).equalsIgnoreCase(i.word)) {
            s.setSpan(new ForegroundColorSpan(0xFFFFC94D), r[0], r[1], Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            s.setSpan(new StyleSpan(Typeface.BOLD), r[0], r[1], Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        line.setText(s);
        mean.setText(i.meaning.isEmpty() ? i.lemma : i.lemma + ": " + i.meaning);
        where.setText(i.clip.where() + (i.clip.file == null ? " · from the PC" : ""));
        keep.setText(i.kept ? "✓ Kept" : "Tap to keep the word");
        keep.setTextColor(i.kept ? Ui.ON_ACC : 0xFFFFFFFF);
        keep.setBackground(Ui.press(i.kept ? Ui.ACCENT : 0xFF2A2C33, 0, Ui.dp(this, 99)));
        hint.setVisibility(at < 3 ? View.VISIBLE : View.GONE);
    }

    // ---------------------------------------------------------------- the finger
    private float x0, y0;
    private boolean own;

    @Override public boolean dispatchTouchEvent(MotionEvent e) {
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN) { x0 = e.getX(); y0 = e.getY(); own = false; }
        float dy = e.getY() - y0;
        if (!own && e.getActionMasked() == MotionEvent.ACTION_MOVE && Math.abs(dy) > Ui.dp(this, 24) && Math.abs(dy) > Math.abs(e.getX() - x0)) {
            own = true;                                      // a swipe: the button under the finger is not meant
            MotionEvent c = MotionEvent.obtain(e);
            c.setAction(MotionEvent.ACTION_CANCEL);
            super.dispatchTouchEvent(c);
            c.recycle();
        }
        if (own) {
            if (e.getActionMasked() == MotionEvent.ACTION_UP && Math.abs(dy) > Ui.dp(this, 60)) swipe(dy < 0);
            return true;
        }
        boolean taken = super.dispatchTouchEvent(e);
        if (e.getActionMasked() == MotionEvent.ACTION_UP && !taken && y0 > Ui.dp(this, 64) && e.getEventTime() - e.getDownTime() < 400) keep();
        return true;
    }

    /** UP: the next one. */
    void swipe(boolean up) { if (up) { if (at < items.size() && at >= 0) go(at + 1); } else if (at > 0) go(at - 1); }

    @Override public boolean onKeyDown(int code, android.view.KeyEvent e) {
        if (code == android.view.KeyEvent.KEYCODE_DPAD_DOWN || code == android.view.KeyEvent.KEYCODE_PAGE_DOWN) { swipe(true); return true; }
        if (code == android.view.KeyEvent.KEYCODE_DPAD_UP || code == android.view.KeyEvent.KEYCODE_PAGE_UP) { swipe(false); return true; }
        return super.onKeyDown(code, e);
    }

    @Override public void guide(boolean open) { if (at >= 0 && at < items.size() && open != held) hold(open); }

    @Override protected void onPause() { super.onPause(); film.pause(); h.removeCallbacksAndMessages(null); Stopwatch.stop(); }

    @Override protected void onStop() { super.onStop(); film.exo.rest(); }

    @Override protected void onStart() { super.onStart(); film.exo.wake(); }

    @Override protected void onResume() { super.onResume(); Stopwatch.start("watch", () -> film.isPlaying()); if (at >= 0 && !held) hold(false); }

    @Override protected void onDestroy() { h.removeCallbacksAndMessages(null); film.release(); super.onDestroy(); }
}
