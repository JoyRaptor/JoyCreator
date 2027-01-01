package cc.joycreator.avatar.emu;

import android.net.Uri;
import android.os.SystemClock;

import androidx.media3.common.Player;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.ui.faditor.compositor.AudioClipPreviewPlayer;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.Transition;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** MEASURE: the second clip's sound in the preview (STU-transfade): is it in step, and does it hold up the picture? */
@RunWith(AndroidJUnit4.class)
public final class SoundWalkBlendStepTest extends BlendWalk {
    /**
     * How far from the playhead, at the same moment: the picture drawn of the first film, the picture drawn of the second, the second
     * clip's sound, and a sound of a lane that starts inside the blend (at 5 s), which the app plays by other code. Judged on a phone
     * only. The cloud's emulator keeps nothing in step: in one run the second clip's sound was up to 810 ms behind the playhead and a
     * lane's sound, which is not this row's, 864 ms ahead; in another the second was within 321 ms of its own moving picture.
     */
    private void inStep(SoundWalkRig w, String what, File a, File b, Transition.Type type) throws Exception {
        FaditorProject p = project(w, 0, clip(a, 0, 7000, 1f), clip(b, 1000, 8000, 1f));
        p.getTimeline().addTransition(new Transition(type, 4000, 0));
        p.getTimeline().getAudioClips().get(0).setOffsetMs(5000);
        w.open(p);
        w.goTo(1);
        Emu.sleep(1500);
        java.util.concurrent.atomic.AtomicLong drawn = new java.util.concurrent.atomic.AtomicLong(-1);
        Player[] tapped = new Player[1];
        StringBuilder s = new StringBuilder();
        List<Double> sounds = new ArrayList<>(), apart = new ArrayList<>();
        w.tap(R.id.btn_play_pause);
        long end = SystemClock.uptimeMillis() + 60_000, began = SystemClock.uptimeMillis();
        double at = 0;
        while (SystemClock.uptimeMillis() < end && at < 7.5) {
            at = SoundWalkRig.ui(() -> {
                double head = w.strip().getPlayheadPositionMs();
                androidx.media3.exoplayer.ExoPlayer film = (androidx.media3.exoplayer.ExoPlayer) SoundWalkRig.get(SoundWalkRig.get(w.a, "playerManager"), "player");
                androidx.media3.exoplayer.ExoPlayer next = (androidx.media3.exoplayer.ExoPlayer) SoundWalkRig.get(w.a, "glTransitionNextPlayer");
                if (next != null && next != tapped[0]) {
                    tapped[0] = next;
                    drawn.set(-1);
                    next.setVideoFrameMetadataListener((us, releaseNs, format, media) -> drawn.set(us / 1000));
                }
                if (head > 2900 && head < 7000) {
                    com.fadcam.ui.faditor.player.DrawnFrame tap = com.fadcam.ui.faditor.player.DrawnFrame.peek(film);
                    long one = tap == null ? -1 : tap.positionMs(film);
                    Player second = headPlayer(w);
                    double sound = second != null && second.isPlaying() ? ((AudioClipPreviewPlayer) SoundWalkRig.get(SoundWalkRig.get(w.a, "blendHead"),
                            "player")).getCurrentPosition() - 1000 - (head - 3000) : Double.NaN;
                    double picture = next != null && drawn.get() >= 0 ? drawn.get() - 1000 - (head - 3000) : Double.NaN, lane = Double.NaN;
                    List<?> lanes = (List<?>) SoundWalkRig.get(w.a, "audioPlayers");
                    if (!lanes.isEmpty() && lanes.get(0) != null && ((com.fadcam.ui.faditor.audio.live.LanePlayer) lanes.get(0)).isPlaying())
                        lane = ((com.fadcam.ui.faditor.audio.live.LanePlayer) lanes.get(0)).getCurrentPosition() - (head - 5000);
                    if (!Double.isNaN(sound)) sounds.add(sound);
                    if (!Double.isNaN(sound) && !Double.isNaN(picture)) apart.add(sound - picture);
                    s.append(String.format(Locale.US, " %.2f s (clock %d): %s/%s/%s/%s;", head / 1000, SystemClock.uptimeMillis() - began,
                            one < 0 ? "-" : ms(one - head), ms(picture), ms(sound), ms(lane)));
                }
                if (head >= 7500) w.a.findViewById(R.id.btn_play_pause).performClick();
                return head / 1000;
            });
            SystemClock.sleep(60);
        }
        w.say("INFO  " + w.walk + ": " + what + ", ms from the playhead: first picture/second picture/second sound/lane's sound:" + s);
        w.check(!sounds.isEmpty(), what + ": the second clip's sound played");
        if (!emulator()) {
            double off = 0, from = 0;
            for (double d : sounds) off = Math.max(off, Math.abs(d));
            for (double d : apart) from = Math.max(from, Math.abs(d));
            w.check(off <= 300, what + ": the second clip's sound stays within 300 ms of the playhead: " + Math.round(off));
            if (type != Transition.Type.CROSS_DISSOLVE) w.check(!apart.isEmpty() && from <= 300,
                    what + ": and of its own moving picture, " + apart.size() + " looks: " + Math.round(from));
        }
        SoundWalkRig.ui(() -> { w.a.finish(); return null; });   // its players go before the next one opens
        Emu.sleep(3000);
    }

