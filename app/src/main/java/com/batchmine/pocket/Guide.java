package com.batchmine.pocket;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.os.Build;
import android.text.SpannableStringBuilder;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.Window;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.batchmine.pocket.core.GuideText;

import java.io.IOException;
import java.io.InputStream;
import java.lang.ref.WeakReference;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Guides (26 Dec 2026): each page, panel and menu explains itself in steps. A step lights a part of the page and says what it does; OK goes on, Back goes
 * back, "Skip guide" closes it. A guide opens by itself the first time its page is opened, and again from Settings → Guides or with the ? of the page.
 *
 * The texts are in assets/guides/*.txt, one file per part of the app; core/GuideText.java says how they are written. A new page needs a guide there
 * (GuideTest fails without one). Where a page says that it is there: MainActivity.show(), Ui.sheet() (by its title), App (the other screens), and
 * Guide.on() for what is named after its content.
 */
final class Guide {
    private static final String SEEN = "guide_seen_", AUTO = "guide_auto";
    /** The guide shown before all others, and the page it stands on. */
    static final String FIRST = "around";

    // ---------------------------------------------------------------- the texts
    private static List<GuideText.Guide> all;

    static synchronized List<GuideText.Guide> all() {
        if (all != null) return all;
        List<GuideText.Guide> out = new ArrayList<>();
        try {
            android.content.res.AssetManager am = App.get().getAssets();
            String[] fs = am.list("guides");
            java.util.Arrays.sort(fs);
            for (String f : fs) try (InputStream in = am.open("guides/" + f)) {
                java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream();
                byte[] b = new byte[16384];
                for (int n; (n = in.read(b)) > 0; ) o.write(b, 0, n);
                out.addAll(GuideText.read(new String(o.toByteArray(), StandardCharsets.UTF_8)));
            }
        } catch (IOException | RuntimeException e) { App.get().report("The guides could not be read", e); }
        return all = out;
    }

    static GuideText.Guide get(String id) { for (GuideText.Guide g : all()) if (g.id.equals(id)) return g; return null; }

    private static GuideText.Guide forPage(String key) {
        for (GuideText.Guide g : all()) if (g.stands(key)) return g;
        return null;
    }

    static boolean has(String key) { return forPage(key) != null; }

    // ---------------------------------------------------------------- what was seen, and whether they open by themselves
    private static SharedPreferences sp() { return App.get().prefs(); }

    /** Off in the tests that are about something else. */
    static boolean auto() { return sp().getBoolean(AUTO, !"robolectric".equals(Build.FINGERPRINT)); }

    static void auto(boolean on) { sp().edit().putBoolean(AUTO, on).apply(); }

    static boolean seen(String id) { return sp().getBoolean(SEEN + id, false); }

    static void again() {
        SharedPreferences.Editor e = sp().edit();
        for (GuideText.Guide g : all()) e.remove(SEEN + g.id);
        e.putBoolean(AUTO, true).apply();
    }

    // ---------------------------------------------------------------- which page is there
    /** A screen that plays something: it is quiet while a guide is open. */
    interface Host { void guide(boolean open); }

    private static Guide now;                               // the open one
    private static String want = "";                        // asked for in Settings: it opens as soon as its page is there
    private static String resume = ""; private static int resumeAt;      // the phone was turned: go on where it was
    private static WeakReference<Activity> front = new WeakReference<>(null);
    private static final List<WeakReference<Dialog>> sheets = new ArrayList<>();

    static boolean isOpen() { return now != null; }

    /** A screen came to the front (App). */
    static void resumed(Activity a) {
        front = new WeakReference<>(a);
        if (!(a instanceof MainActivity)) page(a, a.getWindow(), "act:" + a.getClass().getSimpleName(), a instanceof Player ? 1500 : 700);
        if (!(a instanceof MainActivity)) back(a, a.getWindow(), "act:" + a.getClass().getSimpleName());
    }

    static void destroyed(Activity a) {
        if (now != null && now.a == a) { resume = now.g.id; resumeAt = now.at; now.close(false); }
    }

    /** A page of MainActivity was drawn. */
    static void page(MainActivity a, String key) { page(a, a.getWindow(), "page:" + key, 500); }

    /** A panel or dialog is open; KEY as in the texts ("sheet:Speed", "drill"). */
    static void on(Dialog d, String key) {
        if (d == null || d.getWindow() == null) return;
        Activity a = activity(d.getContext());
        if (a == null) return;
        sheets.removeIf(x -> x.get() == null || !x.get().isShowing() || x.get() == d);
        sheets.add(new WeakReference<>(d));
        View head = d.getWindow().getDecorView().findViewWithTag("sheethead");
        if (head instanceof LinearLayout && has(key) && head.findViewWithTag("guide") == null) {
            View q = button(a, key, () -> d.getWindow().getDecorView());
            q.setTag("guide");
            ((LinearLayout) head).addView(q, ((LinearLayout) head).getChildCount() - 1, new LinearLayout.LayoutParams(Ui.dp(a, 40), Ui.dp(a, 40)));
        }
        page(a, d.getWindow(), key, 500);
        back(a, d.getWindow(), key);
    }

