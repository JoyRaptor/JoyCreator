package cc.joycreator.avatar.emu;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.Transition;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.List;

/**
 * STATE: a transition of 2 s where the second clip's sound has a hole under it (STU-exportholes on STU-transfade). The start of the
 * second clip is a piece of its own, on a row beside the film's; its clicks must stand where they stand without the hole.
 */
@RunWith(AndroidJUnit4.class)
public final class SoundWalkHolesBlendTest {
    private static SoundWalkHolesTest.Put blend(SoundWalkRig w, float speed, long[] one, long[] two) {
        return m -> {
            FaditorProject p = SoundWalkHolesTest.project(w, m, speed, new long[][]{one, two});
            p.getTimeline().addTransition(new Transition(Transition.Type.CROSS_DISSOLVE, (long) (2000 / speed), 0));
            return p;
        };
    }

    @Test public void underABlend() throws Exception {
        SoundWalkRig w = new SoundWalkRig("holes-blend");
        w.step("a hole in the second clip, under the blend", () -> {
            List<SoundWalkHolesTest.Made> all = SoundWalkHolesTest.films(w).subList(0, 3);
            for (float speed : new float[]{1f, 1.5f}) {
                // the second clip starts at 12.2 s, 0.1 s before a small hole: 1 to 8 s of the first, 13 to 19 of the second
                SoundWalkHolesTest.beside(w, "a small hole just after the second clip starts, speed " + speed, all, 15, false,
                        blend(w, speed, new long[]{0, 8700}, new long[]{12_200, 20_000}));
                // it starts at 6.2 s and the large hole is 7.17 to 7.68: 11 to 18 s of the first, 7 to 9 of the second
                SoundWalkHolesTest.beside(w, "the large hole in the middle of the blend, speed " + speed, all, 11, false,
                        blend(w, speed, new long[]{10_300, 18_700}, new long[]{6200, 9900}));
            }
        });
        w.end();
    }
}