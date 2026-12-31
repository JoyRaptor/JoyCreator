package cc.joycreator.avatar.emu;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.audio.live.LaneMixer;
import com.fadcam.ui.faditor.audio.live.LiveLanesSetting;

import org.junit.Test;
import org.junit.runner.RunWith;

/**
 * STATE: what the preview plays, against what is set and what the film gives. One sound at half with 2 s of fade-in, the other all to the
 * right with an echo and ended at 5 s; played by the Play button. Then the first one sent to a group at half its volume: played on from
 * the middle, and all in one mix as a project of many sounds plays. What each player gives is written down behind its last step; the
 * loudspeaker itself is not listened to.
 */
@RunWith(AndroidJUnit4.class)
public final class SoundWalkPreviewTest {
    private static final double RIGHT = Math.sqrt(2);

    @Test public void preview() throws Exception {
        SoundWalkRig w = new SoundWalkRig("preview");
        String mode = LiveLanesSetting.mode(w.app);
        double echo = RIGHT * SoundWalkRig.echoed(SoundWalkRig.HUM);
        try {
            w.listenIn();
            w.open(w.project());
            w.step("set by finger", () -> {
                w.cutOff("hum", 5);
                w.goTo(3);
                w.drawer(w.sound("song"));
                w.set("Level", "50");
                w.set("Fade in", "2");
                w.closeDrawer();
                w.drawer(w.sound("hum"));
                w.set("Pan", "100");
                w.tab("Effects");
                w.addEffect("Echo");
                w.leaveEffects();
                w.say("INFO  " + w.told() + w.cardsTold("hum"));
            });
            w.step("played from the start", () -> {
                w.play(0, 7.6);
                w.playedLevel("song", "song fades in to half", SoundWalkRig.SONG, SoundWalkRig.SONG_AT, false, new double[]{0.5, 1, 1.5, 3, 5, 7}, new double[]{0.125, 0.25, 0.375, 0.5, 0.5, 0.5});
                w.playedLevel("hum", "hum on the right with its echo", SoundWalkRig.HUM, SoundWalkRig.HUM_AT, true, new double[]{0.15, 3, 4.5}, new double[]{RIGHT, echo, echo});
                w.playedLevel("hum", "hum not on the left", SoundWalkRig.HUM, SoundWalkRig.HUM_AT, false, new double[]{1, 3, 4.5}, new double[]{0, 0, 0});
                double after = w.played("hum", 6, SoundWalkRig.HUM, true);
                w.check(Double.isNaN(after) || after < 0.01, "hum plays nothing after its end at 5 s: " + after);
            });
            w.step("song in a group at half its volume, played on from the middle", () -> {
                w.goTo(3);
                w.drawer(w.sound("song"));
                w.tap("Make a new group and send this sound to it");
                w.slide("Group", 0.25);
                w.shot("group");
                w.closeDrawer();
                w.say("INFO  " + w.timeline().getAudioGroups().toJson());
                w.play(3, 7);
                double g = w.timeline().getAudioGroups().groups().get(0).getVolume();
                w.playedLevel("song", "song at its own half and the group's", SoundWalkRig.SONG, SoundWalkRig.SONG_AT, false, new double[]{3.5, 5, 6.5}, new double[]{0.5 * g, 0.5 * g, 0.5 * g});
            });
            w.step("hum in the group too, and the group muted", () -> {
                w.goTo(3);
                w.drawer(w.sound("hum"));
                w.tap("Send to Group 1");
                w.closeDrawer();
                w.drawer(w.sound("song"));
                w.tap("Silence everything in Group 1");
                w.shot("group-muted");
                w.check(w.timeline().getAudioGroups().groups().get(0).isMuted(), "the group is muted: " + w.timeline().getAudioGroups().toJson());
                w.closeDrawer();
                w.play(3, 5);
                w.playedLevel("song", "song, which has a fade, silent with its group", SoundWalkRig.SONG, SoundWalkRig.SONG_AT, false, new double[]{3.5, 4.5}, new double[]{0, 0});
                w.playedLevel("hum", "hum, which has none, silent with its group", SoundWalkRig.HUM, SoundWalkRig.HUM_AT, true, new double[]{3.5, 4.5}, new double[]{0, 0});
                w.undo();
                w.check(!w.timeline().getAudioGroups().groups().get(0).isMuted(), "one Undo opens the group again");
                w.undo();
                w.check(w.timeline().getAudioGroups().members("g1").size() == 1, "the next takes hum out of it: " + w.timeline().getAudioGroups().toJson());
            });
            w.step("in the film", () -> {
                double g = w.timeline().getAudioGroups().groups().get(0).getVolume();
                SoundWalkRig.Film f = w.film("stacked");
                w.level(f, "song", SoundWalkRig.SONG, SoundWalkRig.SONG_AT, new double[]{0.5, 1, 1.5, 3, 5, 7}, new double[]{0.125 * g, 0.25 * g, 0.375 * g, 0.5 * g, 0.5 * g, 0.5 * g});
                double[] at = {0.15, 3, 4.5, 6}, want = {RIGHT, echo, echo, 0};
                StringBuilder s = new StringBuilder();
                boolean ok = true;
                for (int i = 0; i < at.length; i++) {
                    double r = f.at(at[i], SoundWalkRig.HUM, true) / SoundWalkRig.HUM_AT, l = f.at(at[i], SoundWalkRig.HUM) / SoundWalkRig.HUM_AT;
                    ok &= Math.abs(r - want[i]) < 0.09 && l < SoundWalkRig.GONE;
                    s.append(String.format(java.util.Locale.US, " %.2f s: %.2f %.2f (set 0 %.2f)", at[i], l, r, want[i]));
                }
                w.check(ok, "hum, left and right side:" + s);
            });
            w.step("the same in one mix", () -> {
                LiveLanesSetting.setMode(w.app, "on");
                w.leaveAndReopen();
                int n = LaneMixer.RATE * 9;
                double[][] x = new double[2][n];
                boolean[] there = new boolean[n];
                LaneMixer.debugTap = (from, stereo, frames) -> {
                    for (int i = 0; i < frames; i++) if (from + i >= 0 && from + i < n) {
                        x[0][(int) from + i] = stereo[i * 2];
                        x[1][(int) from + i] = stereo[i * 2 + 1];
                        there[(int) from + i] = true;
                    }
                };
                w.play(0, 7.6);
                LaneMixer.debugTap = null;
                w.check(there[LaneMixer.RATE * 7], "the mix was played as far as 7 s");
                int still = 0, first = -1;
                for (int i = 0; i < LaneMixer.RATE / 2; i++) if (Math.abs(x[1][i]) > 0.003) { if (first < 0) first = i; } else still++;
                w.say("INFO  hum is first heard in the mix " + first * 1000L / LaneMixer.RATE + " ms in; " + still * 1000L / LaneMixer.RATE + " ms of the first 500 are silent");
                double g = w.timeline().getAudioGroups().groups().get(0).getVolume();
                mixed(w, "song", x[0], SoundWalkRig.SONG, SoundWalkRig.SONG_AT, new double[]{0.5, 1, 1.5, 3, 5, 7}, new double[]{0.125 * g, 0.25 * g, 0.375 * g, 0.5 * g, 0.5 * g, 0.5 * g});
                mixed(w, "hum on the right", x[1], SoundWalkRig.HUM, SoundWalkRig.HUM_AT, new double[]{0.15, 3, 4.5, 6}, new double[]{RIGHT, echo, echo, 0});
                mixed(w, "hum on the left", x[0], SoundWalkRig.HUM, SoundWalkRig.HUM_AT, new double[]{1, 3, 4.5}, new double[]{0, 0, 0});
            });
        } finally {
            LaneMixer.debugTap = null;
            SoundWalkRig.listenOff();
            LiveLanesSetting.setMode(w.app, mode);
        }
        w.end();
    }

    private static void mixed(SoundWalkRig w, String what, double[] x, double hz, double full, double[] at, double[] want) {
        StringBuilder s = new StringBuilder();
        boolean ok = true;
        for (int i = 0; i < at.length; i++) {
            double got = SoundWalkRig.pitch(x, LaneMixer.RATE, at[i], hz) / full;
            ok &= want[i] == 0 ? got < SoundWalkRig.GONE : Math.abs(got - want[i]) <= SoundWalkRig.LEVEL_TOLERANCE;
            s.append(String.format(java.util.Locale.US, " %.2f s: %.2f (set %.2f)", at[i], got, want[i]));
        }
        w.check(ok, "one mix, " + what + ":" + s);
    }
}
