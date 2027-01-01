package com.fadcam.looks;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaFormat;
import android.media.MediaMuxer;
import android.net.Uri;
import android.util.Log;

import com.fadcam.ui.faditor.util.SilenceDetector;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/** STATE walk (STU-botlanes), microphones that do not lie as the film does: see {@link StateWalkTwoMics}. */
@RunWith(AndroidJUnit4.class)
public final class StateWalkTwoMicsCasesTest extends StateWalkTwoMics {
    /** One begins after the first cut and runs past the film's end; one is muted. */
    @Test public void laterAndLongerAndMuted() throws Exception {
        walk("walk-mics-late", 1f, 0, new Mic("late", 600, 9000, 1f, false, 650, 1650, 3200, 6500, 8000), new Mic("muted", 0, 6500, 1f, true, 200, 1150, 3700));
    }

    @Test public void withAFastFilm() throws Exception {
        walk("walk-mics-fast", 1.5f, 0, new Mic("fast", 0, 5500, 1.5f, false, 650, 1650, 3200, 3700, 4700));
    }

    /** What a person waits for before the cut, for each microphone as long as this. The film's own talk isn't listened to. */
    @Test public void tenMinutesAreHeard() throws Exception {
        File f = new File(Look.app().getFilesDir(), "TEST_walk_mics_ten_minutes.m4a");
        tenMinutes(f);
        int[] kept = {-1};
        CountDownLatch done = new CountDownLatch(1);
        SilenceDetector d = new SilenceDetector(Look.app());
        long from = System.currentTimeMillis();
        try {
            d.detect(Uri.fromFile(f), 0, 600_000, 0.5f, new SilenceDetector.Callback() {
                @Override public void onResult(List<long[]> keep, int gaps, long saved) { kept[0] = keep.size(); done.countDown(); }
                @Override public void onError(Exception e) { done.countDown(); }
            });
            boolean ended = done.await(5, TimeUnit.MINUTES);
            long took = System.currentTimeMillis() - from;
            Log.i("OwedLook", "INFO  walk-mics-time: ten minutes were heard in " + took + " ms, " + kept[0] + " stretches of talk");
            if (!ended || kept[0] < 100) throw new AssertionError("ten minutes: " + kept[0] + " stretches after " + took + " ms");
        } finally {
            d.shutdown();
            f.delete();
        }
    }

    /** One second of a tone, one of silence, for ten minutes, as a phone's recorder writes it: twenty seconds encoded, laid in thirty times. */
    private static void tenMinutes(File out) throws Exception {
        int rate = 48000;
        MediaFormat f = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, rate, 1);
        f.setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC);
        f.setInteger(MediaFormat.KEY_BIT_RATE, 128_000);
        MediaCodec c = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC);
        MediaMuxer m = new MediaMuxer(out.getPath(), MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
        try {
            c.configure(f, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
            c.start();
            long n = 0, all = rate * 20L, last = 0;
            List<byte[]> pieces = new ArrayList<>();
            int track = -1;
            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            for (boolean fed = false; ; ) {
                int in = fed ? -1 : c.dequeueInputBuffer(5000);
                if (in >= 0) {
                    ByteBuffer b = c.getInputBuffer(in);
                    long start = n;
                    for (; b.remaining() >= 2 && n < all; n++) {
                        int v = n / rate % 2 == 0 ? (int) (9000 * Math.sin(2 * Math.PI * 300 * (n % rate) / rate)) : 0;
                        b.put((byte) v).put((byte) (v >> 8));
                    }
                    fed = n >= all;
                    c.queueInputBuffer(in, 0, b.position(), start * 1_000_000 / rate, fed ? MediaCodec.BUFFER_FLAG_END_OF_STREAM : 0);
                }
                int o = c.dequeueOutputBuffer(info, 5000);
                if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    track = m.addTrack(c.getOutputFormat());
                    m.start();
                } else if (o >= 0) {
                    if ((info.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0 && info.size > 0) {
                        byte[] piece = new byte[info.size];
                        ByteBuffer b = c.getOutputBuffer(o);
                        b.position(info.offset);
                        b.get(piece);
                        pieces.add(piece);
                    }
                    c.releaseOutputBuffer(o, false);
                    if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break;
                }
            }
            for (int round = 0; round < 30; round++) for (byte[] piece : pieces) {
                info.set(0, piece.length, last++ * 1024 * 1_000_000 / rate, MediaCodec.BUFFER_FLAG_KEY_FRAME);
                m.writeSampleData(track, ByteBuffer.wrap(piece), info);
            }
            m.stop();
        } finally {
            c.release();
            m.release();
        }
    }
}
