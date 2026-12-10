package cc.joycreator.avatar.emu;

import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.graphics.Rect;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.lang.reflect.Field;
import java.util.List;
import java.util.Map;

import cc.joycreator.avatar.AvatarRoomActivity;
import cc.joycreator.avatar.face.FaceMaskRoom;
import cc.joycreator.avatar.face.MaskModel;
import cc.joycreator.avatar.face.MaskPoses;
import cc.joycreator.avatar.file.CharacterDoc;
import cc.joycreator.avatar.solve.MaskBend;
import cc.joycreator.avatar.ui.RoomEdit;
import cc.joycreator.avatar.ui.StageView;

/**
 * FACE-2 in the REAL room by real taps: Topps in Set up, his head in hand, Put a face mask on (20 points guessed on every drawing),
 * a big handle dragged (yours, one undo step), Hidden here, another drawing from the strip, Undo, Take the mask off and its Undo.
 * FACE2-c: Rename a point, Adjust a drawing's turn, the Poses panel (Open, pose a mouth end by a drag, Clear here, Add your own,
 * Remove). A screenshot at each step for the run's artifact. Moving it with your face (Test, Make the face) needs the camera:
 * that stays on the Note 9.
 * Reads the room's fields by name (as AvatarFaceReplayTest does): no test hooks in the room.
 */
@RunWith(AndroidJUnit4.class)
public class AvatarFaceMaskTest {
    private final StringBuilder log = new StringBuilder();
    private int fails;

