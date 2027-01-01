package com.fadcam.ui.faditor.motion.emu;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry;
import androidx.test.runner.lifecycle.Stage;

import com.fadcam.ui.faditor.FaditorEditorActivity;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.sprite.SpriteFrameResolver;
import com.fadcam.ui.faditor.sprite.SpriteOverlayItem;
import com.fadcam.ui.faditor.sprite.SpriteSheet;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

/**
 * STU-shortanim: a four-frame JoyBrush animation (a third of a second) sent to Studio as a new project, through JoyBrush's
 * own door, must arrive as a film one can see play, and that can be made longer.
 */
@RunWith(AndroidJUnit4.class)
public final class StudioShortAnimTest {
    private static final int[] COLOURS = {Color.RED, Color.GREEN, Color.BLUE, Color.YELLOW};

    private String made;

    /** The TEST film goes to the app's Trash: this runs on a real phone too. */
    @org.junit.After public void removeFilm() {
        if (made != null) new com.fadcam.ui.faditor.project.ProjectStorage(MotionEmu.ins().getTargetContext()).delete(made);
    }

    @Test public void aLoopPlaysOnForAWhile() throws Exception {
        arrives("loop", new int[]{0, 1, 2, 3, 0, 1, 2, 3});
    }

    @Test public void aPingPongGoesThereAndBack() throws Exception {
        arrives("pingpong", new int[]{0, 1, 2, 3, 2, 1, 0, 1});
    }

    @Test public void aOnceHoldsItsLastDrawing() throws Exception {
        arrives("once", new int[]{0, 1, 2, 3, 3, 3, 3, 3});
    }

    private void arrives(String type, int[] cells) throws Exception {
        Context app = MotionEmu.ins().getTargetContext();
        File stage = new File(app.getCacheDir(), "jb-board-export-" + UUID.randomUUID());
        assertTrue(stage.mkdirs());
        Bitmap sheet = Bitmap.createBitmap(4 * 320, 320, Bitmap.Config.ARGB_8888);
        Paint paint = new Paint();
        for (int i = 0; i < 4; i++) {
            paint.setColor(COLOURS[i]);
            new Canvas(sheet).drawRect(i * 320, 0, (i + 1) * 320, 320, paint);
        }
        try (FileOutputStream out = new FileOutputStream(new File(stage, "TEST.png"))) {
            sheet.compress(Bitmap.CompressFormat.PNG, 100, out);
        }
        SpriteSheet side = SpriteSheet.create("TEST short " + type, "");
        side.setGrid(4, 1);
        side.setFps(12f);
        SpriteSheet.Preset clip = new SpriteSheet.Preset("clip", "Animation");
        clip.type = type;
        clip.fps = 12f;
        for (int i = 0; i < 4; i++) clip.frames.add(i);
        side.getPresets().add(clip);
        try (FileOutputStream out = new FileOutputStream(new File(stage, "TEST.sprite.json"))) {
            out.write(side.toJson().toString().getBytes(StandardCharsets.UTF_8));
        }
        app.startActivity(new Intent().setClassName(app, "com.fadcam.ui.faditor.sprite.JoyBrushBoardImportActivity")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                .putExtra("joybrush_board_bundle", stage.getPath()).putExtra("joybrush_board_studio", true));
        FaditorEditorActivity made = null;
        for (int i = 0; i < 100 && made == null; i++) {
            Thread.sleep(300);
            press("New project");   // asked when the phone has projects already
            made = editor();
        }
        assertNotNull("Studio opens", made);
        try {
            // The first drawing shows by itself (the first editor of a fresh process is slow on the emulator).
            long from = System.currentTimeMillis();
            while (shown(made) != Color.RED && System.currentTimeMillis() - from < 20_000) Thread.sleep(300);
            MotionEmu.log("SHORTANIM " + type + ": first drawing seen after " + (System.currentTimeMillis() - from) + " ms");
            Field f = FaditorEditorActivity.class.getDeclaredField("project");
            f.setAccessible(true);
            FaditorProject p = (FaditorProject) f.get(made);
            this.made = p.getId();
            MotionEmu.save(MotionEmu.ins().getUiAutomation().takeScreenshot(), new File(MotionEmu.dir("short-anim"), type + ".png"));
            // The live preview takes the picture over about now: the drawing stays through that and after it.
            int black = 0;
            for (int i = 0; i < 20; i++) {
                int c = shown(made);
                if (c != Color.RED) black++;
                MotionEmu.log("SHORTANIM " + type + " +" + (System.currentTimeMillis() - from) + " ms: " + Integer.toHexString(c) + " " + chain(made));
                Thread.sleep(150);
            }
            assertEquals("the first drawing stays on the screen", 0, black);
            long film = p.getTimeline().getTotalDurationMs();
            SpriteOverlayItem item = p.getTimeline().getSpriteOverlays().get(0);
            MotionEmu.log("SHORTANIM " + type + ": film " + film + " ms, drawing to " + item.getEndMs() + " ms, " + item.getEndBehavior());
            assertTrue("long enough to see: " + film + " ms", film >= 3000 && film < 4000);
            assertEquals("the drawing is there to the end", film, item.getEndMs());
            for (int i = 0; i < cells.length; i++) {
                assertEquals("drawing at step " + i, cells[i],
                        SpriteFrameResolver.resolveCellAt(p.getSpriteSheets().get(0), item, Math.round((i + 0.5) * 1000 / 12)));
            }
            View play = made.findViewById(com.fadcam.R.id.btn_play_pause);
            MotionEmu.ins().runOnMainSync(play::performClick);
            java.util.Set<Integer> seen = new java.util.HashSet<>();
            for (int i = 0; i < 25; i++) seen.add(shown(made));
            MotionEmu.log("SHORTANIM " + type + ": " + seen.size() + " colours seen while it plays");
            assertTrue("it moves: " + seen.size() + " colours seen", seen.size() >= 2);
            Clip under = new Clip(p.getTimeline().getClip(0));
            under.setOutPointMs(20_000);
            assertEquals("the film can be made longer", 20_000, under.getOutPointMs());
        } finally {
            MotionEmu.ins().runOnMainSync(made::finish);
            Thread.sleep(1500);
        }
    }

