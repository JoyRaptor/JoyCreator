/**
 * Studio: the player's duration correction changes the clip the player has LOADED, never the clip under the playhead
 * (STU-5a, cloud emulator 12-11, run 48843967826).
 *
 * <p>When the player reports a source shorter than the saved one, {@code correctDurationFromPlayer} shortens the clip
 * to it. It picked that clip by the playhead ({@code clipUnderPlayhead}). With clips overlapping at a transition the
 * playhead is still inside the outgoing clip's tail when the incoming clip is loaded after a blend, so the incoming
 * clip's length was written onto the outgoing one: a 6 s clip A (5 s used, 2x) before a 3 s clip B lost 2 s of
 * footage ("Trim clamped: out=5000->3000"), the project fell from 00:12 to 00:11, every later clip, blend and text
 * started a second early, and {@code setTrimFromClip(A)} wrote A's speed into B's timeline block, so B's playhead
 * crawled at a quarter of real time. Any project with a longer clip before a shorter one and a transition between
 * them, played through the seam, did this, and autosave kept it.
 *
 * <p>Source checks (the activity cannot run on the JVM); the phone check is the STU-5a queue script and the
 * emulator script {@code stu5a_check}. Run: {@code bash tools/jvm-harness/run-durationcorrection.sh}
 */
public class DurationCorrectionTargetTest {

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

        String fix = body(act, "private void correctDurationFromPlayer()");
        check(!fix.isEmpty(), "correctDurationFromPlayer found");
        check(!fix.contains("clipUnderPlayhead()"), "the correction does not pick its clip by the playhead");
        check(fix.contains("clipLoadedInPlayer()"), "the correction picks the clip the player has loaded");

        String loaded = body(act, "private Clip clipLoadedInPlayer()");
        check(!loaded.isEmpty(), "clipLoadedInPlayer found");
        check(loaded.contains("getLoadedClipId()"), "it asks the player which clip it loaded");
        check(loaded.contains(".getId())"), "it finds that clip on the timeline by id");

        String getter = body(pm, "public String getLoadedClipId()");
        check(!getter.isEmpty(), "FaditorPlayerManager.getLoadedClipId found");
        check(getter.contains("currentClip"), "the loaded clip id is the player's current clip");

        check(!fix.contains("setOutPointMs(") && !fix.contains("setSourceDurationMs("), "the correction cuts nothing by itself (CAP-lengthlie)");
        check(fix.contains("SureFilmLength.of("), "a second reader is asked first");
        String hold = body(act, "private void holdClipsToTheirFilms(");
        check(hold.contains("SureFilmLength.of("), "the check at the opening asks it too");
        String soon = body(act, "private void shortenSoon(");
        check(soon.contains("keepCopy(") && soon.contains("copy == null"), "without a copy of the project nothing is cut");
        String end = body(act, "private void shortenToFilms(");
        check(end.contains("recordAction(") && end.contains("showUnsaved(") && !end.contains("saveProjectNow(") && !end.contains("scheduleAutoSave("),
                "the cut has its Undo step, shows itself and does not save");
        String quiet = body(act, "private void showUnsaved(");
        check(quiet.contains("endsAtFilms = true") && quiet.contains("finally") && quiet.indexOf("endsAtFilms = false") > quiet.indexOf("finally"),
                "saving by itself is on again after it, also after an error");
        check(!end.contains("getSelectedClip()") && !end.contains("clipUnderPlayhead()"), "it goes by each clip's own film, not by what is selected");

        // The same mix-up in the playing playhead (emulator run 48845690186, after the fix above): in the overlap after a
        // blend the playhead tick took clip A's source length with B's player position, so B's playhead ran at half
        // speed (1950 -> 2570 ms) and then jumped 830 ms forward when it left A's tail. Inside an overlap both clips hold
        // the playhead; the one the player has loaded is the one playing.
        String under = body(act, "private Clip clipUnderPlayhead()");
        check(!under.isEmpty(), "clipUnderPlayhead found");
        int askLoaded = under.indexOf("getLoadedClipId()");
        int askSeg = under.indexOf("getSegmentAtPlayhead()");
        check(askLoaded >= 0, "clipUnderPlayhead asks which clip the player has loaded");
        check(askLoaded >= 0 && askSeg > askLoaded, "the loaded clip is preferred before the segment the timeline names");
        check(under.contains("getClipStartMs(") && under.contains("getPlayheadPositionMs()"),
                "the loaded clip counts only while the playhead is inside its span");

        System.out.println("DurationCorrectionTargetTest: " + pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}
