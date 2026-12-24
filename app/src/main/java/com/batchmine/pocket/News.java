package com.batchmine.pocket;

import android.app.Dialog;
import android.content.SharedPreferences;
import android.widget.EditText;
import android.widget.LinearLayout;

import com.batchmine.pocket.core.Article;
import com.batchmine.pocket.core.Book;
import com.batchmine.pocket.core.Feed;
import com.batchmine.pocket.core.Json;
import com.batchmine.pocket.core.PcLink;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Articles from the sites you follow (24 Dec 2026; the PC read the feeds before): the phone reads them itself, and the newest ten lie on it, ready
 * to read without internet. The list of sites is the PC's; what is added or removed here goes to the PC when it answers.
 */
final class News {
    private News() { }

    static final int READY = 10;
    private static final Set<String> BUSY = new HashSet<>();

    private static SharedPreferences sp() { return App.get().prefs(); }

    private static File file(String lang) { return new File(App.get().dir("pclists"), "articles_" + lang + ".json"); }

    /** {feeds: [{url, title}], items: [{title, link, feed, url, date, key, html}], t} */
    private static synchronized Map<String, Object> read(String lang) {
        try { return Json.obj(Json.parse(new String(Files.readAllBytes(file(lang).toPath()), StandardCharsets.UTF_8))); }
        catch (IOException | RuntimeException e) { return new LinkedHashMap<>(); }
    }

    private static synchronized void write(String lang, Map<String, Object> m) {
        try { Files.write(file(lang).toPath(), Json.write(m).getBytes(StandardCharsets.UTF_8)); } catch (IOException e) { App.get().report("the articles were not written down", e); }
    }

    // ---------------------------------------------------------------- the sites
    /** What was added or removed here and the PC does not know yet: [{op, url}]. */
    private static List<Object> waiting(String lang) { try { return Json.arr(Json.parse(sp().getString("feedops_" + lang, "[]"))); } catch (RuntimeException e) { return new ArrayList<>(); } }

    private static synchronized void edit(String lang, String op, String url, String title) {
        Map<String, Object> m = read(lang), o = new LinkedHashMap<>();
        List<Object> fs = new ArrayList<>(Json.arr(m.get("feeds"))), its = new ArrayList<>(Json.arr(m.get("items"))), w = waiting(lang);
        fs.removeIf(f -> url.equals(Json.obj(f).get("url")));
        if (op.equals("add")) { Map<String, Object> f = new LinkedHashMap<>(); f.put("url", url); f.put("title", title); fs.add(f); }
        else its.removeIf(i -> url.equals(Json.obj(i).get("url")));
        m.put("feeds", fs); m.put("items", its);
        write(lang, m);
        w.removeIf(x -> url.equals(Json.obj(x).get("url")));
        o.put("op", op); o.put("url", url);
        w.add(o);
        sp().edit().putString("feedops_" + lang, Json.write(w)).apply();
    }

    static void addForTest(String lang, String url, String title) { edit(lang, "add", url, title); }

    /** The PC's sites after it has heard of the changes made here; null: it does not answer. */
    private static List<Object> withPc(PcLink pc, String lang) {
        try {
            for (Object o : waiting(lang)) {
                Map<String, Object> b = new LinkedHashMap<>(Json.obj(o));
                b.put("lang", lang);
                try { pc.post("/api/wr/feeds", b, 40000); }
                catch (java.net.SocketException | java.net.SocketTimeoutException e) { throw e; }
                catch (IOException e) { continue; }                          // the PC cannot read this site: it stays here, and is offered again
                synchronized (News.class) {
                    List<Object> left = waiting(lang);
                    left.remove(o);
                    sp().edit().putString("feedops_" + lang, Json.write(left)).apply();
                }
            }
            return Json.arr(pc.get("/api/wr/feeds?lang=" + PcLink.enc(lang), 8000).get("feeds"));
        } catch (IOException e) { return null; }
    }

