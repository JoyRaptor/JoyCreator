package com.fadcam.looks;

import static org.junit.Assume.assumeTrue;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Picture;
import android.os.Build;
import android.view.View;
import android.widget.TextView;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.layers.ObjectPalette;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.StyleSpan;
import com.fadcam.ui.faditor.model.TextOverlayItem;
import com.fadcam.ui.faditor.overlay.TextBoxRenderer;
import com.fadcam.ui.faditor.tools.ObjectDrawer;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.CRC32;

/**
 * STATE walk, the underline of small capitals (STU-titleedge): one line under the whole word, of the full letters' height, without
 * a seam where the letters' size or colour changes; drawn as the film draws it and as the screen does. And the title drawer's
 * "Done" has the title's colour at the first opening.
 */
@RunWith(AndroidJUnit4.class)
public final class StateWalkSmallCapsLineTest {
    private static final float PX = 160;
    private static final int BLUE = 0xFF1040E0, YELLOW = 0xFFFFDD00;

    private static TextOverlayItem title(String words, String how) {
        TextOverlayItem o = new TextOverlayItem(words, Color.WHITE, 0.5f, 0.5f, 0.1f, 0f);
        o.setFontFamily("default");
        o.setTextCase(how);
        o.setUnderline(true);
        o.setShadowColorInt(Color.TRANSPARENT);
        o.setTimeRange(0, 4000);
        return o;
    }

    private static StyleSpan part(TextOverlayItem o, int from, int to) {
        StyleSpan s = new StyleSpan(from, to);
        o.getOrCreateStyleSpans().add(s);
        return s;
    }

    /** The title on blue, at a place between two points; as the film draws it (memory) or as the screen does (graphics chip). */
    private static Bitmap drawn(TextOverlayItem o, boolean screen, float turn, float seen) {
        float[] size = new float[2];
        TextBoxRenderer.measure(o, o.getText(), PX, size);
        int w = (int) Math.ceil(size[0]) + 60, h = (int) Math.ceil(size[1]) + 60;
        Bitmap b;
        if (screen) {
            Picture p = new Picture();
            onto(p.beginRecording(w, h), o, turn, seen, w, h);
            p.endRecording();
            b = Bitmap.createBitmap(p, w, h, Bitmap.Config.HARDWARE).copy(Bitmap.Config.ARGB_8888, false);
        } else {
            b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            onto(new Canvas(b), o, turn, seen, w, h);
        }
        return b;
    }

    private static void onto(Canvas c, TextOverlayItem o, float turn, float seen, int w, int h) {
        c.drawColor(BLUE);
        c.rotate(turn, w / 2f, h / 2f);
        TextBoxRenderer.draw(c, o, o.getText(), 30.37f, 30.2f, PX, 0, 4000, false, seen);
    }

    private static int off(int a, int b) {
        return Math.max(Math.abs(Color.red(a) - Color.red(b)), Math.max(Math.abs(Color.green(a) - Color.green(b)), Math.abs(Color.blue(a) - Color.blue(b))));
    }

    private static String hex(int c) { return Integer.toHexString(c).substring(2); }

    /** The line's rows, bottom up from the lowest that is not blue: first, last. Taken under the first letter. */
    private static int[] rows(Bitmap b, int x) {
        int low = b.getHeight() - 1;
        while (low > 0 && off(b.getPixel(x, low), BLUE) < 12) low--;
        int high = low;
        while (high > 0 && off(b.getPixel(x, high - 1), BLUE) >= 12) high--;
        if (low == 0 || low - high > PX / 4) throw new AssertionError("no line under the letters: rows " + high + " to " + low);
        return new int[]{high, low};
    }

    /** Every column of the line like the first one, point by point: one height, one thickness, one colour. Null when it is. */
    private static String uneven(Bitmap b, int may) {
        int mid = b.getWidth() / 2;
        int[] r = rows(b, mid);
        int y = (r[0] + r[1]) / 2, from = mid, to = mid;
        while (from > 0 && off(b.getPixel(from - 1, y), BLUE) >= 12) from--;
        while (to < b.getWidth() - 1 && off(b.getPixel(to + 1, y), BLUE) >= 12) to++;
        if (to - from < 0.6f * (b.getWidth() - 60)) return "the line goes from " + from + " to " + to + " only, of " + b.getWidth();
        int worst = 0, wx = 0, wy = 0;
        for (int x = from + 3; x <= to - 3; x++) for (int k = r[0] - 1; k <= r[1] + 1; k++) {
            int d = off(b.getPixel(x, k), b.getPixel(from + 6, k));
            if (d > worst) { worst = d; wx = x; wy = k; }
        }
        return worst <= may ? null : "at " + wx + "," + wy + " it is " + hex(b.getPixel(wx, wy)) + ", at its start " + hex(b.getPixel(from + 6, wy)) + " (line " + from + "-" + to + ", rows " + r[0] + "-" + r[1] + ")";
    }

