package com.batchmine.pocket;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.media.MediaMetadata;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.net.Uri;
import android.os.Build;
import android.os.IBinder;

/** Headphone mode (13 Dec 2026): when the screen goes off (or you leave the app) while a video plays, its sound goes on here, with the
 *  lock-screen controls and the headphone buttons: play / pause, and previous / next steps to the line before or after, as in the player.
 *  Coming back to the player takes the place over again (Player.onResume), so nothing is lost. */
public final class Listen extends Service {
    private static final String CHANNEL = "listen";
    private static final int ID = 4711;
    static final String STOP = "com.batchmine.pocket.LISTEN_STOP", TOGGLE = "com.batchmine.pocket.LISTEN_TOGGLE",
            PREV = "com.batchmine.pocket.LISTEN_PREV", NEXT = "com.batchmine.pocket.LISTEN_NEXT", MARK = "com.batchmine.pocket.LISTEN_MARK";

    /** The one that plays now (null: none). The player asks it where it got to. */
    static Listen now;

    private Exo mp;
    private MediaSession session;
    private AudioManager am;
    private AudioFocusRequest focus;
    private String path = "", title = "", book = "";
    /** The words of the lines and how far they are moved against the video, for the marks (given by the player just before it starts this). */
    static String[] lines = new String[0];
    static double shift;
    private String[] text = new String[0];
    private double late;
    private double[] starts = new double[0], ends = new double[0];
    private float speed = 1f;
    private boolean prepared;
    static int until;                                        // the next one started plays only up to here (ms; 0: to its end): a part of an audiobook
    static String of = "";                                   // the next one started is in this language ("": the one the app is set to), for the time per language
    private String lang = "";
    static double[] linesEnd = new double[0];                // (see Later.lines)
    private int stopAt;

    /** Hands the sound of a video over (from Player.onPause). */
    static void start(Context c, String path, String uri, int posMs, float speed, String title, double[] starts, double[] ends, String[] queue) { start(c, path, uri, posMs, speed, title, starts, ends, queue, ""); }

    /** BOOK: the sound is that book's audiobook (the notification leads back to the reader). */
    static void start(Context c, String path, String uri, int posMs, float speed, String title, double[] starts, double[] ends, String[] queue, String book) {
        Intent i = new Intent(c, Listen.class);
        i.putExtra("path", path).putExtra("uri", uri).putExtra("pos", posMs).putExtra("speed", speed).putExtra("title", title)
                .putExtra("starts", starts).putExtra("ends", ends).putExtra("queue", queue == null ? new String[0] : queue).putExtra("book", book)
                .putExtra("lang", of == null || of.isEmpty() ? App.get().lang() : of);
        of = "";
        try { c.startForegroundService(i); } catch (RuntimeException e) { App.get().report("Headphone mode could not start", e); }
    }

    /** Where it got to (ms) and whether it was playing, and it stops; null when nothing plays for this video. */
    static int[] takeOver(String path) {
        Listen l = now;
        if (l == null || !l.path.equals(path)) return null;
        int[] r = {l.position(), l.plays() ? 1 : 0};
        l.stopSelf();
        return r;
    }

    /** What plays now when it went on to the next episode by itself after PLAYED: {path, the ones after it...}, and it stops here; null when it did not. */
    static String[] wentOn(String played) {
        Listen l = now;
        if (l == null || !l.passed.contains(played) || l.path.equals(played)) return null;
        String[] r = new String[l.queue.length + 1];
        r[0] = l.path;
        System.arraycopy(l.queue, 0, r, 1, l.queue.length);
        l.savePos();
        l.stopSelf();
        return r;
    }

    private String[] queue = new String[0];
    private final java.util.Set<String> passed = new java.util.HashSet<>();

