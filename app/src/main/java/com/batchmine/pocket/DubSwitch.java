package com.batchmine.pocket;

import android.app.Dialog;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.batchmine.pocket.core.Json;
import com.batchmine.pocket.core.Lang;
import com.batchmine.pocket.core.PcLink;
import com.batchmine.pocket.core.Subs;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The same episode in another language you learn (25 Dec 2026), at the line you are on: another sound track of the file, or the other dub's file on the
 * PC. The PC knows which file it is (its links between dubs) and how the time of one becomes the time of the other; the tracks of the open file are known
 * without it. The app goes over to that language, as if you had chosen it and opened the episode.
 */
final class DubSwitch {
    private DubSwitch() { }

    /** One version: its language, and its file on the PC ("" = another track of the file that is open). */
    static final class Version {
        final String lang, path, title;
        Version(String lang, String path, String title) { this.lang = lang; this.path = path; this.title = title; }
    }

    /** The two-letter code of a sound track's language when it is one you use, else "". */
    static String used(String track) {
        for (String l : App.get().usedLangs()) if (Tracks.speaks(track, l)) return l;
        return "";
    }

    /** The path on the PC of the video ID, put together from the lists it gave and checked against the id. "" = not known. */
    static String path(String id, String lang) { return path(id, lang, PcVideos.list(lang)); }

    private static String path(String id, String lang, List<Object> videos) {
        if (id.isEmpty()) return "";
        List<String> dirs = new ArrayList<>();
        for (Object o : Json.arr(PcMore.raw("series_" + lang).get("series"))) {
            Map<String, Object> x = Json.obj(o);
            dirs.add(Json.str(x.get("dir"), ""));
            dirs.addAll(Json.obj(x.get("season_names")).keySet());
        }
        for (String p : Json.obj(PcMore.raw("vknown_" + lang).get("map")).keySet()) if (id.equals(WatchLib.idOf(p))) return p;
        for (Object o : videos) {
            Map<String, Object> v = Json.obj(o);
            if (!id.equals(v.get("id"))) continue;
            for (String d : dirs) for (String gap : new String[]{"/", "\\"}) if (id.equals(WatchLib.idOf(d + gap + v.get("name")))) return d + gap + v.get("name");
        }
        return "";
    }

    static double there(Map<String, Object> map, double t) { return Math.max(0, t * Json.num(map.get("scale"), 1) + Json.num(map.get("offset"), 0)); }

    /** From the player's menu. TRACKS: the languages of the file's sound tracks. AT: seconds, the start of the line you are on. */
    static void show(Player a, File file, String lang, List<String> tracks, double at) {
        List<Version> vs = new ArrayList<>();
        for (String t : tracks) { String l = used(t); if (!l.isEmpty() && !l.equals(lang) && vs.stream().noneMatch(v -> v.lang.equals(l))) vs.add(new Version(l, "", "the other sound track of this file")); }
        LinearLayout l = Ui.col(a);
        l.setPadding(Ui.dp(a, 12), 0, Ui.dp(a, 12), Ui.dp(a, 18));
        LinearLayout rows = Ui.col(a);
        TextView say = Ui.hint(a, "");
        l.addView(rows);
        l.addView(say);
        Dialog d = Ui.sheet(a, "This episode in another language", Ui.scroll(a, l), false);
        for (Version v : vs) row(a, rows, d, file, lang, v, "", at);
        PcLink pc = App.get().pc();
        String id = Vids.idOf(file);
        if (pc == null || id.isEmpty()) {
            say.setText(!vs.isEmpty() ? "" : pc == null ? "The PC knows the other dubs of an episode. Link it first (Settings → The PC)." : "The PC does not have this video, so it knows no other dub of it.");
            return;
        }
        say.setText("Asking the PC for other dubs…");
        App.get().bg(() -> {
            String err = "";
            List<Version> more = new ArrayList<>();
            String own = "";
            try {
                own = path(id, lang);
                if (own.isEmpty()) {                                             // the lists were not asked for yet
                    PcMore.keep("series_" + lang, pc.get("/api/series?lang=" + PcLink.enc(lang), 60000));
                    own = path(id, lang, PcVideos.fetch(pc, lang));
                }
                if (own.isEmpty()) throw new IOException("The PC does not know where this video is any more.");
                for (Object o : Json.arr(pc.get("/api/dub/info?path=" + PcLink.enc(own) + "&lang=" + PcLink.enc(lang), 60000).get("versions"))) {
                    Map<String, Object> x = Json.obj(o);
                    String vl = Json.str(x.get("lang"), ""), p = Json.str(x.get("path"), "");
                    boolean same = Json.bool(x.get("same"), false);
                    if (vl.isEmpty() || vl.equals(lang) || vs.stream().anyMatch(v -> v.lang.equals(vl))) continue;
                    more.add(new Version(vl, same ? "" : p, same ? "the other sound track of this file" : Json.str(x.get("title"), "")));
                }
            } catch (PcLink.Missing e) { err = "The PC needs a newer Glossa for this."; }
            catch (IOException | RuntimeException e) { err = MainActivity.explain(e); }
            String why = err, from = own;
            App.get().post(() -> {
                if (!d.isShowing()) return;
                for (Version v : more) row(a, rows, d, file, lang, v, from, at);
                say.setText(!why.isEmpty() ? why : more.isEmpty() && vs.isEmpty() ? "The PC has no other dub of this episode. You can link two dubs in its Player." : "It goes on at the line you are on, and Glossa changes to that language.");
            });
        });
    }

