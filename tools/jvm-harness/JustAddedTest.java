import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.JustAdded;
import com.fadcam.ui.faditor.model.SpineTail;
import com.fadcam.ui.faditor.model.Timeline;
import com.fadcam.ui.faditor.undo.EditActions;

import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.Arrays;

/**
 * Where a new clip goes (model/JustAdded; owner, 12-23): right after the clip just added while the playhead has not been
 * moved, else at the cut nearest the playhead. After an add the playhead sits just inside the new clip, as in the editor.
 */
public class JustAddedTest {
    static int pass = 0, fail = 0;
    static void check(boolean ok, String name) { if (ok) pass++; else { fail++; System.out.println("FAIL " + name); } }
    static void eq(String got, String want, String name) { check(want.equals(got), name + "  (got " + got + ", want " + want + ")"); }

    /** A film, its playhead, and an editor's worth of adding. */
    static class Film {
        final Timeline tl = new Timeline();
        final JustAdded spot = new JustAdded();
        long playhead = 0;

        Film(String had) { for (char c : had.toCharArray()) tl.addClip(clip("" + c)); }

        static Clip clip(String name) {
            Clip c = new Clip(null, 600_000);
            c.setInPointMs(0);
            c.setOutPointMs(5_000);
            c.setDisplayName(name);
            return c;
        }

        EditActions.AddClipAction add(String name) {
            Clip c = clip(name);
            int at = spot.indexFor(tl, playhead);
            tl.addClip(at, c);
            spot.added(c);
            playhead = at == 0 ? 0 : tl.getClipStartMs(at) + 100;   // scrollToSegment
            return new EditActions.AddClipAction(tl, c, at);
        }

        void addAll(String names) {
            int at = spot.indexFor(tl, playhead);
            Clip[] cs = new Clip[names.length()];
            for (int i = 0; i < cs.length; i++) tl.addClip(at + i, cs[i] = clip("" + names.charAt(i)));
            spot.added(Arrays.asList(cs));
        }

        void scrub(long ms) { playhead = ms; spot.playheadMoved(); }
        void play(long to) { spot.played(tl, playhead); playhead = to; }

        String order() {
            StringBuilder s = new StringBuilder();
            for (int i = 0; i < tl.getClipCount(); i++) s.append(SpineTail.isAutoBlank(tl.getClip(i)) ? "_" : tl.getClip(i).getDisplayName());
            return s.toString();
        }
    }

