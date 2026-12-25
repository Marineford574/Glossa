package com.batchmine.pocket;

import android.content.Context;

import com.batchmine.pocket.core.PcLink;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The sounds and pictures of Anki cards (24 Dec 2026). AnkiDroid does not hand its files to other apps, so they come from Anki on the PC, once, and stay
 * here; those of cards made on the phone are kept when the card is made.
 */
final class AnkiMedia {
    private AnkiMedia() { }

    private static final long MOST = 400L << 20;                            // the ones not used for longest go first
    private static final Set<String> NONE = java.util.Collections.synchronizedSet(new HashSet<>());      // the PC does not have it either (until the app is started again)

    static File file(String name) { return new File(App.get().dir("ankimedia"), name.replaceAll("[\\\\/:*?\"<>|]", "_")); }

    static boolean has(String name) { return file(name).length() > 0; }

    static void keep(File from, String name) {
        try { Files.copy(from.toPath(), file(name).toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING); }
        catch (IOException | RuntimeException e) { App.get().report("a card's file was not kept for the reviews", e); }
    }

    /** The file, asked from the PC when it is not here; null when it cannot be had now. Off the screen's thread. */
    static File get(String name) {
        File f = file(name);
        if (f.length() > 0) { //noinspection ResultOfMethodCallIgnored
            f.setLastModified(System.currentTimeMillis()); return f; }
        PcLink pc = App.get().pc();
        if (pc == null || NONE.contains(name) || PcBar.reach == PcBar.GONE) return null;
        synchronized (LOCKS[Math.floorMod(name.hashCode(), LOCKS.length)]) {           // the card and the look ahead may want it at the same moment
            if (f.length() > 0) return f;
            return fetch(pc, name, f);
        }
    }

    private static final Object[] LOCKS = new Object[16];
    static { for (int i = 0; i < LOCKS.length; i++) LOCKS[i] = new Object(); }

    private static File fetch(PcLink pc, String name, File f) {
        File part = new File(App.get().getCacheDir(), "am_" + Thread.currentThread().getId() + "_" + f.getName());
        try {
            pc.download("/api/anki/media?name=" + PcLink.enc(name), part, null);
            Files.move(part.toPath(), f.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            return f;
        } catch (IOException e) {
            if (String.valueOf(e.getMessage()).contains("answered 404")) NONE.add(name);
            return null;
        } finally { //noinspection ResultOfMethodCallIgnored
            part.delete(); new File(part.getPath() + ".part").delete(); }
    }

    /** What the cards of DECK due today need, so they are complete on the way too. Returns how many files came. */
    static int ahead(Context c, long deck, int cards) throws IOException {
        int n = 0, failed = 0;
        java.util.Set<String> want = new java.util.LinkedHashSet<>();
        java.util.Set<Long> notes = new java.util.LinkedHashSet<>();
        for (AnkiDroid.Turn t : AnkiDroid.next(c, deck, cards, false)) { notes.add(t.note); want.addAll(com.batchmine.pocket.core.AnkiCard.files(AnkiDroid.css(c, t))); want.addAll(t.media); }      // (the fonts of the designs too)
        for (String m : want) {
            if (Thread.currentThread().isInterrupted()) return n;
            if (has(m) || NONE.contains(m)) continue;
            if (get(m) != null) { n++; failed = 0; } else if (!NONE.contains(m) && ++failed > 2) break;        // the PC is off
        }
        tidy();
        Scenes.ahead(c, notes);                                                // and the scenes they were made from
        return n;
    }

    /** Every deck with something due today; quietly. */
    static int ahead(Context c) {
        if (App.get().pc() == null || !AnkiDroid.installed(c) || !AnkiDroid.allowed(c)) return 0;
        int n = 0;
        try { for (AnkiDroid.Waiting w : AnkiDroid.waiting(c)) if (!w.name.contains("::")) n += ahead(c, w.id, Math.min(300, w.all())); }
        catch (IOException e) { android.util.Log.w("Glossa", "files of the cards", e); }
        return n;
    }

    private static void tidy() {
        File[] fs = App.get().dir("ankimedia").listFiles();
        if (fs == null) return;
        long all = 0;
        for (File f : fs) all += f.length();
        if (all <= MOST) return;
        Arrays.sort(fs, java.util.Comparator.comparingLong(File::lastModified));
        for (File f : fs) { if (all <= MOST * 9 / 10) return; all -= f.length(); //noinspection ResultOfMethodCallIgnored
            f.delete(); }
    }
}
