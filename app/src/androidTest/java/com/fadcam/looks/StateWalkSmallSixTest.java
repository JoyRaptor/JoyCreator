package com.fadcam.looks;

import android.net.Uri;
import android.view.View;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.motion.emu.StudioCropAndTakeSoundTest;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;

/**
 * STATE walk, two small things of walk 6 (STU-w6small): once the film stands still the pink label on the timeline says the playhead's
 * own time, however it came to stand, and a bookmark set there lies there; and a film clip without a sound is not offered any cleaning of one, a clip with a sound is.
 */
@RunWith(AndroidJUnit4.class)
public final class StateWalkSmallSixTest {
    private static final String[] CLEANING = {"Do it all", "Remove background noise", "Windy outside", "Remove room echo", "Cut hum & room ring",
            "Make it sound like a good mic", "Even out loudness", "Live voice polish"};

    private void label(StateWalkMaskHand h, StateWalkEditHand e, String name) throws Exception {
        Look.sleep(3000);
        h.look.shot(name);
        long head = e.s.head(), says = (Long) Look.get(e.s.strip(), "chipCachedMs");
        h.look.info(name + ": the label was drawn with " + says + ", the playhead stands at " + head);
        if (says != head) throw new AssertionError("the label says " + says + ", the playhead stands at " + head);
    }

    /** The label is tapped, as one sets a bookmark: it lies at the playhead's own time, to the millisecond. */
    private void bookmark(StateWalkMaskHand h, StateWalkEditHand e, String name) {
        h.look.step(name + "-a-bookmark-lands-on-the-playhead", () -> {
            long head = e.s.head();
            java.util.Set<Long> had = marks(h);
            android.graphics.RectF chip = new android.graphics.RectF();
            Look.main(() -> chip.set((android.graphics.RectF) Look.get(e.s.strip(), "chipRect")));
            android.graphics.Rect at = Look.placeNow(e.s.strip());
            Look.tapAt(at.left + chip.centerX(), at.top + chip.centerY());
            Look.sleep(1200);
            h.look.shot(name + "-bookmark");
            java.util.Set<Long> now = marks(h);
            now.removeAll(had);
            h.look.info(name + ": the bookmark is at " + now + ", the playhead stands at " + head);
            if (!now.equals(java.util.Collections.singleton(head))) throw new AssertionError("the bookmark is at " + now + ", the playhead stands at " + head);
        });
    }

    private static java.util.Set<Long> marks(StateWalkMaskHand h) {
        java.util.Set<Long> m = new java.util.TreeSet<>();
        Look.main(() -> {
            com.fadcam.ui.faditor.markers.MarkerWorkspace.State s = (com.fadcam.ui.faditor.markers.MarkerWorkspace.State) Look.get(h.a, "markerState");
            if (s != null) for (com.fadcam.ui.faditor.markers.MarkerWorkspace.Point p : s.points) m.add(p.timeMs);
        });
        return m;
    }

    @Test public void theLabelSaysThePlayheadsTime() throws Exception {
        try (StateWalkMaskHand h = new StateWalkMaskHand("walk-label")) {
            StateWalkEditHand e = new StateWalkEditHand(h);
            h.open(StateWalkShapeHand.films("label", "A2500 B2000"));
            h.letGo();
            View play = h.a.findViewById(R.id.btn_play_pause);
            for (long past : new long[]{1500, 2500, 3200}) { h.look.step("paused-past-" + past, () -> {
                h.playhead(past - 1000);
                Look.sleep(2000);
                Look.main(play::performClick);
                for (int k = 0; k < 1200 && e.s.head() <= past; k++) Look.sleep(5);
                Look.main(play::performClick);
                label(h, e, "paused-past-" + past);
            });
            bookmark(h, e, "paused-past-" + past); }
            h.look.step("played-to-the-end", () -> {
                h.playhead(3300);
                Look.sleep(2000);
                Look.main(play::performClick);
                for (int k = 0; k < 300 && e.s.head() < 4300; k++) Look.sleep(20);
                label(h, e, "played-to-the-end");
            });
            bookmark(h, e, "played-to-the-end");
            h.end();
        }
    }

    /** The cleaning buttons of the open drawer that are there to be touched. */
    private static java.util.List<String> cleaning(StateWalkMaskHand h) {
        java.util.List<String> there = new java.util.ArrayList<>();
        View drawer = (View) Look.get(h.a, "objectDrawer");
        Look.main(() -> {
            for (String c : CLEANING) if (Look.firstIn(drawer, v -> v.hasOnClickListeners() && Look.says(v, c + ". ", false)) != null) there.add(c);
        });
        return there;
    }

    /** The place the cleaning has, brought into sight. */
    private static void toCleaning(StateWalkMaskHand h) {
        View[] at = {null};
        Look.main(() -> at[0] = Look.firstIn((View) Look.get(h.a, "objectDrawer"), v -> Look.says(v, "Clean up", true)));
        if (at[0] == null) throw new AssertionError("no Clean up in the drawer");
        Look.main(() -> at[0].requestRectangleOnScreen(new android.graphics.Rect(0, 0, at[0].getWidth(), at[0].getHeight() * 8), true));
        Look.sleep(1200);
    }

    @Test public void onlyAClipWithASoundIsOfferedCleaning() throws Exception {
        try (StateWalkMaskHand h = new StateWalkMaskHand("walk-cleaning")) {
            StateWalkEditHand e = new StateWalkEditHand(h);
            FaditorProject p = StateWalkShapeHand.films("cleaning", "A2000 B2000");
            File loud = new File(Look.app().getFilesDir(), "TEST_walk_loud.mp4");
            java.lang.reflect.Method m = StudioCropAndTakeSoundTest.class.getDeclaredMethod("withSound", File.class, File.class);
            m.setAccessible(true);
            m.invoke(null, new File(p.getTimeline().getClip(0).getSourceUri().getPath()), loud);
            Clip heard = new Clip(Uri.fromFile(loud), 4000);
            heard.setOutPointMs(2000);
            p.getTimeline().removeClip(0);
            p.getTimeline().addClip(0, heard);
            h.open(p);

            h.look.step("a-clip-with-a-sound", () -> {
                e.effects(0, 1000);
                Look.sleep(2000);
                toCleaning(h);
                h.look.shot("with-a-sound");
                java.util.List<String> there = cleaning(h);
                h.look.info("with a sound: " + there);
                if (there.size() != CLEANING.length) throw new AssertionError("a clip with a sound is offered only " + there);
            });
            h.look.step("a-clip-without-a-sound", () -> {
                e.effects(1, 3000);
                Look.sleep(2000);
                toCleaning(h);
                h.look.shot("without-a-sound");
                java.util.List<String> there = cleaning(h);
                h.look.info("without a sound: " + there);
                if (!there.isEmpty()) throw new AssertionError("a clip without a sound is offered " + there);
            });
            h.end();
        }
    }
}
