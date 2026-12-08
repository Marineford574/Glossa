package com.batchmine.pocket;

import android.app.Dialog;
import android.content.SharedPreferences;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.batchmine.pocket.core.Json;
import com.batchmine.pocket.core.PcLink;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * What the phone takes from the PC's own lists (8 Dec 2026):
 *  - Listen: the PC's podcasts, episodes downloaded there are streamed from it with their transcripts as subtitles, the others play from
 *    their own address; where you stopped goes back to the PC's podcast list.
 *  - Continue from the PC: what you were watching or listening to on the PC, on Home, one tap to go on from there.
 *  - Search lines: the PC's sentence search over all your videos and books; a video line plays from its second (like Clips on the PC).
 */
final class PcMedia {
    private PcMedia() { }

    static void register() {
        Extras.homeCard("pc_continue", 50, PcMedia::continueCard);
        Extras.syncPart("pc_media", new Extras.SyncPart() {
            @Override public void push(Map<String, Object> extra) {
                App app = App.get();
                SharedPreferences sp = app.prefs();
                Map<String, Object> pp = new LinkedHashMap<>();
                File[] vs = app.videoDir().listFiles((d, n) -> Player.isVideo(n));
                if (vs != null) for (File f : vs) {
                    String key = sp.getString("vpod_" + f.getName(), "");
                    long t = sp.getLong("vpost_" + f.getName(), 0);
                    if (key.isEmpty() || t <= 0) continue;
                    List<Object> row = new ArrayList<>();
                    row.add((double) sp.getFloat("vpos_" + f.getName(), 0));
                    row.add((double) sp.getFloat("vdur_" + f.getName(), 0));
                    row.add((double) t);
                    row.add(sp.getBoolean("vdone_" + f.getName(), false));
                    pp.put(key, row);
                }
                if (!pp.isEmpty()) extra.put("podcast_pos", pp);
            }

            @Override public void pulled(Map<String, Object> extra) {
                if (extra.containsKey("continue"))
                    App.get().prefs().edit().putString("pc_continue_" + App.get().lang(), Json.write(Json.arr(extra.get("continue")))).apply();
            }
        });
    }

    // ---------------------------------------------------------------- Continue from the PC (Home)
    private static void continueCard(MainActivity a, LinearLayout page) {
        App app = App.get();
        if (app.pc() == null) return;
        SharedPreferences sp = app.prefs();
        List<Object> items = Json.arr(Json.parse(sp.getString("pc_continue_" + app.lang(), "[]")));
        List<Map<String, Object>> show = new ArrayList<>();
        for (Object o : items) {
            Map<String, Object> v = Json.obj(o);
            String name = Json.str(v.get("name"), "");
            File have = Stream.local(name);
            long t = (long) Json.num(v.get("t"), 0);
            if (have != null && (sp.getLong("vpost_" + have.getName(), 0) >= t || t == 0) && sp.getFloat("vpos_" + have.getName(), 0) > 5) continue;   // the phone's own Continue has it
            show.add(v);
            if (show.size() >= 3) break;
        }
        if (show.isEmpty()) return;
        Kit.add(page, Kit.sectionHead(a, "Continue from the PC", null, null), 8);
        for (Map<String, Object> v : show) {
            boolean pod = "podcast".equals(Json.str(v.get("kind"), ""));
            String title = Json.str(v.get("title"), Json.str(v.get("name"), "?"));
            String series = Json.str(v.get("series"), "");
            double pos = Json.num(v.get("pos"), 0), dur = Json.num(v.get("dur"), 0);
            String sub = (series.isEmpty() || series.equalsIgnoreCase(title) ? "" : series + " · ") + (pod ? "🎧 " : "") + (dur > 30 ? Ui.time(Math.max(0, dur - pos)) + " left" : "at " + Ui.time(pos)) + " · on the PC";
            TextView play = Ui.text(a, "▶", 18, Ui.ON_ACC);
            play.setGravity(android.view.Gravity.CENTER);
            play.setBackground(Ui.round(Ui.ACCENT, Ui.dp(a, 20)));
            Kit.add(page, Kit.pictureRow(a, Kit.sized(play, 40, 40), title, sub, null,
                    x -> Stream.play(a, v, -1, pod ? Json.str(v.get("show"), "") + "/" + Json.str(v.get("ep"), "") : null, null), null), 8);
        }
        page.addView(new android.view.View(a), new LinearLayout.LayoutParams(1, Ui.dp(a, Kit.GAP - 8)));
    }

