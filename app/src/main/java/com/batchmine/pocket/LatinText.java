package com.batchmine.pocket;

import android.app.Activity;
import android.app.Dialog;
import android.content.Intent;
import android.graphics.Typeface;
import android.media.MediaPlayer;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

import com.batchmine.pocket.core.Json;
import com.batchmine.pocket.core.LatinDay;
import com.batchmine.pocket.core.LatinForms;
import com.batchmine.pocket.core.PcLink;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;

/** What the Latin plan gives to read, hear and tell (28 Dec 2026): the companion's notes, new words, the chapter and the stories in the Reader, the
 *  recordings, and the chapter in your own words. */
final class LatinText {
    private LatinText() { }

    private static LinearLayout column(Activity a) {
        LinearLayout l = Ui.col(a);
        l.setPadding(Ui.dp(a, 16), 0, Ui.dp(a, 16), Ui.dp(a, 24));
        return l;
    }

    // ================================================================ before you read
    private static final Map<String, String> SEC = new LinkedHashMap<>();
    static {
        SEC.put("0", "To begin with"); SEC.put("1", "Lēctiō prīma"); SEC.put("2", "Lēctiō altera"); SEC.put("3", "Lēctiō tertia"); SEC.put("4", "Lēctiō quārta");
        SEC.put("rec", "In short"); SEC.put("rome", "Life in Rome"); SEC.put("text", "While you read");
    }

    static void notes(Activity a, String chapter, Map<String, Object> more, Runnable done) {
        LinearLayout l = column(a);
        Dialog[] d = new Dialog[1];
        String sec = "";
        for (Object o : Json.arr(more.get("notes"))) {
            Map<String, Object> n = Json.obj(o);
            String s = n.get("s") instanceof Number ? String.valueOf((int) Json.num(n.get("s"), 0)) : Json.str(n.get("s"), "");
            if (!s.equals(sec)) { sec = s; l.addView(Ui.title(a, SEC.getOrDefault(s, "Notes"))); }
            LinearLayout c = Ui.card(a);
            String h = Json.str(n.get("h"), "");
            if (!h.isEmpty()) { TextView t = Ui.text(a, h, 17, Ui.TEXT); t.setTypeface(Ui.bold()); Ui.add(c, t, 6); }
            for (Object b : Json.arr(n.get("b"))) block(a, c, Json.obj(b));
            Ui.add(l, c, 8);
        }
        LatinPage.gap(l, 8);
        l.addView(Ui.primary(a, "On to the text", v -> { Ui.dismiss(d[0]); done.run(); }));
        d[0] = Ui.sheet(a, new Ui.Head(null, chapter + " · before you read", null), Ui.scroll(a, l), true);
        Guide.on(d[0], "latinnotes");
    }

    private static void block(Activity a, LinearLayout c, Map<String, Object> b) {
        String k = Json.str(b.get("k"), "");
        if (!k.equals("t")) {
            TextView t = Ui.text(a, Drill.rich(Json.str(b.get("t"), "")), k.equals("h") ? 16 : 15, Ui.TEXT);
            t.setLineSpacing(0, 1.15f);
            if (k.equals("h")) { t.setTypeface(Ui.medium()); t.setPadding(0, Ui.dp(a, 6), 0, 0); }
            t.setTextIsSelectable(true);
            Ui.add(c, t, 6);
            return;
        }
        List<Object> rows = Json.arr(b.get("r"));
        boolean one = true;
        for (Object r : rows) one &= Json.arr(r).size() < 2;
        if (one) for (Object r : rows) {
            TextView t = Ui.text(a, Drill.rich(Json.str(Json.arr(r).isEmpty() ? "" : Json.arr(r).get(0), "")), 15, Ui.TEXT);
            t.setPadding(Ui.dp(a, 12), 0, 0, 0);
            Ui.add(c, t, 4);
        } else {
            View t = Drill.table(a, rows, null, -1, -1);
            if (t instanceof HorizontalScrollView) { Ui.add(c, t, 8); return; }
            HorizontalScrollView s = new HorizontalScrollView(a);
            s.setHorizontalScrollBarEnabled(false);
            s.addView(t);
            Ui.add(c, s, 8);
        }
    }

