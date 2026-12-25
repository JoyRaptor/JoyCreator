/**
 * Studio: after a blend the incoming clip goes on from the part it already played under the blend, also when the
 * outgoing clip had run to its end (STU-5p, cloud emulator 12-11, runs 48848027351 and 48855564205).
 *
 * <p>With clips overlapping at a transition the incoming clip plays its head under the blend, so at the end of the blend
 * it must go on from there: a 0.5x clip after a 600 ms blend from 300 ms of footage. The legacy player loaded the clip
 * (prepare queued a seek to the in-point for READY) and then seeked to 300 ms while still BUFFERING. That seek cleared
 * the queued one and was then lost by the player: READY reported 35 ms and the clip played its head a second time.
 * The playhead stepped back 417 ms at the end of the blend (2425 -> 2008) and B's picture ran 300 ms behind the clock.
 * It struck when the outgoing clip had already ENDED (a slow frame let A run past its out-point); the blend into C,
 * whose player was still playing, kept its seek. Now the start position goes in with the media itself, where the player
 * cannot drop it, and READY re-applies it unless the player is already there.
 *
 * <p>Source checks (the activity cannot run on the JVM); the phone check is the STU-5a queue script and the emulator
 * script {@code stu5a_check}. Run: {@code bash tools/jvm-harness/run-blendhandover.sh}
 */
public class BlendHandoverStartTest {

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

    public static void main(String[] args) {
        String act = read("app/src/main/java/com/fadcam/ui/faditor/FaditorEditorActivity.java");
        String pm = read("app/src/main/java/com/fadcam/ui/faditor/player/FaditorPlayerManager.java");

        // The hand-over loads B with its head as the start, instead of loading it and seeking afterwards.
        String cont = body(act, "private void continueAfterBlend(");
        check(!cont.isEmpty(), "continueAfterBlend found");
        int head = cont.indexOf("headMediaMs(");
        int adv = cont.indexOf("advanceToSegment(");
        check(head >= 0 && adv > head, "the incoming clip's head is worked out before it is loaded");
        check(cont.matches("(?s).*advanceToSegment\\(\\s*nextIndex\\s*,\\s*autoPlay\\s*,\\s*\\w+\\s*\\).*"),
                "advanceToSegment is given the head as the clip's start");
        int seek = cont.indexOf("seekInClip(");
        check(seek < 0 || cont.lastIndexOf("isGapless()", seek) >= 0,
                "a separate seek after loading is left only to the gapless engine");

        String adv3 = body(act, "private void advanceToSegment(int nextIndex, boolean autoPlay, long startMediaMs)");
        check(!adv3.isEmpty(), "advanceToSegment takes a start position");
        check(adv3.contains("loadClipForPlayback(nextClip, startMediaMs)"), "it loads the clip from that start");
        String load = body(act, "private boolean loadClipForPlayback(@NonNull Clip clip, long startMediaMs)");
        check(load.contains("loadClip(getPlaybackClip(clip), startMediaMs)"), "the player is handed the start");

        // The player puts the start in with the media (cannot be dropped) and READY keeps it.
        String prep = body(pm, "private void preparePlayer(@NonNull Clip clip, long startRelMs)");
        String put = body(pm, "private void putMedia(@NonNull ExoPlayer player, @NonNull Clip clip, long startAbsMs)");
        check(prep.contains("putMedia(player, clip, startAbsMs)"), "the player is given its media with the start");
        check(put.contains("setMediaSource(") && put.matches("(?s).*setMediaSource\\([^;]*,\\s*startAbsMs\\);.*"),
                "the media source is set with the start position");
        check(put.matches("(?s).*setMediaItem\\(\\s*mediaItem\\s*,\\s*startAbsMs\\s*\\);.*"),
                "the plain media item is set with the start position");
        check(prep.contains("pendingSeekMs = startAbsMs"), "READY re-applies the start, not the in-point");
        check(pm.contains("public boolean loadClip(@NonNull Clip clip, long startRelMs)"), "loadClip takes a start");

        String ready = body(pm, "public void onPlaybackStateChanged(int playbackState)");
        check(ready.contains("alreadyThere"), "READY does not seek back a clip that is already at its start");

        System.out.println("BlendHandoverStartTest: " + pass + " passed, " + fail + " failed");
        System.exit(fail == 0 ? 0 : 1);
    }
}
