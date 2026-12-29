package com.fadcam.ui.faditor.motion.emu;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;
import android.widget.EditText;

import androidx.fragment.app.Fragment;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.ui.faditor.FaditorEditorActivity;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.TextOverlayItem;
import com.fadcam.ui.faditor.project.ProjectStorage;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.InputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.Random;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/**
 * "Open an HTML file" in the Slide code sheet, and Import .html file, in the real editor. The phone's file chooser is
 * answered by the test; everything before and after it is the app's own. No film is made: FFmpeg crashes this emulator.
 */
@RunWith(AndroidJUnit4.class)
public final class StudioHtmlFileTest {

    private static final String WORDS = "Grüße, café €5";

    private Context app;
    private File folder;
    private Chooser chooser;

    /** Stands in for the phone's file chooser. */
    private static final class Chooser extends Instrumentation.ActivityMonitor {
        volatile Uri file;
        volatile List<String> kinds;
        volatile int asked;

        @Override public Instrumentation.ActivityResult onStartActivity(Intent i) {
            if (!Intent.ACTION_OPEN_DOCUMENT.equals(i.getAction())) return null;
            asked++;
            String[] k = i.getStringArrayExtra(Intent.EXTRA_MIME_TYPES);
            kinds = k == null ? null : Arrays.asList(k);
            return file == null ? new Instrumentation.ActivityResult(Activity.RESULT_CANCELED, null)
                    : new Instrumentation.ActivityResult(Activity.RESULT_OK, new Intent().setData(file));
        }
    }

    @Before public void chooser() {
        app = MotionEmu.ins().getTargetContext();
        android.accessibilityservice.AccessibilityServiceInfo eyes = MotionEmu.ins().getUiAutomation().getServiceInfo();
        eyes.flags |= android.accessibilityservice.AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS;
        MotionEmu.ins().getUiAutomation().setServiceInfo(eyes);
        folder = new File(app.getCacheDir(), "TEST_html");
        assertTrue(folder.isDirectory() || folder.mkdirs());
        chooser = new Chooser();
        MotionEmu.ins().addMonitor(chooser);
    }

    @After public void usual() throws Exception {
        MotionEmu.ins().removeMonitor(chooser);
        shell("settings put system font_scale 1.0");
        shell("settings put system user_rotation 0");
        shell("wm size reset");
        shell("wm density reset");
        File[] all = folder.listFiles();
        if (all != null) for (File f : all) f.delete();
        folder.delete();
    }

    @Test public void aFileComesIntoTheBoxAndIntoTheFilmOnApply() throws Exception {
        FaditorEditorActivity a = open(project("TEST html file"));
        try {
            fullScreenCard(a);
            String plain = written(a);
            sheet(a);
            shot("41-sheet");
            closeUp("42-icon-close-up", icon());
            assertNull("nothing to bring back yet", find(app.getString(R.string.html_file_undo)));
            float dp = app.getResources().getDisplayMetrics().density;
            android.graphics.Rect r = new android.graphics.Rect(), title = new android.graphics.Rect();
            icon().getBoundsInScreen(r);
            find(app.getString(R.string.studio_slidecode_title)).getBoundsInScreen(title);
            assertTrue("a finger's size: " + r, r.width() >= 48 * dp - 1 && r.height() >= 48 * dp - 1);
            assertTrue("level with the title and right of it", Math.abs(r.centerY() - title.centerY()) <= 2 * dp && r.left >= title.right);

            // Typed, not applied, and then a file from Windows.
            onMain(() -> box(a).getText().insert(0, "<!-- mine -->"));
            String typed = text(a), windows = card("windows-1252", WORDS, "");
            pick("page.htm", windows.getBytes(Charset.forName("windows-1252")));
            String want = card("utf-8", WORDS, "");
            inBox(a, want);
            assertTrue("files of another kind, or of none, can be chosen too", chooser.kinds != null && chooser.kinds.contains("*/*") && chooser.kinds.contains("text/html"));
            Thread.sleep(800);
            shot("43-file-in-the-box");
            assertEquals("the film has not changed", plain, written(a));

            assertTrue("one tap", click(app.getString(R.string.html_file_undo)));
            inBox(a, typed);
            assertTrue("and again", click(app.getString(R.string.html_file_undo)));
            inBox(a, want);

            byte[] utf16 = card("utf-16", WORDS + " two", "").getBytes(StandardCharsets.UTF_16LE), mark = new byte[utf16.length + 2];
            mark[0] = (byte) 0xff;
            mark[1] = (byte) 0xfe;
            System.arraycopy(utf16, 0, mark, 2, utf16.length);
            pick("without-an-ending", mark);
            want = card("utf-8", WORDS + " two", "");
            inBox(a, want);

            // What can't come in leaves the box alone, and the sheet says why.
            byte[] big = new byte[1024 * 1024 + 1];
            Arrays.fill(big, (byte) 'x');
            byte[] picture = {(byte) 0x89, 'P', 'N', 'G', 13, 10, 26, 10, 0, 0, 0, 13, 'I', 'H', 'D', 'R', 0, 0, 0, 1};
            refused(a, want, "empty.html", new byte[0], R.string.html_file_empty, "44-empty");
            refused(a, want, "picture.html", picture, R.string.html_file_not_text, "45-not-text");
            refused(a, want, "big.html", big, R.string.html_file_too_big_for_box, "46-too-big");
            chooser.file = Uri.fromFile(new File(folder, "gone.html"));
            assertTrue(click(app.getString(R.string.html_file_open)));
            await("said", app.getString(R.string.studio_toast_could_not_read_that_file));
            assertEquals("the box is as it was", want, text(a));
            chooser.file = null;
            assertTrue(click(app.getString(R.string.html_file_open)));
            Thread.sleep(1000);
            assertEquals("nothing chosen, nothing changed", want, text(a));

            assertEquals("still nothing in the film", plain, written(a));
            assertTrue(click(app.getString(R.string.studio_slidecode_apply)));
            for (int i = 0; i < 40 && !want.equals(written(a)); i++) Thread.sleep(250);
            assertEquals("Apply puts it in the film", want, written(a));
            Thread.sleep(1500);
            shot("47-applied");
            onMain(() -> invoke(a, "performUndo"));
            Thread.sleep(1000);
            assertEquals("one Undo and the card is as it was", plain, written(a));
        } finally {
            close(a);
        }
    }

