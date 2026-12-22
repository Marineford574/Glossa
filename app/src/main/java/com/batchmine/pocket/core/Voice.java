package com.batchmine.pocket.core;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * Chorus of the PC (mine_gui_chorus.js) in Java: how a piece of speech goes (pitch, loudness, where it starts and stops), and how close a
 * second recording of the same words is to it. The two are lined up first (DTW), so the same sounds are compared.
 */
public final class Voice {
    private Voice() { }

    public static final int SR = 16000, HOP = 160;
    private static final int N = 512, BANDS = 24, STEP = 2;

    public static final class Track {
        public int frames;
        public float[] rms, semi;                 // loudness (dB) and pitch (semitones above 100 Hz, NaN where there is none), one per 10 ms
        public double med, gate, top, start, end, dur;
        float[] mel;
    }

    public static final class Match {
        /** Which 10 ms of the original (row 0) goes with which of the recording (row 1). */
        public int[][] path;
        public int score = -1, pauses, minePauses;
        public double melody = Double.NaN, loud = Double.NaN, rhythm = Double.NaN, rate = Double.NaN, range = Double.NaN, mineRange = Double.NaN;
    }

    /** Mono samples at any rate as 16 kHz floats (-1 … 1); each new sample is the mean of the ones it covers. */
    public static float[] resample(short[] s, int rate) {
        int n = (int) ((long) s.length * SR / Math.max(1, rate));
        float[] out = new float[n];
        double r = rate / (double) SR;
        for (int i = 0; i < n; i++) {
            double a = i * r, b = a + Math.max(1, r);
            int i0 = (int) a, i1 = Math.min(s.length, Math.max(i0 + 1, (int) b));
            double sum = 0;
            if (r < 1) { double f = a - i0; sum = s[i0] * (1 - f) + s[Math.min(s.length - 1, i0 + 1)] * f; i1 = i0 + 1; }
            else for (int k = i0; k < i1; k++) sum += s[k];
            out[i] = (float) (sum / Math.max(1, i1 - i0) / 32768.0);
        }
        return out;
    }

    private static void fft(float[] re, float[] im) {
        int n = re.length;
        for (int i = 1, j = 0; i < n; i++) {
            int bit = n >> 1;
            for (; (j & bit) != 0; bit >>= 1) j ^= bit;
            j ^= bit;
            if (i < j) { float t = re[i]; re[i] = re[j]; re[j] = t; t = im[i]; im[i] = im[j]; im[j] = t; }
        }
        for (int len = 2; len <= n; len <<= 1) {
            double ang = -2 * Math.PI / len, wr = Math.cos(ang), wi = Math.sin(ang);
            for (int i = 0; i < n; i += len) {
                double cr = 1, ci = 0;
                for (int k = 0; k < len / 2; k++) {
                    int a = i + k, b = a + len / 2;
                    float xr = (float) (re[b] * cr - im[b] * ci), xi = (float) (re[b] * ci + im[b] * cr);
                    re[b] = re[a] - xr; im[b] = im[a] - xi;
                    re[a] += xr; im[a] += xi;
                    double t = cr * wr - ci * wi;
                    ci = cr * wi + ci * wr;
                    cr = t;
                }
            }
        }
    }

    /** The pitch at sample I0 in Hz (YIN), 0 when there is none. */
    static double pitch(float[] x, int i0) {
        int w = 1024, tmin = SR / 400, tmax = SR / 65;
        if (i0 + w + tmax + 1 >= x.length) return 0;
        float[] d = new float[tmax + 2];
        for (int t = tmin - 1; t <= tmax; t++) {
            float s = 0;
            for (int j = 0; j < w; j += 2) { float v = x[i0 + j] - x[i0 + j + t]; s += v * v; }
            d[t] = s;
        }
        double run = 0;
        for (int t = tmin; t <= tmax; t++) { run += d[t]; d[t] = (float) (d[t] * (t - tmin + 1) / (run == 0 ? 1e-12 : run)); }
        int best = -1;
        for (int t = tmin + 1; t < tmax; t++) if (d[t] < 0.17 && d[t] <= d[t - 1] && d[t] <= d[t + 1]) { best = t; break; }
        if (best < 0) {
            int m = tmin;
            for (int t = tmin; t <= tmax; t++) if (d[t] < d[m]) m = t;
            if (d[m] > 0.35) return 0;
            best = m;
        }
        if (best <= tmin || best >= tmax) return SR / (double) best;
        double a = d[best - 1], b = d[best], c = d[best + 1], den = a - 2 * b + c;
        return SR / (best + (den == 0 ? 0 : 0.5 * (a - c) / den));
    }

