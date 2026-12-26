package com.batchmine.pocket;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.media.MediaPlayer;
import android.net.Uri;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;

/** A card as it will be (24 Dec 2026): its picture, its sound, its texts, each to be corrected before it is made, or made again. */
final class CardSheet {
    static final String LOOK = "card_look";                  // on: every card is shown first

    private final Activity a;
    private final Cards.Request r;
    private Dialog d;
    private MediaPlayer mp;
    private boolean closed;
    private int cut;                                         // which sound was asked for last
    private TextView times, play, frameAt;
    private ImageView pic;
    private LinearLayout own;                                // your own picture, or the way to one

    private CardSheet(Activity a, Cards.Request of, String title, String make, Consumer<Cards.Request> then) {
        this.a = a;
        r = of.copy();
        LinearLayout l = Ui.col(a);
        l.setPadding(Ui.dp(a, 16), 0, Ui.dp(a, 16), Ui.dp(a, 16));
        boolean video = r.kind.equals("video") && !r.video.isEmpty();
        if (video) picture(l);
        own = Ui.col(a);
        l.addView(own);
        ownPicture();
        if (video) sound(l);
        EditText w = field(l, "Word", r.word, 1), s = field(l, "Sentence", r.sentence, 2), t = field(l, "Translation", r.translation, 1);
        List<Runnable> read = new ArrayList<>();
        meanings(l, read);
        android.widget.CheckBox always = new android.widget.CheckBox(a);
        always.setText("Show every card like this first");
        always.setTextColor(Ui.DIM);
        always.setTextSize(14);
        always.setButtonTintList(android.content.res.ColorStateList.valueOf(Ui.ACCENT));
        always.setChecked(App.get().prefs().getBoolean(LOOK, false));
        always.setOnCheckedChangeListener((b, on) -> App.get().prefs().edit().putBoolean(LOOK, on).apply());
        LinearLayout page = Ui.col(a);
        page.addView(Ui.scroll(a, l), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        LinearLayout foot = Ui.col(a);
        foot.setPadding(Ui.dp(a, 16), Ui.dp(a, 6), Ui.dp(a, 16), Ui.dp(a, 14));
        foot.addView(always);
        LinearLayout bs = Ui.row(a);
        bs.addView(Kit.textButton(a, make, make, true, v -> {
            String old = r.word;
            r.word = w.getText().toString().trim();
            if (r.word.isEmpty()) { w.setError("The card needs a word"); return; }
            if (!r.word.equalsIgnoreCase(old) && !Cards.has(r.sentence, r.surface)) r.surface = r.word;
            r.sentence = s.getText().toString().trim();
            r.translation = t.getText().toString().trim();
            for (Runnable x : read) x.run();
            Ui.dismiss(this.d);
            then.accept(r);
        }), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        foot.addView(bs);
        page.addView(foot);
        d = Ui.sheet(a, title, page, true);
        Guide.on(d, "cardsheet");
        d.setOnDismissListener(x -> { closed = true; quiet(); });
    }

    static void show(Activity a, Cards.Request r, String title, String make, Consumer<Cards.Request> then) { new CardSheet(a, r, title, make, then); }

    private EditText field(LinearLayout l, String name, String text, int lines) {
        TextView h = Ui.text(a, name, 13, Ui.DIM);
        h.setPadding(Ui.dp(a, 2), Ui.dp(a, 12), 0, Ui.dp(a, 4));
        l.addView(h);
        EditText e = Ui.input(a, text, name.toLowerCase(Locale.ROOT));
        e.setContentDescription(name);
        e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        e.setMinLines(lines);
        l.addView(e);
        return e;
    }

    // ---------------------------------------------------------------- the meanings: tick what the card should say
    private void meanings(LinearLayout l, List<Runnable> read) {
        List<String[]> all = new ArrayList<>();                                      // {language of the definition, meaning}
        for (Map.Entry<String, List<String>> e : r.picked.entrySet()) for (String m : e.getValue()) if (!m.equals("-")) all.add(new String[]{e.getKey(), m});
        boolean picked = !all.isEmpty();
        if (!picked) for (String g : r.glosses) if (!g.trim().isEmpty() && all.size() < 8) all.add(new String[]{"", g.trim()});
        if (all.isEmpty()) return;
        TextView h = Ui.text(a, picked ? "Meanings on the card" : "Meanings", 13, Ui.DIM);
        h.setPadding(Ui.dp(a, 2), Ui.dp(a, 14), 0, 0);
        l.addView(h);
        List<android.widget.CheckBox> cs = new ArrayList<>();
        for (String[] m : all) {
            android.widget.CheckBox c = new android.widget.CheckBox(a);
            c.setText(m[1]);
            c.setTextColor(Ui.TEXT);
            c.setTextSize(15);
            c.setMinHeight(Ui.dp(a, 44));
            c.setButtonTintList(android.content.res.ColorStateList.valueOf(Ui.ACCENT));
            c.setChecked(true);
            l.addView(c);
            cs.add(c);
        }
        read.add(() -> {
            boolean every = true;
            for (android.widget.CheckBox c : cs) every &= c.isChecked();
            if (every) return;                               // nothing taken away: as it was
            if (picked) {
                Map<String, List<String>> to = new java.util.LinkedHashMap<>();
                for (int k = 0; k < all.size(); k++) if (cs.get(k).isChecked()) to.computeIfAbsent(all.get(k)[0], x -> new ArrayList<>()).add(all.get(k)[1]);
                r.picked = to;
            } else {
                List<String> to = new ArrayList<>();
                for (int k = 0; k < all.size(); k++) if (cs.get(k).isChecked()) to.add(all.get(k)[1]);
                r.glosses = to;
                r.defHtml = Cards.glossHtml(to);
            }
        });
    }

    // ---------------------------------------------------------------- the picture
    private void picture(LinearLayout l) {
        pic = new ImageView(a);
        pic.setScaleType(ImageView.ScaleType.FIT_CENTER);
        pic.setAdjustViewBounds(true);
        pic.setMaxHeight(Ui.dp(a, 190));
        pic.setContentDescription("Picture of the card");
        pic.setVisibility(View.GONE);
        l.addView(pic, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout row = Ui.row(a);
        row.setGravity(Gravity.CENTER);
        frameAt = Ui.text(a, "", 13, Ui.DIM);
        frameAt.setGravity(Gravity.CENTER);
        row.addView(step("‹", "Earlier picture", () -> moveFrame(-0.4)));
        row.addView(frameAt, new LinearLayout.LayoutParams(Ui.dp(a, 130), ViewGroup.LayoutParams.WRAP_CONTENT));
        row.addView(step("›", "Later picture", () -> moveFrame(0.4)));
        row.setVisibility(View.GONE);
        pic.setTag(row);
        l.addView(row);
        frame();
    }

    /** A picture of your own goes on the card instead of the one from the video. */
    private void ownPicture() {
        own.removeAllViews();
        boolean has = FramePick.has(r);
        if (pic != null) { boolean film = !has && pic.getDrawable() != null; pic.setVisibility(film ? View.VISIBLE : View.GONE); ((View) pic.getTag()).setVisibility(film ? View.VISIBLE : View.GONE); }
        if (has) {
            ImageView v = new ImageView(a);
            v.setImageBitmap(BitmapFactory.decodeFile(r.photo));
            v.setAdjustViewBounds(true);
            v.setMaxHeight(Ui.dp(a, 190));
            v.setContentDescription("Your picture on the card");
            own.addView(v, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            own.addView(Ui.flat(a, "Take it off the card", x -> { r.photo = ""; ownPicture(); }));
        } else own.addView(FramePick.own(a, r, null, p -> { if (closed) return; r.photo = p; ownPicture(); }));
    }

    private void moveFrame(double by) { r.frameAt = Math.max(0, at() + by); frame(); }

    private double at() { return r.frameAt >= 0 ? r.frameAt : (r.start + r.end) / 2; }

    private void frame() {
        double t = at();
        frameAt.setText("Picture at " + Ui.time(t));
        App.get().bg(() -> {
            File f = new File(a.getCacheDir(), "look_" + System.nanoTime() + ".jpg");
            try {
                if (!MediaCut.hasPicture(a, Uri.parse(r.video))) return;
                MediaCut.frame(a, Uri.parse(r.video), t, f);
                Bitmap b = BitmapFactory.decodeFile(f.getPath());
                App.get().post(() -> { if (closed || b == null || at() != t) return; pic.setImageBitmap(b); if (FramePick.has(r)) return; pic.setVisibility(View.VISIBLE); ((View) pic.getTag()).setVisibility(View.VISIBLE); });
            } catch (IOException | RuntimeException ignored) { /* no picture to show: the card is made all the same */ }
            finally { f.delete(); }
        });
    }

    // ---------------------------------------------------------------- the sound
    private void sound(LinearLayout l) {
        LinearLayout row = Ui.row(a);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, Ui.dp(a, 8), 0, 0);
        play = Kit.textButton(a, "▶  Hear it", "Hear the sound of the card", false, v -> hear());
        row.addView(play);
        times = Ui.text(a, "", 13, Ui.DIM);
        times.setPadding(Ui.dp(a, 12), 0, 0, 0);
        row.addView(times, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        l.addView(row);
        LinearLayout tune = Ui.row(a);
        tune.setPadding(0, Ui.dp(a, 6), 0, 0);
        tune.addView(ends("Begins", true), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        tune.addView(ends("Ends", false), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        l.addView(tune);
        length();
    }

    private View ends(String name, boolean start) {
        LinearLayout b = Ui.row(a);
        b.setGravity(Gravity.CENTER_VERTICAL);
        b.addView(Ui.text(a, name, 14, Ui.TEXT));
        b.addView(step("−", name + " earlier", () -> move(start, -0.2)));
        b.addView(step("+", name + " later", () -> move(start, 0.2)));
        return b;
    }

    private void move(boolean start, double by) {
        if (start) r.start = Math.max(0, Math.min(r.end - 0.3, r.start + by)); else r.end = Math.max(r.start + 0.3, r.end + by);
        length();
        hear();
    }

    private void length() { times.setText(String.format(Locale.ROOT, "%.1f s, from %s", r.end - r.start, Ui.time(r.start))); }

    private View step(String s, String what, Runnable go) {
        TextView t = Ui.text(a, s, 20, Ui.TEXT);
        t.setGravity(Gravity.CENTER);
        t.setMinWidth(Ui.dp(a, 48));
        t.setMinHeight(Ui.dp(a, 48));
        t.setContentDescription(what);
        t.setBackground(Ui.press(0, 0, Ui.dp(a, 99)));
        t.setOnClickListener(v -> go.run());
        return t;
    }

    private void hear() {
        if (mp != null && mp.isPlaying()) { quiet(); }
        int mine = ++cut;
        android.content.SharedPreferences p = App.get().prefs();
        double from = Math.max(0, r.start - p.getInt("padb_ms", p.getInt("pad_ms", 250)) / 1000.0), to = r.end + p.getInt("pada_ms", p.getInt("pad_ms", 250)) / 1000.0;
        play.setText("…");
        App.get().bg(() -> {
            File f = null;
            try { f = MediaCut.audio(a, Uri.parse(r.video), from, to, a.getCacheDir(), "look_" + mine); } catch (IOException | RuntimeException ignored) { /* said below */ }
            File s = f;
            App.get().post(() -> {
                if (closed || mine != cut) { if (s != null) s.delete(); return; }
                play.setText("▶  Hear it");
                if (s == null) { Ui.toast(a, "The phone cannot cut the sound out of this video"); return; }
                quiet();
                try {
                    MediaPlayer m = mp = new MediaPlayer();
                    m.setDataSource(s.getPath());
                    m.setOnCompletionListener(x -> { if (mp == m) quiet(); });
                    m.prepare();
                    m.start();
                } catch (IOException | RuntimeException e) { quiet(); Ui.toast(a, "This sound does not play"); }
                finally { App.get().ui.postDelayed(s::delete, 30000); }
            });
        });
    }

    private void quiet() { MediaPlayer m = mp; mp = null; if (m != null) try { m.release(); } catch (RuntimeException ignored) { } }
}
