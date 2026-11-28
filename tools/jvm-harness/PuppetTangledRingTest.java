import com.fadcam.ui.faditor.transform.mesh.PuppetTriangulator;

/**
 * ANI-1 puppet collapse (Note 9, 2026-11-28): a traced outline that CROSSES ITSELF must still be
 * meshed edge to edge.
 *
 * <p>The rings below are the owner's real figure (project "Untitled 11": head, arms, body, legs and
 * a tail drawn as pieces that touch), copied from its saved topology. Ring 0 crosses itself at nine
 * small loops where the grown outlines of the pieces meet. Ear clipping cannot find an ear on a
 * self-crossing outline, stopped early and kept what it had: the triangles covered 0.113 of the
 * 0.26 the outline encloses, so the head, body and legs had almost no mesh and any pose dragged
 * slivers across them (a sliver body, a spike for legs).
 *
 * <p>Pass = the triangles cover the area the outline encloses (within the tiny loops cut off) and
 * do not overlap each other.
 */
public class PuppetTangledRingTest {

    static final float[] RING0 = { 0.42960718f, 0.18898438f, 0.5784711f, 0.18898438f, 0.6018713f, 0.21243027f, 0.6018713f, 0.225636f, 0.58771926f, 0.21618293f, 0.60504574f, 0.20460938f, 0.7809192f, 0.20460938f, 0.8182456f, 0.2295423f, 0.8182456f, 0.26642185f, 0.80504644f, 0.2840552f, 0.76701653f, 0.2992969f, 0.6185552f, 0.2992969f, 0.5896577f, 0.28642848f, 0.6018713f, 0.27827024f, 0.6018713f, 0.47334096f, 0.767396f, 0.5470512f, 0.89433753f, 0.63991964f, 0.91181284f, 0.6632656f, 0.91181284f, 0.6839227f, 0.92350876f, 0.70345396f, 0.92350876f, 0.7242306f, 0.9410526f, 0.7632931f, 0.9410526f, 0.8742656f, 0.9567095f, 0.8794947f, 0.9702924f, 0.8976406f, 0.9702924f, 0.9345202f, 0.9388139f, 0.95554686f, 0.90025723f, 0.95554686f, 0.8795478f, 0.9486303f, 0.86011696f, 0.9226719f, 0.86011696f, 0.7692023f, 0.8484211f, 0.74967104f, 0.8484211f, 0.7301398f, 0.8377255f, 0.7122791f, 0.83267945f, 0.68531424f, 0.71215355f, 0.59748787f, 0.5808352f, 0.53901017f, 0.59756804f, 0.53342164f, 0.5960234f, 0.53204596f, 0.5960234f, 0.84077024f, 0.5586969f, 0.8657031f, 0.5303581f, 0.8657031f, 0.4916959f, 0.8463343f, 0.4916959f, 0.52251107f, 0.48460466f, 0.535166f, 0.4876443f, 0.5420703f, 0.5126151f, 0.5253906f, 0.5083041f, 0.522511f, 0.5083041f, 0.8463343f, 0.46644944f, 0.8673025f, 0.40982455f, 0.84839064f, 0.40982455f, 0.522511f, 0.40818125f, 0.5236087f, 0.39812866f, 0.51521516f, 0.39812866f, 0.2782702f, 0.41113713f, 0.28695944f, 0.38804954f, 0.2992969f, 0.23165074f, 0.2992969f, 0.1817544f, 0.27152255f, 0.1817544f, 0.23478483f, 0.21789435f, 0.20460938f, 0.3936185f, 0.20460938f, 0.41084176f, 0.21323784f, 0.39812866f, 0.22172979f, 0.3981287f, 0.21001105f, 0.41871557f, 0.19625962f };
    static final float[] RING1 = { 0.48409733f, 0.028941676f, 0.5440363f, 0.033390272f, 0.5712643f, 0.042484f, 0.6108054f, 0.06889621f, 0.63258404f, 0.10284031f, 0.63258404f, 0.14432041f, 0.5978673f, 0.18606195f, 0.5575553f, 0.2085012f, 0.48718917f, 0.2170471f, 0.42329457f, 0.19997527f, 0.39483243f, 0.18096344f, 0.36741593f, 0.13518001f, 0.36741593f, 0.112032965f, 0.38195506f, 0.07804216f, 0.4229949f, 0.046059914f, 0.47620755f, 0.03421179f };

    public static void main(String[] args) {
        int failed = 0;
        failed += check("owner figure, saved rings", new float[][]{RING0, RING1}, 7);
        failed += check("owner figure, no interior", new float[][]{RING0, RING1}, 0);
        failed += check("body ring alone", new float[][]{RING0}, 7);
        // A plain bow-tie loop on a square: the loop is cut, the square stays whole.
        float[] square = {0.1f, 0.1f, 0.9f, 0.1f, 0.9f, 0.9f, 0.4f, 0.9f, 0.45f, 0.95f,
                0.5f, 0.85f, 0.1f, 0.9f};
        failed += check("square with a small loop", new float[][]{square}, 3);
        System.out.println(failed == 0 ? "ALL GREEN (PuppetTangledRingTest)" : "FAILURES: " + failed);
        if (failed > 0) System.exit(1);
    }

    static int check(String name, float[][] rings, int interior) {
        PuppetTriangulator.Mesh m = PuppetTriangulator.triangulate(rings, interior);
        if (m == null) { System.out.println("FAIL " + name + ": no mesh"); return 1; }
        double ringArea = 0;
        for (float[] r : rings) ringArea += Math.abs(shoelace(r));
        double triArea = 0;
        float[] v = m.verts;
        for (int i = 0; i + 2 < m.indices.length; i += 3) {
            int a = m.indices[i], b = m.indices[i + 1], c = m.indices[i + 2];
            triArea += Math.abs(0.5 * ((v[b*2]-v[a*2]) * (v[c*2+1]-v[a*2+1])
                    - (v[c*2]-v[a*2]) * (v[b*2+1]-v[a*2+1])));
        }
        double ratio = triArea / ringArea;
        // The loops are a fraction of a percent of the figure; cutting them may not lose more.
        boolean ok = ratio > 0.97 && ratio < 1.01;
        System.out.printf("%s %s: triangles cover %.4f of %.4f (%.1f%%), %d verts, %d tris%n",
                ok ? "ok  " : "FAIL", name, triArea, ringArea, 100 * ratio,
                v.length / 2, m.indices.length / 3);
        return ok ? 0 : 1;
    }

    static double shoelace(float[] r) {
        double s = 0; int n = r.length / 2;
        for (int i = 0; i < n; i++) {
            int j = (i + 1) % n;
            s += r[i*2] * r[j*2+1] - r[j*2] * r[i*2+1];
        }
        return s / 2;
    }
}
