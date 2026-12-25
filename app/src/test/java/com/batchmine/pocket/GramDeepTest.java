package com.batchmine.pocket;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Dialog;
import android.os.Looper;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.shadows.ShadowDialog;
import org.robolectric.shadows.ShadowLooper;

import java.io.File;
import java.util.concurrent.TimeUnit;

/** The long explanations of the grammar points and a point in your own videos and books (25 Dec 2026). */
@RunWith(RobolectricTestRunner.class)
public class GramDeepTest {
    private static final String GUIDE = "{\"guide\":{\"intro\":\"The short text.\",\"mistakes\":[\"*der Buch* → das Buch\"]},\"deep\":{\"why\":[\"The article does two jobs.\"],\"tips\":[\"Watch one word: den.\"],"
            + "\"compare\":[\"Croatian puts it on the noun.\"],\"groups\":[{\"title\":\"who does it\",\"ex\":[" + ex("Der Zug kommt.", 0, 3) + "," + ex("Der Mann isst.", 0, 3) + "," + ex("Der Hund bellt.", 0, 3) + ","
            + ex("Der Bus steht.", 0, 3) + "," + ex("Der Tee ist kalt.", 0, 3) + "]}]},\"pairs\":[{\"id\":\"ein\",\"name\":\"ein, eine\",\"how\":\"New: ein. Known: der.\",\"ex\":[" + ex("Da steht ein Mann.", 9, 12) + "]}]}";

    private App app;
    private Activity a;
    private FakePc pc;
    private boolean old;

    private static String ex(String t, int from, int to) { return "{\"text\":\"" + t + "\",\"m\":[[" + from + "," + to + "]],\"en\":\"In English: " + t.length() + "\"}"; }

    @Before public void start() throws Exception {
        app = App.get();
        pc = new FakePc((path, body) -> {
            if (path.startsWith("/api/grammar/guide")) return FakePc.text(GUIDE);
            if (path.startsWith("/api/grammar/point")) return FakePc.text("{}");
            if (old) return null;
            if (path.startsWith("/api/pocket/grammar/find") && path.contains("kind=video")) return FakePc.text("{\"results\":["
                    + "{\"id\":\"v1\",\"file\":\"Dark S01E01.mkv\",\"size\":5,\"name\":\"Dark 1x01\",\"text\":\"Wo ist der\\nSchlüssel?\",\"start\":20,\"end\":22,\"unknown\":0,\"m\":[[7,10]]},"
                    + "{\"id\":\"v2\",\"file\":\"Dark S01E02.mkv\",\"size\":5,\"name\":\"Dark 1x02\",\"text\":\"Der Mann ist weg, der Hund auch.\",\"start\":30,\"end\":32,\"unknown\":0,\"m\":[[0,3]]}],\"read\":9,\"done\":true,\"all\":9}");
            if (path.startsWith("/api/pocket/grammar/find")) return FakePc.text(path.contains("id=art") ? "{\"results\":[{\"name\":\"Momo\",\"where\":\"chapter 2\",\"text\":\"Der Alte schwieg.\",\"m\":[[0,3]]}]}"
                    : "{\"results\":[],\"none\":\"This point is about the whole system.\"}");
            return null;
        });
        app.prefs().edit().clear().putString("lang", "de").putString("pc_link", pc.link()).commit();
        forget();
        FakeFilm.use();
        a = Robolectric.buildActivity(Activity.class).setup().get();
    }

    /** What the PC said is kept in memory and in files: not from one test to the next. */
    private void forget() {
        PcMore.ytForgetForTest();
        File[] kept = app.dir("pclists").listFiles();
        if (kept != null) for (File f : kept) f.delete();
    }

    @After public void end() throws Exception {
        for (Dialog d : ShadowDialog.getShownDialogs()) if (d.isShowing()) d.dismiss();
        settle();
        FakeFilm.back();
        pc.close();
        forget();
    }

    private static void settle() throws Exception { for (int i = 0; i < 12; i++) { Shadows.shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(25); } Shadows.shadowOf(Looper.getMainLooper()).idle(); }

