package com.batchmine.pocket;

import android.app.Dialog;
import android.graphics.Typeface;
import android.media.MediaPlayer;
import android.net.Uri;
import android.text.SpannableStringBuilder;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.batchmine.pocket.core.Json;
import com.batchmine.pocket.core.PcLink;
import com.batchmine.pocket.core.Subs;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Review on the phone (22 Dec 2026): a line with its word left out; you hear it, guess the word, see the answer. It works with the PC off.
 * It asks for:
 *  - the lines of videos you marked or stumbled on (Marks),
 *  - the words you saved, in their sentence,
 *  - words you are about to forget, from the PC's word memory (kept on the phone; /api/pocket/fading).
 * A line you got comes back after 1, 3, 7, 16, 35 and 80 days, one you missed at the end of the round and again tomorrow. The answers go to
 * the PC's word memory at the next chance. Words with an Anki card stay with Anki.
 */
final class Review {
    private Review() { }

    static final int[] DAYS = {1, 3, 7, 16, 35, 80};
    private static final long DAY = 86400000L;

    static final class Item {
        String key, word, text, tr = "", from = "", id = "", as = "";      // key: under which its dates are kept; id: a video on the PC; as: how the word stands in the line
        File video;
        double start, end;
        int kind;                                                 // 0 a line of a video, 1 a saved word, 2 about to be forgotten
        boolean leech, again;
        boolean sound() { return video != null || !id.isEmpty(); }
    }

    // ---------------------------------------------------------------- the dates
    private static final Map<String, Map<String, Object>> PLAN = new LinkedHashMap<>();

    private static File file(String lang) { return new File(App.get().dir("review"), lang + ".json"); }

    private static synchronized Map<String, Object> plan(String lang) {
        Map<String, Object> m = PLAN.get(lang);
        if (m == null) {
            try { m = new LinkedHashMap<>(Json.obj(Json.parse(new String(Files.readAllBytes(file(lang).toPath()), StandardCharsets.UTF_8)))); }
            catch (IOException | RuntimeException e) { m = new LinkedHashMap<>(); }
            PLAN.put(lang, m);
        }
        return m;
    }

