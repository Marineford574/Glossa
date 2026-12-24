package com.batchmine.pocket;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

import android.app.AlertDialog;
import android.app.Activity;
import android.content.pm.PackageInfo;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.shadows.ShadowAlertDialog;
import org.robolectric.shadows.ShadowLooper;

/** "Make all" in the card tray: a card leaves the tray only once it is made (or kept for the PC). */
@RunWith(RobolectricTestRunner.class)
public class TrayTest {
    private Activity a;

    @Before public void setUp() {
        App.get().prefs().edit().clear().putString("card_mode", "anki").putBoolean("card_tray", true)
                .putLong("anki_model_it", 1).putLong("anki_deck_it", 1).putString("anki_fields_it", "{\"word\":0,\"audio\":1}").putInt("anki_nfields_it", 2).apply();
        PackageInfo p = new PackageInfo();
        p.packageName = AnkiDroid.PKG;
        Shadows.shadowOf(RuntimeEnvironment.getApplication().getPackageManager()).installPackage(p);
        Tray.sending = false;
        a = Robolectric.buildActivity(Activity.class).setup().get();
        for (String w : new String[]{"casa", "gatto", "cane"}) {
            Cards.Request r = new Cards.Request();
            r.lang = "it"; r.kind = "video"; r.video = "file:///gone.mp4"; r.videoName = "gone.mp4"; r.end = 2; r.word = w; r.surface = w; r.sentence = "Ecco " + w + ".";
            Tray.add(r);
        }
        assertEquals(3, Tray.count());
    }

    /** Runs what the app's workers and the screen still have to do, until a dialog shows or nothing more comes. */
    private static AlertDialog settle() throws InterruptedException {
        for (int i = 0; i < 100; i++) {
            ShadowLooper.idleMainLooper();
            AlertDialog d = ShadowAlertDialog.getLatestAlertDialog();
            if (d != null && d.isShowing()) return d;
            Thread.sleep(20);
        }
        return null;
    }

    @Test public void withoutThePermissionTheCardsStay() {
        Tray.sendAll(a, null);
        ShadowLooper.idleMainLooper();
        assertEquals(3, Tray.count());
        assertFalse("the tray still counts as sending", Tray.sending);
    }

    /** The sound of the first card cannot be cut (its video is gone), and the question is answered with Cancel. */
    @Test public void aFailedCardAndTheOnesAfterItStay() throws InterruptedException {
        Shadows.shadowOf(RuntimeEnvironment.getApplication()).grantPermissions(AnkiDroid.PERM);
        Tray.sendAll(a, null);
        settle().getButton(AlertDialog.BUTTON_NEGATIVE).performClick();
        ShadowLooper.idleMainLooper();
        assertEquals(3, Tray.count());
        assertFalse("the tray still counts as sending", Tray.sending);
    }

    @Test public void whatIsMadeLeavesTheTrayAndCountsForToday() throws InterruptedException {
        Shadows.shadowOf(RuntimeEnvironment.getApplication()).grantPermissions(AnkiDroid.PERM);
        java.util.List<Cards.Request> l = Tray.all();
        l.get(1).kind = "text";                                  // this one can be made: it needs no video
        Tray.save(l);
        Tray.sendAll(a, null);
        settle().getButton(AlertDialog.BUTTON_NEGATIVE).performClick();
        assertEquals(2, Tray.count());
        assertEquals("casa", Tray.all().get(0).word);
        assertEquals("cane", Tray.all().get(1).word);
        assertEquals(1, App.get().prefs().getInt("cards_" + Stopwatch.day(System.currentTimeMillis()), 0));
    }

    @Test public void keptForThePcLeavesTheTray() throws InterruptedException {
        int before = App.get().store("it").pending().size();
        Shadows.shadowOf(RuntimeEnvironment.getApplication()).grantPermissions(AnkiDroid.PERM);
        Tray.sendAll(a, null);
        settle().getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        ShadowLooper.idleMainLooper();
        assertEquals(0, Tray.count());
        assertEquals(before + 3, App.get().store("it").pending().size());
        assertFalse(Tray.sending);
    }
}
