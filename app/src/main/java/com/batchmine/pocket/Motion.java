package com.batchmine.pocket;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.animation.DecelerateInterpolator;
import android.widget.ImageView;

import java.util.HashMap;
import java.util.Map;

/** What moves (28 Dec 2026): a cover grows into its page, a ring fills up to where it is now, a goal that is reached gets a little confetti.
 *  Nothing moves when animations are switched off on the phone. */
final class Motion {
    private Motion() { }

    static boolean on() { return ValueAnimator.areAnimatorsEnabled(); }

    // ---------------------------------------------------------------- a cover grows into its page
    private static String touched = "";
    private static final Rect from = new Rect();
    private static long touchedAt;

    /** V is a picture of KEY: where it is tapped and the page that opens shows it too, it grows from the one to the other. */
    static <T extends View> T grows(T v, String key) { v.setTag(R.id.grows, key); return v; }

    /** The finger came down at X, Y of the screen. */
    static void touch(View page, float x, float y) {
        View v = under(page, (int) x, (int) y);
        touched = v == null ? "" : String.valueOf(v.getTag(R.id.grows));
        if (v == null) return;
        touchedAt = android.os.SystemClock.uptimeMillis();
        place(v, from);
    }

    private static void place(View v, Rect r) {
        int[] at = new int[2];
        v.getLocationOnScreen(at);
        r.set(at[0], at[1], at[0] + v.getWidth(), at[1] + v.getHeight());
    }

    private static View under(View v, int x, int y) {
        if (v == null || v.getVisibility() != View.VISIBLE) return null;
        Rect r = new Rect();
        place(v, r);
        if (!r.contains(x, y)) return null;
        if (v.getTag(R.id.grows) != null) return v;
        if (v instanceof ViewGroup) for (int i = ((ViewGroup) v).getChildCount() - 1; i >= 0; i--) { View f = under(((ViewGroup) v).getChildAt(i), x, y); if (f != null) return f; }
        // a finger on the words beside or under a picture: the only picture of that row or tile
        if (v.hasOnClickListeners()) return only(v);
        return null;
    }

