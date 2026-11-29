package cc.joycreator.avatar.emu;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.FaditorEditorActivity;
import com.fadcam.ui.faditor.sprite.SpriteOverlayItem;
import com.fadcam.ui.faditor.sprite.SpriteOverlayView;

import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import cc.joycreator.avatar.file.CharacterAssets;
import cc.joycreator.avatar.file.CharacterDoc;
import cc.joycreator.avatar.perform.Take;
import cc.joycreator.avatar.scene.Scene;
import cc.joycreator.avatar.scene.SceneFile;
import cc.joycreator.avatar.studio.CharacterLoader;
import cc.joycreator.avatar.studio.RoomExportSheet;
import cc.joycreator.avatar.studio.StudioScene;

/**
 * Send to Studio, not flattened (slice 3): a scene of Topps and Pip on the Meadow, 4:5, Topps with a take of his own, is sent to Studio
 * the way the room's export sheet sends it. Studio must open a project with the set as a picture layer and each character as its own
 * character layer (carrying a ref that names the scene file and, for Topps, his take), behind each other by where their feet stand,
 * and each at the size and place the room draws it at. {@code -e fault flatten} plants the old way (one character, the scene
 * ignored): the test fails.
 */
@RunWith(AndroidJUnit4.class)
public class AvatarSceneStudioTest {

    @Test
    public void aSceneArrivesInStudioAsItsLayers() throws Exception {
        File out = Emu.dir("scene-studio");
        StringBuilder log = new StringBuilder("scene to studio\n");
        Context c = Emu.ins().getTargetContext();

        Scene s = Scene.blank("emu-scene-studio", "Emu scene", "meadow");
        s.shape("4:5");
        JSONObject topps = s.addCast("Topps", null, "topps"), pip = s.addCast("Pip", null, "pip");
        s.set(topps.optString("id"), mapOf("x", 600, "y", 960), "place");
        s.set(pip.optString("id"), mapOf("x", 1000, "y", 700), "place");
        Map<String, Take> takes = new HashMap<>();
        Take t = new Take();
        t.n = 3 * Take.FPS;
        takes.put(topps.optString("id"), t);
        Map<String, JSONObject> chars = new HashMap<>();
        chars.put(topps.optString("id"), CharacterAssets.load(c, CharacterAssets.TOPPS).json);
        chars.put(pip.optString("id"), CharacterAssets.load(c, CharacterAssets.PIP).json);
        JSONObject written = SceneFile.write(s, takes, chars, new HashMap<>());
        // Topps' take carries a voice in the file (three seconds of tone, as the pilot writes it): Studio must get it as sound
        if (!"mute".equals(Emu.fault())) {
            float[] tone = new float[8000];   // one second against a 3 s take: the reader pads it with silence, the scene still opens (the format's voice-len rule)
            for (int i = 0; i < tone.length; i++) tone[i] = (float) (0.3 * Math.sin(i * 0.3));
            String wav = "data:audio/wav;base64," + android.util.Base64.encodeToString(cc.joycreator.avatar.perform.Wav.encode(tone, 8000), android.util.Base64.NO_WRAP);
            written.getJSONObject("takes").getJSONObject(topps.optString("id")).put("voice", new JSONObject().put("rate", 8000).put("n", tone.length).put("wav", wav));
        }
        File f = StudioScene.stash(c, written.toString());
        log.append("scene file ").append(f.getName()).append('\n');

        Intent it = new Intent(c, FaditorEditorActivity.class);
        if ("flatten".equals(Emu.fault())) {
            it.putExtra(RoomExportSheet.EXTRA_DROP_CHARACTER, CharacterLoader.assetRef(CharacterAssets.TOPPS));
        } else {
            it.putExtra(RoomExportSheet.EXTRA_DROP_SCENE, f.getAbsolutePath());
        }
        ActivityScenario<FaditorEditorActivity> sc = ActivityScenario.launch(it);
        try {
            List<SpriteOverlayItem> items = new ArrayList<>();
            long end = System.currentTimeMillis() + 60000;
            while (System.currentTimeMillis() < end && items.size() < 3) {
                Emu.sleep(1500);
                Activity a = Emu.resumed();
                if (a == null) continue;
                items.clear();
                for (SpriteOverlayView sv : find(a.getWindow().getDecorView(), SpriteOverlayView.class)) items.addAll(items(sv));
            }
            shot(out, "1-studio", log);
            int chars2 = 0, pictures = 0;
            SpriteOverlayItem tItem = null, pItem = null, set = null;
            for (SpriteOverlayItem i : items) {
                log.append(String.format(Locale.ROOT, "layer %s character=%s at %.3f,%.3f height %.3f ref=%s\n", i.getName(), i.isCharacter(),
                    i.getCenterX(), i.getCenterY(), i.getSizeFraction(), i.getCharacterRef()));
                if (i.isCharacter()) {
                    chars2++;
                    if ("Topps".equals(i.getName())) tItem = i;
                    if ("Pip".equals(i.getName())) pItem = i;
                } else {
                    pictures++;
                    set = i;
                }
            }
            assertEquals("two character layers (the scene's two characters, each its own layer)", 2, chars2);
            assertTrue("the set is a picture layer", pictures >= 1);
            assertNotNull("Topps' layer", tItem);
            assertNotNull("Pip's layer", pItem);
            assertTrue("a character's ref names the scene file it travels in: " + tItem.getCharacterRef(),
                tItem.getCharacterRef() != null && tItem.getCharacterRef().startsWith(CharacterLoader.SCENE + f.getAbsolutePath()));
            assertNotNull("Topps carries his take", tItem.getCharacterTake());
            // his voice arrives as an audio clip lined up with his take (starts with it)
            java.util.List<?> clips = new java.util.ArrayList<>();
            Activity act = Emu.resumed();
            Object proj = field(act, "project");
            Object tl = proj.getClass().getMethod("getTimeline").invoke(proj);
            clips = (java.util.List<?>) tl.getClass().getMethod("getAudioClips").invoke(tl);
            log.append("audio clips ").append(clips.size()).append('\n');
            assertEquals("Topps' voice is one audio clip in Studio", 1, clips.size());
            Object clip = clips.get(0);
            assertEquals("the voice starts with the take", 0L, ((Long) clip.getClass().getMethod("getOffsetMs").invoke(clip)).longValue());

            // the same maths the room draws with
            List<cc.joycreator.avatar.scene.SceneToStudio.Layer> plan = expected(s, c, topps.optString("id"), pip.optString("id"));
            for (cc.joycreator.avatar.scene.SceneToStudio.Layer l : plan) {
                SpriteOverlayItem got = l.id.equals(topps.optString("id")) ? tItem : l.id.equals(pip.optString("id")) ? pItem : null;
                if (got == null) continue;
                log.append(String.format(Locale.ROOT, "expected %s %.3f,%.3f height %.3f\n", l.id, l.cx, l.cy, l.height));
                assertEquals("centre x of " + got.getName(), l.cx, got.getCenterX(), 0.01);
                assertEquals("centre y of " + got.getName(), l.cy, got.getCenterY(), 0.01);
                assertEquals("height of " + got.getName(), l.height, got.getSizeFraction(), 0.01);
            }
            // Pip stands further back (higher on the floor): below Topps in the layer order, so drawn first
            assertTrue("the set is the first layer", items.indexOf(set) == 0 || items.indexOf(set) < items.indexOf(tItem));
            assertTrue("the further one (Pip) is below the nearer one (Topps)", items.indexOf(pItem) < items.indexOf(tItem));
        } finally {
            Emu.closeSoon(sc, 15000);
            Log.i(Emu.TAG, log.toString());
            try (java.io.FileOutputStream o = new java.io.FileOutputStream(new File(out, "scene-studio.txt"))) { o.write(log.toString().getBytes("UTF-8")); }
        }
    }

