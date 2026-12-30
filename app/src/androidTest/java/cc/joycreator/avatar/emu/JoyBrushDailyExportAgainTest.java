package cc.joycreator.avatar.emu;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

/** The same drawing exported after it was left and opened again: what was kept is what goes out, as every kind there is. */
@RunWith(AndroidJUnit4.class)
public class JoyBrushDailyExportAgainTest extends JoyBrushExports {
    @Test
    public void everyKindAfterAReopen() throws Exception {
        aDrawing("jb-daily-export-again");
        step("undone, done again, left and opened again", () -> {
            int[] left = canvasShows;
            undo();
            redo();
            same(left, page("2-redone"), 4, "the words are back");
            leaveAndReopen();
            canvasShows = page("2-reopened");
            same(left, canvasShows, 6, "the drawing is as it was left");
        });
        everyKind();
        end();
    }
}
