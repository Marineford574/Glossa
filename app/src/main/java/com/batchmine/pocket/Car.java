package com.batchmine.pocket;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.media.MediaDescription;
import android.media.browse.MediaBrowser.MediaItem;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.net.Uri;
import android.os.Bundle;
import android.os.Process;
import android.service.media.MediaBrowserService;

import com.batchmine.pocket.core.Json;
import com.batchmine.pocket.core.Lang;
import com.batchmine.pocket.core.Plain;
import com.batchmine.pocket.core.Subs;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * In the car (25 Dec 2026): Android Auto lists the podcasts and audiobooks that are on the phone, and plays them through headphone mode (Listen).
 * Only what is copied is shown: the PC is not in the car. The car keeps one media session for as long as it is connected, so Listen plays under
 * that one instead of its own while this is here.
 */
public final class Car extends MediaBrowserService {
    static Car now;
    private static final String ROOT = "root", LAST = "last", PODS = "pods", BOOKS = "books", SHOW = "show:", EP = "ep:", BOOK = "book:";
    private static final int MOST = 200;

    /** What the buttons in the car do; Listen adds what it can while it plays. */
    static class Keys extends MediaSession.Callback {
        private final Context c;
        Keys(Context c) { this.c = c; }
        @Override public void onPlayFromMediaId(String id, Bundle b) { if (!play(c, id)) none(); }
        @Override public void onPlayFromSearch(String q, Bundle b) { String id = find(q); if (id == null || !play(c, id)) none(); }
        @Override public void onPlay() { onPlayFromSearch("", null); }                             // nothing plays: the one you heard last goes on
    }

    MediaSession session;

    @Override public void onCreate() {
        super.onCreate();
        now = this;
        Listen l = Listen.now;
        if (l != null && l.session() != null) session = l.session();
        else { session = new MediaSession(this, "Glossa in the car"); idle(); }
        setSessionToken(session.getSessionToken());
    }

    @Override public void onDestroy() {
        now = null;
        Listen l = Listen.now;
        if (l == null || l.session() != session) session.release();                    // (else it goes on playing with it, and lets it go at its end)
        super.onDestroy();
    }

    /** Nothing plays: the buttons start the last one again. */
    void idle() {
        session.setActive(false);                                  // (the headphones' buttons are not ours while nothing plays)
        session.setCallback(new Keys(this));
        session.setPlaybackState(can(new PlaybackState.Builder()).setState(PlaybackState.STATE_STOPPED, 0, 0f).build());
    }

    private static PlaybackState.Builder can(PlaybackState.Builder b) {
        return b.setActions(PlaybackState.ACTION_PLAY | PlaybackState.ACTION_PLAY_FROM_MEDIA_ID | PlaybackState.ACTION_PLAY_FROM_SEARCH);
    }

    private static void none() {
        if (now != null) now.session.setPlaybackState(can(new PlaybackState.Builder()).setErrorMessage("Not on the phone. Copy podcasts or audiobooks to it before you leave.").setState(PlaybackState.STATE_ERROR, 0, 0f).build());
    }

    // ---------------------------------------------------------------- the lists
    /** Android Auto, the car's own Android, the Assistant and a watch may look; other apps not. */
    static boolean may(Context c, String pkg, int uid) {
        if (uid == Process.myUid() || uid == Process.SYSTEM_UID) return true;
        String[] of = c.getPackageManager().getPackagesForUid(uid);
        if (of == null || !java.util.Arrays.asList(of).contains(pkg)) return false;
        return pkg.equals("com.google.android.projection.gearhead") || pkg.startsWith("com.android.car.") || pkg.startsWith("com.google.android.car.")
                || pkg.equals("com.google.android.googlequicksearchbox") || pkg.equals("com.google.android.carassistant") || pkg.equals("com.google.android.wearable.app");
    }

    @Override public BrowserRoot onGetRoot(String pkg, int uid, Bundle hints) {
        if (!may(this, pkg, uid) || hints != null && hints.getBoolean(BrowserRoot.EXTRA_RECENT, false)) return null;
        Bundle b = new Bundle();
        b.putBoolean("android.media.browse.SEARCH_SUPPORTED", false);
        b.putInt("android.media.browse.CONTENT_STYLE_BROWSABLE_HINT", 1);               // lists, not tiles: the names are what you go by
        b.putInt("android.media.browse.CONTENT_STYLE_PLAYABLE_HINT", 1);
        return new BrowserRoot(ROOT, b);
    }

    @Override public void onLoadChildren(String id, Result<List<MediaItem>> r) {
        r.detach();
        App.get().bg(() -> {
            List<MediaItem> l;
            try { l = children(id); } catch (RuntimeException e) { App.get().report("In the car: the list", e); l = new ArrayList<>(); }
            r.sendResult(l);
        });
    }

