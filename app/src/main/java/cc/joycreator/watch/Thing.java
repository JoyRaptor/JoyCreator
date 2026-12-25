package cc.joycreator.watch;

import java.util.Collection;

/** Something recognised in a picture: what it is, how sure that is (0 to 1), its middle and its size as shares of the picture. */
public final class Thing {
    public static final String PERSON = "PERSON", PET = "PET", VEHICLE = "VEHICLE", OBJECT = "OBJECT";

    /** Its name in English, small letters: "person", "dog", "stop sign". */
    public final String name;
    /** One of the four above. */
    public final String kind;
    public final float sure, x, y, width, height;

    public Thing(String name, float sure, float x, float y, float width, float height) {
        this.name = name;
        this.kind = kind(name);
        this.sure = sure;
        this.x = x;
        this.y = y;
        this.width = width;
        this.height = height;
    }

    public static String kind(String name) {
        switch (name) {
            case "person":
                return PERSON;
            case "bird": case "cat": case "cow": case "dog": case "horse": case "sheep":
                return PET;
            case "airplane": case "bicycle": case "boat": case "bus": case "car": case "motorcycle": case "train": case "truck":
                return VEHICLE;
            default:
                return OBJECT;
        }
    }

    /** How sure it is that a person is among them; 0 when none is. */
    public static float person(Collection<Thing> things) {
        float sure = 0;
        for (Thing t : things) if (t.kind.equals(PERSON)) sure = Math.max(sure, t.sure);
        return sure;
    }

    /** The one it is surest of, of two alike the larger; null of none. */
    public static Thing first(Collection<Thing> things) {
        Thing first = null;
        for (Thing t : things) {
            float more = first == null ? 1 : t.sure - first.sure;
            if (Math.abs(more) < 0.001f ? t.width * t.height > first.width * first.height : more > 0) first = t;
        }
        return first;
    }
}