    // ---------------------------------------------------------------- the articles
    /** Reads the sites of LANG and, READ, keeps the newest articles ready. Off the screen's thread. -> false: no site could be read. */
    static boolean fetch(String lang, boolean ready) {
        synchronized (BUSY) { if (!BUSY.add(lang)) return true; }
        try {
            PcLink pc = App.get().pc();
            List<Object> pcs = pc == null ? null : withPc(pc, lang);
            synchronized (News.class) {
                Map<String, Object> m = read(lang);
                if (pcs != null) {
                    List<Object> fs = new ArrayList<>(pcs);
                    for (Object o : waiting(lang)) {
                        Object url = Json.obj(o).get("url");
                        fs.removeIf(f -> url.equals(Json.obj(f).get("url")));
                        if ("add".equals(Json.obj(o).get("op"))) for (Object f : Json.arr(m.get("feeds"))) if (url.equals(Json.obj(f).get("url"))) fs.add(f);
                    }
                    m.put("feeds", fs);
                    write(lang, m);
                }
            }
            List<Object> feeds = Json.arr(read(lang).get("feeds"));
            if (feeds.isEmpty()) return true;
            Map<String, List<Object>> got = new LinkedHashMap<>();
            for (Object o : feeds) {
                String url = Json.str(Json.obj(o).get("url"), ""), name = Json.str(Json.obj(o).get("title"), url);
                try {
                    List<Object> its = new ArrayList<>();
                    for (Feed.Item i : PodFeeds.fetch(url).items) {
                        if (!i.link.matches("(?i)https?://\\S+") || its.size() >= 60) continue;
                        Map<String, Object> x = new LinkedHashMap<>();
                        x.put("title", i.title.isEmpty() ? i.link : i.title); x.put("link", i.link); x.put("feed", name); x.put("url", url); x.put("date", (double) i.date);
                        if (i.html.length() > 1500 && its.size() < 15) x.put("html", i.html);                  // the whole article in the feed: for a site that shows apps no pages
                        its.add(x);
                    }
                    got.put(url, its);
                } catch (IOException | RuntimeException ignored) { /* this site not now: what was read of it before stays */ }
            }
            Map<String, Object> m;
            synchronized (News.class) {
                m = read(lang);
                List<Object> all = new ArrayList<>();
                Map<String, Object> keys = new LinkedHashMap<>();
                for (Object o : Json.arr(m.get("items"))) {
                    Map<String, Object> x = Json.obj(o);
                    if (!Json.str(x.get("key"), "").isEmpty()) keys.put(Json.str(x.get("link"), ""), x.get("key"));
                    if (!got.containsKey(Json.str(x.get("url"), ""))) all.add(o);
                }
                Set<String> still = new HashSet<>(), seen = new HashSet<>();
                for (Object f : Json.arr(m.get("feeds"))) still.add(Json.str(Json.obj(f).get("url"), ""));
                for (List<Object> l : got.values()) all.addAll(l);
                all.removeIf(o -> !still.contains(Json.str(Json.obj(o).get("url"), "")) || !seen.add(Json.str(Json.obj(o).get("link"), "")));
                all.sort((a, b) -> Double.compare(Json.num(Json.obj(b).get("date"), 0), Json.num(Json.obj(a).get("date"), 0)));
                for (Object o : all) if (keys.containsKey(Json.str(Json.obj(o).get("link"), ""))) Json.obj(o).put("key", keys.get(Json.str(Json.obj(o).get("link"), "")));
                m.put("items", new ArrayList<>(all.subList(0, Math.min(200, all.size()))));
                if (!got.isEmpty()) m.put("t", (double) System.currentTimeMillis());
                write(lang, m);
            }
            if (ready) keepReady(lang, Json.arr(m.get("items")));
            return !got.isEmpty();
        } finally { synchronized (BUSY) { BUSY.remove(lang); } }
    }

