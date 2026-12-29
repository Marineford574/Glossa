package com.batchmine.pocket;

import android.content.SharedPreferences;
import android.media.MediaPlayer;
import android.media.PlaybackParams;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.batchmine.pocket.core.Book;
import com.batchmine.pocket.core.Json;
import com.batchmine.pocket.core.PcLink;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The audiobook of a book from the PC (22 Dec 2026), with the text lighting up as it is read: the PC knows when each word is said
 * (Reader → Audiobook there), the phone keeps those times and a small copy of the sound, so it works with the PC off. The sound can also
 * play straight from the PC. With the screen off it goes on in headphone mode (Listen), and your place is kept in step with the PC.
 */
final class Audiobook {
    /** What the reader does for it. */
    interface Page {
        /** The word at FROM..TO of paragraph P of chapter C is being read (FROM < 0: only the paragraph is known). */
        void light(int c, int p, int from, int to);
        void quiet();
        int[] here();                                        // {chapter, first paragraph on the screen}
        void phoneVoice();
        void toVoice();
        void bookChanged();
    }

    private final Reader a;
    private final App app = App.get();
    private final SharedPreferences sp = app.prefs();
    private final Book book;
    private final Page page;
    private final String key;
    private final Handler tick = new Handler(Looper.getMainLooper());

    private Map<String, Object> info;                        // what the PC said about the sound (without the times)
    private int[] ch = new int[0], para = ch, off = ch, at = ch;   // each word that is read: where it is, and when (1/100 s)
    private boolean words;                                   // each word is known (else only a place now and then)
    private boolean loaded, asking, changed, prepared, want;
    private MediaPlayer mp;
    private int now = -1, dur, startAt;
    private String playing = "";                             // the address that plays

    private final LinearLayout bar;
    private final ImageView play;
    private final TextView time, back;

