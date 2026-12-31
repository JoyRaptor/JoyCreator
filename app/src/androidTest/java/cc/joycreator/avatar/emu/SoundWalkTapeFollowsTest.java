package cc.joycreator.avatar.emu;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.Locale;

/** The tick "Tape follows the volume", by finger: off as it comes; on, the bands stand as high as the sound is loud; it is remembered. */
@RunWith(AndroidJUnit4.class)
public final class SoundWalkTapeFollowsTest {
    @Test public void follow() throws Exception {
        SoundWalkRig w = SoundWalkClipMarksTest.open("tape-follows");
        double[] quiet = new double[1], loud = new double[1];
        w.step("the tick is off as it comes, and the tape keeps its size", () -> {
            w.pick(w.sound("song"));
            SoundWalkClipMarksTest.Column q = SoundWalkClipMarksTest.column(w, "song", 2), l = SoundWalkClipMarksTest.column(w, "song", 6);
            quiet[0] = q.waveDp;
            loud[0] = l.waveDp;
            SoundWalkClipMarksTest.louder(w, 0.5);
            SoundWalkClipMarksTest.Column q2 = SoundWalkClipMarksTest.column(w, "song", 2), l2 = SoundWalkClipMarksTest.column(w, "song", 6);
            w.check(Math.abs(q2.waveDp - q.waveDp) <= 3 && Math.abs(l2.waveDp - l.waveDp) <= 3, "half as loud, the same size: " + q + ", " + l + " / " + q2 + ", " + l2);
            w.undo();
            SoundWalkClipMarksTest.sheet(w, false, false);
        });
        SoundWalkClipMarksTest.louder(w, 1.5);
        w.step("ticked: over the ceiling it is flat and red", () -> {
            SoundWalkClipMarksTest.sheet(w, false, true);
            w.pick(w.sound("song"));
            SoundWalkClipMarksTest.caps(w, "song", 6, "ticked, loud half at 150 %");
            SoundWalkClipMarksTest.none(w, "song", 2, "ticked, quiet half at 150 %");
            w.shot("follows-150");
        });
        w.step("ticked: the bands go with the volume", () -> {
            SoundWalkClipMarksTest.Column l15 = SoundWalkClipMarksTest.column(w, "song", 6);
            double q15 = SoundWalkClipMarksTest.column(w, "song", 2).waveDp;
            SoundWalkClipMarksTest.louder(w, 1);   // by finger: the tick is the project's own now, and Undo would take that back first
            double q1 = SoundWalkClipMarksTest.column(w, "song", 2).waveDp, l1 = SoundWalkClipMarksTest.column(w, "song", 6).waveDp;
            w.shot("follows-100");
            SoundWalkClipMarksTest.louder(w, 0.5);
            double q05 = SoundWalkClipMarksTest.column(w, "song", 2).waveDp, l05 = SoundWalkClipMarksTest.column(w, "song", 6).waveDp;
            w.shot("follows-50");
            String told = String.format(Locale.US, "quiet half %.0f, %.0f, %.0f dp and loud half %.0f, %.0f, %.0f dp at 50, 100 and 150 %%", q05, q1, q15, l05, l1, l15.waveDp);
            w.check(q05 < q1 - 4 && q1 < q15 - 2 && l05 < l1 - 4 && l1 < l15.waveDp - 1, "higher when louder: " + told);
            w.check(q05 < quiet[0] * 0.6 && l05 < loud[0] * 0.6, "far under the size it keeps without the tick (" + quiet[0] + ", " + loud[0] + "): " + told);
            w.undo();
            double back = SoundWalkClipMarksTest.column(w, "song", 6).waveDp;
            w.redo();
            double again = SoundWalkClipMarksTest.column(w, "song", 6).waveDp;
            w.check(Math.abs(back - l1) <= 2 && Math.abs(again - l05) <= 2, "Undo and Redo take the bands along: " + back + ", " + again);
        });
        w.step("ticked: a fade slopes", () -> {
            w.undo();
            w.drawer(w.sound("song"));
            w.set("Fade in", "3");
            w.closeDrawer();
            double a = SoundWalkClipMarksTest.column(w, "song", 0.7).waveDp, b = SoundWalkClipMarksTest.column(w, "song", 1.7).waveDp, c = SoundWalkClipMarksTest.column(w, "song", 3.4).waveDp;
            w.shot("follows-fade");
            w.check(a < b - 3 && b < c - 3, String.format(Locale.US, "up along the fade: %.0f, %.0f, %.0f dp", a, b, c));
            w.undo();
        });
        w.step("left and opened again: remembered", () -> {
            w.leaveAndReopen();
            w.pick(w.sound("song"));
            SoundWalkClipMarksTest.louder(w, 0.5);
            double l = SoundWalkClipMarksTest.column(w, "song", 6).waveDp;
            w.shot("reopened-50");
            w.check(l < loud[0] * 0.6, "the tape still follows the volume: " + l + " dp, " + loud[0] + " without the tick");
            SoundWalkClipMarksTest.sheet(w, true, true);
        });
        w.step("unticked: its own size again", () -> {
            SoundWalkClipMarksTest.sheet(w, true, false);
            double l = SoundWalkClipMarksTest.column(w, "song", 6).waveDp;
            w.check(Math.abs(l - loud[0]) <= 3, "as high as it was at the start: " + l + ", " + loud[0]);
        });
        SoundWalkClipMarksTest.prefs(w).edit().remove("wave_viz_followVolume").commit();
        w.end();
    }
}
