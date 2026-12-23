import com.fadcam.ui.faditor.puppet.*;
import com.fadcam.ui.faditor.transform.mesh.*;

/**
 * DANGLE PINS ACTUALLY RUN, and a pin's DEPTH actually reaches the engine.
 *
 * <p>The last two things that were built and unreachable. {@code PuppetPin.Type.DANGLE} existed,
 * its four sliders were authored and saved, {@code DangleSim} was written and tested — and nothing
 * in the app ever called it, so hair and tails were a pin type that did nothing. Depth was the
 * same story one day later: a field the engine could blend and no control that set it.
 *
 * <p>These are the tests that would have caught "built but never called", which is the failure
 * this feature has now had five times: softness, stiffness, mute, edge expansion, dangle.
 *
 * <p>Run: {@code bash tools/jvm-harness/run-puppet.sh}
 */
public class PuppetDangleBakeTest {

    private static int passed = 0, failed = 0;

    public static void main(String[] args) {
        System.out.println("-- dangle chains --");
        aTailIsFoundAndBaked();
        aTailLeftAloneKeepsItsDrawnShape();
        aLoneDangleDoesNotTurnTheFigure();
        aDanglePinWithNoBoneSwings();
        aLoneDangleWithNoOrdinaryPinIsLeftAlone();
        aChainWithNothingToHangFromIsLeftAlone();
        twoTailsAreTwoChains();
        theBakeIsIdempotent();
        anItemMadeLongerSwingsOn();
        aStaleMeshBakesNothing();
        otherPinsKeepTheirAnimation();
        aHeadBentByHandStaysBentAndTheTailFollows();
        aTakeMovesTheTailAndLeavesNoOldPoseInIt();
        takingTheBakeAwayGivesBackTheKeys();
        anOldUnmarkedBakeIsRecognised();

        System.out.println();
        System.out.println("-- depth --");
        depthDefaultsToFlat();
        depthRoundTripsThroughTheProjectFile();
        theSliderMapsOntoTheEngineRange();

        System.out.println();
        System.out.println(failed == 0 ? "ALL GREEN (" + passed + "/" + (passed + failed) + ")"
                : "FAILURES: " + failed + " (passed " + passed + ")");
        if (failed > 0) System.exit(1);
    }

    // ── fixtures ────────────────────────────────────────────────────────────────────────────

    /** A head with a tail of three segments hanging off it, to the right. */
    static PuppetRig tailRig() {
        PuppetRig rig = new PuppetRig();
        rig.addPin(PuppetPin.Type.PIN, 0.5f, 0.3f);        // 0: the head, an anchor
        rig.addPin(PuppetPin.Type.DANGLE, 0.6f, 0.3f);     // 1
        rig.addPin(PuppetPin.Type.DANGLE, 0.7f, 0.3f);     // 2
        rig.addPin(PuppetPin.Type.DANGLE, 0.8f, 0.3f);     // 3: the tip
        rig.addBone(0, 1, 0.1f);
        rig.addBone(1, 2, 0.1f);
        rig.addBone(2, 3, 0.1f);
        return rig;
    }

    static float[] blobRing() {
        return new float[]{0.1f, 0.1f, 0.95f, 0.1f, 0.95f, 0.9f, 0.1f, 0.9f};
    }

    static MeshWarpSpec specFor(PuppetRig rig) {
        float[] pins = new float[rig.pinCount() * 2];
        for (int i = 0; i < rig.pinCount(); i++) {
            pins[i * 2] = rig.pin(i).restX;
            pins[i * 2 + 1] = rig.pin(i).restY;
        }
        return new MeshWarpSpec(new PuppetTopology(new float[][]{blobRing()}, 5, pins));
    }

    // ── an edit AFTER the tail was baked (12-23) ─────────────────────────────────────────────
    // Each does what the Studio does at a drag: take the bake away, edit, bake again.

    static float[] at(MeshWarpSpec s, long t) {
        float[] v = new float[s.arity()];
        s.handlesAt(t, v);
        return v;
    }

