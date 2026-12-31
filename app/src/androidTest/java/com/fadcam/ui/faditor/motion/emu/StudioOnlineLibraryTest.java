package com.fadcam.ui.faditor.motion.emu;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.media.MediaMetadataRetriever;
import android.net.ConnectivityManager;
import android.net.Uri;
import android.os.Bundle;
import android.os.ParcelFileDescriptor;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import cc.joycreator.library.CardParts;
import cc.joycreator.library.LibraryAddress;
import cc.joycreator.library.LibraryItem;
import cc.joycreator.library.OnlineLibrarySheet;
import cc.joycreator.web.WebDoor;

import com.fadcam.ui.faditor.FaditorEditorActivity;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.TextOverlayItem;
import com.fadcam.ui.faditor.project.ProjectBundle;
import com.fadcam.ui.faditor.project.ProjectStorage;
import com.fadcam.ui.faditor.slides.GeneratedSlideView;
import com.fadcam.ui.faditor.slides.SlideFiles;
import com.fadcam.ui.faditor.slides.SlideWeb;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * P121, "My online library" in the real editor: the address typed once, a style, a picture and a font picked, the card drawn
 * and the film made with the internet off, the project sent on as a zip. The website is a stand-in on this phone that writes
 * down every request. The cards lie on top of the video, as in StudioWebCardsTest and for its reason.
 */
@RunWith(AndroidJUnit4.class)
public final class StudioOnlineLibraryTest {

    private static final String HINT = "https://example.com/my-art/";

    private ServerSocket server;
    /** Every request whole, its headers too. */
    private final List<String> asked = Collections.synchronizedList(new ArrayList<>());
    private Context app;
    private File memory;
    private byte[] remembered;
    private String site;

    @Before public void website() throws Exception {
        app = MotionEmu.ins().getTargetContext();
        android.accessibilityservice.AccessibilityServiceInfo eyes = MotionEmu.ins().getUiAutomation().getServiceInfo();
        eyes.flags |= android.accessibilityservice.AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS;
        MotionEmu.ins().getUiAutomation().setServiceInfo(eyes);
        // What this phone had remembered, put back afterwards.
        memory = new File(app.getNoBackupFilesDir(), "online-library.txt");
        remembered = memory.isFile() ? Files.readAllBytes(memory.toPath()) : null;
        memory.delete();

        server = new ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"));
        site = "127.0.0.1:" + server.getLocalPort();
        WebDoor.standInPort = LibraryAddress.standInPort = SlideWeb.standInPort = server.getLocalPort();
        Thread t = new Thread(() -> {
            while (!server.isClosed()) {
                try (Socket k = server.accept()) {
                    k.setSoTimeout(2000);
                    BufferedReader in = new BufferedReader(new InputStreamReader(k.getInputStream()));
                    StringBuilder all = new StringBuilder();
                    for (String line; (line = in.readLine()) != null && !line.isEmpty(); ) all.append(line).append('\n');
                    asked.add(all.toString());
                    byte[] body = answer(all.toString());
                    k.getOutputStream().write(((body == null ? "HTTP/1.1 404 Not Found" : "HTTP/1.1 200 OK")
                            + "\r\nConnection: close\r\nContent-Length: " + (body == null ? 0 : body.length) + "\r\n\r\n").getBytes());
                    if (body != null) k.getOutputStream().write(body);
                } catch (Exception ignored) { }
            }
        }, "website");
        t.setDaemon(true);
        t.start();
    }

    @After public void closed() throws Exception {
        online(true);
        shell("wm size reset");
        shell("wm density reset");
        shell("settings put system font_scale 1.0");
        MotionEmu.ins().getUiAutomation().setRotation(android.app.UiAutomation.ROTATION_UNFREEZE);
        WebDoor.standInPort = LibraryAddress.standInPort = SlideWeb.standInPort = -1;
        server.close();
        if (remembered == null) memory.delete();
        else Files.write(memory.toPath(), remembered);
    }

    private byte[] answer(String request) throws Exception {
        String path = request.substring(4, request.indexOf(' ', 4));
        if (!path.endsWith("?token=SECRET")) return null;
        switch (path.substring(0, path.indexOf('?'))) {
            case "/art/joy-library.txt":
                return ("warm.css = Warm paper\r\npictures/cat.png = Sleepy cat\r\nart.svg = Drawing\r\nbrush.ttf = Brush\r\n"
                        + "wave.gif = Waving cat\r\nbad.ttf = Broken font\r\n../up.png\r\n").getBytes(StandardCharsets.UTF_8);
            case "/art/warm.css": return evilStyle().getBytes(StandardCharsets.UTF_8);
            case "/art/pictures/cat.png": return png();
            case "/art/art.svg": return evilDrawing().getBytes(StandardCharsets.UTF_8);
            case "/art/wave.gif": return gif();
            case "/art/brush.ttf": return Files.readAllBytes(brush().toPath());
            case "/art/bad.ttf": return "not a font".getBytes(StandardCharsets.UTF_8);
            default: return null;
        }
    }

    // ── the walk ─────────────────────────────────────────────────────────────