    @Test
    public void theFaceMaskIsMadeOnToppsByRealTaps() throws Exception {
        File out = Emu.dir("facemask");
        try (ActivityScenario<AvatarRoomActivity> sc = ActivityScenario.launch(AvatarRoomActivity.class)) {
            Emu.sleep(4000);
            AvatarRoomActivity a = Emu.resumed(AvatarRoomActivity.class, 60_000);
            TextView[] tabs = (TextView[]) field(a, "stageTabs");
            Emu.tap(tabs[0]);                                            // Set up
            Emu.sleep(1500);
            CharacterDoc doc = (CharacterDoc) field(a, "character");
            JSONObject set0 = MaskBend.headSet(doc.json.optJSONObject("root"));
            assertNotNull("Topps has a turning head", set0);
            String headId = null;
            for (CharacterDoc.Node k : nodes(doc)) if ("head".equals(k.role)) { headId = k.id; break; }
            assertNotNull("Topps has a head", headId);
            final String hid = headId;
            Emu.ins().runOnMainSync(() -> a.inHand(hid));
            Emu.sleep(1000);
            shot(out, "01-head-card");

            // Put a face mask on
            boolean had = MaskModel.has(set0);
            tapText(a, a.getString(had ? R.string.face_mask : R.string.face_mask_put_on));
            Emu.sleep(2000);
            FaceMaskRoom fm = (FaceMaskRoom) field(a, "faceMask");
            JSONObject set = head(a);
            int pts = set.optJSONObject("marks").optJSONObject("").optJSONArray("pts").length();
            check(fm.isOpen() && MaskModel.has(set) && pts >= 20, "Put a face mask on: the head wears the mask (" + pts + " points) and the screen is open");
            check(set.optJSONObject("face").optJSONObject("fit").length() == MaskModel.angles(set).size(),
                    "...every drawing of the head has its fitted turn (face.fit, what the face reads live)");
            if (!had) check(a.getString(R.string.avatar_step_mask_on).equals(undoName(a)), "...as one undo step (\"" + undoName(a) + "\")");
            StageView sv = (StageView) field(a, "stage");
            check(field(sv, "marks") == fm.layer() && fm.layer().dots().size() > 0, "...the mask has the stage (" + fm.layer().dots().size() + " handles drawn)");
            check(find(a, a.getString(R.string.face_mask_snap)) != null && find(a, a.getString(R.string.face_mask_take_off)) != null,
                    "...the card shows Snap to parts and Take the mask off");
            shot(out, "02-mask-on");

            // drag the nose handle (a big one) a little: yours there, one step
            int snout = -1;
            List<StageView.Dot> dots = fm.layer().dots();
            StageView.Dot nose = null;
            for (StageView.Dot d : dots) {
                int i = (Integer) d.tag;
                if ("snout".equals(set.optJSONObject("marks").optJSONObject("").optJSONArray("pts").optJSONObject(i).optString("key"))) { nose = d; snout = i; }
            }
            assertNotNull("the nose handle is on the stage", nose);
            float[] s0 = toScreen(sv, nose.x, nose.y);
            Emu.drag(s0[0], s0[1], s0[0] + 30, s0[1] + 10, 500, 200);
            Emu.sleep(1800);
            set = head(a);
            String angle = fm.maskAngle();
            check(MaskModel.isMine(set, angle, snout), "a big handle dragged by a real finger is yours on that drawing");
            check(a.getString(R.string.avatar_step_mask_place).equals(undoName(a)), "...one undo step (\"" + undoName(a) + "\")");
            shot(out, "03-nose-placed");

            // Hidden here (the dragged point is the picked one)
            tapText(a, a.getString(R.string.face_mask_hidden));
            Emu.sleep(1500);
            set = head(a);
            JSONObject hidOn = set.optJSONObject("face").optJSONObject("hid").optJSONObject(angle);
            check(hidOn != null && "behind".equals(hidOn.optString(String.valueOf(snout))), "Hidden here is kept on this drawing");

            // Undo: back to shown
            Emu.tap((View) field(a, "undoButton"));
            Emu.sleep(1500);
            set = head(a);
            JSONObject hidAfter = set.optJSONObject("face").optJSONObject("hid").optJSONObject(angle);
            check(hidAfter == null || !hidAfter.has(String.valueOf(snout)), "one Undo takes Hidden away again");

            // FACE2-c: rename the picked point (the room's name box), then Adjust this drawing's turn
            if (fm.maskSel() != snout) { final StageView.Dot nd = nose; Emu.ins().runOnMainSync(() -> fm.layer().picked(nd)); Emu.sleep(800); }
            tapDesc(a, a.getString(R.string.face_mask_hover_rename));
            Emu.sleep(1200);
            Emu.ins().sendStringSync("Snout tip");
            Emu.sleep(400);
            Emu.tapText("=" + a.getString(android.R.string.ok), 5000);
            Emu.sleep(1500);
            set = head(a);
            check("Snout tip".equals(set.optJSONObject("marks").optJSONObject("").optJSONArray("pts").optJSONObject(snout).optString("name"))
                    && a.getString(R.string.avatar_step_mask_rename).equals(undoName(a)), "Rename: the picked point takes the typed name, one undo step");
            tapDesc(a, a.getString(R.string.face_mask_hover_adjust));
            Emu.sleep(1200);
            View across = findStarts(a, a.getString(R.string.face_mask_across) + "  ");
            assertNotNull("Adjust shows the Across slider", across);
            View bar = ((ViewGroup) across.getParent()).getChildAt(1);
            Emu.ins().runOnMainSync(() -> bar.requestRectangleOnScreen(new Rect(0, 0, bar.getWidth(), bar.getHeight()), true));
            Emu.sleep(400);
            int[] bat = new int[2];
            Emu.ins().runOnMainSync(() -> bar.getLocationOnScreen(bat));
            float by = bat[1] + bar.getHeight() / 2f;
            Emu.drag(bat[0] + bar.getWidth() * 0.5f, by, bat[0] + bar.getWidth() * 0.8f, by, 500, 100);
            Emu.sleep(1500);
            set = head(a);
            JSONObject said = set.optJSONObject("face").optJSONObject("turn");
            check(said != null && said.has(angle) && a.getString(R.string.avatar_step_mask_turn).equals(undoName(a)),
                    "Adjust: sliding Across says this drawing's real turn (" + (said == null ? null : said.opt(angle)) + "), one undo step");
            tapDesc(a, a.getString(R.string.face_mask_hover_worked));
            Emu.sleep(1500);
            check(!head(a).optJSONObject("face").optJSONObject("turn").has(angle), "Use the worked-out turn: works it out from the points again");
            shot(out, "03b-adjusted");

            // FACE2-c: the Poses panel by real taps: the usual five, Open Smile, pose a mouth end, Clear here, Add your own, Remove
            tapDesc(a, a.getString(R.string.face_mask_hover_tab_poses));
            Emu.sleep(1800);
            set = head(a);
            check(fm.maskPoses() && MaskPoses.list(set).length() >= 5 && MaskPoses.get(set, "smile") != null, "Poses: the tab opens with the usual five");
            String smile = MaskPoses.get(set, "smile").optString("name");
            tapText(a, a.getString(R.string.face_poses_open, smile));
            Emu.sleep(1800);
            check("smile".equals(fm.maskPoseOpen()) && fm.stillLanes() != null && find(a, a.getString(R.string.face_poses_capture)) != null,
                    "Open " + smile + ": its panel (Make the face, Pose him) and the head shows it at See it at");
            shot(out, "06-pose-open");
            StageView.Dot mouth = null;
            int mi = -1;
            JSONArray mp = set.optJSONObject("marks").optJSONObject("").optJSONArray("pts");
            for (StageView.Dot d : fm.layer().dots()) {
                int i = (Integer) d.tag;
                if ("mouthL".equals(mp.optJSONObject(i).optString("key"))) { mouth = d; mi = i; }
            }
            assertNotNull("the mouth end shows while posing", mouth);
            float[] m0 = toScreen(sv, mouth.x, mouth.y);
            Emu.drag(m0[0], m0[1], m0[0] + 14, m0[1] - 18, 500, 200);
            Emu.sleep(1800);
            set = head(a);
            String pa = fm.maskAngle();
            check("you".equals(MaskPoses.statusOn(set, "smile", pa)) && MaskPoses.offsetOf(set, "smile", pa, String.valueOf(mp.optJSONObject(mi).optInt("n"))) != null
                    && a.getString(R.string.avatar_step_mask_pose_move).equals(undoName(a)), "Pose him: a dragged mouth end is the pose's move on this drawing, one undo step");
            shot(out, "07-posed");
            tapText(a, a.getString(R.string.face_poses_clear));
            Emu.sleep(1500);
            check(!"you".equals(MaskPoses.statusOn(head(a), "smile", pa)) && a.getString(R.string.avatar_step_mask_pose_clear).equals(undoName(a)),
                    "Clear here: the pose comes off this drawing, one undo step");
            tapText(a, a.getString(R.string.face_poses_all));
            Emu.sleep(1500);
            int n0 = MaskPoses.list(head(a)).length();
            tapText(a, a.getString(R.string.face_poses_add));
            Emu.sleep(1800);
            check(MaskPoses.list(head(a)).length() == n0 + 1 && fm.maskPoseOpen() != null && !usual(fm.maskPoseOpen())
                    && a.getString(R.string.avatar_step_mask_pose_add).equals(undoName(a)), "Add your own: a new pose, opened, one undo step");
            tapText(a, a.getString(R.string.face_poses_remove));
            Emu.sleep(1800);
            check(MaskPoses.list(head(a)).length() == n0 && fm.maskPoseOpen() == null, "Remove this pose: gone, back to the list");
            tapDesc(a, a.getString(R.string.face_mask_hover_tab_mask));
            Emu.sleep(1500);
            check(!fm.maskPoses() && fm.stillLanes() == null, "Mask: back to placing the mask (the head holds still again)");

            // another drawing from the strip
            List<JSONObject> kids = MaskModel.angles(set);
            if (kids.size() > 1) {
                JSONObject other = null;
                for (JSONObject k : kids) if (!k.optString("id").equals(angle)) { other = k; break; }
                String nm = other.optString("name", "").isEmpty() ? other.optString("id") : other.optString("name");
                View chip = findStarts(a, nm + " · ");
                if (chip == null) chip = findStarts(a, nm);
                assertNotNull("the strip shows " + nm, chip);
                tapInSight(chip);
                Emu.sleep(1800);
                @SuppressWarnings("unchecked") Map<String, String> forced = (Map<String, String>) field(a, "forced");
                check(other.optString("id").equals(fm.maskAngle()) && other.optString("id").equals(forced.get(set.optString("id"))),
                        "a drawing picked in the strip is shown and placed on (" + nm + ")");
                shot(out, "04-other-drawing");
            }

            // Take the mask off, then Undo brings it back
            tapText(a, a.getString(R.string.face_mask_take_off));
            Emu.sleep(1800);
            check(!MaskModel.has(head(a)) && !fm.isOpen(), "Take the mask off: the mask and its screen go");
            shot(out, "05-mask-off");
            Emu.tap((View) field(a, "undoButton"));
            Emu.sleep(1800);
            check(MaskModel.has(head(a)), "one Undo puts it back");
            assertTrue("the room is still open", !a.isFinishing());
        } finally {
            Log.i(Emu.TAG, "face mask\n" + log);
        }
        assertTrue("checks failed:\n" + log, fails == 0);
    }

