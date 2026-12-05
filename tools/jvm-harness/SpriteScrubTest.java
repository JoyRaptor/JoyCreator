import com.fadcam.ui.faditor.sprite.ValueScrub;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;

/**
 * The owner's SpriteLab report of 12-05 (Note 20), off the phone:
 * <ol>
 *   <li>SpriteLab opens on Grid and slicing, not on Alignment.</li>
 *   <li>Dragging a number (cols, rows, any number pill) changes it smoothly, up/down or
 *   left/right, and never loses the finger.</li>
 *   <li>The work area sits on the Joy Creator wallpaper, like the other rooms.</li>
 * </ol>
 * The finger maths runs for real ({@link ValueScrub}); the editor's wiring is checked in its
 * source, because the editor is an Activity. The cloud emulator script {@code sprite_scrub}
 * drives real drags on the built app.
 *
 * <p>Run: {@code bash tools/jvm-harness/run-spritescrub.sh}</p>
 */
public class SpriteScrubTest {
    static int passed = 0, failed = 0;
    /** Where the app's source is read from (default: this checkout). */
    static String root = "";

    static void check(String name, boolean ok) {
        if (ok) { passed++; System.out.println("PASS  " + name); }
        else { failed++; System.out.println("FAIL  " + name); }
    }

    public static void main(String[] args) throws Exception {
        root = args.length > 0 ? args[0] + "/" : "";
        fingerMaths();
        editorWiring();
        System.out.println("SpriteScrubTest: " + passed + " passed, " + failed + " failed");
        System.exit(failed == 0 ? 0 : 1);
    }

    /** Sum every step a series of finger positions produces. */
    static int drag(ValueScrub s, float[][] path) {
        int sum = 0;
        for (float[] p : path) sum += s.move(p[0], p[1]);
        return sum;
    }

    static void fingerMaths() {
        ValueScrub s = new ValueScrub(10f, 8f);

        s.down(100, 100);
        check("a tap's wobble is not a drag", drag(s, new float[][]{{103, 102}, {98, 101}}) == 0 && !s.dragged());

        s.down(100, 100);
        check("right 50 px = +5", drag(s, new float[][]{{120, 100}, {150, 100}}) == 5);
        s.down(100, 100);
        check("left 50 px = -5", drag(s, new float[][]{{80, 100}, {50, 100}}) == -5);
        s.down(100, 300);
        check("UP 50 px = +5 (vertical works)", drag(s, new float[][]{{100, 280}, {100, 250}}) == 5
                && s.axis() == ValueScrub.AXIS_Y);
        s.down(100, 300);
        check("down 50 px = -5", drag(s, new float[][]{{100, 320}, {100, 350}}) == -5);

        // Smooth: one pixel at a time lands where one big jump lands, nothing lost in between.
        s.down(0, 0);
        int slow = 0;
        for (int x = 1; x <= 95; x++) slow += s.move(x, 0);
        s.down(0, 0);
        int fast = s.move(95, 0);
        check("slow drag = fast drag for the same distance (" + slow + " vs " + fast + ")", slow == fast && slow == 10);

        // Every step arrives as the finger crosses it: no step is skipped or doubled.
        s.down(0, 0);
        boolean oneAtATime = true;
        int total = 0;
        for (int x = 1; x <= 200; x++) {
            int st = s.move(x, 0);
            if (Math.abs(st) > 1) oneAtATime = false;
            total += st;
        }
        check("a slow drag steps one at a time, 20 steps over 200 px", oneAtATime && total == 20);

        // Turning round mid-drag comes straight back.
        s.down(0, 0);
        int there = drag(s, new float[][]{{60, 0}});
        int back = drag(s, new float[][]{{30, 0}, {0, 0}});
        check("out and back returns to where it started", there == 6 && back == -6);

        // The first clear direction wins; the other axis is ignored after that.
        s.down(0, 0);
        int locked = drag(s, new float[][]{{0, -20}, {40, -50}});
        check("a vertical drag ignores sideways wobble", s.axis() == ValueScrub.AXIS_Y && locked == 5);

        // A pause with the finger down changes nothing and loses nothing.
        s.down(0, 0);
        int a = drag(s, new float[][]{{30, 0}, {30, 0}, {30, 0}});
        int b = drag(s, new float[][]{{70, 0}});
        check("a pause holds, then the drag carries on", a == 3 && b == 4);

        // No dead zone at a limit: the owner adds steps to the CURRENT value, so a clamp at the
        // minimum starts climbing the moment the finger turns round.
        float value = 2f;
        s.down(0, 0);
        for (float[] p : new float[][]{{-100, 0}, {-200, 0}}) value = Math.max(1f, value + s.move(p[0], p[1]));
        float atMin = value;
        value = Math.max(1f, value + s.move(-190, 0));
        check("clamped at 1, one step back up = 2 (no dead zone)", atMin == 1f && value == 2f);

        s.up();
        check("moves after the finger lifts do nothing", s.move(500, 0) == 0);
    }

