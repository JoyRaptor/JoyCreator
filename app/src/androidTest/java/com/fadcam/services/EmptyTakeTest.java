package com.fadcam.services;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.os.Process;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;

/** Only a file with no film at all is ever taken away; a file with any film, or one that makes no sense, stays. */
@RunWith(AndroidJUnit4.class)
public class EmptyTakeTest {
    private static final int NOBODY = 999_999;      // no such process
    private final Context app = InstrumentationRegistry.getInstrumentation().getTargetContext().getApplicationContext();
    private final File f = new File(app.getCacheDir(), "TEST_take.mp4");
    private final byte[] opening = both(box("ftyp", new byte[20]), box("moov", both(box("mvhd", new byte[100]), box("mvex", box("trex", new byte[24])))));

    @After public void away() {
        f.delete();
        app.getSharedPreferences("open_take", 0).edit().clear().commit();
    }

    @Test public void whatGoesAndWhatStays() throws IOException {
        assertTrue("an empty file goes", goes(new byte[0]));
        assertTrue("an opening with no film goes", goes(opening));
        assertFalse("film stays", goes(both(opening, both(box("moof", new byte[60]), box("mdat", new byte[900])))));
        assertFalse("half a piece of film stays", goes(both(opening, new byte[]{0, 0, 9, 9, 'm', 'o', 'o', 'f', 1, 2})));
        assertFalse("a tail too short to read stays", goes(both(opening, new byte[]{0, 0, 9})));
        assertFalse("an ordinary video stays", goes(both(box("ftyp", new byte[20]), box("moov", box("mvhd", new byte[100])))));
        assertFalse("a file that is no video stays", goes("not a video at all, whatever its name says".getBytes()));
    }

    /** The recorder counted no picture. The file is asked all the same (CAP-shortlost). */
    @Test public void whatGoesWhenNoPictureWasCounted() throws IOException {
        assertTrue("an empty file goes", goes(new byte[0], false));
        assertTrue("an opening with no film goes", goes(opening, false));
        assertFalse("film it cannot read stays", goes(both(opening, both(box("moof", new byte[60]), box("mdat", new byte[900]))), false));
        assertFalse("half a piece of film stays", goes(both(opening, new byte[]{0, 0, 9, 9, 'm', 'o', 'o', 'f', 1, 2}), false));
        assertFalse("a file that is no video stays", goes("not a video at all, whatever its name says".getBytes(), false));
    }

    /** A person stopped it: sound they may want stays, a moment of it goes. */
    @Test public void soundAlone() throws IOException {
        assertTrue("half a second of sound goes", goes(sound(24), false));
        assertFalse("three seconds of sound stay", goes(sound(141), false));
    }

    /** The recorder gave up by itself before any picture, and said so: then sound alone goes, if the file surely has no picture. */
    @Test public void neverStarted() throws IOException {
        assertTrue("fifteen seconds of sound go", gaveUp(sound(703)));
        assertTrue("an empty file goes", gaveUp(new byte[0]));
        assertFalse("one picture after all stays", gaveUp(both(sound(141), piece(1, 1))));
        assertFalse("cut off: it stays", gaveUp(java.util.Arrays.copyOf(sound(141), sound(141).length - 20)));
        assertFalse("what it cannot read stays", gaveUp(both(opening, both(box("moof", new byte[60]), box("mdat", new byte[900])))));
        assertFalse("no video at all stays", gaveUp("not a video at all, whatever its name says".getBytes()));
    }

    /** A new take begins while the last one, which never started, is still being closed: neither is judged by the other. */
    @Test public void twoTakesAtOnce() throws IOException {
        File second = new File(app.getCacheDir(), "TEST_take_2.mp4");
        try {
            put(sound(141));
            EmptyTake one = new EmptyTake(), two = new EmptyTake();
            one.made(app, f, null);
            one.neverStarted();
            java.nio.file.Files.write(second.toPath(), sound(141));
            two.made(app, second, null);
            assertTrue("the one that never started goes", one.removeWhenRead(app, false));
            assertFalse(f.exists());
            assertEquals("the second one's note is still there", second.getAbsolutePath(), app.getSharedPreferences("open_take", 0).getString("file", null));
            assertFalse("the one the person stopped stays", two.removeWhenRead(app, false));
            assertTrue(second.exists());
        } finally {
            second.delete();
        }
    }

