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
@androidx.annotation.OptIn(markerClass = androidx.media3.common.util.UnstableApi.class)
public class LateSoundTest {
    private static final String TAG = "LateSound";
    private static final long PIECE_US = 21_333, SOUNDS = 560;        // twelve seconds

    @Test public void inItsTurn() throws Exception { film("in its turn", 100_000, 0, Integer.MAX_VALUE, 0); }

    /** The picture stood for five seconds: then all the sound of that time is written before the next one. */
    @Test public void fiveSecondsAtOnce() throws Exception { film("five seconds at once", 1_100_000, 5_000_000, Integer.MAX_VALUE, 0); }

    /** The same, and only so many pieces go in with each picture: the sound runs behind the pictures over several parts of the file. */
    @Test public void catchingUp() throws Exception { film("catching up", 300_000, 5_000_000, 25, 0); }

    /** The same with everything that waited written before the next picture, and pictures close together. */
    @Test public void fiveSecondsAtOnceBetweenClosePictures() throws Exception { film("at once, close pictures", 300_000, 5_000_000, Integer.MAX_VALUE, 0); }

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
        List<List<Long>> inside = pieces(f, what);
        List<Long> p = read(f, "video/", false), s = read(f, "audio/", false), ours = read(f, "audio/", true);
        String says = what + ": pictures " + pictures.size() + ", sounds " + sounds.size() + " | in the file: " + inside.get(picture).size() + ", " + inside.get(sound).size()
                + ", farthest " + far(inside.get(sound), sounds) + " ms | Media3 reads " + ours.size() + " sounds, farthest " + far(ours, sounds)
                + " ms | Android reads " + p.size() + ", " + s.size() + ", farthest " + far(s, sounds) + " ms";
        Log.i(TAG, says);
        File films = new File(InstrumentationRegistry.getInstrumentation().getTargetContext().getFilesDir(), "avatar-emu/films");
        films.mkdirs();
        java.nio.file.Files.copy(f.toPath(), new File(films, "LateSound-" + what.replace(' ', '_').replace(",", "") + ".film").toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        f.delete();
        StringBuilder bad = new StringBuilder();
        whole("in the file", inside.get(sound), sounds, bad);
        whole("Media3", ours, sounds, bad);
        whole("Android", s, sounds, bad);
        if (p.size() != pictures.size() || inside.get(picture).size() != pictures.size()) bad.append("pictures; ");
        assertEquals(says, "", bad.toString());
    }

    private static void whole(String who, List<Long> got, List<Long> said, StringBuilder bad) {
        if (got.size() != said.size()) bad.append(who).append(" has ").append(got.size()).append(" of ").append(said.size()).append(" sounds; ");
        else if (far(got, said) > 2) bad.append(who).append(" has a sound ").append(far(got, said)).append(" ms from its time; ");
        for (int i = 1; i < got.size(); i++) if (got.get(i) <= got.get(i - 1)) { bad.append(who).append(" goes back at ").append(got.get(i)).append("; "); break; }
    }

    private static double far(List<Long> got, List<Long> said) {
        long far = 0;
        for (int i = 0; i < Math.min(got.size(), said.size()); i++) far = Math.max(far, Math.abs(got.get(i) - said.get(i)));
        return far / 1000.0;
    }

    /** What lies in the file, read from its own lists: the time of every piece, by track; and each part of the file in the log. */
    private static List<List<Long>> pieces(File f, String what) throws Exception {
        ByteBuffer in = ByteBuffer.wrap(java.nio.file.Files.readAllBytes(f.toPath()));
        List<Long> clocks = new ArrayList<>();
        List<List<Long>> out = new ArrayList<>();
        boxes(in, 0, in.limit(), new long[3], clocks, out, new StringBuilder(), what);
        return out;
    }

    private static void boxes(ByteBuffer in, int at, int end, long[] now, List<Long> clocks, List<List<Long>> out, StringBuilder part, String what) {
        while (at + 8 <= end) {
            int length = in.getInt(at), v = at + 8;
            String type = "" + (char) in.get(at + 4) + (char) in.get(at + 5) + (char) in.get(at + 6) + (char) in.get(at + 7);
            if (length < 8) throw new AssertionError("a box of " + length + " bytes at " + at);
            switch (type) {
                case "moof": part.setLength(0);
                case "moov": case "trak": case "mdia": case "traf":
                    boxes(in, v, at + length, now, clocks, out, part, what);
                    if (type.equals("moof")) Log.i(TAG, what + ", a part at " + at + ":" + part);
                    break;
                case "mdhd":
                    clocks.add(in.getInt(v + (in.get(v) == 1 ? 20 : 12)) & 0xFFFFFFFFL);
                    out.add(new ArrayList<>());
                    break;
                case "tfhd": now[0] = in.getInt(v + 4) - 1; break;          // the writer numbers its tracks 1, 2
                case "tfdt": now[1] = in.get(v) == 1 ? in.getLong(v + 4) : in.getInt(v + 4) & 0xFFFFFFFFL; break;
                case "trun":
                    int flags = in.getInt(v) & 0xFFFFFF, n = in.getInt(v + 4), p = v + 8 + ((flags & 1) != 0 ? 4 : 0) + ((flags & 4) != 0 ? 4 : 0);
                    long clock = clocks.get((int) now[0]), from = now[1];
                    for (int i = 0; i < n; i++, p += 4 * Integer.bitCount(flags & 0xF00)) {
                        out.get((int) now[0]).add(now[1] * 1_000_000L / clock);
                        now[1] += in.getInt(p) & 0xFFFFFFFFL;
                    }
                    part.append(" track ").append(now[0]).append(" x").append(n).append(" from ").append(from * 1000 / clock).append(" to ").append(now[1] * 1000 / clock).append(" ms;");
                    break;
                default:
            }
            at += length;
        }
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

    private static List<Long> read(File f, String kind, boolean ours) throws Exception {
        List<Long> out = new ArrayList<>();
        if (ours) {
            androidx.media3.exoplayer.MediaExtractorCompat m = new androidx.media3.exoplayer.MediaExtractorCompat(InstrumentationRegistry.getInstrumentation().getTargetContext());
            try {
                m.setDataSource(android.net.Uri.fromFile(f), 0);
                for (int i = 0; i < m.getTrackCount(); i++) {
                    if (!m.getTrackFormat(i).getString(MediaFormat.KEY_MIME).startsWith(kind)) continue;
                    m.selectTrack(i);
                    while (m.getSampleTime() >= 0) {
                        out.add(m.getSampleTime());
                        if (!m.advance()) break;
                    }
                }
            } finally {
                m.release();
            }
            return out;
        }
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