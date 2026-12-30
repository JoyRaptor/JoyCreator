package cc.joycreator.avatar.emu;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

/** A photo with a layer in Multiply over it and words on top, exported as every kind there is; each file is held against the canvas. */
@RunWith(AndroidJUnit4.class)
public class JoyBrushDailyExportTest extends JoyBrushExports {
    @Test
    public void everyKindIsWhatTheCanvasShows() throws Exception {
        aDrawing("jb-daily-export");
        everyKind();
        end();
    }
}
