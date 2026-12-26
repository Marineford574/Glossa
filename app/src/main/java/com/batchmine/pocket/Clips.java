package com.batchmine.pocket;

import android.app.Activity;
import android.app.Application;
import android.app.Dialog;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.method.LinkMovementMethod;
import android.text.style.ClickableSpan;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.batchmine.pocket.core.Json;
import com.batchmine.pocket.core.PcLink;
import com.batchmine.pocket.core.Plain;
import com.batchmine.pocket.core.Subs;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * A word in many clips (24 Dec 2026): the lines of your own videos that hold it, played one after the other. It takes the videos on the phone
 * and, when the PC answers, the ones there (its search index). A word said by five people in five scenes stays better than one read five times.
 */
final class Clips {
    /** One line of a video, on the phone (FILE) or on the PC (ITEM, a row of its search). */
    static final class Clip {
        String text = "", tr = "", name = "";
        double start, end, at;
        boolean scene;                                       // the saved scene of a card: FILE holds only this moment, which is at AT in the video
        int unknown;
        File file;
        Map<String, Object> item;
        final Set<String> hl = new HashSet<>();              // the words in it that were looked for, in small letters
        List<int[]> marks = new ArrayList<>();               // or the places in it (a grammar point)

        private String pcId() { return scene ? "" : item == null ? Convert.pcId(file) : Json.str(item.get("id"), ""); }

        Uri uri() {
            if (file != null) return Player.videoUri(file);
            String at = Stream.resolve(Stream.SCHEME + pcId());
            return Uri.parse(at == null ? "about:blank" : at);
        }

        String where() { return name + " · " + Ui.time(scene ? at : start); }

        Cards.Request card(String lang) {
            Cards.Request r = new Cards.Request();
            r.lang = lang; r.kind = "video"; r.sentence = text; r.translation = tr; r.title = name;
            if (scene) { r.kind = "text"; r.title = where(); return r; }
            r.video = uri().toString();
            r.videoName = file != null ? Vids.forPc(file) : Json.str(item.get("file"), "");
            r.start = start; r.end = end;
            return r;
        }
    }

    private static final int MOST = 60;
    static final String ON = "clips_on", AROUND = "clips_around", SLOW = "clips_slow";

    // ---------------------------------------------------------------- finding them
    /** Those of the phone. Off the screen's thread. */
    static List<Clip> here(Activity a, String lang, Set<String> cands) {
        List<Clip> out = new ArrayList<>();
        for (Lookup.Hit h : Lookup.find(a, lang, cands, MOST, true)) out.add(of(h));
        return out;
    }

    static Clip of(Lookup.Hit h) {
        Clip c = new Clip();
        double late = App.get().prefs().getFloat("delay_" + h.video.getName(), 0f);      // the subtitles were moved in the player
        c.text = h.text; c.name = Player.niceName(h.video); c.start = h.cue.start + late; c.end = h.cue.end + late;
        c.unknown = h.unknown; c.file = h.video; c.hl.addAll(h.hl);
        return c;
    }

    /** Those of the PC: ROWS of /api/pocket/search. One that is on the phone too plays from the phone. */
    static List<Clip> pc(List<Object> rows) {
        List<Clip> out = new ArrayList<>();
        for (Object o : rows) {
            Map<String, Object> r = Json.obj(o);
            if (Json.str(r.get("id"), "").isEmpty() || Json.str(r.get("text"), "").trim().isEmpty()) continue;       // a line of a book
            Map<String, Object> v = new LinkedHashMap<>(r);
            v.put("name", Json.str(r.get("file"), ""));                                      // as the lists of the PC's videos have it
            Clip c = new Clip();
            c.text = Json.str(r.get("text"), "").replaceAll("\\s+", " ").trim(); c.tr = Json.str(r.get("tr"), "");
            c.name = Json.str(r.get("name"), "");
            c.start = Json.num(r.get("start"), 0); c.end = Json.num(r.get("end"), 0);
            c.unknown = (int) Json.num(r.get("unknown"), 0);
            c.item = v;
            File have = Vids.local(v, null);
            if (have != null && !Stream.isStream(have)) c.file = have;
            if (r.get("m") != null) {                                                        // places in the text as it came
                c.text = Json.str(r.get("text"), "").replace('\n', ' ');
                c.marks = GramDeep.ranges(Json.arr(r.get("m")), c.text.length());
            } else for (Object w : Json.arr(r.get("hl"))) c.hl.add(Json.str(w, "").toLowerCase(Locale.ROOT));
            out.add(c);
        }
        return out;
    }