    // ================================================================ words that are new
    static void fresh(Activity a, String chapter, List<Object> words, Runnable closed) {
        LinearLayout l = column(a);
        l.addView(Ui.hint(a, "Learn them in Anki as new cards while you work on the chapter. One you know already: tap “I know it”."));
        for (Object o : words) {
            Map<String, Object> w = Json.obj(o);
            LinearLayout r = Ui.row(a), t = Ui.col(a);
            r.setGravity(android.view.Gravity.CENTER_VERTICAL);
            TextView la = Ui.text(a, Json.str(w.get("w"), ""), 17, Ui.TEXT);
            la.setTypeface(Ui.medium());
            t.addView(la);
            t.addView(Ui.text(a, Json.str(w.get("gloss"), ""), 14, Ui.DIM));
            r.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            TextView[] c = new TextView[1];
            LinearLayout slot = Ui.row(a);
            Runnable[] draw = new Runnable[1];
            draw[0] = () -> {
                boolean on = Json.bool(w.get("know"), false);
                slot.removeAllViews();
                slot.addView(c[0] = Kit.chip(a, "I know it", on, v -> { w.put("know", on ? null : (Object) true); LatinPlan.act("word", "nid", (long) Json.num(w.get("nid"), 0), "know", on ? null : (Object) true); draw[0].run(); }));
                c[0].setContentDescription("I know " + Json.str(w.get("w"), ""));
            };
            draw[0].run();
            r.addView(slot);
            Ui.add(l, r, 10);
        }
        Dialog d = Ui.sheet(a, new Ui.Head(null, chapter + " · new words", null), Ui.scroll(a, l), true);
        Guide.on(d, "latinnew");
        d.setOnDismissListener(x -> closed.run());
    }

    // ================================================================ the text
    /** The book KEY of the PC in the Reader, copied first when it is not here; AT: [chapter, paragraph] of its copy, or nothing. */
    static void book(MainActivity a, String key, String title, List<Object> at) { book(a, key, title, at, false); }

    private static void book(MainActivity a, String key, String title, List<Object> at, boolean exact) {
        Runnable go = () -> {
            Intent i = new Intent(a, Reader.class).putExtra("id", "pc" + key);
            if (!at.isEmpty()) i.putExtra("chapter", (int) Json.num(at.get(0), 0));
            if (exact && at.size() > 1) i.putExtra("para", (int) Json.num(at.get(1), 0));
            a.startActivity(i);
        };
        if (new File(App.get().dir("books"), "pc" + key + ".json").isFile()) { go.run(); return; }
        if (App.get().pc() == null) { Ui.toast(a, "The book is on the PC. Link it first."); return; }
        waiting(a, title, "The PC sends the book. This happens only once.", (job, say) -> { PcWork.book(job, key, "la"); return true; }, ok -> { if (ok) go.run(); });
    }

    private interface Work { boolean run(Jobs.Job job, Consumer<String> say) throws IOException; }

    /** W, off the screen's thread, with a panel that says so; closed: called off. */
    private static void waiting(Activity a, String title, String text, Work w, Consumer<Boolean> then) {
        LinearLayout l = column(a);
        l.setGravity(android.view.Gravity.CENTER);
        l.addView(new android.widget.ProgressBar(a), new LinearLayout.LayoutParams(Ui.dp(a, 40), Ui.dp(a, 40)));
        TextView t = Ui.text(a, text, 14, Ui.DIM);
        t.setPadding(0, Ui.dp(a, 14), 0, 0);
        l.addView(t);
        Dialog d = Ui.sheet(a, new Ui.Head(null, title, null), l, false);
        Jobs.Job job = new Jobs.Job("latin", title, Jobs.WAIT, j -> { });
        d.setOnDismissListener(x -> job.cancelled = true);
        App.get().bg(() -> {
            boolean ok = false;
            String err = "";
            try { ok = w.run(job, s -> App.get().post(() -> t.setText(s))); }
            catch (IOException | RuntimeException e) { err = MainActivity.explain(e instanceof IOException ? (IOException) e : new IOException(e)); }
            boolean good = ok;
            String why = err;
            App.get().post(() -> {
                if (!d.isShowing()) return;
                Ui.dismiss(d);
                if (!good) Ui.alert(a, title, why.isEmpty() ? "It did not come." : why);
                then.accept(good);
            });
        });
    }

