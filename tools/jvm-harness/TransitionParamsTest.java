import com.fadcam.ui.faditor.gltransitions.GLTransitionCatalog;
import com.fadcam.ui.faditor.gltransitions.TransitionParams;
import com.fadcam.ui.faditor.model.Transition;

import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.HashMap;
import java.util.Map;

/**
 * Built-in transition types draw with their shader's real settings, in the export and the preview (Note 9, 12-09).
 *
 * <p>The Note 9 transition pass found Fade White exporting pixel-for-pixel as a Crossfade: the export looked the
 * shader's settings up by {@code glTransitionId}, which only a "More effects" pick sets, so every built-in type
 * (Fade White, Radial, Mirror, TV Channel) drew its shader with every setting at 0. The editor's GL preview set no
 * settings at all, and previewed any built-in type as Cross Zoom. Fade Black drew HSV Fade, a hue blend that never
 * reaches black, while its tile and card promise a dip through black.
 *
 * <p>Run: {@code bash tools/jvm-harness/run-transparams.sh}
 */
public class TransitionParamsTest {

    static int pass = 0, fail = 0;

    static void check(boolean ok, String name) { if (ok) pass++; else { fail++; System.out.println("FAIL " + name); } }

    static String read(String path) {
        try { return new String(Files.readAllBytes(Paths.get(path)), "UTF-8"); }
        catch (java.io.IOException e) { return ""; }
    }

    static String code(String src) {
        return src.replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("//[^\\n]*", "");
    }

    static String body(String src, String decl) {
        int at = src.indexOf(decl);
        if (at < 0) return "";
        int open = src.indexOf('{', at), depth = 0;
        for (int i = open; i < src.length(); i++) {
            char c = src.charAt(i);
            if (c == '{') depth++;
            else if (c == '}' && --depth == 0) return src.substring(open, i + 1);
        }
        return "";
    }

    static Transition t(Transition.Type type) { return new Transition(type, 600, 0); }

    static float catalogDefault(String id, String param) {
        return GLTransitionCatalog.find(id).defaultFor(param);
    }

