package com.batchmine.pocket;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;

import com.batchmine.pocket.core.Json;
import com.batchmine.pocket.core.Shows;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Says when the PC is done with something while you do something else (25 Dec 2026): subtitles or a video it made for the phone, and a transcript it
 * made of a video or a podcast episode that had none. With the app on the screen nothing is said, there you see it. For the transcripts the PC's lists
 * are asked for every half hour on Wi-Fi, as long as something in them has no lines yet.
 */
public final class Ready extends JobService {
    private static final int ID = 7301, NOTE = 730;
    private static final long EVERY = 30L * 60000;
    private static final String CHANNEL = "ready";

    static boolean on() { return App.get().prefs().getBoolean("ready_on", true); }

    /** What NOW has lines for and HAD not ([id, name]); one that was not in the list before is new, nobody waited for it. */
    static List<Map<String, Object>> fresh(List<Object> had, List<Object> now) {
        Set<String> bare = new HashSet<>();
        for (Object o : had) { Map<String, Object> m = Json.obj(o); if (Json.arr(m.get("subs")).isEmpty()) bare.add(id(m)); }
        List<Map<String, Object>> out = new ArrayList<>();
        for (Object o : now) { Map<String, Object> m = Json.obj(o); if (!Json.arr(m.get("subs")).isEmpty() && bare.contains(id(m))) out.add(m); }
        return out;
    }

    private static String id(Map<String, Object> m) { return m.containsKey("ep") ? "ep " + Json.str(m.get("ep"), "") : Json.str(m.get("id"), ""); }

    /** The PC's videos of LANG have come anew. */
    static void videos(String lang, List<Object> had, List<Object> now) {
        if (!wanted()) return;
        List<Map<String, Object>> l = fresh(had, now);
        if (l.isEmpty()) return;
        String key = "", id = Json.str(l.get(0).get("id"), "");
        List<String> names = new ArrayList<>();
        Map<String, String> say = new LinkedHashMap<>();
        for (PcVideos.Series s : PcVideos.series(lang)) for (PcVideos.Item i : s.eps) {
            say.put(i.id, s.name + (i.ep.episode >= 0 ? " " + i.label() : ""));
            if (i.id.equals(id)) key = s.key;
        }
        for (Map<String, Object> m : l) names.add(say.getOrDefault(Json.str(m.get("id"), ""), Shows.pretty(Json.str(m.get("name"), "?"))));
        transcripts(lang, names, "pcseries:" + lang + ":" + key, 1);
    }

    /** The PC's podcasts of LANG have come anew. */
    static void podcasts(String lang, List<Object> had, List<Object> now) {
        if (!wanted()) return;
        List<String> names = new ArrayList<>();
        String show = "";
        for (Object o : now) {
            Map<String, Object> s = Json.obj(o);
            for (Object w : had) if (Json.str(s.get("show"), "").equals(Json.obj(w).get("show")))
                for (Map<String, Object> e : fresh(Json.arr(Json.obj(w).get("episodes")), Json.arr(s.get("episodes")))) {
                    if (show.isEmpty()) show = Json.str(s.get("show"), "");
                    names.add(Json.str(e.get("title"), Json.str(s.get("title"), "?")));
                }
        }
        if (!names.isEmpty()) transcripts(lang, names, "podshow:" + lang + ":" + show, 2);
    }

    private static void transcripts(String lang, List<String> names, String open, int slot) {
        int n = names.size();
        say(n == 1 ? "Your transcript is ready" : n + " transcripts are ready", String.join("\n", names.subList(0, Math.min(n, 6))) + (n > 6 ? "\nand " + (n - 6) + " more" : ""), open, slot);
    }

    /** A job of the phone on which only the PC worked is through. */
    static void job(Jobs.Job j) {
        if (!wanted()) return;
        String id = j.id, open = id.startsWith("w:") ? "v:" + id.substring(2) : id.startsWith("l:") || id.startsWith("ssub:") ? "tab:videos" : id.startsWith("book:") ? "tab:books" : "tab:home";
        say(id.startsWith("w:") ? "Your subtitles are ready" : id.startsWith("l:") ? "The video is here" : "The PC is done", j.title.replaceFirst("^Subtitles: ", ""), open, 10 + Math.floorMod(id.hashCode(), 80));
    }

    private static boolean wanted() { return on() && !App.get().front(); }

    private static void say(String head, String text, String open, int slot) {
        Context c = App.get();
        NotificationManager nm = (NotificationManager) c.getSystemService(NOTIFICATION_SERVICE);
        if (nm == null) return;
        nm.createNotificationChannel(new NotificationChannel(CHANNEL, "The PC is done", NotificationManager.IMPORTANCE_DEFAULT));
        Intent i = new Intent(c, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP).putExtra("open", open);
        nm.notify(NOTE + slot, new Notification.Builder(c, CHANNEL).setSmallIcon(R.drawable.ic_nav_book).setContentTitle(head).setContentText(text.replace("\n", ", "))
                .setStyle(new Notification.BigTextStyle().bigText(text)).setAutoCancel(true)
                .setContentIntent(PendingIntent.getActivity(c, NOTE + slot, i, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE)).build());
    }

    // ---------------------------------------------------------------- asking the PC now and then
    /** Whether something the PC listed has no lines yet. */
    static boolean waiting() {
        for (String l : App.get().usedLangs()) if (PcVideos.bare(l) || PcPods.bare(l)) return true;
        return false;
    }

    /** The switch in Settings; Android 13 and later ask whether notifications are wanted. */
    static void enable(android.app.Activity a, boolean on) {
        App.get().prefs().edit().putBoolean("ready_on", on).apply();
        if (on && android.os.Build.VERSION.SDK_INT >= 33 && a.checkSelfPermission("android.permission.POST_NOTIFICATIONS") != android.content.pm.PackageManager.PERMISSION_GRANTED)
            a.requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 73);
        schedule(a);
    }

    static void schedule(Context c) {
        JobScheduler js = (JobScheduler) c.getSystemService(JOB_SCHEDULER_SERVICE);
        if (js == null) return;
        App app = App.get();
        app.bg(() -> {
            boolean go = on() && app.pc() != null && waiting();
            if (!go) { js.cancel(ID); return; }
            if (js.getPendingJob(ID) != null) return;
            try {
                js.schedule(new JobInfo.Builder(ID, new ComponentName(c, Ready.class)).setPeriodic(EVERY).setRequiresBatteryNotLow(true)
                        .setRequiredNetworkType(JobInfo.NETWORK_TYPE_UNMETERED).build());
            } catch (RuntimeException e) { app.report("the look for new transcripts could not be set", e); }
        });
    }

    @Override public boolean onStartJob(JobParameters p) {
        if (!on() || App.get().front() || App.get().pc() == null) return false;
        ask(App.get().usedLangs(), 0, () -> jobFinished(p, false));
        return true;
    }

    @Override public boolean onStopJob(JobParameters p) { return false; }

    /** One language after the other; what is new in them is said where the lists are stored. The PC does not answer: enough for now. */
    static void ask(List<String> langs, int k, Runnable then) {
        if (k >= langs.size()) { then.run(); return; }
        String l = langs.get(k);
        Runnable next = () -> { if (PcVideos.offline) then.run(); else ask(langs, k + 1, then); };
        Runnable pods = () -> { if (PcVideos.offline || !PcPods.refresh(l, true, next)) next.run(); };
        if (!PcVideos.refresh(l, true, pods)) pods.run();
    }
}
