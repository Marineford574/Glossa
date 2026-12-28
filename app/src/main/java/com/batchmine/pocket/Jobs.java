package com.batchmine.pocket;

import android.app.Activity;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.IBinder;
import android.os.PowerManager;

import com.batchmine.pocket.core.Json;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Long work that goes on while you do something else, also with the screen off (21 Dec 2026): videos copied from the PC, and sound sent to be
 * transcribed, with a notification that shows how far it is. (Copying used to hold the screen with a dialog.)
 * Each kind of work has its own lane, so a transcription, or a wait for the PC, never holds up the copies (24 Dec 2026).
 */
public final class Jobs extends Service {
    interface Body { void run(Job j) throws IOException; }

    static final class Job {
        final String id, title;
        final int lane;
        private final Body body;
        volatile String state = "waiting";            // waiting, running, done, failed
        volatile String note = "", error = "";
        volatile int percent;
        volatile boolean cancelled;
        private volatile boolean paused;              // Android wants the phone back: it waits, and goes on the next time
        private volatile PowerManager.WakeLock awake;
        private volatile long awakeAt;

        /** The phone may not fall asleep over a long batch: Android ends the hold after some hours, so it is taken again as long as something moves. */
        private void stayAwake() {
            PowerManager.WakeLock w = awake;
            long now = android.os.SystemClock.elapsedRealtime();
            if (w == null || now - awakeAt < 3600000L) return;
            awakeAt = now;
            try { w.acquire(HOLD); } catch (RuntimeException ignored) { }
        }

        volatile Thread thread;                       // the one that works on it (woken when it is cancelled)

        Job(String id, String title, Body body) { this(id, title, COPY, body); }

        Job(String id, String title, int lane, Body body) { this.id = id; this.title = title; this.lane = lane; this.body = body; }

        private String kind = "";                     // set by keep(): how to make this job again after the app was closed
        private Map<String, Object> args;
        private int tries;

        /** This job is written down, and goes on by itself when the app was closed before it finished (KIND: see maker()). */
        Job keep(String kind, Map<String, Object> args) { this.kind = kind; this.args = args; return this; }

        /** Runs W, in which only the PC works: meanwhile another job of the lane may start. */
        <T> T aside(Work<T> w) throws IOException {
            boolean out;
            synchronized (Jobs.class) {
                out = thread != null && ASIDE[lane] < 3;
                if (out) { ASIDE[lane]++; BUSY[lane]--; }
            }
            if (!out) return w.run();
            work(lane);
            try { return w.run(); }
            finally { synchronized (Jobs.class) { ASIDE[lane]--; BUSY[lane]++; } }
        }

        boolean active() { return state.equals("waiting") || state.equals("running"); }

        void at(String note, double part) {
            stayAwake();
            int p = (int) Math.round(100 * Math.max(0, Math.min(1, part)));
            if (p == percent && note.equals(this.note)) return;
            percent = p; this.note = note;
            changed(false);
        }
    }

    private static final long HOLD = 5L * 3600 * 1000;

    interface Work<T> { T run() throws IOException; }

    /** Makes the body of a kept job from what was written down; null: it cannot go on any more. */
    interface Maker { Job make(Map<String, Object> args) throws IOException; }

    interface Listener { void jobs(boolean stateChanged); }

    /** COPY: files to the phone, two at a time. MAKE: heavy work of the phone itself (sound, dictionaries), one at a time.
     *  WAIT: the PC works on it and the phone only asks now and then, so several can wait side by side. */
    static final int COPY = 0, MAKE = 1, WAIT = 2;
    private static final int[] WIDE = {2, 1, 4};
    private static final int[] BUSY = new int[WIDE.length], ASIDE = new int[WIDE.length];
    private static final java.util.Set<String> AT = new java.util.HashSet<>();                    // the ids a thread is still in (also of a cancelled one that has not noticed yet)

    private static final Map<String, Job> ALL = new LinkedHashMap<>();
    private static final List<Listener> LISTEN = new ArrayList<>();
    private static final int ID = 72;
    private static final String CHANNEL = "jobs";
    private static Jobs service;

    static synchronized Job get(String id) { return ALL.get(id); }

    static synchronized List<Job> all() { return new ArrayList<>(ALL.values()); }

    static synchronized int active() { int n = 0; for (Job j : ALL.values()) if (j.active()) n++; return n; }

