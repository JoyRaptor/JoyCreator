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

import java.util.List;

/**
 * The see-through editor over a title measures the letters that are DRAWN: capitals and small capitals for typed small ones, each in
 * the font it is drawn in. The text it holds stays the typed one; only its layout, and so the cursor, the handles and where a
 * touch lands, follows {@link TextBoxRenderer}.
 */
final class DrawnLettersToday implements TransformationMethod {
    @Nullable private TextOverlayItem item;
    @NonNull private String was = "";
    /** The last words and how they are drawn: the layout asks for them letter by letter. */
    @Nullable private String lastTyped;
    @NonNull private String lastDrawn = "";

    /** The title as it is now: a changed font, case or word is measured anew. Cheap when nothing changed. */
    void follow(@NonNull EditText editor, @NonNull TextOverlayItem now) {
        item = now;
        Editable words = editor.getText();
        String typed = words.toString();
        List<TextStyleResolver.Run> runs = TextBoxRenderer.drawnRuns(now, typed);
        StringBuilder key = new StringBuilder(typed).append('\n');
        for (TextStyleResolver.Run r : runs) {
            key.append(r.start).append('-').append(r.end).append(r.fontFamily).append(r.bold).append(r.italic).append(r.textCase).append(r.small).append(';');
        }
        if (was.contentEquals(key)) return;
        was = key.toString();
        lastTyped = null;
        for (Look l : words.getSpans(0, words.length(), Look.class)) words.removeSpan(l);
        // Setting a span lays the words out again; that also takes in letters whose case alone changed.
        for (TextStyleResolver.Run r : runs) {
            int end = Math.min(r.end, words.length());
            if (r.start < end) words.setSpan(new Look(r), r.start, end, Spanned.SPAN_EXCLUSIVE_INCLUSIVE);
        }
    }

    @Override public CharSequence getTransformation(CharSequence source, View view) { return new Letters(source); }

    @Override public void onFocusChanged(View view, CharSequence source, boolean focused, int direction, Rect before) { }

    /** One run's font and width. Small capitals are made narrower, not lower: the line keeps the height the renderer gives it. */
    private static final class Look extends MetricAffectingSpan {
        private final android.graphics.Typeface font;
        private final float wide;

        Look(@NonNull TextStyleResolver.Run r) {
            font = TextOverlayItem.typefaceFor(r.fontFamily, r.bold, r.italic);
            wide = r.small ? TextStyleResolver.SMALL_CAPS_SIZE : 1f;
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

        private String drawn() {
            if (lastTyped != null && lastTyped.contentEquals(typed)) return lastDrawn;
            String s = typed.toString();
            String d = item == null || s.isEmpty() ? s : TextBoxRenderer.drawnLetters(item, s);
            lastDrawn = d.length() == s.length() ? d : s;
            lastTyped = s;
            return lastDrawn;
        }

        @Override public int length() { return typed.length(); }
        @Override public char charAt(int i) { return drawn().charAt(i); }
        @NonNull @Override public CharSequence subSequence(int from, int to) { return drawn().substring(from, to); }
        @NonNull @Override public String toString() { return drawn(); }
        @Override public void getChars(int from, int to, char[] into, int at) { drawn().getChars(from, to, into, at); }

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
