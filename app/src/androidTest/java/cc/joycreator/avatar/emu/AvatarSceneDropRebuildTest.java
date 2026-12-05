package cc.joycreator.avatar.emu;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.util.Log;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.FaditorEditorActivity;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.sprite.SpriteOverlayItem;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.lang.reflect.Field;
import java.util.HashMap;
import java.util.Locale;

import cc.joycreator.avatar.file.CharacterAssets;
import cc.joycreator.avatar.file.CharacterDoc;
import cc.joycreator.avatar.perform.Take;
import cc.joycreator.avatar.scene.Scene;
import cc.joycreator.avatar.scene.SceneFile;
import cc.joycreator.avatar.studio.RoomExportSheet;
import cc.joycreator.avatar.studio.StudioScene;

/**
 * The scene twin of Codex X6 C8: Send to Studio's scene still arrives, once, when Studio's screen is rebuilt (unfold, dark mode, Android
 * closing the app) while the scene is being made ready. A Meadow scene with Topps goes in with EXTRA_DROP_SCENE; the screen is rebuilt at
 * once; afterwards the project must hold the scene's layers exactly once (the set and Topps = 2 picture layers).
 */
@RunWith(AndroidJUnit4.class)
public class AvatarSceneDropRebuildTest {

    @Test
    public void aSceneSentToStudioSurvivesARebuiltScreen() throws Exception {
        File out = Emu.dir("scene-drop-rebuild");
        StringBuilder log = new StringBuilder("scene drop rebuild\n");
        Context c = Emu.ins().getTargetContext();
        Scene s = Scene.blank("emu-drop-rebuild", "Emu drop", "meadow");
        s.addCast("Topps", null, "topps");
        CharacterDoc doc = CharacterAssets.load(c, CharacterAssets.TOPPS);
        java.util.Map<String, org.json.JSONObject> chars = new HashMap<>();
        chars.put(s.cast().get(0).optString("id"), doc.json);
        java.util.Map<String, Take> takes = new HashMap<>();
        Take t = new Take();
        t.n = 2 * Take.FPS;
        takes.put(s.cast().get(0).optString("id"), t);
        File f = StudioScene.stash(c, SceneFile.write(s, takes, chars, new HashMap<>()).toString());
        Intent it = new Intent(c, FaditorEditorActivity.class).putExtra(RoomExportSheet.EXTRA_DROP_SCENE, f.getAbsolutePath());
        ActivityScenario<FaditorEditorActivity> sc = ActivityScenario.launch(it);
        try {
            sc.recreate();                                           // while the scene is still being made ready
            int layers = 0;
            long end = System.currentTimeMillis() + 60000;
            while (System.currentTimeMillis() < end) {
                Emu.sleep(1500);
                layers = count();
                if (layers >= 2) break;
            }
            Emu.sleep(4000);                                          // long enough for a second drop to show itself
            layers = count();
            log.append(String.format(Locale.ROOT, "layers after the rebuild: %d\n", layers));
            assertEquals("the scene arrived once (set and Topps) in the rebuilt screen: " + layers + " layers\n" + log, 2, layers);
        } finally {
            Emu.closeSoon(sc, 10000);
            Log.i(Emu.TAG, log.toString());
            try (java.io.FileOutputStream o = new java.io.FileOutputStream(new File(out, "drop.txt"))) {
                o.write(log.toString().getBytes("UTF-8"));
            }
        }
    }

    private static int count() throws Exception {
        Activity a = Emu.resumed();
        if (a == null) return 0;
        Field f = a.getClass().getDeclaredField("project");
        f.setAccessible(true);
        FaditorProject p = (FaditorProject) f.get(a);
        if (p == null) return 0;
        int n = 0;
        for (SpriteOverlayItem i : p.getTimeline().getSpriteOverlays()) n++;
        return n;
    }
}
