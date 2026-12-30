package com.fadcam.fadrec.ui;

import static com.fadcam.fadrec.ui.HoverRig.main;
import static com.fadcam.fadrec.ui.HoverRig.shell;
import static com.fadcam.fadrec.ui.HoverRig.sleep;
import static com.fadcam.fadrec.ui.HoverRig.ui;
import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;
import static org.junit.Assume.assumeTrue;

import android.accessibilityservice.AccessibilityServiceInfo;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.os.Build;
import android.os.SystemClock;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.util.DisplayMetrics;
import android.util.Log;
import android.view.View;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.fadcam.fadrec.ui.annotation.AnnotationLayer;
import com.fadcam.fadrec.ui.annotation.AnnotationPage;
import com.fadcam.fadrec.ui.annotation.AnnotationState;
import com.fadcam.fadrec.ui.annotation.ProjectFileManager;
import com.fadcam.fadrec.ui.annotation.objects.AnnotationObject;
import com.fadcam.fadrec.ui.annotation.objects.PathObject;
import com.fadcam.fadrec.ui.annotation.objects.ShapeObject;
import com.fadcam.fadrec.ui.annotation.objects.TextObject;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.List;

import cc.joycreator.joybrush.android.library.DrawingLibrary;
import cc.joycreator.joybrush.android.library.ScreenDrawingImport;
import cc.joycreator.joybrush.android.library.ScreenDrawings;

/**
 * FLD-f step 1: a drawing made with the floating recorder, opened in JoyBrush. The recorder's own view draws each page, and
 * JoyBrush's copy of it is held beside it, pixel by pixel; the recorder's file is the same bytes afterwards. Then the same
 * through JoyBrush's menu with a finger, and what a damaged, an empty and a very big one do.
 */
@RunWith(AndroidJUnit4.class)
public class ScreenDrawingInJoyBrushTest {
    private static final String TAG = "ScreenDrawing";
    private static final String NAME = "TEST lesson";
    private Context app;
    private int w, h;
    private File file;

    @Before public void fresh() throws Exception {
        // It deletes the screen drawings to start clean: a cloud emulator only, never somebody's phone.
        assumeTrue("SKIPPED: emulators only", Build.HARDWARE.contains("ranchu") || Build.HARDWARE.contains("goldfish"));
        app = InstrumentationRegistry.getInstrumentation().getTargetContext();
        shell("appops set " + app.getPackageName() + " MANAGE_EXTERNAL_STORAGE allow");
        HoverCase.delete(HoverCase.drawings());
        DisplayMetrics m = new DisplayMetrics();
        ((WindowManager) app.getSystemService(Context.WINDOW_SERVICE)).getDefaultDisplay().getRealMetrics(m);
        w = m.widthPixels;
        h = m.heightPixels;
        AnnotationState state = lesson();
        assertTrue(new ProjectFileManager(app).saveProject(state, NAME));
        file = new ProjectFileManager(app).getProjectDataFile(NAME);
    }

    // ---- a lesson with one of everything

    private PathObject line(int colour, float width, boolean eraser, float... at) {
        Path p = new Path();
        p.moveTo(at[0] * w, at[1] * h);
        for (int i = 2; i < at.length; i += 2) p.quadTo(at[i - 2] * w, at[i - 1] * h, at[i] * w, at[i + 1] * h);
        return new PathObject(p, colour, width, eraser);
    }

    private ShapeObject shape(ShapeObject.ShapeType t, float x, float y, int colour, boolean filled) {
        ShapeObject s = new ShapeObject(t, x * w, y * h, (x + .2f) * w, (y + .09f) * h);
        s.setStrokeColor(colour);
        s.setFillColor((colour & 0xFFFFFF) | 0x60000000);
        s.setFilled(filled);
        return s;
    }

    private static void put(AnnotationLayer l, AnnotationObject... things) { for (AnnotationObject o : things) l.addObject(o); }

