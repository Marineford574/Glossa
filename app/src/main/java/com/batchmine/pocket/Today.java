package com.batchmine.pocket;

import android.content.Context;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.batchmine.pocket.core.Lang;
import com.batchmine.pocket.core.PcLink;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * What waits for you today, as one list with one time (24 Dec 2026): the lines to review, AnkiDroid's cards, the Mining queue, the card tray.
 * They were separate cards on Home. The reminder says the same in one line.
 */
final class Today {
    private Today() { }

    static final class Part {
        final String name, sub, shortly;                          // SHORTLY: under its number on a tile
        final int min;                                            // about how long; 0: not something to sit down for
        final int n, icon, color;
        final Runnable go;
        Part(int n, String shortly, int icon, int color, String name, String sub, int min, Runnable go) {
            this.n = n; this.shortly = shortly; this.icon = icon; this.color = color; this.name = name; this.sub = sub; this.min = min; this.go = go;
        }
    }

    // what the PC and AnkiDroid said last
    private static volatile long askedAt;
    private static volatile String askedLang = "";
    private static volatile int[] queue, anki;

    static void askAgain() { askedAt = 0; }
    static void forgetForTest() { askedLang = ""; }                      // the next Home asks anew, and an answer on its way is dropped

    static void add(MainActivity a, LinearLayout page) { add(a, page, HomePage.LAYERS); }

    /** LOOK: how Home shows it (HomePage); everywhere else it is the list. */
    static void add(MainActivity a, LinearLayout page, int look) {
        App app = App.get();
        String lang = app.lang();
        Review.ask(a);
        LinearLayout slot = Ui.col(a);
        slot.setClipChildren(false); slot.setClipToPadding(false);
        page.addView(slot);
        if (!lang.equals(askedLang)) { queue = null; anki = null; askedAt = 0; askedLang = lang; }
        int lines = Review.due(lang).size();
        draw(a, slot, lines, look);                                     // with what was known a moment ago: the list does not jump each time Home is drawn
        if (System.currentTimeMillis() - askedAt < 60000) return;
        askedAt = System.currentTimeMillis();
        PcLink pc = app.pc();
        app.bg(() -> {
            int[] due = AnkiDroid.dueToday(a);
            tell(a, slot, lines, look, lang, queue, due);               // AnkiDroid answers at once, a PC that is off after some seconds
            tell(a, slot, lines, look, lang, pc == null ? null : SwipeQueue.counts(pc, lang), due);
        });
    }

    private static void tell(MainActivity a, LinearLayout slot, int lines, int look, String lang, int[] q, int[] due) {
        App.get().post(() -> {
            if (!lang.equals(askedLang)) return;
            queue = q; anki = due;
            if (slot.getParent() != null) draw(a, slot, lines, look);
        });
    }

    /** {what waits in the Mining queue, minutes of AnkiDroid}, as last heard; for the session. */
    static int[] waits() { return new int[]{queue == null ? 0 : queue[0], anki == null || anki[0] + anki[1] == 0 ? 0 : ankiMinutes(anki)}; }

    private static List<Part> parts(MainActivity a, int lines) {
        List<Part> out = new ArrayList<>();
        if (lines > 0) {
            int min = Review.usual(lines);
            out.add(new Part(lines, lines == 1 ? "line" : "lines", R.drawable.ic_rd_listen, Kit.LINES, lines + (lines == 1 ? " line" : " lines") + " to review", "Hear it, guess the word, see the answer" + (min < Review.minutes(lines) ? "; about " + Review.lines(min) + " at a time" : ""), min, () -> Review.open(a)));
        }
        int[] due = anki, q = queue;
        if (due != null && due[0] + due[1] > 0) out.add(new Part(due[0] + due[1], due[0] == 0 ? "new cards" : due[0] + due[1] == 1 ? "Anki card" : "Anki cards", R.drawable.ic_mn_cards, Kit.ANKI, ankiName(due), "", ankiMinutes(due), () -> { askAgain(); AnkiReview.open(a); }));
        if (q != null && q[0] > 0) out.add(new Part(q[0], "to mine", R.drawable.ic_mn_clip, Kit.QUEUE, q[0] + (q[0] == 1 ? " sentence" : " sentences") + " in the Mining queue",
                "Swipe right to keep, left to drop" + (q[1] > 0 ? "; " + q[1] + " kept, waiting for cards" : ""), Math.max(1, q[0] / 12), () -> swipe(a)));
        else if (q != null && q[1] > 0) out.add(new Part(q[1], "kept", R.drawable.ic_mn_clip, Kit.QUEUE, q[1] + (q[1] == 1 ? " kept sentence waits" : " kept sentences wait") + " for cards", "Make them on the PC with their sound and picture", 0, () -> swipe(a)));
        int tray = Tray.count();
        if (tray > 0) out.add(new Part(tray, "in the tray", R.drawable.ic_q_shelf, Kit.TRAY, tray + (tray == 1 ? " card" : " cards") + " in the tray", App.get().pc() == null ? "Made when you send them" : "Look them over, then make them all at once", Math.max(1, tray / 6), () -> Tray.show(a, a::changed)));
        return out;
    }

