package com.batchmine.pocket;

import android.app.Dialog;
import android.graphics.Typeface;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.batchmine.pocket.core.Feed;
import com.batchmine.pocket.core.Json;
import com.batchmine.pocket.core.PcLink;
import com.batchmine.pocket.core.Plain;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Finding podcasts on the phone (24 Dec 2026), as on the PC: a list for learners by level, Apple's directory by name, the most heard ones of
 *  a country, or the address of a feed. The phone asks for them itself; the PC need not be on. */
final class PodFind {
    private final MainActivity a;
    private final String lang = App.get().lang();
    private final LinearLayout res;
    private int asked;                                        // the answer of an older question is not shown any more

    private PodFind(MainActivity a) { this.a = a; res = Ui.col(a); }

    static void open(MainActivity a) { new PodFind(a).show(); }

    private static final Map<String, String> COUNTRY = new HashMap<>();
    static {
        String[] c = {"ja", "jp", "sl", "si", "en", "us", "ko", "kr", "zh", "cn", "sv", "se", "la", "it", "grc", "gr", "el", "gr"};
        for (int i = 0; i < c.length; i += 2) COUNTRY.put(c[i], c[i + 1]);
    }

    static String country(String lang) { return COUNTRY.getOrDefault(lang, lang.length() == 2 ? lang : "us"); }

    /** One that can be followed. FEED may be empty (looked up by its name then). */
    private static final class Hit {
        String title = "", sub = "", feed = "", image = "";
        List<String> names = new ArrayList<>();
    }

    private void show() {
        LinearLayout l = Ui.col(a);
        l.setPadding(Ui.dp(a, 12), 0, Ui.dp(a, 12), Ui.dp(a, 14));
        EditText q = Ui.input(a, "", "A name, a topic, or the address of a feed");
        q.setSingleLine(true);
        q.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        Runnable go = () -> {
            String t = q.getText().toString().trim();
            if (t.isEmpty()) { learners(); return; }
            if (Feed.address(t) != null) { Hit h = new Hit(); h.feed = Feed.address(t); look(h); return; }
            load("Searching…", () -> search(t, country(lang)), "Nothing found for “" + t + "”.");
        };
        q.setOnEditorActionListener((v, id, e) -> { go.run(); return true; });
        Ui.add(l, q, 10);
        Flow f = new Flow(a, 8);
        f.addView(Kit.assist(a, "Search", "Search for podcasts", true, v -> go.run()));
        if (!catalog(a, lang).isEmpty()) f.addView(Kit.assist(a, "For learners", "Podcasts for learners by level", false, v -> learners()));
        String c = country(lang);
        f.addView(Kit.assist(a, "Most heard in " + new Locale("", c).getDisplayCountry(Locale.ENGLISH), "The most heard podcasts there", false, v -> load("Asking for the list…", () -> top(c), "The list is empty.")));
        Ui.add(l, f, 12);
        l.addView(res);
        learners();
        Ui.sheet(a, "Find podcasts in " + com.batchmine.pocket.core.Lang.name(lang), Ui.scroll(a, l), true);
    }

    private interface Ask { List<Hit> run() throws IOException; }

    private void load(String say, Ask ask, String none) {
        int mine = ++asked;
        res.removeAllViews();
        res.addView(Ui.hint(a, say));
        App.get().bg(() -> {
            List<Hit> got = new ArrayList<>();
            String err = "";
            try { got = ask.run(); } catch (IOException | RuntimeException e) { err = "It could not be asked: " + WebRead.why(e); }
            List<Hit> hits = got;
            String bad = err;
            App.get().post(() -> {
                if (mine != asked || Ui.gone(a)) return;
                res.removeAllViews();
                if (!bad.isEmpty() || hits.isEmpty()) res.addView(Ui.hint(a, bad.isEmpty() ? none : bad));
                for (Hit h : hits) row(h);
            });
        });
    }

    private void row(Hit h) {
        boolean has = !h.feed.isEmpty() && PcPods.follows(lang, Feed.id(h.feed));
        TextView add = Kit.assist(a, has ? "✓" : "+ Follow", has ? "You follow it" : "Follow " + h.title, false, null);
        if (!has) add.setOnClickListener(v -> { add.setText("…"); get(h, x -> { follow(x); add.setText("✓"); add.setOnClickListener(null); }, () -> add.setText("+ Follow")); });
        Ui.add(res, Guide.spot(Kit.pictureRow(a, null, h.title, h.sub, add, v -> look(h), null), "podcast"), 8);
    }

