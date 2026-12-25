package cc.joycreator.avatar;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Canvas;

import java.io.File;

import cc.joycreator.avatar.file.CharacterDoc;
import cc.joycreator.avatar.ui.PoseRenderer;

/**
 * The lobby's Avatar door (parity audit item 2, 12-05): a still of the character the person left the room on, its name, where it
 * is kept and the scene it stood in, so the door shows that character and Open goes back to it (as VisLab's and TextLab's doors
 * do for their looks). Written when the room is left; read by the lobby.
 */
public final class AvatarLobbyHero {
    private static final String PREFS = "avatar_room_hero";
    private static final String NAME = "name", IMAGE = "image", CHARACTER = "character", SCENE = "scene", SCENE_NAME = "scene_name";
    /** The still's height in px (the hero is about a third of the screen tall). */
    private static final int TALL = 480;

    /** What the door shows and opens. */
    public static final class Shown {
        public final String name, image, characterPath, scenePath, sceneName;

        Shown(String name, String image, String characterPath, String scenePath, String sceneName) {
            this.name = name;
            this.image = image;
            this.characterPath = characterPath;
            this.scenePath = scenePath;
            this.sceneName = sceneName;
        }

        /** The room on this character, and in the scene it was left in (the room opens the character, then the scene). */
        public Intent intent(Context c) {
            Intent i = new Intent(c, AvatarRoomActivity.class);
            if (characterPath != null) i.putExtra(RoomDoor.EXTRA_CHARACTER_PATH, characterPath);
            if (scenePath != null) i.putExtra(RoomDoor.EXTRA_SCENE_PATH, scenePath);
            return i;
        }
    }

    private AvatarLobbyHero() {}

    /** Main thread: the character standing at rest, drawn by the stage's renderer onto a picture, or null. */
    public static Bitmap still(PoseRenderer r, CharacterDoc d) {
        if (r == null || d == null || d.root == null) return null;
        try {
            double[] b = r.restBounds(d.root);
            if (b == null || b.length < 4 || b[2] <= b[0] || b[3] <= b[1]) return null;
            float bw = (float) (b[2] - b[0]), bh = (float) (b[3] - b[1]);
            float pad = 0.08f * Math.max(bw, bh);
            float s = TALL / (bh + 2 * pad);
            int w = Math.max(32, Math.min(TALL * 2, Math.round((bw + 2 * pad) * s)));
            Bitmap bm = Bitmap.createBitmap(w, TALL, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(bm);
            c.translate(w / 2f - (float) (b[0] + b[2]) / 2f * s, TALL / 2f - (float) (b[1] + b[3]) / 2f * s);
            c.scale(s, s);
            r.draw(c);
            return bm;
        } catch (RuntimeException | OutOfMemoryError e) {
            return null;
        }
    }

    /**
     * Any thread: keep this still (recycled here) as the door's picture, under a new file name (the lobby caches by path), with
     * the character's name, where it is kept and the scene it is in (either may be null). The old still is deleted.
     */
    public static void save(Context c, Bitmap still, String name, String characterPath, String scenePath, String sceneName) {
        final Context app = c.getApplicationContext();
        new Thread(() -> {
            String image = null;
            if (still != null) {
                File dir = new File(app.getFilesDir(), "avatar_room");
                //noinspection ResultOfMethodCallIgnored
                dir.mkdirs();
                File out = new File(dir, "hero-" + System.currentTimeMillis() + ".png");
                try {
                    com.fadcam.joyfolder.android.WholePicture.png(still, out);
                    image = out.getAbsolutePath();
                } catch (Exception ignored) {
                } finally {
                    still.recycle();
                }
            }
            SharedPreferences p = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
            String old = p.getString(IMAGE, null);
            if (still != null && image == null) image = old;   // it did not fit: the last good one stays
            p.edit().putString(NAME, name).putString(IMAGE, image).putString(CHARACTER, characterPath)
                    .putString(SCENE, scenePath).putString(SCENE_NAME, sceneName).apply();
            if (old != null && !old.equals(image)) //noinspection ResultOfMethodCallIgnored
                new File(old).delete();
        }, "avatar-hero").start();
    }

    /** What the door shows, or null before the room was ever left with a kept character or scene. */
    public static Shown read(Context c) {
        SharedPreferences p = c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        String ch = p.getString(CHARACTER, null), sc = p.getString(SCENE, null);
        if (ch == null && sc == null) return null;
        String image = p.getString(IMAGE, null);
        if (image != null && !new File(image).exists()) image = null;
        String name = p.getString(NAME, null);
        return new Shown(name == null ? "" : name, image, ch, sc, p.getString(SCENE_NAME, null));
    }
}
