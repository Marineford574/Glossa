package com.batchmine.pocket;

import android.app.Activity;
import android.content.ClipData;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.provider.MediaStore;

import com.google.zxing.BinaryBitmap;
import com.google.zxing.DecodeHintType;
import com.google.zxing.LuminanceSource;
import com.google.zxing.RGBLuminanceSource;
import com.google.zxing.ReaderException;
import com.google.zxing.common.GlobalHistogramBinarizer;
import com.google.zxing.common.HybridBinarizer;
import com.google.zxing.qrcode.QRCodeReader;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.util.Collections;
import java.util.Map;

/** A photo with the phone's own camera app (no camera permission for this app), and the QR code in it (24 Dec 2026). */
final class Scan {
    private Scan() { }

    static File file(Context c) { return new File(new File(c.getCacheDir(), "scan"), "photo.jpg"); }

    static Uri uri(Context c) { return new Uri.Builder().scheme("content").authority(FilesProvider.authority(c)).appendPath("scan").appendPath("photo.jpg").build(); }

    /** Opens the camera; the photo is in file() when it comes back with RESULT_OK. */
    static boolean photo(Activity a, int req) {
        File f = file(a);
        f.getParentFile().mkdirs();
        f.delete();
        Intent i = new Intent(MediaStore.ACTION_IMAGE_CAPTURE).putExtra(MediaStore.EXTRA_OUTPUT, uri(a));
        i.setClipData(ClipData.newRawUri("", uri(a)));
        i.addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION | Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try { a.startActivityForResult(i, req); return true; } catch (RuntimeException e) { Ui.toast(a, "No camera app on this phone"); return false; }
    }

    /** The text of the QR code in a picture; null when there is none that can be read. */
    static String code(Context c, Uri u) throws IOException {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        try (InputStream in = c.getContentResolver().openInputStream(u)) { BitmapFactory.decodeStream(in, null, o); }
        int big = Math.max(o.outWidth, o.outHeight);
        if (big <= 0) throw new IOException("the picture cannot be read");
        for (int size : new int[]{1200, 2400, 700}) {                             // a code far away needs more of the photo, a blurred one less
            BitmapFactory.Options s = new BitmapFactory.Options();
            while (big / (s.inSampleSize = Math.max(1, s.inSampleSize)) / 2 >= size) s.inSampleSize *= 2;
            Bitmap b;
            try (InputStream in = c.getContentResolver().openInputStream(u)) { b = BitmapFactory.decodeStream(in, null, s); }
            if (b == null) continue;
            int w = b.getWidth(), h = b.getHeight();
            int[] px = new int[w * h];
            b.getPixels(px, 0, w, 0, 0, w, h);
            b.recycle();
            String t = code(px, w, h);
            if (t != null) return t;
        }
        return null;
    }

    static String code(int[] px, int w, int h) {
        LuminanceSource l = new RGBLuminanceSource(w, h, px);
        Map<DecodeHintType, Object> hard = Collections.singletonMap(DecodeHintType.TRY_HARDER, Boolean.TRUE);
        for (LuminanceSource x : new LuminanceSource[]{l, l.invert()})             // (a dark theme may show it light on dark)
            for (int k = 0; k < 2; k++) {
                try { return new QRCodeReader().decode(new BinaryBitmap(k == 0 ? new HybridBinarizer(x) : new GlobalHistogramBinarizer(x)), hard).getText(); }
                catch (ReaderException ignored) { /* the next way */ }
            }
        return null;
    }
}
