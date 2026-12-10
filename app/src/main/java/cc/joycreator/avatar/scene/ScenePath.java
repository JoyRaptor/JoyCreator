package cc.joycreator.avatar.scene;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * The path tabs while a scene is in hand (the pilot's {@code al-scene-room.js stages.path}): the scene's own tab always comes first
 * and wears the director's chair; when something on the stage is taken (a character, an object, a backdrop) its tab follows. The
 * last tab is where you are. Tapping the scene's tab while something is taken puts it down again (the pilot's {@code R.sel = null}).
 * Pure logic; the room draws the tabs ({@code MapHeader}).
 */
public final class ScenePath {

    private ScenePath() {
    }

    /** One tab: its words, whether it is where you are, and whether it wears the chair (only the scene's own). */
    public static final class Tab {
        public final String label;
        public final boolean here, chair;

        Tab(String label, boolean here, boolean chair) {
            this.label = label;
            this.here = here;
            this.chair = chair;
        }

        /** A tab you are on does nothing; a parent backs out to itself. */
        public boolean tappable() {
            return !here;
        }

        @Override
        public boolean equals(Object o) {
            if (!(o instanceof Tab)) return false;
            Tab t = (Tab) o;
            return label.equals(t.label) && here == t.here && chair == t.chair;
        }

        @Override
        public int hashCode() {
            return label.hashCode() * 31 + (here ? 2 : 0) + (chair ? 1 : 0);
        }
    }

    /** What a tap on a tab asks of the room. */
    public enum Tap {
        NOTHING, PUT_DOWN
    }

    /**
     * The tabs for a scene called {@code sceneName} with {@code itemName} taken on the stage (null = nothing taken). A blank name is
     * never shown as an empty tab: the scene falls back to {@code sceneFallback}, the item to {@code itemFallback}.
     */
    public static List<Tab> of(String sceneName, String sceneFallback, String itemName, String itemFallback, boolean itemTaken) {
        List<Tab> out = new ArrayList<>();
        out.add(new Tab(nameOr(sceneName, sceneFallback), !itemTaken, true));
        if (itemTaken) out.add(new Tab(nameOr(itemName, itemFallback), true, false));
        return Collections.unmodifiableList(out);
    }

    /** What tapping tab {@code index} does: the scene's tab, with something taken, puts it down; anything else does nothing. */
    public static Tap tap(List<Tab> tabs, int index) {
        if (tabs == null || index < 0 || index >= tabs.size()) return Tap.NOTHING;
        Tab t = tabs.get(index);
        return t.tappable() && t.chair ? Tap.PUT_DOWN : Tap.NOTHING;
    }

    private static String nameOr(String name, String fallback) {
        return name == null || name.trim().isEmpty() ? fallback : name.trim();
    }
}
