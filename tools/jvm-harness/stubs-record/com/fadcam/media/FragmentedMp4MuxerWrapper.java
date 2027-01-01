package com.fadcam.media;

import android.media.MediaCodec;
import android.media.MediaFormat;

import java.io.FileDescriptor;
import java.nio.ByteBuffer;

/** JVM-harness stub: never made here ({@link OldRecorder#files} is false). */
final class FragmentedMp4MuxerWrapper implements FilmFile {
    FragmentedMp4MuxerWrapper(String path) { throw new UnsupportedOperationException(); }

    FragmentedMp4MuxerWrapper(FileDescriptor fd) { throw new UnsupportedOperationException(); }

    FragmentedMp4MuxerWrapper(FileLine line, Opening opening) { throw new UnsupportedOperationException(); }

    FilmFile on(FileLine line) { return this; }

    @Override public void goesOn() { }

    @Override public void leads(TakeZero.Shared s) { }

    @Override public void follows(TakeZero.Shared s) { }

    @Override public void showOnRemote() { }

    @Override public void setOrientationHint(int degrees) { }

    @Override public void setLocation(float latitude, float longitude) { }

    @Override public void setWriteFailureListener(Runnable listener) { }

    @Override public int addTrack(MediaFormat format) { return 0; }

    @Override public void start() { }

    @Override public void writeSampleData(int track, ByteBuffer data, MediaCodec.BufferInfo info) { }

    @Override public void stop() { }

    @Override public boolean hasSound() { return false; }

    @Override public void release() { }

    @Override public void releaseLater() { }
}
