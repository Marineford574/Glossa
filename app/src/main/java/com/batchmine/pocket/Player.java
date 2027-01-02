package com.batchmine.pocket;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.text.method.LinkMovementMethod;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.batchmine.pocket.core.SubLang;
import com.batchmine.pocket.core.Picked;
import com.batchmine.pocket.core.Subs;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Watching a video with its subtitles: tap a word for its card, repeat a line, step between lines. */
public final class Player extends Activity implements Guide.Host, UnderCard.Page {
    private App app;
    private Film video;
    private Snug subText;
    private TextView trText;
    private File file;
    private List<Subs.Cue> main = new ArrayList<>(), second = new ArrayList<>();
    private Colourer col;
    private int shown = -2;
    private final Handler h = new Handler();
    private boolean dragging;
    private double loopUntil = -1, loopFrom = -1;
    private String lang;
    private float speed = 1f;
    private double delay;                                // seconds the subtitles are late (+) or early (-), saved for each video
    /** How the lines are used (the PC's modes): normal, primed, hidden, paused, i1 (subtitles only on i+1 lines), pi1 / punk (pause on i+1 / on new-word lines). */
    private String pmode = "normal";
    private int lastLine = -1;                           // the newest line that has started: the list masks the ones after it
    private boolean wasPlaying = true;
    private int pausedAt = -2;
    private TextView speedLbl, statusText;
    private android.widget.ImageView playIcon, markBtn, fsIcon;
    private Timeline tl, tl2;
    // the portrait look of the new design: slim progress with the times, round buttons, quick switches, the lines as a panel
    private LinearLayout pck, linesHead;
    private TextView tLeft, tRight, speedChip2, pillTr, pillAuto, pillLoop, newInView;
    private android.widget.ImageView playIcon2, tbMenu, tbCc, tbFs;
    private boolean loopOn;
    private int stretchA = -1, stretchB = -1;                  // the lines of a stretch that plays round and round
    private boolean resting;                                   // the quiet between two rounds
    private LinearLayout topBar;
    private boolean hideSub, hideTr, uiOn = true;
    /** What the subtitles show: "both" (the line and its translation), "tl" (only the language you learn), "tr" (only the translation). */
    private String subView = "both";
    private String thirdFn = "mark";                       // what the third quick button does: mark / slow / loop / pi1
    private long lastTouch = System.currentTimeMillis();
    // ---- the portrait layout: video on top, the lines of the subtitles scrolling below (Settings / the ⬒ button)
    private boolean stacked;
    private boolean side;                                // held sideways with the lines in a panel at the right of the picture
    private boolean lines() { return stacked || side; }  // is the list of lines on the screen
    /** How the list of lines looks (the PC's podcast player has the last two): "cards" (the line in a card), "lyrics" (big centred lines, the one
     *  being said largest and kept in the middle), "times" (every line with its time). */
    private String look = "cards";
    private static final String[] LOOKS = {"cards", "lyrics", "times"}, LOOK_NAMES = {"Lines", "Lyrics", "List"};
    private boolean follow = true;                       // the list keeps the line being said in view
    private TextView backTo;                             // "Back to the line" when you scrolled away from it
    private TextView[] lookSeg;
    private View skipB, skipF;
    private TextView cLeft, cRight;                      // the times beside the bar over the picture
    private final List<View> wideOnly = new ArrayList<>();   // buttons there is only room for when the phone is held sideways
    private FrameLayout root, videoBox;
    private LinearLayout ctl, subsBox;
    private android.widget.ListView listView;
    private LineAdapter adapter;
    private int curLine = -1;
    private long userScrolled;                           // when you last scrolled the list yourself (the list then stays put for a while)
    private float listSp = 17;
    private final java.util.Map<Integer, CharSequence> spanCache = new java.util.concurrent.ConcurrentHashMap<>();
    private boolean prime;                               // primed listening (Settings): a line's translation first, then the sound alone, then the text
    private int primeLine = -1;
    private String primePhase = "";                      // "read" (paused, translation) / "listen" (playing, no text) / ""
    private int loopLeft;                                // plays still to come of the line ↺ repeats (0 = until you go on)
    private final java.util.Map<Integer, Integer> unkN = new java.util.concurrent.ConcurrentHashMap<>();   // line → how many words in it you don't know

    static boolean isVideo(String n) {
        n = n.toLowerCase(Locale.ROOT);
        return n.endsWith(".mp4") || n.endsWith(".mkv") || n.endsWith(".webm") || n.endsWith(".m4v") || n.endsWith(".mov") || n.endsWith(".avi") || n.endsWith(".3gp") || n.endsWith(".ts") || n.endsWith(".vlink");
    }

