package com.batchmine.pocket.core;

/**
 * Makes sound louder and more even while it plays (25 Dec 2026): "Volume boost" turns everything up, "Even volume" brings quiet voices up and
 * loud music down. Works on 16-bit sound of any number of channels; nothing it does can crackle, because the tops are held back at the end.
 */
public final class Leveler {
    private static final double AIM = 0.125;                 // -18 dB: how loud speech should be on average
    private static final double FLOOR = 0.0025;              // -52 dB: quieter than this is hiss, which stays as it is
    private static final double UP = 4, DOWN = 0.25;         // at most 12 dB up or down
    private static final double TOP = 0.95;

    private final int channels;
    private final double fast, slow, rise, fall, back;
    private double power, gain = 1, hold = 1;

    public Leveler(int rate, int channels) {
        this.channels = Math.max(1, channels);
        double r = Math.max(8000, rate);
        fast = step(r, 0.02); slow = step(r, 0.25);          // how quickly it hears that it became louder / quieter
        fall = step(r, 0.04); rise = step(r, 0.6);           // how quickly it turns down / up: up slowly, or breathing would pump
        back = step(r, 0.12);
    }

    private static double step(double rate, double seconds) { return 1 - Math.exp(-1 / (rate * seconds)); }

    /** From here on it is another place in the sound. */
    public void reset() { power = 0; gain = 1; hold = 1; }

    /** Changes N samples of X (all channels one after the other) in place. BOOST: 1 to 3; EVEN: even volume. */
    public void run(short[] x, int n, float boost, boolean even) {
        for (int i = 0; i + channels <= n; i += channels) {
            double top = 0, sum = 0;
            for (int c = 0; c < channels; c++) { double v = x[i + c] / 32768.0; sum += v * v; top = Math.max(top, Math.abs(v)); }
            double p = sum / channels;
            power += (p - power) * (p > power ? fast : slow);
            double want = 1;
            if (even) {
                double level = Math.sqrt(power);
                want = level < FLOOR ? Math.min(gain, 1) : Math.max(DOWN, Math.min(UP, AIM / level));
            }
            gain += (want - gain) * (want < gain ? fall : rise);
            double g = gain * boost;
            double most = top * g > TOP ? TOP / (top * g) : 1;
            hold = most < hold ? most : hold + (1 - hold) * back;                         // down at once, back slowly
            if (hold > most) hold = most;
            g *= hold;
            for (int c = 0; c < channels; c++) x[i + c] = (short) Math.max(-32768, Math.min(32767, Math.round(x[i + c] * g)));
        }
    }
}
