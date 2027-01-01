package com.fadcam.ui.faditor.audio;

import android.content.Context;
import android.net.Uri;
import android.os.Bundle;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.media3.common.C;
import androidx.media3.common.MediaItem;
import androidx.media3.exoplayer.drm.DrmSessionManagerProvider;
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;
import androidx.media3.exoplayer.source.FilteringMediaSource;
import androidx.media3.exoplayer.source.MediaSource;
import androidx.media3.exoplayer.source.MergingMediaSource;
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy;
import androidx.media3.extractor.DefaultExtractorsFactory;

import com.fadcam.ui.faditor.export.BunchReader;
import com.fadcam.ui.faditor.model.Clip;

import java.io.File;

/**
 * AUD-1c: a video clip's (or picture-in-picture's) clean-up copy plays in place of the video file's own sound, in the
 * preview and in the export, by ONE route: the clip's {@link MediaItem} is marked with the copy ({@link #mark}), and this
 * {@link MediaSource.Factory} turns a marked item into the picture of the original plus the sound of the copy
 * ({@link MergingMediaSource} of two {@link FilteringMediaSource}s, both with the item's own clipping).
 *
 * <p>Why it lines up: a clean copy is written on the SOURCE's clock (BakedAudioCache "Timing": source time T = file time
 * T), so the copy clipped with the same in and out points is the same stretch of sound. Everything after the source
 * (speed, volume curve, fades, effect cards, pan, transitions, loops) happens downstream exactly as for the file's own
 * sound, so none of it needs to know.</p>
 *
 * <p>Unmarked items go straight to the wrapped factory, unchanged. A marked item whose copy is gone (deleted outside
 * the app) plays the original rather than nothing.</p>
 */
public final class CleanSoundSource implements MediaSource.Factory {

    /** The {@link MediaItem.RequestMetadata} extra holding the clean copy's absolute path. */
    public static final String EXTRA = "jc.cleanSound";

    @NonNull private final MediaSource.Factory base;
    /** The export's: a film whose sound is stamped in bunches gets a reader that hands it on in time. */
    @Nullable private Context bunches;

    public CleanSoundSource(@NonNull MediaSource.Factory base) {
        this.base = base;
    }

    /**
     * Media3's readers, with an MP3 found by counting its frames. Its other ways (a table of a hundred points, or the
     * average size of a frame) put a cut from the middle of a song some way off its place.
     */
    @NonNull
    public static DefaultExtractorsFactory exactExtractors() {
        return new DefaultExtractorsFactory().setMp3ExtractorFlags(
                androidx.media3.extractor.mp3.Mp3Extractor.FLAG_ENABLE_INDEX_SEEKING);
    }

    /** The factory the export's asset loader and the preview players use: media3's own, wrapped. */
    @NonNull
    public static CleanSoundSource create(@NonNull Context context) {
        return new CleanSoundSource(new DefaultMediaSourceFactory(context, exactExtractors()));
    }

    /** {@link #create} for the export, where a cut in a film stamped in bunches must not throw a bunch away ({@link BunchReader}). */
    @NonNull
    public static CleanSoundSource forExport(@NonNull Context context) {
        CleanSoundSource s = create(context);
        s.bunches = context;
        return s;
    }

    @NonNull
    private MediaSource own(@NonNull MediaItem item) {
        MediaSource.Factory f = bunches == null || item.localConfiguration == null ? null
                : BunchReader.sources(bunches, item.localConfiguration.uri, exactExtractors());
        return (f == null ? base : f).createMediaSource(item);
    }

    /** Mark {@code b} with {@code clip}'s clean copy when it has one that is On; a no-op otherwise. */
    @NonNull
    public static MediaItem.Builder mark(@NonNull MediaItem.Builder b, @Nullable Clip clip) {
        return mark(b, clip == null ? null : clip.getCleanSoundFile());
    }

    /** Mark {@code b} with the clean copy at {@code path}; null = no mark. */
    @NonNull
    public static MediaItem.Builder mark(@NonNull MediaItem.Builder b, @Nullable String path) {
        if (path == null || path.isEmpty()) return b;
        Bundle extras = new Bundle();
        extras.putString(EXTRA, path);
        return b.setRequestMetadata(new MediaItem.RequestMetadata.Builder().setExtras(extras).build());
    }

    /** {@code item} marked with {@code clip}'s clean copy (a new item when there is one). */
    @NonNull
    public static MediaItem mark(@NonNull MediaItem item, @Nullable Clip clip) {
        String path = clip == null ? null : clip.getCleanSoundFile();
        if (path == null) return item;
        return mark(item.buildUpon(), path).build();
    }

    /** The clean copy {@code item} is marked with, or null. */
    @Nullable
    public static String markOf(@NonNull MediaItem item) {
        Bundle extras = item.requestMetadata.extras;
        return extras == null ? null : extras.getString(EXTRA);
    }

    /**
     * The item that reads the clean copy: same clipping, the copy's file, no mark. The copy is plain audio on the
     * source's clock, so the source's clipping window is the copy's.
     */
    @NonNull
    static MediaItem soundItem(@NonNull MediaItem item, @NonNull String path) {
        return new MediaItem.Builder()
                .setUri(Uri.fromFile(new File(path)))
                .setMediaId(item.mediaId + "#cleanSound")
                .setClippingConfiguration(item.clippingConfiguration)
                .build();
    }

    @NonNull
    @Override
    public MediaSource createMediaSource(@NonNull MediaItem item) {
        String path = markOf(item);
        if (path == null) return own(item);
        MediaItem plain = item.buildUpon().setRequestMetadata(MediaItem.RequestMetadata.EMPTY).build();
        if (!new File(path).isFile()) return own(plain);
        MediaSource picture = new FilteringMediaSource(base.createMediaSource(plain), C.TRACK_TYPE_VIDEO);
        MediaSource sound = new FilteringMediaSource(base.createMediaSource(soundItem(item, path)), C.TRACK_TYPE_AUDIO);
        return new MergingMediaSource(picture, sound);
    }

    /**
     * {@code picture} (an already built source of {@code item}, e.g. the seekable fragmented-MP4 one) with its sound
     * taken from {@code clip}'s clean copy; {@code picture} itself when there is none.
     */
    @NonNull
    public static MediaSource withCleanSound(@NonNull Context context, @NonNull MediaSource picture,
                                             @NonNull MediaItem item, @Nullable Clip clip) {
        String path = clip == null ? null : clip.getCleanSoundFile();
        if (path == null || !new File(path).isFile()) return picture;
        MediaSource.Factory base = new DefaultMediaSourceFactory(context, exactExtractors());
        return new MergingMediaSource(new FilteringMediaSource(picture, C.TRACK_TYPE_VIDEO),
                new FilteringMediaSource(base.createMediaSource(soundItem(item, path)), C.TRACK_TYPE_AUDIO));
    }

    @NonNull
    @Override
    public MediaSource.Factory setDrmSessionManagerProvider(@NonNull DrmSessionManagerProvider provider) {
        base.setDrmSessionManagerProvider(provider);
        return this;
    }

    @NonNull
    @Override
    public MediaSource.Factory setLoadErrorHandlingPolicy(@NonNull LoadErrorHandlingPolicy policy) {
        base.setLoadErrorHandlingPolicy(policy);
        return this;
    }

    @NonNull
    @Override
    public @C.ContentType int[] getSupportedTypes() {
        return base.getSupportedTypes();
    }
}