    // ---------------------------------------------------------------- Listen: the PC's podcasts
    static void podcasts(MainActivity a) {
        App app = App.get();
        PcLink pc = app.pc();
        if (pc == null) { Ui.toast(a, "Link the PC first (Settings → The PC)"); return; }
        String lang = app.lang();
        Ui.toast(a, "Asking the PC…");
        app.bg(() -> {
            try {
                List<Object> shows = Json.arr(pc.get("/api/pocket/podcasts?lang=" + PcLink.enc(lang), 30000).get("shows"));
                app.post(() -> showList(a, shows));
            } catch (IOException e) { app.post(() -> Ui.alert(a, "Could not reach the PC", MainActivity.explain(e))); }
        });
    }

    private static void showList(MainActivity a, List<Object> shows) {
        if (shows.isEmpty()) { Ui.alert(a, "Podcasts on the PC", "None in " + Kit.langName(App.get().lang()) + " yet: subscribe on the PC (Listen → Podcasts)."); return; }
        LinearLayout l = Ui.col(a);
        l.setPadding(Ui.dp(a, 12), 0, Ui.dp(a, 12), Ui.dp(a, 14));
        Dialog[] d = new Dialog[1];
        for (Object o : shows) {
            Map<String, Object> sh = Json.obj(o);
            List<Object> eps = Json.arr(sh.get("episodes"));
            int dl = 0, fresh = 0;
            for (Object e : eps) { Map<String, Object> em = Json.obj(e); if (em.containsKey("id")) dl++; if (!Json.bool(em.get("done"), false) && Json.num(em.get("pos"), 0) < 5) fresh++; }
            String sub = eps.size() + " episodes" + (dl > 0 ? " · " + dl + " downloaded on the PC" : "") + (fresh > 0 ? " · " + fresh + " not heard" : "");
            Ui.add(l, Ui.item(a, Json.str(sh.get("title"), "?"), sub, v -> { Ui.dismiss(d[0]); episodes(a, sh, shows); }), 6);
        }
        d[0] = Ui.sheet(a, "Podcasts on the PC", Ui.scroll(a, l), true);
    }

    private static void episodes(MainActivity a, Map<String, Object> sh, List<Object> all) {
        LinearLayout l = Ui.col(a);
        l.setPadding(Ui.dp(a, 12), 0, Ui.dp(a, 12), Ui.dp(a, 14));
        Dialog[] d = new Dialog[1];
        l.addView(Ui.small(a, "‹ All podcasts", v -> { Ui.dismiss(d[0]); showList(a, all); }));
        String sid = Json.str(sh.get("show"), "");
        for (Object o : Json.arr(sh.get("episodes"))) {
            Map<String, Object> e = Json.obj(o);
            boolean onPc = e.containsKey("id");
            double pos = Json.num(e.get("pos"), 0), dur = Json.num(e.get("dur"), 0);
            long date = (long) Json.num(e.get("date"), 0);
            List<String> bits = new ArrayList<>();
            if (date > 0) bits.add(new java.text.SimpleDateFormat("d MMM yyyy", Locale.getDefault()).format(new java.util.Date(date * 1000)));
            if (dur > 0) bits.add(Ui.time(dur));
            if (Json.bool(e.get("done"), false)) bits.add("heard"); else if (pos > 5) bits.add("at " + Ui.time(pos));
            bits.add(onPc ? (Json.arr(e.get("subs")).isEmpty() ? "on the PC" : "on the PC, with transcript") : "online");
            String head = (Json.bool(e.get("done"), false) ? "✓  " : "") + Json.str(e.get("title"), "?");
            Ui.add(l, Ui.item(a, head, android.text.TextUtils.join(" · ", bits), v -> {
                Ui.dismiss(d[0]);
                Map<String, Object> item = new LinkedHashMap<>(e);
                item.put("series", Json.str(sh.get("title"), ""));
                String key = sid + "/" + Json.str(e.get("ep"), "");
                if (onPc) { Stream.play(a, item, -1, key, null); return; }
                String url = Json.str(e.get("url"), "");
                if (url.isEmpty()) { Ui.toast(a, "This episode has no address"); return; }
                String ext = url.replaceAll("[?#].*$", "").replaceAll("^.*(\\.[A-Za-z0-9]{2,4})$", "$1");
                if (!ext.startsWith(".")) ext = ".mp3";
                item.put("name", Stream.safe(Json.str(e.get("title"), "episode")).replaceAll("\\s+", " ") + ext);
                Stream.play(a, item, -1, key, url);
            }), 6);
        }
        d[0] = Ui.sheet(a, Json.str(sh.get("title"), "Podcast"), Ui.scroll(a, l), true);
    }

