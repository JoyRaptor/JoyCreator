package com.fadcam.streaming;

import android.media.MediaCodec;

import java.nio.ByteBuffer;

/** JVM-harness stub: nobody watches. */
public final class RemoteStreamManager {
    private static final RemoteStreamManager ONE = new RemoteStreamManager();

    public static RemoteStreamManager getInstance() { return ONE; }

    public void onSample(int track, ByteBuffer data, MediaCodec.BufferInfo info) { }
}
