package com.fadcam.doc.emu;

import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.SystemClock;
import android.util.Log;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.fadcam.doc.AndroidTextMeasurer;
import com.fadcam.doc.DocPage;
import com.fadcam.markdoc.DocLook;
import com.fadcam.markdoc.DocLooks;
import com.fadcam.markdoc.MdParser;
import com.fadcam.ui.faditor.doc.DocItemDraw;
import com.fadcam.ui.faditor.doc.DocVisBack;
import com.fadcam.ui.faditor.doc.DocWindow;
import com.fadcam.ui.faditor.model.DocObject;
import com.fadcam.vislab.room.VisLabSession;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.util.List;

/**
 * DOC-1m on a phone-sized heap (the avatar emulator's Pixel 4 profile; the stock emulator gives an app 16 MB, where
 * VisLab's renderer runs out of memory): a Studio document's VisLab background. The export's picture of the look is drawn
 * at box size; on the page colour it covers the box and changes it; with Page background off it sits on the video (less
 * covered); the preview's smaller picture arrives and draws closer to the export than the words alone do.
 */
@RunWith(AndroidJUnit4.class)
public class DocVisBackTest {

    private static final String TAG = "AvatarEmu";
    private static final String MD = "# Background look\n\nWords over a VisLab look, moving with the sound.\n\n"
            + "## Part 2\n\n- first point\n- second point\n\nA closing line to read slowly.\n";
    private static final float BOX_H = 1280f;
    private static final long T = 2500;

    @Test
    public void visLabLookDrawsBehindTheWordsInPreviewAndExport() throws Exception {
        Context app = InstrumentationRegistry.getInstrumentation().getTargetContext();
        Log.i(TAG, "DOC vis background: app heap limit " + (Runtime.getRuntime().maxMemory() >> 20) + " MB");
        VisLabSession vs = onMain(() -> VisLabSession.get(app));
        for (int i = 0; i < 200 && !vs.isLoaded(); i++) SystemClock.sleep(100);
        List<String> ids = vs.lookIds();
        assertTrue("VisLab has a look", !ids.isEmpty());
        DocObject d = new DocObject("probe.md");
        d.visLook = ids.get(0);

        DocLook look = DocLooks.cleanDark();
        int colour = look.background;
        DocLook clear = look.copy(look.id + "+clear", look.name);
        clear.background = 0x00000000;   // as DocPages lays a page out under a VisLab look
        DocPage page = DocPage.of(MdParser.parse(MD), DocWindow.layoutWidth(1f), DocWindow.REF_WIDTH, clear, new AndroidTextMeasurer());
        DocWindow win = DocWindow.at(page.layout, d, BOX_H, T);
        int w = Math.round(win.boxW), h = Math.round(BOX_H);

        long t0 = SystemClock.elapsedRealtime();
        Bitmap back = DocVisBack.export(app, "emu", d, null, T, w, h, null);
        Log.i(TAG, "DOC vis background: " + d.visLook + " export picture " + (back == null ? "none" : back.getWidth() + "x" + back.getHeight())
                + " in " + (SystemClock.elapsedRealtime() - t0) + " ms");
        assertNotNull("the export's picture of the look is drawn", back);

        Bitmap withLook = frame(page, d, back, colour, w, h);
        Bitmap words = frame(page, d, null, colour, w, h);
        Bitmap onVideo = frame(page, d, back, 0, w, h);
        double shows = meanDiff(withLook, words);
        double coverPage = covered(withLook), coverVideo = covered(onVideo);
        Log.i(TAG, "DOC vis background: look vs words alone mean diff " + fmt(shows) + "; covered on the page colour "
                + fmt(coverPage * 100) + "%, on the video " + fmt(coverVideo * 100) + "%");
        save(app, withLook, "doc-vis-export.png");
        save(app, onVideo, "doc-vis-on-video.png");
        assertTrue("the look shows behind the words (mean diff " + fmt(shows) + ")", shows > 3);
        assertTrue("on the page colour the box is covered (" + fmt(coverPage * 100) + "%)", coverPage > 0.99);
        assertTrue("Page background off: the look sits on the video (" + fmt(coverVideo * 100) + "% covered)", coverVideo < coverPage);

        // the preview: ask until the picture of this moment is in (StudioVis draws it on its own thread)
        Bitmap got = null;
        long asked = SystemClock.elapsedRealtime();
        for (int i = 0; i < 600 && got == null; i++) {
            Bitmap b = onMain(() -> DocVisBack.preview(app, "emu", d, null, T, w, h, () -> { }));
            got = b == null ? null : b.copy(Bitmap.Config.ARGB_8888, false);
            if (got == null) SystemClock.sleep(100);
        }
        Log.i(TAG, "DOC vis background: preview picture " + (got == null ? "none" : got.getWidth() + "x" + got.getHeight())
                + " after " + (SystemClock.elapsedRealtime() - asked) + " ms");
        assertNotNull("the preview's picture of the look arrives", got);
        Bitmap preview = frame(page, d, got, colour, w, h);
        double pd = meanDiff(preview, withLook), planted = meanDiff(preview, words);
        Log.i(TAG, "DOC vis background: preview vs export mean diff " + fmt(pd) + ", vs the words alone " + fmt(planted));
        save(app, preview, "doc-vis-preview.png");
        assertTrue("the preview is the export's picture (mean diff " + fmt(pd) + " against " + fmt(planted) + " for the words alone)",
                pd < planted && pd < 25);
        back.recycle();
    }

    private static Bitmap frame(DocPage page, DocObject d, Bitmap back, int under, int w, int h) {
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        DocItemDraw.drawOnFrame(new Canvas(b), page, d, null, back, under, T, w / 2f, h / 2f, BOX_H, 0f, 1f);
        return b;
    }

    private static double meanDiff(Bitmap a, Bitmap b) {
        int w = a.getWidth(), h = a.getHeight();
        int[] x = new int[w * h], y = new int[w * h];
        a.getPixels(x, 0, w, 0, 0, w, h);
        b.getPixels(y, 0, w, 0, 0, w, h);
        long sum = 0;
        for (int i = 0; i < x.length; i++) {
            for (int s = 0; s < 32; s += 8) sum += Math.abs(((x[i] >>> s) & 0xFF) - ((y[i] >>> s) & 0xFF));
        }
        return sum / (x.length * 4.0);
    }

    private static double covered(Bitmap a) {
        int w = a.getWidth(), h = a.getHeight();
        int[] x = new int[w * h];
        a.getPixels(x, 0, w, 0, 0, w, h);
        int n = 0;
        for (int p : x) if ((p >>> 24) > 0xF0) n++;
        return n / (double) x.length;
    }

    private static String fmt(double v) {
        return String.format(java.util.Locale.ROOT, "%.2f", v);
    }

    private static <T> T onMain(java.util.concurrent.Callable<T> c) throws Exception {
        Object[] out = new Object[1];
        Exception[] err = new Exception[1];
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
            try { out[0] = c.call(); } catch (Exception e) { err[0] = e; }
        });
        if (err[0] != null) throw err[0];
        @SuppressWarnings("unchecked") T t = (T) out[0];
        return t;
    }

    private static void save(Context c, Bitmap b, String name) {
        try {
            File dir = new File(c.getFilesDir(), "avatar-emu");
            dir.mkdirs();
            try (FileOutputStream o = new FileOutputStream(new File(dir, name))) {
                b.compress(Bitmap.CompressFormat.PNG, 100, o);
            }
        } catch (Exception e) {
            Log.w(TAG, "doc picture not saved: " + name, e);
        }
    }
}