    static List<MediaItem> children(String id) {
        List<MediaItem> out = new ArrayList<>();
        if (id.equals(ROOT)) {
            out.add(folder(LAST, "Go on", "", R.drawable.ic_pl_replay));
            out.add(folder(PODS, "Podcasts", "", R.drawable.ic_rd_listen));
            out.add(folder(BOOKS, "Audiobooks", "", R.drawable.ic_nav_book));
        } else if (id.equals(PODS)) {
            boolean many = App.get().usedLangs().size() > 1;
            for (String l : App.get().usedLangs()) for (PcPods.Show s : PcPods.shows(l)) if (s.copies() > 0)
                out.add(folder(SHOW + l + ":" + s.id, s.title, (many ? Lang.name(l) + " · " : "") + (s.copies() == 1 ? "1 episode" : s.copies() + " episodes"), 0));
        } else if (id.startsWith(SHOW)) {
            String l = id.substring(SHOW.length()).replaceFirst(":.*", ""), show = id.substring(SHOW.length() + l.length() + 1);
            for (PcPods.Show s : PcPods.shows(l)) if (s.id.equals(show)) for (PcPods.Ep e : s.eps) if (e.copy && out.size() < MOST) out.add(item(e, false));
        } else if (id.equals(BOOKS)) {
            for (String k : books()) out.add(item(k));
        } else if (id.equals(LAST)) {
            List<Object[]> all = new ArrayList<>();
            SharedPreferences sp = App.get().prefs();
            for (String l : App.get().usedLangs()) for (PcPods.Show s : PcPods.shows(l)) {
                PcPods.Ep best = null;                                                     // of each podcast the one to go on with
                for (PcPods.Ep e : s.eps) if (e.copy && e.started() && (best == null || e.touched > best.touched)) best = e;
                if (best == null) for (PcPods.Ep e : s.eps) if (e.copy && !e.done) { best = e; break; }
                if (best != null) all.add(new Object[]{best.started() ? best.touched : 0L, item(best, true)});
            }
            for (String k : books()) all.add(new Object[]{sp.getLong("vpost_book_" + k + ".ogg", 0), item(k)});
            all.sort((x, y) -> Long.compare((Long) y[0], (Long) x[0]));
            for (Object[] o : all) if (out.size() < 30) out.add((MediaItem) o[1]);
        }
        if (out.isEmpty()) out.add(folder("none", id.equals(BOOKS) ? "No audiobook on the phone" : "Nothing on the phone yet", id.equals(BOOKS) ? "Open the book in Glossa and copy its audiobook" : "Copy episodes in Glossa: Watch → Podcasts", 0));
        return out;
    }

    private static MediaItem folder(String id, String title, String sub, int icon) {
        MediaDescription.Builder b = new MediaDescription.Builder().setMediaId(id).setTitle(title);
        if (!sub.isEmpty()) b.setSubtitle(sub);
        if (icon != 0) b.setIconUri(Uri.parse("android.resource://" + App.get().getPackageName() + "/drawable/" + App.get().getResources().getResourceEntryName(icon)));
        return new MediaItem(b.build(), MediaItem.FLAG_BROWSABLE);
    }

    private static MediaItem playable(String id, String title, String sub, double part, boolean done) {
        Bundle x = new Bundle();
        x.putInt("android.media.extra.PLAYBACK_STATUS", done ? 2 : part > 0 ? 1 : 0);                 // the car draws how far you are
        if (part > 0 && !done) x.putDouble("androidx.media.MediaItem.Extras.COMPLETION_PERCENTAGE", Math.min(1, part));
        return new MediaItem(new MediaDescription.Builder().setMediaId(id).setTitle(title).setSubtitle(sub).setExtras(x).build(), MediaItem.FLAG_PLAYABLE);
    }

    private static MediaItem item(PcPods.Ep e, boolean show) {
        String left = e.done ? "Heard" : e.started() && e.dur > e.pos ? MainActivity.hm((int) (e.dur - e.pos)) + " left" : e.dur > 0 ? MainActivity.hm((int) e.dur) : "";
        return playable(EP + e.here.getName(), e.title, show ? e.show.title + (left.isEmpty() ? "" : " · " + left) : left, e.dur > 0 && e.started() ? e.pos / e.dur : 0, e.done);
    }

    private static MediaItem item(String key) {
        float at = App.get().prefs().getFloat("vpos_book_" + key + ".ogg", 0);
        return playable(BOOK + key, title(key), at > 60 ? "At " + Ui.time(at) : "Audiobook", at > 60 ? 0.01 : 0, false);
    }

    /** The PC keys of the books whose sound is on the phone. */
    static List<String> books() {
        List<String> out = new ArrayList<>();
        String[] fs = PcPods.audioDir().list();
        if (fs != null) for (String f : fs) if (f.startsWith("book_") && f.endsWith(".ogg")) { String k = f.substring(5, f.length() - 4); if (Audiobook.here(k)) out.add(k); }
        out.sort((a, b) -> title(a).compareToIgnoreCase(title(b)));
        return out;
    }