    private void check(boolean ok, String what) {
        if (!ok) fails++;
        log.append(ok ? "PASS  " : "FAIL  ").append(what).append('\n');
    }

    private static JSONObject head(AvatarRoomActivity a) throws Exception {
        return MaskBend.headSet(((CharacterDoc) field(a, "character")).json.optJSONObject("root"));
    }

    private static String undoName(AvatarRoomActivity a) throws Exception {
        RoomEdit ed = (RoomEdit) field(a, "edit");
        String[] top = new String[1];
        Emu.ins().runOnMainSync(() -> top[0] = ed.undoName());
        return top[0];
    }

    private static float[] toScreen(StageView sv, float cx, float cy) {
        int[] at = new int[2];
        float[] vw = new float[3];
        Emu.ins().runOnMainSync(() -> { sv.getLocationOnScreen(at); vw[0] = sv.viewScale(); vw[1] = sv.viewX(); vw[2] = sv.viewY(); });
        return new float[]{at[0] + vw[1] + cx * vw[0], at[1] + vw[2] + cy * vw[0]};
    }

    private static void shot(File out, String name) {
        try { Emu.save(Emu.screen(), new File(out, name + ".png")); } catch (Exception e) { Log.w(Emu.TAG, "no screenshot " + name, e); }
    }