    /** One list of several: every line once, the easiest first, and not two in a row from the same video while there are others. */
    static List<Clip> mix(List<Clip> all, int most) {
        List<Clip> rest = new ArrayList<>();
        Set<String> had = new HashSet<>();
        for (Clip c : all) if (had.add(Plain.of(c.text).replaceAll("[^\\p{L}\\p{N}]+", " ").trim())) rest.add(c);
        rest.sort((x, y) -> x.unknown != y.unknown ? Integer.compare(x.unknown, y.unknown) : Integer.compare(Math.abs(x.text.length() - 50), Math.abs(y.text.length() - 50)));
        List<Clip> out = new ArrayList<>();
        String last = "";
        while (!rest.isEmpty() && out.size() < most) {
            int k = 0;
            while (k < rest.size() && rest.get(k).name.equals(last)) k++;
            Clip c = rest.remove(k < rest.size() ? k : 0);
            last = c.name;
            out.add(c);
        }
        return out;
    }

    /** From where to where it plays, in ms: a breath around the line, or some seconds with what is said before and after. */
    static int[] span(Clip c, boolean around) {
        double end = c.end > c.start ? Math.min(c.end, c.start + 15) : c.start + 4;
        return new int[]{(int) (Math.max(0, c.start - (around ? 5 : 0.3)) * 1000), (int) ((end + (around ? 4 : 0.45)) * 1000)};
    }

    // ---------------------------------------------------------------- opening it
    /** WORD in the videos of the phone and the PC. CANDS: its base forms. */
    static void open(Activity a, String lang, String word, Collection<String> cands) {
        App app = App.get();
        Clips s = new Clips(a, lang, word);
        s.say("Looking through your videos…");
        Set<String> cs = new LinkedHashSet<>();
        for (String c : cands) cs.add(c.toLowerCase(Locale.ROOT));
        cs.add(word.toLowerCase(Locale.ROOT));
        app.bg(() -> {
            List<Clip> all = new ArrayList<>(here(a, lang, cs));
            List<Clip> first = mix(all, MOST);
            PcLink pc = app.pc();
            if (!first.isEmpty()) app.post(() -> s.fill(first, pc == null ? "" : "Asking the PC for more…"));
            String no = "";
            if (pc != null) try {
                for (String q : cs) {                                                        // the base form, as the PC's index has it; else the word as it stands
                    List<Clip> more = pc(Json.arr(pc.get("/api/pocket/search?limit=120&lang=" + PcLink.enc(lang) + "&q=" + PcLink.enc(q), 30000).get("results")));
                    all.addAll(more);
                    if (!more.isEmpty()) break;
                }
            } catch (IOException e) { no = MainActivity.explain(e); } catch (RuntimeException e) { app.report("clips from the PC", e); no = "Its answer could not be read."; }
            String why = no;
            List<Clip> every = mix(all, MOST);
            app.post(() -> {
                if (every.isEmpty()) s.none(why, pc != null);
                else s.fill(every, why.isEmpty() ? "" : "Only from the phone. " + why);
            });
        });
    }

    /** These lines, one after the other (the results of a search). */
    static void play(Activity a, String lang, String title, List<Clip> cs) { new Clips(a, lang, title).fill(cs, ""); }

    static final class Found {
        final List<Clip> clips;
        final String note;                                   // why there are none, or why there may be more
        Found(List<Clip> clips, String note) { this.clips = clips; this.note = note; }
    }

    /** The lines that LOOK finds (off the screen's thread). EAR: each is heard first and its text comes with a tap. */
    static void ask(Activity a, String lang, String title, boolean ear, java.util.function.Supplier<Found> look) {
        Clips s = new Clips(a, lang, title);
        s.ear = ear;
        s.drawChips();
        s.say("Looking through your videos and podcasts…");
        App.get().bg(() -> {
            Found f = look.get();
            App.get().post(() -> {
                if (s.closed) return;
                if (!f.clips.isEmpty()) { s.fill(f.clips, f.note.isEmpty() ? "" : "Only from the phone. " + f.note); return; }
                s.stage.setVisibility(View.GONE);
                s.say(f.note);
            });
        });
    }

