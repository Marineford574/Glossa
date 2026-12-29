package com.batchmine.pocket;

import android.app.Activity;
import android.app.Dialog;
import android.content.ClipData;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.view.DragEvent;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.batchmine.pocket.core.Json;
import com.batchmine.pocket.core.Subs;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** The listening queue (25 Dec 2026): podcasts, episodes and audiobooks in the order you choose, one after the other with the screen off. The one that
 *  plays stands first and leaves when it is over; of an audiobook it can be a part of so many minutes. */
final class Later {
    private Later() { }

    static final class Item {
        String id = "", path = "", book = "", title = "", sub = "", lang = "", pic = "";
        int minutes;                                                    // of an audiobook: so much of it (0: to its end)
        boolean isBook() { return !book.isEmpty(); }

        /** What keeps its place and its length. */
        String name() { return isBook() ? "book_" + book + ".ogg" : new File(path).getName(); }
        boolean there() { return isBook() ? Audiobook.here(book) : new File(path).isFile(); }

        Map<String, Object> json() {
            Map<String, Object> m = new LinkedHashMap<>();
            String[] k = {"id", id, "path", path, "book", book, "title", title, "sub", sub, "lang", lang, "pic", pic};
            for (int i = 0; i < k.length; i += 2) m.put(k[i], k[i + 1]);
            m.put("min", (double) minutes);
            return m;
        }

        static Item of(Map<String, Object> m) {
            Item i = new Item();
            i.id = Json.str(m.get("id"), ""); i.path = Json.str(m.get("path"), ""); i.book = Json.str(m.get("book"), ""); i.title = Json.str(m.get("title"), "");
            i.sub = Json.str(m.get("sub"), ""); i.lang = Json.str(m.get("lang"), ""); i.pic = Json.str(m.get("pic"), ""); i.minutes = (int) Json.num(m.get("min"), 0);
            return i;
        }
    }

    private static SharedPreferences sp() { return App.get().prefs(); }

    // ---------------------------------------------------------------- the list
    static synchronized List<Item> all() {
        List<Item> out = new ArrayList<>();
        try { for (Object o : Json.arr(Json.parse(sp().getString("listen_queue", "[]")))) { Item i = Item.of(Json.obj(o)); if (i.there()) out.add(i); } } catch (RuntimeException ignored) { /* none */ }
        return out;
    }

    static synchronized void save(List<Item> l) {
        List<Object> a = new ArrayList<>();
        for (Item i : l) a.add(i.json());
        sp().edit().putString("listen_queue", Json.write(a)).apply();
    }

    /** NEXT: right after the one that plays, else at the end. The same thing twice is only moved. */
    static synchronized void add(Item i, boolean next) {
        List<Item> l = all();
        l.removeIf(x -> x.id.equals(i.id) && !on(x));
        for (Item x : l) if (x.id.equals(i.id)) return;                  // it plays already
        l.add(next ? (l.isEmpty() || !on(l.get(0)) ? 0 : 1) : l.size(), i);
        save(l);
    }

    static synchronized void remove(String id) { List<Item> l = all(); l.removeIf(x -> x.id.equals(id)); save(l); }

    /** Whether I plays now (or was the one that played last from here). */
    static boolean on(Item i) { return i.id.equals(sp().getString("listen_queue_on", "")); }

    // ---------------------------------------------------------------- what can be put in
    static Item video(File f, String title, String sub, String lang, String pic) {
        Item i = new Item();
        i.path = f.getPath(); i.id = "f:" + f.getName(); i.title = title; i.sub = sub; i.lang = lang; i.pic = pic;
        return i;
    }

    static Item book(String key, String title, String lang) {
        Item i = new Item();
        i.book = key; i.id = "b:" + key; i.title = title; i.sub = "Audiobook"; i.lang = lang; i.pic = "";
        i.minutes = sp().getInt("listen_queue_min", 30);
        return i;
    }

    /** Puts in what MAKE gives (it may have to ask the PC), and says so. */
    static void put(Activity a, java.util.concurrent.Callable<Item> make, boolean next, Runnable changed) {
        App app = App.get();
        app.bg(() -> {
            Item i;
            try { i = make.call(); } catch (Exception e) { app.post(() -> Ui.alert(a, "Not added", MainActivity.explain(e))); return; }
            add(i, next);
            app.post(() -> {
                int n = all().size();
                Snack.show(a, next ? "It plays next" : "In the listening queue (" + n + ")", "Open", () -> show(a, changed), null, null);
                if (changed != null) changed.run();
            });
        });
    }

