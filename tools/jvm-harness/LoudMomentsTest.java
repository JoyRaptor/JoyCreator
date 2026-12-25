import com.fadcam.ui.faditor.markers.AutoMarkMapper.Moment;
import com.fadcam.ui.faditor.markers.LoudMoments;

import java.util.List;

/** Auto-markers beyond Detect: loud moments from the audio level. Run: bash tools/jvm-harness/run-loudmoments.sh */
public class LoudMomentsTest {
    static int pass, fail;

    static void eq(String name, Object want, Object got) {
        if (String.valueOf(want).equals(String.valueOf(got))) pass++;
        else { fail++; System.out.println("FAIL  " + name + ": want " + want + " got " + got); }
    }

    static float[] quiet(int n) { float[] a = new float[n]; java.util.Arrays.fill(a, 0.05f); return a; }

    public static void main(String[] x) {
        // 100 ms buckets, 30 s of quiet room tone with two bangs at 5 s and 20 s
        float[] a = quiet(300);
        a[50] = 0.9f; a[51] = 0.7f; a[200] = 0.6f;
        List<Moment> m = LoudMoments.find(a, 100, 0, 10, 2_000);
        eq("two loud moments", 2, m.size());
        eq("first at 5 s", 5_000L, m.get(0).startMs);
        eq("second at 20 s", 20_000L, m.get(1).startMs);
        eq("label", "Loud", m.get(0).label);
        eq("louder is surer", true, m.get(0).confidence > m.get(1).confidence);

        // steady noise is not a moment
        float[] flat = quiet(300);
        eq("flat gives none", 0, LoudMoments.find(flat, 100, 0, 10, 2_000).size());
        // silence and empty input never throw
        eq("silence gives none", 0, LoudMoments.find(new float[300], 100, 0, 10, 2_000).size());
        eq("empty gives none", 0, LoudMoments.find(new float[0], 100, 0, 10, 2_000).size());

        // two bangs close together: only the louder counts
        float[] c = quiet(300);
        c[50] = 0.6f; c[60] = 0.9f;
        m = LoudMoments.find(c, 100, 0, 10, 2_000);
        eq("close bangs merge", 1, m.size());
        eq("louder one wins", 6_000L, m.get(0).startMs);

        // the extract may begin partway in
        m = LoudMoments.find(a, 100, 3_000, 10, 2_000);
        eq("offset added", 8_000L, m.get(0).startMs);

        // the cap keeps the loudest, in time order
        float[] d = quiet(300);
        for (int i = 0; i < 10; i++) d[20 + i * 25] = 0.5f + i * 0.04f;
        m = LoudMoments.find(d, 100, 0, 3, 1_000);
        eq("capped at 3", 3, m.size());
        eq("kept the loudest, in time order", true,
                m.get(0).startMs < m.get(1).startMs && m.get(1).startMs < m.get(2).startMs && m.get(0).startMs >= 14_000);

        // somebody talks, with pauses longer than the talk, and one bang falls into it (Note 9, 12-24: six marks for one bang)
        float[] talk = quiet(400);
        for (int i = 0; i < 400; i++) if (i % 100 < 40) talk[i] = 0.10f + 0.04f * (i % 4) + (i % 13 == 0 ? 0.04f : 0f);
        eq("talking after a pause is not a bang", 0, LoudMoments.find(talk, 100, 0, 10, 2_000).size());
        talk[215] = 0.89f;
        m = LoudMoments.find(talk, 100, 0, 10, 2_000);
        eq("the bang in the talk is the one mark", "1 21500", m.size() + " " + (m.isEmpty() ? "" : m.get(0).startMs));

        // a far bang in a quiet recording; a rustle in it is nothing
        float[] far = new float[300];
        for (int i = 0; i < 300; i++) far[i] = i % 100 < 40 ? 0.02f : 0.004f;
        far[250] = 0.15f; far[150] = 0.06f;
        m = LoudMoments.find(far, 100, 0, 10, 2_000);
        eq("a far bang in a quiet recording", "1 25000", m.size() + " " + (m.isEmpty() ? "" : m.get(0).startMs));

        // 60 a second are 16.67 ms each: a bang at 10 minutes is marked at 10 minutes, not at 9:36
        float[] ten = quiet(60 * 610);
        ten[60 * 600] = 0.9f;
        m = LoudMoments.find(ten, 1000.0 / 60, 0, 10, 2_000);
        eq("a bang at ten minutes", "1 600000", m.size() + " " + (m.isEmpty() ? "" : m.get(0).startMs));

        System.out.println(pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}
