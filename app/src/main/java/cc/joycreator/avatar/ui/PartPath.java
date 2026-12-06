package cc.joycreator.avatar.ui;

import cc.joycreator.avatar.file.CharacterDoc;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The path in the panel's head, from the character to the part in hand (audit item 17; the pilot's {@code stages.path}). Plain Java,
 * checked on the PC by {@code tools/jvm-harness/PanelHeadTest.java}.
 */
final class PartPath {
    private PartPath() {
    }

    static final String[][] ZONES = {{"head", "head"}, {"body", "torso"}, {"armL", "armL"}, {"armR", "armR"}, {"legL", "legL"}, {"legR", "legR"}, {"tail", "tail"}};

    /** The zone a role belongs to, or null (a part that is not on the map). */
    static String zoneOfRole(String role) {
        if ("body".equals(role)) return "body";
        for (String[] z : ZONES) if (z[1].equals(role)) return z[0];
        return null;
    }

    /** A part of the face (the same roles as {@link StageHint#feature}). */
    static boolean face(String role) {
        if (role == null) return false;
        switch (role) {
            case "eyeL": case "eyeR": case "pupil": case "lidU": case "lidL": case "blink": case "browL": case "browR": case "nose": case "mouth": case "jaw":
                return true;
            default:
                return false;
        }
    }

    /**
     * The zone's part, the folders between (not sets), the part. A face part (an eye, a lid, the mouth) is not named by the head angle
     * it was drawn in: the pilot's path for it is the head and the part (its card shows the angle), so "Left Profile" no longer shows on
     * a frontal head. Parents by id; the character itself is not in the list (it is the first tab).
     */
    /** The feature step of a face part's path (the pilot's {@code f:} crumb, "Eyes"): its words, the part a tap goes to, and where it goes. */
    static final class Feature {
        final String label;
        /** The feature's first part at this angle (the pilot's featureNodes()[0]: what its tab and the head card's chip open). */
        final CharacterDoc.Node first;
        /** The path's part the step stands before (the top-most part of the feature: Left eye for Head > Eyes > Left eye > Pupil). */
        final CharacterDoc.Node before;

        Feature(String label, CharacterDoc.Node first, CharacterDoc.Node before) {
            this.label = label;
            this.first = first;
            this.before = before;
        }
    }

    /** The feature step for the part in hand, or null when it is no part of a face feature under the head (the pilot: only a feature has one). */
    static Feature feature(CharacterDoc doc, String inHand) {
        CharacterDoc.Node hand = inHand == null ? null : doc.find(inHand);
        if (hand == null || !face(hand.role)) return null;
        final Map<String, CharacterDoc.Node> parent = new HashMap<>();
        doc.walk((n, depth, p) -> {
            if (p != null) parent.put(n.id, p);
        });
        CharacterDoc.Node top = null;
        String label = null;
        for (CharacterDoc.Node n = hand; n != null && zoneOfRole(n.role) == null; n = parent.get(n.id)) {
            String l = labelOf(n.role);
            if (l != null) {
                top = n;
                label = l;
            }
        }
        if (top == null || parent.get(top.id) == null) return null;
        for (AngleFeatures.Feature f : AngleFeatures.in(parent.get(top.id)))
            if (f.label.equals(label) && !f.nodes.isEmpty()) return new Feature(label, f.nodes.get(0), top);
        return new Feature(label, top, top);
    }

    /** The pilot's feature words for a role ({@link AngleFeatures#FEAT}), or null. */
    private static String labelOf(String role) {
        if (role == null) return null;
        for (String[] f : AngleFeatures.FEAT) for (int i = 1; i < f.length; i++) if (f[i].equals(role)) return f[0];
        return null;
    }

    static List<CharacterDoc.Node> of(CharacterDoc doc, String inHand) {
        final Map<String, CharacterDoc.Node> parent = new HashMap<>();
        doc.walk((n, depth, p) -> {
            if (p != null) parent.put(n.id, p);
        });
        List<CharacterDoc.Node> up = new ArrayList<>();
        CharacterDoc.Node hand = inHand == null ? null : doc.find(inHand);
        boolean face = hand != null && face(hand.role);
        CharacterDoc.Node n = hand;
        while (n != null && parent.containsKey(n.id)) {
            CharacterDoc.Node p = parent.get(n.id);
            boolean angle = n != hand && "set".equals(p.type) && "turn".equals(p.pickBy);      // a head angle's own folder
            if (up.isEmpty() || (!"set".equals(n.type) && !(face && angle)) || zoneOfRole(n.role) != null) up.add(0, n);
            if (zoneOfRole(n.role) != null && up.get(0) == n) break;                         // the zone's part is as far out as the path goes
            n = p;
        }
        return up;
    }
}
