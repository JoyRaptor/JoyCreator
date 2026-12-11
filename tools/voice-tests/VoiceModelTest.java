import com.fadcam.ui.capture.voice.OverwriteGuard;
import com.fadcam.ui.capture.voice.VoiceBookmark;
import com.fadcam.ui.capture.voice.VoiceBookmarks;
import com.fadcam.ui.capture.voice.VoiceJson;
import com.fadcam.ui.capture.voice.VoiceRecording;
import com.fadcam.ui.capture.voice.VoiceRules;
import com.fadcam.ui.capture.voice.VoiceSegment;
import com.fadcam.ui.capture.voice.VoiceSilence;
import com.fadcam.ui.capture.voice.VoiceState;
import com.fadcam.ui.capture.voice.VoiceTake;

import java.util.Arrays;
import java.util.List;

/** REB-CAM voice recorder model. Each check names what the owner would see go wrong. */
public final class VoiceModelTest {
    private static int run, failed;

    private static void check(boolean ok, String what) {
        run++;
        if (!ok) { failed++; System.out.println("FAIL " + what); }
    }

    private static VoiceSegment seg(String f, long in, long out) { return new VoiceSegment(f, in, out); }

    private static boolean plan(VoiceTake t, VoiceSegment... want) { return t.plan().equals(Arrays.asList(want)); }

    public static void main(String[] a) {
        takes();
        overwrite();
        bookmarks();
        undo();
        guard();
        recordFromHere();
        rules();
        silence();
        json();
        System.out.println((failed == 0 ? "PASS " : "FAIL ") + (run - failed) + "/" + run + " voice model");
        if (failed > 0) System.exit(1);
    }

    static void takes() {
        VoiceTake t = VoiceTake.EMPTY.append("a", 1000).append("b", 500);
        check(t.lengthMs() == 1500, "two takes add up");
        check(plan(t, seg("a", 0, 1000), seg("b", 0, 500)), "recording again goes on the end, in order");
        check(t.append("c", 0) == t, "a zero-length take changes nothing");
        VoiceSegment at = t.segmentAt(1200);
        check(at.equals(seg("b", 200, 500)), "the place 1.2 s in is 0.2 s into the second file");
        check(t.segmentAt(1500) == null, "nothing plays at the end");
        check(t.planFrom(400).equals(Arrays.asList(seg("a", 400, 1000), seg("b", 0, 500))), "plan from part way starts inside the first file");
    }

    static void overwrite() {
        VoiceTake base = VoiceTake.EMPTY.append("a", 1000).append("b", 1000); // 2 s
        VoiceTake p = base.overwriteFrom(500, "n", 1000);
        check(plan(p, seg("a", 0, 500), seg("n", 0, 1000), seg("b", 500, 1000)), "punch-in across two takes splits both and keeps the rest");
        check(p.lengthMs() == 2000, "a punch-in keeps the length");
        VoiceTake z = base.overwriteFrom(0, "n", 300);
        check(plan(z, seg("n", 0, 300), seg("a", 300, 1000), seg("b", 0, 1000)), "overwrite at 0 replaces only the start");
        VoiceTake e = base.overwriteFrom(2000, "n", 400);
        check(e.equals(base.append("n", 400)), "overwrite at the very end acts as append");
        check(base.overwriteFrom(9999, "n", 400).equals(base.append("n", 400)), "overwrite past the end is clamped to append");
        VoiceTake l = base.overwriteFrom(1500, "n", 3000);
        check(plan(l, seg("a", 0, 1000), seg("b", 0, 500), seg("n", 0, 3000)) && l.lengthMs() == 4500, "an overwrite longer than the rest grows the take");
        VoiceTake w = base.overwriteFrom(0, "n", 2000);
        check(plan(w, seg("n", 0, 2000)), "overwriting everything leaves only the new part");
        check(base.overwriteFrom(-50, "n", 100).plan().get(0).equals(seg("n", 0, 100)), "a negative start is the top");
        VoiceTake same = base.overwriteFrom(1000, "a", 0);
        check(same == base, "a zero-length overwrite changes nothing");
        // A cut and its neighbour from the same file join back into one piece.
        VoiceTake j = new VoiceTake(Arrays.asList(seg("a", 0, 400), seg("a", 400, 1000)));
        check(plan(j, seg("a", 0, 1000)), "pieces that continue the same file join");
    }

