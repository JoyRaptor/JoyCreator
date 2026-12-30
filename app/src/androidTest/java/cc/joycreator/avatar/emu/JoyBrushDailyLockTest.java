package cc.joycreator.avatar.emu;

import android.graphics.Bitmap;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.Locale;

/** A layer over a photo locked from its menu: nothing paints on it, and it is still locked, and later still unlocked, when the drawing is opened again. */
@RunWith(AndroidJUnit4.class)
public class JoyBrushDailyLockTest extends JoyBrushDaily {
    /** The page's places on a finger's line across the photo. */
    private int[] line(String shot, double row) throws Exception {
        Emu.sleep(5000);
        Bitmap b = look(shot);
        int[] c = new int[30];
        for (int i = 0; i < c.length; i++) c[i] = around(b, (float) ((.3 + .4 * i / (c.length - 1)) * b.getWidth()), (float) (row * b.getHeight()));
        return c;
    }

    /** What JoyBrush said of a lock while the finger drew, or null. */
    private String said;

    /** A finger's line with the brush, which is in the hand from the start (a press on it would open the brushes); whether it left paint. */
    private boolean paints(double row, String shot) throws Exception {
        int[] was = line(shot + "-before", row);
        said = null;
        Thread t = new Thread(() -> {                                                       // (what it says goes by itself, sooner than the line is judged)
            android.view.accessibility.AccessibilityNodeInfo n = Emu.find("\"Layer", 6000);
            if (n != null) { said = String.valueOf(n.getText()); shot(shot + "-said"); }
        });
        t.start();
        drag(.25, row, .75, row);
        t.join(20_000);
        log.append(shot).append(": JoyBrush says ").append(said).append('\n');
        still();
        double[] d = differ(was, line(shot, row), 24);
        log.append(String.format(Locale.ROOT, "%s: %.0f%% of the finger's line changed\n", shot, d[0] * 100));
        return d[0] > .5;
    }

    /** What the layer's menu offers: true when it says Unlock. */
    private boolean locked(String shot) throws Exception {
        options();
        android.view.View un = seen("=Unlock"), lock = seen("=Lock");
        shot(shot);
        layers(false);
        check((un == null) != (lock == null), "the layer's menu has Lock or Unlock");
        return un != null;
    }

    private void menu(String words) {
        options();
        press("=" + words);
        layers(false);
    }

    @Test
    public void aLockedLayerStaysAsItWasLeft() throws Exception {
        newDrawing("jb-daily-lock");
        step("a photo, and a line on a layer over it, left and opened again", () -> {
            aPhoto();
            letGo();
            layers(true);
            press("Add a layer above");
            layers(false);
            check(paints(.36, "1-line"), "the brush paints on the layer");
            leaveAndReopen();
            check(!locked("2-menu"), "it is not locked");
        });
        step("locked", () -> {
            menu("Lock");
            check(locked("3-menu-locked"), "its menu says Unlock");
            check(!paints(.44, "4-refused"), "the brush leaves nothing on it");
            check(said != null && said.contains("locked"), "and JoyBrush says why: " + said);
        });
        step("undone and done again", () -> {
            undo();
            check(!locked("5-menu-undone"), "one Undo unlocks it");
            redo();
            check(locked("6-menu-redone"), "one Redo locks it");
        });
        step("left locked and opened again", () -> {
            leaveAndReopen();
            log.append("the layers: ").append(layersSaid()).append('\n');
            check(locked("7-menu-reopened"), "it is still locked");
            check(!paints(.52, "8-refused-again"), "the brush still leaves nothing on it");
        });
        step("a new layer, locked before it was ever kept, left and opened again", () -> {
            layers(true);
            press("Add a layer above");
            layers(false);
            check(paints(.6, "9-new-line"), "the brush paints on the new layer");
            menu("Lock");
            check(locked("10-menu-new-locked"), "its menu says Unlock");
            leaveAndReopen();
            log.append("the layers: ").append(layersSaid()).append('\n');
            check(locked("11-menu-new-reopened"), "it is still locked");
        });
        step("unlocked, left and opened again", () -> {
            if (locked("12-menu")) menu("Unlock");
            check(!locked("13-menu-unlocked"), "its menu says Lock");
            leaveAndReopen();
            log.append("the layers: ").append(layersSaid()).append('\n');
            check(!locked("14-menu-unlocked-reopened"), "it is still unlocked");
            check(paints(.68, "15-line-again"), "and the brush paints on it");
        });
        end();
    }
}
