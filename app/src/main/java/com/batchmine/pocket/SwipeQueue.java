package com.batchmine.pocket;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Typeface;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.StyleSpan;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.batchmine.pocket.core.Json;
import com.batchmine.pocket.core.PcLink;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Swipe the queue (13 Dec 2026): the PC's Mining queue as full-screen cards, one sentence at a time.
 *  Swipe right (or ✓) keeps it, left (or ✕) drops it, ↶ takes the last one back. At the end the kept ones become cards on the PC,
 *  through the PC's usual card pipeline (its sound and picture). Uses the PC's /api/automine routes, the same as its phone page. */
final class SwipeQueue {
    private SwipeQueue() { }

    static final class Line {
        String item, lid, text, tr, word, title, kind;
        Line(String item, String lid) { this.item = item; this.lid = lid; }
    }

    /** {sentences to look at, kept and waiting} for Today, or null when the PC does not answer. Slow: call it off the main thread. */
    static int[] counts(PcLink pc, String lang) {
        try {
            Map<String, Object> r = pc.get("/api/automine?lang=" + PcLink.enc(lang), 8000);
            return new int[]{(int) Json.num(r.get("todo"), 0), (int) Json.num(r.get("keep"), 0)};
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    static String id(Object v) {
        if (v instanceof Number) { double d = ((Number) v).doubleValue(); if (d == Math.rint(d)) return String.valueOf((long) d); }
        return Json.str(v, "");
    }

    static void open(Activity a, Runnable closed) {
        App app = App.get();
        PcLink pc = app.pc();
        if (pc == null) { Ui.toast(a, "Link the PC first (Settings): the queue lives there"); return; }
        String lang = app.lang();
        Ui.toast(a, "Getting the queue…");
        app.bg(() -> {
            try {
                Map<String, Object> r = pc.get("/api/automine?lang=" + PcLink.enc(lang), 30000);
                List<Line> lines = new ArrayList<>();
                Set<String> keptItems = new LinkedHashSet<>();
                for (Object o : Json.arr(r.get("items"))) {
                    Map<String, Object> it = Json.obj(o);
                    String iid = id(it.get("id"));
                    for (Object lo : Json.arr(it.get("lines"))) {
                        Map<String, Object> ln = Json.obj(lo);
                        String st = Json.str(ln.get("state"), "");
                        if ("keep".equals(st)) keptItems.add(iid);
                        if (!st.isEmpty()) continue;
                        Line l = new Line(iid, id(ln.get("lid")));
                        l.text = Json.str(ln.get("text"), "");
                        l.tr = Json.str(ln.get("tr"), "");
                        l.word = Json.str(ln.get("word"), "");
                        l.title = Json.str(it.get("title"), "");
                        l.kind = Json.str(it.get("kind"), "video");
                        lines.add(l);
                    }
                }
                app.post(() -> {
                    if (lines.isEmpty() && keptItems.isEmpty()) { Ui.alert(a, "The queue is empty", "Nothing waits in the Mining queue for this language. The PC fills it as you watch and read."); return; }
                    new Deck(a, pc, lang, lines, keptItems, closed).show();
                });
            } catch (IOException | RuntimeException e) {
                app.post(() -> Ui.alert(a, "Could not get the queue", MainActivity.explain(e)));
            }
        });
    }

    private static final class Deck {
        final Activity a; final PcLink pc; final String lang; final List<Line> lines; final Set<String> kept; final Runnable closed;
        final App app = App.get();
        final List<Object[]> done = new ArrayList<>();          // {Line, keep?} in order, for ↶
        int at;
        Dialog d;
        FrameLayout stage;
        TextView count;
        android.media.MediaPlayer mp;

        Deck(Activity a, PcLink pc, String lang, List<Line> lines, Set<String> kept, Runnable closed) {
            this.a = a; this.pc = pc; this.lang = lang; this.lines = lines; this.kept = kept; this.closed = closed;
        }

        void show() {
            d = new Dialog(a, android.R.style.Theme_DeviceDefault_NoActionBar);
            LinearLayout root = Ui.col(a);
            root.setBackgroundColor(Ui.BG);
            int p = Ui.dp(a, 16);
            root.setPadding(p, p, p, p);
            LinearLayout head = Ui.row(a);
            head.setGravity(Gravity.CENTER_VERTICAL);
            LinearLayout hc = Ui.col(a);
            TextView t = Ui.text(a, "Mining queue", 22, Ui.TEXT);
            t.setTypeface(Ui.bold());
            hc.addView(t);
            count = Ui.text(a, "", 13, Ui.DIM);
            hc.addView(count);
            head.addView(hc, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            head.addView(Kit.textButton(a, "✕", "Close", false, v -> Ui.dismiss(d)));
            root.addView(head);
            stage = new FrameLayout(a);
            LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
            slp.topMargin = Ui.dp(a, 12); slp.bottomMargin = Ui.dp(a, 12);
            root.addView(stage, slp);
            LinearLayout btns = Ui.row(a);
            btns.setGravity(Gravity.CENTER);
            btns.addView(round("✕", "Drop (swipe left)", 0xFFC01C28, v -> decide(false)));
            btns.addView(round("↶", "Take the last one back", Ui.DIM, v -> undo()));
            btns.addView(round("♪", "Hear the line", Ui.ACCENT, v -> hear()));
            btns.addView(round("✓", "Keep (swipe right)", 0xFF26A269, v -> decide(true)));
            root.addView(btns);
            TextView tip = Ui.hint(a, "Swipe right to keep, left to drop. Kept ones become cards on the PC when you finish.");
            tip.setGravity(Gravity.CENTER);
            root.addView(tip);
            d.setContentView(root);
            Ui.edges(root);
            d.setOnDismissListener(x -> { stopSound(); if (closed != null) closed.run(); });
            try { d.show(); } catch (RuntimeException ignored) { return; }
            Guide.on(d, "miningqueue");
            draw();
        }

        View round(String s, String label, int color, View.OnClickListener l) {
            TextView b = Ui.text(a, s, 24, color);
            b.setGravity(Gravity.CENTER);
            b.setTypeface(Ui.bold());
            b.setContentDescription(label);
            b.setBackground(Ui.press(Ui.CARD, Ui.mix(Ui.CARD, color, 0.5f), Ui.dp(a, 99)));
            b.setOnClickListener(l);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Ui.dp(a, 60), Ui.dp(a, 60));
            lp.setMargins(Ui.dp(a, 10), 0, Ui.dp(a, 10), Ui.dp(a, 6));
            b.setLayoutParams(lp);
            return b;
        }

        void draw() {
            stage.removeAllViews();
            stopSound();
            int left = lines.size() - at;
            count.setText(left > 0 ? left + " to look at · " + keptCount() + " kept" : keptCount() + " kept");
            if (at >= lines.size()) { finish(); return; }
            Line l = lines.get(at);
            LinearLayout card = Ui.card(a);
            card.setGravity(Gravity.CENTER_HORIZONTAL);
            int p = Ui.dp(a, 16);
            card.setPadding(p, p, p, p);
            if ("video".equals(l.kind)) {
                ImageView pic = new ImageView(a);
                pic.setScaleType(ImageView.ScaleType.CENTER_CROP);
                pic.setBackground(Ui.round(Ui.CARD2, Ui.dp(a, 12)));
                pic.setClipToOutline(true);
                card.addView(pic, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(a, 190)));
                picture(l, pic);
            }
            TextView src = Ui.text(a, l.title, 12, Ui.DIM);
            src.setPadding(0, Ui.dp(a, 10), 0, Ui.dp(a, 6));
            card.addView(src);
            SpannableString s = new SpannableString(l.text);
            int w = l.word.isEmpty() ? -1 : l.text.toLowerCase(Locale.ROOT).indexOf(l.word.toLowerCase(Locale.ROOT));
            if (w >= 0) s.setSpan(new StyleSpan(Typeface.BOLD), w, w + l.word.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            TextView sen = Ui.text(a, s, 22, Ui.TEXT);
            sen.setGravity(Gravity.CENTER);
            card.addView(sen);
            if (!l.word.isEmpty()) {
                TextView wd = Ui.pill(a, "new word: " + l.word, Ui.ON_ACC, Ui.ACCENT);
                LinearLayout.LayoutParams wl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                wl.topMargin = Ui.dp(a, 10);
                card.addView(wd, wl);
                wd.setOnClickListener(v -> { Cards.Request r = new Cards.Request(); r.lang = lang; r.kind = "text"; r.sentence = l.text; r.title = l.title; WordSheet.show(a, lang, l.word, r, null); });
            }
            if (!l.tr.isEmpty()) {
                TextView tr = Ui.text(a, "Tap for the translation", 14, Ui.DIM);
                tr.setGravity(Gravity.CENTER);
                tr.setPadding(0, Ui.dp(a, 12), 0, 0);
                tr.setOnClickListener(v -> tr.setText(l.tr));
                card.addView(tr);
            }
            FrameLayout.LayoutParams cl = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER);
            stage.addView(card, cl);
            swipe(card);
            card.setAlpha(0f); card.setScaleX(0.96f); card.setScaleY(0.96f);
            card.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(160).start();
            if ("video".equals(l.kind) && app.prefs().getBoolean("queue_autoplay", true)) hear();
        }

        int keptCount() {
            int n = 0;
            for (Object[] o : done) if ((Boolean) o[1]) n++;
            return n;
        }

        /** The card follows the finger; let go past a third of the width and it is decided. */
        void swipe(View card) {
            float[] x0 = new float[1];
            card.setOnTouchListener((v, e) -> {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN: x0[0] = e.getRawX(); return true;
                    case MotionEvent.ACTION_MOVE: {
                        float dx = e.getRawX() - x0[0];
                        v.setTranslationX(dx);
                        v.setRotation(dx / v.getWidth() * 12f);
                        v.setBackground(Ui.round(dx > 0 ? Ui.mix(Ui.CARD, 0xFF26A269, Math.min(0.35f, Math.abs(dx) / v.getWidth())) : Ui.mix(Ui.CARD, 0xFFC01C28, Math.min(0.35f, Math.abs(dx) / v.getWidth())), Ui.dp(a, 16)));
                        return true;
                    }
                    case MotionEvent.ACTION_UP: case MotionEvent.ACTION_CANCEL: {
                        float dx = e.getRawX() - x0[0];
                        if (Math.abs(dx) > v.getWidth() / 3f) { fly(v, dx > 0); return true; }
                        if (Math.abs(dx) < Ui.dp(a, 8)) v.performClick();
                        v.animate().translationX(0).rotation(0).setDuration(150).start();
                        v.setBackground(Ui.cardBg(a));
                        return true;
                    }
                    default: return false;
                }
            });
        }

        void fly(View v, boolean keep) {
            v.animate().translationX((keep ? 1 : -1) * v.getWidth() * 1.4f).rotation(keep ? 18 : -18).alpha(0f).setDuration(180)
                    .withEndAction(() -> decide(keep)).start();
        }

        void decide(boolean keep) {
            if (at >= lines.size()) return;
            Line l = lines.get(at);
            stage.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK);
            done.add(new Object[]{l, keep});
            if (keep) kept.add(l.item);
            at++;
            send(l, keep);
            draw();
        }