    /** The storage has not finished: what is in the file now says nothing about the take. */
    @Test public void aFileStillBeingWrittenStays() throws Exception {
        com.fadcam.media.FileLine line = new com.fadcam.media.FileLine();
        java.util.concurrent.CountDownLatch slow = new java.util.concurrent.CountDownLatch(1);
        line.then(() -> {
            try {
                slow.await();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        });
        try {
            assertFalse("it was judged before it was closed", goes(opening, true));
            assertFalse("it was judged before it was closed, with no picture counted", goes(opening, false));
            assertFalse("it was judged before it was closed, in a take that never started", gaveUp(sound(141)));
        } finally {
            slow.countDown();
        }
        assertTrue(line.settle(5000));
        assertTrue("closed, it is judged", goes(opening, false));
    }

    @Test public void theAppDied() throws IOException {
        put(opening);
        note(Process.myPid());
        assertFalse("a take being filmed is left alone", EmptyTake.sweep(app));
        assertTrue(f.exists());
        note(NOBODY);
        assertTrue("its file with no film goes at the next start", EmptyTake.sweep(app));
        assertFalse(f.exists());
        put(both(opening, box("moof", new byte[60])));
        note(NOBODY);
        assertFalse("one with film stays", EmptyTake.sweep(app));
        assertEquals("and is not looked at again", null, app.getSharedPreferences("open_take", 0).getString("file", null));
        assertTrue(f.exists());
    }

    /** After a take the app died in, the person hears that it was kept; after an empty one, or during one, nothing. */
    @Test public void cutShort() throws IOException {
        put(both(opening, box("moof", new byte[60])));
        note(NOBODY);
        assertTrue("its film was kept: say so", EmptyTake.cutShort(app));
        assertTrue(f.exists());
        assertFalse("once", EmptyTake.cutShort(app));
        note(Process.myPid());
        assertFalse("a take being filmed is not cut short", EmptyTake.cutShort(app));
        put(opening);
        note(NOBODY);
        assertFalse("nothing was kept", EmptyTake.cutShort(app));
        assertFalse(f.exists());
    }

    private void note(int pid) {
        app.getSharedPreferences("open_take", 0).edit().putString("file", f.getAbsolutePath()).putInt("pid", pid).commit();
    }

    private boolean goes(byte[] what) throws IOException { return goes(what, true); }

    private boolean goes(byte[] what, boolean pictures) throws IOException { return judged(what, pictures, false); }

    private boolean gaveUp(byte[] what) throws IOException { return judged(what, false, true); }

    private boolean judged(byte[] what, boolean pictures, boolean gaveUp) throws IOException {
        put(what);
        EmptyTake t = new EmptyTake();
        if (gaveUp) t.neverStarted();
        t.made(app, f, null);
        boolean said = t.removeWhenRead(app, pictures);
        assertEquals("it says what it did", said, !f.exists());
        return said;
    }

    private void put(byte[] what) throws IOException {
        try (FileOutputStream o = new FileOutputStream(f)) { o.write(what); }
    }

    /** A film written piece by piece, with a picture and a sound track and so many pieces of sound, 1024 steps of 48000 each. */
    private static byte[] sound(int pieces) {
        byte[] tracks = both(both(track(1, "vide"), track(2, "soun")), box("mvex", both(trex(1), trex(2))));
        return both(both(box("ftyp", new byte[20]), box("moov", tracks)), piece(2, pieces));
    }

    private static byte[] piece(int track, int pieces) {
        return both(box("moof", box("traf", both(box("tfhd", ints(0, track)), box("trun", ints(0, pieces))))), box("mdat", new byte[50]));
    }

    private static byte[] track(int id, String kind) {
        byte[] hdlr = both(ints(0, 0), both(kind.getBytes(), new byte[13]));
        return box("trak", both(box("tkhd", ints(0, 0, 0, id)), box("mdia", both(box("mdhd", ints(0, 0, 0, 48_000)), box("hdlr", hdlr)))));
    }

    private static byte[] trex(int id) { return box("trex", ints(0, id, 1, 1024, 0, 0)); }

    private static byte[] ints(int... all) {
        java.nio.ByteBuffer b = java.nio.ByteBuffer.allocate(4 * all.length);
        for (int i : all) b.putInt(i);
        return b.array();
    }

    private static byte[] box(String type, byte[] in) {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        try (DataOutputStream d = new DataOutputStream(b)) {
            d.writeInt(8 + in.length);
            d.writeBytes(type);
            d.write(in);
        } catch (IOException e) {
            throw new AssertionError(e);
        }
        return b.toByteArray();
    }

    private static byte[] both(byte[] a, byte[] b) {
        byte[] out = java.util.Arrays.copyOf(a, a.length + b.length);
        System.arraycopy(b, 0, out, a.length, b.length);
        return out;
    }
}
