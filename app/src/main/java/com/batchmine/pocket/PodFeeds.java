package com.batchmine.pocket;

import com.batchmine.pocket.core.Feed;
import com.batchmine.pocket.core.Json;
import com.batchmine.pocket.core.PcLink;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The feeds of the podcasts (24 Dec 2026): with their addresses known, the phone looks for new episodes itself while the PC is off, and a
 * podcast can be followed or left here. The PC hears of it the next time it answers. Both name a podcast and an episode alike (Feed.id), so
 * where you stopped and what you heard stay together.
 */
final class PodFeeds {
    private PodFeeds() { }

    private static final int EPISODES = 150;
    private static final long FRESH = 3L * 3600000;

    private static File file(String lang) { return new File(App.get().dir("pclists"), "podfeeds_" + lang + ".json"); }

    /** {show: {url, title, author, image, t: when the phone last read it, wait: the PC does not know of it yet, gone: left here, the PC does not know yet}} */
    private static synchronized Map<String, Object> read(String lang) {
        try { return Json.obj(Json.parse(new String(Files.readAllBytes(file(lang).toPath()), StandardCharsets.UTF_8))); }
        catch (IOException | RuntimeException e) { return new LinkedHashMap<>(); }
    }

    private interface Change { void on(Map<String, Object> feeds); }

    private static synchronized void change(String lang, Change c) {
        Map<String, Object> m = read(lang);
        String was = Json.write(m);
        c.on(m);
        String js = Json.write(m);
        if (js.equals(was)) return;
        try { Files.write(file(lang).toPath(), js.getBytes(StandardCharsets.UTF_8)); } catch (IOException e) { App.get().report("the podcasts you follow were not written down", e); }
    }

    static boolean any(String lang) { return !read(lang).isEmpty(); }

    /** The address of the picture of SHOW, "" when it is not known. */
    static String image(String show) {
        for (String l : App.get().usedLangs()) { String s = Json.str(Json.obj(read(l).get(show)).get("image"), ""); if (!s.isEmpty()) return s; }
        return "";
    }

    /** What SHOWS (a list as the PC sends it) becomes with what was followed and left here since. */
    static List<Object> with(String lang, List<Object> shows, List<Object> before) {
        Map<String, Object> feeds = read(lang);
        List<Object> out = new ArrayList<>();
        Set<String> has = new HashSet<>();
        for (Object o : shows) has.add(Json.str(Json.obj(o).get("show"), ""));
        for (Object o : before) {
            String id = Json.str(Json.obj(o).get("show"), "");
            if (!has.contains(id) && Json.bool(Json.obj(feeds.get(id)).get("wait"), false)) out.add(o);
        }
        for (Object o : shows) if (!Json.bool(Json.obj(feeds.get(Json.str(Json.obj(o).get("show"), ""))).get("gone"), false)) out.add(o);
        return out;
    }

    // ---------------------------------------------------------------- with the PC
    /** Tells the PC what was followed and left here. */
    static void tell(PcLink pc, String lang) throws IOException {
        for (Map.Entry<String, Object> e : read(lang).entrySet()) {
            Map<String, Object> f = Json.obj(e.getValue()), b = new LinkedHashMap<>();
            String id = e.getKey();
            boolean gone = Json.bool(f.get("gone"), false);
            if (!gone && !Json.bool(f.get("wait"), false)) continue;
            try {
                if (gone) { b.put("id", id); pc.post("/api/podcast/unsubscribe", b, 30000); }
                else {
                    b.put("url", f.get("url")); b.put("lang", lang);
                    String pcs = Json.str(pc.post("/api/podcast/subscribe", b, 60000).get("id"), id);
                    b.clear();
                    b.put("id", pcs); b.put("lang", lang);                  // (kept under the language you follow it in, whatever its feed says)
                    pc.post("/api/podcast/set", b, 15000);
                }
            } catch (java.net.SocketException | java.net.SocketTimeoutException x) { throw x; }
            catch (IOException x) {                                      // the PC could not read this feed, or knows it no more: the others go on
                if (!gone) { android.util.Log.w("Glossa", "the PC did not take a podcast", x); continue; }
            }
            change(lang, m -> { if (gone) m.remove(id); else if (m.get(id) != null) Json.obj(m.get(id)).remove("wait"); });
        }
    }

    /** The addresses of the PC's podcasts, so that the phone can read them itself. */
    static void learn(PcLink pc, String lang, List<Object> shows) {
        Map<String, Object> have = read(lang);
        Set<String> want = new HashSet<>();
        for (Object o : shows) { Map<String, Object> s = Json.obj(o); if ("feed".equals(Json.str(s.get("src"), Json.bool(s.get("local"), false) ? "" : "feed"))) want.add(Json.str(s.get("show"), "")); }
        if (have.keySet().containsAll(want) && want.containsAll(have.keySet())) return;
        Map<String, Object> url = new LinkedHashMap<>();
        if (!have.keySet().containsAll(want)) try {
            for (Object o : Json.arr(pc.get("/api/podcast/list", 30000).get("shows"))) { Map<String, Object> s = Json.obj(o); if (Feed.address(Json.str(s.get("url"), "")) != null) url.put(Json.str(s.get("id"), ""), s); }
        } catch (IOException | RuntimeException e) { return; }
        change(lang, m -> {
            m.entrySet().removeIf(e -> !want.contains(e.getKey()) && !Json.bool(Json.obj(e.getValue()).get("wait"), false) && !Json.bool(Json.obj(e.getValue()).get("gone"), false));      // left on the PC
            for (String id : want) if (!m.containsKey(id)) {
                Map<String, Object> s = Json.obj(url.get(id)), f = new LinkedHashMap<>();
                for (String k : new String[]{"url", "title", "author", "image"}) f.put(k, Json.str(s.get(k), ""));
                m.put(id, f);
            }
        });
    }

