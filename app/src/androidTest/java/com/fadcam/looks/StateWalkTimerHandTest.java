package com.fadcam.looks;

import android.graphics.Bitmap;
import android.graphics.Color;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.view.View;
import android.widget.TextView;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.StyleSpan;
import com.fadcam.ui.faditor.model.TextOverlayItem;
import com.fadcam.ui.faditor.tools.SavedTextLook;
import com.fadcam.ui.faditor.tools.UserPresets;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * STU-timerhand: a title made a countdown, a clock and a counter by touches on its own drawer, and words again. The digits are read in
 * the picture, by holding it against plain titles of the same words, font and place; what the drawer shows is read off its chips.
 *
 * <p>Said, not judged: which digits a 10 second countdown begins and ends with, in the preview and in the film.</p>
 */
@RunWith(AndroidJUnit4.class)
public final class StateWalkTimerHandTest {
    private static final int W = StateWalkMaskHand.W, H = StateWalkMaskHand.H, YELLOW = 0xFFFFE000;
    private static final float Y = 0.75f, SIZE = 0.2f, HALF = 0.16f;
    private static final String WORDS = "A Wide Sea", LOOK = "TEST walk yellow";
    private static final String OFF = "Show the words you typed", DOWN = "Turn the title into a countdown",
            UP = "Turn the title into a counter that goes up", MINUTES = "Show or hide: Minutes", SECONDS = "Show or hide: Seconds";
    /** Every string the walk may meet; each is a plain title of its own second. */
    private static final String[] READS = {"0:00", "0:01", "0:02", "0:03", "0:04", "0:05", "0:06", "0:07", "0:08", "0:09", "0:10", "5"};
    private static final long[] AT = {1500, 3500, 5500};

    private StateWalkMaskHand h;
    private StateWalkTitleHand t;
    private final Bitmap[] plain = new Bitmap[READS.length];
    /** The same words all in full capitals. */
    private Bitmap capitals;

    /** One font and one place for all, so only the letters differ. */
    private static TextOverlayItem title(FaditorProject p, String name, String words, int colour, long from, long to) {
        TextOverlayItem o = new TextOverlayItem(words, colour, 0.5f, Y, SIZE, 0f);
        o.setName(name);
        o.setLayerId(name);
        o.setFontFamily("serif");
        o.setBold(true);
        o.setTimeRange(from, to);
        p.getTimeline().addTextOverlay(o);
        p.getTimeline().getOrCreateTrackFlags(name).zIndex = 5;
        return o;
    }

    /** The words, one part yellow and slanted, one in another font and underlined. */
    private static TextOverlayItem words(FaditorProject p, String name, String letterCase, long from, long to) {
        TextOverlayItem o = title(p, name, WORDS, 0xFFFFFFFF, from, to);
        o.setTextCase(letterCase);
        StyleSpan wide = new StyleSpan(2, 6), sea = new StyleSpan(7, 10);
        wide.fillColor = YELLOW;
        wide.italic = true;
        sea.underline = true;
        sea.fontFamily = "mono";
        o.setStyleSpans(new ArrayList<>(Arrays.asList(wide, sea)));
        return o;
    }

    // ── the eye ──────────────────────────────────────────────────────────

    /** White or yellow letters on the blue film. */
    private static boolean ink(Bitmap b, int x, int y) {
        if (x < 0 || y < 0 || x >= W || y >= H) return false;
        int p = b.getPixel(x, y);
        return Math.min(Color.red(p), Color.green(p)) > 150;
    }

    private static int inked(Bitmap b, boolean whiteOnly) {
        int n = 0;
        for (int y = Math.round((Y - HALF) * H); y < (Y + HALF) * H; y++) for (int x = 0; x < W; x++) {
            if (ink(b, x, y) && (!whiteOnly || Color.blue(b.getPixel(x, y)) > 150)) n++;
        }
        return n;
    }

