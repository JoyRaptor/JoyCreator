package cc.joycreator.avatar.emu;

import android.graphics.RectF;
import android.net.Uri;
import android.view.View;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.keyframe.Easing;
import com.fadcam.ui.faditor.keyframe.KeyframeSet;
import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.tools.ObjectDrawer;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.ArrayList;

/**
 * STATE: a video overlay's own sound (rows 372, 356, 355 and 323), by finger to the exported film. A film with a pitch of its own, "hum"
 * on a lane, and from 4.5 s a small video over it with a third pitch, its sound on, as Add leaves it. Its level and both fades by its
 * drawer's Sound tab; a crossfade of the film before it, after which its sound must still begin and end with its bar; then its sound off
 * by the drawer's button, undone and redone, the project left and opened again. The film's sound and hum stay as they were.
 */
@RunWith(AndroidJUnit4.class)
public final class SoundWalkOverlaySoundTest {
    private static final double OVER = 2500, AT = SoundWalkRig.OTHER_AT;

    private static Clip overlay(SoundWalkRig w) throws Exception { return SoundWalkRig.ui(() -> w.timeline().getOverlayClips().get(0)); }

    private static ObjectDrawer drawer(SoundWalkRig w) throws Exception { return (ObjectDrawer) SoundWalkRig.get(w.a, "objectDrawer"); }

    private static boolean up(SoundWalkRig w) throws Exception {
        ObjectDrawer d = drawer(w);
        return d != null && SoundWalkRig.ui(d::isShowing);
    }

    /** Its drawer, by two taps on its picture in the middle of the film. */
    private static void open(SoundWalkRig w) throws Exception {
        Clip c = overlay(w);
        w.goTo((c.getOverlayStartMs() + c.getTrimmedDurationMs() / 2) / 1000.0);
        Emu.sleep(2000);
        for (int go = 0; go < 3 && !up(w); go++) {
            float[] at = SoundWalkRig.ui(() -> {
                java.lang.reflect.Method m = w.a.getClass().getDeclaredMethod("computeCanvasRect");
                m.setAccessible(true);
                RectF r = (RectF) m.invoke(w.a);
                int[] on = new int[2];
                ((View) SoundWalkRig.get(w.a, "overlayLayer")).getLocationOnScreen(on);
                return new float[]{on[0] + r.centerX(), on[1] + r.centerY()};
            });
            SoundWalkRig.doubleTapAt(at[0], at[1]);
            SoundWalkRig.until(6000, () -> SoundWalkRig.get(w.a, "objectDrawer") != null && ((ObjectDrawer) SoundWalkRig.get(w.a, "objectDrawer")).isShowing());
        }
        if (!up(w)) throw new AssertionError("two taps on the video overlay do not open its drawer");
        Emu.sleep(1200);
    }

    private static void press(SoundWalkRig w, String says) throws Exception {
        ObjectDrawer d = drawer(w);
        View v = SoundWalkRig.ui(() -> SoundWalkRig.in(d, x -> SoundWalkRig.says(x, "=" + says)));
        if (v == null) throw new AssertionError("its drawer has no \"" + says + "\"");
        w.tap(v);
        Emu.sleep(800);
    }

    /** What is heard of it: nothing outside its bar, and inside {@code level}, less by its fades of 1 s when it has them. */
    private static void heard(SoundWalkRig w, SoundWalkRig.Film f, String what, double level, boolean fades) throws Exception {
        Clip c = overlay(w);
        double from = c.getOverlayStartMs() / 1000.0, to = from + c.getTrimmedDurationMs() / 1000.0, half = fades ? level / 2 : level;
        w.level(f, what + ", its bar from " + from + " to " + to + " s", OVER, AT,
                new double[]{1, from - 0.3, from + 0.5, (from + to) / 2, to - 0.5, to + 0.25}, new double[]{0, 0, half, level, half, 0});
    }

    private static void others(SoundWalkRig w, SoundWalkRig.Film f, double... at) {
        w.level(f, "the film's own sound as it was", SoundWalkRig.OTHER, AT, 1, at);
        w.level(f, "hum as it was", SoundWalkRig.HUM, SoundWalkRig.HUM_AT, 1, at);
    }

