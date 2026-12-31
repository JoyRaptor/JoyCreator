package com.fadcam.looks;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.RectF;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.TextOverlayItem;
import com.fadcam.ui.faditor.overlay.TextBoxRenderer;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Small caps are small capitals: what was typed small is a capital of 0.82 the size on the same line, in every font of the list, fitted
 * to its box, underlined, and while it moves. And three such titles in a film, outlined, written by letter and rising by word: the
 * film is the paused preview.
 */
@RunWith(AndroidJUnit4.class)
public final class StateWalkSmallCapsTest {
    private static final String[] FONTS = {"default", "serif", "serif_italic", "mono", "mono_bold", "dramatic", "techie", "designer", "classy", "country",
            "popular", "popular_italic", "light", "condensed", "condensed_bold"};
    private static final float PX = 160;
    private static final long[] AT = {750, 1100, 1450, 2600};

    private static TextOverlayItem title(String words, String font, String how) {
        TextOverlayItem o = new TextOverlayItem(words, Color.WHITE, 0.5f, 0.5f, 0.1f, 0f);
        o.setFontFamily(font);
        o.setTextCase(how);
        o.setShadowColorInt(Color.TRANSPARENT);
        o.setTimeRange(0, 4000);
        return o;
    }

    private static Bitmap drawn(TextOverlayItem o, long at, boolean moving) {
        float[] size = new float[2];
        TextBoxRenderer.measure(o, o.getText(), PX, size);
        Bitmap b = Bitmap.createBitmap((int) Math.ceil(size[0]), (int) Math.ceil(size[1]), Bitmap.Config.ARGB_8888);
        TextBoxRenderer.draw(new Canvas(b), o, o.getText(), 0, 0, PX, at, 4000, moving, 1f);
        return b;
    }

    /** The ink between these two columns: left, top, right, bottom. */
    private static RectF ink(Bitmap b, int from, int to) {
        RectF r = null;
        for (int y = 0; y < b.getHeight(); y++) for (int x = Math.max(0, from); x < Math.min(to, b.getWidth()); x++) {
            if (Color.alpha(b.getPixel(x, y)) < 128) continue;
            if (r == null) r = new RectF(x, y, x + 1, y + 1);
            else r.union(x, y, x + 1, y + 1);
        }
        if (r == null) throw new AssertionError("no ink between " + from + " and " + to);
        return r;
    }

    private static RectF ink(Bitmap b) { return ink(b, 0, b.getWidth()); }

    @Test public void everyFontDrawsThemSmaller() {
        List<String> wrong = new ArrayList<>();
        for (String font : FONTS) {
            RectF full = ink(drawn(title("H", font, TextOverlayItem.CASE_SMALL_CAPS), 0, false)), small = ink(drawn(title("h", font, TextOverlayItem.CASE_SMALL_CAPS), 0, false)),
                    all = ink(drawn(title("h", font, TextOverlayItem.CASE_ALL_CAPS), 0, false));
            if (Math.abs(small.height() / full.height() - 0.82f) > 0.03f) wrong.add(font + ": a small H is " + small.height() + " high, a full one " + full.height());
            if (Math.abs(small.bottom - full.bottom) > 2) wrong.add(font + ": they stand at " + small.bottom + " and " + full.bottom);
            if (Math.abs(all.height() - full.height()) > 1) wrong.add(font + ": all caps is " + all.height() + " high, a capital " + full.height());

            // Fitted: the words fill their box of 5 letters-high.
            TextOverlayItem o = title("The Wide River", font, TextOverlayItem.CASE_SMALL_CAPS);
            o.setWrapEm(5);
            o.setFitWidth(true);
            RectF fit = ink(drawn(o, 0, false));
            if (Math.abs(fit.width() - 5 * PX) > 0.05f * 5 * PX) wrong.add(font + ": fitted to " + 5 * PX + " it is " + fit.width() + " wide");
        }
        if (!wrong.isEmpty()) throw new AssertionError(String.join("; ", wrong));
    }

