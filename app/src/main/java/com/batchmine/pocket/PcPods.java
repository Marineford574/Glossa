package com.batchmine.pocket;

import android.app.Activity;
import android.content.SharedPreferences;
import android.net.Uri;

import com.batchmine.pocket.core.Json;
import com.batchmine.pocket.core.PcLink;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The PC's podcasts on the phone (21 Dec 2026): the shows it is subscribed to and the condensed audio of its series. The list is kept, so it is
 * there at once and with the PC off. An episode plays from the PC or from its own address, or is copied: the PC makes the sound small first
 * (Settings → Watching and reading says how small); with the PC off the episode comes from its own address, as it is.
 * A copied episode is a sound file in the "audio" folder and the same small link file as a streamed one, which then points to it: where you
 * were, the transcript and the marks stay with it when it is copied or taken off again.
 */
final class PcPods {
    private PcPods() { }

    static final int[] KBS = {24, 32, 48, 0};                         // 0: as it is
    static final String[] KB_NAMES = {"Smallest (about 11 MB an hour)", "Small (about 14 MB an hour)", "Good (about 22 MB an hour)", "As it is on the PC or in the feed"};

    static final class Ep {
        final Map<String, Object> raw;
        final Show show;
        final String key, id, url, title, name;
        final long date;
        double pos, dur;
        boolean done, copy;
        long touched, size;                           // size: of the copy when there is one
        File here;                                    // the small link file, or null

        Ep(Map<String, Object> raw, Show show) {
            this.raw = raw; this.show = show;
            id = Json.str(raw.get("id"), ""); url = Json.str(raw.get("url"), ""); title = Json.str(raw.get("title"), "?");
            key = show.id + "/" + Json.str(raw.get("ep"), "");
            date = (long) Json.num(raw.get("date"), 0);
            String n = Json.str(raw.get("name"), "");
            if (n.isEmpty()) {
                String ext = url.replaceAll("[?#].*$", "").replaceAll("^.*(\\.[A-Za-z0-9]{2,4})$", "$1");
                n = (show.title + " - " + (title.length() > 90 ? title.substring(0, 90) : title)).replaceAll("\\s+", " ").trim() + (ext.startsWith(".") ? ext : ".mp3");
            }
            name = Stream.safe(n);
            pos = Json.num(raw.get("pos"), 0); dur = Json.num(raw.get("dur"), 0); done = Json.bool(raw.get("done"), false);
            touched = (long) Json.num(raw.get("t"), 0);
            size = (long) Json.num(raw.get("size"), 0);
        }

        String job() { return "p:" + key; }
        boolean lines() { return !Json.arr(raw.get("subs")).isEmpty() || (here != null && !Player.subsOf(here).isEmpty()); }
        boolean started() { return !done && pos > 5; }

        /** The item Stream plays. */
        Map<String, Object> item() {
            Map<String, Object> m = new LinkedHashMap<>(raw);
            m.put("name", name);
            m.put("series", show.title);
            return m;
        }
    }

    static final class Show {
        final String id, title, author, src;
        final List<Ep> eps = new ArrayList<>();                       // newest first; the condensed audio of a series from the first episode on

        Show(Map<String, Object> raw) {
            id = Json.str(raw.get("show"), ""); title = Json.str(raw.get("title"), "?"); author = Json.str(raw.get("author"), "");
            src = Json.str(raw.get("src"), Json.bool(raw.get("local"), false) ? "folder" : "feed");
        }

        boolean series() { return src.equals("series"); }
        long touched() { long t = 0; for (Ep e : eps) t = Math.max(t, e.touched); return t; }
        int copies() { int n = 0; for (Ep e : eps) if (e.copy) n++; return n; }
        int fresh() { int n = 0; for (Ep e : eps) if (!e.done && !e.started()) n++; return n; }

