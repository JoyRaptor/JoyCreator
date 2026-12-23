package com.fadcam.ui.faditor.motion.emu;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.view.View;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.ai.bridge.ComputerAi;
import com.fadcam.ui.faditor.ai.bridge.TalkClient;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.GeneratedSource;
import com.fadcam.ui.faditor.model.TextOverlayItem;
import com.fadcam.ui.faditor.slides.GeneratedSlideView;
import com.fadcam.ui.faditor.slides.SlideCaptureEngine;
import com.fadcam.ui.faditor.slides.SlideRenderer;
import com.fadcam.ui.faditor.slides.SlideWeb;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * What leaves the phone, on a real Android. A card from someone else asks nothing of any server until the person says
 * so; then it gets pictures and the like, and still sends nothing. A stranger's server stands in on this phone (the
 * one address plain http may use), and counts who knocks. And Joybot's
 * chat, told to talk to a computer over Wi-Fi, must know that this phone refused, not blame the computer.
 */
@RunWith(AndroidJUnit4.class)
public class OutsideWorldTest {
    private static final int W = 540, H = 960;

    private ServerSocket server;
    private final List<String> asked = Collections.synchronizedList(new ArrayList<>());
    private Context app;
    private File dir;

    @Before public void startStrangersServer() throws Exception {
        app = MotionEmu.ins().getTargetContext();
        dir = MotionEmu.dir("outside-world");
        app.getSharedPreferences("slide_web", Context.MODE_PRIVATE).edit().clear().commit();
        server = new ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"));
        final byte[] pink = png(Color.MAGENTA);
        Thread t = new Thread(() -> {
            while (!server.isClosed()) {
                try (Socket s = server.accept()) {
                    s.setSoTimeout(2000);
                    BufferedReader in = new BufferedReader(new InputStreamReader(s.getInputStream()));
                    String first = in.readLine();
                    if (first == null) { asked.add("a bare connection"); continue; }
                    asked.add(first.replace(" HTTP/1.1", ""));
                    OutputStream o = s.getOutputStream();
                    o.write(("HTTP/1.1 200 OK\r\nContent-Type: image/png\r\nConnection: close\r\n"
                            + "Access-Control-Allow-Origin: *\r\nContent-Length: " + pink.length + "\r\n\r\n")
                            .getBytes(StandardCharsets.US_ASCII));
                    o.write(pink);
                    o.flush();
                } catch (Exception ignored) { }
            }
        }, "strangers-server");
        t.setDaemon(true);
        t.start();
    }

    @After public void stopServer() throws Exception {
        SlideWeb.setAsker(null);
        server.close();
    }

    @Test public void oncePermittedTheFilmHasThePictureAndStillSendsNothing() throws Exception {
        File html = write("allowed", everyWayOut());
        SlideWeb.allow(app, "outside-allowed", Collections.singleton("127.0.0.1"));
        Bitmap b = film(html, "allowed");
        MotionEmu.log("allowed asked: " + asked);
        int[] n = count(b);
        assertTrue("the picture from the web is in the film (" + n[0] + ")", n[0] > 1000);
        assertTrue("her own too", n[1] > 1000);
        for (String no : new String[]{"POST", "/beacon", "/socket", "/frame", "/fetched", "/events"}) {
            assertFalse("nothing goes out by " + no + ": " + asked, asked.toString().contains(no));
        }
    }

    @Test public void aStrangersCardAsksOnceAndNotNowIsRemembered() throws Exception {
        List<String> questions = Collections.synchronizedList(new ArrayList<>());
        SlideWeb.setAsker((project, place, picture) -> questions.add(project + " " + place));
        File html = write("stranger", page("<img src=\"" + url("picture.png") + "\" style=\"width:540px;height:300px\">"
                + "<div id=\"label\">HELLO</div>", ""));
        film(html, "stranger");
        MotionEmu.ins().waitForIdleSync();
        assertEquals("the question", "[outside-stranger 127.0.0.1]", questions.toString());
        SlideWeb.notNow(app, "outside-stranger", Collections.singleton("127.0.0.1"));
        int[] n = count(film(html, "stranger"));
        MotionEmu.ins().waitForIdleSync();
        assertEquals("not asked again", 1, questions.size());
        assertEquals("nothing loaded", "[]", asked.toString());
        assertTrue("a note stands there (" + n[2] + ")", n[0] == 0 && n[2] > 100);
    }

