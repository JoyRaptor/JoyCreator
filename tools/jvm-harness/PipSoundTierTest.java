import com.fadcam.ui.faditor.compositor.PipSoundPick;

/**
 * W1-P015 rest: the preview sounds every PiP the export mixes, not just the two with live decoders.
 *
 * <p>Part 1, {@link PipSoundPick}: which PiPs get a sound-only player. Part 2, source checks on
 * {@code OverlayVideoPreviewView} and {@code PipSoundTier}: the view asks for them every tick, the players never
 * decode video, play only while the master plays, follow the same volume / pan / effect-card authority as the live
 * PiPs, and go with the view's decoders (release, pause). Against the old code part 2 fails (no tier).</p>
 *
 * <p>Optional first argument: a root folder to read the sources from. Run: bash tools/jvm-harness/run-pipsound.sh</p>
 */
public class PipSoundTierTest {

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

    static int[] pick(long now, long[] s, long[] l, boolean[] pic, boolean[] hid, boolean[] live, float[] v) {
        return PipSoundPick.pick(s, l, pic, hid, live, v, now);
    }

    static String str(int[] a) { return java.util.Arrays.toString(a); }

    public static void main(String[] args) {
        if (args.length > 0) root = args[0].endsWith("/") ? args[0] : args[0] + "/";

        // ── Part 1: the pick ──
        // Five PiPs all on screen at 2 s, all opted in; the top two (indices 4, 3) have live decoders.
        long[] s = {0, 0, 1000, 1500, 500};
        long[] l = {5000, 5000, 5000, 5000, 5000};
        boolean[] pic = {true, true, true, true, true};
        boolean[] hid = new boolean[5];
        boolean[] live = {false, false, false, true, true};
        float[] v = {1f, 1f, 1f, 1f, 1f};
        check(str(pick(2000, s, l, pic, hid, live, v)).equals("[2, 1, 0]"),
                "the three stills below the live two sound, top first: " + str(pick(2000, s, l, pic, hid, live, v)));
        // Nothing live (no composite, decoders failed): every PiP but the cap.
        boolean[] none = new boolean[5];
        check(str(pick(2000, s, l, pic, hid, none, v)).equals("[4, 3, 2, 1]"), "capped at 4, nearest the front");
        // Not opted in / muted (volume 0), an image, hidden: silent, as the export.
        float[] v2 = {0f, 1f, 1f, 1f, 1f};
        boolean[] pic2 = {true, false, true, true, true};
        boolean[] hid2 = {false, false, true, false, false};
        check(str(pick(2000, s, l, pic2, hid2, live, v2)).length() == 2, "volume 0, image and hidden are skipped: "
                + str(pick(2000, s, l, pic2, hid2, live, v2)));
        // Off screen at the playhead: before its start, after its end.
        check(pick(999, s, l, pic, hid, live, v).length == 2 && pick(6600, s, l, pic, hid, live, v).length == 0,
                "only PiPs on screen at the playhead");
        check(pick(5000, s, l, pic, hid, live, v).length == 3 && pick(5001, s, l, pic, hid, live, v).length == 1, "its last ms still sounds, one ms later it does not (the live tier's own bound)");
        // A volume key at 0 right now (a fade's floor) means nothing to hear this tick.
        check(pick(2000, s, l, pic, hid, live, new float[] {0f, 0f, 0f, 1f, 1f}).length == 0, "fade floor: none");
        check(pick(2000, new long[0], new long[0], new boolean[0], new boolean[0], new boolean[0], new float[0]).length == 0,
                "no PiPs");

        // ── Part 2: the wiring ──
        String base = "app/src/main/java/com/fadcam/ui/faditor/compositor/";
        String view = read(base + "OverlayVideoPreviewView.java");
        String tier = read(base + "PipSoundTier.java");
        check(!tier.isEmpty(), "PipSoundTier exists");
        String sync = body(view, "private void syncToTime(");
        check(sync.contains("syncSoundTier("), "the view asks for the sound tier every tick (syncToTime)");
        String sst = body(view, "private void syncSoundTier(");
        check(sst.contains("PipSoundPick.pick("), "the view picks with PipSoundPick");
        check(sst.contains("extraFor(") && sst.contains("top"), "a PiP a live decoder plays is not doubled");
        check(sst.contains("overlayVolumeFor("), "volume from the same authority as the live PiPs");
        check(body(view, "public void releasePlayer(").contains("soundTier"), "release takes the sound players too");
        check(body(view, "public void pausePlayback(").contains("soundTier"), "pause takes the sound players too");
        check(body(view, "public void refreshAudioFx(").contains("soundTier"), "effect-card edits reach them");
        check(tier.contains("TRACK_TYPE_VIDEO") && tier.contains("setTrackTypeDisabled"), "sound-only: video never decoded");
        check(tier.contains("AudioCardRenderersFactory"), "cards, voice clean-up and pan as the live PiPs");
        String tsync = body(tier, "void sync(");
        check(tsync.contains("playing") && tsync.contains("pause()"), "plays only while the master plays");
        check(tier.contains("overlaySourceMsAt("), "on the PiP's own clock and speed, as the picture");
        check(tier.contains("setPlaybackParameters"), "at the PiP's speed");
        check(tier.contains(".pan("), "pan at the playhead");
        check(tier.contains("onPlayerError"), "a failing decoder stands the tier down, never crashes");

        System.out.println("PipSoundTierTest: " + pass + "/" + (pass + fail) + " pass");
        if (fail > 0) System.exit(1);
    }
}