    private static View only(View v) {
        if (v.getTag(R.id.grows) != null) return v;
        View f = null;
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) { View x = only(((ViewGroup) v).getChildAt(i)); if (x != null) { if (f != null) return null; f = x; } }
        return f;
    }

    private static View find(View v, String key) {
        if (key.equals(v.getTag(R.id.grows)) && v.getWidth() > 0) return v;
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) { View f = find(((ViewGroup) v).getChildAt(i), key); if (f != null) return f; }
        return null;
    }

    /** PAGE has just been put into WHOLE in place of another one. */
    static void enter(ViewGroup whole, View page) {
        if (!on()) return;
        String key = android.os.SystemClock.uptimeMillis() - touchedAt < 1500 ? touched : "";
        touched = "";
        page.setAlpha(0f);
        page.animate().alpha(1f).setDuration(200).start();
        if (key.isEmpty()) return;
        Rect start = new Rect(from);
        page.getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
            @Override public boolean onPreDraw() {
                ViewTreeObserver o = page.getViewTreeObserver();
                if (o.isAlive()) o.removeOnPreDrawListener(this);
                View to = find(page, key);
                if (to != null && !start.isEmpty()) grow(whole, to, start);
                return true;
            }
        });
    }

    private static void grow(ViewGroup whole, View to, Rect a) {
        Rect b = new Rect(), w = new Rect();
        place(to, b); place(whole, w);
        if (b.isEmpty() || !Rect.intersects(b, w) || Math.abs(b.width() - a.width()) < 4 && a.top == b.top) return;
        Bitmap pic;
        try {
            pic = Bitmap.createBitmap(b.width(), b.height(), Bitmap.Config.ARGB_8888);
            to.draw(new Canvas(pic));
        } catch (RuntimeException | OutOfMemoryError e) { return; }          // then it is simply there
        ImageView v = new ImageView(whole.getContext());
        v.setImageBitmap(pic);
        v.measure(View.MeasureSpec.makeMeasureSpec(b.width(), View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(b.height(), View.MeasureSpec.EXACTLY));
        v.layout(0, 0, b.width(), b.height());
        v.setPivotX(0); v.setPivotY(0);
        whole.getOverlay().add(v);
        to.setAlpha(0f);
        ValueAnimator m = ValueAnimator.ofFloat(0f, 1f).setDuration(260);
        m.setInterpolator(new DecelerateInterpolator(1.6f));
        ValueAnimator.AnimatorUpdateListener step = x -> {
            float f = (float) x.getAnimatedValue();
            v.setTranslationX(a.left + (b.left - a.left) * f - w.left);
            v.setTranslationY(a.top + (b.top - a.top) * f - w.top);
            v.setScaleX((a.width() + (b.width() - a.width()) * f) / b.width());
            v.setScaleY((a.height() + (b.height() - a.height()) * f) / b.height());
        };
        m.addUpdateListener(step);
        m.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(Animator x) { to.setAlpha(1f); whole.getOverlay().remove(v); }
        });
        m.start();
    }

    // ---------------------------------------------------------------- rings
    private static final Map<String, Float> SHOWN = new HashMap<>();             // how full each ring was when it was drawn last

    /** A ring that fills towards a goal, with the number inside. It moves only when it is fuller than the last time. */
    static final class Ring extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final int val, goal, on, track, text, small;
        private final String label, key;
        private final float to;
        private float now;

        /** SMALL: the colour of "of 10" under the number (0: only the number). */
        Ring(Context c, int val, int goal, String label, int on, int track, int text, int small) {
            super(c);
            this.val = val; this.goal = goal; this.label = label; this.on = on; this.track = track; this.text = text; this.small = small;
            to = goal > 0 ? Math.min(1f, val / (float) goal) : 0f;
            key = App.get().lang() + " " + label;
            now = to;
            setContentDescription(val + (goal > 0 ? " of " + goal : "") + " " + label);
        }

        @Override protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            float was = SHOWN.getOrDefault(key, 0f);
            SHOWN.put(key, to);
            if (on() && to > was) {
                now = was;
                ValueAnimator m = ValueAnimator.ofFloat(was, to).setDuration(700);
                m.setInterpolator(new DecelerateInterpolator(1.8f));
                m.addUpdateListener(x -> { now = (float) x.getAnimatedValue(); invalidate(); });
                m.start();
            }
            if (goal > 0 && val >= goal) cheer(this, "cheered " + key);
        }

        @Override protected void onDraw(Canvas c) {
            float s = Math.min(getWidth(), getHeight()), w = s * 0.085f, cx = getWidth() / 2f, cy = getHeight() / 2f, r = (s - w) / 2;
            RectF o = new RectF(cx - r, cy - r, cx + r, cy + r);
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(w); p.setStrokeCap(Paint.Cap.ROUND);
            p.setColor(track); c.drawArc(o, 0, 360, false, p);
            if (now > 0) { p.setColor(goal > 0 && val >= goal && on == Ui.ACCENT ? 0xFF3FB950 : on); c.drawArc(o, -90, 360 * now, false, p); }
            p.setStyle(Paint.Style.FILL); p.setTextAlign(Paint.Align.CENTER);
            boolean two = small != 0 && goal > 0;
            p.setColor(text); p.setTypeface(Ui.bold()); p.setTextSize(s * (two ? 0.24f : 0.32f));
            c.drawText(String.valueOf(val), cx, cy + s * (two ? 0.02f : 0.115f), p);
            if (!two) return;
            p.setColor(small); p.setTypeface(Ui.regular()); p.setTextSize(s * 0.125f);
            c.drawText("of " + goal, cx, cy + s * 0.19f, p);
        }
    }

    // ---------------------------------------------------------------- a goal is reached
    private static final int[] COLS = {0xFFF2C230, 0xFF4F8FF7, 0xFF3FAE73, 0xFFE85D8A, 0xFFFF8A3D};

    /** Once a day for each KEY: a tick under the finger and a little confetti from V. */
    private static void cheer(View v, String key) {
        String today = Stopwatch.day(System.currentTimeMillis());
        android.content.SharedPreferences sp = App.get().prefs();
        if (today.equals(sp.getString(key, "")) || !(v.getContext() instanceof Activity)) return;
        sp.edit().putString(key, today).apply();
        if (!on()) return;
        v.postDelayed(() -> {
            if (!v.isAttachedToWindow()) return;
            Buzz.tick(v);
            ViewGroup all = ((Activity) v.getContext()).findViewById(android.R.id.content);
            Rect a = new Rect(), b = new Rect();
            place(v, a); place(all, b);
            Confetti c = new Confetti(v.getContext(), a.exactCenterX() - b.left, a.exactCenterY() - b.top);
            all.addView(c, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            ValueAnimator m = ValueAnimator.ofFloat(0f, 1f).setDuration(1300);
            m.setInterpolator(null);
            m.addUpdateListener(x -> { c.t = (float) x.getAnimatedValue(); c.invalidate(); });
            m.addListener(new AnimatorListenerAdapter() { @Override public void onAnimationEnd(Animator x) { all.removeView(c); } });
            m.start();
        }, 600);
    }

    private static final class Confetti extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final float x, y;
        private float t;
        Confetti(Context c, float x, float y) { super(c); this.x = x; this.y = y; setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO); }

        private static float rnd(int i, int n) { double v = Math.sin(i * 12.9898 + n * 78.233) * 43758.5453; return (float) (v - Math.floor(v)); }

        @Override protected void onDraw(Canvas c) {
            float dp = Ui.dp(getContext(), 1), s = t * 1.3f;
            for (int i = 0; i < 44; i++) {
                double way = rnd(i, 1) * Math.PI * 2;
                float v = (90 + 190 * rnd(i, 2)) * dp, px = x + (float) Math.cos(way) * v * s * (1.4f - t * 0.6f), py = y + ((float) Math.sin(way) * v - 120 * dp) * s + 230 * dp * s * s;
                p.setColor(COLS[i % COLS.length]);
                p.setAlpha((int) (255 * Math.min(1f, (1 - t) * 2.5f)));
                c.save();
                c.translate(px, py);
                c.rotate(rnd(i, 3) * 360 + t * 540 * (rnd(i, 4) - 0.5f));
                c.drawRect(-3.5f * dp, -2 * dp, 3.5f * dp, 2 * dp, p);
                c.restore();
            }
        }
    }
}
