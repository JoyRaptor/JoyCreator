/**
 * W1-P015: a picture-in-picture's FIRST volume keyframe was applied twice in the export.
 *
 * <p>The PiP audio sequence takes its static base from {@code LayerPreviewController.effectiveOverlayVolume}
 * (the no-time read, {@code Long.MIN_VALUE}) and hands {@code VolumeAudioProcessor} the curve as multipliers over
 * that base (B1.Q). The no-time read returned {@code clip.volumeAt(MIN_VALUE)}, which is level x the FIRST key, so
 * the first key multiplied in once as the base and again through the curve: a 50% first key played at 25%, and a
 * 0% first key made the base 0, which the sequence reads as "no sound" and dropped the PiP from the file.
 *
 * <p>The fix: the no-time read answers the static level alone. The main clip paths and the sound lanes already
 * use {@code getVolumeLevel()} as the base; guarded here so they stay that way. Source checks plus the export's
 * gain arithmetic on the real {@code VolumeEnvelope}. Optional first argument: a root to read sources from.
 * Run: {@code bash tools/jvm-harness/run-pipkeytwice.sh}
 */
public class PipKeyTwiceTest {

    static int pass = 0, fail = 0;
    static String root = "";

    static void check(boolean ok, String name) { if (ok) pass++; else { fail++; System.out.println("FAIL " + name); } }

    static String read(String path) {
        try {
            return new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(root + path)), "UTF-8");
        } catch (java.io.IOException e) {
            return "";
        }
    }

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
        if (args.length > 0) root = args[0].endsWith("/") ? args[0] : args[0] + "/";
        String base = "app/src/main/java/com/fadcam/ui/faditor/";

        // ── The base the PiP export uses ──
        String lpc = read(base + "compositor/LayerPreviewController.java");
        String at = body(lpc, "public static float effectiveOverlayVolumeAt(");
        check(!at.isEmpty(), "effectiveOverlayVolumeAt found");
        int min = at.indexOf("clipLocalMs == Long.MIN_VALUE");
        String minLine = min >= 0 ? at.substring(min, at.indexOf(';', min)) : "";
        check(minLine.contains("getVolumeLevel()"), "the no-time read is the static level");
        check(!minLine.contains("volumeAt("), "the no-time read does not fold in the curve's first key");

        String em = read(base + "export/ExportManager.java");
        String seq = body(em, "private List<EditedMediaItemSequence> buildOverlayAudioSequences(");
        check(seq.contains("LayerPreviewController.effectiveOverlayVolume(c, lanes)"),
                "the PiP export takes its base from the no-time read");
        check(seq.contains("vp.setVolume(volume)") && seq.contains("vp.setVolumeEnvelope(times, vols)"),
                "and multiplies the curve over it");

        // ── The export's gain arithmetic with the fixed base (level 1, first key 0.5 then 1) ──
        long[] t = {0, 1000};
        float[] k = {0.5f, 1f};
        float level = 1f;
        float baseNow = level;                                   // the fix: the level alone
        float g0 = baseNow * com.fadcam.ui.faditor.model.VolumeEnvelope.gainAt(t, k, 0, 1f);
        check(Math.abs(g0 - 0.5f) < 1e-4f, "a 50% first key plays at 50%, not 25%");
        float[] kz = {0f, 1f};
        float g1 = baseNow * com.fadcam.ui.faditor.model.VolumeEnvelope.gainAt(t, kz, 1000, 1f);
        check(baseNow > 0f && Math.abs(g1 - 1f) < 1e-4f, "a 0% first key keeps the PiP's sound (fades up to full)");

        // ── Main clip and lane paths keep the level as their base ──
        // E5 (12-10): the clip body, its transition piece and the sound-only pass all take their volume
        // from ClipPieceSound, which uses forPiece (its base is checked under "transition pieces" below).
        String cps = read(base + "export/ClipPieceSound.java");
        check(cps.contains("VolumeAudioProcessor.forPiece(clip, clipLocalStartMs)"),
                "main clip sequence: base is the level (ClipPieceSound uses forPiece)");
        int uses = 0;
        for (int cpsAt = em.indexOf("ClipPieceSound.addTo("); cpsAt >= 0; cpsAt = em.indexOf("ClipPieceSound.addTo(", cpsAt + 1)) uses++;
        check(uses == 3 && !em.contains("boolean volumeAdjusted"),
                "main clip item: base is the level (body, transition piece and sound-only pass use ClipPieceSound, " + uses + ")");
        String lane = read(base + "audio/fx/AudioFxChainFactory.java");
        check(lane.contains("vp.setVolume(clip.getVolumeLevel());") && !lane.contains("vp.setVolume(clip.volumeAt("),
                "sound lanes: base is the level");
        String vp = read(base + "export/VolumeAudioProcessor.java");
        String piece = body(vp, "public static VolumeAudioProcessor forPiece(");
        check(piece.contains("float level = clip.getVolumeLevel();"), "transition pieces: base is the level");

        System.out.println("PipKeyTwiceTest: " + pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}
