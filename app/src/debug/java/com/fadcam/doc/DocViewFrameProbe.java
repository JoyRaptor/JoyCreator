package com.fadcam.doc;

import android.app.Activity;
import android.content.Context;
import android.graphics.Canvas;
import android.os.Bundle;
import android.os.Handler;
import android.os.HandlerThread;
import android.view.FrameMetrics;
import android.view.View;
import android.view.Window;
import com.fadcam.markdoc.DocLooks;
import com.fadcam.markdoc.DocScroll;
import com.fadcam.markdoc.MdParser;
import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * DOC-1b: the document drawer's frame time on a real, hardware-drawn view (the A1 gate: a 3-screen scroll under
 * 4 ms median). {@link DocDrawProbe} times strips copied onto a software canvas; this screen scrolls a real view
 * 12 px a frame and reads Android's own frame metrics for each frame: draw (recording, with any strip painted on
 * entry), sync (strip pictures sent to the GPU) and command issue (the GPU work handed over). Their sum is the
 * drawer's cost per frame; total is the whole frame including waiting for vsync.
 *
 * <p>adb shell am start -n com.fadcam.beta/com.fadcam.doc.DocViewFrameProbe [--ez looks true | --ez baseline true]. Lines go out as
 * {@code PROBE docview ...} (warn) and into files/doc/view-probe[-looks].txt; the screen closes itself when done.
 */
public final class DocViewFrameProbe extends Activity {

    private static final String TAG = "DocViewFrameProbe";
    private static final float STEP_PX = 12f;
    private static final int WARM_FRAMES = 10;      // the first frames include the view's own start-up

