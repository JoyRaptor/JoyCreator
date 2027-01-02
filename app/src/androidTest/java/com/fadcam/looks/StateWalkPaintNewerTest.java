package com.fadcam.looks;

import static org.junit.Assume.assumeTrue;

import android.accessibilityservice.AccessibilityService;
import android.app.Activity;
import android.app.ActivityManager;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Rect;
import android.net.Uri;
import android.view.View;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.FaditorEditorActivity;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.TextOverlayItem;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Collections;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

import cc.joycreator.joybrush.android.JoyBrushActivity;
import cc.joycreator.joybrush.android.library.DrawingLibrary;

/**
 * A frame from Studio was painted on in JoyBrush, and then a newer Joy Creator's drawing lay in the painting's place, so it cannot be saved
 * there any more. Every mark is in an earlier save or in a copy, so nobody is asked about marks: on the way out the paint must reach Studio,
 * and it is the paint on the screen. The newer drawing here is the frame with nothing painted on it, so its picture would show no strokes.
 */
@RunWith(AndroidJUnit4.class)
public final class StateWalkPaintNewerTest {
    private static final long FRAME = 500;

    @Before public void onlyWhereNobodyDraws() {
        assumeTrue("SKIPPED: it makes drawings in JoyBrush, so it runs on the emulator only",
                android.os.Build.HARDWARE.contains("ranchu") || android.os.Build.HARDWARE.contains("goldfish"));
    }

    private static int pictures(FaditorProject p) {
        int n = 0;
        for (TextOverlayItem o : p.getTimeline().getTextOverlays()) if (o.isImage()) n++;
        return n;
    }

    private static boolean until(int seconds, java.util.function.BooleanSupplier is) {
        for (int i = 0; i < seconds * 2; i++) { if (is.getAsBoolean()) return true; Look.sleep(500); }
        return is.getAsBoolean();
    }

    private static JoyBrushActivity joyBrush(String when) {
        Activity[] in = {null};
        if (!until(120, () -> (in[0] = Look.resumed()) instanceof JoyBrushActivity && Look.call(Look.get(in[0], "canvas"), "getBoardDocument") != null))
            throw new AssertionError("NOTHING PROVEN, " + when + ": JoyBrush does not lie open, " + in[0] + " is in front");
        Look.sleep(5000);
        return (JoyBrushActivity) in[0];
    }

    private static JoyBrushActivity toJoyBrush(StateWalkMaskHand h) throws Exception {
        h.letGo();
        h.playhead(FRAME);
        h.tool("Add");
        h.press(h.look.want("Add image", 6000));
        Look.sleep(1200);
        h.press(h.look.want("Paint on this frame in JoyBrush", 6000));
        return joyBrush("from Studio");
    }

    private static void stroke(JoyBrushActivity jb, int line) {
        Rect at = Look.placeNow((View) Look.get(jb, "canvas"));
        float y = at.exactCenterY() + line * at.width() * 0.012f;
        Look.swipe(at.left + at.width() * 0.3f, y, at.left + at.width() * 0.7f, y + 6, 500);
        Look.sleep(1500);
    }

    private static boolean owes(JoyBrushActivity jb) { return (Boolean) Look.call(jb, "owesASave"); }

    private static Object notice(JoyBrushActivity jb, String what) { return Look.call(Look.get(jb, "workingSaveNotice"), what); }

    /** {@code from} as a newer app would write it, in {@code place}. */
    private static byte[] newer(byte[] from, File place) throws Exception {
        File was = new File(Look.app().getCacheDir(), "TEST-frame.joybrush"), made = new File(place.getPath() + ".made");
        Files.write(was.toPath(), from);
        try (ZipFile zip = new ZipFile(was); ZipOutputStream out = new ZipOutputStream(new FileOutputStream(made))) {
            for (ZipEntry e : Collections.list(zip.entries())) {
                ByteArrayOutputStream all = new ByteArrayOutputStream();
                try (InputStream in = zip.getInputStream(e)) { byte[] b = new byte[1 << 16]; for (int n; (n = in.read(b)) > 0; ) all.write(b, 0, n); }
                byte[] b = all.toByteArray();
                if (e.getName().equals("document.json")) b = new String(b, StandardCharsets.UTF_8).replaceFirst("\"version\": \\d+", "\"version\": 999").getBytes(StandardCharsets.UTF_8);
                ZipEntry put = new ZipEntry(e.getName());
                if (e.getMethod() == ZipEntry.STORED) { put.setMethod(ZipEntry.STORED); put.setSize(e.getSize()); put.setCompressedSize(e.getSize()); put.setCrc(e.getCrc()); }
                out.putNextEntry(put);
                out.write(b);
                out.closeEntry();
            }
        }
        if (!made.renameTo(place)) throw new AssertionError("NOTHING PROVEN: the newer drawing could not be put there");
        return Files.readAllBytes(place.toPath());
    }

    private static void refused(StateWalkMaskHand h, JoyBrushActivity jb) {
        if (!until(90, () -> (Boolean) notice(jb, "getUnsaved") && (Boolean) notice(jb, "getNewer"))) throw new AssertionError("NOTHING PROVEN: no save was refused because of the newer drawing");
        h.look.info("a save was refused: a newer drawing lies there");
    }

