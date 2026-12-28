package com.batchmine.pocket;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.DoubleConsumer;

/** The picture for a card: one of five from the video line, or one of your own, from the phone's pictures or the camera (24 and 25 Dec 2026). */
final class FramePick {
    private FramePick() { }

    /** A video on the phone (a streamed one's card, and its picture, is made on the PC; a podcast has none). */
    static boolean offered(Cards.Request r) {
        if (!r.kind.equals("video") || r.video.isEmpty() || r.video.startsWith("http") || r.end <= r.start) return false;
        String f = r.videoName.isEmpty() ? r.video : r.videoName;
        return !f.matches("(?i).*\\.(mp3|m4a|opus|ogg|wav|aac|flac)") && !App.get().prefs().contains("vpod_" + r.videoName);
    }

    // ---------------------------------------------------------------- your own
    static boolean has(Cards.Request r) { return !r.photo.isEmpty() && new File(r.photo).isFile(); }

    /** Keeps B for a card; the file's path. Ones nobody asked for in months go. */
    static String keep(Bitmap b) throws IOException {
        File dir = App.get().dir("cardpics");
        File[] old = dir.listFiles();
        if (old != null) for (File f : old) if (System.currentTimeMillis() - f.lastModified() > 120L * 86400000L) f.delete();
        float s = Math.min(1f, 1000f / Math.max(b.getWidth(), b.getHeight()));
        Bitmap x = s < 1f ? Bitmap.createScaledBitmap(b, Math.max(1, Math.round(b.getWidth() * s)), Math.max(1, Math.round(b.getHeight() * s)), true) : b;
        File f = new File(dir, "p" + System.currentTimeMillis() + ".jpg");
        try (OutputStream o = new FileOutputStream(f)) { if (!x.compress(Bitmap.CompressFormat.JPEG, 85, o)) throw new IOException("the picture could not be kept"); }
        return f.getPath();
    }

    /** The two ways to a picture of your own; THEN gets its file. */
    static View own(Activity a, Cards.Request r, Runnable first, Consumer<String> then) {
        Consumer<Bitmap> take = b -> App.get().bg(() -> {
            String p;
            try { p = keep(b); } catch (IOException e) { App.get().post(() -> Ui.toast(a, "The picture could not be kept: " + e.getMessage())); return; }
            App.get().post(() -> {
                then.accept(p);
                if (!Cards.pictures(r.lang)) Ui.alert(a, "No place for a picture", "The cards of this language have no field for a picture yet. Choose one in Settings → Cards.");
            });
        });
        List<View> ways = new ArrayList<>();
        ways.add(Kit.tool(a, R.drawable.ic_mn_picture, "Your pictures", null, null, v -> { if (first != null) first.run(); PhotoPick.ask(a, false, take); }));
        ways.add(Kit.tool(a, R.drawable.ic_mn_camera, "Take a photo", null, null, v -> { if (first != null) first.run(); PhotoPick.ask(a, true, take); }));
        return Kit.tools(a, 2, ways);
    }

    /** Five moments from just after the start of the line to just before its end. */
    static double[] times(double from, double to) {
        double in = Math.min(0.15, (to - from) / 10), a = from + in, step = (to - in - a) / 4;
        return new double[]{a, a + step, a + 2 * step, a + 3 * step, a + 4 * step};
    }

    /** THEN gets the moment of the video that was chosen, OWN the file of a picture of yours ("": taken off again). */
    static void show(Activity a, Cards.Request r, double from, double to, double now, DoubleConsumer then, Consumer<String> own) {
        App app = App.get();
        LinearLayout l = Ui.col(a);
        l.setPadding(Ui.dp(a, 16), 0, Ui.dp(a, 16), Ui.dp(a, 16));
        Dialog[] s = new Dialog[1];
        Kit.add(l, own(a, r, () -> Ui.dismiss(s[0]), own));
        if (has(r)) {
            ImageView v = new ImageView(a);
            v.setImageBitmap(BitmapFactory.decodeFile(r.photo));
            v.setAdjustViewBounds(true);
            v.setMaxHeight(Ui.dp(a, 260));
            v.setContentDescription("Your picture, chosen");
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.topMargin = Ui.dp(a, 12);
            l.addView(v, lp);
            l.addView(Ui.flat(a, "Take it off the card", x -> { Ui.dismiss(s[0]); own.accept(""); }));
        }
        boolean film = offered(r);
        Dialog d = s[0] = Ui.sheet(a, "Picture for the card", Ui.scroll(a, l), film);
        if (!film) return;
        TextView wait = Ui.hint(a, "Taking the pictures…");
        l.addView(wait);
        Uri u = Uri.parse(r.video);
        double[] at = times(from, to);
        app.bg(() -> {
            int[] n = {0};
            MediaCut.frames(a, u, at, (t, b) -> {
                n[0]++;
                app.post(() -> {
                    if (!d.isShowing()) return;
                    ImageView v = new ImageView(a);
                    v.setImageBitmap(b);
                    v.setAdjustViewBounds(true);
                    v.setBackground(Ui.round(Ui.CARD, Ui.dp(a, 12)));
                    v.setClipToOutline(true);
                    v.setContentDescription("The picture at " + Ui.time(t) + (Math.abs(t - now) < 0.05 ? ", chosen" : ""));
                    v.setOnClickListener(x -> { Buzz.tick(x); own.accept(""); then.accept(t); Ui.dismiss(d); });
                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    lp.bottomMargin = Ui.dp(a, 10);
                    l.addView(v, lp);
                });
            });
            app.post(() -> { if (n[0] == 0) wait.setText("No picture can be taken from this video."); else wait.setVisibility(View.GONE); });
        });
    }
}
