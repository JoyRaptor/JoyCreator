import com.fadcam.ui.faditor.compositor.GaplessEligibility;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.Timeline;

/**
 * STU-F7 (Note 9, 11-28): a project of ONE clip, ping-ponged and extended to 22 s, previewed forward 0-17.9 s and then
 * forward again, never backward. The true reverse leg is the gapless engine's; it required two or more clips (its first
 * job, 07-02, was crossing cuts), so a lone looped clip always fell back to the legacy forward replay.
 */
public class GaplessEligibilityTest {
    static int pass = 0, fail = 0;
    static void check(boolean ok, String name) { if (ok) pass++; else { fail++; System.out.println("FAIL " + name); } }

    static Clip clip(long durMs) {
        Clip c = new Clip(null, 600_000);
        c.setInPointMs(0);
        c.setOutPointMs(durMs);
        return c;
    }

    public static void main(String[] args) {
        GaplessEligibility.ReversedReady baked = c -> true;
        GaplessEligibility.ReversedReady notYet = c -> false;

        Timeline one = new Timeline();
        Clip pong = clip(18_000);
        pong.setLoopMode(Clip.LOOP_MODE_PING_PONG);
        pong.setLoopAfterMs(4_000);
        one.addClip(pong);
        check(GaplessEligibility.eligible(one, baked), "one ping-pong clip with its reverse baked plays on the engine (backward leg)");
        check(!GaplessEligibility.eligible(one, notYet), "not yet baked: the forward fallback, until the bake lands");

        Timeline loop = new Timeline();
        Clip normal = clip(10_000);
        normal.setLoopMode(Clip.LOOP_MODE_NORMAL);
        normal.setLoopAfterMs(5_000);
        loop.addClip(normal);
        check(GaplessEligibility.eligible(loop, baked), "one looped clip plays its repeats on the engine too");

        Timeline plain = new Timeline();
        plain.addClip(clip(10_000));
        check(!GaplessEligibility.eligible(plain, baked), "one plain clip keeps today's path (nothing to gain)");

        Timeline two = new Timeline();
        two.addClip(clip(5_000));
        two.addClip(clip(5_000));
        check(GaplessEligibility.eligible(two, baked), "two plain clips: as before");

        Timeline film = new Timeline();
        for (int i = 0; i < 4; i++) film.addClip(clip(3_000));
        check(GaplessEligibility.runsOn(film), "a film whose clips sound alike runs on through its cuts");
        film.getClip(2).setSpeedMultiplier(2f);
        check(!GaplessEligibility.runsOn(film), "one clip at another speed: played out at each cut, or the new speed comes late (12.2 s of film in 10 s, Note 9, 12-23)");
        for (int i = 0; i < 4; i++) film.getClip(i).setSpeedMultiplier(2f);
        check(GaplessEligibility.runsOn(film), "all at one speed: it runs on");
        film.getClip(1).setPan(-0.5f);
        check(!GaplessEligibility.runsOn(film), "one clip to one side: played out");
        film.getClip(1).setPan(0f);
        film.getClip(3).setChannelMode(1);
        check(!GaplessEligibility.runsOn(film), "one clip with another channel choice: played out");
        film.getClip(3).setChannelMode(0);
        film.getClip(0).getOrCreateAudioFx();
        check(GaplessEligibility.runsOn(film), "an empty card stack is no card");
        film.getClip(0).setPanKeys(new java.util.TreeMap<>(java.util.Collections.singletonMap(500L, 0.5f)));
        check(!GaplessEligibility.runsOn(film), "pan keys: played out");

        try {
            String src = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(
                    "app/src/main/java/com/fadcam/ui/faditor/compositor/MasterPlaybackEngine.java")), "UTF-8");
            check(src.contains("GaplessEligibility.eligible("), "the engine decides by this rule");
            check(src.contains("GaplessEligibility.runsOn(timeline)"), "and by the second one whether it runs on through the cuts");
            String act = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(
                    "app/src/main/java/com/fadcam/ui/faditor/FaditorEditorActivity.java")), "UTF-8");
            int ext = act.indexOf("private void extendLoop(long deltaMs)");
            int next = act.indexOf("// ── Move drawer", ext);
            check(ext > 0 && next > ext && act.substring(ext, next).contains("refreshTotalTimeDisplay()"),
                    "extending a loop updates the total time (it read 00:18 beside a 22 s clip)");
            check(act.contains("&& !playerManager.isGapless()) {")
                    && act.contains("if (clip.isLoopModeLooping() && playerManager.isGapless()) {"),
                    "at the end of an engine-played ping-pong the playlist has ended: no seek back to 0 (it restarted the clip at 22 s)");
        } catch (java.io.IOException e) { check(false, "read sources: " + e); }

        System.out.println("GaplessEligibility: " + pass + " passed, " + fail + " failed");
        System.exit(fail == 0 ? 0 : 1);
    }
}
