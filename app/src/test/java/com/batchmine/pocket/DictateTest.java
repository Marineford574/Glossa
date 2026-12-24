package com.batchmine.pocket;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Dialog;
import android.net.Uri;
import android.text.Spanned;
import android.text.style.ClickableSpan;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.TextView;

import com.batchmine.pocket.core.SoundTools;
import com.batchmine.pocket.core.Subs;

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
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BiFunction;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/** Dictation: a line plays, you type it or say it (24 Dec 2026). */
@RunWith(RobolectricTestRunner.class)
public class DictateTest {
    private Activity a;
    private Chorus.Cutter cutter;
    private java.util.function.Supplier<Dictate.Ears> ears;
    private final List<double[]> cut = new ArrayList<>();
    private final List<String> cards = new ArrayList<>();
    private BiFunction<String, Boolean, Void> speech;
    private Consumer<String> trouble;

    @Before public void setUp() {
        App.get().prefs().edit().clear().putString("lang", "it").commit();
        Shadows.shadowOf(App.get()).grantPermissions(android.Manifest.permission.RECORD_AUDIO);
        cutter = Chorus.cutter; ears = Dictate.ears;
        Chorus.cutter = (c, from, s, e, dir, base) -> {
            cut.add(new double[]{s, e});
            File f = new File(dir, base + ".wav");
            Files.write(f.toPath(), SoundTools.wav(new short[16000], 16000));
            return f;
        };
        Dictate.ears = () -> new Dictate.Ears() {
            @Override public void listen(Activity x, String lang, BiFunction<String, Boolean, Void> text, Consumer<String> say) { speech = text; trouble = say; }
            @Override public void stop() { }
        };
        a = Robolectric.buildActivity(Activity.class).setup().get();
        List<Subs.Cue> cs = new ArrayList<>();
        String[] ls = {"[musica]", "Sì.", "- Dove hai messo\nil gatto?", "Marco!", "Perché non lo so.", "Uno due tre quattro cinque sei sette otto nove dieci undici dodici tredici quattordici quindici."};
        for (int k = 0; k < ls.length; k++) cs.add(new Subs.Cue(10 * k, 10 * k + 3, ls[k]));
        Dictate.show(a, "it", i -> Uri.parse("file:///x.mkv"), cs, 0, i -> 1.5, (i, s) -> { cards.add(i + ":" + s); Cards.Request r = new Cards.Request(); r.lang = "it"; r.sentence = s; return r; });
    }

    @After public void back() { Chorus.cutter = cutter; Dictate.ears = ears; }

    private static void until(BooleanSupplier ok) throws InterruptedException {
        for (int k = 0; k < 300 && !ok.getAsBoolean(); k++) { ShadowLooper.idleMainLooper(); Thread.sleep(10); }
        assertTrue(ok.getAsBoolean());
    }

    private static <T extends View> T find(View v, Class<T> kind, String has) {
        if (v.getVisibility() != View.VISIBLE) return null;
        if (kind.isInstance(v) && (!(v instanceof TextView) || ((TextView) v).getText().toString().contains(has))) return kind.cast(v);
        if (v instanceof ViewGroup) for (int k = 0; k < ((ViewGroup) v).getChildCount(); k++) { T f = find(((ViewGroup) v).getChildAt(k), kind, has); if (f != null) return f; }
        return null;
    }

    private static TextView see(String s) { Dialog d = ShadowDialog.getLatestDialog(); return find(d.getWindow().getDecorView(), TextView.class, s); }

    private static void tap(String s) { TextView v = see(s); assertNotNull(s, v); v.performClick(); ShadowLooper.idleMainLooper(); }

    private void line(int n) throws Exception { until(() -> see("Line " + n + " of 6") != null && see("Listen") != null | see("Stop") != null && see("Getting") == null); }

    @Test public void typedAndMarked() throws Exception {
        line(3);                                                           // music, "Sì." and names are left out
        assertEquals(21.3, cut.get(0)[0], 0.01);                             // with the subtitles moved by 1.5 s
        assertNull("the line is not shown before", see("Dove"));
        tap("First letters");
        assertNotNull(see("D··· h·· m···· i· g····?"));
        EditText in = find(ShadowDialog.getLatestDialog().getWindow().getDecorView(), EditText.class, "");
        in.setText("dove ha messo gatto");
        tap("Check");
        assertNotNull(see("3 of 5 words"));
        TextView r = see("Dove hai");
        assertEquals("Dove hai ha messo il gatto?", r.getText().toString());
        Spanned s = (Spanned) r.getText();
        ClickableSpan[] w = s.getSpans(0, s.length(), ClickableSpan.class);
        assertEquals(5, w.length);
        w[4].onClick(r);
        ShadowLooper.idleMainLooper();
        assertEquals("[2:Dove hai messo il gatto?]", cards.toString());
        ShadowDialog.getLatestDialog().dismiss();
    }

    @Test public void saidAndOn() throws Exception {
        line(3);
        tap("Say it");
        assertNotNull(see("Say it now"));
        speech.apply("dove hai", false);
        speech.apply("dove hai messo il gatto", true);
        assertNotNull(see("All right"));
        tap("Next line");
        line(5);
        assertNull(see("All right"));
        tap("Say it");
        trouble.accept("Nothing was heard. Try again.");
        assertNotNull(see("Nothing was heard"));
        assertNotNull(see("Say it"));
        find(ShadowDialog.getLatestDialog().getWindow().getDecorView(), EditText.class, "").setText("perche non so");
        tap("Check");
        assertNotNull("an accent does not count against you", see("3 of 4 words"));
        assertNotNull(see("89% in 2 lines"));
        tap("Next line");
        assertNotNull("the long one is left out", see("That was the last line."));
    }
}