    static void bookmarks() {
        VoiceBookmarks b = VoiceBookmarks.EMPTY.drop(5000).drop(1000).drop(3000);
        check(b.size() == 3 && b.all().get(0).atMs == 1000 && b.all().get(2).atMs == 5000, "bookmarks are kept in time order");
        check(b.drop(5300) == b, "a drop within 300 ms merges into the old bookmark");
        check(b.drop(4700) == b, "merging works before the old bookmark too");
        check(b.drop(5301).size() == 4, "a drop 301 ms away is a new bookmark");
        long id = b.nearest(5000).id;
        VoiceBookmarks r = b.rename(id, "  chorus \"take 2\"  ");
        check(r.byId(id).name.equals("chorus \"take 2\""), "a name is trimmed and kept");
        check(r.rename(id, null).byId(id).name.isEmpty(), "a name may be cleared");
        check(b.rename(999, "x") == b, "renaming a missing bookmark changes nothing");
        check(b.remove(id).size() == 2 && b.remove(id).byId(id) == null, "remove takes it away");
        check(b.remove(999) == b, "removing a missing bookmark changes nothing");
        check(b.nearest(2100).atMs == 3000 && b.nearest(1900).atMs == 1000, "nearest picks the closer one");
        check(b.nearest(2000).atMs == 1000, "a tie goes to the earlier bookmark");
        check(b.next(1000).atMs == 3000 && b.next(5000) == null, "next jumps forward, none after the last");
        check(b.previous(3000).atMs == 1000 && b.previous(1000) == null, "previous jumps back, none before the first");
        check(VoiceBookmarks.EMPTY.nearest(0) == null, "no bookmarks, nothing nearest");
        check(b.remove(b.nearest(1000).id).drop(9000).nextId == 5, "ids are never reused after a remove");

        VoiceRecording rec = new VoiceRecording();
        rec.append("a", 4000);
        long b1 = rec.drop(500), b2 = rec.drop(1000), b3 = rec.drop(1800), b4 = rec.drop(3000);
        rec.overwriteFrom(1000, "n", 1000);
        VoiceBookmarks after = rec.bookmarks();
        check(after.size() == 4, "an overwrite keeps every bookmark");
        check(after.byId(b3).newAudio, "a bookmark inside the replaced span is marked as new audio");
        check(!after.byId(b2).newAudio, "the bookmark recorded from marks the new part's start, not stale");
        check(!after.byId(b1).newAudio && !after.byId(b4).newAudio, "bookmarks outside the span are untouched");
        check(rec.drop(1100) == b2, "a drop near an existing bookmark returns that bookmark's id");
    }

    static void undo() {
        VoiceRecording r = new VoiceRecording();
        VoiceState s0 = r.state();
        r.append("a", 2000);
        VoiceState s1 = r.state();
        r.overwriteFrom(500, "b", 500);
        VoiceState s2 = r.state();
        long id = r.drop(1500);
        VoiceState s3 = r.state();
        r.rename(id, "here");
        VoiceState s4 = r.state();
        r.remove(id);
        check(r.undoDepth() == 5, "five changes are five undo steps");
        check(r.undo() && r.state().equals(s4), "undo a remove brings the bookmark back");
        check(r.undo() && r.state().equals(s3), "undo a rename restores the old name");
        check(r.undo() && r.state().equals(s2), "undo a drop takes the bookmark away");
        check(r.undo() && r.state().equals(s1), "undo an overwrite brings the old audio back");
        check(r.undo() && r.state().equals(s0), "undo an append empties the take");
        check(!r.undo() && !r.canUndo(), "nothing left to undo");
        r.append("a", 1000);
        r.drop(200);
        int d = r.undoDepth();
        r.drop(400);
        r.rename(999, "x");
        r.append("z", 0);
        r.remove(999);
        check(r.undoDepth() == d, "changes that change nothing add no undo step (merge, missing id, empty take)");
        VoiceRecording m = new VoiceRecording();
        m.append("a", 2000);
        long bid = m.drop(1500);
        m.overwriteFrom(1000, "n", 1000);
        check(m.bookmarks().byId(bid).newAudio, "overwrite marks the bookmark");
        m.undo();
        check(!m.bookmarks().byId(bid).newAudio && m.lengthMs() == 2000, "one undo takes back both the audio and the mark");
    }

