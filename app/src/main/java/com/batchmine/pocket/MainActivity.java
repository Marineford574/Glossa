package com.batchmine.pocket;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import com.batchmine.pocket.core.Book;
import com.batchmine.pocket.core.BookFile;
import com.batchmine.pocket.core.Dict;
import com.batchmine.pocket.core.Json;
import com.batchmine.pocket.core.Lang;
import com.batchmine.pocket.core.PcLink;
import com.batchmine.pocket.core.Shows;
import com.batchmine.pocket.core.SubLang;
import com.batchmine.pocket.core.WordStore;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** The main screen: Home (continue, shelves), Books, Videos, Words and Settings, with the language and the sync button on top. */
public final class MainActivity extends Activity {
    static final int REQ_BOOK = 1, REQ_VIDEO = 2, REQ_DICT = 3, REQ_PHOTO = 4, REQ_VFOLDER = 5, REQ_BFOLDER = 6, REQ_BACKUP = 11, REQ_RESTORE = 12, REQ_DICTCC = 13, REQ_SCAN = 14, REQ_QR = 15, REQ_SNAP = 16, REQ_ABFOLDER = 17, REQ_READERA = 18, REQ_REFOLDER = 19;
    private App app;
    private FrameLayout body;
    private TextView status, pageTitle;
    private Langs.Button langBtn;
    private FrameLayout whole;                                // everything, with the picture of Home behind it
    private boolean washed;                                   // the backdrop is only a colour: the bar on it keeps the theme's letters
    private Runnable follows;                                 // paints the top again for where the page is
    private View backdrop;                                    // the picture that fills the top of Home ("Picture"), else null
    private boolean onPicture;                                // the bar at the top stands on it now
    private android.widget.ImageView find, guideBtn;
    private String tab = "home";

