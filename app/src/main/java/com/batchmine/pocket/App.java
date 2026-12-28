package com.batchmine.pocket;

import android.app.Application;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;

import com.batchmine.pocket.core.Dictionaries;
import com.batchmine.pocket.core.PcLink;
import com.batchmine.pocket.core.WordStore;

import java.io.File;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;

/** What every screen shares: the dictionaries, the word store of each language, settings, a worker thread pool. */
public final class App extends Application {
    private static App me;
    public Dictionaries dicts;
    /** Short work off the screen's thread (lookups, colours, small questions to the PC). Long work belongs in Jobs. */
    public final ExecutorService work = pool();

    private static ExecutorService pool() {
        java.util.concurrent.ThreadPoolExecutor p = new java.util.concurrent.ThreadPoolExecutor(8, 8, 30, java.util.concurrent.TimeUnit.SECONDS, new java.util.concurrent.LinkedBlockingQueue<>());
        p.allowCoreThreadTimeOut(true);
        return p;
    }

    public final Handler ui = new Handler(Looper.getMainLooper());
    private final Map<String, WordStore> stores = new HashMap<>();

    public static App get() { return me; }

    private volatile int shown;

    /** Whether a screen of Glossa can be seen. */
    public boolean front() { return shown > 0; }

    private final class Seen implements ActivityLifecycleCallbacks {
        @Override public void onActivityStarted(android.app.Activity a) { shown++; }
        @Override public void onActivityStopped(android.app.Activity a) { shown--; }
        @Override public void onActivityCreated(android.app.Activity a, android.os.Bundle b) { }
        @Override public void onActivityResumed(android.app.Activity a) { Guide.resumed(a); }
        @Override public void onActivityPaused(android.app.Activity a) { }
        @Override public void onActivitySaveInstanceState(android.app.Activity a, android.os.Bundle b) { }
        @Override public void onActivityDestroyed(android.app.Activity a) { Guide.destroyed(a); }
    }

    @Override public void onCreate() {
        super.onCreate();
        me = this;
        registerActivityLifecycleCallbacks(new Seen());
        Thread.UncaughtExceptionHandler prev = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((t, e) -> {
            report("The app closed", e);
            if (prev != null) prev.uncaughtException(t, e); else System.exit(2);
        });
        dicts = new Dictionaries(new File(getFilesDir(), "dicts"));
        Ui.ulOnly = prefs().getBoolean("ulonly", false);
        Ui.fonts(this);                                 // the PC's fonts (Inter), unless turned off
        Ui.load(this);                                  // the colours of the theme (the PC's, or one picked here)
        Widget.watch(this);                             // the home screen widget follows what you do here
    }

    /** Writes what went wrong to crash.txt; the home screen shows it (with a Copy button) the next time it opens. */
    public void report(String what, Throwable e) {
        try {
            java.io.StringWriter sw = new java.io.StringWriter();
            e.printStackTrace(new java.io.PrintWriter(sw));
            String ver = "?";
            try { ver = getPackageManager().getPackageInfo(getPackageName(), 0).versionName; } catch (Exception ignored) { }
            String head = what + " · " + new java.util.Date() + " · app " + ver + " · " + android.os.Build.MANUFACTURER + " "
                    + android.os.Build.MODEL + " · Android " + android.os.Build.VERSION.RELEASE + " (" + android.os.Build.VERSION.SDK_INT + ")\n";
            File f = new File(getFilesDir(), "crash.txt");
            String old = f.isFile() && f.length() < 40000 ? new String(java.nio.file.Files.readAllBytes(f.toPath()), java.nio.charset.StandardCharsets.UTF_8) + "\n" : "";
            java.nio.file.Files.write(f.toPath(), (old + head + sw).getBytes(java.nio.charset.StandardCharsets.UTF_8));
        } catch (Throwable ignored) { }
    }

    public SharedPreferences prefs() { return getSharedPreferences("pocket", MODE_PRIVATE); }

    private java.util.List<com.batchmine.pocket.core.DictCc.Table> dcc;

