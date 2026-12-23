package com.fadcam.ui.faditor.doc;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.Handler;
import android.os.Looper;
import android.view.View;

import com.fadcam.FLog;
import com.fadcam.doc.DocDrawer;
import com.fadcam.doc.DocPage;
import com.fadcam.ui.faditor.model.DocObject;

import java.io.File;
import java.io.FileOutputStream;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * DOC-1j/k device proof (emulator script doc_studio.sh): a Studio document object read from the Joy Creator folder through
 * the real {@link DocPages}, its Scroll keyed top to bottom over 5 s (zoom and aspect keyed too), drawn at 0, 2.5 and 5 s by
 * the PREVIEW's view ({@link DocBoxView}, strips) and by the EXPORT's routine ({@link DocItemDraw#drawOnFrame}, direct) at
 * the same box size. Pixel for pixel at scale 1, and within a small mean difference at a phone preview's smaller scale.
 * A planted fault (the export drawn at another moment than the preview) must differ, or the comparison proves nothing.
 * <pre>adb shell am broadcast -n com.fadcam.beta/com.fadcam.ui.faditor.doc.DocStudioProbe -e rel zzDOCSTUDIO.md</pre>
 * Logs {@code PROBE docstudio CHECK <name>: PASS|FAIL ...} under DocStudioProbe; pictures in files/doc/studio-*.png.
 */
public final class DocStudioProbe extends BroadcastReceiver {
    private static final String TAG = "DocStudioProbe";

    @Override
    public void onReceive(Context context, Intent intent) {
        final Context app = context.getApplicationContext();
        final String rel = intent.getStringExtra("rel");
        final PendingResult done = goAsync();
        new Thread(() -> {
            try {
                if (intent.getBooleanExtra("heads", false)) heads(app, rel);
                else run(app, rel == null ? "zzDOCSTUDIO.md" : rel);
            } catch (Throwable t) {
                FLog.e(TAG, "PROBE docstudio failed", t);
            } finally {
                done.finish();
            }
        }, "doc-studio-probe").start();
    }

    private static void check(boolean ok, String what) {
        FLog.i(TAG, "PROBE docstudio CHECK " + what + ": " + (ok ? "PASS" : "FAIL"));
    }

    /** Every heading look on a dark and on a light page, on one sheet: which titles are lost on which page. */
    private static void heads(Context app, String rel) throws Exception {
        java.util.List<cc.joycreator.textlab.TextLookShelf.Item> shelf = cc.joycreator.textlab.TextLookShelf.builtIn(app);
        String[] pagesWorn = {"builtin:clean-dark", "builtin:paper"};
        int w = 450, h = 300, cell = 130, across = 4, rows = (shelf.size() + across - 1) / across;
        Bitmap sheet = Bitmap.createBitmap(w * across, cell * rows * 2, Bitmap.Config.ARGB_8888);
        android.graphics.Canvas c = new android.graphics.Canvas(sheet);
        for (int p = 0; p < 2; p++) for (int i = 0; i < shelf.size(); i++) {
            cc.joycreator.textlab.TextLookShelf.Item it = shelf.get(i);
            DocObject d = new DocObject(rel);
            d.lookKey = pagesWorn[p];
            d.set(DocObject.ASPECT, 1.5f);
            d.headingLook = cc.joycreator.textlab.TitleLook.of(it.key, it.name, it.look.toString());
            DocPages ex = new DocPages(app, true);
            DocPage page = ex.load(d);
            if (page != null) {
                Bitmap b = export(page, d, ex.headings(d), 0, h);
                android.graphics.Rect top = new android.graphics.Rect(0, 0, w, cell);
                android.graphics.Rect to = new android.graphics.Rect(top);
                to.offset(w * (i % across), cell * (i / across + p * rows));
                c.drawBitmap(b, top, to, null);
                // the title's own band must hold something other than the page
                int paper = b.getPixel(2, h - 2), other = 0, band = 55;
                for (int y = 0; y < band; y += 2) for (int x = 0; x < w; x += 2) if (far(b.getPixel(x, y), paper)) other++;
                check(other * 4 > w * band * 0.03, it.name + " shows its title on " + pagesWorn[p] + " (" + other * 400 / (w * band) + "% of its band)");
            }
            ex.release();
        }
        save(app, "studio-heads-sheet", sheet);
        FLog.i(TAG, "PROBE docstudio done (" + shelf.size() + " heading looks on two pages)");
    }

    private static boolean far(int a, int b) {
        return Math.abs((a >> 16 & 255) - (b >> 16 & 255)) + Math.abs((a >> 8 & 255) - (b >> 8 & 255)) + Math.abs((a & 255) - (b & 255)) > 60;
    }

    private static void run(Context app, String rel) throws Exception {
        DocObject d = new DocObject(rel);
        d.keyAt(DocObject.PROGRESS, 0, 0f);
        d.keyAt(DocObject.PROGRESS, 5000, 1f);
        DocPages pages = new DocPages(app);
        DocPage page = pages.load(d);
        check(page != null, "the document is read from the folder (" + rel + ")");
        if (page == null) return;
        FLog.i(TAG, "PROBE docstudio page " + page.layout.width + " x " + page.layout.height + ", " + page.layout.headings.size() + " headings");

        long[] times = {0, 2500, 5000};
        // scale 1: the box is exactly the window in document px (a portrait 0.75 window of a 960 px page = 1280 tall)
        float boxH1 = page.layout.width / DocObject.DEFAULT_ASPECT;
        Bitmap[] prev = new Bitmap[3], exp = new Bitmap[3];
        for (int i = 0; i < 3; i++) {
            prev[i] = preview(app, page, d, times[i], boxH1);
            exp[i] = export(page, d, times[i], boxH1);
            double diff = meanDiff(prev[i], exp[i]);
            int same = samePixels(prev[i], exp[i]);
            check(diff < 0.1 && same >= 99, "preview = export at " + times[i] + " ms, scale 1 (mean diff " + fmt(diff) + ", " + same + "% identical)");
            save(app, "studio-preview-" + times[i], prev[i]);
            save(app, "studio-export-" + times[i], exp[i]);
        }
        check(meanDiff(exp[0], exp[2]) > 5, "the window moves: 0 s and 5 s differ (mean diff " + fmt(meanDiff(exp[0], exp[2])) + ")");
        double planted = meanDiff(prev[2], exp[0]);
        check(planted > 5, "planted fault caught: an export drawn at 0 s against the preview at 5 s differs (mean diff " + fmt(planted) + ")");

        // a phone preview's smaller box: the strips are scaled down, the export paints direct; same window, close pixels
        float boxHs = boxH1 * 0.5f;
        for (long t : times) {
            double diff = meanDiff(preview(app, page, d, t, boxHs), export(page, d, t, boxHs));
            check(diff < 6, "preview close to export at " + t + " ms, half scale (mean diff " + fmt(diff) + ")");
        }

        // zoom and aspect keyed: still the same window on both sides
        DocObject z = d.copy();
        z.keyAt(DocObject.ZOOM, 0, 1f);
        z.keyAt(DocObject.ZOOM, 5000, 2f);
        z.keyAt(DocObject.ASPECT, 0, 0.75f);
        z.keyAt(DocObject.ASPECT, 5000, 1.5f);
        double dz = meanDiff(preview(app, page, z, 2500, boxH1), export(page, z, 2500, boxH1));
        check(dz < 6, "zoom and aspect keyed: preview close to export at 2.5 s (mean diff " + fmt(dz) + ")");
        check(prevWidth(page, z, 5000, boxH1) == Math.round(boxH1 * 1.5f), "aspect key widens the box at 5 s");

        // background off: the page colour is gone, the words stay
        DocObject clear = d.copy();
        clear.background = false;
        DocPage cp = pages.load(clear);
        Bitmap cb = cp == null ? null : export(cp, clear, 0, boxH1);
        check(cb != null && alphaShare(cb) < 0.5, "background off: most of the box is see-through (" + (cb == null ? "-" : fmt(alphaShare(cb) * 100)) + "% covered)");
        check(alphaShare(exp[0]) > 0.99, "background on: the page covers the box");

        // DOC-1m: the first built-in TextLab look on the headings. The export's pages draw every heading first; the
        // preview bakes the same pictures into its strips. Same window, same pixels; and the look must show.
        // A phone-sized heap is needed for TextLab's letters and VisLab's pictures: the stock cloud emulator gives an app
        // 16 MB, where both run out of memory. There they are skipped (said so), and proven by the instrumented tests on
        // the avatar emulator's Pixel 4 (576 MB): DocDrawerTest.headingLooksMatchBetweenStripsAndDirect, DocVisBackTest.
        long heapMb = Runtime.getRuntime().maxMemory() >> 20;
        boolean roomy = heapMb >= 64;
        if (!roomy) FLog.i(TAG, "PROBE docstudio SKIP heading looks and VisLab background: app heap " + heapMb
                + " MB (see DocDrawerTest and DocVisBackTest on the avatar emulator)");
        java.util.List<cc.joycreator.textlab.TextLookShelf.Item> shelf = roomy ? cc.joycreator.textlab.TextLookShelf.builtIn(app)
                : java.util.Collections.emptyList();
        if (!roomy) {
            // skipped: said above
        } else if (shelf.isEmpty()) {
            check(false, "heading look: the TextLab shelf has a look");
        } else {
            cc.joycreator.textlab.TextLookShelf.Item first = shelf.get(0);
            DocObject hd = d.copy();
            hd.headingLook = cc.joycreator.textlab.TitleLook.of(first.key, first.name, first.look.toString());
            DocPages ex = new DocPages(app, true);
            long h0 = android.os.SystemClock.elapsedRealtime();
            DocPage hp = ex.load(hd);
            long hMs = android.os.SystemClock.elapsedRealtime() - h0;
            cc.joycreator.textlab.DocHeadingLooks hh = ex.headings(hd);
            check(hp != null && hh != null, "heading look: the export's page and its heading pictures (" + first.name + ", " + hMs + " ms, app heap limit "
                    + (Runtime.getRuntime().maxMemory() >> 20) + " MB: TextLab's letters need more than this emulator's 16)");
            if (hp != null && hh != null) {
                Bitmap he = export(hp, hd, hh, 0, boxH1), hv = preview(app, hp, hd, hh, 0, boxH1);
                double hdiff = meanDiff(hv, he);
                int hsame = samePixels(hv, he);
                check(hdiff < 0.1 && hsame >= 99, "heading look: preview = export at 0 ms (mean diff " + fmt(hdiff) + ", " + hsame + "% identical)");
                double shows = meanDiff(he, export(hp, hd, null, 0, boxH1));
                check(shows > 0.3, "heading look shows: the looked page differs from the plain one (mean diff " + fmt(shows) + ")");
                save(app, "studio-heads-preview-0", hv);
                save(app, "studio-heads-export-0", he);
            }
            ex.release();
        }

        // DOC-1m: a VisLab look behind the words. The export waits for the look's picture of the moment at box size; the
        // preview asks, then draws its newest picture once it is in. The look must show, cover the box, and the preview
        // must be the same picture (VisLab draws it smaller for the preview, so close, not identical).
        if (roomy) visBackground(app, pages, d, boxH1);

        // time per preview frame while it scrolls (strips placed only)
        DocBoxView v = onMain(() -> new DocBoxView(app));
        int w = Math.round(boxHs * DocObject.DEFAULT_ASPECT), h = Math.round(boxHs);
        Bitmap frame = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas fc = new Canvas(frame);
        v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
        v.layout(0, 0, w, h);
        v.setPage(page);
        long[] ns = new long[150];
        for (int i = 0; i < ns.length; i++) {
            v.bind(d, i * 33L, "probe", i * 33L, null);
            long t0 = System.nanoTime();
            v.draw(fc);
            ns[i] = System.nanoTime() - t0;
        }
        java.util.Arrays.sort(ns);
        FLog.i(TAG, "PROBE docstudio frame ms median " + fmt(ns[ns.length / 2] / 1e6) + " p95 " + fmt(ns[ns.length * 95 / 100] / 1e6));
        FLog.i(TAG, "PROBE docstudio done");
    }

    private static void visBackground(Context app, DocPages pages, DocObject d, float boxH) throws Exception {
        com.fadcam.vislab.room.VisLabSession vs = onMain(() -> com.fadcam.vislab.room.VisLabSession.get(app));
        for (int i = 0; i < 100 && !vs.isLoaded(); i++) Thread.sleep(100);
        java.util.List<String> ids = vs.lookIds();
        if (ids.isEmpty()) {
            check(false, "VisLab background: VisLab has a look");
            return;
        }
        DocObject vd = d.copy();
        vd.visLook = ids.get(0);
        DocPage vp = pages.load(vd);
        check(vp != null && vp != pages.load(d), "VisLab background: the page is laid out clear of its own colour (" + vd.visLook + ")");
        if (vp == null) return;
        long t = 2500;
        DocWindow win = DocWindow.at(vp.layout, vd, boxH, t);
        int w = Math.round(win.boxW), h = Math.round(boxH);
        Bitmap back = com.fadcam.ui.faditor.doc.DocVisBack.export(app, "probe", vd, null, t, w, h, null);
        check(back != null, "VisLab background: the export's picture of the look at " + t + " ms is drawn (" + w + "x" + h + ")");
        if (back == null) return;
        int under = pages.underColour(vd);
        check((under >>> 24) == 0xFF, "VisLab background: the page colour goes under the look (" + Integer.toHexString(under) + ")");
        Bitmap ve = export(vp, vd, null, back, under, t, boxH);
        Bitmap words = export(vp, vd, null, null, under, t, boxH);
        double shows = meanDiff(ve, words);
        check(shows > 3, "VisLab background shows: behind the words differs from the words alone (mean diff " + fmt(shows) + ")");
        check(alphaShare(ve) > 0.99, "VisLab background on the page colour covers the box (" + fmt(alphaShare(ve) * 100) + "% covered)");
        DocObject onVideo = vd.copy();
        onVideo.background = false;
        DocPage op = pages.load(onVideo);
        Bitmap ov = op == null ? null : export(op, onVideo, null, back, pages.underColour(onVideo), t, boxH);
        check(ov != null && pages.underColour(onVideo) == 0 && alphaShare(ov) < alphaShare(ve),
                "Page background off: the look sits on the video, no page colour under it (" + (ov == null ? "-" : fmt(alphaShare(ov) * 100)) + "% covered)");
        // the preview: ask until the picture of this moment is in (StudioVis draws it on its own thread)
        DocBoxView v = onMain(() -> new DocBoxView(app));
        v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
        v.layout(0, 0, w, h);
        v.setPage(vp);
        v.setUnderColour(under);
        v.bind(vd, t, "probe", t, null);
        Bitmap got = null;
        long asked = android.os.SystemClock.elapsedRealtime();
        for (int i = 0; i < 600 && got == null; i++) {   // up to 60 s: an emulator's software GPU is slow
            got = onMain(() -> com.fadcam.ui.faditor.doc.DocVisBack.preview(app, "probe", vd, null, t, w, h, () -> { }));
            if (got == null) Thread.sleep(100);
        }
        check(got != null, "VisLab background: the preview's picture of the look arrives ("
                + (android.os.SystemClock.elapsedRealtime() - asked) + " ms)");
        Bitmap vv = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        onMain(() -> { v.draw(new Canvas(vv)); return null; });
        double pd = meanDiff(vv, ve), planted = meanDiff(vv, words);
        check(pd < planted && pd < 25, "VisLab background: the preview is the export's picture (mean diff " + fmt(pd)
                + ", against the words alone " + fmt(planted) + ")");
        save(app, "studio-vis-preview", vv);
        save(app, "studio-vis-export", ve);
        back.recycle();
    }

    private static int prevWidth(DocPage page, DocObject d, long t, float boxH) {
        return Math.round(DocWindow.at(page.layout, d, boxH, t).boxW);
    }

    /** The preview's view at box size, drawn into a bitmap (strips through the shared drawer). */
    private static Bitmap preview(Context app, DocPage page, DocObject d, long t, float boxH) throws Exception {
        return preview(app, page, d, null, t, boxH);
    }

    private static Bitmap preview(Context app, DocPage page, DocObject d, DocDrawer.HeadingPictures heads, long t, float boxH)
            throws Exception {
        DocWindow win = DocWindow.at(page.layout, d, boxH, t);
        int w = Math.round(win.boxW), h = Math.round(boxH);
        DocBoxView v = onMain(() -> new DocBoxView(app));
        v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
        v.layout(0, 0, w, h);
        v.setHeadings(heads);
        v.setPage(page);
        v.bind(d, t, "probe", t, null);
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        v.draw(new Canvas(b));
        return b;
    }

    /** The export's routine for the same box, centred on a frame exactly the box's size, then the box read back. */
    private static Bitmap export(DocPage page, DocObject d, long t, float boxH) {
        return export(page, d, null, t, boxH);
    }

    private static Bitmap export(DocPage page, DocObject d, DocDrawer.HeadingPictures heads, long t, float boxH) {
        return export(page, d, heads, null, 0, t, boxH);
    }

    private static Bitmap export(DocPage page, DocObject d, DocDrawer.HeadingPictures heads, Bitmap back, int under, long t,
                                 float boxH) {
        DocWindow win = DocWindow.at(page.layout, d, boxH, t);
        int w = Math.round(win.boxW), h = Math.round(boxH);
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        DocItemDraw.drawOnFrame(new Canvas(b), page, d, heads, back, under, t, w / 2f, h / 2f, boxH, 0f, 1f);
        return b;
    }

    private static <T> T onMain(java.util.concurrent.Callable<T> c) throws Exception {
        final Object[] out = new Object[1];
        final Exception[] err = new Exception[1];
        CountDownLatch l = new CountDownLatch(1);
        new Handler(Looper.getMainLooper()).post(() -> {
            try { out[0] = c.call(); } catch (Exception e) { err[0] = e; } finally { l.countDown(); }
        });
        l.await(10, TimeUnit.SECONDS);
        if (err[0] != null) throw err[0];
        @SuppressWarnings("unchecked") T t = (T) out[0];
        return t;
    }

    private static double meanDiff(Bitmap a, Bitmap b) {
        int w = Math.min(a.getWidth(), b.getWidth()), h = Math.min(a.getHeight(), b.getHeight());
        int[] pa = new int[w], pb = new int[w];
        long sum = 0;
        for (int y = 0; y < h; y++) {
            a.getPixels(pa, 0, w, 0, y, w, 1);
            b.getPixels(pb, 0, w, 0, y, w, 1);
            for (int x = 0; x < w; x++) {
                int p = pa[x], q = pb[x];
                sum += Math.abs(((p >> 16) & 255) - ((q >> 16) & 255)) + Math.abs(((p >> 8) & 255) - ((q >> 8) & 255))
                        + Math.abs((p & 255) - (q & 255)) + Math.abs((p >>> 24) - (q >>> 24));
            }
        }
        return sum / (4.0 * w * h);
    }

    private static int samePixels(Bitmap a, Bitmap b) {
        int w = Math.min(a.getWidth(), b.getWidth()), h = Math.min(a.getHeight(), b.getHeight());
        int[] pa = new int[w], pb = new int[w];
        long same = 0;
        for (int y = 0; y < h; y++) {
            a.getPixels(pa, 0, w, 0, y, w, 1);
            b.getPixels(pb, 0, w, 0, y, w, 1);
            for (int x = 0; x < w; x++) if (pa[x] == pb[x]) same++;
        }
        return (int) (same * 100 / ((long) w * h));
    }

    /** Share of pixels that are mostly opaque. */
    private static double alphaShare(Bitmap b) {
        int w = b.getWidth(), h = b.getHeight();
        int[] p = new int[w];
        long n = 0;
        for (int y = 0; y < h; y++) {
            b.getPixels(p, 0, w, 0, y, w, 1);
            for (int x = 0; x < w; x++) if ((p[x] >>> 24) > 200) n++;
        }
        return n / (double) ((long) w * h);
    }

    private static String fmt(double v) {
        return String.format(java.util.Locale.US, "%.2f", v);
    }

    private static void save(Context app, String name, Bitmap b) {
        try {
            File dir = new File(app.getFilesDir(), "doc");
            if (!dir.isDirectory() && !dir.mkdirs()) return;
            try (FileOutputStream o = new FileOutputStream(new File(dir, name + ".png"))) {
                b.compress(Bitmap.CompressFormat.PNG, 100, o);
            }
        } catch (Exception e) {
            FLog.w(TAG, "picture not saved: " + name, e);
        }
    }
}
