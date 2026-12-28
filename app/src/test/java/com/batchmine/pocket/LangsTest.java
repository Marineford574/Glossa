package com.batchmine.pocket;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Dialog;
import android.content.Intent;
import android.graphics.Bitmap;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;

import com.batchmine.pocket.core.Json;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.shadows.ShadowDialog;
import org.robolectric.shadows.ShadowLooper;

import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/** Changing the language, and editing books and series: name, details, cover (25 Dec 2026). */
@RunWith(RobolectricTestRunner.class)
public class LangsTest {
    private App app;
    private CoverPick.Web web;

    @Before public void setUp() {
        app = App.get();
        app.prefs().edit().clear().putString("lang", "it").commit();
        web = CoverPick.web;
        for (String l : new String[]{"it", "de", "hr"}) app.store(l).markKnown(new HashSet<>(Arrays.asList("uno", "due")));
    }

    @After public void clean() {
        CoverPick.web = web;
        for (String l : new String[]{"it", "de", "hr"}) app.store(l).markUnknown(new HashSet<>(Arrays.asList("uno", "due")));
        OwnCover.clear("book:x1");
        Details.put("pbook:x1", new LinkedHashMap<>());
        app.setLang("it");
    }

    static void until(java.util.function.BooleanSupplier ok) throws Exception {
        for (int i = 0; i < 400 && !ok.getAsBoolean(); i++) { Thread.sleep(10); ShadowLooper.idleMainLooper(20, TimeUnit.MILLISECONDS); }
        assertTrue("it did not happen in time", ok.getAsBoolean());
    }

