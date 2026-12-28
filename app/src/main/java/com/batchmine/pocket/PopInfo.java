package com.batchmine.pocket;

import android.app.Activity;
import android.app.Dialog;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.batchmine.pocket.core.Json;
import com.batchmine.pocket.core.PcLink;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * What the PC's word popup knows about a word besides its meanings, in the phone's (22 Dec 2026): your card for it and when it comes back, how
 * often it is in your library, a clearer line to make the card from, how sure you are of it; and the AI's translation and meaning. They are small
 * chips under the word (the meanings keep the room), a tap opens the rest.
 */
final class PopInfo {
    private PopInfo() { }

    interface Still { boolean on(); }

    /** Adds the chips to ROW when the PC answers, as long as the popup still shows this word (STILL). HAS is told when there is a card for it, with what opens it. */
    static void chips(Activity a, ViewGroup row, String lang, String lemma, String word, String sentence, Cards.Request base, Still still, java.util.function.Consumer<Runnable> has) {
        App app = App.get();
        PcLink pc = app.pc();
        if (pc == null) return;
        app.bg(() -> {
            Map<String, Object> r;
            Map<String, Object> b = new LinkedHashMap<>();
            List<Object> ws = new ArrayList<>();
            ws.add(lemma);
            if (!word.equalsIgnoreCase(lemma)) ws.add(word);
            b.put("lang", lang); b.put("words", ws); b.put("sentence", sentence);
            try { r = pc.post("/api/ext/popinfo", b, 20000); } catch (IOException | RuntimeException e) { return; }        // the PC off: the popup is as it was
            app.post(() -> {
                if (!still.on() || Ui.gone(a)) return;
                List<Object> notes = Json.arr(r.get("notes"));
                Map<String, Object> better = Json.obj(r.get("better"));
                int same = (int) Json.num(r.get("same"), 0), lines = (int) Json.num(r.get("lines"), 0);
                Runnable open = () -> sheet(a, lang, lemma, sentence, base, r);
                if (!notes.isEmpty()) { add(a, row, 0, "✓ Has a card" + due(Json.obj(notes.get(0)), " · "), "Your card for this word", open); has.accept(open); }      // the first of the row: before you make a second one
                if (same > 0) add(a, row, "Line already on a card", "This line is already on " + same + " of your cards", open);
                if (!better.isEmpty()) add(a, row, "A clearer line", "A clearer line with this word from your library", open);
                if (lines > 0) add(a, row, lines + (Json.bool(r.get("more"), false) ? "+" : "") + "× in your library", "Where this word comes up", open);
                if (notes.isEmpty() && better.isEmpty() && lines == 0) add(a, row, "About it…", "What the PC knows about this word", open);
            });
        });
    }

    private static void add(Activity a, ViewGroup row, String s, String label, Runnable tap) { add(a, row, -1, s, label, tap); }

    private static void add(Activity a, ViewGroup row, int at, String s, String label, Runnable tap) {
        TextView t = Ui.text(a, s, 12, Ui.onTonal());
        t.setBackground(Ui.press(Ui.tonal(), 0, Ui.dp(a, 10)));
        t.setPadding(Ui.dp(a, 10), Ui.dp(a, 4), Ui.dp(a, 10), Ui.dp(a, 4));
        t.setContentDescription(label);
        t.setOnClickListener(v -> tap.run());
        Guide.spot(t, "info");
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.rightMargin = Ui.dp(a, 6);
        row.addView(t, at, lp);
    }

    /** When the first card of a note comes back: BEFORE + "due 3 Jan", or "" when that is not known. */
    static String due(Map<String, Object> note, String before) {
        List<Object> cs = Json.arr(note.get("cards"));
        if (cs.isEmpty()) return "";
        Map<String, Object> c = Json.obj(cs.get(0));
        if (Json.bool(c.get("suspended"), false)) return before + "suspended";
        if ("new".equals(c.get("state"))) return before + "not reviewed yet";
        long d = (long) Json.num(c.get("due"), 0);
        return d == 0 ? "" : before + (d * 1000 <= System.currentTimeMillis() ? "due now" : "due " + PcMore.day(d, System.currentTimeMillis(), false));
    }

