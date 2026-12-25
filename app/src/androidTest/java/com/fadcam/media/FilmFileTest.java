package com.fadcam.media;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.util.Log;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Our film file beside the one it takes the place of: the same samples give the same file, byte for byte, whatever the film says
 * of itself; and what the old one got wrong is right in ours.
 */
@RunWith(AndroidJUnit4.class)
public class FilmFileTest {

    private static final String TAG = "FilmFileTest";

    private static final class Sample {
        boolean picture;
        ByteBuffer data;
        long at;
        int flags;
    }

    /** What a take tells its file before it starts. */
    private static final class Wish {
        MediaFormat picture, sound;
        int turn, shiftBuffers;
        float[] place;
        boolean goesOn, soundFirst;
        long from;
    }

    private interface Maker { FilmFile make(File f, FileLine line) throws IOException; }

    private static final Maker OLD = (f, line) -> new FragmentedMp4MuxerWrapper(f.getPath()).on(line);
    private static final Maker OURS = (f, line) -> new PiecedFilm(new FileOutputStream(f), line);

    private final Context app = InstrumentationRegistry.getInstrumentation().getTargetContext();
    private final List<File> made = new ArrayList<>();
    private final List<Sample> samples = new ArrayList<>();
    private MediaFormat picture, sound;

    @Before public void read() throws IOException {
        File in = file("in");
        try (InputStream from = InstrumentationRegistry.getInstrumentation().getContext().getAssets()
                .open("oldfilm/still_screen_before_1224.mp4"); OutputStream to = new FileOutputStream(in)) {
            byte[] some = new byte[1 << 16];
            for (int n; (n = from.read(some)) > 0; ) to.write(some, 0, n);
        }
        MediaExtractor x = new MediaExtractor();
        try {
            x.setDataSource(in.getPath());
            int pictures = -1;
            for (int i = 0; i < x.getTrackCount(); i++) {
                MediaFormat f = x.getTrackFormat(i);
                if (FilmFormats.isPicture(f)) {
                    picture = f;
                    pictures = i;
                } else {
                    sound = f;
                }
                x.selectTrack(i);
            }
            ByteBuffer room = ByteBuffer.allocateDirect(1 << 20);
            do {
                room.clear();
                int n = x.readSampleData(room, 0);
                if (n < 0) break;
                Sample s = new Sample();
                s.picture = x.getSampleTrackIndex() == pictures;
                s.at = x.getSampleTime();
                s.flags = (x.getSampleFlags() & MediaExtractor.SAMPLE_FLAG_SYNC) != 0 ? MediaCodec.BUFFER_FLAG_KEY_FRAME : 0;
                room.position(0);
                room.limit(n);
                s.data = ByteBuffer.allocateDirect(n);
                s.data.put(room);
                s.data.flip();
                samples.add(s);
            } while (x.advance());
        } finally {
            x.release();
        }
        assertTrue("there are pictures to film", picture != null && samples.size() > 20);
        if (sound == null) hum();
    }

