package com.fadcam.looks;

import android.graphics.Bitmap;
import android.graphics.Rect;
import android.view.View;
import android.widget.EditText;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.model.TextOverlayItem;

import org.junit.Assume;
import org.junit.Test;
import org.junit.runner.RunWith;

/**
 * STATE walk, part of the film (row 103): a film cut in two whose last clip runs at double speed, with a standing picture, a title that
 * rises and a moving picture mixed in with Multiply. The export's Range chips give the playhead to the end, the start to the playhead,
 * and two typed times; the sheet says how long each is and refuses one that ends before it starts. The films themselves are as long
 * as that and show what the paused preview showed at those moments: only on a phone, as our FFmpeg cuts them.
 */
@RunWith(AndroidJUnit4.class)
public final class StateWalkRangeTest {
    private static final long[] AT = {300, 1300, 1900, 2300, 2700, 3300, 4500, 5100};
    private static final long HEAD = 2100;

    private StateWalkMaskHand h;
    private StateWalkTitleHand t;

    private void open(StateWalkMaskHand hand) throws Exception {
        h = hand;
        t = new StateWalkTitleHand(h);
        com.fadcam.ui.faditor.model.FaditorProject p = StateWalkTitleHand.films("range", 0.86f, 0.18f, 500, 5300);
        StateWalkTitleHand.title(p, "LATE", 0.5f, 0.16f, 1000, 5000);
        for (TextOverlayItem o : p.getTimeline().getTextOverlays()) if (!o.isImage()) { o.setTextAnimPreset("RISE"); o.setTextAnimZonePct(0.4f, 0f); }
        t.f.ownFilms();
        h.open(p);
        t.f.split(1500, 0);
        t.f.speed(2, "2x", 2f);
        h.look.info("the project: " + t.f.told());
    }

    private EditText box(String says) {
        return (EditText) h.look.waitFor("the box " + says, v -> v instanceof EditText && Look.says(v, says, false), 6000);
    }

    /** One of the two boxes of Custom, touched and typed over. */
    private void write(String says, String time) {
        EditText e = box(says);
        String had = e.getText().toString();
        h.press(e);
        Look.sleep(1200);
        t.type(time);
        h.look.info(says + " said \"" + had + "\", typed \"" + time + "\", it says \"" + e.getText() + "\"");
        if (!time.contentEquals(e.getText())) throw new AssertionError(says + " typed \"" + time + "\", the box says \"" + e.getText() + "\"");
    }

    private void chip(String name) throws Exception {
        View c = h.look.want(name, 6000);
        Look.main(() -> c.requestRectangleOnScreen(new Rect(0, 0, c.getWidth(), c.getHeight()), true));      // down the sheet
        Look.sleep(700);
        Rect row = Look.placeNow((View) c.getParent().getParent());
        for (int i = 0; i < 4 && Look.placeNow(c).right > row.right; i++) {      // the row of chips goes on past the sheet's edge
            Look.swipe(row.right - 0.15f * row.width(), row.exactCenterY(), row.left + 0.15f * row.width(), row.exactCenterY(), 500);
            Look.sleep(900);
        }
        h.look.tap(c);
        Look.sleep(1000);
        h.look.shot("chip-" + name.replace(' ', '-'));
    }

    private void says(String line) { h.look.want(line, 5000); }

    /** A sheet left standing by a step that failed is put away before the next. */
    private void sheet() {
        away();
        h.letGo();
        h.playhead(HEAD);
        t.openExport();
    }

    private void away() {
        for (int i = 0; i < 4; i++) {
            android.view.View[] up = {null};
            Look.main(() -> up[0] = Look.first(v -> Look.says(v, "Export now", true)));
            if (up[0] == null) break;
            Look.back();
            Look.sleep(1200);
        }
    }

