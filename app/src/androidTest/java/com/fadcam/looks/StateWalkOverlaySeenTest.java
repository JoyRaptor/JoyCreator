package com.fadcam.looks;

import android.app.Activity;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Build;
import android.os.SystemClock;
import android.provider.MediaStore;

import androidx.media3.common.Player;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.SharedPreferencesManager;
import com.fadcam.data.VideoIndexRepository;
import com.fadcam.utils.RecordingStoragePaths;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * STU-overlayblink: a film put over a blue film by finger, through the app's own chooser, is seen in the preview from the moment its
 * player has a picture, and stays seen; the same after Undo and Redo. It stood on the timeline while the preview showed only the
 * blue film for seconds, and then came back. The preview is looked at again and again for {@link #WATCH} ms; what it shows at the
 * end, settled, is what every look before must show.
 */
@RunWith(AndroidJUnit4.class)
public final class StateWalkOverlaySeenTest {
    private static final String FILM = "TEST walk overlay";
    private static final long WATCH = 14_000;
    /** From the player's first picture to the screen, on a slow emulator. */
    private static final long GRACE = 1000;
    private Uri film;

    @Before public void aFilmAmongThePhonesOwn() throws Exception {
        Look.ins().getUiAutomation().grantRuntimePermission(Look.app().getPackageName(),
                "android.permission." + (Build.VERSION.SDK_INT >= 33 ? "READ_MEDIA_VIDEO" : "READ_EXTERNAL_STORAGE"));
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

        RecordingStoragePaths.getInternalCategoryDir(Look.app(), RecordingStoragePaths.Category.SHOT, true);
        VideoIndexRepository index = VideoIndexRepository.getInstance(Look.app());
        index.invalidateIndex();
        // FFmpeg's ARM code ends the app on this emulator: the lengths are known beforehand (as FilmSheetTest)
        for (cc.joycreator.takes.TakeFile f : index.getVideos(SharedPreferencesManager.getInstance(Look.app()))) {
            if (index.getCachedDuration(f.uri.toString()) <= 0) index.persistDurationToDb(f.uri.toString(), 3000);
        }
    }

    @After public void tidy() {
        if (film != null) Look.app().getContentResolver().delete(film, null, null);
        VideoIndexRepository.getInstance(Look.app()).invalidateIndex();
    }

    /** The film's row in our chooser, then Add; the rows may still be filling in when its name first shows. */
    private static void chooseTheFilm(StateWalkMaskHand h) throws Exception {
        h.look.wantPart(FILM, 15_000);
        Look.sleep(2000);
        h.press(h.look.wantPart(FILM, 5000));
        Look.sleep(1000);
        h.look.shot("chosen");
        h.look.tap(Look.resumed().findViewById(R.id.file_pick_add));
    }

    private static int overlays(StateWalkMaskHand h) { return h.project().getTimeline().getOverlayClips().size(); }

    @Test public void aFilmOnTopIsSeenAndStaysSeen() throws Exception {
        try (StateWalkMaskHand h = new StateWalkMaskHand("walk-overlay-seen")) {
            h.open(StateWalkMaskHand.film("overlay seen", 4000));
            Bitmap under = h.preview(500, "under");
            int steps = h.steps();
            h.tool("Add");
            h.press(h.look.want("Video overlay", 6000));
            h.press(h.look.want("Browse device", 15_000));
            chooseTheFilm(h);
            for (int i = 0; i < 300 && (overlays(h) == 0 || Look.resumed() != h.a); i++) Look.sleep(100);
            if (overlays(h) != 1 || Look.resumed() != (Activity) h.a) throw new AssertionError("the film is not on top: " + overlays(h) + " there");
            h.look.step("added", () -> seen(h, "added", under));
            h.look.step("undone-and-redone", () -> {
                h.letGo();
                h.undoTo(steps);
                if (overlays(h) != 0) throw new AssertionError("Undo left it there");
                Look.sleep(2000);
                h.look.tap(h.a.findViewById(R.id.btn_redo));
                for (int i = 0; i < 100 && overlays(h) == 0; i++) Look.sleep(100);
                if (overlays(h) != 1) throw new AssertionError("Redo did not bring it back");
                seen(h, "redone", under);
            });
            h.end();
        }
    }

    /** A composite that takes the film's player and never draws the film (its drawing program is refused): the film stays seen. */
    @Test public void andWhenTheCompositeNeverDrawsIt() throws Exception {
        try (StateWalkMaskHand h = new StateWalkMaskHand("walk-overlay-never-drawn")) {
            h.open(StateWalkMaskHand.film("overlay never drawn", 4000));
            Bitmap under = h.preview(500, "under");
            @SuppressWarnings("unchecked") java.util.Map<String, Integer> programs =
                    (java.util.Map<String, Integer>) Look.get(h.a.findViewById(R.id.fx_preview_view), "pipPrograms");
            h.tool("Add");
            h.press(h.look.want("Video overlay", 6000));
            h.press(h.look.want("Browse device", 15_000));
            chooseTheFilm(h);
            for (int i = 0; i < 300 && (overlays(h) == 0 || Look.resumed() != h.a); i++) Look.sleep(100);
            if (overlays(h) != 1) throw new AssertionError("the film is not on top: " + overlays(h) + " there");
            // Noted as FxPreviewTextureView.pipProgramFor notes a refused program; again and again, for the composite forgets it as it starts.
            boolean taken = false;
            for (int i = 0; i < 400 && !taken; i++) {
                programs.put("o--m1", 0);
                if (i == 200) h.playhead(600);   // the hand-over may wait for a tick when nothing plays
                Look.sleep(50);
                taken = (Boolean) Look.get(Look.get(h.a, "overlayVideoLayer"), "fxRouted");
            }
            Look.sleep(4000);
            if (!taken || !Integer.valueOf(0).equals(programs.get("o--m1"))) throw new AssertionError("the composite did not take the player, or drew after all: this shows nothing");
            h.look.step("never-drawn", () -> seen(h, "never-drawn", under));
            h.end();
        }
    }
    /** Whether the overlay's player has drawn a picture somewhere: it says ready only then. */
    private static boolean hasPicture(StateWalkMaskHand h) {
        boolean[] has = {false};
        Look.main(() -> {
            Player p = (Player) Look.get(Look.get(h.a, "overlayVideoLayer"), "player");
            has[0] = p != null && p.getPlaybackState() == Player.STATE_READY && p.getVideoSize().width > 0;
        });
        return has[0];
    }

    private static void seen(StateWalkMaskHand h, String name, Bitmap under) throws Exception {
        List<Bitmap> looks = new ArrayList<>();
        List<Long> at = new ArrayList<>();
        long from = SystemClock.uptimeMillis(), ready = -1;
        while (SystemClock.uptimeMillis() - from < WATCH) {
            if (ready < 0 && hasPicture(h)) ready = SystemClock.uptimeMillis() - from;
            at.add(SystemClock.uptimeMillis() - from);
            looks.add(h.glance());
            Look.sleep(150);
        }
        Bitmap settled = looks.get(looks.size() - 1);
        h.save(settled, name + "-settled");
        double over = StateWalkMaskHand.off(settled, under);
        h.look.info(name + ": " + looks.size() + " looks; the player had a picture at " + ready + " ms; settled, it differs from the film underneath on " + Math.round(over * 100) + "%");
        if (ready < 0) throw new AssertionError(name + ": the player of the film on top never had a picture");
        if (over < 0.9) throw new AssertionError(name + ": the film on top is not in the preview after " + WATCH + " ms");
        StringBuilder row = new StringBuilder();
        long first = -1, gone = 0;
        String wrong = null;
        for (int i = 0; i < looks.size(); i++) {
            boolean there = StateWalkMaskHand.off(looks.get(i), settled) < 0.1;
            row.append(' ').append(at.get(i)).append(there ? "+" : "-");
            if (there && first < 0) first = at.get(i);
            boolean due = first >= 0 || at.get(i) > ready + GRACE;
            if (there || !due) continue;
            gone += (i + 1 < at.size() ? at.get(i + 1) : WATCH) - at.get(i);
            h.save(looks.get(i), name + "-gone-" + at.get(i));
            if (wrong == null) wrong = first >= 0 ? "seen at " + first + " ms and gone at " + at.get(i) + " ms" : "not seen at " + at.get(i) + " ms, its player had a picture at " + ready + " ms";
        }
        h.look.info(name + ": first seen at " + first + " ms, gone for " + gone + " ms; looks (+ seen, - not):" + row);
        if (wrong != null) throw new AssertionError(name + ": the film on top was " + wrong + "; gone for " + gone + " ms in all");
    }
}