        /** The one to go on with: left in the middle last, else the newest not heard (of a series: the one after the last heard). */
        Ep next() {
            Ep mid = null;
            int last = -1;
            for (int k = 0; k < eps.size(); k++) {
                Ep e = eps.get(k);
                if (e.started() && (mid == null || e.touched > mid.touched)) mid = e;
                if (e.done) last = k;
            }
            if (mid != null) return mid;
            if (series()) for (int k = last + 1; k < eps.size(); k++) if (!eps.get(k).done) return eps.get(k);
            for (Ep e : eps) if (!e.done) return e;
            return eps.get(0);
        }

        /** The next N not heard and not on the phone yet. */
        List<Ep> toCopy(int n) {
            List<Ep> out = new ArrayList<>();
            for (int k = Math.max(0, eps.indexOf(next())); k < eps.size() && out.size() < n; k++) if (!eps.get(k).copy && !eps.get(k).done) out.add(eps.get(k));
            return out;
        }
    }

    private static final Map<String, List<Object>> RAW = new HashMap<>();
    private static final Map<String, Long> ASKED = new HashMap<>();
    private static boolean busy;
    static boolean offline;

    private static File file(String lang) { return new File(App.get().dir("pclists"), "podcasts_" + lang + ".json"); }

    private static List<Object> raw(String lang) {
        List<Object> l = RAW.get(lang);
        if (l == null) {
            try { l = Json.arr(Json.parse(new String(Files.readAllBytes(file(lang).toPath()), StandardCharsets.UTF_8))); }
            catch (IOException | RuntimeException e) { l = new ArrayList<>(); }
            RAW.put(lang, l);
        }
        return l;
    }

    /** As after a new start of the app. */
    static void forgetForTest() { RAW.clear(); ASKED.clear(); busy = offline = false; }

    static boolean asked(String lang) { return ASKED.containsKey(lang); }

    /** Asks the PC for its podcasts when the last answer is older than two minutes (or NOW); with the PC off the phone reads the feeds itself.
     *  CHANGED runs when there is something new to show. -> false: nothing was asked, so CHANGED will not run. */
    static boolean refresh(String lang, boolean now, Runnable changed) {
        App app = App.get();
        PcLink pc = app.pc();
        Long at = ASKED.get(lang);
        if (busy || (!now && at != null && System.currentTimeMillis() - at < 120000)) return false;
        List<Object> had = raw(lang);
        if (pc == null && had.isEmpty()) return false;
        busy = true;
        app.bg(() -> {
            List<Object> got = null;
            boolean gone = false;
            try {
                if (pc != null) try {
                    PodFeeds.tell(pc, lang);
                    List<Object> list = Json.arr(pc.get("/api/pocket/podcasts?lang=" + PcLink.enc(lang), 60000).get("shows"));
                    PodFeeds.learn(pc, lang, list);
                    got = PodFeeds.with(lang, list, had);
                } catch (IOException e) { gone = true; }
                if (got == null) got = PodFeeds.refresh(lang, had, now);
            } catch (RuntimeException e) { app.report("the podcasts could not be read", e); }
            String js = got == null ? "" : Json.write(got);
            List<Object> l = got;
            boolean off = gone;
            app.post(() -> {
                boolean first = !ASKED.containsKey(lang), was = offline;
                busy = false;
                offline = off;
                ASKED.put(lang, System.currentTimeMillis());
                boolean since = raw(lang) != had;                          // one was followed or left meanwhile: asked again soon
                if (since) ASKED.remove(lang);
                boolean other = l != null && !since && !js.equals(Json.write(raw(lang)));
                if (other) { store(lang, l, js); Ready.podcasts(lang, had, l); }
                if (first || other || now || was != offline) changed.run();
            });
        });
        return true;
    }

    private static void store(String lang, List<Object> l, String js) {
        App app = App.get();
        RAW.put(lang, l);
        app.bg(() -> { synchronized (RAW) { try { Files.write(file(lang).toPath(), js.getBytes(StandardCharsets.UTF_8)); } catch (IOException e) { app.report("the PC's podcast list was not kept", e); } } });
    }

    /** Whether an episode in the list has no lines yet. */
    static boolean bare(String lang) {
        for (Object o : raw(lang)) for (Object e : Json.arr(Json.obj(o).get("episodes"))) if (Json.arr(Json.obj(e).get("subs")).isEmpty()) return true;
        return false;
    }

