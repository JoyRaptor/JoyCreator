package com.fadcam.doc;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.SystemClock;

import com.fadcam.markdoc.Block;
import com.fadcam.markdoc.DocLook;
import com.fadcam.markdoc.DocLooks;
import com.fadcam.markdoc.DocScroll;
import com.fadcam.markdoc.MdParser;

import java.io.File;
import java.io.FileOutputStream;
import java.util.Arrays;

/**
 * DOC-1 A1 device proof, no screen needed:
 * <pre>adb shell am broadcast -n com.fadcam.beta/com.fadcam.doc.DocDrawProbe [--ei w 1080] [--ei h 1920] [--ez looks true [-e look asset:...]]</pre>
 * Lays out a sample document (headings, lists, tasks, code, a table) at the width, then: the same window drawn twice
 * must give identical pixels; scrolling 3 screens a few px a frame must paint only the strips it enters (no relayout);
 * and the draw time per frame (median, 95th). Logs {@code PROBE doc ...} lines under DocDrawProbe (warn level) and writes them to files/doc/probe[-looks].txt and saves the first
 * window as files/doc/probe.png, and the same window in each of the five looks as files/doc/look-&lt;id&gt;.png. With {@code looks}: E2, the h1/h2 headings wear a TextLab look (the first built-in,
 * or {@code look}): the time to draw every heading picture, then the same checks again (files/doc/probe-looks.png).
 */
public final class DocDrawProbe extends BroadcastReceiver {
    private static final String TAG = "DocDrawProbe";

    @Override
    public void onReceive(Context context, Intent intent) {
        final Context app = context.getApplicationContext();
        final int w = intent.getIntExtra("w", 1080), h = intent.getIntExtra("h", 1920);
        final boolean looks = intent.getBooleanExtra("looks", false);
        final String lookKey = intent.getStringExtra("look");
        final PendingResult done = goAsync();
        new Thread(() -> {
            try {
                OUT.setLength(0);
                run(app, w, h, looks ? headingLooks(app, lookKey) : null);
                flush(app, looks);
            } catch (Throwable t) {
                say("PROBE doc failed " + android.util.Log.getStackTraceString(t));
                flush(app, looks);
            } finally {
                done.finish();
            }
        }, "doc-probe").start();
    }

    /** The minified build strips Log.i (proguard), so each line goes out at warn level and into
     *  files/doc/probe[-looks].txt, which the phone check reads with run-as. */
    private static final StringBuilder OUT = new StringBuilder();

    private static void say(String line) {
        android.util.Log.w(TAG, line);
        synchronized (OUT) { OUT.append(line).append('\n'); }
    }

