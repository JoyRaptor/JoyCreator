package com.fadcam.ui.faditor.overlay;

import android.graphics.Rect;
import android.text.Editable;
import android.text.GetChars;
import android.text.Spanned;
import android.text.TextPaint;
import android.text.method.TransformationMethod;
import android.text.style.MetricAffectingSpan;
import android.view.View;
import android.widget.EditText;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.ui.faditor.model.TextOverlayItem;
import com.fadcam.ui.faditor.model.TextStyleResolver;

import java.util.HashMap;
import java.util.Map;

/**
 * The see-through editor over a title measures the letters that are DRAWN: capitals and small capitals for typed small ones, each in
 * the font it is drawn in. The text it holds stays the typed one; only its layout, and so the cursor, the handles and where a
 * touch lands, follows {@link TextBoxRenderer}.
 */
final class DrawnLettersToday implements TransformationMethod {
    @Nullable private TextOverlayItem item;
    /** The last words and how they are drawn: the layout asks for them letter by letter. */
    @Nullable private String lastTyped;
    @NonNull private String lastDrawn = "";

    /**
     * The title as it is now: a changed font, case or word is measured anew. Only what changed is laid out again: a letter typed into a
     * long title is one paragraph's work, not the whole title's (STU-longtitle).
     */
    void follow(@NonNull EditText editor, @NonNull TextOverlayItem now) {
        item = now;
        Editable words = editor.getText();
        String typed = words.toString(), drawn = drawnNow(typed);
        // The layout has these letters already, unless their case alone changed, or the title's styles moved after the typing.
        boolean laidOut = typed.equals(lastTyped) && drawn.equals(lastDrawn);
        lastTyped = typed;
        lastDrawn = drawn;
        Map<Integer, Look> lie = new HashMap<>();
        for (Look l : words.getSpans(0, words.length(), Look.class)) {
            if (!laidOut || lie.putIfAbsent(words.getSpanStart(l), l) != null) words.removeSpan(l);
        }
        // Setting a span lays its words out again; that also takes in letters whose case alone changed. One that Android stretched or
        // shrank while typing stays only where it lies just as it should.
        for (TextStyleResolver.Run r : TextBoxRenderer.drawnRuns(now, typed)) {
            int end = Math.min(r.end, words.length());
            if (r.start >= end) continue;
            Look there = lie.get(r.start);
            if (there != null && words.getSpanEnd(there) == end && there.is(r)) {
                lie.remove(r.start);
                continue;
            }
            words.setSpan(new Look(r), r.start, end, Spanned.SPAN_EXCLUSIVE_INCLUSIVE);
        }
        for (Look l : lie.values()) words.removeSpan(l);
    }

    /** One drawn letter for each typed one: a sharp s stays one letter. */
    private String drawnNow(@NonNull String typed) {
        String d = item == null || typed.isEmpty() ? typed : TextBoxRenderer.drawnLetters(item, typed);
        return d.length() == typed.length() ? d : typed;
    }

    @Override public CharSequence getTransformation(CharSequence source, View view) { return new Letters(source); }

    @Override public void onFocusChanged(View view, CharSequence source, boolean focused, int direction, Rect before) { }

    /** One run's font and width. Small capitals are made narrower, not lower: the line keeps the height the renderer gives it. */
    private static final class Look extends MetricAffectingSpan {
        private final android.graphics.Typeface font;
        private final float wide;
        private final TextStyleResolver.Run run;

        Look(@NonNull TextStyleResolver.Run r) {
            run = r;
            font = TextOverlayItem.typefaceFor(r.fontFamily, r.bold, r.italic);
            wide = r.small ? TextStyleResolver.SMALL_CAPS_SIZE : 1f;
        }

        boolean is(@NonNull TextStyleResolver.Run r) {
            return run.fontFamily.equals(r.fontFamily) && run.bold == r.bold && run.italic == r.italic && run.small == r.small;
        }

        @Override public void updateMeasureState(@NonNull TextPaint p) {
            p.setTypeface(font);
            p.setTextScaleX(p.getTextScaleX() * wide);
        }

        @Override public void updateDrawState(TextPaint p) { updateMeasureState(p); }
    }

    /** The typed text, read as it is drawn: always the typed one as it is this moment, never a copy. */
    private final class Letters implements GetChars, Spanned {
        private final CharSequence typed;

        Letters(@NonNull CharSequence typed) { this.typed = typed; }

        /**
         * The drawn letters, sure to be right from here to there. Only those are compared with what was typed last, and the one on either
         * side, which can turn a letter into a capital: all of them at every letter asked for made typing in a long title slow.
         */
        private String drawn(int from, int to) {
            String last = lastTyped;
            boolean same = last != null && last.length() == typed.length();
            for (int i = Math.max(0, from - 1), end = Math.min(typed.length(), to + 1); same && i < end; i++) same = last.charAt(i) == typed.charAt(i);
            if (!same) {
                lastTyped = typed.toString();
                lastDrawn = drawnNow(lastTyped);
            }
            return lastDrawn;
        }

        @Override public int length() { return typed.length(); }
        @Override public char charAt(int i) { return drawn(i, i + 1).charAt(i); }
        @NonNull @Override public CharSequence subSequence(int from, int to) { return drawn(from, to).substring(from, to); }
        @NonNull @Override public String toString() { return drawn(0, typed.length()); }
        @Override public void getChars(int from, int to, char[] into, int at) { drawn(from, to).getChars(from, to, into, at); }

        private Spanned spans() { return typed instanceof Spanned ? (Spanned) typed : null; }
        @SuppressWarnings("unchecked")
        @Override public <T> T[] getSpans(int from, int to, Class<T> kind) {
            return spans() == null ? (T[]) java.lang.reflect.Array.newInstance(kind, 0) : spans().getSpans(from, to, kind);
        }
        @Override public int getSpanStart(Object s) { return spans() == null ? -1 : spans().getSpanStart(s); }
        @Override public int getSpanEnd(Object s) { return spans() == null ? -1 : spans().getSpanEnd(s); }
        @Override public int getSpanFlags(Object s) { return spans() == null ? 0 : spans().getSpanFlags(s); }
        @Override public int nextSpanTransition(int from, int to, Class kind) { return spans() == null ? to : spans().nextSpanTransition(from, to, kind); }
    }
}