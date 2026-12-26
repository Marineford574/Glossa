package com.batchmine.pocket;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.widget.ImageView;

import com.batchmine.pocket.core.PcLink;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.Collections;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** The PC's pictures of its series and episodes, kept on the phone once they were fetched (they show with the PC off, too). */
final class PcPics {
    private PcPics() { }

    private static final ExecutorService WORK = Executors.newFixedThreadPool(2);
    private static final android.util.LruCache<String, Bitmap> MEM = new android.util.LruCache<>(60);
    private static final Set<String> NONE = Collections.newSetFromMap(new ConcurrentHashMap<>());      // asked in this run, nothing there

    /** The first picture there is of WANTED ("cover:ID" a series, "poster:ID" a video) goes into VIEW. */
    static void into(ImageView view, String... wanted) {
        String key = String.join("|", wanted);
        view.setTag(key);
        for (String w : wanted) {
            Bitmap b = MEM.get(w);
            if (b != null) { view.setImageDrawable(new Thumbs.Pic(b)); return; }
            if (w.startsWith("own:") && !OwnCover.has(w.substring(4))) continue;
            if (!NONE.contains(w)) break;                            // a better one may still come
        }
        App app = App.get();
        WORK.execute(() -> {
            for (String w : wanted) {
                Bitmap b = load(app, w);
                if (b == null) continue;
                app.post(() -> { if (key.equals(view.getTag())) view.setImageDrawable(new Thumbs.Pic(b)); });
                return;
            }
        });
    }

    /** The pictures of what was watched: they are not kept any more, only shown (from the cache, which Android empties). */
    private static final Set<String> WATCHED = Collections.newSetFromMap(new ConcurrentHashMap<>());
    private static final ExecutorService KEEP = Executors.newSingleThreadExecutor();
    private static String kept = "";
    private static long tried;

    static File file(App app, String w) {
        File dir = WATCHED.contains(w) ? new File(app.getCacheDir(), "pcpics") : app.dir("pcpics");
        //noinspection ResultOfMethodCallIgnored
        dir.mkdirs();
        return new File(dir, name(w));
    }

    private static String name(String w) { return w.replace(':', '_').replaceAll("[^\\w.-]", "") + ".jpg"; }

    /** One at a time for a picture: the screen and keep() may want the same one, and both would write the same file. */
    private static void fetch(App app, String w, File f) throws IOException {
        long before = f.lastModified();
        synchronized (LOCKS[Math.floorMod(w.hashCode(), LOCKS.length)]) {
            if (f.lastModified() == before) fetchNow(app, w, f);
        }
    }

    private static final Object[] LOCKS = {new Object(), new Object(), new Object(), new Object(), new Object(), new Object(), new Object()};

    private static void fetchNow(App app, String w, File f) throws IOException {
        if (NONE.contains(w)) return;
        if (w.startsWith("yt:")) { youtube(w.substring(3), f, w); return; }                      // a suggested video: YouTube's own picture
        PcLink pc = app.pc();
        if (w.startsWith("podcover:") && (pc == null || PcPods.offline)) {                       // a podcast followed here: the picture its feed names
            String img = PodFeeds.image(w.substring(9));
            if (img.matches("(?i)https?://\\S+")) web(img, f, w);
            return;
        }
        if (pc == null) return;
        if (w.startsWith("book:")) {                                                             // the cover of a book of the PC
            if (PcBooks.offline) return;
            File part = new File(f.getPath() + ".new");
            try {
                pc.download("/api/reader/cover.jpg?key=" + PcLink.enc(w.substring(5)), part, null);
                if (part.length() > 200) Files.move(part.toPath(), f.toPath(), StandardCopyOption.REPLACE_EXISTING);      // (a tiny one stands in while the PC still makes it)
            } catch (IOException e) {
                if (!String.valueOf(e.getMessage()).contains("answered 4")) throw e;
                NONE.add(w);
            } finally { part.delete(); }
            return;
        }
        try { pc.download("/api/pocket/" + w.substring(0, w.indexOf(':')) + "?id=" + PcLink.enc(w.substring(w.indexOf(':') + 1)), f, null); }
        catch (IOException e) {
            if (!String.valueOf(e.getMessage()).contains("answered 4")) throw e;
            String img = w.startsWith("podcover:") ? PodFeeds.image(w.substring(9)) : "";           // (the PC does not follow it yet)
            if (img.matches("(?i)https?://\\S+")) { web(img, f, w); return; }
            NONE.add(w);
        }
    }