    /** The video's own file name (a link file keeps it on its second line). */
    static String videoName(File f) {
        if (f.getName().toLowerCase(Locale.ROOT).endsWith(".vlink")) {
            try { String[] p = new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8).split("\n"); if (p.length > 1 && !p[1].trim().isEmpty()) return p[1].trim(); }
            catch (IOException ignored) { }
        }
        return App.get().prefs().getString("vname_" + f.getName(), f.getName());       // (another "01.mkv" was here first: this one has a name of its own on the phone)
    }

    /** Where the video is: a copy in the app's folder, or (".vlink") a small file that points to the video where it already is. */
    static Uri videoUri(File f) {
        if (f.getName().toLowerCase(Locale.ROOT).endsWith(".vlink")) {
            try {
                String first = new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8).split("\n")[0].trim();
                String r = Stream.resolve(first);                          // a video on the PC (streamed): the PC's address now
                return Uri.parse(r == null ? "about:blank" : r);
            }
            catch (IOException | RuntimeException e) { App.get().report("Could not read the link " + f.getName(), e); }
        }
        return Uri.fromFile(f);
    }

    /** Show, season and episode of a video: from its name, and where the name says no show, from the folder it was added from (prefs vshow_ / vseason_). */
    static com.batchmine.pocket.core.Shows.Ep epOf(File f) {
        String name = videoName(f);
        com.batchmine.pocket.core.Shows.Ep e = com.batchmine.pocket.core.Shows.of(name);
        android.content.SharedPreferences sp = App.get().prefs();
        String vs = sp.getString("vshow_" + f.getName(), "");
        if (!vs.isEmpty()) {
            e = e.with(vs, sp.getInt("vseason_" + f.getName(), 0));
            if (e.episode < 0) {                                  // "01.mkv", "Episode.mkv": the first number in the name
                java.util.regex.Matcher m = java.util.regex.Pattern.compile("(\\d{1,3})").matcher(name.replaceAll("\\.[^.]+$", ""));
                if (m.find()) e = e.withEpisode(Integer.parseInt(m.group(1)));
            }
        }
        return e;
    }

    static String niceName(File f) { return f.getName().replaceAll("\\.[^.]+$", ""); }

    static boolean isSub(String n) {
        n = n.toLowerCase(Locale.ROOT);
        return n.endsWith(".srt") || n.endsWith(".vtt") || n.endsWith(".ass") || n.endsWith(".ssa");
    }

    /** A language code from a subtitle file name: "x.de.srt", "x.German.ass", "x_eng.srt" -> de / en; else "sub". */
    static String guessLang(String name) { return SubLang.guess(name); }

    /** Subtitle files that belong to a video: its name, then a language tag, then .srt / .vtt / .ass / .ssa. */
    /** The subtitles of V in the language you learn, as the player picks them; null when it has none. */
    static List<Subs.Cue> cuesOf(File v, String lang) {
        List<File> subs = subsOf(v);
        String saved = App.get().prefs().getString("sub_" + v.getName(), "");
        File a = null, plain = null;
        for (File f : subs) {
            String n = f.getName().toLowerCase(Locale.ROOT), stem = n.substring(0, n.lastIndexOf('.'));
            if (f.getName().equals(saved)) { a = f; break; }
            if (a == null && stem.substring(stem.lastIndexOf('.') + 1).equals(lang)) a = f;
            if (plain == null && stem.equals(niceName(v).toLowerCase(Locale.ROOT))) plain = f;
        }
        if (a == null) a = plain != null ? plain : subs.isEmpty() ? null : subs.get(0);
        if (a == null) return null;
        try { return Subs.parse(Subs.decode(Files.readAllBytes(a.toPath()), SubLang.of(a.getName(), lang))); } catch (IOException | RuntimeException e) { return null; }
    }

    static List<File> subsOf(File v) {
        List<File> out = new ArrayList<>();
        String stem = niceName(v).toLowerCase(Locale.ROOT);
        File[] fs = v.getParentFile() == null ? null : v.getParentFile().listFiles();
        if (fs == null) return out;
        java.util.Arrays.sort(fs);
        for (File f : fs) {
            String n = f.getName().toLowerCase(Locale.ROOT);
            if (!isSub(n)) continue;
            String s = n.substring(0, n.lastIndexOf('.'));
            if (s.equals(stem) || s.startsWith(stem + ".")) out.add(f);
        }
        return out;
    }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        app = App.get();
        try { build(); }
        catch (RuntimeException e) {
            app.report("The player could not open " + getIntent().getStringExtra("path"), e);
            Ui.dialog(this).setTitle("Cannot open the video").setMessage(e + "\n\nThe details are saved: Settings → Problem report.")
                    .setPositiveButton("OK", (d, i) -> finish()).setOnCancelListener(d -> finish()).show();
        }
    }

    // ---------------------------------------------------------------- headphones and earbuds: play / pause (one press), next / previous line
    private android.media.session.MediaSession session;
    private int lastState = -1;
    private final android.content.BroadcastReceiver noisy = new android.content.BroadcastReceiver() {
        @Override public void onReceive(android.content.Context c, Intent i) { if (video != null && video.isPlaying()) video.pause(); }     // headphones pulled out
    };

    private void mediaButtons() {
        session = new android.media.session.MediaSession(this, "Glossa player");
        session.setCallback(new android.media.session.MediaSession.Callback() {
            @Override public void onPlay() { if (video != null && !video.isPlaying()) toggle(); }
            @Override public void onPause() { if (video != null && video.isPlaying()) video.pause(); }
            @Override public void onSkipToNext() { if (video != null) action("next"); }
            @Override public void onSkipToPrevious() { if (video != null) action("prev"); }
        });
        session.setActive(true);
        playState(false, 0);
        try { registerReceiver(noisy, new android.content.IntentFilter(android.media.AudioManager.ACTION_AUDIO_BECOMING_NOISY)); } catch (RuntimeException ignored) { }
    }

    /** Tells the phone (and so the headphones) whether the video plays: a press then pauses or plays it. */
    private void playState(boolean playing, int posMs) {
        int st = playing ? android.media.session.PlaybackState.STATE_PLAYING : android.media.session.PlaybackState.STATE_PAUSED;
        if (session == null || st == lastState) return;
        lastState = st;
        session.setPlaybackState(new android.media.session.PlaybackState.Builder()
                .setActions(android.media.session.PlaybackState.ACTION_PLAY | android.media.session.PlaybackState.ACTION_PAUSE | android.media.session.PlaybackState.ACTION_PLAY_PAUSE
                        | android.media.session.PlaybackState.ACTION_SKIP_TO_NEXT | android.media.session.PlaybackState.ACTION_SKIP_TO_PREVIOUS)
                .setState(st, posMs, playing ? speed : 0f).build());
    }

    /** The status bar and the navigation bar stay hidden while you watch; a swipe from the edge shows them for a moment. */
    @SuppressWarnings("deprecation")
    private void immersive() {
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
    }

    @Override public void onWindowFocusChanged(boolean focus) { super.onWindowFocusChanged(focus); if (focus) immersive(); }

    private void build() {
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        immersive();
        mediaButtons();
        file = new File(getIntent().getStringExtra("path"));
        lang = app.lang();
        col = new Colourer(lang);
        col.colours = app.flag("colours", true);
        root = new FrameLayout(this);
        root.setBackgroundColor(0xFF000000);
        video = new Film(this);
        video.exo.kind = isPod() ? Loud.POD : Loud.VIDEO;
        videoBox = new FrameLayout(this);
        videoBox.setBackgroundColor(0xFF000000);
        videoBox.addView(video, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.CENTER));
        root.addView(videoBox, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        listView = new android.widget.ListView(this);
        listView.setDivider(null);
        listView.setVerticalScrollBarEnabled(false);
        listView.setSelector(android.R.color.transparent);
        listView.setOnScrollListener(new android.widget.AbsListView.OnScrollListener() {
            @Override public void onScrollStateChanged(android.widget.AbsListView v, int st) { if (st != SCROLL_STATE_IDLE) { userScrolled = System.currentTimeMillis(); if (glide != null) glide.cancel(); } }
            @Override public void onScroll(android.widget.AbsListView v, int a, int b, int c) { backToSign(); }
        });
        listView.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> { if (b - t != ob - ot) listView.post(this::listPad); });
        adapter = new LineAdapter();
        listView.setAdapter(adapter);
        root.addView(listView, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        look = app.prefs().getString("sub_look", isPod() ? "lyrics" : "cards");
        if (!java.util.Arrays.asList(LOOKS).contains(look)) look = "cards";
        follow = app.prefs().getBoolean("sub_follow", true);
        listSp = app.prefs().getFloat("list_sp", 17f);
        if (isPod()) {                                       // a podcast has no picture: its cover, as on the PC
            ImageView cover = new ImageView(this);
            cover.setScaleType(ImageView.ScaleType.CENTER_CROP);
            cover.setAlpha(0.85f);
            cover.setContentDescription("Cover");
            videoBox.addView(cover, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            if (podShow().equals(HardAudio.SHOW)) { cover.setScaleType(ImageView.ScaleType.CENTER); cover.setImageDrawable(Ui.icon(this, R.drawable.ic_pl_star, 72, 0xFFF5C211).getDrawable()); cover.setColorFilter(0xFFF5C211); }
            else PcPics.into(cover, "podcover:" + podShow());
        }
        video.setOnClickListener(v -> { if (!stacked && !uiOn) setUi(true); else { toggle(); if (!stacked) hint(video.isPlaying() ? "▶" : "❚❚"); } });
        gestures();
        LinearLayout subs = Ui.col(this);
        subsBox = subs;
        subs.setGravity(Gravity.CENTER_HORIZONTAL);
        subs.setPadding(Ui.dp(this, 10), 0, Ui.dp(this, 10), Ui.dp(this, 96));
        float ssp = app.prefs().getFloat("sub_sp", 22f);
        subText = new Snug(this);                                           // as wide as its words, with the black box around each line
        subText.setTypeface(Ui.regular());
        subText.setTextSize(ssp);
        subText.setTextColor(0xFFF4F4F4);                                   // white over the picture, also in a light theme
        subText.setGravity(Gravity.CENTER);
        subText.box(app.prefs().getBoolean("fs_bg", true));   // the black box (Player settings)
        if (!app.prefs().getBoolean("fs_bg", true)) subText.setShadowLayer(6, 0, 0, 0xFF000000);
        subText.setOnTouchListener((v, e) -> {                      // a blurred line: the first tap shows it
            if (e.getActionMasked() == android.view.MotionEvent.ACTION_DOWN && app.prefs().getBoolean(lk("sub_blur"), false) && shown >= 0 && unblurred != shown) {
                unblurred = shown; blurNow(shown); return true;
            }
            if (e.getActionMasked() == android.view.MotionEvent.ACTION_DOWN) held = false;
            if (holdDetector != null) holdDetector.onTouchEvent(e);    // hold a word: a card for it (gestures, 13 Dec 2026)
            return held && e.getActionMasked() == android.view.MotionEvent.ACTION_UP;   // after a hold, the lift does not open the word card too
        });
        subText.setPadding(Ui.dp(this, 10), Ui.dp(this, 4), Ui.dp(this, 10), Ui.dp(this, 4));
        subText.setMovementMethod(LinkMovementMethod.getInstance());
        subText.setHighlightColor(0x553584E4);
        subText.setVisibility(View.GONE);
        trText = Ui.text(this, "", Math.max(12, ssp - 6), 0xFFCCCCCC);
        trText.setGravity(Gravity.CENTER);
        trText.setVisibility(View.GONE);
        trText.setPadding(Ui.dp(this, 10), Ui.dp(this, 2), Ui.dp(this, 10), 0);
        trText.setShadowLayer(4, 0, 0, 0xFF000000);
        subs.addView(subText, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        subs.addView(trText);
        FrameLayout.LayoutParams sp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM);
        root.addView(subs, sp);
        // ---- the top bar: back, the title (series name, "Season 1 · Episode 3" under it), what is switched on, ★ for the line (the PC's title bar)
        topBar = Ui.row(this);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        topBar.setBackground(new android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0xB0000000, 0x00000000}));
        topBar.setPadding(Ui.dp(this, 4), Ui.dp(this, 6), Ui.dp(this, 4), Ui.dp(this, 22));
        android.widget.ImageView backIc = barIcon(R.drawable.ic_pl_back, "Back");
        backIc.setOnClickListener(v -> finish());
        topBar.addView(backIc, new LinearLayout.LayoutParams(Ui.dp(this, 44), Ui.dp(this, 44)));
        LinearLayout tcol = Ui.col(this);
        com.batchmine.pocket.core.Shows.Ep ep = epOf(file);
        TextView ttl = Ui.text(this, !ep.show.isEmpty() ? ep.show : com.batchmine.pocket.core.Shows.pretty(videoName(file)), 16, 0xFFFFFFFF);
        ttl.setTypeface(Ui.medium());
        ttl.setSingleLine(true); ttl.setEllipsize(android.text.TextUtils.TruncateAt.END);
        ttl.setShadowLayer(3, 0, 1, 0xFF000000);
        tcol.addView(ttl);
        if (ep.episode >= 0) { TextView es = Ui.text(this, ep.longLabel(), 12, 0xFFDDDDDD); es.setSingleLine(true); es.setEllipsize(android.text.TextUtils.TruncateAt.END); es.setShadowLayer(3, 0, 1, 0xFF000000); tcol.addView(es); }
        topBar.addView(tcol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        statusText = Ui.pill(this, "", 0xFFFFFFFF, 0x66000000);
        statusText.setVisibility(View.GONE);
        statusText.setOnClickListener(v -> { if (stretchA >= 0) { loopUntil = -1; endStretch(); } else if (picks != null && !picks.chip().isEmpty()) openPicks(); });
        topBar.addView(statusText);
        LinearLayout.LayoutParams swl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        swl.rightMargin = Ui.dp(this, 4);
        topBar.addView(Stopwatch.chip(this, "watch", 0xFFFFFFFF, 0x66000000), swl);
        markBtn = barIcon(R.drawable.ic_pl_star_o, "Mark the line for a card");
        markBtn.setOnClickListener(v -> action("mark"));
        topBar.addView(markBtn, new LinearLayout.LayoutParams(Ui.dp(this, 44), Ui.dp(this, 44)));
        tbCc = barIcon(R.drawable.ic_pl_cc, "Subtitles");
        tbCc.setOnClickListener(v -> action("subs"));
        tbMenu = barIcon(R.drawable.ic_pl_menu, "Menu");
        tbMenu.setOnClickListener(v -> action("menu"));
        tbFs = barIcon(R.drawable.ic_pl_fs, "Turn the picture");
        tbFs.setOnClickListener(v -> action("rotate"));
        for (android.widget.ImageView ic : new android.widget.ImageView[]{tbCc, tbMenu, tbFs}) { ic.setVisibility(View.GONE); topBar.addView(ic, new LinearLayout.LayoutParams(Ui.dp(this, 44), Ui.dp(this, 44))); }
        root.addView(topBar, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP));
        // ---- the controls: one row of the PC's icons above the timeline strip (uosc)
        ctl = Ui.col(this);
        LinearLayout br = Ui.row(this);
        br.setGravity(Gravity.CENTER_VERTICAL);
        br.setPadding(Ui.dp(this, 4), 0, Ui.dp(this, 4), Ui.dp(this, 2));
        int[] ics = {R.drawable.ic_pl_menu, R.drawable.ic_pl_cc, 0, R.drawable.ic_pl_rew, R.drawable.ic_pl_prev, R.drawable.ic_pl_play, R.drawable.ic_pl_next, R.drawable.ic_pl_ffw, R.drawable.ic_pl_replay,
                R.drawable.ic_mn_side, R.drawable.ic_mn_lock, R.drawable.ic_pl_fs};
        String[] acts = {"menu", "subs", "speed", "back", "prev", "play", "next", "on", "repeat", "side", "lock", "rotate"};
        String[] descr = {"Menu", "Subtitles", "Speed", "Some seconds back", "Previous line", "Play / pause", "Next line", "Some seconds on", "Say this line again", "The lines beside the picture", "Lock the screen", "Turn the picture"};
        java.util.List<String> wide = java.util.Arrays.asList("back", "on", "side", "lock");
        for (int k = 0; k < acts.length; k++) {
            final String act = acts[k];
            View bb;
            if (ics[k] == 0) {
                speedLbl = Ui.text(this, "1×", 14, 0xFFFFFFFF);
                speedLbl.setGravity(Gravity.CENTER);
                speedLbl.setTypeface(Ui.bold());
                speedLbl.setShadowLayer(2, 0, 0, 0xFF000000);
                bb = speedLbl;
            } else {
                android.widget.ImageView iv = Ui.icon(this, ics[k], 24, k == 5 ? Ui.ON_ACC : 0xFFFFFFFF);
                iv.setPadding(Ui.dp(this, 9), Ui.dp(this, 9), Ui.dp(this, 9), Ui.dp(this, 9));
                if (k == 5) { playIcon = iv; iv.setBackground(Ui.press(Ui.ACCENT, 0, Ui.dp(this, 99))); }
                else if (k == 11) fsIcon = iv;
                bb = iv;
            }
            if (k != 5) bb.setBackground(Ui.press(0x00000000, 0x00000000, Ui.dp(this, 99)));
            bb.setContentDescription(descr[k]);
            bb.setOnClickListener(v -> action(act));
            if (k == 1) {                                        // the subtitle button with the number of subtitle files on it (the PC's badge)
                FrameLayout fl = new FrameLayout(this);
                fl.addView(bb);
                int n = subsOf(file).size();
                if (n > 0) {
                    TextView bd = Ui.text(this, String.valueOf(n), 9, 0xFF000000);
                    bd.setGravity(Gravity.CENTER);
                    bd.setTypeface(Ui.bold());
                    bd.setBackground(Ui.round(0xFFFFFFFF, Ui.dp(this, 99)));
                    fl.addView(bd, new FrameLayout.LayoutParams(Ui.dp(this, 15), Ui.dp(this, 15), Gravity.CENTER));
                    bd.setTranslationX(Ui.dp(this, 11)); bd.setTranslationY(Ui.dp(this, 9));
                }
                br.addView(fl, new LinearLayout.LayoutParams(0, Ui.dp(this, 44), 1f));
            } else if (k == 5) {                                 // the play button stays a circle whatever the width
                FrameLayout pf = new FrameLayout(this);
                pf.addView(bb, new FrameLayout.LayoutParams(Ui.dp(this, 50), Ui.dp(this, 50), Gravity.CENTER));
                br.addView(pf, new LinearLayout.LayoutParams(0, Ui.dp(this, 52), 1.25f));
            } else br.addView(bb, new LinearLayout.LayoutParams(0, Ui.dp(this, 46), 1f));
            if (wide.contains(act)) wideOnly.add(bb);
            if ("back".equals(act)) skipB = bb; else if ("on".equals(act)) skipF = bb;
        }
        tl = new Timeline(this).slim(ms -> { if (tl != null && tl.dragging()) timesText(ms); }).over();
        tl.onSeek(ms -> { dragging = false; unhear(); video.seekTo(ms); shown = -2; primeLine = -1; primePhase = ""; loopUntil = -1; }, () -> dragging = true);
        tl.onScrub(this::scrub);
        LinearLayout tr0 = Ui.row(this);                         // the time, the bar, the time left; the buttons under it
        tr0.setGravity(Gravity.CENTER_VERTICAL);
        tr0.setPadding(Ui.dp(this, 14), 0, Ui.dp(this, 14), 0);
        cLeft = Ui.text(this, "0:00", 12.5f, 0xFFFFFFFF);
        cRight = Ui.text(this, "\u22120:00", 12.5f, 0xFFDDDDDD);
        cLeft.setShadowLayer(3, 0, 1, 0xFF000000); cRight.setShadowLayer(3, 0, 1, 0xFF000000);
        cLeft.setMinWidth(Ui.dp(this, 44)); cRight.setMinWidth(Ui.dp(this, 48));
        cRight.setGravity(Gravity.END);
        tr0.addView(cLeft);
        tr0.addView(tl, new LinearLayout.LayoutParams(0, Ui.dp(this, 36), 1f));
        tr0.addView(cRight);
        ctl.addView(tr0);
        ctl.addView(br);
        ctl.addView(new View(this), new LinearLayout.LayoutParams(1, Ui.dp(this, 6)));
        prev = new ImageView(this);
        prev.setScaleType(ImageView.ScaleType.CENTER_CROP);
        prev.setBackground(Ui.round(0xFF000000, Ui.dp(this, 8)));
        prev.setClipToOutline(true);
        prev.setVisibility(View.GONE);
        buildPocketControls();
        root.addView(ctl, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM));
        backTo = Ui.pill(this, "Back to the line", Ui.ON_ACC, Ui.ACCENT);
        backTo.setTextSize(13.5f);
        backTo.setTypeface(Ui.medium());
        backTo.setPadding(Ui.dp(this, 18), Ui.dp(this, 10), Ui.dp(this, 18), Ui.dp(this, 10));
        backTo.setElevation(Ui.dp(this, 4));
        backTo.setVisibility(View.GONE);
        backTo.setOnClickListener(v -> { userScrolled = 0; backTo.setVisibility(View.GONE); toLine(true); });
        FrameLayout.LayoutParams bt = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        bt.bottomMargin = Ui.dp(this, 24);
        root.addView(backTo, bt);
        root.addView(prev, new FrameLayout.LayoutParams(Ui.dp(this, 176), Ui.dp(this, 99), Gravity.BOTTOM | Gravity.START));
        pck.addOnLayoutChangeListener((vw, l, t, r, b, ol, ot, orr, ob) -> {
            if (!stacked) return;
            FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) listView.getLayoutParams();
            if (lp.topMargin != b) { lp.topMargin = b; listView.setLayoutParams(lp); }
        });
        // the subtitles sit just above the controls, whatever the height of those is (taller on a phone held upright)
        ctl.addOnLayoutChangeListener((vw, l, t, r, b, ol, ot, orr, ob) -> {
            if (!uiOn && !stacked) return;
            if (stacked) return;
            int want = (b - t) + Ui.dp(this, 6);
            if (subs.getPaddingBottom() != want) subs.setPadding(subs.getPaddingLeft(), 0, subs.getPaddingRight(), want);
        });

        setContentView(root);
        thirdFn = app.prefs().getString("third_fn", "mark");
        arrange();
        delay = app.prefs().getFloat("delay_" + file.getName(), 0f);
        speed = Speeds.get(file, app.lang());
        pmode = app.prefs().getString(lk("pmode"), app.prefs().getString("pmode", app.prefs().getBoolean("prime", false) ? "primed" : "normal"));
        prime = "primed".equals(pmode);
        subView = app.prefs().getString(lk("subview"), "both");
        applySubView();
        speedLbl.setText(speedLabel(speed)); if (speedChip2 != null) speedChip2.setText(speedLabel(speed));
        loadSubs();
        nameOf("");
        picks = new Picks(this, root, col, lang, file.getName(), Vids.forPc(file), forPicks());
        if ("cinema".equals(layout())) setRequestedOrientation(android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);                                                    // the series' character names, asked of the PC once
        double go = getIntent().getDoubleExtra("at", -1);                    // from Home → Review: this line
        int at = (int) (app.prefs().getFloat("vpos_" + file.getName(), 0) * 1000);
        float known = app.prefs().getFloat("vdur_" + file.getName(), 0) * 1000;
        boolean on = at > 5000 && (known <= 0 || at < known - 8000);
        video.exo.onReady = () -> {
            if (converting) app.prefs().edit().putBoolean("vconv_" + Convert.pcId(file), true).apply();       // so that is how it plays from now on
            applySpeed();
            boolean fresh = go < 0 && at <= 5000 && !app.prefs().getBoolean("vdone_" + file.getName(), false);
            if (!opened && go < 0 && on && video.getDuration() > 0 && at >= video.getDuration() - 8000) video.seekTo(0);       // it was seen to the end
            opened = true;
            getIntent().removeExtra("at");
            if (fresh && !warmAsked && !main.isEmpty() && !Study.mode("warmup").equals("off")) {      // a new episode: the warm-up first (8 Dec 2026)
                warmAsked = true;
                Study.warmup(this, lang, col, main, niceTitle(), this::hearLine, () -> { if (!Ui.gone(this) && video != null) { video.seekTo(0); video.start(); } });
                h.removeCallbacksAndMessages(null);
                tick();
                return;
            }
            if (Tv.on()) sendToTv(null); else video.start();                  // the TV is on already: the next episode goes there too
            h.removeCallbacksAndMessages(null);
            tick();
        };
        queue = getIntent().getStringArrayExtra("queue");
        video.exo.onEnd = this::finishVideo;
        if (Tv.on(file.getPath())) onTheTv();                                // it plays there: this window is its remote control again
        video.exo.onFail = this::failed;
        video.exo.onDeaf = this::cannot;
        video.open(Convert.playUri(file, app.lang()), go >= 0 ? (int) (Math.max(0, go - 1.5) * 1000) : on ? at - 2000 : 0, app.lang(), soundOf(file));
    }

    private boolean opened;                                  // it has played in this window: the place is the player's own from then on

    /** The PC converts it from here on, when it is the PC's file and the PC can. */
    private boolean convert() {
        String pcId = Convert.pcId(file);
        if (pcId == null || converting || Convert.wanted(file) != 0 || !app.prefs().getString("vpod_" + file.getName(), "").isEmpty() || !app.prefs().contains("vinfo_" + pcId)) return false;
        converting = true;
        Ui.toast(this, "The phone cannot play this format: the PC converts it…");
        video.open(Convert.stream(pcId, 1080, app.lang()), video.getCurrentPosition(), app.lang(), soundOf(file));
        return true;
    }

    /** Its picture or its sound is of a kind that this phone has no decoder for (WHAT: "video" or "audio"). */
    private void cannot(String what, String kind) {
        if (isFinishing() || convert()) return;
        String k = Exo.kindName(kind);
        Ui.alert(this, "audio".equals(what) ? "No sound" : "No picture", "This phone cannot play the " + ("audio".equals(what) ? "sound" : "picture") + " of this video" + (k.isEmpty() ? "" : " (" + k + ")")
                + ". Play it from the PC, or copy it again in a smaller size: the PC then converts it.");
    }

    private void failed(androidx.media3.common.PlaybackException e) {
        if (isFinishing()) return;
        boolean stream = Stream.isStream(file), away = Exo.away(e);
        if (!away && convert()) return;                      // the phone cannot read it after all
        app.report("Player: " + e.getErrorCodeName(), e);
        if (stream) {
            Ui.dialog(this).setTitle(away ? "The PC does not answer" : "Cannot play this from the PC")
                    .setMessage(away ? "Is the PC on, with Glossa running and Phone access switched on, and can the phone reach it (same Wi-Fi or Tailscale)? Your place is kept."
                            : "The phone cannot read its format. With the newest Glossa on the PC such videos are converted.")
                    .setPositiveButton("Try again", (d, i) -> { if (video != null) video.start(); }).setNegativeButton("Close", null).show();
            return;
        }
        Ui.alert(this, "Cannot play this video", "The phone could not play " + file.getName() + (file.getName().endsWith(".vlink") ? " (if you moved or deleted the video, add it again)" : "") + ". MP4 (H.264) works everywhere; other formats depend on the phone.");
    }

    private boolean converting;                              // the PC converts it because the phone could not play it

    /** The sound track chosen for the show of F (-1: the one in the language you learn). */
    static int soundOf(File f) {
        String sh = epOf(f).show;
        return App.get().prefs().getInt("atrk_" + (sh.isEmpty() ? f.getName() : com.batchmine.pocket.core.Shows.key(sh)), -1);
    }

    private void soundMenu() {
        List<Exo.Sound> ls = video.exo.sounds();
        String[] names = new String[ls.size() + 1];
        names[0] = "The one in the language I learn";
        for (int k = 0; k < ls.size(); k++) {
            Exo.Sound t = ls.get(k);
            String n = Tracks.name(t.lang, k);
            names[k + 1] = (k + 1) + ": " + n + (t.label.isEmpty() || t.label.equalsIgnoreCase(n) ? "" : " · " + t.label) + (t.plays ? "" : " (this phone cannot play " + Exo.kindName(t.kind) + ")");
        }
        Ui.choose(this, "Sound track (for the whole series)", names, soundOf(file) + 1, k -> {
            app.prefs().edit().putInt("atrk_" + (showKey().isEmpty() ? file.getName() : showKey()), k - 1).apply();
            video.exo.sound(k - 1);
            if (video.onTv()) sendToTv(null);
        });
    }

    private int panelColor() { return Ui.mix(Ui.BG, Ui.CARD, 0.6f); }

    private String left(int ms, int dur) { return "\u2212" + Ui.time(Math.max(0, dur - ms) / 1000.0); }

    private void timesText(int ms) {
        if (tLeft == null) return;
        int dur = Math.max(1, video.getDuration());
        String a = Ui.time(ms / 1000.0), b = left(ms, dur);
        if (a.contentEquals(tLeft.getText()) && b.contentEquals(tRight.getText())) return;      // (a new text lays the whole screen out again: once a second, not at every tick)
        tLeft.setText(a);
        tRight.setText(b);
        if (cLeft != null) { cLeft.setText(tLeft.getText()); cRight.setText(tRight.getText()); }
    }

    private android.widget.ImageView roundBtn(int res, String what, int size, int bg, int fg, Runnable r) {
        android.widget.ImageView iv = Ui.icon(this, res, size >= 60 ? 28 : 22, fg);
        int pad = Ui.dp(this, size >= 60 ? 17 : 13);
        iv.setPadding(pad, pad, pad, pad);
        iv.setBackground(Ui.press(bg, 0, Ui.dp(this, 99)));
        iv.setContentDescription(what);
        iv.setOnClickListener(v -> r.run());
        return iv;
    }

    private TextView quickPill(String label, Runnable tap, Runnable hold) {
        TextView t = Ui.text(this, label, 13, Ui.TEXT);
        t.setGravity(Gravity.CENTER);
        t.setTypeface(Ui.medium());
        t.setOnClickListener(v -> tap.run());
        if (hold != null) t.setOnLongClickListener(v -> { hold.run(); return true; });
        return t;
    }

    /** The three quick switches look on or off like the new design's: soft accent when on, plain when off. */
    private void applySubView() { hideSub = "tr".equals(subView); hideTr = "tl".equals(subView); }

    private void setSubView(String v) {
        subView = v;
        app.prefs().edit().putString(lk("subview"), v).apply();
        applySubView();
        shown = -2;
        if (adapter != null) adapter.notifyDataSetChanged();
        pillsUpdate();
    }

    private static final String[] SHOW_KEYS = {"both", "tl", "tr"}, SHOW_NAMES = {"Both", "Text", "Translation"};

    private void subViewMenu() {
        Ui.choose(this, "What the lines show", new String[]{"Text and translation", "Text only\nThe language you learn", "Translation only"},
                java.util.Arrays.asList(SHOW_KEYS).indexOf(subView), w -> setSubView(SHOW_KEYS[w]));
    }

    private static final String[] THIRD_KEYS = {"mark", "slow", "loop", "pi1"};
    private static final String[] THIRD_NAMES = {"★ Mark line", "Slow down", "Loop line", "Stop at i+1"};
    private static final String[] THIRD_HINTS = {"Keeps the line for a card (Home → Review)", "Toggles between normal speed and a slower one (Settings: 0,85× by default)", "Say the line again and again until you go on", "Pauses at the end of every line with exactly one new word"};

    private void thirdTap() {
        switch (thirdFn) {
            case "slow": { float to = Math.abs(speed - 1f) < 0.01f ? app.prefs().getFloat("slow_to", 0.85f) : 1f; setSpeed(to); break; }
            case "loop":
                if (loopOn && loopUntil > 0) { loopOn = false; loopUntil = -1; }
                else { action("repeat"); loopOn = loopUntil > 0; if (loopOn) loopLeft = 0; }
                break;
            case "pi1": setMode("pi1".equals(pmode) ? "normal" : "pi1"); break;
            default: action("mark");
        }
        pillsUpdate();
    }

    private void thirdPick() {
        String[] n = new String[THIRD_KEYS.length];
        for (int i = 0; i < n.length; i++) n[i] = THIRD_NAMES[i] + "\n" + THIRD_HINTS[i];
        Ui.choose(this, "What the third button does", n, java.util.Arrays.asList(THIRD_KEYS).indexOf(thirdFn), i -> {
            thirdFn = THIRD_KEYS[i]; app.prefs().edit().putString("third_fn", thirdFn).apply(); pillsUpdate(); arrange(); });
    }

    private void pillsUpdate() {
        if (pillTr == null) return;
        int onBg = Ui.mix(Ui.BG, Ui.ACCENT, 0.28f);
        TextView[] ps = {pillTr, pillAuto, pillLoop};
        pillTr.setText(SHOW_NAMES[Math.max(0, java.util.Arrays.asList(SHOW_KEYS).indexOf(subView))] + " ▾");
        pillAuto.setText(("normal".equals(pmode) ? "Normal" : "primed".equals(pmode) ? "Primed" : "hidden".equals(pmode) ? "Hidden" : "paused".equals(pmode) ? "When paused" : "i1".equals(pmode) ? "Only i+1"
                : "pi1".equals(pmode) ? "Stops at i+1" : "punk".equals(pmode) ? "Stops at new" : "Every line") + " ▾");
        boolean slow = Math.abs(speed - 1f) > 0.01f;
        boolean marked = !main.isEmpty() && Marks.isMarked(file.getName(), main.get(Math.max(0, Math.min(main.size() - 1, curLine < 0 ? Math.max(0, lastLine) : curLine))).start);
        switch (thirdFn) {
            case "slow": pillLoop.setText(slow ? "Slow " + speedLabel(speed) : "Slow down"); break;
            case "loop": pillLoop.setText("Loop line"); break;
            case "pi1": pillLoop.setText("Stop at i+1"); break;
            default: pillLoop.setText(marked ? "★ Marked" : "☆ Mark line");
        }
        boolean[] on = {!"both".equals(subView), !"normal".equals(pmode),
            "slow".equals(thirdFn) ? slow : "loop".equals(thirdFn) ? loopOn && loopUntil > 0 : "pi1".equals(thirdFn) ? "pi1".equals(pmode) : marked};
        for (int i = 0; i < 3; i++) {
            ps[i].setBackground(Ui.round(on[i] ? onBg : Ui.CARD, Ui.dp(this, 12)));
            ps[i].setTextColor(on[i] ? Ui.mix(Ui.TEXT, Ui.ACCENT, 0.55f) : Ui.mix(Ui.TEXT, Ui.BG, 0.2f));
        }
    }

    /** The portrait controls of the new design: the thin progress bar with both times, five round buttons (the big one blue), three switches,
     *  and the head of the lines panel. Every feature of the old row is still there: ⋮ (menu), CC and the turn button are in the top bar. */
    private void buildPocketControls() {
        pck = Ui.col(this);
        pck.setBackgroundColor(Ui.BG);
        pck.setPadding(0, Ui.dp(this, 6), 0, 0);   // no side padding: the lines header runs edge to edge, the rows above get side margins below
        tl2 = new Timeline(this).slim(ms -> { if (tl2 != null && tl2.dragging()) timesText(ms); });
        tl2.onSeek(ms -> { dragging = false; unhear(); video.seekTo(ms); shown = -2; primeLine = -1; primePhase = ""; loopUntil = -1; }, () -> dragging = true);
        tl2.onScrub(this::scrub);
        pck.addView(tl2, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 28)));
        LinearLayout times = Ui.row(this);
        tLeft = Ui.text(this, "0:00", 12, Ui.DIM);
        tRight = Ui.text(this, "\u22120:00", 12, Ui.DIM);
        times.addView(tLeft, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        times.addView(tRight);
        pck.addView(times);
        LinearLayout br = Ui.row(this);
        br.setGravity(Gravity.CENTER);
        br.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 6));
        int soft = Ui.mix(Ui.BG, Ui.TEXT, 0.09f);
        LinearLayout.LayoutParams sm = new LinearLayout.LayoutParams(Ui.dp(this, 48), Ui.dp(this, 48));
        sm.leftMargin = sm.rightMargin = Ui.dp(this, 7);
        LinearLayout.LayoutParams big = new LinearLayout.LayoutParams(Ui.dp(this, 64), Ui.dp(this, 64));
        big.leftMargin = big.rightMargin = Ui.dp(this, 7);
        br.addView(roundBtn(R.drawable.ic_pl_prev, "Previous line", 48, soft, Ui.TEXT, () -> action("prev")), sm);
        br.addView(roundBtn(R.drawable.ic_pl_replay, "Say this line again", 48, soft, Ui.TEXT, () -> action("repeat")), sm);
        playIcon2 = roundBtn(R.drawable.ic_pl_play, "Play / pause", 64, Ui.ACCENT, Ui.ON_ACC, () -> action("play"));
        br.addView(playIcon2, big);
        br.addView(roundBtn(R.drawable.ic_pl_next, "Next line", 48, soft, Ui.TEXT, () -> action("next")), sm);
        speedChip2 = Ui.text(this, "1×", 13, Ui.TEXT);
        speedChip2.setGravity(Gravity.CENTER);
        speedChip2.setTypeface(Ui.bold());
        speedChip2.setBackground(Ui.press(soft, 0, Ui.dp(this, 99)));
        speedChip2.setContentDescription("Speed");
        speedChip2.setOnClickListener(v -> action("speed"));
        br.addView(speedChip2, sm);
        pck.addView(br);
        studyBar = Ui.row(this);                                     // Line study (8 Dec 2026): Again / Slower / Card / Next under the controls
        studyBar.setPadding(Ui.dp(this, 12), 0, Ui.dp(this, 12), Ui.dp(this, 8));
        String[][] sb = {{"Again", "repeat"}, {"Slower", "slower"}, {"Card", "card"}, {"Next", "play"}};
        for (String[] x : sb) {
            TextView b = Ui.text(this, x[0], 14, "Next".equals(x[0]) ? Ui.ON_ACC : Ui.TEXT);
            b.setGravity(Gravity.CENTER);
            b.setBackground(Ui.press("Next".equals(x[0]) ? Ui.ACCENT : soft, 0, Ui.dp(this, 12)));
            b.setOnClickListener(v -> studyAct(x[1]));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, Ui.dp(this, 44), 1f);
            lp.leftMargin = lp.rightMargin = Ui.dp(this, 4);
            studyBar.addView(b, lp);
        }
        studyBar.setVisibility("line".equals(layout()) ? View.VISIBLE : View.GONE);
        pck.addView(studyBar);
        hideable.add(tl2); hideable.add(times); hideable.add(br);
        LinearLayout pills = Ui.row(this);
        pills.setPadding(0, Ui.dp(this, 2), 0, Ui.dp(this, 10));
        pillTr = quickPill("Both ▾", this::subViewMenu, null);
        pillAuto = quickPill("Normal ▾", this::modeMenu, null);
        pillLoop = quickPill("☆ Mark line", this::thirdTap, this::thirdPick);
        TextView[] ps = {pillTr, pillAuto, pillLoop};
        for (int i = 0; i < 3; i++) {
            Ui.oneLine(ps[i]);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, Ui.dp(this, 44), 1f);
            if (i > 0) lp.leftMargin = Ui.dp(this, 8);
            pills.addView(ps[i], lp);
        }
        pck.addView(pills);
        hideable.add(pills);
        pck.addOnLayoutChangeListener((v, l0, t0, r0, b0, ol, ot, or, ob) -> {     // the lines move up when the controls go (and down when they come)
            if (!stacked || b0 - t0 == ob - ot) return;
            FrameLayout.LayoutParams ll = (FrameLayout.LayoutParams) listView.getLayoutParams();
            int want = ((FrameLayout.LayoutParams) pck.getLayoutParams()).topMargin + (b0 - t0);
            if (ll.topMargin != want) { ll.topMargin = want; listView.setLayoutParams(ll); }
        });
        linesHead = Ui.row(this);
        linesHead.setGravity(Gravity.CENTER_VERTICAL);
        android.graphics.drawable.GradientDrawable topRound = Ui.round(panelColor(), 0);
        float rr = Ui.dp(this, 20);
        topRound.setCornerRadii(new float[]{rr, rr, rr, rr, 0, 0, 0, 0});
        linesHead.setBackground(topRound);
        linesHead.setPadding(Ui.dp(this, 16), Ui.dp(this, 14), Ui.dp(this, 16), Ui.dp(this, 6));
        linesHead.setPadding(Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 14), Ui.dp(this, 6));
        LinearLayout seg = Menu.segments(this, LOOK_NAMES, java.util.Arrays.asList(LOOKS).indexOf(look), k -> setLook(LOOKS[k]));
        lookSeg = (TextView[]) seg.getTag();
        linesHead.addView(seg, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        newInView = Ui.text(this, "", 12, Ui.DIM);
        newInView.setPadding(Ui.dp(this, 12), 0, 0, 0);
        linesHead.addView(newInView);
        LinearLayout.LayoutParams hl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        for (int i = 0; i < pck.getChildCount(); i++) {
            LinearLayout.LayoutParams cp = (LinearLayout.LayoutParams) pck.getChildAt(i).getLayoutParams();
            cp.leftMargin = cp.rightMargin = Ui.dp(this, 16);
        }
        pck.addView(linesHead, hl);
        FrameLayout.LayoutParams fl = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP);
        root.addView(pck, fl);
        pck.setVisibility(View.GONE);
        pillsUpdate();
    }

    /** "3 new words in view": the words you don't know in the lines around the one being said. */
    private void newWordsText() {
        if (newInView == null || !lines()) return;
        int n = 0, from = Math.max(0, curLine - 1), to = Math.min(main.size() - 1, curLine + 4);
        for (int i = from; i <= to; i++) { Integer u = unkN.get(i); if (u != null) n += u; }
        newInView.setText(unkN.isEmpty() ? "" : n + (n == 1 ? " new word" : " new words"));
    }

    private void loadSubs() {
        List<File> subs = subsOf(file);
        main.clear();
        second.clear();
        if (subs.isEmpty()) { Ui.toast(this, "No subtitle file next to this video (use CC to see which)"); return; }
        File a = null, t = null;
        String saved = app.prefs().getString("sub_" + file.getName(), "");
        for (File f : subs) {
            String n = f.getName().toLowerCase(Locale.ROOT);
            String tag = n.substring(0, n.lastIndexOf('.'));
            tag = tag.substring(tag.lastIndexOf('.') + 1);
            if (!saved.isEmpty()) { if (f.getName().equals(saved)) a = f; continue; }
            if (a == null && tag.equals(lang)) a = f;
            else if (t == null && (tag.equals("en") && !lang.equals("en"))) t = f;
        }
        if (a == null) a = subs.get(0);
        if (t == null && saved.isEmpty() && subs.size() > 1) for (File f : subs) if (!f.equals(a)) { t = f; break; }
        String secName = app.prefs().getString("sub2_" + file.getName(), null);
        if (secName != null) { t = null; for (File f : subs) if (f.getName().equals(secName)) t = f; }
        main = read(a, lang);
        mainFile = a;
        second = t == null ? new ArrayList<>() : read(t, "");
        secondFile = t;
        spanCache.clear();
        if (adapter != null) { arrange(); }
    }

    /** LANG: the language it is in when its name does not say ("": not known). */
    private List<Subs.Cue> read(File f, String lang) {
        try { return Subs.parse(Subs.decode(Files.readAllBytes(f.toPath()), SubLang.of(f.getName(), lang))); }
        catch (IOException | RuntimeException e) {
            app.report("Could not read " + f.getName(), e);
            Ui.toast(this, "Could not read " + f.getName());
            return new ArrayList<>();
        }
    }

    @Override public void onConfigurationChanged(android.content.res.Configuration c) {
        super.onConfigurationChanged(c);
        arrange();
    }

    /** Portrait and the option on: video on top, controls under it, the lines below. Otherwise the picture fills the screen with the subtitles over it. */
    private void arrange() {
        boolean port = getResources().getConfiguration().orientation == android.content.res.Configuration.ORIENTATION_PORTRAIT;
        stacked = port && app.prefs().getBoolean("player_stack", true) && !main.isEmpty();
        side = !port && !main.isEmpty() && app.prefs().getBoolean("sub_side", false) && !inPip;
        int w = getResources().getDisplayMetrics().widthPixels, panel = side ? (int) (w * 0.42f) : 0;
        FrameLayout.LayoutParams tb = (FrameLayout.LayoutParams) topBar.getLayoutParams();
        tb.rightMargin = panel;
        topBar.setLayoutParams(tb);
        FrameLayout.LayoutParams sbx = (FrameLayout.LayoutParams) subsBox.getLayoutParams();
        sbx.rightMargin = panel;
        FrameLayout.LayoutParams bt = (FrameLayout.LayoutParams) backTo.getLayoutParams();
        bt.gravity = Gravity.BOTTOM | (side ? Gravity.END : Gravity.CENTER_HORIZONTAL);
        bt.rightMargin = side ? Ui.dp(this, 40) : 0;
        backTo.setLayoutParams(bt);
        for (View v : wideOnly) v.setVisibility(port || side && (v == skipB || v == skipF) ? View.GONE : View.VISIBLE);      // beside the lines there is less room: double tap skips too
        markBtn.setVisibility(stacked && "mark".equals(thirdFn) ? View.GONE : View.VISIBLE);                                  // the third button under the picture does it
        FrameLayout.LayoutParams vb = (FrameLayout.LayoutParams) videoBox.getLayoutParams();
        FrameLayout.LayoutParams cl = (FrameLayout.LayoutParams) ctl.getLayoutParams();
        if (stacked) {
            root.setBackgroundColor(Ui.BG);
            vb.height = w * 9 / 16; vb.gravity = Gravity.TOP; vb.rightMargin = 0; cl.rightMargin = 0;
            cl.gravity = Gravity.TOP; cl.topMargin = vb.height;
            ctl.setBackgroundColor(0xFF000000);
            ctl.setPadding(0, 0, 0, 0);
            FrameLayout.LayoutParams ll = (FrameLayout.LayoutParams) listView.getLayoutParams();
            ll.topMargin = vb.height + Math.max(pck.getHeight(), Ui.dp(this, 300)); ll.width = ViewGroup.LayoutParams.MATCH_PARENT; ll.gravity = Gravity.NO_GRAVITY;
            FrameLayout.LayoutParams pl = (FrameLayout.LayoutParams) pck.getLayoutParams();
            pl.gravity = Gravity.TOP; pl.topMargin = vb.height;
            pck.setLayoutParams(pl);
            pck.setVisibility(View.VISIBLE);
            ctl.setVisibility(View.GONE);
            listView.setBackgroundColor(panelColor());
            uiOn = true; topBar.setVisibility(View.VISIBLE); topBar.setAlpha(1f);
            for (View hv : hideable) if (hv != studyBar) hv.setVisibility(View.VISIBLE);
            listView.setLayoutParams(ll);
            listView.setVisibility(View.VISIBLE);
            subsBox.setVisibility(View.GONE);
        } else {
            root.setBackgroundColor(0xFF000000);
            vb.height = ViewGroup.LayoutParams.MATCH_PARENT; vb.gravity = Gravity.NO_GRAVITY; vb.rightMargin = panel; cl.rightMargin = panel;
            cl.gravity = Gravity.BOTTOM; cl.topMargin = 0;
            ctl.setBackground(new android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.BOTTOM_TOP, new int[]{0xAA000000, 0x00000000}));
            ctl.setPadding(0, Ui.dp(this, 18), 0, 0);
            ctl.setVisibility(uiOn ? View.VISIBLE : View.INVISIBLE);
            pck.setVisibility(View.GONE);
            if (side) {
                FrameLayout.LayoutParams ll = (FrameLayout.LayoutParams) listView.getLayoutParams();
                ll.topMargin = 0; ll.width = panel; ll.gravity = Gravity.END;
                listView.setLayoutParams(ll);
            }
            listView.setVisibility(side ? View.VISIBLE : View.GONE);
            subsBox.setVisibility(side ? View.GONE : View.VISIBLE);
        }
        int vis = stacked ? View.VISIBLE : View.GONE;
        tbCc.setVisibility(vis); tbMenu.setVisibility(vis); tbFs.setVisibility(vis);
        if (fsIcon != null) fsIcon.setImageResource(port ? R.drawable.ic_pl_fs : R.drawable.ic_pl_fs_exit);
        videoBox.setLayoutParams(vb);
        ctl.setLayoutParams(cl);
        listLook();
        if (picks != null) picks.turned();
        shown = -2;                                          // draw the line where it belongs now
        spanCache.clear();
        if (adapter != null) adapter.notifyDataSetChanged();
    }

    /** The lines of the subtitles as a list: the line being said is highlighted and followed; a tap on a line goes there, a tap on a word opens its card. */
    private final class LineAdapter extends android.widget.BaseAdapter {
        @Override public int getCount() { return lines() ? main.size() : 0; }
        @Override public Object getItem(int i) { return main.get(i); }
        @Override public long getItemId(int i) { return i; }
        @Override public View getView(int pos, View v, ViewGroup parent) {
            LinearLayout row, body;
            TextView side0, time, tx, tr;
            if (v == null) {
                row = Ui.row(Player.this);
                row.setGravity(Gravity.TOP);
                side0 = Ui.text(Player.this, "", 12, Ui.DIM);           // the time at the left (List)
                side0.setPadding(0, Ui.dp(Player.this, 4), 0, 0);
                row.addView(side0, new LinearLayout.LayoutParams(Ui.dp(Player.this, 50), ViewGroup.LayoutParams.WRAP_CONTENT));
                body = Ui.col(Player.this);
                time = Ui.text(Player.this, "", 11, Ui.DIM);
                tx = Ui.text(Player.this, "", listSp, Ui.TEXT);
                tx.setMovementMethod(LinkMovementMethod.getInstance());
                tx.setHighlightColor(0x553584E4);
                tr = Ui.text(Player.this, "", Math.max(12, listSp - 3), Ui.DIM);
                body.addView(time, wide()); body.addView(tx, wide()); body.addView(tr, wide());
                row.addView(body, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            } else {
                row = (LinearLayout) v;
                side0 = (TextView) row.getChildAt(0); body = (LinearLayout) row.getChildAt(1);
                time = (TextView) body.getChildAt(0); tx = (TextView) body.getChildAt(1); tr = (TextView) body.getChildAt(2);
            }
            boolean lyr = "lyrics".equals(look), lst = "times".equals(look);
            side0.setVisibility(lst ? View.VISIBLE : View.GONE);
            int g = lyr ? Gravity.CENTER_HORIZONTAL : Gravity.START, pv = Ui.dp(Player.this, lyr ? 12 : 10), ph = Ui.dp(Player.this, lyr ? 10 : 12);
            time.setGravity(g); tx.setGravity(g); tr.setGravity(g);
            row.setPadding(ph, pv, ph, pv);
            Subs.Cue c = main.get(pos);
            boolean cur = pos == curLine;
            boolean picked = picks != null && picks.has(pos);
            boolean masked = pos >= lastLine && !modeShows(pos);
            boolean primed = cur && prime && pos == primeLine && ("read".equals(primePhase) || "listen".equals(primePhase));
            row.setBackground(cur && !lyr ? Ui.round(Ui.mix(Ui.CARD, Ui.ACCENT, 0.16f), Ui.dp(Player.this, Ui.RS)) : picked ? Ui.round(Ui.mix(Ui.BG, Picks.AMBER, 0.13f), Ui.dp(Player.this, Ui.RS)) : pos >= stretchA && pos <= stretchB ? Ui.round(Ui.mix(Ui.BG, 0xFFF5C211, 0.13f), 0) : null);
            float al = !lyr || cur || curLine < 0 ? 1f : pos < curLine ? 0.38f : 0.55f;            // the PC's lyrics: what was said fades most, what comes a little less
            float sc = !lyr || cur ? 1f : LYR_SMALL;                                               // (scaled, not a smaller text: the line does not wrap anew when its turn comes)
            String goal = pos + "|" + al + "|" + sc;
            boolean moving = goal.equals(body.getTag()) && android.os.SystemClock.uptimeMillis() < easeEnd;      // already on its way there: only its words were filled in
            if (!moving) {
                body.setTag(goal);
                body.animate().cancel();
                if (easing) {
                    easeEnd = android.os.SystemClock.uptimeMillis() + EASE_MS + 50;
                    body.animate().alpha(al).scaleX(sc).scaleY(sc).setDuration(EASE_MS).setInterpolator(SOFT).start();
                    if (cur && row.getBackground() != null) android.animation.ObjectAnimator.ofInt(row.getBackground(), "alpha", 0, 255).setDuration(EASE_MS).start();
                } else { body.setAlpha(al); body.setScaleX(sc); body.setScaleY(sc); }
            }
            boolean marked = Marks.isMarked(file.getName(), c.start);
            time.setVisibility(!lst && (marked || picked || cur && !lyr) ? View.VISIBLE : View.GONE);
            side0.setText((marked ? "★ " : "") + Ui.time(c.start));
            side0.setTextColor(cur ? Ui.ACCENT : Ui.DIM);
            time.setText((marked ? "★ " : "") + Ui.time(c.start) + (picked ? " · picked" : ""));
            time.setTextColor(cur ? Ui.ACCENT : Ui.DIM);
            tx.setTypeface(lyr ? Ui.bold() : android.graphics.Typeface.DEFAULT);
            tx.setTextSize(lyr ? listSp * 1.5f : cur && "line".equals(layout()) ? listSp + 7 : listSp);
            tx.setTextColor(cur ? Ui.TEXT : Ui.mix(Ui.BG, Ui.TEXT, 0.75f));
            tr.setTextSize(Math.max(12, lyr ? listSp : listSp - 3));
            String t = cur ? withGloss(trFor(c), pos) : trFor(c);
            if (masked && !primed) {
                tx.setText("· · ·");
                tr.setText(trFor(c));
                tr.setVisibility(trFor(c).isEmpty() || hideTr || prime ? View.GONE : View.VISIBLE);
                tx.setVisibility(View.VISIBLE);
            } else if (primed) {                                       // primed listening: the translation to read, the sound alone, then the text
                tx.setText("· · ·");
                tr.setText(t);
                tr.setVisibility("read".equals(primePhase) && !t.isEmpty() ? View.VISIBLE : View.GONE);
            } else {
                CharSequence sp = spanCache.get(pos);
                if (sp == null) {
                    tx.setText(c.text);
                    loadSpans(pos);
                } else tx.setText(sp);
                tr.setText(t);
                tr.setVisibility(t.isEmpty() || hideTr || (cur && !trShows()) ? View.GONE : View.VISIBLE);
                boolean noTr = t.isEmpty();
                tx.setVisibility("tr".equals(subView) ? (noTr ? View.VISIBLE : View.GONE) : hideSub && !cur ? View.GONE : View.VISIBLE);
            }
            boolean blur = cur && app.prefs().getBoolean(lk("sub_blur"), false) && pos != unblurred && !masked;
            if (blur) { tx.setLayerType(View.LAYER_TYPE_SOFTWARE, null); tx.getPaint().setMaskFilter(new android.graphics.BlurMaskFilter(tx.getTextSize() / 5f, android.graphics.BlurMaskFilter.Blur.NORMAL)); }
            else if (tx.getPaint().getMaskFilter() != null) tx.getPaint().setMaskFilter(null);
            tx.invalidate();
            View.OnClickListener go = blur ? x -> { unblurred = pos; adapter.notifyDataSetChanged(); } : x -> jump(pos);
            row.setOnClickListener(go); side0.setOnClickListener(go); time.setOnClickListener(go); tr.setOnClickListener(go);
            tx.setOnClickListener(x -> { if (!sheetUp) go.onClick(x); });          // a tap on a word opens its card and then counts as a tap on the line too: that must not play the line again
            return row;
        }
    }

    // ---------------------------------------------------------------- the list glides from line to line (28 Dec 2026). Before, every line
    // built the whole list again and ListView's own ride counted as "you scrolled it", so the list then stood still for five seconds.
    private static final float LYR_SMALL = 1.25f / 1.5f;      // the lines around the one being said (Lyrics)
    private static final int EASE_MS = 260, GLIDE_MS = 420;
    private static final android.view.animation.Interpolator SOFT = new android.view.animation.PathInterpolator(0.25f, 0.1f, 0.2f, 1f);
    private boolean easing;                              // the rows drawn now go softly to their new look
    private long easeEnd;
    private android.animation.ValueAnimator glide;
    private final java.util.Set<Integer> spanAsked = java.util.concurrent.ConcurrentHashMap.newKeySet();

    /** The coloured words of line P, made in the background; only its own row is drawn again. */
    private void loadSpans(int p) {
        if (p < 0 || p >= main.size() || spanCache.containsKey(p) || !spanAsked.add(p)) return;
        Subs.Cue c = main.get(p);
        app.bg(() -> {
            try { spanCache.put(p, picks == null ? col.spans(c.text, (word, start, end, text) -> tapped(word, start, text, c)) : picks.mark(col.spans(c.text, (word, start, end, text) -> tapped(word, start, text, c)), p)); }
            finally { spanAsked.remove(p); }
            app.post(() -> { if (lines() && !isFinishing()) redraw(p, p); });
        });
    }

    /** Draws the rows of lines A to B again where they stand. */
    private void redraw(int a, int b) {
        int first = listView.getFirstVisiblePosition();
        for (int k = 0; k < listView.getChildCount(); k++) {
            int pos = first + k;
            if (pos >= a && pos <= b && pos < adapter.getCount()) adapter.getView(pos, listView.getChildAt(k), listView);
        }
    }

    /** The list follows the line being said, unless you scrolled it yourself a moment ago. In a pause the last line stays lit. AFRESH: draw every row again. */
    private void followLine(int i, boolean afresh) {
        int was = curLine;
        if (i < 0) {
            double t = video.getCurrentPosition() / 1000.0 - delay;
            while (i + 1 < main.size() && main.get(i + 1).start <= t) i++;
        }
        curLine = i;
        if (afresh) adapter.notifyDataSetChanged();
        else if (was != i) {
            easing = true;
            try { if (was < 0 || i < 0) redraw(0, main.size()); else redraw(Math.min(was, i), Math.max(was, i)); }
            finally { easing = false; }
        }
        for (int k = 1; k <= 8; k++) loadSpans(Math.max(0, i) + k);          // ready before they come into view
        newWordsText();
        if (follow && i >= 0 && (afresh || was != i) && System.currentTimeMillis() - userScrolled > 5000) toLine(false);
        backToSign();
    }

    private static LinearLayout.LayoutParams wide() { return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT); }

    /** Brings the line being said where it belongs: the middle in Lyrics, the upper part otherwise. A long way is a jump, not a ride. */
    private void toLine(boolean now) {
        int i = curLine >= 0 ? curLine : lastLine;
        if (i < 0 || i >= main.size() || listView.getHeight() == 0) return;
        int first = listView.getFirstVisiblePosition(), last = listView.getLastVisiblePosition();
        if (glide != null) glide.cancel();
        if (i < first - 12 || i > last + 12) { listView.setSelectionFromTop(i, lineTop(null) - listView.getPaddingTop()); return; }
        float[] done = {0};
        glide = android.animation.ValueAnimator.ofFloat(0, 1).setDuration(now ? 220 : GLIDE_MS);
        glide.setInterpolator(SOFT);
        glide.addUpdateListener(a -> {
            float f = (float) a.getAnimatedValue();
            if (f <= done[0]) return;
            listView.scrollListBy(Math.round(wayTo(i) * (f - done[0]) / (1 - done[0])));       // (what is left is measured each time: rows may grow or shrink on the way)
            done[0] = f;
            if (f >= 1 && (i < listView.getFirstVisiblePosition() || i > listView.getLastVisiblePosition())) listView.setSelectionFromTop(i, lineTop(null) - listView.getPaddingTop());
        });
        glide.start();
    }

    /** Where the top of the line being said belongs in the list. */
    private int lineTop(View row) {
        int h0 = listView.getHeight();
        return "lyrics".equals(look) ? (int) ((h0 - (row == null ? Ui.dp(this, 90) : row.getHeight())) * 0.42f) : h0 / 4;
    }

    /** How far line I still is from its place (a guess while it is out of view). */
    private int wayTo(int i) {
        int n = listView.getChildCount(), first = listView.getFirstVisiblePosition();
        if (n == 0) return 0;
        View a = listView.getChildAt(0), z = listView.getChildAt(n - 1);
        if (i >= first && i < first + n) { View row = listView.getChildAt(i - first); return row.getTop() - lineTop(row); }
        int each = Math.max(1, (z.getBottom() - a.getTop()) / n);
        return (i < first ? a.getTop() - (first - i) * each : z.getBottom() + (i - first - n) * each) - lineTop(null);
    }

    /** "Back to the line" shows when you scrolled the line being said out of sight. */
    private void backToSign() {
        if (backTo == null) return;
        int i = curLine >= 0 ? curLine : lastLine;
        boolean away = lines() && i >= 0 && userScrolled > 0 && listView.getChildCount() > 0 && (i < listView.getFirstVisiblePosition() || i > listView.getLastVisiblePosition());
        if (away != (backTo.getVisibility() == View.VISIBLE)) backTo.setVisibility(away ? View.VISIBLE : View.GONE);
    }

    private void setLook(String l) {
        look = l;
        app.prefs().edit().putString("sub_look", l).apply();
        listLook();
        adapter.notifyDataSetChanged();
        userScrolled = 0;
        h.postDelayed(() -> { if (!isFinishing()) toLine(true); }, 60);
    }

    /** The panel behind the lines: plain, or for Lyrics a glow of the theme's colour at the top. */
    private void listLook() {
        if (lookSeg != null) Menu.light(lookSeg, java.util.Arrays.asList(LOOKS).indexOf(look));
        if (linesHead != null) {
            android.graphics.drawable.GradientDrawable g = Ui.round("lyrics".equals(look) ? lyricsTop() : panelColor(), 0);
            float rr = Ui.dp(this, 20);
            g.setCornerRadii(new float[]{rr, rr, rr, rr, 0, 0, 0, 0});
            linesHead.setBackground(g);
        }
        if ("lyrics".equals(look)) listView.setBackground(new android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM, new int[]{lyricsTop(), Ui.BG}));
        else listView.setBackgroundColor(panelColor());
        listPad();
    }

    private int lyricsTop() { return Ui.mix(Ui.BG, Ui.ACCENT, Ui.LIGHT ? 0.16f : 0.22f); }

    /** Room over the first and under the last line, so that these can stand in the middle too (Lyrics). */
    private void listPad() {
        int s = Ui.dp(this, 8), h0 = listView.getHeight(), top = 0, bottom = Ui.dp(this, 72);
        if ("lyrics".equals(look)) { top = (int) (h0 * 0.36f); bottom = (int) (h0 * 0.5f); }
        else if (side) top = Ui.dp(this, 12);
        listView.setClipToPadding(false);
        if (listView.getPaddingTop() != top || listView.getPaddingBottom() != bottom) {
            listView.setPadding(s, top, s, bottom);
            if (follow && System.currentTimeMillis() - userScrolled > 5000) listView.post(() -> toLine(true));
        }
    }

    /** A podcast copied or streamed from the PC (it has a cover, not a picture). */
    private boolean isPod() { return !podShow().isEmpty(); }

    private String podShow() {
        String k = app.prefs().getString("vpod_" + file.getName(), "");
        int i = k.indexOf('/');
        return i < 0 ? k : k.substring(0, i);
    }

    // ---------------------------------------------------------------- game controller (Pad.java)
    @Override public boolean dispatchKeyEvent(android.view.KeyEvent e) {
        int c = e.getKeyCode();
        if (video != null && video.onTv() && (c == android.view.KeyEvent.KEYCODE_VOLUME_UP || c == android.view.KeyEvent.KEYCODE_VOLUME_DOWN)) {        // the TV's sound
            if (e.getAction() == android.view.KeyEvent.ACTION_DOWN) { setVolume(volume() + (c == android.view.KeyEvent.KEYCODE_VOLUME_UP ? 0.05f : -0.05f)); hint("Sound of the TV " + Math.round(volume() * 100) + "%"); }
            return true;
        }
        return Pad.key(this, e, "player", this::pad) || super.dispatchKeyEvent(e);
    }

    @Override public boolean dispatchGenericMotionEvent(android.view.MotionEvent e) { return Pad.motion(this, e, "player", this::pad) || super.dispatchGenericMotionEvent(e); }

    private boolean pad(String a) {
        switch (a) {
            case "play": case "prev": case "next": case "repeat": case "mark": case "quick": case "menu": case "lines": case "speed": action(a); return true;
            case "back5": case "fwd5": {
                int to = video.getCurrentPosition() + (a.equals("back5") ? -5000 : 5000);
                video.seekTo(Math.max(0, Math.min(Math.max(0, video.getDuration() - 500), to)));
                shown = -2; primeLine = -1; primePhase = ""; loopUntil = -1;
                return true;
            }
            case "volUp": case "volDown": {
                android.media.AudioManager am = (android.media.AudioManager) getSystemService(AUDIO_SERVICE);
                if (am != null) am.adjustStreamVolume(android.media.AudioManager.STREAM_MUSIC, a.equals("volUp") ? android.media.AudioManager.ADJUST_RAISE : android.media.AudioManager.ADJUST_LOWER, android.media.AudioManager.FLAG_SHOW_UI);
                return true;
            }
            case "pick":                                              // the words of the line on screen: D-pad moves, A (or Y) opens the word, B stops
                video.pause();
                if (!Pad.Picker.start(this, java.util.Collections.singletonList(subText), null)) Ui.toast(this, "No words on screen: step to a line first");
                return true;
            case "back": onBackPressed(); return true;
            default: return false;
        }
    }

    private boolean before;                                             // it played when the guide opened

    @Override public void guide(boolean open) {
        if (video == null) return;
        if (open) { before = video.isPlaying(); if (before) video.pause(); setUi(true); }
        else if (before) { before = false; video.start(); }
    }

    private void toggle() {
        sheetUp = false;
        if ("read".equals(primePhase)) { primePhase = "listen"; shown = -2; video.start(); return; }       // read enough: play the line
        if (video.isPlaying()) video.pause(); else { getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); video.start(); }
    }

    /** Does primed listening stop at this line? (Settings: every line, or only lines with an unknown word.) */
    private boolean primes(int i) {
        if (!"unk".equals(app.prefs().getString(lk("prime_when"), app.prefs().getString("prime_when", "all")))) return true;
        Integer q = unkN.get(i);
        return q != null && q > 0;
    }

    /** Does the mode need to know how many unknown words the lines have? */
    private boolean needsCounts() {
        return lines() || subVis().endsWith("i1") || "i1".equals(pmode) || "pi1".equals(pmode) || "punk".equals(pmode) || (prime && "unk".equals(app.prefs().getString(lk("prime_when"), app.prefs().getString("prime_when", "all"))));
    }

    /** Works out, off the screen's thread, how many unknown words the next lines have (the dictionary is on disk). */
    private void qualify(int from) {
        if (!needsCounts()) return;
        boolean missing = false;
        for (int k = Math.max(0, from); k < Math.min(main.size(), Math.max(0, from) + 6); k++) if (!unkN.containsKey(k)) missing = true;
        if (!missing) return;
        final int f = Math.max(0, from);
        app.bg(() -> {
            boolean got = false;
            for (int k = f; k < Math.min(main.size(), f + 6); k++) {
                if (unkN.containsKey(k)) continue;
                int n = 0;
                String text = main.get(k).text;
                for (int[] w : Subs.words(text)) if (w[1] - w[0] > 1 && col.state(text.substring(w[0], w[1])).equals("u")) n++;
                unkN.put(k, n);
                got = true;
            }
            if (got) app.post(() -> { if (!isFinishing()) { if (lines()) redraw(f, f + 5); else shown = -2; newWordsText(); } });       // (only their own rows: this comes at nearly every line)
        });
    }

    /** May the text of this line be seen now, in the mode that is on? */
    // ---------------------------------------------------------------- what shows when, as the PC's Settings → Subtitles (8 Dec 2026)
    // Held upright and held sideways each have their own choice (28 Dec 2026). Sideways follows the upright one until it is chosen itself.
    private String subVis() { return vis("sub_vis"); }   // always / paused / i1 / paused_i1 / off
    private String trVis() { return vis("tr_vis"); }     // always / paused / off

    private String vis(String key) {
        boolean port = getResources().getConfiguration().orientation == android.content.res.Configuration.ORIENTATION_PORTRAIT;
        String up = app.prefs().getString(lk(key), "always");
        return port ? up : app.prefs().getString(lk(key + SIDEWAYS), up);
    }

    static final String SIDEWAYS = "_side";

    private boolean visShows(int i) {
        String v = subVis();
        boolean paused = video != null && !video.isPlaying();
        Integer n = unkN.get(i);
        switch (v) {
            case "off": return false;
            case "paused": return paused;
            case "i1": return n != null && n == 1;
            case "paused_i1": return paused && n != null && n == 1;
            default: return true;
        }
    }

    private boolean trShows() {
        String v = trVis();
        return !"off".equals(v) && !("paused".equals(v) && video != null && video.isPlaying());
    }

    private boolean modeShows(int i) {
        if (!visShows(i)) return false;
        switch (pmode) {
            case "hidden": return false;
            case "paused": return video != null && !video.isPlaying();
            case "i1": { Integer n = unkN.get(i); return n != null && n == 1; }
            default: return true;
        }
    }

    // ---------------------------------------------------------------- layouts (8 Dec 2026): Classic / Cinema / Line study, as the PC's player designs
    private static final String[] LAYOUTS = {"classic", "cinema", "line"};
    private static final String[] LAYOUT_NAMES = {"Classic", "Cinema", "Line study"};
    private static final String[] LAYOUT_HINTS = {"Video on top, the line and the list of lines below, round controls",
            "The phone turned: the picture fills the screen, subtitles over it, controls that hide", "Stops after each line: the line big, Again / Slower / Card / Next"};
    private LinearLayout studyBar;

    private String layout() { String l = app.prefs().getString("player_layout", "classic"); return java.util.Arrays.asList(LAYOUTS).contains(l) ? l : "classic"; }

    private void layoutMenu() {
        Ui.choose(this, "Layout", new String[]{LAYOUT_NAMES[0] + "\n" + LAYOUT_HINTS[0], LAYOUT_NAMES[1] + "\n" + LAYOUT_HINTS[1], LAYOUT_NAMES[2] + "\n" + LAYOUT_HINTS[2]},
                java.util.Arrays.asList(LAYOUTS).indexOf(layout()), w -> setLayout(LAYOUTS[w]));
    }

    private void setLayout(String l) {
        String was = layout();
        app.prefs().edit().putString("player_layout", l).putBoolean("player_stack", !"cinema".equals(l)).apply();
        if ("line".equals(l)) setMode("line");
        else if ("line".equals(was) && "line".equals(pmode)) setMode("normal");
        setRequestedOrientation("cinema".equals(l) ? android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE : android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED);
        if (studyBar != null) studyBar.setVisibility("line".equals(l) ? View.VISIBLE : View.GONE);
        arrange();
        if (adapter != null) adapter.notifyDataSetChanged();
        Ui.toast(this, "Layout: " + LAYOUT_NAMES[java.util.Arrays.asList(LAYOUTS).indexOf(l)]);
    }

    private void studyAct(String a) {
        switch (a) {
            case "slower": {                                 // the line again at 0.75×, then back to the speed you had
                int i = Subs.around(main, video.getCurrentPosition() / 1000.0 - delay);
                if (i < 0) return;
                float was = speed;
                setSpeedNow(0.75f);
                video.seekTo((int) ((main.get(i).start + delay) * 1000));
                pausedAt = -2;
                video.start();
                h.postDelayed(() -> setSpeedNow(was), (long) ((main.get(i).end - main.get(i).start) / 0.75 * 1000) + 400);
                break;
            }
            case "card": {
                int i = Subs.around(main, video.getCurrentPosition() / 1000.0 - delay);
                if (i < 0) return;
                Subs.Cue c = main.get(i);
                String w = null;
                for (int[] x : Subs.words(c.text)) { String y = c.text.substring(x[0], x[1]); if (col.state(y.toLowerCase(Locale.ROOT)).equals("u")) { w = y; break; } }
                if (w == null && !Subs.words(c.text).isEmpty()) { int[] x = Subs.words(c.text).get(0); w = c.text.substring(x[0], x[1]); }
                if (w != null) tapped(w, c.text.indexOf(w), c.text, c);
                break;
            }
            default: action(a);
        }
    }

    private static final String[] MODE_KEYS = {"normal", "primed", "hidden", "paused", "i1", "pi1", "punk", "line"};
    private static final String[] MODE_NAMES = {"Normal", "Primed listening", "Hidden subtitles", "Subtitles only while paused", "Subtitles only on i+1 lines", "Stop at i+1 lines", "Stop at lines with new words", "Stop after every line"};
    private static final String[] MODE_HINTS = {"The subtitles as the video goes", "The translation first, then the sound alone, then the text", "No subtitle text; tap a line in the list or pause to look",
            "The text shows when the video is paused", "Only lines with exactly one word you don't know show their text", "Stops at the end of a line with exactly one new word", "Stops at the end of every line with a word you don't know", "Line study: stops at the end of each line; Next goes on"};

    private String modeName() { for (int i = 0; i < MODE_KEYS.length; i++) if (MODE_KEYS[i].equals(pmode)) return MODE_NAMES[i]; return MODE_NAMES[0]; }

    private void setMode(String m) {
        pmode = m;
        prime = "primed".equals(m);
        app.prefs().edit().putString(lk("pmode"), m).putBoolean("prime", prime).apply();
        primeLine = -1; primePhase = ""; pausedAt = -2; shown = -2;
        if (needsCounts()) qualify(Math.max(0, lastLine));
        if (adapter != null) adapter.notifyDataSetChanged();
        Ui.toast(this, modeName());
    }

    /** The mode picker: each with a line saying what it does. */
    private void modeMenu() {
        String[] n = new String[MODE_KEYS.length];
        for (int i = 0; i < n.length; i++) n[i] = MODE_NAMES[i] + "\n" + MODE_HINTS[i];
        Ui.choose(this, "How to use the lines", n, Math.max(0, java.util.Arrays.asList(MODE_KEYS).indexOf(pmode)), i -> { setMode(MODE_KEYS[i]); pillsUpdate(); });
    }

    /** Time to read a translation before the line plays: by its length, 1.5 to 8 s. */
    private long readMs(String tr) { return Math.max(1500, Math.min(8000, 700 + tr.length() * 55L)); }

    /** The translation of a line: the cues of the second track that are mostly inside it (their middle falls in the line), so a neighbouring
     *  translation that only touches the edge goes to its own line; when none is inside, the one that overlaps most. */
    private String trFor(Subs.Cue c) {
        StringBuilder tr = new StringBuilder();
        Subs.Cue best = null;
        double bestOv = 0;
        for (Subs.Cue x : second) {
            if (x.start > c.end + 3) break;
            double mid = (x.start + x.end) / 2, ov = Math.min(x.end, c.end) - Math.max(x.start, c.start);
            if (mid >= c.start - 0.05 && mid < c.end + 0.05) { if (tr.length() > 0) tr.append('\n'); tr.append(x.text); }
            else if (ov > bestOv) { bestOv = ov; best = x; }
        }
        if (tr.length() == 0 && best != null && bestOv >= 0.3 * Math.min(c.end - c.start, best.end - best.start)) tr.append(best.text);
        return tr.toString();
    }

    private void action(String a) {
        double t = video.getCurrentPosition() / 1000.0;
        switch (a) {
            case "play": toggle(); break;
            case "back": skip(-1); break;
            case "on": skip(1); break;
            case "side": {
                boolean on = !app.prefs().getBoolean("sub_side", false);
                app.prefs().edit().putBoolean("sub_side", on).apply();
                arrange();
                if (on) h.postDelayed(() -> { if (!isFinishing()) toLine(true); }, 80);
                break;
            }
            case "lock": lock(); break;
            case "prev": { if (main.isEmpty()) { skip(-1); break; } double tt = t - delay; int i = Subs.around(main, tt); int j = Subs.at(main, tt) >= 0 ? i - 1 : i; jump(j); break; }
            case "next": { if (main.isEmpty()) { skip(1); break; } double tt = t - delay; int i = Subs.at(main, tt); int j = i >= 0 ? i + 1 : nextAfter(tt); jump(j); break; }
            case "speed": speedMenu(); break;
            case "menu": mainMenu(); break;
            case "quick": quick(); break;
            case "mode": modeMenu(); break;
            case "delay": delayDialog(); break;
            case "mark": {                                         // ★ the line on screen: it comes back in Home → Review
                int i = Subs.around(main, t - delay);
                if (i < 0) { Ui.toast(this, "No line here"); break; }
                Marks.add(file.getName(), main.get(i).start, main.get(i).text, true);
                markIcon(Marks.isMarked(file.getName(), main.get(i).start));
                Ui.toast(this, Marks.isMarked(file.getName(), main.get(i).start) ? "Marked: it waits in Home → Review" : "Mark taken off");
                break;
            }
            case "rotate":      // turn the picture by hand (the phone's own auto-rotate also works)
                boolean port = getResources().getConfiguration().orientation == android.content.res.Configuration.ORIENTATION_PORTRAIT;
                setRequestedOrientation(port ? android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE : android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT);
                break;
            case "lines": linesDialog(); break;
            case "layout": {                                 // portrait: video on top + lines below  <->  picture fills the screen
                boolean on = !app.prefs().getBoolean("player_stack", true);
                app.prefs().edit().putBoolean("player_stack", on).apply();
                arrange();
                Ui.toast(this, on ? "Video on top, the lines below (in portrait)" : "The picture fills the screen");
                break;
            }
            case "repeat": {
                int i = Subs.around(main, t - delay);
                if (i < 0) return;
                Marks.add(file.getName(), main.get(i).start, main.get(i).text, false);       // a line you replay is a hard one
                learnHard(main.get(i));
                stretchA = stretchB = -1;
                loopFrom = main.get(i).start + delay - 0.15;
                loopUntil = main.get(i).end + delay;
                int n = app.prefs().getInt(lk("loop_times"), app.prefs().getInt("loop_times", 1));
                loopLeft = n;                                  // 0: round and round until you press next / prev / play on
                primeLine = i; primePhase = ""; shown = -2;
                video.seekTo((int) (Math.max(0, loopFrom) * 1000));
                video.start();
                break;
            }
            case "subs": subsDialog(); break;
            case "size": {
                sizeStep(1);
                break;
            }
        }
    }


    // ================================================================ the PC player's look: menus, quick settings, bars
    private android.widget.ImageView barIcon(int res, String what) {
        android.widget.ImageView iv = Ui.icon(this, res, 24, 0xFFFFFFFF);
        iv.setPadding(Ui.dp(this, 10), Ui.dp(this, 10), Ui.dp(this, 10), Ui.dp(this, 10));
        iv.setBackground(Ui.press(0x00000000, 0x00000000, Ui.dp(this, 99)));
        iv.setContentDescription(what);
        return iv;
    }

    private void markIcon(boolean on) {
        markBtn.setImageResource(on ? R.drawable.ic_pl_star : R.drawable.ic_pl_star_o);
        markBtn.setColorFilter(on ? 0xFFF5C211 : 0xFFFFFFFF);
    }

    /** Controls and title in or out (landscape, while the video plays). */
    /** The controls of Classic that go while the video plays (the time bar, the round buttons, the switches) and the top bar. */
    private final List<View> hideable = new ArrayList<>();

    /** Seconds without a touch before the controls go while the video plays (0 = they stay). Player settings → Controls. */
    private int hideAfterMs() { return app.prefs().getInt("ui_hide_s", 3) * 1000; }

    private void setUi(boolean on) {
        if (uiOn == on) return;
        if (stacked) {
            uiOn = on;
            topBar.animate().alpha(on ? 1f : 0f).setDuration(200).withStartAction(() -> { if (on) topBar.setVisibility(View.VISIBLE); })
                    .withEndAction(() -> { if (!uiOn) topBar.setVisibility(View.INVISIBLE); }).start();
            for (View v : hideable) if (v != studyBar || "line".equals(layout())) v.setVisibility(on ? View.VISIBLE : View.GONE);
            if (on) lastTouch = System.currentTimeMillis();
            return;
        }
        uiOn = on;
        topBar.setVisibility(on ? View.VISIBLE : View.INVISIBLE);
        ctl.setVisibility(on ? View.VISIBLE : View.INVISIBLE);
        subsBox.setPadding(subsBox.getPaddingLeft(), 0, subsBox.getPaddingRight(), on ? Math.max(ctl.getHeight(), Ui.dp(this, 96)) + Ui.dp(this, 6) : Ui.dp(this, 28));
        if (on) lastTouch = System.currentTimeMillis();
    }

    /** What is switched on, shown at the top like the PC's pill: "🎧 primed · stops at lines · repeat 3". */
    private void statusUpdate() {
        String m = "normal".equals(pmode) ? "" : modeName().toLowerCase(Locale.ROOT).replace("subtitles only on i+1 lines", "i+1 subtitles").replace("subtitles only while paused", "subs when paused");
        String pk = picks == null ? "" : picks.chip();
        if (!pk.isEmpty()) m = m.isEmpty() ? pk : pk + " · " + m;
        String t = m + (loopUntil > 0 && stretchA >= 0 ? (m.isEmpty() ? "" : " · ") + "looping " + (stretchA == stretchB ? "a line" : stretchB - stretchA + 1 + " lines") + "  ✕"
                : loopUntil > 0 ? (m.isEmpty() ? "" : " · ") + "repeating" + (loopLeft > 0 ? " " + loopLeft : "") : "");
        if (!t.contentEquals(statusText.getText())) { statusText.setText(t); statusText.setVisibility(t.isEmpty() ? View.GONE : View.VISIBLE); }
    }

    /** The speeds: the usual ones (0,7 – 2×) big and first, the rest (down to 0,25×, up to 4×) smaller below, and a fine step. */
    private void speedMenu() {
        LinearLayout l = Ui.col(this);
        l.setPadding(Ui.dp(this, 12), 0, Ui.dp(this, 12), Ui.dp(this, 16));
        android.app.Dialog[] d = new android.app.Dialog[1];
        float[] usual = {0.7f, 0.75f, 0.8f, 0.85f, 0.9f, 0.95f, 1f, 1.1f, 1.25f, 1.5f, 1.75f, 2f};
        float[] other = {0.25f, 0.3f, 0.4f, 0.5f, 0.6f, 2.25f, 2.5f, 2.75f, 3f, 3.5f, 4f};
        l.addView(menuHead("Usual speeds"));
        Flow f1 = new Flow(this, 8);
        for (float v : usual) f1.addView(speedChip(v, true, d));
        l.addView(f1);
        l.addView(menuHead("Slower and faster"));
        Flow f2 = new Flow(this, 6);
        for (float v : other) f2.addView(speedChip(v, false, d));
        l.addView(f2);
        l.addView(menuHead("In small steps"));
        LinearLayout r = Ui.row(this);
        r.addView(Ui.weight(Ui.button(this, "− 0,05", v -> { setSpeed(Math.max(0.25f, Math.round((speed - 0.05f) * 100) / 100f)); Ui.dismiss(d[0]); speedMenu(); }), 1));
        r.addView(Ui.weight(Ui.button(this, speedLabel(speed), v -> { setSpeed(1f); Ui.dismiss(d[0]); }), 1));
        r.addView(Ui.weight(Ui.button(this, "+ 0,05", v -> { setSpeed(Math.min(4f, Math.round((speed + 0.05f) * 100) / 100f)); Ui.dismiss(d[0]); speedMenu(); }), 1));
        l.addView(r);
        l.addView(Ui.hint(this, "Middle button: back to normal. Above 2× some phones lose the sound or keep it only partly."));
        String sh = epOf(file).show, of = isPod() ? "this podcast" : sh.isEmpty() ? "this film" : sh;
        l.addView(menuHead("Kept for " + of));
        String ln = com.batchmine.pocket.core.Lang.name(app.lang());
        l.addView(Ui.button(this, "Use " + speedLabel(speed) + " for everything in " + ln, v -> { Speeds.setAll(app.lang(), speed); Ui.dismiss(d[0]); Ui.toast(this, "Everything in " + ln + " plays at " + speedLabel(speed)); }));
        d[0] = Ui.sheet(this, "Speed", Ui.scroll(this, l), false);
    }

    private TextView speedChip(float v, boolean big, android.app.Dialog[] d) {
        boolean on = Math.abs(v - speed) < 0.011f;
        TextView t = Ui.text(this, String.valueOf(v).replace('.', ',').replaceAll(",0$", "") + "×", big ? 17 : 14, on ? Ui.ON_ACC : big ? Ui.TEXT : Ui.DIM);
        t.setGravity(Gravity.CENTER);
        t.setPadding(Ui.dp(this, big ? 16 : 12), Ui.dp(this, big ? 11 : 8), Ui.dp(this, big ? 16 : 12), Ui.dp(this, big ? 11 : 8));
        t.setBackground(Ui.round(on ? Ui.ACCENT : Ui.mix(Ui.BG, Ui.TEXT, big ? 0.10f : 0.05f), Ui.dp(this, 99)));
        if (on) t.setTypeface(Ui.bold());
        t.setOnClickListener(x -> { setSpeed(v); Ui.dismiss(d[0]); });
        return t;
    }

    /** A speed for a moment (Line study's Slower): not kept. */
    private void setSpeedNow(float v) {
        speed = Math.max(0.25f, Math.min(4f, v));
        speedLbl.setText(speedLabel(speed)); if (speedChip2 != null) speedChip2.setText(speedLabel(speed));
        applySpeed();
    }

    private void setSpeed(float v) {
        speed = Math.max(0.25f, Math.min(4f, v));
        Speeds.set(file, app.lang(), speed);
        speedLbl.setText(speedLabel(speed)); if (speedChip2 != null) speedChip2.setText(speedLabel(speed));
        applySpeed();
    }

    /** A row in the menus: a mark (when ON), the name, a small hint at the right. */
    private LinearLayout menuRow(String name, String hint, boolean on, Runnable then, android.app.Dialog[] dlg) {
        LinearLayout r = Ui.row(this);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setMinimumHeight(Ui.dp(this, 50));
        r.setPadding(Ui.dp(this, 16), Ui.dp(this, 10), Ui.dp(this, 16), Ui.dp(this, 10));
        r.setBackground(Ui.press(on ? Ui.tonal() : 0x00000000, 0x00000000, Ui.dp(this, Ui.RS)));
        TextView t = Ui.text(this, name, 15.5f, on ? Ui.onTonal() : Ui.TEXT);
        t.setTypeface(Ui.medium());
        r.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        if (hint != null && !hint.isEmpty()) { TextView ht = Ui.text(this, hint, 13, Ui.DIM); ht.setMaxWidth(Ui.dp(this, 170)); ht.setGravity(Gravity.END); r.addView(ht); }
        r.setOnClickListener(v -> { Ui.dismiss(dlg[0]); then.run(); });
        return r;
    }

    private TextView menuHead(String s) {
        TextView t = Ui.text(this, s.toUpperCase(Locale.ROOT), 11, Ui.DIM);
        t.setTypeface(Ui.bold());
        t.setLetterSpacing(0.08f);
        t.setPadding(Ui.dp(this, 16), Ui.dp(this, 14), 0, Ui.dp(this, 4));
        return t;
    }

    /** The menu of the player (≡): the things you change most as big buttons, this line's tools, then lists and cards. */
    private void mainMenu() {
        Menu m = new Menu(this, niceTitle());
        int now = Subs.around(main, video.getCurrentPosition() / 1000.0 - delay);
        boolean many = video.exo.sounds().size() > 1;
        List<Menu.Tile> t = new ArrayList<>();
        t.add(new Menu.Tile(R.drawable.ic_pl_cc, "Subtitles", main.isEmpty() ? "none" : LOOK_NAMES[java.util.Arrays.asList(LOOKS).indexOf(look)], false, true, this::subsDialog));
        t.add(new Menu.Tile(R.drawable.ic_pl_speed, "Speed", speedLabel(speed), Math.abs(speed - 1f) > 0.01f, true, this::speedMenu));
        t.add(new Menu.Tile(R.drawable.ic_mn_study, "Mode", modeName(), !"normal".equals(pmode), true, this::modeMenu));
        t.add(new Menu.Tile(R.drawable.ic_mn_moon, "Sleep timer", sleepName(), Listen.sleepAt > 0 || Listen.sleepEnd, true, this::sleepMenu));
        t.add(new Menu.Tile(R.drawable.ic_pl_items, "Layout", LAYOUT_NAMES[java.util.Arrays.asList(LAYOUTS).indexOf(layout())], false, true, this::layoutMenu));
        if (many) t.add(new Menu.Tile(R.drawable.ic_pl_audio, "Sound track", "", false, true, this::soundMenu));
        else t.add(new Menu.Tile(R.drawable.ic_mn_clock, "Timing", delay == 0 ? "on time" : String.format(Locale.ROOT, "%+.1f s", delay), delay != 0, true, this::delayDialog));
        t.add(new Menu.Tile(R.drawable.ic_mn_cards, "Card tray", Tray.count() + " waiting", false, true, () -> Tray.show(this, null)));
        t.add(new Menu.Tile(R.drawable.ic_pl_tune, "Settings", "", false, true, this::quick));
        m.tiles(4, t.toArray(new Menu.Tile[0]));
        if (!main.isEmpty()) {
            m.head("This line");
            boolean marked = now >= 0 && Marks.isMarked(file.getName(), main.get(now).start);
            m.tiles(4, new Menu.Tile(marked ? R.drawable.ic_pl_star : R.drawable.ic_pl_star_o, marked ? "Marked" : "Mark", "", marked, true, () -> action("mark")),
                    new Menu.Tile(R.drawable.ic_mn_edit, "Edit", "", false, true, () -> editLine(now)),
                    new Menu.Tile(R.drawable.ic_mn_copy, "Copy", "", false, true, () -> copyLine(now)),
                    new Menu.Tile(R.drawable.ic_mn_clip, "Save a clip", "", false, true, () -> {
                        if (now < 0 || now >= main.size()) { Ui.toast(this, "No line here"); return; }
                        Subs.Cue c = main.get(now);
                        PcLists.keepClip(this, file, c.start + delay, c.end + delay, c.text.replace('\n', ' '), niceTitle());
                    }));
            m.item(R.drawable.ic_pl_repeat, "Loop a stretch…", "Several lines, round and round", stretchA >= 0 ? stretchB - stretchA + 1 + " lines" : null, this::stretch);
            m.item(R.drawable.ic_mn_mic, "Say it after them", "Record yourself and see how close you are", null, () -> chorus(false));
            m.item(R.drawable.ic_mn_mic, "Say it back", "Hear a line once, say it from memory, then compare", null, () -> chorus(true));
            m.item(R.drawable.ic_mn_edit, "Dictation", "A line plays, you type it or say it", null, this::dictation);
            m.head("Lines and cards");
            m.item(R.drawable.ic_pl_items, "All lines", null, main.size() + "", this::linesDialog);
            m.item(R.drawable.ic_mn_check, "Picked words…", "So many cards per video: the best words are chosen, you keep or skip each", !Picks.on() ? "off" : picks.chip().replace("picks ", ""), this::openPicks);
            m.item(R.drawable.ic_mn_cards, "Make cards from many lines…", "The marked ones, the new words, or lines with one new word", null, this::cardsMenu);
            if (app.pc() != null) m.item(R.drawable.ic_q_ask, "Talk about this episode", "Out loud, with the AI on the PC: it asks, you answer, it corrects you", null, this::talk);
            m.item(R.drawable.ic_mn_study, "Warm-up, wrap-up and grammar…", null, null, this::studyMenu);
            m.item(R.drawable.ic_pl_ffw, "Intro, credits, gaps, fast lines…", null, null, this::linesTools);
        }
        m.head("Picture");
        m.item(R.drawable.ic_pl_tv, video.onTv() ? "On " + Tv.now.name() + "…" : "Play on the TV…", video.onTv() ? null : "The phone keeps the lines and is the remote control", null, this::tv);
        if (queue != null && queue.length > 0) m.item(R.drawable.ic_pl_next, "Next episode", null, null, this::playNextInQueue);
        if (many || app.pc() != null) m.item(R.drawable.ic_mn_globe, "In another language…", "The other dub of this episode, at the same line", null, this::otherDub);
        if (many) m.item(R.drawable.ic_mn_clock, "Subtitle timing…", null, delay == 0 ? "on time" : String.format(Locale.ROOT, "%+.1f s", delay), this::delayDialog);
        m.item(R.drawable.ic_pl_fs, "Turn the picture", null, null, () -> action("rotate"));
        if (android.os.Build.VERSION.SDK_INT >= 26) m.item(R.drawable.ic_mn_pip, "Small window on top of other apps", null, null, this::smallWindow);
        m.item(R.drawable.ic_mn_picture, "Save a picture of this moment", null, null, this::screenshot);
        m.item(R.drawable.ic_mn_lock, "Lock the screen against touches", null, null, this::lock);
        m.item(R.drawable.ic_mn_help, "Guide to the player", "Every button, step by step", null, () -> { setUi(true); Guide.ask(this, getWindow().getDecorView(), "act:Player"); });
        Guide.on(m.show(), "playermenu");
    }

    private void cardsMenu() {
        Ui.choose(this, "Make cards from", new String[]{"The lines marked with ★", "The unknown words\nEach in the first line it is in", "Lines with exactly one unknown word"}, -1,
                k -> cardTool(k == 0 ? "marked" : k == 1 ? "words" : "one"));
    }

    /** Chorus with the line on screen. */
    private void chorus(boolean memory) {
        int i = main.isEmpty() ? -1 : Math.max(0, Subs.around(main, video.getCurrentPosition() / 1000.0 - delay));
        if (i < 0) { Ui.toast(this, "No line here"); return; }
        video.pause();
        double late = delay;
        android.net.Uri u = videoUri(file);
        if (memory) Chorus.memory(this, k -> u, main, i, k -> late); else Chorus.show(this, u, main, i, late);
    }

    /** Dictation from the line on screen on. */
    private void dictation() {
        int i = main.isEmpty() ? -1 : Math.max(0, Subs.around(main, video.getCurrentPosition() / 1000.0 - delay));
        if (i < 0) { Ui.toast(this, "No line here"); return; }
        video.pause();
        double late = delay;
        android.net.Uri u = videoUri(file);
        List<Subs.Cue> lines = new ArrayList<>(main);
        Dictate.show(this, lang, k -> u, lines, i, k -> late, (k, s) -> requestFor(lines.get(k), s));
    }

    /** The speaking partner, about what was seen so far (the whole episode when it has only begun). */
    void talk() {
        double t = video.getCurrentPosition() / 1000.0 - delay, end = main.isEmpty() ? 0 : main.get(main.size() - 1).end;
        video.pause();
        StringBuilder seen = new StringBuilder(), all = new StringBuilder();
        for (Subs.Cue c : main) { String s = c.text.replace('\n', ' ') + "\n"; all.append(s); if (c.start <= t) seen.append(s); }
        SpeakPartner.open(this, lang, niceTitle(), (seen.length() < 400 || t > end - 60 ? all : seen).toString(), "episode", file.getName(), null);
    }

    private void studyMenu() {
        Menu m = new Menu(this, "Study");
        for (String[] st : new String[][]{{"warmup", "Warm-up before a new episode"}, {"wrapup", "Wrap-up at the end"}})
            Menu.segRow(m.group(), st[1], Study.MODE_NAMES, Math.max(0, java.util.Arrays.asList(Study.MODES).indexOf(Study.mode(st[0]))), k -> app.prefs().edit().putString(st[0], Study.MODES[k]).apply());
        m.head("");
        m.item(R.drawable.ic_mn_check, "Wrap-up now", null, null, () -> Study.wrapup(this, lang, col, main, niceTitle(), i -> requestFor(main.get(i), main.get(i).text), () -> { }));
        m.item(R.drawable.ic_nav_letters, "Grammar points…", null, null, () -> Grammar.page(this));
        m.show();
    }

    // ---------------------------------------------------------------- the sleep timer (it goes on counting in headphone mode: Listen)
    private String sleepName() {
        if (Listen.sleepEnd) return "at the end";
        return Listen.sleepAt <= 0 ? "off" : Math.max(1, (Listen.sleepAt - System.currentTimeMillis() + 59999) / 60000) + " min left";
    }

    private void sleepMenu() {
        int[] min = {0, 5, 10, 15, 30, 45, 60, 90};
        String[] n = new String[min.length + 1];
        n[0] = "Off";
        for (int i = 1; i < min.length; i++) n[i] = min[i] + " minutes";
        n[min.length] = "At the end of this one";
        Ui.choose(this, Listen.sleepAt > 0 ? "Sleep timer: " + sleepName() : "Sleep timer", n, Listen.sleepEnd ? min.length : Listen.sleepAt > 0 ? min.length + 1 : 0, k -> {
            Listen.sleepEnd = k == min.length;
            Listen.sleepAt = k == 0 || k == min.length ? 0 : System.currentTimeMillis() + min[k] * 60000L;
            Ui.toast(this, k == 0 ? "Sleep timer off" : k == min.length ? "Stops at the end" : "Stops in " + min[k] + " minutes" + Nod.SAYS);
        });
    }

    private final Nod nod = new Nod(this, v -> { if (video != null) video.exo.volume(v); });

    private void sleepCheck() {
        if (Listen.sleepAt > 0 && System.currentTimeMillis() >= Listen.sleepAt) { Listen.sleepAt = 0; asleep(); nod.stop(); } else nod.step();
    }

    /** The time is up: it stops, and the screen may go off. */
    private void asleep() {
        if (video.isPlaying()) video.pause();
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        Ui.toast(this, "Sleep timer: stopped here");
    }

    /** Quick settings (the PC's ⚙): the switches and steps you reach for while watching. */
    private void quick() {
        LinearLayout l = Ui.col(this);
        l.setPadding(Ui.dp(this, 12), 0, Ui.dp(this, 12), Ui.dp(this, 16));
        android.app.Dialog[] d = new android.app.Dialog[1];
        // the speed first, as chips that apply at once (the PC's quick settings); "More…" is the full list
        l.addView(Ui.section(this, "Speed"));
        float[] fast = {0.7f, 0.8f, 0.9f, 1f, 1.1f, 1.25f, 1.5f, 2f};
        String[] fl = new String[fast.length];
        for (int i = 0; i < fast.length; i++) fl[i] = speedLabel(fast[i]);
        final LinearLayout speedBox = Ui.col(this);
        Runnable[] redraw = {null};
        redraw[0] = () -> {
            speedBox.removeAllViews();
            int cur = -1;
            for (int i = 0; i < fast.length; i++) if (Math.abs(fast[i] - speed) < 0.011f) cur = i;
            speedBox.addView(Kit.chips(this, fl, cur, i -> { setSpeed(fast[i]); redraw[0].run(); }));
            LinearLayout step = Ui.row(this);
            step.setPadding(0, Ui.dp(this, 8), 0, 0);
            step.addView(Ui.weight(Ui.button(this, "− 0,05", v -> { setSpeed(Math.max(0.25f, Math.round((speed - 0.05f) * 100) / 100f)); redraw[0].run(); }), 1));
            step.addView(Ui.weight(Ui.button(this, speedLabel(speed), v -> { Ui.dismiss(d[0]); speedMenu(); }), 1));
            step.addView(Ui.weight(Ui.button(this, "+ 0,05", v -> { setSpeed(Math.min(4f, Math.round((speed + 0.05f) * 100) / 100f)); redraw[0].run(); }), 1));
            speedBox.addView(step);
        };
        redraw[0].run();
        l.addView(speedBox);
        l.addView(Ui.section(this, "Sound"));
        LinearLayout gs = Ui.group(this);
        Loud.rows(gs, isPod() ? Loud.POD : Loud.VIDEO);
        l.addView(gs);
        l.addView(Ui.section(this, "Subtitles"));
        LinearLayout g = Ui.group(this);
        Runnable again = () -> { shown = -2; spanCache.clear(); if (adapter != null) adapter.notifyDataSetChanged(); };
        String[] sv = {"always", "paused", "i1", "paused_i1", "off"}, tv0 = {"always", "paused", "off"}, tn0 = {"Always", "Only while paused", "Never"},
                sn = {"Always", "Only while paused", "Only on lines with one unknown word (i+1)", "Only i+1 lines, and only while paused", "Never"};
        pickPref(g, "Subtitles show, held upright", "sub_vis", sv, sn, again);
        pickPref(g, "Translation shows, held upright", "tr_vis", tv0, tn0, again);
        pickPref(g, "Subtitles show, held sideways", "sub_vis" + SIDEWAYS, "sub_vis", sv, sn, again);
        pickPref(g, "Translation shows, held sideways", "tr_vis" + SIDEWAYS, "tr_vis", tv0, tn0, again);
        Ui.switchRow(g, "Blur the line until I tap it", "Try to hear it first; one tap shows it.", app.prefs().getBoolean(lk("sub_blur"), false),
                (b, on) -> { app.prefs().edit().putBoolean(lk("sub_blur"), on).apply(); unblurred = -1; again.run(); blurNow(shown); });
        Ui.switchRow(g, "Short meanings under the line (glosses)", "The new words' first meaning from your dictionaries.", glosses,
                (b, on) -> { glosses = on; app.prefs().edit().putBoolean(lk("glosses"), on).apply(); again.run(); });
        Ui.switchRow(g, "Karaoke: the words light up as they are said", null, karaoke, (b, on) -> { karaoke = on; app.prefs().edit().putBoolean(lk("karaoke"), on).apply(); kLast = -1; again.run(); });
        Ui.switchRow(g, "Black box behind the subtitles (full picture)", "Off: white letters with a shadow.", app.prefs().getBoolean("fs_bg", true), (b, on) -> {
            app.prefs().edit().putBoolean("fs_bg", on).apply();
            subText.box(on);
            subText.setShadowLayer(on ? 0 : 6, 0, 0, 0xFF000000);
        });
        WordSheet.popRows(g);
        Ui.switchRow(g, "Word colours", "Unknown words coloured, tap a word for its card.", col.colours, (b, on) -> {
            col.colours = on; app.prefs().edit().putBoolean(app.lk("colours"), on).apply(); col.forget(); spanCache.clear(); shown = -2; adapter.notifyDataSetChanged(); });
        LinearLayout sz = Ui.row(this);
        sz.addView(Ui.small(this, "A−", v -> sizeStep(-1)));
        sz.addView(Ui.small(this, "A+", v -> sizeStep(1)));
        Ui.srow(g, "Size", null, sz, null);
        l.addView(g);
        l.addView(Ui.section(this, "Pausing and speed"));
        LinearLayout gps = Ui.group(this);
        pickPref(gps, "Auto-pause", "pause_mode", new String[]{"off", "i1", "unknown", "all"},
                new String[]{"Off", "After lines with one unknown word", "After lines with unknown words", "After every line"}, () -> { pausedAt = -2; });
        pickIntPref(gps, "Then", "pause_resume", new int[]{0, 1, 2, 3, 5}, new String[]{"Stay paused", "Play on after 1 s", "After 2 s", "After 3 s", "After 5 s"}, 0);
        pickIntPref(gps, "Skip the gaps between lines", "gap_speed", new int[]{0, 2, 3, 4}, new String[]{"Off", "2× speed in the gaps", "3× in the gaps", "4× in the gaps"}, 0);
        Ui.pickRow(gps, "Picked words: so many cards per video", Picks.on() ? "On" : "Off", v -> { Ui.dismiss(d[0]); openPicks(); });
        Ui.switchRow(gps, "Auto-mine: a card for each line with one new word", "They wait in the Card tray.", automine, (b, on) -> { automine = on; app.prefs().edit().putBoolean(lk("automine"), on).apply(); });
        Ui.switchRow(gps, "Gestures on the picture", "Swipe sideways: the line before / after. Double tap at a side: some seconds back / on; in the middle: the line again. Hold: 2× speed. Up and down: brightness at the left, sound at the right.",
                app.prefs().getBoolean("player_gestures", true), (b, on) -> app.prefs().edit().putBoolean("player_gestures", on).apply());
        Ui.switchRow(gps, "Headphone mode: go on playing with the screen off", "The sound goes on from the lock screen; headphone buttons step the lines.",
                app.prefs().getBoolean("headphone_mode", true), (b, on) -> app.prefs().edit().putBoolean("headphone_mode", on).apply());
        Ui.switchRow(gps, "“Back” on the headphones marks the line", "With the screen off. Often three quick presses; a beep says the line is kept, and it comes back under Review. The star on the lock screen always marks.",
                app.prefs().getBoolean(Listen.MARK_KEY, false), (b, on) -> app.prefs().edit().putBoolean(Listen.MARK_KEY, on).apply());
        l.addView(gps);
        l.addView(Ui.section(this, "Controls and look"));
        LinearLayout g4 = Ui.group(this);
        int[] hs = {2, 3, 5, 8, 0};
        String[] hn = {"After 2 s", "After 3 s", "After 5 s", "After 8 s", "Never (they stay)"};
        int hk = 1;
        for (int k = 0; k < hs.length; k++) if (hs[k] == app.prefs().getInt("ui_hide_s", 3)) hk = k;
        int hk0 = hk;
        Ui.pickRow(g4, "Controls go while it plays", hn[hk0], v -> Ui.choose(this, "Controls go while it plays", hn, hk0, w -> { app.prefs().edit().putInt("ui_hide_s", hs[w]).apply(); Ui.setValue(v, hn[w]); }));
        Menu.segRow(g4, "Double tap and the arrows skip", new String[]{"5 s", "10 s", "15 s", "30 s"}, skipIndex(), k -> app.prefs().edit().putInt("skip_s", SKIPS[k]).apply());
        Ui.pickRow(g4, "The third button (held upright)", THIRD_NAMES[Math.max(0, java.util.Arrays.asList(THIRD_KEYS).indexOf(thirdFn))], v -> { Ui.dismiss(d[0]); thirdPick(); });
        Ui.pickRow(g4, "Layout", LAYOUT_NAMES[java.util.Arrays.asList(LAYOUTS).indexOf(layout())], v -> { Ui.dismiss(d[0]); layoutMenu(); });
        l.addView(g4);
        l.addView(Ui.section(this, "Playback"));
        LinearLayout g2 = Ui.group(this);
        Ui.pickRow(g2, "Mode", modeName(), v -> { Ui.dismiss(d[0]); modeMenu(); });
        if (prime) {
            boolean unkOnly = "unk".equals(app.prefs().getString(lk("prime_when"), app.prefs().getString("prime_when", "all")));
            Ui.switchRow(g2, "Primed only on lines with a new word", "Off: every line is primed.", unkOnly, (b, on) -> {
                app.prefs().edit().putString(lk("prime_when"), on ? "unk" : "all").apply();
                if (on) qualify(Math.max(0, lastLine));
            });
        }
        int times = app.prefs().getInt(lk("loop_times"), app.prefs().getInt("loop_times", 1));
        String[] tn = {"1 time", "2 times", "3 times", "5 times", "until I go on"};
        int[] tv = {1, 2, 3, 5, 0};
        int ci = 0;
        for (int i = 0; i < tv.length; i++) if (tv[i] == times) ci = i;
        final int cur = ci;
        Ui.pickRow(g2, "Say a line again", tn[cur], v -> { Ui.dismiss(d[0]); Ui.choose(this, "Say a line again", tn, cur, i -> app.prefs().edit().putInt(lk("loop_times"), tv[i]).apply()); });
        l.addView(g2);
        if (getResources().getConfiguration().orientation == android.content.res.Configuration.ORIENTATION_PORTRAIT) {
            l.addView(Ui.section(this, "Layout"));
            LinearLayout g3 = Ui.group(this);
            Ui.switchRow(g3, "Video on top, the lines below", "Off: the picture fills the screen.", app.prefs().getBoolean("player_stack", true), (b, on) -> { app.prefs().edit().putBoolean("player_stack", on).apply(); arrange(); });
            l.addView(g3);
        }
        d[0] = Ui.sheet(this, "Player settings", Ui.scroll(this, l), false);
    }

    private void sizeStep(int dir) {
        if (lines()) {
            listSp = Math.max(13, Math.min(30, listSp + dir * 2));
            app.prefs().edit().putFloat("list_sp", listSp).apply();
            adapter.notifyDataSetChanged();
            return;
        }
        float s = subText.getTextSize() / getResources().getDisplayMetrics().scaledDensity;
        s = Math.max(14, Math.min(34, s + dir * 3));
        app.prefs().edit().putFloat("sub_sp", s).apply();
        subText.setTextSize(s);
        trText.setTextSize(Math.max(12, s - 6));
    }

    static String speedLabel(float s) { return (s == (int) s ? String.valueOf((int) s) : String.valueOf(s)) + "×"; }

    private void applySpeed() { video.speed(gapRate > 0 ? gapRate : effSpeed > 0 ? effSpeed : speed); }

    private void setDelay(double d) {
        delay = Math.round(d * 10) / 10.0;
        app.prefs().edit().putFloat("delay_" + file.getName(), (float) delay).apply();
        shown = -2;
    }

    private void delayDialog() {
        LinearLayout box = Ui.col(this);
        box.setPadding(Ui.dp(this, 16), Ui.dp(this, 8), Ui.dp(this, 16), 0);
        TextView info = Ui.text(this, "", 16, Ui.TEXT);
        Runnable draw = () -> info.setText(delay == 0 ? "The subtitles are on time" : String.format(Locale.ROOT, "Subtitles come %.1f s %s", Math.abs(delay), delay > 0 ? "later" : "earlier"));
        draw.run();
        box.addView(info);
        LinearLayout r = Ui.row(this);
        double[] steps = {-1, -0.1, 0.1, 1};
        for (double st : steps) r.addView(Ui.weight(Ui.button(this, (st > 0 ? "+" : "−") + Math.abs(st) + " s", v -> { setDelay(delay + st); draw.run(); }), 1));
        box.addView(r);
        box.addView(Ui.hint(this, "If the words come before the sound, use + ; if they come after, use −. The setting is kept for this video."));
        android.app.AlertDialog.Builder b = Ui.dialog(this).setTitle("Subtitle timing").setView(box).setPositiveButton("OK", null).setNeutralButton("Reset", (d, w) -> setDelay(0));
        if (delay != 0) b.setNegativeButton("Write it into the file", (d, w) -> {          // the PC's "write the delay you set": the file itself is then on time
            main = Subs.shift(main, delay);
            double was = delay;
            setDelay(0);
            writeSubs();
            Ui.toast(this, String.format(Locale.ROOT, "Every line moved %+.1f s in the file", was));
        });
        Guide.on(b.show(), "sheet:Subtitle timing");
    }

    private void linesDialog() {
        if (main.isEmpty()) { Ui.toast(this, "No subtitles to list"); return; }
        String[] items = new String[main.size()];
        for (int i = 0; i < items.length; i++) items[i] = Ui.time(main.get(i).start) + "  " + main.get(i).text.replace('\n', ' ');
        int now = Math.max(0, Subs.around(main, video.getCurrentPosition() / 1000.0 - delay));
        android.app.AlertDialog dlg = Ui.dialog(this).setTitle("All lines (" + items.length + ")").setItems(items, (d, i) -> jump(i))
                .setNeutralButton("Unknown words", (d, w) -> unknownWords()).create();
        dlg.getListView().setFastScrollEnabled(true);
        dlg.getListView().setOnItemLongClickListener((av, v, pos, id) -> { dlg.dismiss(); editLine(pos); return true; });      // hold a line: edit it
        dlg.show();
        dlg.getListView().setSelection(now);
    }

    /** The words of this video you do not know yet, most frequent first (the PC's "Make cards" list): tap one for its card in the first line it is in. */
    private void unknownWords() {
        if (main.isEmpty()) return;
        Ui.toast(this, "Counting the unknown words…");
        app.bg(() -> {
            java.util.Map<String, int[]> found = new java.util.LinkedHashMap<>();       // word -> {count, first line}
            java.util.Map<String, Boolean> state = new java.util.HashMap<>();
            for (int i = 0; i < main.size(); i++) {
                String text = main.get(i).text;
                java.util.Set<String> inLine = new java.util.HashSet<>();
                for (int[] w : Subs.words(text)) {
                    String word = text.substring(w[0], w[1]).toLowerCase(Locale.ROOT);
                    if (word.length() < 2 || !inLine.add(word)) continue;
                    Boolean unk = state.get(word);
                    if (unk == null) { unk = col.state(word).equals("u"); state.put(word, unk); }
                    if (!unk) continue;
                    int[] c = found.get(word);
                    if (c == null) found.put(word, new int[]{1, i}); else c[0]++;
                }
            }
            List<java.util.Map.Entry<String, int[]>> top = new ArrayList<>(found.entrySet());
            top.sort((a, b) -> b.getValue()[0] != a.getValue()[0] ? Integer.compare(b.getValue()[0], a.getValue()[0]) : Integer.compare(a.getValue()[1], b.getValue()[1]));
            if (top.size() > 80) top = new ArrayList<>(top.subList(0, 80));
            final List<java.util.Map.Entry<String, int[]>> list = top;
            app.post(() -> {
                if (list.isEmpty()) { Ui.alert(this, "Unknown words", "No unknown words in these subtitles."); return; }
                String[] items = new String[list.size()];
                for (int i = 0; i < items.length; i++) items[i] = list.get(i).getKey() + "   ×" + list.get(i).getValue()[0];
                Ui.choose(this, found.size() + " unknown words, most frequent first", items, -1, i -> {
                    int line = list.get(i).getValue()[1];
                    String w = list.get(i).getKey();
                    video.pause();
                    tapped(w, 0, main.get(line).text, main.get(line));
                });
            });
        });
    }

    private int nextAfter(double t) { for (int i = 0; i < main.size(); i++) if (main.get(i).start > t) return i; return -1; }

    /** Primed listening, every 120 ms: a new line pauses for its translation, then plays without text, then the text shows. */
    private void primeStep(int i, double t) {
        if ("listen".equals(primePhase) && (i != primeLine || t - delay >= main.get(primeLine).end - 0.05)) { primePhase = ""; shown = -2; return; }   // the line is over: its text shows
        if (i >= 0 && i != primeLine && (t - delay) - main.get(i).start < 0.6 && video.isPlaying()) {
            primeLine = i;
            qualify(i + 1);
            if (!primes(i)) { primePhase = ""; return; }
            String tr = trFor(main.get(i));
            if (tr.isEmpty()) { primePhase = "listen"; shown = -2; return; }       // no translation to read: straight to listening
            primePhase = "read"; shown = -2;
            video.pause();
            final int line = i;
            h.postDelayed(() -> { if ("read".equals(primePhase) && primeLine == line && !isFinishing()) { primePhase = "listen"; shown = -2; video.start(); } }, readMs(tr));
        }
    }

    // ---------------------------------------------------------------- a stretch of lines, round and round
    private void stretch() {
        if (main.isEmpty()) { Ui.toast(this, "No subtitles to choose lines from"); return; }
        int now = Math.max(0, Subs.around(main, video.getCurrentPosition() / 1000.0 - delay));
        boolean on = stretchA >= 0;
        Stretch.show(this, main, on ? stretchA : now, on ? stretchB : now + 2, on, this::loopLines, () -> { loopUntil = -1; endStretch(); });
    }

    void loopLines(int from, int to) {
        stretchA = Math.max(0, from); stretchB = Math.min(main.size() - 1, to);
        loopFrom = main.get(stretchA).start + delay - 0.15;
        loopUntil = main.get(stretchB).end + delay + 0.1;
        loopLeft = 0; loopOn = false; resting = false;
        primeLine = -1; primePhase = ""; shown = -2; pausedAt = -2;
        for (Timeline x : new Timeline[]{tl, tl2}) x.stretch((int) (loopFrom * 1000), (int) (loopUntil * 1000));
        video.seekTo((int) (Math.max(0, loopFrom) * 1000));
        video.start();
        if (adapter != null) adapter.notifyDataSetChanged();
    }

    /** The end of the stretch: from its start again, after the quiet you chose. */
    private void round() {
        int g = Stretch.gap(), a = stretchA;
        long ms = g < 0 ? (long) ((loopUntil - loopFrom) * 1000 / Math.max(0.25f, speed)) : g * 1000L;
        Runnable again = () -> {
            resting = false;
            if (isFinishing() || video == null || stretchA != a || loopUntil < 0) return;
            pausedAt = -2; shown = -2;
            video.seekTo((int) (Math.max(0, loopFrom) * 1000));
            if (!sheetUp) video.start();
        };
        if (ms <= 0) { again.run(); return; }
        resting = true;
        video.pause();
        h.postDelayed(again, ms);
    }

    private void endStretch() {
        stretchA = stretchB = -1; resting = false;
        for (Timeline x : new Timeline[]{tl, tl2}) x.stretch(-1, -1);
        if (adapter != null) adapter.notifyDataSetChanged();
        statusUpdate();
    }

    private void jump(int i) {
        if (i < 0 || i >= main.size()) return;
        if (stretchA < 0 || i < stretchA || i > stretchB) loopUntil = -1;                  // (a stretch goes on while you stay in it)
        primeLine = -1; primePhase = "";
        unhear();
        video.seekTo((int) (Math.max(0, main.get(i).start + delay - 0.05) * 1000));
        shown = -2;
        video.start();
    }

    /** Everything about the subtitles in one place (CC): how they look, what they show, their size, the files, the timing. It applies at once. */
    private void subsDialog() {
        List<File> subs = subsOf(file);
        if (subs.isEmpty()) { Ui.alert(this, "Subtitles", "There is no subtitle file (.srt, .vtt, .ass) with this video. Add the subtitle files with the video (Videos → Add a video, choose both), copy it from the PC with its subtitles, or long-press the video in the Videos tab → “Find subtitles on the internet”."); return; }
        Menu m = new Menu(this, "Subtitles");
        boolean port = getResources().getConfiguration().orientation == android.content.res.Configuration.ORIENTATION_PORTRAIT;
        LinearLayout g = m.group();
        Menu.segRow(g, "The lines look like", LOOK_NAMES, java.util.Arrays.asList(LOOKS).indexOf(look), k -> { setLook(LOOKS[k]);
            if (!lines()) Ui.toast(this, port ? "Shown when the lines are under the picture (Layout: Classic)" : "Shown when the lines are beside the picture"); });
        Menu.segRow(g, "They show", SHOW_NAMES, Math.max(0, java.util.Arrays.asList(SHOW_KEYS).indexOf(subView)), k -> setSubView(SHOW_KEYS[k]));
        LinearLayout sz = Ui.row(this);
        android.widget.Button less = Ui.small(this, "A−", v -> sizeStep(-1)), more = Ui.small(this, "A+", v -> sizeStep(1));
        less.setContentDescription("Smaller text"); more.setContentDescription("Bigger text");
        sz.addView(less);
        LinearLayout.LayoutParams mp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        mp.leftMargin = Ui.dp(this, 8);
        sz.addView(more, mp);
        Ui.srow(g, "Text size", null, sz, null);
        Ui.switchRow(g, "Follow the line being said", "Off: the list stays where you scroll it.", follow, (b, on) -> { follow = on; app.prefs().edit().putBoolean("sub_follow", on).apply(); if (on) { userScrolled = 0; toLine(true); } });
        Ui.switchRow(g, "Held sideways: the lines beside the picture", null, app.prefs().getBoolean("sub_side", false), (b, on) -> { app.prefs().edit().putBoolean("sub_side", on).apply(); arrange(); });
        String[] names = new String[subs.size()];
        for (int i = 0; i < names.length; i++) names[i] = subs.get(i).getName();
        m.head("The language you learn");
        int cur = mainFile == null ? -1 : java.util.Arrays.asList(names).indexOf(mainFile.getName());
        Menu.radios(m.group(), names, null, cur, i -> {
            String t = secondFile == null ? "-" : secondFile.getName();          // the translation stays the one it was
            app.prefs().edit().putString("sub_" + file.getName(), names[i]).putString("sub2_" + file.getName(), t).apply();
            loadSubs();
            shown = -2;
        });
        String[] two = new String[names.length + 1];
        two[0] = "None";
        System.arraycopy(names, 0, two, 1, names.length);
        m.head("Translation");
        Menu.radios(m.group(), two, null, secondFile == null ? 0 : java.util.Arrays.asList(two).indexOf(secondFile.getName()), j -> {
            app.prefs().edit().putString("sub2_" + file.getName(), j == 0 ? "-" : two[j]).apply();
            loadSubs();
            shown = -2;
        });
        m.head("");
        m.item(R.drawable.ic_mn_clock, "Timing…", "When the words come before or after the sound", delay == 0 ? "on time" : String.format(Locale.ROOT, "%+.1f s", delay), this::delayDialog);
        m.item(R.drawable.ic_pl_tune, "More: glosses, karaoke, blur, when they show…", null, null, this::quick);
        m.show();
    }

    private String[] queue;                                  // the videos to play after this one (a series, a playlist)


    /** At the end of a video: the next of its series or playlist starts. */
    private void playNextInQueue() {
        if (Listen.sleepEnd) { Listen.sleepEnd = false; asleep(); return; }              // the sleep timer: it stops here
        if (isFinishing()) return;
        if (app.prefs().getBoolean("vdone_" + file.getName(), false) && Later.over(this, file.getName())) { finish(); return; }      // it was from the listening queue, which goes on as sound
        if (queue == null || queue.length == 0) return;
        Intent i = new Intent(this, Player.class);
        i.putExtra("path", queue[0]);
        if (queue.length > 1) i.putExtra("queue", java.util.Arrays.copyOfRange(queue, 1, queue.length));
        startActivity(i);
        finish();
    }

    private boolean tickFailed;

    // ---- tools that work on many lines at once: intro / credits, fast lines, gaps, the picture under the finger on the timeline ----

    private float effSpeed = -1;
    private boolean introDone, outDone;
    private long gapCool;
    private ImageView prev;
    private volatile int scrubWant = -1;
    private android.media.MediaMetadataRetriever scrubR;
    private final java.util.concurrent.ExecutorService scrubEx = java.util.concurrent.Executors.newSingleThreadExecutor();

    /** This episode goes on somewhere else (its other dub): no headphone mode takes over. */
    void sayGoodbye() { if (video != null) video.pause(); }

    private void otherDub() {
        double now = video.getCurrentPosition() / 1000.0;
        int k = main.isEmpty() ? -1 : Subs.around(main, now - delay);
        if (k >= 0 && k < main.size() && Math.abs(main.get(k).start + delay - now) < 30) now = Math.max(0, main.get(k).start + delay - 0.2);      // the line you are on, from its start
        List<String> tracks = new ArrayList<>();
        for (Exo.Sound s : video.exo.sounds()) if (s.plays) tracks.add(s.lang);
        video.pause();
        DubSwitch.show(this, file, lang, tracks.size() > 1 ? tracks : new ArrayList<>(), now);
    }

    String showKey() { String sh = epOf(file).show; return sh.isEmpty() ? "" : com.batchmine.pocket.core.Shows.key(sh); }

    private void finishVideo() {
        if (picks != null && !Listen.sleepEnd && !inPip && lockBox == null && picks.atEnd()) return;       // the picked words from earlier in the video first
        app.prefs().edit().putBoolean("vdone_" + file.getName(), true).putFloat("vpos_" + file.getName(), 0).putLong("vpost_" + file.getName(), System.currentTimeMillis()).apply();
        Grammar.seen(lang, Vids.forPc(file), niceTitle(), main);              // the grammar points met: to the PC's Grammar page at the next sync
        if (!main.isEmpty() && !Study.mode("wrapup").equals("off")) {      // the wrap-up: words to mine, grammar, a quiz (8 Dec 2026)
            Study.wrapup(this, lang, col, main, niceTitle(), i -> requestFor(main.get(i), main.get(i).text), this::playNextInQueue);
            return;
        }
        playNextInQueue();
    }

    private boolean warmAsked;

    private String niceTitle() {
        com.batchmine.pocket.core.Shows.Ep e = epOf(file);
        String own = app.prefs().getString("vtitle_" + file.getName(), "");
        String t = !e.show.isEmpty() ? e.show + (e.episode >= 0 ? " · " + e.longLabel() : "") : com.batchmine.pocket.core.Shows.pretty(videoName(file));
        return own.isEmpty() ? t : t + " · " + own;
    }

    /** The warm-up's ▶ Hear: one line of the episode, then a pause. */
    void hearLine(int i) {
        if (video == null || i < 0 || i >= main.size()) return;
        Subs.Cue c = main.get(i);
        video.seekTo((int) (Math.max(0, c.start + delay - 0.25) * 1000));
        video.start();
        long ms = (long) ((c.end - c.start + 0.5) * 1000 / Math.max(0.5f, speed));
        app.ui.postDelayed(() -> { if (video != null && video.isPlaying()) video.pause(); }, ms);
    }

    private void manyLines(int i, double t, int pos) {
        android.content.SharedPreferences pr = app.prefs();
        String sk = showKey();
        if (!sk.isEmpty() && !dragging) {
            float in = pr.getFloat("skipin_" + sk, 0), out = pr.getFloat("skipout_" + sk, 0);
            if (!introDone) { introDone = true; if (in > 0 && pos < in * 1000 - 500) { video.seekTo((int) (in * 1000)); shown = -2; return; } }
            int dur = video.getDuration();
            if (!outDone && out > 0 && dur > 0 && pos >= dur - out * 1000 && video.isPlaying()) {
                outDone = true;
                if (queue != null && queue.length > 0) finishVideo(); else video.seekTo(Math.max(0, dur - 1000));
                return;
            }
        }
        float slow = pr.getFloat(lk("slowfast"), 0), want = speed;
        if (slow > 0 && i >= 0 && loopUntil < 0) {
            Subs.Cue c = main.get(i);
            double len = Math.max(0.3, c.end - c.start);
            if (c.text.replaceAll("<[^>]*>|\\s+", "").length() / len > slow) want = Math.max(0.25f, speed * pr.getFloat(lk("slowfactor"), 0.8f));
        }
        if (Math.abs(want - effSpeed) > 0.001f && !(effSpeed < 0 && want == speed)) { effSpeed = want; applySpeed(); }
        if (pr.getBoolean(lk("gapskip"), false) && i < 0 && !main.isEmpty() && loopUntil < 0 && !prime && video.isPlaying() && System.currentTimeMillis() > gapCool) {
            double tt = t - delay, gap = pr.getFloat(lk("gapmin"), 2f);
            for (int n = Math.max(0, lastLine - 1); n < main.size(); n++) {
                double st = main.get(n).start;
                if (st > tt) {
                    if (st - tt > gap) { gapCool = System.currentTimeMillis() + 1500; video.seekTo((int) ((st + delay - 0.4) * 1000)); }
                    break;
                }
            }
        }
    }

    private void scrub(int ms) {
        scrubWant = ms;
        if (ms < 0) { prev.setVisibility(View.GONE); return; }
        Timeline vis = stacked ? tl2 : tl;
        int w = Math.max(1, vis.getWidth()), dur = Math.max(1, video.getDuration());
        int[] at0 = new int[2], at1 = new int[2];
        vis.getLocationInWindow(at0); root.getLocationInWindow(at1);
        float x = at0[0] - at1[0] + (float) ms / dur * w - prev.getLayoutParams().width / 2f;
        prev.setTranslationX(Math.max(0, Math.min(root.getWidth() - prev.getLayoutParams().width, x)));
        FrameLayout.LayoutParams pvl = (FrameLayout.LayoutParams) prev.getLayoutParams();
        if (stacked) { pvl.gravity = Gravity.TOP | Gravity.START; pvl.topMargin = Math.max(Ui.dp(this, 8), videoBox.getLayoutParams().height - prev.getLayoutParams().height - Ui.dp(this, 8)); pvl.bottomMargin = 0; }
        else { pvl.gravity = Gravity.BOTTOM | Gravity.START; pvl.topMargin = 0; pvl.bottomMargin = ctl.getHeight() + Ui.dp(this, 8); }
        prev.requestLayout();
        prev.setVisibility(View.VISIBLE);
        scrubEx.execute(() -> {
            if (scrubWant != ms) return;
            try {
                if (scrubR == null) { scrubR = new android.media.MediaMetadataRetriever(); scrubR.setDataSource(this, videoUri(file)); }
                android.graphics.Bitmap b = scrubR.getFrameAtTime(ms * 1000L, android.media.MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
                if (b == null) return;
                if (b.getWidth() > 352) b = android.graphics.Bitmap.createScaledBitmap(b, 352, Math.max(1, Math.round(b.getHeight() * 352f / b.getWidth())), true);
                android.graphics.Bitmap fb = b;
                if (scrubWant == ms) runOnUiThread(() -> prev.setImageBitmap(fb));
            } catch (RuntimeException e) { /* a video the phone cannot cut pictures from: no preview */ }
        });
    }

    private TextView toolChip(String label, boolean on, Runnable then) {
        TextView t = Ui.text(this, label, 15, on ? Ui.ON_ACC : Ui.TEXT);
        t.setGravity(Gravity.CENTER);
        t.setPadding(Ui.dp(this, 14), Ui.dp(this, 9), Ui.dp(this, 14), Ui.dp(this, 9));
        t.setBackground(Ui.round(on ? Ui.ACCENT : Ui.mix(Ui.BG, Ui.TEXT, 0.10f), Ui.dp(this, 99)));
        if (on) t.setTypeface(Ui.bold());
        t.setOnClickListener(x -> then.run());
        return t;
    }

    /** A line you replay was too fast: its characters per second are kept (the last 40, per language) so the limit for "Slow down fast lines" can be suggested. */
    private void learnHard(Subs.Cue c) {
        double len = Math.max(0.3, c.end - c.start);
        double cps = c.text.replaceAll("<[^>]*>|\\s+", "").length() / len;
        if (cps < 4 || cps > 40) return;
        String[] old = app.prefs().getString(lk("hard_cps"), "").split(",");
        StringBuilder sb = new StringBuilder();
        int from = Math.max(0, old.length - 39);
        for (int k = from; k < old.length; k++) if (!old[k].isEmpty()) sb.append(old[k]).append(',');
        sb.append(String.format(Locale.ROOT, "%.1f", cps));
        app.prefs().edit().putString(lk("hard_cps"), sb.toString()).apply();
    }

    /** The limit suggested by the replays: a little below the typical speed of the lines you replayed (null: too few replays yet). */
    private Float suggestedLimit() {
        String[] a = app.prefs().getString(lk("hard_cps"), "").split(",");
        java.util.List<Float> v = new ArrayList<>();
        for (String x : a) { try { v.add(Float.parseFloat(x)); } catch (NumberFormatException ignored) { /* empty */ } }
        if (v.size() < 5) return null;
        java.util.Collections.sort(v);
        float q = v.get(v.size() / 4);                                  // the slower quarter: most lines you replay are at least this fast
        return Math.max(8f, Math.round(q - 1f));
    }

    /** Compares this episode's subtitles with those of other episodes of the series: the shared song / recap at the start is the intro, a shared stretch at the end the credits. */
    private void autoIntro() {
        String sk = showKey();
        if (sk.isEmpty()) { Ui.toast(this, "This video is not named like an episode of a series"); return; }
        if (main.isEmpty()) { Ui.toast(this, "This video has no subtitles to compare"); return; }
        final java.util.List<Subs.Cue> mine = new ArrayList<>(main);
        final double dur = video.getDuration() / 1000.0;
        Ui.toast(this, "Comparing with the other episodes…");
        app.bg(() -> {
            File[] all = app.videoDir().listFiles();
            int tried = 0;
            if (all != null) for (File v : all) {
                if (v.equals(file) || !isVideo(v.getName()) || !showKey().equals(com.batchmine.pocket.core.Shows.key(epOf(v).show))) continue;
                String stem = v.getName().replaceAll("\\.[^.]+$", "");
                for (File sf : all) {
                    String n = sf.getName().toLowerCase(Locale.ROOT);
                    if (!(n.endsWith(".srt") || n.endsWith(".vtt") || n.endsWith(".ass") || n.endsWith(".ssa")) || !sf.getName().startsWith(stem)) continue;
                    java.util.List<Subs.Cue> other;
                    try { other = Subs.parse(Subs.decode(Files.readAllBytes(sf.toPath()), SubLang.of(sf.getName(), lang))); } catch (IOException | RuntimeException ex) { continue; }
                    if (other.isEmpty()) continue;
                    tried++;
                    double[] in = com.batchmine.pocket.core.IntroFinder.intro(other, mine);
                    double[] cr = com.batchmine.pocket.core.IntroFinder.credits(other, other.get(other.size() - 1).end + 90, mine, dur);
                    if (in == null && cr == null) break;                 // nothing shared with this one: try the next episode
                    android.content.SharedPreferences.Editor e = app.prefs().edit();
                    StringBuilder msg = new StringBuilder();
                    if (in != null) { e.putFloat("skipin_" + sk, (float) (in[1] + 0.5)); msg.append("Intro ").append(Ui.time(in[0])).append(" – ").append(Ui.time(in[1])); }
                    if (cr != null && dur - cr[0] > 20) { e.putFloat("skipout_" + sk, (float) (dur - cr[0])); msg.append(msg.length() > 0 ? "\n" : "").append("Credits from ").append(Ui.time(cr[0])); }
                    e.apply();
                    String m = msg + "\n\nfound by comparing with " + com.batchmine.pocket.core.Shows.pretty(videoName(v)) + ". They are skipped in every episode from now on.";
                    app.post(() -> Ui.alert(this, "Found", m));
                    return;
                }
            }
            int t = tried;
            app.post(() -> Ui.alert(this, "Nothing found", t == 0 ? "No other episode of this series with subtitles is on the phone to compare with." : "The subtitles of " + t + " other episode(s) share no song or recap lines with this one. Mark the intro by hand instead."));
        });
    }

    private void linesTools() {
        android.content.SharedPreferences pr = app.prefs();
        String sk = showKey();
        LinearLayout l = Ui.col(this);
        l.setPadding(Ui.dp(this, 12), 0, Ui.dp(this, 12), Ui.dp(this, 16));
        android.app.Dialog[] d = new android.app.Dialog[1];
        double now = video.getCurrentPosition() / 1000.0;
        if (!sk.isEmpty()) {
            float in = pr.getFloat("skipin_" + sk, 0), out = pr.getFloat("skipout_" + sk, 0);
            l.addView(menuHead("Every episode of " + epOf(file).show));
            l.addView(menuRow("The intro ends here (" + Ui.time(now) + ")", in > 0 ? "now at " + Ui.time(in) : "", false,
                    () -> { pr.edit().putFloat("skipin_" + sk, (float) now).apply(); Ui.toast(this, "The intro is skipped from now on"); }, d));
            l.addView(menuRow("The credits start here", out > 0 ? Ui.time(out) + " before the end" : "", false, () -> {
                double left = (video.getDuration() - video.getCurrentPosition()) / 1000.0;
                if (left < 3) Ui.toast(this, "Go to where the credits begin first");
                else { pr.edit().putFloat("skipout_" + sk, (float) left).apply(); Ui.toast(this, "The credits are skipped from now on"); }
            }, d));
            l.addView(menuRow("Find them by comparing with another episode", "", false, this::autoIntro, d));
            if (in > 0 || out > 0) l.addView(menuRow("Forget intro and credits", "", false, () -> pr.edit().remove("skipin_" + sk).remove("skipout_" + sk).apply(), d));
        } else l.addView(Ui.hint(this, "Intro and credits skipping works for videos named like a series (Show S01E02)."));
        l.addView(menuHead("Slow down fast lines"));
        l.addView(Ui.hint(this, "Lines with more characters per second than this play slower. Counted per language."));
        Float sug = suggestedLimit();
        int nHard = app.prefs().getString(lk("hard_cps"), "").isEmpty() ? 0 : app.prefs().getString(lk("hard_cps"), "").split(",").length;
        if (sug != null) l.addView(menuRow("Learned from your replays: " + (int) (float) sug + " per second", "use it", false,
                () -> { app.prefs().edit().putFloat(lk("slowfast"), sug).apply(); effSpeed = -1; Ui.toast(this, "Lines faster than " + (int) (float) sug + "/s are slowed"); }, d));
        else l.addView(Ui.hint(this, "Replay lines that were too fast (“Say this line again”): after five of them the app suggests a limit (" + nHard + " so far)."));
        Flow f = new Flow(this, 8);
        float cur = pr.getFloat(lk("slowfast"), 0);
        float[] cps = {0, 13, 16, 19, 23};
        for (float c : cps) f.addView(toolChip(c == 0 ? "Off" : (int) c + "/s", c == cur, () -> { pr.edit().putFloat(lk("slowfast"), c).apply(); Ui.dismiss(d[0]); linesTools(); }));
        l.addView(f);
        if (cur > 0) {
            l.addView(menuHead("…to this much of your speed"));
            Flow g = new Flow(this, 8);
            float fc = pr.getFloat(lk("slowfactor"), 0.8f);
            for (float x : new float[]{0.9f, 0.8f, 0.7f, 0.6f}) g.addView(toolChip(String.valueOf(x).replace('.', ','), Math.abs(x - fc) < 0.01f, () -> { pr.edit().putFloat(lk("slowfactor"), x).apply(); effSpeed = -1; Ui.dismiss(d[0]); linesTools(); }));
            l.addView(g);
        }
        l.addView(menuHead("Gaps between lines"));
        LinearLayout grp = Ui.group(this);
        Ui.switchRow(grp, "Skip the silence between lines", "Jumps to just before the next line.", pr.getBoolean(lk("gapskip"), false),
                (b, on) -> pr.edit().putBoolean(lk("gapskip"), on).apply());
        l.addView(grp);
        l.addView(Ui.hint(this, "Only gaps longer than:"));
        Flow gg = new Flow(this, 8);
        float gm = pr.getFloat(lk("gapmin"), 2f);
        for (float x : new float[]{1.5f, 2f, 3f, 5f, 8f}) gg.addView(toolChip(String.valueOf(x).replace('.', ',').replace(",0", "") + " s", Math.abs(x - gm) < 0.01f, () -> { pr.edit().putFloat(lk("gapmin"), x).apply(); Ui.dismiss(d[0]); linesTools(); }));
        l.addView(gg);
        l.addView(Ui.hint(this, "Drag along the timeline to see the picture under your finger."));
        d[0] = Ui.sheet(this, "Many lines", Ui.scroll(this, l), true);
    }

    private final Runnable ticker = this::tick;

    private void tick() {
        h.removeCallbacks(ticker);                             // (only one at a time)
        if (isFinishing() || video == null) return;
        try {
            if (hearTo >= 0) {                                        // the word card plays the line again: nothing else happens meanwhile
                if (video.getCurrentPosition() >= hearTo || System.currentTimeMillis() > hearLate) heard();
                h.postDelayed(ticker, 40);
                return;
            }
            if (sheetUp && video.isPlaying()) video.pause();          // whatever started it (a repeat, primed listening, the end of a seek)
            int pos = video.getCurrentPosition();
            if (video.onTv()) tvAt = pos;
            double t = pos / 1000.0;
            playState(video.isPlaying(), pos);
            tl.set(pos, video.getDuration());
            tl2.set(pos, video.getDuration());
            if (!tl2.dragging() && !tl.dragging()) timesText(pos);
            sleepCheck();
            pipStep();
            statusUpdate();
            {                                                        // the controls go when the video plays and nobody touches the screen (the PC hides them too), in every layout
                int hideMs = hideAfterMs();
                if (!video.isPlaying() || video.onTv() || "read".equals(primePhase) || hideMs <= 0 || System.currentTimeMillis() - lastTouch < hideMs) { if (!uiOn) setUi(true); }
                else if (uiOn) setUi(false);
            }
            if (playIcon != null) playIcon.setImageResource(video.isPlaying() ? R.drawable.ic_pl_pause : R.drawable.ic_pl_play);
            if (playIcon2 != null) playIcon2.setImageResource(video.isPlaying() ? R.drawable.ic_pl_pause : R.drawable.ic_pl_play);
            if (loopUntil < 0 && stretchA >= 0) endStretch();
            if (loopUntil > 0 && t >= loopUntil && stretchA >= 0) { if (!resting) round(); }
            else if (loopUntil > 0 && t >= loopUntil) {
                if (loopLeft == 0 || --loopLeft > 0) video.seekTo((int) (Math.max(0, loopFrom) * 1000));
                else loopUntil = -1;                           // played as often as asked: on with the film
            }
            int i = Subs.at(main, t - delay);
            manyLines(i, t, pos);
            if (prime && loopUntil < 0) primeStep(i, t);
            int pick = picks == null ? -1 : picks.tick(t - delay, video.isPlaying(), !dragging && !sheetUp && loopUntil < 0 && lockBox == null && !inPip && (!prime || primePhase.isEmpty()));
            if (pick >= 0) { i = pick; pausedAt = pick; }         // it stops there to ask: no second stop by Auto-pause
            if (i != shown) { boolean afresh = shown == -2; autoMine(shown); shown = i; showLine(i, afresh); }
            if (karaoke && i >= 0) karaokeStep(i, t - delay);
            if (needsCounts()) qualify(Math.max(0, i));
            String apm = app.prefs().getString(lk("pause_mode"), "off");      // Auto-pause of the settings (off / i1 / unknown / all), besides the modes
            if (("pi1".equals(pmode) || "punk".equals(pmode) || "line".equals(pmode) || !"off".equals(apm)) && i >= 0 && i != pausedAt && t - delay >= main.get(i).end - 0.08 && video.isPlaying()) {
                Integer n = unkN.get(i);
                boolean all = "line".equals(pmode) || "all".equals(apm);
                boolean unk = "punk".equals(pmode) || "unknown".equals(apm), one = "pi1".equals(pmode) || "i1".equals(apm);
                if (all || (n != null && ((unk && n > 0) || (one && n == 1)))) {
                    pausedAt = i; video.pause();
                    int back = app.prefs().getInt(lk("pause_resume"), 0);       // then: stay paused, or play on after a few seconds
                    if (back > 0 && !"line".equals(pmode)) { int at = i; h.postDelayed(() -> { if (!isFinishing() && !sheetUp && video != null && !video.isPlaying() && pausedAt == at) video.start(); }, back * 1000L); }
                }
            }
            boolean pl = video.isPlaying();
            if (pl != wasPlaying) {
                wasPlaying = pl;
                if ("paused".equals(pmode) || subVis().startsWith("paused") || "paused".equals(trVis())) { shown = -2; if (lines()) adapter.notifyDataSetChanged(); }
            }
            gapSkip(i, t - delay);
            if (i >= 0 && i != pausedAt && t - delay < main.get(i).end - 0.3) pausedAt = -2;
        } catch (RuntimeException e) {
            if (!tickFailed) { tickFailed = true; app.report("Player: showing a line", e); Ui.toast(this, "This line could not be shown: the details are in Settings → Problem report"); }
        }
        h.postDelayed(ticker, nextTick());
    }

    /** 120 ms, or sooner when a line begins or ends before that: it then changes on time. */
    private long nextTick() {
        if (video == null || !video.isPlaying() || main.isEmpty()) return 120;
        double t = video.getCurrentPosition() / 1000.0 - delay, next = t + 1;
        int i = Subs.at(main, t);
        if (i >= 0) next = Math.min(next, main.get(i).end);
        for (Subs.Cue c : main) if (c.start > t) { next = Math.min(next, c.start); break; }
        if (picks != null) next = Math.min(next, picks.nextStop(t));
        float sp = gapRate > 0 ? gapRate : effSpeed > 0 ? effSpeed : speed;
        return Math.max(16, Math.min(120, (long) Math.ceil((next - t) * 1000 / Math.max(0.1f, sp)) + 5));
    }

    private void showLine(int i, boolean afresh) {
        if (i >= 0) lastLine = i;
        if (lines()) {
            if (i >= 0) markIcon(Marks.isMarked(file.getName(), main.get(i).start));
            followLine(i, afresh);
            return;
        }
        if (i < 0) { subText.setVisibility(View.GONE); trText.setVisibility(View.GONE); return; }
        Subs.Cue c = main.get(i);
        boolean hs = hideSub && !("tr".equals(subView) && trFor(c).isEmpty());        // no translation for this line: the text, rather than nothing
        boolean modeHides = hs || !modeShows(i);
        if (modeHides) { subText.setVisibility(View.GONE); }
        markIcon(Marks.isMarked(file.getName(), c.start));
        if (prime && i == primeLine && ("read".equals(primePhase) || "listen".equals(primePhase))) {
            subText.setVisibility(View.GONE);                              // no text while it is primed: the translation to read, then the sound alone
            String tr0 = trFor(c);
            trText.setText(tr0);
            trText.setVisibility("read".equals(primePhase) && tr0.length() > 0 ? View.VISIBLE : View.GONE);
            return;
        }
        CharSequence ready = afresh ? null : spanCache.get(i);
        if (ready != null) { if (!modeHides) { subText.setText(ready); subText.setVisibility(View.VISIBLE); } }      // made ahead: text and translation change together
        else app.bg(() -> {
            CharSequence s = picks.mark(col.spans(c.text, (word, start, end, tx) -> tapped(word, start, tx, c)), i);
            spanCache.put(i, s);
            app.post(() -> { if (shown == i && !hs && modeShows(i)) { subText.setText(s); subText.setVisibility(View.VISIBLE); } });
        });
        loadSpans(i + 1);
        loadSpans(i + 2);
        String tr = withGloss(trFor(c), i);
        trText.setText(tr);
        trText.setVisibility(tr.length() > 0 && !hideTr && trShows() ? View.VISIBLE : View.GONE);
        blurNow(i);
    }

    /** The key of a player setting for the language being learnt: each language remembers its own speed, mode, repeat count ... (the general value is the start). */
    static String lk(String key) { return key + "_" + App.get().lang(); }

    private File mainFile;                                   // the subtitle file the lines came from (edits are written back to it)
    private File secondFile;                                 // the file of the translation (null: none)
    private boolean sheetUp;                                 // the word sheet is open: the video stays paused (nothing restarts it)

    // ---------------------------------------------------------------- gestures (13 Dec 2026): swipe sideways = previous / next line,
    // double tap = say the line again, hold a word of the subtitle = a card for it in the Card tray. Player settings can switch them off.
    private boolean gesturesOn() { return app.prefs().getBoolean("player_gestures", true); }

    private void gestures() {
        int edge = Ui.dp(this, 28);                               // the phone's own back gesture lives at the screen edges: leave them alone
        android.view.GestureDetector gd = new android.view.GestureDetector(this, new android.view.GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onDown(android.view.MotionEvent e) { return true; }
            @Override public boolean onSingleTapConfirmed(android.view.MotionEvent e) { video.performClick(); return true; }
            @Override public boolean onDoubleTap(android.view.MotionEvent e) {
                if (!gesturesOn()) { video.performClick(); return true; }
                float at = e.getX() / Math.max(1, video.getWidth());
                buzz();
                if (at < 0.35f) skip(-1);
                else if (at > 0.65f) skip(1);
                else { action("repeat"); hint("↺ again"); }
                return true;
            }
            @Override public void onLongPress(android.view.MotionEvent e) {          // as long as the finger is down: twice as fast
                if (!gesturesOn() || !video.isPlaying()) return;
                buzz();
                fastFrom = speed;
                setSpeedNow(2f);
                hold2 = hintStay("2× while you hold");
            }
            @Override public boolean onScroll(android.view.MotionEvent a, android.view.MotionEvent b, float dx, float dy) {
                if (!gesturesOn() || a == null || fastFrom > 0) return false;
                float mx = Math.abs(b.getX() - a.getX()), my = Math.abs(b.getY() - a.getY());
                if (drag == 0) {
                    if (a.getY() < edge || Math.max(mx, my) < Ui.dp(App.get(), 14)) return false;
                    drag = my > mx * 1.6f ? (a.getX() < video.getWidth() / 2f ? 1 : 2) : 3;
                    dragFrom = drag == 1 ? brightness() : drag == 2 ? volume() : 0;
                    dragY = b.getY();
                }
                if (drag == 3) return false;
                float to = Math.max(0f, Math.min(1f, dragFrom + (dragY - b.getY()) / (video.getHeight() * 0.8f)));
                if (drag == 1) setBrightness(to); else setVolume(to);
                if (hold2 == null) hold2 = hintStay("");
                hold2.setText((drag == 1 ? "Brightness " : "Sound ") + Math.round(to * 100) + "%");
                return true;
            }
            @Override public boolean onFling(android.view.MotionEvent a, android.view.MotionEvent b, float vx, float vy) {
                if (!gesturesOn() || a == null || drag == 1 || drag == 2) return false;
                float dx = b.getX() - a.getX(), dy = b.getY() - a.getY();
                int w = video.getWidth();
                if (a.getX() < edge || a.getX() > w - edge) return false;
                if (Math.abs(dx) < Ui.dp(App.get(), 60) || Math.abs(dy) > Math.abs(dx) * 0.6f || Math.abs(vx) < 400) return false;
                buzz();
                action(dx < 0 ? "next" : "prev");
                hint(dx < 0 ? "next line ›" : "‹ previous line");
                return true;
            }
        });
        video.setOnTouchListener((v, e) -> {
            if (e.getActionMasked() == android.view.MotionEvent.ACTION_DOWN) drag = 0;
            boolean did = gd.onTouchEvent(e);
            if (e.getActionMasked() == android.view.MotionEvent.ACTION_UP || e.getActionMasked() == android.view.MotionEvent.ACTION_CANCEL) {
                if (fastFrom > 0) { setSpeedNow(fastFrom); fastFrom = 0; }
                if (hold2 != null) { root.removeView(hold2); hold2 = null; }
            }
            return did;
        });
        // hold a word of the subtitle: a card for it waits in the Card tray (the tap still opens the word card)
        android.view.GestureDetector hold = new android.view.GestureDetector(this, new android.view.GestureDetector.SimpleOnGestureListener() {
            @Override public void onLongPress(android.view.MotionEvent e) { if (gesturesOn()) { held = true; holdWord(e.getX(), e.getY()); } }
        });
        hold.setIsLongpressEnabled(true);
        holdDetector = hold;
    }

    private android.view.GestureDetector holdDetector;
    private boolean held;

    private void holdWord(float x, float y) {
        android.text.Layout lay = subText.getLayout();
        if (lay == null || shown < 0 || shown >= main.size()) return;
        int line = lay.getLineForVertical((int) y - subText.getTotalPaddingTop() + subText.getScrollY());
        int off = lay.getOffsetForHorizontal(line, x - subText.getTotalPaddingLeft() + subText.getScrollX());
        Subs.Cue c = main.get(shown);
        String text = subText.getText().toString();
        if (off < 0 || off > text.length()) return;
        int a = off, z = off;
        while (a > 0 && Character.isLetter(text.charAt(a - 1))) a--;
        while (z < text.length() && (Character.isLetter(text.charAt(z)) || text.charAt(z) == '\'' || text.charAt(z) == '’') && z - a < 40) z++;
        if (z <= a) return;
        String word = text.substring(a, z).toLowerCase(Locale.ROOT);
        Cards.Request r = requestFor(c, c.text);
        r.word = word; r.surface = text.substring(a, z);
        Tray.add(r);
        Marks.add(file.getName(), c.start, c.text, true);
        buzz();
        Ui.toast(this, "“" + word + "” → Card tray");
    }

    private void buzz() {
        try { root.performHapticFeedback(android.view.HapticFeedbackConstants.CONTEXT_CLICK); } catch (RuntimeException ignored) { }
    }

    private float fastFrom;                                  // the speed from before "hold for 2×" (0: not held)
    private int drag;                                        // the finger's way: 0 not known yet, 1 brightness, 2 sound, 3 sideways
    private float dragFrom, dragY;
    private TextView hold2;                                  // the sign that stays while the finger is down
    private static final int[] SKIPS = {5, 10, 15, 30};

    private int skipIndex() { return Math.max(0, indexIn(SKIPS, app.prefs().getInt("skip_s", 10))); }

    /** Some seconds back (-1) or on (1). */
    private void skip(int dir) {
        int by = SKIPS[skipIndex()], dur = video.getDuration(), to = Math.max(0, video.getCurrentPosition() + dir * by * 1000);
        if (dur > 0) to = Math.min(to, Math.max(0, dur - 1000));
        loopUntil = -1; primeLine = -1; primePhase = ""; shown = -2; pausedAt = -2;
        unhear();
        video.seekTo(to);
        hint(dir < 0 ? "‹‹ " + by + " s" : by + " s ››");
    }

    private float brightness() {
        float b = getWindow().getAttributes().screenBrightness;
        if (b >= 0) return b;
        try { return android.provider.Settings.System.getInt(getContentResolver(), android.provider.Settings.System.SCREEN_BRIGHTNESS) / 255f; }
        catch (android.provider.Settings.SettingNotFoundException | RuntimeException e) { return 0.5f; }
    }

    /** The brightness of this screen only (the phone's own setting stays). */
    private void setBrightness(float b) {
        WindowManager.LayoutParams lp = getWindow().getAttributes();
        lp.screenBrightness = Math.max(0.01f, b);
        getWindow().setAttributes(lp);
    }

    private android.media.AudioManager audio() { return (android.media.AudioManager) getSystemService(AUDIO_SERVICE); }

    private float volume() { return video.onTv() ? (float) Tv.now.volume() : audio().getStreamVolume(android.media.AudioManager.STREAM_MUSIC) / (float) Math.max(1, audio().getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC)); }

    private void setVolume(float v) {
        if (video.onTv()) { Tv.now.volume(v); return; }
        int to = Math.round(v * audio().getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC));
        try { if (to != audio().getStreamVolume(android.media.AudioManager.STREAM_MUSIC)) audio().setStreamVolume(android.media.AudioManager.STREAM_MUSIC, to, 0); }
        catch (SecurityException ignored) { /* "do not disturb" keeps it */ }
    }

    // ---------------------------------------------------------------- the lock: no touch does anything until it is opened again
    private FrameLayout lockBox;

    private void lock() {
        if (lockBox != null) return;
        lockBox = new FrameLayout(this);
        TextView open = Ui.pill(this, "Locked. Tap here to unlock", 0xFFFFFFFF, 0xCC000000);
        open.setTextSize(15);
        open.setPadding(Ui.dp(this, 22), Ui.dp(this, 14), Ui.dp(this, 22), Ui.dp(this, 14));
        open.setOnClickListener(v -> unlock());
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        lp.topMargin = Ui.dp(this, 72);
        lockBox.addView(open, lp);
        Runnable hide = () -> open.setVisibility(View.GONE);
        lockBox.setOnClickListener(v -> { open.setVisibility(View.VISIBLE); open.removeCallbacks(hide); open.postDelayed(hide, 2500); });
        open.postDelayed(hide, 2500);
        root.addView(lockBox, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        if (!stacked) setUi(false);
        lastTouch = 0;
    }

    private void unlock() { if (lockBox != null) root.removeView(lockBox); lockBox = null; lastTouch = System.currentTimeMillis(); setUi(true); }

    @Override public void onBackPressed() {
        if (lockBox != null) { lockBox.performClick(); return; }                    // locked: the sign to unlock, not out of the video
        super.onBackPressed();
    }

    /** Over the picture, not over the lines under or beside it. */
    private void overPicture(FrameLayout.LayoutParams lp) {
        if (stacked) { lp.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL; lp.topMargin = videoBox.getLayoutParams().height / 2 - Ui.dp(this, 18); }
        else if (side) lp.rightMargin = ((FrameLayout.LayoutParams) videoBox.getLayoutParams()).rightMargin;
    }

    private TextView hintStay(String s) {
        TextView t = Ui.pill(this, s, 0xFFFFFFFF, 0x99000000);
        t.setTextSize(15);
        t.setPadding(Ui.dp(this, 16), Ui.dp(this, 8), Ui.dp(this, 16), Ui.dp(this, 8));
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER);
        overPicture(lp);
        root.addView(t, lp);
        return t;
    }

    /** A short sign in the middle of the picture for a gesture (fades by itself). */
    private void hint(String s) {
        TextView t = Ui.pill(this, s, 0xFFFFFFFF, 0x99000000);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER);
        overPicture(lp);
        t.setTextSize(15);
        t.setPadding(Ui.dp(this, 16), Ui.dp(this, 8), Ui.dp(this, 16), Ui.dp(this, 8));
        root.addView(t, lp);
        t.animate().alpha(0f).setStartDelay(500).setDuration(400).withEndAction(() -> root.removeView(t)).start();
    }

    private void tapped(String word, int at, String text, Subs.Cue c) { tapped(word, at, text, c, r -> { }); }

    private void tapped(String word, int at, String text, Subs.Cue c, java.util.function.Consumer<Cards.Request> more) {
        video.pause();
        sheetUp = true;
        primePhase = "";                                     // primed listening must not play on after its reading time
        h.removeCallbacksAndMessages(null);
        h.postDelayed(ticker, 120);
        String nm = nameOf(word);
        if (nm != null) { Ui.dialog(this).setTitle(word).setMessage(nm).setPositiveButton("OK", null).setOnDismissListener(d -> sheetUp = false).show(); return; }
        Marks.add(file.getName(), c.start, c.text, false);                  // a line you looked a word up in
        Cards.Request r = requestFor(c, text);
        more.accept(r);
        WordSheet.show(this, lang, word, r, () -> { col.forget(); spanCache.clear(); shown = -2; if (picks != null) picks.check(); }, () -> { heard(); sheetUp = false; immersive(); });
    }

    // ---------------------------------------------------------------- under the word card: the line stays in view, and can be heard again (28 Dec 2026)
    private float tapY = -1;
    private int hearTo = -1, hearBack;                       // the line is played for the card up to here (ms); then back to where the video stood
    private long hearLate;                                   // it is given up then, whatever happened

    @Override public void tappedAt(float y) { tapY = y; }

    @Override public void covered(int top) {
        float gap = Ui.dp(this, 12);
        if (listView.getVisibility() == View.VISIBLE) {
            int up = top < 0 || tapY < 0 ? 0 : Math.round(tapY + Ui.dp(this, 32) - top);
            if (up > 0) { listView.scrollListBy(up); tapY -= up; }
            return;
        }
        int[] p = new int[2];
        subsBox.getLocationOnScreen(p);
        float end = p[1] - subsBox.getTranslationY() + subsBox.getHeight() - subsBox.getPaddingBottom();
        subsBox.animate().translationY(top < 0 ? 0 : -Math.max(0, end + gap - top)).setDuration(180).start();
    }

    /** Is the line of R from the video that is open here? */
    boolean plays(Cards.Request r) { return video != null && r.video.equals(videoUri(file).toString()); }

    /** Plays FROM to TO (seconds) once; the video then waits where it was. */
    void hear(double from, double to) {
        if (video == null) return;
        if (hearTo < 0) hearBack = video.getCurrentPosition();
        hearTo = (int) (to * 1000);
        hearLate = System.currentTimeMillis() + (long) ((to - from) * 1000 / Math.max(0.1f, effSpeed > 0 ? effSpeed : speed)) + 6000;
        video.seekTo((int) (Math.max(0, from) * 1000));
        video.start();
        h.removeCallbacks(ticker);
        h.postDelayed(ticker, 40);
    }

    private void heard() {
        if (hearTo < 0) return;
        hearTo = -1;
        video.pause();
        video.seekTo(hearBack);
        Runnable then = hearThen;
        hearThen = null;
        if (then != null) then.run();
    }

    private Runnable hearThen;                               // what comes after the line has been played

    /** You move in the video while a line is played for a question: it does not jump back. */
    private void unhear() { if (hearThen == null) return; hearTo = -1; hearThen = null; picks.moved(); }

    // ---------------------------------------------------------------- picked words: so many cards per video (29 Dec 2026)
    private Picks picks;

    private void openPicks() { if (main.isEmpty()) Ui.toast(this, "No subtitles to pick words from"); else picks.show(false); }

    /** A picked word's sentence may go over several lines: R takes all of it. */
    private void whole(Cards.Request r, Picked.Pick p) {
        if (p.line.a == p.line.z || p.line.z >= main.size()) return;
        Subs.Cue c = new Subs.Cue(p.line.from, p.line.to, "");
        r.sentence = Picks.sentence(main, p);
        r.start = c.start + delay;
        r.end = c.end + delay;
        StringBuilder tr = new StringBuilder();
        for (Subs.Cue x : second) if (x.start < c.end && x.end > c.start) { if (tr.length() > 0) tr.append(' '); tr.append(x.text.replace('\n', ' ')); }
        r.translation = tr.toString();
    }

    private Picks.Host forPicks() {
        return new Picks.Host() {
            private boolean played;
            @Override public List<Subs.Cue> lines() { return main; }
            @Override public double now() { return video.getCurrentPosition() / 1000.0 - delay; }
            @Override public double length() { double d = video.getDuration() / 1000.0; return d > 0 ? d : main.isEmpty() ? 0 : main.get(main.size() - 1).end; }
            @Override public void go(double t) { unhear(); video.seekTo((int) (Math.max(0, t + delay - 0.05) * 1000)); shown = -2; video.start(); }
            @Override public void pause() { video.pause(); }
            @Override public void play() { video.start(); }
            @Override public void hear(double from, double to, Runnable then) {
                int d = video.getDuration();
                Player.this.hear(from + delay, d > 1000 ? Math.min(to + delay, d / 1000.0 - 0.2) : to + delay);
                hearThen = then;
                if (d > 1000) hearBack = Math.min(hearBack, d - 600);              // not onto the very end: that would end the video once more
            }
            @Override public void request(Picked.Pick p, java.util.function.Consumer<Cards.Request> then) { requestOf(p.line.said, p.show.equals(p.w) ? "" : p.show, p.line.i, r -> { whole(r, p); then.accept(r); }); }
            @Override public String translation(int i) { return i < main.size() ? trFor(main.get(i)) : ""; }
            @Override public boolean isName(String w) { return nameOf(w) != null; }
            @Override public void look(Picked.Pick p) {
                int i = p.line.i;
                if (i < main.size()) tapped(p.line.said, main.get(i).text.indexOf(p.line.said), main.get(i).text, main.get(i), r -> whole(r, p));
            }
            @Override public void changed(java.util.Set<Integer> lines) {
                for (int i : lines) spanCache.remove(i);
                for (Timeline x : new Timeline[]{tl, tl2}) picks.marks(x, delay);
                shown = -2;
            }
            @Override public void recolour() { col.forget(); spanCache.clear(); unkN.clear(); shown = -2; }
            @Override public void over() { finishVideo(); }
            @Override public void listOpen(boolean open) {
                if (open) { played = video.isPlaying(); video.pause(); return; }
                if (played && !sheetUp) video.start();
                played = false;
            }
        };
    }


    // ---------------------------------------------------------------- editing the lines (the PC player's line editor)
    private void copyLine(int i) {
        if (i < 0 || i >= main.size()) { Ui.toast(this, "No line here"); return; }
        android.content.ClipboardManager cm = (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
        if (cm != null) cm.setPrimaryClip(android.content.ClipData.newPlainText("line", main.get(i).text.replace('\n', ' ')));
        Ui.toast(this, "Line copied");
    }

    /** Writes the lines back: an .srt is replaced (the first time its old self is kept as .bak), any other format becomes a new .srt that is then the one in use. */
    private boolean writeSubs() {
        try {
            if (mainFile == null) return false;
            File target = mainFile;
            if (!mainFile.getName().toLowerCase(Locale.ROOT).endsWith(".srt")) {
                String n = mainFile.getName();
                target = new File(mainFile.getParentFile(), n.substring(0, n.lastIndexOf('.')) + ".edited.srt");
                app.prefs().edit().putString("sub_" + file.getName(), target.getName()).apply();
            } else {
                File bak = new File(mainFile.getPath() + ".bak");
                if (!bak.exists()) Files.copy(mainFile.toPath(), bak.toPath());
            }
            Files.write(target.toPath(), Subs.toSrt(main).getBytes(StandardCharsets.UTF_8));
            mainFile = target;
            spanCache.clear();
            shown = -2;
            if (adapter != null) adapter.notifyDataSetChanged();
            return true;
        } catch (IOException | RuntimeException e) {
            app.report("Could not save the subtitles", e);
            Ui.toast(this, "Could not save the subtitles. Is there still room on the phone?");
            return false;
        }
    }

    private void editLine(int i) {
        if (i < 0 || i >= main.size()) { Ui.toast(this, "No line here"); return; }
        final Subs.Cue c = main.get(i);
        video.pause();
        LinearLayout l = Ui.col(this);
        l.setPadding(Ui.dp(this, 14), Ui.dp(this, 4), Ui.dp(this, 14), Ui.dp(this, 16));
        double[] t = {c.start, c.end};
        TextView when = Ui.text(this, "", 14, Ui.DIM);
        Runnable draw = () -> when.setText(Ui.time(t[0]) + "  →  " + Ui.time(t[1]) + String.format(Locale.ROOT, "   (%.1f s)", t[1] - t[0]));
        draw.run();
        l.addView(when);
        android.widget.EditText e = Ui.input(this, c.text, "the line");
        e.setSingleLine(false);
        e.setHorizontallyScrolling(false);
        e.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE | android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        e.setMinLines(3);
        e.setMaxLines(9);
        e.setGravity(Gravity.TOP | Gravity.START);
        e.setTextSize(17);
        e.setLineSpacing(0, 1.15f);
        LinearLayout.LayoutParams ep = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ep.topMargin = Ui.dp(this, 8);
        l.addView(e, ep);
        l.addView(Ui.hint(this, "Put the cursor where a line should be cut, then “Cut here”."));
        l.addView(menuHead("Time"));
        LinearLayout r = Ui.row(this);
        String[] names = {"Starts", "Ends"};
        for (int k = 0; k < 2; k++) {
            final int kk = k;
            LinearLayout col = Ui.col(this);
            col.addView(Ui.text(this, names[k], 12, Ui.DIM));
            LinearLayout b = Ui.row(this);
            b.addView(Ui.weight(Ui.small(this, "− 0,1", v -> { t[kk] = Math.max(0, Math.round((t[kk] - 0.1) * 10) / 10.0); draw.run(); }), 1));
            b.addView(Ui.weight(Ui.small(this, "+ 0,1", v -> { t[kk] = Math.round((t[kk] + 0.1) * 10) / 10.0; draw.run(); }), 1));
            col.addView(b);
            r.addView(Ui.weight(col, 1));
        }
        l.addView(r);
        l.addView(Ui.hint(this, "The sound of the line is played again from here: close this and press ⟲."));
        android.app.Dialog[] d = new android.app.Dialog[1];
        // what the edited line is, as a list of lines (the text may be a different one now)
        java.util.function.Supplier<List<Subs.Cue>> edited = () -> {
            List<Subs.Cue> out = new ArrayList<>(main);
            out.set(i, new Subs.Cue(t[0], Math.max(t[1], t[0] + 0.2), e.getText().toString().trim()));
            return out;
        };
        java.util.function.Consumer<List<Subs.Cue>> apply = list -> { main = list; if (writeSubs()) Ui.toast(this, "Saved"); Ui.dismiss(d[0]); };
        LinearLayout b1 = Ui.row(this), b2 = Ui.row(this);
        Button save = Ui.button(this, "Save", v -> apply.accept(edited.get().get(i).text.isEmpty() ? deleteAt(edited.get(), i) : edited.get()));
        b1.addView(Ui.weight(save, 1.4f));
        b1.addView(Ui.weight(Ui.button(this, "Cut here", v -> {
            List<Subs.Cue> cur = edited.get();
            List<Subs.Cue> sp = Subs.split(cur, i, e.getSelectionStart());
            if (sp == cur) { Ui.toast(this, "Put the cursor inside the text, between two words"); return; }
            apply.accept(sp);
        }), 1));
        b2.addView(Ui.weight(Ui.button(this, "Join with the next", v -> {
            if (i + 1 >= main.size()) { Ui.toast(this, "This is the last line"); return; }
            apply.accept(Subs.mergeNext(edited.get(), i));
        }), 1));
        b2.addView(Ui.weight(Ui.button(this, "Copy", v -> { copyLine(i); }), 1));
        b2.addView(Ui.weight(Ui.button(this, "Delete", v -> apply.accept(deleteAt(new ArrayList<>(main), i))), 1));
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bp.topMargin = Ui.dp(this, 10);
        l.addView(b1, bp);
        l.addView(b2, bp);
        d[0] = Ui.sheet(this, "Line " + (i + 1) + " of " + main.size(), Ui.scroll(this, l), false);
    }

    private static List<Subs.Cue> deleteAt(List<Subs.Cue> list, int i) { List<Subs.Cue> o = new ArrayList<>(list); o.remove(i); return o; }

    // ---------------------------------------------------------------- cards from many lines (the PC's "Make cards" lists)
    private static final class Cand {
        final String word; final int line; int count = 1;
        Cand(String word, int line) { this.word = word; this.line = line; }
    }

    /** MODE: "marked" = the unknown words of the lines you marked ★, "words" = of a set of lines you choose, "one" = lines with exactly one unknown word. */
    private void cardTool(String mode) {
        if (main.isEmpty()) { Ui.toast(this, "No subtitles"); return; }
        if (mode.equals("words")) {
            int now = Math.max(0, Subs.around(main, video.getCurrentPosition() / 1000.0 - delay));
            Ui.choose(this, "Which lines?", new String[]{"All " + main.size() + " lines", "The next 30 lines from here", "Only the ★ marked lines"}, -1, k -> {
                List<Integer> idx = new ArrayList<>();
                if (k == 2) idx = markedLines();
                else for (int i = k == 0 ? 0 : now; i < main.size() && (k == 0 || i < now + 30); i++) idx.add(i);
                findCandidates("words", idx);
            });
            return;
        }
        if (mode.equals("marked")) {
            List<Integer> idx = markedLines();
            if (idx.isEmpty()) { Ui.alert(this, "No marked lines", "Mark a line with ★ while you watch, then come back here."); return; }
            findCandidates("words", idx);
            return;
        }
        List<Integer> all = new ArrayList<>();
        for (int i = 0; i < main.size(); i++) all.add(i);
        findCandidates("one", all);
    }

    private List<Integer> markedLines() {
        List<Integer> idx = new ArrayList<>();
        for (Marks.Line ln : Marks.list(file.getName())) {
            if (!ln.marked()) continue;
            int i = Subs.around(main, ln.start);
            if (i >= 0 && !idx.contains(i)) idx.add(i);
        }
        java.util.Collections.sort(idx);
        return idx;
    }

    private void findCandidates(String mode, List<Integer> lines) {
        Ui.toast(this, "Looking for the unknown words…");
        app.bg(() -> {
            java.util.Map<String, Cand> words = new java.util.LinkedHashMap<>();
            List<Cand> ones = new ArrayList<>();
            java.util.Map<String, Boolean> state = new java.util.HashMap<>();
            for (int i : lines) {
                String text = main.get(i).text;
                java.util.LinkedHashSet<String> unk = new java.util.LinkedHashSet<>();
                for (int[] w : Subs.words(text)) {
                    String word = text.substring(w[0], w[1]).toLowerCase(Locale.ROOT);
                    if (word.length() < 2) continue;
                    Boolean u = state.get(word);
                    if (u == null) { u = col.state(word).equals("u"); state.put(word, u); }
                    if (u) unk.add(word);
                }
                for (String w : unk) { Cand c = words.get(w); if (c == null) words.put(w, new Cand(w, i)); else c.count++; }
                if (mode.equals("one") && unk.size() == 1) ones.add(new Cand(unk.iterator().next(), i));
            }
            List<Cand> list = new ArrayList<>(mode.equals("one") ? ones : words.values());
            if (!mode.equals("one")) list.sort((a, b) -> b.count != a.count ? Integer.compare(b.count, a.count) : Integer.compare(a.line, b.line));
            final List<Cand> shown = list.size() > 300 ? new ArrayList<>(list.subList(0, 300)) : list;
            app.post(() -> {
                if (shown.isEmpty()) { Ui.alert(this, "Nothing to make", mode.equals("one") ? "No line has exactly one unknown word." : "No unknown words in these lines."); return; }
                cardPicker(mode.equals("one") ? shown.size() + " lines with one unknown word" : shown.size() + " unknown words", shown, mode.equals("one"));
            });
        });
    }

    private void cardPicker(String title, List<Cand> cands, boolean showLine) {
        LinearLayout box = Ui.col(this);
        boolean[] on = new boolean[cands.size()];
        TextView[] marks = new TextView[cands.size()];
        Button go = Ui.button(this, "", null);
        Runnable count = () -> { int n = 0; for (boolean b : on) if (b) n++; go.setText(n == 0 ? "Choose the words" : "Make " + n + " card" + (n == 1 ? "" : "s")); go.setEnabled(n > 0); };
        LinearLayout top = Ui.row(this);
        top.setPadding(Ui.dp(this, 10), Ui.dp(this, 2), Ui.dp(this, 10), Ui.dp(this, 4));
        top.addView(Ui.small(this, "All", v -> { for (int i = 0; i < on.length; i++) { on[i] = true; marks[i].setText("☑"); } count.run(); }));
        top.addView(Ui.small(this, "None", v -> { for (int i = 0; i < on.length; i++) { on[i] = false; marks[i].setText("☐"); } count.run(); }));
        top.addView(Ui.small(this, "Top 10", v -> { for (int i = 0; i < on.length; i++) { on[i] = i < 10; marks[i].setText(on[i] ? "☑" : "☐"); } count.run(); }));
        box.addView(top);
        LinearLayout list = Ui.col(this);
        list.setPadding(Ui.dp(this, 6), 0, Ui.dp(this, 6), Ui.dp(this, 6));
        for (int k = 0; k < cands.size(); k++) {
            final int kk = k;
            Cand c = cands.get(k);
            LinearLayout r = Ui.row(this);
            r.setGravity(Gravity.CENTER_VERTICAL);
            r.setPadding(Ui.dp(this, 10), Ui.dp(this, 9), Ui.dp(this, 10), Ui.dp(this, 9));
            r.setBackground(Ui.press(0x00000000, 0x00000000, Ui.dp(this, Ui.RS)));
            TextView ck = Ui.text(this, "☐", 20, Ui.ACCENT);
            ck.setMinWidth(Ui.dp(this, 32));
            marks[k] = ck;
            r.addView(ck);
            LinearLayout col2 = Ui.col(this);
            TextView w = Ui.text(this, c.word + (c.count > 1 ? "   ×" + c.count : ""), 17, Ui.TEXT);
            w.setTypeface(Ui.bold());
            col2.addView(w);
            String ctx = main.get(c.line).text.replace('\n', ' ');
            TextView sub = Ui.text(this, Ui.time(main.get(c.line).start) + "  " + (ctx.length() > 90 ? ctx.substring(0, 90) + "…" : ctx), 12, Ui.DIM);
            sub.setSingleLine(true);
            sub.setEllipsize(android.text.TextUtils.TruncateAt.END);
            col2.addView(sub);
            r.addView(col2, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            r.setOnClickListener(v -> { on[kk] = !on[kk]; ck.setText(on[kk] ? "☑" : "☐"); count.run(); });
            r.setOnLongClickListener(v -> { video.pause(); tapped(c.word, 0, main.get(c.line).text, main.get(c.line)); return true; });      // hold: look it up
            list.addView(r);
        }
        box.addView(Ui.scroll(this, list), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        LinearLayout foot = Ui.col(this);
        foot.setPadding(Ui.dp(this, 12), Ui.dp(this, 6), Ui.dp(this, 12), Ui.dp(this, 12));
        foot.addView(Ui.hint(this, "Tap to choose. Hold a word to look it up first. Each card gets its sentence, the translation, the picture, the sound and the dictionaries' meanings."));
        foot.addView(go);
        box.addView(foot);
        count.run();
        android.app.Dialog[] d = new android.app.Dialog[1];
        go.setOnClickListener(v -> {
            List<Cand> chosen = new ArrayList<>();
            for (int i = 0; i < on.length; i++) if (on[i]) chosen.add(cands.get(i));
            Ui.dismiss(d[0]);
            makeCards(chosen, 0);
        });
        d[0] = Ui.sheet(this, title, box, true);
    }

    /** One card after the other (each is made on its own, like a tap on "Make card"). */
    private void makeCards(List<Cand> list, int k) {
        if (k >= list.size()) { Ui.toast(this, list.size() + " card" + (list.size() == 1 ? "" : "s") + " done"); return; }
        Cand c = list.get(k);
        if (k == 0) Ui.toast(this, "Making " + list.size() + " card" + (list.size() == 1 ? "" : "s") + "…");
        requestOf(c.word, c.line, r -> Cards.make(this, r, () -> makeCards(list, k + 1)));
    }

    /** What a card of the word SAID in line I needs, with the dictionaries' meanings. */
    private void requestOf(String said, int i, java.util.function.Consumer<Cards.Request> then) { requestOf(said, "", i, then); }

    /** BASE: its dictionary form when the PC knows it better ("" = look it up). */
    private void requestOf(String said, String base, int i, java.util.function.Consumer<Cards.Request> then) {
        Subs.Cue cue = main.get(i);
        app.bg(() -> {
            com.batchmine.pocket.core.Dictionaries.Result res = null;
            try { if (!base.isEmpty()) res = app.dicts.lookup(base, lang); if (res == null || !res.found()) res = app.dicts.lookup(said, lang, cue.text.replace('\n', ' ')); } catch (RuntimeException ignored) { }
            final com.batchmine.pocket.core.Dictionaries.Result rr = res;
            app.post(() -> {
                Cards.Request r = requestFor(cue, cue.text);
                r.surface = said;
                r.word = !base.isEmpty() ? base : rr == null ? said : rr.lemma();
                if (rr != null && rr.found()) {
                    r.glosses = rr.hits.get(0).glosses;
                    r.defHtml = com.batchmine.pocket.core.Dictionaries.allMeanings(rr, null);
                    r.richBy = com.batchmine.pocket.core.Dictionaries.meaningsByLabel(rr, null, Cards.dictLabels(lang));
                    if (rr.freq > 0) r.freq = String.valueOf(rr.freq);
                    r.ipa = rr.ipa.isEmpty() ? "" : rr.ipa.values().iterator().next();
                }
                then.accept(r);
            });
        });
    }

    // ---------------------------------------------------------------- the window
    private boolean inPip;

    @android.annotation.SuppressLint("NewApi")
    private void smallWindow() {
        try {
            pipShows = "";
            enterPictureInPictureMode(pip());
        } catch (RuntimeException e) { Ui.toast(this, "This phone cannot show the video in a small window"); }
    }

    // The buttons in the small window (25 Dec 2026): play, the line again, mark the line. They come back to the player as broadcasts of the app's own.
    static final String PIP = "com.batchmine.pocket.PIP";
    private static final String[] PIP_DOES = {"repeat", "play", "mark"};
    private String pipShows = "";
    private android.content.BroadcastReceiver pipKeys;

    private android.app.PictureInPictureParams pip() {
        boolean on = video.isPlaying(), sub = !main.isEmpty(), marked = sub && lineMarked();
        List<android.app.RemoteAction> as = new ArrayList<>();
        for (int k = 0; k < PIP_DOES.length; k++) {
            String does = PIP_DOES[k];
            if (!sub && !does.equals("play")) continue;                  // without subtitles there are no lines
            String says = does.equals("play") ? (on ? "Pause" : "Play") : does.equals("mark") ? (marked ? "Take the mark off" : "Mark this line") : "Say this line again";
            int icon = does.equals("play") ? (on ? R.drawable.ic_pl_pause : R.drawable.ic_pl_play) : does.equals("mark") ? (marked ? R.drawable.ic_pl_star : R.drawable.ic_pl_star_o) : R.drawable.ic_pl_replay;
            android.app.PendingIntent go = android.app.PendingIntent.getBroadcast(this, 7100 + k, new android.content.Intent(PIP).setPackage(getPackageName()).putExtra("does", does),
                    android.app.PendingIntent.FLAG_UPDATE_CURRENT | android.app.PendingIntent.FLAG_IMMUTABLE);
            as.add(new android.app.RemoteAction(android.graphics.drawable.Icon.createWithResource(this, icon), says, says, go));
        }
        return new android.app.PictureInPictureParams.Builder().setAspectRatio(new android.util.Rational(16, 9)).setActions(as).build();
    }

    private boolean lineMarked() {
        int i = Subs.around(main, video.getCurrentPosition() / 1000.0 - delay);
        return i >= 0 && Marks.isMarked(file.getName(), main.get(i).start);
    }

    /** Keeps the buttons right while the window is small. */
    private void pipStep() {
        if (!inPip) return;
        String now = video.isPlaying() + " " + (!main.isEmpty() && lineMarked());
        if (now.equals(pipShows)) return;
        pipShows = now;
        try { setPictureInPictureParams(pip()); } catch (RuntimeException ignored) { }
    }

    private void pipListen(boolean on) {
        if (on == (pipKeys != null)) return;
        if (!on) { try { unregisterReceiver(pipKeys); } catch (RuntimeException ignored) { } pipKeys = null; return; }
        pipKeys = new android.content.BroadcastReceiver() {
            @Override public void onReceive(android.content.Context c, android.content.Intent i) {
                String does = i.getStringExtra("does");
                if (!inPip || !java.util.Arrays.asList(PIP_DOES).contains(does)) return;
                action(does);
                pipStep();
            }
        };
        android.content.IntentFilter f = new android.content.IntentFilter(PIP);
        if (android.os.Build.VERSION.SDK_INT >= 33) registerReceiver(pipKeys, f, RECEIVER_NOT_EXPORTED); else registerReceiver(pipKeys, f);
    }

    @Override public void onPictureInPictureModeChanged(boolean in, android.content.res.Configuration cfg) {
        super.onPictureInPictureModeChanged(in, cfg);
        inPip = in;
        pipListen(in);
        if (in) { topBar.setVisibility(View.GONE); ctl.setVisibility(View.GONE); pck.setVisibility(View.GONE); statusText.setVisibility(View.GONE); if (listView != null) listView.setVisibility(View.GONE); }
        else { topBar.setVisibility(View.VISIBLE); ctl.setVisibility(View.VISIBLE); uiOn = true; arrange(); }
    }

    /** The picture at this moment into Pictures/Glossa. */
    private void screenshot() {
        double t = video.getCurrentPosition() / 1000.0;
        Ui.toast(this, "Saving the picture…");
        app.bg(() -> {
            try {
                File tmp = new File(getCacheDir(), "shot_" + System.currentTimeMillis() + ".jpg");
                MediaCut.frame(this, videoUri(file), t, tmp);
                String name = niceName(file) + "_" + (int) t + "s.jpg";
                String where;
                if (android.os.Build.VERSION.SDK_INT >= 29) {
                    android.content.ContentValues cv = new android.content.ContentValues();
                    cv.put(android.provider.MediaStore.Images.Media.DISPLAY_NAME, name);
                    cv.put(android.provider.MediaStore.Images.Media.MIME_TYPE, "image/jpeg");
                    cv.put("relative_path", "Pictures/Glossa");
                    Uri u = getContentResolver().insert(android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI, cv);
                    if (u == null) throw new IOException("the phone would not take the picture");
                    try (java.io.OutputStream o = getContentResolver().openOutputStream(u)) { Files.copy(tmp.toPath(), o); }
                    where = "Pictures / Glossa";
                } else {
                    File dir = getExternalFilesDir(android.os.Environment.DIRECTORY_PICTURES);
                    File dest = new File(dir, name);
                    Files.copy(tmp.toPath(), dest.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                    where = dest.getParent();
                }
                //noinspection ResultOfMethodCallIgnored
                tmp.delete();
                final String w = where;
                app.post(() -> Ui.toast(this, "Saved in " + w));
            } catch (IOException | RuntimeException e) { app.post(() -> Ui.toast(this, "Could not save the picture. Is there still room on the phone?")); }
        });
    }

    /** What a card of this line needs: the line, its translation, where it is in the video, the lines around it. */
    // ---------------------------------------------------------------- study tools of the PC player (8 Dec 2026)
    private boolean glosses = App.get().prefs().getBoolean(lk("glosses"), false), karaoke = App.get().prefs().getBoolean(lk("karaoke"), false),
            automine = App.get().prefs().getBoolean(lk("automine"), false);
    private int automined, kLast = -1, kLine = -1;
    private final java.util.Map<Integer, String> glossCache = new java.util.concurrent.ConcurrentHashMap<>();
    private final java.util.Set<Integer> glossAsked = java.util.Collections.newSetFromMap(new java.util.concurrent.ConcurrentHashMap<>());
    private java.util.Map<String, String> names;                     // character names / show terms of this series (from the PC), lower case -> what it is

    /** The translation with the new words' first meanings under it ("dimenticare: to forget · ritrovare: to find again"), when Glosses is on. */
    private String withGloss(String tr, int i) {
        if (!glosses || i < 0 || i >= main.size()) return tr;
        String g = glossCache.get(i);
        if (g == null) {
            if (glossAsked.add(i)) {
                String text = main.get(i).text;
                app.bg(() -> {
                    StringBuilder b = new StringBuilder();
                    java.util.Set<String> seen = new java.util.HashSet<>();
                    for (int[] w : Subs.words(text)) {
                        String word = text.substring(w[0], w[1]).toLowerCase(Locale.ROOT);
                        if (word.length() < 2 || !seen.add(word) || nameOf(word) != null || !col.state(word).equals("u")) continue;
                        com.batchmine.pocket.core.Dictionaries.Result r = app.dicts.lookup(word, lang);
                        if (!r.found()) continue;
                        String gl = "";
                        for (com.batchmine.pocket.core.Dictionaries.Hit hh : r.hits) { for (String x : hh.glosses) if (!x.trim().isEmpty()) { gl = x.trim(); break; } if (!gl.isEmpty()) break; }
                        if (gl.isEmpty()) continue;
                        if (gl.length() > 40) gl = gl.substring(0, 38) + "…";
                        if (b.length() > 0) b.append("  ·  ");
                        b.append(r.lemma()).append(": ").append(gl);
                    }
                    glossCache.put(i, b.toString());
                    app.post(() -> { if (isFinishing()) return; shown = -2; if (lines()) adapter.notifyDataSetChanged(); });
                });
            }
            return tr;
        }
        if (g.isEmpty()) return tr;
        return tr.isEmpty() ? g : tr + "\n" + g;
    }

    /** Karaoke: the words said so far in the line in the accent colour (by the time inside the line, word by word). */
    private static final class KSpan extends android.text.style.ForegroundColorSpan { KSpan(int c) { super(c); } }

    private void karaokeStep(int i, double t) {
        Subs.Cue c = main.get(i);
        double len = Math.max(0.3, c.end - c.start);
        int n = c.text.length();
        int upto = (int) Math.round(n * Math.max(0, Math.min(1, (t - c.start) / len)));
        for (int[] w : Subs.words(c.text)) if (w[0] < upto && w[1] > upto) { upto = w[1]; break; }    // whole words
        if (upto == kLast && i == kLine) return;
        kLast = upto; kLine = i;
        TextView tv = lines() ? lineView(i, c.text) : subText;
        if (tv == null || !tv.getText().toString().equals(c.text)) return;
        android.text.SpannableString sp = new android.text.SpannableString(tv.getText());
        for (KSpan k : sp.getSpans(0, sp.length(), KSpan.class)) sp.removeSpan(k);
        if (upto > 0) sp.setSpan(new KSpan(Ui.ACCENT), 0, Math.min(upto, sp.length()), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        tv.setText(sp);
    }

    /** The TextView of line i in the list (the one showing exactly its text). */
    private TextView lineView(int i, String text) {
        if (listView == null) return null;
        View row = listView.getChildAt(i - listView.getFirstVisiblePosition());
        return row == null ? null : findText(row, text);
    }

    private static TextView findText(View v, String text) {
        if (v instanceof TextView) return ((TextView) v).getText().toString().equals(text) ? (TextView) v : null;
        if (v instanceof android.view.ViewGroup) { android.view.ViewGroup g = (android.view.ViewGroup) v; for (int k = 0; k < g.getChildCount(); k++) { TextView t = findText(g.getChildAt(k), text); if (t != null) return t; } }
        return null;
    }

    /** Auto-mine: when a line has just been said and it holds exactly one new word, a card for it goes to the Card tray (made at the next sync). */
    private void autoMine(int i) {
        if (!automine || i < 0 || i >= main.size()) return;
        Integer n = unkN.get(i);
        if (n == null || n != 1) return;
        Subs.Cue c = main.get(i);
        String word = null;
        for (int[] w : Subs.words(c.text)) {
            String x = c.text.substring(w[0], w[1]).toLowerCase(Locale.ROOT);
            if (x.length() >= 2 && nameOf(x) == null && col.state(x).equals("u")) { word = x; break; }
        }
        if (word == null || Marks.isMarked(file.getName(), c.start)) return;
        Cards.Request r = requestFor(c, c.text);
        r.word = word; r.surface = word;
        Tray.add(r);
        Marks.add(file.getName(), c.start, c.text, true);
        automined++;
        Ui.toast(this, "Auto-mine: " + word + " → Card tray");
    }

    /** "a name in this show" for character names / terms the PC keeps for the series (null for any other word). */
    private String nameOf(String word) {
        if (names == null) {
            names = new java.util.HashMap<>();
            com.batchmine.pocket.core.PcLink pc = app.pc();
            if (pc != null && file != null) {
                String vn = Vids.forPc(file);
                app.bg(() -> {
                    try {
                        java.util.Map<String, Object> r = pc.get("/api/pocket/names?lang=" + com.batchmine.pocket.core.PcLink.enc(lang) + "&video=" + com.batchmine.pocket.core.PcLink.enc(vn), 15000);
                        java.util.Map<String, String> m = new java.util.HashMap<>();
                        for (Object o : com.batchmine.pocket.core.Json.arr(r.get("names"))) for (String part : String.valueOf(o).split("\\s+")) if (part.length() > 1) m.put(part.toLowerCase(Locale.ROOT), "A character's name in this show (" + o + ").");
                        for (Object o : com.batchmine.pocket.core.Json.arr(r.get("terms"))) m.put(String.valueOf(o).toLowerCase(Locale.ROOT), "A word of this show (its own term).");
                        if (!m.isEmpty()) app.post(() -> { names = m; spanCache.clear(); shown = -2; });
                    } catch (java.io.IOException ignored) { }
                });
            }
        }
        return names.get(word.toLowerCase(Locale.ROOT));
    }

    /** A row that picks one of a few values of a per-language setting (the PC's Settings pickers). */
    private void pickPref(LinearLayout g, String name, String key, String[] vals, String[] names, Runnable then) { pickPref(g, name, key, key, vals, names, then); }

    /** ELSE_KEY: the setting whose value counts as long as this one was never chosen. */
    private void pickPref(LinearLayout g, String name, String key, String elseKey, String[] vals, String[] names, Runnable then) {
        java.util.function.IntSupplier now = () -> Math.max(0, java.util.Arrays.asList(vals).indexOf(app.prefs().getString(lk(key), app.prefs().getString(lk(elseKey), vals[0]))));
        Ui.pickRow(g, name, names[now.getAsInt()], v -> Ui.choose(this, name, names, now.getAsInt(), w -> {
            app.prefs().edit().putString(lk(key), vals[w]).apply();
            Ui.setValue(v, names[w]);
            if (then != null) then.run();
        }));
    }

    private static int indexIn(int[] a, int v) { for (int i = 0; i < a.length; i++) if (a[i] == v) return i; return 0; }

    private void pickIntPref(LinearLayout g, String name, String key, int[] vals, String[] names, int def) {
        int cur = app.prefs().getInt(lk(key), def), k = 0;
        for (int i = 0; i < vals.length; i++) if (vals[i] == cur) k = i;
        int k0 = k;
        Ui.pickRow(g, name, names[k0], v -> Ui.choose(this, name, names, indexIn(vals, app.prefs().getInt(lk(key), def)), w -> {
            app.prefs().edit().putInt(lk(key), vals[w]).apply();
            Ui.setValue(v, names[w]);
        }));
    }

    /** Skip the gaps between lines (the PC's "2× speed in the gaps"): faster while no line is said and the next is more than a second away. */
    private float gapRate = 0;

    private void gapSkip(int i, double t) {
        int g = app.prefs().getInt(lk("gap_speed"), 0);
        boolean gap = false;
        if (g > 0 && i < 0 && video.isPlaying()) {
            int nx = Subs.around(main, t);
            double next = Double.MAX_VALUE;
            for (int k = Math.max(0, nx); k < main.size(); k++) if (main.get(k).start > t) { next = main.get(k).start; break; }
            gap = next - t > 1.0;
        }
        float want = gap ? g : 0;
        if (want != gapRate) { gapRate = want; applySpeed(); }
    }

    /** "Blur the line until I tap it": the line is blurred (its letters smudged) until you tap it once. */
    private int unblurred = -1;

    private void blurNow(int i) {
        boolean on = app.prefs().getBoolean(lk("sub_blur"), false) && i != unblurred;
        TextView v = subText;
        if (v == null) return;
        if (on) {
            v.setLayerType(View.LAYER_TYPE_SOFTWARE, null);
            v.getPaint().setMaskFilter(new android.graphics.BlurMaskFilter(v.getTextSize() / 5f, android.graphics.BlurMaskFilter.Blur.NORMAL));
        } else v.getPaint().setMaskFilter(null);
        v.invalidate();
    }

    private Cards.Request requestFor(Subs.Cue c, String text) {
        Cards.Request r = new Cards.Request();
        r.lang = lang;
        r.kind = "video";
        r.sentence = text.replace('\n', ' ');
        r.start = c.start + delay;
        r.end = c.end + delay;
        r.video = videoUri(file).toString();
        r.videoName = Vids.forPc(file);
        r.title = com.batchmine.pocket.core.Shows.pretty(videoName(file));
        StringBuilder tr = new StringBuilder();
        for (Subs.Cue x : second) if (x.start < c.end && x.end > c.start) { if (tr.length() > 0) tr.append(' '); tr.append(x.text.replace('\n', ' ')); }
        r.translation = tr.toString();
        r.frameAt = (c.start + c.end) / 2 + delay;
        int ci = main.indexOf(c);
        for (int k = 1; k <= 3 && ci >= 0; k++) {
            if (ci - k >= 0) r.before.add(new Cards.Ctx(main.get(ci - k).text.replace('\n', ' '), main.get(ci - k).start + delay, main.get(ci - k).end + delay));
            if (ci + k < main.size()) r.after.add(new Cards.Ctx(main.get(ci + k).text.replace('\n', ' '), main.get(ci + k).start + delay, main.get(ci + k).end + delay));
        }
        return r;
    }

    @Override public boolean dispatchTouchEvent(android.view.MotionEvent e) { Stopwatch.active(); lastTouch = System.currentTimeMillis(); if (e.getActionMasked() == android.view.MotionEvent.ACTION_DOWN) tapY = e.getRawY(); return super.dispatchTouchEvent(e); }

    @Override protected void onResume() {
        super.onResume();
        Stopwatch.start("watch", file == null ? "" : "v:" + file.getName(), "", () -> video != null && video.isPlaying());     // counts while the video plays, and for a while after a touch
        if (file != null && video != null) { tvHears(true); tvChanged(); }
        if (file != null && video != null && !video.onTv()) {          // headphone mode played on while the screen was off: go on from there
            int[] got = Listen.takeOver(file.getPath());
            String[] on = got == null ? Listen.wentOn(file.getPath()) : null;
            if (on != null) {                                          // it is at a later episode by now
                queue = on;
                video.pause();
                playNextInQueue();
                return;
            }
            if (got != null) {
                video.seekTo(got[0]);
                if (got[1] == 1) video.start();
            } else if (goOn && !sheetUp) video.start();                // it played when you left
            goOn = false;
        }
    }

    /** Headphone mode (13 Dec 2026): a video playing when the screen goes off or you leave the app goes on as sound (Listen). */
    private void handOver() {
        if (!app.prefs().getBoolean("headphone_mode", true) || inPip || isInPictureInPictureMode() || isChangingConfigurations() || isFinishing() || file == null || video == null) return;
        if (!video.isPlaying()) return;
        double[] st = new double[main.size()], en = new double[main.size()];
        for (int k = 0; k < main.size(); k++) { st[k] = main.get(k).start + delay; en[k] = main.get(k).end + delay; }
        com.batchmine.pocket.core.Shows.Ep ep = epOf(file);
        String title = (!ep.show.isEmpty() ? ep.show : com.batchmine.pocket.core.Shows.pretty(videoName(file))) + (ep.episode >= 0 ? " · " + ep.longLabel() : "");
        Listen.lines = new String[main.size()];
        for (int k = 0; k < main.size(); k++) Listen.lines[k] = main.get(k).text;
        Listen.shift = delay;
        Listen.start(this, file.getPath(), (converting ? Convert.stream(Convert.pcId(file), 1080, app.lang()) : Convert.playUri(file, app.lang())).toString(), video.getCurrentPosition(), speed, title, st, en, queue);
    }

    // ---------------------------------------------------------------- on the TV (24 Dec 2026)
    /** This video goes to the TV: to SCREEN, or (null) to the one that is on. */
    private void sendToTv(Tv.Screen screen) {
        int at = video.getCurrentPosition(), len = video.getDuration();
        boolean play = !video.exo.ready() || video.isPlaying() || !video.onTv();
        List<Exo.Sound> ls = video.exo.sounds();
        List<String> langs = new ArrayList<>();
        for (Exo.Sound s : ls) langs.add(s.lang);
        int sound = Tracks.pick(langs, app.lang(), soundOf(file));
        String[] subs = Tv.subs(main, delay, this::trFor);
        video.pause();
        app.bg(() -> {
            Tv.Item i = Tv.item(file, sound, app.lang());
            i.title = niceTitle(); i.subs = subs; i.at = at; i.length = Math.max(0, len); i.play = play; i.speed = speed;
            app.post(() -> {
                if (screen != null) Tv.start(this, screen, i); else if (Tv.now != null) Tv.now.send(i);        // tvChanged hears when it is there
            });
        });
    }

    /** The phone's picture gives way to the sign that it is on the TV. */
    private void onTheTv() {
        if (isFinishing() || Tv.now == null) return;
        video.toTv(this::tv);
        h.removeCallbacks(ticker);
        tick();
    }

    private void tvHears(boolean on) {
        Tv.onChange = on ? this::tvChanged : null;
        Tv.onEnd = on ? () -> { if (video.onTv()) finishVideo(); } : null;
        Tv.onProblem = on ? s -> Ui.alert(this, "On the TV", s) : null;
    }

    private int tvAt;                                        // the last place on the TV, for going on here

    private void tvChanged() {
        if (!video.onTv() && Tv.on(file.getPath())) onTheTv();
        if (video.onTv()) tvAt = video.getCurrentPosition();
        else if (video.wasOnTv()) { video.fromTv(Math.max(0, tvAt - 1000)); shown = -2; Ui.toast(this, "Back on the phone"); }
    }

    /** The TVs to choose from, or what can be set while one plays. */
    private void tv() {
        if (video.onTv()) TvSheet.playing(this, () -> { tvAt = video.getCurrentPosition(); Tv.now.leave(); }); else TvSheet.choose(this, this::sendToTv);
    }

    private boolean goOn;                                    // it played when the window went away, and headphone mode did not take over

    @Override protected void onStop() {
        super.onStop();
        if (video != null && !video.onTv()) { video.pause(); video.exo.rest(); }        // the small window is closed, or the app is away: other apps may need the phone's decoder
    }

    @Override protected void onStart() {
        super.onStart();
        if (video != null && !video.onTv()) video.exo.wake();
    }

    /** Whether the video is there: until then (and after an error) it says it is at 0:00, which is not your place. */
    private boolean loaded() { return video.exo.ready() || video.onTv(); }

    @Override protected void onPause() {
        super.onPause();
        boolean tv = video != null && video.onTv();
        tvHears(false);
        if (!tv) handOver();
        Stopwatch.stop();
        if (tv) return;                                                // the TV plays on, and keeps the place itself
        if (video != null && file != null && !loaded()) video.pause();                    // not loaded yet, or it cannot play: the place of last time stays
        else if (video != null && file != null) {
            float pos = video.getCurrentPosition() / 1000f, dur = Math.max(0, video.getDuration()) / 1000f;
            android.content.SharedPreferences.Editor ed = app.prefs().edit().putFloat("vpos_" + file.getName(), pos).putLong("vpost_" + file.getName(), System.currentTimeMillis());
            if (dur > 30) {
                ed.putFloat("vdur_" + file.getName(), dur);
                if (pos > dur - 45 || pos > dur * 0.93f) ed.putBoolean("vdone_" + file.getName(), true);      // watched to the end (credits do not count)
            }
            ed.apply();
            if (isInPictureInPictureMode()) return;                    // the small window plays on
            goOn = video.isPlaying() && !app.prefs().getBoolean("headphone_mode", true);
            video.pause();
            nod.stop();
        }
    }

    @Override protected void onDestroy() {
        super.onDestroy();
        h.removeCallbacksAndMessages(null);
        if (glide != null) glide.cancel();
        nod.stop();
        if (video != null) video.release();
        scrubEx.execute(() -> { try { if (scrubR != null) scrubR.release(); } catch (Exception ignored) { } });
        scrubEx.shutdown();
        if (session != null) { session.setActive(false); session.release(); session = null; }
        try { unregisterReceiver(noisy); } catch (RuntimeException ignored) { }
        pipListen(false);
    }
}
