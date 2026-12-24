package com.batchmine.pocket;

import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.ContentValues;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.DocumentsContract;
import android.provider.MediaStore;

import com.batchmine.pocket.core.Backup;

import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Pattern;

/**
 * A backup by itself once a week (24 Dec 2026): highlights, bookmarks, review dates and your own books are only on the phone. It is made when
 * the app is open (nothing changes while it is not), in Downloads/Glossa or in a folder you choose, where it stays when the app is removed.
 * The last four are kept. The link to the PC and the keys of other services are not in it, because the file lies outside the app.
 */
final class AutoBackup {
    private AutoBackup() { }

    static final int KEEP = 4;
    private static final long DAY = 86400000L;
    private static final AtomicBoolean BUSY = new AtomicBoolean();

    private static SharedPreferences sp() { return App.get().prefs(); }

    /** The folders of a backup, also of one made by hand: words, books, the dates of the review. */
    static Map<String, File> folders() {
        Map<String, File> m = new LinkedHashMap<>();
        for (String f : new String[]{"words", "books", "review"}) m.put(f, App.get().dir(f));
        return m;
    }

    static boolean on() { return sp().getBoolean("ab_on", true); }

    /** A folder you chose; "" is Downloads/Glossa. */
    private static String tree() { return sp().getString("ab_tree", ""); }

    /** Before Android 10 an app may not write into Downloads without asking for all files, so there a folder has to be chosen first. */
    static boolean placed() { return !tree().isEmpty() || Build.VERSION.SDK_INT >= 29; }

    static String place() { return !tree().isEmpty() ? sp().getString("ab_tree_name", "the folder you chose") : placed() ? "Downloads/Glossa" : "not chosen yet"; }

    static long last() { return sp().getLong("ab_last", 0); }

    /** What went wrong the last time, "" when it worked. */
    static String error() { return sp().getString("ab_error", ""); }

    /** Failed twice in a row: Home says so. */
    static boolean trouble() { return on() && sp().getInt("ab_fails", 0) >= 2; }

    static void choose(Uri tree, String name) {
        sp().edit().putString("ab_tree", tree == null ? "" : tree.toString()).putString("ab_tree_name", name).remove("ab_error").remove("ab_fails").remove("ab_try").apply();
    }

    static boolean due(long now) {
        if (!on() || !placed()) return false;
        long last = last(), tried = sp().getLong("ab_try", 0);
        if (last <= now && now - last < 7 * DAY || tried <= now && now - tried < 20 * 3600000L) return false;
        for (File f : folders().values()) { String[] in = f.list(); if (in != null && in.length > 0) return true; }
        return false;                                                          // nothing here yet
    }

    /** Asked each time the app comes to the front. */
    static void maybe() { if (due(System.currentTimeMillis())) now(null); }

    /** Makes one now; THEN gets "" or what went wrong, on the screen's thread. */
    static void now(java.util.function.Consumer<String> then) {
        if (!BUSY.compareAndSet(false, true)) return;
        App app = App.get();
        app.bg(() -> {
            String err = "";
            try {
                sp().edit().putLong("ab_try", System.currentTimeMillis()).apply();
                File zip = new File(app.getCacheDir(), "auto-backup.zip");         // whole here first: a half-written file never takes the place of a good one
                try {
                    Map<String, Object> prefs = new LinkedHashMap<>(sp().getAll());
                    prefs.keySet().removeIf(AutoBackup::own);
                    try (OutputStream o = Files.newOutputStream(zip.toPath())) { Backup.write(o, prefs, folders()); }
                    store(app.getContentResolver(), zip);
                } finally { //noinspection ResultOfMethodCallIgnored
                    zip.delete();
                }
                sp().edit().putLong("ab_last", System.currentTimeMillis()).remove("ab_error").remove("ab_fails").apply();
            } catch (SecurityException e) {
                err = "Glossa may not write to that folder any more. Choose it again.";
            } catch (IOException | RuntimeException e) {
                String m = String.valueOf(e.getMessage());
                err = m.contains("ENOSPC") || m.contains("No space") ? "There is not enough free space on the phone." : "The file could not be written (" + m + ").";
            } finally { BUSY.set(false); }
            if (!err.isEmpty()) sp().edit().putString("ab_error", err).putInt("ab_fails", sp().getInt("ab_fails", 0) + 1).apply();
            String say = err;
            if (then != null) app.post(() -> then.accept(say));
        });
    }

