package com.fadcam.markdoc.emu;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.SystemClock;
import android.util.Log;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.fadcam.markdoc.DocLayout;
import com.fadcam.markdoc.DocStyle;
import com.fadcam.markdoc.MdParser;
import com.fadcam.markdoc.android.DocColors;
import com.fadcam.markdoc.android.DocDrawer;
import com.fadcam.markdoc.android.DocStrips;
import com.fadcam.markdoc.android.PaintMeasurer;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.util.Arrays;

/**
 * DOC-1b on a real Android canvas: the shared document drawer and its strip cache. The same document at the same scroll paints
 * identical pixels twice; the strip window equals a direct paint pixel for pixel; scrolling inside strips draws no new strip;
 * a frame of a three-screen document's scroll is timed (the Note 9's own time is owed: 4 ms median is the card's bar). A 1 px
 * scroll change must differ (the comparison can fail). Pictures in files/avatar-emu/doc_*.png.
 */
@RunWith(AndroidJUnit4.class)
public class DocDrawerTest {

    private static final String TAG = "AvatarEmu";
    private static final int W = 1080, VIEW = 1600;
    private static final String DOC = "# Morning script\n\nGood morning! Today we **paint** a *quick* sky, then talk `brushes`.\n\n"
            + "## Steps\n\n1. Wet the paper\n2. Lay the blue\n   - thin at the top\n   - deeper below\n3. Lift the clouds\n\n"
            + "- [x] mix the wash\n- [ ] film the reveal\n\n> Go slower than you think.\n\n---\n\n"
            + "| Paint | Amount | Note |\n|:--|--:|:-:|\n| Ultramarine | 2 g | the sky |\n| Burnt sienna | 0.5 g | greys it down a touch |\n\n"
            + "```\nsky = wash(blue, 0.4)\nclouds = lift(sky)\n```\n\nSee [the notes](https://example.invalid) and ~~not this~~ that.\n\n";

    private static DocLayout layout(DocDrawer d, DocStyle st, int screens) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < screens; i++) b.append(DOC);
        return DocLayout.of(MdParser.parse(b.toString()), W, st, d.measurer());
    }

    private static Bitmap direct(DocDrawer d, DocLayout l, DocStyle st, DocColors k, float y) {
        Bitmap b = Bitmap.createBitmap(W, VIEW, Bitmap.Config.ARGB_8888);
        d.draw(new Canvas(b), l, st, k, y, VIEW);
        return b;
    }

    private static int differ(Bitmap a, Bitmap b) {
        int[] x = new int[W * VIEW], y = new int[W * VIEW];
        a.getPixels(x, 0, W, 0, 0, W, VIEW);
        b.getPixels(y, 0, W, 0, 0, W, VIEW);
        int n = 0;
        for (int i = 0; i < x.length; i++) if (x[i] != y[i]) n++;
        return n;
    }

    private static void save(Bitmap b, String name) {
        try {
            Context c = InstrumentationRegistry.getInstrumentation().getTargetContext();
            File dir = new File(c.getFilesDir(), "avatar-emu");
            dir.mkdirs();
            try (FileOutputStream o = new FileOutputStream(new File(dir, name))) {
                b.compress(Bitmap.CompressFormat.PNG, 100, o);
            }
        } catch (Exception e) {
            Log.w(TAG, "doc picture not saved: " + name, e);
        }
    }

    @Test
    public void samePixelsTwiceAndStripsMatchDirect() {
        DocDrawer d = new DocDrawer(new PaintMeasurer(null, null));
        DocStyle st = DocStyle.forWidth(W);
        DocColors k = DocColors.house();
        DocLayout l = layout(d, st, 3);
        Log.i(TAG, "DOC layout: " + l.lines.size() + " lines, " + l.height + " px tall, " + l.headings.size() + " headings");
        assertTrue("three screens of document", l.height > 2.5f * VIEW);

        Bitmap a = direct(d, l, st, k, 300), b = direct(d, l, st, k, 300);
        save(a, "doc_window_300.png");
        assertEquals("same document, same scroll: identical pixels", 0, differ(a, b));
        Bitmap off = direct(d, l, st, k, 301);
        int moved = differ(a, off);
        Log.i(TAG, "DOC control: 1 px scroll changes " + moved + " pixels");
        assertTrue("the comparison can fail: a 1 px scroll changes pixels", moved > 1000);

        DocStrips strips = new DocStrips(d, 512, 8);
        strips.set(l, st, k);
        for (int y : new int[]{0, 700, 2048}) {
            Bitmap s = Bitmap.createBitmap(W, VIEW, Bitmap.Config.ARGB_8888);
            Canvas sc = new Canvas(s);
            if (k.page != 0) sc.drawColor(k.page);
            strips.draw(sc, y, VIEW);
            int n = differ(s, direct(d, l, st, k, y));
            Log.i(TAG, "DOC strips vs direct at " + y + ": " + n + " pixels differ");
            if (y == 700) save(s, "doc_strips_700.png");
            assertEquals("strip window equals a direct paint at scroll " + y, 0, n);
        }
    }

    @Test
    public void scrollingInsideStripsDrawsNothingNew() {
        DocDrawer d = new DocDrawer(new PaintMeasurer(null, null));
        DocStyle st = DocStyle.forWidth(W);
        DocColors k = DocColors.house();
        DocLayout l = layout(d, st, 3);
        DocStrips strips = new DocStrips(d, 512, 8);
        strips.set(l, st, k);
        Bitmap view = Bitmap.createBitmap(W, VIEW, Bitmap.Config.ARGB_8888);
        Canvas vc = new Canvas(view);
        strips.draw(vc, 0, VIEW);
        int first = strips.drawn;
        assertEquals("the first window draws the strips it touches", (int) Math.ceil(VIEW / 512.0), first);
        for (int y = 1; y + VIEW <= 4 * 512; y += 7) strips.draw(vc, y, VIEW);   // the window stays inside strips 0-3
        assertEquals("scrolling inside the same strips draws no new strip", first, strips.drawn);
        strips.draw(vc, 512 * 3, VIEW);
        assertTrue("moving on draws only the strips newly in view", strips.drawn > first && strips.drawn <= first + 4);
        assertTrue("old strips are let go past the limit", strips.held() <= 8);

        // timing: a three-screen scroll, one frame per 12 px, from the strips (what a host does every frame)
        DocStrips fresh = new DocStrips(d, 512, 8);
        fresh.set(l, st, k);
        int steps = (int) ((l.height - VIEW) / 12);
        long[] ns = new long[Math.max(1, steps)];
        for (int i = 0; i < ns.length; i++) {
            long t0 = SystemClock.elapsedRealtimeNanos();
            vc.drawColor(k.page);
            fresh.draw(vc, i * 12f, VIEW);
            ns[i] = SystemClock.elapsedRealtimeNanos() - t0;
        }
        long[] sorted = ns.clone();
        Arrays.sort(sorted);
        double median = sorted[sorted.length / 2] / 1e6, p95 = sorted[(int) (sorted.length * 0.95)] / 1e6;
        Log.i(TAG, String.format("DOC scroll frame: median %.2f ms, p95 %.2f ms over %d frames, %d strips drawn",
                median, p95, ns.length, fresh.drawn));
        assertTrue("a scroll frame on the emulator stays under a 60 Hz frame (median " + median + " ms)", median < 16);
    }
}