    public static void main(String[] args) {
        String assets = "app/src/main/assets/gl_transitions/";

        // Every built-in type draws a shader that ships with the app.
        for (Transition.Type type : Transition.Type.values()) {
            if (type == Transition.Type.GL_SHADER) continue;
            String id = TransitionParams.shaderId(t(type));
            check(Files.exists(Paths.get(assets + id + ".glsl")), type + " draws " + id + ", which has no shader file");
        }

        // Fade Black / Fade White dip through their colour, as their tiles and cards show.
        check("FadeBlack".equals(TransitionParams.shaderId(t(Transition.Type.FADE_OUT_TO_BLACK))),
                "Fade Black draws the dip-to-black shader (was HSV Fade)");
        check("FadeBlack".equals(TransitionParams.shaderId(t(Transition.Type.FADE_IN_FROM_BLACK))),
                "Fade in from black draws the dip-to-black shader");
        check("FadeWhite".equals(TransitionParams.shaderId(t(Transition.Type.FADE_OUT_TO_WHITE))),
                "Fade White draws the dip-to-white shader (was Overexposure at strength 0 = a crossfade)");
        for (String dip : new String[]{"FadeBlack", "FadeWhite"}) {
            String glsl = code(read(assets + dip + ".glsl"));
            check(glsl.contains("vec4 transition(vec2 uv)") && glsl.contains("getFromColor") && glsl.contains("getToColor"),
                    dip + ".glsl is a gl-transitions body (transition(), both legs)");
            check(!glsl.contains("main("), dip + ".glsl has no main() (the loader wraps it; a main() fails at runtime)");
        }

        // STU-8 (12-25): the editor draws every type with the film's own shader; only the plain dissolve is a mix of its
        // own. Radial, Mirror wipe, Glitch, TV channel and the fades were painted by the editor and looked nothing like
        // the film (a circle against a sweep, a box against a cross, a red and blue ghost against bands).
        for (Transition.Type type : Transition.Type.values()) {
            check(t(type).drawsWithShader() == (type != Transition.Type.CROSS_DISSOLVE),
                    type + ": the editor draws it with the film's shader");
        }
        // And that shader is what the name and the tile show.
        check("RadialReveal".equals(TransitionParams.shaderId(t(Transition.Type.RADIAL))), "Radial is a growing circle");
        check("MirrorWipe".equals(TransitionParams.shaderId(t(Transition.Type.LINEAR_MIRROR_WIPE))),
                "Mirror wipe opens from the centre line (was Split Viewer)");
        check("TvChannel".equals(TransitionParams.shaderId(t(Transition.Type.TV_CHANNEL))),
                "TV channel is a channel change (was Film Burn)");
        // Built-in types get their shader's catalog settings, not 0.
        for (Transition.Type type : Transition.Type.values()) {
            GLTransitionCatalog.Entry e = GLTransitionCatalog.find(TransitionParams.shaderId(t(type)));
            check(e == null || TransitionParams.values(t(type)).size() == e.params.size(), type + " gets every setting");
        }
        for (String own : new String[]{"RadialReveal", "MirrorWipe", "TvChannel"}) {
            check(Files.exists(Paths.get(assets + own + ".glsl")) && !code(read(assets + own + ".glsl")).contains("main("),
                    own + ".glsl is there, a gl-transitions body without main()");
        }
        check(TransitionParams.values(t(Transition.Type.CROSS_DISSOLVE)).isEmpty(), "Crossfade has no settings");

        // A More effects pick: its override wins, kept inside the range.
        Transition gl = t(Transition.Type.GL_SHADER);
        gl.glTransitionId = "Overexposure";
        check(TransitionParams.values(gl).get("strength") == catalogDefault("Overexposure", "strength"),
                "a More effects pick gets its default");
        gl.paramOverrides = new HashMap<>();
        gl.paramOverrides.put("strength", 0.9f);
        check(TransitionParams.values(gl).get("strength") == 0.9f, "an override wins");
        gl.paramOverrides.put("strength", 5f);
        check(TransitionParams.values(gl).get("strength") == 1f, "an override is kept inside the range");

        // A user-added shader (not in the catalog) gets its own defaults.
        Transition ext = t(Transition.Type.GL_SHADER);
        ext.glTransitionId = "MyShader";
        Map<String, Float> own = new HashMap<>();
        own.put("amount", 0.3f);
        check(TransitionParams.values(ext, id -> "MyShader".equals(id) ? own : new HashMap<>()).get("amount") == 0.3f,
                "a user-added shader gets the defaults from its own comments");

        // The export and the preview both ask TransitionParams.
        String program = code(read("app/src/main/java/com/fadcam/ui/faditor/gltransitions/GlTransitionShaderProgram.java"));
        String setParams = body(program, "private void setParamUniforms()");
        check(setParams.contains("TransitionParams.values("), "the export's setParamUniforms() asks TransitionParams");
        check(!program.contains("GLTransitionCatalog.find(transition.glTransitionId)"),
                "the export no longer looks settings up by glTransitionId");
        String preview = code(read("app/src/main/java/com/fadcam/ui/faditor/gltransitions/GlTransitionPreviewView.java"));
        check(body(preview, "void setFrame(").contains("TransitionParams.shaderId("),
                "the preview draws the shader the export draws (was Cross Zoom for every built-in type)");
        check(count(preview, "setParams(") >= 3, "the preview sets the settings in both its still and live draws");

        System.out.println("TransitionParamsTest: " + pass + " passed, " + fail + " failed");
        System.exit(fail == 0 ? 0 : 1);
    }

    static int count(String s, String what) {
        int n = 0;
        for (int i = s.indexOf(what); i >= 0; i = s.indexOf(what, i + what.length())) n++;
        return n;
    }
}