    /** Not in a file that lies outside the app; and what is only true of this phone. */
    static boolean own(String key) { return key.startsWith("ab_") || key.equals("pc_link") || key.equals("subdl_key") || key.equals("jimaku_key"); }

    // ---------------------------------------------------------------- the file
    private static String model() { return String.valueOf(Build.MODEL).replaceAll("[^A-Za-z0-9]+", "-").replaceAll("^-|-$", ""); }      // two phones may share a folder

    private static String name() { return "glossa-auto-" + Stopwatch.day(System.currentTimeMillis()) + "-" + model() + ".zip"; }

    /** The name of one of this phone's automatic backups (Android may have put " (1)" to it). */
    static boolean mine(String name) { return name != null && name.matches("glossa-auto-\\d{4}-\\d\\d-\\d\\d-" + Pattern.quote(model()) + "( \\(\\d+\\))?\\.zip"); }

    private static void store(ContentResolver cr, File zip) throws IOException {
        String t = tree(), name = name();
        Uri made;
        if (t.isEmpty()) {
            if (Build.VERSION.SDK_INT < 29) throw new IOException("no folder chosen");
            for (Object[] o : list(cr)) if (name.equals(o[0])) cr.delete((Uri) o[1], null, null);      // one a day
            ContentValues v = new ContentValues();
            v.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
            v.put(MediaStore.MediaColumns.MIME_TYPE, "application/zip");
            v.put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/Glossa");
            v.put(MediaStore.MediaColumns.IS_PENDING, 1);
            made = cr.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v);
        } else {
            Uri root = Uri.parse(t);
            for (Object[] o : list(cr)) if (name.equals(o[0])) DocumentsContract.deleteDocument(cr, (Uri) o[1]);
            made = DocumentsContract.createDocument(cr, DocumentsContract.buildDocumentUriUsingTree(root, DocumentsContract.getTreeDocumentId(root)), "application/zip", name);
        }
        if (made == null) throw new IOException("the folder did not take it");
        try {
            try (OutputStream o = cr.openOutputStream(made)) {
                if (o == null) throw new IOException("the folder did not take it");
                Files.copy(zip.toPath(), o);
            }
            if (t.isEmpty()) {
                ContentValues v = new ContentValues();
                v.put(MediaStore.MediaColumns.IS_PENDING, 0);
                cr.update(made, v, null, null);
            }
        } catch (IOException | RuntimeException e) {
            try { drop(cr, made); } catch (IOException | RuntimeException ignored) { /* it stays, half */ }
            throw e;
        }
        List<Object[]> all = list(cr);                                          // the newest first
        for (int i = KEEP; i < all.size(); i++) try { drop(cr, (Uri) all.get(i)[1]); } catch (IOException | RuntimeException ignored) { /* one too many */ }
    }

    private static void drop(ContentResolver cr, Uri u) throws IOException {
        if (tree().isEmpty()) cr.delete(u, null, null); else DocumentsContract.deleteDocument(cr, u);
    }

    /** This phone's automatic backups in the folder, {name, address}, the newest first. */
    private static List<Object[]> list(ContentResolver cr) {
        List<Object[]> out = new ArrayList<>();
        String t = tree();
        if (t.isEmpty()) {
            if (Build.VERSION.SDK_INT < 29) return out;
            try (Cursor q = cr.query(MediaStore.Downloads.EXTERNAL_CONTENT_URI, new String[]{MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME}, null, null, null)) {
                if (q != null) while (q.moveToNext()) if (mine(q.getString(1))) out.add(new Object[]{q.getString(1), ContentUris.withAppendedId(MediaStore.Downloads.EXTERNAL_CONTENT_URI, q.getLong(0))});
            }
        } else {
            Uri root = Uri.parse(t), kids = DocumentsContract.buildChildDocumentsUriUsingTree(root, DocumentsContract.getTreeDocumentId(root));
            try (Cursor q = cr.query(kids, new String[]{DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME}, null, null, null)) {
                if (q != null) while (q.moveToNext()) if (mine(q.getString(1))) out.add(new Object[]{q.getString(1), DocumentsContract.buildDocumentUriUsingTree(root, q.getString(0))});
            }
        }
        out.sort((a, b) -> ((String) b[0]).compareTo((String) a[0]));
        return out;
    }
}
