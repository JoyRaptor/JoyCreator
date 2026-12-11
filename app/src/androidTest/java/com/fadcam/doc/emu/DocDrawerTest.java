package com.fadcam.doc.emu;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.SystemClock;
import android.util.Log;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.fadcam.doc.AndroidTextMeasurer;
import com.fadcam.doc.DocDrawer;
import com.fadcam.doc.DocPage;
import com.fadcam.markdoc.DocLook;
import com.fadcam.markdoc.DocLooks;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.util.Arrays;

/**
 * DOC-1b on a real Android canvas (test by cloud-jobs-land, pointed at the shared drawer by TEXT-1, 12-10). The same document
 * at the same scroll paints identical pixels twice, and a 1 px scroll must differ (the comparison can fail); the strip window
 * equals a direct paint ({@link DocDrawer#paintRange}, the export path) pixel for pixel at three scrolls, in every look;
 * scrolling inside strips paints no new strip; a frame of a three-screen scroll is timed (the Note 9's own time is check 78).
 * Pictures in files/avatar-emu/doc_*.png. Run: {@code tools/cloud-build.ps1 avatar-emu <ref> com.fadcam.doc.emu.DocDrawerTest}.
 */
@RunWith(AndroidJUnit4.class)
public class DocDrawerTest {

    private static final String TAG = "AvatarEmu";
    private static final int W = 1080, VIEW = 1600;
    private static final String DOC = "# Morning script\n\nGood morning! Today we **paint** a *quick* sky, then talk `brushes`.\n\n"
            + "## Steps\n\n1. Wet the paper\n2. Lay the blue\n   - thin at the top\n   - deeper below\n3. Lift the clouds\n\n"
            + "- [x] mix the wash\n- [ ] film the reveal\n\n> Go slower than you think.\n> > Much slower.\n\n---\n\n"
            + "| Paint | Amount | Note |\n|:--|--:|:-:|\n| Ultramarine | 2 g | the sky |\n| Burnt sienna | 0.5 g | greys it down a touch |\n\n"
            + "```\nsky = wash(blue, 0.4)\nclouds = lift(sky)\n```\n\nSee [the notes](https://example.invalid) and ~~not this~~ that.\n\n";