    static boolean syncing() { return Sync.busy(); }
    private final List<View> tabs = new ArrayList<>();
    private TextView syncBtn;
    private PcBar pcBar;                                      // what plays on the PC, above the tabs
    private android.widget.ImageView gear;
    private String before = "home";
    private String openShow, openPc, openPod, openBookId, openList, openMore, tagFilter = "";                       // a series page / a book page is open inside its tab                             // the tab to go back to from Settings

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        app = App.get();
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        Ui.bars(this);
        LinearLayout root = Ui.col(this);
        int p = Ui.dp(this, 12);
        // top bar: the page's title, then language, sync and settings; one quiet line about the page under it
        LinearLayout top = Ui.row(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(Ui.dp(this, 16), Ui.dp(this, 6), Ui.dp(this, 4), 0);
        Extras.register();
        Sync.look = look;
        Night.schedule(this);
        pageTitle = Ui.text(this, "Read", 26, Ui.TEXT);                         // (21 Dec 2026) the title shares the row with the actions: more room for the page
        pageTitle.setTypeface(Ui.bold());
        pageTitle.setSingleLine(true);
        pageTitle.setEllipsize(android.text.TextUtils.TruncateAt.END);
        top.addView(pageTitle, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        langBtn = new Langs.Button(this, this::toLang, this::pickLang);           // flag and name: tap = the sheet, swipe = the next one, hold = the one before
        top.addView(langBtn, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, Ui.dp(this, 40)));
        syncBtn = Ui.text(this, "Sync", 13, Ui.DIM);                            // whether the PC answers: a green dot or an empty ring; a tap tells more and syncs
        syncBtn.setGravity(Gravity.CENTER);
        syncBtn.setSingleLine(true);
        syncBtn.setPadding(Ui.dp(this, 12), 0, Ui.dp(this, 12), 0);
        syncBtn.setBackground(Ui.press(0x00000000, 0, Ui.dp(this, 99)));
        syncBtn.setOnClickListener(v -> pcSheet());
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, Ui.dp(this, 40));
        slp.leftMargin = Ui.dp(this, 4);
        top.addView(syncBtn, slp);
        find = Ui.icon(this, R.drawable.ic_mn_search, 24, Ui.DIM);        // one search for everything
        find.setContentDescription("Search");
        int fp = Ui.dp(this, 8);
        find.setPadding(fp, fp, fp, fp);
        find.setOnClickListener(v -> Finder.open(this));
        top.addView(find, new LinearLayout.LayoutParams(Ui.dp(this, 40), Ui.dp(this, 40)));
        gear = Ui.icon(this, R.drawable.ic_nav_gear, 24, Ui.DIM);               // Settings is not a tab: a round icon button in the corner
        gear.setContentDescription("Settings");
        int gp = Ui.dp(this, 8);
        gear.setPadding(gp, gp, gp, gp);
        gear.setOnClickListener(v -> openSettings());
        top.addView(gear, new LinearLayout.LayoutParams(Ui.dp(this, 40), Ui.dp(this, 40)));
        root.addView(top);
        status = Ui.text(this, "", 13, Ui.DIM);
        status.setPadding(Ui.dp(this, 16), 0, Ui.dp(this, 8), 0);
        status.setSingleLine(true);
        status.setEllipsize(android.text.TextUtils.TruncateAt.END);
        LinearLayout under = Ui.row(this);                                      // the ? for the guide of the page stands at the end of the quiet line
        under.setGravity(Gravity.CENTER_VERTICAL);
        under.setPadding(0, 0, Ui.dp(this, 4), Ui.dp(this, 6));
        under.addView(status, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        android.widget.ImageView q = (android.widget.ImageView) Guide.button(this, "", () -> getWindow().getDecorView());
        guideBtn = q;
        q.setOnClickListener(v -> Guide.ask(this, getWindow().getDecorView(), "page:" + pageKey()));
        under.addView(q, new LinearLayout.LayoutParams(Ui.dp(this, 40), Ui.dp(this, 40)));
        root.addView(under);
        body = new FrameLayout(this);
        root.addView(body, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        // bottom bar: the PC side-menu icons (ICON.home / film / book / letters in mine_gui.js) with their names under them
        LinearLayout bar = Guide.spot(Ui.row(this), "tabs");
        bar.setBackgroundColor(Ui.mix(Ui.BG, Ui.CARD, 0.65f));                 // the bottom bar: a step off the page, no line over it
        // five tabs, named as on the PC: Home first, then Read, Watch, Listen (27 Dec 2026), Words; the app opens on Home
        int[] icons = {R.drawable.ic_nav_home, R.drawable.ic_nav_book, R.drawable.ic_nav_film, R.drawable.ic_rd_listen, R.drawable.ic_nav_letters};
        String[][] names = {{"home", "Home"}, {"books", "Read"}, {"videos", "Watch"}, {"pods", "Listen"}, {"words", "Words"}};
        for (int k = 0; k < names.length; k++) {
            String[] t = names[k];
            LinearLayout v = Ui.col(this);
            v.setGravity(Gravity.CENTER);
            v.setPadding(0, Ui.dp(this, 12), 0, Ui.dp(this, 14));
            v.setTag(t[0]);
            v.setContentDescription(t[1]);
            android.widget.ImageView ic = Ui.icon(this, icons[k], 24, Ui.DIM);
            LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(Ui.dp(this, 64), Ui.dp(this, 32));     // Material 3 navigation bar: a 64 × 32 pill
            ic.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 4));
            v.addView(ic, ilp);
            TextView lb = Ui.text(this, t[1], 12, Ui.DIM);
            lb.setGravity(Gravity.CENTER);
            lb.setPadding(0, Ui.dp(this, 4), 0, 0);
            v.addView(lb);
            v.setOnClickListener(x -> {
                String to = t[0];
                if (to.equals(tab)) { openShow = null; openPc = null; openPod = null; openBookId = null; openList = null; openMore = null; }                 // the tab again: back to its list
                if ("settings".equals(t[0])) settingsSec = "";
                tab = to; show();
                x.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);
            });
            bar.addView(v, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            tabs.add(Guide.spot(v, t[0]));
        }
        pcBar = new PcBar(this);
        pcBar.changed = this::pcChanged;
        root.addView(pcBar.view);
        root.addView(bar);
        whole = new FrameLayout(this);
        whole.setBackground(Ui.page());                                         // a hint of the theme's colour at the top of every page
        Ui.statusBar(this, Ui.pageTop(), Ui.LIGHT);
        XmasFx snow = XmasFx.snow(this), lights = XmasFx.lights(this);         // the Christmas themes: snow behind what is on the page, lights over it
        if (snow != null) whole.addView(snow);
        whole.addView(root);
        if (lights != null) whole.addView(lights);
        setContentView(whole);
        if (b != null) { tab = b.getString("tab", "home"); before = b.getString("before", "home"); }
        sharedText(getIntent());
        Shortcuts.set(this);
        File crash = new File(getFilesDir(), "crash.txt");
        if (crash.isFile()) {
            File seen = new File(getFilesDir(), "crash-seen.txt");
            seen.delete();
            crash.renameTo(seen);
            problemReport("Something went wrong last time", seen);
        }
    }

    /** Swipe between the tabs (8 Dec 2026): a long, flat, quick sideways swipe on a tab's own list goes to the tab beside it.
     *  Not inside a show or a book page (Back is there), and not when the swipe starts on a sideways-scrolling row. */
    private float swX, swY; private long swT; private boolean swOk;
    @Override public boolean dispatchTouchEvent(android.view.MotionEvent e) {
        if (e.getActionMasked() == android.view.MotionEvent.ACTION_DOWN) {
            Motion.touch(body, e.getRawX(), e.getRawY());
            swX = e.getRawX(); swY = e.getRawY(); swT = e.getEventTime();
            swOk = app.prefs().getBoolean("swipe_tabs", true) && openShow == null && openPc == null && openPod == null && openBookId == null && openMore == null && !"settings".equals(tab) && !inSideScroll(body, swX, swY);
        } else if (e.getActionMasked() == android.view.MotionEvent.ACTION_UP && swOk) {
            float dx = e.getRawX() - swX, dy = e.getRawY() - swY;
            long dt = e.getEventTime() - swT;
            if (Math.abs(dx) > Ui.dp(this, 110) && Math.abs(dy) < Math.abs(dx) * 0.4f && dt < 600) {
                String[] order = {"home", "books", "videos", "pods", "words"};
                int at = java.util.Arrays.asList(order).indexOf(tab);
                int to = at + (dx < 0 ? 1 : -1);
                if (at >= 0 && to >= 0 && to < order.length) {
                    tab = order[to]; show();
                    android.view.MotionEvent c = android.view.MotionEvent.obtain(e); c.setAction(android.view.MotionEvent.ACTION_CANCEL);
                    super.dispatchTouchEvent(c); c.recycle();
                    return true;
                }
            }
        }
        return super.dispatchTouchEvent(e);
    }

    private static boolean inSideScroll(View v, float x, float y) {
        if (v == null || v.getVisibility() != View.VISIBLE) return false;
        int[] at = new int[2]; v.getLocationOnScreen(at);
        if (x < at[0] || y < at[1] || x > at[0] + v.getWidth() || y > at[1] + v.getHeight()) return false;
        if (v instanceof android.widget.HorizontalScrollView || v instanceof android.widget.SeekBar || (v.canScrollHorizontally(1) || v.canScrollHorizontally(-1))) return true;
        if (v instanceof ViewGroup) { ViewGroup g = (ViewGroup) v; for (int i = 0; i < g.getChildCount(); i++) if (inSideScroll(g.getChildAt(i), x, y)) return true; }
        return false;
    }

    @Override protected void onNewIntent(Intent i) { super.onNewIntent(i); setIntent(i); sharedText(i); }

    /** Text sent here from another app (selected text → Glossa, or Share): its first word is looked up, the text is the sentence. */
    private void sharedText(Intent i) {
        if (i == null) return;
        String open = i.getStringExtra("open");
        if (open != null) { i.removeExtra("open"); body.post(() -> fromWidget(open)); return; }
        CharSequence t = null;
        Uri file = Intent.ACTION_VIEW.equals(i.getAction()) ? i.getData() : Intent.ACTION_SEND.equals(i.getAction()) && !String.valueOf(i.getType()).startsWith("image/") && i.getCharSequenceExtra(Intent.EXTRA_TEXT) == null ? i.getParcelableExtra(Intent.EXTRA_STREAM) : null;
        if (file != null) {                                         // "Open with Glossa", or a file shared here
            String type = i.getType();
            i.setAction(Intent.ACTION_MAIN);
            body.post(() -> openFile(file, type));
            return;
        }
        if (Intent.ACTION_SEND.equals(i.getAction()) && i.getType() != null && i.getType().startsWith("image/")) {     // a shared screenshot / photo: the PC reads it
            Uri u = i.getParcelableExtra(Intent.EXTRA_STREAM);
            i.setAction(Intent.ACTION_MAIN);
            if (u == null) return;
            if (noReader()) return;
            body.post(() -> scanRead(u));
            return;
        }
        if (Intent.ACTION_PROCESS_TEXT.equals(i.getAction())) t = i.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT);
        else if (Intent.ACTION_SEND.equals(i.getAction())) t = i.getCharSequenceExtra(Intent.EXTRA_TEXT);
        i.setAction(Intent.ACTION_MAIN);                           // handled once
        if (t == null) return;
        String url = com.batchmine.pocket.core.Article.link(t.toString());
        if (url != null) {
            if (com.batchmine.pocket.core.Article.video(url)) askDownload(url); else body.post(() -> WebRead.ask(this, url));
            return;
        }
        String text = t.toString().trim().replaceAll("\\s+", " ");
        if (text.isEmpty()) return;
        if (text.length() > 2000) { String whole = t.toString(); body.post(() -> WebRead.text(this, whole)); return; }      // too long for one card: read like a book
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("[\\p{L}][\\p{L}'’-]*").matcher(text);
        if (!m.find()) return;
        Cards.Request r = new Cards.Request();
        r.lang = app.lang();
        r.kind = "text";
        r.sentence = text;
        r.title = "shared text";
        String w = m.group();
        body.post(() -> WordSheet.show(this, app.lang(), w, r, this::show));
    }

    /** A tap on the home screen widget: "b:<book>", "v:<file>" (a video or a podcast episode) or "lookup". */
    private void fromWidget(String open) {
        if (open.equals("lookup")) { Lookup.open(this, null); return; }
        if (open.equals("review")) { Review.open(this); return; }
        if (open.equals("ear")) { if (Ear.now != null) Ear.sheet(this); return; }
        if (open.equals("camera")) { snapText(); return; }
        if (open.equals("go")) {
            String last = Shortcuts.last();
            if (last.isEmpty()) Ui.toast(this, "Nothing begun yet"); else fromWidget(last);
            return;
        }
        String what = open.substring(open.indexOf(':') + 1);
        if (open.startsWith("tab:")) { tab = what; show(); return; }
        if (open.startsWith("pcseries:") || open.startsWith("podshow:")) {      // a new transcript: LANG:its series or podcast
            String l = what.substring(0, what.indexOf(':')), key = what.substring(l.length() + 1);
            if (!l.equals(app.lang())) {
                app.setLang(l);
                ReadLib.reset(); WatchLib.reset();
                setIntent(new Intent(getIntent()).putExtra("open", open));
                recreate();
            } else if (open.startsWith("pcseries:")) toPcSeries(key);
            else toPod(key);
            return;
        }
        if (open.startsWith("b:")) {
            if (new File(app.dir("books"), what + ".json").isFile()) startActivity(new Intent(this, Reader.class).putExtra("id", what));
            return;
        }
        for (PcPods.Show s : pods()) for (PcPods.Ep e : s.eps) if (e.here != null && e.here.getName().equals(what)) { PcPods.play(this, e, -1); return; }
        File f = new File(app.videoDir(), what);
        if (f.isFile()) openVideo(f);
    }

    /** The rotating Continue watching banner of Home (as the PC's, 8 Dec 2026): up to four videos you are in the middle of, one at a time,
     *  turning every 7 seconds (a tap on a dot turns to it; a tap on the picture plays it). One video: the plain big card. */
    private final java.util.Set<File> bannered = new java.util.HashSet<>();
    private Runnable bannerTurn;

    private View continueBanner(List<Object[]> recent) {
        android.content.SharedPreferences sp = app.prefs();
        bannered.clear();
        List<View> pages = new ArrayList<>();
        for (Object[] r : recent) {
            if (!"v".equals(r[1]) || pages.size() >= 4) continue;
            File f = (File) r[2];
            float at = sp.getFloat("vpos_" + f.getName(), 0), dur = sp.getFloat("vdur_" + f.getName(), 0);
            String ep = vepisode(f).replace("Season ", "S").replace(" · Episode ", " · Ep ");
            String sub = (ep.isEmpty() ? "" : ep + " · ") + (dur > 30 ? Ui.time(Math.max(0, dur - at)) + " left" : "at " + Ui.time(at));
            pages.add(Kit.heroWide(this, large(f, vtitle(f)), "Continue watching", vtitle(f), sub, dur > 30 ? at / dur : 0f, v -> openVideo(f)));
            bannered.add(f);
        }
        if (pages.size() < 2 || !sp.getBoolean("home_banner_turns", true)) { View one = pages.get(0); File f0 = bannered.iterator().next(); bannered.clear(); bannered.add(f0); return one; }
        LinearLayout box = Ui.col(this);
        FrameLayout stack = new FrameLayout(this);
        for (int k = 0; k < pages.size(); k++) { pages.get(k).setVisibility(k == 0 ? View.VISIBLE : View.INVISIBLE); stack.addView(pages.get(k)); }
        box.addView(stack);
        LinearLayout dots = Ui.row(this);
        dots.setGravity(Gravity.CENTER);
        int[] at = {0};
        Runnable[] paint = new Runnable[1];
        java.util.function.IntConsumer go = k -> {
            View from = pages.get(at[0]), to = pages.get(k);
            if (from != to) {
                from.animate().alpha(0f).setDuration(350).withEndAction(() -> { from.setVisibility(View.INVISIBLE); from.setAlpha(1f); }).start();
                to.setAlpha(0f); to.setVisibility(View.VISIBLE); to.animate().alpha(1f).setDuration(350).start();
            }
            at[0] = k; paint[0].run();
        };
        for (int k = 0; k < pages.size(); k++) {
            View d = new View(this);
            int kk = k;
            d.setOnClickListener(v -> go.accept(kk));
            LinearLayout.LayoutParams dl = new LinearLayout.LayoutParams(Ui.dp(this, 8), Ui.dp(this, 8));
            dl.setMargins(Ui.dp(this, 5), Ui.dp(this, 10), Ui.dp(this, 5), 0);
            dots.addView(d, dl);
        }
        paint[0] = () -> {
            for (int k = 0; k < dots.getChildCount(); k++) {
                View d = dots.getChildAt(k);
                d.setBackground(Ui.round(k == at[0] ? Ui.ACCENT : Ui.mix(Ui.CARD2, Ui.TEXT, 0.25f), Ui.dp(this, 4)));
                d.getLayoutParams().width = Ui.dp(this, k == at[0] ? 20 : 8);
            }
            dots.requestLayout();
        };
        paint[0].run();
        box.addView(dots);
        if (bannerTurn != null) body.removeCallbacks(bannerTurn);
        bannerTurn = new Runnable() {
            @Override public void run() {
                if (!stack.isAttachedToWindow()) return;
                go.accept((at[0] + 1) % pages.size());
                body.postDelayed(this, 7000);
            }
        };
        body.postDelayed(bannerTurn, 7000);
        return box;
    }

    /** A Reader document of the PC (an article it just made, a book) copied here and opened (8 Dec 2026). The PC may still be building it:
     *  asked again every 2 seconds for up to 90 seconds. */
    void fetchPcBook(String key, String lang) {
        PcLink pc = app.pc();
        if (pc == null || key.isEmpty()) return;
        Ui.toast(this, "Getting it from the PC…");
        Jobs.add(this, new Jobs.Job("book:" + key, "A text from the PC", Jobs.WAIT, j -> {
            String id = PcWork.book(j, key, lang).id;
            app.post(() -> {
                if (isFinishing() || isDestroyed()) return;
                Intent i = new Intent(this, Reader.class); i.putExtra("id", id); startActivity(i);
            });
        }));
    }

    /** To watch on the phone: a link on the list goes to the same download as a shared link. */
    void downloadLink(String url) { askDownload(url); }

    /** Something changed in a sheet (a word's state): the page is drawn again. */
    void changed() { show(); }

    /** The same for what comes by itself (an answer of the PC, a count): not while something is being typed, or the keyboard would go away. */
    void changedLater() {
        if (isFinishing() || body == null) return;
        if (getCurrentFocus() instanceof android.widget.EditText && ((android.widget.EditText) getCurrentFocus()).length() > 0) body.postDelayed(this::changedLater, 4000);
        else show();
    }

    /** A web address shared to the app: the PC downloads the video with yt-dlp, then the phone fetches it (and its subtitles, when there are some). */
    void askDownload(String url) {
        if (YtGet.can(url)) {                                       // (25 Dec 2026) the phone can do it by itself
            List<String> names = new ArrayList<>();
            List<Runnable> acts = new ArrayList<>();
            File have = YtGet.have(url);
            if (have != null) { names.add("▶  Play it: it is on the phone"); acts.add(() -> openVideo(have)); }
            else { names.add("↓  Download on the phone, with subtitles"); acts.add(() -> YtGet.get(this, url, app.lang(), "")); }
            if (app.pc() != null) {
                if (have == null) { names.add("↓  Download through the PC"); acts.add(() -> downloadFromLink(url, app.lang())); }
                names.add("Add to To watch"); acts.add(() -> addToWatch(url));
            }
            Ui.choose(this, "Video from YouTube", names.toArray(new String[0]), -1, k -> acts.get(k).run());
            return;
        }
        if (app.pc() == null) { Ui.toast(this, "Paste the PC link in Settings first: the PC downloads videos for the phone"); return; }
        Ui.dialog(this).setTitle("Get this video?")
                .setMessage(url + "\n\nThe PC downloads it (yt-dlp, up to 720p) and the phone copies it into the app, with subtitles in " + app.lang().toUpperCase(Locale.ROOT) + " when the site has them.")
                .setPositiveButton("Download", (d, w) -> downloadFromLink(url, app.lang()))
                .setNeutralButton("To watch", (d, w) -> addToWatch(url))
                .setNegativeButton("Cancel", null).show();
    }

    /** Later: onto the PC's To watch list (8 Dec 2026). */
    void addToWatch(String url) {
        Map<String, Object> b = new java.util.LinkedHashMap<>();
        b.put("lang", app.lang()); b.put("op", "add"); b.put("link", url);
        app.bg(() -> {
            try { app.pc().post("/api/pocket/towatch", b, 30000); app.post(() -> Ui.toast(this, "Added to To watch on the PC")); }
            catch (java.io.IOException e) { app.post(() -> Ui.toast(this, explain(e))); }
        });
    }

    boolean inReaders() { return "readers".equals(openMore) && "books".equals(tab); }

    /** Plays a video of the PC by its id; false when it is not in the PC's list. */
    boolean playPcId(String id) {
        for (PcVideos.Series s : pcSeries()) for (PcVideos.Item i : s.eps) if (i.id.equals(id)) { playPc(s, i); return true; }
        return false;
    }

    /** Opens the page of the PC's series with this id (its picture's). */
    void openSeriesOf(String sid) {
        for (PcVideos.Series s : pcSeries()) for (PcVideos.Item i : s.eps) if (i.sid.equals(sid)) { openPc = s.key; show(); return; }
    }

    void downloadFromLink(String url, String lg) { PcWork.download(this, url, lg); }

    /** Cards for the commonest of the 2500 kanji that the known words use at most twice (needs the KANJIDIC zip imported). */
    private void weakKanjiDialog() {
        android.widget.EditText nx = Ui.input(this, "20", "How many kanji");
        nx.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        Ui.dialog(this).setTitle("Cards for the weak kanji")
                .setMessage("The commonest of the 2500 kanji that your known words use at most twice. Needs the KANJIDIC dictionary (zip) imported in Settings. The cards use the Japanese card settings (AnkiDroid or the tray): the kanji is the word, its meanings the definition, known words that use it the sentence.")
                .setView(nx).setPositiveButton("Make cards", (d, w) -> {
                    int n;
                    try { n = Math.max(1, Math.min(200, Integer.parseInt(nx.getText().toString().trim()))); } catch (NumberFormatException e) { n = 20; }
                    final int count = n;
                    new Thread(() -> {
                        List<Map<String, Object>> rows = app.dicts.weakKanji(app.store("ja").knownWords(), 2, count);
                        runOnUiThread(() -> {
                            if (rows.isEmpty()) { Ui.toast(this, "No weak kanji found: import the KANJIDIC zip first (Settings → Dictionaries)"); return; }
                            Ui.toast(this, rows.size() + " kanji cards…");
                            makeKanjiCards(rows, 0);
                        });
                    }).start();
                }).setNegativeButton("Cancel", null).show();
    }

    private void makeKanjiCards(List<Map<String, Object>> rows, int i) {
        if (i >= rows.size()) { Ui.toast(this, "Kanji cards made"); return; }
        Map<String, Object> k = rows.get(i);
        Cards.Request r = new Cards.Request();
        r.lang = "ja"; r.kind = "text";
        r.word = Json.str(k.get("c"), ""); r.surface = r.word;
        StringBuilder ex = new StringBuilder();
        for (Object o : Json.arr(k.get("ex"))) ex.append(ex.length() > 0 ? "　" : "").append(Json.str(o, ""));
        r.sentence = ex.length() > 0 ? ex.toString() : r.word;
        for (Object o : Json.arr(k.get("m"))) r.glosses.add(Json.str(o, ""));
        r.ipa = (Json.str(k.get("on"), "") + "  " + Json.str(k.get("kun"), "")).trim();
        Cards.make(this, r, () -> makeKanjiCards(rows, i + 1));
    }

    /** The saved report of a crash, to copy and send. */
    private void problemReport(String title, File f) {
        String text;
        try { text = new String(java.nio.file.Files.readAllBytes(f.toPath()), java.nio.charset.StandardCharsets.UTF_8); }
        catch (IOException e) { Ui.toast(this, "No problem report saved"); return; }
        TextView t = Ui.text(this, text, 11, Ui.TEXT);
        t.setTextIsSelectable(true);
        t.setPadding(Ui.dp(this, 16), Ui.dp(this, 8), Ui.dp(this, 16), Ui.dp(this, 8));
        android.widget.ScrollView sv = new android.widget.ScrollView(this);
        sv.addView(t);
        Ui.dialog(this).setTitle(title).setView(sv)
                .setPositiveButton("Copy", (d, i) -> {
                    android.content.ClipboardManager cm = (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                    cm.setPrimaryClip(ClipData.newPlainText("Glossa Pocket problem report", text));
                    Ui.toast(this, "Copied: paste it to Claude");
                })
                .setNegativeButton("Close", null).show();
    }

    @Override protected void onPause() { super.onPause(); if (pcBar != null) pcBar.stop();
        Jobs.unlisten(jobs); if (body != null) body.removeCallbacks(autoSync); }

    private final Runnable look = this::recreate;                 // the PC has other colours now

    @Override protected void onDestroy() { if (Sync.look == look) Sync.look = null; super.onDestroy(); }

    @Override protected void onSaveInstanceState(Bundle o) { super.onSaveInstanceState(o); o.putString("tab", tab); o.putString("before", before); }

    private void openSettings() {
        if ("settings".equals(tab)) { tab = before; show(); return; }     // the gear again closes it
        toSettings();
    }

    void toReaders() { tab = "books"; openMore = "readers"; show(); }

    void toPod(String id) { tab = "pods"; openPod = id; podShown = 40; show(); }

    void toPcSeries(String key) { tab = "videos"; openPc = key; show(); }

    /** The settings with the group SEC open. */
    void toSettings(String sec) { toSettings(); settingsSec = sec; show(); }

    private List<String[]> settingIx;

    /** Every row of the settings: {name, its group, the group's name as shown}. */
    List<String[]> settingNames() {
        if (settingIx != null) return settingIx;
        List<String[]> out = new ArrayList<>();
        View v = settings(true);
        LinearLayout all = (LinearLayout) v;
        String sec = "";
        for (int i = 0; i < all.getChildCount(); i++) {
            View c = all.getChildAt(i);
            if ("section".equals(c.getTag())) { sec = ((TextView) c).getText().toString(); out.add(new String[]{niceSec(sec), sec, "Settings"}); }
            else if (!sec.isEmpty()) rowNames(c, sec, out);
        }
        return settingIx = out;
    }

    private static void rowNames(View v, String sec, List<String[]> out) {
        if (v.getTag() instanceof String && ((String) v.getTag()).startsWith("row:")) out.add(new String[]{((String) v.getTag()).substring(4), sec, niceSec(sec)});
        else if (v instanceof ViewGroup) for (int k = 0; k < ((ViewGroup) v).getChildCount(); k++) rowNames(((ViewGroup) v).getChildAt(k), sec, out);
    }

    void toSettings() {
        if (!"settings".equals(tab)) { before = tab; settingsSec = ""; }      // Settings always opens on its list of groups
        tab = "settings"; show();
    }

    @Override public boolean dispatchKeyEvent(android.view.KeyEvent e) { return Pad.key(this, e, "app", null) || super.dispatchKeyEvent(e); }

    @Override public boolean dispatchGenericMotionEvent(android.view.MotionEvent e) { return Pad.motion(this, e, "app", null) || super.dispatchGenericMotionEvent(e); }

    @Override public void onBackPressed() {
        if ("settings".equals(tab) && !settingsSec.isEmpty()) { settingsSec = ""; show(); return; }   // a group: back to the list of groups
        if ("settings".equals(tab)) { tab = before; show(); return; }
        if (openShow != null || openPc != null || openPod != null || openBookId != null || openList != null || openMore != null) { openShow = null; openPc = null; openPod = null; openBookId = null; openList = null; openMore = null; show(); return; }
        if (!"home".equals(tab)) { tab = "home"; show(); return; }
        super.onBackPressed();
    }

    @Override protected void onResume() {
        super.onResume();
        {                                                                    // the phone went dark / light while the app was away: draw it again in the new colours
            String was = Ui.signature();
            Ui.load(this);
            if (!was.equals(Ui.signature())) { recreate(); return; }
        }
        show();
        pcBar.start();
        Jobs.listen(jobs);
        Jobs.wake(this);
        Jobs.restore(this);
        Reminder.touch(this);
        Reminder.schedule(this);
        Ready.schedule(this);
        Stopwatch.tidy();
        app.later(AutoBackup::maybe, 8000);                                 // when Home stands
        app.later(() -> News.maybe(app.lang()), 12000);
        {                                                                    // a new version: looked for each time the app is opened after it was closed, and when it comes back after an hour
            long since = Math.abs(System.currentTimeMillis() - app.prefs().getLong("update_checked", 0));
            if (since > (updateAsked ? 60 : 2) * 60000L) checkUpdate(false);
            updateAsked = true;
        }
        // automatic sync: when the app is opened or comes back after a while (the PC is asked quietly; no PC, no message)
        if (app.prefs().getBoolean("auto_sync", true) && app.pc() != null && System.currentTimeMillis() - app.prefs().getLong("synced_at", 0) > 5L * 60 * 1000) sync(false);
        body.removeCallbacks(autoSync);
        body.postDelayed(autoSync, 15L * 60 * 1000);
    }

    /** The PC sign at the top (22 Dec 2026): a green dot while the PC answers, an empty ring while it does not. */
    private void paintSync() {
        if (syncBtn == null) return;
        int is = PcBar.reach;
        boolean here = is == PcBar.HERE;
        String dot = app.pc() == null ? "" : here ? "● " : "○ ";
        String s = app.pc() == null ? "Link PC" : syncing() && here ? "Syncing…" : here ? "PC on" : is == PcBar.GONE ? "PC off" : is == PcBar.REFUSED ? "Link again" : "PC…";
        android.text.SpannableString t = new android.text.SpannableString(dot + s);
        if (here && !dot.isEmpty()) t.setSpan(new android.text.style.ForegroundColorSpan(onPicture ? Ui.GOOD : Ui.good()), 0, 1, 0);
        syncBtn.setText(t);
        syncBtn.setTextColor(onPicture ? 0xFFFFFFFF : here || app.pc() == null ? Ui.TEXT : Ui.DIM);
        syncBtn.setContentDescription(app.pc() == null ? "Not linked to the PC" : pcSays() + ". Tap for more");
    }

    private static String pcSays() {
        switch (PcBar.reach) {
            case PcBar.HERE: return "Connected to the PC";
            case PcBar.GONE: return "The PC does not answer";
            case PcBar.REFUSED: return "The PC did not accept the link";
            default: return "Looking for the PC…";
        }
    }

    /** The PC came or went: the sign changes at once; when it is back, what waited for it goes on. */
    private void pcChanged() {
        paintSync();
        if (PcBar.reach != PcBar.HERE || app.pc() == null) return;
        if (!Sync.error.isEmpty() && !syncing() && app.prefs().getBoolean("auto_sync", true)) sync(false);
        if (PcVideos.offline) PcVideos.refresh(app.lang(), true, () -> { if (!isFinishing() && ("videos".equals(tab) || "home".equals(tab))) show(); });
    }

    /** A tap on the sign: connected or not, since when things are synced, and what to do about it. */
    private void pcSheet() {
        PcLink pc = app.pc();
        if (pc == null) { sync(); return; }
        android.app.Dialog[] d = new android.app.Dialog[1];
        LinearLayout l = Ui.col(this);
        l.setPadding(Ui.dp(this, 16), 0, Ui.dp(this, 16), Ui.dp(this, 20));
        long at = app.prefs().getLong("synced_at", 0);
        l.addView(Ui.text(this, at == 0 ? "Not synced yet" : "Last sync " + Ui.ago(at), 15, Ui.TEXT));
        l.addView(Ui.hint(this, pc.base.replaceFirst("^https?://", "")));
        if (PcBar.reach == PcBar.GONE) l.addView(Ui.hint(this, "Is the PC on, with Glossa running and Phone access switched on? Is the phone on the same Wi-Fi, or on Tailscale? What you do here meanwhile is kept and goes over with the next sync."));
        if (PcBar.reach == PcBar.REFUSED) l.addView(Ui.hint(this, "Copy the link again on the PC: Settings → Phone access."));
        Flow f = new Flow(this, 8);
        f.setPadding(0, Ui.dp(this, 12), 0, 0);
        if (PcBar.reach == PcBar.HERE) {
            f.addView(Kit.assist(this, "Sync now", "Sync with the PC (it also syncs by itself)", true, v -> { Ui.dismiss(d[0]); sync(); }));
            f.addView(Kit.assist(this, "Remote", "The remote for the PC's player", false, v -> { Ui.dismiss(d[0]); Remote.open(this); }));
            f.addView(Kit.assist(this, "Going away…", "Take along what you need for a trip", false, v -> { Ui.dismiss(d[0]); Trip.open(this); }));
        } else f.addView(Kit.assist(this, "Look again", "Ask the PC again now", true, v -> { Ui.dismiss(d[0]); PcBar.reach = PcBar.ASKING; paintSync(); pcBar.again(); }));
        f.addView(Kit.assist(this, "Link settings", "The settings of the link to the PC", false, v -> { Ui.dismiss(d[0]); openSettings(); settingsSec = "THE PC"; show(); }));
        l.addView(f);
        d[0] = Ui.sheet(this, pcSays(), Ui.scroll(this, l), false);
        Guide.on(d[0], "pcsheet");
    }

    /** While the app is open it syncs every 15 minutes by itself (and when it is opened after 5 minutes away). */
    private final Runnable autoSync = new Runnable() {
        @Override public void run() {
            if (app.prefs().getBoolean("auto_sync", true) && app.pc() != null && !syncing()) sync(false);
            if (body != null) body.postDelayed(this, 15L * 60 * 1000);
        }
    };

    private void show() {
        for (View t : tabs) {                   // the chosen tab: accent icon on a soft pill (as the PC side menu marks its page) and a bold name
            boolean on = t.getTag().equals(tab);
            LinearLayout c = (LinearLayout) t;
            android.widget.ImageView ic = (android.widget.ImageView) c.getChildAt(0);
            TextView lb = (TextView) c.getChildAt(1);
            ic.setColorFilter(on ? Ui.onMark() : Ui.DIM);
            ic.setBackground(on ? Ui.round(Ui.mark(), Ui.dp(this, 16)) : null);
            lb.setTextColor(on ? Ui.TEXT : Ui.DIM);
            lb.setTypeface(on ? Ui.bold() : Ui.medium());
        }
        boolean moved = !shownPage.isEmpty() && !pageNow().equals(shownPage);
        if (backdrop != null) { whole.removeView(backdrop); backdrop = null; }
        follows = null; washed = false;
        paintTop(false);
        boolean set = "settings".equals(tab);
        gear.setBackground(set ? Ui.round(Ui.mark(), Ui.dp(this, 20)) : Ui.press(0x00000000, 0, Ui.dp(this, 20)));
        langBtn.paint();
        String[] pt = {"home", "Home", "videos", "Watch", "pods", "Listen", "books", "Read", "words", "Words", "settings", "Settings"};
        paintSync();
        for (int i = 0; i < pt.length; i += 2) if (pt[i].equals(tab)) pageTitle.setText(pt[i + 1]);
        if ("home".equals(tab) && "history".equals(openMore)) pageTitle.setText("History");
        if (inReaders()) pageTitle.setText("Readers");
        status.setText(pageLine());
        String page = pageNow();
        android.widget.ScrollView was = firstScroll(body);
        int keepY = was != null && page.equals(shownPage) ? was.getScrollY() : -1;   // the same page drawn again (a sync, a change): stay where you were
        shownPage = page;
        body.removeAllViews();
        queueSrc = null;
        View v;
        switch (tab) {
            case "videos": v = videos(); break;
            case "pods": v = listen(); break;
            case "words": v = words(); break;
            case "settings": v = settings(); break;
            case "books": v = books(); break;
            case "home": v = home(); break;
            default: v = home();
        }
        body.addView(v);
        if (moved) Motion.enter(whole, v);
        if (backdrop == null) washTop();
        if (backdrop != null) follow(firstScroll(body));
        if (keepY > 0) {
            android.widget.ScrollView now = firstScroll(body);
            if (now != null) {
                now.scrollTo(0, keepY);                                  // before the first frame, so it does not flash at the top
                now.post(() -> now.scrollTo(0, keepY));                  // and again once its content is measured
            }
        }
        Guide.page(this, pageKey());
    }

    private String shownPage = "";

    private String pageNow() { return tab + "|" + watchTab + "|" + openPc + "|" + openPod + "|" + openShow + "|" + openBookId + "|" + openList + "|" + openMore + ("home".equals(tab) ? "|" + HomePage.look() : ""); }

    /** The colours of the bar at the top: light ones while it stands on the picture of Home. */
    private void paintTop(boolean picture) {
        onPicture = picture;
        int dim = picture ? 0xFFDDE2EA : Ui.mix(Ui.DIM, Ui.TEXT, 0.25f);
        boolean set = "settings".equals(tab);
        pageTitle.setTextColor(picture ? 0xFFFFFFFF : Ui.TEXT);
        status.setTextColor(dim);
        find.setColorFilter(dim);
        guideBtn.setColorFilter(dim);
        gear.setColorFilter(set ? Ui.onMark() : dim);
        paintSync();
        if (!picture) Ui.statusBar(this, Ui.pageTop(), Ui.LIGHT);
    }

    /** The picture goes up with the page, a little slower, and fades out. */
    private void follow(android.widget.ScrollView s) {
        if (s == null) return;
        View b = backdrop;
        boolean wash = washed;
        float far = Ui.dp(this, 230);
        View.OnScrollChangeListener go = (v, x, y, ox, oy) -> {
            if (b != backdrop) return;
            float f = Math.min(1f, Math.max(0, y) / far);
            b.setTranslationY(-y * 0.6f);
            b.setAlpha(1 - f);
            int top = (Integer) b.getTag();
            if (!wash && onPicture != f < 0.5f) paintTop(f < 0.5f);
            Ui.statusBar(this, Ui.mix(top, Ui.pageTop(), f), Ui.LIGHT && (wash || f >= 0.5f));
        };
        follows = () -> go.onScrollChange(s, 0, s.getScrollY(), 0, 0);
        s.setOnScrollChangeListener(go);
        go.onScrollChange(s, 0, 0, 0, 0);
    }

    void redraw() { settingIx = null; show(); }

    /** The page that is open, as the guides name it ("books", "watch/series", "settings/LOOK"). */
    String pageKey() {
        switch (tab) {
            case "books": return openBookId != null ? "books/book" : inReaders() ? "books/readers" : "books";
            case "videos": return openList != null ? "watch/playlist" : openPc != null || openShow != null ? "watch/series"
                    : new String[]{"watch", "watch/library", "watch/next", "watch/discover"}[watchTab];
            case "pods": return openPod != null ? "listen/podcast" : PodPage.key();
            case "words": return "words";
            case "settings": return settingsSec.isEmpty() ? "settings" : "settings/" + settingsSec;
            default: return "history".equals(openMore) ? "home/history" : "home";
        }
    }

    /** The book read last (null: none on the phone). */
    private BookInfo lastBook() {
        BookInfo b = null;
        long at = -1;
        for (BookInfo x : bookList(app.lang())) { long t = app.prefs().getLong("rt_" + x.id, 0); if (t > at) { b = x; at = t; } }
        return b;
    }

    /** To the page or screen a guide begins at (the first word of its "open"); false: it cannot be opened now (no book, no video). */
    boolean guideTo(String place, com.batchmine.pocket.core.GuideText.Guide g) {
        if (place.equals("Reader") || place.equals("Player")) {
            boolean book = place.equals("Reader");
            BookInfo b; File f = null; long ft = -1;
            File[] fs = myVideos();
            b = lastBook();
            if (fs != null) for (File x : fs) { long t = app.prefs().getLong("vpost_" + x.getName(), 0); if (t > ft) { f = x; ft = t; } }
            if (book ? b == null : f == null) return false;
            if (book) openBook(b); else openVideo(f);
            return true;
        }
        if (Arrays.asList("Book", "Series", "Podcast", "Playlist").contains(place)) {            // the page of one of them: the one used last, else the first
            openShow = null; openPc = null; openPod = null; openBookId = null; openList = null; openMore = null;
            if (place.equals("Book")) {
                BookInfo b = lastBook();
                if (b == null) return false;
                toBook(b.id);
                return true;
            }
            if (place.equals("Series")) {
                List<PcVideos.Series> ss = pcSeries();
                PcVideos.Series s = null;
                for (PcVideos.Series x : ss) if (x.eps.size() > 1 && (s == null || x.touched() > s.touched())) s = x;
                File[] fs = myVideos();
                if (s != null) openPc = s.key;
                else for (String k : showGroups(fs == null ? new File[0] : fs).keySet()) { openShow = k; break; }
                if (openPc == null && openShow == null) return false;
            } else if (place.equals("Podcast")) { List<PcPods.Show> ps = pods(); if (ps.isEmpty()) return false; openPod = ps.get(0).id; tab = "pods"; show(); return true; }
            else { List<Lists.PL> ls = Lists.all(); if (ls.isEmpty()) return false; openList = ls.get(0).id; }
            tab = "videos";
            show();
            return true;
        }
        if (place.equals("AnkiDroid")) { if (!AnkiDroid.installed(this) || !AnkiDroid.allowed(this)) return false; AnkiReview.open(this); return true; }
        if (place.equals("Clip digest")) { Swipe.open(this); return true; }
        if (place.equals("Tile")) { startActivity(new Intent(this, Quick.class)); return true; }
        String[] p = place.split("/", 2);
        String sub = p.length > 1 ? p[1] : "";
        openShow = null; openPc = null; openPod = null; openBookId = null; openList = null; openMore = null;
        switch (p[0]) {
            case "Home": tab = "home"; if (sub.equals("History")) openMore = "history"; break;
            case "Read": tab = "books"; break;
            case "Watch": tab = "videos"; watchTab = Math.max(0, Arrays.asList("", "Library", "Up next", "Discover").indexOf(sub)); break;
            case "Listen": tab = "pods"; PodPage.at(Math.max(0, Arrays.asList(PodPage.PAGES).indexOf(sub))); break;
            case "Words": tab = "words"; break;
            case "Settings": if (!"settings".equals(tab)) before = tab; tab = "settings"; settingsSec = sub.toUpperCase(Locale.ROOT); break;
            default: return false;
        }
        show();
        return true;
    }

    /** The quiet line under the page's title. */
    private String pageLine() {
        WordStore ws = app.store();
        int n = ws.unsentCount();
        String send = n > 0 ? " · " + n + (n == 1 ? " change to send" : " changes to send") : "";
        switch (tab) {
            case "books": {
                long now = System.currentTimeMillis();
                int week = 0;
                for (int d = 0; d < 7; d++) week += Stopwatch.seconds(Stopwatch.day(now - d * 86400000L), "read");
                return "Read today " + hm(Stopwatch.seconds(Stopwatch.day(now), "read")) + " · last 7 days " + hm(week);
            }
            case "videos": return "Watched today " + hm(Stopwatch.seconds(Stopwatch.day(System.currentTimeMillis()), "watch"));
            case "pods": {
                int fresh = 0, copies = 0;
                for (PcPods.Show p : PcPods.shows(app.lang())) { if (!p.series()) fresh += p.fresh(); copies += p.copies(); }
                return fresh == 0 && copies == 0 ? "Podcasts, and your series as sound" : fresh + " not heard yet" + (copies > 0 ? " · " + copies + " on the phone" : "");
            }
            case "settings": return "Version " + Updater.myName(app);
            case "words": return String.format(Locale.getDefault(), "%,d", ws.knownCount()) + " known words" + (ws.pulledAt() == 0 ? " · not synced with the PC yet" : "") + send;
            default: return Kit.greeting() + send;
        }
    }

    /** A row of small buttons that scrolls sideways (one line, however many there are). */
    View strip(List<View> items) {
        LinearLayout row = Ui.row(this);
        for (View v : items) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, Ui.dp(this, 40));
            lp.rightMargin = Ui.dp(this, 8);
            row.addView(v, lp);
        }
        android.widget.HorizontalScrollView hs = new android.widget.HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        hs.addView(row);
        return hs;
    }

    /** The scrolling list of a page (the first ScrollView inside it). */
    private static android.widget.ScrollView firstScroll(View v) {
        if (v instanceof android.widget.ScrollView) return (android.widget.ScrollView) v;
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) { android.widget.ScrollView s = firstScroll(g.getChildAt(i)); if (s != null) return s; }
        }
        return null;
    }

    // ================================================================ language, sync
    private String[] langList() {
        List<String> first = app.usedLangs();                          // the ones you use, then those of the dictionaries, then the rest
        for (Dict d : app.dicts.list()) first.add(d.lang);
        return Lang.choice(first);
    }

    private void pickLang() {
        List<String> also = new ArrayList<>();
        for (Dict d : app.dicts.list()) also.add(d.lang);
        Langs.sheet(this, also, this::toLang);
    }

    /** To another language, on the page that is open. */
    void toLang(String l) {
        if (l.equals(app.lang())) return;
        app.setLang(l);
        langLook();
    }

    /** A language with a look of its own on the PC (its theme / accent): the screens take it when you switch to it. */
    private void langLook() {
        ReadLib.reset();
        WatchLib.reset();
        String before = Ui.signature();
        Ui.load(this);
        if (!before.equals(Ui.signature())) { recreate(); return; }
        show();
    }

    private void sync() { sync(true); }

    /** Starts a sync at once (for the tray: its cards go to the PC). */
    void syncNow() { sync(true); }

    /** The same without a word when the PC is not there (a card made from the "On your PC" strip). */
    void syncQuietly() { sync(false); }

    /** quiet: from the start of the app - it says nothing if the PC is not there. */
    private void sync(boolean loud) {
        PcLink pc = app.pc();
        if (pc == null) { if (loud) { toSettings(); Ui.toast(this, "First paste the link from Glossa on the PC (Settings → Phone access)"); } return; }
        if (!Sync.begin()) { if (loud) Ui.toast(this, "Already syncing…"); return; }
        status.setText("syncing with the PC…");
        paintSync();
        String lang = app.lang();
        app.bg(() -> {
            try {
                String msg = Sync.open(pc, lang);
                app.post(() -> { if (loud) Ui.toast(this, "Synced: " + msg); show(); });
                String more = Sync.others(pc, lang, loud);
                if (loud && !more.isEmpty()) app.post(() -> Ui.toast(this, more));
                NewBooks.look(this, pc, app.usedLangs());
                OwnBooks.look(this, pc, app.usedLangs());
            } catch (IOException e) {
                app.post(() -> { show(); if (loud) Ui.alert(this, "Could not sync", explain(e)); });
            } finally {
                Sync.end();
                app.post(this::paintSync);
            }
        });
    }

    static String explain(Throwable e) { return com.batchmine.pocket.core.Why.of(e); }

    // ================================================================ home
    /** What you are in the middle of, the last touched first: {time, kind, what}. KINDS: v a video here, p a series of the PC, a a podcast episode, b a book. */
    private List<Object[]> recent(String kinds) {
        android.content.SharedPreferences sp = app.prefs();
        List<Object[]> recent = new ArrayList<>();
        File[] vfs = myVideos();
        if (kinds.contains("v") && vfs != null) for (File f : vfs) {
            long t = sp.getLong("vpost_" + f.getName(), 0);
            float at = sp.getFloat("vpos_" + f.getName(), 0);
            if (t <= 0 || at < 5 || watched(f)) continue;
            recent.add(new Object[]{t, "v", f});
        }
        if (kinds.contains("b")) for (BookInfo bk : bookList(app.lang())) {
            long t = sp.getLong("rt_" + bk.id, 0);
            if (t <= 0 || shelfOf(bk.id) != 0) continue;
            recent.add(new Object[]{t * (t < 100000000000L ? 1000 : 1), "b", bk});      // (rt_ may be seconds or milliseconds)
        }
        if (kinds.contains("p")) for (PcVideos.Series s : pcSeries()) {                                       // the PC's series you are in: one entry each, unless it is here already
            PcVideos.Item i = s.next();
            if (i.done || i.pos <= 5 || i.touched == 0) continue;
            if (i.here != null) recent.removeIf(x -> "v".equals(x[1]) && ((File) x[2]).getName().equals(i.here.getName()));
            recent.add(new Object[]{i.touched, "p", s});
        }
        if (kinds.contains("a")) for (PcPods.Show s : pods()) for (PcPods.Ep e : s.eps) if (e.started() && e.touched > 0) recent.add(new Object[]{e.touched, "a", e});
        recent.sort((x, y) -> Long.compare((Long) y[0], (Long) x[0]));
        return recent;
    }

    /** Like Home on the PC: what you were in the middle of, a few numbers, and the shelves of books and videos. */
    private View home() {
        LinearLayout l = new Columns(this);
        int pad = Ui.dp(this, 16);
        if ("history".equals(openMore)) {
            l.setPadding(pad, 0, pad, pad);
            l.addView(backRow("Home", () -> { openMore = null; show(); }));
            return PcMore.history(this, l);
        }
        l.setPadding(pad, Ui.dp(this, 8), pad, pad);
        android.content.SharedPreferences sp = app.prefs();
        updateCard(l);

        // 1. Continue: the video or book touched last as a big card, the next one as a row
        List<Object[]> recent = recent("vbpa");
        if (recent.isEmpty()) {
            Kit.add(l, Kit.actionCard(this, "Nothing open yet", "Open a video or a book: it waits here, at the place you stopped.", null, null));
        }
        bannered.clear();
        int look = HomePage.look();
        if (look != HomePage.LAYERS) { homeOther(l, look, recent); return Ui.scroll(this, l); }
        for (int i = 0; i < Math.min(2, recent.size()); i++) {          // one next step, and the one after it
            Object[] r = recent.get(i);
            if ("a".equals(r[1])) {
                PcPods.Ep e = (PcPods.Ep) r[2];
                if (i == 0) Kit.add(l, PodPage.hero(this, e, "Continue listening"));
                else Kit.add(l, podRow(e, true), 8);
                continue;
            }
            if ("p".equals(r[1])) {
                PcVideos.Series s = (PcVideos.Series) r[2];
                PcVideos.Item it = s.next();
                float dur = it.here == null ? 0 : sp.getFloat("vdur_" + it.here.getName(), 0);
                String sub = it.label() + " · " + (dur > 30 ? Ui.time(Math.max(0, dur - it.pos)) + " left" : "at " + Ui.time(it.pos)) + (it.copy ? "" : " · from the PC");
                float part = dur > 30 ? (float) (it.pos / dur) : 0f;
                if (i == 0) Kit.add(l, Kit.heroWide(this, goOn(r).wide.get(), "Continue watching", s.name, sub, part, v -> playPc(s, it)));
                else Kit.add(l, Kit.pictureRow(this, Kit.sized(pcPicture(0, s.name, part, s.frame(it)), 96, 54), s.name, sub, null, v -> playPc(s, it), null), 8);
                continue;
            }
            if ("v".equals(r[1])) {
                File f = (File) r[2];
                float at = sp.getFloat("vpos_" + f.getName(), 0), dur = sp.getFloat("vdur_" + f.getName(), 0);
                String ep = vepisode(f).replace("Season ", "S").replace(" · Episode ", " · Ep ");
                String sub = (ep.isEmpty() ? "" : ep + " · ") + (dur > 30 ? Ui.time(Math.max(0, dur - at)) + " left" : "at " + Ui.time(at));
                if (i == 0) { Kit.add(l, continueBanner(recent)); continue; }
                if (bannered.contains(f)) continue;                                   // already a page of the banner above
                Kit.add(l, Kit.pictureRow(this, videoTile(f, 96, 54), vtitle(f), sub, null, v -> openVideo(f), null), 8);
            } else {
                BookInfo bk = (BookInfo) r[2];
                float frac = sp.getFloat("rf_" + bk.id, 0);
                int[] pos = Reader.position(bk.id);
                String sub = "Chapter " + (pos[0] + 1) + " of " + bk.chapters + " · " + Math.round(frac * 100) + "%";
                ReadLib.B b = i == 0 ? ReadLib.of(this, bk) : null;
                if (b != null) Kit.add(l, ReadLib.continueCard(this, b));
                else Kit.add(l, Kit.pictureRow(this, bookCover(bk.id, bk.title, 40, 56), bk.title, sub, null, v -> openBook(bk), null), 8);
            }
        }
        if (recent.size() > 1) l.addView(new View(this), new LinearLayout.LayoutParams(1, Ui.dp(this, Kit.GAP - 8)));

        // 1b. Today: what waits, as one list with one time (the lines to review, AnkiDroid, the Mining queue, the tray)
        Today.add(this, l);
        Session.add(this, l);
        homeNews(l, true);
        Extras.addHomeCards(this, l, 0, 300);                                           // 2. the rings and the week, "Continue from the PC"
        homeTools(l);                                                                    // 3.
        Extras.addHomeCards(this, l, 300, 1000);                                         // 4. lines to review, words that keep coming up (the shelves are on Read and Watch, the numbers on Words)
        return Ui.scroll(this, l);
    }

    /** A backup that failed, the line of the day and what comes out soon. */
    private void homeNews(LinearLayout l, boolean soon) {
        if (AutoBackup.trouble()) Kit.add(l, Kit.actionCard(this, "The weekly backup did not work", AutoBackup.error(), "Look", v -> toSettings("BACKUP")));
        HomePage.line(this, l);
        String[] s = soon ? PcMore.soon(this) : null;
        if (s != null) Kit.add(l, Kit.pictureRow(this, Kit.sized(pcPicture(0, s[1], 0f, "cover:" + s[3]), 96, 54), s[1], s[0] + (s[2].isEmpty() ? "" : " · " + s[2]), null, v -> openSeriesOf(s[3]), null));
    }

    /** Linking the PC, and the tools. */
    private void homeTools(LinearLayout l) {
        if (app.pc() == null)
            Kit.add(l, Kit.actionCard(this, "Link the PC", "Exchange words, cards and where you stopped with Glossa on the PC.", "Link", v -> toSettings()));
        List<View> quick = new ArrayList<>();                                         // the tools, all in view
        quick.add(Kit.tool(this, R.drawable.ic_q_text, "Look up a sentence", "type or paste a sentence and tap a word", null, v -> Lookup.open(this, null)));
        if (app.pc() != null || Ocr.can(app.lang())) quick.add(Kit.tool(this, R.drawable.ic_mn_camera, "Read a picture", "a sign, menu, page or screenshot: the text is read, you tap the words", null, v -> scanPicture()));
        if (AiLink.can()) quick.add(Kit.tool(this, R.drawable.ic_q_ask, "Quiz me", "a short quiz on words you mined lately, written by the AI", null, v -> Ai.quiz(this, app.lang(), null)));
        if (app.pc() != null) quick.add(Kit.tool(this, R.drawable.ic_mn_clock, "History", "what you watched, heard and read, here and on the PC", null, v -> { openMore = "history"; show(); }));
        Kit.add(l, Kit.tools(this, Math.max(2, quick.size()), quick));
    }

    /** Home as "Picture" or "Tiles" (HomePage): the same blocks in another order; the goals are in the card of the day. */
    private void homeOther(LinearLayout l, int look, List<Object[]> recent) {
        List<HomePage.On> on = new ArrayList<>();
        for (Object[] r : recent.subList(0, Math.min(6, recent.size()))) { HomePage.On o = goOn(r); if (o != null) on.add(o); }
        HomePage.On first = on.isEmpty() ? null : on.get(0);
        boolean tiles = look == HomePage.TILES;
        if (first != null && !tiles) {
            onTop(l, first, 400, 20);
        } else if (first != null) {
            Kit.add(l, first.cover != null ? bookHero(recent.get(0)) : Kit.heroWide(this, first.wide.get(), first.kicker, first.title, first.sub, first.part, v -> first.play.run()), 12);
        }
        Today.add(this, l, look);
        if (tiles) {
            homeNews(l, false);
            List<View> two = new ArrayList<>();
            if (on.size() > 1) { HomePage.On o = on.get(1); two.add(HomePage.half(this, o.small.get(), o.title, o.sub, o.title + ", " + o.kicker, o.play)); }
            String[] s = PcMore.soon(this);
            if (s != null) two.add(HomePage.half(this, Kit.tint(this, R.drawable.ic_mn_calendar, Ui.ACCENT, 40), s[0], s[1] + (s[2].isEmpty() ? "" : ", " + s[2]), s[1] + " " + s[0], () -> openSeriesOf(s[3])));
            if (!two.isEmpty()) Kit.add(l, Kit.even(Kit.grid(this, two, Kit.bigText(this) ? 1 : Math.min(2, two.size()), 12)));
            Session.add(this, l);
        } else {
            if (on.size() > 1) {
                l.addView(Kit.sectionHead(this, "Also begun", null, null));
                for (HomePage.On o : on.subList(1, Math.min(4, on.size()))) Kit.add(l, Kit.pictureRow(this, o.small.get(), o.title, o.sub, null, v -> o.play.run(), null), 8);
                l.addView(new View(this), new LinearLayout.LayoutParams(1, Ui.dp(this, Kit.GAP - 8)));
            }
            Session.add(this, l);
            homeNews(l, true);
        }
        Extras.addHomeCards(this, l, 0, 100);
        Extras.addHomeCards(this, l, 101, 300);
        homeTools(l);
        Extras.addHomeCards(this, l, 300, 1000);
    }

    /** O fills the top of the page L: its picture behind the bar, its name and buttons on it. */
    void onTop(LinearLayout l, HomePage.On o, int highDp, int gapDp) {
        backdrop = HomePage.backdrop(this, o);
        whole.addView(backdrop, 0, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, highDp)));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        p.bottomMargin = Ui.dp(this, gapDp);
        l.addView(Columns.across(HomePage.onPicture(this, o)), 0, p);            // over everything, on a tablet over both columns
    }

    /** Watch and Listen: a breath of the colour of what was played last (not in the black theme, which stays black). */
    private void washTop() {
        boolean watch = "videos".equals(tab) && openList == null && openPc == null && openShow == null, listen = "pods".equals(tab) && openPod == null;
        if (!watch && !listen || (Ui.BG & 0xFFFFFF) == 0) return;
        List<Object[]> last = recent(watch ? "vp" : "a");
        HomePage.On o = last.isEmpty() ? null : goOn(last.get(0));
        if (o == null) return;
        backdrop = HomePage.wash(this, o);
        washed = true;
        whole.addView(backdrop, 0, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 320)));
    }

    /** The colour of the picture behind the top is known now. */
    void topAgain(View b) { if (b == backdrop && follows != null) follows.run(); }

    private FrameLayout large(File f, String name) {
        FrameLayout t = Thumbs.frame(this, name, 0f);
        Thumbs.large((android.widget.ImageView) t.getChildAt(1), f);
        return t;
    }

    private View bookHero(Object[] r) { return ReadLib.continueCard(this, ReadLib.of(this, (BookInfo) r[2])); }

    /** An entry of the list of what was touched last ({time, kind, what}), ready to show. Null: a book the library does not know. */
    private HomePage.On goOn(Object[] r) {
        android.content.SharedPreferences sp = app.prefs();
        HomePage.On o = new HomePage.On();
        o.kicker = "Continue watching";
        if ("a".equals(r[1])) {
            PcPods.Ep e = (PcPods.Ep) r[2];
            o.kicker = "Continue listening"; o.title = e.title;
            String st = podState(e);
            o.sub = e.show.title + (st.isEmpty() ? "" : " · " + st);
            o.part = e.dur > 30 ? (float) (e.pos / e.dur) : 0f;
            o.play = () -> PcPods.play(this, e, -1);
            o.more = "Podcast"; o.open = () -> toPod(e.show.id);
            o.small = () -> Kit.sized(podPicture(e.show, 0f), 54, 54);
            o.wide = () -> podPicture(e.show, 0f);
            o.hue = Covers.hue(e.show.title);
        } else if ("p".equals(r[1])) {
            PcVideos.Series s = (PcVideos.Series) r[2];
            PcVideos.Item it = s.next();
            float dur = it.here == null ? 0 : sp.getFloat("vdur_" + it.here.getName(), 0);
            o.title = s.name;
            o.sub = it.label() + " · " + (dur > 30 ? Ui.time(Math.max(0, dur - it.pos)) + " left" : "at " + Ui.time(it.pos)) + (it.copy ? "" : " · from the PC");
            o.part = dur > 30 ? (float) (it.pos / dur) : 0f;
            o.play = () -> playPc(s, it);
            o.more = "Episodes"; o.open = () -> toPcSeries(s.key);
            o.small = () -> Kit.sized(pcPicture(0, s.name, 0f, s.frame(it)), 72, 48);
            o.wide = () -> it.here != null && !Stream.isStream(it.here) ? large(it.here, s.name) : pcPicture(0, s.name, 0f, s.frame(it));
            o.hue = Covers.hue(s.name);
        } else if ("v".equals(r[1])) {
            File f = (File) r[2];
            float at = sp.getFloat("vpos_" + f.getName(), 0), dur = sp.getFloat("vdur_" + f.getName(), 0);
            String ep = vepisode(f).replace("Season ", "S").replace(" · Episode ", " · Ep ");
            o.title = vtitle(f);
            o.sub = (ep.isEmpty() ? "" : ep + " · ") + (dur > 30 ? Ui.time(Math.max(0, dur - at)) + " left" : "at " + Ui.time(at));
            o.part = dur > 30 ? at / dur : 0f;
            o.play = o.open = () -> openVideo(f);
            o.small = () -> videoTile(f, 72, 48);
            o.wide = () -> large(f, vtitle(f));
            o.hue = Covers.hue(o.title);
        } else {
            BookInfo bk = (BookInfo) r[2];
            if (ReadLib.of(this, bk) == null) return null;
            int[] pos = Reader.position(bk.id);
            o.kicker = "Continue reading"; o.title = bk.title;
            o.part = sp.getFloat("rf_" + bk.id, 0);
            o.sub = "Chapter " + (pos[0] + 1) + " of " + bk.chapters + " · " + Math.round(o.part * 100) + "%";
            o.play = () -> openBook(bk);
            o.more = "About it"; o.open = () -> toBook(bk.id);
            o.small = () -> bookCover(bk.id, bk.title, 40, 56);
            o.cover = () -> Covers.of(this, bk.id, bk.title, "", 96, 144);
            o.hue = Covers.book(bk.id, bk.title);
        }
        return o;
    }

    // the blocks of Home that are registered in Extras (they can be moved or added to there)
    void homeToday(LinearLayout l) { todayBox(l); }

    void homeWeek(LinearLayout l) { weekBox(l); }
    void homeReview(LinearLayout l) { reviewBox(l); }
    void homeTrouble(LinearLayout l) { troubleBox(l); }

    /** A ring that fills towards a goal, with the number inside and its name under it (the PC's Home rings). */
    private View ring(int val, int goal, String label) {
        LinearLayout box = Ui.col(this);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        box.addView(new Motion.Ring(this, val, goal, label, Ui.ACCENT, Ui.mix(Ui.CARD, Ui.TEXT, 0.24f), Ui.TEXT, Ui.DIM), new LinearLayout.LayoutParams(Ui.dp(this, 88), Ui.dp(this, 88)));
        TextView t = Ui.text(this, label, 12, Ui.DIM);
        t.setPadding(0, Ui.dp(this, 4), 0, 0);
        t.setGravity(Gravity.CENTER);
        box.addView(t);
        return box;
    }

    /** {cards made today, the goal, minutes today, the goal, days in a row}; null before the first sync: nothing to measure against. */
    int[] goals() {
        android.content.SharedPreferences sp = app.prefs();
        String today = Stopwatch.day(System.currentTimeMillis());
        boolean fresh = today.equals(sp.getString(app.lk("pc_home_day"), ""));
        int goalC = sp.getInt(app.lk("pc_goal_cards"), 0), goalM = sp.getInt(app.lk("pc_goal_min"), 0);
        if (goalC == 0 && goalM == 0 && !fresh) return null;
        int cards = sp.getInt("cards_" + today, 0) + (fresh ? sp.getInt(app.lk("pc_cards_today"), 0) : 0);     // made here in AnkiDroid, and made on the PC
        for (Map<String, Object> c : app.store(app.lang()).pending()) if (today.equals(Stopwatch.day((long) Json.num(c.get("made"), 0)))) cards++;      // on their way to the PC
        int mins = Math.round((Stopwatch.seconds(today, "watch") + Stopwatch.seconds(today, "read")) / 60f) + (fresh ? sp.getInt(app.lk("pc_min_today"), 0) : 0);
        return new int[]{cards, goalC, mins, goalM, sp.getInt(app.lk("pc_streak"), 0)};
    }

    /** Today towards the goals set on the PC: cards made (here and there) and minutes watched / read, and the streak. */
    private void todayBox(LinearLayout l) {
        int[] g = goals();
        if (g == null) return;
        l.addView(Ui.title(this, "Your goals today"));
        LinearLayout card = Ui.card(this);
        LinearLayout row = Ui.row(this);
        row.setGravity(Gravity.CENTER);
        row.addView(Ui.weight(ring(g[0], g[1], "cards made"), 1));
        row.addView(Ui.weight(ring(g[2], g[3], "minutes"), 1));
        card.addView(row);
        int streak = g[4];
        if (streak > 0) {
            TextView st = Ui.text(this, streak + (streak == 1 ? " day" : " days") + " in a row with a card", 12, Ui.DIM);
            st.setGravity(Gravity.CENTER);
            st.setPadding(0, Ui.dp(this, 8), 0, 0);
            card.addView(st);
        }
        Ui.add(l, card, 8);
    }

    /** Words that keep coming up in the videos you watch and are still unknown (from the PC); tap one for its card. */
    private void troubleBox(LinearLayout l) {
        String raw = app.prefs().getString(app.lk("pc_trouble"), "");
        if (raw.isEmpty()) return;
        l.addView(Ui.title(this, "Words that keep coming up"));
        LinearLayout card = Ui.card(this);
        android.widget.HorizontalScrollView hs = null;
        LinearLayout wrap = Ui.col(this);
        LinearLayout cur = null;
        int width = 0, max = getResources().getDisplayMetrics().widthPixels - Ui.dp(this, 24 + 28);
        for (String line : raw.split("\n")) {
            String[] p = line.split("\t");
            if (p.length < 2 || p[0].isEmpty()) continue;
            TextView chip = Ui.pill(this, p[0] + "  " + p[1] + "×", Ui.TEXT, Ui.CARD2);
            chip.setPadding(Ui.dp(this, 10), Ui.dp(this, 5), Ui.dp(this, 10), Ui.dp(this, 5));
            chip.setTextSize(14);
            chip.measure(0, 0);
            int cw = chip.getMeasuredWidth() + Ui.dp(this, 6);
            if (cur == null || width + cw > max) { cur = Ui.row(this); cur.setPadding(0, 0, 0, Ui.dp(this, 6)); wrap.addView(cur); width = 0; }
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.rightMargin = Ui.dp(this, 6);
            cur.addView(chip, lp);
            width += cw;
            final String word = p[0];
            chip.setOnClickListener(v -> {
                Cards.Request r = new Cards.Request();
                r.lang = app.lang(); r.kind = "text"; r.sentence = ""; r.title = "";
                WordSheet.show(this, app.lang(), word, r, () -> show());
            });
        }
        card.addView(wrap);
        TextView h = Ui.text(this, "Unknown words seen in 2 or more videos", 12, Ui.DIM);
        card.addView(h);
        Ui.add(l, card, 8);
    }

    private void weekBox(LinearLayout l) {
        int[] w = new int[7], r = new int[7];
        String[] names = new String[7], days = new String[7];
        int max = 1, tw = 0, tr = 0;
        java.util.Calendar c = java.util.Calendar.getInstance();
        for (int i = 6; i >= 0; i--) {
            String d = Stopwatch.day(c.getTimeInMillis());
            days[i] = d;
            names[i] = c.getDisplayName(java.util.Calendar.DAY_OF_WEEK, java.util.Calendar.SHORT, Locale.getDefault());
            w[i] = Math.round(Stopwatch.seconds(d, "watch") / 60f); r[i] = Math.round(Stopwatch.seconds(d, "read") / 60f);
            max = Math.max(max, w[i] + r[i]); tw += w[i]; tr += r[i];
            c.add(java.util.Calendar.DAY_OF_MONTH, -1);
        }
        if (tw + tr == 0 && app.pc() == null) return;
        l.addView(Kit.sectionHead(this, "This week", "Calendar", v -> DayCal.open(this, null)));
        LinearLayout card = Ui.card(this);
        LinearLayout bars = Ui.row(this);
        bars.setGravity(Gravity.BOTTOM);
        int bar = Ui.dp(this, 70);
        for (int i = 0; i < 7; i++) {          // oldest day first, today last
            int k = i;
            LinearLayout col = Ui.col(this);
            col.setGravity(Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
            TextView mn = Ui.text(this, w[k] + r[k] > 0 ? String.valueOf(w[k] + r[k]) : "", 10, Ui.DIM);
            mn.setGravity(Gravity.CENTER);
            col.addView(mn);
            View rd = new View(this); rd.setBackground(Ui.round(Ui.mix(Ui.ACCENT, Ui.BG, 0.45f), 3));
            View wt = new View(this); wt.setBackground(Ui.round(Ui.ACCENT, 3));
            if (r[k] > 0) col.addView(rd, new LinearLayout.LayoutParams(Ui.dp(this, 18), Math.max(3, bar * r[k] / max)));
            if (w[k] > 0) { LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(Ui.dp(this, 18), Math.max(3, bar * w[k] / max)); p.topMargin = r[k] > 0 ? 2 : 0; col.addView(wt, p); }
            TextView nm = Ui.text(this, names[k], 11, k == 6 ? Ui.TEXT : Ui.DIM);
            nm.setGravity(Gravity.CENTER);
            nm.setPadding(0, Ui.dp(this, 4), 0, 0);
            col.addView(nm);
            col.setContentDescription(names[k] + ", " + (w[k] + r[k]) + " minutes");
            col.setBackground(Ui.press(0, 0, Ui.dp(this, 8)));
            col.setOnClickListener(v -> DayCal.open(this, days[k]));
            bars.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }
        card.addView(bars);
        TextView sum = Ui.text(this, tw + " min watched · " + tr + " min read  (on this phone; the PC adds it to its own chart at each sync)", 12, Ui.DIM);
        sum.setPadding(0, Ui.dp(this, 10), 0, 0);
        card.addView(sum);
        Ui.add(l, card, 8);
    }

    /** Lines to come back to (marked ★ or stumbled on) per video, like the PC's Home → Review. */
    private void reviewBox(LinearLayout l) {
        File[] fs = myVideos();
        List<File> with = new ArrayList<>();
        if (fs != null) for (File f : fs) { int[] c = Marks.counts(f.getName()); if (c[0] + c[1] > 0) with.add(f); }
        if (with.isEmpty()) return;
        with.sort((a, b) -> Long.compare(app.prefs().getLong("vpost_" + b.getName(), 0), app.prefs().getLong("vpost_" + a.getName(), 0)));
        int total = 0;
        for (File f : with) { int[] c = Marks.counts(f.getName()); total += c[0] + c[1]; }
        LinearLayout head = Ui.row(this);
        head.addView(Ui.weight(Ui.title(this, "Lines without a card"), 1));
        TextView n = Ui.text(this, total + (total == 1 ? " line" : " lines"), 13, Ui.DIM);
        head.addView(n);
        Ui.add(l, head, 0);
        l.addView(Ui.hint(this, "Lines you marked ★ or stumbled on (replayed, looked a word up in) and made no card of yet."));
        LinearLayout g = Ui.card(this);
        g.setPadding(Ui.dp(this, 14), Ui.dp(this, 4), Ui.dp(this, 14), Ui.dp(this, 4));
        for (int i = 0; i < Math.min(5, with.size()); i++) {
            File f = with.get(i);
            int[] c = Marks.counts(f.getName());
            if (i > 0) { View line = new View(this); line.setBackgroundColor(Ui.LINE); g.addView(line, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1)); }
            LinearLayout r = Ui.row(this);
            r.setPadding(0, Ui.dp(this, 10), 0, Ui.dp(this, 10));
            TextView t = Ui.text(this, vtitle(f) + (vepisode(f).isEmpty() ? "" : " · " + vepisode(f).replace("Season ", "S").replace(" · Episode ", " E")), 15, Ui.TEXT);
            Ui.oneLine(t);
            r.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            TextView ct = Ui.text(this, (c[0] > 0 ? c[0] + " ★" : "") + (c[0] > 0 && c[1] > 0 ? " · " : "") + (c[1] > 0 ? c[1] + " hard" : ""), 13, Ui.DIM);
            ct.setPadding(Ui.dp(this, 10), 0, 0, 0);
            r.addView(ct);
            r.setOnClickListener(v -> reviewLines(f));
            Guide.spot(r, "lines");
            g.addView(r);
        }
        Ui.add(l, Kit.textButton(this, "▶  Hear them as one audio", "Hear them as one audio", false, v -> HardAudio.show(this, this::show)), 8);
        Ui.add(l, g, 8);
    }

    /** The lines of one video to review, in the app's colours: tap one to watch it there, ✕ takes it off the list, "Clear all" empties it. */
    private void reviewLines(File f) {
        List<Marks.Line> ls = Marks.list(f.getName());
        if (ls.isEmpty()) { show(); return; }
        LinearLayout l = Ui.col(this);
        l.setPadding(Ui.dp(this, 12), 0, Ui.dp(this, 12), Ui.dp(this, 12));
        android.app.Dialog[] d = new android.app.Dialog[1];
        for (Marks.Line ln : ls) {
            LinearLayout r = Ui.row(this);
            r.setGravity(Gravity.CENTER_VERTICAL);
            r.setPadding(Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 4), Ui.dp(this, 10));
            r.setBackground(Ui.press(Ui.CARD, Ui.LINE, Ui.dp(this, Ui.R)));
            LinearLayout col = Ui.col(this);
            TextView meta = Ui.text(this, (ln.marked() ? "★ " : "") + Ui.time(ln.start) + (ln.marked() ? "" : "  ·  hard line"), 12, ln.marked() ? 0xFFF5C211 : Ui.DIM);
            col.addView(meta);
            TextView tx = Ui.text(this, ln.text, 16, Ui.TEXT);
            tx.setPadding(0, Ui.dp(this, 2), 0, 0);
            col.addView(tx);
            r.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            TextView x = Ui.text(this, "✕", 16, Ui.DIM);
            x.setPadding(Ui.dp(this, 14), Ui.dp(this, 10), Ui.dp(this, 14), Ui.dp(this, 10));
            x.setContentDescription("Take it off the list");
            x.setOnClickListener(v -> { Marks.remove(f.getName(), ln.start); Ui.dismiss(d[0]); show(); reviewLines(f); });
            r.addView(x);
            r.setOnClickListener(v -> { Ui.dismiss(d[0]); Intent it = new Intent(this, Player.class); it.putExtra("path", f.getPath()); it.putExtra("at", ln.start); startActivity(it); });
            Ui.add(l, r, 6);
        }
        Ui.add(l, Ui.flat(this, "Clear all " + ls.size(), v -> { Marks.clear(f.getName()); Ui.dismiss(d[0]); show(); }), 6);
        String ep = vepisode(f);
        d[0] = Ui.sheet(this, vtitle(f) + (ep.isEmpty() ? "" : " · " + ep.replace("Season ", "S").replace(" · Episode ", " E")), Ui.scroll(this, l), true);
        Guide.on(d[0], "reviewlines");
    }

    /** A book's cover (Covers): its own picture, the PC's, or a drawn one. */
    View bookCover(String id, String title, int wDp, int hDp) { return Covers.of(this, id, title, "", wDp, hDp); }

    /** A list row with a picture at its left: the row's own card background moves to the outside. */
    private View withPicture(LinearLayout item, View picture) {
        LinearLayout out = Ui.row(this);
        out.setGravity(Gravity.CENTER_VERTICAL);
        out.setBackground(item.getBackground());
        item.setBackground(null);
        out.setPadding(Ui.dp(this, 10), Ui.dp(this, 8), 0, Ui.dp(this, 8));
        ((LinearLayout.LayoutParams) picture.getLayoutParams()).rightMargin = Ui.dp(this, 2);
        out.addView(picture);
        out.addView(item, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        if (item.hasOnClickListeners()) out.setOnClickListener(v -> item.performClick());
        out.setOnLongClickListener(v -> item.performLongClick());
        item.setClickable(false); item.setLongClickable(false);
        return out;
    }

    /** A video's picture tile (a frame of it) at a size. */
    private View videoTile(File f, int wDp, int hDp) {
        float at = app.prefs().getFloat("vpos_" + f.getName(), 0), dur = app.prefs().getFloat("vdur_" + f.getName(), 0);
        int ep = Player.epOf(f).episode;
        View t = Thumbs.tile(this, f, ep >= 0 ? "Ep " + ep : vtitle(f), watched(f) ? 1f : dur > 30 ? at / dur : 0f);
        t.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(this, wDp), Ui.dp(this, hDp)));
        return t;
    }

    static String initialsOf(String s) { return initials(s); }

    private static String initials(String s) {
        StringBuilder b = new StringBuilder();
        for (String w : s.replaceAll("[^\\p{L}\\p{N} ]", " ").trim().split("\\s+")) {
            if (w.isEmpty()) continue;
            b.appendCodePoint(Character.toUpperCase(w.codePointAt(0)));
            if (b.length() >= 2) break;
        }
        return b.length() == 0 ? "?" : b.toString();
    }

    private List<File> queueSrc;                           // the list a video was chosen from (a series, a playlist): the ones after it play next

    void openVideo(File f) {
        Intent i = new Intent(this, Player.class);
        i.putExtra("path", f.getPath());
        if (queueSrc != null && app.flag("autonext", true)) {
            int k = queueSrc.indexOf(f);
            if (k >= 0 && k + 1 < queueSrc.size()) {
                String[] q = new String[queueSrc.size() - k - 1];
                for (int j = 0; j < q.length; j++) q[j] = queueSrc.get(k + 1 + j).getPath();
                i.putExtra("queue", q);
            }
        }
        startActivity(i);
    }
    void openBook(BookInfo bk) { Intent i = new Intent(this, Reader.class); i.putExtra("id", bk.id); startActivity(i); }

    // ================================================================ books
    private View books() {
        if (openBookId != null) for (BookInfo bk : bookList(app.lang())) if (bk.id.equals(openBookId)) { View v = ReadLib.book(this, bk); if (v != null) return v; }
        openBookId = null;
        if (inReaders()) {
            LinearLayout l = Ui.col(this);
            l.setPadding(Ui.dp(this, 16), 0, Ui.dp(this, 16), Ui.dp(this, 16));
            l.addView(backRow("Read", () -> { openMore = null; show(); }));
            return PcMore.readers(this, l);
        }
        return ReadLib.page(this);
    }

    void toBook(String id) { tab = "books"; openBookId = id; show(); }

    void closeBook() { openBookId = null; show(); }

    void pickBook() { pick(REQ_BOOK, new String[]{"*/*"}, false); }           // (Android has no name for most kinds of books: anything narrower would grey them out)

    void pickPhotos() {
        if (noReader()) return;
        Intent i = new Intent(Intent.ACTION_GET_CONTENT);
        i.setType("image/*");
        i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
        startActivityForResult(Intent.createChooser(i, "Photos of the pages"), REQ_PHOTO);
    }

    /** Opens a book at the start of a chapter. */
    void openAt(BookInfo bk, int chapter) {
        app.prefs().edit().putInt("rc_" + bk.id, chapter).putInt("rp_" + bk.id, 0).apply();
        openBook(bk);
    }

    static String hm(int s) { int m = Math.max(0, s) / 60; return m >= 60 ? (m / 60) + " h " + (m % 60) + " min" : m + " min"; }

    // ---- shelves and ratings of books (the PC Reader's, on the phone)
    private final Map<String, Object[]> rateCache = new java.util.HashMap<>();

    /** The PC says "" (reading), "done" or "retired"; the phone keeps 0, 1, 2. */
    static String shelfName(int n) { return n == 1 ? "done" : n == 2 ? "retired" : ""; }

    static int shelfNo(String s) { return "done".equals(s) ? 1 : "retired".equals(s) ? 2 : 0; }

    int shelfOf(String id) { return app.prefs().getInt("bshelf_" + id, 0); }

    /** The rows of a book (whole + chapters); worked out again when the known words or the book change. */
    List<com.batchmine.pocket.core.Rating.Row> rateRows(BookInfo bk, Book b) {
        String lang = bk.lang.isEmpty() ? app.lang() : bk.lang;
        WordStore ws = app.store(lang);
        Object stamp = ws.knownCount() + ":" + bk.stamp + ":" + app.dicts.list().size();
        Object[] hit = rateCache.get(bk.id);
        if (hit != null && stamp.equals(hit[0])) { @SuppressWarnings("unchecked") List<com.batchmine.pocket.core.Rating.Row> r = (List<com.batchmine.pocket.core.Rating.Row>) hit[1]; return r; }
        boolean plain = lang.equals("hr") && !app.dicts.has(lang);                         // no dictionary list to judge by: counts as read
        Map<String, Integer> memo = new java.util.HashMap<>();
        List<com.batchmine.pocket.core.Rating.Row> rows = com.batchmine.pocket.core.Rating.rate(b, w -> {
            if (plain) return 1;
            Integer m = memo.get(w);
            if (m != null) return m;
            int st;
            if (ws.isKnown(w)) st = 1;
            else {
                java.util.Set<String> c = app.dicts.candidates(w, lang);
                if (!app.dicts.listed(c, lang)) st = 0;
                else { st = 2; for (String x : c) if (ws.isKnown(x)) { st = 1; break; } }
            }
            memo.put(w, st);
            return st;
        });
        rateCache.put(bk.id, new Object[]{stamp, rows});
        return rows;
    }

    private void rateBook(BookInfo bk, java.util.function.Consumer<List<com.batchmine.pocket.core.Rating.Row>> then) {
        app.bg(() -> {
            try { List<com.batchmine.pocket.core.Rating.Row> rows = rateRows(bk, Book.read(bk.file)); app.post(() -> then.accept(rows)); }
            catch (IOException | RuntimeException e) { /* no rating for a book that cannot be read */ }
        });
    }

    /** Both counts, each switched on or off by itself, and the numbers of the book. */
    void ratingsDialog(BookInfo bk) {
        LinearLayout l = Ui.col(this);
        l.setPadding(Ui.dp(this, 12), 0, Ui.dp(this, 12), Ui.dp(this, 16));
        LinearLayout g = Ui.group(this);
        Ui.switchRow(g, "% of the words known", "Words you know, of all the words of the book", app.prefs().getBoolean("rate_words", true), (b, on) -> { app.prefs().edit().putBoolean("rate_words", on).apply(); });
        Ui.switchRow(g, "% of the sentences known in full", "Sentences (3 words or more) where you know every word", app.prefs().getBoolean("rate_sents", true), (b, on) -> { app.prefs().edit().putBoolean("rate_sents", on).apply(); });
        l.addView(g);
        TextView t = Ui.text(this, "counting…", 15, Ui.TEXT);
        t.setPadding(Ui.dp(this, 4), Ui.dp(this, 14), Ui.dp(this, 4), 0);
        l.addView(t);
        rateBook(bk, rows -> { com.batchmine.pocket.core.Rating.Row r = rows.get(0); t.setText(r.words == 0 ? "No words to rate yet." : r.wordsPct() + "% of " + r.words + " words known\n" + r.sentencesPct() + "% of " + r.sentences + " sentences known in full"); });
        Ui.sheet(this, bk.title, Ui.scroll(this, l), false);
    }

    void bookMenu(BookInfo bk) {
        int sh = shelfOf(bk.id);
        ReadLib.B b = ReadLib.of(this, bk);
        String who = b == null ? "" : b.author;
        String[] items = {"Edit the details\nTitle, author, stars, level, tags, description", "Cover: change it", "Contents", "Shelves\nShelves of your own", sh == 1 ? "Back to reading" : "Finished\nIt goes to the finished books", sh == 2 ? "Back to reading" : "Put away\nOut of the way, not deleted",
                "How the difficulty is counted…", "Delete this book"};
        Ui.actions(this, new Ui.Head(Covers.of(this, bk.id, bk.title, "", 44, 66), bk.title, who), items, w -> {
            EditInfo.Of of = b == null ? null : ReadLib.info(this, b);
            if (w == 0) { if (of != null) EditInfo.show(this, of, this::show); }
            else if (w == 1) { if (of != null) CoverPick.show(this, of.cover, this::show); }
            else if (w == 2) bookContents(bk);
            else if (w == 3) OwnShelves.of(this, bk.id, bk.lang.isEmpty() ? app.lang() : bk.lang);
            else if (w == 4) { app.prefs().edit().putInt("bshelf_" + bk.id, sh == 1 ? 0 : 1).putLong("bshelft_" + bk.id, System.currentTimeMillis()).apply(); show(); }
            else if (w == 5) { app.prefs().edit().putInt("bshelf_" + bk.id, sh == 2 ? 0 : 2).putLong("bshelft_" + bk.id, System.currentTimeMillis()).apply(); show(); }
            else if (w == 6) ratingsDialog(bk);
            else Ui.dialog(this).setTitle("Delete “" + bk.title + "”?").setMessage("The book is removed from the phone (the PC keeps its copy).")
                    .setPositiveButton("Delete", (d2, i) -> { bk.file.delete(); Audiobook.forget(bk.id); English.forget(bk.id); Stress.forget(bk.id); openBookId = null; show(); }).setNegativeButton("Keep", null).show();
        });
    }

    /** The page of one book: where you are, Continue, contents, rename, delete (like the PC's Library). */
    void bookContents(BookInfo bk) {
        app.bg(() -> {
            try {
                Book b = Book.read(bk.file);
                List<com.batchmine.pocket.core.Rating.Row> rows = rateRows(bk, b);
                com.batchmine.pocket.core.WordCount wc = Contents.count(b, bk.lang.isEmpty() ? app.lang() : bk.lang);
                app.post(() -> {
                    if (isFinishing()) return;
                    LinearLayout l = Ui.col(this);
                    l.setPadding(Ui.dp(this, 8), 0, Ui.dp(this, 8), Ui.dp(this, 12));
                    android.app.Dialog[] d = new android.app.Dialog[1];
                    int now = app.prefs().getFloat("rf_" + bk.id, 0) > 0 ? Reader.position(bk.id)[0] : -1;
                    View cur = Contents.rows(this, l, b, now, wc, k -> rows != null && k + 1 < rows.size() && rows.get(k + 1).words > 0 ? Ease.small(this, rows.get(k + 1).wordsPct()) : null, k -> { Ui.dismiss(d[0]); openAt(bk, k); });
                    android.widget.ScrollView sv = Ui.scroll(this, l);
                    d[0] = Ui.sheet(this, new Ui.Head(null, "Contents", bk.title), sv, true);
                    if (cur != null) sv.post(() -> sv.scrollTo(0, Math.max(0, cur.getTop() - sv.getHeight() / 3)));
                });
            } catch (IOException | RuntimeException e) { app.post(() -> Ui.toast(this, "Could not open the book")); }
        });
    }

    /** "‹ Videos": the way back from a series or book page. */
    View backRow(String name, Runnable back) {
        TextView b = Ui.text(this, "‹  " + name, 15, Ui.ACCENT);
        b.setPadding(Ui.dp(this, 4), Ui.dp(this, 12), Ui.dp(this, 16), Ui.dp(this, 12));
        b.setOnClickListener(v -> back.run());
        return Columns.across(b);
    }

    /** What the book list shows of a book; read once per file version (books can be megabytes). */
    static final class BookInfo {
        File file; long stamp; String id, title, orig, lang; int chapters; long chars;
    }

    private static final Map<String, BookInfo> bookCache = new java.util.concurrent.ConcurrentHashMap<>();

    /** What is known of the book file F without reading it (null: nothing), and forgetting it after F was changed. */
    static BookInfo known(File f) { BookInfo b = bookCache.get(f.getPath()); return b != null && b.stamp == f.lastModified() + f.length() ? b : null; }
    static void forget(File f) { bookCache.remove(f.getPath()); }

    static List<BookInfo> bookList(String lang) {
        App app = App.get();
        List<BookInfo> out = new ArrayList<>();
        File[] fs = app.dir("books").listFiles((d, n) -> n.endsWith(".json"));
        if (fs == null) return out;
        Arrays.sort(fs, (a, b) -> Long.compare(b.lastModified(), a.lastModified()));
        java.util.Set<String> aside = PcBooks.asideOf(lang);                     // copies of web pages nobody chose
        for (File f : fs) {
            if (!aside.isEmpty() && PcBooks.left(aside, f.getName().substring(0, f.getName().length() - 5))) continue;
            BookInfo bi = bookCache.get(f.getPath());
            if (bi == null || bi.stamp != f.lastModified() + f.length()) {
                try {
                    Book bk = Book.read(f);
                    bi = new BookInfo();
                    bi.file = f; bi.stamp = f.lastModified() + f.length(); bi.id = bk.id; bi.title = bk.title; bi.lang = bk.lang; bi.chapters = bk.chapters.size();
                    for (Book.Chapter c : bk.chapters) for (String p : c.paras) bi.chars += p.length();
                    bookCache.put(f.getPath(), bi);
                } catch (IOException | RuntimeException e) { continue; }
            }
            String own = app.prefs().getString("btitle_" + bi.id, "");           // a name you gave it here
            if (bi.orig == null) bi.orig = bi.title;
            bi.title = own.isEmpty() ? bi.orig : own;
            if (bi.lang.isEmpty() || bi.lang.equals(lang)) out.add(bi);
        }
        return out;
    }

    // ================================================================ videos
    private View videos() {
        if (openList != null) { View v = playlistPage(openList); if (v != null) return v; openList = null; }
        if (openPc != null) { View v = pcPage(openPc); if (v != null) return v; openPc = null; }
        if (openShow != null) { View v = showPage(openShow); if (v != null) return v; openShow = null; }
        LinearLayout l = Ui.col(this);
        l.setPadding(Ui.dp(this, 16), 0, Ui.dp(this, 16), Ui.dp(this, 16));
        // the same pages as Watch on the PC (21 Dec 2026)
        Kit.add(l, watchTabs(), 14);
        if (watchTab == 2) return watchNext(l);
        if (watchTab == 3) return watchDiscover(l);
        List<PcVideos.Series> pcs = pcSeries();
        java.util.Set<String> onPc = new java.util.HashSet<>();
        for (PcVideos.Series s : pcs) for (PcVideos.Item i : s.eps) if (i.here != null) onPc.add(i.here.getName());
        File[] fs = myVideos();
        if (fs != null) {                                                           // a video only streamed is shown with its series of the PC, not as one of the phone
            List<File> own = new ArrayList<>();
            for (File f : fs) if (!onPc.contains(f.getName()) || !Stream.isStream(f)) own.add(f);
            fs = own.toArray(new File[0]);
        }
        jobsCard(l);
        if (watchTab == 1) lostCard(l, fs);
        if (watchTab == 0) {
            WatchHome.add(this, l, pcs, fs);
            PcMore.coming(this, l, 3, () -> { watchTab = 2; show(); });
            if (fs != null && fs.length > 0 || !pcs.isEmpty()) Kit.add(l, Kit.actionCard(this, "Clip digest", "Short scenes of your videos, each with one new word. Swipe up for the next.", "Open", v -> Swipe.open(this)));
        } else WatchLib.add(this, l, pcs);
        if (watchTab == 1 || (fs == null || fs.length == 0) && pcs.isEmpty()) {     // the ways to add a video of your own
            if (!pcs.isEmpty()) Ui.add(l, Kit.sectionHead(this, "On this phone", null, null), 8);
            List<View> acts = new ArrayList<>();
            acts.add(Kit.assist(this, "+ Add a video", "Add a video", pcs.isEmpty(), v -> pick(REQ_VIDEO, new String[]{"video/*", "application/x-subrip", "text/vtt", "text/x-ssa", "application/octet-stream", "text/*"}, true)));
            if (YtDlp.here()) acts.add(Kit.assist(this, "YouTube link", "Download a video from YouTube", false, v -> YtGet.byLink(this)));
            acts.add(Kit.assist(this, "Folder", "Add a folder", false, v -> foldersMenu("video")));
            acts.add(Kit.assist(this, "Playlist", "New playlist", false, v -> newPlaylist(null, null)));
            Kit.add(l, strip(acts), 12);
        }
        if (fs == null || fs.length == 0) {
            if (pcs.isEmpty()) l.addView(Ui.hint(this, app.pc() == null ? "Link the PC and its videos show here, to stream or to copy. “Add a video” takes one from the phone, together with its subtitle files (.srt / .vtt / .ass): choose them all in one go."
                    : PcVideos.asked(app.lang()) ? PcVideos.offline ? "The PC does not answer. Its videos show here once it was reached." : "The PC has no videos in " + Kit.langName(app.lang()) + " yet." : "Asking the PC for its videos…"));
            else if (watchTab == 1) l.addView(Ui.hint(this, "Nothing here yet. Copy episodes from the PC for when you are away from it, or add a video of the phone."));
        } else {
            Map<String, List<File>> groups = showGroups(fs);
            List<File> singles = new ArrayList<>();
            for (File f : fs) { Shows.Ep e = Player.epOf(f); if (e.show.isEmpty() || !groups.containsKey(Shows.key(e.show))) singles.add(f); }
            List<String> keys = new ArrayList<>(groups.keySet());
            keys.sort((x, y) -> Long.compare(lastTouched(groups.get(y)), lastTouched(groups.get(x))));
            if (watchTab == 1) {
                if (keys.size() + singles.size() > 3) { LinearLayout bar = Ui.row(this); bar.addView(Kit.sorter(this, "own_sort", OWN_SORTS, this::show)); Ui.add(l, bar, 10); }
                int by = app.prefs().getInt("own_sort", 0);
                java.util.function.ToLongFunction<List<File>> of = v -> { long n = 0; for (File f : v) n = by == 3 ? n + f.length() : Math.max(n, by == 2 ? f.lastModified() : app.prefs().getLong("vpost_" + f.getName(), 0)); return n; };
                java.util.Comparator<List<File>> how = by == 1 ? (x, y) -> vtitle(x.get(0)).compareToIgnoreCase(vtitle(y.get(0))) : (x, y) -> Long.compare(of.applyAsLong(y), of.applyAsLong(x));
                keys.sort((x, y) -> how.compare(groups.get(x), groups.get(y)));
                singles.sort((x, y) -> how.compare(java.util.Collections.singletonList(x), java.util.Collections.singletonList(y)));
            }
            if (watchTab == 0) {                                                  // Home: what is on the phone, then what there is to hear
                List<String> in = new ArrayList<>();
                for (String k : keys) if (lastTouched(groups.get(k)) > 0) in.add(k);
                if (!in.isEmpty()) Ui.add(l, Kit.sectionHead(this, pcs.isEmpty() ? "Your series" : "On this phone", "All " + keys.size(), v -> { watchTab = 1; show(); }), 4);
                for (int i = 0; i < Math.min(pcs.isEmpty() ? 4 : 2, in.size()); i++) Ui.add(l, showCard(in.get(i), groups.get(in.get(i))), 8);
                if (in.isEmpty()) Kit.add(l, Kit.actionCard(this, fs.length + (fs.length == 1 ? " video" : " videos") + " on the phone", "Choose one in the Library.", "Library", v -> { watchTab = 1; show(); }));
                return Ui.scroll(this, l);
            }
            List<Lists.PL> pls = Lists.all();
            if (!pls.isEmpty()) {
                l.addView(Ui.title(this, "Playlists"));
                for (Lists.PL pl : pls) Ui.add(l, playlistCard(pl), 8);
            }
            if (!keys.isEmpty()) {
                l.addView(Ui.title(this, "Series"));
                List<String> sk = new ArrayList<>();
                for (String k : keys) sk.add("pseries:" + k);
                List<String> used = Details.tagsUsed(sk);
                if (!tagFilter.isEmpty() && !used.contains(tagFilter)) tagFilter = "";
                if (!used.isEmpty()) l.addView(Details.filterBar(this, used, tagFilter, t -> { tagFilter = t; show(); }));
                if (!tagFilter.isEmpty()) keys.removeIf(k -> !Details.hasTag("pseries:" + k, tagFilter));
            }
            for (String k : keys) Ui.add(l, showCard(k, groups.get(k)), 8);
            if (!singles.isEmpty()) l.addView(Ui.title(this, keys.isEmpty() ? "Videos" : "Single videos"));
            for (File f : singles) Ui.add(l, videoItem(f, false), 8);
        }
        return Ui.scroll(this, l);
    }

    // ---------------------------------------------------------------- the PC's videos: the main way to watch here (21 Dec 2026)
    List<PcVideos.Series> pcSeries() {
        if (app.pc() == null) return new ArrayList<>();
        PcVideos.refresh(app.lang(), false, () -> { if (isFinishing()) return; Convert.upkeep(this, app.lang()); if ("videos".equals(tab) || "home".equals(tab)) show(); });
        List<PcVideos.Series> all = PcVideos.series(app.lang());
        PcPics.keep(app.lang(), all, PcVideos.asked(app.lang()) && !PcVideos.offline && !PcPods.metered(this));
        return all;
    }

    /** Copies and transcriptions move on: the page is drawn again when one starts or ends, the numbers on it change by themselves. */
    private final Jobs.Listener jobs = state -> { if (state && !isFinishing() && "books".equals(tab) && openBookId == null) changedLater(); else if (state && !isFinishing() && ("videos".equals(tab) || "pods".equals(tab) || "settings".equals(tab) && "DICTIONARIES".equals(this.settingsSec))) show(); };

    void playPc(PcVideos.Series s, PcVideos.Item i) {
        List<Map<String, Object>> rest = new ArrayList<>();
        for (int k = s.eps.indexOf(i) + 1; k < s.eps.size() && rest.size() < 3; k++) if (s.eps.get(k).ep.episode >= 0) rest.add(s.eps.get(k).raw);
        Stream.play(this, i.raw, i.done ? 0 : -1, null, null, rest);
    }

    android.widget.FrameLayout pcPicture(int hDp, String fallback, float progress, String... pics) {
        FrameLayout fl = Thumbs.frame(this, fallback, progress);
        PcPics.into((android.widget.ImageView) fl.getChildAt(1), pics);
        if (hDp > 0) fl.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, hDp)));
        return Motion.grows(fl, "video:" + fallback);
    }

    /** Watch → Library, at one of its lists (SeriesSort.LISTS). */
    void toWatchList(int list) { WatchLib.at(list); watchTab = 1; show(); }

    /** One series of the PC: play the next episode at once, the next few to take along, and all episodes. */
    private View pcPage(String key) {
        PcVideos.Series found = null;
        for (PcVideos.Series x : pcSeries()) if (x.key.equals(key)) found = x;
        if (found == null) return null;
        final PcVideos.Series whole = found;
        WatchLib.S lib = WatchLib.series(this, java.util.Collections.singletonList(whole)).get(0);
        Map<String, Integer> knows = SeriesPage.known(this, app.lang());
        SeriesPage p = new SeriesPage(this);
        PcVideos.Series part = whole;
        if (whole.seasons()) {                                                     // as on the PC: a page for each season, open at the one you are in
            PcVideos.Item at = whole.next();
            int k = SeriesPage.season(key, at.place == null ? 0 : at.place.season.at);
            part = whole.only(k < whole.show.seasons.size() ? k : 0);
            if (part.eps.isEmpty()) part = whole;
            else for (PcShows.Season x : whole.show.seasons) { PcVideos.Series o = whole.only(x.at); if (!o.eps.isEmpty()) p.tabs.add(new SeriesPage.Tab(x.at, x.label, o.done(), o.total(), o == part || x.at == part.eps.get(0).place.season.at)); }
        }
        final PcVideos.Series s = part;
        PcVideos.Item n = s.next();
        PcShows.Season sea = n.place == null ? null : n.place.season;
        p.key = key;
        p.name = lib.name;
        p.film = s.eps.size() == 1 && p.tabs.isEmpty();
        p.done = s.done();
        p.total = s.total();
        p.next = s.eps.indexOf(n);
        p.known = p.tabs.isEmpty() || sea != null && sea.key.equals("series:" + Json.str(lib.pc.get("dir"), "")) ? lib.known : -1;
        if (p.known < 0) {                                                         // no number for the whole: that of its episodes
            int sum = 0, of = 0;
            for (PcVideos.Item i : s.eps) { int x = knows.getOrDefault(i.id, -1); if (x >= 0) { sum += x; of++; } }
            p.known = of == 0 ? -1 : sum / of;
        }
        p.more = lib.cards > 0 ? lib.cards + (lib.cards == 1 ? " card made" : " cards made") : "";
        List<String> frames = new ArrayList<>();
        for (int k = 0; k < s.eps.size() && frames.size() < 12; k++) frames.add("poster:" + s.eps.get(Math.floorMod(p.next + k, s.eps.size())).id);
        p.info = WatchLib.info(whole.folder(n), lib.pc, java.util.Arrays.asList(s.pictures()), frames, () -> { });
        if (sea != null) { p.info.pc = sea.meta; p.info.pckey = p.info.cover.pc = sea.key; }
        p.info.first = whole.name;
        p.info.title = p.info.cover.title = lib.name;
        p.info.rename = t -> SeriesPage.rename(whole.name, t);
        StringBuilder hints = new StringBuilder(s.eps.size() + " video files, e.g. ");
        for (int k = 0; k < Math.min(3, s.eps.size()); k++) hints.append(k > 0 ? "; " : "").append(s.eps.get(k).name);
        p.info.hints = hints.toString();
        List<String> broad = sea == null ? new ArrayList<>() : sea.pics("wide");
        broad.add("poster:" + n.id);
        if (sea != null) broad.addAll(sea.pics("card", "tall")); else broad.add("cover:" + n.sid);
        p.wide = broad.toArray(new String[0]);
        p.tall = s.pictures();
        p.back = () -> { openPc = null; show(); };
        p.play = () -> playPc(s, n);
        p.resume = (p.done >= p.total ? "Watch again" : n.pos > 5 && !n.done ? "Go on" : "Play") + (p.film ? "" : "  ·  " + n.label()) + (n.pos > 5 && !n.done ? "  ·  " + Ui.time(n.pos) : "");
        if (PcVideos.offline) p.offline = "The PC does not answer now: only the episodes on the phone play.";
        List<PcVideos.Item> next = s.toCopy(3), all = new ArrayList<>();
        long size = 0;
        for (PcVideos.Item i : s.eps) if (!i.copy) { all.add(i); size += i.size; }
        final long sz = size;
        Runnable copyAll = () -> Ui.dialog(this).setTitle(p.film ? "Copy this film?" : "Copy " + all.size() + " episodes?").setMessage(Ui.size(sz) + " goes to the phone. " + Ui.size(app.videoDir().getUsableSpace()) + " is free.").setPositiveButton("Copy", (d, w) -> copyPc(all)).setNegativeButton("Cancel", null).show();
        if (!next.isEmpty() && !p.film) p.acts.add(new SeriesPage.Act(R.drawable.ic_mn_down, next.size() == 1 ? "Copy the next" : "Copy next " + next.size(), "Copy the next episodes to the phone", () -> copyPc(next)));
        if (p.film && !all.isEmpty()) p.acts.add(new SeriesPage.Act(R.drawable.ic_mn_down, "Copy", "Copy the film to the phone, " + Ui.size(size), copyAll));
        if (!p.film) p.acts.add(new SeriesPage.Act(R.drawable.ic_pl_cc, "Subtitles", "Subtitles for every episode in one go", () -> SeasonSubs.pc(this, s, this::findSubs, this::makeSubs)));
        p.acts.add(new SeriesPage.Act(R.drawable.ic_rd_listen, "Only the talk", "Condensed audio: only what is said, as sound to listen to", () -> condensedPc(s)));
        int keep = Convert.keeps(whole);
        if (!p.film) p.acts.add(new SeriesPage.Act(keep > 0 ? R.drawable.ic_mn_check : R.drawable.ic_pl_repeat, keep > 0 ? "Keeps " + keep : "Keep next", "Keep the next episodes on the phone by itself", () -> {
            int[] ns = {0, 1, 2, 3, 5};
            String[] names = {"No, I copy them myself", "The next one", "The next 2", "The next 3", "The next 5"};
            int on = 0;
            for (int k = 0; k < ns.length; k++) if (ns[k] == keep) on = k;
            Ui.choose(this, "Always on the phone (over Wi-Fi; watched copies go)", names, on, k -> { Convert.keep(whole.key, ns[k]); Convert.upkeep(this, app.lang()); show(); });
        }));
        p.rest.add(new SeriesPage.Act(0, "Edit the details", "Name, stars, level, tags, description", () -> EditInfo.show(this, p.info, this::show)));
        p.rest.add(new SeriesPage.Act(0, "Cover: change it", "", () -> CoverPick.show(this, p.info.cover, this::show)));
        if (!all.isEmpty() && !p.film) p.rest.add(new SeriesPage.Act(0, "Copy all " + all.size() + " to the phone", Ui.size(size), copyAll));
        if (s.copies() > 0) {
            if (s.eps.size() > 1) p.rest.add(new SeriesPage.Act(0, "Take watched copies off the phone", "They stay on the PC", () -> tidyPc(s)));
            p.rest.add(new SeriesPage.Act(0, "Remove from the phone", "Every copy; nothing is deleted on the PC", () -> removeCopies(whole)));
        }
        for (PcVideos.Item i : s.eps) {
            float dur = i.here == null ? 0 : app.prefs().getFloat("vdur_" + i.here.getName(), 0);
            SeriesPage.Ep e = new SeriesPage.Ep();
            e.season = s.show != null ? 1 : i.ep.episode >= 0 ? Math.max(1, i.ep.season) : 0;          // (the PC says what a season is)
            e.no = i.ep.episode;
            e.title = i.ep.episode >= 0 ? i.title : i.label();
            e.done = i.done;
            e.known = knows.getOrDefault(i.id, -1);
            e.sub = (i.pos > 5 && !i.done ? dur > 30 ? Ui.time(Math.max(0, dur - i.pos)) + " left · " : "at " + Ui.time(i.pos) + " · " : "") + (i.subs() == 0 && !i.copy ? "no subtitles · " : "") + (i.copy ? "on the phone" : Ui.size(i.size));
            e.picture = pcPicture(0, i.label(), i.done ? 1f : dur > 30 ? (float) (i.pos / dur) : 0f, "poster:" + i.id);
            e.end = new CopyButton(i);
            e.play = () -> playPc(s, i);
            e.menu = () -> pcMenu(s, i);
            p.eps.add(e);
        }
        return p.view();
    }

    // ---------------------------------------------------------------- podcasts (21 Dec 2026)
    List<PcPods.Show> pods() {
        PcPods.refresh(app.lang(), false, () -> { if (isFinishing()) return; PcPods.upkeep(this, app.lang()); if ("pods".equals(tab) || "home".equals(tab)) show(); });
        return PcPods.shows(app.lang());
    }

    static String podState(PcPods.Ep e) {
        return e.done ? "✓ heard" : e.started() ? (e.dur > 30 ? Ui.time(Math.max(0, e.dur - e.pos)) + " left" : "at " + Ui.time(e.pos)) : e.dur > 0 ? Ui.time(e.dur) : "";
    }

    FrameLayout podPicture(PcPods.Show s, float progress) { return pcPicture(0, s.title, progress, "podcover:" + s.id); }

    /** One episode. MIXED: it stands between those of other shows (it says which show it is from). */
    View podRow(PcPods.Ep e, boolean mixed) {
        List<String> bits = new ArrayList<>();
        if (mixed) bits.add(e.show.title);
        else if (e.date > 0 && !e.show.series()) bits.add(new java.text.SimpleDateFormat("d MMM", Locale.getDefault()).format(new java.util.Date(e.date * 1000)));
        String st = podState(e);
        if (!st.isEmpty()) bits.add(st);
        if (e.lines()) bits.add("transcript");
        if (e.copy) bits.add(Ui.size(e.size));
        View pic = mixed ? Kit.sized(podPicture(e.show, e.dur > 30 ? (float) (e.pos / e.dur) : 0f), 56, 56) : null;
        return Kit.pictureRow(this, pic, e.title, android.text.TextUtils.join(" · ", bits), new PodButton(e), v -> PcPods.play(this, e, -1), v -> { podMenu(e); return true; });
    }

    private void podMenu(PcPods.Ep e) {
        List<String> names = new ArrayList<>(); List<Runnable> acts = new ArrayList<>();
        names.add("▶  Play from the start"); acts.add(() -> PcPods.play(this, e, 0));
        names.add(e.copy ? "Take it off the phone" : "↓  Copy to the phone"); acts.add(() -> { if (e.copy) { PcPods.drop(e); show(); } else PcPods.copy(this, java.util.Collections.singletonList(e)); });
        names.add("Add to the listening queue"); acts.add(() -> Later.pod(this, e, false, this::changed));
        names.add("Play it next\nIn the listening queue"); acts.add(() -> Later.pod(this, e, true, this::changed));
        if (e.here != null) { names.add(e.done ? "Mark as not heard" : "Mark as heard"); acts.add(() -> { markWatched(e.here, !e.done); show(); }); }
        if (e.here != null && !e.lines()) { names.add("Make a transcript…"); acts.add(() -> makeSubs(e.here)); }
        Ui.actions(this, new Ui.Head(Kit.sized(podPicture(e.show, 0f), 52, 52), e.title, e.show.title), names.toArray(new String[0]), k -> acts.get(k).run());
    }

    /** The Listen tab, or the page of one podcast. */
    private View listen() {
        if (openPod != null) { View v = podPage(openPod); if (v != null) return v; openPod = null; }
        LinearLayout l = Ui.col(this);
        l.setPadding(Ui.dp(this, 16), 0, Ui.dp(this, 16), Ui.dp(this, 16));
        return PodPage.view(this, l);
    }

    private int podShown = 40;

    /** One podcast: go on, the next few to take along, and its episodes. */
    private View podPage(String id) {
        PcPods.Show found = null;
        for (PcPods.Show x : pods()) if (x.id.equals(id)) found = x;
        if (found == null) return null;
        final PcPods.Show s = found;
        LinearLayout l = Ui.col(this);
        l.setPadding(Ui.dp(this, 16), 0, Ui.dp(this, 16), Ui.dp(this, 24));
        l.addView(backRow("Listen", () -> { openPod = null; podShown = 40; show(); }));
        PcPods.Ep n = s.next();
        Kit.add(l, PodPage.hero(this, n, n.started() ? "Continue" : n.done ? "Listen again" : s.series() ? "Next" : "Newest"), 12);
        if (PcPods.offline) Ui.add(l, Ui.hint(this, "The PC does not answer now. Episodes on the phone play, and so do those with an address on the internet."), 8);
        List<View> acts = new ArrayList<>();
        List<PcPods.Ep> next = s.toCopy(3), all = s.toCopy(50);
        if (!next.isEmpty()) acts.add(Kit.assist(this, "↓ Next " + next.size(), "Copy the next episodes to the phone", true, v -> PcPods.copy(this, next)));
        if (all.size() > next.size()) acts.add(Kit.assist(this, "↓ Next " + all.size(), "Copy more episodes to the phone", false, v -> PcPods.copy(this, all)));
        int keep = PcPods.keeps(s.id);
        acts.add(Kit.assist(this, keep > 0 ? "Keeps " + keep : "Keep new ones…", s.series() ? "Keep the next episodes on the phone by itself" : "Keep the newest episodes on the phone by itself", false, v -> {
            int[] ns = {0, 1, 2, 3, 5, 10};
            String[] names = s.series() ? new String[]{"No, I copy them myself", "The next one", "The next 2", "The next 3", "The next 5", "The next 10"}
                    : new String[]{"No, I copy them myself", "The newest one", "The newest 2", "The newest 3", "The newest 5", "The newest 10"};
            int on = 0;
            for (int k = 0; k < ns.length; k++) if (ns[k] == keep) on = k;
            Ui.choose(this, "Always on the phone (over Wi-Fi; heard ones go)", names, on, k -> { PcPods.keep(s.id, ns[k]); PcPods.upkeep(this, app.lang()); show(); });
        }));
        if (s.copies() > 0) acts.add(Kit.assist(this, "Tidy up", "Take heard copies off the phone", false, v -> {
            int k = 0;
            for (PcPods.Ep e : s.eps) if (e.copy && e.done) { PcPods.drop(e); k++; }
            Ui.toast(this, k == 0 ? "None of the copies is heard yet" : k + (k == 1 ? " heard episode" : " heard episodes") + " taken off the phone");
            show();
        }));
        if (s.src.equals("feed")) acts.add(Kit.assist(this, "Stop following", "Stop following this podcast", false, v ->
                Ui.dialog(this).setTitle("Stop following " + s.title + "?").setMessage("It leaves the list here" + (app.pc() == null ? "" : " and on the PC") + (s.copies() > 0 ? ", and its copies leave the phone" : "") + ".")
                        .setPositiveButton("Stop following", (d, w) -> { PcPods.leave(app.lang(), s); openPod = null; show(); }).setNegativeButton("Keep", null).show()));
        Kit.add(l, strip(acts), 12);
        List<PcPods.Ep> eps = new ArrayList<>(s.eps);
        if (eps.size() > 3) {
            String[] by = s.series() ? new String[]{"In order", "Last one first", "Shortest first", "Longest first", "Not heard first"} : new String[]{"Newest first", "Oldest first", "Shortest first", "Longest first", "Not heard first"};
            int k = app.prefs().getInt("podsort_" + s.id, 0);
            if (k == 1) java.util.Collections.reverse(eps); else if (k == 4) eps.sort(java.util.Comparator.comparing(e -> e.done)); else if (k > 1) PodPage.order(eps, k);
            LinearLayout bar = Ui.row(this);
            bar.addView(Kit.sorter(this, "podsort_" + s.id, by, this::show));
            Ui.add(l, bar, 10);
        }
        for (PcPods.Ep e : eps.subList(0, Math.min(podShown, eps.size()))) Ui.add(l, podRow(e, false), 8);
        if (s.eps.size() > podShown) Ui.add(l, Ui.small(this, "More episodes (" + (s.eps.size() - podShown) + ")", v -> { podShown += 60; show(); }), 8);
        return Ui.scroll(this, l);
    }

    /** ↓ copies an episode, then how far it is (tap: stop), ✓ when it is on the phone. */
    private final class PodButton extends RowButton {
        private final PcPods.Ep e;
        PodButton(PcPods.Ep e) { this.e = e; jobs(false); }
        @Override String job() { return e.job(); }
        @Override boolean copied() { return e.copy; }
        @Override String subject() { return e.title; }
        @Override void take() { PcPods.copy(MainActivity.this, java.util.Collections.singletonList(e)); }
        @Override void remove() {
            Ui.dialog(MainActivity.this).setTitle("Take this episode off the phone?").setMessage(e.title + " (" + Ui.size(e.size) + "). It stays in the list, and where you stopped is kept.")
                    .setPositiveButton("Take it off", (d, w) -> { PcPods.drop(e); show(); }).setNegativeButton("Keep", null).show();
        }
    }

    /** Condensed audio of a series of the PC: which episodes? */
    private void condensedPc(PcVideos.Series s) {
        List<PcVideos.Item> left = new ArrayList<>(), all = new ArrayList<>();
        int from = Math.max(0, s.eps.indexOf(s.next()));
        for (int k = 0; k < s.eps.size(); k++) { PcVideos.Item i = s.eps.get(k); if (i.subs() == 0) continue; all.add(i); if (k >= from) left.add(i); }
        if (all.isEmpty()) { Ui.alert(this, "Condensed audio", "It is cut by the subtitles, and these episodes have none on the PC yet."); return; }
        List<String> names = new ArrayList<>(); List<List<PcVideos.Item>> what = new ArrayList<>();
        List<PcVideos.Item> seen = new ArrayList<>();
        for (PcVideos.Item i : all) if (i.done) seen.add(i);
        if (left.size() > 3) { names.add("The next 3 episodes"); what.add(left.subList(0, 3)); }
        if (!left.isEmpty()) { names.add("From " + left.get(0).label() + " on (" + left.size() + ")"); what.add(left); }
        if (!seen.isEmpty()) { names.add("Those I have watched, to hear again (" + seen.size() + ")"); what.add(seen); }
        if (all.size() > left.size()) { names.add("All " + all.size()); what.add(all); }
        Ui.choose(this, "Condensed audio: only what is said", names.toArray(new String[0]), -1, k -> PcPods.condensed(this, what.get(k)));
    }

    private void copyPc(List<PcVideos.Item> is) {
        List<Map<String, Object>> vs = new ArrayList<>();
        for (PcVideos.Item i : is) vs.add(i.raw);
        Stream.copy(this, vs);
    }

    /** The button at the end of an episode of the PC: ↓ copies it, then how far it is (tap: stop), ✓ when it is on the phone. */
    private final class CopyButton extends RowButton {
        private final PcVideos.Item i;
        CopyButton(PcVideos.Item i) { this.i = i; jobs(false); }
        @Override String job() { return i.job(); }
        @Override boolean copied() { return i.copy; }
        @Override String subject() { return i.subject(); }
        @Override void take() { copyPc(java.util.Collections.singletonList(i)); }
        @Override void remove() { removeCopy(i); }
    }

    private abstract class RowButton extends android.widget.TextView implements Jobs.Listener {
        abstract String job();
        abstract boolean copied();
        abstract String subject();
        abstract void take();
        abstract void remove();

        RowButton() {
            super(MainActivity.this);
            setGravity(Gravity.CENTER);
            setTypeface(Ui.medium());
            setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(MainActivity.this, 48), Ui.dp(MainActivity.this, 48)));
            setBackground(Ui.press(0x00000000, 0, Ui.dp(MainActivity.this, 24)));
        }

        @Override public void jobs(boolean state) {
            Jobs.Job j = Jobs.get(job());
            boolean on = j != null && j.active();
            setTextSize(on ? 13 : 20);
            setText(on ? (j.state.equals("waiting") ? "…" : j.percent + "%") : IconSpan.of(MainActivity.this, copied() ? "✓" : "↓"));
            setTextColor(on || copied() ? Ui.ACCENT : Ui.DIM);
            setContentDescription(on ? "Copying, stop" : copied() ? "On the phone" : "Copy to the phone");
            setOnClickListener(v -> {
                if (on) Ui.choose(MainActivity.this, "Copying: " + subject(), new String[]{"Stop (it goes on from there next time)"}, -1, x -> Jobs.cancel(job()));
                else if (copied()) remove();
                else take();
            });
        }

        @Override protected void onAttachedToWindow() { super.onAttachedToWindow(); Jobs.listen(this); }
        @Override protected void onDetachedFromWindow() { super.onDetachedFromWindow(); Jobs.unlisten(this); }
    }

    private void removeCopy(PcVideos.Item i) {
        Ui.dialog(this).setTitle("Take this copy off the phone?").setMessage(i.subject() + " (" + Ui.size(i.size) + "). It stays on the PC, and where you stopped is kept.")
                .setPositiveButton("Take it off", (d, w) -> { dropCopy(i); show(); }).setNegativeButton("Keep", null).show();
    }

    private void dropCopy(PcVideos.Item i) {
        if (i.here != null && i.copy) dropFile(i.here);
    }

    /** Takes a video off the phone: its file (or its link), its subtitles, its picture. Where you stopped is kept. */
    static void dropFile(File f) {
        Jobs.cancel(Transcribe.job(f));
        for (File s : Player.subsOf(f)) s.delete();
        Convert.forget(f);
        Thumbs.file(f).delete();
        f.delete();
    }

    /** Asks, then takes these videos off the phone. */
    private void removeVideos(String what, List<File> fs, Runnable then) {
        long size = 0;
        int links = 0, streams = 0;
        for (File f : fs) { if (!f.getName().endsWith(".vlink")) size += f.length(); else if (Stream.isStream(f)) streams++; else links++; }
        String msg = (size > 0 ? Ui.size(size) + " gets free. " : "") + "Their subtitles here go, too."
                + (links > 0 ? "\n\n" + (links == fs.size() ? "They are" : links + " of them are") + " only linked: a video file in a folder of your phone stays there." : "")
                + (streams > 0 || size > 0 && app.pc() != null ? "\n\nNothing is deleted on the PC." : "");
        Ui.dialog(this).setTitle("Remove " + what + " from the phone?").setMessage(msg).setNegativeButton("Keep", null)
                .setPositiveButton("Remove", (d, w) -> { for (File f : fs) dropFile(f); lost = null; if (then != null) then.run(); show(); Ui.toast(this, fs.size() == 1 ? "Removed" : fs.size() + " videos removed"); }).show();
    }

    /** Every copy of a PC series; it also stops keeping its next episodes here, or they would come back. */
    private void removeCopies(PcVideos.Series s) {
        List<File> fs = new ArrayList<>();
        for (PcVideos.Item i : s.eps) if (i.copy) fs.add(i.here);
        removeVideos(fs.size() == 1 ? "“" + s.name + "”" : "all " + fs.size() + " copies of “" + s.name + "”", fs, () -> { for (PcVideos.Item i : s.eps) Jobs.cancel(i.job()); Convert.keep(s.key, 0); });
    }

    // the videos whose file is gone (a link to a file that was deleted, a streamed one the PC does not list any more); looked for in the background
    private volatile List<File> lost;
    private long lostAt;

    private boolean isLost(File f) {
        if (!f.getName().endsWith(".vlink")) return false;
        if (!Stream.isStream(f)) return linkSize(f) < 0;
        String l = vlang(f), id = Stream.idOf(f);
        return !id.isEmpty() && l.equals(app.lang()) && !PcVideos.has(l, id);
    }

    private void lostCard(LinearLayout l, File[] fs) {
        long now = System.currentTimeMillis();
        if (fs != null && (lost == null || now - lostAt > 60000)) {
            lostAt = now;
            List<File> was = lost;
            java.util.Set<File> streams = new java.util.HashSet<>();
            for (File f : fs) if (Stream.isStream(f) && isLost(f)) streams.add(f);                 // (the PC's list is read on the screen's thread)
            app.bg(() -> {
                List<File> out = new ArrayList<>(streams);
                for (File f : fs) if (!Stream.isStream(f) && isLost(f)) out.add(f);
                app.post(() -> { lost = out; if (!isFinishing() && "videos".equals(tab) && !out.equals(was == null ? new ArrayList<File>() : was)) show(); });
            });
        }
        List<File> gone = new ArrayList<>();
        if (lost != null) for (File f : lost) if (f.isFile()) gone.add(f);
        if (gone.isEmpty()) return;
        Kit.add(l, Kit.actionCard(this, gone.size() + (gone.size() == 1 ? " video has" : " videos have") + " no file any more", "The file was deleted or moved, on the phone or on the PC. (Is it on a memory card that is out? Then keep them.)", "Remove",
                v -> removeVideos(gone.size() == 1 ? "“" + vtitle(gone.get(0)) + "”" : gone.size() + " videos without a file", gone, null)), 12);
    }

    private void tidyPc(PcVideos.Series s) {
        List<PcVideos.Item> old = new ArrayList<>();
        long size = 0;
        for (PcVideos.Item i : s.eps) if (i.copy && i.done) { old.add(i); size += i.size; }
        if (old.isEmpty()) { Ui.toast(this, "None of the copies is watched yet"); return; }
        Ui.dialog(this).setTitle("Take " + old.size() + " watched off the phone?").setMessage(Ui.size(size) + " gets free. They stay on the PC.")
                .setPositiveButton("Take them off", (d, w) -> { for (PcVideos.Item i : old) dropCopy(i); show(); }).setNegativeButton("Keep", null).show();
    }

    private void pcMenu(PcVideos.Series s, PcVideos.Item i) {
        List<String> names = new ArrayList<>(); List<Runnable> acts = new ArrayList<>();
        names.add("▶  Play from the start"); acts.add(() -> Stream.play(this, i.raw, 0, null, null));
        if (app.pc() != null) { names.add("Play on the PC\nWith the phone as its remote"); acts.add(() -> Remote.play(this, i.id)); }
        names.add(i.copy ? "Take the copy off the phone" : "↓  Copy to the phone"); acts.add(() -> { if (i.copy) removeCopy(i); else copyPc(java.util.Collections.singletonList(i)); });
        if (i.subs() > 0) { names.add("Condensed audio to the phone (only what is said)"); acts.add(() -> PcPods.condensed(this, java.util.Collections.singletonList(i))); }
        String ql = app.lang();
        names.add("Add to the listening queue\nOnly its sound, after what is in there"); acts.add(() -> Later.put(this, () -> Later.video(i.here != null ? i.here : Stream.link(i.raw, -1, null, null), i.subject(), SeriesPage.shown(s.name), ql, "poster:" + i.id), false, this::changed));
        if (i.here != null) { names.add(i.done ? "Mark as not watched" : "Mark as watched"); acts.add(() -> { markWatched(i.here, !i.done); show(); }); }
        if (i.here != null) { names.add("Find subtitles on the internet"); acts.add(() -> findSubs(i.here)); names.add("Make subtitles…"); acts.add(() -> makeSubs(i.here)); }
        Ui.actions(this, new Ui.Head(Kit.sized(pcPicture(0, i.label(), 0f, "poster:" + i.id), 84, 48), i.subject(), SeriesPage.shown(s.name)), names.toArray(new String[0]), k -> acts.get(k).run());
    }

    private void markWatched(File f, boolean done) {
        android.content.SharedPreferences.Editor ed = app.prefs().edit().putBoolean("vdone_" + f.getName(), done).putLong("vpost_" + f.getName(), System.currentTimeMillis());
        if (!done) ed.putFloat("vpos_" + f.getName(), 0);
        ed.apply();
    }

    /** What is being copied or transcribed now, and what did not work. */
    void jobsCard(LinearLayout l) {
        for (Jobs.Job j : Jobs.all()) {
            if (j.state.equals("failed"))
                {
                LinearLayout c = Kit.card(this, null);
                c.addView(Ui.text(this, "Not finished: " + j.title, 15, Ui.TEXT));
                c.addView(Ui.text(this, j.error, 13, Ui.DIM));
                Flow fl = new Flow(this, 8);
                fl.setPadding(0, Ui.dp(this, 10), 0, 0);
                fl.addView(Kit.assist(this, "Try again", "Try again: " + j.title, true, v -> { Jobs.again(this, j); show(); }));
                fl.addView(Kit.assist(this, "Close", "Close this message", false, v -> { Jobs.cancel(j.id); show(); }));
                c.addView(fl);
                Ui.add(l, c, 10);
            }
        }
        int n = Jobs.active();
        if (n == 0) return;
        LinearLayout c = Kit.card(this, null);
        TextView t = Ui.text(this, "", 14, Ui.TEXT), s = Ui.text(this, "", 12, Ui.DIM);
        Ui.oneLine(t);
        c.addView(t); c.addView(s);
        Jobs.Listener draw = x -> {
            Jobs.Job run = Jobs.shown();
            int more = Jobs.active() - (run == null ? 0 : 1);
            t.setText(run == null ? "Getting ready…" : run.title);
            s.setText(run == null ? "" : run.percent + "% · " + run.note + (more > 0 ? " · " + more + " more" : ""));
        };
        draw.jobs(false);
        c.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(View v) { Jobs.listen(draw); }
            @Override public void onViewDetachedFromWindow(View v) { Jobs.unlisten(draw); }
        });
        c.setOnClickListener(v -> Ui.choose(this, "Copying and transcribing", new String[]{"Stop everything"}, -1, k -> { for (Jobs.Job j : Jobs.all()) if (j.active()) Jobs.cancel(j.id); }));
        Ui.add(l, c, 12);
    }

    private int watchTab;                                  // 0 Home, 1 Library, 2 Up next, 3 Discover

    private static final String[] OWN_SORTS = {"Watched last", "By name", "Added last", "Biggest first"};

    private View watchTabs() {
        return Kit.tabs(this, new String[]{"Home", "Library", "Up next", "Discover"}, watchTab, i -> { watchTab = i; show(); });
    }

    /** Up next: the next episode of each series you are in, your playlists, and the PC's To watch list. */
    private View watchNext(LinearLayout l) {
        File[] fs = myVideos();
        int n = 0;
        java.util.Set<String> had = new java.util.HashSet<>();
        for (PcVideos.Series s : pcSeries()) {                                    // the PC's series you are in come first
            PcVideos.Item i = s.next();
            had.add(Shows.key(s.name));
            if (s.touched() == 0 || i.done || s.eps.size() < 2 || n >= 12) continue;
            if (n++ == 0) Ui.add(l, Kit.sectionHead(this, "Next episodes", null, null), 8);
            Ui.add(l, Kit.pictureRow(this, Kit.sized(pcPicture(0, s.name, 0f, s.frame(i)), 104, 58), s.name, i.subject() + (i.pos > 5 ? " · at " + Ui.time(i.pos) : ""), new CopyButton(i), v -> playPc(s, i), v -> { openPc = s.key; show(); return true; }), 8);
        }
        if (fs != null) {
            Map<String, List<File>> groups = showGroups(fs);
            List<String> keys = new ArrayList<>(groups.keySet());
            keys.sort((x, y) -> Long.compare(lastTouched(groups.get(y)), lastTouched(groups.get(x))));
            for (String k : keys) {
                List<File> eps = groups.get(k);
                File nx = nextEpisode(eps);
                if (nx == null || watched(nx) || lastTouched(eps) == 0 || had.contains(k)) continue;
                if (n++ == 0) Ui.add(l, Kit.sectionHead(this, "Next episodes", null, null), 8);
                Ui.add(l, Kit.pictureRow(this, videoTile(nx, 104, 58), showName(eps), Player.epOf(nx).longLabel(), null, v -> openVideo(nx), null), 8);
            }
        }
        PcMore.coming(this, l, 0, null);
        List<Lists.PL> pls = Lists.all();
        if (!pls.isEmpty()) Ui.add(l, Kit.sectionHead(this, "Playlists", null, null), 8);
        for (Lists.PL pl : pls) Ui.add(l, playlistCard(pl), 8);
        if (app.pc() != null) Kit.add(l, Kit.actionCard(this, "To watch", "Your list on the PC, and its Up next", "Open", v -> PcLists.toWatch(this)));
        else if (n == 0 && pls.isEmpty()) l.addView(Ui.hint(this, "The next episode of each series you have started waits here."));
        return Ui.scroll(this, l);
    }

    /** Discover: what the PC has to offer. */
    private View watchDiscover(LinearLayout l) {
        if (app.pc() == null) {
            Kit.add(l, Kit.actionCard(this, "Link the PC", "Its videos, clips and lists then show here.", "Link", v -> toSettings()));
            return Ui.scroll(this, l);
        }
        List<View> ts = new ArrayList<>();
        ts.add(Kit.tool(this, R.drawable.ic_q_list, "MyAnime\u00adList", "Watching and Plan to watch, with how much you understand", null, v -> PcLists.mal(this)));
        ts.add(Kit.tool(this, R.drawable.ic_mn_search, "Search lines", "in every video and book on the PC", null, v -> PcMedia.search(this, null)));
        ts.add(Kit.tool(this, R.drawable.ic_mn_clip, "Saved clips", "from the PC and the phone", null, v -> PcLists.clips(this)));
        ts.add(Kit.tool(this, R.drawable.ic_q_screen, "Remote", "for mpv and the Player on the PC", null, v -> Remote.open(this)));
        Kit.add(l, Kit.tools(this, 4, ts));
        PcMore.youtube(this, l);
        return Ui.scroll(this, l);
    }

    /** The videos that belong to one show (two or more files with the same show name), episodes in order. */
    private Map<String, List<File>> showGroups(File[] fs) {
        Map<String, List<File>> m = new java.util.LinkedHashMap<>();
        for (File f : fs) {
            Shows.Ep e = Player.epOf(f);
            if (!e.show.isEmpty()) m.computeIfAbsent(Shows.key(e.show), k -> new ArrayList<>()).add(f);
        }
        m.values().removeIf(x -> x.size() < 2);
        for (List<File> x : m.values()) x.sort((p, q) -> {
            Shows.Ep a = Player.epOf(p), b = Player.epOf(q);
            return a.order() != b.order() ? Long.compare(a.order(), b.order()) : p.getName().compareToIgnoreCase(q.getName());
        });
        return m;
    }

    private long lastTouched(List<File> eps) {
        long t = 0;
        for (File f : eps) t = Math.max(t, app.prefs().getLong("vpost_" + f.getName(), 0));
        return t;
    }

    boolean watched(File f) { return app.prefs().getBoolean("vdone_" + f.getName(), false); }

    /** The episode to go on with: the one you left in the middle, else the first not watched after the last watched one. */
    private File nextEpisode(List<File> eps) {
        File mid = null; long best = -1;
        for (File f : eps) {
            float at = app.prefs().getFloat("vpos_" + f.getName(), 0);
            long t = app.prefs().getLong("vpost_" + f.getName(), 0);
            if (!watched(f) && at > 5 && t > best) { mid = f; best = t; }
        }
        if (mid != null) return mid;
        int last = -1;
        for (int i = 0; i < eps.size(); i++) if (watched(eps.get(i))) last = i;
        for (int i = last + 1; i < eps.size(); i++) if (!watched(eps.get(i))) return eps.get(i);
        for (File f : eps) if (!watched(f)) return f;
        return eps.get(0);
    }


    // ---- which language a video is for, and how it is named
    /** The language a video belongs to: the one chosen when it was added, else from its subtitle files (the learning language, not English), else "" (unknown). */
    private static String vlang(File f) {
        String own = App.get().prefs().getString("vlang_" + f.getName(), "");
        if (!own.isEmpty()) return own;
        java.util.Set<String> found = new java.util.LinkedHashSet<>();
        for (File sf : Player.subsOf(f)) found.add(Player.guessLang(sf.getName()));
        return SubLang.ofVideo(found);
    }

    /** The videos for the language on show (podcast episodes have their own page); videos whose language is not known yet appear everywhere (long-press → Set language). */
    File[] myVideos() { return videosIn(app.lang()); }

    static File[] videosIn(String cur) {
        App app = App.get();
        List<File> out = new ArrayList<>();
        for (File f : Vids.all()) if (app.prefs().getString("vpod_" + f.getName(), "").isEmpty()) { String l = vlang(f); if (l.isEmpty() || l.equals(cur)) out.add(f); }
        return out.toArray(new File[0]);
    }

    /** Subtitles for a video from the internet: the PC does the searching (its sources and keys); the phone keeps the file next to the video. */
    private void findSubs(File f) {
        PcLink pc = app.pc();
        Shows.Ep e = Player.epOf(f);
        String name = vtitle(f);
        String lang = vlang(f).isEmpty() ? app.lang() : vlang(f);
        if (lang.equals("en") && !app.lang().equals("en")) lang = app.lang();
        final String lg = lang;
        Ui.toast(this, "Searching for " + lg.toUpperCase(Locale.ROOT) + " subtitles…");
        app.bg(() -> {
            try {
                Map<String, Object> r;
                try {
                    if (pc == null) throw new IOException("no PC");
                    String q = "/api/pocket/subsearch?lang=" + PcLink.enc(lg) + "&q=" + PcLink.enc(name)
                            + (e.episode >= 0 ? "&season=" + Math.max(e.season, 0) + "&episode=" + e.episode : "");
                    r = pc.get(q, 60000);
                } catch (IOException viaPc) {                     // no PC (or it does not answer): the phone searches by itself
                    com.batchmine.pocket.core.SubSearch.Query sq = new com.batchmine.pocket.core.SubSearch.Query();
                    sq.name = com.batchmine.pocket.core.Shows.pretty(name);
                    if (e.episode >= 0) { sq.season = Math.max(e.season, 0); sq.episode = e.episode; }
                    List<String> notes = new ArrayList<>();
                    List<Map<String, Object>> found = com.batchmine.pocket.core.SubSearch.search(sq, lg, app.prefs().getString("subdl_key", ""), app.prefs().getString("jimaku_key", ""), notes);
                    for (Map<String, Object> x : found) x.put("direct", true);
                    r = new java.util.LinkedHashMap<>();
                    r.put("results", new ArrayList<Object>(found));
                    r.put("notes", new ArrayList<Object>(notes));
                    r.put("has_key", !app.prefs().getString("subdl_key", "").isEmpty());
                }
                final Map<String, Object> res = r;
                List<Object> rs = Json.arr(res.get("results"));
                app.post(() -> {
                    if (rs.isEmpty()) {
                        List<Object> notes = Json.arr(res.get("notes"));
                        Ui.alert(this, "No subtitles found", "Nothing for “" + name + "” in " + lg.toUpperCase(Locale.ROOT) + (notes.isEmpty() ? "." : ".\n\n" + android.text.TextUtils.join("\n", notes))
                                + (Json.str(res.get("has_key"), "").equals("false") || Boolean.FALSE.equals(res.get("has_key")) ? "\n\nAdd a SubDL or OpenSubtitles key on the PC (Settings) for more sources." : ""));
                        return;
                    }
                    int n = Math.min(40, rs.size());
                    String[] items = new String[n];
                    for (int i = 0; i < n; i++) {
                        Map<String, Object> x = Json.obj(rs.get(i));
                        items[i] = Json.str(x.get("name"), "?") + (Boolean.TRUE.equals(x.get("full_season")) ? "  · whole season" : "") + "  · " + Json.str(x.get("source"), "");
                    }
                    Ui.choose(this, "Subtitles for " + name + (e.episode >= 0 ? " · " + e.label() : ""), items, -1, i -> getSub(f, lg, Json.obj(rs.get(i)), e));
                });
            } catch (RuntimeException ex) { app.post(() -> Ui.alert(this, "Could not search", ex.toString())); }
        });
    }

    /** Transcripts: the phone cannot run Whisper, but the PC can. It is asked to make the subtitles of this video (when it has the video), else the
     *  phone sends only the SOUND, made small (mono, 16 kHz, about 24 kbit/s: Whisper needs no more), and the phone asks every 20 seconds
     *  until the subtitles are there, then keeps the file next to the video. */
    /** How the PC makes the subtitles (8 Dec 2026): Whisper on the PC, or Groq / Azure in the cloud with the PC's keys; and a translation too. */
    private String trAsr = "", trTo = "";

    /** Every way there is now: the PC when it answers, and Groq / Azure straight from the phone with a key kept here (they work with the PC off). */
    private void makeSubs(File f) {
        PcLink pc = app.pc();
        if (pc != null) Ui.toast(this, "Looking for the PC…");
        app.bg(() -> {
            Map<String, Object> c = null;
            if (pc != null) try { c = pc.get("/api/pocket/cloud", 6000); } catch (IOException ignored) { }
            Map<String, Object> cl = c == null ? new java.util.HashMap<>() : c;
            boolean on = c != null;
            app.post(() -> {
                List<String> ways = new ArrayList<>(); List<Runnable> go = new ArrayList<>();
                boolean stream = Stream.isStream(f);
                String to = app.prefs().getString("tr_to", "en"), plus = " + translation (" + to.toUpperCase(Locale.ROOT) + ")";
                if (!stream) for (String k : new String[]{"groq", "azure"}) if (Transcribe.ready(k)) { ways.add(Transcribe.name(k) + ", straight from the phone"); go.add(() -> askSound(f, k)); }
                if (on) {
                    String[][] pcw = {{"whisper", "Whisper on the PC (free, slower)", "Whisper on the PC"}, {"groq", "Groq, through the PC", "Groq, through the PC"}, {"azure", "Azure Speech, through the PC", "Azure Speech, through the PC"}};
                    for (String[] w : pcw) {
                        if (!w[0].equals("whisper") && !Boolean.TRUE.equals(cl.get(w[0]))) continue;
                        ways.add(w[1]); go.add(() -> { trAsr = w[0]; trTo = ""; whisperGo(f, pc); });
                        ways.add(w[2] + plus); go.add(() -> { trAsr = w[0]; trTo = to; whisperGo(f, pc); });
                    }
                }
                if (!Transcribe.ready("groq") && !Transcribe.ready("azure")) { ways.add("Add a Groq or Azure key to the phone (works with the PC off)…"); go.add(() -> { toSettings(); settingsSec = "TRANSCRIPTION"; show(); }); }
                Ui.choose(this, on || pc == null ? "Make subtitles with" : "The PC is off. Make subtitles with", ways.toArray(new String[0]), -1, w -> go.get(w).run());
            });
        });
    }

    /** Which language is spoken (the video's own, else asked), then off it goes. */
    private void askSound(File f, String kind) {
        String own = vlang(f), lang = own.isEmpty() || own.equals("en") && !app.lang().equals("en") ? app.lang() : own;
        Ui.dialog(this).setTitle(Transcribe.name(kind) + " · " + Kit.langName(lang)).setMessage("The sound of this video, made small (about 11 MB an hour), is sent to " + Transcribe.name(kind) + " with your key. The picture stays on the phone. The subtitles are saved next to the video.")
                .setPositiveButton("Make them", (d, w) -> Transcribe.start(this, f, lang, kind)).setNeutralButton("Other language", (d, w) -> {
                    String[] ls = langList();
                    Langs.choose(this, "Spoken in the video", ls, "", l -> Transcribe.start(this, f, l, kind));
                }).setNegativeButton("Cancel", null).show();
    }

    private void whisperGo(File f, PcLink pc) {
        String lang = vlang(f).isEmpty() ? app.lang() : vlang(f);
        if (lang.equals("en") && !app.lang().equals("en")) lang = app.lang();
        final String lg = lang, asr = trAsr, to = trTo;
        Ui.toast(this, "Asking the PC…");
        app.bg(() -> {
            try {
                Map<String, Object> r = pc.post("/api/pocket/transcribe", PcWork.body(lg, Vids.forPc(f), asr, to), 60000);
                boolean missing = Json.str(r.get("state"), "").equals("missing");
                app.post(() -> {
                    if (!missing) { PcWork.whisper(this, f, lg, asr, to, false); return; }
                    Ui.dialog(this).setTitle("The PC does not have this video")
                            .setMessage("Send only its sound? It is made small first (mono, a low bit rate: an hour is about 11 MB) and the PC listens to it with Whisper. The picture stays on the phone.")
                            .setPositiveButton("Send the sound", (d, w) -> PcWork.whisper(this, f, lg, asr, to, true)).setNegativeButton("Cancel", null).show();
                });
            } catch (IOException ex) { app.post(() -> Ui.alert(this, "Could not ask the PC", explain(ex))); }
        });
    }

    private void getSub(File f, String lang, Map<String, Object> item, Shows.Ep e) {
        PcLink pc = app.pc();
        boolean direct = Boolean.TRUE.equals(item.get("direct"));
        if (pc == null && !direct) return;
        Ui.toast(this, "Downloading…");
        app.bg(() -> {
            try {
                String text, ext;
                if (direct) {
                    String[] ex = new String[1];
                    text = com.batchmine.pocket.core.SubSearch.fetch(Json.str(item.get("url"), ""), lang, e.episode >= 0 ? Math.max(e.season, 0) : -1, e.episode, ex);
                    ext = ex[0];
                } else {
                    Map<String, Object> body = new java.util.LinkedHashMap<>();
                    body.put("item", item);
                    body.put("lang", lang);
                    if (e.episode >= 0) { body.put("season", e.season); body.put("episode", e.episode); }
                    Map<String, Object> r = pc.post("/api/pocket/subget", body, 90000);
                    text = Json.str(r.get("text"), ""); ext = Json.str(r.get("ext"), ".srt");
                }
                File dest = Vids.newSub(f, lang, ext);
                java.nio.file.Files.write(dest.toPath(), text.getBytes(java.nio.charset.StandardCharsets.UTF_8));
                if (vlang(f).isEmpty()) setVideoLang(f, lang);
                File saved = dest;
                app.post(() -> { Ui.toast(this, "Saved " + saved.getName()); show(); });
            } catch (IOException ex) { app.post(() -> Ui.alert(this, "Could not download it", explain(ex))); }
        });
    }

    private void pickVideoLang(File f) {
        String[] codes = langList();
        Langs.choose(this, "Which language is this video for?", codes, vlang(f), l -> { setVideoLang(f, l); show(); });
    }

    private void setVideoLang(File f, String lang) { app.prefs().edit().putString("vlang_" + f.getName(), lang).apply(); }

    /** What to call a video: the series name for an episode, a cleaned-up name for a film. */
    String vtitle(File f) { return titleOf(f); }

    static String titleOf(File f) {
        Shows.Ep e = Player.epOf(f);
        return !e.show.isEmpty() ? e.show : Shows.pretty(Player.videoName(f));
    }

    /** "Season 1 · Episode 3" for an episode, else "". */
    String vepisode(File f) {
        String l = Player.epOf(f).longLabel(), n = app.prefs().getString("vtitle_" + f.getName(), "");     // the episode's name, as the PC knows it
        return n.isEmpty() || n.equalsIgnoreCase(vtitle(f)) ? l : (l.isEmpty() ? n : l + " · " + n);
    }

    /** Subtitle languages as tags: "DE · EN", or "no subtitles". */
    private String subTags(File f) {
        java.util.LinkedHashSet<String> t = new java.util.LinkedHashSet<>();
        int n = 0;
        for (File sf : Player.subsOf(f)) { n++; String g = Player.guessLang(sf.getName()); t.add(g.equals("sub") ? "SUB" : g.toUpperCase(Locale.ROOT)); }
        if (n == 0) return "no subtitles";
        return android.text.TextUtils.join(" · ", t);
    }

    private String showName(List<File> eps) { return SeriesPage.shown(vtitle(eps.get(0))); }

    private View showCard(String key, List<File> eps) {
        File nx0 = nextEpisode(eps);
        int done = 0;
        for (File f : eps) if (watched(f)) done++;
        File nx = nextEpisode(eps);
        Shows.Ep ne = Player.epOf(nx);
        String sub = eps.size() + " episodes · " + done + " watched" + (done < eps.size() ? " · next: " + ne.label() : " · all watched");
        String tl = Details.tagLine("pseries:" + key);
        LinearLayout it = Ui.item(this, showName(eps), sub, v -> { openShow = key; show(); });
        if (!tl.isEmpty()) { TextView tg = Ui.text(this, tl, 12, Ui.ACCENT); tg.setPadding(0, Ui.dp(this, 3), 0, 0); it.addView(tg); }
        View pr = Ui.progress(this, done / (float) eps.size());
        ((LinearLayout.LayoutParams) pr.getLayoutParams()).topMargin = Ui.dp(this, 8);
        it.addView(pr);
        View t = Thumbs.tile(this, nx0, showName(eps), 0f);
        t.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(this, 104), Ui.dp(this, 58)));
        Runnable remove = () -> removeVideos("“" + showName(eps) + "” (" + eps.size() + " videos)", new ArrayList<>(eps), null);
        View.OnClickListener menu = v -> Ui.actions(this, new Ui.Head(Kit.sized(Thumbs.tile(this, nx0, showName(eps), 0f), 84, 48), showName(eps), sub), new String[]{"Open", "Remove this series from the phone…"}, k -> { if (k == 1) remove.run(); else { openShow = key; show(); } });
        it.setOnLongClickListener(v -> { menu.onClick(v); return true; });
        return withMore(withPicture(it, t), "More for " + showName(eps), menu);
    }

    /** ROW with a ⋯ at its end: what a long press on it offers, in sight. */
    private View withMore(View row, String label, View.OnClickListener menu) {
        TextView m = Ui.text(this, "⋯", 20, Ui.DIM);
        m.setGravity(Gravity.CENTER);
        m.setContentDescription(label);
        m.setBackground(Ui.press(0x00000000, 0, Ui.dp(this, 20)));
        m.setOnClickListener(menu);
        ((LinearLayout) row).addView(m, new LinearLayout.LayoutParams(Ui.dp(this, 44), Ui.dp(this, 48)));
        return row;
    }

    /** The page of one show of the phone: its episodes in order, the one to continue with, which are watched (like the PC's series page). */
    private View showPage(String key) {
        File[] fs = myVideos();
        List<File> eps = fs == null ? null : showGroups(fs).get(key);
        if (eps == null) return null;
        File nx = nextEpisode(eps);
        float at = app.prefs().getFloat("vpos_" + nx.getName(), 0);
        boolean going = at > 5 && !watched(nx);
        queueSrc = eps;
        String name = vtitle(eps.get(0));
        Map<String, Object> pc = new HashMap<>();                       // the PC's entry for the same series, when it has it
        if (app.pc() != null) for (Map<String, Object> x : WatchLib.library(this, app.lang()).values()) if (Shows.key(Json.str(x.get("name"), "")).equals(Shows.key(name))) pc = x;
        Map<String, Integer> knows = app.pc() == null ? new HashMap<>() : SeriesPage.known(this, app.lang());
        SeriesPage p = new SeriesPage(this);
        p.name = showName(eps);
        p.next = eps.indexOf(nx);
        for (File f : eps) if (watched(f)) p.done++;
        p.known = (int) Math.floor(Json.num(Json.obj(pc.get("ease")).get("pct"), -1));
        p.info = WatchLib.info(name, pc, new ArrayList<>(), new ArrayList<>(), () -> { });
        StringBuilder hn = new StringBuilder(eps.size() + " video files, e.g. ");
        for (int i = 0; i < Math.min(3, eps.size()); i++) hn.append(i > 0 ? "; " : "").append(Player.videoName(eps.get(i)));
        p.info.hints = hn.toString();
        p.still = () -> Thumbs.tile(this, nx, name, 0f);
        if (OwnCover.has(p.info.cover.own)) p.tall = new String[]{"own:" + p.info.cover.own};
        p.back = () -> { openShow = null; show(); };
        p.play = () -> openVideo(nx);
        p.resume = (p.done == eps.size() ? "Watch again" : going ? "Go on" : "Play") + "  ·  " + Player.epOf(nx).label() + (going ? "  ·  " + Ui.time(at) : "");
        p.acts.add(new SeriesPage.Act(R.drawable.ic_pl_cc, "Subtitles", "Subtitles for every episode in one go", () -> SeasonSubs.phone(this, key, showName(eps), eps, this::findSubs, this::makeSubs)));
        p.acts.add(new SeriesPage.Act(R.drawable.ic_mn_listadd, "Playlist", "Save these episodes as a playlist", () -> { List<String> nm = new ArrayList<>(); for (File f : eps) nm.add(f.getName()); newPlaylist(nm, showName(eps)); }));
        p.acts.add(new SeriesPage.Act(R.drawable.ic_mn_edit, "Edit", "Edit the details and the cover", () -> EditInfo.show(this, p.info, this::show)));
        p.rest.add(new SeriesPage.Act(0, "Edit the details", "Name, stars, level, tags, description", () -> EditInfo.show(this, p.info, this::show)));
        p.rest.add(new SeriesPage.Act(0, "Cover: change it", "", () -> CoverPick.show(this, p.info.cover, this::show)));
        p.rest.add(new SeriesPage.Act(0, "Remove from the phone…", eps.size() + " videos", () -> removeVideos("“" + showName(eps) + "” (" + eps.size() + " videos)", new ArrayList<>(eps), () -> openShow = null)));
        for (File f : eps) {
            Shows.Ep x = Player.epOf(f);
            double pos = app.prefs().getFloat("vpos_" + f.getName(), 0), dur = app.prefs().getFloat("vdur_" + f.getName(), 0);
            SeriesPage.Ep e = new SeriesPage.Ep();
            e.season = x.episode >= 0 ? Math.max(1, x.season) : 0;
            e.no = x.episode;
            e.title = app.prefs().getString("vtitle_" + f.getName(), "");
            if (e.title.equalsIgnoreCase(name)) e.title = "";
            if (e.title.isEmpty() && e.no < 0) e.title = Shows.pretty(Player.videoName(f));
            e.done = watched(f);
            e.known = knows.getOrDefault(Vids.idOf(f), -1);
            e.sub = videoState(f);
            e.picture = Thumbs.tile(this, f, vtitle(f), e.done ? 1f : dur > 0 ? (float) Math.min(1, pos / dur) : 0f);
            e.play = () -> openVideo(f);
            e.menu = () -> videoMenu(f);
            p.eps.add(e);
        }
        return p.view();
    }

    /** "at 15:03 of 50:00 · DE, EN · on the PC": one line about a video. */
    private String videoState(File f) {
        boolean linked = f.getName().endsWith(".vlink"), streamed = linked && Stream.isStream(f);
        double at = app.prefs().getFloat("vpos_" + f.getName(), 0), dur = app.prefs().getFloat("vdur_" + f.getName(), 0);
        List<String> bits = new ArrayList<>();
        if (watched(f)) bits.add("watched"); else if (at > 5) bits.add(dur > 0 ? Ui.time(Math.max(0, dur - at)) + " left" : "at " + Ui.time(at)); else if (dur > 0) bits.add(Ui.time(dur));
        bits.add(subTags(f));
        if (!streamed && linked && linkSize(f) < 0) bits.add("video not found (add it again)");
        else if (streamed) bits.add("on the PC");
        else if (linked) bits.add("in its own folder");
        return android.text.TextUtils.join(" · ", bits);
    }

    /** What can be done with one video of the phone. */
    private void videoMenu(File f) {
        boolean done = watched(f), streamed = f.getName().endsWith(".vlink") && Stream.isStream(f);
        List<String> names = new ArrayList<>(); List<Runnable> acts = new ArrayList<>();
        names.add("Play"); acts.add(() -> openVideo(f));
        if (app.prefs().getFloat("vpos_" + f.getName(), 0) > 5) { names.add("From the beginning"); acts.add(() -> { app.prefs().edit().putFloat("vpos_" + f.getName(), 0).apply(); openVideo(f); }); }
        names.add(done ? "Mark as not watched" : "Mark as watched"); acts.add(() -> { markWatched(f, !done); show(); });
        names.add("Add to a playlist…"); acts.add(() -> addToPlaylist(f));
        names.add("Add to the listening queue\nOnly its sound, after what is in there"); acts.add(() -> Later.put(this, () -> Later.video(f, vepisode(f).isEmpty() ? vtitle(f) : vepisode(f), vepisode(f).isEmpty() ? "" : vtitle(f), app.lang(), "thumb:" + f.getPath()), false, this::changed));
        names.add("Find subtitles\nOn the internet, through the PC"); acts.add(() -> findSubs(f));
        names.add("Make subtitles…\nWith Whisper on the PC, Groq or Azure"); acts.add(() -> makeSubs(f));
        names.add("Language: " + (vlang(f).isEmpty() ? "not set" : Lang.name(vlang(f)))); acts.add(() -> pickVideoLang(f));
        if (streamed) { names.add("Copy to the phone\nIt then plays without the PC"); acts.add(() -> Stream.keepCopy(this, f)); }
        names.add("Remove from the phone…"); acts.add(() -> removeVideos("“" + vtitle(f) + "”", java.util.Collections.singletonList(f), null));
        String ep = vepisode(f);
        Ui.actions(this, new Ui.Head(Kit.sized(Thumbs.tile(this, f, vtitle(f), 0f), 84, 48), ep.isEmpty() ? vtitle(f) : ep, ep.isEmpty() ? videoState(f) : vtitle(f)), names.toArray(new String[0]), k -> acts.get(k).run());
    }

    // ---- playlists
    private File videoByName(String n) { File f = new File(app.videoDir(), n); return f.isFile() ? f : null; }

    private List<File> playlistFiles(Lists.PL pl) {
        List<File> out = new ArrayList<>();
        for (String n : pl.items) { File f = videoByName(n); if (f != null) out.add(f); }
        return out;
    }

    private View playlistCard(Lists.PL pl) {
        List<File> fs = playlistFiles(pl);
        int done = 0;
        for (File f : fs) if (watched(f)) done++;
        LinearLayout it = Ui.item(this, "☰  " + pl.name, fs.size() + " videos · " + done + " watched", v -> { openList = pl.id; show(); });
        if (!fs.isEmpty()) { View pr = Ui.progress(this, done / (float) fs.size()); ((LinearLayout.LayoutParams) pr.getLayoutParams()).topMargin = Ui.dp(this, 8); it.addView(pr); }
        it.setOnLongClickListener(v -> { playlistMenu(pl); return true; });
        if (fs.isEmpty()) return it;
        View t = Thumbs.tile(this, nextEpisode(fs), pl.name, 0f);
        t.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(this, 104), Ui.dp(this, 58)));
        return withPicture(it, t);
    }

    private View playlistPage(String id) {
        Lists.PL pl = Lists.get(id);
        if (pl == null) return null;
        List<File> fs = playlistFiles(pl);
        LinearLayout l = Ui.col(this);
        int pad = Ui.dp(this, 12);
        l.setPadding(pad, 0, pad, pad * 2);
        l.addView(backRow("Watch", () -> { openList = null; show(); }));
        int done0 = 0;
        for (File f : fs) if (watched(f)) done0++;
        final int done = done0;
        queueSrc = fs;
        if (fs.isEmpty()) l.addView(Kit.empty(this, R.drawable.ic_q_list, pl.name, "Nothing in this playlist yet. Press and hold a video, then “Add to a playlist…”.", null, null));
        else {
            File nx = done == fs.size() ? fs.get(0) : nextEpisode(fs);
            Ui.add(l, Kit.heroWide(this, Thumbs.tile(this, nx, pl.name, 0f), done == fs.size() ? "Play again" : "Play", pl.name,
                    vtitle(nx) + " · " + done + " of " + fs.size() + " watched" + (fs.size() < pl.items.size() ? " · " + (pl.items.size() - fs.size()) + " not on the phone any more" : ""), done / (float) fs.size(), v -> openVideo(nx)), 12);
        }
        Flow acts = new Flow(this, 8);
        acts.addView(Kit.assist(this, "Edit the list", "Edit the list", false, v -> editPlaylist(pl)));
        acts.addView(Kit.assist(this, "Rename", "Rename", false, v -> askName("Rename the playlist", pl.name, nm -> { pl.name = nm; Lists.update(pl); show(); })));
        acts.addView(Kit.assist(this, "Delete", "Delete", false, v -> playlistMenu(pl)));
        Ui.add(l, acts, 12);
        for (File f : fs) Ui.add(l, videoItem(f, false), 8);
        return Ui.scroll(this, l);
    }

    private void playlistMenu(Lists.PL pl) {
        Ui.dialog(this).setTitle("Delete the playlist “" + pl.name + "”?").setMessage("Only the list: the videos stay.")
                .setPositiveButton("Delete", (d, i) -> { Lists.delete(pl.id); openList = null; show(); }).setNegativeButton("Keep", null).show();
    }

    /** The order of a playlist: tap a video to move it up or down or take it out. */
    private void editPlaylist(Lists.PL pl) {
        List<String> names = new ArrayList<>();
        for (String n : pl.items) { File f = videoByName(n); names.add(f == null ? "(gone) " + n : vtitle(f) + (vepisode(f).isEmpty() ? "" : " · " + vepisode(f))); }
        if (names.isEmpty()) return;
        Ui.choose(this, "Tap a video to move it", names.toArray(new String[0]), -1, i -> Ui.choose(this, names.get(i), new String[]{"Move up", "Move down", "Take out of the list"}, -1, w -> {
            if (w == 0 && i > 0) java.util.Collections.swap(pl.items, i, i - 1);
            else if (w == 1 && i + 1 < pl.items.size()) java.util.Collections.swap(pl.items, i, i + 1);
            else if (w == 2) pl.items.remove(i);
            Lists.update(pl);
            show();
            editPlaylist(pl);
        }));
    }

    private void askName(String title, String value, java.util.function.Consumer<String> then) {
        android.widget.EditText in = Ui.input(this, value, "Name");
        in.setInputType(android.text.InputType.TYPE_CLASS_TEXT);
        LinearLayout box = Ui.col(this);
        box.setPadding(Ui.dp(this, 16), 0, Ui.dp(this, 16), Ui.dp(this, 16));
        box.addView(in);
        android.app.Dialog[] d = new android.app.Dialog[1];
        Ui.add(box, Ui.buttons(this, Ui.flat(this, "Cancel", v -> Ui.dismiss(d[0])), Ui.primary(this, "OK", v -> {
            String t = in.getText().toString().trim();
            if (t.isEmpty()) return;
            Ui.dismiss(d[0]);
            then.accept(t);
        })), 12);
        d[0] = Ui.sheet(this, title, box, false);
    }

    /** A new playlist with these videos (file names), asking for its name. */
    private void newPlaylist(List<String> items, String suggested) {
        askName("New playlist", suggested == null ? "" : suggested, nm -> { Lists.PL p = Lists.create(nm, items == null ? new ArrayList<>() : items); Ui.toast(this, "Playlist “" + p.name + "” made"); openList = p.id; tab = "videos"; show(); });
    }

    private void addToPlaylist(File f) {
        List<Lists.PL> ps = Lists.all();
        String[] items = new String[ps.size() + 1];
        for (int i = 0; i < ps.size(); i++) items[i] = ps.get(i).name;
        items[ps.size()] = "New playlist…";
        Ui.choose(this, "Add to a playlist", items, -1, i -> {
            if (i == ps.size()) newPlaylist(new ArrayList<>(java.util.Collections.singletonList(f.getName())), vtitle(f));
            else { Lists.add(ps.get(i).id, f.getName()); Ui.toast(this, "Added to “" + ps.get(i).name + "”"); }
        });
    }

    /** One video in a list. IN_SHOW: the episode number leads and watched ones are ticked. */
    private View videoItem(File f, boolean inShow) {
        int subs = Player.subsOf(f).size();
        double at = app.prefs().getFloat("vpos_" + f.getName(), 0);
        boolean linked = f.getName().endsWith(".vlink");
        boolean streamed = linked && Stream.isStream(f);
        long fsize = streamed ? 0 : linked ? linkSize(f) : f.length();
        boolean done = watched(f);
        Shows.Ep e = Player.epOf(f);
        String head = inShow ? (done ? "✓  " : "") + (e.episode >= 0 ? e.longLabel() : vtitle(f)) : vtitle(f);
        List<String> bits = new ArrayList<>();
        if (!inShow && e.episode >= 0) bits.add(e.longLabel());
        if (inShow && e.episode >= 0 && !e.show.isEmpty() && Shows.pretty(Player.videoName(f)).length() > e.show.length() + 8) { /* a title after the numbers is not known: nothing to add */ }
        bits.add(subTags(f));
        if (fsize < 0) bits.add("video not found (add it again)");
        else if (streamed) bits.add("on the PC (streamed)");
        else if (linked) bits.add("stays where it is");
        double dur = app.prefs().getFloat("vdur_" + f.getName(), 0);                  // the length, once it was played (8 Dec 2026, as the PC's episode cards)
        if (done) bits.add("watched"); else if (at > 5) bits.add("at " + Ui.time(at) + (dur > 0 ? " of " + Ui.time(dur) : ""));
        else if (dur > 0) bits.add(Ui.time(dur));
        String sub = android.text.TextUtils.join(" · ", bits);
        LinearLayout it = Ui.item(this, head, sub, v -> openVideo(f));
        if (!done && at > 5 && dur > 0) {                                              // how far you are, as a thin bar under the episode
            View pr = Ui.progress(this, (float) Math.min(1, at / dur));
            ((LinearLayout.LayoutParams) pr.getLayoutParams()).topMargin = Ui.dp(this, 6);
            it.addView(pr);
        }
        Jobs.Job tj = Jobs.get(Transcribe.job(f));
        if (subs == 0 && !streamed && fsize >= 0 && (tj == null || !tj.active())) {        // no subtitles: the way to get them, in sight
            TextView mk = Kit.chip(this, "Make subtitles", false, v -> makeSubs(f));
            LinearLayout.LayoutParams mp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            mp.topMargin = Ui.dp(this, 8);
            it.addView(mk, mp);
        }
        it.setOnLongClickListener(v -> { videoMenu(f); return true; });
        return withMore(withPicture(it, videoTile(f, 104, 58)), "More for " + head, v -> it.performLongClick());
    }

    /** Size of a video that is only linked; -1 when it is gone. */
    private long linkSize(File link) {
        try (android.content.res.AssetFileDescriptor fd = getContentResolver().openAssetFileDescriptor(Player.videoUri(link), "r")) {
            return fd == null ? -1 : fd.getLength();
        } catch (Exception e) { return -1; }
    }

    // ================================================================ words
    private String wordFilter = "";

    private int wordTab;                                   // 0 saved, 1 tray, 2 waiting to be sent, 3 known

    private View words() {
        LinearLayout l = new Columns(this);
        int pad = Ui.dp(this, 16);
        l.setPadding(pad, Ui.dp(this, 8), pad, pad);
        WordStore ws = app.store();
        List<Map<String, Object>> pend = ws.pending();
        List<Map<String, Object>> saved = ws.saved();
        int tray = Tray.count();
        Today.add(this, l);                                                     // what waits comes first
        List<View> ts = new ArrayList<>();
        ts.add(Kit.tool(this, R.drawable.ic_q_text, "Look up", "look up a sentence", null, v -> Lookup.open(this, null)));
        ts.add(Kit.tool(this, R.drawable.ic_pl_repeat, "Review", "lines and words that are due: hear, guess, see the answer", null, v -> Review.open(this)));
        if (app.lang().equals("la")) ts.add(Kit.tool(this, R.drawable.ic_nav_book, "Latin plan", "Familia Romana from the start, a quarter of an hour a day: words, text, exercises", null, v -> LatinPage.open(this)));
        ts.add(Kit.tool(this, R.drawable.ic_q_school, "Grammar", "the grammar points, with what you are learning (from the PC)", null, v -> Grammar.page(this)));
        if (app.pc() != null) ts.add(Kit.tool(this, R.drawable.ic_mn_edit, "Correct my writing", "write a few sentences: the AI on the PC corrects them and says why", null, v -> Writing.open(this)));
        ts.add(Kit.tool(this, R.drawable.ic_q_states, "Word states", "your words by state: Seen, Suggested, Learning, Known, Ignored (the PC's keys 1-4 / x)", null, v -> wordStates()));
        ts.add(Kit.tool(this, R.drawable.ic_q_chart, "Statistics", "this week and Missing words (from the PC) and your words by state", null, v -> PcLists.stats(this)));
        ts.add(Kit.tool(this, R.drawable.ic_mn_clip, "Clip digest", "short scenes of your videos with one new word each: swipe up for the next", null, v -> Swipe.open(this)));
        ts.add(Kit.tool(this, R.drawable.ic_mn_camera, "Read a picture", "read the text in a picture", null, v -> scanPicture()));
        ts.add(Kit.tool(this, R.drawable.ic_q_sort, "Worth mining", "the common words you still lack, the best first, each with the reason", null, v -> Worth.open(this, this::changed)));
        if (app.pc() != null) ts.add(Kit.tool(this, R.drawable.ic_pl_next, "What next", "what to watch or read next by your words, and the steps to your goal", null, v -> NextWords.page(this)));
        if (app.pc() != null) ts.add(Kit.tool(this, R.drawable.ic_q_bulb, "Next to mine", "videos and books with many sentences of one new word", null, v -> NextUp.mine(this)));
        if (app.pc() != null) ts.add(Kit.tool(this, R.drawable.ic_mn_search, "Search lines", "search the lines of every video and book on the PC", null, v -> PcMedia.search(this, null)));
        Kit.add(l, Kit.tools(this, app.pc() != null ? 4 : 3, ts));
        // the tabs: a tab with nothing in it is left out (Saved and Known always stay)
        String[] tabs = {"Saved " + saved.size(), tray > 0 || wordTab == 1 ? "Tray " + tray : null,
                pend.isEmpty() && wordTab != 2 ? null : "Waiting " + pend.size(), "Known"};
        if (tabs[wordTab] == null) wordTab = 0;
        Kit.add(l, Kit.chips(this, tabs, wordTab, i -> { wordTab = i; show(); }), 12);
        switch (wordTab) {
            case 1:
                Kit.add(l, Kit.actionCard(this, tray + (tray == 1 ? " card in the tray" : " cards in the tray"),
                        "Look them over, change or drop some, then make them all at once.", "Review", v -> Tray.show(this, this::show)));
                break;
            case 2:
                Kit.add(l, Kit.actionCard(this, pend.size() + (pend.size() == 1 ? " card waits" : " cards wait"), "Made on the phone, sent to the PC (and Anki) at the next sync.", app.pc() == null ? null : "Send now", v -> sync()), 8);
                for (Map<String, Object> c : pend) {
                    String id = Json.str(c.get("id"), "");
                    Kit.add(l, wordRow(Json.str(c.get("word"), ""), Json.str(c.get("sentence"), ""), null,
                            v -> Ui.choose(this, Json.str(c.get("word"), ""), new String[]{"Remove this card"}, -1, i -> { ws.removePending(id); show(); })), 8);
                }
                break;
            case 3:
                knownTab(l, ws);
                break;
            default:
                if (saved.isEmpty()) { l.addView(Ui.hint(this, "Tap “Save” in a word card to keep a word for later.")); break; }
                List<String> need = SentenceAudio.missing(app.lang());
                if (app.pc() != null && !need.isEmpty())
                    Kit.add(l, Kit.actionCard(this, need.size() + (need.size() == 1 ? " sentence has" : " sentences have") + " no audio here",
                            null, "Download", v -> {
                        Ui.toast(this, "Downloading …");
                        SentenceAudio.fetchMissing(app.lang(), 200, n -> { if (!isFinishing()) { Ui.toast(this, n + " sentence(s) kept on the phone"); show(); } });
                    }), 8);
                LinearLayout bar = Ui.row(this);
                bar.setGravity(Gravity.CENTER_VERTICAL);
                bar.addView(Kit.search(this, wordFilter, "Search your words", x -> { wordFilter = x; fillSaved(l, saved); }), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                int by = app.prefs().getInt("words_sort", 0);
                LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                sp.leftMargin = Ui.dp(this, 8);
                bar.addView(Kit.iconChip(this, R.drawable.ic_q_sort, new String[]{"Newest", "Oldest", "A–Z", "Source"}[by], "Sort your words", by != 0, v ->
                        Ui.choose(this, "Sort your words", new String[]{"Newest first", "Oldest first", "By the alphabet", "By where they are from"}, by, i -> { app.prefs().edit().putInt("words_sort", i).apply(); show(); })), sp);
                Kit.add(l, bar, 8);
                if (by == 1) java.util.Collections.reverse(saved);
                else if (by == 2) saved.sort((x, y) -> java.text.Collator.getInstance().compare(Json.str(x.get("word"), ""), Json.str(y.get("word"), "")));
                else if (by == 3) saved.sort((x, y) -> java.text.Collator.getInstance().compare(Json.str(x.get("source"), ""), Json.str(y.get("source"), "")));
                fillSaved(l, saved);
        }
        return Ui.scroll(this, l);
    }

    /** One word in a list: the word with its fact chips (level, gender … from Extras), the sentence under it, an optional button at the end. */
    private LinearLayout wordRow(String w, String sentence, View end, View.OnClickListener l) {
        LinearLayout row = Kit.card(this, l);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackground(Ui.press(0x00000000, 0, Ui.dp(this, 12)));            // Material 3 list item: no card, a ripple; a line between items
        row.setPadding(Ui.dp(this, 4), Ui.dp(this, 10), Ui.dp(this, 0), Ui.dp(this, 10));
        LinearLayout text = Ui.col(this);
        LinearLayout top = Ui.row(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView wt = Ui.text(this, w, 16, Ui.TEXT);
        wt.setTypeface(Ui.medium());
        top.addView(wt);
        for (Extras.Fact f : Extras.facts(app.lang(), w)) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.leftMargin = Ui.dp(this, 6);
            top.addView(Kit.fact(this, f.text, f.kind), lp);
        }
        text.addView(top);
        if (!sentence.isEmpty()) {
            TextView st = Ui.text(this, sentence, 13, Ui.DIM);
            Ui.oneLine(st);
            st.setEllipsize(android.text.TextUtils.TruncateAt.END);
            text.addView(st);
        }
        row.addView(text, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        if (end != null) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.leftMargin = Ui.dp(this, 10);
            row.addView(end, lp);
        }
        return row;
    }

    /** Known: how many, and a box to check one word and switch it (known ↔ not known). */
    /** Words → Word states: the words of each state (1 Seen, 2 Suggested, 3 Learning, 4 Known, x Ignored); tap one for its card. */
    private void wordStates() {
        WordStore ws = app.store();
        String[] keys = {"3", "2", "1", "4", "x"}, names = {"Learning", "Suggested", "Seen", "Known (state 4)", "Ignored"};
        LinearLayout l = Ui.col(this);
        l.setPadding(Ui.dp(this, 14), 0, Ui.dp(this, 14), Ui.dp(this, 16));
        l.addView(Ui.hint(this, "Set in the word card (1 Seen · 2 Suggested · 3 Learning · 4 Known · ✕ Ignore), the same states as the keys 1–4 and x on the PC. They colour the subtitles and books on both."));
        boolean any = false;
        for (int i = 0; i < keys.length; i++) {
            List<String> ws1 = ws.wordsOfLevel(keys[i]);
            if (ws1.isEmpty()) continue;
            any = true;
            Ui.add(l, Kit.sectionHead(this, names[i] + " · " + ws1.size(), null, null), 6);
            Flow f = new Flow(this, 6);
            for (String w : ws1.subList(0, Math.min(200, ws1.size()))) {
                TextView c = Kit.fact(this, w, keys[i].equals("3") ? "new" : "level");
                c.setOnClickListener(v -> WordSheet.show(this, app.lang(), w, null, this::show));
                f.addView(c);
            }
            Ui.add(l, f, 12);
        }
        if (!any) l.addView(Kit.empty(this, R.drawable.ic_q_states, "No word has a state yet", "Tap a word in a book or a subtitle, then “New” under it, and choose how well you know it.", null, null));
        Ui.sheet(this, "Word states", Ui.scroll(this, l), true);
    }

    private void knownTab(LinearLayout l, WordStore ws) {
        Kit.add(l, Kit.tiles(this, Kit.stat(this, String.format(Locale.getDefault(), "%,d", ws.knownCount()), "known words", false, null)), 12);
        android.widget.EditText q = Ui.input(this, "", "Is a word known? Type it");
        q.setSingleLine(true);
        Kit.add(l, q, 8);
        LinearLayout ans = Ui.col(this);
        l.addView(ans);
        Runnable[] draw = {null};
        draw[0] = () -> {
            ans.removeAllViews();
            String w = q.getText().toString().trim().toLowerCase(Locale.ROOT);
            if (w.isEmpty()) return;
            boolean k = ws.isKnown(w);
            ans.addView(wordRow(w, k ? "Known" : "Not known", Kit.textButton(this, k ? "Not known" : "Known", k ? "Mark as not known" : "Mark as known", !k, v -> {
                java.util.Set<String> one = java.util.Collections.singleton(w);
                if (ws.isKnown(w)) ws.markUnknown(new java.util.HashSet<>(one)); else ws.markKnown(new java.util.HashSet<>(one));
                draw[0].run();
            }), v -> WordSheet.show(this, app.lang(), w, null, () -> draw[0].run())));
        };
        q.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence c, int a, int b, int d) { }
            @Override public void onTextChanged(CharSequence c, int a, int b, int d) { }
            @Override public void afterTextChanged(android.text.Editable e) { draw[0].run(); }
        });
    }

    /** The saved words that match the search; redrawn in place while you type (the search box keeps its focus). */
    private void fillSaved(LinearLayout l, List<Map<String, Object>> saved) {
        for (int i = l.getChildCount() - 1; i >= 0; i--) if ("saved".equals(l.getChildAt(i).getTag())) l.removeViewAt(i);
        String f = wordFilter.trim().toLowerCase(Locale.ROOT);
        int shown = 0;
        for (Map<String, Object> s : saved) {
            String w = Json.str(s.get("word"), ""), sn = Json.str(s.get("sentence"), ""), src = Json.str(s.get("source"), "");
            if (!f.isEmpty() && !(w + " " + sn + " " + src).toLowerCase(Locale.ROOT).contains(f)) continue;
            View.OnClickListener open = v -> {
                Cards.Request r = new Cards.Request();
                r.lang = app.lang(); r.sentence = sn; r.title = src;
                WordSheet.show(this, app.lang(), w, sn.isEmpty() ? null : r, this::show);
            };
            LinearLayout ends = Ui.row(this);
            ends.setGravity(Gravity.CENTER_VERTICAL);
            if (!sn.isEmpty()) {
                String lg = app.lang();
                TextView pl = (TextView) Kit.textButton(this, SentenceAudio.has(lg, sn) ? "▶" : "▷", "Hear the sentence", false, v -> SentenceAudio.play(this, lg, sn));
                ends.addView(pl);
                ends.addView(Kit.iconButton(this, R.drawable.ic_q_add, "Make a card", false, open));
            }
            LinearLayout it = wordRow(w, sn, sn.isEmpty() ? null : ends, open);
            it.setTag("saved");
            Guide.spot(it, "word");
            it.setOnLongClickListener(v -> {
                Ui.choose(this, w, new String[]{"Remove it from the saved words", "I know it: remove it and mark it as known"}, -1, i -> {
                    WordStore ws = app.store();
                    ws.unsave(w);
                    if (i == 1) ws.markKnown(new java.util.HashSet<>(java.util.Collections.singletonList(w.toLowerCase(Locale.ROOT))));
                    show();
                });
                return true;
            });
            if (shown > 0) { View line = new View(this); line.setBackgroundColor(Ui.outlineVar()); line.setTag("saved"); l.addView(line, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1)); }
            Kit.add(l, it, 0);
            if (++shown >= 150) break;
        }
        if (shown > 0) { TextView t = Ui.hint(this, "Hold a word to remove it."); t.setTag("saved"); t.setPadding(Ui.dp(this, 4), Ui.dp(this, 10), 0, 0); l.addView(t); }
        if (shown == 0 && !saved.isEmpty()) { TextView t = Ui.hint(this, "Nothing matches “" + wordFilter + "”."); t.setTag("saved"); l.addView(t); }
    }

    // ================================================================ settings
    private View settings() { return settings(false); }

    /** All the settings, one under the other (BARE), or as the page shows them. */
    private View settings(boolean bare) {
        LinearLayout l = Ui.col(this);
        int pad = Ui.dp(this, 16);
        l.setPadding(pad, 0, pad, pad * 2);
        // ---- the PC
        l.addView(Ui.section(this, "The PC"));
        LinearLayout g = Ui.group(this);
        PcLink pc = app.pc();
        LinearLayout lk = Ui.col(this);
        lk.setPadding(0, Ui.dp(this, 12), 0, Ui.dp(this, 12));
        TextView lt = Ui.text(this, pc == null ? "Not linked" : "Linked to " + pc.base.replaceFirst("^https?://", ""), 15, Ui.TEXT);
        lt.setTypeface(Ui.medium());
        lk.addView(lt);
        TextView lh = Ui.hint(this, "On the PC: Glossa → Phone (gear menu) → switch Phone access on. Then take a photo of the code it shows, or paste the link. Same Wi-Fi, or both on Tailscale.");
        lk.addView(lh);
        Ui.add(lk, Ui.button(this, "Photograph the code", v -> Scan.photo(this, REQ_QR)), 8);
        android.widget.EditText link = Ui.input(this, pc == null ? "" : pc.link(), "http://192.168.1.20:8780/?t=…");
        Ui.add(lk, link, 8);
        lk.addView(Ui.buttons(this, Ui.primary(this, "Save and test", v -> {
            PcLink p = PcLink.parse(link.getText().toString());
            if (p == null) { Ui.toast(this, "That is not a Glossa link (it has ?t=… at the end)"); return; }
            linkPc(p);
        }), Ui.button(this, "Forget", v -> { app.prefs().edit().remove("pc_link").apply(); show(); })));
        g.addView(lk);
        Ui.switchRow(g, "Sync by itself", "When the app opens (at most every 10 minutes). If the PC is off nothing happens.", app.prefs().getBoolean("auto_sync", true),
                (b, on) -> app.prefs().edit().putBoolean("auto_sync", on).apply());
        String night = Night.last();
        Ui.switchRow(g, "Get ready while charging", "On Wi-Fi, every few hours, without opening the app: the sync, the episodes you keep on the phone, new podcast episodes, articles, the weekly backup."
                + (night.isEmpty() ? "" : "\n" + night), Night.on(), (b, on) -> { app.prefs().edit().putBoolean("night_on", on).apply(); Night.schedule(this); });
        int nb = Math.max(0, java.util.Arrays.asList(NewBooks.KEYS).indexOf(NewBooks.which()));
        Ui.pickRow(g, "New books from the PC", NewBooks.name(), v -> Ui.choose(this, "New books from the PC (come over Wi-Fi, after a sync)", NewBooks.NAMES, nb, i -> { NewBooks.choose(NewBooks.KEYS[i]); show(); }));
        Ui.switchRow(g, "Your books to the PC", "Books you add here come into the Reader there too, over Wi-Fi after a sync, with your place, highlights and bookmarks.", OwnBooks.on(),
                (b, on) -> app.prefs().edit().putBoolean("own_up", on).apply());
        Ui.switchRow(g, "Say when the PC is done", "A notification when a transcript, subtitles or a video from the PC is ready and Glossa is not open. Looks every half hour, on Wi-Fi.",
                Ready.on(), (b, on) -> Ready.enable(this, on));
        Ui.pickRow(g, "Going away", "Take along what you need for a trip", v -> Trip.open(this));
        Ui.add(l, g, 0);
        l.addView(Ui.hint(this, "Exchanged: known and looked-up words, waiting cards, where you stopped in videos and books, and the time you spent watching and reading."));

        // ---- look
        l.addView(Ui.section(this, "Look"));
        g = Ui.group(this);
        String cur = app.prefs().getString("theme", "pc");
        Ui.pickRow(g, "Theme", Ui.themeName(cur) + ("dark".equals(Ui.mode(this)) ? " · always dark" : "system".equals(Ui.mode(this)) ? " · follows the phone" : ""), v -> Pickers.theme(this, this::recreate));
        Ui.pickRow(g, "Home page", HomePage.NAMES[HomePage.look()], v -> Ui.choose(this, "Home page", HomePage.NAMES, HomePage.look(), i -> { HomePage.look(i); show(); }));
        String[] bsK = {"round", "glow", "glass", "pill", "plain"}, bsN = {"Round ▶", "Glow", "Glass", "Pill", "Plain ▶"};
        int bsI = Math.max(0, java.util.Arrays.asList(bsK).indexOf(app.prefs().getString("banner_btn", "round")));
        Ui.pickRow(g, "Banner buttons", bsN[bsI], v -> Ui.choose(this, "Banner buttons (as the PC's)", bsN, bsI, i -> { app.prefs().edit().putString("banner_btn", bsK[i]).apply(); show(); }));
        String[] bfK = {"app", "wide", "narrow"}, bfN = {"The app's font, bold", "WIDE CAPITALS", "NARROW CAPITALS"};
        int bfI = Math.max(0, java.util.Arrays.asList(bfK).indexOf(app.prefs().getString("banner_font", "app")));
        Ui.pickRow(g, "Banner lettering", bfN[bfI], v -> Ui.choose(this, "Banner lettering", bfN, bfI, i -> { app.prefs().edit().putString("banner_font", bfK[i]).apply(); show(); }));
        Ui.pickRow(g, "Series on Watch", WatchHome.NAMES[WatchHome.look()], v -> Ui.choose(this, "Series on Watch", WatchHome.NAMES, WatchHome.look(), i -> { app.prefs().edit().putString("watch_home", WatchHome.KEYS[i]).apply(); show(); }));
        Ui.switchRow(g, "The PC's font (Inter)", "Off: the phone's own font.", app.prefs().getBoolean("pc_font", true),
                (b, on) -> { app.prefs().edit().putBoolean("pc_font", on).apply(); Ui.fonts(this); recreate(); });
        Ui.switchRow(g, "Swipe between tabs", "A quick sideways swipe on Home, Watch, Read or Words goes to the tab beside it.", app.prefs().getBoolean("swipe_tabs", true),
                (b, on) -> app.prefs().edit().putBoolean("swipe_tabs", on).apply());
        String acc = app.prefs().getString("accent", "");
        Ui.pickRow(g, "Accent colour", acc.isEmpty() ? "The theme's own" : Ui.accentName(acc), v -> Pickers.accent(this, this::recreate));
        String ic = app.prefs().getString("icon", "original");
        Ui.pickRow(g, "App icon", "pc".equals(ic) ? "Same as the PC" : Icons.name(ic), v -> Pickers.icon(this, this::show));
        Ui.switchRow(g, "Underline only", "The coloured words get a coloured line under them and no coloured background (the PC's “Underline only”).", app.prefs().getBoolean("ulonly", false),
                (b, on) -> { app.prefs().edit().putBoolean("ulonly", on).apply(); Ui.ulOnly = on; });
        Ui.switchRow(g, "Coloured words", "Unknown, looked-up and card words coloured in videos and books, as on the PC. Kept for this language (" + app.lang().toUpperCase() + ") only; the text size of books too.", app.flag("colours", true),
                (b, on) -> app.prefs().edit().putBoolean(app.lk("colours"), on).apply());
        Ui.add(l, g, 0);

        // ---- watching and reading
        l.addView(Ui.section(this, "Watching and reading"));
        g = Ui.group(this);
        Ui.pickRow(g, "Stopwatch: stops after", idleName(app.prefs().getInt("sw_idle_watch", 20)) + " (video)", v -> idlePick("sw_idle_watch"));
        Ui.pickRow(g, "Stopwatch: stops after", idleName(app.prefs().getInt("sw_idle_read", 90)) + " (book)", v -> idlePick("sw_idle_read"));
        Ui.switchRow(g, "Video player held upright: video on top, lines below", "The picture sits at the top, the subtitle lines scroll underneath (the one being said is highlighted; tap a line to go there, a word for its card). Off: the picture fills the screen. Also the ⬒ button in the player.", app.prefs().getBoolean("player_stack", true),
                (b, on) -> app.prefs().edit().putBoolean("player_stack", on).apply());
        Ui.switchRow(g, "Play the next episode by itself", "At the end of a video in a series or playlist, the next one starts. Kept for this language (" + app.lang().toUpperCase() + ") only.", app.flag("autonext", true),
                (b, on) -> app.prefs().edit().putBoolean(app.lk("autonext"), on).apply());
        Ui.pickRow(g, "In the car (Android Auto)", "How", v -> Car.help(this));
        l.addView(Ui.hint(this, "Primed listening, hidden subtitles, “i+1” and the other ways to use the lines are chosen inside the player (≡ menu → How to use the lines)."));
        int kbAt = 1;
        for (int k = 0; k < PcPods.KBS.length; k++) if (PcPods.KBS[k] == PcPods.kb()) kbAt = k;
        final int kbOn = kbAt;
        for (String[] w : new String[][]{{"stream_h", "Videos streamed from the PC"}, {"copy_h", "Videos copied from the PC"}}) {
            String[] names = w[0].equals("stream_h") ? Convert.STREAM_NAMES : Convert.COPY_NAMES;
            int at = 0;
            for (int k = 0; k < Convert.HEIGHTS.length; k++) if (Convert.HEIGHTS[k] == Convert.height(w[0])) at = k;
            final int was = at;
            Ui.pickRow(g, w[1], names[was], v -> Ui.choose(this, w[1], names, was, i -> { app.prefs().edit().putInt(w[0], Convert.HEIGHTS[i]).apply(); show(); }));
        }
        Ui.pickRow(g, "Podcasts copied to the phone", PcPods.KB_NAMES[kbOn], v -> Ui.choose(this, "The PC makes the sound", PcPods.KB_NAMES, kbOn, i -> { app.prefs().edit().putInt("pod_kb", PcPods.KBS[i]).apply(); show(); }));
        Ui.pickRow(g, "Repeat a line", app.prefs().getInt(Player.lk("loop_times"), app.prefs().getInt("loop_times", 1)) == 0 ? "until you go on" : app.prefs().getInt(Player.lk("loop_times"), app.prefs().getInt("loop_times", 1)) + "×", v -> {
            int[] n = {1, 2, 3, 5, 0};
            String[] names = {"once", "2 times", "3 times", "5 times", "until you go on"};
            Ui.choose(this, "↺ plays the line", names, at(n, app.prefs().getInt(Player.lk("loop_times"), app.prefs().getInt("loop_times", 1))), i -> { app.prefs().edit().putInt(Player.lk("loop_times"), n[i]).apply(); show(); });
        });
        Ui.add(l, g, 0);
        l.addView(Ui.hint(this, "The clock in the player and the reader shows the time on that video or book; hold it for today's total, to set it or to reset it. Today's total goes to the PC at each sync and shows in Home → This week there."));

        // ---- dictionaries
        l.addView(Ui.section(this, "Dictionaries"));
        g = Ui.group(this);
        for (Dict d : app.dicts.list()) {
            boolean no = app.dicts.isOff(d);
            android.widget.LinearLayout row = Ui.srow(g, d.title + " [" + d.lang + "]", (no ? "Off · " : "") + d.summary(), null, v ->
                    Ui.choose(this, d.title, new String[]{"To the top", "Up", "Down", no ? "Switch on" : "Switch off (it stays on the phone)", "Delete this dictionary"}, -1, i -> {
                        if (i == 4) app.dicts.remove(d); else if (i == 3) app.dicts.setOff(d, !no); else app.dicts.move(d, i == 0 ? 0 : i == 1 ? -1 : 1);
                        show();
                    }));
            if (no) row.setAlpha(0.55f);
        }
        if (g.getChildCount() > 1) Ui.srow(g, "The first one's meanings come first", "Tap a dictionary to move it, switch it off or delete it.", null, null);
        if (app.pc() != null) Ui.add(l, pcDicts(), 0);
        LinearLayout imp = Ui.col(this);
        imp.setPadding(0, Ui.dp(this, 12), 0, Ui.dp(this, 12));
        imp.addView(Ui.hint(this, "The same wty zip files the PC uses (wty-it-it.zip, and the -ipa one for pronunciation), or a frequency list (Leipzig). A minute or two; then it works offline."));
        imp.addView(Ui.primary(this, "Import a dictionary (.zip)", v -> pick(REQ_DICT, new String[]{"application/zip", "application/x-zip-compressed", "application/octet-stream"}, false)));
        imp.addView(Ui.hint(this, "dict.cc: its vocabulary file (the .txt with two languages, e.g. “dict.cc de en …”). It is shown folded under the dictionaries in the word card, with the translations to tick for the card."));
        View ddc = Ui.button(this, "Import a dict.cc file (.txt)", v -> pick(REQ_DICTCC, new String[]{"text/plain", "application/octet-stream", "*/*"}, false));
        Ui.add(imp, ddc, 10);
        File[] dccFiles = app.dir("dictcc").listFiles((d, n) -> n.endsWith(".dcc"));
        if (dccFiles != null) for (File df : dccFiles) {
            String nm = df.getName().replaceAll("\\.dcc$", "");
            imp.addView(Ui.small(this, "dict.cc: " + nm + "  ✕ remove", v -> Ui.dialog(this).setTitle("Remove " + nm + "?").setPositiveButton("Remove", (d2, i2) -> { df.delete(); app.dictCcChanged(); show(); }).setNegativeButton("Keep", null).show()));
        }
        if (g.getChildCount() > 0) { View line = new View(this); line.setBackgroundColor(Ui.LINE); g.addView(line, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1)); }
        g.addView(imp);
        Ui.add(l, g, app.pc() != null ? 12 : 0);
        g = Ui.group(this);
        if (Rough.can(app.lang())) {
            LinearLayout rr = Ui.srow(g, "Translation without internet", "Google's small translator for " + com.batchmine.pocket.core.Lang.name(app.lang()) + ", on the phone: for when the PC does not answer. A rough help, marked with ≈.", null, null);
            rr.setOnClickListener(v -> Rough.ask(this, app.lang(), this::show));
            TextView rv = Ui.text(this, Rough.says(app.lang()) + "  ›", 14, Ui.DIM);
            rv.setPadding(Ui.dp(this, 12), 0, 0, 0);
            rr.addView(rv);
        }
        Ui.pickRow(g, "Look up from any app", "Add the tile", v -> Quick.add(this));
        if (app.usedLangs().size() > 1)
            Ui.switchRow(g, "Words you know from your other languages", "On the word card: “You know this from Croatian: mlijeko”", Related.on(), (b, on) -> app.prefs().edit().putBoolean("related_on", on).apply());
        Ui.add(l, g, 0);

        // ---- cards
        l.addView(Ui.section(this, "Cards"));
        g = Ui.group(this);
        boolean anki = Cards.useAnki();
        Ui.switchRow(g, "Make cards in AnkiDroid", anki ? "Cards go into AnkiDroid at once" : "Off: cards wait and the PC makes them at the next sync", anki, (b, on) -> {
            app.prefs().edit().putString("card_mode", on ? "anki" : "pc").apply();
            show();
        });
        Ui.pickRow(g, "AnkiDroid fields", "Set up", v -> Cards.setup(this, app.lang(), this::show));
        Ui.switchRow(g, "Copy videos into the app", "Off: a video stays where it is and the app remembers the place (no second copy)", app.prefs().getBoolean("copy_videos", false),
                (b, on) -> app.prefs().edit().putBoolean("copy_videos", on).apply());
        Ui.switchRow(g, "Hold new cards in the tray", "Off: a card is made at once. On: read, correct and drop cards first, then send them together.", Tray.on(),
                (b, on) -> { app.prefs().edit().putBoolean("card_tray", on).apply(); show(); });
        Ui.switchRow(g, "Anki reviews: only Fail and Pass", "Off: Again, Hard, Good and Easy. For Anki, Fail is Again and Pass is Good.", app.prefs().getBoolean(AnkiReview.TWO, false),
                (b, on) -> app.prefs().edit().putBoolean(AnkiReview.TWO, on).apply());
        Ui.pickRow(g, "Scenes of your cards", Scenes.on() ? "Saved, " + Scenes.height() + "p" : "Off", v -> Scenes.settings(this));
        Ui.switchRow(g, "See a card before it is made", "Its picture, sound and texts, to correct first. Off: it is made at once, and Undo and Change show for a moment.", app.prefs().getBoolean(CardSheet.LOOK, false),
                (b, on) -> app.prefs().edit().putBoolean(CardSheet.LOOK, on).apply());
        Ui.pickRow(g, "SubDL key (subtitle search on the phone)", app.prefs().getString("subdl_key", "").isEmpty() ? "not set" : "set", v -> {
            android.widget.EditText kx = Ui.input(this, app.prefs().getString("subdl_key", ""), "free key from subdl.com");
            Ui.dialog(this).setTitle("SubDL key").setView(kx).setPositiveButton("Save", (d, w) -> { app.prefs().edit().putString("subdl_key", kx.getText().toString().trim()).apply(); show(); }).setNegativeButton("Cancel", null).show();
        });
        final String[] rubyKeys = {"unknown", "all", "off"}, rubyNames = {"Over words I don't know yet", "Over every word", "Off"};
        String rubyNow = app.prefs().getString("ja_ruby", "unknown");
        Ui.pickRow(g, "Japanese: furigana", rubyNames[Math.max(0, java.util.Arrays.asList(rubyKeys).indexOf(rubyNow))], v ->
            Ui.choose(this, "Furigana over kanji (needs a Japanese dictionary)", rubyNames, Math.max(0, java.util.Arrays.asList(rubyKeys).indexOf(rubyNow)), i -> { app.prefs().edit().putString("ja_ruby", rubyKeys[i]).apply(); show(); }));
        Ui.pickRow(g, "Japanese: cards for weak kanji", "the commonest kanji your known words hardly use", v -> weakKanjiDialog());
        Ui.pickRow(g, "Jimaku key (Japanese subtitles)", app.prefs().getString("jimaku_key", "").isEmpty() ? "not set" : "set", v -> {
            android.widget.EditText kx = Ui.input(this, app.prefs().getString("jimaku_key", ""), "API key: jimaku.cc → your account");
            Ui.dialog(this).setTitle("Jimaku key").setView(kx).setPositiveButton("Save", (d, w) -> { app.prefs().edit().putString("jimaku_key", kx.getText().toString().trim()).apply(); show(); }).setNegativeButton("Cancel", null).show();
        });
        Ui.pickRow(g, "Card tray", Tray.count() + " waiting", v -> Tray.show(this, this::show));
        Ui.switchRow(g, "Sound: cut the silence at the ends", "The line's sound is decoded and trimmed (kept as .wav)", app.prefs().getBoolean("snd_trim", false), (b, on) -> app.prefs().edit().putBoolean("snd_trim", on).apply());
        Ui.switchRow(g, "Sound: even out the volume", "Quiet lines are brought up, loud ones down", app.prefs().getBoolean("snd_norm", false), (b, on) -> app.prefs().edit().putBoolean("snd_norm", on).apply());
        Ui.pickRow(g, "Sound: fade at both ends", app.prefs().getInt("snd_fade", 0) == 0 ? "none" : app.prefs().getInt("snd_fade", 0) + " ms", v -> {
            int[] n = {0, 30, 60, 120};
            String[] names = {"no fade", "30 ms (just takes off clicks)", "60 ms", "120 ms (soft)"};
            Ui.choose(this, "Fade", names, at(n, app.prefs().getInt("snd_fade", 0)), i -> { app.prefs().edit().putInt("snd_fade", n[i]).apply(); show(); });
        });
        Ui.pickRow(g, "Sound: extra before / after the line", app.prefs().getInt("padb_ms", app.prefs().getInt("pad_ms", 250)) + " / " + app.prefs().getInt("pada_ms", app.prefs().getInt("pad_ms", 250)) + " ms", v -> padDialog());
        Ui.add(l, g, 0);
        l.addView(Ui.hint(this, "Sound and picture of a video line are cut on the phone (MP4 / MKV). AAC, Opus and Vorbis are cut as they are; MP3, FLAC and similar become a small .wav. With no decoder (AC-3, often) the card is left to the PC."));

        // ---- backup
        l.addView(Ui.section(this, "Sentence audio"));
        g = Ui.group(this);
        Ui.switchRow(g, "Keep the audio of saved sentences", "Each sync downloads the PC's voice for the sentences of your saved words (a few at a time), so they play with no connection. Words → Saved has a ▶ for each.",
                SentenceAudio.auto(), (b, on) -> app.prefs().edit().putBoolean("sa_auto", on).apply());
        Ui.add(l, g, 0);

        l.addView(Ui.section(this, "Reminder"));
        g = Ui.group(this);
        Ui.switchRow(g, "Remind me once a day", "It says what waits, like “8 lines to review: about 2 min”. Only on days you have not opened the app yet.", Reminder.on(app.prefs()),
                (b, on) -> { Reminder.enable(this, on); });
        int rm = Reminder.minutes(app.prefs());
        Ui.pickRow(g, "Time", String.format(Locale.getDefault(), "%02d:%02d", rm / 60, rm % 60), v ->
                new android.app.TimePickerDialog(this, (tp, h, mi) -> { app.prefs().edit().putInt("rem_min", h * 60 + mi).apply(); Reminder.schedule(this); show(); },
                        rm / 60, rm % 60, true).show());
        Ui.add(l, g, 0);

        l.addView(Ui.section(this, "Claude"));
        g = Ui.group(this);
        Ui.pickRow(g, "Claude key", AiLink.state(), v -> AiLink.ask(this, this::show));
        if (app.pc() != null) Ui.pickRow(g, "Take the Claude key from the PC", "the one of its Settings → AI, with its model and monthly limit", v -> AiLink.fromPc(this, this::show));
        if (AiLink.own()) Ui.pickRow(g, "Asked Claude for", AiLink.spent(), v -> Ui.alert(this, "What Claude costs", "Questions of the phone and, as of the last sync, of the PC. The monthly limit is set on the PC: Settings → AI."));
        Ui.add(l, g, 0);
        l.addView(Ui.hint(this, "With a key the phone asks Claude by itself while the PC is off: meanings, translations, grammar, quizzes, corrected writing. What it costs is told to the PC at the next sync, so the monthly limit counts both. The key stays on this phone and is left out of backups."));

        l.addView(Ui.section(this, "Transcription"));
        g = Ui.group(this);
        for (String k : new String[]{"groq", "azure"}) Ui.pickRow(g, Transcribe.name(k), Transcribe.state(k), v -> Transcribe.ask(this, k, this::show));
        if (app.pc() != null) Ui.pickRow(g, "Take the keys from the PC", "the ones of its Transcribe page", v -> Transcribe.fromPc(this, this::show));
        Ui.add(l, g, 0);
        l.addView(Ui.hint(this, "With a key the phone makes subtitles by itself, also with the PC off: Watch → a video without subtitles → Make subtitles. Only the sound is sent. The keys stay on this phone and are left out of backups."));

        l.addView(Ui.section(this, "Backup"));
        g = Ui.group(this);
        Ui.switchRow(g, "Back up by itself every week", "The last four are kept, also when the app is removed.", AutoBackup.on(), (b, on) -> { app.prefs().edit().putBoolean("ab_on", on).apply(); show(); });
        if (AutoBackup.on()) {
            Ui.pickRow(g, "Weekly backup: folder", AutoBackup.place(), v -> backupPlace());
            if (AutoBackup.placed()) Ui.pickRow(g, "Weekly backup: the last one", !AutoBackup.error().isEmpty() ? "It did not work: " + AutoBackup.error() : AutoBackup.last() == 0 ? "none yet; tap to make it now" : Ui.ago(AutoBackup.last()),
                    v -> { Ui.toast(this, "Making a backup…"); backupNow(); });
        }
        Ui.pickRow(g, "Make a backup", "words, settings, highlights, review, books", v -> {
            Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("application/zip");
            i.putExtra(Intent.EXTRA_TITLE, "glossa-backup-" + Stopwatch.day(System.currentTimeMillis()) + ".zip");
            startActivityForResult(i, REQ_BACKUP);
        });
        Ui.pickRow(g, "Restore a backup", "", v -> Ui.dialog(this).setTitle("Restore a backup?")
                .setMessage("Settings and words from the backup replace the ones here (the PC link stays). Books that are already here are kept. Dictionaries, card pictures and videos are not part of a backup.")
                .setPositiveButton("Choose the file", (d, w) -> pick(REQ_RESTORE, new String[]{"application/zip", "application/x-zip-compressed", "application/octet-stream"}, false))
                .setNegativeButton("Cancel", null).show());
        Ui.add(l, g, 0);
        l.addView(Ui.hint(this, "Dictionaries are not in it (import them again, a minute or two each); videos stay where they are. The weekly backup also leaves out the link to the PC and your keys."));

        l.addView(Ui.section(this, "Guides"));
        Guide.settings(this, l);

        // ---- controller
        l.addView(Ui.section(this, "Game controller"));
        g = Ui.group(this);
        Ui.pickRow(g, "Buttons", Pad.hasPad() ? "A controller is connected" : "Xbox, PlayStation, Switch Pro … (Bluetooth or USB)", v -> Pad.settings(this));
        Ui.add(l, g, 0);

        // ---- storage
        l.addView(Ui.section(this, "Storage"));
        g = Ui.group(this);
        Ui.pickRow(g, "What takes space", "dictionaries, videos, books, card media, thumbnails", v -> Storage.show(this, app));
        Ui.add(l, g, 0);

        // ---- updates, problems
        l.addView(Ui.section(this, "This app"));
        g = Ui.group(this);
        Ui.srow(g, "Version " + Updater.myName(app), "New versions are built on GitHub and install over this one (words, books and dictionaries stay)", Ui.small(this, "Check", v -> checkUpdate(true)), null);
        if (Updater.repo(app).isEmpty() || !app.getString(R.string.update_repo).trim().matches("[\\w.-]+/[\\w.-]+")) {
            LinearLayout rr = Ui.col(this);
            rr.setPadding(0, Ui.dp(this, 10), 0, Ui.dp(this, 12));
            android.widget.EditText rp = Ui.input(this, app.prefs().getString("update_repo", ""), "yourname/glossa");
            Ui.add(rr, rp, 6);
            rr.addView(Ui.button(this, "Save the GitHub project", v -> { app.prefs().edit().putString("update_repo", rp.getText().toString().trim()).apply(); show(); }));
            View line = new View(this); line.setBackgroundColor(Ui.LINE); g.addView(line, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1));
            g.addView(rr);
        }
        File last = new File(getFilesDir(), "crash-seen.txt");
        Ui.srow(g, "Problem report", last.isFile() ? "Something went wrong last time: copy the report and send it" : "Nothing has gone wrong so far",
                last.isFile() ? Ui.small(this, "Show", v -> problemReport("Problem report", last)) : null, null);
        Ui.add(l, g, 0);
        return bare ? l : settingsPage(l);
    }

    /** "THE PC" → "The PC" (a settings group's name as a title). */
    private static String niceSec(String name) {
        return (name.charAt(0) + name.substring(1).toLowerCase(Locale.ROOT)).replaceAll("\\bpc\\b", "PC").replaceAll("\\bai\\b", "AI");
    }

    /** The groups of the settings: an icon and what is in them. */
    private static final Object[][] SEC = {{"LOOK", R.drawable.ic_mn_picture, "Theme, colours, app icon"}, {"THE PC", R.drawable.ic_q_screen, "The link, syncing, going away"}, {"REMINDER", R.drawable.ic_mn_clock, "Once a day, at your time"},
            {"WATCHING AND READING", R.drawable.ic_nav_film, "Player, podcasts, stopwatch"}, {"CLAUDE", R.drawable.ic_q_bulb, "The AI while the PC is off"}, {"TRANSCRIPTION", R.drawable.ic_pl_cc, "Subtitles by Groq or Azure"}, {"DICTIONARIES", R.drawable.ic_nav_book, "Which ones, and their order"},
            {"CARDS", R.drawable.ic_mn_cards, "AnkiDroid, the tray, the sound"}, {"SENTENCE AUDIO", R.drawable.ic_pl_audio, "Kept for when the PC is off"}, {"BACKUP", R.drawable.ic_mn_copy, "Weekly, or now"},
            {"STORAGE", R.drawable.ic_q_folder, "What takes space"}, {"GAME CONTROLLER", R.drawable.ic_pl_tune, "What its buttons do"}, {"THIS APP", R.drawable.ic_mn_lyrics, "Version, updates, problem report"},
            {"GUIDES", R.drawable.ic_mn_help, "Every page, step by step"}};

    private String settingsSec = "";                       // the settings group that is open ("" = the list of groups)

    /** The long list of settings, regrouped: a list of groups with what each holds, tap one to open it (the groups' own rows are unchanged). */
    private View settingsPage(LinearLayout all) {
        java.util.LinkedHashMap<String, List<View>> secs = new java.util.LinkedHashMap<>();
        List<View> cur = null;
        for (int i = 0; i < all.getChildCount(); i++) {
            View v = all.getChildAt(i);
            if ("section".equals(v.getTag())) { cur = new ArrayList<>(); secs.put(((TextView) v).getText().toString(), cur); }
            else if (cur != null) cur.add(v);
        }
        for (List<View> vs : secs.values()) for (View v : vs) if (v.getParent() != null) ((ViewGroup) v.getParent()).removeView(v);
        if (!secs.containsKey(settingsSec)) settingsSec = "";
        LinearLayout l = settingsSec.isEmpty() ? Ui.col(this) : new Columns(this);
        int pad = Ui.dp(this, 16);
        l.setPadding(pad, Ui.dp(this, 8), pad, pad * 2);
        if (!settingsSec.isEmpty()) {
            Flow top = Columns.across(new Flow(this, 8));
            top.addView(backRow("Settings", () -> { settingsSec = ""; show(); }));
            Kit.add(l, top, 8);
            TextView t = Ui.text(this, niceSec(settingsSec), 22, Ui.TEXT);
            t.setTypeface(Ui.bold());
            Kit.add(l, Columns.across(t), 8);
            for (View v : secs.get(settingsSec)) l.addView(v);
            return Ui.scroll(this, l);
        }
        // a search over every setting
        LinearLayout box = Ui.col(this);
        Kit.add(l, box, 12);
        LinearLayout hits = Ui.group(this), page = new Columns(this);
        hits.setVisibility(View.GONE);
        l.addView(hits);
        l.addView(page);
        LinearLayout whole = l;
        box.addView(Kit.search(this, "", "Search the settings", t -> {
            String q = Finder.plain(t.trim());
            hits.removeAllViews();
            hits.setVisibility(q.isEmpty() ? View.GONE : View.VISIBLE);
            page.setVisibility(q.isEmpty() ? View.VISIBLE : View.GONE);
            if (q.isEmpty()) return;
            for (String[] s : settingNames()) if (Finder.plain(s[0]).contains(q)) Ui.srow(hits, s[0], s[2], null, v -> { settingsSec = s[1]; show(); });
            if (hits.getChildCount() == 0) hits.addView(Ui.hint(this, "No setting is called that."));
        }));
        l = page;
        // the PC at a glance, then one row per group
        PcLink pc = app.pc();
        long at = app.store().pulledAt();
        Kit.add(l, Kit.actionCard(this, pc == null ? "Not linked to the PC" : "Linked to the PC",
                pc == null ? "Open “The PC” to paste the link." : (at == 0 ? "Not synced yet" : "Last sync " + Ui.ago(at)),
                pc == null ? "Link" : "Sync", v -> { if (pc == null) { settingsSec = "THE PC"; show(); } else sync(); }));

        // groups named and ordered as on the PC; a section nobody placed still shows, in the last one
        String[][] order = {{"Look and phone", "LOOK", "THE PC", "REMINDER"}, {"Reading, watching and words", "WATCHING AND READING", "CLAUDE", "TRANSCRIPTION", "DICTIONARIES"},
                {"Cards and sound", "CARDS", "SENTENCE AUDIO"}, {"App and files", "GUIDES", "BACKUP", "STORAGE", "GAME CONTROLLER", "THIS APP"}};
        Map<String, String> hints = new java.util.HashMap<>();
        hints.put("LOOK", Ui.themeName(app.prefs().getString("theme", "pc")));
        hints.put("CLAUDE", AiLink.own() ? "On" : "Off");
        hints.put("DICTIONARIES", String.valueOf(app.dicts.list().size()));
        List<String> left = new ArrayList<>(secs.keySet());
        for (String[] o : order) left.removeAll(Arrays.asList(o));
        for (int k = 0; k < order.length; k++) {
            List<String> names = new ArrayList<>(Arrays.asList(order[k]).subList(1, order[k].length));
            if (k == order.length - 1) names.addAll(left);
            names.retainAll(secs.keySet());
            if (names.isEmpty()) continue;
            Ui.add(l, Kit.sectionHead(this, order[k][0], null, null), 8);
            LinearLayout g = Ui.group(this);
            for (String name : names) {
                int k0 = 0;
                while (k0 < SEC.length && !SEC[k0][0].equals(name)) k0++;
                String now = hints.getOrDefault(name, "");
                LinearLayout r = Ui.srow(g, niceSec(name), k0 < SEC.length ? (String) SEC[k0][2] : null, Ui.text(this, now + "  ›", 14, Ui.DIM), v -> { settingsSec = name; show(); });
                LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(Ui.dp(this, 22), Ui.dp(this, 22));
                ip.rightMargin = Ui.dp(this, 16);
                r.addView(Ui.icon(this, k0 < SEC.length ? (Integer) SEC[k0][1] : R.drawable.ic_nav_gear, 22, Ui.mix(Ui.ACCENT, Ui.TEXT, Ui.LIGHT ? 0f : 0.2f)), 0, ip);
            }
            Kit.add(l, g);
        }
        return Ui.scroll(this, whole);
    }

    /** Where V is in N (0 when it is not there): the choice to mark in a list. */
    private static int at(int[] n, int v) { for (int i = 0; i < n.length; i++) if (n[i] == v) return i; return 0; }

    private void padDialog() {
        int[] n = {0, 100, 200, 250, 400, 600, 900};
        String[] names = new String[n.length];
        for (int i = 0; i < n.length; i++) names[i] = n[i] + " ms";
        Ui.choose(this, "Extra sound BEFORE the line", names, at(n, app.prefs().getInt("padb_ms", app.prefs().getInt("pad_ms", 250))), i -> {
            app.prefs().edit().putInt("padb_ms", n[i]).apply();
            Ui.choose(this, "Extra sound AFTER the line", names, at(n, app.prefs().getInt("pada_ms", app.prefs().getInt("pad_ms", 250))), j -> { app.prefs().edit().putInt("pada_ms", n[j]).apply(); show(); });
        });
    }

    static String idleName(int s) { return s <= 0 ? "never" : s < 60 ? s + " s" : (s / 60) + " min"; }

    private void idlePick(String key) {
        int[] n = {10, 20, 30, 60, 90, 180, 300, 0};
        String[] names = new String[n.length];
        for (int i = 0; i < n.length; i++) names[i] = n[i] == 0 ? "never (counts while open)" : "after " + idleName(n[i]) + " with nothing happening";
        Ui.choose(this, "The stopwatch stops", names, at(n, app.prefs().getInt(key, key.endsWith("read") ? 90 : 20)), i -> { app.prefs().edit().putInt(key, n[i]).apply(); show(); });
    }

    // ================================================================ updates
    private boolean updateAsked;
    /** The newer build that was found (null: none). */
    static Updater.Found newer;
    private android.app.Dialog updateDialog;

    private void updateCard(LinearLayout l) {
        if (newer == null || newer.build <= Updater.myBuild(app)) return;
        Updater.Found f = newer;
        Kit.add(l, Kit.actionCard(this, "A new version is ready", "Your words, books and dictionaries stay.", "Install", v -> downloadUpdate(f)), 12);
    }

    /** Asks GitHub whether a newer build exists. quiet: from the start of the app (says nothing unless there is one). */
    private void checkUpdate(boolean loud) {
        if (Updater.repo(app).isEmpty()) { if (loud) Ui.toast(this, "Type the GitHub project below first"); return; }
        if (loud) Ui.toast(this, "Looking for a new version…");
        app.bg(() -> {
            try {
                Updater.Found f = Updater.check(app);
                app.prefs().edit().putLong("update_checked", System.currentTimeMillis()).apply();
                app.post(() -> {
                    if (f == null) { if (loud) Ui.alert(this, "Up to date", "This is the newest version (" + Updater.myName(app) + ")."); return; }
                    boolean drawn = newer != null && newer.build == f.build;
                    newer = f;
                    if (isFinishing()) return;
                    if (!drawn && "home".equals(tab)) changedLater();
                    boolean asked = app.prefs().getInt("update_later", 0) == f.build && System.currentTimeMillis() - app.prefs().getLong("update_later_at", 0) < 24L * 3600 * 1000;
                    if (!loud && (asked || updateDialog != null && updateDialog.isShowing())) return;             // said "Later": the card on Home is enough for a day
                    updateDialog = Ui.dialog(this).setTitle("A new version is ready")
                            .setMessage("Install it now? Your words, books and dictionaries stay.")
                            .setNegativeButton("Later", (d, w) -> app.prefs().edit().putInt("update_later", f.build).putLong("update_later_at", System.currentTimeMillis()).apply())
                            .setPositiveButton("Download and install", (d, w) -> downloadUpdate(f)).show();
                });
            } catch (IOException e) { if (loud) app.post(() -> Ui.alert(this, "Could not check", com.batchmine.pocket.core.Why.web(e))); }
        });
    }

    private void downloadUpdate(Updater.Found f) {
        Ui.toast(this, "Downloading… the installer opens when it is done");
        app.bg(() -> {
            try {
                File apk = Updater.download(app, f, p -> { });
                app.post(() -> {
                    if (!Updater.install(this, apk)) Ui.alert(this, "One switch first", "Android asks you to allow this app to install apps. Switch it on, go back, and press “Check for a new version” again.");
                });
            } catch (IOException e) { app.post(() -> { if (!isFinishing()) Ui.dialog(this).setTitle("Download failed")
                    .setMessage(com.batchmine.pocket.core.Why.web(e) + "\n\nIt was tried four times. The browser can fetch the same file: tap GlossaPocket.apk on the page, then open it.")
                    .setPositiveButton("Try again", (d, w) -> downloadUpdate(f)).setNegativeButton("Close", null)
                    .setNeutralButton("Open in the browser", (d, w) -> { try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(Updater.page(f)))); } catch (android.content.ActivityNotFoundException x) { Ui.toast(this, "No browser found"); } }).show(); }); }
        });
    }

    // ================================================================ picking files

    // ================================================================ folders (with subfolders)
    void pickReadEra() { pick(REQ_READERA, new String[]{"*/*"}, false); }

    void pickFolder(int req) {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION | Intent.FLAG_GRANT_PREFIX_URI_PERMISSION);
        startActivityForResult(i, req);
    }

    private static String safe(String s) { return s.replaceAll("[\\\\/:*?\"<>|]", "_").replaceAll("\\s+", " ").trim(); }

    /**
     * A folder of videos and all its subfolders: every video is linked (not copied, unless "copy videos" is on), the subtitle files beside it are copied
     * with it, and the folders give the series: Shows/Dark/Season 2/01.mkv is "Dark", season 2, episode 1 (a name that says the show itself wins).
     */
    private void addVideoFolder(Uri tree, boolean remember) {
        String lang = app.lang();
        Ui.toast(this, "Looking through the folder…");
        app.bg(() -> {
            Folders.Result r = Folders.walk(this, tree);
            if (remember) Folders.remember(this, tree, "video", r.rootName);
            java.util.Set<String> seen = Folders.seen(this, "video");
            android.content.SharedPreferences.Editor ed = app.prefs().edit();
            int added = 0, subs = 0, skipped = 0;
            // the subtitle files of each folder, to find the ones that belong to a video
            Map<String, List<Folders.Item>> subsBy = new java.util.HashMap<>();
            for (Folders.Item it : r.files) if (Player.isSub(it.name)) subsBy.computeIfAbsent(String.join("/", it.rel), k -> new ArrayList<>()).add(it);
            int directVideos = 0;
            for (Folders.Item it : r.files) if (Player.isVideo(it.name) && it.rel.length == 0) directVideos++;
            File dir = app.videoDir();
            for (Folders.Item it : r.files) {
                if (!Player.isVideo(it.name)) continue;
                String id = it.uri.toString();
                if (seen.contains(id)) { skipped++; continue; }
                String[] sh = com.batchmine.pocket.core.Meta.folderShow(r.rootName, it.rel);
                String stem = it.name.replaceAll("\\.[^.]+$", "");
                String prefix = it.rel.length == 0 ? (directVideos > 1 ? safe(r.rootName) + " - " : "") : safe(String.join(" - ", it.rel)) + " - ";
                String base = safe(prefix + stem);
                File link;
                try {
                    boolean copy = app.prefs().getBoolean("copy_videos", false);
                    String ext = it.name.substring(it.name.lastIndexOf('.'));
                    link = Vids.place(base + ext, "", sizeOf(it.uri), "", !copy);
                    if (!copy) {
                        try { getContentResolver().takePersistableUriPermission(it.uri, Intent.FLAG_GRANT_READ_URI_PERMISSION); } catch (RuntimeException ignored) { /* the folder's permission covers it */ }
                        java.nio.file.Files.write(link.toPath(), (it.uri.toString() + "\n" + it.name).getBytes(java.nio.charset.StandardCharsets.UTF_8));
                    } else {
                        try (InputStream in = getContentResolver().openInputStream(it.uri)) { Vids.save(in, link); }
                    }
                } catch (IOException | RuntimeException e) { continue; }
                added++;
                seen.add(id);
                String ln = link.getName();
                ed.putString("vlang_" + ln, lang);
                com.batchmine.pocket.core.Shows.Ep own = com.batchmine.pocket.core.Shows.of(it.name);
                if (own.show.isEmpty() && !sh[0].isEmpty()) ed.putString("vshow_" + ln, sh[0]);
                int season = Integer.parseInt(sh[1]);
                if (season > 0 && own.season <= 0) ed.putInt("vseason_" + ln, season);
                // its subtitle files: the same folder, the same name up to the language mark
                String linkStem = ln.replaceAll("\\.[^.]+$", "");
                for (Folders.Item sf : subsBy.getOrDefault(String.join("/", it.rel), new ArrayList<>())) {
                    String ss = sf.name.replaceAll("\\.[^.]+$", "");
                    if (!(ss.equalsIgnoreCase(stem) || ss.toLowerCase(Locale.ROOT).startsWith(stem.toLowerCase(Locale.ROOT) + "."))) continue;
                    String tag = ss.length() > stem.length() ? ss.substring(stem.length() + 1) : Player.guessLang(sf.name);
                    String nn = linkStem + "." + (tag.isEmpty() ? "sub" : safe(tag)) + sf.name.substring(sf.name.lastIndexOf('.'));
                    File dest = new File(dir, nn);
                    if (dest.exists()) continue;
                    try (InputStream in = getContentResolver().openInputStream(sf.uri); OutputStream out = new FileOutputStream(dest)) { byte[] b = new byte[1 << 14]; int n; while (in != null && (n = in.read(b)) > 0) out.write(b, 0, n); subs++; }
                    catch (IOException | RuntimeException e) { dest.delete(); }
                }
            }
            ed.apply();
            Folders.markSeen(this, "video", seen);
            int a = added, s2 = subs, sk = skipped;
            boolean cut = r.cut;
            app.post(() -> {
                Ui.toast(this, a == 0 ? (sk > 0 ? "Nothing new in “" + r.rootName + "”" : "No videos found in “" + r.rootName + "”") : a + " video(s) added from “" + r.rootName + "”" + (s2 > 0 ? " with " + s2 + " subtitle file(s)" : "") + (cut ? " (the folder is very big: look again for the rest)" : ""));
                show();
            });
        });
    }

    /** Looks again through the folders you added for files that are new. */
    private void rescanFolders(String kind) {
        int n = 0;
        for (String[] f : Folders.saved(this)) if (f[1].equals(kind)) { n++; Uri u = Uri.parse(f[0]); if (kind.equals("video")) addVideoFolder(u, false); else BookFolder.again(this, u); }
        if (n == 0) Ui.toast(this, "No folder added yet: “Add a folder” first");
    }

    void foldersMenu(String kind) {
        List<String[]> fs = new ArrayList<>();
        for (String[] f : Folders.saved(this)) if (f[1].equals(kind)) fs.add(f);
        List<String> items = new ArrayList<>(Arrays.asList("Add a folder…", "Look for new files in my folders"));
        for (String[] f : fs) items.add("Stop watching “" + f[2] + "”");
        Ui.choose(this, kind.equals("video") ? "Folders of videos" : "Folders of books", items.toArray(new String[0]), -1, i -> {
            if (i == 0) pickFolder(kind.equals("video") ? REQ_VFOLDER : REQ_BFOLDER);
            else if (i == 1) rescanFolders(kind);
            else { Folders.forget(this, fs.get(i - 2)[0], kind); Ui.toast(this, "Not looked at any more (the videos or books already added stay)"); }
        });
    }

    private void pick(int req, String[] types, boolean multiple) {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("*/*");
        i.putExtra(Intent.EXTRA_MIME_TYPES, types);
        i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, multiple);
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        startActivityForResult(i, req);
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == REQ_QR || req == REQ_SNAP) {                         // the camera gives no data back: the photo is in its file
            if (res == RESULT_OK && Scan.file(this).length() > 0) { if (req == REQ_QR) readCode(); else scanRead(Scan.uri(this)); }
            return;
        }
        if (res != RESULT_OK || data == null) return;
        if (req == REQ_BACKUP && data.getData() != null) { makeBackup(data.getData()); return; }
        if (req == REQ_ABFOLDER && data.getData() != null) {
            Uri tree = data.getData();
            try { getContentResolver().takePersistableUriPermission(tree, Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION); }
            catch (RuntimeException e) { Ui.alert(this, "That folder cannot be used", "Android does not let Glossa keep writing to it. Choose another one."); return; }
            app.bg(() -> {
                String name = Folders.name(this, tree);
                app.post(() -> { AutoBackup.choose(tree, name); show(); backupNow(); });
            });
            return;
        }
        if (req == REQ_RESTORE && data.getData() != null) { restoreBackup(data.getData()); return; }
        if ((req == REQ_VFOLDER || req == REQ_BFOLDER) && data.getData() != null) {
            Uri tree = data.getData();
            try { getContentResolver().takePersistableUriPermission(tree, Intent.FLAG_GRANT_READ_URI_PERMISSION); } catch (RuntimeException ignored) { /* not persistable: works this once */ }
            if (req == REQ_VFOLDER) addVideoFolder(tree, true); else BookFolder.ask(this, tree);
            return;
        }
        if (req == REQ_READERA && data.getData() != null) { FromReadEra.open(this, data.getData()); return; }
        if (req == REQ_REFOLDER && data.getData() != null) {
            Uri tree = data.getData();
            try { getContentResolver().takePersistableUriPermission(tree, Intent.FLAG_GRANT_READ_URI_PERMISSION); } catch (RuntimeException ignored) { /* not persistable: works this once */ }
            FromReadEra.folder(this, tree);
            return;
        }
        List<Uri> uris = new ArrayList<>();
        if (data.getClipData() != null) { ClipData cd = data.getClipData(); for (int i = 0; i < cd.getItemCount(); i++) uris.add(cd.getItemAt(i).getUri()); }
        else if (data.getData() != null) uris.add(data.getData());
        if (uris.isEmpty()) return;
        if (req == REQ_BOOK) addBook(uris.get(0));
        else if (req == REQ_VIDEO) addVideos(uris);
        else if (req == REQ_DICT) importDict(uris.get(0));
        else if (req == REQ_DICTCC) importDictCc(uris.get(0));
        else if (req == REQ_PHOTO) photoBook(uris);
        else if (req == REQ_SCAN) scanRead(uris.get(0));
    }

    /** "Read a picture": a photo or screenshot (a sign, a menu, a page, a game) is read by the phone, or by the PC (tesseract / manga-ocr); the text opens in "Look up a sentence". */
    /** A photo of a page, sign or menu, taken now. */
    private void snapText() {
        if (noReader()) return;
        Ocr.prepare(this, app.lang());
        Scan.photo(this, REQ_SNAP);
    }

    /** The code on the PC's Phone page, from a photo of the screen. */
    private void readCode() {
        app.bg(() -> {
            String t = null;
            try { t = Scan.code(this, Scan.uri(this)); } catch (IOException | RuntimeException | OutOfMemoryError ignored) { }
            Scan.file(this).delete();
            PcLink p = PcLink.parse(t);
            String got = t;
            app.post(() -> {
                if (p != null) linkPc(p);
                else Ui.alert(this, got == null ? "No code found" : "Not the code of Glossa", got == null ? "Take the photo again, a little closer and straight on, so that the code fills most of the picture." : "The right one is on the PC: Glossa → Phone (gear menu), with Phone access switched on.");
            });
        });
    }

    /** Keeps the link and says whether the PC answers. */
    private void linkPc(PcLink p) {
        app.prefs().edit().putString("pc_link", p.link()).apply();
        Ui.toast(this, "Asking the PC…");
        app.bg(() -> {
            try {
                Map<String, Object> h = p.get("/api/pocket/hello", 6000);
                app.post(() -> { Ui.alert(this, "Connected", "Glossa on “" + Json.str(h.get("name"), "the PC") + "” answered." + (Boolean.TRUE.equals(h.get("anki")) ? "\nAnki is open there." : "\nAnki is not open there (cards wait until it is).")); show(); });
            } catch (IOException e) { app.post(() -> { Ui.alert(this, "Not connected", explain(e)); show(); }); }
        });
    }

    /** A file from another app: a book opens at once, subtitles go to the videos. */
    private void openFile(Uri u, String type) {
        if (!"content".equals(u.getScheme())) return;
        String name = nameOf(u), low = name.toLowerCase(Locale.ROOT);
        if (Player.isSub(name)) { addVideos(java.util.Collections.singletonList(u)); return; }
        String as = name.indexOf('.') < 0 && type != null && type.startsWith("text/html") ? name + ".html" : name, lang = app.lang();
        Ui.toast(this, "Reading the book…");
        app.bg(() -> {
            try {
                String id = BookAdd.from(this, u, as, lang, b -> BookFolder.of(b, lang));
                app.post(() -> { show(); startActivity(new Intent(this, Reader.class).putExtra("id", id)); });
            } catch (BookAdd.Scan e) { app.post(() -> BookAdd.ask(this, e)); }
            catch (com.batchmine.pocket.core.ReadEra.IsOne e) { app.post(() -> FromReadEra.open(this, u)); }
            catch (IOException | RuntimeException e) { app.post(() -> Ui.alert(this, "Could not open the book", explain(e))); }
        });
    }

    void scanPicture() {
        if (noReader()) return;
        Intent i = new Intent(Intent.ACTION_GET_CONTENT);
        i.setType("image/*");
        startActivityForResult(Intent.createChooser(i, "A picture with text"), REQ_SCAN);
    }

    private void scanRead(Uri u) {
        String lang = app.lang();
        PcLink pc = app.pc();
        boolean here = Ocr.here(lang) || pc == null;
        Ui.toast(this, here ? "Reading the picture…" : "The PC is reading the picture…");
        app.bg(() -> {
            IOException mine = null;
            String t = "";
            if (here) try { t = Ocr.read(this, u, lang); } catch (IOException e) { mine = e; } catch (OutOfMemoryError e) { mine = new IOException("The phone ran out of memory"); }
            if (t.isEmpty() && pc != null && !(here && PcBar.reach == PcBar.GONE)) {          // (the phone found nothing or could not: the PC tries)
                try {
                    Map<String, Object> body = new java.util.LinkedHashMap<>();
                    body.put("lang", lang); body.put("image", jpegDataUrl(u));
                    t = Json.str(pc.post("/api/ocr/image", body, 120000).get("text"), "").trim();
                    mine = null;
                } catch (IOException | RuntimeException e) {
                    if (!here && Ocr.can(lang)) try { t = Ocr.read(this, u, lang); } catch (IOException x) { mine = x; }
                    else if (mine == null && !here) mine = new IOException(explain(e), e);
                }
            }
            String text = t;
            IOException bad = mine;
            app.post(() -> {
                if (isFinishing() || isDestroyed()) return;
                if (!text.isEmpty()) Lookup.open(this, text);
                else if (bad != null) Ui.alert(this, "Could not read the picture", explain(bad));
                else Ui.alert(this, "Nothing to read", "There is no text in that picture that could be read. Try a closer, straighter picture.");
            });
        });
    }

    /** Nothing here can read a picture in this language: says so. */
    private boolean noReader() {
        if (app.pc() != null || Ocr.can(app.lang())) return false;
        Ui.toast(this, "Link the PC first (Settings): it reads pictures in " + Lang.name(app.lang()));
        return true;
    }

    /** Where the weekly backup goes. */
    private void backupPlace() {
        if (android.os.Build.VERSION.SDK_INT < 29) { pickBackupFolder(); return; }
        Ui.choose(this, "Keep the weekly backup in", new String[]{"Downloads/Glossa", "A folder I choose"}, app.prefs().getString("ab_tree", "").isEmpty() ? 0 : 1, i -> {
            if (i == 1) { pickBackupFolder(); return; }
            AutoBackup.choose(null, "");
            show();
        });
    }

    private void pickBackupFolder() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        startActivityForResult(i, REQ_ABFOLDER);
    }

    private void backupNow() {
        AutoBackup.now(err -> {
            if (isFinishing() || isDestroyed()) return;
            if (err.isEmpty()) Ui.toast(this, "Saved in " + AutoBackup.place()); else Ui.alert(this, "The backup was not saved", err);
            show();
        });
    }

    private void makeBackup(Uri to) {
        app.bg(() -> {
            try (java.io.OutputStream o = getContentResolver().openOutputStream(to)) {
                app.settleStores();
                int n = com.batchmine.pocket.core.Backup.write(o, app.prefs().getAll(), AutoBackup.folders());
                app.post(() -> Ui.alert(this, "Backup saved", n + " files and all settings are in the backup."));
            } catch (IOException | RuntimeException ex) { app.post(() -> Ui.alert(this, "The backup was not saved", ex.toString())); }
        });
    }

    private void restoreBackup(Uri from) {
        app.bg(() -> {
            try (java.io.InputStream in = getContentResolver().openInputStream(from)) {
                com.batchmine.pocket.core.Backup.Result r = com.batchmine.pocket.core.Backup.read(in, AutoBackup.folders(), com.batchmine.pocket.core.Backup.names("books"));
                android.content.SharedPreferences.Editor e = app.prefs().edit();
                String link = app.prefs().getString("pc_link", "");
                for (Map.Entry<String, com.batchmine.pocket.core.Backup.Pref> x : r.prefs.entrySet()) {
                    String k = x.getKey();
                    Object v = x.getValue().value;
                    if (k.equals("pc_link") && !link.isEmpty() || k.startsWith("ab_")) continue;       // (the weekly backup's folder belongs to the phone it was chosen on)
                    switch (x.getValue().type) {
                        case "b": e.putBoolean(k, Boolean.TRUE.equals(v)); break;
                        case "i": e.putInt(k, (int) Json.num(v, 0)); break;
                        case "l": e.putLong(k, (long) Json.num(v, 0)); break;
                        case "f": e.putFloat(k, (float) Json.num(v, 0)); break;
                        case "ss": { java.util.Set<String> ss = new java.util.TreeSet<>(); for (Object o : Json.arr(v)) ss.add(String.valueOf(o)); e.putStringSet(k, ss); break; }
                        default: e.putString(k, Json.str(v, ""));
                    }
                }
                e.apply();
                app.forgetStores();
                Review.forget();
                app.post(() -> { Ui.alert(this, "Restored", r.prefs.size() + " settings and " + r.files + " files came back. Close the app and open it again to see everything."); show(); });
            } catch (com.batchmine.pocket.core.ReadEra.IsOne ex) { app.post(() -> FromReadEra.open(this, from)); }
            catch (IOException | RuntimeException ex) { app.post(() -> Ui.alert(this, "Could not restore", ex.toString())); }
        });
    }

    /** Pictures of book pages: sent to the PC (tesseract reads the text), the new book is then copied here. */
    private void photoBook(List<Uri> uris) {
        PcLink pc = app.pc();
        if (noReader()) return;
        if (Ocr.can(app.lang()) && (pc == null || PcBar.reach != PcBar.HERE)) { photoBookHere(uris); return; }
        String lang = app.lang();
        Ui.toast(this, "Sending " + uris.size() + " picture(s) to the PC to be read…");
        Jobs.add(this, new Jobs.Job("photo:" + System.currentTimeMillis(), "Text from " + uris.size() + " picture(s)", Jobs.WAIT, j -> {
                j.at("The PC reads the text", 0);
                List<Object> images = new ArrayList<>();
                for (Uri u : uris.subList(0, Math.min(10, uris.size()))) images.add(jpegDataUrl(u));
                Map<String, Object> body = new java.util.LinkedHashMap<>();
                body.put("lang", lang); body.put("images", images);
                Map<String, Object> r = pc.post("/api/reader/photo", body, 300000);
                String key = Json.str(r.get("key"), "");
                if (key.isEmpty()) throw new IOException("The PC could not read the text from the picture");
                Book done = PcWork.book(j, key, lang);
                app.post(() -> { Ui.toast(app, "“" + done.title + "” is in your books"); if (!isFinishing() && !isDestroyed()) show(); });
        }));
    }

    /** The same without the PC: the phone reads the pages. */
    private void photoBookHere(List<Uri> uris) {
        String lang = app.lang();
        List<Uri> us = uris.subList(0, Math.min(30, uris.size()));
        Ui.toast(this, "Reading " + us.size() + (us.size() == 1 ? " picture…" : " pictures…"));
        Jobs.add(this, new Jobs.Job("photo:" + System.currentTimeMillis(), "Text from " + us.size() + (us.size() == 1 ? " picture" : " pictures"), Jobs.MAKE, j -> {
            StringBuilder sb = new StringBuilder();
            for (int k = 0; k < us.size(); k++) {
                if (j.cancelled) throw new IOException("stopped");
                j.at("Page " + (k + 1) + " of " + us.size(), k / (double) us.size());
                String t = Ocr.read(app, us.get(k), lang);
                if (!t.isEmpty()) sb.append(sb.length() > 0 ? "\n\n" : "").append(t);
            }
            if (sb.length() == 0) throw new IOException("There is no text in it that could be read. Try closer, straighter pictures.");
            String first = sb.toString().split("\n", 2)[0];
            Book bk = Book.fromText(sb.toString(), first.length() > 60 ? first.substring(0, 58) + "…" : first);
            bk.id = "ph" + Long.toString(System.currentTimeMillis(), 36) + "p";
            bk.lang = lang;
            bk.write(new File(app.dir("books"), bk.id + ".json"));
            app.post(() -> { Ui.toast(app, "“" + bk.title + "” is in your books"); if (!isFinishing() && !isDestroyed()) show(); });
        }));
    }

    /** A picture as a JPEG data URL, at most 2600 px on the long side (the text stays readable, the upload stays small). */
    private String jpegDataUrl(Uri u) throws IOException {
        android.graphics.Bitmap b = Ocr.picture(this, u);
        try {
            java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
            b.compress(android.graphics.Bitmap.CompressFormat.JPEG, 90, bo);
            return "data:image/jpeg;base64," + android.util.Base64.encodeToString(bo.toByteArray(), android.util.Base64.NO_WRAP);
        } finally { b.recycle(); }
    }

    private String nameOf(Uri u) {
        try (Cursor c = getContentResolver().query(u, null, null, null, null)) {
            if (c != null && c.moveToFirst()) { int i = c.getColumnIndex(OpenableColumns.DISPLAY_NAME); if (i >= 0) return c.getString(i); }
        } catch (RuntimeException ignored) { }
        String s = u.getLastPathSegment();
        return s == null ? "file" : s.substring(s.lastIndexOf('/') + 1);
    }

    private void addBook(Uri u) {
        String name = nameOf(u), lang = app.lang();
        Ui.toast(this, "Reading the book…");
        app.bg(() -> {
            try {
                long t0 = System.currentTimeMillis();
                String id = BookAdd.from(this, u, name, lang, b -> BookFolder.of(b, lang));
                Book got = Book.read(new File(app.dir("books"), id + ".json"));
                app.post(() -> { Ui.toast(this, "“" + got.title + (new File(app.dir("books"), id + ".json").lastModified() < t0 - 2000 ? "” was here already. Its contents are up to date now" : "” added") + (got.lang.equals(lang) ? "" : " to your " + com.batchmine.pocket.core.Lang.name(got.lang) + " books")); show(); });
            } catch (BookAdd.Scan e) { app.post(() -> BookAdd.ask(this, e)); }
            catch (com.batchmine.pocket.core.ReadEra.IsOne e) { app.post(() -> FromReadEra.open(this, u)); }
            catch (IOException | RuntimeException e) { app.post(() -> Ui.alert(this, "Could not add the book", explain(e))); }
        });
    }

    private void addVideos(List<Uri> uris) {
        Ui.toast(this, "Copying…");
        app.bg(() -> {
            List<String> names = new ArrayList<>();
            for (Uri u : uris) names.add(Stream.safe(nameOf(u)));
            boolean copies = app.prefs().getBoolean("copy_videos", false);
            String lang = app.lang();
            List<File> videos = new ArrayList<>();
            Map<File, String> was = new java.util.HashMap<>();                     // the video's own file name (its name here can be another one)
            int n = 0;
            String err = "";
            for (int k = 0; k < uris.size(); k++) {
                String name = names.get(k);
                if (!Player.isVideo(name)) continue;
                try { File f = addVideo(uris.get(k), name, copies, lang); videos.add(f); was.put(f, name); n++; }
                catch (IOException | RuntimeException e) { err = name + ": " + explain(e); }
            }
            for (int k = 0; k < uris.size(); k++) {
                String name = names.get(k);
                if (Player.isVideo(name)) continue;
                File dest = new File(app.videoDir(), name), of = null;
                if (Player.isSub(name)) {
                    // Subtitle files picked together with one video belong to it (VIDEO.de.srt …); with several, by their name.
                    for (File f : videos) if (videos.size() == 1 || name.toLowerCase(Locale.ROOT).startsWith(was.get(f).replaceAll("\\.[^.]+$", "").toLowerCase(Locale.ROOT) + ".")) of = f;
                    if (of != null) {
                        String stem = was.get(of).replaceAll("\\.[^.]+$", "");
                        dest = name.toLowerCase(Locale.ROOT).startsWith(stem.toLowerCase(Locale.ROOT) + ".") ? new File(app.videoDir(), Player.niceName(of) + name.substring(stem.length()))
                                : Vids.newSub(of, Player.guessLang(name), name.substring(name.lastIndexOf('.')).toLowerCase(Locale.ROOT));
                    }
                }
                try (InputStream in = getContentResolver().openInputStream(uris.get(k))) { Vids.save(in, dest); n++; }
                catch (IOException | RuntimeException e) { err = name + ": " + explain(e); }
            }
            int count = n;
            String why = err;
            app.post(() -> {
                if (why.isEmpty()) Ui.toast(this, count + " file(s) added"); else Ui.alert(this, count == 0 ? "Could not add it" : count + " added, but not everything", why);
                show();
            });
        });
    }

    /** One picked video: a link to where it lies, or (COPIES, or when it cannot be linked) a copy. The same video again takes the same place. */
    private File addVideo(Uri u, String name, boolean copies, String lang) throws IOException {
        long size = sizeOf(u);
        File f = null;
        for (File x : Vids.all()) {                                                // the same one again
            if (!Player.videoName(x).equalsIgnoreCase(name)) continue;
            if (Vids.isLink(x) ? Player.videoUri(x).equals(u) || size > 0 && app.prefs().getLong("vsize_" + x.getName(), 0) == size : size > 0 && x.length() == size) f = x;
        }
        if (f != null && !Vids.isLink(f)) return f;
        boolean link = !copies;
        if (link) try { getContentResolver().takePersistableUriPermission(u, Intent.FLAG_GRANT_READ_URI_PERMISSION); } catch (SecurityException e) { link = false; }     // this app of files cannot be linked: copy instead
        String folder = Vids.folderOf(u);
        if (link) {
            if (f == null) f = Vids.place(name, "", size, folder, true);
            java.nio.file.Files.write(f.toPath(), (u + "\n" + name).getBytes(java.nio.charset.StandardCharsets.UTF_8));
        } else {
            if (f == null) f = Vids.place(name, "", size, folder, false);
            else { File c = new File(app.videoDir(), Player.niceName(f) + name.substring(name.lastIndexOf('.'))); Vids.remember(c, name, "", size); f = c; }
            try (InputStream in = getContentResolver().openInputStream(u)) { Vids.save(in, f); }
        }
        android.content.SharedPreferences.Editor ed = app.prefs().edit().putString("vlang_" + f.getName(), lang);
        if (!Player.niceName(f).equalsIgnoreCase(name.replaceAll("\\.[^.]+$", ""))) Vids.show(f, name, folder, ed);      // "01.mkv" of another folder: that folder is its series
        ed.apply();
        return f;
    }

    private long sizeOf(Uri u) {
        try (android.database.Cursor c = getContentResolver().query(u, new String[]{android.provider.OpenableColumns.SIZE}, null, null, null)) {
            if (c != null && c.moveToFirst() && !c.isNull(0)) return c.getLong(0);
        } catch (RuntimeException ignored) { }
        return 0;
    }

    /** The dictionaries of the PC for this language: what is not on the phone yet comes with a tap. */
    private View pcDicts() {
        LinearLayout c = Kit.card(this, null);
        TextView h = Ui.text(this, "On your PC, " + Kit.langName(app.lang()), 16, Ui.TEXT);
        h.setTypeface(Ui.medium());
        c.addView(h);
        String lang = app.lang();
        List<Object> all = PcDicts.list(lang, () -> { if (!isFinishing() && "settings".equals(tab)) show(); });
        if (all == null || all.isEmpty()) {
            String err = PcDicts.error(lang);
            c.addView(Ui.hint(this, all != null ? "The PC has no dictionary files for this language." : err.isEmpty() ? "Looking at the PC's dictionaries…" : err));
            if (all != null || !err.isEmpty()) { Flow f = new Flow(this, 8); f.addView(Kit.assist(this, "Look again", "Ask the PC again", false, v -> { PcDicts.forget(); show(); })); c.addView(f); }
            return c;
        }
        List<Map<String, Object>> want = new ArrayList<>();
        long sum = 0;
        for (Object o : all) {
            Map<String, Object> x = Json.obj(o);
            String have = PcDicts.have(x, lang);
            Jobs.Job j = Jobs.get(PcDicts.jobId(x));
            boolean busy = j != null && j.active();
            String s = busy ? (j.note.isEmpty() ? "Waiting" : j.note) + " · " + j.percent + "%" : j != null && j.state.equals("failed") ? "Not copied: " + j.error : have.equals("here") ? "✓ on the phone"
                    : (have.equals("old") ? "another version is on the phone · " : "") + Json.str(x.get("kind"), "") + " · " + Ui.size((long) Json.num(x.get("size"), 0));
            boolean can = !busy && !have.equals("here");
            Ui.srow(c, Json.str(x.get("title"), ""), s, can ? Kit.textButton(this, have.equals("old") ? "Update" : "Copy", "Copy " + Json.str(x.get("title"), "") + " to the phone", false,
                    v -> PcDicts.get(this, java.util.Collections.singletonList(x), lang, this::show)) : null, null);
            if (can && have.isEmpty()) { want.add(x); sum += (long) Json.num(x.get("size"), 0); }
        }
        if (want.size() > 1) {
            Flow f = new Flow(this, 8);
            f.setPadding(0, Ui.dp(this, 10), 0, 0);
            f.addView(Kit.assist(this, "Copy all " + want.size() + " (" + Ui.size(sum) + ")", "Copy all dictionaries of the PC to the phone", true, v -> PcDicts.get(this, want, lang, this::show)));
            c.addView(f);
        }
        return c;
    }

    private void importDict(Uri u) {
        TextView msg = Ui.text(this, "Reading the dictionary…", 14, Ui.TEXT);
        LinearLayout box = Ui.col(this);
        box.setPadding(Ui.dp(this, 20), Ui.dp(this, 10), Ui.dp(this, 20), Ui.dp(this, 10));
        box.addView(msg);
        AlertDialog dlg = Ui.dialog(this).setTitle("Importing").setView(box).setCancelable(false).show();
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        app.bg(() -> {
            try (InputStream in = getContentResolver().openInputStream(u)) {
                File d = Dict.importZip(new java.io.BufferedInputStream(in, 1 << 16), app.dicts.root, (what, n) -> app.post(() -> msg.setText(what.equals("sorting") ? "Sorting… (nearly done)" : n + " entries read…")));
                Dict.setLang(d, app.lang());
                app.dicts.reload();
                app.post(() -> { Ui.dismiss(dlg); getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); Ui.toast(this, "Imported " + d.getName()); show(); });
            } catch (IOException | RuntimeException e) {
                app.post(() -> { Ui.dismiss(dlg); getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); Ui.alert(this, "Could not import", explain(e)); });
            }
        });
    }

    /** A dict.cc vocabulary file: read once into the app's own small file (a minute or so for the big ones). */
    private void importDictCc(Uri u) {
        String name = "dict.cc";
        try (android.database.Cursor c = getContentResolver().query(u, new String[]{android.provider.OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (c != null && c.moveToFirst() && c.getString(0) != null) name = c.getString(0);
        } catch (RuntimeException ignored) { }
        final String fname = name, lang = app.lang();
        TextView msg = Ui.text(this, "Reading dict.cc…", 14, Ui.TEXT);
        LinearLayout box = Ui.col(this);
        box.setPadding(Ui.dp(this, 20), Ui.dp(this, 10), Ui.dp(this, 20), Ui.dp(this, 10));
        box.addView(msg);
        AlertDialog dlg = Ui.dialog(this).setTitle("Importing").setView(box).setCancelable(false).show();
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        app.bg(() -> {
            File out = new File(app.dir("dictcc"), fname.replaceAll("\\.[A-Za-z0-9]{1,4}$", "").replaceAll("[^\\w. -]+", "_") + " [" + lang + "].dcc");
            try (InputStream in = getContentResolver().openInputStream(u); java.io.OutputStream o = new java.io.BufferedOutputStream(new java.io.FileOutputStream(out))) {
                int n = com.batchmine.pocket.core.DictCc.convert(new java.io.BufferedInputStream(in, 1 << 16), fname, lang, o);
                app.dictCcChanged();
                app.post(() -> { Ui.dismiss(dlg); getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); Ui.toast(this, "dict.cc: " + n + " entries"); show(); });
            } catch (IOException | RuntimeException e) {
                out.delete();
                app.post(() -> { Ui.dismiss(dlg); getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); Ui.alert(this, "Could not import", explain(e)); });
            }
        });
    }

    static byte[] readAll(InputStream in) throws IOException {
        java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream();
        byte[] buf = new byte[1 << 16];
        int r;
        while ((r = in.read(buf)) > 0) o.write(buf, 0, r);
        return o.toByteArray();
    }
}
