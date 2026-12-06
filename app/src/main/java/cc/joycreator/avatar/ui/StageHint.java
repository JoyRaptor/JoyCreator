package cc.joycreator.avatar.ui;

/**
 * Which line the stage's hint pill says (audit item 7), the pilot's {@code app.coach} lines (al-cards.js, al-stages.js,
 * al-perform.js): one per stage, and on Set up one per kind of part in hand. Returns a key; the room shows the string
 * {@code avatar_hint_<key>} (its bold words lit cyan while building, pink while alive). Pure Java so {@code StageHintTest} runs it.
 */
public final class StageHint {
    private StageHint() {}

    /** Every key this can return (the test checks each has its string). */
    public static final String[] KEYS = {"setup_none", "head_set", "head_one", "eyes", "brows", "jaw", "mouth", "limb_arm", "limb_leg",
            "body", "tail", "part", "arrange_none", "arrange_part", "motion", "perform_walk", "perform_still", "recording",
            "scene_setup_none", "scene_setup_item"};

    /**
     * In a scene, Set up says the scene's own line (the pilot's {@code setupCard} coach in al-scene-ui.js), not the character's:
     * "Set up. Bring things in..." with nothing taken, or the taken thing's name. Null on the other stages (they keep their lines).
     *
     * @param taken the thing taken on the stage (its name is the line's), null when none is
     */
    public static String sceneKey(int stage, String taken) {
        if (stage != 0) return null;
        return taken == null ? "scene_setup_none" : "scene_setup_item";
    }

    /**
     * @param stage     0 Set up, 1 Arrange, 2 Motion, 3 Perform
     * @param role      the part in hand's role ("head", "eyeL", "armR"...), "" when it has none; null when nothing is in hand
     *                  (or the whole character is)
     * @param isSet     the part in hand is a set of drawings (a head that turns)
     * @param isLimb    the part in hand bends (it has a limb record)
     * @param walks     the character travels when its body is dragged
     * @param recording a take is being recorded
     */
    public static String key(int stage, String role, boolean isSet, boolean isLimb, boolean walks, boolean recording) {
        if (stage >= 3) return recording ? "recording" : walks ? "perform_walk" : "perform_still";
        if (stage == 2) return "motion";
        if (stage == 1) return role == null ? "arrange_none" : "arrange_part";
        if (role == null) return "setup_none";
        switch (role) {
            case "head": return isSet ? "head_set" : "head_one";
            case "eyeL": case "eyeR": case "pupil": case "lidU": case "lidL": case "blink": return "eyes";
            case "browL": case "browR": return "brows";
            case "jaw": return "jaw";
            case "mouth": return "mouth";
            case "body": case "torso": return "body";
            case "tail": return "tail";
            default:
                if (role.startsWith("leg")) return "limb_leg";
                if (role.startsWith("arm") || isLimb) return "limb_arm";
                return "part";
        }
    }

    /** Face features zoom in further (the pilot's {@code sel.feature}: grow by 0.9 of the part and 26), the rest a little (0.16 and 10). */
    /**
     * Which face feature a part belongs to (the pilot's {@code app.FEAT}): picking one eye picks the eyes, so the stage frames both;
     * null for a part that is not a face feature.
     */
    public static String group(String role) {
        if (role == null) return null;
        switch (role) {
            case "eyeL": case "eyeR": case "pupil": case "eyeball": case "blink": case "lidU": case "lidL": return "eyes";
            case "browL": case "browR": return "brows";
            case "mouth": case "jaw": case "nose": return role;
            default: return null;
        }
    }

    public static boolean feature(String role) {
        if (role == null) return false;
        switch (role) {
            case "eyeL": case "eyeR": case "pupil": case "lidU": case "lidL": case "blink": case "browL": case "browR": case "nose": case "mouth": case "jaw":
                return true;
            default:
                return false;
        }
    }

    /**
     * The box the stage closes in on (the pilot's {@code focusSel}), character pixels, from the part's drawn box {x0, y0, x1, y1};
     * Arrange keeps more around it to see what it sits against.
     */
    public static float[] focus(float[] b, String role, int stage) {
        float w = b[2] - b[0], h = b[3] - b[1], m = Math.max(w, h);
        float grow = stage == 1 ? m * 0.6f + 24 : feature(role) ? m * 0.9f + 26 : m * 0.16f + 10;
        return new float[]{b[0] - grow, b[1] - grow, b[2] + grow, b[3] + grow};
    }
}
