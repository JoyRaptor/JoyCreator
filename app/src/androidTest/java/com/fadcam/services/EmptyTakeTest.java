package com.fadcam.services;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Notification;
import android.app.NotificationManager;
import android.content.Context;
import android.os.Process;
import android.os.SystemClock;
import android.service.notification.StatusBarNotification;
import android.text.format.DateUtils;
import android.util.Log;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.fadcam.R;
import com.fadcam.media.RecorderSays;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.Collections;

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
        EmptyTake.late(app).edit().clear().commit();
        app.getSystemService(NotificationManager.class).cancelAll();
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

    /** Our recorder keeps the rule it has: it counts for itself, and what it counted no picture in goes, whatever else is in it. */
    @Test public void oursGoesByItsOwnCount() throws IOException {
        byte[] sound = both(opening, both(box("moof", new byte[60]), box("mdat", new byte[900])));
        for (boolean pictures : new boolean[]{false, true}) {
            put(sound);
            EmptyTake t = new EmptyTake();
            t.made(app, f, null);
            assertEquals(!pictures, t.removeIfEmpty(app, pictures));
            assertEquals(pictures, f.exists());
        }
        put(opening);
        EmptyTake t = new EmptyTake();
        t.made(app, f, null);
        assertTrue("an opening with no film goes", t.removeIfEmpty(app));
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
            for (byte[] now : new byte[][]{{}, opening}) {
                put(now);
                EmptyTake t = new EmptyTake();
                t.made(app, f, null);
                assertFalse("the other recorders judged it before it was closed", t.removeIfEmpty(app));
                assertTrue(f.exists());
            }
            EmptyTake.late(app).edit().clear().commit();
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

    /** Nothing of it reached the storage: that is told, once, with when it was and how long. */
    @Test public void lostIsToldOnce() throws IOException {
        for (byte[] left : new byte[][]{{}, opening}) {
            for (long ms : new long[]{0, 15_200, 125_000, 3_780_000}) {
                put(left);
                lost(ms, false);
                RecorderSays.saidForTest.clear();
                EmptyTake.tell(app, EmptyTake.notes(app));
                int words = ms == 0 ? R.string.record_lost : R.string.record_lost_long;
                assertEquals(Collections.singletonList(words), RecorderSays.saidForTest);
                String says = told(words);
                Log.i("EmptyTakeTest", "LOST | " + says);
                assertTrue(says, says.contains(DateUtils.formatDateTime(app, AT, DateUtils.FORMAT_SHOW_TIME)));
                assertTrue("a day later it says no date: " + says, says.contains(DateUtils.formatDateTime(app, AT, DateUtils.FORMAT_SHOW_DATE)));
                if (app.getResources().getConfiguration().getLocales().get(0).getLanguage().equals("en")) {
                    assertTrue(says, says.contains(ms == 0 ? "could not" : ms < 60_000 ? "(15 seconds)" : ms < 3_600_000 ? "(2 minutes, 5 seconds)" : "(1 hour, 3 minutes)"));
                }
                assertFalse("the empty file stays in the Library", f.exists());
                EmptyTake.tell(app, EmptyTake.notes(app));
                assertEquals("told twice", 1, RecorderSays.saidForTest.size());
            }
        }
    }

    /** The time of day as the phone shows it. */
    @Test public void theTimeIsThePhones() throws Exception {
        String was = shell("settings get system time_12_24").trim();
        try {
            for (String hours : new String[]{"12", "24"}) {
                shell("settings put system time_12_24 " + hours);
                put(new byte[0]);
                lost(0, false);
                EmptyTake.tell(app, EmptyTake.notes(app));
                String says = told(R.string.record_lost);
                Log.i("EmptyTakeTest", "LOST at " + hours + " hours | " + says);
                assertEquals(says, hours.equals("12"), says.matches("(?s).*\\d\\s?[AP]M.*"));
            }
        } finally {
            shell(was.equals("12") || was.equals("24") ? "settings put system time_12_24 " + was : "settings delete system time_12_24");
        }
    }

    /** Told on the same day it is the time alone. */
    @Test public void todayHasNoDate() throws IOException {
        put(new byte[0]);
        lost(0, false);
        long now = System.currentTimeMillis();
        EmptyTake.notes(app).edit().putLong("at", now).commit();
        EmptyTake.tell(app, EmptyTake.notes(app));
        String says = told(R.string.record_lost);
        Log.i("EmptyTakeTest", "LOST today | " + says);
        assertTrue(says, says.contains(DateUtils.formatDateTime(app, now, DateUtils.FORMAT_SHOW_TIME)));
        assertFalse(says, says.contains(DateUtils.formatDateTime(app, now, DateUtils.FORMAT_SHOW_DATE | DateUtils.FORMAT_NO_YEAR)));
    }

    /** The folder itself is not there, as with a card that was taken out: nothing is said, and the next start asks again. */
    @Test public void aCardTakenOutIsAskedAgain() throws IOException {
        File card = new File(app.getCacheDir(), "TEST_card"), film = new File(card, "take.mp4");
        try {
            lost(5000, false);
            EmptyTake.notes(app).edit().putString("file", film.getAbsolutePath()).commit();
            assertEquals(0, EmptyTake.next(app, EmptyTake.notes(app)));
            assertTrue("the note is gone", EmptyTake.notes(app).contains("file"));
            assertTrue(card.mkdirs() && film.createNewFile());
            assertEquals("the card is back", R.string.record_lost, EmptyTake.next(app, EmptyTake.notes(app)));
            assertEquals("once", 0, EmptyTake.next(app, EmptyTake.notes(app)));
        } finally {
            film.delete();
            card.delete();
        }
    }

    @Test public void whatIsNotCalledLost() throws IOException {
        lost(5000, false);
        f.delete();
        assertEquals("the person threw it away", 0, EmptyTake.next(app, EmptyTake.notes(app)));
        put(new byte[0]);
        note(NOBODY);
        assertEquals("a note from before says nothing about when", 0, EmptyTake.next(app, EmptyTake.notes(app)));
        put(both(opening, box("moof", new byte[60])));
        lost(5000, false);
        assertEquals("film of it lies in the Library", R.string.record_cut_short, EmptyTake.next(app, EmptyTake.notes(app)));
        put(new byte[0]);
        lost(5000, true);
        assertEquals("its files before this one are there", R.string.record_cut_short, EmptyTake.next(app, EmptyTake.notes(app)));
        put(new byte[0]);
        EmptyTake t = new EmptyTake();
        t.made(app, f, null);
        assertEquals("it is being filmed", 0, EmptyTake.next(app, EmptyTake.notes(app)));
        t.notMissed(app);
        EmptyTake.notes(app).edit().putInt("pid", NOBODY).commit();
        assertEquals("it was watched and not kept", 0, EmptyTake.next(app, EmptyTake.notes(app)));
        put(opening);
        t = new EmptyTake();
        t.made(app, f, null);
        t.ended(app, 300);
        assertTrue(t.removeWhenRead(app, true));
        EmptyTake.notes(app).edit().putInt("pid", NOBODY).commit();
        assertEquals("Stop at once: the recorder has said it", 0, EmptyTake.next(app, EmptyTake.notes(app)));
    }

    /** The recorder gave up on the storage: the note is kept beside the next take's, until the film is whole or it was told. */
    @Test public void givenUpIsNotForgotten() throws Exception {
        byte[] film = both(opening, box("moof", new byte[60]));
        for (String ends : new String[]{"whole", "empty", "thrown away"}) {
            put(new byte[0]);
            com.fadcam.media.FileLine line = new com.fadcam.media.FileLine();
            java.util.concurrent.CountDownLatch slow = new java.util.concurrent.CountDownLatch(1);
            line.then(() -> {
                try {
                    slow.await();
                    if (ends.equals("whole")) put(film);
                } catch (InterruptedException | IOException e) {
                    throw new IllegalStateException(e);
                }
            });
            File second = new File(app.getCacheDir(), "TEST_take_2.mp4");
            com.fadcam.media.FileLine others = new com.fadcam.media.FileLine();
            java.util.concurrent.CountDownLatch filming = new java.util.concurrent.CountDownLatch(1);
            try {
                EmptyTake t = new EmptyTake();
                t.made(app, f, null);
                t.ended(app, 7000);
                assertFalse(t.removeWhenRead(app, true));
                EmptyTake next = new EmptyTake();
                next.made(app, second, null);
                others.then(() -> {       // the next take writes until after the first is judged
                    try {
                        filming.await();
                    } catch (InterruptedException e) {
                        throw new IllegalStateException(e);
                    }
                });
                assertEquals(second.getAbsolutePath(), EmptyTake.notes(app).getString("file", null));
                assertEquals(f.getAbsolutePath(), EmptyTake.late(app).getString("file", null));
                assertEquals(7000, EmptyTake.late(app).getLong("ms", 0));
                if (ends.equals("thrown away")) assertTrue(f.delete());
            } finally {
                slow.countDown();
            }
            assertTrue(line.settle(5000));
            SystemClock.sleep(2500);
            assertFalse("the next take was not writing any more", com.fadcam.media.FileLine.allWritten());
            filming.countDown();
            assertTrue(others.settle(5000));
            assertEquals(ends, !ends.equals("whole") && !ends.equals("thrown away"), EmptyTake.late(app).contains("file"));
            EmptyTake.late(app).edit().putInt("pid", NOBODY).commit();
            assertEquals(ends, ends.equals("empty") ? R.string.record_lost : 0, EmptyTake.next(app, EmptyTake.late(app)));
            assertEquals("once", 0, EmptyTake.next(app, EmptyTake.late(app)));
            EmptyTake.late(app).edit().clear().commit();
        }
    }

    /** Nothing of the take came, and the storage reports no fault: its file goes once it is closed, and that is told, once. */
    @Test public void anEmptyOneGoesLaterAndIsTold() throws Exception {
        put(opening);
        com.fadcam.media.FileLine line = new com.fadcam.media.FileLine();
        java.util.concurrent.CountDownLatch slow = new java.util.concurrent.CountDownLatch(1);
        line.then(() -> {
            try {
                slow.await();
            } catch (InterruptedException e) {
                throw new IllegalStateException(e);
            }
        });
        java.util.concurrent.atomic.AtomicBoolean saved = new java.util.concurrent.atomic.AtomicBoolean();
        try {
            EmptyTake t = new EmptyTake();
            t.made(app, f, null);
            t.ended(app, 7000);
            RecorderSays.saidForTest.clear();
            ClosingFilm closing = new ClosingFilm(app, t);
            assertFalse(t.removeIfEmpty(app));
            closing.closed(true, () -> saved.set(true));
            SystemClock.sleep(1500);
            assertTrue("it went while it was being written", f.exists());
            assertEquals("told too soon", Collections.emptyList(), RecorderSays.saidForTest);
        } finally {
            slow.countDown();
        }
        assertTrue(line.settle(5000));
        SystemClock.sleep(3000);
        assertEquals(Collections.singletonList(R.string.record_stopped_nothing_kept), RecorderSays.saidForTest);
        assertFalse("its empty file stays", f.exists());
        assertFalse("it was called saved", saved.get());
        assertFalse("and it is told again at the next start", EmptyTake.late(app).contains("file"));
    }

    private static final long AT = 1_798_000_320_000L;

    private void lost(long ms, boolean more) {
        NotificationManager m = app.getSystemService(NotificationManager.class);
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            InstrumentationRegistry.getInstrumentation().getUiAutomation().grantRuntimePermission(app.getPackageName(), "android.permission.POST_NOTIFICATIONS");
        }
        m.cancelAll();          // the last round's words must not be read for this one's
        for (int i = 0; i < 40 && m.getActiveNotifications().length > 0; i++) SystemClock.sleep(50);
        note(NOBODY);
        EmptyTake.notes(app).edit().putLong("at", AT).putLong("ms", ms).putBoolean("more", more).commit();
    }

    private String told(int words) {
        for (int i = 0; i < 40; i++) {
            for (StatusBarNotification n : app.getSystemService(NotificationManager.class).getActiveNotifications()) {
                if (n.getId() == words) return String.valueOf(n.getNotification().extras.getCharSequence(Notification.EXTRA_TEXT));
            }
            SystemClock.sleep(100);
        }
        throw new AssertionError("no notification says it");
    }

    private static String shell(String command) throws IOException {
        try (java.io.InputStream in = new android.os.ParcelFileDescriptor.AutoCloseInputStream(
                InstrumentationRegistry.getInstrumentation().getUiAutomation().executeShellCommand(command))) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] b = new byte[1024];
            for (int n = in.read(b); n > 0; n = in.read(b)) out.write(b, 0, n);
            return out.toString();
        }
    }

    private void note(int pid) {
        app.getSharedPreferences("open_take", 0).edit().putString("file", f.getAbsolutePath()).putInt("pid", pid).commit();
    }

    private boolean goes(byte[] what) throws IOException { return goes(what, true); }

    private boolean goes(byte[] what, boolean pictures) throws IOException {
        put(what);
        EmptyTake t = new EmptyTake();
        t.made(app, f, null);
        boolean said = t.removeWhenRead(app, pictures);
        assertEquals("it says what it did", said, !f.exists());
        return said;
    }

    private void put(byte[] what) throws IOException {
        try (FileOutputStream o = new FileOutputStream(f)) { o.write(what); }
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
