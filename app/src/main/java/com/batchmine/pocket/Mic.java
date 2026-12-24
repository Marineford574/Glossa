package com.batchmine.pocket;

import android.app.Activity;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;

import com.batchmine.pocket.core.Voice;

import java.util.function.BooleanSupplier;

/** The microphone, for Say it after them, Say it back and the speaking partner. What it records stays in memory. */
final class Mic {
    private Mic() { }

    interface Level { void at(float zeroToOne); }

    /** May it be used? When not, it is asked for, and SAY tells what to do. */
    static boolean may(Activity a, String again, java.util.function.Consumer<String> say) {
        if (a.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) == android.content.pm.PackageManager.PERMISSION_GRANTED) return true;
        if (App.get().prefs().getBoolean("ch_asked", false) && !a.shouldShowRequestPermissionRationale(android.Manifest.permission.RECORD_AUDIO))
            say.accept("The microphone is off for Glossa. Turn it on in the phone's settings: Apps → Glossa Pocket → Permissions.");
        else say.accept("Allow the microphone, then tap " + again + " again.");
        App.get().prefs().edit().putBoolean("ch_asked", true).apply();
        a.requestPermissions(new String[]{android.Manifest.permission.RECORD_AUDIO}, Chorus.MIC);
        return false;
    }

    /** Records (16 kHz, mono) while GO, at most MOST seconds; with LEAST 0 or more it stops by itself PAUSE seconds after you have finished, not before LEAST. Off the screen's thread. */
    static short[] record(double most, double least, double pause, BooleanSupplier go, Runnable started, Level level) {
        AudioRecord r = null;
        try {
            int min = AudioRecord.getMinBufferSize(Voice.SR, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
            r = new AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, Voice.SR, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, Math.max(min, Voice.SR));
            if (r.getState() != AudioRecord.STATE_INITIALIZED) throw new IllegalStateException("another app may be using it");
            r.startRecording();
            if (started != null) started.run();
            short[] all = new short[(int) (most * Voice.SR)], buf = new short[1600];
            int n = 0, quietFor = 0, peak = 0;
            while (go.getAsBoolean() && n < all.length) {
                int k = r.read(buf, 0, Math.min(buf.length, all.length - n));
                if (k <= 0) break;
                System.arraycopy(buf, 0, all, n, k);
                n += k;
                int top = 0;
                for (int i = 0; i < k; i++) top = Math.max(top, Math.abs(buf[i]));
                peak = Math.max(peak, top);
                if (level != null) level.at(Math.min(1f, top / 12000f));
                quietFor = peak > 1500 && top < peak / 12 ? quietFor + k : 0;
                if (least >= 0 && quietFor > Voice.SR * pause && n > least * Voice.SR) break;            // you have finished
            }
            return java.util.Arrays.copyOf(all, n);
        } finally { if (r != null) { try { r.stop(); } catch (RuntimeException ignored) { } r.release(); } }
    }
}
