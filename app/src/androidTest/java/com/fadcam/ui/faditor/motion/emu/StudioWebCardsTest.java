package com.fadcam.ui.faditor.motion.emu;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.net.Uri;
import android.view.accessibility.AccessibilityNodeInfo;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.FaditorEditorActivity;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.project.ProjectStorage;
import com.fadcam.ui.faditor.slides.SlideWeb;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStreamReader;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Cards that use the web, in the real editor (owner, 12-23): a pasted card asks once; the person's own never does; a copy
 * is offered; a film with something missing says so first. The website is a stand-in on this phone. The cards lie on top
 * of the video: a full-screen one is turned into a film by FFmpeg, whose ARM code crashes this kind of emulator.
 */
@RunWith(AndroidJUnit4.class)
public final class StudioWebCardsTest {

    private ServerSocket server;
    private final List<String> asked = Collections.synchronizedList(new ArrayList<>());
    private Context app;
    /** What this phone had been told about web cards, put back afterwards. */
    private java.util.Map<String, ?> told;

    @Before public void website() throws Exception {
        app = MotionEmu.ins().getTargetContext();
        // Without this Android gives getWindows() nothing, and no words on the screen are found.
        android.accessibilityservice.AccessibilityServiceInfo eyes = MotionEmu.ins().getUiAutomation().getServiceInfo();
        eyes.flags |= android.accessibilityservice.AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS;
        MotionEmu.ins().getUiAutomation().setServiceInfo(eyes);
        told = new java.util.HashMap<>(app.getSharedPreferences("slide_web", Context.MODE_PRIVATE).getAll());
        app.getSharedPreferences("slide_web", Context.MODE_PRIVATE).edit().clear().commit();
        server = new ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"));
        SlideWeb.standInPort = server.getLocalPort();
        Bitmap b = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888);
        new Canvas(b).drawColor(Color.MAGENTA);
        ByteArrayOutputStream png = new ByteArrayOutputStream();
        b.compress(Bitmap.CompressFormat.PNG, 100, png);
        Thread t = new Thread(() -> {
            while (!server.isClosed()) {
                try (Socket k = server.accept()) {
                    k.setSoTimeout(2000);
                    asked.add("" + new BufferedReader(new InputStreamReader(k.getInputStream())).readLine());
                    k.getOutputStream().write(("HTTP/1.1 200 OK\r\nContent-Type: image/png\r\nConnection: close\r\nContent-Length: "
                            + png.size() + "\r\n\r\n").getBytes());
                    k.getOutputStream().write(png.toByteArray());
                } catch (Exception ignored) { }
            }
        }, "website");
        t.setDaemon(true);
        t.start();
    }

    @After public void closed() throws Exception {
        SlideWeb.standInPort = -1;
        server.close();
        android.content.SharedPreferences.Editor e = app.getSharedPreferences("slide_web", Context.MODE_PRIVATE).edit().clear();
        for (java.util.Map.Entry<String, ?> k : told.entrySet()) {
            Object v = k.getValue();
            if (v instanceof String) e.putString(k.getKey(), (String) v);
            else if (v instanceof Boolean) e.putBoolean(k.getKey(), (Boolean) v);
            else if (v instanceof Integer) e.putInt(k.getKey(), (Integer) v);
            else if (v instanceof Long) e.putLong(k.getKey(), (Long) v);
            else if (v instanceof java.util.Set) {
                java.util.Set<String> words = new java.util.HashSet<>();
                for (Object o : (java.util.Set<?>) v) words.add(String.valueOf(o));
                e.putStringSet(k.getKey(), words);
            } else throw new AssertionError("not put back: " + k.getKey());
        }
        e.commit();
    }

    @Test public void aPastedCardAsksAndTheFilmSaysWhatIsMissing() throws Exception {
        FaditorProject p = project("TEST web card pasted");
        FaditorEditorActivity a = open(app, p);
        try {
            onMain(() -> invoke(a, "importSlideHtml", new Class<?>[]{String.class, String.class, boolean.class}, card(true), "external-paste", true));
            await("the question", "This card wants to load a picture from 127.0.0.1.");
            shot("1-question");
            assertEquals("nothing loaded before the answer", "[]", asked.toString());
            assertTrue(click("Not now"));
            Thread.sleep(12000);   // the card is drawn for the film meanwhile
            assertNull("not asked again", find("This card wants to load a picture from 127.0.0.1."));
            shot("2-not-now");
            File folder = new ProjectStorage(app).projectDir(p.getId());
            onMain(() -> invoke(a, "startOutOfProcessExport", new Class<?>[]{boolean.class}, false));
            await("said before the film", "Something is missing");
            shot("3-before-the-film");
            assertEquals("still nothing loaded", "[]", asked.toString());
            assertTrue(click("Allow"));
            for (int i = 0; i < 240 && !SlideWeb.missingFrom(folder, now(a)).isEmpty(); i++) Thread.sleep(500);
            assertEquals("nothing is missing now", "[]", SlideWeb.missingFrom(folder, now(a)).toString());
            Thread.sleep(1500);
            shot("4-the-film-goes-on");
            assertNull("no second question", find("Something is missing"));
            assertEquals("the picture is in what the film uses", Color.MAGENTA, drawn(a) | 0xff000000);
        } finally {
            close(a);
        }
    }

    @Test public void theirOwnCardNeverAsksAndACopyIsOffered() throws Exception {
        FaditorProject p = project("TEST web card own");
        FaditorEditorActivity a = open(app, p);
        try {
            // The person typed the address in themselves.
            SlideWeb.personWrote(app, p.getId(), card(true), card(false));
            onMain(() -> invoke(a, "importSlideHtml", new Class<?>[]{String.class, String.class, boolean.class}, card(true), "external-paste", true));
            await("a copy is offered", "Save a copy");
            shot("5-offer");
            assertNull("not asked", find("Load from the web?"));
            File folder = new ProjectStorage(app).projectDir(p.getId());
            assertTrue("one tap", click("Save a copy"));
            for (int i = 0; i < 240 && !SlideWeb.hasCopies(folder); i++) Thread.sleep(250);
            shot("6-saved");
            assertTrue("the copy is in the project", SlideWeb.hasCopies(folder));
            assertTrue(SlideWeb.unsaved(app, folder).isEmpty());
            assertEquals(Color.MAGENTA, drawn(a) | 0xff000000);
            onMain(() -> {
                com.fadcam.ui.faditor.SlideCodeBottomSheet sheet = com.fadcam.ui.faditor.SlideCodeBottomSheet.newInstance();
                sheet.setInitialHtml(card(true));
                sheet.setSaveWebCopies(() -> { });
                sheet.setRefreshWebCopies(() -> ((com.fadcam.ui.faditor.slides.SlideWebPrompts) field(a, "slideWeb")).refreshCopies());
                sheet.show(a.getSupportFragmentManager(), "slideCode");
            });
            await("the way to load them again", "Refresh web copies");
            shot("7-code-sheet");
            server.close();
            assertTrue("refresh is offered", click("Refresh web copies"));
            int tooBig = 0, seen = 0;
            long since = System.currentTimeMillis();
            for (long t = 0; t < 12000 || seen <= 10 && t < 90_000; t = System.currentTimeMillis() - since) {
                Thread.sleep(100);
                String now = ask(a);
                if (now == null || !now.matches("\"\\d+ \\d+\"")) continue;
                seen++;
                if (Integer.parseInt(now.substring(1, now.indexOf(' '))) > 101 && tooBig++ == 0) shot("8-too-big");
            }
            MotionEmu.log("while it loads: looked " + seen + " times, too big " + tooBig);
            shot("9-after-refresh");
            fits(a);
            assertTrue("the card was looked at while it loaded", seen > 10);
            assertEquals("times it was seen too big", 0, tooBig);
            assertEquals("the old copy stays in the film", Color.MAGENTA, drawn(a) | 0xff000000);
            assertTrue(SlideWeb.missingFrom(folder, now(a)).isEmpty());
        } finally {
            close(a);
        }
    }

    // ── the pieces ───────────────────────────────────────────────────────────────────────────────────────────

    private String card(boolean fromTheWeb) {
        return "<!doctype html><!-- faditor-slide-contract v1 --><html><head><meta charset=\"utf-8\"><style>html,body{margin:0;background:#222;color:#fff}"
                + "#stage{width:1080px;height:1920px;position:relative;overflow:hidden}#label{font-size:90px}</style></head><body><div id=\"stage\">"
                + (fromTheWeb ? "<img src=\"http://127.0.0.1:" + server.getLocalPort() + "/cat.png\" style=\"position:absolute;left:140px;top:500px;width:800px;height:800px\">" : "")
                + "<div id=\"label\">HELLO</div></div><script src=\"gsap.min.js\"></script><script src=\"faditor_runtime.js\"></script><script>"
                + "const tl = gsap.timeline({ paused: true });tl.to('#label', { x: 40, duration: 1 });Faditor.register(tl, 1000);</script></body></html>";
    }

    private FaditorProject project(String name) throws Exception {
        File f = new File(app.getCacheDir(), "TEST_webcard.mp4");
        MotionFootageTransitionTest.film(f, 640, 360, 90);
        FaditorProject p = new FaditorProject(name);
        Clip c = new Clip(Uri.fromFile(f), 3000);
        c.setOutPointMs(3000);
        p.getTimeline().addClip(c);
        p.setCanvasPreset("9_16");
        return p;
    }

    /** The card in the preview is ready, whole and with its picture, after it was loaded again. */
    private static void fits(FaditorEditorActivity a) throws Exception {
        String said = ask(a);
        // a busy phone takes longer to draw the page again; a card that stays hidden still fails
        for (int i = 0; i < 120 && "\"unseen\"".equals(said); i++) { Thread.sleep(500); said = ask(a); }
        MotionEmu.log("preview: stage % of the view and picture width " + said);
        assertEquals("the card fits the preview, with its picture", "\"100 64\"", said);
    }

    /** How wide the card's stage is, in % of the preview, and its picture's own width; "unseen" while it is hidden. */
    private static String ask(FaditorEditorActivity a) throws Exception {
        AtomicReference<com.fadcam.ui.faditor.slides.GeneratedSlideView> card = new AtomicReference<>();
        onMain(() -> look(a.getWindow().getDecorView(), card));
        assertTrue("a card is in the preview", card.get() != null);
        AtomicReference<String> said = new AtomicReference<>();
        java.util.concurrent.CountDownLatch done = new java.util.concurrent.CountDownLatch(1);
        onMain(() -> card.get().evaluateJavascript("(function(){var s=document.getElementById('stage');if(!s||!s.offsetWidth||getComputedStyle(document.documentElement).opacity==0)return 'unseen';var r=s.getBoundingClientRect(),i=document.images[0];"
                + "return Math.round(100*r.width/innerWidth)+' '+(i?i.naturalWidth:0)})()", v -> { said.set(v); done.countDown(); }));
        assertTrue("the page answers", done.await(60, java.util.concurrent.TimeUnit.SECONDS));
        return said.get();
    }

    private static void look(android.view.View v, AtomicReference<com.fadcam.ui.faditor.slides.GeneratedSlideView> into) {
        if (v instanceof com.fadcam.ui.faditor.slides.GeneratedSlideView && v.isShown()) {
            into.set((com.fadcam.ui.faditor.slides.GeneratedSlideView) v);
        } else if (v instanceof android.view.ViewGroup) {
            for (int i = 0; i < ((android.view.ViewGroup) v).getChildCount(); i++) look(((android.view.ViewGroup) v).getChildAt(i), into);
        }
    }

    private static FaditorProject now(FaditorEditorActivity a) { return (FaditorProject) field(a, "project"); }

    /** The middle of the picture in the card as it is drawn for the film. */
    private static int drawn(FaditorEditorActivity a) throws Exception {
        for (com.fadcam.ui.faditor.model.TextOverlayItem o : now(a).getTimeline().getTextOverlays()) {
            if (!o.isGeneratedSlide()) continue;
            Bitmap b = null;
            for (int i = 0; i < 240 && b == null; i++) {
                String at = o.getGeneratedSource().renderSequenceDir;
                if (at != null) b = android.graphics.BitmapFactory.decodeFile(new File(Uri.parse(at).getPath(), "frame0010.png").getPath());
                if (b == null) Thread.sleep(500);
            }
            assertTrue("the card is drawn for the film", b != null);
            return b.getPixel(b.getWidth() / 2, b.getHeight() * 900 / 1920);
        }
        throw new AssertionError("no card in the project");
    }

    private static AccessibilityNodeInfo find(String text) {
        for (android.view.accessibility.AccessibilityWindowInfo w : MotionEmu.ins().getUiAutomation().getWindows()) {
            AccessibilityNodeInfo root = w.getRoot();
            if (root == null) continue;
            for (AccessibilityNodeInfo n : root.findAccessibilityNodeInfosByText(text)) {
                if (n.getText() != null && text.contentEquals(n.getText())) return n;
            }
        }
        return null;
    }

    private static void await(String what, String text) throws Exception {
        for (int i = 0; i < 480; i++) {
            if (find(text) != null) return;
            Thread.sleep(250);
        }
        shot("never-came");
        assertFalse(what + ": \"" + text + "\" never came", true);
    }

    /** Started without ActivityScenario: with a dialog up Joybot always animates, and it would wait for idle for good. */
    private static FaditorEditorActivity open(Context app, FaditorProject p) throws Exception {
        assertTrue("the project saves", new ProjectStorage(app).save(p));
        app.startActivity(new Intent(app, FaditorEditorActivity.class)
                .putExtra(FaditorEditorActivity.EXTRA_PROJECT_ID, p.getId()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        AtomicReference<FaditorEditorActivity> found = new AtomicReference<>();
        for (int i = 0; i < 480 && found.get() == null; i++) {
            Thread.sleep(250);
            onMain(() -> {
                for (Activity x : androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry.getInstance()
                        .getActivitiesInStage(androidx.test.runner.lifecycle.Stage.RESUMED)) {
                    if (x instanceof FaditorEditorActivity) found.set((FaditorEditorActivity) x);
                }
            });
        }
        assertTrue("the editor opened", found.get() != null);
        Thread.sleep(5000);
        return found.get();
    }

    private static void close(FaditorEditorActivity a) throws Exception {
        onMain(a::finish);
        Thread.sleep(2000);
    }

    private static boolean click(String text) {
        for (AccessibilityNodeInfo at = find(text); at != null; at = at.getParent()) {
            if (at.isClickable()) return at.performAction(AccessibilityNodeInfo.ACTION_CLICK);
        }
        return false;
    }

    private static void shot(String name) throws Exception {
        MotionEmu.save(MotionEmu.ins().getUiAutomation().takeScreenshot(), new File(MotionEmu.dir("web-cards"), name + ".png"));
    }

    private static void onMain(Runnable r) { MotionEmu.ins().runOnMainSync(r); }

    private static Object field(FaditorEditorActivity a, String name) {
        try {
            Field f = FaditorEditorActivity.class.getDeclaredField(name);
            f.setAccessible(true);
            return f.get(a);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError("could not read " + name, e);
        }
    }

    private static Object invoke(Object on, String name) { return invoke(on, name, new Class<?>[0]); }

    private static Object invoke(Object on, String name, Class<?>[] types, Object... args) {
        try {
            Method m = on.getClass().getDeclaredMethod(name, types);
            m.setAccessible(true);
            return m.invoke(on, args);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError("could not call " + name, e);
        }
    }
}