    // ---------------------------------------------------------------- one podcast
    private interface Then { void with(PodFeeds.Found x); }

    private void get(Hit h, Then then, Runnable failed) {
        App.get().bg(() -> {
            try {
                PodFeeds.Found x = null;
                IOException first = null;
                if (!h.feed.isEmpty()) try { x = PodFeeds.look(h.feed, h.image); } catch (IOException e) { first = e; }
                if (x == null) {                                          // the feed moved or was never known: by its name, as the PC does
                    Hit by = h.names.isEmpty() ? null : byName(h);
                    if (by == null) throw first != null ? first : new IOException("It could not be found any more.");
                    x = PodFeeds.look(by.feed, by.image);
                }
                PodFeeds.Found got = x;
                App.get().post(() -> { if (!Ui.gone(a)) then.with(got); });
            } catch (IOException | RuntimeException e) {
                App.get().post(() -> { if (Ui.gone(a)) return; failed.run(); Ui.alert(a, "This podcast could not be read", WebRead.why(e)); });
            }
        });
    }

    private void follow(PodFeeds.Found x) {
        PcPods.follow(a, lang, x);
        Ui.toast(a, x.feed.title + ": the newest 2 episodes are kept on the phone (over Wi-Fi)");
        a.changed();
    }

    /** What it is like, before you follow it. */
    private void look(Hit h) {
        Ui.toast(a, "Reading the feed…");
        get(h, x -> {
            LinearLayout l = Ui.col(a);
            l.setPadding(Ui.dp(a, 16), 0, Ui.dp(a, 16), Ui.dp(a, 20));
            if (!x.feed.author.isEmpty()) l.addView(Ui.hint(a, x.feed.author));
            if (!h.sub.isEmpty()) l.addView(Ui.text(a, h.sub, 15, Ui.TEXT));
            if (!x.feed.lang.isEmpty() && !x.feed.lang.equals(lang)) l.addView(Ui.hint(a, "The feed says that it is in " + com.batchmine.pocket.core.Lang.name(x.feed.lang) + "."));
            Dialog[] d = new Dialog[1];
            boolean has = PcPods.follows(lang, x.id);
            Ui.add(l, Ui.primary(a, has ? "✓ You follow it" : "Follow", v -> { Ui.dismiss(d[0]); if (!has) follow(x); }), 12);
            TextView n = Ui.text(a, "Newest episodes", 15, Ui.TEXT);
            n.setTypeface(Ui.bold(), Typeface.NORMAL);
            Ui.add(l, n, 4);
            int k = 0;
            for (Feed.Item i : x.feed.items) {
                if (i.audio.isEmpty() || ++k > 8) continue;
                String when = i.date > 0 ? new java.text.SimpleDateFormat("d MMM yyyy", Locale.getDefault()).format(new java.util.Date(i.date * 1000)) : "";
                Ui.add(l, Ui.item(a, i.title, when + (i.dur > 0 ? (when.isEmpty() ? "" : " · ") + Ui.time(i.dur) : ""), null), 6);
            }
            d[0] = Ui.sheet(a, x.feed.title, Ui.scroll(a, l), false);
            Guide.on(d[0], "podfeed");
        }, () -> { });
    }

    // ---------------------------------------------------------------- for learners (the PC's own list, in the app)
    private static Map<String, Object> list;

    private static synchronized Map<String, Object> list(MainActivity a) {
        if (list == null) {
            try (InputStream in = a.getResources().openRawResource(R.raw.pod_learners)) {
                ByteArrayOutputStream o = new ByteArrayOutputStream();
                byte[] b = new byte[8192];
                for (int n; (n = in.read(b)) > 0; ) o.write(b, 0, n);
                list = Json.obj(Json.parse(new String(o.toByteArray(), StandardCharsets.UTF_8)));
            } catch (IOException | RuntimeException e) { list = new HashMap<>(); }
        }
        return list;
    }