    /** The dict.cc files imported here (this language's), read into memory the first time they are needed; call off the screen's thread. */
    public synchronized java.util.List<com.batchmine.pocket.core.DictCc.Table> dictCc() {
        if (dcc == null) {
            dcc = new java.util.ArrayList<>();
            File[] fs = dir("dictcc").listFiles((d, n) -> n.endsWith(".dcc"));
            if (fs != null) for (File f : fs) {
                try { dcc.add(com.batchmine.pocket.core.DictCc.read(f)); } catch (java.io.IOException | RuntimeException ignored) { }
            }
        }
        java.util.List<com.batchmine.pocket.core.DictCc.Table> mine = new java.util.ArrayList<>();
        for (com.batchmine.pocket.core.DictCc.Table t : dcc) if (t.lang.equals(lang())) mine.add(t);
        return mine;
    }

    public synchronized void dictCcChanged() { dcc = null; }

    public boolean hasDictCc() {
        File[] fs = dir("dictcc").listFiles((d, n) -> n.endsWith(".dcc"));
        return fs != null && fs.length > 0;
    }

    /** A setting kept per language (text size, word colours, auto-next): "fs_de", "fs_it" …; the plain "fs" is what a language without its own value uses. */
    public String lk(String key) { return key + "_" + lang(); }

    public boolean flag(String key, boolean def) { return prefs().getBoolean(lk(key), prefs().getBoolean(key, def)); }

    public String lang() { return prefs().getString("lang", "it"); }

    public void setLang(String l) {
        String was = lang();
        prefs().edit().putString("lang", l).putString("lang_before", was.equals(l) ? prefs().getString("lang_before", "") : was).apply();
    }

    public synchronized WordStore store(String lang) {
        WordStore s = stores.get(lang);
        if (s == null) { s = new WordStore(dir("words"), lang); stores.put(lang, s); }
        return s;
    }

    /** The languages you use here: the open one, then those with words, books or videos of their own. */
    public java.util.List<String> usedLangs() {
        java.util.LinkedHashSet<String> s = new java.util.LinkedHashSet<>();
        s.add(lang());
        String[] fs = dir("words").list();
        java.util.TreeSet<String> more = new java.util.TreeSet<>();
        if (fs != null) for (String f : fs) if (f.matches("words_[a-z]{2,8}\\.json")) more.add(f.substring(6, f.length() - 5));
        SharedPreferences sp = prefs();
        for (File f : Vids.all()) { String l = sp.getString("vlang_" + f.getName(), ""); if (l.matches("[a-z]{2,8}")) more.add(l); }
        s.addAll(more);
        return new java.util.ArrayList<>(s);
    }

    public WordStore store() { return store(lang()); }

    /** Before a backup: what was done since the last sync goes into the word files themselves. */
    public synchronized void settleStores() {
        String[] fs = dir("words").list();
        if (fs != null) for (String f : fs) if (f.matches("words_[a-z]{2,8}\\.log")) store(f.substring(6, f.length() - 4)).settle();
    }

    /** After a restore: the word files are read again from disk. */
    public synchronized void forgetStores() { stores.clear(); }

    public PcLink pc() { return PcLink.parse(prefs().getString("pc_link", "")); }

    public File dir(String name) { File f = new File(getFilesDir(), name); f.mkdirs(); return f; }

    /** Videos copied from the PC: in the app's own folder on the phone's storage (removed with the app). */
    public File videoDir() {
        File base = getExternalFilesDir("videos");
        if (base == null) base = new File(getFilesDir(), "videos");
        base.mkdirs();
        return base;
    }

    /** Work off the screen's thread; a mistake in it is reported instead of closing the app. */
    public void bg(Runnable r) {
        work.execute(() -> {
            try { r.run(); }
            catch (Throwable e) {
                report("Something went wrong (the app stayed open)", e);
                post(() -> android.widget.Toast.makeText(this, com.batchmine.pocket.core.Why.INSIDE, android.widget.Toast.LENGTH_LONG).show());
            }
        });
    }

    /** The same a moment later. */
    public void later(Runnable r, long ms) { ui.postDelayed(() -> post(r), ms); }

    /** Work on the screen's thread; a mistake in it is reported instead of closing the app. */
    public void post(Runnable r) {
        ui.post(() -> {
            try { r.run(); }
            catch (RuntimeException e) {
                report("Something went wrong on the screen (the app stayed open)", e);
                android.widget.Toast.makeText(this, com.batchmine.pocket.core.Why.INSIDE, android.widget.Toast.LENGTH_LONG).show();
            }
        });
    }
}
