package com.batchmine.pocket;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;

import java.io.File;

/** The covers of the books: the book's own picture, or a drawn one with its title and author (as the PC's library draws it). Pictures are read in the
 *  background and kept in memory, so a page of many books opens at once. */
final class Covers {
    private Covers() { }

    private static final android.util.LruCache<String, Bitmap> MEM = new android.util.LruCache<String, Bitmap>(24 * 1024) {
        @Override protected int sizeOf(String k, Bitmap b) { return Math.max(1, b.getByteCount() / 1024); }
    };

    /** The picture kept next to the book, or the PC's. */
    static File file(String id) {
        File own = OwnCover.file("book:" + id);
        if (own.length() > 200) return own;
        File f = new File(App.get().dir("books"), id + ".jpg");
        return f.length() > 200 || !id.startsWith("pc") ? f : PcPics.file(App.get(), "book:" + id.substring(2));
    }

    /** The cover of a book, wDp wide (0: as wide as its place, one and a half times as high). ID "pc<key>": from the PC when it is not here. */
    static Cover of(Context c, String id, String title, String author, int wDp, int hDp) {
        String own = OwnCover.colour("book:" + id);
        Cover v = Motion.grows(new Cover(c, title, author, wDp <= 0, own.isEmpty() ? book(id, title) : Color.parseColor(own)), "book:" + id);
        v.setLayoutParams(new LinearLayout.LayoutParams(wDp <= 0 ? ViewGroup.LayoutParams.MATCH_PARENT : Ui.dp(c, wDp), wDp <= 0 ? ViewGroup.LayoutParams.WRAP_CONTENT : Ui.dp(c, hDp)));
        if (!own.isEmpty()) return v;                                             // a drawn one, in the colour you chose
        File f = OwnCover.has("book:" + id) ? OwnCover.file("book:" + id) : new File(App.get().dir("books"), id + ".jpg");
        if (f.length() > 200) {
            String key = f.getPath() + f.lastModified();
            Bitmap b = MEM.get(key);
            v.pic.setTag(key);
            if (b != null) { v.show(b); return v; }
            App app = App.get();
            app.bg(() -> {
                BitmapFactory.Options o = new BitmapFactory.Options();
                o.inJustDecodeBounds = true;
                BitmapFactory.decodeFile(f.getPath(), o);
                o.inSampleSize = Math.max(1, Integer.highestOneBit(Math.max(1, o.outWidth / 400)));
                o.inJustDecodeBounds = false;
                Bitmap got = BitmapFactory.decodeFile(f.getPath(), o);
                if (got == null) return;
                MEM.put(key, got);
                app.post(() -> { if (key.equals(v.pic.getTag())) v.show(got); });
            });
        } else if (id.startsWith("pc")) PcPics.into(v.pic, "book:" + id.substring(2));
        return v;
    }

    /** The colour a page takes from a cover: the average of its picture, or the colour of the drawn one. */
    static int tint(Bitmap b) {
        Bitmap s = Bitmap.createScaledBitmap(b, 8, 8, true);
        int r = 0, g = 0, bl = 0;
        for (int i = 0; i < 64; i++) { int c = s.getPixel(i % 8, i / 8); r += Color.red(c); g += Color.green(c); bl += Color.blue(c); }
        if (s != b) s.recycle();
        return Color.rgb(r / 64, g / 64, bl / 64);
    }

    /** The colour of a drawn cover: always the same one for a title, dark enough for light letters in every theme. */
    static int hue(String title) {
        int h = Math.floorMod((title == null ? "" : title).hashCode() * 31, 360);
        return Color.HSVToColor(new float[]{h, 0.42f, 0.42f});
    }

    /** The colour of a book's drawn cover: its own for each book, because nine poets have a book called "Gedichte"; a little deeper than the videos'. */
    static int book(String id, String title) {
        int h = Math.floorMod(((id == null || id.isEmpty() || id.equals("none") ? "" : id) + title).hashCode() * 31, 360);
        return Color.HSVToColor(new float[]{h, 0.50f, 0.36f});
    }

    static final class Cover extends FrameLayout {
        final ImageView pic;
        private final boolean wide;
        private final int own;
        private int tint;
        private java.util.function.IntConsumer tinted;

