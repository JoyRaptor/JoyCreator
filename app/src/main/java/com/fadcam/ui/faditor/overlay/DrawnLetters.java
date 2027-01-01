package com.fadcam.ui.faditor.overlay;

import android.graphics.Rect;
import android.text.Editable;
import android.text.GetChars;
import android.text.Spanned;
import android.text.TextPaint;
import android.text.method.TransformationMethod;
import android.text.style.MetricAffectingSpan;
import android.text.style.UpdateLayout;
import android.view.View;
import android.widget.EditText;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.ui.faditor.model.TextOverlayItem;
import com.fadcam.ui.faditor.model.TextStyleResolver;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * The see-through editor over a title measures the letters that are DRAWN: capitals and small capitals for typed small ones, each in
 * the font it is drawn in. The text it holds stays the typed one; only its layout, and so the cursor, the handles and where a
 * touch lands, follows {@link TextBoxRenderer}.
 *
 * <p>The fonts are no spans of the text: Android lays the words out again for each such span that is set, moved or stretched, which
 * took a quarter of a second a letter in 500 small capitals (STU-longtitle). The layout is told them as it asks.</p>
 */
final class DrawnLetters implements TransformationMethod {
    /** MEASURE, not to land: the way of before, for the title hosted next; and how often each was asked. */
    static boolean today;
    static int askedToday, askedNew;
    @Nullable private final DrawnLettersToday old = today ? new DrawnLettersToday() : null;
    @Nullable private TextOverlayItem item;
    /** What the layout was told last: the words, how they are drawn, and the parts with a font of their own, from first to last letter. */
    @Nullable private String lastTyped;
    @NonNull private String lastDrawn = "";
    @NonNull private List<Look> parts = Collections.emptyList();

    /**
     * The title as it is now. Words just typed are laid out already, in the fonts they have here: the title's styled parts move before
     * its words change. Another font, case or style, or words changed in another way, and that part is laid out again.
     */
    void follow(@NonNull EditText editor, @NonNull TextOverlayItem now) {
        if (old != null) { askedToday++; old.follow(editor, now); return; }
        askedNew++;
        item = now;
        Editable words = editor.getText();
        String typed = words.toString(), had = lastDrawn;
        List<Look> was = parts;
        boolean told = typed.equals(lastTyped);
        take(typed);
        int all = typed.length(), from = told ? all : 0, to = told ? 0 : all;
        for (int i = 0; told && i < all; i++) {
            if (had.charAt(i) == lastDrawn.charAt(i)) continue;
            from = Math.min(from, i);
            to = i + 1;
        }
        int a = 0, b = was.size(), c = parts.size();
        while (a < b && a < c && was.get(a).is(parts.get(a))) a++;
        while (b > a && c > a && was.get(b - 1).is(parts.get(c - 1))) { b--; c--; }
        if (a < b || a < c) {
            from = Math.min(from, a == 0 ? 0 : parts.get(a - 1).end);
            to = Math.max(to, c == parts.size() ? all : parts.get(c).start);
        }
        if (from >= to) return;
        Object anew = new UpdateLayout() { };
        words.setSpan(anew, from, to, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        words.removeSpan(anew);
    }

    private void take(@NonNull String typed) {
        lastTyped = typed;
        lastDrawn = drawnNow(typed);
        List<Look> now = new ArrayList<>();
        if (item != null) for (TextStyleResolver.Run r : TextBoxRenderer.drawnRuns(item, typed)) if (r.start < r.end) now.add(new Look(r));
        parts = now;
    }

    /** One drawn letter for each typed one: a sharp s stays one letter. */
    private String drawnNow(@NonNull String typed) {
        String d = item == null || typed.isEmpty() ? typed : TextBoxRenderer.drawnLetters(item, typed);
        return d.length() == typed.length() ? d : typed;
    }

    @Override public CharSequence getTransformation(CharSequence source, View view) { return old != null ? old.getTransformation(source, view) : new Letters(source); }

    @Override public void onFocusChanged(View view, CharSequence source, boolean focused, int direction, Rect before) { }

    /** One run's font and width. Small capitals are made narrower, not lower: the line keeps the height the renderer gives it. */
    private static final class Look extends MetricAffectingSpan {
        private final TextStyleResolver.Run run;
        final int start, end;
        @Nullable private android.graphics.Typeface font;

        Look(@NonNull TextStyleResolver.Run r) {
            run = r;
            start = r.start;
            end = r.end;
        }

        boolean is(@NonNull Look o) {
            return start == o.start && end == o.end && run.fontFamily.equals(o.run.fontFamily) && run.bold == o.run.bold
                    && run.italic == o.run.italic && run.small == o.run.small;
        }

        @Override public void updateMeasureState(@NonNull TextPaint p) {
            if (font == null) font = TextOverlayItem.typefaceFor(run.fontFamily, run.bold, run.italic);
            p.setTypeface(font);
            if (run.small) p.setTextScaleX(p.getTextScaleX() * TextStyleResolver.SMALL_CAPS_SIZE);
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
            if (!same) take(typed.toString());
            return lastDrawn;
        }

        @Override public int length() { return typed.length(); }
        @Override public char charAt(int i) { return drawn(i, i + 1).charAt(i); }
        @NonNull @Override public CharSequence subSequence(int from, int to) { return drawn(from, to).substring(from, to); }
        @NonNull @Override public String toString() { return drawn(0, typed.length()); }
        @Override public void getChars(int from, int to, char[] into, int at) { drawn(from, to).getChars(from, to, into, at); }

        private Spanned spans() { return typed instanceof Spanned ? (Spanned) typed : null; }

        /** The text's own, and after them the fonts for who asks for such or for all. */
        @Override public <T> T[] getSpans(int from, int to, Class<T> kind) {
            @SuppressWarnings("unchecked") T[] own = spans() == null ? (T[]) java.lang.reflect.Array.newInstance(kind, 0) : spans().getSpans(from, to, kind);
            if (!kind.isAssignableFrom(Look.class)) return own;
            int first = partAt(from, to), last = first;
            if (from == to && first > 0 && parts.get(first).start == from) first--;
            while (last < parts.size() && (last == first || parts.get(last).start < to)) last++;
            if (first == last) return own;
            T[] all = Arrays.copyOf(own, own.length + last - first);
            for (int i = first; i < last; i++) all[own.length + i - first] = kind.cast(parts.get(i));
            return all;
        }

        /** Which part the letter {@code from} is in; the parts lie in order, one right after another. */
        private int partAt(int from, int to) {
            drawn(from, to);
            int low = 0, high = parts.size() - 1;
            while (low < high) {
                int middle = (low + high) >>> 1;
                if (parts.get(middle).end <= from) low = middle + 1; else high = middle;
            }
            return low;
        }

        @Override public int getSpanStart(Object s) { return s instanceof Look ? ((Look) s).start : spans() == null ? -1 : spans().getSpanStart(s); }
        @Override public int getSpanEnd(Object s) { return s instanceof Look ? ((Look) s).end : spans() == null ? -1 : spans().getSpanEnd(s); }
        @Override public int getSpanFlags(Object s) { return s instanceof Look ? SPAN_EXCLUSIVE_INCLUSIVE : spans() == null ? 0 : spans().getSpanFlags(s); }
        @Override public int nextSpanTransition(int from, int to, Class kind) {
            int own = spans() == null ? to : spans().nextSpanTransition(from, to, kind);
            if (kind != null && !kind.isAssignableFrom(Look.class)) return own;
            int part = partAt(from, from);
            return part < parts.size() && parts.get(part).end > from ? Math.min(own, parts.get(part).end) : own;
        }
    }
}