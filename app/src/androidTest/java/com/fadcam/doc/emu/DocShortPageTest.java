package com.fadcam.doc.emu;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.util.Log;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.doc.AndroidTextMeasurer;
import com.fadcam.doc.DocDrawer;
import com.fadcam.doc.DocPage;
import com.fadcam.markdoc.DocLook;
import com.fadcam.markdoc.DocLooks;
import com.fadcam.markdoc.MdParser;
import com.fadcam.ui.faditor.doc.DocItemDraw;
import com.fadcam.ui.faditor.doc.DocWindow;
import com.fadcam.ui.faditor.model.DocObject;

import org.junit.Test;
import org.junit.runner.RunWith;

/**
 * STU-docpage: a document with few words in a tall box. The film fills the whole box with the page's colour; the preview stopped where
 * its last strip ends, and the video showed below. Each case draws one window as the preview does (from strips) and as the film does.
 */
@RunWith(AndroidJUnit4.class)
public class DocShortPageTest {
    private static final float BOX_H = 800f;
    private static final int VIDEO = 0xFF1040E0;
    private static final String SHORT = "# A short page\n\nOne line of words.\n";

    private static DocPage page(String md, int background) {
        DocLook look = DocLooks.cleanDark().copy("test", "test");
        look.background = background;
        return DocPage.of(MdParser.parse(md), DocWindow.layoutWidth(1f), DocWindow.REF_WIDTH, look, new AndroidTextMeasurer());
    }

    /** Both on the video's colour: {the preview's, the film's}. */
    private static Bitmap[] both(DocPage page, DocObject d, Bitmap back, int under) {
        DocWindow win = DocWindow.at(page.layout, d, BOX_H, 0);
        Bitmap[] two = new Bitmap[2];
        DocDrawer strips = new DocDrawer(DocDrawer.DEFAULT_STRIP_PX);
        for (int i = 0; i < 2; i++) {
            two[i] = Bitmap.createBitmap(Math.round(win.boxW), Math.round(win.boxH), Bitmap.Config.ARGB_8888);
            two[i].eraseColor(VIDEO);
            DocItemDraw.draw(new Canvas(two[i]), page, win, i == 0 ? strips : null, null, back, under);
        }
        strips.release();
        return two;
    }

    /** The box below the words: the colour there in both, which is one colour from side to side and to the bottom. */
    private static void sameBelow(String what, DocPage page, Bitmap[] two, int colour) {
        int w = two[0].getWidth(), h = two[0].getHeight(), from = Math.round(page.layout.height * h / (page.layout.width / DocObject.DEFAULT_ASPECT)) + 2;
        assertTrue(what + ": the page is not short", from < h / 2);
        int[] wrong = new int[2];
        for (int i = 0; i < 2; i++) {
            for (int y = from; y < h; y++) for (int x = 0; x < w; x++) if (off(two[i].getPixel(x, y), colour) > 2) wrong[i]++;
        }
        Log.i("DocShortPage", what + ": below the words " + wrong[0] + " px wrong in the preview, " + wrong[1] + " in the film, of " + (h - from) * w);
        assertEquals(what + ": the film", 0, wrong[1]);
        assertEquals(what + ": the preview", 0, wrong[0]);
    }

    private static int off(int a, int b) {
        return Math.max(Math.abs(Color.red(a) - Color.red(b)), Math.max(Math.abs(Color.green(a) - Color.green(b)), Math.abs(Color.blue(a) - Color.blue(b))));
    }

    @Test public void aShortPageFillsItsBox() {
        DocPage p = page(SHORT, 0xFF101114);
        sameBelow("page colour", p, both(p, new DocObject("test.md"), null, 0), 0xFF101114);
    }

    /** Laid on once, not twice where a strip and the fill might meet. */
    @Test public void aHalfSeeThroughPageIsLaidOnOnce() {
        DocPage p = page(SHORT, 0x80FFFFFF);
        sameBelow("half see-through", p, both(p, new DocObject("test.md"), null, 0), Color.rgb(0x88, 0xA0, 0xF0));
    }

    @Test public void withoutAPageColourTheVideoStays() {
        DocPage p = page(SHORT, 0);
        sameBelow("no page colour", p, both(p, new DocObject("test.md"), null, 0), VIDEO);
    }

    @Test public void aLookBehindTheWordsStays() {
        DocPage p = page(SHORT, 0);
        Bitmap back = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888);
        back.eraseColor(0xFFC04020);
        sameBelow("a look behind", p, both(p, new DocObject("test.md"), back, 0xFF101114), 0xFFC04020);
    }

    /** A long one shows its last words at its end, as before: nothing is laid over them. */
    @Test public void aLongPageAtItsEndStays() {
        StringBuilder md = new StringBuilder("# A long page\n\n");
        for (int i = 0; i < 90; i++) md.append("- line ").append(i).append('\n');
        DocPage p = page(md.toString(), 0xFF101114);
        DocObject d = new DocObject("test.md");
        d.set(DocObject.PROGRESS, 1f);
        Bitmap[] two = both(p, d, null, 0);
        int w = two[0].getWidth(), h = two[0].getHeight(), wrong = 0, words = 0;
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            if (off(two[0].getPixel(x, y), two[1].getPixel(x, y)) > 60) wrong++;
            if (y > h * 3 / 4 && off(two[0].getPixel(x, y), 0xFF101114) > 60) words++;
        }
        Log.i("DocShortPage", "long page at its end: " + wrong + " of " + w * h + " px differ, " + words + " px of words in the last quarter");
        assertTrue("preview and film differ in " + wrong + " px", wrong < w * h / 50);
        assertTrue("no words at the end", words > 100);
    }

    /** The prompter, the Library and JoyBrush's board draw with the drawer alone: they get no fill they never had. */
    @Test public void theDrawerAloneFillsNothing() {
        DocPage p = page(SHORT, 0xFF101114);
        DocDrawer strips = new DocDrawer(DocDrawer.DEFAULT_STRIP_PX);
        strips.setDocument(p);
        Bitmap b = Bitmap.createBitmap(Math.round(p.layout.width), 1280, Bitmap.Config.ARGB_8888);
        b.eraseColor(VIDEO);
        strips.draw(new Canvas(b), 0f, 1280f);
        strips.release();
        assertEquals("the page ends with its last strip", 0xFF101114, b.getPixel(400, DocDrawer.DEFAULT_STRIP_PX - 2));
        assertEquals("below it the host's own ground", VIDEO, b.getPixel(400, DocDrawer.DEFAULT_STRIP_PX + 2));
        assertEquals(VIDEO, b.getPixel(400, 1278));
    }
}