    private static void check(List<String> wrong, String what, TextOverlayItem o, float seen, int may) {
        for (boolean screen : new boolean[]{false, true}) {
            String bad;
            try { bad = uneven(drawn(o, screen, 0, seen), may); } catch (AssertionError e) { bad = e.getMessage(); }
            if (bad != null) wrong.add(what + (screen ? ", on the screen: " : ", in the film: ") + bad);
        }
    }

    @Test public void oneLineUnderTheWord() {
        assumeTrue("SKIPPED: a picture drawn by the graphics chip needs Android 9", Build.VERSION.SDK_INT >= 28);
        List<String> wrong = new ArrayList<>();
        for (String words : new String[]{"Sea", "A Wide Sea", "sEaSiDe"}) check(wrong, words, title(words, TextOverlayItem.CASE_SMALL_CAPS), 1f, 3);
        check(wrong, "half faded", title("Sea", TextOverlayItem.CASE_SMALL_CAPS), 0.5f, 3);
        TextOverlayItem o = title("Sea", TextOverlayItem.CASE_SMALL_CAPS);
        o.setColorInt(0x80FFFFFF);
        check(wrong, "see-through letters", o, 1f, 3);
        o = title("\u05D0\u05D1\u05D2 Sea", TextOverlayItem.CASE_SMALL_CAPS);
        check(wrong, "right to left", o, 1f, 3);
        o = title("Sea", TextOverlayItem.CASE_SMALL_CAPS);
        o.setItalic(true);
        check(wrong, "slanted letters", o, 1f, 3);
        // A part in another font: still one height and thickness.
        o = title("Seaside", TextOverlayItem.CASE_SMALL_CAPS);
        part(o, 3, 7).fontFamily = "mono";
        check(wrong, "two fonts", o, 1f, 3);
        // With its shadow: the next letters' own shadow lies on it a little (7 of 255), a cut may not be seen (it was 91).
        o = title("Sea", TextOverlayItem.CASE_SMALL_CAPS);
        for (boolean screen : new boolean[]{false, true}) {
            o.setShadowColorInt(Color.TRANSPARENT);
            Bitmap b = drawn(o, screen, 0, 1f);
            int[] r = rows(b, b.getWidth() / 2);        // told without the shadow, which joins the line to the letters
            int y = (r[0] + r[1]) / 2, x = 0, end = b.getWidth() - 1, worst = 0, at = 0, dark = 255;
            while (off(b.getPixel(x, y), Color.WHITE) > 6) x++;
            while (off(b.getPixel(end, y), Color.WHITE) > 6) end--;
            if (end - x < 200) throw new AssertionError("the line goes from " + x + " to " + end + " only");
            o.setShadowColorInt(0xFF000000);
            b = drawn(o, screen, 0, 1f);
            for (; x < end; x++) {
                int d = off(b.getPixel(x, y), b.getPixel(x + 1, y));
                if (d > worst) { worst = d; at = x; }
                dark = Math.min(dark, Color.red(b.getPixel(x, y)));
            }
            android.util.Log.i("OwedLook", "INFO  small-caps-line: with a shadow, " + (screen ? "screen" : "film") + ": the greatest step is " + worst + " at " + at + ", the darkest " + dark);
            if (worst > 10 || dark < 235) wrong.add("with a shadow, " + (screen ? "on the screen" : "in the film") + ": a step of " + worst + " at " + at + ", darkest " + dark + " of 255");
        }
        if (!wrong.isEmpty()) throw new AssertionError(String.join("; ", wrong));
    }

