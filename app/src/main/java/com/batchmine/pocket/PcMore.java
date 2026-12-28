package com.batchmine.pocket;

import android.content.Intent;
import android.net.Uri;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.batchmine.pocket.core.BookSort;
import com.batchmine.pocket.core.Json;
import com.batchmine.pocket.core.PcLink;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * More of the PC on the phone (21 Dec 2026): when the next episodes come (Watch), History (from Home), Readers &amp; classics (Read) and
 * the suggested YouTube videos (Watch → Discover). Each list is kept on the phone, so it is there at once and also with the PC off.
 */
final class PcMore {
    private PcMore() { }

    // ---------------------------------------------------------------- the lists, kept
    private static final Map<String, Map<String, Object>> RAW = new HashMap<>();
    private static final Map<String, Long> ASKED = new HashMap<>();
    private static final Map<String, String> ERR = new HashMap<>();          // why the last try did not work
    private static final Set<String> BUSY = new HashSet<>();

    private static File file(String key) { return new File(App.get().dir("pclists"), key.replaceAll("[^\\w-]", "_") + ".json"); }

    static Map<String, Object> raw(String key) {
        Map<String, Object> m = RAW.get(key);
        if (m == null) {
            try { m = Json.obj(Json.parse(new String(Files.readAllBytes(file(key).toPath()), StandardCharsets.UTF_8))); }
            catch (IOException | RuntimeException e) { m = new LinkedHashMap<>(); }
            RAW.put(key, m);
        }
        return m;
    }

    /** An answer that came another way (a POST), kept like the lists. */
    static void keep(String key, Map<String, Object> m) {
        RAW.put(key, m);
        String text = Json.write(m);
        App.get().bg(() -> { try { Files.write(file(key).toPath(), text.getBytes(StandardCharsets.UTF_8)); } catch (IOException e) { App.get().report("a list of the PC was not kept", e); } });
    }

    /** Asks for PATH when the last answer is older than MAXAGE (ms; 0: now); CHANGED runs on the screen's thread when there is something new to show. */
    static void refresh(String key, String path, long maxAge, Runnable changed) {
        App app = App.get();
        PcLink pc = app.pc();
        Long at = ASKED.get(key);
        if (pc == null || BUSY.contains(key) || at != null && System.currentTimeMillis() - at < maxAge) return;
        BUSY.add(key);
        app.bg(() -> {
            Map<String, Object> got = null;
            String err = "", js = "";
            try { got = pc.get(path, 90000); js = Json.write(got); }
            catch (IOException e) { err = String.valueOf(e.getMessage()).contains("answered 404") ? "The PC needs the newest Glossa for this." : MainActivity.explain(e); }
            Map<String, Object> m = got;
            String text = js, why = err;
            app.post(() -> {
                boolean first = !ASKED.containsKey(key), other = m != null && !text.equals(Json.write(raw(key))), sameErr = why.equals(ERR.getOrDefault(key, ""));
                BUSY.remove(key);
                ASKED.put(key, System.currentTimeMillis());
                ERR.put(key, why);
                if (other) {
                    RAW.put(key, m);
                    app.bg(() -> { try { Files.write(file(key).toPath(), text.getBytes(StandardCharsets.UTF_8)); } catch (IOException e) { app.report("a list of the PC was not kept", e); } });
                }
                if (first || other || !sameErr) changed.run();
            });
        });
    }

    private static Runnable redraw(MainActivity a) { return () -> { if (!a.isFinishing()) a.changed(); }; }

    /** What an empty list says: still asking, why it did not work, or NONE. */
    static String empty(String key, String asking, String none) {
        String e = ERR.getOrDefault(key, "");
        return !ASKED.containsKey(key) ? asking : e.isEmpty() ? none : e;
    }

    // ---------------------------------------------------------------- Coming next
    static String day(long secs, long now, boolean time) {
        Calendar d = Calendar.getInstance(), n = Calendar.getInstance();
        d.setTimeInMillis(secs * 1000);
        n.setTimeInMillis(now);
        for (Calendar c : new Calendar[]{d, n}) { c.set(Calendar.HOUR_OF_DAY, 12); c.set(Calendar.MINUTE, 0); c.set(Calendar.SECOND, 0); c.set(Calendar.MILLISECOND, 0); }
        int days = Math.round((d.getTimeInMillis() - n.getTimeInMillis()) / 86400000f);
        Date at = new Date(secs * 1000);
        String s = days == 0 ? "today" : days == 1 ? "tomorrow" : days == -1 ? "yesterday"
                : new SimpleDateFormat(days > 1 && days < 7 ? "EEEE" : d.get(Calendar.YEAR) == n.get(Calendar.YEAR) || days > 0 && days < 180 ? "d MMM" : "d MMM yyyy", Locale.ENGLISH).format(at);
        return s + (time ? " " + new SimpleDateFormat("HH:mm", Locale.ROOT).format(at) : "");
    }

    /** "Ep 9 subbed today 17:30": one date of the next episode, "" when there is none. */
    private static String date(Object o, String how, long now) {
        Map<String, Object> x = Json.obj(o);
        long t = (long) Json.num(x.get("t"), 0);
        if (t == 0) return "";
        int ep = (int) Json.num(x.get("ep"), 0);
        String s = (ep > 0 ? "Ep " + ep + " " : "") + (how.isEmpty() ? "" : how + " ");
        return s + (t * 1000 < now ? "is out" : day(t, now, Json.bool(x.get("exact"), false)));
    }