    /** When the app opens: once in six hours, over Wi-Fi. */
    static void maybe(String lang) {
        Map<String, Object> m = read(lang);
        if (Json.arr(m.get("feeds")).isEmpty() && App.get().pc() == null || PcPods.metered(App.get())) return;
        long at = Math.max((long) Json.num(m.get("t"), 0), sp().getLong("news_try_" + lang, 0));
        if (System.currentTimeMillis() - at < 6L * 3600000) return;
        sp().edit().putLong("news_try_" + lang, System.currentTimeMillis()).apply();
        App.get().bg(() -> fetch(lang, true));
    }

    private static File page(String lang, String link) { return new File(App.get().dir("news"), lang + "_" + Feed.id(link) + ".json"); }

    private static File[] pages(String lang) { File[] f = App.get().dir("news").listFiles((d, n) -> n.startsWith(lang + "_") && n.endsWith(".json")); return f == null ? new File[0] : f; }

    /** Whether sites are followed in LANG. */
    static boolean any(String lang) { return !Json.arr(read(lang).get("feeds")).isEmpty(); }

    /** How many lie here ready to read. */
    static int ready(String lang) { return pages(lang).length; }

    private static boolean opened(String link) { return sp().getBoolean("newsread_" + Feed.id(link), false); }

    private static void keepReady(String lang, List<Object> items) {
        Set<File> want = new HashSet<>();
        int tried = 0;
        for (Object o : items) {
            Map<String, Object> x = Json.obj(o);
            String link = Json.str(x.get("link"), "");
            if (want.size() >= READY || tried >= 25) break;
            if (opened(link)) continue;
            File f = page(lang, link);
            if (!f.isFile()) {
                if (Thread.currentThread().isInterrupted()) return;
                tried++;
                try { get(x, lang).write(f); } catch (IOException | RuntimeException e) { continue; }        // this one cannot be read here: the next one
            }
            want.add(f);
        }
        if (want.isEmpty()) return;
        for (File f : pages(lang)) if (!want.contains(f)) //noinspection ResultOfMethodCallIgnored
            f.delete();
    }

    /** The article as something to read: from its page, else what the feed itself has of it. */
    private static Book get(Map<String, Object> x, String lang) throws IOException {
        String link = Json.str(x.get("link"), ""), html = Json.str(x.get("html"), "");
        Book b = null;
        IOException why = null;
        try { b = WebRead.fetch(link); } catch (IOException e) { why = e; }
        if ((b == null || b.paraCount() < 2) && !html.isEmpty()) {
            Book own = Article.parse("<article>" + html + "</article>", link);
            if (own.paraCount() > (b == null ? 0 : b.paraCount())) b = own;
        }
        if (b == null || b.chapters.isEmpty()) throw why != null ? why : new IOException("There is no text on this page that can be read here.");
        b.source = link;
        b.lang = lang;
        b.title = Json.str(x.get("title"), b.title);
        return b;
    }

    // ---------------------------------------------------------------- the page
    static void open(MainActivity a) { new Sheet(a).show(); }

    private static final class Sheet {
        private final MainActivity a;
        private final String lang = App.get().lang();
        private final LinearLayout res;
        private Dialog d;

        Sheet(MainActivity a) { this.a = a; res = Ui.col(a); }

        void show() {
            LinearLayout l = Ui.col(a);
            l.setPadding(Ui.dp(a, 12), 0, Ui.dp(a, 12), Ui.dp(a, 14));
            Flow f = new Flow(a, 8);
            f.addView(Kit.assist(a, "+ Add a site", "Add a site", true, v -> add()));
            f.addView(Kit.assist(a, "Your sites", "The sites you follow", false, v -> sites()));
            f.addView(Kit.assist(a, "Refresh", "Look for new articles", false, v -> refresh()));
            Ui.add(l, f, 10);
            l.addView(res);
            d = Ui.sheet(a, "Articles", Ui.scroll(a, l), true);
            draw(true, "");
            refresh();
        }

        private void refresh() {
            App.get().bg(() -> {
                boolean ok = fetch(lang, false);
                App.get().post(() -> { if (d.isShowing()) draw(false, ok ? "" : "No site answered just now. These were read before."); });
                keys();
                if (!PcPods.metered(a)) fetch(lang, true);
                App.get().post(() -> { if (d.isShowing()) draw(false, ok ? "" : "No site answered just now. These were read before."); });
            });
        }