    static boolean follows(String lang, String show) { for (Object o : raw(lang)) if (show.equals(Json.obj(o).get("show"))) return true; return false; }

    /** Follows a podcast from the phone: it is in the list at once, and its newest two episodes come over Wi-Fi. The PC follows it too when it answers. */
    static void follow(android.content.Context a, String lang, PodFeeds.Found x) {
        List<Object> l = new ArrayList<>();
        l.add(PodFeeds.show(x.id, x.feed, Collections.emptyMap()));
        for (Object o : raw(lang)) if (!x.id.equals(Json.obj(o).get("show"))) l.add(o);
        PodFeeds.follow(lang, x);
        store(lang, l, Json.write(l));
        ASKED.remove(lang);
        if (!App.get().prefs().contains("podkeep_" + x.id)) keep(x.id, 2);
        upkeep(a, lang);
    }

    /** Stops following it here and on the PC. Its copies go; where you stopped is kept. */
    static void leave(String lang, Show s) {
        for (Ep e : s.eps) { Jobs.cancel(e.job()); if (e.copy) drop(e); }
        List<Object> l = new ArrayList<>();
        for (Object o : raw(lang)) if (!s.id.equals(Json.obj(o).get("show"))) l.add(o);
        PodFeeds.leave(lang, s.id);
        keep(s.id, 0);
        store(lang, l, Json.write(l));
        ASKED.remove(lang);
    }

    static File audioDir() {
        File d = new File(App.get().videoDir().getParentFile(), "audio");
        //noinspection ResultOfMethodCallIgnored
        d.mkdirs();
        return d;
    }

