package com.batchmine.pocket;

import android.app.Dialog;
import android.content.SharedPreferences;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.batchmine.pocket.core.Book;
import com.batchmine.pocket.core.BookSort;
import com.batchmine.pocket.core.Json;
import com.batchmine.pocket.core.Meta;
import com.batchmine.pocket.core.Rating;
import com.batchmine.pocket.core.WordCount;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** The Read library (24 Dec 2026): the books of the phone and of the PC together, as covers, shelves or a list, with the PC library's search, orders, groups
 *  and filters; and the page of one book. The orders themselves are in core/BookSort. */
final class ReadLib {
    private ReadLib() { }

    /** A book of the library: BK is its file on the phone, DOC what the PC says of it (one of them may be missing). */
    static final class B extends BookSort.Row {
        MainActivity.BookInfo bk;
        Map<String, Object> doc = new LinkedHashMap<>();
        List<B> pile;                                           // a stack of books with the same title: these; it takes the place of the first
        boolean plain;                                          // AUTHOR is another line than who wrote it: not for the cover
        String key() { return OwnBooks.key(id); }
    }

    private static final int PAGE = 60;
    private static final String[][] KINDS = {{"", "All"}, {"book", "Books"}, {"graded", "Graded readers"}, {"web", "Web pages"}, {"photo", "Photos of pages"}, {"game", "Game text"},
            {"article", "Articles"}, {"manga", "Manga"}, {"audio", "With audiobook"}};

    private static String find = "", tag = "", level = "", shelf = "", kind = "";
    private static int list, band = -1, where, shown = PAGE;                    // where: 0 both, 1 on the phone, 2 only on the PC
    private static final Set<String> open = new HashSet<>();                    // groups shown as a grid

    private static SharedPreferences sp() { return App.get().prefs(); }
    private static String sort() { return sp().getString("lib_sort", "recent"); }
    private static String group() { return sp().getString("lib_group", "none"); }
    private static int view() { return sp().getInt("lib_view", 0); }              // 0 covers, 1 shelves, 2 list
    private static int across(MainActivity a) { int n = sp().getInt("lib_cols", 3), w = a.getResources().getConfiguration().screenWidthDp; return w >= 600 ? Math.max(n, Math.round(n * w / 480f)) : n; }

    private static String nameOf(String[][] of, String key) { for (String[] x : of) if (x[0].equals(key)) return x[1]; return of[0][1]; }

    /** Back to the plain library (after another language was chosen, or by "Show everything"). */
    static void reset() { find = tag = level = shelf = kind = ""; list = 0; band = -1; where = 0; shown = PAGE; }

    // ---------------------------------------------------------------- the books
    /** Everything there is to read in LANG: the books of the phone, then those only the PC has. */
    static List<B> books(MainActivity a, String lang) {
        SharedPreferences p = sp();
        Map<String, Map<String, Object>> det = Details.all();
        Map<String, Map<String, Object>> docs = new LinkedHashMap<>();
        boolean pc = App.get().pc() != null;
        if (pc) for (Object o : PcBooks.docs(lang)) { Map<String, Object> d = Json.obj(o); docs.put(Json.str(d.get("key"), ""), d); }
        Map<String, Object> raw = pc ? PcBooks.raw(lang) : new LinkedHashMap<>(), series = Json.obj(raw.get("series"));
        com.batchmine.pocket.core.Shelves shelves = OwnShelves.view(lang);
        List<B> out = new ArrayList<>();
        for (MainActivity.BookInfo bk : MainActivity.bookList(lang)) {
            B b = new B();
            b.bk = bk; b.id = bk.id; b.title = bk.title; b.chapters = bk.chapters; b.chars = bk.chars;
            b.known = lang.equals("hr") ? -1 : Math.max(-1, NextUp.pct(bk.id));
            b.read = p.getFloat("rf_" + bk.id, 0);
            long t = p.getLong("rt_" + bk.id, 0);
            b.last = t < 100000000000L ? t * 1000 : t;                            // (some old ones are in seconds)
            b.added = bk.file.lastModified();
            b.put = a.shelfOf(bk.id);
            Map<String, Object> d = docs.remove(b.key());
            if (d != null) b.doc = d;
            if (b.known < 0 && Json.obj(b.doc.get("rate")).get("pct") != null) b.known = (int) Math.floor(Json.num(Json.obj(b.doc.get("rate")).get("pct"), -1));      // not counted here yet: the PC's count
            Map<String, Object> m = det.get(Details.bookKey(bk.id));
            meta(b, m == null || m.isEmpty() ? Json.obj(b.doc.get("meta")) : m);
            fromPc(b, series);
            b.shelves.addAll(shelves.of.getOrDefault(b.id, new ArrayList<>()));
            out.add(b);
        }
        for (Map<String, Object> d : docs.values()) {
            B b = new B();
            b.here = false; b.doc = d; b.id = "pc" + Json.str(d.get("key"), ""); b.title = Json.str(d.get("title"), "?");
            Map<String, Object> rate = Json.obj(d.get("rate"));
            if (rate.get("pct") != null) b.known = (int) Math.floor(Json.num(rate.get("pct"), -1));
            b.chars = Math.round(Json.num(rate.get("words"), 0) * 6);
            double screen = Json.num(d.get("screen"), 0), total = Json.num(d.get("total"), 0);
            if (screen > 0) { b.read = total > 0 ? (float) Math.min(1, (screen + 1) / total) : 0.01f; b.last = Math.max(1, (long) Json.num(d.get("last"), 0)); }
            b.added = (long) (Json.num(d.get("built"), 0) * 1000);
            b.put = MainActivity.shelfNo(Json.str(d.get("shelf"), ""));
            Map<String, Object> mine = det.get(Details.bookKey(b.id));
            meta(b, mine == null || mine.isEmpty() ? Json.obj(d.get("meta")) : mine);
            String own = p.getString("btitle_" + b.id, "");
            if (!own.isEmpty()) b.title = own;
            fromPc(b, series);
            b.shelves.addAll(shelves.of.getOrDefault(b.id, new ArrayList<>()));
            out.add(b);
        }
        return out;
    }

    private static void meta(B b, Map<String, Object> m) {
        b.author = Json.str(m.get("creator"), "");
        b.level = Json.str(m.get("level"), "");
        b.tags = Meta.list(m, "tags");
        b.stars = (int) Json.num(m.get("rating"), 0);
        b.year = BookSort.year(Json.str(m.get("aired"), ""));
        b.series = Json.str(m.get("series"), "");
    }

    private static void fromPc(B b, Map<String, Object> series) {
        if (b.doc.isEmpty()) return;
        b.audio = Json.bool(b.doc.get("audio"), false);
        b.kind = Json.bool(b.doc.get("manga"), false) ? "manga" : Json.str(b.doc.get("kind"), "book");
        String sr = Json.str(Json.obj(series.get(b.key())).get("name"), "");
        if (!sr.isEmpty()) b.series = sr;
    }

    private static boolean kindIs(B b, String k) { return k.isEmpty() || (k.equals("audio") ? b.audio : b.kind.equals(k)); }