        /** Which ones the PC has opened before: they open with its place in them. */
        private void keys() {
            PcLink pc = App.get().pc();
            if (pc == null) return;
            try {
                Map<String, Object> by = new LinkedHashMap<>();
                for (Object o : Json.arr(pc.get("/api/wr/articles?lang=" + PcLink.enc(lang), 90000).get("items"))) { Map<String, Object> x = Json.obj(o); if (!Json.str(x.get("key"), "").isEmpty()) by.put(Json.str(x.get("link"), ""), x.get("key")); }
                if (by.isEmpty()) return;
                synchronized (News.class) {
                    Map<String, Object> m = read(lang);
                    for (Object o : Json.arr(m.get("items"))) { Object k = by.get(Json.str(Json.obj(o).get("link"), "")); if (k != null) Json.obj(o).put("key", k); }
                    write(lang, m);
                }
            } catch (IOException ignored) { /* the PC is off */ }
        }

        private void draw(boolean asking, String say) {
            Map<String, Object> m = read(lang);
            List<Object> items = Json.arr(m.get("items"));
            res.removeAllViews();
            if (asking || !say.isEmpty()) res.addView(Ui.hint(a, asking ? "Looking for new ones…" : say));
            if (items.isEmpty() && !asking) res.addView(Json.arr(m.get("feeds")).isEmpty()
                    ? Kit.empty(a, R.drawable.ic_q_news, "No sites yet", "Add a newspaper or a blog in " + com.batchmine.pocket.core.Lang.name(lang) + ". Its address is enough.", null, null)
                    : Kit.empty(a, R.drawable.ic_q_news, "No articles right now", "Your sites have nothing new.", null, null));
            for (Object o : items.subList(0, Math.min(80, items.size()))) {
                Map<String, Object> x = Json.obj(o);
                String link = Json.str(x.get("link"), "");
                long at = (long) Json.num(x.get("date"), 0) * 1000;
                String sub = Json.str(x.get("feed"), "") + (at > 0 ? " · " + Ui.ago(at) : "") + (opened(link) || !Json.str(x.get("key"), "").isEmpty() ? " · opened before" : page(lang, link).isFile() ? " · ✓ on the phone" : "");
                Ui.add(res, Ui.item(a, Json.str(x.get("title"), link), sub, v -> openIt(x)), 6);
            }
        }

        private void openIt(Map<String, Object> x) {
            App app = App.get();
            String link = Json.str(x.get("link"), ""), key = Json.str(x.get("key"), "");
            File here = WebRead.kept(app, link), ready = page(lang, link);
            Ui.dismiss(d);
            if (here != null) { WebRead.open(a, here.getName().replace(".json", "")); return; }
            if (!key.isEmpty() && PcBar.reach == PcBar.HERE) { done(link); a.fetchPcBook(key, lang); return; }
            if (!ready.isFile()) Ui.toast(a, "Getting the article…");
            app.bg(() -> {
                try {
                    Book b = null;
                    if (ready.isFile()) try { b = Book.read(ready); } catch (IOException | RuntimeException ignored) { /* fetched again */ }
                    if (b == null) b = get(x, lang);
                    Book got = b;
                    app.post(() -> { if (Ui.gone(a)) return; done(link); WebRead.save(a, got, lang); });
                } catch (IOException | RuntimeException e) {
                    app.post(() -> { if (!Ui.gone(a)) viaPc(link, WebRead.why(e)); });
                }
            });
        }

        private void done(String link) {
            sp().edit().putBoolean("newsread_" + Feed.id(link), true).apply();
            //noinspection ResultOfMethodCallIgnored
            page(lang, link).delete();
        }

