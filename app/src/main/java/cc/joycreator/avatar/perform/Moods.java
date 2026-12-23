package cc.joycreator.avatar.perform;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The moods (the pilot's MOODS): a mood is three numbers for the lids and one for the brows, {upper lid, tilt, lower lid, brow}.
 * {@link Inputs#MOODS} is this table; a take's pose keys ({@link PoseKeys}) read it without the live hands.
 */
public final class Moods {
    private Moods() {}

    public static final Map<String, double[]> TABLE;

    static {
        Map<String, double[]> m = new LinkedHashMap<>();
        m.put("Neutral", new double[]{0, 0, 0, 0});
        m.put("Relaxed", new double[]{0.42, 0, 0, 0});
        m.put("Sleepy", new double[]{0.72, 0, 0.12, -0.3});
        m.put("Angry", new double[]{0.3, 1, 0.18, -0.9});
        m.put("Sad", new double[]{0.26, -1, 0, 0.35});
        m.put("Cheery", new double[]{0, 0, 0.55, 0.45});
        m.put("Wary", new double[]{0.4, 0.35, 0.45, -0.4});
        TABLE = Collections.unmodifiableMap(m);
    }
}
