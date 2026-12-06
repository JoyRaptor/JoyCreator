package cc.joycreator.avatar.ui;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

import cc.joycreator.avatar.file.CharacterDoc;

/**
 * The sub-part row under the path follows the part in hand (audit item 23: on the arm it listed the head's eyes and lids).
 * Pure: no Android, tested by tools/jvm-harness/SubPartsTest.java.
 */
final class SubParts {
    private SubParts() {
    }

    /**
     * The named parts inside the part in hand, one per role, in the character's order. A part with none inside (a lid) shows
     * the row of the part it sits in (the eye), but never climbs past a body-map zone: an arm with nothing named inside it
     * has no row, rather than the whole character's. Nothing in hand: no row.
     */
    static List<CharacterDoc.Node> of(CharacterDoc doc, String inHand, Predicate<String> isZone) {
        List<CharacterDoc.Node> out = new ArrayList<>();
        if (doc == null || inHand == null) return out;
        final Map<String, CharacterDoc.Node> parent = new HashMap<>();
        doc.walk((n, depth, p) -> {
            if (p != null) parent.put(n.id, p);
        });
        CharacterDoc.Node at = doc.find(inHand);
        while (at != null) {
            collect(at, at, isZone, new HashSet<>(), out);
            if (!out.isEmpty() || isZone.test(at.role)) break;
            at = parent.get(at.id);
            if (at != null && !parent.containsKey(at.id)) break;               // (the character itself: never its whole list)
        }
        return out;
    }

    private static void collect(CharacterDoc.Node top, CharacterDoc.Node n, Predicate<String> isZone, Set<String> seen, List<CharacterDoc.Node> out) {
        for (CharacterDoc.Node k : n.kids) {
            if (k.role != null && !k.role.isEmpty() && !isZone.test(k.role) && seen.add(k.role)) out.add(k);
            collect(top, k, isZone, seen, out);
        }
    }
}
