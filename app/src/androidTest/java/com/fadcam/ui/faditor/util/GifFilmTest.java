package com.fadcam.ui.faditor.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.util.Log;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.fadcam.ui.faditor.gif.GifEncoder;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.Timeline;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CancellationException;

/** STU-giftrack: the film made of a GIF keeps each picture's own time, its size and its rounds; Cancel and a bad GIF leave no half film. */
@RunWith(AndroidJUnit4.class)
public final class GifFilmTest {
    private static final int[] COLOURS = {0xFFE02020, 0xFF20C040, 0xFF2040E0, 0xFFE0E020, 0xFFE020E0, 0xFF20E0E0};

    private Context c;
    private File dir;

    @Before public void room() {
        c = InstrumentationRegistry.getInstrumentation().getTargetContext();
        dir = new File(c.getCacheDir(), "giffilm-test");
        leave();
        assertTrue(dir.mkdirs());
    }

    @After public void leave() {
        File[] all = dir.listFiles();
        if (all != null) for (File f : all) f.delete();
        dir.delete();
    }

    private static byte[] gif(int w, int h, int loops, int... ms) {
        List<int[]> frames = new ArrayList<>();
        List<Integer> each = new ArrayList<>();
        for (int i = 0; i < ms.length; i++) {
            int[] px = new int[w * h];
            Arrays.fill(px, COLOURS[i % COLOURS.length]);
            frames.add(px);
            each.add(ms[i]);
        }
        return GifEncoder.encode(frames, each, w, h, loops);
    }

    private static boolean near(int is, int want) {
        return Math.abs(Color.red(is) - Color.red(want)) + Math.abs(Color.green(is) - Color.green(want)) + Math.abs(Color.blue(is) - Color.blue(want)) < 90;
    }

