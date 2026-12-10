import com.fadcam.ui.faditor.puppet.PuppetKeys;
import com.fadcam.ui.faditor.puppet.PuppetPin;
import com.fadcam.ui.faditor.puppet.PuppetRig;
import com.fadcam.ui.faditor.puppet.PuppetRingMesh;
import com.fadcam.ui.faditor.transform.mesh.LatticeTopology;
import com.fadcam.ui.faditor.transform.mesh.MeshBuffers;
import com.fadcam.ui.faditor.transform.mesh.MeshWarpSpec;
import com.fadcam.ui.faditor.transform.mesh.PuppetDeformer;
import com.fadcam.ui.faditor.transform.mesh.PuppetTopology;

/**
 * P010 stage 2: PINS ON A VIDEO FRAME, the pure half.
 *
 * <p>A video PiP is pinned with the picture's own pin tool. The one thing that differs is the
 * outline: a frame is opaque edge to edge, so its mesh is the frame's rectangle
 * ({@code PuppetRingMesh.frameRing}) instead of a traced alpha edge. From there the frame goes
 * through the SAME {@code PuppetRingMesh.build} (triangles, weights, knobs, the renderer's budget)
 * and {@code carryPose} the picture path uses. These tests measure the mesh, the bend and the
 * pose bookkeeping; the GL readback (PipPuppetGlTest, on the emulator) measures the pixels.
 *
 * <p>Planted faults that must fail: a corners-only frame ring (the sides could not bend) and a
 * pin removal carried without its index shift (every pin would take its neighbour's pose).
 *
 * <p>Run: {@code bash tools/jvm-harness/run-pippuppet.sh}
 */
public class PipPuppetFrameTest {

    private static int passed = 0, failed = 0;

    // The renderer's budgets, by MeshStampGl's own formula (MeshStampGl itself needs GL).
    private static final int T = LatticeTopology.tessellationFor(LatticeTopology.L3);
    private static final int INDEX_BUDGET = T * T * 6;
    private static final int VERT_BUDGET = Math.min((T + 1) * (T + 1), INDEX_BUDGET / 6);

    public static void main(String[] args) {
        belowTwoPinsThereIsNoMesh();
        theFrameMeshCoversTheWholeFrame();
        thePinsBendTheFrameAndItsSides();
        aCornersOnlyRingIsMeasurablyWrong();
        aRebuildKeepsThePoseAndTheKeys();
        aRemovalWithoutTheShiftIsMeasurablyWrong();
        theSignatureFollowsThePins();
        theFrameMeshSurvivesTheFileFormat();
        System.out.println(failed == 0 ? "ALL GREEN (" + passed + "/" + (passed + failed) + ")"
                : "FAILURES: " + failed + " (passed " + passed + ")");
        if (failed > 0) System.exit(1);
    }

    private static void check(String what, boolean ok) {
        if (ok) { passed++; System.out.println("PASS  " + what); }
        else { failed++; System.out.println("FAIL  " + what); }
    }

    /** Three pins across the frame: left, middle-top, right. */
    private static PuppetRig rig3() {
        PuppetRig r = new PuppetRig();
        r.addPin(PuppetPin.Type.PIN, 0.2f, 0.5f);
        r.addPin(PuppetPin.Type.FREE, 0.5f, 0.3f);
        r.addPin(PuppetPin.Type.FREE, 0.8f, 0.5f);
        return r;
    }

    private static MeshWarpSpec frame(PuppetRig r) {
        return PuppetRingMesh.buildFrame(r, VERT_BUDGET, INDEX_BUDGET);
    }

    private static MeshBuffers solved(PuppetTopology t, float[] pose) {
        MeshBuffers b = new MeshBuffers();
        b.bind(t);
        return new PuppetDeformer().solve(t, b, pose) ? b : null;
    }

