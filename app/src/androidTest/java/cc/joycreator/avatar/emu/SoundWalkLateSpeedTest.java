package cc.joycreator.avatar.emu;

import static cc.joycreator.avatar.emu.SoundWalkLateSoundTest.address;
import static cc.joycreator.avatar.emu.SoundWalkLateSoundTest.exported;
import static cc.joycreator.avatar.emu.SoundWalkLateSoundTest.film;
import static cc.joycreator.avatar.emu.SoundWalkLateSoundTest.held;
import static cc.joycreator.avatar.emu.SoundWalkLateSoundTest.project;
import static cc.joycreator.avatar.emu.SoundWalkLateSoundTest.way;

import android.net.Uri;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.TreeMap;

/** STATE, STU-latesound: {@link SoundWalkLateSoundTest}'s films, slower and faster. */
@RunWith(AndroidJUnit4.class)
public final class SoundWalkLateSpeedTest {
    @Test public void speeds() throws Exception {
        SoundWalkRig w = new SoundWalkRig("latesound-speed");
        Uri hum = address(w, film(w, "hum"), false), whole = address(w, film(w, "late-0"), false);
        for (float speed : new float[]{0.5f, 1.5f}) w.step("the export's sound, speed " + speed, () -> {
            TreeMap<Integer, Double> right = exported(w, project(w, speed, way(0, whole, hum)));
            w.check(right.size() == 19, "in time, speed " + speed + ": " + right.size() + " clicks");
            for (int late : new int[]{170, 340}) for (boolean picked : new boolean[]{false, true})
                held(w, late + " ms late, " + (picked ? "picked" : "a file") + ", one clip, speed " + speed, late, right,
                        exported(w, project(w, speed, way(0, address(w, film(w, "late-" + late), picked), hum))));
        });
        w.end();
    }
}