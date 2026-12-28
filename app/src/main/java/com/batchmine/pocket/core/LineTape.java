package com.batchmine.pocket.core;

import java.io.Closeable;
import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.util.ArrayList;
import java.util.List;

/** Lines of different videos put one after the other into one .wav (25 Dec 2026), with quiet between them, and where each of them is in it. It is
 *  written as it goes, so a long one does not fill the memory. */
public final class LineTape implements Closeable {
    public static final int RATE = 24000;

    private final RandomAccessFile f;
    private long samples;
    public final List<Subs.Cue> cues = new ArrayList<>(), english = new ArrayList<>();

    public LineTape(File out) throws IOException {
        f = new RandomAccessFile(out, "rw");
        f.setLength(0);
        f.write(new byte[44]);
    }

    public double seconds() { return samples / (double) RATE; }

    /** PCM TIMES times, with GAP seconds of quiet after each. */
    public void add(short[] pcm, int rate, String text, String en, int times, double gap) throws IOException {
        short[] s = SoundTools.fade(SoundTools.normalise(at(pcm, rate, RATE)), RATE, 15);
        byte[] b = new byte[s.length * 2], quiet = new byte[(int) (gap * RATE) * 2];
        for (int i = 0; i < s.length; i++) { b[i * 2] = (byte) s[i]; b[i * 2 + 1] = (byte) (s[i] >> 8); }
        for (int k = 0; k < times; k++) {
            double from = seconds();
            f.write(b);
            samples += s.length;
            cues.add(new Subs.Cue(from, seconds(), text));
            if (en != null && !en.isEmpty()) english.add(new Subs.Cue(from, seconds(), en));
            f.write(quiet);
            samples += quiet.length / 2;
        }
    }

    /** S, recorded at FROM samples a second, at TO of them. */
    static short[] at(short[] s, int from, int to) {
        if (from == to || s.length == 0) return s;
        int n = (int) ((long) s.length * to / from);
        short[] r = new short[n];
        double step = from / (double) to;
        if (step > 1) {                                                          // fewer: the mean of what falls together, so nothing whistles
            for (int i = 0; i < n; i++) {
                int a = (int) (i * step), b = Math.min(s.length, Math.max(a + 1, (int) ((i + 1) * step)));
                long sum = 0;
                for (int k = a; k < b; k++) sum += s[k];
                r[i] = (short) (sum / (b - a));
            }
            return r;
        }
        for (int i = 0; i < n; i++) {
            double x = i * step;
            int a = (int) x;
            double t = x - a;
            r[i] = (short) Math.round(s[a] * (1 - t) + s[Math.min(s.length - 1, a + 1)] * t);
        }
        return r;
    }

    @Override public void close() throws IOException {
        try {
            byte[] head = new byte[44];
            System.arraycopy(SoundTools.wav(new short[0], RATE), 0, head, 0, 44);
            int len = (int) (samples * 2);
            for (int i = 0; i < 4; i++) { head[4 + i] = (byte) ((36 + len) >> (8 * i)); head[40 + i] = (byte) (len >> (8 * i)); }
            f.seek(0);
            f.write(head);
        } finally { f.close(); }
    }
}
