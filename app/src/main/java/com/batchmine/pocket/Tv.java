package com.batchmine.pocket;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.SystemClock;

import com.batchmine.pocket.core.Json;
import com.batchmine.pocket.core.TvKind;

import java.io.File;
import java.io.IOException;
import java.net.InetAddress;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * A video on the TV (24 Dec 2026), with the phone as its remote control and its subtitles: the player keeps its lines, taps and modes and asks
 * here where the TV is. A service, because the phone hands the video over (TvServer) and must go on doing so with the screen off.
 */
public final class Tv extends Service {
    /** The TV. Chromecast is CastScreen; the tests have their own. */
    interface Screen {
        int IDLE = 0, PLAYS = 1, PAUSED = 2, WAITS = 3, ENDED = 4, FAILED = 5;

        String name();
        /** Loads it; the states come later (TELL). SUBS: addresses of WebVTT files, in the order of SUB_NAMES. */
        void load(String address, String kind, String title, String[] subs, String lang, int sub, long at, boolean play, float speed);
        void play();
        void pause();
        void seek(long ms, Runnable done);
        void speed(float s);
        void sub(int which);
        long at();
        long length();
        int state();
        double volume();
        void volume(double v);
        /** The TV goes back to what it did before. */
        void leave();
        void tell(Runnable changed);
    }

    /** What is sent: the file as it is (DIRECT), else, or when the TV cannot play that, the one the PC converts (CONVERTED, "" = it cannot). */
    static final class Item {
        String path = "", title = "", lang = "";
        Uri file;
        String kind = "", converted = "";
        boolean direct;                                      // the TV gets the file as it is first
        String[] subs = new String[0];
        long at, length;
        boolean play = true;
        float speed = 1;
    }

    static final String[] SUB_NAMES = {"None", "The language I learn", "The translation", "Both"};
    static final String SUBS = "tv_subs";
    private static final String CHANNEL = "tv", STOP = "com.batchmine.pocket.TV_STOP", TOGGLE = "com.batchmine.pocket.TV_TOGGLE";
    private static final int ID = 4713, STEP = 10;

    static Tv now;
    private static Screen next;
    private static Item wanted;
    /** The player on the phone's screen (null: none): it hears of every change. */
    static Runnable onChange;
    static Runnable onEnd;
    static java.util.function.Consumer<String> onProblem;

    private Screen tv;
    private TvServer server;
    private Item item = new Item();
    private boolean second;                                  // the converted one is being tried (or plays)
    private boolean played, over;
    private long seekAt = -1, seekWhen, askWhen;
    private int asked;                                       // what it was told last, until it says so itself
    private float speed = 1;
    private final Handler h = new Handler(Looper.getMainLooper());

    /** SCREEN is there: from here on it plays I. */
    static void start(Context c, Screen screen, Item i) {
        next = screen; wanted = i;
        try { c.startForegroundService(new Intent(c, Tv.class)); } catch (RuntimeException e) { App.get().report("The TV could not start", e); screen.leave(); }
    }

    static boolean on() { return now != null; }

    static boolean on(String path) { return now != null && now.item.path.equals(path); }

    @Override public IBinder onBind(Intent i) { return null; }

    @Override public int onStartCommand(Intent i, int flags, int id) {
        String a = i == null ? null : i.getAction();
        if (tv != null && STOP.equals(a)) { leave(); return START_NOT_STICKY; }
        if (tv != null && TOGGLE.equals(a)) { if (plays()) pause(); else play(); return START_NOT_STICKY; }
        if (next == null || wanted == null) { foreground(); if (tv == null) stopSelf(); return START_NOT_STICKY; }
        tv = next; next = null;
        now = this;
        foreground();
        tv.tell(this::changed);
        awake(true);
        send(wanted);
        wanted = null;
        h.removeCallbacks(count);
        h.postDelayed(count, STEP * 1000L);
        return START_NOT_STICKY;
    }

