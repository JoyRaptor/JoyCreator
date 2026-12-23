package com.fadcam.ui.faditor.motion.emu;

import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.media.MediaCodec;
import android.media.MediaFormat;
import android.net.Uri;
import android.view.View;

import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry;
import androidx.test.runner.lifecycle.Stage;

import com.fadcam.ui.faditor.FaditorEditorActivity;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.player.FaditorPlayerManager;
import com.fadcam.ui.faditor.project.ProjectStorage;
import com.fadcam.ui.faditor.timeline.EditorTimelineView;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

/**
 * 12-23 (Note 9): the video chip is full when the playhead crosses to a bigger film, so that film is refused. Once there
 * is room again, Play plays. (It took the press and did nothing, for good.) Needs a real chip: an emulator's decoders
 * are programs and never fill up, so this runs on a phone.
 */
@RunWith(AndroidJUnit4.class)
public final class StudioChipFullTest {

    @Test public void aFilmTheChipRefusedPlaysOnceThereIsRoom() throws Exception {
        Context app = MotionEmu.ins().getTargetContext();
        File small = new File(app.getCacheDir(), "TEST_chip_small.mp4"), big = new File(app.getCacheDir(), "TEST_chip_big.mp4");
        MotionFootageTransitionTest.film(small, 640, 360, 120);
        MotionFootageTransitionTest.film(big, 1920, 1080, 300);
        FaditorProject p = new FaditorProject("TEST chip full");
        p.getTimeline().addClip(new Clip(Uri.fromFile(small), 4000));
        p.getTimeline().addClip(new Clip(Uri.fromFile(big), 10000));
        ProjectStorage storage = new ProjectStorage(app);
        assertTrue("the project saves", storage.save(p));
        List<MediaCodec> holders = new ArrayList<>();
        FaditorEditorActivity a = null;
        try {
            a = open(app, p);
            fill(holders, 1920, 1080);
            fill(holders, 640, 360);
            MotionEmu.log("the chip is full with " + holders.size() + " readers");
            seek(a, 6000);
            PlaybackException refused = null;
            for (int i = 0; i < 80 && refused == null; i++) {
                Thread.sleep(50);
                refused = error(a);
            }
            MotionEmu.log("refused: " + refused);
            assertNotNull("the full chip refuses the big film (else this proves nothing)", refused);
            Thread.sleep(2500);
            letGo(holders);
            Thread.sleep(4000);
            long from = head(a);
            FaditorEditorActivity at = a;
            onMain(() -> ((View) field(at, "btnPlayPause")).performClick());
            Thread.sleep(3000);
            long to = head(a);
            MotionEmu.log("play: " + from + " -> " + to + " ms, error " + error(a));
            assertTrue("Play plays: " + from + " -> " + to + " ms", to - from > 1500);
        } finally {
            letGo(holders);
            if (a != null) {
                onMain(a::finish);
                Thread.sleep(2000);
            }
            storage.delete(p.getId());
            small.delete();
            big.delete();
        }
    }

    /** Readers of this size until the chip has room for no more (40 at most). */
    private static void fill(List<MediaCodec> holders, int w, int h) {
        for (int i = 0; i < 40; i++) {
            MediaCodec c = null;
            try {
                c = MediaCodec.createDecoderByType("video/avc");
                c.configure(MediaFormat.createVideoFormat("video/avc", w, h), null, null, 0);
                c.start();
                holders.add(c);
            } catch (Exception full) {
                if (c != null) c.release();
                return;
            }
        }
    }

    private static void letGo(List<MediaCodec> holders) {
        for (MediaCodec c : holders) c.release();
        holders.clear();
    }

    private static FaditorEditorActivity open(Context app, FaditorProject p) throws Exception {
        app.startActivity(new Intent(app, FaditorEditorActivity.class)
                .putExtra(FaditorEditorActivity.EXTRA_PROJECT_ID, p.getId()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        AtomicReference<FaditorEditorActivity> found = new AtomicReference<>();
        for (int i = 0; i < 60 && found.get() == null; i++) {
            Thread.sleep(250);
            onMain(() -> {
                for (Activity x : ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED)) {
                    if (x instanceof FaditorEditorActivity) found.set((FaditorEditorActivity) x);
                }
            });
        }
        assertNotNull("the editor opened", found.get());
        Thread.sleep(8000);   // the filmstrip has its pictures too
        return found.get();
    }

    private static void seek(FaditorEditorActivity a, long ms) {
        onMain(() -> ((EditorTimelineView) field(a, "editorTimeline")).seekToTimelineMs(ms));
    }

    private static long head(FaditorEditorActivity a) {
        AtomicReference<Long> at = new AtomicReference<>(0L);
        onMain(() -> at.set(((EditorTimelineView) field(a, "editorTimeline")).getPlayheadPositionMs()));
        return at.get();
    }

    private static PlaybackException error(FaditorEditorActivity a) {
        AtomicReference<PlaybackException> e = new AtomicReference<>();
        onMain(() -> {
            Player player = ((FaditorPlayerManager) field(a, "playerManager")).getPlayer();
            if (player != null) e.set(player.getPlayerError());
        });
        return e.get();
    }

    private static void onMain(Runnable r) { MotionEmu.ins().runOnMainSync(r); }

    private static Object field(FaditorEditorActivity a, String name) {
        try {
            Field f = FaditorEditorActivity.class.getDeclaredField(name);
            f.setAccessible(true);
            return f.get(a);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError("could not read " + name, e);
        }
    }
}