    private static DocPage page(DocLook look, int screens) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < screens; i++) b.append(DOC);
        return DocPage.of(b.toString(), W, look, new AndroidTextMeasurer());
    }

    /** The export path: one painting of the window, with a margin cut off (so no bitmap edge clips what is compared). */
    private static Bitmap direct(DocPage p, float y) {
        int m = 64;
        Bitmap big = Bitmap.createBitmap(W, VIEW + 2 * m, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(big);
        c.translate(0, -(y - m));
        DocDrawer.paintRange(c, p, y - m, y + VIEW + m);
        Bitmap b = Bitmap.createBitmap(big, 0, m, W, VIEW);
        big.recycle();
        return b;
    }

    private static Bitmap strips(DocDrawer d, float y) {
        Bitmap b = Bitmap.createBitmap(W, VIEW, Bitmap.Config.ARGB_8888);
        d.draw(new Canvas(b), y, VIEW);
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

    /** Where two windows differ: the document rows touched (and the strip seams near them) and a few pixels' colours. */
    private static String where(Bitmap a, Bitmap b, int scroll) {
        int[] x = new int[W], y = new int[W];
        StringBuilder rows = new StringBuilder();
        int shown = 0;
        for (int r = 0; r < VIEW; r++) {
            a.getPixels(x, 0, W, 0, r, W, 1);
            b.getPixels(y, 0, W, 0, r, W, 1);
            int n = 0, first = -1, last = -1;
            for (int i = 0; i < W; i++) if (x[i] != y[i]) { n++; if (first < 0) first = i; last = i; }
            if (n == 0) continue;
            int docY = r + scroll;
            rows.append(" y=").append(docY).append("(seam+").append(docY % DocDrawer.DEFAULT_STRIP_PX).append(") n=").append(n)
                    .append(" x=").append(first).append("..").append(last);
            if (shown++ < 3) rows.append(String.format(" [%08x vs %08x]", x[first], y[first]));
            if (rows.length() > 1500) { rows.append(" ..."); break; }
        }
        return rows.toString();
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
        DocPage p = page(DocLooks.cleanDark(), 3);
        Log.i(TAG, "DOC layout: " + p.layout.lines.size() + " lines, " + p.layout.height + " px tall, " + p.layout.headings.size() + " headings");
        assertTrue("three screens of document", p.layout.height > 2.5f * VIEW);

        Bitmap a = direct(p, 300), b = direct(p, 300);
        save(a, "doc_window_300.png");
        assertEquals("same document, same scroll: identical pixels", 0, differ(a, b));
        int moved = differ(a, direct(p, 301));
        Log.i(TAG, "DOC control: 1 px scroll changes " + moved + " pixels");
        assertTrue("the comparison can fail: a 1 px scroll changes pixels", moved > 1000);

        StringBuilder bad = new StringBuilder();
        for (DocLook look : DocLooks.all()) {
            DocPage lp = page(look, 3);
            DocDrawer d = new DocDrawer(DocDrawer.DEFAULT_STRIP_PX);
            d.setDocument(lp);
            for (int y : new int[]{0, 700, 2048}) {
                Bitmap s = strips(d, y);
                Bitmap dir = direct(lp, y);
                int n = differ(s, dir);
                Log.i(TAG, "DOC " + look.id + " strips vs direct at " + y + ": " + n + " pixels differ" + where(s, dir, y));
                if (n > 0) { save(s, "doc_" + look.id + "_" + y + "_strips.png"); save(dir, "doc_" + look.id + "_" + y + "_direct.png"); }
                if (y == 700) save(s, "doc_" + look.id + "_700.png");
                if (n != 0) bad.append(look.id).append(" at ").append(y).append(": ").append(n).append("; ");
            }
            d.release();
        }
        assertEquals("strip window equals a direct paint (every look, every scroll)", "", bad.toString());
    }

    @Test
    public void scrollingInsideStripsDrawsNothingNew() {
        DocPage p = page(DocLooks.cleanDark(), 3);
        DocDrawer d = new DocDrawer(DocDrawer.DEFAULT_STRIP_PX);
        d.setDocument(p);
        Bitmap view = Bitmap.createBitmap(W, VIEW, Bitmap.Config.ARGB_8888);
        Canvas vc = new Canvas(view);
        d.draw(vc, 0, VIEW);
        int first = d.stripsPainted();
        assertEquals("the first window paints the strips it touches", (int) Math.ceil(VIEW / 512.0), first);
        for (int y = 1; y + VIEW <= 4 * 512; y += 7) d.draw(vc, y, VIEW);                 // the window stays inside strips 0-3
        assertEquals("scrolling inside the same strips paints no new strip", first, d.stripsPainted());
        d.draw(vc, 512 * 3, VIEW);
        assertTrue("moving on paints only the strips newly in view", d.stripsPainted() > first && d.stripsPainted() <= first + 4);

        // timing: a three-screen scroll, one frame per 12 px, from the strips (what a host does every frame)
        DocDrawer fresh = new DocDrawer(DocDrawer.DEFAULT_STRIP_PX);
        fresh.setDocument(p);
        int steps = (int) ((p.layout.height - VIEW) / 12);
        long[] ns = new long[Math.max(1, steps)];
        for (int i = 0; i < ns.length; i++) {
            long t0 = SystemClock.elapsedRealtimeNanos();
            fresh.draw(vc, i * 12f, VIEW);
            ns[i] = SystemClock.elapsedRealtimeNanos() - t0;
        }
        long[] sorted = ns.clone();
        Arrays.sort(sorted);
        double median = sorted[sorted.length / 2] / 1e6, p95 = sorted[(int) (sorted.length * 0.95)] / 1e6;
        Log.i(TAG, String.format("DOC scroll frame: median %.2f ms, p95 %.2f ms over %d frames, %d strips painted",
                median, p95, ns.length, fresh.stripsPainted()));
        assertTrue("a scroll frame on the emulator stays under a 60 Hz frame (median " + median + " ms)", median < 16);
        d.release();
        fresh.release();
    }

    /**
     * DOC-1b: with paint-ahead (the prompter's and Studio's setting) the strip below the window is painted on the worker,
     * so a steady scroll into it paints nothing inside a frame; and the strips the worker painted equal a direct paint.
     * The Note 9 (queue 1026) showed one strip painted inside a frame (27 ms) knocking every later frame to a full refresh.
     */
    @Test
    public void paintAheadKeepsStripPaintingOutOfTheFrame() throws Exception {
        DocPage p = page(DocLooks.cleanDark(), 3);
        DocDrawer d = new DocDrawer(DocDrawer.DEFAULT_STRIP_PX);
        d.setPaintAhead(true);
        d.setDocument(p);
        Bitmap view = Bitmap.createBitmap(W, VIEW, Bitmap.Config.ARGB_8888);
        Canvas vc = new Canvas(view);
        d.draw(vc, 0, VIEW);
        int firstInFrame = d.stripsPaintedInFrame();
        assertEquals("the very first window is painted at once", (int) Math.ceil(VIEW / 512.0), firstInFrame);
        int want = firstInFrame + 1;                                                       // the strip just below, painted ahead
        long until = SystemClock.elapsedRealtime() + 5000;
        while (d.stripsPainted() < want && SystemClock.elapsedRealtime() < until) Thread.sleep(10);
        assertTrue("the strip below the window is painted on the worker (" + d.stripsPainted() + ")", d.stripsPainted() >= want);
        float y = 0;
        float end = Math.min(p.layout.height - VIEW, 3 * 512f);
        while (y < end) {                                                                  // a steady scroll, 12 px a frame
            y = Math.min(end, y + 12f);
            d.draw(vc, y, VIEW);
            Thread.sleep(16);                                                               // the worker has a frame's time, as on a phone
        }
        assertEquals("a steady scroll paints no strip inside a frame", firstInFrame, d.stripsPaintedInFrame());

        // the worker's strips are the same pixels as a direct paint of that window
        final int margin = 64;
        Bitmap direct = Bitmap.createBitmap(W, VIEW + 2 * margin, Bitmap.Config.ARGB_8888);
        Canvas dc = new Canvas(direct);
        dc.translate(0, margin - Math.round(y));
        DocDrawer.paintRange(dc, p, Math.round(y) - margin, Math.round(y) + VIEW + margin);
        int[] a = new int[W], b = new int[W];
        int diff = 0;
        for (int r = 0; r < VIEW; r++) {
            view.getPixels(a, 0, W, 0, r, W, 1);
            direct.getPixels(b, 0, W, 0, r + margin, W, 1);
            for (int x = 0; x < W; x++) if (a[x] != b[x]) diff++;
        }
        assertEquals("strips painted ahead equal a direct paint", 0, diff);
        d.release();
    }

    /**
     * DOC-1m: a TextLab look on # and ## (TextLab's own engine draws each heading once): strips equal the export's direct
     * painting with the same pictures, and the looked page differs from the plain one (the pictures really are drawn).
     */
    @Test
    public void headingLooksMatchBetweenStripsAndDirect() {
        Context app = InstrumentationRegistry.getInstrumentation().getTargetContext();
        Log.i(TAG, "DOC heading looks: app heap limit " + (Runtime.getRuntime().maxMemory() >> 20) + " MB");
        java.util.List<cc.joycreator.textlab.TextLookShelf.Item> shelf = cc.joycreator.textlab.TextLookShelf.builtIn(app);
        assertTrue("the TextLab shelf has a look", !shelf.isEmpty());
        cc.joycreator.textlab.TextLookShelf.Item first = shelf.get(0);
        cc.joycreator.textlab.TitleLook look = cc.joycreator.textlab.TitleLook.of(first.key, first.name, first.look.toString());
        java.util.Map<Integer, cc.joycreator.textlab.TitleLook> by = new java.util.HashMap<>();
        by.put(1, look);
        by.put(2, look);
        cc.joycreator.textlab.DocHeadingLooks heads = new cc.joycreator.textlab.DocHeadingLooks(app, by, null);
        DocPage p = page(DocLooks.cleanDark(), 1);
        long t0 = SystemClock.elapsedRealtime();
        heads.prepare(p);
        int drawn = 0, looked = 0;
        for (com.fadcam.markdoc.DocLayout.Line line : p.layout.lines) {
            int lv = p.headingLevel(line);
            if (lv < 1 || lv > 2 || line.runs.isEmpty()) continue;
            looked++;
            StringBuilder t = new StringBuilder();
            for (com.fadcam.markdoc.DocLayout.Run r : line.runs) t.append(r.text);
            if (heads.picture(lv, t.toString().trim(), line.runs.get(0).font.size) != null) drawn++;
        }
        Log.i(TAG, "DOC heading looks: " + first.name + ", " + drawn + " of " + looked + " headings drawn in "
                + (SystemClock.elapsedRealtime() - t0) + " ms");
        assertTrue("every # and ## heading has its picture (" + drawn + " of " + looked + ")", looked > 0 && drawn == looked);

        DocDrawer d = new DocDrawer(DocDrawer.DEFAULT_STRIP_PX);
        d.setDocument(p);
        d.setHeadingPictures(heads);
        Bitmap s = strips(d, 0);
        int m = 64;
        Bitmap big = Bitmap.createBitmap(W, VIEW + 2 * m, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(big);
        c.translate(0, m);
        DocDrawer.paintRange(c, p, heads, -m, VIEW + m);
        Bitmap dir = Bitmap.createBitmap(big, 0, m, W, VIEW);
        int n = differ(s, dir);
        int shows = differ(dir, direct(p, 0));
        Log.i(TAG, "DOC heading looks: strips vs direct " + n + " pixels differ; looked vs plain " + shows + " pixels differ");
        save(s, "doc_heading_looks");
        assertEquals("strips with heading looks equal the export's direct painting" + where(s, dir, 0), 0, n);
        assertTrue("the heading look shows (looked vs plain: " + shows + " pixels)", shows > 2000);
        d.release();
        heads.release();
    }
}
