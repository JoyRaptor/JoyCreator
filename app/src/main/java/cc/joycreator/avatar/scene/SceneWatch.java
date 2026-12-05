package cc.joycreator.avatar.scene;

import java.util.Map;

/**
 * The others watch the one in hand (the pilot's scene.draw, al-scene-draw.js): a character nobody is driving and whose take is not
 * playing turns its eyes and a little of its head toward wherever the one in hand IS (its place plus however far it has walked).
 * The lean eases in over about a third of a second and is never more than a full look to one side.
 */
public final class SceneWatch {
    private SceneWatch() {
    }

    /** The eased lean toward the one in hand (-1 left .. 1 right), from the last one. {@code flip}: this character is drawn mirrored. */
    public static double lean(double was, double leadX, double myX, boolean flip, double dt) {
        double dir = clamp((leadX - myX) / 420.0, -1, 1) * (flip ? -1 : 1);
        return was + (dir - was) * (1 - Math.exp(-3 * dt));
    }

    /** Lays the lean on a character's signals: the eyes most, the head a little. */
    public static void apply(Map<String, Object> sig, double lean) {
        sig.put("lookX", clamp(num(sig.get("lookX")) + lean * 0.85, -1, 1));
        sig.put("turnX", clamp(num(sig.get("turnX")) + lean * 0.4, -1, 1));
    }

    private static double num(Object o) {
        return o instanceof Number ? ((Number) o).doubleValue() : 0;
    }

    private static double clamp(double v, double a, double b) {
        return Math.max(a, Math.min(b, v));
    }
}
