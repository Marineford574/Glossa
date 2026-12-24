package com.batchmine.pocket;

import android.content.Context;
import android.net.Uri;

import androidx.mediarouter.media.MediaRouteSelector;
import androidx.mediarouter.media.MediaRouter;

import com.google.android.gms.cast.CastMediaControlIntent;
import com.google.android.gms.cast.MediaInfo;
import com.google.android.gms.cast.MediaLoadRequestData;
import com.google.android.gms.cast.MediaMetadata;
import com.google.android.gms.cast.MediaSeekOptions;
import com.google.android.gms.cast.MediaStatus;
import com.google.android.gms.cast.MediaTrack;
import com.google.android.gms.cast.framework.CastContext;
import com.google.android.gms.cast.framework.CastOptions;
import com.google.android.gms.cast.framework.CastSession;
import com.google.android.gms.cast.framework.OptionsProvider;
import com.google.android.gms.cast.framework.SessionManagerListener;
import com.google.android.gms.cast.framework.SessionProvider;
import com.google.android.gms.cast.framework.media.CastMediaOptions;
import com.google.android.gms.cast.framework.media.RemoteMediaClient;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/** A Chromecast, or a TV with Google Cast in it (24 Dec 2026), through Google's own player on the TV. Everything on the screen's thread. */
final class CastScreen implements Tv.Screen {
    /** Google's library asks for this class by its name (AndroidManifest.xml). */
    public static final class Options implements OptionsProvider {
        @Override public CastOptions getCastOptions(Context c) {
            return new CastOptions.Builder().setReceiverApplicationId(CastMediaControlIntent.DEFAULT_MEDIA_RECEIVER_APPLICATION_ID)
                    .setStopReceiverApplicationWhenEndingSession(true).setResumeSavedSession(false).setEnableReconnectionService(false)
                    .setCastMediaOptions(new CastMediaOptions.Builder().setNotificationOptions(null).setMediaSessionEnabled(false).build()).build();      // the notification is Tv's
        }

        @Override public List<SessionProvider> getAdditionalSessionProviders(Context c) { return null; }
    }

    // ---------------------------------------------------------------- finding one
    /** Looks for TVs while the list is open. */
    static final class Finder {
        private final MediaRouter router;
        private final MediaRouteSelector which = new MediaRouteSelector.Builder().addControlCategory(CastMediaControlIntent.categoryForCast(CastMediaControlIntent.DEFAULT_MEDIA_RECEIVER_APPLICATION_ID)).build();
        private final MediaRouter.Callback cb;
        private final CastContext cast;
        private SessionManagerListener<CastSession> waiting;

        Finder(Context c, CastContext cast, Runnable changed) {
            this.cast = cast;
            router = MediaRouter.getInstance(c.getApplicationContext());
            cb = new MediaRouter.Callback() {
                @Override public void onRouteAdded(MediaRouter r, MediaRouter.RouteInfo i) { changed.run(); }
                @Override public void onRouteRemoved(MediaRouter r, MediaRouter.RouteInfo i) { changed.run(); }
                @Override public void onRouteChanged(MediaRouter r, MediaRouter.RouteInfo i) { changed.run(); }
            };
            router.addCallback(which, cb, MediaRouter.CALLBACK_FLAG_REQUEST_DISCOVERY | MediaRouter.CALLBACK_FLAG_PERFORM_ACTIVE_SCAN);
        }

        List<MediaRouter.RouteInfo> found() {
            List<MediaRouter.RouteInfo> out = new ArrayList<>();
            for (MediaRouter.RouteInfo r : router.getRoutes()) if (!r.isDefaultOrBluetooth() && r.isEnabled() && r.matchesSelector(which)) out.add(r);
            return out;
        }

        void stop() { router.removeCallback(cb); }