    @Test public void aFileMayBeAnyonesSoItsPageAsksBeforeTheWeb() throws Exception {
        FaditorEditorActivity a = open(project("TEST html file web"));
        try {
            fullScreenCard(a);
            sheet(a);
            pick("theirs.html", card("utf-8", "Theirs", "<img src=\"https://example.com/a.png\">").getBytes(StandardCharsets.UTF_8));
            inBox(a, card("utf-8", "Theirs", "<img src=\"https://example.com/a.png\">"));
            assertTrue(click(app.getString(R.string.studio_slidecode_apply)));
            await("the question", "This card wants to load a picture from example.com.");
            shot("48-asks-first");
            assertTrue(click("Not now"));
        } finally {
            close(a);
        }
    }

    @Test public void withTheLargestLettersAndSideways() throws Exception {
        shell("settings put system font_scale 2.0");
        Thread.sleep(2000);
        FaditorEditorActivity a = open(project("TEST html file large"));
        try {
            fullScreenCard(a);
            sheet(a);
            shot("49-largest-letters");
            closeUp("49b-icon-close-up-largest-letters", icon());
            fits("in the largest letters");
        } finally {
            close(a);
        }
        shell("settings put system accelerometer_rotation 0");
        shell("settings put system user_rotation 1");
        Thread.sleep(2000);
        FaditorEditorActivity b = open(project("TEST html file sideways"));
        try {
            fullScreenCard(b);
            sheet(b);
            pick("page.html", card("utf-8", WORDS, "").getBytes(StandardCharsets.UTF_8));
            await("the way back is there", app.getString(R.string.html_file_undo));
            Thread.sleep(800);
            shot("50-sideways-largest-letters");
            fits("sideways");
        } finally {
            close(b);
        }
    }

    @Test public void onATablet() throws Exception {
        shell("wm size 1600x2560");
        shell("wm density 320");
        Thread.sleep(3000);
        FaditorEditorActivity a = open(project("TEST html file tablet"));
        try {
            fullScreenCard(a);
            sheet(a);
            pick("page.html", card("utf-8", WORDS, "").getBytes(StandardCharsets.UTF_8));
            await("the way back is there", app.getString(R.string.html_file_undo));
            Thread.sleep(800);
            shot("51-tablet");
            fits("on a tablet");
        } finally {
            close(a);
        }
    }

