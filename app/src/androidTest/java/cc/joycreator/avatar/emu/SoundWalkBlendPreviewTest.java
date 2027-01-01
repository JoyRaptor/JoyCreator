package cc.joycreator.avatar.emu;

import android.os.SystemClock;

import androidx.media3.common.Player;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.util.Locale;

/** STATE: the sound under transitions (STU-transfade) in the preview: played through, from inside, paused and gone on, muted, two in a row. */
@RunWith(AndroidJUnit4.class)
public final class SoundWalkBlendPreviewTest extends BlendWalk {
    @Test public void preview() throws Exception {
        SoundWalkRig w = new SoundWalkRig("blend-preview");
        w.project();
        File a = heard(w, "a", A, false), b = heard(w, "b", B, false);
        listen();
        try {
            // A blend of 4 s: this emulator needs up to a second from a player's start to its sound, a blend of 1 s was over by then.
            w.open(project(w, 4000, clip(a, 0, 7000, 1f), clip(b, 1000, 8000, 1f)));
            w.step("played through the blend", () -> {
                play(w, 1, 8.5);
                w.shot("played");
                secondIs(w, "the second clip comes up under the blend", B, new double[]{4, 4.4, 4.8, 5.2, 5.6, 6, 6.4}, new double[]{0.25, 0.35, 0.45, 0.55, 0.65, 0.75, 0.85});
                firstIs(w, "the first goes down, and the film's own player is at full after it", true);
                handOver(w, 3, 7, 1);
                inPlace(w, 6.95, true);
                boolean late = false;
                for (double[] x : seen) late |= x[0] > 7.3 && x[2] > 0;
                w.check(!late, "the second clip's start is not played on past the blend");
                silentNow(w, "after it");
            });
            w.step("play pressed in the middle of the blend", () -> {
                play(w, 4, 8);
                secondIs(w, "the second clip from there on", B, new double[]{4.8, 5, 5.2, 5.6, 6, 6.4, 6.6}, new double[]{0.45, 0.5, 0.55, 0.65, 0.75, 0.85, 0.9});
                inPlace(w, 6.95, true);
            });
            w.step("the second clip muted", () -> {
                w.pickClip(1);
                w.tap(R.id.tool_mute);
                w.tap(R.id.volume_drawer_icon);
                w.tap(R.id.volume_drawer_close);
                w.check(SoundWalkRig.ui(() -> w.timeline().getClip(1).isAudioMuted()), "muted");
                play(w, 2, 6.5);
                w.check(second(5, B) < 0.02, "it is not heard: " + second(5, B));
                firstIs(w, "the first stays at full through the blend", false);
            });
        } finally {
            SoundWalkRig.listenOff();
            w.end();
        }
    }

    /** A blend of 6 s from 1.5 s on, so that a slow machine has time for the second sound before the pause and after it. */
    @Test public void previewPaused() throws Exception {
        SoundWalkRig w = new SoundWalkRig("blend-preview-paused");
        w.project();
        File a = heard(w, "a", A, false), b = heard(w, "b", B, false);
        listen();
        try {
            w.open(project(w, 6000, clip(a, 0, 7500, 1f), clip(b, 0, 8000, 1f)));
            w.step("paused in the middle of the blend, then on", () -> {
                play(w, 0.5, 4);
                Emu.sleep(600);
                w.shot("paused");
                secondIs(w, "it was heard", B, new double[]{2.4, 2.7, 3, 3.3, 3.6, 3.9}, new double[]{0.15, 0.2, 0.25, 0.3, 0.35, 0.4});
                silentNow(w, "paused");
                double at = SoundWalkRig.ui(() -> w.strip().getPlayheadPositionMs()) / 1000.0;
                w.check(at > 1.6 && at < 5, "paused inside the blend: " + at);
                w.check(!SoundWalkRig.ui(() -> first(w).isPlaying() || first(w).getPlayWhenReady()), "the first clip's sound rests too");
                StringBuilder on = new StringBuilder();
                boolean[] firstOn = new boolean[1];
                w.tap(R.id.btn_play_pause);
                long end = SystemClock.uptimeMillis() + 30_000;
                for (double head = at; head < 7.7 && SystemClock.uptimeMillis() < end; SystemClock.sleep(40)) head = SoundWalkRig.ui(() -> {
                    double now = w.strip().getPlayheadPositionMs() / 1000.0;
                    Player p = headPlayer(w);
                    if (now < 7.4) {
                        firstOn[0] |= first(w).isPlaying() && first(w).getVolume() > 0.02f;
                        on.append(String.format(Locale.US, " %.2f s: first %s, second %s;", now, first(w).isPlaying(), p == null ? "none" : p.isPlaying()));
                    }
                    return now;
                });
                w.check(SoundWalkRig.ui(() -> w.strip().getPlayheadPositionMs() >= 7700), "it plays on");
                w.check(firstOn[0], "the first goes on inside the blend:" + on);
                // later than any sound before the pause
                secondIs(w, "the second goes on inside the blend", B, new double[]{5.1, 5.4, 5.7, 6, 6.3, 6.6, 6.9, 7.2}, new double[]{0.6, 0.65, 0.7, 0.75, 0.8, 0.85, 0.9, 0.95});
                w.tap(R.id.btn_play_pause);
                silentNow(w, "played out of it");
            });
        } finally {
            SoundWalkRig.listenOff();
            w.end();
        }
    }

