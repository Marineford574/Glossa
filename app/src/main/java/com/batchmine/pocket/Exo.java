package com.batchmine.pocket;

import android.content.Context;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.view.SurfaceView;

import androidx.media3.common.AudioAttributes;
import androidx.media3.common.C;
import androidx.media3.common.Format;
import androidx.media3.common.MediaItem;
import androidx.media3.common.MimeTypes;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.TrackSelectionOverride;
import androidx.media3.common.TrackSelectionParameters;
import androidx.media3.common.Tracks;
import androidx.media3.common.VideoSize;
import androidx.media3.datasource.DefaultDataSource;
import androidx.media3.datasource.DefaultHttpDataSource;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;
import androidx.media3.extractor.DefaultExtractorsFactory;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiFunction;
import java.util.function.Consumer;

/**
 * Plays videos and sound with Google's ExoPlayer (24 Dec 2026), for the player and headphone mode. Before, Android's own player did it: that one
 * jumps to the nearest key picture on many phones, forgets the speed, and needs the file opened again for another sound track.
 * Everything here belongs to the screen's thread.
 */
final class Exo implements androidx.media3.common.Player.Listener {
    /** One sound track of the video: its language as the file writes it, the name the file gives it, and whether this phone can play it. */
    static final class Sound {
        final String lang, label, kind;
        final boolean plays;
        final Tracks.Group group;

        Sound(Tracks.Group g) {
            group = g;
            Format f = g.getTrackFormat(0);
            lang = f.language == null ? "" : f.language;
            label = f.label == null ? "" : f.label.trim();
            kind = f.sampleMimeType == null ? "" : f.sampleMimeType;
            plays = g.isSupported();
        }
    }

    /** Makes the player underneath (the tests put another one here). */
    static BiFunction<Context, Boolean, androidx.media3.common.Player> maker = Exo::make;

    private static androidx.media3.common.Player make(Context c, boolean background) {
        DefaultHttpDataSource.Factory web = new DefaultHttpDataSource.Factory().setUserAgent("GlossaPocket").setAllowCrossProtocolRedirects(true)
                .setConnectTimeoutMs(15000).setReadTimeoutMs(60000);            // the PC may need a while for the first piece of a converted video
        DefaultExtractorsFactory boxes = new DefaultExtractorsFactory().setConstantBitrateSeekingEnabled(true);
        ExoPlayer p = new ExoPlayer.Builder(c.getApplicationContext(), Loud.parts(c.getApplicationContext()))
                .setMediaSourceFactory(new DefaultMediaSourceFactory(new DefaultDataSource.Factory(c.getApplicationContext(), web), boxes))
                .setWakeMode(background ? C.WAKE_MODE_NETWORK : C.WAKE_MODE_NONE)
                .build();
        // in the player a call or another app pauses it and it goes on afterwards; headphone mode looks after that itself (Listen.focus)
        p.setAudioAttributes(new AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(background ? C.AUDIO_CONTENT_TYPE_SPEECH : C.AUDIO_CONTENT_TYPE_MOVIE).build(), !background);
        return p;
    }

    /** What it plays, for the volume (Loud): a video, a podcast or an audiobook. */
    String kind = Loud.VIDEO;
    private final androidx.media3.common.Player p;
    private final Handler h = new Handler(Looper.getMainLooper());
    private String lang = "";
    private int chosen = -1;
    private boolean ready, tracksSeen;
    private int length = -1;                                 // the last one known: it is asked for while the player rests too

    /** It is open and can play (once for each open). */
    Runnable onReady = () -> { };
    Runnable onEnd = () -> { };
    Consumer<PlaybackException> onFail = e -> { };
    /** Part of it cannot be played on this phone: "video" or "audio", and what kind it is ("video/hevc"). */
    java.util.function.BiConsumer<String, String> onDeaf = (what, kind) -> { };
    Consumer<VideoSize> onSize = s -> { };
    Consumer<Boolean> onWait = w -> { };

