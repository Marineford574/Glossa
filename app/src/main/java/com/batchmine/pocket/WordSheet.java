package com.batchmine.pocket;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.webkit.WebView;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.batchmine.pocket.core.Dictionaries;
import com.batchmine.pocket.core.Json;
import com.batchmine.pocket.core.WordStore;

import java.util.Collections;
import java.util.Locale;
import java.util.LinkedHashMap;
import java.util.Map;

/** The word card: dictionary entries (as Yomitan shows them), pronunciation, and Known / Save / Make card. */
public final class WordSheet {
    public interface Changed { void changed(); }

    private WordSheet() { }

    /** A rounded box in the popup (like the boxes of the PC popup). */
    private static LinearLayout boxed(Activity a) {
        LinearLayout l = Ui.col(a);
        l.setBackground(Ui.round(Ui.mix(Ui.BG, Ui.TEXT, 0.05f), Ui.dp(a, 14)));
        int q = Ui.dp(a, 12);
        l.setPadding(q, Ui.dp(a, 10), q, Ui.dp(a, 10));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Ui.dp(a, 8);
        l.setLayoutParams(lp);
        return l;
    }

    private static final String[][] STATES = {{"0", "New"}, {"1", "Seen"}, {"2", "Suggested"}, {"3", "Learning"}, {"4", "Known"}, {"x", "Ignored"}};

    /** A small quiet button of the popup's tool rows. */
    private static TextView tool(Activity a, String s, String label, android.view.View.OnClickListener l) {
        TextView t = Ui.text(a, s, 13, Ui.TEXT);
        t.setTypeface(Ui.medium());
        t.setGravity(Gravity.CENTER);
        Ui.oneLine(t);
        t.setMinHeight(Ui.dp(a, 36));
        t.setPadding(Ui.dp(a, 12), 0, Ui.dp(a, 12), 0);
        t.setBackground(Ui.press(Ui.mix(Ui.BG, Ui.TEXT, 0.11f), 0, Ui.dp(a, 10)));
        t.setContentDescription(label);
        t.setOnClickListener(l);
        return t;
    }

    private static TextView jump(Activity a, String s, String label, Runnable tap) {
        TextView t = chip(a, s);
        t.setTextColor(Ui.onTonal());
        t.setBackground(Ui.press(Ui.tonal(), 0, Ui.dp(a, 10)));
        t.setContentDescription(label);
        t.setOnClickListener(v -> tap.run());
        return t;
    }

    private static TextView chip(Activity a, String s) {
        TextView t = Ui.text(a, s, 12, Ui.TEXT);
        t.setBackground(Ui.round(Ui.mix(Ui.BG, Ui.TEXT, 0.11f), Ui.dp(a, 10)));
        t.setPadding(Ui.dp(a, 10), Ui.dp(a, 4), Ui.dp(a, 10), Ui.dp(a, 4));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.rightMargin = Ui.dp(a, 6);
        t.setLayoutParams(lp);
        return t;
    }

    /** What the web page's tick boxes report: the numbers of the entries to put on the card. */
    private static final class Picks {
        volatile java.util.Set<Integer> set = new java.util.TreeSet<>();
        /** The single meanings ticked (as on the PC): [{e: entry, l: language of the definitions, t: text}]. */
        volatile java.util.List<Object> defs = new java.util.ArrayList<>();
        @android.webkit.JavascriptInterface public void picks(String csv) {
            java.util.Set<Integer> n = new java.util.TreeSet<>();
            for (String x : csv.split(",")) try { n.add(Integer.parseInt(x.trim())); } catch (NumberFormatException ignored) { }
            set = n;
        }
        /** The page is there with these meanings: {definition language: [text]}. */
        volatile java.util.function.BiConsumer<String, String> ready = (w, j) -> { };
        /** A finger rested on a word of the meanings, which are written in the language L. */
        volatile java.util.function.BiConsumer<String, String> look = (w, l) -> { };
        @android.webkit.JavascriptInterface public void look(String word, String l) { look.accept(word, l); }
        @android.webkit.JavascriptInterface public void senses(String word, String json) { ready.accept(word, json); }
        @android.webkit.JavascriptInterface public void defs(String json) {
            try { defs = Json.arr(Json.parse(json)); } catch (RuntimeException ignored) { }
        }
    }

    /** The language the definitions of a dictionary are written in, from its name ("wty-it-en", "kaikki it-de"): the PC files the
     *  ticked meanings under it (the short definition field of that language). Same language as the words if the name says nothing. */
    static String glossLang(String dict, String lang) {
        String[] t = (dict == null ? "" : dict).split("[^A-Za-z]+");
        for (int i = 0; i + 1 < t.length; i++)
            if (t[i].equalsIgnoreCase(lang) && t[i + 1].length() >= 2 && t[i + 1].length() <= 3) return t[i + 1].toLowerCase(java.util.Locale.ROOT);
        return lang;
    }

    public static void show(Activity a, String lang, String word0, Cards.Request base, Changed onChange) { show(a, lang, word0, base, onChange, null); }

    private static final int BESIDE = 420;

    // ---------------------------------------------------------------- small first (28 Dec 2026)
    /** Off: the card opens small, with the word, its main meaning and the buttons. */
    static final String WHOLE = "pop_whole";

    /** On: the AI on the PC says by itself what the word means in the sentence / ticks the meanings that fit it on the whole card / the examples stand open. */
    static final String HERE = "pop_here", TICK = "pop_tick", EXAMPLES = "pop_ex";

    static boolean on(String key) { return App.get().prefs().getBoolean(key, key.equals(HERE) || key.equals(TICK)); }

    /** How the word card opens and what it does by itself: in the options of the Reader and the Player, and behind "More" on the card. */
    static void popRows(LinearLayout g) {
        android.content.SharedPreferences sp = App.get().prefs();
        Menu.segRow(g, "A tapped word opens", new String[]{"A small card", "The whole card"}, on(WHOLE) ? 1 : 0, k -> sp.edit().putBoolean(WHOLE, k == 1).apply());
        Ui.switchRow(g, "Say what the word means here", "The AI on the PC reads the sentence: one question for each word you tap.", on(HERE), (b, on) -> sp.edit().putBoolean(HERE, on).apply());
        Ui.switchRow(g, "Tick the meanings that fit", "The AI on the PC does it. You can change them on the whole card.", on(TICK), (b, on) -> sp.edit().putBoolean(TICK, on).apply());
        Ui.switchRow(g, "Show the examples", "Off: ❝ beside a meaning opens its example.", on(EXAMPLES), (b, on) -> sp.edit().putBoolean(EXAMPLES, on).apply());
    }

    /** A word that was looked up before the one on the card. */
    private static final class Step {
        final String word; final Cards.Request base; final Changed onChange; final Runnable closed;
        Step(String w, Cards.Request b, Changed o, Runnable c) { word = w; base = b; onChange = o; closed = c; }
    }

    /** The open card: a word tapped on the page under it takes its place. */
    private static final class Live {
        final Activity a; final Dialog d; final java.util.ArrayDeque<Step> trail;
        boolean page;                                                    // the page with the words lies right under it
        boolean given;                                                   // another card has taken its place: the page is not told that it closed
        java.util.function.Supplier<Step> now;
        java.util.function.BooleanSupplier small;
        Live(Activity a, Dialog d, java.util.ArrayDeque<Step> trail) { this.a = a; this.d = d; this.trail = trail; }
    }
    private static Live live, from;                                      // FROM: the card that is being replaced now

    /** Lets GO open a card in the place of L (BACK: the way back, which is not remembered as a step). */
    private static void instead(Live l, boolean back, Runnable go) {
        if (!back) l.trail.push(l.now.get());
        from = l;
        try { go.run(); } finally { from = null; }
        if (live != l) return;
        if (!back) l.trail.pop();
        l.d.dismiss();                                                   // no card came (a name of the series): this one is done
    }

    /** The first meaning of R in words, or "". */
    static String gist(Dictionaries.Result r, String lang) {
        for (int pass = 0; pass < 2; pass++) for (Dictionaries.Hit h : r.hits) {
            if (pass == 0 && !DefLangs.on(lang, glossLang(h.dict, lang))) continue;
            java.util.LinkedHashSet<String> gs = new java.util.LinkedHashSet<>();
            for (String g : h.glosses) if (!g.trim().isEmpty() && gs.size() < 3) gs.add(g.trim().replaceAll("\\s+", " "));
            if (!gs.isEmpty()) return String.join(" · ", gs);
        }
        return "";
    }

    /** The meanings of the first dictionary R has in a language that is switched on, for the AI to choose from. */
    static java.util.List<Object> senses(Dictionaries.Result r, String lang) {
        java.util.LinkedHashSet<Object> out = new java.util.LinkedHashSet<>();
        String first = null;
        for (Dictionaries.Hit h : r.hits) {
            if (!DefLangs.on(lang, glossLang(h.dict, lang)) || first != null && !first.equals(h.dict)) continue;
            first = h.dict;
            for (String g : h.glosses) if (!g.trim().isEmpty() && out.size() < 14) out.add(g.trim());
        }
        return new java.util.ArrayList<>(out);
    }