        /** Connects to R; then OK gets the TV, or null when that failed. */
        void connect(MediaRouter.RouteInfo r, Consumer<CastScreen> ok) {
            if (waiting != null) return;
            waiting = new SessionManagerListener<CastSession>() {
                private void done(CastScreen s) { if (waiting == null) return; cast.getSessionManager().removeSessionManagerListener(waiting, CastSession.class); waiting = null; ok.accept(s); }
                @Override public void onSessionStarted(CastSession s, String id) { done(new CastScreen(cast, s)); }
                @Override public void onSessionStartFailed(CastSession s, int e) { App.get().report("The TV did not answer (" + e + ")", new IOException("cast " + e)); done(null); }
                @Override public void onSessionStarting(CastSession s) { }
                @Override public void onSessionEnding(CastSession s) { }
                @Override public void onSessionEnded(CastSession s, int e) { }
                @Override public void onSessionResuming(CastSession s, String id) { }
                @Override public void onSessionResumed(CastSession s, boolean b) { }
                @Override public void onSessionResumeFailed(CastSession s, int e) { }
                @Override public void onSessionSuspended(CastSession s, int e) { }
            };
            cast.getSessionManager().addSessionManagerListener(waiting, CastSession.class);
            r.select();
        }
    }

    /** Google's library, started when it is needed for the first time; null into THEN when this phone has none (no Google Play services). */
    static void open(Context c, Consumer<CastContext> then) {
        try {
            CastContext.getSharedInstance(c.getApplicationContext(), App.get().work).addOnCompleteListener(c.getMainExecutor(), t -> {
                if (!t.isSuccessful()) App.get().report("Google Cast does not start", t.getException());
                then.accept(t.isSuccessful() ? t.getResult() : null);
            });
        } catch (RuntimeException e) { App.get().report("Google Cast does not start", e); then.accept(null); }
    }

    // ---------------------------------------------------------------- the one that is connected
    private final CastContext cast;
    private final CastSession session;
    private Runnable changed;
    private boolean failed, gone;

    private final RemoteMediaClient.Callback states = new RemoteMediaClient.Callback() { @Override public void onStatusUpdated() { say(); } };

    private final SessionManagerListener<CastSession> life = new SessionManagerListener<CastSession>() {
        @Override public void onSessionEnded(CastSession s, int e) { gone = true; Tv t = Tv.now; if (changed != null && t != null) t.leave(); }        // stopped at the TV, or another phone took it over
        @Override public void onSessionResumed(CastSession s, boolean b) { say(); }
        @Override public void onSessionStarting(CastSession s) { }
        @Override public void onSessionStarted(CastSession s, String id) { }
        @Override public void onSessionStartFailed(CastSession s, int e) { }
        @Override public void onSessionEnding(CastSession s) { }
        @Override public void onSessionResuming(CastSession s, String id) { }
        @Override public void onSessionResumeFailed(CastSession s, int e) { onSessionEnded(s, e); }
        @Override public void onSessionSuspended(CastSession s, int e) { }
    };

    private CastScreen(CastContext cast, CastSession s) {
        this.cast = cast;
        session = s;
        RemoteMediaClient c = s.getRemoteMediaClient();
        if (c != null) c.registerCallback(states);
        cast.getSessionManager().addSessionManagerListener(life, CastSession.class);
    }

    private void say() { if (changed != null) changed.run(); }

    private RemoteMediaClient client() { return gone ? null : session.getRemoteMediaClient(); }

    @Override public String name() { return session.getCastDevice() == null || session.getCastDevice().getFriendlyName() == null ? "the TV" : session.getCastDevice().getFriendlyName(); }

