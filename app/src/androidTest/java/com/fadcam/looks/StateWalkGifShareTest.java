package com.fadcam.looks;

import android.net.Uri;

import androidx.core.content.FileProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.joyfolder.studio.ShareInbox;
import com.fadcam.ui.faditor.gif.GifEncoder;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.Timeline;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * STATE walk, a picture and a moving GIF shared to the open project together (STU-giftrack): both come in as one Undo step, in their
 * order; Cancel while the GIF is made ready leaves only the GIF out.
 */
@RunWith(AndroidJUnit4.class)
public final class StateWalkGifShareTest {
    private static File gif(String name, int w, int high, int pictures, int ms) throws Exception {
        int[][] px = new int[2][w * high];
        Arrays.fill(px[0], 0xFFE02020);
        Arrays.fill(px[1], 0xFF2040E0);
        List<int[]> frames = new ArrayList<>();
        List<Integer> each = new ArrayList<>();
        for (int i = 0; i < pictures; i++) {
            frames.add(px[i % 2]);
            each.add(ms);
        }
        File f = new File(Look.app().getCacheDir(), name + ".gif");
        Files.write(f.toPath(), GifEncoder.encode(frames, each, w, high, 0));
        return f;
    }

    private static Uri shared(File f) { return FileProvider.getUriForFile(Look.app(), Look.app().getPackageName() + ".provider", f); }

    private void share(String group, File gif, boolean cancel) throws Exception {
        try (StateWalkMaskHand h = new StateWalkMaskHand(group)) {
            h.open(StateWalkShapeHand.films(group, "B2000"));
            Timeline t = h.project().getTimeline();
            h.playhead(0);
            Look.sleep(800);
            int steps = h.steps(), more = cancel ? 1 : 2;
            ShareInbox.put(h.project().getId(), Arrays.asList(shared(StateWalkMaskHand.flat("shared", StateWalkMaskHand.YELLOW)), shared(gif)));
            Look.call(h.a, "takeSharedFiles", 0);
            if (cancel) h.look.step("cancel", () -> {
                h.look.tap(h.look.want(h.a.getString(android.R.string.cancel), 8000));
                h.look.want(h.a.getString(R.string.gif_film_left_out), 8000);
                h.look.shot("left-out");
            });
            for (int i = 0; i < 60 && t.getClipCount() < 1 + more; i++) Look.sleep(500);
            Look.sleep(3000);
            h.look.shot("shared");
            h.look.step("what-came-in", () -> {
                StringBuilder is = new StringBuilder();
                int films = 0, stills = 0;
                for (int i = 0; i < t.getClipCount(); i++) {
                    Clip c = t.getClip(i);
                    is.append(c.isImageClip() ? "still " : c.getGif() != null ? "gif " : "film ");
                    if (c.isImageClip()) stills++;
                    else if (c.getGif() != null) films++;
                }
                h.look.info("the film: " + is);
                if (t.getClipCount() != 1 + more || stills != 1 || films != more - 1) throw new AssertionError("the film is " + is);
            });
            h.look.step("one-undo", () -> {
                if (h.steps() != steps + 1) throw new AssertionError("it took " + (h.steps() - steps) + " steps");
                h.undoTo(steps);
                Look.sleep(1000);
                if (t.getClipCount() != 1) throw new AssertionError("Undo left " + t.getClipCount() + " clips");
            });
            h.end();
        } finally { gif.delete(); }
    }

    @Test public void aPictureAndAGif() throws Exception { share("walk-gif-share", gif("walk-gif-share", 320, 180, 4, 300), false); }

    @Test public void cancelKeepsThePicture() throws Exception { share("walk-gif-share-cancel", gif("walk-gif-share-cancel", 1280, 720, 60, 1000), true); }
}