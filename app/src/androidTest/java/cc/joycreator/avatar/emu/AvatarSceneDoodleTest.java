package cc.joycreator.avatar.emu;

import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.util.Log;
import android.view.View;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.lang.reflect.Field;

import cc.joycreator.avatar.AvatarRoomActivity;
import cc.joycreator.avatar.scene.SceneGeometry;
import cc.joycreator.avatar.ui.SceneRoom;

import static org.junit.Assert.assertTrue;

/**
 * Parity checklist item 11 (12-05, lane G): in a scene the stage sits on Joy Creator's doodle backdrop, as the pilot's
 * (al-scene-draw.js: R.clip is the frame when it is on and the scene alive, otherwise the scene's own stage, and Studio's canvas
 * texture is round it either way). The phone painted the doodle only with the frame on in Perform, and the frame is off at first,
 * so a scene floated on black. This opens a new meadow scene and reads the screen in the margin round the scene's picture, in
 * Set up and in Perform (frame off): the doodle's grey lines must be there. Black there = FAIL. Pictures: pictures/scene-doodle/.
 */
@RunWith(AndroidJUnit4.class)
public class AvatarSceneDoodleTest {
    private final StringBuilder log = new StringBuilder();
    private AvatarRoomActivity room;

    @Test
    public void sceneSitsOnTheDoodle() throws Exception {
        File out = Emu.dir("scene-doodle");
        Context app = Emu.ins().getTargetContext();
        try {
            AvatarSendToStudioTest.chooseFolder(app, out, log);                 // (scenes are kept in the Joy folder)
        } catch (Throwable t) {
            log.append("(no Joy folder: ").append(t).append(")\n");
        }
        app.startActivity(new Intent(app, AvatarRoomActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        float setUp, perform;
        try {
            Emu.sleep(4000);
            room = Emu.resumed(AvatarRoomActivity.class, 60_000);
            Emu.sleep(5000);
            SceneRoom scenes = (SceneRoom) field(room, "sceneRoom");
            Emu.ins().runOnMainSync(() -> scenes.create("meadow", "Doodle " + System.currentTimeMillis() % 100000));
            Emu.sleep(3500);
            Emu.ins().runOnMainSync(() -> scenes.setStage(0));
            Emu.sleep(2500);
            setUp = margin(scenes, out, "1-scene-setup");
            Emu.ins().runOnMainSync(() -> scenes.setStage(3));
            Emu.sleep(2500);
            perform = margin(scenes, out, "2-scene-perform");
        } finally {
            Log.i(Emu.TAG, "scene doodle:\n" + log);
            try (java.io.FileWriter w = new java.io.FileWriter(new File(out, "doodle.txt"))) {
                w.write(log.toString());
            }
            if (room != null) Emu.ins().runOnMainSync(() -> room.finish());
        }
        // the doodle is grey line art on black: a few percent of the margin is lit; black (the fault) is none
        assertTrue("Set up: the margin round the scene is black, no doodle (" + setUp + ")\n" + log, setUp > 0.02f);
        assertTrue("Perform, frame off: the margin round the scene is black, no doodle (" + perform + ")\n" + log, perform > 0.02f);
    }

    /** The part of the margin left of and under the scene's picture that is lit (any channel over 40), from a screenshot. */
    private float margin(SceneRoom scenes, File out, String name) throws Exception {
        double[][] v = {null};
        int[] at = new int[2];
        int[] size = new int[2];
        Emu.ins().runOnMainSync(() -> {
            try {
                Object touch = field(scenes, "touch");
                v[0] = (double[]) field(touch, "v");
            } catch (Exception e) {
                log.append("no view: ").append(e).append('\n');
            }
            View glass = scenes.stageView();
            glass.getLocationOnScreen(at);
            size[0] = glass.getWidth();
            size[1] = glass.getHeight();
        });
        Bitmap s = Emu.screen();
        if (s == null || v[0] == null) {
            log.append(name).append(": no picture or no view\n");
            return 0;
        }
        Emu.save(s, new File(out, name + ".png"));
        double[] V = v[0];
        int x0 = at[0], y0 = at[1];
        int left = (int) Math.round(V[1]), top = (int) Math.round(V[2]);
        int bottom = (int) Math.round(V[2] + SceneGeometry.H * V[0]);
        int lit = 0, all = 0;
        // left of the picture, beside it
        for (int y = Math.max(0, top); y < Math.min(size[1], bottom); y += 2)
            for (int x = 2; x < left - 2; x += 2) { all++; if (bright(s, x0 + x, y0 + y)) lit++; }
        // under the picture, its left half (the round stage buttons stand at the right)
        for (int y = bottom + 3; y < size[1] - 3; y += 2)
            for (int x = 2; x < size[0] / 2; x += 2) { all++; if (bright(s, x0 + x, y0 + y)) lit++; }
        s.recycle();
        float f = all == 0 ? 0 : lit / (float) all;
        log.append(name).append(": view ").append(java.util.Arrays.toString(V)).append(", glass ").append(size[0]).append('x').append(size[1])
                .append(" at ").append(x0).append(',').append(y0).append(", margin samples ").append(all).append(", lit ").append(f).append('\n');
        return f;
    }

    private static boolean bright(Bitmap s, int x, int y) {
        if (x < 0 || y < 0 || x >= s.getWidth() || y >= s.getHeight()) return false;
        int c = s.getPixel(x, y);
        return Color.red(c) > 40 || Color.green(c) > 40 || Color.blue(c) > 40;
    }

    private static Object field(Object o, String name) throws Exception {
        Class<?> k = o.getClass();
        while (k != null) {
            try {
                Field f = k.getDeclaredField(name);
                f.setAccessible(true);
                return f.get(o);
            } catch (NoSuchFieldException e) {
                k = k.getSuperclass();
            }
        }
        throw new NoSuchFieldException(name);
    }
}
