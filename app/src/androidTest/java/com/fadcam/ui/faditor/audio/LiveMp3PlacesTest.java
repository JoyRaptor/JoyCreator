package com.fadcam.ui.faditor.audio;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.net.Uri;
import android.util.Log;

import androidx.media3.common.C;
import androidx.media3.common.DataReader;
import androidx.media3.common.Format;
import androidx.media3.common.util.ParsableByteArray;
import androidx.media3.extractor.DefaultExtractorInput;
import androidx.media3.extractor.Extractor;
import androidx.media3.extractor.ExtractorInput;
import androidx.media3.extractor.ExtractorOutput;
import androidx.media3.extractor.ExtractorsFactory;
import androidx.media3.extractor.PositionHolder;
import androidx.media3.extractor.SeekMap;
import androidx.media3.extractor.TrackOutput;
import androidx.media3.extractor.mp3.Mp3Places;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.io.RandomAccessFile;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.zip.CRC32;

/**
 * AUD-live2: a lane that begins in the middle of a long MP3 finds its place at once, and it is the very same place. Every
 * reader went through the file up to there: in the tenth minute that took the Note 9 up to 2.4 s when four lanes did it at once.
 */
@RunWith(AndroidJUnit4.class)
public class LiveMp3PlacesTest {
    private static final int[] KBPS = {32, 40, 48, 56, 64, 80, 96, 112, 128, 160, 192, 224, 256, 320};

    private final Context app = InstrumentationRegistry.getInstrumentation().getTargetContext();
    private final List<File> made = new ArrayList<>();

    @After public void clear() { for (File f : made) f.delete(); }

    /** An MP3 of {@code seconds} whose frames all have another size: no guess from an average finds a place in it. */
    private File mp3(String name, int rate, int seconds, long seed) throws IOException {
        File f = new File(app.getCacheDir(), "TEST-places-" + name + ".mp3");
        made.add(f);
        Random any = new Random(seed);
        byte[] frame = new byte[1500];
        try (OutputStream out = new BufferedOutputStream(new FileOutputStream(f), 1 << 16)) {
            for (long n = 0; n * 1152 < (long) seconds * rate; n++) {
                int k = any.nextInt(KBPS.length), pad = rate == 44_100 ? any.nextInt(2) : 0, size = 144_000 * KBPS[k] / rate + pad;
                any.nextBytes(frame);
                for (int i = 4; i < size; i++) frame[i] &= 0x7F;   // nothing in it looks like the start of a frame
                frame[0] = (byte) 0xFF;
                frame[1] = (byte) 0xFB;
                frame[2] = (byte) (k + 1 << 4 | (rate == 48_000 ? 1 : 0) << 2 | pad << 1);
                frame[3] = 0;
                out.write(frame, 0, size);
            }
        }
        return f;
    }

    private static final class Part {
        final List<Long> us = new ArrayList<>();
        final List<Long> what = new ArrayList<>();
        long read;
    }

    /** Twenty frames from {@code atUs} on, asked for as Media3's player does. */
    private static Part from(ExtractorsFactory readers, File f, long atUs) throws IOException {
        Part p = new Part();
        try (RandomAccessFile file = new RandomAccessFile(f, "r")) {
            DataReader bytes = (into, offset, length) -> {
                int n = file.read(into, offset, length);
                if (n > 0) p.read += n;
                return n < 0 ? C.RESULT_END_OF_INPUT : n;
            };
            ExtractorInput in = new DefaultExtractorInput(bytes, 0, file.length());
            Extractor mp3 = null;
            for (Extractor e : readers.createExtractors(Uri.fromFile(f), Collections.emptyMap())) {
                boolean fits = false;
                try { fits = e.sniff(in); } catch (java.io.EOFException ignored) { }
                in.resetPeekPosition();
                if (fits) { mp3 = e; break; }
            }
            SeekMap[] map = new SeekMap[1];
            boolean[] on = new boolean[1];
            mp3.init(new ExtractorOutput() {
                @Override public TrackOutput track(int id, int type) {
                    return new TrackOutput() {
                        private final CRC32 crc = new CRC32();
                        private final byte[] part = new byte[2048];

                        @Override public void format(Format format) { }

                        @Override public int sampleData(DataReader d, int length, boolean endAllowed, int kind) throws IOException {
                            int n = d.read(part, 0, Math.min(length, part.length));
                            if (n > 0) crc.update(part, 0, n);
                            return n;
                        }

                        @Override public void sampleData(ParsableByteArray d, int length, int kind) { d.skipBytes(length); }

                        @Override public void sampleMetadata(long us, int flags, int size, int offset, CryptoData crypto) {
                            if (on[0] && us >= atUs) {
                                p.us.add(us);
                                p.what.add(crc.getValue());
                            }
                            crc.reset();
                        }
                    };
                }

                @Override public void endTracks() { }

                @Override public void seekMap(SeekMap m) { map[0] = m; }
            });
            PositionHolder to = new PositionHolder();
            while (map[0] == null) assertEquals(Extractor.RESULT_CONTINUE, mp3.read(in, to));
            long at = map[0].getSeekPoints(atUs).first.position;
            file.seek(at);
            mp3.seek(at, atUs);
            on[0] = true;
            in = new DefaultExtractorInput(bytes, at, file.length() - at);
            while (p.us.size() < 20 && mp3.read(in, to) == Extractor.RESULT_CONTINUE) { }
        }
        return p;
    }

