import com.fadcam.ui.faditor.model.ChromaKey;
import com.fadcam.ui.faditor.model.CompositingSpec;

/**
 * STU-G7 luma key: make the darkest or the brightest parts of a floating video/picture see-through
 * (a black-background clip, a white-paper drawing). It rides the chroma key's one shader and one
 * uniform pack, so preview and export cannot disagree. Checked here through the Java mirror.
 */
public class LumaKeyTest {
    static int fails = 0;
    static void check(boolean c, String n) {
        System.out.println((c ? "PASS  " : "FAIL  ") + n);
        if (!c) fails++;
    }
    static final float[] BLACK = {0f, 0f, 0f};
    static final float[] WHITE = {1f, 1f, 1f};
    static final float[] GREY = {0.5f, 0.5f, 0.5f};
    static final float[] GREEN = {0f, 1f, 0f};
    static final float[] ANY = {0f, 1f, 0f};   // key colour: must be ignored by luma modes

    static float dark(float[] px, float tol, float fuzz, float off) {
        return ChromaKey.keepFactor(px, ChromaKey.MODE_LUMA_DARK, ANY, tol, fuzz, off);
    }
    static float bright(float[] px, float tol, float fuzz, float off) {
        return ChromaKey.keepFactor(px, ChromaKey.MODE_LUMA_BRIGHT, ANY, tol, fuzz, off);
    }

    public static void main(String[] a) {
        // 1. Dark key removes black, keeps white
        check(dark(BLACK, 0.1f, 0.1f, 0f) == 0f, "dark key removes black");
        check(dark(WHITE, 0.1f, 0.1f, 0f) == 1f, "dark key keeps white");
        check(dark(GREY, 0.1f, 0.1f, 0f) == 1f, "dark key keeps mid grey at low tolerance");
        // 2. Bright key removes white, keeps black
        check(bright(WHITE, 0.1f, 0.1f, 0f) == 0f, "bright key removes white");
        check(bright(BLACK, 0.1f, 0.1f, 0f) == 1f, "bright key keeps black");
        // 3. Brightness, not colour: a bright saturated colour is NOT black for the dark key,
        //    and a dark colour with the same hue is removed
        check(dark(new float[]{0f, 0.02f, 0f}, 0.1f, 0.05f, 0f) == 0f, "very dark green is removed by the dark key");
        check(dark(GREEN, 0.1f, 0.05f, 0f) == 1f, "pure green is bright (luma .72), kept by the dark key");
        // 4. Soft band is a ramp
        float m = dark(new float[]{0.15f, 0.15f, 0.15f}, 0.1f, 0.2f, 0f);
        check(m > 0f && m < 1f, "inside the soft band a luma key part-keeps");
        // 5. Tolerance widens the removed range
        check(dark(GREY, 0.6f, 0.05f, 0f) == 0f, "tolerance .6 removes grey with the dark key");
        // 6. Colour key unchanged and mode overload agrees with the old signature
        check(ChromaKey.keepFactor(WHITE, ChromaKey.MODE_COLOR, GREEN, 0.2f, 0.1f, 0f)
                == ChromaKey.keepFactor(WHITE, GREEN, 0.2f, 0.1f, 0f), "colour mode == old keepFactor");
        // 7. Packing: x is the mode (0 off, 1 colour, 2 dark, 3 bright); old specs pack exactly as before
        CompositingSpec s = new CompositingSpec();
        s.keyEnabled = true;
        check(ChromaKey.packParams(s)[0] == 1f, "default spec packs colour mode (x=1) as before");
        s.keyMode = ChromaKey.MODE_LUMA_DARK;
        check(ChromaKey.packParams(s)[0] == 2f, "dark luma packs x=2");
        s.keyMode = ChromaKey.MODE_LUMA_BRIGHT;
        check(ChromaKey.packParams(s)[0] == 3f, "bright luma packs x=3");
        s.keyEnabled = false;
        check(ChromaKey.packParams(s)[0] == 0f, "switch off packs 0 whatever the mode");
        s.keyEnabled = true; s.keyMode = 99;
        check(ChromaKey.packParams(s)[0] == 1f, "an unknown mode falls back to colour");
        // 8. The shader source knows the luma modes and keeps one signature
        check(ChromaKey.GLSL_KEY_FN.contains("fadKeyAlpha(vec3 straightRgb, float alpha, vec3 keyColor, vec4 params)"),
                "shader signature unchanged (both renderers still compile it)");
        check(ChromaKey.GLSL_KEY_FN.contains("dot("), "shader computes luma");
        // 9. JSON: round trip, legacy read, and the omit-default rule
        CompositingSpec l = new CompositingSpec();
        l.keyEnabled = true; l.keyMode = ChromaKey.MODE_LUMA_BRIGHT; l.keyTolerance = 0.3f;
        CompositingSpec back = CompositingSpec.fromJson(l.toJson());
        check(back.keyEnabled && back.keyMode == ChromaKey.MODE_LUMA_BRIGHT && back.keyTolerance == 0.3f,
                "luma mode survives save and load");
        check(l.copy().keyMode == ChromaKey.MODE_LUMA_BRIGHT, "copy keeps the mode");
        CompositingSpec cp = new CompositingSpec(); cp.copyFrom(l);
        check(cp.keyMode == ChromaKey.MODE_LUMA_BRIGHT, "copyFrom (undo restore) keeps the mode");
        CompositingSpec c = new CompositingSpec(); c.keyEnabled = true;
        check(!c.toJson().getAsJsonObject("chromaKey").has("mode"), "a colour key writes no mode (old files byte-identical)");
        check(CompositingSpec.fromJson(c.toJson()).keyMode == ChromaKey.MODE_COLOR, "legacy key reads as colour");
        check(l.needsSchema13() && !c.needsSchema13(), "a luma key stamps the newer schema; a colour key does not");
        check(ChromaKey.isActive(l), "an on luma key is active");

        System.out.println(fails == 0 ? "ALL PASS" : fails + " FAILED");
        if (fails != 0) System.exit(1);
    }
}
