package com.batchmine.pocket;

import com.batchmine.pocket.core.Json;
import com.batchmine.pocket.core.PcLink;
import com.batchmine.pocket.core.Shows;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** The videos of the PC as Watch shows them (21 Dec 2026): the list is kept on the phone, so the page is there at once and also with the PC off. */
final class PcVideos {
    private PcVideos() { }

    /** One video of the PC, with where you are in it (here or there, whichever was later). */
    static final class Item {
        final Map<String, Object> raw;
        final String id, name, title, sid;
        final Shows.Ep ep;
        final PcShows.Place place;                    // where it stands on the PC's Watch page, null: not said
        final long size;
        double pos;
        boolean done;
        long touched;                                 // when you last watched it (ms), 0 = never
        File here;                                    // its file on the phone (a copy, or the small link of a streamed one), or null
        boolean copy;                                 // it plays without the PC

        Item(Known k, PcShows.Place at) {
            raw = k.raw; id = k.id; name = k.name; sid = k.sid; size = k.size; place = at;
            ep = at == null ? k.ep : at.ep(k.ep);
            title = at == null || at.title.isEmpty() ? k.title : at.title;
        }

        boolean before() { return place != null && place.before; }
        private String season() { return place == null ? "" : place.season.label; }

        String label() { return ep.episode >= 0 && !season().isEmpty() ? place.season.brief() + " · Ep " + ep.episode : ep.episode >= 0 ? ep.longLabel().replace("Season ", "S").replace(" · Episode ", " · Ep ") : title.isEmpty() ? Shows.pretty(name) : title; }
        String subject() { return ep.episode >= 0 && !title.isEmpty() ? label() + " · " + title : label(); }
        int subs() { return Json.arr(raw.get("subs")).size(); }
        String job() { return Stream.jobId(raw); }
    }

    /** What does not change about a video of the PC's list: worked out once for a list and not each time a page is drawn (26 Dec 2026). */
    private static final class Known {
        final Map<String, Object> raw;
        final String id, name, title, sid, safe, key, show;
        final Shows.Ep ep;
        final long size;

        Known(Map<String, Object> raw) {
            this.raw = raw;
            id = Json.str(raw.get("id"), ""); name = Json.str(raw.get("name"), "?"); title = Json.str(raw.get("title"), ""); sid = Json.str(raw.get("sid"), "");
            ep = Shows.of(name);
            size = (long) Json.num(raw.get("size"), 0);
            safe = Stream.safe(Json.str(raw.get("name"), "")).toLowerCase(Locale.ROOT);
            String s = Json.str(raw.get("show"), ""), dir = Json.str(raw.get("series"), "");
            show = !s.isEmpty() ? s : !ep.show.isEmpty() ? ep.show : !dir.isEmpty() ? Shows.pretty(dir) : Shows.pretty(name);
            key = !sid.isEmpty() ? sid : Shows.key(show);
        }
    }

    /** A list of the PC with what is known of its videos, those of a series in their order. */
    private static final class Listed {
        final List<Object> raw;
        final List<Known> videos = new ArrayList<>();
        final java.util.Set<String> ids = new java.util.HashSet<>();
        final Map<String, Integer> names = new HashMap<>();
        /** The name of a series is that of its first video as the PC lists them. */
        final Map<String, String> shows = new LinkedHashMap<>();

        Listed(List<Object> raw) {
            this.raw = raw;
            for (Object o : raw) {
                Known k = new Known(Json.obj(o));
                videos.add(k);
                ids.add(k.id);
                names.merge(k.safe, 1, Integer::sum);
                shows.putIfAbsent(k.key, k.show);
            }
            videos.sort((a, b) -> a.ep.order() != b.ep.order() ? Long.compare(a.ep.order(), b.ep.order()) : a.name.compareToIgnoreCase(b.name));
        }
    }

    static final class Series {
        final String key, name;
        final PcShows.Show show;                       // the PC's own entry with its seasons, null: not said
        final List<Item> eps = new ArrayList<>();
        Series(String key, String name, PcShows.Show show) { this.key = key; this.name = name; this.show = show; }

        /** Several seasons under one name. */
        boolean seasons() { return show != null && show.seasons.size() > 1; }

        /** Only season AT of it, as a series of its own. */
        Series only(int at) {
            Series s = new Series(key + "/" + at, name + " · " + show.seasons.get(at).label, show);
            for (Item i : eps) if (i.place != null && i.place.season.at == at) s.eps.add(i);
            return s;
        }

        /** The name its folder has in the PC's list: what the phone keeps for a season (details, cover) is under it. */
        String folder(Item i) { String s = Json.str(i.raw.get("show"), ""); return s.isEmpty() ? name : s; }

        long touched() { long t = 0; for (Item i : eps) t = Math.max(t, i.touched); return t; }
        int done() { int n = 0; for (Item i : eps) if (i.done && !i.before()) n++; return n; }
        /** How many count: not those before the one you began with. */
        int total() { int n = 0; for (Item i : eps) if (!i.before()) n++; return n == 0 ? eps.size() : n; }
        boolean finished() { return show != null && show.completed || done() >= total(); }
        int copies() { int n = 0; for (Item i : eps) if (i.copy) n++; return n; }