    /** The end: heard; the next one of the queue goes on (podcasts one after the other with the screen off). */
    private void ended() {
        String n = new java.io.File(path).getName();
        App.get().prefs().edit().putBoolean("vdone_" + n, true).putFloat("vpos_" + n, 0).putLong("vpost_" + n, System.currentTimeMillis()).apply();
        passed.add(path);
        if (sleepEnd) { sleepEnd = false; prepared = false; stopSelf(); return; }              // the sleep timer: "at the end of this one"
        prepared = false;                                                 // (its place is saved already: not the end of it again)
        if (Later.over(this, n)) return;                                  // the listening queue goes on
        java.io.File next = null;
        while (queue.length > 0 && next == null) {
            java.io.File f = new java.io.File(queue[0]);
            queue = java.util.Arrays.copyOfRange(queue, 1, queue.length);
            if (f.isFile()) next = f;
        }
        if (next == null) { stopSelf(); return; }
        path = next.getPath();
        book = "";
        starts = ends = new double[0];
        text = new String[0]; late = 0;
        String own = App.get().prefs().getString("vtitle_" + next.getName(), "");
        title = own.isEmpty() ? com.batchmine.pocket.core.Shows.pretty(Player.videoName(next)) : own;
        speed = Speeds.get(next, App.get().lang());                                   // (the next one may be of another series)
        float at = App.get().prefs().getBoolean("vdone_" + next.getName(), false) ? 0 : App.get().prefs().getFloat("vpos_" + next.getName(), 0);
        play(Convert.playUri(next, App.get().lang()).toString(), at > 5 ? (int) (at * 1000) - 2000 : 0);
        foreground(true);
    }

    int position() { return mp != null && prepared ? mp.at() : 0; }

    private boolean plays() { return mp != null && prepared && mp.plays(); }

    @Override public IBinder onBind(Intent i) { return null; }

    @Override public int onStartCommand(Intent i, int flags, int id) {
        String a = i == null ? null : i.getAction();
        if (STOP.equals(a)) { stopSelf(); return START_NOT_STICKY; }
        if (TOGGLE.equals(a)) { toggle(); return START_NOT_STICKY; }
        if (PREV.equals(a)) { step(-1); return START_NOT_STICKY; }
        if (NEXT.equals(a)) { step(1); return START_NOT_STICKY; }
        if (MARK.equals(a)) { mark(); return START_NOT_STICKY; }
        if (i == null) { stopSelf(); return START_NOT_STICKY; }
        now = this;
        savePos();                                                         // (of the one that played until now)
        path = str(i.getStringExtra("path"));
        title = str(i.getStringExtra("title"));
        book = str(i.getStringExtra("book"));
        lang = str(i.getStringExtra("lang"));
        speed = i.getFloatExtra("speed", 1f);
        queue = i.getStringArrayExtra("queue") == null ? new String[0] : i.getStringArrayExtra("queue");
        passed.clear();
        stopAt = until; until = 0;
        double[] s = i.getDoubleArrayExtra("starts"), e = i.getDoubleArrayExtra("ends");
        if (s != null && e != null && s.length == e.length) { starts = s; ends = e; }
        text = lines.length == starts.length ? lines : new String[0];
        late = shift;
        lines = new String[0]; shift = 0;
        foreground(true);
        play(str(i.getStringExtra("uri")), i.getIntExtra("pos", 0));
        sleepCheck();
        return START_NOT_STICKY;
    }

    private static String str(String s) { return s == null ? "" : s; }

