package cc.joycreator.avatar.scene;

/**
 * Where one open scene is kept in the folder, owned by the folder thread (X6 S12, S13). Saves run one after another on that thread;
 * each asks this for the scene's file at the moment it RUNS, not when it was queued, so a second save queued before the first one
 * has made the file writes over that file instead of making a second "New scene 2", and a save that finishes after another scene
 * was opened can never hand its file to that other scene (each open scene has its own {@code SceneKeep}).
 */
public final class SceneKeep {

    /**
     * Writes the scene over {@code path} (null: a new file named for it). {@code renamed}: the scene got another name since it was last
     * kept, so its file follows. Returns the file's path, or null when it was not kept.
     */
    public interface Store {
        String save(String path, boolean renamed);
    }

    private volatile String path;
    private String name;                                               // the name it was last kept under (the folder thread's), or null

    public SceneKeep(String path) {
        this(path, null);
    }

    /** A scene opened from {@code path}, where it is called {@code name}. */
    public SceneKeep(String path, String name) {
        this.path = path;
        this.name = name;
    }

    /** The scene's file, or null while it has never been kept. */
    public String path() {
        return path;
    }

    /** On the folder thread: keep the scene now (called {@code called}), over the file it has by now. Returns the path written, or null. */
    public String save(String called, Store store) {
        String np = store.save(path, path != null && name != null && !name.equals(called));
        if (np != null) {
            path = np;
            name = called;
        }
        return np;
    }
}
