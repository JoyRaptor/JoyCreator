package cc.joycreator.avatar.perform;

import com.fadcam.ui.faditor.avatar.SpectralVisemeAnalyzer;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * How one person's voice sounds for the four mouth shapes the microphone tells apart (P048, lip calibration): for Ah, Ee, Oo and
 * Ss, the share of the sound that sits in each of four bands ({@link SpectralVisemeAnalyzer#features()}). With it the analyser picks
 * the sound the voice is nearest to, instead of the standard bands made for an average voice.
 *
 * <p>Pure. It is about the person's voice, not a character, so it lives in the app's own settings and never in a character file
 * (format rule 6: a file never holds a person's identity).</p>
 */
public final class LipProfile {
    /** The classes that are asked for, in the order they are asked. */
    public static final int[] ASKED = {SpectralVisemeAnalyzer.CLS_AA, SpectralVisemeAnalyzer.CLS_EE, SpectralVisemeAnalyzer.CLS_OO, SpectralVisemeAnalyzer.CLS_FRIC};

    private final float[][] byClass;

    /** @param byClass by class index; the four asked classes must have four ratios each */
    public LipProfile(float[][] byClass) {
        this.byClass = byClass;
    }

    /** For {@link SpectralVisemeAnalyzer#setCentroids}. */
    public float[][] centroids() {
        return byClass;
    }

    public String toJson() {
        try {
            JSONObject o = new JSONObject().put("v", 1);
            for (int k : ASKED) {
                JSONArray a = new JSONArray();
                for (int i = 0; i < 4; i++) a.put(Math.round(byClass[k][i] * 10000) / 10000.0);
                o.put(SpectralVisemeAnalyzer.CLASS_NAMES[k], a);
            }
            return o.toString();
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }

    /** The profile, or null for text that is not one (a person is never shown an error for it: the standard bands are used). */
    public static LipProfile fromJson(String text) {
        if (text == null || text.isEmpty()) return null;
        try {
            JSONObject o = new JSONObject(text);
            float[][] by = new float[SpectralVisemeAnalyzer.NUM_CLASSES][];
            for (int k : ASKED) {
                JSONArray a = o.optJSONArray(SpectralVisemeAnalyzer.CLASS_NAMES[k]);
                if (a == null || a.length() != 4) return null;
                by[k] = new float[4];
                for (int i = 0; i < 4; i++) {
                    double v = a.optDouble(i, Double.NaN);
                    if (Double.isNaN(v) || v < 0 || v > 1) return null;
                    by[k][i] = (float) v;
                }
            }
            return new LipProfile(by);
        } catch (JSONException e) {
            return null;
        }
    }
}
