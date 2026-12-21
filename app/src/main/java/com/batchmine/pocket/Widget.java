package com.batchmine.pocket;

import android.app.Activity;
import android.app.Application;
import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Shader;
import android.os.Bundle;
import android.view.View;
import android.widget.RemoteViews;

import com.batchmine.pocket.core.Json;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Map;

/**
 * The home screen widget (21 Dec 2026): the book, video or podcast you left last, with how far you are (a tap goes on with it), today's
 * minutes, and Look up. It has the colours of the app's theme. Drawn again when a screen of the app is left, and every two hours.
 */
public final class Widget extends AppWidgetProvider {
    @Override public void onUpdate(Context c, AppWidgetManager m, int[] ids) {
        Ui.load(App.get());                                                   // the phone may have gone dark or light since
        PendingResult r = goAsync();                                          // (the title of a book is read from its file)
        App.get().bg(() -> { try { m.updateAppWidget(ids, views(App.get(), 0)); } finally { if (r != null) r.finish(); } });
    }

    @Override public void onAppWidgetOptionsChanged(Context c, AppWidgetManager m, int id, Bundle o) {
        App.get().bg(() -> m.updateAppWidget(id, views(App.get(), o.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 0))));
    }

    /** Draws the widgets again whenever a screen of the app is left. */
    static void watch(Application app) {
        app.registerActivityLifecycleCallbacks(new Application.ActivityLifecycleCallbacks() {
            @Override public void onActivityStopped(Activity a) { refresh(); }
            @Override public void onActivityCreated(Activity a, Bundle b) { }
            @Override public void onActivityStarted(Activity a) { }
            @Override public void onActivityResumed(Activity a) { }
            @Override public void onActivityPaused(Activity a) { }
            @Override public void onActivitySaveInstanceState(Activity a, Bundle b) { }
            @Override public void onActivityDestroyed(Activity a) { }
        });
    }

    static void refresh() {
        App app = App.get();
        AppWidgetManager m = AppWidgetManager.getInstance(app);
        if (m == null) return;
        int[] ids = m.getAppWidgetIds(new ComponentName(app, Widget.class));
        if (ids == null || ids.length == 0) return;
        app.bg(() -> { for (int id : ids) m.updateAppWidget(id, views(app, m.getAppWidgetOptions(id).getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 0))); });
    }

    /** What you left last. */
    static final class Last { String open = "", label = "", title = ""; float part; File pic; long at; boolean book; }

    static Last last(App app) {
        SharedPreferences sp = app.prefs();
        Last l = new Last();
        File[] fs = app.videoDir().listFiles((d, n) -> Player.isVideo(n));
        File video = null, book = null;
        if (fs != null) for (File f : fs) {
            long t = sp.getLong("vpost_" + f.getName(), 0);
            if (t > l.at && sp.getFloat("vpos_" + f.getName(), 0) >= 5 && !sp.getBoolean("vdone_" + f.getName(), false)) { l.at = t; video = f; }
        }
        File[] bs = app.dir("books").listFiles((d, n) -> n.endsWith(".json"));
        if (bs != null) for (File f : bs) {
            String id = f.getName().replaceAll("\\.json$", "");
            long t = sp.getLong("rt_" + id, 0);
            t *= t < 100000000000L ? 1000 : 1;                                // (rt_ may be seconds or milliseconds)
            if (t > l.at && sp.getInt("bshelf_" + id, 0) == 0) { l.at = t; book = f; }
        }
        if (book != null) {
            String id = book.getName().replaceAll("\\.json$", "");
            l.book = true;
            l.open = "b:" + id;
            l.part = sp.getFloat("rf_" + id, 0);
            l.label = "Continue reading · " + Math.round(l.part * 100) + "%";
            l.title = title(sp, id, book);
            l.pic = new File(app.dir("books"), id + ".jpg");
        } else if (video != null) {
            float at = sp.getFloat("vpos_" + video.getName(), 0), dur = sp.getFloat("vdur_" + video.getName(), 0);
            boolean pod = !sp.getString("vpod_" + video.getName(), "").isEmpty();
            l.open = "v:" + video.getName();
            l.part = dur > 30 ? at / dur : 0;
            l.label = (pod ? "Continue listening" : "Continue watching") + (dur > 30 ? " · " + Ui.time(Math.max(0, dur - at)) + " left" : "");
            l.title = com.batchmine.pocket.core.Shows.pretty(Player.videoName(video));
            l.pic = Thumbs.file(video);
        }
        return l;
    }

    /** A book's title: yours, else the one in its file (kept, as books can be megabytes). */
    private static String title(SharedPreferences sp, String id, File f) {
        String own = sp.getString("btitle_" + id, "");
        if (!own.isEmpty()) return own;
        String kept = sp.getString("wgt_" + id, "");
        if (!kept.isEmpty()) return kept;
        try {
            Map<String, Object> m = Json.obj(Json.parse(new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8)));
            kept = Json.str(m.get("title"), "");
        } catch (java.io.IOException | RuntimeException e) { return "Your book"; }
        if (!kept.isEmpty()) sp.edit().putString("wgt_" + id, kept).apply();
        return kept.isEmpty() ? "Your book" : kept;
    }

    /** MINH: the least height the launcher gives it (dp), 0 = not known. A low one leaves out the bottom line. */
    static RemoteViews views(App app, int minH) {
        RemoteViews v = new RemoteViews(app.getPackageName(), R.layout.widget);
        Last l = last(app);
        v.setInt(R.id.w_bg, "setColorFilter", Ui.CARD);
        v.setTextColor(R.id.w_label, Ui.DIM);
        v.setTextColor(R.id.w_title, Ui.TEXT);
        v.setTextColor(R.id.w_today, Ui.DIM);
        v.setTextColor(R.id.w_look, Ui.ACCENT);
        boolean none = l.open.isEmpty();
        v.setTextViewText(R.id.w_label, none ? "Glossa Pocket" : l.label);
        v.setTextViewText(R.id.w_title, none ? "Open a book or a video" : l.title);
        Bitmap pic = picture(l);
        v.setViewVisibility(R.id.w_pic, pic == null ? View.GONE : View.VISIBLE);
        if (pic != null) v.setImageViewBitmap(R.id.w_pic, pic);
        v.setViewVisibility(R.id.w_bar, l.part > 0 ? View.VISIBLE : View.GONE);
        if (l.part > 0) v.setImageViewBitmap(R.id.w_bar, bar(l.part));
        long now = System.currentTimeMillis();
        int read = Stopwatch.seconds(Stopwatch.day(now), "read") / 60, watch = Stopwatch.seconds(Stopwatch.day(now), "watch") / 60;
        v.setTextViewText(R.id.w_today, read + watch == 0 ? "Nothing yet today" : "Today " + (read > 0 ? read + " min read" : "") + (read > 0 && watch > 0 ? " · " : "") + (watch > 0 ? watch + " min watched" : ""));
        v.setViewVisibility(R.id.w_foot, minH > 0 && minH < 100 ? View.GONE : View.VISIBLE);
        v.setOnClickPendingIntent(R.id.w_root, tap(app, 31, none ? null : l.open));
        v.setOnClickPendingIntent(R.id.w_go, tap(app, 31, none ? null : l.open));
        v.setOnClickPendingIntent(R.id.w_look, tap(app, 32, "lookup"));
        return v;
    }

    private static PendingIntent tap(App app, int code, String open) {
        Intent i = new Intent(app, MainActivity.class).setAction(Intent.ACTION_MAIN).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        if (open != null) i.putExtra("open", open);
        return PendingIntent.getActivity(app, code, i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    /** The cover or the video's frame with round corners, small (a widget may carry little). */
    private static Bitmap picture(Last l) {
        if (l.pic == null || l.pic.length() < 200) return null;
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(l.pic.getPath(), o);
        if (o.outWidth <= 0 || o.outHeight <= 0) return null;
        o.inSampleSize = Math.max(1, Math.max(o.outWidth, o.outHeight) / 360);
        o.inJustDecodeBounds = false;
        Bitmap b = BitmapFactory.decodeFile(l.pic.getPath(), o);
        if (b == null) return null;
        float k = Math.min(1f, 240f / b.getHeight());
        int w = Math.max(1, Math.round(b.getWidth() * k)), h = Math.max(1, Math.round(b.getHeight() * k)), side = l.book ? w : Math.min(w, h);     // a video's frame is cut square: the title needs the room
        Bitmap out = Bitmap.createBitmap(side, h, Bitmap.Config.ARGB_8888);
        BitmapShader s = new BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
        android.graphics.Matrix m = new android.graphics.Matrix();
        m.setScale(k, k);
        m.postTranslate((side - w) / 2f, 0);
        s.setLocalMatrix(m);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        p.setShader(s);
        new Canvas(out).drawRoundRect(0, 0, side, h, 14, 14, p);
        return out;
    }

    private static Bitmap bar(float part) {
        Bitmap b = Bitmap.createBitmap(400, 8, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(Ui.mix(Ui.CARD, Ui.TEXT, 0.14f));
        c.drawRoundRect(0, 0, 400, 8, 4, 4, p);
        p.setColor(Ui.ACCENT);
        c.drawRoundRect(0, 0, Math.max(8, 400 * Math.min(1f, part)), 8, 4, 4, p);
        return b;
    }
}