    /** Index of the rest vertex nearest (x, y), and its distance. */
    private static int nearest(MeshBuffers b, int count, float x, float y, float[] dist) {
        int best = -1;
        float bd = Float.MAX_VALUE;
        for (int v = 0; v < count; v++) {
            float dx = b.rest[v * 2] - x, dy = b.rest[v * 2 + 1] - y;
            float d = (float) Math.sqrt(dx * dx + dy * dy);
            if (d < bd) { bd = d; best = v; }
        }
        dist[0] = bd;
        return best;
    }

    private static float moved(MeshBuffers b, int v) {
        float mx = b.positions[v * 2] - b.rest[v * 2];
        float my = b.positions[v * 2 + 1] - b.rest[v * 2 + 1];
        return (float) Math.sqrt(mx * mx + my * my);
    }

    static void belowTwoPinsThereIsNoMesh() {
        PuppetRig r = new PuppetRig();
        check("no pins: no mesh", frame(r) == null);
        r.addPin(PuppetPin.Type.PIN, 0.5f, 0.5f);
        check("one pin: no mesh (MLS needs two)", frame(r) == null);
        r.addPin(PuppetPin.Type.FREE, 0.7f, 0.5f);
        check("two pins: a mesh", frame(r) != null);
    }

    static void theFrameMeshCoversTheWholeFrame() {
        MeshWarpSpec s = frame(rig3());
        check("a frame mesh is built", s != null);
        if (s == null) return;
        check("it is a puppet topology", s.topology() instanceof PuppetTopology);
        PuppetTopology t = (PuppetTopology) s.topology();
        check("one handle per pin", t.handleCount() == 3);
        check("within the renderer's vertex budget (" + t.vertexCount() + " <= " + VERT_BUDGET + ")",
                t.vertexCount() <= VERT_BUDGET);
        check("within the renderer's index budget", t.indexCount() <= INDEX_BUDGET);
        MeshBuffers b = new MeshBuffers();
        b.bind(t);
        float minX = 9, minY = 9, maxX = -9, maxY = -9;
        for (int v = 0; v < t.vertexCount(); v++) {
            minX = Math.min(minX, b.rest[v * 2]); maxX = Math.max(maxX, b.rest[v * 2]);
            minY = Math.min(minY, b.rest[v * 2 + 1]); maxY = Math.max(maxY, b.rest[v * 2 + 1]);
        }
        check("the mesh reaches every edge of the frame (" + minX + "," + minY + " .. " + maxX + ","
                + maxY + ")", Math.abs(minX) < 1e-4f && Math.abs(minY) < 1e-4f
                && Math.abs(maxX - 1f) < 1e-4f && Math.abs(maxY - 1f) < 1e-4f);
        float[] d = new float[1];
        nearest(b, t.vertexCount(), 1f, 0.5f, d);
        check("the right side has a point at its middle (the sides can bend)", d[0] < 1e-4f);
        check("the rest pose is no warp (an unposed rig draws the plain frame)", !s.hasWarp());
    }

    static void thePinsBendTheFrameAndItsSides() {
        MeshWarpSpec s = frame(rig3());
        if (s == null) { check("frame mesh for the bend", false); return; }
        PuppetTopology t = (PuppetTopology) s.topology();
        float[] pose = new float[t.handleArity()];
        pose[2 * 2] = 0.10f;       // the right pin, dragged right and up
        pose[2 * 2 + 1] = -0.08f;
        s.handles()[2 * 2] = pose[2 * 2];
        s.handles()[2 * 2 + 1] = pose[2 * 2 + 1];
        check("a dragged pin is a warp", s.hasWarp());
        MeshBuffers b = solved(t, pose);
        check("the deformer solves the frame", b != null);
        if (b == null) return;
        float[] d = new float[1];
        int atPin = nearest(b, t.vertexCount(), 0.8f, 0.5f, d);
        float pinMove = moved(b, atPin);
        check("the frame under the dragged pin follows it (" + pinMove + " of 0.128)",
                Math.abs(pinMove - 0.128f) < 0.03f && d[0] < 0.05f);
        int anchor = nearest(b, t.vertexCount(), 0.2f, 0.5f, d);
        check("the anchored left pin holds (" + moved(b, anchor) + ")", moved(b, anchor) < 0.02f);
        int side = nearest(b, t.vertexCount(), 1f, 0.5f, d);
        check("the right SIDE bends with it (" + moved(b, side) + ")", moved(b, side) > 0.04f);
    }