    public static Track track(float[] x) {
        Track t = new Track();
        int n = Math.max(1, (x.length - N) / HOP);
        t.frames = n;
        t.dur = x.length / (double) SR;
        t.rms = new float[n];
        t.semi = new float[n];
        t.mel = new float[n * BANDS];
        float[] win = new float[N], re = new float[N], im = new float[N];
        for (int i = 0; i < N; i++) win[i] = (float) (0.5 - 0.5 * Math.cos(2 * Math.PI * i / (N - 1)));
        int[] edge = new int[BANDS + 2];
        double lo = mel(80), hi = mel(SR / 2.0 - 200);
        for (int i = 0; i < edge.length; i++) edge[i] = (int) Math.round(700 * (Math.pow(10, (lo + (hi - lo) * i / (BANDS + 1)) / 2595) - 1) / (SR / (double) N));
        t.top = -200;
        for (int f = 0; f < n; f++) {
            int i0 = f * HOP;
            double s = 0;
            for (int j = 56; j < 456; j++) { float v = at(x, i0 + j); s += v * v; }
            t.rms[f] = (float) (20 * Math.log10(Math.sqrt(s / 400) + 1e-6));
            t.top = Math.max(t.top, t.rms[f]);
            for (int j = 0; j < N; j++) { re[j] = at(x, i0 + j) * win[j]; im[j] = 0; }
            fft(re, im);
            for (int m = 0; m < BANDS; m++) {
                double e = 0;
                for (int k = edge[m]; k <= edge[m + 2]; k++) {
                    double w = k < edge[m + 1] ? (k - edge[m]) / (double) Math.max(1, edge[m + 1] - edge[m]) : (edge[m + 2] - k) / (double) Math.max(1, edge[m + 2] - edge[m + 1]);
                    e += w * (re[k] * re[k] + im[k] * im[k]);
                }
                t.mel[f * BANDS + m] = (float) Math.log(e + 1e-6);
            }
        }
        t.gate = t.top - 38;
        List<Float> v = new ArrayList<>();
        for (int f = 0; f < n; f++) {
            double hz = t.rms[f] < t.gate ? 0 : pitch(x, f * HOP);
            t.semi[f] = hz > 0 ? (float) (12 * Math.log(hz / 100) / Math.log(2)) : Float.NaN;
            if (hz > 0) v.add(t.semi[f]);
        }
        v.sort(null);
        t.med = v.isEmpty() ? 0 : v.get(v.size() / 2);
        for (int f = 0; f < n; f++) if (Math.abs(t.semi[f] - t.med) > 14) t.semi[f] = Float.NaN;               // octave slips
        float[] raw = t.semi.clone();
        for (int f = 2; f < n - 2; f++) {
            if (Float.isNaN(raw[f])) continue;
            float[] w = Arrays.copyOfRange(raw, f - 2, f + 3);
            Arrays.sort(w);                                                                                     // (NaN sorts last)
            int k = 0;
            while (k < 5 && !Float.isNaN(w[k])) k++;
            t.semi[f] = w[k / 2];
        }
        steady(t.semi);
        int a = 0, b = n - 1;
        while (a < n - 1 && t.rms[a] < t.gate) a++;
        while (b > a && t.rms[b] < t.gate) b--;
        t.start = a * HOP / (double) SR;
        t.end = (b + 1) * HOP / (double) SR;
        return t;
    }