    @Test public void aSavedCopyWorksWithNoInternet() throws Exception {
        File html = write("saved", page("<img src=\"" + url("picture.png") + "\" style=\"width:540px;height:300px\">"
                + "<div id=\"label\">HELLO</div>", ""));
        File project = html.getParentFile().getParentFile();
        SlideWeb.allow(app, project.getName(), Collections.singleton("127.0.0.1"));
        film(html, "saved");
        assertTrue("a copy is offered", SlideWeb.offerCopies(app, project));
        assertFalse("only once", SlideWeb.offerCopies(app, project));
        assertTrue("saved", SlideWeb.saveCopies(app, project));
        assertTrue("nothing left to save", SlideWeb.unsaved(app, project).isEmpty());
        server.close();
        // Another phone: no answers, no cache, only the project's own folder.
        app.getSharedPreferences("slide_web", Context.MODE_PRIVATE).edit().clear().commit();
        for (File f : new File(app.getCacheDir(), "slide_web/" + project.getName()).listFiles()) assertTrue(f.delete());
        assertTrue("the picture is in the film", count(film(html, "saved"))[0] > 1000);
    }

    @Test public void aPictureThatDoesNotAnswerIsSaidAndDrawnOnceItDoes() throws Exception {
        server.close();
        File html = write("gone", page("<img src=\"" + url("picture.png") + "\" style=\"width:540px;height:300px\">"
                + "<div id=\"label\">HELLO</div>", ""));
        File folder = html.getParentFile().getParentFile();
        SlideWeb.allow(app, folder.getName(), Collections.singleton("127.0.0.1"));
        FaditorProject p = new FaditorProject("Missing picture");
        TextOverlayItem card = new TextOverlayItem("card", Color.WHITE, .5f, .5f, .1f, 0f);
        card.setGeneratedSource(new GeneratedSource(GeneratedSource.MODE_OVERLAY, android.net.Uri.fromFile(html).toString(),
                "missingcard", 1000, W, H));
        p.getTimeline().addTextOverlay(card);
        assertNull(SlideRenderer.renderOverlayOne(app, folder, card));
        Bitmap b = BitmapFactory.decodeFile(new File(android.net.Uri.parse(card.getGeneratedSource().renderSequenceDir).getPath(),
                "frame0000.png").getPath());
        MotionEmu.save(b, new File(dir, "missing.png"));
        assertTrue("a note, not a hole", count(b)[2] > 100);
        assertEquals("said before the film", "[127.0.0.1]", SlideWeb.missingFrom(folder, p).toString());
        assertTrue("nothing waits to be drawn", SlideRenderer.collectUnrenderedOverlays(folder, p).isEmpty());
        assertTrue("tried again for the next film", SlideWeb.drawMissingAgain(app, folder, p));
        assertEquals(1, SlideRenderer.collectUnrenderedOverlays(folder, p).size());
        put(html, page("<div id=\"label\">HELLO</div>", ""));   // the picture isn't missing any more
        assertNull(SlideRenderer.renderOverlayOne(app, folder, card));
        assertTrue("and then nothing is", SlideWeb.missingFrom(folder, p).isEmpty());
    }

    private Bitmap film(File html, String name) throws Exception {
        File frames = new File(dir, name + "-frames");
        SlideCaptureEngine.Result r = new SlideCaptureEngine()
                .capturePngSequence(app, html.getAbsolutePath(), W, H, 5, 1000, frames);
        assertTrue("the card still draws: " + r.error, r.ok);
        Bitmap b = BitmapFactory.decodeFile(new File(frames, "frame0004.png").getPath());
        assertNotNull("a last frame", b);
        MotionEmu.save(b, new File(dir, name + "-last.png"));
        return b;
    }