    private static java.util.List<CharacterDoc.Node> nodes(CharacterDoc d) {
        java.util.List<CharacterDoc.Node> out = new java.util.ArrayList<>();
        d.walk((n, depth, parent) -> out.add(n));
        return out;
    }

    private static View find(AvatarRoomActivity a, String txt) {
        View[] hit = new View[1];
        Emu.ins().runOnMainSync(() -> hit[0] = find(a.getWindow().getDecorView(), txt, false));
        return hit[0];
    }

    private static View findStarts(AvatarRoomActivity a, String txt) {
        View[] hit = new View[1];
        Emu.ins().runOnMainSync(() -> hit[0] = find(a.getWindow().getDecorView(), txt, true));
        return hit[0];
    }

    private static View find(View v, String txt, boolean starts) {
        if (v instanceof TextView && v.isShown()) {
            String t = ((TextView) v).getText().toString();
            if (starts ? t.startsWith(txt) : t.equals(txt)) return v;
        }
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) {
            View r = find(((ViewGroup) v).getChildAt(i), txt, starts);
            if (r != null) return r;
        }
        return null;
    }

    /** The usual five poses (only your own can be removed). */
    private static boolean usual(String id) {
        for (String[] d : MaskPoses.DEFAULTS) if (d[0].equals(id)) return true;
        return false;
    }

    /** The chip whose hover label is {@code hover} (words such as Rename or Mask are on other cards too). */
    private static void tapDesc(AvatarRoomActivity a, String hover) {
        View[] hit = new View[1];
        Emu.ins().runOnMainSync(() -> hit[0] = findDesc(a.getWindow().getDecorView(), hover));
        assertNotNull("no chip on screen has the hover label \"" + hover + "\"", hit[0]);
        tapInSight(hit[0]);
    }

    private static View findDesc(View v, String hover) {
        if (v.isShown() && v.getContentDescription() != null && hover.contentEquals(v.getContentDescription())) return v;
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) {
            View r = findDesc(((ViewGroup) v).getChildAt(i), hover);
            if (r != null) return r;
        }
        return null;
    }

    private static void tapText(AvatarRoomActivity a, String txt) {
        View v = find(a, txt);
        assertNotNull("nothing on screen says \"" + txt + "\"", v);
        tapInSight(v);
    }

    private static void tapInSight(View v) {
        Emu.ins().runOnMainSync(() -> v.requestRectangleOnScreen(new Rect(0, 0, v.getWidth(), v.getHeight()), true));
        Emu.sleep(300);
        Emu.tap(v);
    }

    private static Object field(Object o, String name) throws Exception {
        for (Class<?> c = o.getClass(); c != null; c = c.getSuperclass()) {
            try {
                Field f = c.getDeclaredField(name);
                f.setAccessible(true);
                return f.get(o);
            } catch (NoSuchFieldException ignored) {
            }
        }
        throw new NoSuchFieldException(name);
    }
}
