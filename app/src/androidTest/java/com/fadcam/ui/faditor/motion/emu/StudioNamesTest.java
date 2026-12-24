package com.fadcam.ui.faditor.motion.emu;

import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.activity;
import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.field;
import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.invoke;
import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.onMain;
import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.open;
import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.timeline;

import static org.junit.Assert.assertTrue;

import android.content.pm.ActivityInfo;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.net.Uri;
import android.os.Bundle;
import android.view.accessibility.AccessibilityNodeInfo;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.ui.faditor.FaditorEditorActivity;
import com.fadcam.ui.faditor.links.LinkProps;
import com.fadcam.ui.faditor.links.ObjectLinks;
import com.fadcam.ui.faditor.links.PinNames;
import com.fadcam.ui.faditor.links.StudioLinks;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.LinkPose;
import com.fadcam.ui.faditor.model.MeshPinLink;
import com.fadcam.ui.faditor.model.SpaceLink;
import com.fadcam.ui.faditor.model.TextOverlayItem;
import com.fadcam.ui.faditor.model.Timeline;
import com.fadcam.ui.faditor.project.ProjectStorage;
import com.fadcam.ui.faditor.puppet.PuppetPin;
import com.fadcam.ui.faditor.puppet.PuppetRig;
import com.fadcam.ui.faditor.puppet.PuppetSubjects;
import com.fadcam.ui.faditor.timeline.EditorTimelineView;
import com.fadcam.ui.faditor.transform.TransformOverlayView;
import com.fadcam.ui.faditor.transform.mesh.MeshWarpSpec;
import com.fadcam.ui.faditor.undo.UndoManager;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * NAME-2: Link asks what to follow and offers a list of names; a pin is named from that list; "Hat follows Bob, waving
 * hand" is one Undo and moves nothing; the pin taken away lets the hat go where it is; a loop is told, not offered.
 */
@RunWith(AndroidJUnit4.class)
public final class StudioNamesTest {
    private FaditorEditorActivity a;
    private FaditorProject p;
    private EditorTimelineView t;
    private int shots;
    private String bobId, hatId, hat2Id, titleId;
    private final List<String> wrong = new ArrayList<>();