        void undo() {
            if (done.isEmpty()) { Ui.toast(a, "Nothing to take back"); return; }
            Object[] o = done.remove(done.size() - 1);
            Line l = (Line) o[0];
            at = Math.max(0, lines.indexOf(l));
            send(l, null);
            draw();
        }

        void send(Line l, Boolean keep) {
            Map<String, Object> b = new LinkedHashMap<>();
            b.put("id", l.item); b.put("lid", l.lid); b.put("keep", keep);
            app.bg(() -> {
                try { pc.post("/api/automine/decide", b, 15000); }
                catch (IOException | RuntimeException e) { app.post(() -> Ui.toast(a, "The PC did not take it: " + MainActivity.explain(e))); }
            });
        }

        void picture(Line l, ImageView into) {
            File f = new File(a.getCacheDir(), "aq_" + Integer.toHexString((l.item + "|" + l.lid).hashCode()) + ".jpg");
            app.bg(() -> {
                try {
                    if (!f.isFile() || f.length() < 200)
                        pc.download("/api/automine/media?id=" + PcLink.enc(l.item) + "&lid=" + PcLink.enc(l.lid) + "&what=image", f, null);
                    Bitmap bm = BitmapFactory.decodeFile(f.getPath());
                    if (bm != null) app.post(() -> into.setImageBitmap(bm));
                } catch (IOException | RuntimeException ignored) { app.post(() -> into.setVisibility(View.GONE)); }
            });
        }

