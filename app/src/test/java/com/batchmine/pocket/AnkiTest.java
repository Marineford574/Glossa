package com.batchmine.pocket;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.WebView;
import android.widget.TextView;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.shadows.ShadowDialog;

import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** The Anki cards of today inside Glossa (24 Dec 2026), with a stand-in for AnkiDroid that answers as its content provider does. */
@RunWith(RobolectricTestRunner.class)
public class AnkiTest {
    /** Two decks; the cards of the German one are taken off the front when they are answered. */
    public static final class FakeAnki extends ContentProvider {
        static final List<String> told = new ArrayList<>();
        static final List<long[]> cards = new ArrayList<>();                     // {note, ord}
        static boolean refuse;
        static final Map<Long, String[]> fields = new HashMap<>();
        static final Map<String, List<Long>> find = new HashMap<>();                 // what Anki's search answers
        static final List<String> asked = new ArrayList<>();
        static final String NAMES = "Satz\u001fÜbersetzung\u001fAudio\u001fQuelle";
        static String names = NAMES;

        @Override public boolean onCreate() { return true; }

        @Override public synchronized Cursor query(Uri u, String[] cols, String sel, String[] args, String sort) {
            if (refuse) throw new SecurityException("no");
            String p = String.valueOf(u.getPath());
            MatrixCursor c = new MatrixCursor(cols);
            if (p.equals("/decks")) { deck(c, cols, 1, "Deutsch", cards.size()); deck(c, cols, 2, "Deutsch::Film", 0); deck(c, cols, 3, "Italiano", 4); }
            else if (p.equals("/models")) c.addRow(new Object[]{5L, "Deutsch", names});
            else if (p.startsWith("/decks/")) deck(c, cols, 1, "Deutsch", cards.size());
            else if (p.equals("/schedule")) {
                assertEquals("limit=?, deckID=?", sel);
                for (int i = 0; i < Math.min(Integer.parseInt(args[0]), cards.size()); i++) c.addRow(new Object[]{cards.get(i)[0], cards.get(i)[1], "[\"<\u206810\u2069m\",\"1d\",\"3d\",\"8d\"]", "[\"wort.mp3\"]"});
            } else if (p.equals("/notes")) {
                assertEquals("_id", cols[0]);
                asked.add(sel);
                List<Long> ids = find.getOrDefault(sel, new ArrayList<>());
                if (ids.isEmpty()) return null;                                       // as AnkiDroid does
                for (long i : ids) c.addRow(new Object[]{i});
            } else if (p.matches("/notes/\\d+")) { long id = Long.parseLong(u.getLastPathSegment()); c.addRow(new Object[]{5L, String.join("\u001f", fields.getOrDefault(id, new String[]{"Frage " + id, "Antwort " + id, "[sound:wort.mp3]", ""}))}); }
            else if (p.equals("/models/5") && cols[0].equals("field_names")) c.addRow(new Object[]{names});
            else if (p.equals("/models/5")) { assertEquals("css", cols[0]); c.addRow(new Object[]{".card{color:red}@font-face{src:url(_Schrift.ttf)}"}); }      // (AnkiDroid leaves it out of the sides)
            else if (p.matches("/notes/\\d+/cards/\\d+")) {
                String[] f = fields.get(Long.parseLong(u.getPathSegments().get(1)));
                c.addRow(new Object[]{"[sound:wort.mp3]" + (f == null ? "Frage " + u.getPathSegments().get(1) : f[0]), f == null ? "Antwort " + u.getPathSegments().get(1) : f[1]});
            }
            return c;
        }

        private static void deck(MatrixCursor c, String[] cols, long id, String name, int reviews) {
            Object[] r = new Object[cols.length];
            for (int i = 0; i < r.length; i++) r[i] = cols[i].equals("deck_id") ? (Object) id : cols[i].equals("deck_name") ? name : "[0," + reviews + ",0]";
            c.addRow(r);
        }

        @Override public synchronized int update(Uri u, ContentValues v, String s, String[] a) {
            if (u.getPath().matches("/notes/\\d+")) { fields.put(Long.parseLong(u.getLastPathSegment()), v.getAsString("flds").split("\u001f", -1)); told.add("changed"); return 1; }
            told.add(u.getPath() + " " + v.get("note_id") + " ease=" + v.get("answer_ease") + " buried=" + v.get("buried"));
            cards.removeIf(k -> k[0] == v.getAsLong("note_id"));
            return 1;
        }

        @Override public String getType(Uri u) { return null; }
        @Override public Uri insert(Uri u, ContentValues v) { return null; }
        @Override public int delete(Uri u, String s, String[] a) { return 0; }
    }

