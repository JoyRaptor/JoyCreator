package com.fadcam.services;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.SystemClock;
import android.util.Log;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.fadrec.services.ScreenRecordingService;
import com.fadcam.media.FileLine;
import com.fadcam.media.FragmentFileWriter;
import com.fadcam.media.SoundFeed;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

/**
 * CAP-soundafterhole: after Stop the film is kept open while silence is put into a long hole, for seconds when the phone is busy.
 * Within them Android may end the app, and the storage may be full. What is in the file at that moment is all a person then has: it
 * must go to the last picture. A kill is stood in for by a copy of the file as it is then (as in {@link StillScreenTake}).
 */
@RunWith(AndroidJUnit4.class)
public class SoundFillTest extends SoundHoleTake {
    /** So much of the end may be missing in seconds: the emulator films a few pictures a second. */
    private static final double MOST_GONE = 0.8;
    private volatile boolean slow;
    private final List<File> copies = new ArrayList<>();

    @After public void fast() {
        slow = false;
        for (File f : copies) f.delete();
    }

    @Test public void killedCameraOld() throws Exception { filling(true, true, false); }

    @Test public void killedCameraOurs() throws Exception { filling(true, false, false); }

    @Test public void killedScreenOld() throws Exception { filling(false, true, false); }

    @Test public void killedScreenOurs() throws Exception { filling(false, false, false); }

    @Test public void fullCameraOld() throws Exception { filling(true, true, true); }

    @Test public void fullCameraOurs() throws Exception { filling(true, false, true); }

    @Test public void fullScreenOld() throws Exception { filling(false, true, true); }

    @Test public void fullScreenOurs() throws Exception { filling(false, false, true); }

    private void filling(boolean camera, boolean old, boolean full) throws Exception {
        String what = (camera ? "camera, " : "screen, ") + (old ? "old" : "ours") + (full ? ", storage full: " : ", killed: ");
        t.rig.recorder.want(old);
        t.go(camera, true);
        t.filming();
        SystemClock.sleep(3000);
        listensAlong(camera, old);
        Object film = TakeTrouble.film(camera);
        SoundFeed feed = WebcamClosedTest.find(SoundFeed.class, film, 4);
        FragmentFileWriter file = WebcamClosedTest.find(FragmentFileWriter.class, film, 4);
        assertNotNull("the take's sound", feed);
        assertNotNull("the take's writer", file);
        assertTrue("the sound's thread was never held", t.until(20, began::get));
        assertTrue("the sound's thread stands for ever", t.until(30, () -> {
            if (!camera) move();
            return stood.get();
        }));
        takesLittle();
        if (!camera) move();
        long stop = SystemClock.elapsedRealtime();
        t.go(camera, false);
        SystemClock.sleep(2500);
        assertTrue("the silence was in already, so this shows nothing", feed.closing());
        File copy = copy(t.rig.take());
        String told = told(copy);
        if (full) WebcamClosedTest.breaks(file);
        slow = false;
        assertTrue("the film is not closed", t.until(40, () -> FileLine.allWritten() && !feed.closing()
                && !(camera ? films() : t.rig.prefs.isScreenRecordingInProgress())));
        SystemClock.sleep(3000);
        TakeTrouble.Piece then = read(copy), all = t.kept().get(0);
        Log.i(TAG, what + "2.5 s after Stop " + then + "; in the end " + all + ", " + TakeTrouble.pictures(film) + " pictures made, at the next start: " + told + ", said " + t.rig.heard());
        assertEquals("LOST: a take that was killed then is not told of", "cut short", told);
        if (full) {
            assertTrue("not told that the storage is full: " + t.rig.heard(), t.heard("record_stopped_write_problem"));
            assertEquals("what was written before is gone: " + all + ", and was " + then, then.pictures, all.pictures, 1);
            double each = (then.pictureTo - then.pictureFrom) / Math.max(1, then.pictures - 1), gone = (TakeTrouble.pictures(film) - all.pictures) * each;
            assertTrue("LOST: the last " + gone + " s of pictures: " + all, gone <= MOST_GONE);
        } else {
            assertTrue("LOST: the last " + (all.pictureTo - then.pictureTo) + " s of pictures: " + then + ", and there were " + all, all.pictureTo - then.pictureTo <= MOST_GONE);
        }
    }