    /** A panel that plays something. */
    static void on(Dialog d, String key, Host h) {
        if (d != null && d.getWindow() != null) d.getWindow().getDecorView().setTag(R.id.guide_host, h);
        on(d, key);
    }

    /** What lay over the page when its guide was due is closed: now it can open. */
    private static void back(Activity a, Window w, String key) {
        View v = w.getDecorView();
        if (!has(key) || v.getTag(R.id.guide) != null) return;
        v.setTag(R.id.guide, "page");
        v.getViewTreeObserver().addOnWindowFocusChangeListener(on -> { if (on && now == null && !Ui.gone(a)) page(a, w, key, 700); });
    }

    /** Names V for the way to a guide ("#word" in the texts): what the person sees on it is their own (a word, a title). Returns V. */
    static <T extends View> T spot(T v, String name) { v.setTag(R.id.guide, name); return v; }

    static Activity activity(Context c) {
        while (c instanceof android.content.ContextWrapper) {
            if (c instanceof Activity) return (Activity) c;
            c = ((android.content.ContextWrapper) c).getBaseContext();
        }
        return null;
    }

    /** What lies on top now: the last panel that is open, else the screen. */
    private static View top() {
        Activity a = front.get();
        for (int i = sheets.size() - 1; i >= 0; i--) {
            Dialog d = sheets.get(i).get();
            if (d != null && d.isShowing() && d.getWindow() != null && (a == null || activity(d.getContext()) == a)) return d.getWindow().getDecorView();       // (one of a screen behind this one does not count)
        }
        return a == null || a.getWindow() == null ? null : a.getWindow().getDecorView();
    }

    static View topForTest() { return top(); }

    private static void page(Activity a, Window w, String key, int wait) {
        if (want.isEmpty() && resume.isEmpty() && !auto()) return;
        GuideText.Guide g = forPage(key);
        if (g == null) return;
        if (g.id.equals("home") && !seen(FIRST) && !want.equals("home")) g = get(FIRST);     // the very first one: round the app
        if (g == null || !(g.id.equals(want) || g.id.equals(resume) || auto() && !seen(g.id))) return;
        look(a, w, g, key, wait, 8);
    }

    /** Opens G once the page stands still and nothing lies over it. */
    private static void look(Activity a, Window w, GuideText.Guide g, String key, int wait, int tries) {
        App.get().ui.postDelayed(() -> {
            View root = w.getDecorView();
            if (now != null || Ui.gone(a) || !root.isAttachedToWindow() || !root.isShown() || root != top()) return;
            if (a instanceof MainActivity && key.startsWith("page:") && !key.equals("page:" + ((MainActivity) a).pageKey())) return;       // already on another page
            if (Build.VERSION.SDK_INT >= 26 && a.isInPictureInPictureMode()) return;
            boolean asked = g.id.equals(want), on = g.id.equals(resume);
            if (!asked && !on && (!auto() || seen(g.id))) return;
            boolean ready = root.hasWindowFocus() || "robolectric".equals(Build.FINGERPRINT);
            if (!g.has.isEmpty() && find(root, g.has) == null) ready = false;                // its content is still on the way
            if (!ready) { if (tries > 0) look(a, w, g, key, 600, tries - 1); return; }
            int from = on ? resumeAt : 0;
            if (asked) want = "";
            resume = "";
            new Guide(a, root, g, from).show();
        }, wait);
    }

    // ---------------------------------------------------------------- from Settings, and the ? of a page
    /** The guide of the page that is open, or a word that there is none. */
    static void ask(Activity a, View root, String key) {
        GuideText.Guide g = forPage(key);
        if (now != null || g == null) return;
        new Guide(a, root, g, 0).show();
    }

    /** The ? that opens the guide of a page. */
    static View button(Context c, String key, java.util.function.Supplier<View> root) {
        android.widget.ImageView q = Ui.icon(c, R.drawable.ic_mn_help, 20, Ui.DIM);
        int p = Ui.dp(c, 10);
        q.setPadding(p, p, p, p);
        q.setContentDescription("Guide to this page");
        q.setBackground(Ui.press(0x00000000, 0, Ui.dp(c, 99)));
        q.setOnClickListener(v -> { Activity a = activity(c); if (a != null) ask(a, root.get(), key); });
        return q;
    }