    private App app;
    private FakePc pc;
    private AnkiReview r;

    @Before public void start() throws Exception {
        app = App.get();
        FakeAnki.told.clear();
        FakeAnki.refuse = false;
        FakeAnki.cards.clear();
        FakeAnki.names = FakeAnki.NAMES;
        FakeAnki.fields.clear(); FakeAnki.find.clear(); FakeAnki.asked.clear();
        for (int i = 11; i <= 13; i++) FakeAnki.cards.add(new long[]{i, 0});
        android.content.pm.ProviderInfo pi = new android.content.pm.ProviderInfo();
        pi.authority = AnkiDroid.AUTH;
        Robolectric.buildContentProvider(FakeAnki.class).create(pi);
        PackageInfo p = new PackageInfo();
        p.packageName = AnkiDroid.PKG;
        Shadows.shadowOf(RuntimeEnvironment.getApplication().getPackageManager()).installPackage(p);
        Shadows.shadowOf(app).grantPermissions(AnkiDroid.PERM);
        pc = new FakePc((path, body) -> path.matches("/api/anki/media.name=(wort.mp3|_Schrift.ttf)") ? new byte[500] : null);
        app.prefs().edit().clear().putString("lang", "de").putBoolean("auto_update", false).putBoolean("auto_sync", false).putString("pc_link", pc.link()).commit();
        for (String d : new String[]{"ankimedia", "scenes"}) for (java.io.File f : app.dir(d).listFiles()) Files.delete(f.toPath());
        PcBar.reach = PcBar.HERE;
    }

    @After public void end() throws Exception { if (r != null) r.finish(); pc.close(); SceneCut.cutter = SceneCut::cut; }

    private void show() throws Exception { r = Robolectric.buildActivity(AnkiReview.class, new Intent()).setup().visible().get(); settle(); }
    private static void settle() throws Exception { for (int i = 0; i < 12; i++) { Shadows.shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(25); } Shadows.shadowOf(Looper.getMainLooper()).idle(); }

