package com.batchmine.pocket;

import android.app.Dialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The calendar (25 Dec 2026): a month with the time of every day, the darker the more, and under it what the chosen day held: videos, podcasts and
 * books with their time, and the cards made. The PC's days (with what the phone sent there) and the phone's own are put together; days older than a
 * month are kept in one file, so the calendar does not forget.
 */
final class DayCal {
    private DayCal() { }

    /** What a day held, in seconds. */
    static final class Day {
        int watch, read, listen, cards;
        final Map<String, Integer> items = new LinkedHashMap<>();             // of this phone: "v:<file>", "b:<id>" -> seconds
        int all() { return watch + read + listen; }
    }

    // ---------------------------------------------------------------- the days of the phone
    private static File file() { return new File(App.get().dir("words"), "days.json"); }      // (the folder that goes into the backups)
    private static Map<String, Object> old;

    private static synchronized Map<String, Object> old() {
        if (old == null) {
            try { old = Json.obj(Json.parse(new String(Files.readAllBytes(file().toPath()), StandardCharsets.UTF_8))); }
            catch (IOException | RuntimeException e) { old = new LinkedHashMap<>(); }
        }
        return old;
    }

    static synchronized void forgetForTest() { old = null; }

    /** Writes down "sw_<day>_<kind>" and "swd_<day>_<item>" that leave the preferences. -> false: it did not work, they stay there. */
    static synchronized boolean keep(Map<String, Integer> days) {
        Map<String, Object> m = new LinkedHashMap<>(old());
        for (Map.Entry<String, Integer> e : days.entrySet()) {
            boolean it = e.getKey().startsWith("swd_");
            int at = it ? 4 : 3;
            String day = e.getKey().substring(at, at + 10), k = e.getKey().substring(at + 11);
            Map<String, Object> d = new LinkedHashMap<>(Json.obj(m.get(day)));
            if (it) { Map<String, Object> i = new LinkedHashMap<>(Json.obj(d.get("items"))); i.put(k, (double) e.getValue()); d.put("items", i); }
            else d.put(k, (double) e.getValue());
            m.put(day, d);
        }
        try {
            File tmp = new File(file().getPath() + ".tmp");
            Files.write(tmp.toPath(), Json.write(m).getBytes(StandardCharsets.UTF_8));
            Files.move(tmp.toPath(), file().toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            old = m;
            return true;
        } catch (IOException e) { App.get().report("the calendar was not written", e); return false; }
    }

    private static String key(String lang) { return "actcal_" + lang; }

    /** Every day that holds something: what the PC knows (the phone's time is in it once it was sent) and what is on the phone. */
    static Map<String, Day> days(String lang) {
        Map<String, Day> out = new LinkedHashMap<>();
        for (Map.Entry<String, Object> e : old().entrySet()) {
            Day d = out.computeIfAbsent(e.getKey(), k -> new Day());
            Map<String, Object> m = Json.obj(e.getValue());
            d.watch = (int) Json.num(m.get("watch"), 0); d.read = (int) Json.num(m.get("read"), 0);
            for (Map.Entry<String, Object> i : Json.obj(m.get("items")).entrySet()) d.items.put(i.getKey(), (int) Json.num(i.getValue(), 0));
        }
        SharedPreferences sp = App.get().prefs();
        for (Map.Entry<String, ?> e : sp.getAll().entrySet()) {
            String k = e.getKey();
            if (!(e.getValue() instanceof Integer) || (Integer) e.getValue() <= 0) continue;
            int n = (Integer) e.getValue();
            if (k.startsWith("sw_20") && k.length() > 14) {
                Day d = out.computeIfAbsent(k.substring(3, 13), x -> new Day());
                if (k.endsWith("_watch")) d.watch = n; else if (k.endsWith("_read")) d.read = n;
            } else if (k.startsWith("swd_20") && k.length() > 15) out.computeIfAbsent(k.substring(4, 14), x -> new Day()).items.put(k.substring(15), n);
            else if (k.startsWith("cards_20")) out.computeIfAbsent(k.substring(6), x -> new Day()).cards = n;
        }
        for (Map<String, Object> c : App.get().store(lang).pending()) {
            long t = (long) Json.num(c.get("made"), 0);
            if (t > 0) out.computeIfAbsent(Stopwatch.day(t), x -> new Day()).cards++;             // on their way to the PC
        }
        for (Map.Entry<String, Object> e : Json.obj(PcMore.raw(key(lang)).get("days")).entrySet()) {
            Day d = out.computeIfAbsent(e.getKey(), x -> new Day());
            Map<String, Object> m = Json.obj(e.getValue());
            d.watch = Math.max(d.watch, (int) Json.num(m.get("watch"), 0));
            d.read = Math.max(d.read, (int) Json.num(m.get("read"), 0));
            d.listen = Math.max(d.listen, (int) Json.num(m.get("listen"), 0));
            d.cards += (int) Json.num(m.get("cards"), 0);
        }
        return out;
    }

    // ---------------------------------------------------------------- the page
    /** Short enough for a small square: "45m" or "1:20h". */
    static String brief(int secs) {
        int m = Math.round(secs / 60f);
        return m < 60 ? m + "m" : String.format(Locale.ROOT, "%d:%02dh", m / 60, m % 60);
    }

    private static String say(Day d) {
        List<String> s = new ArrayList<>();
        if (d.watch >= 30) s.add(MainActivity.hm(d.watch) + " watched");
        if (d.listen >= 30) s.add(MainActivity.hm(d.listen) + " listened");
        if (d.read >= 30) s.add(MainActivity.hm(d.read) + " read");
        if (d.cards > 0) s.add(d.cards + (d.cards == 1 ? " card" : " cards"));
        return s.isEmpty() ? "Nothing on this day" : String.join(" · ", s);
    }

    private static String iso(Calendar c) { return Stopwatch.day(c.getTimeInMillis()); }

    static void open(MainActivity a, String day) { new Page(a, day); }

    static final class Page {
        final MainActivity a;
        final String lang = App.get().lang(), today = Stopwatch.day(System.currentTimeMillis());
        final Calendar month = Calendar.getInstance();
        final LinearLayout grid, under;
        final TextView name, sum;
        final View back, on;
        Map<String, Day> days;
        String day;
        Dialog d;

        Page(MainActivity a, String first) {
            this.a = a;
            day = first == null ? today : first;
            month.set(Integer.parseInt(day.substring(0, 4)), Integer.parseInt(day.substring(5, 7)) - 1, 1, 12, 0, 0);
            LinearLayout l = Ui.col(a);
            l.setPadding(Ui.dp(a, 12), 0, Ui.dp(a, 12), Ui.dp(a, 20));
            LinearLayout head = Ui.row(a);
            head.setGravity(Gravity.CENTER_VERTICAL);
            name = Ui.text(a, "", 18, Ui.TEXT);
            name.setTypeface(Ui.bold());
            back = turn("‹", "The month before", -1);
            on = turn("›", "The next month", 1);
            head.addView(back, new LinearLayout.LayoutParams(Ui.dp(a, 48), Ui.dp(a, 48)));
            name.setGravity(Gravity.CENTER);
            head.addView(name, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            head.addView(on, new LinearLayout.LayoutParams(Ui.dp(a, 48), Ui.dp(a, 48)));
            l.addView(head);
            grid = Ui.col(a);
            l.addView(grid);
            sum = Ui.text(a, "", 13, Ui.DIM);
            sum.setPadding(Ui.dp(a, 4), Ui.dp(a, 10), 0, Ui.dp(a, 14));
            l.addView(sum);
            under = Ui.col(a);
            l.addView(under);
            read();
            d = Ui.sheet(a, "Calendar", Ui.scroll(a, l), true);
            PcMore.refresh(key(lang), "/api/actcal?lang=" + PcLink.enc(lang), 60000, () -> { if (alive()) read(); });
        }

        boolean alive() { return d != null && d.isShowing() && !a.isFinishing(); }

        private View turn(String s, String label, int by) {
            TextView t = Ui.text(a, s, 26, Ui.TEXT);
            t.setGravity(Gravity.CENTER);
            t.setBackground(Ui.press(0, 0, Ui.dp(a, 24)));
            t.setContentDescription(label);
            t.setOnClickListener(v -> { month.add(Calendar.MONTH, by); draw(); });
            return t;
        }

        private void read() { days = days(lang); draw(); show(); }

        private void draw() {
            name.setText(new SimpleDateFormat("MMMM yyyy", Locale.ENGLISH).format(month.getTime()));
            String ym = iso(month).substring(0, 7), first = today;
            for (String k : days.keySet()) if (k.compareTo(first) < 0) first = k;
            allow(back, ym.compareTo(first.substring(0, 7)) > 0);
            allow(on, ym.compareTo(today.substring(0, 7)) < 0);
            grid.removeAllViews();
            LinearLayout names = Ui.row(a);
            for (String s : new String[]{"Mo", "Tu", "We", "Th", "Fr", "Sa", "Su"}) {
                TextView t = Ui.text(a, s, 12, Ui.DIM);
                t.setGravity(Gravity.CENTER);
                names.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            }
            Ui.add(grid, names, 4);
            int most = 30 * 60, n = month.getActualMaximum(Calendar.DAY_OF_MONTH), lead = (month.get(Calendar.DAY_OF_WEEK) + 5) % 7;
            Day all = new Day();
            int used = 0;
            for (int k = 1; k <= n; k++) {
                Day x = days.get(ym + String.format(Locale.ROOT, "-%02d", k));
                if (x == null) continue;
                most = Math.max(most, x.all());
                all.watch += x.watch; all.read += x.read; all.listen += x.listen; all.cards += x.cards;
                if (x.all() >= 60 || x.cards > 0) used++;
            }
            LinearLayout row = null;
            for (int k = 0; k < (lead + n + 6) / 7 * 7; k++) {
                if (k % 7 == 0) { row = Ui.row(a); Ui.add(grid, row, 4); }
                int dd = k - lead + 1;
                LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, Ui.dp(a, 54), 1f);
                if (k % 7 > 0) p.leftMargin = Ui.dp(a, 4);
                row.addView(dd < 1 || dd > n ? new View(a) : cell(ym + String.format(Locale.ROOT, "-%02d", dd), dd, most), p);
            }
            sum.setText(used == 0 ? "Nothing in this month." : say(all) + " · on " + used + (used == 1 ? " day" : " days"));
        }

        private void allow(View v, boolean yes) { v.setEnabled(yes); v.setAlpha(yes ? 1f : 0.3f); }

        private View cell(String k, int num, int most) {
            Day x = days.get(k);
            boolean ahead = k.compareTo(today) > 0, mine = k.equals(day);
            float part = x == null || x.all() < 60 ? 0 : 0.14f + 0.5f * x.all() / most;
            int fill = Ui.mix(Ui.CARD, Ui.ACCENT, part), ink = Ui.TEXT;
            LinearLayout c = Ui.col(a);
            c.setGravity(Gravity.CENTER);
            c.setBackground(ahead ? null : Ui.press(fill, mine ? Ui.TEXT : 0, Ui.dp(a, 10)));
            TextView t = Ui.text(a, String.valueOf(num), 14, ahead ? Ui.mix(Ui.BG, Ui.DIM, 0.6f) : ink);
            if (k.equals(today)) t.setTypeface(Ui.black());
            t.setGravity(Gravity.CENTER);
            c.addView(t);
            if (x != null && x.all() >= 60) {
                TextView m = Ui.text(a, brief(x.all()), 10, Ui.mix(fill, ink, 0.85f));
                m.setGravity(Gravity.CENTER);
                m.setSingleLine(true);
                c.addView(m);
            }
            FrameLayout f = new FrameLayout(a);
            f.addView(c, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            if (x != null && x.cards > 0) {                                     // a dot at the corner: cards were made
                View dot = new View(a);
                dot.setBackground(Ui.round(Ui.good(), 4));
                FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(Ui.dp(a, 7), Ui.dp(a, 7), Gravity.TOP | Gravity.END);
                p.topMargin = p.rightMargin = Ui.dp(a, 5);
                f.addView(dot, p);
            }
            if (ahead) return f;
            f.setContentDescription(date(k) + ", " + say(x == null ? new Day() : x) + (mine ? ", chosen" : ""));
            f.setOnClickListener(v -> { day = k; draw(); show(); });
            return f;
        }

        static String date(String k) {
            Calendar c = Calendar.getInstance();
            c.set(Integer.parseInt(k.substring(0, 4)), Integer.parseInt(k.substring(5, 7)) - 1, Integer.parseInt(k.substring(8, 10)), 12, 0, 0);
            return new SimpleDateFormat("EEEE, d MMMM", Locale.ENGLISH).format(new Date(c.getTimeInMillis()));
        }

        /** The chosen day under the month. */
        private void show() {
            String k = day;
            Day x = days.getOrDefault(k, new Day());
            under.removeAllViews();
            under.addView(Kit.sectionHead(a, k.equals(today) ? "Today" : date(k), null, null));
            TextView s = Ui.text(a, say(x), 13, Ui.DIM);
            s.setPadding(0, Ui.dp(a, 2), 0, Ui.dp(a, 10));
            under.addView(s);
            boolean pc = App.get().pc() != null;
            String ik = "calday_" + k, ck = "calcards_" + lang + "_" + k;
            Runnable again = () -> { if (alive() && day.equals(k)) show(); };
            if (pc && x.all() > 0) PcMore.refresh(ik, "/api/stopwatch/day?day=" + k, 60000, again);
            if (pc && x.cards > 0) PcMore.refresh(ck, "/api/day?lang=" + PcLink.enc(lang) + "&day=" + k, 60000, again);

            List<Object[]> rows = new ArrayList<>();                            // [seconds, view]
            int told = 0;
            for (Map.Entry<String, Integer> e : x.items.entrySet()) {
                if (e.getValue() < 30) continue;
                told += e.getValue();
                String it = e.getKey().substring(2);
                boolean book = e.getKey().startsWith("b:");
                File f = new File(App.get().videoDir(), it);
                String title = book ? book(it) : MainActivity.titleOf(f);
                String sub = book ? "" : Player.epOf(f).longLabel();
                View pic = Kit.sized(book ? Covers.of(a, it, title, "", 40, 60) : Thumbs.tile(a, f, title, 0f), book ? 40 : 72, book ? 60 : 44);
                boolean here = book ? new File(App.get().dir("books"), it + ".json").isFile() : f.isFile();
                rows.add(new Object[]{e.getValue(), Kit.pictureRow(a, pic, title, sub, time(e.getValue()), !here ? null : v -> {
                    Ui.dismiss(d);
                    if (book) a.startActivity(new android.content.Intent(a, Reader.class).putExtra("id", it)); else a.openVideo(f);
                }, null)});
            }
            for (Object o : Json.arr(PcMore.raw(ik).get("items"))) {
                Map<String, Object> m = Json.obj(o);
                int sec = (int) Json.num(m.get("sec"), 0);
                boolean book = "book".equals(m.get("kind"));
                String title = Json.str(m.get("title"), "?");
                told += sec;
                rows.add(new Object[]{sec, Kit.pictureRow(a, book ? Kit.sized(Covers.of(a, "pc" + Json.str(m.get("key"), "").replaceFirst("^b:", ""), title, "", 40, 60), 40, 60) : null, title, book ? "Read on the PC" : "Watched on the PC", time(sec), null, null)});
            }
            rows.sort((p, q) -> (Integer) q[0] - (Integer) p[0]);
            for (Object[] r : rows) Ui.add(under, (View) r[1], 8);
            if (x.all() - told >= 120 && told > 0) under.addView(Ui.hint(a, "And " + MainActivity.hm(x.all() - told) + " in things that were not noted down."));
            else if (told == 0 && x.all() >= 60) under.addView(Ui.hint(a, "What it was in was not noted down then."));

            List<Object> cs = Json.arr(PcMore.raw(ck).get("cards"));
            if (cs.isEmpty()) return;
            TextView h = Ui.title(a, cs.size() == 1 ? "1 card" : cs.size() + " cards");
            under.addView(h);
            LinearLayout g = Ui.card(a);
            for (int i = 0; i < cs.size(); i++) {
                Map<String, Object> m = Json.obj(cs.get(i));
                if (i > 0) { View line = new View(a); line.setBackgroundColor(Ui.LINE); g.addView(line, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1)); }
                LinearLayout r = Ui.col(a);
                r.setPadding(0, Ui.dp(a, 10), 0, Ui.dp(a, 10));
                TextView w = Ui.text(a, Json.str(m.get("word"), ""), 15, Ui.TEXT);
                w.setTypeface(Ui.medium());
                r.addView(w);
                String line = Json.str(m.get("sentence"), "").replaceAll("<[^>]+>", ""), from = Json.str(m.get("title"), "");
                if (!line.isEmpty()) r.addView(Ui.text(a, line, 14, Ui.mix(Ui.CARD, Ui.TEXT, 0.8f)));
                if (!from.isEmpty()) { TextView t = Ui.text(a, from, 12, Ui.DIM); t.setMaxLines(1); t.setEllipsize(TextUtils.TruncateAt.END); r.addView(t); }
                r.setOnClickListener(v -> {
                    Cards.Request q = new Cards.Request();
                    q.lang = lang; q.kind = "text"; q.sentence = line; q.title = from;
                    WordSheet.show(a, lang, Json.str(m.get("word"), ""), q, () -> { });
                });
                g.addView(r);
            }
            Ui.add(under, g, 8);
        }

        private TextView time(int sec) { TextView t = Ui.text(a, MainActivity.hm(sec), 13, Ui.DIM); t.setSingleLine(true); return t; }

        private Map<String, String> books;

        private String book(String id) {
            if (books == null) {
                books = new LinkedHashMap<>();
                for (String l : App.get().usedLangs()) for (MainActivity.BookInfo b : MainActivity.bookList(l)) books.put(b.id, b.title);
            }
            return books.getOrDefault(id, App.get().prefs().getString("btitle_" + id, "A book that is not on the phone any more"));
        }
    }
}
