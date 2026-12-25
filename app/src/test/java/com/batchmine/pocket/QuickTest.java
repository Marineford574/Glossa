package com.batchmine.pocket;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertTrue;

import android.app.Dialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.service.quicksettings.TileService;
import android.view.View;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.shadows.ShadowDialog;

/** The small look-up over any app (25 Dec 2026). */
@RunWith(RobolectricTestRunner.class)
public class QuickTest {
    private final App app = App.get();

    @Before public void setUp() { app.prefs().edit().clear().putString("lang", "it").commit(); }

    private void copy(String s) { ((ClipboardManager) app.getSystemService(android.content.Context.CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("x", s)); }

    @Test public void aSentenceIsPastedAndAWordTapped() {
        copy("Il gatto\n dorme.");
        Quick q = Robolectric.buildActivity(Quick.class).setup().get();
        Dialog d = ShadowDialog.getLatestDialog();
        View top = d.getWindow().getDecorView();
        SwipeTest.find(top, "Paste").performClick();
        assertNotNull(SwipeTest.find(top, "dorme"));
        SwipeTest.find(top, "gatto").performClick();
        Dialog card = ShadowDialog.getLatestDialog();
        assertNotSame("the word card", d, card);
        card.dismiss();
        assertTrue("back to the words", d.isShowing() && !q.isFinishing());
        d.dismiss();
        org.robolectric.shadows.ShadowLooper.idleMainLooper();
        assertTrue("and out of the way", q.isFinishing());
    }

    @Test public void oneWordOpensItsCardAtOnce() {
        copy("gatto");
        Robolectric.buildActivity(Quick.class).setup().get();
        Dialog d = ShadowDialog.getLatestDialog();
        SwipeTest.find(d.getWindow().getDecorView(), "Paste").performClick();
        assertNotSame(d, ShadowDialog.getLatestDialog());
        ShadowDialog.getLatestDialog().dismiss();
    }

    @Test public void theTileIsThere() throws Exception {
        assertEquals(1, app.getPackageManager().queryIntentServices(new Intent(TileService.ACTION_QS_TILE).setPackage(app.getPackageName()), 0).size());
        assertEquals("Look up a word", app.getString(R.string.tile_look));
        assertNotNull(Robolectric.buildService(Quick.Tile.class).create().get());
    }
}
