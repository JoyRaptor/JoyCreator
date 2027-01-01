package cc.joycreator.avatar.emu;

import static cc.joycreator.avatar.emu.SoundWalkLateSoundTest.LATE;
import static cc.joycreator.avatar.emu.SoundWalkLateSoundTest.WAYS;
import static cc.joycreator.avatar.emu.SoundWalkLateSoundTest.address;
import static cc.joycreator.avatar.emu.SoundWalkLateSoundTest.film;
import static cc.joycreator.avatar.emu.SoundWalkLateSoundTest.held;
import static cc.joycreator.avatar.emu.SoundWalkLateSoundTest.project;
import static cc.joycreator.avatar.emu.SoundWalkLateSoundTest.way;

import android.net.Uri;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.TreeMap;

/**
 * STATE, STU-latesound: the films of {@link SoundWalkLateSoundTest} played in the editor: where the player's clock stands when each click
 * comes out. One clip by itself is played by another player, which cannot be listened to here. The film whose sound is in time comes first: until its clicks are heard, nothing here says anything.
 */
@RunWith(AndroidJUnit4.class)
public final class SoundWalkLateSoundPreviewTest {
    @Test public void preview() throws Exception { played("latesound-preview", 1, 2); }

    /** So many plays take more than the quarter of an hour that a class has: the last way is {@link SoundWalkLateAfterPreviewTest}'s. */
    static void played(String walk, int... ways) throws Exception {
        SoundWalkRig w = new SoundWalkRig(walk);
        Uri hum = address(w, film(w, "hum"), false), whole = address(w, film(w, "late-0"), false);
        for (int way : ways) {
            long length = way == 1 ? 17_000 : way == 3 ? 23_000 : 20_000;
            w.step("the preview, " + WAYS[way], () -> {
                TreeMap<Integer, Double> right = SoundWalkPlayerEar.played(w, project(w, 1, way(way, whole, hum)), length);
                int all = way == 3 ? 19 : 16;
                w.check(right.size() == all, "preview, in time, " + WAYS[way] + ": " + right.size() + " of " + all + " clicks");
                if (right.size() != all) return;
                for (int late : way == 3 ? LATE : new int[]{340})
                    held(w, "preview, " + late + " ms late, " + WAYS[way], late, right,
                            SoundWalkPlayerEar.played(w, project(w, 1, way(way, address(w, film(w, "late-" + late), way == 3), hum)), length));
            });
        }
        w.end();
    }
}