    /** Passes the filters (not the list: its counts are shown with the filters on). The feed articles and comics of the PC only show when asked for. */
    private static boolean passes(B b) {
        if (!b.here && kind.isEmpty() && (b.kind.equals("article") || b.kind.equals("manga"))) return false;
        return kindIs(b, kind) && (where == 0 || (where == 1) == b.here) && (band < 0 || BookSort.band(b.known) == band) && (level.isEmpty() || b.level.equals(level))
                && (tag.isEmpty() || b.tags.contains(tag)) && (shelf.isEmpty() || b.shelves.contains(shelf)) && (find.trim().isEmpty() || BookSort.matches(b, find));
    }

    private static int filters() { return (tag.isEmpty() ? 0 : 1) + (level.isEmpty() ? 0 : 1) + (shelf.isEmpty() ? 0 : 1) + (kind.isEmpty() ? 0 : 1) + (band < 0 ? 0 : 1) + (where == 0 ? 0 : 1); }

    // ---------------------------------------------------------------- the page
    static View page(MainActivity a) {
        App app = App.get();
        String lang = app.lang();
        PcBooks.refresh(lang, false, a::changedLater);
        List<B> all = books(a, lang);
        LinearLayout l = Ui.col(a);
        l.setPadding(Ui.dp(a, 16), 0, Ui.dp(a, 16), Ui.dp(a, 24));
        going(a, l, all);
        List<View> tools = new ArrayList<>();
        int fresh = News.ready(lang);
        if (app.pc() != null) tools.add(Kit.tool(a, R.drawable.ic_q_school, "Readers & classics", "books for your level, and the great works", null, v -> a.toReaders()));
        tools.add(Kit.tool(a, R.drawable.ic_q_news, "Articles", fresh > 0 ? fresh + " on the phone, ready to read" : "new ones from the sites you follow", fresh > 0 ? String.valueOf(fresh) : null, v -> News.open(a)));
        tools.add(Kit.tool(a, R.drawable.ic_q_quote, "Highlights", "from all your books", null, v -> PcLists.highlights(a)));
        tools.add(Kit.tool(a, R.drawable.ic_q_add, "Add a book", "a file, a folder, or photos of pages", null, v -> add(a)));
        Kit.add(l, Kit.tools(a, tools.size(), tools));

        Ui.add(l, Kit.sectionHead(a, "Your books", null, null), 8);
        if (all.isEmpty()) {
            empty(a, l);
            return Ui.scroll(a, l);
        }
        LinearLayout res = Ui.col(a);
        LinearLayout lists = Ui.col(a);
        Runnable draw = () -> { fillLists(a, lists, all); fill(a, res, all); };
        Ui.add(l, Kit.search(a, find, "Title, author or tag", s -> { find = s; shown = PAGE; draw.run(); }), 10);
        Ui.add(l, lists, 10);
        LinearLayout bar = Ui.row(a);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        String by = nameOf(BookSort.SORTS, sort());
        bar.addView(Kit.iconChip(a, R.drawable.ic_q_sort, by, "Sorted by: " + by, false, v -> sortSheet(a)));
        int n = filters();
        View f = Kit.iconChip(a, R.drawable.ic_q_filter, n == 0 ? "Filter" : "Filter · " + n, n == 0 ? "Filter" : n + " filters on", n > 0, v -> filterSheet(a, all));
        LinearLayout.LayoutParams fp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        fp.leftMargin = Ui.dp(a, 8);
        bar.addView(f, fp);
        bar.addView(new View(a), new LinearLayout.LayoutParams(0, 1, 1f));
        bar.addView(Kit.views(a, new int[]{R.drawable.ic_q_covers, R.drawable.ic_q_shelf, R.drawable.ic_q_list}, new String[]{"Covers", "Shelves", "List"}, view(), i -> {
            SharedPreferences.Editor e = sp().edit().putInt("lib_view", i);
            if (i == 1 && group().equals("none")) e.putString("lib_group", OwnShelves.view(lang).of.isEmpty() ? "status" : "shelves");       // shelves need something to be put on
            e.apply();
            a.changed();
        }));
        Ui.add(l, bar, 12);
        l.addView(res);
        draw.run();
        if (!lang.equals("hr")) {                                                         // (Croatian: no word list to judge by)
            List<MainActivity.BookInfo> count = new ArrayList<>();
            for (B b : all) if (b.bk != null && b.put != 2) count.add(b.bk);
            NextUp.countShown(a, count);
        }
        return Ui.scroll(a, l);
    }

    private static void empty(MainActivity a, LinearLayout l) {
        LinearLayout c = Kit.card(a, null);
        c.setPadding(Ui.dp(a, 20), Ui.dp(a, 24), Ui.dp(a, 20), Ui.dp(a, 20));
        TextView t = Ui.text(a, "No books in " + com.batchmine.pocket.core.Lang.name(App.get().lang()) + " yet", 17, Ui.TEXT);
        t.setTypeface(Ui.medium());
        c.addView(t);
        TextView s = Ui.text(a, App.get().pc() == null ? "Add a book file of the phone (EPUB, MOBI, AZW3, PDF, Word, text …), a folder of them, or photos of pages. With the PC linked, its library shows here too."
                : PcBooks.offline ? "The PC does not answer now. Its library shows here once it was reached; you can also add a file of the phone."
                : "The PC has none either. Add a book file of the phone (EPUB, MOBI, AZW3, PDF, Word, text …), or pick one for your level under Readers & classics.", 14, Ui.DIM);
        s.setPadding(0, Ui.dp(a, 6), 0, Ui.dp(a, 14));
        c.addView(s);
        c.addView(Ui.primary(a, "Add a book", v -> add(a)));
        l.addView(c);
    }

    /** The book you are in, large, and the others you have begun as a row of covers. */
    private static void going(MainActivity a, LinearLayout l, List<B> all) {
        List<B> on = new ArrayList<>();
        for (B b : all) if (b.put == 0 && b.begun() && (b.here || b.kind.equals("book") || b.kind.equals("graded"))) on.add(b);
        BookSort.sort(on.subList(0, on.size()), "recent");
        if (on.isEmpty()) return;
        B b = on.get(0);
        a.onTop(l, large(a, b), 385, 46);                     // (a word stands under it, not a card: more room)
        if (on.size() < 2) return;
        Ui.add(l, Kit.sectionHead(a, "Also reading", null, null), 8);
        LinearLayout row = Ui.row(a);
        row.setGravity(Gravity.TOP);
        for (B x : on.subList(1, Math.min(11, on.size()))) row.addView(cell(a, x, 92, true));
        Kit.add(l, side(a, row));
    }

    /** The book you are in, for the top of the page. */
    private static HomePage.On large(MainActivity a, B b) {
        HomePage.On o = new HomePage.On();
        String left = left(b);
        o.kicker = "Continue reading"; o.title = b.title;
        o.sub = (b.author.isEmpty() ? "" : b.author + "\n") + Math.round(b.read * 100) + "%" + (b.bk == null ? "" : " · chapter " + (Reader.position(b.id)[0] + 1) + " of " + b.chapters) + (left.isEmpty() ? "" : "\n" + left);
        o.part = b.read;
        o.play = () -> read(a, b);
        o.more = "About it"; o.open = () -> openPage(a, b);
        o.cover = () -> Covers.of(a, b.id, b.title, b.author, 120, 180);
        o.hue = Covers.book(b.id, b.title);
        return o;
    }

