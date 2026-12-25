package com.fadcam.ui.faditor.motion.emu;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.net.Uri;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.FaditorEditorActivity;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.GeneratedSource;
import com.fadcam.ui.faditor.model.TextOverlayItem;
import com.fadcam.ui.faditor.project.ProjectStorage;
import com.fadcam.ui.faditor.slides.GeneratedSlideView;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/**
 * All of an app's web pages share one process, and Android ends the app when that process is lost and one of the pages
 * does not say it can go on. Here a card is on show in the real editor when another page of the app crashes it. The app
 * must live, and the card must come back as it was. (The film of a card: {@link SlideFilmSurvivesTest}.)
 */
@RunWith(AndroidJUnit4.class)
public final class SlideViewSurvivesTest {

    static final int GREEN = 0xFF118844, RED = 0xFFDD2222;

    @Test public void aCardComesBackAfterAnotherPageCrashes() throws Exception {
        Context app = MotionEmu.ins().getTargetContext();
        FaditorProject p = new FaditorProject("TEST card survives");
        File film = new File(app.getCacheDir(), "TEST_survives.mp4");
        MotionFootageTransitionTest.film(film, 640, 360, 90);
        Clip c = new Clip(Uri.fromFile(film), 3000);
        c.setOutPointMs(3000);
        p.getTimeline().addClip(c);
        p.setCanvasPreset("9_16");
        p.getTimeline().addTextOverlay(card(new ProjectStorage(app).projectDir(p.getId()), 3000));
        assertTrue(new ProjectStorage(app).save(p));
        app.startActivity(new Intent(app, FaditorEditorActivity.class)
                .putExtra(FaditorEditorActivity.EXTRA_PROJECT_ID, p.getId()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        AtomicReference<GeneratedSlideView> card = new AtomicReference<>();
        for (int i = 0; i < 160 && (card.get() == null || !isReady(card.get())); i++) {
            Thread.sleep(250);
            onMain(() -> { for (Activity a : resumed()) look(a.getWindow().getDecorView(), card); });
        }
        assertNotNull("a card is on show", card.get());
        assertTrue("and ready", isReady(card.get()));
        Thread.sleep(12_000);                                                // the editor draws the card for the film meanwhile
        Activity editor = onMain(() -> resumed().iterator().next());
        try {
            GeneratedSlideView v = card.get();
            onMain(() -> v.seekTo(700));
            Thread.sleep(700);
            String place = js(page(v), "getComputedStyle(document.getElementById('label')).transform");
            assertTrue("it moves with the time: " + place, place.contains("28"));
            Bitmap before = shot("1-before");
            assertTrue("it is seen: " + count(before, GREEN) + " " + count(before, RED), count(before, GREEN) > 20_000 && count(before, RED) > 5_000);
            for (int round = 1; round <= 2; round++) {
                WebView old = page(v);
                crash(app);
                MotionEmu.log("the app lives after crash " + round);
                for (int i = 0; i < 60 && (page(v) == old || !isReady(v)); i++) Thread.sleep(250);
                assertNotSame("a new page in the dead one's place", old, page(v));
                assertTrue("ready again", isReady(v));
                Thread.sleep(1500);
                assertEquals("at the moment it was showing", place, js(page(v), "getComputedStyle(document.getElementById('label')).transform"));
                Bitmap after = shot("2-after-" + round);
                assertTrue("the same picture: " + away(before, after), away(before, after) < 0.01f);
                assertTrue("the editor is still up", !editor.isFinishing() && !editor.isDestroyed());
            }
        } finally {
            onMain(editor::finish);
            Thread.sleep(1500);
        }
    }

    // ---- the pieces, also for SlideFilmSurvivesTest

    /** A card that fills the picture: green, a red box, and a word that moves with the time. */
    static TextOverlayItem card(File project, long ms) throws Exception {
        File d = new File(project, "slides");
        d.mkdirs();
        File f = new File(d, "survives.html");
        try (FileOutputStream o = new FileOutputStream(f)) {
            o.write(("<!doctype html><html><head><meta charset=\"utf-8\"><style>html,body{margin:0;background:#118844;color:#fff}#stage{width:540px;height:960px;position:relative;"
                    + "overflow:hidden}#label{font-size:60px}</style></head><body><div id=\"stage\"><div style=\"position:absolute;left:100px;top:300px;width:300px;height:300px;"
                    + "background:#dd2222\"></div><div id=\"label\">HELLO</div></div><script src=\"gsap.min.js\"></script><script src=\"faditor_runtime.js\"></script><script>"
                    + "const tl = gsap.timeline({ paused: true });tl.to('#label', { x: 40, duration: 1, ease: 'none' });Faditor.register(tl, 1000);</script></body></html>")
                    .getBytes(StandardCharsets.UTF_8));
        }
        TextOverlayItem card = new TextOverlayItem("card", Color.WHITE, .5f, .5f, .1f, 0f);
        card.setGeneratedSource(new GeneratedSource(GeneratedSource.MODE_OVERLAY, Uri.fromFile(f).toString(), "survives" + ms, 1000, 540, 960));
        card.setTimeRange(0, ms);
        return card;
    }

    /** Android's own way to crash a page, in a page of its own that can take it. Comes back once the process is gone. */
    static void crash(Context app) throws Exception {
        CountDownLatch gone = new CountDownLatch(1);
        AtomicReference<WebView> bad = new AtomicReference<>();
        onMain(() -> {
            WebView w = new WebView(app);
            bad.set(w);
            w.setWebViewClient(new WebViewClient() {
                @Override public boolean onRenderProcessGone(WebView view, RenderProcessGoneDetail d) {
                    MotionEmu.log("page process gone, crashed " + d.didCrash());
                    gone.countDown();
                    return true;
                }
            });
            w.loadUrl("chrome://crash");
        });
        assertTrue("the page process was lost", gone.await(20, TimeUnit.SECONDS));
        onMain(() -> bad.get().destroy());
        Thread.sleep(1500);                                                  // the app's other pages have heard of it too
    }

    static void onMain(Runnable r) { MotionEmu.ins().runOnMainSync(r); }

    private static <T> T onMain(java.util.function.Supplier<T> s) {
        AtomicReference<T> r = new AtomicReference<>();
        onMain(() -> r.set(s.get()));
        return r.get();
    }

    private static java.util.Collection<Activity> resumed() {
        return androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry.getInstance()
                .getActivitiesInStage(androidx.test.runner.lifecycle.Stage.RESUMED);
    }

    private static boolean isReady(GeneratedSlideView v) { return onMain(v::isReady); }

    private static void look(View v, AtomicReference<GeneratedSlideView> into) {
        if (v instanceof GeneratedSlideView && v.isShown()) into.set((GeneratedSlideView) v);
        else if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) look(((ViewGroup) v).getChildAt(i), into);
    }

    /** The web page in a card's view, whether it is that view or stands in it. */
    private static WebView page(View v) {
        if (v instanceof WebView) return (WebView) v;
        return onMain(() -> {
            for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) if (((ViewGroup) v).getChildAt(i) instanceof WebView) return (WebView) ((ViewGroup) v).getChildAt(i);
            return null;
        });
    }

