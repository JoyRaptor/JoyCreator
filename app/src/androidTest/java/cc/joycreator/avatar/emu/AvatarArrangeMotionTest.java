package cc.joycreator.avatar.emu;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

import cc.joycreator.avatar.AvatarRoomActivity;
import cc.joycreator.avatar.file.CharacterDoc;

/**
 * Checklist 27, 28, 29 (lane F, 12-05), Topps:
 * <ul>
 *   <li>27 Arrange: the box is drawn (an outline), with square corner handles, a round turn handle and the "Turns about" pin;
 *       every handle is inside the stage on screen (none under the top bar).</li>
 *   <li>28 Arrange: the stance row sits on the stage, its Standing button with a little picture of the character.</li>
 *   <li>29 Motion: no Set up selection box; Back to Arrange and Hold this pose on the stage; Back to Arrange goes back.</li>
 * </ul>
 * On the audited build the box was four loose dots (two under the top bar), stances were stick figures in the card, and Motion kept
 * the head's box with no buttons on the stage. Pictures for the draft pairs: pictures/arrange-motion/*.png.
 */
@RunWith(AndroidJUnit4.class)
public class AvatarArrangeMotionTest {
    private AvatarRoomActivity room;
    private final StringBuilder log = new StringBuilder("arrange and motion\n");