    @Test public void inStep() throws Exception {
        SoundWalkRig w = new SoundWalkRig("blend-step");
        w.project();
        File a = heard(w, "a", A, false), b = heard(w, "b", B, false);
        File as = sized(w, a, "TEST_blend_a_small.mp4", 180), bs = sized(w, b, "TEST_blend_b_small.mp4", 180);
        try {
            w.step("dissolve, 640x360", () -> inStep(w, "dissolve, 640x360", a, b, Transition.Type.CROSS_DISSOLVE));
            w.step("dissolve, 320x180", () -> inStep(w, "dissolve, 320x180", as, bs, Transition.Type.CROSS_DISSOLVE));
            w.step("wipe, 640x360", () -> inStep(w, "wipe, 640x360", a, b, Transition.Type.WIPE_LEFT));
            w.step("wipe, 320x180", () -> inStep(w, "wipe, 320x180", as, bs, Transition.Type.WIPE_LEFT));
            if (!emulator()) {
                File al = sized(w, a, "TEST_blend_a_large.mp4", 1080), bl = sized(w, b, "TEST_blend_b_large.mp4", 1080);
                w.step("dissolve, 1920x1080", () -> inStep(w, "dissolve, 1920x1080", al, bl, Transition.Type.CROSS_DISSOLVE));
                w.step("wipe, 1920x1080", () -> inStep(w, "wipe, 1920x1080", al, bl, Transition.Type.WIPE_LEFT));
            }
        } finally {
            w.end();
        }
    }

