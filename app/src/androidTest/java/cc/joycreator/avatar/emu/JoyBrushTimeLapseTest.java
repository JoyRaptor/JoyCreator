package cc.joycreator.avatar.emu;

import android.graphics.Bitmap;
import android.graphics.Rect;
import android.view.Surface;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

import cc.joycreator.joybrush.android.library.DrawingLibrary;

/**
 * JB-TIMELAPSE: a person paints, looks back through the time-lapse, returns to the drawing as it was, undoes, paints on, saves the
 * video, and finds it all again after closing JoyBrush. One hand, upright and sideways.
 */
@RunWith(AndroidJUnit4.class)
public class JoyBrushTimeLapseTest extends JoyBrushLapseHands {

    @Test
    public void lookBackAndSaveIt() throws Exception {
        out = Emu.dir("jb-timelapse");
        StringBuilder said = new StringBuilder();
        Emu.shell("mkdir -p /sdcard/JoyTest");
        AvatarSendToStudioTest.chooseFolder(app, out, said);
        EdgeChecks.folderDone();
        newDrawing("jb-timelapse");

        step("a drawing without one says so", () -> {
            openLapse("Nothing to look back on yet");
            shot("0-nothing");
            check(seen("Time-lapse: slide") == null, "there is no empty bar");
            press("Back to the drawing");
            check(seen("Nothing to look back") == null, "and its button leads back");
        });

        step("painting", () -> {
            for (int i = 0; i < PICTURE.length; i++) {
                if (i == 9) few();
                stroke(PICTURE[i]);
                check(kept(i + 1), "a picture after stroke " + (i + 1));
            }
        });
        Bitmap drawn = look("1-drawn");
        Object undo = undoDepth();

        step("looking back, upright", () -> {
            openLapse("Time-lapse: slide");
            shot("2-upright-now");
            slide(.45);
            shot("3-upright-middle");
            slide(0);
            Bitmap first = look("4-upright-first");
            check(seen("Time-lapse: slide to look back. Start") != null, "the left end is the start");
            press("Save as video");
            shot("5-upright-how-long");
            back();
            Emu.sleep(1500);
            check(seen("All of it") == null && seen("Time-lapse: slide") != null, "Back closes the small panel first");
            press("Play the time-lapse");
            check(until(30_000, () -> seen("Time-lapse: slide to look back. Now") != null), "it plays to now");
            check(until(5_000, () -> seen("Play the time-lapse") != null), "and stops there");
        });

        step("sideways", () -> {
            Emu.ins().getUiAutomation().setRotation(Surface.ROTATION_90);
            Emu.sleep(6000);
            if (seen("Time-lapse: slide") == null) openLapse("Time-lapse: slide");
            slide(.6);
            shot("6-sideways-middle");
            press("Save as video");
            shot("7-sideways-how-long");
            back();
            Emu.sleep(1500);
            press("Play the time-lapse");
            shot("7b-sideways-playing");
            check(until(30_000, () -> seen("Play the time-lapse") != null), "it plays sideways too");
            Emu.ins().getUiAutomation().setRotation(Surface.ROTATION_0);
            Emu.sleep(6000);
        });

        step("Back to the drawing as it was", () -> {
            shut();
            openLapse("Time-lapse: slide");
            Emu.sleep(8000);   // (going to Joybot's menu saves the drawing, as ever)
            long file = saved();
            check(file != 0, "the drawing is saved");
            slide(.2);
            back();
            Emu.sleep(2000);
            check(seen("Time-lapse: slide") == null, "Back leaves the time-lapse, not JoyBrush");
            jb = (cc.joycreator.joybrush.android.JoyBrushActivity) Emu.resumed();
            Bitmap now = look("8-back");
            check(unlike(drawn, now) < .002, "the page is as it was: " + unlike(drawn, now));
            check(undo.equals(undoDepth()), "and so is Undo: " + undo + ", " + undoDepth());
            check(file == saved(), "its file was not written");
            openLapse("Time-lapse: slide");
            Emu.sleep(8000);
            long again = saved();
            slide(.3);
            Rect s = screenBox();
            press(s.width() * .5f, s.height() * .4f);
            check(seen("Time-lapse: slide") == null, "a press on the picture leads back too");
            Emu.sleep(35_000);   // (an unsaved change is saved within 30 s)
            check(again != 0 && again == saved(), "and its file was not written in the 35 s after");
            check(unlike(drawn, look("9-pressed")) < .002 && undo.equals(undoDepth()), "and draws nothing");
        });

        step("Undo and painting on", () -> {
            press("Undo"); press("Undo");
            check(kept(PICTURE.length - 2), "two undone strokes leave the time-lapse");
            press("Redo");
            check(kept(PICTURE.length - 1), "redo brings one back");
            stroke(new double[]{0x6A4FA0, .5, .45, .6, .42, .7, .45});
            check(kept(PICTURE.length), "and painting goes on from there");
            shot("10-painted-on");
        });

        step("closed and opened again", () -> {
            leaveAndReopen();
            openLapse("Time-lapse: slide");
            slide(.5);
            shot("11-after-reopening");
        });

        step("the video", () -> {
            press("Save as video");
            press("15 seconds");
            shot("12-saving");
            String[] film = {null};
            check(until(400_000, () -> (film[0] = film()) != null), "a film is in the Joy Creator folder: " + film[0]);
            Emu.sleep(2000);
            shot("13-saved");
            if (film[0] != null) filmGrows(film[0], 15_000, 0, 7_000, 14_800);
        });

        step("deleted for good", () -> {
            cc.joycreator.joybrush.android.JoyBrushActivity was = jb;
            for (int i = 0; i < 4 && !was.isDestroyed(); i++) { back(); Emu.sleep(2500); }
            check(until(60_000, was::isDestroyed), "JoyBrush is closed");
            EdgeChecks.folderDone();
            String not = DrawingLibrary.delete(app, drawing);
            check(not == null, "the drawing goes to the Trash: " + not);
            check(pictures(home()) > 0, "its time-lapse waits with it: " + pictures(home()));
            int n = com.fadcam.joyfolder.studio.JoyTrashBridge.emptyAll(app);
            check(n > 0 && pictures(home()) == 0, "emptying the Trash takes it too: " + n + " gone, " + pictures(home()) + " pictures left");
        });
        end();
    }

    /** Nine pictures are no 15 seconds: only "All of it" is offered. */
    private void few() throws Exception {
        openLapse("Time-lapse: slide");
        press("Save as video");
        check(seen("Every picture once") != null && seen("15 seconds") == null, "few pictures: only the whole of it is offered");
        press("Close the time-lapse");
    }
}