        Cover(Context c, String title, String author, boolean wide, int colour) {
            super(c);
            this.wide = wide;
            own = colour;
            tint = own;
            addView(new Drawn(c, title, author, own), new LayoutParams(-1, -1));
            pic = new ImageView(c);
            pic.setScaleType(ImageView.ScaleType.CENTER_CROP);
            addView(pic, new LayoutParams(-1, -1));
            setBackground(Ui.round(own, Ui.dp(c, 8)));
            setClipToOutline(true);
            setContentDescription(title);
        }

        void show(Bitmap b) {
            pic.setImageBitmap(b);
            tint = Covers.tint(b);
            if (tinted != null) tinted.accept(tint);
        }

        /** Tells THEN the cover's colour, now and again when its picture came. */
        void onTint(java.util.function.IntConsumer then) { tinted = then; then.accept(tint); }

        @Override protected void onMeasure(int w, int h) {
            if (!wide) { super.onMeasure(w, h); return; }
            super.onMeasure(w, MeasureSpec.makeMeasureSpec(MeasureSpec.getSize(w) * 3 / 2, MeasureSpec.EXACTLY));
        }
    }

    /** A cover for a book without a picture: its colour, a spine, the title as large as its longest word lets it be, the author at the foot. */
    private static final class Drawn extends View {
        private final String title, author;
        private final int color;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final TextPaint tp = new TextPaint(Paint.ANTI_ALIAS_FLAG);

        Drawn(Context c, String title, String author, int color) {
            super(c);
            this.title = title == null || title.trim().isEmpty() ? "?" : title.trim();
            this.author = author == null ? "" : author.trim();
            this.color = color;
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight();
            if (w < 2 || h < 2) return;
            p.setShader(new LinearGradient(0, 0, w, h, Ui.mix(color, 0xFFFFFFFF, 0.06f), Ui.mix(color, 0xFF000000, 0.38f), Shader.TileMode.CLAMP));
            c.drawRect(0, 0, w, h, p);
            p.setShader(null);
            p.setColor(0x38000000);
            c.drawRect(0, 0, w * 0.055f, h, p);
            p.setColor(0x26FFFFFF);
            c.drawRect(w * 0.055f, 0, w * 0.055f + Math.max(1, w * 0.008f), h, p);
            tp.setTypeface(Typeface.create(Typeface.SERIF, Typeface.BOLD));
            tp.setColor(0xFFF6F0E4);
            float left = w * 0.13f, room = w * 0.79f;
            if (w < Ui.dp(getContext(), 60)) {                                   // too small for words: its first letters
                String in = MainActivity.initialsOf(title);
                tp.setTextSize(w * 0.42f);
                tp.setTextAlign(Paint.Align.CENTER);
                c.drawText(in.length() > 2 ? in.substring(0, 2) : in, w * 0.53f, h * 0.5f + w * 0.15f, tp);
                return;
            }
            tp.setTextAlign(Paint.Align.LEFT);
            float size = w * 0.17f;
            StaticLayout l;
            while (true) {
                tp.setTextSize(size);
                float word = 0;
                for (String x : title.split("\\s+")) word = Math.max(word, tp.measureText(x));
                l = StaticLayout.Builder.obtain(title, 0, title.length(), tp, (int) room).setAlignment(Layout.Alignment.ALIGN_NORMAL).setLineSpacing(0, 1.02f)
                        .setMaxLines(6).setEllipsize(android.text.TextUtils.TruncateAt.END).build();
                if (word <= room && l.getHeight() <= h * 0.62f || size < w * 0.075f) break;
                size *= 0.93f;
            }
            c.save();
            c.translate(left, h * 0.09f);
            l.draw(c);
            c.restore();
            if (author.isEmpty()) return;
            tp.setTypeface(Typeface.create(Typeface.SERIF, Typeface.NORMAL));
            tp.setTextSize(Math.max(w * 0.078f, Ui.dp(getContext(), 8)));
            tp.setColor(0xCCF6F0E4);
            int n = tp.breakText(author, true, room, null);
            c.drawText(n >= author.length() ? author : author.substring(0, Math.max(1, n - 1)).trim() + "…", left, h * 0.93f, tp);
        }
    }
}