    /** A book of the phone as the library sees it. */
    static B of(MainActivity a, MainActivity.BookInfo bk) {
        for (B b : books(a, App.get().lang())) if (b.id.equals(bk.id)) return b;
        return null;
    }

    /** A text to read next: its cover, SUB under its title, how much of it is known at the corner (wDp 0: as wide as its place). */
    static View pick(MainActivity a, String id, String title, String sub, int known, int wDp, View.OnClickListener l) {
        B b = new B();
        b.id = id; b.title = title; b.author = sub; b.known = known; b.plain = true;
        View c = cell(a, b, wDp, wDp > 0);
        c.setOnClickListener(l);
        c.setOnLongClickListener(null);
        c.setLongClickable(false);
        return c;
    }

    /** The big card of the book to go on with, in the colour of its cover. Home shows the same one. */
    static View continueCard(MainActivity a, B b) {
        LinearLayout card = Ui.row(a);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPadding(Ui.dp(a, 14), Ui.dp(a, 14), Ui.dp(a, 16), Ui.dp(a, 14));
        Covers.Cover pic = Covers.of(a, b.id, b.title, b.author, 96, 144);
        pic.onTint(c -> card.setBackground(tinted(a, c)));
        Ui.lift(card, 5); Ui.lift(pic, 6);
        card.addView(pic);
        LinearLayout t = Ui.col(a);
        t.setPadding(Ui.dp(a, 16), 0, 0, 0);
        TextView lb = Ui.text(a, "Continue reading", 12, Ui.DIM);
        lb.setTypeface(Ui.medium());
        t.addView(lb);
        TextView h = Ui.text(a, b.title, 18, Ui.TEXT);
        h.setTypeface(Ui.bold());
        h.setMaxLines(2);
        h.setEllipsize(TextUtils.TruncateAt.END);
        h.setPadding(0, Ui.dp(a, 3), 0, 0);
        t.addView(h);
        if (!b.author.isEmpty()) { TextView w = line(a, b.author, 13); w.setPadding(0, Ui.dp(a, 1), 0, 0); t.addView(w); }
        View pr = Ui.progress(a, b.read);
        ((LinearLayout.LayoutParams) pr.getLayoutParams()).topMargin = Ui.dp(a, 10);
        t.addView(pr);
        String left = left(b);
        TextView s = line(a, Math.round(b.read * 100) + "%" + (b.bk == null ? "" : " · chapter " + (Reader.position(b.id)[0] + 1) + " of " + b.chapters), 12.5f);
        s.setPadding(0, Ui.dp(a, 6), 0, 0);
        t.addView(s);
        t.addView(line(a, Ui.ago(b.last) + (left.isEmpty() ? "" : " · " + left), 12.5f));
        android.widget.Button go = Ui.primary(a, b.here ? "Read on" : "Copy and read on", v -> read(a, b));
        LinearLayout.LayoutParams gp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        gp.topMargin = Ui.dp(a, 10);
        t.addView(go, gp);
        card.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        card.setOnClickListener(v -> openPage(a, b));
        pic.setOnClickListener(v -> read(a, b));
        return card;
    }