    /** What the sheet promises of Import .html file: a page too big for the box comes in as a card, its letters right. */
    @Test public void theImportTakesABigFileWithItsLetters() throws Exception {
        FaditorEditorActivity a = open(project("TEST html import"));
        try {
            byte[] pixels = new byte[3 * 1024 * 1024];
            new Random(1).nextBytes(pixels);
            String picture = "<img src=\"data:image/png;base64," + Base64.getEncoder().encodeToString(pixels) + "\">";
            imports(a, "big.html", card("windows-1252", WORDS, picture).getBytes(Charset.forName("windows-1252")));
            assertEquals("the whole page", card("utf-8", WORDS, picture), cardIn(a, 60));
            Thread.sleep(1500);
            shot("52-big-import");

            byte[] none = {};
            imports(a, "empty.html", none);
            await("said", app.getString(R.string.html_file_empty));
            shot("53-import-empty");
        } finally {
            close(a);
        }
    }

    /** The file comes slowly, and meanwhile the editor has another project, or is closed. */
    @Test public void aSlowFileGoesNowhereElse() throws Exception {
        FaditorEditorActivity a = open(project("TEST html slow"));
        FaditorProject mine = now(a), other = project("TEST html other");
        try {
            File slow = pipe("slow-1.html");
            startImport(a, slow);
            onMain(() -> set(a, "project", other));
            feed(slow, card("utf-8", "Late", ""));
            Thread.sleep(3000);
            assertNull("nothing in the project opened since", cardOf(other));
            onMain(() -> set(a, "project", mine));
            assertNull("nor behind the back of the one that was open", cardOf(mine));

            slow = pipe("slow-2.html");
            startImport(a, slow);
            onMain(a::finish);
            Thread.sleep(3000);
            feed(slow, card("utf-8", "Too late", ""));
            Thread.sleep(3000);
            assertNull("nothing once the editor is closed", cardOf(mine));
            assertNull("nothing in the project's file", cardOf(new ProjectStorage(app).load(mine.getId())));
        } finally {
            onMain(() -> set(a, "project", mine));
            close(a);
        }
    }

    // ── the steps ──

    private void pick(String name, byte[] bytes) throws Exception {
        File f = new File(folder, name);
        Files.write(f.toPath(), bytes);
        chooser.file = Uri.fromFile(f);
        int before = chooser.asked;
        assertTrue("the icon is there", click(app.getString(R.string.html_file_open)));
        for (int i = 0; i < 40 && chooser.asked == before; i++) Thread.sleep(100);
        assertEquals("the phone's own chooser opened", before + 1, chooser.asked);
    }

    private void refused(FaditorEditorActivity a, String box, String name, byte[] bytes, int words, String picture) throws Exception {
        pick(name, bytes);
        await(name, app.getString(words));
        Thread.sleep(500);
        shot(picture);
        AccessibilityNodeInfo root = find(app.getString(words)).getWindow().getRoot();
        assertFalse("said in the sheet itself", root.findAccessibilityNodeInfosByText(app.getString(R.string.studio_slidecode_title)).isEmpty());
        assertEquals("the box is as it was", box, text(a));
    }

    private void imports(FaditorEditorActivity a, String name, byte[] bytes) throws Exception {
        File f = new File(folder, name);
        Files.write(f.toPath(), bytes);
        startImport(a, f);
    }

    private void startImport(FaditorEditorActivity a, File f) throws Exception {
        chooser.file = Uri.fromFile(f);
        int before = chooser.asked;
        onMain(() -> invoke(a, "showSlideImportSheet"));
        await("the import sheet", app.getString(R.string.studio_slideimport_import_file));
        Thread.sleep(800);
        // On top of the video: that card's film is drawn without FFmpeg.
        assertTrue(click(app.getString(R.string.studio_slideimport_as_object)));
        assertTrue(click(app.getString(R.string.studio_slideimport_import_file)));
        for (int i = 0; i < 40 && chooser.asked == before; i++) Thread.sleep(100);
        assertEquals("the phone's own chooser opened", before + 1, chooser.asked);
        Thread.sleep(500);
    }

    /** A file that gives nothing until it is fed. */
    private File pipe(String name) throws Exception {
        File f = new File(folder, name);
        android.system.Os.mkfifo(f.getPath(), 0600);
        return f;
    }

    private static void feed(File pipe, String words) throws Exception {
        Thread t = new Thread(() -> {
            try (java.io.FileOutputStream o = new java.io.FileOutputStream(pipe)) {
                o.write(words.getBytes(StandardCharsets.UTF_8));
            } catch (Exception e) {
                MotionEmu.log("the pipe: " + e);
            }
        });
        t.setDaemon(true);
        t.start();
        t.join(10_000);
        assertFalse("somebody was reading it", t.isAlive());
    }