    /** The same from the PC's entry (HTML): its first list item. */
    static String gist(String html) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(?is)<li[^>]*>(.*?)(?=</li>|<ul|<ol|<details)").matcher(html);
        while (m.find()) {
            String t = android.text.Html.fromHtml(m.group(1), android.text.Html.FROM_HTML_MODE_COMPACT).toString().replaceAll("\\s+", " ").trim();
            if (!t.isEmpty()) return t.length() > 200 ? t.substring(0, 200) + "…" : t;
        }
        return "";
    }

    /** CLOSED runs when the sheet goes away (the player keeps the video paused until then). */
    public static void show(Activity a, String lang, String word0, Cards.Request base, Changed onChange, Runnable closed) {
        App app = App.get();
        final Live old = from;
        final java.util.ArrayDeque<Step> trail = old == null ? new java.util.ArrayDeque<>() : old.trail;
        final Live[] me = {null};
        final Runnable[] goBack = {null};
        Dialog d = new Dialog(a, android.R.style.Theme_DeviceDefault_Dialog_NoActionBar) {
            private float x0, y0;
            @Override public boolean onTouchEvent(android.view.MotionEvent e) {                // a finger beside the card: another word, or away with the card
                android.view.View v = getWindow().getDecorView();
                if (e.getActionMasked() == android.view.MotionEvent.ACTION_DOWN) { x0 = e.getRawX(); y0 = e.getRawY(); return true; }
                if (e.getActionMasked() != android.view.MotionEvent.ACTION_UP) return true;
                if (e.getX() >= 0 && e.getY() >= 0 && e.getX() < v.getWidth() && e.getY() < v.getHeight()) return true;
                float x = e.getRawX(), y = e.getRawY();
                Runnable w = me[0] != null && me[0].page && Math.hypot(x - x0, y - y0) < Ui.dp(a, 12) ? UnderCard.word(a, x, y) : null;
                if (w == null) { cancel(); return true; }
                ((UnderCard.Page) a).tappedAt(y);
                instead(me[0], false, w);
                return true;
            }
            @Override public void onBackPressed() { if (!trail.isEmpty()) goBack[0].run(); else super.onBackPressed(); }
        };
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        Rise box = new Rise(a);
        float rr = Ui.dp(a, 24);
        android.graphics.drawable.GradientDrawable sheetBg = new android.graphics.drawable.GradientDrawable();
        sheetBg.setColor(Ui.mix(Ui.BG, Ui.TEXT, 0.035f));
        sheetBg.setCornerRadii(new float[]{rr, rr, rr, rr, 0, 0, 0, 0});          // rounded at the top only: it rises from the bottom edge
        box.setBackground(sheetBg);
        int p = Ui.dp(a, 16);
        box.setPadding(p, 0, p, Ui.dp(a, 12));
        box.setFocusableInTouchMode(true);                                             // the word is not being typed until it is tapped
        android.view.View grab = new android.view.View(a);                              // the little handle at the top of a bottom sheet
        grab.setBackground(Ui.round(Ui.mix(Ui.BG, Ui.TEXT, 0.22f), Ui.dp(a, 3)));
        android.widget.FrameLayout handle = new android.widget.FrameLayout(a);              // a finger-sized strip: drag it up or down, tap it for the whole height
        handle.addView(grab, new android.widget.FrameLayout.LayoutParams(Ui.dp(a, 40), Ui.dp(a, 5), Gravity.CENTER));
        handle.setContentDescription("Drag up for more, down to close");
        box.addView(handle, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(a, 26)));
        final String[] word = {word0};
        final Dictionaries.Result[] res = {null};
        final Picks picks = new Picks();
        // ---- the word (can be changed), spoken, and what is known about it
        LinearLayout top = Ui.row(a);
        TextView back = Kit.textButton(a, "‹", "Back to the word before", false, v -> goBack[0].run());
        LinearLayout.LayoutParams bkl = new LinearLayout.LayoutParams(Ui.dp(a, 40), Ui.dp(a, 40));
        bkl.rightMargin = Ui.dp(a, 6);
        back.setPadding(0, 0, 0, 0);
        top.addView(back, bkl);
        final Runnable drawBack = () -> back.setVisibility(trail.isEmpty() ? android.view.View.GONE : android.view.View.VISIBLE);
        drawBack.run();
        android.widget.EditText wIn = Ui.input(a, word0, "word");
        wIn.setSingleLine(true);
        wIn.setTextSize(26);
        wIn.setTypeface(Ui.bold());
        wIn.setBackground(Ui.press(0x00000000, 0, Ui.dp(a, 10)));
        wIn.setPadding(Ui.dp(a, 4), Ui.dp(a, 2), Ui.dp(a, 4), Ui.dp(a, 2));
        wIn.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
        top.addView(Ui.weight(wIn, 1));
        Button say = Ui.button(a, "🔊", v -> Speak.say(a, lang, wIn.getText().toString().trim()));
        say.setMinWidth(0);
        say.setContentDescription("Hear the word");
        top.addView(say, new LinearLayout.LayoutParams(Ui.dp(a, 48), Ui.dp(a, 48)));
        Button close = Ui.flat(a, "✕", v -> d.dismiss());
        close.setMinWidth(0);
        LinearLayout.LayoutParams clp0 = new LinearLayout.LayoutParams(Ui.dp(a, 48), Ui.dp(a, 48));
        clp0.leftMargin = Ui.dp(a, 4);
        close.setLayoutParams(clp0);
        close.setContentDescription("Close");
        top.addView(close);
        box.addView(top);
        Flow meta = new Flow(a, 6);                                                    // small: one row; whole: as many as it takes, nothing to push aside
        meta.setPadding(0, Ui.dp(a, 6), 0, 0);
        box.addView(meta);
        final Flow phrase = new Flow(a, 6);                                            // the word before / after taken in: "‹ + zur", "stellen + ›" (2 Jan 2027)
        phrase.setPadding(0, Ui.dp(a, 6), 0, 0);
        phrase.setVisibility(android.view.View.GONE);
        box.addView(phrase);
        final int[] spot = {base == null ? -1 : base.at};                               // where the word stands, counted from the start of its own line
        final LinearLayout hintBox = Ui.col(a);
        box.addView(hintBox);
        // ---- small: the main meaning, and the line to be heard again
        LinearLayout gistRow = box.brief(Ui.row(a));
        gistRow.setGravity(Gravity.CENTER_VERTICAL);
        gistRow.setPadding(Ui.dp(a, 4), Ui.dp(a, 10), 0, Ui.dp(a, 4));
        TextView gist = Ui.text(a, "…", 17, Ui.TEXT);
        gist.setMaxLines(3);
        gist.setEllipsize(android.text.TextUtils.TruncateAt.END);
        gistRow.addView(gist, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        box.addView(gistRow);
        // what it means in this sentence, in a few words, by itself (setting); a tap asks for the longer explanation
        final TextView fit = Ui.text(a, "", 16, Ui.ACCENT);
        fit.setTypeface(Ui.medium());
        fit.setMaxLines(2);
        fit.setEllipsize(android.text.TextUtils.TruncateAt.END);
        fit.setPadding(Ui.dp(a, 4), Ui.dp(a, 6), Ui.dp(a, 4), Ui.dp(a, 2));
        fit.setVisibility(android.view.View.GONE);
        box.addView(fit);
        final LineSound sound = new LineSound();
        final Runnable[] explain = {() -> { }};
        final String[] fitSense = {null};                                                // the dictionary's meaning the AI chose for the ✨ line
        final double[] trim = {0, 0};                                                    // seconds the card's sound starts / ends later than its lines
        final Runnable[] hearLine = {null};
        // ---- the sentence (tap to change) with the lines before / after
        final String[] edited = {null};
        final int[] cb = {0}, ca = {0};
        final String[] photo = {base == null ? "" : base.photo};                         // a picture of your own for it
        final double[] frame = {base == null ? -1 : base.frameAt};                       // the picture of the card: the one chosen, else the middle of the line
        LinearLayout senBox = boxed(a);
        TextView senT = Ui.text(a, "", 15, Ui.TEXT);
        senT.setPadding(0, 0, 0, Ui.dp(a, 2));
        senT.setMaxLines(4);                                 // a long sentence scrolls in its box: the meanings need the room
        android.widget.EditText senE = Ui.input(a, "", "sentence for the card");
        senE.setSingleLine(false);                           // the whole sentence, wrapped over several lines, not one long line to scroll through
        senE.setHorizontallyScrolling(false);
        senE.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE | android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        senE.setMinLines(3);
        senE.setMaxLines(8);
        senE.setGravity(Gravity.TOP | Gravity.START);
        senE.setTextSize(16);
        senE.setLineSpacing(0, 1.15f);
        senE.setVisibility(android.view.View.GONE);
        // the sentence itself is the first thing to use: tap another word in it to look that one up. Changing it is behind one button.
        final boolean[] tools = {false};
        LinearLayout senRow = Ui.row(a);
        senRow.setGravity(Gravity.TOP);
        senRow.setBaselineAligned(false);
        senRow.addView(senT, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView senEdit = Kit.textButton(a, "✎", "Change the sentence or the word", false, null);
        senRow.addView(senEdit, new LinearLayout.LayoutParams(Ui.dp(a, 40), Ui.dp(a, 36)));
        senBox.addView(senRow);
        final TextView senEn = Ui.text(a, "", 13, Ui.DIM);          // its English (the Reader, when it is known): it goes on the card too
        senEn.setMaxLines(4);
        senEn.setPadding(0, Ui.dp(a, 3), Ui.dp(a, 8), 0);
        senEn.setVisibility(android.view.View.GONE);
        senBox.addView(senEn);
        senBox.addView(senE);
        final Flow ctxRow = new Flow(a, 8);
        ctxRow.setPadding(0, Ui.dp(a, 8), 0, 0);
        senBox.addView(ctxRow);
        final LinearLayout senGram = Ui.col(a);                    // the grammar points of the line (from the PC's list, found here)
        senBox.addView(senGram);
        senBox.setPadding(Ui.dp(a, 12), Ui.dp(a, 8), Ui.dp(a, 4), Ui.dp(a, 10));
        final boolean hasSentence = base != null && !base.sentence.isEmpty();
        if (hasSentence) box.addView(box.whole(senBox));
        Runnable[] lookup = {null};
        Runnable[] drawSen = {null};
        java.util.function.Supplier<String> sentence = () -> {
            if (edited[0] != null) return edited[0];
            StringBuilder sb = new StringBuilder();
            for (int k = Math.min(cb[0], base.before.size()) - 1; k >= 0; k--) sb.append(base.before.get(k).text).append(' ');
            sb.append(base.sentence);
            for (int k = 0; k < Math.min(ca[0], base.after.size()); k++) sb.append(' ').append(base.after.get(k).text);
            return sb.toString();
        };
        java.util.function.IntSupplier lead = () -> {                                    // the letters of the lines before, which stand in front of it
            int n = 0;
            if (edited[0] == null) for (int k = 0; k < Math.min(cb[0], base.before.size()); k++) n += base.before.get(k).text.length() + 1;
            return n;
        };
        java.util.function.Consumer<int[]> take = at -> {                               // these letters of the sentence are the word now
            String t = sentence.get();
            if (com.batchmine.pocket.core.Subs.words(wIn.getText().toString()).size() < 2) trail.push(me[0].now.get());        // ‹ goes back to the one word
            spot[0] = at[0] - lead.getAsInt();
            wIn.setText(com.batchmine.pocket.core.Phrase.said(t, at));
            lookup[0].run();
        };
        if (hasSentence && com.batchmine.pocket.core.Phrase.find(base.sentence, word0, spot[0]) == null) {             // a phrase over the end of the sentence
            while (ca[0] < Math.min(3, base.after.size()) && com.batchmine.pocket.core.Phrase.find(sentence.get(), word0, spot[0]) == null) ca[0]++;
            if (com.batchmine.pocket.core.Phrase.find(sentence.get(), word0, spot[0]) == null) ca[0] = 0;
        }
        drawSen[0] = () -> {
            if (!hasSentence) return;
            String t = sentence.get();
            int[] here = com.batchmine.pocket.core.Phrase.find(t, wIn.getText().toString(), spot[0] < 0 ? -1 : spot[0] + lead.getAsInt());
            phrase.removeAllViews();
            phrase.setVisibility(here == null ? android.view.View.GONE : android.view.View.VISIBLE);
            for (int dir = -1; here != null && dir < 2; dir += 2) {
                int[] n = com.batchmine.pocket.core.Phrase.step(t, here, dir);
                boolean line = false;
                int shift = 0;
                String tx = t;
                if (n == null && edited[0] == null) {                                     // into the next line, while the sentence goes on
                    if (dir > 0 && ca[0] < base.after.size() && !com.batchmine.pocket.core.Phrase.ends(t)) { tx = t + " " + base.after.get(ca[0]).text; line = true; }
                    else if (dir < 0 && cb[0] < base.before.size() && !com.batchmine.pocket.core.Phrase.ends(base.before.get(cb[0]).text)) { tx = base.before.get(cb[0]).text + " " + t; shift = tx.length() - t.length(); line = true; }
                    if (line) n = com.batchmine.pocket.core.Phrase.step(tx, new int[]{here[0] + shift, here[1] + shift}, dir);
                }
                if (n == null) continue;
                final int[] to = n;
                final boolean more = line, before = dir < 0;
                int[] one = before ? new int[]{n[0], here[0] + shift} : new int[]{here[1] + shift, n[1]};
                String w = com.batchmine.pocket.core.Phrase.said(tx, one).replaceAll("^[^\\p{L}\\p{N}]+|[^\\p{L}\\p{M}\\p{N}]+$", "");
                phrase.addView(tool(a, before ? "‹ + " + w : w + " + ›", "Take “" + w + "” in, too", v -> {
                    if (more) { if (before) cb[0]++; else ca[0]++; }
                    take.accept(to);
                }));
            }
            String en = base.showEnglish ? english(base, edited[0] == null ? cb[0] : 0, edited[0] == null ? ca[0] : 0) : "";
            senEn.setText(en);
            senEn.setVisibility(en.isEmpty() ? android.view.View.GONE : android.view.View.VISIBLE);
            android.text.SpannableString sp = new android.text.SpannableString(t);
            String now = wIn.getText().toString().trim();
            int k = here == null ? -1 : here[0];
            java.util.regex.Matcher wm = java.util.regex.Pattern.compile("[\\p{L}\\p{M}\\p{N}]+(?:['’-][\\p{L}\\p{M}\\p{N}]+)*['’]?").matcher(t);
            boolean spaced = !lang.equals("ja") && !lang.equals("zh");
            while (spaced && wm.find()) {
                final String one = wm.group();
                final int from = wm.start();
                sp.setSpan(new android.text.style.ClickableSpan() {
                    @Override public void onClick(android.view.View v) { if (one.equalsIgnoreCase(word[0])) return; trail.push(me[0].now.get()); spot[0] = from - lead.getAsInt(); wIn.setText(one); lookup[0].run(); }
                    @Override public void updateDrawState(android.text.TextPaint tp) { }        // no link look
                }, wm.start(), wm.end(), 0);
            }
            if (k >= 0 && !now.isEmpty()) {
                sp.setSpan(new android.text.style.BackgroundColorSpan((Ui.ACCENT & 0xFFFFFF) | 0x50000000), k, k + now.length(), 0);
                sp.setSpan(new android.text.style.StyleSpan(Typeface.BOLD), k, k + now.length(), 0);
            }
            senT.setText(sp);
            senT.setMovementMethod(android.text.method.LinkMovementMethod.getInstance());
            Slide.on(senT, null, null, (s0, e0) -> take.accept(new int[]{s0, e0}));
            senT.setHighlightColor(0);
            senGram.removeAllViews();
            android.view.View gv = edited[0] == null ? Grammar.chips(a, lang, t) : null;
            if (gv != null) senGram.addView(gv);
            ctxRow.removeAllViews();
            ctxRow.setVisibility(tools[0] ? android.view.View.VISIBLE : android.view.View.GONE);
            if (!tools[0]) return;
            if (edited[0] != null) {
                ctxRow.addView(tool(a, "↺ As it was", "The sentence as it was", v -> { edited[0] = null; senE.setVisibility(android.view.View.GONE); senRow.setVisibility(android.view.View.VISIBLE); drawSen[0].run(); }));
                return;
            }
            ctxRow.addView(tool(a, "Edit the text", "Edit the text", v -> {
                senE.setText(sentence.get());
                edited[0] = sentence.get();
                senRow.setVisibility(android.view.View.GONE);
                senE.setVisibility(android.view.View.VISIBLE);
                senE.requestFocus();
                drawSen[0].run();
            }));
            if (cb[0] < base.before.size()) ctxRow.addView(tool(a, "+ Line before", "Add the line before", v -> { cb[0]++; drawSen[0].run(); }));
            if (ca[0] < base.after.size()) ctxRow.addView(tool(a, "+ Line after", "Add the line after", v -> { ca[0]++; drawSen[0].run(); }));
            if (cb[0] + ca[0] > 0) ctxRow.addView(tool(a, "Only this line", "Only this line", v -> { cb[0] = ca[0] = 0; drawSen[0].run(); }));
            if (base.kind.equals("video") && base.end > base.start) {                       // the sound of the card, cut a little earlier or later; each step is heard
                for (int q = 0; q < 2; q++) {
                    final int at = q;
                    LinearLayout tr = Ui.row(a);
                    TextView lb = Ui.text(a, (q == 0 ? "Sound starts " : "Sound ends ") + (trim[q] == 0 ? "" : String.format(Locale.ROOT, "%+.1f s ", trim[q])), 13, Ui.DIM);
                    lb.setPadding(0, 0, Ui.dp(a, 6), 0);
                    tr.addView(lb);
                    for (int g = -1; g < 2; g += 2) {
                        final double by = g * 0.2;
                        TextView bt = tool(a, g < 0 ? "−" : "＋", (q == 0 ? "The sound starts " : "The sound ends ") + (g < 0 ? "earlier" : "later"), v -> {
                            trim[at] = Math.max(-3, Math.min(3, Math.round((trim[at] + by) * 10) / 10.0));
                            drawSen[0].run();
                            hearLine[0].run();
                        });
                        bt.setPadding(0, 0, 0, 0);
                        LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(Ui.dp(a, 40), Ui.dp(a, 36));
                        bl.rightMargin = Ui.dp(a, 4);
                        tr.addView(bt, bl);
                    }
                    ctxRow.addView(tr);
                }
            }
            // the word was cut wrongly: take a letter more or less at either end (the PC's "pick the word yourself")
            if (k >= 0 && !now.isEmpty()) {
                final int at = k, len = now.length();
                LinearLayout cutRow = Ui.row(a);
                TextView lb = Ui.text(a, "Word", 13, Ui.DIM);
                lb.setPadding(0, 0, Ui.dp(a, 8), 0);
                cutRow.addView(lb);
                String[] lab = {"＋", "−", "−", "＋"}, says = {"Take one more character before", "Drop the first character", "Drop the last character", "Take one more character after"};
                int[][] d2 = {{-1, 0}, {1, 0}, {0, -1}, {0, 1}};
                for (int q = 0; q < 4; q++) {
                    final int[] dd = d2[q];
                    if (q == 2) {
                        TextView mid = Ui.text(a, now, 15, Ui.TEXT);
                        mid.setTypeface(Ui.bold());
                        mid.setPadding(Ui.dp(a, 8), 0, Ui.dp(a, 8), 0);
                        cutRow.addView(mid);
                    }
                    TextView bq = tool(a, lab[q], says[q], v -> {
                        int ns = at + dd[0], ne = at + len + dd[1];
                        if (ns < 0 || ne > t.length() || ne - ns < 1) return;
                        wIn.setText(t.substring(ns, ne));
                        lookup[0].run();
                    });
                    LinearLayout.LayoutParams ql = new LinearLayout.LayoutParams(Ui.dp(a, 40), Ui.dp(a, 36));
                    ql.rightMargin = Ui.dp(a, 4);
                    bq.setPadding(0, 0, 0, 0);
                    cutRow.addView(bq, ql);
                }
                ctxRow.addView(cutRow);
            }
        };
        senEdit.setOnClickListener(v -> { tools[0] = !tools[0]; drawSen[0].run(); });
        senE.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int x, int y, int z) { }
            @Override public void onTextChanged(CharSequence s, int x, int y, int z) { edited[0] = s.toString(); }
            @Override public void afterTextChanged(android.text.Editable e) { }
        });
        // the line as it is said in the video or the audiobook; a text without a sound is read by the phone's voice
        if (hasSentence) {
            final boolean said = base.kind.equals("video") && !base.video.isEmpty() && base.end > base.start;
            hearLine[0] = () -> {
                if (!said) { Speak.say(a, lang, sentence.get()); return; }
                double s0 = base.start, s1 = base.end;
                for (int k = 0; k < Math.min(cb[0], base.before.size()); k++) if (base.before.get(k).end > 0) s0 = Math.min(s0, base.before.get(k).start);
                for (int k = 0; k < Math.min(ca[0], base.after.size()); k++) s1 = Math.max(s1, base.after.get(k).end);
                s0 = Math.max(0, s0 + trim[0]); s1 = Math.max(s0 + 0.3, s1 + trim[1]);
                if (a instanceof Player && ((Player) a).plays(base)) ((Player) a).hear(s0, s1); else sound.play(a, base.video, s0, s1);
            };
            LinearLayout.LayoutParams hl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, Ui.dp(a, 40));
            hl.leftMargin = Ui.dp(a, 10);
            gistRow.addView(tool(a, said ? "▶ Line" : "▶ Sentence", said ? "Hear the line again" : "Hear the sentence", v -> hearLine[0].run()), hl);
            TextView hear2 = tool(a, "▶", said ? "Hear the line again" : "Hear the sentence", v -> hearLine[0].run());
            hear2.setPadding(0, 0, 0, 0);
            senRow.addView(hear2, 1, new LinearLayout.LayoutParams(Ui.dp(a, 40), Ui.dp(a, 36)));
        }
        // ---- what the word means in this sentence, asked from the AI on the PC; ticked, it goes on the card
        final LinearLayout hereBox = Ui.col(a);
        box.addView(box.whole(hereBox));
        final String[] hereText = {null};
        final boolean[] hereOn = {false};
        final int[] hereAsk = {0};
        fit.setOnClickListener(v -> { if (box.small()) box.open(box.sizedBig); if (hereText[0] == null) explain[0].run(); });
        // ---- one tab per language the definitions are written in (shown when there are two or more)
        final LinearLayout langTabs = Ui.col(a);
        langTabs.setPadding(0, Ui.dp(a, 8), 0, 0);
        box.addView(box.whole(langTabs));
        // ---- the dictionary entries, each with a tick box
        WebView web = null;
        TextView plain = null;
        LinearLayout defBox = boxed(a);
        defBox.setPadding(Ui.dp(a, 4), Ui.dp(a, 4), Ui.dp(a, 4), Ui.dp(a, 4));
        defBox.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        ((LinearLayout.LayoutParams) defBox.getLayoutParams()).topMargin = Ui.dp(a, 8);
        try {
            web = new WebView(a);
            web.setBackgroundColor(Ui.CARD);
            web.getSettings().setJavaScriptEnabled(true);            // only for the tick boxes of our own page; nothing is loaded from the web
            web.getSettings().setAllowFileAccess(false);
            web.getSettings().setBlockNetworkLoads(true);
            web.addJavascriptInterface(picks, "Android");
            defBox.addView(web, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        } catch (RuntimeException e) {                     // no WebView on this phone right now (being updated, switched off)
            web = null;
            plain = Ui.text(a, "", 15, Ui.TEXT);
            android.widget.ScrollView sv = new android.widget.ScrollView(a);
            sv.addView(plain);
            defBox.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        }
        box.addView(box.whole(defBox));
        final WebView webF = web;
        final TextView plainF = plain;
        final Runnable[] relook = {() -> { }};
        final Runnable[] pcEntry = {() -> { }};
        final boolean pcOn = app.pc() != null, aiOn = AiLink.can();
        final Runnable meaningHere = () -> {
            String w = wIn.getText().toString().trim();
            int my = ++hereAsk[0];
            hereText[0] = null; hereOn[0] = false;
            hereBox.removeAllViews();
            LinearLayout in = boxed(a);
            TextView h0 = Ui.text(a, "“" + w + "” here", 13, Ui.DIM);
            in.addView(h0);
            TextView t = Ui.text(a, "Asking the AI…", 15, Ui.TEXT);
            t.setPadding(0, Ui.dp(a, 2), 0, 0);
            t.setMaxLines(7);
            t.setMovementMethod(new android.text.method.ScrollingMovementMethod());
            in.addView(t);
            hereBox.addView(in);
            PopInfo.here(a, lang, w, sentence.get(), (text, why, who) -> {
                if (my != hereAsk[0] || !d.isShowing()) return;
                t.setText(text == null ? why : text);
                if (text == null) return;
                if (!who.isEmpty()) h0.setText("“" + w + "” here · " + who);
                hereText[0] = text;
                android.widget.CheckBox put = new android.widget.CheckBox(a);
                put.setText("Put it on the card");
                put.setTextColor(Ui.TEXT);
                put.setTextSize(14);
                put.setMinHeight(Ui.dp(a, 44));
                put.setButtonTintList(android.content.res.ColorStateList.valueOf(Ui.ACCENT));
                put.setOnCheckedChangeListener((b, on) -> hereOn[0] = on);
                in.addView(put);
            });
        };
        explain[0] = meaningHere;
        // the meanings that fit the sentence are ticked by themselves (setting), once the whole card is open
        final String[] offered = {null, null}, asked = {null};                           // the word of the page and its meanings; what was asked for last
        final Runnable tickNow = () -> {
            if (box.small() || !pcOn || !hasSentence || webF == null || !on(TICK) || offered[0] == null || res[0] == null || !offered[0].equals(res[0].word) || offered[1].equals(asked[0])) return;
            final String my = asked[0] = offered[1];
            PopInfo.fitting(a, lang, res[0].found() ? res[0].lemma() : word[0], sentence.get(), my, got -> { if (my.equals(asked[0]) && d.isShowing()) webF.evaluateJavascript("tickBy(" + got + ")", null); });
        };
        // the one the ✨ line chose: ticked at once, so a card made from the small one has it too; with ticking off it is only marked
        final Runnable fitNow = () -> {
            if (fitSense[0] == null || webF == null || offered[0] == null || res[0] == null || !offered[0].equals(res[0].word) || offered[1].equals(asked[0])) return;
            webF.evaluateJavascript("fits(" + Json.write(fitSense[0]) + "," + on(TICK) + ")", null);
        };
        picks.ready = (pw, js) -> app.post(() -> { offered[0] = pw; offered[1] = js; fitNow.run(); tickNow.run(); });
        picks.look = (lw, ll) -> app.post(() -> {
            if (!d.isShowing() || lw.trim().isEmpty() || lw.equalsIgnoreCase(word[0])) return;
            if (ll.isEmpty() || ll.equals(lang)) { trail.push(me[0].now.get()); wIn.setText(lw); lookup[0].run(); }
            else if (pcOn || app.dicts.hasTerms(ll)) show(a, ll, lw, null, null);
            else Ui.toast(a, "No dictionary for " + ll.toUpperCase(Locale.ROOT) + " on the phone");
        });
        box.opened = tickNow;
        box.turned = small -> meta.rows(small ? 1 : 9);
        final Runnable translate = () -> PopInfo.ai(a, "Translation", "/api/ai/translate", lang, wIn.getText().toString().trim(), sentence.get());
        final boolean canTranslate = hasSentence && (aiOn || Rough.can(lang));
        final boolean fromPc = base != null && base.kind.equals("video") && base.video.startsWith("http");      // a streamed video's card is always the PC's: it has the picture and sound
        final Runnable more = () -> {
            String w = wIn.getText().toString().trim();
            if (w.isEmpty()) return;
            boolean found = res[0] != null && res[0].found();
            String lem = found ? res[0].lemma() : w;
            Menu m = new Menu(a, "More about the word");
            m.head("The word");
            m.item(R.drawable.ic_nav_film, "In your videos", "Hear it in your own videos", null, () -> Clips.open(a, lang, w, found ? java.util.Collections.singletonList(lem) : java.util.Collections.emptyList()));
            if (aiOn || !Hints.of(lang, lem).isEmpty()) m.item(R.drawable.ic_q_bulb, "Memory hint", "Something to remember it by", null, () -> Hints.show(a, lang, lem, hasSentence ? sentence.get() : "", () -> { if (d.isShowing()) relook[0].run(); }));
            if (Conj.offered(lang, lem)) m.item(R.drawable.ic_q_list, "Conjugation", "All its forms", null, () -> Conj.show(a, lang, lem));       // 5  the PC's conjugation table
            if (res[0] != null) m.item(R.drawable.ic_mn_edit, "Base form", "Which word this is a form of", null, () -> PcDicts.choose(a, lang, w, hasSentence ? sentence.get() : "", res[0], () -> { if (d.isShowing()) relook[0].run(); }));
            if (pcOn && found) m.item(R.drawable.ic_nav_book, "PC's dictionaries", "Their entry above the phone's own", null, () -> { if (box.small()) box.open(box.sizedBig); pcEntry[0].run(); });
            if (hasSentence && (canTranslate || aiOn)) {
                m.head("The sentence");
                if (canTranslate) m.item(R.drawable.ic_mn_globe, "Translate", "The whole sentence", null, translate);
                if (aiOn) {                                                                                  // the AI helpers
                    m.item(R.drawable.ic_nav_letters, "Grammar", "The AI explains the sentence", null, () -> Ai.study(a, "Grammar", "grammar", lang, w, sentence.get(), ""));
                    m.item(R.drawable.ic_q_quote, "Examples", "Other sentences with the word, from the AI", null, () -> Ai.study(a, "Examples", "examples", lang, w, sentence.get(), ""));
                    m.item(R.drawable.ic_q_text, "Simpler", "The AI says the sentence in easier words", null, () -> Ai.study(a, "Simpler", "simplify", lang, w, sentence.get(), ""));
                }
            }
            if (base != null && base.fix != null) {
                if (!hasSentence || !canTranslate && !aiOn) m.head("The sentence");
                m.item(R.drawable.ic_mn_edit, "Correct the text", "The word was read wrongly", null, () -> { d.dismiss(); base.fix.run(); });
            }
            if (base != null) {
                m.head("The card");
                m.item(R.drawable.ic_mn_picture, "Picture", "The picture on the card", frame[0] == base.frameAt && photo[0].isEmpty() ? null : "chosen", () -> {
                    double p0 = base.start, p1 = base.end;
                    for (int k = 0; k < Math.min(cb[0], base.before.size()); k++) p0 = Math.min(p0, base.before.get(k).start);
                    for (int k = 0; k < Math.min(ca[0], base.after.size()); k++) p1 = Math.max(p1, base.after.get(k).end);
                    Cards.Request pr = base.copy();
                    pr.photo = photo[0];
                    FramePick.show(a, pr, p0, p1, frame[0], t -> frame[0] = t, pf -> photo[0] = pf);
                });
                if (!fromPc && AnkiDroid.installed(a) && !Tray.on())
                    Menu.segRow(m.group(), "Where the card goes", new String[]{"To the PC", "To AnkiDroid"}, Cards.useAnki() ? 1 : 0, k -> app.prefs().edit().putString("card_mode", k == 1 ? "anki" : "pc").apply());
                else Ui.srow(m.group(), "Where the card goes", Tray.on() ? "To the tray" : !pcOn ? "Kept for the PC" : "To the PC", null, null);
                if (!Tray.on()) m.toggle(0, "See it before it is made", "You can correct it first", app.prefs().getBoolean(CardSheet.LOOK, false), on -> app.prefs().edit().putBoolean(CardSheet.LOOK, on).apply());
            }
            m.head("The popup");
            popRows(m.group());
            String[][] webs = com.batchmine.pocket.core.Sites.urls(lang, w).toArray(new String[0][]);
            if (webs.length > 0) {
                m.head("On the web");
                Flow f = new Flow(a, 8);
                for (String[] site : webs)
                    f.addView(tool(a, site[0] + " ↗", "Look it up on " + site[0], v -> { try { a.startActivity(new android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(site[1]))); } catch (RuntimeException e) { Ui.toast(a, "No browser to open it"); } }));
                m.view(f);
            }
            m.show();
        };
        // the two you reach for most; the others are behind "More"
        LinearLayout toolRow = Ui.row(a);
        toolRow.setPadding(0, Ui.dp(a, 8), 0, 0);
        android.widget.HorizontalScrollView toolScroll = new android.widget.HorizontalScrollView(a);
        toolScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout tools1 = Ui.row(a);
        toolScroll.addView(tools1);
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, Ui.dp(a, 40));
        tl.rightMargin = Ui.dp(a, 8);
        if (hasSentence && aiOn) tools1.addView(tool(a, "✨ Meaning here", "What the word means in this sentence", v -> meaningHere.run()), tl);
        else if (canTranslate) tools1.addView(tool(a, "Translate", "Translate the sentence", v -> translate.run()), tl);
        tools1.addView(tool(a, "▶ In your videos", "Hear the word in your own videos", v -> Clips.open(a, lang, wIn.getText().toString().trim(), res[0] != null && res[0].found() ? java.util.Collections.singletonList(res[0].lemma()) : java.util.Collections.emptyList())), tl);
        toolRow.addView(toolScroll, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        LinearLayout.LayoutParams ml = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, Ui.dp(a, 40));
        ml.leftMargin = Ui.dp(a, 8);
        toolRow.addView(tool(a, "More ▾", "More about the word", v -> more.run()), ml);
        box.addView(box.whole(toolRow));
        LinearLayout btns = Ui.row(a);
        btns.setPadding(0, Ui.dp(a, 8), 0, 0);
        WordStore ws = app.store(lang);
        Button known = Ui.button(a, "Known", null), save = Ui.button(a, "Save", null), card = Ui.primary(a, "Make card", null);
        for (Button b : new Button[]{card, save, known}) { b.setMinHeight(Ui.dp(a, 48)); b.setMinimumHeight(Ui.dp(a, 48)); b.setPadding(Ui.dp(a, 8), 0, Ui.dp(a, 8), 0); Ui.oneLine(b); }
        btns.addView(card, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.7f));
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        sl.leftMargin = Ui.dp(a, 8);
        btns.addView(save, sl);
        LinearLayout.LayoutParams kl = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        kl.leftMargin = Ui.dp(a, 8);
        btns.addView(known, kl);
        // there is a card for the word already: it is offered in the place of Save (which would only keep the word for making one)
        Button own = Ui.button(a, "Your card", null);
        own.setMinHeight(Ui.dp(a, 48)); own.setMinimumHeight(Ui.dp(a, 48)); own.setPadding(Ui.dp(a, 8), 0, Ui.dp(a, 8), 0); Ui.oneLine(own);
        own.setVisibility(android.view.View.GONE);
        LinearLayout.LayoutParams ol = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.2f);
        ol.leftMargin = Ui.dp(a, 8);
        btns.addView(own, 1, ol);
        final java.util.function.Consumer<Runnable> hasCard = open -> {
            own.setVisibility(open == null ? android.view.View.GONE : android.view.View.VISIBLE);
            save.setVisibility(open == null ? android.view.View.VISIBLE : android.view.View.GONE);
            card.setText(open == null ? "Make card" : Kit.bigText(a) ? "Another" : "Make another");
            ((LinearLayout.LayoutParams) card.getLayoutParams()).weight = open == null ? 1.7f : 1.4f;
            own.setOnClickListener(open == null ? null : v -> open.run());
        };
        // the word states of the PC's My colours (keys 1-4 / x there), behind the first chip under the word; synced both ways (8 Dec 2026)
        TextView stateChip = chip(a, "New ▾");
        Runnable drawLv = () -> {
            String key = res[0] == null ? word[0].toLowerCase() : res[0].lemma().toLowerCase();
            String cur = ws.level(key);
            if (cur.isEmpty()) cur = ws.level(word[0].toLowerCase());
            if (cur.isEmpty() && (ws.isKnown(key) || ws.isKnown(word[0].toLowerCase()))) cur = "4";
            String nm = "New";
            for (String[] x : STATES) if (x[0].equals(cur)) nm = x[1];
            stateChip.setText(nm + " ▾");
            stateChip.setTextColor(Ui.onTonal());
            stateChip.setBackground(Ui.press(Ui.tonal(), 0, Ui.dp(a, 10)));
        };
        stateChip.setContentDescription("The state of the word");
        stateChip.setOnClickListener(v -> {
            String[] names = new String[STATES.length];
            int cur = 0;
            for (int i = 0; i < names.length; i++) { names[i] = STATES[i][1]; if (stateChip.getText().toString().startsWith(names[i])) cur = i; }
            Ui.choose(a, "This word is", names, cur, i -> {
                String key = res[0] == null ? word[0].toLowerCase() : res[0].lemma().toLowerCase();
                ws.setLevel(new java.util.LinkedHashSet<>(java.util.Arrays.asList(word[0].toLowerCase(), key)), STATES[i][0]);
                Ui.toast(a, "“" + key + "”: " + names[i].toLowerCase());
                if (onChange != null) onChange.changed();
                d.dismiss();
            });
        });
        drawLv.run();
        meta.addView(stateChip);
        box.addView(btns);
        d.setContentView(box);
        Ui.edges(box);
        final boolean wide = a.getResources().getConfiguration().orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE;
        final int tall = (int) (a.getResources().getDisplayMetrics().heightPixels * (wide ? 0.95 : 0.92)), half = (int) (a.getResources().getDisplayMetrics().heightPixels * 0.72);
        final String keep = base != null && base.kind.equals("video") ? "pop_tall_video" : "pop_tall";      // the size you left it at; at first the whole height, over a video less
        box.sizedBig = wide || app.prefs().getBoolean(keep, !keep.endsWith("video"));
        box.sized = big -> { box.sizedBig = big; app.prefs().edit().putBoolean(keep, big).apply(); };
        box.close = d::dismiss;
        Window w = d.getWindow();
        Live l0 = me[0] = new Live(a, d, trail);
        l0.now = () -> new Step(word[0], base, onChange, closed);
        l0.small = box::small;
        l0.page = a instanceof UnderCard.Page && (old != null ? old.page : a.hasWindowFocus());        // not when it opens over another panel
        final boolean startSmall = old != null ? old.small.getAsBoolean() : !app.prefs().getBoolean(WHOLE, false);
        goBack[0] = () -> {
            Step s = trail.poll();
            if (s == null) return;
            if (s.base == base) { wIn.setText(s.word); lookup[0].run(); }
            else instead(l0, true, () -> show(a, lang, s.word, s.base, s.onChange, s.closed));
        };
        if (w != null) {
            w.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0));      // the dialog theme's own frame left a strip free on each side
            w.getDecorView().setPadding(0, 0, 0, 0);
            int sw = a.getResources().getDisplayMetrics().widthPixels, cap = Ui.dp(a, 640);    // the whole width, unless that is very wide (a tablet, landscape)
            boolean beside = sw >= Ui.dp(a, 840) && !(base != null && base.kind.equals("video"));      // on a wide screen beside the text, not over it
            w.setLayout(beside ? Ui.dp(a, BESIDE) : sw > cap * 1.15 ? cap : ViewGroup.LayoutParams.MATCH_PARENT, tall);
            w.setGravity(beside ? Gravity.BOTTOM | Gravity.END : Gravity.BOTTOM);
            if (beside && a instanceof Reader) ((Reader) a).beside(Ui.dp(a, BESIDE));
            box.start(w, startSmall, beside, half, tall, box.sizedBig || beside ? tall : half);
            if (old != null) w.setWindowAnimations(0);
            handle.setOnTouchListener((v, e) -> box.drag(v, e));
            handle.setOnClickListener(v -> { if (box.small()) box.open(box.sizedBig); else box.shrink(); });
            gist.setOnClickListener(v -> box.open(box.sizedBig));
            if (l0.page) box.addOnLayoutChangeListener((v, x1, y1, x2, y2, o1, p1, o2, p2) -> {                       // the tapped line stays in view above the small card
                if (!box.small() || y2 - y1 == p2 - p1 && x2 - x1 == o2 - o1) return;
                int[] at = new int[2];
                box.getLocationOnScreen(at);
                int free = a.getWindow().getDecorView().getHeight() - (y2 - y1);
                ((UnderCard.Page) a).covered(at[1] > 0 ? Math.min(at[1], free) : free);
            });
            w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
            w.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        }
        Runnable refreshKnown = () -> {
            String key = res[0] == null ? word[0].toLowerCase() : res[0].lemma().toLowerCase();
            boolean k = ws.isKnown(key) || ws.isKnown(word[0].toLowerCase());
            known.setText(k ? "Not known" : "Known");
            drawLv.run();
        };
        known.setOnClickListener(v -> {
            Buzz.tick(v);
            String lemma = res[0] == null ? word[0] : res[0].lemma();
            java.util.Set<String> both = new java.util.LinkedHashSet<>(java.util.Arrays.asList(word[0].toLowerCase(), lemma.toLowerCase()));
            boolean knew = ws.isKnown(lemma.toLowerCase()) || ws.isKnown(word[0].toLowerCase());
            Map<String, String> was = new LinkedHashMap<>();                                 // the state each form had, for Undo
            for (String x : both) was.put(x, !ws.level(x).isEmpty() ? ws.level(x) : ws.isKnown(x) ? "4" : "0");
            if (knew) ws.markUnknown(both); else ws.markKnown(both);
            refreshKnown.run();
            if (onChange != null) onChange.changed();
            d.dismiss();
            Snack.show(a, "“" + lemma + "” marked as " + (knew ? "not known" : "known"), "Undo", () -> {
                for (Map.Entry<String, String> x : was.entrySet()) ws.setLevel(Collections.singleton(x.getKey()), x.getValue());
                if (onChange != null) onChange.changed();
            }, null, null);
        });
        save.setOnClickListener(v -> {
            Buzz.tick(v);
            Map<String, Object> it = new LinkedHashMap<>();
            it.put("word", res[0] == null ? word[0] : res[0].lemma());
            it.put("surface", word[0]);
            it.put("sentence", base == null ? "" : sentence.get());
            it.put("source", base == null ? "" : base.title);
            it.put("t", System.currentTimeMillis());
            ws.saveWord(it);
            Ui.toast(a, "Saved for later: Words tab");
            if (onChange != null) onChange.changed();
            d.dismiss();
        });
        card.setOnClickListener(v -> {
            if (base == null) { Ui.toast(a, "No sentence here to make a card from"); return; }
            Cards.Request r = base.copy();
            r.surface = word[0];
            r.sentence = sentence.get();
            if (edited[0] == null) r.translation = english(base, cb[0], ca[0]);
            // a video card spans every line that was added
            for (int k = 0; k < Math.min(cb[0], base.before.size()) && edited[0] == null; k++) r.start = Math.min(r.start, base.before.get(k).start);
            for (int k = 0; k < Math.min(ca[0], base.after.size()) && edited[0] == null; k++) r.end = Math.max(r.end, base.after.get(k).end);
            if (edited[0] == null || trim[0] != 0 || trim[1] != 0) { r.start = Math.max(0, r.start + trim[0]); r.end = Math.max(r.start + 0.3, r.end + trim[1]); }
            r.frameAt = frame[0];
            r.photo = photo[0];
            r.word = res[0] == null ? word[0].toLowerCase() : res[0].lemma();
            Buzz.tick(v);
            if (res[0] != null) {
                java.util.Set<Integer> only = picks.set;
                fill(r, res[0], only, lang);
                r.picked = new java.util.LinkedHashMap<>();                 // the single meanings ticked: the short definition
                for (Object o : picks.defs) {
                    Map<String, Object> x = Json.obj(o);
                    String t = Json.str(x.get("t"), "").trim(), l = Json.str(x.get("l"), lang);
                    if (t.isEmpty()) continue;
                    java.util.List<String> lst = r.picked.get(l);
                    if (lst == null) r.picked.put(l, lst = new java.util.ArrayList<>());
                    if (!lst.contains(t) && lst.size() < 12) lst.add(t);
                }
            }
            if (hereOn[0] && hereText[0] != null) {                         // the AI's meaning, first in the short definition of the language it is written in
                java.util.List<String> two = new java.util.ArrayList<>(java.util.Arrays.asList("en", lang));
                String hl = com.batchmine.pocket.core.WhichLang.of(hereText[0], two, "en");
                r.picked.computeIfAbsent(hl.isEmpty() ? "en" : hl, k -> new java.util.ArrayList<>()).add(0, hereText[0]);
            }
            d.dismiss();
            Cards.ask(a, r, () -> { if (onChange != null) onChange.changed(); });
        });
        if (Ui.gone(a)) { if (closed != null) closed.run(); return; }
        // game controller: D-pad up / down frame a definition, A ticks it (no definition framed: A makes the card), Menu makes the card, X known, Y save, B close
        final Pad.Target padAct = act -> {
            switch (act) {
                case "defUp": case "defDown": if (box.small()) { box.open(box.sizedBig); return true; } if (webF != null) webF.evaluateJavascript("padDef(" + (act.equals("defDown") ? 1 : -1) + ")", null); return true;
                case "select":
                    if (webF == null || box.small()) { card.performClick(); return true; }
                    webF.evaluateJavascript("padSel()", val -> { if (val != null && val.contains("none")) card.performClick(); });
                    return true;
                case "scrollUp": case "scrollDown": if (box.small()) { box.open(box.sizedBig); return true; } if (webF != null) { if (act.equals("scrollUp")) webF.pageUp(false); else webF.pageDown(false); } return true;
                case "card": card.performClick(); return true;
                case "known": known.performClick(); return true;
                case "save": save.performClick(); return true;
                case "close": d.dismiss(); return true;
                default: return false;
            }
        };
        d.setOnKeyListener((dd, code, ev) -> {
            if (!Pad.fromPad(ev)) return false;
            if (ev.getAction() == android.view.KeyEvent.ACTION_DOWN && (ev.getRepeatCount() == 0 || code >= android.view.KeyEvent.KEYCODE_DPAD_UP && code <= android.view.KeyEvent.KEYCODE_DPAD_RIGHT)) {
                String act = Pad.actionFor("word", Pad.button(code));
                if (!act.isEmpty()) padAct.act(act);
            }
            return true;
        });
        if (d.getWindow() != null) d.getWindow().getDecorView().setOnGenericMotionListener((v, e) -> Pad.motion(a, e, "word", padAct));
        d.show();
        live = l0;
        if (old != null) { old.given = true; if (old.d.getWindow() != null) old.d.getWindow().setWindowAnimations(0); old.d.dismiss(); }        // only now: the page never sees a moment without a card
        Guide.on(d, "wordcard", open -> { if (open && box.small()) box.open(true); if (a instanceof Guide.Host) ((Guide.Host) a).guide(open); });       // it explains the whole card
        d.setOnDismissListener(x -> {
            if (webF != null) try { webF.destroy(); } catch (RuntimeException ignored) { }
            sound.stop();
            if (live == l0) live = null;
            if (l0.given) return;
            if (l0.page) ((UnderCard.Page) a).covered(-1);
            if (closed != null) closed.run();
        });
        lookup[0] = () -> {
            final String wd = wIn.getText().toString().trim();
            if (wd.isEmpty()) return;
            word[0] = wd;
            drawBack.run();
            hereAsk[0]++; hereText[0] = null; hereOn[0] = false; hereBox.removeAllViews();
            offered[0] = asked[0] = fitSense[0] = null;
            final boolean askHere = hasSentence && aiOn && on(HERE) && PopInfo.answers();
            fit.setText("✨ …");
            fit.setVisibility(askHere ? android.view.View.VISIBLE : android.view.View.GONE);
            hasCard.accept(null);
            gist.setText("…");
            drawSen[0].run();
            final String line = hasSentence ? sentence.get() : "";
            app.bg(() -> {
                Dictionaries.Result r = app.dicts.lookup(wd, lang, line);
                ws.lookedUp(r.found() ? r.lemma() : wd);
                String htmlBase = page(r, app.dicts.styles(lang), app.dicts.hasTerms(lang), lang);
                if (app.hasDictCc()) {                           // dict.cc, folded under the dictionaries; open when they had nothing
                    try {
                        java.util.Set<String> cands = new java.util.LinkedHashSet<>();
                        cands.add(wd);
                        cands.addAll(app.dicts.candidates(wd, lang));
                        if (r.found()) cands.add(r.lemma());
                        String blk = com.batchmine.pocket.core.DictCc.html(com.batchmine.pocket.core.DictCc.lookup(app.dictCc(), cands), !r.found(), "");
                        if (!blk.isEmpty()) htmlBase = htmlBase.replace("</body></html>", "<style>details.dcc{margin-top:10px;border-top:1px solid " + Ui.hex(Ui.LINE) + "}details.dcc summary{padding:8px 0;font-weight:bold}.dcch{color:" + Ui.hex(Ui.DIM) + ";font-size:13px;margin-top:4px}.dccw{display:inline-block;margin:2px 10px 2px 0}.dccw input{width:19px;height:19px;margin:0 6px 0 0;vertical-align:-4px;accent-color:" + Ui.hex(Ui.ACCENT) + "}.dccp{font-size:14px;margin:3px 0}</style>" + blk + "</body></html>");
                    } catch (RuntimeException ignored) { /* a damaged dict.cc file must not spoil the card */ }
                }
                final String html = htmlBase;
                app.post(() -> {
                    if (!wd.equals(word[0])) return;                 // another word was typed meanwhile
                    res[0] = r;
                    String g0 = gist(r, lang);
                    gist.setText(r.found() ? g0.isEmpty() ? r.hits.get(0).dict : g0 : !app.dicts.hasTerms(lang) ? "No dictionary yet: drag up to see where to get one" : pcOn ? "Not on the phone. Asking the PC…" : "Not in your dictionaries");
                    final java.util.List<Object> sens = senses(r, lang);
                    if (askHere) PopInfo.few(a, lang, r.found() ? r.lemma() : wd, wd, line, sens, got -> {
                        if (!wd.equals(word[0]) || !d.isShowing()) return;
                        fit.setText("✨ " + got.said);
                        fit.setVisibility(got.said.isEmpty() ? android.view.View.GONE : android.view.View.VISIBLE);
                        for (String o : got.instead) meta.addView(jump(a, "✨ " + o + "?", "The AI thinks it is " + o, () -> { trail.push(me[0].now.get()); wIn.setText(o); lookup[0].run(); }), 1);
                        if (got.pick > 0 && got.pick <= sens.size()) { fitSense[0] = String.valueOf(sens.get(got.pick - 1)); fitNow.run(); }
                    });
                    picks.set = firstDictionary(r);
                    picks.defs = new java.util.ArrayList<>();
                    meta.removeAllViews();
                    meta.addView(stateChip);
                    if (r.found() && !r.lemma().equalsIgnoreCase(wd)) {
                        TextView to = chip(a, "→ " + r.lemma() + " ▾");
                        to.setContentDescription("A form of " + r.lemma() + ". Tap to correct it");
                        to.setOnClickListener(v -> PcDicts.choose(a, lang, wd, line, r, () -> { if (d.isShowing()) lookup[0].run(); }));
                        meta.addView(to);
                    }
                    hintBox.removeAllViews();
                    String hintOf = r.found() ? r.lemma() : wd, hint = Hints.of(lang, hintOf);
                    if (!hint.isEmpty()) {
                        LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                        hp.topMargin = Ui.dp(a, 8);
                        hintBox.addView(Hints.line(a, hint, () -> Hints.show(a, lang, hintOf, hasSentence ? sentence.get() : "", () -> { if (d.isShowing()) relook[0].run(); })), hp);
                    }
                    if (!r.today.isEmpty()) meta.addView(jump(a, "Today: " + r.today, "An old spelling. Today it is written " + r.today, () -> { wIn.setText(r.today); lookup[0].run(); }));
                    for (String ph : r.phrases) meta.addView(jump(a, "“" + ph + "”", "The expression " + ph, () -> { wIn.setText(ph); lookup[0].run(); }));
                    for (String nw : r.near) meta.addView(jump(a, nw + "?", "Did you mean " + nw, () -> { wIn.setText(nw); lookup[0].run(); }));
                    if (r.found()) {                                                 // Japanese: the readings of the hits (はし・きょう)
                        java.util.LinkedHashSet<String> rds = new java.util.LinkedHashSet<>();
                        for (com.batchmine.pocket.core.Dictionaries.Hit h0 : r.hits) if (!h0.reading.isEmpty() && rds.size() < 3) rds.add(h0.reading);
                        if (!rds.isEmpty()) meta.addView(chip(a, String.join("・", rds)));
                    }      // Japanese: the reading
                    for (String ipa : r.ipa.values()) { meta.addView(chip(a, ipa)); break; }
                    if (r.freq > 0) meta.addView(chip(a, "#" + r.freq));
                    // the chips features add (level, gender …): Extras.factSource
                    for (Extras.Fact f : Extras.facts(lang, r.found() ? r.lemma() : wd)) {
                        TextView fc = Kit.fact(a, f.text, f.kind);
                        LinearLayout.LayoutParams flp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                        flp.rightMargin = Ui.dp(a, 6);
                        meta.addView(fc, flp);
                    }
                    Related.chips(a, meta, lang, r.found() ? r.lemma() : wd, r, () -> wd.equals(word[0]) && d.isShowing());
                    PopInfo.chips(a, meta, lang, r.found() ? r.lemma() : wd, wd, hasSentence ? sentence.get() : "", base, () -> wd.equals(word[0]) && d.isShowing(), hasCard);
                    pcEntry[0] = () -> {
                        Ui.toast(a, "Asking the PC…");
                        app.bg(() -> {
                            String pcHtml = PcDict.above(html, PcDict.ask(app.pc(), lang, wd), lang);
                            app.post(() -> {
                                if (!wd.equals(word[0]) || webF == null || !d.isShowing()) return;
                                if (pcHtml.isEmpty()) { Ui.toast(a, "The PC has nothing for it, or does not answer"); return; }
                                picks.set = firstDictionary(r);
                                picks.defs = new java.util.ArrayList<>();
                                webF.loadDataWithBaseURL(null, pcHtml, "text/html", "utf-8", null);
                            });
                        });
                    };
                    drawLangTabs(a, langTabs, r, lang, webF);
                    if ((!r.found() || r.parts) && app.pc() != null) app.bg(() -> {              // nothing here: the PC's dictionaries are asked
                        String entry = PcDict.ask(app.pc(), lang, wd), pcHtml = PcDict.page(html, entry, lang), g1 = gist(entry);
                        app.post(() -> { if (wd.equals(word[0]) && d.isShowing() && !r.found()) gist.setText(g1.isEmpty() ? pcHtml.isEmpty() ? "Not in your dictionaries" : "Drag up for the PC's entry" : g1); if (wd.equals(word[0]) && webF != null && d.isShowing() && !pcHtml.isEmpty()) webF.loadDataWithBaseURL(null, pcHtml, "text/html", "utf-8", null); });
                    });
                    if (webF != null) webF.loadDataWithBaseURL(null, html, "text/html", "utf-8", null);
                    else if (plainF != null) plainF.setText(android.text.Html.fromHtml(html.replaceAll("(?s)<style>.*?</style>", ""), android.text.Html.FROM_HTML_MODE_COMPACT));
                    refreshKnown.run();
                    if (onChange != null) onChange.changed();      // it now counts as looked up
                });
            });
        };
        relook[0] = () -> lookup[0].run();
        wIn.setOnEditorActionListener((tv, id, ev) -> { lookup[0].run(); return false; });
        drawSen[0].run();
        lookup[0].run();
    }

    /** The English of the sentence with the lines added BEFORE and AFTER it, as far as they have one. */
    static String english(Cards.Request base, int before, int after) {
        if (base.translation.isEmpty()) return "";
        StringBuilder b = new StringBuilder(base.translation);
        for (int k = 0; k < Math.min(before, base.before.size()); k++) if (!base.before.get(k).en.isEmpty()) b.insert(0, base.before.get(k).en + " ");
        for (int k = 0; k < Math.min(after, base.after.size()); k++) if (!base.after.get(k).en.isEmpty()) b.append(' ').append(base.after.get(k).en);
        return b.toString();
    }

    /** Puts what a dictionary lookup knows onto a card: the meanings of the dictionaries in ONLY (all when null), glosses, frequency, IPA.
     *  Used by this sheet and by the quick word bars (Reader, later the Player) so a card looks the same wherever it is made. */
    static void fill(Cards.Request r, Dictionaries.Result res, java.util.Set<Integer> only, String lang) {
        if (res == null || !res.found()) return;
        if (only == null) only = firstDictionary(res);
        r.word = res.lemma();
        for (int k = 0; k < res.hits.size(); k++) if (only.contains(k)) { r.glosses = res.hits.get(k).glosses; break; }
        r.defHtml = Dictionaries.allMeanings(res, only);
        r.richBy = Dictionaries.meaningsByLabel(res, only, Cards.dictLabels(lang));
        if (res.freq > 0) r.freq = String.valueOf(res.freq);
        r.ipa = res.ipa.isEmpty() ? "" : res.ipa.values().iterator().next();
    }

    /** The row of definition-language tabs ("All", "EN", "IT" …): a tap shows only the entries written in that language. */
    private static void drawLangTabs(Activity a, LinearLayout holder, Dictionaries.Result r, String lang, WebView web) {
        holder.removeAllViews();
        java.util.List<String> ls = new java.util.ArrayList<>();
        for (Dictionaries.Hit h : r.hits) { String g = glossLang(h.dict, lang); if (DefLangs.on(lang, g) && !ls.contains(g)) ls.add(g); }
        if (ls.size() < 2 || web == null) return;
        String[] names = new String[ls.size() + 1];
        names[0] = "All";
        for (int i = 0; i < ls.size(); i++) names[i + 1] = ls.get(i).toUpperCase(java.util.Locale.ROOT);
        final Flow[] row = {null};
        final int[] chosen = {0};
        Runnable[] redraw = {null};
        redraw[0] = () -> {
            if (row[0] != null) holder.removeView(row[0]);
            row[0] = Kit.chips(a, names, chosen[0], i -> {
                chosen[0] = i;
                web.evaluateJavascript("showLang(" + (i == 0 ? "''" : "'" + ls.get(i - 1).replace("'", "") + "'") + ")", null);
                redraw[0].run();
            });
            holder.addView(row[0]);
        };
        redraw[0].run();
    }

    /** The entries of the first dictionary that has the word: ticked to begin with (the page ticks them the same way). */
    static java.util.Set<Integer> firstDictionary(Dictionaries.Result r) {
        java.util.Set<Integer> s = new java.util.TreeSet<>();
        String first = null;
        for (int i = 0; i < r.hits.size(); i++) {
            if (first == null) first = r.hits.get(i).dict;
            if (first.equals(r.hits.get(i).dict)) s.add(i);
        }
        return s;
    }

    static String page(Dictionaries.Result r, String css, boolean haveDicts) { return page(r, css, haveDicts, ""); }

    static String page(Dictionaries.Result r, String css, boolean haveDicts, String lang) {
        StringBuilder sb = new StringBuilder();
        java.util.Set<Integer> on = firstDictionary(r);
        sb.append("<html><head><meta name=viewport content='width=device-width, initial-scale=1'><style>")
          .append("body{background:").append(Ui.hex(Ui.CARD)).append(";color:").append(Ui.hex(Ui.TEXT)).append(";font:14.5px/1.45 sans-serif;margin:0;padding:2px 4px 20px;--fg:").append(Ui.hex(Ui.TEXT)).append(";--text-color:").append(Ui.hex(Ui.TEXT)).append("}")
          // the look of the PC's word card (.gx in mine_gui.css): entries split by a dashed line, a head with the part of speech in the accent
          // colour and the definition language as a small framed label, faint numbers, tags as small pills, examples in italics behind a bar
          .append("a{color:").append(Ui.hex(Ui.ACCENT)).append("}")
          .append(".hd{margin:2px 0 3px;display:flex;align-items:center;gap:7px;flex-wrap:wrap}.hd .tm{font-weight:600;font-size:14.5px}")
          .append(".hd .pos{font-size:13px;color:").append(Ui.hex(Ui.ACCENT)).append(";font-weight:700}")
          .append(".hd .glang{font-size:11px;font-weight:700;letter-spacing:.05em;color:").append(Ui.hex(Ui.DIM)).append(";border:1px solid ").append(Ui.hex(Ui.LINE)).append(";border-radius:4px;padding:0 4px}")
          .append(".hd small{color:").append(Ui.hex(Ui.DIM)).append(";font-size:12px;margin-left:auto}")
          .append(".hd input{width:16px;height:16px;flex:none;margin:0;accent-color:").append(Ui.hex(Ui.ACCENT)).append("}")
          .append(".blk{line-height:1.45;font-size:14.5px}.blk+.blk{margin-top:10px;padding-top:8px;border-top:1px dashed ").append(Ui.hex(Ui.LINE)).append("}")
          .append(".via{color:").append(Ui.hex(Ui.DIM)).append(";font-size:12.5px;margin-bottom:2px}")
          .append("ol{padding-left:1.4em;margin:2px 0 0}ol>li{margin:3px 0;padding-left:2px}li::marker{color:").append(Ui.hex(Ui.DIM)).append(";font-size:12px}ol ol{list-style:lower-alpha}ul{padding-left:1.2em;margin:2px 0}")
          .append("[data-sc-content*=example],[data-sc-class*=example],.gexa{font-style:italic;font-size:13.5px;color:").append(Ui.hex(Ui.DIM)).append(";margin:1px 0 0 2px;padding-left:8px;border-left:2px solid ").append(Ui.hex(Ui.LINE)).append(";list-style:none}")
          .append("[data-sc-content=tag],[data-sc-class=tag],[data-sc-content*=tags]>span,.gtag{display:inline-block;font-size:11px;line-height:16px;padding:0 6px;margin-right:5px;border-radius:99px;background:rgba(127,127,127,.18);color:").append(Ui.hex(Ui.DIM)).append(";vertical-align:1px;font-style:normal}")
          .append("summary{color:").append(Ui.hex(Ui.DIM)).append(";font-size:13px;cursor:pointer}details{margin:3px 0;font-size:13.5px}.none{color:").append(Ui.hex(Ui.DIM)).append(";margin-top:20px}")
          // the single meanings, each with its own tick box (the PC's .gpick): tap a meaning to put it on the card
          // the tick box sits in the line, in front of the meaning, as on the PC (floated, so a meaning made of blocks still flows beside it)
          // round tick boxes like the redesign: an empty ring, filled with the accent and a check when ticked
          .append("input.gpick,input.pk,.dccw input{-webkit-appearance:none;appearance:none;float:left;width:20px;height:20px;margin:1px 10px 0 0;border-radius:50%;border:2px solid ").append(Ui.hex(Ui.mix(Ui.BG, Ui.TEXT, 0.4f))).append(";background:transparent;position:relative}")
          .append("input.gpick:checked,input.pk:checked,.dccw input:checked{background:").append(Ui.hex(Ui.ACCENT)).append(";border-color:").append(Ui.hex(Ui.ACCENT)).append("}")
          .append("input.gpick:checked::after,input.pk:checked::after,.dccw input:checked::after{content:'';position:absolute;left:5px;top:1px;width:5px;height:10px;border:solid ").append(Ui.hex(Ui.ON_ACC)).append(";border-width:0 2px 2px 0;transform:rotate(45deg)}")
          .append("li.gli::after{content:'';display:block;clear:both}li.gli>div:first-of-type,li.gli>span:first-of-type{display:inline}")
          .append("li.gli{border-radius:7px;padding:2px 4px;margin:1px -4px}li.gli.picked{background:").append(Ui.hex(Ui.mix(Ui.CARD, Ui.ACCENT, 0.2f))).append("}")
          .append(".padrow{outline:2px solid ").append(Ui.hex(Ui.ACCENT)).append(";outline-offset:1px;border-radius:7px;background:").append(Ui.hex(Ui.mix(Ui.CARD, Ui.ACCENT, 0.18f))).append("}")
          .append(".mx{display:inline-block;font-size:13px;padding:6px 8px;cursor:pointer}")
          // less to scroll (28 Dec 2026): the first entry open, the others one line each; forms, origin and synonyms behind ⓘ, an example behind ❝
          .append(".blk:not(.info) .xtra,body:not(.allex) .gli:not(.exon)>.exs,body:not(.allex) .gli:not(.exon)>div>.exs,.cut>.late,li.gli>div::after{display:none!important}")
          .append(".hd{min-height:32px}.hd b{font-weight:400;color:").append(Ui.hex(Ui.DIM)).append(";font-size:16px;line-height:30px;min-width:30px;text-align:center;margin:0 -4px;cursor:pointer}.info .hd b{color:").append(Ui.hex(Ui.ACCENT)).append("}")
          .append(".hd .gl,.fold .hd small,.fold .hd b{display:none}.fold>*:not(.hd){display:none!important}.fold .hd{flex-wrap:nowrap;margin:0}.fold .hd .tm,.fold .hd .pos{white-space:nowrap}")
          .append(".fold .hd .gl{display:block;flex:1;min-width:60px;white-space:nowrap;overflow:hidden;text-overflow:ellipsis;color:").append(Ui.hex(Ui.DIM)).append(";font-size:13.5px}.hd i{font-style:normal;color:").append(Ui.hex(Ui.DIM)).append(";font-size:12px;padding:6px 2px}")
          .append(".blk.fold+.blk,.blk+.blk.fold{margin-top:4px;padding-top:4px}.exb{color:").append(Ui.hex(Ui.DIM)).append(";padding:2px 10px;margin-left:2px;cursor:pointer}.exon .exb{color:").append(Ui.hex(Ui.ACCENT)).append("}.allex .exb{display:none}")
          .append(".gnote a{margin-left:10px}.fitl{float:right;font-size:12px;color:").append(Ui.hex(Ui.ACCENT)).append(";margin-left:8px}")
          .append(".gnote{font-size:12.5px;color:").append(Ui.hex(Ui.DIM)).append(";margin:6px 0 2px}")
          .append(css == null ? "" : css)
          .append("</style><script>")
          .append("var W=").append(Json.write(r.word).replace("<", "\\u003c")).append(",hand=false,G={};")
          .append("function pick(){var a=[];document.querySelectorAll('input.pk').forEach(function(x){if(x.checked)a.push(x.getAttribute('data-i'))});Android.picks(a.join(','))}")
          // every meaning (a list item with text of its own, examples and sub-lists left out) gets a tick box, as in the PC's word card
          .append("function own(li){var c=li.cloneNode(true);c.querySelectorAll('ol,ul,details,input,[data-sc-content*=example],[data-sc-content*=notes],[data-sc-content*=info]').forEach(function(x){x.remove()});c.querySelectorAll('[data-sc-content=tag]').forEach(function(x){x.append(' ')});return c.textContent.replace(/\\s+/g,' ').trim()}")
          .append("function defs(){var a=[];document.querySelectorAll('input.gpick:checked').forEach(function(x){a.push({e:+x.dataset.e,l:x.dataset.l,t:x.dataset.t})});Android.defs(JSON.stringify(a))}")
          .append("function boxes(){var n=0;document.querySelectorAll('.blk').forEach(function(b){var e=b.getAttribute('data-i'),l=b.getAttribute('data-l');b.querySelectorAll('li').forEach(function(li){if(li.parentNode.closest('details,[data-sc-content*=example]'))return;var t=own(li);if(!t||t.length>600)return;")
          .append("var x=document.createElement('input');x.type='checkbox';x.className='gpick';x.dataset.e=e;x.dataset.l=l;x.dataset.t=t;li.classList.add('gli');li.insertBefore(x,li.firstChild);n++;")
          .append("x.addEventListener('change',function(){li.classList.toggle('picked',x.checked);if(x.checked){var pk=b.querySelector('input.pk');if(pk&&!pk.checked){pk.checked=true;pick()}}defs()});")
          .append("li.addEventListener('click',function(ev){if(ev.target.closest('a,summary,input,details>:not(summary)'))return;if(ev.target.closest('li')!==li)return;x.checked=!x.checked;x.dispatchEvent(new Event('change'))})})})}")
          // game controller: the framed definition (D-pad up / down), A ticks it
          .append("function padDef(d){var xs=Array.prototype.slice.call(document.querySelectorAll('input.gpick')).filter(function(x){return !x.closest('.xtra')&&!(x.closest('.blk')&&x.closest('.blk').style.display=='none')});if(!xs.length)return 0;var cur=document.querySelector('input.gpick.padcur'),i=cur?xs.indexOf(cur):-1;if(cur){cur.classList.remove('padcur');(cur.closest('li')||cur.parentNode).classList.remove('padrow')}i=i<0?(d>0?0:xs.length-1):Math.max(0,Math.min(xs.length-1,i+d));var x=xs[i];show(x);x.classList.add('padcur');var r=x.closest('li')||x.parentNode;r.classList.add('padrow');r.scrollIntoView({block:'nearest'});return xs.length}")
          .append("function padSel(){var c=document.querySelector('input.gpick.padcur');if(!c)return 'none';c.click();return 'ok'}")
          .append("function showLang(l){document.querySelectorAll('.blk').forEach(function(b){b.style.display=((!l||b.getAttribute('data-l')===l)&&!b.getAttribute('data-off'))?'':'none'});var bs=seen();if(bs.length&&!bs.some(function(b){return !b.classList.contains('fold')}))bs[0].classList.remove('fold');fit()}")
          .append("function el(t,c,s){var x=document.createElement(t);if(c)x.className=c;x.textContent=s;return x}")
          .append("function seen(){return Array.prototype.slice.call(document.querySelectorAll('.blk')).filter(function(b){return b.style.display!='none'})}")
          // a meaning that is folded away comes into sight
          .append("function show(x){var b=x.closest('.blk'),c=x.closest('.cut');if(b)b.classList.remove('fold');if(c&&x.closest('.late')){c.classList.remove('cut');var m=c.nextElementSibling;if(m&&m.className=='mx')m.remove()}}")
          .append("function tidy(){if(").append(on(EXAMPLES)).append(")document.body.classList.add('allex');")
          .append("document.querySelectorAll('.blk').forEach(function(b){var hd=b.querySelector('.hd'),tx=[];b.querySelectorAll('input.gpick').forEach(function(x){if(!x.closest('[data-sc-content=related-words]'))tx.push(x.dataset.t)});if(!hd)return;")
          .append("var ex=b.querySelectorAll('[data-sc-content=preamble],[data-sc-content=related-words],[data-sc-content=backlink]');ex.forEach(function(x){x.classList.add('xtra')});")
          .append("var sm=hd.querySelector('small');if(ex.length){var q=el('b','','ⓘ');q.setAttribute('aria-label','Forms, origin and similar words');q.onclick=function(ev){ev.stopPropagation();b.classList.toggle('info');b.querySelectorAll('.xtra details').forEach(function(d){d.open=b.classList.contains('info')})};hd.appendChild(q)}")
          .append("if(tx.length){hd.insertBefore(el('span','gl',tx.slice(0,5).join(' · ')),sm);if(document.querySelectorAll('.blk').length>1){hd.appendChild(el('i','','▾'));hd.addEventListener('click',function(ev){if(!ev.target.closest('input'))b.classList.toggle('fold')})}}")
          .append("b.querySelectorAll('details').forEach(function(d){var li=d.closest('li');if(!li||!/example/i.test(d.getAttribute('data-sc-content')||''))return;d.classList.add('exs');if(li.querySelector('.exb'))return;var q=el('span','exb','❝');q.setAttribute('aria-label','Its example');q.onclick=function(ev){ev.stopPropagation();li.classList.toggle('exon')};d.parentNode.insertBefore(q,d)});")
          .append("b.querySelectorAll('[data-sc-content=glosses]').forEach(function(o){var k=o.children;if(k.length<8)return;for(var i=6;i<k.length;i++)k[i].classList.add('late');o.classList.add('cut');var m=el('a','mx','+ '+(k.length-6)+' more meanings');m.onclick=function(){o.classList.remove('cut');m.remove()};o.after(m)})});")
          .append("var bs=seen();bs.forEach(function(b,i){if(i&&b.querySelector('.gl'))b.classList.add('fold')});fit()}")
          // the folded entries open one after the other as long as nothing has to be scrolled
          .append("function fit(){if(innerHeight<150)return;var bs=seen();for(var i=0;i<bs.length;i++){var b=bs[i];if(!b.classList.contains('fold'))continue;b.classList.remove('fold');if(document.body.offsetHeight>innerHeight){b.classList.add('fold');return}}}")
          .append("addEventListener('resize',function(){if(!hand)fit()});document.addEventListener('click',function(ev){if(ev.target.closest('.blk'))hand=true},true);")
          // the meanings, sorted by the language they are written in, for the AI to choose from; tickBy: the ones it chose ({language: [number]})
          .append("function tell(){seen().forEach(function(b){var l=(b.getAttribute('data-l')||'').toUpperCase();b.querySelectorAll('input.gpick').forEach(function(x){if(x.closest('[data-sc-content=related-words]'))return;var g=G[l]=G[l]||[];if(g.length<25)g.push(x)})});var o={};for(var l in G)o[l]=G[l].map(function(x){return x.dataset.t.slice(0,300)});Android.senses(W,JSON.stringify(o))}")
          .append("var AUTO=[];function untick(){AUTO.forEach(function(x){if(x.checked){x.checked=false;x.dispatchEvent(new Event('change'))}});AUTO=[];var g=document.getElementById('auto');if(g)g.remove()}")
          .append("function autoTick(xs){if(hand||!xs.length)return 0;untick();xs.forEach(function(x){if(!x.checked){show(x);x.checked=true;x.dispatchEvent(new Event('change'));AUTO.push(x)}});if(!AUTO.length)return 0;")
          .append("var g=el('div','gnote','✨ Ticked for this sentence'),u=el('a','','Clear');g.id='auto';u.onclick=untick;g.appendChild(u);document.body.insertBefore(g,document.body.firstChild);var li=AUTO[0].closest('li');if(li&&innerHeight>150&&li.getBoundingClientRect().bottom>innerHeight)li.scrollIntoView({block:'center'});return AUTO.length}")
          .append("function tickBy(p){var xs=[];for(var l in p)(p[l]||[]).forEach(function(i){var x=(G[l]||[])[i];if(x)xs.push(x)});return autoTick(xs)}")
          // the meaning the few words were chosen from: ticked, or only marked
          .append("function fits(t,tick){t=t.replace(/\\s+/g,' ').trim();var x=null;for(var l in G)G[l].forEach(function(y){var s=y.dataset.t;if(!x&&(s==t||s.slice(-t.length-1)==' '+t))x=y});if(!x)return 0;if(tick)return autoTick([x]);show(x);var li=x.closest('li');if(!li||li.querySelector('.fitl'))return 0;var q=el('span','fitl','✨ fits here');x.after(q);return 1}")
          // a finger rests on a word of the meanings: that word is looked up
          .append("document.addEventListener('contextmenu',function(ev){var c=document.caretRangeFromPoint&&document.caretRangeFromPoint(ev.clientX,ev.clientY),n=c&&c.startContainer;if(!n||n.nodeType!=3)return;var re=/[\\p{L}\\p{M}\\p{N}]+(?:['’-][\\p{L}\\p{M}\\p{N}]+)*/gu,m;while((m=re.exec(n.textContent)))if(m.index<=c.startOffset&&c.startOffset<=m.index+m[0].length){ev.preventDefault();var e=n.parentNode.closest('.hd')?null:n.parentNode.closest('[lang],.blk');Android.look(m[0],e?(e.getAttribute('lang')||e.getAttribute('data-l')||''):'');return}});")
          // the examples are open under their meaning (as on the PC) without the "1 Beispiel" label; the etymology stays folded
          .append("function openEx(){document.querySelectorAll('details').forEach(function(d){var c=d.getAttribute('data-sc-content')||'';if(/example/i.test(c)){d.open=true;var s=d.querySelector('summary');if(s)s.style.display='none';var xs=d.querySelectorAll('[data-sc-content=\"example-sentence\"]');if(xs.length>1){for(var i=1;i<xs.length;i++)xs[i].style.display='none';var m=document.createElement('a');m.className='mx';m.textContent='+ '+(xs.length-1)+' more';m.addEventListener('click',function(ev){ev.stopPropagation();xs.forEach(function(x){x.style.display=''});m.remove()});xs[0].after(m)}}})}")
          .append("document.addEventListener('DOMContentLoaded',function(){openEx();boxes();tidy();tell()})")
          .append("</script></head><body>");
        if (!r.found()) {
            sb.append("<div class=none>").append(haveDicts ? "No entry for this word in your dictionaries." :
                    "No dictionary yet: Settings → Dictionaries → Copy them from the PC there, or import a wty zip file.").append("</div>");
        }
        if (r.parts) sb.append("<div class=none>No entry of its own. Its parts:</div>");
        String last = null;
        int i = 0;
        for (Dictionaries.Hit h : r.hits) {
            String key = h.term + "|" + h.via;
            String gl = glossLang(h.dict, lang);
            sb.append("<div class=blk data-i=").append(i).append(DefLangs.on(lang, gl) ? "" : " data-off=1 style='display:none'").append(" data-l='").append(esc(gl)).append("'><div class=hd><input class=pk type=checkbox data-i=").append(i).append(on.contains(i) ? " checked" : "")
              .append(" onchange='pick()'><span class=tm>").append(esc(h.term)).append("</span>")
              .append(h.pos == null || h.pos.isEmpty() ? "" : "<span class=pos>" + esc(h.pos) + "</span>")
              .append("<span class=glang>").append(esc(gl.toUpperCase(Locale.ROOT))).append("</span><small>").append(esc(h.dict)).append("</small></div>");
            if (h.via != null && !key.equals(last)) sb.append("<div class=via>").append(esc(h.via)).append("</div>");
            last = key;
            sb.append(h.html).append("</div>");
            i++;
        }
        return sb.append("</body></html>").toString();
    }

    static String esc(String s) { return s == null ? "" : s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;"); }

    static java.util.List<String> none() { return Collections.emptyList(); }
}
