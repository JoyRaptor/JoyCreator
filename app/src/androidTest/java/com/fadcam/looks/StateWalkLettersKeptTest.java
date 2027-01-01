package com.fadcam.looks;

import android.app.Dialog;
import android.os.ParcelFileDescriptor;
import android.os.SystemClock;
import android.text.Editable;
import android.text.Selection;
import android.text.SpanWatcher;
import android.text.Spannable;
import android.text.Spanned;
import android.text.TextWatcher;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.widget.EditText;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.model.TextOverlayItem;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * STATE walk (STU-lettercost): 30 letters typed one by one into a title of 500 small capitals are all in it, each in its place: in the
 * field and in the title. By the field's own connection, and by taps on the keyboard, calmly, 0.7 s after the cursor was moved, and with the
 * cursor moved out of a word just typed; in a short title too, and in a plain field of Android's beside it.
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
            is[1] = o == null ? is[0] : o.getText();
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
                    + "; from there is \"" + is[0].substring(Math.max(0, at - 10), Math.min(is[0].length(), at + 80)) + "\", should be \"" + should.substring(Math.max(0, at - 10), Math.min(should.length(), at + 80)) + "\"");
            if (!is[0].equals(should)) throw new AssertionError("the field has lost or changed letters from " + at + " on");
            if (!is[1].equals(should)) throw new AssertionError("the title is not what the field says: " + is[1].length() + " letters");
        });
    }

    /** Who changes the words or moves the cursor of a field: the keyboard's connection, or a line of the app's. */
    private static final class Ear implements TextWatcher, SpanWatcher {
        final Map<String, Integer> who = new TreeMap<>();

        private void note(String what) {
            String by = null;
            boolean keyboard = false;
            for (StackTraceElement f : Thread.currentThread().getStackTrace()) {
                if (f.getClassName().contains("InputConnection")) { keyboard = true; break; }
                if (by == null && (f.getClassName().startsWith("com.fadcam.") || f.getClassName().startsWith("cc.joycreator.")) && !f.getClassName().contains(".looks."))
                    by = f.getClassName().substring(f.getClassName().lastIndexOf('.') + 1) + "." + f.getMethodName() + ":" + f.getLineNumber();
            }
            who.merge(what + " by " + (by != null ? by + (keyboard ? " within the keyboard's letter" : "") : keyboard ? "the keyboard" : "Android or the walk"), 1, Integer::sum);
        }

        @Override public void beforeTextChanged(CharSequence s, int at, int before, int count) { }
        @Override public void onTextChanged(CharSequence s, int at, int before, int count) { note(at == 0 && count == s.length() ? "all the words" : "letters"); }
        @Override public void afterTextChanged(Editable s) { }
        @Override public void onSpanAdded(Spannable text, Object what, int start, int end) { }
        @Override public void onSpanRemoved(Spannable text, Object what, int start, int end) { }
        @Override public void onSpanChanged(Spannable text, Object what, int a, int b, int c, int d) { if (what == Selection.SELECTION_END) note("cursor"); }
    }

    /** How often a field was given to the keyboard anew since it started. */
    private static int givenAnew() throws Exception {
        try (java.io.InputStream in = new ParcelFileDescriptor.AutoCloseInputStream(Look.ins().getUiAutomation().executeShellCommand("dumpsys input_method"))) {
            java.io.ByteArrayOutputStream all = new java.io.ByteArrayOutputStream();
            byte[] b = new byte[8192];
            for (int n; (n = in.read(b)) > 0; ) all.write(b, 0, n);
            Matcher m = Pattern.compile("mCurSeq=(\\d+)").matcher(all.toString());
            return m.find() ? Integer.parseInt(m.group(1)) : -1;
        }
    }

    /** A title in small capitals, opened to type in. */
    private static EditText opened(StateWalkMaskHand h, TextOverlayItem[] own, String words) throws Exception {
        StateWalkTitleHand t = new StateWalkTitleHand(h);
        h.open(StateWalkTitleHand.films("letters kept", 0.86f, 0.18f, 500, 5500));
        Look.sleep(2000);
        TextOverlayItem o = own[0] = t.addTitle(500, "Hill lane");
        Look.main(() -> {
            o.setText(words);
            if (words.length() > 100) o.setSizeFraction(0.035f);
            o.setWrapEm(24f);
            o.setTextCase(TextOverlayItem.CASE_SMALL_CAPS);
        });
        Look.call(h.a, "refreshOverlayPreview");
        Look.sleep(1500);
        h.playhead(600);
        t.drawer(o, 0.5f, 0.5f, "Text");
        Look.sleep(1500);
        h.touchPicture(0.5f, 0.5f);
        Look.sleep(8000);
        EditText e = (EditText) Look.get(Look.get(h.a, "overlayLayer"), "textEditor");
        if (e == null) throw new AssertionError("NOT TRIED: no words to type in");
        return e;
    }

    /** {@code n} taps on the keyboard's middle row, a to l; what should have come of them. */
    private static String tap(StateWalkMaskHand h, int n) {
        int wide = h.a.getResources().getDisplayMetrics().widthPixels;
        StringBuilder typed = new StringBuilder();
        for (int i = 0; i < n; i++) {
            int k = i * 4 % 9;
            Look.tapAt((113f + 106.9f * k) / 1080 * wide, 1790f / 1080 * wide);
            typed.append("asdfghjkl".charAt(k));
            Look.sleep(150);
        }
        return typed.toString();
    }

    /** The cursor is put to the word after {@code at} (-1: the end), and {@code wait} ms later 30 keys are tapped; with {@code word}, six at the end before, and the cursor is moved out of them at once. */
    private static void tapped(StateWalkMaskHand h, String name, EditText e, TextOverlayItem o, int at, long wait, boolean word) throws Exception {
        String start = both(e, o)[0];
        if (word) {
            Look.main(() -> e.setSelection(start.length()));
            Look.sleep(6000);
        }
        Ear ear = new Ear();
        Look.main(() -> {
            e.addTextChangedListener(ear);
            e.getText().setSpan(ear, 0, e.length(), Spanned.SPAN_INCLUSIVE_INCLUSIVE);
        });
        int given = givenAnew();
        String had = word ? start + tap(h, 6) : start;
        if (word) {
            // The letters themselves are in, the word is still the keyboard's.
            for (long t = SystemClock.uptimeMillis(); both(e, o)[0].length() < had.length() && SystemClock.uptimeMillis() - t < 10_000; ) Look.sleep(20);
            int[] held = new int[2];
            Look.main(() -> {
                held[0] = android.view.inputmethod.BaseInputConnection.getComposingSpanStart(e.getText());
                held[1] = android.view.inputmethod.BaseInputConnection.getComposingSpanEnd(e.getText());
            });
            h.look.info(name + ": the keyboard holds the word at " + held[0] + "-" + held[1] + " as the cursor is moved away");
        }
        int from = at < 0 ? had.length() : had.indexOf(' ', at) + 1;
        Look.main(() -> e.setSelection(Math.min(from, e.length())));
        Look.sleep(wait);
        String typed = tap(h, 30);
        quiet(e, o);
        Look.main(() -> {
            e.removeTextChangedListener(ear);
            e.getText().removeSpan(ear);
        });
        h.look.info(name + ": " + ear.who + "; the field was given to the keyboard anew " + (givenAnew() - given) + " times");
        h.look.shot(name);
        if (both(e, o)[0].equals(start)) h.look.step(name + "-tried", () -> { throw new AssertionError("NOT TRIED: no letter came in, the keyboard is not where it is tapped"); });
        same(h, name, e, o, had.substring(0, from) + typed + had.substring(from));
        Look.sleep(12_000);     // until the keyboard has done with it
    }

    /** What decides comes first: the calm case at the end, then the hurry. */
    private static void allWays(StateWalkMaskHand h, String in, EditText e, TextOverlayItem o, int middle) throws Exception {
        tapped(h, in + "-calm-at-the-end", e, o, -1, 6000, false);
        tapped(h, in + "-hurry-in-the-middle", e, o, middle, 700, false);
        tapped(h, in + "-hurry-at-the-end", e, o, -1, 700, false);
        tapped(h, in + "-hurry-out-of-a-word", e, o, middle, 700, true);
    }

    @Test public void aLongTitle() throws Exception {
        try (StateWalkMaskHand h = new StateWalkMaskHand("walk-letters-long")) {
            TextOverlayItem[] o = new TextOverlayItem[1];
            EditText e = opened(h, o, words());
            allWays(h, "long", e, o[0], 250);
            h.end();
        }
    }

    @Test public void aShortTitle() throws Exception {
        try (StateWalkMaskHand h = new StateWalkMaskHand("walk-letters-short")) {
            TextOverlayItem[] o = new TextOverlayItem[1];
            EditText e = opened(h, o, "Hill lane by the river");
            allWays(h, "short", e, o[0], 6);
            h.end();
        }
    }

    /** Nothing of ours in it: what the keyboard itself does on this machine. */
    @Test public void aPlainField() throws Exception {
        try (StateWalkMaskHand h = new StateWalkMaskHand("walk-letters-plain")) {
            h.open(StateWalkTitleHand.films("letters plain", 0.86f, 0.18f, 500, 5500));
            Look.sleep(2000);
            EditText[] e = new EditText[1];
            Dialog[] d = new Dialog[1];
            Look.main(() -> {
                e[0] = new EditText(h.a);
                e[0].setText(words());
                d[0] = new Dialog(h.a);
                d[0].setContentView(e[0], new ViewGroup.LayoutParams(800, 600));
                d[0].show();
                e[0].requestFocus();
            });
            Look.sleep(1500);
            Look.main(() -> h.a.getSystemService(android.view.inputmethod.InputMethodManager.class).showSoftInput(e[0], 0));
            Look.sleep(8000);
            allWays(h, "plain", e[0], null, 250);
            Look.main(d[0]::dismiss);
            h.end();
        }
    }

    @Test public void throughTheField() throws Exception {
        try (StateWalkMaskHand h = new StateWalkMaskHand("walk-letters-kept")) {
            TextOverlayItem[] o = new TextOverlayItem[1];
            EditText e = opened(h, o, words());
            String letters = "abcdefghijklmnopqrstuvwxyzabcd";
            for (int at : new int[]{-1, 250}) {
                String had = both(e, o[0])[0];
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
                same(h, at < 0 ? "by-the-field-at-the-end" : "by-the-field-in-the-middle", e, o[0], had.substring(0, from) + letters + had.substring(from));
            }
            h.end();
        }
    }
}
