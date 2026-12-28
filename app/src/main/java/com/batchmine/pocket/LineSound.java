package com.batchmine.pocket;

import android.app.Activity;
import android.media.MediaPlayer;
import android.net.Uri;

import java.io.File;
import java.io.IOException;

/** The sound of one line, cut out of its video or audiobook and played once: for the word card where no player is under it (28 Dec 2026). */
final class LineSound {
    private MediaPlayer mp;
    private int turn;

    void play(Activity a, String video, double from, double to) {
        stop();
        int mine = turn;
        App.get().bg(() -> {
            File f = null;
            try { f = MediaCut.audio(a, Uri.parse(video), Math.max(0, from), to, a.getCacheDir(), "line_" + mine); } catch (IOException | RuntimeException ignored) { /* said below */ }
            File s = f;
            App.get().post(() -> {
                if (mine != turn) { if (s != null) s.delete(); return; }
                if (s == null) { Ui.toast(a, "The phone cannot cut the sound out of this video"); return; }
                try {
                    MediaPlayer m = mp = new MediaPlayer();
                    m.setDataSource(s.getPath());
                    m.setOnCompletionListener(x -> { if (mp == m) stop(); });
                    m.prepare();
                    m.start();
                } catch (IOException | RuntimeException e) { stop(); Ui.toast(a, "This sound does not play"); }
                finally { App.get().ui.postDelayed(s::delete, 30000); }
            });
        });
    }

    void stop() { turn++; MediaPlayer m = mp; mp = null; if (m != null) try { m.release(); } catch (RuntimeException ignored) { } }
}