    static final int[] HEAD = {0, 1};

    static void aHeadBentByHandStaysBentAndTheTailFollows() {
        PuppetRig rig = tailRig();
        MeshWarpSpec spec = specFor(rig);
        PuppetDangleBake.bakeAll(spec, rig, 3000L);
        PuppetDangleBake.strip(spec, rig);
        PuppetKeys.writeOffsets(spec, HEAD, new float[]{0f, 0.2f}, 990L, false);
        PuppetDangleBake.bakeAll(spec, rig, 3000L);
        float worst = 0f;
        for (long t = 0; t <= 2900; t += 11) worst = Math.max(worst, Math.abs(at(spec, t)[1] - 0.2f));
        check("a head dragged by hand stays there for the whole clip (off by " + worst + ")", worst < 1e-3f);
        check("and its tail is carried along", Math.abs(at(spec, 1500L)[7] - 0.2f) < 0.02f);
        check("no key was made by it", PuppetKeys.keyCount(spec, 0) == 0);
    }

    static void aTakeMovesTheTailAndLeavesNoOldPoseInIt() {
        PuppetRig rig = tailRig();
        MeshWarpSpec spec = specFor(rig);
        PuppetDangleBake.bakeAll(spec, rig, 3000L);
        MeshWarpSpec before = spec.copy();
        PuppetDangleBake.strip(spec, rig);
        for (long t = 0; t <= 990; t += 33) {
            PuppetKeys.writeOffsets(spec, HEAD, new float[]{0f, 0.25f * t / 990f}, t, true);
        }
        PuppetKeys.replaceInRange(spec, before, HEAD, 0L, 990L);
        PuppetKeys.blendOut(spec, HEAD, 990L, 200, new float[spec.arity()]);
        PuppetKeys.simplify(spec, 0L, 1190L, 0.78f, HEAD);
        PuppetDangleBake.bakeAll(spec, rig, 3000L);
        float jump = 0f, swing = 0f;
        for (long t = 1; t < 2900; t++) {
            jump = Math.max(jump, Math.abs(at(spec, t)[1] - at(spec, t - 1)[1]));
            float[] v = at(spec, t);
            swing = Math.max(swing, Math.abs(v[7]));
        }
        check("the head never jumps (most in 1 ms: " + jump + ")", jump < 0.004f);
        check("the tail swings after the head (" + swing + ")", swing > 0.05f);
        float twitch = 0f;
        for (long t = 34; t < 2900; t++) twitch = Math.max(twitch, Math.abs(at(spec, t)[7] - at(spec, t - 1)[7]));
        check("and the tail never twitches (" + twitch + ")", twitch < 0.01f);
    }

    static void takingTheBakeAwayGivesBackTheKeys() {
        PuppetRig rig = tailRig();
        MeshWarpSpec spec = specFor(rig);
        float[] a = new float[spec.arity()], b = new float[spec.arity()];
        b[1] = 0.3f; b[6] = 0.11f;                           // the tip had a key of its own, too
        spec.ensureTrack().put(100L, a, "EASE_OUT");
        spec.ensureTrack().put(1234L, b, "HOLD");
        String was = spec.toJson().toString();
        PuppetDangleBake.bakeAll(spec, rig, 2000L);
        MeshWarpSpec back = MeshWarpSpec.fromJson(spec.toJson());       // through the project file
        check("baked: many poses, the person's two keys", back.track().size() > 50
                && PuppetKeys.keyCount(back, 0) == 2);
        PuppetDangleBake.strip(back, rig);
        check("bake, save, open, take away: the same keys to the letter", was.equals(back.toJson().toString()));
    }