    private static void sheet(Activity a, String lang, String lemma, String sentence, Cards.Request base, Map<String, Object> r) {
        App app = App.get();
        LinearLayout l = Ui.col(a);
        l.setPadding(Ui.dp(a, 16), 0, Ui.dp(a, 16), Ui.dp(a, 20));
        Dialog[] d = new Dialog[1];
        LinearLayout mem = Ui.col(a);                                              // how sure you are of it (asked now)
        l.addView(mem);
        for (Object o : Json.arr(r.get("notes"))) {
            Map<String, Object> n = Json.obj(o);
            LinearLayout c = Kit.card(a, null);
            TextView h = Ui.text(a, "Your card for “" + Json.str(n.get("word"), lemma) + "”" + due(n, " · "), 15, Ui.TEXT);
            h.setTypeface(Ui.medium());
            c.addView(h);
            String s = Json.str(n.get("sentence"), "");
            if (!s.isEmpty()) c.addView(Ui.text(a, s, 14, Ui.DIM));
            if (base != null && base.kind.equals("text") && !sentence.isEmpty()) {
                Flow f = new Flow(a, 8);
                f.setPadding(0, Ui.dp(a, 10), 0, 0);
                f.addView(Kit.assist(a, "Add this sentence to it", "This sentence takes turns with the card's own one", true, v -> {
                    Map<String, Object> b = new LinkedHashMap<>(), sen = new LinkedHashMap<>();
                    sen.put("kind", "book"); sen.put("src", ""); sen.put("text", sentence); sen.put("title", base.title);
                    b.put("lang", lang); b.put("nid", String.valueOf((long) Json.num(n.get("nid"), 0))); b.put("source", "raw"); b.put("sentence", sen);
                    send(a, "/api/alt/add", b, "The sentence goes onto your card", d);
                }));
                c.addView(f);
            }
            Ui.add(l, c, 10);
        }
        int same = (int) Json.num(r.get("same"), 0);
        if (same > 0) Ui.add(l, Ui.hint(a, "This line is already on " + same + " of your cards" + ": another line gives the word more variety."), 6);
        Map<String, Object> x = Json.obj(r.get("better"));
        if (!x.isEmpty()) {
            LinearLayout c = Kit.card(a, null);
            TextView h = Ui.text(a, "A clearer line" + (Json.num(x.get("unknown"), 1) == 0 ? ", with no other new word" : ""), 15, Ui.TEXT);
            h.setTypeface(Ui.medium());
            c.addView(h);
            c.addView(Ui.text(a, Json.str(x.get("text"), "").replaceAll("<[^>]+>", ""), 16, Ui.TEXT));
            String tr = Json.str(x.get("tr"), "");
            if (!tr.isEmpty()) c.addView(Ui.text(a, tr.replaceAll("<[^>]+>", ""), 14, Ui.DIM));
            c.addView(Ui.text(a, (Json.str(x.get("name"), "") + " " + Json.str(x.get("where"), "")).trim(), 12, Ui.DIM));
            Flow f = new Flow(a, 8);
            f.setPadding(0, Ui.dp(a, 10), 0, 0);
            f.addView(Kit.assist(a, "Make the card from this line", "The PC makes the card from it, with its sound and picture", true, v -> {
                Map<String, Object> b = new LinkedHashMap<>();
                b.put("lang", lang); b.put("id", x.get("id")); b.put("word", lemma);
                send(a, "/api/ext/popmine", b, "The PC is making the card for “" + lemma + "” from that line", d);
            }));
            c.addView(f);
            Ui.add(l, c, 10);
        }
        int lines = (int) Json.num(r.get("lines"), 0), videos = (int) Json.num(r.get("videos"), 0);
        if (lines > 0) Kit.add(l, Kit.actionCard(a, lines + (Json.bool(r.get("more"), false) ? "+" : "") + " lines in your library", videos > 1 ? "In " + videos + " videos and books" : "In your videos and books",
                a instanceof MainActivity ? "Show" : null, a instanceof MainActivity ? v -> PcMedia.search((MainActivity) a, lemma) : null));
        if (Json.num(r.get("rank"), 0) > 0) l.addView(Ui.hint(a, String.format(Locale.ENGLISH, "Number %,d in your list of the commonest words", (int) Json.num(r.get("rank"), 0))));
        d[0] = Ui.sheet(a, lemma, Ui.scroll(a, l), false);
        Guide.on(d[0], "wordinfo");
        PcLink pc = app.pc();
        if (pc != null) app.bg(() -> {
            Map<String, Object> m;
            try { m = pc.get("/api/memory/word?lang=" + PcLink.enc(lang) + "&word=" + PcLink.enc(lemma), 15000); } catch (IOException e) { return; }
            String s = memory(m);
            app.post(() -> { if (!s.isEmpty()) mem.addView(Ui.hint(a, s)); });
        });
    }

