package cc.joycreator.avatar.emu;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.graphics.Bitmap;
import android.os.SystemClock;
import android.util.Log;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import cc.joycreator.avatar.AvatarRoomActivity;
import cc.joycreator.avatar.scene.SceneGeometry;
import cc.joycreator.avatar.ui.SceneRoom;

/**
 * Walking out of a scene with a finger, and the tabs of those waiting (AVA-1 scenes part 3, item 2; the pilot's al-stage-walk.js).
 * Topps alone in a Meadow scene, in hand in Perform. With real touch events through the input system:
 * <ol>
 *   <li>a finger on his body drags him across the stage: he follows the finger;</li>
 *   <li>the finger held at the right edge of the glass keeps him walking on, past where the finger could take him, out of the picture
 *       and no further than a third of the stage past its side;</li>
 *   <li>with him out of sight a tab waits at that side; a finger on the tab, dragged to the middle, walks him in after the finger;</li>
 *   <li>out again, a tap on the tab brings him to the edge and the tab goes.</li>
 * </ol>
 * Pictures after each step.
 */
@RunWith(AndroidJUnit4.class)
public class AvatarSceneEdgeTest {
    private float dp;

    @Test
    public void aFingerWalksHimOutAndATabBringsHimBack() throws Exception {
        File out = Emu.dir("scene-edge");
        StringBuilder log = new StringBuilder("scene edge\n");
        dp = Emu.ins().getTargetContext().getResources().getDisplayMetrics().density;
        Emu.turn();
        try (ActivityScenario<AvatarRoomActivity> sc = ActivityScenario.launch(AvatarRoomActivity.class)) {
            AvatarRoomActivity[] a = new AvatarRoomActivity[1];
            sc.onActivity(x -> a[0] = x);
            View root = a[0].getWindow().getDecorView();
            look = new LookSweep(dp, root.getWidth());
            View chair = null;
            for (int i = 0; i < 60 && chair == null; i++) {
                chair = byDesc(root, "The director");
                if (chair == null) Emu.sleep(1000);
            }
            assertNotNull("the room is up", chair);
            Emu.closeFirstRunDoor(a[0]);                          // (a cleared app opens with it over the panel)
            SceneRoom room = (SceneRoom) field(a[0], "sceneRoom");
            // a new scene starts with the room's character standing in its middle (audit A item 8, the pilot's scene.create): the room
            // opens the built-in Topps first, so Topps is the one who walks in (nothing of yours is touched), alone on the floor
            Emu.ins().runOnMainSync(() -> a[0].openBuiltIn(cc.joycreator.avatar.file.CharacterAssets.TOPPS));
            Emu.sleep(2500);
            Emu.ins().runOnMainSync(() -> room.create("meadow", "Edge " + System.currentTimeMillis() % 100000));
            Emu.sleep(3000);
            String id = null;
            for (JSONObject it : room.scene().cast()) if ("Topps".equals(it.optString("name"))) id = it.optString("id");   // (walked in by his uid, not as a stock one)
            assertNotNull("Topps is in the scene", id);
            for (int k = 0; k < 15 && !id.equals(room.hand()); k++) Emu.sleep(1000);
            assertEquals("Topps is in hand", id, room.hand());
            Emu.tap(byText(root, "Perform"));
            Emu.sleep(2500);
            View touch = (View) field(room, "touch");
            int[] loc = new int[2];
            Emu.ins().runOnMainSync(() -> touch.getLocationOnScreen(loc));
            int gw = touch.getWidth(), gh = touch.getHeight();
            log.append("glass ").append(gw).append('x').append(gh).append(" at ").append(loc[0]).append(',').append(loc[1]).append(" dp ").append(dp).append('\n');
            double[] v = view(touch);
            assertNotNull("the stage is placed on the glass", v);
            double x0 = stand(room, id), reachRight = SceneGeometry.W * (1 + 1 / 3.0);
            log.append(String.format(Locale.ROOT, "stands at %.0f of the stage; view %.3f px a unit\n", x0, v[0]));
            shot(out, "1-standing");

            // 1. a finger on his body drags him: he comes to the finger
            double[] b = body(room, id, v);
            float sx = loc[0] + (float) b[0], sy = loc[1] + (float) b[1];
            float dx = Math.min(gw * 0.3f, gw - (float) b[0] - 40 * dp);
            long t0 = SystemClock.uptimeMillis();
            Emu.touch(t0, t0, MotionEvent.ACTION_DOWN, sx, sy);
            move(t0, sx, sy, sx + dx, sy, 700);
            hold(t0, sx + dx, sy, 1800);
            double x1 = stand(room, id);
            Emu.touch(t0, SystemClock.uptimeMillis(), MotionEvent.ACTION_UP, sx + dx, sy);
            log.append(String.format(Locale.ROOT, "1: dragged %.0f px = %.0f stage units; he moved %.0f\n", dx, dx / v[0], x1 - x0));
            assertEquals("a finger on his body walks him to the finger", dx / v[0], x1 - x0, Math.max(40, dx / v[0] * 0.25));
            shot(out, "2-dragged");

            // 2. the finger held at the right edge keeps him walking on, out of the picture
            double fingerStage = (gw - 6 * dp - v[1]) / v[0];
            b = body(room, id, v);
            sx = loc[0] + (float) b[0];
            sy = loc[1] + (float) b[1];
            float rim = loc[0] + gw - 6 * dp;
            t0 = SystemClock.uptimeMillis();
            Emu.touch(t0, t0, MotionEvent.ACTION_DOWN, sx, sy);
            move(t0, sx, sy, rim, sy, 800);
            double at1 = Double.NaN;
            int tabs = 0;
            long end = SystemClock.uptimeMillis() + 25000;
            while (SystemClock.uptimeMillis() < end) {
                hold(t0, rim, sy, 1000);
                at1 = stand(room, id);
                tabs = tabCount(room);
                log.append(String.format(Locale.ROOT, "2: held at the edge: at %.0f of the stage (finger at %.0f), tabs %d\n", at1, fingerStage, tabs));
                if (tabs > 0) break;
            }
            hold(t0, rim, sy, 1500);                                       // on, to the limit
            double atEnd = stand(room, id);
            shot(out, "3-out-at-the-edge");
            Emu.touch(t0, SystemClock.uptimeMillis(), MotionEvent.ACTION_UP, rim, sy);
            log.append(String.format(Locale.ROOT, "2: after more time he stands at %.0f (limit %.0f), tabs %d\n", atEnd, reachRight, tabCount(room)));
            assertTrue("held at the edge he walks on past where the finger is (" + at1 + " beyond " + fingerStage + ")", at1 > fingerStage + 100);
            assertTrue("he walked right out of the picture and a tab waits for him (tabs " + tabs + ")", tabs == 1);
            assertTrue("he goes no further than a third of the stage past its side (" + atEnd + ")", atEnd <= reachRight + 30);
            Emu.sleep(800);
            assertEquals("he stays where he was when the finger is lifted", atEnd, stand(room, id), 25);

            // 3. a finger on the tab, dragged to the middle: he walks in after it
            final View tab = tabView(room, id);
            assertNotNull("his tab", tab);
            int[] tl = new int[2];
            Emu.ins().runOnMainSync(() -> tab.getLocationOnScreen(tl));
            float tx = tl[0] + tab.getWidth() / 2f, ty = tl[1] + tab.getHeight() / 2f;
            CharSequence say = tab.getContentDescription();
            log.append("tab says: ").append(say).append('\n');
            assertTrue("the tab has a label", say != null && say.toString().contains("waiting"));
            // the tab shows the character's tiny picture (part previews everywhere), not only his first letter
            double filled = 0;
            for (int i = 0; i < 20 && filled < 0.04; i++) {
                filled = tabPictureFill(tab);
                if (filled < 0.04) Emu.sleep(500);
            }
            log.append(String.format(Locale.ROOT, "tab picture: %.3f of its pixels drawn\n", filled));
            Emu.sleep(300);
            shot(out, "3b-tab-picture");
            tabCrop(out, "3c-tab-closeup", tl[0], tl[1], tab.getWidth(), tab.getHeight());
            assertTrue("the tab shows his picture (" + filled + " of its pixels are drawn)", filled >= 0.04);
            float mid = loc[0] + gw * 0.45f;
            t0 = SystemClock.uptimeMillis();
            Emu.touch(t0, t0, MotionEvent.ACTION_DOWN, tx, ty);
            move(t0, tx, ty, mid, ty, 900);
            hold(t0, mid, ty, 5000);
            double atIn = stand(room, id);
            int tabsDown = tabCount(room);                              // the tab stays under the finger while it drags
            shot(out, "4-walked-in");
            Emu.touch(t0, SystemClock.uptimeMillis(), MotionEvent.ACTION_UP, mid, ty);
            Emu.sleep(800);
            int tabsIn = tabCount(room);
            double midStage = (gw * 0.45 - v[1]) / v[0];
            log.append(String.format(Locale.ROOT, "3: finger at %.0f of the stage, he stands at %.0f, tabs %d\n", midStage, atIn, tabsIn));
            assertEquals("he walked in after the finger", midStage, atIn, 140);
            assertEquals("the tab is gone with him in the picture", 0, tabsIn);

            // 4. out again; a tap on the tab brings him to the edge
            walkOut(room, id, loc, gw, v, log);
            View tabAgain = tabView(room, id);
            assertNotNull("his tab again", tabAgain);
            Emu.tap(tabAgain);
            double atTap = Double.NaN;
            for (int i = 0; i < 20; i++) {
                Emu.sleep(500);
                atTap = stand(room, id);
                if (tabCount(room) == 0) break;
            }
            double edgeStage = (gw - 40 * dp - v[1]) / v[0];
            log.append(String.format(Locale.ROOT, "4: tapped; he stands at %.0f (40 dp inside the edge is %.0f), tabs %d\n", atTap, edgeStage, tabCount(room)));
            shot(out, "5-tapped");
            assertEquals("a tap brings him to the edge", edgeStage, atTap, 150);
            assertEquals("and the tab goes", 0, tabCount(room));
            log.append("look sweep\n").append(look.report().isEmpty() ? "  all on Studio's look\n" : look.report());
            assertEquals("the waiting tabs are not on Studio's look:\n" + look.report(), 0, look.found.size());
        } finally {
            Log.i(Emu.TAG, log.toString());
            try (java.io.FileOutputStream f = new java.io.FileOutputStream(new File(out, "edge.txt"))) {
                f.write(log.toString().getBytes("UTF-8"));
            } catch (java.io.IOException ignored) {
            }
        }
    }

