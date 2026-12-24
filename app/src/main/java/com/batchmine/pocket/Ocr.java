package com.batchmine.pocket;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Matrix;
import android.media.ExifInterface;
import android.net.Uri;

import com.batchmine.pocket.core.PageText;
import com.google.android.gms.common.moduleinstall.ModuleInstall;
import com.google.android.gms.common.moduleinstall.ModuleInstallRequest;
import com.google.android.gms.tasks.Tasks;
import com.google.mlkit.common.MlKitException;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.Text;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.japanese.JapaneseTextRecognizerOptions;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;

/**
 * The text in a photo read on the phone (24 Dec 2026) with Google's text reader: Latin letters and Japanese. The picture does not leave the phone.
 * The reader itself is not in this app (it would make every update ten times as big): Google Play services fetches it once, when it is first wanted.
 * Cyrillic and Greek are read by the PC.
 */
final class Ocr {
    private Ocr() { }

    /** Tests put their own reader here. */
    interface Reader { String read(Bitmap b, String lang) throws IOException; }
    static Reader reader = Ocr::google;

    static boolean can(String lang) { return !Arrays.asList("ru", "bg", "uk", "grc", "el", "zh", "ko", "ar").contains(lang); }

    /** On the phone first; Japanese by the PC while it answers, because that one also reads the upright lines of a comic. */
    static boolean here(String lang) { return can(lang) && !(lang.equals("ja") && PcBar.reach == PcBar.HERE && App.get().pc() != null); }

    private static TextRecognizer client(String lang) {
        return TextRecognition.getClient(lang.equals("ja") ? new JapaneseTextRecognizerOptions.Builder().build() : TextRecognizerOptions.DEFAULT_OPTIONS);
    }

    /** Has Google Play services fetch the reader, so that it is there when there is no internet. Nothing happens when it is there. */
    static void prepare(Context c, String lang) {
        if (!can(lang)) return;
        try {
            TextRecognizer r = client(lang);
            ModuleInstall.getClient(c).installModules(ModuleInstallRequest.newBuilder().addApi(r).build()).addOnCompleteListener(t -> r.close());
        } catch (RuntimeException e) { android.util.Log.w("Glossa", "the text reader was not asked for", e); }      // a phone without Google's services: the PC reads
    }

    /** The text in the picture at U, "" when there is none. Off the screen's thread. */
    static String read(Context c, Uri u, String lang) throws IOException {
        Bitmap b = picture(c, u);
        try { return reader.read(b, lang); } finally { b.recycle(); }
    }

    private static String google(Bitmap b, String lang) throws IOException {
        try (TextRecognizer r = client(lang)) {
            Text t = Tasks.await(r.process(InputImage.fromBitmap(b, 0)), 60, TimeUnit.SECONDS);
            List<List<String>> blocks = new ArrayList<>();
            for (Text.TextBlock k : t.getTextBlocks()) {
                List<String> lines = new ArrayList<>();
                for (Text.Line l : k.getLines()) lines.add(l.getText());
                blocks.add(lines);
            }
            return PageText.join(blocks, lang.equals("ja"));
        } catch (ExecutionException e) {
            Throwable w = e.getCause();
            if (w instanceof MlKitException && ((MlKitException) w).getErrorCode() == MlKitException.UNAVAILABLE) {
                prepare(App.get(), lang);
                throw new IOException("Google's text reader is still coming to the phone. It needs internet for that once. Try again in a minute.");
            }
            throw new IOException("The phone could not read the picture. Try another one; with the PC on, Glossa there reads it.", e);
        } catch (InterruptedException e) { throw new IOException("stopped"); }
        catch (java.util.concurrent.TimeoutException e) { throw new IOException("Reading the picture took too long."); }
        catch (RuntimeException e) { throw new IOException("Google's text reader does not work on this phone. With the PC on, Glossa there reads pictures.", e); }
    }

    /** A picture the right way up, at most about 2600 px on the long side. */
    static Bitmap picture(Context c, Uri u) throws IOException {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        try (InputStream in = c.getContentResolver().openInputStream(u)) { BitmapFactory.decodeStream(in, null, o); }
        int big = Math.max(o.outWidth, o.outHeight), k = 1;
        while (big / (k * 2) >= 2600) k *= 2;
        o = new BitmapFactory.Options();
        o.inSampleSize = k;
        Bitmap b;
        try (InputStream in = c.getContentResolver().openInputStream(u)) { b = BitmapFactory.decodeStream(in, null, o); }
        if (b == null) throw new IOException("That is not a picture");
        int rot = 0;
        try (InputStream in = c.getContentResolver().openInputStream(u)) {
            int ori = new ExifInterface(in).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1);
            rot = ori == 6 ? 90 : ori == 3 ? 180 : ori == 8 ? 270 : 0;
        } catch (IOException | RuntimeException ignored) { /* it does not say */ }
        if (rot == 0) return b;
        Matrix m = new Matrix();
        m.postRotate(rot);
        return Bitmap.createBitmap(b, 0, 0, b.getWidth(), b.getHeight(), m, true);
    }
}
