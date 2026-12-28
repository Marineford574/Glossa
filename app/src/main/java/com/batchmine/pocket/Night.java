package com.batchmine.pocket;

import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;
import android.content.SharedPreferences;

import com.batchmine.pocket.core.PcLink;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/**
 * While the phone charges on Wi-Fi, so mostly at night (24 Dec 2026): the sync, the next episodes of what keeps them on the phone, new podcast
 * episodes, new books of the PC, articles to read and the weekly backup, without the app being open. The PC takes part when it is on. Android starts it every few hours
 * and may stop it after ten minutes; a copy that is not finished then goes on the next time, or when you open the app.
 */
public final class Night extends JobService {
    private static final int ID = 7201, REST = 7202;
    private static final long EVERY = 4L * 3600000;

    static boolean on() { return App.get().prefs().getBoolean("night_on", true); }

    /** Called when the app starts and when the setting changes. One that is set already is left alone, else its time would begin anew. */
    static void schedule(Context c) {
        JobScheduler js = (JobScheduler) c.getSystemService(JOB_SCHEDULER_SERVICE);
        if (js == null) return;
        if (!on()) { js.cancel(ID); return; }
        if (js.getPendingJob(ID) != null) return;
        try {
            js.schedule(new JobInfo.Builder(ID, new ComponentName(c, Night.class)).setPeriodic(EVERY).setRequiresCharging(true)
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_UNMETERED).setPersisted(true).build());
        } catch (RuntimeException e) { App.get().report("the work while charging could not be set", e); }
    }

    /** Copies had to stop because Android's time for them was over: they go on soon, on Wi-Fi, some minutes at a time, until none is left. This is
     *  not the work while charging, so that setting does not matter. */
    static void carryOn(Context c) {
        JobScheduler js = (JobScheduler) c.getSystemService(JOB_SCHEDULER_SERVICE);
        if (js == null) return;
        try {
            js.schedule(new JobInfo.Builder(REST, new ComponentName(c, Night.class)).setMinimumLatency(10 * 60000L).setRequiresBatteryNotLow(true)
                    .setBackoffCriteria(10 * 60000L, JobInfo.BACKOFF_POLICY_LINEAR).setRequiredNetworkType(JobInfo.NETWORK_TYPE_UNMETERED).setPersisted(true).build());
        } catch (RuntimeException e) { App.get().report("the rest of the copies could not be set for later", e); }
    }

    /** One line for Settings: when it was last at work, and what came of it. */
    static String last() {
        SharedPreferences sp = App.get().prefs();
        long at = sp.getLong("night_at", 0);
        return at == 0 ? "" : "Last time " + Ui.ago(at) + ": " + sp.getString("night_say", "");
    }

    private volatile Thread work;

    @Override public boolean onStartJob(JobParameters p) {
        boolean rest = p != null && p.getJobId() == REST;
        if (!on() && !rest) return false;
        Extras.register();
        Thread t = new Thread(() -> {
            try { if (rest) copies(this); else run(this); }
            catch (InterruptedException e) { return; }                          // stopped: onStopJob has said that it goes on later
            catch (RuntimeException e) { App.get().report("The work while charging stopped", e); }
            work = null;
            jobFinished(p, false);
        }, "glossa-night");
        work = t;
        t.start();
        return true;
    }

    @Override public boolean onStopJob(JobParameters p) {
        Thread t = work;
        work = null;
        if (t != null) t.interrupt();
        Jobs.rest();
        return true;
    }

    // ---------------------------------------------------------------- what is done
    private static void copies(Context c) throws InterruptedException {
        onScreen(then -> { Jobs.restore(c); Jobs.wake(c); then.run(); });
        while (Jobs.active() > 0) Thread.sleep(1000);
    }

    static void run(Context c) throws InterruptedException {
        App app = App.get();
        List<String> say = new ArrayList<>();
        PcLink pc = app.pc();
        say.add(pc == null ? "" : sync(pc) ? "synced with the PC" : "the PC was off");
        onScreen(then -> { Jobs.restore(c); Jobs.wake(c); then.run(); });
        List<Jobs.Job> had = Jobs.all();
        had.removeIf(Jobs.Job::active);
        for (String l : app.usedLangs()) {
            if (pc != null) onScreen(then -> { if (!PcVideos.refresh(l, true, () -> { Convert.upkeep(c, l); then.run(); })) then.run(); });
            onScreen(then -> { if (!PcPods.refresh(l, true, () -> { PcPods.upkeep(c, l); then.run(); })) then.run(); });
            try { News.fetch(l, true); } catch (RuntimeException e) { app.report("the articles were not fetched", e); }
            Ocr.prepare(c, l);
            if (Thread.interrupted()) throw new InterruptedException();
        }
        NewBooks.look(c, pc, app.usedLangs());
        OwnBooks.look(c, pc, app.usedLangs());
        int ready = 0;
        for (String l : app.usedLangs()) ready += News.ready(l);
        if (ready > 0) say.add(ready + (ready == 1 ? " article ready" : " articles ready"));
        int files = AnkiMedia.ahead(c);                                       // the sounds and pictures of the Anki cards due today
        if (files > 0) say.add(files + (files == 1 ? " card file" : " card files"));
        AutoBackup.maybe();
        note(say, had);                                                       // (should Android stop it during the copies)
        while (Jobs.active() > 0) Thread.sleep(1000);
        note(say, had);
    }

    private static void note(List<String> say, List<Jobs.Job> had) {
        int copies = 0;
        for (Jobs.Job j : Jobs.all()) if (j.lane == Jobs.COPY && j.state.equals("done") && !had.contains(j)) copies++;
        List<String> all = new ArrayList<>(say);
        if (copies > 0) all.add(copies + (copies == 1 ? " copy came" : " copies came"));
        all.removeIf(String::isEmpty);
        App.get().prefs().edit().putLong("night_at", System.currentTimeMillis()).putString("night_say", all.isEmpty() ? "nothing new" : String.join(", ", all)).apply();
    }

    private static boolean sync(PcLink pc) {
        if (!App.get().prefs().getBoolean("auto_sync", true)) return true;
        if (!Sync.begin()) return true;                                        // the open app is at it
        try {
            Sync.open(pc, App.get().lang());
            Sync.others(pc, App.get().lang(), true);
            return true;
        } catch (IOException e) { return false; }
        finally { Sync.end(); }
    }

    /** Runs W on the screen's thread, where the lists live, and waits until it says that it is through (two minutes at most). */
    private static void onScreen(Consumer<Runnable> w) throws InterruptedException {
        CountDownLatch l = new CountDownLatch(1);
        App.get().post(() -> {
            try { w.accept(l::countDown); }
            catch (RuntimeException e) { App.get().report("A part of the work while charging stopped", e); l.countDown(); }
        });
        l.await(2, TimeUnit.MINUTES);
    }
}