    /** The PC's word memory in a line: "You remember it with 84% · 12 reviews · met 30× · looked up 2×". */
    static String memory(Map<String, Object> m) {
        if (!Json.bool(m.get("known_to_glossa"), false)) return "";
        List<String> b = new ArrayList<>();
        b.add("Chance you remember it now: " + Math.round(100 * Json.num(m.get("recall_now"), 0)) + "%");
        int rev = (int) Json.num(m.get("reviews"), 0), laps = (int) Json.num(m.get("lapses"), 0), met = (int) Math.round(Json.num(m.get("met"), 0)), look = (int) Json.num(m.get("lookups"), 0);
        if (rev > 0) b.add(rev + (rev == 1 ? " review" : " reviews") + (laps > 0 ? " (" + laps + " forgotten)" : ""));
        if (met > 0) b.add("met " + met + "×");
        if (look > 0) b.add("looked up " + look + "×");
        return String.join(" · ", b);
    }

    private static void send(Activity a, String path, Map<String, Object> b, String done, Dialog[] d) {
        App app = App.get();
        if (d[0] != null) d[0].dismiss();
        app.bg(() -> {
            String say;
            try {
                Map<String, Object> r = app.pc().post(path, b, 60000);
                say = r.get("error") != null ? Json.str(r.get("error"), "") : done;
            } catch (IOException e) { say = MainActivity.explain(e); }
            String s = say;
            app.post(() -> Ui.toast(a, s));
        });
    }

    /** What WORD means in SENTENCE, from the AI on the PC: THEN gets the text, or null and why not, and who wrote it. */
    static void here(Activity a, String lang, String word, String sentence, Here then) {
        PcLink pc = App.get().pc();
        if (pc == null) { then.is(null, "Link the PC first (Settings)", ""); return; }
        App.get().bg(() -> {
            String out = null, no = "", who = "";
            try {
                Map<String, Object> b = new LinkedHashMap<>();
                b.put("lang", lang); b.put("sentence", sentence); b.put("word", word);
                Map<String, Object> r = pc.post("/api/ai/define", b, 90000);
                String t = Json.str(r.get("text"), "").trim();
                who = Json.str(r.get("who"), "");
                if (r.get("error") != null) no = Json.str(r.get("error"), "No answer"); else if (t.isEmpty()) no = "No answer"; else out = t;
            } catch (IOException e) { no = MainActivity.explain(e); }
            String text = out, why = no, by = who;
            App.get().post(() -> { if (!Ui.gone(a)) then.is(text, why, by); });
        });
    }

    /** The AI on the PC did not answer a moment ago: the card does not ask for each word until then. */
    private static volatile long rest;
    static boolean answers() { return System.currentTimeMillis() >= rest; }
    static void rested() { rest = 0; }

    /** What WORD (SURFACE as it stands there) means in SENTENCE, in a few words, of the meanings SENSES: THEN gets it, empty when the PC or its AI does not answer. */
    static void few(Activity a, String lang, String word, String surface, String sentence, List<Object> senses, java.util.function.Consumer<Few> then) {
        PcLink pc = App.get().pc();
        Few f = new Few();
        if (pc == null) { then.accept(f); return; }
        App.get().bg(() -> {
            Map<String, Object> b = new LinkedHashMap<>();
            b.put("lang", lang); b.put("word", word); b.put("surface", surface); b.put("sentence", sentence); b.put("senses", senses);
            try {
                Map<String, Object> r = pc.post("/api/aimean/word", b, 60000);
                if (r.get("error") != null) rest = System.currentTimeMillis() + 120000;
                else {
                    String note = Json.str(r.get("note"), "").trim();
                    f.said = Json.str(r.get("here"), "").trim();
                    if (!f.said.isEmpty() && !note.isEmpty()) f.said += " (" + note + ")";
                    f.pick = (int) Json.num(r.get("pick"), 0);
                    if ("form".equals(r.get("mode"))) {                              // no dictionary has it, on the PC neither: what the AI takes it for
                        String kind = KINDS.getOrDefault(Json.str(r.get("kind"), ""), ""), here = f.said;
                        f.said = kind.isEmpty() ? here : here.isEmpty() ? kind : kind + ": " + here;
                        if (f.said.isEmpty()) f.said = note;
                        if (Json.bool(r.get("lemma_found"), false)) f.instead.add(Json.str(r.get("lemma"), ""));
                        else if (Json.bool(r.get("spelling_found"), false)) f.instead.add(Json.str(r.get("spelling"), ""));
                        else if (!Json.bool(r.get("card_ok"), true) && !Json.str(r.get("lemma"), "").isEmpty()) f.instead.add(Json.str(r.get("lemma"), ""));
                    }
                }
            } catch (IOException | RuntimeException e) { rest = System.currentTimeMillis() + 120000; }
            App.get().post(() -> { if (!Ui.gone(a)) then.accept(f); });
        });
    }

