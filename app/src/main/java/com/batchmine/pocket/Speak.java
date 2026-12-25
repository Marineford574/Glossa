package com.batchmine.pocket;

import android.content.Context;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;

import java.io.File;
import java.io.IOException;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/** The word spoken by the phone's own voice, saved as a sound file for the card. Call it off the screen's thread. */
final class Speak {
    private Speak() { }

    static Locale locale(String lang) {
        switch (lang) {
            case "it": return Locale.ITALIAN;
            case "de": return Locale.GERMAN;
            case "bg": case "hr": case "hu": case "sk": case "sl": return Locale.forLanguageTag(com.batchmine.pocket.core.Lang.tag(lang));
            default: return new Locale(lang);
        }
    }

    static File toFile(Context c, String lang, String text, File out) throws IOException {
        final CountDownLatch ready = new CountDownLatch(1), done = new CountDownLatch(1);
        final int[] state = {-1, 0};          // init status, 1 = made
        final TextToSpeech[] tts = new TextToSpeech[1];
        tts[0] = new TextToSpeech(c.getApplicationContext(), st -> { state[0] = st; ready.countDown(); });
        try {
            if (!ready.await(8, TimeUnit.SECONDS) || state[0] != TextToSpeech.SUCCESS) throw new IOException("the phone has no speech voice");
            int av = tts[0].isLanguageAvailable(locale(lang));
            if (av < TextToSpeech.LANG_AVAILABLE) throw new IOException("the phone has no " + lang + " voice installed");
            dress(tts[0], lang);
            tts[0].setOnUtteranceProgressListener(new UtteranceProgressListener() {
                @Override public void onStart(String id) { }
                @Override public void onDone(String id) { state[1] = 1; done.countDown(); }
                @Override public void onError(String id) { done.countDown(); }
            });
            if (tts[0].synthesizeToFile(text, null, out, "w") != TextToSpeech.SUCCESS) throw new IOException("the voice did not start");
            if (!done.await(15, TimeUnit.SECONDS) || state[1] != 1 || !out.isFile() || out.length() < 200) throw new IOException("the voice made no sound");
            return out;
        } catch (InterruptedException e) {
            throw new IOException("interrupted");
        } finally {
            tts[0].shutdown();
        }
    }

    // ---------------------------------------------------------------- how the phone's voice reads (25 Dec 2026): its speed, the voice of each language, a pause after each sentence
    static final float[] RATES = {0.6f, 0.75f, 0.9f, 1f, 1.15f, 1.3f, 1.5f};
    static final int[] GAPS = {0, 500, 1000, 2000};
    static final String[] GAP_NAMES = {"Off", "½ s", "1 s", "2 s"};

    static float rate() { return App.get().prefs().getFloat("tts_rate", 1f); }

    static void rate(float r) { App.get().prefs().edit().putFloat("tts_rate", r).apply(); }

    static int gap() { return App.get().prefs().getInt("tts_gap", 0); }

    static void gap(int ms) { App.get().prefs().edit().putInt("tts_gap", ms).apply(); }

    static String voice(String lang) { return App.get().prefs().getString("tts_voice_" + lang, ""); }

    static void voice(String lang, String name) { App.get().prefs().edit().putString("tts_voice_" + lang, name).apply(); }

    /** The voices of LANG that T has here: the ones on the phone first. */
    static java.util.List<android.speech.tts.Voice> voices(TextToSpeech t, String lang) {
        java.util.List<android.speech.tts.Voice> out = new java.util.ArrayList<>();
        try {
            java.util.Set<android.speech.tts.Voice> all = t.getVoices();
            if (all != null) for (android.speech.tts.Voice v : all) if (v != null && v.getLocale() != null && iso(v.getLocale()).equals(iso(locale(lang))) && !v.getFeatures().contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED)) out.add(v);
        } catch (RuntimeException ignored) { /* some engines break here: only their own choice then */ }
        out.sort((x, y) -> x.isNetworkConnectionRequired() != y.isNetworkConnectionRequired() ? (x.isNetworkConnectionRequired() ? 1 : -1) : x.getName().compareTo(y.getName()));
        return out;
    }

    private static String iso(Locale l) { try { return l.getISO3Language(); } catch (java.util.MissingResourceException e) { return l.getLanguage(); } }

    /** Sets T to LANG, with the voice chosen for it; what setLanguage answered. */
    static int dress(TextToSpeech t, String lang) {
        int r = t.setLanguage(locale(lang));
        String want = voice(lang);
        if (!want.isEmpty()) for (android.speech.tts.Voice v : voices(t, lang)) if (v.getName().equals(want)) { t.setVoice(v); return Math.max(r, TextToSpeech.LANG_AVAILABLE); }
        return r;
    }

    private static TextToSpeech live;
    private static boolean liveReady;
    private static String pendingText, pendingLang;

    /** Says the text aloud now (the phone's voice); one voice engine is kept for the next time. */
    static void say(Context c, String lang, String text) {
        pendingText = text; pendingLang = lang;
        if (live == null) {
            live = new TextToSpeech(c.getApplicationContext(), st -> { liveReady = st == TextToSpeech.SUCCESS; if (liveReady) go(); });
        } else if (liveReady) go();
    }

    private static void go() {
        if (live.isLanguageAvailable(locale(pendingLang)) < TextToSpeech.LANG_AVAILABLE) return;
        dress(live, pendingLang);
        live.speak(pendingText, TextToSpeech.QUEUE_FLUSH, null, "say");
    }
}
