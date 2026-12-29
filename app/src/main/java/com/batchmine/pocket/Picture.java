package com.batchmine.pocket;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.widget.ImageView;

/** An ImageView that tells the colour of its picture, at once or when the picture has come (from the file, the PC or the web). */
final class Picture extends ImageView {
    private java.util.function.IntConsumer then;
    private Integer colour;

    Picture(Context c) { super(c); }

    void onColour(java.util.function.IntConsumer t) { then = t; if (colour != null) t.accept(colour); }

    @Override public void setImageDrawable(Drawable d) {
        super.setImageDrawable(d);
        Bitmap b = d instanceof Thumbs.Pic ? ((Thumbs.Pic) d).b : d instanceof BitmapDrawable ? ((BitmapDrawable) d).getBitmap() : null;
        if (b == null || b.isRecycled()) return;
        colour = Covers.tint(b);
        if (then != null) then.accept(colour);
    }

    /** The first one in V, or null. */
    static Picture in(android.view.View v) {
        if (v instanceof Picture) return (Picture) v;
        if (v instanceof android.view.ViewGroup) for (int i = 0; i < ((android.view.ViewGroup) v).getChildCount(); i++) { Picture p = in(((android.view.ViewGroup) v).getChildAt(i)); if (p != null) return p; }
        return null;
    }
}