    static void guard() {
        OverwriteGuard g = new OverwriteGuard();
        check(!g.recordPress(0).overwrite, "a plain record press appends");
        check(!g.confirm(0).overwrite, "confirming with nothing armed appends");
        g.arm(7, 1000);
        check(g.isArmed(1000 + OverwriteGuard.WINDOW_MS), "still armed at exactly the window");
        OverwriteGuard.Decision d = g.confirm(1000 + OverwriteGuard.WINDOW_MS);
        check(d.overwrite && d.bookmarkId == 7, "armed then confirmed in time overwrites from that bookmark");
        check(!g.confirm(1001).overwrite, "a confirmation is used once");
        g.arm(7, 1000);
        check(!g.confirm(1001 + OverwriteGuard.WINDOW_MS).overwrite, "the arm times out after the window");
        check(OverwriteGuard.WINDOW_MS == 10_000, "the window is 10 s");
        g.arm(7, 0);
        g.otherAction();
        check(!g.confirm(10).overwrite, "another action disarms");
        g.arm(7, 0);
        check(!g.recordPress(10).overwrite && !g.isArmed(20), "a plain record press while armed still appends, and disarms");
        g.arm(7, 5000);
        check(!g.isArmed(4000), "a clock going backwards disarms");
        check(g.armedBookmark(4000) == -1, "nothing armed after that");

        VoiceRecording r = new VoiceRecording();
        r.append("a", 3000);
        long bm = r.drop(1000);
        r.record(OverwriteGuard.Decision.APPEND, "b", 500);
        check(r.lengthMs() == 3500, "record with an append decision appends");
        g.arm(bm, 0);
        r.record(g.confirm(100), "c", 500);
        check(r.take().plan().get(1).equals(seg("c", 0, 500)) && r.lengthMs() == 3500, "record with a confirmed decision punches in at the bookmark");
        g.arm(bm, 0);
        OverwriteGuard.Decision late = g.confirm(0);
        r.remove(bm);
        r.record(late, "d", 500);
        check(r.lengthMs() == 4000, "if the bookmark is gone the take appends");
    }

