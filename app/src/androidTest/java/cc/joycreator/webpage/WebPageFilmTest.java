package cc.joycreator.webpage;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.os.SystemClock;
import android.util.Log;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.fadcam.R;
import com.fadcam.doc.DocPage;
import com.fadcam.ui.faditor.doc.DocBoxView;
import com.fadcam.ui.faditor.doc.DocDrawerTabs;
import com.fadcam.ui.faditor.doc.DocItemDraw;
import com.fadcam.ui.faditor.doc.DocPages;
import com.fadcam.ui.faditor.export.ExportService;
import com.fadcam.ui.faditor.export.ExportSheetParts;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.DocObject;
import com.fadcam.ui.faditor.model.ExportSettings;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.TextOverlayItem;
import com.fadcam.ui.faditor.project.ProjectStorage;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;

import cc.joycreator.web.WebDoor;

/**
 * P120 from the pasted link to the film: the screen saves a page this test serves, a tap picks a sentence, the server is shut,
 * and the glide with its marker is drawn by the preview's view and by the export's routine at the same moments. Pictures in
 * files/avatar-emu/webfilm_*.png. Run: {@code tools/cloud-build.ps1 avatar-emu <ref> cc.joycreator.webpage.WebPageFilmTest}.
 */
@RunWith(AndroidJUnit4.class)
public class WebPageFilmTest {

    private static final String TAG = "AvatarEmu", QUOTE = "The sea keeps no footprints.";

    private final Instrumentation in = InstrumentationRegistry.getInstrumentation();
    private final AtomicInteger asked = new AtomicInteger();
    private final FaditorProject project = new FaditorProject("TEST webfilm");
    private Context app;
    private ServerSocket server;
    private File dir;
    private Activity screen;

