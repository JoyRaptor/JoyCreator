package com.fadcam.ui.faditor.motion.emu;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.view.View;

import androidx.lifecycle.Lifecycle;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.gif.GifEncoder;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.project.ProjectStorage;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.TreeSet;

/** STU-exportretry: the export's second try while the person leaves, comes back or opens Studio anew, and when the export's process ends in it. */
@RunWith(AndroidJUnit4.class)
public class ExportOnceMoreReturnTest extends ExportWalk {
    // ── the mark outlives the process ─────────────────────────────────

    @Test public void theExportProcessEndedInTheSecondTryIsNotTriedAThirdTime() throws Exception {
        export(STOPS_AT, false);
        waitFor(ONCE_MORE, 120);
        int first = exportPid();
        waitUntil("the second try moves on", 60, () -> secondTryProgress() > 0 || count(ERROR) > 0);
        assertEquals("still in the second try", 0, count(ERROR));
        android.os.Process.killProcess(exportPid());
        MotionEmu.log("once-more ended the export's process " + first);
        Intent failed = waitFor(ERROR, 150);   // Android starts it again, it carries on, and the encoder stops
        Thread.sleep(6000);
        assertTrue("another process told it", exportPid() != first);
        assertEquals("ExportEncoderGaveUp", failed.getStringExtra("error_class"));
        assertEquals("no third try", 1, count(ONCE_MORE));
    }

    // ── coming and going in the rest ──────────────────────────────────

    @Test public void leavingAndComingBackInTheRestDoesNotTakeTheDecoders() throws Exception {
        export(STOPS_AT, true);
        waitFor(STARTED, 60);
        madeSmall();
        waitFor(ONCE_MORE, 90);
        waitUntil("the preview lets its players go", 5, () -> !playerThere());
        sc.moveToState(Lifecycle.State.CREATED);
        sc.moveToState(Lifecycle.State.RESUMED);
        if (secondTryProgress() == 0) assertFalse("back in the rest: the preview still rests", playerThere());
        // Play says why nothing plays, and a drag is kept
        String answer = playPressed();
        boolean resting = answer != null;
        MotionEmu.log("once-more back while the preview rests: " + resting);
        if (resting) assertTrue("the words (got: " + answer + ")", answer.contains(WHY));
        main(() -> { timeline().seekToTimelineMs(3000L); return null; });
        waitUntil("the second try moves on", 60, () -> secondTryProgress() > 0);
        waitUntil("the preview is back", 10, this::playerThere);
        Thread.sleep(1500);
        if (resting) assertFalse("it does not play by itself", main(() -> manager().isPlaying()));
        assertEquals("where the drag left it", 3000L, main(() -> timeline().getPlayheadPositionMs()), 120);
        assertEquals("and the picture with it", 3000L, main(() -> manager().getCurrentPosition()), 120);
        waitFor(COMPLETED, 120);
    }

    /** The case above comes back too late for it on most machines: here Play is pressed as soon as the preview has let go. */
    @Test public void playInTheRestSaysWhyNothingPlays() throws Exception {
        export(STOPS_AT, true);
        waitFor(STARTED, 60);
        madeSmall();
        waitFor(ONCE_MORE, 90);
        waitUntil("the preview lets its players go", 5, () -> !playerThere());
        String answer = playPressed();
        assertTrue("Play was pressed in the rest, or this shows nothing", answer != null);
        assertTrue("the words (got: " + answer + ")", answer.contains(WHY));
        shot("play-in-the-rest");
        waitUntil("the preview is back", 60, this::playerThere);
        Thread.sleep(1500);
        assertPausedAtHead();   // the press is not kept for later
        waitFor(COMPLETED, 120);
    }

    private static final String WHY = "The picture is back in a moment";

    /**
     * Presses Play while the preview rests and gives the words of the message that answers, empty for none; null when the
     * preview was back already. In one piece on the main thread: the rest cannot end between the press and the look, and a
     * message that was up before does not count.
     */
    private String playPressed() throws Exception {
        return main(() -> {
            boolean resting = manager().activeVideoPlayer() == null;
            View before = com.fadcam.ui.dialogkit.JoyBanner.showing();
            ed.findViewById(com.fadcam.R.id.btn_play_pause).performClick();
            if (!resting) return null;
            View after = com.fadcam.ui.dialogkit.JoyBanner.showing();
            if (after == null || after == before) return "";
            ArrayList<View> with = new ArrayList<>();
            after.findViewsWithText(with, WHY, View.FIND_VIEWS_WITH_TEXT);
            return with.isEmpty() ? "another message" : ((android.widget.TextView) with.get(0)).getText().toString();
        });
    }