    /** Three clips, blends of 3 s at 2 and 6 s: the third clip's sound can be made ready only 1 s before its blend. */
    @Test public void previewTwoInARow() throws Exception {
        SoundWalkRig w = new SoundWalkRig("blend-preview-two");
        w.project();
        File a = heard(w, "a", A, false), b = heard(w, "b", B, false), c = heard(w, "c", C, false);
        listen();
        try {
            w.open(project(w, 3000, clip(a, 0, 5000, 1f), clip(b, 1000, 8000, 1f), clip(c, 1000, 7000, 1f)));
            w.step("played through both blends", () -> {
                play(w, 0.5, 10);
                secondIs(w, "the second clip comes up under the first blend", B, new double[]{2.9, 3.2, 3.5, 3.8, 4.1, 4.4, 4.7},
                        new double[]{0.3, 0.4, 0.5, 0.6, 0.7, 0.8, 0.9});
                secondIs(w, "the third clip comes up under the second", C, new double[]{6.9, 7.2, 7.5, 7.8, 8.1, 8.4, 8.7},
                        new double[]{0.3, 0.4, 0.5, 0.6, 0.7, 0.8, 0.9});
                StringBuilder s = new StringBuilder();
                boolean ok = true;
                int one = 0, two = 0;
                for (double[] x : seen) {
                    boolean in1 = x[0] > 2.1 && x[0] < 4.95, in2 = x[0] > 6.1 && x[0] < 8.95;
                    if (!in1 && !in2 && !(x[0] < 1.9 || x[0] > 5.3 && x[0] < 5.9 || x[0] > 9.3)) continue;
                    double want = in1 ? (5 - x[0]) / 3 : in2 ? (9 - x[0]) / 3 : 1;
                    if (in1 && x[2] > 0) one++;
                    if (in2 && x[2] > 0) two++;
                    // a second sound that is not ready yet leaves the first at full, and then it slides down
                    boolean near = Math.abs(x[1] - want) <= 0.15 || (in1 || in2) && x[2] == 0 && x[1] >= want && x[1] <= 1.02;
                    ok &= near;
                    if (!near) s.append(String.format(Locale.US, " %.2f s: %.2f (should be %.2f);", x[0], x[1], want));
                }
                w.check(ok && one > 2 && two > 2, "the clip before goes down in each, at full between and after, " + one + " and " + two + " looks:" + s);
                handOver(w, 2, 5, 1);
                handOver(w, 6, 9, 1);
                silentNow(w, "after both");
            });
        } finally {
            SoundWalkRig.listenOff();
            w.end();
        }
    }

    @Test public void previewFromAPicture() throws Exception {
        SoundWalkRig w = new SoundWalkRig("blend-preview-picture");
        w.project();
        File b = heard(w, "b", B, false);
        listen();
        try {
            w.open(project(w, true, picture(w), clip(b, 1000, 6000, 1f)));
            w.step("played from a picture into a film", () -> {
                play(w, 1, 5);
                secondIs(w, "the film comes up under the blend", B, new double[]{3.25, 3.5, 3.75}, new double[]{0.25, 0.5, 0.75});
                inPlace(w, 3.95, false);   // one film alone: that the emulator can carry
                silentNow(w, "after it");
            });
        } finally {
            SoundWalkRig.listenOff();
            w.end();
        }
    }
}
