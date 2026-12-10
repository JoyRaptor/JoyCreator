package cc.joycreator.avatar.file;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * THE SEAM for POINTS row AVA-i2: what Joybot's walk-through offers at each question (body, face, colours).
 *
 * <p>Today there is no starter art: the bodies and faces are the two characters that ship in assets/avatar (Topps and Pip, both
 * fully rigged, so each pick moves at once), and the colours are hue turns of the drawings. AVA-i2 brings the proper starter set
 * (drawn bodies and faces made to be swapped); add them here as more entries, each naming a character file in the app's assets
 * that has the part (a body is the whole character; a face is that character's head set). Nothing else needs to change.</p>
 *
 * <p>Pure Java (FirstRunWalkTest checks the list and that every entry applies and still moves).</p>
 */
public final class StarterSet {
    /** One choice. {@code asset} for a body or a face; {@code hue} (degrees, 0 = as drawn) for colours. */
    public static final class Entry {
        public final GuidedWalk.Step kind;
        public final String id, name, asset;
        public final int hue;

        Entry(GuidedWalk.Step kind, String id, String name, String asset, int hue) {
            this.kind = kind;
            this.id = id;
            this.name = name;
            this.asset = asset;
            this.hue = hue;
        }
    }

    /** The characters that ship with the app (as CharacterAssets.TOPPS and PIP; literal so this stays free of Android). */
    public static final String TOPPS = "avatar/topps.character.json", PIP = "avatar/pip.character.json";

    private static final List<Entry> ALL = new ArrayList<>();

    static {
        ALL.add(new Entry(GuidedWalk.Step.BODY, "topps", "Topps", TOPPS, 0));
        ALL.add(new Entry(GuidedWalk.Step.BODY, "pip", "Pip", PIP, 0));
        ALL.add(new Entry(GuidedWalk.Step.FACE, "topps-face", "Topps’s face", TOPPS, 0));
        ALL.add(new Entry(GuidedWalk.Step.FACE, "pip-face", "Pip’s face", PIP, 0));
        ALL.add(new Entry(GuidedWalk.Step.COLOURS, "as-drawn", "As drawn", null, 0));
        ALL.add(new Entry(GuidedWalk.Step.COLOURS, "sunny", "Sunny", null, 40));
        ALL.add(new Entry(GuidedWalk.Step.COLOURS, "moss", "Moss", null, 100));
        ALL.add(new Entry(GuidedWalk.Step.COLOURS, "sea", "Sea", null, 180));
        ALL.add(new Entry(GuidedWalk.Step.COLOURS, "plum", "Plum", null, 260));
    }

    private StarterSet() {}

    /** The choices for one question, in the order shown. */
    public static List<Entry> of(GuidedWalk.Step kind) {
        List<Entry> l = new ArrayList<>();
        for (Entry e : ALL) if (e.kind == kind) l.add(e);
        return Collections.unmodifiableList(l);
    }

    public static Entry find(String id) {
        for (Entry e : ALL) if (e.id.equals(id)) return e;
        return null;
    }
}