    private static void row(Player a, LinearLayout rows, Dialog d, File file, String lang, Version v, String own, double at) {
        TextView[] sub = new TextView[1];
        LinearLayout r = Kit.pictureRow(a, Flag.view(a, v.lang, 40), Lang.name(v.lang), v.title, null, x -> {
            if (v.path.isEmpty()) { track(a, file, v.lang, own, at, d); return; }
            rows.setAlpha(0.5f);
            for (int k = 0; k < rows.getChildCount(); k++) rows.getChildAt(k).setEnabled(false);
            Ui.toast(a, "Opening the " + Lang.name(v.lang) + " dub…");
            other(a, lang, v, own, at, d, () -> { rows.setAlpha(1f); for (int k = 0; k < rows.getChildCount(); k++) rows.getChildAt(k).setEnabled(true); });
        }, null);
        r.setContentDescription("Watch it in " + Lang.name(v.lang) + ", " + v.title);
        Ui.add(rows, r, 6);
    }

    /** The other track of the same file: the same place, the other language. */
    private static void track(Player a, File file, String to, String own, double at, Dialog d) {
        Ui.dismiss(d);
        App app = App.get();
        app.bg(() -> {
            if (app.pc() != null && !own.isEmpty()) lines(app.pc(), file, own, to);
            app.post(() -> {
                if (Ui.gone(a)) return;
                a.sayGoodbye();
                String key = a.showKey();
                app.prefs().edit().remove("atrk_" + (key.isEmpty() ? file.getName() : key)).apply();         // the track of the language you learn from now on
                app.setLang(to);
                Stream.open(a, file, at, null);
                a.finish();
            });
        });
    }

    /** The lines of a language that has no subtitle file next to the video yet (they are inside the file), written down by the PC. */
    private static void lines(PcLink pc, File file, String path, String lang) {
        for (File s : Player.subsOf(file)) if (Player.guessLang(s.getName()).equals(lang)) return;
        try {
            List<Subs.Cue> cs = new ArrayList<>();
            for (Object o : Json.arr(pc.get("/api/dub/cues?path=" + PcLink.enc(path) + "&lang=" + PcLink.enc(lang), 60000).get("cues"))) {
                List<Object> c = Json.arr(o);
                Map<String, Object> m = Json.obj(o);
                double x = Json.num(c.size() > 2 ? c.get(0) : m.get("start"), 0), y = Json.num(c.size() > 2 ? c.get(1) : m.get("end"), 0);
                String t = Json.str(c.size() > 2 ? c.get(2) : m.get("text"), "");
                if (y > x && !t.isEmpty()) cs.add(new Subs.Cue(x, y, t));
            }
            if (!cs.isEmpty()) Files.write(Vids.newSub(file, lang, ".srt").toPath(), Subs.toSrt(cs).getBytes(StandardCharsets.UTF_8));
        } catch (IOException | RuntimeException ignored) { }                       // then without lines
    }

    /** The other dub's file: found in the PC's list of that language, opened where this one is. */
    private static void other(Player a, String lang, Version v, String own, double at, Dialog d, Runnable failed) {
        App app = App.get();
        PcLink pc = app.pc();
        app.bg(() -> {
            try {
                Map<String, Object> map = pc.get("/api/dub/map?a=" + PcLink.enc(own) + "&la=" + PcLink.enc(lang) + "&b=" + PcLink.enc(v.path) + "&lb=" + PcLink.enc(v.lang), 120000);
                double t = there(map, at);
                String id = WatchLib.idOf(v.path);
                Map<String, Object> item = null;
                for (Object o : PcVideos.fetch(pc, v.lang)) if (id.equals(Json.obj(o).get("id"))) item = new LinkedHashMap<>(Json.obj(o));
                if (item == null) {                                                // not in that language's folders: opened by its name alone
                    item = new LinkedHashMap<>();
                    item.put("id", id); item.put("name", v.path.replaceAll("^.*[/\\\\]", ""));
                }
                File h = Vids.local(item, null);
                boolean copy = h != null && !Stream.isStream(h);
                Map<String, Object> it = item;
                String was = app.lang();
                app.setLang(v.lang);                                               // (the link takes its subtitles and its language from the app's)
                File f;
                try { f = copy ? h : Stream.link(it, -1, null, null); }
                catch (IOException | RuntimeException e) { app.setLang(was); throw e; }
                app.prefs().edit().putString("vlang_" + f.getName(), v.lang).apply();
                lines(pc, f, v.path, v.lang);
                app.post(() -> {
                    if (Ui.gone(a) || !d.isShowing()) { app.setLang(was); return; }       // closed meanwhile: it was called off
                    Ui.dismiss(d);
                    a.sayGoodbye();
                    Stream.open(a, f, t, null);
                    a.finish();
                });
            } catch (IOException | RuntimeException e) {
                String why = MainActivity.explain(e);
                app.post(() -> { if (!Ui.gone(a)) { failed.run(); Ui.toast(a, why); } });
            }
        });
    }
}