    private static View find(View v, String has) {
        if (v.getVisibility() != View.VISIBLE) return null;
        if (v instanceof TextView && ((TextView) v).getText().toString().contains(has)) return v;
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) { View t = find(((ViewGroup) v).getChildAt(i), has); if (t != null) return t; }
        return null;
    }

    private void tap(View in, String s) throws Exception {
        View v = find(in, s);
        assertNotNull("on the screen: " + s, v);
        while (!v.hasOnClickListeners()) v = (View) v.getParent();
        v.performClick();
        settle();
    }

    private View root() { return r.getWindow().getDecorView(); }

    private static WebView web(View v) {
        if (v instanceof WebView) return (WebView) v;
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) { WebView w = web(((ViewGroup) v).getChildAt(i)); if (w != null) return w; }
        return null;
    }

    private String page() { return Shadows.shadowOf(web(root())).getLastLoadDataWithBaseURL().data; }

    @Test public void theCardsAreAnsweredInAnkiDroid() throws Exception {
        show();                                                                      // the deck named after the language, without asking
        assertNotNull(find(root(), "Deutsch"));
        assertTrue(page(), page().contains("Frage 11") && !page().contains("Antwort"));
        assertNull(find(root(), "Good"));
        tap(root(), "Show the answer");
        assertTrue(page().contains("Antwort 11"));
        assertNotNull("when it comes back", find(root(), "<10m"));
        tap(root(), "Good");
        assertEquals("/schedule 11 ease=3 buried=null", FakeAnki.told.get(0));
        assertTrue(page().contains("Frage 12"));
        tap(root(), "Show the answer");
        tap(root(), "Again");
        assertEquals("/schedule 12 ease=1 buried=null", FakeAnki.told.get(1));
        tap(root(), "Show the answer");
        tap(root(), "Easy");
        assertNotNull(find(root(), "Done for today"));
        assertNotNull(find(root(), "3 cards, 1 of them again."));
        assertNotNull(find(root(), "Sync AnkiDroid"));
    }

    @Test public void theCardHasItsOwnDesign() throws Exception {
        show();
        assertTrue(page(), page().contains(".card{color:red}"));
        assertTrue("its font is there ahead", AnkiMedia.has("_Schrift.ttf"));
        tap(root(), "Show the answer");
        assertTrue(page().contains(".card{color:red}"));
    }

    @Test public void onlyFailAndPass() throws Exception {
        app.prefs().edit().putBoolean(AnkiReview.TWO, true).commit();
        show();
        tap(root(), "Show the answer");
        for (String s : new String[]{"Again", "Hard", "Good", "Easy"}) assertNull(s, find(root(), s));
        assertNotNull("the time after Again", find(root(), "<10m"));
        assertNotNull("the time after Good", find(root(), "3d"));
        assertNull(find(root(), "8d"));
        tap(root(), "Pass");
        assertEquals("/schedule 11 ease=3 buried=null", FakeAnki.told.get(0));
        tap(root(), "Show the answer");
        tap(root(), "Fail");
        assertEquals("/schedule 12 ease=1 buried=null", FakeAnki.told.get(1));
    }

    @Test public void theSoundComesFromThePcOnce() throws Exception {
        show();
        assertTrue(AnkiMedia.has("wort.mp3"));
        tap(root(), "Show the answer");
        tap(root(), "Good");
        assertEquals(pc.asked.toString(), 1, pc.asked.stream().filter(s -> s.startsWith("/api/anki/media?name=wort.mp3")).count());
    }

    @Test public void anotherDeckCanBeChosen() throws Exception {
        app.prefs().edit().putLong("anki_deck_de", 99).commit();                     // the one used last is gone: it asks
        show();
        View d = ShadowDialog.getLatestDialog().getWindow().getDecorView();
        assertNotNull(find(d, "Italiano"));
        assertNull("a deck with nothing to do is left out", find(d, "Film"));
        tap(d, "Deutsch");
        assertTrue(page().contains("Frage 11"));
        assertEquals(1, app.prefs().getLong("anki_deck_de", 0));
    }

    @Test public void withoutThePermissionItSaysSo() throws Exception {
        FakeAnki.refuse = true;
        show();
        assertNotNull(find(root(), "permission is missing"));
        FakeAnki.refuse = false;
        tap(root(), "Try again");
        assertTrue(page().contains("Frage 11"));
        assertNull(find(root(), "permission is missing"));
    }

    // ---------------------------------------------------------------- 25 Dec 2026: tap, swipe, scenes, corrections, hard cards, short sessions
    private void link(String url) throws Exception {
        android.webkit.WebResourceRequest q = new android.webkit.WebResourceRequest() {
            @Override public Uri getUrl() { return Uri.parse(url); }
            @Override public boolean isForMainFrame() { return true; }
            @Override public boolean isRedirect() { return false; }
            @Override public boolean hasGesture() { return true; }
            @Override public String getMethod() { return "GET"; }
            @Override public Map<String, String> getRequestHeaders() { return new HashMap<>(); }
        };
        Shadows.shadowOf(web(root())).getWebViewClient().shouldOverrideUrlLoading(web(root()), q);
        settle();
    }

    private void swipe(float from, float to) throws Exception {
        View s = (View) web(root()).getParent();
        s.measure(View.MeasureSpec.makeMeasureSpec(1000, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(1500, View.MeasureSpec.EXACTLY));
        s.layout(0, 0, 1000, 1500);
        long t = android.os.SystemClock.uptimeMillis();
        s.dispatchTouchEvent(android.view.MotionEvent.obtain(t, t, android.view.MotionEvent.ACTION_DOWN, from, 700, 0));
        for (int i = 1; i <= 10; i++) s.dispatchTouchEvent(android.view.MotionEvent.obtain(t, t + i * 40, android.view.MotionEvent.ACTION_MOVE, from + (to - from) * i / 10, 700, 0));
        s.dispatchTouchEvent(android.view.MotionEvent.obtain(t, t + 900, android.view.MotionEvent.ACTION_UP, to, 700, 0));
        settle();
    }

    @Test public void aTapShowsTheAnswerAndASwipeGivesIt() throws Exception {
        show();
        swipe(200, 900);
        assertTrue("the front is not answered", FakeAnki.told.isEmpty());
        link("glossa://show");
        assertTrue(page().contains("Antwort 11"));
        swipe(400, 460);
        swipe(5, 900);                                                               // Android's own Back starts at the edge
        assertTrue("too short, or from the edge", FakeAnki.told.isEmpty());
        swipe(200, 900);
        assertEquals("/schedule 11 ease=3 buried=null", FakeAnki.told.get(0));
        assertTrue(page().contains("Frage 12"));
        assertEquals(0f, web(root()).getTranslationX(), 0);
        link("glossa://show");
        swipe(900, 200);
        assertEquals("/schedule 12 ease=1 buried=null", FakeAnki.told.get(1));
        app.prefs().edit().putBoolean(AnkiReview.SWIPE, false).commit();
        link("glossa://show");
        assertTrue("off: only the button", !page().contains("Antwort 13"));
        tap(root(), "Show the answer");
        swipe(900, 200);
        assertEquals(2, FakeAnki.told.size());
    }

    @Test public void aTappedWordOpensItsCard() throws Exception {
        show();
        link("glossa://show");
        link("glossa://word/?t=" + Uri.encode("Ich gehe. Der Hund schläft hier!") + "&o=15");
        View d = ShadowDialog.getLatestDialog().getWindow().getDecorView();
        assertNotNull(find(d, "Hund"));
        assertNull("only its own sentence", find(d, "Ich gehe"));
    }

    @Test public void aCardIsCorrected() throws Exception {
        FakeAnki.fields.put(11L, new String[]{"Der <b>Hunt</b> schläft.<br>Er träumt.", "The dog", "[sound:wort.mp3]", ""});
        show();
        tap(root(), "Show the answer");
        r.findViewById(android.R.id.content);
        AnkiDroid.Note n = AnkiDroid.note(r, 11);
        CardParts.fix(r, n, () -> { });
        settle();
        View d = ShadowDialog.getLatestDialog().getWindow().getDecorView();
        TextView s = (TextView) find(d, "Hunt");
        assertEquals("Der <b>Hunt</b> schläft.\nEr träumt.", s.getText().toString());
        assertNull("a field with only a sound is not offered", find(d, "[sound:"));
        s.setText("Der <b>Hund</b> schläft.\nEr träumt.");
        tap(d, "Save");
        for (int i = 0; i < 40 && !FakeAnki.told.contains("changed"); i++) settle();
        assertEquals("Der <b>Hund</b> schläft.<br>Er träumt.", FakeAnki.fields.get(11L)[0]);
        assertEquals("[sound:wort.mp3]", FakeAnki.fields.get(11L)[2]);
        try { AnkiDroid.save(r, n, n.fields); org.junit.Assert.fail(); } catch (java.io.IOException e) { assertTrue(e.getMessage(), e.getMessage().contains("changed in AnkiDroid meanwhile")); }
    }

    @Test public void theRoundStops() throws Exception {
        app.prefs().edit().putInt(AnkiReview.STOP, 2).commit();
        show();
        for (String s : new String[]{"Good", "Again"}) { tap(root(), "Show the answer"); tap(root(), s); }
        assertNotNull(find(root(), "Enough for now"));
        assertNotNull(find(root(), "2 cards in 1 minute, 1 of them again. 1 is left for today."));
        tap(root(), "Go on");
        assertTrue(page().contains("Frage 13"));
        tap(root(), "Show the answer");
        tap(root(), "Good");
        assertNotNull(find(root(), "Done for today"));
        assertNotNull(find(root(), "3 cards, 1 of them again."));
    }

    @Test public void theCardsForgottenMost() throws Exception {
        String q = "\"deck:Deutsch\" prop:lapses>=";
        FakeAnki.find.put(q + "8 -is:suspended", Arrays.asList(21L));
        FakeAnki.find.put(q + "2 -is:suspended", Arrays.asList(21L, 22L, 23L));
        FakeAnki.fields.put(23L, new String[]{"Der Zug {{c1::fährt::verb}} ab.", "", "", ""});
        show();
        HardCards.open(r, "Deutsch");
        settle();
        View d = ShadowDialog.getLatestDialog().getWindow().getDecorView();
        assertNotNull(find(d, "3 cards you failed most often"));
        assertNotNull(find(d, "8+"));
        assertNotNull(find(d, "Der Zug fährt ab."));
    }

    @Test public void aWordMissedThreeTimesGetsAMemoryHint() throws Exception {
        pc.close();
        String[] text = {"**Hund** sounds like hound.\\ndog"};
        pc = new FakePc((path, body) -> path.equals("/api/leech/mnemonic") ? FakePc.text("{\"text\":\"" + text[0] + "\",\"who\":\"Claude\"}") : path.startsWith("/api/anki/media") ? new byte[500] : null);
        app.prefs().edit().putString("pc_link", pc.link()).commit();
        FakeAnki.names = "Word\u001fSentence\u001fMeaning\u001fAudio";
        FakeAnki.fields.put(11L, new String[]{"Hund", "Der Hund schläft.", "dog", ""});
        FakeAnki.fields.put(12L, new String[]{"Katze", "Die Katze schläft.", "cat", ""});
        FakeAnki.fields.put(13L, new String[]{"Maus", "Die Maus schläft.", "mouse", ""});
        FakeAnki.find.put("nid:11 prop:lapses>=3", Arrays.asList(11L));               // Anki counted them
        app.prefs().edit().putInt("miss_de_katze", 2).commit();                        // or Glossa did
        show();
        assertNull("not before the answer", find(root(), "Memory hint"));
        tap(root(), "Show the answer");
        tap(root(), "Memory hint");
        View d = ShadowDialog.getLatestDialog().getWindow().getDecorView();
        SwipeTest.until(() -> find(d, "Hund sounds like hound.") != null);
        assertNotNull(find(d, "Written by Claude"));
        assertNotNull("under the answer from now on", find(root(), "💡 Hund sounds like hound."));
        assertNull(find(root(), "Memory hint"));
        text[0] = "A hunting dog";
        tap(d, "Another one");
        SwipeTest.until(() -> find(d, "A hunting dog") != null);
        ShadowDialog.getLatestDialog().dismiss();
        tap(root(), "Good");
        tap(root(), "Show the answer");
        assertNull("missed twice", find(root(), "Memory hint"));
        tap(root(), "Again");
        assertEquals(3, app.prefs().getInt("miss_de_katze", 0));
        tap(root(), "Show the answer");
        tap(root(), "Good");
        assertEquals("A hunting dog", Hints.of("de", "Hund"));
        Hints.keep("de", "hund", "");
        assertEquals("", Hints.of("de", "Hund"));
    }

    private void scenes(java.util.function.Supplier<String> of) throws Exception {
        pc.close();
        pc = new FakePc((path, body) -> path.startsWith("/api/scenes/of") ? of.get().getBytes(java.nio.charset.StandardCharsets.UTF_8) : path.startsWith("/api/scenes/file?note=11") || path.startsWith("/api/anki/media") ? new byte[4000] : null);
        app.prefs().edit().putString("pc_link", pc.link()).commit();
    }

    @Test public void theScenesComeFromThePcAndGoWhenLearned() throws Exception {
        scenes(() -> "{\"scenes\":{\"11\":{\"text\":\"Der Hund schläft.\",\"tr\":\"\",\"name\":\"Film 1\",\"at\":70.5,\"start\":0.8,\"end\":2.5,\"t\":5,\"size\":4000}},\"waiting\":2,\"set\":{\"on\":true,\"height\":720,\"learned\":90,\"changed\":99}}");
        show();
        for (int i = 0; i < 40 && !Scenes.has(11); i++) settle();
        Clips.Clip c = Scenes.clip(11);
        assertEquals("Der Hund schläft.", c.text);
        assertEquals("Film 1 · 1:10", c.where());
        assertEquals("the newer choice, made on the PC", 720, Scenes.height());
        tap(root(), "Show the answer");
        assertNotNull(find(root(), "▶ Scene"));
        assertEquals(0, Scenes.forget(r));
        FakeAnki.find.put("nid:11 prop:ivl>=90", Arrays.asList(11L));
        assertEquals(1, Scenes.forget(r));
        assertTrue(!Scenes.has(11));
    }

    @Test public void aSceneIsCutFromAVideoHere() throws Exception {
        java.io.File v = new java.io.File(app.videoDir(), "Mein Film 01.mkv"), s = new java.io.File(app.videoDir(), "Mein Film 01.de.srt");
        Files.write(v.toPath(), new byte[10]);
        Files.write(s.toPath(), "1\n00:01:05,000 --> 00:01:07,000\nWo bist du?\n\n2\n00:01:08,000 --> 00:01:10,000\nHier bin ich.\n".getBytes("UTF-8"));
        try {
            FakeAnki.fields.put(11L, new String[]{"<b>Wo</b> bist du?", "", "", "<img src=\"mein_film_01_01m05s000ms.webp\">"});
            FakeAnki.fields.put(12L, new String[]{"Hier bin ich.", "", "", "Mein Film 01 1:08"});
            List<String> cut = java.util.Collections.synchronizedList(new ArrayList<>());
            SceneCut.cutter = (c, from, a, b, h, lang, out) -> { cut.add(String.format(java.util.Locale.ROOT, "%.1f-%.1f %d %s", a, b, h, lang)); Files.write(out.toPath(), new byte[2000]); };
            r = Robolectric.buildActivity(AnkiReview.class, new Intent()).setup().visible().get();
            Scenes.ahead(r, Arrays.asList(11L, 12L, 13L));                             // (or the deck has asked for them already)
            assertEquals(Arrays.asList("64.2-67.8 480 de", "67.2-70.8 480 de"), cut);
            assertTrue(Scenes.has(11) && Scenes.has(12) && !Scenes.has(13));
            Files.delete(v.toPath());                                                // the video is deleted: the scene stays
            assertEquals("Wo bist du?", Scenes.find(r, 11, FakeAnki.fields.get(11L), "de").text);
            settle();
        } finally { Files.deleteIfExists(v.toPath()); Files.deleteIfExists(s.toPath()); }
    }
}
