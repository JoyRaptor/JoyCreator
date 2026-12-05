package cc.joycreator.avatar.scene;

/**
 * Which copy of one of your own characters a scene shows (X6 S3). The pilot names your characters by their uid and shows the shelf's
 * copy, so a change made to the character later shows in every scene it is in. The phone also carries a copy inside the scene file (a
 * scene that travels, and the fallback that keeps a character whose shelf file is gone). The newer of the two wins, by the time each
 * was last saved (a character file's {@code edited}): the shelf's copy when it was saved after the carried one, the carried copy
 * otherwise. Nothing is lost either way: the carried copy stays in the scene file until a newer one is shown and kept in its place.
 */
public final class SceneCast {
    private SceneCast() {
    }

    public enum Pick { SHELF, CARRIED, NONE }

    /**
     * @param carried the scene file carries a copy the room can read; {@code carriedEdited} its {@code edited} (0: not stamped)
     * @param shelf a character with the same uid is on the shelf; {@code shelfEdited} its {@code edited}
     */
    public static Pick pick(boolean carried, long carriedEdited, boolean shelf, long shelfEdited) {
        if (shelf && (!carried || shelfEdited > carriedEdited)) return Pick.SHELF;
        if (carried) return Pick.CARRIED;
        return Pick.NONE;
    }
}