    // ---------------------------------------------------------------- Search lines: the PC's sentence search
    static void search(MainActivity a, String start) {
        App app = App.get();
        PcLink pc = app.pc();
        if (pc == null) { Ui.toast(a, "Link the PC first (Settings → The PC)"); return; }
        LinearLayout l = Ui.col(a);
        l.setPadding(Ui.dp(a, 12), 0, Ui.dp(a, 12), Ui.dp(a, 14));
        android.widget.EditText q = Ui.input(a, start == null ? "" : start, "a word or words, e.g. andare via");
        q.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
        q.setSingleLine(true);
        LinearLayout res = Ui.col(a);
        Runnable go = () -> {
            String text = q.getText().toString().trim();
            if (text.isEmpty()) return;
            res.removeAllViews();
            res.addView(Ui.hint(a, "searching on the PC…"));
            String lang = app.lang();
            app.bg(() -> {
                try {
                    Map<String, Object> r = pc.get("/api/pocket/search?lang=" + PcLink.enc(lang) + "&q=" + PcLink.enc(text), 30000);
                    app.post(() -> results(a, res, Json.arr(r.get("results")), (int) Json.num(r.get("total"), 0)));
                } catch (IOException e) { app.post(() -> { res.removeAllViews(); res.addView(Ui.hint(a, MainActivity.explain(e))); }); }
            });
        };
        q.setOnEditorActionListener((v, id, ev) -> { go.run(); return true; });
        l.addView(q);
        Ui.add(l, Ui.small(a, "Search", v -> go.run()), 10);
        l.addView(Ui.hint(a, "Lines of your videos and books on the PC (its search index). Tap a video line to watch it from the PC at that moment; tap a book line to look its words up."));
        l.addView(res);
        Ui.sheet(a, "Search lines on the PC", Ui.scroll(a, l), true);
        if (start != null && !start.isEmpty()) go.run();
    }

    private static void results(MainActivity a, LinearLayout res, List<Object> rows, int total) {
        res.removeAllViews();
        if (rows.isEmpty()) { res.addView(Ui.hint(a, "Nothing found.")); return; }
        res.addView(Ui.hint(a, total > rows.size() ? rows.size() + " of " + total + " (the easiest first)" : rows.size() + " found (the easiest first)"));
        for (Object o : rows) {
            Map<String, Object> r = Json.obj(o);
            String text = Json.str(r.get("text"), "");
            android.text.SpannableString sp = new android.text.SpannableString(text);
            for (Object h : Json.arr(r.get("hl"))) {                    // the words searched for, in bold
                String w = Json.str(h, "").toLowerCase(Locale.ROOT);
                if (w.isEmpty()) continue;
                java.util.regex.Matcher m = java.util.regex.Pattern.compile("(?iu)(?<![\\p{L}])" + java.util.regex.Pattern.quote(w) + "(?![\\p{L}])").matcher(text);
                while (m.find()) sp.setSpan(new android.text.style.StyleSpan(android.graphics.Typeface.BOLD), m.start(), m.end(), 0);
            }
            boolean video = r.containsKey("id");
            Object unk = r.get("unknown");
            String sub = Json.str(r.get("name"), "") + " · " + Json.str(r.get("where"), "") + (unk instanceof Number ? " · " + ((Number) unk).intValue() + " new word(s)" : "") + (video ? " · ▶" : "");
            LinearLayout it = Ui.item(a, sp, sub, v -> {
                if (video) {
                    Map<String, Object> item = new LinkedHashMap<>(r);
                    item.put("name", Json.str(r.get("file"), ""));
                    Stream.play(a, item, Json.num(r.get("start"), 0), null, null);
                } else Lookup.open(a, text);
            });
            Ui.add(res, it, 6);
        }
    }
}
