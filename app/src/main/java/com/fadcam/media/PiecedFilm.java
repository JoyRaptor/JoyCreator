package com.fadcam.media;

import android.media.MediaCodec;
import android.media.MediaFormat;
import android.os.SystemClock;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.OptIn;
import androidx.media3.common.C;
import androidx.media3.common.Metadata;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.container.Mp4LocationData;
import androidx.media3.container.Mp4OrientationData;
import androidx.media3.container.Mp4TimestampData;
import androidx.media3.muxer.BufferInfo;
import androidx.media3.muxer.FragmentedMp4Muxer;
import androidx.media3.muxer.ProcessedSegment;

import com.fadcam.FLog;
import com.fadcam.streaming.RemoteFeed;
import com.fadcam.streaming.RemoteStreamManager;

import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.function.BooleanSupplier;

/** Joy Creator's own {@link FilmFile}: Media3 makes the pieces, {@link FragmentFileWriter} puts each in the file whole or not at all. */
@OptIn(markerClass = UnstableApi.class)
final class PiecedFilm implements FilmFile {

    private static final String TAG = "PiecedFilm";
    private static final long PIECE_MS = 2000, CLOSING_MS = 30_000;

    private enum State { GETTING_READY, FILMING, STOPPED, GONE }

    private final Object lock = new Object();
    private final FragmentedMp4Muxer pieces;
    private final FileLine line;

    // The file: only its line touches these two after the constructor.
    @Nullable private FileOutputStream out;
    @Nullable private volatile FragmentFileWriter writer;

    @Nullable private Runnable listener;
    private boolean lost, told;

    // What the film is, told before it starts.
    private int turn, pictureTrack = -1, soundTrack = -1;
    private boolean goesOn, follows, remote;
    @Nullable private TakeZero.Shared shared;
    @Nullable private ByteBuffer soundSays;
    @Nullable private BooleanSupplier waits;

    private State state = State.GETTING_READY;
    @Nullable private TakeZero zero;
    /** Remote's page has the beginning of the film; without it no piece can be shown. */
    private boolean remoteHasHead;

    PiecedFilm(@NonNull FileOutputStream file, @NonNull FileLine line) {
        this(line);
        opened(file);
    }

    PiecedFilm(@NonNull FileLine line, @NonNull Opening opening) {
        this(line);
        line.then(() -> {
            if (FileLine.slowOpenForTest > 0) SystemClock.sleep(FileLine.slowOpenForTest);
            try {
                opened(opening.open());
            } catch (IOException | RuntimeException e) {
                FLog.e(TAG, "The next file of the take did not open", e);
                lose();
            }
        });
    }

    private PiecedFilm(@NonNull FileLine line) {
        this.line = line;
        pieces = new FragmentedMp4Muxer.Builder(this::onPiece).setFragmentDurationMs(PIECE_MS).build();
    }

    private void opened(@NonNull FileOutputStream file) {
        out = file;
        writer = new FragmentFileWriter(FragmentFileWriter.forStream(file), () -> {
            FLog.e(TAG, "The film can no longer be written; the file ends with its last whole piece");
            lose();
        });
    }

    // ---- before it starts

    @Override public void goesOn() { goesOn = true; }

    @Override public void leads(@Nullable TakeZero.Shared s) { shared = s; }

    @Override public void follows(@Nullable TakeZero.Shared s) {
        shared = s;
        follows = s != null;
    }

    @Override public void showOnRemote() { remote = true; }

    @Override public void soundWaits(@Nullable BooleanSupplier w) { waits = w; }

    @Override public void setOrientationHint(int degrees) {
        synchronized (lock) {
            if (state == State.GETTING_READY) turn = degrees;
            else FLog.w(TAG, "Too late to turn the film");
        }
    }

    @Override public void setLocation(float latitude, float longitude) {
        synchronized (lock) {
            if (state != State.GETTING_READY) return;
            try {
                about(new Mp4LocationData(latitude, longitude));
            } catch (IllegalArgumentException e) {   // no such place on earth
                FLog.w(TAG, "The film goes without its place", e);
            }
        }
    }

    @Override public void setWriteFailureListener(@Nullable Runnable listener) {
        synchronized (this) {
            this.listener = listener;
        }
        tell();
    }

    private void lose() {
        synchronized (this) {
            lost = true;
        }
        tell();
    }

    /** Once, whichever comes first: the listener or the news. */
    private void tell() {
        Runnable l;
        synchronized (this) {
            if (!lost || told || listener == null) return;
            told = true;
            l = listener;
        }
        l.run();
    }

    @Override public int addTrack(@NonNull MediaFormat format) {
        synchronized (lock) {
            expect(State.GETTING_READY, "a track is added");
            boolean picture = FilmFormats.isPicture(format);
            int track;
            try {
                track = pieces.addTrack(FilmFormats.of(format, turn));
            } catch (Exception e) {
                throw new IllegalStateException("This track cannot go in the film: " + format, e);
            }
            if (picture) pictureTrack = track; else soundTrack = track;
            if (!picture) soundSays = format.getByteBuffer("csd-0");
            return track;
        }
    }