    // ================================================================ the extra stories
    static void stories(MainActivity a, int ch, Runnable closed) {
        LinearLayout l = column(a);
        Dialog[] d = new Dialog[1];
        Runnable[] draw = new Runnable[1];
        draw[0] = () -> {
            l.removeAllViews();
            List<Object> all = Json.arr(LatinDay.more(LatinPlan.pack(), ch).get("stories"));
            l.addView(Ui.hint(a, "Written for readers who have just finished chapter " + LatinForms.roman(ch) + ", with its grammar and the words up to here. One or two are enough."));
            for (Object o : all) {
                Map<String, Object> s = Json.obj(o);
                String id = Json.str(s.get("id"), ""), title = Json.str(s.get("title"), "");
                boolean read = Json.bool(s.get("read"), false);
                LinearLayout c = Ui.card(a);
                TextView t = Ui.text(a, (read ? "✓ " : "") + title, 18, Ui.TEXT);
                t.setTypeface(Ui.bold());
                c.addView(t);
                Ui.add(c, Ui.text(a, Json.str(s.get("book"), "") + " · " + LatinPage.many((int) Json.num(s.get("words"), 0), "word"), 13, Ui.DIM), 8);
                Flow f = new Flow(a, 8);
                f.addView(Kit.textButton(a, "Read", "Read " + title, true, v -> {
                    List<Object> at = Json.arr(s.get("at"));
                    if (at.isEmpty()) { Ui.toast(a, "The PC is still preparing it. Try again in a minute."); LatinPlan.sync(0, draw[0]); return; }
                    book(a, Json.str(s.get("key"), ""), Json.str(s.get("book"), ""), at, true);
                }));
                if (Json.bool(s.get("sound"), false)) f.addView(Kit.textButton(a, "Listen", "Listen to " + title, false, v -> listen(a, title, LatinPlan.story(id), LatinPlan.storyPath(id), "I have listened", () -> { })));
                List<Object> gl = Json.arr(s.get("gl"));
                if (!gl.isEmpty()) f.addView(Kit.textButton(a, "Words", "Words of " + title, false, v -> words(a, title, gl)));
                f.addView(Kit.textButton(a, read ? "Not read yet" : "I have read it", (read ? "Not read yet: " : "I have read ") + title, false, v -> { LatinPlan.act("story", "story", id, "done", !read); draw[0].run(); }));
                c.addView(f);
                Ui.add(l, c, 8);
            }
            boolean done = LatinDay.done(LatinDay.chapter(LatinPlan.pack(), ch), "story");
            if (!done) l.addView(Ui.primary(a, "Done with the stories", v -> { LatinPlan.act("step", "ch", ch, "step", "story", "done", true); Ui.dismiss(d[0]); }));
        };
        draw[0].run();
        d[0] = Ui.sheet(a, "Extra stories", Ui.scroll(a, l), true);
        d[0].setOnDismissListener(x -> closed.run());
    }

    private static void words(Activity a, String title, List<Object> gl) {
        LinearLayout l = column(a);
        for (Object o : gl) {
            List<Object> p = Json.arr(o);
            StringBuilder s = new StringBuilder();
            if (p.isEmpty()) s.append(o instanceof Map ? String.join("  ", values(Json.obj(o))) : Json.str(o, "")); else for (Object x : p) s.append(s.length() > 0 ? "  " : "").append(Json.str(x, ""));
            Ui.add(l, Ui.text(a, Drill.rich(s.toString()), 15, Ui.TEXT), 6);
        }
        Ui.sheet(a, new Ui.Head(null, title, null), Ui.scroll(a, l), false);
    }

    private static List<String> values(Map<String, Object> m) { List<String> out = new ArrayList<>(); for (Object v : m.values()) out.add(Json.str(v, "")); return out; }

    // ================================================================ a recording
    private static final float[] SPEEDS = {0.75f, 0.85f, 1f, 1.15f, 1.3f};

    /** The recording F, copied from PATH of the PC when it is not here yet. DONE: the button that ends it. */
    static void listen(Activity a, String title, File f, String path, String button, Runnable done) {
        if (f.length() > 0) { player(a, title, f, button, done); return; }
        PcLink pc = App.get().pc();
        if (pc == null) { Ui.toast(a, "The recording is on the PC. Link it first."); return; }
        waiting(a, title, "The recording is being copied…", (job, say) -> LatinPlan.fetch(pc, path, f, new PcLink.Bytes() {
            @Override public void progress(long n, long total) { if (total > 0) say.accept("The recording is being copied… " + 100 * n / total + " %"); }
            @Override public boolean cancelled() { return job.cancelled; }
        }), ok -> { if (ok) player(a, title, f, button, done); });
    }

