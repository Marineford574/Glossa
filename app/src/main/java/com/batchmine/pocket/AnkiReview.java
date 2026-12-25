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
import com.batchmine.pocket.core.Lang;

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
        stage = new FrameLayout(this);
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
    @Override protected void onDestroy() { turn++; quiet(); anki.shutdown(); if (web != null) web.destroy(); Today.askAgain(); super.onDestroy(); }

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
                if ("glossa".equals(u.getScheme()) && "play".equals(u.getHost())) { List<String> one = new ArrayList<>(); one.add(u.getLastPathSegment()); play(one, turn); }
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
            if (ts.size() > 1) app.bg(() -> { for (String m : ts.get(1).media) AnkiMedia.get(m); });
            app.post(() -> {
                if (my != turn || isFinishing()) return;
                busy = false;
                n = left;
                if (ts.isEmpty()) { now = null; end(); return; }
                now = ts.get(0);
                back = false;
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

    private void draw() {
        turn++;
        quiet();
        clear();
        counts.setText(numbers(n));
        counts.setContentDescription(n[2] + " new, " + n[0] + " learning, " + n[1] + " reviews left");
        web.setVisibility(View.VISIBLE);
        web.loadDataWithBaseURL(AnkiCard.BASE, AnkiCard.page(now.question, now.answer, now.css, back, now.media, now.ord, !Ui.LIGHT, css(Ui.BG), css(Ui.TEXT)), "text/html", "utf-8", null);
        foot.removeAllViews();
        if (!back) foot.addView(Ui.primary(this, "Show the answer", v -> { if (!busy && now != null && !back) { back = true; draw(); } }));
        else foot.addView(marks());
        if (app.prefs().getBoolean("anki_autoplay", true)) sound();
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
            app.post(() -> { if (my != turn) return; done++; if (how == 1) again++; load(); });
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
            m.item(R.drawable.ic_mn_clock, "Not today", "Bury: it comes back tomorrow", null, () -> away("buried", "It comes back tomorrow"));
            m.item(R.drawable.ic_pl_pause, "Suspend it", "It does not come any more until you unsuspend it in Anki", null, () -> away("suspended", "Suspended"));
            m.item(R.drawable.ic_rd_mark_o, "Flag it", "To find it in Anki later", null, () -> Ui.choose(this, "Flag", new String[]{"None", "Red", "Orange", "Green", "Blue", "Pink", "Turquoise", "Purple"}, -1, k -> { AnkiDroid.Turn t = now; ask(() -> { AnkiDroid.flag(this, t, k); app.post(() -> Ui.toast(this, k == 0 ? "No flag" : "Flagged")); }); }));
        }
        m.head("Reviews");
        m.toggle(R.drawable.ic_rd_listen, "Play the sound by itself", null, app.prefs().getBoolean("anki_autoplay", true), on -> app.prefs().edit().putBoolean("anki_autoplay", on).apply());
        m.toggle(R.drawable.ic_mn_check, "Only Fail and Pass", "Without Hard and Easy; for Anki they are Again and Good", app.prefs().getBoolean(TWO, false), on -> { app.prefs().edit().putBoolean(TWO, on).apply(); if (now != null && back && !busy) { foot.removeAllViews(); foot.addView(marks()); } });
        m.item(R.drawable.ic_mn_cards, "Another deck", null, null, () -> decks(true));
        m.item(R.drawable.ic_pl_replay, "Sync AnkiDroid", null, null, () -> AnkiDroid.sync(this));
        m.item(R.drawable.ic_q_screen, "Open AnkiDroid", null, null, () -> AnkiDroid.openAnkiDroid(this));
        m.show();
    }
}