    @Test public void oneAddressThreePicksAndAFilmWithoutInternet() throws Exception {
        FaditorProject p = project("TEST online library");
        File folder = new ProjectStorage(app).projectDir(p.getId());
        File slides = SlideFiles.slidesDir(folder);
        FaditorEditorActivity a = open(p);
        String html = card();
        try {
            put(a, html);
            Bitmap plain = drawn(a);
            MotionEmu.save(plain, picture("1-card-before"));
            shot("2-editor-before");
            assertEquals("nothing is asked before the library is opened", "[]", asked.toString());

            AtomicReference<String> picked = new AtomicReference<>();
            sheet(a, html, slides, picked);
            await("the address is asked for", "How to set it up");
            shot("3-address");
            type("192.168.1.20/art");
            assertTrue(click("Open"));
            Thread.sleep(1000);
            shot("4-home-network");
            assertTrue("still asking", find("How to set it up") != null);
            assertTrue("and the sheet itself says why", inSheet("This address is on your home network or on this phone. Only websites on the internet work for now."));
            type(site + "/art/?token=SECRET");
            assertTrue(click("Open"));
            await("the list", "Warm paper");
            Thread.sleep(1000);
            shot("5-styles");
            assertEquals("one request, for the list", 1, asked.size());
            assertNull("the address is not on the screen", find("SECRET"));
            assertTrue(click("Warm paper"));
            html = wait(picked);
            shot("6-style-picked");

            sheet(a, html, slides, picked);
            await("the address is remembered", "Warm paper");
            assertTrue(click("Pictures"));
            await("the pictures", "Sleepy cat");
            shot("7-pictures");
            assertTrue(click("Waving cat"));
            Thread.sleep(2500);
            shot("7b-moving-picture");
            assertTrue("a moving picture isn't taken, and the sheet says why",
                    inSheet("That picture moves by itself, and that would flicker in your film. Pick a still one. Your card stays as it was.") && picked.get() == null);
            assertTrue(click("Sleepy cat"));
            html = wait(picked);

            sheet(a, html, slides, picked);
            await("the list again", "Warm paper");
            assertTrue(click("Fonts"));
            await("the fonts", "Broken font");
            assertTrue(click("Broken font"));
            Thread.sleep(2500);
            shot("8-broken-font");
            assertTrue("a broken font changes nothing and the list is still there", find("Brush") != null && picked.get() == null);
            assertTrue("and the sheet itself says why", inSheet("That file isn't a font that works. Your card stays as it was."));
            longWords(a, "19-phone-long-font");
            assertTrue(click("Brush"));
            html = wait(picked);

            for (String r : asked) {
                assertTrue("a plain GET: " + r, r.startsWith("GET /art/") && !r.toLowerCase().contains("cookie") && !r.toLowerCase().contains("referer"));
                assertFalse("nothing of the project's: " + r, r.contains(p.getId()) || r.contains("TEST"));
            }
            assertEquals("three lists, three picks, a moving picture and a broken font", 8, asked.size());
            assertEquals("three copies in the project", 3, new File(slides, "library").list().length);

            // From here there is no website and no internet, and the card is drawn for the first time.
            server.close();
            WebDoor.standInPort = LibraryAddress.standInPort = -1;
            online(false);
            onMain(() -> invoke(a, "performUndo"));
            Thread.sleep(1000);
            put(a, html);
            Bitmap done = drawn(a);
            MotionEmu.save(done, picture("9-card-after"));
            Thread.sleep(2000);
            shot("10-editor-after");
            String said = ask(a);
            MotionEmu.log("the card in the preview: " + said);
            assertEquals("the preview has the style, the picture and the font", "\"rgb(255, 0, 0) 64 loaded true\"", said);
            assertEquals("the picture is in what the film uses", Color.MAGENTA, done.getPixel(done.getWidth() / 2, done.getHeight() * 900 / 1920));
            assertTrue("the style's red words are too", reds(done) > 200 && reds(plain) == 0);

            // Undo, then again: its files are still there.
            onMain(() -> invoke(a, "performUndo"));
            Thread.sleep(1000);
            assertTrue("no card after Undo", cardOf(now(a)) == null);
            onMain(() -> invoke(a, "performRedo"));
            Thread.sleep(3000);
            assertEquals("Redo brings it back whole", Color.MAGENTA, middle(drawn(a)));
            assertTrue(new ProjectStorage(app).save(now(a)));
        } finally {
            close(a);
        }

        File film = KeyframesFilmTest.export(app, new ProjectStorage(app).load(p.getId()));
        MediaMetadataRetriever r = new MediaMetadataRetriever();
        r.setDataSource(film.getAbsolutePath());
        Bitmap frame = r.getFrameAtTime(700_000, MediaMetadataRetriever.OPTION_CLOSEST);
        r.release();
        MotionEmu.save(frame, picture("11-film"));
        assertTrue("the picture is in the film: " + magentas(frame) + "%", magentas(frame) > 5);

        // Sent to another phone.
        File zip = new File(app.getCacheDir(), "TEST_library.zip");
        ProjectBundle.ExportResult out = ProjectBundle.exportToZip(app, p.getId(), zip);
        assertTrue("the project is packed: " + out.error, out.ok);
        try (ZipFile z = new ZipFile(zip)) {
            for (Enumeration<? extends ZipEntry> e = z.entries(); e.hasMoreElements(); ) {
                ZipEntry one = e.nextElement();
                String words = one.getName() + new String(read(z.getInputStream(one)), StandardCharsets.ISO_8859_1);
                assertFalse("no address in " + one.getName(), words.contains("SECRET") || words.contains(site));
            }
        }
        ProjectBundle.ImportResult in = ProjectBundle.importFromFile(app, zip);
        assertTrue("and opened: " + in.error, in.ok);
        File there = new File(SlideFiles.slidesDir(new ProjectStorage(app).projectDir(in.newProjectId)), "library");
        for (File f : new File(slides, "library").listFiles()) {
            assertArrayEquals(f.getName() + " came along", Files.readAllBytes(f.toPath()), Files.readAllBytes(new File(there, f.getName()).toPath()));
        }
        zip.delete();
    }

    /** As a person goes: double tap on a full-screen card, "My online library", three times. Its film is made on a real phone only (FFmpeg). */
    @Test public void theWayInFromAFullScreenCard() throws Exception {
        FaditorProject p = project("TEST online library way in");
        FaditorEditorActivity a = open(p);
        try {
            fullScreenCard(a);
            shot("21-full-screen-before");
            String plain = written(a);
            boolean tapped = codeSheet(a);
            shot("22-way-in");
            assertEquals("nothing is asked yet", "[]", asked.toString());
            assertTrue("the button is there", click("My online library"));
            await("the address is asked for", "How to set it up");
            type(site + "/art/?token=SECRET");
            assertTrue(click("Open"));
            await("the list", "Warm paper");
            assertTrue(click("Warm paper"));
            applied(a, "library/warm-");

            tapped &= codeSheet(a);
            assertTrue(click("My online library"));
            await("the address is remembered", "Warm paper");
            assertTrue(click("Pictures"));
            await("the pictures", "Sleepy cat");
            assertTrue(click("Sleepy cat"));
            applied(a, "library/cat-");

            tapped &= codeSheet(a);
            assertTrue(click("My online library"));
            await("the list again", "Warm paper");
            assertTrue(click("Fonts"));
            await("the fonts", "Brush");
            assertTrue(click("Brush"));
            applied(a, "library/brush-");
            Thread.sleep(3000);
            shot("23-full-screen-after");
            String said = ask(a);
            MotionEmu.log("the full-screen card in the preview: " + said);
            assertEquals("it has the style, the picture and the font", "\"rgb(255, 0, 0) 64 loaded true\"", said);

            String whole = written(a);
            onMain(() -> invoke(a, "performUndo"));
            Thread.sleep(1000);
            assertTrue("one Undo takes one pick", !written(a).contains("library/brush-") && written(a).contains("library/cat-"));
            onMain(() -> invoke(a, "performUndo"));
            onMain(() -> invoke(a, "performUndo"));
            Thread.sleep(1000);
            assertEquals("three Undos and it is as it was", plain, written(a));
            for (int i = 0; i < 3; i++) onMain(() -> invoke(a, "performRedo"));
            Thread.sleep(1000);
            assertEquals("Redo brings it all back", whole, written(a));
            assertTrue("a double tap on the card opened its sheet each time", tapped);
        } finally {
            close(a);
        }
    }