    private void fits(String where) {
        android.graphics.Rect icon = new android.graphics.Rect(), title = new android.graphics.Rect(), back = new android.graphics.Rect();
        icon().getBoundsInScreen(icon);
        find(app.getString(R.string.studio_slidecode_title)).getBoundsInScreen(title);
        AccessibilityNodeInfo undo = find(app.getString(R.string.html_file_undo));
        if (undo != null) undo.getBoundsInScreen(back);
        assertTrue(where + ": on the screen, beside the title: " + icon + title + back, icon.width() > 0 && icon.left >= title.right
                && Math.abs(icon.centerY() - title.centerY()) <= icon.height() / 4 && (undo == null || back.left >= title.right && back.right <= icon.left));
    }

    private AccessibilityNodeInfo icon() {
        AccessibilityNodeInfo n = find(app.getString(R.string.html_file_open));
        assertTrue("TalkBack and a long press have its words", n != null);
        return n;
    }

    private static EditText box(FaditorEditorActivity a) {
        Fragment f = a.getSupportFragmentManager().findFragmentByTag("slideCode");
        AtomicReference<EditText> got = new AtomicReference<>();
        if (f != null && f.getView() != null) edit(f.getView(), got);
        assertTrue("the box is there", got.get() != null);
        return got.get();
    }

