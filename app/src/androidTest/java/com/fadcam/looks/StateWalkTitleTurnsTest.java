package com.fadcam.looks;

import android.os.SystemClock;
import android.view.View;
import android.widget.EditText;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.TextOverlayItem;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * MEASURE, not to land (STU-longtitle): words typed into a title, then Undo, in one app on one machine, the letters told to the editor as before
 * and as now, in mixed order. How long a letter takes, and how long from Undo until the preview's picture has the title.
 */
@RunWith(AndroidJUnit4.class)
@org.junit.FixMethodOrder(org.junit.runners.MethodSorters.NAME_ASCENDING)
public final class StateWalkTitleTurnsTest {
    /** Each way once to warm up, then ten times each: b as before, n as now. */
    private static final String ORDER = "bn" + "nbbnbnnbnbbnnbbnbnnb";

    private static Field field(String name) throws Exception {
        Field f = Class.forName("com.fadcam.ui.faditor.overlay.DrawnLetters").getDeclaredField(name);
        f.setAccessible(true);
        return f;
    }

    private static final class Told {
        final List<Double> letter = new ArrayList<>(), picture = new ArrayList<>(), nowhere = new ArrayList<>();
    }

    private static String line(List<Double> of) {
        List<Double> s = new ArrayList<>(of);
        Collections.sort(s);
        StringBuilder all = new StringBuilder();
        for (double d : of) all.append(' ').append(Math.round(d));
        return s.isEmpty() ? "none" : "middle " + Math.round((s.get((s.size() - 1) / 2) + s.get(s.size() / 2)) / 2) + ", slowest " + Math.round(s.get(s.size() - 1)) + ", of" + all;
    }

