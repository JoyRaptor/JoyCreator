import com.fadcam.ui.faditor.puppet.*;
import com.fadcam.ui.faditor.transform.mesh.*;

/**
 * A picture rig's pin FOLLOWS A VOICE (puppet ledger C4): loud moves it, quiet brings it home, and it lands as ordinary
 * keys that leave every other pin alone.
 *
 * <p>Run: {@code bash tools/jvm-harness/run-puppet.sh}
 */
public class PuppetVoiceDriveTest {

    private static int passed = 0, failed = 0;

    public static void main(String[] args) {
        System.out.println("-- a pin follows a voice --");
        loudMovesThePinAndQuietBringsItHome();
        theTakeStartsAndEndsWhereThePinStood();
        otherPinsKeepWhatTheyHad();
        otherPinsKeepTheirAnimation();
        runningItAgainDoesNotDrift();
        silenceWritesNothing();
        noOverlapWritesNothing();
        theClipsTrimIsHonoured();

        System.out.println();
        System.out.println(failed == 0 ? "ALL GREEN (" + passed + "/" + (passed + failed) + ")"
                : "FAILURES: " + failed + " (passed " + passed + ")");
        if (failed > 0) System.exit(1);
    }

    static PuppetRig rig() {
        PuppetRig rig = new PuppetRig();
        rig.addPin(PuppetPin.Type.PIN, 0.5f, 0.3f);
        rig.addPin(PuppetPin.Type.PIN, 0.5f, 0.7f);   // 1: the jaw
        return rig;
    }

    static MeshWarpSpec spec(PuppetRig rig) {
        float[] pins = new float[rig.pinCount() * 2];
        for (int i = 0; i < rig.pinCount(); i++) {
            pins[i * 2] = rig.pin(i).restX;
            pins[i * 2 + 1] = rig.pin(i).restY;
        }
        float[] ring = {0.1f, 0.1f, 0.9f, 0.1f, 0.9f, 0.9f, 0.1f, 0.9f};
        return new MeshWarpSpec(new PuppetTopology(new float[][]{ring}, 5, pins));
    }

    /** Four seconds of sound, 10 ms buckets: quiet, a word at 1.0–1.6 s, quiet, a word at 2.5–3.0 s, quiet. */
    static float[] twoWords() {
        float[] a = new float[400];
        for (int i = 100; i < 160; i++) a[i] = 0.8f;
        for (int i = 250; i < 300; i++) a[i] = 0.6f;
        return a;
    }

    static PuppetVoiceDrive.Sound sound(float[] amps, long start, long end, long in) {
        return new PuppetVoiceDrive.Sound(start, end, in, amps, 10L, 0L);
    }

    static float yAt(MeshWarpSpec s, long t) {
        float[] pose = new float[s.arity()];
        PuppetKeys.readPose(s, t, pose);
        return pose[3];
    }

    static void loudMovesThePinAndQuietBringsItHome() {
        PuppetRig rig = rig();
        MeshWarpSpec s = spec(rig);
        int keys = PuppetVoiceDrive.drive(s, rig, 1, 0f, 0.06f, sound(twoWords(), 0, 4000, 0), 0, 4000);
        check("keys are written (" + keys + ")", keys > 2);
        check("the first word pulls the jaw down (" + yAt(s, 1300) + ")", yAt(s, 1300) > 0.045f);
        check("it is home between the words (" + yAt(s, 2200) + ")", Math.abs(yAt(s, 2200)) < 0.008f);
        check("the second word moves it again (" + yAt(s, 2750) + ")", yAt(s, 2750) > 0.025f);
        check("and it was home before the first (" + yAt(s, 600) + ")", Math.abs(yAt(s, 600)) < 0.002f);
        check("thinned, not a key per frame (" + keys + ")", keys < 60);
    }

    static void theTakeStartsAndEndsWhereThePinStood() {
        PuppetRig rig = rig();
        MeshWarpSpec s = spec(rig);
        s.handles()[3] = 0.02f;
        float[] loud = new float[400];
        java.util.Arrays.fill(loud, 0.7f);
        PuppetVoiceDrive.drive(s, rig, 1, 0f, 0.06f, sound(loud, 0, 4000, 0), 0, 4000);
        check("starts where it stood (" + yAt(s, 0) + ")", Math.abs(yAt(s, 0) - 0.02f) < 1e-4f);
        check("ends where it stood (" + yAt(s, 4000) + ")", Math.abs(yAt(s, 4000) - 0.02f) < 1e-4f);
        check("and adds the voice on top (" + yAt(s, 2000) + ")", yAt(s, 2000) > 0.065f);
    }