    /** The colour in the middle of the preview, one of the four drawings' or black. */
    private static int shown(FaditorEditorActivity a) {
        int[] at = new int[2];
        View v = a.findViewById(com.fadcam.R.id.player_container);
        MotionEmu.ins().runOnMainSync(() -> v.getLocationOnScreen(at));
        Bitmap b = MotionEmu.ins().getUiAutomation().takeScreenshot();
        int c = b.getPixel(at[0] + v.getWidth() / 2, at[1] + v.getHeight() / 2);
        b.recycle();
        return Color.rgb(Color.red(c) > 127 ? 255 : 0, Color.green(c) > 127 ? 255 : 0, Color.blue(c) > 127 ? 255 : 0);
    }

    /** What the live preview is drawing, for the log. */
    private static String chain(FaditorEditorActivity a) {
        try {
            Object live = get(a, "fxLivePreview"), view = live == null ? null : get(live, "view");
            if (view == null) return "no live preview";
            Object plan = get(get(view, "scene"), "plan");
            Object rungs = plan == null ? null : get(plan, "rungs");
            return "routed=" + get(live, "routed") + " visible=" + (((View) view).getVisibility() == View.VISIBLE)
                    + " frames=" + get(view, "pilotFrameCount") + " size=" + get(view, "videoW") + "x" + get(view, "videoH")
                    + " rungs=" + (rungs == null ? "none" : ((List<?>) rungs).size()) + " degraded=" + get(view, "degraded")
                    + " alpha=" + get(view, "pictureAlpha");
        } catch (ReflectiveOperationException e) {
            return e.toString();
        }
    }

    private static Object get(Object o, String name) throws ReflectiveOperationException {
        Field f = o.getClass().getDeclaredField(name);
        f.setAccessible(true);
        return f.get(o);
    }

    private static void press(String text) {
        AccessibilityNodeInfo root = MotionEmu.ins().getUiAutomation().getRootInActiveWindow();
        if (root == null) return;
        List<AccessibilityNodeInfo> found = root.findAccessibilityNodeInfosByText(text);
        for (AccessibilityNodeInfo n : found) {
            if (n.getText() == null || !text.contentEquals(n.getText())) continue;
            while (n != null && !n.isClickable()) n = n.getParent();
            if (n != null && n.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return;
        }
    }

    private static FaditorEditorActivity editor() {
        AtomicReference<FaditorEditorActivity> r = new AtomicReference<>();
        MotionEmu.ins().runOnMainSync(() -> {
            for (Activity a : ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED)) {
                if (a instanceof FaditorEditorActivity) r.set((FaditorEditorActivity) a);
            }
        });
        return r.get();
    }
}
