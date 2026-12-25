package androidx.media3.transformer;

import static org.junit.Assert.assertEquals;

import androidx.annotation.NonNull;
import androidx.media3.common.C;
import androidx.media3.common.Format;
import androidx.media3.common.Metadata;
import androidx.media3.common.MimeTypes;
import androidx.media3.muxer.BufferInfo;
import androidx.media3.muxer.Muxer;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.google.common.collect.ImmutableList;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.nio.ByteBuffer;

/**
 * An export that writes a picture track and a sound track never waits on itself (tools/cloud/media3-fadcam.patch). A
 * clip at 4x, then another: the sound of the first was all written and the next clip's waits for the pictures, while
 * the pictures were held back as too far ahead of a place both tracks had long passed. In media3's own package, as the
 * writer is not public.
 */
@RunWith(AndroidJUnit4.class)
public class MuxerKeepsGoingTest {
    private static final int PICTURES = C.TRACK_TYPE_VIDEO, SOUND = C.TRACK_TYPE_AUDIO;
    private static final long AT_4X = 8_333;

    @Test public void picturesGoOnWhileTheSoundWaitsForTheNextClip() throws Exception {
        MuxerWrapper w = writer();
        long picture = 0, sound = 0;
        write(w, PICTURES, 0);
        for (; sound <= 490_000; sound += 21_333) write(w, SOUND, sound);
        for (picture = AT_4X; picture <= 425_000; picture += AT_4X) write(w, PICTURES, picture);
        for (; sound <= 920_000; sound += 21_333) write(w, SOUND, sound);
        // The clip's sound is out; its pictures go on to the cut at 1 s.
        for (; picture < 1_000_000; picture += AT_4X) write(w, PICTURES, picture);
    }

    /** Neither track runs more than half a second ahead of the other, as before. */
    @Test public void neitherTrackRunsAhead() throws Exception {
        MuxerWrapper w = writer();
        write(w, PICTURES, 0);
        write(w, SOUND, 0);
        long picture = AT_4X;
        while (w.writeSample(PICTURES, ByteBuffer.allocateDirect(4), true, picture)) picture += AT_4X;
        assertEquals("pictures alone go on for half a second", 500_000, picture, AT_4X);
    }

    private static void write(MuxerWrapper w, int track, long at) throws Exception {
        if (!w.writeSample(track, ByteBuffer.allocateDirect(4), true, at))
            throw new AssertionError((track == SOUND ? "the sound" : "the picture") + " at " + at + " us is held back, and nothing else is there to write");
    }

    private static MuxerWrapper writer() throws Exception {
        MuxerWrapper w = new MuxerWrapper("nowhere", new Muxer.Factory() {
            @NonNull @Override public Muxer create(@NonNull String path) { return new Nowhere(); }
            @NonNull @Override public ImmutableList<String> getSupportedSampleMimeTypes(int trackType) {
                return ImmutableList.of(trackType == SOUND ? MimeTypes.AUDIO_AAC : MimeTypes.VIDEO_H264);
            }
        }, new MuxerWrapper.Listener() {
            @Override public void onTrackEnded(int trackType, @NonNull Format format, int averageBitrate, int sampleCount) { }
            @Override public void onSampleWrittenOrDropped() { }
            @Override public void onEnded(long durationMs, long fileSizeBytes) { }
            @Override public void onError(@NonNull ExportException e) { throw new AssertionError(e); }
        }, MuxerWrapper.MUXER_MODE_DEFAULT, false, null, false);
        w.setTrackCount(2);
        w.addTrackFormat(new Format.Builder().setSampleMimeType(MimeTypes.VIDEO_H264).setWidth(640).setHeight(360).build());
        w.addTrackFormat(new Format.Builder().setSampleMimeType(MimeTypes.AUDIO_AAC).setSampleRate(48_000).setChannelCount(2).build());
        return w;
    }

    private static final class Nowhere implements Muxer {
        private int tracks;
        @Override public int addTrack(@NonNull Format format) { return tracks++; }
        @Override public void writeSampleData(int track, @NonNull ByteBuffer data, @NonNull BufferInfo info) { }
        @Override public void addMetadataEntry(@NonNull Metadata.Entry entry) { }
        @Override public void close() { }
    }
}