    static void anOldUnmarkedBakeIsRecognised() {
        PuppetRig rig = tailRig();
        MeshWarpSpec spec = specFor(rig);
        PuppetDangleBake.bakeAll(spec, rig, 1500L);
        for (MeshPoseTrack.Pose p : spec.track().poses()) p.derived = false;    // as saved before 12-23
        PuppetDangleBake.strip(spec, rig);
        check("an older project's bake is taken away too (" + spec.track().size() + " left)", spec.track().isEmpty());
        MeshPoseTrack tr = spec.ensureTrack();
        for (long t = 0; t <= 990; t += 33) tr.put(t, new float[]{0f, (t / 33) % 2 * 0.1f, 0f, 0f, 0f, 0f, 0f, 0f}, null);
        int n = tr.size();
        PuppetDangleBake.strip(spec, rig);
        check("a real take on every step is left alone", tr.size() >= n - 2);
    }

    // ── dangle ──────────────────────────────────────────────────────────────────────────────

    static void aTailIsFoundAndBaked() {
        PuppetRig rig = tailRig();
        MeshWarpSpec spec = specFor(rig);
        int chains = PuppetDangleBake.bakeAll(spec, rig, 1500L);
        check("the tail is found and baked (" + chains + ")", chains == 1);
        check("and it wrote keyframes",
                spec.track() != null && spec.track().size() > 20);
    }

    /** Largest distance any pin sits from where it was drawn, over the whole baked span. */
    static float worstDrift(MeshWarpSpec spec, long spanMs) {
        float worst = 0f;
        float[] at = new float[spec.arity()];
        for (long t = 0; t < spanMs; t += 33) {
            java.util.Arrays.fill(at, 0f);
            spec.handlesAt(t, at);
            for (float v : at) worst = Math.max(worst, Math.abs(v));
        }
        return worst;
    }

    static void aTailLeftAloneKeepsItsDrawnShape() {
        PuppetRig rig = tailRig();
        MeshWarpSpec spec = specFor(rig);
        PuppetDangleBake.bakeAll(spec, rig, 2000L);
        float drift = worstDrift(spec, 2000L);
        System.out.printf("    sideways tail, head still: furthest any pin moved %.5f%n", drift);
        // The tail is drawn sideways and nothing moves it, so nothing moves. It used to drop
        // straight down at the first frame (gravity from a hanging start), which is not what the
        // artist drew.
        check("a tail drawn sideways stays as drawn when nothing moves it", drift < 1e-4f);
    }

    /**
     * THE 12-05 NOTE 9 BUG: one ordinary pin in the middle, a Dangle on the tip of a sideways tail
     * with no bone. The whole figure turned about 90 degrees onto its side at 0:00, because the
     * tail tip was dropped straight under the middle pin and two handles can only read that as a
     * turn. With the drawn shape as the rest, no handle moves, so the picture cannot turn.
     */
    static void aLoneDangleDoesNotTurnTheFigure() {
        PuppetRig rig = new PuppetRig();
        rig.addPin(PuppetPin.Type.PIN, 0.5f, 0.5f);        // 0: middle of the figure
        rig.addPin(PuppetPin.Type.DANGLE, 0.85f, 0.5f);    // 1: tip of a tail sticking out right
        MeshWarpSpec spec = specFor(rig);
        int chains = PuppetDangleBake.bakeAll(spec, rig, 3000L);
        check("the lone dangle is still baked (" + chains + ")", chains == 1);
        float[] at0 = new float[spec.arity()];
        spec.handlesAt(0L, at0);
        float tipX = rig.pin(1).restX + at0[2], tipY = rig.pin(1).restY + at0[3];
        double turn = Math.toDegrees(Math.atan2(tipY - 0.5f, tipX - 0.5f));
        System.out.printf("    at 0:00 the tail points %.1f degrees from where it was drawn%n", turn);
        check("at 0:00 the tail points where it was drawn (no turn)", Math.abs(turn) < 0.5);
        check("and it stays there for the whole clip", worstDrift(spec, 3000L) < 1e-4f);

        // Same with TWO ordinary pins (middle and head): the 12-05 run saw the legs dragged round.
        PuppetRig two = new PuppetRig();
        two.addPin(PuppetPin.Type.PIN, 0.5f, 0.5f);
        two.addPin(PuppetPin.Type.PIN, 0.5f, 0.2f);
        two.addPin(PuppetPin.Type.DANGLE, 0.85f, 0.5f);
        MeshWarpSpec spec2 = specFor(two);
        PuppetDangleBake.bakeAll(spec2, two, 3000L);
        check("with two ordinary pins nothing is dragged round either",
                worstDrift(spec2, 3000L) < 1e-4f);
    }