    // ---------------------------------------------------------------- sending
    /** The home address of the phone; the tests use their own. */
    static java.util.function.Supplier<InetAddress> home = TvServer::home;

    void send(Item i) {
        savePlace();
        item = i;
        speed = i.speed;
        second = !i.direct;
        load(i.at, i.play);
        if (onChange != null) onChange.run();
    }

    private void load(long at, boolean play) {
        over = played = false;
        if (server != null) { server.close(); server = null; }
        InetAddress me = home.get();
        if (me == null) { problem("The phone is not in your home network. Switch on Wi-Fi, the same one as the TV."); return; }
        try { server = new TvServer(me); } catch (IOException e) { App.get().report("The phone could not hand over the video", e); problem("The phone could not hand over the video. Try again."); return; }
        String address;
        if (second) { server.converted(item.converted); address = server.address("list.m3u8"); }
        else { server.video(item.file, item.kind); address = server.address("video." + (item.kind.contains("/") ? item.kind.substring(item.kind.indexOf('/') + 1).replaceAll("[^a-z0-9]", "") : "bin")); }
        server.subs(item.subs);
        String[] s = new String[item.subs.length];
        for (int k = 0; k < s.length; k++) s[k] = server.address("s" + k + ".vtt");
        seekAt = at; seekWhen = SystemClock.elapsedRealtime();
        asked = play ? Screen.PLAYS : Screen.PAUSED; askWhen = seekWhen;
        tv.load(address, second ? "application/x-mpegURL" : item.kind, item.title, s, item.lang, sub(), at, play, speed);
        foreground();
    }

    private int sub() { return item.subs.length == 0 ? 0 : App.get().prefs().getInt(SUBS, 1); }

    private void problem(String s) {
        java.util.function.Consumer<String> p = onProblem;
        String where = item.path;
        leave();
        if (p != null) p.accept(s); else Ui.toast(App.get(), s);
        if (!where.isEmpty()) App.get().report("TV: " + s, new IOException(item.kind + (second ? " converted" : " as it is")));
    }

    private void changed() {
        if (over || tv == null) return;
        int st = tv.state();
        if (st == Screen.PLAYS || st == Screen.PAUSED) played = true;
        if (st == asked) asked = 0;
        if (st == Screen.FAILED) {
            if (!second && !item.converted.isEmpty()) { long at = at(); second = true; load(at, true); return; }       // it can't read the file: the PC converts it
            over = true;
            problem(second ? "The TV could not play it. Is the PC on? It converts this video for the TV."
                    : "The TV cannot play this kind of file. Videos that come from the PC are converted for it; MP4 (H.264) plays everywhere.");
            return;
        }
        if (st == Screen.ENDED && played) {
            over = true;
            String n = new File(item.path).getName();
            Runnable e = onEnd;
            if (e != null) { e.run(); return; }              // the player: it goes on with the next one
            App.get().prefs().edit().putBoolean("vdone_" + n, true).putFloat("vpos_" + n, 0).putLong("vpost_" + n, System.currentTimeMillis()).apply();
            item.path = "";
            leave();
            return;
        }
        foreground();
        if (onChange != null) onChange.run();
    }

    // ---------------------------------------------------------------- the remote control (as Film)
    String name() { return tv == null ? "" : tv.name(); }

    /** Where it is. After a jump the TV says for a while where it was: until it has jumped, the place it was sent to counts. */
    int at() {
        if (tv == null) return 0;
        if (seekAt >= 0) {
            if (played && SystemClock.elapsedRealtime() - seekWhen > 6000) seekAt = -1;
            else return (int) seekAt;
        }
        return (int) Math.max(0, tv.at());
    }

    int length() { long l = tv == null ? 0 : tv.length(); return l > 0 ? (int) l : item.length > 0 ? (int) item.length : -1; }

