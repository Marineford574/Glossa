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

    // ---------------------------------------------------------------- on the TV (Tv): the phone's own picture rests, the buttons go to the TV
    private boolean away;
    private android.widget.TextView sign;

    boolean onTv() { return away && Tv.now != null; }

    /** It was there, but the TV has gone. */
    boolean wasOnTv() { return away && Tv.now == null; }

    /** The picture goes to the TV; TAP on the sign that says so. */
    void toTv(Runnable tap) {
        away = true;
        exo.pause(); exo.rest();
        removeCallbacks(showWait); wait.setVisibility(View.GONE);
        if (sign == null) {
            sign = Ui.text(getContext(), "", 15, 0xFFEEEEEE);
            sign.setGravity(Gravity.CENTER);
            sign.setPadding(Ui.dp(getContext(), 18), Ui.dp(getContext(), 14), Ui.dp(getContext(), 18), Ui.dp(getContext(), 14));
            sign.setCompoundDrawablePadding(Ui.dp(getContext(), 8));
            android.graphics.drawable.Drawable d = getContext().getDrawable(R.drawable.ic_pl_tv).mutate();
            d.setTint(0xFFEEEEEE);
            sign.setCompoundDrawablesWithIntrinsicBounds(null, d, null, null);
            addView(sign, new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        }
        picture.setVisibility(View.INVISIBLE);
        setBackgroundColor(0xFF000000);
        sign.setText("Playing on " + (Tv.now == null ? "the TV" : Tv.now.name()));
        sign.setOnClickListener(v -> tap.run());
        sign.setVisibility(View.VISIBLE);
    }

    /** Back on the phone, paused at AT. */
    void fromTv(int at) {
        away = false;
        if (sign != null) sign.setVisibility(View.GONE);
        picture.setVisibility(View.VISIBLE);
        exo.pause(); exo.wake(); exo.seekTo(at);
    }

    void speed(float s) { exo.speed(s); if (onTv()) Tv.now.speed(s); }

    void open(Uri u, int at, String lang, int chosen) { exo.open(u, at, lang, chosen); }

    void start() { if (onTv()) Tv.now.play(); else exo.start(); }

    void pause() { if (onTv()) Tv.now.pause(); else exo.pause(); }

    boolean isPlaying() { return onTv() ? Tv.now.plays() : exo.plays(); }

    void seekTo(int ms) { if (onTv()) Tv.now.seek(ms); else exo.seekTo(ms); }

    int getCurrentPosition() { return onTv() ? Tv.now.at() : exo.at(); }

    int getDuration() { return onTv() && Tv.now.length() > 0 ? Tv.now.length() : exo.length(); }

    void release() { removeCallbacks(showWait); exo.release(); }
}