    /** Points that are letters in one of the two and not in the other, at the best place within two points. */
    private static int apart(Bitmap a, Bitmap b) {
        int least = Integer.MAX_VALUE;
        for (int dx = -2; dx <= 2; dx++) for (int dy = -1; dy <= 1; dy++) {
            int n = 0;
            for (int y = Math.round((Y - HALF) * H); y < (Y + HALF) * H; y++) for (int x = 0; x < W; x++) if (ink(a, x, y) != ink(b, x + dx, y + dy)) n++;
            least = Math.min(least, n);
        }
        return least;
    }

    /** What stands there; "nothing", or "?" when it is none of {@link #READS} for certain. */
    private String read(Bitmap b) {
        if (inked(b, false) < 15) return "nothing";
        int best = -1, least = Integer.MAX_VALUE, next = Integer.MAX_VALUE;
        for (int i = 0; i < plain.length; i++) {
            int n = apart(b, plain[i]);
            if (n < least) { next = least; least = n; best = i; } else next = Math.min(next, n);
        }
        return least * 1.4 < next ? READS[best] : "?";
    }

    private void reads(String step, String... want) throws Exception {
        String[] is = new String[AT.length];
        for (int i = 0; i < AT.length; i++) is[i] = read(t.see(AT[i], step));
        h.look.info(step + ": reads " + Arrays.toString(is));
        h.look.step(step, () -> {
            if (!Arrays.equals(want, is)) throw new AssertionError("reads " + Arrays.toString(is) + ", should be " + Arrays.toString(want));
        });
    }

    // ── the drawer ───────────────────────────────────────────────────────

    private View shown(String says) {
        View[] v = {null};
        Look.main(() -> v[0] = Look.firstIn((View) Look.get(h.a, "objectDrawer"), x -> Look.says(x, says, true)));
        return v[0];
    }

    private void open(long at) throws Exception {
        h.playhead(at);
        t.drawer(h.item("title"), 0.5f, Y, "Text");
    }

    /** The lit chips of the Timer rows are these; "" for one that is not there. */
    private void lit(String step, String... on) {
        h.look.step(step, () -> {
            List<String> is = new ArrayList<>();
            for (String s : new String[]{OFF, DOWN, UP, "This title", "Whole film", "Show or hide: Hours", MINUTES, SECONDS, "Frames", "Thousandths"}) {
                View v = shown(s);
                if (v != null && v.isSelected()) is.add(s);
            }
            h.look.info(step + ": lit " + is);
            if (!is.equals(Arrays.asList(on))) throw new AssertionError("lit are " + is + ", should be " + Arrays.asList(on));
        });
    }

    /** One press, one step. */
    private void press(String chip) {
        int had = h.steps();
        h.pressInDrawer(chip);
        Look.sleep(1200);
        if (h.steps() != had + 1) throw new AssertionError("\"" + chip + "\" made " + (h.steps() - had) + " steps");
    }

    private boolean typing() {
        return (Boolean) Look.call(Look.get(h.a, "overlayLayer"), "isEditingText");
    }

    /** The words, and all that is set on them letter by letter. */
    private String said() {
        TextOverlayItem o = h.item("title");
        return o.getText() + "|" + new com.google.gson.Gson().toJson(o.getStyleSpans()) + "|" + SavedTextLook.capture(o);
    }

    // ── the film ─────────────────────────────────────────────────────────

    /** What stands in the film's own pictures from one moment to another, one after the other. */
    private List<String> filmed(String film, long from, long to) {
        List<String> is = new ArrayList<>();
        MediaMetadataRetriever r = new MediaMetadataRetriever();
        try {
            if (film.startsWith("content:")) r.setDataSource(Look.app(), Uri.parse(film));
            else r.setDataSource(film.startsWith("file:") ? Uri.parse(film).getPath() : film);
            for (long frame = from * 30 / 1000; frame <= to * 30 / 1000; frame++) {
                Bitmap b = r.getFrameAtTime(frame * 1_000_000 / 30, MediaMetadataRetriever.OPTION_CLOSEST);
                is.add(frame * 1000 / 30 + " ms " + (b == null ? "no picture"
                        : read(Bitmap.createScaledBitmap(b.copy(Bitmap.Config.ARGB_8888, false), W, H, true))));
            }
        } finally {
            try { r.release(); } catch (Exception ignored) { }
        }
        return is;
    }