    @Test public void endedWhileTheAppIsInTheBackThePreviewIsThereOnReturn() throws Exception {
        export(STOPS_AT, true);
        waitFor(STARTED, 60);
        madeSmall();
        waitFor(ONCE_MORE, 90);
        sc.moveToState(Lifecycle.State.CREATED);
        waitFor(COMPLETED, 150);
        assertEquals("no failure", 0, count(ERROR));
        sc.moveToState(Lifecycle.State.RESUMED);
        waitUntil("the preview is there", 10, this::playerThere);
        Thread.sleep(1500);
        assertPausedAtHead();
        // and it plays when asked
        main(() -> { ed.findViewById(com.fadcam.R.id.btn_play_pause).performClick(); return null; });
        waitUntil("it plays", 10, () -> main(() -> manager().isPlaying()));
    }

    @Test public void anEditorOpenedInTheSecondTryShowsIt() throws Exception {
        export(STOPS_AT, true);
        waitFor(STARTED, 60);
        madeSmall();
        waitFor(ONCE_MORE, 90);
        sc.close();
        launch();
        waitUntil("the second try moves on", 60, () -> secondTryProgress() > 0);
        int seen = secondTryProgress();
        waitUntil("one more progress reading", 20, () -> secondTryProgress() > seen || count(COMPLETED) > 0);
        assertEquals("still running, or this shows nothing", 0, count(COMPLETED));
        assertEquals("the export screen is up", View.VISIBLE, (int) main(() -> ((View) field(ed, "exportProgressOverlay")).getVisibility()));
        assertEquals("and says which try", "Trying once more…", title());
        shot("opened-in-second-try");
        waitFor(COMPLETED, 120);
    }

    // ── a GIF in the film (STU-giftrack) ──────────────────────────────

    /** Its film is made before the first try; the second one takes the same, and the GIF moves in the exported film. */
    @Test public void aGifsFilmIsNotMadeAgainForTheSecondTry() throws Exception {
        List<int[]> pictures = new ArrayList<>();
        for (int colour : new int[] {0xFFE02020, 0xFF20C040}) {
            int[] px = new int[320 * 180];
            Arrays.fill(px, colour);
            pictures.add(px);
        }
        File gif = new File(app.getCacheDir(), "TEST-once-more.gif");
        Files.write(gif.toPath(), GifEncoder.encode(pictures, Arrays.asList(500, 500), 320, 180, 0));
        Clip asBefore = new Clip(Uri.fromFile(gif), 3_600_000);   // as the app saved one before GIFs became films
        asBefore.setImageClip(true);
        asBefore.setAudioMuted(true);
        asBefore.setOutPointMs(3000);
        sc.close();
        project = new FaditorProject("TEST once more with a GIF");
        project.getTimeline().addClip(new Clip(Uri.fromFile(film), FILM_MS));
        project.getTimeline().addClip(asBefore);
        assertTrue("the project saves", new ProjectStorage(app).save(project));
        launch();

        export(STOPS_AT, true);
        waitFor(ONCE_MORE, 150);
        TreeSet<String> first = gifFilms();
        assertFalse("the first try made the GIF's film", first.isEmpty());
        File made = new File(String.valueOf(waitFor(COMPLETED, 200).getStringExtra("output_path")));
        MotionEmu.log("once-more gif films " + first + ", then " + gifFilms());
        assertEquals("the second try made none", first, gifFilms());
        assertEquals("one second try", 1, count(ONCE_MORE));
        assertEquals("nothing failed", 0, count(ERROR));
        assertEquals("the whole film", FILM_MS + 3000, lengthOf(made), 400);
        int red = middle(made, FILM_MS + 1250), green = middle(made, FILM_MS + 1750);
        assertTrue("the GIF moves in it: #" + Integer.toHexString(red) + " #" + Integer.toHexString(green),
                Color.red(red) > 150 && Color.green(red) < 100 && Color.green(green) > 130 && Color.red(green) < 100);
        //noinspection ResultOfMethodCallIgnored
        made.delete();
    }

    /** The films made of GIFs, each with the moment it was written. */
    private TreeSet<String> gifFilms() {
        TreeSet<String> all = new TreeSet<>();
        File[] there = new File(app.getCacheDir(), "gif_films").listFiles((d, n) -> n.endsWith(".mp4"));
        if (there != null) for (File f : there) all.add(f.getName() + " " + f.lastModified());
        return all;
    }

    private static int middle(File film, long ms) throws Exception {
        MediaMetadataRetriever r = new MediaMetadataRetriever();
        try {
            r.setDataSource(film.getPath());
            Bitmap b = r.getFrameAtTime(ms * 1000, MediaMetadataRetriever.OPTION_CLOSEST);
            assertTrue("a picture at " + ms, b != null);
            return b.getPixel(b.getWidth() / 2, b.getHeight() / 2);
        } finally {
            r.release();
        }
    }
}
