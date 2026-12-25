package com.fadcam.ui.faditor.motion.emu;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Rect;
import android.net.Uri;
import android.os.SystemClock;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.FaditorEditorActivity;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.GeneratedSource;
import com.fadcam.ui.faditor.model.TextOverlayItem;
import com.fadcam.ui.faditor.project.ProjectStorage;
import com.fadcam.ui.faditor.slides.GeneratedSlideView;
import com.fadcam.ui.faditor.slides.SlideCache;
import com.fadcam.ui.faditor.slides.SlideRenderer;

import org.junit.After;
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
 * must live, and the card must come back as it was, once; after that it says so and waits for the person. (The film of a card: {@link SlideFilmSurvivesTest}.)
 */
@RunWith(AndroidJUnit4.class)
public final class SlideViewSurvivesTest {

    public static final int GREEN = 0xFF118844, RED = 0xFFDD2222;

    private Context app;
    private Activity editor;

    /** The real editor with a card over a film. The card's view is looked for anew each time: the editor may make another. */
    private void open(String name) throws Exception {
        app = MotionEmu.ins().getTargetContext();
        FaditorProject p = new FaditorProject(name);
        File film = new File(app.getCacheDir(), "TEST_survives.mp4");
        MotionFootageTransitionTest.film(film, 640, 360, 90);
        Clip c = new Clip(Uri.fromFile(film), 3000);
        c.setOutPointMs(3000);
        p.getTimeline().addClip(c);
        p.setCanvasPreset("9_16");
        p.getTimeline().addTextOverlay(card(new ProjectStorage(app).projectDir(p.getId()), 3000));
        assertTrue(new ProjectStorage(app).save(p));
        start(p.getId());
    }

