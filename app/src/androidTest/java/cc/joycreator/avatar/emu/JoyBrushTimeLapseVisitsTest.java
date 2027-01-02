package cc.joycreator.avatar.emu;

import android.view.Surface;
import android.view.View;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

import cc.joycreator.joybrush.android.library.DrawingLibrary;

/** JB-TIMELAPSE: a drawing made over several visits keeps its time-lapse from the first mark on; and a wide page held sideways. */
@RunWith(AndroidJUnit4.class)
public class JoyBrushTimeLapseVisitsTest extends JoyBrushLapseHands {

    /**
     * Each visit is a new screen. The app's process cannot end inside a test that runs in it: jblapse.py ends it between the visits.
     */
    @Test
    public void visitAfterVisitFromTheFirstMark() throws Exception {
        out = Emu.dir("jb-timelapse-visits");
        StringBuilder said = new StringBuilder();
        Emu.shell("mkdir -p /sdcard/JoyTest");
        AvatarSendToStudioTest.chooseFolder(app, out, said);
        EdgeChecks.folderDone();
        newDrawing("jb-timelapse-visits");
        int[] n = {0};
        for (int more : new int[]{3, 2, 1}) {
            step("a visit of " + more + " strokes", () -> {
                if (n[0] > 0) leaveAndReopen();
                for (int i = 0; i < more; i++) { stroke(PICTURE[n[0]++]); check(kept(n[0]), "pictures over all visits: " + n[0]); }
            });
            if (n[0] == 5) step("a new name", () -> check(DrawingLibrary.rename(app, drawing, "Another name"), "the drawing is renamed"));
        }
        step("all of it, in order", () -> {
            List<File> all = jpgs(home());
            java.util.Collections.sort(all, java.util.Comparator.comparing(File::getName));
            List<Integer> paint = new ArrayList<>();
            for (File f : all) paint.add(painted(android.graphics.BitmapFactory.decodeFile(f.getPath())));
            boolean more = paint.get(0) > 0;
            for (int i = 1; i < paint.size(); i++) more &= paint.get(i) > paint.get(i - 1);
            check(more && paint.size() == 6, "each shows a little more than the one before, none twice: " + paint);
            openLapse("Time-lapse: slide");
            slide(0);
            shot("1-the-first-mark");
            press("Save as video");
            press("Every picture once");
            String[] film = {null};
            check(until(400_000, () -> (film[0] = film()) != null), "a film: " + film[0]);
            Emu.sleep(1500);
            shot("2-saved");
            filmGrows(film[0], 2100, 0, 200, 400, 1900);
        });
        end();
    }

    /** A wide page on a phone held sideways has the whole height: the bar lies over its foot, and is gone while it plays. */
    @Test
    public void aWidePageHasTheWholeHeight() throws Exception {
        Emu.ins().getUiAutomation().setRotation(Surface.ROTATION_90);
        Emu.sleep(4000);
        try {
            newDrawing("jb-timelapse-wide");
            step("a wide page", () -> {
                for (int i = 0; i < 9; i++) stroke(PICTURE[i]);
                openLapse("Time-lapse: slide");
                slide(.5);
                shot("1-wide-middle");
                press("Save as video");
                shot("2-wide-how-long");
                back();
                Emu.sleep(1500);
                slide(0);
                View play = seen("Play the time-lapse");
                Emu.tap(play);
                Emu.sleep(300);
                check(seen("Time-lapse: slide") == null, "nothing lies on the picture while it plays");
                shot("3-wide-playing");
                check(until(30_000, () -> seen("Time-lapse: slide to look back. Now") != null), "and the bar is back at the end");
            });
            end();
        } finally {
            Emu.ins().getUiAutomation().setRotation(Surface.ROTATION_0);
        }
    }
}
