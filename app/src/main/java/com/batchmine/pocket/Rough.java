package com.batchmine.pocket;

import android.app.Activity;

import com.batchmine.pocket.core.Lang;
import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.mlkit.common.model.DownloadConditions;
import com.google.mlkit.common.model.RemoteModelManager;
import com.google.mlkit.nl.translate.TranslateLanguage;
import com.google.mlkit.nl.translate.TranslateRemoteModel;
import com.google.mlkit.nl.translate.Translation;
import com.google.mlkit.nl.translate.Translator;
import com.google.mlkit.nl.translate.TranslatorOptions;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Translation with neither the PC nor the internet (25 Dec 2026): Google's small translator, which runs on the phone. It is a rough help, so what
 * it says always carries "≈". Each language is fetched once (about 30 MB, only when you ask for it); the text never leaves the phone. It has no
 * Latin and no Ancient Greek.
 */
final class Rough {
    private Rough() { }

    static final String SIGN = "≈ ", WHO = "Translated by Google on this phone. A rough help: it can be wrong.";

    /** Tests put their own here. */
    interface Engine {
        boolean ready(String lang) throws IOException;
        void fetch(String lang) throws IOException;
        void drop(String lang) throws IOException;
        List<String> translate(String lang, List<String> texts) throws IOException;
    }
    static Engine engine = new Google();

    /** Whether the translator knows LANG. */
    static boolean can(String lang) { return !"en".equals(lang) && !"la".equals(lang) && !"grc".equals(lang) && code(lang) != null; }

    private static String code(String lang) { try { return TranslateLanguage.fromLanguageTag(lang); } catch (RuntimeException e) { return null; } }

    private static String key(String lang) { return "rough_" + lang; }

    /** Whether LANG was fetched (what was last known; asking Google takes a moment). */
    static boolean here(String lang) { return can(lang) && App.get().prefs().getBoolean(key(lang), false); }

    /** The rough English of TEXTS. Off the screen's thread. */
    static List<String> of(String lang, List<String> texts) throws IOException {
        if (!here(lang)) throw new IOException("The phone's translator for " + Lang.name(lang) + " is not here yet");
        if (!engine.ready(lang)) { App.get().prefs().edit().remove(key(lang)).apply(); throw new IOException("The phone's translator for " + Lang.name(lang) + " has been removed. Get it again: Settings → Dictionaries."); }
        return engine.translate(lang, texts);
    }

    /** Asks whether to fetch LANG, or to take it off again when it is here. THEN runs on the screen's thread when that is done. */
    static void ask(Activity a, String lang, Runnable then) {
        App app = App.get();
        String n = Lang.name(lang);
        if (!can(lang)) { Ui.alert(a, "Translation without internet", "Google's translator for the phone does not know " + n + "."); return; }
        boolean have = here(lang);
        Ui.dialog(a).setTitle("Translation without internet")
                .setMessage(have ? "The phone translates " + n + " by itself when the PC does not answer. Take it off the phone again? That frees about 30 MB."
                        : "Google's translator for " + n + " comes to the phone once (about 30 MB, and as much for English the first time). From then on the phone translates by itself when the PC does not answer. It is only a rough help; what it says is marked with ≈.")
                .setPositiveButton(have ? "Take it off" : "Get it", (d, w) -> {
                    if (!have) Ui.toast(a, "Getting the translator for " + n + "…");
                    app.bg(() -> {
                        String no = "";
                        try {
                            if (have) engine.drop(lang); else engine.fetch(lang);
                            app.prefs().edit().putBoolean(key(lang), !have).apply();
                        } catch (IOException | RuntimeException e) { no = com.batchmine.pocket.core.Why.web(e); }
                        String s = no;
                        app.post(() -> {
                            if (Ui.gone(a)) return;
                            if (!s.isEmpty()) { Ui.alert(a, "Translation without internet", s); return; }
                            Ui.toast(a, have ? "Taken off the phone" : "The phone can translate " + n + " by itself now");
                            if (then != null) then.run();
                        });
                    });
                }).setNegativeButton("Not now", null).show();
    }

    /** What a row says about it. */
    static String says(String lang) { return !can(lang) ? "not for " + Lang.name(lang) : here(lang) ? "on the phone" : "get it"; }

    // ---------------------------------------------------------------- Google's
    private static final class Google implements Engine {
        private TranslateRemoteModel model(String lang) { return new TranslateRemoteModel.Builder(code(lang)).build(); }

        private Translator open(String lang) { return Translation.getClient(new TranslatorOptions.Builder().setSourceLanguage(code(lang)).setTargetLanguage(TranslateLanguage.ENGLISH).build()); }

        private static <T> T wait(Task<T> t, int seconds) throws IOException {
            try { return Tasks.await(t, seconds, TimeUnit.SECONDS); }
            catch (ExecutionException e) { throw new IOException("Google's translator did not work. Is the phone on the internet, with some free space?", e.getCause()); }
            catch (TimeoutException e) { throw new IOException("Google's translator took too long. Try again with a better connection."); }
            catch (InterruptedException e) { throw new IOException("stopped"); }
        }

        @Override public boolean ready(String lang) throws IOException { return Boolean.TRUE.equals(wait(RemoteModelManager.getInstance().isModelDownloaded(model(lang)), 20)); }

        @Override public void fetch(String lang) throws IOException { try (Translator t = open(lang)) { wait(t.downloadModelIfNeeded(new DownloadConditions.Builder().build()), 600); } }

        @Override public void drop(String lang) throws IOException { wait(RemoteModelManager.getInstance().deleteDownloadedModel(model(lang)), 30); }

        @Override public List<String> translate(String lang, List<String> texts) throws IOException {
            List<String> out = new ArrayList<>();
            try (Translator t = open(lang)) { for (String x : texts) out.add(wait(t.translate(x.replace('\u2028', ' ')), 60)); }
            return out;
        }
    }
}
