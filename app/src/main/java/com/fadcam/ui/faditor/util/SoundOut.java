package com.fadcam.ui.faditor.util;

import android.content.Context;
import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaMuxer;
import android.net.Uri;

import androidx.annotation.NonNull;

import com.fadcam.FLog;

import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;

/**
 * Takes the sound out of a video into a file of its own, untouched (no new encode). The file is whole or it is not there:
 * a source that cannot be read through, a sound this kind of file cannot hold and a phone that fills up all leave nothing
 * behind, so a clip is never muted for a shortened copy. Any thread but the main one.
 */
public final class SoundOut {

    /** The source has no sound at all. */
    public static final class NoSound extends IOException {
        NoSound() { super("No audio track found in source"); }
    }

    public final File file;
    /** Which of the source's tracks it was. */
    public final int track;
    /** As the source tells it; 0 = it does not. */
    public final long durationMs;

    private SoundOut(File file, int track, long durationMs) {
        this.file = file;
        this.track = track;
        this.durationMs = durationMs;
    }

    @NonNull
    public static SoundOut take(@NonNull Context c, @NonNull Uri source) throws IOException {
        MediaExtractor in = new MediaExtractor();
        File out = null;
        boolean whole = false;
        try {
            in.setDataSource(c, source, null);
            int track = audioTrack(in);
            if (track < 0) throw new NoSound();
            MediaFormat f = in.getTrackFormat(track);
            in.selectTrack(track);
            // It becomes a clip's own source, so it must outlive a cleared cache: files, not cache.
            File dir = new File(c.getFilesDir(), "faditor_audio");
            if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException("no room for the sound");
            out = File.createTempFile("audio_" + System.currentTimeMillis() + "_", ".m4a", dir);
            long last = copy(in, f, out);
            // a full phone is not always told to the one who writes: what was written must be there to read
            long there = durationUs(out);
            if (there < last - 500_000) throw new IOException("the sound came out short: " + there + " of " + last + " us");
            FLog.d("SoundOut", "sound taken out: " + out + " (" + out.length() + " bytes)");
            whole = true;
            return new SoundOut(out, track, f.containsKey(MediaFormat.KEY_DURATION) ? f.getLong(MediaFormat.KEY_DURATION) / 1000 : 0);
        } catch (RuntimeException e) {      // how the extractor and the muxer say most things
            throw new IOException(e);
        } finally {
            in.release();
            if (!whole && out != null && !out.delete()) FLog.w("SoundOut", "half a sound is still there: " + out);
        }
    }

    /** @return the time of the last piece written, in microseconds */
    private static long copy(MediaExtractor in, MediaFormat f, File out) throws IOException {
        MediaMuxer mux = new MediaMuxer(out.getPath(), MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
        long last = 0;
        try {
            int to = mux.addTrack(f);
            mux.start();
            ByteBuffer b = ByteBuffer.allocate(1 << 20);
            MediaCodec.BufferInfo i = new MediaCodec.BufferInfo();
            long first = -1;
            for (int n; (n = in.readSampleData(b, 0)) >= 0; in.advance()) {
                i.set(0, n, in.getSampleTime(), in.getSampleFlags());
                if (first < 0) first = i.presentationTimeUs;
                last = i.presentationTimeUs - first;
                mux.writeSampleData(to, b, i);
            }
            if (first < 0) throw new IOException("the sound is empty");
            mux.stop();
        } finally {
            mux.release();
        }
        return last;
    }

    private static int audioTrack(MediaExtractor x) {
        for (int i = 0; i < x.getTrackCount(); i++) {
            String mime = x.getTrackFormat(i).getString(MediaFormat.KEY_MIME);
            if (mime != null && mime.startsWith("audio/")) return i;
        }
        return -1;
    }

    private static long durationUs(File f) throws IOException {
        MediaExtractor x = new MediaExtractor();
        try {
            x.setDataSource(f.getPath());
            int t = audioTrack(x);
            MediaFormat a = t < 0 ? null : x.getTrackFormat(t);
            return a != null && a.containsKey(MediaFormat.KEY_DURATION) ? a.getLong(MediaFormat.KEY_DURATION) : 0;
        } finally {
            x.release();
        }
    }
}