    /** Takes out what is no melody: pitches far from those around them (the slips of the measuring) and scraps shorter than 40 ms. */
    private static void steady(float[] s) {
        float[] raw = s.clone();
        for (int f = 0; f < s.length; f++) {
            if (Float.isNaN(raw[f])) continue;
            float[] w = Arrays.copyOfRange(raw, Math.max(0, f - 15), Math.min(s.length, f + 16));
            Arrays.sort(w);
            int k = 0;
            while (k < w.length && !Float.isNaN(w[k])) k++;
            if (Math.abs(raw[f] - w[k / 2]) > 5) s[f] = Float.NaN;
        }
        for (int f = 0; f < s.length; ) {
            int e = f;
            while (e < s.length && !Float.isNaN(s[e]) && (e == f || Math.abs(s[e] - s[e - 1]) < 2)) e++;
            if (e - f > 0 && e - f < 4) Arrays.fill(s, f, e, Float.NaN);
            f = Math.max(e, f + 1);
        }
    }

    private static float at(float[] x, int i) { return i < x.length ? x[i] : 0; }
    private static double mel(double f) { return 2595 * Math.log10(1 + f / 700); }

    private static float[] bands(Track t, int n) {
        float[] out = new float[n * BANDS], mean = new float[BANDS];
        for (int f = 0; f < n; f++) for (int m = 0; m < BANDS; m++) {
            float v = (t.mel[f * STEP * BANDS + m] + t.mel[Math.min(t.frames - 1, f * STEP + 1) * BANDS + m]) / 2;
            out[f * BANDS + m] = v;
            mean[m] += v / n;
        }
        for (int i = 0; i < out.length; i++) out[i] -= mean[i % BANDS];
        return out;
    }

    /** The recording lined up with the original: pairs of frames; null when one of them is too short. */
    static int[][] align(Track a, Track b) {
        int na = a.frames / STEP, nb = b.frames / STEP;
        if (na < 3 || nb < 3) return null;
        float[] fa = bands(a, na), fb = bands(b, nb);
        int w = nb + 1, band = Math.max(40, Math.abs(na - nb) + 30);
        float[] d = new float[(na + 1) * w];
        byte[] from = new byte[d.length];
        Arrays.fill(d, Float.MAX_VALUE);
        d[0] = 0;
        float pen = 1.2f;
        for (int i = 1; i <= na; i++) {
            int mid = Math.round(i * nb / (float) na);
            for (int j = Math.max(1, mid - band); j <= Math.min(nb, mid + band); j++) {
                double s = 0;
                for (int m = 0; m < BANDS; m++) { float q = fa[(i - 1) * BANDS + m] - fb[(j - 1) * BANDS + m]; s += q * q; }
                float c = (float) Math.sqrt(s), x = d[(i - 1) * w + j - 1], u = d[(i - 1) * w + j] + pen, l = d[i * w + j - 1] + pen;
                byte k = x <= u && x <= l ? (byte) 0 : u <= l ? (byte) 1 : (byte) 2;
                d[i * w + j] = c + (k == 0 ? x : k == 1 ? u : l);
                from[i * w + j] = k;
            }
        }
        List<int[]> p = new ArrayList<>();
        for (int i = na, j = nb; i > 0 && j > 0; ) {
            p.add(new int[]{(i - 1) * STEP, (j - 1) * STEP});
            byte k = from[i * w + j];
            if (k != 2) i--;
            if (k != 1) j--;
        }
        java.util.Collections.reverse(p);
        return p.toArray(new int[0][]);
    }

    private static double alike(List<double[]> v) {
        int n = v.size();
        if (n < 5) return Double.NaN;
        double ma = 0, mb = 0, s = 0, va = 0, vb = 0;
        for (double[] p : v) { ma += p[0] / n; mb += p[1] / n; }
        for (double[] p : v) { double x = p[0] - ma, y = p[1] - mb; s += x * y; va += x * x; vb += y * y; }
        return va == 0 || vb == 0 ? Double.NaN : s / Math.sqrt(va * vb);
    }

