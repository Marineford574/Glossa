package com.batchmine.pocket;

import android.content.Context;
import android.net.Uri;
import android.view.Gravity;
import android.view.SurfaceView;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ProgressBar;

/** The picture of a video (24 Dec 2026): it fills its place as far as its shape allows, the rest stays black. The engine is Exo. */
final class Film extends FrameLayout {
    final Exo exo;
    private final SurfaceView picture;
    private final ProgressBar wait;
    private float shape;                                     // width by height; 0: not known (or there is no picture)
    private final Runnable showWait;

    Film(Context c) {
        super(c);
        picture = new SurfaceView(c);
        addView(picture, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.CENTER));
        wait = new ProgressBar(c);
        wait.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(0xFFFFFFFF));
        wait.setContentDescription("Loading");
        wait.setVisibility(View.GONE);
        addView(wait, new LayoutParams(Ui.dp(c, 44), Ui.dp(c, 44), Gravity.CENTER));
        showWait = () -> wait.setVisibility(View.VISIBLE);
        exo = new Exo(c, false);
        exo.show(picture);
        exo.onSize = s -> { if (s.width > 0 && s.height > 0) { shape = s.width * s.pixelWidthHeightRatio / s.height; requestLayout(); } };
        exo.onWait = w -> {                                  // a jump inside a file takes a moment too: only a real wait shows
            removeCallbacks(showWait);
            if (w) postDelayed(showWait, 700); else wait.setVisibility(View.GONE);
        };
    }

    @Override protected void onMeasure(int ws, int hs) {
        int w = MeasureSpec.getSize(ws), h = MeasureSpec.getSize(hs);
        if (shape > 0 && w > 0 && h > 0) {
            LayoutParams lp = (LayoutParams) picture.getLayoutParams();
            boolean wide = shape * h > w;                    // as wide as the place, or as high
            lp.width = wide ? w : Math.round(h * shape);
            lp.height = wide ? Math.round(w / shape) : h;
        }
        super.onMeasure(ws, hs);
    }

    void open(Uri u, int at, String lang, int chosen) { exo.open(u, at, lang, chosen); }

    void start() { exo.start(); }

    void pause() { exo.pause(); }

    boolean isPlaying() { return exo.plays(); }

    void seekTo(int ms) { exo.seekTo(ms); }

    int getCurrentPosition() { return exo.at(); }

    int getDuration() { return exo.length(); }

    void release() { removeCallbacks(showWait); exo.release(); }
}