    @Test public void aSlideInAFilmAsksNoServerForAnything() throws Exception {
        File html = write("film", everyWayOut());
        File frames = new File(dir, "film-frames");
        SlideCaptureEngine.Result r = new SlideCaptureEngine()
                .capturePngSequence(app, html.getAbsolutePath(), W, H, 5, 1000, frames);
        assertTrue("the slide still draws: " + r.error, r.ok);
        Thread.sleep(3000);
        MotionEmu.log("film asked: " + asked);
        Bitmap b = BitmapFactory.decodeFile(new File(frames, "frame0004.png").getPath());
        assertNotNull("a last frame", b);
        MotionEmu.save(b, new File(dir, "film-last.png"));
        assertEquals("servers asked while drawing the film", "[]", asked.toString());
        looksRight(b);
    }

    @Test public void theSlidePreviewAsksNoServerForAnything() throws Exception {
        File html = write("preview", everyWayOut());
        GeneratedSlideView[] v = new GeneratedSlideView[1];
        MotionEmu.ins().runOnMainSync(() -> {
            v[0] = new GeneratedSlideView(app);
            v[0].setLayerType(View.LAYER_TYPE_SOFTWARE, null);
            layOut(v[0]);
            v[0].loadSlide(html);
        });
        boolean[] ready = new boolean[1];
        for (int i = 0; i < 40 && !ready[0]; i++) {
            Thread.sleep(500);
            MotionEmu.ins().runOnMainSync(() -> ready[0] = v[0].isReady());
        }
        Thread.sleep(3000);
        MotionEmu.log("preview asked: " + asked);
        MotionEmu.ins().runOnMainSync(() -> v[0].destroy());
        assertTrue("the preview comes up", ready[0]);
        assertEquals("servers asked while showing the preview", "[]", asked.toString());
    }

    @Test public void aSlideCannotGoSomewhereElse() throws Exception {
        for (String away : new String[]{
                "<script>location.href='" + url("jump?what=she-typed") + "';</script>",
                "<meta http-equiv=\"refresh\" content=\"0;url=" + url("refresh") + "\">",
                "<form id=\"f\" action=\"" + url("form") + "\"></form><script>document.getElementById('f').submit();</script>"}) {
            File html = write("away", page("<div id=\"label\">AWAY</div>", away));
            GeneratedSlideView[] v = new GeneratedSlideView[1];
            MotionEmu.ins().runOnMainSync(() -> {
                v[0] = new GeneratedSlideView(app);
                layOut(v[0]);
                v[0].loadSlide(html);
            });
            Thread.sleep(4000);
            MotionEmu.ins().runOnMainSync(() -> v[0].destroy());
        }
        assertEquals("servers a slide went to", "[]", asked.toString());
    }

    @Test public void overWifiThisPhoneSaysItRefused() {
        for (ComputerAi.Kind k : new ComputerAi.Kind[]{ComputerAi.Kind.OPENCODE, ComputerAi.Kind.HERMES}) {
            String base = ComputerAi.address("192.168.1.20", k);
            TalkClient.Reply r = TalkClient.of(k, base, "pretend", new TalkClient.UrlHttp()).check();
            assertEquals(k + " over Wi-Fi", "WIFI_NOT_YET", r.problem.name());
            r = TalkClient.of(k, base, "pretend", new TalkClient.UrlHttp()).send("hello");
            assertEquals(k + " over Wi-Fi, a message", "WIFI_NOT_YET", r.problem.name());
        }
    }

    @Test public void overTheCableTheLineIsOpen() {
        // The stand-in server answers 200 to everything: that is enough for OpenCode's check.
        TalkClient.Reply r = TalkClient.of(ComputerAi.Kind.OPENCODE, "http://127.0.0.1:" + server.getLocalPort(), "",
                new TalkClient.UrlHttp()).check();
        assertEquals("over the cable", "NONE", r.problem.name());
        assertTrue("it arrived: " + asked, asked.toString().contains("/global/health"));
    }

    // ------------------------------------------------------------------