    /** REB-CAM step 6: record from a bookmark or the play line, behind the guard; one Undo after Stop. */
    static void recordFromHere() {
        OverwriteGuard g = new OverwriteGuard();
        g.armAt(4000, 0);
        check(g.isArmed(100), "record from the play line arms the guard");
        OverwriteGuard.Decision d = g.confirm(100);
        check(d.overwrite && d.bookmarkId == -1 && d.atMs == 4000, "confirmed from the play line overwrites from that place");
        check(!g.isArmed(100), "the play-line confirmation is used once");
        g.armAt(4000, 0);
        check(!g.confirm(1 + OverwriteGuard.WINDOW_MS).overwrite, "the play-line arm times out too");
        g.armAt(4000, 0);
        check(!g.recordPress(5).overwrite, "a plain press after a play-line arm still appends");
        g.arm(3, 0);
        g.armAt(500, 0);
        OverwriteGuard.Decision last = g.confirm(1);
        check(last.bookmarkId == -1 && last.atMs == 500, "the latest arm wins (place over bookmark)");
        g.armAt(500, 0);
        g.arm(3, 0);
        last = g.confirm(1);
        check(last.bookmarkId == 3 && last.atMs == -1, "the latest arm wins (bookmark over place)");
        g.armAt(-20, 0);
        check(g.confirm(1).atMs == 0, "a place before the start is the top");

        VoiceRecording r = new VoiceRecording();
        r.append("a", 8000);
        long bm = r.drop(4000);
        check(r.overwritePoint(OverwriteGuard.Decision.APPEND) == -1, "a plain decision has no overwrite point");
        g.arm(bm, 0);
        check(r.overwritePoint(g.confirm(1)) == 4000, "a bookmark decision records from the bookmark's place");
        g.armAt(99_000, 0);
        check(r.overwritePoint(g.confirm(1)) == 8000, "a place past the end is clamped to the end");

        // the whole overwrite, paused once in the middle: two parts, one undo step
        VoiceState before = r.state();
        int depth = r.undoDepth();
        check(r.overwriteFrom(4000, "o1", 1000), "the first part of an overwrite is a change");
        check(r.overwriteJoined(5000, "o2", 1000), "the part after a pause carries the overwrite on");
        check(plan(r.take(), seg("a", 0, 4000), seg("o1", 0, 1000), seg("o2", 0, 1000), seg("a", 6000, 8000)),
                "both parts replace the sound from the bookmark on, the rest plays after");
        check(r.undoDepth() == depth + 1, "a paused overwrite is still one undo step");
        check(r.undo() && r.state().equals(before), "one Undo brings the old sound back exactly");
        check(!r.overwriteJoined(0, "z", 0), "a zero-length joined part changes nothing");
        VoiceRecording fresh = new VoiceRecording();
        check(fresh.overwriteJoined(0, "z", 500) && fresh.undoDepth() == 1, "with nothing to join it is a plain overwrite");

        check(VoiceRules.replaceableMs(4000, 8000) == 4000, "the card: from 0:04 of 0:08 replaces up to 0:04");
        check(VoiceRules.replaceableMs(8000, 8000) == 0 && VoiceRules.replaceableMs(9000, 8000) == 0, "at or past the end nothing is replaced");
        check(VoiceRules.replaceableMs(-5, 8000) == 8000, "before the start is the whole recording");
    }

    static void rules() {
        check(VoiceRules.clock(65_000).equals("1:05"), "clock m:ss");
        check(VoiceRules.clock(3_725_000).equals("1:02:05"), "clock h:mm:ss from an hour");
        check(VoiceRules.clock(-1).equals("0:00") && VoiceRules.clock(999).equals("0:00"), "clock never negative, rounds down");
        check(VoiceRules.skip(5000, VoiceRules.SKIP_SMALL_MS, 10_000) == 6000, "forward 1 s");
        check(VoiceRules.skip(5000, -VoiceRules.SKIP_BIG_MS, 10_000) == 2000, "back 3 s");
        check(VoiceRules.skip(1000, -VoiceRules.SKIP_BIG_MS, 10_000) == 0, "back stops at the start");
        check(VoiceRules.skip(9000, VoiceRules.SKIP_BIG_MS, 10_000) == 10_000, "forward stops at the end");
        check(VoiceRules.abNext(1000, 4000, 2000) == 2000, "between A and B carries on");
        check(VoiceRules.abNext(1000, 4000, 4000) == 1000, "reaching B goes back to A");
        check(VoiceRules.abNext(1000, 4000, 500) == 1000, "before A jumps to A");
        check(VoiceRules.abNext(4000, 1000, 4200) == 1000 && VoiceRules.abNext(4000, 1000, 2500) == 2500, "A and B set backwards are swapped");
        check(VoiceRules.abNext(2000, 2000, 2500) == 2500, "equal A and B is no loop");
        check(VoiceRules.SPEEDS.length == 6 && VoiceRules.SPEEDS[0] == 0.5f && VoiceRules.SPEEDS[5] == 2f, "speed choices 0.5 to 2");
        check(VoiceRules.nextSpeed(1f) == 1.25f && VoiceRules.nextSpeed(2f) == 0.5f, "speed steps up and wraps");
    }

