package cc.joycreator.avatar.emu;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.util.TreeMap;

/** STATE, STU-bunchcut: the other half of {@link SoundWalkBunchFilmTest}, the film with its picture; both in one class ran out of time. */
@RunWith(AndroidJUnit4.class)
public final class SoundWalkBunchWholeTest {
    private static final int END = SoundWalkHolesTest.SECONDS * 1000;

    @Test public void whole() throws Exception {
        SoundWalkRig w = new SoundWalkRig("bunch-whole");
        w.step("the whole film: each click against its picture", () -> {
            for (SoundWalkHolesTest.Made m : SoundWalkHolesTest.bunches(w, 1, 32)) {
                long[][] parts = {{0, 9500}, {12_500, END}};
                File f = SoundWalkHolesTest.made(w, "film.mp4", (x, l) -> x.export(SoundWalkHolesTest.project(w, m, 1f, parts)));
                SoundWalkRig.Film heard = new SoundWalkRig.Film(f, false);
                TreeMap<Integer, Integer> at = SoundWalkHolesTest.clicks(heard.left, heard.rate);
                TreeMap<Integer, Double> off = new TreeMap<>();
                for (int s : new int[]{1, 9, 14, 19}) {
                    double seen = SoundWalkHolesTest.jumps(f, s > 9 ? s - 3 : s);
                    if (at.containsKey(s) && !Double.isNaN(seen)) off.put(s, at.get(s) * 1000.0 / heard.rate - seen);
                }
                SoundWalkHolesTest.told(w, "film, " + m.name + ", 9.5 to 12.5 s cut out: the click against its picture", off, 4, SoundWalkHolesTest.MAY + 1000.0 / SoundWalkHolesTest.FPS);
            }
        });
        w.end();
    }
}
