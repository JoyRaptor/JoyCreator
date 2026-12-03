package com.fadcam.ui.faditor.export;

import com.fadcam.ui.faditor.model.VolumeEnvelope;

/** STU-E3: a transition piece keeps the clip's drawn fade. Pure Java; no Media3. */
public class ClipVolumePlanProbe {
    static int fails = 0;
    static void check(boolean c, String n) { System.out.println((c ? "PASS  " : "FAIL  ") + n); if (!c) fails++; }
    static float gain(ClipVolumePlan p, long msIntoPiece) {
        return p.level * VolumeEnvelope.gainAt(p.times, p.vols, p.startMs + msIntoPiece, 1f);
    }
    public static void main(String[] a) {
        long[] t = {0L, 9400L, 10000L};
        float[] v = {1f, 1f, 0f};
        ClipVolumePlan p = ClipVolumePlan.of(1f, t, v, 9400L);
        check(p != null && p.hasEnvelope(), "a clip with a drawn fade gives the transition piece an envelope");
        check(Math.abs(gain(p, 0) - 1f) < 1e-4f, "piece start: full volume");
        check(Math.abs(gain(p, 300) - 0.5f) < 1e-4f, "half way through the blend: half volume");
        check(gain(p, 600) < 1e-4f, "end of the blend: silent");
        ClipVolumePlan boosted = ClipVolumePlan.of(1.5f, t, v, 9400L);
        check(Math.abs(gain(boosted, 0) - 1.5f) < 1e-4f, "boosted clip: the fade starts from its boosted level");
        check(ClipVolumePlan.of(1f, null, null, 0L) == null, "unity, no envelope: nothing added");
        ClipVolumePlan flat = ClipVolumePlan.of(0.5f, null, null, 0L);
        check(flat != null && !flat.hasEnvelope() && flat.level == 0.5f, "flat level only");
        check(ClipVolumePlan.of(1f, new long[0], new float[0], 0L) == null, "empty envelope = none");
        check(ClipVolumePlan.of(1f, new long[]{0L}, new float[]{1f, 0f}, 0L) == null, "mismatched arrays = none");
        check(ClipVolumePlan.of(1f, t, v, -5L).startMs == 0L, "negative start clamps to 0");
        System.out.println(fails == 0 ? "ALL GREEN" : fails + " FAILURES");
        System.exit(fails == 0 ? 0 : 1);
    }
}