    @Test public void theWayInOnATablet() throws Exception {
        shell("wm size 1600x2560");
        shell("wm density 320");
        Thread.sleep(3000);
        FaditorEditorActivity a = open(project("TEST online library way in tablet"));
        try {
            fullScreenCard(a);
            boolean tapped = codeSheet(a);
            shot("24-tablet-way-in");
            assertTrue("the button is there", click("My online library"));
            await("the address is asked for", "How to set it up");
            Thread.sleep(1000);
            shot("25-tablet-library-over-it");
            assertTrue("a double tap on the card opened its sheet", tapped);
        } finally {
            close(a);
        }
    }

    /** "Style, picture, font" on the card itself: seen, gone, brought back, and never in the way of what is under it. */
    @Test public void theWordsOnTheCard() throws Exception {
        FaditorEditorActivity a = open(project("TEST online library on card"));
        try {
            fullScreenCard(a);
            String plain = written(a);
            android.widget.TextView words = wayIn(a);
            faded(words);
            tap(words);
            until("a tap where they were brings them back", () -> words.isShown());
            seen("26-words-on-card", words);
            Thread.sleep(700);
            assertNull("and opens nothing", tagged(a, "onlineLibrary"));
            float d = words.getResources().getDisplayMetrics().density;
            MotionEmu.log("the words: " + words.getWidth() / d + " x " + words.getHeight() / d + " dp, hover " + words.getTooltipText());
            assertTrue("a finger's size", words.getWidth() >= 48 * d - 1 && words.getHeight() >= 48 * d - 1);
            assertEquals("its hover label", "Pick a style, picture or font for this card from my online library", String.valueOf(words.getTooltipText()));

            shownNow(a, words);
            drag(words);
            Thread.sleep(700);
            assertTrue("a drag that starts on them opens nothing", tagged(a, "onlineLibrary") == null && tagged(a, "slideCode") == null);

            shownNow(a, words);
            int[] at = middleOf(words);
            for (int i = 0; i < 4 && !twice(a, at[0], at[1]); i++) {   // too slow: that was two single taps, and they may have opened the library
                Thread.sleep(1500);
                onMain(() -> { if (tagged(a, "onlineLibrary") != null) ((androidx.fragment.app.DialogFragment) tagged(a, "onlineLibrary")).dismiss(); });
                Thread.sleep(500);
                shownNow(a, words);
            }
            until("a double tap that starts on them opens Slide code", () -> tagged(a, "slideCode") != null);
            assertNull("and not the library", tagged(a, "onlineLibrary"));
            onMain(() -> ((androidx.fragment.app.DialogFragment) tagged(a, "slideCode")).dismiss());
            until("it closes", () -> tagged(a, "slideCode") == null);
            Thread.sleep(500);

            faded(words);
            shownNow(a, words);
            tap(words);
            until("a tap on them opens the library", () -> tagged(a, "onlineLibrary") != null);
            assertNull("without the code", tagged(a, "slideCode"));
            await("the address is asked for", "How to set it up");
            type(site + "/art/?token=SECRET");
            assertTrue(click("Open"));
            await("the list", "Warm paper");
            assertTrue(click("Warm paper"));
            applied(a, "library/warm-");
            Thread.sleep(3000);
            assertTrue("the style is on the card in the preview", ask(a).startsWith("\"rgb(255, 0, 0)"));
            shot("27-picked-from-the-card");
            onMain(() -> invoke(a, "performUndo"));
            Thread.sleep(3000);
            assertEquals("one Undo and the film has the old card", plain, written(a));
            String said = ask(a);
            shot("28-undone");
            assertTrue("and so has the preview: " + said, said.startsWith("\"rgb(255, 255, 255)"));

            // For a moment after Joybot changed the project the editor doesn't know which card is shown.
            set(a, "loadedSlideClipId", null);
            shownNow(a, words);
            tap(words);
            until("the library opens all the same", () -> tagged(a, "onlineLibrary") != null);
            onMain(() -> ((androidx.fragment.app.DialogFragment) tagged(a, "onlineLibrary")).dismiss());
            until("it closes", () -> tagged(a, "onlineLibrary") == null);
        } finally {
            close(a);
        }
    }

    /** What else can be in that corner, and when there is no card to pick for. */
    @Test public void theWordsMakeRoom() throws Exception {
        FaditorEditorActivity a = open(project("TEST online library on card room"));
        try {
            fullScreenCard(a);
            android.widget.TextView words = wayIn(a);
            faded(words);

            // As when it is put in front of the film: hidden, then shown twice in a row.
            Clip card = fullCard(a);
            onMain(() -> invoke(a, "hideSlidePreview"));
            until("they go with the card", () -> !words.isShown());
            onMain(() -> {
                for (int i = 0; i < 2; i++) invoke(a, "showSlidePreview", new Class<?>[]{Clip.class, long.class}, card, 0L);
            });
            until("and come with it", () -> words.isShown() && words.getAlpha() == 1f);
            onMain(() -> invoke(a, "showSlidePreview", new Class<?>[]{Clip.class, long.class}, card, 100L));
            Thread.sleep(200);
            AtomicReference<Float> alpha = new AtomicReference<>();
            onMain(() -> alpha.set(words.getAlpha()));
            assertTrue("shown again, they don't fade in again: " + alpha.get(), alpha.get() == 1f || !words.isShown());
            faded(words);
            wayIn(a);

            onMain(() -> invoke(a, "showOldOrderLine", new Class<?>[]{String.class}, "waveforms"));
            until("the preview's own line is there", () -> ((View) field(a, "oldOrderLine")).isShown());
            Thread.sleep(500);
            shownNow(a, words);
            seen("29-below-the-line", words);
            int[] line = new int[2], at = new int[2];
            View note = (View) field(a, "oldOrderLine");
            onMain(() -> { note.getLocationOnScreen(line); words.getLocationOnScreen(at); });
            assertTrue("they start below it", at[1] >= line[1] + note.getHeight());
            onMain(() -> invoke(a, "showOldOrderLine", new Class<?>[]{String.class}, new Object[]{null}));

            // An object on top, selected: its handles have the corner.
            put(a, card());
            until("its handles are there", () -> field(a, "transformOverlay") != null && ((View) field(a, "transformOverlay")).isShown());
            until("the words aren't", () -> !words.isShown());
            Thread.sleep(1000);
            shot("30-object-on-top");
            assertFalse("nor do they come while it is selected", words.isShown());

            onMain(() -> invoke(a, "performUndo"));
            Thread.sleep(1000);
            int film = now(a).getTimeline().getClip(0).isGeneratedSlide() ? 1 : 0;
            onMain(() -> invoke(a, "selectSegment", new Class<?>[]{int.class}, film));
            Thread.sleep(1500);
            shot("31-the-film-clip");
            assertFalse("no words on a video", words.isShown());
        } finally {
            close(a);
        }
    }