    /** A finger takes his body to the right edge and holds there until a tab waits for him, then lets go. */
    private void walkOut(SceneRoom room, String id, int[] loc, int gw, double[] v, StringBuilder log) throws Exception {
        double[] b = body(room, id, v);
        float sx = loc[0] + (float) b[0], sy = loc[1] + (float) b[1], rim = loc[0] + gw - 6 * dp;
        long t0 = SystemClock.uptimeMillis();
        Emu.touch(t0, t0, MotionEvent.ACTION_DOWN, sx, sy);
        move(t0, sx, sy, rim, sy, 800);
        long end = SystemClock.uptimeMillis() + 25000;
        while (SystemClock.uptimeMillis() < end && tabCount(room) == 0) hold(t0, rim, sy, 500);
        Emu.touch(t0, SystemClock.uptimeMillis(), MotionEvent.ACTION_UP, rim, sy);
        Emu.sleep(800);
        log.append(String.format(Locale.ROOT, "out again: at %.0f, tabs %d\n", stand(room, id), tabCount(room)));
    }

    private static void move(long t0, float x0, float y0, float x1, float y1, long ms) {
        int steps = Math.max(2, (int) (ms / 16));
        for (int i = 1; i <= steps; i++) {
            float k = i / (float) steps;
            SystemClock.sleep(ms / steps);
            Emu.touch(t0, SystemClock.uptimeMillis(), MotionEvent.ACTION_MOVE, x0 + (x1 - x0) * k, y0 + (y1 - y0) * k);
        }
    }

