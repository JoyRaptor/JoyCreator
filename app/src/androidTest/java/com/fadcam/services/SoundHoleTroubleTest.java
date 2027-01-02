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
import com.fadcam.media.FileLine;
import com.fadcam.media.FragmentFileWriter;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

/**
 * CAP-soundafterhole: a second trouble while the sound stands still. Android ends the app in the middle of the hole, and again just
 * after Stop; the storage is full in the middle of it, or just after Stop. What is in the file then is all a person has: whole, with
 * sound to its end, but for the piece that was being made; and they are told. A kill is stood in for by a copy of the file as it is
 * then (as in {@link StillScreenTake}).
 */
@RunWith(AndroidJUnit4.class)
public class SoundHoleTroubleTest extends SoundHoleTake {
    /** A piece is two seconds and a little more; on the emulator a screen's pictures are up to two seconds apart, and that is added. */
    private static final double ONE_PIECE = 4;
    private final List<File> copies = new ArrayList<>();

    @After public void clean() { for (File f : copies) f.delete(); }

    @Test public void fullInItCameraOld() throws Exception { trouble(true, true, true); }

    @Test public void fullInItCameraOurs() throws Exception { trouble(true, false, true); }

    @Test public void fullInItScreenOld() throws Exception { trouble(false, true, true); }

    @Test public void fullInItScreenOurs() throws Exception { trouble(false, false, true); }

    @Test public void afterStopCameraOld() throws Exception { trouble(true, true, false); }

    @Test public void afterStopCameraOurs() throws Exception { trouble(true, false, false); }

    @Test public void afterStopScreenOld() throws Exception { trouble(false, true, false); }

    @Test public void afterStopScreenOurs() throws Exception { trouble(false, false, false); }

    private void trouble(boolean camera, boolean old, boolean inIt) throws Exception {
        String what = (camera ? "camera, " : "screen, ") + (old ? "old" : "ours") + (inIt ? ", storage full in the hole: " : ", storage full after Stop: ");
        t.rig.recorder.want(old);
        t.go(camera, true);
        t.filming();
        if (!camera) move();
        SystemClock.sleep(3000);
        holdMs = 18_000;
        listensAlong(camera, old);
        Object film = TakeTrouble.film(camera);
        assertTrue("the sound's thread was never held", t.until(20, began::get));
        for (int i = 0; i < 3; i++) {
            if (!camera) move();
            SystemClock.sleep(camera ? 3000 : 500);
        }
        FragmentFileWriter file = WebcamClosedTest.find(FragmentFileWriter.class, film, 4);
        assertNotNull("the take's writer", file);
        whole(what + "killed in the hole", film);
        TakeTrouble.Piece before = read(copies.get(copies.size() - 1));
        if (inIt) {
            WebcamClosedTest.breaks(file);
            // With room left and a real film behind it the take goes on in a new file; else it stops.
            assertTrue("not told that the file takes no more: " + t.rig.heard(), t.until(10, () -> {
                if (!camera) move();
                return t.heard("record_stopped_write_problem") || t.heard("record_new_file");
            }));
        }
        assertTrue("the sound came back too early, so this shows nothing", !stood.get());
        boolean goesOn = t.heard("record_new_file");
        if (goesOn) {
            assertTrue("no new file", t.until(40, () -> stood.get() && t.rig.fresh().size() > 1));
            SystemClock.sleep(4000);
        }
        if (camera ? t.rig.prefs.isRecordingInProgress() : t.rig.prefs.isScreenRecordingInProgress()) t.go(camera, false);
        if (!inIt) {
            SystemClock.sleep(!camera && old ? 200 : 1500);     // the old screen recorder has closed its film after half a second
            if (FileLine.allWritten() && !(camera ? films() : t.rig.prefs.isScreenRecordingInProgress())) Log.i(TAG, what + "it was closed already");
            else whole(what + "killed just after Stop", film);
            before = read(copies.get(copies.size() - 1));
            WebcamClosedTest.breaks(file);
        }
        ended(camera);
        assertTrue("the sound's thread stands for ever", t.until(30, stood::get));
        assertTrue("the film is not closed", t.until(40, () -> FileLine.allWritten() && !(camera && films())));
        SystemClock.sleep(3000);
        String first = copies.get(0).getName().substring("TEST_0_".length());
        TakeTrouble.Piece all = null;
        for (TakeTrouble.Piece p : t.kept()) if (p.name.equals(first)) all = p;
        assertNotNull("LOST: " + first, all);
        Log.i(TAG, what + all + ", " + inThem() + ", was " + before + ", " + TakeTrouble.pictures(film) + " pictures made, said " + t.rig.heard());
        assertTrue("LOST: what was written before: " + all + ", was " + before, all.pictures >= before.pictures && all.soundTo > all.pictureTo - 1.6 - all.pictureHole);
        assertTrue("not told that the storage is full: " + t.rig.heard() + "; " + all, goesOn || t.heard("record_stopped_write_problem"));
    }

    /** What a kill would leave now. */
    private void whole(String what, Object film) throws Exception {
        File f = t.rig.take(), copy = new File(t.rig.app.getCacheDir(), "TEST_" + copies.size() + "_" + f.getName());
        copy.delete();
        copies.add(copy);
        Files.copy(f.toPath(), copy.toPath());
        long made = TakeTrouble.pictures(film);
        TakeTrouble.Piece p = read(copy);
        SoundInFile in = SoundInFile.read(copy);
        String told = told(copy);
        Log.i(TAG, what + ": " + p + ", " + in + ", " + made + " pictures made, at the next start: " + told);
        assertTrue("LOST: " + what + ": " + p, p.pictures > 1);
        double each = (p.pictureTo - p.pictureFrom) / (p.pictures - 1), gone = (made - p.pictures) * each;
        assertTrue("LOST: " + what + ", the last " + gone + " s of pictures: " + p, gone <= ONE_PIECE + p.pictureHole);
        assertEquals("a piece of the file is without sound, " + what + ": " + in, 0, in.silentPieces);
        assertTrue("LOST: " + what + ", the sound ends before the pictures: " + p, p.soundTo > p.pictureTo - 1.6 - p.pictureHole);
        assertEquals("not told of it at the next start, " + what, "cut short", told);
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
