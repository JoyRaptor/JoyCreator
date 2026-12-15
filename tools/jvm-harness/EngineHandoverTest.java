import com.fadcam.ui.faditor.player.EngineHandover;

/**
 * STU-8d (B-1, the engine switch): when the gapless engine takes over from the old single-clip player, the old player
 * stops, the engine goes on from the old player's clip and moment, and it plays on only if the old player was playing.
 * Before, the rebuild left the old player as it was: playing under the engine with its sound, and pause reached only the
 * engine (the owner's "pause ignored" and "plays on after pause"); with no place to resume, the engine sat at the start.
 * The old rule is the control. Source pins: every place the engine takes over stops the old player (three of the four
 * did; the rebuild did not), and pause reaches the old player.
 *
 *   bash tools/jvm-harness/run-enginehandover.sh
 */
public class EngineHandoverTest {
    static int pass = 0, fail = 0;

    static void check(String name, boolean ok) {
        if (ok) { pass++; System.out.println("ok   " + name); }
        else { fail++; System.out.println("FAIL " + name); }
    }

    public static void main(String[] args) throws Exception {
        // ── a background rebuild while the old player plays (a reversed clip's bake lands): no place asked ───────────
        EngineHandover.Plan p = EngineHandover.plan(true, true, "clip-2", 4_200, null, 0, false);
        check("the old player stops when the engine takes over", p.stopOldPlayer);
        check("the engine goes on in the old player's clip", "clip-2".equals(p.homeClipId));
        check("at the old player's moment", p.homeMs == 4_200);
        check("and plays on, as the old player did", p.play);
        EngineHandover.Plan o = EngineHandover.oldPlan(true, true, "clip-2", 4_200, null, 0, false);
        check("the old rule is the control: the old player went on playing under the engine", !o.stopOldPlayer);
        check("and the engine sat at the film's start, paused", o.homeClipId == null && !o.play);

        // ── the same while the user had paused ───────────────────────────────────────────────────────────────────
        EngineHandover.Plan q = EngineHandover.plan(true, false, "clip-2", 4_200, null, 0, false);
        check("after the user's pause the engine takes over paused", !q.play && q.stopOldPlayer);
        check("on the paused moment", "clip-2".equals(q.homeClipId) && q.homeMs == 4_200);

        // ── a caller that names the place (STU-5o: the playhead's own frame) ───────────────────────────────────────
        EngineHandover.Plan r = EngineHandover.plan(true, false, "clip-2", 4_200, "clip-3", 900, false);
        check("a place the caller names wins", "clip-3".equals(r.homeClipId) && r.homeMs == 900);
        check("and the old player still stops", r.stopOldPlayer);

        // ── an engine that was already in charge: the caller's word, nothing else to stop ──────────────────────────
        EngineHandover.Plan s = EngineHandover.plan(false, false, null, 0, "clip-1", 300, true);
        check("a rebuild of a running engine resumes where asked and as asked",
                "clip-1".equals(s.homeClipId) && s.homeMs == 300 && s.play && !s.stopOldPlayer);
        EngineHandover.Plan t = EngineHandover.plan(true, true, "clip-1", -40, null, 0, false);
        check("a position before the in-point is the in-point", t.homeMs == 0);

        // ── source pins ────────────────────────────────────────────────────────────────────────────────────────
        String m = read("app/src/main/java/com/fadcam/ui/faditor/player/FaditorPlayerManager.java");
        int sites = 0, stopping = 0, from = 0;
        while (true) {
            int at = m.indexOf("attachRegisteredListenersToEngine();", from);
            if (at < 0) break;
            from = at + 1;
            sites++;
            int end = m.indexOf("\n    }", at);                      // the end of the method it sits in
            String rest = m.substring(at, end < 0 ? m.length() : end);
            if (rest.contains("player.pause();")) stopping++;
        }
        check("every place the engine takes over stops the old player (" + stopping + " of " + sites + ")",
                sites >= 4 && stopping == sites);
        check("the rebuild asks EngineHandover", m.contains("EngineHandover.plan(fromOldPlayer, oldPlaying, oldClipId, oldMs,"));
        check("the old player's position is read before the engine answers for it",
                m.indexOf("long oldMs = fromOldPlayer ? getCurrentPosition() : 0L;")
                        < m.indexOf("boolean ok = gaplessEngine.prepareTimeline(gaplessTimeline, playerView);")
                        && m.contains("long oldMs = fromOldPlayer ? getCurrentPosition() : 0L;"));
        int pause = m.indexOf("    public void pause() {");
        int pauseEnd = m.indexOf("\n    }", pause);
        String pauseBody = pause < 0 ? "" : m.substring(pause, pauseEnd);
        check("pause on the engine reaches the old player too",
                pauseBody.contains("gaplessEngine.pause();") && pauseBody.contains("if (player != null && player.getPlayWhenReady()) player.pause();"));

        System.out.println("EngineHandoverTest: " + pass + " pass, " + fail + " fail");
        if (fail > 0) System.exit(1);
    }

    static String read(String path) throws Exception {
        String s = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(path)), "UTF-8");
        return s.replace("\r\n", "\n");
    }
}
