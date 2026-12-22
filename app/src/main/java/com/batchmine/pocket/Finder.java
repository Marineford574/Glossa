package com.batchmine.pocket;

import android.app.Dialog;
import android.content.Intent;
import android.text.Editable;
import android.text.SpannableString;
import android.text.TextWatcher;
import android.text.style.StyleSpan;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.batchmine.pocket.core.Book;
import com.batchmine.pocket.core.Json;
import com.batchmine.pocket.core.Subs;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * One search for everything (22 Dec 2026), also with the PC off: videos, series, books, readers and podcasts by name, your saved words, the
 * settings, and the lines of the books and subtitles on the phone. The lines of the PC are one tap further, when it is on.
 */
final class Finder {
    private Finder() { }

    private static final class Found {
        final String title, sub, group; final Runnable open;
        Found(String group, String title, String sub, Runnable open) { this.group = group; this.title = title; this.sub = sub; this.open = open; }
    }

    /** Small letters without accents, as people type on a phone; as long as S, so places in one are places in the other. */
    static String plain(String s) {
        StringBuilder b = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            String d = java.text.Normalizer.normalize(String.valueOf(s.charAt(i)), java.text.Normalizer.Form.NFD).toLowerCase(Locale.ROOT);
            b.append(d.isEmpty() ? s.charAt(i) : d.charAt(0));
        }
        return b.toString();
    }

    private static boolean all(String plain, String[] parts) { for (String p : parts) if (!plain.contains(p)) return false; return true; }

    static void open(MainActivity a) {
        LinearLayout l = Ui.col(a);
        l.setPadding(Ui.dp(a, 16), 0, Ui.dp(a, 16), Ui.dp(a, 16));
        EditText q = Ui.input(a, "", "A title, a word, a line, a setting");
        q.setSingleLine(true);
        q.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
        Ui.add(l, q, 14);
        LinearLayout names = Ui.col(a), lines = Ui.col(a);
        l.addView(names);
        l.addView(lines);
        Dialog d = Ui.sheet(a, "Search", Ui.scroll(a, l), true);
        int[] turn = {0};
        Runnable[] later = new Runnable[1];
        q.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int i, int n, int m) { }
            @Override public void onTextChanged(CharSequence s, int i, int n, int m) { }
            @Override public void afterTextChanged(Editable e) {
                int my = ++turn[0];
                String text = e.toString().trim().replaceAll("\\s+", " ");
                if (later[0] != null) q.removeCallbacks(later[0]);
                names.removeAllViews();
                lines.removeAllViews();
                if (text.length() < 2) return;
                show(a, d, names, names(a, d, text), 4);
                later[0] = () -> lines(a, d, lines, text, () -> my == turn[0]);        // the lines when you stop typing
                q.postDelayed(later[0], 350);
            }
        });
        d.setOnDismissListener(x -> turn[0]++);
        if (d.getWindow() != null) d.getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE | android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        q.requestFocus();
    }

    /** What has the words in its name. */
    private static List<Found> names(MainActivity a, Dialog d, String text) {
        App app = App.get();
        String lang = app.lang();
        String[] ps = plain(text).split(" ");
        List<Found> out = new ArrayList<>();
        for (Map<String, Object> s : app.store(lang).saved()) {
            String w = Json.str(s.get("word"), ""), sn = Json.str(s.get("sentence"), "");
            if (!all(plain(w), ps)) continue;
            Cards.Request r = new Cards.Request();
            r.lang = lang; r.kind = "text"; r.sentence = sn; r.title = Json.str(s.get("source"), "");
            out.add(new Found("Your words", w, sn, () -> WordSheet.show(a, lang, w, r, null)));
        }
        java.util.Set<String> onPc = new java.util.HashSet<>();
        for (PcVideos.Series s : PcVideos.series(lang)) {
            for (PcVideos.Item i : s.eps) if (i.here != null) onPc.add(i.here.getName());
            if (all(plain(s.name), ps)) out.add(new Found("Videos", s.name, s.eps.size() + (s.eps.size() == 1 ? " video" : " episodes"), () -> { d.dismiss(); a.toPcSeries(s.key); }));
        }
        for (File f : a.myVideos()) if (!onPc.contains(f.getName()) && all(plain(a.vtitle(f) + " " + f.getName()), ps)) out.add(new Found("Videos", a.vtitle(f), "on this phone", () -> { d.dismiss(); a.openVideo(f); }));
        for (PcPods.Show s : PcPods.shows(lang)) for (PcPods.Ep e : s.eps) if (all(plain(e.title + " " + s.title), ps)) out.add(new Found("Podcasts", e.title, s.title, () -> { d.dismiss(); PcPods.play(a, e, -1); }));
        java.util.Set<String> mine = new java.util.HashSet<>();
        for (MainActivity.BookInfo b : a.bookList(lang)) { mine.add(b.id); if (all(plain(b.title), ps)) out.add(new Found("Books", b.title, "on this phone", () -> { d.dismiss(); a.openBook(b); })); }
        for (Object o : Json.arr(PcMore.raw("readers_" + lang).get("readers"))) {
            Map<String, Object> x = Json.obj(o);
            if (mine.contains("pc" + Json.str(x.get("key"), "-"))) continue;
            String author = Json.str(x.get("author"), "");
            if (all(plain(Json.str(x.get("title"), "") + " " + author), ps)) out.add(new Found("Readers & classics", Json.str(x.get("title"), "?"), author, () -> PcMore.about(a, x)));
        }
        for (String[] s : a.settingNames()) if (all(plain(s[0]), ps)) out.add(new Found("Settings", s[0], s[2], () -> { d.dismiss(); a.toSettings(s[1]); }));
        return out;
    }

    /** Group by group, at most MOST of each until "All …" is tapped. */
    private static void show(MainActivity a, Dialog d, LinearLayout l, List<Found> xs, int most) {
        String group = "";
        for (int i = 0; i < xs.size(); i++) {
            Found f = xs.get(i);
            if (!f.group.equals(group)) {
                group = f.group;
                Ui.add(l, Kit.sectionHead(a, group, null, null), 6);
                int end = i;
                while (end < xs.size() && xs.get(end).group.equals(group)) end++;
                LinearLayout g = Ui.col(a);
                l.addView(g);
                for (int k = i; k < Math.min(end, i + most); k++) row(a, g, xs.get(k));
                int from = i + most, to = end;
                if (to > from) {
                    View[] all = new View[1];
                    all[0] = Ui.flat(a, "All " + (to - i), v -> { g.removeView(all[0]); for (int k = from; k < Math.min(to, from + 100); k++) row(a, g, xs.get(k)); });
                    g.addView(all[0]);
                }
                l.addView(new View(a), new LinearLayout.LayoutParams(1, Ui.dp(a, 10)));
                i = end - 1;
            }
        }
    }

    private static void row(MainActivity a, LinearLayout g, Found f) { Ui.add(g, Kit.pictureRow(a, null, f.title, f.sub, null, v -> f.open.run(), null), 6); }

    interface Still { boolean wanted(); }

    /** The lines of the books and subtitles here that hold the words, and the way on to the PC's. */
    private static void lines(MainActivity a, Dialog d, LinearLayout l, String text, Still still) {
        App app = App.get();
        String lang = app.lang();
        l.removeAllViews();
        Ui.add(l, Kit.sectionHead(a, "Lines on this phone", null, null), 6);
        TextView wait = Ui.hint(a, "Looking…");
        l.addView(wait);
        if (app.pc() != null) l.addView(Ui.button(a, "Search the lines on the PC", v -> PcMedia.search(a, text)));
        app.bg(() -> {
            List<Lookup.Hit> hits = find(a, lang, text, 60, still);
            app.post(() -> {
                if (!still.wanted()) return;
                int at = l.indexOfChild(wait);
                l.removeView(wait);
                LinearLayout g = Ui.col(a);
                l.addView(g, at);
                g.setPadding(0, 0, 0, Ui.dp(a, 10));
                if (hits.isEmpty()) g.addView(Ui.hint(a, "No line of your books and subtitles here has this."));
                for (Lookup.Hit h : hits) {
                    SpannableString s = new SpannableString(h.text);
                    String p = plain(h.text);
                    for (String w : plain(text).split(" ")) for (int i = p.indexOf(w); i >= 0; i = p.indexOf(w, i + w.length())) s.setSpan(new StyleSpan(android.graphics.Typeface.BOLD), i, i + w.length(), 0);
                    LinearLayout r = Kit.pictureRow(a, null, "", h.where, null, v -> {
                        if (h.video != null) { d.dismiss(); a.startActivity(new Intent(a, Player.class).putExtra("path", h.video.getPath()).putExtra("at", h.cue.start)); }
                        else Lookup.open(a, h.text);
                    }, null);
                    TextView t = (TextView) ((ViewGroup) r.getChildAt(0)).getChildAt(0);
                    t.setMaxLines(4);
                    t.setText(s);
                    Ui.add(g, r, 6);
                }
            });
        });
    }

    /** Whole sentences with every word of TEXT in them (a part of a word counts too), the shortest first. */
    static List<Lookup.Hit> find(MainActivity a, String lang, String text, int max, Still still) {
        App app = App.get();
        String[] ps = plain(text).split(" ");
        List<Lookup.Hit> out = new ArrayList<>();
        for (MainActivity.BookInfo bi : a.bookList(lang)) {
            if (!still.wanted() || out.size() >= max * 5) break;
            try {
                for (Book.Chapter c : Book.read(bi.file).chapters) for (String p : c.paras) {
                    if (!all(plain(p), ps)) continue;
                    for (String s : p.split("(?<=[.!?…»”\"。！？])\\s*(?=\\P{Ll})")) if (s.length() < 400 && all(plain(s), ps)) {
                        Lookup.Hit h = new Lookup.Hit();
                        h.text = s.trim(); h.where = bi.title + (c.title.isEmpty() ? "" : " · " + c.title);
                        out.add(h);
                    }
                }
            } catch (IOException | RuntimeException ignored) { /* an unreadable book is skipped */ }
        }
        for (File v : a.myVideos()) {
            if (!still.wanted() || out.size() >= max * 8) break;
            List<Subs.Cue> cs = Player.cuesOf(v, lang);
            if (cs != null) for (Subs.Cue c : cs) if (all(plain(c.text), ps)) {
                Lookup.Hit h = new Lookup.Hit();
                h.text = c.text.replaceAll("\\s+", " ").trim(); h.where = a.vtitle(v) + " · " + Ui.time(c.start); h.video = v; h.cue = c;
                out.add(h);
            }
        }
        out.sort((x, y) -> Integer.compare(x.text.length(), y.text.length()));
        return new ArrayList<>(out.subList(0, Math.min(max, out.size())));
    }
}
