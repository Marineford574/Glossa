package com.batchmine.pocket;

import android.app.Activity;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.BaseAdapter;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import com.batchmine.pocket.core.Book;
import com.batchmine.pocket.core.PcLink;
import com.batchmine.pocket.core.Subs;
import com.batchmine.pocket.core.WordCount;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Reading a book, laid out like the PC's Reader: a bar with the title (tap to rename), the language and the tools (listen, contents,
 * options); the chapter's text with its words coloured and tappable; under it the book's progress, ‹ Back / Next › and how many words
 * of this chapter you don't know yet (tap: the word list). Position remembered.
 */
public final class Reader extends Activity implements UnderCard.Page {
    private App app;
    private Book book;
    private Colourer col;
    private int chapter, firstPara;
    private ListView list;
    private TextView chapLine, unkText, posText;
    private FrameLayout bookBar;
    private View bookFill;
    private android.widget.Button backBtn, nextBtn;
    private LinearLayout undoBar, warmBar;
    private PcSign pcSign;
    private English english;                   // the translation beside the text
    private final Set<Integer> enOpen = new HashSet<>(), enAsked = new HashSet<>();    // paragraphs of this chapter whose English is shown / asked for
    private boolean enFailed;
    private int litPara = -1;                   // the sentence lit together with its English: the paragraph, and which of its pieces
    private int litBit = -1;
    private Stress stress;                      // stress marks (Russian, Bulgarian)
    private float size = 19;
    private int base, count;                     // the page on screen: paragraphs base .. base+count-1 of the chapter
    private View topBarV, topLine, navBarV, topBox, bottomBox;
    private boolean barsShown = true;
    private android.widget.ImageView mangaImg;      // a manga from the PC: the page's picture above the text of its bubbles
    private int mangaShown = -1;
    private Runnable recolour;                // colours the words of the open page again without first showing it plain (after a card / known)
    private SharedPreferences sp;
    private TextToSpeech tts;
    private boolean speaking;
    private int speakAt = -1;
    private int sayFrom = -1, sayTo = -1;           // read-along (8 Dec 2026): the word being said in paragraph speakAt
    private android.widget.ImageView listenIcon;
    private PageLook look;                          // the page's colours, line spacing and margins (24 Dec 2026)
    private Turner turner;                          // a tap at the edge and the volume keys turn the page
    private FindBar finder;
    private Versions versions;                                     // the same passage elsewhere (⇆)
    private PageMarks marks;
    private android.widget.ImageView markBtn;
    private FrameLayout frame;
    private Audiobook audio;                        // the narrator's voice, for a book whose audiobook is on the PC (22 Dec 2026)
    private boolean follow = true, byHand, wordOpen;  // follow: the page goes along with the audiobook; byHand: you scroll; wordOpen: paused for a word
    private long sawAt;
    private int drawnAt;                            // where the page was opened (its row in the list)
    private final Map<String, Integer> unknown = new LinkedHashMap<>();   // this chapter's unknown words, most frequent first

    private static final String[] FONT_KEYS = {"serif", "sans", "light", "condensed", "mono", "medium", "black", "casual", "cursive", "smallcaps", "serifmono"};
    private static final String[] FONT_NAMES = {"Serif (like a book)", "Sans-serif", "Sans-serif light", "Condensed", "Monospace", "Sans-serif medium", "Sans-serif black (heavy)", "Casual (handwritten)", "Cursive", "Small caps", "Typewriter serif"};
    private static final int[] PAGE_CHARS = {0, 1200, 2500, 5000};
    private static final String[] PAGE_NAMES = {"The whole chapter", "A little (about 1 200 characters)", "Some (about 2 500)", "A lot (about 5 000)"};

    private int fontIndex() {
        String k = sp.getString("rd_font", sp.getBoolean("rd_serif", true) ? "serif" : "sans");
        for (int i = 0; i < FONT_KEYS.length; i++) if (FONT_KEYS[i].equals(k)) return i;
        return 0;
    }

