package cc.joycreator.avatar.emu;

import android.graphics.Bitmap;
import android.graphics.Color;
import android.os.SystemClock;
import android.view.View;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

/** The Text pop-up stays until its words are ready: the page does not stand blank between the two. */
@RunWith(AndroidJUnit4.class)
public class JoyBrushPlaceBlankTest extends JoyBrushLooks {
    /** ms from the pop-up going to letters on the screen, in the last [blank]. */
    private long shownAfter;

    private static int windows() { return android.view.inspector.WindowInspector.getGlobalWindowViews().size(); }

    /** Letters on the page: dark points in the middle of the screen, away from the tools at its left. */
    private static boolean letters() {
        Bitmap b = Emu.screen();
        if (b == null) return false;
        int n = 0;
        for (int y = b.getHeight() * 3 / 10; y < b.getHeight() * 7 / 10; y += 6) for (int x = b.getWidth() / 4; x < b.getWidth() * 3 / 4; x += 6) {
            int c = b.getPixel(x, y);
            if (Color.red(c) + Color.green(c) + Color.blue(c) < 200) n++;
        }
        b.recycle();
        return n > 60;
    }

    /** The button pressed; ms from the pop-up going to the words being on the layer. (Read off the main thread, which may be busy just then.) */
    private long blank(String button, String look) {
        String was = kept();
        int open = windows();
        long from = SystemClock.uptimeMillis();
        Emu.clickText("=" + button, 10_000);
        long gone = 0, there = 0;
        while (SystemClock.uptimeMillis() - from < 200_000 && (gone == 0 || there == 0)) {
            if (gone == 0 && windows() < open) gone = SystemClock.uptimeMillis();
            if (there == 0 && !was.equals(kept())) there = SystemClock.uptimeMillis();
            SystemClock.sleep(15);
        }
        if (gone == 0 || there == 0) throw new AssertionError(look + ": the pop-up " + (gone == 0 ? "stays" : "went") + ", the words are " + (there == 0 ? "not " : "") + "there");
        boolean seen = until(20_000, JoyBrushPlaceBlankTest::letters);
        long shown = SystemClock.uptimeMillis();
        shownAfter = seen ? shown - gone : 20_000;
        log.append(look).append(", ").append(button).append(": the pop-up went after ").append(gone - from).append(" ms, the words were on the layer ")
                .append(there - gone).append(" ms later").append(seen ? " and seen on the screen " + (shown - gone) + " ms later" : ", not seen").append('\n');
        return there - gone;
    }

    @Test
    public void thePageIsNotBlankBetween() throws Exception {
        newDrawing("jb-place-blank");
        step("a look", () -> {
            press("Text: type words");
            type("TEST words");
            Emu.clickText("TitleScreen look", 15_000);
            Emu.clickText("=Dark Steel", 60_000);
            Emu.sleep(60_000);                                                              // (the looks' little pictures are drawn first)
            long ms = blank("Place", "Dark Steel");
            shot("1-look");
            check(ms < 700, "the words follow the pop-up at once: " + ms + " ms");
            check(shownAfter < 1500, "and are seen on the page at once: " + shownAfter + " ms");
            still();
            if (seen("Done: let go of the selection") != null) letGo();
        });
        step("other words in it", () -> {
            again("BEST words");
            Emu.sleep(60_000);
            long ms = blank("Change", "Dark Steel");
            shot("2-changed");
            check(ms < 700, "changed words too: " + ms + " ms");
        });
        end();
    }
}