    private String filmAt(String film, long ms) {
        String s = filmed(film, ms, ms).get(0);
        return s.substring(s.indexOf("ms ") + 3);
    }

    @Test public void byHand() throws Exception {
        try (StateWalkMaskHand hand = new StateWalkMaskHand("walk-timer-hand")) {
            h = hand;
            t = new StateWalkTitleHand(h);
            FaditorProject digits = StateWalkMaskHand.film("plain digits", READS.length * 1000 + 1000);
            for (int i = 0; i < READS.length; i++) title(digits, "plain " + i, READS[i], 0xFFFFFFFF, i * 1000L, i * 1000L + 1000);
            words(digits, "full capitals", TextOverlayItem.CASE_ALL_CAPS, READS.length * 1000L, READS.length * 1000L + 1000);
            h.open(digits);
            for (int i = 0; i < READS.length; i++) plain[i] = t.see(i * 1000L + 500, "0-plain");
            plain[0] = t.see(500, "0-plain-again");   // the very first picture after opening is a little softer than all later ones
            capitals = t.see(READS.length * 1000L + 500, "0-full-capitals");
            h.look.step("0-the-plain-digits-are-told-apart", () -> {
                for (int i = 0; i < READS.length; i++) if (!READS[i].equals(read(plain[i]))) throw new AssertionError(READS[i] + " reads " + read(plain[i]));
            });

            FaditorProject p = StateWalkMaskHand.film("timer by hand", 13_000);
            words(p, "title", TextOverlayItem.CASE_SMALL_CAPS, 1000, 6000);
            h.open(p);
            Bitmap words = t.see(2500, "1-words");
            String before = said();
            h.look.step("1-small-capitals", () -> smallCapitals(words));

            open(2500);
            Look.main(() -> {
                View rows = Look.firstIn((View) Look.get(h.a, "objectDrawer"), x -> Look.says(x, OFF, true));
                if (rows != null) rows.requestRectangleOnScreen(new android.graphics.Rect(0, 0, rows.getWidth(), rows.getHeight()), true);
            });
            Look.sleep(1000);
            h.look.shot("drawer-words");
            boolean[] can = {true};
            h.look.step("1-the-drawer-makes-it-a-countdown", () -> {
                can[0] = false;
                press(DOWN);
                can[0] = true;
            });
            if (!can[0]) h.end();   // no way in: there is nothing further to walk
            h.look.shot("drawer-countdown");
            h.look.step("2-its-other-rows-came-into-view", () -> {
                for (String s : new String[]{"This title", MINUTES}) {
                    View v = shown(s);
                    android.graphics.Rect r = new android.graphics.Rect();
                    boolean[] whole = {false};
                    Look.main(() -> whole[0] = v != null && v.getGlobalVisibleRect(r) && r.height() == v.getHeight());
                    if (!whole[0]) throw new AssertionError("\"" + s + "\" is below the drawer's edge");
                }
            });
            lit("2-the-drawer-says-countdown", DOWN, "This title", MINUTES, SECONDS);
            h.look.step("2-no-clear-for-a-timer", () -> { if (shown(clear()) != null) throw new AssertionError("Clear is offered for digits"); });
            h.look.step("2-saved-looks-stay", () -> { if (shown(saveLook()) == null) throw new AssertionError("the saved looks are gone"); });
            h.look.step("2-no-words-box", () -> { if (typing()) throw new AssertionError("the words box still lies over the digits"); });

            // With the drawer open: Undo and Redo, and the drawer is drawn again.
            int now = h.steps();
            h.look.step("3-undo", () -> h.undoTo(now - 1));
            Look.sleep(1500);
            lit("3-undo-in-the-drawer", OFF);
            h.look.step("3-undo-words-box", () -> { if (!typing()) throw new AssertionError("the words cannot be typed in after Undo"); });
            h.look.step("3-redo", () -> h.redoTo(now));
            Look.sleep(1500);
            lit("3-redo-in-the-drawer", DOWN, "This title", MINUTES, SECONDS);
            reads("4-countdown", "0:05", "0:03", "0:01");

            // A double tap on the digits: the drawer, and nothing to type in.
            h.look.step("5-double-tap-no-typing", () -> {
                h.playhead(2500);
                h.choose(h.item("title").getId(), 0.5f, Y);
                Look.sleep(1500);
                h.touchPicture(0.5f, Y);
                Look.sleep(90);
                h.touchPicture(0.5f, Y);
                Look.sleep(3000);
                h.look.shot("double-tap");
                if (typing()) throw new AssertionError("a double tap offers the hidden words");
                if ((Boolean) Look.get(Look.get(h.a, "overlayLayer"), "imeActive")) throw new AssertionError("a double tap raised the keyboard");
            });
            h.letGo();

            open(2500);
            h.look.step("6-count-up", () -> press(UP));
            reads("6-counter", "0:00", "0:02", "0:04");
            open(2500);
            h.look.step("7-whole-film", () -> press("Whole film"));
            h.look.shot("drawer-clock");
            reads("7-clock", "0:01", "0:03", "0:05");

            h.leaveAndReopen();
            open(2500);
            lit("8-reopened-the-drawer-says-clock", UP, "Whole film", MINUTES, SECONDS);
            h.look.step("9-seconds-only", () -> press(MINUTES));
            h.look.step("9-the-last-one-stays", () -> {
                int had = h.steps();
                h.pressInDrawer(SECONDS);
                Look.sleep(1000);
                h.look.shot("the-last-one");
                if (h.steps() != had) throw new AssertionError("a refused press made a step");
            });
            lit("9-seconds-still-lit", UP, "Whole film", SECONDS);
            h.look.step("9-reads-seconds", () -> {
                String is = read(t.see(5500, "9-seconds"));
                if (!"5".equals(is)) throw new AssertionError("reads " + is + ", should be 5");
            });

            open(2500);
            h.look.step("10-countdown-of-the-title-again", () -> { press(MINUTES); press("This title"); press(DOWN); });

            // 10 seconds in one step: from 1 s to 11 s.
            h.look.step("11-ten-seconds-in-one-step", () -> {
                h.playhead(11_000);
                press(Look.app().getString(R.string.faditor_trim_end_here));
                TextOverlayItem o = h.item("title");
                h.look.info("the title is " + o.getStartMs() + "-" + o.getEndMs());
                if (o.getEndMs() - o.getStartMs() != 10_000) throw new AssertionError("it is " + (o.getEndMs() - o.getStartMs()) + " ms long");
            });
            for (long at : new long[]{1000, 2000, 10_967, 10_999, 11_000, 11_034}) {
                h.look.info("ten seconds, preview at " + at + " ms: " + read(t.see(at, "11-ten")));
            }
            h.look.step("11-preview-begins-at-ten", () -> {
                String is = read(t.see(1100, "11-begins"));
                if (!"0:10".equals(is)) throw new AssertionError("just after its start it reads " + is);
            });
            h.look.step("12-the-film", () -> {
                String film = h.export();
                h.look.info("ten seconds, the film's first pictures: " + filmed(film, 900, 1100));
                h.look.info("ten seconds, the film's change to the next: " + filmed(film, 1934, 2067));
                h.look.info("ten seconds, the film's last pictures: " + filmed(film, 9934, 10_067) + " " + filmed(film, 10_900, 11_100));
                for (long at : new long[]{1500, 4500, 10_500}) {
                    String is = filmAt(film, at), seen = read(t.see(at, "12-beside"));
                    h.look.info("at " + at + " ms the film reads " + is + ", the preview " + seen);
                    String want = "0:" + (at == 1500 ? "10" : "0" + (11 - (at - 500) / 1000));
                    if (!want.equals(is) || !want.equals(seen)) throw new AssertionError("at " + at + " ms the film reads " + is + ", the preview " + seen + ", should be " + want);
                }
            });

            // A saved look on a timer: the same digits, in the look's colour.
            FaditorProject other = StateWalkMaskHand.film("look", 1000);
            UserPresets.save(Look.app(), "textlook", LOOK, SavedTextLook.capture(title(other, "yellow", "x", YELLOW, 0, 1000)));
            try {
                open(2500);
                h.look.step("13-a-saved-look-dresses-the-digits", () -> {
                    int had = h.steps();
                    h.pressInDrawer(Look.app().getString(R.string.preset_row_chip_desc, LOOK));
                    Look.sleep(2000);
                    Bitmap b = t.see(2500, "13-yellow");
                    String is = read(b);
                    int white = inked(b, true), all = inked(b, false);
                    h.look.info("the look on: reads " + is + ", white " + white + " of " + all + " points, " + (h.steps() - had) + " step(s)");
                    if (!"0:09".equals(is) || white > all / 10) throw new AssertionError("reads " + is + ", white " + white + " of " + all);
                    if (h.steps() != had + 1) throw new AssertionError("a saved look made " + (h.steps() - had) + " steps");
                    h.undoTo(had);
                });
            } finally { UserPresets.delete(Look.app(), "textlook", LOOK); }

            // Off: the words, each letter as it was, and what the drawer has for words.
            open(2500);
            h.look.step("14-off", () -> press(OFF));
            h.look.shot("drawer-off");
            lit("14-the-drawer-says-off", OFF);
            h.look.step("14-clear-and-saved-looks-are-back", () -> {
                if (shown(clear()) == null) throw new AssertionError("no Clear");
                if (shown(saveLook()) == null) throw new AssertionError("no saved looks");
                if (!typing()) throw new AssertionError("the words cannot be typed in");
            });
            asBefore("14-the-words-are-back", before, words);
            h.leaveAndReopen();
            asBefore("15-reopened-as-words", before, words);
            open(2500);
            lit("15-reopened-the-drawer-says-off", OFF);
            h.end();
        }
    }

    private void asBefore(String step, String before, Bitmap words) {
        h.look.step(step, () -> {
            if (!before.equals(said())) throw new AssertionError("was " + before + ", is " + said());
            Bitmap b = t.see(2500, step);
            double off = StateWalkMaskHand.off(b, words);
            h.look.info(step + ": the picture differs on " + StateWalkTitleHand.pct(off));
            if (off > 0.004) throw new AssertionError("the picture differs on " + StateWalkTitleHand.pct(off));
            smallCapitals(b);
        });
    }

    /** Not the same words in full capitals. */
    private void smallCapitals(Bitmap b) {
        if (!TextOverlayItem.CASE_SMALL_CAPS.equals(h.item("title").getTextCase())) throw new AssertionError("the case is " + h.item("title").getTextCase());
        double off = StateWalkMaskHand.off(b, capitals);
        h.look.info("beside full capitals the picture differs on " + StateWalkTitleHand.pct(off));
        if (off < 0.01) throw new AssertionError("they are full capitals: differs on " + StateWalkTitleHand.pct(off));
    }

    private static String clear() { return Look.app().getString(R.string.faditor_text_selection_clear); }

    private static String saveLook() { return Look.app().getString(R.string.preset_row_save); }
}