    private android.graphics.Typeface typeface() {
        switch (FONT_KEYS[fontIndex()]) {
            case "sans": return android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.NORMAL);
            case "light": return android.graphics.Typeface.create("sans-serif-light", android.graphics.Typeface.NORMAL);
            case "condensed": return android.graphics.Typeface.create("sans-serif-condensed", android.graphics.Typeface.NORMAL);
            case "mono": return android.graphics.Typeface.MONOSPACE;
            case "medium": return Ui.medium();
            case "black": return android.graphics.Typeface.create("sans-serif-black", android.graphics.Typeface.NORMAL);
            case "casual": return android.graphics.Typeface.create("casual", android.graphics.Typeface.NORMAL);
            case "cursive": return android.graphics.Typeface.create("cursive", android.graphics.Typeface.NORMAL);
            case "smallcaps": return android.graphics.Typeface.create("sans-serif-smallcaps", android.graphics.Typeface.NORMAL);
            case "serifmono": return android.graphics.Typeface.create("serif-monospace", android.graphics.Typeface.NORMAL);
            default: return android.graphics.Typeface.SERIF;
        }
    }

    static int[] position(String id) {
        SharedPreferences p = App.get().prefs();
        return new int[]{p.getInt("rc_" + id, 0), p.getInt("rp_" + id, 0)};
    }

    private String lang() { return book.lang.isEmpty() ? app.lang() : book.lang; }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        app = App.get();
        sp = app.prefs();
        String id = getIntent().getStringExtra("id");
        try {
            book = Book.read(new File(app.dir("books"), id + ".json"));
        } catch (IOException | RuntimeException e) { app.report("Could not open book " + id, e); Ui.toast(this, "Could not open the book"); finish(); return; }
        String own = sp.getString("btitle_" + id, "");
        if (!own.isEmpty()) book.title = own;
        if (book.chapters.isEmpty()) { Ui.toast(this, "This book has no text"); finish(); return; }
        col = new Colourer(app.lang().equals(book.lang) || book.lang.isEmpty() ? app.lang() : book.lang);
        col.colours = app.flag("colours", true);
        marks = new PageMarks(book);
        size = sp.getFloat(app.lk("fs"), sp.getFloat("fs", 19));
        chapter = Math.max(0, Math.min(sp.getInt("rc_" + id, 0), book.chapters.size() - 1));
        firstPara = Math.max(0, sp.getInt("rp_" + id, 0));
        int to = getIntent().getIntExtra("chapter", -1);                        // opened at a chapter (Latin by chapter)
        if (b == null && to >= 0 && to < book.chapters.size() && (to != chapter || getIntent().hasExtra("para"))) { chapter = to; firstPara = Math.max(0, getIntent().getIntExtra("para", 0)); }
        if (sp.getBoolean("rd_awake", false)) getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

        Ui.bars(this);
        // the text fills the screen; the bars lie over it and slide away while you scroll down, back while you scroll up
        frame = new FrameLayout(this);
        list = new ListView(this);
        list.setDividerHeight(0);
        dress();
        list.setClipToPadding(false);
        list.setOnScrollListener(new android.widget.AbsListView.OnScrollListener() {
            private int state, lastFirst = -1, lastTop, moved;
            @Override public void onScrollStateChanged(android.widget.AbsListView v, int s) {
                state = s; moved = 0;
                if (s == SCROLL_STATE_TOUCH_SCROLL) byHand = true;
                else if (s == SCROLL_STATE_IDLE && byHand) { byHand = false; if (audio != null && audio.open()) followed(voiceSeen()); }
            }
            @Override public void onScroll(android.widget.AbsListView v, int first, int vis, int total) {
                progress();
                View c0 = v.getChildAt(0);
                int top = c0 == null ? 0 : c0.getTop();
                if (state != SCROLL_STATE_IDLE && lastFirst >= 0 && (byHand || audio == null || !audio.open())) {      // (not when the audiobook turns the page)
                    int d = first == lastFirst ? lastTop - top : (first > lastFirst ? Ui.dp(Reader.this, 30) : -Ui.dp(Reader.this, 30));
                    moved = (moved > 0) == (d > 0) ? moved + d : d;          // the same direction adds up; a turn starts again
                    if (moved > Ui.dp(Reader.this, 24)) bars(false);
                    else if (moved < -Ui.dp(Reader.this, 16)) bars(true);
                }
                if (first + vis >= total && total > 0) {                    // the end of the page: Next must be reachable
                    View last = v.getChildAt(vis - 1);
                    if (last != null && last.getBottom() <= v.getHeight() - v.getPaddingBottom() + Ui.dp(Reader.this, 4) && state != SCROLL_STATE_IDLE) bars(true);
                }
                lastFirst = first;
                lastTop = top;
            }
        });
        FrameLayout.LayoutParams listLp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        if (book.manga) {
            int h = getResources().getDisplayMetrics().heightPixels, split = Math.round(h * 0.6f);
            mangaImg = new android.widget.ImageView(this);
            mangaImg.setScaleType(android.widget.ImageView.ScaleType.FIT_CENTER);
            mangaImg.setBackgroundColor(Ui.BG);
            mangaImg.setOnClickListener(v -> bars(!barsShown));                      // a tap on the picture shows or hides the bars
            frame.addView(mangaImg, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, split, Gravity.TOP));
            listLp.topMargin = split;
        }
        frame.addView(list, listLp);

        LinearLayout top = Ui.col(this);
        top.setBackgroundColor(Ui.BG);
        top.setClickable(true);
        topBarV = topBar();
        top.addView(topBarV);
        chapLine = Ui.text(this, "", 13, Ui.DIM);
        chapLine.setPadding(Ui.dp(this, 16), 0, Ui.dp(this, 16), Ui.dp(this, 6));
        chapLine.setSingleLine(true);
        chapLine.setEllipsize(android.text.TextUtils.TruncateAt.END);
        chapLine.setOnClickListener(v -> contents());
        LinearLayout under = Ui.row(this);                      // the chapter (tap: contents) and, at the right, whether the PC is there
        under.setGravity(Gravity.CENTER_VERTICAL);
        under.setPadding(0, 0, Ui.dp(this, 12), Ui.dp(this, 6));
        chapLine.setPadding(Ui.dp(this, 16), Ui.dp(this, 4), Ui.dp(this, 10), Ui.dp(this, 4));
        under.addView(chapLine, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        pcSign = new PcSign(this);
        under.addView(smallBtn(R.drawable.ic_mn_search, "Find in the book", v -> finder.open()));
        markBtn = smallBtn(R.drawable.ic_rd_mark_o, "Bookmark this page", v -> bookmark());
        under.addView(markBtn);
        versions = new Versions(this, book);
        TextView vers = Ui.text(this, "⇆", 18, Ui.DIM);
        vers.setGravity(Gravity.CENTER);
        vers.setBackground(Ui.press(0x00000000, 0, Ui.dp(this, 99)));
        vers.setContentDescription("Other versions of this passage");
        vers.setOnClickListener(v -> versions.open(chapter, base + list.getFirstVisiblePosition()));
        vers.setVisibility(View.GONE);
        under.addView(vers, new LinearLayout.LayoutParams(Ui.dp(this, 38), Ui.dp(this, 36)));
        versions.look(() -> vers.setVisibility(View.VISIBLE));
        under.addView(pcSign.view);
        top.addView(under);
        View line = new View(this);
        line.setBackgroundColor(Ui.LINE);
        top.addView(line, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1));
        topLine = line;
        topBox = top;
        frame.addView(top, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP));

        LinearLayout bottom = Ui.col(this);
        bottom.setClickable(true);
        undoBar = Ui.row(this);
        undoBar.setVisibility(View.GONE);
        undoBar.setBackgroundColor(Ui.BG);
        bottom.addView(undoBar);
        warmBar = Ui.row(this);
        warmBar.setVisibility(View.GONE);
        warmBar.setBackgroundColor(Ui.BG);
        bottom.addView(warmBar);
        audio = new Audiobook(this, book, voicePage);
        bottom.addView(audio.view());
        finder = new FindBar(this, book, findPage);
        bottom.addView(finder.view());
        navBarV = navBar();
        navBarV.setBackgroundColor(Ui.BG);
        bottom.addView(navBarV);
        bottomBox = bottom;
        frame.addView(bottom, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM));
        // the text starts under the top bar and ends above the bottom one (it scrolls under them once they slide away)
        View.OnLayoutChangeListener pads = (v, l1, t1, r1, b1, l0, t0, r0, b0) -> {
            int pt = (book.manga ? 0 : topBox.getHeight()) + Ui.dp(this, 8), pb = bottomBox.getHeight() + Ui.dp(this, 24);
            if (list.getPaddingTop() != pt || list.getPaddingBottom() != pb) list.post(() -> {
                int was = list.getPaddingTop();
                View c0 = list.getChildAt(0);
                list.setPadding(0, pt, 0, pb);
                if (was != pt) list.setSelectionFromTop(c0 == null ? drawnAt : list.getFirstVisiblePosition(), (c0 == null ? 0 : c0.getTop() - was) + pt - list.getListPaddingTop());    // else a long chapter's first lines stay under the top bar
            });
        };
        top.addOnLayoutChangeListener(pads);
        bottom.addOnLayoutChangeListener(pads);
        setContentView(frame);
        int wide = View.MeasureSpec.makeMeasureSpec(getResources().getDisplayMetrics().widthPixels, View.MeasureSpec.EXACTLY);     // right from the start, so the first lines are not laid out under the bar
        top.measure(wide, View.MeasureSpec.UNSPECIFIED);
        bottom.measure(wide, View.MeasureSpec.UNSPECIFIED);
        list.setPadding(0, (book.manga ? 0 : top.getMeasuredHeight()) + Ui.dp(this, 8), 0, bottom.getMeasuredHeight() + Ui.dp(this, 24));
        english = new English(book.id, lang());
        english.findPublished(() -> { if (!isFinishing()) refresh(); });
        turner = new Turner(this, sp, list, turned);
        english.match.refresh(book, () -> { if (!isFinishing()) refresh(); });
        draw(false);
        marks.sync(() -> { if (!isFinishing()) { showMark(); refresh(); } });       // bookmarks and highlights, both ways
        countWords();
        if (base + list.getFirstVisiblePosition() == 0 && firstPara == 0) wordsFirst();
        if (getIntent().getBooleanExtra("listen", false)) { getIntent().removeExtra("listen"); listen(); }
    }

    // ---------------------------------------------------------------- the bars
    private View iconBtn(int res, String what, View.OnClickListener l) {
        android.widget.ImageView iv = Ui.icon(this, res, 22, Ui.TEXT);
        iv.setPadding(Ui.dp(this, 10), Ui.dp(this, 10), Ui.dp(this, 10), Ui.dp(this, 10));
        iv.setBackground(Ui.press(0x00000000, 0, Ui.dp(this, 99)));
        iv.setContentDescription(what);
        iv.setOnClickListener(l);
        iv.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(this, 44), Ui.dp(this, 44)));
        return iv;
    }

    private android.widget.ImageView smallBtn(int res, String what, View.OnClickListener l) {
        android.widget.ImageView iv = (android.widget.ImageView) iconBtn(res, what, l);
        iv.setPadding(Ui.dp(this, 9), Ui.dp(this, 9), Ui.dp(this, 9), Ui.dp(this, 9));
        iv.setColorFilter(Ui.DIM);
        iv.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(this, 38), Ui.dp(this, 36)));
        return iv;
    }

    private View topBar() {
        LinearLayout bar = Ui.row(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(Ui.dp(this, 4), Ui.dp(this, 6), Ui.dp(this, 4), Ui.dp(this, 2));
        TextView back = Ui.text(this, "‹", 26, Ui.TEXT);
        back.setGravity(Gravity.CENTER);
        back.setBackground(Ui.press(0x00000000, 0, Ui.dp(this, 99)));
        back.setContentDescription("Back to the books");
        back.setOnClickListener(v -> finish());
        bar.addView(back, new LinearLayout.LayoutParams(Ui.dp(this, 40), Ui.dp(this, 44)));
        TextView t = Ui.text(this, book.title, 17, Ui.TEXT);
        t.setTypeface(Ui.medium());
        Ui.oneLine(t);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        t.setOnClickListener(v -> rename(t));
        bar.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        LinearLayout.LayoutParams swl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        swl.rightMargin = Ui.dp(this, 4);
        bar.addView(Stopwatch.chip(this, "read", Ui.DIM, Ui.CARD2), swl);
        View ls = iconBtn(R.drawable.ic_rd_listen, "Listen", v -> listen());
        listenIcon = (android.widget.ImageView) ls;
        bar.addView(ls);
        if (!"en".equals(lang())) {
            TextView en = Ui.text(this, "EN", 14, Ui.TEXT);
            en.setTypeface(Ui.bold());
            en.setGravity(Gravity.CENTER);
            en.setBackground(Ui.press(0x00000000, 0, Ui.dp(this, 99)));
            en.setContentDescription("English beside the text");
            en.setOnClickListener(v -> englishMenu());
            bar.addView(en, new LinearLayout.LayoutParams(Ui.dp(this, 44), Ui.dp(this, 44)));
        }
        bar.addView(iconBtn(R.drawable.ic_pl_tune, "Reader options", v -> options()));
        return bar;
    }

    private View navBar() {
        LinearLayout box = Ui.col(this);
        box.setPadding(Ui.dp(this, 12), Ui.dp(this, 4), Ui.dp(this, 12), Ui.dp(this, 10));
        // the book's progress (the PC's .rprog line)
        bookBar = new FrameLayout(this);
        bookBar.setBackground(Ui.round(Ui.mix(Ui.CARD, Ui.TEXT, 0.12f), Ui.dp(this, 2)));
        bookBar.setClipToOutline(true);
        bookFill = new View(this);
        bookFill.setBackground(Ui.round(Ui.ACCENT, Ui.dp(this, 2)));
        bookBar.addView(bookFill, new FrameLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT));
        box.addView(bookBar, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 3)));
        LinearLayout r = Ui.row(this);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(0, Ui.dp(this, 8), 0, 0);
        boolean big = Kit.bigText(this);                                       // no room for the words: the arrows alone
        backBtn = Ui.button(this, big ? "‹" : "‹ Back", v -> step(false));
        nextBtn = Ui.primary(this, big ? "›" : "Next ›", v -> step(true));
        backBtn.setContentDescription("Back");
        nextBtn.setContentDescription("Next");
        LinearLayout mid = Ui.col(this);
        mid.setGravity(Gravity.CENTER);
        float less = Math.min(1f, 1.4f / Math.max(1f, getResources().getConfiguration().fontScale));     // very large text: the foot grows with it only so far
        posText = Ui.text(this, "", 13 * less, Ui.TEXT);
        posText.setGravity(Gravity.CENTER);
        unkText = Ui.text(this, "", 12 * less, Ui.DIM);
        for (TextView t : new TextView[]{posText, unkText}) { Ui.oneLine(t); }
        unkText.setGravity(Gravity.CENTER);
        mid.addView(posText);
        mid.addView(unkText);
        mid.setBackground(Ui.press(0x00000000, 0, Ui.dp(this, Ui.RS)));
        mid.setPadding(Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4));
        mid.setOnClickListener(v -> wordList());
        r.addView(backBtn);
        r.addView(mid, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        r.addView(nextBtn);
        box.addView(r);
        return box;
    }

    private void progress() {
        if (bookBar == null || list == null) return;
        showMark();
        int before = 0, all = Math.max(1, book.paraCount());
        for (int i = 0; i < chapter && i < book.chapters.size(); i++) before += book.chapters.get(i).paras.size();
        float f = (before + base + list.getFirstVisiblePosition()) / (float) all;
        int w = Math.round(bookBar.getWidth() * Math.max(0, Math.min(1, f)));
        if (bookFill.getLayoutParams().width != w) { bookFill.getLayoutParams().width = w; bookFill.requestLayout(); }
        List<int[]> pg = pageChars() > 0 ? pages() : null;
        if (words != null && words.total > 0 && sp.getBoolean("rd_wordfoot", false)) {
            int[] at = here();
            posText.setText(WordCount.say(words.read(at[0], at[1])) + " / " + (Kit.bigText(this) ? WordCount.say(words.total) : Contents.say(words.total)));
        } else posText.setText((chapter + 1) + " / " + book.chapters.size() + (pg == null ? "" : Kit.bigText(this) ? " · " : " · page " + (pageOf(pg, base) + 1) + "/" + pg.size()) + " · " + Math.round(f * 100) + " %");
    }

    /** How many words the book has in its language, chapter by chapter; null until they are counted. */
    private WordCount words;

    /** The paragraph at the top of the screen; the end of the book when its last line is on it. */
    private int[] here() {
        int p = base + list.getFirstVisiblePosition(), last = book.chapters.get(chapter).paras.size() - 1;
        View z = list.getChildAt(list.getChildCount() - 1);
        boolean end = chapter == book.chapters.size() - 1 && z != null && base + list.getLastVisiblePosition() >= last && z.getBottom() <= list.getHeight() + Ui.dp(this, 2);
        return new int[]{chapter, end ? last + 1 : p};
    }

    private void countWords() {
        app.bg(() -> {
            WordCount w = Contents.count(book, lang());
            app.post(() -> { if (isFinishing()) return; words = w; progress(); if (counted != null) counted.run(); });
        });
    }

    // ---------------------------------------------------------------- the bars slide away
    /** Shows or hides the bars over the text (scrolling down hides them, scrolling up or the end of the page brings them back). */
    private void bars(boolean show) {
        if (show == barsShown || topBox == null) return;
        barsShown = show;
        topBox.animate().translationY(show ? 0 : -topBox.getHeight()).setDuration(180).start();
        bottomBox.animate().translationY(show ? 0 : bottomBox.getHeight()).setDuration(180).start();
    }

    @Override public boolean dispatchKeyEvent(android.view.KeyEvent e) { return turner != null && turner.key(e) || Pad.key(this, e, "reader", this::pad) || super.dispatchKeyEvent(e); }

    @Override public boolean dispatchGenericMotionEvent(android.view.MotionEvent e) { return Pad.motion(this, e, "reader", this::pad) || super.dispatchGenericMotionEvent(e); }

    /** The controller: pages, scrolling, picking a word of the page. */
    private boolean pad(String a) {
        switch (a) {
            case "next": step(true); return true;
            case "prev": step(false); return true;
            case "scrollUp": case "scrollDown": list.smoothScrollBy((int) (list.getHeight() * 0.6f) * (a.equals("scrollUp") ? -1 : 1), 250); return true;
            case "pick": {
                List<TextView> tvs = new ArrayList<>();
                for (int c = 0; c < list.getChildCount(); c++) if (list.getChildAt(c) instanceof TextView) tvs.add((TextView) list.getChildAt(c));
                Runnable pick = () -> { if (!Pad.Picker.start(this, tvs, null)) Ui.toast(this, "No words on this page yet"); };
                if (look.loosen(tvs)) list.post(() -> list.post(pick)); else pick.run();
                return true;
            }
            case "back": onBackPressed(); return true;
            default: return false;
        }
    }

    @Override public void onBackPressed() { if (finder != null && finder.showing()) finder.close(); else if (!barsShown) bars(true); else super.onBackPressed(); }

    // ---------------------------------------------------------------- turning the page, its look, find, bookmarks (24 Dec 2026)
    private void dress() {
        look = new PageLook(sp);
        col.ink = look.ink;
        col.dim = look.dim();
        frame.setBackgroundColor(look.back);
        list.setBackgroundColor(look.back);
        list.setCacheColorHint(0);
    }

    private final Turner.Page turned = new Turner.Page() {
        @Override public int[] seen() { return new int[]{seeTop(), seeBottom()}; }
        @Override public void clear() { bars(false); if (audio.open()) followed(false); list.post(Reader.this::progress); }
        @Override public void beyond(boolean forward) {
            if (!forward && chapter == 0 && base == 0) { bars(true); return; }
            if (forward && chapter == book.chapters.size() - 1 && base + count >= book.chapters.get(chapter).paras.size()) { bars(true); Ui.toast(Reader.this, "The end of the book"); return; }
            step(forward);
            if (!forward) { list.setSelection(count - 1); list.post(() -> Turner.scroll(list, 1 << 20)); }      // back: to the end of what comes before
        }
        @Override public int margin() { return look.side(Reader.this, wide(), android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_SP, size, getResources().getDisplayMetrics())); }
        @Override public boolean sounds() { return speaking || audio.open(); }
    };

    private final FindBar.Page findPage = new FindBar.Page() {
        @Override public int[] here() { return new int[]{chapter, base + list.getFirstVisiblePosition()}; }
        @Override public void go(com.batchmine.pocket.core.BookFind.Hit h) {
            if (h.chapter != chapter || h.para < base || h.para >= base + count) { stopListening(); chapter = h.chapter; firstPara = h.para; draw(false); }
            else refresh();
            bars(true);
            list.setSelection(h.para - base);
            list.post(() -> {                                                   // a long paragraph: down to the line of the word
                int[] y = lineOf(h.para, h.from);
                if (y != null && y[1] > seeBottom() - Ui.dp(Reader.this, 24)) Turner.scroll(list, y[0] - seeTop() - (seeBottom() - seeTop()) / 4);
            });
        }
        @Override public void redraw() { refresh(); }
    };

    private int wide() { return list.getWidth() > 0 ? list.getWidth() : getResources().getDisplayMetrics().widthPixels; }

    /** The word card stands at the right, CARD wide (0: it is closed): the text moves out of its way as far as there is room. */
    void beside(int card) {
        int over = Math.min(turned.margin() - Ui.dp(this, 12), card + Ui.dp(this, 12) - turned.margin());
        list.animate().translationX(card == 0 ? 0 : -Math.max(0, over)).setDuration(180).start();
    }

    /** The paragraphs on the screen: {first, last}. */
    private int[] onScreen() {
        int from = base + list.getFirstVisiblePosition(), to = Math.max(from, base + list.getLastVisiblePosition());
        View c0 = list.getChildAt(0);
        if (c0 != null && to > from && c0.getBottom() <= seeTop() + Ui.dp(this, 8)) from++;      // only its last bit, under the bar
        return new int[]{from, to};
    }

    private void bookmark() {
        int[] s = onScreen();
        boolean on = marks.toggle(chapter, s[0], s[1], this::showMark);
        Buzz.tick(markBtn);
        showMark();
        Ui.toast(this, on ? "Bookmarked: find it under Contents" : "Bookmark removed");
    }

    private int markShown = -1;

    private void showMark() {
        if (markBtn == null || list == null || marks == null) return;
        int[] s = onScreen();
        int on = marks.at(chapter, s[0], s[1]) != null ? 1 : 0;
        if (on == markShown) return;
        markShown = on;
        markBtn.setImageResource(on == 1 ? R.drawable.ic_rd_mark : R.drawable.ic_rd_mark_o);
        markBtn.setColorFilter(on == 1 ? Ui.ACCENT : Ui.DIM);
        markBtn.setContentDescription(on == 1 ? "Take the bookmark off" : "Bookmark this page");
    }

    private void bookmarksSheet() {
        List<Object> all = marks.all();
        if (all.isEmpty()) { Ui.alert(this, "Bookmarks", "None yet. The ribbon under the title marks the page you are on."); return; }
        LinearLayout l = Ui.col(this);
        l.setPadding(Ui.dp(this, 12), 0, Ui.dp(this, 12), Ui.dp(this, 16));
        android.app.Dialog[] d = new android.app.Dialog[1];
        LinearLayout g = Ui.group(this);
        for (Object o : all) {
            Map<String, Object> m = com.batchmine.pocket.core.Json.obj(o);
            int c = (int) com.batchmine.pocket.core.Json.num(m.get("c"), 0), p = (int) com.batchmine.pocket.core.Json.num(m.get("p"), 0);
            if (c < 0 || c >= book.chapters.size()) continue;
            View[] row = new View[1];
            View off = iconBtn(R.drawable.ic_mn_trash, "Remove this bookmark", v -> { marks.remove(m, this::showMark); markShown = -1; showMark(); row[0].setVisibility(View.GONE); });
            row[0] = Ui.srow(g, com.batchmine.pocket.core.Json.str(m.get("label"), "") + "…", (c + 1) + " · " + book.chapters.get(c).title, off, v -> { Ui.dismiss(d[0]); stopListening(); chapter = c; firstPara = Math.max(0, p); draw(false); });
        }
        l.addView(g);
        d[0] = Ui.sheet(this, "Bookmarks", Ui.scroll(this, l), true);
    }

    // ---------------------------------------------------------------- pages
    /** How much of a chapter is on one page: 0 = the whole chapter, otherwise about this many characters. */
    private int pageChars() { return sp.getInt("rd_page", 0); }

    /** The chapter cut into pages of whole paragraphs, each at least pageChars() long (the last may be shorter). */
    private List<int[]> pages() {
        List<String> ps = book.chapters.get(chapter).paras;
        List<int[]> out = new ArrayList<>();
        int n = pageChars();
        if (n <= 0 || ps.isEmpty()) { out.add(new int[]{0, ps.size()}); return out; }
        int from = 0, len = 0;
        for (int i = 0; i < ps.size(); i++) {
            len += ps.get(i).length();
            if (len >= n) { out.add(new int[]{from, i + 1}); from = i + 1; len = 0; }
        }
        if (from < ps.size()) {
            if (!out.isEmpty() && len < n / 3) out.get(out.size() - 1)[1] = ps.size();   // a tiny tail joins the page before
            else out.add(new int[]{from, ps.size()});
        }
        return out;
    }

    private int pageOf(List<int[]> pg, int para) {
        for (int i = 0; i < pg.size(); i++) if (para < pg.get(i)[1]) return i;
        return pg.size() - 1;
    }

    /** Next / Back: a page when pages are on, otherwise a chapter; at the end of a chapter on to the next one. */
    private void step(boolean forward) {
        List<int[]> pg = pages();
        int p = pageOf(pg, base);
        if (forward) {
            if (p + 1 < pg.size()) { stopListening(); firstPara = pg.get(p + 1)[0]; draw(false); list.setSelection(0); }
            else go(chapter + 1, true);
        } else {
            if (p > 0) { stopListening(); firstPara = pg.get(p - 1)[0]; draw(false); }
            else if (chapter > 0) { go(chapter - 1, false); if (pageChars() > 0) { firstPara = -1; draw(false); } }
        }
    }

    // ---------------------------------------------------------------- moving
    private void go(int c, boolean forward) {
        if (c < 0 || c >= book.chapters.size()) return;
        stopListening();
        if (forward && sp.getBoolean("rd_pageknown", false)) markChapterKnownQuietly();
        chapter = c;
        firstPara = 0;
        draw(false);
        if (forward) wordsFirst();
    }

    /** "Turning the page marks the rest as known" (the PC's option): the unknown words of the chapter you leave, with Undo. */
    private void markChapterKnownQuietly() {
        Set<String> words = new HashSet<>(unknown.keySet());
        if (words.isEmpty()) return;
        app.store(lang()).markKnown(words);
        int left = chapter;
        undoBar.removeAllViews();
        undoBar.setPadding(Ui.dp(this, 16), Ui.dp(this, 6), Ui.dp(this, 12), 0);
        undoBar.setGravity(Gravity.CENTER_VERTICAL);
        undoBar.addView(Ui.weight(Ui.text(this, words.size() + " word(s) of chapter " + (left + 1) + " marked known", 13, Ui.DIM), 1));
        undoBar.addView(Ui.small(this, "Undo", v -> { app.store(lang()).markUnknown(words); undoBar.setVisibility(View.GONE); soft(); }));
        undoBar.setVisibility(View.VISIBLE);
        undoBar.postDelayed(() -> undoBar.setVisibility(View.GONE), 12000);
    }

    private void rename(TextView t) {
        android.widget.EditText in = Ui.input(this, book.title, "Title");
        LinearLayout box = Ui.col(this);
        box.setPadding(Ui.dp(this, 16), 0, Ui.dp(this, 16), Ui.dp(this, 16));
        box.addView(in);
        android.app.Dialog[] d = new android.app.Dialog[1];
        Ui.add(box, Ui.buttons(this, Ui.flat(this, "Cancel", v -> Ui.dismiss(d[0])), Ui.primary(this, "Rename", v -> {
            String s = in.getText().toString().trim();
            if (s.isEmpty()) return;
            book.title = s;
            sp.edit().putString("btitle_" + book.id, s).apply();
            t.setText(s);
            Ui.dismiss(d[0]);
        })), 12);
        d[0] = Ui.sheet(this, "Rename the book", box, false);
    }

    /** The speaking partner, about this chapter as far as it is read (all of it when it has only begun). */
    private void talk() {
        List<String> ps = book.chapters.get(chapter).paras;
        String all = String.join("\n", ps), read = String.join("\n", ps.subList(0, Math.max(0, Math.min(ps.size(), base + list.getLastVisiblePosition() + 1))));
        stopListening();
        SpeakPartner.open(this, lang(), book.chapters.get(chapter).title, read.length() < 400 ? all : read, "chapter", book.id + ":" + chapter, null);
    }

    /** The chapters, the one you are in marked; tap one to go there (the PC's ☰ Contents). */
    private void contents() {
        LinearLayout l = Ui.col(this);
        l.setPadding(Ui.dp(this, 8), 0, Ui.dp(this, 8), Ui.dp(this, 12));
        android.app.Dialog[] d = new android.app.Dialog[1];
        int nh = highlights().length();
        Flow tools = new Flow(this, 8);
        tools.addView(Kit.assist(this, "Find", "Find in the book", false, v -> { Ui.dismiss(d[0]); finder.open(); }));
        tools.addView(Kit.assist(this, "Bookmarks (" + marks.all().size() + ")", "Bookmarks", false, v -> { Ui.dismiss(d[0]); bookmarksSheet(); }));
        tools.addView(Kit.assist(this, "Highlights (" + nh + ")", "Highlights", false, v -> { Ui.dismiss(d[0]); highlightsSheet(); }));
        if (App.get().pc() != null) tools.addView(Kit.assist(this, "Talk about it", "Talk about this chapter with the speaking partner", false, v -> { Ui.dismiss(d[0]); talk(); }));
        Ui.add(l, tools, 8);
        LinearLayout rows = Ui.col(this);
        l.addView(rows);
        android.widget.ScrollView sv = Ui.scroll(this, l);
        View cur = contentRows(rows, d);
        counted = () -> contentRows(rows, d);                                 // a long book is still being counted: the numbers come into the open list
        d[0] = Ui.sheet(this, "Contents", sv, true);
        if (cur != null) sv.post(() -> sv.scrollTo(0, Math.max(0, rows.getTop() + cur.getTop() - sv.getHeight() / 3)));
    }

    private Runnable counted;

    private View contentRows(LinearLayout l, android.app.Dialog[] d) {
        l.removeAllViews();
        if (words == null || words.total > 0) {
            int[] at = here();
            TextView w = Ui.text(this, words == null ? "Counting the words…" : WordCount.say(words.read(at[0], at[1])) + " of " + Contents.say(words.total) + " read", 13, Ui.DIM);
            w.setPadding(Ui.dp(this, 12), Ui.dp(this, 2), Ui.dp(this, 12), Ui.dp(this, 6));
            l.addView(w);
        }
        return Contents.rows(this, l, book, chapter, words, null, k -> { Ui.dismiss(d[0]); go(k, false); });
    }

    /** Text size, font, colours and the page-turn marking: the PC's Reader options, as a sheet. */
    private void options() {
        android.app.Dialog[] opts = new android.app.Dialog[1];
        LinearLayout l = Ui.col(this);
        l.setPadding(Ui.dp(this, 12), 0, Ui.dp(this, 12), Ui.dp(this, 16));
        l.addView(Ui.section(this, "Text"));
        LinearLayout g = Ui.group(this);
        LinearLayout sz = Ui.row(this);
        TextView val = Ui.text(this, Math.round(size) + "", 15, Ui.TEXT);
        val.setGravity(Gravity.CENTER);
        val.setMinWidth(Ui.dp(this, 36));
        sz.addView(Ui.small(this, "A−", v -> { font(-1); val.setText(Math.round(size) + ""); }));
        sz.addView(val);
        sz.addView(Ui.small(this, "A+", v -> { font(1); val.setText(Math.round(size) + ""); }));
        Ui.srow(g, "Text size", null, sz, null);
        int fi = fontIndex();
        Ui.pickRow(g, "Font", FONT_NAMES[fi], v -> Ui.choose(this, "Font", FONT_NAMES, fontIndex(), i -> {
            sp.edit().putString("rd_font", FONT_KEYS[i]).apply();
            Ui.dismiss(opts[0]);
            draw(true);
            options();
        }));
        int pc = pageChars();
        int pi = 0;
        for (int i = 0; i < PAGE_CHARS.length; i++) if (PAGE_CHARS[i] == pc) pi = i;
        final int pcur = pi;
        Ui.pickRow(g, "On one page", PAGE_NAMES[pi], v -> Ui.choose(this, "How much is on one page", PAGE_NAMES, pcur, i -> {
            sp.edit().putInt("rd_page", PAGE_CHARS[i]).apply();
            Ui.dismiss(opts[0]);
            firstPara = base + (list == null ? 0 : list.getFirstVisiblePosition());
            draw(false);
            options();
        }));
        l.addView(g);
        l.addView(Ui.section(this, "Page"));
        LinearLayout g1 = Ui.group(this);
        PageLook.rows(this, g1, sp, () -> { dress(); draw(true); });
        Turner.rows(g1, sp);
        Menu.segRow(g1, "At the bottom of the page", new String[]{"Chapter and page", "Words read"}, sp.getBoolean("rd_wordfoot", false) ? 1 : 0, i -> { sp.edit().putBoolean("rd_wordfoot", i == 1).apply(); progress(); });
        l.addView(g1);
        l.addView(Ui.section(this, "Words"));
        LinearLayout g2 = Ui.group(this);
        Ui.switchRow(g2, "Colour the unknown words", "Off: plain text; tapping a word still opens its card.", col.colours, (b, on) -> {
            col.colours = on;
            sp.edit().putBoolean(app.lk("colours"), on).apply();
            draw(true);
        });
        Ui.switchRow(g2, "Underline only", "A coloured line under the words, no coloured background.", Ui.ulOnly, (b, on) -> {
            Ui.ulOnly = on;
            sp.edit().putBoolean("ulonly", on).apply();
            draw(true);
        });
        Ui.switchRow(g2, "Next › marks the rest as known", "Going to the next chapter adds its still-coloured words to your known words (the ones you looked up or made a card of stay). Undo appears for a while.",
                sp.getBoolean("rd_pageknown", false), (b, on) -> sp.edit().putBoolean("rd_pageknown", on).apply());
        Menu.segRow(g2, "Words first: a new chapter's commonest new words before you read it", new String[]{"Offer", "Always", "Off"}, java.util.Arrays.asList(Study.MODES).indexOf(warmMode()), i -> sp.edit().putString("rd_warm", Study.MODES[i]).apply());
        Ui.pickRow(g2, "Words first for this chapter", "", v -> { Ui.dismiss(opts[0]); warm(true); });
        Ui.pickRow(g2, "Words you don't know yet", "with meanings", v -> { Ui.dismiss(opts[0]); wordList(); });
        if (Stress.knows(lang())) Ui.switchRow(g2, "Stress marks", "Where the stress falls (" + ("bg".equals(lang()) ? "чета\u0301" : "чита\u0301ть, and ё for е") + "), drawn over the letters. Cards keep the plain word.", Stress.on(lang()), (b, on) -> {
            Stress.set(lang(), on);
            if (on) stressMarks(true);
            refresh();
        });
        if (!"en".equals(lang())) Ui.pickRow(g2, "English beside the text", EN_NAMES[java.util.Arrays.asList(EN_KEYS).indexOf(enMode())], v -> { Ui.dismiss(opts[0]); englishMenu(); });
        Ui.pickRow(g2, "Mark this chapter's words as known…", "", v -> chapterKnown());
        Ui.pickRow(g2, "✨ What is this chapter about?", "The AI on the PC tells you, and lists the words to know. No spoilers.", v -> {
            Ui.dismiss(opts[0]);
            Ai.summary(this, lang(), android.text.TextUtils.join("\n", book.chapters.get(chapter).paras), false);
        });
        l.addView(g2);
        if (!book.manga) voiceRows(l);
        l.addView(Ui.section(this, "Screen"));
        LinearLayout g3 = Ui.group(this);
        WordSheet.popRows(g3);
        Ui.switchRow(g3, "Keep the screen on", "While a book is open.", sp.getBoolean("rd_awake", false), (b, on) -> {
            sp.edit().putBoolean("rd_awake", on).apply();
            if (on) getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        });
        Ui.pickRow(g3, "Guide to this page", "Step by step", v -> { Ui.dismiss(opts[0]); Guide.ask(this, getWindow().getDecorView(), "act:Reader"); });
        l.addView(g3);
        opts[0] = Ui.sheet(this, "Reader options", Ui.scroll(this, l), true);
    }

    private void font(int d) {
        size = Math.max(13, Math.min(34, size + d * 2));
        sp.edit().putFloat(app.lk("fs"), size).apply();
        draw(true);
    }

    // ---------------------------------------------------------------- the word list (the PC's side panel)
    private void wordList() {
        WordList.show(this, lang(), book, chapter, col, (c, p, w) -> {
            if (c != chapter || p < base || p >= base + count) { chapter = c; firstPara = p; draw(false); }
            else list.setSelection(p - base);
        }, () -> warm(true), this::soft);
    }

    /** Counts this chapter's unknown words (off the screen's thread), for the line under the text and the word list. */
    private void countUnknown() {
        int ch = chapter;
        List<String> paras = book.chapters.get(ch).paras;
        app.bg(() -> {
            Map<String, Integer> c = new LinkedHashMap<>();
            for (String para : paras) {
                for (int[] w : Subs.words(para)) {
                    String word = para.substring(w[0], w[1]);
                    if (word.length() < 2 || !col.state(word).equals("u")) continue;
                    c.merge(word.toLowerCase(Locale.ROOT), 1, Integer::sum);
                }
            }
            List<Map.Entry<String, Integer>> es = new ArrayList<>(c.entrySet());
            es.sort((a, b) -> b.getValue() - a.getValue());
            app.post(() -> {
                if (ch != chapter) return;
                unknown.clear();
                for (Map.Entry<String, Integer> e : es) unknown.put(e.getKey(), e.getValue());
                unkText.setText((unknown.isEmpty() ? "nothing new" : unknown.size() + " new") + (Kit.bigText(this) ? "" : " in this chapter"));
            });
        });
    }

    // ---------------------------------------------------------------- listening (the phone's voice reads from where you are)
    private void listen() {
        if (speaking) { stopListening(); return; }
        audio.listen(this::phoneVoice);
    }

    /** The audiobook's word lights up, and the page goes along with it unless you scrolled away. */
    private final Audiobook.Page voicePage = new Audiobook.Page() {
        @Override public void light(int c, int p, int from, int to) {
            sayFrom = from; sayTo = to;
            if (c != chapter || p < base || p >= base + count) {
                if (!follow) { if (speakAt >= 0) { speakAt = -1; refresh(); } return; }
                chapter = c; firstPara = p; speakAt = p;
                draw(false);
                return;
            }
            boolean other = speakAt != p;
            speakAt = p;
            if (other) refresh(); else redrawPara(p);
            if (follow) list.post(() -> see(p, from));
        }
        @Override public void quiet() { speakAt = -1; sayFrom = sayTo = -1; follow = true; listenOn(false); refresh(); }
        @Override public int[] here() { return new int[]{chapter, base + list.getFirstVisiblePosition()}; }
        @Override public void phoneVoice() { Reader.this.phoneVoice(); }
        @Override public void toVoice() { followed(true); audio.again(); }
        @Override public void bookChanged() {
            sp.edit().putInt("rp_" + book.id, base + list.getFirstVisiblePosition()).apply();
            getIntent().putExtra("listen", true);
            recreate();
        }
    };

    private void followed(boolean on) { follow = on; audio.away(!on); }

    /** Where the line that is read stands: {top, bottom} on the screen, or null when its paragraph is not on it. */
    private int[] lineOf(int p, int from) {
        for (int c = 0; c < list.getChildCount(); c++) {
            View v = list.getChildAt(c);
            if (!(v instanceof TextView) || !Integer.valueOf(p).equals(v.getTag())) continue;
            android.text.Layout lay = ((TextView) v).getLayout();
            if (lay == null) return null;
            int ln = lay.getLineForOffset(Math.max(0, Math.min(from, lay.getText().length()))), y = v.getTop() + ((TextView) v).getTotalPaddingTop();
            return new int[]{y + lay.getLineTop(ln), y + lay.getLineBottom(ln)};
        }
        return null;
    }

    private int seeTop() { return barsShown && !book.manga ? topBox.getHeight() : 0; }

    private int seeBottom() { return list.getHeight() - (barsShown ? bottomBox.getHeight() : 0); }

    private boolean voiceSeen() {
        int[] y = speakAt < 0 ? null : lineOf(speakAt, sayFrom);
        return y != null && y[1] > seeTop() && y[0] < seeBottom();
    }

    /** Scrolls so that the line being read is on the screen, with room to read on below it. */
    private void see(int p, int from) {
        if (byHand || android.os.SystemClock.uptimeMillis() - sawAt < 700) return;
        int[] y = lineOf(p, from);
        int top = seeTop(), bottom = seeBottom();
        if (y != null && y[0] >= top && y[1] <= bottom - Ui.dp(this, 36)) return;
        sawAt = android.os.SystemClock.uptimeMillis();
        if (y == null) list.smoothScrollToPositionFromTop(p - base, Ui.dp(this, 24));
        else list.smoothScrollBy(y[0] - top - (bottom - top) / 5, 450);
    }

    private void phoneVoice() {
        if (speaking) { stopListening(); return; }
        audio.close();
        if (tts == null) {
            Ui.toast(this, "Starting the voice…");
            tts = new TextToSpeech(this, st -> {
                if (st != TextToSpeech.SUCCESS) { app.post(() -> Ui.alert(this, "Listen", "The phone has no text-to-speech voice. Install one in the phone's settings (Accessibility → Text-to-speech).")); tts = null; return; }
                voiceReady();
                app.post(() -> speak(base + list.getFirstVisiblePosition()));
            });
            return;
        }
        speak(base + list.getFirstVisiblePosition());
    }

    /** The language of the voice, and the word being said marked while it reads. */
    private void voiceReady() {
        int r = Speak.dress(tts, lang());
        if (r == TextToSpeech.LANG_MISSING_DATA || r == TextToSpeech.LANG_NOT_SUPPORTED)
            app.post(() -> Ui.toast(this, "No " + lang().toUpperCase(Locale.ROOT) + " voice on this phone: install one in the text-to-speech settings"));
        tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
            @Override public void onStart(String id) { }
            @Override public void onRangeStart(String id, int start, int end, int frame) {          // read-along: the word said now is marked
                app.post(() -> { if (speaking && said.equals(id)) { sayFrom = part + start; sayTo = part + end; redrawPara(speakAt); } });
            }
            @Override public void onDone(String id) { app.post(() -> { if (speaking && said.equals(id)) spoken(); }); }
            @Override public void onError(String id) { app.post(Reader.this::stopListening); }
        });
    }

    private void speak(int para) {
        List<String> ps = book.chapters.get(chapter).paras;
        if (para >= ps.size()) {
            if (chapter + 1 < book.chapters.size()) { chapter++; firstPara = 0; draw(false); speaking = true; listenOn(true); speak(0); }
            else stopListening();
            return;
        }
        if (para < base || para >= base + count) { firstPara = para; draw(false); }   // on to the next page
        speaking = true;
        listenOn(true);
        speakAt = para;
        sayFrom = sayTo = -1;
        int rel = para - base;
        if (rel < list.getFirstVisiblePosition() || rel > list.getLastVisiblePosition() - 1) list.smoothScrollToPositionFromTop(rel, Ui.dp(this, 24));
        part = 0;
        say();
        if (list.getAdapter() instanceof BaseAdapter) ((BaseAdapter) list.getAdapter()).notifyDataSetChanged();
    }

    private int part;                                        // the letter of the paragraph at which what is said now begins
    private int partEnd, sayings;
    private String said = "";

    /** Says the paragraph from PART on: all of it, or one sentence when a pause comes after each. */
    private void say() {
        String t = book.chapters.get(chapter).paras.get(speakAt);
        partEnd = t.length();
        if (Speak.gap() > 0) for (int[] s : com.batchmine.pocket.core.ReadHelp.sentences(t, lang())) if (s[1] > part) { partEnd = s[1]; break; }
        said = "p" + ++sayings;
        tts.setSpeechRate(Speak.rate());
        tts.speak(t.substring(part, partEnd), TextToSpeech.QUEUE_FLUSH, null, said);
    }

    /** It has been said: after the pause the next sentence, or the next paragraph. */
    private void spoken() {
        String now = said;
        Runnable on = () -> {
            if (!speaking || !said.equals(now)) return;
            if (book.chapters.get(chapter).paras.get(speakAt).substring(partEnd).trim().isEmpty()) { speak(speakAt + 1); return; }
            part = partEnd;
            say();
        };
        if (Speak.gap() > 0) { sayFrom = sayTo = -1; redrawPara(speakAt); app.later(on, Speak.gap()); } else on.run();
    }

    /** Something of the voice was changed while it reads: the sentence is said again with it. */
    private void sayAnew() {
        if (!speaking || tts == null || speakAt < 0) return;
        Speak.dress(tts, lang());
        int at = Math.max(part, sayFrom);
        for (int[] s : com.batchmine.pocket.core.ReadHelp.sentences(book.chapters.get(chapter).paras.get(speakAt), lang())) if (s[0] <= at) part = s[0];
        say();
    }

    /** The rows for the phone's voice. */
    private void voiceRows(LinearLayout l) {
        l.addView(Ui.section(this, "Reading aloud (the phone's voice)"));
        LinearLayout sp1 = Ui.col(this);
        Runnable[] draw = {null};
        draw[0] = () -> {
            sp1.removeAllViews();
            String[] n = new String[Speak.RATES.length];
            int cur = -1;
            for (int i = 0; i < n.length; i++) { n[i] = Player.speedLabel(Speak.RATES[i]); if (Math.abs(Speak.RATES[i] - Speak.rate()) < 0.01f) cur = i; }
            sp1.addView(Kit.chips(this, n, cur, i -> { Speak.rate(Speak.RATES[i]); draw[0].run(); sayAnew(); }));
        };
        draw[0].run();
        sp1.setPadding(0, 0, 0, Ui.dp(this, 8));
        l.addView(sp1);
        LinearLayout g = Ui.group(this);
        Ui.pickRow(g, "Voice", Speak.voice(lang()).isEmpty() ? "the phone's choice" : "chosen", v -> voicePick(v));
        int gi = 0;
        for (int i = 0; i < Speak.GAPS.length; i++) if (Speak.GAPS[i] == Speak.gap()) gi = i;
        Menu.segRow(g, "Pause after each sentence", Speak.GAP_NAMES, gi, i -> { Speak.gap(Speak.GAPS[i]); sayAnew(); });
        l.addView(g);
    }

    /** The voices the phone has for this language; each one says a line of the page when it is chosen. */
    private void voicePick(View row) {
        withVoice(() -> {
            List<android.speech.tts.Voice> vs = Speak.voices(tts, lang());
            if (vs.isEmpty()) { Ui.alert(this, "Voice", "The phone has no other " + com.batchmine.pocket.core.Lang.name(lang()) + " voice. More can be installed in the phone's text-to-speech settings."); return; }
            String[] n = new String[vs.size() + 1];
            n[0] = "The phone's choice";
            int cur = 0;
            for (int i = 0; i < vs.size(); i++) {
                android.speech.tts.Voice v = vs.get(i);
                String land = v.getLocale().getDisplayCountry(Locale.ENGLISH);
                n[i + 1] = "Voice " + (i + 1) + (land.isEmpty() ? "" : " · " + land) + (v.isNetworkConnectionRequired() ? " · needs the internet" : "");
                if (v.getName().equals(Speak.voice(lang()))) cur = i + 1;
            }
            Ui.choose(this, "Voice", n, cur, i -> {
                Speak.voice(lang(), i == 0 ? "" : vs.get(i - 1).getName());
                Ui.setValue(row, i == 0 ? "the phone's choice" : "chosen");
                if (speaking) { sayAnew(); return; }
                Speak.dress(tts, lang());
                List<String> ps = book.chapters.get(chapter).paras;
                String t = ps.isEmpty() ? "" : ps.get(Math.min(ps.size() - 1, base + list.getFirstVisiblePosition()));
                for (int[] s : com.batchmine.pocket.core.ReadHelp.sentences(t, lang())) { t = t.substring(s[0], s[1]); break; }
                tts.setSpeechRate(Speak.rate());
                tts.speak(t, TextToSpeech.QUEUE_FLUSH, null, "line");
            });
        });
    }

    /** Runs THEN once the phone's voice is there. */
    private void withVoice(Runnable then) {
        if (tts != null) { then.run(); return; }
        tts = new TextToSpeech(this, st -> app.post(() -> {
            if (tts == null) return;
            if (st != TextToSpeech.SUCCESS) { Ui.toast(this, "The phone has no text-to-speech voice"); tts = null; return; }
            voiceReady();
            then.run();
        }));
    }

    private void stopListening() {
        boolean was = speaking;
        if (audio != null && audio.open()) { speakAt = -1; followed(false); return; }      // you turned the page: the audiobook goes on
        speaking = false;
        speakAt = -1;
        if (tts != null) tts.stop();
        listenOn(false);
        if (was && list.getAdapter() instanceof BaseAdapter) ((BaseAdapter) list.getAdapter()).notifyDataSetChanged();
    }

    private void listenOn(boolean on) {
        if (listenIcon == null) return;
        on |= audio != null && audio.open();
        listenIcon.setColorFilter(on ? Ui.ON_ACC : Ui.TEXT);
        listenIcon.setBackground(on ? Ui.round(Ui.ACCENT, Ui.dp(this, 99)) : Ui.press(0x00000000, 0, Ui.dp(this, 99)));
    }

    // ---------------------------------------------------------------- the text
    private void save() {
        int pos = list == null ? 0 : base + list.getFirstVisiblePosition();
        int before = 0, all = Math.max(1, book.paraCount());
        for (int i = 0; i < chapter && i < book.chapters.size(); i++) before += book.chapters.get(i).paras.size();
        sp.edit().putInt("rc_" + book.id, chapter).putInt("rp_" + book.id, pos)
                .putFloat("rf_" + book.id, (before + pos) / (float) all).putLong("rt_" + book.id, System.currentTimeMillis()).apply();
    }

    @Override public boolean dispatchTouchEvent(android.view.MotionEvent e) {
        Stopwatch.active();
        if (e.getActionMasked() == android.view.MotionEvent.ACTION_DOWN) tappedAt(e.getRawY());
        if (turner == null || !turner.touch(e)) return super.dispatchTouchEvent(e);
        android.view.MotionEvent c = android.view.MotionEvent.obtain(e);         // the word under the finger is not opened
        c.setAction(android.view.MotionEvent.ACTION_CANCEL);
        super.dispatchTouchEvent(c);
        c.recycle();
        return true;
    }

    @Override protected void onResume() { super.onResume(); Stopwatch.start("read", book == null ? "" : "b:" + book.id, book == null ? "" : lang(), null); if (pcSign != null) pcSign.start(); if (audio != null) audio.onResume(); }

    @Override public void onWindowFocusChanged(boolean on) {
        super.onWindowFocusChanged(on);
        if (on && list != null && list.getTranslationX() != 0) beside(0);
        if (on && wordOpen) { wordOpen = false; if (audio.open() && !audio.playing()) audio.toggle(); }      // the word card is closed: it reads on
    }

    @Override protected void onPause() { super.onPause(); if (pcSign != null) pcSign.stop(); if (audio != null) audio.onPause(); Stopwatch.stop(); if (book != null && list != null) save(); }

    @Override protected void onDestroy() { if (audio != null) audio.onDestroy(); if (tts != null) { tts.stop(); tts.shutdown(); tts = null; } super.onDestroy(); }

    private void draw(boolean keep) {
        Book.Chapter ch = book.chapters.get(chapter);
        if (enChapter != chapter) { enChapter = chapter; enOpen.clear(); enAsked.clear(); enFailed = false; litPara = litBit = -1; warmBar.setVisibility(View.GONE); }
        List<int[]> pg = pages();
        int at = keep ? base + list.getFirstVisiblePosition() : firstPara;
        boolean lastTop = at < 0;
        at = Math.max(0, Math.min(at < 0 ? Integer.MAX_VALUE / 2 : at, Math.max(0, ch.paras.size() - 1)));
        int pgi = pageOf(pg, at);
        base = pg.get(pgi)[0];
        count = pg.get(pgi)[1] - base;
        if (lastTop) at = base;
        showMangaPage(ch);
        chapLine.setText((com.batchmine.pocket.core.Toc.isNumbered(ch.title) ? "" : "Chapter " + (chapter + 1) + " of " + book.chapters.size() + " · ") + ch.title + "  ▾");      // "Chapter 18 of 77 · Erstes Kapitel" would be two counts
        chapLine.setContentDescription("Contents. Chapter " + (chapter + 1) + ": " + ch.title);
        boolean canBack = chapter > 0 || pgi > 0, canNext = chapter < book.chapters.size() - 1 || pgi + 1 < pg.size();
        backBtn.setEnabled(canBack);
        backBtn.setAlpha(canBack ? 1f : 0.4f);
        nextBtn.setEnabled(canNext);
        nextBtn.setAlpha(canNext ? 1f : 0.4f);
        unkText.setText("counting…");
        col.forget();
        final android.graphics.Typeface face = typeface();
        final java.util.Map<Integer, CharSequence> cache = new java.util.concurrent.ConcurrentHashMap<>();
        final java.util.Set<Integer> asked = java.util.Collections.newSetFromMap(new java.util.concurrent.ConcurrentHashMap<>());
        BaseAdapter ad = new BaseAdapter() {

            /** Colours paragraphs FROM..TO off the screen's thread (the dictionary is read from disk), then updates the lines on screen. */
            private void colour(int from, int to) {
                for (int k = from; k <= to && k < base + count; k++) if (k >= 0) asked.add(k);
                final BaseAdapter me = this;
                app.bg(() -> {
                    for (int k = Math.max(0, from); k <= to && k < base + count; k++) {
                        if (list.getAdapter() != me) return;                 // another chapter was opened meanwhile
                        if (cache.containsKey(k)) continue;
                        CharSequence cs = col.spans(ch.paras.get(k), (word, start, end, text) -> tapped(word, start, text));
                        cache.put(k, cs);
                        final int kk = k;
                        app.post(() -> {
                            if (list.getAdapter() != me) return;
                            for (int c = 0; c < list.getChildCount(); c++) {
                                View child = list.getChildAt(c);
                                if (child instanceof TextView && Integer.valueOf(kk).equals(child.getTag())) ((TextView) child).setText(deco(kk, cache.get(kk)));
                            }
                        });
                    }
                });
            }

            @Override public int getCount() { return count; }
            @Override public Object getItem(int i) { return ch.paras.get(base + i); }
            @Override public long getItemId(int i) { return i; }
            @Override public View getView(int i, View v, ViewGroup parent) {
                Stress.Text t = v instanceof Stress.Text ? (Stress.Text) v : new Stress.Text(Reader.this);
                t.setTextSize(size);
                t.setTypeface(face);
                look.dress(t, lang(), wide());
                look.words(t);
                t.setHighlightColor(0x553584E4);
                final int k = base + i;
                t.setBackgroundColor(k == speakAt ? Ui.mix(look.back, Ui.ACCENT, 0.12f) : 0x00000000);
                t.setTag(k);
                if ("always".equals(enMode()) && !enFailed) askEnglish(k, false);
                t.marks(Stress.on(lang()) ? stress.of(ch.paras.get(k)) : new ArrayList<>());
                CharSequence s = cache.get(k);
                if (s != null) t.setText(deco(k, s));
                else {
                    t.setText(deco(k, ch.paras.get(k)));                              // at once, plain; the colours follow a moment later
                    if (!asked.contains(k)) colour(k, k + 12);                // and the next paragraphs are got ready as you read on
                }
                return Guide.spot(t, "paragraph");
            }
        };
        list.setAdapter(ad);
        stressMarks(false);
        textOf = k -> { CharSequence c = cache.get(k); return c != null ? c : ch.paras.get(k); };
        list.setOnItemLongClickListener((par, v, i, id) -> { highlightAsk(base + i); return true; });
        // after a card or "known": the page keeps its colours; the paragraphs are coloured again off screen and only then swapped in, so
        // only the words that changed change
        recolour = () -> app.bg(() -> {
            if (list.getAdapter() != ad) return;
            col.forget();
            java.util.Map<Integer, CharSequence> fresh = new java.util.HashMap<>();
            for (Integer k : new ArrayList<>(cache.keySet())) {
                if (list.getAdapter() != ad) return;
                fresh.put(k, col.spans(ch.paras.get(k), (word, start, end, text) -> tapped(word, start, text)));
            }
            app.post(() -> {
                if (list.getAdapter() != ad) return;
                cache.putAll(fresh);
                for (int c = 0; c < list.getChildCount(); c++) {
                    View child = list.getChildAt(c);
                    Object tag = child.getTag();
                    if (child instanceof TextView && tag instanceof Integer && fresh.containsKey(tag)) ((TextView) child).setText(deco((Integer) tag, fresh.get(tag)));
                }
                countUnknown();
            });
        });
        drawnAt = Math.max(0, Math.min(at - base, count - 1));
        list.setSelectionFromTop(drawnAt, list.getPaddingTop() - list.getListPaddingTop());      // (the list knows its new padding only once it is measured)
        list.post(this::progress);
        countUnknown();
        save();
    }

    /** A manga from the PC: the picture of the page (chapter) being read, from a copy kept on the phone, else asked of the PC (the next page too). */
    private void showMangaPage(Book.Chapter ch) {
        if (mangaImg == null || ch.page <= 0) return;
        mangaShown = ch.page;
        mangaPicture(ch.page, true);
        mangaPicture(ch.page + 1, false);
    }

    private void mangaPicture(int page, boolean show) {
        File f = new File(app.dir("manga"), book.id + "_" + page + ".jpg");
        Runnable put = () -> {
            if (!show || mangaShown != page || mangaImg == null) return;
            android.graphics.Bitmap bm = android.graphics.BitmapFactory.decodeFile(f.getPath());
            if (bm != null) mangaImg.setImageBitmap(bm);
        };
        if (f.length() > 500) { put.run(); return; }
        if (show) mangaImg.setImageDrawable(null);
        PcLink pc = app.pc();
        if (pc == null || !book.id.startsWith("pc")) { if (show) Ui.toast(this, "Link the PC to see the picture of this page"); return; }
        app.bg(() -> {
            try { pc.download("/api/pocket/mangapage?key=" + book.id.substring(2) + "&n=" + page + "&w=900", f, null); }
            catch (IOException | RuntimeException e) { f.delete(); return; }
            if (f.length() > 500) app.post(() -> { if (!isFinishing()) put.run(); });
        });
    }

    /** After a card or a word marked known: the colours stay; a moment later only the words that changed change. */
    private void soft() {
        if (recolour == null || list == null) { draw(true); return; }
        list.removeCallbacks(recolour);
        list.postDelayed(recolour, 700);
    }

    // ---------------------------------------------------------------- English beside the text (22 Dec 2026)
    private static final String[] EN_KEYS = {"tap", "always", "off"}, EN_NAMES = {"When I tap EN", "Always", "Off"};
    private int enChapter = -1;

    private String enMode() { String m = sp.getString("rd_english", "tap"); return "en".equals(lang()) ? "off" : java.util.Arrays.asList(EN_KEYS).contains(m) ? m : "tap"; }

    /** The English of paragraph K when it is on the phone, piece by piece. */
    private List<English.Bit> englishOf(int k) { Book.Chapter ch = book.chapters.get(chapter); return english == null || k < 0 || k >= ch.paras.size() ? null : english.bits(chapter, ch.raw == null ? ch.title : ch.raw, ch.paras, k); }

    private boolean englishShown(int k, List<English.Bit> have) { return enOpen.contains(k) || "always".equals(enMode()) && have != null; }

    private static CharSequence span(String t, float size, int colour, Runnable tap) {
        android.text.SpannableString s = new android.text.SpannableString(t);
        s.setSpan(new android.text.style.RelativeSizeSpan(size), 0, t.length(), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        s.setSpan(new android.text.style.ClickableSpan() {
            @Override public void onClick(View v) { tap.run(); }
            @Override public void updateDrawState(android.text.TextPaint p) { p.setColor(colour); p.setUnderlineText(false); }
        }, 0, t.length(), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return s;
    }

    /** What stands after paragraph K: a small EN to tap, or its English on lines of its own. A tap on one of its sentences lights the sentence it
     *  translates; slanted = the match is only likely. Null: nothing. */
    private CharSequence englishTail(int k) {
        String m = enMode();
        List<English.Bit> have = "off".equals(m) && !enOpen.contains(k) ? null : englishOf(k);
        if (!englishShown(k, have)) return !"tap".equals(m) || have == null && app.pc() == null ? null : span("\u00A0 EN\u00A0", 0.62f, Ui.mix(look.back, Ui.ACCENT, 0.75f), () -> englishTap(k));
        if (have == null) return span("\n…", 0.84f, look.dim(), () -> englishTap(k));
        android.text.SpannableStringBuilder s = new android.text.SpannableStringBuilder("\n");
        for (int i = 0; i < have.size(); i++) {
            English.Bit b = have.get(i);
            int bit = i, from = s.length();
            boolean lit = k == litPara && i == litBit;
            s.append(span(b.en.replace('\u2028', '\n'), 0.84f, lit ? look.ink : look.dim(), () -> light(k, bit)));
            if (!b.sure) s.setSpan(new android.text.style.StyleSpan(android.graphics.Typeface.ITALIC), from, s.length(), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            if (lit) s.setSpan(new android.text.style.BackgroundColorSpan(litColour()), from, s.length(), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            if (i + 1 < have.size()) s.append(' ');
        }
        if (!"always".equals(m)) s.append(span("\u00A0 hide\u00A0", 0.62f, Ui.mix(look.back, Ui.ACCENT, 0.75f), () -> englishTap(k)));
        return s;
    }

    private int litColour() { return Ui.mix(look.back, Ui.ACCENT, 0.3f); }

    /** Lights a sentence and its English together (again: takes the light off). */
    private void light(int k, int bit) {
        int was = litPara;
        boolean off = litPara == k && litBit == bit;
        litPara = off ? -1 : k;
        litBit = off ? -1 : bit;
        if (was >= 0 && was != k) redrawPara(was);
        redrawPara(k);
    }

    private void englishTap(int k) {
        if (enOpen.remove(k)) { if (litPara == k) litPara = litBit = -1; redrawPara(k); return; }
        enOpen.add(k);
        redrawPara(k);
        askEnglish(k, true);
    }

    /** Asks the PC for paragraph K when it is not here yet. TOLD: you tapped, so a failure is said (and what a published translation has no match
     *  for is translated too). */
    private void askEnglish(int k, boolean told) {
        if (enAsked.contains(k) || !told && english.published() || englishOf(k) != null && !again(k)) return;
        int c = chapter;
        String para = book.chapters.get(c).paras.get(k);
        if (para.trim().isEmpty()) return;
        enAsked.add(k);
        english.ask(java.util.Collections.singletonList(para), err -> {
            if (isFinishing() || c != chapter) return;
            enAsked.remove(k);
            if (!err.isEmpty()) {
                enOpen.remove(k);
                if (told || !enFailed) Ui.toast(this, "No English: " + err);
                enFailed = true;                              // "Always" does not go on asking a PC that is off
            } else enFailed = false;
            redrawPara(k);
        });
    }

    /** Only the phone's rough English is here, and the PC answers: it is asked for a better one. */
    private boolean again(int k) { return PcBar.reach == PcBar.HERE && app.pc() != null && english.rough(book.chapters.get(chapter).paras.get(k)); }

    /** Where the stress falls in this chapter. TOLD: you just turned it on. */
    private void stressMarks(boolean told) {
        if (!Stress.on(lang())) return;
        if (stress == null) stress = new Stress(book.id, lang());
        stress.open(chapter, book.chapters.get(chapter).paras, () -> { if (!isFinishing()) refresh(); }, why -> {
            if (isFinishing()) return;
            if (told) { Stress.set(lang(), false); Ui.alert(this, "Stress marks", why); refresh(); }
        });
    }

    private void refresh() { if (list != null && list.getAdapter() instanceof BaseAdapter) ((BaseAdapter) list.getAdapter()).notifyDataSetChanged(); }

    private void englishMenu() {
        Menu m = new Menu(this, "English beside the text");
        Menu.radios(m.group(), EN_NAMES, new String[]{"A small EN stands after each paragraph", "Under every paragraph, as you read", "Hold a paragraph to see its English"}, java.util.Arrays.asList(EN_KEYS).indexOf(enMode()), i -> {
            sp.edit().putString("rd_english", EN_KEYS[i]).apply();
            enOpen.clear();
            litPara = litBit = -1;
            enFailed = false;
            refresh();
        });
        Book.Chapter ch = book.chapters.get(chapter);
        boolean matched = english.match.has(), book2 = english.hasPublished();
        m.head("Which English");
        if (matched || book2) Menu.segRow(m.group(), matched ? "Published: " + english.match.title + " (" + english.match.percent + " % matched)" : "Published: " + english.pubName,
                new String[]{"Published", "By the computer"}, english.machine() ? 1 : 0, i -> { english.machine(i == 1); litPara = litBit = -1; enFailed = false; refresh(); });
        english.match.rows(this, book, m.group(), () -> Ui.dismiss(m.d[0]), () -> { if (!isFinishing()) refresh(); });
        m.head("This chapter");
        if (book2) m.item(R.drawable.ic_nav_book, "Read the published translation", english.pubName, null, () -> publishedSheet(ch));
        int left = 0;
        for (int k = 0; k < ch.paras.size(); k++) if ((englishOf(k) == null || again(k)) && !ch.paras.get(k).trim().isEmpty()) left++;
        if (left > 0) m.item(R.drawable.ic_mn_down, english.published() ? "Translate what the published one lacks" : "Get the English of the whole chapter", "To read it later with the PC off", left + " to get", this::wholeChapter);
        else m.item(R.drawable.ic_mn_check, "The whole chapter's English is on the phone", null, null, () -> { });
        if (Rough.can(lang())) m.item(R.drawable.ic_q_text, "Translation without internet", Rough.here(lang()) ? "When the PC does not answer. " + Rough.WHO : "Google's small translator on the phone, for when the PC does not answer", Rough.says(lang()), () -> Rough.ask(this, lang(), () -> { enFailed = false; refresh(); }));
        m.show();
    }

    private void publishedSheet(Book.Chapter ch) {
        LinearLayout l = Ui.col(this);
        l.setPadding(Ui.dp(this, 20), 0, Ui.dp(this, 20), Ui.dp(this, 24));
        for (String p : english.published(chapter, ch.title)) {
            TextView t = Ui.text(this, p.replace('\u2028', '\n'), Math.max(14, size - 2), Ui.TEXT);
            t.setLineSpacing(0, 1.3f);
            t.setTextIsSelectable(true);
            Ui.add(l, t, 12);
        }
        Ui.sheet(this, ch.title.isEmpty() ? "English" : "English · " + ch.title, Ui.scroll(this, l), true);
    }

    /** Every paragraph of this chapter, some at a time; it stops where it fails. */
    private void wholeChapter() {
        List<String> todo = new ArrayList<>();
        Book.Chapter ch = book.chapters.get(chapter);
        for (int k = 0; k < ch.paras.size(); k++) if ((englishOf(k) == null || again(k)) && !ch.paras.get(k).trim().isEmpty()) todo.add(ch.paras.get(k));
        Ui.toast(this, "Getting the English of " + todo.size() + " paragraphs. You can read on.");
        nextWhole(todo, 0);
    }

    private void nextWhole(List<String> todo, int i) {
        if (isFinishing()) return;
        if (i > 0) refresh();
        if (i >= todo.size()) { Ui.toast(this, "The chapter's English is on the phone"); return; }
        int to = Math.min(todo.size(), i + 8);
        english.ask(todo.subList(i, to), err -> {
            if (!err.isEmpty()) { refresh(); Ui.toast(this, "Stopped after " + i + " of " + todo.size() + ": " + err); return; }
            nextWhole(todo, to);
        });
    }

    // ---------------------------------------------------------------- words first (22 Dec 2026): the chapter's commonest new words before it is read
    private String warmMode() { String m = sp.getString("rd_warm", "ask"); return java.util.Arrays.asList(Study.MODES).contains(m) ? m : "ask"; }

    /** At the start of a chapter: opens the words (Always) or offers them in a line at the bottom (Offer), once for each chapter. */
    private void wordsFirst() {
        String m = warmMode(), done = "rw_" + book.id;
        int c = chapter;
        java.util.Set<String> had = new HashSet<>(sp.getStringSet(done, new HashSet<>()));
        if ("off".equals(m) || had.contains("" + c)) return;
        app.bg(() -> {
            int n = Study.newWords(lang(), col, Study.sentences(book.chapters.get(c).paras), 8).size();
            app.post(() -> {
                if (isFinishing() || c != chapter || n < 3) return;
                had.add("" + c);
                sp.edit().putStringSet(done, had).apply();
                if ("auto".equals(m)) { warm(false); return; }
                warmBar.removeAllViews();
                warmBar.setGravity(Gravity.CENTER_VERTICAL);
                warmBar.setPadding(Ui.dp(this, 16), Ui.dp(this, 8), Ui.dp(this, 8), Ui.dp(this, 2));
                warmBar.addView(Ui.weight(Ui.text(this, n + (Kit.bigText(this) ? " new words" : " new words come up most in this chapter"), 13.5f, Ui.TEXT), 1));
                warmBar.addView(Ui.small(this, "Words first", v -> { warmBar.setVisibility(View.GONE); warm(false); }));
                View x = iconBtn(R.drawable.ic_pl_close, "Not now", v -> warmBar.setVisibility(View.GONE));
                x.setPadding(Ui.dp(this, 13), Ui.dp(this, 13), Ui.dp(this, 13), Ui.dp(this, 13));
                warmBar.addView(x);
                warmBar.setVisibility(View.VISIBLE);
            });
        });
    }

    private void warm(boolean tell) {
        Book.Chapter ch = book.chapters.get(chapter);
        Study.chapter(this, lang(), col, ch.paras, ch.title, this::sayLine, tell, this::soft);
    }

    /** One sentence with the phone's voice. */
    private void sayLine(String s) {
        if (audio.playing()) audio.pause();
        if (speaking) stopListening();
        withVoice(() -> { tts.setSpeechRate(Speak.rate()); tts.speak(s, TextToSpeech.QUEUE_FLUSH, null, "line"); });
    }

    // ---------------------------------------------------------------- highlights + read-along (8 Dec 2026)
    private java.util.function.IntFunction<CharSequence> textOf;

    /** The paragraph's text with its highlights (a soft yellow) and, while it is read aloud, the word being said (the accent). */
    private CharSequence deco(int k, CharSequence cs) {
        if (cs == null) return "";
        List<String> hs = highlightsIn(chapter, k);
        boolean say = (speaking || audio != null && audio.open()) && k == speakAt && sayFrom >= 0 && sayTo <= cs.length() && sayFrom < sayTo;
        CharSequence en = englishTail(k), heart = heartTail(k), note = noteTail(k);
        com.batchmine.pocket.core.BookFind.Hit hit = finder == null ? null : finder.hit();
        boolean found = hit != null && hit.chapter == chapter && hit.para == k && hit.to <= cs.length();
        if (hs.isEmpty() && !say && !found && en == null && heart == null) return cs;
        android.text.SpannableStringBuilder sp2 = new android.text.SpannableStringBuilder(cs);
        if (heart != null) sp2.append(heart);
        if (en != null) sp2.append(en);
        if (note != null) sp2.append(note);
        String plain = cs.toString();
        if (k == litPara) {                                      // the sentence whose English was tapped
            List<English.Bit> bits = englishOf(k);
            if (bits != null && litBit < bits.size() && bits.get(litBit).to <= cs.length())
                sp2.setSpan(new android.text.style.BackgroundColorSpan(litColour()), bits.get(litBit).from, bits.get(litBit).to, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        for (String h : hs) {
            int at = plain.indexOf(h);
            if (at >= 0) sp2.setSpan(new android.text.style.BackgroundColorSpan(look.light ? 0x66F5C211 : 0x55C9A227), at, at + h.length(), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        if (found) sp2.setSpan(new android.text.style.BackgroundColorSpan(Ui.mix(look.back, Ui.ACCENT, 0.45f)), hit.from, hit.to, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        if (say) {
            sp2.setSpan(new android.text.style.BackgroundColorSpan(Ui.mix(look.back, Ui.ACCENT, 0.45f)), sayFrom, sayTo, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            sp2.setSpan(new android.text.style.StyleSpan(android.graphics.Typeface.BOLD), sayFrom, sayTo, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        return sp2;
    }

    private void redrawPara(int k) {
        if (list == null || textOf == null) return;
        for (int c = 0; c < list.getChildCount(); c++) {
            View child = list.getChildAt(c);
            if (child instanceof TextView && Integer.valueOf(k).equals(child.getTag())) ((TextView) child).setText(deco(k, textOf.apply(k)));
        }
    }

    private String hlRaw;                                          // the highlights as they are kept, and by paragraph: read once, not for every paragraph drawn
    private final Map<Long, List<String>> hlBy = new java.util.HashMap<>();
    private final Map<Long, Map<String, String>> hlNote = new java.util.HashMap<>();           // and the notes on them: highlight -> note

    private org.json.JSONArray highlights() {
        try { return new org.json.JSONArray(sp.getString("hl_" + book.id, "[]")); } catch (org.json.JSONException e) { return new org.json.JSONArray(); }
    }

    private List<String> highlightsIn(int c, int p) {
        String raw = sp.getString("hl_" + book.id, "[]");
        if (!raw.equals(hlRaw)) {
            hlRaw = raw;
            hlBy.clear();
            hlNote.clear();
            org.json.JSONArray a = highlights();
            for (int i = 0; i < a.length(); i++) {
                org.json.JSONObject o = a.optJSONObject(i);
                if (o == null) continue;
                long at = ((long) o.optInt("c") << 32) | o.optInt("p");
                hlBy.computeIfAbsent(at, k -> new ArrayList<>()).add(o.optString("text"));
                if (!o.optString("note").isEmpty()) hlNote.computeIfAbsent(at, k -> new LinkedHashMap<>()).put(o.optString("text"), o.optString("note"));
            }
        }
        List<String> l = hlBy.get(((long) c << 32) | p);
        return l == null ? java.util.Collections.emptyList() : l;
    }

    private Map<String, String> notesIn(int c, int p) {
        highlightsIn(c, p);
        Map<String, String> m = hlNote.get(((long) c << 32) | p);
        return m == null ? java.util.Collections.emptyMap() : m;
    }

    /** Your notes on the highlights of paragraph K, on lines of their own (a tap changes one). Null: none. */
    private CharSequence noteTail(int k) {
        Map<String, String> ns = notesIn(chapter, k);
        if (ns.isEmpty()) return null;
        android.text.SpannableStringBuilder s = new android.text.SpannableStringBuilder();
        for (Map.Entry<String, String> n : ns.entrySet()) {
            int from = s.length() + 1;
            s.append(span("\n✎ " + n.getValue() + "\u00A0", 0.84f, Ui.mix(look.ink, look.light ? 0xFF8A6A00 : 0xFFE0B83C, 0.7f), () -> noteAsk(k, n.getKey())));
            s.setSpan(new android.text.style.StyleSpan(android.graphics.Typeface.ITALIC), from, s.length(), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        return s;
    }

    private void noteAsk(int k, String h) {
        int c = chapter;
        String now = notesIn(c, k).get(h);
        Note.ask(this, lang(), h, now == null ? "" : now, n -> {
            synchronized (PcNotes.LOCAL) {
            org.json.JSONArray a = highlights();
            for (int i = 0; i < a.length(); i++) {
                org.json.JSONObject o = a.optJSONObject(i);
                if (o == null || o.optInt("c") != c || o.optInt("p") != k || !o.optString("text").equals(h)) continue;
                try { if (n.isEmpty()) o.remove("note"); else o.put("note", n); } catch (org.json.JSONException ignored) { }
            }
            sp.edit().putString("hl_" + book.id, a.toString()).apply();
            }
            if (c == chapter) redrawPara(k);
            toPc();
        });
    }

    /** After a stanza: a small "by heart" to tap (with a tick once you know it). Null: this is prose. */
    private CharSequence heartTail(int k) {
        List<String> ps = book.chapters.get(chapter).paras;
        if (k >= ps.size() || !ByHeart.verse(ps.get(k))) return null;
        String t = "\n" + (ByHeart.knows(book.id, chapter, k) ? "✓ " : "") + "by heart ›\u00A0";
        android.text.SpannableString s = new android.text.SpannableString(t);
        s.setSpan(new android.text.style.RelativeSizeSpan(0.62f), 1, t.length(), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        s.setSpan(new android.text.style.ClickableSpan() {
            @Override public void onClick(View v) { byHeart(k); }
            @Override public void updateDrawState(android.text.TextPaint p) { p.setColor(Ui.mix(look.back, Ui.ACCENT, 0.75f)); p.setUnderlineText(false); }
        }, 1, t.length(), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return s;
    }

    private void byHeart(int k) { ByHeart.show(this, book, chapter, k, this::sayLine, this::refresh); }

    /** Long press on a paragraph: highlight one of its sentences (or all of it), or take a highlight off. A book the PC
     *  has too gets it in its quotes there (Read → Highlights on the PC). */
    private void highlightAsk(int k) {
        String text = book.chapters.get(chapter).paras.get(k);
        List<String> have = highlightsIn(chapter, k);
        List<String> items = new ArrayList<>(), vals = new ArrayList<>();
        for (String h : have) { items.add((notesIn(chapter, k).containsKey(h) ? "Change the note: " : "Add a note: ") + cut(h)); vals.add("n" + h); }
        for (String h : have) { items.add("✕ Take off: " + cut(h)); vals.add("-" + h); }
        String[] sents = text.split("(?<=[.!?…])\\s+");
        if (sents.length > 1) for (String x : sents) if (!x.trim().isEmpty() && !have.contains(x.trim())) { items.add("Highlight: " + cut(x.trim())); vals.add("+" + x.trim()); }
        if (!have.contains(text.trim())) { items.add("Highlight the whole paragraph"); vals.add("+" + text.trim()); }
        if (!"en".equals(lang())) { items.add(0, enOpen.contains(k) ? "Hide the English" : "Show the English"); vals.add(0, "english"); }
        items.add("Learn it by heart"); vals.add("heart");
        if (versions.has()) { items.add("Other versions of this passage"); vals.add("versions"); }
        if (!book.manga) { items.add("Correct the text"); vals.add("fix"); }
        if (audio.knows()) { items.add(0, "Listen from here"); vals.add(0, "voice"); }
        items.add("Copy the paragraph"); vals.add("copy");
        Ui.choose(this, "This paragraph", items.toArray(new String[0]), -1, w -> {
            String v = vals.get(w);
            if (v.equals("english")) { englishTap(k); return; }
            if (v.equals("heart")) { byHeart(k); return; }
            if (v.equals("versions")) { versions.open(chapter, k); return; }
            if (v.equals("fix")) { correct(k, ""); return; }
            if (v.equals("voice")) { audio.from(k, chapter, 0); return; }
            if (v.startsWith("n")) { noteAsk(k, v.substring(1)); return; }
            if (v.equals("copy")) {
                ((android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(android.content.ClipData.newPlainText("Glossa", text));
                Ui.toast(this, "Copied");
                return;
            }
            String h = v.substring(1);
            synchronized (PcNotes.LOCAL) {
            org.json.JSONArray a = highlights(), out = new org.json.JSONArray();
            for (int i = 0; i < a.length(); i++) {
                org.json.JSONObject o = a.optJSONObject(i);
                if (o == null) continue;
                if (!(v.startsWith("-") && o.optInt("c") == chapter && o.optInt("p") == k && o.optString("text").equals(h))) out.put(o);
                else if (!o.optString("q").isEmpty()) PcNotes.drop("hl", book.id, o.optString("q"));
            }
            if (v.startsWith("+")) {
                try { out.put(new org.json.JSONObject().put("c", chapter).put("p", k).put("text", h).put("t", System.currentTimeMillis()).put("title", book.title)); }
                catch (org.json.JSONException ignored) { }
            }
            sp.edit().putString("hl_" + book.id, out.toString()).apply();
            }
            toPc();
            redrawPara(k);
            if (v.startsWith("+")) Snack.show(this, "Highlighted", "Add a note", () -> noteAsk(k, h), null, null);
        });
    }

    /** A misread word put right: the page is drawn again where it is. */
    private void correct(int k, String word) {
        TextFix.ask(this, book, chapter, k, word, () -> { if (isFinishing()) return; firstPara = base + (list == null ? 0 : list.getFirstVisiblePosition()); draw(true); });
    }

    private static String cut(String s) { return s.length() > 90 ? s.substring(0, 88) + "…" : s; }

    /** The highlights and their notes go into the book's quotes on the PC, at once or with the next sync. */
    private void toPc() {
        PcNotes.wait(book.id);
        PcNotes.sync(book, () -> { if (!isFinishing()) refresh(); });
    }

    /** This book's highlights: tap one to go to it. */
    void highlightsSheet() {
        org.json.JSONArray a = highlights();
        if (a.length() == 0) { Ui.alert(this, "Highlights", "None yet. Press and hold a paragraph to highlight a sentence of it."); return; }
        String[] items = new String[a.length()];
        for (int i = 0; i < a.length(); i++) { org.json.JSONObject o = a.optJSONObject(i); items[i] = "Ch. " + (o.optInt("c") + 1) + " · " + cut(o.optString("text")) + (o.optString("note").isEmpty() ? "" : "\n✎ " + o.optString("note")); }
        Ui.choose(this, "Highlights", items, -1, w -> {
            org.json.JSONObject o = a.optJSONObject(w);
            if (o.optInt("c") < book.chapters.size()) { chapter = o.optInt("c"); firstPara = o.optInt("p"); draw(false); }
        });
    }

    private void tapped(String word, int at, String text) {
        Cards.Request r = new Cards.Request();
        r.lang = lang();
        r.kind = "text";
        r.sentence = Colourer.sentenceAt(text.replace('\n', '\u2028'), at).replace("\u2028", ByHeart.verse(text) ? " / " : " ");
        r.at = at - Colourer.sentenceFrom(text, at);
        voiceOf(r, text, at);
        String[] sents = text.split("(?<=[.!?…])\\s+");
        int si = -1, pos = 0;
        int[] from = new int[sents.length];
        for (int k = 0; k < sents.length; k++) {
            int idx = text.indexOf(sents[k], pos);
            from[k] = idx < 0 ? pos : idx;
            if (idx < 0) continue;
            pos = idx + sents[k].length();
            if (at < pos && si < 0) si = k;
        }
        List<English.Bit> en = "en".equals(lang()) ? null : englishOf(book.chapters.get(chapter).paras.indexOf(text));      // what is known of its English goes along
        if (si >= 0) r.translation = English.part(en, from[si], from[si] + sents[si].length());
        r.showEnglish = !"off".equals(enMode());
        for (int k = 1; k <= 3 && si >= 0; k++) {
            if (si - k >= 0) r.before.add(line(sents[si - k], from[si - k], en));
            if (si + k < sents.length) r.after.add(line(sents[si + k], from[si + k], en));
        }
        r.title = book.title;
        int inPara = book.chapters.get(chapter).paras.indexOf(text);
        if (inPara >= 0 && !book.manga) r.fix = () -> correct(inPara, word);
        if (audio.playing()) { audio.pause(); wordOpen = true; }                      // the audiobook waits while you look at the word
        WordSheet.show(this, lang(), word, r, this::soft);
    }

    // ---------------------------------------------------------------- the small word card lies over the end of the page: the line you tapped moves up above it
    private float tapY = -1;                                                      // where the last tapped word stands when the page is not moved

    @Override public void tappedAt(float y) { tapY = y - list.getTranslationY(); }

    @Override public void covered(int top) {
        float up = top < 0 || tapY < 0 ? 0 : Math.max(0, tapY + Ui.dp(this, 32) - top);
        if (book.manga) up = 0;                                                    // (the text would slide over the picture)
        list.animate().translationY(-up).setDuration(180).start();
    }

    private static Cards.Ctx line(String s, int from, List<English.Bit> en) {
        Cards.Ctx c = new Cards.Ctx(s, 0, 0);
        c.en = English.part(en, from, from + s.length());
        return c;
    }

    /** The narrator's own voice for the card's sentence, when the audiobook is on the phone. */
    private void voiceOf(Cards.Request r, String text, int at) {
        int p = book.chapters.get(chapter).paras.indexOf(text);
        String s = Colourer.sentenceAt(text.replace('\n', '\u2028'), at);
        int from = p < 0 || !audio.open() ? -1 : text.replace('\n', '\u2028').lastIndexOf(s, at);
        double[] c = from < 0 ? null : audio.clip(chapter, p, from, from + s.length());
        if (c == null) return;
        r.kind = "video"; r.video = audio.soundUri().toString(); r.start = c[0]; r.end = c[1];
    }

    /** Marks the unknown words of this chapter as known (after you have read it), with the list to untick first. */
    private void chapterKnown() {
        if (unknown.isEmpty()) { Ui.alert(this, "Known words", "No unknown words in this chapter."); return; }
        Set<String> unk = new LinkedHashSet<>(unknown.keySet());
        Ui.dialog(this).setTitle(unk.size() + " unknown words in this chapter")
                .setMessage("Mark all of them as known? (Looked-up words stay as they are; you can undo each one in its word card.)")
                .setPositiveButton("Mark as known", (d, i) -> { app.store(lang()).markKnown(new HashSet<>(unk)); soft(); })
                .setNegativeButton("Cancel", null).show();
    }
}
