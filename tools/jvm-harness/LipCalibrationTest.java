import cc.joycreator.avatar.perform.LipCalibrator;
import cc.joycreator.avatar.perform.LipProfile;

import com.fadcam.ui.faditor.avatar.SpectralVisemeAnalyzer;

import java.util.Random;

/**
 * P048, lip calibration: a made-up voice whose Ah is mostly mid-band (so the standard bands call it an Ee) is calibrated by saying
 * Ah, Ee, Oo and Ss; afterwards the analyser tells them apart. Also: a repeated sound is refused, quiet is not heard, a sound
 * held straight on into the next one does not count twice, the profile survives its text form. Run: bash tools/jvm-harness/run-avatar-lipcal.sh
 */
public class LipCalibrationTest {
    static int pass, fail;
    static final int SR = 16000;

    static void ok(boolean cond, String what, String detail) {
        if (cond) pass++;
        else {
            fail++;
            System.out.println("FAIL " + what + (detail == null || detail.isEmpty() ? "" : "\n     " + detail));
        }
    }

    // the made-up voice: each sound as {frequency, loudness} pairs
    static final double[][] AH = {{900, 0.10}, {1800, 0.14}};
    static final double[][] EE = {{1900, 0.12}, {3600, 0.10}};
    static final double[][] OO = {{330, 0.30}};
    static final double[][] SS = {{4200, 0.10}, {5100, 0.10}, {5900, 0.10}, {6700, 0.10}, {7300, 0.10}};

    static short[] sound(double[][] parts, double seconds, long seed) {
        int n = (int) (seconds * SR);
        short[] s = new short[n];
        Random r = new Random(seed);
        for (int i = 0; i < n; i++) {
            double v = 0;
            for (double[] p : parts) v += p[1] * Math.sin(2 * Math.PI * p[0] * i / SR);
            v += (r.nextDouble() - 0.5) * 0.004;
            s[i] = (short) Math.round(Math.max(-1, Math.min(1, v)) * 32767);
        }
        return s;
    }

    static void feed(LipCalibrator c, short[] s) {
        short[] chunk = new short[512];
        for (int i = 0; i < s.length; i += 512) {
            int n = Math.min(512, s.length - i);
            System.arraycopy(s, i, chunk, 0, n);
            c.push(chunk, n, SR);
        }
    }

    static int classOf(SpectralVisemeAnalyzer a, double[][] sound) {
        a.reset();
        short[] s = sound(sound, 1.2, 9);
        float[] f = new float[s.length];
        for (int i = 0; i < s.length; i++) f[i] = s[i] / 32768f;
        a.push(f, SR);
        return a.currentClassIndex();
    }

    public static void main(String[] args) {
        short[] quiet = new short[SR];                                 // one second of nothing

        // 1. saying the four sounds, one after another, with a breath between
        LipCalibrator c = new LipCalibrator();
        ok(c.step() == 0 && !c.finished() && c.result() == null, "starts asking for the first sound", "");
        feed(c, quiet);
        ok(c.step() == 0 && c.progress() == 0f, "quiet is not heard", "step " + c.step() + " progress " + c.progress());
        feed(c, sound(AH, 1.5, 1));
        ok(c.step() == 1, "Ah heard: asks for Ee", "step " + c.step());
        feed(c, quiet);
        feed(c, sound(EE, 1.5, 2));
        ok(c.step() == 2, "Ee heard: asks for Oo", "step " + c.step());
        feed(c, quiet);
        feed(c, sound(OO, 1.5, 3));
        ok(c.step() == 3, "Oo heard: asks for Ss", "step " + c.step());
        feed(c, quiet);
        feed(c, sound(SS, 1.5, 4));
        ok(c.finished() && c.result() != null, "all four heard: done", "step " + c.step());
        LipProfile p = c.result();

        // 2. the problem it solves, and the cure
        SpectralVisemeAnalyzer plain = new SpectralVisemeAnalyzer();
        ok(classOf(plain, AH) != SpectralVisemeAnalyzer.CLS_AA, "the standard bands call this voice's Ah something else (the problem)", "got " + classOf(plain, AH));
        SpectralVisemeAnalyzer mine = new SpectralVisemeAnalyzer();
        mine.setCentroids(p.centroids());
        ok(classOf(mine, AH) == SpectralVisemeAnalyzer.CLS_AA, "calibrated: Ah is Ah", "got " + classOf(mine, AH));
        ok(classOf(mine, EE) == SpectralVisemeAnalyzer.CLS_EE, "calibrated: Ee is Ee", "got " + classOf(mine, EE));
        ok(classOf(mine, OO) == SpectralVisemeAnalyzer.CLS_OO, "calibrated: Oo is Oo", "got " + classOf(mine, OO));
        ok(classOf(mine, SS) == SpectralVisemeAnalyzer.CLS_FRIC, "calibrated: Ss is Ss", "got " + classOf(mine, SS));
        mine.setCentroids(null);
        ok(classOf(mine, AH) != SpectralVisemeAnalyzer.CLS_AA, "taking the calibration away goes back to the standard bands", "");

        // 3. a repeated sound is refused and asked for again
        LipCalibrator r = new LipCalibrator();
        feed(r, sound(AH, 1.5, 1));
        feed(r, quiet);
        feed(r, sound(AH, 1.5, 5));
        ok(r.step() == 1 && r.lastRefused(), "the same sound twice: refused, still asking for Ee", "step " + r.step() + " refused " + r.lastRefused());
        feed(r, quiet);
        feed(r, sound(EE, 1.5, 6));
        ok(r.step() == 2 && !r.lastRefused(), "then a different one is taken", "step " + r.step());

        // 4. a sound held straight on into the next does not count for it
        LipCalibrator h = new LipCalibrator();
        feed(h, sound(AH, 6, 7));
        ok(h.step() == 1, "a long Ah is one sound, not four", "step " + h.step());

        // 5. the profile's text form
        LipProfile back = LipProfile.fromJson(p.toJson());
        boolean same = back != null;
        for (int k : LipProfile.ASKED)
            for (int i = 0; same && i < 4; i++) same = Math.abs(back.centroids()[k][i] - p.centroids()[k][i]) < 0.001f;
        ok(same, "the profile comes back from its text", p.toJson());
        ok(LipProfile.fromJson("{}") == null && LipProfile.fromJson("nonsense") == null && LipProfile.fromJson("") == null && LipProfile.fromJson(null) == null,
                "text that is not a profile is no profile", "");
        ok(LipProfile.fromJson(p.toJson().replace("0.", "7.")) == null, "ratios outside 0 to 1 are refused", "");

        System.out.println("LipCalibrationTest: " + pass + " passed, " + fail + " failed");
        System.exit(fail == 0 ? 0 : 1);
    }
}