    static void pod(Activity a, PcPods.Ep e, boolean next, Runnable changed) {
        String lang = App.get().lang();
        put(a, () -> video(e.here != null ? e.here : Stream.link(e.item(), -1, e.key, e.id.isEmpty() ? e.url : null), e.title, e.show.title, lang, "podcover:" + e.show.id), next, changed);
    }

    // ---------------------------------------------------------------- playing
    /** Plays the item at K; those before it stay in the list after it. */
    static boolean play(Context c, int k) {
        List<Item> l = all();
        if (k < 0 || k >= l.size()) return false;
        Item i = l.remove(k);
        l.add(0, i);
        save(l);
        sp().edit().putString("listen_queue_on", i.id).apply();
        String n = i.name();
        float at = sp().getBoolean("vdone_" + n, false) ? 0 : sp().getFloat("vpos_" + n, 0);
        sp().edit().putBoolean("vdone_" + n, false).apply();
        int from = at > 5 ? (int) (at * 1000) - 2000 : 0;
        Listen.until = i.isBook() && i.minutes > 0 ? from + i.minutes * 60000 : 0;
        if (i.isBook()) {
            File f = new File(PcPods.audioDir(), n);
            Listen.of = i.lang;
            Listen.start(c, f.getPath(), Uri.fromFile(f).toString(), from, Speeds.book("pc" + i.book), i.title, new double[0], new double[0], null, "pc" + i.book);
        } else {
            File f = new File(i.path);
            Listen.of = i.lang;
            Listen.start(c, i.path, Convert.playUri(f, i.lang).toString(), from, Speeds.get(f, i.lang), i.sub.isEmpty() ? i.title : i.sub + " · " + i.title, lines(f, i.lang), Listen.linesEnd, null, "");
        }
        return true;
    }

    /** The starts of the lines of F; their ends and texts go to Listen. */
    private static double[] lines(File f, String lang) {
        double[] st = new double[0], en = new double[0];
        float late = sp().getFloat("delay_" + f.getName(), 0f);
        File[] dir = App.get().videoDir().listFiles();
        File sub = Swipe.subsOf(f, dir == null ? new File[0] : dir, lang);
        if (sub != null) try {                                               // with its lines "back" and "on" go by lines, and a mark keeps the line
            List<Subs.Cue> cs = Subs.parse(Subs.decode(Files.readAllBytes(sub.toPath()), lang));
            st = new double[cs.size()]; en = new double[cs.size()];
            String[] text = new String[cs.size()];
            for (int k = 0; k < cs.size(); k++) { st[k] = cs.get(k).start + late; en[k] = cs.get(k).end + late; text[k] = cs.get(k).text; }
            Listen.lines = text;
            Listen.shift = late;
        } catch (IOException | RuntimeException ignored) { /* it plays without them */ }
        Listen.linesEnd = en;
        return st;
    }

    /** The one playing is over (NAME: the file that played). True when the queue goes on with the next one, or was at its end. */
    static boolean over(Context c, String name) {
        List<Item> l = all();
        if (l.isEmpty() || !on(l.get(0)) || !l.get(0).name().equals(name)) return false;
        l.remove(0);
        save(l);
        sp().edit().remove("listen_queue_on").apply();
        return play(c, 0);
    }

    // ---------------------------------------------------------------- on the screen
    /** How much is left of it, in seconds; 0: not known. */
    static int left(Item i) {
        String n = i.name();
        double len = sp().getFloat("vdur_" + n, 0), at = sp().getBoolean("vdone_" + n, false) ? 0 : sp().getFloat("vpos_" + n, 0);
        int all = len > 30 ? (int) Math.max(0, len - at) : 0;
        return i.isBook() && i.minutes > 0 ? all == 0 ? i.minutes * 60 : Math.min(all, i.minutes * 60) : all;
    }

    /** "4 · about 1 h 50 min". */
    static String sum(List<Item> l) {
        int s = 0;
        boolean some = false;
        for (Item i : l) { int k = left(i); s += k; some |= k == 0; }
        return l.size() + (l.size() == 1 ? " thing" : " things") + (s < 60 ? "" : " · " + (some ? "more than " : "") + MainActivity.hm(s));
    }