    private void start(String id) throws Exception {
        app.startActivity(new Intent(app, FaditorEditorActivity.class)
                .putExtra(FaditorEditorActivity.EXTRA_PROJECT_ID, id).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        assertTrue("a card is on show and ready", until(120, () -> cardNow() != null && isReady(cardNow())));
        editor = editorInFront();
    }

    /** The editor draws its cards for the film meanwhile, in a screen of its own over it: waits until the editor is in front for good. */
    public static Activity editorInFront() throws Exception {
        int inFront = 0;
        for (int i = 0; i < 1200 && inFront < 25; i++) {
            Thread.sleep(200);
            inFront = onMain(() -> !resumed().isEmpty() && resumed().iterator().next() instanceof FaditorEditorActivity) ? inFront + 1 : 0;
        }
        assertTrue("the editor is up", inFront >= 25);
        return onMain(() -> resumed().iterator().next());
    }

    @After public void close() throws Exception {
        if (editor != null) onMain(editor::finish);
        Thread.sleep(1500);
    }

    private static final String PLACE = "getComputedStyle(document.getElementById('label')).transform";

    @Test public void aCardComesBackOnceThenWaitsForThePerson() throws Exception {
        open("TEST card survives");
        GeneratedSlideView v = cardNow();
        onMain(() -> v.seekTo(700));
        until(60, () -> moved(v).contains("28"));
        String place = moved(v);
        assertTrue("it moves with the time: " + place, place.contains("28"));
        // The page has moved its word before the screen shows it: until the word stands there, 28 of the card's own points in.
        Bitmap before = shot("1-before", b -> count(b, RED) > 5_000 && word(b) > 25);
        assertTrue("the word is seen where it moved to: " + word(before), word(before) > 25);
        assertTrue("it is seen: " + count(before, GREEN) + " " + count(before, RED), count(before, GREEN) > 20_000 && count(before, RED) > 5_000);

        assertTrue("no scroll bar, as in the film", !onMain(() -> page(v).isVerticalScrollBarEnabled() || page(v).isHorizontalScrollBarEnabled()));

        WebView old = page(v);
        crash(app, "chrome://crash");
        MotionEmu.log("the app lives after a crash");
        assertTrue("a new page in the dead one's place, ready", until(60, () -> page(v) != null && page(v) != old && isReady(v)));
        until(60, () -> place.equals(moved(v)));
        assertEquals("at the moment it was showing", place, moved(v));
        Bitmap after = shot("2-back", b -> away(before, b) < 0.01f && word(b) == word(before));
        assertEquals("the word too", word(before), word(after));
        assertTrue("the same picture: " + away(before, after), away(before, after) < 0.01f);

        crash(app, "chrome://crash");
        assertTrue("a second crash: it says so", until(30, () -> calm(v)));
        for (int i = 0; i < 24; i++) {
            Thread.sleep(250);
            assertTrue("and stays so, no page is made over and over", calm(v) && page(v) == null);
        }
        Bitmap said = shot("3-says-so", b -> count(b, RED) < 2_000);
        wordsAreWhole(v);
        assertTrue("the card is gone, the film under it is in sight: " + count(said, RED), count(said, RED) < 2_000);

        tap(button(v));
        assertTrue("Try again brings it back", until(60, () -> !calm(v) && isReady(v)));
        until(60, () -> place.equals(moved(v)));
        assertEquals("at the same moment", place, moved(v));
        Bitmap again = shot("4-tried-again", b -> away(before, b) < 0.01f && word(b) == word(before));
        assertEquals("the word too", word(before), word(again));
        assertTrue("the same picture again: " + away(before, again), away(before, again) < 0.01f);

        crash(app, "chrome://crash");
        assertTrue("a third crash: at once the same words", until(30, () -> calm(v)));
        tap(button(v));
        assertTrue("and never a dead end", until(60, () -> !calm(v) && isReady(v)));
        assertTrue("the editor is still up", !editor.isFinishing() && !editor.isDestroyed());
    }

    @Test public void aPhoneShortOfMemoryIsNotTheCardsFault() throws Exception {
        open("TEST card and memory");
        GeneratedSlideView v = cardNow();
        for (int round = 1; round <= 3; round++) {
            WebView old = page(v);
            boolean crashed = crash(app, "chrome://kill");
            MotionEmu.log("kill " + round + ": Android says crashed = " + crashed);
            assertTrue("the emulator gives a real loss that is no crash", !crashed);
            assertTrue("back quietly, time " + round, until(60, () -> page(v) != null && page(v) != old && isReady(v)));
        }
        crash(app, "chrome://kill");
        assertTrue("not for ever: then it says so", until(30, () -> calm(v)));
        shot("5-memory-says-so");
        tap(button(v));
        assertTrue("Try again brings it back", until(60, () -> !calm(v) && isReady(v)));
    }

    @Test public void aFullScreenCardHasTheSameWayBack() throws Exception {
        app = MotionEmu.ins().getTargetContext();
        FaditorProject p = new FaditorProject("TEST full card survives");
        p.setCanvasPreset("9_16");
        File dir = new ProjectStorage(app).projectDir(p.getId());
        p.getTimeline().addClip(full(dir, card(dir, 3000).getGeneratedSource().htmlUri, "full"));
        assertTrue(new ProjectStorage(app).save(p));
        start(p.getId());
        GeneratedSlideView v = cardNow();
        for (int i = 0; i < 4 && !calm(v); i++) {
            WebView old = page(v);
            crash(app, "chrome://crash");
            assertTrue("back, or it says so", until(60, () -> calm(v) || page(v) != null && page(v) != old && isReady(v)));
        }
        assertTrue("it says so", calm(v));
        shot("7-full-says-so");
        wordsAreWhole(v);
        tap(button(v));
        assertTrue("Try again brings it back", until(60, () -> !calm(v) && isReady(v)));
        assertTrue("and seen", count(shot("8-full-back", b -> count(b, GREEN) > 20_000), GREEN) > 20_000);
    }

    @Test public void theEditorIsLeftAndOpenedAgain() throws Exception {
        open("TEST card reopened");
        String id = editor.getIntent().getStringExtra(FaditorEditorActivity.EXTRA_PROJECT_ID);
        crash(app, "chrome://crash");
        Activity left = editor;
        onMain(left::finish);
        assertTrue("the editor is left", until(60, left::isDestroyed));
        start(id);
        GeneratedSlideView v = cardNow();
        assertTrue("the card is there", isReady(v) && !calm(v));
        Bitmap b = shot("6-reopened", s -> count(s, GREEN) > 20_000);
        assertTrue("and seen: " + count(b, GREEN), count(b, GREEN) > 20_000);
    }

    /** The card's page file is gone: it says so, with nothing to try, and is back by itself once the file is. */
    @Test public void aCardWhosePageIsMissingSaysSo() throws Exception {
        app = MotionEmu.ins().getTargetContext();
        FaditorProject p = new FaditorProject("TEST card without its page");
        File film = new File(app.getCacheDir(), "TEST_survives.mp4"), dir = new ProjectStorage(app).projectDir(p.getId());
        MotionFootageTransitionTest.film(film, 640, 360, 90);
        Clip c = new Clip(Uri.fromFile(film), 3000);
        c.setOutPointMs(3000);
        p.getTimeline().addClip(c);
        p.setCanvasPreset("9_16");
        p.getTimeline().addTextOverlay(card(dir, 3000));
        assertTrue(new ProjectStorage(app).save(p));
        assertTrue(new File(dir, "slides/survives.html").delete());
        app.startActivity(new Intent(app, FaditorEditorActivity.class)
                .putExtra(FaditorEditorActivity.EXTRA_PROJECT_ID, p.getId()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        assertTrue("it says so", until(120, () -> cardNow() != null && cardNow().isMissing()));
        editor = editorInFront();
        saysMissing(cardNow(), "9-no-page");
        card(dir, 3000);
        assertTrue("the page is there again: so is the card, by itself", until(60, () -> !cardNow().isMissing() && isReady(cardNow())));
        assertTrue("and seen", count(shot("10-page-back", b -> count(b, GREEN) > 20_000), GREEN) > 20_000);
    }

    private static void saysMissing(GeneratedSlideView v, String name) throws Exception {
        assertTrue("it says so", v.isMissing());
        assertTrue("no button that can't help", button(v) == null);
        wordsAreWhole(v);
        Bitmap b = shot(name, s -> count(s, GREEN) < 2_000);
        assertTrue("no other card in its place: " + count(b, GREEN), count(b, GREEN) < 2_000);
    }

    /** Two full-screen cards; the second one's page is gone. The first one's picture must not stay in its place. */
    @Test public void aFullScreenCardWithoutItsPageIsNotTheOneBefore() throws Exception {
        app = MotionEmu.ins().getTargetContext();
        FaditorProject p = new FaditorProject("TEST full card without its page");
        p.setCanvasPreset("9_16");
        File dir = new ProjectStorage(app).projectDir(p.getId()), gone = new File(dir, "slides/gone.html");
        p.getTimeline().addClip(full(dir, card(dir, 3000).getGeneratedSource().htmlUri, "full"));
        p.getTimeline().addClip(full(dir, Uri.fromFile(gone).toString(), "gone"));
        assertTrue(new ProjectStorage(app).save(p));
        start(p.getId());
        assertTrue("the first one is seen", count(shot("11-the-one-before", b -> count(b, GREEN) > 20_000), GREEN) > 20_000);
        java.lang.reflect.Method go = FaditorEditorActivity.class.getDeclaredMethod("seekMarkerPosition", long.class);
        go.setAccessible(true);
        onMain(() -> {
            try {
                go.invoke(editor, 4000L);
            } catch (ReflectiveOperationException e) {
                throw new AssertionError("the playhead", e);
            }
        });
        assertTrue("the second one says so", until(60, () -> cardNow() != null && cardNow().isMissing()));
        saysMissing(cardNow(), "12-full-no-page");
        try (java.io.InputStream in = new java.io.FileInputStream(new File(dir, "slides/survives.html")); FileOutputStream o = new FileOutputStream(gone)) {
            byte[] some = new byte[8192];
            for (int n; (n = in.read(some)) > 0; ) o.write(some, 0, n);
        }
        assertTrue("the page is back: so is the card, by itself", until(60, () -> !cardNow().isMissing() && isReady(cardNow())));
        assertTrue("and seen", count(shot("13-full-page-back", b -> count(b, GREEN) > 20_000), GREEN) > 20_000);
    }

    /** The words on the plate in the small preview of a phone held sideways, at ordinary and at the largest letters: whole, and not tiny. */
    @Test public void theWordsInASmallPreviewAtTheLargestLetters() throws Exception {
        app = MotionEmu.ins().getTargetContext();
        for (float letters : new float[]{1f, 2f}) for (int[] dp : new int[][]{{84, 150}, {266, 150}}) {
            android.content.res.Configuration big = new android.content.res.Configuration(app.getResources().getConfiguration());
            big.fontScale = letters;
            Context c = new android.view.ContextThemeWrapper(app.createConfigurationContext(big), app.getApplicationInfo().theme);
            float d = c.getResources().getDisplayMetrics().density;
            int w = Math.round(dp[0] * d), h = Math.round(dp[1] * d);
            Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            float[] size = new float[1];
            onMain(() -> {
                GeneratedSlideView v = new GeneratedSlideView(c);
                v.loadSlide(new File(app.getCacheDir(), "TEST_not_there.html"));
                v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
                v.layout(0, 0, w, h);
                android.graphics.Canvas on = new android.graphics.Canvas(b);
                on.drawColor(0xFF445566);
                v.draw(on);
                wordsAreWhole(v);
                android.widget.TextView t = words(v);
                size[0] = t.getTextSize() * ((View) t.getParent()).getScaleX() / d;
                v.destroy();
            });
            String name = "14-letters-" + letters + "-" + dp[0] + "x" + dp[1];
            File to = new File(app.getFilesDir(), "avatar-emu/card-survives");
            to.mkdirs();
            MotionEmu.save(b, new File(to, name + ".png"));
            MotionEmu.log(name + ": the words stand " + size[0] + " dp high");
            assertTrue(name + " can be read: " + size[0], size[0] >= 8);
        }
    }

    private static android.widget.TextView words(View v) {
        if (v instanceof android.widget.TextView) return (android.widget.TextView) v;
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) {
            android.widget.TextView t = words(((ViewGroup) v).getChildAt(i));
            if (t != null) return t;
        }
        return null;
    }

    // ---- the pieces, also for SlideFilmSurvivesTest

    /** A full-screen card of three seconds. Its film is there already: drawing one ends in ffmpeg, which this emulator can't run. */
    private static Clip full(File dir, String page, String name) throws Exception {
        GeneratedSource full = new GeneratedSource(GeneratedSource.MODE_FULLSCREEN, page, name, 3000, 540, 960);
        Clip plan = new Clip(Uri.EMPTY, 3000);
        plan.setOutPointMs(3000);
        String state = SlideRenderer.renderStateHash(plan, full);
        SlideCache cache = new SlideCache(dir);
        cache.getCacheDir().mkdirs();
        File drawn = cache.mp4ForState(name, state);
        MotionFootageTransitionTest.film(drawn, 540, 960, 90);
        full.renderStateHash = state;
        full.renderCacheUri = Uri.fromFile(drawn).toString();
        Clip c = new Clip(Uri.fromFile(drawn), 3000);
        c.setOutPointMs(3000);
        c.setGeneratedSource(full);
        return c;
    }

    /** A card that fills the picture: green, a red box, and a word that moves with the time. */
    public static TextOverlayItem card(File project, long ms) throws Exception {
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

    /**
     * Android's own ways to lose a page, in a page of its own that can take it: chrome://crash and chrome://kill. Comes
     * back once the process is gone, with what Android called it: crashed or not.
     */
    public static boolean crash(Context app, String how) throws Exception {
        boolean[] crashed = new boolean[1];
        CountDownLatch gone = new CountDownLatch(1);
        AtomicReference<WebView> bad = new AtomicReference<>();
        onMain(() -> {
            WebView w = new WebView(app);
            bad.set(w);
            w.setWebViewClient(new WebViewClient() {
                @Override public boolean onRenderProcessGone(WebView view, RenderProcessGoneDetail d) {
                    MotionEmu.log("page process gone, crashed " + d.didCrash());
                    crashed[0] = d.didCrash();
                    gone.countDown();
                    return true;
                }
            });
            w.loadUrl(how);
        });
        assertTrue("the page process was lost", gone.await(60, TimeUnit.SECONDS));
        onMain(() -> bad.get().destroy());
        Thread.sleep(300);                                                   // the app's other pages have heard of it too
        return crashed[0];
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

    private static boolean until(int seconds, java.util.function.BooleanSupplier s) throws Exception {
        for (int i = 0; i < seconds * 5; i++) {
            if (s.getAsBoolean()) return true;
            Thread.sleep(200);
        }
        return s.getAsBoolean();
    }

    private static GeneratedSlideView cardNow() {
        AtomicReference<GeneratedSlideView> r = new AtomicReference<>();
        onMain(() -> { for (Activity a : resumed()) look(a.getWindow().getDecorView(), r); });
        return r.get();
    }

    private static boolean calm(GeneratedSlideView v) { return onMain(v::isCalm); }

    private static Button button(View v) {
        if (v instanceof Button) return (Button) v;
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) {
            Button b = button(((ViewGroup) v).getChildAt(i));
            if (b != null) return b;
        }
        return null;
    }

    /** A finger on the middle of it, through everything that lies above. */
    private static void tap(Button b) throws Exception {
        assertNotNull("there is a button", b);
        Rect r = new Rect();
        onMain(() -> { b.getGlobalVisibleRect(r); });
        MotionEmu.log("a finger on " + b.getText() + " at " + r);
        long at = SystemClock.uptimeMillis();
        for (int k = 0; k < 2; k++) {
            MotionEvent e = MotionEvent.obtain(at, at + k * 60, k == 0 ? MotionEvent.ACTION_DOWN : MotionEvent.ACTION_UP, r.exactCenterX(), r.exactCenterY(), 0);
            e.setSource(InputDevice.SOURCE_TOUCHSCREEN);
            assertTrue("the finger lands", MotionEmu.ins().getUiAutomation().injectInputEvent(e, true));
            e.recycle();
        }
    }

    private static void wordsAreWhole(View v) {
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) wordsAreWhole(((ViewGroup) v).getChildAt(i));
        if (!(v instanceof android.widget.TextView)) return;
        android.widget.TextView t = (android.widget.TextView) v;
        assertTrue("no words are cut: " + t.getText(), t.getLayout().getHeight() <= t.getHeight() - t.getCompoundPaddingTop() - t.getCompoundPaddingBottom());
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

    /** Where the card's word is. */
    private static String moved(GeneratedSlideView v) {
        try {
            return js(page(v), PLACE);
        } catch (Exception e) {
            throw new AssertionError("the page answers", e);
        }
    }

    private static String js(WebView v, String line) throws Exception {
        java.util.concurrent.LinkedBlockingQueue<String> out = new java.util.concurrent.LinkedBlockingQueue<>();
        onMain(() -> v.evaluateJavascript(line, a -> out.add(String.valueOf(a))));
        String a = out.poll(60, TimeUnit.SECONDS);
        assertNotNull("the page answers", a);
        return a;
    }

    /** The screen once it is so, or as it is after half a minute; what is asked of it is asserted by the caller. */
    private static Bitmap shot(String name, java.util.function.Predicate<Bitmap> so) throws Exception {
        Bitmap b = shot(name);
        for (int i = 0; i < 60 && !so.test(b); i++) {
            Thread.sleep(500);
            b = shot(name);
        }
        return b;
    }

    private static Bitmap shot(String name) throws Exception {
        Bitmap b = MotionEmu.ins().getUiAutomation().takeScreenshot().copy(Bitmap.Config.ARGB_8888, false);
        File d = new File(MotionEmu.ins().getTargetContext().getFilesDir(), "avatar-emu/card-survives");   // the folder that is kept from every class of a run
        d.mkdirs();
        MotionEmu.save(b, new File(d, name + ".png"));
        return b;
    }

    private static boolean near(int a, int b) {
        return Math.abs(Color.red(a) - Color.red(b)) < 24 && Math.abs(Color.green(a) - Color.green(b)) < 24 && Math.abs(Color.blue(a) - Color.blue(b)) < 24;
    }

    public static int count(Bitmap b, int colour) {
        int n = 0;
        int[] p = new int[b.getWidth() * b.getHeight()];
        b.getPixels(p, 0, b.getWidth(), 0, 0, b.getWidth(), b.getHeight());
        for (int c : p) if (near(c, colour)) n++;
        return n;
    }

    /** How far in the card's word begins, in the card's own points (it is 540 wide); -1 without one. */
    private static int word(Bitmap b) {
        int left = b.getWidth(), right = -1, top = b.getHeight();
        for (int y = 0; y < b.getHeight(); y += 2) for (int x = 0; x < b.getWidth(); x++) {
            if (!near(b.getPixel(x, y), GREEN)) continue;
            left = Math.min(left, x);
            right = Math.max(right, x);
            top = Math.min(top, y);
        }
        if (right < 0) return -1;
        float point = (right - left + 1) / 540f;
        for (int x = left; x < right; x++) for (int y = top; y < Math.min(b.getHeight(), top + 80 * point); y++) {
            int c = b.getPixel(x, y);
            if (Color.red(c) > 200 && Color.green(c) > 200 && Color.blue(c) > 200) return Math.round((x - left) / point);
        }
        return -1;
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
