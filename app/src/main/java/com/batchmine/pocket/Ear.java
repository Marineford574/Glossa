package com.batchmine.pocket;

import android.app.Activity;
import android.app.Dialog;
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
import android.media.MediaPlayer;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.batchmine.pocket.core.Subs;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Review by ear (24 Dec 2026), for a walk with the screen off: you hear a line, there is a pause to think, then its word is said with what it means,
 * and the line once more. One press on the headphones = got it, two presses (or "next") = missed, "back" = hear it again. Without an answer the
 * line stays due. The meaning is said by the phone's own English voice.
 */
public final class Ear extends Service {
    private static final String CHANNEL = "ear", STOP = "com.batchmine.pocket.EAR_STOP", TOGGLE = "com.batchmine.pocket.EAR_TOGGLE", GOT = "com.batchmine.pocket.EAR_GOT",
            MISSED = "com.batchmine.pocket.EAR_MISSED";
    private static final int ID = 4712;
    static final int TWICE = 350;                                       // ms in which a second press makes "missed" of "got it"

    /** What makes the sound (another one in the tests). */
    interface Sound { void play(File f, Runnable done); void say(String text, String lang, Runnable done); void stop(); void close(); }
    static java.util.function.Function<Service, Sound> maker = Phone::new;

    static Ear now;
    private static List<Review.Item> given = new ArrayList<>();
    private static Runnable watch;                                      // the sheet on screen

    private static final int LINE = 0, THINK = 1, MEANING = 2, LINE2 = 3, WAIT = 4;

    private final Handler h = new Handler(Looper.getMainLooper());
    private String lang = "";
    private Colourer col;
    private List<Review.Item> todo = new ArrayList<>();
    private final Map<Integer, Review.Ready> ready = new HashMap<>();
    private final Map<Integer, File> cut = new HashMap<>();
    private final java.util.Set<Integer> asked = new java.util.HashSet<>();
    int at, step, got, missed, first;
    boolean paused;
    private boolean held, over, loading;
    private Sound sound;
    private MediaSession session;
    private AudioManager am;
    private AudioFocusRequest focus;
    private android.os.PowerManager.WakeLock lock;

    // ---------------------------------------------------------------- starting
    static void start(Activity a, List<Review.Item> items) {
        given = new ArrayList<>();
        for (Review.Item it : items) if (given.size() < 60 && (it.sound() || !it.text.isEmpty() || it.word != null && !it.word.isEmpty())) given.add(it);
        if (given.isEmpty()) return;
        try { a.startForegroundService(new Intent(a, Ear.class)); } catch (RuntimeException e) { App.get().report("Review by ear could not start", e); return; }
        sheet(a);
    }

    @Override public IBinder onBind(Intent i) { return null; }