    @Test public void theWordsInLargestLettersAndSideways() throws Exception {
        shell("settings put system font_scale 2.0");
        Thread.sleep(2000);
        FaditorEditorActivity a = open(project("TEST online library on card large"));
        try {
            fullScreenCard(a);
            whole(a, "32-largest-letters");
            assertTrue(MotionEmu.ins().getUiAutomation().setRotation(android.view.Surface.ROTATION_90));
            Thread.sleep(4000);
            onMain(() -> invoke(a, "showSlidePreview", new Class<?>[]{Clip.class, long.class}, fullCard(a), 0L));
            whole(a, "33-largest-letters-sideways");
        } finally {
            close(a);
        }
    }

    @Test public void theWordsOnATablet() throws Exception {
        shell("wm size 1600x2560");
        shell("wm density 320");
        Thread.sleep(3000);
        FaditorEditorActivity a = open(project("TEST online library on card tablet"));
        try {
            fullScreenCard(a);
            whole(a, "34-tablet-words");
            android.widget.TextView words = wayIn(a);
            faded(words);
            shownNow(a, words);
            tap(words);
            until("a tap on them opens the library", () -> tagged(a, "onlineLibrary") != null);
            Thread.sleep(1500);
            shot("35-tablet-library");
        } finally {
            close(a);
        }
    }

    /** The words are seen, all of them, a finger's size, within the card. */
    private static void whole(FaditorEditorActivity a, String name) throws Exception {
        android.widget.TextView words = wayIn(a);
        faded(words);
        shownNow(a, words);
        seen(name, words);
        AtomicReference<GeneratedSlideView> card = new AtomicReference<>();
        StringBuilder wrong = new StringBuilder();
        onMain(() -> {
            look(a.getWindow().getDecorView(), card);
            int[] at = new int[2], from = new int[2];
            words.getLocationOnScreen(at);
            card.get().getLocationOnScreen(from);
            float d = words.getResources().getDisplayMetrics().density;
            android.text.Layout l = words.getLayout();
            String is = "words " + at[0] + "," + at[1] + " " + words.getWidth() + "x" + words.getHeight() + ", card " + from[0] + "," + from[1]
                    + " " + card.get().getWidth() + "x" + card.get().getHeight() + ", " + l.getLineCount() + " lines";
            MotionEmu.log(name + ": " + is);
            if (words.getWidth() < 48 * d - 1 || words.getHeight() < 48 * d - 1) wrong.append("small; ");
            if (at[0] < from[0] || at[1] < from[1] || at[0] + words.getWidth() > from[0] + card.get().getWidth()
                    || at[1] + words.getHeight() > from[1] + card.get().getHeight()) wrong.append("outside the card; ");
            if (l.getHeight() > words.getHeight() - words.getCompoundPaddingTop() - words.getCompoundPaddingBottom()) wrong.append("cut off; ");
            for (int i = 1; i < l.getLineCount(); i++) {
                char before = words.getText().charAt(l.getLineStart(i) - 1);
                if (before != ' ') wrong.append("a word broken in two; ");
            }
            if (wrong.length() > 0) wrong.append(is);
        });
        assertEquals("", wrong.toString());
    }

    /** The words on the card, seen or not; there is only one of them. */
    private static android.widget.TextView wayIn(FaditorEditorActivity a) {
        List<android.widget.TextView> all = new ArrayList<>();
        onMain(() -> {
            ViewGroup stage = (ViewGroup) field(a, "playerContainer");
            for (int i = 0; i < stage.getChildCount(); i++) {
                View v = stage.getChildAt(i);
                if (v instanceof android.widget.TextView && "Style, picture, font".contentEquals(((android.widget.TextView) v).getText())) all.add((android.widget.TextView) v);
            }
        });
        assertEquals("the words are in the preview once", 1, all.size());
        return all.get(0);
    }

    private static void faded(View words) throws Exception { until("they fade", () -> !words.isShown()); }

    /** Seen, with most of their time left. */
    private static void shownNow(FaditorEditorActivity a, View words) throws Exception {
        faded(words);
        tap(words);
        until("they come back", () -> words.isShown());
        assertNull("without opening anything", tagged(a, "onlineLibrary"));
    }

    private static androidx.fragment.app.Fragment tagged(FaditorEditorActivity a, String tag) { return a.getSupportFragmentManager().findFragmentByTag(tag); }

    private static void until(String what, java.util.function.BooleanSupplier is) throws Exception {
        boolean[] yes = {false};
        for (int i = 0; i < 200; i++, Thread.sleep(50)) {
            onMain(() -> yes[0] = is.getAsBoolean());
            if (yes[0]) return;
        }
        shot("never");
        throw new AssertionError(what);
    }

    private static int[] middleOf(View v) {
        int[] at = new int[2];
        onMain(() -> v.getLocationOnScreen(at));
        return new int[]{at[0] + v.getWidth() / 2, at[1] + v.getHeight() / 2};
    }

    private static void tap(View v) {
        int[] at = middleOf(v);
        touch(at[0], at[1]);
    }

    private static void touch(float x, float y) {
        long down = android.os.SystemClock.uptimeMillis();
        long[] sent = touch(down, x, y, true);
        cc.joycreator.fingers.FingerTime.line("online library tap", down, down + 50, sent[0], sent[1], android.os.SystemClock.uptimeMillis());
    }

    /** 50 ms of finger by the touches' own times, not waiting for the app between them: a busy app would make a hold of it. When the two were sent. */
    private static long[] touch(long down, float x, float y, boolean wait) {
        android.os.SystemClock.sleep(Math.max(0, down - android.os.SystemClock.uptimeMillis()));
        long[] sent = {android.os.SystemClock.uptimeMillis(), 0};
        finger(down, down, android.view.MotionEvent.ACTION_DOWN, x, y, false);
        android.os.SystemClock.sleep(Math.max(0, down + 50 - android.os.SystemClock.uptimeMillis()));
        sent[1] = android.os.SystemClock.uptimeMillis();
        finger(down, down + 50, android.view.MotionEvent.ACTION_UP, x, y, wait);
        return sent;
    }

    /** A touch as the app got it. */
    private static final class Came {
        final int what; final long began, at, handled;
        Came(android.view.MotionEvent e) {
            what = e.getActionMasked(); began = e.getDownTime(); at = e.getEventTime(); handled = android.os.SystemClock.uptimeMillis();
        }
    }

    /** What came to the editor's window, and what of that came to the card. Main thread only. */
    private static final List<Came> toWindow = new ArrayList<>(), toCard = new ArrayList<>();
    private static FaditorEditorActivity watched;