    private final StringBuilder out = new StringBuilder();
    private final List<double[]> frames = new ArrayList<>();   // draw, sync, command, total (ms)
    private HandlerThread metricsThread;
    private Window.OnFrameMetricsAvailableListener listener;
    private boolean looks;
    /** No drawer: one ready full-screen picture moved each frame, the phone's own floor for this scroll. */
    private boolean baseline;
    /** DocDrawer.setPaintAhead: strips about to show painted on a worker thread (the hosts' setting). Default on. */
    private boolean ahead;
    private volatile boolean measuring;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        looks = getIntent().getBooleanExtra("looks", false);
        baseline = getIntent().getBooleanExtra("baseline", false);
        if (baseline) looks = false;
        ahead = getIntent().getBooleanExtra("ahead", true);
        Scroller view = new Scroller(this);
        setContentView(view);
        metricsThread = new HandlerThread("doc-frame-metrics");
        metricsThread.start();
        listener = (window, m, dropped) -> {
            if (!measuring) return;
            double draw = m.getMetric(FrameMetrics.DRAW_DURATION) / 1e6;
            double sync = m.getMetric(FrameMetrics.SYNC_DURATION) / 1e6;
            double cmd = m.getMetric(FrameMetrics.COMMAND_ISSUE_DURATION) / 1e6;
            double total = m.getMetric(FrameMetrics.TOTAL_DURATION) / 1e6;
            synchronized (frames) { frames.add(new double[] {draw, sync, cmd, total}); }
        };
        getWindow().addOnFrameMetricsAvailableListener(listener, new Handler(metricsThread.getLooper()));
    }

    private void say(String line) {
        android.util.Log.w(TAG, line);
        out.append(line).append('\n');
    }

    private void finishProbe(Scroller v, float end) {
        measuring = false;
        // frame metrics arrive a frame or two late: read them after the last frames have reported
        v.postDelayed(() -> {
            double[][] f;
            synchronized (frames) { f = frames.toArray(new double[0][]); }
            int n = Math.max(0, f.length - WARM_FRAMES);
            double[] draw = new double[n], sync = new double[n], cmd = new double[n], work = new double[n], total = new double[n];
            int janky = 0;
            for (int i = 0; i < n; i++) {
                double[] r = f[i + WARM_FRAMES];
                draw[i] = r[0]; sync[i] = r[1]; cmd[i] = r[2]; work[i] = r[0] + r[1] + r[2]; total[i] = r[3];
                if (r[3] > 16.7) janky++;
            }
            say(String.format(java.util.Locale.ROOT, "PROBE docview view=%dx%d scrolled=%.0fpx (%.1f screens) frames=%d looks=%s baseline=%s ahead=%s",
                    v.getWidth(), v.getHeight(), end, end / Math.max(1, v.getHeight()), n, looks, baseline, ahead));
            StringBuilder csv = new StringBuilder("frame,draw,sync,command,total\n");
            for (int i = 0; i < f.length; i++) csv.append(i).append(',').append(f[i][0]).append(',').append(f[i][1]).append(',')
                    .append(f[i][2]).append(',').append(f[i][3]).append('\n');
            writeFile("view-frames-" + mode() + ".csv", csv.toString());
            say(String.format(java.util.Locale.ROOT, "PROBE docview draw median=%.2fms p95=%.2fms | sync median=%.2fms p95=%.2fms | command median=%.2fms p95=%.2fms",
                    med(draw), p95(draw), med(sync), p95(sync), med(cmd), p95(cmd)));
            say(String.format(java.util.Locale.ROOT, "PROBE docview work (draw+sync+command) median=%.2fms p95=%.2fms max=%.2fms; total median=%.2fms; over 16.7ms: %d of %d; strips painted=%d",
                    med(work), p95(work), max(work), med(total), janky, n, v.drawer.stripsPainted()));
            say("PROBE docview gate work median under 4 ms: " + (n > 0 && med(work) < 4.0 ? "PASS" : "FAIL"));
            write();
            v.drawer.release();
            if (v.headings != null) v.headings.release();          // the next run starts clean
            finish();
        }, 500);
    }

    private void write() {
        writeFile("view-probe-" + mode() + ".txt", out.toString());
    }

    /** baseline, plain or looks, with -inframe when strips are painted inside the frame that shows them (the old way). */
    private String mode() {
        return (baseline ? "baseline" : looks ? "looks" : "plain") + (!ahead && !baseline ? "-inframe" : "");
    }

    private void writeFile(String name, String text) {
        File dir = new File(getFilesDir(), "doc");
        //noinspection ResultOfMethodCallIgnored
        dir.mkdirs();
        try (FileOutputStream os = new FileOutputStream(new File(dir, name))) {
            os.write(text.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        } catch (java.io.IOException e) {
            android.util.Log.e(TAG, "PROBE docview could not write " + name, e);
        }
    }

    @Override
    protected void onDestroy() {
        if (listener != null) getWindow().removeOnFrameMetricsAvailableListener(listener);
        if (metricsThread != null) metricsThread.quitSafely();
        super.onDestroy();
    }

    private static double med(double[] a) { if (a.length == 0) return 0; double[] s = a.clone(); Arrays.sort(s); return s[s.length / 2]; }
    private static double p95(double[] a) { if (a.length == 0) return 0; double[] s = a.clone(); Arrays.sort(s); return s[(int) (s.length * 0.95)]; }
    private static double max(double[] a) { double m = 0; for (double x : a) m = Math.max(m, x); return m; }

    /** The document drawn by the shared drawer, scrolled a step each frame once it is laid out. */
    private final class Scroller extends View {
        final DocDrawer drawer = new DocDrawer(DocDrawer.DEFAULT_STRIP_PX);
        DocPage page;
        cc.joycreator.textlab.DocHeadingLooks headings;
        float scroll, end;
        android.graphics.Bitmap still;
        boolean started;

        Scroller(Context c) { super(c); }

        @Override
        protected void onSizeChanged(int w, int h, int ow, int oh) {
            if (w <= 0 || h <= 0 || page != null) return;
            try {
                page = DocPage.of(MdParser.parse(DocDrawProbe.sample()), w, DocLooks.cleanDark(), new AndroidTextMeasurer());
                if (looks) {
                    headings = DocDrawProbe.headingLooks(getContext().getApplicationContext(), null);
                    headings.prepare(page);
                }
            } catch (Exception e) {
                say("PROBE docview failed " + android.util.Log.getStackTraceString(e));
                write();
                finish();
                return;
            }
            drawer.setDocument(page);
            drawer.setHeadingPictures(headings);
            drawer.setPaintAhead(ahead);
            if (baseline) {                       // the first window painted once, then only moved: no strips, no text
                still = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888);
                drawer.draw(new Canvas(still), 0, h);
                drawer.release();
            }
            end = Math.min(DocScroll.max(page.layout, h), 3f * h);
            say(String.format(java.util.Locale.ROOT, "PROBE docview laid out height=%.0f (%.1f screens) heap=%dMB",
                    page.layout.height, page.layout.height / h, Runtime.getRuntime().maxMemory() >> 20));
        }

        @Override
        protected void onDraw(Canvas c) {
            if (page == null) return;
            if (still != null) {
                c.drawColor(0xFF000000);
                c.drawBitmap(still, 0, -(scroll % getHeight()), null);
                c.drawBitmap(still, 0, getHeight() - (scroll % getHeight()), null);
            } else drawer.draw(c, scroll, getHeight());
            if (!started) {                       // the first window is on screen: start scrolling and measuring
                started = true;
                measuring = true;
            } else if (scroll >= end) {
                finishProbe(this, end);
                return;
            } else {
                scroll = Math.min(end, scroll + STEP_PX);
            }
            postInvalidateOnAnimation();
        }
    }
}