    private static String js(WebView v, String line) throws Exception {
        java.util.concurrent.LinkedBlockingQueue<String> out = new java.util.concurrent.LinkedBlockingQueue<>();
        onMain(() -> v.evaluateJavascript(line, a -> out.add(String.valueOf(a))));
        String a = out.poll(10, TimeUnit.SECONDS);
        assertNotNull("the page answers", a);
        return a;
    }

    private static Bitmap shot(String name) throws Exception {
        Bitmap b = MotionEmu.ins().getUiAutomation().takeScreenshot().copy(Bitmap.Config.ARGB_8888, false);
        MotionEmu.save(b, new File(MotionEmu.dir("card-survives"), name + ".png"));
        return b;
    }

    private static boolean near(int a, int b) {
        return Math.abs(Color.red(a) - Color.red(b)) < 24 && Math.abs(Color.green(a) - Color.green(b)) < 24 && Math.abs(Color.blue(a) - Color.blue(b)) < 24;
    }

    static int count(Bitmap b, int colour) {
        int n = 0;
        int[] p = new int[b.getWidth() * b.getHeight()];
        b.getPixels(p, 0, b.getWidth(), 0, 0, b.getWidth(), b.getHeight());
        for (int c : p) if (near(c, colour)) n++;
        return n;
    }

    /** The part of the card's own points that are not the same. */
    private static float away(Bitmap a, Bitmap b) {
        int all = 0, bad = 0;
        for (int y = 0; y < a.getHeight(); y += 2) for (int x = 0; x < a.getWidth(); x += 2) {
            int c = a.getPixel(x, y);
            if (!near(c, GREEN) && !near(c, RED)) continue;
            all++;
            if (!near(c, b.getPixel(x, y))) bad++;
        }
        return all == 0 ? 1f : bad / (float) all;
    }
}
