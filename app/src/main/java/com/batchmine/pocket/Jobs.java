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

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Long work that goes on while you do something else, also with the screen off (21 Dec 2026): videos copied from the PC, and sound sent to be
 * transcribed. One after the other, with a notification that shows how far it is. (Copying used to hold the screen with a dialog.)
 */
public final class Jobs extends Service {
    interface Body { void run(Job j) throws IOException; }

    static final class Job {
        final String id, title;
        private final Body body;
        volatile String state = "waiting";            // waiting, running, done, failed
        volatile String note = "", error = "";
        volatile int percent;
        volatile boolean cancelled;
        volatile Thread thread;                       // the one that works on it (woken when it is cancelled)

        Job(String id, String title, Body body) { this.id = id; this.title = title; this.body = body; }

        boolean active() { return state.equals("waiting") || state.equals("running"); }

        void at(String note, double part) {
            int p = (int) Math.round(100 * Math.max(0, Math.min(1, part)));
            if (p == percent && note.equals(this.note)) return;
            percent = p; this.note = note;
            changed(false);
        }
    }

    interface Listener { void jobs(boolean stateChanged); }

    private static final Map<String, Job> ALL = new LinkedHashMap<>();
    private static final List<Listener> LISTEN = new ArrayList<>();
    private static final int ID = 72;
    private static final String CHANNEL = "jobs";
    private static boolean working;
    private static Jobs service;

    static synchronized Job get(String id) { return ALL.get(id); }

    static synchronized List<Job> all() { return new ArrayList<>(ALL.values()); }

    static synchronized int active() { int n = 0; for (Job j : ALL.values()) if (j.active()) n++; return n; }

    static void listen(Listener l) { if (!LISTEN.contains(l)) LISTEN.add(l); }       // on the screen's thread

    static void unlisten(Listener l) { LISTEN.remove(l); }

    /** Puts a job in the queue (the same id waiting or running already: nothing happens; one that failed starts again). */
    static void add(Activity a, Job j) {
        synchronized (Jobs.class) {
            Job was = ALL.get(j.id);
            if (was != null && was.active()) return;
            ALL.remove(j.id);
            ALL.put(j.id, j);
        }
        if (Build.VERSION.SDK_INT >= 33 && a.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED
                && !App.get().prefs().getBoolean("asked_notes", false)) {
            App.get().prefs().edit().putBoolean("asked_notes", true).apply();
            a.requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS}, 9);
        }
        try { a.startForegroundService(new Intent(a, Jobs.class)); } catch (RuntimeException ignored) { }     // refused: it works on as long as the app is open
        changed(true);
        work();
    }

    /** One that failed, once more (a copy goes on where it stopped). */
    static void again(Activity a, Job j) { add(a, new Job(j.id, j.title, j.body)); }

    static void cancel(String id) {
        Job j;
        synchronized (Jobs.class) {
            j = ALL.remove(id);
            if (j == null) return;
            j.cancelled = true;
            if (j.thread != null) j.thread.interrupt();
        }
        changed(true);
    }

    private static synchronized void work() {
        if (working) return;
        working = true;
        new Thread(() -> {
            App app = App.get();
            PowerManager.WakeLock wl = ((PowerManager) app.getSystemService(POWER_SERVICE)).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "glossa:jobs");
            android.net.wifi.WifiManager wm = (android.net.wifi.WifiManager) app.getSystemService(WIFI_SERVICE);
            @SuppressWarnings("deprecation") android.net.wifi.WifiManager.WifiLock wifi = wm == null ? null : wm.createWifiLock(android.net.wifi.WifiManager.WIFI_MODE_FULL_HIGH_PERF, "glossa:jobs");
            try {
                try { wl.acquire(5L * 3600 * 1000); if (wifi != null) wifi.acquire(); } catch (RuntimeException ignored) { }     // (no permission for it: it goes on while the phone is awake)
                while (true) {
                    Job j = null;
                    synchronized (Jobs.class) {
                        for (Job x : ALL.values()) if (x.state.equals("waiting")) { j = x; break; }
                        if (j == null) { working = false; break; }
                        j.state = "running";
                        j.thread = Thread.currentThread();
                    }
                    changed(true);
                    String err = "";
                    try { j.body.run(j); }
                    catch (IOException e) { err = MainActivity.explain(e); }
                    catch (RuntimeException e) { err = String.valueOf(e); if (!j.cancelled) app.report("A job stopped: " + j.title, e); }
                    synchronized (Jobs.class) {
                        j.thread = null;
                        Thread.interrupted();                       // a cancel that came late must not stop the next job
                        j.error = err;
                        j.state = err.isEmpty() ? "done" : "failed";
                    }
                    changed(true);
                }
            } finally {
                try { if (wl.isHeld()) wl.release(); if (wifi != null && wifi.isHeld()) wifi.release(); } catch (RuntimeException ignored) { }
                changed(true);
            }
        }, "glossa-jobs").start();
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
        Job run = null;
        for (Job j : all()) if (j.state.equals("running")) run = j;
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

    private void draw() {
        if (active() == 0) { stopForeground(STOP_FOREGROUND_REMOVE); stopSelf(); return; }
        ((NotificationManager) getSystemService(NOTIFICATION_SERVICE)).notify(ID, note());
    }

    @Override public void onDestroy() { if (service == this) service = null; super.onDestroy(); }
}