    private static void turns(String as, boolean long_) throws Exception {
        Field before = field("today");
        try (StateWalkMaskHand h = new StateWalkMaskHand("walk-title-turns-" + as)) {
            StateWalkTitleHand t = new StateWalkTitleHand(h);
            FaditorProject p = StateWalkTitleHand.films("title turns " + as, 0.86f, 0.18f, 500, 5500);
            t.f.ownFilms();
            h.open(p);
            TextOverlayItem o = t.addTitle(500, "Hill lane");
            if (long_) {
                StringBuilder words = new StringBuilder("Hill lane");
                while (words.length() < 500) words.append(" The Wide River Runs");
                Look.main(() -> {
                    o.setText(words.toString());
                    o.setSizeFraction(0.035f);
                    o.setWrapEm(24f);
                    o.setTextCase(TextOverlayItem.CASE_SMALL_CAPS);
                });
                Look.call(h.a, "refreshOverlayPreview");
                Look.sleep(1500);
            }
            String was = o.getText();
            h.playhead(600);
            t.drawer(o, 0.5f, 0.5f, "Text");
            Look.sleep(2500);
            int[] full = {0};
            Look.main(() -> full[0] = new StateWalkTitleFramesTest.Frames(h, o.getId(), 1, 0.35f, 0.72f).words());
            h.look.step("the-preview-draws-it", () -> { if (full[0] < 60) throw new AssertionError("NOT TRIED: the preview's picture has " + full[0] + " white points"); });
            Told[] told = {new Told(), new Told()};
            List<Double> frames = new ArrayList<>();
            View undo = h.a.findViewById(R.id.btn_undo);
            int not = 0;
            for (int turn = 0; turn < ORDER.length(); turn++) {
                boolean asBefore = ORDER.charAt(turn) == 'b';
                before.setBoolean(null, asBefore);
                // The editor is made anew at the next change, and only then goes the new way: one letter and its Undo first.
                h.touchPicture(0.5f, 0.5f);
                Look.sleep(1500);
                Look.ins().sendStringSync("x");
                Look.sleep(1000);
                for (int i = 0; i < 10 && !o.getText().equals(was); i++) { Look.main(undo::performClick); Look.sleep(600); }
                Look.sleep(2000);
                int b0 = field("askedToday").getInt(null), n0 = field("askedNew").getInt(null);
                h.touchPicture(0.5f, 0.5f);
                Look.sleep(2000);
                Look.main(() -> { EditText e = (EditText) Look.get(Look.get(h.a, "overlayLayer"), "textEditor"); e.setSelection(e.length()); });
                long typing = SystemClock.uptimeMillis();
                Look.ins().sendStringSync(" My Mill");
                double letter = (SystemClock.uptimeMillis() - typing) / 8.0;
                Look.sleep(2500);
                boolean[] typed = {false};
                int[] left = {0};
                Look.main(() -> {
                    typed[0] = o.getText().equals(was + " My Mill");
                    left[0] = new StateWalkTitleFramesTest.Frames(h, o.getId(), 1, 0.35f, 0.72f).words();
                });
                long from = SystemClock.uptimeMillis();
                StateWalkTitleFramesTest.Frames f = new StateWalkTitleFramesTest.Frames(h, o.getId(), full[0], 0.35f, 0.72f).start();
                long[] pressed = {0};
                Look.main(() -> { pressed[0] = SystemClock.uptimeMillis(); undo.performClick(); });
                int[] has = {0};
                for (int i = 0; i < 60 && has[0] < 5; i++) { Look.sleep(200); Look.main(() -> has[0] = f.chained); }
                Look.sleep(300);
                f.stop(h, "turn " + turn);
                int bn = field("askedToday").getInt(null) - b0, nn = field("askedNew").getInt(null) - n0;
                // "chain 41 (1230-2040 ms), ": the first frame in which the preview's picture had it.
                java.util.regex.Matcher c = java.util.regex.Pattern.compile("chain (\\d+) \\((\\d+)-(\\d+) ms\\)").matcher(f.said);
                java.util.regex.Matcher w = java.util.regex.Pattern.compile("NONE \\d+ \\((\\d+)-(\\d+) ms\\)").matcher(f.said);
                double picture = c.find() ? Double.parseDouble(c.group(2)) - (pressed[0] - from) : -1, nowhere = 0;
                if (picture >= 0) frames.add((Double.parseDouble(c.group(3)) - Double.parseDouble(c.group(2))) / Integer.parseInt(c.group(1)));
                while (w.find()) nowhere += Double.parseDouble(w.group(2)) - Double.parseDouble(w.group(1));
                boolean good = typed[0] && left[0] <= full[0] / 3 && picture >= 0 && (asBefore ? bn > 0 && nn == 0 : nn > 0 && bn == 0);
                h.look.info(String.format(java.util.Locale.ROOT, "turn %d, %s: a letter %.0f ms, Undo to the picture %.0f ms, nowhere %.0f ms%s; typed %b, left %d of %d, asked before %d now %d",
                        turn, asBefore ? "before" : "now", letter, picture, nowhere, turn < 2 ? " (warming up)" : good ? "" : " NOT COUNTED", typed[0], left[0], full[0], bn, nn));
                if (turn >= 2 && good) {
                    Told k = told[asBefore ? 0 : 1];
                    k.letter.add(letter);
                    k.picture.add(picture);
                    k.nowhere.add(nowhere);
                } else if (turn >= 2) not++;
                for (int i = 0; i < 10 && !o.getText().equals(was); i++) { Look.main(undo::performClick); Look.sleep(600); }
                Look.sleep(1500);
            }
            for (int k = 0; k < 2; k++) {
                String who = (k == 0 ? "BEFORE" : "NOW") + ", " + told[k].picture.size() + " turns, ";
                h.look.info(who + "Undo to the picture, ms: " + line(told[k].picture));
                h.look.info(who + "nowhere, ms: " + line(told[k].nowhere));
                h.look.info(who + "a letter, ms: " + line(told[k].letter));
            }
            h.look.info("one frame of the preview then, ms: " + line(frames) + "; not counted " + not);
            h.look.step("eight-of-each", () -> { if (Math.min(told[0].picture.size(), told[1].picture.size()) < 8) throw new AssertionError("NOT TRIED: too few turns counted"); });
            h.end();
        } finally { before.setBoolean(null, false); }
    }

    @Test public void aShortTitle() throws Exception { turns("short", false); }

    @Test public void fiveHundredLetters() throws Exception { turns("long", true); }
}