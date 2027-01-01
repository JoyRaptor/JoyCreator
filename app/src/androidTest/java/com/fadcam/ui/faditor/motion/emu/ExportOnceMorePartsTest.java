package com.fadcam.ui.faditor.motion.emu;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.content.Intent;
import android.net.Uri;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.project.ProjectStorage;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

/** STU-exportretry: a long film's parts, made two at a time, when the video encoder stops in one. No part is made more than twice. */
@RunWith(AndroidJUnit4.class)
public class ExportOnceMorePartsTest extends ExportWalk {
    // ── a long film's parts ───────────────────────────────────────────

    /** Its part has a second try of its own; the whole film does not begin again for it. */
    @Test public void aPartThatAlwaysStopsIsTriedTwiceAndTold() throws Exception {
        threeParts();
        String since = now();
        exportParts("0:9");
        Intent failed = waitFor(ERROR, 180);
        Thread.sleep(6000);
        assertEquals("tries of the part", 2, stopsOfPart(0, since));
        assertEquals("the film does not begin again", 0, count(ONCE_MORE));
        assertEquals("told once", 1, count(ERROR));
        assertEquals("ExportEncoderGaveUp", failed.getStringExtra("error_class"));
        String shown = failureWords();
        assertTrue("its words (got: " + shown + ")", shown.contains("The phone stopped twice while making this film"));
        assertTrue("Retry is offered (got: " + shown + ")", ExportSnapshotFailTest.hasLine(shown, "Retry"));
    }

    /**
     * The part's own second try is only for a part that stops while other work runs. After one part used it, the parts go
     * one at a time, and with the sound done the last one stops alone, tried once: then the film begins again, its finished
     * parts are kept, and that part has the one try left.
     */
    @Test public void aPartThatStopsAloneHasItsSecondTryInTheFilmsSecondTry() throws Exception {
        threeParts();
        String since = now();
        exportParts("0:1,2:9@80");   // the last part stops after the first one did
        Intent failed = waitFor(ERROR, 300);
        Thread.sleep(6000);
        assertEquals("the first part", 1, stopsOfPart(0, since));
        assertEquals("the last part: twice is the most", 2, stopsOfPart(2, since));
        assertTrue("the film begins again at most once", count(ONCE_MORE) <= 1);
        MotionEmu.log("once-more parts: the film began again " + count(ONCE_MORE) + " time(s)");
        assertEquals("told once", 1, count(ERROR));
        assertEquals("ExportEncoderGaveUp", failed.getStringExtra("error_class"));
        assertEquals("this case is for the road outside the part's own second try", 1, count(ONCE_MORE));
    }

    /**
     * The first part stops while the last one is made, and waits for its own second try. Then the last one stops alone: the
     * film begins again, and there BOTH have one try left. The last is made now; the first stops again, and that is the end.
     */
    @Test public void aPartThatWaitedForItsSecondTryIsNotMadeAThirdTime() throws Exception {
        threeParts();
        String since = now();
        exportParts("0:9,2:1@80");
        Intent failed = waitFor(ERROR, 300);
        Thread.sleep(6000);
        assertEquals("the parts that stopped, in this order", "0 2 0", stops(since));
        assertEquals("the film begins again once", 1, count(ONCE_MORE));
        assertEquals("told once", 1, count(ERROR));
        assertEquals("ExportEncoderGaveUp", failed.getStringExtra("error_class"));
    }

    private void threeParts() throws Exception {
        sc.close();
        project = new FaditorProject("TEST once more in parts");
        for (int i = 0; i < 3; i++) project.getTimeline().addClip(new Clip(Uri.fromFile(film), FILM_MS));
        assertTrue("the project saves", new ProjectStorage(app).save(project));
        launch();
    }

    private void exportParts(String which) throws Exception {
        synchronized (told) { told.clear(); }
        Intent door = new Intent().setClassName(app, "com.fadcam.ui.faditor.export.ExportDebugActivity")
                .putExtra("project_id", project.getId()).putExtra("keep_awake", false)
                .putExtra("encoder_fails", STOPS_AT).putExtra("encoder_fails_parts", which).putExtra("part_ms", FILM_MS);
        main(() -> { ed.startActivity(door); return null; });
    }

    private static String now() { return new java.text.SimpleDateFormat("MM-dd HH:mm:ss.SSS", java.util.Locale.US).format(new java.util.Date()); }

    /** How often an encoder stopped in this part. */
    private static int stopsOfPart(int part, String since) throws Exception {
        int n = 0;
        for (String p : stops(since).split(" ")) if (p.equals(String.valueOf(part))) n++;
        return n;
    }

    /** The parts an encoder stopped in, one after the other, from the app's own log. */
    private static String stops(String since) throws Exception {
        Process p = new ProcessBuilder("logcat", "-d", "-v", "time", "-T", since, "-s", "StoppingEncoder").redirectErrorStream(true).start();
        StringBuilder all = new StringBuilder();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8))) {
            for (String l; (l = r.readLine()) != null; ) {
                int at = l.contains("stops at picture") ? l.lastIndexOf(" of part ") : -1;
                if (at >= 0) all.append(all.length() == 0 ? "" : " ").append(l.substring(at + 9).trim());
            }
        }
        MotionEmu.log("once-more parts that stopped: " + all);
        return all.toString();
    }
}