    /** The series with an episode coming, the soonest first; at most MAX (0: all). */
    static void coming(MainActivity a, LinearLayout l, int max, Runnable all) {
        App app = App.get();
        if (app.pc() == null) return;
        String key = "coming_" + app.lang();
        refresh(key, "/api/pocket/coming?lang=" + PcLink.enc(app.lang()), 10 * 60000, redraw(a));
        long now = System.currentTimeMillis();
        List<Object> show = new ArrayList<>();
        for (Object o : Json.arr(raw(key).get("items"))) {
            Map<String, Object> x = Json.obj(o);
            double t = Math.max(Json.num(Json.obj(x.get("sub")).get("t"), 0), Json.num(Json.obj(x.get("dub")).get("t"), 0));
            if (t * 1000 > now - 6 * 3600000L) show.add(o);                      // a list kept from last week does not show what is long out
        }
        if (show.isEmpty()) return;
        boolean cut = max > 0 && show.size() > max;
        Ui.add(l, Kit.sectionHead(a, "Coming next", cut ? "All " + show.size() : null, cut ? v -> all.run() : null), 8);
        for (Object o : cut ? show.subList(0, max) : show) {
            Map<String, Object> x = Json.obj(o);
            boolean two = Json.bool(x.get("made_elsewhere"), false);
            String sub = date(x.get("sub"), two ? "subbed" : "", now), dub = date(x.get("dub"), "dubbed", now), sid = Json.str(x.get("sid"), ""), name = Json.str(x.get("name"), "?");
            Ui.add(l, Kit.pictureRow(a, Kit.sized(a.pcPicture(0, name, 0f, "cover:" + sid), 104, 58), name, sub + (sub.isEmpty() || dub.isEmpty() ? "" : "\n") + dub, null, v -> a.openSeriesOf(sid), null), 8);
        }
    }

    /** The next episode to come out of all series, today or in the next two days: {when, series, "Ep 4 subbed", its id}; null when none does. */
    static String[] soon(MainActivity a) {
        App app = App.get();
        if (app.pc() == null) return null;
        String key = "coming_" + app.lang();
        refresh(key, "/api/pocket/coming?lang=" + PcLink.enc(app.lang()), 10 * 60000, redraw(a));
        long now = System.currentTimeMillis();
        double best = now + 2 * 86400000.0;
        String[] out = null;
        for (Object o : Json.arr(raw(key).get("items"))) for (String how : new String[]{"sub", "dub"}) {
            Map<String, Object> x = Json.obj(o), d = Json.obj(x.get(how));
            double t = Json.num(d.get("t"), 0) * 1000;
            if (t < now || t >= best) continue;
            best = t;
            String when = day((long) (t / 1000), now, false);
            int ep = (int) Json.num(d.get("ep"), 0);
            String kind = how.equals("dub") ? "dubbed" : Json.bool(x.get("made_elsewhere"), false) ? "subbed" : "";
            out = new String[]{when.substring(0, 1).toUpperCase(Locale.ROOT) + when.substring(1), Json.str(x.get("name"), "?"), ((ep > 0 ? "Ep " + ep + " " : "") + kind).trim(), Json.str(x.get("sid"), "")};
        }
        return out;
    }

    // ---------------------------------------------------------------- History
    private static int histKind;                        // 0 everything, 1 watched, 2 heard, 3 read
    private static int histShown = 60;

    static View history(MainActivity a, LinearLayout l) {
        App app = App.get();
        String key = "history_" + app.lang();
        refresh(key, "/api/pocket/history?n=300&lang=" + PcLink.enc(app.lang()), 60000, redraw(a));
        Ui.add(l, Kit.tabs(a, new String[]{"Everything", "Watched", "Heard", "Read"}, histKind, k -> { histKind = k; histShown = 60; a.changed(); }), 10);
        List<Map<String, Object>> rows = new ArrayList<>();
        String[] kinds = {"", "video", "audio", "text"};
        for (Object o : Json.arr(raw(key).get("items"))) if (histKind == 0 || kinds[histKind].equals(Json.str(Json.obj(o).get("type"), ""))) rows.add(Json.obj(o));
        if (rows.isEmpty()) {
            l.addView(Ui.hint(a, empty(key, "Asking the PC…", "Nothing here yet. What you watch, hear and read, here or on the PC, is listed by day.")));
            return Ui.scroll(a, l);
        }
        if (!ERR.getOrDefault(key, "").isEmpty()) Ui.add(l, Ui.hint(a, "The PC does not answer now: this is the list as it was."), 4);
        long now = System.currentTimeMillis();
        String last = "";
        for (int i = 0; i < Math.min(histShown, rows.size()); i++) {
            Map<String, Object> x = rows.get(i);
            long t = (long) Json.num(x.get("t"), 0);
            String day = day(t, now, false);
            if (!day.equals(last)) Ui.add(l, Kit.sectionHead(a, Character.toUpperCase(day.charAt(0)) + day.substring(1), null, null), 8);
            last = day;
            Ui.add(l, histRow(a, x, t), 8);
        }
        if (rows.size() > histShown) Kit.add(l, Ui.small(a, "Show more", v -> { histShown += 100; a.changed(); }));
        return Ui.scroll(a, l);
    }

