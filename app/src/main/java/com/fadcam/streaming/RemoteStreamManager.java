package com.fadcam.streaming;

import android.content.Context;
import android.os.SystemClock;

import androidx.annotation.NonNull;

import com.fadcam.FLog;

import java.io.File;
import java.util.concurrent.atomic.AtomicBoolean;

import cc.joycreator.remote.LiveCutter;
import cc.joycreator.remote.LivePieces;
import cc.joycreator.remote.Watchers;

/**
 * Where the recorders and Remote meet: the recorders say what they are doing and hand over each piece they write, and
 * Remote's server shows it. The recorders call this whether Remote is on or not.
 */
public final class RemoteStreamManager {

    private static final String TAG = "RemoteStreamManager";

    private static final long ASK_AGAIN_MS = 2000L;

    /** What becomes of a take that is being watched. */
    public enum StreamingMode {
        STREAM_ONLY,
        STREAM_AND_SAVE
    }

    private static final RemoteStreamManager INSTANCE = new RemoteStreamManager();

    /** The live picture, and who is looking at it. */
    public final LivePieces pieces = new LivePieces();
    public final Watchers watchers = new Watchers();

    private volatile Context context;
    private volatile boolean streamingEnabled, recording, paused;
    private volatile StreamingMode mode = StreamingMode.STREAM_AND_SAVE;
    private volatile long since, askedAt;
    private final AtomicBoolean wholeAsk = new AtomicBoolean();
    private volatile LiveCutter cutter;       // this take's film, cut short for browsers
    private volatile boolean cutting;         // it has begun: the file's own long pieces are not needed

    private RemoteStreamManager() {}

    public static RemoteStreamManager getInstance() {
        return INSTANCE;
    }

    // ---- Remote: on and off ----

    public void setContext(Context c) {
        context = c == null ? null : c.getApplicationContext();
    }

    public void setStreamingEnabled(boolean on) {
        if (on == streamingEnabled) return;
        streamingEnabled = on;
        since = on ? SystemClock.elapsedRealtime() : 0;
        watchers.reset();
        FLog.i(TAG, "Remote is " + (on ? "on" : "off"));
        cutter = null;
        cutting = false;
        if (on) return;
        pieces.clear();
        if (context != null) {      // the page's picture quality was for watching: recordings go back to their own settings
            context.getSharedPreferences("FadCamPrefs", Context.MODE_PRIVATE).edit()
                    .remove("stream_bitrate").remove("stream_fps_cap").remove("quality_preset").apply();
        }
    }

    public boolean isStreamingEnabled() {
        return streamingEnabled;
    }

    /** How long Remote has been on. */
    public long uptimeMs() {
        return streamingEnabled ? SystemClock.elapsedRealtime() - since : 0;
    }

    public void setStreamingMode(StreamingMode m) {
        mode = m;
    }

    public StreamingMode getStreamingMode() {
        return mode;
    }

    /** Somebody asked for the list: if they would have nothing to begin with, ask the recorder for a whole picture. */
    public synchronized void watched() {
        long now = SystemClock.elapsedRealtime();
        if (now - askedAt < ASK_AGAIN_MS || !pieces.lacksWholePicture()) return;
        askedAt = now;
        wholeAsk.set(true);
    }

    // ---- the recorders ----

    /** The recorder's encoder looks here for every picture: true once each time a browser needs a whole one. */
    public boolean takeWholePictureAsk() {
        return streamingEnabled && wholeAsk.getAndSet(false);
    }

    public void startRecording(@NonNull File file) {
        startRecordingSaf();
    }

    /** A take that goes straight into a folder the owner picked has no File to name. */
    public void startRecordingSaf() {
        if (streamingEnabled) recording = true;
    }

    public void pauseRecording() {
        paused = true;
    }

    public void resumeRecording() {
        paused = false;
    }

    /** The last pieces stay, so whoever watches sees the end; the next take's header clears them. */
    public void stopRecording() {
        recording = false;
        paused = false;
    }

    public boolean isRecording() {
        return recording;
    }

    public boolean isPaused() {
        return paused;
    }

    public void onInitializationSegment(byte[] header) {
        if (!streamingEnabled) return;
        pieces.newTake(header);
        cutting = false;
        try {
            cutter = new LiveCutter(header, pieces::add);
        } catch (RuntimeException e) {
            cutter = null;
            FLog.w(TAG, "The film cannot be cut short for browsers: " + e);
        }
    }

    /** The camera's recorder, for every sample it has just given to the file. Never harms the take. */
    public void onSample(int track, java.nio.ByteBuffer data, android.media.MediaCodec.BufferInfo info) {
        LiveCutter c = cutter;
        if (c == null || !streamingEnabled) return;
        try {
            java.nio.ByteBuffer d = data.duplicate();
            d.limit(info.offset + info.size).position(info.offset);
            cutting = true;
            c.add(track, d, info.presentationTimeUs, (info.flags & android.media.MediaCodec.BUFFER_FLAG_KEY_FRAME) != 0);
        } catch (RuntimeException e) {
            cutter = null;
            cutting = false;      // browsers go on with the file's long pieces
            FLog.w(TAG, "Cutting the film for browsers stopped: " + e);
        }
    }

    public void onFragmentComplete(int number, byte[] data, long durationMs) {
        if (streamingEnabled && !cutting) pieces.add(number, data, durationMs);
    }

    /** The recorder changed something the page shows. The status is read fresh each time, so there is nothing to drop. */
    public void invalidateStatusCache() {
    }
}