        /** The phone could not make a text of the page; the PC may. */
        private void viaPc(String link, String why) {
            App app = App.get();
            PcLink pc = app.pc();
            if (pc == null || PcBar.reach == PcBar.GONE) { Ui.alert(a, "Could not open the article", why); return; }
            Map<String, Object> b = new LinkedHashMap<>();
            b.put("lang", lang); b.put("text", link);
            Ui.toast(a, "The PC is making the article readable…");
            app.bg(() -> {
                try {
                    Map<String, Object> r = pc.post("/api/reader/open", b, 90000);
                    app.post(() -> { done(link); a.fetchPcBook(Json.str(r.get("key"), ""), lang); });
                } catch (IOException e) { app.post(() -> { if (!Ui.gone(a)) Ui.alert(a, "Could not open the article", why + "\n\nThe PC could not either: " + MainActivity.explain(e)); }); }
            });
        }

        private void add() {
            EditText q = Ui.input(a, "", "www.site.com or the address of its feed");
            q.setSingleLine(true);
            q.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_URI);
            Ui.dialog(a).setTitle("Add a site").setMessage("A newspaper, a magazine or a blog in " + com.batchmine.pocket.core.Lang.name(lang) + ". Its new articles then show here.").setView(q)
                    .setPositiveButton("Add", (x, w) -> {
                        String t = q.getText().toString().trim();
                        if (t.isEmpty()) return;
                        String url = Feed.address(t) != null ? Feed.address(t) : Feed.address("https://" + t);
                        if (url == null) { Ui.toast(a, "That is not a web address"); return; }
                        Ui.toast(a, "Looking for its feed…");
                        App.get().bg(() -> {
                            try {
                                String[] got = find(url);
                                edit(lang, "add", got[0], got[1]);
                                App.get().post(() -> { if (Ui.gone(a)) return; Ui.toast(a, got[1] + " added"); if (d.isShowing()) { draw(true, ""); refresh(); } });
                            } catch (IOException | RuntimeException e) { App.get().post(() -> { if (!Ui.gone(a)) Ui.alert(a, "Not added", WebRead.why(e)); }); }
                        });
                    }).setNegativeButton("Cancel", null).show();
        }

        private void sites() {
            List<Object> fs = Json.arr(read(lang).get("feeds"));
            if (fs.isEmpty()) { add(); return; }
            String[] names = new String[fs.size()];
            for (int i = 0; i < names.length; i++) names[i] = Json.str(Json.obj(fs.get(i)).get("title"), Json.str(Json.obj(fs.get(i)).get("url"), ""));
            Ui.choose(a, "Your sites: tap one to remove it", names, -1, i -> Ui.dialog(a).setTitle("Remove " + names[i] + "?").setMessage("Its articles leave the list, here and on the PC. What you have opened stays among your books.")
                    .setPositiveButton("Remove", (x, w) -> { edit(lang, "remove", Json.str(Json.obj(fs.get(i)).get("url"), ""), ""); draw(false, ""); App.get().bg(() -> fetch(lang, false)); }).setNegativeButton("Keep", null).show());
        }
    }

    /** {address, name} of the feed at URL, or of the one that the page there names. */
    static String[] find(String url) throws IOException {
        WebRead.Got g = WebRead.get(url, "application/rss+xml, application/atom+xml, application/xml, text/xml, text/html, */*");
        Feed f;
        String at = url;
        try { f = Feed.parse(g.raw, g.type); }
        catch (IOException e) {
            at = Feed.of(Article.decode(g.raw, g.type), g.at);
            if (at == null) {
                for (String p : Arrays.asList("/feed", "/rss", "/rss.xml", "/feed.xml")) {           // where most sites have it
                    String u = new java.net.URL(new java.net.URL(g.at), p).toString();
                    try { return new String[]{u, name(PodFeeds.fetch(u), u)}; } catch (IOException | RuntimeException ignored) { /* the next */ }
                }
                throw new IOException("This site names no feed. Look for “RSS” on it and add that address.");
            }
            f = PodFeeds.fetch(at);
        }
        if (f.items.isEmpty()) throw new IOException("There are no articles in its feed.");
        return new String[]{at, name(f, at)};
    }

    private static String name(Feed f, String url) { return f.title.isEmpty() ? url.replaceFirst("^https?://(www\\.)?", "").replaceFirst("/.*", "") : f.title; }
}
