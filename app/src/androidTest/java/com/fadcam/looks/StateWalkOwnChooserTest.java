package com.fadcam.looks;

import android.app.Activity;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.net.Uri;
import android.os.Build;
import android.provider.MediaStore;
import android.view.View;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.SharedPreferencesManager;
import com.fadcam.data.VideoIndexRepository;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.Timeline;
import com.fadcam.utils.RecordingStoragePaths;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.io.OutputStream;

/**
 * STU-w-overlayadd: a film for on top, and the media browser, without a screen of Android's. A film lies among the phone's own
 * films (made by {@link StateWalkFilmMaker}) and a picture among the person's. Add, Video overlay, "Browse device": the app's own
 * chooser comes, the film is tapped and lies over the film. The pin at the top, "Media browser": the person's own things come, the
 * picture is tapped and is in the film. Joy Creator's own screen is in front all the while.
 */
@RunWith(AndroidJUnit4.class)
public final class StateWalkOwnChooserTest {
    private static final String FILM = "TEST walk overlay", PICTURE = "TEST walk leaf";
    private Uri film;
    private File picture;

    @Before public void things() throws Exception {
        String pkg = Look.app().getPackageName();
        for (String p : Build.VERSION.SDK_INT >= 33 ? new String[] {"READ_MEDIA_VIDEO"} : new String[] {"READ_EXTERNAL_STORAGE"}) {
            Look.ins().getUiAutomation().grantRuntimePermission(pkg, "android.permission." + p);
        }
        File made = new File(Look.app().getCacheDir(), "TEST-walk-overlay.mp4");
        StateWalkFilmMaker.make(made, 30, 90, false);
        ContentResolver all = Look.app().getContentResolver();
        ContentValues v = new ContentValues();
        v.put(MediaStore.Video.Media.DISPLAY_NAME, FILM + ".mp4");
        v.put(MediaStore.Video.Media.MIME_TYPE, "video/mp4");
        v.put(MediaStore.Video.Media.RELATIVE_PATH, "Movies/JoyCreatorTest");
        v.put(MediaStore.Video.Media.IS_PENDING, 1);
        film = all.insert(MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), v);
        try (InputStream in = new FileInputStream(made); OutputStream out = all.openOutputStream(film)) {
            byte[] b = new byte[65536];
            for (int n; (n = in.read(b)) > 0; ) out.write(b, 0, n);
        }
        v.clear();
        v.put(MediaStore.Video.Media.IS_PENDING, 0);
        all.update(film, v, null, null);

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
        if (film != null) Look.app().getContentResolver().delete(film, null, null);
        if (picture != null) picture.delete();
        VideoIndexRepository.getInstance(Look.app()).invalidateIndex();
    }

    /** Whose screen the person looks at; Android's are not ours, so then no screen of ours is in front. */
    private static void ours(StateWalkMaskHand h, String when) throws Exception {
        Activity in = null;
        for (int i = 0; i < 12 && in == null; i++) { Look.sleep(500); in = Look.resumed(); }
        h.look.shot(when.replace(' ', '-'));
        if (in == null) {
            Look.back();
            throw new AssertionError(when + ": another app's screen is in front");
        }
        h.look.info(when + ": " + in.getClass().getSimpleName() + " is in front");
    }

    private static int overlays(StateWalkMaskHand h) { return h.project().getTimeline().getOverlayClips().size(); }

    @Test public void aFilmForOnTop() throws Exception {
        try (StateWalkMaskHand h = new StateWalkMaskHand("walk-overlay-chooser")) {
            h.open(StateWalkMaskHand.film("own chooser overlay", 4000));
            h.playhead(500);
            int steps = h.steps();
            h.tool("Add");
            h.press(h.look.want("Video overlay", 6000));
            ours(h, "after Video overlay");
            h.press(h.look.want("Browse device", 10_000));
            ours(h, "after Browse device");
            h.press(h.look.wantPart(FILM, 15_000));
            h.look.shot("chosen");
            h.look.tap(Look.resumed().findViewById(R.id.file_pick_add));
            for (int i = 0; i < 60 && overlays(h) == 0; i++) Look.sleep(500);
            Look.sleep(3000);
            h.look.shot("on-top");
            if (overlays(h) != 1) throw new AssertionError("there are " + overlays(h) + " films on top, not one");
            Clip on = h.project().getTimeline().getOverlayClips().get(0);
            h.look.info("the film on top starts at " + on.getOverlayStartMs() + " and is " + on.getTrimmedDurationMs() + " ms long");
            if (Math.abs(on.getTrimmedDurationMs() - 3000) > 150) throw new AssertionError("it is " + on.getTrimmedDurationMs() + " ms long, not 3000");
            h.look.step("undo-and-redo", () -> {
                h.letGo();
                h.undoTo(steps);
                if (overlays(h) != 0) throw new AssertionError("Undo left it there");
                h.redoTo(steps + 1);
                if (overlays(h) != 1) throw new AssertionError("Redo did not bring it back");
            });
            h.end();
        }
    }

    @Test public void theMediaBrowser() throws Exception {
        try (StateWalkMaskHand h = new StateWalkMaskHand("walk-media-browser")) {
            h.open(StateWalkMaskHand.film("own chooser browser", 4000));
            h.playhead(0);
            Timeline t = h.project().getTimeline();
            int had = t.getClipCount();
            h.look.tap(h.a.findViewById(R.id.btn_asset_browser));
            ours(h, "after Media browser");
            View card = h.look.wantPart(PICTURE, 20_000);
            h.look.shot("the-persons-own");
            h.press(card);
            for (int i = 0; i < 40 && t.getClipCount() == had; i++) Look.sleep(500);
            Look.sleep(2000);
            h.look.shot("in-the-film");
            if (t.getClipCount() != had + 1) throw new AssertionError("the film has " + t.getClipCount() + " clips, it had " + had);
            boolean there = false;
            for (int i = 0; i < t.getClipCount(); i++) there |= t.getClip(i).isImageClip() && !t.getClip(i).getSourceUri().toString().contains("TEST-walk-blue");
            if (!there) throw new AssertionError("the picture is not in the film");
            h.end();
        }
    }
}