package androidx.media3.exoplayer.source;

/** Harness stand-in (run-fmp4open.sh ONLY). */
public final class ProgressiveMediaSource implements MediaSource {
    /** What the player's loading thread would run. */
    public final androidx.media3.extractor.ExtractorsFactory extractors;
    private ProgressiveMediaSource(androidx.media3.extractor.ExtractorsFactory e) { extractors = e; }
    public static final class Factory {
        private final androidx.media3.extractor.ExtractorsFactory extractors;
        public Factory(androidx.media3.datasource.DataSource.Factory d, androidx.media3.extractor.ExtractorsFactory e) { extractors = e; }
        public Factory(androidx.media3.datasource.DataSource.Factory d) { extractors = null; }
        public ProgressiveMediaSource createMediaSource(androidx.media3.common.MediaItem m) { return new ProgressiveMediaSource(extractors); }
    }
}
