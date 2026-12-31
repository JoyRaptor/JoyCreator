package com.fadcam.looks;

import android.graphics.Bitmap;
import android.widget.EditText;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.model.TextOverlayItem;

import org.junit.Test;
import org.junit.runner.RunWith;

/**
 * STATE walk, part of the film (row 103): a film cut in two whose last clip runs at double speed, with a standing picture, a title that
 * is written and a moving picture mixed in with Multiply. The export's Range chips give the playhead to the end, the start to the
 * playhead, and two typed times: each film is as long as it says and shows what the paused preview showed at those moments, sound or
 * layers begun before it included. A range that ends before it starts is refused in words. The rest of the project is left as it was.
 */
@RunWith(AndroidJUnit4.class)
public final class StateWalkRangeTest {
    private static final long[] AT = {300, 1300, 1900, 2300, 2700, 3300, 4500, 5100};
    private static final long HEAD = 2100;

    private StateWalkMaskHand h;
    private StateWalkTitleHand t;

    /** Those of the moments that lie in this part, with half a frame to spare at its ends. */
    private void part(String film, String name, long from, long to, Bitmap[] whole) throws Exception {
        int n = 0;
        for (long at : AT) if (at >= from + 20 && at <= to - 40) n++;
        long[] at = new long[n];
        Bitmap[] seen = new Bitmap[n];
        for (int i = 0, k = 0; i < AT.length; i++) if (AT[i] >= from + 20 && AT[i] <= to - 40) { at[k] = AT[i]; seen[k++] = whole[i]; }
        t.film(film, name, from, to - from, at, seen);
    }

    /** One of the two boxes of Custom, touched and typed over. */
    private void write(String box, String time) throws Exception {
        EditText e = (EditText) h.look.waitFor("the box " + box, v -> v instanceof EditText && Look.says(v, box, false), 6000);
        String had = e.getText().toString();
        h.press(e);
        Look.sleep(1200);
        t.type(time);
        h.look.info(box + " said \"" + had + "\", typed \"" + time + "\", it says \"" + e.getText() + "\"");
        if (!time.contentEquals(e.getText())) h.look.fail("typed-" + time, "the box says \"" + e.getText() + "\"");
    }

    @Test public void partOfTheFilm() throws Exception {
        try (StateWalkMaskHand hand = new StateWalkMaskHand("walk-range")) {
            h = hand;
            t = new StateWalkTitleHand(h);
            t.f.ownFilms();
            com.fadcam.ui.faditor.model.FaditorProject p = StateWalkTitleHand.films("range", 0.86f, 0.18f, 500, 5300);
            StateWalkTitleHand.title(p, "LATE", 0.5f, 0.16f, 1000, 5000);
            for (TextOverlayItem o : p.getTimeline().getTextOverlays()) if (!o.isImage()) { o.setTextAnimPreset("RISE"); o.setTextAnimZonePct(0.4f, 0f); }
            h.open(p);
            t.f.split(1500, 0);
            t.f.speed(2, "2x", 2f);
            long all = h.project().getTimeline().getTotalDurationMs();
            h.look.info("the project: " + t.f.told());
            Bitmap[] whole = h.previews("0-whole", AT);
            int steps = h.steps();

            h.playhead(HEAD);
            h.look.step("1-playhead-to-end", () -> {
                h.letGo();
                h.playhead(HEAD);
                String film = t.export("to-the-end", () -> h.press(h.look.want("Playhead to end", 6000)));
                part(film, "1-to-the-end", HEAD, all, whole);
            });
            h.look.step("2-start-to-playhead", () -> {
                h.letGo();
                h.playhead(HEAD);
                String film = t.export("from-the-start", () -> h.press(h.look.want("Start to playhead", 6000)));
                part(film, "2-from-the-start", 0, HEAD, whole);
            });
            h.look.step("3-the-project-is-as-it-was", () -> {
                if (h.steps() != steps) throw new AssertionError("an export made " + (h.steps() - steps) + " steps");
                h.same("the preview", h.preview(AT[3], "3-after"), whole[3]);
            });

            // A change in between, taken back and done again, and Studio left and opened: the part is still the part.
            h.undoTo(steps - 1);
            h.redoTo(steps);
            h.leaveAndReopen();
            h.look.step("4-reopened", () -> h.same("reopened", h.preview(AT[4], "4-reopened"), whole[4]));

            h.look.step("5-what-custom-says-at-first", () -> {
                h.letGo();
                h.playhead(HEAD);
                t.openExport();
                h.press(h.look.want("Custom", 6000));
                Look.sleep(800);
                h.look.shot("custom");
                EditText from = (EditText) h.look.waitFor("From", v -> v instanceof EditText && Look.says(v, "From:", false), 6000);
                EditText to = (EditText) h.look.waitFor("To", v -> v instanceof EditText && Look.says(v, "To:", false), 6000);
                h.look.info("Custom opens with \"" + from.getText() + "\" and \"" + to.getText() + "\"");
                if (!"0:02.100".contentEquals(from.getText())) throw new AssertionError("with the playhead at " + HEAD + " ms Custom starts at \"" + from.getText() + "\"");
            });
            h.look.step("6-the-end-before-the-start", () -> {
                write("From:", "0:04");
                write("To:", "0:02");
                h.look.want("To must be after From.", 5000);
                h.look.shot("refused");
                h.press(h.look.want("Export now", 5000));
                Look.sleep(2000);
                h.look.want("Export now", 5000);       // still here: nothing was started
            });
            h.look.step("6-the-sheet-put-away", () -> {
                for (int i = 0; i < 3; i++) {
                    android.view.View[] up = {null};
                    Look.main(() -> up[0] = Look.first(v -> Look.says(v, "Export now", true)));
                    if (up[0] == null) return;
                    Look.back();
                }
                throw new AssertionError("Back does not close the export sheet");
            });
            h.look.step("7-whole-seconds-typed", () -> {
                h.letGo();
                String film = t.export("seconds", () -> {
                    h.press(h.look.want("Custom", 6000));
                    Look.sleep(800);
                    write("From:", "0:01");
                    write("To:", "0:03");
                });
                part(film, "7-seconds", 1000, 3000, whole);
            });
            h.look.step("8-parts-of-a-second-typed", () -> {
                h.letGo();
                String film = t.export("tenths", () -> {
                    h.press(h.look.want("Custom", 6000));
                    Look.sleep(800);
                    write("From:", "0:01.2");
                    write("To:", "0:03.5");
                });
                part(film, "8-tenths", 1200, 3500, whole);
            });
            h.end();
        }
    }
}
