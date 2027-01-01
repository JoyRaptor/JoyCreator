package com.fadcam.media;

import static org.junit.Assert.assertEquals;

import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.util.Log;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;

/**
 * CAP-oldsound: the old recorder's film writer gets sound long after the pictures of the same time. Every piece has to be in the file,
 * in its order and at its own time, whether it comes in its turn, all at once, or a few with each picture. Made-up pictures and sound.
 */
@RunWith(AndroidJUnit4.class)
public class LateSoundTest {
    private static final String TAG = "LateSound";
    private static final long PIECE_US = 21_333, SOUNDS = 560;        // twelve seconds

    @Test public void inItsTurn() throws Exception { film("in its turn", 100_000, 0, Integer.MAX_VALUE, 0); }

    /** The picture stood for five seconds: then all the sound of that time is written before the next one. */
    @Test public void fiveSecondsAtOnce() throws Exception { film("five seconds at once", 1_100_000, 5_000_000, Integer.MAX_VALUE, 0); }

    /** The same, and only so many pieces go in with each picture: the sound runs behind the pictures over several parts of the file. */
    @Test public void catchingUp() throws Exception { film("catching up", 300_000, 5_000_000, 25, 0); }

    /** No picture for the last three seconds: the sound of them comes all at once as the film is closed. */
    @Test public void theLastPictureStood() throws Exception { film("the last picture stood", 100_000, 0, Integer.MAX_VALUE, 3_000_000); }

    /** @param step between two pictures; @param stands no sound is written before this time; @param most pieces with one picture; @param alone so long at the end there is only sound */
    private void film(String what, long step, long stands, int most, long alone) throws Exception {
        File f = new File(InstrumentationRegistry.getInstrumentation().getTargetContext().getCacheDir(), "late_sound.mp4");
        FragmentedMp4MuxerWrapper w = new FragmentedMp4MuxerWrapper(f.getPath());
        MediaFormat v = MediaFormat.createVideoFormat("video/avc", 128, 96);
        v.setByteBuffer("csd-0", ByteBuffer.wrap(new byte[]{0, 0, 0, 1, 0x67, 0x42, 0, 0x0a, (byte) 0xf8, 0x41, (byte) 0xa2}));
        v.setByteBuffer("csd-1", ByteBuffer.wrap(new byte[]{0, 0, 0, 1, 0x68, (byte) 0xce, 0x38, (byte) 0x80}));
        MediaFormat a = MediaFormat.createAudioFormat("audio/mp4a-latm", 48_000, 2);
        a.setByteBuffer("csd-0", ByteBuffer.wrap(new byte[]{0x11, (byte) 0x90}));
        int sound = w.addTrack(a), picture = w.addTrack(v);
        w.start();
        List<Long> pictures = new ArrayList<>(), sounds = new ArrayList<>();
        long next = 0;
        for (long at = 0; at < SOUNDS * PIECE_US - alone; at += step) {
            if (at >= stands) for (int n = 0; n < most && next * PIECE_US <= at && next < SOUNDS; n++) give(w, sound, next++ * PIECE_US, 200, false, sounds);
            give(w, picture, at, 900, true, pictures);
        }
        while (next < SOUNDS) give(w, sound, next++ * PIECE_US, 200, false, sounds);
        w.stop();
        w.release();
        List<Long> p = read(f, "video/"), s = read(f, "audio/");
        long far = 0;
        for (int i = 0; i < Math.min(s.size(), sounds.size()); i++) far = Math.max(far, Math.abs(s.get(i) - sounds.get(i)));
        Log.i(TAG, what + ": pictures " + p.size() + " of " + pictures.size() + ", sounds " + s.size() + " of " + sounds.size() + ", the farthest sound stands "
                + far / 1000.0 + " ms from its time; the last at " + (s.isEmpty() ? -1 : s.get(s.size() - 1) / 1e6) + " s");
        f.delete();
        assertEquals(what + ": pictures", pictures.size(), p.size());
        assertEquals(what + ": sounds", sounds.size(), s.size());
        for (int i = 1; i < s.size(); i++) if (s.get(i) <= s.get(i - 1)) throw new AssertionError(what + ": sound goes back at " + s.get(i - 1) + " to " + s.get(i));
        assertEquals(what + ": a sound is not at its time", 0, far / 1000.0, 2);
    }

    private static void give(FilmFile w, int track, long at, int size, boolean key, List<Long> said) {
        ByteBuffer b = ByteBuffer.allocateDirect(size);
        if (key) b.put(new byte[]{0, 0, 0, 1, 0x65});
        while (b.hasRemaining()) b.put((byte) (7 + b.position() % 90));
        b.flip();
        MediaCodec.BufferInfo i = new MediaCodec.BufferInfo();
        i.set(0, size, at, key ? MediaCodec.BUFFER_FLAG_KEY_FRAME : 0);
        w.writeSampleData(track, b, i);
        said.add(at);
    }

    private static List<Long> read(File f, String kind) throws Exception {
        List<Long> out = new ArrayList<>();
        MediaExtractor x = new MediaExtractor();
        try {
            x.setDataSource(f.getPath());
            for (int i = 0; i < x.getTrackCount(); i++) {
                if (!x.getTrackFormat(i).getString(MediaFormat.KEY_MIME).startsWith(kind)) continue;
                x.selectTrack(i);
                while (x.getSampleTime() >= 0) {
                    out.add(x.getSampleTime());
                    if (!x.advance()) break;
                }
            }
        } finally {
            x.release();
        }
        return out;
    }
}