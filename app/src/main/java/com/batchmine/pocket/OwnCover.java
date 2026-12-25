package com.batchmine.pocket;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;

/** Covers you chose yourself (25 Dec 2026), for a book ("book:<id>") or a series ("show:<its name's key>"): the folder "covers" of the app. They
 *  go before the book's own picture and before the PC's. */
final class OwnCover {
    private OwnCover() { }

    static String series(String name) { return "show:" + com.batchmine.pocket.core.Shows.key(name); }

    static File file(String what) {
        return new File(App.get().dir("covers"), what.replaceAll("[^\\w.-]", "_") + "_" + Integer.toHexString(what.hashCode()) + ".jpg");
    }

    static boolean has(String what) { return file(what).length() > 200; }

    /** Keeps a picture as the cover, at most 900 dots wide. */
    static void set(String what, Bitmap b) throws IOException {
        int w = b.getWidth(), h = b.getHeight(), most = 900;
        Bitmap s = w > most ? Bitmap.createScaledBitmap(b, most, Math.max(1, Math.round(h * (most / (float) w))), true) : b;
        File f = file(what), part = new File(f.getPath() + ".part");
        try (OutputStream o = new FileOutputStream(part)) { if (!s.compress(Bitmap.CompressFormat.JPEG, 90, o)) throw new IOException("the picture could not be kept"); }
        if (!part.renameTo(f)) { part.delete(); throw new IOException("the picture could not be kept"); }
        colour(what, "");
        PcPics.forget("own:" + what);
    }

    static void clear(String what) {
        file(what).delete();
        colour(what, "");
        PcPics.forget("own:" + what);
    }

    /** The colour of a drawn cover you chose for a book ("" = its picture). */
    static String colour(String what) { return App.get().prefs().getString("cov_" + what, ""); }

    static void colour(String what, String hex) {
        if (hex.isEmpty()) App.get().prefs().edit().remove("cov_" + what).apply(); else App.get().prefs().edit().putString("cov_" + what, hex).apply();
    }

    /** What is there now, to put it back if the new one does not please. */
    static Runnable undo(String what) {
        String col = colour(what);
        File f = file(what), keep = new File(App.get().getCacheDir(), "cover-before.jpg");
        boolean had = has(what);
        keep.delete();
        if (had) try { java.nio.file.Files.copy(f.toPath(), keep.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING); } catch (IOException e) { return null; }
        return () -> {
            clear(what);
            if (had) try { java.nio.file.Files.copy(keep.toPath(), f.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING); } catch (IOException e) { App.get().report("the old cover was not put back", e); }
            colour(what, col);
            PcPics.forget("own:" + what);
        };
    }

    /** A picture file, small enough for the memory. */
    static Bitmap read(File f, int wide) {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(f.getPath(), o);
        o.inSampleSize = Math.max(1, Integer.highestOneBit(Math.max(1, o.outWidth / wide)));
        o.inJustDecodeBounds = false;
        return BitmapFactory.decodeFile(f.getPath(), o);
    }
}