    static void listen(Listener l) { if (!LISTEN.contains(l)) LISTEN.add(l); }       // on the screen's thread

    static void unlisten(Listener l) { LISTEN.remove(l); }

    /** Puts a job in the queue (the same id waiting or running already: nothing happens; one that failed starts again). */
    static void add(Context c, Job j) {
        if (!put(j)) return;
        resting = false;
        write();
        Activity a = c instanceof Activity ? (Activity) c : null;             // (from Night there is no screen: its own job keeps the app awake, and Android allows no such notification)
        if (a != null && Build.VERSION.SDK_INT >= 33 && a.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED
                && !App.get().prefs().getBoolean("asked_notes", false)) {
            App.get().prefs().edit().putBoolean("asked_notes", true).apply();
            a.requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS}, 9);
        }
        if (a != null) try { a.startForegroundService(new Intent(a, Jobs.class)); } catch (RuntimeException ignored) { }     // refused: it works on as long as the app is open
        changed(true);
        work(j.lane);
    }

    private static synchronized boolean put(Job j) {
        Job was = ALL.get(j.id);
        if (was != null && was.active()) return false;
        ALL.remove(j.id);
        ALL.put(j.id, j);
        return true;
    }

    /** One that failed, once more (a copy goes on where it stopped). */
    static void again(Activity a, Job j) { add(a, new Job(j.id, j.title, j.lane, j.body).keep(j.kind, j.args)); }

    // ---------------------------------------------------------------- what goes on after the app was closed
    private static final Map<String, Maker> MAKERS = new LinkedHashMap<>();

    static synchronized void maker(String kind, Maker m) { MAKERS.put(kind, m); }

    private static File file() { return new File(App.get().getFilesDir(), "jobs.json"); }

    private static boolean restored;

    /** The jobs with keep() that are not finished, written down. */
    private static synchronized void write() {
        if (!restored) return;                                    // (what is written there has not been read yet)
        List<Object> out = new ArrayList<>();
        for (Job j : ALL.values()) {
            if (j.kind.isEmpty() || j.state.equals("done")) continue;
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("kind", j.kind); m.put("title", j.title); m.put("args", j.args); m.put("tries", (double) j.tries); m.put("id", j.id);
            if (j.state.equals("failed")) m.put("error", j.error);
            out.add(m);
        }
        try {
            if (out.isEmpty()) { Files.deleteIfExists(file().toPath()); return; }
            File tmp = new File(file().getPath() + ".tmp");
            Files.write(tmp.toPath(), Json.write(out).getBytes(StandardCharsets.UTF_8));
            Files.move(tmp.toPath(), file().toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) { android.util.Log.w("Glossa", "the jobs were not written down", e); }
    }

    /** As after a new start of the app. */
    static synchronized void forgetForTest() { ALL.clear(); restored = false; }

    /** Once, when the app opens: what was not finished goes on (over mobile data, and after three times, only when asked to). */
    static void restore(Context a) {
        List<Object> had;
        synchronized (Jobs.class) {
            if (restored) return;
            restored = true;
            try { had = Json.arr(Json.parse(new String(Files.readAllBytes(file().toPath()), StandardCharsets.UTF_8))); }
            catch (IOException | RuntimeException e) { return; }
        }
        List<Job> go = new ArrayList<>();
        boolean dear = PcPods.metered(a);
        for (Object o : had) {
            Map<String, Object> m = Json.obj(o);
            Maker mk = MAKERS.get(Json.str(m.get("kind"), ""));
            if (mk == null) continue;
            try {
                Job j = mk.make(Json.obj(m.get("args")));
                if (j == null) continue;
                j.tries = (int) Json.num(m.get("tries"), 0) + 1;
                String err = Json.str(m.get("error"), "");
                if (err.isEmpty() && j.tries > 3) err = "It was interrupted several times.";
                if (err.isEmpty() && dear) err = "It stopped when the app was closed, and you are on mobile data now.";
                if (err.isEmpty()) go.add(j);
                else { j.error = err; j.state = "failed"; put(j); }
            } catch (IOException | RuntimeException e) { android.util.Log.w("Glossa", "a job could not go on", e); }
        }
        for (Job j : go) add(a, j);
        write();
        changed(true);
    }

    /** What Night began stops for now, because Android wants its time back: it waits, and goes on where it was the next time. */
    static void rest() {
        synchronized (Jobs.class) { if (service != null) return; }      // you opened the app meanwhile: its own notification keeps the work going
        pause();
    }

    private static void pause() {
        synchronized (Jobs.class) {
            resting = true;
            for (Job j : ALL.values()) {
                j.tries = 0;                                      // (it was stopped on purpose, it did not break off)
                if (!j.state.equals("running")) continue;
                j.paused = j.cancelled = true;
                if (j.thread != null) j.thread.interrupt();
            }
        }
        write();
    }

    private static boolean resting;

    /** The app is in front again, or Night's next hour has come. */
    static void wake(Context c) {
        boolean some = false;
        synchronized (Jobs.class) {
            resting = false;
            for (Job j : ALL.values()) some |= j.active();
        }
        if (!some) return;
        if (c instanceof Activity) ((NotificationManager) c.getSystemService(NOTIFICATION_SERVICE)).cancel(ID + 1);
        if (c instanceof Activity && service == null) try { c.startForegroundService(new Intent(c, Jobs.class)); } catch (RuntimeException ignored) { }
        for (int lane = 0; lane < WIDE.length; lane++) work(lane);
    }

    static void cancel(String id) {
        Job j;
        synchronized (Jobs.class) {
            j = ALL.remove(id);
            if (j == null) return;
            j.cancelled = true;
            if (j.thread != null) j.thread.interrupt();
        }
        write();
        changed(true);
    }

    /** One more worker for this lane, unless enough are at it. A worker takes one waiting job after the other and goes when there is none. */
    private static synchronized void work(int lane) {
        if (BUSY[lane] >= WIDE[lane]) return;
        BUSY[lane]++;
        new Thread(() -> {
            App app = App.get();
            PowerManager.WakeLock wl = ((PowerManager) app.getSystemService(POWER_SERVICE)).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "glossa:jobs");
            android.net.wifi.WifiManager wm = (android.net.wifi.WifiManager) app.getSystemService(WIFI_SERVICE);
            @SuppressWarnings("deprecation") android.net.wifi.WifiManager.WifiLock wifi = wm == null ? null : wm.createWifiLock(android.net.wifi.WifiManager.WIFI_MODE_FULL_HIGH_PERF, "glossa:jobs");
            wl.setReferenceCounted(false);
            boolean gone = false;
            try {
                try { wl.acquire(HOLD); if (wifi != null) wifi.acquire(); } catch (RuntimeException ignored) { }     // (no permission for it: it goes on while the phone is awake)
                while (true) {
                    Job j = null;
                    synchronized (Jobs.class) {
                        if (!resting) for (Job x : ALL.values()) if (x.lane == lane && x.state.equals("waiting") && !AT.contains(x.id)) { j = x; break; }
                        if (j == null || BUSY[lane] > WIDE[lane]) { BUSY[lane]--; gone = true; break; }
                        j.state = "running";
                        j.thread = Thread.currentThread();
                        AT.add(j.id);
                    }
                    changed(true);
                    j.awake = wl;
                    j.stayAwake();
                    String err = "";
                    try { j.body.run(j); }
                    catch (IOException e) { err = MainActivity.explain(e); }
                    catch (OutOfMemoryError e) { err = "The phone ran out of memory"; }
                    catch (RuntimeException e) { err = MainActivity.explain(e); if (!j.cancelled) app.report("A job stopped: " + j.title, e); }
                    synchronized (Jobs.class) {
                        j.thread = null;
                        j.awake = null;
                        AT.remove(j.id);
                        Thread.interrupted();                       // a cancel that came late must not stop the next job
                        boolean later = j.paused && !err.isEmpty();
                        if (j.paused) { j.paused = false; j.cancelled = false; }
                        if (later) err = "";
                        j.error = err;
                        j.state = later ? "waiting" : err.isEmpty() ? "done" : "failed";
                    }
                    write();
                    if (j.lane == WAIT && j.state.equals("done") && !j.cancelled) Ready.job(j);
                    if (!err.isEmpty() && !j.cancelled) { String t = j.title + ": " + err; app.post(() -> Ui.toast(app, t.length() > 200 ? t.substring(0, 200) + "…" : t)); }     // (Watch shows it too, with "Try again")
                    changed(true);
                }
            } finally {
                if (!gone) synchronized (Jobs.class) { BUSY[lane]--; }
                try { if (wl.isHeld()) wl.release(); if (wifi != null && wifi.isHeld()) wifi.release(); } catch (RuntimeException ignored) { }
                changed(true);
            }
        }, "glossa-jobs-" + lane).start();
    }

    /** The one to show: the copy or transcription that is furthest along (a wait for the PC only when nothing else goes on). */
    static synchronized Job shown() {
        Job best = null;
        for (Job j : ALL.values()) {
            if (!j.state.equals("running")) continue;
            if (best == null || (best.lane == WAIT) != (j.lane == WAIT) ? best == null || best.lane == WAIT : j.percent > best.percent) best = j;
        }
        return best;
    }

    private static volatile long told;

    private static void changed(boolean state) {
        long now = System.currentTimeMillis();
        if (!state && now - told < 400) return;
        told = now;
        App.get().ui.post(() -> {
            for (Listener l : new ArrayList<>(LISTEN)) l.jobs(state);
            Jobs s = service;
            if (s != null) s.draw();
        });
    }

    // ---------------------------------------------------------------- the service: the notification that keeps it going
    @Override public IBinder onBind(Intent i) { return null; }

    @Override public int onStartCommand(Intent i, int flags, int startId) {
        service = this;
        if (i != null && "stop".equals(i.getAction())) for (Job j : all()) if (j.active()) cancel(j.id);
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        nm.createNotificationChannel(new NotificationChannel(CHANNEL, "Copying and transcribing", NotificationManager.IMPORTANCE_LOW));
        try {
            if (Build.VERSION.SDK_INT >= 29) startForeground(ID, note(), android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
            else startForeground(ID, note());
        } catch (RuntimeException e) { stopSelf(); return START_NOT_STICKY; }
        draw();
        return START_NOT_STICKY;
    }

    private Notification note() {
        Job run = shown();
        int more = active() - (run == null ? 0 : 1);
        Intent open = new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        Notification.Builder b = new Notification.Builder(this, CHANNEL).setSmallIcon(R.drawable.ic_pl_play).setOngoing(true).setOnlyAlertOnce(true)
                .setContentTitle(run == null ? "Glossa Pocket" : run.title)
                .setContentText(run == null ? "Getting ready" : run.note + (more > 0 ? " · " + more + " more" : ""))
                .setContentIntent(PendingIntent.getActivity(this, 21, open, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT))
                .addAction(new Notification.Action.Builder(null, "Stop", PendingIntent.getService(this, 22, new Intent(this, Jobs.class).setAction("stop"), PendingIntent.FLAG_IMMUTABLE)).build());
        if (run != null) b.setProgress(100, run.percent, run.percent == 0);
        return b.build();
    }

    /** From Android 15 on an app may work like this for six hours a day; then it has a few seconds to stop, or it is closed. What is not finished waits:
     *  Night goes on with it a little at a time, and all of it goes on when you open the app (the six hours begin anew then). */
    public void onTimeout(int startId, int type) {
        synchronized (Jobs.class) { if (service == this) service = null; }
        pause();
        int left = active();
        stopForeground(STOP_FOREGROUND_REMOVE);
        stopSelf();
        if (left == 0) return;
        Night.carryOn(this);
        Intent open = new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        ((NotificationManager) getSystemService(NOTIFICATION_SERVICE)).notify(ID + 1, new Notification.Builder(this, CHANNEL).setSmallIcon(R.drawable.ic_pl_play).setAutoCancel(true)
                .setContentTitle(left == 1 ? "One copy is paused" : left + " copies are paused")
                .setContentText("Android stops an app after six hours. Tap to go on now.")
                .setStyle(new Notification.BigTextStyle().bigText("Android stops an app after six hours of work in the background. They go on by themselves on Wi-Fi, a little at a time. Tap to go on with all of it now."))
                .setContentIntent(PendingIntent.getActivity(this, 21, open, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT)).build());
        changed(true);
    }

    private void draw() {
        if (active() == 0) { stopForeground(STOP_FOREGROUND_REMOVE); stopSelf(); return; }
        ((NotificationManager) getSystemService(NOTIFICATION_SERVICE)).notify(ID, note());
    }

    @Override public void onDestroy() { if (service == this) service = null; super.onDestroy(); }
}
