package cc.joycreator.avatar.studio;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import cc.joycreator.avatar.scene.SceneMotion;

import com.fadcam.ui.faditor.fx.FxEffectDef;
import com.fadcam.ui.faditor.fx.FxInstance;
import com.fadcam.ui.faditor.fx.FxRegistry;
import com.fadcam.ui.faditor.keyframe.Easing;
import com.fadcam.ui.faditor.keyframe.KeyframeSet;
import com.fadcam.ui.faditor.sprite.SpriteOverlayItem;

/**
 * A scene layer in Studio takes the scene's movement (item 4): its still values from the scene's first frame, the camera lane and
 * the wind as position, size and turn keys (straight between keys, held before a cut), and the haze as a Solid Color effect in the
 * air's colour. Studio's preview and its export both read these keys and this effect, so they show the same framing.
 */
public final class StudioSceneMotion {
    private StudioSceneMotion() {
    }

    /** The effect that carries a layer's haze: a mix toward one colour, alpha kept (the room's own tint does the same). */
    public static final String HAZE_FX = "solid_color";

    public static void dress(@NonNull SpriteOverlayItem item, @Nullable SceneMotion.Moving m) {
        if (m == null) return;
        item.setCenter((float) m.cx, (float) m.cy);
        item.setSizeFraction((float) m.height);
        item.setRotationDeg((float) m.rot);
        KeyframeSet ks = item.getKeyframes();
        put(ks, KeyframeSet.X, m.x);
        put(ks, KeyframeSet.Y, m.y);
        put(ks, KeyframeSet.SCALE, m.size);
        put(ks, KeyframeSet.ROTATION, m.turn);
        if (m.haze != null && m.haze[3] > 0.01f) {
            FxEffectDef def = FxRegistry.get(HAZE_FX);
            if (def == null) return;
            FxInstance fx = item.getOrCreateFx().add(HAZE_FX);
            fx.set(def.param("color"), new float[]{m.haze[0], m.haze[1], m.haze[2]});
            fx.set(def.param("amount"), m.haze[3]);
        }
    }

    private static void put(KeyframeSet ks, String property, SceneMotion.Track t) {
        if (t.isEmpty()) return;
        for (int i = 0; i < t.ms.size(); i++)
            ks.getOrCreate(property).put(t.ms.get(i), (float) (double) t.v.get(i), t.hold.get(i) ? Easing.HOLD : Easing.LINEAR);
    }
}
