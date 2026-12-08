package com.batchmine.pocket;

import android.app.Dialog;
import android.graphics.Typeface;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.batchmine.pocket.core.Json;
import com.batchmine.pocket.core.PcLink;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The PC's own lists on the phone (8 Dec 2026, round 3):
 *  - To watch: your To watch list (the same list as Watch → To watch on the PC; add a link or a title here, tick one off) and Up next
 *    (the next episode of each series you are in, streamed from the PC).
 *  - Statistics: this week against last week (cards by day, minutes watched, known words gained), Next words (what to watch or read next
 *    and the words that open it up) and Missing words (common words you do not know yet); a word opens the word card.
 */
final class PcLists {
    private PcLists() { }

    // ---------------------------------------------------------------- To watch + Up next
    static void toWatch(MainActivity a) {
        App app = App.get();
        PcLink pc = app.pc();
        if (pc == null) { Ui.toast(a, "Link the PC first (Settings → The PC)"); return; }
        LinearLayout l = Ui.col(a);
        l.setPadding(Ui.dp(a, 12), 0, Ui.dp(a, 12), Ui.dp(a, 14));
        LinearLayout res = Ui.col(a);
        String lang = app.lang();
        Runnable[] load = new Runnable[1];
        load[0] = () -> {
            res.removeAllViews();
            res.addView(Ui.hint(a, "asking the PC…"));
            app.bg(() -> {
                try {
                    Map<String, Object> r = pc.get("/api/pocket/towatch?lang=" + PcLink.enc(lang), 60000);
                    app.post(() -> drawToWatch(a, res, r, lang, load[0]));
                } catch (IOException e) { app.post(() -> { res.removeAllViews(); res.addView(Ui.hint(a, MainActivity.explain(e))); }); }
            });
        };
        EditText add = Ui.input(a, "", "a link or a title to watch later");
        add.setSingleLine(true);
        l.addView(add);
        Ui.add(l, Ui.small(a, "+ Add to To watch", v -> {
            String t = add.getText().toString().trim();
            if (t.isEmpty()) return;
            Map<String, Object> b = new LinkedHashMap<>();
            b.put("lang", lang); b.put("op", "add");
            if (t.matches("(?i)https?://\\S+")) b.put("link", t); else b.put("title", t);
            edit(a, b, () -> { add.setText(""); load[0].run(); });
        }), 8);
        l.addView(res);
        Ui.sheet(a, "To watch", Ui.scroll(a, l), true);
        load[0].run();
    }

    private static void edit(MainActivity a, Map<String, Object> b, Runnable done) {
        App app = App.get();
        app.bg(() -> {
            try {
                app.pc().post("/api/pocket/towatch", b, 30000);
                app.post(done);
            } catch (IOException e) { app.post(() -> Ui.toast(a, MainActivity.explain(e))); }
        });
    }

    private static void drawToWatch(MainActivity a, LinearLayout res, Map<String, Object> r, String lang, Runnable reload) {
        res.removeAllViews();
        List<Object> items = Json.arr(r.get("items")), next = Json.arr(r.get("next"));
        Kit.add(res, Kit.sectionHead(a, "To watch", null, null), 12);
        if (items.isEmpty()) res.addView(Ui.hint(a, "Nothing on the list yet. Add a link or a title above, or Share a link to Glossa from any app."));
        for (Object o : items) {
            Map<String, Object> x = Json.obj(o);
            String title = Json.str(x.get("title"), "?"), link = Json.str(x.get("link"), ""), note = Json.str(x.get("note"), "");
            String sub = (Boolean.TRUE.equals(x.get("series")) ? "series on the PC" : link.isEmpty() ? "" : link) + (note.isEmpty() ? "" : " · " + note);
            LinearLayout it = Ui.item(a, title, sub, v -> {
                java.util.List<String> acts = new java.util.ArrayList<>();
                if (!link.isEmpty()) acts.add("Download on the PC");
                acts.add("Done (take it off)");
                Ui.dialog(a).setTitle(title).setItems(acts.toArray(new String[0]), (d, w) -> {
                    String what = acts.get(w);
                    if (what.startsWith("Download")) a.downloadLink(link);
                    else {
                        Map<String, Object> b = new LinkedHashMap<>();
                        b.put("lang", lang); b.put("op", "done"); b.put("id", Json.str(x.get("id"), ""));
                        edit(a, b, reload);
                    }
                }).show();
            });
            Ui.add(res, it, 6);
        }
        Kit.add(res, Kit.sectionHead(a, "Up next", null, null), 16);
        if (next.isEmpty()) res.addView(Ui.hint(a, r.containsKey("next_error") ? Json.str(r.get("next_error"), "") : "No series in progress on the PC."));
        for (Object o : next) {
            Map<String, Object> v = Json.obj(o);
            Object kn = v.get("known");
            String sub = Json.str(v.get("reason"), "") + (kn instanceof Number ? String.format(Locale.ROOT, " · %.0f %% known", ((Number) kn).doubleValue() * (((Number) kn).doubleValue() <= 1 ? 100 : 1)) : "") + " · ▶ from the PC";
            Ui.add(res, Ui.item(a, Json.str(v.get("title"), Json.str(v.get("name"), "?")), sub, x -> Stream.play(a, v, 0, null, null)), 6);
        }
    }

