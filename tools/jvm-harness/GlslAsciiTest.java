import com.fadcam.ui.faditor.gltransitions.GlTransitionShaderLoader;

import java.io.File;
import java.lang.reflect.Method;
import java.nio.file.Files;

/**
 * Studio transitions: every shader reaches the GPU as plain ASCII (Note 9, 2026-12-09).
 *
 * <p>The Kaleidoscope transition never finished exporting: the progress screen sat at 33% forever. Its asset,
 * {@code powerKaleido.glsl}, began with a UTF-8 byte-order mark. Wrapped into the export template it landed on
 * line 19 outside any comment; the Note 9 driver refused it ("Unknown char", "no main() function"), and its error
 * log echoed the raw byte, which is not valid Modified UTF-8, so {@code glGetShaderInfoLog} aborted the export
 * process (JNI DETECTED ERROR ... in call to NewStringUTF). GLSL ES only allows ASCII, so the loader now keeps
 * only ASCII (bundled and user shaders alike), and no bundled shader starts with a mark.
 *
 * <p>Run: {@code bash tools/jvm-harness/run-glslascii.sh}
 */
public class GlslAsciiTest {

    static int pass = 0, fail = 0;

    static void check(boolean ok, String name) { if (ok) pass++; else { fail++; System.out.println("FAIL " + name); } }

    static boolean ascii(String s) {
        for (int i = 0; i < s.length(); i++) if (s.charAt(i) > 0x7E || (s.charAt(i) < 0x20 && s.charAt(i) != '\n' && s.charAt(i) != '\t' && s.charAt(i) != '\r')) return false;
        return true;
    }

    public static void main(String[] args) throws Exception {
        // 1. The loader's filter: a mark, a dash and an accented name become ASCII, the code itself is untouched.
        Method m = null;
        try {
            m = GlTransitionShaderLoader.class.getDeclaredMethod("asciiOnly", String.class);
            m.setAccessible(true);
        } catch (NoSuchMethodException e) {
            check(false, "GlTransitionShaderLoader.asciiOnly(String) exists");
        }
        if (m != null) {
            String in = "\uFEFF// Name: Power Kaleido \u2014 by P\u00e9ter\nvec4 transition(vec2 uv) { return vec4(1.0); }\n";
            String out = (String) m.invoke(null, in);
            check(ascii(out), "the filtered shader is plain ASCII");
            check(!out.startsWith("\uFEFF") && out.startsWith("// Name"), "a leading byte-order mark is dropped, not turned into a character");
            check(out.contains("vec4 transition(vec2 uv) { return vec4(1.0); }"), "the code lines are untouched");
            check(out.split("\n", -1).length == in.split("\n", -1).length, "line count is kept (driver error line numbers stay true)");
        }

        // 2. No bundled shader starts with a byte-order mark.
        File dir = new File("app/src/main/assets/gl_transitions");
        File[] files = dir.listFiles((d, n) -> n.endsWith(".glsl"));
        check(files != null && files.length >= 30, "the bundled shaders are found");
        if (files != null) {
            for (File f : files) {
                byte[] b = Files.readAllBytes(f.toPath());
                check(!(b.length >= 3 && (b[0] & 0xFF) == 0xEF && (b[1] & 0xFF) == 0xBB && (b[2] & 0xFF) == 0xBF),
                        f.getName() + " has no byte-order mark");
            }
        }

        // 3. Every shader the loader builds goes through the filter: sanitize() is the one entry for asset and user bodies.
        String src = new String(Files.readAllBytes(new File(
                "app/src/main/java/com/fadcam/ui/faditor/gltransitions/GlTransitionShaderLoader.java").toPath()), "UTF-8");
        int san = src.indexOf("private static String sanitize(");
        check(san >= 0 && src.indexOf("asciiOnly(body)", san) > san && src.indexOf("asciiOnly(body)", san) < src.indexOf("split(\"\\n\")", san),
                "sanitize() filters the body before anything else");

        System.out.println("GlslAsciiTest: " + pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}
