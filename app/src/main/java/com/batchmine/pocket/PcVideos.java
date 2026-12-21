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
        String job() { return "v:" + Stream.safe(name).toLowerCase(Locale.ROOT); }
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

        /** The picture: the series' own cover, else a frame of the episode to go on with. */
        String[] pictures() { Item n = next(); return n.sid.isEmpty() ? new String[]{"poster:" + n.id} : new String[]{"cover:" + n.sid, "poster:" + n.id}; }
    }

    private static final Map<String, List<Object>> RAW = new HashMap<>();
    private static final Map<String, Long> ASKED = new HashMap<>();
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

    /** Whether ID is in the list the PC gave (true as well when it has not answered: nothing is known then). */
    static boolean has(String lang, String id) {
        if (offline || !asked(lang)) return true;
        for (Object o : raw(lang)) if (id.equals(Json.obj(o).get("id"))) return true;
        return false;
    }

    static boolean asked(String lang) { return ASKED.containsKey(lang); }

    /** Asks the PC for its list when the last answer is older than a minute (or NOW); CHANGED runs when there is something new to show. */
    static void refresh(String lang, boolean now, Runnable changed) {
        App app = App.get();
        PcLink pc = app.pc();
        Long at = ASKED.get(lang);
        if (pc == null || busy || (!now && at != null && System.currentTimeMillis() - at < 60000)) return;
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
                    RAW.put(lang, l);
                    app.bg(() -> { try { Files.write(file(lang).toPath(), js.getBytes(StandardCharsets.UTF_8)); } catch (IOException e) { app.report("the PC's video list was not kept", e); } });
                }
                if (first || other || was != offline) changed.run();
            });
        });
    }

    /** The PC's series of LANG with what is known here put in, the one you watched last first. */
    static List<Series> series(String lang) {
        App app = App.get();
        android.content.SharedPreferences sp = app.prefs();
        Map<String, File> here = new HashMap<>();
        File[] fs = app.videoDir().listFiles((d, n) -> Player.isVideo(n));
        if (fs != null) for (File f : fs) {
            String k = Player.videoName(f).toLowerCase(Locale.ROOT);
            File h = here.get(k);
            if (h == null || Stream.isStream(h)) here.put(k, f);
        }
        Map<String, Series> by = new LinkedHashMap<>();
        for (Object o : raw(lang)) {
            Item i = new Item(Json.obj(o));
            i.pos = Json.num(i.raw.get("pos"), 0);
            i.done = Json.bool(i.raw.get("done"), false);
            i.touched = Math.max((long) Json.num(i.raw.get("t"), 0), (long) (Json.num(i.raw.get("last"), 0) * 1000));
            i.here = here.get(Stream.safe(i.name).toLowerCase(Locale.ROOT));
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
