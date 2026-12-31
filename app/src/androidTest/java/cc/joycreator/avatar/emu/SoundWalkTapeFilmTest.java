package cc.joycreator.avatar.emu;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.Locale;

/** The film does not change by the tick "Tape follows the volume". */
@RunWith(AndroidJUnit4.class)
public final class SoundWalkTapeFilmTest {
    @Test public void film() throws Exception {
        SoundWalkRig w = SoundWalkClipMarksTest.open("tape-film");
        SoundWalkRig.Film[] was = new SoundWalkRig.Film[1];
        w.step("a film at one and a half, the tick off", () -> {
            SoundWalkClipMarksTest.louder(w, 1.5);
            was[0] = w.film("tick-off");
        });
        w.step("ticked", () -> SoundWalkClipMarksTest.sheet(w, false, true));
        w.step("the film is the same with the tick on", () -> {
            SoundWalkRig.Film now = w.film("tick-on");
            StringBuilder s = new StringBuilder();
            boolean ok = true;
            for (double at : new double[]{0.5, 2, 3.5, 4.5, 6, 7.5}) for (double hz : new double[]{SoundWalkRig.SONG, SoundWalkRig.HUM}) {
                double x = was[0].at(at, hz), y = now.at(at, hz);
                ok &= Math.abs(x - y) < 0.01 && x > 0.05;
                s.append(String.format(Locale.US, " %.1f s %.0f Hz: %.3f %.3f;", at, hz, x, y));
            }
            w.check(ok, "as loud everywhere, tick off and on:" + s);
            w.samePicture(was[0], now, "the tick on");
        });
        SoundWalkClipMarksTest.prefs(w).edit().remove("wave_viz_followVolume").commit();
        w.end();
    }
}