    // ---------------------------------------------------------------- Statistics, Next words, Missing words
    static void stats(MainActivity a) {
        App app = App.get();
        PcLink pc = app.pc();
        LinearLayout l = Ui.col(a);
        l.setPadding(Ui.dp(a, 12), 0, Ui.dp(a, 12), Ui.dp(a, 14));
        localStats(a, l);
        LinearLayout res = Ui.col(a);
        l.addView(res);
        Dialog d = Ui.sheet(a, "Statistics", Ui.scroll(a, l), true);
        if (pc == null) { res.addView(Ui.hint(a, "Link the PC (Settings → The PC) to see this week, Next words and Missing words from it.")); return; }
        res.addView(Ui.hint(a, "asking the PC…"));
        String lang = app.lang();
        app.bg(() -> {
            try {
                Map<String, Object> r = pc.get("/api/pocket/words_stats?lang=" + PcLink.enc(lang), 90000);
                app.post(() -> { if (d.isShowing()) drawStats(a, res, r); });
            } catch (IOException e) { app.post(() -> { res.removeAllViews(); res.addView(Ui.hint(a, MainActivity.explain(e))); }); }
        });
    }

    /** What the phone knows by itself: words by state (the PC's 1–4 / x). */
    private static void localStats(MainActivity a, LinearLayout l) {
        com.batchmine.pocket.core.WordStore ws = App.get().store();
        String[][] lv = {{"1", "Seen"}, {"2", "Suggested"}, {"3", "Learning"}, {"4", "Known"}, {"x", "Ignored"}};
        Kit.add(l, Kit.sectionHead(a, "Your words", null, null), 8);
        LinearLayout row = Ui.row(a);
        for (String[] s : lv) {
            LinearLayout c = Ui.col(a);
            c.setGravity(android.view.Gravity.CENTER);
            TextView n = Ui.text(a, String.valueOf(ws.levelCount(s[0])), 18, Ui.TEXT);
            n.setTypeface(Ui.bold());
            n.setGravity(android.view.Gravity.CENTER);
            c.addView(n);
            TextView t = Ui.text(a, s[1], 11, Ui.DIM);
            t.setGravity(android.view.Gravity.CENTER);
            c.addView(t);
            row.addView(c, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        }
        l.addView(row);
        l.addView(Ui.hint(a, ws.knownCount() + " known words in all (with the PC's known-word list)"));
    }

    private static void drawStats(MainActivity a, LinearLayout res, Map<String, Object> r) {
        res.removeAllViews();
        Map<String, Object> w = Json.obj(r.get("week"));
        Kit.add(res, Kit.sectionHead(a, "This week", null, null), 14);
        if (w.isEmpty()) res.addView(Ui.hint(a, Json.str(r.get("week_error"), "Nothing from the PC yet.")));
        else {
            int cards = (int) Json.num(w.get("cards"), 0), cp = (int) Json.num(w.get("cards_prev"), 0);
            int min = (int) Json.num(w.get("minutes"), 0), mp = (int) Json.num(w.get("minutes_prev"), 0);
            res.addView(Ui.text(a, cards + " cards (" + delta(cards, cp) + " on last week) · " + min + " min watched (" + delta(min, mp) + ")", 14, Ui.TEXT));
            Map<String, Object> kn = Json.obj(w.get("known"));
            if (!kn.isEmpty()) res.addView(Ui.hint(a, (int) Json.num(kn.get("now"), 0) + " known words, +" + (int) Json.num(kn.get("gained"), 0) + " since " + Json.str(kn.get("since"), "")));
            res.addView(new Bars(a, Json.arr(w.get("days"))), new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(a, 110)));
            List<Object> watched = Json.arr(w.get("watched"));
            for (int i = 0; i < Math.min(5, watched.size()); i++) {
                Map<String, Object> t = Json.obj(watched.get(i));
                res.addView(Ui.hint(a, "▶ " + Json.str(t.get("title"), "?") + " · " + Math.round(Json.num(t.get("minutes"), 0)) + " min · " + (int) Json.num(t.get("cards"), 0) + " cards"));
            }
        }
        Kit.add(res, Kit.sectionHead(a, "Next words", null, null), 16);
        List<Object> next = Json.arr(r.get("next"));
        if (next.isEmpty()) res.addView(Ui.hint(a, Json.str(r.get("next_error"), "Nothing yet.")));
        for (Object o : next) {
            Map<String, Object> x = Json.obj(o);
            LinearLayout it = Ui.col(a);
            it.setPadding(Ui.dp(a, 12), Ui.dp(a, 10), Ui.dp(a, 12), Ui.dp(a, 10));
            it.setBackground(Ui.round(Ui.CARD, Ui.dp(a, 12)));
            TextView h = Ui.text(a, ("video".equals(Json.str(x.get("kind"), "")) ? "▶ " : "📖 ") + Json.str(x.get("name"), "?"), 14, Ui.TEXT);
            h.setTypeface(Ui.bold());
            it.addView(h);
            it.addView(Ui.hint(a, Json.num(x.get("coverage"), 0) + " % known · " + (int) Json.num(x.get("to95"), 0) + " words to 95 %" + (Boolean.TRUE.equals(x.get("watching")) ? " · you are watching it" : "")));
            Flow f = new Flow(a, 6);
            for (Object p : Json.arr(x.get("learn"))) {
                List<Object> pair = Json.arr(p);
                if (pair.isEmpty()) continue;
                String word = Json.str(pair.get(0), "");
                f.addView(chip(a, word + (pair.size() > 1 ? " ×" + (int) Json.num(pair.get(1), 0) : ""), word));
            }
            it.addView(f);
            Ui.add(res, it, 8);
        }
        Kit.add(res, Kit.sectionHead(a, "Missing words", null, null), 16);
        List<Object> miss = Json.arr(r.get("missing"));
        if (miss.isEmpty()) res.addView(Ui.hint(a, Json.str(r.get("missing_error"), "Nothing missing.")));
        else {
            res.addView(Ui.hint(a, "Common words you do not know yet, with how often they come up in your videos and books. Tap one for its card."));
            Flow f = new Flow(a, 6);
            for (Object o : miss) {
                Map<String, Object> m = Json.obj(o);
                String word = Json.str(m.get("w"), "");
                int n = (int) Json.num(m.get("n"), 0);
                f.addView(chip(a, word + (n > 0 ? " ×" + n : ""), word));
            }
            res.addView(f);
        }
    }

