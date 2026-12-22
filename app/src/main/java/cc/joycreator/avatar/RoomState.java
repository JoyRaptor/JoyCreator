package cc.joycreator.avatar;

import android.os.Bundle;

/**
 * What the room remembers when Android closes it in the background (a picker or the camera over it, a phone short of memory): who was on
 * the stage, the scene, the stage, and what a picture being picked was for. The work itself is in the folder (leaving saves it).
 */
final class RoomState {
    private static final String KEY = "avatar_room_state";

    /** The character: its own uid, its file in the folder, or the built-in one it is (never changed, so no file). */
    String uid, path, demo;
    /** The open scene's file, or null. */
    String scene;
    /** Its own uid: how it is found when it was left before it had a file. */
    String sceneUid;
    int stage = 3;
    /** The character or scene the room was asked to open had not come yet: ask again. */
    boolean door;
    /** What a picture being picked is for. */
    String bodyFor, bodyView, lookFor, riderFor, sceneKind;
    boolean cutout;

    void write(Bundle out) {
        Bundle b = new Bundle();
        b.putString("uid", uid);
        b.putString("path", path);
        b.putString("demo", demo);
        b.putString("scene", scene);
        b.putString("sceneUid", sceneUid);
        b.putInt("stage", stage);
        b.putBoolean("door", door);
        b.putString("bodyFor", bodyFor);
        b.putString("bodyView", bodyView);
        b.putString("lookFor", lookFor);
        b.putString("riderFor", riderFor);
        b.putString("sceneKind", sceneKind);
        b.putBoolean("cutout", cutout);
        out.putBundle(KEY, b);
    }

    /** Null when the room opens afresh. */
    static RoomState read(Bundle in) {
        Bundle b = in == null ? null : in.getBundle(KEY);
        if (b == null) return null;
        RoomState s = new RoomState();
        s.uid = b.getString("uid");
        s.path = b.getString("path");
        s.demo = b.getString("demo");
        s.scene = b.getString("scene");
        s.sceneUid = b.getString("sceneUid");
        s.stage = Math.max(0, Math.min(3, b.getInt("stage", 3)));
        s.door = b.getBoolean("door");
        s.bodyFor = b.getString("bodyFor");
        s.bodyView = b.getString("bodyView");
        s.lookFor = b.getString("lookFor");
        s.riderFor = b.getString("riderFor");
        s.sceneKind = b.getString("sceneKind");
        s.cutout = b.getBoolean("cutout");
        return s;
    }
}
