import com.fadcam.ui.faditor.export.ClipVolumePlan;
import com.fadcam.ui.faditor.model.VolumeEnvelope;

/** STU-E3: a transition piece must carry the outgoing clip's volume curve, read from where the piece starts. */
public class TransitionVolumeTest {
    static int fails = 0;
    static void check(boolean c, String n) { System.out.println((c ? "PASS  " : "FAIL  ") + n); if (!c) fails++; }
    static boolean near(float a, float b) { return Math.abs(a - b) < 1e-3f; }

    public static void main(String[] a) {
        // Flat level 1.0, no curve: nothing to do (no processor, as before).
        ClipVolumePlan p = ClipVolumePlan.of(1.0f, null, null, 0);
        check(!p.needed(), "flat 1.0 and no curve -> no processor");
        // Flat level 0.5: static gain only.
        p = ClipVolumePlan.of(0.5f, null, null, 0);
        check(p.needed() && !p.hasEnvelope() && near(p.base, 0.5f), "flat 0.5 -> static gain, no envelope");
        // A fade-out drawn over the last second of a 10 s clip; the transition piece starts at 9.4 s.
        long[] t = {0, 9_000, 10_000};
        float[] v = {1f, 1f, 0f};
        p = ClipVolumePlan.of(1.0f, t, v, 9_400);
        check(p.needed() && p.hasEnvelope(), "fade-out curve -> envelope kept for the transition piece");
        check(p.startMs == 9_400, "envelope is read from where the piece starts on the clip's clock");
        // Piece-local 0 = clip 9.4 s: gain = 0.6 there; 0.6 s later the fade has reached 0.
        check(near(VolumeEnvelope.gainAt(p.times, p.vols, p.startMs, 1f), 0.6f), "start of the piece is mid-fade (0.6)");
        check(near(VolumeEnvelope.gainAt(p.times, p.vols, p.startMs + 600, 1f), 0f), "end of the piece reaches silence");
        // Base scales the multipliers (B1.Q).
        p = ClipVolumePlan.of(0.5f, t, v, 0);
        check(near(p.base, 0.5f) && p.hasEnvelope(), "base level kept alongside the envelope");
        // Mismatched or empty arrays are ignored, never crash.
        p = ClipVolumePlan.of(1.0f, new long[0], new float[0], 0);
        check(!p.needed(), "empty curve -> nothing");
        p = ClipVolumePlan.of(1.0f, new long[]{0, 1}, new float[]{1f}, 0);
        check(!p.hasEnvelope(), "mismatched curve arrays -> ignored");
        System.out.println(fails == 0 ? "ALL PASS" : fails + " FAILED");
        System.exit(fails == 0 ? 0 : 1);
    }
}