    static EditText field(View v, String said) {
        if (v instanceof EditText && said.contentEquals(String.valueOf(v.getContentDescription()))) return (EditText) v;
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) { EditText e = field(((ViewGroup) v).getChildAt(i), said); if (e != null) return e; }
        return null;
    }

    @Test public void swipingGoesThroughAllLanguagesAndBack() {
        List<String> mine = Langs.mine();
        assertTrue(mine.containsAll(Arrays.asList("it", "de", "hr")));
        java.util.Set<String> seen = new HashSet<>();
        for (int i = 0; i < mine.size(); i++) { seen.add(app.lang()); app.setLang(Langs.step(1)); }
        assertEquals("every one of them, not only the last two", new HashSet<>(mine), seen);
        assertEquals("and round to the first", "it", app.lang());
        app.setLang("de");
        assertEquals("the one before", "it", Langs.before());
        app.setLang(Langs.before());
        assertEquals("de", Langs.before());
    }

    @Test public void theSheetShowsYoursFirstAndTheRestFolded() {
        Activity a = Robolectric.buildActivity(MainActivity.class).setup().get();
        View b = SwipeTest.find(a.getWindow().getDecorView(), "Language: Italian");
        assertNotNull(b);
        b.performClick();
        View top = ShadowDialog.getLatestDialog().getWindow().getDecorView();
        assertNotNull(SwipeTest.find(top, "German"));
        assertNull("folded", SwipeTest.find(top, "Polish"));
        View de = SwipeTest.find(top, "German");
        while (!de.hasOnClickListeners()) de = (View) de.getParent();
        de.performClick();
        assertEquals("de", app.lang());
    }

    private EditInfo.Of book() {
        EditInfo.Of o = new EditInfo.Of(true, "pbook:x1", "it");
        o.title = o.first = "Il barone";
        o.cover = new CoverPick.Of(true, "book:x1", "Il barone", "Calvino", "it");
        o.pc.put("creator", "Calvino");
        o.pc.put("level", "B2");
        o.pc.put("tags", new java.util.ArrayList<>(Arrays.asList("classico")));
        return o;
    }

    @Test public void editingKeepsWhatThePcKnows() {
        Activity a = Robolectric.buildActivity(Activity.class).setup().get();
        String[] name = {""};
        int[] n = {0};
        EditInfo.Of o = book();
        o.rename = t -> name[0] = t;
        EditInfo.show(a, o, () -> n[0]++);
        Dialog d = ShadowDialog.getLatestDialog();
        View top = d.getWindow().getDecorView();
        field(top, "Title").setText("Il barone rampante");
        SwipeTest.find(top, "4 stars").performClick();
        SwipeTest.find(top, "Save").performClick();
        ShadowLooper.idleMainLooper();
        Map<String, Object> m = Details.get("pbook:x1");
        assertEquals("Il barone rampante", name[0]);
        assertEquals("Calvino", m.get("creator"));
        assertEquals("B2", m.get("level"));
        assertEquals(4, (int) Json.num(m.get("rating"), 0));
        assertTrue(n[0] > 0 && !d.isShowing());
    }

    @Test public void theInternetFillsOnlyWhatIsEmpty() throws Exception {
        CoverPick.web = url -> (url.contains("openlibrary") ? "{\"docs\":[{\"title\":\"Il barone rampante\",\"author_name\":[\"Italo Calvino\"],\"first_publish_year\":1957}]}" : "{\"results\":[]}").getBytes("UTF-8");
        Activity a = Robolectric.buildActivity(Activity.class).setup().get();
        EditInfo.show(a, book(), () -> { });
        Dialog page = ShadowDialog.getLatestDialog();
        SwipeTest.find(page.getWindow().getDecorView(), "Find its details and cover on the internet").performClick();
        until(() -> ShadowDialog.getLatestDialog() != page && SwipeTest.find(ShadowDialog.getLatestDialog().getWindow().getDecorView(), "Il barone rampante") != null);
        View hit = SwipeTest.find(ShadowDialog.getLatestDialog().getWindow().getDecorView(), "Il barone rampante");
        while (!hit.hasOnClickListeners()) hit = (View) hit.getParent();
        hit.performClick();
        ShadowLooper.idleMainLooper();
        assertEquals("the author was there", "Calvino", field(page.getWindow().getDecorView(), "Author").getText().toString());
        SwipeTest.find(page.getWindow().getDecorView(), "Save").performClick();
        ShadowLooper.idleMainLooper();
        assertEquals("1957", String.valueOf(Details.get("pbook:x1").get("aired")).replace(".0", ""));
    }

    @Test public void aCoverOfYoursAndBackAgain() throws Exception {
        assertFalse(OwnCover.has("book:x1"));
        Runnable undo = OwnCover.undo("book:x1");
        Bitmap b = Bitmap.createBitmap(1200, 1800, Bitmap.Config.ARGB_8888);
        for (int i = 0; i < 900; i++) b.setPixel(i, (i * 37) % 1800, 0xFF000000 | i * 7919);
        OwnCover.set("book:x1", b);
        assertTrue(OwnCover.has("book:x1"));
        undo.run();
        assertFalse("taken back", OwnCover.has("book:x1"));
        OwnCover.colour("book:x1", "#33587f");
        assertEquals("#33587f", OwnCover.colour("book:x1"));
    }

    @Test public void selectedTextOpensInItsLanguage() {
        Quick q = Robolectric.buildActivity(Quick.class, new Intent(Intent.ACTION_PROCESS_TEXT).putExtra(Intent.EXTRA_PROCESS_TEXT, "Ich habe das nicht\n gewusst")).setup().get();
        View top = ShadowDialog.getLatestDialog().getWindow().getDecorView();
        View w = SwipeTest.find(top, "gewusst");
        assertNotNull("its words are there at once", w);
        w.performClick();
        assertTrue("a card in German", ShadowDialog.getLatestDialog().isShowing());
        ShadowDialog.getLatestDialog().dismiss();
        assertEquals("the app stays in its language", "it", app.lang());
        q.finish();
    }

    @Test public void aSelectedLinkGoesToTheApp() {
        Quick q = Robolectric.buildActivity(Quick.class, new Intent(Intent.ACTION_PROCESS_TEXT).putExtra(Intent.EXTRA_PROCESS_TEXT, "https://www.example.org/articolo")).setup().get();
        Intent i = org.robolectric.Shadows.shadowOf(q).getNextStartedActivity();
        assertEquals(MainActivity.class.getName(), i.getComponent().getClassName());
        assertTrue(q.isFinishing());
    }
}
