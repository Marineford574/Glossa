package com.batchmine.pocket;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.widget.ImageView;

import com.batchmine.pocket.core.PcLink;

import java.io.File;
import java.io.IOException;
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
            if (b != null) { view.setImageBitmap(b); return; }
            if (!NONE.contains(w)) break;                            // a better one may still come
        }
        App app = App.get();
        WORK.execute(() -> {
            for (String w : wanted) {
                Bitmap b = load(app, w);
                if (b == null) continue;
                app.post(() -> { if (key.equals(view.getTag())) view.setImageBitmap(b); });
                return;
            }
        });
    }

    private static Bitmap load(App app, String w) {
        Bitmap b = MEM.get(w);
        if (b != null) return b;
        int c = w.indexOf(':');
        if (c < 0 || c + 1 >= w.length()) return null;
        File f = new File(app.dir("pcpics"), w.replace(':', '_').replaceAll("[^\\w.-]", "") + ".jpg");
        if (!f.isFile() || System.currentTimeMillis() - f.lastModified() > 7L * 86400000) {      // a new cover chosen on the PC arrives within a week
            if (w.startsWith("yt:")) youtube(w.substring(3), f, w);             // a suggested video: YouTube's own picture
            else {
                PcLink pc = app.pc();
                if (pc != null && !NONE.contains(w)) try { pc.download("/api/pocket/" + w.substring(0, c) + "?id=" + PcLink.enc(w.substring(c + 1)), f, null); }
                catch (IOException e) { if (String.valueOf(e.getMessage()).contains("answered 4")) NONE.add(w); }        // (the PC off: tried again next time)
            }
        }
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
        File part = new File(f.getPath() + ".part");
        try {
            java.net.HttpURLConnection c = (java.net.HttpURLConnection) new java.net.URL("https://i.ytimg.com/vi/" + id + "/mqdefault.jpg").openConnection();
            c.setConnectTimeout(8000);
            c.setReadTimeout(12000);
            try (java.io.InputStream in = c.getInputStream()) { java.nio.file.Files.copy(in, part.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING); }
            finally { c.disconnect(); }
            if (!part.renameTo(f)) part.delete();
        } catch (java.io.FileNotFoundException e) { NONE.add(w); part.delete(); }
        catch (IOException e) { part.delete(); }
    }
}
