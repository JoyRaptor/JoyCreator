import com.fadcam.ui.faditor.model.ChromaKey;
import com.fadcam.ui.faditor.model.CompositingSpec;

/**
 * Luma key (key out the dark or the bright parts of a picture), pinned off device.
 * It rides the same one key function as the chroma key, so this checks the shared packing, the
 * Java mirror of the shader arithmetic, the saved JSON and the "do not touch old projects" rules.
 */
public class LumaKeyTest {
    static int fails = 0;
    static void check(boolean c, String n) {
        System.out.println((c ? "PASS  " : "FAIL  ") + n);
        if (!c) fails++;
    }
    static final float[] BLACK = {0f, 0f, 0f};
    static final float[] WHITE = {1f, 1f, 1f};
    static final float[] GREY  = {0.5f, 0.5f, 0.5f};
    static final float[] BLUE  = {0f, 0f, 1f};     // saturated but DARK: luma ~0.07

    static float dark(float[] px, float tol, float fuzz, float off) {
        return ChromaKey.keepFactorLuma(px, CompositingSpec.KEY_LUMA_DARK, tol, fuzz, off);
    }
    static float bright(float[] px, float tol, float fuzz, float off) {
        return ChromaKey.keepFactorLuma(px, CompositingSpec.KEY_LUMA_BRIGHT, tol, fuzz, off);
    }

    public static void main(String[] a) {
        // 1. Old projects: colour mode is the default and packs exactly as before (x == 1).
        CompositingSpec c = new CompositingSpec();
        c.keyEnabled = true;
        check(c.keyMode == CompositingSpec.KEY_COLOR, "a new spec keys by colour");
        check(ChromaKey.packParams(c)[0] == 1f, "colour key still packs enabled as 1");

        // 2. Modes pack distinctly so the one shader can branch.
        c.keyMode = CompositingSpec.KEY_LUMA_DARK;
        check(ChromaKey.packParams(c)[0] == 2f, "dark key packs as 2");
        c.keyMode = CompositingSpec.KEY_LUMA_BRIGHT;
        check(ChromaKey.packParams(c)[0] == 3f, "bright key packs as 3");
        check(ChromaKey.isActive(c), "a luma key is active");
        CompositingSpec off = new CompositingSpec();
        off.keyMode = CompositingSpec.KEY_LUMA_DARK;
        check(ChromaKey.packParams(off)[0] == 0f && !ChromaKey.isActive(off),
                "a luma mode with the key switched off is inert");

        // 3. Dark key removes dark, keeps bright.
        check(dark(BLACK, 0.2f, 0.1f, 0f) == 0f, "dark key removes black");
        check(dark(WHITE, 0.2f, 0.1f, 0f) == 1f, "dark key keeps white");
        check(dark(GREY, 0.2f, 0.1f, 0f) == 1f, "dark key keeps mid grey at tolerance 0.2");
        // brightness, not colour distance: pure blue is dark, so a dark key takes it away
        check(dark(BLUE, 0.2f, 0.1f, 0f) == 0f, "dark key removes saturated blue (it is dark)");

        // 4. Bright key mirrors it.
        check(bright(WHITE, 0.2f, 0.1f, 0f) == 0f, "bright key removes white");
        check(bright(BLACK, 0.2f, 0.1f, 0f) == 1f, "bright key keeps black");
        check(bright(BLUE, 0.2f, 0.1f, 0f) == 1f, "bright key keeps dark blue");

        // 5. Soft band is a monotone ramp.
        float prev = -1f; boolean mono = true; boolean sawMid = false;
        for (int i = 0; i <= 20; i++) {
            float v = i / 20f;
            float k = dark(new float[]{v, v, v}, 0.2f, 0.4f, 0f);
            if (k < prev - 1e-6f) mono = false;
            if (k > 0f && k < 1f) sawMid = true;
            prev = k;
        }
        check(mono && sawMid, "dark key ramps 0..1 with brightness, never backwards");

        // 6. Offset (choke/spread) works like the chroma key's.
        check(dark(BLACK, 0.2f, 0.1f, 1f) == 1f, "offset +1 keeps everything");
        check(dark(WHITE, 0.2f, 0.1f, -1f) == 0f, "offset -1 removes everything");
        check(dark(new float[]{Float.NaN, 0f, 0f}, 0.2f, 0.1f, 0f) >= 0f, "NaN pixel does not poison the result");

        // 7. Shader carries the branch (the Java mirror is not the thing that ships).
        check(ChromaKey.GLSL_KEY_FN.contains("params.x < 1.5") && ChromaKey.GLSL_KEY_FN.contains("0.2126"),
                "the shared GLSL has the luma branch with the same weights");

        // 8. Saved file: round trip, and colour keys write no new field.
        CompositingSpec s = new CompositingSpec();
        s.keyEnabled = true; s.keyMode = CompositingSpec.KEY_LUMA_BRIGHT;
        s.keyTolerance = 0.3f; s.keyFuzziness = 0.2f;
        String json = s.toJson().toString();
        CompositingSpec back = CompositingSpec.fromJson(com.google.gson.JsonParser.parseString(json).getAsJsonObject());
        check(back.keyEnabled && back.keyMode == CompositingSpec.KEY_LUMA_BRIGHT, "luma mode survives save and load");
        check(Math.abs(back.keyTolerance - 0.3f) < 1e-6f, "luma tolerance survives");
        CompositingSpec cc = new CompositingSpec(); cc.keyEnabled = true;
        check(!cc.toJson().toString().contains("\"mode\":\"dark\"") && !cc.toJson().getAsJsonObject("chromaKey").has("mode"),
                "a colour key writes no mode field (old files stay byte-identical)");
        CompositingSpec oldBack = CompositingSpec.fromJson(cc.toJson());
        check(oldBack.keyMode == CompositingSpec.KEY_COLOR, "a file with no mode loads as colour");
        // copies
        check(s.copy().keyMode == CompositingSpec.KEY_LUMA_BRIGHT, "copy() keeps the mode");
        CompositingSpec t = new CompositingSpec(); t.copyFrom(s);
        check(t.keyMode == CompositingSpec.KEY_LUMA_BRIGHT, "copyFrom() keeps the mode");

        System.out.println(fails == 0 ? "ALL GREEN" : fails + " FAILED");
        if (fails > 0) System.exit(1);
    }
}
