package com.fadcam.looks;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.text.Editable;
import android.text.Spanned;
import android.text.TextWatcher;
import android.text.style.BackgroundColorSpan;
import android.text.style.CharacterStyle;
import android.text.style.MetricAffectingSpan;
import android.text.style.SuggestionSpan;
import android.text.style.UnderlineSpan;
import android.util.Log;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.widget.EditText;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.looks.StateWalkTitleEdgeTest.Typing;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.StyleSpan;
import com.fadcam.ui.faditor.model.TextOverlayItem;
import com.fadcam.ui.faditor.model.TextStyleResolver;
import com.fadcam.ui.faditor.overlay.TextBoxRenderer;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * STATE walk (STU-longtitle, second step): the editor over a title tells its layout the fonts as it asks, and its text holds none. Typing in
 * long small capitals is quick; the keyboard's own marks, its composed and corrected words, a font taken off and Undo go on as they did.
 * After each the cursor stands at every letter where it does in an editor opened anew.
 */
@RunWith(AndroidJUnit4.class)
public final class StateWalkLongTitleTest {
    private static final String WORDS = "The wide River runs Past a mill, by Hill lane";
    private static final String[] CASES = {TextOverlayItem.CASE_NONE, TextOverlayItem.CASE_ALL_CAPS, TextOverlayItem.CASE_SMALL_CAPS, TextOverlayItem.CASE_CAPITALIZE_FIRST};

    private static void none(List<String> wrong) {
        if (!wrong.isEmpty()) throw new AssertionError(wrong.size() + ": " + String.join("; ", wrong));
    }

    private static void asNew(List<String> wrong, String what, Typing t) throws Exception {
        t.stand();
        String off = t.unlikeNew();
        if (off != null) wrong.add(what + ": " + off);
    }

