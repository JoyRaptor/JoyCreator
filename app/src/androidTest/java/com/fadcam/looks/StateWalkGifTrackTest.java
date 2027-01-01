package com.fadcam.looks;

import android.graphics.Bitmap;
import android.graphics.Color;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.view.View;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.data.VideoIndexRepository;
import com.fadcam.ui.faditor.gif.GifEncoder;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.Timeline;
import com.fadcam.utils.RecordingStoragePaths;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * STATE walk, a moving GIF as a clip of the film (STU-giftrack): red, green and blue for 400 ms each, over and over. Play runs over
 * it, the paused picture and the exported film have its colour of that moment, and one Undo takes it out.
 */
@RunWith(AndroidJUnit4.class)
public final class StateWalkGifTrackTest {
    private static final String NAME = "TEST walk moving";
    private static final int[] COLOURS = {0xFFE02020, 0xFF20C040, 0xFF2040E0};
    private static final int EACH = 400;

    private StateWalkMaskHand h;
    private StateWalkEditHand e;

    private static byte[] gif(int pictures) {
        int w = 320, high = 180;
        List<int[]> frames = new ArrayList<>();
        List<Integer> each = new ArrayList<>();
        for (int i = 0; i < pictures; i++) {
            int[] px = new int[w * high];
            Arrays.fill(px, COLOURS[i]);
            frames.add(px);
            each.add(EACH);
        }
        return GifEncoder.encode(frames, each, w, high, 0);
    }

    private static boolean near(int is, int want) {
        return Math.abs(Color.red(is) - Color.red(want)) + Math.abs(Color.green(is) - Color.green(want)) + Math.abs(Color.blue(is) - Color.blue(want)) < 90;
    }

    /** The colour in the middle of the picture at this moment of the GIF. */
    private void due(String where, Bitmap b, long into, int pictures) {
        int is = b.getPixel(b.getWidth() / 2, b.getHeight() / 2), want = COLOURS[(int) (into / EACH) % pictures];
        String line = where + " at " + into + " ms: #" + Integer.toHexString(is) + ", due #" + Integer.toHexString(want);
        h.look.info(line);
        if (!near(is, want)) throw new AssertionError(line);
    }

    private Bitmap inTheFilm(String film, long ms) throws Exception {
        MediaMetadataRetriever r = new MediaMetadataRetriever();
        try {
            if (film.startsWith("content:")) r.setDataSource(Look.app(), Uri.parse(film));
            else r.setDataSource(film.startsWith("file:") ? Uri.parse(film).getPath() : film);
            Bitmap b = r.getFrameAtTime(ms * 1000, MediaMetadataRetriever.OPTION_CLOSEST);
            if (b == null) throw new AssertionError("the exported film has no picture at " + ms);
            e.save(b, "film-" + ms);
            return b;
        } finally { r.release(); }
    }

    private interface Door { void add() throws Exception; }

    private void walk(String group, int pictures, Door door) throws Exception {
        long[] at = pictures == 1 ? new long[]{200, 1000} : new long[]{200, 600, 1000};
        try (StateWalkMaskHand hand = new StateWalkMaskHand(group)) {
            h = hand;
            e = new StateWalkEditHand(h);
            h.open(StateWalkShapeHand.films(group, "B2000"));
            h.playhead(0);
            Look.sleep(800);
            Timeline t = e.s.timeline();
            int steps = h.steps();
            door.add();
            for (int i = 0; i < 60 && t.getClipCount() == 1; i++) Look.sleep(500);
            if (t.getClipCount() != 2) throw new AssertionError("the film has " + t.getClipCount() + " clips, not two");
            Look.sleep(3000);
            h.look.shot("added");
            Clip c = t.getClip(0);
            long lasts = t.getClipStartMs(1);
            h.look.info("the GIF's clip: " + lasts + " ms, a picture " + c.isImageClip() + ", " + c.getSourceUri() + "; " + e.s.told());
            h.look.step("one-step", () -> { if (h.steps() != steps + 1) throw new AssertionError("adding it took " + (h.steps() - steps) + " steps"); });
            for (long ms : at) h.look.step("paused-" + ms, () -> due("paused", h.preview(ms, "paused"), ms, pictures));
            h.look.step("play-runs-over-it", () -> {
                h.letGo();
                h.playhead(0);
                Look.sleep(1000);
                View play = h.a.findViewById(R.id.btn_play_pause);
                h.look.tap(play);
                Look.sleep(3500);
                long there = e.s.head();
                h.look.shot("playing");
                h.look.tap(play);
                Look.sleep(1500);
                h.look.info("3.5 s after Play the playhead is at " + there);
                if (there < 1500) throw new AssertionError("3.5 s after Play the playhead is at " + there);
            });
            h.look.step("export", () -> {
                String film = e.exportFilm("gif");
                long is = StateWalkMaskHand.length(film), due = t.getTotalDurationMs();
                h.look.info("the exported film is " + is + " ms, the project " + due);
                if (Math.abs(is - due) > 150) throw new AssertionError("the exported film is " + is + " ms long, the project " + due);
                for (long ms : at) due("exported", inTheFilm(film, ms), ms, pictures);
            });
            h.look.step("one-undo", () -> {
                h.letGo();
                h.undoTo(steps);
                Look.sleep(1500);
                if (t.getClipCount() != 1) throw new AssertionError("Undo left it there");
                h.redoTo(steps + 1);
                Look.sleep(1500);
                if (t.getClipCount() != 2) throw new AssertionError("Redo did not bring it back");
            });
            h.look.step("opened-again", () -> {
                h.leaveAndReopen();
                due("opened again", h.preview(600, "again"), 600, pictures);
            });
            h.end();
        }
    }

    /** The app's own media browser, a tap on the GIF's card. */
    @Test public void fromTheMediaBrowser() throws Exception {
        File f = new File(RecordingStoragePaths.getInternalCategoryDir(Look.app(), RecordingStoragePaths.Category.SHOT, true), NAME + ".gif");
        Files.write(f.toPath(), gif(3));
        VideoIndexRepository.getInstance(Look.app()).invalidateIndex();
        try {
            walk("walk-gif-browser", 3, () -> {
                h.look.tap(h.a.findViewById(R.id.btn_asset_browser));
                View card = h.look.wantPart(NAME, 20_000);
                h.look.shot("the-persons-own");
                h.press(card);
            });
        } finally {
            f.delete();
            VideoIndexRepository.getInstance(Look.app()).invalidateIndex();
        }
    }

    /** As the phone's own chooser hands a picture over for the film. */
    @Test public void fromThePhonesChooser() throws Exception { chosen("walk-gif-chooser", 3); }

    /** A GIF of one picture is a still, and plays as one. */
    @Test public void oneOfOnePicture() throws Exception { chosen("walk-gif-still", 1); }

    private void chosen(String group, int pictures) throws Exception {
        File f = new File(Look.app().getCacheDir(), group + ".gif");
        Files.write(f.toPath(), gif(pictures));
        walk(group, pictures, () -> Look.call(h.a, "onImageAssetPicked", Uri.fromFile(f)));
    }
}