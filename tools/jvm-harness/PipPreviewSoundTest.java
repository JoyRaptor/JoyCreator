/**
 * W1-P015 part 1: the PREVIEW plays a picture-in-picture's sound the way the export writes it.
 *
 * <p>The export ramps a PiP's sound by its volume curve and its fade-in / fade-out handles
 * ({@code VolumeAudioProcessor}, {@code FadeRamp}). The preview set each PiP player's volume once, from
 * {@code effectiveOverlayVolume} at {@code Long.MIN_VALUE} (the curve's first key, no fades), so a PiP faded on
 * screen but its sound stayed flat while editing. Now the view asks the host at the playhead every tick
 * ({@code overlayVolumeFor(clip, timelineMs)}), pushes on change, and the host answers with
 * {@code volumeAt x masterFadeFactorAt} on the PiP's own clock (timeline ms minus its start), the export's clock.
 *
 * <p>Source checks (the classes need Android to load). Optional first argument: a root folder to read the
 * sources from (used to run it against the old code). Run: {@code bash tools/jvm-harness/run-pipsound.sh}
 */
public class PipPreviewSoundTest {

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

    public static void main(String[] args) {
        if (args.length > 0) root = args[0].endsWith("/") ? args[0] : args[0] + "/";
        String base = "app/src/main/java/com/fadcam/ui/faditor/";

        // ── The authority: curve x fade at a clip-local time ──
        String lpc = read(base + "compositor/LayerPreviewController.java");
        String at = body(lpc, "public static float effectiveOverlayVolumeAt(");
        check(!at.isEmpty(), "effectiveOverlayVolumeAt found");
        check(at.contains("clip.volumeAt(clipLocalMs)"), "the volume curve is read at the clip-local time");
        check(at.contains("masterFadeFactorAt(clipLocalMs)"), "the fade handles multiply in (the export's ramp)");
        int gates = at.indexOf("isOverlayClipLaneMuted");
        check(gates >= 0 && gates < at.indexOf("masterFadeFactorAt"), "mute gates still come first");
        // The export reads its static base at MIN_VALUE; that path must stay the curve alone, no fade.
        check(at.contains("clipLocalMs == Long.MIN_VALUE"), "the no-time read (export base) is left unfaded");

        // ── The host answers at the playhead, on the PiP's own clock ──
        String act = read(base + "FaditorEditorActivity.java");
        String host = body(act, "public float overlayVolumeFor(@NonNull Clip clip, long timelineMs)");
        check(!host.isEmpty(), "the host's overlayVolumeFor takes the playhead");
        check(host.contains("effectiveOverlayVolumeAt("), "it asks the time-aware authority");
        check(host.contains("timelineMs - clip.getOverlayStartMs()"),
                "on the PiP's own clock (timeline minus its start, as the export)");

        // ── The view asks every tick, pushes on change ──
        String v = read(base + "compositor/OverlayVideoPreviewView.java");
        check(v.contains("float overlayVolumeFor(@NonNull Clip clip, long timelineMs);"),
                "the callback is asked at a time");
        String sync = body(v, "private void syncToTime()");
        check(sync.contains("applyActiveVolume()"), "the top PiP's volume is refreshed on the playback tick");
        String apply = body(v, "private void applyActiveVolume()");
        check(apply.contains("overlayVolumeFor(active, currentTimeMs)"), "the top PiP reads at the playhead");
        check(apply.contains("== activeVolume"), "the top PiP pushes on change only");
        String extra = body(v, "private void bindExtra(");
        check(extra.contains("overlayVolumeFor(clip, currentTimeMs)"), "the PiPs below read at the playhead too");
        String ensure = body(v, "private void ensureActive(");
        check(ensure.contains("activeVolume = Float.NaN"), "a fresh bind always pushes its volume");
        check(!v.contains("overlayVolumeFor(active)") && !v.contains("overlayVolumeFor(el.clip)")
                        && !v.contains("overlayVolumeFor(clip))"),
                "no caller is left reading the volume without a time");

        System.out.println("PipPreviewSoundTest: " + pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}
