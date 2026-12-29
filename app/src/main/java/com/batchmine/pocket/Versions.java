package com.batchmine.pocket;

import android.app.Dialog;
import android.content.Intent;
import android.graphics.Typeface;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.method.LinkMovementMethod;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.text.style.SuperscriptSpan;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.batchmine.pocket.core.Book;
import com.batchmine.pocket.core.Json;
import com.batchmine.pocket.core.PcLink;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * The passage you read in the other versions of the same work (28 Dec 2026), the PC's ⇆ panel: the Vulgate, Erasmus, Castellio, the Greek. The PC
 * says which books have them and sends a chapter at a time, which is kept: a chapter looked at once is there with the PC off too.
 */
final class Versions {
    private final Reader a;
    private final Book book;
    private final String key;
    private Dialog d;
    private LinearLayout l;
    private int c;
    private List<Integer> spots = new ArrayList<>();             // the paragraphs where another passage begins
    private int at;
    private Map<String, Object> chapter = new LinkedHashMap<>();

    Versions(Reader a, Book book) { this.a = a; this.book = book; key = OwnBooks.key(book.id); }

    private String info() { return "versions_" + key; }

    /** The book has other versions, and is cut into the same paragraphs as on the PC (THEN runs when that turns out). */
    void look(Runnable then) {
        if (key.isEmpty() || book.manga) return;
        if (has()) { then.run(); return; }
        PcMore.refresh(info(), "/api/pocket/versions?key=" + key, 86400000L, () -> { if (!a.isFinishing() && has()) then.run(); });
    }

    boolean has() {
        if (key.isEmpty() || book.manga) return false;
        Map<String, Object> r = PcMore.raw(info());
        List<Object> n = Json.arr(r.get("paras"));
        if (r.get("work") == null || n.size() != book.chapters.size()) return false;
        for (int i = 0; i < n.size(); i++) if ((int) Json.num(n.get(i), -1) != book.chapters.get(i).paras.size()) return false;
        return true;
    }

    private Set<String> off() {
        Set<String> kept = App.get().prefs().getStringSet("vers_off", null);
        if (kept != null) return new HashSet<>(kept);
        Set<String> s = new HashSet<>();
        for (Object o : Json.arr(PcMore.raw(info()).get("versions"))) if ("en".equals(Json.obj(o).get("lang"))) s.add(Json.str(Json.obj(o).get("id"), ""));       // the English when you ask for it
        return s;
    }

    /** Opens the panel at paragraph K of chapter C. */
    void open(int c, int k) {
        this.c = c;
        l = Ui.col(a);
        l.setPadding(Ui.dp(a, 16), 0, Ui.dp(a, 16), Ui.dp(a, 20));
        l.addView(Ui.hint(a, "Getting the other versions of this chapter…"));
        d = Ui.sheet(a, "Other versions", Ui.scroll(a, l), true);
        String name = info() + "_" + c;
        Map<String, Object> kept = PcMore.raw(name);
        if (kept.get("passages") != null && Json.obj(kept.get("errors")).isEmpty()) { take(kept, k); return; }
        PcLink pc = App.get().pc();
        if (pc == null) { say("Link the PC first (Settings): it has the other versions."); return; }
        App.get().bg(() -> {
            try {
                Map<String, Object> r = pc.get("/api/pocket/versions/chapter?key=" + key + "&c=" + c, 240000);
                App.get().post(() -> { PcMore.keep(name, r); if (d.isShowing()) take(r, k); });
            } catch (IOException e) { App.get().post(() -> { if (d.isShowing()) say(MainActivity.explain(e)); }); }
        });
    }

    private void say(String s) { l.removeAllViews(); l.addView(Ui.hint(a, s)); }

    private void take(Map<String, Object> r, int k) {
        chapter = r;
        TreeMap<Integer, Integer> by = new TreeMap<>();
        for (Map.Entry<String, Object> e : Json.obj(r.get("paras")).entrySet()) by.put(Integer.parseInt(e.getKey()), (int) Json.num(e.getValue(), 0));
        spots.clear();
        int last = -1;
        for (Map.Entry<Integer, Integer> e : by.entrySet()) { if (e.getValue() != last) spots.add(e.getKey()); last = e.getValue(); }
        if (spots.isEmpty()) { say("This chapter has no passage that the other versions have."); return; }
        at = 0;
        for (int i = 0; i < spots.size(); i++) if (spots.get(i) <= k) at = i;
        draw();
    }

