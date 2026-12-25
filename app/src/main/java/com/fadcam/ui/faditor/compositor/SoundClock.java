package com.fadcam.ui.faditor.compositor;

import android.content.Context;
import android.os.Handler;

import androidx.annotation.NonNull;
import androidx.annotation.OptIn;
import androidx.media3.common.Format;
import androidx.media3.common.Timeline;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.exoplayer.ExoPlaybackException;
import androidx.media3.exoplayer.Renderer;
import androidx.media3.exoplayer.audio.AudioRendererEventListener;
import androidx.media3.exoplayer.audio.AudioSink;
import androidx.media3.exoplayer.audio.ForwardingAudioSink;
import androidx.media3.exoplayer.audio.MediaCodecAudioRenderer;
import androidx.media3.exoplayer.mediacodec.MediaCodecAdapter;
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector;
import androidx.media3.exoplayer.source.MediaSource;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;

/**
 * Where in the player's list the sound now going INTO the effects stands. A player works on its sound a buffer (about 0.4 s
 * on an emulator) before it is heard, so whatever follows the playhead changes that sound late: keys of a clip's effect and
 * pan came 0.4 s after their place, and the first moment after a cut still had the clip before's cards. Every buffer
 * carries its own time, and the renderer knows which piece of the list that time belongs to; no playhead is asked.
 *
 * <p>All on the player's playback thread.</p>
 */
@OptIn(markerClass = UnstableApi.class)
final class SoundClock {

    /** Told before each buffer: the place in the list, and the ms into that piece, on its file's clock. */
    interface Ear { void next(int window, double mediaMs); }

    private static final class Piece {
        final long fromUs, offsetUs;
        final Object uid;

        Piece(long fromUs, long offsetUs, Object uid) { this.fromUs = fromUs; this.offsetUs = offsetUs; this.uid = uid; }
    }

    private final Ear ear;
    private final List<Piece> pieces = new ArrayList<>();
    private final Timeline.Period period = new Timeline.Period();
    @NonNull private Timeline list = Timeline.EMPTY;

    SoundClock(@NonNull Ear ear) { this.ear = ear; }

    /** The player's own sound renderer, telling this clock which piece starts where. */
    @NonNull
    Renderer renderer(@NonNull Context c, @NonNull MediaCodecAdapter.Factory codecs, @NonNull MediaCodecSelector select, boolean fallback,
                      @NonNull AudioSink sink, @NonNull Handler h, @NonNull AudioRendererEventListener l) {
        return new MediaCodecAudioRenderer(c, codecs, select, fallback, h, l, sink) {
            @Override
            protected void onEnabled(boolean joining, boolean mayRenderStartOfStream) throws ExoPlaybackException {
                pieces.clear();
                super.onEnabled(joining, mayRenderStartOfStream);
            }

            @Override
            protected void onStreamChanged(@NonNull Format[] formats, long startPositionUs, long offsetUs,
                                           @NonNull MediaSource.MediaPeriodId id) throws ExoPlaybackException {
                super.onStreamChanged(formats, startPositionUs, offsetUs, id);
                pieces.removeIf(p -> p.fromUs >= startPositionUs);
                pieces.add(new Piece(startPositionUs, offsetUs, id.periodUid));
                while (pieces.size() > 8) pieces.remove(0);
                list = getTimeline();
            }

            @Override
            protected void onTimelineChanged(@NonNull Timeline t) {
                super.onTimelineChanged(t);
                list = t;
            }
        };
    }

    /** The player's sink, telling this clock the time of every buffer before the effects get it. */
    @NonNull
    AudioSink watch(@NonNull AudioSink sink) {
        return new ForwardingAudioSink(sink) {
            @Override
            public boolean handleBuffer(@NonNull ByteBuffer buffer, long presentationTimeUs, int count) throws InitializationException, WriteException {
                buffer(presentationTimeUs);
                return super.handleBuffer(buffer, presentationTimeUs, count);
            }
        };
    }

    private void buffer(long us) {
        Piece at = null;
        for (Piece p : pieces) if (at == null || p.fromUs <= us) at = p;
        if (at == null) return;
        int i = list.getIndexOfPeriod(at.uid);
        if (i < 0) return;
        list.getPeriod(i, period);
        ear.next(period.windowIndex, Math.max(0, us - at.offsetUs + period.getPositionInWindowUs()) / 1000.0);
    }
}