    private static Map<String, Object> mapOf(String a, Object av, String b, Object bv) {
        Map<String, Object> m = new HashMap<>();
        m.put(a, av);
        m.put(b, bv);
        return m;
    }

    private static Map<String, Object> mapOf(String a, int av, String b, int bv) {
        return mapOf(a, (Object) av, b, (Object) bv);
    }

    private static List<cc.joycreator.avatar.scene.SceneToStudio.Layer> expected(Scene s, Context c, String tid, String pid) throws Exception {
        Map<String, cc.joycreator.avatar.scene.SceneToStudio.Cast> cast = new HashMap<>();
        for (String[] p : new String[][]{{tid, CharacterAssets.TOPPS}, {pid, CharacterAssets.PIP}}) {
            CharacterDoc d = CharacterAssets.load(c, p[1]);
            double[] box = cc.joycreator.avatar.studio.SolverPoser.restBox(d, new cc.joycreator.avatar.studio.CharacterPictures(d, null));
            cast.put(p[0], new cc.joycreator.avatar.scene.SceneToStudio.Cast(d.w, d.h, box, d.json.optJSONObject("settings")));
        }
        Map<String, int[]> pics = new HashMap<>();
        pics.put("set:meadow", new int[]{cc.joycreator.avatar.ui.SetPaint.W, cc.joycreator.avatar.ui.SetPaint.H});
        s.made().put("img", "set:meadow");
        return cc.joycreator.avatar.scene.SceneToStudio.plan(s, pics, cast);
    }

    private static Object field(Object o, String name) throws Exception {
        Field f = o.getClass().getDeclaredField(name);
        f.setAccessible(true);
        return f.get(o);
    }

    private static void shot(File out, String name, StringBuilder log) {
        Bitmap b = Emu.screen();
        if (b != null) {
            try { Emu.save(b, new File(out, name + ".png")); } catch (java.io.IOException e) { Log.w(Emu.TAG, "picture not saved", e); }
            b.recycle();
        }
        log.append("screenshot ").append(name).append('\n');
    }

    @SuppressWarnings("unchecked")
    private static List<SpriteOverlayItem> items(SpriteOverlayView v) throws Exception {
        Field f = SpriteOverlayView.class.getDeclaredField("items");
        f.setAccessible(true);
        Object[] o = new Object[1];
        Emu.ins().runOnMainSync(() -> {
            try { o[0] = new ArrayList<>((List<SpriteOverlayItem>) f.get(v)); } catch (IllegalAccessException e) { throw new RuntimeException(e); }
        });
        return (List<SpriteOverlayItem>) o[0];
    }

    private static <T extends View> List<T> find(View root, Class<T> type) {
        List<T> hits = new ArrayList<>();
        Emu.ins().runOnMainSync(() -> walk(root, type, hits));
        return hits;
    }

    private static <T extends View> void walk(View v, Class<T> type, List<T> hits) {
        if (type.isInstance(v)) hits.add(type.cast(v));
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) walk(((ViewGroup) v).getChildAt(i), type, hits);
    }
}
