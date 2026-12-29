package cc.joycreator.sound;

import android.content.Context;
import android.media.MediaCodec;
import android.media.MediaDataSource;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.net.Uri;
import android.os.SystemClock;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.ui.faditor.waveform.DecodedSound;

import java.io.Closeable;
import java.io.IOException;
import java.io.InterruptedIOException;
import java.nio.ByteBuffer;

/** The first sound track of a film or song, decoded bit by bit. For one background thread. */
final class SoundDecoder implements Closeable {
    private static final long WAIT_US = 10_000, STUCK_MS = 15_000;

    /** Gets each bit that comes out: {@code samples} of {@code s.pcm}, the first heard at {@code us}. False: that is enough. */
    interface Into { boolean heard(@NonNull DecodedSound s, int samples, long us); }

    private MediaExtractor from;
    private final MediaCodec codec;
    private final DecodedSound sound;
    /** As the film says; 0 when it does not. */
    final long lengthUs;
    private boolean used;

    /** Null when there is no sound in it. */
    @Nullable
    static SoundDecoder open(@NonNull Context c, @NonNull Uri link) throws IOException {
        MediaExtractor x = new MediaExtractor();
        try {
            x.setDataSource(c, link, null);
            MediaFormat track = pick(x);
            if (track != null) return new SoundDecoder(x, track);
        } catch (IOException | RuntimeException e) {
            x.release();
            throw e;
        }
        x.release();
        return null;
    }

    /** Chooses the first sound track; null when there is none. */
    @Nullable
    static MediaFormat pick(@NonNull MediaExtractor x) {
        for (int i = 0; i < x.getTrackCount(); i++) {
            MediaFormat f = x.getTrackFormat(i);
            String kind = f.getString(MediaFormat.KEY_MIME);
            if (kind == null || !kind.startsWith("audio/")) continue;
            x.selectTrack(i);
            return f;
        }
        return null;
    }

    private SoundDecoder(MediaExtractor x, MediaFormat track) throws IOException {
        from = x;
        sound = new DecodedSound(track);
        lengthUs = track.containsKey(MediaFormat.KEY_DURATION) ? track.getLong(MediaFormat.KEY_DURATION) : 0;
        codec = MediaCodec.createDecoderByType(track.getString(MediaFormat.KEY_MIME));
        try {
            codec.configure(track, null, null, 0);
            codec.start();
        } catch (RuntimeException e) {
            codec.release();
            throw e;
        }
    }

    /** Goes on at this moment. */
    void jump(long us) {
        from.seekTo(us, MediaExtractor.SEEK_TO_CLOSEST_SYNC);
        fresh();
    }

    /** Goes on with the same film read another way. False when that has no sound. */
    boolean swap(@NonNull MediaDataSource film) throws IOException {
        MediaExtractor x = new MediaExtractor();
        try {
            x.setDataSource(film);
            if (pick(x) == null) {
                x.release();
                return false;
            }
        } catch (IOException | RuntimeException e) {
            x.release();
            throw e;
        }
        from.release();
        from = x;
        fresh();
        return true;
    }

    private void fresh() {
        if (used) codec.flush();
        used = false;
    }

    /** Decodes until {@code into} has enough or the sound ends. */
    void run(@NonNull Into into) throws IOException {
        used = true;
        MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
        boolean fed = false;
        long moved = SystemClock.elapsedRealtime();
        while (true) {
            if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException("not wanted any more");
            int in = fed ? -1 : codec.dequeueInputBuffer(WAIT_US);
            if (in >= 0) {
                ByteBuffer b = codec.getInputBuffer(in);
                int size = b == null ? -1 : from.readSampleData(b, 0);
                fed = size < 0;
                if (fed) codec.queueInputBuffer(in, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                else {
                    codec.queueInputBuffer(in, 0, size, from.getSampleTime(), 0);
                    from.advance();
                }
            }
            int out = codec.dequeueOutputBuffer(info, WAIT_US);
            if (out == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) sound.changed(codec.getOutputFormat());
            if (in >= 0 || out != MediaCodec.INFO_TRY_AGAIN_LATER) moved = SystemClock.elapsedRealtime();
            else if (SystemClock.elapsedRealtime() - moved > STUCK_MS) throw new IOException("the sound decoder does not answer");
            if (out < 0) continue;
            ByteBuffer b = info.size > 0 ? codec.getOutputBuffer(out) : null;
            boolean more = b == null || into.heard(sound, sound.read(b, info), info.presentationTimeUs);
            codec.releaseOutputBuffer(out, false);
            if (!more || (info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) return;
        }
    }

    @Override public void close() {
        codec.release();
        from.release();
    }
}
