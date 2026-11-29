package cc.joycreator.avatar.perform;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The take strip's lanes (the pilot's AL.TAKE_LANES): which of eight lanes each recorded signal is drawn in, how long each
 * lane's bar is, and which lanes the person is writing right now. Pure; the strip only paints it.
 */
public final class TakeLanes {
    /** The lanes in the order they are drawn, top to bottom. */
    public static final String[] LANES = {"head", "mouth", "mood", "blink", "handL", "handR", "body", "other"};

    private TakeLanes() {
    }

    /** The lane an owner (as {@link TakeRecorder#ownerOf} gives it) is drawn in. */
    public static String laneOf(String owner) {
        for (String l : LANES) if (l.equals(owner)) return l;
        if ("footL".equals(owner) || "footR".equals(owner) || "shoulders".equals(owner)) return "body";
        return "other";
    }

    /** For each lane that holds anything: the longest recorded signal in it, in frames. */
    public static Map<String, Integer> lengths(Take t) {
        Map<String, Integer> out = new HashMap<>();
        if (t == null) return out;
        for (Map.Entry<String, List<Object>> e : t.ch.entrySet()) {
            String lane = laneOf(TakeRecorder.ownerOf(e.getKey()));
            Integer was = out.get(lane);
            out.put(lane, Math.max(was == null ? 0 : was, e.getValue().size()));
        }
        return out;
    }

    /** The lanes being written now (the owners the person is touching), in drawing order. */
    public static List<String> writing(Set<String> owners) {
        List<String> out = new ArrayList<>();
        if (owners == null) return out;
        for (String l : LANES) {
            for (String o : owners) {
                if (laneOf(o).equals(l)) {
                    out.add(l);
                    break;
                }
            }
        }
        return out;
    }
}