        /** The one to go on with: left in the middle last, else the first not watched after the last watched one. */
        Item next() {
            Item mid = null;
            for (Item i : eps) if (!i.done && i.pos > 5 && (mid == null || i.touched > mid.touched)) mid = i;
            int last = -1;
            for (int k = 0; k < eps.size(); k++) if (eps.get(k).done) last = k;
            if (mid != null) return mid;
            for (int k = last + 1; k < eps.size(); k++) if (!eps.get(k).done && !eps.get(k).before()) return eps.get(k);
            for (Item i : eps) if (!i.done && !i.before()) return i;
            return eps.get(0);
        }

        /** The next N not finished and not on the phone yet, from the one to go on with. */
        List<Item> toCopy(int n) {
            List<Item> out = new ArrayList<>();
            for (int k = Math.max(0, eps.indexOf(next())); k < eps.size() && out.size() < n; k++) if (!eps.get(k).copy && !eps.get(k).done) out.add(eps.get(k));
            return out;
        }

        /** The picture: the one you chose, the series' own cover, else a frame of the episode to go on with. */
        String[] pictures() { return pictures(next(), "tall", "card", "wide"); }

        /** The same for a wide place. */
        String[] broad() { return pictures(next(), "card", "wide", "tall"); }

        /** A moment of episode I, else a picture of the series. */
        String[] frame(Item i) {
            List<String> out = new ArrayList<>(java.util.Arrays.asList(pictures(i, "card", "wide", "tall")));
            java.util.Collections.rotate(out, 1);
            return out.toArray(new String[0]);
        }

        String[] pictures(Item n, String... kinds) {
            List<String> out = new ArrayList<>();
            out.add("own:" + OwnCover.series(folder(n)));                  // yours for this season, else for the whole
            out.add("own:" + OwnCover.series(show == null ? name : show.name));
            if (n.place != null) out.addAll(n.place.season.pics(kinds));
            else if (!n.sid.isEmpty()) out.add("cover:" + n.sid);
            out.add("poster:" + n.id);
            return out.toArray(new String[0]);
        }
    }

    private static final Map<String, Listed> LISTS = new HashMap<>();
    static final Map<String, Long> ASKED = new HashMap<>();
    static void forgetForTest() { synchronized (LISTS) { LISTS.clear(); } ASKED.clear(); SHOWS_AT.clear(); PcShows.forgetForTest(); }
    private static boolean busy;
    /** The PC did not answer the last time it was asked. */
    static boolean offline;

    private static File file(String lang) { return new File(App.get().dir("pclists"), "videos_" + lang + ".json"); }

    private static Listed listed(String lang) {
        synchronized (LISTS) {
            Listed l = LISTS.get(lang);
            if (l == null) {
                List<Object> raw;
                try { raw = Json.arr(Json.parse(new String(Files.readAllBytes(file(lang).toPath()), StandardCharsets.UTF_8))); }
                catch (IOException | RuntimeException e) { raw = new ArrayList<>(); }
                LISTS.put(lang, l = new Listed(raw));
            }
            return l;
        }
    }

    /** The PC's list of LANG as it was kept. */
    static List<Object> list(String lang) { return listed(lang).raw; }

    /** Asks the PC for its list of LANG now, off the screen's thread. */
    static List<Object> fetch(PcLink pc, String lang) throws IOException {
        List<Object> l = Json.arr(pc.get("/api/pocket/videos?lang=" + PcLink.enc(lang), 60000).get("videos"));
        Files.write(file(lang).toPath(), Json.write(l).getBytes(StandardCharsets.UTF_8));
        Listed is = new Listed(l);
        App.get().post(() -> { synchronized (LISTS) { LISTS.put(lang, is); } ASKED.put(lang, System.currentTimeMillis()); });
        return l;
    }

    /** Whether a video of the list has no lines yet. */
    static boolean bare(String lang) {
        for (Object o : list(lang)) if (Json.arr(Json.obj(o).get("subs")).isEmpty()) return true;
        return false;
    }

    /** Whether ID is in the list the PC gave (true as well when it has not answered: nothing is known then). */
    static boolean has(String lang, String id) {
        if (offline || !asked(lang)) return true;
        return listed(lang).ids.contains(id);
    }

    /** Whether several videos of the PC's list are called NAME ("01.mkv" of two series). */
    static boolean twice(String lang, String name) {
        return listed(lang).names.getOrDefault(name.toLowerCase(Locale.ROOT), 0) > 1;
    }

    static boolean asked(String lang) { return ASKED.containsKey(lang); }