        void hear() {
            if (at >= lines.size()) return;
            Line l = lines.get(at);
            if (!"video".equals(l.kind)) { Ui.toast(a, "A line from a book has no sound"); return; }
            stopSound();
            try {
                mp = new android.media.MediaPlayer();
                mp.setDataSource(pc.base + "/api/automine/media?id=" + PcLink.enc(l.item) + "&lid=" + PcLink.enc(l.lid) + "&what=audio&t=" + PcLink.enc(pc.token));
                mp.setOnPreparedListener(android.media.MediaPlayer::start);
                mp.setOnErrorListener((m, w, x) -> true);
                mp.prepareAsync();
            } catch (IOException | RuntimeException ignored) { }
        }

        void stopSound() {
            if (mp != null) { try { mp.release(); } catch (RuntimeException ignored) { } mp = null; }
        }

        /** The end: the kept lines become cards on the PC (one call per episode or chapter). */
        void finish() {
            LinearLayout box = Ui.col(a);
            box.setGravity(Gravity.CENTER);
            int k = keptCount();
            TextView t = Ui.text(a, lines.isEmpty() ? "Nothing new to look at" : "All done", 24, Ui.TEXT);
            t.setTypeface(Ui.bold());
            t.setGravity(Gravity.CENTER);
            box.addView(t);
            TextView s = Ui.text(a, kept.isEmpty() ? "You kept none this time." : (k > 0 ? "You kept " + k + "." : "Some kept lines are waiting from before.") + " The PC makes the cards with their sound and picture.", 15, Ui.DIM);
            s.setGravity(Gravity.CENTER);
            s.setPadding(0, Ui.dp(a, 8), 0, Ui.dp(a, 16));
            box.addView(s);
            if (!kept.isEmpty()) box.addView(Kit.textButton(a, "Make the cards", "Make the cards of the kept lines on the PC", true, v -> make()));
            stage.addView(box, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        }

        void make() {
            List<String> items = new ArrayList<>(kept);
            Ui.toast(a, "The PC is making the cards…");
            Ui.dismiss(d);
            app.bg(() -> {
                int ok = 0; String err = null;
                for (String iid : items) {
                    Map<String, Object> b = new LinkedHashMap<>();
                    b.put("id", iid);
                    try { Map<String, Object> r = pc.post("/api/automine/make", b, 600000); ok += (int) Json.num(r.get("lines"), 0); if (r.containsKey("error")) err = Json.str(r.get("error"), ""); }
                    catch (IOException | RuntimeException e) { err = MainActivity.explain(e); }
                }
                int okF = ok; String errF = err;
                app.post(() -> Ui.toast(a, errF == null ? (okF > 0 ? okF + " cards made" : "Cards made") : "Cards: " + errF));
            });
        }
    }
}
