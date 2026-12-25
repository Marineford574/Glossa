package com.batchmine.pocket;

import android.content.Context;
import android.content.SharedPreferences;
import android.widget.LinearLayout;

import androidx.media3.common.C;
import androidx.media3.common.audio.AudioProcessor;
import androidx.media3.common.audio.BaseAudioProcessor;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.exoplayer.DefaultRenderersFactory;
import androidx.media3.exoplayer.audio.AudioSink;
import androidx.media3.exoplayer.audio.DefaultAudioSink;

import com.batchmine.pocket.core.Leveler;

import java.nio.ByteBuffer;
import java.nio.ShortBuffer;

/** "Volume boost" and "Even volume" (25 Dec 2026), kept apart for videos, podcasts and audiobooks; a change is heard at once. */
@UnstableApi
final class Loud {
    private Loud() { }

    static final String VIDEO = "video", POD = "pod", BOOK = "book";
    static final float[] STEPS = {1f, 1.5f, 2f, 3f};
    static final String[] NAMES = {"Off", "1.5×", "2×", "3×"};

    private static volatile float boost = 1f;
    private static volatile boolean even;

    static float boost(String kind) { return App.get().prefs().getFloat("loud_boost_" + kind, 1f); }

    static boolean even(String kind) { return App.get().prefs().getBoolean("loud_even_" + kind, false); }

    /** What plays from now on is of this kind. */
    static void use(String kind) { boost = boost(kind); even = even(kind); }

    /** The two rows of a settings group. */
    static void rows(LinearLayout g, String kind) {
        SharedPreferences sp = App.get().prefs();
        int cur = 0;
        for (int i = 0; i < STEPS.length; i++) if (Math.abs(STEPS[i] - boost(kind)) < 0.01f) cur = i;
        Menu.segRow(g, "Volume boost", NAMES, cur, i -> { sp.edit().putFloat("loud_boost_" + kind, STEPS[i]).apply(); use(kind); });
        Ui.switchRow(g, "Even volume", "Quiet voices up, loud music down.", even(kind), (b, on) -> { sp.edit().putBoolean("loud_even_" + kind, on).apply(); use(kind); });
    }

    /** ExoPlayer's parts, with this one in the way of the sound. */
    static DefaultRenderersFactory parts(Context c) {
        return new DefaultRenderersFactory(c) {
            @Override protected AudioSink buildAudioSink(Context x, boolean floats, boolean speeds) {
                return new DefaultAudioSink.Builder(x).setEnableAudioOutputPlaybackParameters(speeds).setAudioProcessors(new AudioProcessor[]{new Through()}).build();
            }
        };
    }

    /** The sound passes through here on its way out. */
    static final class Through extends BaseAudioProcessor {
        private Leveler lev;
        private short[] buf = new short[0];

        @Override protected AudioFormat onConfigure(AudioFormat f) { return f.encoding == C.ENCODING_PCM_16BIT ? f : AudioFormat.NOT_SET; }

        @Override public void queueInput(ByteBuffer in) {
            int n = in.remaining();
            if (n == 0) return;
            ByteBuffer out = replaceOutputBuffer(n);
            if (lev == null || boost == 1f && !even) out.put(in);
            else {
                ShortBuffer s = in.asShortBuffer();
                int k = s.remaining();
                if (buf.length < k) buf = new short[k];
                s.get(buf, 0, k);
                lev.run(buf, k, boost, even);
                out.asShortBuffer().put(buf, 0, k);
                in.position(in.limit());
                out.position(k * 2);
            }
            out.flip();
        }

        @Override protected void onFlush(StreamMetadata m) { lev = inputAudioFormat.sampleRate > 0 ? new Leveler(inputAudioFormat.sampleRate, inputAudioFormat.channelCount) : null; }

        @Override protected void onReset() { lev = null; buf = new short[0]; }
    }
}