    /** The film has no sound of its own: pieces that look like it, a file does not listen. In the order an encoder gives them. */
    private void hum() {
        sound = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, 48_000, 2);
        Random r = new Random(7);
        List<Sample> both = new ArrayList<>();
        long at = -40_000, last = samples.get(samples.size() - 1).at;
        for (Sample p : samples) {
            for (; at <= p.at || p.at == last && at < last + 100_000; at += 21_333) {
                Sample s = new Sample();
                byte[] some = new byte[80 + r.nextInt(300)];
                r.nextBytes(some);
                s.at = at;
                s.flags = r.nextBoolean() ? MediaCodec.BUFFER_FLAG_KEY_FRAME : 0;
                s.data = ByteBuffer.allocateDirect(some.length);
                s.data.put(some);
                s.data.flip();
                both.add(s);
            }
            both.add(p);
        }
        samples.clear();
        samples.addAll(both);
    }

    @After public void back() {
        FileLine.slowOpenForTest = 0;
        FragmentFileWriter.fullAfterForTest = -1;
        for (File f : made) f.delete();
    }

    private File file(String name) {
        File f = new File(app.getCacheDir(), "TEST_filmfile_" + name + ".mp4");
        if (!made.contains(f)) made.add(f);
        return f;
    }

    private static MediaFormat copy(MediaFormat f) {
        String mime = f.getString(MediaFormat.KEY_MIME);
        MediaFormat to = FilmFormats.isPicture(f)
                ? MediaFormat.createVideoFormat(mime, f.getInteger(MediaFormat.KEY_WIDTH), f.getInteger(MediaFormat.KEY_HEIGHT))
                : MediaFormat.createAudioFormat(mime, f.getInteger(MediaFormat.KEY_SAMPLE_RATE), f.getInteger(MediaFormat.KEY_CHANNEL_COUNT));
        for (String k : new String[]{"csd-0", "csd-1"}) {
            if (f.containsKey(k)) to.setByteBuffer(k, f.getByteBuffer(k).duplicate());
        }
        return to;
    }

    private Wish plain() {
        Wish w = new Wish();
        w.picture = copy(picture);
        w.sound = copy(sound);
        return w;
    }

    private void film(FilmFile f, Wish w, boolean stop) {
        if (w.goesOn) f.goesOn();
        f.setOrientationHint(w.turn);
        if (w.place != null) f.setLocation(w.place[0], w.place[1]);
        int pictures = -1, sounds = -1;
        if (w.soundFirst && w.sound != null) sounds = f.addTrack(w.sound);
        if (w.picture != null) pictures = f.addTrack(w.picture);
        if (!w.soundFirst && w.sound != null) sounds = f.addTrack(w.sound);
        f.start();
        for (Sample s : samples) {
            int track = s.picture ? pictures : sounds;
            if (track < 0) continue;
            ByteBuffer data = s.data.duplicate();
            if (w.shiftBuffers > 0) {   // an encoder's own buffer: the sample stands somewhere in it
                ByteBuffer big = ByteBuffer.allocateDirect(data.remaining() + 2 * w.shiftBuffers);
                big.position(w.shiftBuffers);
                big.put(data);
                big.clear();
                data = big;
            }
            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            info.set(w.shiftBuffers, s.data.remaining(), w.from + s.at, s.flags);
            f.writeSampleData(track, data, info);
        }
        if (stop) f.stop();
    }

    private byte[] bytes(Maker maker, Wish w, String name) throws IOException {
        File f = file(name);
        FilmFile film = maker.make(f, new FileLine());
        film(film, w, true);
        film.release();
        return Files.readAllBytes(f.toPath());
    }

    /** The two are made within one second, or made again: a film knows when it was filmed. */
    private void same(String what, Callable<Wish> wish) throws Exception {
        for (int i = 0; ; i++) {
            long second = System.currentTimeMillis() / 1000;
            byte[] old = bytes(OLD, wish.call(), "old"), ours = bytes(OURS, wish.call(), "ours");
            if (second != System.currentTimeMillis() / 1000 && i < 20) continue;
            assertTrue(what + ": the old one filmed something", old.length > 1000);
            assertArrayEquals(what, old, ours);
            return;
        }
    }

    @Test public void theSameFilmByteForByte() throws Exception {
        same("plain", this::plain);
        for (int seed = 0; seed < 80; seed++) {
            final int n = seed;
            same("film " + seed, () -> odd(new Random(n)));
        }
    }

    private Wish odd(Random r) {
        Wish w = plain();
        int kind = r.nextInt(6);
        if (kind == 0) w.sound = null;
        if (kind == 1) w.picture = null;
        w.turn = new int[]{0, 0, 90, 180, 270}[r.nextInt(5)];
        if (r.nextBoolean()) w.place = new float[]{r.nextInt(180) - 90, r.nextInt(360) - 180};
        w.goesOn = r.nextInt(3) == 0;
        w.soundFirst = r.nextBoolean();
        w.from = r.nextInt(4) * 1_000_000_007L;
        w.shiftBuffers = r.nextInt(3) * 7;
        if (w.picture != null) {
            if (r.nextBoolean()) w.picture.setFloat(MediaFormat.KEY_FRAME_RATE, 29.97f);
            else if (r.nextBoolean()) w.picture.setInteger(MediaFormat.KEY_FRAME_RATE, 60);
            if (r.nextBoolean()) w.picture.setInteger(MediaFormat.KEY_BIT_RATE, 8_000_000);
            if (r.nextBoolean()) w.picture.setInteger(MediaFormat.KEY_ROTATION, 90);
            if (r.nextBoolean()) w.picture.setInteger(MediaFormat.KEY_COLOR_STANDARD, new int[]{1, 2, 6, 9}[r.nextInt(4)]);
            if (r.nextBoolean()) w.picture.setInteger(MediaFormat.KEY_COLOR_RANGE, 1 + r.nextInt(2));
            if (r.nextBoolean()) w.picture.setInteger(MediaFormat.KEY_COLOR_TRANSFER, new int[]{1, 3, 6, 7}[r.nextInt(4)]);
        }
        if (w.sound != null) {
            if (r.nextBoolean()) w.sound.setInteger(MediaFormat.KEY_BIT_RATE, 128_000);
            w.sound.setInteger(MediaFormat.KEY_SAMPLE_RATE, new int[]{8000, 16000, 22050, 44100, 48000, 96000}[r.nextInt(6)]);
            w.sound.setInteger(MediaFormat.KEY_CHANNEL_COUNT, 1 + r.nextInt(2));
        }
        return w;
    }

    /** What an American-colour encoder says was left out, so the film was shown in the colours of another kind. */
    @Test public void itsColoursAreSaid() {
        MediaFormat f = copy(picture);
        f.setInteger(MediaFormat.KEY_COLOR_STANDARD, MediaFormat.COLOR_STANDARD_BT601_NTSC);
        assertEquals(androidx.media3.common.C.COLOR_SPACE_BT601, FilmFormats.of(f, 0).colorInfo.colorSpace);
    }

    @Test public void anOddSoundRateIsSpelledOut() {
        assertArrayEquals(new byte[]{0x11, (byte) 0x90}, FilmFormats.aacSetup(48_000, 2));
        assertArrayEquals(new byte[]{0x14, 0x08}, FilmFormats.aacSetup(16_000, 1));
        // 00010 1111 (000000001001001110101000 = 37,800) 0001 000
        assertArrayEquals(new byte[]{0x17, (byte) 0x80, 0x49, (byte) 0xD4, 0x08}, FilmFormats.aacSetup(37_800, 1));
    }

    /** A take whose stop went wrong is only let go of: its last moments belong to it all the same. */
    @Test public void letGoWithoutAStopKeepsTheLastPiece() throws Exception {
        long whole = bytes(OURS, plain(), "whole").length;
        File f = file("letgo"), g = file("letgoold");
        FilmFile film = OURS.make(f, new FileLine());
        film(film, plain(), false);
        film.release();
        assertEquals(whole, f.length());

        film = OLD.make(g, new FileLine());
        film(film, plain(), false);
        film.release();
        Log.i(TAG, "let go without a stop: whole " + whole + ", ours " + f.length() + ", the old one " + g.length());
        assertNotEquals("the old one lost it, or this test sees nothing", whole, g.length());
    }

    /** The next file of a take opens late: the filming does not wait, and the file is whole. */
    @Test public void aFileThatOpensLate() throws Exception {
        long whole = bytes(OURS, plain(), "whole").length;
        FileLine.slowOpenForTest = 3000;
        File f = file("late");
        long began = System.currentTimeMillis();
        FileLine line = new FileLine();
        FilmFile film = new PiecedFilm(line, () -> new FileOutputStream(f));
        film(film, plain(), true);
        film.releaseLater();
        assertTrue("the filming waited for the storage", System.currentTimeMillis() - began < 2900);
        assertTrue(line.settle(20_000));
        assertEquals(whole, f.length());
    }

    @Test public void aFileThatNeverOpensIsToldOnce() throws Exception {
        AtomicInteger told = new AtomicInteger();
        FilmFile film = new PiecedFilm(new FileLine(), () -> { throw new IOException("no card"); });
        Thread.sleep(200);
        film.setWriteFailureListener(told::incrementAndGet);
        film.setWriteFailureListener(told::incrementAndGet);
        film(film, plain(), true);
        film.release();
        assertEquals(1, told.get());
    }

    /** The card is full in the middle: told once, and what is in the file is whole pieces. */
    @Test public void aFullCard() throws Exception {
        byte[] whole = bytes(OURS, plain(), "whole");
        FragmentFileWriter.fullAfterForTest = whole.length - 100;
        AtomicInteger told = new AtomicInteger();
        File f = file("full");
        FilmFile film = OURS.make(f, new FileLine());
        film.setWriteFailureListener(told::incrementAndGet);
        film(film, plain(), true);
        film.release();
        assertEquals(1, told.get());
        assertTrue("kept " + f.length() + " of " + whole.length, f.length() > 500 && f.length() < whole.length);
        MediaExtractor x = new MediaExtractor();
        try {
            x.setDataSource(f.getPath());
            assertEquals("both tracks can be opened", 2, x.getTrackCount());
        } finally {
            x.release();
        }
    }
}