    @Override public void load(String address, String kind, String title, String[] subs, String lang, int sub, long at, boolean play, float speed) {
        RemoteMediaClient c = client();
        if (c == null) { failed = true; say(); return; }
        failed = false;
        MediaMetadata md = new MediaMetadata(kind.startsWith("audio") ? MediaMetadata.MEDIA_TYPE_GENERIC : MediaMetadata.MEDIA_TYPE_MOVIE);
        md.putString(MediaMetadata.KEY_TITLE, title);
        List<MediaTrack> ts = new ArrayList<>();
        for (int k = 0; k < subs.length; k++) ts.add(new MediaTrack.Builder(k + 1, MediaTrack.TYPE_TEXT).setSubtype(MediaTrack.SUBTYPE_SUBTITLES).setName(Tv.SUB_NAMES[k + 1]).setLanguage(k == 1 ? "en" : lang)
                .setContentId(subs[k]).setContentType("text/vtt").build());
        MediaInfo.Builder info = new MediaInfo.Builder(address).setStreamType(MediaInfo.STREAM_TYPE_BUFFERED).setContentType(kind).setMetadata(md).setMediaTracks(ts);
        if (kind.equals("application/x-mpegURL")) info.setHlsSegmentFormat(com.google.android.gms.cast.HlsSegmentFormat.TS).setHlsVideoSegmentFormat(com.google.android.gms.cast.HlsVideoSegmentFormat.MPEG2_TS);
        c.load(new MediaLoadRequestData.Builder().setMediaInfo(info.build()).setAutoplay(play).setCurrentTime(at).setPlaybackRate(speed)
                .setActiveTrackIds(sub > 0 && sub <= subs.length ? new long[]{sub} : new long[0]).build())
                .setResultCallback(r -> { if (!r.getStatus().isSuccess() && r.getStatus().getStatusCode() != com.google.android.gms.cast.CastStatusCodes.REPLACED) { failed = true; say(); } });
    }

    @Override public void play() { RemoteMediaClient c = client(); if (c != null) c.play(); }

    @Override public void pause() { RemoteMediaClient c = client(); if (c != null) c.pause(); }

    @Override public void seek(long ms, Runnable done) {
        RemoteMediaClient c = client();
        if (c != null) c.seek(new MediaSeekOptions.Builder().setPosition(ms).build()).setResultCallback(r -> done.run());
    }

    @Override public void speed(float s) { RemoteMediaClient c = client(); if (c != null) c.setPlaybackRate(s); }

    @Override public void sub(int which) { RemoteMediaClient c = client(); if (c != null) c.setActiveMediaTracks(which == 0 ? new long[0] : new long[]{which}); }

    @Override public long at() { RemoteMediaClient c = client(); return c == null ? 0 : c.getApproximateStreamPosition(); }

    @Override public long length() { RemoteMediaClient c = client(); return c == null ? 0 : c.getStreamDuration(); }

    @Override public int state() {
        if (failed) return FAILED;
        RemoteMediaClient c = client();
        if (c == null) return IDLE;
        switch (c.getPlayerState()) {
            case MediaStatus.PLAYER_STATE_PLAYING: return PLAYS;
            case MediaStatus.PLAYER_STATE_PAUSED: return PAUSED;
            case MediaStatus.PLAYER_STATE_BUFFERING: case MediaStatus.PLAYER_STATE_LOADING: return WAITS;
            case MediaStatus.PLAYER_STATE_IDLE: return c.getIdleReason() == MediaStatus.IDLE_REASON_FINISHED ? ENDED : c.getIdleReason() == MediaStatus.IDLE_REASON_ERROR ? FAILED : IDLE;
            default: return IDLE;
        }
    }

    @Override public double volume() { return gone ? 0 : session.getVolume(); }

    @Override public void volume(double v) { try { if (!gone) session.setVolume(v); } catch (IOException | IllegalStateException e) { App.get().report("The TV's sound could not be changed", e); } }

    @Override public void leave() {
        RemoteMediaClient c = client();
        if (c != null) c.unregisterCallback(states);
        cast.getSessionManager().removeSessionManagerListener(life, CastSession.class);
        if (!gone) { gone = true; cast.getSessionManager().endCurrentSession(true); }
    }

    @Override public void tell(Runnable changed) { this.changed = changed; }
}