    /** Notes the touches on their way; every one goes on as before. */
    private static void watch(FaditorEditorActivity a) {
        onMain(() -> {
            toWindow.clear();
            toCard.clear();
            if (watched == a) return;
            android.view.Window.Callback was = a.getWindow().getCallback();
            a.getWindow().setCallback((android.view.Window.Callback) java.lang.reflect.Proxy.newProxyInstance(StudioOnlineLibraryTest.class.getClassLoader(),
                    new Class<?>[]{android.view.Window.Callback.class}, (me, m, with) -> {
                        if (m.getName().equals("dispatchTouchEvent")) toWindow.add(new Came((android.view.MotionEvent) with[0]));
                        try {
                            return m.invoke(was, with);
                        } catch (java.lang.reflect.InvocationTargetException e) {
                            throw e.getCause();
                        }
                    }));
            AtomicReference<GeneratedSlideView> card = new AtomicReference<>();
            look(a.getWindow().getDecorView(), card);
            try {
                Field f = GeneratedSlideView.class.getDeclaredField("gestureDetector");
                f.setAccessible(true);
                android.view.GestureDetector own = (android.view.GestureDetector) f.get(card.get());
                f.set(card.get(), new android.view.GestureDetector(a, new android.view.GestureDetector.SimpleOnGestureListener()) {
                    @Override public boolean onTouchEvent(android.view.MotionEvent e) {
                        toCard.add(new Came(e));
                        return own.onTouchEvent(e);
                    }
                });
            } catch (ReflectiveOperationException e) {
                throw new AssertionError(e);
            }
            watched = a;
        });
    }

    /**
     * Two taps. False only when they came to the app too far apart (or too close) for a phone to call them a double tap, by
     * the touches' own times, so they prove nothing. A touch that never came is not excused.
     */
    private static boolean twice(FaditorEditorActivity a, float x, float y) throws Exception {
        watch(a);
        long first = android.os.SystemClock.uptimeMillis();
        long[][] sent = {touch(first, x, y, false), touch(first + 130, x, y, true)};
        boolean[] counts = {true};
        onMain(() -> {
            for (int i = 0; i < 2; i++) {
                long down = first + i * 130, through = 0;
                for (Came c : toWindow) if (c.what == android.view.MotionEvent.ACTION_UP && c.began == down) through = c.handled;
                cc.joycreator.fingers.FingerTime.line("online library tap " + (i + 1) + " of 2", down, down + 50, sent[i][0], sent[i][1], through);
            }
            List<Came> downs = new ArrayList<>();
            Came up = null;
            for (Came c : toWindow) {
                if (c.what == android.view.MotionEvent.ACTION_DOWN) downs.add(c);
                else if (c.what == android.view.MotionEvent.ACTION_UP && up == null) up = c;
            }
            StringBuilder said = new StringBuilder("double tap: ");
            if (downs.size() == 2 && up != null) {
                long apart = downs.get(1).at - up.at;
                counts[0] = apart >= 40 && apart <= android.view.ViewConfiguration.getDoubleTapTimeout();
                said.append("second finger down ").append(apart).append(" ms after the first went up; the app got to them ")
                        .append(downs.get(1).handled - downs.get(0).handled).append(" ms apart");
            } else {
                said.append("only ").append(downs.size()).append(" of 2 came to the editor's window");
            }
            for (Came d : downs) {
                boolean card = false;
                for (Came c : toCard) card |= c.what == android.view.MotionEvent.ACTION_DOWN && c.began == d.began;
                said.append(card ? "; the card took it" : "; the card did NOT get it, there are:" + under(a.getWindow().getDecorView(), x, y));
            }
            MotionEmu.log(said.toString());
        });
        return counts[0];
    }

