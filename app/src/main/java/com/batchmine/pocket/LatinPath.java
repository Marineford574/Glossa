package com.batchmine.pocket;

import android.app.Dialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.batchmine.pocket.core.Book;
import com.batchmine.pocket.core.Json;
import com.batchmine.pocket.core.LatinDay;
import com.batchmine.pocket.core.LatinForms;

import java.io.File;
import java.io.IOException;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.TreeMap;

/**
 * Latin by chapter (25 Dec 2026): Familia Romana from capitulum I on. Each chapter has its grammar points (from the PC, with your status), the endings it
 * brings with a drill of just those (core/LatinForms, made on the phone), and its text when the book is in the library. You mark a chapter as done, and
 * Home says where you are.
 */
final class LatinPath {
    private LatinPath() { }

    private static final String LANG = "la", LIST = "latin_points";

    private static SharedPreferences sp() { return App.get().prefs(); }

    /** The chapter you are at: the one after the last you finished. 0: not begun. */
    static int at() { return LatinPlan.has() ? LatinPlan.at() : sp().getInt("la_chapter", 0); }

    static Set<String> done() {
        if (!LatinPlan.has()) return new HashSet<>(sp().getStringSet("la_done", new HashSet<>()));
        Set<String> d = new HashSet<>();                                                // the plan of the PC knows it
        for (Object c : Json.arr(LatinPlan.pack().get("chapters"))) if (LatinDay.done(Json.obj(c))) d.add(String.valueOf((int) Json.num(Json.obj(c).get("n"), 0)));
        return d;
    }

    static void done(int ch, boolean yes) {
        Set<String> d = done();
        if (yes) d.add(String.valueOf(ch)); else d.remove(String.valueOf(ch));
        sp().edit().putStringSet("la_done", d).putInt("la_chapter", yes ? Math.max(at(), Math.min(last(), ch + 1)) : ch).apply();
    }

    private static long drawn;                              // when Home was drawn

    static void register() {
        Extras.homeCard("latin", 250, (a, l) -> {
            if (!App.get().lang().equals(LANG)) return;
            drawn = System.currentTimeMillis();                                          // (before asking: with nothing to ask the answer is there at once)
            LatinPlan.sync(LatinPlan.FRESH, () -> { if (!a.isFinishing() && LatinPlan.has() && LatinPlan.came() > drawn) a.changed(); });
            if (LatinPlan.has()) {
                String says = LatinPage.says();
                if (!says.isEmpty()) Kit.add(l, Kit.actionCard(a, "Today's Latin", says, "Go on", v -> LatinPage.open(a)), 14);
                return;
            }
            if (at() == 0) return;
            int ch = at();
            Kit.add(l, Kit.actionCard(a, "Chapter " + LatinForms.roman(ch) + (title(ch).isEmpty() ? "" : " · " + title(ch)), "Familia Romana by chapter: its grammar and its endings.", "Go on", v -> chapter(a, ch, () -> a.changed())), 14);
        });
    }

    // ---------------------------------------------------------------- what belongs to a chapter
    static int of(Grammar.Point p) { return p.level.startsWith("cap. ") ? LatinForms.number(p.level.substring(5)) : 0; }

    /** The points by chapter, as the last sync brought them. */
    static TreeMap<Integer, List<Grammar.Point>> chapters() {
        TreeMap<Integer, List<Grammar.Point>> m = new TreeMap<>();
        for (int n = 1; n <= LatinForms.LAST; n++) m.put(n, new ArrayList<>());
        for (Grammar.Point p : Grammar.points(LANG)) if (of(p) > 0) m.computeIfAbsent(of(p), k -> new ArrayList<>()).add(p);
        return m;
    }

    private static int last() { return chapters().lastKey(); }

    /** The title of a chapter as the PC knows it, "" before it was asked. */
    static String title(int ch) {
        for (Object o : Json.arr(PcMore.raw(LIST).get("points"))) {
            Map<String, Object> m = Json.obj(o);
            if ((int) Json.num(m.get("order"), 0) == ch) return Json.str(m.get("chapter_title"), "");
        }
        return "";
    }