    static void otherPinsKeepWhatTheyHad() {
        PuppetRig rig = rig();
        MeshWarpSpec s = spec(rig);
        s.handles()[0] = 0.11f;                       // pin 0 is bent, not animated
        PuppetVoiceDrive.drive(s, rig, 1, 0f, 0.06f, sound(twoWords(), 0, 4000, 0), 0, 4000);
        float[] pose = new float[s.arity()];
        boolean held = true;
        for (long t = 0; t <= 4000; t += 100) {
            PuppetKeys.readPose(s, t, pose);
            if (Math.abs(pose[0] - 0.11f) > 1e-4f || Math.abs(pose[1]) > 1e-4f) held = false;
        }
        check("the other pin keeps its still bend", held);
    }

    static void otherPinsKeepTheirAnimation() {
        PuppetRig rig = rig();
        MeshWarpSpec s = spec(rig);
        s.ensureTrack().put(0, new float[]{0f, 0f, 0f, 0f}, "linear");
        s.ensureTrack().put(4000, new float[]{0.2f, 0f, 0f, 0f}, "linear");
        PuppetVoiceDrive.drive(s, rig, 1, 0f, 0.06f, sound(twoWords(), 0, 4000, 0), 0, 4000);
        float[] pose = new float[s.arity()];
        PuppetKeys.readPose(s, 2000, pose);
        check("the voice still moves its own pin (" + yAt(s, 1300) + ")", yAt(s, 1300) > 0.045f);
        PuppetKeys.readPose(s, 2000, pose);
        check("the other pin is still halfway along its move (" + pose[0] + ")", Math.abs(pose[0] - 0.1f) < 0.015f);
        PuppetKeys.readPose(s, 4000, pose);
        check("and still arrives (" + pose[0] + ")", Math.abs(pose[0] - 0.2f) < 1e-3f);
    }

    static void runningItAgainDoesNotDrift() {
        PuppetRig rig = rig();
        MeshWarpSpec s = spec(rig);
        PuppetVoiceDrive.drive(s, rig, 1, 0f, 0.06f, sound(twoWords(), 0, 4000, 0), 0, 4000);
        float once = yAt(s, 1300), quiet = yAt(s, 2200);
        PuppetVoiceDrive.drive(s, rig, 1, 0f, 0.06f, sound(twoWords(), 0, 4000, 0), 0, 4000);
        check("the same words move it the same (" + once + " / " + yAt(s, 1300) + ")",
                Math.abs(yAt(s, 1300) - once) < 0.005f);
        check("and quiet is still quiet", Math.abs(yAt(s, 2200) - quiet) < 0.005f);
        PuppetVoiceDrive.drive(s, rig, 1, 0.06f, 0f, sound(twoWords(), 0, 4000, 0), 0, 4000);
        check("a new direction replaces the old one (" + yAt(s, 1300) + ")", Math.abs(yAt(s, 1300)) < 0.008f);
    }

    static void silenceWritesNothing() {
        PuppetRig rig = rig();
        MeshWarpSpec s = spec(rig);
        int keys = PuppetVoiceDrive.drive(s, rig, 1, 0f, 0.06f, sound(new float[400], 0, 4000, 0), 0, 4000);
        check("silence writes nothing", keys == 0 && !PuppetKeys.isAnimated(s));
    }

    static void noOverlapWritesNothing() {
        PuppetRig rig = rig();
        MeshWarpSpec s = spec(rig);
        int keys = PuppetVoiceDrive.drive(s, rig, 1, 0f, 0.06f, sound(twoWords(), 9000, 13000, 0), 0, 4000);
        check("a sound that is not under the picture writes nothing", keys == 0 && !PuppetKeys.isAnimated(s));
    }

    static void theClipsTrimIsHonoured() {
        PuppetRig rig = rig();
        MeshWarpSpec s = spec(rig);
        // the picture starts at 5 s; the sound starts at 6 s and plays from 0.5 s into its file
        PuppetVoiceDrive.drive(s, rig, 1, 0f, 0.06f, sound(twoWords(), 6000, 9500, 500), 5000, 10000);
        // first word at source 1.0–1.6 s = timeline 6.5–7.1 s = picture 1.5–2.1 s
        check("the word lands where it is heard (" + yAt(s, 1850) + ")", yAt(s, 1850) > 0.045f);
        check("and not where the file alone would put it (" + yAt(s, 1150) + ")", Math.abs(yAt(s, 1150)) < 0.008f);
    }

    static void check(String what, boolean ok) {
        if (ok) { passed++; System.out.println("  ok    " + what); }
        else { failed++; System.out.println("  FAIL  " + what); }
    }
}