    @Test public void oneLineUnderlinedMovedAndBoxed() {
        List<String> wrong = new ArrayList<>();
        TextOverlayItem o = title("Hhhh", "default", TextOverlayItem.CASE_SMALL_CAPS);
        o.setUnderline(true);
        Bitmap b = drawn(o, 0, false);
        RectF all = ink(b);
        for (int x = (int) all.left + 4; x < all.right - 8; x += 4) {
            float low = ink(b, x, x + 4).bottom;
            if (Math.abs(low - all.bottom) > 1) wrong.add("the underline ends at " + low + " at " + x + ", elsewhere at " + all.bottom);
        }

        // Outlined, the line is one from end to end: the outline of a letter does not cut it where the size changes.
        o = title("HhHhH", "default", TextOverlayItem.CASE_SMALL_CAPS);
        o.setUnderline(true);
        o.setStrokeColorInt(Color.RED);
        o.setStrokeWidthPx(8);
        b = drawn(o, 0, false);
        int row = b.getHeight() - 1, middle = b.getWidth() / 2, first = -1, last = -1, cut = 0;
        while (row > 0 && b.getPixel(middle, row) != Color.WHITE) row--;
        row--;
        for (int x = 0; x < b.getWidth(); x++) if (b.getPixel(x, row) == Color.WHITE) { if (first < 0) first = x; last = x; }
        for (int x = Math.max(0, first); x < last; x++) if (Color.green(b.getPixel(x, row)) < 230) cut++;
        if (last - first < b.getWidth() / 2 || cut > 0) wrong.add("the outlined underline goes from " + first + " to " + last + " of " + b.getWidth() + ", cut on " + cut + " points");

        // The box behind is as wide as the words.
        o = title("Hhhh", "default", TextOverlayItem.CASE_SMALL_CAPS);
        RectF words = ink(drawn(o, 0, false));
        o.setBackgroundColorInt(Color.RED);
        b = drawn(o, 0, false);
        RectF box = ink(b);
        if (Math.abs(box.width() - b.getWidth()) > 2) wrong.add("the box is " + box.width() + " wide, measured " + b.getWidth());
        if (Math.abs((words.left - box.left) - (box.right - words.right)) > 0.12f * PX) wrong.add("the words " + words + " are not in the middle of the box " + box);

        // A word that comes in whole keeps one line; one written by letter ends as it stands still.
        o = title("Hhhh", "default", TextOverlayItem.CASE_SMALL_CAPS);
        Bitmap still = drawn(o, 0, false);
        o.setTextAnimZonePct(0.5f, 0f);
        o.setTextAnimPreset("TYPEWRITER");
        o.setTextAnimGranularity("LETTER");
        double off = StateWalkMaskHand.off(small(drawn(o, 3500, true)), small(still));
        if (off > 0.002) wrong.add("written to its end it differs from the still words on " + StateWalkTitleHand.pct(off));
        o.setTextAnimPreset("BEAM");
        o.setTextAnimGranularity("WORD");
        b = drawn(o, 1000, true);
        RectF part = ink(b);
        float mid = part.left + part.width() * 0.2f, end = part.right - part.width() * 0.2f;
        float one = ink(b, (int) part.left, (int) mid).bottom, other = ink(b, (int) end, (int) part.right + 1).bottom;
        if (Math.abs(one - other) > 2) wrong.add("half way in, the first letter stands at " + one + ", the last at " + other);
        if (!wrong.isEmpty()) throw new AssertionError(String.join("; ", wrong));
    }

    private static Bitmap small(Bitmap b) { return Bitmap.createScaledBitmap(b, StateWalkMaskHand.W, StateWalkMaskHand.H, true); }

    private static TextOverlayItem in(FaditorProject p, String words, float y, float size, String font) {
        StateWalkTitleHand.title(p, words, y, size, 500, 3000);      // short: the film took 385 s of the 400 it is given
        for (TextOverlayItem o : p.getTimeline().getTextOverlays()) {
            if (!words.equals(o.getText())) continue;
            o.setTextCase(TextOverlayItem.CASE_SMALL_CAPS);
            o.setFontFamily(font);
            return o;
        }
        throw new AssertionError("no title " + words);
    }

    @Test public void theFilmIsThePreview() throws Exception {
        try (StateWalkMaskHand h = new StateWalkMaskHand("walk-small-caps")) {
            StateWalkTitleHand t = new StateWalkTitleHand(h);
            FaditorProject p = StateWalkTitleHand.films("small caps", 0.86f, 0.18f, 500, 5300);
            TextOverlayItem o = in(p, "The Wide River", 0.14f, 0.13f, "default");
            // Dark blue: a red hair line loses its red in any film's compression (run 52958828640: 3.1% of the picture, all of it such edges).
            o.setStrokeColorInt(0xFF101040);
            o.setStrokeWidthPx(8);
            o.setUnderline(true);
            o.setWrapEm(9);
            o.setFitWidth(true);
            o = in(p, "Old Mill", 0.38f, 0.15f, "serif");
            o.setTextAnimPreset("TYPEWRITER");
            o.setTextAnimGranularity("LETTER");
            o.setTextAnimZonePct(0.5f, 0f);
            o = in(p, "Long Road", 0.62f, 0.13f, "mono_bold");
            o.setTextAnimPreset("RISE");
            o.setTextAnimGranularity("WORD");
            o.setTextAnimZonePct(0.5f, 0f);
            t.f.ownFilms();
            h.open(p);
            Bitmap[] seen = t.sees("1-small", AT);
            int[] written = new int[AT.length];
            for (int i = 0; i < AT.length; i++) written[i] = StateWalkTitleHand.white(seen[i], 0.28f, 0.48f);
            h.look.info("white points of the written title " + Arrays.toString(written));
            h.look.step("1-written-letter-by-letter", () -> {
                // Whole at 1450 already; the orange picture passing behind the letters moves the count (run 53008847897: 580 and 565).
                if (written[0] >= written[1] || written[1] >= written[2] || written[2] > 1.1f * written[3]) throw new AssertionError(Arrays.toString(written));
            });
            h.leaveAndReopen();
            Bitmap[] again = t.sees("2-reopened", AT);
            t.same("2-reopened", AT, again, seen);
            h.look.step("3-the-film-is-the-preview", () -> t.film(h.export(), "3-film", AT, seen));
            h.end();
        }
    }
}