    // ---------------------------------------------------------------- its text in the library
    private static final Map<String, Integer> PLACE = new HashMap<>();                   // "<book>:<chapter>" -> which chapter of the file, -1 none

    private static String plain(String s) { return Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}+", "").toLowerCase(Locale.ROOT); }

    private static boolean course(String title) { return plain(title).matches(".*(familia romana|lingua latina|per se illustrata|llpsi|roma aeterna).*"); }

    /** Which chapter of BOOK is chapter CH: "Capitulum III", "CAP. III", "III. Puer improbus" or its title. -1: none. */
    static int place(Book b, int ch, String title) {
        String no = LatinForms.roman(ch).toLowerCase(Locale.ROOT), t = plain(title);
        for (int i = 0; i < b.chapters.size(); i++) {
            String h = plain(b.chapters.get(i).title).replace('v', 'u').replaceAll("[^a-z0-9]+", " ").trim();
            String n = no.replace('v', 'u');
            if (h.matches("(.* )?cap(itulum|itul|it)? (" + n + "|" + ch + ")( .*)?") || h.equals(n) || h.startsWith(n + " ") && !t.isEmpty() && h.contains(t.replace('v', 'u')) || !t.isEmpty() && h.equals(t.replace('v', 'u'))) return i;
        }
        return -1;
    }

    /** Looks for the chapter's text among the Latin books; THEN with its book, not at all when it is not here. */
    private static void text(int ch, java.util.function.BiConsumer<MainActivity.BookInfo, Integer> then) {
        String t = title(ch);
        App.get().bg(() -> {
            for (MainActivity.BookInfo b : MainActivity.bookList(LANG)) {
                if (!course(b.title)) continue;
                Integer p = PLACE.get(b.id + ":" + ch);
                if (p == null) {
                    try { p = place(Book.read(b.file), ch, t); } catch (IOException | RuntimeException e) { continue; }
                    PLACE.put(b.id + ":" + ch, p);
                }
                if (p < 0) continue;
                int at = p;
                App.get().post(() -> then.accept(b, at));
                return;
            }
        });
    }

    // ---------------------------------------------------------------- all chapters
    static Dialog open(MainActivity a) {
        LinearLayout l = Ui.col(a);
        l.setPadding(Ui.dp(a, 12), 0, Ui.dp(a, 12), Ui.dp(a, 20));
        Dialog[] d = new Dialog[1];
        Runnable[] draw = new Runnable[1];
        draw[0] = () -> {
            l.removeAllViews();
            Set<String> done = done();
            int now = Math.max(1, at()), read = 0;
            for (int n = 1; n <= LatinForms.LAST; n++) if (done.contains(String.valueOf(n))) read++;
            LinearLayout top = Ui.col(a);
            top.setPadding(Ui.dp(a, 16), Ui.dp(a, 14), Ui.dp(a, 16), Ui.dp(a, 14));
            top.setBackground(Ui.round(Ui.tonal(), Ui.dp(a, 18)));
            TextView k = Ui.text(a, at() == 0 ? "Begin here" : "You are at", 13, Ui.mix(Ui.tonal(), Ui.onTonal(), 0.75f));
            top.addView(k);
            TextView h = Ui.text(a, "Chapter " + LatinForms.roman(now) + (title(now).isEmpty() ? "" : " · " + title(now)), 19, Ui.onTonal());
            h.setTypeface(Ui.bold());
            top.addView(h);
            TextView s = Ui.text(a, read + " of " + LatinForms.LAST + " chapters of Familia Romana done", 13, Ui.mix(Ui.tonal(), Ui.onTonal(), 0.75f));
            s.setPadding(0, Ui.dp(a, 4), 0, Ui.dp(a, 8));
            top.addView(s);
            View bar = Ui.progress(a, read / (float) LatinForms.LAST);
            top.addView(bar);
            Ui.add(top, new View(a), 6);
            top.addView(Ui.primary(a, at() == 0 ? "Start with chapter I" : "Go on", v -> chapter(a, now, draw[0])));
            Ui.add(l, top, 14);
            boolean second = false;
            for (Map.Entry<Integer, List<Grammar.Point>> e : chapters().entrySet()) {
                int n = e.getKey();
                if (n > LatinForms.LAST && !second) { second = true; Ui.add(l, Ui.title(a, "Roma Aeterna"), 6); }
                if (n == 1) Ui.add(l, Ui.title(a, "Familia Romana"), 6);
                Ui.add(l, row(a, n, e.getValue(), done.contains(String.valueOf(n)), n == at(), v -> chapter(a, n, draw[0])), 6);
            }
            if (Grammar.points(LANG).isEmpty()) l.addView(Ui.hint(a, "The grammar points of each chapter come from Glossa on the PC: sync with it once while Latin is chosen."));
        };
        draw[0].run();
        d[0] = Ui.sheet(a, "Latin by chapter", Ui.scroll(a, l), true);
        PcMore.refresh(LIST, "/api/grammar?lang=la", 6 * 3600000L, () -> { if (d[0].isShowing()) draw[0].run(); });
        return d[0];
    }