    @Test public void linkByName() throws Exception {
        project();
        try (ActivityScenario<FaditorEditorActivity> sc = open(p)) {
            a = activity(sc);
            onMain(() -> a.setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT));
            Thread.sleep(5000);
            t = (EditorTimelineView) field(a, "editorTimeline");
            onMain(() -> invoke(a, "seekMarkerPosition", new Class<?>[]{long.class}, 1000L));
            Thread.sleep(700);
            float[] was = at();
            int steps = undos();

            arm(hatId);
            shot("asks");
            check("Link asks with a bar", bar() != null, "none");
            press(a.getString(R.string.links_pick_bar_list_desc), 0);
            Thread.sleep(1500);
            shot("list");
            check("two hats are told apart", there("Hat (2)"), "no Hat (2)");
            check("a pin has its name", there("Bob, L.Hand"), "no Bob, L.Hand");

            press(a.getString(R.string.links_rename_pin), 1);       // Bob's second pin
            Thread.sleep(900);
            type("waving hand");
            Thread.sleep(400);
            shot("naming");
            press(a.getString(R.string.studio_ui_rename), 0);
            Thread.sleep(1200);
            shot("named");
            check("the pin is named", "waving hand".equals(PinNames.of(item(bobId), 1)), PinNames.of(item(bobId), 1));
            check("naming is one step", undos() == steps + 1, undos() + " steps");

            press("Bob, waving hand", 0);
            Thread.sleep(1200);
            shot("what-it-copies");
            press(a.getString(R.string.link_details_ok), 0);
            Thread.sleep(1200);
            shot("linked");
            String to = item(hatId).getSpaceLink() == null ? null : item(hatId).getSpaceLink().parentId;
            check("the hat follows the hand", (bobId + "#pin1").equals(to), to);
            check("nothing moved", same(was, at()), "moved");
            check("linking is one step", undos() == steps + 2, undos() + " steps");
            check("the bar is gone", bar() == null, "still there");

            // The pin goes: the hat stays where it is, and one Undo brings both back.
            onMain(() -> {
                put("puppetItem", PuppetSubjects.of(item(bobId)));
                invoke(a, "puppetDeletePin", new Class<?>[]{int.class}, 1);
            });
            Thread.sleep(1200);
            check("the pin gone, the hat is free", item(hatId).getSpaceLink() == null, "still linked");
            check("and where it was", same(was, at()), "moved");
            undo();
            check("one Undo brings pin and link back", item(hatId).getSpaceLink() != null
                    && "waving hand".equals(PinNames.of(item(bobId), 1)) && undos() == steps + 2, undos() + " steps");
            check("and nothing moved", same(was, at()), "moved");

            resetBend("a title", titleId);
            resetBend("a picture", hat2Id);

            // A loop says so.
            arm(bobId);
            press(a.getString(R.string.links_pick_bar_list_desc), 0);
            Thread.sleep(1500);
            shot("loop");
            check("a loop is told", there(a.getString(R.string.links_list_loop, "Bob")), "not told");
            back();
            Thread.sleep(700);
            back();
            Thread.sleep(700);
            check("Back means never mind", bar() == null && !a.isFinishing(), "still asking");

            onMain(() -> a.setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE));
            Thread.sleep(4000);
            sc.onActivity(x -> a = x);
            t = (EditorTimelineView) field(a, "editorTimeline");
            arm(hatId);
            shot("asks-sideways");
            press(a.getString(R.string.links_pick_bar_list_desc), 0);
            Thread.sleep(1500);
            shot("list-sideways");
            back();
            Thread.sleep(700);
            back();
            onMain(() -> a.setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT));
            Thread.sleep(3000);
            sc.onActivity(x -> a = x);

            // What Joybot does: on a copy of the project, by the words.
            onMain(() -> invoke(a, "scheduleAutoSave", new Class<?>[0]));
            Thread.sleep(5000);
            FaditorProject copy = new ProjectStorage(a).load(p.getId());
            StudioLinks links = StudioLinks.of(a, copy);
            check("the saved name is found by words", links.find("Bob's waving hand").size() == 1
                    && links.find("Bob's waving hand").get(0).id.equals(bobId + "#pin1"), links.find("Bob's waving hand").size() + " found");
            StudioLinks.Done done = links.unlink(hatId);
            check("let go says what", done.ok && "Hat (1) let go of Bob, waving hand".equals(done.undo), done.said);
            done = links.link(hatId, links.find("Bob").get(0).id);
            check("follow says what", done.ok && "Hat (1) follows Bob".equals(done.undo), done.said);
        }
        assertTrue("names: " + wrong, wrong.isEmpty());
    }

    /** "Reset" on something bent by hand: what follows a point of the bend stays put, and one Undo brings all of it back. */
    private void resetBend(String what, String ownerId) throws Exception {
        final TextOverlayItem o = item(ownerId), hat = item(hatId);
        final Object pose = hat.snapshotPose();
        final SpaceLink link = hat.getSpaceLink();
        onMain(() -> {
            MeshWarpSpec bend = MeshWarpSpec.lattice(2);
            bend.handles()[0] = 0.4f;
            bend.handles()[1] = 0.3f;
            o.setMesh(bend);
            LinkPose point = timeline(a).pinPoseById(ownerId + MeshPinLink.MARK + 0, 0.5625f);
            ObjectLinks.link(timeline(a), hat, point, new LinkProps(), 1000, 0.5625f);
            invoke(a, "afterLinkChange", new Class<?>[0]);
            t.selectLayerItemById(ownerId);
        });
        Thread.sleep(1200);
        float[] was = at();
        int steps = undos();
        onMain(() -> {
            TransformOverlayView.Host h = ((TransformOverlayView) field(a, "transformOverlay")).host();
            h.beginGesture();
            h.resetObjectGeometry();
            h.commitGesture("Reset");
        });
        Thread.sleep(900);
        check("reset takes the bend off " + what, o.getMesh() == null, "still bent");
        check("the hat stays where it was, " + what, hat.getSpaceLink() == null && same(was, at()), java.util.Arrays.toString(at()));
        check("one step, " + what, undos() == steps + 1, undos() + " steps");
        undo();
        check("Undo brings back bend and link, " + what, o.getMesh() != null && hat.getSpaceLink() != null
                && hat.getSpaceLink().parentRef != null && same(was, at()), java.util.Arrays.toString(at()));
        onMain(() -> {
            o.setMesh(null);
            hat.restorePose(pose);
            hat.setSpaceLink(link);
            invoke(a, "afterLinkChange", new Class<?>[0]);
        });
    }

    private void arm(String id) throws Exception {
        onMain(() -> t.selectLayerItemById(id));
        Thread.sleep(900);
        onMain(() -> a.findViewById(R.id.btn_link_tool).performClick());
        Thread.sleep(1200);
    }

    private TextOverlayItem item(String id) {
        for (TextOverlayItem o : timeline(a).getTextOverlays()) if (o.getId().equals(id)) return o;
        throw new AssertionError("gone: " + id);
    }

    private float[] at() {
        TextOverlayItem h = item(hatId);
        return new float[]{h.animatedCenterX(1000), h.animatedCenterY(1000), h.animatedSizeFraction(1000), h.animatedRotation(1000)};
    }

    private static boolean same(float[] x, float[] y) {
        for (int i = 0; i < x.length; i++) if (Math.abs(x[i] - y[i]) > 2e-3f) return false;
        return true;
    }

    private int undos() { return ((UndoManager) field(a, "undoManager")).getUndoCount(); }

    private void undo() throws Exception {
        onMain(() -> invoke(a, "performUndo", new Class<?>[0]));
        Thread.sleep(1200);
    }

    private Object bar() {
        try {
            Field f = FaditorEditorActivity.class.getDeclaredField("linkPickBar");
            f.setAccessible(true);
            return f.get(a);
        } catch (ReflectiveOperationException e) { throw new AssertionError(e); }
    }

    private void put(String name, Object v) {
        try {
            Field f = FaditorEditorActivity.class.getDeclaredField(name);
            f.setAccessible(true);
            f.set(a, v);
        } catch (ReflectiveOperationException e) { throw new AssertionError(e); }
    }

    private void check(String what, boolean ok, String got) {
        MotionEmu.log((ok ? "PASS  " : "FAIL  ") + what + (ok ? "" : ": " + got));
        if (!ok) wrong.add(what + ": " + got);
    }

    private void back() {
        MotionEmu.ins().getUiAutomation().performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK);
    }

    private static List<AccessibilityNodeInfo> named(String words) {
        List<AccessibilityNodeInfo> out = new ArrayList<>();
        AccessibilityNodeInfo root = MotionEmu.ins().getUiAutomation().getRootInActiveWindow();
        if (root == null) return out;
        for (AccessibilityNodeInfo n : root.findAccessibilityNodeInfosByText(words)) {
            if (words.contentEquals(String.valueOf(n.getText())) || words.contentEquals(String.valueOf(n.getContentDescription()))) out.add(n);
        }
        return out;
    }

    private static boolean there(String words) { return !named(words).isEmpty(); }

    private static void press(String words, int which) {
        int i = 0;
        for (AccessibilityNodeInfo n : named(words)) {
            for (AccessibilityNodeInfo c = n; c != null; c = c.getParent()) {
                if (!c.isClickable()) continue;
                if (i++ == which && c.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return;
                break;
            }
        }
        throw new AssertionError("nothing to press says " + words);
    }

    private static void type(String words) {
        List<AccessibilityNodeInfo> todo = new ArrayList<>();
        todo.add(MotionEmu.ins().getUiAutomation().getRootInActiveWindow());
        while (!todo.isEmpty()) {
            AccessibilityNodeInfo n = todo.remove(0);
            if (n == null) continue;
            if (n.isEditable()) {
                Bundle b = new Bundle();
                b.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, words);
                n.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, b);
                return;
            }
            for (int i = 0; i < n.getChildCount(); i++) todo.add(n.getChild(i));
        }
        throw new AssertionError("nowhere to type");
    }

    private void shot(String what) {
        try {
            StudioSoundOnlyTest.shot(p, String.format(Locale.US, "%02d-%s", ++shots, what));
        } catch (Exception e) { MotionEmu.log("INFO  no picture: " + e); }
    }

    // ── the project ──

    private void project() throws Exception {
        p = new FaditorProject("TEST-names");
        Timeline tl = p.getTimeline();
        Clip film = new Clip(Uri.fromFile(png("ground", 360, 640, (c, q) -> c.drawColor(0xFF31465A))), 3_600_000);
        film.setImageClip(true);
        film.setInPointMs(0);
        film.setOutPointMs(6000);
        tl.addClip(film);
        File bob = png("bob", 400, 500, (c, q) -> {
            q.setColor(0xFFE8B070);
            c.drawCircle(200, 80, 70, q);
            q.setColor(0xFF3C78C8);
            c.drawRoundRect(130, 140, 270, 380, 40, 40, q);
            c.drawRoundRect(20, 160, 200, 210, 24, 24, q);
            c.drawRoundRect(200, 160, 380, 210, 24, 24, q);
            c.drawRect(140, 370, 185, 490, q);
            c.drawRect(215, 370, 260, 490, q);
        });
        File hat = png("hat", 300, 200, (c, q) -> {
            q.setColor(0xFFC83C50);
            c.drawRoundRect(80, 10, 220, 160, 20, 20, q);
            c.drawRoundRect(10, 145, 290, 185, 20, 20, q);
        });
        TextOverlayItem b = picture(tl, bob, "Bob", 0.45f, 0.6f, 0.42f, 0, 5000);
        PuppetRig rig = new PuppetRig();
        rig.addPin(PuppetPin.Type.FREE, 0.5f, 0.12f);
        rig.addPin(PuppetPin.Type.FREE, 0.1f, 0.37f);
        rig.addPin(PuppetPin.Type.FREE, 0.9f, 0.37f);
        b.setPuppet(rig);
        PinNames.set(b, 1, "L.Hand");
        bobId = b.getId();
        hatId = picture(tl, hat, "Hat", 0.2f, 0.45f, 0.12f, 200, 4800).getId();
        hat2Id = picture(tl, hat, "Hat", 0.8f, 0.25f, 0.12f, 400, 4600).getId();
        TextOverlayItem o = new TextOverlayItem("Hello there", 0xFFFFFFFF, 0.5f, 0.12f, 0.08f, 0f);
        o.setTimeRange(600, 3000);
        o.setLayerId("L9");
        titleId = o.getId();
        tl.addTextOverlay(o);
    }

    private static TextOverlayItem picture(Timeline tl, File f, String name, float x, float y, float size, long from, long to) {
        TextOverlayItem o = TextOverlayItem.createImage(Uri.fromFile(f).toString(), x, y, size);
        o.setName(name);
        o.setTimeRange(from, to);
        o.setLayerId("L" + tl.getTextOverlays().size());
        tl.addTextOverlay(o);
        return o;
    }

    private interface Draw { void on(Canvas c, Paint q); }

    private static File png(String name, int w, int h, Draw d) throws Exception {
        File f = new File(MotionEmu.ins().getTargetContext().getCacheDir(), "TEST_names_" + name + ".png");
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        d.on(new Canvas(b), new Paint(Paint.ANTI_ALIAS_FLAG));
        try (FileOutputStream o = new FileOutputStream(f)) { b.compress(Bitmap.CompressFormat.PNG, 100, o); }
        return f;
    }
}