    static String read(String p) throws Exception {
        return new String(Files.readAllBytes(Paths.get(root + p)), StandardCharsets.UTF_8).replace("\r\n", "\n");
    }

    static String between(String src, String from, String to) {
        int i = src.indexOf(from);
        if (i < 0) return "";
        int j = src.indexOf(to, i + from.length());
        return j < 0 ? src.substring(i) : src.substring(i, j);
    }

    static void editorWiring() throws Exception {
        String ed = read("app/src/main/java/com/fadcam/ui/faditor/sprite/SpriteSheetEditorActivity.java");

        // 1. Grid and slicing first.
        check("SpriteLab opens on Slice (Grid and slicing), not Play/Alignment",
                ed.contains("private String labSection = \"slice\";"));
        String nav = between(ed, "addNav(nav, \"slice\"", "addNav(nav, \"out\"");
        check("Slice is the first tab", !nav.isEmpty() && nav.indexOf("\"slice\"") < nav.indexOf("\"play\""));

        // 2. The number pill reads both axes through the shared maths.
        String pill = between(ed, "private class NumPill", "private void askForValue");
        check("the number pill uses ValueScrub", pill.contains("ValueScrub"));
        check("the number pill reads the finger's Y as well as X", pill.contains("getRawY()"));
        check("the pill keeps the finger from its scrollers on every move, not only on touch-down",
                count(pill, "requestDisallowInterceptTouchEvent(true)") >= 2);
        check("the pill tells the room a scrub is held, and when it ends",
                pill.contains("scrubStarted(") && pill.contains("scrubEnded("));
        check("a held scrub is one undo step however long the hand pauses (no 4 s split)",
                !pill.contains("burstMs = 4000"));

        check("no number in SpriteLab still drags on X alone (onion pills included)",
                !ed.contains("getRawX() - downX"));
        check("a scrub that loses its lift (pause, pill removed) cannot freeze the panel for good",
                pill.contains("onDetachedFromWindow") && between(ed, "protected void onPause() {", "\n    }\n").contains("scrubEnded()"));

        // Nothing may rebuild the panel (and destroy the pill) while the finger is on it.
        String show = between(ed, "private void showSection(@NonNull String id) {", "benchBody.removeAllViews();");
        check("showSection waits while a number is being dragged", show.contains("scrubHeld"));
        String catchUp = between(ed, "private final Runnable resliceCatchUp", "};");
        check("the re-slice catch-up waits for the finger to lift", catchUp.contains("scrubHeld"));

        // Tolerance must not reload the whole sheet picture on every pixel of the drag.
        String tol = between(ed, "private void setTolerance(float value) {", "\n    }\n");
        check("tolerance drag does not reload the sheet picture on every step",
                !tol.contains("SpriteSheetRenderer.load("));

        // 3. Wallpaper.
        String grid = read("app/src/main/java/com/fadcam/ui/faditor/sprite/SpriteGridEditorView.java");
        String draw = between(grid, "protected void onDraw(Canvas canvas) {", "canvas.restore();");
        check("the sheet canvas sits on the Joy Creator wallpaper", draw.contains("wallpaper.draw("));
        check("the sheet itself stays on black (see-through pixels still read as see-through)",
                draw.contains("canvas.drawRect(srcSpace, sheetGround)"));
        String wall = read("app/src/main/java/com/fadcam/ui/faditor/RoomWallpaper.java");
        check("the wallpaper is the same art as Studio, VisLab and Avatar",
                wall.contains("R.drawable.studio_backdrop_graffiti"));
    }

    static int count(String s, String needle) {
        int n = 0, i = 0;
        while ((i = s.indexOf(needle, i)) >= 0) { n++; i += needle.length(); }
        return n;
    }
}
