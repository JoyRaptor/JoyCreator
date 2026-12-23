/**
 * W1-P015: a picture-in-picture clip's fade-in / fade-out handles reach its SOUND in the export.
 *
 * <p>The handles ({@code Clip.masterFadeInMs/OutMs}) faded the PiP's picture (the export's opacity shader reads
 * {@code masterFadeFactorAt}) but the PiP audio loop in {@code ExportManager.buildOverlayAudioSequence} only ever
 * applied the volume level and the volume keyframes, so the sound came in and went out at full level while the
 * picture faded. The fix gives {@code VolumeAudioProcessor} the same ramp the picture uses ({@code FadeRamp}),
 * multiplied with any keyframe curve and read on the same clip-local clock, so a cut piece starts the ramp where
 * it starts the curve ({@code setEnvelopeStartMs}).
 *
 * <p>Behaviour checks on the ramp (loaded by reflection, so this compiles on the old code too) plus source checks
 * on the export wiring. Run: {@code bash tools/jvm-harness/run-pipfade.sh}
 */
public class PipFadeExportTest {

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
        int depth = 0;
        for (int i = open; i < src.length(); i++) {
            char c = src.charAt(i);
            if (c == '{') depth++;
            else if (c == '}' && --depth == 0) return src.substring(open, i + 1);
        }
        return "";
    }

    static java.lang.reflect.Method ramp;

    static float f(long in, long out, long dur, long ms) {
        try {
            return (Float) ramp.invoke(null, in, out, dur, ms);
        } catch (Exception e) {
            return Float.NaN;
        }
    }

    static boolean near(float a, float b) { return Math.abs(a - b) < 1e-4f; }

    public static void main(String[] args) {
        // ── The ramp itself ──
        try {
            ramp = Class.forName("com.fadcam.ui.faditor.model.FadeRamp")
                    .getMethod("factorAt", long.class, long.class, long.class, long.class);
        } catch (Exception e) {
            ramp = null;
        }
        check(ramp != null, "FadeRamp.factorAt(in, out, dur, ms) exists");
        if (ramp != null) {
            // 1 s in, 2 s out, 10 s clip.
            check(near(f(1000, 2000, 10000, 0), 0f), "silent at the clip's first ms");
            check(near(f(1000, 2000, 10000, 500), 0.5f), "half way up the fade-in");
            check(near(f(1000, 2000, 10000, 1000), 1f), "full at the end of the fade-in");
            check(near(f(1000, 2000, 10000, 5000), 1f), "full in the middle");
            check(near(f(1000, 2000, 10000, 9000), 0.5f), "half way down the fade-out");
            check(near(f(1000, 2000, 10000, 10000), 0f), "silent at the clip's last ms");
            check(near(f(0, 0, 10000, 0), 1f), "no handles = no change");
            // A cut piece starting 3 s into the clip reads the ramp from 3 s: the processor adds the
            // piece's clip-local start to its own clock, the same way it reads the keyframe curve.
            check(near(f(4000, 0, 10000, 3000 + 1000), 1f), "a piece cut in at 3 s reads the ramp from 3 s");
            check(near(f(4000, 0, 10000, 3000), 0.75f), "a piece cut in at 3 s starts three quarters up");
        }

        // ── The picture and the sound share the ramp ──
        String clip = read("app/src/main/java/com/fadcam/ui/faditor/model/Clip.java");
        String pic = body(clip, "public float masterFadeFactorAt(long clipMs)");
        check(pic.contains("FadeRamp.factorAt("), "the picture's fade uses the same ramp");

        // ── The processor applies it ──
        String vp = read("app/src/main/java/com/fadcam/ui/faditor/export/VolumeAudioProcessor.java");
        check(vp.contains("public void setFade(long inMs, long outMs, long durMs)"), "the volume stage takes a fade");
        String gain = body(vp, "private float gainAtMs(long ms)");
        check(gain.contains("FadeRamp.factorAt("), "the per-frame gain multiplies in the fade ramp");
        check(gain.contains("VolumeEnvelope.gainAt("), "the keyframe curve still applies (multiplied)");
        // STU-8p: the clock moved into clipMsAt (a sped-up sound clip's preview scales it); the same sum is in there.
        String clock = body(vp, "private long clipMsAt(long streamMs)");
        check(gain.contains("clipMsAt(ms)") && clock.contains("envelopeStartMs")
                        && clock.contains("streamOriginMs + streamMs"),
                "the fade reads the same clip-local clock as the curve (cut pieces)");
        String queue = body(vp, "public void queueInput(ByteBuffer inputBuffer)");
        int env = queue.indexOf("boolean enveloped =");
        check(env >= 0 && queue.indexOf("fade", env) > env && queue.indexOf("fade", env) < queue.indexOf(';', env),
                "a fade alone (no keyframes) still gets a per-frame gain");

        // ── The PiP audio loop wires it ──
        String em = read("app/src/main/java/com/fadcam/ui/faditor/export/ExportManager.java");
        String seq = body(em, "private List<EditedMediaItemSequence> buildOverlayAudioSequences(");
        int loop = seq.indexOf("for (long[] kr : keptPip)");
        String pip = loop >= 0 ? seq.substring(loop) : "";
        int setFade = pip.indexOf(".setFade(");
        check(setFade >= 0, "the PiP audio loop sets the fade on its volume stage");
        check(pip.contains("getMasterFadeInMs()") && pip.contains("getMasterFadeOutMs()"),
                "from the PiP's fade-in / fade-out handles");
        check(setFade >= 0 && pip.indexOf("getTrimmedDurationMs()", setFade) > setFade
                        && pip.indexOf("getTrimmedDurationMs()", setFade) < pip.indexOf(';', setFade),
                "over the PiP's whole on-screen length");
        int start = pip.indexOf("setEnvelopeStartMs(kr[0] - pipEditorStart)");
        check(start >= 0 && setFade >= 0 && start > setFade,
                "a cut piece offsets the fade the same way it offsets the curve");
        check(pip.contains("hasMasterFade()"), "a faded PiP at full level still gets a volume stage");

        // ── A 2x PiP: the fade-out ends at its ON-SCREEN end ──
        // The volume stage runs AFTER Sonic, so its clock is played (timeline) ms, the clock the handles are
        // dragged in. The length it is given must be the played length too: getTrimmedDurationMs() is the
        // source span divided by the speed.
        String trimmed = body(clip, "public long getTrimmedDurationMs()");
        check(trimmed.contains("/ speedMultiplier"), "getTrimmedDurationMs is the played length (source / speed)");
        int sonicAdd = pip.indexOf("fitToSpan(processors, speed,");
        int vpAdd = pip.indexOf("processors.add(vp)", Math.max(0, setFade));
        check(sonicAdd >= 0 && vpAdd > sonicAdd, "the volume stage runs after the speed change (timeline clock)");
        String fit = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/src/main/java/com/fadcam/ui/faditor/export/PieceSpan.java")), java.nio.charset.StandardCharsets.UTF_8);
        check(body(em, "private void fitToSpan(").contains("PieceSpan.addTo(aps, speed,") && fit.contains("aps.add(at++, sonic);") && fit.indexOf("new SpanEnd(") > fit.indexOf("aps.add(at++, sonic)"),
                "the speed goes in first of all, then the end of the piece");
        if (ramp != null) {
            // 10 s of source at 2x = 5 s on screen, 1 s fade-out handle.
            long played = (long) (10000 / 2.0f);
            check(near(f(0, 1000, played, 5000), 0f), "2x PiP: silent at its on-screen end (5 s)");
            check(near(f(0, 1000, played, 4500), 0.5f), "2x PiP: half way down 0.5 s before it");
            check(near(f(0, 1000, played, 3900), 1f), "2x PiP: full before the fade-out starts");
        }

        System.out.println("PipFadeExportTest: " + pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}
