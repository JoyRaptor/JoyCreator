package com.fadcam.ui.faditor.transcript;

import androidx.annotation.NonNull;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * While a project is read: the pieces of one recording get ONE list of words between them, as they had when it was saved.
 * A 20 minute talk cut in 318 pieces held (and wrote in every save and Undo snapshot) its 3000 words 318 times (W1-P014).
 * Only lists that are the same in every word are joined; one that was changed on its own stays its own.
 */
public final class OneWordList {

    /** Reads one saved version. */
    public interface Reader { @NonNull NamedTranscript read(); }

    private final Map<Object, NamedTranscript> bySource = new IdentityHashMap<>();
    private final Map<String, List<NamedTranscript>> byId = new HashMap<>();

    /** The list for {@code saved}: read once for each saved object, and joined with an equal one read before. */
    @NonNull
    public NamedTranscript of(@NonNull Object saved, @NonNull Reader reader) {
        NamedTranscript known = bySource.get(saved);
        if (known == null) {
            known = joined(reader.read());
            bySource.put(saved, known);
        }
        return known;
    }

    @NonNull
    private NamedTranscript joined(@NonNull NamedTranscript nt) {
        List<NamedTranscript> same = byId.computeIfAbsent(nt.id, k -> new ArrayList<>());
        for (NamedTranscript o : same) if (equal(o, nt)) return o;
        same.add(nt);
        return nt;
    }

    static boolean equal(@NonNull NamedTranscript a, @NonNull NamedTranscript b) {
        if (a == b) return true;
        List<TranscriptWord> x = a.transcript.words, y = b.transcript.words;
        if (!a.id.equals(b.id) || !a.label.equals(b.label) || !a.engine.equals(b.engine) || x.size() != y.size()
                || !a.transcript.chapterTitles.equals(b.transcript.chapterTitles)
                || !a.transcript.paragraphSpeakers.equals(b.transcript.paragraphSpeakers)) return false;
        for (int i = 0; i < x.size(); i++) {
            TranscriptWord v = x.get(i), w = y.get(i);
            if (v.startMs != w.startMs || v.endMs != w.endMs || v.struck != w.struck || v.bold != w.bold
                    || v.forceLineBreakAfter != w.forceLineBreakAfter || !v.text.equals(w.text)) return false;
        }
        return true;
    }
}
