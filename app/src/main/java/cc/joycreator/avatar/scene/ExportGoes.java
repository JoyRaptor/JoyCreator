package cc.joycreator.avatar.scene;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * What goes in a scene's export (AVA-s, the owner's decision of 12-10): one chip per character, in the scene's order, then one for
 * The set; every one starts in. Plain Java, so the JVM checks it. The sheet asks it what is left out ({@link #leaveOut()} and
 * {@link #noSet()}), which is exactly what the old tick boxes handed the room ({@code SceneFile.leaving}).
 */
public final class ExportGoes {
    /** The set's own key; never a character's id (those are the scene's item ids). */
    public static final String SET = "\u0000set";

    /** One chip: a character ({@code id} its scene item id) or The set ({@code id} = {@link #SET}). */
    public static final class Item {
        public final String id, name;

        Item(String id, String name) {
            this.id = id;
            this.name = name;
        }

        public boolean isSet() {
            return SET.equals(id);
        }
    }

    private final List<Item> items = new ArrayList<>();
    private final Set<String> out = new HashSet<>();

    /**
     * @param cast    the scene's characters as {id, name}, in their order
     * @param setName what The set's chip says
     */
    public ExportGoes(List<String[]> cast, String setName) {
        Set<String> seen = new LinkedHashSet<>();
        for (String[] ch : cast) if (ch != null && ch[0] != null && seen.add(ch[0])) items.add(new Item(ch[0], ch[1] == null ? "" : ch[1]));
        items.add(new Item(SET, setName));
    }

    /** Every chip in the order shown: the characters, then The set. */
    public List<Item> items() {
        return Collections.unmodifiableList(items);
    }

    public boolean in(String id) {
        return !out.contains(id);
    }

    /** A tap: in goes out, out comes back in. Returns whether it is in now. */
    public boolean toggle(String id) {
        boolean known = false;
        for (Item it : items) known |= it.id.equals(id);
        if (!known) return in(id);                                   // (not a chip of this sheet: nothing changes)
        if (!out.remove(id)) out.add(id);
        return in(id);
    }

    /** The characters left out (their ids), a copy. */
    public Set<String> leaveOut() {
        Set<String> s = new HashSet<>(out);
        s.remove(SET);
        return s;
    }

    /** Whether The set (the backdrop, the objects and the foreground) is left out. */
    public boolean noSet() {
        return out.contains(SET);
    }
}
