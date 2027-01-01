package com.fadcam.ui.faditor.motion.emu;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.content.Intent;
import android.net.Uri;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import cc.joycreator.avatar.emu.HolesForWalks;

import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.project.ProjectStorage;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * STU-exportretry with STU-exportholes: a film whose recorder lost 1.7 s of its sound in ten places, and an encoder that stops once.
 * In the film of the second try every click is where it is in the same export of the whole film without the fault, to the end: the
 * holes are filled, and none twice. Nothing half made is left behind.
 */
@RunWith(AndroidJUnit4.class)
public class ExportOnceMoreHolesTest extends ExportWalk {
    private static final long END = HolesForWalks.SECONDS * 1000L;

    /** Sound and pictures are written together: the first try breaks off with some of the holes filled. */
    @Test public void inOnePiece() throws Exception {
        File[] films = HolesForWalks.films();
        long[][] whole = {{0, END}};
        File right = exported("without holes, no fault", films[0], whole, 0, null, 0);
        File made = exported("holes, stopped once", films[1], whole, HolesForWalks.SECONDS * HolesForWalks.FPS * 2 / 3, null, 1);
        compare("one piece", right, made);
    }

    /** A long film's way: the sound is a file of its own, made in the first try; the last part stops alone, and the film begins again. */
    @Test public void inParts() throws Exception {
        org.junit.Assume.assumeFalse("SKIPPED: the parts are joined by our FFmpeg, an ARM library that does not run translated",
                android.os.Build.SUPPORTED_ABIS[0].startsWith("x86"));
        File[] films = HolesForWalks.films();
        long[][] three = {{0, 6500}, {6500, 13_000}, {13_000, END}};
        File right = exported("without holes, no fault, in parts", films[0], three, 0, "", 0);
        File made = exported("holes, in parts, the last stopped alone", films[1], three, 10, "0:1,2:1@20", 1);
        compare("in parts", right, made);
    }

    /** @param parts null = in one piece; else which parts stop ("" = none) */
    private File exported(String what, File of, long[][] cuts, int stopsAt, String parts, int onceMore) throws Exception {
        sc.close();
        project = new FaditorProject("TEST once more holes");
        for (long[] q : cuts) {
            Clip c = new Clip(Uri.fromFile(of), END);
            c.setOutPointMs(q[1]);
            c.setInPointMs(q[0]);
            project.getTimeline().addClip(c);
        }
        assertTrue("the project saves", new ProjectStorage(app).save(project));
        launch();
        TreeSet<String> before = halfMade();
        synchronized (told) { told.clear(); }
        Intent door = new Intent().setClassName(app, "com.fadcam.ui.faditor.export.ExportDebugActivity")
                .putExtra("project_id", project.getId()).putExtra("keep_awake", false);
        if (stopsAt > 0) door.putExtra("encoder_fails", stopsAt);
        if (stopsAt > 0 && parts == null) door.putExtra("encoder_fails_once", true);
        if (parts != null) door.putExtra("part_ms", 6000L);
        if (parts != null && !parts.isEmpty()) door.putExtra("encoder_fails_parts", parts);
        main(() -> { ed.startActivity(door); return null; });
        Intent done = waitFor(COMPLETED, 300);
        assertEquals(what + ": how often the film began again", onceMore, count(ONCE_MORE));
        File made = onDisk(String.valueOf(done.getStringExtra("output_path")));
        assertTrue(what + ": the film is there: " + made, made.length() > 0);
        Thread.sleep(3000);   // the clearing up after "done"
        TreeSet<String> left = halfMade();
        left.removeAll(before);
        assertEquals(what + ": half made files left behind", new TreeSet<String>(), left);
        return made;
    }

    /** On a phone with a chosen Joy Creator folder the film is a document there: taken over into the app's own folder, and out of the person's. */
    private File onDisk(String at) throws Exception {
        if (!at.startsWith("content://")) return new File(at);
        File own = new File(app.getFilesDir(), "TEST_holes_once_more_made_" + System.nanoTime() + ".mp4");
        try (java.io.InputStream in = app.getContentResolver().openInputStream(Uri.parse(at))) {
            java.nio.file.Files.copy(in, own.toPath());
        } finally {
            android.provider.DocumentsContract.deleteDocument(app.getContentResolver(), Uri.parse(at));
        }
        return own;
    }

    /** Everything in the app's own folders that is a sound or a film in the making. */
    private TreeSet<String> halfMade() {
        TreeSet<String> all = new TreeSet<>();
        for (File d : new File[]{app.getCacheDir(), app.getFilesDir(), app.getExternalFilesDir(null), app.getExternalCacheDir()}) walk(d, all, 0);
        return all;
    }

    private static void walk(File d, TreeSet<String> all, int depth) {
        File[] in = d == null || depth > 6 ? null : d.listFiles();
        if (in == null) return;
        for (File f : in) {
            if (f.isDirectory()) walk(f, all, depth + 1);
            else if (f.getName().matches(".*(\\.exporting|\\.writing\\.mp4|\\.tmp|\\.part|\\.pcm|\\.f32le|\\.wav)")) all.add(f.getPath());
        }
    }

    private static void compare(String what, File right, File made) throws Exception {
        TreeMap<Integer, Double> should = HolesForWalks.clicks(right), is = HolesForWalks.clicks(made);
        StringBuilder all = new StringBuilder();
        double worst = 0;
        for (Map.Entry<Integer, Double> e : should.entrySet()) {
            Double at = is.get(e.getKey());
            if (at == null) continue;
            worst = Math.max(worst, Math.abs(at - e.getValue()));
            all.append(String.format(Locale.US, " %d:%+.0f", e.getKey(), at - e.getValue()));
        }
        MotionEmu.log("once-more holes, " + what + ": " + is.size() + " of " + should.size() + " clicks, off by (ms)" + all + "; " + lengthOf(made) + " ms long, without holes " + lengthOf(right));
        assertEquals(what + ": every click is in the film without holes", HolesForWalks.SECONDS - 1, should.size());
        assertEquals(what + ": every click is there", should.keySet(), is.keySet());
        assertTrue(what + ": a click is off by " + worst + " ms", worst <= HolesForWalks.MAY);
        assertEquals(what + ": as long as the film without holes", lengthOf(right), lengthOf(made), 150);
        //noinspection ResultOfMethodCallIgnored
        right.delete();
        //noinspection ResultOfMethodCallIgnored
        made.delete();
    }
}
