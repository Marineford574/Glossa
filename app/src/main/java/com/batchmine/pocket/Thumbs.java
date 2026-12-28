package com.batchmine.pocket;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.media.MediaMetadataRetriever;
import android.widget.ImageView;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Pictures for the video lists, like the PC's posters: one frame of the video (a quarter of the way in, so not the black
 * start), cut once in the background and kept as a small JPEG in the app's "thumbs" folder.
 */
final class Thumbs {
    private Thumbs() { }

    private static final ConcurrentHashMap<String, Bitmap> MEM = new ConcurrentHashMap<>();
    private static final java.util.Set<String> BAD = java.util.Collections.newSetFromMap(new ConcurrentHashMap<>());   // videos with no readable frame: not tried again this run

    static File file(File video) { return new File(App.get().dir("thumbs"), video.getName().replaceAll("[^\\w.-]+", "_") + ".jpg"); }

    /** Puts the video's picture into VIEW when it is there (at once if already cut, else after cutting it in the background). */
    static void into(ImageView view, File video) {
        String key = video.getName();
        view.setTag(key);
        Bitmap m = MEM.get(key);
        if (m != null) { view.setImageDrawable(new Pic(m)); return; }
        view.setImageDrawable(null);
        if (BAD.contains(key)) return;
        App app = App.get();
        app.bg(() -> {
            Bitmap b = load(video);
            if (b == null) { BAD.add(key); return; }
            MEM.put(key, b);
            app.post(() -> { if (key.equals(view.getTag())) view.setImageDrawable(new Pic(b)); });
        });
    }

    /** The same picture for a large place: cut again, as wide as the screen, and kept beside the small one. */
    static void large(ImageView view, File video) {
        into(view, video);                                         // the small one stands there meanwhile
        String key = video.getName(), big = key + " large";
        Bitmap m = MEM.get(big);
        if (m != null) { view.setImageDrawable(new Pic(m)); return; }
        if (BAD.contains(big)) return;
        App app = App.get();
        app.bg(() -> {
            Bitmap b = load(video, new File(app.dir("thumbs"), "large_" + file(video).getName()), 1080);
            if (b == null) { BAD.add(big); return; }
            if (MEM.keySet().stream().filter(k -> k.endsWith(" large")).count() > 3) MEM.keySet().removeIf(k -> k.endsWith(" large"));      // a few at a time: they are large in memory too
            MEM.put(big, b);
            app.post(() -> { if (key.equals(view.getTag())) { view.setTag(big); view.setImageDrawable(new Pic(b)); } });
        });
    }

    private static Bitmap load(File video) { return load(video, file(video), 360); }