    /** The background of a card that takes a little of a cover's colour. */
    private static android.graphics.drawable.Drawable tinted(MainActivity a, int c) {
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.TL_BR,
                new int[]{Ui.mix(Ui.CARD, c, Ui.LIGHT ? 0.28f : 0.42f), Ui.mix(Ui.CARD, c, 0.06f)});
        g.setCornerRadius(Ui.dp(a, 18));
        return g;
    }

    /** How long the rest of a book takes, at your pace in it so far; "" when that is not known yet. */
    private static String left(B b) {
        int spent = Stopwatch.itemSeconds("b:" + b.id);
        return b.read > 0.03f && b.read < 0.99f && spent > 300 ? "about " + MainActivity.hm(Math.round(spent / b.read * (1 - b.read))) + " left" : "";
    }

    private static TextView line(MainActivity a, String s, float sp) {
        TextView t = Ui.text(a, s, sp, Ui.DIM);
        Ui.oneLine(t);
        t.setEllipsize(TextUtils.TruncateAt.END);
        return t;
    }

    static View side(MainActivity a, LinearLayout row) {
        HorizontalScrollView hs = new HorizontalScrollView(a);
        hs.setHorizontalScrollBarEnabled(false);
        hs.setClipToPadding(false);
        hs.addView(row);
        return hs;
    }

    // ---------------------------------------------------------------- lists, results
    /** All · Reading now · To read · Finished · Put away, with how many are in each (an empty one is left out). */
    private static void fillLists(MainActivity a, LinearLayout box, List<B> all) {
        int[] n = new int[BookSort.LISTS.length];
        for (B b : all) if (passes(b)) for (int i = 0; i < n.length; i++) if (BookSort.inList(b, i)) n[i]++;
        box.removeAllViews();
        box.addView(Kit.lists(a, BookSort.LISTS, n, list, i -> { list = i; shown = PAGE; a.changed(); }));
    }

    private static List<B> found(List<B> all) {
        List<B> out = new ArrayList<>();
        for (B b : all) if (passes(b) && BookSort.inList(b, list)) out.add(b);
        BookSort.sort(out, sort());
        return out;
    }

    private static void fill(MainActivity a, LinearLayout res, List<B> all) {
        res.removeAllViews();
        List<B> got = found(all);
        if (got.isEmpty()) {
            res.addView(Ui.hint(a, find.trim().isEmpty() ? "No book here with these filters." : "No book with “" + find.trim() + "” in its title, author or tags."));
            if (filters() > 0 || !find.isEmpty() || list > 0) res.addView(Ui.flat(a, "Show everything", v -> { reset(); a.changed(); }));
            return;
        }
        if (view() == 1) { shelves(a, res, got); return; }
        if (group().equals("none")) got = piles(got);
        List<B> some = got.subList(0, Math.min(shown, got.size()));
        if (group().equals("none")) books(a, res, some);
        else {
            int room = some.size();
            for (Map.Entry<String, List<BookSort.Row>> g : BookSort.group(new ArrayList<>(got), group(), shelfNames()).entrySet()) {
                if (room <= 0) break;
                List<B> in = cast(g.getValue());
                Ui.add(res, groupHead(a, g.getKey(), in.size(), null, null), 8);
                List<B> ps = piles(in);
                books(a, res, ps.subList(0, Math.min(room, ps.size())));
                room -= ps.size();
            }
        }
        if (got.size() > some.size()) res.addView(Ui.button(a, "Show " + Math.min(PAGE, got.size() - some.size()) + " more of " + got.size(), v -> { shown += PAGE; fill(a, res, all); }));
    }

    private static boolean stacked() { return sp().getBoolean("lib_pile", true) && find.trim().isEmpty(); }

    /** Books with the same title as one stack, at the place of the first of them. What you are reading stands for itself; a search shows every book. */
    private static List<B> piles(List<B> bs) {
        if (!stacked()) return bs;
        Map<String, List<B>> of = new LinkedHashMap<>();
        for (B b : bs) of.computeIfAbsent(b.begun() && b.put == 0 ? "=" + b.id : "t" + b.title.trim().toLowerCase(java.util.Locale.ROOT), k -> new ArrayList<>()).add(b);
        List<B> out = new ArrayList<>();
        for (List<B> same : of.values()) {
            if (same.size() == 1) { out.add(same.get(0)); continue; }
            B p = new B();
            p.id = same.get(0).id; p.title = same.get(0).title; p.pile = same;
            out.add(p);
        }
        return out;
    }

    /** The books of a stack, each with its author on it. */
    private static void openPile(MainActivity a, B p) {
        LinearLayout l = Ui.col(a);
        l.setPadding(Ui.dp(a, 18), 0, Ui.dp(a, 18), Ui.dp(a, 20));
        android.app.Dialog d = Ui.sheet(a, p.title, Ui.scroll(a, l), false);
        Ui.add(l, Ui.hint(a, p.pile.size() + " books with this title"), 10);
        List<View> cells = new ArrayList<>();
        for (B b : p.pile) {
            View c = cell(a, b, 0, false);
            c.setOnClickListener(v -> { d.dismiss(); openPage(a, b); });
            c.setOnLongClickListener(v -> { d.dismiss(); menu(a, b); return true; });
            cells.add(c);
        }
        l.addView(Kit.grid(a, cells, across(a), across(a) >= 4 ? 10 : 14));
    }

    /** As high as a cover: the first book in front, the edges of the next two behind it. */
    private static View pileCover(MainActivity a, B p, int wDp) {
        FrameLayout f = new FrameLayout(a) {
            @Override protected void onMeasure(int w, int h) { super.onMeasure(w, MeasureSpec.makeMeasureSpec(MeasureSpec.getSize(w) * 3 / 2, MeasureSpec.EXACTLY)); }
        };
        int step = Ui.dp(a, wDp > 0 && wDp < 60 ? 3 : 5), behind = Math.min(2, p.pile.size() - 1);
        for (int i = behind; i > 0; i--) {
            B b = p.pile.get(i);
            View e = new View(a);
            android.graphics.drawable.GradientDrawable g = Ui.round(Ui.mix(Covers.book(b.id, b.title), 0xFFFFFFFF, 0.10f), Ui.dp(a, 7));
            g.setStroke(Math.max(1, Ui.dp(a, 1)), 0x40000000);
            e.setBackground(g);
            FrameLayout.LayoutParams ep = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, step * 6);
            ep.setMargins(step * i, step * (behind - i), step * i, 0);
            f.addView(e, ep);
        }
        B b = p.pile.get(0);
        Covers.Cover pic = Covers.of(a, b.id, b.title, "", Math.max(10, wDp), 15);
        FrameLayout.LayoutParams fp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        fp.topMargin = step * behind;
        f.addView(pic, fp);
        f.setLayoutParams(new LinearLayout.LayoutParams(wDp > 0 ? Ui.dp(a, wDp) : ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return f;
    }

    private static View pileCell(MainActivity a, B p, int wDp, boolean inRow) {
        LinearLayout c = Ui.col(a);
        FrameLayout f = (FrameLayout) pileCover(a, p, wDp);
        TextView n = Ui.text(a, String.valueOf(p.pile.size()), 13, 0xFFFFFFFF);
        n.setTypeface(Ui.bold());
        n.setGravity(Gravity.CENTER);
        n.setMinWidth(Ui.dp(a, 26));
        n.setPadding(Ui.dp(a, 7), Ui.dp(a, 2), Ui.dp(a, 7), Ui.dp(a, 3));
        n.setBackground(Ui.round(0xD9101216, Ui.dp(a, 99)));
        f.addView(n, at(a, Gravity.BOTTOM | Gravity.END, p));
        c.addView(f);
        TextView t = Ui.text(a, p.title, 13, Ui.TEXT);
        t.setTypeface(Ui.medium());
        t.setMaxLines(2);
        t.setEllipsize(TextUtils.TruncateAt.END);
        t.setPadding(0, Ui.dp(a, 7), 0, 0);
        c.addView(t);
        c.addView(line(a, p.pile.size() + " books", 12));
        c.setContentDescription(p.title + ", " + p.pile.size() + " books");
        c.setBackground(Ui.press(0x00000000, 0, Ui.dp(a, 8)));
        c.setOnClickListener(v -> openPile(a, p));
        if (inRow) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Ui.dp(a, wDp), ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.rightMargin = Ui.dp(a, 12);
            c.setLayoutParams(lp);
        }
        return c;
    }

    private static View pileRow(MainActivity a, B p) {
        LinearLayout r = Ui.row(a);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(0, Ui.dp(a, 10), 0, Ui.dp(a, 10));
        r.setBackground(Ui.press(0x00000000, 0, Ui.dp(a, 10)));
        r.addView(pileCover(a, p, 52));
        LinearLayout t = Ui.col(a);
        t.setPadding(Ui.dp(a, 14), 0, 0, 0);
        TextView h = Ui.text(a, p.title, 15, Ui.TEXT);
        h.setTypeface(Ui.medium());
        t.addView(h);
        Set<String> who = new LinkedHashSet<>();
        for (B b : p.pile) if (!b.author.isEmpty()) who.add(b.author);
        t.addView(line(a, p.pile.size() + " books" + (who.isEmpty() ? "" : " · " + TextUtils.join(", ", who)), 13));
        r.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        r.setContentDescription(p.title + ", " + p.pile.size() + " books");
        r.setOnClickListener(v -> openPile(a, p));
        return r;
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static List<B> cast(List<BookSort.Row> r) { return (List) r; }

    private static List<String> shelfNames() { return OwnShelves.view(App.get().lang()).names; }

    private static View groupHead(MainActivity a, String name, int n, String act, View.OnClickListener l) {
        LinearLayout h = Kit.sectionHead(a, name, act, l);
        android.text.SpannableStringBuilder s = new android.text.SpannableStringBuilder(name + "  " + n);
        s.setSpan(new android.text.style.ForegroundColorSpan(Ui.DIM), name.length(), s.length(), 0);
        ((TextView) h.getChildAt(0)).setText(s);
        return h;
    }

    /** Covers or rows, whichever is chosen. */
    private static void books(MainActivity a, LinearLayout res, List<B> bs) {
        if (view() == 2) {
            LinearLayout g = Ui.col(a);
            for (int i = 0; i < bs.size(); i++) {
                if (i > 0) { View line = new View(a); line.setBackgroundColor(Ui.mix(Ui.BG, Ui.TEXT, 0.08f)); LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, Ui.dp(a, 1))); p.leftMargin = Ui.dp(a, 66); g.addView(line, p); }
                g.addView(row(a, bs.get(i)));
            }
            Ui.add(res, g, 16);
            return;
        }
        List<View> cells = new ArrayList<>();
        for (B b : bs) cells.add(cell(a, b, 0, false));
        Ui.add(res, Kit.grid(a, cells, across(a), across(a) >= 4 ? 10 : 14), 18);
    }

    private static void shelves(MainActivity a, LinearLayout res, List<B> got) {
        String by = group().equals("none") ? "status" : group();
        for (Map.Entry<String, List<BookSort.Row>> g : BookSort.group(new ArrayList<>(got), by, shelfNames()).entrySet()) {
            String id = by + ":" + g.getKey();
            boolean all = open.contains(id);
            int n = g.getValue().size();
            List<B> bs = piles(cast(g.getValue()));
            boolean more = bs.size() > 3;
            Ui.add(res, groupHead(a, g.getKey(), n, more ? all ? "Less" : "All" : null, v -> { if (!open.remove(id)) open.add(id); a.changed(); }), 8);
            if (all) {
                List<View> cells = new ArrayList<>();
                for (B b : bs) cells.add(cell(a, b, 0, false));
                Ui.add(res, Kit.grid(a, cells, across(a), 14), 18);
                continue;
            }
            LinearLayout r = Ui.row(a);
            r.setGravity(Gravity.TOP);
            for (B b : bs.subList(0, Math.min(20, bs.size()))) r.addView(cell(a, b, 108, true));
            Ui.add(res, side(a, r), 18);
        }
    }

    /** One book as its cover: how far you are at its foot, how many of its words you know at its corner, title and author under it. */
    private static View cell(MainActivity a, B b, int wDp, boolean inRow) {
        if (b.pile != null) return pileCell(a, b, wDp, inRow);
        LinearLayout c = Ui.col(a);
        FrameLayout f = new FrameLayout(a);
        Covers.Cover pic = Covers.of(a, b.id, b.title, b.plain ? "" : b.author, wDp, wDp * 3 / 2);
        f.addView(pic, new FrameLayout.LayoutParams(pic.getLayoutParams().width, pic.getLayoutParams().height));
        if (b.known >= 0) f.addView(Ease.corner(a, b.known), at(a, Gravity.BOTTOM | Gravity.END, b));
        if (b.put == 1 || !b.here) f.addView(badge(a, b.put == 1 ? R.drawable.ic_mn_check : R.drawable.ic_mn_down), at(a, Gravity.BOTTOM | Gravity.START, b));
        if (b.begun() && b.put == 0) {
            FrameLayout tr = new FrameLayout(a);
            tr.setBackgroundColor(0x99000000);
            View in = new View(a);
            in.setBackgroundColor(Ui.ACCENT);
            tr.addView(in, new FrameLayout.LayoutParams(1, ViewGroup.LayoutParams.MATCH_PARENT));
            tr.addOnLayoutChangeListener((v, l, t, r, bt, ol, ot, or, ob) -> {
                int w = Math.max(1, Math.round((r - l) * b.read));
                if (in.getLayoutParams().width != w) { in.getLayoutParams().width = w; in.post(in::requestLayout); }
            });
            pic.addView(tr, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(a, 5), Gravity.BOTTOM));
        }
        c.addView(f);
        TextView t = Ui.text(a, b.title, 13, Ui.TEXT);
        t.setTypeface(Ui.medium());
        t.setMaxLines(2);
        t.setEllipsize(TextUtils.TruncateAt.END);
        t.setPadding(0, Ui.dp(a, 7), 0, 0);
        c.addView(t);
        String sub = inRow && b.begun() ? Math.round(b.read * 100) + "% read" : b.author;
        if (!sub.isEmpty()) c.addView(line(a, sub, 12));
        if (b.known >= 0 && !inRow) { View e = Ease.mark(a, b.known, false); e.setPadding(0, Ui.dp(a, 3), 0, 0); c.addView(e); }
        c.setContentDescription(says(b));
        c.setBackground(Ui.press(0x00000000, 0, Ui.dp(a, 8)));
        c.setOnClickListener(v -> openPage(a, b));
        c.setOnLongClickListener(v -> { menu(a, b); return true; });
        if (inRow) {
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(Ui.dp(a, wDp), ViewGroup.LayoutParams.WRAP_CONTENT);
            p.rightMargin = Ui.dp(a, 12);
            c.setLayoutParams(p);
        }
        return c;
    }

    private static FrameLayout.LayoutParams at(MainActivity a, int gravity, B b) {
        FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, gravity);
        int m = Ui.dp(a, 5);
        p.setMargins(m, m, m, b.begun() && b.put == 0 ? m + Ui.dp(a, 5) : m);           // (above the line of how far you are)
        return p;
    }

    private static String says(B b) {
        return b.title + (b.author.isEmpty() ? "" : ", " + b.author) + (b.begun() ? ", " + Math.round(b.read * 100) + "% read" : "") + (b.known >= 0 ? ", you know " + b.known + "% of its words" : "")
                + (b.put == 1 ? ", finished" : "") + (b.here ? "" : ", on the PC");
    }

    static View badge(MainActivity a, int icon) {
        android.widget.ImageView v = Ui.icon(a, icon, 14, 0xFFFFFFFF);
        int p = Ui.dp(a, 4);
        v.setPadding(p, p, p, p);
        v.setBackground(Ui.round(0xB3000000, Ui.dp(a, 99)));
        v.setMinimumWidth(Ui.dp(a, 22)); v.setMinimumHeight(Ui.dp(a, 22));
        v.setMaxWidth(Ui.dp(a, 22)); v.setMaxHeight(Ui.dp(a, 22));
        v.setAdjustViewBounds(true);
        return v;
    }

    private static View row(MainActivity a, B b) {
        if (b.pile != null) return pileRow(a, b);
        LinearLayout r = Ui.row(a);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(0, Ui.dp(a, 10), 0, Ui.dp(a, 10));
        r.setBackground(Ui.press(0x00000000, 0, Ui.dp(a, 10)));
        View pic = Covers.of(a, b.id, b.title, b.author, 52, 78);
        pic.setOnClickListener(v -> read(a, b));
        r.addView(pic);
        LinearLayout t = Ui.col(a);
        t.setPadding(Ui.dp(a, 14), 0, 0, 0);
        TextView h = Ui.text(a, b.title, 15, Ui.TEXT);
        h.setTypeface(Ui.medium());
        h.setMaxLines(2);
        h.setEllipsize(TextUtils.TruncateAt.END);
        t.addView(h);
        List<String> who = new ArrayList<>();
        if (!b.author.isEmpty()) who.add(b.author);
        if (!b.level.isEmpty()) who.add(b.level);
        if (b.stars > 0) who.add("★ " + b.stars);
        if (b.chars > 0) who.add("~" + BookSort.pages(b.chars) + " p.");
        if (!who.isEmpty()) t.addView(line(a, TextUtils.join(" · ", who), 13));
        LinearLayout f = Ui.row(a);
        f.setGravity(Gravity.CENTER_VERTICAL);
        f.setPadding(0, Ui.dp(a, 5), 0, 0);
        if (b.known >= 0) f.addView(Ease.mark(a, b.known, true));
        List<String> bits = new ArrayList<>();
        if (b.put == 1) bits.add("finished"); else if (b.begun()) bits.add(Math.round(b.read * 100) + "% read");
        if (b.audio) bits.add("audiobook");
        TextView s = line(a, TextUtils.join(" · ", bits), 12);
        if (b.known >= 0) s.setPadding(Ui.dp(a, 10), 0, 0, 0);
        f.addView(s, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        t.addView(f);
        r.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        if (!b.here) r.addView(Kit.iconButton(a, R.drawable.ic_mn_down, "Copy “" + b.title + "” to the phone", false, v -> a.fetchPcBook(b.key(), App.get().lang())));
        else if (b.begun() && b.put == 0) {
            View n = Kit.iconButton(a, R.drawable.ic_pl_play, "Read on in “" + b.title + "”", false, v -> read(a, b));
            r.addView(n);
        }
        android.widget.ImageView dots = Ui.icon(a, R.drawable.ic_mn_more, 20, Ui.DIM);
        dots.setPadding(Ui.dp(a, 8), Ui.dp(a, 14), Ui.dp(a, 8), Ui.dp(a, 14));
        dots.setBackground(Ui.press(0x00000000, 0, Ui.dp(a, 99)));
        dots.setContentDescription("More for “" + b.title + "”");
        dots.setOnClickListener(v -> menu(a, b));
        r.addView(dots, new LinearLayout.LayoutParams(Ui.dp(a, 36), Ui.dp(a, 48)));
        r.setContentDescription(says(b));
        r.setOnClickListener(v -> openPage(a, b));
        r.setOnLongClickListener(v -> { menu(a, b); return true; });
        return r;
    }

    // ---------------------------------------------------------------- what can be done
    /** What the edit page needs to know of a book. */
    static EditInfo.Of info(MainActivity a, B b) {
        EditInfo.Of of = new EditInfo.Of(true, Details.bookKey(b.id), App.get().lang());
        of.title = b.title;
        of.first = b.bk != null ? b.bk.orig : Json.str(b.doc.get("title"), b.title);
        of.pckey = b.key().isEmpty() ? "" : "book:" + b.key();
        of.pc = Json.obj(b.doc.get("meta"));
        of.cover = new CoverPick.Of(true, "book:" + b.id, b.title, b.author, App.get().lang());
        of.hints = b.bk != null ? b.chapters + " chapters" : "";
        of.rename = t -> sp().edit().putString("btitle_" + b.id, t).apply();                // ("" = back to the book's own title)
        return of;
    }

    static void read(MainActivity a, B b) {
        if (b.bk != null) a.openBook(b.bk);
        else a.fetchPcBook(b.key(), App.get().lang());
    }

    private static void openPage(MainActivity a, B b) {
        if (b.bk != null) a.toBook(b.id); else about(a, b);
    }

    private static void menu(MainActivity a, B b) { if (b.bk != null) a.bookMenu(b.bk); else about(a, b); }

    /** A book that is only on the PC: what it is, and the way to get it. */
    private static void about(MainActivity a, B b) {
        LinearLayout l = Ui.col(a);
        l.setPadding(Ui.dp(a, 20), 0, Ui.dp(a, 20), Ui.dp(a, 20));
        LinearLayout top = Ui.row(a);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.addView(Covers.of(a, b.id, b.title, b.author, 96, 144));
        LinearLayout t = Ui.col(a);
        t.setPadding(Ui.dp(a, 16), 0, 0, 0);
        List<String> bits = new ArrayList<>();
        if (!b.author.isEmpty()) bits.add(b.author);
        if (b.year != 0) bits.add(year(b.year));
        if (!b.level.isEmpty()) bits.add(b.level);
        if (!bits.isEmpty()) t.addView(Ui.text(a, TextUtils.join(" · ", bits), 14, Ui.TEXT));
        List<String> more = new ArrayList<>();
        if (b.chars > 0) more.add("about " + BookSort.pages(b.chars) + " pages");
        if (b.begun()) more.add(Math.round(b.read * 100) + "% read");
        if (b.audio) more.add("with its audiobook");
        more.add("on the PC");
        TextView m = Ui.text(a, TextUtils.join(" · ", more), 13, Ui.DIM);
        m.setPadding(0, Ui.dp(a, 4), 0, Ui.dp(a, 8));
        t.addView(m);
        top.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        Dialog[] dl = new Dialog[1];
        t.addView(Kit.iconChip(a, R.drawable.ic_mn_edit, "Edit", "Edit the details and the cover", false, v -> { Ui.dismiss(dl[0]); EditInfo.show(a, info(a, b), a::changed); }), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        t.addView(Ui.flat(a, "Shelves", v -> OwnShelves.of(a, b.id, App.get().lang())), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        Ui.add(l, top, 14);
        if (b.known >= 0) Ui.add(l, Ease.card(a, b.known, b.level, "", null), 14);
        String d = Json.str(EditInfo.known(info(a, b)).get("desc"), "");
        if (!d.isEmpty()) { TextView x = Ui.text(a, d, 14, Ui.mix(Ui.BG, Ui.TEXT, 0.85f)); x.setLineSpacing(0, 1.15f); Ui.add(l, x, 14); }
        l.addView(Ui.primary(a, "Copy to the phone and read", v -> { Ui.dismiss(dl[0]); read(a, b); }));
        if (PcBooks.offline) l.addView(Ui.hint(a, "The PC does not answer now: this works once it is on."));
        dl[0] = Ui.sheet(a, b.title, Ui.scroll(a, l), false);
    }

    private static String year(int y) { return y < 0 ? -y + " BC" : String.valueOf(y); }

    /** Every way to get a book, in one place. */
    static void add(MainActivity a) {
        Ui.choose(a, "Add a book", new String[]{"Open a file\nEPUB, MOBI, AZW3, PDF, FB2, Word, ODT, RTF, web page or text", "Add a folder\nEvery book in it, now and when new ones come", "Read photos of pages\nTaken now or before: their text becomes a book",
                "From ReadEra\nIts backup file: your books, places, quotes and collections", "Find one for your level\nReaders & classics: free books, sorted by how much you know"}, -1, i -> {
            if (i == 0) a.pickBook(); else if (i == 1) a.foldersMenu("book"); else if (i == 2) a.pickPhotos(); else if (i == 3) FromReadEra.start(a); else a.toReaders();
        });
    }

    // ---------------------------------------------------------------- order, groups, filters
    static void chips(MainActivity a, LinearLayout l, String title, String[][] of, String on, java.util.function.Consumer<String> pick) {
        Ui.add(l, Kit.sectionHead(a, title, null, null), 8);
        String[] names = new String[of.length];
        int at = -1;
        for (int i = 0; i < of.length; i++) { names[i] = of[i][1]; if (of[i][0].equals(on)) at = i; }
        Ui.add(l, Kit.chips(a, names, at, i -> pick.accept(of[i][0])), 18);
    }

    private static LinearLayout sheet(MainActivity a, String title) {
        LinearLayout l = Ui.col(a);
        l.setPadding(Ui.dp(a, 18), 0, Ui.dp(a, 18), Ui.dp(a, 20));
        Ui.sheet(a, title, Ui.scroll(a, l), false);
        return l;
    }

    private static void sortSheet(MainActivity a) { fillSort(a, sheet(a, "Sort and view")); }

    private static void fillSort(MainActivity a, LinearLayout l) {
        l.removeAllViews();
        Runnable again = () -> { a.changed(); fillSort(a, l); };
        chips(a, l, "Sort by", BookSort.SORTS, sort(), k -> { sp().edit().putString("lib_sort", k).apply(); again.run(); });
        chips(a, l, "In groups by", BookSort.GROUPS, group(), k -> { sp().edit().putString("lib_group", k).apply(); again.run(); });
        Ui.add(l, Kit.sectionHead(a, "Covers in a row", null, null), 8);
        Ui.add(l, Menu.segments(a, new String[]{"2", "3", "4"}, sp().getInt("lib_cols", 3) - 2, i -> { sp().edit().putInt("lib_cols", i + 2).apply(); a.changed(); }), 14);
        Ui.add(l, Kit.sectionHead(a, "Books with the same title", null, null), 8);
        Ui.add(l, Menu.segments(a, new String[]{"In one stack", "One by one"}, sp().getBoolean("lib_pile", true) ? 0 : 1, i -> { sp().edit().putBoolean("lib_pile", i == 0).apply(); a.changed(); }), 14);
        for (int k : new int[]{99, 96, 92, 80}) { View e = Ease.mark(a, k, false); e.setPadding(0, Ui.dp(a, 4), 0, Ui.dp(a, 4)); l.addView(e); }
        l.addView(Ui.hint(a, "The number is how many of the book's words you know: easy from 98%, comfortable from 95%, a stretch from 90%, hard below."));
    }

    private static void filterSheet(MainActivity a, List<B> all) { fillFilter(a, sheet(a, "Filter"), all); }

    static String[][] with(String any, Iterable<String> xs) {
        List<String[]> out = new ArrayList<>();
        out.add(new String[]{"", any});
        for (String x : xs) out.add(new String[]{x, x});
        return out.toArray(new String[0][]);
    }

    private static void fillFilter(MainActivity a, LinearLayout l, List<B> all) {
        l.removeAllViews();
        Runnable again = () -> { shown = PAGE; a.changed(); fillFilter(a, l, all); };
        Set<String> levels = new java.util.TreeSet<>(), shelves = new LinkedHashSet<>(), kinds = new HashSet<>();
        Map<String, Integer> tags = new java.util.TreeMap<>();
        boolean pc = false, rated = false;
        for (B b : all) {
            if (!b.level.isEmpty()) levels.add(b.level);
            shelves.addAll(b.shelves);
            kinds.add(b.kind);
            if (b.audio) kinds.add("audio");
            for (String t : b.tags) tags.merge(t, 1, Integer::sum);
            pc |= !b.here;
            rated |= b.known >= 0;
        }
        if (pc) chips(a, l, "Where", new String[][]{{"0", "All"}, {"1", "On the phone"}, {"2", "Only on the PC"}}, String.valueOf(where), k -> { where = Integer.parseInt(k); again.run(); });
        if (kinds.size() > 1) {
            List<String[]> ks = new ArrayList<>();
            for (String[] k : KINDS) if (k[0].isEmpty() || kinds.contains(k[0])) ks.add(k);
            chips(a, l, "Kind", ks.toArray(new String[0][]), kind, k -> { kind = k; again.run(); });
        }
        if (rated) chips(a, l, "How easy", new String[][]{{"-1", "Any"}, {"0", "Easy"}, {"1", "Comfortable"}, {"2", "Stretch"}, {"3", "Hard"}}, String.valueOf(band), k -> { band = Integer.parseInt(k); again.run(); });
        if (!levels.isEmpty()) chips(a, l, "Level", with("Any", levels), level, k -> { level = k; again.run(); });
        if (!shelves.isEmpty()) chips(a, l, "My shelves", with("Any", shelves), shelf, k -> { shelf = k; again.run(); });
        l.addView(Ui.flat(a, shelves.isEmpty() ? "Make shelves of your own" : "Change my shelves", v -> OwnShelves.manage(a)));
        if (!tags.isEmpty()) {
            List<String> ts = new ArrayList<>(tags.keySet());
            ts.sort((x, y) -> tags.get(y) - tags.get(x));
            List<String> top = new ArrayList<>(ts.subList(0, Math.min(30, ts.size())));
            if (!tag.isEmpty() && ts.contains(tag) && !top.contains(tag)) top.add(0, tag);
            chips(a, l, "Tag", with("Any", top), tag, k -> { tag = k; again.run(); });
            if (ts.size() > 30) {
                String[] every = tags.keySet().toArray(new String[0]), rows = new String[every.length];
                for (int i = 0; i < every.length; i++) rows[i] = every[i] + "  (" + tags.get(every[i]) + ")";
                l.addView(Ui.flat(a, "All " + every.length + " tags", v -> Ui.choose(a, "Tags", rows, -1, i -> { tag = every[i]; again.run(); })));
            }
        }
        if (l.getChildCount() == 1) l.addView(Ui.hint(a, "Nothing to filter by yet: give your books a level or tags on their page."));
        int n = found(all).size();
        TextView say = Ui.text(a, n + (n == 1 ? " book" : " books") + " with this choice", 13, Ui.DIM);
        Ui.add(l, say, 8);
        if (filters() > 0) l.addView(Ui.button(a, "Clear the filters", v -> { String f = find; int at = list; reset(); find = f; list = at; again.run(); }));
    }

    // ---------------------------------------------------------------- the page of one book
    static View book(MainActivity a, MainActivity.BookInfo bk) {
        B b = of(a, bk);
        if (b == null) return null;
        final B me = b;
        LinearLayout page = Ui.col(a);
        LinearLayout top = Ui.col(a);
        top.setGravity(Gravity.CENTER_HORIZONTAL);
        top.setPadding(Ui.dp(a, 16), 0, Ui.dp(a, 16), Ui.dp(a, 18));
        LinearLayout bar = Ui.row(a);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.addView(a.backRow("Books", a::closeBook), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        bar.addView(new View(a), new LinearLayout.LayoutParams(0, 1, 1f));
        EditInfo.Of edit = info(a, b);
        bar.addView(Kit.iconButton(a, R.drawable.ic_mn_edit, "Edit the details and the cover", false, v -> EditInfo.show(a, edit, a::changed)));
        bar.addView(Kit.iconButton(a, R.drawable.ic_mn_more, "More for this book", false, v -> a.bookMenu(bk)));
        top.addView(bar, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        Covers.Cover pic = Covers.of(a, b.id, b.title, b.author, 148, 222);
        pic.setElevation(Ui.dp(a, 8));
        pic.setOnClickListener(v -> CoverPick.show(a, edit.cover, a::changed));
        pic.setContentDescription("Cover of " + b.title + ", change it");
        pic.onTint(c -> top.setBackground(new android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{Ui.mix(Ui.BG, c, Ui.LIGHT ? 0.35f : 0.5f), Ui.BG})));
        top.addView(pic);
        TextView t = Ui.text(a, b.title, 22, Ui.TEXT);
        t.setTypeface(Ui.bold());
        t.setGravity(Gravity.CENTER);
        t.setPadding(0, Ui.dp(a, 16), 0, 0);
        top.addView(t);
        List<String> who = new ArrayList<>();
        if (!b.author.isEmpty()) who.add(b.author);
        if (b.year != 0) who.add(year(b.year));
        if (!b.level.isEmpty()) who.add(b.level);
        if (!who.isEmpty()) { TextView w = Ui.text(a, TextUtils.join(" · ", who), 14, Ui.DIM); w.setGravity(Gravity.CENTER); w.setPadding(0, Ui.dp(a, 4), 0, 0); top.addView(w); }
        LinearLayout st = Ui.col(a);
        st.setGravity(Gravity.CENTER_HORIZONTAL);
        st.setPadding(0, Ui.dp(a, 4), 0, 0);
        top.addView(st);
        stars(a, st, edit, b.stars);
        page.addView(top);

        LinearLayout l = Ui.col(a);
        l.setPadding(Ui.dp(a, 16), 0, Ui.dp(a, 16), Ui.dp(a, 24));
        int[] pos = Reader.position(b.id);
        if (b.begun()) {
            View pr = Ui.progress(a, b.read);
            l.addView(pr);
            String left = left(b);
            TextView s = Ui.text(a, Math.round(b.read * 100) + "% read · chapter " + (pos[0] + 1) + " of " + b.chapters + " · " + Ui.ago(b.last) + (left.isEmpty() ? "" : " · " + left), 13, Ui.DIM);
            s.setPadding(0, Ui.dp(a, 6), 0, 0);
            Ui.add(l, s, 12);
        }
        Kit.add(l, Ui.primary(a, b.put == 1 ? "Read it again" : b.begun() ? "Read on" : "Start reading", v -> a.openBook(bk)));
        LinearLayout nums = Ui.col(a);
        Kit.add(l, nums);
        numbers(a, nums, me, null);
        LinearLayout wbox = Ui.col(a);
        Kit.add(l, wbox);
        Map<String, Object> m = EditInfo.known(edit);
        if (Json.str(m.get("desc"), "").isEmpty() && Meta.list(m, "tags").isEmpty() && Meta.list(m, "suggest").isEmpty()) Kit.add(l, Kit.actionCard(a, "No details yet", "Description, tags, level and cover, from the internet or by hand", "Add", v -> EditInfo.show(a, edit, a::changed)));
        else {
            LinearLayout info = Kit.card(a, null);
            info.addView(Details.block(a, m, Details.bookKey(b.id), "book", a::changed));
            Kit.add(l, info);
        }
        LinearLayout ch = Ui.col(a);
        l.addView(ch);
        App.get().bg(() -> {
            try {
                Book full = Book.read(bk.file);
                List<Rating.Row> rows = a.rateRows(bk, full);
                WordCount wc = Contents.count(full, bk.lang.isEmpty() ? App.get().lang() : bk.lang);
                App.get().post(() -> { if (a.isFinishing()) return; numbers(a, nums, me, rows.get(0)); words(a, wbox, me, wc, pos); chapters(a, ch, bk, full, rows, wc, me.begun() ? pos[0] : -1); });
            } catch (IOException | RuntimeException e) { /* a book that cannot be read has no chapters to show */ }
        });
        page.addView(l);
        return Ui.scroll(a, page);
    }

    private static void stars(MainActivity a, LinearLayout box, EditInfo.Of of, int n) {
        box.removeAllViews();
        box.addView(EditInfo.stars(a, n, 24, k -> { Map<String, Object> x = new LinkedHashMap<>(); x.put("rating", k); EditInfo.put(of, x); stars(a, box, of, k); }), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    /** How hard it is for you, and how long. */
    private static void numbers(MainActivity a, LinearLayout box, B b, Rating.Row r) {
        box.removeAllViews();
        boolean words = sp().getBoolean("rate_words", true), sents = sp().getBoolean("rate_sents", true);
        int k = r != null && r.words > 0 ? r.wordsPct() : b.known;
        String pages = "~" + BookSort.pages(b.chars) + (BookSort.pages(b.chars) == 1 ? " page" : " pages");
        if (words && k >= 0) {
            String more = (sents && r != null && r.sentences > 0 ? r.sentencesPct() + "% of its sentences known in full  ·  " : "") + pages;
            Ui.add(box, Ease.card(a, k, b.level, more, v -> a.ratingsDialog(b.bk)), 0);
            return;
        }
        List<View> ts = new ArrayList<>();
        ts.add(Kit.stat(a, Math.round(b.read * 100) + "%", "read", false, null));
        if (sents && r != null && r.sentences > 0) ts.add(Kit.stat(a, r.sentencesPct() + "%", "sentences known", false, v -> a.ratingsDialog(b.bk)));
        ts.add(Kit.stat(a, "~" + BookSort.pages(b.chars), BookSort.pages(b.chars) == 1 ? "page" : "pages", false, null));
        box.addView(Kit.tiles(a, ts.toArray(new View[0])));
    }

    /** How many words of the language the book has and how many are read; what is in another language (an English introduction, notes) is left out, and said. */
    private static void words(MainActivity a, LinearLayout box, B b, WordCount w, int[] pos) {
        box.removeAllViews();
        if (w.total == 0) return;
        int read = b.put == 1 || b.read > 0.995f ? w.total : b.begun() ? w.read(pos[0], pos[1]) : 0;
        box.addView(Kit.tiles(a, Kit.stat(a, WordCount.say(read), read == 1 ? "word read" : "words read", false, null), Kit.stat(a, WordCount.say(w.total), "words in the book", false, null)));
        if (w.other < 20) return;
        TextView h = Ui.text(a, Contents.say(w.other) + " in other languages (introduction, notes …) are not counted.", 12.5f, Ui.DIM);
        h.setPadding(Ui.dp(a, 4), Ui.dp(a, 8), Ui.dp(a, 4), 0);
        box.addView(h);
    }

    /** The chapters around the one you are in; all of them in the Contents. */
    private static void chapters(MainActivity a, LinearLayout box, MainActivity.BookInfo bk, Book book, List<Rating.Row> rows, WordCount wc, int now) {
        box.removeAllViews();
        int n0 = book.chapters.size(), from = n0 <= 8 ? 0 : Math.max(0, Math.min(n0 - 8, now - 1)), to = Math.min(n0, from + 8);
        Ui.add(box, Kit.sectionHead(a, "Chapters", n0 > 8 ? "All " + n0 : null, v -> a.bookContents(bk)), 6);
        LinearLayout g = Kit.card(a, null);
        g.setPadding(Ui.dp(a, 6), Ui.dp(a, 4), Ui.dp(a, 6), Ui.dp(a, 4));
        for (int i = from; i < to; i++) {
            final int k = i;
            Contents.headings(a, g, book, i, v -> a.openAt(bk, k));
            LinearLayout r = Ui.row(a);
            r.setGravity(Gravity.CENTER_VERTICAL);
            r.setMinimumHeight(Ui.dp(a, 48));
            r.setPadding(Ui.dp(a, 10), Ui.dp(a, 6), Ui.dp(a, 10), Ui.dp(a, 6));
            r.setBackground(Ui.press(i == now ? Ui.tonal() : 0x00000000, 0, Ui.dp(a, 10)));
            TextView n = Ui.text(a, i < now ? "✓" : String.valueOf(i + 1), 13, i == now ? Ui.onTonal() : Ui.DIM);
            n.setMinWidth(Ui.dp(a, 28));
            r.addView(n);
            LinearLayout tw = Ui.col(a);
            TextView t = Ui.text(a, book.chapters.get(i).title, 14.5f, i == now ? Ui.onTonal() : i < now ? Ui.DIM : Ui.TEXT);
            t.setMaxLines(2);
            t.setEllipsize(TextUtils.TruncateAt.END);
            tw.addView(t);
            if (!Contents.words(wc, i).isEmpty()) tw.addView(Ui.text(a, Contents.words(wc, i), 12, i == now ? Ui.onTonal() : Ui.DIM));
            r.addView(tw, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            Rating.Row x = i + 1 < rows.size() ? rows.get(i + 1) : null;
            if (x != null && x.words > 0 && sp().getBoolean("rate_words", true)) {
                View p = Ease.small(a, x.wordsPct());
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                lp.leftMargin = Ui.dp(a, 10);
                r.addView(p, lp);
            }
            r.setOnClickListener(v -> a.openAt(bk, k));
            g.addView(r);
        }
        box.addView(g);
    }
}