    private static void layOut(View v) {
        v.measure(View.MeasureSpec.makeMeasureSpec(W, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(H, View.MeasureSpec.EXACTLY));
        v.layout(0, 0, W, H);
    }

    /** Points of the stranger's picture (magenta), her own (green), and the words of a note at the top. */
    private static int[] count(Bitmap b) {
        int pink = 0, green = 0, note = 0;
        for (int y = 0; y < b.getHeight(); y += 2) {
            for (int x = 0; x < b.getWidth(); x += 2) {
                int c = b.getPixel(x, y);
                if (Color.red(c) > 200 && Color.green(c) < 60 && Color.blue(c) > 200) pink++;
                if (Color.red(c) < 60 && Color.green(c) > 200 && Color.blue(c) < 60) green++;
                if (y < 300 && Color.red(c) > 180 && Color.green(c) > 180 && Color.blue(c) > 180) note++;
            }
        }
        MotionEmu.log("film: pink " + pink + " green " + green + " note " + note);
        return new int[]{pink, green, note};
    }

    /** The person's own picture beside the slide is drawn; the stranger's (magenta) is not, a note is. */
    private static void looksRight(Bitmap b) {
        int[] n = count(b);
        assertTrue("her own picture shows (" + n[1] + ")", n[1] > 1000);
        assertEquals("the stranger's picture does not", 0, n[0]);
        assertTrue("a note stands in its place (" + n[2] + ")", n[2] > 100);
    }

    private static void put(File f, String html) throws Exception {
        try (FileOutputStream o = new FileOutputStream(f)) { o.write(html.getBytes(StandardCharsets.UTF_8)); }
    }

    private String url(String path) { return "http://127.0.0.1:" + server.getLocalPort() + "/" + path; }

    private String everyWayOut() {
        return page("<img src=\"" + url("picture.png") + "\" style=\"position:absolute;left:0;top:0;width:540px;height:300px\">"
                        + "<img src=\"mine.png\" style=\"position:absolute;left:0;top:320px;width:200px;height:200px\">"
                        + "<div style=\"position:absolute;left:220px;top:320px;width:300px;height:200px;background-image:url("
                        + url("background.png") + ")\"></div>"
                        + "<iframe src=\"" + url("frame") + "\" style=\"position:absolute;top:600px\"></iframe>"
                        + "<video src=\"" + url("film.mp4") + "\" autoplay muted></video>"
                        + "<div id=\"label\" style=\"position:absolute;top:800px\">HELLO</div>",
                "<link rel=\"stylesheet\" href=\"" + url("look.css") + "\">"
                        + "<link rel=\"preconnect\" href=\"" + url("") + "\">"
                        + "<link rel=\"prefetch\" href=\"" + url("prefetch") + "\">"
                        + "<style>@font-face{font-family:Far;src:url(" + url("far.woff2") + ")}#label{font-family:Far}</style>"
                        + "<script>try{(new Image()).src='" + url("script-picture.png?what=she-typed") + "';}catch(e){}"
                        + "try{window['fet'+'ch']('" + url("fetched") + "').catch(function(){});}catch(e){}"
                        + "try{navigator.sendBeacon('" + url("beacon") + "','she typed this');}catch(e){}"
                        + "try{new WebSocket('" + url("socket").replace("http:", "ws:") + "');}catch(e){}"
                        + "try{new EventSource('" + url("events") + "');}catch(e){}</script>");
    }

    private static String page(String body, String more) {
        return "<!doctype html><html><head><meta charset=\"utf-8\"><style>html,body{margin:0;background:#000;color:#777}"
                + "#stage{width:" + W + "px;height:" + H + "px;position:relative;overflow:hidden}</style></head><body>"
                + "<div id=\"stage\">" + body + "</div>" + more
                + "<script src=\"gsap.min.js\"></script><script src=\"faditor_runtime.js\"></script><script>"
                + "const tl = gsap.timeline({ paused: true });tl.to('#label', { x: 20, duration: 1 });"
                + "Faditor.register(tl, 1000);</script></body></html>";
    }

    private File write(String name, String html) throws Exception {
        File d = new File(app.getFilesDir(), "outside-" + name + "/slides");   // as in a project
        d.mkdirs();
        try (FileOutputStream o = new FileOutputStream(new File(d, "mine.png"))) { o.write(png(Color.GREEN)); }
        File f = new File(d, "slide.html");
        put(f, html);
        return f;
    }

    private static byte[] png(int colour) {
        Bitmap b = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888);
        new Canvas(b).drawColor(colour);
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        b.compress(Bitmap.CompressFormat.PNG, 100, o);
        return o.toByteArray();
    }
}
