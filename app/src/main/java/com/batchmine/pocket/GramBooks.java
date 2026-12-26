package com.batchmine.pocket;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.batchmine.pocket.core.Json;
import com.batchmine.pocket.core.PcLink;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * Your grammar books of the PC on the phone (25 Dec 2026): from a grammar point to the page that treats it (Helbig/Buscha, Serianni, or a PDF of your
 * own), the page itself with zoom, the contents, a search in the text. The PC draws the pages; those you have seen stay on the phone (150 of them).
 */
final class GramBooks {
    private GramBooks() { }

    static final int KEPT = 150, WIDE = 1600;

    private static String at(String lang) { return "refbooks_" + lang; }
    private static String of(String lang, String id) { return "refp_" + lang + "_" + id; }

    static File file(String key, int p) { return new File(App.get().dir("refpages"), key.replaceAll("[^\\w-]", "_") + "_" + p + ".png"); }

    /** The picture of page P onto the phone, one at a time (the next page is fetched ahead, and you may turn to it meanwhile). */
    private static synchronized void fetch(PcLink pc, String key, int p) throws IOException {
        File f = file(key, p);
        if (!f.isFile() || f.length() == 0) pc.download("/api/refbooks/page.png?key=" + PcLink.enc(key) + "&p=" + p + "&w=" + WIDE, f, null);
    }

    /** Under a grammar point: the pages of your books about it. Nothing where there is none. */
    static View point(Activity a, String lang, String id) {
        LinearLayout l = Ui.col(a);
        Runnable draw = () -> {
            l.removeAllViews();
            List<Object> refs = Json.arr(PcMore.raw(of(lang, id)).get("refs"));
            if (refs.isEmpty()) return;
            Grammar.head(a, l, "In your grammar books");
            for (Object o : refs) {
                Map<String, Object> x = Json.obj(o);
                if (Json.bool(x.get("missing"), false) && !file(Json.str(x.get("key"), ""), (int) Json.num(x.get("p"), 1)).isFile()) continue;
                String from = Json.str(x.get("printed"), ""), to = Json.str(x.get("printed_to"), ""), n = Json.str(x.get("n"), "");
                String book = Json.str(x.get("short"), "Book");
                Ui.add(l, Ui.item(a, book + ", " + (to.isEmpty() || to.equals(from) ? "page " + from : "pages " + from + "–" + to), (n.isEmpty() ? "" : n + "  ") + Json.str(x.get("t"), ""),
                        v -> new Page(a, Json.str(x.get("key"), ""), book, 0).go((int) Json.num(x.get("p"), 1), "")), 6);
            }
        };
        draw.run();
        PcMore.refresh(of(lang, id), "/api/refbooks/point?lang=" + PcLink.enc(lang) + "&id=" + PcLink.enc(id), 6 * 3600000L, () -> { if (!Ui.gone(a)) draw.run(); });
        return l;
    }

