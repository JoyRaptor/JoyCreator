package cc.joycreator.avatar.ui;

import cc.joycreator.avatar.file.CharacterDoc;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * The head card's "On this angle" (audit item 22; the pilot's headCard {@code feats} with {@code app.featureNodes}): the face features
 * (Eyes, Brows, Mouth, Jaw, Nose, Hair, ears, frill) found in the drawing of the head on show now, each with the first of its parts
 * (its picture, and what a tap takes in hand). A head with one drawing lists its "Face parts" the same way. Pure Java.
 */
public final class AngleFeatures {
    private AngleFeatures() {
    }

    /** The pilot's app.FEAT, in its order: label and roles. */
    static final String[][] FEAT = {
            {"Eyes", "eyeL", "eyeR", "pupil", "eyeball", "blink"},
            {"Brows", "browL", "browR"},
            {"Mouth", "mouth"},
            {"Jaw", "jaw"},
            {"Nose", "nose"},
            {"Hair, ears, frill", "hair"}};

    /** One feature: its words and its parts in this angle (the top-most of each branch). */
    public static final class Feature {
        public final String label;
        public final List<CharacterDoc.Node> nodes;

        Feature(String label, List<CharacterDoc.Node> nodes) {
            this.label = label;
            this.nodes = nodes;
        }
    }

    /**
     * The drawing of the head on show (the pilot's curView): for a head with angles the one being looked at ({@code shownKid}, when it
     * is one of its drawings), else its resting one, else its first; a mirrored angle gives the drawing it mirrors. A head with one
     * drawing is itself.
     */
    public static CharacterDoc.Node view(CharacterDoc doc, CharacterDoc.Node head, String shownKid) {
        if (head == null || !"set".equals(head.type) || head.kids.isEmpty()) return head;
        String rest = head.json.optJSONObject("pick") == null ? null : head.json.optJSONObject("pick").optString("rest", null);
        CharacterDoc.Node kid = null;
        for (CharacterDoc.Node k : head.kids) if (k.id.equals(shownKid)) kid = k;
        if (kid == null) for (CharacterDoc.Node k : head.kids) if (k.id.equals(rest)) kid = k;
        if (kid == null) kid = head.kids.get(0);
        if ("mirror".equals(kid.type)) {
            CharacterDoc.Node of = doc.find(kid.json.optString("of"));
            if (of != null) return of;
        }
        return kid;
    }

    /**
     * One node per role, the first of each, in order. The eye card's "tilt the other way" is one chip for the left eye and one for the
     * right: a head with several angles draws each eye once per angle, and the card must not list the same eye twice (lane J).
     */
    public static List<CharacterDoc.Node> onePerRole(List<CharacterDoc.Node> in) {
        List<CharacterDoc.Node> out = new ArrayList<>();
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (CharacterDoc.Node n : in) if (seen.add(String.valueOf(n.role))) out.add(n);
        return out;
    }

    /** The features found in {@code scope}, in the pilot's order; empty when there are none. */
    public static List<Feature> in(CharacterDoc.Node scope) {
        List<Feature> out = new ArrayList<>();
        if (scope == null) return out;
        for (String[] f : FEAT) {
            List<String> roles = Arrays.asList(f).subList(1, f.length);
            List<CharacterDoc.Node> top = new ArrayList<>();
            collect(scope, roles, top);
            if (!top.isEmpty()) out.add(new Feature(f[0], top));
        }
        return out;
    }

    private static void collect(CharacterDoc.Node n, List<String> roles, List<CharacterDoc.Node> out) {
        if (n.role != null && roles.contains(n.role)) {
            out.add(n);
            return;                                                         // (the pilot's walk stops at a match: its parts are its own)
        }
        for (CharacterDoc.Node k : n.kids) collect(k, roles, out);
    }
}