    @Test public void theSheetTakesAPart() throws Exception {
        try (StateWalkMaskHand hand = new StateWalkMaskHand("walk-range-sheet")) {
            open(hand);
            Bitmap was = t.see(AT[3], "0-before");
            int steps = h.steps();
            h.look.step("1-the-chips", () -> {
                sheet();
                chip("Playhead to end");
                says("Exports 00:03");
                chip("Start to playhead");
                says("Exports 00:02");
            });
            h.look.step("2-custom-starts-at-the-playhead", () -> {
                sheet();
                chip("Custom");
                h.look.info("Custom opens with \"" + box("From:").getText() + "\" and \"" + box("To:").getText() + "\"");
                if (!"0:02.100".contentEquals(box("From:").getText())) throw new AssertionError("with the playhead at " + HEAD + " ms Custom starts at \"" + box("From:").getText() + "\"");
                says("Exports 00:03");
            });
            h.look.step("3-whole-seconds", () -> {
                sheet();
                chip("Custom");
                write("From:", "0:01");
                write("To:", "0:05");
                says("Exports 00:04");
                h.look.shot("seconds");
            });
            h.look.step("4-the-end-before-the-start", () -> {
                sheet();
                chip("Custom");
                write("From:", "0:04");
                write("To:", "0:02");
                says("To must be after From.");
                h.look.shot("refused");
                h.press(h.look.want("Export now", 5000));
                Look.sleep(2000);
                says("Export now");       // still here: nothing was started
            });
            h.look.step("5-parts-of-a-second", () -> {
                sheet();
                chip("Custom");
                write("From:", "0:01.2");
                write("To:", "0:03.5");
                says("Exports 00:02");
                h.look.shot("tenths");
            });
            h.look.step("5-seconds-and-a-point", () -> {
                sheet();
                chip("Custom");
                write("From:", "1.2");
                write("To:", "3.5");
                says("Exports 00:02");
            });
            h.look.step("6-the-project-is-as-it-was", () -> {
                sheet();
                away();
                if (h.steps() != steps) throw new AssertionError("the sheet made " + (h.steps() - steps) + " steps");
                h.same("the preview", t.see(AT[3], "6-after"), was);
            });
            h.look.step("7-reopened", () -> {
                h.leaveAndReopen();
                h.same("reopened", t.see(AT[3], "7-reopened"), was);
                sheet();
                chip("Playhead to end");
                says("Exports 00:03");
            });
            away();
            h.end();
        }
    }

    /** Those of the moments that lie in this part, with half a frame to spare at its ends. */
    private void part(String film, String name, long from, long to, Bitmap[] whole) throws Exception {
        int n = 0;
        for (long at : AT) if (at >= from + 20 && at <= to - 40) n++;
        long[] at = new long[n];
        Bitmap[] seen = new Bitmap[n];
        for (int i = 0, k = 0; i < AT.length; i++) if (AT[i] >= from + 20 && AT[i] <= to - 40) { at[k] = AT[i]; seen[k++] = whole[i]; }
        t.film(film, name, from, to - from, at, seen);
    }

    @Test public void partOfTheFilm() throws Exception {
        Assume.assumeTrue("SKIPPED: our FFmpeg is an ARM library and does not run translated", StateWalkTitleHand.partsCanBeMade());
        try (StateWalkMaskHand hand = new StateWalkMaskHand("walk-range")) {
            open(hand);
            long all = h.project().getTimeline().getTotalDurationMs();
            Bitmap[] whole = t.sees("0-whole", AT);
            h.look.step("1-playhead-to-end", () -> {
                h.playhead(HEAD);
                part(t.export("to-the-end", () -> chip("Playhead to end")), "1-to-the-end", HEAD, all, whole);
            });
            h.look.step("2-start-to-playhead", () -> {
                h.playhead(HEAD);
                part(t.export("from-the-start", () -> chip("Start to playhead")), "2-from-the-start", 0, HEAD, whole);
            });
            h.leaveAndReopen();
            h.look.step("3-typed", () -> {
                String film = t.export("typed", () -> {
                    chip("Custom");
                    write("From:", "0:01");
                    write("To:", "0:05");
                });
                part(film, "3-typed", 1000, 5000, whole);
            });
            h.end();
        }
    }
}