    /** Who asks the layout's text for marks gets the text's own, in the order the text gives them; the fonts only who asks for fonts or for all. */
    @Test public void whoAsksGetsWhatLiesThere() throws Exception {
        List<String> wrong = new ArrayList<>();
        StateWalkTitleEdgeTest.onMain(() -> {
            Typing t = new Typing(StateWalkTitleEdgeTest.styled(WORDS, TextOverlayItem.CASE_SMALL_CAPS, true), true);
            Editable e = t.e.getText();
            e.setSpan(new UnderlineSpan(), 4, 8, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE | Spanned.SPAN_COMPOSING);
            e.setSpan(new BackgroundColorSpan(Color.RED), 2, 20, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE | (5 << Spanned.SPAN_PRIORITY_SHIFT));
            e.setSpan(new SuggestionSpan(t.e.getContext(), new String[]{"rover"}, SuggestionSpan.FLAG_MISSPELLED), 9, 14, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            t.stand();
            MetricAffectingSpan[] held = e.getSpans(0, e.length(), MetricAffectingSpan.class);
            if (held.length > 0) wrong.add("the text itself holds " + held.length + " fonts: each costs a new layout as one types");
            Spanned asked = (Spanned) t.e.getLayout().getText();
            for (int[] at : new int[][]{{0, WORDS.length()}, {5, 5}, {9, 14}, {20, 30}}) {
                for (Class<?> kind : new Class<?>[]{Object.class, CharacterStyle.class, UnderlineSpan.class, BackgroundColorSpan.class, SuggestionSpan.class, MetricAffectingSpan.class}) {
                    Object[] own = e.getSpans(at[0], at[1], kind), all = asked.getSpans(at[0], at[1], kind);
                    boolean fonts = kind.isAssignableFrom(MetricAffectingSpan.class);
                    List<Object> rest = new ArrayList<>(Arrays.asList(all));
                    int extra = 0;
                    for (Object o : all) if (o instanceof MetricAffectingSpan) { rest.remove(o); extra++; }
                    String where = kind.getSimpleName() + " from " + at[0] + " to " + at[1];
                    if (!rest.equals(Arrays.asList(own))) wrong.add(where + ": " + rest + ", the text has " + Arrays.asList(own));
                    if (!fonts && extra > 0) wrong.add(where + ": " + extra + " fonts nobody asked for");
                    if (fonts && extra == 0) wrong.add(where + ": no font");
                    for (Object o : all) if (asked.getSpanStart(o) < 0 || asked.getSpanEnd(o) < asked.getSpanStart(o)) wrong.add(where + ": " + o + " lies nowhere");
                }
            }
            for (int i = 0; i < WORDS.length(); ) {
                int next = asked.nextSpanTransition(i, WORDS.length(), MetricAffectingSpan.class);
                if (next <= i) { wrong.add("no next font after letter " + i); break; }
                if (asked.getSpans(i, next, MetricAffectingSpan.class).length != 1) wrong.add("letters " + i + " to " + next + " have " + asked.getSpans(i, next, MetricAffectingSpan.class).length + " fonts");
                i = next;
            }
        });
        none(wrong);
    }

    /** The keyboard composes a word, puts another in its place and takes letters away, where one font ends and the next begins. */
    @Test public void theKeyboardsOwnWords() throws Exception {
        List<String> wrong = new ArrayList<>();
        for (String how : CASES) StateWalkTitleEdgeTest.onMain(() -> {
            Typing t = new Typing(StateWalkTitleEdgeTest.styled(WORDS, how, true), true);
            t.e.addTextChangedListener(new TextWatcher() {      // as the drawer does it
                @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { TextStyleResolver.adjustForEdit(t.o.getOrCreateStyleSpans(), start, count, after); }
                @Override public void onTextChanged(CharSequence s, int start, int before, int count) { }
                @Override public void afterTextChanged(Editable s) { t.o.setText(s.toString()); }
            });
            InputConnection keys = t.e.onCreateInputConnection(new EditorInfo());
            if (keys == null) throw new AssertionError("NOT TRIED: the editor takes no keyboard");
            int edge = WORDS.length() / 5;
            t.e.setSelection(edge);
            for (String part : new String[]{" w", " wi", " wim", " wimd"}) {
                keys.setComposingText(part, 1);
                asNew(wrong, how + ", composing \"" + part + "\"", t);
            }
            keys.commitText(" Wind ", 1);
            asNew(wrong, how + ", put right to Wind", t);
            if (!t.o.getText().equals(WORDS.substring(0, edge) + " Wind " + WORDS.substring(edge))) wrong.add(how + ": the title says \"" + t.o.getText() + "\"");
            int two = t.e.length() * 2 / 5;
            keys.setComposingRegion(two - 3, two + 3);
            asNew(wrong, how + ", a word taken up again", t);
            keys.setComposingText("Mmm\u00dfiW", 1);
            asNew(wrong, how + ", another in its place", t);
            keys.finishComposingText();
            asNew(wrong, how + ", done with it", t);
            keys.deleteSurroundingText(4, 2);
            asNew(wrong, how + ", letters taken away", t);
            t.e.setSelection(0, t.e.length());
            keys.commitText("New", 1);
            asNew(wrong, how + ", all replaced", t);
        });
        none(wrong);
    }

    /** With the drawer open: a font taken off a part and put on, the whole title's font, capitals on and off, a part bold. No word changes. */
    @Test public void fontsAndCasesComeAndGo() throws Exception {
        List<String> wrong = new ArrayList<>();
        StateWalkTitleEdgeTest.onMain(() -> {
            Typing t = new Typing(StateWalkTitleEdgeTest.styled(WORDS, TextOverlayItem.CASE_NONE, true), true);
            List<StyleSpan> parts = t.o.getOrCreateStyleSpans();
            StyleSpan second = parts.get(1);
            parts.remove(1);
            asNew(wrong, "the second font taken off", t);
            parts.add(1, second);
            asNew(wrong, "the second font put on", t);
            second.fontFamily = "serif";
            asNew(wrong, "another second font", t);
            second.bold = true;
            asNew(wrong, "the second part bold", t);
            t.o.setFontFamily("serif");
            asNew(wrong, "the title's own font changed", t);
            for (String how : new String[]{TextOverlayItem.CASE_ALL_CAPS, TextOverlayItem.CASE_NONE, TextOverlayItem.CASE_SMALL_CAPS, TextOverlayItem.CASE_CAPITALIZE_FIRST, TextOverlayItem.CASE_SMALL_CAPS, TextOverlayItem.CASE_NONE}) {
                t.o.setTextCase(how);
                asNew(wrong, "case " + how, t);
            }
            parts.clear();
            asNew(wrong, "all parts as the title", t);
            t.o.setTextCase(TextOverlayItem.CASE_SMALL_CAPS);
            asNew(wrong, "one font, small capitals", t);
            t.o.setFontFamily("mono_bold");
            asNew(wrong, "one other font, small capitals", t);
        });
        none(wrong);
    }

    /** Words typed into a title in small capitals with the drawer open, and Undo: the cursor stands on the words that are back. */
    @Test public void undoWithTheDrawerOpen() throws Exception {
        try (StateWalkMaskHand h = new StateWalkMaskHand("walk-long-title")) {
            StateWalkTitleHand t = new StateWalkTitleHand(h);
            FaditorProject p = StateWalkTitleHand.films("long title", 0.86f, 0.18f, 500, 5500);
            t.f.ownFilms();
            h.open(p);
            TextOverlayItem o = t.addTitle(500, "Hill lane");
            h.playhead(600);
            t.drawer(o, 0.5f, 0.5f, "Text");
            Look.main(() -> { o.setTextCase(TextOverlayItem.CASE_SMALL_CAPS); o.setFontFamily("serif"); });
            Look.call(h.a, "refreshOverlayPreview");
            h.touchPicture(0.5f, 0.5f);
            Look.sleep(2500);
            Look.main(() -> { EditText e = (EditText) Look.get(Look.get(h.a, "overlayLayer"), "textEditor"); e.setSelection(e.length()); });
            t.type(" My Mill");
            h.look.step("typed", () -> {
                if (!"Hill lane My Mill".equals(o.getText())) throw new AssertionError("NOT TRIED: the title says \"" + o.getText() + "\"");
                String off = StateWalkTitleEdgeTest.caretOff(h, o);
                if (off != null) throw new AssertionError(off);
            });
            h.look.tap(h.a.findViewById(R.id.btn_undo));
            Look.sleep(2500);
            h.look.shot("undone");
            h.look.step("undone", () -> {
                TextOverlayItem back = null;
                for (TextOverlayItem i : h.project().getTimeline().getTextOverlays()) if (i.getText() != null && i.getText().startsWith("Hill")) back = i;
                if (back == null || back.getText().contains("Mill")) throw new AssertionError("NOT TRIED: Undo left the title at \"" + (back == null ? null : back.getText()) + "\"");
                if (Look.get(Look.get(h.a, "overlayLayer"), "textEditor") == null) {
                    h.look.info("Undo ended the typing; the words are touched again");
                    t.drawer(back, 0.5f, 0.5f, "Text");
                    h.touchPicture(0.5f, 0.5f);
                    Look.sleep(2500);
                }
                String off = StateWalkTitleEdgeTest.caretOff(h, back);
                if (off != null) throw new AssertionError(off);
            });
            h.end();
        }
    }

    private static String initials(int n) {
        StringBuilder b = new StringBuilder();
        while (b.length() < n) b.append("The Wide River Runs ");
        return b.substring(0, n);
    }

    /**
     * One letter typed into the middle of a title in small capitals with capital initials, two widths in every word: no more than a frame, 16 ms,
     * over the editor that measures the typed letters. Told beside it: what one new picture of such a title costs, and of one in capitals.
     */
    @Test public void aLetterInLongSmallCapitals() throws Exception {
        List<String> wrong = new ArrayList<>();
        for (int n : new int[]{50, 500}) {
            double[] took = new double[2];
            for (int round = 0; round < 3; round++) for (int as = 0; as < 2; as++) {
                boolean drawn = as == 1, last = drawn && round == 2;
                List<Double> ms = new ArrayList<>();
                StateWalkTitleEdgeTest.onMain(() -> {
                    Typing t = new Typing(StateWalkTitleEdgeTest.styled(initials(n), TextOverlayItem.CASE_SMALL_CAPS, false), drawn);
                    for (int i = -3; i < 15; i++) {
                        long from = System.nanoTime();
                        t.put(n / 2, n / 2, "a");
                        if (i >= 0) ms.add((System.nanoTime() - from) / 1e6);
                    }
                    String off = last ? t.unlikeNew() : null;
                    if (off != null) wrong.add(n + " letters: " + off);
                });
                took[as] = middle(ms);
                Log.i("OwedLook", String.format(Locale.ROOT, "INFO  long-title: a letter in %d small capitals, %s, round %d: middle %.2f ms, longest %.2f", n, drawn ? "as it is" : "before", round, took[as], ms.get(ms.size() - 1)));
            }
            if (took[1] - took[0] > 16) wrong.add("a letter typed into " + n + " small capitals takes " + took[1] + " ms, before " + took[0]);
            for (String how : new String[]{TextOverlayItem.CASE_ALL_CAPS, TextOverlayItem.CASE_SMALL_CAPS}) {
                TextOverlayItem o = StateWalkTitleEdgeTest.styled(initials(n), how, false);
                o.setWrapEm(20f);
                List<Double> ms = new ArrayList<>();
                for (int i = -2; i < 9; i++) {
                    long from = System.nanoTime();
                    float[] size = new float[2];
                    TextBoxRenderer.measure(o, o.getText(), 40, size);
                    Bitmap b = Bitmap.createBitmap((int) Math.ceil(size[0]), (int) Math.ceil(size[1]), Bitmap.Config.ARGB_8888);
                    TextBoxRenderer.draw(new Canvas(b), o, o.getText(), 0, 0, 40, 0, 4000, false, 1f);
                    if (i >= 0) ms.add((System.nanoTime() - from) / 1e6);
                    b.recycle();
                }
                Log.i("OwedLook", String.format(Locale.ROOT, "INFO  long-title: a new picture of %d letters, %s: %.2f ms, %.1f us a letter", n, how, middle(ms), 1000 * middle(ms) / n));
            }
        }
        none(wrong);
    }

    private static double middle(List<Double> ms) {
        Collections.sort(ms);
        return ms.get(ms.size() / 2);
    }
}