    private static void player(Activity a, String title, File f, String button, Runnable done) {
        android.content.SharedPreferences sp = App.get().prefs();
        MediaPlayer mp = new MediaPlayer();
        try { mp.setDataSource(f.getPath()); mp.prepare(); }
        catch (IOException | RuntimeException e) {
            mp.release();
            //noinspection ResultOfMethodCallIgnored
            f.delete();                                     // a copy; the next try fetches it again
            Ui.alert(a, title, "The phone cannot play this recording.");
            return;
        }
        mp.setWakeMode(a.getApplicationContext(), android.os.PowerManager.PARTIAL_WAKE_LOCK);
        String key = "la_pos_" + f.getName();
        LinearLayout l = column(a);
        Dialog[] d = new Dialog[1];
        int long_ = mp.getDuration(), from = sp.getInt(key, 0);
        if (from > 0 && from < long_ - 5000) mp.seekTo(from);
        TextView time = Ui.text(a, "", 14, Ui.DIM);
        SeekBar bar = new SeekBar(a);
        bar.setMax(Math.max(1, long_));
        bar.setContentDescription("Place in the recording");
        TextView[] play = new TextView[1];
        float[] speed = {sp.getFloat("la_speed", 1f)};
        Runnable show = () -> {
            int at = mp.getCurrentPosition();
            bar.setProgress(at);
            time.setText(Ui.time(at / 1000.0) + " of " + Ui.time(long_ / 1000.0));
            play[0].setText(mp.isPlaying() ? "Pause" : "Play");
        };
        Runnable start = () -> { mp.start(); try { mp.setPlaybackParams(mp.getPlaybackParams().setSpeed(speed[0])); } catch (RuntimeException ignored) { } };
        play[0] = Ui.primary(a, "Play", v -> { if (mp.isPlaying()) mp.pause(); else start.run(); show.run(); });
        Ui.add(l, time, 6);
        Ui.add(l, bar, 12);
        Ui.add(l, Ui.buttons(a, Ui.button(a, "Back 10 s", v -> { mp.seekTo(Math.max(0, mp.getCurrentPosition() - 10000)); show.run(); }), play[0], Ui.button(a, "On 10 s", v -> { mp.seekTo(Math.min(long_, mp.getCurrentPosition() + 10000)); show.run(); })), 14);
        LinearLayout sp1 = Ui.col(a);
        Runnable[] chips = new Runnable[1];
        chips[0] = () -> {
            sp1.removeAllViews();
            String[] names = new String[SPEEDS.length];
            int on = -1;
            for (int i = 0; i < names.length; i++) { names[i] = String.valueOf(SPEEDS[i]).replaceAll("\\.0$", "") + "×"; if (SPEEDS[i] == speed[0]) on = i; }
            sp1.addView(Kit.chips(a, names, on, i -> { speed[0] = SPEEDS[i]; sp.edit().putFloat("la_speed", speed[0]).apply(); if (mp.isPlaying()) start.run(); chips[0].run(); }));
        };
        chips[0].run();
        Ui.add(l, sp1, 16);
        l.addView(Kit.textButton(a, button, button, false, v -> { Ui.dismiss(d[0]); done.run(); }));
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int p, boolean user) { if (user) { mp.seekTo(p); time.setText(Ui.time(p / 1000.0) + " of " + Ui.time(long_ / 1000.0)); } }
            @Override public void onStartTrackingTouch(SeekBar s) { }
            @Override public void onStopTrackingTouch(SeekBar s) { }
        });
        d[0] = Ui.sheet(a, new Ui.Head(null, title, null), l, false);
        Guide.on(d[0], "latinlisten");
        boolean[] open = {true};
        Runnable[] tick = new Runnable[1];
        tick[0] = () -> { if (open[0]) { if (mp.isPlaying()) show.run(); l.postDelayed(tick[0], 500); } };
        l.postDelayed(tick[0], 500);
        mp.setOnSeekCompleteListener(m -> { if (open[0]) show.run(); });
        mp.setOnCompletionListener(m -> { if (open[0]) { sp.edit().remove(key).apply(); show.run(); } });
        d[0].setOnDismissListener(x -> {
            open[0] = false;
            int at = mp.getCurrentPosition();
            if (at > 3000 && at < long_ - 5000) sp.edit().putInt(key, at).apply(); else sp.edit().remove(key).apply();
            mp.release();
        });
        show.run();
    }

    // ================================================================ tell the chapter
    /** CLOSED gets true when the step is done. */
    static void tell(Activity a, int ch, Consumer<Boolean> closed) {
        LinearLayout l = column(a), res = Ui.col(a);
        Dialog[] d = new Dialog[1];
        boolean[] end = {false}, hearing = {false}, asking = {false};
        Map<String, Object> last = Json.obj(LatinDay.more(LatinPlan.pack(), ch).get("tell"));
        Ui.add(l, Ui.text(a, Drill.rich("Think of these: *Quī sunt? Ubi sunt? Quid faciunt? Quid deinde fit?* Short sentences are best."), 15, Ui.TEXT), 10);
        EditText in = Ui.input(a, Json.str(last.get("text"), ""), "Three to five Latin sentences");
        in.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE | android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES | android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        in.setSingleLine(false);
        in.setMinLines(4);
        in.setGravity(android.view.Gravity.TOP);
        in.setTextSize(18);
        in.setImeHintLocales(new android.os.LocaleList(Locale.forLanguageTag("la")));
        Ui.add(l, in, 8);
        TextView say = Ui.text(a, "", 14, Ui.DIM);
        Ui.add(l, say, 8);
        Dictate.Ears ears = Dictate.ears.get();
        TextView[] mic = new TextView[1];
        TextView check = Ui.primary(a, "Check it", v -> {
            String text = in.getText().toString().trim().replaceAll("\\s+", " ");
            if (text.isEmpty()) { Ui.toast(a, "Write or say a sentence first"); return; }
            if (hearing[0] || asking[0]) return;
            PcLink pc = App.get().pc();
            Runnable later = () -> { LatinPlan.act("tell", "ch", ch, "text", text); say.setText("The PC does not answer now. Your sentences are kept, and the AI corrects them when the PC has them. Look here again then."); };
            if (pc == null) { later.run(); return; }
            asking[0] = true;
            res.removeAllViews();
            say.setText("The AI on the PC reads it. This can take a minute…");
            Map<String, Object> b = new LinkedHashMap<>();
            b.put("ch", (double) ch); b.put("text", text);
            App.get().bg(() -> {
                Map<String, Object> got = null;
                String err = "";
                boolean away = false;
                try { got = pc.post("/api/latin/path/tell", b, 180000); if (got.get("error") != null) { err = Json.str(got.get("error"), ""); got = null; } }
                catch (PcLink.Refused e) { err = e.why.isEmpty() ? MainActivity.explain(e) : e.why; }
                catch (IOException e) { away = true; }
                Map<String, Object> r = got;
                String why = err;
                boolean off = away;
                App.get().post(() -> {
                    asking[0] = false;
                    if (r != null) { LatinDay.more(LatinPlan.pack(), ch).put("tell", r); PcMore.keep(LatinPlan.KEY, LatinPlan.pack()); }
                    if (off) later.run(); else say.setText(r != null ? "" : why);
                    if (r != null) told(a, res, ch, r);
                });
            });
        });
        if (ears != null) mic[0] = Ui.button(a, "Speak", v -> {
            if (hearing[0]) { ears.stop(); return; }
            if (!Mic.may(a, "Speak", say::setText)) return;
            hearing[0] = true;
            mic[0].setText("Stop");
            say.setText("Say a sentence in Latin…");
            String before = in.getText().toString().trim();
            Runnable over = () -> { hearing[0] = false; mic[0].setText("Speak"); };
            ears.listen(a, "la", (s, all) -> {
                if (!s.equals("…")) { in.setText((before + " " + s).trim()); in.setSelection(in.length()); }
                if (all) { over.run(); say.setText(s.trim().isEmpty() ? "Nothing was heard. Try again." : "Look at what it heard, then tap Check it."); }
                return null;
            }, why -> { over.run(); say.setText(why); });
        });
        Ui.add(l, mic[0] == null ? check : Ui.buttons(a, mic[0], check), 8);
        l.addView(Kit.textButton(a, "Done", "Done with this step", false, v -> { end[0] = true; Ui.dismiss(d[0]); }));
        LatinPage.gap(l, 10);
        l.addView(res);
        if (!Json.arr(last.get("rows")).isEmpty()) told(a, res, ch, last);
        else if (!last.isEmpty()) say.setText("The AI has not corrected these yet.");
        List<Object> words = Json.arr(LatinDay.more(LatinPlan.pack(), ch).get("all"));
        if (!words.isEmpty()) {
            l.addView(Ui.title(a, "Words of the chapter"));
            StringBuilder s = new StringBuilder();
            for (Object o : words) s.append(s.length() > 0 ? " · " : "").append("*").append(Json.str(Json.obj(o).get("w"), "")).append("* ").append(Json.str(Json.obj(o).get("gloss"), ""));
            l.addView(Ui.text(a, Drill.rich(s.toString()), 14, Ui.DIM));
        }
        d[0] = Ui.sheet(a, new Ui.Head(null, "Tell chapter " + LatinForms.roman(ch), null), Ui.scroll(a, l), true);
        Guide.on(d[0], "latintell");
        if (d[0].getWindow() != null) d[0].getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        d[0].setOnDismissListener(x -> { if (ears != null) ears.stop(); closed.accept(end[0]); });
        if (!last.isEmpty() && Json.arr(last.get("rows")).isEmpty()) LatinPlan.sync(0, () -> {               // told while the PC was off: corrected by now?
            Map<String, Object> now = Json.obj(LatinDay.more(LatinPlan.pack(), ch).get("tell"));
            if (d[0].isShowing() && !Json.arr(now.get("rows")).isEmpty() && res.getChildCount() == 0 && !asking[0]) { say.setText(""); told(a, res, ch, now); }
        });
    }

    private static void told(Activity a, LinearLayout res, int ch, Map<String, Object> x) {
        res.removeAllViews();
        List<Object> rows = Json.arr(x.get("rows"));
        int good = 0;
        for (Object o : rows) if (Json.bool(Json.obj(o).get("ok"), false)) good++;
        res.addView(Ui.title(a, good == rows.size() ? "All correct" : good + " of " + LatinPage.many(rows.size(), "sentence") + " correct"));
        if (!Json.str(x.get("say"), "").isEmpty()) Ui.add(res, Ui.text(a, Json.str(x.get("say"), ""), 15, Ui.TEXT), 8);
        for (int i = 0; i < rows.size(); i++) {
            Map<String, Object> r = Json.obj(rows.get(i));
            boolean ok = Json.bool(r.get("ok"), false);
            LinearLayout c = Ui.card(a);
            TextView t = Ui.text(a, (ok ? "✓ " : "✗ ") + Json.str(r.get("said"), ""), 17, ok ? Ui.good() : Ui.TEXT);
            c.addView(t);
            if (!ok) { TextView w = Ui.text(a, Json.str(r.get("right"), ""), 17, Ui.good()); w.setTypeface(Typeface.create(Ui.medium(), Typeface.NORMAL)); w.setPadding(0, Ui.dp(a, 4), 0, 0); c.addView(w); }
            if (!Json.str(r.get("note"), "").isEmpty()) c.addView(Ui.text(a, Json.str(r.get("note"), ""), 14, Ui.DIM));
            int at = i;
            if (!ok) c.addView(Kit.textButton(a, "Mine was right", "Mine was right: not kept as a mistake", false, v -> {
                PcLink pc = App.get().pc();
                Map<String, Object> b = new LinkedHashMap<>();
                b.put("ch", (double) ch); b.put("i", (double) at);
                App.get().bg(() -> {
                    String err = pc == null ? "The PC is not linked." : "";
                    if (pc != null) try { pc.post("/api/latin/path/tell/mine", b, 20000); } catch (IOException e) { err = MainActivity.explain(e); }
                    String why = err;
                    App.get().post(() -> { if (!why.isEmpty()) { Ui.toast(a, why); return; } r.put("ok", true); r.put("note", ""); PcMore.keep(LatinPlan.KEY, LatinPlan.pack()); told(a, res, ch, x); });
                });
            }));
            Ui.add(res, c, 8);
        }
        if (!Json.str(x.get("who"), "").isEmpty()) res.addView(Ui.hint(a, "Corrected by " + Json.str(x.get("who"), "") + ". It can be wrong."));
    }
}