    /** The card on the podcast page; null while nothing waits. */
    static View card(Activity a, Runnable changed) {
        List<Item> l = all();
        if (l.isEmpty()) return null;
        boolean plays = Listen.now != null && on(l.get(0));
        LinearLayout r = Ui.row(a);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(Ui.dp(a, 12), Ui.dp(a, 12), Ui.dp(a, 12), Ui.dp(a, 12));
        r.setBackground(Ui.press(Ui.tonal(), 0, Ui.dp(a, 18)));
        FrameLayout stack = new FrameLayout(a);                              // the first three, one behind the other
        int n = Math.min(3, l.size());
        for (int k = n - 1; k >= 0; k--) {
            FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(Ui.dp(a, 48), Ui.dp(a, 48));
            p.leftMargin = Ui.dp(a, 12 * k);
            stack.addView(picture(a, l.get(k)), p);
        }
        r.addView(stack, new LinearLayout.LayoutParams(Ui.dp(a, 48 + 12 * (n - 1)), Ui.dp(a, 48)));
        LinearLayout t = Ui.col(a);
        t.setPadding(Ui.dp(a, 14), 0, Ui.dp(a, 8), 0);
        TextView h = Ui.text(a, plays ? "Playing: " + l.get(0).title : "Listening queue", 16, Ui.onTonal());
        h.setTypeface(Ui.medium());
        h.setMaxLines(2);
        t.addView(h);
        t.addView(Ui.text(a, sum(l), 13, Ui.mix(Ui.tonal(), Ui.onTonal(), 0.75f)));
        r.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        if (!plays) r.addView(Kit.iconButton(a, R.drawable.ic_pl_play, "Play the queue", true, v -> { play(a, 0); App.get().ui.postDelayed(changed, 400); }), new LinearLayout.LayoutParams(Ui.dp(a, 48), Ui.dp(a, 48)));
        r.setContentDescription("Listening queue, " + sum(l));
        r.setOnClickListener(v -> show(a, changed));
        return r;
    }

    private static View picture(Activity a, Item i) {
        if (i.isBook()) return Covers.of(a, "pc" + i.book, i.title, "", 48, 48);
        if (i.pic.startsWith("thumb:")) return Thumbs.tile(a, new File(i.pic.substring(6)), i.sub.isEmpty() ? i.title : i.sub, 0f);
        FrameLayout f = Thumbs.frame(a, i.sub.isEmpty() ? i.title : i.sub, 0f);
        PcPics.into((ImageView) f.getChildAt(1), i.pic);
        return f;
    }

    static void show(Activity a, Runnable changed) {
        LinearLayout l = Ui.col(a);
        l.setPadding(Ui.dp(a, 12), 0, Ui.dp(a, 12), Ui.dp(a, 18));
        TextView sum = Ui.text(a, "", 13.5f, Ui.DIM);
        sum.setPadding(Ui.dp(a, 4), 0, 0, Ui.dp(a, 10));
        LinearLayout rows = Ui.col(a);
        l.addView(sum);
        l.addView(rows);
        Dialog[] d = new Dialog[1];
        Runnable[] draw = {null};
        View go = Ui.primary(a, "▶  Play the queue", v -> { Ui.dismiss(d[0]); play(a, 0); });
        draw[0] = () -> {
            List<Item> q = all();
            rows.removeAllViews();
            sum.setText(q.isEmpty() ? "" : sum(q));
            go.setVisibility(q.isEmpty() || Listen.now != null && on(q.get(0)) ? View.GONE : View.VISIBLE);
            if (q.isEmpty()) rows.addView(Ui.hint(a, "Nothing in it. Hold a podcast or an episode, or open the menu of an audiobook, and choose “Add to the listening queue”."));
            for (int k = 0; k < q.size(); k++) row(a, rows, q, k, d, draw[0]);
        };
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        p.topMargin = Ui.dp(a, 12);
        l.addView(go, p);
        draw[0].run();
        d[0] = Ui.sheet(a, "Listening queue", Ui.scroll(a, l), true);
        d[0].setOnDismissListener(x -> { if (changed != null) changed.run(); });
    }

