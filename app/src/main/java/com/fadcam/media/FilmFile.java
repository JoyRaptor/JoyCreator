package com.fadcam.media;

import android.media.MediaCodec;
import android.media.MediaFormat;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.FileDescriptor;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.function.BooleanSupplier;

/**
 * The file a take is filmed into. It is written in whole pieces of two seconds, each playable as soon as it is in, so a
 * take that ends badly keeps all but its last moments.
 *
 * <p>Order: made, told what it is ({@link #leads}, {@link #setOrientationHint} ...), {@link #addTrack} for each track,
 * {@link #start}, samples, {@link #stop}, {@link #release}. Any thread may write.</p>
 */
public interface FilmFile {

    /** Opens the file a take goes on in. */
    interface Opening { @NonNull FileOutputStream open() throws IOException; }

    /** @param line the thread the file is written and closed on, so storage never holds up the filming */
    @NonNull static FilmFile at(@NonNull String path, @NonNull FileLine line) throws IOException {
        return OldRecorder.files() ? new FragmentedMp4MuxerWrapper(path).on(line) : new PiecedFilm(new FileOutputStream(path), line);
    }

    @NonNull static FilmFile at(@NonNull FileDescriptor fd, @NonNull FileLine line) throws IOException {
        return OldRecorder.files() ? new FragmentedMp4MuxerWrapper(fd).on(line) : new PiecedFilm(new FileOutputStream(fd), line);
    }

    /** The next file of a take: filming goes on at once, the file is opened in its turn on {@code line}. */
    @NonNull static FilmFile next(@NonNull FileLine line, @NonNull Opening opening) {
        return OldRecorder.files() ? new FragmentedMp4MuxerWrapper(line, opening) : new PiecedFilm(line, opening);
    }

    /** This file goes on where another one of the same take ended: nothing is left out at the join. */
    void goesOn();

    /** The first film of a take that makes two: the other one begins at the same moment. */
    void leads(@Nullable TakeZero.Shared s);

    /** The second film of a take that makes two. */
    void follows(@Nullable TakeZero.Shared s);

    /** This is the camera: browsers signed in to Remote may watch it. */
    void showOnRemote();

    /** How a player turns the film: 0, 90, 180 or 270. */
    void setOrientationHint(int degrees);

    void setLocation(float latitude, float longitude);

    /**
     * Told once, when the file can no longer be written (the storage is full or gone, or it never opened). What is in it
     * stays a whole film. It runs on the thread that was writing and must only hand the news on.
     */
    void setWriteFailureListener(@Nullable Runnable listener);

    /** Asked when silence is to stand in for sound that is missing: some that was heard is still on its way. Before {@link #start}. */
    default void soundWaits(@Nullable BooleanSupplier waits) { }

    int addTrack(@NonNull MediaFormat format);

    void start();

    /** @param data from its position to its limit, or as {@code info} says when the two do not agree */
    void writeSampleData(int track, @NonNull ByteBuffer data, @NonNull MediaCodec.BufferInfo info);

    /** The last piece goes in. */
    void stop();

    /** The file is closed, and this waits for it. */
    void release();

    /** The same in the middle of a take: the file is finished on its line while filming goes on. */
    void releaseLater();
}