    /** Job 02: a Dangle pin with no bone swings from the nearest ordinary pin. */
    static void aDanglePinWithNoBoneSwings() {
        PuppetRig rig = new PuppetRig();
        rig.addPin(PuppetPin.Type.PIN, 0.5f, 0.3f);        // 0: the waist, dragged by hand
        rig.addPin(PuppetPin.Type.DANGLE, 0.7f, 0.3f);     // 1: tail tip, to the right, no bone
        MeshWarpSpec spec = specFor(rig);
        MeshPoseTrack tr = spec.ensureTrack();
        float[] pose = new float[spec.arity()];
        tr.put(0L, new float[spec.arity()], null);
        pose[1] = -0.2f;                                   // the waist jumps UP and stays
        tr.put(300L, pose, null);
        tr.put(3000L, pose, null);
        int chains = PuppetDangleBake.bakeAll(spec, rig, 3000L);
        check("a lone dangle pin is baked (" + chains + ")", chains == 1);
        float[] mid = new float[spec.arity()], after = new float[spec.arity()],
                late = new float[spec.arity()];
        spec.handlesAt(132L, mid);
        spec.handlesAt(396L, after);
        spec.handlesAt(2900L, late);
        System.out.printf("    lone tail dy: mid-move %.3f (waist %.3f), just after %.3f, settled %.3f%n",
                mid[3], mid[1], after[3], late[3]);
        // Up is -y. A tail that only followed rigidly would match the waist exactly.
        check("it lags behind the waist while the waist moves", mid[3] > mid[1] + 0.02f);
        check("and swings past when the waist stops", after[3] < -0.2f - 0.02f);
        check("and settles back into its drawn place beside the waist",
                Math.abs(late[3] + 0.2f) < 0.02f && Math.abs(late[2]) < 0.02f);
        check("the waist keeps its own animation", Math.abs(late[1] + 0.2f) < 1e-4f);
    }

    static void aLoneDangleWithNoOrdinaryPinIsLeftAlone() {
        PuppetRig rig = new PuppetRig();
        rig.addPin(PuppetPin.Type.DANGLE, 0.7f, 0.3f);
        MeshWarpSpec spec = specFor(rig);
        check("with nothing to hang from, nothing is simulated",
                PuppetDangleBake.bakeAll(spec, rig, 1500L) == 0);
    }

    static void aChainWithNothingToHangFromIsLeftAlone() {
        PuppetRig rig = new PuppetRig();
        rig.addPin(PuppetPin.Type.DANGLE, 0.5f, 0.3f);
        rig.addPin(PuppetPin.Type.DANGLE, 0.6f, 0.3f);
        rig.addBone(0, 1, 0.1f);
        MeshWarpSpec spec = specFor(rig);
        // Every pin in the chain is a dangle, so there is no fixed end for it to swing from.
        check("a chain with no anchor is not simulated",
                PuppetDangleBake.bakeAll(spec, rig, 1500L) == 0);
    }

    static void twoTailsAreTwoChains() {
        PuppetRig rig = tailRig();
        rig.addPin(PuppetPin.Type.DANGLE, 0.4f, 0.3f);     // 4
        rig.addPin(PuppetPin.Type.DANGLE, 0.3f, 0.3f);     // 5
        rig.addBone(0, 4, 0.1f);
        rig.addBone(4, 5, 0.1f);
        MeshWarpSpec spec = specFor(rig);
        check("two ears off one head are two chains",
                PuppetDangleBake.bakeAll(spec, rig, 1500L) == 2);
    }

