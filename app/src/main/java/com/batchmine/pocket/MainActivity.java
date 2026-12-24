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
import com.batchmine.pocket.core.Dict;
import com.batchmine.pocket.core.Json;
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
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** The main screen: Home (continue, shelves), Books, Videos, Words and Settings, with the language and the sync button on top. */
public final class MainActivity extends Activity {
    static final int REQ_BOOK = 1, REQ_VIDEO = 2, REQ_DICT = 3, REQ_PHOTO = 4, REQ_VFOLDER = 5, REQ_BFOLDER = 6, REQ_BACKUP = 11, REQ_RESTORE = 12, REQ_DICTCC = 13, REQ_SCAN = 14, REQ_QR = 15, REQ_SNAP = 16;
    private App app;
    private FrameLayout body;
    private TextView langBtn, status, pageTitle;
    private String tab = "home";
    private static volatile boolean syncing;
    private final List<View> tabs = new ArrayList<>();
    private TextView syncBtn;
    private PcBar pcBar;                                      // what plays on the PC, above the tabs
    private String syncErr = "";                              // the last quiet sync's trouble ("" = none)
    private android.widget.ImageView gear;
    private String before = "home";
    private String openShow, openPc, openPod, openBookId, openList, openMore, tagFilter = "", bookTagFilter = "";                       // a series page / a book page is open inside its tab                             // the tab to go back to from Settings

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        app = App.get();
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        Ui.bars(this);
        LinearLayout root = Ui.col(this);
        root.setBackgroundColor(Ui.BG);
        int p = Ui.dp(this, 12);
        // top bar: the page's title, then language, sync and settings; one quiet line about the page under it
        LinearLayout top = Ui.row(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(Ui.dp(this, 16), Ui.dp(this, 6), Ui.dp(this, 4), 0);
        Extras.register();
        pageTitle = Ui.text(this, "Read", 26, Ui.TEXT);                         // (21 Dec 2026) the title shares the row with the actions: more room for the page
        pageTitle.setTypeface(Ui.bold());
        pageTitle.setSingleLine(true);
        pageTitle.setEllipsize(android.text.TextUtils.TruncateAt.END);
        top.addView(pageTitle, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        LinearLayout langPill = Ui.row(this);                                     // ‹ DE ›: one outlined pill, the arrows step the language, the name opens the list
        langPill.setGravity(Gravity.CENTER_VERTICAL);
        android.graphics.drawable.GradientDrawable lpb = Ui.round(0x00000000, Ui.dp(this, 99));
        lpb.setStroke(Math.max(1, Ui.dp(this, 1)), Ui.outlineVar());
        langPill.setBackground(lpb);
        TextView prevL = Ui.text(this, "‹", 18, Ui.DIM), nextL = Ui.text(this, "›", 18, Ui.DIM);
        for (TextView a : new TextView[]{prevL, nextL}) { a.setGravity(Gravity.CENTER); a.setBackground(Ui.press(0x00000000, 0, Ui.dp(this, 99))); }
        prevL.setContentDescription("Previous language"); prevL.setOnClickListener(v -> stepLang(-1));
        nextL.setContentDescription("Next language"); nextL.setOnClickListener(v -> stepLang(1));
        langBtn = Ui.text(this, app.lang().toUpperCase(Locale.ROOT), 14, Ui.TEXT);
        langBtn.setTypeface(Ui.medium());
        langBtn.setGravity(Gravity.CENTER);
        langBtn.setPadding(Ui.dp(this, 4), 0, Ui.dp(this, 4), 0);
        langBtn.setContentDescription("Language");
        langBtn.setOnClickListener(v -> pickLang());
        langPill.addView(prevL, new LinearLayout.LayoutParams(Ui.dp(this, 32), Ui.dp(this, 36)));
        langPill.addView(langBtn, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, Ui.dp(this, 36)));
        langPill.addView(nextL, new LinearLayout.LayoutParams(Ui.dp(this, 32), Ui.dp(this, 36)));
        android.content.res.Configuration conf = getResources().getConfiguration();
        if (conf.screenWidthDp / Math.max(1f, conf.fontScale) < 340) { prevL.setVisibility(View.GONE); nextL.setVisibility(View.GONE); langBtn.setPadding(Ui.dp(this, 14), 0, Ui.dp(this, 14), 0); }   // large letters: no room for the arrows, a tap still lists the languages
        top.addView(langPill);
        syncBtn = Ui.text(this, "Sync", 13, Ui.DIM);                            // whether the PC answers: a green dot or an empty ring; a tap tells more and syncs
        syncBtn.setGravity(Gravity.CENTER);
        syncBtn.setSingleLine(true);
        syncBtn.setPadding(Ui.dp(this, 12), 0, Ui.dp(this, 12), 0);
        syncBtn.setBackground(Ui.press(0x00000000, 0, Ui.dp(this, 99)));
        syncBtn.setOnClickListener(v -> pcSheet());
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, Ui.dp(this, 40));
        slp.leftMargin = Ui.dp(this, 4);
        top.addView(syncBtn, slp);
        View find = Ui.icon(this, R.drawable.ic_mn_search, 24, Ui.DIM);        // one search for everything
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
        status.setPadding(Ui.dp(this, 16), 0, Ui.dp(this, 16), Ui.dp(this, 10));
        root.addView(status);
        body = new FrameLayout(this);
        root.addView(body, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        // bottom bar: the PC side-menu icons (ICON.home / film / book / letters in mine_gui.js) with their names under them
        LinearLayout bar = Ui.row(this);
        bar.setBackgroundColor(Ui.mix(Ui.BG, Ui.CARD, 0.65f));                 // the bottom bar: a step off the page, no line over it
        // four tabs (21 Dec 2026), named as on the PC: Home first, then Read, Watch, Words; the app opens on Home
        int[] icons = {R.drawable.ic_nav_home, R.drawable.ic_nav_book, R.drawable.ic_nav_film, R.drawable.ic_nav_letters};
        String[][] names = {{"home", "Home"}, {"books", "Read"}, {"videos", "Watch"}, {"words", "Words"}};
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
            tabs.add(v);
        }
        pcBar = new PcBar(this);
        pcBar.changed = this::pcChanged;
        root.addView(pcBar.view);
        root.addView(bar);
        FrameLayout whole = new FrameLayout(this);
        whole.addView(root);
        XmasFx fx = XmasFx.of(this);                                            // the Christmas themes: lights and snow over the page, as on the PC
        if (fx != null) whole.addView(fx);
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
            swX = e.getRawX(); swY = e.getRawY(); swT = e.getEventTime();
            swOk = app.prefs().getBoolean("swipe_tabs", true) && openShow == null && openPc == null && openPod == null && openBookId == null && openMore == null && !"settings".equals(tab) && !inSideScroll(body, swX, swY);
        } else if (e.getActionMasked() == android.view.MotionEvent.ACTION_UP && swOk) {
            float dx = e.getRawX() - swX, dy = e.getRawY() - swY;
            long dt = e.getEventTime() - swT;
            if (Math.abs(dx) > Ui.dp(this, 110) && Math.abs(dy) < Math.abs(dx) * 0.4f && dt < 600) {
                String[] order = {"home", "books", "videos", "words"};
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
            if (app.pc() == null) { Ui.toast(this, "Link the PC first (Settings): it reads the picture"); return; }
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
        if (open.equals("camera")) { snapText(); return; }
        if (open.equals("go")) {
            String last = Shortcuts.last();
            if (last.isEmpty()) Ui.toast(this, "Nothing begun yet"); else fromWidget(last);
            return;
        }
        String what = open.substring(open.indexOf(':') + 1);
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
            pages.add(Kit.heroWide(this, Thumbs.tile(this, f, vtitle(f), 0f), "Continue watching", vtitle(f), sub, dur > 30 ? at / dur : 0f, v -> openVideo(f)));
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
        app.bg(() -> {
            try {
                Book bk = null;
                for (int tries = 0; tries < 45 && bk == null; tries++) {
                    try { bk = Book.fromJson(pc.get("/api/pocket/book?key=" + key + "&verse=1", 60000)); }
                    catch (IOException e) { if (tries == 44) throw e; try { Thread.sleep(2000); } catch (InterruptedException ie) { return; } }
                }
                bk.id = "pc" + key;
                if (bk.lang.isEmpty()) bk.lang = lang;
                bk.write(new File(app.dir("books"), bk.id + ".json"));
                String id = bk.id;
                app.post(() -> { Intent i = new Intent(this, Reader.class); i.putExtra("id", id); startActivity(i); });
            } catch (IOException | RuntimeException e) { app.post(() -> Ui.alert(this, "Could not get it", e instanceof IOException ? explain((IOException) e) : String.valueOf(e))); }
        });
    }

    /** To watch on the phone: a link on the list goes to the same download as a shared link. */
    void downloadLink(String url) { askDownload(url); }

    /** Something changed in a sheet (a word's state): the page is drawn again. */
    void changed() { show(); }

    /** A web address shared to the app: the PC downloads the video with yt-dlp, then the phone fetches it (and its subtitles, when there are some). */
    void askDownload(String url) {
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

    void downloadFromLink(String url, String lg) {
        PcLink pc = app.pc();
        Ui.toast(this, "Asking the PC…");
        app.bg(() -> {
            try {
                Map<String, Object> body = new java.util.LinkedHashMap<>();
                body.put("lang", lg); body.put("url", url);
                Map<String, Object> r = pc.post("/api/pocket/download", body, 30000);
                for (int i = 0; i < 720 && Json.str(r.get("state"), "").equals("working"); i++) {      // up to an hour
                    app.post(() -> status.setText("the PC is downloading the video…"));
                    try { Thread.sleep(5000); } catch (InterruptedException ie) { return; }
                    r = pc.get("/api/pocket/download?lang=" + PcLink.enc(lg) + "&url=" + PcLink.enc(url), 30000);
                }
                String st = Json.str(r.get("state"), "");
                if (st.equals("error")) { String why = Json.str(r.get("error"), "?"); app.post(() -> { status.setText(""); Ui.alert(this, "The PC could not download it", why); }); return; }
                if (!st.equals("ready")) { app.post(() -> { status.setText(""); Ui.alert(this, "Still working", "The PC has not finished. Share the link again later: it continues, and the phone then fetches it."); }); return; }
                int n = 0;
                for (Object o : Json.arr(r.get("files"))) {
                    Map<String, Object> x = Json.obj(o);
                    String name = Json.str(x.get("name"), "video.mp4").replaceAll("[\\\\/:*?\"<>|]+", "_");
                    File dest = new File(app.videoDir(), name);
                    for (int k = 2; dest.exists(); k++) dest = new File(app.videoDir(), name.replaceAll("(\\.[^.]+)$", " " + k + "$1"));
                    final File fd = dest;
                    app.post(() -> status.setText("fetching " + fd.getName() + "…"));
                    pc.download("/api/pocket/file?id=" + PcLink.enc(Json.str(x.get("id"), "")), dest, null);
                    setVideoLang(dest, lg);
                    String stem = dest.getName().replaceAll("\\.[^.]+$", "");
                    for (Object so : Json.arr(x.get("subs"))) {
                        Map<String, Object> sx = Json.obj(so);
                        String ext = Json.str(sx.get("name"), ".srt").replaceAll("^.*(\\.[A-Za-z0-9]+)$", "$1");
                        File sd = new File(app.videoDir(), stem + "." + lg + ext);
                        for (int k = 2; sd.exists(); k++) sd = new File(app.videoDir(), stem + "." + lg + k + ext);
                        pc.download("/api/pocket/file?id=" + PcLink.enc(Json.str(sx.get("id"), "")), sd, null);
                    }
                    n++;
                }
                int got = n;
                app.post(() -> { status.setText(""); Ui.toast(this, got + " video" + (got == 1 ? "" : "s") + " added to Videos"); show(); });
            } catch (IOException ex) { app.post(() -> { status.setText(""); Ui.alert(this, "Could not get the video", explain(ex)); }); }
        });
    }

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

    @Override protected void onSaveInstanceState(Bundle o) { super.onSaveInstanceState(o); o.putString("tab", tab); o.putString("before", before); }

    private void openSettings() {
        if ("settings".equals(tab)) { tab = before; show(); return; }     // the gear again closes it
        toSettings();
    }

    void toReaders() { tab = "books"; openMore = "readers"; show(); }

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

    private void toSettings() {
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
        Reminder.touch(this);
        Reminder.schedule(this);
        Stopwatch.tidy();
        if (!updateAsked) {
            updateAsked = true;
            if (System.currentTimeMillis() - app.prefs().getLong("update_checked", 0) > 20L * 3600 * 1000) checkUpdate(false);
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
        String s = app.pc() == null ? "Link PC" : syncing && here ? "Syncing…" : here ? "PC on" : is == PcBar.GONE ? "PC off" : is == PcBar.REFUSED ? "Link again" : "PC…";
        android.text.SpannableString t = new android.text.SpannableString(dot + s);
        if (here && !dot.isEmpty()) t.setSpan(new android.text.style.ForegroundColorSpan(Ui.good()), 0, 1, 0);
        syncBtn.setText(t);
        syncBtn.setTextColor(here || app.pc() == null ? Ui.TEXT : Ui.DIM);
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
        if (!syncErr.isEmpty() && !syncing && app.prefs().getBoolean("auto_sync", true)) sync(false);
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
        } else f.addView(Kit.assist(this, "Look again", "Ask the PC again now", true, v -> { Ui.dismiss(d[0]); PcBar.reach = PcBar.ASKING; paintSync(); pcBar.again(); }));
        f.addView(Kit.assist(this, "Link settings", "The settings of the link to the PC", false, v -> { Ui.dismiss(d[0]); openSettings(); settingsSec = "THE PC"; show(); }));
        l.addView(f);
        d[0] = Ui.sheet(this, pcSays(), Ui.scroll(this, l), false);
    }

    /** While the app is open it syncs every 15 minutes by itself (and when it is opened after 5 minutes away). */
    private final Runnable autoSync = new Runnable() {
        @Override public void run() {
            if (app.prefs().getBoolean("auto_sync", true) && app.pc() != null && !syncing) sync(false);
            if (body != null) body.postDelayed(this, 15L * 60 * 1000);
        }
    };

    private void show() {
        for (View t : tabs) {                   // the chosen tab: accent icon on a soft pill (as the PC side menu marks its page) and a bold name
            boolean on = t.getTag().equals(tab);
            LinearLayout c = (LinearLayout) t;
            android.widget.ImageView ic = (android.widget.ImageView) c.getChildAt(0);
            TextView lb = (TextView) c.getChildAt(1);
            ic.setColorFilter(on ? Ui.onTonal() : Ui.DIM);
            ic.setBackground(on ? Ui.round(Ui.tonal(), Ui.dp(this, 16)) : null);
            lb.setTextColor(on ? Ui.TEXT : Ui.DIM);
            lb.setTypeface(on ? Ui.bold() : Ui.medium());
        }
        boolean set = "settings".equals(tab);
        gear.setColorFilter(set ? Ui.onTonal() : Ui.DIM);
        gear.setBackground(set ? Ui.round(Ui.tonal(), Ui.dp(this, 20)) : Ui.press(0x00000000, 0, Ui.dp(this, 20)));
        langBtn.setText(Kit.langName(app.lang()));
        String[] pt = {"home", "Home", "videos", "Watch", "books", "Read", "words", "Words", "settings", "Settings"};
        paintSync();
        for (int i = 0; i < pt.length; i += 2) if (pt[i].equals(tab)) pageTitle.setText(pt[i + 1]);
        if ("home".equals(tab) && "history".equals(openMore)) pageTitle.setText("History");
        if (inReaders()) pageTitle.setText("Readers");
        status.setText(pageLine());
        String page = tab + "|" + watchTab + "|" + openPc + "|" + openPod + "|" + openShow + "|" + openBookId + "|" + openList + "|" + openMore;
        android.widget.ScrollView was = firstScroll(body);
        int keepY = was != null && page.equals(shownPage) ? was.getScrollY() : -1;   // the same page drawn again (a sync, a change): stay where you were
        shownPage = page;
        body.removeAllViews();
        queueSrc = null;
        View v;
        switch (tab) {
            case "videos": v = videos(); break;
            case "words": v = words(); break;
            case "settings": v = settings(); break;
            case "books": v = books(); break;
            case "home": v = home(); break;
            default: v = home();
        }
        body.addView(v);
        if (keepY > 0) {
            android.widget.ScrollView now = firstScroll(body);
            if (now != null) {
                now.scrollTo(0, keepY);                                  // before the first frame, so it does not flash at the top
                now.post(() -> now.scrollTo(0, keepY));                  // and again once its content is measured
            }
        }
    }

    private String shownPage = "";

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
        List<String> langs = new ArrayList<>(Arrays.asList("it", "de", "en", "fr", "es", "hr", "pt", "nl", "ru", "la", "grc"));
        for (Dict d : app.dicts.list()) if (!d.lang.isEmpty() && !langs.contains(d.lang)) langs.add(0, d.lang);
        if (!langs.contains("ja")) langs.add("ja");
        return langs.toArray(new String[0]);
    }

    private void pickLang() {
        String[] items = langList();
        Ui.choose(this, "Language", items, Math.max(0, Arrays.asList(items).indexOf(app.lang())), i -> { app.setLang(items[i]); langLook(); });
    }

    /** The ‹ › beside the language name: the next / previous language of the list, on any page. */
    private void stepLang(int dir) {
        String[] items = langList();
        int at = Arrays.asList(items).indexOf(app.lang());
        app.setLang(items[((at < 0 ? 0 : at) + dir + items.length) % items.length]);
        langLook();
    }

    /** A language with a look of its own on the PC (its theme / accent): the screens take it when you switch to it. */
    private void langLook() {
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
        if (syncing) { if (loud) Ui.toast(this, "Already syncing…"); return; }
        syncing = true;
        status.setText("syncing with the PC…");
        paintSync();
        String lang = app.lang();
        app.bg(() -> {
            try {
                String msg = pc.sync(app.store(lang), positions());
                app.prefs().edit().putLong("synced_at", System.currentTimeMillis()).apply();
                syncErr = "";
                PcDicts.forms(app, pc, lang);
                app.post(() -> { if (loud) Ui.toast(this, "Synced: " + msg); show(); });
            } catch (IOException e) {
                syncErr = String.valueOf(e.getMessage());
                app.post(() -> { show(); if (loud) Ui.alert(this, "Could not sync", explain(e)); });
            } finally {
                syncing = false;
                app.post(this::paintSync);
            }
        });
    }

    /** Where you stopped in videos and books, to and from the PC (the later change wins). */
    private PcLink.Positions positions() {
        return new PcLink.Positions() {
            @Override public void collect(Map<String, Object> out) {
                android.content.SharedPreferences sp = app.prefs();
                Map<String, Object> vp = new java.util.LinkedHashMap<>(), bp = new java.util.LinkedHashMap<>();
                File[] vs = app.videoDir().listFiles((d, n) -> Player.isVideo(n));
                if (vs != null) for (File f : vs) {
                    long t = sp.getLong("vpost_" + f.getName(), 0);
                    if (t > 0) vp.put(Player.videoName(f).toLowerCase(Locale.ROOT), new ArrayList<Object>(Arrays.asList((double) sp.getFloat("vpos_" + f.getName(), 0), (double) t)));
                }
                File[] bs = app.dir("books").listFiles((d, n) -> n.startsWith("pc") && n.endsWith(".json"));
                if (bs != null) for (File f : bs) {
                    String id = f.getName().replaceAll("\\.json$", "");
                    long t = sp.getLong("rt_" + id, 0);
                    if (t > 0) bp.put(id.substring(2), new ArrayList<Object>(Arrays.asList((double) sp.getFloat("rf_" + id, 0), (double) t)));
                }
                Map<String, Object> ex = new java.util.LinkedHashMap<>(), mk = new java.util.LinkedHashMap<>(), bt = new java.util.LinkedHashMap<>();
                List<Object> done = new ArrayList<>();
                if (vs != null) for (File f : vs) {
                    String nm = Player.videoName(f).toLowerCase(Locale.ROOT);
                    if (sp.getBoolean("vdone_" + f.getName(), false)) done.add(nm);
                    List<Object> rows = new ArrayList<>();
                    for (Marks.Line ln : Marks.list(f.getName())) rows.add(new ArrayList<Object>(Arrays.asList(ln.start, ln.kind, ln.text)));
                    if (!rows.isEmpty()) mk.put(nm, rows);
                }
                if (bs != null) for (File f : bs) {
                    String id = f.getName().replaceAll("\\.json$", ""), own = sp.getString("btitle_" + id, "");
                    if (!own.isEmpty()) bt.put(id.substring(2), own);
                }
                Map<String, Object> shv = new java.util.LinkedHashMap<>();
                if (bs != null) for (File f : bs) {
                    String id = f.getName().replaceAll("\\.json$", "");
                    long st = sp.getLong("bshelft_" + id, 0);
                    if (st > 0) shv.put(id.substring(2), new ArrayList<Object>(Arrays.asList(shelfName(sp.getInt("bshelf_" + id, 0)), (double) st)));
                }
                ex.put("shelves", shv);
                ex.put("phone_only", phoneOnly());
                ex.put("meta", Details.toPush());
                ex.put("video_done", done);
                ex.put("marks", mk);
                ex.put("book_titles", bt);
                Extras.push(ex);                                       // what later features send (levels, switches, tray cards …)
                out.put("extra", ex);
                out.put("stopwatch", Stopwatch.forSync(14));
                out.put("video_pos", vp);
                out.put("book_pos", bp);
            }

            @Override public void apply(Map<String, Object> pulled) {
                if (Ui.setPcLook(MainActivity.this, Json.obj(pulled.get("look")))) runOnUiThread(() -> recreate());
                Icons.followPc(MainActivity.this, Json.str(Json.obj(pulled.get("look")).get("icon"), ""));      // the PC's theme changed: the screens are built again
                android.content.SharedPreferences sp = app.prefs();
                android.content.SharedPreferences.Editor ed = sp.edit();
                File[] vs = app.videoDir().listFiles((d, n) -> Player.isVideo(n));
                for (Map.Entry<String, Object> e : Json.obj(pulled.get("video_pos")).entrySet()) {
                    List<Object> v = Json.arr(e.getValue());
                    if (v.size() < 2 || vs == null) continue;
                    long t = (long) Json.num(v.get(1), 0);
                    for (File f : vs) if (Player.videoName(f).equalsIgnoreCase(e.getKey()) && t > sp.getLong("vpost_" + f.getName(), 0))
                        ed.putFloat("vpos_" + f.getName(), (float) Json.num(v.get(0), 0)).putLong("vpost_" + f.getName(), t);
                }
                for (Map.Entry<String, Object> e : Json.obj(pulled.get("book_pos")).entrySet()) {
                    List<Object> v = Json.arr(e.getValue());
                    String id = "pc" + e.getKey();
                    File bf = new File(app.dir("books"), id + ".json");
                    long t = v.size() < 2 ? 0 : (long) Json.num(v.get(1), 0);
                    if (t <= sp.getLong("rt_" + id, 0) || !bf.isFile()) continue;
                    try {
                        Book bk = Book.read(bf);
                        int target = (int) Math.round(Math.max(0, Math.min(1, Json.num(v.get(0), 0))) * bk.paraCount()), c = 0;
                        while (c < bk.chapters.size() - 1 && target >= bk.chapters.get(c).paras.size()) { target -= bk.chapters.get(c).paras.size(); c++; }
                        ed.putInt("rc_" + id, c).putInt("rp_" + id, Math.max(0, Math.min(target, Math.max(0, bk.chapters.get(c).paras.size() - 1))))
                                .putFloat("rf_" + id, (float) Json.num(v.get(0), 0)).putLong("rt_" + id, t);
                    } catch (IOException | RuntimeException ignored) { }
                }
                Map<String, Object> ex = Json.obj(pulled.get("extra"));
                Extras.pulled(ex);
                if (!Json.obj(ex.get("card_profile")).isEmpty()) app.prefs().edit().putString("card_profile_" + app.lang(), Json.write(Json.obj(ex.get("card_profile")))).apply();   // the PC's note type and field map
                Details.take(Json.arr(ex.get("meta")), System.currentTimeMillis());
                Details.pushed();
                Map<String, Object> hm = Json.obj(ex.get("home"));
                if (!hm.isEmpty()) {
                    Map<String, Object> gl = Json.obj(hm.get("goal"));
                    StringBuilder tw = new StringBuilder();
                    for (Object o : Json.arr(hm.get("trouble"))) { List<Object> r = Json.arr(o); if (r.size() >= 3) tw.append(r.get(0)).append('\t').append((int) Json.num(r.get(1), 0)).append('\n'); }
                    ed.putInt("pc_goal_cards", (int) Json.num(gl.get("cards"), 10)).putInt("pc_goal_min", (int) Json.num(gl.get("minutes"), 30))
                      .putInt("pc_cards_today", (int) Json.num(hm.get("cards_today"), 0)).putInt("pc_min_today", (int) Json.num(hm.get("minutes_today"), 0))
                      .putInt("pc_streak", (int) Json.num(hm.get("streak"), 0)).putString("pc_trouble", tw.toString())
                      .putString("pc_home_day", Stopwatch.day(System.currentTimeMillis()));
                }
                for (Map.Entry<String, Object> e : Json.obj(ex.get("shelves")).entrySet()) {
                    List<Object> v = Json.arr(e.getValue());
                    String id = "pc" + e.getKey();
                    long t = v.size() < 2 ? 0 : (long) Json.num(v.get(1), 0);
                    if (t > sp.getLong("bshelft_" + id, 0) && new File(app.dir("books"), id + ".json").isFile())
                        ed.putInt("bshelf_" + id, shelfNo(String.valueOf(v.get(0)))).putLong("bshelft_" + id, t);
                }
                takePcPlaylists(Json.arr(ex.get("playlists")));
                File[] mine = app.videoDir().listFiles((d, n) -> Player.isVideo(n));
                if (mine != null) {
                    java.util.Set<String> pcDone = new java.util.HashSet<>();
                    for (Object o : Json.arr(ex.get("video_done"))) pcDone.add(String.valueOf(o).toLowerCase(Locale.ROOT));
                    Map<String, Object> pcLang = Json.obj(ex.get("video_lang")), pcMarks = Json.obj(ex.get("marks"));
                    for (File f : mine) {
                        String nm = Player.videoName(f).toLowerCase(Locale.ROOT);
                        if (pcDone.contains(nm) && !sp.getBoolean("vdone_" + f.getName(), false)) ed.putBoolean("vdone_" + f.getName(), true).putLong("vpost_" + f.getName(), Math.max(1, sp.getLong("vpost_" + f.getName(), 1)));
                        String lg = Json.str(pcLang.get(nm), "");
                        if (!lg.isEmpty() && sp.getString("vlang_" + f.getName(), "").isEmpty()) ed.putString("vlang_" + f.getName(), lg);
                        for (Object r : Json.arr(pcMarks.get(nm))) {
                            List<Object> row = Json.arr(r);
                            if (row.size() < 3) continue;
                            double st = Json.num(row.get(0), 0);
                            if (Marks.hasLine(f.getName(), st)) continue;
                            Marks.put(f.getName(), st, "m".equals(String.valueOf(row.get(1))), String.valueOf(row.get(2)));
                        }
                    }
                }
                for (Map.Entry<String, Object> e : Json.obj(ex.get("book_titles")).entrySet()) {
                    String id = "pc" + e.getKey();
                    if (sp.getString("btitle_" + id, "").isEmpty() && new File(app.dir("books"), id + ".json").isFile()) ed.putString("btitle_" + id, String.valueOf(e.getValue()));
                }
                ed.apply();
            }
        };
    }

    static String explain(IOException e) {
        String m = String.valueOf(e.getMessage());
        if (e instanceof java.net.ConnectException || e instanceof java.net.SocketTimeoutException || e instanceof java.net.UnknownHostException || m.contains("timed out") || m.contains("Failed to connect"))
            return "The PC did not answer. Is it on, with Glossa running and Phone access switched on, and is the phone on the same Wi-Fi (or Tailscale)?\n\n" + m;
        return m;
    }

    // ================================================================ home
    /** Like Home on the PC: what you were in the middle of, a few numbers, and the shelves of books and videos. */
    private View home() {
        LinearLayout l = Ui.col(this);
        int pad = Ui.dp(this, 16);
        if ("history".equals(openMore)) {
            l.setPadding(pad, 0, pad, pad);
            l.addView(backRow("Home", () -> { openMore = null; show(); }));
            return PcMore.history(this, l);
        }
        l.setPadding(pad, Ui.dp(this, 8), pad, pad);
        android.content.SharedPreferences sp = app.prefs();

        // 1. Continue: the video or book touched last as a big card, the next one as a row
        List<Object[]> recent = new ArrayList<>();          // {time, kind ("v" / "b"), File or BookInfo}
        File[] vfs = myVideos();
        if (vfs != null) for (File f : vfs) {
            long t = sp.getLong("vpost_" + f.getName(), 0);
            float at = sp.getFloat("vpos_" + f.getName(), 0);
            if (t <= 0 || at < 5 || watched(f)) continue;
            recent.add(new Object[]{t, "v", f});
        }
        for (BookInfo bk : bookList(app.lang())) {
            long t = sp.getLong("rt_" + bk.id, 0);
            if (t <= 0 || shelfOf(bk.id) != 0) continue;
            recent.add(new Object[]{t * (t < 100000000000L ? 1000 : 1), "b", bk});      // (rt_ may be seconds or milliseconds)
        }
        for (PcVideos.Series s : pcSeries()) {                                       // the PC's series you are in: one entry each, unless it is here already
            PcVideos.Item i = s.next();
            if (i.done || i.pos <= 5 || i.touched == 0) continue;
            if (i.here != null) recent.removeIf(x -> "v".equals(x[1]) && ((File) x[2]).getName().equals(i.here.getName()));
            recent.add(new Object[]{i.touched, "p", s});
        }
        for (PcPods.Show s : pods()) for (PcPods.Ep e : s.eps) if (e.started() && e.touched > 0) recent.add(new Object[]{e.touched, "a", e});
        recent.sort((x, y) -> Long.compare((Long) y[0], (Long) x[0]));
        if (recent.isEmpty()) {
            Kit.add(l, Kit.actionCard(this, "Nothing open yet", "Open a video or a book: it waits here, at the place you stopped.", null, null));
        }
        bannered.clear();
        for (int i = 0; i < Math.min(2, recent.size()); i++) {          // one next step, and the one after it
            Object[] r = recent.get(i);
            if ("a".equals(r[1])) {
                PcPods.Ep e = (PcPods.Ep) r[2];
                if (i == 0) Kit.add(l, podHero(e, "Continue listening"));
                else Kit.add(l, podRow(e, true), 8);
                continue;
            }
            if ("p".equals(r[1])) {
                PcVideos.Series s = (PcVideos.Series) r[2];
                PcVideos.Item it = s.next();
                float dur = it.here == null ? 0 : sp.getFloat("vdur_" + it.here.getName(), 0);
                String sub = it.label() + " · " + (dur > 30 ? Ui.time(Math.max(0, dur - it.pos)) + " left" : "at " + Ui.time(it.pos)) + (it.copy ? "" : " · from the PC");
                float part = dur > 30 ? (float) (it.pos / dur) : 0f;
                if (i == 0) Kit.add(l, Kit.heroWide(this, pcPicture(0, s.name, 0f, "poster:" + it.id, "cover:" + it.sid), "Continue watching", s.name, sub, part, v -> playPc(s, it)));
                else Kit.add(l, Kit.pictureRow(this, Kit.sized(pcPicture(0, s.name, part, "poster:" + it.id, "cover:" + it.sid), 96, 54), s.name, sub, null, v -> playPc(s, it), null), 8);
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
                if (i == 0) Kit.add(l, Kit.heroSide(this, bookCover(bk.id, bk.title, 72, 104), "Continue reading", bk.title, sub, Ui.ago((Long) r[0]), frac, v -> openBook(bk)));
                else Kit.add(l, Kit.pictureRow(this, bookCover(bk.id, bk.title, 40, 56), bk.title, sub, null, v -> openBook(bk), null), 8);
            }
        }
        if (recent.size() > 1) l.addView(new View(this), new LinearLayout.LayoutParams(1, Ui.dp(this, Kit.GAP - 8)));

        // 1b. Today (13 Dec 2026): short things to do now - the Mining queue to swipe and AnkiDroid's reviews (both filled in when they answer)
        todayFeed(l);

        // 2. the rings and the week, "Continue from the PC"
        Extras.addHomeCards(this, l, 0, 300);

        // 3. things that ask for you: the card tray, linking the PC
        int tray = Tray.count();
        if (tray > 0) Kit.add(l, Kit.actionCard(this, tray + (tray == 1 ? " card in the tray" : " cards in the tray"),
                app.pc() == null ? "Made when you send them" : "Look them over, then make them all at once", "Review", v -> Tray.show(this, this::show)));
        if (app.pc() == null)
            Kit.add(l, Kit.actionCard(this, "Link the PC", "Exchange words, cards and where you stopped with Glossa on the PC.", "Link", v -> toSettings()));
        {   // quick actions as one row of Material 3 assist chips (they were three big cards)
            Flow quick = new Flow(this, 8);
            quick.addView(Kit.assist(this, "Look up a sentence", "Type or paste a sentence and tap a word", false, v -> Lookup.open(this, null)));
            if (app.pc() != null) quick.addView(Kit.assist(this, "Read a picture", "A sign, menu, page or screenshot: the PC reads the text, you tap the words", false, v -> scanPicture()));
            if (app.pc() != null) quick.addView(Kit.assist(this, "Quiz me", "A short quiz on words you mined lately, written by the AI on the PC", false, v -> Ai.quiz(this, app.lang(), null)));
            if (app.pc() != null) quick.addView(Kit.assist(this, "History", "What you watched, heard and read, here and on the PC", false, v -> { openMore = "history"; show(); }));
            Kit.add(l, quick);
        }

        // 4. lines to review, words that keep coming up (the shelves are on Read and Watch, the numbers on Words)
        Extras.addHomeCards(this, l, 300, 1000);
        return Ui.scroll(this, l);
    }

    // the blocks of Home that are registered in Extras (they can be moved or added to there)
    void homeToday(LinearLayout l) { todayBox(l); }

    private static volatile long feedAt;
    private static volatile String feedLang = "";
    private static volatile int[] feedQ, feedDue;

    /** The Mining queue (from the PC) and the cards due in AnkiDroid as two cards; each is added when it answers, nothing when there is nothing. */
    private void todayFeed(LinearLayout l) {
        LinearLayout slot = Ui.col(this);
        l.addView(slot);
        PcLink pc = app.pc();
        String lang = app.lang();
        app.bg(() -> {
            long now = System.currentTimeMillis();
            boolean fresh = now - feedAt < 60000 && lang.equals(feedLang);      // Home is drawn often: the PC is asked at most once a minute
            int[] q = fresh ? feedQ : pc == null ? null : SwipeQueue.counts(pc, lang);
            int[] due = fresh ? feedDue : AnkiDroid.dueToday(this);
            if (!fresh) { feedAt = now; feedLang = lang; feedQ = q; feedDue = due; }
            app.post(() -> {
                if (!slot.isAttachedToWindow() && slot.getParent() == null) return;
                if (q != null && q[0] > 0)
                    Kit.add(slot, Kit.actionCard(this, q[0] + (q[0] == 1 ? " sentence" : " sentences") + " in the Mining queue",
                            "Swipe right to keep, left to drop: about " + Math.max(1, q[0] / 12) + " min" + (q[1] > 0 ? " · " + q[1] + " kept, waiting for cards" : ""),
                            "Swipe", v -> SwipeQueue.open(this, () -> { feedAt = 0; show(); })));
                else if (q != null && q[1] > 0)
                    Kit.add(slot, Kit.actionCard(this, q[1] + " kept sentences wait for cards", "Make them on the PC with their sound and picture.", "Open", v -> SwipeQueue.open(this, this::show)));
                if (due != null && due[0] + due[1] > 0)
                    Kit.add(slot, Kit.actionCard(this, due[0] + " reviews" + (due[1] > 0 ? " and " + due[1] + " new cards" : "") + " in AnkiDroid",
                            "About " + Math.max(1, (due[0] * 8 + due[1] * 20) / 60) + " min", "Review", v -> AnkiDroid.openAnkiDroid(this)));
            });
        });
    }
    void homeWeek(LinearLayout l) { weekBox(l); }
    void homeReview(LinearLayout l) { reviewBox(l); }
    void homeTrouble(LinearLayout l) { troubleBox(l); }

    /** A ring that fills towards a goal, with the number inside (the PC's Home rings). */
    private View ring(int val, int goal, String label) {
        LinearLayout box = Ui.col(this);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        final float f = goal > 0 ? Math.min(1f, val / (float) goal) : 0f;
        final boolean done = goal > 0 && val >= goal;
        View v = new View(this) {
            final android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
            @Override protected void onDraw(android.graphics.Canvas c) {
                float w = Ui.dp(MainActivity.this, 7), s = Math.min(getWidth(), getHeight()) - w;
                android.graphics.RectF r = new android.graphics.RectF(w / 2, w / 2, w / 2 + s, w / 2 + s);
                p.setStyle(android.graphics.Paint.Style.STROKE); p.setStrokeWidth(w); p.setStrokeCap(android.graphics.Paint.Cap.ROUND);
                p.setColor(Ui.mix(Ui.CARD, Ui.TEXT, 0.14f)); c.drawArc(r, 0, 360, false, p);
                if (f > 0) { p.setColor(done ? 0xFF3FB950 : Ui.ACCENT); c.drawArc(r, -90, 360 * f, false, p); }
                p.setStyle(android.graphics.Paint.Style.FILL); p.setStrokeWidth(0); p.setColor(Ui.TEXT); p.setTextAlign(android.graphics.Paint.Align.CENTER);
                p.setTextSize(Ui.dp(MainActivity.this, 20)); p.setTypeface(Ui.bold());
                c.drawText(String.valueOf(val), getWidth() / 2f, getHeight() / 2f + Ui.dp(MainActivity.this, 2), p);
                p.setTextSize(Ui.dp(MainActivity.this, 11)); p.setColor(Ui.DIM); p.setTypeface(Ui.regular());
                c.drawText(goal > 0 ? "of " + goal : "", getWidth() / 2f, getHeight() / 2f + Ui.dp(MainActivity.this, 17), p);
            }
        };
        box.addView(v, new LinearLayout.LayoutParams(Ui.dp(this, 88), Ui.dp(this, 88)));
        TextView t = Ui.text(this, label, 12, Ui.DIM);
        t.setPadding(0, Ui.dp(this, 4), 0, 0);
        box.addView(t);
        return box;
    }

    /** Today towards the goals set on the PC: cards made (here and there) and minutes watched / read, and the streak. */
    private void todayBox(LinearLayout l) {
        android.content.SharedPreferences sp = app.prefs();
        String today = Stopwatch.day(System.currentTimeMillis());
        boolean fresh = today.equals(sp.getString("pc_home_day", ""));
        int goalC = sp.getInt("pc_goal_cards", 0), goalM = sp.getInt("pc_goal_min", 0);
        if (goalC == 0 && goalM == 0 && !fresh) return;               // never synced with a PC: nothing to measure against
        int cards = sp.getInt("cards_" + today, 0) + (fresh ? sp.getInt("pc_cards_today", 0) : 0);     // made here in AnkiDroid, and made on the PC
        for (Map<String, Object> c : app.store(app.lang()).pending()) if (today.equals(Stopwatch.day((long) Json.num(c.get("made"), 0)))) cards++;      // on their way to the PC
        int mins = Math.round((Stopwatch.seconds(today, "watch") + Stopwatch.seconds(today, "read")) / 60f) + (fresh ? sp.getInt("pc_min_today", 0) : 0);
        l.addView(Ui.title(this, "Today"));
        LinearLayout card = Ui.card(this);
        LinearLayout row = Ui.row(this);
        row.setGravity(Gravity.CENTER);
        row.addView(Ui.weight(ring(cards, goalC, "cards made"), 1));
        row.addView(Ui.weight(ring(mins, goalM, "minutes"), 1));
        card.addView(row);
        int streak = sp.getInt("pc_streak", 0);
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
        String raw = app.prefs().getString("pc_trouble", "");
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
        String[] names = new String[7];
        int max = 1, tw = 0, tr = 0;
        java.util.Calendar c = java.util.Calendar.getInstance();
        for (int i = 6; i >= 0; i--) {
            String d = Stopwatch.day(c.getTimeInMillis());
            names[i] = c.getDisplayName(java.util.Calendar.DAY_OF_WEEK, java.util.Calendar.SHORT, Locale.getDefault());
            w[i] = Math.round(Stopwatch.seconds(d, "watch") / 60f); r[i] = Math.round(Stopwatch.seconds(d, "read") / 60f);
            max = Math.max(max, w[i] + r[i]); tw += w[i]; tr += r[i];
            c.add(java.util.Calendar.DAY_OF_MONTH, -1);
        }
        if (tw + tr == 0) return;
        l.addView(Ui.title(this, "This week"));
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
        head.addView(Ui.weight(Ui.title(this, "Review"), 1));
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
            t.setSingleLine(true); t.setEllipsize(android.text.TextUtils.TruncateAt.END);
            r.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            TextView ct = Ui.text(this, (c[0] > 0 ? c[0] + " ★" : "") + (c[0] > 0 && c[1] > 0 ? " · " : "") + (c[1] > 0 ? c[1] + " hard" : ""), 13, Ui.DIM);
            ct.setPadding(Ui.dp(this, 10), 0, 0, 0);
            r.addView(ct);
            r.setOnClickListener(v -> reviewLines(f));
            g.addView(r);
        }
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
    }

    /** A book cover: a coloured block with a darker spine and the title on it (the PC shows the cover picture where the book has one). */
    private final java.util.Set<String> coverTried = new java.util.HashSet<>();

    private File coverFile(String id) { return new File(app.dir("books"), id + ".jpg"); }

    /** A book's own cover picture (from the EPUB, or the PC's Reader); fetched in the background for PC books that have none yet. */
    View bookCover(String id, String title, int wDp, int hDp) {
        File cf = coverFile(id);
        if (cf.length() > 200) {
            android.graphics.BitmapFactory.Options o = new android.graphics.BitmapFactory.Options();
            o.inSampleSize = 2;
            android.graphics.Bitmap bm = android.graphics.BitmapFactory.decodeFile(cf.getPath(), o);
            if (bm != null) {
                android.widget.ImageView iv = new android.widget.ImageView(this);
                iv.setImageBitmap(bm);
                iv.setScaleType(android.widget.ImageView.ScaleType.CENTER_CROP);
                iv.setBackground(Ui.round(Ui.CARD2, Ui.dp(this, 6)));
                iv.setClipToOutline(true);
                iv.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(this, wDp), Ui.dp(this, hDp)));
                return iv;
            }
        }
        if (id.startsWith("pc") && app.pc() != null && coverTried.add(id)) {
            PcLink pc = app.pc();
            app.bg(() -> {
                try { pc.download("/api/reader/cover.jpg?key=" + id.substring(2), cf, null); if (cf.length() > 200) app.post(() -> { if (isFinishing()) return; show(); }); else cf.delete(); }
                catch (IOException | RuntimeException e) { cf.delete(); }
            });
        }
        return typeCover(title, wDp, hDp);
    }

    private View typeCover(String title, int wDp, int hDp) {
        android.widget.FrameLayout f = new android.widget.FrameLayout(this);
        int h = Math.abs(title.hashCode());
        int base = Ui.mix(Ui.ACCENT, (h & 1) == 0 ? Ui.BG : Ui.TEXT, 0.15f + (h % 5) * 0.08f);
        f.setBackground(Ui.round(base, Ui.dp(this, 6)));
        f.setClipToOutline(true);
        View spine = new View(this);
        spine.setBackgroundColor(Ui.mix(base, 0xFF000000, 0.28f));
        f.addView(spine, new android.widget.FrameLayout.LayoutParams(Ui.dp(this, 6), -1, Gravity.START));
        TextView t = Ui.text(this, title, wDp >= 100 ? 14 : 11, Ui.ON_ACC);
        t.setTypeface(android.graphics.Typeface.create("serif", android.graphics.Typeface.BOLD));
        t.setGravity(Gravity.CENTER);
        t.setMaxLines(wDp >= 100 ? 5 : 4);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        t.setPadding(Ui.dp(this, 12), Ui.dp(this, 8), Ui.dp(this, 6), Ui.dp(this, 8));
        f.addView(t, new android.widget.FrameLayout.LayoutParams(-1, -1));
        f.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(this, wDp), Ui.dp(this, hDp)));
        return f;
    }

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
        View t = Thumbs.tile(this, f, vtitle(f), watched(f) ? 1f : dur > 30 ? at / dur : 0f);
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
        if (openBookId != null) for (BookInfo bk : bookList(app.lang())) if (bk.id.equals(openBookId)) return bookPage(bk);
        openBookId = null;
        LinearLayout l = Ui.col(this);
        l.setPadding(Ui.dp(this, 16), 0, Ui.dp(this, 16), Ui.dp(this, 16));
        if (inReaders()) {
            l.addView(backRow("Read", () -> { openMore = null; show(); }));
            return PcMore.readers(this, l);
        }
        Flow acts = new Flow(this, 8);
        acts.addView(Kit.assist(this, "+ Add a book", "Add a book", true, v -> pick(REQ_BOOK, new String[]{"application/epub+zip", "text/plain"}, false)));
        acts.addView(Kit.assist(this, "From the PC", "From the PC", false, v -> pcBooks()));
        acts.addView(Kit.assist(this, "Folder", "Add a folder of books", false, v -> foldersMenu("book")));
        acts.addView(Kit.assist(this, "Photo of a page", "Photo of a page, the PC reads it", false, v -> {
            if (app.pc() == null) { Ui.toast(this, "Link the PC first (Settings)"); return; }
            Intent i = new Intent(Intent.ACTION_GET_CONTENT);
            i.setType("image/*");
            i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
            startActivityForResult(Intent.createChooser(i, "Photos of the pages"), REQ_PHOTO);
        }));
        // Read home (21 Dec 2026): continue first, then the other books you are reading as a cover row; adding books goes to the bottom
        String lang = app.lang();
        List<BookInfo> books = bookList(lang);
        {   // Continue: the book touched last, as on Home; a tap on the card or on its cover opens it at once
            BookInfo last = null; long lt = 0;
            for (BookInfo bk : books) {
                long t = app.prefs().getLong("rt_" + bk.id, 0);
                if (t > lt && shelfOf(bk.id) == 0) { lt = t; last = bk; }
            }
            if (last != null) {
                final BookInfo bk = last;
                float frac = app.prefs().getFloat("rf_" + bk.id, 0);
                int[] pos = Reader.position(bk.id);
                View pic = bookCover(bk.id, bk.title, 72, 104);
                pic.setOnClickListener(v -> openBook(bk));
                int spent = Stopwatch.itemSeconds("b:" + bk.id);               // about how long it still takes, at the pace of this book so far
                String left = frac > 0.03f && frac < 0.99f && spent > 300 ? " · about " + hm(Math.round(spent / frac * (1 - frac))) + " left" : "";
                Kit.add(l, Kit.heroSide(this, pic, "Continue reading", bk.title,
                        "Chapter " + (pos[0] + 1) + " of " + bk.chapters + " · " + Math.round(frac * 100) + "%",
                        Ui.ago(lt * (lt < 100000000000L ? 1000 : 1)) + left, frac, v -> openBook(bk)));
                Kit.add(l, Ui.primary(this, "Read on", v -> openBook(bk)));
            }
            List<BookInfo> also = new ArrayList<>();
            for (BookInfo bk : books) if (bk != last && shelfOf(bk.id) == 0 && app.prefs().getLong("rt_" + bk.id, 0) > 0) also.add(bk);
            java.util.Collections.sort(also, (a, b) -> Long.compare(app.prefs().getLong("rt_" + b.id, 0), app.prefs().getLong("rt_" + a.id, 0)));
            if (!also.isEmpty()) {
                TextView h = Ui.text(this, "Also reading", 16, Ui.TEXT);
                h.setTypeface(Ui.medium());
                h.setPadding(0, Ui.dp(this, 12), 0, Ui.dp(this, 8));
                l.addView(h);
                android.widget.HorizontalScrollView hs = new android.widget.HorizontalScrollView(this);
                hs.setHorizontalScrollBarEnabled(false);
                LinearLayout row = Ui.row(this);
                for (int i = 0; i < Math.min(10, also.size()); i++) {
                    BookInfo bk = also.get(i);
                    LinearLayout c = Ui.col(this);
                    View pic = bookCover(bk.id, bk.title, 84, 122);
                    pic.setOnClickListener(v -> openBook(bk));
                    c.addView(pic);
                    TextView t = Ui.text(this, Math.round(app.prefs().getFloat("rf_" + bk.id, 0) * 100) + "%", 12, Ui.DIM);
                    t.setPadding(0, Ui.dp(this, 4), 0, 0);
                    c.addView(t);
                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    lp.rightMargin = Ui.dp(this, 12);
                    row.addView(c, lp);
                }
                hs.addView(row);
                Ui.add(l, hs, 12);
            }
        }
        if (app.pc() != null) {                                                 // the other things to read
            Kit.add(l, Kit.actionCard(this, "Readers & classics", "Books for your level, and the great works, free to read", "Browse", v -> { openMore = "readers"; show(); }));
            Kit.add(l, Kit.tiles(this,
                    Kit.stat(this, "Articles", "new ones from your feeds", false, v -> PcLists.articles(this)),
                    Kit.stat(this, "Highlights", "from all your books", false, v -> PcLists.highlights(this))));
        }
        Ui.add(l, Kit.sectionHead(this, "Your books", "+ Add", v -> pick(REQ_BOOK, new String[]{"application/epub+zip", "text/plain"}, false)), 4);
        if (books.isEmpty()) l.addView(Ui.hint(this, "No " + lang.toUpperCase(Locale.ROOT) + " books yet. Add an EPUB or text file (or a whole folder of them) from the phone, or copy a book from the Reader on the PC."));
        else {
            List<String> bkeys = new ArrayList<>();
            for (BookInfo bk : books) bkeys.add(Details.bookKey(bk.id));
            List<String> used = Details.tagsUsed(bkeys);
            if (!bookTagFilter.isEmpty() && !used.contains(bookTagFilter)) bookTagFilter = "";
            if (!used.isEmpty()) l.addView(Details.filterBar(this, used, bookTagFilter, t -> { bookTagFilter = t; show(); }));
        }
        if (!books.isEmpty()) {
            int[] cnt = new int[3];
            for (BookInfo bk : books) cnt[shelfOf(bk.id)]++;
            Flow sh = new Flow(this, 8);
            String[] shNames = {"Reading", "Finished", "Put away"};
            for (int i = 0; i < 3; i++) {
                final int at = i;
                if (i > 0 && cnt[i] == 0 && bookShelf != i) continue;
                boolean on = bookShelf == i;
                TextView c = Ui.text(this, shNames[i] + " " + cnt[i], 14, on ? Ui.ON_ACC : Ui.TEXT);
                c.setPadding(Ui.dp(this, 14), Ui.dp(this, 8), Ui.dp(this, 14), Ui.dp(this, 8));
                c.setBackground(Ui.round(on ? Ui.ACCENT : Ui.mix(Ui.BG, Ui.TEXT, 0.10f), Ui.dp(this, 99)));
                c.setOnClickListener(v -> { bookShelf = at; show(); });
                sh.addView(c);
            }
            Ui.add(l, sh, 8);
            books = new ArrayList<>(books);
            boolean byKnown = app.prefs().getBoolean("books_by_known", false), counts = !lang.equals("hr");     // (Croatian: no word list to judge by)
            if (counts && books.size() > 1) Ui.add(l, Kit.chips(this, new String[]{"Last opened", "Easiest first"}, byKnown ? 1 : 0, i -> { app.prefs().edit().putBoolean("books_by_known", i == 1).apply(); show(); }), 8);
            java.util.Collections.sort(books, (a, b) -> Long.compare(Math.max(app.prefs().getLong("rt_" + b.id, 0), b.file.lastModified() / 1000), Math.max(app.prefs().getLong("rt_" + a.id, 0), a.file.lastModified() / 1000)));   // the last opened on top
            if (counts && byKnown) java.util.Collections.sort(books, (a, b) -> NextUp.pct(b.id) - NextUp.pct(a.id));
            if (counts) {
                List<BookInfo> shown = new ArrayList<>();
                for (BookInfo bk : books) if (shelfOf(bk.id) == bookShelf) shown.add(bk);
                NextUp.countShown(this, shown);
            }
        }
        for (BookInfo bk : books) {
            if (shelfOf(bk.id) != bookShelf) continue;
            if (!bookTagFilter.isEmpty() && !Details.hasTag(Details.bookKey(bk.id), bookTagFilter)) continue;
            int[] pos = Reader.position(bk.id);
            String sub = bk.chapters + " chapters" + (pos[0] > 0 || pos[1] > 0 ? " · at chapter " + (pos[0] + 1) : "");
            int know = lang.equals("hr") ? -1 : NextUp.pct(bk.id);
            if (know > 0) sub = "you know " + know + "% · " + sub;
            Map<String, Object> det = Details.get(Details.bookKey(bk.id));
            String by = com.batchmine.pocket.core.Meta.line(det);
            LinearLayout it = Ui.item(this, bk.title, by.isEmpty() ? sub : by + " · " + sub, v -> { openBookId = bk.id; show(); });
            String tl = Details.tagLine(Details.bookKey(bk.id));
            if (!tl.isEmpty()) { TextView tg = Ui.text(this, tl, 12, Ui.ACCENT); tg.setPadding(0, Ui.dp(this, 3), 0, 0); it.addView(tg); }
            float frac = app.prefs().getFloat("rf_" + bk.id, 0);
            if (frac > 0.005f) { View pr = Ui.progress(this, frac); ((LinearLayout.LayoutParams) pr.getLayoutParams()).topMargin = Ui.dp(this, 8); it.addView(pr); }
            it.setOnLongClickListener(v -> { bookMenu(bk); return true; });
            View pic = bookCover(bk.id, bk.title, 54, 76);
            pic.setOnClickListener(v -> openBook(bk));               // tap the cover: the book opens at once (the row opens its page)
            Ui.add(l, withPicture(it, pic), 8);
        }
        TextView ah = Ui.text(this, "Add or find", 16, Ui.TEXT);
        ah.setTypeface(Ui.medium());
        ah.setPadding(0, Ui.dp(this, 16), 0, Ui.dp(this, 8));
        l.addView(ah);
        Ui.add(l, acts, 8);
        return Ui.scroll(this, l);
    }

    private static String hm(int s) { int m = Math.max(0, s) / 60; return m >= 60 ? (m / 60) + " h " + (m % 60) + " min" : m + " min"; }

    // ---- shelves and ratings of books (the PC Reader's, on the phone)
    private int bookShelf;                                           // 0 reading, 1 finished, 2 put away
    private final Map<String, Object[]> rateCache = new java.util.HashMap<>();

    /** The PC says "" (reading), "done" or "retired"; the phone keeps 0, 1, 2. */
    static String shelfName(int n) { return n == 1 ? "done" : n == 2 ? "retired" : ""; }

    static int shelfNo(String s) { return "done".equals(s) ? 1 : "retired".equals(s) ? 2 : 0; }

    /** What is on the phone only, for the PC's list: series names, the books that did not come from the PC, the words waiting in the card tray. */
    private Map<String, Object> phoneOnly() {
        Map<String, Object> m = new java.util.LinkedHashMap<>();
        java.util.Set<String> series = new java.util.TreeSet<>();
        File[] vs = myVideos();
        if (vs != null) for (File f : vs) { Shows.Ep e = Player.epOf(f); if (!e.show.isEmpty()) series.add(e.show); }
        List<Object> books = new ArrayList<>(), tray = new ArrayList<>();
        for (BookInfo b : bookList(app.lang())) if (!b.id.startsWith("pc")) books.add(b.title);
        for (Cards.Request r : Tray.all()) tray.add(r.word);
        m.put("series", new ArrayList<Object>(series));
        m.put("books", books);
        m.put("tray", tray);
        return m;
    }

    /** The PC's playlists become playlists here ("pc…" ids, renewed at each sync) with the videos that are on the phone; your own are not touched. */
    private void takePcPlaylists(List<Object> pcLists) {
        File[] fs = myVideos();
        List<Lists.PL> keep = new ArrayList<>();
        for (Lists.PL p : Lists.all()) if (!p.id.startsWith("pc")) keep.add(p);
        if (fs != null) for (Object o : pcLists) {
            Map<String, Object> m = Json.obj(o);
            Lists.PL p = new Lists.PL();
            p.id = "pc" + Json.str(m.get("id"), "");
            p.name = Json.str(m.get("name"), "Playlist") + " (PC)";
            for (Object nm : Json.arr(m.get("videos"))) {
                String want = String.valueOf(nm);
                for (File f : fs) if (f.getName().equalsIgnoreCase(want) || Player.videoName(f).equalsIgnoreCase(Player.videoName(new File(want)))) { if (!p.items.contains(f.getName())) p.items.add(f.getName()); break; }
            }
            if (p.id.length() > 2 && !p.items.isEmpty()) keep.add(p);
        }
        Lists.save(keep);
    }

    int shelfOf(String id) { return app.prefs().getInt("bshelf_" + id, 0); }

    /** The two counts the person has switched on ("rate_words", "rate_sents", both on by default). */
    private String rateLine(com.batchmine.pocket.core.Rating.Row r) {
        boolean w = app.prefs().getBoolean("rate_words", true), s = app.prefs().getBoolean("rate_sents", true);
        if (!w && !s) return "Ratings are off (tap to turn them on)";
        if (r.words == 0) return "No words to rate yet";
        String a = w ? r.wordsPct() + "% of the words known" : "", b = s ? r.sentencesPct() + "% of the sentences known in full (" + r.knownSentences + " of " + r.sentences + ")" : "";
        return a + (w && s ? "\n" : "") + b;
    }

    private String rateShort(com.batchmine.pocket.core.Rating.Row r) {
        boolean w = app.prefs().getBoolean("rate_words", true), s = app.prefs().getBoolean("rate_sents", true);
        if (r.words == 0 || (!w && !s)) return "–";
        return (w ? r.wordsPct() + "%" : "") + (w && s ? " · " : "") + (s ? "S " + r.sentencesPct() + "%" : "");
    }

    /** The rows of a book (whole + chapters); worked out again when the known words or the book change. */
    List<com.batchmine.pocket.core.Rating.Row> rateRows(BookInfo bk, Book b) {
        String lang = bk.lang.isEmpty() ? app.lang() : bk.lang;
        WordStore ws = app.store(lang);
        Object stamp = ws.knownCount() + ":" + bk.stamp + ":" + app.dicts.list().size();
        Object[] hit = rateCache.get(bk.id);
        if (hit != null && stamp.equals(hit[0])) { @SuppressWarnings("unchecked") List<com.batchmine.pocket.core.Rating.Row> r = (List<com.batchmine.pocket.core.Rating.Row>) hit[1]; return r; }
        boolean plain = lang.equals("hr");                          // no dictionary list to judge by: counts as read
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
    private void ratingsDialog(BookInfo bk) {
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

    private void bookMenu(BookInfo bk) {
        int sh = shelfOf(bk.id);
        String[] items = {"Rename…", sh == 1 ? "Back to reading" : "Finished: move to Finished", sh == 2 ? "Back to reading" : "Put away (retire)", "How much can I read? (ratings)…", "Delete this book"};
        Ui.choose(this, bk.title, items, -1, w -> {
            if (w == 0) renameBook(bk);
            else if (w == 1) { app.prefs().edit().putInt("bshelf_" + bk.id, sh == 1 ? 0 : 1).putLong("bshelft_" + bk.id, System.currentTimeMillis()).apply(); show(); }
            else if (w == 2) { app.prefs().edit().putInt("bshelf_" + bk.id, sh == 2 ? 0 : 2).putLong("bshelft_" + bk.id, System.currentTimeMillis()).apply(); show(); }
            else if (w == 3) ratingsDialog(bk);
            else Ui.dialog(this).setTitle("Delete “" + bk.title + "”?").setMessage("The book is removed from the phone (the PC keeps its copy).")
                    .setPositiveButton("Delete", (d2, i) -> { bk.file.delete(); Audiobook.forget(bk.id); openBookId = null; show(); }).setNegativeButton("Keep", null).show();
        });
    }

    private void renameBook(BookInfo bk) {
        android.widget.EditText in = Ui.input(this, bk.title, "Title");
        in.setInputType(android.text.InputType.TYPE_CLASS_TEXT);
        LinearLayout box = Ui.col(this);
        box.setPadding(Ui.dp(this, 20), Ui.dp(this, 8), Ui.dp(this, 20), 0);
        box.addView(in);
        Ui.dialog(this).setTitle("Rename the book").setView(box)
                .setPositiveButton("Rename", (d, i) -> {
                    String t = in.getText().toString().trim();
                    app.prefs().edit().putString("btitle_" + bk.id, t).apply();     // "" = back to the book's own title
                    show();
                })
                .setNegativeButton("Cancel", null).show();
    }

    /** The cover of a book, large, on the whole screen (a tap closes it). */
    private void showCover(BookInfo bk) {
        File cf = coverFile(bk.id);
        android.app.Dialog d = new android.app.Dialog(this, android.R.style.Theme_Black_NoTitleBar_Fullscreen);
        android.widget.ImageView iv = new android.widget.ImageView(this);
        iv.setScaleType(android.widget.ImageView.ScaleType.FIT_CENTER);
        iv.setBackgroundColor(0xF2000000);
        android.graphics.Bitmap bm = cf.length() > 200 ? android.graphics.BitmapFactory.decodeFile(cf.getPath()) : null;
        if (bm == null) { Ui.toast(this, "This book has no cover picture"); return; }
        iv.setImageBitmap(bm);
        iv.setContentDescription("Cover of " + bk.title + ", tap to close");
        iv.setOnClickListener(v -> d.dismiss());
        d.setContentView(iv);
        d.setOnDismissListener(x -> iv.setImageDrawable(null));
        d.show();
    }

    /** The page of one book: where you are, Continue, contents, rename, delete (like the PC's Library). */
    private View bookPage(BookInfo bk) {
        LinearLayout l = Ui.col(this);
        int pad = Ui.dp(this, 12);
        l.setPadding(pad, 0, pad, pad * 2);
        l.addView(backRow("Books", () -> { openBookId = null; show(); }));
        LinearLayout hero = Ui.card(this);
        LinearLayout top = Ui.row(this);
        View big = bookCover(bk.id, bk.title, 84, 118);
        big.setOnClickListener(v -> showCover(bk));                  // tap the cover: it fills the screen
        top.addView(big);
        LinearLayout tx = Ui.col(this);
        tx.setPadding(Ui.dp(this, 14), 0, 0, 0);
        TextView tt = Ui.text(this, bk.title, 19, Ui.TEXT);
        tt.setTypeface(Ui.bold());
        tx.addView(tt);
        float frac = app.prefs().getFloat("rf_" + bk.id, 0);
        int[] pos = Reader.position(bk.id);
        long t = app.prefs().getLong("rt_" + bk.id, 0);
        TextView st = Ui.text(this, bk.chapters + " chapters · " + Math.round(frac * 100) + "% read" + (t > 0 ? " · " + Ui.ago(t) : ""), 13, Ui.DIM);
        st.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 8));
        tx.addView(st);
        tx.addView(Ui.progress(this, frac));
        if (bk.id.startsWith("pc")) tx.addView(Ui.hint(this, "From the Reader on the PC: your place is kept in step."));
        top.addView(tx, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        hero.addView(top);
        hero.addView(Details.block(this, Details.bookKey(bk.id), "book", bk.title, bk.chapters + " chapters", this::show));
        TextView rt = Ui.text(this, "", 13, Ui.DIM);
        rt.setPadding(0, Ui.dp(this, 8), 0, 0);
        hero.addView(rt);
        rateBook(bk, rows -> rt.setText(rateLine(rows.get(0))));
        rt.setOnClickListener(v -> ratingsDialog(bk));
        Ui.add(l, hero, 12);
        Ui.add(l, Ui.primary(this, frac > 0.005f ? "Continue · chapter " + (pos[0] + 1) : "Start reading", v -> openBook(bk)), 8);
        Ui.add(l, Ui.buttons(this, Ui.button(this, "Contents", v -> bookContents(bk)), Ui.button(this, "Rename", v -> renameBook(bk)),
                Ui.button(this, "Delete", v -> bookMenu(bk))), 8);
        return Ui.scroll(this, l);
    }

    private void bookContents(BookInfo bk) {
        app.bg(() -> {
            try {
                Book b = Book.read(bk.file);
                String[] names = new String[b.chapters.size()];
                List<com.batchmine.pocket.core.Rating.Row> rows = rateRows(bk, b);
                for (int i = 0; i < names.length; i++) names[i] = (i + 1) + ". " + b.chapters.get(i).title + (rows == null ? "" : "  ·  " + rateShort(rows.get(i + 1)));
                app.post(() -> Ui.choose(this, "Contents", names, -1, i -> {
                    app.prefs().edit().putInt("rc_" + bk.id, i).putInt("rp_" + bk.id, 0).apply();
                    openBook(bk);
                }));
            } catch (IOException | RuntimeException e) { app.post(() -> Ui.toast(this, "Could not open the book")); }
        });
    }

    /** "‹ Videos": the way back from a series or book page. */
    private View backRow(String name, Runnable back) {
        TextView b = Ui.text(this, "‹  " + name, 15, Ui.ACCENT);
        b.setPadding(Ui.dp(this, 4), Ui.dp(this, 12), Ui.dp(this, 16), Ui.dp(this, 12));
        b.setOnClickListener(v -> back.run());
        return b;
    }

    /** What the book list shows of a book; read once per file version (books can be megabytes). */
    static final class BookInfo {
        File file; long stamp; String id, title, orig, lang; int chapters;
    }

    private static final Map<String, BookInfo> bookCache = new java.util.HashMap<>();

    List<BookInfo> bookList(String lang) {
        List<BookInfo> out = new ArrayList<>();
        File[] fs = app.dir("books").listFiles((d, n) -> n.endsWith(".json"));
        if (fs == null) return out;
        Arrays.sort(fs, (a, b) -> Long.compare(b.lastModified(), a.lastModified()));
        for (File f : fs) {
            BookInfo bi = bookCache.get(f.getPath());
            if (bi == null || bi.stamp != f.lastModified() + f.length()) {
                try {
                    Book bk = Book.read(f);
                    bi = new BookInfo();
                    bi.file = f; bi.stamp = f.lastModified() + f.length(); bi.id = bk.id; bi.title = bk.title; bi.lang = bk.lang; bi.chapters = bk.chapters.size();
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

    private void pcBooks() {
        PcLink pc = app.pc();
        if (pc == null) { Ui.toast(this, "Paste the PC link in Settings first"); return; }
        String lang = app.lang();
        app.bg(() -> {
            try {
                List<Object> bs = Json.arr(pc.get("/api/pocket/books?lang=" + PcLink.enc(lang), 15000).get("books"));
                app.post(() -> {
                    if (bs.isEmpty()) { Ui.alert(this, "Books on the PC", "The Reader on the PC has no " + lang.toUpperCase(Locale.ROOT) + " books."); return; }
                    String[] names = new String[bs.size()];
                    for (int i = 0; i < names.length; i++) names[i] = (Boolean.TRUE.equals(Json.obj(bs.get(i)).get("manga")) ? "Manga · " : "") + Json.str(Json.obj(bs.get(i)).get("title"), "?") + (Json.str(Json.obj(bs.get(i)).get("audio"), "").isEmpty() ? "" : " · audiobook");
                    Ui.choose(this, "Copy a book from the PC", names, -1, i -> {
                        String key = Json.str(Json.obj(bs.get(i)).get("key"), "");
                        Ui.toast(this, "Copying…");
                        app.bg(() -> {
                            try {
                                Book bk = Book.fromJson(pc.get("/api/pocket/book?key=" + key + "&verse=1", 120000));
                                bk.id = "pc" + key;
                                if (bk.lang.isEmpty()) bk.lang = lang;
                                bk.write(new File(app.dir("books"), bk.id + ".json"));
                                app.post(() -> { Ui.toast(this, "“" + bk.title + "” copied"); show(); });
                            } catch (IOException e) { app.post(() -> Ui.alert(this, "Could not copy", explain(e))); }
                        });
                    });
                });
            } catch (IOException e) { app.post(() -> Ui.alert(this, "Could not reach the PC", explain(e))); }
        });
    }

    // ================================================================ videos
    private View videos() {
        if (openList != null) { View v = playlistPage(openList); if (v != null) return v; openList = null; }
        if (openPc != null) { View v = pcPage(openPc); if (v != null) return v; openPc = null; }
        if (openPod != null) { View v = podPage(openPod); if (v != null) return v; openPod = null; }
        if (openShow != null) { View v = showPage(openShow); if (v != null) return v; openShow = null; }
        LinearLayout l = Ui.col(this);
        l.setPadding(Ui.dp(this, 16), 0, Ui.dp(this, 16), Ui.dp(this, 16));
        // the same pages as Watch on the PC, and its podcasts (21 Dec 2026)
        Kit.add(l, strip(new ArrayList<>(watchTabs())), 12);
        if (watchTab == 2) return watchNext(l);
        if (watchTab == 3) return watchDiscover(l);
        if (watchTab == 4) return podcasts(l);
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
            watchContinue(l, pcs, fs);
            pcShelf(l, pcs, 6);
            PcMore.coming(this, l, 3, () -> { watchTab = 2; show(); });
        } else pcShelf(l, pcs, 0);
        if (watchTab == 1 || (fs == null || fs.length == 0) && pcs.isEmpty()) {     // the ways to add a video of your own
            if (!pcs.isEmpty()) Ui.add(l, Kit.sectionHead(this, "On this phone", null, null), 8);
            List<View> acts = new ArrayList<>();
            acts.add(Kit.assist(this, "+ Add a video", "Add a video", pcs.isEmpty(), v -> pick(REQ_VIDEO, new String[]{"video/*", "application/x-subrip", "text/vtt", "text/x-ssa", "application/octet-stream", "text/*"}, true)));
            acts.add(Kit.assist(this, "Folder", "Add a folder", false, v -> foldersMenu("video")));
            acts.add(Kit.assist(this, "Playlist", "New playlist", false, v -> newPlaylist(null, null)));
            Kit.add(l, strip(acts), 12);
        }
        if (fs == null || fs.length == 0) {
            if (pcs.isEmpty()) l.addView(Ui.hint(this, app.pc() == null ? "Link the PC and its videos show here, to stream or to copy. “Add a video” takes one from the phone, together with its subtitle files (.srt / .vtt / .ass): choose them all in one go."
                    : PcVideos.asked(app.lang()) ? PcVideos.offline ? "The PC does not answer. Its videos show here once it was reached." : "The PC has no videos in " + Kit.langName(app.lang()) + " yet." : "Asking the PC for its videos…"));
            else if (watchTab == 1) l.addView(Ui.hint(this, "Nothing here yet. Copy episodes from the PC for when you are away from it, or add a video of the phone."));
            if (watchTab == 0) addListen(l);
        } else {
            Map<String, List<File>> groups = showGroups(fs);
            List<File> singles = new ArrayList<>();
            for (File f : fs) { Shows.Ep e = Player.epOf(f); if (e.show.isEmpty() || !groups.containsKey(Shows.key(e.show))) singles.add(f); }
            Arrays.sort(fs);
            List<String> keys = new ArrayList<>(groups.keySet());
            keys.sort((x, y) -> Long.compare(lastTouched(groups.get(y)), lastTouched(groups.get(x))));
            if (watchTab == 0) {                                                  // Home: what is on the phone, then what there is to hear
                List<String> in = new ArrayList<>();
                for (String k : keys) if (lastTouched(groups.get(k)) > 0) in.add(k);
                if (!in.isEmpty()) Ui.add(l, Kit.sectionHead(this, pcs.isEmpty() ? "Your series" : "On this phone", "All " + keys.size(), v -> { watchTab = 1; show(); }), 4);
                for (int i = 0; i < Math.min(pcs.isEmpty() ? 4 : 2, in.size()); i++) Ui.add(l, showCard(in.get(i), groups.get(in.get(i))), 8);
                if (in.isEmpty()) Kit.add(l, Kit.actionCard(this, fs.length + (fs.length == 1 ? " video" : " videos") + " on the phone", "Choose one in the Library.", "Library", v -> { watchTab = 1; show(); }));
                addListen(l);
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
    private List<PcVideos.Series> pcSeries() {
        if (app.pc() == null) return new ArrayList<>();
        PcVideos.refresh(app.lang(), false, () -> { if (isFinishing()) return; keepSeries(); if ("videos".equals(tab) || "home".equals(tab)) show(); });
        List<PcVideos.Series> all = PcVideos.series(app.lang());
        PcPics.keep(app.lang(), all, PcVideos.asked(app.lang()) && !PcVideos.offline && !PcPods.metered(this));
        return all;
    }

    /** The series that keep their next episodes on the phone: watched copies go, the next ones come (only over Wi-Fi, while the PC answers). */
    private void keepSeries() {
        if (app.pc() == null || PcVideos.offline || PcPods.metered(this)) return;
        List<Map<String, Object>> get = new ArrayList<>();
        for (PcVideos.Series s : PcVideos.series(app.lang())) {
            int n = Convert.keeps(s.key);
            if (n <= 0) continue;
            List<PcVideos.Item> drop = new ArrayList<>(), next = new ArrayList<>();
            Convert.plan(s, n, System.currentTimeMillis(), drop, next);
            for (PcVideos.Item i : drop) if (Json.bool(i.raw.get("done"), false)) dropCopy(i);       // only when the PC knows that it was watched
            for (PcVideos.Item i : next) if (Jobs.get(i.job()) == null) get.add(i.raw);
        }
        Stream.copyQuietly(this, get);
    }

    /** Copies and transcriptions move on: the page is drawn again when one starts or ends, the numbers on it change by themselves. */
    private final Jobs.Listener jobs = state -> { if (state && !isFinishing() && ("videos".equals(tab) || "settings".equals(tab) && "DICTIONARIES".equals(this.settingsSec))) show(); };

    void playPc(PcVideos.Series s, PcVideos.Item i) {
        List<Map<String, Object>> rest = new ArrayList<>();
        for (int k = s.eps.indexOf(i) + 1; k < s.eps.size() && rest.size() < 3; k++) if (s.eps.get(k).ep.episode >= 0) rest.add(s.eps.get(k).raw);
        Stream.play(this, i.raw, i.done ? 0 : -1, null, null, rest);
    }

    android.widget.FrameLayout pcPicture(int hDp, String fallback, float progress, String... pics) {
        FrameLayout fl = Thumbs.frame(this, fallback, progress);
        PcPics.into((android.widget.ImageView) fl.getChildAt(1), pics);
        if (hDp > 0) fl.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, hDp)));
        return fl;
    }

    /** Continue watching: the one touched last, of the PC or of the phone. */
    private void watchContinue(LinearLayout l, List<PcVideos.Series> pcs, File[] fs) {
        PcVideos.Series bs = null; PcVideos.Item bi = null; File last = null; long t = 0;
        for (PcVideos.Series s : pcs) for (PcVideos.Item i : s.eps) if (!i.done && i.pos > 5 && i.touched > t) { t = i.touched; bs = s; bi = i; }
        if (fs != null) for (File f : fs) {
            long at = app.prefs().getLong("vpost_" + f.getName(), 0);
            if (at > t && app.prefs().getFloat("vpos_" + f.getName(), 0) >= 5 && !watched(f)) { t = at; last = f; }
        }
        if (last != null) {
            final File f = last;
            float at = app.prefs().getFloat("vpos_" + f.getName(), 0), dur = app.prefs().getFloat("vdur_" + f.getName(), 0);
            String ep = vepisode(f).replace("Season ", "S").replace(" · Episode ", " · Ep ");
            String sub = (ep.isEmpty() ? "" : ep + " · ") + (dur > 30 ? Ui.time(Math.max(0, dur - at)) + " left" : "at " + Ui.time(at));
            Kit.add(l, Kit.heroWide(this, Thumbs.tile(this, f, vtitle(f), 0f), "Continue watching", vtitle(f), sub, dur > 30 ? at / dur : 0f, v -> openVideo(f)));
        } else if (bi != null) {
            final PcVideos.Series s = bs; final PcVideos.Item i = bi;
            float dur = i.here == null ? 0 : app.prefs().getFloat("vdur_" + i.here.getName(), 0);
            String sub = i.label() + " · " + (dur > 30 ? Ui.time(Math.max(0, dur - i.pos)) + " left" : "at " + Ui.time(i.pos)) + (i.copy ? " · on the phone" : " · from the PC");
            Kit.add(l, Kit.heroWide(this, pcPicture(0, s.name, 0f, "poster:" + i.id, "cover:" + i.sid), "Continue watching", s.name, sub, dur > 30 ? (float) (i.pos / dur) : 0f, v -> playPc(s, i)));
        }
    }

    /** The PC's series as pictures, two in a row; MAX 0 = all of them, with a box to find one. */
    private void pcShelf(LinearLayout l, List<PcVideos.Series> pcs, int max) {
        if (pcs.isEmpty()) return;
        boolean some = max > 0 && pcs.size() > max;
        Ui.add(l, Kit.sectionHead(this, PcVideos.offline ? "On the PC (it does not answer now)" : "From your PC", some ? "All " + pcs.size() : max == 0 ? "Refresh" : null,
                v -> { if (some) { watchTab = 1; show(); } else PcVideos.refresh(app.lang(), true, () -> { Ui.toast(this, PcVideos.offline ? "The PC does not answer" : "Up to date"); show(); }); }), 4);
        LinearLayout grid = Ui.col(this);
        Runnable draw = () -> {
            grid.removeAllViews();
            List<View> cells = new ArrayList<>();
            String q = max > 0 ? "" : pcFind.toLowerCase(Locale.ROOT);
            for (PcVideos.Series s : pcs) {
                if (!q.isEmpty() && !s.name.toLowerCase(Locale.ROOT).contains(q)) continue;
                if (max > 0 && cells.size() >= max) break;
                PcVideos.Item n = s.next();
                int done = s.done(), copies = s.copies();
                String sub = s.eps.size() == 1 ? (n.done ? "watched" : n.pos > 5 ? "at " + Ui.time(n.pos) : "film") : (done >= s.eps.size() ? "all " + s.eps.size() + " watched" : done == 0 && n.pos < 5 ? s.eps.size() + " episodes" : "next: " + n.label());
                if (copies > 0) sub += " · ↓ " + copies;
                cells.add(Kit.tile(this, pcPicture(96, s.name, done / (float) s.eps.size(), s.pictures()), s.name, sub, v -> { openPc = s.key; show(); }, null, true));
            }
            grid.addView(cells.isEmpty() ? Ui.hint(this, "No series with that name.") : Kit.grid(this, cells, getResources().getConfiguration().screenWidthDp >= 600 ? 4 : 2, 10));
        };
        if (max == 0 && pcs.size() > 8) {
            android.widget.EditText find = Ui.input(this, pcFind, "Find a series");
            find.setSingleLine(true);
            find.addTextChangedListener(new android.text.TextWatcher() {
                @Override public void beforeTextChanged(CharSequence x, int a, int b, int c) { }
                @Override public void onTextChanged(CharSequence x, int a, int b, int c) { pcFind = x.toString().trim(); draw.run(); }
                @Override public void afterTextChanged(android.text.Editable e) { }
            });
            Ui.add(l, find, 10);
        }
        draw.run();
        Kit.add(l, grid);
    }

    private String pcFind = "";

    /** One series of the PC: play the next episode at once, the next few to take along, and all episodes. */
    private View pcPage(String key) {
        PcVideos.Series found = null;
        for (PcVideos.Series x : pcSeries()) if (x.key.equals(key)) found = x;
        if (found == null) return null;
        final PcVideos.Series s = found;
        LinearLayout l = Ui.col(this);
        l.setPadding(Ui.dp(this, 16), 0, Ui.dp(this, 16), Ui.dp(this, 24));
        l.addView(backRow("Watch", () -> { openPc = null; show(); }));
        PcVideos.Item n = s.next();
        int done = s.done();
        boolean film = s.eps.size() == 1;
        Kit.add(l, Kit.heroWide(this, pcPicture(0, s.name, 0f, s.pictures()), done == s.eps.size() ? "Watch again" : n.pos > 5 ? "Continue" : "Play", s.name,
                (film ? "" : n.label() + " · ") + (n.pos > 5 && !n.done ? "at " + Ui.time(n.pos) + " · " : "") + (n.copy ? "on the phone" : "from the PC"), done / (float) s.eps.size(), v -> playPc(s, n)), 12);
        if (PcVideos.offline) Ui.add(l, Ui.hint(this, "The PC does not answer now: only the episodes on the phone play."), 8);
        List<PcVideos.Item> next = s.toCopy(3), all = new ArrayList<>();
        long size = 0;
        for (PcVideos.Item i : s.eps) if (!i.copy) { all.add(i); size += i.size; }
        if (!all.isEmpty() && !film) {
            List<View> acts = new ArrayList<>();
            if (!next.isEmpty() && next.size() < all.size()) acts.add(Kit.assist(this, "↓ Next " + next.size(), "Copy the next episodes to the phone", true, v -> copyPc(next)));
            long sz = size;
            acts.add(Kit.assist(this, "↓ All " + all.size() + " (" + Ui.size(size) + ")", "Copy every episode not on the phone yet", next.isEmpty(), v ->
                    Ui.dialog(this).setTitle("Copy " + all.size() + " episodes?").setMessage(Ui.size(sz) + " goes to the phone. " + Ui.size(app.videoDir().getUsableSpace()) + " is free.").setPositiveButton("Copy", (d, w) -> copyPc(all)).setNegativeButton("Cancel", null).show()));
            acts.add(Kit.assist(this, "Condensed audio", "Only what is said, as sound to listen to", false, v -> condensedPc(s)));
            int keep = Convert.keeps(s.key);
            acts.add(Kit.assist(this, keep > 0 ? "Keeps " + keep : "Keep next ones…", "Keep the next episodes on the phone by itself", false, v -> {
                int[] ns = {0, 1, 2, 3, 5};
                String[] names = {"No, I copy them myself", "The next one", "The next 2", "The next 3", "The next 5"};
                int on = 0;
                for (int k = 0; k < ns.length; k++) if (ns[k] == keep) on = k;
                Ui.choose(this, "Always on the phone (over Wi-Fi; watched copies go)", names, on, k -> { Convert.keep(s.key, ns[k]); keepSeries(); show(); });
            }));
            if (s.copies() > 0) acts.addAll(copyActs(s));
            Kit.add(l, strip(acts), 12);
        } else if (s.copies() > 0) Kit.add(l, strip(copyActs(s)), 12);
        for (PcVideos.Item i : s.eps) {
            float dur = i.here == null ? 0 : app.prefs().getFloat("vdur_" + i.here.getName(), 0);
            View pic = Kit.sized(pcPicture(0, i.label(), i.done ? 1f : dur > 30 ? (float) (i.pos / dur) : 0f, "poster:" + i.id), 104, 58);
            String sub = (i.done ? "✓ watched · " : i.pos > 5 ? "at " + Ui.time(i.pos) + " · " : "") + (i.subs() == 0 && !i.copy ? "no subtitles · " : "") + (i.copy ? "on the phone" : Ui.size(i.size));
            Ui.add(l, Kit.pictureRow(this, pic, film ? s.name : i.subject(), sub, new CopyButton(i), v -> playPc(s, i), v -> { pcMenu(s, i); return true; }), 8);
        }
        return Ui.scroll(this, l);
    }

    // ---------------------------------------------------------------- podcasts (21 Dec 2026)
    List<PcPods.Show> pods() {
        PcPods.refresh(app.lang(), false, () -> { if (isFinishing()) return; PcPods.upkeep(this, PcPods.shows(app.lang())); if ("videos".equals(tab) || "home".equals(tab)) show(); });
        return PcPods.shows(app.lang());
    }

    private static String podState(PcPods.Ep e) {
        return e.done ? "✓ heard" : e.started() ? (e.dur > 30 ? Ui.time(Math.max(0, e.dur - e.pos)) + " left" : "at " + Ui.time(e.pos)) : e.dur > 0 ? Ui.time(e.dur) : "";
    }

    private View podHero(PcPods.Ep e, String label) {
        String st = podState(e);
        return Kit.heroWide(this, podPicture(e.show, 0f), label, e.title, e.show.title + (st.isEmpty() ? "" : " · " + st) + (e.copy ? " · on the phone" : ""), e.dur > 30 ? (float) (e.pos / e.dur) : 0f, v -> PcPods.play(this, e, -1));
    }

    private FrameLayout podPicture(PcPods.Show s, float progress) { return pcPicture(0, s.title, progress, "podcover:" + s.id); }

    /** One episode. MIXED: it stands between those of other shows (it says which show it is from). */
    private View podRow(PcPods.Ep e, boolean mixed) {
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
        names.add(e.copy ? "Take it off the phone" : "↓  Copy to the phone"); acts.add(() -> { if (e.copy) { PcPods.drop(e); show(); } else PcPods.copy(this, java.util.Collections.singletonList(e), false); });
        if (e.here != null) { names.add(e.done ? "Mark as not heard" : "Mark as heard"); acts.add(() -> { markWatched(e.here, !e.done); show(); }); }
        if (e.here != null && !e.lines()) { names.add("Make a transcript…"); acts.add(() -> makeSubs(e.here)); }
        Ui.choose(this, e.title, names.toArray(new String[0]), -1, k -> acts.get(k).run());
    }

    private String podFind = "";

    private View podcasts(LinearLayout l) {
        List<PcPods.Show> ss = pods();
        jobsCard(l);
        if (ss.isEmpty()) {
            if (app.pc() == null) Kit.add(l, Kit.actionCard(this, "Link the PC", "Its podcasts and the condensed audio of your series then show here, to stream or to copy.", "Link", v -> toSettings()));
            else l.addView(Ui.hint(this, !PcPods.asked(app.lang()) ? "Asking the PC for its podcasts…" : PcPods.offline ? "The PC does not answer. Its podcasts show here once it was reached."
                    : "No podcasts in " + Kit.langName(app.lang()) + " yet. Subscribe on the PC (Listen → Podcasts), or open a series in the Library here and tap “Condensed audio”."));
            return Ui.scroll(this, l);
        }
        List<PcPods.Ep> going = new ArrayList<>(), here = new ArrayList<>();
        for (PcPods.Show s : ss) for (PcPods.Ep e : s.eps) { if (e.started()) going.add(e); else if (e.copy && !e.done) here.add(e); }
        going.sort((x, y) -> Long.compare(y.touched, x.touched));
        for (int i = 0; i < Math.min(3, going.size()); i++) { if (i == 0) Kit.add(l, podHero(going.get(0), "Continue listening")); else Ui.add(l, podRow(going.get(i), true), 8); }
        if (!here.isEmpty()) {
            Ui.add(l, Kit.sectionHead(this, "Ready on the phone", null, null), 8);
            for (PcPods.Ep e : here.subList(0, Math.min(5, here.size()))) Ui.add(l, podRow(e, true), 8);
        }
        Ui.add(l, Kit.sectionHead(this, PcPods.offline ? "Your podcasts (the PC does not answer now)" : "Your podcasts", "Refresh",
                v -> PcPods.refresh(app.lang(), true, () -> { Ui.toast(this, PcPods.offline ? "The PC does not answer" : "Up to date"); show(); })), 8);
        LinearLayout list = Ui.col(this);
        Runnable draw = () -> {
            list.removeAllViews();
            List<View> cells = new ArrayList<>();
            for (PcPods.Show s : ss) {
                if (!podFind.isEmpty() && !s.title.toLowerCase(Locale.ROOT).contains(podFind.toLowerCase(Locale.ROOT))) continue;
                int fresh = s.fresh(), copies = s.copies();
                String sub = (s.series() ? "condensed · " : "") + (fresh > 0 ? fresh + " not heard" : "all heard") + (copies > 0 ? " · ↓ " + copies : "");
                cells.add(Kit.tile(this, pcPicture(96, s.title, 0f, "podcover:" + s.id), s.title, sub, v -> { openPod = s.id; show(); }, null, true));
            }
            list.addView(cells.isEmpty() ? Ui.hint(this, "No podcast with that name.") : Kit.grid(this, cells, getResources().getConfiguration().screenWidthDp >= 600 ? 4 : 2, 10));
        };
        if (ss.size() > 8) {
            android.widget.EditText find = Ui.input(this, podFind, "Find a podcast");
            find.setSingleLine(true);
            find.addTextChangedListener(new android.text.TextWatcher() {
                @Override public void beforeTextChanged(CharSequence x, int a, int b, int c) { }
                @Override public void onTextChanged(CharSequence x, int a, int b, int c) { podFind = x.toString().trim(); draw.run(); }
                @Override public void afterTextChanged(android.text.Editable e) { }
            });
            Ui.add(l, find, 10);
        } else podFind = "";
        draw.run();
        Kit.add(l, list);
        return Ui.scroll(this, l);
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
        l.addView(backRow("Podcasts", () -> { openPod = null; podShown = 40; show(); }));
        PcPods.Ep n = s.next();
        Kit.add(l, podHero(n, n.started() ? "Continue" : n.done ? "Listen again" : s.series() ? "Next" : "Newest"), 12);
        if (PcPods.offline) Ui.add(l, Ui.hint(this, "The PC does not answer now. Episodes on the phone play, and so do those with an address on the internet."), 8);
        List<View> acts = new ArrayList<>();
        List<PcPods.Ep> next = s.toCopy(3), all = s.toCopy(50);
        if (!next.isEmpty()) acts.add(Kit.assist(this, "↓ Next " + next.size(), "Copy the next episodes to the phone", true, v -> PcPods.copy(this, next, false)));
        if (all.size() > next.size()) acts.add(Kit.assist(this, "↓ Next " + all.size(), "Copy more episodes to the phone", false, v -> PcPods.copy(this, all, false)));
        int keep = PcPods.keeps(s.id);
        acts.add(Kit.assist(this, keep > 0 ? "Keeps " + keep : "Keep new ones…", "Keep the next episodes on the phone by itself", false, v -> {
            int[] ns = {0, 1, 3, 5, 10};
            String[] names = {"No, I copy them myself", "The next one", "The next 3", "The next 5", "The next 10"};
            int on = 0;
            for (int k = 0; k < ns.length; k++) if (ns[k] == keep) on = k;
            Ui.choose(this, "Always on the phone (over Wi-Fi; heard ones go)", names, on, k -> { PcPods.keep(s.id, ns[k]); PcPods.upkeep(this, PcPods.shows(app.lang())); show(); });
        }));
        if (s.copies() > 0) acts.add(Kit.assist(this, "Tidy up", "Take heard copies off the phone", false, v -> {
            int k = 0;
            for (PcPods.Ep e : s.eps) if (e.copy && e.done) { PcPods.drop(e); k++; }
            Ui.toast(this, k == 0 ? "None of the copies is heard yet" : k + (k == 1 ? " heard episode" : " heard episodes") + " taken off the phone");
            show();
        }));
        Kit.add(l, strip(acts), 12);
        for (PcPods.Ep e : s.eps.subList(0, Math.min(podShown, s.eps.size()))) Ui.add(l, podRow(e, false), 8);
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
        @Override void take() { PcPods.copy(MainActivity.this, java.util.Collections.singletonList(e), false); }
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
            setText(on ? (j.state.equals("waiting") ? "…" : j.percent + "%") : copied() ? "✓" : "↓");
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
    private void dropFile(File f) {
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

    private List<View> copyActs(PcVideos.Series s) {
        List<View> acts = new ArrayList<>();
        if (s.eps.size() > 1) acts.add(Kit.assist(this, "Tidy up", "Take watched copies off the phone", false, v -> tidyPc(s)));
        acts.add(Kit.assist(this, "Remove from the phone", "Take every copy of this series off the phone", false, v -> removeCopies(s)));
        return acts;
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
        names.add(i.copy ? "Take the copy off the phone" : "↓  Copy to the phone"); acts.add(() -> { if (i.copy) removeCopy(i); else copyPc(java.util.Collections.singletonList(i)); });
        if (i.subs() > 0) { names.add("Condensed audio to the phone (only what is said)"); acts.add(() -> PcPods.condensed(this, java.util.Collections.singletonList(i))); }
        if (i.here != null) { names.add(i.done ? "Mark as not watched" : "Mark as watched"); acts.add(() -> { markWatched(i.here, !i.done); show(); }); }
        if (i.here != null) { names.add("Find subtitles on the internet"); acts.add(() -> findSubs(i.here)); names.add("Make subtitles…"); acts.add(() -> makeSubs(i.here)); }
        Ui.choose(this, i.subject(), names.toArray(new String[0]), -1, k -> acts.get(k).run());
    }

    private void markWatched(File f, boolean done) {
        android.content.SharedPreferences.Editor ed = app.prefs().edit().putBoolean("vdone_" + f.getName(), done).putLong("vpost_" + f.getName(), System.currentTimeMillis());
        if (!done) ed.putFloat("vpos_" + f.getName(), 0);
        ed.apply();
    }

    /** What is being copied or transcribed now, and what did not work. */
    private void jobsCard(LinearLayout l) {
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
        t.setSingleLine(true); t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        c.addView(t); c.addView(s);
        Jobs.Listener draw = x -> {
            Jobs.Job run = null;
            for (Jobs.Job j : Jobs.all()) if (j.state.equals("running")) run = j;
            int more = Jobs.active() - (run == null ? 0 : 1);
            t.setText(run == null ? "Getting ready…" : run.title);
            s.setText(run == null ? "" : run.percent + "% · " + run.note + (more > 0 ? " · " + more + " more waiting" : ""));
        };
        draw.jobs(false);
        c.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(View v) { Jobs.listen(draw); }
            @Override public void onViewDetachedFromWindow(View v) { Jobs.unlisten(draw); }
        });
        c.setOnClickListener(v -> Ui.choose(this, "Copying and transcribing", new String[]{"Stop everything"}, -1, k -> { for (Jobs.Job j : Jobs.all()) if (j.active()) Jobs.cancel(j.id); }));
        Ui.add(l, c, 12);
    }

    private int watchTab;                                  // 0 Home, 1 Library, 2 Up next, 3 Discover, 4 Podcasts

    private List<TextView> watchTabs() {
        String[] names = {"Home", "Library", "Podcasts", "Up next", "Discover"};
        int[] ids = {0, 1, 4, 2, 3};
        List<TextView> out = new ArrayList<>();
        for (int i = 0; i < names.length; i++) {
            final int at = ids[i];
            TextView t = Kit.chip(this, names[i], at == watchTab, v -> { watchTab = at; show(); });
            t.setPadding(Ui.dp(this, 11), 0, Ui.dp(this, 11), 0);                // as many as can be fit across a phone, the rest is a swipe away
            out.add(t);
        }
        return out;
    }

    private void addListen(LinearLayout l) {
        if (app.pc() == null) return;
        Ui.add(l, Kit.sectionHead(this, "Listen", null, null), 8);
        PcPods.Ep best = null;
        for (PcPods.Show s : pods()) for (PcPods.Ep e : s.eps) if (e.started() && (best == null || e.touched > best.touched)) best = e;
        if (best != null) Ui.add(l, podRow(best, true), 8);
        Kit.add(l, Kit.actionCard(this, "Podcasts", "Yours, and the condensed audio of your series", "Open", v -> { watchTab = 4; show(); }));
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
            Ui.add(l, Kit.pictureRow(this, Kit.sized(pcPicture(0, s.name, 0f, "poster:" + i.id, "cover:" + i.sid), 104, 58), s.name, i.subject() + (i.pos > 5 ? " · at " + Ui.time(i.pos) : ""), new CopyButton(i), v -> playPc(s, i), v -> { openPc = s.key; show(); return true; }), 8);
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
            Kit.add(l, Kit.actionCard(this, "Link the PC", "Its videos, podcasts, clips and lists then show here.", "Link", v -> toSettings()));
            return Ui.scroll(this, l);
        }
        Kit.add(l, Kit.actionCard(this, "MyAnimeList", "Watching and Plan to watch, with how much you understand", "Open", v -> PcLists.mal(this)), 8);
        Kit.add(l, Kit.actionCard(this, "Search lines", "In every video and book on the PC", "Open", v -> PcMedia.search(this, null)), 8);
        Kit.add(l, Kit.actionCard(this, "Saved clips", "From the PC and the phone", "Open", v -> PcLists.clips(this)), 8);
        Kit.add(l, Kit.actionCard(this, "Remote", "For mpv and the Player on the PC", "Open", v -> Remote.open(this)), 8);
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

    private boolean watched(File f) { return app.prefs().getBoolean("vdone_" + f.getName(), false); }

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
    private String vlang(File f) {
        String own = app.prefs().getString("vlang_" + f.getName(), "");
        if (!own.isEmpty()) return own;
        java.util.Set<String> found = new java.util.LinkedHashSet<>();
        for (File sf : Player.subsOf(f)) found.add(Player.guessLang(sf.getName()));
        return SubLang.ofVideo(found);
    }

    /** The videos for the language on show (podcast episodes have their own page); videos whose language is not known yet appear everywhere (long-press → Set language). */
    File[] myVideos() {
        File[] all = app.videoDir().listFiles((d, n) -> Player.isVideo(n));
        if (all == null) return new File[0];
        List<File> out = new ArrayList<>();
        String cur = app.lang();
        for (File f : all) if (app.prefs().getString("vpod_" + f.getName(), "").isEmpty()) { String l = vlang(f); if (l.isEmpty() || l.equals(cur)) out.add(f); }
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
                    Ui.choose(this, "Spoken in the video", ls, -1, i -> Transcribe.start(this, f, ls[i], kind));
                }).setNegativeButton("Cancel", null).show();
    }

    private void whisperGo(File f, PcLink pc) {
        String lang = vlang(f).isEmpty() ? app.lang() : vlang(f);
        if (lang.equals("en") && !app.lang().equals("en")) lang = app.lang();
        final String lg = lang, name = Player.videoName(f);
        Ui.toast(this, "Asking the PC…");
        app.bg(() -> {
            try {
                Map<String, Object> body = new java.util.LinkedHashMap<>();
                body.put("lang", lg); body.put("video", name);
                if (!trAsr.isEmpty()) body.put("asr", trAsr);
                if (!trTo.isEmpty()) body.put("translate", trTo);
                Map<String, Object> r = pc.post("/api/pocket/transcribe", body, 60000);
                if (Json.str(r.get("state"), "").equals("missing")) {
                    app.post(() -> Ui.dialog(this).setTitle("The PC does not have this video")
                            .setMessage("Send only its sound? It is made small first (mono, a low bit rate: an hour is about 11 MB) and the PC listens to it with Whisper. The picture stays on the phone.")
                            .setPositiveButton("Send the sound", (d, w) -> sendSound(f, pc, lg, name)).setNegativeButton("Cancel", null).show());
                    return;
                }
                waitForWhisper(f, pc, lg, name, r);
            } catch (IOException ex) { app.post(() -> Ui.alert(this, "Could not ask the PC", explain(ex))); }
        });
    }

    /** Sound of the video, small, to the PC (which starts Whisper on it). */
    private void sendSound(File f, PcLink pc, String lg, String name) {
        Ui.toast(this, "Making the sound small…");
        app.bg(() -> {
            File small = null;
            try {
                small = MediaCut.smallAudio(this, Player.videoUri(f), getCacheDir(), "send_" + System.currentTimeMillis(), p -> app.post(() -> status.setText("preparing the sound… " + Math.round(p * 100) + " %")));
                final File sf = small;
                app.post(() -> Ui.toast(this, "Sending " + (sf.length() / 1024 / 1024 + 1) + " MB to the PC…"));
                Map<String, Object> r = pc.upload("/api/pocket/audio?lang=" + PcLink.enc(lg) + "&video=" + PcLink.enc(name) + "&asr=" + PcLink.enc(trAsr) + "&translate=" + PcLink.enc(trTo), small, new PcLink.Bytes() {
                    @Override public void progress(long done, long total) { app.post(() -> status.setText("sending the sound… " + (total > 0 ? Math.round(100.0 * done / total) : 0) + " %")); }
                    @Override public boolean cancelled() { return false; }
                });
                app.post(() -> status.setText(""));
                waitForWhisper(f, pc, lg, name, r);
            } catch (IOException ex) { app.post(() -> Ui.alert(this, "Could not send the sound", explain(ex))); }
            finally { if (small != null) //noinspection ResultOfMethodCallIgnored
                small.delete(); }
        });
    }

    private void waitForWhisper(File f, PcLink pc, String lg, String name, Map<String, Object> first) throws IOException {
        Map<String, Object> r = first;
        boolean told = false;
        for (int i = 0; i < 270; i++) {                                    // up to 90 minutes
            String st = Json.str(r.get("state"), "none");
            if (st.equals("missing")) { String why = Json.str(r.get("error"), "The PC does not have this video."); app.post(() -> Ui.alert(this, "Not on the PC", why)); return; }
            if (st.equals("ready")) {
                List<Object> subs = Json.arr(r.get("subs"));
                if (subs.isEmpty()) break;
                Map<String, Object> x = Json.obj(subs.get(0));
                String ext = Json.str(x.get("name"), ".srt").replaceAll("^.*(\\.[A-Za-z0-9]+)$", "$1");
                String stem = Player.niceName(f);
                File dest = new File(app.videoDir(), stem + "." + lg + ext);
                for (int k = 2; dest.exists(); k++) dest = new File(app.videoDir(), stem + "." + lg + k + ext);
                pc.download("/api/pocket/file?id=" + PcLink.enc(Json.str(x.get("id"), "")), dest, null);
                if (vlang(f).isEmpty()) setVideoLang(f, lg);
                File saved = dest;
                app.post(() -> { Ui.toast(this, "Subtitles from the PC: " + saved.getName()); show(); });
                return;
            }
            if (!told) { told = true; app.post(() -> Ui.toast(this, "The PC is transcribing (a few minutes for an episode). The subtitles arrive by themselves while the app is open.")); }
            try { Thread.sleep(20000); } catch (InterruptedException ie) { return; }
            r = pc.get("/api/pocket/transcribe?lang=" + PcLink.enc(lg) + "&video=" + PcLink.enc(name), 30000);
        }
        app.post(() -> Ui.alert(this, "Still working", "The PC has not finished yet. Open this menu again later: the subtitles are fetched when they are there."));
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
                String stem = Player.niceName(f);
                File dest = new File(app.videoDir(), stem + "." + lang + ext);
                for (int k = 2; dest.exists(); k++) dest = new File(app.videoDir(), stem + "." + lang + k + ext);
                java.nio.file.Files.write(dest.toPath(), text.getBytes(java.nio.charset.StandardCharsets.UTF_8));
                if (vlang(f).isEmpty()) setVideoLang(f, lang);
                File saved = dest;
                app.post(() -> { Ui.toast(this, "Saved " + saved.getName()); show(); });
            } catch (IOException ex) { app.post(() -> Ui.alert(this, "Could not download it", explain(ex))); }
        });
    }

    private void pickVideoLang(File f) {
        String[] codes = {"it", "de", "hr", "en", "fr", "es", "pt", "nl"};
        Ui.choose(this, "Which language is this video for?", codes, Arrays.asList(codes).indexOf(vlang(f)), i -> { setVideoLang(f, codes[i]); show(); });
    }

    private void setVideoLang(File f, String lang) { app.prefs().edit().putString("vlang_" + f.getName(), lang).apply(); }

    /** What to call a video: the series name for an episode, a cleaned-up name for a film. */
    String vtitle(File f) {
        Shows.Ep e = Player.epOf(f);
        return !e.show.isEmpty() ? e.show : Shows.pretty(Player.videoName(f));
    }

    /** "Season 1 · Episode 3" for an episode, else "". */
    private String vepisode(File f) {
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

    private String showName(List<File> eps) { return vtitle(eps.get(0)); }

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
        View.OnClickListener menu = v -> Ui.choose(this, showName(eps), new String[]{"Open", "Remove this series from the phone…"}, -1, k -> { if (k == 1) remove.run(); else { openShow = key; show(); } });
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

    /** The page of one show: its episodes in order, the one to continue with, which are watched (like the PC's series page). */
    private View showPage(String key) {
        File[] fs = myVideos();
        List<File> eps = fs == null ? null : showGroups(fs).get(key);
        if (eps == null) return null;
        LinearLayout l = Ui.col(this);
        int pad = Ui.dp(this, 12);
        l.setPadding(pad, 0, pad, pad * 2);
        l.addView(backRow("Videos", () -> { openShow = null; show(); }));
        int done = 0;
        for (File f : eps) if (watched(f)) done++;
        LinearLayout hero = Ui.card(this);
        TextView tt = Ui.text(this, showName(eps), 20, Ui.TEXT);
        tt.setTypeface(Ui.bold());
        hero.addView(tt);
        TextView st = Ui.text(this, eps.size() + " episodes · " + done + " watched · " + Math.round(done * 100f / eps.size()) + "%", 13, Ui.DIM);
        st.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 8));
        hero.addView(st);
        hero.addView(Ui.progress(this, done / (float) eps.size()));
        StringBuilder hn = new StringBuilder(eps.size() + " video files, e.g. ");
        for (int i = 0; i < Math.min(3, eps.size()); i++) hn.append(i > 0 ? "; " : "").append(Player.videoName(eps.get(i)));
        hero.addView(Details.block(this, "pseries:" + key, "series", showName(eps), hn.toString(), this::show));
        Ui.add(l, hero, 12);
        queueSrc = eps;
        File nx = nextEpisode(eps);
        float at = app.prefs().getFloat("vpos_" + nx.getName(), 0);
        String what = Player.epOf(nx).label();
        Ui.add(l, Ui.primary(this, done == eps.size() ? "Watch again · " + what : (at > 5 && !watched(nx) ? "Continue · " + what + " at " + Ui.time(at) : "Play · " + what), v -> openVideo(nx)), 12);
        Ui.add(l, Ui.button(this, "☰  Save these episodes as a playlist", v -> { List<String> nm = new ArrayList<>(); for (File f : eps) nm.add(f.getName()); newPlaylist(nm, showName(eps)); }), 12);
        Ui.add(l, Ui.button(this, "Remove this series from the phone…", v -> removeVideos("“" + showName(eps) + "” (" + eps.size() + " videos)", new ArrayList<>(eps), () -> openShow = null)), 12);
        for (File f : eps) Ui.add(l, videoItem(f, true), 8);
        return Ui.scroll(this, l);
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
        l.addView(backRow("Videos", () -> { openList = null; show(); }));
        int done0 = 0;
        for (File f : fs) if (watched(f)) done0++;
        final int done = done0;
        LinearLayout hero = Ui.card(this);
        TextView tt = Ui.text(this, pl.name, 20, Ui.TEXT);
        tt.setTypeface(Ui.bold());
        hero.addView(tt);
        TextView st = Ui.text(this, fs.size() + " videos · " + done + " watched" + (fs.size() < pl.items.size() ? " · " + (pl.items.size() - fs.size()) + " not on the phone any more" : ""), 13, Ui.DIM);
        st.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 8));
        hero.addView(st);
        if (!fs.isEmpty()) hero.addView(Ui.progress(this, done / (float) fs.size()));
        Ui.add(l, hero, 12);
        queueSrc = fs;
        if (fs.isEmpty()) { l.addView(Ui.hint(this, "Nothing in this playlist yet: long-press a video → Add to a playlist.")); }
        else {
            File nx = nextEpisode(fs);
            Ui.add(l, Ui.primary(this, done == fs.size() ? "Play again from the start" : "Play · " + vtitle(nx), v -> openVideo(done == fs.size() ? fs.get(0) : nx)), 12);
        }
        Ui.add(l, Ui.buttons(this, Ui.button(this, "Edit the list", v -> editPlaylist(pl)), Ui.button(this, "Rename", v -> askName("Rename the playlist", pl.name, nm -> { pl.name = nm; Lists.update(pl); show(); })),
                Ui.button(this, "Delete", v -> playlistMenu(pl))), 12);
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
        it.setOnLongClickListener(v -> {
            String[] acts = {done ? "Mark as not watched" : "Mark as watched", "Remove from the phone…", "Set language (now: " + (vlang(f).isEmpty() ? "not set" : vlang(f)) + ")", "Find subtitles on the internet (through the PC)", "Add to a playlist…", "Make subtitles (Whisper on the PC, Groq or Azure)…",
                    streamed ? "Copy to the phone (plays without the PC)" : null};
            if (acts[6] == null) acts = java.util.Arrays.copyOf(acts, 6);
            Ui.choose(this, vtitle(f), acts, -1, w -> {
                if (w == 6) { Stream.keepCopy(this, f); return; }
                if (w == 2) { pickVideoLang(f); return; }
                if (w == 3) { findSubs(f); return; }
                if (w == 4) { addToPlaylist(f); return; }
                if (w == 5) { makeSubs(f); return; }
                if (w == 0) {
                    markWatched(f, !done);
                } else {
                    removeVideos("“" + vtitle(f) + "”", java.util.Collections.singletonList(f), null);
                    return;
                }
                show();
            });
            return true;
        });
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
        LinearLayout l = Ui.col(this);
        int pad = Ui.dp(this, 16);
        l.setPadding(pad, Ui.dp(this, 8), pad, pad);
        WordStore ws = app.store();
        List<Map<String, Object>> pend = ws.pending();
        List<Map<String, Object>> saved = ws.saved();
        int tray = Tray.count();
        todayFeed(l);                                                           // review first: AnkiDroid's cards and the Mining queue, when there are any
        List<View> acts = new ArrayList<>();
        acts.add(Kit.assist(this, "Look up a sentence", "Look up a sentence", true, v -> Lookup.open(this, null)));
        if (!pend.isEmpty()) acts.add(Kit.assist(this, "Send now", "Send the waiting cards to the PC", false, v -> sync()));
        acts.add(Kit.assist(this, "Grammar", "The grammar points, with what you are learning (from the PC)", false, v -> Grammar.page(this)));
        acts.add(Kit.assist(this, "Review", "Lines and words that are due: hear, guess, see the answer", false, v -> Review.open(this)));
        if (app.pc() != null) acts.add(Kit.assist(this, "Next to mine", "Videos and books with many sentences of one new word", false, v -> NextUp.mine(this)));
        acts.add(Kit.assist(this, "Statistics", "This week and Missing words (from the PC) and your words by state", false, v -> PcLists.stats(this)));
        acts.add(Kit.assist(this, "Word states", "Your words by state: Seen, Suggested, Learning, Known, Ignored (the PC's keys 1-4 / x)", false, v -> wordStates()));
        acts.add(Kit.assist(this, "Read a picture", "Read the text in a picture (the PC reads it)", false, v -> scanPicture()));
        if (app.pc() != null) acts.add(Kit.assist(this, "Search lines", "Search the lines of every video and book on the PC", false, v -> PcMedia.search(this, null)));
        Kit.add(l, strip(acts), 12);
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
                l.addView(Ui.hint(this, "Made on the phone, sent to the PC (and Anki) at the next sync."));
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
                    Kit.add(l, Kit.actionCard(this, need.size() + (need.size() == 1 ? " sentence has" : " sentences have") + " no audio on the phone",
                            "Download them from the PC to hear them without a connection.", "Download", v -> {
                        Ui.toast(this, "Downloading …");
                        SentenceAudio.fetchMissing(app.lang(), 200, n -> { if (!isFinishing()) { Ui.toast(this, n + " sentence(s) kept on the phone"); show(); } });
                    }), 8);
                android.widget.EditText q = Ui.input(this, wordFilter, "Search your words");
                q.setInputType(android.text.InputType.TYPE_CLASS_TEXT);
                q.addTextChangedListener(new android.text.TextWatcher() {
                    @Override public void beforeTextChanged(CharSequence c, int a, int b, int d) { }
                    @Override public void onTextChanged(CharSequence c, int a, int b, int d) { }
                    @Override public void afterTextChanged(android.text.Editable e) { wordFilter = e.toString(); fillSaved(l, saved, q); }
                });
                Kit.add(l, q, 8);
                fillSaved(l, saved, null);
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
            st.setSingleLine(true);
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
        if (!any) l.addView(Ui.hint(this, "No word has a state yet."));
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
    private void fillSaved(LinearLayout l, List<Map<String, Object>> saved, android.widget.EditText box) {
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
                LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                cl.leftMargin = Ui.dp(this, 6);
                ends.addView(Kit.textButton(this, "Card", "Make a card", false, open), cl);
            }
            LinearLayout it = wordRow(w, sn, sn.isEmpty() ? null : ends, open);
            it.setTag("saved");
            if (shown > 0) { View line = new View(this); line.setBackgroundColor(Ui.outlineVar()); line.setTag("saved"); l.addView(line, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1)); }
            Kit.add(l, it, 0);
            if (++shown >= 150) break;
        }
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
        Ui.add(lk, Ui.button(this, "Photograph the code", v -> Scan.photo(this, REQ_QR)), 0);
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
        Ui.add(l, g, 0);
        l.addView(Ui.hint(this, "Exchanged: known and looked-up words, waiting cards, where you stopped in videos and books, and the time you spent watching and reading."));

        // ---- look
        l.addView(Ui.section(this, "Look"));
        g = Ui.group(this);
        String cur = app.prefs().getString("theme", "pc");
        Ui.pickRow(g, "Theme", Ui.themeName(cur) + ("dark".equals(Ui.mode(this)) ? " · always dark" : "system".equals(Ui.mode(this)) ? " · follows the phone" : ""), v -> Pickers.theme(this, this::recreate));
        String[] bsK = {"glow", "glass", "pill", "plain"}, bsN = {"Glow", "Glass", "Pill", "Plain ▶"};
        int bsI = Math.max(0, java.util.Arrays.asList(bsK).indexOf(app.prefs().getString("banner_btn", "glow")));
        Ui.pickRow(g, "Banner buttons", bsN[bsI], v -> Ui.choose(this, "Banner buttons (as the PC's)", bsN, bsI, i -> { app.prefs().edit().putString("banner_btn", bsK[i]).apply(); show(); }));
        String[] bfK = {"app", "wide", "narrow"}, bfN = {"The app's font, bold", "WIDE CAPITALS", "NARROW CAPITALS"};
        int bfI = Math.max(0, java.util.Arrays.asList(bfK).indexOf(app.prefs().getString("banner_font", "app")));
        Ui.pickRow(g, "Banner lettering", bfN[bfI], v -> Ui.choose(this, "Banner lettering", bfN, bfI, i -> { app.prefs().edit().putString("banner_font", bfK[i]).apply(); show(); }));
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
        Ui.switchRow(g, "Remind me once a day", "A notification at the time below, on days you have not opened the app yet.", Reminder.on(app.prefs()),
                (b, on) -> { Reminder.enable(this, on); });
        int rm = Reminder.minutes(app.prefs());
        Ui.pickRow(g, "Time", String.format(Locale.getDefault(), "%02d:%02d", rm / 60, rm % 60), v ->
                new android.app.TimePickerDialog(this, (tp, h, mi) -> { app.prefs().edit().putInt("rem_min", h * 60 + mi).apply(); Reminder.schedule(this); show(); },
                        rm / 60, rm % 60, true).show());
        Ui.add(l, g, 0);

        l.addView(Ui.section(this, "Transcription"));
        g = Ui.group(this);
        for (String k : new String[]{"groq", "azure"}) Ui.pickRow(g, Transcribe.name(k), Transcribe.state(k), v -> Transcribe.ask(this, k, this::show));
        if (app.pc() != null) Ui.pickRow(g, "Take the keys from the PC", "the ones of its Transcribe page", v -> Transcribe.fromPc(this, this::show));
        Ui.add(l, g, 0);
        l.addView(Ui.hint(this, "With a key the phone makes subtitles by itself, also with the PC off: Watch → a video without subtitles → Make subtitles. Only the sound is sent. The keys stay on this phone and are left out of backups."));

        l.addView(Ui.section(this, "Backup"));
        g = Ui.group(this);
        Ui.pickRow(g, "Make a backup", "words, details, settings, books, tray", v -> {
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
        l.addView(Ui.hint(this, "Dictionaries are not in it (import them again, a minute or two each); videos stay where they are."));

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
        LinearLayout l = Ui.col(this);
        int pad = Ui.dp(this, 16);
        l.setPadding(pad, Ui.dp(this, 8), pad, pad * 2);
        if (!secs.containsKey(settingsSec)) settingsSec = "";
        if (!settingsSec.isEmpty()) {
            Flow top = new Flow(this, 8);
            top.addView(Kit.textButton(this, "‹ Settings", "Back to the list of settings", false, v -> { settingsSec = ""; show(); }));
            Kit.add(l, top, 8);
            TextView t = Ui.text(this, niceSec(settingsSec), 22, Ui.TEXT);
            t.setTypeface(Ui.bold());
            Kit.add(l, t, 8);
            for (View v : secs.get(settingsSec)) l.addView(v);
            return Ui.scroll(this, l);
        }
        // a search over every setting
        android.widget.EditText find = Ui.input(this, "", "Search the settings");
        find.setSingleLine(true);
        Kit.add(l, find, 8);
        LinearLayout hits = Ui.group(this), page = Ui.col(this);
        hits.setVisibility(View.GONE);
        l.addView(hits);
        l.addView(page);
        LinearLayout whole = l;
        find.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence c, int i, int n, int m) { }
            @Override public void onTextChanged(CharSequence c, int i, int n, int m) { }
            @Override public void afterTextChanged(android.text.Editable e) {
                String q = Finder.plain(e.toString().trim());
                hits.removeAllViews();
                hits.setVisibility(q.isEmpty() ? View.GONE : View.VISIBLE);
                page.setVisibility(q.isEmpty() ? View.VISIBLE : View.GONE);
                if (q.isEmpty()) return;
                for (String[] s : settingNames()) if (Finder.plain(s[0]).contains(q)) Ui.srow(hits, s[0], s[2], null, v -> { settingsSec = s[1]; show(); });
                if (hits.getChildCount() == 0) hits.addView(Ui.hint(MainActivity.this, "No setting is called that."));
            }
        });
        l = page;
        // the PC at a glance, then one row per group
        PcLink pc = app.pc();
        long at = app.store().pulledAt();
        Kit.add(l, Kit.actionCard(this, pc == null ? "Not linked to the PC" : "Linked to the PC",
                pc == null ? "Open “The PC” to paste the link." : (at == 0 ? "Not synced yet" : "Last sync " + Ui.ago(at)),
                pc == null ? "Link" : "Sync", v -> { if (pc == null) { settingsSec = "THE PC"; show(); } else sync(); }));

        // groups named and ordered as on the PC; a section nobody placed still shows, in the last one
        String[][] order = {{"Look and phone", "LOOK", "THE PC", "REMINDER"}, {"Reading, watching and words", "WATCHING AND READING", "TRANSCRIPTION", "DICTIONARIES"},
                {"Cards and sound", "CARDS", "SENTENCE AUDIO"}, {"App and files", "BACKUP", "STORAGE", "GAME CONTROLLER", "THIS APP"}};
        Map<String, String> hints = new java.util.HashMap<>();
        hints.put("LOOK", Ui.themeName(app.prefs().getString("theme", "pc")));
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
            for (String name : names) Ui.pickRow(g, niceSec(name), hints.getOrDefault(name, ""), v -> { settingsSec = name; show(); });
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
                    Ui.dialog(this).setTitle("A new version is ready")
                            .setMessage("Install it now? Your words, books and dictionaries stay.")
                            .setNegativeButton("Later", null)
                            .setPositiveButton("Download and install", (d, w) -> downloadUpdate(f)).show();
                });
            } catch (IOException e) { if (loud) app.post(() -> Ui.alert(this, "Could not check", e.getMessage())); }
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
                    .setMessage(explain(e) + "\n\nIt was tried four times. The browser can fetch the same file: tap GlossaPocket.apk on the page, then open it.")
                    .setPositiveButton("Try again", (d, w) -> downloadUpdate(f)).setNegativeButton("Close", null)
                    .setNeutralButton("Open in the browser", (d, w) -> { try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(Updater.page(f)))); } catch (android.content.ActivityNotFoundException x) { Ui.toast(this, "No browser found"); } }).show(); }); }
        });
    }

    // ================================================================ picking files

    // ================================================================ folders (with subfolders)
    private void pickFolder(int req) {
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
                File link = new File(dir, base + ".vlink");
                for (int k = 2; link.exists(); k++) link = new File(dir, base + " (" + k + ").vlink");
                try {
                    boolean copy = app.prefs().getBoolean("copy_videos", false);
                    if (!copy) {
                        try { getContentResolver().takePersistableUriPermission(it.uri, Intent.FLAG_GRANT_READ_URI_PERMISSION); } catch (RuntimeException ignored) { /* the folder's permission covers it */ }
                        java.nio.file.Files.write(link.toPath(), (it.uri.toString() + "\n" + it.name).getBytes(java.nio.charset.StandardCharsets.UTF_8));
                    } else {
                        link = new File(dir, base + it.name.substring(it.name.lastIndexOf('.')));
                        try (InputStream in = getContentResolver().openInputStream(it.uri); OutputStream out = new FileOutputStream(link)) { byte[] b = new byte[1 << 16]; int n; while (in != null && (n = in.read(b)) > 0) out.write(b, 0, n); }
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

    /** A folder of books (EPUB / text) and its subfolders: each book is read in; the subfolder it was in becomes a tag. */
    private void addBookFolder(Uri tree, boolean remember) {
        String lang = app.lang();
        Ui.toast(this, "Looking through the folder…");
        app.bg(() -> {
            Folders.Result r = Folders.walk(this, tree);
            if (remember) Folders.remember(this, tree, "book", r.rootName);
            java.util.Set<String> seen = Folders.seen(this, "book");
            int added = 0, failed = 0;
            for (Folders.Item it : r.files) {
                String low = it.name.toLowerCase(Locale.ROOT);
                if (!(low.endsWith(".epub") || low.endsWith(".txt"))) continue;
                String id0 = it.uri.toString();
                if (seen.contains(id0)) continue;
                try {
                    String bid = addBookFrom(it.uri, it.name, lang);
                    seen.add(id0);
                    added++;
                    if (it.rel.length > 0) {                                        // the folder it was in is a tag
                        String key = Details.bookKey(bid);
                        Map<String, Object> e = Details.get(key);
                        List<String> tags = com.batchmine.pocket.core.Meta.list(e, "tags");
                        String tg = com.batchmine.pocket.core.Meta.tag(it.rel[0]);
                        if (!tg.isEmpty() && !tags.contains(tg)) { tags.add(tg); Map<String, Object> f = new java.util.LinkedHashMap<>(); f.put("tags", tags); com.batchmine.pocket.core.Meta.update(e, f, System.currentTimeMillis()); Details.put(key, e); }
                    }
                } catch (IOException | RuntimeException e) { failed++; }
            }
            Folders.markSeen(this, "book", seen);
            int a = added, f2 = failed;
            app.post(() -> { Ui.toast(this, a == 0 ? (f2 > 0 ? f2 + " book(s) could not be read" : "Nothing new in “" + r.rootName + "”") : a + " book(s) added from “" + r.rootName + "”" + (f2 > 0 ? " (" + f2 + " could not be read)" : "")); show(); });
        });
    }

    /** Looks again through the folders you added for files that are new. */
    private void rescanFolders(String kind) {
        int n = 0;
        for (String[] f : Folders.saved(this)) if (f[1].equals(kind)) { n++; Uri u = Uri.parse(f[0]); if (kind.equals("video")) addVideoFolder(u, false); else addBookFolder(u, false); }
        if (n == 0) Ui.toast(this, "No folder added yet: “Add a folder” first");
    }

    private void foldersMenu(String kind) {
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
        if (req == REQ_RESTORE && data.getData() != null) { restoreBackup(data.getData()); return; }
        if ((req == REQ_VFOLDER || req == REQ_BFOLDER) && data.getData() != null) {
            Uri tree = data.getData();
            try { getContentResolver().takePersistableUriPermission(tree, Intent.FLAG_GRANT_READ_URI_PERMISSION); } catch (RuntimeException ignored) { /* not persistable: works this once */ }
            if (req == REQ_VFOLDER) addVideoFolder(tree, true); else addBookFolder(tree, true);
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

    /** "Read a picture": a photo or screenshot (a sign, a menu, a page, a game) is read by the PC (tesseract / manga-ocr); the text opens in "Look up a sentence". */
    /** A photo of a page, sign or menu, taken now: the PC reads it. */
    private void snapText() {
        if (app.pc() == null) { Ui.toast(this, "Link the PC first (Settings): it reads the picture"); return; }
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
        boolean epub = low.endsWith(".epub") || type != null && type.startsWith("application/epub");
        if (!epub && !low.endsWith(".txt") && !"text/plain".equals(type)) { Ui.toast(this, "Glossa opens books (EPUB, text) and subtitles"); return; }
        String as = epub && !low.endsWith(".epub") ? name + ".epub" : name, lang = app.lang();
        Ui.toast(this, "Reading the book…");
        app.bg(() -> {
            try {
                String id = addBookFrom(u, as, lang);
                app.post(() -> { show(); startActivity(new Intent(this, Reader.class).putExtra("id", id)); });
            } catch (IOException | RuntimeException e) { app.post(() -> Ui.alert(this, "Could not open the book", String.valueOf(e.getMessage()))); }
        });
    }

    void scanPicture() {
        if (app.pc() == null) { Ui.toast(this, "Link the PC first (Settings): it reads the picture"); return; }
        Intent i = new Intent(Intent.ACTION_GET_CONTENT);
        i.setType("image/*");
        startActivityForResult(Intent.createChooser(i, "A picture with text"), REQ_SCAN);
    }

    private void scanRead(Uri u) {
        PcLink pc = app.pc();
        if (pc == null) return;
        String lang = app.lang();
        Ui.toast(this, "The PC is reading the picture…");
        app.bg(() -> {
            try {
                Map<String, Object> body = new java.util.LinkedHashMap<>();
                body.put("lang", lang); body.put("image", jpegDataUrl(u));
                Map<String, Object> r = pc.post("/api/ocr/image", body, 120000);
                String text = Json.str(r.get("text"), "").trim();
                app.post(() -> {
                    if (text.isEmpty()) Ui.alert(this, "Nothing to read", "The PC found no text in that picture. Try a closer, straighter picture.");
                    else Lookup.open(this, text);
                });
            } catch (IOException | RuntimeException e) {
                app.post(() -> Ui.alert(this, "Could not read the picture", e instanceof IOException ? explain((IOException) e) : String.valueOf(e)));
            }
        });
    }

    private Map<String, File> backupFolders() {
        Map<String, File> m = new java.util.LinkedHashMap<>();
        m.put("words", app.dir("words"));
        m.put("books", app.dir("books"));
        return m;
    }

    private void makeBackup(Uri to) {
        app.bg(() -> {
            try (java.io.OutputStream o = getContentResolver().openOutputStream(to)) {
                int n = com.batchmine.pocket.core.Backup.write(o, app.prefs().getAll(), backupFolders());
                app.post(() -> Ui.alert(this, "Backup saved", n + " files and all settings are in the backup."));
            } catch (IOException | RuntimeException ex) { app.post(() -> Ui.alert(this, "The backup was not saved", ex.toString())); }
        });
    }

    private void restoreBackup(Uri from) {
        app.bg(() -> {
            try (java.io.InputStream in = getContentResolver().openInputStream(from)) {
                com.batchmine.pocket.core.Backup.Result r = com.batchmine.pocket.core.Backup.read(in, backupFolders(), com.batchmine.pocket.core.Backup.names("books"));
                android.content.SharedPreferences.Editor e = app.prefs().edit();
                String link = app.prefs().getString("pc_link", "");
                for (Map.Entry<String, com.batchmine.pocket.core.Backup.Pref> x : r.prefs.entrySet()) {
                    String k = x.getKey();
                    Object v = x.getValue().value;
                    if (k.equals("pc_link") && !link.isEmpty()) continue;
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
                app.post(() -> { Ui.alert(this, "Restored", r.prefs.size() + " settings and " + r.files + " files came back. Close the app and open it again to see everything."); show(); });
            } catch (IOException | RuntimeException ex) { app.post(() -> Ui.alert(this, "Could not restore", ex.toString())); }
        });
    }

    /** Pictures of book pages: sent to the PC (tesseract reads the text), the new book is then copied here. */
    private void photoBook(List<Uri> uris) {
        PcLink pc = app.pc();
        if (pc == null) return;
        String lang = app.lang();
        Ui.toast(this, "Sending " + uris.size() + " picture(s) to the PC to be read…");
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        app.bg(() -> {
            try {
                List<Object> images = new ArrayList<>();
                for (Uri u : uris.subList(0, Math.min(10, uris.size()))) images.add(jpegDataUrl(u));
                Map<String, Object> body = new java.util.LinkedHashMap<>();
                body.put("lang", lang); body.put("images", images);
                Map<String, Object> r = pc.post("/api/reader/photo", body, 300000);
                String key = Json.str(r.get("key"), "");
                if (key.isEmpty()) throw new IOException("The PC could not read the text from the picture");
                Book bk = null;
                for (int tries = 0; tries < 45 && bk == null; tries++) {           // the PC builds the book from the text: a few seconds
                    try { bk = Book.fromJson(pc.get("/api/pocket/book?key=" + key + "&verse=1", 60000)); }
                    catch (IOException e) { if (tries == 44) throw e; try { Thread.sleep(2000); } catch (InterruptedException ie) { return; } }
                }
                bk.id = "pc" + key;
                if (bk.lang.isEmpty()) bk.lang = lang;
                bk.write(new File(app.dir("books"), bk.id + ".json"));
                Book done = bk;
                app.post(() -> { getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); Ui.toast(this, "“" + done.title + "” is in your books"); show(); });
            } catch (IOException | RuntimeException e) {
                app.post(() -> { getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); Ui.alert(this, "Could not read the page", e instanceof IOException ? explain((IOException) e) : String.valueOf(e)); });
            }
        });
    }

    /** A picture as a JPEG data URL, at most 2600 px on the long side (the text stays readable, the upload stays small). */
    private String jpegDataUrl(Uri u) throws IOException {
        android.graphics.BitmapFactory.Options o = new android.graphics.BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        try (InputStream in = getContentResolver().openInputStream(u)) { android.graphics.BitmapFactory.decodeStream(in, null, o); }
        int big = Math.max(o.outWidth, o.outHeight), k = 1;
        while (big / (k * 2) >= 2600) k *= 2;
        o = new android.graphics.BitmapFactory.Options();
        o.inSampleSize = k;
        android.graphics.Bitmap b;
        try (InputStream in = getContentResolver().openInputStream(u)) { b = android.graphics.BitmapFactory.decodeStream(in, null, o); }
        if (b == null) throw new IOException("That is not a picture");
        try {
            int rot = 0;
            try (InputStream in = getContentResolver().openInputStream(u)) {
                int ori = new android.media.ExifInterface(in).getAttributeInt(android.media.ExifInterface.TAG_ORIENTATION, 1);
                rot = ori == 6 ? 90 : ori == 3 ? 180 : ori == 8 ? 270 : 0;
            } catch (IOException | RuntimeException ignored) { }
            if (rot != 0) { android.graphics.Matrix m = new android.graphics.Matrix(); m.postRotate(rot); b = android.graphics.Bitmap.createBitmap(b, 0, 0, b.getWidth(), b.getHeight(), m, true); }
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
                String id = addBookFrom(u, name, lang);
                String title = Book.read(new File(app.dir("books"), id + ".json")).title;
                app.post(() -> { Ui.toast(this, "“" + title + "” added"); show(); });
            } catch (IOException | RuntimeException e) { app.post(() -> Ui.alert(this, "Could not add the book", String.valueOf(e.getMessage()))); }
        });
    }

    /** Reads one EPUB or text file into the books (on a background thread); an EPUB's cover, author, year and description are kept too. Returns the book's id. */
    private String addBookFrom(Uri u, String name, String lang) throws IOException {
        boolean epub = name.toLowerCase(Locale.ROOT).endsWith(".epub");
        Book bk;
        try (InputStream in = getContentResolver().openInputStream(u)) {
            if (in == null) throw new IOException("could not open " + name);
            String stem = name.replaceAll("\\.[^.]+$", "");
            bk = epub ? Book.fromEpub(in, stem) : Book.fromText(Book.decode(readAll(in)), stem);
        }
        if (bk.chapters.isEmpty()) throw new IOException("no text found in " + name);
        bk.id = "ph" + Long.toString(System.currentTimeMillis(), 36) + Integer.toString((int) (Math.random() * 1296), 36);
        if (bk.lang.isEmpty() || !bk.lang.equals(lang)) bk.lang = lang;
        bk.write(new File(app.dir("books"), bk.id + ".json"));
        if (epub) {
            try (InputStream again = getContentResolver().openInputStream(u)) {
                byte[] pic = com.batchmine.pocket.core.EpubCover.extract(again);
                if (pic != null) try (java.io.FileOutputStream fo = new java.io.FileOutputStream(coverFile(bk.id))) { fo.write(pic); }
            } catch (IOException | RuntimeException ignored) { /* no cover: the lettered one is used */ }
            try (InputStream again = getContentResolver().openInputStream(u)) {                  // the author, year and description the book says about itself
                Map<String, String> m = com.batchmine.pocket.core.EpubMeta.read(again);
                Map<String, Object> e = Details.get(Details.bookKey(bk.id));
                if (com.batchmine.pocket.core.Meta.fromEpub(e, m, System.currentTimeMillis())) Details.put(Details.bookKey(bk.id), e);
            } catch (IOException | RuntimeException ignored) { /* no details in the file */ }
        }
        return bk.id;
    }

    private void addVideos(List<Uri> uris) {
        Ui.toast(this, "Copying…");
        app.bg(() -> {
            List<String> names = new ArrayList<>();
            for (Uri u : uris) names.add(nameOf(u).replaceAll("[\\\\/:*?\"<>|]", "_"));
            // Subtitle files picked together with one video get its name (VIDEO.de.srt …), so they always belong to it.
            String video = null;
            int videos = 0;
            for (String n : names) if (Player.isVideo(n)) { video = n; videos++; }
            String stem = videos == 1 ? Player.niceName(new File(video)) : null;
            List<String> used = new ArrayList<>();
            int n = 0;
            try {
                for (int k = 0; k < uris.size(); k++) {
                    String name = names.get(k);
                    if (stem != null && Player.isSub(name) && !name.toLowerCase(Locale.ROOT).startsWith(stem.toLowerCase(Locale.ROOT) + ".")) {
                        String ext = name.substring(name.lastIndexOf('.')).toLowerCase(Locale.ROOT);
                        String tag = Player.guessLang(name);
                        String nn = stem + "." + tag + ext;
                        for (int i = 2; used.contains(nn.toLowerCase(Locale.ROOT)); i++)
                            nn = stem + "." + tag + i + ext;
                        name = nn;
                    }
                    used.add(name.toLowerCase(Locale.ROOT));
                    if (Player.isVideo(name) && !app.prefs().getBoolean("copy_videos", false)) {      // not copied: the app remembers where it is
                        try {
                            getContentResolver().takePersistableUriPermission(uris.get(k), Intent.FLAG_GRANT_READ_URI_PERMISSION);
                            String link = name.replaceAll("\\.[^.]+$", "") + ".vlink";
                            java.nio.file.Files.write(new File(app.videoDir(), link).toPath(), (uris.get(k).toString() + "\n" + name).getBytes(java.nio.charset.StandardCharsets.UTF_8));
                            n++;
                            continue;
                        } catch (SecurityException | IOException ignored) { /* this app of files cannot be linked: copy instead */ }
                    }
                    try (InputStream in = getContentResolver().openInputStream(uris.get(k)); OutputStream out = new FileOutputStream(new File(app.videoDir(), name))) {
                        if (in == null) throw new IOException("could not open " + names.get(k));
                        byte[] buf = new byte[1 << 16];
                        int r;
                        while ((r = in.read(buf)) > 0) out.write(buf, 0, r);
                        n++;
                    }
                }
                int count = n;
                for (String nm : used) if (Player.isVideo(nm)) app.prefs().edit().putString("vlang_" + nm, app.lang()).apply();
                for (int k = 0; k < uris.size(); k++) if (Player.isVideo(names.get(k)) && !app.prefs().getBoolean("copy_videos", false))
                    app.prefs().edit().putString("vlang_" + names.get(k).replaceAll("\\.[^.]+$", "") + ".vlink", app.lang()).apply();
                app.post(() -> { Ui.toast(this, count + " file(s) copied"); show(); });
            } catch (IOException e) { app.post(() -> Ui.alert(this, "Could not copy", String.valueOf(e.getMessage()))); }
        });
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
                app.post(() -> { Ui.dismiss(dlg); getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); Ui.alert(this, "Could not import", String.valueOf(e.getMessage())); });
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
                app.post(() -> { Ui.dismiss(dlg); getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); Ui.alert(this, "Could not import", String.valueOf(e.getMessage())); });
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
