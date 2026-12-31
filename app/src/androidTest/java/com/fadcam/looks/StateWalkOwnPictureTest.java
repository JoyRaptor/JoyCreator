package com.fadcam.looks;

import android.app.Activity;
import android.graphics.Bitmap;
import android.view.View;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.SharedPreferencesManager;
import com.fadcam.data.VideoIndexRepository;
import com.fadcam.ui.faditor.model.TextOverlayItem;
import com.fadcam.utils.RecordingStoragePaths;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;

/**
 * STU-w-imagepick: a picture from the person's own Library. A green picture lies there. The strip's "Image": the app's own chooser
 * comes with it, a tap puts it over the film. Add, Add image: a row for the Library leads to the same chooser. Joy Creator's own
 * screen is in front all the while.
 */
@RunWith(AndroidJUnit4.class)
public final class StateWalkOwnPictureTest {
    private static final String PICTURE = "TEST walk leaf";
    private File picture;

    @Before public void things() throws Exception {
        File dir = RecordingStoragePaths.getInternalCategoryDir(Look.app(), RecordingStoragePaths.Category.SHOT, true);
        picture = new File(dir, PICTURE + ".png");
        java.nio.file.Files.copy(StateWalkMaskHand.flat("leaf", StateWalkMaskHand.GREEN).toPath(), picture.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        VideoIndexRepository index = VideoIndexRepository.getInstance(Look.app());
        index.invalidateIndex();
        // FFmpeg's ARM code ends the app on this emulator: the lengths are known beforehand (as FilmSheetTest)
        for (cc.joycreator.takes.TakeFile f : index.getVideos(SharedPreferencesManager.getInstance(Look.app()))) {
            if (index.getCachedDuration(f.uri.toString()) <= 0) index.persistDurationToDb(f.uri.toString(), 3000);
        }
    }

    @After public void tidy() {
        if (picture != null) picture.delete();
        VideoIndexRepository.getInstance(Look.app()).invalidateIndex();
    }

    private static void ours(StateWalkMaskHand h, String when) throws Exception {
        Activity in = null;
        for (int i = 0; i < 12 && in == null; i++) { Look.sleep(500); in = Look.resumed(); }
        h.look.shot(when.replace(' ', '-'));
        if (in == null) {
            Look.back();
            throw new AssertionError(when + ": another app's screen is in front");
        }
    }

    private static int pictures(StateWalkMaskHand h) {
        int n = 0;
        for (TextOverlayItem o : h.project().getTimeline().getTextOverlays()) if (o.isImage()) n++;
        return n;
    }

    /** The Library's picture is tapped in the chooser: it is over the film, seen there, and one Undo takes it away. */
    private static void take(StateWalkMaskHand h, int steps) throws Exception {
        View card = h.look.wantPart(PICTURE, 20_000);
        h.look.shot("the-persons-own");
        h.press(card);
        for (int i = 0; i < 40 && pictures(h) == 0; i++) Look.sleep(500);
        if (pictures(h) != 1) throw new AssertionError("there are " + pictures(h) + " pictures over the film, not one");
        Bitmap seen = h.preview(500, "over-the-film");
        android.graphics.RectF at = StateWalkMaskHand.where(seen, StateWalkMaskHand.GREEN);
        h.look.info("the picture stands at " + at);
        if (at == null || !at.contains(0.5f, 0.5f)) throw new AssertionError("the picture is not seen in the middle of the film: " + at);
        h.look.step("undo-and-redo", () -> {
            h.undoTo(steps);
            if (pictures(h) != 0) throw new AssertionError("Undo left it there");
            h.redoTo(steps + 1);
            if (pictures(h) != 1) throw new AssertionError("Redo did not bring it back");
        });
        h.leaveAndReopen();
        h.look.step("after-reopening", () -> {
            if (StateWalkMaskHand.where(h.preview(500, "reopened"), StateWalkMaskHand.GREEN) == null) throw new AssertionError("the picture is gone");
        });
        h.end();
    }

    @Test public void theStripsImage() throws Exception {
        try (StateWalkMaskHand h = new StateWalkMaskHand("walk-image-strip")) {
            h.open(StateWalkMaskHand.film("own picture strip", 4000));
            h.playhead(0);
            int steps = h.steps();
            h.tool("Image");
            ours(h, "after Image");
            take(h, steps);
        }
    }

    @Test public void addImage() throws Exception {
        try (StateWalkMaskHand h = new StateWalkMaskHand("walk-image-add")) {
            h.open(StateWalkMaskHand.film("own picture add", 4000));
            h.playhead(0);
            int steps = h.steps();
            h.tool("Add");
            h.press(h.look.want("Add image", 6000));
            Look.sleep(1200);
            h.look.shot("ways");
            h.press(h.look.want("Library", 6000));
            ours(h, "after Library");
            take(h, steps);
        }
    }
}