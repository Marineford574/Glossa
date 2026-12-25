package com.batchmine.pocket;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.net.Uri;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.batchmine.pocket.core.CardSource;
import com.batchmine.pocket.core.Json;
import com.batchmine.pocket.core.PcLink;
import com.batchmine.pocket.core.Subs;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The scenes of Anki cards (25 Dec 2026): the moment of the video a card was made from, as a small clip of its own, so that it still plays when the
 * video is deleted. The PC cuts them (mine_part_scenes.py there) and the phone takes those of the cards that are due; a card whose video is only on
 * the phone is cut here. A clip goes when its card is learned: Anki waits "learned" days or more until its next review.
 */
final class Scenes {
    private Scenes() { }

    static final String ON = "scn_on", HEIGHT = "scn_height", LEARNED = "scn_learned", GB = "scn_gb", CHANGED = "scn_changed";
    static final int[] HEIGHTS = {360, 480, 720, 1080}, DAYS = {30, 90, 180, 365, 0}, ROOM = {1, 2, 5, 10, 20};
    private static final double AROUND = 0.8;

    static boolean on() { return App.get().prefs().getBoolean(ON, true); }
    static int height() { return App.get().prefs().getInt(HEIGHT, 480); }
    static int learned() { return App.get().prefs().getInt(LEARNED, 180); }
    static int room() { return App.get().prefs().getInt(GB, 2); }

    static File file(long note) { return new File(App.get().dir("scenes"), note + ".mp4"); }
    private static File about(long note) { return new File(App.get().dir("scenes"), note + ".json"); }

    private static Map<String, Object> read(long note) {
        try { return Json.obj(Json.parse(new String(Files.readAllBytes(about(note).toPath()), StandardCharsets.UTF_8))); }
        catch (IOException | RuntimeException e) { return new LinkedHashMap<>(); }
    }

    private static void write(long note, Map<String, Object> m) throws IOException { Files.write(about(note).toPath(), Json.write(m).getBytes(StandardCharsets.UTF_8)); }

    private static void drop(long note) { //noinspection ResultOfMethodCallIgnored
        file(note).delete(); //noinspection ResultOfMethodCallIgnored
        about(note).delete(); }

    static boolean has(long note) { return file(note).length() > 0; }

    /** The saved clip of a note, to play; null when there is none. */
    static Clips.Clip clip(long note) {
        File f = file(note);
        if (f.length() == 0) return null;
        //noinspection ResultOfMethodCallIgnored
        f.setLastModified(System.currentTimeMillis());                  // (the ones not used for longest go first)
        return clip(f, read(note));
    }

    private static Clips.Clip clip(File f, Map<String, Object> m) {
        Clips.Clip c = new Clips.Clip();
        c.file = f; c.scene = true;
        c.text = Json.str(m.get("text"), ""); c.tr = Json.str(m.get("tr"), ""); c.name = Json.str(m.get("name"), "");
        c.start = Json.num(m.get("start"), 0); c.end = Json.num(m.get("end"), 0); c.at = Json.num(m.get("at"), 0);
        Map<String, Object> it = Json.obj(m.get("item"));
        if (!it.isEmpty()) c.item = it;
        return c;
    }

    // ---------------------------------------------------------------- the PC
    private static Map<String, Object> choices() {
        Map<String, Object> s = new LinkedHashMap<>();
        s.put("on", on()); s.put("height", height()); s.put("learned", learned()); s.put("changed", App.get().prefs().getLong(CHANGED, 0));
        return s;
    }

    /** The PC's list for these notes, with what was chosen last, here or there. */
    private static Map<String, Object> list(PcLink pc, Collection<Long> notes) throws IOException {
        Map<String, Object> b = new LinkedHashMap<>();
        List<Object> ids = new ArrayList<>();
        for (long n : notes) ids.add(String.valueOf(n));
        b.put("notes", ids); b.put("where", true); b.put("set", choices());
        Map<String, Object> r = pc.post("/api/scenes/of", b, 30000), s = Json.obj(r.get("set"));
        if (Json.num(s.get("changed"), 0) > App.get().prefs().getLong(CHANGED, 0))
            App.get().prefs().edit().putBoolean(ON, Json.bool(s.get("on"), true)).putInt(HEIGHT, (int) Json.num(s.get("height"), 480)).putInt(LEARNED, (int) Json.num(s.get("learned"), 180))
                    .putLong(CHANGED, (long) Json.num(s.get("changed"), 0)).apply();
        return Json.obj(r.get("scenes"));
    }

    private static final Object ONE = new Object();                     // one after the other