    private void same(int rate, String name) throws Exception {
        File f = mp3(name, rate, 1_200, rate);
        Uri uri = Uri.fromFile(f);
        ExtractorsFactory was = CleanSoundSource.exactExtractors(), now = Mp3Places.with(CleanSoundSource.exactExtractors());
        long t0 = System.nanoTime();
        int places = Mp3Places.learn(app, uri);
        long took = (System.nanoTime() - t0) / 1_000_000;
        assertTrue(places + " places in 20 minutes", places > 8_000 && places <= 12_000);
        t0 = System.nanoTime();
        assertEquals("a second time it is known", places, Mp3Places.learn(app, uri));
        assertTrue("and costs nothing", System.nanoTime() - t0 < 50_000_000);
        Random any = new Random(3);
        long most = 0, wasRead = 0;
        for (int i = 0; i < 12; i++) {
            long at = i == 0 ? 0 : i == 1 ? 1_199_600_000L : (long) (any.nextDouble() * 1_199_000_000L);
            Part a = from(was, f, at), b = from(now, f, at);
            assertEquals("as many frames at " + at, a.us.size(), b.us.size());
            assertTrue(a.us.size() > 0);
            assertEquals("the same sound at " + at, a.what, b.what);
            for (int n = 0; n < a.us.size(); n++) assertTrue("on the same time at " + at + ": " + a.us.get(n) + " and " + b.us.get(n), Math.abs(a.us.get(n) - b.us.get(n)) <= 2);
            most = Math.max(most, b.read);
            wasRead = Math.max(wasRead, a.read);
        }
        Log.i("LiveMp3Places", name + ": gone through once in " + took + " ms, " + f.length() + " bytes; for one place " + wasRead + " bytes before, " + most + " now");
        assertTrue("without the places a reader goes through the file: " + wasRead, wasRead > f.length() * 0.8);
        assertTrue("with them it does not: " + most, most < 400_000);
    }

    @Test public void theSamePlaceAtOnce48() throws Exception { same(48_000, "48"); }

    @Test public void theSamePlaceAtOnce44() throws Exception { same(44_100, "44"); }

    /** A recording written again under the same name must not be read at the old one's places. */
    @Test public void anotherFileUnderTheSameName() throws Exception {
        File f = mp3("again", 48_000, 300, 1);
        f.setLastModified(1_600_000_000_000L);
        Mp3Places.learn(app, Uri.fromFile(f));
        mp3("again", 48_000, 300, 2);
        ExtractorsFactory now = Mp3Places.with(CleanSoundSource.exactExtractors());
        assertEquals(from(CleanSoundSource.exactExtractors(), f, 250_000_000L).what, from(now, f, 250_000_000L).what);
    }

    /** Something that is no MP3 is left alone. */
    @Test public void noMp3() throws Exception {
        File f = new File(app.getCacheDir(), "TEST-places-none.mp3");
        made.add(f);
        try (OutputStream out = new FileOutputStream(f)) { out.write(new byte[200_000]); }
        assertEquals(0, Mp3Places.learn(app, Uri.fromFile(f)));
    }
}
