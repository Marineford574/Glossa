package com.batchmine.pocket;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.Intent;
import android.speech.tts.TextToSpeech;
import android.speech.tts.Voice;

import com.batchmine.pocket.core.Book;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.shadows.ShadowDialog;
import org.robolectric.shadows.ShadowLooper;
import org.robolectric.shadows.ShadowTextToSpeech;

import java.io.File;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

/** The phone's voice reading a book: its pause between sentences, its voice (25 Dec 2026). */
@RunWith(RobolectricTestRunner.class)
public class AloudTest {
    private final App app = App.get();
    private ActivityController<Reader> c;

    @Before public void setUp() throws Exception {
        app.prefs().edit().clear().putString("lang", "it").putString("rd_warm", "off").commit();
        ShadowTextToSpeech.reset();
        ShadowTextToSpeech.addLanguageAvailability(Locale.ITALIAN);
        for (String n : new String[]{"it-b", "it-a"}) ShadowTextToSpeech.addVoice(new Voice(n, Locale.ITALY, Voice.QUALITY_NORMAL, Voice.LATENCY_NORMAL, n.equals("it-a"), Collections.emptySet()));
        ShadowTextToSpeech.addVoice(new Voice("de-a", Locale.GERMANY, Voice.QUALITY_NORMAL, Voice.LATENCY_NORMAL, false, Collections.emptySet()));
        Book b = new Book();
        b.id = "aloud"; b.lang = "it"; b.title = "Il gatto";
        Book.Chapter ch = new Book.Chapter("Uno");
        ch.paras.add("Era tardi. Il gatto dormiva."); ch.paras.add("La volpe arrivò.");
        b.chapters.add(ch);
        b.write(new File(app.dir("books"), "aloud.json"));
    }

    @After public void tearDown() { if (c != null) c.pause().stop().destroy(); assertTrue(new File(app.dir("books"), "aloud.json").delete()); ShadowTextToSpeech.reset(); }

    private Reader open() { c = Robolectric.buildActivity(Reader.class, new Intent().putExtra("id", "aloud")).setup(); ShadowLooper.idleMainLooper(); return c.get(); }

    private static ShadowTextToSpeech voice() { return Shadows.shadowOf(ShadowTextToSpeech.getLastTextToSpeechInstance()); }

    private void listen() {
        SwipeTest.find(c.get().getWindow().getDecorView(), "Listen").performClick();
        for (int k = 0; k < 100 && (ShadowTextToSpeech.getLastTextToSpeechInstance() == null || voice().getLastSpokenText() == null); k++) {
            try { Thread.sleep(10); } catch (InterruptedException e) { return; }
            ShadowLooper.idleMainLooper();
            TextToSpeech t = ShadowTextToSpeech.getLastTextToSpeechInstance();
            if (t != null && voice().getUtteranceProgressListener() == null) voice().getOnInitListener().onInit(TextToSpeech.SUCCESS);
        }
    }

    @Test public void oneSentenceAfterTheOther() {
        Speak.gap(1000);
        open();
        listen();
        assertEquals("Era tardi.", voice().getSpokenTextList().get(0).trim());
        ShadowLooper.idleMainLooper(500, TimeUnit.MILLISECONDS);
        assertEquals("it waits", 1, voice().getSpokenTextList().size());
        ShadowLooper.idleMainLooper(700, TimeUnit.MILLISECONDS);
        assertEquals("Il gatto dormiva.", voice().getLastSpokenText().trim());
        ShadowLooper.idleMainLooper(1100, TimeUnit.MILLISECONDS);
        assertEquals("La volpe arrivò.", voice().getLastSpokenText().trim());
    }

    @Test public void wholeParagraphsWithoutAPause() {
        open();
        listen();
        ShadowLooper.idleMainLooper(500, TimeUnit.MILLISECONDS);
        assertEquals("Era tardi. Il gatto dormiva.", voice().getSpokenTextList().get(0));
        assertEquals("La volpe arrivò.", voice().getSpokenTextList().get(1));
    }

    @Test public void theVoiceYouChose() {
        Speak.voice("it", "it-a");
        open();
        listen();
        List<Voice> vs = Speak.voices(ShadowTextToSpeech.getLastTextToSpeechInstance(), "it");
        assertEquals("the ones without internet first, only this language", "it-b it-a", vs.get(0).getName() + " " + vs.get(1).getName());
        assertEquals(2, vs.size());
        assertEquals("it-a", voice().getCurrentVoice().getName());
    }

    @Test public void theRows() {
        open();
        SwipeTest.find(c.get().getWindow().getDecorView(), "Reader options").performClick();
        ShadowLooper.idleMainLooper();
        android.view.View page = ShadowDialog.getLatestDialog().getWindow().getDecorView();
        assertNotNull(SwipeTest.find(page, "READING ALOUD"));
        SwipeTest.find(page, "1.3×").performClick();
        assertEquals(1.3f, Speak.rate(), 0.01f);
        SwipeTest.find(page, "1 s").performClick();
        assertEquals(1000, Speak.gap());
    }

}