    private static void flush(Context app, boolean looks) {
        File dir = new File(app.getFilesDir(), "doc");
        //noinspection ResultOfMethodCallIgnored
        dir.mkdirs();
        try (FileOutputStream os = new FileOutputStream(new File(dir, looks ? "probe-looks.txt" : "probe.txt"))) {
            synchronized (OUT) { os.write(OUT.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8)); }
        } catch (java.io.IOException e) {
            android.util.Log.e(TAG, "PROBE doc could not write its result file", e);
        }
    }

    static String sample() {
        StringBuilder sb = new StringBuilder("# Teleprompter test\n\nThe **words** sit near the lens; only the camera is *saved*.\n\n");
        for (int s = 1; s <= 6; s++) {
            sb.append("## Part ").append(s).append("\n\n");
            sb.append("Say this line clearly, then pause for a breath before the next one. A link [here](https://x.y) and `code`.\n\n");
            sb.append("- first point\n- second point\n  - a detail\n- [x] done\n- [ ] to do\n\n");
            sb.append("| Shot | Length | Note |\n|:--|--:|:--:|\n| Wide | 4 s | slow pan |\n| Close | 2 s | smile |\n\n");
            sb.append("```\nlet speed = 1.0\n```\n\n> A quote to read slowly.\n\n---\n\n");
        }
        return sb.toString();
    }

    /** h1 and h2 wear one look: [key] or the first built-in one. */
    private static cc.joycreator.textlab.DocHeadingLooks headingLooks(Context app, String key) throws Exception {
        cc.joycreator.textlab.TitleLook look = null;
        for (cc.joycreator.textlab.TextLookShelf.Item it : cc.joycreator.textlab.TextLookShelf.builtIn(app)) {
            if (key == null || key.equals(it.key)) { look = cc.joycreator.textlab.TitleLook.of(it.key, it.name, it.look.toString()); break; }
        }
        if (look == null) throw new IllegalStateException("no look " + key);
        say("PROBE doc look=" + look.name);
        java.util.Map<Integer, cc.joycreator.textlab.TitleLook> by = new java.util.HashMap<>();
        by.put(1, look);
        by.put(2, look);
        return new cc.joycreator.textlab.DocHeadingLooks(app, by, null);
    }

    private static void run(Context app, int w, int h, cc.joycreator.textlab.DocHeadingLooks looks) throws Exception {
        StringBuilder shelf = new StringBuilder();
        for (DocLookShelf.Item it : DocLookShelf.all(app, true)) shelf.append(it.key).append(it.refused.isEmpty() ? "" : " (refused " + it.refused.size() + ")").append("; ");
        say("PROBE doc shelf " + shelf);
        long t0 = SystemClock.elapsedRealtimeNanos();
        java.util.List<Block> doc = MdParser.parse(sample());
        long t1 = SystemClock.elapsedRealtimeNanos();
        AndroidTextMeasurer m = new AndroidTextMeasurer();
        DocPage lay = DocPage.of(doc, w, DocLooks.cleanDark(), m);
        long t2 = SystemClock.elapsedRealtimeNanos();
        say(String.format(java.util.Locale.ROOT, "PROBE doc parse=%.1fms layout=%.1fms height=%.0f lines=%d (%.1f screens)",
                (t1 - t0) / 1e6, (t2 - t1) / 1e6, lay.layout.height, lay.layout.lines.size(), lay.layout.height / h));

        if (looks != null) {
            long p0 = SystemClock.elapsedRealtimeNanos();
            looks.prepare(lay);
            int heads = 0;
            int drawn = 0;
            for (com.fadcam.markdoc.DocLayout.Line line : lay.layout.lines) {
                int lv = lay.headingLevel(line);
                if (lv <= 0 || lv > 2 || line.runs.isEmpty()) continue;
                heads++;
                StringBuilder t = new StringBuilder();
                for (com.fadcam.markdoc.DocLayout.Run r : line.runs) t.append(r.text);
                if (looks.picture(lv, t.toString().trim(), line.runs.get(0).font.size) != null) drawn++;
            }
            say(String.format(java.util.Locale.ROOT, "PROBE doc looks prepared=%.0fms headingLines=%d", (SystemClock.elapsedRealtimeNanos() - p0) / 1e6, heads));
            say("PROBE doc looks drawn=" + drawn + " of " + heads + " heap=" + (Runtime.getRuntime().maxMemory() >> 20) + "MB");
        }
        DocDrawer d = new DocDrawer(DocDrawer.DEFAULT_STRIP_PX);
        d.setDocument(lay);
        d.setHeadingPictures(looks);
        Bitmap a = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888), b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        float s0 = Math.min(700f, DocScroll.max(lay.layout, h));
        d.draw(new Canvas(a), s0, h);
        d.release();
        d.setDocument(lay);
        d.setHeadingPictures(looks);
        d.draw(new Canvas(b), s0, h);
        boolean same = a.sameAs(b);
        // and the cache-free painting (export path) gives the same window
        // painted 64 px past each edge and cropped, as the strips are: Android draws a soft edge a shade
        // differently where the bitmap's own edge cuts it (emulator DocDrawerTest)
        final int margin = 64;
        Bitmap c = Bitmap.createBitmap(w, h + 2 * margin, Bitmap.Config.ARGB_8888);
        Canvas cc = new Canvas(c);
        cc.translate(0, margin - s0);
        DocDrawer.paintRange(cc, lay, looks, s0 - margin, s0 + h + margin);
        int diff = 0;
        int[] pa = new int[w], pc = new int[w];
        for (int y = 0; y < h; y++) {
            a.getPixels(pa, 0, w, 0, y, w, 1);
            c.getPixels(pc, 0, w, 0, y + margin, w, 1);
            for (int x = 0; x < w; x++) if (pa[x] != pc[x]) diff++;
        }
        say("PROBE doc twice same=" + same + " stripsVsDirect differingPixels=" + diff + " of " + (w * h));
        File dir = new File(app.getFilesDir(), "doc");
        //noinspection ResultOfMethodCallIgnored
        dir.mkdirs();
        try (FileOutputStream os = new FileOutputStream(new File(dir, looks != null ? "probe-looks.png" : "probe.png"))) { a.compress(Bitmap.CompressFormat.PNG, 100, os); }

        if (looks == null) {                                                              // the five looks, same window, for the card
            for (DocLook look : DocLooks.all()) {
                DocDrawer one = new DocDrawer(DocDrawer.DEFAULT_STRIP_PX);
                one.setDocument(DocPage.of(doc, w, look, m));
                Bitmap shot = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
                one.draw(new Canvas(shot), 0, h);
                try (FileOutputStream os = new FileOutputStream(new File(dir, "look-" + look.id + ".png"))) { shot.compress(Bitmap.CompressFormat.PNG, 100, os); }
                one.release();
                shot.recycle();
            }
            say("PROBE doc looks saved=" + DocLooks.IDS);
        }

        // scroll 3 screens at 12 px a frame: time each draw, count strips painted
        float end = Math.min(DocScroll.max(lay.layout, h), 3f * h);
        d.release();
        d.setDocument(lay);
        d.setHeadingPictures(looks);
        Canvas screen = new Canvas(a);
        d.draw(screen, 0, h);   // the first window (strips painted on entry are part of scrolling's cost below)
        int frames = (int) (end / 12f);
        double[] ms = new double[Math.max(1, frames)];
        for (int f = 0; f < frames; f++) {
            long s = SystemClock.elapsedRealtimeNanos();
            d.draw(screen, (f + 1) * 12f, h);
            ms[f] = (SystemClock.elapsedRealtimeNanos() - s) / 1e6;
        }
        double[] sorted = ms.clone();
        Arrays.sort(sorted);
        int expected = (int) Math.ceil((end + h) / DocDrawer.DEFAULT_STRIP_PX) + 1;
        say(String.format(java.util.Locale.ROOT, "PROBE doc scroll frames=%d median=%.2fms p95=%.2fms max=%.2fms strips=%d (at most %d)",
                frames, sorted[sorted.length / 2], sorted[(int) (sorted.length * 0.95)], sorted[sorted.length - 1], d.stripsPainted(), expected));
        d.release();
        a.recycle(); b.recycle(); c.recycle();
        if (looks != null) looks.release();
    }
}