    private static String delta(int now, int before) { int d = now - before; return (d >= 0 ? "+" : "") + d; }

    private static TextView chip(MainActivity a, String label, String word) {
        TextView c = Ui.text(a, label, 13, Ui.TEXT);
        int p = Ui.dp(a, 8);
        c.setPadding(p + 2, p / 2 + 1, p + 2, p / 2 + 1);
        c.setBackground(Ui.round(Ui.mix(Ui.CARD2, Ui.ACCENT, 0.12f), Ui.dp(a, 14)));
        c.setOnClickListener(v -> WordSheet.show(a, App.get().lang(), word, null, a::changed));
        return c;
    }

    /** Cards made each day of the week, as small bars with the day under each. */
    private static final class Bars extends android.view.View {
        private final List<Object> days;
        private final android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);

        Bars(android.content.Context c, List<Object> days) { super(c); this.days = days; }

        @Override protected void onDraw(android.graphics.Canvas cv) {
            if (days.isEmpty()) return;
            int max = 1;
            for (Object o : days) max = Math.max(max, (int) Json.num(Json.obj(o).get("n"), 0));
            float w = getWidth() / (float) days.size(), lab = Ui.dp(getContext(), 16), top = Ui.dp(getContext(), 14);
            p.setTextAlign(android.graphics.Paint.Align.CENTER);
            p.setTextSize(Ui.dp(getContext(), 11));
            for (int i = 0; i < days.size(); i++) {
                Map<String, Object> d = Json.obj(days.get(i));
                int n = (int) Json.num(d.get("n"), 0);
                float h = (getHeight() - lab - top) * n / max, cx = w * i + w / 2, bw = Math.min(w * 0.55f, Ui.dp(getContext(), 26));
                p.setColor(n > 0 ? Ui.ACCENT : Ui.LINE);
                cv.drawRoundRect(new android.graphics.RectF(cx - bw / 2, getHeight() - lab - Math.max(h, Ui.dp(getContext(), 3)), cx + bw / 2, getHeight() - lab), 6, 6, p);
                p.setColor(Ui.DIM);
                cv.drawText(Json.str(d.get("wd"), ""), cx, getHeight() - Ui.dp(getContext(), 3), p);
                if (n > 0) { p.setColor(Ui.TEXT); cv.drawText(String.valueOf(n), cx, getHeight() - lab - Math.max(h, 3) - Ui.dp(getContext(), 3), p); }
            }
        }
    }

    // ---------------------------------------------------------------- Read: Articles (RSS on the PC) and Highlights
    static void articles(MainActivity a) {
        App app = App.get();
        PcLink pc = app.pc();
        if (pc == null) return;
        String lang = app.lang();
        LinearLayout res = Ui.col(a);
        res.setPadding(Ui.dp(a, 12), 0, Ui.dp(a, 12), Ui.dp(a, 14));
        res.addView(Ui.hint(a, "asking the PC…"));
        Dialog d = Ui.sheet(a, "Articles", Ui.scroll(a, res), true);
        app.bg(() -> {
            try {
                Map<String, Object> r = pc.get("/api/wr/articles?lang=" + PcLink.enc(lang), 90000);
                app.post(() -> {
                    res.removeAllViews();
                    List<Object> items = Json.arr(r.get("items"));
                    if (items.isEmpty()) res.addView(Ui.hint(a, Json.arr(r.get("feeds")).isEmpty() ? "No feeds yet: add RSS feeds on the PC (Read → Articles)." : "No articles in your feeds right now."));
                    for (Object o : items.subList(0, Math.min(80, items.size()))) {
                        Map<String, Object> x = Json.obj(o);
                        String link = Json.str(x.get("link"), ""), key = Json.str(x.get("key"), "");
                        String sub = Json.str(x.get("feed"), "") + (key.isEmpty() ? "" : " · opened before");
                        Ui.add(res, Ui.item(a, Json.str(x.get("title"), link), sub, v -> {
                            Ui.dismiss(d);
                            if (!key.isEmpty()) { a.fetchPcBook(key, lang); return; }
                            Map<String, Object> b = new LinkedHashMap<>();
                            b.put("lang", lang); b.put("text", link);
                            Ui.toast(a, "The PC is making the article readable…");
                            app.bg(() -> {
                                try {
                                    Map<String, Object> o2 = pc.post("/api/reader/open", b, 90000);
                                    app.post(() -> a.fetchPcBook(Json.str(o2.get("key"), ""), lang));
                                } catch (IOException e) { app.post(() -> Ui.alert(a, "Could not open the article", MainActivity.explain(e))); }
                            });
                        }), 6);
                    }
                });
            } catch (IOException e) { app.post(() -> { res.removeAllViews(); res.addView(Ui.hint(a, MainActivity.explain(e))); }); }
        });
    }

    /** Highlights of every book: the phone's own (press and hold a paragraph in a book) and the PC's quotes. */
    static void highlights(MainActivity a) {
        App app = App.get();
        String lang = app.lang();
        LinearLayout res = Ui.col(a);
        res.setPadding(Ui.dp(a, 12), 0, Ui.dp(a, 12), Ui.dp(a, 14));
        Kit.add(res, Kit.sectionHead(a, "On the phone", null, null), 4);
        int n = 0;
        for (Map.Entry<String, ?> e : app.prefs().getAll().entrySet()) {
            if (!e.getKey().startsWith("hl_") || !(e.getValue() instanceof String)) continue;
            String id = e.getKey().substring(3);
            try {
                org.json.JSONArray arr = new org.json.JSONArray((String) e.getValue());
                for (int k = 0; k < arr.length(); k++) {
                    org.json.JSONObject o = arr.getJSONObject(k);
                    n++;
                    Ui.add(res, Ui.item(a, o.optString("text"), o.optString("title") + " · ch. " + (o.optInt("c") + 1), v -> {
                        android.content.Intent i = new android.content.Intent(a, Reader.class);
                        i.putExtra("id", id);
                        a.startActivity(i);
                    }), 6);
                }
            } catch (org.json.JSONException ignored) { }
        }
        if (n == 0) res.addView(Ui.hint(a, "None yet: in a book, press and hold a paragraph to highlight a sentence."));
        LinearLayout pcPart = Ui.col(a);
        res.addView(pcPart);
        Ui.sheet(a, "Highlights", Ui.scroll(a, res), true);
        PcLink pc = app.pc();
        if (pc == null) return;
        app.bg(() -> {
            try {
                List<Object> qs = Json.arr(pc.get("/api/wr/quotes?lang=" + PcLink.enc(lang), 30000).get("quotes"));
                app.post(() -> {
                    Kit.add(pcPart, Kit.sectionHead(a, "On the PC", null, null), 16);
                    if (qs.isEmpty()) pcPart.addView(Ui.hint(a, "No quotes in the PC's books."));
                    for (Object o : qs.subList(0, Math.min(150, qs.size()))) {
                        Map<String, Object> q = Json.obj(o);
                        String key = Json.str(q.get("key"), "");
                        String note = Json.str(q.get("note"), "");
                        Ui.add(pcPart, Ui.item(a, Json.str(q.get("text"), ""), Json.str(q.get("book"), "") + (note.isEmpty() ? "" : " · " + note), v -> a.fetchPcBook(key, lang)), 6);
                    }
                });
            } catch (IOException ignored) { }
        });
    }

    // ---------------------------------------------------------------- Watch: MyAnimeList, Saved clips
    static void mal(MainActivity a) {
        App app = App.get();
        PcLink pc = app.pc();
        if (pc == null) return;
        LinearLayout res = Ui.col(a);
        res.setPadding(Ui.dp(a, 12), 0, Ui.dp(a, 12), Ui.dp(a, 14));
        res.addView(Ui.hint(a, "asking MyAnimeList through the PC…"));
        Ui.sheet(a, "MyAnimeList", Ui.scroll(a, res), true);
        app.bg(() -> {
            try {
                Map<String, Object> r = pc.get("/api/mal/queue?lang=" + PcLink.enc(app.lang()), 60000);
                app.post(() -> {
                    res.removeAllViews();
                    if (r.containsKey("error")) { res.addView(Ui.hint(a, Json.str(r.get("error"), "") + (Boolean.TRUE.equals(r.get("reconnect")) ? "\nSign in to MyAnimeList again on the PC (Watch → MyAnimeList → Reconnect)." : ""))); return; }
                    String[][] parts = {{"watching", "Watching"}, {"plan_to_watch", "Plan to watch"}};
                    for (String[] part : parts) {
                        Kit.add(res, Kit.sectionHead(a, part[1], null, null), 12);
                        int n = 0;
                        for (Object o : Json.arr(r.get("items"))) {
                            Map<String, Object> x = Json.obj(o);
                            if (!part[0].equals(Json.str(x.get("status"), ""))) continue;
                            n++;
                            int done = (int) Json.num(x.get("done"), 0), total = (int) Json.num(x.get("total"), 0);
                            Map<String, Object> lib = Json.obj(x.get("library"));
                            String sub = done + " / " + (total > 0 ? total : "?") + " episodes"
                                    + (Json.num(x.get("score"), 0) > 0 ? " · your score " + (int) Json.num(x.get("score"), 0) : "")
                                    + (x.get("mean") instanceof Number ? " · MAL " + x.get("mean") : "")
                                    + (lib.isEmpty() ? " · not on the PC" : " · " + Json.num(lib.get("coverage"), 0) + " % known");
                            LinearLayout it = Ui.item(a, Json.str(x.get("title"), "?"), sub, null);
                            if (total > 0 && done > 0) {
                                android.view.View pr = Ui.progress(a, done / (float) total);
                                ((LinearLayout.LayoutParams) pr.getLayoutParams()).topMargin = Ui.dp(a, 6);
                                it.addView(pr);
                            }
                            Ui.add(res, it, 6);
                        }
                        if (n == 0) res.addView(Ui.hint(a, "Nothing here."));
                    }
                });
            } catch (IOException e) { app.post(() -> { res.removeAllViews(); res.addView(Ui.hint(a, MainActivity.explain(e))); }); }
        });
    }

    /** A line of the phone's player kept as a clip (the player's menu): the video, its moment and the line. */
    static void keepClip(android.app.Activity a, java.io.File video, double start, double end, String text, String title) {
        App app = App.get();
        String key = "clips_" + app.lang();
        try {
            org.json.JSONArray arr = new org.json.JSONArray(app.prefs().getString(key, "[]"));
            arr.put(new org.json.JSONObject().put("path", video.getPath()).put("start", start).put("end", end).put("text", text).put("title", title).put("t", System.currentTimeMillis()));
            app.prefs().edit().putString(key, arr.toString()).apply();
            Ui.toast(a, "Saved as a clip (Watch → Saved clips)");
        } catch (org.json.JSONException ignored) { }
    }

    static void clips(MainActivity a) {
        App app = App.get();
        String lang = app.lang();
        LinearLayout res = Ui.col(a);
        res.setPadding(Ui.dp(a, 12), 0, Ui.dp(a, 12), Ui.dp(a, 14));
        Kit.add(res, Kit.sectionHead(a, "On the phone", null, null), 4);
        try {
            org.json.JSONArray arr = new org.json.JSONArray(app.prefs().getString("clips_" + lang, "[]"));
            if (arr.length() == 0) res.addView(Ui.hint(a, "None yet: in the player, Menu → Save this line as a clip."));
            for (int k = arr.length() - 1; k >= 0; k--) {
                org.json.JSONObject o = arr.getJSONObject(k);
                Ui.add(res, Ui.item(a, o.optString("text"), o.optString("title") + " · " + Ui.time(o.optDouble("start")), v -> {
                    android.content.Intent i = new android.content.Intent(a, Player.class);
                    i.putExtra("path", o.optString("path"));
                    i.putExtra("at", o.optDouble("start"));
                    a.startActivity(i);
                }), 6);
            }
        } catch (org.json.JSONException ignored) { }
        LinearLayout pcPart = Ui.col(a);
        res.addView(pcPart);
        Dialog d = Ui.sheet(a, "Saved clips", Ui.scroll(a, res), true);
        PcLink pc = app.pc();
        if (pc == null) return;
        android.media.MediaPlayer[] mp = new android.media.MediaPlayer[1];
        d.setOnDismissListener(x -> { if (mp[0] != null) { mp[0].release(); mp[0] = null; } });
        app.bg(() -> {
            try {
                List<Object> cs = Json.arr(pc.get("/api/wr/clips?lang=" + PcLink.enc(lang), 30000).get("clips"));
                app.post(() -> {
                    Kit.add(pcPart, Kit.sectionHead(a, "On the PC", null, null), 16);
                    if (cs.isEmpty()) pcPart.addView(Ui.hint(a, "No clips saved on the PC."));
                    for (int k = cs.size() - 1; k >= 0; k--) {
                        Map<String, Object> c = Json.obj(cs.get(k));
                        String id = Json.str(c.get("id"), "");
                        String tr = Json.str(c.get("tr"), "");
                        Ui.add(pcPart, Ui.item(a, Json.str(c.get("text"), ""), Json.str(c.get("title"), "") + (tr.isEmpty() ? "" : " · " + tr) + " · ▶ hear it", v -> {
                            if (mp[0] != null) { mp[0].release(); mp[0] = null; }
                            try {
                                android.media.MediaPlayer m = new android.media.MediaPlayer();
                                m.setDataSource(pc.base + "/api/wr/clipaudio?lang=" + PcLink.enc(lang) + "&id=" + PcLink.enc(id) + "&t=" + PcLink.enc(pc.token));
                                m.setOnPreparedListener(android.media.MediaPlayer::start);
                                m.setOnErrorListener((mm, w, e) -> { Ui.toast(a, "The PC could not play this clip"); return true; });
                                m.prepareAsync();
                                mp[0] = m;
                            } catch (IOException e) { Ui.toast(a, MainActivity.explain(e)); }
                        }), 6);
                    }
                });
            } catch (IOException ignored) { }
        });
    }
}
