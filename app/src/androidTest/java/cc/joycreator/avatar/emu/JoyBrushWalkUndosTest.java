package cc.joycreator.avatar.emu;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

/** Fill, paint, a new layer, see-through, Multiply and the eraser, then Undo all the way to the empty page and Redo all the way back: each step is the picture it was. */
@RunWith(AndroidJUnit4.class)
public class JoyBrushWalkUndosTest extends JoyBrushWalkUndos {
    @Test
    public void everyEditUndoneAndDoneAgain() throws Exception {
        begin("jb-walk-undos");
        edit("page filled", this::gradient);
        edit("rose band", () -> { brush(); band(.2, .4, .8, .4); });
        edit("new layer", this::addLayer);
        edit("green band", () -> { colour(LEAF); band(.5, .3, .5, .75); });
        edit("see-through", () -> opacity(.5));
        edit("Multiply", () -> {
            options();
            press("Blend: ");
            act(() -> press("Blend mode Multiply"));
        });
        edit("rubbed", () -> { eraser(); band(.4, .55, .6, .55); });
        backAndForth();
    }
}
