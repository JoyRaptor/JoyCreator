/**
 * Studio preview: when the gapless engine is dropped, the screen goes back to the legacy player (Note 9, 2026-12-09).
 *
 * <p>Adding a transition (or any edit that makes the project ineligible for the gapless playlist) made
 * {@code FaditorPlayerManager.rebuildGaplessInternal} release the gapless engine and let the legacy single-clip
 * player take over. Nothing pointed the PlayerView back at the legacy player, so the screen kept the released
 * engine's last frame, at the size it had when the Transitions sheet was open, while the legacy player seeked and
 * played unseen. Reopening the project was the only way out. Seen with Crossfade, a clip delete and its undo.
 *
 * <p>ExoPlayer does not run on the JVM, so these are source checks on FaditorPlayerManager: the engine is dropped
 * in one place, {@code releaseGaplessEngine()}, which hands the PlayerView to the legacy player; no other method
 * releases the engine's player except the export release (which frees the legacy player too and rebuilds after).
 *
 * <p>Run: {@code bash tools/jvm-harness/run-playerhandback.sh}
 */
public class PlayerViewHandBackTest {

    static int pass = 0, fail = 0;

    static void check(boolean ok, String name) { if (ok) pass++; else { fail++; System.out.println("FAIL " + name); } }

    static String read(String path) {
        try {
            return new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(path)), "UTF-8");
        } catch (java.io.IOException e) {
            throw new RuntimeException(e);
        }
    }

    /** The body of the first method whose declaration contains {@code decl}, braces balanced. */
    static String body(String src, String decl) {
        int at = src.indexOf(decl);
        if (at < 0) return "";
        int open = src.indexOf('{', at);
        int depth = 0;
        for (int i = open; i < src.length(); i++) {
            char c = src.charAt(i);
            if (c == '{') depth++;
            else if (c == '}' && --depth == 0) return src.substring(open, i + 1);
        }
        return "";
    }

    static int count(String s, String what) {
        int n = 0;
        for (int i = s.indexOf(what); i >= 0; i = s.indexOf(what, i + what.length())) n++;
        return n;
    }

    /** Source without comments, so a doc line never satisfies or breaks a check. */
    static String code(String src) {
        return src.replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("//[^\\n]*", "");
    }

    public static void main(String[] args) {
        String src = code(read("app/src/main/java/com/fadcam/ui/faditor/player/FaditorPlayerManager.java"));

        String drop = body(src, "private void releaseGaplessEngine()");
        check(!drop.isEmpty(), "releaseGaplessEngine() exists");
        check(drop.contains("gaplessEngine.releasePlayer()") && drop.contains("gaplessEngine = null"),
                "releaseGaplessEngine() releases and forgets the engine");
        check(drop.contains("playerView.setPlayer(player)"),
                "releaseGaplessEngine() hands the PlayerView back to the legacy player");

        String export = body(src, "public void releaseForExport()");
        int outside = count(src, "gaplessEngine.releasePlayer()")
                - count(drop, "gaplessEngine.releasePlayer()")
                - count(export, "gaplessEngine.releasePlayer()");
        check(outside == 0, "no other method drops the engine without handing the screen back (found "
                + outside + ")");

        String rebuild = body(src, "private void rebuildGaplessInternal(");
        check(rebuild.contains("releaseGaplessEngine()"),
                "a rebuild that finds the project no longer gapless goes through releaseGaplessEngine()");

        // STU-1ta / STU-1te (Note 9, 12-23): the paused picture stays the playhead's frame through every surface move
        // and through Home and back.
        String move = body(src, "public void moveVideo(");
        check(move.contains("SeekParameters.EXACT") && move.indexOf("move.run()") < move.indexOf("p.seekTo("),
                "a surface move of a paused film is followed by an exact seek");
        check(count(move, "p.seekTo(") == 2 && move.contains("at > 0 ? at - 1 : 1")
                        && move.lastIndexOf("p.seekTo(p.getCurrentMediaItemIndex(), at);") > move.indexOf("at - 1"),
                "a step aside comes before it: the player skips a seek to where it already is");
        check(move.indexOf("DrawnFrame.on(p)") >= 0 && move.indexOf("DrawnFrame.on(p)") < move.indexOf("move.run()"),
                "the frame on screen is read before the move (after it the next frame may be drawn)");
        check(body(src, "public void restoreLiveVideoOutput()").contains("moveVideo(p"),
                "giving the PlayerView its picture back is such a move");
        String init = body(src, "private void initializePlayer()");
        check(init.contains("preparePlayer(currentClip, lastPosition)"),
                "a player made again opens AT the place it was left, not at the clip's start");
        check(init.contains("setPlaybackParameters(lastSpeed)")
                && body(src, "private void releasePlayer()").contains("lastSpeed = player.getPlaybackParameters()"),
                "a player made again keeps the clip's speed");
        String fx = code(read("app/src/main/java/com/fadcam/ui/faditor/compositor/FxLivePreviewController.java"));
        check(count(fx, "p.setVideoSurface(") == 1 && body(fx, "private void route()").contains("host.moveVideo(p,"),
                "the live effects view takes the picture by such a move");
        String editor = code(read("app/src/main/java/com/fadcam/ui/faditor/FaditorEditorActivity.java"));
        check(body(editor, "protected void onResume()").contains("showPlayheadPicture()"),
                "coming back puts the playhead's picture up (and a paused blend, which leaving took down)");
        check(body(editor, "private void showPlayheadPicture()").contains("seekExactAtPlayhead()"),
                "it is an exact seek");

        System.out.println("PlayerViewHandBackTest: " + pass + " passed, " + fail + " failed");
        System.exit(fail == 0 ? 0 : 1);
    }
}