    static void swipe(MainActivity a) { SwipeQueue.open(a, () -> { askAgain(); a.changed(); }); }

    private static String ankiName(int[] due) {
        return due[0] == 0 ? due[1] + " new " + (due[1] == 1 ? "card" : "cards") + " in AnkiDroid"
                : due[0] + (due[0] == 1 ? " review" : " reviews") + (due[1] > 0 ? " and " + due[1] + " new" : "") + " in AnkiDroid";
    }

    private static int ankiMinutes(int[] due) { return Math.max(1, (due[0] * 8 + due[1] * 20) / 60); }

    private static void draw(MainActivity a, LinearLayout slot, int lines, int look) {
        slot.removeAllViews();
        List<Part> ps = parts(a, lines);
        int[] done = Review.done(App.get().lang(), 1, System.currentTimeMillis());
        if (look == HomePage.PICTURE) { HomePage.picture(a, slot, ps, done); return; }
        if (look == HomePage.TILES) { HomePage.tiles(a, slot, ps, done); return; }
        if (ps.isEmpty()) {
            if (done[0] > 0) Kit.add(slot, Kit.actionCard(a, "Nothing left for today", done[0] + (done[0] == 1 ? " line" : " lines") + " reviewed, " + done[1] + " remembered", null, null));
            return;
        }
        int min = 0;
        for (Part p : ps) min += p.min;
        if (ps.size() == 1) {                                                                  // one thing: one line, not a card with a list of one
            Part p = ps.get(0);
            Kit.add(slot, Kit.actionCard(a, p.name, p.sub + (p.min > 0 ? (p.sub.isEmpty() ? "" : " · ") + "about " + p.min + " min" : ""), done[0] > 0 ? "Go on" : "Start", v -> p.go.run()));
            return;
        }
        LinearLayout card = Kit.card(a, null);
        LinearLayout head = Ui.row(a);
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView t = Ui.text(a, "Today", 18, Ui.TEXT);
        t.setTypeface(Ui.medium());
        head.addView(Ui.weight(t, 1));
        if (min > 0) head.addView(Ui.text(a, "about " + min + " min", 14, Ui.DIM));
        card.addView(head);
        LinearLayout g = Ui.col(a);
        for (Part p : ps) {
            LinearLayout r = Ui.srow(g, p.name, p.sub.isEmpty() ? null : p.sub, Ui.text(a, p.min > 0 ? p.min + " min  ›" : "›", 14, Ui.DIM), v -> p.go.run());
            android.view.View i = Kit.tint(a, p.icon, p.color, 38);
            ((LinearLayout.LayoutParams) i.getLayoutParams()).rightMargin = Ui.dp(a, 12);
            r.addView(i, 0);
        }
        card.addView(g);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Ui.dp(a, 6);
        card.addView(Ui.primary(a, done[0] > 0 ? "Go on" : "Start", v -> ps.get(0).go.run()), lp);       // always the first that is left: after each one the list is shorter
        Kit.add(slot, card);
    }

    // ---------------------------------------------------------------- the reminder
    /** {title, text, what a tap opens} of the reminder. Off the screen's thread: AnkiDroid is asked. */
    static String[] reminder(Context c) {
        App app = App.get();
        String lang = app.lang(), title = "Today in " + Lang.name(lang);
        int lines = Review.due(lang).size(), tray = Tray.count(), min = 0;
        int[] due = AnkiDroid.dueToday(c);
        List<String> w = new ArrayList<>();
        if (lines > 0) { w.add(lines + (lines == 1 ? " line" : " lines") + " to review"); min += Review.usual(lines); }
        if (due != null && due[0] + due[1] > 0) { w.add(ankiName(due)); min += ankiMinutes(due); }
        if (tray > 0) { w.add(tray + (tray == 1 ? " card" : " cards") + " in the tray"); min += Math.max(1, tray / 6); }
        String last = Shortcuts.last(), name = name(last);
        if (!w.isEmpty()) {
            StringBuilder s = new StringBuilder();
            for (int i = 0; i < w.size(); i++) s.append(i == 0 ? "" : i == w.size() - 1 ? " and " : ", ").append(w.get(i));
            return new String[]{title, s + ": about " + min + " min", lines > 0 ? "review" : ""};
        }
        if (!name.isEmpty()) return new String[]{title, "Nothing to review. Go on with “" + name + "”?", "go"};
        return new String[]{title, "A video, or a few pages?", ""};
    }

    /** The title of the book or video LAST ("b:…", "v:…"). */
    private static String name(String last) {
        if (last.startsWith("v:")) return MainActivity.titleOf(new File(App.get().videoDir(), last.substring(2)));
        if (!last.startsWith("b:")) return "";
        String id = last.substring(2), own = App.get().prefs().getString("btitle_" + id, "");
        if (!own.isEmpty()) return own;
        try { return com.batchmine.pocket.core.Book.read(new File(App.get().dir("books"), id + ".json")).title; } catch (java.io.IOException | RuntimeException e) { return ""; }
    }
}
