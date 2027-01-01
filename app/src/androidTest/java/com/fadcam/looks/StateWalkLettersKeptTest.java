package com.fadcam.looks;

import android.graphics.Rect;
import android.os.SystemClock;
import android.view.accessibility.AccessibilityWindowInfo;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.widget.EditText;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.model.TextOverlayItem;

import org.junit.Test;
import org.junit.runner.RunWith;

/**
 * STATE walk (STU-lettercost): 30 letters typed one by one into a title of 500 small capitals are all in it, each in its place: in the
 * field, in the title and after the drawer's pictures have been made anew. By the field's own connection, and by taps on the keyboard.
 */
@RunWith(AndroidJUnit4.class)
public final class StateWalkLettersKeptTest {
    private static String words() {
        StringBuilder b = new StringBuilder("Hill lane");
        while (b.length() < 500) b.append(" The Wide River Runs");
        return b.toString();
    }

    private static String[] both(EditText e, TextOverlayItem o) {
        String[] is = new String[2];
        Look.main(() -> {
            is[0] = e.getText().toString();
            is[1] = o.getText();
        });
        return is;
    }

    /** Until the field has not changed for three seconds. */
    private static void quiet(EditText e, TextOverlayItem o) {
        String was = null;
        for (long since = SystemClock.uptimeMillis(), until = since + 60_000; SystemClock.uptimeMillis() < until; Look.sleep(200)) {
            String is = both(e, o)[0];
            if (!is.equals(was)) { was = is; since = SystemClock.uptimeMillis(); }
            else if (SystemClock.uptimeMillis() - since > 3000) return;
        }
    }

    private static void same(StateWalkMaskHand h, String name, EditText e, TextOverlayItem o, String should) {
        quiet(e, o);
        String[] is = both(e, o);
        h.look.step(name, () -> {
            int at = 0;
            while (at < Math.min(is[0].length(), should.length()) && is[0].charAt(at) == should.charAt(at)) at++;
            h.look.info(name + ": the field has " + is[0].length() + " letters, the title " + is[1].length() + ", should be " + should.length() + "; the same up to " + at
                    + "; from there is \"" + is[0].substring(Math.max(0, at - 10), Math.min(is[0].length(), at + 50)) + "\", should be \"" + should.substring(Math.max(0, at - 10), Math.min(should.length(), at + 50)) + "\"");
            if (!is[0].equals(should)) throw new AssertionError("the field has lost or changed letters from " + at + " on");
            if (!is[1].equals(should)) throw new AssertionError("the title is not what the field says: " + is[1].length() + " letters");
        });
    }

    @Test public void allAreThere() throws Exception {
        try (StateWalkMaskHand h = new StateWalkMaskHand("walk-letters-kept")) {
            StateWalkTitleHand t = new StateWalkTitleHand(h);
            com.fadcam.ui.faditor.model.FaditorProject p = StateWalkTitleHand.films("letters kept", 0.86f, 0.18f, 500, 5500);
            t.f.ownFilms();
            h.open(p);
            Look.sleep(2000);
            TextOverlayItem o = t.addTitle(500, "Hill lane");
            Look.main(() -> {
                o.setText(words());
                o.setSizeFraction(0.035f);
                o.setWrapEm(24f);
                o.setTextCase(TextOverlayItem.CASE_SMALL_CAPS);
            });
            Look.call(h.a, "refreshOverlayPreview");
            Look.sleep(1500);
            h.playhead(600);
            t.drawer(o, 0.5f, 0.5f, "Text");
            Look.sleep(1500);
            h.touchPicture(0.5f, 0.5f);
            Look.sleep(3000);
            EditText e = (EditText) Look.get(Look.get(h.a, "overlayLayer"), "textEditor");
            if (e == null) throw new AssertionError("NOT TRIED: no words to type in");

            String letters = "abcdefghijklmnopqrstuvwxyzabcd";
            for (int at : new int[]{-1, 250}) {
                String had = both(e, o)[0];
                int from = at < 0 ? had.length() : at;
                InputConnection[] keys = new InputConnection[1];
                Look.main(() -> {
                    keys[0] = e.onCreateInputConnection(new EditorInfo());
                    e.setSelection(from);
                });
                Look.sleep(1000);
                for (int i = 0; i < letters.length(); i++) {
                    String one = letters.substring(i, i + 1);
                    // In one turn: between two, the keyboard marks the word again, and the letter would take its place.
                    Look.main(() -> { keys[0].finishComposingText(); keys[0].commitText(one, 1); });
                    Look.sleep(120);
                }
                same(h, at < 0 ? "by-the-field-at-the-end" : "by-the-field-in-the-middle", e, o, had.substring(0, from) + letters + had.substring(from));
            }

            // The keyboard itself, its middle row: a to l.
            Rect board = new Rect();
            for (AccessibilityWindowInfo w : Look.ins().getUiAutomation().getWindows()) if (w.getType() == AccessibilityWindowInfo.TYPE_INPUT_METHOD) w.getBoundsInScreen(board);
            h.look.info("the keyboard is at " + board);
            String row = "asdfghjkl";
            int wide = h.a.getResources().getDisplayMetrics().widthPixels;
            float high = 1790f / 1080 * wide;
            for (int at : new int[]{-1, 300}) {
                String had = both(e, o)[0];
                // After a space the keyboard begins a word of its own.
                int from = at < 0 ? had.length() : had.indexOf(' ', at) + 1;
                Look.main(() -> e.setSelection(from));
                Look.sleep(2500);
                StringBuilder typed = new StringBuilder();
                for (int i = 0; i < 30; i++) {
                    int k = i * 4 % 9;
                    Look.tapAt((113f + 106.9f * k) / 1080 * wide, high);
                    typed.append(row.charAt(k));
                    Look.sleep(150);
                }
                h.look.shot(at < 0 ? "tapped-at-the-end" : "tapped-in-the-middle");
                same(h, at < 0 ? "by-taps-at-the-end" : "by-taps-in-the-middle", e, o, had.substring(0, from) + typed + had.substring(from));
            }
            h.end();
        }
    }
}
