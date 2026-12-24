package com.batchmine.pocket;

import static org.junit.Assert.assertEquals;

import android.content.Intent;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;

import java.io.File;
import java.nio.file.Files;

/** Leaving the player before the video has loaded keeps the place where you stopped last time. */
@RunWith(RobolectricTestRunner.class)
public class PlayerPlaceTest {
    @Test public void leavingEarlyKeepsThePlace() throws Exception {
        File v = new File(App.get().videoDir(), "Prova S01E01.mp4");
        Files.write(v.toPath(), new byte[2000]);
        App.get().prefs().edit().putFloat("vpos_" + v.getName(), 600f).putLong("vpost_" + v.getName(), 1000L).commit();
        ActivityController<Player> c = Robolectric.buildActivity(Player.class,
                new Intent(RuntimeEnvironment.getApplication(), Player.class).putExtra("path", v.getPath()));
        c.create().start().resume().pause();
        assertEquals(600f, App.get().prefs().getFloat("vpos_" + v.getName(), -1), 0.01f);
        assertEquals(1000L, App.get().prefs().getLong("vpost_" + v.getName(), -1));
    }
}