    private static boolean on(SoundWalkRig w) throws Exception {
        Clip c = overlay(w);
        return SoundWalkRig.ui(() -> c.isOverlayAudioEnabled() && !c.isAudioMuted());
    }

    @Test public void itsOwnSound() throws Exception {
        SoundWalkRig w = new SoundWalkRig("overlay-sound");
        FaditorProject p = w.projectWithOwnSound();
        for (Clip c : new ArrayList<>(p.getTimeline().getOverlayClips())) p.getTimeline().removeOverlayClip(c);
        for (AudioClip c : p.getTimeline().getAudioClips()) c.setOutPointMs(6500);
        Clip over = new Clip(Uri.fromFile(SoundWalkTransitionTest.heard(w, "over", OVER)), 8000);
        over.setOutPointMs(3000);
        over.setLayerId("video");
        over.setOverlayStartMs(4500);
        over.setOverlayAudioEnabled(true);
        over.setAudioMuted(false);
        KeyframeSet place = new KeyframeSet();
        place.getOrCreate(KeyframeSet.X).put(0, 0.5f, Easing.LINEAR);
        place.getOrCreate(KeyframeSet.Y).put(0, 0.5f, Easing.LINEAR);
        place.getOrCreate(KeyframeSet.SCALE).put(0, 0.5f, Easing.LINEAR);
        over.setOverlayTransform(place);
        p.getTimeline().addOverlayClip(over);
        p.getTimeline().getOrCreateTrackFlags("video").zIndex = 3;
        w.open(p);
        SoundWalkRig.Film was = w.film("untouched");
        heard(w, was, "the overlay as it came", 1, false);
        others(w, was, 0.5, 2, 3.8, 4.2, 5, 6.2);

        w.step("half as loud, faded in and out, by its Sound tab", () -> {
            open(w);
            w.shot("its-drawer");
            // It may open on its Sound tab, and a tap on the open tab folds the drawer.
            if (w.look(v -> SoundWalkRig.says(v, "Tap to type an exact percentage") && SoundWalkRig.says(v, "Level"), 1500) == null) w.tab("Sound");
            w.shot("sound-tab");
            w.set("Level", "50");
            w.set("Fade in", "1");
            w.set("Fade out", "1");
            w.shot("sound-tab-set");
            w.closeDrawer();
        });
        // One film for both: a fourth export does not fit into a class's 900 s on the emulator (two minutes and more each).
        w.step("a crossfade of the film before it", () -> {
            SoundWalkTransitionTest.crossfade(w);
            long at = overlay(w).getOverlayStartMs();
            w.check(Math.abs(at - 3500) <= 40, "the overlay went with the footage it lies over: it starts at " + at);
            SoundWalkRig.Film f = w.film("crossfade");
            w.check(Math.abs(f.lengthMs - 7000) <= SoundWalkRig.LENGTH_TOLERANCE_MS, "the film is 7 s long: " + f.lengthMs + " ms");
            heard(w, f, "the overlay at half, with its fades, after a transition", 0.5, true);
            w.level(f, "hum as it was", SoundWalkRig.HUM, SoundWalkRig.HUM_AT, 1, 0.5, 2, 3.2, 4.3, 5);
            w.level(f, "the film's own sound goes on", SoundWalkRig.OTHER, AT, 1, 0.5, 2, 2.8, 3.5, 4.3, 5.5, 6.7);
        });
        w.step("off by its drawer's button, undone and redone; left and opened again", () -> {
            open(w);
            press(w, "Mute");
            w.shot("off");
            w.check(!on(w), "one tap turns it off");
            ObjectDrawer d = drawer(w);
            if (up(w)) { Emu.shell("input keyevent 4"); Emu.sleep(1200); }
            w.check(!SoundWalkRig.ui(d::isShowing) && !w.a.isFinishing(), "Back puts the drawer away");
            w.undo();
            w.check(on(w), "one Undo turns it on again");
            w.redo();
            w.check(!on(w), "Redo turns it off");
            w.leaveAndReopen();
            SoundWalkRig.Film f = w.film("off");
            heard(w, f, "the overlay turned off", 0, false);
            w.level(f, "the film's own sound goes on", SoundWalkRig.OTHER, AT, 1, 0.5, 2, 2.8, 3.5, 4.3, 5.5, 6.7);
        });
        w.end();
    }
}
