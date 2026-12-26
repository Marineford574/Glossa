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
        final long size;
        double pos;
        boolean done;
        long touched;                                 // when you last watched it (ms), 0 = never
        File here;                                    // its file on the phone (a copy, or the small link of a streamed one), or null
        boolean copy;                                 // it plays without the PC

        Item(Map<String, Object> raw) {
            this.raw = raw;
            id = Json.str(raw.get("id"), ""); name = Json.str(raw.get("name"), "?"); title = Json.str(raw.get("title"), ""); sid = Json.str(raw.get("sid"), "");
            ep = Shows.of(name);
            size = (long) Json.num(raw.get("size"), 0);
        }

        String label() { return ep.episode >= 0 ? ep.longLabel().replace("Season ", "S").replace(" · Episode ", " · Ep ") : title.isEmpty() ? Shows.pretty(name) : title; }
        String subject() { return ep.episode >= 0 && !title.isEmpty() ? label() + " · " + title : label(); }
        int subs() { return Json.arr(raw.get("subs")).size(); }
        String job() { return Stream.jobId(raw); }
    }

    static final class Series {
        final String key, name;
        final List<Item> eps = new ArrayList<>();
        Series(String key, String name) { this.key = key; this.name = name; }

        long touched() { long t = 0; for (Item i : eps) t = Math.max(t, i.touched); return t; }
        int done() { int n = 0; for (Item i : eps) if (i.done) n++; return n; }
        int copies() { int n = 0; for (Item i : eps) if (i.copy) n++; return n; }

        /** The one to go on with: left in the middle last, else the first not watched after the last watched one. */
        Item next() {
            Item mid = null;
            for (Item i : eps) if (!i.done && i.pos > 5 && (mid == null || i.touched > mid.touched)) mid = i;
            int last = -1;
            for (int k = 0; k < eps.size(); k++) if (eps.get(k).done) last = k;
            if (mid != null) return mid;
            for (int k = last + 1; k < eps.size(); k++) if (!eps.get(k).done) return eps.get(k);
            for (Item i : eps) if (!i.done) return i;
            return eps.get(0);
        }

        /** The next N not finished and not on the phone yet, from the one to go on with. */
        List<Item> toCopy(int n) {
            List<Item> out = new ArrayList<>();
            for (int k = Math.max(0, eps.indexOf(next())); k < eps.size() && out.size() < n; k++) if (!eps.get(k).copy && !eps.get(k).done) out.add(eps.get(k));
            return out;
        }

        /** The picture: the one you chose, the series' own cover, else a frame of the episode to go on with. */
        String[] pictures() { Item n = next(); String own = "own:" + OwnCover.series(name); return n.sid.isEmpty() ? new String[]{own, "poster:" + n.id} : new String[]{own, "cover:" + n.sid, "poster:" + n.id}; }
    }

    static final Map<String, List<Object>> RAW = new HashMap<>();
    static final Map<String, Long> ASKED = new HashMap<>();
    private static boolean busy;
    /** The PC did not answer the last time it was asked. */
    static boolean offline;

    private static File file(String lang) { return new File(App.get().dir("pclists"), "videos_" + lang + ".json"); }

    private static List<Object> raw(String lang) {
        List<Object> l = RAW.get(lang);
        if (l == null) {
            try { l = Json.arr(Json.parse(new String(Files.readAllBytes(file(lang).toPath()), StandardCharsets.UTF_8))); }
            catch (IOException | RuntimeException e) { l = new ArrayList<>(); }
            RAW.put(lang, l);
        }
        return l;
    }

    /** The PC's list of LANG as it was kept. */
    static List<Object> list(String lang) { return raw(lang); }

    /** Asks the PC for its list of LANG now, off the screen's thread. */
    static List<Object> fetch(PcLink pc, String lang) throws IOException {
        List<Object> l = Json.arr(pc.get("/api/pocket/videos?lang=" + PcLink.enc(lang), 60000).get("videos"));
        Files.write(file(lang).toPath(), Json.write(l).getBytes(StandardCharsets.UTF_8));
        App.get().post(() -> { RAW.put(lang, l); ASKED.put(lang, System.currentTimeMillis()); });
        return l;
    }

    /** Whether a video of the list has no lines yet. */
    static boolean bare(String lang) {
        for (Object o : raw(lang)) if (Json.arr(Json.obj(o).get("subs")).isEmpty()) return true;
        return false;
    }

    /** Whether ID is in the list the PC gave (true as well when it has not answered: nothing is known then). */
    static boolean has(String lang, String id) {
        if (offline || !asked(lang)) return true;
        for (Object o : raw(lang)) if (id.equals(Json.obj(o).get("id"))) return true;
        return false;
    }

    /** Whether several videos of the PC's list are called NAME ("01.mkv" of two series). */
    static boolean twice(String lang, String name) {
        int n = 0;
        for (Object o : raw(lang)) if (Stream.safe(Json.str(Json.obj(o).get("name"), "")).equalsIgnoreCase(name)) n++;
        return n > 1;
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
            String js = got == null ? "" : Json.write(got);
            List<Object> l = got;
            app.post(() -> {
                boolean first = !ASKED.containsKey(lang), was = offline;
                busy = false;
                offline = l == null;
                ASKED.put(lang, System.currentTimeMillis());
                boolean other = l != null && !js.equals(Json.write(raw(lang)));
                if (other) {
                    List<Object> had = raw(lang);
                    RAW.put(lang, l);
                    Ready.videos(lang, had, l);
                    app.bg(() -> { try { Files.write(file(lang).toPath(), js.getBytes(StandardCharsets.UTF_8)); } catch (IOException e) { app.report("the PC's video list was not kept", e); } });
                }
                if (first || other || now || was != offline) changed.run();
            });
        });
        return true;
    }

    /** The PC's series of LANG with what is known here put in, the one you watched last first. */
    static List<Series> series(String lang) {
        App app = App.get();
        android.content.SharedPreferences sp = app.prefs();
        // by the PC's id; one without an id, or with one the PC does not list any more (the file was moved there), by its name
        Map<String, File> here = new HashMap<>(), named = new HashMap<>();
        java.util.Set<String> ids = new java.util.HashSet<>();
        Map<String, Integer> names = new HashMap<>();
        for (Object o : raw(lang)) { Map<String, Object> m = Json.obj(o); ids.add(Json.str(m.get("id"), "")); names.merge(Stream.safe(Json.str(m.get("name"), "")).toLowerCase(Locale.ROOT), 1, Integer::sum); }
        for (File f : Vids.all()) {
            String id = Vids.idOf(f), k = ids.contains(id) ? id : Player.videoName(f).toLowerCase(Locale.ROOT);
            Map<String, File> to = ids.contains(id) ? here : named;
            File h = to.get(k);
            if (h == null || Stream.isStream(h)) to.put(k, f);
        }
        Map<String, Series> by = new LinkedHashMap<>();
        for (Object o : raw(lang)) {
            Item i = new Item(Json.obj(o));
            i.pos = Json.num(i.raw.get("pos"), 0);
            i.done = Json.bool(i.raw.get("done"), false);
            i.touched = Math.max((long) Json.num(i.raw.get("t"), 0), (long) (Json.num(i.raw.get("last"), 0) * 1000));
            i.here = here.get(i.id);
            if (i.here == null) {
                String k = Stream.safe(i.name).toLowerCase(Locale.ROOT);
                File f = named.get(k);
                if (f != null && (names.getOrDefault(k, 1) == 1 || !Vids.isLink(f) && f.length() == i.size)) i.here = f;
            }
            if (i.here != null) {
                i.copy = !Stream.isStream(i.here);
                String n = i.here.getName();
                long t = sp.getLong("vpost_" + n, 0);
                if (t > (long) Json.num(i.raw.get("t"), 0)) { i.pos = sp.getFloat("vpos_" + n, 0); i.touched = Math.max(i.touched, t); i.done = sp.getBoolean("vdone_" + n, i.done); }
                else if (sp.getBoolean("vdone_" + n, false)) i.done = true;
            }
            String show = Json.str(i.raw.get("show"), ""), dir = Json.str(i.raw.get("series"), "");
            String name = !show.isEmpty() ? show : !i.ep.show.isEmpty() ? i.ep.show : !dir.isEmpty() ? Shows.pretty(dir) : Shows.pretty(i.name);
            String key = !i.sid.isEmpty() ? i.sid : Shows.key(name);
            by.computeIfAbsent(key, k -> new Series(k, name)).eps.add(i);
        }
        List<Series> out = new ArrayList<>(by.values());
        for (Series s : out) s.eps.sort((a, b) -> a.ep.order() != b.ep.order() ? Long.compare(a.ep.order(), b.ep.order()) : a.name.compareToIgnoreCase(b.name));
        out.sort((a, b) -> a.touched() != b.touched() ? Long.compare(b.touched(), a.touched()) : a.name.compareToIgnoreCase(b.name));
        return out;
    }
}
