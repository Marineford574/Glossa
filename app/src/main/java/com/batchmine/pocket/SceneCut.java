package com.batchmine.pocket;

import android.content.Context;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;

import androidx.media3.common.C;
import androidx.media3.common.MediaItem;
import androidx.media3.common.MimeTypes;
import androidx.media3.common.util.Clock;
import androidx.media3.datasource.DataSourceBitmapLoader;
import androidx.media3.effect.Presentation;
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector;
import androidx.media3.transformer.Composition;
import androidx.media3.transformer.DefaultAssetLoaderFactory;
import androidx.media3.transformer.DefaultDecoderFactory;
import androidx.media3.transformer.DefaultEncoderFactory;
import androidx.media3.transformer.EditedMediaItem;
import androidx.media3.transformer.Effects;
import androidx.media3.transformer.ExportException;
import androidx.media3.transformer.ExportResult;
import androidx.media3.transformer.Transformer;
import androidx.media3.transformer.VideoEncoderSettings;

import com.google.common.collect.ImmutableList;

import java.io.File;
import java.io.IOException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/** Cuts some seconds out of a video on the phone, made smaller (Media3's Transformer, with the phone's own encoder; 25 Dec 2026). */
final class SceneCut {
    private SceneCut() { }

    interface Cutter { void cut(Context c, Uri from, double start, double end, int height, String lang, File out) throws IOException; }
    static Cutter cutter = SceneCut::cut;                       // (another one in the tests)

    static int bits(int height) { return height <= 360 ? 500_000 : height <= 480 ? 900_000 : height <= 720 ? 2_000_000 : 4_000_000; }

    /** START to END (s) of FROM into OUT (.mp4), at most HEIGHT lines high, with the sound in LANG. Off the screen's thread; it waits until it is done. */
    @androidx.media3.common.util.UnstableApi
    static void cut(Context c, Uri from, double start, double end, int height, String lang, File out) throws IOException {
        int h = 0;
        MediaMetadataRetriever r = new MediaMetadataRetriever();
        try { r.setDataSource(c, from); h = Integer.parseInt(r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)); }
        catch (RuntimeException ignored) { /* then its own size */ }
        finally { try { r.release(); } catch (IOException | RuntimeException ignored) { } }
        MediaItem item = new MediaItem.Builder().setUri(from).setClippingConfiguration(new MediaItem.ClippingConfiguration.Builder()
                .setStartPositionMs((long) (Math.max(0, start) * 1000)).setEndPositionMs((long) (end * 1000)).build()).build();
        EditedMediaItem.Builder e = new EditedMediaItem.Builder(item);
        if (h > height) e.setEffects(new Effects(ImmutableList.of(), ImmutableList.of(Presentation.createForHeight(height))));
        CountDownLatch done = new CountDownLatch(1);
        Throwable[] no = new Throwable[1];
        Transformer[] t = new Transformer[1];
        Handler ui = new Handler(Looper.getMainLooper());
        ui.post(() -> {
            try {
                Context app = c.getApplicationContext();
                t[0] = new Transformer.Builder(app)
                        .setVideoMimeType(MimeTypes.VIDEO_H264).setAudioMimeType(MimeTypes.AUDIO_AAC)
                        .setEncoderFactory(new DefaultEncoderFactory.Builder(app).setRequestedVideoEncoderSettings(new VideoEncoderSettings.Builder().setBitrate(bits(height)).build()).build())
                        .setAssetLoaderFactory(new DefaultAssetLoaderFactory(app, new DefaultDecoderFactory.Builder(app).build(), Clock.DEFAULT, new DefaultMediaSourceFactory(app), new DataSourceBitmapLoader(app), x -> {
                            DefaultTrackSelector s = new DefaultTrackSelector(x);
                            s.setParameters(s.buildUponParameters().setPreferredAudioLanguage(lang).setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true).setForceHighestSupportedBitrate(true));
                            return s;
                        }))
                        .addListener(new Transformer.Listener() {
                            @Override public void onCompleted(Composition x, ExportResult y) { done.countDown(); }
                            @Override public void onError(Composition x, ExportResult y, ExportException z) { no[0] = z; done.countDown(); }
                        }).build();
                t[0].start(e.build(), out.getPath());
            } catch (RuntimeException x) { no[0] = x; done.countDown(); }
        });
        try {
            if (!done.await(90, TimeUnit.SECONDS)) { ui.post(() -> { if (t[0] != null) t[0].cancel(); }); throw new IOException("cutting the scene took too long"); }
        } catch (InterruptedException x) { ui.post(() -> { if (t[0] != null) t[0].cancel(); }); Thread.currentThread().interrupt(); throw new IOException("stopped"); }
        if (no[0] != null || out.length() < 1000) throw new IOException("this phone could not cut the scene", no[0]);
    }
}
