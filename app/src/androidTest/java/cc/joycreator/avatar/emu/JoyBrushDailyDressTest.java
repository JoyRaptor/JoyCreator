package cc.joycreator.avatar.emu;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

/** A brush stroke dressed in a TitleScreen look by one press of Dress; undone, redone and kept. */
@RunWith(AndroidJUnit4.class)
public class JoyBrushDailyDressTest extends JoyBrushLooks {
    @Test
    public void aStrokeIsDressedInALook() throws Exception {
        newDrawing("jb-daily-dress");
        int[][] fine = new int[2][];
        step("a stroke, dressed by one press", () -> {
            act(() -> drag(.3, .45, .75, .5));
            fine[0] = fine("1-stroke");
            for (int i = 0; i < 3 && seen("=Select all paint") == null; i++) press("Select \u2014 ");
            press("=Select all paint");
            Emu.sleep(4000);
            press("More actions");
            press("Text look: dress the selected drawing");
            Emu.clickText("=Gold Crown", 60_000);
            Emu.sleep(1500);
            long t = android.os.SystemClock.uptimeMillis();
            Emu.clickText("=Dress", 10_000);
            Emu.sleep(3000);
            shot("2-dress");
            boolean gone = until(400_000, () -> Emu.find("Pick a look", 0) == null);         // (it may be drawn twice, the second time at the stroke's own size)
            log.append("Dress took ").append(android.os.SystemClock.uptimeMillis() - t).append(" ms\n");
            check(gone, "the pop-up closes by itself");
            still();
            if (seen("Done: let go of the selection") != null) letGo();
            fine[1] = fine("3-dressed");
            changed(fine[0], fine[1], .004, "the stroke is dressed in Gold Crown");
        });
        step("undone and done again", () -> {
            undo();
            same(fine[0], fine("4-undone"), 12, "one Undo brings the plain stroke back");
            redo();
            same(fine[1], fine("5-redone"), 12, "one Redo the dressed one");
        });
        step("left and opened again", () -> {
            leaveAndReopen();
            same(fine[1], fine("6-reopened"), 12, "the drawing is as it was left");
        });
        end();
    }
}