    private static synchronized void keep(String lang) {
        String js = Json.write(plan(lang));
        File f = file(lang), t = new File(f.getPath() + ".part");
        try {
            Files.write(t.toPath(), js.getBytes(StandardCharsets.UTF_8));
            Files.move(t.toPath(), f.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) { App.get().report("the review dates were not kept", e); }
    }

    /** After a restore: the dates are read again from disk. */
    static synchronized void forget() { PLAN.clear(); }

    static synchronized boolean due(String lang, String key, long now) {
        Object o = Json.obj(plan(lang).get("items")).get(key);
        return o == null || Json.num(Json.obj(o).get("due"), 0) <= now;
    }

    /** GOT: remembered (EASY: at once). Missed: from the start again. */
    static synchronized void answer(String lang, Item it, boolean got, boolean easy, long now) {
        Map<String, Object> p = plan(lang), items = new LinkedHashMap<>(Json.obj(p.get("items")));
        Map<String, Object> x = Json.obj(items.get(it.key));
        int step = !got ? 0 : (int) Json.num(x.get("step"), 0) + (easy ? 2 : 1);
        Map<String, Object> n = new LinkedHashMap<>();
        n.put("step", (double) Math.min(step, DAYS.length));
        java.util.Calendar c = java.util.Calendar.getInstance();                   // due from the morning of that day on, not from the minute of the answer
        c.setTimeInMillis(now + (got ? DAYS[Math.min(step, DAYS.length) - 1] : 1) * DAY);
        c.set(java.util.Calendar.HOUR_OF_DAY, 4); c.set(java.util.Calendar.MINUTE, 0); c.set(java.util.Calendar.SECOND, 0);
        n.put("due", (double) Math.max(now + 6 * 3600000L, c.getTimeInMillis()));
        n.put("missed", Json.num(x.get("missed"), 0) + (got ? 0 : 1));
        items.put(it.key, n);
        p.put("items", items);
        String day = new java.text.SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(new java.util.Date(now));
        Map<String, Object> days = new LinkedHashMap<>(Json.obj(p.get("days")));
        List<Object> was = Json.arr(days.get(day)), d = new ArrayList<>();
        d.add((was.isEmpty() ? 0 : Json.num(was.get(0), 0)) + 1);
        d.add((was.size() < 2 ? 0 : Json.num(was.get(1), 0)) + (got ? 1 : 0));
        days.put(day, d);
        p.put("days", days);
        if (it.word != null && !it.word.isEmpty()) {
            List<Object> out = new ArrayList<>(Json.arr(p.get("out")));
            Map<String, Object> o = new LinkedHashMap<>();
            o.put("word", it.word); o.put("grade", got ? easy ? 4.0 : 3.0 : 1.0); o.put("ts", (double) now);
            out.add(o);
            if (out.size() > 1000) out = new ArrayList<>(out.subList(out.size() - 1000, out.size()));
            p.put("out", out);
        }
        keep(lang);
    }

    /** {answers, remembered} of the last N days. */
    static synchronized int[] done(String lang, int days, long now) {
        int all = 0, got = 0;
        Map<String, Object> d = Json.obj(plan(lang).get("days"));
        java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("yyyy-MM-dd", Locale.ROOT);
        for (int i = 0; i < days; i++) {
            List<Object> x = Json.arr(d.get(f.format(new java.util.Date(now - i * DAY))));
            if (x.size() == 2) { all += (int) Json.num(x.get(0), 0); got += (int) Json.num(x.get(1), 0); }
        }
        return new int[]{all, got};
    }

    /** The answers go to the PC's word memory; what it took is not sent again. */
    static void send(String lang) {
        PcLink pc = App.get().pc();
        List<Object> out;
        synchronized (Review.class) { out = new ArrayList<>(Json.arr(plan(lang).get("out"))); }
        if (pc == null || out.isEmpty()) return;
        List<Object> now = new ArrayList<>(out.subList(0, Math.min(500, out.size())));
        App.get().bg(() -> {
            try {
                Map<String, Object> b = new LinkedHashMap<>();
                b.put("lang", lang);
                b.put("items", now);
                pc.post("/api/pocket/reviewed", b, 30000);
                synchronized (Review.class) {
                    Set<String> sent = new HashSet<>();
                    for (Object o : now) sent.add(Json.write(o));
                    List<Object> rest = new ArrayList<>();
                    for (Object o : Json.arr(plan(lang).get("out"))) if (!sent.contains(Json.write(o))) rest.add(o);
                    plan(lang).put("out", rest);
                    keep(lang);
                }
            } catch (IOException ignored) { /* the PC is off or older: at the next round */ }
        });
    }

    // ---------------------------------------------------------------- what there is to review
    /** Everything due now, the lines of your videos and the fading words mixed, at most one card for a word. */
    static List<Item> due(String lang) {
        App app = App.get();
        long now = System.currentTimeMillis();
        List<List<Item>> kinds = new ArrayList<>();
        for (int i = 0; i < 3; i++) kinds.add(new ArrayList<>());
        for (File f : MainActivity.videosIn(lang)) for (Marks.Line m : Marks.list(f.getName())) {
            Item it = new Item();
            it.key = "l:" + f.getName() + ":" + Math.round(m.start * 10);
            it.text = m.text; it.video = f; it.start = m.start; it.from = MainActivity.titleOf(f) + " · " + Ui.time(m.start);
            kinds.get(0).add(it);
        }
        for (Map<String, Object> s : app.store(lang).saved()) {
            Item it = new Item();
            it.kind = 1;
            it.word = Json.str(s.get("word"), "").trim();
            it.text = Json.str(s.get("sentence"), "").trim();
            it.from = Json.str(s.get("source"), "");
            it.key = "w:" + it.word.toLowerCase(Locale.ROOT);
            if (!it.word.isEmpty()) kinds.get(1).add(it);
        }
        for (Object o : Json.arr(PcMore.raw("fading_" + lang).get("words"))) {
            Map<String, Object> x = Json.obj(o);
            Item it = new Item();
            it.kind = 2;
            it.word = Json.str(x.get("word"), "").trim();
            it.text = Json.str(x.get("text"), "").trim();
            it.tr = Json.str(x.get("tr"), "");
            it.from = Json.str(x.get("name"), "");
            it.id = Json.str(x.get("id"), "");
            for (Object h : Json.arr(x.get("hl"))) if (it.as.isEmpty()) it.as = Json.str(h, "");
            it.start = Json.num(x.get("start"), 0);
            it.end = Json.num(x.get("end"), 0);
            it.leech = Json.bool(x.get("leech"), false);
            it.key = "w:" + it.word.toLowerCase(Locale.ROOT);
            if (!it.word.isEmpty()) kinds.get(2).add(it);
        }
        List<Item> out = new ArrayList<>();
        Set<String> had = new HashSet<>();
        for (List<Item> k : kinds) k.removeIf(i -> !due(lang, i.key, now));
        for (int i = 0; ; i++) {
            boolean any = false;
            for (List<Item> k : kinds) if (i < k.size()) { any = true; if (had.add(k.get(i).key)) out.add(k.get(i)); }
            if (!any) return out;
        }
    }

    static void ask(MainActivity a) { PcMore.askFading(a); }

    static void open(MainActivity a) {
        List<Item> all = due(App.get().lang());
        if (all.isEmpty()) { Ui.alert(a, "Nothing to review now", "Mark a line in the player with the star, or save a word: it comes back here."); return; }
        if (all.size() <= FEW) start(a, all, all.size(), null); else choose(a, all);
    }

    /** As many lines as fit into MINUTES; THEN when the round is closed. */
    static void open(MainActivity a, int minutes, Runnable then) {
        List<Item> all = due(App.get().lang());
        if (all.isEmpty()) then.run(); else start(a, all, lines(minutes), then);
    }

    private static void start(MainActivity a, List<Item> all, int n, Runnable then) {
        new Round(a, new ArrayList<>(all.subList(0, Math.min(n, all.size()))), all.size(), then).show();
    }

    // ---------------------------------------------------------------- how long (24 Dec 2026)
    private static final int FEW = 6;                                               // so few are asked at once, without the question how long
    private static final int[] MINUTES = {2, 5, 10};

    /** Seconds a line takes you: from your own answers, 15 until there are some. */
    static float pace() { return App.get().prefs().getFloat("review_pace", 15f); }

    private static void took(long ms) {
        if (ms < 1000 || ms > 90000) return;                                        // tapped through, or the phone was put down
        App.get().prefs().edit().putFloat("review_pace", Math.max(5f, Math.min(40f, pace() * 0.95f + ms / 1000f * 0.05f))).apply();
    }

    static int lines(int minutes) { return Math.max(3, Math.round(minutes * 60 / pace())); }
    static int minutes(int lines) { return Math.max(1, Math.round(lines * pace() / 60)); }
    /** The round you take, in minutes (the length chosen last), when LINES are due. */
    static int usual(int lines) { return Math.min(minutes(lines), App.get().prefs().getInt("review_min", 5)); }

    /** Before a round: how long, or another way to go through the same lines. */
    private static void choose(MainActivity a, List<Item> all) {
        Dialog[] d = new Dialog[1];
        LinearLayout l = Ui.col(a);
        l.setPadding(Ui.dp(a, 16), 0, Ui.dp(a, 16), Ui.dp(a, 18));
        Ui.add(l, Ui.text(a, all.size() + " lines wait. How long do you have?", 15, Ui.DIM), 14);
        int was = App.get().prefs().getInt("review_min", 5);
        List<View> ts = new ArrayList<>();
        for (int m : MINUTES) {
            int n = Math.min(all.size(), lines(m));
            LinearLayout t = Ui.col(a);
            t.setGravity(Gravity.CENTER);
            t.setPadding(Ui.dp(a, 4), Ui.dp(a, 16), Ui.dp(a, 4), Ui.dp(a, 14));
            t.setBackground(Ui.press(m == was ? Ui.tonal() : Ui.CARD, 0, Ui.dp(a, 16)));
            TextView big = Ui.text(a, String.valueOf(m), 30, m == was ? Ui.onTonal() : Ui.TEXT);
            big.setTypeface(Ui.bold());
            big.setGravity(Gravity.CENTER);
            t.addView(big);
            for (String x : new String[]{"minutes", n + " lines"}) { TextView v = Ui.text(a, x, 13, m == was ? Ui.onTonal() : Ui.DIM); v.setGravity(Gravity.CENTER); t.addView(v); }
            t.setContentDescription(m + " minutes, " + n + " lines");
            t.setOnClickListener(v -> { App.get().prefs().edit().putInt("review_min", m).apply(); Ui.dismiss(d[0]); start(a, all, n, null); });
            ts.add(m == was ? Guide.spot(t, "length") : t);
        }
        Ui.add(l, Kit.tools(a, 3, ts), 18);
        LinearLayout g = Ui.group(a);
        Ui.srow(g, "By ear", "For a walk: hear the line, think, hear what it means. Answer with the headphone buttons", Ui.text(a, "›", 16, Ui.DIM), v -> { Ui.dismiss(d[0]); Ear.start(a, all); });
        List<Item> say = new ArrayList<>();
        for (Item it : all) if (it.sound() && !it.text.isEmpty() && say.size() < 10) say.add(it);
        if (!HardAudio.videos(App.get().lang()).isEmpty()) Ui.srow(g, "As one short audio", "Your marked and replayed lines, one after the other", Ui.text(a, "›", 16, Ui.DIM), v -> { Ui.dismiss(d[0]); HardAudio.show(a, a::changed); });
        if (!say.isEmpty()) Ui.srow(g, "Say it back", "Hear a line once, say it from memory, then compare", Ui.text(a, "›", 16, Ui.DIM), v -> { Ui.dismiss(d[0]); sayBack(a, say, false); });
        if (!say.isEmpty()) Ui.srow(g, "Dictation", "A line plays, you type it or say it", Ui.text(a, "›", 16, Ui.DIM), v -> { Ui.dismiss(d[0]); sayBack(a, say, true); });
        l.addView(g);
        d[0] = Ui.sheet(a, "Review", l, false);
        Guide.on(d[0], "reviewlength");
    }

    private static Cards.Request card(Item it, String text, String lang) {
        Cards.Request r = new Cards.Request();
        r.lang = lang; r.kind = "text"; r.sentence = text; r.title = it.from;
        if (it.video != null && it.end > it.start) { r.kind = "video"; r.video = Player.videoUri(it.video).toString(); r.videoName = Vids.forPc(it.video); r.start = it.start; r.end = it.end; }
        return r;
    }

    private static void sayBack(MainActivity a, List<Item> say, boolean write) {
        String lang = App.get().lang();
        App.get().bg(() -> {
            List<Subs.Cue> cs = new ArrayList<>();
            for (Item it : say) { ends(it, lang); cs.add(new Subs.Cue(it.start, it.end, it.text)); }
            App.get().post(() -> {
                if (write) Dictate.show(a, lang, i -> uri(say.get(i)), cs, 0, i -> late(say.get(i)), (i, s) -> card(say.get(i), s, lang));
                else Chorus.memory(a, i -> uri(say.get(i)), cs, 0, i -> late(say.get(i)));
            });
        });
    }

    // ---------------------------------------------------------------- a line made ready: its word, its meaning, its sound (not on the screen's thread)
    static final class Ready { int[] at; String mean = ""; }

    /** The word to guess (when the line came without one), where it stands and what it means. */
    static Ready ready(Item it, String lang, Colourer col) {
        if (it.word == null) {
            Subs.Cue c = new Subs.Cue(it.start, it.start + 1, it.text);
            List<Study.Word> ws = Study.newWords(lang, col, Collections.singletonList(c), 1);
            it.word = ws.isEmpty() ? "" : ws.get(0).surface;
        }
        Ready r = new Ready();
        int[] whole = find(it.text, it.word, lang);
        r.at = whole != null ? whole : find(it.text, it.as, lang);
        if (!it.word.isEmpty()) r.mean = meaning(r.at == null ? it.word : it.text.substring(r.at[0], r.at[1]), it.word, lang);
        return r;
    }

    private static String meaning(String surface, String word, String lang) {
        for (String w : new String[]{word, surface}) {
            Study.Word x = new Study.Word();
            x.surface = w;
            x.res = App.get().dicts.lookup(w, lang);
            String m = Study.meanings(x);
            if (!m.isEmpty()) return m;
        }
        return "";
    }

    static Uri uri(Item it) throws IOException { return it.video != null ? Player.videoUri(it.video) : Uri.parse(Stream.resolve(Stream.SCHEME + it.id)); }

    /** How far the subtitles were moved in the player. */
    static double late(Item it) { return it.video == null ? 0 : App.get().prefs().getFloat("delay_" + it.video.getName(), 0f); }

    /** A mark knows where its line starts; where it stops is in the subtitles. */
    private static void ends(Item it, String lang) {
        if (it.end > it.start) return;
        List<Subs.Cue> cs = it.video == null ? null : Player.cuesOf(it.video, lang);
        if (cs != null) for (Subs.Cue c : cs) if (Math.abs(c.start - it.start) < 0.15) it.end = Math.min(c.end, c.start + 15);
        if (it.end <= it.start) it.end = it.start + 4;
    }

    static File sound(android.content.Context c, Item it, String lang, String base) throws IOException {
        ends(it, lang);
        double late = late(it);
        return Chorus.cutter.cut(c, uri(it), Math.max(0, it.start + late - 0.15), it.end + late + 0.2, c.getCacheDir(), base);
    }

    // ---------------------------------------------------------------- the word in its line
    /** Where WORD stands in TEXT, also inflected; null when it is not found. */
    static int[] find(String text, String word, String lang) {
        if (word == null || word.isEmpty()) return null;
        Matcher m = Pattern.compile("(?iu)(?<!\\p{L})" + Pattern.quote(word) + "(?!\\p{L})").matcher(text);
        if (m.find()) return new int[]{m.start(), m.end()};
        String w = word.toLowerCase(Locale.ROOT);
        for (int[] at : Subs.words(text)) if (App.get().dicts.candidates(text.substring(at[0], at[1]).toLowerCase(Locale.ROOT), lang).contains(w)) return at;
        int i = text.toLowerCase(Locale.ROOT).indexOf(w);                       // languages without spaces
        return i >= 0 && w.length() > 1 && text.length() == text.toLowerCase(Locale.ROOT).length() ? new int[]{i, i + w.length()} : null;
    }

    /** One round: a card at a time. */
    static final class Round {
        final MainActivity a;
        final List<Item> todo;
        final int all;
        final String lang = App.get().lang();
        final Colourer col = new Colourer(lang);
        int at, got, first;
        boolean shown;
        Dialog d;
        LinearLayout stage, foot;
        TextView count;
        private MediaPlayer mp;
        private int turn;

        private long since;
        private final Runnable then;

        Round(MainActivity a, List<Item> todo, int all, Runnable then) { this.a = a; this.todo = todo; this.all = all; this.then = then; first = todo.size(); }

        void show() {
            LinearLayout l = Ui.col(a);
            int p = Ui.dp(a, 16);
            l.setPadding(p, 0, p, p);
            count = Ui.text(a, "", 13, Ui.DIM);
            l.addView(count);
            stage = Ui.col(a);
            stage.setGravity(Gravity.CENTER);
            android.widget.ScrollView sv = new android.widget.ScrollView(a);
            sv.setFillViewport(true);
            sv.addView(stage);
            l.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
            foot = Ui.col(a);
            l.addView(foot);
            d = Ui.sheet(a, "Review", l, true);
            Guide.on(d, "reviewround");
            d.setOnDismissListener(x -> { turn++; quiet(); send(lang); if (then != null) then.run(); a.changed(); });
            draw();
        }

        void draw() {
            turn++;
            quiet();
            stage.removeAllViews();
            foot.removeAllViews();
            if (at >= todo.size()) { end(); return; }
            Item it = todo.get(at);
            shown = false;
            int my = turn;
            count.setText((at + 1) + " of " + todo.size());
            stage.addView(Ui.hint(a, "looking…"));
            App.get().bg(() -> {                                                   // the word to guess and its meaning: the dictionaries are read off the screen's thread
                Ready r = ready(it, lang, col);
                App.get().post(() -> { if (my == turn) front(it, r.at, r.mean); });
            });
            if (it.sound()) hear(it, my);
        }

        private void front(Item it, int[] where, String mean) {
            since = android.os.SystemClock.elapsedRealtime();
            stage.removeAllViews();
            TextView tag = Ui.text(a, it.again ? "Once more" : it.leech ? "This one keeps slipping away" : new String[]{"From a video", "You saved this word", "You may be about to forget this"}[it.kind], 13, Ui.DIM);
            tag.setGravity(Gravity.CENTER);
            Ui.add(stage, tag, 12);
            boolean listen = it.word.isEmpty();                                    // no new word in it: the whole line is what to hear
            TextView line = Ui.text(a, "", 24, Ui.TEXT);
            line.setGravity(Gravity.CENTER);
            line.setTypeface(Ui.medium());
            line.setText(it.text.isEmpty() ? it.word : listen ? "What do they say?" : where == null ? it.text : it.text.substring(0, where[0]) + "______" + it.text.substring(where[1]));
            Ui.add(stage, line, 16);
            TextView hint = Ui.text(a, "", 16, Ui.DIM);
            hint.setGravity(Gravity.CENTER);
            boolean hides = where != null && !listen;
            if (hides && !mean.isEmpty()) {
                if (it.sound()) { hint.setText("Tap for a hint"); hint.setOnClickListener(v -> hint.setText(mean)); }
                else hint.setText(mean);                                           // nothing to hear: the meaning is the question
            } else if (!listen && where == null) hint.setText(it.text.isEmpty() ? "What does it mean?" : "What does “" + it.word + "” mean?");
            Ui.add(stage, hint, 16);
            if (it.sound()) {
                TextView h = Kit.textButton(a, "Hear it again", "Hear the line again", false, v -> hear(it, turn));
                LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                p.bottomMargin = Ui.dp(a, 14);
                stage.addView(h, p);
            }
            foot.removeAllViews();
            foot.addView(Ui.primary(a, "Show the answer", v -> back(it, where, mean, line, hint)));
        }

        private void back(Item it, int[] where, String mean, TextView line, TextView hint) {
            if (shown) return;
            shown = true;
            SpannableStringBuilder s = new SpannableStringBuilder(it.text.isEmpty() ? it.word : it.text);
            if (where != null) {
                s.setSpan(new ForegroundColorSpan(Ui.ACCENT), where[0], where[1], 0);
                s.setSpan(new StyleSpan(Typeface.BOLD), where[0], where[1], 0);
            }
            line.setText(s);
            hint.setOnClickListener(null);
            hint.setTextColor(Ui.TEXT);
            hint.setText(it.word.isEmpty() ? "" : (where != null && it.text.substring(where[0], where[1]).equalsIgnoreCase(it.word) ? "" : it.word + (mean.isEmpty() ? "" : ": ")) + mean);
            hint.setVisibility(hint.getText().length() == 0 ? View.GONE : View.VISIBLE);
            if (!it.tr.isEmpty()) {
                TextView t = Ui.text(a, it.tr, 15, Ui.DIM);
                t.setGravity(Gravity.CENTER);
                Ui.add(stage, t, 12);
            }
            if (!it.from.isEmpty()) {
                TextView t = Ui.text(a, it.from, 12, Ui.DIM);
                t.setGravity(Gravity.CENTER);
                Ui.add(stage, t, 8);
            }
            if (!it.word.isEmpty()) {
                View more = Kit.textButton(a, "Word card", "Open the word card of " + it.word, false, v -> {
                    WordSheet.show(a, lang, where == null ? it.word : it.text.substring(where[0], where[1]), card(it, it.text, lang), null);
                });
                LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                p.topMargin = Ui.dp(a, 4);
                stage.addView(more, p);
            }
            if (it.sound()) hear(it, turn);
            else if (!it.text.isEmpty() && SentenceAudio.has(lang, it.text)) SentenceAudio.play(a, lang, it.text);
            foot.removeAllViews();
            LinearLayout bs = Ui.row(a);
            TextView[] three = {Kit.textButton(a, "Missed it", "Missed it", false, v -> answer(it, false, false)), Kit.textButton(a, "Got it", "Got it", true, v -> answer(it, true, false)),
                    Kit.textButton(a, "Easy", "Easy", false, v -> answer(it, true, true))};
            for (int i = 0; i < 3; i++) {
                three[i].setPadding(0, 0, 0, 0);
                three[i].setMinHeight(Ui.dp(a, 52));
                LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                if (i > 0) p.leftMargin = Ui.dp(a, 8);
                bs.addView(three[i], p);
            }
            foot.addView(bs);
        }

        private void answer(Item it, boolean yes, boolean easy) {
            took(android.os.SystemClock.elapsedRealtime() - since);
            if (it.again) { if (!yes) todo.add(it); }                             // the second time in one round only says whether it sticks now
            else {
                Review.answer(lang, it, yes, easy, System.currentTimeMillis());
                if (yes) got++;
                else { it.again = true; todo.add(it); }
            }
            at++;
            draw();
        }

        private void end() {
            count.setText("");
            TextView t = Ui.text(a, got + " of " + first, 40, Ui.ACCENT);
            t.setTypeface(Ui.bold());
            t.setGravity(Gravity.CENTER);
            stage.addView(t);
            int left = Math.max(0, all - first);
            int missed = first - got;
            TextView h = Ui.text(a, "remembered at once." + (missed > 0 ? " The " + (missed == 1 ? "one" : missed) + " you missed " + (missed == 1 ? "comes" : "come") + " back tomorrow." : ""), 16, Ui.TEXT);
            h.setGravity(Gravity.CENTER);
            stage.addView(h);
            if (left > 0 && then == null) Ui.add(foot, Ui.primary(a, "Next round (" + left + " left)", v -> { d.dismiss(); Review.start(a, due(lang), lines(App.get().prefs().getInt("review_min", 5)), null); }), 8);
            foot.addView(Ui.button(a, "Done", v -> d.dismiss()));
        }

        // ---- the sound of the line
        private void quiet() {
            if (mp != null) { try { mp.stop(); } catch (RuntimeException ignored) { } mp.release(); mp = null; }
        }

        private File cutOf;                                                        // the sound of the card on screen, cut once
        private Item cutItem;

        private void hear(Item it, int my) {
            if (cutItem == it && cutOf != null && cutOf.isFile()) { start(cutOf); return; }
            App.get().bg(() -> {
                try {
                    File f = sound(a, it, lang, "review_" + my);
                    App.get().post(() -> {
                        if (my != turn) { //noinspection ResultOfMethodCallIgnored
                            f.delete(); return; }
                        if (cutOf != null && !cutOf.equals(f)) //noinspection ResultOfMethodCallIgnored
                            cutOf.delete();
                        cutOf = f;
                        cutItem = it;
                        start(f);
                    });
                } catch (IOException | RuntimeException e) { android.util.Log.w("Glossa", "review sound", e); }     // the PC is off or the video is gone: the text is enough
            });
        }

        private void start(File f) {
            quiet();
            try {
                mp = new MediaPlayer();
                mp.setDataSource(f.getPath());
                mp.prepare();
                mp.start();
            } catch (IOException | RuntimeException e) { quiet(); }
        }
    }
}