    /** The webcam's film is closed after the screen's: a kill between the two. */
    @Test public void betweenTheTwoOld() throws Exception { between(true); }

    @Test public void betweenTheTwoOurs() throws Exception { between(false); }

    private void between(boolean old) throws Exception {
        webcam();
        t.rig.recorder.want(old);
        t.go(false, true);
        t.filming();
        assertTrue("not two films", t.until(20, () -> t.rig.fresh().size() == 2));
        SystemClock.sleep(8000);
        Object work = TakeTrouble.field(TakeTrouble.service(ScreenRecordingService.class), "work");
        Object webcam = old ? TakeTrouble.field(work, "webcamPipeline") : TakeTrouble.field(TakeTrouble.field(work, "webcam"), "film");
        FileLine line = WebcamClosedTest.find(FileLine.class, webcam, 4);
        move();
        line.then(() -> SystemClock.sleep(8000));       // a card that is slow with the webcam's film
        t.go(false, false);
        SystemClock.sleep(4000);
        assertTrue("both were closed already, so this shows nothing", !FileLine.allWritten());
        List<File> then = new ArrayList<>();
        for (File f : t.rig.fresh()) then.add(copy(f));
        SharedPreferences late = EmptyTake.late(t.rig.app), note = EmptyTake.notes(t.rig.app);
        String notes = "note " + note.getAll().keySet() + ", late " + late.getAll().keySet();
        assertTrue("the films are not closed", t.until(40, () -> FileLine.allWritten() && !t.rig.prefs.isScreenRecordingInProgress()));
        SystemClock.sleep(3000);
        List<TakeTrouble.Piece> all = t.kept();
        StringBuilder gone = new StringBuilder();
        for (File f : then) {
            TakeTrouble.Piece was = read(f);
            for (TakeTrouble.Piece p : all) {
                if (!f.getName().equals("TEST_" + p.name)) continue;
                Log.i(TAG, (old ? "old" : "ours") + ", between the two: " + was + "; in the end " + p + "; " + notes);
                // the webcam's last piece waits for the card: a piece is two to three seconds
                double most = p.name.contains("webcam") ? 4 : MOST_GONE;
                if (was.pictures == 0 || p.pictureTo - was.pictureTo > most) gone.append(was).append(", and there was ").append(p).append("; ");
            }
        }
        assertEquals("films: " + all, 2, then.size());
        assertEquals("LOST by a kill between the two", "", gone.toString());
    }

    /** The sound's encoder takes a little now and then. */
    private void takesLittle() {
        slow = true;
        new Thread(() -> {
            while (slow) {
                SoundFeed.busyForTest = true;
                SystemClock.sleep(400);
                SoundFeed.busyForTest = false;
                SystemClock.sleep(12);
            }
            SoundFeed.busyForTest = false;
        }, "slow-sound").start();
    }

    private File copy(File f) throws Exception {
        File c = new File(t.rig.app.getCacheDir(), "TEST_" + f.getName());
        c.delete();
        copies.add(c);
        Files.copy(f.toPath(), c.toPath());
        return c;
    }

    private static TakeTrouble.Piece read(File f) {
        return TakeTrouble.read(f.getName(), f.length(), x -> x.setDataSource(f.getAbsolutePath()));
    }

    /** What the next start of the app would say of the take whose file is left like that. */
    private String told(File copy) {
        SharedPreferences now = EmptyTake.notes(t.rig.app);
        if (now.getString("file", null) == null) return "nothing";
        SharedPreferences as = t.rig.app.getSharedPreferences("TEST_open_take", Context.MODE_PRIVATE);
        as.edit().clear().putString("file", copy.getAbsolutePath()).putInt("pid", Integer.MAX_VALUE).putLong("at", now.getLong("at", 0))
                .putLong("ms", now.getLong("ms", 0)).putBoolean("more", now.getBoolean("more", false)).commit();
        int words = EmptyTake.next(t.rig.app, as);
        as.edit().clear().commit();
        return words == R.string.record_cut_short ? "cut short" : words == R.string.record_lost ? "lost" : "nothing";
    }
}