    private static final Pattern TITLE = Pattern.compile("\"title\"\\s*:\\s*(\"(?:\\\\.|[^\"\\\\])*\")");

    /** A book's title from the first lines of its file: the whole of it is the text. */
    static String title(String key) {
        File f = new File(App.get().dir("books"), "pc" + key + ".json");
        try (InputStream in = Files.newInputStream(f.toPath())) {
            byte[] b = new byte[4000];
            int n = 0;
            for (int k; n < b.length && (k = in.read(b, n, b.length - n)) > 0; ) n += k;
            Matcher m = TITLE.matcher(new String(b, 0, n, StandardCharsets.UTF_8));
            if (m.find()) return Json.str(Json.parse(m.group(1)), "Audiobook");
        } catch (IOException | RuntimeException ignored) { }
        return "Audiobook";
    }

    // ---------------------------------------------------------------- playing
    /** Starts ID from where you stopped; false when it is not on the phone. */
    static boolean play(Context c, String id) {
        App app = App.get();
        SharedPreferences sp = app.prefs();
        if (id.startsWith(BOOK)) {
            String key = id.substring(BOOK.length());
            if (!Audiobook.here(key)) return false;
            File f = new File(PcPods.audioDir(), "book_" + key + ".ogg");
            Listen.start(c, f.getPath(), Uri.fromFile(f).toString(), before(sp.getFloat("vpos_" + f.getName(), 0)), sp.getFloat("ab_speed", 1f), title(key), new double[0], new double[0], null, "pc" + key);
            return true;
        }
        if (!id.startsWith(EP)) return false;
        for (String l : app.usedLangs()) for (PcPods.Show s : PcPods.shows(l)) for (PcPods.Ep e : s.eps) {
            if (!e.copy || !e.here.getName().equals(id.substring(EP.length()))) continue;
            double[] st = new double[0], en = new double[0];
            float late = sp.getFloat("delay_" + e.here.getName(), 0f);
            File sub = Swipe.subsOf(e.here, all(app), l);
            if (sub != null) try {                                                           // with its lines "back" and "on" go by lines, and a mark keeps the line
                List<Subs.Cue> cs = Subs.parse(Subs.decode(Files.readAllBytes(sub.toPath()), l));
                st = new double[cs.size()]; en = new double[cs.size()];
                String[] text = new String[cs.size()];
                for (int k = 0; k < cs.size(); k++) { st[k] = cs.get(k).start + late; en[k] = cs.get(k).end + late; text[k] = cs.get(k).text; }
                Listen.lines = text;
                Listen.shift = late;
            } catch (IOException | RuntimeException ignored) { }
            Listen.start(c, e.here.getPath(), Convert.playUri(e.here, l).toString(), e.done ? 0 : before(e.pos), sp.getFloat("speed_" + l, 1f), s.title + " · " + e.title, st, en, PcPods.after(e).toArray(new String[0]));
            return true;
        }
        return false;
    }

    private static File[] all(App app) { File[] a = app.videoDir().listFiles(); return a == null ? new File[0] : a; }

    private static int before(double at) { return at > 5 ? (int) (at * 1000) - 2000 : 0; }

    /** What you asked for by voice ("play … on Glossa"): an episode, a podcast, a book. Without words, or when nothing fits, the one to go on with. */
    static String find(String q) {
        String w = Plain.of(q == null ? "" : q).trim();
        if (!w.isEmpty()) {
            for (String k : books()) if (Plain.of(title(k)).contains(w)) return BOOK + k;
            for (String l : App.get().usedLangs()) for (PcPods.Show s : PcPods.shows(l)) {
                PcPods.Ep of = null;
                for (PcPods.Ep e : s.eps) if (e.copy) {
                    if (Plain.of(e.title).contains(w)) return EP + e.here.getName();
                    if (of == null || of.done && !e.done || e.started() && !of.started()) of = e;
                }
                if (of != null && Plain.of(s.title).contains(w)) return EP + of.here.getName();
            }
        }
        for (MediaItem m : children(LAST)) if (m.isPlayable()) return m.getMediaId();
        return null;
    }

    /** What to do once for it, on Settings → Watching and reading. */
    static void help(Activity a) {
        Ui.alert(a, "In the car", "Android Auto shows the podcasts and audiobooks that are copied to the phone: Go on, Podcasts, Audiobooks. The buttons in the car go a line back and on (half a minute without subtitles), and the star marks the line.\n\n"
                + "Android Auto hides apps that do not come from Google's shop until you allow them once:\n\n"
                + "1. In the phone's settings, search for Android Auto and open it.\n"
                + "2. At the bottom tap Version, then tap “Version and permission info” ten times and say OK.\n"
                + "3. Open the ⋮ menu at the top, Developer settings, and turn on “Unknown sources”.\n"
                + "4. If Glossa Pocket is still missing in the car, tick it under “Customize launcher”.");
    }
}