    private static View histRow(MainActivity a, Map<String, Object> x, long t) {
        String type = Json.str(x.get("type"), ""), title = Json.str(x.get("title"), "?"), sub = Json.str(x.get("sub"), ""), id = Json.str(x.get("id"), "");
        double frac = Json.num(x.get("frac"), 0), min = Json.num(x.get("min"), 0);
        boolean done = Json.bool(x.get("done"), false);
        List<String> bits = new ArrayList<>();
        if (!sub.isEmpty() && !title.startsWith(sub)) bits.add(type.equals("video") ? title : sub);
        bits.add(new SimpleDateFormat("HH:mm", Locale.ROOT).format(new Date(t * 1000)));
        if (done) bits.add("✓ finished");
        else if (frac > 0) bits.add(Math.round(frac * 100) + "%");
        if (min >= 1) bits.add(Math.round(min) + " min");
        int cards = (int) Json.num(x.get("cards"), 0);
        if (cards > 0) bits.add(cards + (cards == 1 ? " card" : " cards"));
        String head = type.equals("video") && !sub.isEmpty() && !title.startsWith(sub) ? sub : title;      // a series first, then its episode
        View pic = type.equals("text") ? a.bookCover(x.get("key") == null ? "none" : "pc" + Json.str(x.get("key"), ""), title, 40, 56)
                : type.equals("audio") ? Kit.sized(a.pcPicture(0, sub.isEmpty() ? title : sub, (float) frac, "podcover:" + Json.str(x.get("show"), "")), 56, 56)
                : Kit.sized(id.isEmpty() ? a.pcPicture(0, head, done ? 1f : 0f, "none") : a.pcPicture(0, head, done ? 1f : 0f, "poster:" + id), 96, 54);
        return Kit.pictureRow(a, pic, head, String.join(" · ", bits), null, v -> histOpen(a, x), null);
    }

    private static void histOpen(MainActivity a, Map<String, Object> x) {
        App app = App.get();
        String type = Json.str(x.get("type"), ""), id = Json.str(x.get("id"), ""), key = Json.str(x.get("key"), ""), url = Json.str(x.get("url"), "");
        if (type.equals("video") && !id.isEmpty() && a.playPcId(id)) return;
        if (type.equals("audio"))
            for (PcPods.Show s : a.pods()) for (PcPods.Ep e : s.eps) if (e.key.equals(Json.str(x.get("show"), "") + "/" + Json.str(x.get("ep"), ""))) { PcPods.play(a, e, -1); return; }
        if (type.equals("text") && !key.isEmpty()) { readPc(a, key); return; }
        if (!url.isEmpty()) { a.askDownload(url); return; }
        Ui.toast(a, type.equals("video") ? "This video is not on the PC any more" : "It is not on the PC any more");
    }

    /** A Reader book of the PC: the copy on the phone when there is one, else copied first. */
    static void readPc(MainActivity a, String key) {
        App app = App.get();
        if (new File(app.dir("books"), "pc" + key + ".json").isFile()) a.startActivity(new Intent(a, Reader.class).putExtra("id", "pc" + key));
        else a.fetchPcBook(key, app.lang());
    }

    // ---------------------------------------------------------------- Readers & classics
    private static int rdView;                          // 0 for you, 1 essentials, 2 routes, 3 all
    private static int rdLevel;                         // 0 any
    private static String rdPeriod = "", rdTheme = "", rdFind = "", rdLang = "";
    private static int rdShown = 60;
    /** The ones being made on the PC for this phone: id → what it does now. */
    private static final Map<String, String> MAKING = new LinkedHashMap<>();

    /** Asks the PC for its readers now and then, so "What to read next" on Home has them before the page was ever opened. */
    static void askReaders(MainActivity a) {
        String lang = App.get().lang();
        refresh("readers_" + lang, "/api/pocket/readers?lang=" + PcLink.enc(lang), 6 * 3600000L, redraw(a));
    }

    /** The words about to be forgotten (the PC's word memory), kept for the review with the PC off. */
    static void askFading(MainActivity a) {
        String lang = App.get().lang();
        refresh("fading_" + lang, "/api/pocket/fading?lang=" + PcLink.enc(lang), 3 * 3600000L, redraw(a));
    }