    @Override public int onStartCommand(Intent i, int flags, int id) {
        String a = i == null ? null : i.getAction();
        if (STOP.equals(a) || i == null) { stopSelf(); return START_NOT_STICKY; }
        if (a != null) {
            if (now == null) { stopSelf(); return START_NOT_STICKY; }           // a button of a notification that was left behind
            if (TOGGLE.equals(a)) { if (paused) resume(); else pause(false); }
            if (GOT.equals(a)) got();
            if (MISSED.equals(a)) missed();
            return START_NOT_STICKY;
        }
        if (Listen.now != null) Listen.now.stopSelf();                          // (headphone mode of a video)
        close();
        now = this;
        lang = App.get().lang();
        col = new Colourer(lang);
        todo = new ArrayList<>(given);
        first = todo.size();
        at = got = missed = 0;
        over = paused = false;
        sound = maker.apply(this);
        am = (AudioManager) getSystemService(AUDIO_SERVICE);
        focus = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN).setAudioAttributes(attributes()).setOnAudioFocusChangeListener(this::focus).build();
        am.requestAudioFocus(focus);
        lock = ((android.os.PowerManager) getSystemService(POWER_SERVICE)).newWakeLock(android.os.PowerManager.PARTIAL_WAKE_LOCK, "glossa:ear");
        lock.setReferenceCounted(false);
        session = new MediaSession(this, "Glossa review by ear");
        session.setCallback(new MediaSession.Callback() {                       // the buttons on the screen; those of the headphones come to key()
            @Override public void onPlay() { resume(); }
            @Override public void onPause() { pause(false); }
            @Override public void onSkipToNext() { missed(); }
            @Override public void onSkipToPrevious() { again(); }
            @Override public void onStop() { stopSelf(); }
            @Override public void onCustomAction(String what, android.os.Bundle b) { if (GOT.equals(what)) got(); }
            @Override public boolean onMediaButtonEvent(Intent e) { return key(e.getParcelableExtra(Intent.EXTRA_KEY_EVENT)) || super.onMediaButtonEvent(e); }
        });
        session.setActive(true);
        try { registerReceiver(noisy, new android.content.IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY)); } catch (RuntimeException ignored) { }
        go(LINE);
        return START_NOT_STICKY;
    }

    static AudioAttributes attributes() { return new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build(); }

    private final android.content.BroadcastReceiver noisy = new android.content.BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) { pause(false); }
    };

    void focus(int ch) {
        if (ch == AudioManager.AUDIOFOCUS_GAIN) { if (held) resume(); }
        else if (ch == AudioManager.AUDIOFOCUS_LOSS || ch == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) pause(ch == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT && (held || !paused));
    }

    // ---------------------------------------------------------------- one line after the other
    Review.Item item() { return at < todo.size() ? todo.get(at) : null; }

    /** The line at I made ready off the screen's thread; the one after it too, so there is no gap on the way. */
    private void prepare(int i) {
        if (i >= todo.size() || !asked.add(i)) return;
        Review.Item it = todo.get(i);
        App.get().bg(() -> {
            Review.Ready r = Review.ready(it, lang, col);
            File f = null;
            if (it.sound()) try { f = Review.sound(this, it, lang, "ear_" + System.identityHashCode(this) + "_" + i); }
            catch (IOException | RuntimeException e) { android.util.Log.w("Glossa", "review by ear", e); }                 // the PC is off or the video is gone: the voice reads it
            if (it.tr.isEmpty() && it.video != null) it.tr = english(it);
            File c = f;
            h.post(() -> {
                if (over) { delete(c); return; }
                ready.put(i, r);
                if (c != null) cut.put(i, c);
                if (i == at && loading) { loading = false; go(step); }
            });
        });
    }

    private final Map<File, List<Subs.Cue>> enOf = new HashMap<>();

    private String english(Review.Item it) {
        if (lang.equals("en")) return "";
        List<Subs.Cue> cs = null;
        synchronized (enOf) {
            if (!enOf.containsKey(it.video)) {
                List<Subs.Cue> got = new ArrayList<>();
                for (File f : Player.subsOf(it.video)) if (got.isEmpty() && f.getName().toLowerCase(Locale.ROOT).matches(".*\\.en\\.[a-z]+"))
                    try { got = Subs.parse(Subs.decode(java.nio.file.Files.readAllBytes(f.toPath()), "en")); } catch (IOException | RuntimeException e) { android.util.Log.w("Glossa", "review by ear", e); }
                enOf.put(it.video, got);
            }
            cs = enOf.get(it.video);
        }
        if (cs != null) for (Subs.Cue c : cs) { double mid = (it.start + Math.max(it.end, it.start + 1)) / 2; if (c.start <= mid && c.end >= mid) return c.text.replace('\n', ' ').trim(); }
        return "";
    }

    private static void delete(File f) { if (f != null) //noinspection ResultOfMethodCallIgnored
        f.delete(); }

    private void go(int to) {
        h.removeCallbacksAndMessages(null);
        sound.stop();
        step = to;
        show();
        if (paused) return;
        if (at >= todo.size()) { end(); return; }
        prepare(at);
        prepare(at + 1);
        if (!ready.containsKey(at)) { loading = true; return; }
        lock.acquire(120000);
        int my = at;
        switch (to) {
            case LINE: case LINE2: line(() -> { if (my == at) go(to == LINE ? THINK : WAIT); }); break;
            case THINK: h.postDelayed(() -> go(MEANING), 3000); break;
            case MEANING: meaning(() -> { if (my == at) go(LINE2); }); break;
            default: h.postDelayed(() -> { at++; go(LINE); }, 3000);                         // no answer: it stays due
        }
    }

    private void line(Runnable then) {
        Review.Item it = item();
        File f = cut.get(at);
        if (f != null && f.isFile()) sound.play(f, then);
        else sound.say(it.text.isEmpty() ? it.word : it.text, lang, then);
    }

    /** The word, what it means, and the whole line in English when there is one. */
    private void meaning(Runnable then) {
        Review.Item it = item();
        Review.Ready r = ready.get(at);
        String mean = plain(r.mean), both = mean + (mean.isEmpty() || it.tr.isEmpty() ? "" : ". ") + it.tr;
        if (it.word.isEmpty()) { if (both.isEmpty()) then.run(); else sound.say(both, "en", then); return; }
        sound.say(it.word, lang, () -> { if (both.isEmpty()) then.run(); else sound.say(both, "en", then); });
    }

    /** For the voice: two meanings, without what stands in brackets. */
    static String plain(String mean) {
        String[] xs = mean.replaceAll("\\s*[(\\[][^)\\]]*[)\\]]", "").split("\\s*·\\s*");
        StringBuilder s = new StringBuilder();
        int n = 0;
        for (String x : xs) if (!x.trim().isEmpty() && n++ < 2) s.append(s.length() > 0 ? ", or " : "").append(x.trim());
        return s.toString();
    }

    void got() {
        Review.Item it = item();
        if (it == null || over) return;
        tone(true);
        if (!it.again) { Review.answer(lang, it, true, false, System.currentTimeMillis()); got++; }
        next();
    }

    void missed() {
        Review.Item it = item();
        if (it == null || over) return;
        tone(false);
        if (!it.again) { Review.answer(lang, it, false, false, System.currentTimeMillis()); missed++; it.again = true; todo.add(it); }
        next();
    }

    private void next() { delete(cut.remove(at)); at++; paused = held = false; h.removeCallbacksAndMessages(null); sound.stop(); h.postDelayed(() -> go(LINE), 450); step = LINE; show(); }

    void again() { if (!over) { paused = held = false; go(LINE); } }

    private void end() {
        if (over) return;
        over = true;
        show();
        int none = first - got - missed;
        sound.say("Done. " + got + " of " + first + "." + (none > 0 ? " " + none + " without an answer." : ""), "en", this::stopSelf);
    }

    private void tone(boolean good) {
        try {
            android.media.ToneGenerator g = new android.media.ToneGenerator(AudioManager.STREAM_MUSIC, 40);
            g.startTone(good ? android.media.ToneGenerator.TONE_PROP_ACK : android.media.ToneGenerator.TONE_PROP_NACK, 160);
            new Handler(Looper.getMainLooper()).postDelayed(g::release, 500);
        } catch (RuntimeException ignored) { /* no tone: the answer counts all the same */ }
    }

    // ---------------------------------------------------------------- stopping for a while, and the headphones' buttons
    private void pause(boolean awhile) {
        held = awhile;
        if (paused || over) return;
        paused = true;
        h.removeCallbacksAndMessages(null);
        sound.stop();
        show();
        if (lock.isHeld()) lock.release();
    }

    private void resume() {
        if (!paused || over) return;
        paused = held = false;
        am.requestAudioFocus(focus);
        go(step == LINE2 || step == WAIT ? step : LINE);
    }

    private final Runnable one = this::got;
    private boolean waits;

    /** One press: got it; a second one at once: missed. */
    boolean key(KeyEvent e) {
        if (e == null || over) return false;
        int k = e.getKeyCode();
        boolean press = k == KeyEvent.KEYCODE_HEADSETHOOK || k == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE || k == KeyEvent.KEYCODE_MEDIA_PLAY || k == KeyEvent.KEYCODE_MEDIA_PAUSE;
        if (!press && k != KeyEvent.KEYCODE_MEDIA_NEXT && k != KeyEvent.KEYCODE_MEDIA_PREVIOUS) return false;
        if (e.getAction() != KeyEvent.ACTION_DOWN || e.getRepeatCount() > 0) return true;
        if (k == KeyEvent.KEYCODE_MEDIA_NEXT) missed();
        else if (k == KeyEvent.KEYCODE_MEDIA_PREVIOUS) again();
        else if (paused) resume();
        else if (waits) { waits = false; presses.removeCallbacksAndMessages(null); missed(); }
        else { waits = true; presses.postDelayed(() -> { waits = false; one.run(); }, TWICE); }
        return true;
    }
    private final Handler presses = new Handler(Looper.getMainLooper());

    // ---------------------------------------------------------------- the notification and the sheet
    String count() { return over ? "Done" : Math.min(at + 1, todo.size()) + " of " + todo.size(); }

    /** What may be seen now: before the meaning is said, only that there is something to listen to. */
    String says() {
        Review.Item it = item();
        if (over) return got + " of " + first + " remembered";
        if (it == null) return "";
        if (step < MEANING) return paused ? "Paused" : loading ? "Getting the sound…" : step == LINE ? "Listen…" : "What does it mean?";
        return it.text.isEmpty() ? it.word : it.text;
    }

    private String means() {
        Review.Item it = item();
        Review.Ready r = ready.get(at);
        if (over || it == null || r == null || step < MEANING) return "";
        String s = it.word.isEmpty() ? "" : it.word + (r.mean.isEmpty() ? "" : ": " + r.mean);
        return s + (s.isEmpty() || it.tr.isEmpty() ? "" : "\n") + it.tr;
    }

    private void show() {
        if (watch != null) watch.run();
        if (session != null) {
            session.setMetadata(new MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE, says()).putString(MediaMetadata.METADATA_KEY_ARTIST, "Review by ear · " + count()).build());
            session.setPlaybackState(new PlaybackState.Builder()
                    .addCustomAction(new PlaybackState.CustomAction.Builder(GOT, "Got it", R.drawable.ic_mn_check).build())
                    .setActions(PlaybackState.ACTION_PLAY | PlaybackState.ACTION_PAUSE | PlaybackState.ACTION_PLAY_PAUSE | PlaybackState.ACTION_STOP | PlaybackState.ACTION_SKIP_TO_NEXT | PlaybackState.ACTION_SKIP_TO_PREVIOUS)
                    .setState(paused ? PlaybackState.STATE_PAUSED : PlaybackState.STATE_PLAYING, PlaybackState.PLAYBACK_POSITION_UNKNOWN, paused ? 0f : 1f).build());
        }
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        nm.createNotificationChannel(new NotificationChannel(CHANNEL, "Review by ear", NotificationManager.IMPORTANCE_LOW));
        Intent back = new Intent(this, MainActivity.class).putExtra("open", "ear").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        String m = means();
        Notification.Builder b = new Notification.Builder(this, CHANNEL).setSmallIcon(R.drawable.ic_pl_repeat).setContentTitle(says()).setContentText(m.isEmpty() ? "Review by ear · " + count() : m.replace('\n', ' '))
                .setVisibility(Notification.VISIBILITY_PUBLIC).setOngoing(!paused).setOnlyAlertOnce(true)
                .setContentIntent(PendingIntent.getActivity(this, 11, back, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT)).setDeleteIntent(act(STOP, 12))
                .addAction(button(R.drawable.ic_mn_check, "Got it", GOT, 13)).addAction(button(R.drawable.ic_pl_next, "Missed it", MISSED, 14))
                .addAction(button(paused ? R.drawable.ic_pl_play : R.drawable.ic_pl_pause, paused ? "Go on" : "Pause", TOGGLE, 15)).addAction(button(R.drawable.ic_pl_close, "Stop", STOP, 16));
        Notification.MediaStyle st = new Notification.MediaStyle().setShowActionsInCompactView(0, 1, 2);
        if (session != null) st.setMediaSession(session.getSessionToken());
        Notification n = b.setStyle(st).build();
        if (Build.VERSION.SDK_INT >= 29) startForeground(ID, n, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK); else startForeground(ID, n);
    }

    private PendingIntent act(String a, int code) { return PendingIntent.getService(this, code, new Intent(this, Ear.class).setAction(a), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT); }
    private Notification.Action button(int icon, String name, String a, int code) { return new Notification.Action.Builder(android.graphics.drawable.Icon.createWithResource(this, icon), name, act(a, code)).build(); }

    /** The same on the screen: the line, and the buttons with what each press on the headphones does. Closing it does not stop the review. */
    static void sheet(Activity a) {
        LinearLayout l = Ui.col(a);
        l.setPadding(Ui.dp(a, 16), 0, Ui.dp(a, 16), Ui.dp(a, 18));
        TextView count = Ui.text(a, "", 13, Ui.DIM), says = Ui.text(a, "", 22, Ui.TEXT), means = Ui.text(a, "", 16, Ui.DIM);
        says.setTypeface(Ui.medium());
        LinearLayout box = Ui.col(a);
        box.setGravity(Gravity.CENTER);
        box.setMinimumHeight(Ui.dp(a, 190));
        for (TextView t : new TextView[]{says, means}) { t.setGravity(Gravity.CENTER); Ui.add(box, t, 8); }
        l.addView(count);
        l.addView(box);
        TextView stop = Kit.textButton(a, "Pause", "Pause or go on", false, null);
        LinearLayout r1 = pair(a, Kit.textButton(a, "Missed it", "Missed it", false, v -> { if (now != null) now.missed(); }), Kit.textButton(a, "Got it", "Got it", true, v -> { if (now != null) now.got(); }));
        LinearLayout r2 = pair(a, Kit.textButton(a, "Hear it again", "Hear it again", false, v -> { if (now != null) now.again(); }), stop);
        Ui.add(l, r1, 8);
        Ui.add(l, r2, 14);
        TextView help = Ui.text(a, "On the headphones: one press is Got it, two presses are Missed it, back is Hear it again. It goes on with the screen off; without an answer a line stays due.", 13, Ui.DIM);
        l.addView(help);
        Dialog[] sh = new Dialog[1];
        stop.setOnClickListener(v -> { Ear e = now; if (e == null || e.over) Ui.dismiss(sh[0]); else if (e.paused) e.resume(); else e.pause(false); });
        Dialog d = sh[0] = Ui.sheet(a, "Review by ear", Ui.scroll(a, l), false);
        Runnable draw = () -> {
            Ear e = now;
            if (e == null) return;
            count.setText(e.count());
            says.setText(e.says());
            means.setText(e.means());
            stop.setText(e.over ? "Close" : e.paused ? "Go on" : "Pause");
            if (e.over) { r1.setVisibility(View.GONE); help.setVisibility(View.GONE); }
        };
        watch = draw;
        d.setOnDismissListener(x -> { if (watch == draw) watch = null; if (a instanceof MainActivity) ((MainActivity) a).changed(); });
        draw.run();
    }

    private static LinearLayout pair(Activity a, TextView x, TextView y) {
        LinearLayout r = Ui.row(a);
        for (TextView t : new TextView[]{x, y}) {
            t.setPadding(0, 0, 0, 0);
            t.setMinHeight(Ui.dp(a, 52));
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            if (t == y) p.leftMargin = Ui.dp(a, 8);
            r.addView(t, p);
        }
        return r;
    }

    // ---------------------------------------------------------------- the end
    private void close() {
        over = true;
        h.removeCallbacksAndMessages(null);
        presses.removeCallbacksAndMessages(null);
        waits = loading = false;
        try { unregisterReceiver(noisy); } catch (RuntimeException ignored) { }
        if (sound != null) { sound.close(); sound = null; }
        if (session != null) { session.setActive(false); session.release(); session = null; }
        if (am != null && focus != null) am.abandonAudioFocusRequest(focus);
        if (lock != null && lock.isHeld()) lock.release();
        for (File f : cut.values()) delete(f);
        cut.clear(); ready.clear(); asked.clear();
    }

    @Override public void onDestroy() {
        close();
        if (watch != null) watch.run();
        if (now == this) now = null;
        if (!lang.isEmpty()) Review.send(lang);
        stopForeground(STOP_FOREGROUND_REMOVE);
        super.onDestroy();
    }

    /** The phone's player and voices. */
    private static final class Phone implements Sound {
        private final Service s;
        private MediaPlayer mp;
        private TextToSpeech tts;
        private int state;                                              // of the voice: 0 starting, 1 there, -1 none
        private int turn;
        private Runnable first;                                         // waits for the voice
        private final Handler h = new Handler(Looper.getMainLooper());
        private final Map<String, Runnable> done = new HashMap<>();

        Phone(Service s) {
            this.s = s;
            tts = new TextToSpeech(s, st -> h.post(() -> {
                if (tts == null) return;
                state = st == TextToSpeech.SUCCESS ? 1 : -1;
                if (state < 0) Ui.toast(s, "The phone has no text-to-speech voice, so the meanings are not said. Install one in the phone's settings.");
                else {
                    tts.setAudioAttributes(attributes());
                    tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                        @Override public void onStart(String id) { }
                        @Override public void onDone(String id) { h.post(() -> over(id)); }
                        @Override public void onError(String id) { h.post(() -> over(id)); }
                    });
                }
                Runnable f = first; first = null;
                if (f != null) f.run();
            }));
        }

        private void over(String id) { Runnable r = done.remove(id); if (r != null) r.run(); }

        @Override public void play(File f, Runnable then) {
            stop();
            try {
                MediaPlayer p = mp = new MediaPlayer();
                p.setAudioAttributes(attributes());
                p.setDataSource(f.getPath());
                p.setOnCompletionListener(x -> { if (mp == p) { stop(); then.run(); } });
                p.prepare();
                p.start();
            } catch (IOException | RuntimeException e) { stop(); h.postDelayed(then, 300); }
        }

        @Override public void say(String text, String lang, Runnable then) {
            stop();
            int my = turn;
            if (state == 0) { first = () -> { if (my == turn) say(text, lang, then); }; return; }
            int can = state < 0 ? TextToSpeech.LANG_NOT_SUPPORTED : tts.setLanguage(new Locale(lang));
            if (can == TextToSpeech.LANG_MISSING_DATA || can == TextToSpeech.LANG_NOT_SUPPORTED) { h.postDelayed(() -> { if (my == turn) then.run(); }, 600); return; }
            String id = "e" + my;
            done.put(id, then);
            if (tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, id) != TextToSpeech.SUCCESS) over(id);
        }

        @Override public void stop() {
            turn++;
            first = null;
            done.clear();
            if (mp != null) { MediaPlayer p = mp; mp = null; try { p.stop(); } catch (RuntimeException ignored) { } p.release(); }
            if (tts != null && state > 0) tts.stop();
        }

        @Override public void close() { stop(); h.removeCallbacksAndMessages(null); if (tts != null) { tts.shutdown(); tts = null; } }
    }
}
