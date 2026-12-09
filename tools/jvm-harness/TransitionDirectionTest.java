import java.io.File;
import java.nio.file.Files;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Studio transitions: Push Up / Wipe Up bring the new clip in from the BOTTOM, Down from the top (Note 9, 2026-12-09).
 *
 * <p>The Note 9 export pass showed Push Up and Wipe Up bringing the new clip in from the top and Push Down / Wipe Down
 * from the bottom, the opposite of their names and of the shaders' own header comments. The sheet's tile previews
 * agreed with the export, so the shaders were wrong: they were written for y growing downwards, while GL texture
 * coordinates grow upwards (uv.y = 0 is the bottom of the picture).
 *
 * <p>Each of these shaders splits the frame with one {@code if (uv.y < X)} or {@code if (uv.y > X)}. This test reads
 * that split and works out which clip is drawn in the low-y (bottom) region: for Up it must be the new clip
 * ({@code getToColor}), for Down the old one ({@code getFromColor}). Left and Right are pinned too so a future
 * edit cannot flip them.
 *
 * <p>Run: {@code bash tools/jvm-harness/run-transdirection.sh}
 */
public class TransitionDirectionTest {

    static int pass = 0, fail = 0;

    static void check(boolean ok, String name) { if (ok) pass++; else { fail++; System.out.println("FAIL " + name); } }

    /** Which sampler draws where {@code axis} is small: "to", "from", or "?" when the shape is not recognised. */
    static String lowSide(String body, String axis) {
        Matcher m = Pattern.compile("if \\(uv\\." + axis + " ([<>])[^)]*\\)\\s*\\{([^}]*)\\}\\s*else\\s*\\{([^}]*)\\}").matcher(body);
        if (!m.find()) return "?";
        String ifBranch = m.group(2), elseBranch = m.group(3);
        String lowBranch = m.group(1).equals("<") ? ifBranch : elseBranch;
        if (lowBranch.contains("getToColor")) return "to";
        if (lowBranch.contains("getFromColor")) return "from";
        return "?";
    }

    static String read(String name) throws Exception {
        return new String(Files.readAllBytes(new File("app/src/main/assets/gl_transitions/" + name + ".glsl").toPath()), "UTF-8");
    }

    public static void main(String[] args) throws Exception {
        // GL: y grows upwards. "Up" = the new clip enters at the bottom.
        check(lowSide(read("PushUp"), "y").equals("to"), "Push Up: the new clip comes in at the bottom");
        check(lowSide(read("WipeUp"), "y").equals("to"), "Wipe Up: the new clip is revealed from the bottom");
        check(lowSide(read("PushDown"), "y").equals("from"), "Push Down: the new clip comes in at the top");
        check(lowSide(read("WipeDown"), "y").equals("from"), "Wipe Down: the new clip is revealed from the top");
        // x grows to the right in both conventions: "Left" = the new clip enters at the right.
        check(lowSide(read("PushLeft"), "x").equals("from"), "Push Left: the new clip comes in from the right");
        check(lowSide(read("WipeLeft"), "x").equals("from"), "Wipe Left: the new clip is revealed from the right");
        check(lowSide(read("PushRight"), "x").equals("to"), "Push Right: the new clip comes in from the left");
        check(lowSide(read("WipeRight"), "x").equals("to"), "Wipe Right: the new clip is revealed from the left");

        System.out.println("TransitionDirectionTest: " + pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}