    // ---------------------------------------------------------------- without it
    static Feed fetch(String url) throws IOException {
        WebRead.Got g = WebRead.get(url, "application/rss+xml, application/atom+xml, application/xml, text/xml, */*");
        return Feed.parse(g.raw, g.type);
    }

    /** SHOWS with the new episodes of their feeds, those read longer than three hours ago (or all: NOW). */
    static List<Object> refresh(String lang, List<Object> shows, boolean now) {
        Map<String, Object> feeds = read(lang);
        List<Object> out = new ArrayList<>();
        boolean dead = false;
        for (Object o : shows) {
            Map<String, Object> s = Json.obj(o), f = Json.obj(feeds.get(Json.str(s.get("show"), "")));
            String url = Json.str(f.get("url"), "");
            if (dead || url.isEmpty() || !now && System.currentTimeMillis() - (long) Json.num(f.get("t"), 0) < FRESH) { out.add(o); continue; }
            try {
                out.add(show(Json.str(s.get("show"), ""), fetch(url), s));
                change(lang, m -> { Object x = m.get(Json.str(s.get("show"), "")); if (x != null) Json.obj(x).put("t", (double) System.currentTimeMillis()); });
            } catch (java.net.UnknownHostException e) { out.add(o); dead = true; }              // no internet at all
            catch (IOException | RuntimeException e) { out.add(o); }                             // this one not now
        }
        return out;
    }

    /** One podcast as the PC would send it; what WAS known of its episodes (their files on the PC, where you stopped) stays. */
    static Map<String, Object> show(String id, Feed f, Map<String, Object> was) {
        Map<String, Object> s = new LinkedHashMap<>(was), old = new LinkedHashMap<>();
        for (Object o : Json.arr(was.get("episodes"))) old.put(Json.str(Json.obj(o).get("ep"), ""), o);
        List<Object> eps = new ArrayList<>();
        for (Feed.Item i : f.items) {
            if (i.audio.isEmpty() || eps.size() >= EPISODES) continue;
            String ep = Feed.id(i.guid);
            Object had = old.remove(ep);
            if (had != null) { eps.add(had); continue; }
            Map<String, Object> e = new LinkedHashMap<>();
            e.put("ep", ep); e.put("title", i.title.isEmpty() ? "(no title)" : i.title); e.put("date", (double) i.date); e.put("dur", i.dur);
            e.put("pos", 0d); e.put("done", false); e.put("t", 0d); e.put("url", i.audio); e.put("size", (double) i.size);
            eps.add(e);
        }
        if (eps.isEmpty()) return s;
        for (Object o : old.values()) if (eps.size() < EPISODES || !Json.str(Json.obj(o).get("id"), "").isEmpty()) eps.add(o);        // (not in the feed any more)
        eps.sort((a, b) -> Double.compare(Json.num(Json.obj(b).get("date"), 0), Json.num(Json.obj(a).get("date"), 0)));
        s.put("show", id); s.put("src", "feed"); s.put("local", false);
        if (Json.str(s.get("title"), "").isEmpty()) s.put("title", f.title);
        if (Json.str(s.get("author"), "").isEmpty()) s.put("author", f.author);
        s.put("episodes", eps);
        return s;
    }

    /** A feed that is about to be followed. */
    static final class Found { String id, url, image; Feed feed; }

    /** Reads the feed at URL (IMAGE: a picture a directory gave, smaller than the feed's own). */
    static Found look(String url, String image) throws IOException {
        Found x = new Found();
        x.url = Feed.address(url);
        if (x.url == null) throw new IOException("That is not a web address (it should start with https://).");
        x.feed = fetch(x.url);
        String moved = Feed.address(x.feed.moved);
        if (moved != null) x.url = moved;                                 // (as the PC does, so both call it the same)
        x.id = Feed.id(x.url);
        x.image = !image.isEmpty() ? image : x.feed.image;
        for (Feed.Item i : x.feed.items) if (!i.audio.isEmpty()) return x;
        throw new IOException("There are no episodes in this feed.");
    }

    static void follow(String lang, Found x) {
        Map<String, Object> f = new LinkedHashMap<>();
        f.put("url", x.url); f.put("title", x.feed.title); f.put("author", x.feed.author); f.put("image", x.image);
        f.put("t", (double) System.currentTimeMillis()); f.put("wait", true);
        change(lang, m -> m.put(x.id, f));
    }

    static void leave(String lang, String show) {
        change(lang, m -> {
            Map<String, Object> f = Json.obj(m.get(show));
            if (Json.bool(f.get("wait"), false)) m.remove(show);
            else { Map<String, Object> g = new LinkedHashMap<>(f); g.put("gone", true); m.put(show, g); }
        });
    }
}