    boolean plays() {
        if (tv == null || over) return false;
        if (asked != 0 && SystemClock.elapsedRealtime() - askWhen < 4000) return asked == Screen.PLAYS;
        int st = tv.state();
        return st == Screen.PLAYS || st == Screen.WAITS;
    }

    void play() { if (tv == null) return; ask(Screen.PLAYS); tv.play(); }

    void pause() { if (tv == null) return; ask(Screen.PAUSED); tv.pause(); savePlace(); }

    private void ask(int what) { asked = what; askWhen = SystemClock.elapsedRealtime(); }

    void seek(int ms) {
        if (tv == null) return;
        seekAt = Math.max(0, ms); seekWhen = SystemClock.elapsedRealtime();
        long mine = seekWhen;
        tv.seek(seekAt, () -> { if (seekWhen == mine) seekAt = -1; });
    }

    /** A TV plays between half and double speed. */
    void speed(float s) { float to = Math.max(0.5f, Math.min(2f, s)); if (tv != null && to != speed) { speed = to; tv.speed(to); } }

    void sub(int which) { App.get().prefs().edit().putInt(SUBS, which).apply(); if (tv != null && item.subs.length > 0) tv.sub(which); }

    boolean hasSubs() { return item.subs.length > 0; }

    double volume() { return tv == null ? 0 : tv.volume(); }

    void volume(double v) { if (tv != null) tv.volume(Math.max(0, Math.min(1, v))); }

    /** Back to the phone. */
    void leave() {
        Screen t = tv;
        savePlace();
        tv = null;
        if (now == this) now = null;
        if (t != null) { t.tell(null); t.leave(); }
        stopSelf();
        if (onChange != null) onChange.run();
    }

    // ----------------------------------------------------------------
    private void savePlace() {
        if (item.path.isEmpty() || !played || tv == null) return;
        String n = new File(item.path).getName();
        App.get().prefs().edit().putFloat("vpos_" + n, at() / 1000f).putLong("vpost_" + n, System.currentTimeMillis()).apply();
    }

    /** Every ten seconds: your place is kept, and the time counts (while the player is on the phone's screen it counts itself). */
    private final Runnable count = new Runnable() {
        @Override public void run() {
            if (plays()) {
                savePlace();
                if (onChange == null) Stopwatch.listened("watch", "v:" + new File(item.path).getName(), "", STEP);
            }
            h.postDelayed(this, STEP * 1000L);
        }
    };

    private PendingIntent act(String a, int code) { return PendingIntent.getService(this, code, new Intent(this, Tv.class).setAction(a), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT); }

    private Notification.Action button(int icon, String name, String a, int code) { return new Notification.Action.Builder(android.graphics.drawable.Icon.createWithResource(this, icon), name, act(a, code)).build(); }

    private void foreground() {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        nm.createNotificationChannel(new NotificationChannel(CHANNEL, "Playing on the TV", NotificationManager.IMPORTANCE_LOW));
        boolean on = plays();
        Intent back = item.path.isEmpty() ? new Intent(this, MainActivity.class) : new Intent(this, Player.class).putExtra("path", item.path);
        back.addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT | Intent.FLAG_ACTIVITY_NEW_TASK);
        Notification n = new Notification.Builder(this, CHANNEL).setSmallIcon(R.drawable.ic_pl_tv).setContentTitle(item.title.isEmpty() ? "Glossa Pocket" : item.title)
                .setContentText("On " + (name().isEmpty() ? "the TV" : name())).setOngoing(true).setOnlyAlertOnce(true).setVisibility(Notification.VISIBILITY_PUBLIC)
                .setContentIntent(PendingIntent.getActivity(this, 2, back, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT))
                .addAction(button(on ? R.drawable.ic_pl_pause : R.drawable.ic_pl_play, on ? "Pause" : "Play", TOGGLE, 1))
                .addAction(button(R.drawable.ic_pl_close, "Stop", STOP, 2)).build();
        if (Build.VERSION.SDK_INT >= 29) startForeground(ID, n, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
        else startForeground(ID, n);
    }