    /** Keeps the pictures of the PC's videos on the phone, so they show with the PC off (22 Dec 2026): the cover of every series not finished, and
     *  the next episodes (more of them for a series you are in). Those of what was watched, here or on the PC, are deleted. GET: may download now. */
    static void keep(String lang, java.util.List<PcVideos.Series> all, boolean get) {
        java.util.List<String> want = new java.util.ArrayList<>(), gone = new java.util.ArrayList<>();
        for (PcVideos.Series s : all) {
            PcVideos.Item n = s.next();
            boolean finished = s.done() == s.eps.size();
            if (!n.sid.isEmpty()) (finished ? gone : want).add("cover:" + n.sid);
            for (PcVideos.Item i : s.eps) if (i.done) gone.add("poster:" + i.id);
            int max = s.touched() > 0 ? 24 : 2;
            for (int k = Math.max(0, s.eps.indexOf(n)); k < s.eps.size() && max > 0; k++) if (!s.eps.get(k).done) { want.add("poster:" + s.eps.get(k).id); max--; }
        }
        String now = lang + want.hashCode() + "|" + gone.hashCode() + get;
        if (now.equals(kept) || System.currentTimeMillis() - tried < 60000 && kept.isEmpty()) return;
        kept = now;
        tried = System.currentTimeMillis();
        WATCHED.addAll(gone);
        WATCHED.removeAll(want);
        App app = App.get();
        KEEP.execute(() -> {
            File dir = app.dir("pcpics");
            for (String w : gone) //noinspection ResultOfMethodCallIgnored
                new File(dir, name(w)).delete();
            if (!get) return;
            int failed = 0;
            for (String w : want) {
                File f = file(app, w);
                if (f.isFile() || WATCHED.contains(w)) continue;
                try { fetch(app, w, f); }
                catch (IOException | RuntimeException e) { if (++failed == 3) { app.post(() -> kept = ""); return; } }       // the PC went away: on from here the next time
            }
        });
    }

    /** The picture W, fetched if it must be (not on the screen's thread); null: there is none. */
    static Bitmap now(String w) { return load(App.get(), w); }

    /** A picture was changed: it is read again. */
    static void forget(String w) { MEM.remove(w); NONE.remove(w); }

    private static Bitmap load(App app, String w) {
        Bitmap b = MEM.get(w);
        if (b != null) return b;
        if (w.startsWith("own:")) {                                    // one you chose yourself
            b = OwnCover.has(w.substring(4)) ? OwnCover.read(OwnCover.file(w.substring(4)), 640) : null;
            if (b != null) MEM.put(w, b);
            return b;
        }
        int c = w.indexOf(':');
        if (c < 0 || c + 1 >= w.length()) return null;
        File f = file(app, w);
        if (!f.isFile() || System.currentTimeMillis() - f.lastModified() > 7L * 86400000)       // a new cover chosen on the PC arrives within a week
            try { fetch(app, w, f); } catch (IOException ignored) { }                            // (the PC off: tried again next time)
        if (!f.isFile()) return null;
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(f.getPath(), o);
        o.inSampleSize = Math.max(1, o.outWidth / 640);
        o.inJustDecodeBounds = false;
        b = BitmapFactory.decodeFile(f.getPath(), o);
        if (b != null) MEM.put(w, b);
        else { NONE.add(w); f.delete(); }
        return b;
    }

    private static void youtube(String id, File f, String w) {
        if (!id.matches("[\\w-]{11}")) { NONE.add(w); return; }
        web("https://i.ytimg.com/vi/" + id + "/mqdefault.jpg", f, w);
    }

    private static void web(String url, File f, String w) {
        File part = new File(f.getPath() + ".part");
        try {
            java.net.HttpURLConnection c = (java.net.HttpURLConnection) new java.net.URL(url).openConnection();
            c.setConnectTimeout(8000);
            c.setReadTimeout(12000);
            try (java.io.InputStream in = c.getInputStream()) { java.nio.file.Files.copy(in, part.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING); }
            finally { c.disconnect(); }
            if (!part.renameTo(f)) part.delete();
        } catch (java.io.FileNotFoundException e) { NONE.add(w); part.delete(); }
        catch (IOException e) { part.delete(); }
    }
}
