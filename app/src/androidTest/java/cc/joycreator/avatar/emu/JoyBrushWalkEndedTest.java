package cc.joycreator.avatar.emu;

import android.app.Activity;
import android.app.UiAutomation;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;

import cc.joycreator.joybrush.android.JoyBrushActivity;

/**
 * Work that is not finished when something else happens: the phone turned between two strokes, Home pressed right after a stroke, Android
 * ending the screen with a piece still selected and moved. Nothing painted is gone, and the file is the canvas.
 */
@RunWith(AndroidJUnit4.class)
public class JoyBrushWalkEndedTest extends JoyBrushWalkHand {
    private static final double[] ROSY = {.5, .35}, GREEN = {.5, .5}, BLUE = {.5, .65};

    @After
    public void upright() { Emu.ins().getUiAutomation().setRotation(UiAutomation.ROTATION_FREEZE_0); }

    private void turned(int way) {
        Emu.ins().getUiAutomation().setRotation(way);
        Emu.sleep(5000);
    }

    /** Android builds the screen again, as when it has taken the app away behind another. */
    private void ended() throws Exception {
        JoyBrushActivity was = jb;
        Emu.ins().runOnMainSync(was::recreate);
        boolean[] is = {false};
        check(until(60_000, () -> {
            Activity a = Emu.resumed();
            is[0] = a instanceof JoyBrushActivity && a != was;
            if (is[0]) jb = (JoyBrushActivity) a;
            return is[0];
        }), "JoyBrush comes back by itself");
        Emu.sleep(8000);
    }

    @Test
    public void nothingPaintedIsGone() throws Exception {
        newDrawingWithFolder("jb-walk-ended");
        int[][] page = new int[5][];
        step("a band", () -> {
            doc(ROSY[0], ROSY[1]); doc(GREEN[0], GREEN[1]); doc(BLUE[0], BLUE[1]);
            broad();
            colour(ROSE);
            band(.2, .35, .8, .35);
            page[0] = page("1-rose");
        });
        step("the phone on its side, a stroke, and upright again", () -> {
            turned(UiAutomation.ROTATION_FREEZE_90);
            shot("2-side");
            colour(LEAF);
            band(.35, .5, .65, .5);
            shot("3-side-painted");
            turned(UiAutomation.ROTATION_FREEZE_0);
            page[1] = page("4-upright");
            is(at("4-upright", ROSY)[0], ROSE, 8, "the first band is there");
            changed(page[0], page[1], .002, "and the stroke made on its side");        // (0.4 % in the first run: most of it lies beside the upright screen)
            undo();
            same(page[0], page("5-undo"), 6, "one Undo takes that stroke back");
            redo();
            same(page[1], page("6-redo"), 6, "one Redo brings it back");
        });
        step("Home right after a stroke, and back", () -> {
            addLayer();
            brush();
            colour(SEA);
            path(20, 0, .2, .65, .8, .65);
            Emu.ins().getUiAutomation().performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_HOME);
            Emu.sleep(6000);
            int task = ui(jb::getTaskId);
            Emu.ins().getUiAutomation().adoptShellPermissionIdentity();                     // (as its icon does; an app may not bring itself up)
            try { app.getSystemService(android.app.ActivityManager.class).moveTaskToFront(task, 0); } finally { Emu.ins().getUiAutomation().dropShellPermissionIdentity(); }
            check(until(30_000, () -> Emu.resumed() == jb), "JoyBrush is in front again, where it was");
            Emu.sleep(4000);
            page[2] = page("7-back");
            is(at("7-back", BLUE)[0], SEA, 8, "the last stroke is there");
            is(at("7-back", ROSY)[0], ROSE, 8, "and the first");
        });
        step("Android ends the screen", () -> {
            ended();
            same(page[2], page("8-ended"), 6, "the drawing is as it was");
            check(names().size() == 2, "with its two layers: " + names());
        });
        step("one more stroke, and ended at once", () -> {
            brush();
            colour(SUN);
            path(20, 0, .2, .78, .8, .78);
            ended();
            page[3] = page("9-ended-again");
            is(at("9-ended-again", .5, .78)[0], SUN, 10, "the stroke made just before is there");
            is(at("9-ended-again", BLUE)[0], SEA, 8, "and the one before it");
        });
        step("left and opened again", () -> {
            leaveAndReopen();
            same(page[3], page("10-reopened"), 6, "the drawing is as it was left");
        });
        step("exported", () -> exported("11-canvas"));
        end();
    }
}