    /** One play towards the cut, 5.5 to 8.9 s. {holds of 16 ms or more, longest of them in ms, real ms for half a second of film, ms to make the player}. */
    private double[] turn(SoundWalkRig w, String what, boolean on) throws Exception {
        SoundWalkRig.ui(() -> { w.timeline().getClip(1).setAudioMuted(!on); return null; });
        w.goTo(4);
        Emu.sleep(2500);
        com.fadcam.ui.faditor.timeline.EditorTimelineView strip = w.strip();
        List<String> held = new ArrayList<>();
        long[] began = new long[1];
        String[] who = {""};
        double[] got = new double[4], from = new double[2], to = new double[2];   // {head ms, clock ms}
        boolean[] run = {true}, made = new boolean[1];
        android.view.Choreographer.FrameCallback[] next = new android.view.Choreographer.FrameCallback[1];
        SoundWalkRig.ui(() -> {
            next[0] = ns -> {
                double head = strip.getPlayheadPositionMs();
                if (head >= 5500 && from[1] == 0) { from[0] = head; from[1] = SystemClock.uptimeMillis(); }
                if (head >= 8900 && to[1] == 0) { to[0] = head; to[1] = SystemClock.uptimeMillis(); }
                if (run[0]) android.view.Choreographer.getInstance().postFrameCallback(next[0]);
            };
            android.view.Choreographer.getInstance().postFrameCallback(next[0]);
            android.os.Looper.getMainLooper().setMessageLogging(line -> {
                if (line.startsWith(">")) { began[0] = System.nanoTime(); who[0] = line; return; }
                if (began[0] == 0) return;
                double ms = (System.nanoTime() - began[0]) / 1e6;
                if (who[0].contains("BlendHeadSound")) { made[0] = true; got[3] = Math.max(got[3], ms); return; }
                if (from[1] == 0 || to[1] != 0 || ms < 16) return;
                got[0]++;
                got[1] = Math.max(got[1], ms);
                held.add(String.format(Locale.US, "%04.0f ms at %.2f s %s", ms, strip.getPlayheadPositionMs() / 1000.0,
                        who[0].replaceFirst("^>+ Dispatching to ", "").replaceAll("\\{[0-9a-f]+\\}|@[0-9a-f]+", "")));
            });
            return null;
        });
        w.tap(R.id.btn_play_pause);
        boolean through = SoundWalkRig.until(60_000, () -> to[1] != 0);
        SoundWalkRig.ui(() -> {
            android.os.Looper.getMainLooper().setMessageLogging(null);
            run[0] = false;
            w.a.findViewById(R.id.btn_play_pause).performClick();
            return null;
        });
        w.check(through, what + ": it came to the cut");
        w.check(made[0] == on, what + ": a second sound was made: " + made[0]);
        got[2] = (to[1] - from[1]) / (to[0] - from[0]) * 500;
        java.util.Collections.sort(held, java.util.Collections.reverseOrder());
        w.say(String.format(Locale.US, "INFO  blend-turn: %s: %.0f holds, longest %.0f ms, half a second of film took %.0f ms, the player made in %.0f ms; %s",
                what, got[0], got[1], got[2], got[3], held.subList(0, Math.min(3, held.size()))));
        return got;
    }

    /** With the second sound and without it (the second clip muted: then nothing of it is made), by turns in one process. */
    @Test public void turnAbout() throws Exception {
        SoundWalkRig w = new SoundWalkRig("blend-turn");
        w.project();
        File a = heard(w, "a", A, false), film = again(w, sized(w, a, "TEST_blend_a_large.mp4", 1080), "TEST_blend_long.mp4", 40);
        try {
            w.open(project(w, true, new Clip("one", Uri.fromFile(film), 0, 10_000, 328_000), new Clip("two", Uri.fromFile(film), 200_000, 210_000, 328_000)));
            w.step("by turns", () -> {
                turn(w, "first play, not counted", false);
                double[][] sum = new double[2][4];
                int turns = emulator() ? 4 : 12;   // a slow cloud machine runs out of its quarter of an hour with twelve
                for (int i = 0; i < turns; i++) {
                    int on = i % 4 == 0 || i % 4 == 3 ? 1 : 0;   // on off off on: what gets slower or faster meanwhile falls on both
                    double[] g = turn(w, (on == 1 ? "ON " : "OFF") + " " + (i + 1), on == 1);
                    sum[on][0] += g[0];
                    sum[on][1] = Math.max(sum[on][1], g[1]);
                    sum[on][2] += g[2] * 2 / turns;
                    sum[on][3] = Math.max(sum[on][3], g[3]);
                }
                w.say(String.format(Locale.US, "INFO  blend-turn: all: ON %.0f holds, longest %.0f ms, half a second in %.0f ms, player at most %.0f ms; OFF %.0f holds, longest %.0f ms, half a second in %.0f ms",
                        sum[1][0], sum[1][1], sum[1][2], sum[1][3], sum[0][0], sum[0][1], sum[0][2]));
                w.check(sum[1][0] <= sum[0][0] * 1.25, "no more than a quarter more held moments");
                w.check(sum[1][1] <= 2 * sum[0][1], "no hold more than twice the other side's longest");
                if (sum[1][1] > sum[0][1]) w.say("INFO  " + w.walk + ": the longest hold was with the second sound; of two equal sides one has it half the time");
            });
        } finally {
            w.end();
            film.delete();
        }
    }
}