    static View readers(MainActivity a, LinearLayout l) {
        App app = App.get();
        String lang = app.lang(), key = "readers_" + lang;
        if (!lang.equals(rdLang)) { rdLang = lang; rdLevel = 0; rdPeriod = rdTheme = rdFind = ""; rdShown = 60; }
        refresh(key, "/api/pocket/readers?lang=" + PcLink.enc(lang), 10 * 60000, redraw(a));
        Map<String, Object> r = raw(key);
        Map<String, Map<String, Object>> by = new LinkedHashMap<>();
        for (Object o : Json.arr(r.get("readers"))) by.put(Json.str(Json.obj(o).get("id"), ""), Json.obj(o));
        if (by.isEmpty()) {
            l.addView(Ui.hint(a, empty(key, "Asking the PC for its readers and classics…", "The PC has no readers or classics in " + Kit.langName(lang) + ".")));
            return Ui.scroll(a, l);
        }
        LinearLayout list = Ui.col(a);
        Runnable[] draw = new Runnable[1];
        Ui.add(l, Kit.search(a, rdFind, String.format(Locale.ENGLISH, "Find a title or an author (%,d)", by.size()), t -> { rdFind = t.trim(); rdShown = 60; draw[0].run(); }), 4);
        Ui.add(l, Kit.tabs(a, new String[]{"For you", "Essentials", "Routes", "All"}, rdView, k -> { rdView = k; rdShown = 60; rdFind = ""; a.changed(); }), 12);
        draw[0] = () -> {
            list.removeAllViews();
            if (!rdFind.isEmpty()) { rows(a, list, matching(by.values(), rdFind), names(r, "levels", "n"), draw[0], true); return; }
            if (rdView == 0) forYou(a, list, r, by);
            else if (rdView == 1) {
                List<Map<String, Object>> xs = new ArrayList<>();
                for (Map<String, Object> x : by.values()) if (Json.bool(x.get("canon"), false)) xs.add(x);
                list.addView(Ui.hint(a, xs.isEmpty() ? "No essentials are marked in this language yet: see All." : "The books people who know the literature would name first."));
                rows(a, list, xs, names(r, "levels", "n"), draw[0], false);
            } else if (rdView == 2) {
                List<Object> rs = Json.arr(r.get("routes"));
                if (rs.isEmpty()) list.addView(Ui.hint(a, "No reading routes in this language yet."));
                for (Object o : rs) {
                    Map<String, Object> x = Json.obj(o);
                    Ui.add(list, Kit.sectionHead(a, Json.str(x.get("name"), ""), null, null), 8);
                    list.addView(Ui.hint(a, Json.str(x.get("desc"), "")));
                    int n = 0;
                    for (Object s : Json.arr(x.get("steps"))) {
                        Map<String, Object> e = by.get(Json.str(Json.arr(s).get(0), ""));
                        if (e != null) Ui.add(list, reader(a, e, ++n + ". " + (Json.arr(s).size() > 1 ? Json.str(Json.arr(s).get(1), "") : "")), 8);
                    }
                }
            } else {
                Map<String, String> lv = names(r, "levels", "n"), pe = names(r, "periods", "key"), th = names(r, "themes", "key");
                List<View> fs = new ArrayList<>();
                fs.add(filter(a, "Level", lv, rdLevel == 0 ? "" : String.valueOf(rdLevel), k -> rdLevel = k.isEmpty() ? 0 : Integer.parseInt(k)));
                if (!pe.isEmpty()) fs.add(filter(a, "Period", pe, rdPeriod, k -> rdPeriod = k));
                if (!th.isEmpty()) fs.add(filter(a, "Theme", th, rdTheme, k -> rdTheme = k));
                Ui.add(list, a.strip(fs), 4);
                List<Map<String, Object>> xs = new ArrayList<>();
                for (Map<String, Object> x : by.values())
                    if ((rdLevel == 0 || Json.num(x.get("level"), 0) == rdLevel) && (rdPeriod.isEmpty() || rdPeriod.equals(x.get("period"))) && (rdTheme.isEmpty() || rdTheme.equals(x.get("theme")))) xs.add(x);
                rows(a, list, xs, lv, draw[0], true);
            }
        };
        draw[0].run();
        l.addView(list);
        return Ui.scroll(a, l);
    }

    private static void forYou(MainActivity a, LinearLayout list, Map<String, Object> r, Map<String, Map<String, Object>> by) {
        List<Map<String, Object>> had = new ArrayList<>();
        for (Map<String, Object> x : by.values()) if (MAKING.containsKey(Json.str(x.get("id"), "")) || x.get("key") != null) had.add(x);
        String level = Json.str(r.get("level"), "");
        List<Object> picks = Json.arr(r.get("picks"));
        if (!picks.isEmpty()) {
            Ui.add(list, Kit.sectionHead(a, "Suggested for you", null, null), 8);
            if (!level.isEmpty()) list.addView(Ui.hint(a, "Your level now: " + level));
            for (Object o : picks) { Map<String, Object> e = by.get(Json.str(Json.obj(o).get("id"), "")); if (e != null) Ui.add(list, reader(a, e, Json.str(Json.obj(o).get("reason"), "")), 2); }
        }
        if (!had.isEmpty()) {
            Ui.add(list, Kit.sectionHead(a, "Yours", null, null), 12);
            covers(a, list, had);
        }
        if (picks.isEmpty() && had.isEmpty()) list.addView(Ui.hint(a, "No suggestions in this language yet: choose one from Essentials or All."));
    }

    static List<Map<String, Object>> matching(java.util.Collection<Map<String, Object>> xs, String q) {
        String[] ws = plain(q).split("\\s+");
        List<Map<String, Object>> out = new ArrayList<>();
        next:
        for (Map<String, Object> x : xs) {
            String t = plain(Json.str(x.get("title"), "") + " " + Json.str(x.get("author"), ""));
            for (String w : ws) if (!t.contains(w)) continue next;
            out.add(x);
        }
        return out;
    }

    private static String plain(String s) { return com.batchmine.pocket.core.Plain.of(s).trim(); }

    private static Map<String, String> names(Map<String, Object> r, String what, String key) {
        Map<String, String> m = new LinkedHashMap<>();
        for (Object o : Json.arr(r.get(what))) {
            Object k = Json.obj(o).get(key);
            m.put(k instanceof Number ? String.valueOf(((Number) k).intValue()) : Json.str(k, ""), Json.str(Json.obj(o).get("name"), ""));
        }
        return m;
    }

    private interface Got { void it(String key); }

    private static TextView filter(MainActivity a, String what, Map<String, String> names, String now, Got then) {
        return Kit.chip(a, now.isEmpty() ? what + " ▾" : names.getOrDefault(now, now), !now.isEmpty(), v -> {
            List<String> keys = new ArrayList<>(names.keySet()), shown = new ArrayList<>();
            shown.add("Any");
            for (String k : keys) shown.add(names.get(k));
            Ui.choose(a, what, shown.toArray(new String[0]), now.isEmpty() ? 0 : keys.indexOf(now) + 1, k -> { then.it(k == 0 ? "" : keys.get(k - 1)); rdShown = 60; a.changed(); });
        });
    }

    /** A text of the PC's list, as something that can be sorted like the books. */
    private static final class Text extends BookSort.Row { Map<String, Object> x; }

    private static final String[][] RD_SORTS = {{"level", "By level"}, {"easy", "Easiest first"}, {"fit", "Best for learning"}, {"title", "Title"}, {"author", "Author"}, {"short", "Shortest first"},
            {"long", "Longest first"}, {"old", "Oldest first"}, {"new", "Newest first"}};

