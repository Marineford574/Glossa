package com.batchmine.pocket;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Matrix;
import android.media.ExifInterface;
import android.net.Uri;
import android.os.Bundle;

import java.io.IOException;
import java.io.InputStream;
import java.util.function.Consumer;

/** Asks the phone for one picture, from its photos or from the camera, for a cover or a card (25 Dec 2026). A screen without anything of its own, so
 *  that every part of the app can ask for one; it goes as soon as the picture is there. */
public final class PhotoPick extends Activity {
    private static Consumer<Bitmap> then;

    static void ask(Context c, boolean camera, Consumer<Bitmap> done) {
        then = done;
        c.startActivity(new Intent(c, PhotoPick.class).putExtra("camera", camera));
    }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        if (b != null) return;
        if (getIntent().getBooleanExtra("camera", false)) { if (!Scan.photo(this, 1)) finish(); return; }
        Intent i = new Intent(Intent.ACTION_GET_CONTENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE);
        try { startActivityForResult(Intent.createChooser(i, "Choose a picture"), 2); } catch (RuntimeException e) { Ui.toast(this, "No app for pictures on this phone"); finish(); }
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        Uri u = req == 1 ? Scan.uri(this) : data == null ? null : data.getData();
        Consumer<Bitmap> t = then;
        then = null;
        if (res != RESULT_OK || u == null || t == null) { finish(); return; }
        App app = App.get();
        app.bg(() -> {
            Bitmap b = null;
            try { b = read(this, u, 1600); } catch (IOException | RuntimeException e) { app.report("a picture could not be read", e); }
            Bitmap got = b;
            app.post(() -> { finish(); if (got == null) Ui.toast(app, "This picture could not be read"); else t.accept(got); });
        });
    }

    @Override public void finish() { super.finish(); overridePendingTransition(0, 0); }

    /** The picture at U, at most about MOST dots on its longer side, turned the way it was taken. */
    static Bitmap read(Context c, Uri u, int most) throws IOException {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        try (InputStream in = c.getContentResolver().openInputStream(u)) { BitmapFactory.decodeStream(in, null, o); }
        int big = Math.max(o.outWidth, o.outHeight);
        if (big <= 0) return null;
        o.inJustDecodeBounds = false;
        o.inSampleSize = 1;
        while (big / o.inSampleSize / 2 >= most) o.inSampleSize *= 2;
        Bitmap b;
        try (InputStream in = c.getContentResolver().openInputStream(u)) { b = BitmapFactory.decodeStream(in, null, o); }
        if (b == null) return null;
        int turn = 0;
        try (InputStream in = c.getContentResolver().openInputStream(u)) {
            int e = new ExifInterface(in).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1);
            turn = e == ExifInterface.ORIENTATION_ROTATE_90 ? 90 : e == ExifInterface.ORIENTATION_ROTATE_180 ? 180 : e == ExifInterface.ORIENTATION_ROTATE_270 ? 270 : 0;
        } catch (IOException | RuntimeException ignored) { /* no such note in it: it stands the right way up */ }
        float s = Math.min(1f, most / (float) Math.max(b.getWidth(), b.getHeight()));
        if (turn == 0 && s >= 1f) return b;
        Matrix m = new Matrix();
        m.postScale(s, s);
        m.postRotate(turn);
        return Bitmap.createBitmap(b, 0, 0, b.getWidth(), b.getHeight(), m, true);
    }
}