    private static int pauses(Track t) {
        int c = 0, run = 0;
        for (int f = (int) Math.round(t.start * SR / HOP); f < Math.min(t.frames, Math.round(t.end * SR / HOP)); f++) {
            if (t.rms[f] < t.gate + 6) run++;
            else { if (run > 20) c++; run = 0; }
        }
        return c;
    }

    private static double range(Track t) {
        List<Float> v = new ArrayList<>();
        for (float s : t.semi) if (!Float.isNaN(s)) v.add(s);
        v.sort(null);
        return v.size() <= 10 ? Double.NaN : v.get((int) (v.size() * 0.95)) - v.get((int) (v.size() * 0.05));
    }

    /** How close MINE is to the original; null when there is too little sound to say. */
    public static Match compare(Track a, Track mine) {
        int[][] path = align(a, mine);
        if (path == null) return null;
        Match m = new Match();
        m.path = path;
        List<double[]> mel = new ArrayList<>(), loud = new ArrayList<>();
        double rs = a.start * SR / HOP, re = a.end * SR / HOP, ts = mine.start * SR / HOP, te = mine.end * SR / HOP, dev = 0;
        for (int[] p : path) {
            int i = p[0], j = p[1];
            if (i < rs || i > re || j < ts || j > te || i >= a.frames || j >= mine.frames) continue;
            dev += Math.abs((i - rs) / Math.max(1, re - rs) - (j - ts) / Math.max(1, te - ts));
            if (!Float.isNaN(a.semi[i]) && !Float.isNaN(mine.semi[j])) mel.add(new double[]{a.semi[i] - a.med, mine.semi[j] - mine.med});
            loud.add(new double[]{a.rms[i], mine.rms[j]});
        }
        mel.sort((p, q) -> Double.compare(Math.abs(p[0] - p[1]), Math.abs(q[0] - q[1])));
        m.melody = alike(mel.subList(0, mel.size() * 9 / 10));                              // (the pairs that fit worst are mostly slips)
        m.loud = alike(loud);
        if (!loud.isEmpty()) m.rhythm = Math.max(0, 1 - dev / loud.size() * 4);
        double la = a.end - a.start, lm = mine.end - mine.start;
        if (la > 0 && lm > 0) m.rate = lm / la;
        m.range = range(a);
        m.mineRange = range(mine);
        m.pauses = pauses(a);
        m.minePauses = pauses(mine);
        double sum = 0, w = 0;
        double[][] parts = {{m.melody, 0.45}, {m.rhythm, 0.35}, {m.loud, 0.2}};
        for (double[] p : parts) if (!Double.isNaN(p[0])) { sum += Math.max(0, p[0]) * p[1]; w += p[1]; }
        if (w > 0) m.score = (int) Math.round(100 * sum / w);
        return m;
    }

    /** What to do better, the most useful first. */
    public static List<String> tips(Match m) {
        List<String> t = new ArrayList<>();
        if (!Double.isNaN(m.rate)) {
            if (m.rate > 1.12) t.add("You were " + Math.round((m.rate - 1) * 100) + "% slower. Try it at 0.8 first, then keep up.");
            else if (m.rate < 0.88) t.add("You were " + Math.round((1 / m.rate - 1) * 100) + "% faster. Let the words take their time.");
            else t.add("Your speed is close to the original.");
        }
        if (!Double.isNaN(m.melody)) t.add(m.melody > 0.75 ? "The melody follows the original closely."
                : m.melody > 0.45 ? "The melody goes up and down in about the same places. Listen again to the stressed words."
                : "The melody differs. Listen once more to the ups and downs only, then speak.");
        if (!Double.isNaN(m.range) && !Double.isNaN(m.mineRange)) {
            double d = m.mineRange - m.range;
            if (d < -3) t.add("Your voice stayed flatter than the original. Be more expressive.");
            else if (d > 3) t.add("Your voice moves up and down more than the original. Calm it a little.");
        }
        if (m.rhythm < 0.7) t.add("The rhythm differs. Look at where your words fall in the graph.");
        if (m.pauses != m.minePauses) t.add(String.format(Locale.ROOT, "Pauses: %d in the original, %d in yours.", m.pauses, m.minePauses));
        return t;
    }
}