    private static void hold(long t0, float x, float y, long ms) {
        long end = SystemClock.uptimeMillis() + ms;
        while (SystemClock.uptimeMillis() < end) {
            SystemClock.sleep(50);
            Emu.touch(t0, SystemClock.uptimeMillis(), MotionEvent.ACTION_MOVE, x, y);
        }
    }

    /** {pixels per stage unit, x, y of the stage's origin on the glass}. */
    private static double[] view(View touch) throws Exception {
        double[][] v = new double[1][];
        Emu.ins().runOnMainSync(() -> {
            try {
                Field f = touch.getClass().getDeclaredField("v");
                f.setAccessible(true);
                v[0] = (double[]) f.get(touch);
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        });
        return v[0];
    }

    /** Where the middle of his body is on the glass now, px: {x, y}. */
    private static double[] body(SceneRoom room, String id, double[] v) throws Exception {
        double[][] r = new double[1][];
        Emu.ins().runOnMainSync(() -> {
            try {
                Field f = SceneRoom.class.getDeclaredField("boxes"), g = SceneRoom.class.getDeclaredField("standX");
                f.setAccessible(true);
                g.setAccessible(true);
                double[] bx = ((Map<String, double[]>) f.get(room)).get(id);
                Double sx = ((Map<String, Double>) g.get(room)).get(id);
                double place = room.scene().item(id).optDouble("x");
                double sh = sx == null ? 0 : sx - place;
                double[] V = view(room);
                r[0] = new double[]{V[1] + V[0] * ((bx[0] + bx[2]) / 2 + sh), V[2] + V[0] * ((bx[1] + bx[3]) / 2)};
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        });
        return r[0];
    }

    private static double[] view(SceneRoom room) throws Exception {
        Field f = SceneRoom.class.getDeclaredField("touch");
        f.setAccessible(true);
        View t = (View) f.get(room);
        Field vf = t.getClass().getDeclaredField("v");
        vf.setAccessible(true);
        return (double[]) vf.get(t);
    }

    /** Where he stands across the stage as drawn (stage units). */
    private static double stand(SceneRoom room, String id) throws Exception {
        double[] r = new double[1];
        Emu.ins().runOnMainSync(() -> {
            try {
                Field g = SceneRoom.class.getDeclaredField("standX");
                g.setAccessible(true);
                Double sx = ((Map<String, Double>) g.get(room)).get(id);
                r[0] = sx == null ? Double.NaN : sx;
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        });
        return r[0];
    }

    private static int tabCount(SceneRoom room) throws Exception {
        int[] r = new int[1];
        Emu.ins().runOnMainSync(() -> {
            try {
                Field f = SceneRoom.class.getDeclaredField("tabs");
                f.setAccessible(true);
                ViewGroup g = (ViewGroup) f.get(room);
                r[0] = g.getChildCount();
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        });
        return r[0];
    }

    private static View tabView(SceneRoom room, String id) throws Exception {
        View[] r = new View[1];
        Emu.ins().runOnMainSync(() -> {
            try {
                Field f = SceneRoom.class.getDeclaredField("tabs");
                f.setAccessible(true);
                ViewGroup g = (ViewGroup) f.get(room);
                if (g.getChildCount() > 0) r[0] = g.getChildAt(0);
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        });
        return r[0];
    }

    /** The share of the tab's picture (its bitmap) that is not see-through; 0 when it has none yet. */
    private static double tabPictureFill(View tab) throws Exception {
        double[] r = new double[1];
        Emu.ins().runOnMainSync(() -> {
            try {
                Field f = tab.getClass().getDeclaredField("pic");
                f.setAccessible(true);
                Bitmap b = (Bitmap) f.get(tab);
                if (b == null) return;
                int n = 0;
                int[] px = new int[b.getWidth() * b.getHeight()];
                b.getPixels(px, 0, b.getWidth(), 0, 0, b.getWidth(), b.getHeight());
                for (int p : px) if ((p >>> 24) > 128) n++;
                r[0] = n / (double) px.length;
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        });
        return r[0];
    }

    /** The tab and its surroundings from the screen, enlarged, to look at. */
    private static void tabCrop(File out, String name, int x, int y, int w, int h) throws Exception {
        Bitmap s = Emu.screen();
        if (s == null) return;
        int pad = 12;
        int x0 = Math.max(0, x - pad), y0 = Math.max(0, y - pad);
        int cw = Math.min(s.getWidth() - x0, w + 2 * pad), ch = Math.min(s.getHeight() - y0, h + 2 * pad);
        if (cw < 1 || ch < 1) return;
        Bitmap c = Bitmap.createBitmap(s, x0, y0, cw, ch);
        Emu.save(Bitmap.createScaledBitmap(c, cw * 4, ch * 4, true), new File(out, name + ".png"));
    }

    /** Studio's look measured on every picture, the waiting tabs included (scene cards look, 12-05). */
    private LookSweep look;

    private void shot(File out, String name) throws Exception {
        Bitmap pic = Emu.screen();
        if (look != null) Emu.ins().runOnMainSync(() -> look.views(name));
        if (pic != null) Emu.save(pic, new File(out, name + ".png"));
    }

    private static Object field(Object o, String name) throws Exception {
        Field f = o.getClass().getDeclaredField(name);
        f.setAccessible(true);
        Object[] v = new Object[1];
        Emu.ins().runOnMainSync(() -> {
            try {
                v[0] = f.get(o);
            } catch (IllegalAccessException e) {
                throw new RuntimeException(e);
            }
        });
        return v[0];
    }

    private static boolean click(String text) {
        android.view.accessibility.AccessibilityNodeInfo r = Emu.ins().getUiAutomation().getRootInActiveWindow();
        if (r == null) return false;
        List<android.view.accessibility.AccessibilityNodeInfo> l = r.findAccessibilityNodeInfosByText(text);
        android.view.accessibility.AccessibilityNodeInfo n = l == null || l.isEmpty() ? null : l.get(0);
        while (n != null && !n.isClickable()) n = n.getParent();
        return n != null && n.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK);
    }

    private static List<View> all(View v) {
        List<View> l = new ArrayList<>();
        l.add(v);
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) l.addAll(all(((ViewGroup) v).getChildAt(i)));
        return l;
    }

    private static View byDesc(View root, String prefix) {
        for (View v : all(root)) {
            CharSequence d = v.getContentDescription();
            if (d != null && d.toString().startsWith(prefix) && v.isShown()) return v;
        }
        return null;
    }

    private static View byText(View root, String text) {
        for (View v : all(root)) if (v instanceof android.widget.TextView && text.contentEquals(((android.widget.TextView) v).getText()) && v.isShown() && v.isClickable()) return v;
        return null;
    }
}