    /** As wide as the word is laid out, in small letters too: the line reaches the end of the last letter. */
    @Test public void theLineIsAsWideAsTheWord() {
        List<String> wrong = new ArrayList<>();
        for (float px : new float[]{160, 61, 33.4f}) {
            TextOverlayItem o = title("Sea", TextOverlayItem.CASE_SMALL_CAPS);
            float[] line = new float[2];
            TextBoxRenderer.measure(o, o.getText(), px, line);
            Bitmap b = Bitmap.createBitmap((int) Math.ceil(line[0]) + 40, (int) Math.ceil(line[1]) + 40, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(b);
            c.drawColor(BLUE);
            TextBoxRenderer.draw(c, o, o.getText(), 20, 20, px, 0, 4000, false, 1f);
            int[] r = rows(b, b.getWidth() / 2);
            int y = (r[0] + r[1]) / 2, from = 0, to = b.getWidth() - 1, inkTo = 0;
            while (from < to && off(b.getPixel(from, y), BLUE) < 100) from++;
            while (to > from && off(b.getPixel(to, y), BLUE) < 100) to--;
            for (int x = 0; x < b.getWidth(); x++) for (int k = 0; k < r[0] - 2; k++) if (off(b.getPixel(x, k), BLUE) >= 100) inkTo = x;
            android.util.Log.i("OwedLook", "INFO  small-caps-line: at " + px + " the line is " + from + "-" + to + ", the letters end at " + inkTo);
            if (to < inkTo - 1) wrong.add("at " + px + " the line ends at " + to + ", the letters at " + inkTo);
        }
        if (!wrong.isEmpty()) throw new AssertionError(String.join("; ", wrong));
    }

    /** Turned a little: along the middle of the line there is no gap. */
    @Test public void noGapWhenTurned() {
        assumeTrue("SKIPPED: a picture drawn by the graphics chip needs Android 9", Build.VERSION.SDK_INT >= 28);
        List<String> wrong = new ArrayList<>();
        TextOverlayItem o = title("sEaSiDe", TextOverlayItem.CASE_SMALL_CAPS);
        Bitmap level = drawn(o, false, 0, 1f);
        int[] r = rows(level, level.getWidth() / 2);
        float cx = level.getWidth() / 2f, cy = level.getHeight() / 2f, y = (r[0] + r[1] + 1) / 2f - cy;
        for (boolean screen : new boolean[]{false, true}) for (float turn : new float[]{-7, 4}) {
            Bitmap b = drawn(o, screen, turn, 1f);
            double a = Math.toRadians(turn);
            int worst = 0;
            float at = 0;
            for (float x = -0.38f * level.getWidth(); x < 0.38f * level.getWidth(); x += 0.5f) {
                int px = (int) (cx + x * Math.cos(a) - y * Math.sin(a)), py = (int) (cy + x * Math.sin(a) + y * Math.cos(a));
                int d = off(b.getPixel(px, py), Color.WHITE);
                if (d > worst) { worst = d; at = x + cx; }
            }
            if (worst > 3) wrong.add("turned " + turn + (screen ? " on the screen" : " in the film") + ": " + worst + " off white at " + at);
        }
        if (!wrong.isEmpty()) throw new AssertionError(String.join("; ", wrong));
    }

    /** Two colours: each has its own piece, they meet at one point; and a half underlined word stays half. */
    @Test public void eachColourItsOwnAndHalfStaysHalf() {
        assumeTrue("SKIPPED: a picture drawn by the graphics chip needs Android 9", Build.VERSION.SDK_INT >= 28);
        List<String> wrong = new ArrayList<>();
        for (boolean screen : new boolean[]{false, true}) {
            String where = screen ? " on the screen" : " in the film";
            TextOverlayItem o = title("Seaside", TextOverlayItem.CASE_SMALL_CAPS);
            part(o, 3, 7).fillColor = YELLOW;
            Bitmap b = drawn(o, screen, 0, 1f);
            int[] r = rows(b, b.getWidth() / 2);
            int y = (r[0] + r[1]) / 2, from = 0, to = b.getWidth() - 1, odd = 0, turns = 0;
            while (off(b.getPixel(from, y), Color.WHITE) > 3 && from < to) from++;
            while (off(b.getPixel(to, y), YELLOW) > 3 && to > from) to--;
            boolean yellow = false;
            for (int x = from; x <= to; x++) {
                int p = b.getPixel(x, y);
                boolean w = off(p, Color.WHITE) <= 3, g = off(p, YELLOW) <= 3;
                if (!w && !g) odd++;
                else if (g != yellow) { yellow = g; turns++; }
            }
            if (to - from < b.getWidth() / 2 || odd > 0 || turns != 1) wrong.add("two colours" + where + ": " + odd + " points of neither colour, " + turns + " changes, line " + from + "-" + to);

            o = title("Seaside", TextOverlayItem.CASE_SMALL_CAPS);
            Bitmap whole = drawn(o, screen, 0, 1f);
            o.setUnderline(false);
            part(o, 0, 3).underline = true;
            b = drawn(o, screen, 0, 1f);
            r = rows(whole, whole.getWidth() / 2);
            y = (r[0] + r[1]) / 2;
            int half = 0, all = 0;
            for (int x = 0; x < b.getWidth(); x++) {
                if (off(b.getPixel(x, y), Color.WHITE) <= 3) half++;
                if (off(whole.getPixel(x, y), Color.WHITE) <= 3) all++;
            }
            if (half < 0.3f * all || half > 0.6f * all) wrong.add("half underlined" + where + ": " + half + " points of " + all);
        }
        if (!wrong.isEmpty()) throw new AssertionError(String.join("; ", wrong));
    }

    /** The marks of titles that must stay as they were, to the point: two builds are held against each other by them. */
    @Test public void theOthersAreTold() {
        StringBuilder told = new StringBuilder();
        for (boolean screen : new boolean[]{false, true}) {
            if (screen && Build.VERSION.SDK_INT < 28) continue;
            for (String how : new String[]{TextOverlayItem.CASE_NONE, TextOverlayItem.CASE_ALL_CAPS, TextOverlayItem.CASE_CAPITALIZE_FIRST, TextOverlayItem.CASE_SMALL_CAPS}) {
                for (int i = 0; i < 4; i++) {
                    TextOverlayItem o = title("A Wide Sea", how);
                    // Small capitals only where they have no line.
                    if (TextOverlayItem.CASE_SMALL_CAPS.equals(how)) o.setUnderline(false);
                    if (i == 1) o.setShadowColorInt(0xFF000000);
                    if (i == 2) { o.setStrokeColorInt(Color.RED); o.setStrokeWidthPx(8); }
                    if (i == 3) part(o, 2, 6).fillColor = YELLOW;
                    Bitmap b = drawn(o, screen, 0, 1f);
                    int[] all = new int[b.getWidth() * b.getHeight()];
                    b.getPixels(all, 0, b.getWidth(), 0, 0, b.getWidth(), b.getHeight());
                    CRC32 sum = new CRC32();
                    for (int p : all) { sum.update(p); sum.update(p >> 8); sum.update(p >> 16); }
                    told.append(' ').append(Long.toHexString(sum.getValue()));
                }
            }
        }
        android.util.Log.i("OwedLook", "INFO  small-caps-line: the others' marks:" + told);
    }

    private static void lastDrawerWas(int colour) throws Exception {
        Field f = ObjectDrawer.class.getDeclaredField("sAccent");
        f.setAccessible(true);
        f.set(null, colour);
    }

    @Test public void doneHasTheTitlesColour() throws Exception {
        try (StateWalkMaskHand h = new StateWalkMaskHand("walk-title-done")) {
            StateWalkTitleHand t = new StateWalkTitleHand(h);
            FaditorProject p = StateWalkTitleHand.films("title done", 0.86f, 0.18f, 500, 5500);
            StateWalkTitleHand.title(p, "Sea", 0.5f, 0.12f, 500, 4500);
            TextOverlayItem[] sea = {null};
            for (TextOverlayItem o : p.getTimeline().getTextOverlays()) if ("Sea".equals(o.getText())) { sea[0] = o; o.setTextCase(TextOverlayItem.CASE_SMALL_CAPS); o.setUnderline(true); }
            t.f.ownFilms();
            h.open(p);
            for (TextOverlayItem o : h.project().getTimeline().getTextOverlays()) if ("Sea".equals(o.getText())) sea[0] = o;
            int own = ObjectDrawer.Kit.onFill(ObjectPalette.forOverlay(sea[0]));
            String[] was = {"no drawer yet", "after a sound's drawer"};
            int[] colour = {com.fadcam.ui.faditor.Studio.ARMED, ObjectPalette.AUDIO};
            for (int i = 0; i < 2; i++) {
                h.letGo();
                h.playhead(1000);
                lastDrawerWas(colour[i]);
                t.drawer(sea[0], 0.5f, 0.5f, "Text");
                View drawer = (View) Look.get(h.a, "objectDrawer");
                h.look.tap((View) Look.get(drawer, "moreHint"));        // the chip stands lower than the drawer opens
                // By its shown word: the cross at the top is called Done too.
                // In the drawer only: other parts of Studio hold one too.
                View[] chip = {null};
                Look.main(() -> chip[0] = Look.firstIn(drawer, v -> v instanceof TextView && "Done".contentEquals(((TextView) v).getText())));
                View done = chip[0];
                if (done == null) throw new AssertionError("the drawer has no Done chip");
                Look.main(() -> done.requestRectangleOnScreen(new android.graphics.Rect(0, 0, done.getWidth(), done.getHeight()), true));
                Look.sleep(500);
                h.look.shot("done-" + (i + 1));
                int k = i;
                h.look.step((i + 1) + "-" + was[i].replace(' ', '-'), () -> {
                    int[] is = {0};
                    Look.main(() -> {
                        Bitmap b = Bitmap.createBitmap(done.getWidth(), done.getHeight(), Bitmap.Config.ARGB_8888);
                        done.getBackground().draw(new Canvas(b));     // not the chip itself: a one-line text stands scrolled, and draws beside the bitmap
                        is[0] = b.getPixel(Math.round(done.getWidth() * 0.12f), done.getHeight() / 2);
                    });
                    if (off(is[0], own) > 6) throw new AssertionError(was[k] + ": Done is " + Integer.toHexString(is[0]) + ", the title's own is " + Integer.toHexString(own));
                });
            }
            h.end();
        }
    }
}
