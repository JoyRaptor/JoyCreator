package cc.joycreator.avatar;

/**
 * What a door asks the Avatar Studio room to open (cloud job 23, owner 12-03: every door opens the new room).
 *
 * <p>Pure Java (no Android), so the intent → character mapping is tested on the PC (tools/jvm-harness/RoomDoorTest).
 * The extra names for an old character are the ones the classic room used, so a door, a deep link or a Library item
 * made for the classic room opens the same character here.</p>
 */
public final class RoomDoor {
    /** A character file in the Joy Creator folder (its folder path). */
    public static final String EXTRA_CHARACTER_PATH = "avatar_room_character_path";
    /** A classic-room character in the app's own library (its folder name under files/avatar_library). */
    public static final String EXTRA_LIBRARY_DIR = "avatar_studio_library_dir";
    /** A classic-room character kept inside a Studio project: the project... */
    public static final String EXTRA_PROJECT_ID = "avatar_studio_project_id";
    /** ...and the character (rig) in it. Without one, the room opens as usual. */
    public static final String EXTRA_RIG_ID = "avatar_studio_rig_id";
    /** A scene file in the Joy Creator folder (its folder path): the room opens with that scene in hand. */
    public static final String EXTRA_SCENE_PATH = "avatar_room_scene_path";
    /** "true": a new character, as the menu's Create new avatar (the lobby's New). */
    public static final String EXTRA_NEW = "avatar_room_new";

    /** What the room opens. */
    public enum Kind {
        /** No character asked for: Topps, ready to play (the owner's ruling for the plain door). */
        TOPPS,
        /** A character file in the Joy Creator folder. */
        FOLDER,
        /** A classic character from the app's library: copied once into the folder, then opened (the old files stay). */
        CLASSIC_LIBRARY,
        /** A classic character inside a Studio project: copied once into the folder, then opened (the project is not touched). */
        CLASSIC_PROJECT,
        /** A scene file in the Joy Creator folder: the room opens with that scene in hand. */
        SCENE,
        /** A new, blank character (the menu's Create new avatar). */
        NEW
    }

    /** Reads one extra of the intent (null when absent). */
    public interface Extras {
        String get(String name);
    }

    public final Kind kind;
    /** The folder path, the library folder name, or the project id. */
    public final String where;
    /** The rig id for {@link Kind#CLASSIC_PROJECT}; else null. */
    public final String rig;

    private RoomDoor(Kind kind, String where, String rig) {
        this.kind = kind;
        this.where = where;
        this.rig = rig;
    }

    /** The first that is there wins: a folder file, a library character, a project's character, a scene, a new one; else Topps. */
    public static RoomDoor read(Extras x) {
        String path = clean(x.get(EXTRA_CHARACTER_PATH));
        if (path != null) return new RoomDoor(Kind.FOLDER, path, null);
        String lib = clean(x.get(EXTRA_LIBRARY_DIR));
        if (lib != null && !lib.contains("/") && !lib.contains("\\") && !lib.equals("..") && !lib.equals("."))
            return new RoomDoor(Kind.CLASSIC_LIBRARY, lib, null);
        String project = clean(x.get(EXTRA_PROJECT_ID)), rig = clean(x.get(EXTRA_RIG_ID));
        if (project != null && rig != null) return new RoomDoor(Kind.CLASSIC_PROJECT, project, rig);
        String scene = clean(x.get(EXTRA_SCENE_PATH));
        if (scene != null) return new RoomDoor(Kind.SCENE, scene, null);
        if ("true".equals(clean(x.get(EXTRA_NEW)))) return new RoomDoor(Kind.NEW, null, null);
        return new RoomDoor(Kind.TOPPS, null, null);
    }

    /**
     * The name a classic character's copy is remembered under, so a second open finds the copy made the first time
     * (and the person's edits in it) instead of copying again. Null for a door that copies nothing.
     */
    public String classicKey() {
        switch (kind) {
            case CLASSIC_LIBRARY: return "library:" + where;
            case CLASSIC_PROJECT: return "project:" + where + "/" + rig;
            default: return null;
        }
    }

    private static String clean(String s) {
        if (s == null) return null;
        s = s.trim();
        return s.isEmpty() ? null : s;
    }
}
