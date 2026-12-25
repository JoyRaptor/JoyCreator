import com.fadcam.ui.faditor.export.SurroundUpmix;

/**
 * W1-P019 first slice: "5.1 surround sound" export (6-channel AAC instead of stereo).
 *
 * <p>Two halves. The up-mix numbers ({@link SurroundUpmix}, pure Java) run for real: each input
 * layout to six outputs, every input at unity on one output, no output fed twice (no clipping),
 * mono in the centre, stereo on the front pair, 5.1 untouched, 7 channels refused. The wiring is
 * source checks: in 5.1 mode EVERY item ends in the 6-channel chain (media3 mixes in the first
 * input's format, so one stereo item would fold the whole mix), the encoder gets the 5.1 bitrate,
 * a phone that cannot configure 6-channel AAC exports stereo, and the sheet's tick box is hidden
 * on such a phone and carries a hover label.
 *
 * <p>Run: {@code bash tools/jvm-harness/run-surround.sh}
 */
public class SurroundTest {

    static int pass = 0, fail = 0;

    static void check(boolean ok, String name) { if (ok) pass++; else { fail++; System.out.println("FAIL " + name); } }

    static String read(String path) {
        try {
            return new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(path)), "UTF-8");
        } catch (java.io.IOException e) {
            return "";
        }
    }

    /** The body of the first method whose declaration contains {@code decl}, braces balanced. */
    static String body(String src, String decl) {
        int at = src.indexOf(decl);
        if (at < 0) return "";
        int open = src.indexOf('{', at);
        if (open < 0) return "";
        int depth = 0;
        for (int i = open; i < src.length(); i++) {
            char c = src.charAt(i);
            if (c == '{') depth++;
            else if (c == '}' && --depth == 0) return src.substring(open, i + 1);
        }
        return "";
    }

    static int count(String s, String needle) {
        int n = 0;
        for (int i = s.indexOf(needle); i >= 0; i = s.indexOf(needle, i + needle.length())) n++;
        return n;
    }

    static float at(float[] c, int in, int out) { return c[in * SurroundUpmix.OUT + out]; }

    // Output positions as the AAC encoder reads them (the file's own order).
    static final int FC = 0, FL = 1, FR = 2, BL = 3, BR = 4, LFE = 5;

    static void matrices() {
        check(SurroundUpmix.OUT == 6, "5.1 output has six channels");
        for (int n : new int[]{1, 2, 3, 4, 5, 6}) {   // 6.1 and 7.1 share the back pair: MixSoundTest
            float[] c = SurroundUpmix.coefficients(n);
            check(c != null && c.length == n * 6, n + "ch: an n x 6 matrix");
            if (c == null || c.length != n * 6) continue;
            for (int in = 0; in < n; in++) {
                float sum = 0f; int fed = 0;
                for (int out = 0; out < 6; out++) {
                    float g = at(c, in, out);
                    check(g >= 0f && g <= 1f, n + "ch in" + in + "->out" + out + " gain within 0..1");
                    sum += g;
                    if (g > 0f) fed++;
                }
                check(Math.abs(sum - 1f) < 1e-6f && fed == 1, n + "ch in" + in + " goes to exactly one output at unity");
            }
            for (int out = 0; out < 6; out++) {
                float col = 0f;
                for (int in = 0; in < n; in++) col += at(c, in, out);
                check(col <= 1f + 1e-6f, n + "ch out" + out + " fed at most unity (no clipping)");
            }
        }
        float[] mono = SurroundUpmix.coefficients(1);
        check(mono != null && at(mono, 0, FC) == 1f && at(mono, 0, FL) == 0f && at(mono, 0, FR) == 0f,
                "mono goes to the centre only");
        float[] st = SurroundUpmix.coefficients(2);
        check(st != null && at(st, 0, FL) == 1f && at(st, 1, FR) == 1f
                && at(st, 0, FC) == 0f && at(st, 1, FC) == 0f && at(st, 0, BL) == 0f && at(st, 1, BR) == 0f
                && at(st, 0, LFE) == 0f, "stereo goes to front left/right, the rest silent");
        float[] four = SurroundUpmix.coefficients(4);
        check(four != null && at(four, 2, BL) == 1f && at(four, 3, BR) == 1f && at(four, 2, FC) == 0f,
                "4ch (FL FR BL BR): back pair to the back");
        float[] five = SurroundUpmix.coefficients(5);
        boolean noLfe = five != null;
        if (five != null) for (int in = 0; in < 5; in++) noLfe &= at(five, in, LFE) == 0f;
        check(noLfe && five != null && at(five, 2, FC) == 1f && at(five, 4, BR) == 1f,
                "5ch (FL FR FC BL BR): centre to centre, no LFE invented");
        // A 5.1 source is decoded as FL FR FC LFE BL BR; each must reach its own speaker.
        float[] six = SurroundUpmix.coefficients(6);
        check(six != null && at(six, 0, FL) == 1f && at(six, 1, FR) == 1f && at(six, 2, FC) == 1f
                && at(six, 3, LFE) == 1f && at(six, 4, BL) == 1f && at(six, 5, BR) == 1f,
                "5.1 sources: every channel to its own speaker");
        check(SurroundUpmix.coefficients(9) == null && SurroundUpmix.coefficients(0) == null,
                "9 channels and 0 have no mapping (refused, as in stereo)");
        check(SurroundUpmix.bitrate(-1) == 384_000 && SurroundUpmix.bitrate(0) == 384_000,
                "5.1 asks for 384 kbps when the encoder top is unknown");
        check(SurroundUpmix.bitrate(320_000) == 320_000 && SurroundUpmix.bitrate(512_000) == 384_000,
                "5.1 bitrate capped to the encoder's top");
    }

    static void wiring() {
        String em = read("app/src/main/java/com/fadcam/ui/faditor/export/ExportManager.java");
        check(!em.isEmpty(), "ExportManager readable");
        check(count(em, "new Composition.Builder(withStereoOutput(sequences, surroundOut(project)))") == 2
                        && !em.contains("withStereoOutput(sequences))"),
                "both composers end every sequence through the channel chain chosen for this project");
        String with = body(em, "List<EditedMediaItemSequence> withStereoOutput(");
        check(with.contains("surround ? surroundOutputChain() : stereoOutputChain()"),
                "in 5.1 mode every (non-gap) item gets the 6-channel chain");
        String chain = body(em, "List<AudioProcessor> surroundOutputChain()");
        check(chain.contains("SurroundUpmix.inputCounts()") && chain.contains("SurroundUpmix.coefficients(")
                        && chain.contains("SurroundUpmix.OUT") && chain.contains("EXPORT_AUDIO_SAMPLE_RATE"),
                "the 6-channel chain resamples to 48 kHz and mixes every input count to SurroundUpmix.OUT");
        String out = body(em, "boolean surroundOut(");
        check(out.contains("isSurround51()") && out.contains("SurroundSupport.encoderConfiguresSixChannels()"),
                "5.1 only when ticked AND a 6-channel AAC encoder configures (else stereo, export finishes)");
        String enc = body(em, "Codec.EncoderFactory exportEncoderFactory(");
        check(enc.contains("surroundOut(project) ? SurroundSupport.bitrate() : chooseExportAudioBitrate(project)") && enc.contains(".setBitrate(soundBitrate)")
                        && enc.contains("new OnTimeEncoders(context, b.build(), soundBitrate,"),
                "the encoder gets the 5.1 bitrate in 5.1 mode");

        String sup = read("app/src/main/java/com/fadcam/ui/faditor/export/SurroundSupport.java");
        check(sup.contains("getMaxInputChannelCount() >= SurroundUpmix.OUT") && sup.contains("MIMETYPE_AUDIO_AAC"),
                "capability: an AAC encoder listing >= 6 input channels");
        check(sup.contains("knownOrder(codec.getName())") && sup.contains("!knownOrder(info.getName())"),
                "only an encoder whose channel order we know writes 5.1");
        check(sup.contains("codec.configure(") && sup.contains("SurroundUpmix.OUT)"),
                "pre-export probe really configures a 6-channel AAC encoder");

        String act = read("app/src/main/java/com/fadcam/ui/faditor/FaditorEditorActivity.java");
        check(act.contains("R.string.export_surround_51") && act.contains("SurroundSupport.encoderListsSixChannels()"),
                "export sheet: the 5.1 tick box, hidden when the phone cannot write 5.1");
        check(act.contains("TooltipCompat.setTooltipText(surround51Box,")
                        && act.contains("getString(R.string.export_surround_51_hint)"),
                "the 5.1 tick box has a hover label");
        check(act.contains("setSurround51(") && act.contains("isSurround51()"),
                "the tick is read from and saved to the project's export settings");

        String es = read("app/src/main/java/com/fadcam/ui/faditor/model/ExportSettings.java");
        check(es.contains("private boolean surround51 = false;"), "5.1 is off by default");
        String ps = read("app/src/main/java/com/fadcam/ui/faditor/project/ProjectStorage.java");
        check(ps.contains("addProperty(\"surround51\"") && ps.contains("expObj, \"surround51\""),
                "the choice is saved with the project (and reaches the export process)");

        String strings = read("app/src/main/res/values/strings.xml");
        check(strings.contains("name=\"export_surround_51\"") && strings.contains("name=\"export_surround_51_hint\""),
                "English strings for the tick box and its hover label");
    }

    public static void main(String[] a) {
        matrices();
        wiring();
        System.out.println("SurroundTest: " + pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}