    private static TextView find(View v, String has) {
        if (v.getVisibility() != View.VISIBLE) return null;
        if (v instanceof TextView && ((TextView) v).getText().toString().contains(has)) return (TextView) v;
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) { TextView t = find(((ViewGroup) v).getChildAt(i), has); if (t != null) return t; }
        return null;
    }

    private static TextView see(String s) { return find(ShadowDialog.getLatestDialog().getWindow().getDecorView(), s); }

    private static void tap(String s) throws Exception {
        View v = see(s);
        assertNotNull("on the screen: " + s, v);
        while (!v.hasOnClickListeners()) v = (View) v.getParent();
        v.performClick();
        settle();
    }

    private void open(String id) throws Exception {
        Grammar.Point p = new Grammar.Point();
        p.id = id; p.name = "The article"; p.level = "A1"; p.explain = "der, die, das";
        Grammar.detail(a, "de", p, null);
        settle();
    }

    private static String coloured(TextView t) {
        Spanned s = (Spanned) t.getText();
        StringBuilder out = new StringBuilder();
        for (ForegroundColorSpan x : s.getSpans(0, s.length(), ForegroundColorSpan.class)) out.append(s.subSequence(s.getSpanStart(x), s.getSpanEnd(x))).append('|');
        return out.toString();
    }

    @Test public void thePageOfAPointHasTheLongExplanation() throws Exception {
        open("art");
        assertNotNull(see("The article does two jobs."));
        assertNotNull(see("Watch one word: den."));
        assertNull("the long text takes the place of the short one", see("The short text."));
        assertNotNull(see("das Buch"));
        assertEquals("Der|", coloured(see("Der Zug kommt.")));
        assertNotNull(see("In English: 14"));
        assertNull(see("Der Tee ist kalt."));
        tap("2 more");
        assertNotNull(see("Der Tee ist kalt."));
        assertNotNull(see("Croatian puts it on the noun."));
        assertNotNull(see("This one or “ein, eine”?"));
        assertNotNull(see("New: ein. Known: der."));
        assertEquals("ein|", coloured(see("Da steht ein Mann.")));
    }

    @Test public void theLinesOfYourVideosPlayOneAfterTheOther() throws Exception {
        open("art");
        tap("In my videos");
        assertNotNull(see("1/2"));
        assertTrue(FakeFilm.last.opened.toString().contains("v1"));
        assertEquals("only the place that was found, also over a line break", "der|", coloured(see("Wo ist der Schlüssel?")));
        ((View) see("Card from this line")).performClick();
        settle();
        assertNotNull("the card is for the word of the grammar point", see("der"));
    }

    @Test public void listenFirstHidesTheTextUntilYouTap() throws Exception {
        open("art");
        tap("Listen first");
        assertNotNull(see("1/2"));
        assertNull(see("Wo ist der"));
        assertNotNull(see("Clip 2"));
        ShadowLooper.idleMainLooper(20, TimeUnit.SECONDS);
        assertNotNull("it waits for you", see("1/2"));
        tap("Tap here to see the text");
        assertNotNull(see("Wo ist der Schlüssel?"));
        assertNull("the next one stays hidden", see("Der Mann ist weg"));
        assertTrue("and you hear it again with the text", FakeFilm.last.isPlaying());
        ShadowLooper.idleMainLooper(5, TimeUnit.SECONDS);
        assertNotNull(see("2/2"));
    }

    @Test public void theSentencesOfYourBooks() throws Exception {
        open("art");
        tap("In my books");
        assertEquals("Der|", coloured(see("Der Alte schwieg.")));
        assertNotNull(see("Momo · chapter 2"));
    }

    @Test public void saysWhyThereIsNothing() throws Exception {
        open("cases");
        tap("In my books");
        assertNotNull(see("This point is about the whole system."));
        old = true;
        open("other");
        tap("In my videos");
        assertNotNull(see("too old"));
    }

    @Test public void withoutThePcTheSentencesOfTheBooksStay() throws Exception {
        open("art");
        tap("In my books");
        app.prefs().edit().remove("pc_link").commit();
        open("art");
        assertNotNull("the explanation stays too", see("The article does two jobs."));
        tap("In my books");
        assertNotNull(see("Der Alte schwieg."));
        tap2("In my videos");
        assertNotNull(see("The PC looks for the lines"));
    }

    private void tap2(String s) throws Exception { open("art"); tap(s); }
}