    private static void edit(View v, AtomicReference<EditText> into) {
        if (v instanceof EditText) into.set((EditText) v);
        else if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) edit(((ViewGroup) v).getChildAt(i), into);
    }

    private static String text(FaditorEditorActivity a) {
        AtomicReference<String> t = new AtomicReference<>();
        onMain(() -> t.set(box(a).getText().toString()));
        return t.get();
    }

    private static void inBox(FaditorEditorActivity a, String want) throws Exception {
        for (int i = 0; i < 60 && !want.equals(text(a)); i++) Thread.sleep(100);
        assertEquals("in the box", want, text(a));
    }

    private static void sheet(FaditorEditorActivity a) throws Exception {
        onMain(() -> invoke(a, "showSlideCodeSheet", new Class<?>[]{Clip.class}, fullCard(a)));
        await("the sheet", "Slide code");
        Thread.sleep(1500);
    }

    private static String card(String charset, String words, String more) {
        return "<!doctype html>\n<html><head><meta charset=\"" + charset + "\"><style>html,body{margin:0;color:#fff}"
                + "#stage{width:1080px;height:1920px;position:relative;overflow:hidden;background:#222}#label{font-size:150px}</style></head><body><div id=\"stage\">"
                + "<div id=\"label\">" + words + "</div>" + more + "</div><script src=\"gsap.min.js\"></script><script src=\"faditor_runtime.js\"></script><script>"
                + "const tl = gsap.timeline({ paused: true });tl.to('#label', { x: 40, duration: 1 });Faditor.register(tl, 1000);</script></body></html>";
    }

    // ── the pieces ──

    private FaditorProject project(String name) throws Exception {
        FaditorProject p = new FaditorProject(name);
        File media = new File(new ProjectStorage(app).projectDir(p.getId()), "media");
        assertTrue(media.isDirectory() || media.mkdirs());
        File f = new File(media, "TEST_html.mp4");
        MotionFootageTransitionTest.film(f, 640, 360, 90);
        Clip c = new Clip(Uri.fromFile(f), 3000);
        c.setOutPointMs(3000);
        c.setAudioMuted(true);
        p.getTimeline().addClip(c);
        p.setCanvasPreset("9_16");
        return p;
    }

    /** A full-screen card, and no film made of it: FFmpeg's ARM code crashes this kind of emulator. */
    private static void fullScreenCard(FaditorEditorActivity a) throws Exception {
        java.util.concurrent.ExecutorService none = new ThreadPoolExecutor(1, 1, 1, TimeUnit.SECONDS, new LinkedBlockingQueue<>()) {
            @Override public void execute(Runnable r) { }
        };
        onMain(() -> {
            set(a, "slideRenderExecutor", none);
            invoke(a, "importSlideHtml", new Class<?>[]{String.class, String.class, boolean.class}, card("utf-8", "Hello there", ""), "test", false);
        });
        Thread.sleep(2000);
    }

    private static Clip fullCard(FaditorEditorActivity a) {
        for (int i = 0; i < now(a).getTimeline().getClipCount(); i++) {
            if (now(a).getTimeline().getClip(i).isGeneratedSlide()) return now(a).getTimeline().getClip(i);
        }
        throw new AssertionError("no full-screen card in the film");
    }

    private static String written(FaditorEditorActivity a) throws Exception { return file(fullCard(a).getGeneratedSource().htmlUri); }

    private static String file(String uri) throws Exception {
        return new String(Files.readAllBytes(new File(Uri.parse(uri).getPath()).toPath()), StandardCharsets.UTF_8);
    }

    private static TextOverlayItem cardOf(FaditorProject p) {
        TextOverlayItem last = null;
        for (TextOverlayItem o : p.getTimeline().getTextOverlays()) if (o.isGeneratedSlide()) last = o;
        return last;
    }

    private static String cardIn(FaditorEditorActivity a, int seconds) throws Exception {
        for (int i = 0; i < seconds * 4 && cardOf(now(a)) == null; i++) Thread.sleep(250);
        if (cardOf(now(a)) == null) shot("never-imported");
        assertTrue("the card came in", cardOf(now(a)) != null);
        return file(cardOf(now(a)).getGeneratedSource().htmlUri);
    }

    private static FaditorProject now(FaditorEditorActivity a) {
        try {
            Field f = FaditorEditorActivity.class.getDeclaredField("project");
            f.setAccessible(true);
            return (FaditorProject) f.get(a);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }

    private static void set(FaditorEditorActivity a, String name, Object to) {
        try {
            Field f = FaditorEditorActivity.class.getDeclaredField(name);
            f.setAccessible(true);
            f.set(a, to);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }

    private static AccessibilityNodeInfo find(String text) {
        for (AccessibilityWindowInfo w : MotionEmu.ins().getUiAutomation().getWindows()) {
            AccessibilityNodeInfo root = w.getRoot();
            if (root == null) continue;
            for (AccessibilityNodeInfo n : root.findAccessibilityNodeInfosByText(text)) {
                if (n.getText() != null && text.equalsIgnoreCase(n.getText().toString())) return n;
                if (n.getContentDescription() != null && text.contentEquals(n.getContentDescription())) return n;
            }
        }
        return null;
    }

    private static void await(String what, String text) throws Exception {
        for (int i = 0; i < 120; i++) {
            if (find(text) != null) return;
            Thread.sleep(250);
        }
        shot("never-came");
        throw new AssertionError(what + ": \"" + text + "\" never came");
    }

    private static boolean click(String text) {
        for (AccessibilityNodeInfo at = find(text); at != null; at = at.getParent()) {
            if (at.isClickable()) return at.performAction(AccessibilityNodeInfo.ACTION_CLICK);
        }
        return false;
    }

    private FaditorEditorActivity open(FaditorProject p) throws Exception {
        assertTrue("the project saves", new ProjectStorage(app).save(p));
        app.startActivity(new Intent(app, FaditorEditorActivity.class)
                .putExtra(FaditorEditorActivity.EXTRA_PROJECT_ID, p.getId()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        AtomicReference<FaditorEditorActivity> found = new AtomicReference<>();
        for (int i = 0; i < 80 && found.get() == null; i++) {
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

    private static File picture(String name) { return new File(MotionEmu.dir("html-file"), name + ".png"); }

    private static void shot(String name) throws Exception {
        MotionEmu.save(MotionEmu.ins().getUiAutomation().takeScreenshot(), picture(name));
    }

    private static void closeUp(String name, AccessibilityNodeInfo of) throws Exception {
        android.graphics.Rect r = new android.graphics.Rect();
        of.getBoundsInScreen(r);
        android.graphics.Bitmap all = MotionEmu.ins().getUiAutomation().takeScreenshot().copy(android.graphics.Bitmap.Config.ARGB_8888, false);
        r.inset(-r.width(), -r.height() / 2);
        assertTrue(r.intersect(0, 0, all.getWidth(), all.getHeight()));
        android.graphics.Bitmap part = android.graphics.Bitmap.createBitmap(all, r.left, r.top, r.width(), r.height());
        MotionEmu.save(android.graphics.Bitmap.createScaledBitmap(part, r.width() * 3, r.height() * 3, true), picture(name));
    }

    private static String shell(String command) throws Exception {
        try (InputStream in = new ParcelFileDescriptor.AutoCloseInputStream(MotionEmu.ins().getUiAutomation().executeShellCommand(command))) {
            java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream();
            for (int c; (c = in.read()) != -1; ) o.write(c);
            return o.toString();
        }
    }

    private static void onMain(Runnable r) { MotionEmu.ins().runOnMainSync(r); }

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