    /** The views seen at a place, the lowest first. */
    private static String under(View v, float x, float y) {
        int[] at = new int[2];
        v.getLocationOnScreen(at);
        if (!v.isShown() || x < at[0] || y < at[1] || x >= at[0] + v.getWidth() || y >= at[1] + v.getHeight()) return "";
        StringBuilder all = new StringBuilder(" ").append(v.getClass().getSimpleName()).append(v.isClickable() ? "(takes touches)" : "");
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) all.append(under(((ViewGroup) v).getChildAt(i), x, y));
        return all.toString();
    }

    /** A picture with the words really in it, not only said to be there. */
    private static void seen(String name, android.widget.TextView words) throws Exception {
        until("they have faded in", () -> words.isShown() && words.getAlpha() == 1f);
        Thread.sleep(300);
        int[] at = new int[2];
        onMain(() -> words.getLocationOnScreen(at));
        Bitmap b = MotionEmu.ins().getUiAutomation().takeScreenshot();
        MotionEmu.save(b, picture(name));
        // Between the edge of the pill and its first letter.
        int is = b.getPixel(at[0] + Math.round(11 * words.getResources().getDisplayMetrics().density), at[1] + words.getHeight() / 2);
        int want = com.fadcam.ui.faditor.Studio.SURFACE, off = 0;
        for (int shift = 0; shift < 24; shift += 8) off = Math.max(off, Math.abs((is >> shift & 255) - (want >> shift & 255)));
        assertTrue(name + ": the words are in the picture: " + Integer.toHexString(is) + ", not " + Integer.toHexString(want), off <= 4);
    }

    private static void drag(View v) throws Exception {
        int[] at = middleOf(v);
        long t = android.os.SystemClock.uptimeMillis();
        finger(t, android.view.MotionEvent.ACTION_DOWN, at[0], at[1]);
        for (int i = 1; i <= 10; i++, Thread.sleep(16)) finger(t, android.view.MotionEvent.ACTION_MOVE, at[0] + i * 12, at[1] + i * 12);
        finger(t, android.view.MotionEvent.ACTION_UP, at[0] + 120, at[1] + 120);
    }

    private static void finger(long from, int what, float x, float y) { finger(from, android.os.SystemClock.uptimeMillis(), what, x, y, true); }

    private static void finger(long from, long at, int what, float x, float y, boolean wait) {
        android.view.MotionEvent e = android.view.MotionEvent.obtain(from, at, what, x, y, 0);
        e.setSource(android.view.InputDevice.SOURCE_TOUCHSCREEN);
        MotionEmu.ins().getUiAutomation().injectInputEvent(e, wait);
        e.recycle();
    }
    /** A full-screen card in the preview, and no film made of it: FFmpeg's ARM code crashes this kind of emulator. */
    private static void fullScreenCard(FaditorEditorActivity a) throws Exception {
        java.util.concurrent.ExecutorService none = new java.util.concurrent.ThreadPoolExecutor(1, 1, 1, TimeUnit.SECONDS,
                new java.util.concurrent.LinkedBlockingQueue<>()) {
            @Override public void execute(Runnable r) { }
        };
        Field f = FaditorEditorActivity.class.getDeclaredField("slideRenderExecutor");
        f.setAccessible(true);
        onMain(() -> {
            try { f.set(a, none); } catch (IllegalAccessException e) { throw new AssertionError(e); }
            invoke(a, "importSlideHtml", new Class<?>[]{String.class, String.class, boolean.class}, card(), "test", false);
        });
        Thread.sleep(2000);
        // This steps round a known editor fault and is not needed by design: a clip put in front of the selected first one keeps
        // the old picture, because selectSegment compares numbers and the new clip has the old one's (run 51765267328).
        // Once that is mended, take this loop out: the card must be in the preview by itself.
        for (int i : new int[]{1, 0}) {
            onMain(() -> invoke(a, "selectSegment", new Class<?>[]{int.class}, i));
            Thread.sleep(1500);
        }
        AtomicReference<GeneratedSlideView> shown = new AtomicReference<>();
        onMain(() -> look(a.getWindow().getDecorView(), shown));
        assertTrue("the card is in the preview", shown.get() != null);
        Thread.sleep(2000);
    }

    private static Clip fullCard(FaditorEditorActivity a) {
        for (int i = 0; i < now(a).getTimeline().getClipCount(); i++) {
            Clip c = now(a).getTimeline().getClip(i);
            if (c.isGeneratedSlide()) return c;
        }
        throw new AssertionError("no full-screen card in the film");
    }

    private static String written(FaditorEditorActivity a) throws Exception {
        return new String(Files.readAllBytes(new File(Uri.parse(fullCard(a).getGeneratedSource().htmlUri).getPath()).toPath()), StandardCharsets.UTF_8);
    }

    /** What was picked is in the card and both sheets are gone. */
    private static void applied(FaditorEditorActivity a, String what) throws Exception {
        for (int i = 0; i < 80; i++, Thread.sleep(250)) {
            if (written(a).contains(what) && a.getSupportFragmentManager().findFragmentByTag("slideCode") == null
                    && a.getSupportFragmentManager().findFragmentByTag("onlineLibrary") == null) return;
        }
        shot("never-applied");
        throw new AssertionError(what + " never came into the card");
    }

    /** Double taps the card; whether that opened its sheet. If not, opens it, so the rest is still seen. */
    private static boolean codeSheet(FaditorEditorActivity a) throws Exception {
        Thread.sleep(2000);
        AtomicReference<GeneratedSlideView> card = new AtomicReference<>();
        onMain(() -> look(a.getWindow().getDecorView(), card));
        if (card.get() != null) {
            int[] at = new int[2];
            onMain(() -> card.get().getLocationOnScreen(at));
            float x = at[0] + card.get().getWidth() / 2f, y = at[1] + card.get().getHeight() / 2f;
            for (int i = 0; i < 4 && !twice(a, x, y); i++) {
                Thread.sleep(1500);
                if (find("My online library") != null) break;
            }
        }
        for (int i = 0; i < 16; i++, Thread.sleep(250)) {
            if (find("My online library") != null) {
                Thread.sleep(1000);
                return true;
            }
        }
        shot("no-double-tap");
        MotionEmu.log("the double tap opened nothing; card in the preview: " + (card.get() != null));
        onMain(() -> invoke(a, "showSlideCodeSheet", new Class<?>[]{Clip.class}, fullCard(a)));
        Thread.sleep(2000);
        return false;
    }

    /** Past the cleaner: a style and a drawing that do try, put in the project by hand, get nowhere either. */
    @Test public void nothingFromTheLibraryAsksTheWeb() throws Exception {
        FaditorProject p = project("TEST online library walls");
        File slides = SlideFiles.slidesDir(new ProjectStorage(app).projectDir(p.getId()));
        File lib = new File(slides, "library");
        FaditorEditorActivity a = open(p);
        try {
            assertTrue(lib.isDirectory() || lib.mkdirs());
            Files.write(new File(lib, "evil.css").toPath(), evilStyle().getBytes(StandardCharsets.UTF_8));
            Files.write(new File(lib, "evil.svg").toPath(), evilDrawing().getBytes(StandardCharsets.UTF_8));
            put(a, CardParts.with(CardParts.with(card(), LibraryItem.Kind.STYLE, "library/evil.css"), LibraryItem.Kind.PICTURE, "library/evil.svg"));
            Bitmap b = drawn(a);
            MotionEmu.save(b, picture("12-walls"));
            Thread.sleep(3000);
            shot("13-walls-editor");
            assertEquals("the drawing is shown", Color.GREEN, middle(b));
            assertEquals("and nothing was asked of the web, in the editor or for the film", "[]", asked.toString());
            // The same website does hear a card the person wrote an address into, so silence means something.
            String theirs = card().replace("<div id=\"label\">", "<img src=\"http://" + site + "/control.png\"><div id=\"label\">");
            SlideWeb.personWrote(app, p.getId(), theirs, card());
            put(a, theirs);
            for (int i = 0; i < 60 && asked.isEmpty(); i++) Thread.sleep(500);
            assertTrue("the control was heard", asked.toString().contains("/control.png"));
        } finally {
            close(a);
        }
    }

    /** Half a second red, half a second blue. In a film it came out as RBRRBRRBB (run 51759449868), so it isn't taken. */
    private static byte[] gif() {
        int[] b = {'G', 'I', 'F', '8', '9', 'a', 1, 0, 1, 0, 0x80, 0, 0, 255, 0, 0, 0, 0, 255,
                0x21, 0xff, 11, 'N', 'E', 'T', 'S', 'C', 'A', 'P', 'E', '2', '.', '0', 3, 1, 0, 0, 0,
                0x21, 0xf9, 4, 0, 50, 0, 0, 0, 0x2c, 0, 0, 0, 0, 1, 0, 1, 0, 0, 2, 2, 0x44, 1, 0,
                0x21, 0xf9, 4, 0, 50, 0, 0, 0, 0x2c, 0, 0, 0, 0, 1, 0, 1, 0, 0, 2, 2, 0x4c, 1, 0, 0x3b};
        byte[] out = new byte[b.length];
        for (int i = 0; i < b.length; i++) out[i] = (byte) b[i];
        return out;
    }

    @Test public void onATablet() throws Exception {
        shell("wm size 1600x2560");
        shell("wm density 320");
        Thread.sleep(3000);
        FaditorProject p = project("TEST online library tablet");
        FaditorEditorActivity a = open(p);
        try {
            AtomicReference<String> picked = new AtomicReference<>();
            sheet(a, card(), SlideFiles.slidesDir(new ProjectStorage(app).projectDir(p.getId())), picked);
            await("the address is asked for", "How to set it up");
            shot("14-tablet-address");
            type(site + "/nothing/?token=SECRET");
            assertTrue(click("Open"));
            await("no list there", "There is no joy-library.txt in that folder. See how to set it up.");
            Thread.sleep(1000);
            shot("15-tablet-no-list");
            assertTrue(click("Change address"));
            await("the address again", "Web address");
            type(site + "/art/?token=SECRET");
            assertTrue(click("Open"));
            await("the list", "Warm paper");
            Thread.sleep(1000);
            shot("16-tablet-list");
            // A website that moved to its www. name; the stand-in has no such name, so the sheet is told.
            LibraryAddress twin = LibraryAddress.read("https://www.example.com/art/");
            onMain(() -> invoke(a.getSupportFragmentManager().findFragmentByTag("onlineLibrary"), "showTwin", new Class<?>[]{LibraryAddress.class}, twin));
            await("the offer names the website", "This library is at www.example.com. Use it?");
            Thread.sleep(1000);
            shot("17-tablet-www");
            longWords(a, "20-tablet-long-www");
            onMain(() -> invoke(a.getSupportFragmentManager().findFragmentByTag("onlineLibrary"), "showTwin", new Class<?>[]{LibraryAddress.class}, twin));
            Thread.sleep(500);
            assertTrue(click("Change address"));
            await("the address again", "Web address");
            type(site + "/art/?token=SECRET");
            assertTrue(click("Open"));
            await("the list", "Forget address");
            assertTrue(click("Forget address"));
            Thread.sleep(1000);
            shot("18-tablet-forgotten");
            assertTrue("the sheet itself says so", inSheet("Address forgotten. Your projects keep what you picked."));
            assertFalse("and nothing is remembered", memory.exists());
        } finally {
            close(a);
        }
    }

    // ── what the website holds ───────────────────────────────────────────────

    private String evilStyle() {
        return "@import url(\"http://" + site + "/evil-import.css\");/* http://" + site + "/?token=SECRET */"
                + "@font-face{font-family:x;src:url(http://" + site + "/evil-font.woff)}"
                + "#label{color:#ff0000 !important;text-decoration:underline;font-family:x;cursor:url(http://" + site + "/evil-cursor.png),auto;"
                + "background-image:image-set(\"http://" + site + "/evil-set.png\" 1x)}"
                + "#label::after{content:\"\";background:\\75 rl(http://" + site + "/evil-coded.png)}";
    }

    private String evilDrawing() {
        return "<svg xmlns=\"http://www.w3.org/2000/svg\" xmlns:xlink=\"http://www.w3.org/1999/xlink\" width=\"90\" height=\"160\" onload=\"new Image().src='http://" + site
                + "/evil-onload'\"><script>new Image().src='http://" + site + "/evil-script'</script><style>@import url(http://" + site + "/evil-svg.css);</style>"
                + "<rect width=\"90\" height=\"160\" fill=\"#00ff00\"/><image xlink:href=\"http://" + site + "/evil-image.png\" width=\"9\" height=\"9\"/></svg>";
    }

    private static byte[] png() {
        Bitmap b = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888);
        new Canvas(b).drawColor(Color.MAGENTA);
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        b.compress(Bitmap.CompressFormat.PNG, 100, o);
        return o.toByteArray();
    }

    /** A font of the phone's own that looks like no other. */
    private static File brush() {
        for (String n : new String[]{"DancingScript-Regular.ttf", "CutiveMono.ttf", "ComingSoon.ttf"}) {
            File f = new File("/system/fonts", n);
            if (f.isFile()) return f;
        }
        throw new AssertionError("no font to serve");
    }

    private static String card() {
        return "<!doctype html><!-- faditor-slide-contract v1 --><html><head><meta charset=\"utf-8\"><style>html,body{margin:0;color:#fff}"
                + "#stage{width:1080px;height:1920px;position:relative;overflow:hidden;background:#222}#label{font-size:150px}</style></head><body><div id=\"stage\">"
                + "<div id=\"label\">Hello there</div></div><script src=\"gsap.min.js\"></script><script src=\"faditor_runtime.js\"></script><script>"
                + "const tl = gsap.timeline({ paused: true });tl.to('#label', { x: 40, duration: 1 });Faditor.register(tl, 1000);</script></body></html>";
    }

    // ── the pieces ───────────────────────────────────────────────────────────

    private FaditorProject project(String name) throws Exception {
        FaditorProject p = new FaditorProject(name);
        File media = new File(new ProjectStorage(app).projectDir(p.getId()), "media");
        assertTrue(media.isDirectory() || media.mkdirs());
        File f = new File(media, "TEST_library.mp4");
        MotionFootageTransitionTest.film(f, 640, 360, 90);
        Clip c = new Clip(Uri.fromFile(f), 3000);
        c.setOutPointMs(3000);
        c.setAudioMuted(true);
        p.getTimeline().addClip(c);
        p.setCanvasPreset("9_16");
        return p;
    }

    private static void sheet(FaditorEditorActivity a, String html, File slides, AtomicReference<String> picked) throws Exception {
        picked.set(null);
        Thread.sleep(800);
        onMain(() -> OnlineLibrarySheet.over(html, slides, picked::set).show(a.getSupportFragmentManager(), "onlineLibrary"));
    }

    private static String wait(AtomicReference<String> picked) throws Exception {
        for (int i = 0; i < 80 && picked.get() == null; i++) Thread.sleep(250);
        if (picked.get() == null) shot("never-picked");
        assertTrue("something was picked", picked.get() != null);
        return picked.get();
    }

    private static void put(FaditorEditorActivity a, String html) {
        onMain(() -> invoke(a, "importSlideHtml", new Class<?>[]{String.class, String.class, boolean.class}, html, "test", true));
    }

    private static TextOverlayItem cardOf(FaditorProject p) {
        TextOverlayItem last = null;
        for (TextOverlayItem o : p.getTimeline().getTextOverlays()) if (o.isGeneratedSlide()) last = o;
        return last;
    }

    /** The newest card as it is drawn for the film; waits until it is. */
    private static Bitmap drawn(FaditorEditorActivity a) throws Exception {
        for (int i = 0; i < 240; i++) {
            TextOverlayItem o = cardOf(now(a));
            String dir = o == null ? null : o.getGeneratedSource().renderSequenceDir;
            File last = dir == null ? null : new File(Uri.parse(dir).getPath(), "frame0020.png");
            Bitmap b = last == null || !last.isFile() ? null : BitmapFactory.decodeFile(new File(last.getParentFile(), "frame0010.png").getPath());
            if (b != null) return b;
            Thread.sleep(500);
        }
        shot("never-drawn");
        throw new AssertionError("the card was never drawn for the film");
    }

    private static int middle(Bitmap b) { return b.getPixel(b.getWidth() / 2, b.getHeight() * 900 / 1920); }

    private static int reds(Bitmap b) {
        int n = 0;
        for (int y = 0; y < b.getHeight(); y += 2) for (int x = 0; x < b.getWidth(); x += 2) if (b.getPixel(x, y) == Color.RED) n++;
        return n;
    }

    /** In % of the picture; a film's colours are never quite the ones it was made from. */
    private static int magentas(Bitmap b) {
        int n = 0, all = 0;
        for (int y = 0; y < b.getHeight(); y += 4) {
            for (int x = 0; x < b.getWidth(); x += 4, all++) {
                int c = b.getPixel(x, y);
                if (Color.red(c) > 180 && Color.green(c) < 90 && Color.blue(c) > 180) n++;
            }
        }
        return 100 * n / all;
    }

    /** The words' colour, the picture's own width, the font's state and whether the words wear it, in the preview. */
    private static String ask(FaditorEditorActivity a) throws Exception {
        String js = "(function(){var l=document.getElementById('label'),i=document.images[0],f=Array.from(document.fonts).filter(function(x){return x.family.indexOf('joy-')>=0})[0];"
                + "var s=getComputedStyle(l);return s.color+' '+(i?i.naturalWidth:0)+' '+(f?f.status:'none')+' '+(s.fontFamily.indexOf('joy-library-brush')>=0)})()";
        AtomicReference<GeneratedSlideView> card = new AtomicReference<>();
        AtomicReference<String> said = new AtomicReference<>();
        for (int i = 0; i < 20; i++) {
            onMain(() -> look(a.getWindow().getDecorView(), card));
            assertTrue("a card is in the preview", card.get() != null);
            CountDownLatch done = new CountDownLatch(1);
            onMain(() -> card.get().evaluateJavascript(js, v -> { said.set(v); done.countDown(); }));
            assertTrue("the page answers", done.await(10, TimeUnit.SECONDS));
            if (String.valueOf(said.get()).contains(" loaded ")) break;
            Thread.sleep(500);
        }
        return said.get();
    }

    private static void look(View v, AtomicReference<GeneratedSlideView> into) {
        if (v instanceof GeneratedSlideView && v.isShown()) into.set((GeneratedSlideView) v);
        else if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) look(((ViewGroup) v).getChildAt(i), into);
    }

    private void online(boolean on) throws Exception {
        shell("svc wifi " + (on ? "enable" : "disable"));
        shell("svc data " + (on ? "enable" : "disable"));
        if (on) return;
        ConnectivityManager m = (ConnectivityManager) app.getSystemService(Context.CONNECTIVITY_SERVICE);
        for (int i = 0; i < 40 && m.getActiveNetwork() != null; i++) Thread.sleep(500);
        assertNull("the internet is off", m.getActiveNetwork());
    }

    private static String shell(String command) throws Exception {
        try (InputStream in = new ParcelFileDescriptor.AutoCloseInputStream(MotionEmu.ins().getUiAutomation().executeShellCommand(command))) {
            return new String(read(in), StandardCharsets.UTF_8);
        }
    }

    private static byte[] read(InputStream in) throws Exception {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        byte[] buf = new byte[16384];
        for (int n; (n = in.read(buf)) != -1; ) o.write(buf, 0, n);
        return o.toByteArray();
    }

    private static FaditorProject now(FaditorEditorActivity a) { return (FaditorProject) field(a, "project"); }

    private static AccessibilityNodeInfo find(String text) {
        for (AccessibilityWindowInfo w : MotionEmu.ins().getUiAutomation().getWindows()) {
            AccessibilityNodeInfo root = w.getRoot();
            if (root == null) continue;
            for (AccessibilityNodeInfo n : root.findAccessibilityNodeInfosByText(text)) {
                // Section labels are shown in capitals.
                if (n.getText() != null && text.equalsIgnoreCase(n.getText().toString())) return n;
                if (n.getContentDescription() != null && text.contentEquals(n.getContentDescription())) return n;
            }
        }
        return null;
    }

    /** Every sentence and button of the sheet twice as long, as no language makes them: whole, and inside the sheet. */
    private static void longWords(FaditorEditorActivity a, String name) throws Exception {
        View sheet = ((androidx.fragment.app.DialogFragment) a.getSupportFragmentManager().findFragmentByTag("onlineLibrary")).requireView();
        List<android.widget.TextView> all = new ArrayList<>();
        List<CharSequence> were = new ArrayList<>();
        onMain(() -> {
            texts(sheet, all);
            for (android.widget.TextView t : all) {
                were.add(t.getText());
                t.setText(t.getText() + " " + t.getText());
            }
        });
        Thread.sleep(1500);
        shot(name);
        StringBuilder cut = new StringBuilder();
        onMain(() -> {
            for (android.widget.TextView t : all) {
                android.text.Layout l = t.getLayout();
                int[] at = new int[2], from = new int[2];
                t.getLocationInWindow(at);
                sheet.getLocationInWindow(from);
                boolean whole = l != null && l.getEllipsisCount(l.getLineCount() - 1) == 0
                        && l.getHeight() <= t.getHeight() - t.getCompoundPaddingTop() - t.getCompoundPaddingBottom()
                        && at[0] >= from[0] && at[0] + t.getWidth() <= from[0] + sheet.getWidth();
                for (int i = 0; whole && i < l.getLineCount(); i++) {
                    whole = l.getLineWidth(i) <= t.getWidth() - t.getCompoundPaddingLeft() - t.getCompoundPaddingRight() + 1;
                }
                if (!whole) cut.append(t.getText()).append("; ");
            }
            for (int i = 0; i < all.size(); i++) all.get(i).setText(were.get(i));
        });
        assertTrue("there were words to look at", all.size() > 2);
        assertEquals("nothing is cut off", "", cut.toString());
        Thread.sleep(500);
    }

    /** Its sentences and two-word buttons; not the kinds, which can be pushed sideways, nor the person's own file names. */
    private static void texts(View v, List<android.widget.TextView> into) {
        if (v instanceof android.widget.HorizontalScrollView) return;
        if (v instanceof android.widget.TextView) {
            String s = ((android.widget.TextView) v).getText().toString();
            if (v.isShown() && s.contains(" ") && !s.equals("Broken font")) into.add((android.widget.TextView) v);
        } else if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) texts(((ViewGroup) v).getChildAt(i), into);
    }

    /** In the sheet's own window: words on the editor behind it are not seen. */
    private static boolean inSheet(String text) {
        AccessibilityNodeInfo n = find(text);
        AccessibilityWindowInfo w = n == null ? null : n.getWindow();
        AccessibilityNodeInfo root = w == null ? null : w.getRoot();
        return root != null && !root.findAccessibilityNodeInfosByText("My online library").isEmpty();
    }

    private static void type(String words) throws Exception {
        AccessibilityNodeInfo box = find("Web address");
        if (box == null) box = find(HINT);
        assertTrue("the address field is there", box != null);
        Bundle b = new Bundle();
        b.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, words);
        assertTrue("typed", box.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, b));
        Thread.sleep(300);
    }

    private static void await(String what, String text) throws Exception {
        for (int i = 0; i < 160; i++) {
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
        for (int i = 0; i < 60 && found.get() == null; i++) {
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

    private static File picture(String name) { return new File(MotionEmu.dir("online-library"), name + ".png"); }

    private static void shot(String name) throws Exception {
        MotionEmu.save(MotionEmu.ins().getUiAutomation().takeScreenshot(), picture(name));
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

    private static void set(FaditorEditorActivity a, String name, Object to) {
        onMain(() -> {
            try {
                Field f = FaditorEditorActivity.class.getDeclaredField(name);
                f.setAccessible(true);
                f.set(a, to);
            } catch (ReflectiveOperationException e) {
                throw new AssertionError("could not write " + name, e);
            }
        });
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