    private void play(String uri, int pos) {
        release();
        am = (AudioManager) getSystemService(AUDIO_SERVICE);
        AudioAttributes aa = new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build();
        focus = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN).setAudioAttributes(aa)
                .setOnAudioFocusChangeListener(this::focus).build();
        am.requestAudioFocus(focus);
        Car car = Car.now;
        session = car != null ? car.session : new MediaSession(this, "Glossa headphone mode");
        session.setCallback(new Car.Keys(this) {
            @Override public void onPlay() { resume(); }
            @Override public void onPause() { pause(); }
            @Override public void onSkipToNext() { step(1); }
            @Override public void onSkipToPrevious() { step(-1); }
            @Override public void onStop() { stopSelf(); }
            @Override public void onCustomAction(String what, android.os.Bundle b) { if (MARK.equals(what)) mark(); }
            @Override public boolean onMediaButtonEvent(Intent i) { return markKey(i.getParcelableExtra(Intent.EXTRA_KEY_EVENT)) || super.onMediaButtonEvent(i); }
            @Override public void onSeekTo(long ms) { if (prepared) { mp.seekTo((int) ms); state(); } }
        });
        about(0);
        session.setActive(true);
        Exo m = mp = new Exo(this, true);
        m.kind = !book.isEmpty() ? Loud.BOOK : App.get().prefs().getString("vpod_" + new java.io.File(path).getName(), "").isEmpty() ? Loud.VIDEO : Loud.POD;
        m.onReady = () -> {
            prepared = true;
            about(m.length());
            m.start();
            counting();
            state();
            foreground(false);
        };
        m.onEnd = this::ended;
        m.onFail = e -> {
            App.get().report("Headphone mode: " + e.getErrorCodeName(), e);
            Ui.toast(this, Exo.away(e) ? "Headphone mode stopped: the PC does not answer" : "Headphone mode: the sound of this video cannot play on its own");
            stopSelf();
        };
        m.onDeaf = (what, kind) -> { if (what.equals("audio")) { Ui.toast(this, "This phone cannot play the sound of this video (" + Exo.kindName(kind) + ")"); stopSelf(); } };
        m.speed(speed);
        m.open(Uri.parse(uri), pos, App.get().lang(), Player.soundOf(new java.io.File(path)));
        try { registerReceiver(noisy, new android.content.IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY)); } catch (RuntimeException ignored) { }
    }

    MediaSession session() { return session; }

    private void about(long length) {
        MediaMetadata.Builder b = new MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE, title).putString(MediaMetadata.METADATA_KEY_ARTIST, "Glossa Pocket · headphone mode");
        if (length > 0) b.putLong(MediaMetadata.METADATA_KEY_DURATION, length);
        session.setMetadata(b.build());
    }

    private final android.content.BroadcastReceiver noisy = new android.content.BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) { pause(); }                 // headphones out: it stops
    };

    // ---------------------------------------------------------------- the sleep timer (the player's menu sets it; it counts with the screen off too)
    static long sleepAt;                                     // when to stop (0: no timer)
    static boolean sleepEnd;                                 // stop at the end of this one
    private final android.os.Handler sleeper = new android.os.Handler(android.os.Looper.getMainLooper());

    private final Runnable sleep = this::sleepCheck;
    final Nod nod = new Nod(this, v -> { if (mp != null) mp.volume(v); });

    void sleepCheck() {
        sleeper.removeCallbacks(sleep);
        nod.step();
        if (sleepAt <= 0) return;
        long left = sleepAt - System.currentTimeMillis();
        if (left <= 0) { sleepAt = 0; pause(); nod.stop(); } else sleeper.postDelayed(sleep, left <= Nod.FADE ? Math.min(left + 50, 1000) : Math.min(left - Nod.FADE + 50, 60000));
    }

    private boolean held;                                    // stopped by a call or a voice message, not by you: it goes on when that is over

    /** Another app wants the sound, or gives it back. */
    void focus(int ch) {
        if (ch == AudioManager.AUDIOFOCUS_GAIN) { if (held) resume(); return; }
        if (ch != AudioManager.AUDIOFOCUS_LOSS && ch != AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) return;
        boolean on = held;
        on |= plays();
        stop(on && ch == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT);
    }

    /** Every ten seconds of sound: the time counts for today, and your place is kept (Android may end the app at any moment). */
    private static final int STEP = 10;
    private final Runnable count = new Runnable() {
        @Override public void run() {
            if (!plays()) return;
            Stopwatch.listened(book.isEmpty() ? "watch" : "read", book.isEmpty() ? "v:" + new java.io.File(path).getName() : "b:" + book, lang, STEP);
            savePos();
            if (stopAt > 0 && position() >= stopAt) {                                       // as much of the audiobook as you wanted
                stopAt = 0;
                mp.pause();
                String n = new java.io.File(path).getName();
                prepared = false;
                if (!Later.over(Listen.this, n)) stopSelf();
                return;
            }
            sleeper.postDelayed(this, STEP * 1000L);
        }
    };

    private void counting() { sleeper.removeCallbacks(count); sleeper.postDelayed(count, STEP * 1000L); }

    private void toggle() { if (plays()) pause(); else resume(); }

    private void pause() { stop(false); }

    /** AWHILE: it will go on by itself. */
    private void stop(boolean awhile) {
        held = awhile;
        if (plays()) mp.pause();
        savePos(); state(); foreground(false);
    }

    private void resume() {
        if (mp != null && prepared && !mp.plays()) { if (am != null && focus != null) am.requestAudioFocus(focus); mp.start(); counting(); }
        held = false;
        state(); foreground(false);
    }

    /** The line before / after the one being said (as the player's ‹ › buttons). */
    private void step(int dir) {
        if (mp == null || !prepared) return;
        if (starts.length == 0) {                                        // no lines to go by: half a minute on, a quarter back
            mp.seekTo(Math.max(0, Math.min(mp.length() - 1000, position() + (dir > 0 ? 30000 : -15000))));
            state();
            return;
        }
        double t = position() / 1000.0;
        int cur = -1;
        for (int k = 0; k < starts.length; k++) if (starts[k] <= t + 0.05) cur = k; else break;
        boolean inside = cur >= 0 && t < ends[cur];
        int to = dir > 0 ? cur + 1 : (inside && t - starts[cur] > 1.2 ? cur : cur - 1);     // "previous" early in a line goes to the one before it
        if (dir < 0 && !inside && cur >= 0) to = cur;
        to = Math.max(0, Math.min(starts.length - 1, to));
        mp.seekTo((int) Math.max(0, starts[to] * 1000 - 150));
        if (!mp.plays()) resume();
        state();
    }

    // ---------------------------------------------------------------- a line kept with one press (24 Dec 2026)
    static final String MARK_KEY = "listen_mark_key";          // on: "back" on the headphones marks instead of going a line back

    /** "Back" pressed on the headphones (often three quick presses); the buttons on the screen stay what they are. */
    boolean markKey(android.view.KeyEvent e) {
        if (e == null || e.getKeyCode() != android.view.KeyEvent.KEYCODE_MEDIA_PREVIOUS || !book.isEmpty() || !App.get().prefs().getBoolean(MARK_KEY, false)) return false;
        if (e.getAction() == android.view.KeyEvent.ACTION_DOWN && e.getRepeatCount() == 0) mark();
        return true;
    }

    /** Marks the line you hear, or the one before when the next has only just begun: you press after you have heard it. A beep says it is kept. */
    void mark() {
        if (!prepared || !book.isEmpty()) return;
        double t = position() / 1000.0;
        int k = -1;
        for (int i = 0; i < starts.length; i++) if (starts[i] <= t + 0.05) k = i; else break;
        if (k > 0 && t - starts[k] < 1) k--;
        String video = new java.io.File(path).getName();
        if (k >= 0 && k < text.length) { if (!Marks.isMarked(video, starts[k] - late)) Marks.add(video, starts[k] - late, text[k], true); }
        else if (!Marks.isMarked(video, Math.floor(t))) Marks.add(video, Math.floor(t), "Marked while listening, at " + Ui.time(t), true);      // no lines to go by
        try {
            android.media.ToneGenerator g = new android.media.ToneGenerator(AudioManager.STREAM_MUSIC, 45);
            g.startTone(android.media.ToneGenerator.TONE_PROP_ACK, 160);
            sleeper.postDelayed(g::release, 500);
        } catch (RuntimeException ignored) { /* no tone: the mark is kept all the same */ }
    }

    private void savePos() {
        if (path.isEmpty() || !prepared) return;
        String n = new java.io.File(path).getName();
        App.get().prefs().edit().putFloat("vpos_" + n, position() / 1000f).putLong("vpost_" + n, System.currentTimeMillis()).apply();
    }

    private void state() {
        if (session == null) return;
        boolean on = plays();
        PlaybackState.Builder st = new PlaybackState.Builder();
        if (book.isEmpty()) st.addCustomAction(new PlaybackState.CustomAction.Builder(MARK, "Mark this line", R.drawable.ic_pl_star_o).build());      // (Android 13 and later draw the buttons from these)
        session.setPlaybackState(st
                .setActions(PlaybackState.ACTION_PLAY | PlaybackState.ACTION_PAUSE | PlaybackState.ACTION_PLAY_PAUSE | PlaybackState.ACTION_STOP
                        | PlaybackState.ACTION_PLAY_FROM_MEDIA_ID | PlaybackState.ACTION_PLAY_FROM_SEARCH | PlaybackState.ACTION_SKIP_TO_NEXT | PlaybackState.ACTION_SKIP_TO_PREVIOUS | PlaybackState.ACTION_SEEK_TO)
                .setState(on ? PlaybackState.STATE_PLAYING : PlaybackState.STATE_PAUSED, position(), on ? speed : 0f).build());
    }

    private PendingIntent act(String a, int code) {
        return PendingIntent.getService(this, code, new Intent(this, Listen.class).setAction(a), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    private void foreground(boolean first) {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        nm.createNotificationChannel(new NotificationChannel(CHANNEL, "Headphone mode", NotificationManager.IMPORTANCE_LOW));
        boolean on = plays();
        Intent back = (book.isEmpty() ? new Intent(this, Player.class).putExtra("path", path) : new Intent(this, Reader.class).putExtra("id", book)).addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT | Intent.FLAG_ACTIVITY_NEW_TASK);
        Notification.Builder b = new Notification.Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.ic_pl_play)
                .setContentTitle(title.isEmpty() ? "Glossa Pocket" : title)
                .setContentText(on ? "Playing with the screen off" : "Paused")
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .setOngoing(on)
                .setContentIntent(PendingIntent.getActivity(this, 1, back, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT))
                .setDeleteIntent(act(STOP, 2))
                .addAction(new Notification.Action.Builder(android.graphics.drawable.Icon.createWithResource(this, R.drawable.ic_pl_prev), "Previous line", act(PREV, 3)).build())
                .addAction(new Notification.Action.Builder(android.graphics.drawable.Icon.createWithResource(this, on ? R.drawable.ic_pl_pause : R.drawable.ic_pl_play), on ? "Pause" : "Play", act(TOGGLE, 4)).build())
                .addAction(new Notification.Action.Builder(android.graphics.drawable.Icon.createWithResource(this, R.drawable.ic_pl_next), "Next line", act(NEXT, 5)).build());
        if (book.isEmpty()) b.addAction(new Notification.Action.Builder(android.graphics.drawable.Icon.createWithResource(this, R.drawable.ic_pl_star_o), "Mark this line", act(MARK, 7)).build());
        b.addAction(new Notification.Action.Builder(android.graphics.drawable.Icon.createWithResource(this, R.drawable.ic_pl_close), "Stop", act(STOP, 6)).build());
        Notification.MediaStyle st = new Notification.MediaStyle().setShowActionsInCompactView(0, 1, 2);
        if (session != null) st.setMediaSession(session.getSessionToken());
        b.setStyle(st);
        Notification n = b.build();
        if (first || on || held) {                                       // (held: it must stay in front, or Android does not let it go on by itself)
            if (Build.VERSION.SDK_INT >= 29) startForeground(ID, n, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
            else startForeground(ID, n);
        } else {
            stopForeground(STOP_FOREGROUND_DETACH);                      // paused: it may be swiped away (which stops it)
            nm.notify(ID, n);
        }
    }

    private void release() {
        try { unregisterReceiver(noisy); } catch (RuntimeException ignored) { }
        if (mp != null) { mp.release(); mp = null; }
        prepared = held = false;
        if (session != null) {
            Car car = Car.now;
            if (car != null && car.session == session) car.idle(); else { session.setActive(false); session.release(); }
            session = null;
        }
        if (am != null && focus != null) am.abandonAudioFocusRequest(focus);
    }

    @Override public void onDestroy() {
        sleeper.removeCallbacksAndMessages(null);
        nod.stop();
        savePos();
        release();
        if (now == this) now = null;
        stopForeground(STOP_FOREGROUND_REMOVE);
        ((NotificationManager) getSystemService(NOTIFICATION_SERVICE)).cancel(ID);
        super.onDestroy();
    }
}
