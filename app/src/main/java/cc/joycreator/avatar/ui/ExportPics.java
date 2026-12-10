package cc.joycreator.avatar.ui;

import android.graphics.Bitmap;

import androidx.annotation.NonNull;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.function.Consumer;

import cc.joycreator.avatar.scene.Scene;

/**
 * The export chips' pictures (AVA-s), from what the room already draws: a character is its cast picture (the one its tab, strip card
 * and "In this scene" row show, drawn off the main thread by {@link SceneRoom#castPic}); the set is the room's own set painting
 * ({@link ScenePickers#setPic}, off the main thread) or else the scene's first backdrop picture. None: the chip keeps its plain ground.
 */
final class ExportPics implements ExportChips.Pics {
    private final SceneRoom room;

    ExportPics(@NonNull SceneRoom room) {
        this.room = room;
    }

    @Override
    public void cast(@NonNull String id, @NonNull Consumer<Bitmap> to) {
        Bitmap now = room.castPic(id, () -> {
            Bitmap b = room.castPic(id, null);
            if (b != null) to.accept(b);
        });
        if (now != null) to.accept(now);
    }

    @Override
    public void set(@NonNull Consumer<Bitmap> to) {
        Scene sc = room.scene();
        if (sc == null) return;
        JSONObject made = sc.made();
        if (made != null) {
            ScenePickers.setPic(made.optString("made"), to);
            return;
        }
        JSONArray items = sc.items();
        for (int i = 0; items != null && i < items.length(); i++) {
            JSONObject it = items.optJSONObject(i);
            if (it == null || "cast".equals(it.optString("kind"))) continue;
            Bitmap b = room.pictures().get(it.optString("img"));
            if (b != null) {
                to.accept(b);
                return;
            }
        }
    }
}