    private static List<Map<String, Object>> catalog(MainActivity a, String lang) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (Object o : Json.arr(list(a).get("shows"))) if (lang.equals(Json.obj(o).get("lang"))) out.add(Json.obj(o));
        return out;
    }

    private void learners() {
        asked++;
        res.removeAllViews();
        List<Map<String, Object>> all = catalog(a, lang);
        if (all.isEmpty()) { res.addView(Ui.hint(a, "There is no list for learners of " + com.batchmine.pocket.core.Lang.name(lang) + " yet. Search by name or topic, in " + com.batchmine.pocket.core.Lang.name(lang) + " or in English.")); return; }
        boolean old = lang.equals("la") || lang.equals("grc");
        for (Object o : Json.arr(list(a).get("levels"))) {
            Map<String, Object> lv = Json.obj(o);
            boolean head = false;
            for (Map<String, Object> s : all) {
                if (!Json.str(lv.get("k"), "").equals(s.get("level"))) continue;
                if (!head) { Ui.add(res, Kit.sectionHead(a, Json.str(lv.get("name"), "") + " · " + Json.str(lv.get(old ? "classical" : "cefr"), ""), null, null), 6); head = true; }
                Hit h = new Hit();
                h.title = Json.str(s.get("title"), ""); h.sub = Json.str(s.get("note"), "");
                h.feed = Json.str(s.get("feed"), "");
                for (String k : new String[]{"q", "match", "title"}) if (!Json.str(s.get(k), "").isEmpty()) h.names.add(Json.str(s.get(k), ""));
                row(h);
            }
        }
    }

    private Hit byName(Hit h) throws IOException {
        for (String c : new LinkedHashSet<>(Arrays.asList(country(lang), "us")))
            for (Hit x : search(h.names.get(0), c)) for (String n : h.names) if (plain(x.title).contains(plain(n))) return x;
        return null;
    }

    private static String plain(String s) { return Plain.of(s).replaceAll("[^\\p{L}\\p{N}]+", " ").trim(); }

    // ---------------------------------------------------------------- Apple's directory (no key needed)
    private static Map<String, Object> json(String url) throws IOException {
        try { return Json.obj(Json.parse(new String(WebRead.get(url, "application/json, */*").raw, StandardCharsets.UTF_8))); }
        catch (RuntimeException e) { throw new IOException("the answer could not be read"); }
    }

    private static List<Hit> rows(Map<String, Object> r) {
        List<Hit> out = new ArrayList<>();
        for (Object o : Json.arr(r.get("results"))) {
            Map<String, Object> m = Json.obj(o);
            Hit h = new Hit();
            h.feed = Json.str(m.get("feedUrl"), "");
            if (Feed.address(h.feed) == null) continue;
            h.title = Json.str(m.get("collectionName"), Json.str(m.get("trackName"), ""));
            String by = Json.str(m.get("artistName"), ""), genre = Json.str(m.get("primaryGenreName"), "");
            int n = (int) Json.num(m.get("trackCount"), 0);
            List<String> bits = new ArrayList<>();
            for (String s : new String[]{by.equals(h.title) ? "" : by, genre, n > 0 ? n + " episodes" : ""}) if (!s.isEmpty()) bits.add(s);
            h.sub = String.join(" · ", bits);
            h.image = Json.str(m.get("artworkUrl600"), Json.str(m.get("artworkUrl100"), ""));
            out.add(h);
        }
        return out;
    }

    private static List<Hit> search(String q, String country) throws IOException {
        return rows(json("https://itunes.apple.com/search?media=podcast&entity=podcast&limit=30&country=" + country + "&term=" + PcLink.enc(q.length() > 200 ? q.substring(0, 200) : q)));
    }

    private static List<Hit> top(String country) throws IOException {
        List<String> ids = new ArrayList<>();
        for (Object o : Json.arr(Json.obj(json("https://rss.applemarketingtools.com/api/v2/" + country + "/podcasts/top/50/podcasts.json").get("feed")).get("results"))) {
            String id = Json.str(Json.obj(o).get("id"), "");
            if (id.matches("\\d+")) ids.add(id);
        }
        return ids.isEmpty() ? new ArrayList<>() : rows(json("https://itunes.apple.com/lookup?entity=podcast&country=" + country + "&id=" + String.join(",", ids)));
    }
}
