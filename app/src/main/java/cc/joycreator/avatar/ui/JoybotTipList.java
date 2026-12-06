package cc.joycreator.avatar.ui;

import java.util.ArrayList;
import java.util.List;

/**
 * Which tips Joybot's sheet shows, in the pilot's order (checklist 7). Pure Java: {@link JoybotTips} draws them.
 *
 * <p>In the character room (al-app.js app.joybot): start a new character, put a piece in place, then (when the character has a
 * body) all fours and its colours, then "see it alive" or, in Perform, "go back to building". In a scene (al-scene-ui.js): someone
 * to talk to (or "put someone in the scene" while the cast is empty), something on the stage, a close-up (with a cast), upright
 * for a phone, and record everyone (two or more in the cast).</p>
 */
public final class JoybotTipList {
    private JoybotTipList() {
    }

    public static final String NEW = "new", PIECE = "piece", FOURS = "fours", COLOURS = "colours", ALIVE = "alive", BUILD = "build";
    public static final String CAST_FIRST = "cast_first", TALK = "talk", OBJECT = "object", CLOSE = "close", UPRIGHT = "upright", EVERYONE = "everyone";

    /** The character room's tips. */
    public static List<String> character(boolean live, boolean hasBody) {
        List<String> l = new ArrayList<>();
        l.add(NEW);
        l.add(PIECE);
        if (hasBody) {
            l.add(FOURS);
            l.add(COLOURS);
        }
        l.add(live ? BUILD : ALIVE);
        return l;
    }

    /** A scene's tips, for a cast of {@code cast} characters. */
    public static List<String> scene(int cast) {
        List<String> l = new ArrayList<>();
        l.add(cast > 0 ? TALK : CAST_FIRST);
        l.add(OBJECT);
        if (cast > 0) l.add(CLOSE);
        l.add(UPRIGHT);
        if (cast > 1) l.add(EVERYONE);
        return l;
    }

    /** The shape "Make it upright for a phone" turns the frame to: 9:16, or back to 16:9 when it is upright already (the pilot's). */
    public static String uprightShape(String now) {
        return "9:16".equals(now) ? "16:9" : "9:16";
    }

    /** The pilot's menu nudge (#bmenu.nudge): scale to 1.18 and back, 0.5 s, three times, then the menu opens at 1.5 s. */
    public static final float NUDGE_SCALE = 1.18f;
    public static final long NUDGE_MS = 500, NUDGE_TIMES = 3, NUDGE_OPEN_MS = 1500;
}
