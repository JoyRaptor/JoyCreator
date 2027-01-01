package cc.joycreator.avatar.emu;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

/** Layers copied, deleted and merged, and the page cropped from above, then Undo all the way and Redo all the way back. ("Hide" is no undo step, on purpose, and is not in it.) */
@RunWith(AndroidJUnit4.class)
public class JoyBrushWalkUndosLayersTest extends JoyBrushWalkUndos {
    @Test
    public void everyEditUndoneAndDoneAgain() throws Exception {
        begin("jb-walk-undos-layers");
        edit("rose band", () -> { brush(); band(.2, .4, .8, .4); });
        edit("new layer", this::addLayer);
        edit("green band", () -> { colour(LEAF); band(.5, .3, .5, .75); });
        edit("copied", () -> option("=Duplicate"));
        edit("deleted", () -> option("=Delete layer"));
        step("the layer of the green band in hand", () -> { if (inHand() != 1) onLayer(1); });
        edit("merged", () -> {
            option("=Merge down");
            if (Emu.find("This would change your picture", 3000) == null) return;
            Emu.clickText("=Merge anyway", 5000);
            Emu.sleep(4000);
        });
        edit("cropped from above", () -> cropFromAbove(.1));
        edit("blue band", () -> { brush(); colour(SEA); band(.25, .65, .75, .65); });
        backAndForth();
    }
}