    @Override public void start() {
        synchronized (lock) {
            if (state == State.FILMING) return;
            expect(State.GETTING_READY, "the film starts");
            if (turn != 0) about(new Mp4OrientationData(turn));
            long now = Mp4TimestampData.unixTimeToMp4TimeSeconds(System.currentTimeMillis());
            about(new Mp4TimestampData(now, now));

            zero = new TakeZero(pictureTrack >= 0 && soundTrack >= 0, (track, data, atUs, flags) ->
                    pieces.writeSampleData(track, data, new BufferInfo(atUs, data.remaining(), flags)));
            if (soundTrack >= 0) zero.quiet(soundTrack, soundSays, C.BUFFER_FLAG_KEY_FRAME);
            zero.waits(waits);
            if (goesOn) zero.goesOn();
            if (follows) zero.follows(shared); else zero.leads(shared);
            state = State.FILMING;
        }
    }

    /** What a film says about itself is never worth the film. */
    private void about(@NonNull Metadata.Entry entry) {
        try {
            pieces.addMetadataEntry(entry);
        } catch (RuntimeException e) {
            // the kind of thing, never the thing: what a film says about itself can be the place it was filmed at
            FLog.w(TAG, "Not said in the film: " + entry.getClass().getSimpleName(), e);
        }
    }

    private void expect(@NonNull State wanted, @NonNull String what) {
        if (state != wanted) throw new IllegalStateException(what + " while " + state);
    }

    // ---- filming

    @Override public void writeSampleData(int track, @NonNull ByteBuffer data, @NonNull MediaCodec.BufferInfo info) {
        synchronized (lock) {
            expect(State.FILMING, "a sample is written");
            ByteBuffer sample = data.duplicate();
            if (sample.remaining() != info.size) {
                sample.limit(info.offset + info.size);   // throws when there is no such place in it
                sample.position(info.offset);
            }
            boolean key = (info.flags & MediaCodec.BUFFER_FLAG_KEY_FRAME) != 0;
            int flags = (key ? C.BUFFER_FLAG_KEY_FRAME : 0)
                    | ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0 ? C.BUFFER_FLAG_END_OF_STREAM : 0);
            try {
                zero.add(track == pictureTrack, track, sample, info.presentationTimeUs, flags, key, SystemClock.elapsedRealtime());
            } catch (Exception e) {
                throw new IllegalStateException("A sample could not be written", e);
            }
        }
    }

    /** A piece is ready, or the head every film begins with. Always on a thread that holds {@link #lock}. */
    private void onPiece(@NonNull ProcessedSegment piece) {
        try {
            ByteBuffer from = piece.payload.duplicate();
            if (from.limit() == from.capacity() && from.position() != 0) from.flip();   // handed over as it was filled
            byte[] bytes = new byte[from.remaining()];
            from.get(bytes);

            RemoteStreamManager page = RemoteStreamManager.getInstance();
            if (RemoteFeed.writesFile(remote, page.isStreamingEnabled(),
                    page.getStreamingMode() == RemoteStreamManager.StreamingMode.STREAM_ONLY)) {
                line.bytes(bytes.length, () -> write(bytes));   // first: the page must not cost the file anything
            }
            if (!remote) return;
            if (piece.isInitSegment) {
                page.onInitializationSegment(bytes);
                remoteHasHead = true;
            } else if (remoteHasHead) {
                page.onFragmentComplete(piece.segmentNr, bytes, piece.durationMs);
            }
        } catch (RuntimeException e) {
            FLog.e(TAG, "A piece of the film went wrong", e);
        }
    }

    private void write(@NonNull byte[] piece) {
        FragmentFileWriter to = writer;
        if (to != null) to.write(piece);   // null: it did not open, and whoever films was told
    }

    // ---- the end

    @Override public void stop() {
        synchronized (lock) {
            if (state != State.FILMING) return;
            state = State.STOPPED;
            try {
                zero.finish();   // what still waited for the first picture
            } catch (Exception e) {
                FLog.e(TAG, "What waited for the first picture could not be written", e);
            }
            try {
                pieces.close();
            } catch (Exception e) {   // the pieces before it are whole
                FLog.e(TAG, "The last piece of the film could not be made", e);
            }
        }
    }

    @Override public void release() {
        releaseLater();
        if (!line.settle(CLOSING_MS)) FLog.e(TAG, "The storage did not finish the file in time");
    }

    @Override public void releaseLater() {
        synchronized (lock) {
            stop();   // a film let go of without a stop still gets its last piece
            if (state == State.GONE) return;
            state = State.GONE;
            line.then(this::close);
        }
    }

    private void close() {
        FileOutputStream file = out;
        out = null;
        if (file == null) return;
        try {
            file.close();
        } catch (IOException e) {
            FLog.e(TAG, "The file did not close", e);
        }
    }
}