    private static int[] size(File film) throws Exception {
        MediaMetadataRetriever r = new MediaMetadataRetriever();
        try {
            r.setDataSource(film.getPath());
            return new int[]{Integer.parseInt(r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)),
                    Integer.parseInt(r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT))};
        } finally { r.release(); }
    }

    /** 20 and 100 ms mixed, and round again: each picture stands from its own start to its own end. */
    @Test public void itsOwnUnevenTimes() throws Exception {
        int[] ms = {100, 20, 100, 20, 60, 100};   // 400 a round
        GifFilm.Made m = GifFilm.make(gif(320, 180, 0, ms), dir, 1000, null, null);
        assertTrue(m.moves());
        assertEquals("whole rounds", 1200, m.ms);
        MediaMetadataRetriever r = new MediaMetadataRetriever();
        try {
            r.setDataSource(m.file.getPath());
            long length = Long.parseLong(r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION));
            assertTrue("the file lasts " + length, Math.abs(length - 1200) <= 25);
            StringBuilder wrong = new StringBuilder();
            for (int round = 0, from = 0; round < 3; round++) {
                for (int i = 0; i < ms.length; from += ms[i++]) {
                    for (int at : new int[]{from + 2, from + ms[i] - 18}) {
                        Bitmap b = r.getFrameAtTime(at * 1000L, MediaMetadataRetriever.OPTION_CLOSEST);
                        int is = b == null ? 0 : b.getPixel(b.getWidth() / 2, b.getHeight() / 2);
                        if (!near(is, COLOURS[i])) wrong.append(at).append(" ms: #").append(Integer.toHexString(is)).append(", due #").append(Integer.toHexString(COLOURS[i])).append("; ");
                    }
                }
            }
            assertEquals("", wrong.toString());
        } finally { r.release(); }
    }

    @Test public void noLargerThanTheFilm() throws Exception {
        byte[] big = gif(1280, 720, 0, 100, 100);
        int[] s = size(GifFilm.make(big, dir, 0, new int[]{640, 360}, null).file);
        assertEquals("640 x 360", s[0] + " x " + s[1]);
        s = size(GifFilm.make(big, dir, 0, new int[]{360, 640}, null).file);
        assertEquals("360 x 202", s[0] + " x " + s[1]);
    }

    /** Once when the GIF says once; its stated number at most. */
    @Test public void itsRounds() throws Exception {
        assertEquals(200, GifFilm.make(gif(320, 180, -1, 100, 100), dir, 5000, null, null).ms);
        assertEquals(600, GifFilm.make(gif(320, 180, 2, 100, 100), dir, 5000, null, null).ms);
    }

    @Test public void stoppedLeavesNothing() throws Exception {
        try {
            GifFilm.make(gif(320, 180, 0, 100, 100, 100, 100), dir, 5000, null, done -> done < 0.5f);
            fail("it went on");
        } catch (CancellationException stopped) {
            assertEquals("files left", 0, dir.list().length);
        }
    }

    /** One picture, and one cut off in the middle: a still, never a half film. */
    @Test public void whatCannotMoveStands() throws Exception {
        GifFilm.Made one = GifFilm.make(gif(320, 180, 0, 100), dir, 5000, null, null);
        assertFalse(one.moves());
        assertFalse("a still is no failure", one.stoodStill);
        File text = new File(dir, "no.gif");
        Files.write(text.toPath(), "GIF89a and no more".getBytes("UTF-8"));
        GifFilm.Made none = GifFilm.of(c, Uri.fromFile(text), dir, 5000, null, null);
        assertTrue("nothing to read", none == null || none.stoodStill);
        for (String f : dir.list()) assertFalse(f, f.endsWith(".mp4") || f.endsWith(".part"));
    }

    /** 200 pictures of 1080p: what it costs is in the log. */
    @Test public void aBigOne() throws Exception {
        int w = 1920, h = 1080;
        List<int[]> two = new ArrayList<>();
        for (int k = 0; k < 2; k++) {
            int[] px = new int[w * h];
            for (int i = 0; i < px.length; i++) {
                int x = k == 0 ? i % w : w - 1 - i % w, y = i / w;
                px[i] = 0xFF000000 | (x * 7 / w * 36) << 16 | (y * 7 / h * 36) << 8 | ((x / 40 + y / 40) % 4 * 60);
            }
            two.add(px);
        }
        byte[] pair = GifEncoder.encode(two, Arrays.asList(100, 100), w, h, 0);
        two.clear();
        int from = 0;
        while (!(pair[from] == 0x21 && (pair[from + 1] & 255) == 0xF9 && pair[from + 2] == 4)) from++;
        ByteArrayOutputStream all = new ByteArrayOutputStream();
        all.write(pair, 0, from);
        for (int i = 0; i < 100; i++) all.write(pair, from, pair.length - 1 - from);
        all.write(0x3B);
        File big = new File(dir, "big.gif");
        Files.write(big.toPath(), all.toByteArray());
        all = null;
        long[] most = {0};
        long start = System.currentTimeMillis();
        GifFilm.Made m = GifFilm.of(c, Uri.fromFile(big), dir, 5000, null, done -> {
            Runtime r = Runtime.getRuntime();
            most[0] = Math.max(most[0], r.totalMemory() - r.freeMemory());
            return true;
        });
        long took = System.currentTimeMillis() - start;
        assertNotNull(m);
        Log.i("GifFilmTest", "200 pictures of 1080p, a GIF of " + big.length() / 1024 + " KB: " + took + " ms, a film of " + m.ms + " ms and "
                + m.file.length() / 1024 + " KB, app memory at most " + most[0] / (1024 * 1024) + " MB of " + Runtime.getRuntime().maxMemory() / (1024 * 1024));
        assertTrue("it stood still", m.moves());
        assertEquals(20_000, m.ms);
    }

    private static Clip asBefore(File gif, long in, long out) {
        Clip c = new Clip(Uri.fromFile(gif), 3_600_000);
        c.setImageClip(true);
        c.setOutPointMs(out);
        c.setInPointMs(in);
        return c;
    }

    /** An export taken up again finds the film the first one made; what a killed one left half made is not taken for one. */
    @Test public void anExportFindsItsFilmAgain() throws Exception {
        File is = new File(dir, "again.gif");
        Files.write(is.toPath(), gif(320, 180, 0, 400, 400, 400));
        Timeline first = new Timeline(), second = new Timeline();
        for (Timeline t : new Timeline[]{first, second}) {
            t.addClip(asBefore(is, 0, 1500));
            t.addClip(asBefore(is, 1500, 90_000));
        }
        long lasts = first.getTotalDurationMs();
        int[] asked = {0};
        try {
            GifTrack.forExport(c, first, null, done -> ++asked[0] < 2);
            fail("it did not stop");
        } catch (CancellationException stopped) { }
        for (int i = 0; i < 2; i++) assertTrue("touched though it was stopped", first.getClip(i).isImageClip());
        assertTrue("no room counted for a film still to be made", room(second) > 0);
        assertTrue(GifTrack.forExport(c, first, null, null).isEmpty());
        assertEquals("room counted for a film that is there", 0, room(second));
        File film = new File(first.getClip(0).getSourceUri().getPath());
        long made = film.lastModified();
        assertEquals("one film for both pieces", first.getClip(0).getSourceUri(), first.getClip(1).getSourceUri());
        assertEquals("as long as before", lasts, first.getTotalDurationMs(), 2);
        assertEquals("the second piece goes on where the first ends", 1500, first.getClip(1).getInPointMs());
        Files.write(new File(film.getPath() + com.fadcam.ui.faditor.gif.HalfFilms.FILM).toPath(), new byte[100]);
        int[] again = {0};
        GifTrack.forExport(c, second, null, done -> ++again[0] > 0);
        assertEquals("made anew", 0, again[0]);
        assertEquals(Uri.fromFile(film), second.getClip(0).getSourceUri());
        assertEquals(made, film.lastModified());

        // STU-gifroom: one that cannot be read is not there, for the room as for the export
        Files.write(film.toPath(), new byte[5000]);
        Timeline third = new Timeline();
        third.addClip(asBefore(is, 0, 90_000));
        assertTrue("a broken film was taken for one", room(third) > 0);
        assertTrue(GifTrack.forExport(c, third, null, null).isEmpty());
        assertEquals(Uri.fromFile(film), third.getClip(0).getSourceUri());
        assertTrue("the broken film was used", size(film)[0] > 0);
    }

    private long room(Timeline t) { return GifTrack.bytes(c, GifTrack.on(c, t), null); }

    /** A GIF cut short in the middle still gives its film or its first picture, never nothing. */
    @Test public void oneCutShort() throws Exception {
        byte[] whole = gif(320, 180, 0, 400, 400, 400);
        File is = new File(dir, "short.gif");
        Files.write(is.toPath(), Arrays.copyOf(whole, whole.length * 2 / 3));
        Timeline t = new Timeline();
        t.addClip(asBefore(is, 0, 5000));
        java.util.Map<String, Boolean> still = GifTrack.forExport(c, t, null, null);
        Log.i("GifFilmTest", "cut short: " + still + ", " + t.getClip(0).getSourceUri());
        assertEquals(5000, t.getTotalDurationMs(), 2);
        assertFalse("nothing of it was read", still.containsValue(true));
    }
}