    /** SOUNDONLY: headphone mode, which needs no picture. */
    Exo(Context c, boolean soundOnly) {
        p = maker.apply(c, soundOnly);
        p.addListener(this);
        if (soundOnly) p.setTrackSelectionParameters(p.getTrackSelectionParameters().buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, true).build());
    }

    void show(SurfaceView v) { p.setVideoSurfaceView(v); }

    /** Opens it at AT (ms) and does not play yet. LANG and CHOSEN: which of its sound tracks (Tracks.pick). */
    void open(Uri u, int at, String lang, int chosen) {
        this.lang = lang; this.chosen = chosen;
        ready = tracksSeen = false;
        length = -1;
        p.setPlayWhenReady(false);
        p.setTrackSelectionParameters(p.getTrackSelectionParameters().buildUpon().clearOverridesOfType(C.TRACK_TYPE_AUDIO).build());
        p.setMediaItem(item(u), Math.max(0, at));
        p.prepare();
    }

    static MediaItem item(Uri u) {
        MediaItem.Builder b = new MediaItem.Builder().setUri(u);
        String s = u.toString();
        if (s.contains("/api/pocket/hls?") || s.endsWith(".m3u8")) b.setMimeType(MimeTypes.APPLICATION_M3U8);       // converted by the PC, in pieces
        return b.build();
    }

    boolean ready() { return ready; }

    void start() {
        Loud.use(kind);
        if (p.getPlaybackState() == androidx.media3.common.Player.STATE_ENDED) p.seekTo(0);
        if (p.getPlaybackState() == androidx.media3.common.Player.STATE_IDLE && p.getMediaItemCount() > 0) p.prepare();       // after a fault, or a rest
        if (p.getPlayWhenReady() && p.getPlaybackSuppressionReason() != androidx.media3.common.Player.PLAYBACK_SUPPRESSION_REASON_NONE) p.pause();       // quiet because of a call: ask for the sound again
        p.play();
    }

    void pause() { p.pause(); }

    void seekTo(int ms) { p.seekTo(Math.max(0, length > 0 ? Math.min(ms, length) : ms)); }

    int at() { return (int) Math.max(0, p.getCurrentPosition()); }

    /** The length in ms; -1 until it is known. */
    int length() {
        long d = p.getDuration();
        if (d != C.TIME_UNSET && d > 0) length = (int) d;
        return length;
    }

    /** Whether it is meant to play: also while it waits for the next piece from the PC, but not while a call has the sound. */
    boolean plays() {
        int st = p.getPlaybackState();
        return p.getPlayWhenReady() && (st == androidx.media3.common.Player.STATE_READY || st == androidx.media3.common.Player.STATE_BUFFERING)
                && p.getPlaybackSuppressionReason() == androidx.media3.common.Player.PLAYBACK_SUPPRESSION_REASON_NONE;
    }

    /** 0 to 1 of the loudness it has by itself (the end of the sleep timer: Nod). */
    void volume(float v) { p.setVolume(v); }

    void speed(float s) { p.setPlaybackSpeed(Math.max(0.25f, Math.min(4f, s))); }

    /** Lets go of the phone's decoder (another app may need it) but keeps the place; start() or wake() opens it again. */
    void rest() { length(); p.stop(); }

    void wake() { if (p.getPlaybackState() == androidx.media3.common.Player.STATE_IDLE && p.getMediaItemCount() > 0) p.prepare(); }

    void release() { h.removeCallbacksAndMessages(null); p.removeListener(this); p.release(); }

    // ---------------------------------------------------------------- sound tracks
    List<Sound> sounds() {
        List<Sound> out = new ArrayList<>();
        for (Tracks.Group g : p.getCurrentTracks().getGroups()) if (g.getType() == C.TRACK_TYPE_AUDIO && g.length > 0) out.add(new Sound(g));
        return out;
    }

    /** The sound track CHOSEN from now on (-1: the one in the language you learn), without opening the video again. */
    void sound(int chosen) {
        this.chosen = chosen;
        List<Sound> all = sounds();
        List<String> ls = new ArrayList<>();
        for (Sound s : all) ls.add(s.plays ? s.lang : "");
        int k = com.batchmine.pocket.Tracks.pick(ls, lang, chosen);
        TrackSelectionParameters.Builder b = p.getTrackSelectionParameters().buildUpon().clearOverridesOfType(C.TRACK_TYPE_AUDIO);
        if (k >= 0 && all.get(k).plays) b.setOverrideForType(new TrackSelectionOverride(all.get(k).group.getMediaTrackGroup(), 0));
        p.setTrackSelectionParameters(b.build());
    }

    @Override public void onTracksChanged(Tracks t) {
        if (tracksSeen || t.isEmpty()) return;
        tracksSeen = true;
        sound(chosen);
        boolean noSound = false, noPicture = false, sound = false, picture = false;
        String a = "", v = "";
        for (Tracks.Group g : t.getGroups()) {
            String kind = g.length == 0 || g.getTrackFormat(0).sampleMimeType == null ? "" : g.getTrackFormat(0).sampleMimeType;
            if (g.getType() == C.TRACK_TYPE_AUDIO) { if (g.isSupported()) sound = true; else { noSound = true; a = kind; } }
            if (g.getType() == C.TRACK_TYPE_VIDEO) { if (g.isSupported()) picture = true; else { noPicture = true; v = kind; } }
        }
        String kind = noPicture && !picture ? v : a;
        if (noPicture && !picture || noSound && !sound) { String what = noPicture && !picture ? "video" : "audio"; h.post(() -> onDeaf.accept(what, kind)); }
    }

    // ---------------------------------------------------------------- what it says
    @Override public void onPlaybackStateChanged(int st) {
        onWait.accept(st == androidx.media3.common.Player.STATE_BUFFERING);
        if (st == androidx.media3.common.Player.STATE_READY && !ready) { ready = true; length(); onReady.run(); }
        if (st == androidx.media3.common.Player.STATE_ENDED && ready) onEnd.run();
    }

    @Override public void onPlayerError(PlaybackException e) { onFail.accept(e); }

    @Override public void onVideoSizeChanged(VideoSize s) { onSize.accept(s); }

    /** Whether it failed because nothing came over the network (the PC is off, no Wi-Fi), not because of what is in the file. */
    static boolean away(PlaybackException e) {
        switch (e.errorCode) {
            case PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED:
            case PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT:
            case PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS:
            case PlaybackException.ERROR_CODE_IO_UNSPECIFIED:
            case PlaybackException.ERROR_CODE_TIMEOUT:
                return true;
            default: return false;
        }
    }

    /** "DTS" for audio/vnd.dts: what the files' names call it. */
    static String kindName(String mime) {
        String m = mime == null ? "" : mime;
        if (m.startsWith("audio/vnd.dts")) return "DTS";
        switch (m) {
            case MimeTypes.AUDIO_AC3: return "Dolby Digital";
            case MimeTypes.AUDIO_E_AC3: case MimeTypes.AUDIO_E_AC3_JOC: return "Dolby Digital Plus";
            case MimeTypes.AUDIO_TRUEHD: return "Dolby TrueHD";
            case MimeTypes.VIDEO_H265: return "HEVC";
            case MimeTypes.VIDEO_AV1: return "AV1";
            case MimeTypes.VIDEO_DOLBY_VISION: return "Dolby Vision";
            default: return m.contains("/") ? m.substring(m.indexOf('/') + 1).replace("x-", "").replace("vnd.", "").toUpperCase(java.util.Locale.ROOT) : "";
        }
    }
}
