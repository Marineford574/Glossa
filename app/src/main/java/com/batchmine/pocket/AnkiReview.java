package com.batchmine.pocket;

import android.app.Activity;
import android.app.Dialog;
import android.content.Intent;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Bundle;
import android.text.SpannableStringBuilder;
import android.text.style.ForegroundColorSpan;
import android.text.style.UnderlineSpan;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.batchmine.pocket.core.AnkiCard;
import com.batchmine.pocket.core.CardSource;
import com.batchmine.pocket.core.Lang;
import com.batchmine.pocket.core.PcLink;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * The Anki cards of today, without leaving Glossa (24 Dec 2026). The cards, their order and their next dates are AnkiDroid's: it fills the card in and is
 * told the answer, just as if it was given there. The sounds and pictures come from the PC's Anki and stay here (AnkiMedia).
 */
public final class AnkiReview extends Activity {
    private static final String[] NAMES = {"Again", "Hard", "Good", "Easy"};
    static final String TWO = "anki_two";                    // on: only Fail and Pass
    static final String SWIPE = "anki_swipe";                // a tap shows the answer, a swipe gives it
    static final String STOP = "anki_stop";                  // a round: 30 = after 30 cards, -10 = after 10 minutes, 0 = when all are done
    private static final int[] STOPS = {0, 10, 30, 50, -5, -10, -20};

    private App app;
    private final ExecutorService anki = Executors.newSingleThreadExecutor();       // one question to AnkiDroid at a time
    private TextView title, counts;
    private FrameLayout stage;
    private LinearLayout foot;
    private WebView web;
    private long deck;
    private String deckName = "";
    private int[] n = new int[3];
    private AnkiDroid.Turn now, after;
    private boolean back, busy;
    private long since;
    private int done, again, turn;
    private int inRound, againInRound;                       // the short session: since when, and how many
    private long round;
    private MediaPlayer mp;