    @Before public void open() throws Exception {
        app = in.getTargetContext();
        dir = new ProjectStorage(app).projectDir(project.getId());
        wipe(dir);
        dir.mkdirs();
        server = new ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"));
        WebDoor.standInPort = server.getLocalPort();
        Thread t = new Thread(() -> {
            while (!server.isClosed()) {
                try (Socket s = server.accept()) {
                    asked.incrementAndGet();
                    ByteArrayOutputStream b = new ByteArrayOutputStream();
                    for (int c; (c = s.getInputStream().read()) >= 0; ) {
                        b.write(c);
                        if (c == '\n' && b.toString("ISO-8859-1").endsWith("\r\n\r\n")) break;
                    }
                    boolean good = b.toString("ISO-8859-1").startsWith("GET /sea");
                    byte[] body = (good ? page() : "no").getBytes(StandardCharsets.UTF_8);
                    s.getOutputStream().write(("HTTP/1.1 " + (good ? "200 OK" : "404 Not Found") + "\r\nContent-Type: text/html; charset=utf-8\r\nContent-Length: "
                            + body.length + "\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
                    s.getOutputStream().write(body);
                } catch (Exception e) { /* shut, or it left */ }
            }
        });
        t.setDaemon(true);
        t.start();
    }

    @After public void close() throws Exception {
        WebDoor.standInPort = -1;
        server.close();
        if (screen != null) in.runOnMainSync(screen::finish);
        wipe(dir);
    }

    private static void wipe(File f) {
        File[] all = f.listFiles();
        if (all != null) for (File k : all) wipe(k);
        f.delete();
    }

    private static String page() {
        StringBuilder b = new StringBuilder("<!DOCTYPE html><html><head><meta name=viewport content='width=device-width'><title>What the sea keeps</title><style>"
                + "body{margin:0;font:18px/1.55 serif;color:#1b1b1b;background:#fbf7ef}main{padding:28px 22px}h1{font:700 32px/1.15 sans-serif;color:#123a5a}"
                + "h2{font:700 22px sans-serif;color:#123a5a}</style></head><body><main><h1>What the sea keeps</h1>");
        for (int i = 1; i <= 24; i++) {
            if (i == 14) b.append("<h2>On the shore</h2><p>Dr. Lee went down to the water before anyone was up. <b>The sea</b> keeps <i>no footprints.</i> By noon the sand was smooth again.</p>");
            b.append("<p>Note ").append(i).append(". The boats wait for the tide, as they did the day before. Nobody hurries them, and nothing is lost by it.</p>");
        }
        return b.append("</main></body></html>").toString();
    }

    private <T> T onMain(Supplier<T> s) {
        Object[] got = new Object[1];
        in.runOnMainSync(() -> got[0] = s.get());
        @SuppressWarnings("unchecked") T t = (T) got[0];
        return t;
    }

    private static <T extends View> T find(View v, Class<T> kind, String words) {
        if (kind.isInstance(v) && v.isShown() && (words == null || v instanceof TextView && words.contentEquals(((TextView) v).getText()))) return kind.cast(v);
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) {
            T t = find(((ViewGroup) v).getChildAt(i), kind, words);
            if (t != null) return t;
        }
        return null;
    }

    private <T extends View> T wait(Class<T> kind, String words) {
        for (int i = 0; i < 600; i++) {
            T t = onMain(() -> find(screen.getWindow().getDecorView(), kind, words));
            if (t != null) return t;
            SystemClock.sleep(100);
        }
        throw new AssertionError("not on the screen: " + kind.getSimpleName() + " " + words);
    }

    private void press(int words) {
        View v = wait(TextView.class, app.getString(words));
        assertTrue("it can be pressed: " + app.getString(words), v.isEnabled());
        in.runOnMainSync(v::performClick);
    }

    private void shot(String name) throws Exception {
        in.waitForIdleSync();
        SystemClock.sleep(700);
        picture(name, in.getUiAutomation().takeScreenshot());
    }

    private void picture(String name, Bitmap b) throws Exception {
        assertNotNull(name, b);
        File d = new File(app.getFilesDir(), "avatar-emu");
        d.mkdirs();
        try (FileOutputStream o = new FileOutputStream(new File(d, "webfilm_" + name + ".png"))) { b.compress(Bitmap.CompressFormat.PNG, 100, o); }
    }

    private void link(String s) {
        EditText e = wait(EditText.class, null);
        in.runOnMainSync(() -> e.setText(s));
    }

    private void start() {
        screen = in.startActivitySync(WebPageActivity.intent(app, project.getId()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    }

    /** A finger on the quote. */
    private void tapQuote(WebPageView v, WebPageFile f, int n) {
        ScrollView s = (ScrollView) v.getParent();
        in.runOnMainSync(() -> s.scrollTo(0, Math.max(0, v.top(n) - s.getHeight() / 3)));
        in.waitForIdleSync();
        int[] at = new int[2];
        in.runOnMainSync(() -> v.getLocationOnScreen(at));
        float k = v.getWidth() / (float) WebPageFile.WIDTH;
        int[] box = f.sentence(n).boxes.get(0);
        float x = at[0] + (box[0] + box[2] / 2f) * k, y = at[1] + (box[1] + box[3] / 2f) * k;
        long t = SystemClock.uptimeMillis();
        for (int a : new int[]{MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP}) {
            MotionEvent e = MotionEvent.obtain(t, SystemClock.uptimeMillis(), a, x, y, 0);
            e.setSource(android.view.InputDevice.SOURCE_TOUCHSCREEN);
            in.getUiAutomation().injectInputEvent(e, true);
        }
        in.waitForIdleSync();
    }

    private static int quote(WebPageFile f) {
        for (int n = 0; n < f.sentences(); n++) if (f.words(n).equals(QUOTE)) return n;
        return -1;
    }

    /** Link, page, tap, done: the object the screen hands back. */
    private DocObject throughTheScreen(boolean pictures) throws Exception {
        Instrumentation.ActivityMonitor m = in.addMonitor(WebPageActivity.class.getName(), null, false);
        start();
        in.removeMonitor(m);
        if (pictures) shot("1_link");
        link("http://127.0.0.1:" + server.getLocalPort() + "/sea");   // (without http it is asked for protected, which this server cannot)
        press(R.string.web_page_save);
        WebPageView v = wait(WebPageView.class, null);
        if (pictures) shot("2_page");
        File[] held = new File(app.getCacheDir(), "webpage").listFiles();
        assertEquals("the page waits in the cache", 1, held.length);
        assertFalse("not in the project before the person is done", new File(dir, "assets").exists());
        WebPageFile f = new WebPageFile(held[0]);
        int n = quote(f);
        tapQuote(v, f, n);
        assertEquals("the tap picks the quote", n, (int) onMain(v::picked));
        if (pictures) shot("3_picked");
        press(R.string.web_page_pick_done);
        File[] kept = null;
        for (int i = 0; i < 50 && (kept == null || kept.length == 0); i++) { SystemClock.sleep(100); kept = new File(dir, "assets").listFiles(); }
        assertNotNull("the page is in the project", kept);
        assertEquals(1, kept.length);
        assertEquals("and no longer in the cache", 0, new File(app.getCacheDir(), "webpage").list().length);
        Intent said = new Intent().putExtra("name", kept[0].getName()).putExtra("sentence", n).putExtra("title", f.title);
        DocObject d = WebPageActivity.made(said, dir);
        assertNotNull(d);
        assertEquals("What the sea keeps", WebPageActivity.title(said));
        return d;
    }

    private static double far(Bitmap a, Bitmap b) {
        assertEquals(a.getWidth() + "x" + a.getHeight(), b.getWidth() + "x" + b.getHeight());
        int w = a.getWidth(), h = a.getHeight();
        int[] x = new int[w * h], y = new int[w * h];
        a.getPixels(x, 0, w, 0, 0, w, h);
        b.getPixels(y, 0, w, 0, 0, w, h);
        double sum = 0;
        for (int i = 0; i < x.length; i++) {
            sum += Math.abs(Color.red(x[i]) - Color.red(y[i])) + Math.abs(Color.green(x[i]) - Color.green(y[i])) + Math.abs(Color.blue(x[i]) - Color.blue(y[i]));
        }
        return sum / x.length / 3;
    }

    private static int yellow(Bitmap b) {
        int n = 0;
        int[] p = new int[b.getWidth() * b.getHeight()];
        b.getPixels(p, 0, b.getWidth(), 0, 0, b.getWidth(), b.getHeight());
        for (int c : p) if (Color.red(c) > 200 && Color.green(c) > 190 && Color.blue(c) < 180) n++;
        return n;
    }

    private Bitmap preview(DocPage page, DocObject d, long at, int w, int h) {
        return onMain(() -> {
            DocBoxView v = new DocBoxView(app);
            v.setPage(page);
            v.bind(d, at, "item", at, null);
            v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
            v.layout(0, 0, w, h);
            Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            v.draw(new Canvas(b));
            return b;
        });
    }

    private static Bitmap export(DocPage page, DocObject d, long at, int w, int h) {
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        assertTrue(DocItemDraw.drawOnFrame(new Canvas(b), page, d, null, null, 0, at, w / 2f, h / 2f, h, 0f, 1f));
        return b;
    }

    @Test public void fromALinkToTheFilm() throws Exception {
        DocObject d = throughTheScreen(true);
        server.close();                                                      // from here on there is no web
        WebDoor.standInPort = -1;
        int before = asked.get();

        DocPages shown = new DocPages(app), film = new DocPages(app, true);
        DocPage p = shown.load(d), e = film.load(d);
        assertNotNull(p);
        assertNotNull(e);
        WebPageFile f = ((WebPageStrips) p.strips).file;
        int n = quote(f);
        WebPageGlide.to(d, p.layout, f, n, 2000);
        assertTrue(d.isAnimated());
        int w = 1080, h = Math.round(w / d.at(DocObject.ASPECT, 0));
        Bitmap[] all = new Bitmap[5];
        long[] times = {0, 1500, 2000, 2350, 4000};
        for (int i = 0; i < times.length; i++) {
            Bitmap a = preview(p, d, times[i], w, h);
            all[i] = export(e, d, times[i], w, h);
            double away = far(a, all[i]);
            Log.i(TAG, "web page at " + times[i] + " ms: preview to export " + away + ", yellow " + yellow(a) + " and " + yellow(all[i]));
            picture("preview_" + times[i], a);
            picture("export_" + times[i], all[i]);
            assertTrue("the same picture at " + times[i] + " ms: " + away, away < 0.1);
            int half = Math.round(h / 2f), wide = Math.round(w / 2f);
            assertTrue("and in a smaller box at " + times[i], far(preview(p, d, times[i], wide, half), export(e, d, times[i], wide, half)) < 6);
        }
        assertTrue("the page moves: " + far(all[0], all[1]), far(all[0], all[1]) > 3);
        assertTrue("another moment is another picture: " + far(all[1], all[2]), far(all[1], all[2]) > 1);
        assertEquals("no marker before it arrives", 0, yellow(all[2]));
        assertTrue("half of it on the way: " + yellow(all[3]), yellow(all[3]) > 500);
        assertTrue("all of it in the end", yellow(all[4]) > yellow(all[3]) * 1.3);
        assertEquals("nothing was asked for", before, asked.get());

        // the drawer, with the marker listed
        TextOverlayItem item = new TextOverlayItem("", 0xFFFFFFFF, 0.5f, 0.5f, 0.8f, 0f);
        item.setDocObject(d);
        item.placeTimeRange(0, 6000);
        screen = in.startActivitySync(new Intent(app, WebPageStage.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        in.runOnMainSync(() -> {
            View tab = DocDrawerTabs.documentTab(new android.view.ContextThemeWrapper(screen, R.style.Theme_FadCam_FaditorEditor), item, new Host(shown));
            tab.setBackgroundColor(0xFF111114);
            ((WebPageStage) screen).stage.addView(tab);
        });
        wait(TextView.class, app.getString(R.string.web_page_choose));
        wait(TextView.class, QUOTE);
        shot("4_drawer");
        press(R.string.web_page_mark_off);
        in.waitForIdleSync();
        assertTrue("its highlight is taken off", !d.hasKeys(DocObject.MARK));
        assertTrue("the glide stays", d.hasKeys(DocObject.PROGRESS));
        assertEquals("no yellow left", 0, yellow(export(e, d, 4000, w, h)));
    }

    private String shell(String c) throws Exception {
        try (java.io.InputStream i = new android.os.ParcelFileDescriptor.AutoCloseInputStream(in.getUiAutomation().executeShellCommand(c))) {
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            for (int b; (b = i.read()) >= 0; ) o.write(b);
            return o.toString("UTF-8");
        }
    }

    private boolean online() { return app.getSystemService(android.net.ConnectivityManager.class).getActiveNetwork() != null; }

    private void network(boolean on) throws Exception {
        shell("cmd connectivity airplane-mode " + (on ? "disable" : "enable"));
        shell("svc wifi " + (on ? "enable" : "disable"));
        shell("svc data " + (on ? "enable" : "disable"));
        for (int i = 0; i < 100 && online() != on; i++) SystemClock.sleep(200);
    }

    /**
     * The whole way with the network off: a page saved through the screen, the phone offline, the project opened from its file
     * and exported by the app's own export; the film shows the page glide to the marked sentence, as the preview does.
     */
    @Test public void theExportNeedsNoNetwork() throws Exception {
        DocObject d = throughTheScreen(false);
        in.runOnMainSync(screen::finish);
        screen = null;
        server.close();
        WebDoor.standInPort = -1;
        DocPages pages = new DocPages(app, true);
        DocPage p = pages.load(d);
        WebPageFile f = ((WebPageStrips) p.strips).file;
        WebPageGlide.to(d, p.layout, f, quote(f), 2000);
        File film = new File(app.getCacheDir(), "TEST_webfilm.mp4");
        com.fadcam.ui.faditor.motion.emu.MotionFootageTransitionTest.film(film, 640, 360, 120);
        Clip c = new Clip(android.net.Uri.fromFile(film), 4000);
        c.setOutPointMs(4000);
        project.getTimeline().addClip(c);
        project.setCanvasPreset("9_16");
        project.getExportSettings().setResolution(ExportSettings.Resolution.SD_480P);
        TextOverlayItem item = new TextOverlayItem("", 0xFFFFFFFF, .5f, .5f, .8f, 0f);
        item.setDocObject(d);
        item.placeTimeRange(0, 4000);
        project.getTimeline().addTextOverlay(item);
        ProjectStorage storage = new ProjectStorage(app);
        assertTrue(storage.save(project));
        String[] at = new String[2];
        java.util.concurrent.CountDownLatch done = new java.util.concurrent.CountDownLatch(1);
        android.content.BroadcastReceiver ears = ExportSheetParts.receiver(new ExportSheetParts.Events() {
            @Override public void onStarted() { }
            @Override public void onProgress(float v, int i, int n, long bytes, long eta, String phase) { }
            @Override public void onFinalizing() { }
            @Override public void onCompletedNotes(String notes) { Log.i(TAG, "export notes " + notes); }
            @Override public void onCompleted(String output, boolean audioOnly, boolean copyFailed) { at[0] = output; done.countDown(); }
            @Override public void onError(String message, String kind) { at[1] = message; done.countDown(); }
            @Override public void onCancelled() { at[1] = "cancelled"; done.countDown(); }
        });
        network(false);
        try {
            assertFalse("the phone is offline", online());
            FaditorProject again = storage.load(project.getId());
            assertNotNull("the project opens", again);
            File snap = new File(app.getFilesDir(), "faditor/export_snapshot_" + java.util.UUID.randomUUID() + ".json");
            snap.getParentFile().mkdirs();
            try (FileOutputStream o = new FileOutputStream(snap)) { o.write(storage.toJson(again).getBytes(StandardCharsets.UTF_8)); }
            in.runOnMainSync(() -> ExportSheetParts.listen(app, ears));
            app.startForegroundService(new Intent(app, ExportService.class).setAction(ExportService.ACTION_START_EXPORT)
                    .putExtra(ExportService.EXTRA_PROJECT_SNAPSHOT_PATH, snap.getAbsolutePath()).putExtra(ExportService.EXTRA_AUDIO_ONLY, false)
                    .putExtra(ExportService.EXTRA_OUTPUT_FILE_NAME, "TEST webfilm"));
            assertTrue("the export ends", done.await(420, java.util.concurrent.TimeUnit.SECONDS));
            assertFalse("still offline", online());
        } finally {
            network(true);
        }
        assertNotNull("a film: " + at[1], at[0]);
        SystemClock.sleep(2500);
        android.media.MediaMetadataRetriever r = new android.media.MediaMetadataRetriever();
        try {
            r.setDataSource(cc.joycreator.avatar.emu.ExportedFiles.copy(app, at[0], "webfilm.mp4").getAbsolutePath());
            long[] times = {500, 1500, 3500};
            Bitmap[] made = new Bitmap[3], want = new Bitmap[3];
            for (int i = 0; i < 3; i++) {
                made[i] = r.getFrameAtTime(times[i] * 1000, android.media.MediaMetadataRetriever.OPTION_CLOSEST).copy(Bitmap.Config.ARGB_8888, true);
                picture("film_" + times[i], made[i]);
                int w = made[i].getWidth(), h = made[i].getHeight(), high = Math.round(h * .8f), wide = Math.round(high * d.at(DocObject.ASPECT, 0));
                want[i] = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
                assertTrue(DocItemDraw.drawOnFrame(new Canvas(want[i]), p, d, null, null, 0, times[i], w / 2f, h / 2f, high, 0f, 1f));
                int bw = Math.min(w, wide) - 20, bh = high - 20;              // inside the page's own box
                want[i] = Bitmap.createBitmap(want[i], (w - bw) / 2, (h - bh) / 2, bw, bh);
                made[i] = Bitmap.createBitmap(made[i], (w - bw) / 2, (h - bh) / 2, bw, bh);
                picture("film_wanted_" + times[i], want[i]);
            }
            for (int i = 0; i < 3; i++) {
                double own = far(made[i], want[i]);
                for (int k = 0; k < 3; k++) {
                    double other = far(made[i], want[k]);
                    Log.i(TAG, "film at " + times[i] + " to the page at " + times[k] + ": " + other);
                    if (k != i) assertTrue("the film at " + times[i] + " shows its own moment: " + own + " to " + other, own < other * .8);
                }
            }
            assertTrue("the marker is in the film: " + yellow(made[2]), yellow(made[2]) > yellow(want[2]) / 2 && yellow(want[2]) > 200);
        } finally {
            r.release();
            cc.joycreator.avatar.emu.ExportedFiles.away(app, at[0]);
        }
    }

    /** A page whose file is gone or broken says so on the preview, and the export goes on without it. */
    @Test public void aBrokenPageSaysSo() throws Exception {
        File assets = new File(dir, "assets");
        assets.mkdirs();
        File file = new File(assets, "web-1.joypage");
        DocObject d = DocObject.webPage(dir, "web-1.joypage");
        DocPage gone = new DocPages(app).load(d);
        assertNotNull(gone);
        assertNull(gone.strips);
        assertNull("the export leaves it out", new DocPages(app, true).load(d));
        picture("gone", preview(gone, d, 0, 810, 1080));
        try (FileOutputStream o = new FileOutputStream(file)) { o.write(new byte[5000]); }
        DocPage broken = new DocPages(app).load(d);
        assertNotNull(broken);
        assertNull(broken.strips);
        picture("damaged", preview(broken, d, 0, 810, 1080));
        assertNull(new DocPages(app, true).load(d));
    }

    /** What cannot be saved is told in words, the link stays to be mended, and nothing is left in the project. */
    @Test public void theScreenSaysWhyNot() throws Exception {
        start();
        link("file:///sdcard/a.html");
        press(R.string.web_page_save);
        wait(TextView.class, app.getString(R.string.web_page_not_address));
        assertEquals("file:///sdcard/a.html", wait(EditText.class, null).getText().toString());
        shot("5_why_not");
        link("http://192.168.1.1/");
        press(R.string.web_page_save);
        wait(TextView.class, app.getString(R.string.web_page_at_home));
        link("http://127.0.0.1:" + server.getLocalPort() + "/other");
        press(R.string.web_page_save);
        wait(TextView.class, app.getString(R.string.web_page_site_error));
        assertFalse(new File(dir, "assets").exists());
        assertEquals(0, new File(app.getCacheDir(), "webpage").list().length);
    }

    private static final class Host implements DocDrawerTabs.Host {
        private final DocPages pages;
        Host(DocPages pages) { this.pages = pages; }
        @Override public long playheadMs() { return 2000; }
        @Override public void seek(long timelineMs) { }
        @Override public void changed() { }
        @Override public void recordUndo(String label, Runnable redo, Runnable undo) { }
        @Override public void pickDocument(String current, java.util.function.Consumer<String> done) { }
        @Override public void editWords(String rel) { }
        @Override public void openLink(String rel, String link) { }
        @Override public DocPages pages() { return pages; }
    }
}