    private static void row(Activity a, LinearLayout rows, List<Item> q, int k, Dialog[] d, Runnable draw) {
        Item i = q.get(k);
        boolean plays = k == 0 && Listen.now != null && on(i);
        int left = left(i);
        LinearLayout end = Ui.row(a);
        end.setGravity(Gravity.CENTER_VERTICAL);
        if (i.isBook()) {
            TextView t = Ui.text(a, i.minutes == 0 ? "to the end" : i.minutes + " min", 13, Ui.ACCENT);
            t.setPadding(Ui.dp(a, 8), Ui.dp(a, 12), Ui.dp(a, 8), Ui.dp(a, 12));
            t.setContentDescription("How much of the audiobook: " + t.getText());
            t.setOnClickListener(v -> {
                int[] m = {10, 15, 30, 45, 60, 0};
                int cur = 0;
                for (int x = 0; x < m.length; x++) if (m[x] == i.minutes) cur = x;
                Ui.choose(a, "How much of it", new String[]{"10 minutes", "15 minutes", "30 minutes", "45 minutes", "An hour", "To its end"}, cur, x -> {
                    List<Item> l = all();
                    for (Item y : l) if (y.id.equals(i.id)) y.minutes = m[x];
                    save(l);
                    sp().edit().putInt("listen_queue_min", m[x]).apply();
                    draw.run();
                });
            });
            end.addView(t);
        }
        View more = Kit.iconButton(a, R.drawable.ic_mn_more, "More about " + i.title, false, v -> {
            List<String> n = new ArrayList<>(); List<Runnable> act = new ArrayList<>();
            n.add("▶  Play it now"); act.add(() -> { Ui.dismiss(d[0]); play(a, k); });
            if (k > 0) { n.add("Move to the top"); act.add(() -> { move(k, plays0(q) ? 1 : 0); draw.run(); }); }
            if (k > 0) { n.add("Move up"); act.add(() -> { move(k, k - 1); draw.run(); }); }
            if (k < q.size() - 1) { n.add("Move down"); act.add(() -> { move(k, k + 1); draw.run(); }); }
            n.add("Take it out of the queue"); act.add(() -> { remove(i.id); draw.run(); });
            Ui.actions(a, new Ui.Head(Kit.sized(picture(a, i), 48, 48), i.title, i.sub), n.toArray(new String[0]), x -> act.get(x).run());
        });
        end.addView(more, new LinearLayout.LayoutParams(Ui.dp(a, 40), Ui.dp(a, 48)));
        ImageView grip = Ui.icon(a, R.drawable.ic_mn_grip, 22, Ui.DIM);
        grip.setPadding(Ui.dp(a, 6), Ui.dp(a, 12), Ui.dp(a, 6), Ui.dp(a, 12));
        grip.setContentDescription("Drag to move " + i.title);
        end.addView(grip, new LinearLayout.LayoutParams(Ui.dp(a, 34), Ui.dp(a, 48)));
        String sub = (plays ? "Plays now · " : "") + i.sub + (left > 0 && !(i.isBook() && i.minutes > 0) ? " · " + MainActivity.hm(left) + " left" : "");
        LinearLayout r = Kit.pictureRow(a, Kit.sized(picture(a, i), 48, 48), i.title, sub, end, v -> { Ui.dismiss(d[0]); play(a, k); }, null);
        if (plays) r.setBackground(Ui.press(Ui.tonal(), 0, Ui.dp(a, 14)));
        r.setPadding(Ui.dp(a, 10), Ui.dp(a, 8), Ui.dp(a, 4), Ui.dp(a, 8));
        grip.setOnTouchListener((v, e) -> {
            if (e.getActionMasked() != MotionEvent.ACTION_DOWN) return false;
            r.startDragAndDrop(ClipData.newPlainText("", ""), new View.DragShadowBuilder(r), k, 0);
            r.setAlpha(0.25f);
            return true;
        });
        r.setOnDragListener((v, e) -> {
            if (!(e.getLocalState() instanceof Integer)) return false;
            int from = (Integer) e.getLocalState();
            switch (e.getAction()) {
                case DragEvent.ACTION_DRAG_ENTERED: if (from != k) r.setBackground(Ui.press(Ui.mix(Ui.CARD, Ui.ACCENT, 0.3f), 0, Ui.dp(a, 14))); break;
                case DragEvent.ACTION_DRAG_EXITED: r.setBackground(Ui.press(plays ? Ui.tonal() : Ui.CARD, 0, Ui.dp(a, 14))); break;
                case DragEvent.ACTION_DROP: move(from, k); break;
                case DragEvent.ACTION_DRAG_ENDED: if (from == k) rows.post(draw); break;
            }
            return true;
        });
        Ui.add(rows, r, 8);
    }

    private static boolean plays0(List<Item> q) { return Listen.now != null && on(q.get(0)); }

    static synchronized void move(int from, int to) {
        List<Item> l = all();
        if (from < 0 || from >= l.size() || to < 0 || to >= l.size() || from == to) return;
        l.add(to, l.remove(from));
        save(l);
    }
}