    Audiobook(Reader a, Book book, Page page) {
        this.a = a; this.book = book; this.page = page;
        key = book.id.startsWith("pc") ? book.id.substring(2) : "";
        bar = Ui.row(a);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBackgroundColor(Ui.BG);
        bar.setPadding(Ui.dp(a, 8), Ui.dp(a, 6), Ui.dp(a, 8), 0);
        bar.setVisibility(View.GONE);
        bar.addView(button(R.drawable.ic_pl_prev, "The sentence before", v -> sentence(-1)));
        play = button(R.drawable.ic_pl_play, "Play", v -> toggle());
        play.setBackground(Ui.press(Ui.ACCENT, 0, Ui.dp(a, 99)));
        play.setColorFilter(Ui.ON_ACC);
        bar.addView(play);
        bar.addView(button(R.drawable.ic_pl_next, "The next sentence", v -> sentence(1)));
        time = Ui.text(a, "", 13, Ui.DIM);
        time.setSingleLine(true);
        time.setPadding(Ui.dp(a, 8), 0, Ui.dp(a, 4), 0);
        bar.addView(time, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        back = Ui.small(a, "To the voice", v -> page.toVoice());
        back.setVisibility(View.GONE);
        bar.addView(back);
        bar.addView(button(R.drawable.ic_pl_tune, "Audiobook options", v -> menu()));
        bar.addView(button(R.drawable.ic_pl_close, "Close the audiobook", v -> close()));
    }

    private ImageView button(int res, String what, View.OnClickListener l) {
        ImageView iv = Ui.icon(a, res, 22, Ui.TEXT);
        int p = Ui.dp(a, 11);
        iv.setPadding(p, p, p, p);
        iv.setBackground(Ui.press(0x00000000, 0, Ui.dp(a, 99)));
        iv.setContentDescription(what);
        iv.setOnClickListener(l);
        iv.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(a, 44), Ui.dp(a, 44)));
        return iv;
    }

    View view() { return bar; }

    boolean open() { return bar.getVisibility() == View.VISIBLE; }

    boolean playing() { try { return mp != null && prepared && mp.isPlaying(); } catch (IllegalStateException e) { return false; } }

    /** Whether you left the place that is read (then a button takes you back to it). */
    void away(boolean on) {
        back.setVisibility(on && open() ? View.VISIBLE : View.GONE);
        if (mp != null) time.setText(clock());
    }

    private String clock() { return Ui.time(position() / 1000.0) + (back.getVisibility() == View.VISIBLE ? "" : " / " + Ui.time(dur / 1000.0)); }

    // ---------------------------------------------------------------- what is kept on the phone
    private static File dir() {
        File d = new File(App.get().getFilesDir(), "bookaudio");
        //noinspection ResultOfMethodCallIgnored
        d.mkdirs();
        return d;
    }

    private static File sound(String key) { return new File(PcPods.audioDir(), "book_" + key + ".ogg"); }

    private static File facts(String key) { return new File(dir(), key + ".json"); }

    private boolean here() { return sound(key).length() > 1000; }

    /** The book ID was deleted: its sound goes too. */
    @SuppressWarnings("ResultOfMethodCallIgnored")
    static void forget(String id) {
        if (!id.startsWith("pc")) return;
        sound(id.substring(2)).delete();
        facts(id.substring(2)).delete();
    }

    /** The times of the words as the PC sends them: for each chapter [paragraph, character, 1/100 s, …]. */
    private void take(Map<String, Object> m) {
        List<Object> cs = Json.arr(m.get("times"));
        int n = 0;
        for (Object c : cs) n += Json.arr(c).size() / 3;
        int[] c1 = new int[n], p1 = new int[n], o1 = new int[n], t1 = new int[n];
        int k = 0;
        for (int c = 0; c < cs.size() && c < book.chapters.size(); c++) {
            List<Object> x = Json.arr(cs.get(c));
            List<String> ps = book.chapters.get(c).paras;
            for (int i = 0; i + 2 < x.size(); i += 3) {
                int p = (int) Json.num(x.get(i), 0), o = (int) Json.num(x.get(i + 1), 0);
                if (p >= ps.size() || o >= ps.get(p).length()) continue;              // the book was changed on the PC since
                c1[k] = c; p1[k] = p; o1[k] = o; t1[k++] = (int) Json.num(x.get(i + 2), 0);
            }
        }
        int[] ch2 = java.util.Arrays.copyOf(c1, k), pa2 = java.util.Arrays.copyOf(p1, k), of2 = java.util.Arrays.copyOf(o1, k), at2 = java.util.Arrays.copyOf(t1, k);
        boolean w = Boolean.TRUE.equals(m.get("words"));
        Map<String, Object> rest = new LinkedHashMap<>(m);
        rest.remove("times");
        app.post(() -> { ch = ch2; para = pa2; off = of2; at = at2; words = w; info = rest; now = -1; });
    }

    /** Asks the PC about this book's audiobook; the times and the book's text are kept. False: it has none, or did not answer. */
    private boolean ask(int wait) {
        PcLink pc = app.pc();
        if (pc == null) return false;
        try {
            Map<String, Object> m = pc.get("/api/pocket/bookaudio?key=" + key, wait);
            if (!Boolean.TRUE.equals(m.get("have"))) return false;
            Book b = Book.fromJson(pc.get("/api/pocket/book?key=" + key + "&verse=1", 60000));     // the text the times belong to
            boolean other = !same(b, book);
            if (other) {
                b.id = book.id;
                if (b.lang.isEmpty()) b.lang = book.lang;
                b.write(new File(app.dir("books"), b.id + ".json"));
            }
            Files.write(facts(key).toPath(), Json.write(m).getBytes(StandardCharsets.UTF_8));
            place(Json.num(m.get("pos"), 0));
            if (other) changed = true;                       // the page is opened again with the text of now
            else take(m);
            return true;
        } catch (IOException | RuntimeException e) { return false; }
    }

    private static boolean same(Book x, Book y) {
        if (x.chapters.size() != y.chapters.size()) return false;
        for (int i = 0; i < x.chapters.size(); i++) if (!x.chapters.get(i).paras.equals(y.chapters.get(i).paras)) return false;
        return true;
    }

    /** The PC's place counts when you went on listening there since we last spoke. */
    private void place(double pc) {
        float known = sp.getFloat("abpc_" + key, 0);
        if (pc > 0 && Math.abs(pc - known) > 2) sp.edit().putFloat(posKey(), (float) pc).putFloat("abpc_" + key, (float) pc).apply();
    }

    private String posKey() { return "vpos_" + sound(key).getName(); }

    // ---------------------------------------------------------------- opening it
    /** The Listen button. NONE runs when this book has no audiobook (the phone's voice then). */
    void listen(Runnable none) {
        if (open()) { toggle(); return; }
        if (key.isEmpty() || book.manga) { none.run(); return; }
        if (asking) return;
        asking = true;
        app.bg(() -> {
            boolean ok = facts(key).isFile();
            if (ok && !loaded) try { take(Json.obj(Json.parse(new String(Files.readAllBytes(facts(key).toPath()), StandardCharsets.UTF_8)))); }
            catch (IOException | RuntimeException e) { ok = false; }
            boolean fresh = ask(ok ? 2500 : 8000);
            boolean have = ok || fresh;
            app.post(() -> {
                asking = false;
                if (a.isFinishing()) return;
                if (changed) { page.bookChanged(); return; }
                loaded = have;
                if (!have) none.run();
                else if (here()) start(null);
                else choose();
            });
        });
    }

    private String size() {
        double d = Json.num(info.get("dur"), 0);
        int kb = kb();
        return d > 0 ? "about " + Ui.size((long) (d * kb * 1000 / 8)) : "";
    }

    private static int kb() { int k = PcPods.kb(); return k > 0 ? k : 48; }

    private String length() { return Ui.time(Json.num(info == null ? null : info.get("dur"), 0)); }

    private boolean synced() { return at.length > 0; }

    private void choose() {
        Menu m = new Menu(a, "Listen");
        m.head("The audiobook · " + length());
        m.item(R.drawable.ic_mn_down, "Copy it to the phone", "Then it plays with the PC off too", size(), this::copy);
        m.item(R.drawable.ic_pl_play, "Play it from the PC now", null, null, () -> start(null));
        if (!synced()) sync(m);
        m.head("Without it");
        m.item(R.drawable.ic_rd_listen, "The phone's voice", null, null, page::phoneVoice);
        m.show();
    }

    private void sync(Menu m) {
        m.item(R.drawable.ic_mn_lyrics, "Light up the text as it is read", "The PC has not matched the voice with the text yet. A long book takes it a while.", null, () -> app.bg(() -> {
            String said;
            try {
                PcLink pc = app.pc();
                if (pc == null) throw new IOException("no PC is linked");
                Map<String, Object> b = new LinkedHashMap<>();
                b.put("key", key);
                Map<String, Object> r = pc.post("/api/reader/audiosync", b, 20000);
                said = Boolean.TRUE.equals(r.get("queued")) ? "The PC does it after what it is doing now" : "The PC is matching the voice with the text. Tap Listen again when it has finished.";
            } catch (IOException e) { said = "Not started: " + MainActivity.explain(e); }
            String s = said;
            app.post(() -> Ui.toast(a, s));
        }));
    }

    private void copy() {
        String lang = book.lang, id = Json.str(info.get("id"), ""), title = book.title, k = key;
        Runnable go = () -> {
            Jobs.add(a, new Jobs.Job("ab:" + k, title + " · audiobook", j -> {
                Map<String, Object> q = new LinkedHashMap<>();
                q.put("id", id); q.put("lang", lang); q.put("kb", kb());
                PcPods.get(j, PcPods.ask(j, q, "The PC makes it small"), sound(k));
            }));
            Ui.toast(a, "Copying to the phone. You can go on reading; tap Listen when it is there.");
        };
        if (!PcPods.metered(a)) go.run();
        else Ui.dialog(a).setTitle("You are on mobile data").setMessage("Copy the audiobook over it? " + size()).setPositiveButton("Copy now", (d, w) -> go.run()).setNegativeButton("Not now", null).show();
    }

    static boolean here(String key) { return sound(key).length() > 1000 && facts(key).isFile(); }

    /** The audiobook of the PC's book KEY to the phone, with the times of its words, without the book being open (24 Dec 2026). */
    static Jobs.Job along(String key, String title, String lang) {
        return new Jobs.Job("ab:" + key, title + " · audiobook", j -> {
            App app = App.get();
            PcLink pc = app.pc();
            if (pc == null) throw new IOException("the PC is not linked any more");
            Map<String, Object> m = pc.get("/api/pocket/bookaudio?key=" + key, 30000);
            if (!Boolean.TRUE.equals(m.get("have"))) throw new IOException("The PC has no audiobook of it");
            PcWork.book(j, key, lang);                                    // the text the times belong to
            Files.write(facts(key).toPath(), Json.write(m).getBytes(StandardCharsets.UTF_8));
            Map<String, Object> q = new LinkedHashMap<>();
            q.put("id", Json.str(m.get("id"), "")); q.put("lang", lang); q.put("kb", kb());
            PcPods.get(j, PcPods.ask(j, q, "The PC makes it small"), sound(key));
        });
    }

    // ---------------------------------------------------------------- playing
    /** Opens the bar and plays: from FROM {chapter, paragraph}, else from where you stopped, else from the page you are on. */
    private void start(int[] from) {
        bar.setVisibility(View.VISIBLE);
        if (from != null) startAt = timeOf(from[0], from[1], 0);
        else {
            startAt = Math.round(sp.getFloat(posKey(), 0) * 1000);
            if (startAt < 1000) { int[] h = page.here(); startAt = timeOf(h[0], h[1], 0); }
        }
        want = true;
        open(here() ? Uri.fromFile(sound(key)).toString() : streamed());
    }

    private String streamed() { String s = Stream.resolve(Stream.SCHEME + Json.str(info == null ? null : info.get("id"), "")); return s == null ? "" : s; }

    private void open(String uri) {
        release();
        if (uri.isEmpty()) { Ui.toast(a, "The PC is not linked any more"); close(); return; }
        playing = uri;
        time.setText("…");
        mp = new MediaPlayer();
        MediaPlayer me = mp;
        try {
            mp.setAudioAttributes(new android.media.AudioAttributes.Builder().setUsage(android.media.AudioAttributes.USAGE_MEDIA).setContentType(android.media.AudioAttributes.CONTENT_TYPE_SPEECH).build());
            mp.setDataSource(a, Uri.parse(uri));
            mp.setOnPreparedListener(p -> {
                if (p != mp) return;
                prepared = true;
                louder();
                dur = p.getDuration();
                p.seekTo(startAt);
                if (want) play(); else shown();
            });
            mp.setOnCompletionListener(p -> { if (p == mp) { want = false; save(); shown(); } });
            mp.setOnErrorListener((p, what, extra) -> {
                if (p != me || p != mp) return true;
                Ui.toast(a, uri.startsWith("file") ? "The copy of the audiobook cannot play. Remove it and copy it again." : "The sound does not come from the PC. Is it still on?");
                close();
                return true;
            });
            mp.prepareAsync();
        } catch (IOException | RuntimeException e) { app.report("Could not open the audiobook", e); Ui.toast(a, "Could not open the audiobook"); close(); }
    }

    private android.media.audiofx.LoudnessEnhancer amp;

    /** "Volume boost" of the audiobook: Android's own amplifier, which also holds back the tops. */
    private void louder() {
        float b = Loud.boost(Loud.BOOK);
        try {
            if (amp == null && b > 1f && mp != null) amp = new android.media.audiofx.LoudnessEnhancer(mp.getAudioSessionId());
            if (amp != null) { amp.setTargetGain((int) Math.round(2000 * Math.log10(b))); amp.setEnabled(b > 1f); }
        } catch (RuntimeException ignored) { /* a phone without it: as loud as it was */ }
    }

    private float speed() { return Speeds.book(book.id); }

    private void play() {
        want = true;
        held = false;
        if (!prepared) return;
        try {
            android.media.AudioManager am = (android.media.AudioManager) a.getSystemService(android.content.Context.AUDIO_SERVICE);
            if (focus == null) focus = new android.media.AudioFocusRequest.Builder(android.media.AudioManager.AUDIOFOCUS_GAIN)
                    .setOnAudioFocusChangeListener(this::focus).build();
            am.requestAudioFocus(focus);
            mp.start();
            if (speed() != 1f) mp.setPlaybackParams(new PlaybackParams().setSpeed(speed()));
        } catch (RuntimeException ignored) { }
        shown();
        tick.removeCallbacksAndMessages(null);
        tick.post(this::tick);
    }

    private android.media.AudioFocusRequest focus;
    private boolean held;                                    // stopped by a call or a voice message, not by you: it goes on when that is over

    /** Another app wants the sound, or gives it back. */
    private void focus(int c) {
        if (c == android.media.AudioManager.AUDIOFOCUS_GAIN) { if (held && open()) play(); return; }
        if (c != android.media.AudioManager.AUDIOFOCUS_LOSS && c != android.media.AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) return;
        boolean on = held || playing();
        pause();
        held = on && c == android.media.AudioManager.AUDIOFOCUS_LOSS_TRANSIENT;
    }

    void pause() {
        held = false;
        want = false;
        try { if (playing()) mp.pause(); } catch (IllegalStateException ignored) { }
        tick.removeCallbacksAndMessages(null);
        nod.stop();
        save();
        shown();
    }

    void toggle() { if (playing() || want && !prepared) pause(); else play(); }

    private int position() { try { return mp != null && prepared ? mp.getCurrentPosition() : startAt; } catch (IllegalStateException e) { return startAt; } }

    private void shown() {
        boolean on = playing();
        play.setImageResource(on ? R.drawable.ic_pl_pause : R.drawable.ic_pl_play);
        play.setContentDescription(on ? "Pause" : "Play");
        time.setText(clock());
    }

    private final Nod nod = new Nod(App.get(), v -> { try { if (mp != null) mp.setVolume(v, v); } catch (IllegalStateException ignored) { } });

    private void tick() {
        if (!playing()) return;
        if (Listen.sleepAt > 0 && System.currentTimeMillis() >= Listen.sleepAt) { Listen.sleepAt = 0; pause(); Ui.toast(a, "Sleep timer: stopped here"); return; }
        nod.step();
        light(position());
        String t = clock();
        if (!t.contentEquals(time.getText())) time.setText(t);
        tick.postDelayed(this::tick, 100);
    }

    /** The last word that began by MS: its number, or -1. */
    private int wordAt(int ms) {
        int lo = 0, hi = at.length - 1, r = -1, t = ms / 10;
        while (lo <= hi) { int m = (lo + hi) >>> 1; if (at[m] <= t) { r = m; lo = m + 1; } else hi = m - 1; }
        return r;
    }

    private void light(int ms) {
        int k = wordAt(ms + 40);
        if (k < 0 || k == now) return;
        now = k;
        show(k);
    }

    private void show(int k) {
        if (!words) { page.light(ch[k], para[k], -1, -1); return; }
        String s = book.chapters.get(ch[k]).paras.get(para[k]);
        int end = off[k];
        int next = k + 1 < at.length && ch[k + 1] == ch[k] && para[k + 1] == para[k] && off[k + 1] > off[k] ? off[k + 1] : s.length();
        while (end < next && !Character.isWhitespace(s.charAt(end)) && end - off[k] < 40) end++;
        page.light(ch[k], para[k], off[k], end);
    }

    /** Lights the place up again (the page was drawn anew). */
    void again() { if (open() && now >= 0 && now < at.length) show(now); }

    /** When paragraph P of chapter C is read from character O (ms); 0 when that is not known. */
    private int timeOf(int c, int p, int o) {
        for (int i = 0; i < at.length; i++) if (ch[i] > c || ch[i] == c && (para[i] > p || para[i] == p && off[i] >= o)) return at[i] * 10;
        return 0;
    }

    /** Reads from character O of paragraph P on. */
    void from(int p, int c, int o) {
        int t = Math.max(0, timeOf(c, p, o) - 60);
        seek(t);
        page.toVoice();
        if (!playing()) play();
    }

    boolean knows() { return open() && synced(); }

    private void seek(int ms) {
        startAt = Math.max(0, ms);
        try { if (mp != null && prepared) mp.seekTo(startAt); } catch (IllegalStateException ignored) { }
        now = -1;
        light(startAt);
        shown();
    }

    /** Whether a sentence begins with word K. */
    private boolean begins(int k) {
        if (k == 0 || ch[k] != ch[k - 1] || para[k] != para[k - 1]) return true;
        String s = book.chapters.get(ch[k]).paras.get(para[k]);
        for (int i = off[k] - 1; i >= off[k - 1]; i--) {
            char c = s.charAt(i);
            if (".!?…。！？".indexOf(c) >= 0) return true;
            if (Character.isLetterOrDigit(c)) return false;
        }
        return false;
    }

    private void sentence(int dir) {
        int ms = position(), k = wordAt(ms);
        if (at.length == 0) { seek(ms + dir * 15000); return; }
        if (dir > 0) { for (k++; k < at.length && !begins(k); k++) { } if (k >= at.length) return; }
        else {
            k = Math.max(0, k);
            while (k > 0 && !begins(k)) k--;
            if (ms - at[k] * 10 < 1500 && k > 0) for (k--; k > 0 && !begins(k); k--) { }         // early in a sentence: the one before it
        }
        seek(at[k] * 10 - 60);
        page.toVoice();
    }

    /** The sound of characters FROM..TO of a paragraph for a card: {start, end} in seconds; null when it is not on the phone or not known. */
    double[] clip(int c, int p, int from, int to) {
        if (!words || !here()) return null;
        int first = -1, last = -1;
        for (int i = 0; i < at.length; i++) if (ch[i] == c && para[i] == p && off[i] >= from && off[i] < to) { if (first < 0) first = i; last = i; }
        if (first < 0) return null;
        double end = last + 1 < at.length ? Math.min(at[last + 1] / 100.0, at[last] / 100.0 + 2) : at[last] / 100.0 + 1;
        return end - at[first] / 100.0 > 30 ? null : new double[]{at[first] / 100.0, end};
    }

    Uri soundUri() { return Uri.fromFile(sound(key)); }

    // ---------------------------------------------------------------- the options
    private void menu() {
        Menu m = new Menu(a, "Audiobook · " + length());
        float[] sv = {0.7f, 0.85f, 1f, 1.15f, 1.3f, 1.5f};
        String[] sn = {"0.7", "0.85", "1", "1.15", "1.3", "1.5"};
        int cur = 2;
        for (int i = 0; i < sv.length; i++) if (Math.abs(sv[i] - speed()) < 0.01f) cur = i;
        Menu.segRow(m.group(), "Speed", sn, cur, i -> {
            Speeds.book(book.id, sv[i]);
            try { if (playing()) mp.setPlaybackParams(new PlaybackParams().setSpeed(sv[i])); } catch (RuntimeException ignored) { }
        });
        m.item(R.drawable.ic_pl_speed, "This speed for every audiobook", "Otherwise each book keeps its own", null, () -> { Speeds.allBooks(speed()); Ui.toast(a, "Every audiobook plays at " + Player.speedLabel(speed())); });
        int loud = 0;
        for (int i = 0; i < Loud.STEPS.length; i++) if (Math.abs(Loud.STEPS[i] - Loud.boost(Loud.BOOK)) < 0.01f) loud = i;
        Menu.segRow(m.group(), "Volume boost", Loud.NAMES, loud, i -> { sp.edit().putFloat("loud_boost_" + Loud.BOOK, Loud.STEPS[i]).apply(); louder(); });
        int left = (int) Math.max(0, (Listen.sleepAt - System.currentTimeMillis() + 59999) / 60000);
        m.item(R.drawable.ic_mn_moon, "Sleep timer", null, left > 0 ? left + " min left" : "off", this::sleep);
        if (!key.isEmpty() && here()) m.item(R.drawable.ic_mn_queue, "Add to the listening queue", "With podcasts and episodes, one after the other", null, () -> Later.put(a, () -> Later.book(key, book.title, book.lang), false, null));
        if (synced()) m.item(R.drawable.ic_nav_book, "Read from the page I am on", null, null, () -> { int[] h = page.here(); from(h[1], h[0], 0); });
        else sync(m);
        m.head("");
        if (here()) m.item(R.drawable.ic_mn_trash, "Remove the sound from the phone", "It can still play from the PC", Ui.size(sound(key).length()), () -> {
            close();
            //noinspection ResultOfMethodCallIgnored
            sound(key).delete();
            Ui.toast(a, "Removed from the phone");
        });
        else m.item(R.drawable.ic_mn_down, "Copy it to the phone", "Then it plays with the PC off too", size(), this::copy);
        m.item(R.drawable.ic_rd_listen, "The phone's voice instead", null, null, () -> { close(); page.phoneVoice(); });
        m.show();
    }

    private void sleep() {
        int[] min = {0, 5, 10, 15, 30, 45, 60, 90};
        String[] n = new String[min.length];
        n[0] = "Off";
        for (int i = 1; i < min.length; i++) n[i] = min[i] + " minutes";
        Ui.choose(a, "Sleep timer", n, Listen.sleepAt > 0 ? -1 : 0, k -> {
            Listen.sleepEnd = false;
            Listen.sleepAt = k == 0 ? 0 : System.currentTimeMillis() + min[k] * 60000L;
            Ui.toast(a, k == 0 ? "Sleep timer off" : "Stops in " + min[k] + " minutes" + Nod.SAYS);
        });
    }

    // ---------------------------------------------------------------- stopping, the screen going off
    private void save() {
        if (!prepared) return;
        float s = position() / 1000f;
        sp.edit().putFloat(posKey(), s).putLong("vpost_" + sound(key).getName(), System.currentTimeMillis()).apply();
        PcLink pc = app.pc();
        if (pc == null) return;
        app.bg(() -> {
            try {
                Map<String, Object> b = new LinkedHashMap<>();
                b.put("key", key); b.put("pos", (double) Math.round(s * 10) / 10);
                pc.post("/api/reader/audio", b, 4000);
                sp.edit().putFloat("abpc_" + key, s).apply();
            } catch (IOException ignored) { }                // the PC is off: it hears of it the next time
        });
    }

    private void release() {
        tick.removeCallbacksAndMessages(null);
        nod.stop();
        if (amp != null) { try { amp.release(); } catch (RuntimeException ignored) { } amp = null; }
        if (mp != null) { try { mp.release(); } catch (RuntimeException ignored) { } }
        mp = null;
        held = false;
        prepared = false;
        now = -1;
        if (focus != null) ((android.media.AudioManager) a.getSystemService(android.content.Context.AUDIO_SERVICE)).abandonAudioFocusRequest(focus);
    }

    void close() {
        if (open()) save();
        release();
        want = false;
        bar.setVisibility(View.GONE);
        page.quiet();
    }

    /** The reader goes to the back: a playing audiobook goes on in headphone mode. */
    void onPause() {
        if (!open()) return;
        if (!playing() || a.isFinishing() || a.isChangingConfigurations() || !sp.getBoolean("headphone_mode", true)) { if (open()) pause(); return; }
        int n = 0;
        int[] s = new int[Math.min(at.length, 15000)];
        for (int k = 0; k < at.length && n < s.length; k++) if (begins(k)) s[n++] = at[k];
        double[] st = new double[n], en = new double[n];
        for (int k = 0; k < n; k++) { st[k] = s[k] / 100.0; en[k] = k + 1 < n ? s[k + 1] / 100.0 : st[k] + 5; }
        startAt = position();
        Listen.of = book.lang;
        Listen.start(a, sound(key).getPath(), playing, startAt, speed(), book.title, st, en, null, book.id);
        save();
        release();
    }

    /** Back in the reader: it takes the sound over again. */
    void onResume() {
        if (!open()) return;
        int[] got = Listen.takeOver(sound(key).getPath());
        if (got != null) { startAt = got[0]; want = got[1] == 1; }
        else if (mp != null) return;
        else { startAt = Math.round(sp.getFloat(posKey(), startAt / 1000f) * 1000); want = false; }
        open(playing);
        light(startAt);
    }

    void onDestroy() { if (open()) save(); release(); }
}
