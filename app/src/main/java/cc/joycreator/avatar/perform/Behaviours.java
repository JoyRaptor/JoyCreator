package cc.joycreator.avatar.perform;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Behaviour buttons (P049): quick moves to fire while performing, as one tap each: Wave, Jump, Laugh. They sit in Perform's Buttons
 * section and are offered only where this character can really do them (no dead button, as with Puff):
 * <ul>
 * <li><b>Wave</b>: the character's own button whose id or name says "wave", held on for a moment and let go. It is that button's own
 * lane in the take, so a stance or a drawing swap the author made for it plays back exactly.</li>
 * <li><b>Jump</b>: the joystick's jump (the walker's), offered where the character travels. The body lanes carry it into the take.</li>
 * <li><b>Laugh</b>: the mouth shakes open and shut and the brows and lids go Cheery for a moment, then the mood it had comes back.
 * Every character has a mouth and moods, so it is always on offer.</li>
 * </ul>
 * This class only knows what is on offer and the shape of a laugh; {@link Inputs} makes them happen and the take records what they
 * drive (the mouth, the mood, the button's lane, the body).
 */
public final class Behaviours {
    public static final String WAVE = "wave", JUMP = "jump", LAUGH = "laugh";
    /** In the order the room shows them. */
    public static final String[] ALL = {WAVE, JUMP, LAUGH};
    /** How long a wave button stays on, and how long a laugh lasts, in ms. */
    public static final long WAVE_MS = 1400, LAUGH_MS = 1600;
    /** The mood a laugh wears. */
    public static final String LAUGH_MOOD = "Cheery";

    private Behaviours() {}

    /** What this character can do: a subset of {@link #ALL}, in that order. {@code canJump}: the joystick offers a jump. */
    public static List<String> available(JSONObject character, boolean canJump) {
        List<String> l = new ArrayList<>();
        if (waveButton(character) != null) l.add(WAVE);
        if (canJump) l.add(JUMP);
        l.add(LAUGH);
        return l;
    }

    /** True when the joystick offers a jump (the character travels). */
    public static boolean canJump(Stick stick) {
        if (stick == null) return false;
        for (Stick.Act a : stick.acts()) if (JUMP.equals(a.key)) return true;
        return false;
    }

    /** The id of the button that waves (its id or its name says "wave"), or null. */
    public static String waveButton(JSONObject character) {
        JSONArray ts = character == null ? null : character.optJSONArray("triggers");
        for (int i = 0; ts != null && i < ts.length(); i++) {
            JSONObject t = ts.optJSONObject(i);
            if (t == null) continue;
            String id = t.optString("id"), name = t.optString("name", id);
            if (!id.isEmpty() && (id.toLowerCase(Locale.ROOT).contains("wave") || name.toLowerCase(Locale.ROOT).contains("wave"))) return id;
        }
        return null;
    }

    /** True while a laugh that began {@code sinceMs} ago is still going. */
    public static boolean laughing(long sinceMs) {
        return sinceMs >= 0 && sinceMs < LAUGH_MS;
    }

    /**
     * How open the mouth is {@code sinceMs} into a laugh, 0..1: about three "ha"s a second that fade away at the end, never fully shut
     * until the laugh is over (a laugh that keeps closing the mouth reads as chewing).
     */
    public static double laughMouth(long sinceMs) {
        if (!laughing(sinceMs)) return 0;
        double s = sinceMs / 1000.0, fade = Math.min(1, (LAUGH_MS / 1000.0 - s) / 0.35);
        double ha = 0.5 + 0.5 * Math.sin(2 * Math.PI * 3.2 * s - Math.PI / 2);
        return (0.22 + 0.78 * ha) * fade;
    }
}
