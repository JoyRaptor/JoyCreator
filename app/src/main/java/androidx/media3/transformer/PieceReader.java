package androidx.media3.transformer;

import android.content.Context;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.OptIn;
import androidx.media3.common.C;
import androidx.media3.common.Format;
import androidx.media3.common.MediaItem;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.common.Tracks;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.decoder.DecoderInputBuffer;
import androidx.media3.exoplayer.DefaultLoadControl;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.Renderer;
import androidx.media3.exoplayer.source.MediaSource;

import java.nio.ByteBuffer;

/**
 * Reads a piece of a file's sound exactly as an export does (AUD-live), for the preview's lanes: Media3's own sound renderer for
 * exports, with our patch in it, so a cut falls on the same sample in both. In Media3's package because that renderer is
 * closed to others. Media3's own loader keeps up to 50 s and 13 MB in memory; this keeps two seconds.
 */
@OptIn(markerClass = UnstableApi.class)
public final class PieceReader implements AssetLoader.Listener {

    /** Takes the sound, on the reading thread. */
    public interface Sink {
        /** What comes: its rate and channels, 16 bit. */
        void format(int rate, int channels);

        /** Whether {@code bytes} more fit now; if not it is asked again a moment later. */
        boolean room(int bytes);

        /** The next sound; its first sample is {@code us} after the start asked for, by the file's own times. */
        void sound(@NonNull ByteBuffer pcm, long us);

        /** It is all there, or ({@code trouble} not null) it cannot be read further. */
        void end(@Nullable Exception trouble);
    }

    private final Sink sink;
    private final ExoPlayer player;
    private final DecoderInputBuffer buffer = new DecoderInputBuffer(DecoderInputBuffer.BUFFER_REPLACEMENT_MODE_DIRECT);
    private volatile boolean ended;
    private boolean known, asleep;   // opening looper
    /** For the log: how often it looked for work, had no room for it, and waited for the file; reading looper, read from any. */
    private volatile int looked, full, packets, waited;

    /** @param open the looper this is made and released on; {@code read} the one it reads on (any number may share it) */
    public PieceReader(@NonNull Context context, @NonNull MediaItem piece, @NonNull MediaSource.Factory sources,
                       @NonNull Looper open, @NonNull Looper read, @NonNull Sink sink) {
        this.sink = sink;
        buffer.ensureSpaceForWrite(16_384);   // the renderer writes the end into it even when nothing came before
        DefaultDecoderFactory decoders = new DefaultDecoderFactory.Builder(context).setEnableDecoderFallback(true).build();
        TransformerMediaClock clock = new TransformerMediaClock();
        player = new ExoPlayer.Builder(context, (handler, video, audio, text, meta) -> new Renderer[]{
                new ExoAssetLoaderAudioRenderer(decoders, clock, this, null)})
                .setMediaSourceFactory(sources)
                .setLooper(open)
                .setPlaybackLooper(read)
                .setLoadControl(new DefaultLoadControl.Builder().setBufferDurationsMs(2_000, 2_000, 50, 50)
                        .setTargetBufferBytes(9 * C.DEFAULT_BUFFER_SEGMENT_SIZE).setPrioritizeTimeOverSizeThresholds(false).build())
                .setUsePlatformDiagnostics(false)
                .build();
        player.addListener(new Player.Listener() {
            @Override public void onTracksChanged(@NonNull Tracks tracks) {
                if (tracks.isTypeSelected(C.TRACK_TYPE_AUDIO)) {
                    known = true;
                    player.setPlayWhenReady(!asleep);
                }
                else if (!tracks.isEmpty()) finish(new IllegalStateException("no sound in it"));
            }

            @Override public void onPlaybackStateChanged(int state) { if (state == Player.STATE_BUFFERING) waited++; }

            @Override public void onPlayerError(@NonNull PlaybackException e) { finish(e); }
        });
        player.setMediaItem(piece);
        player.prepare();
    }

    /** Asleep it takes no time from the phone; awake it goes on where it was. On the opening looper. */
    public void sleep(boolean now) {
        asleep = now;
        if (known && !ended) player.setPlayWhenReady(!now);
    }

    @NonNull public String report() { return "looked " + looked + ", no room " + full + ", packets " + packets + ", waited for the file " + waited; }

    /** On the opening looper. */
    public void release() {
        ended = true;
        player.release();
    }

    private void finish(@Nullable Exception trouble) {
        if (ended) return;
        ended = true;
        sink.end(trouble);
    }

    @Override public void onDurationUs(long durationUs) { }

    @Override public void onTrackCount(int trackCount) { }

    @Override public boolean onTrackAdded(@NonNull Format inputFormat, int supportedOutputTypes) { return true; }

    @Override public void onError(@NonNull ExportException e) { finish(e); }

    @Override public SampleConsumer onOutputFormat(@NonNull Format format) {
        sink.format(format.sampleRate, format.channelCount);
        return new SampleConsumer() {
            @Nullable @Override public DecoderInputBuffer getInputBuffer() {
                looked++;
                if (!ended && sink.room(16_384)) return buffer;
                full++;
                return null;
            }

            @Override public boolean queueInputBuffer() {
                if (buffer.isEndOfStream()) finish(null);
                else if (buffer.data != null && buffer.data.hasRemaining() && !ended) sink.sound(buffer.data, buffer.timeUs);
                packets++;
                buffer.clear();
                return true;
            }
        };
    }
}
