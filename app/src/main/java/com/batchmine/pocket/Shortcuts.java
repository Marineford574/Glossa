package com.batchmine.pocket;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ShortcutInfo;
import android.content.pm.ShortcutManager;
import android.graphics.drawable.Icon;

import java.util.ArrayList;
import java.util.List;

/** Press and hold the app's icon: Continue, Look up, Read a photo, Review (24 Dec 2026). */
final class Shortcuts {
    private Shortcuts() { }

    /** Set at each start: the launcher forgets them when another icon is chosen. */
    static void set(Context c) {
        try {
            ShortcutManager m = c.getSystemService(ShortcutManager.class);
            if (m == null) return;
            List<ShortcutInfo> l = new ArrayList<>();
            l.add(one(c, "go", "Continue", "Continue where I stopped", R.drawable.ic_pl_play, 0));
            l.add(one(c, "lookup", "Look up", "Look up a word", R.drawable.ic_mn_search, 1));
            l.add(one(c, "camera", "Read a photo", "Read the text of a photo", R.drawable.ic_mn_camera, 2));
            l.add(one(c, "review", "Review", "Review my lines and words", R.drawable.ic_mn_cards, 3));
            m.setDynamicShortcuts(l);
        } catch (RuntimeException ignored) { /* a launcher without them, or set too often: the old ones stay */ }
    }

    private static ShortcutInfo one(Context c, String what, String name, String longer, int icon, int rank) {
        String id = Icons.current(c);
        return new ShortcutInfo.Builder(c, what).setShortLabel(name).setLongLabel(longer).setRank(rank)
                .setIcon(picture(c, icon))
                .setActivity(new ComponentName(c, "com.batchmine.pocket.Launch" + (id.equals("illuminated") ? "" : "_" + id)))
                .setIntent(new Intent(c, MainActivity.class).setAction(Intent.ACTION_VIEW).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP).putExtra("open", what)).build();
    }

    /** The sign in dark on a light disc (the app's own signs are white, and the launcher does not colour them). */
    private static Icon picture(Context c, int res) {
        int n = Ui.dp(c, 48), in = Ui.dp(c, 12);
        android.graphics.Bitmap b = android.graphics.Bitmap.createBitmap(n, n, android.graphics.Bitmap.Config.ARGB_8888);
        android.graphics.Canvas k = new android.graphics.Canvas(b);
        android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        p.setColor(0xFFF1F3F4);
        k.drawCircle(n / 2f, n / 2f, n / 2f, p);
        android.graphics.drawable.Drawable d = c.getDrawable(res).mutate();
        d.setTint(0xFF3C4043);
        d.setBounds(in, in, n - in, n - in);
        d.draw(k);
        return Icon.createWithBitmap(b);
    }

    /** Continue: the book or video touched last, whichever is later; "" when nothing is begun. As a widget's "open" value. */
    static String last() {
        java.util.Map<String, ?> all = App.get().prefs().getAll();
        App app = App.get();
        String best = "";
        long t = 0;
        for (java.util.Map.Entry<String, ?> e : all.entrySet()) {
            boolean book = e.getKey().startsWith("rt_"), video = e.getKey().startsWith("vpost_");
            if (!book && !video || !(e.getValue() instanceof Long)) continue;
            long at = (Long) e.getValue();
            if (at < 100000000000L) at *= 1000;
            if (at <= t) continue;
            String id = e.getKey().substring(book ? 3 : 6);
            if (book ? !new java.io.File(app.dir("books"), id + ".json").isFile() || app.prefs().getInt("bshelf_" + id, 0) != 0
                    : !new java.io.File(app.videoDir(), id).isFile() || app.prefs().getBoolean("vdone_" + id, false)) continue;
            t = at;
            best = (book ? "b:" : "v:") + id;
        }
        return best;
    }
}