    private static View row(MainActivity a, int n, List<Grammar.Point> ps, boolean done, boolean now, View.OnClickListener l) {
        TextView no = Ui.text(a, done ? "✓" : LatinForms.roman(n), done ? 18 : 14, done ? Ui.good() : now ? Ui.ACCENT : Ui.TEXT);
        no.setTypeface(Ui.bold());
        no.setGravity(Gravity.CENTER);
        no.setBackground(Ui.round(Ui.mix(Ui.CARD, done ? Ui.good() : now ? Ui.ACCENT : Ui.TEXT, 0.12f), Ui.dp(a, 12)));
        int known = 0;
        for (Grammar.Point p : ps) if (Grammar.status(LANG, p).equals("known")) known++;
        String t = title(n), sub = ps.isEmpty() ? "" : ps.size() + (ps.size() == 1 ? " point" : " points") + (known > 0 ? ", " + known + " known" : "");
        String ends = n <= LatinForms.LAST ? String.join(", ", LatinForms.fresh(n)) : "";
        return Kit.pictureRow(a, Kit.sized(no, 48, 40), t.isEmpty() ? "Chapter " + LatinForms.roman(n) : done ? LatinForms.roman(n) + " · " + t : t, sub + (sub.isEmpty() || ends.isEmpty() ? "" : " · ") + ends, null, l, null);
    }