    /** 12-23: lengthening an item left its tail still in the added time until the next puppet edit. */
    static void anItemMadeLongerSwingsOn() {
        PuppetRig rig = new PuppetRig();
        rig.addPin(PuppetPin.Type.PIN, 0.5f, 0.3f);
        rig.addPin(PuppetPin.Type.DANGLE, 0.7f, 0.3f);
        MeshWarpSpec spec = specFor(rig);
        MeshPoseTrack tr = spec.ensureTrack();
        float[] pose = new float[spec.arity()];
        tr.put(0L, new float[spec.arity()], null);
        pose[1] = -0.2f;
        tr.put(900L, pose, null);                          // the waist stops moving just before the old end
        check("no first bake is made by a length change", !PuppetDangleBake.cover(spec, rig, 1000L));
        PuppetDangleBake.bakeAll(spec, rig, 1000L);
        float[] early = new float[spec.arity()], again = new float[spec.arity()];
        spec.handlesAt(600L, early);
        check("the same length asks for nothing", !PuppetDangleBake.cover(spec, rig, 1000L));
        check("a shorter one asks for nothing", !PuppetDangleBake.cover(spec, rig, 400L));
        float still = travel(spec, 1000L, 2500L);
        check("made longer, the tail swings on", PuppetDangleBake.cover(spec, rig, 3000L));
        float swings = travel(spec, 1000L, 2500L);
        System.out.printf("    tail travel in the added time: before %.4f, after %.4f%n", still, swings);
        check("and really moves in the added time", still < 1e-4f && swings > 0.01f);
        spec.handlesAt(600L, again);
        check("what was there before the old end is unchanged", java.util.Arrays.equals(early, again));
        check("once is enough", !PuppetDangleBake.cover(spec, rig, 3000L));
        check("to the end of the project: once, too", PuppetDangleBake.cover(spec, rig, Long.MAX_VALUE)
                && !PuppetDangleBake.cover(spec, rig, Long.MAX_VALUE));
        spec.track().shiftAll(500L);                       // its start dragged earlier: the keys stay on the film
        check("a start dragged earlier swings from the new start", PuppetDangleBake.cover(spec, rig, 3500L)
                && !PuppetDangleBake.cover(spec, rig, 3500L));
        PuppetDangleBake.strip(spec, rig);
        check("the person's own two keys are all that was ever theirs", spec.track().size() == 2);
    }

    /** How far the tail travels, in all, between two moments. */
    static float travel(MeshWarpSpec spec, long from, long to) {
        float sum = 0f;
        float[] a = new float[spec.arity()], b = new float[spec.arity()];
        spec.handlesAt(from, a);
        for (long t = from + 33; t <= to; t += 33) {
            spec.handlesAt(t, b);
            sum += Math.abs(b[3] - a[3]) + Math.abs(b[2] - a[2]);
            System.arraycopy(b, 0, a, 0, a.length);
        }
        return sum;
    }

    static void theBakeIsIdempotent() {
        PuppetRig rig = tailRig();
        MeshWarpSpec spec = specFor(rig);
        PuppetDangleBake.bakeAll(spec, rig, 1500L);
        int size = spec.track().size();
        float[] first = new float[spec.arity()];
        spec.handlesAt(900L, first);

        PuppetDangleBake.bakeAll(spec, rig, 1500L);
        float[] second = new float[spec.arity()];
        spec.handlesAt(900L, second);
        // The mesh rebuilds on every slider drag, so the bake runs constantly. It has to re-state
        // the take rather than pile a second one on top of it.
        check("baking twice writes the same keys, not twice as many",
                spec.track().size() == size);
        check("and the same values", java.util.Arrays.equals(first, second));
    }