    private static Bitmap load(File video, File f, int w) {
        if (f.isFile() && f.length() > 0) {
            Bitmap b = BitmapFactory.decodeFile(f.getPath());
            if (b != null) return b;
        }
        if (Stream.isStream(video)) return null;                  // on the PC: not read over the network for a picture
        MediaMetadataRetriever r = new MediaMetadataRetriever();
        try {
            r.setDataSource(App.get(), Player.videoUri(video));
            String d = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
            long us = 0;
            try { us = Long.parseLong(d) * 250; } catch (RuntimeException ignored) { }          // a quarter of the way in (ms -> us)
            Bitmap b = r.getFrameAtTime(Math.min(us, 600_000_000L), MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
            if (b == null) return null;
            int h = Math.max(1, b.getHeight() * w / Math.max(1, b.getWidth()));
            Bitmap s = Bitmap.createScaledBitmap(b, w, h, true);
            if (s != b) b.recycle();
            try (FileOutputStream o = new FileOutputStream(f)) { s.compress(Bitmap.CompressFormat.JPEG, 80, o); } catch (IOException ignored) { }
            return s;
        } catch (RuntimeException e) {                         // no access to the video any more, or a format the phone cannot read
            return null;
        } finally {
            try { r.release(); } catch (Exception ignored) { }
        }
    }

    /** A tile for a video: a picture area (16:9) with its fallback colour and, when started, a thin bar of how far you are. */
    static android.widget.FrameLayout tile(android.content.Context c, File video, String fallback, float progress) {
        android.widget.FrameLayout fl = frame(c, fallback, progress);
        into((ImageView) fl.getChildAt(1), video);
        return fl;
    }

    /** The tile without its picture: the ImageView to fill is its second child. */
    static android.widget.FrameLayout frame(android.content.Context c, String fallback, float progress) {
        android.widget.FrameLayout fl = new android.widget.FrameLayout(c);
        int own = Covers.hue(fallback);
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.TL_BR, new int[]{Ui.mix(own, 0xFFFFFFFF, 0.08f), Ui.mix(own, 0xFF000000, 0.45f)});
        g.setCornerRadius(Ui.dp(c, Ui.RS));
        fl.setBackground(g);
        fl.setClipToOutline(true);
        fl.setOutlineProvider(new android.view.ViewOutlineProvider() {
            @Override public void getOutline(android.view.View v, android.graphics.Outline o) { o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), Ui.dp(c, Ui.RS)); }
        });
        ImageView iv = new ImageView(c);
        iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
        fl.addView(iv, new android.widget.FrameLayout.LayoutParams(-1, -1));
        java.util.regex.Matcher ep = java.util.regex.Pattern.compile("Ep \\d+").matcher(fallback);          // no picture: "Ep 3", or the first letters of the name
        android.widget.TextView ini = Ui.text(c, ep.find() ? ep.group() : MainActivity.initialsOf(fallback), 19, 0xE6FFFFFF);
        ini.setTypeface(Ui.bold());
        ini.setGravity(android.view.Gravity.CENTER);
        fl.addView(ini, 0, new android.widget.FrameLayout.LayoutParams(-1, -1));
        if (progress > 0.01f) {
            android.view.View bar = new android.view.View(c);
            bar.setBackgroundColor(Ui.ACCENT);
            android.view.View track = new android.view.View(c);
            track.setBackgroundColor(0x99000000);
            fl.addView(track, new android.widget.FrameLayout.LayoutParams(-1, Ui.dp(c, 4), android.view.Gravity.BOTTOM));
            fl.addView(bar, new android.widget.FrameLayout.LayoutParams(1, Ui.dp(c, 4), android.view.Gravity.BOTTOM | android.view.Gravity.START));
            fl.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, orr, ob) -> {
                android.widget.FrameLayout.LayoutParams lp = (android.widget.FrameLayout.LayoutParams) bar.getLayoutParams();
                int w = (int) ((r - l) * Math.min(1f, progress));
                if (lp.width != w) { lp.width = Math.max(1, w); bar.setLayoutParams(lp); }
            });
        }
        return fl;
    }

    /** A picture that fits itself to its place. A poster in a wide place is not cut to its middle: all of it stands on a soft, dark copy of itself. */
    static final class Pic extends android.graphics.drawable.Drawable {
        private final Bitmap b;
        private Bitmap soft;
        private final android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG | android.graphics.Paint.ANTI_ALIAS_FLAG);

        Pic(Bitmap b) { this.b = b; }

        @Override public void draw(android.graphics.Canvas c) {
            android.graphics.Rect r = getBounds();
            if (r.isEmpty()) return;
            boolean poster = b.getHeight() > b.getWidth() * 1.1f && r.width() > r.height() * 1.1f;
            if (!poster) { fill(c, b, r); return; }
            if (soft == null) soft = Bitmap.createScaledBitmap(b, 10, Math.max(1, 10 * b.getHeight() / b.getWidth()), true);
            fill(c, soft, r);
            c.save();
            c.clipRect(r);
            c.drawColor(0x66000000);
            c.restore();
            float w = r.height() * (float) b.getWidth() / b.getHeight();
            c.drawBitmap(b, null, new android.graphics.RectF(r.exactCenterX() - w / 2, r.top, r.exactCenterX() + w / 2, r.bottom), p);
        }

        /** The whole place is filled; what is too much is cut off, more of it below than above (faces are above the middle). */
        private void fill(android.graphics.Canvas c, Bitmap x, android.graphics.Rect r) {
            float k = Math.max(r.width() / (float) x.getWidth(), r.height() / (float) x.getHeight()), w = r.width() / k, h = r.height() / k;
            float left = (x.getWidth() - w) / 2, top = (x.getHeight() - h) * (x.getHeight() > x.getWidth() ? 0.3f : 0.5f);
            c.drawBitmap(x, new android.graphics.Rect(Math.round(left), Math.round(top), Math.round(left + w), Math.round(top + h)), r, p);
        }

        @Override public void setAlpha(int a) { p.setAlpha(a); }
        @Override public void setColorFilter(android.graphics.ColorFilter f) { p.setColorFilter(f); }
        @Override public int getOpacity() { return android.graphics.PixelFormat.TRANSLUCENT; }
    }
}