    // ---------------------------------------------------------------- the sheet
    private boolean ear;                                     // the text comes only after a tap
    private final Set<Clip> read = new HashSet<>();          // those whose text was looked at
    private final Activity a;
    private final String lang;
    private final Handler h = new Handler(Looper.getMainLooper());
    private final Dialog d;
    private final Film film;
    private final FrameLayout stage;
    private final TextView line, where, count, note;
    private final ImageView play;
    private final LinearLayout list, body, chips;
    private final Application.ActivityLifecycleCallbacks life;
    private List<Clip> clips = new ArrayList<>();
    private int at = -1;
    private int until;                                       // the clip ends here (ms)
    private boolean closed, converted, broken;
    private int skipped;                                     // clips in a row that would not play

    private Clips(Activity a, String lang, String title) {
        this.a = a; this.lang = lang;
        LinearLayout page = Ui.col(a);
        stage = new FrameLayout(a);
        stage.setBackgroundColor(0xFF000000);
        film = new Film(a);
        stage.addView(film, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        stage.setContentDescription("Play or pause");
        stage.setOnClickListener(v -> pause());
        android.util.DisplayMetrics m = a.getResources().getDisplayMetrics();
        page.addView(stage, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (int) Math.min(Math.min(m.widthPixels, Ui.dp(a, 600)) * 9f / 16, m.heightPixels * 0.36f)));
        LinearLayout l = Ui.col(a);
        l.setPadding(Ui.dp(a, 16), Ui.dp(a, 12), Ui.dp(a, 16), Ui.dp(a, 18));
        note = Ui.hint(a, "");
        l.addView(note);
        body = Ui.col(a);
        line = Ui.text(a, "", 20, Ui.TEXT);
        line.setGravity(Gravity.CENTER_HORIZONTAL);
        line.setMovementMethod(LinkMovementMethod.getInstance());
        line.setHighlightColor(0);
        body.addView(line);
        where = Ui.text(a, "", 13, Ui.DIM);
        where.setGravity(Gravity.CENTER_HORIZONTAL);
        where.setPadding(0, Ui.dp(a, 6), 0, 0);
        body.addView(where);
        LinearLayout bs = Ui.row(a);
        bs.setGravity(Gravity.CENTER);
        bs.setPadding(0, Ui.dp(a, 8), 0, Ui.dp(a, 4));
        play = (ImageView) Kit.iconButton(a, R.drawable.ic_pl_pause, "Play or pause", true, v -> pause());
        View[] all = {Kit.iconButton(a, R.drawable.ic_pl_replay, "Again", false, v -> again()), Kit.iconButton(a, R.drawable.ic_pl_prev, "The clip before", false, v -> go(at - 1)), play,
                Kit.iconButton(a, R.drawable.ic_pl_next, "The next clip", false, v -> go(at + 1))};
        for (View b : all) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Ui.dp(a, 48), Ui.dp(a, 48));
            lp.setMargins(Ui.dp(a, 7), 0, Ui.dp(a, 7), 0);
            bs.addView(b, lp);
        }
        count = Ui.text(a, "", 13, Ui.DIM);
        count.setMinWidth(Ui.dp(a, 62));
        count.setGravity(Gravity.CENTER);
        bs.addView(count, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        body.addView(bs);
        chips = Ui.col(a);
        body.addView(chips);
        list = Ui.col(a);
        list.setPadding(0, Ui.dp(a, 14), 0, 0);
        body.addView(list);
        body.setVisibility(View.GONE);
        l.addView(body);
        page.addView(Ui.scroll(a, l), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        d = Ui.sheet(a, title, page, true);
        boolean[] was = {false};
        Guide.on(d, "clips", open -> {                                          // it waits while the guide is open
            if (open) was[0] = film.isPlaying();
            if (was[0] && film.isPlaying() == open) pause();
        });
        if (d.getWindow() != null) d.getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        drawChips();
        film.exo.onReady = () -> skipped = 0;
        film.exo.onEnd = this::ended;
        film.exo.onFail = e -> fail(Exo.away(e));
        film.exo.onDeaf = (what, kind) -> fail(false);
        life = new Application.ActivityLifecycleCallbacks() {
            @Override public void onActivityPaused(Activity x) { if (x == a) { film.pause(); h.removeCallbacksAndMessages(null); draw(); } }
            @Override public void onActivityStopped(Activity x) { if (x == a) film.exo.rest(); }
            @Override public void onActivityStarted(Activity x) { if (x == a) film.exo.wake(); }
            @Override public void onActivityDestroyed(Activity x) { if (x == a) close(); }
            @Override public void onActivityCreated(Activity x, Bundle b) { }
            @Override public void onActivityResumed(Activity x) { }
            @Override public void onActivitySaveInstanceState(Activity x, Bundle b) { }
        };
        a.getApplication().registerActivityLifecycleCallbacks(life);
        d.setOnDismissListener(x -> close());
    }

    private void close() {
        if (closed) return;
        closed = true;
        h.removeCallbacksAndMessages(null);
        a.getApplication().unregisterActivityLifecycleCallbacks(life);
        film.release();
    }

    private void say(String s) { note.setText(s); note.setVisibility(s.isEmpty() ? View.GONE : View.VISIBLE); }

    private void none(String why, boolean pc) {
        if (closed) return;
        stage.setVisibility(View.GONE);
        say(!why.isEmpty() ? "None of the videos on the phone has it. " + why
                : pc ? "None of your videos has it, neither here nor on the PC. The PC searches the folders under its Sources."
                : "None of the videos on the phone has it. With the PC linked, its videos are searched too.");
    }

    /** The list, or a longer one while the first clip already plays. */
    private void fill(List<Clip> cs, String more) {
        if (closed) return;
        Clip now = at >= 0 ? clips.get(at) : null;
        List<Clip> to = new ArrayList<>(cs);
        if (now != null) {                                   // the ones already heard stay in front
            List<Clip> had = new ArrayList<>(clips.subList(0, at + 1));
            for (Clip c : had) to.removeIf(x -> x == c || x.text.equals(c.text));
            to.addAll(0, had);
        }
        clips = to;
        say(more);
        body.setVisibility(View.VISIBLE);
        if (now == null) go(0); else draw();
    }

    private void go(int k) {
        if (closed || k < 0 || k >= clips.size()) return;
        at = k;
        converted = broken = false;
        open(clips.get(k).uri());
        draw();
    }

    private void open(Uri u) {
        int[] s = span(clips.get(at), App.get().flag(AROUND, false));
        until = s[1];
        film.open(u, s[0], lang, -1);
        film.speed(App.get().flag(SLOW, false) ? 0.75f : 1f);
        film.start();
        tick();
    }

    private void tick() {
        h.removeCallbacksAndMessages(null);
        h.postDelayed(() -> {
            if (closed) return;
            if (film.isPlaying() && film.exo.ready() && film.getCurrentPosition() >= until) { film.pause(); ended(); return; }
            if (film.isPlaying()) tick(); else draw();
        }, 60);
    }

    /** The clip is over: the next one after a breath, when that is on. */
    private void ended() {
        h.removeCallbacksAndMessages(null);
        boolean waits = ear && at >= 0 && !read.contains(clips.get(at));                // hear it again, or see its text, before the next one comes
        if (!waits && App.get().flag(ON, true) && at + 1 < clips.size()) h.postDelayed(() -> go(at + 1), 1100);
        drawPlay();
    }

    private void again() {
        if (at < 0) return;
        if (broken) { go(at); return; }
        film.seekTo(span(clips.get(at), App.get().flag(AROUND, false))[0]);
        film.start();
        tick(); drawPlay();
    }

    private void pause() {
        if (at < 0) return;
        if (film.isPlaying()) { film.pause(); h.removeCallbacksAndMessages(null); drawPlay(); return; }
        if (broken || film.getCurrentPosition() >= until - 100) { again(); return; }
        film.start();
        tick(); drawPlay();
    }

    /** It does not play: one of the PC's is asked for converted, else the next one comes. AWAY: the PC does not answer. */
    private void fail(boolean away) {
        if (closed || at < 0) return;
        Clip c = clips.get(at);
        String id = c.pcId();
        if (!away && !converted && id != null && !id.isEmpty() && (c.file == null || Stream.isStream(c.file)) && App.get().pc() != null) {
            converted = true;
            open(Convert.stream(id, 720, lang));
            return;
        }
        film.pause();
        h.removeCallbacksAndMessages(null);
        broken = true;
        if (++skipped < 4 && at + 1 < clips.size()) {
            say("“" + c.name + "” " + (away ? "cannot be reached: the PC does not answer." : "cannot be played on this phone."));
            h.postDelayed(() -> go(at + 1), 600);
        } else say(away ? "The PC does not answer." : "These videos cannot be played on this phone.");
        drawPlay();
    }

    // ---------------------------------------------------------------- what is drawn
    private void drawPlay() {
        play.setImageResource(film.isPlaying() ? R.drawable.ic_pl_pause : R.drawable.ic_pl_play);
        play.setContentDescription(film.isPlaying() ? "Pause" : "Play");
    }

    private void draw() {
        if (closed || at < 0) return;
        Clip c = clips.get(at);
        boolean dark = ear && !read.contains(c);
        line.setText(dark ? "Tap here to see the text" : words(c, true));
        line.setTextColor(dark ? Ui.DIM : Ui.TEXT);
        line.setOnClickListener(dark ? v -> { read.add(c); draw(); if (!film.isPlaying()) again(); } : null);
        where.setText(c.where() + (c.item != null && c.file == null ? " · from the PC" : ""));
        count.setText((at + 1) + "/" + clips.size());
        drawPlay();
        list.removeAllViews();
        LinearLayout g = Ui.group(a);
        for (int k = 0; k < clips.size(); k++) {
            final int n = k;
            Clip x = clips.get(k);
            CharSequence t = ear && !read.contains(x) ? new SpannableString("Clip " + (k + 1)) : words(x, false);
            if (k == at) ((SpannableString) t).setSpan(new ForegroundColorSpan(Ui.ACCENT), 0, t.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            Ui.srow(g, t, x.where() + (x.unknown == 0 ? "" : " · " + x.unknown + " other new"), null, v -> go(n));
        }
        list.addView(g);
    }

    private void drawChips() {
        chips.removeAllViews();
        Flow f = new Flow(a, 8);
        f.addView(Kit.textButton(a, "Card from this line", "Card from this line", true, v -> card("")));
        f.addView(Kit.textButton(a, "Open the episode here", "Open the episode here", false, v -> episode()));
        f.addView(Kit.chip(a, "One after the other", App.get().flag(ON, true), v -> flip(ON, true)));
        f.addView(Kit.chip(a, "With what is around it", App.get().flag(AROUND, false), v -> { flip(AROUND, false); if (at >= 0) { until = span(clips.get(at), App.get().flag(AROUND, false))[1]; again(); } }));
        f.addView(Kit.chip(a, "Listen first", ear, v -> { ear = !ear; drawChips(); if (at >= 0) draw(); }));
        f.addView(Kit.chip(a, "Slower", App.get().flag(SLOW, false), v -> { flip(SLOW, false); film.speed(App.get().flag(SLOW, false) ? 0.75f : 1f); }));
        chips.addView(f);
    }

    private void flip(String key, boolean def) { App.get().prefs().edit().putBoolean(key, !App.get().flag(key, def)).apply(); drawChips(); }

    /** The word W at R is what was looked for. */
    private static boolean hit(Clip c, int[] r, String w) {
        for (int[] m : c.marks) if (r[0] < m[1] && m[0] < r[1]) return true;
        return c.hl.contains(w.toLowerCase(Locale.ROOT));
    }

    /** The line with the word looked for in colour; TAP: every word opens its word card. */
    private CharSequence words(Clip c, boolean tap) {
        SpannableString s = new SpannableString(c.text);
        for (int[] r : Subs.words(c.text)) {
            String w = c.text.substring(r[0], r[1]);
            if (hit(c, r, w)) {
                s.setSpan(new StyleSpan(Typeface.BOLD), r[0], r[1], Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                if (tap) s.setSpan(new ForegroundColorSpan(Ui.ACCENT), r[0], r[1], Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
            if (tap) s.setSpan(new ClickableSpan() {
                @Override public void onClick(View v) { card(w); }
                @Override public void updateDrawState(android.text.TextPaint p) { }
            }, r[0], r[1], Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        return s;
    }

    /** The word card on this line, for W ("": the word looked for). */
    private void card(String w) {
        if (at < 0) return;
        film.pause();
        h.removeCallbacksAndMessages(null);
        drawPlay();
        Clip c = clips.get(at);
        if (w.isEmpty()) for (int[] r : Subs.words(c.text)) { String x = c.text.substring(r[0], r[1]); if (hit(c, r, x)) { w = x; break; } }
        if (w.isEmpty()) { Ui.toast(a, "Tap the word in the line"); return; }
        WordSheet.show(a, lang, w, c.card(lang), null);
    }

    private void episode() {
        if (at < 0) return;
        Clip c = clips.get(at);
        if (c.scene) {                                       // the whole video, when it is still somewhere
            File have = c.item == null ? null : Vids.local(c.item, null);
            if (have == null && (c.item == null || App.get().pc() == null)) { Ui.toast(a, "Only this scene is kept: the video is not here any more"); return; }
            Ui.dismiss(d);
            if (have != null) Stream.open(a, have, c.at, null); else Stream.play(a, c.item, c.at, null, null);
            return;
        }
        Ui.dismiss(d);
        if (c.file != null) Stream.open(a, c.file, c.start, null);
        else Stream.play(a, c.item, c.start, null, null);
    }
}