    private AnnotationState lesson() {
        AnnotationState s = new AnnotationState();
        AnnotationPage one = s.getPages().get(0);
        AnnotationLayer lines = one.getLayers().get(0);
        lines.setName("Lines");
        PathObject faint = line(Color.BLUE, 60, false, .1f, .3f, .5f, .2f, .9f, .35f);
        faint.setOpacity(.5f);
        PathObject moved = line(0xFF4CAF50, 24, false, .2f, .2f, .6f, .2f);
        moved.setPosition(.1f * w, .25f * h);
        moved.setRotation(12);
        PathObject undone = line(Color.MAGENTA, 90, false, 0, .5f, 1, .5f);
        undone.setDeleted(true);
        put(lines, line(0xFFF44336, 8, false, .1f, .1f, .5f, .15f, .9f, .1f), line(Color.YELLOW, 40, false, .1f, .15f, .9f, .2f), faint, moved,
                line(0, 50, true, .5f, .05f, .5f, .4f), line(Color.WHITE, 12, false, .3f, .3f, .7f, .1f), undone);
        TextObject words = new TextObject("Watch this\nbit here", .5f * w, .6f * h);
        words.setFontSize(64);
        words.setBold(true);
        words.setHasBackground(true);
        words.setBackgroundColor(Color.WHITE);
        words.setTextColor(0xFFE91E63);
        words.setRotation(-14);
        words.setScale(1.3f);
        put(lines, words);
        one.addLayer("See-through");
        AnnotationLayer faded = one.getLayers().get(1);
        faded.setOpacity(.5f);
        put(faded, line(Color.RED, 120, false, .1f, .55f, .9f, .65f), line(0, 40, true, .4f, .5f, .6f, .7f));
        one.addLayer("Hidden");
        one.getLayers().get(2).setVisible(false);
        put(one.getLayers().get(2), line(Color.CYAN, 200, false, 0, .8f, 1, .8f));
        one.addLayer("Shapes");
        AnnotationLayer shapes = one.getLayers().get(3);
        shapes.setLocked(true);
        ShapeObject.ShapeType[] all = ShapeObject.ShapeType.values();
        for (int i = 0; i < all.length; i++) {
            ShapeObject o = shape(all[i], .05f + .24f * (i % 4), .72f + .12f * (i / 4), i % 2 == 0 ? Color.GREEN : 0xFFFF9800, i % 3 != 0);
            o.setRotation(i * 10);
            put(shapes, o);
        }
        one.addLayer("Thrown away");
        one.getLayers().get(4).setDeleted(true);
        put(one.getLayers().get(4), line(Color.RED, 300, false, 0, .5f, 1, .5f));
        one.setActiveLayerIndex(1);

        s.addPage("On black");
        AnnotationPage two = s.getPages().get(1);
        two.setBlackboardMode(true);
        SpannableString many = new SpannableString("Red green blue, all of it in one long line that wraps");
        many.setSpan(new ForegroundColorSpan(Color.RED), 0, 3, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        many.setSpan(new ForegroundColorSpan(Color.GREEN), 4, 9, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        many.setSpan(new ForegroundColorSpan(Color.BLUE), 10, 14, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        TextObject wrapped = new TextObject(many, .5f * w, .4f * h);
        wrapped.setFontSize(80);
        wrapped.setItalic(true);
        wrapped.setAlignment(Paint.Align.RIGHT);
        wrapped.setMaxWidth(w * 2 / 3);
        put(two.getLayers().get(0), wrapped, line(Color.WHITE, 16, false, .1f, .7f, .9f, .75f), line(0, 80, true, .5f, .3f, .5f, .8f));

        s.addPage("On white");
        AnnotationPage three = s.getPages().get(2);
        three.setWhiteboardMode(true);
        put(three.getLayers().get(0), line(Color.BLACK, 30, false, 0, 0, 1, 1));
        s.setActivePageIndex(1);
        return s;
    }

    // ---- the original, by the recorder's own view

    private Bitmap original(AnnotationState state, int page) {
        return main(() -> {
            state.setActivePageIndex(page);
            AnnotationView v = new AnnotationView(app);
            v.setState(state);
            v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
            v.layout(0, 0, w, h);
            Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            v.draw(new Canvas(b));
            return b;
        });
    }

    private static Bitmap over(int ground, Bitmap b) {
        Bitmap out = Bitmap.createBitmap(b.getWidth(), b.getHeight(), Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);
        c.drawColor(ground);
        c.drawBitmap(b, 0, 0, null);
        return out;
    }

    /** Pixels further apart than a rounding, over a colour nothing in the lesson has. */
    private static int unlike(Bitmap a, Bitmap b) {
        assertEquals("as wide", a.getWidth(), b.getWidth());
        assertEquals("as high", a.getHeight(), b.getHeight());
        int n = a.getWidth() * a.getHeight(), off = 0;
        int[] p = new int[n], q = new int[n];
        over(0xFF7A5C9E, a).getPixels(p, 0, a.getWidth(), 0, 0, a.getWidth(), a.getHeight());
        over(0xFF7A5C9E, b).getPixels(q, 0, a.getWidth(), 0, 0, a.getWidth(), a.getHeight());
        for (int i = 0; i < n; i++) {
            if (Math.abs(Color.red(p[i]) - Color.red(q[i])) > 3 || Math.abs(Color.green(p[i]) - Color.green(q[i])) > 3
                    || Math.abs(Color.blue(p[i]) - Color.blue(q[i])) > 3) off++;
        }
        return off;
    }

    private void beside(Bitmap a, Bitmap b, String name) throws Exception {
        Bitmap out = Bitmap.createBitmap(w * 2 + 20, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);
        c.drawColor(Color.BLACK);
        c.drawBitmap(over(0xFF7A5C9E, a), 0, 0, null);
        c.drawBitmap(over(0xFF7A5C9E, b), w + 20, 0, null);
        save(out, name);
    }

    private void save(Bitmap b, String name) throws Exception {
        File d = new File(app.getFilesDir(), "avatar-emu/screendrawing");
        d.mkdirs();
        try (FileOutputStream o = new FileOutputStream(new File(d, name + ".png"))) { b.compress(Bitmap.CompressFormat.PNG, 100, o); }
    }

    private File copyOf(ScreenDrawingImport.Opened o) {
        File f = DrawingLibrary.fileToOpen(app, o.intent);
        assertNotNull(f);
        assertTrue(f.isFile());
        return f;
    }

    // ---- the tests

    @Test public void everyPageIsTheSamePictureAndTheOriginalIsUntouched() throws Exception {
        byte[] before = Files.readAllBytes(file.toPath());
        long when = file.lastModified();
        ScreenDrawingImport.Opened opened = ScreenDrawingImport.bringIn(app, null, () -> stream(file));
        assertNull("nothing to say about a whole drawing", opened.note);
        File copy = copyOf(opened);
        assertEquals("On its boards and layers", "Page 1 " + w + "x" + h + "|On black " + w + "x" + h + "|On white " + w + "x" + h
                + "\nLines · Page 1 100%\nSee-through · Page 1 50%\nHidden · Page 1 100% hidden\nShapes · Page 1 100% locked"
                + "\nBlack board · On black 100% locked\nLayer 1 · On black 100%\nWhite board · On white 100% locked\nLayer 1 · On white 100%",
                ScreenDrawingImport.describe(copy));
        AnnotationState state = new ProjectFileManager(app).loadProject(NAME);
        for (int page = 0; page < 3; page++) {
            Bitmap a = original(state, page), b = ScreenDrawingImport.boardPicture(copy, page);
            beside(a, b, "page" + (page + 1) + "_original_and_copy");
            int off = unlike(a, b);
            Log.i(TAG, "page " + (page + 1) + ": " + off + " pixels unlike");
            assertEquals("page " + (page + 1) + " is the same picture", 0, off);
        }
        assertArrayEquals("the recorder's file", before, Files.readAllBytes(file.toPath()));
        assertEquals("not even written again", when, file.lastModified());
    }

    @Test public void aFingerOpensOneFromJoyBrushsMenu() throws Exception {
        byte[] before = Files.readAllBytes(file.toPath());
        app.startActivity(DrawingLibrary.openIntent(app, DrawingLibrary.create(app)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        sleep(12_000);
        press("Joybot —");
        press("Files:");
        save(HoverRig.screen(), "menu_1_files");
        press("Open a screen drawing");
        find("From a file", 15_000);
        sleep(3000);
        save(HoverRig.screen(), "menu_2_list");
        press(NAME);
        sleep(15_000);
        Bitmap opened = HoverRig.screen();
        save(opened, "menu_3_opened");
        assertEquals("it opens on the page it was left on, the blackboard its picture showed", Color.BLACK, opened.getPixel(w / 2, h * 9 / 10));
        assertEquals("it is on the Library's list under its name", NAME, DrawingLibrary.list(app).get(0).name);
        assertArrayEquals("the recorder's file", before, Files.readAllBytes(file.toPath()));
        shell("input keyevent 3");
    }

    @Test public void damagedAndEmptyOnesAreSaidPlainly() throws Exception {
        String whole = new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
        int had = DrawingLibrary.list(app).size();
        for (String bad : new String[]{"", "{", "not a drawing at all", "[1,2,3]", "{\"version\":\"1.0\"}", "{\"pages\":\"none\"}", "{\"pages\":[{\"layers\":[{\"objects\":[7,null,{}]}]}]}"}) {
            assertEquals(bad, ScreenDrawingImport.DAMAGED, refused(bad));
        }
        assertEquals("an untouched project", ScreenDrawingImport.EMPTY, refused(empty()));
        assertEquals("a refused one leaves nothing on the list", had, DrawingLibrary.list(app).size());

        // The phone went off while it was being written: every length of file either opens or is refused, and none crashes.
        int opened = 0;
        for (int i = 1; i < 12; i++) {
            String cut = whole.substring(0, whole.length() * i / 12);
            try {
                ScreenDrawings.Read r = ScreenDrawings.INSTANCE.read(bytes(cut));
                assertTrue("it is known to be cut", r.cutShort);
                opened++;
            } catch (IllegalArgumentException e) {
                assertEquals("nothing in it can be read", e.getMessage());
            }
        }
        assertTrue("most of them still show something: " + opened, opened >= 8);
        ScreenDrawingImport.Opened half = ScreenDrawingImport.bringIn(app, "TEST half", () -> bytes(whole.substring(0, whole.length() * 2 / 3)));
        assertEquals("The end of that screen drawing is damaged. This is everything that could be read.", half.note);
        save(ScreenDrawingImport.boardPicture(copyOf(half), 0), "cut_short_page1");

        // One broken thing costs that thing only. (An arrow becomes a kind there is not; a line loses its width.)
        String hurt = whole.replaceFirst("\"ARROW\"", "\"BANANA\"").replaceFirst("\"strokeWidth\": 8", "\"strokeWidth\": \"wide\"");
        ScreenDrawingImport.Opened rest = ScreenDrawingImport.bringIn(app, "TEST hurt", () -> bytes(hurt));
        assertEquals("2 things in that screen drawing were damaged and are left out.", rest.note);
        Bitmap b = ScreenDrawingImport.boardPicture(copyOf(rest), 2);
        assertEquals("the other pages are whole", Color.BLACK, b.getPixel(w / 2, h / 2));
    }

    @Test public void aVeryBigOneOpensWhatFitsAndSaysSo() throws Exception {
        AnnotationState s = new AnnotationState();
        for (int p = 1; p < 40; p++) s.addPage("Page " + (p + 1));
        for (int p = 0; p < 40; p++) {
            AnnotationPage page = s.getPages().get(p);
            while (page.getLayers().size() < 5) page.addLayer("Layer " + (page.getLayers().size() + 1));
            for (AnnotationLayer l : page.getLayers()) for (int i = 0; i < 4; i++) {
                float y = (i + .5f) / 4;
                put(l, line(Color.HSVToColor(new float[]{i * 90, 1, 1}), 30, false, 0, y, .5f, 1 - y, 1, y));
            }
        }
        s.setActivePageIndex(30);
        assertTrue(new ProjectFileManager(app).saveProject(s, "TEST big"));
        File big = new ProjectFileManager(app).getProjectDataFile("TEST big");
        tenfold(big);
        assertTrue("it is a very big one: " + big.length(), big.length() > 40L << 20);
        long t = SystemClock.uptimeMillis();
        ScreenDrawingImport.Opened o = ScreenDrawingImport.bringIn(app, null, () -> stream(big));
        long took = SystemClock.uptimeMillis() - t;
        File copy = copyOf(o);
        String first = ScreenDrawingImport.describe(copy).split("\n")[0];
        Log.i(TAG, "big: " + big.length() / 1024 + " KB, " + took + " ms, " + copy.length() / 1024 + " KB, " + first + " | " + o.note);
        assertTrue(String.valueOf(o.note), String.valueOf(o.note).matches("\\d+ of its 40 pages fit on this phone at once\\. All of them are still in the screen drawing\\."));
        assertTrue("the page it was left on is there: " + first, first.contains("Page 31 "));
        app.startActivity(o.intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        sleep(25_000);
        save(HoverRig.screen(), "big_opened");
        assertTrue("JoyBrush is up with it", shell("dumpsys activity activities").contains("mResumedActivity") && shell("dumpsys activity activities")
                .replaceAll("(?s).*?mResumedActivity([^\\n]*).*", "$1").contains("JoyBrushActivity"));
        shell("input keyevent 3");
    }

    @Test public void theListIsNewestFirstWithTheNamesPeopleGave() {
        List<ScreenDrawings.Entry> list = ScreenDrawings.INSTANCE.list(app);
        assertEquals(1, list.size());
        assertEquals(NAME, list.get(0).name);
        assertTrue(new ProjectFileManager(app).saveProject(new AnnotationState(), "TEST_later"));
        new ProjectFileManager(app).getProjectDataFile("TEST_later").setLastModified(file.lastModified() + 60_000);
        assertEquals(Arrays.asList("TEST_later", NAME), Arrays.asList(ScreenDrawings.INSTANCE.list(app).get(0).name, ScreenDrawings.INSTANCE.list(app).get(1).name));
    }

    // ---- hands and small things

    /** Every line ten times over, written page by page: the recorder's saver writes a file in one go, and one of 80 MB once took it over 14 minutes here. */
    private static void tenfold(File f) throws Exception {
        org.json.JSONObject whole = new org.json.JSONObject(new String(java.nio.file.Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8));
        org.json.JSONArray pages = (org.json.JSONArray) whole.remove("pages");
        try (java.io.Writer out = new java.io.OutputStreamWriter(new java.io.FileOutputStream(f), StandardCharsets.UTF_8)) {
            out.write("{\n");
            for (java.util.Iterator<String> k = whole.keys(); k.hasNext(); ) {
                String key = k.next();
                Object v = whole.get(key);
                out.write(org.json.JSONObject.quote(key) + ": " + (v instanceof String ? org.json.JSONObject.quote((String) v) : v.toString()) + ",\n");
            }
            out.write("\"pages\": [");
            for (int p = 0; p < pages.length(); p++) {
                org.json.JSONArray layers = pages.getJSONObject(p).getJSONArray("layers");
                for (int l = 0; l < layers.length(); l++) {
                    org.json.JSONArray lines = layers.getJSONObject(l).getJSONArray("objects");
                    int n = lines.length();
                    for (int i = n; i < n * 10; i++) lines.put(lines.get(i % n));
                }
                out.write((p == 0 ? "" : ",\n") + pages.getJSONObject(p).toString(2));
            }
            out.write("]\n}");
        }
    }

    private static java.io.InputStream stream(File f) {
        try { return new java.io.FileInputStream(f); } catch (java.io.IOException e) { throw new AssertionError(e); }
    }

    private static java.io.InputStream bytes(String s) { return new ByteArrayInputStream(s.getBytes(StandardCharsets.UTF_8)); }

    private String empty() throws Exception {
        assertTrue(new ProjectFileManager(app).saveProject(new AnnotationState(), "TEST empty"));
        return new String(Files.readAllBytes(new ProjectFileManager(app).getProjectDataFile("TEST empty").toPath()), StandardCharsets.UTF_8);
    }

    private String refused(String file) {
        try {
            ScreenDrawingImport.bringIn(app, "TEST refused", () -> bytes(file));
        } catch (Exception e) {
            return e.getMessage();
        }
        fail("it opened: " + file);
        return null;
    }

    private AccessibilityNodeInfo find(String words, long ms) throws Exception {
        AccessibilityServiceInfo info = ui().getServiceInfo();
        info.flags |= AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS;
        ui().setServiceInfo(info);
        long end = SystemClock.uptimeMillis() + ms;
        do {
            // JoyBrush's menus are windows of their own, which the active one does not list.
            for (AccessibilityWindowInfo w : ui().getWindows()) {
                AccessibilityNodeInfo n = search(w.getRoot(), words);
                if (n != null) return n;
            }
            sleep(300);
        } while (SystemClock.uptimeMillis() < end);
        save(HoverRig.screen(), "not_found");
        throw new AssertionError("nothing on the screen says \"" + words + "\"");
    }

    private static AccessibilityNodeInfo search(AccessibilityNodeInfo n, String words) {
        if (n == null) return null;
        if (String.valueOf(n.getText()).startsWith(words) || String.valueOf(n.getContentDescription()).startsWith(words)) return n;
        for (int i = 0; i < n.getChildCount(); i++) {
            AccessibilityNodeInfo hit = search(n.getChild(i), words);
            if (hit != null) return hit;
        }
        return null;
    }

    /** A finger on the thing that says so, brought into view first. */
    private void press(String words) throws Exception {
        AccessibilityNodeInfo n = find(words, 20_000);
        n.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SHOW_ON_SCREEN.getId());
        sleep(700);
        android.graphics.Rect r = new android.graphics.Rect();
        n.refresh();
        n.getBoundsInScreen(r);
        shell("input tap " + r.centerX() + " " + r.centerY());     // a finger, as JoyBrush tells one: a made-up event has no kind
        sleep(1200);
    }
}