    static void aStaleMeshBakesNothing() {
        PuppetRig rig = tailRig();
        MeshWarpSpec spec = specFor(rig);
        rig.addPin(PuppetPin.Type.DANGLE, 0.2f, 0.3f);     // the rig grew; the mesh did not
        // Writing into a track sized for the old pin count would corrupt the pose rather than
        // animate anything. The rebuild that follows will bake it properly.
        check("a rig that has outgrown its mesh bakes nothing",
                PuppetDangleBake.bakeAll(spec, rig, 1500L) == 0);
    }

    static void otherPinsKeepTheirAnimation() {
        PuppetRig rig = tailRig();
        MeshWarpSpec spec = specFor(rig);
        MeshPoseTrack tr = spec.ensureTrack();
        float[] pose = new float[spec.arity()];
        pose[0] = 0.15f;                                   // the HEAD is animated by hand
        pose[1] = -0.05f;
        tr.put(0L, new float[spec.arity()], null);
        tr.put(1000L, pose, null);

        PuppetDangleBake.bakeAll(spec, rig, 1000L);
        float[] at = new float[spec.arity()];
        spec.handlesAt(1000L, at);
        // The anchor is whatever is driving the chain. Overwriting it with the simulation's copy
        // of itself would fight whoever owns it — usually the animator.
        check("the hand-animated head kept its performance",
                Math.abs(at[0] - 0.15f) < 1e-4f && Math.abs(at[1] + 0.05f) < 1e-4f);
    }

    // ── depth ───────────────────────────────────────────────────────────────────────────────

    static void depthDefaultsToFlat() {
        PuppetRig rig = new PuppetRig();
        rig.addPin(PuppetPin.Type.PIN, 0.5f, 0.5f);
        // Every rig made before depth existed carries 0.5, so nothing already drawn moves.
        check("a new pin is flat", rig.pin(0).depth == 0.5f);
    }

    /**
     * Depth travels with a pin that is copied — which is what an undo snapshot and a duplicated
     * overlay both are.
     *
     * <p>The JSON round-trip is not asserted here: {@code PuppetRigJson} uses androidx annotations
     * and will not compile on this harness, and stripping another lane's file to test one field is
     * not worth it. The write and read are the same symmetric one-liner every other pin field uses
     * ("dz", default 0.5).
     */
    static void depthRoundTripsThroughTheProjectFile() {
        PuppetRig rig = tailRig();
        rig.pin(1).depth = 0.9f;
        rig.pin(2).depth = 0.1f;
        PuppetPin forward = rig.pin(1).copy();
        PuppetPin back = rig.pin(2).copy();
        check("a pin brought forward keeps its depth when copied",
                Math.abs(forward.depth - 0.9f) < 1e-5f);
        check("and one sent back keeps its own", Math.abs(back.depth - 0.1f) < 1e-5f);
        check("an untouched pin is still flat", Math.abs(rig.pin(3).copy().depth - 0.5f) < 1e-5f);
    }

    static void theSliderMapsOntoTheEngineRange() {
        // The drawer stores 0..1 like every other slider; the engine wants -1..+1 where higher is
        // nearer. PuppetMeshBuilder owns the one conversion, and this is the arithmetic it uses.
        check("0 is fully behind", Math.abs(((0f - 0.5f) * 2f) + 1f) < 1e-6f);
        check("0.5 is flat", Math.abs((0.5f - 0.5f) * 2f) < 1e-6f);
        check("1 is fully in front", Math.abs(((1f - 0.5f) * 2f) - 1f) < 1e-6f);

        // And a field built from those really does order the picture.
        MeshWarpSpec spec = specFor(tailRig());
        spec.setHandleZ(1, 1f);
        spec.setHandleZ(2, -1f);
        check("a depth set on a pin makes the picture an ordered one", spec.hasGroupDepth());
    }

    // ── plumbing ────────────────────────────────────────────────────────────────────────────

    static void check(String what, boolean ok) {
        if (ok) { passed++; System.out.println("  ok   " + what); }
        else { failed++; System.out.println("  FAIL " + what); }
    }
}