    /** Goes to the page of G (a book, a video, a panel is opened where it needs one) and starts it there; where that is not possible it is read here. */
    static void go(MainActivity a, GuideText.Guide g) {
        want = g.id;
        resume = "";
        List<String> path = g.path();
        if (path.isEmpty() || !a.guideTo(path.get(0), g)) { read(a, g); return; }
        tap(a, g, path, 1, 14);
    }

    /** Taps the next name of the way to G's page, as soon as it is there. */
    private static void tap(MainActivity main, GuideText.Guide g, List<String> path, int i, int tries) {
        App.get().ui.postDelayed(() -> {
            if (!g.id.equals(want)) return;                                         // open by now, or another one was asked for
            View root = top();
            if (i < path.size()) {
                boolean hold = path.get(i).startsWith("hold "), wait = path.get(i).startsWith("wait ");
                View v = root == null ? null : find(root, path.get(i).replaceFirst("^(hold|wait) ", ""));
                if (v != null) { bring(v); if (hold) hold(v); else if (!wait) tappable(v).performClick(); tap(main, g, path, i + 1, 14); return; }
            }
            if (tries > 0) { tap(main, g, path, i, tries - 1); return; }
            Activity a = front.get();
            read(a == null || Ui.gone(a) ? main : a, g);
        }, 350);
    }

    private static void hold(View v) {
        if (v.getParent() instanceof android.widget.ListView) {
            android.widget.ListView l = (android.widget.ListView) v.getParent();
            int i = l.getPositionForView(v);
            if (l.getOnItemLongClickListener() != null) l.getOnItemLongClickListener().onItemLongClick(l, v, i, l.getItemIdAtPosition(i));
        } else v.performLongClick();
    }

    /** G without its page: the steps as they are written, and the way to it. */
    static void read(Activity a, GuideText.Guide g) {
        want = "";
        if (now == null && !Ui.gone(a)) new Guide(a, null, g, 0).show();
    }

    /** The group "Guides" of the settings. */
    static void settings(MainActivity a, LinearLayout l) {
        LinearLayout g = Ui.group(a);
        Ui.switchRow(g, "Open each guide the first time", "A page explains itself step by step when you open it for the first time. OK goes on, Skip closes it.", auto(), (b, on) -> auto(on));
        Ui.pickRow(g, "Show them all again", "", v -> { again(); Ui.toast(a, "Each guide opens again the next time you open its page"); a.redraw(); });
        Ui.add(l, g, 0);
        l.addView(Ui.hint(a, "Tap a guide: Glossa goes to its page and starts it there. On a page, the ? at the top does the same. ✓ = you have seen it."));
        Map<String, LinearLayout> groups = new LinkedHashMap<>();
        for (GuideText.Guide x : all()) {
            if (!x.lang.isEmpty() && !x.lang.contains(App.get().lang())) continue;
            LinearLayout in = groups.get(x.group);
            if (in == null) {
                l.addView(Kit.sectionHead(a, x.group, null, null));
                groups.put(x.group, in = Ui.group(a));
                Ui.add(l, in, 12);
            }
            int n = 0;
            for (GuideText.Step s : x.steps) if (s.lang.isEmpty() || s.lang.contains(App.get().lang())) n++;
            Ui.srow(in, x.name, null, Ui.text(a, (seen(x.id) ? "✓  " : "") + n + (n == 1 ? " step" : " steps") + "  ›", 14, Ui.DIM), v -> go(a, x));
        }
    }

    // ---------------------------------------------------------------- one open guide
    private final Activity a;
    private final View root;                                 // the page it explains; null: it is only read
    private final GuideText.Guide g;
    private int at;                                          // the step, in steps()
    private Dialog d;
    private Shade shade;
    private LinearLayout card, body;
    private ScrollView scroll;
    private boolean list;                                    // the list of the steps is open
    private Object only;                                     // one line of the step was tapped: its control alone is lit
    private int[] safe = {0, 0, 0, 0};

    private Guide(Activity a, View root, GuideText.Guide g, int at) { this.a = a; this.root = root; this.g = g; this.at = at; }

    static Guide openForTest() { return now; }
    GuideText.Guide guide() { return g; }
    GuideText.Step step() { return steps().get(at); }
    int stepAt() { return at; }
    int count() { return steps().size(); }
    List<Rect> litForTest() { return shade.holes; }
    View cardForTest() { return card; }
    View rootForTest() { return root; }
    Dialog dialogForTest() { return d; }

    /** The steps that make sense now: those of this language, and of what the page has. */
    List<GuideText.Step> steps() {
        List<GuideText.Step> out = new ArrayList<>();
        for (GuideText.Step s : g.steps) {
            if (!s.lang.isEmpty() && !s.lang.contains(App.get().lang())) continue;
            if (root != null && !s.when.isEmpty() && find(root, s.when) == null) continue;
            out.add(s);
        }
        return out.isEmpty() ? g.steps : out;
    }