    /** The texts, in the chosen order, as covers or as a list. AGAIN draws them anew after a choice; COUNT: how many there are is said. */
    private static void rows(MainActivity a, LinearLayout list, List<Map<String, Object>> xs, Map<String, String> levels, Runnable again, boolean count) {
        if (xs.isEmpty()) { if (count) list.addView(Ui.hint(a, "Nothing fits. Try fewer words or another filter.")); return; }
        android.content.SharedPreferences sp = App.get().prefs();
        String by = sp.getString("rd_sort", "level");
        boolean asList = sp.getBoolean("rd_list", false);
        int at = 0;
        String[] names = new String[RD_SORTS.length];
        for (int i = 0; i < names.length; i++) { names[i] = RD_SORTS[i][1]; if (RD_SORTS[i][0].equals(by)) at = i; }
        int on = at;
        LinearLayout bar = Ui.row(a);
        bar.setGravity(android.view.Gravity.CENTER_VERTICAL);
        bar.addView(Kit.iconChip(a, R.drawable.ic_q_sort, names[on], "Sorted: " + names[on], false, v -> Ui.choose(a, "Sort the texts", names, on, i -> { sp.edit().putString("rd_sort", RD_SORTS[i][0]).apply(); again.run(); })));
        TextView n = Ui.text(a, count ? String.format(Locale.ENGLISH, "%,d", xs.size()) + (xs.size() == 1 ? " text" : " texts") : "", 13, Ui.DIM);
        n.setPadding(Ui.dp(a, 12), 0, 0, 0);
        bar.addView(n, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        bar.addView(Kit.views(a, new int[]{R.drawable.ic_q_covers, R.drawable.ic_q_list}, new String[]{"Covers", "List"}, asList ? 1 : 0, i -> { sp.edit().putBoolean("rd_list", i == 1).apply(); again.run(); }));
        Ui.add(list, bar, 12);
        List<Map<String, Object>> sorted = xs;
        if (on > 0) {
            List<Text> ts = new ArrayList<>();
            for (Map<String, Object> x : xs) {
                Text t = new Text();
                t.x = x; t.title = Json.str(x.get("title"), ""); t.author = Json.str(x.get("author"), "");
                t.known = x.get("pct") == null ? -1 : (int) Json.num(x.get("pct"), 0);
                t.chars = (long) Json.num(x.get("words"), 0);
                t.year = (int) Json.num(x.get("year"), 0);
                ts.add(t);
            }
            BookSort.sort(ts, by);
            sorted = new ArrayList<>();
            for (Text t : ts) sorted.add(t.x);
        }
        String was = "";
        List<Map<String, Object>> part = new ArrayList<>();
        for (int i = 0; i < Math.min(rdShown, sorted.size()); i++) {
            String lv = on > 0 ? "" : levels.getOrDefault(String.valueOf((int) Json.num(sorted.get(i).get("level"), 0)), "");
            if (!lv.equals(was)) {
                put(a, list, part, asList);
                Ui.add(list, Kit.sectionHead(a, lv, null, null), 8);
            }
            was = lv;
            part.add(sorted.get(i));
        }
        put(a, list, part, asList);
        if (sorted.size() > rdShown) Kit.add(list, Ui.button(a, "Show more", v -> { rdShown += 60; again.run(); }));
    }

    private static void put(MainActivity a, LinearLayout list, List<Map<String, Object>> part, boolean asList) {
        if (part.isEmpty()) return;
        if (asList) for (Map<String, Object> x : part) Ui.add(list, reader(a, x, null), 2); else covers(a, list, part);
        part.clear();
    }

    private static void covers(MainActivity a, LinearLayout list, List<Map<String, Object>> xs) {
        List<View> cells = new ArrayList<>();
        for (Map<String, Object> x : xs) {
            String now = MAKING.get(Json.str(x.get("id"), ""));
            cells.add(ReadLib.pick(a, x.get("key") == null ? "none" : "pc" + Json.str(x.get("key"), ""), Json.str(x.get("title"), "?"), now != null ? now : Json.str(x.get("author"), ""),
                    x.get("pct") == null ? -1 : (int) Json.num(x.get("pct"), 0), 0, v -> about(a, x)));
        }
        Ui.add(list, Kit.grid(a, cells, a.getResources().getConfiguration().screenWidthDp >= 600 ? 6 : 3, 14), 18);
    }

    private static boolean here(Map<String, Object> x) { return x.get("key") != null && new File(App.get().dir("books"), "pc" + Json.str(x.get("key"), "") + ".json").isFile(); }

    private static View reader(MainActivity a, Map<String, Object> x, String note) {
        String id = Json.str(x.get("id"), ""), title = Json.str(x.get("title"), "?"), author = Json.str(x.get("author"), ""), now = MAKING.get(id);
        List<String> bits = new ArrayList<>();
        if (!author.isEmpty()) bits.add(author);
        if (x.get("pct") != null) bits.add((int) Json.num(x.get("pct"), 0) + "% known");
        int words = (int) Json.num(x.get("words"), 0);
        if (words > 0) bits.add(words >= 1000 ? Math.round(words / 1000f) + "k words" : words + " words");
        String sub = now != null ? now : (note == null || note.isEmpty() ? "" : note + "\n") + String.join(" · ", bits);
        View end = now != null ? null : Kit.iconButton(a, here(x) ? R.drawable.ic_pl_play : R.drawable.ic_mn_down, (here(x) ? "Read " : "Get ") + title, false, v -> get(a, x));
        LinearLayout row = Kit.pictureRow(a, Covers.of(a, x.get("key") == null ? "none" : "pc" + Json.str(x.get("key"), ""), title, author, 52, 78), title, sub, end, v -> about(a, x), null);
        row.setBackground(Ui.press(0x00000000, 0, Ui.dp(a, 12)));
        row.setPadding(0, Ui.dp(a, 7), 0, Ui.dp(a, 7));
        return Guide.spot(row, "work");
    }

    /** What it is, why it matters, how hard it looks; and the button. */
    static void about(MainActivity a, Map<String, Object> x) {
        LinearLayout l = Ui.col(a);
        l.setPadding(Ui.dp(a, 16), 0, Ui.dp(a, 16), Ui.dp(a, 20));
        List<String> f = new ArrayList<>();
        String author = Json.str(x.get("author"), "");
        if (!author.isEmpty()) f.add(author);
        int year = (int) Json.num(x.get("year"), 0), words = (int) Json.num(x.get("words"), 0);
        if (year != 0) f.add(year < 0 ? -year + " BC" : String.valueOf(year));
        if (words > 0) f.add(String.format(Locale.ENGLISH, "%,d words, about %s", words, reading(words)));
        if (x.get("pct") != null) f.add("you know " + (int) Json.num(x.get("pct"), 0) + "% of its words");
        l.addView(Ui.hint(a, String.join(" · ", f)));
        String sum = Json.str(x.get("sum"), ""), why = Json.str(x.get("matters"), "");
        if (!sum.isEmpty()) Ui.add(l, Ui.text(a, sum, 16, Ui.TEXT), 14);
        if (!why.isEmpty()) {
            Ui.add(l, Kit.sectionHead(a, "Why it matters", null, null), 12);
            Ui.add(l, Ui.text(a, why, 15, Ui.TEXT), 16);
        }
        android.app.Dialog[] d = new android.app.Dialog[1];
        boolean making = MAKING.containsKey(Json.str(x.get("id"), ""));
        if (!making) Ui.add(l, Ui.primary(a, here(x) ? "Read" : "Get it on the phone", v -> { d[0].dismiss(); get(a, x); }), 20);
        if (!here(x) && !making && x.get("key") == null) l.addView(Ui.hint(a, "The PC fetches it and gets it ready: usually a minute or two, a long work takes longer. It lands in Your books here, and in the Reader on the PC."));
        d[0] = Ui.sheet(a, Json.str(x.get("title"), "?"), Ui.scroll(a, l), false);
        Guide.on(d[0], "work");
    }

    /** A reading time at an easy pace for a learner (120 words a minute). */
    static String reading(int words) { int m = Math.max(1, Math.round(words / 120f)); return m < 60 ? m + " min" : Math.round(m / 60f) + " h"; }

    /** Reads it when it is here, copies it when the PC has it, else the PC makes it first (and this goes on while other pages are open). */
    static void get(MainActivity a, Map<String, Object> x) {
        App app = App.get();
        String id = Json.str(x.get("id"), ""), title = Json.str(x.get("title"), "?"), lang = app.lang();
        if (x.get("key") != null) { readPc(a, Json.str(x.get("key"), "")); return; }
        if (app.pc() == null) { Ui.toast(a, "Link the PC first (Settings)"); return; }
        if (MAKING.containsKey(id)) return;
        MAKING.put(id, "Asking the PC…");
        a.changed();
        java.lang.ref.WeakReference<MainActivity> page = new java.lang.ref.WeakReference<>(a);
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("id", id);
        step(page, id, title, lang, body, 0, 0);
    }

    private static void step(java.lang.ref.WeakReference<MainActivity> page, String id, String title, String lang, Map<String, Object> start, int n, int lost) {
        App app = App.get();
        PcLink pc = app.pc();
        app.bg(() -> {
            Map<String, Object> r = null;
            IOException no = null;
            try {
                if (pc == null) throw new IOException("no PC is linked");
                r = start != null ? pc.post("/api/pocket/reader", start, 30000) : pc.get("/api/pocket/reader?id=" + PcLink.enc(id), 20000);
            } catch (IOException e) { no = e; }
            String st = r == null ? "" : Json.str(r.get("state"), "none"), key = r == null ? "" : Json.str(r.get("key"), "");
            if (st.equals("done") && !key.isEmpty()) {
                try {
                    com.batchmine.pocket.core.Book bk = com.batchmine.pocket.core.Book.fromJson(pc.get("/api/pocket/book?key=" + key + "&verse=1", 120000));
                    bk.id = "pc" + key;
                    if (bk.lang.isEmpty()) bk.lang = lang;
                    bk.write(new File(app.dir("books"), bk.id + ".json"));
                    app.post(() -> {
                        for (Object o : Json.arr(raw("readers_" + lang).get("readers"))) if (id.equals(Json.obj(o).get("id"))) Json.obj(o).put("key", key);
                        end(page, id, "“" + title + "” is on the phone, in Your books", "");
                    });
                    return;
                } catch (IOException e) { no = e; r = null; }
            }
            Map<String, Object> got = r;
            IOException err = no;
            app.post(() -> {
                if (got == null && (start != null || lost >= 20)) { end(page, id, "“" + title + "” could not be fetched", MainActivity.explain(err)); return; }
                if (st.equals("error") || st.equals("none")) { end(page, id, "“" + title + "” could not be made", Json.str(got.get("note"), "The PC stopped making it.")); return; }
                if (n > 700) { end(page, id, "“" + title + "” takes long", "The PC is still at it. Tap Get again later: it goes on from there."); return; }
                String say = got == null ? "The PC does not answer, trying again…" : st.equals("fetch") ? "The PC is fetching it…" : st.equals("audio") ? "Adding its sound…" : "Getting it ready to read…";
                if (!say.equals(MAKING.put(id, say))) show(page);
                new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(() -> step(page, id, title, lang, null, n + 1, got == null ? lost + 1 : 0), n < 20 ? 3000 : 6000);
            });
        });
    }

    private static void show(java.lang.ref.WeakReference<MainActivity> page) { MainActivity a = page.get(); if (a != null && !a.isFinishing() && a.inReaders()) a.changed(); }

    private static void end(java.lang.ref.WeakReference<MainActivity> page, String id, String head, String why) {
        MAKING.remove(id);
        MainActivity a = page.get();
        if (a == null || a.isFinishing()) { Ui.toast(App.get(), head); return; }
        show(page);
        if (why.isEmpty()) Ui.toast(a, head); else Ui.alert(a, head, why);
    }

    // ---------------------------------------------------------------- YouTube
    private static String ytTopic = "";                 // "" = For you
    /** A list of your own YouTube channel for the language, as the PC reads it: "" = none of them, recs, subs, later, pl:&lt;id&gt; (25 Dec 2026). */
    private static String ytKind = "", ytName = "";
    private static final String[][] YT_KINDS = {{"recs", "Recommended"}, {"subs", "Subscriptions"}, {"later", "Watch later"}};

    static void ytForgetForTest() { ytTopic = ytKind = ytName = ""; RAW.clear(); ASKED.clear(); ERR.clear(); BUSY.clear(); }

    private static void ytShow(MainActivity a, String topic, String kind, String name) { ytTopic = topic; ytKind = kind; ytName = name; a.changed(); }

    static void youtube(MainActivity a, LinearLayout l) {
        App app = App.get();
        Map<String, Object> mine = raw("yt_" + app.lang()), channel = Json.obj(mine.get("mine"));
        if (channel.isEmpty()) ytKind = "";                // (no channel for this language, or the PC's Glossa does not know them yet)
        String lang = app.lang(), key = "yt_" + lang + (!ytKind.isEmpty() ? "_mine_" + ytKind : ytTopic.isEmpty() ? "" : "_" + Integer.toHexString(ytTopic.toLowerCase(Locale.ROOT).hashCode()));
        String path = "/api/pocket/ytsuggest?lang=" + PcLink.enc(lang) + (!ytKind.isEmpty() ? "&kind=" + PcLink.enc(ytKind) : ytTopic.isEmpty() ? "" : "&q=" + PcLink.enc(ytTopic));
        Map<String, Object> r = raw(key);
        boolean running = Json.bool(r.get("running"), false);
        refresh(key, path, running ? 4000 : 5 * 60000, redraw(a));
        Ui.add(l, Kit.sectionHead(a, "YouTube for you", running ? null : "Refresh", running ? null : v -> {
            Map<String, Object> b = new LinkedHashMap<>();
            b.put("op", !ytKind.isEmpty() ? "feed" : ytTopic.isEmpty() ? "run" : "topic");
            if (!ytKind.isEmpty()) b.put("kind", ytKind); else if (!ytTopic.isEmpty()) b.put("q", ytTopic);
            change(a, lang, b, key, path);
        }), 8);
        Set<String> topics = new LinkedHashSet<>();
        for (Object o : Json.arr(mine.get("topics"))) topics.add(Json.str(o, ""));
        for (Object o : Json.arr(mine.get("recent"))) topics.add(Json.str(o, ""));
        if (!ytTopic.isEmpty()) topics.add(ytTopic);
        List<View> chips = new ArrayList<>();
        chips.add(Kit.chip(a, "For you", ytTopic.isEmpty() && ytKind.isEmpty(), v -> ytShow(a, "", "", "")));
        if (!channel.isEmpty()) {
            for (String[] k : YT_KINDS) chips.add(Kit.chip(a, k[1], k[0].equals(ytKind), v -> ytShow(a, "", k[0], k[1])));
            boolean list = ytKind.startsWith("pl:");
            chips.add(Kit.chip(a, list ? ytName : "Playlists…", list, v -> playlists(a, lang)));
        }
        for (String t : topics) chips.add(Kit.chip(a, t, ytKind.isEmpty() && t.equalsIgnoreCase(ytTopic), v -> ytShow(a, t, "", "")));
        chips.add(Kit.assist(a, "+ Topic", "Search YouTube for a topic", false, v -> topic(a, lang)));
        Ui.add(l, a.strip(chips), 4);
        List<Object> items = Json.arr(r.get("items"));
        String err = Json.str(r.get("error"), "");
        if (!ytKind.isEmpty()) l.addView(Ui.hint(a, (ytKind.equals("recs") ? "What YouTube suggests to " : ytKind.equals("subs") ? "New from the channels followed by " : ytName + " of ") + Json.str(channel.get("name"), "your channel") + "."));
        if (running) {
            l.addView(Ui.hint(a, "The PC is looking on YouTube. This takes a minute or so…"));
            again(a, l, key, path);
        } else if (items.isEmpty())
            l.addView(Ui.hint(a, !err.isEmpty() ? "The PC could not look: " + err : empty(key, "Asking the PC…", !ytKind.isEmpty() ? "Nothing here at the moment." : "Nothing yet. Tap Refresh and the PC looks for videos like the ones you watch, with subtitles in " + Kit.langName(lang) + ".")));
        List<View> cells = new ArrayList<>();
        for (Object o : items) {
            Map<String, Object> x = Json.obj(o);
            String title = Json.str(x.get("title"), "?");
            List<String> bits = new ArrayList<>();
            if (x.get("known") != null) bits.add(Math.round(Json.num(x.get("known"), 0)) + "% known");
            if (x.get("dur") != null) bits.add(Ui.time(Json.num(x.get("dur"), 0)));
            bits.add(Json.str(x.get("ch"), ""));
            cells.add(Kit.tile(a, a.pcPicture(92, title, 0f, "yt:" + Json.str(x.get("id"), "")), title, String.join(" · ", bits), v -> video(a, lang, x, key, path), null, true));
            if (cells.size() >= (ytKind.isEmpty() ? 24 : 60)) break;
        }
        if (!cells.isEmpty()) Kit.add(l, Kit.grid(a, cells, a.getResources().getConfiguration().screenWidthDp >= 600 ? 4 : 2, 10));
    }

    /** While the PC looks, it is asked every few seconds, as long as the page is open. */
    private static void again(MainActivity a, LinearLayout l, String key, String path) {
        l.postDelayed(() -> { if (!l.isAttachedToWindow()) return; refresh(key, path, 0, redraw(a)); again(a, l, key, path); }, 5000);
    }

    private static void change(MainActivity a, String lang, Map<String, Object> b, String key, String path) {
        App app = App.get();
        b.put("lang", lang);
        app.bg(() -> {
            try {
                Map<String, Object> r = app.pc().post("/api/pocket/ytsuggest", b, 30000);
                String say = Json.str(r.get("message"), "");
                app.post(() -> { if (a.isFinishing()) return; if (!say.isEmpty()) Ui.toast(a, say); refresh(key, path, 0, redraw(a)); });
            } catch (IOException e) { app.post(() -> Ui.toast(a, MainActivity.explain(e))); }
        });
    }

    private static void topic(MainActivity a, String lang) {
        android.widget.EditText t = Ui.input(a, "", "Cooking, history, chess…");
        t.setSingleLine(true);
        LinearLayout box = Ui.col(a);
        box.setPadding(Ui.dp(a, 20), Ui.dp(a, 8), Ui.dp(a, 20), 0);
        box.addView(t);
        Ui.dialog(a).setTitle("A topic to look for").setView(box).setNegativeButton("Cancel", null).setPositiveButton("Look", (d, w) -> {
            String q = t.getText().toString().replaceAll("\\s+", " ").trim();
            if (q.isEmpty()) return;
            ytTopic = q;
            ytKind = "";
            Map<String, Object> b = new LinkedHashMap<>();
            b.put("op", "topic"); b.put("q", q);
            String key = "yt_" + lang + "_" + Integer.toHexString(q.toLowerCase(Locale.ROOT).hashCode());
            change(a, lang, b, key, "/api/pocket/ytsuggest?lang=" + PcLink.enc(lang) + "&q=" + PcLink.enc(q));
        }).show();
    }

    private static void video(MainActivity a, String lang, Map<String, Object> x, String key, String path) {
        String url = Json.str(x.get("url"), ""), title = Json.str(x.get("title"), "?");
        List<String> names = new ArrayList<>();
        List<Runnable> acts = new ArrayList<>();
        File have = YtGet.have(url);
        if (have != null) { names.add("▶  Play it: it is on the phone"); acts.add(() -> a.openVideo(have)); }
        else if (YtGet.can(url)) { names.add("↓  Download on the phone, with subtitles"); acts.add(() -> YtGet.get(a, url, lang, title)); }
        if (have == null) { names.add(YtGet.can(url) ? "↓  Download through the PC" : "↓  Copy to the phone, with subtitles"); acts.add(() -> a.downloadFromLink(url, lang)); }
        names.add("Open in YouTube");
        acts.add(() -> { try { a.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url))); } catch (android.content.ActivityNotFoundException e) { Ui.toast(a, "No app opens this"); } });
        names.add("Add to To watch"); acts.add(() -> a.addToWatch(url));
        if (Json.bool(Json.obj(raw("yt_" + lang).get("mine")).get("later"), false)) { names.add("Add to YouTube's Watch later"); acts.add(() -> say(a, lang, x, "later", key, path)); }
        names.add("More like this"); acts.add(() -> say(a, lang, x, "like", key, path));
        names.add("Not this one"); acts.add(() -> say(a, lang, x, "hide", key, path));
        names.add("Nothing from " + Json.str(x.get("ch"), "this channel")); acts.add(() -> say(a, lang, x, "hide_ch", key, path));
        Ui.choose(a, title, names.toArray(new String[0]), -1, k -> acts.get(k).run());
    }

    private static void say(MainActivity a, String lang, Map<String, Object> x, String op, String key, String path) {
        Map<String, Object> b = new LinkedHashMap<>();
        b.put("op", op); b.put("video", x); b.put("id", x.get("id"));
        change(a, lang, b, key, path);
    }

    /** The channel's playlists, asked for now. */
    private static void playlists(MainActivity a, String lang) {
        App app = App.get();
        Ui.toast(a, "Asking the PC…");
        app.bg(() -> {
            try {
                List<Object> ps = Json.arr(app.pc().get("/api/pocket/ytsuggest?lang=" + PcLink.enc(lang) + "&kind=playlists", 60000).get("playlists"));
                app.post(() -> {
                    if (a.isFinishing()) return;
                    if (ps.isEmpty()) { Ui.toast(a, "This channel has no playlists."); return; }
                    String[] names = new String[ps.size()];
                    for (int k = 0; k < names.length; k++) { Map<String, Object> p = Json.obj(ps.get(k)); int n = (int) Json.num(p.get("n"), 0); names[k] = Json.str(p.get("title"), "?") + (n > 0 ? " · " + n : ""); }
                    Ui.choose(a, "Playlists", names, -1, k -> { Map<String, Object> p = Json.obj(ps.get(k)); ytShow(a, "", "pl:" + Json.str(p.get("id"), ""), Json.str(p.get("title"), "?")); });
                });
            } catch (IOException e) { app.post(() -> Ui.toast(a, MainActivity.explain(e))); }
        });
    }

    // ----------------------------------------------------------------

}