    /** The sound file on the phone that the link file F points to, or null. */
    static File soundOf(File f) {
        try {
            String first = new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8).split("\n")[0].trim();
            if (!first.startsWith("file:")) return null;
            String p = Uri.parse(first).getPath();
            File s = p == null ? null : new File(p);
            return s != null && s.isFile() ? s : null;
        } catch (IOException | RuntimeException e) { return null; }
    }

    /** The podcasts of LANG with what is known here put in, the one you listened to last first. */
    static List<Show> shows(String lang) {
        App app = App.get();
        SharedPreferences sp = app.prefs();
        Map<String, File> here = new HashMap<>();
        File[] fs = app.videoDir().listFiles((d, n) -> n.toLowerCase(Locale.ROOT).endsWith(".vlink"));
        if (fs != null) for (File f : fs) {
            String k = sp.getString("vpod_" + f.getName(), ""); 
            if (k.isEmpty()) continue;
            File h = here.get(k);                                     // two of one episode (it was online first, then downloaded on the PC): the copy, else the later one
            if (h == null || soundOf(f) != null || (soundOf(h) == null && sp.getLong("vpost_" + f.getName(), 0) > sp.getLong("vpost_" + h.getName(), 0))) here.put(k, f);
        }
        List<Show> out = new ArrayList<>();
        for (Object o : raw(lang)) {
            Map<String, Object> m = Json.obj(o);
            Show s = new Show(m);
            for (Object x : Json.arr(m.get("episodes"))) {
                Ep e = new Ep(Json.obj(x), s);
                e.here = here.get(e.key);
                if (e.here != null) {
                    File snd = soundOf(e.here);
                    if (snd != null) { e.copy = true; e.size = snd.length(); }
                    String n = e.here.getName();
                    long t = sp.getLong("vpost_" + n, 0);
                    if (t > e.touched) { e.pos = sp.getFloat("vpos_" + n, 0); e.touched = t; e.done = sp.getBoolean("vdone_" + n, false); }
                    if (sp.getFloat("vdur_" + n, 0) > 30) e.dur = sp.getFloat("vdur_" + n, 0);
                }
                s.eps.add(e);
            }
            if (s.eps.isEmpty()) continue;
            if (s.series()) Collections.reverse(s.eps);
            out.add(s);
        }
        out.sort((a, b) -> Long.compare(b.touched(), a.touched()));
        return out;
    }

    // ---------------------------------------------------------------- copies
    static int kb() { return App.get().prefs().getInt("pod_kb", 32); }

    /** Episodes to the phone, one after the other in the background. */
    static void copy(Activity a, List<Ep> es) {
        if (es.isEmpty()) return;
        String lang = App.get().lang();
        Runnable go = () -> {
            for (Ep e : es) { App.get().prefs().edit().remove(auto(e)).apply(); Jobs.add(a, job(e, lang)); }
            Ui.toast(a, es.size() == 1 ? "Copying to the phone. You can go on using the app." : "Copying " + es.size() + " episodes to the phone. You can go on using the app.");
        };
        if (!metered(a)) go.run();
        else Ui.dialog(a).setTitle("You are on mobile data").setMessage(es.size() == 1 ? "Copy this episode over it?" : "Copy " + es.size() + " episodes over it?")
                .setPositiveButton("Copy now", (d, w) -> go.run()).setNegativeButton("Not now", null).show();
    }

    /** The same with nothing said or asked. */
    static void take(android.content.Context a, List<Ep> es, String lang) { for (Ep e : es) Jobs.add(a, job(e, lang)); }

    private static Jobs.Job job(Ep e, String lang) {
        Map<String, Object> sh = new LinkedHashMap<>(), kept = new LinkedHashMap<>();
        sh.put("show", e.show.id); sh.put("title", e.show.title); sh.put("author", e.show.author); sh.put("src", e.show.src);
        kept.put("show", sh); kept.put("ep", e.raw); kept.put("lang", lang);
        return new Jobs.Job(e.job(), e.title, j -> fetch(j, e, lang)).keep("pod", kept);
    }

    /** Copies that were not finished when the app was closed go on when it opens again. */
    static void register() { Jobs.maker("pod", m -> job(new Ep(Json.obj(m.get("ep")), new Show(Json.obj(m.get("show")))), Json.str(m.get("lang"), App.get().lang()))); }

    static boolean metered(android.content.Context a) {
        android.net.ConnectivityManager cm = (android.net.ConnectivityManager) a.getSystemService(android.content.Context.CONNECTIVITY_SERVICE);
        return cm != null && cm.isActiveNetworkMetered();
    }

    /** The condensed audio (only what is said) of videos of the PC: it is made there when there is none yet, and copied. */
    static void condensed(Activity a, List<PcVideos.Item> vs) {
        if (vs.isEmpty()) return;
        String lang = App.get().lang();
        Runnable go = () -> {
            for (PcVideos.Item v : vs) Jobs.add(a, new Jobs.Job("c:" + v.id, v.subject() + " · condensed audio", j -> {
                Map<String, Object> q = new LinkedHashMap<>();
                q.put("video", v.id); q.put("lang", lang);
                Map<String, Object> r = ask(j, q, "The PC cuts out what is said");
                Map<String, Object> raw = new LinkedHashMap<>();
                raw.put("ep", r.get("ep")); raw.put("title", r.get("title")); raw.put("name", r.get("name"));
                raw.put("id", r.get("id")); raw.put("size", r.get("size")); raw.put("subs", r.get("subs"));
                Map<String, Object> sh = new LinkedHashMap<>();
                sh.put("show", r.get("show")); sh.put("title", r.get("series")); sh.put("src", "series");
                Ep e = new Ep(raw, new Show(sh));
                File snd = soundFile(e, Json.str(r.get("file"), ".ogg"));
                if (!snd.isFile()) get(j, r, snd);
                put(e, snd, Json.arr(r.get("subs")), lang);
                ASKED.remove(lang);                                       // it is a new episode of the podcasts: the list is asked for again
            }));
            Ui.toast(a, vs.size() == 1 ? "The PC makes it, then it comes to the phone: under Podcasts." : "The PC makes " + vs.size() + ", then they come to the phone: under Podcasts.");
        };
        if (App.get().pc() == null) Ui.toast(a, "Link the PC first (Settings → The PC)");
        else if (metered(a)) Ui.dialog(a).setTitle("You are on mobile data").setMessage("Copy the sound over it? An episode is about 5 to 10 MB.").setPositiveButton("Copy now", (d, w) -> go.run()).setNegativeButton("Not now", null).show();
        else go.run();
    }

    /** Asks the PC for a sound file until it is made. */
    static Map<String, Object> ask(Jobs.Job j, Map<String, Object> q, String note) throws IOException { return j.aside(() -> asked(j, q, note)); }

    private static Map<String, Object> asked(Jobs.Job j, Map<String, Object> q, String note) throws IOException {
        int lost = 0;
        for (int n = 0; ; n++) {
            if (j.cancelled) throw new IOException("stopped");
            PcLink pc = App.get().pc();
            if (pc == null) throw new IOException("the PC is not linked any more");
            try {
                Map<String, Object> r = pc.post("/api/pocket/audio_get", q, 20000);
                String s = Json.str(r.get("state"), "");
                if (s.equals("ready")) return r;
                if (s.equals("error") || s.isEmpty()) throw new Refused(Json.str(r.get("error"), "the PC could not make it"));
                String nt = Json.str(r.get("note"), "");
                double part = Json.num(r.get("part"), 0);
                j.at(s.equals("waiting") ? "Waiting for the PC" : !nt.isEmpty() ? "The PC is " + nt + (part > 0 && part < 1 ? ", " + Math.round(part * 100) + "%" : "") : part > 0 ? "The PC fetches it, " + Math.round(part * 100) + "%" : note, 0);
                lost = 0;
            } catch (Refused e) { throw e; }
            catch (IOException e) {
                String m = String.valueOf(e.getMessage());
                if (m.equals("unknown") || m.equals("not found") || m.contains("too old") || m.contains("404")) throw new Refused("Glossa on the PC is too old for this: install the newest build there.");
                if (++lost > 3 || n == 0) throw e;
            }
            try { Thread.sleep(n < 5 ? 1000 : 2500); } catch (InterruptedException e) { throw new IOException("stopped"); }
        }
    }

    /** The PC answered, but it cannot do it (asking again does not help). */
    private static final class Refused extends IOException { Refused(String m) { super(m); } }

    private static File soundFile(Ep e, String from) {
        int dot = from.lastIndexOf('.');
        String ext = dot >= 0 && from.length() - dot <= 5 ? from.substring(dot).toLowerCase(Locale.ROOT) : ".mp3";
        return new File(audioDir(), e.key.replaceAll("[^\\w-]", "_") + ext);
    }

    private static PcLink.Bytes bytes(Jobs.Job j) {
        return new PcLink.Bytes() {
            @Override public void progress(long done, long total) { j.at(Ui.size(done) + (total > 0 ? " of " + Ui.size(total) : ""), total > 0 ? done / (double) total : 0); }
            @Override public boolean cancelled() { return j.cancelled; }
        };
    }

    static void get(Jobs.Job j, Map<String, Object> r, File snd) throws IOException {
        long size = (long) Json.num(r.get("size"), 0);
        room(size);
        IOException last = null;
        for (int go = 0; go < 5 && !j.cancelled; go++) {
            PcLink pc = App.get().pc();
            if (pc == null) throw new IOException("the PC is not linked any more");
            try { pc.download("/api/pocket/file?id=" + PcLink.enc(Json.str(r.get("id"), "")), snd, bytes(j)); return; }
            catch (IOException e) {
                last = e;
                if (String.valueOf(e.getMessage()).contains("answered 4")) { new File(snd.getPath() + ".part").delete(); break; }
                try { Thread.sleep(2000L << go); } catch (InterruptedException x) { break; }
            }
        }
        throw j.cancelled ? new IOException("stopped") : last;
    }

    private static void room(long size) throws IOException {
        if (size > 0 && audioDir().getUsableSpace() < size + (100L << 20)) throw new IOException("There is not enough room on the phone for it (" + Ui.size(size) + ").");
    }

    private static void fetch(Jobs.Job j, Ep e, String lang) throws IOException {
        int kb = kb();
        IOException why = null;
        if (App.get().pc() != null && (!e.id.isEmpty() || kb > 0)) try {
            Map<String, Object> r;
            if (kb == 0) r = e.raw;                                      // as it is: the PC's own file
            else {
                Map<String, Object> q = new LinkedHashMap<>();
                if (!e.id.isEmpty()) q.put("id", e.id);
                else { q.put("show", e.show.id); q.put("ep", Json.str(e.raw.get("ep"), "")); }
                q.put("lang", lang); q.put("kb", kb);
                r = ask(j, q, "The PC makes it small");
            }
            File snd = soundFile(e, Json.str(r.get("file"), e.name));
            get(j, r, snd);
            put(e, snd, Json.arr(r.get("subs")), lang);
            return;
        } catch (IOException x) {
            if (j.cancelled || e.url.isEmpty()) throw x;
            why = x;                                                     // the PC is off, or could not do it: from its own address then
        }
        if (e.url.isEmpty()) throw why != null ? why : new IOException("This episode has no address");
        File snd = soundFile(e, e.name);
        web(j, e.url, snd);
        put(e, snd, Collections.emptyList(), lang);
    }

    /** An episode from its own address (feeds send you on from http to https and back, which HttpURLConnection does not follow by itself). */
    private static void web(Jobs.Job j, String url, File dest) throws IOException {
        File part = new File(dest.getPath() + ".part");
        j.at("From the internet", 0);
        for (int hop = 0; hop < 8; hop++) {
            HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
            try {
                c.setConnectTimeout(15000); c.setReadTimeout(30000);
                c.setInstanceFollowRedirects(false);
                c.setRequestProperty("User-Agent", "Mozilla/5.0 (Android; podcast player)");
                int code = c.getResponseCode();
                if (code >= 300 && code < 400 && c.getHeaderField("Location") != null) { url = new URL(new URL(url), c.getHeaderField("Location")).toString(); continue; }
                if (code != 200) throw new IOException("the address of the episode answered " + code);
                String type = String.valueOf(c.getContentType());
                if (type.startsWith("text/")) throw new IOException("the address of the episode gave a web page, not a sound");
                long total = c.getContentLengthLong(), done = 0;
                room(total);
                PcLink.Bytes b = bytes(j);
                try (InputStream in = c.getInputStream(); OutputStream o = new FileOutputStream(part)) {
                    byte[] buf = new byte[1 << 16];
                    for (int n; (n = in.read(buf)) > 0; ) {
                        if (j.cancelled) throw new IOException("stopped");
                        o.write(buf, 0, n);
                        done += n;
                        b.progress(done, total);
                    }
                }
                if (done == 0 || (total > 0 && done < total)) throw new IOException("the download stopped early, try again");
                //noinspection ResultOfMethodCallIgnored
                dest.delete();
                if (!part.renameTo(dest)) throw new IOException("could not save " + dest.getName());
                return;
            } catch (IOException e) {
                //noinspection ResultOfMethodCallIgnored
                part.delete();
                throw e;
            } finally { c.disconnect(); }
        }
        throw new IOException("the address of the episode leads nowhere");
    }

    /** The copied sound in its place: the link file points to it, its transcript is next to it. */
    private static void put(Ep e, File snd, List<Object> subs, String lang) throws IOException {
        App app = App.get();
        PcLink pc = app.pc();
        Map<String, Object> v = e.item();
        v.put("subs", new ArrayList<>());                                 // (their names differ from the sound's when the PC made it small)
        File link = Stream.link(v, -1, e.key, Uri.fromFile(snd).toString());
        if (pc != null) for (Object o : subs) {
            Map<String, Object> s = Json.obj(o);
            String n = Json.str(s.get("name"), ""), l = Json.str(s.get("lang"), "");
            if (n.lastIndexOf('.') < 0) continue;
            File f = new File(app.videoDir(), Player.niceName(link) + (l.isEmpty() ? "" : "." + Stream.safe(l)) + n.substring(n.lastIndexOf('.')));
            try { pc.download("/api/pocket/file?id=" + PcLink.enc(Json.str(s.get("id"), "")), f, null); }
            catch (IOException x) { app.report("transcript " + n + " not copied", x); }
        }
        SharedPreferences.Editor ed = app.prefs().edit().putString("vlang_" + link.getName(), lang).putBoolean("vstream_" + link.getName(), false);
        if (e.done && !app.prefs().contains("vdone_" + link.getName())) ed.putBoolean("vdone_" + link.getName(), true);
        ed.apply();
    }

    /** Takes the sound of an episode off the phone; it plays from the PC or its address again, from where you were. */
    static void drop(Ep e) {
        if (e.here == null) return;
        File snd = soundOf(e.here);
        String target = !e.id.isEmpty() ? Stream.SCHEME + e.id : e.url;
        try {
            if (!target.isEmpty()) Files.write(e.here.toPath(), (target + "\n" + e.name).getBytes(StandardCharsets.UTF_8));
            if (snd != null && snd.getParentFile() != null && snd.getParentFile().equals(audioDir())) //noinspection ResultOfMethodCallIgnored
                snd.delete();
        } catch (IOException x) { App.get().report("could not take " + e.name + " off the phone", x); }
        App.get().prefs().edit().putBoolean("vstream_" + e.here.getName(), true).remove(auto(e)).apply();
    }

    // ---------------------------------------------------------------- shows that keep their next episodes on the phone by themselves
    static int keeps(String show) { return App.get().prefs().getInt("podkeep_" + show, 0); }

    static void keep(String show, int n) { App.get().prefs().edit().putInt("podkeep_" + show, n).apply(); }

    /** Set for a copy that came by itself: it may go by itself when newer episodes take its place. */
    private static String auto(Ep e) { return "podauto_" + e.key; }

    /** The N episodes S keeps here: the newest not heard of a podcast, the next ones of a series. */
    static List<Ep> wanted(Show s, int n) {
        List<Ep> out = new ArrayList<>();
        for (int k = s.series() ? Math.max(0, s.eps.indexOf(s.next())) : 0; k < s.eps.size() && out.size() < n; k++) if (!s.eps.get(k).done) out.add(s.eps.get(k));
        return out;
    }

    /** For the podcasts that do so: the heard copies go, and the new or next episodes come (only on Wi-Fi). */
    static void upkeep(android.content.Context a, String lang) {
        if (metered(a)) return;
        SharedPreferences sp = App.get().prefs();
        for (Show s : shows(lang)) {
            int n = keeps(s.id);
            if (n <= 0) continue;
            List<Ep> want = wanted(s, n);
            for (Ep e : s.eps) if (e.copy && (e.done ? System.currentTimeMillis() - e.touched > 6L * 3600000 : !e.started() && !want.contains(e) && sp.getBoolean(auto(e), false))) drop(e);
            for (Ep e : want) {
                if (e.copy || offline && e.url.isEmpty() || Jobs.get(e.job()) != null) continue;       // (one that failed is not tried on its own again until the app restarts)
                sp.edit().putBoolean(auto(e), true).apply();
                Jobs.add(a, job(e, lang));
            }
        }
    }

    /** Plays E, from the phone when it is here, else from the PC or its address; the ones after it follow. */
    static void play(Activity a, Ep e, double at) {
        if (e.copy) { Stream.open(a, e.here, at, after(e)); return; }
        if (e.id.isEmpty() && e.url.isEmpty()) { Ui.toast(a, "This episode has no address"); return; }
        Stream.play(a, e.item(), e.done && at < 0 ? 0 : at, e.key, e.id.isEmpty() ? e.url : null);
    }

    /** The copies that follow E: they play one after the other, also with the screen off. */
    static List<String> after(Ep e) {
        List<String> q = new ArrayList<>();
        if (App.get().flag("autonext", true)) for (int k = e.show.eps.indexOf(e) + 1; k < e.show.eps.size() && q.size() < 10; k++) {
            Ep n = e.show.eps.get(k);
            if (n.copy && !n.done) q.add(n.here.getPath());
        }
        return q;
    }
}