    /** In Studio, no question asked, the strokes seen and nothing else changed, the newer drawing untouched. */
    private static void paintCame(StateWalkMaskHand h, String how, Bitmap before, File place, byte[] theirs) throws Exception {
        Activity[] in = {null};
        boolean there = until(90, () -> (in[0] = Look.resumed()) instanceof FaditorEditorActivity
                || Look.first(v -> Look.says(v, "Your newest marks aren't saved", false)) != null);
        h.look.shot("after-" + how);
        if (Look.first(v -> Look.says(v, "Your newest marks aren't saved", false)) != null) throw new AssertionError(how + " asks about marks that are safe");
        if (!there) throw new AssertionError(how + " leads to " + in[0]);
        if (in[0] != h.a) throw new AssertionError(how + " leads to another Studio screen: " + in[0]);
        if (!until(30, () -> pictures(h.project()) == 1)) throw new AssertionError(how + " left JoyBrush without a question, and the paint is not in Studio: " + pictures(h.project()) + " pictures, not 1");
        Look.sleep(4000);
        Bitmap with = h.preview(FRAME, "painted");
        int on = 0, off = 0;
        for (int y = 0; y < StateWalkMaskHand.H; y++) for (int x = 0; x < StateWalkMaskHand.W; x++) {
            int a = before.getPixel(x, y), b = with.getPixel(x, y);
            int d = Math.max(Math.abs(Color.red(a) - Color.red(b)), Math.max(Math.abs(Color.green(a) - Color.green(b)), Math.abs(Color.blue(a) - Color.blue(b))));
            if (d <= StateWalkMaskHand.LEVELS) continue;
            float fx = x / (float) StateWalkMaskHand.W, fy = y / (float) StateWalkMaskHand.H;
            if (fy > 0.38f && fy < 0.66f && fx > 0.2f && fx < 0.8f) on++; else off++;
        }
        h.look.info(how + ": " + on + " points changed where the strokes are, " + off + " elsewhere");
        if (on < 60) throw new AssertionError("a picture came, but not the paint on the screen: " + on + " points");
        if (off > 40) throw new AssertionError("more than the paint came: " + off + " points elsewhere");
        if (!Arrays.equals(theirs, Files.readAllBytes(place.toPath()))) throw new AssertionError("the newer drawing was written over");
    }

    /** All of it saved, then the newer drawing comes, a save is refused as the app goes out of sight, and back again: Android's Back. */
    @Test public void savedBeforeTheNewerOneCame_backBringsThePaint() throws Exception {
        try (StateWalkMaskHand h = new StateWalkMaskHand("walk-paint-newer-saved")) {
            h.open(StateWalkMaskHand.film("paint newer saved", 6000));
            Bitmap before = h.preview(FRAME, "before");
            JoyBrushActivity jb = toJoyBrush(h);
            File place = DrawingLibrary.fileToOpen(Look.app(), jb.getIntent());
            byte[] frame = Files.readAllBytes(place.toPath());
            for (int i = -2; i <= 2; i++) stroke(jb, i);
            if (!until(90, () -> !owes(jb))) throw new AssertionError("NOTHING PROVEN: the painting was not saved");
            Look.sleep(3000);
            if (Arrays.equals(frame, Files.readAllBytes(place.toPath()))) throw new AssertionError("NOTHING PROVEN: the painting is not in its file");
            byte[] theirs = newer(frame, place);
            Look.ins().getUiAutomation().performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME);
            refused(h, jb);
            Look.sleep(8000);   // for some seconds after its Home button Android lets no app come to the front
            ((ActivityManager) Look.app().getSystemService(Context.ACTIVITY_SERVICE)).getAppTasks().get(0).moveToFront();
            if (joyBrush("fetched back") != jb) throw new AssertionError("NOTHING PROVEN: another JoyBrush screen came back");
            if (owes(jb)) throw new AssertionError("NOTHING PROVEN: something was drawn since");
            h.look.shot("fetched-back");
            Look.back();
            h.look.step("the-paint-is-in-studio", () -> paintCame(h, "back", before, place, theirs));
            h.end();
        }
    }

    /** Painted on after the newer drawing came, the save refused, a copy saved: the button that says "Back to Studio". */
    @Test public void aCopyHoldsIt_theButtonBringsThePaint() throws Exception {
        try (StateWalkMaskHand h = new StateWalkMaskHand("walk-paint-newer-copy")) {
            h.open(StateWalkMaskHand.film("paint newer copy", 6000));
            Bitmap before = h.preview(FRAME, "before");
            JoyBrushActivity jb = toJoyBrush(h);
            File place = DrawingLibrary.fileToOpen(Look.app(), jb.getIntent());
            byte[] theirs = newer(Files.readAllBytes(place.toPath()), place);
            for (int i = -2; i <= 2; i++) stroke(jb, i);
            refused(h, jb);
            File copy = new File(Look.app().getCacheDir(), "TEST-copy.joybrush");
            Files.deleteIfExists(copy.toPath());
            Look.call(jb, "saveCopyTo", Uri.fromFile(copy));   // the place is chosen in Android's own picker, which is not what is tried here
            if (!until(60, () -> Look.get(jb, "copiedAt").equals(Look.get(jb, "changes")))) throw new AssertionError("NOTHING PROVEN: no copy holds the painting");
            if (copy.length() == 0) throw new AssertionError("NOTHING PROVEN: the copy is empty");
            Look.sleep(3000);
            h.look.shot("copy-saved");
            h.look.tap(h.look.waitFor("a button Back to Studio", v -> v.hasOnClickListeners() && Look.says(v, "Back to Studio", false), 6000));
            h.look.step("the-paint-is-in-studio", () -> paintCame(h, "the-button", before, place, theirs));
            h.end();
        }
    }
}