    static void aCornersOnlyRingIsMeasurablyWrong() {
        // The fault: an outline of the four corners only. The side has no middle to move, so the
        // check "the right side bends" above has nothing to measure; caught here.
        MeshWarpSpec s = PuppetRingMesh.build(new float[][]{{0f, 0f, 1f, 0f, 1f, 1f, 0f, 1f}},
                rig3(), VERT_BUDGET, INDEX_BUDGET, null);
        if (s == null) { check("corners-only fault built", false); return; }
        MeshBuffers b = new MeshBuffers();
        b.bind((PuppetTopology) s.topology());
        float[] d = new float[1];
        nearest(b, s.topology().vertexCount(), 1f, 0.5f, d);
        check("planted fault caught: a corners-only ring has no side middle (" + d[0] + " away)",
                d[0] > 1e-3f);
    }

    static void aRebuildKeepsThePoseAndTheKeys() {
        PuppetRig r = new PuppetRig();
        r.addPin(PuppetPin.Type.PIN, 0.2f, 0.5f);
        r.addPin(PuppetPin.Type.FREE, 0.8f, 0.5f);
        MeshWarpSpec old = PuppetRingMesh.rebuildFrame(r, null, -1, VERT_BUDGET, INDEX_BUDGET);
        if (old == null) { check("first frame build", false); return; }
        old.handles()[2] = 0.10f;
        old.handles()[3] = 0.05f;
        PuppetKeys.writeOffsets(old, PuppetKeys.componentsOf(0), new float[]{0.03f, 0.02f}, 500L, true);
        PuppetKeys.writeOffsets(old, PuppetKeys.componentsOf(1), new float[]{0.04f, -0.03f}, 500L, true);

        r.addPin(PuppetPin.Type.FREE, 0.5f, 0.2f);
        MeshWarpSpec grown = PuppetRingMesh.rebuildFrame(r, old, -1, VERT_BUDGET, INDEX_BUDGET);
        if (grown == null) { check("rebuild after adding a pin", false); return; }
        check("adding a pin keeps the right pin's bend",
                Math.abs(grown.handles()[2] - 0.10f) < 1e-5f && Math.abs(grown.handles()[3] - 0.05f) < 1e-5f);
        float[] at = new float[grown.arity()];
        check("the pose can be read at the key", PuppetKeys.readPose(grown, 500L, at));
        check("adding a pin keeps the left pin's KEY (" + at[0] + "," + at[1] + ")",
                Math.abs(at[0] - 0.03f) < 1e-4f && Math.abs(at[1] - 0.02f) < 1e-4f);
        check("the new pin starts at rest",
                Math.abs(grown.handles()[4]) < 1e-6f && Math.abs(grown.handles()[5]) < 1e-6f);
        check("adding a pin keeps the right pin's KEY (" + at[2] + "," + at[3] + ")",
                Math.abs(at[2] - 0.04f) < 1e-4f && Math.abs(at[3] + 0.03f) < 1e-4f);

        // The editor snapshots a deep copy before a removal (puppetDeletePin), as here.
        MeshWarpSpec before = grown.copy();
        r.removePin(0);
        MeshWarpSpec shrunk = PuppetRingMesh.rebuildFrame(r, before, 0, VERT_BUDGET, INDEX_BUDGET);
        if (shrunk == null) { check("rebuild after removing a pin", false); return; }
        // With a track, the track is what draws: pin 0 at the key must now be what pin 1 was.
        float[] now = new float[shrunk.arity()];
        boolean read = PuppetKeys.readPose(shrunk, 500L, now);
        check("removing the left pin moves the right pin's KEYED pose down to index 0 ("
                        + now[0] + "," + now[1] + ")",
                read && Math.abs(now[0] - 0.04f) < 1e-4f && Math.abs(now[1] + 0.03f) < 1e-4f);
    }