    // ---------------------------------------------------------------- one chapter
    static void chapter(MainActivity a, int ch, Runnable changed) {
        if (at() == 0 && !LatinPlan.has()) sp().edit().putInt("la_chapter", ch).apply();
        List<Grammar.Point> ps = chapters().getOrDefault(ch, new ArrayList<>());
        LinearLayout l = Ui.col(a);
        l.setPadding(Ui.dp(a, 16), 0, Ui.dp(a, 16), Ui.dp(a, 20));
        Dialog[] d = new Dialog[1];
        String name = "Chapter " + LatinForms.roman(ch);
        if (!title(ch).isEmpty()) { TextView t = Ui.text(a, title(ch), 22, Ui.TEXT); t.setTypeface(Ui.bold()); Ui.add(l, t, 10); }
        LinearLayout read = Ui.col(a);
        l.addView(read);
        text(ch, (b, at) -> {
            if (d[0] == null || !d[0].isShowing()) return;
            read.addView(Kit.pictureRow(a, Kit.sized(Covers.of(a, b.id, b.title, "", 40, 60), 40, 60), "Read the chapter", b.title, null, v -> a.startActivity(new Intent(a, Reader.class).putExtra("id", b.id).putExtra("chapter", at)), null));
            read.addView(new View(a), new LinearLayout.LayoutParams(1, Ui.dp(a, 10)));
        });
        if (ch <= LatinForms.LAST) {
            List<String> f = LatinForms.fresh(ch);
            l.addView(Ui.title(a, "Endings"));
            Ui.add(l, Ui.text(a, f.isEmpty() ? "This chapter brings no new endings. The drill goes over the latest ones." : "New here: " + String.join(" · ", f), 15, Ui.TEXT), 10);
            Ui.add(l, Ui.primary(a, f.isEmpty() ? "Practise the latest endings" : "Practise the new endings", v -> Drill.run(a, LANG, name + ": endings", LatinForms.drill(ch, true, 12, new Random()), false, null)), 8);
            Ui.add(l, Kit.textButton(a, "All endings up to here", "Practise all endings up to here", false, v -> Drill.run(a, LANG, "Endings up to " + LatinForms.roman(ch), LatinForms.drill(ch, false, 15, new Random()), false, null)), 16);
        }
        LinearLayout list = Ui.col(a);
        Runnable[] draw = new Runnable[1];
        draw[0] = () -> {
            list.removeAllViews();
            int fresh = 0;
            for (Grammar.Point p : ps) {
                String st = Grammar.status(LANG, p);
                if (st.isEmpty()) fresh++;
                String sub = (st.isEmpty() ? "" : (st.equals("learning") ? "◐ learning" : "✓ known") + " · ") + p.explain;
                Ui.add(list, Ui.item(a, p.name, sub.length() > 140 ? sub.substring(0, 137) + "…" : sub, v -> Grammar.detail(a, LANG, p, draw[0])), 6);
            }
            if (fresh > 0) list.addView(Kit.textButton(a, fresh == 1 ? "Learn the new one" : "Learn the " + fresh + " new ones", "Set the points without a status to learning", false, v -> {
                for (Grammar.Point p : ps) if (Grammar.status(LANG, p).isEmpty()) Grammar.setStatus(LANG, p, "learning");
                Ui.toast(a, "They come back in the points to review");
                draw[0].run();
            }));
        };
        if (!ps.isEmpty()) {
            l.addView(Ui.title(a, "Grammar"));
            draw[0].run();
            l.addView(list);
        } else if (Grammar.points(LANG).isEmpty()) l.addView(Ui.hint(a, "The grammar points come from Glossa on the PC: sync with it once while Latin is chosen."));
        if (!LatinPlan.has()) end(a, l, d, ch, changed);
        d[0] = Ui.sheet(a, name, Ui.scroll(a, l), true);
        Guide.on(d[0], "latinchapter");
        d[0].setOnDismissListener(x -> { if (changed != null) changed.run(); });
        if (PcMore.raw(LIST).isEmpty()) PcMore.refresh(LIST, "/api/grammar?lang=la", 0, () -> { });
    }

    /** The buttons under a chapter, when there is no plan of the PC, which has steps of its own. */
    private static void end(MainActivity a, LinearLayout l, Dialog[] d, int ch, Runnable changed) {
        boolean was = done().contains(String.valueOf(ch));
        l.addView(new View(a), new LinearLayout.LayoutParams(1, Ui.dp(a, 18)));
        int next = ch + 1;
        boolean more = chapters().containsKey(next);
        if (was) Ui.add(l, Kit.textButton(a, "Not done yet", "Take the tick off this chapter", false, v -> { done(ch, false); Ui.dismiss(d[0]); if (changed != null) changed.run(); }), 8);
        l.addView(was && more ? Ui.primary(a, "On to chapter " + LatinForms.roman(next), v -> { Ui.dismiss(d[0]); chapter(a, next, changed); })
                : Ui.primary(a, more ? "Done: on to chapter " + LatinForms.roman(next) : "Done", v -> { done(ch, true); Ui.dismiss(d[0]); if (changed != null) changed.run(); if (more) chapter(a, next, changed); }));
    }
}