    public static void main(String[] args) throws Exception {
        // 1. A new project with its first video, then three adds
        Film f = new Film("A");
        f.spot.made();
        f.spot.opened(f.tl);
        f.add("B"); f.add("C"); f.add("D");
        eq(f.order(), "ABCD", "a new project: four adds in order");

        // 2. The same from nothing (a blank project)
        f = new Film("");
        f.spot.made();
        f.spot.opened(f.tl);
        f.add("A"); f.add("B"); f.add("C"); f.add("D");
        eq(f.order(), "ABCD", "a blank project: four adds in order");

        // 3. After a scrub the old rule: the nearest cut
        f = new Film("A");
        f.spot.made();
        f.spot.opened(f.tl);
        f.add("B"); f.add("C");
        f.scrub(0);
        f.add("D");
        eq(f.order(), "DABC", "scrubbed to the start: it goes first");
        f = new Film("ABC");
        f.spot.opened(f.tl);
        f.scrub(6_000);
        f.add("x"); f.add("y"); f.add("z");
        eq(f.order(), "AxyzBC", "three added at one cut land there in order");
        f.scrub(9_000);
        f.add("w");
        eq(f.order(), "AxwyzBC", "past the middle of a clip: after it");

        // 4. An existing film opens by the playhead, and only its first opening counts as new
        f = new Film("AB");
        f.spot.opened(f.tl);
        f.add("x");
        eq(f.order(), "xAB", "an existing film at its start: it goes first");
        f = new Film("AB");
        f.spot.made();
        f.spot.opened(f.tl);
        f.spot.opened(f.tl);
        f.add("x");
        eq(f.order(), "xAB", "opened a second time it is an existing film");

        // 5. Undo and Redo take the spot with them
        f = new Film("ABC");
        f.spot.opened(f.tl);
        f.scrub(6_000);
        f.add("x");
        EditActions.AddClipAction y = f.add("y");
        y.undo();
        f.playhead = 0;   // wherever Undo leaves the playhead, the person did not move it
        f.add("z");
        eq(f.order(), "AxzBC", "add, undo, add: after the add that still stands");
        f = new Film("ABC");
        f.spot.opened(f.tl);
        f.scrub(6_000);
        EditActions.AddClipAction x = f.add("x");
        x.undo();
        f.playhead = 14_900;
        f.add("z");
        eq(f.order(), "ABCz", "the only add undone: the playhead decides again");
        f = new Film("ABC");
        f.spot.opened(f.tl);
        f.scrub(6_000);
        x = f.add("x");
        x.undo(); x.execute();
        f.add("y");
        eq(f.order(), "AxyBC", "add, undo, redo, add: after the one put back");

        // 6. "Move it to the end": the next goes after the moved clip, and Undo of the move goes back with it
        f = new Film("ABC");
        f.spot.opened(f.tl);
        f.add("x");
        f.tl.moveClip(0, 3);
        f.add("y");
        eq(f.order(), "ABCxy", "after Move it to the end the next follows it");
        f = new Film("ABC");
        f.spot.opened(f.tl);
        f.add("x");
        f.tl.moveClip(0, 3);
        f.tl.moveClip(3, 0);
        f.add("y");
        eq(f.order(), "xyABC", "the move undone: after the clip where it is again");

        // 7. Several at once, then more; and the last of them deleted
        f = new Film("AB");
        f.spot.opened(f.tl);
        f.scrub(6_000);
        f.addAll("xyz");
        f.add("w");
        eq(f.order(), "AxyzwB", "several at once in picked order, the next after the last");
        f.tl.removeClip(4);
        f.tl.removeClip(3);
        f.add("v");
        eq(f.order(), "AxyvB", "the last ones deleted: after the last that is left");

        // 8. The automatic black at the end stays last
        f = new Film("A");
        f.spot.made();
        f.spot.opened(f.tl);
        f.tl.addClip(Film.clip(SpineTail.AUTO_BLANK_NAME));
        f.add("B");
        eq(f.order(), "AB_", "before the automatic black");
        f.scrub(14_000);
        f.add("C");
        eq(f.order(), "ABC_", "a scrub into the black: still before it");

        // 8b. Playing what was just added is looking at it: the next one still goes after it (owner's rule, 12-23)
        f = new Film("ABC");
        f.spot.opened(f.tl);
        f.scrub(6_000);
        f.add("x");
        f.play(6_000);
        f.add("y");
        eq(f.order(), "AxyBC", "played its first second: after it, not before it");
        f.play(12_000);
        f.play(14_900);
        f.add("z");
        eq(f.order(), "AxyzBC", "played twice, still on it: after it");
        f.play(20_000);
        f.add("w");
        eq(f.order(), "AxyzwBC", "played exactly to its end: after it");
        f.play(28_500);
        f.add("v");
        eq(f.order(), "AxyzwBvC", "played on past it, late into the next: the nearest cut");
        f = new Film("ABC");
        f.spot.opened(f.tl);
        f.scrub(6_000);
        f.add("x");
        f.play(13_000);
        f.play(6_000);
        f.add("y");
        eq(f.order(), "AyxBC", "played past it and round again into its first second: the playhead decides");
        f = new Film("ABC");
        f.spot.opened(f.tl);
        f.scrub(6_000);
        f.add("x");
        f.play(6_000);
        f.scrub(5_500);
        f.add("y");
        eq(f.order(), "AyxBC", "played, then scrubbed: the playhead decides");
        f = new Film("AB");
        f.spot.opened(f.tl);
        f.scrub(6_000);
        f.addAll("xyz");
        f.playhead = 5_100;
        f.play(6_000);
        f.add("w");
        eq(f.order(), "AxyzwB", "several added, the first of them looked at: after the last");
        f = new Film("ABC");
        f.spot.opened(f.tl);
        f.scrub(6_000);
        f.add("x");
        f.play(6_000);
        y = f.add("y");
        f.play(11_000);
        y.undo();
        f.playhead = 10_000;
        f.add("z");
        eq(f.order(), "AxzBC", "add, look, add, look, undo, add: after the add that still stands");

        // 9. Joybot: the same spot; with no playhead known, the end; else the editor's playhead
        f = new Film("ABC");
        check(f.spot.indexFor(f.tl) == 3, "Joybot on a film never opened: the end");
        f.spot.setPlayheadMs(0);
        check(f.spot.indexFor(f.tl) == 0, "Joybot with the editor's playhead at the start");
        f.spot.added(f.tl.getClip(1));
        check(f.spot.indexFor(f.tl) == 2, "Joybot after the clip just added");
        check(JustAdded.of("p1") == JustAdded.of("p1") && JustAdded.of("p1") != JustAdded.of("p2"), "one per project");

        // 10. Every way in notes the clip it put on the film
        String ed = read("FaditorEditorActivity.java");
        for (String m : new String[]{"insertStillClipAfterSelected(@NonNull", "insertAssetAtPlayhead(@NonNull",
                "insertAssetAtIndex(@NonNull", "handleInternalPickerImageAsClipMultiAdd(@NonNull", "addDualStreamLinkedPair(",
                "moveClipsToEnd(@NonNull"}) {
            int at = ed.indexOf("private void " + m);
            int end = at < 0 ? -1 : ed.indexOf("\n    }", at);
            check(at >= 0 && end > at && ed.substring(at, end).contains("justAdded().added("), "the editor notes the clip in " + m);
        }
        for (String p : new String[]{"ai/actions/SourcesActions.java", "ai/EditScriptApplier.java"}) {
            check(read(p).matches("(?s).*JustAdded\\s*\\.of\\([^;]*\\.added\\(.*"), "Joybot notes the clip in " + p);
        }

        System.out.println("just added: " + pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }

    static String read(String p) throws Exception {
        return new String(Files.readAllBytes(Paths.get("app/src/main/java/com/fadcam/ui/faditor/" + p)), "UTF-8");
    }
}