    static void open(Activity a) {
        if (!AnkiDroid.installed(a)) { Ui.alert(a, "AnkiDroid", "The cards are AnkiDroid's, and it is not on this phone. Install it from the Play Store or F-Droid."); return; }
        if (!AnkiDroid.allowed(a)) { a.requestPermissions(new String[]{AnkiDroid.PERM}, 7); Ui.toast(a, "Allow access to AnkiDroid, then tap again"); return; }
        a.startActivity(new Intent(a, AnkiReview.class));
    }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        app = App.get();
        Ui.bars(this);
        LinearLayout root = Ui.col(this);
        root.setBackgroundColor(Ui.BG);
        LinearLayout top = Ui.row(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(Ui.dp(this, 8), Ui.dp(this, 6), Ui.dp(this, 8), Ui.dp(this, 6));
        top.addView(Kit.iconButton(this, R.drawable.ic_pl_back, "Back", false, v -> finish()));
        LinearLayout names = Ui.col(this);
        names.setPadding(Ui.dp(this, 10), 0, Ui.dp(this, 6), 0);
        title = Ui.text(this, "AnkiDroid", 16, Ui.TEXT);
        title.setTypeface(Ui.medium());
        title.setSingleLine(true);
        title.setEllipsize(android.text.TextUtils.TruncateAt.START);
        counts = Ui.text(this, "", 13, Ui.DIM);
        names.addView(title);
        names.addView(counts);
        names.setContentDescription("Choose another deck");
        names.setOnClickListener(v -> decks(true));
        top.addView(names, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        top.addView(Kit.iconButton(this, R.drawable.ic_rd_listen, "Play the sound again", false, v -> sound()));
        top.addView(Kit.iconButton(this, R.drawable.ic_mn_search, "Look up the text of the card", false, v -> lookUp()));
        top.addView(Kit.iconButton(this, R.drawable.ic_pl_menu, "More", false, v -> menu()));
        root.addView(top);
        stage = new Swiper();
        root.addView(stage, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        foot = Ui.col(this);
        foot.setPadding(Ui.dp(this, 12), Ui.dp(this, 8), Ui.dp(this, 12), Ui.dp(this, 12));
        root.addView(foot);
        setContentView(root);
        web = page();
        stage.addView(web, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        decks(false);
    }

    @Override protected void onPause() { super.onPause(); quiet(); }
    @Override protected void onDestroy() { turn++; quiet(); app.bg(() -> Scenes.forget(app)); anki.shutdown(); if (web != null) web.destroy(); Today.askAgain(); super.onDestroy(); }

    // ---------------------------------------------------------------- the card as a page
    private WebView page() {
        WebView w = new WebView(this);
        w.setBackgroundColor(Ui.BG);
        WebSettings s = w.getSettings();
        s.setJavaScriptEnabled(true);                                                // card templates may have some of their own
        s.setDomStorageEnabled(true);                                                // (some designs remember there what you opened)
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        s.setMediaPlaybackRequiresUserGesture(false);
        w.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                Uri u = r.getUrl();
                if ("glossa".equals(u.getScheme()) && "show".equals(u.getHost())) { if (app.flag(SWIPE, true)) show(); }
                else if ("glossa".equals(u.getScheme()) && "word".equals(u.getHost())) word(u.getQueryParameter("t"), u.getQueryParameter("o"));
                else if ("glossa".equals(u.getScheme()) && "play".equals(u.getHost())) { List<String> one = new ArrayList<>(); one.add(u.getLastPathSegment()); play(one, turn); }
                else if (r.hasGesture() && ("http".equals(u.getScheme()) || "https".equals(u.getScheme())) && !u.toString().startsWith(AnkiCard.BASE))
                    try { startActivity(new Intent(Intent.ACTION_VIEW, u)); } catch (RuntimeException e) { Ui.toast(AnkiReview.this, "No app opens this link"); }
                return true;                                                         // the page stays the card
            }
            @Override public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) {
                String u = r.getUrl().toString();
                if (!u.startsWith(AnkiCard.BASE)) return null;
                String name = r.getUrl().getLastPathSegment();
                File f = name == null ? null : AnkiMedia.get(name);
                try { if (f != null) return new WebResourceResponse(type(name), null, new FileInputStream(f)); } catch (IOException ignored) { }
                if (name != null && name.matches("(?i)_?inter\\b.*\\.(ttf|otf|woff2?)")) return new WebResourceResponse("font/ttf", null, getResources().openRawResource(R.font.inter));      // the app has this one itself
                return new WebResourceResponse("text/plain", "utf-8", 404, "Not here", null, new ByteArrayInputStream(new byte[0]));
            }
        });
        return w;
    }

    private static String type(String name) {
        String e = name.substring(name.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT), t = android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(e);
        return t != null ? t : e.equals("js") ? "text/javascript" : e.equals("css") ? "text/css" : e.equals("webp") ? "image/webp" : "application/octet-stream";
    }

    // ---------------------------------------------------------------- which deck
    private void ask(Work w) {
        int my = turn;
        if (anki.isShutdown()) return;
        anki.execute(() -> {
            try { w.run(); }
            catch (IOException e) { app.post(() -> { if (my == turn && !isFinishing()) failed(MainActivity.explain(e)); }); }
        });
    }
    private interface Work { void run() throws IOException; }

    private String key() { return "anki_deck_" + app.lang(); }

    /** CHOOSE: the list, also when the deck is clear. */
    private void decks(boolean choose) {
        ask(() -> {
            List<AnkiDroid.Waiting> ws = AnkiDroid.waiting(this);
            app.post(() -> {
                if (isFinishing()) return;
                if (ws.isEmpty()) { end(); return; }
                long last = app.prefs().getLong(key(), 0);
                AnkiDroid.Waiting pick = null;
                int tops = 0;
                for (AnkiDroid.Waiting w : ws) { if (w.id == last) pick = w; if (!w.name.contains("::")) tops++; }
                if (pick == null && tops == 1) pick = ws.get(0);
                if (pick == null && last == 0) for (AnkiDroid.Waiting w : ws) if (pick == null && ours(w.name)) pick = w;
                if (!choose && pick != null) { take(pick); return; }
                pick(ws);
            });
        });
    }

    /** A deck named after the language: "German" or "Deutsch". */
    private boolean ours(String name) {
        String l = app.lang(), n = name.toLowerCase(Locale.ROOT), own = new Locale(l).getDisplayLanguage(new Locale(l)).toLowerCase(Locale.ROOT);
        return n.contains(Lang.name(l).toLowerCase(Locale.ROOT)) || own.length() > 2 && n.contains(own);
    }

    private void pick(List<AnkiDroid.Waiting> ws) {
        LinearLayout l = Ui.col(this), g = Ui.group(this);
        l.setPadding(Ui.dp(this, 16), 0, Ui.dp(this, 16), Ui.dp(this, 18));
        Dialog[] d = new Dialog[1];
        for (AnkiDroid.Waiting w : ws) {
            int in = w.name.split("::").length - 1;
            LinearLayout r = Ui.srow(g, w.name.substring(w.name.lastIndexOf(':') + 1), null, Ui.text(this, numbers(w.n), 14, Ui.DIM), v -> { Ui.dismiss(d[0]); app.prefs().edit().putLong(key(), w.id).apply(); take(w); });
            r.setPadding(r.getPaddingLeft() + Ui.dp(this, 14) * in, r.getPaddingTop(), r.getPaddingRight(), r.getPaddingBottom());
            r.setContentDescription(w.name + ": " + w.n[2] + " new, " + w.n[0] + " learning, " + w.n[1] + " reviews");
        }
        l.addView(g);
        Ui.add(l, Ui.hint(this, "New, learning and reviews. A deck includes the ones inside it."), 0);
        d[0] = Ui.sheet(this, "Which deck?", Ui.scroll(this, l), false);
        d[0].setOnDismissListener(x -> { if (deck == 0 && !busy) finish(); });
    }

    private void take(AnkiDroid.Waiting w) {
        turn++;
        deck = w.id; deckName = w.name; n = w.n;
        now = after = null;
        newRound();
        AnkiDroid.styles();
        title.setText(deckName.replace("::", " › "));
        load();
        app.bg(() -> { try { AnkiMedia.ahead(this, w.id, Math.min(60, w.all())); } catch (IOException | RuntimeException e) { android.util.Log.w("Glossa", "files of the cards", e); } });
    }

    // ---------------------------------------------------------------- one card after the other
    /** The next card. The one after it is read ahead only for its files: AnkiDroid may change the order with each answer. */
    private void load() {
        busy = true;
        int my = turn;
        ask(() -> {
            List<AnkiDroid.Turn> ts = AnkiDroid.next(this, deck, 2, true);
            int[] left = AnkiDroid.counts(this, deck);
            if (!ts.isEmpty()) ts.get(0).hard = Hints.hard(this, ts.get(0), app.lang());
            if (ts.size() > 1) app.bg(() -> { for (String m : ts.get(1).media) AnkiMedia.get(m); });
            app.post(() -> {
                if (my != turn || isFinishing()) return;
                busy = false;
                n = left;
                if (ts.isEmpty()) { now = null; end(); return; }
                now = ts.get(0);
                back = false;
                if (roundOver()) { pause(); return; }
                since = android.os.SystemClock.elapsedRealtime();
                draw();
            });
        });
    }

    private CharSequence numbers(int[] n) {
        SpannableStringBuilder s = new SpannableStringBuilder();
        int[] order = {2, 0, 1}, colour = {Ui.mix(0xFF3584E4, Ui.TEXT, 0.2f), 0xFFE5534B, Ui.good()};
        for (int i = 0; i < 3; i++) {
            if (i > 0) s.append("  ");
            int at = s.length();
            s.append(String.valueOf(n[order[i]]));
            s.setSpan(new ForegroundColorSpan(colour[i]), at, s.length(), 0);
        }
        return s;
    }

    private void show() { if (!busy && now != null && !back) { back = true; draw(); } }

    private void draw() {
        turn++;
        web.animate().cancel();
        if (web.getTranslationX() != 0) { web.setTranslationX(0); web.setAlpha(0); web.animate().alpha(1).setStartDelay(90).setDuration(120).start(); }      // (the card swiped away is not seen again)
        else web.setAlpha(1);
        quiet();
        clear();
        counts.setText(numbers(n));
        counts.setContentDescription(n[2] + " new, " + n[0] + " learning, " + n[1] + " reviews left");
        web.setVisibility(View.VISIBLE);
        web.loadDataWithBaseURL(AnkiCard.BASE, AnkiCard.page(now.question, now.answer, now.css, back, now.media, now.ord, !Ui.LIGHT, css(Ui.BG), css(Ui.TEXT)), "text/html", "utf-8", null);
        feet();
        if (app.prefs().getBoolean("anki_autoplay", true)) sound();
    }

    private void feet() {
        foot.removeAllViews();
        if (!back) foot.addView(Ui.primary(this, "Show the answer", v -> show()));
        else { helpers(); foot.addView(marks()); }
    }

    /** Over the answers: the scene the card is from, and saying it yourself. */
    private void helpers() {
        AnkiDroid.Note n = now.about;
        if (n == null) return;
        String w = CardParts.word(n, app.lang()), hint = Hints.of(app.lang(), w);
        if (!hint.isEmpty()) Ui.add(foot, Hints.line(this, hint, () -> hint(w, n)), 8);
        Flow r = new Flow(this, 8);
        if (Scenes.has(n.id) || CardSource.of(n.fields) != null) r.addView(Kit.textButton(this, "▶ Scene", "Play the scene this card is from", false, v -> scene()));
        if (!CardParts.sound(n, app.lang()).isEmpty()) r.addView(Kit.textButton(this, "Say it", "Say it yourself and compare", false, v -> { quiet(); CardParts.say(this, n, app.lang()); }));
        if (now.hard && hint.isEmpty()) r.addView(Kit.textButton(this, "Memory hint", "You missed this word three times: a hint to remember it by", false, v -> hint(w, n)));
        if (r.getChildCount() > 0) Ui.add(foot, r, 8);
    }

    private void hint(String word, AnkiDroid.Note n) {
        AnkiDroid.Turn t = now;
        Hints.show(this, app.lang(), word, CardParts.sentence(n, app.lang()), () -> { if (now == t && back) feet(); });
    }

    private void scene() {
        AnkiDroid.Note n = now == null ? null : now.about;
        if (n == null) return;
        quiet();
        int my = turn;
        if (!Scenes.has(n.id)) Ui.toast(this, "Getting the scene…");
        app.bg(() -> {
            Clips.Clip c = null;
            String no = "";
            try { c = Scenes.find(this, n.id, n.fields, app.lang()); }
            catch (PcLink.Refused e) { no = e.why.isEmpty() ? "Glossa on the PC is too old for this: update it." : "The scene is not to be had: " + e.why + "."; }
            catch (IOException e) { no = MainActivity.explain(e); }
            Clips.Clip clip = c;
            String why = no;
            app.post(() -> {
                if (my != turn || isFinishing()) return;
                if (clip == null) { Ui.toast(this, why); return; }
                if (clip.text.isEmpty()) clip.text = CardParts.sentence(n, app.lang());
                Clips.play(this, app.lang(), "Scene", java.util.Collections.singletonList(clip));
            });
        });
    }

    /** A word of the answer was tapped: its word card, with your videos. */
    private void word(String text, String at) {
        if (text == null || at == null || !at.matches("\\d{1,6}")) return;
        int o = Integer.parseInt(at);
        int[] w = AnkiCard.word(text, o);
        if (w == null) return;
        quiet();
        Cards.Request q = new Cards.Request();
        q.lang = app.lang(); q.kind = "text"; q.sentence = AnkiCard.sentence(text, o); q.title = deckName.replace("::", " › ");
        WordSheet.show(this, app.lang(), text.substring(w[0], w[1]), q, null);
    }

    private void fix() {
        AnkiDroid.Turn t = now;
        ask(() -> {
            AnkiDroid.Note n = AnkiDroid.note(this, t.note);
            app.post(() -> {
                if (isFinishing()) return;
                if (n == null) { Ui.toast(this, "This card is not in AnkiDroid any more"); return; }
                CardParts.fix(this, n, () -> ask(() -> {
                    AnkiDroid.sides(this, t);
                    t.about = AnkiDroid.note(this, t.note);
                    app.post(() -> { if (now == t && !isFinishing()) draw(); });
                }));
            });
        });
    }

    // ---------------------------------------------------------------- a swipe is an answer
    /** To the left: Fail (Again). To the right: Pass (Good). Only when the answer is shown, and not from the edges, where it means Back to Android. */
    private final class Swiper extends FrameLayout {
        private final TextView says = Ui.text(AnkiReview.this, "", 22, Ui.TEXT);
        private float x0, y0;
        private boolean may, on;
        private android.view.VelocityTracker fast;

        Swiper() { super(AnkiReview.this); }

        @Override public boolean onInterceptTouchEvent(android.view.MotionEvent e) {
            switch (e.getActionMasked()) {
                case android.view.MotionEvent.ACTION_DOWN:
                    x0 = e.getX(); y0 = e.getY(); on = false;
                    may = back && !busy && now != null && app.flag(SWIPE, true) && x0 > Ui.dp(getContext(), 28) && x0 < getWidth() - Ui.dp(getContext(), 28);
                    return false;
                case android.view.MotionEvent.ACTION_POINTER_DOWN: may = false; return false;
                case android.view.MotionEvent.ACTION_MOVE:
                    float dx = e.getX() - x0, dy = e.getY() - y0;
                    if (!may) return false;
                    if (Math.abs(dy) > Ui.dp(getContext(), 24) && Math.abs(dy) > Math.abs(dx)) { may = false; return false; }          // reading on
                    if (Math.abs(dx) < Ui.dp(getContext(), 24) || Math.abs(dx) < 2 * Math.abs(dy)) return false;
                    if (web.canScrollHorizontally(dx < 0 ? 1 : -1)) { may = false; return false; }                                       // a wide table is moved
                    x0 = e.getX();
                    fast = android.view.VelocityTracker.obtain();
                    on = true;
                    return true;
                default: return false;
            }
        }

        @android.annotation.SuppressLint("ClickableViewAccessibility")
        @Override public boolean onTouchEvent(android.view.MotionEvent e) {
            if (!on) {                                                                     // (beside the page: nothing below took the finger)
                if (e.getActionMasked() != android.view.MotionEvent.ACTION_DOWN) onInterceptTouchEvent(e);
                return may || on;
            }
            float dx = e.getX() - x0, w = Math.max(1, getWidth());
            fast.addMovement(e);
            switch (e.getActionMasked()) {
                case android.view.MotionEvent.ACTION_MOVE: pull(dx, w); return true;
                case android.view.MotionEvent.ACTION_UP:
                    fast.computeCurrentVelocity(1000);
                    float v = fast.getXVelocity();
                    boolean go = Math.abs(dx) > w * 0.32f || Math.abs(dx) > w * 0.12f && Math.abs(v) > Ui.dp(getContext(), 900) && v * dx > 0;
                    end();
                    if (go && back && !busy && now != null) { web.animate().translationX(dx < 0 ? -w : w).setStartDelay(0).setDuration(140).start(); answer(dx < 0 ? 1 : 3); }
                    else web.animate().translationX(0).setStartDelay(0).setDuration(160).start();
                    return true;
                case android.view.MotionEvent.ACTION_CANCEL: end(); web.animate().translationX(0).setStartDelay(0).setDuration(160).start(); return true;
                default: return true;
            }
        }

        private void end() { on = false; if (fast != null) fast.recycle(); fast = null; removeView(says); }

        private void pull(float dx, float w) {
            web.setTranslationX(dx);
            boolean two = app.prefs().getBoolean(TWO, false), left = dx < 0;
            int c = left ? 0xFFE5534B : 0xFF3FB950;
            says.setText(left ? two ? "Fail" : "Again" : two ? "Pass" : "Good");
            says.setTypeface(Ui.bold());
            says.setTextColor(Ui.mix(c, Ui.TEXT, 0.25f));
            says.setBackground(Ui.round(Ui.mix(Ui.BG, c, 0.25f), Ui.dp(getContext(), 14)));
            says.setPadding(Ui.dp(getContext(), 18), Ui.dp(getContext(), 9), Ui.dp(getContext(), 18), Ui.dp(getContext(), 9));
            says.setAlpha(Math.min(1f, Math.abs(dx) / (w * 0.32f)));
            if (says.getParent() == null) {
                FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
                p.topMargin = Ui.dp(getContext(), 24);
                addView(says, p);
            }
        }
    }

    // ---------------------------------------------------------------- short sessions
    private void newRound() { round = android.os.SystemClock.elapsedRealtime(); inRound = againInRound = 0; }

    private boolean roundOver() {
        int s = app.prefs().getInt(STOP, 0);
        return s > 0 && inRound >= s || s < 0 && inRound > 0 && android.os.SystemClock.elapsedRealtime() - round >= -s * 60_000L;
    }

    static String stop(int s) { return s == 0 ? "Off" : s > 0 ? s + " cards" : -s + " minutes"; }

    /** The round is over: what is left stays for later today. */
    private void pause() {
        busy = false;
        int left = 0;
        for (int x : n) left += x;
        long min = Math.max(1, Math.round((android.os.SystemClock.elapsedRealtime() - round) / 60000.0));
        message("Enough for now", inRound + (inRound == 1 ? " card" : " cards") + " in " + min + (min == 1 ? " minute" : " minutes") + (againInRound > 0 ? ", " + againInRound + " of them again" : "") + ". " + left + (left == 1 ? " is" : " are") + " left for today.");
        Ui.add(foot, Ui.button(this, "Go on", v -> { clear(); newRound(); load(); }), 8);
        if (againInRound > 0) Ui.add(foot, Ui.button(this, "Cards you forget most", v -> HardCards.open(this, deckName)), 8);
        foot.addView(Ui.primary(this, "Done", v -> finish()));
    }

    /** Again, Hard, Good, Easy; or only Fail and Pass, which are Again and Good for Anki. */
    private LinearLayout marks() {
        LinearLayout r = Ui.row(this);
        boolean two = app.prefs().getBoolean(TWO, false);
        int[] colour = {0xFFE5534B, 0xFFE5A03B, 0xFF3FB950, 0xFF3584E4};
        for (int i = 0; i < 4; i += two ? 2 : 1) {
            int how = i + 1;
            String name = two ? i == 0 ? "Fail" : "Pass" : NAMES[i];
            LinearLayout b = Ui.col(this);
            b.setGravity(Gravity.CENTER);
            b.setMinimumHeight(Ui.dp(this, 58));
            b.setBackground(Ui.press(Ui.mix(Ui.CARD, colour[i], 0.22f), 0, Ui.dp(this, 14)));
            TextView t = Ui.text(this, name, 15, Ui.TEXT), w = Ui.text(this, i < now.when.length ? now.when[i] : "", 12, Ui.DIM);
            t.setTypeface(Ui.medium());
            b.addView(t);
            b.addView(w);
            for (TextView x : new TextView[]{t, w}) { x.setGravity(Gravity.CENTER); x.setSingleLine(true); }
            b.setContentDescription(name + ", " + w.getText());
            b.setOnClickListener(v -> answer(how));
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            if (i > 0) p.leftMargin = Ui.dp(this, 8);
            r.addView(b, p);
        }
        return r;
    }

    private static String css(int c) { return String.format(Locale.ROOT, "#%06x", c & 0xFFFFFF); }

    private void answer(int how) {
        if (busy || now == null) return;
        busy = true;
        AnkiDroid.Turn t = now;
        long ms = android.os.SystemClock.elapsedRealtime() - since;
        int my = turn;
        ask(() -> {
            AnkiDroid.answer(this, t, how, ms);
            if (how == 1 && t.about != null) Hints.missed(app.lang(), CardParts.word(t.about, app.lang()));
            app.post(() -> { if (my != turn) return; done++; inRound++; if (how == 1) { again++; againInRound++; } load(); });
        });
    }

    private void away(String what, String say) {
        if (busy || now == null) return;
        busy = true;
        AnkiDroid.Turn t = now;
        int my = turn;
        ask(() -> { AnkiDroid.away(this, t, what); app.post(() -> { if (my != turn) return; Ui.toast(this, say); load(); }); });
    }

    // ---------------------------------------------------------------- the end, or what went wrong
    private void message(String head, String text) {
        turn++;
        quiet();
        web.setVisibility(View.INVISIBLE);
        now = null;
        for (int i = stage.getChildCount() - 1; i > 0; i--) stage.removeViewAt(i);
        LinearLayout l = Ui.col(this);
        l.setGravity(Gravity.CENTER);
        l.setPadding(Ui.dp(this, 28), 0, Ui.dp(this, 28), 0);
        TextView h = Ui.text(this, head, 24, Ui.TEXT), t = Ui.text(this, text, 15, Ui.DIM);
        h.setTypeface(Ui.bold());
        for (TextView x : new TextView[]{h, t}) { x.setGravity(Gravity.CENTER); Ui.add(l, x, 10); }
        stage.addView(l, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        foot.removeAllViews();
    }

    private void end() {
        counts.setText("");
        message(done > 0 ? "Done for today" : "Nothing is due", done > 0 ? done + (done == 1 ? " card" : " cards") + (again > 0 ? ", " + again + " of them again" : "") + "." + (deckName.isEmpty() ? "" : " " + deckName.replace("::", " › ") + " is clear.") : "AnkiDroid has no cards for today.");
        if (done > 0) Ui.add(foot, Ui.button(this, "Sync AnkiDroid", v -> AnkiDroid.sync(this)), 8);
        Ui.add(foot, Ui.button(this, "Cards you forget most", v -> HardCards.open(this, deckName)), 8);
        Ui.add(foot, Ui.button(this, "Another deck", v -> decks(true)), 8);
        foot.addView(Ui.primary(this, "Done", v -> finish()));
    }

    private void failed(String why) {
        busy = false;
        message("That did not work", why);
        Ui.add(foot, Ui.button(this, "Open AnkiDroid", v -> AnkiDroid.openAnkiDroid(this)), 8);
        foot.addView(Ui.primary(this, "Try again", v -> { clear(); if (deck == 0) decks(false); else load(); }));
    }

    private void clear() { for (int i = stage.getChildCount() - 1; i > 0; i--) stage.removeViewAt(i); }

    // ---------------------------------------------------------------- the sound
    private void sound() { if (now != null) play(AnkiCard.sounds(now.question, now.answer, back, now.media), turn); }

    private void play(List<String> names, int my) {
        quiet();
        if (names.isEmpty()) return;
        app.bg(() -> {
            File f = AnkiMedia.get(names.get(0));
            app.post(() -> {
                if (my != turn) return;
                if (f == null) { counts.append("   the sound is on the PC"); return; }
                try {
                    MediaPlayer p = mp = new MediaPlayer();
                    p.setDataSource(f.getPath());
                    p.setOnCompletionListener(x -> { if (mp == p) { quiet(); play(new ArrayList<>(names.subList(1, names.size())), my); } });
                    p.prepare();
                    p.start();
                } catch (IOException | RuntimeException e) { quiet(); }
            });
        });
    }

    private void quiet() { MediaPlayer p = mp; mp = null; if (p != null) { try { p.stop(); } catch (RuntimeException ignored) { } p.release(); } }

    // ---------------------------------------------------------------- the rest
    /** What is selected on the card, or all of it, in Look up. */
    private void lookUp() {
        if (now == null) return;
        web.evaluateJavascript("(function(){var s=String(getSelection());return s||document.getElementById('qa').innerText})()", v -> {
            String s = "";
            try { s = String.valueOf(new org.json.JSONTokener(v).nextValue()); } catch (org.json.JSONException ignored) { }
            s = s.replaceAll("\\s+", " ").trim();
            if (!s.isEmpty()) Lookup.open(this, s.length() > 400 ? s.substring(0, 400) : s);
        });
    }

    private void menu() {
        Menu m = new Menu(this, "This card");
        if (now != null) {
            m.item(R.drawable.ic_mn_edit, "Fix this card", "Correct its texts; Anki gets the change", null, this::fix);
            m.item(R.drawable.ic_mn_clock, "Not today", "Bury: it comes back tomorrow", null, () -> away("buried", "It comes back tomorrow"));
            m.item(R.drawable.ic_pl_pause, "Suspend it", "It does not come any more until you unsuspend it in Anki", null, () -> away("suspended", "Suspended"));
            m.item(R.drawable.ic_rd_mark_o, "Flag it", "To find it in Anki later", null, () -> Ui.choose(this, "Flag", new String[]{"None", "Red", "Orange", "Green", "Blue", "Pink", "Turquoise", "Purple"}, -1, k -> { AnkiDroid.Turn t = now; ask(() -> { AnkiDroid.flag(this, t, k); app.post(() -> Ui.toast(this, k == 0 ? "No flag" : "Flagged")); }); }));
        }
        m.head("Reviews");
        m.toggle(R.drawable.ic_rd_listen, "Play the sound by itself", null, app.prefs().getBoolean("anki_autoplay", true), on -> app.prefs().edit().putBoolean("anki_autoplay", on).apply());
        m.toggle(R.drawable.ic_mn_check, "Only Fail and Pass", "Without Hard and Easy; for Anki they are Again and Good", app.prefs().getBoolean(TWO, false), on -> { app.prefs().edit().putBoolean(TWO, on).apply(); if (now != null && back && !busy) { foot.removeAllViews(); foot.addView(marks()); } });
        m.toggle(R.drawable.ic_q_covers, "Tap and swipe", "Tap: the answer. Then swipe left for " + (app.prefs().getBoolean(TWO, false) ? "Fail, right for Pass" : "Again, right for Good"), app.flag(SWIPE, true), on -> app.prefs().edit().putBoolean(SWIPE, on).apply());
        int stop = app.prefs().getInt(STOP, 0);
        m.item(R.drawable.ic_pl_speed, "Short sessions", "A pause after some cards or minutes", stop(stop), () -> {
            String[] names = new String[STOPS.length];
            int at = 0;
            for (int i = 0; i < names.length; i++) { names[i] = stop(STOPS[i]); if (STOPS[i] == stop) at = i; }
            Ui.choose(this, "Pause after", names, at, k -> { app.prefs().edit().putInt(STOP, STOPS[k]).apply(); newRound(); });
        });
        m.item(R.drawable.ic_nav_film, "Scenes of your cards", null, Scenes.on() ? "On" : "Off", () -> Scenes.settings(this));
        m.item(R.drawable.ic_q_chart, "Cards you forget most", "To practise in another way", null, () -> { quiet(); HardCards.open(this, deckName); });
        m.item(R.drawable.ic_mn_cards, "Another deck", null, null, () -> decks(true));
        m.item(R.drawable.ic_pl_replay, "Sync AnkiDroid", null, null, () -> AnkiDroid.sync(this));
        m.item(R.drawable.ic_q_screen, "Open AnkiDroid", null, null, () -> AnkiDroid.openAnkiDroid(this));
        m.item(R.drawable.ic_mn_help, "Guide to this page", null, null, () -> Guide.ask(this, getWindow().getDecorView(), "act:AnkiReview"));
        m.show();
    }
}