    /** Three pins, the middle one bent, no track: the static pose is what draws. */
    private static MeshWarpSpec bentMiddle(PuppetRig r) {
        r.addPin(PuppetPin.Type.PIN, 0.2f, 0.5f);
        r.addPin(PuppetPin.Type.FREE, 0.8f, 0.5f);
        r.addPin(PuppetPin.Type.FREE, 0.5f, 0.2f);
        MeshWarpSpec old = PuppetRingMesh.rebuildFrame(r, null, -1, VERT_BUDGET, INDEX_BUDGET);
        if (old != null) { old.handles()[2] = 0.10f; old.handles()[3] = 0.05f; }
        return old;
    }

    static void aRemovalWithoutTheShiftIsMeasurablyWrong() {
        PuppetRig r = new PuppetRig();
        MeshWarpSpec old = bentMiddle(r);
        if (old == null) { check("removal fixture", false); return; }
        r.removePin(0);
        MeshWarpSpec right = PuppetRingMesh.rebuildFrame(r, old, 0, VERT_BUDGET, INDEX_BUDGET);
        check("removing pin 0 (no track) moves pin 1's bend to index 0",
                right != null && Math.abs(right.handles()[0] - 0.10f) < 1e-5f
                        && Math.abs(right.handles()[1] - 0.05f) < 1e-5f);
        PuppetRig r2 = new PuppetRig();
        MeshWarpSpec old2 = bentMiddle(r2);
        if (old2 == null) { check("fault fixture", false); return; }
        r2.removePin(0);
        // The fault: carry the pose as if nothing was removed (-1).
        MeshWarpSpec wrong = PuppetRingMesh.rebuildFrame(r2, old2, -1, VERT_BUDGET, INDEX_BUDGET);
        check("planted fault caught: without the shift index 0 does NOT get pin 1's bend",
                wrong != null && Math.abs(wrong.handles()[0] - 0.10f) > 0.05f);
    }

    static void theSignatureFollowsThePins() {
        PuppetRig r = rig3();
        PuppetRingMesh.rebuildFrame(r, null, -1, VERT_BUDGET, INDEX_BUDGET);
        check("a rebuild stamps the rig's signature", r.meshSignature == PuppetRingMesh.signatureOf(r));
        r.pin(1).restX = 0.6f;
        check("re-placing a pin changes the signature (the mesh is rebuilt)",
                r.meshSignature != PuppetRingMesh.signatureOf(r));
    }

    static void theFrameMeshSurvivesTheFileFormat() {
        MeshWarpSpec s = frame(rig3());
        if (s == null) { check("frame mesh for the file", false); return; }
        s.handles()[4] = 0.07f;
        PuppetKeys.writeOffsets(s, PuppetKeys.componentsOf(1), new float[]{0.01f, -0.02f}, 250L, true);
        MeshWarpSpec back = MeshWarpSpec.fromJson(s.toJson());
        check("the saved frame mesh loads", back != null && back.topology() instanceof PuppetTopology);
        if (back == null) return;
        check("same triangles after a save", back.topology().vertexCount() == s.topology().vertexCount()
                && back.topology().indexCount() == s.topology().indexCount());
        check("same bend after a save", Math.abs(back.handles()[4] - 0.07f) < 1e-5f);
        float[] at = new float[back.arity()];
        check("same key after a save", PuppetKeys.readPose(back, 250L, at)
                && Math.abs(at[2] - 0.01f) < 1e-4f && Math.abs(at[3] + 0.02f) < 1e-4f);
    }
}