    private void draw() {
        l.removeAllViews();
        int para = spots.get(at);
        Map<String, Object> x = Json.obj(Json.arr(chapter.get("passages")).get((int) Json.num(Json.obj(chapter.get("paras")).get(String.valueOf(para)), 0))), vs = Json.obj(x.get("v")), no = Json.obj(chapter.get("errors"));
        LinearLayout head = Ui.row(a);
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView t = Ui.text(a, Json.str(x.get("label"), ""), 17, Ui.TEXT);
        t.setTypeface(Ui.bold());
        head.addView(t, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        head.addView(Kit.iconButton(a, R.drawable.ic_pl_chev_l, "The passage before", false, v -> { if (at > 0) { at--; draw(); } }));
        head.addView(Kit.iconButton(a, R.drawable.ic_pl_chev_r, "The next passage", false, v -> { if (at < spots.size() - 1) { at++; draw(); } }));
        l.addView(head);
        Set<String> off = off();
        List<Object> all = Json.arr(PcMore.raw(info()).get("versions"));
        String cur = Json.str(PcMore.raw(info()).get("cur"), "");
        Flow pick = new Flow(a, 8);
        for (Object o : all) {
            Map<String, Object> v = Json.obj(o);
            String id = Json.str(v.get("id"), "");
            pick.addView(Kit.chip(a, Json.str(v.get("name"), id), !off.contains(id), q -> {
                Set<String> s = off();
                if (!s.remove(id)) s.add(id);
                App.get().prefs().edit().putStringSet("vers_off", s).apply();
                draw();
            }));
        }
        Ui.add(l, pick, 8);
        for (Object o : all) {
            Map<String, Object> v = Json.obj(o);
            String id = Json.str(v.get("id"), ""), lang = Json.str(v.get("lang"), book.lang), name = Json.str(v.get("name"), id);
            if (off.contains(id)) continue;
            LinearLayout h = Kit.sectionHead(a, name, id.equals(cur) || !Json.bool(v.get("can"), false) ? null : "Read here", q -> go(id, name, (int) Json.num(x.get("a"), 0)));
            Kit.add(l, h);
            String under = Json.str(v.get("note"), ""), who = Json.str(v.get("who"), "");
            if (!under.isEmpty() || !who.isEmpty()) l.addView(Ui.hint(a, under + (under.isEmpty() || who.isEmpty() ? "" : " · ") + who));
            List<Object> verses = Json.arr(vs.get(id));
            if (verses.isEmpty()) { l.addView(Ui.hint(a, no.get(id) != null ? Json.str(no.get(id), "") : "This version leaves this passage out.")); continue; }
            TextView body = Ui.text(a, "", 18, Ui.TEXT);
            body.setTypeface(Typeface.SERIF);
            body.setLineSpacing(0, 1.25f);
            body.setMovementMethod(LinkMovementMethod.getInstance());
            body.setHighlightColor(0);
            Ui.add(l, body, 4);
            body.setText(text(verses, null, lang));
            App.get().bg(() -> { CharSequence s = text(verses, new Colourer(lang), lang); App.get().post(() -> { if (d.isShowing()) body.setText(s); }); });      // the words can be tapped once they are looked up
        }
    }

    private CharSequence text(List<Object> verses, Colourer col, String lang) {
        SpannableStringBuilder b = new SpannableStringBuilder();
        for (Object o : verses) {
            List<Object> v = Json.arr(o);
            String n = Json.str(v.get(0), ""), s = Json.str(v.get(1), "");
            int from = b.length();
            b.append(n.substring(n.lastIndexOf(':') + 1)).append("\u00A0");
            b.setSpan(new SuperscriptSpan(), from, b.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            b.setSpan(new RelativeSizeSpan(0.6f), from, b.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            b.setSpan(new ForegroundColorSpan(Ui.DIM), from, b.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            b.append(col == null ? s : col.spans(s, (w, p, q, whole) -> {
                Cards.Request r = new Cards.Request();
                r.lang = lang; r.kind = "text"; r.sentence = Colourer.sentenceAt(whole, p); r.title = book.title;
                WordSheet.show(a, lang, w, r, null);
            })).append(" ");
        }
        return b;
    }

    // ---------------------------------------------------------------- the same place in that version
    private void go(String id, String name, int unit) {
        Ui.toast(a, "Looking for the place in " + name + "…");
        Dialog panel = d;
        String lang = App.get().lang();
        Jobs.add(a, new Jobs.Job("version:" + key + id, name, Jobs.WAIT, j -> {
            String q = "/api/pocket/versions/where?key=" + key + "&a=" + unit + "&v=" + PcLink.enc(id);
            Map<String, Object> w = pc().get(q, 120000);
            String get = Json.str(w.get("get"), "");
            if (!get.isEmpty()) {                                                     // not in the Reader yet: the PC gets it first
                Map<String, Object> b = new LinkedHashMap<>();
                b.put("id", get);
                Map<String, Object> r = pc().post("/api/pocket/reader", b, 30000);
                for (int i = 0; i < 900 && !"done".equals(r.get("state")); i++) {
                    if (j.cancelled) throw new IOException("stopped");
                    if ("error".equals(r.get("state"))) throw new IOException(Json.str(r.get("error"), "The PC could not get it"));
                    j.at("The PC gets it ready", 0);
                    try { Thread.sleep(2000); } catch (InterruptedException e) { throw new IOException("stopped"); }
                    r = pc().get("/api/pocket/reader?id=" + PcLink.enc(get), 20000);
                }
                w = pc().get(q, 120000);
            }
            String to = Json.str(w.get("key"), ""), have = OwnBooks.here(to);
            if (to.isEmpty()) throw new IOException("The PC is still getting “" + name + "” ready. Try again in a moment.");
            String there = have != null ? have : PcWork.book(j, to, lang).id;
            int ch = (int) Json.num(w.get("c"), 0), p = (int) Json.num(w.get("p"), 0);
            App.get().post(() -> {
                if (a.isFinishing() || !panel.isShowing()) { Ui.toast(App.get(), "“" + name + "” is on the phone now"); return; }
                panel.dismiss();
                a.startActivity(new Intent(a, Reader.class).putExtra("id", there).putExtra("chapter", ch).putExtra("para", p));
            });
        }));
    }

    private static PcLink pc() throws IOException {
        PcLink pc = App.get().pc();
        if (pc == null) throw new IOException("the PC is not linked any more");
        return pc;
    }
}
