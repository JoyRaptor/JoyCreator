/**
 * Studio timeline: a trim-handle drag is measured from where the clip was BEFORE the drag (tablet, 2026-12-09).
 *
 * <p>Dragging a clip's handle writes the new in/out points live ({@code onTrimChanged}) so the view and the
 * preview follow the finger. {@code onTrimFinished} then opened the structural bracket, which records the clips'
 * track length and where each clip starts, AFTER those live writes. The bracket therefore saw the clip already
 * trimmed: the ripple check logged {@code close[trim] change=0 after=0}, offered no "Moved / Left N layers" line,
 * and the ripple shift had nothing to move. Seen on the Tab S8 Ultra: a 5 s clip trimmed by 1 s with a text
 * after it, total 10 s to 9 s, text left at 5.4 s, no line.
 *
 * <p>The fix puts the pre-drag in/out back for the moment the bracket opens, then applies the final points (and
 * the linked partner's mirror) inside it, all in one main-thread turn. These are source checks on
 * {@code onTrimFinished}; the measurement itself is RippleCheckTest's and RippleAnswerTest's.
 *
 * <p>Run: {@code bash tools/jvm-harness/run-trimbracket.sh}
 */
public class TrimBracketTest {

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
        String src = read("app/src/main/java/com/fadcam/ui/faditor/FaditorEditorActivity.java");
        String fin = body(src, "public void onTrimFinished(int segmentIndex, float startFraction, float endFraction)");
        check(!fin.isEmpty(), "onTrimFinished found");
        // Its second half is a method of its own, shared with a screen reader's trim: read as if written out here.
        String shared = body(src, "private void finishFilmTrim(int segmentIndex,");
        check(!shared.isEmpty(), "finishFilmTrim found");
        fin = fin.replace("finishFilmTrim(segmentIndex, clip, fPreIn, fPreOut, newIn, newOut);", shared);

        int restore = fin.indexOf("setTrimRange(clip, fPreIn, fPreOut)");
        int begin = fin.indexOf("beginStructuralEdit()");
        int apply = fin.indexOf("setTrimRange(clip, newIn, newOut)");
        int record = fin.indexOf("recordTrimMaybeMirrored(");
        int end = fin.indexOf("endStructuralEdit(");

        check(restore >= 0, "the pre-drag in/out are put back before measuring");
        check(begin >= 0 && end > begin, "the trim is bracketed");
        check(restore >= 0 && restore < begin, "the pre-drag points are back BEFORE the bracket opens");
        check(apply > begin && apply < end, "the final points are applied inside the bracket");
        check(record > begin && record < end, "the linked partner's mirror is applied inside the bracket");

        // The tap-without-drag early return (STU-4 F1, TrimTapTest) still comes before any of it.
        int tapReturn = fin.indexOf("if (preTrimInMs < 0)");
        check(tapReturn >= 0 && tapReturn < restore, "a tap on a handle still returns before anything is measured");

        // Nothing between opening and closing the bracket can return early (an unclosed bracket nests every later edit).
        String inside = begin >= 0 && end > begin ? fin.substring(begin, end) : "";
        check(!inside.contains("return"), "no return between opening and closing the bracket");

        // Layers the trim moved are redrawn: on the tablet the text was saved 1.1 s earlier but its block stayed put
        // until the project was reopened. Reorder does the same sync after its bracket.
        int sync = fin.indexOf("syncTimelineOverlays()");
        check(sync > end, "the timeline's layer lanes are re-synced after the bracket closes");
        check(fin.contains("Timeline.AnchorShiftResult trimShift = endStructuralEdit("),
                "the bracket's result is kept to know whether layers moved");

        // A trim cut short (2026-12-22): leaving Studio or pressing Undo with the finger still on the handle ends the
        // touch first, so the half-made trim is never what gets saved or undone over (walk: edge_studio_cut_short.sh).
        check(body(src, "private void finishHeldTouch()").contains("cutTouchShort()"), "a held touch that is finished ends the timeline's trim");
        String pause = body(src, "protected void onPause()");
        int cancel = pause.indexOf("MotionEvent.ACTION_CANCEL");
        check(cancel >= 0 && cancel < pause.indexOf("saveProjectNow(true)"), "leaving ends a held touch before the save");
        for (String m : new String[]{"private void performUndo()", "private void performRedo()", "private void jumpUndoRedoBy("}) {
            String b = body(src, m);
            int cut = b.indexOf("finishHeldTouch()");
            check(cut >= 0 && cut < b.indexOf("beginStructuralEdit()"), m + " ends a held trim first");
        }

        System.out.println("TrimBracketTest: " + pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}
