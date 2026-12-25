package com.batchmine.pocket;

import android.net.Uri;
import android.os.Looper;

import androidx.media3.common.C;
import androidx.media3.common.MediaItem;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.PlaybackParameters;
import androidx.media3.common.SimpleBasePlayer;
import androidx.media3.common.TrackSelectionParameters;
import androidx.media3.common.Tracks;

import com.google.common.util.concurrent.Futures;
import com.google.common.util.concurrent.ListenableFuture;

import java.util.Collections;
import java.util.List;

/** Stands in for ExoPlayer: what it is told is done at once, and the time runs with the test's clock. */
class FakeFilm extends SimpleBasePlayer {
    static FakeFilm last;
    static long length = 600000;
    static Tracks tracks = Tracks.EMPTY;

    Uri opened;
    private boolean on;
    private int state = STATE_IDLE;
    private long at, since;
    float rate = 1, loud = 1;
    boolean gone;
    TrackSelectionParameters choice = TrackSelectionParameters.DEFAULT;
    private PlaybackException fault;
    private List<MediaItemData> list = Collections.emptyList();

    /** From here on the app plays with this one. */
    static void use() { last = null; length = 600000; tracks = Tracks.EMPTY; Exo.maker = (c, sound) -> last = new FakeFilm(); }

    /** The real one again: every test that calls use() ends with this, or the next class plays with the fake one. */
    static void back() { last = null; Exo.maker = REAL; }

    private static final java.util.function.BiFunction<android.content.Context, Boolean, androidx.media3.common.Player> REAL = Exo.maker;

    FakeFilm() { super(Looper.getMainLooper()); }

    private static long now() { return android.os.SystemClock.elapsedRealtime(); }

    private long place() { return on && state == STATE_READY ? Math.min(length, at + (long) ((now() - since) * rate)) : at; }

    @Override protected State getState() {
        return new State.Builder().setAvailableCommands(new Commands.Builder().addAllCommands().build())
                .setPlayWhenReady(on, PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST).setPlaybackState(state).setPlayerError(fault).setPlaylist(list).setCurrentMediaItemIndex(list.isEmpty() ? C.INDEX_UNSET : 0)
                .setVolume(loud).setPlaybackParameters(new PlaybackParameters(rate)).setTrackSelectionParameters(choice).setContentPositionMs(this::place).build();
    }

    private static ListenableFuture<?> done() { return Futures.immediateVoidFuture(); }

    private void mark() { at = place(); since = now(); }

    @Override protected ListenableFuture<?> handleSetMediaItems(List<MediaItem> l, int index, long ms) {
        MediaItem m = l.get(0);
        opened = m.localConfiguration == null ? null : m.localConfiguration.uri;
        list = Collections.singletonList(new MediaItemData.Builder("one").setMediaItem(m).setTracks(tracks).setDurationUs(length * 1000).setIsSeekable(true).build());
        at = Math.max(0, ms); since = now(); if (state != STATE_IDLE) state = STATE_BUFFERING;
        return done();
    }

    @Override protected ListenableFuture<?> handlePrepare() { mark(); fault = null; state = STATE_READY; return done(); }
    @Override protected ListenableFuture<?> handleSetPlayWhenReady(boolean b) { mark(); on = b; return done(); }
    @Override protected ListenableFuture<?> handleSeek(int index, long ms, int command) { at = Math.max(0, ms); since = now(); if (state == STATE_ENDED) state = STATE_READY; return done(); }
    @Override protected ListenableFuture<?> handleStop() { mark(); state = STATE_IDLE; return done(); }
    @Override protected ListenableFuture<?> handleRelease() { gone = true; return done(); }
    @Override protected ListenableFuture<?> handleSetPlaybackParameters(PlaybackParameters x) { mark(); rate = x.speed; return done(); }
    @Override protected ListenableFuture<?> handleSetTrackSelectionParameters(TrackSelectionParameters x) { choice = x; return done(); }
    @Override protected ListenableFuture<?> handleSetVolume(float v) { loud = v; return done(); }
    @Override protected ListenableFuture<?> handleSetVideoOutput(Object o) { return done(); }
    @Override protected ListenableFuture<?> handleClearVideoOutput(Object o) { return done(); }

    void end() { mark(); at = length; state = STATE_ENDED; invalidateState(); }

    void fail(int code) { mark(); fault = new PlaybackException("test", null, code); state = STATE_IDLE; invalidateState(); }
}