    private static void fetch(PcLink pc, long note, Map<String, Object> m, File to) throws IOException {
        File part = new File(App.get().getCacheDir(), "scene_" + note + "_" + Thread.currentThread().getId() + ".mp4");
        try {
            pc.download("/api/scenes/file?note=" + note, part, null);
            Files.move(part.toPath(), to.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            if (to.equals(file(note))) write(note, m);
        } finally { //noinspection ResultOfMethodCallIgnored
            part.delete(); new File(part.getPath() + ".part").delete(); }
    }

    /** The scenes of these cards come here, so that they play without the PC; learned ones go. Returns how many came. Off the screen's thread. */
    static int ahead(Context c, Collection<Long> notes) {
        if (!on() || notes.isEmpty()) return 0;
        synchronized (ONE) {
            int n = 0;
            Set<Long> want = new java.util.LinkedHashSet<>(notes);
            try { want.removeAll(learned(c, want)); } catch (IOException ignored) { /* then none of them counts as learned */ }
            Map<String, Object> there = new LinkedHashMap<>();
            PcLink pc = App.get().pc();
            if (pc != null && PcBar.reach != PcBar.GONE) try { there = list(pc, want); }
            catch (PcLink.Missing ignored) { /* an older Glossa on the PC */ }
            catch (IOException e) { pc = null; }
            if (!on()) return 0;                                         // (switched off on the PC)
            int failed = 0;
            for (long note : want) {
                if (Thread.currentThread().isInterrupted()) return n;
                Map<String, Object> m = Json.obj(there.get(String.valueOf(note)));
                if (m.isEmpty() || has(note) && Json.num(read(note).get("t"), 0) >= Json.num(m.get("t"), 0)) continue;
                try { fetch(pc, note, m, file(note)); n++; failed = 0; } catch (IOException e) { if (++failed > 2) break; }
            }
            long till = System.currentTimeMillis() + 60_000;             // cards whose video is only here: a minute of cutting at a time
            for (long note : want) if (!has(note) && !there.containsKey(String.valueOf(note)) && System.currentTimeMillis() < till && !Thread.currentThread().isInterrupted())
                try { AnkiDroid.Note x = AnkiDroid.note(c, note); Clips.Clip v = x == null ? null : local(x.fields, App.get().lang()); if (v != null) { cut(c, note, v, App.get().lang()); n++; } }
                catch (IOException | RuntimeException e) { android.util.Log.w("Glossa", "scene of a card", e); }
            tidy();
            return n;
        }
    }

    // ---------------------------------------------------------------- the videos here
    /** The video of a card with these fields, when it is on the phone (or linked here), at its line; null when it is not. */
    static Clips.Clip local(String[] fields, String lang) {
        CardSource s = CardSource.of(fields);
        if (s == null) return null;
        Clips.Clip sure = null;
        int n = 0;
        for (File v : Vids.all()) {
            if (!Player.isVideo(v.getName()) || !s.is(v.getName())) continue;
            Clips.Clip c = new Clips.Clip();
            c.file = v; c.name = Player.niceName(v);
            double late = App.get().prefs().getFloat("delay_" + v.getName(), 0f);
            List<Subs.Cue> cues = Player.cuesOf(v, lang);
            List<Subs.Cue> moved = new ArrayList<>();
            if (cues != null) for (Subs.Cue q : cues) moved.add(late == 0 ? q : new Subs.Cue(q.start + late, q.end + late, q.text));
            Subs.Cue q = CardSource.line(moved, s, fields);
            if (q != null) { c.start = q.start; c.end = q.end; c.text = q.text; return c; }
            c.start = Math.max(0, s.at - (s.exact ? 0 : 0.5)); c.end = s.at + 4.5;
            sure = c; n++;
        }
        return n == 1 ? sure : null;                                     // two of the same name, and the lines do not say which
    }

    /** The clip of NOTE cut out of V, as good as chosen. */
    private static void cut(Context c, long note, Clips.Clip v, String lang) throws IOException { cut(c, note, v, v.uri(), lang); }

    private static void cut(Context c, long note, Clips.Clip v, Uri u, String lang) throws IOException {
        double a = Math.max(0, v.start - AROUND), b = v.end + AROUND;
        if (!"file".equals(u.getScheme()) && !"content".equals(u.getScheme())) throw new IOException("the PC has this video");      // (it cuts it itself)
        File part = new File(App.get().getCacheDir(), "cut_" + note + ".mp4");
        try {
            SceneCut.cutter.cut(c, u, a, b, height(), lang, part);
            Files.move(part.toPath(), file(note).toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("text", v.text); m.put("tr", v.tr); m.put("name", v.name); m.put("at", v.start); m.put("start", v.start - a); m.put("end", v.end - a); m.put("t", System.currentTimeMillis() / 1000);
            write(note, m);
        } finally { //noinspection ResultOfMethodCallIgnored
            part.delete(); }
    }

    /** A card was made on the phone out of a video: its scene is kept at once. */
    static void made(Context c, long note, Cards.Request r) {
        if (!on() || note < 0 || !r.kind.equals("video") || r.video.isEmpty() || r.end <= r.start) return;
        App.get().bg(() -> {
            synchronized (ONE) {
                Clips.Clip v = new Clips.Clip();
                v.text = r.sentence; v.tr = r.translation; v.name = r.title; v.start = r.start; v.end = r.end;
                try { cut(c, note, v, Uri.parse(r.video), r.lang); tidy(); } catch (IOException | RuntimeException e) { android.util.Log.w("Glossa", "scene of a new card", e); }
            }
        });
    }

    /** The scene of a card: the saved clip, else straight from the video on the phone, else cut by the PC now. The reason when there is none. Off the screen's thread. */
    static Clips.Clip find(Context c, long note, String[] fields, String lang) throws IOException {
        Clips.Clip v = clip(note);
        if (v != null) return v;
        v = local(fields, lang);
        if (v != null) {
            Clips.Clip here = v;
            if (on()) App.get().bg(() -> { synchronized (ONE) { if (!has(note)) try { cut(c, note, here, lang); } catch (IOException | RuntimeException e) { android.util.Log.w("Glossa", "scene of a card", e); } } });
            return v;
        }
        PcLink pc = App.get().pc();
        if (pc == null) throw new IOException("Its video is not on the phone, and no PC is linked.");
        File to = on() ? file(note) : new File(c.getCacheDir(), "scene_now.mp4");
        fetch(pc, note, new LinkedHashMap<>(), to);
        Map<String, Object> m = Json.obj(list(pc, Collections.singletonList(note)).get(String.valueOf(note)));
        if (on()) write(note, m);
        return clip(to, m);
    }

    // ---------------------------------------------------------------- what goes
    /** Those of NOTES that are learned: all their cards come back after "learned" days or later. */
    static Set<Long> learned(Context c, Collection<Long> notes) throws IOException { return learned(c, notes, learned()); }

    private static Set<Long> learned(Context c, Collection<Long> notes, int days) throws IOException {
        Set<Long> out = new HashSet<>();
        if (days == 0) return out;
        List<Long> all = new ArrayList<>(notes);
        for (int i = 0; i < all.size(); i += 200) {
            StringBuilder ids = new StringBuilder("nid:");
            for (long n : all.subList(i, Math.min(all.size(), i + 200))) ids.append(ids.length() > 4 ? "," : "").append(n);
            List<Long> long_ = AnkiDroid.search(c, ids + " prop:ivl>=" + days);
            if (!long_.isEmpty()) { out.addAll(long_); out.removeAll(AnkiDroid.search(c, ids + " prop:ivl<" + days)); }
        }
        return out;
    }

    static List<Long> all() {
        List<Long> out = new ArrayList<>();
        File[] fs = App.get().dir("scenes").listFiles((d, n) -> n.matches("\\d+\\.mp4"));
        if (fs != null) for (File f : fs) out.add(Long.parseLong(f.getName().replace(".mp4", "")));
        return out;
    }

    /** The clips of cards that are learned now are deleted. Returns how many. */
    static int forget(Context c) {
        synchronized (ONE) {
            try { Set<Long> l = learned(c, all()); for (long n : l) drop(n); return l.size(); } catch (IOException | RuntimeException e) { return 0; }
        }
    }

    static long size() { long n = 0; File[] fs = App.get().dir("scenes").listFiles(); if (fs != null) for (File f : fs) n += f.length(); return n; }

    /** More than there is room for: the ones not seen for longest go (the PC still has them). */
    static void tidy() {
        long most = (long) room() << 30, all = size();
        if (all <= most) return;
        File[] fs = App.get().dir("scenes").listFiles((d, n) -> n.endsWith(".mp4"));
        if (fs == null) return;
        Arrays.sort(fs, java.util.Comparator.comparingLong(File::lastModified));
        for (File f : fs) { if (all <= most * 9 / 10) return; all -= f.length(); drop(Long.parseLong(f.getName().replace(".mp4", ""))); }
    }

    // ---------------------------------------------------------------- the choices
    static String after(int days) { return days == 0 ? "Never" : days == 365 ? "1 year" : days / 30 + (days == 30 ? " month" : " months"); }
    private static String quality(int h) { return h == 360 ? "Small (360p)" : h == 480 ? "Normal (480p)" : h == 720 ? "Good (720p)" : "Full HD (1080p)"; }

    private static void changed(Runnable draw) {
        App app = App.get();
        app.prefs().edit().putLong(CHANGED, System.currentTimeMillis()).apply();
        draw.run();
        PcLink pc = app.pc();
        if (pc != null) app.bg(() -> { try { pc.post("/api/scenes/set", choices(), 15000); } catch (IOException ignored) { /* it goes with the next cards */ } });
    }

    static void settings(Activity a) {
        LinearLayout l = Ui.col(a);
        l.setPadding(Ui.dp(a, 16), 0, Ui.dp(a, 16), Ui.dp(a, 20));
        Runnable[] draw = new Runnable[1];
        draw[0] = () -> {
            App app = App.get();
            l.removeAllViews();
            LinearLayout g = Ui.group(a);
            Ui.switchRow(g, "Save the scenes of cards", "A small clip of each card's moment in the video. It still plays when you delete the video.", on(), (b, x) -> { app.prefs().edit().putBoolean(ON, x).apply(); changed(draw[0]); });
            if (on()) {
                Ui.pickRow(g, "Quality", quality(height()), v -> pick(a, "Quality", HEIGHTS, height(), Scenes::quality, k -> { app.prefs().edit().putInt(HEIGHT, k).apply(); changed(draw[0]); }));
                Ui.pickRow(g, "Delete a scene when its card comes back after", after(learned()), v -> pick(a, "Delete a scene when its card comes back after", DAYS, learned(), Scenes::after, k -> sure(a, k, () -> {
                    app.prefs().edit().putInt(LEARNED, k).apply(); changed(draw[0]); app.bg(() -> { forget(a); app.post(draw[0]); }); })));
                Ui.pickRow(g, "Most space on the phone", room() + " GB", v -> pick(a, "Most space on the phone", ROOM, room(), k -> k + " GB", k -> { app.prefs().edit().putInt(GB, k).apply(); app.bg(() -> { synchronized (ONE) { tidy(); } app.post(draw[0]); }); }));
            }
            l.addView(g);
            int n = all().size();
            l.addView(Ui.hint(a, (n == 0 ? "No scenes on the phone yet. They come with the cards that are due." : n + (n == 1 ? " scene" : " scenes") + " on the phone, " + Math.max(1, size() >> 20) + " MB.")
                    + " Quality and deleting are the same on the PC (Settings → Cards & Anki). A new quality counts for scenes saved from now on."));
            if (n > 0) l.addView(Kit.textButton(a, "Delete the scenes on the phone", "Delete the scenes on the phone", false, v -> Ui.dialog(a).setTitle("Delete " + n + (n == 1 ? " scene?" : " scenes?")).setMessage("Those the PC has can come back. The ones cut on the phone are gone when their video is gone.")
                    .setPositiveButton("Delete", (d, w) -> { for (long x : all()) drop(x); draw[0].run(); }).setNegativeButton("Cancel", null).show()));
        };
        draw[0].run();
        Ui.sheet(a, "Scenes of your cards", Ui.scroll(a, l), false);
    }

    private interface Name { String of(int v); }

    private static void pick(Activity a, String title, int[] vs, int now, Name name, java.util.function.IntConsumer then) {
        String[] s = new String[vs.length];
        int at = -1;
        for (int i = 0; i < vs.length; i++) { s[i] = name.of(vs[i]); if (vs[i] == now) at = i; }
        Ui.choose(a, title, s, at, k -> then.accept(vs[k]));
    }

    /** A shorter time may delete clips at once: how many, first. */
    private static void sure(Activity a, int days, Runnable then) {
        App app = App.get();
        app.bg(() -> {
            int n = 0;
            try { n = learned(a, all(), days).size(); } catch (IOException | RuntimeException ignored) { /* AnkiDroid is not there: nothing goes now */ }
            int go = n;
            app.post(() -> {
                if (Ui.gone(a)) return;
                if (go == 0) then.run();
                else Ui.dialog(a).setTitle("Delete " + go + (go == 1 ? " saved scene?" : " saved scenes?")).setMessage("Their cards already come back after " + after(days) + " or later. If the video is gone too, the scene cannot be made again.")
                        .setPositiveButton("Delete", (d, w) -> then.run()).setNegativeButton("Cancel", null).show();
            });
        });
    }
}