    @Test
    public void arrangeBoxStanceRowAndMotionStage() throws Exception {
        Context app = Emu.ins().getTargetContext();
        File out = Emu.dir("arrange-motion");
        try {
            app.startActivity(new Intent(app, AvatarRoomActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            Emu.sleep(4000);
            room = Emu.resumed(AvatarRoomActivity.class, 60_000);
            Emu.sleep(5000);
            String body = idOf("body");
            if (body == null) body = idOf("torso");
            final String part = body;
            log.append("body ").append(part).append('\n');
            ui(() -> call("selectStage", 1));
            Emu.sleep(800);
            ui(() -> call("openPart", part));
            Emu.sleep(2500);                                                   // (the stage glides in on the part)
            shot(out, "1-arrange");

            // 27: the box
            Object box = field(room, "box");
            Object stage = field(room, "stage");
            List<?>[] dots = {null};
            float[][] lines = {null};
            ui(() -> {
                try {
                    dots[0] = (List<?>) box.getClass().getMethod("dots").invoke(box);
                    lines[0] = (float[]) box.getClass().getMethod("outline").invoke(box);
                } catch (ReflectiveOperationException e) {
                    log.append("box: ").append(e).append('\n');
                }
            });
            assertNotNull("the box draws its outline (outline())", lines[0]);
            assertTrue("the outline is the box's four sides and the turn handle's stalk", lines[0].length >= 16);
            int corners = 0, turns = 0, pivots = 0;
            String pivotName = null;
            View sv = (View) stage;
            int[] at = new int[2], top = new int[2];
            sv.getLocationOnScreen(at);
            ((View) field(room, "saveDot")).getLocationOnScreen(top);
            float scale = (float) num(stage, "viewScale"), vx = (float) num(stage, "viewX"), vy = (float) num(stage, "viewY");
            float dp = app.getResources().getDisplayMetrics().density;
            int outside = 0;
            for (Object d : dots[0]) {
                String kind = (String) d.getClass().getField("kind").get(d);
                float x = d.getClass().getField("x").getFloat(d), y = d.getClass().getField("y").getFloat(d);
                float sx = vx + x * scale, sy = vy + y * scale;
                boolean in = sx >= 7 * dp && sx <= sv.getWidth() - 7 * dp && sy >= 7 * dp && sy <= sv.getHeight() - 7 * dp;
                if (!in) outside++;
                log.append(kind).append(" at ").append((int) sx).append(',').append((int) sy).append(in ? "" : " OUTSIDE").append('\n');
                if ("corner".equals(kind)) corners++;
                if ("turn".equals(kind)) turns++;
                if ("pivot".equals(kind)) {
                    pivots++;
                    pivotName = (String) d.getClass().getField("label").get(d);
                }
            }
            log.append("stage on screen at y ").append(at[1]).append(", save dot at y ").append(top[1]).append('\n');
            assertEquals("four square corner handles", 4, corners);
            assertEquals("one round turn handle", 1, turns);
            assertEquals("the Turns about pin", 1, pivots);
            assertEquals("the pin is named as the pilot's", room.getString(com.fadcam.R.string.avatar_turns_about), pivotName);
            assertEquals("every handle is inside the stage, none under the top bar", 0, outside);
            assertTrue("the stage starts below the top bar", at[1] > top[1]);

            // 28: the stance row on the stage, with pictures
            Object foot = field(room, "stageFoot");
            View fv = (View) foot.getClass().getMethod("view").invoke(foot);
            assertEquals("the stance row shows on the stage in Arrange", View.VISIBLE, fv.getVisibility());
            TextView standing = textIn(fv, room.getString(com.fadcam.R.string.avatar_stance_standing));
            assertNotNull("the row has Standing", standing);
            assertNotNull("Standing carries a little picture of the character", standing.getCompoundDrawables()[0]);
            assertTrue("Standing is lit while the fit is for Standing", standing.isSelected());

            // 29: Motion
            ui(() -> call("selectStage", 2));
            Emu.sleep(2500);
            shot(out, "2-motion");
            assertFalse("no Set up selection box in Motion", (Boolean) field(stage, "selectionShown"));
            TextView back = textIn(fv, room.getString(com.fadcam.R.string.avatar_back_to_arrange));
            assertNotNull("Back to Arrange is on the stage in Motion", back);
            assertNotNull("Hold this pose is on the stage in Motion", textIn(fv, room.getString(com.fadcam.R.string.avatar_hold_this_pose)));
            ui(() -> ((View) back.getParent()).performClick());
            Emu.sleep(1200);
            assertEquals("Back to Arrange goes back to Arrange", 1, ((Integer) field(room, "stageIndex")).intValue());
        } finally {
            Log.i(Emu.TAG, log.toString());
            try (java.io.FileWriter w = new java.io.FileWriter(new File(out, "arrange-motion.txt"))) {
                w.write(log.toString());
            }
            if (room != null) Emu.ins().runOnMainSync(() -> room.finish());
        }
    }

    private static TextView textIn(View v, String text) {
        if (v instanceof TextView && text.contentEquals(((TextView) v).getText())) return (TextView) v;
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) {
            TextView t = textIn(((ViewGroup) v).getChildAt(i), text);
            if (t != null) return t;
        }
        return null;
    }

    private double num(Object o, String method) throws Exception {
        Method m = o.getClass().getMethod(method);
        return ((Number) m.invoke(o)).doubleValue();
    }

    private String idOf(String role) {
        String[] got = {null};
        ui(() -> {
            try {
                CharacterDoc ch = (CharacterDoc) field(room, "character");
                if (ch != null) ch.walk((n, depth, p) -> {
                    if (got[0] == null && role.equals(n.role)) got[0] = n.id;
                });
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        });
        return got[0];
    }

    private void shot(File out, String name) throws Exception {
        Bitmap s = Emu.screen();
        if (s == null) return;
        Emu.save(s, new File(out, name + ".png"));
        s.recycle();
    }

    private void ui(Runnable r) {
        Emu.ins().runOnMainSync(r);
    }

    private void call(String method, Object... args) {
        try {
            for (Method m : AvatarRoomActivity.class.getDeclaredMethods()) {
                if (m.getName().equals(method) && m.getParameterTypes().length == args.length) {
                    m.setAccessible(true);
                    m.invoke(room, args);
                    return;
                }
            }
            throw new AssertionError("no method " + method);
        } catch (ReflectiveOperationException e) {
            throw new RuntimeException(e);
        }
    }

    private static Object field(Object o, String name) throws Exception {
        Field f = o.getClass().getDeclaredField(name);
        f.setAccessible(true);
        return f.get(o);
    }
}
