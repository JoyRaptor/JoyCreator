import com.fadcam.ui.faditor.model.Transition;

import java.io.File;
import java.nio.file.Files;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * STU-1m (12-16): Push and Wipe slide / reveal in place beside the older squeeze; new transitions slide, old
 * projects keep the squeeze; preview and export both take the shader from {@link Transition#resolveGlTransitionId}.
 *
 * <p>The eight in-place shaders are read and RUN here: each is two lines,
 * {@code if (COND) return getFromColor(EXPR);} and {@code return getToColor(EXPR);}, which a tiny evaluator works out
 * for a grid of points at several progress values and compares with the motion the name promises (GL coordinates: y
 * grows upwards). Push: the outgoing picture moves out by {@code progress} and the incoming one follows edge to edge,
 * both at full size. Wipe: the incoming picture shows where it stands, in the band on the named side.
 *
 * <p>Run: {@code bash tools/jvm-harness/run-pushslide.sh}
 */
public class PushSlideTest {

    static int pass = 0, fail = 0;

    static void check(boolean ok, String name) { if (ok) pass++; else { fail++; System.out.println("FAIL " + name); } }

    static String read(String path) throws Exception {
        return new String(Files.readAllBytes(new File(path).toPath()), "UTF-8");
    }

    // ---- a tiny evaluator: numbers, uv.x, uv.y, progress, + - ( ) and < > -----------------------------------------

    static final class Ev {
        final String s; int i; final double x, y, p;
        Ev(String s, double x, double y, double p) { this.s = s.replace(" ", ""); this.x = x; this.y = y; this.p = p; }
        double expr() {
            double v = term();
            while (i < s.length() && (s.charAt(i) == '+' || s.charAt(i) == '-')) {
                char op = s.charAt(i++);
                double t = term();
                v = op == '+' ? v + t : v - t;
            }
            return v;
        }
        double term() {
            if (s.startsWith("(", i)) { i++; double v = expr(); i++; return v; }
            if (s.startsWith("uv.x", i)) { i += 4; return x; }
            if (s.startsWith("uv.y", i)) { i += 4; return y; }
            if (s.startsWith("progress", i)) { i += 8; return p; }
            int j = i;
            while (j < s.length() && (Character.isDigit(s.charAt(j)) || s.charAt(j) == '.')) j++;
            double v = Double.parseDouble(s.substring(i, j));
            i = j;
            return v;
        }
        boolean cond() {
            double a = expr();
            char op = s.charAt(i++);
            double b = expr();
            return op == '<' ? a < b : a > b;
        }
    }

    /** {from or to, sample x, sample y} for a point, from a shader body. */
    static double[] run(String body, double x, double y, double p) {
        Matcher m = Pattern.compile("if \\((.+?)\\) return getFromColor\\((.+?)\\);\\s*return getToColor\\((.+?)\\);",
                Pattern.DOTALL).matcher(body.substring(body.indexOf("progress >= 0.999")));
        if (!m.find()) throw new IllegalStateException("shape not recognised");
        boolean from = new Ev(m.group(1), x, y, p).cond();
        String arg = from ? m.group(2) : m.group(3);
        double sx = x, sy = y;
        if (!arg.trim().equals("uv")) {
            Matcher v = Pattern.compile("vec2\\((.+),(.+)\\)").matcher(arg.replace(" ", ""));
            if (!v.matches()) throw new IllegalStateException("sample not recognised: " + arg);
            sx = new Ev(v.group(1), x, y, p).expr();
            sy = new Ev(v.group(2), x, y, p).expr();
        }
        return new double[] {from ? 0 : 1, sx, sy};
    }

    /** What the name promises: {from or to, sample x, sample y}. */
    static double[] want(String name, double x, double y, double p) {
        switch (name) {
            case "PushLeftSlide":  return x < 1 - p ? new double[] {0, x + p, y} : new double[] {1, x - (1 - p), y};
            case "PushRightSlide": return x > p ? new double[] {0, x - p, y} : new double[] {1, x + (1 - p), y};
            case "PushUpSlide":    return y > p ? new double[] {0, x, y - p} : new double[] {1, x, y + (1 - p)};
            case "PushDownSlide":  return y < 1 - p ? new double[] {0, x, y + p} : new double[] {1, x, y - (1 - p)};
            case "WipeLeftReveal":  return new double[] {x < 1 - p ? 0 : 1, x, y};
            case "WipeRightReveal": return new double[] {x > p ? 0 : 1, x, y};
            case "WipeUpReveal":    return new double[] {y > p ? 0 : 1, x, y};
            case "WipeDownReveal":  return new double[] {y < 1 - p ? 0 : 1, x, y};
            default: throw new IllegalArgumentException(name);
        }
    }

    public static void main(String[] args) throws Exception {
        String dir = "app/src/main/assets/gl_transitions/";
        String[] names = {"PushLeftSlide", "PushRightSlide", "PushUpSlide", "PushDownSlide",
                "WipeLeftReveal", "WipeRightReveal", "WipeUpReveal", "WipeDownReveal"};
        for (String n : names) {
            String body = read(dir + n + ".glsl");
            int bad = 0, n2 = 0;
            for (double p : new double[] {0.1, 0.25, 0.5, 0.6, 0.9}) {
                for (int gx = 0; gx <= 20; gx++) {
                    for (int gy = 0; gy <= 20; gy++) {
                        double x = (gx + 0.37) / 21.0, y = (gy + 0.61) / 21.0;
                        double[] got = run(body, x, y, p), w = want(n, x, y, p);
                        n2++;
                        boolean inside = got[1] >= -1e-9 && got[1] <= 1 + 1e-9 && got[2] >= -1e-9 && got[2] <= 1 + 1e-9;
                        if (got[0] != w[0] || Math.abs(got[1] - w[1]) > 1e-9 || Math.abs(got[2] - w[2]) > 1e-9 || !inside) bad++;
                    }
                }
            }
            check(bad == 0, n + ": every point draws the right picture at full size (" + bad + " of " + n2 + " wrong)");
        }
        // The new clip enters from the named side, as the squeeze shaders do (TransitionDirectionTest): at 25%, the
        // band where the new clip shows touches that side.
        check(run(read(dir + "PushLeftSlide.glsl"), 0.95, 0.5, 0.25)[0] == 1, "Push Left: the new clip enters at the right");
        check(run(read(dir + "PushUpSlide.glsl"), 0.5, 0.05, 0.25)[0] == 1, "Push Up: the new clip enters at the bottom");
        check(run(read(dir + "WipeDownReveal.glsl"), 0.5, 0.95, 0.25)[0] == 1, "Wipe Down: the new clip shows at the top");
        check(run(read(dir + "WipeRightReveal.glsl"), 0.05, 0.5, 0.25)[0] == 1, "Wipe Right: the new clip shows at the left");

        // ---- the model ---------------------------------------------------------------------------------------------
        Transition push = new Transition(Transition.Type.PUSH_LEFT, 600, 0);
        check(!push.squeeze, "a new transition slides");
        check("PushLeftSlide".equals(push.resolveGlTransitionId()), "a new Push Left draws PushLeftSlide");
        push.squeeze = true;
        check("PushLeft".equals(push.resolveGlTransitionId()), "Squeeze draws the older PushLeft");
        check(push.copy().squeeze, "a copy (undo snapshots) keeps the choice");
        Transition wipe = new Transition(Transition.Type.WIPE_UP, 600, 0);
        check("WipeUpReveal".equals(wipe.resolveGlTransitionId()), "a new Wipe Up draws WipeUpReveal");
        Transition gl = new Transition(Transition.Type.GL_SHADER, 600, 0);
        gl.glTransitionId = "PushDown";
        check("PushDownSlide".equals(gl.resolveGlTransitionId()), "a Push picked from the effects list slides too");
        check(gl.hasSqueezeChoice() && push.hasSqueezeChoice() && wipe.hasSqueezeChoice(), "Push and Wipe offer the choice");
        Transition cz = new Transition(Transition.Type.GL_SHADER, 600, 0);
        cz.glTransitionId = "CrossZoom";
        Transition dis = new Transition(Transition.Type.CROSS_DISSOLVE, 600, 0);
        check(!cz.hasSqueezeChoice() && !dis.hasSqueezeChoice(), "other transitions offer no choice");
        check("CrossZoom".equals(cz.resolveGlTransitionId()), "other shaders are unchanged");
        check(push.drawsWithShader() && wipe.drawsWithShader() && gl.drawsWithShader() && !dis.drawsWithShader(),
                "the editor draws Push and Wipe with the export's shader, as every effects-list shader");
        for (String id : new String[] {"PushLeft", "PushRight", "PushUp", "PushDown", "WipeLeft", "WipeRight", "WipeUp", "WipeDown"}) {
            check(new File(dir + Transition.inPlace(id, false) + ".glsl").isFile(), id + ": its in-place shader exists");
        }

        // ---- old projects keep the squeeze (ProjectStorage) ---------------------------------------------------------
        String ps = read("app/src/main/java/com/fadcam/ui/faditor/project/ProjectStorage.java");
        check(ps.contains("if (!t.squeeze) tj.addProperty(\"squeeze\", false);"), "save writes \"squeeze\": false for a slide only");
        check(ps.contains("transition.squeeze = !hasValue(tj, \"squeeze\") || tj.get(\"squeeze\").getAsBoolean();"),
                "load: no \"squeeze\" key (a project saved before) means squeeze");
        // ---- the editor routes Push / Wipe through the shader paths ------------------------------------------------
        String ed = read("app/src/main/java/com/fadcam/ui/faditor/FaditorEditorActivity.java");
        int left = 0;
        for (String line : ed.split("\n")) if (line.contains(".isGlShader()") && !line.contains("typeView.setText")) left++;
        check(left == 0, "the editor's transition routing asks drawsWithShader, never isGlShader (" + left + " left)");

        System.out.println("PushSlideTest: " + pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}