    static void silence() {
        float t = 0.1f;
        // 100 ms frames: 0-800 quiet, 800-1500 loud, 1500-1900 quiet (short), 1900-2200 loud, 2200-3000 quiet.
        float[] lv = {0, 0, 0, 0, 0, 0, 0, 0, 1, 1, 1, 1, 1, 1, 1, 0, 0, 0, 0, 1, 1, 1, 0, 0, 0, 0, 0, 0, 0, 0};
        List<long[]> q = VoiceSilence.quietSpans(lv, 100, t, VoiceSilence.MIN_SILENCE_MS);
        check(q.size() == 2, "only pauses of 700 ms or more count as silence");
        check(q.get(0)[0] == 0 && q.get(0)[1] == 800, "a silence at the start is found");
        check(q.get(1)[0] == 2200 && q.get(1)[1] == 3000, "a silence at the end is found");
        check(VoiceSilence.nextPlayable(0, q, 3000) == 800, "playing from the top skips the opening silence");
        check(VoiceSilence.nextPlayable(1000, q, 3000) == 1000, "speech plays");
        check(VoiceSilence.nextPlayable(1600, q, 3000) == 1600, "a short pause plays");
        check(VoiceSilence.nextPlayable(2500, q, 3000) == 3000, "a silence at the end skips to the end");
        check(VoiceSilence.nextPlayable(2500, q, 2600) == 2600, "the jump never passes the take's length");
        check(VoiceSilence.quietSpans(new float[0], 100, t, 700).isEmpty(), "no levels, no silences");
    }

    static void json() {
        VoiceRecording r = new VoiceRecording();
        r.append("rec 1.wav", 4000);
        r.append("C:\\voice\\rec \"2\".wav", 2000);
        long b1 = r.drop(500), b2 = r.drop(2000), b3 = r.drop(5000);
        r.rename(b1, "say \"hi\"");
        r.rename(b2, "back\\slash and tab\t and new\nline");
        r.rename(b3, "caf\u00e9 \u65e5\u672c \uD83C\uDFB5 \u0001");
        r.overwriteFrom(1500, "n.wav", 1000);
        VoiceState s = r.state();
        String text = VoiceJson.write(s);
        VoiceState back = VoiceJson.read(text);
        check(back.equals(s), "save and load gives back the same recording");
        check(VoiceJson.write(back).equals(text), "saving the loaded copy writes the same text");
        check(text.startsWith("{\"v\":1,"), "the format says v 1");
        check(back.bookmarks.byId(b3).name.equals(s.bookmarks.byId(b3).name), "unicode and emoji names survive");
        check(back.bookmarks.nextId == s.bookmarks.nextId, "the next id survives, so ids are not reused after a load");
        check(VoiceJson.read(VoiceJson.write(VoiceState.EMPTY)).equals(VoiceState.EMPTY), "an empty recording round-trips");
        check(VoiceJson.read(" { \"v\" : 1 , \"segments\" : [ ] , \"bookmarks\" : [ ] , \"nextId\" : 1 } ").equals(VoiceState.EMPTY), "spaces in the file are fine");
        check(VoiceJson.read("{\"v\":1,\"segments\":[],\"bookmarks\":[{\"id\":3,\"at\":5,\"name\":\"\\u00e9\\/\",\"newAudio\":true}],\"nextId\":1}")
                .bookmarks.byId(3).name.equals("\u00e9/"), "escaped unicode from another writer reads");
        check(throwsOn("{\"v\":2,\"segments\":[],\"bookmarks\":[],\"nextId\":1}"), "an unknown version is refused");
        check(throwsOn("{\"v\":1,\"segments\":[}"), "a broken file is refused");
        check(throwsOn("{\"v\":1,\"segments\":[],\"bookmarks\":[],\"nextId\":1} x"), "text after the end is refused");
        VoiceRecording loaded = new VoiceRecording(back);
        check(!loaded.canUndo() && loaded.lengthMs() == s.take.lengthMs(), "a loaded recording starts with no undo");
    }

    private static boolean throwsOn(String json) {
        try { VoiceJson.read(json); return false; } catch (IllegalArgumentException e) { return true; }
    }
}