    /** Asks the PC for its list when the last answer is older than a minute (or NOW); CHANGED runs when there is something new to show (or NOW). -> false: nothing was asked. */
    static boolean refresh(String lang, boolean now, Runnable changed) {
        App app = App.get();
        PcLink pc = app.pc();
        Long at = ASKED.get(lang);
        if (pc == null || busy || (!now && at != null && System.currentTimeMillis() - at < 60000)) return false;
        busy = true;
        app.bg(() -> {
            List<Object> got = null;
            try { got = Json.arr(pc.get("/api/pocket/videos?lang=" + PcLink.enc(lang), 60000).get("videos")); } catch (IOException ignored) { }
            // Compared, taken apart and kept here, off the screen's thread: the list of a big library is a megabyte.
            Listed is = null;
            if (got != null) {
                String js = Json.write(got);
                if (!js.equals(Json.write(listed(lang).raw))) {
                    is = new Listed(got);
                    try { Files.write(file(lang).toPath(), js.getBytes(StandardCharsets.UTF_8)); } catch (IOException e) { app.report("the PC's video list was not kept", e); }
                }
            }
            boolean arranged = got != null && shows(pc, lang, now || is != null);
            Listed l = is;
            boolean none = got == null;
            app.post(() -> {
                boolean first = !ASKED.containsKey(lang), was = offline, other = l != null || arranged;
                busy = false;
                offline = none;
                ASKED.put(lang, System.currentTimeMillis());
                if (l != null) {
                    List<Object> had = list(lang);
                    synchronized (LISTS) { LISTS.put(lang, l); }
                    PcPics.drop(had, l.raw);
                    Ready.videos(lang, had, l.raw);
                }
                if (first || other || now || was != offline) changed.run();
            });
        });
        return true;
    }

    private static final Map<String, Long> SHOWS_AT = new java.util.concurrent.ConcurrentHashMap<>();

    /** Asks how the PC's Watch page has its series: when the videos changed or NOW, else every ten minutes. -> whether that changed. */
    private static boolean shows(PcLink pc, String lang, boolean now) {
        Long at = SHOWS_AT.get(lang);
        if (!now && at != null && System.currentTimeMillis() - at < 10 * 60000L) return false;
        try {
            Map<String, Object> r = pc.get("/api/pocket/shows?lang=" + PcLink.enc(lang), 90000);
            SHOWS_AT.put(lang, System.currentTimeMillis());
            return r.get("shows") instanceof List && PcShows.take(lang, Json.arr(r.get("shows")));
        } catch (IOException e) {                                       // an older Glossa on the PC: the folders are the series, as before
            SHOWS_AT.put(lang, System.currentTimeMillis());
            return false;
        }
    }

    /** The PC's series of LANG with what is known here put in, the one you watched last first. */
    static List<Series> series(String lang) {
        App app = App.get();
        android.content.SharedPreferences sp = app.prefs();
        Listed l = listed(lang);
        // by the PC's id; one without an id, or with one the PC does not list any more (the file was moved there), by its name
        Map<String, File> here = new HashMap<>(), named = new HashMap<>();
        for (File f : Vids.all()) {
            String id = Vids.idOf(f);
            boolean known = l.ids.contains(id);
            String k = known ? id : Player.videoName(f).toLowerCase(Locale.ROOT);
            Map<String, File> to = known ? here : named;
            File h = to.get(k);
            if (h == null || Stream.isStream(h)) to.put(k, f);
        }
        PcShows.All pcs = PcShows.of(lang);
        Map<String, Series> by = new LinkedHashMap<>();
        for (Known v : l.videos) {
            PcShows.Place at = pcs.places.get(v.id);
            Item i = new Item(v, at);
            i.pos = Json.num(i.raw.get("pos"), 0);
            i.done = Json.bool(i.raw.get("done"), false);
            i.touched = Math.max((long) Json.num(i.raw.get("t"), 0), (long) (Json.num(i.raw.get("last"), 0) * 1000));
            i.here = here.get(i.id);
            if (i.here == null) {
                File f = named.get(v.safe);
                if (f != null && (l.names.getOrDefault(v.safe, 1) == 1 || !Vids.isLink(f) && f.length() == i.size)) i.here = f;
            }
            if (i.here != null) {
                i.copy = !Stream.isStream(i.here);
                String n = i.here.getName();
                long t = sp.getLong("vpost_" + n, 0);
                if (t > (long) Json.num(i.raw.get("t"), 0)) { i.pos = sp.getFloat("vpos_" + n, 0); i.touched = Math.max(i.touched, t); i.done = sp.getBoolean("vdone_" + n, i.done); }
                else if (sp.getBoolean("vdone_" + n, false)) i.done = true;
            }
            PcShows.Show sh = at != null ? at.season.show : pcs.seasons.containsKey(v.sid) ? pcs.seasons.get(v.sid).show : null;
            Series s = by.get(sh != null ? sh.id : v.key);
            if (s == null) by.put(sh != null ? sh.id : v.key, s = new Series(sh != null ? sh.id : v.key, sh != null ? sh.name : l.shows.get(v.key), sh));
            s.eps.add(i);
        }
        for (Series s : by.values()) if (s.show != null)               // in the PC's order; one it has not placed yet comes last
            s.eps.sort(java.util.Comparator.comparingLong(i -> i.place == null ? Long.MAX_VALUE : i.place.season.at * 1000000L + i.place.at));
        List<Series> out = new ArrayList<>(by.values());
        out.sort((a, b) -> a.touched() != b.touched() ? Long.compare(b.touched(), a.touched()) : a.name.compareToIgnoreCase(b.name));
        return out;
    }
}
