package com.batchmine.pocket;

import android.content.Context;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;

import com.batchmine.pocket.core.Shaking;

import java.util.function.Consumer;

/** The end of the sleep timer (25 Dec 2026): in its last minute the sound gets slowly quieter, and a shake of the phone gives ten minutes more. */
final class Nod {
    static final long FADE = 60000, MORE = 10 * 60000L;
    static final String SAYS = ". It gets quiet in the last minute; shake the phone for 10 more";

    private final Context c;
    private final Consumer<Float> volume;
    private boolean on;
    private Shaking shaking = new Shaking();

    /** VOLUME takes how loud it is to be, 0 to 1 of what it was. */
    Nod(Context c, Consumer<Float> volume) { this.c = c; this.volume = volume; }

    private final SensorEventListener ear = new SensorEventListener() {
        @Override public void onSensorChanged(SensorEvent e) { if (shaking.feed(e.values[0], e.values[1], e.values[2], e.timestamp / 1000000L)) shaken(); }
        @Override public void onAccuracyChanged(Sensor s, int how) { }
    };

    /** Called every second or so while it plays: does what the last minute needs. */
    void step() {
        long left = Listen.sleepAt - System.currentTimeMillis();
        if (Listen.sleepAt <= 0 || left > FADE) { stop(); return; }
        if (!on) {
            on = true;
            shaking = new Shaking();
            SensorManager m = c.getSystemService(SensorManager.class);
            Sensor s = m == null ? null : m.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
            if (s != null) m.registerListener(ear, s, SensorManager.SENSOR_DELAY_GAME);
        }
        volume.accept(loud(left));
    }

    /** From full to almost nothing, evenly for the ear. */
    static float loud(long left) { double p = Math.max(0, Math.min(1, left / (double) FADE)); return (float) Math.max(0.03, p * p); }

    void shaken() {
        if (!on || Listen.sleepAt <= 0) return;
        Listen.sleepAt = System.currentTimeMillis() + MORE;
        stop();
        Ui.toast(c, "10 more minutes");
    }

    /** The sound is as loud as before. */
    void stop() {
        if (!on) return;
        on = false;
        SensorManager m = c.getSystemService(SensorManager.class);
        if (m != null) m.unregisterListener(ear);
        volume.accept(1f);
    }
}