    private void show() {
        now = this;
        Host h = host();
        if (h != null) h.guide(true);
        d = new Dialog(a, android.R.style.Theme_Translucent_NoTitleBar) {
            @Override public void onBackPressed() { close(true); }
        };
        shade = new Shade(a);
        card = Ui.col(a);
        card.setBackground(Ui.round(Ui.mix(Ui.BG, Ui.TEXT, Ui.LIGHT ? 0.02f : 0.09f), Ui.dp(a, 24)));
        card.setElevation(Ui.dp(a, 8));
        card.setClickable(true);
        shade.addView(card, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM));
        d.setContentView(shade);
        Window w = d.getWindow();
        if (w != null) {
            w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
            w.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0));
            w.setStatusBarColor(0);
            w.setNavigationBarColor(0);
            w.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
            w.getDecorView().setSystemUiVisibility(a.getWindow().getDecorView().getSystemUiVisibility()
                    | View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
            if (Build.VERSION.SDK_INT >= 28) w.getAttributes().layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        }
        shade.setOnApplyWindowInsetsListener((v, in) -> {
            int[] s = {in.getSystemWindowInsetLeft(), in.getSystemWindowInsetTop(), in.getSystemWindowInsetRight(), in.getSystemWindowInsetBottom()};
            if (!java.util.Arrays.equals(s, safe)) { safe = s; shade.post(this::place); }
            return in;
        });
        d.setOnDismissListener(x -> close(true));
        try { d.show(); } catch (RuntimeException e) { now = null; return; }
        at = Math.min(at, steps().size() - 1);
        draw();
    }

    /** What plays under the guide: the panel it stands on, else the screen. */
    private Host host() {
        Object h = root == null ? null : root.getTag(R.id.guide_host);
        return h instanceof Host ? (Host) h : a instanceof Host ? (Host) a : null;
    }

    /** SEEN: it was read or skipped, and does not come by itself any more. */
    void close(boolean seen) {
        if (now != this) return;
        now = null;
        if (seen) sp().edit().putBoolean(SEEN + g.id, true).apply();
        d.setOnDismissListener(null);
        Ui.dismiss(d);
        Host h = host();
        if (h != null && !Ui.gone(a)) h.guide(false);
    }

    void next() { if (at + 1 >= steps().size()) { close(true); return; } at++; draw(); }

    void back() { if (at > 0) { at--; draw(); } }

    private void draw() { list = false; only = null; fill(); light(); }

    /** The card: which step, its text, what is lit, and the buttons. */
    private void fill() {
        List<GuideText.Step> ss = steps();
        GuideText.Step s = ss.get(at);
        card.removeAllViews();
        int p = Ui.dp(a, 20);
        LinearLayout head = Ui.row(a);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(p, Ui.dp(a, 8), Ui.dp(a, 8), 0);
        TextView nm = Ui.text(a, g.name, 13, Ui.DIM);
        nm.setSingleLine(true);
        nm.setEllipsize(android.text.TextUtils.TruncateAt.END);
        head.addView(nm, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView of = Ui.text(a, (at + 1) + " of " + ss.size() + (list ? "  ▴" : "  ▾"), 13, Ui.onTonal());
        of.setTypeface(Ui.medium());
        of.setGravity(Gravity.CENTER);
        of.setMinHeight(Ui.dp(a, 40));
        of.setPadding(Ui.dp(a, 12), 0, Ui.dp(a, 12), 0);
        of.setBackground(Ui.press(0x00000000, 0, Ui.dp(a, 99)));
        of.setContentDescription("Step " + (at + 1) + " of " + ss.size() + ". All steps");
        of.setOnClickListener(v -> { list = !list; fill(); place(); });
        head.addView(of);
        card.addView(head);
        body = Ui.col(a);
        body.setPadding(p, 0, p, Ui.dp(a, 4));
        scroll = Ui.scroll(a, body);
        scroll.setFillViewport(false);
        card.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        if (list) steps(ss); else says(s);
        LinearLayout foot = Ui.row(a);
        foot.setGravity(Gravity.CENTER_VERTICAL);
        foot.setPadding(Ui.dp(a, 8), Ui.dp(a, 6), Ui.dp(a, 12), Ui.dp(a, 12));
        View skip = Kit.textButton(a, a.getResources().getConfiguration().fontScale > 1.25f ? "Skip" : "Skip guide", "Skip guide", false, v -> close(true));
        skip.setBackground(Ui.press(0x00000000, 0, Ui.dp(a, 99)));
        if (at + 1 < ss.size()) foot.addView(skip);
        foot.addView(new View(a), new LinearLayout.LayoutParams(0, 1, 1f));
        if (at > 0) foot.addView(Kit.textButton(a, "Back", "The step before", false, v -> back()));
        LinearLayout.LayoutParams op = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        op.leftMargin = Ui.dp(a, 8);
        TextView ok = Kit.textButton(a, at + 1 < ss.size() ? "OK" : "Done", at + 1 < ss.size() ? "OK, the next step" : "Done", true, v -> next());
        ok.setMinWidth(Ui.dp(a, 88));
        foot.addView(ok, op);
        card.addView(foot);
    }

    private void says(GuideText.Step s) {
        TextView t = Ui.text(a, s.title, 19, Ui.TEXT);
        t.setTypeface(Ui.bold());
        t.setPadding(0, 0, 0, Ui.dp(a, 4));
        body.addView(t);
        if (root == null && at == 0 && !g.how().isEmpty()) para("Where it is: " + g.how(), Ui.onTonal());
        for (String x : s.text) para(x, Ui.TEXT);
        Map<String, GuideText.Line> lines = new LinkedHashMap<>();
        if (s.auto && root != null) for (GuideText.Line x : read(s)) lines.put(plain(x.name), x);
        for (GuideText.Line x : s.lines) {                          // what is written stands for what the row says itself
            String name = real(x.name);
            GuideText.Line own = lines.get(plain(name));
            lines.put(plain(name), x.says.startsWith("+") ? new GuideText.Line(x.name, ((own == null ? "" : own.says) + " " + x.says.substring(1).trim()).trim(), x.at) : x);
        }
        for (GuideText.Line x : lines.values()) {
            if (root != null && x.name.startsWith("?")) { if (find(root, target(x)) == null) continue; }          // "?Name": only when it is there
            line(x);
        }
        if (at == 0 && root != null) {
            LinearLayout r = Ui.row(a);
            r.setGravity(Gravity.CENTER_VERTICAL);
            r.setPadding(0, Ui.dp(a, 6), 0, 0);
            TextView no = Ui.text(a, "Don't open guides by themselves", 13, Ui.DIM);
            r.addView(no, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            android.widget.Switch sw = Ui.toggle(a, !auto(), (b, on) -> auto(!on));
            sw.setContentDescription("Don't open guides by themselves");
            r.addView(sw);
            r.setOnClickListener(v -> sw.toggle());
            body.addView(r);
        }
    }

    private void para(String x, int colour) {
        TextView t = Ui.text(a, x, 15, colour);
        t.setLineSpacing(0, 1.12f);
        t.setPadding(0, 0, 0, Ui.dp(a, 6));
        body.addView(t);
    }

    /** NAME as it stands on the page now, where the texts leave something open: "Make all * cards" is "Make all 3 cards". */
    String real(String name) {
        if (!name.contains("*") && !name.contains(" | ")) return name;
        String q = name.startsWith("?") ? "?" : "";
        if (root != null) for (String or : name.substring(q.length()).split("\\s+\\|\\s+")) for (int pass = 0; pass < 3; pass++) {
            View v = find(root, or, pass);
            if (v == null) continue;
            String s = v instanceof TextView ? ((TextView) v).getText().toString() : String.valueOf(v.getContentDescription()).split(": ")[0];
            return q + s.replace("\u00ad", "").replaceFirst("^[^\\p{L}\\p{N}]+(?=.*\\p{L})", "").trim();
        }
        return name.split("\\s+\\|\\s+")[0].replace("*", "…");
    }

    static String target(GuideText.Line x) { return x.at.isEmpty() ? x.name.replaceFirst("^\\?", "") : x.at; }

    /** One button or row and what it does; a tap shows where it is. */
    private void line(GuideText.Line x) {
        String name = real(x.name.replaceFirst("^\\?", ""));
        SpannableStringBuilder sb = new SpannableStringBuilder(name);
        sb.setSpan(new StyleSpan(android.graphics.Typeface.BOLD), 0, name.length(), 0);
        if (!x.says.isEmpty()) {
            int from = sb.length();
            sb.append("  ").append(x.says);
            sb.setSpan(new ForegroundColorSpan(Ui.mix(Ui.TEXT, Ui.BG, 0.22f)), from, sb.length(), 0);
        }
        TextView t = Ui.text(a, sb, 14.5f, Ui.TEXT);
        t.setLineSpacing(0, 1.1f);
        t.setPadding(Ui.dp(a, 10), Ui.dp(a, 6), Ui.dp(a, 10), Ui.dp(a, 6));
        boolean on = x == only;
        t.setBackground(Ui.press(on ? Ui.tonal() : 0x00000000, 0, Ui.dp(a, 10)));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        p.leftMargin = p.rightMargin = -Ui.dp(a, 10);
        if (root != null && !x.at.equals("-")) t.setOnClickListener(v -> {            // ("-": a movement of the finger, nothing to light)
            if (find(root, target(x)) == null) return;
            int y = scroll.getScrollY();
            only = only == x ? null : x;
            fill();
            light();
            scroll.post(() -> scroll.scrollTo(0, y));
        });
        body.addView(t, p);
    }

    private void steps(List<GuideText.Step> ss) {
        for (int i = 0; i < ss.size(); i++) {
            final int k = i;
            TextView t = Ui.text(a, (i + 1) + "  " + ss.get(i).title, 15, i == at ? Ui.onTonal() : Ui.TEXT);
            if (i == at) t.setTypeface(Ui.bold());
            t.setGravity(Gravity.CENTER_VERTICAL);
            t.setMinHeight(Ui.dp(a, 44));
            t.setPadding(Ui.dp(a, 10), Ui.dp(a, 6), Ui.dp(a, 10), Ui.dp(a, 6));
            t.setBackground(Ui.press(i == at ? Ui.tonal() : 0x00000000, 0, Ui.dp(a, 12)));
            t.setOnClickListener(v -> { at = k; draw(); });
            body.addView(t);
        }
    }

    // ---------------------------------------------------------------- what is lit
    /** Scrolls the page to the step's part, lights it and puts the card where there is room. */
    private void light() {
        shade.holes = Collections.emptyList();
        if (root != null) {
            List<View[]> vs = parts();
            if (!vs.isEmpty()) bring(vs.get(0)[0]);
        }
        place();
        shade.post(this::place);                              // once the page has moved and the card is measured
    }

    private List<View[]> parts() {
        GuideText.Step s = steps().get(at);
        return parts(root, only instanceof GuideText.Line ? target((GuideText.Line) only) : s.at);
    }

    private void place() {
        if (now != this) return;
        int[] o = new int[2];
        shade.getLocationOnScreen(o);
        List<Rect> holes = new ArrayList<>();
        int W = shade.getWidth(), H = shade.getHeight(), gap = Ui.dp(a, 6);
        if (W == 0 || H == 0) return;
        Rect whole = null;
        if (root != null) for (View[] v : parts()) {
            Rect r = null;
            for (View x : v) { Rect y = seen(x); if (y == null && r != null) y = seen(aside(x)); if (y == null) continue; if (r == null) r = y; else r.union(y); }
            if (r == null) continue;
            r.offset(-o[0], -o[1]);
            r.inset(-gap, -gap);
            if (!r.intersect(2, 2, W - 2, H - 2)) continue;
            holes.add(r);
            if (whole == null) whole = new Rect(r); else whole.union(r);
        }
        shade.holes = holes;
        int m = Ui.dp(a, 10), top = safe[1] + m, bottom = H - safe[3] - m, wide = Math.min(W - safe[0] - safe[2] - 2 * m, Ui.dp(a, 480));
        int above = whole == null ? 0 : whole.top - m - top, below = whole == null ? bottom - top : bottom - whole.bottom - m;
        card.measure(View.MeasureSpec.makeMeasureSpec(wide, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        int need = card.getMeasuredHeight(), least = (int) (H * 0.42f);
        boolean up = above > below && below < need;
        int room = Math.min(bottom - top, Math.max(Math.max(least, Math.min(need, (int) (H * 0.6f))), up ? above : below));
        FrameLayout.LayoutParams p = (FrameLayout.LayoutParams) card.getLayoutParams();
        int high = Math.min(need, room), y;
        if (whole == null) y = root == null ? (H - high) / 2 : bottom - high;
        else if (up) y = Math.max(top, Math.min(whole.top - m - high, bottom - high));
        else y = Math.max(top, Math.min(whole.bottom + m, bottom - high));
        int x = whole != null && W > 2 * wide && whole.centerX() > W / 2 ? W - safe[2] - m - wide : safe[0] + (W - safe[0] - safe[2] - wide) / 2;       // wide screens: at the side of what is lit
        if (whole != null && W > 2 * wide && whole.width() < W - wide - 3 * m && (whole.height() > H / 2 || Math.max(above, below) < need)) { x = whole.left > wide + 2 * m ? whole.left - wide - m : whole.right + m; y = Math.max(top, Math.min(whole.top, bottom - high)); if (x + wide > W - m) x = W - m - wide; }
        if (p.width != wide || p.height != high || p.topMargin != y || p.leftMargin != x || p.gravity != (Gravity.TOP | Gravity.LEFT)) {
            p.gravity = Gravity.TOP | Gravity.LEFT;
            p.width = wide; p.height = high; p.topMargin = y; p.leftMargin = x;
            card.setLayoutParams(p);
        }
        shade.invalidate();
    }

    /** The part of V that can be seen, on the screen; null: none of it. */
    private static Rect seen(View v) {
        Rect r = new Rect();
        if (!v.isShown() || !v.getLocalVisibleRect(r) || r.isEmpty()) return null;
        int[] o = new int[2];
        v.getLocationOnScreen(o);
        r.offset(o[0] - v.getScrollX(), o[1] - v.getScrollY());           // (a centred line of text is scrolled inside its own view)
        return r;
    }

    /** The row that is swiped sideways V is in: V itself is out of sight at its end. */
    private static View aside(View v) {
        for (ViewParent p = v.getParent(); p instanceof View; p = p.getParent()) if (p instanceof HorizontalScrollView) return (View) p;
        return v;
    }

    /** Scrolls what V is in so that V stands near the top (the card has room under it). */
    private static void bring(View v) {
        for (ViewParent p = v.getParent(); p instanceof View; p = p.getParent()) {
            View s = (View) p;
            boolean down = s instanceof ScrollView, side = s instanceof HorizontalScrollView;
            if (!down && !side) continue;
            Rect r = new Rect(0, 0, v.getWidth(), v.getHeight());
            r.offset(v.getScrollX(), v.getScrollY());                          // (as in seen)
            ((ViewGroup) s).offsetDescendantRectToMyCoords(v, r);
            if (down) s.scrollTo(0, Math.max(0, r.top - Ui.dp(v.getContext(), 14)));
            else if (r.left < s.getScrollX() || r.right > s.getScrollX() + s.getWidth()) s.scrollTo(Math.max(0, r.left - Ui.dp(v.getContext(), 24)), 0);
        }
    }

    /** Dims the page but for what the step is about. */
    private static final class Shade extends FrameLayout {
        List<Rect> holes = Collections.emptyList();
        private final Paint dim = new Paint(), ring = new Paint(Paint.ANTI_ALIAS_FLAG);

        Shade(Context c) {
            super(c);
            setWillNotDraw(false);
            dim.setColor(Color.argb(Ui.LIGHT ? 140 : 175, 0, 0, 0));
            dim.setAntiAlias(true);
            ring.setStyle(Paint.Style.STROKE);
            ring.setStrokeWidth(Ui.dp(c, 2));
            ring.setColor(Ui.ACCENT);
            setClickable(true);                                 // nothing under it gets a tap
        }

        @Override protected void onDraw(Canvas c) {
            float r = Ui.dp(getContext(), 14);
            Path p = new Path();
            for (Rect h : holes) { Path q = new Path(); q.addRoundRect(new RectF(h), r, r, Path.Direction.CW); p.op(q, Path.Op.UNION); }
            Path all = new Path();
            all.addRect(0, 0, getWidth(), getHeight(), Path.Direction.CW);
            all.op(p, Path.Op.DIFFERENCE);
            c.drawPath(all, dim);
            c.drawPath(p, ring);
        }
    }

    // ---------------------------------------------------------------- finding a part of the page by the name the person sees
    /** The parts AT names (see GuideText), each as the views it goes from and to. */
    static List<View[]> parts(View root, String at) {
        List<View[]> out = new ArrayList<>();
        for (String one : at.split("\\s+;\\s+")) {
            for (String or : one.split("\\s+\\|\\s+")) {
                String[] ab = or.trim().split("\\s+\\.\\.\\s+");
                if (ab[0].isEmpty()) continue;
                View from = find(root, ab[0]), to = ab.length > 1 ? find(root, ab[1]) : from;
                if (from == null) continue;
                if (to == null) to = from;
                String mark = ab[ab.length - 1];
                if (mark.endsWith("^")) to = from = box(from);
                if (mark.endsWith("+")) { View n = after(to); if (n != null) { from = ab.length > 1 ? from : block(from); to = n; } }
                out.add(new View[]{from, to});
                break;
            }
        }
        return out;
    }

    /** The view called NAME: its text or what is read aloud for it; "*" stands for anything, ".SeekBar" is a kind of view. */
    static View find(View root, String name) {
        String n = name.trim().replaceFirst("(?<=.)[\\^+]$", "").trim();
        if (n.isEmpty()) return null;
        for (String or : n.split("\\s+\\|\\s+")) for (int pass = 0; pass < 3; pass++) {
            View v = find(root, or, pass);
            if (v != null) return or.startsWith(".") ? v : tappable(v);
        }
        return null;
    }

    static String plain(String s) { return s.replace("\u00ad", "").replaceAll("\\s+", " ").trim().replaceFirst("^[^\\p{L}\\p{N}]+(?=.*\\p{L})", "").replaceFirst("[\\s…›:▾]+$", "").toLowerCase(java.util.Locale.ROOT); }

    private static boolean is(CharSequence has, String name, int pass) {
        if (has == null || has.length() == 0) return false;
        String s = has.toString();
        if (name.contains("*")) return pass < 2 && (pass == 0 ? s.replace("\u00ad", "") : s.replaceFirst("^[^\\p{L}\\p{N}]+", "")).matches("(?s)" + java.util.regex.Pattern.quote(name).replace("*", "\\E.*\\Q"));
        if (pass == 0) return s.equals(name);
        return pass == 1 ? plain(s).equals(plain(name)) : plain(s).startsWith(plain(name) + ": ");
    }

    private static View find(View v, String name, int pass) {
        if (v.getVisibility() != View.VISIBLE) return null;
        if (name.startsWith(".")) { if (v.getClass().getSimpleName().equals(name.substring(1)) && v.getWidth() > 0) return v; }
        else if (name.startsWith("#")) { if (name.substring(1).equals(v.getTag(R.id.guide))) return v; }
        else if (is(v.getContentDescription(), name, pass) || v instanceof TextView && (is(((TextView) v).getText(), name, pass) || v instanceof EditText && is(((EditText) v).getHint(), name, pass))) return v;
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) { View f = find(((ViewGroup) v).getChildAt(i), name, pass); if (f != null) return f; }
        return null;
    }

    /** The button or row V is written on (V itself when it is not on one). */
    private static View tappable(View v) {
        if (v.hasOnClickListeners() || v instanceof EditText) return v;
        View x = v;
        for (int i = 0; i < 4 && x.getParent() instanceof View; i++) {
            x = (View) x.getParent();
            if (x.hasOnClickListeners()) return x.getHeight() <= Math.max(Ui.dp(x.getContext(), 260), 4 * v.getHeight()) ? x : v;
        }
        return v;
    }

    /** V as one of the blocks under each other on its page. */
    private static View block(View v) {
        while (v.getParent() instanceof View) {
            View p = (View) v.getParent();
            if (p instanceof LinearLayout && ((LinearLayout) p).getOrientation() == LinearLayout.VERTICAL && ((LinearLayout) p).getChildCount() > 1 && next(p, v) != null) return v;
            if (p instanceof ScrollView) return v;
            v = p;
        }
        return v;
    }

    private static View next(View p, View v) {
        ViewGroup g = (ViewGroup) p;
        for (int i = g.indexOfChild(v) + 1; i < g.getChildCount(); i++) { View n = g.getChildAt(i); if (n.getVisibility() == View.VISIBLE && n.getHeight() > Ui.dp(v.getContext(), 8)) return n; }
        return null;
    }

    /** What stands under V's block. */
    private static View after(View v) { View b = block(v); return b.getParent() instanceof ViewGroup ? next((View) b.getParent(), b) : null; }

    /** The card V is in. */
    private static View box(View v) {
        for (View x = v; x.getParent() instanceof View; x = (View) x.getParent()) {
            View p = (View) x.getParent();
            if (p.getBackground() != null && p instanceof ViewGroup && ((ViewGroup) p).getChildCount() > 1 || p.getParent() instanceof ScrollView) return p.getParent() instanceof ScrollView ? x : p;
        }
        return v;
    }

    /** The rows and buttons in the lit part, with what they say about themselves. */
    List<GuideText.Line> read(GuideText.Step s) {
        List<GuideText.Line> out = new ArrayList<>();
        for (View[] p : parts(root, s.at)) {
            boolean[] in = {false, false};
            collect(p[0] == p[1] ? p[0] : root, p[0], p[1], in, out);
        }
        return out;
    }

    private static void collect(View v, View from, View to, boolean[] in, List<GuideText.Line> out) {
        if (v.getVisibility() != View.VISIBLE || in[1]) return;
        if (v == from) in[0] = true;
        if (in[0]) {
            String said = String.valueOf(v.getContentDescription());
            if (v.getTag() instanceof String && ((String) v.getTag()).startsWith("row:")) {
                ViewGroup tx = (ViewGroup) v.getParent();
                String says = tx.getChildCount() > 1 && tx.getChildAt(1) instanceof TextView ? ((TextView) tx.getChildAt(1)).getText().toString() : "";
                out.add(new GuideText.Line(((TextView) v).getText().toString(), says.split("\n")[0], ""));
            } else if (v.hasOnClickListeners() && v.getContentDescription() != null && said.contains(": ")) {
                out.add(new GuideText.Line(said.substring(0, said.indexOf(": ")).replace("\u00ad", ""), sentence(said.substring(said.indexOf(": ") + 2)), ""));
            }
        }
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) collect(((ViewGroup) v).getChildAt(i), from, to, in, out);
        if (v == to) in[1] = true;
    }

    private static String sentence(String s) { s = Character.toUpperCase(s.charAt(0)) + s.substring(1); return s.matches(".*[.!?…)]") ? s : s + "."; }
}