    /** The AI's answer: a few words, the number of the meaning it chose (from 1; 0 = none), and for a word no dictionary has the word it should be. */
    static final class Few { String said = ""; int pick; final List<String> instead = new ArrayList<>(); }

    private static final Map<String, String> KINDS = new LinkedHashMap<>();
    static {
        String[][] ks = {{"typo", "Looks misspelled or misheard"}, {"split", "Looks like words run together or cut apart"}, {"name", "A name"}, {"slang", "Slang"}, {"dialect", "Dialect"}, {"foreign", "Not this language"}, {"rare", "A rare word"}};
        for (String[] k : ks) KINDS.put(k[0], k[1]);
    }

    /** Which of the meanings GROUPS (JSON {language: [text]}) fit the word in SENTENCE: THEN gets {language: [number]} as JSON, when there are some. */
    static void fitting(Activity a, String lang, String word, String sentence, String groups, java.util.function.Consumer<String> then) {
        PcLink pc = App.get().pc();
        if (pc == null || !answers()) return;
        App.get().bg(() -> {
            try {
                Map<String, Object> b = new LinkedHashMap<>(), g = Json.obj(Json.parse(groups));
                if (g.isEmpty()) return;
                b.put("lang", lang); b.put("word", word); b.put("sentence", sentence); b.put("groups", g);
                Map<String, Object> p = Json.obj(pc.post("/api/card/meanings", b, 90000).get("picks"));
                if (!p.isEmpty()) { String js = Json.write(p); App.get().post(() -> { if (!Ui.gone(a)) then.accept(js); }); }
            } catch (IOException | RuntimeException e) { /* the PC is off: nothing is ticked */ }
        });
    }

    interface Here { void is(String text, String why, String who); }

    /** The AI on the PC: the sentence translated. */
    static void ai(Activity a, String title, String path, String lang, String word, String sentence) {
        App app = App.get();
        PcLink pc = app.pc();
        boolean mine = path.equals("/api/ai/translate") && Rough.can(lang);              // the phone can do this one by itself, roughly
        if (pc == null && !mine) { Ui.toast(a, "Link the PC first (Settings)"); return; }
        if (pc == null && !Rough.here(lang)) { Rough.ask(a, lang, () -> ai(a, title, path, lang, word, sentence)); return; }
        LinearLayout l = Ui.col(a);
        l.setPadding(Ui.dp(a, 16), 0, Ui.dp(a, 16), Ui.dp(a, 20));
        l.addView(Ui.text(a, sentence, 15, Ui.DIM));
        TextView t = Ui.text(a, "Asking…", 17, Ui.TEXT);
        t.setTextIsSelectable(true);
        t.setPadding(0, Ui.dp(a, 12), 0, 0);
        l.addView(t);
        Ui.sheet(a, title, Ui.scroll(a, l), false);
        app.bg(() -> {
            String out;
            try {
                if (pc == null || mine && Rough.here(lang) && PcBar.reach == PcBar.GONE) throw new IOException(com.batchmine.pocket.core.Why.PC_GONE);
                Map<String, Object> b = new LinkedHashMap<>();
                b.put("lang", lang); b.put("text", sentence); b.put("sentence", sentence); b.put("word", word);
                Map<String, Object> r = pc.post(path, b, 90000);
                out = Json.str(r.get("error") != null ? r.get("error") : r.get("text"), "No answer");
                String who = Json.str(r.get("who"), "");
                if (r.get("error") == null && !who.isEmpty()) out += "\n\n" + who;
            } catch (IOException e) {
                out = MainActivity.explain(e);
                if (mine && Rough.here(lang)) try { out = Rough.SIGN + Rough.of(lang, java.util.Collections.singletonList(sentence)).get(0) + "\n\n" + Rough.WHO; } catch (IOException x) { out = MainActivity.explain(x); }
            }
            String s = out;
            app.post(() -> t.setText(s));
        });
    }
}