    private android.os.PowerManager.WakeLock wake;
    private android.net.wifi.WifiManager.WifiLock wifi;

    /** The TV fetches the video from the phone all the time: neither the phone nor its Wi-Fi may sleep. */
    @SuppressWarnings("deprecation")
    private void awake(boolean on) {
        try {
            if (on && wake == null) {
                wake = ((android.os.PowerManager) getSystemService(POWER_SERVICE)).newWakeLock(android.os.PowerManager.PARTIAL_WAKE_LOCK, "glossa:tv");
                wake.acquire(6 * 3600 * 1000L);
                wifi = ((android.net.wifi.WifiManager) getApplicationContext().getSystemService(WIFI_SERVICE)).createWifiLock(android.net.wifi.WifiManager.WIFI_MODE_FULL_HIGH_PERF, "glossa:tv");
                wifi.acquire();
            } else if (!on) {
                if (wake != null && wake.isHeld()) wake.release();
                if (wifi != null && wifi.isHeld()) wifi.release();
                wake = null; wifi = null;
            }
        } catch (RuntimeException e) { App.get().report("Keeping the phone awake for the TV", e); }
    }

    @Override public void onDestroy() {
        awake(false);
        h.removeCallbacksAndMessages(null);
        if (server != null) server.close();
        if (now == this) now = null;
        stopForeground(STOP_FOREGROUND_REMOVE);
        super.onDestroy();
    }

    // ---------------------------------------------------------------- what to send
    /**
     * F for the TV. Off the screen's thread (it may ask the PC what is in the file). SOUND: the number of the sound track that should play when the
     * file has several (-1: it does not matter); a TV plays the first, so for another one the PC converts.
     */
    static Item item(File f, int sound, String lang) {
        Item i = new Item();
        i.path = f.getPath();
        i.lang = lang;
        i.file = Player.videoUri(f);
        i.kind = TvKind.mime("file".equals(i.file.getScheme()) ? String.valueOf(i.file.getPath()) : Player.videoName(f));
        if (i.kind.isEmpty()) i.kind = TvKind.mime(String.valueOf(i.file.getPath()));            // a podcast's address
        String id = Vids.idOf(f);
        Map<String, Object> m = id.isEmpty() || !App.get().prefs().getString("vpod_" + f.getName(), "").isEmpty() ? null : Convert.info(id, lang);
        boolean can = m != null && Json.bool(m.get("ffmpeg"), false) && !Json.str(m.get("v"), "").isEmpty() && App.get().pc() != null;
        if (can) i.converted = Convert.stream(id, 1080, lang).toString();
        boolean copy = !Stream.isStream(f) && Convert.fileOf(f) != null;                     // the PC made it for the phone: MP4 with H.264
        i.direct = !i.kind.isEmpty() && sound <= 0 && (copy || m == null || TvKind.plays(m) || !can);
        if (i.kind.isEmpty() && !can) { i.kind = "video/mp4"; i.direct = true; }             // nothing better: the TV says whether it can
        return i;
    }

    /** The three subtitle files of a video: the language you learn, the translation, both. */
    static String[] subs(List<com.batchmine.pocket.core.Subs.Cue> cues, double late, java.util.function.Function<com.batchmine.pocket.core.Subs.Cue, String> translation) {
        if (cues.isEmpty()) return new String[0];
        List<String> tr = new ArrayList<>();
        for (com.batchmine.pocket.core.Subs.Cue c : cues) tr.add(translation.apply(c));
        return new String[]{TvKind.vtt(cues, late, k -> cues.get(k).text), TvKind.vtt(cues, late, tr::get),
                TvKind.vtt(cues, late, k -> cues.get(k).text + (tr.get(k) == null || tr.get(k).isEmpty() ? "" : "\n" + tr.get(k)))};
    }
}
