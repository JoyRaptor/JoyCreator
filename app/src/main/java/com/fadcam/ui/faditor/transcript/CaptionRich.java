package com.fadcam.ui.faditor.transcript;

import android.graphics.Typeface;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * W1-P016 rich text inside captions: single words drawn bold ("bold reference, plain body").
 *
 * <p>The ONE place the three caption renderers (editor canvas {@link CaptionOverlayView}, the GL texture cache and the
 * export renderer) get a word's face from, so a bold word is measured and drawn the same way in all three and the
 * export matches the preview. A word's bold flag lives on {@link TranscriptWord#bold}.</p>
 */
public final class CaptionRich {
    private CaptionRich() {}

    @Nullable private static Typeface lastBase;
    @Nullable private static Typeface lastBold;

    /** The bold face of {@code base}: the family's own bold when it has one, else Android's drawn-heavier copy. */
    @NonNull
    public static synchronized Typeface boldOf(@Nullable Typeface base) {
        Typeface b = base == null ? Typeface.DEFAULT : base;
        if (b != lastBase || lastBold == null) {
            lastBase = b;
            lastBold = Typeface.create(b, Typeface.BOLD);
        }
        return lastBold;
    }

    /**
     * Whether each piece {@link CaptionPhrases#layoutWords} returns for {@code phraseIdx} is bold, in the same order
     * (a word split into pieces in slide mode gives each piece its word's flag).
     */
    @NonNull
    public static List<Boolean> layoutBold(@NonNull CaptionPhrases g, @Nullable Transcript t, int phraseIdx) {
        List<Boolean> out = new ArrayList<>();
        if (t == null) return out;
        for (int wi : g.visibleWords(phraseIdx)) {
            TranscriptWord w = t.words.get(wi);
            int pieces = g.piecesOf(w.text);
            for (int k = 0; k < pieces; k++) out.add(w.bold);
        }
        return out;
    }

    /** True when any word of the transcript is bold (renderers skip the per-word face swaps when none is). */
    public static boolean any(@Nullable Transcript t) {
        if (t == null) return false;
        for (TranscriptWord w : t.words) if (w.bold && !w.struck) return true;
        return false;
    }
}
