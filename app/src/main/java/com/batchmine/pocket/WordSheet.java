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
        t.setSingleLine(true);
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

    /** CLOSED runs when the sheet goes away (the player keeps the video paused until then). */
    public static void show(Activity a, String lang, String word0, Cards.Request base, Changed onChange, Runnable closed) {
        App app = App.get();
        Dialog d = new Dialog(a, android.R.style.Theme_DeviceDefault_Dialog_NoActionBar);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout box = Ui.col(a);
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
        LinearLayout meta = Ui.row(a);
        meta.setPadding(0, Ui.dp(a, 6), 0, 0);
        android.widget.HorizontalScrollView metaScroll = new android.widget.HorizontalScrollView(a);
        metaScroll.setHorizontalScrollBarEnabled(false);
        metaScroll.addView(meta);
        box.addView(metaScroll);
        final LinearLayout hintBox = Ui.col(a);
        box.addView(hintBox);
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
        if (hasSentence) box.addView(senBox);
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
        drawSen[0] = () -> {
            if (!hasSentence) return;
            String t = sentence.get();
            String en = base.showEnglish ? english(base, edited[0] == null ? cb[0] : 0, edited[0] == null ? ca[0] : 0) : "";
            senEn.setText(en);
            senEn.setVisibility(en.isEmpty() ? android.view.View.GONE : android.view.View.VISIBLE);
            android.text.SpannableString sp = new android.text.SpannableString(t);
            String now = wIn.getText().toString().trim();
            int k = t.toLowerCase().indexOf(now.toLowerCase());
            java.util.regex.Matcher wm = java.util.regex.Pattern.compile("[\\p{L}\\p{M}\\p{N}]+(?:['’-][\\p{L}\\p{M}\\p{N}]+)*['’]?").matcher(t);
            boolean spaced = !lang.equals("ja") && !lang.equals("zh");
            while (spaced && wm.find()) {
                final String one = wm.group();
                if (one.equalsIgnoreCase(now)) k = wm.start();                       // the whole word, not a part of a longer one
                sp.setSpan(new android.text.style.ClickableSpan() {
                    @Override public void onClick(android.view.View v) { wIn.setText(one); lookup[0].run(); }
                    @Override public void updateDrawState(android.text.TextPaint tp) { }        // no link look
                }, wm.start(), wm.end(), 0);
            }
            if (k >= 0 && !now.isEmpty()) {
                sp.setSpan(new android.text.style.BackgroundColorSpan((Ui.ACCENT & 0xFFFFFF) | 0x50000000), k, k + now.length(), 0);
                sp.setSpan(new android.text.style.StyleSpan(Typeface.BOLD), k, k + now.length(), 0);
            }
            senT.setText(sp);
            senT.setMovementMethod(android.text.method.LinkMovementMethod.getInstance());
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
        // ---- one tab per language the definitions are written in (shown when there are two or more)
        final LinearLayout langTabs = Ui.col(a);
        langTabs.setPadding(0, Ui.dp(a, 8), 0, 0);
        box.addView(langTabs);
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
        box.addView(defBox);
        final WebView webF = web;
        final TextView plainF = plain;
        android.widget.HorizontalScrollView sitesScroll = new android.widget.HorizontalScrollView(a);
        sitesScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout sites = Ui.row(a);
        sites.setPadding(0, Ui.dp(a, 8), 0, 0);
        sitesScroll.addView(sites);
        final TextView[] whereBtn = {null}, lookBtn = {null};
        final Runnable[] relook = {() -> { }};
        final Runnable[] pcEntry = {() -> { }};
        final Runnable[] drawSitesAgain = {() -> { }};
        Runnable drawSites = () -> {
            sites.removeAllViews();
            String w = wIn.getText().toString().trim();
            if (w.isEmpty()) return;
            for (TextView b : new TextView[]{whereBtn[0], lookBtn[0]}) if (b != null && b.getParent() != null) ((ViewGroup) b.getParent()).removeView(b);
            java.util.function.Consumer<TextView> put = c -> {
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, Ui.dp(a, 36));
                lp.rightMargin = Ui.dp(a, 8);
                sites.addView(c, lp);
            };
            String lem = res[0] != null && res[0].found() ? res[0].lemma() : w;
            put.accept(tool(a, "▶ In your videos", "Hear the word in your own videos", v -> Clips.open(a, lang, w, res[0] != null && res[0].found() ? java.util.Collections.singletonList(lem) : java.util.Collections.emptyList())));
            if (app.pc() != null && res[0] != null && res[0].found()) put.accept(tool(a, "PC's dictionaries", "The entry of the PC's dictionaries", v -> pcEntry[0].run()));
            if (base != null) put.accept(tool(a, frame[0] == base.frameAt && photo[0].isEmpty() ? "Picture" : "Picture ✓", "Choose the picture for the card", v -> {
                double from = base.start, to = base.end;
                for (int k = 0; k < Math.min(cb[0], base.before.size()); k++) from = Math.min(from, base.before.get(k).start);
                for (int k = 0; k < Math.min(ca[0], base.after.size()); k++) to = Math.max(to, base.after.get(k).end);
                Cards.Request pr = base.copy();
                pr.photo = photo[0];
                FramePick.show(a, pr, from, to, frame[0], t -> { frame[0] = t; drawSitesAgain[0].run(); }, pf -> { photo[0] = pf; drawSitesAgain[0].run(); });
            }));
            if (hasSentence && (app.pc() != null || Rough.can(lang))) put.accept(tool(a, "Translate", "Translate the sentence", v -> PopInfo.ai(a, "Translation", "/api/ai/translate", lang, w, sentence.get())));
            if (hasSentence && app.pc() != null) {                                                          // the PC popup's AI translation and AI meaning
                put.accept(tool(a, "✨ Meaning here", "What the word means in this sentence", v -> PopInfo.ai(a, "“" + w + "” here", "/api/ai/define", lang, w, sentence.get())));
            }
            if (hasSentence && app.pc() != null) for (String[] hp : new String[][]{{"Grammar", "grammar"}, {"Examples", "examples"}, {"Simpler", "simplify"}})     // the AI helpers (they run on the PC)
                put.accept(tool(a, "✨ " + hp[0], hp[0], v -> Ai.study(a, hp[0], hp[1], lang, wIn.getText().toString().trim(), sentence.get(), "")));
            if (app.pc() != null || !Hints.of(lang, lem).isEmpty()) put.accept(tool(a, "Memory hint", "A hint to remember the word by", v -> Hints.show(a, lang, lem, hasSentence ? sentence.get() : "", () -> { if (d.isShowing()) relook[0].run(); })));
            if (Conj.offered(lang, lem)) put.accept(tool(a, "Conjugation", "Conjugation", v -> Conj.show(a, lang, lem)));       // 5  the PC's conjugation table
            if (res[0] != null) put.accept(tool(a, "Base form", "Which word this is a form of", v -> PcDicts.choose(a, lang, w, hasSentence ? sentence.get() : "", res[0], () -> { if (d.isShowing()) relook[0].run(); })));
            if (whereBtn[0] != null) { put.accept(whereBtn[0]); if (!Tray.on()) put.accept(lookBtn[0]); }
            for (String[] site : com.batchmine.pocket.core.Sites.urls(lang, w))
                put.accept(tool(a, site[0] + " ↗", "Look it up on " + site[0], v -> { try { a.startActivity(new android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(site[1]))); } catch (RuntimeException e) { Ui.toast(a, "No browser to open it"); } }));
        };
        drawSitesAgain[0] = drawSites;
        drawSites.run();
        wIn.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence x, int y, int z, int q) { }
            @Override public void onTextChanged(CharSequence x, int y, int z, int q) { }
            @Override public void afterTextChanged(android.text.Editable e) { drawSites.run(); }
        });
        box.addView(sitesScroll);
        LinearLayout btns = Ui.row(a);
        btns.setPadding(0, Ui.dp(a, 8), 0, 0);
        WordStore ws = app.store(lang);
        Button known = Ui.button(a, "Known", null), save = Ui.button(a, "Save", null), card = Ui.primary(a, "Make card", null);
        for (Button b : new Button[]{card, save, known}) { b.setMinHeight(Ui.dp(a, 48)); b.setMinimumHeight(Ui.dp(a, 48)); b.setPadding(Ui.dp(a, 8), 0, Ui.dp(a, 8), 0); b.setSingleLine(true); }
        btns.addView(card, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.7f));
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        sl.leftMargin = Ui.dp(a, 8);
        btns.addView(save, sl);
        LinearLayout.LayoutParams kl = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        kl.leftMargin = Ui.dp(a, 8);
        btns.addView(known, kl);
        // where the card goes, said before it is made; a tap changes it (a streamed video's card is always the PC's: it has the picture and sound)
        TextView where = tool(a, "", "Where the card goes", null);
        boolean fromPc = base != null && base.kind.equals("video") && base.video.startsWith("http");
        Runnable drawWhere = () -> {
            boolean anki = !fromPc && Cards.useAnki();
            boolean may = !fromPc && AnkiDroid.installed(a) && !Tray.on();
            where.setText((Tray.on() ? "Card: to the tray" : anki ? "Card: to AnkiDroid" : app.pc() == null ? "Card: kept for the PC" : "Card: to the PC") + (may ? " ▾" : ""));
        };
        where.setOnClickListener(v -> {
            if (fromPc || Tray.on() || !AnkiDroid.installed(a)) return;
            app.prefs().edit().putString("card_mode", Cards.useAnki() ? "pc" : "anki").apply();
            drawWhere.run();
        });
        drawWhere.run();
        TextView look = tool(a, "", "See the card before it is made", null);                 // the same switch as in the card's own sheet
        Runnable drawLook = () -> look.setText(app.prefs().getBoolean(CardSheet.LOOK, false) ? "See it first: on" : "See it first: off");
        look.setOnClickListener(v -> { app.prefs().edit().putBoolean(CardSheet.LOOK, !app.prefs().getBoolean(CardSheet.LOOK, false)).apply(); drawLook.run(); });
        drawLook.run();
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
        if (base != null) { whereBtn[0] = where; lookBtn[0] = look; drawSites.run(); }
        box.addView(btns);
        d.setContentView(box);
        Ui.edges(box);
        final boolean wide = a.getResources().getConfiguration().orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE;
        final int tall = (int) (a.getResources().getDisplayMetrics().heightPixels * (wide ? 0.95 : 0.92)), half = (int) (a.getResources().getDisplayMetrics().heightPixels * 0.72);
        final String keep = base != null && base.kind.equals("video") ? "pop_tall_video" : "pop_tall";      // the size you left it at; at first the whole height, over a video less
        final boolean first = wide || app.prefs().getBoolean(keep, !keep.endsWith("video"));
        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0));      // the dialog theme's own frame left a strip free on each side
            w.getDecorView().setPadding(0, 0, 0, 0);
            int sw = a.getResources().getDisplayMetrics().widthPixels, cap = Ui.dp(a, 640);    // the whole width, unless that is very wide (a tablet, landscape)
            boolean beside = sw >= Ui.dp(a, 840) && !(base != null && base.kind.equals("video"));      // on a wide screen beside the text, not over it
            w.setLayout(beside ? Ui.dp(a, BESIDE) : sw > cap * 1.15 ? cap : ViewGroup.LayoutParams.MATCH_PARENT, first || beside ? tall : half);
            w.setGravity(beside ? Gravity.BOTTOM | Gravity.END : Gravity.BOTTOM);
            if (beside && a instanceof Reader) ((Reader) a).beside(Ui.dp(a, BESIDE));
            handle.setOnTouchListener(new android.view.View.OnTouchListener() {
                float y0; int h0;
                @Override public boolean onTouch(android.view.View v, android.view.MotionEvent e) {
                    WindowManager.LayoutParams at = w.getAttributes();
                    if (e.getActionMasked() == android.view.MotionEvent.ACTION_DOWN) { y0 = e.getRawY(); h0 = at.height; return true; }
                    int h = Math.max(1, Math.min(tall, h0 + Math.round(y0 - e.getRawY())));
                    if (e.getActionMasked() == android.view.MotionEvent.ACTION_MOVE) { w.setLayout(at.width, h); return true; }
                    if (e.getActionMasked() == android.view.MotionEvent.ACTION_UP) {
                        boolean tap = Math.abs(y0 - e.getRawY()) < Ui.dp(a, 6);
                        if (tap) v.performClick();
                        else if (h < Math.min(h0, half) - Ui.dp(a, 90)) d.dismiss();                 // pulled down: away
                        else {
                            boolean big = h > (half + tall) / 2 || wide;
                            w.setLayout(at.width, big ? tall : half);
                            app.prefs().edit().putBoolean(keep, big).apply();
                        }
                    }
                    return true;
                }
            });
            handle.setOnClickListener(v -> {
                boolean big = w.getAttributes().height < tall;
                w.setLayout(w.getAttributes().width, big ? tall : half);
                app.prefs().edit().putBoolean(keep, big).apply();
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
            if (ws.isKnown(lemma.toLowerCase()) || ws.isKnown(word[0].toLowerCase())) ws.markUnknown(both); else ws.markKnown(both);
            refreshKnown.run();
            if (onChange != null) onChange.changed();
            d.dismiss();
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
            d.dismiss();
            Cards.ask(a, r, () -> { if (onChange != null) onChange.changed(); });
        });
        if (Ui.gone(a)) { if (closed != null) closed.run(); return; }
        // game controller: D-pad up / down frame a definition, A ticks it (no definition framed: A makes the card), Menu makes the card, X known, Y save, B close
        final Pad.Target padAct = act -> {
            switch (act) {
                case "defUp": case "defDown": if (webF != null) webF.evaluateJavascript("padDef(" + (act.equals("defDown") ? 1 : -1) + ")", null); return true;
                case "select":
                    if (webF == null) { card.performClick(); return true; }
                    webF.evaluateJavascript("padSel()", val -> { if (val != null && val.contains("none")) card.performClick(); });
                    return true;
                case "scrollUp": case "scrollDown": if (webF != null) { if (act.equals("scrollUp")) webF.pageUp(false); else webF.pageDown(false); } return true;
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
        Guide.on(d, "wordcard");
        d.setOnDismissListener(x -> { if (webF != null) try { webF.destroy(); } catch (RuntimeException ignored) { } if (closed != null) closed.run(); });
        lookup[0] = () -> {
            final String wd = wIn.getText().toString().trim();
            if (wd.isEmpty()) return;
            word[0] = wd;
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
                    PopInfo.chips(a, meta, lang, r.found() ? r.lemma() : wd, wd, hasSentence ? sentence.get() : "", base, () -> wd.equals(word[0]) && d.isShowing());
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
                    drawSites.run();
                    if ((!r.found() || r.parts) && app.pc() != null) app.bg(() -> {              // nothing here: the PC's dictionaries are asked
                        String pcHtml = PcDict.page(html, PcDict.ask(app.pc(), lang, wd), lang);
                        app.post(() -> { if (wd.equals(word[0]) && webF != null && d.isShowing() && !pcHtml.isEmpty()) webF.loadDataWithBaseURL(null, pcHtml, "text/html", "utf-8", null); });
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
          .append(".mx{font-size:12.5px;padding:4px 8px;cursor:pointer}")
          .append(".gnote{font-size:12.5px;color:").append(Ui.hex(Ui.DIM)).append(";margin:6px 0 2px}")
          .append(css == null ? "" : css)
          .append("</style><script>")
          .append("function pick(){var a=[];document.querySelectorAll('input.pk').forEach(function(x){if(x.checked)a.push(x.getAttribute('data-i'))});Android.picks(a.join(','))}")
          // every meaning (a list item with text of its own, examples and sub-lists left out) gets a tick box, as in the PC's word card
          .append("function own(li){var c=li.cloneNode(true);c.querySelectorAll('ol,ul,details,input,[data-sc-content*=example],[data-sc-content*=notes],[data-sc-content*=info]').forEach(function(x){x.remove()});return c.textContent.replace(/\\s+/g,' ').trim()}")
          .append("function defs(){var a=[];document.querySelectorAll('input.gpick:checked').forEach(function(x){a.push({e:+x.dataset.e,l:x.dataset.l,t:x.dataset.t})});Android.defs(JSON.stringify(a))}")
          .append("function boxes(){var n=0;document.querySelectorAll('.blk').forEach(function(b){var e=b.getAttribute('data-i'),l=b.getAttribute('data-l');b.querySelectorAll('li').forEach(function(li){if(li.parentNode.closest('details,[data-sc-content*=example]'))return;var t=own(li);if(!t||t.length>600)return;")
          .append("var x=document.createElement('input');x.type='checkbox';x.className='gpick';x.dataset.e=e;x.dataset.l=l;x.dataset.t=t;li.classList.add('gli');li.insertBefore(x,li.firstChild);n++;")
          .append("x.addEventListener('change',function(){li.classList.toggle('picked',x.checked);if(x.checked){var pk=b.querySelector('input.pk');if(pk&&!pk.checked){pk.checked=true;pick()}}defs()});")
          .append("li.addEventListener('click',function(ev){if(ev.target.closest('a,summary,input,details>:not(summary)'))return;if(ev.target.closest('li')!==li)return;x.checked=!x.checked;x.dispatchEvent(new Event('change'))})})});")
          .append("if(n){var g=document.createElement('div');g.className='gnote';g.textContent='Tick a meaning to put it on the card';document.body.insertBefore(g,document.body.firstChild)}}")
          // game controller: the framed definition (D-pad up / down), A ticks it
          .append("function padDef(d){var xs=Array.prototype.slice.call(document.querySelectorAll('input.gpick'));if(!xs.length)return 0;var cur=document.querySelector('input.gpick.padcur'),i=cur?xs.indexOf(cur):-1;if(cur){cur.classList.remove('padcur');(cur.closest('li')||cur.parentNode).classList.remove('padrow')}i=i<0?(d>0?0:xs.length-1):Math.max(0,Math.min(xs.length-1,i+d));var x=xs[i];x.classList.add('padcur');var r=x.closest('li')||x.parentNode;r.classList.add('padrow');r.scrollIntoView({block:'nearest'});return xs.length}")
          .append("function padSel(){var c=document.querySelector('input.gpick.padcur');if(!c)return 'none';c.click();return 'ok'}")
          .append("function showLang(l){document.querySelectorAll('.blk').forEach(function(b){b.style.display=((!l||b.getAttribute('data-l')===l)&&!b.getAttribute('data-off'))?'':'none'})}")
          // the examples are open under their meaning (as on the PC) without the "1 Beispiel" label; the etymology stays folded
          .append("function openEx(){document.querySelectorAll('details').forEach(function(d){var c=d.getAttribute('data-sc-content')||'';if(/example/i.test(c)){d.open=true;var s=d.querySelector('summary');if(s)s.style.display='none';var xs=d.querySelectorAll('[data-sc-content=\"example-sentence\"]');if(xs.length>1){for(var i=1;i<xs.length;i++)xs[i].style.display='none';var m=document.createElement('a');m.className='mx';m.textContent='+ '+(xs.length-1)+' more';m.addEventListener('click',function(ev){ev.stopPropagation();xs.forEach(function(x){x.style.display=''});m.remove()});xs[0].after(m)}}})}")
          .append("document.addEventListener('DOMContentLoaded',function(){openEx();boxes()})")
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