    /** Grammar → Your grammar books: the books of the language, the page you were on, a search in all of them. */
    static void books(Activity a, String lang) {
        LinearLayout l = Ui.col(a), found = Ui.col(a), list = Ui.col(a);
        l.setPadding(Ui.dp(a, 14), 0, Ui.dp(a, 14), Ui.dp(a, 18));
        Runnable draw = () -> {
            list.removeAllViews();
            Map<String, Object> m = PcMore.raw(at(lang));
            List<Object> bs = Json.arr(m.get("books"));
            for (Object o : bs) {
                Map<String, Object> b = Json.obj(o);
                String key = Json.str(b.get("key"), ""), name = Json.str(b.get("short"), Json.str(b.get("title"), ""));
                int pages = (int) Json.num(b.get("pages"), 0), last = App.get().prefs().getInt("refat_" + key, 0);
                String gone = Json.bool(b.get("missing"), false) ? "The PC does not find its file any more" : "";
                View pic = Ui.icon(a, R.drawable.ic_nav_book, 26, Ui.ACCENT);
                pic.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(a, 40), Ui.dp(a, 40)));
                Ui.add(list, Guide.spot(Kit.pictureRow(a, pic, Json.str(b.get("title"), name), !gone.isEmpty() ? gone : last > 0 ? "Go on at page " + App.get().prefs().getString("refpr_" + key, String.valueOf(last)) : pages + " pages", null,
                        v -> { Page p = new Page(a, key, name, pages); if (last > 0) p.go(last, ""); else p.contents(); }, null), "book"), 6);
            }
            if (bs.isEmpty()) list.addView(Ui.hint(a, PcMore.empty(at(lang), "Asking the PC for your grammar books…", "The PC has no grammar book for this language yet. Add a PDF there: Words → Grammar → Books.")));
        };
        Runnable[] later = new Runnable[1];
        Dialog[] d = new Dialog[1];
        Ui.add(l, Kit.search(a, "", "Search in the books", q -> {
            App.get().ui.removeCallbacks(later[0]);
            list.setVisibility(q.trim().length() < 2 ? View.VISIBLE : View.GONE);
            if (q.trim().length() < 2) { found.removeAllViews(); return; }
            App.get().ui.postDelayed(later[0] = () -> search(a, found, "lang=" + PcLink.enc(lang), q.trim(), d[0], null), 600);
        }), 10);
        l.addView(found);
        l.addView(list);
        draw.run();
        d[0] = Ui.sheet(a, "Your grammar books", Ui.scroll(a, l), true);
        PcMore.refresh(at(lang), "/api/refbooks?lang=" + PcLink.enc(lang), 60000, () -> { if (d[0].isShowing()) draw.run(); });
    }

    /** What the search found, best first. ON: the page that is open (the search inside one book), else a new one opens. */
    private static void search(Activity a, LinearLayout l, String where, String q, Dialog d, Page on) {
        PcLink pc = App.get().pc();
        l.removeAllViews();
        l.setTag(q);
        l.addView(Ui.hint(a, pc == null ? "Link the PC first (Settings → The PC)." : "Searching…"));
        if (pc == null) return;
        App.get().bg(() -> {
            Map<String, Object> r = Collections.emptyMap();
            String err = "";
            try { r = pc.get("/api/refbooks/search?" + where + "&q=" + PcLink.enc(q), 60000); }
            catch (IOException e) { err = MainActivity.explain(e); }
            Map<String, Object> m = r;
            String why = err;
            App.get().post(() -> {
                if (Ui.gone(a) || !d.isShowing() || !q.equals(l.getTag())) return;
                l.removeAllViews();
                List<Object> hits = Json.arr(m.get("hits")), busy = Json.arr(m.get("busy"));
                if (!why.isEmpty()) l.addView(Ui.hint(a, why));
                else if (hits.isEmpty()) l.addView(Ui.hint(a, "No page has “" + q + "”."));
                if (!busy.isEmpty()) l.addView(Ui.hint(a, "The PC is still reading " + Json.str(busy.get(0), "a book") + ", there may be more later."));
                for (Object o : hits) {
                    Map<String, Object> x = Json.obj(o);
                    String book = Json.str(x.get("short"), "Book"), sec = Json.str(x.get("sec"), "");
                    int p = (int) Json.num(x.get("p"), 1);
                    String snip = Json.str(x.get("snip"), "");
                    LinearLayout it = Ui.item(a, (on == null ? book + ", page " : "Page ") + Json.str(x.get("printed"), "") + (sec.isEmpty() ? "" : " · " + sec), snip.isEmpty() ? " " : snip, v -> {
                        if (on == null) new Page(a, Json.str(x.get("key"), ""), book, 0).go(p, q);
                        else { Ui.dismiss(d); on.go(p, q); }
                    });
                    ((TextView) it.getChildAt(1)).setText(lit(snip));
                    Ui.add(l, it, 6);
                }
            });
        });
    }

    /** The words that were found between [[ and ]], shown in the accent colour. */
    static CharSequence lit(String s) {
        android.text.SpannableStringBuilder b = new android.text.SpannableStringBuilder();
        for (int i = 0; i < s.length(); ) {
            int x = s.indexOf("[[", i), y = x < 0 ? -1 : s.indexOf("]]", x);
            if (y < 0) { b.append(s.substring(i)); break; }
            b.append(s, i, x);
            int at = b.length();
            b.append(s, x + 2, y);
            b.setSpan(new android.text.style.ForegroundColorSpan(Ui.ACCENT), at, b.length(), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            i = y + 2;
        }
        return b;
    }

    /** Throws away the pages that were not looked at for the longest time. */
    static void tidy() {
        File[] fs = App.get().dir("refpages").listFiles();
        if (fs == null || fs.length <= KEPT) return;
        Arrays.sort(fs, (x, y) -> Long.compare(x.lastModified(), y.lastModified()));
        for (int i = 0; i < fs.length - KEPT; i++) //noinspection ResultOfMethodCallIgnored
            fs[i].delete();
    }

    /** One page of a book: the picture, its section, the page before and after, the contents, a search in this book. */
    static final class Page {
        final Activity a;
        final String key, name;
        int pages, p;
        private Dialog d;
        Zoom pic;
        TextView where, says, wait;
        private LinearLayout pts;

        Page(Activity a, String key, String name, int pages) { this.a = a; this.key = key; this.name = name; this.pages = pages; }

        private void open() {
            if (d != null && d.isShowing()) return;
            LinearLayout l = Ui.col(a);
            says = Ui.text(a, "", 14, Ui.DIM);
            says.setPadding(Ui.dp(a, 20), 0, Ui.dp(a, 20), Ui.dp(a, 8));
            l.addView(says);
            FrameLayout f = new FrameLayout(a);
            pic = new Zoom(a, !Ui.LIGHT);
            pic.turn = k -> go(p + k, "");
            f.addView(pic, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            wait = Ui.text(a, "", 15, Ui.DIM);
            wait.setGravity(Gravity.CENTER);
            wait.setPadding(Ui.dp(a, 30), 0, Ui.dp(a, 30), 0);
            f.addView(wait, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            l.addView(f, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
            pts = Ui.row(a);
            android.widget.HorizontalScrollView hs = new android.widget.HorizontalScrollView(a);
            hs.setHorizontalScrollBarEnabled(false);
            hs.setPadding(Ui.dp(a, 12), Ui.dp(a, 6), Ui.dp(a, 12), 0);
            hs.addView(pts);
            l.addView(hs);
            LinearLayout r = Ui.row(a);
            r.setGravity(Gravity.CENTER_VERTICAL);
            r.setPadding(Ui.dp(a, 8), Ui.dp(a, 6), Ui.dp(a, 8), Ui.dp(a, 10));
            r.addView(Kit.iconButton(a, R.drawable.ic_q_list, "Contents", false, v -> contents()));
            r.addView(new View(a), new LinearLayout.LayoutParams(0, 1, 1f));
            r.addView(Kit.iconButton(a, R.drawable.ic_pl_chev_l, "Page before", false, v -> go(p - 1, "")));
            where = Ui.text(a, "", 15, Ui.TEXT);
            where.setGravity(Gravity.CENTER);
            where.setMinHeight(Ui.dp(a, 48));
            where.setMinWidth(Ui.dp(a, 96));
            where.setOnClickListener(v -> jump());
            r.addView(where);
            r.addView(Kit.iconButton(a, R.drawable.ic_pl_chev_r, "Next page", false, v -> go(p + 1, "")));
            r.addView(new View(a), new LinearLayout.LayoutParams(0, 1, 1f));
            r.addView(Kit.iconButton(a, R.drawable.ic_mn_search, "Search in this book", false, v -> find()));
            l.addView(r);
            d = Ui.sheet(a, name, l, true);
            Guide.on(d, "grambook");
        }

        /** Shows page TO of the PDF, with the words FOUND marked. */
        void go(int to, String found) {
            if (to < 1 || pages > 0 && to > pages) return;
            open();
            p = to;
            where.setText("Page …");
            where.setContentDescription("Go to a page");
            says.setText("");
            pts.removeAllViews();
            pic.show(null, Collections.emptyList());
            wait.setText("");
            int want = p;
            wait.postDelayed(() -> { if (p == want && wait.getText().length() == 0 && !drawn) wait.setText("The PC draws the page…"); }, 500);
            drawn = false;
            App app = App.get();
            PcLink pc = app.pc();
            String kept = "refi_" + key + "_" + want;
            facts(want, PcMore.raw(kept));
            app.bg(() -> {
                File f = file(key, want);
                String err = "";
                if (!f.isFile() || f.length() == 0) {
                    if (pc == null) err = "This page is not on the phone, and no PC is linked.";
                    else try { fetch(pc, key, want); tidy(); }
                    catch (IOException e) { err = MainActivity.explain(e); }
                } else //noinspection ResultOfMethodCallIgnored
                    f.setLastModified(System.currentTimeMillis());
                Bitmap b = err.isEmpty() ? BitmapFactory.decodeFile(f.getPath()) : null;
                if (err.isEmpty() && b == null) { err = "The page could not be read. Try again."; //noinspection ResultOfMethodCallIgnored
                    f.delete(); }
                String why = err;
                app.post(() -> {
                    if (p != want || Ui.gone(a)) return;
                    drawn = true;
                    wait.setText(why);
                    if (b != null) { pic.show(b, Collections.emptyList()); app.prefs().edit().putInt("refat_" + key, want).apply(); }
                });
                if (pc == null) return;
                int all = pages;
                try {
                    Map<String, Object> m = pc.get("/api/refbooks/page?key=" + PcLink.enc(key) + "&p=" + want + (found.isEmpty() ? "" : "&q=" + PcLink.enc(found)), 60000);
                    all = Math.max(all, (int) Json.num(m.get("pages"), 0));
                    app.post(() -> {
                        PcMore.keep(kept, m);
                        if (p != want || Ui.gone(a)) return;
                        facts(want, m);
                        List<float[]> ms = new ArrayList<>();
                        for (Object o : Json.arr(m.get("rects"))) {
                            List<Object> r = Json.arr(o);
                            if (r.size() < 4) continue;
                            float x = (float) Json.num(r.get(0), 0), y = (float) Json.num(r.get(1), 0);
                            ms.add(new float[]{x, y, x + (float) Json.num(r.get(2), 0), y + (float) Json.num(r.get(3), 0)});
                        }
                        if (b != null && !ms.isEmpty()) pic.show(b, ms);
                    });
                } catch (IOException ignored) { }                                 // the page is there, what is on it is not known
                if (p == want && want < all) try { fetch(pc, key, want + 1); } catch (IOException ignored) { }
            });
        }

        private boolean drawn;

        private void facts(int want, Map<String, Object> m) {
            if (m.isEmpty()) { where.setText("Page …"); return; }
            pages = Math.max(pages, (int) Json.num(m.get("pages"), 0));
            String printed = Json.str(m.get("printed"), String.valueOf(want));
            where.setText("Page " + printed);
            App.get().prefs().edit().putString("refpr_" + key, printed).apply();
            Map<String, Object> s = Json.obj(m.get("sec"));
            String t = (Json.str(s.get("n"), "") + "  " + Json.str(s.get("t"), "")).trim();
            says.setText(t);
            pts.removeAllViews();
            for (Object o : Json.arr(m.get("points"))) {
                Map<String, Object> x = Json.obj(o);
                Grammar.Point g = null;
                for (Grammar.Point y : Grammar.points(App.get().lang())) if (y.id.equals(Json.str(x.get("id"), ""))) g = y;
                if (g == null) continue;
                Grammar.Point to = g;
                TextView c = Kit.chip(a, g.name, false, v -> Grammar.detail(a, App.get().lang(), to, null));
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                lp.rightMargin = Ui.dp(a, 8);
                pts.addView(c, lp);
            }
        }

        /** The contents of the book, the chapters first; a chapter opens to its sections. */
        void contents() {
            LinearLayout l = Ui.col(a);
            l.setPadding(Ui.dp(a, 14), 0, Ui.dp(a, 14), Ui.dp(a, 18));
            LinearLayout list = Ui.col(a);
            Dialog[] s = new Dialog[1];
            String[] text = {""};
            Runnable draw = () -> {
                list.removeAllViews();
                List<Object> toc = Json.arr(PcMore.raw("reftoc_" + key).get("toc"));
                if (toc.isEmpty()) { list.addView(Ui.hint(a, PcMore.empty("reftoc_" + key, "Asking the PC for the contents…", "This book has no contents. Tap the page number to go to a page."))); return; }
                int n = 0;
                double top = 99;
                for (Object o : toc) top = Math.min(top, Json.num(Json.obj(o).get("d"), 0));
                for (Object o : toc) {
                    Map<String, Object> x = Json.obj(o);
                    int deep = (int) (Json.num(x.get("d"), 0) - top);
                    String line = (Json.str(x.get("n"), "") + "  " + Json.str(x.get("t"), "")).trim();
                    if (text[0].isEmpty() ? deep > 1 : !com.batchmine.pocket.core.Plain.of(line).contains(com.batchmine.pocket.core.Plain.of(text[0]))) continue;
                    if (++n > 400) break;
                    int to = (int) Json.num(x.get("p"), 1);
                    LinearLayout r = Ui.row(a);
                    r.setGravity(Gravity.CENTER_VERTICAL);
                    r.setMinimumHeight(Ui.dp(a, 48));
                    r.setPadding(Ui.dp(a, 6 + (text[0].isEmpty() ? 14 * deep : 0)), Ui.dp(a, 4), Ui.dp(a, 6), Ui.dp(a, 4));
                    r.setBackground(Ui.press(0, 0, Ui.dp(a, 12)));
                    TextView t = Ui.text(a, line, deep == 0 ? 16 : 15, Ui.TEXT);
                    if (deep == 0) t.setTypeface(Ui.medium());
                    r.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                    r.addView(Ui.text(a, "  " + Json.str(x.get("printed"), String.valueOf(to)), 14, Ui.DIM));
                    r.setOnClickListener(v -> { Ui.dismiss(s[0]); go(to, ""); });
                    list.addView(r);
                }
                if (n == 0) list.addView(Ui.hint(a, "No section is called that. The glass under the page searches the text."));
            };
            Ui.add(l, Kit.search(a, "", "Find a section", t -> { text[0] = t.trim(); draw.run(); }), 10);
            l.addView(list);
            draw.run();
            s[0] = Ui.sheet(a, name + ": contents", Ui.scroll(a, l), true);
            PcMore.refresh("reftoc_" + key, "/api/refbooks/toc?key=" + PcLink.enc(key), 24 * 3600000L, () -> { if (s[0].isShowing()) draw.run(); });
        }

        private void find() {
            LinearLayout l = Ui.col(a), found = Ui.col(a);
            l.setPadding(Ui.dp(a, 14), 0, Ui.dp(a, 14), Ui.dp(a, 18));
            Dialog[] s = new Dialog[1];
            Runnable[] later = new Runnable[1];
            Ui.add(l, Kit.search(a, "", "A word or a form", t -> {
                App.get().ui.removeCallbacks(later[0]);
                if (t.trim().length() < 2) { found.removeAllViews(); return; }
                App.get().ui.postDelayed(later[0] = () -> search(a, found, "key=" + PcLink.enc(key), t.trim(), s[0], this), 600);
            }), 10);
            l.addView(found);
            s[0] = Ui.sheet(a, "Search in " + name, Ui.scroll(a, l), true);
        }

        /** "151", "§ 1.7.4", "S. 151": the PC knows how the book counts. */
        private void jump() {
            android.widget.EditText e = Ui.input(a, "", "Page or section, such as 151 or 1.7.4");
            FrameLayout f = new FrameLayout(a);
            f.setPadding(Ui.dp(a, 20), Ui.dp(a, 8), Ui.dp(a, 20), 0);
            f.addView(e);
            Ui.dialog(a).setTitle("Go to").setView(f).setNegativeButton("Cancel", null).setPositiveButton("Go", (x, w) -> {
                String t = e.getText().toString().trim();
                PcLink pc = App.get().pc();
                if (t.isEmpty()) return;
                if (pc == null) { Ui.toast(a, "This needs the PC."); return; }
                App.get().bg(() -> {
                    try {
                        int to = (int) Json.num(pc.get("/api/refbooks/goto?key=" + PcLink.enc(key) + "&q=" + PcLink.enc(t.matches("\\d+") ? "S. " + t : t), 60000).get("p"), 0);
                        App.get().post(() -> { if (!Ui.gone(a) && to > 0) go(to, ""); });
                    } catch (IOException err) {
                        String why = MainActivity.explain(err);
                        App.get().post(() -> { if (!Ui.gone(a)) Ui.toast(a, why); });
                    }
                });
            }).show();
        }
    }
}
