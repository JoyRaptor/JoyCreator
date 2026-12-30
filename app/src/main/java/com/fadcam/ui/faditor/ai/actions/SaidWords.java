package com.fadcam.ui.faditor.ai.actions;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.model.AudioParams;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.PreviewClock;
import com.fadcam.ui.faditor.transcript.NamedTranscript;
import com.fadcam.ui.faditor.transcript.Transcript;
import com.fadcam.ui.faditor.transcript.TranscriptWord;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * The words said in a clip or a sound, found by what they are or by when they are heard. A recording cut into pieces is one
 * talk: its pieces have one name, and words may run on from one piece into the next.
 */
final class SaidWords {
    /** One word as it is heard: which piece says it, which of that piece's words it is, and when on the film. */
    static final class Said {
        final FxThing in;
        final Transcript t;
        final int index;
        final long from, to;

        Said(FxThing in, Transcript t, int index, long from, long to) {
            this.in = in;
            this.t = t;
            this.index = index;
            this.from = from;
            this.to = to;
        }

        TranscriptWord word() { return t.words.get(index); }
    }

    static final String ON = "The clip or sound that is spoken in: its name or id. Leave out when only one thing has a transcript";

    /** The pieces of the talk; one, for a recording that isn't cut. */
    final List<FxThing> pieces = new ArrayList<>();
    final List<Said> all = new ArrayList<>();

    private SaidWords() { }

    /** {@code ref} null: the only thing with a transcript. */
    @NonNull
    static SaidWords of(@NonNull StudioCtx ctx, @Nullable String ref) throws ActionError {
        SaidWords s = new SaidWords();
        for (FxThing t : talk(ctx, ref)) {
            s.pieces.add(t);
            Transcript w = words(t);
            if (w == null) continue;
            AudioParams p = (AudioParams) t.o;
            for (int i = 0; i < w.words.size(); i++) {
                TranscriptWord x = w.words.get(i);
                long mid = (x.startMs + x.endMs) / 2;
                if (mid >= p.getInPointMs() && mid < p.getOutPointMs()) s.all.add(new Said(t, w, i, onFilm(t, x.startMs), onFilm(t, x.endMs)));
            }
        }
        if (s.all.isEmpty()) throw new ActionError(up(s.pieces.get(0).words()) + " has no transcript yet. Make one first with generate_transcript.");
        Collections.sort(s.all, (a, b) -> Long.compare(a.from, b.from));
        return s;
    }

    /** The pieces of the talk {@code ref} names, none of them locked; with null, of the only one that has a transcript. */
    @NonNull
    static List<FxThing> talk(@NonNull StudioCtx ctx, @Nullable String ref) throws ActionError {
        List<FxThing> hit = new ArrayList<>(), every = FxThing.all(ctx.project.getTimeline(), FxThing.HEARD);
        if (ref != null) {
            List<FxThing> same = new ArrayList<>();
            for (FxThing t : every) {
                if (t.id.equals(ref.trim())) hit.add(t);
                if (FxThing.norm(t.name).equals(FxThing.norm(ref))) same.add(t);
            }
            if (hit.isEmpty() && !same.isEmpty() && oneTalk(same)) hit = same;
            if (hit.isEmpty()) hit.add(FxThing.find(ctx, ref, FxThing.HEARD, true));
        } else {
            for (FxThing t : every) if (words(t) != null) hit.add(t);
            if (hit.isEmpty()) throw new ActionError("Nothing here has a transcript yet. Make one first with generate_transcript.");
            if (!oneTalk(hit)) throw new ActionError("Several things have a transcript: " + FxThing.listed(hit) + ". Say which one, in on.");
        }
        for (FxThing t : hit) {
            String locked = ItemLocks.lockedName(ctx.project.getTimeline(), t.id);
            if (locked != null) throw new ActionError(ItemLocks.sentence(locked));
        }
        return hit;
    }

    private static boolean oneTalk(@NonNull List<FxThing> l) {
        for (FxThing t : l) if (t.kind != l.get(0).kind || !source(t).equals(source(l.get(0)))) return false;
        return true;
    }

    @NonNull
    private static String source(@NonNull FxThing t) {
        return String.valueOf(t.o instanceof AudioClip ? ((AudioClip) t.o).getSourceUri() : ((Clip) t.o).getSourceUri());
    }

    @Nullable
    static Transcript words(@NonNull FxThing t) {
        Transcript w = t.o instanceof AudioClip ? ((AudioClip) t.o).getTranscript() : ((Clip) t.o).getTranscript();
        return w == null || w.isEmpty() ? null : w;
    }

    @NonNull
    static List<NamedTranscript> versions(@NonNull FxThing t) {
        return t.o instanceof AudioClip ? ((AudioClip) t.o).getTranscripts() : ((Clip) t.o).getTranscripts();
    }

    /** A moment of the recording, on the film. */
    static long onFilm(@NonNull FxThing t, long ms) {
        AudioParams p = (AudioParams) t.o;
        long at = Math.max(p.getInPointMs(), Math.min(p.getOutPointMs(), ms));
        return t.o instanceof AudioClip ? ((AudioClip) t.o).sourceToTimelineMs(at) : t.startMs + PreviewClock.editorSpan((Clip) t.o, at - p.getInPointMs());
    }

    /**
     * The words asked for: by "words" ("which" = the how-maniest time they are said, "each" = every time), or all that are
     * heard between "from" and "to". Several runs only with "each".
     *
     * @param struck null: words of any state; else only words that are struck, or only words that are not
     */
    @NonNull
    List<List<Said>> find(@NonNull Args a, @Nullable Boolean struck) throws ActionError {
        String text = a.str("words");
        Long from = a.whole("from"), to = a.whole("to");
        if (text == null && (from == null || to == null)) throw new ActionError("Which words? Give words, or from and to.");
        if ((from == null) != (to == null)) throw new ActionError("Give both from and to, or neither.");
        List<Said> open = new ArrayList<>();
        for (Said s : all) {
            if (struck != null && s.word().struck != struck) continue;
            long mid = (s.from + s.to) / 2;
            if (from == null || mid >= from && mid <= to) open.add(s);
        }
        if (text == null) {
            if (open.isEmpty()) {
                throw new ActionError("No words " + (Boolean.TRUE.equals(struck) ? "that are struck out " : "") + "are heard between "
                        + StudioCtx.clock(from) + " and " + StudioCtx.clock(to) + ".");
            }
            return Collections.singletonList(open);
        }
        List<List<Said>> out = runs(open, text);
        String quoted = "“" + text.trim() + "”";
        if (out.isEmpty()) {
            throw new ActionError(quoted + " isn't " + (Boolean.TRUE.equals(struck) ? "struck out in " : "said in ") + pieces.get(0).words()
                    + ". get_transcript shows every word.");
        }
        if (Boolean.TRUE.equals(a.bool("each"))) return out;
        Long which = a.whole("which");
        if (which != null) {
            if (which < 1 || which > out.size()) throw new ActionError(quoted + " is there " + out.size() + (out.size() == 1 ? " time." : " times."));
            return Collections.singletonList(out.get((int) (which - 1)));
        }
        if (out.size() > 1) {
            StringBuilder b = new StringBuilder();
            for (int i = 0; i < Math.min(8, out.size()); i++) b.append(i > 0 ? ", " : "").append(StudioCtx.clock(out.get(i).get(0).from));
            throw new ActionError(quoted + " is there " + out.size() + " times, at " + b + (out.size() > 8 ? ", …" : "")
                    + ". Say which (1 is the first), or each=true for every one of them.");
        }
        return out;
    }

    /** Everywhere {@code text} is said, however it is written with capitals and commas. */
    @NonNull
    private static List<List<Said>> runs(@NonNull List<Said> open, @NonNull String text) throws ActionError {
        List<String> want = new ArrayList<>();
        for (String w : text.trim().split("\\s+")) if (!plain(w).isEmpty()) want.add(plain(w));
        if (want.isEmpty()) throw new ActionError("There are no words in “" + text + "”.");
        List<List<Said>> out = new ArrayList<>();
        for (int i = 0; i + want.size() <= open.size(); i++) {
            int k = 0;
            while (k < want.size() && plain(open.get(i + k).word().text).equals(want.get(k))) k++;
            if (k < want.size()) continue;
            out.add(new ArrayList<>(open.subList(i, i + k)));
            i += k - 1;
        }
        return out;
    }

    /** "“the old house”", "17 words from 0:12", "“um”, 4 times". */
    @NonNull
    static String told(@NonNull List<List<Said>> runs) {
        List<Said> one = runs.get(0);
        if (one.size() > 6) return one.size() + " words from " + StudioCtx.clock(one.get(0).from);
        StringBuilder b = new StringBuilder();
        for (Said s : one) b.append(b.length() > 0 ? " " : "").append(s.word().text);
        return "“" + b + "”" + (runs.size() > 1 ? ", " + runs.size() + " times" : "");
    }

    @NonNull
    static List<Said> flat(@NonNull List<List<Said>> runs) {
        List<Said> out = new ArrayList<>();
        for (List<Said> r : runs) out.addAll(r);
        return out;
    }

    /** Ids of the pieces these words are in. */
    @NonNull
    static List<String> ids(@NonNull List<Said> l) {
        List<String> out = new ArrayList<>();
        for (Said s : l) if (!out.contains(s.in.id)) out.add(s.in.id);
        return out;
    }

    static String up(@NonNull String s) { return s.substring(0, 1).toUpperCase(Locale.ROOT) + s.substring(1); }

    static String plain(@NonNull String s) { return s.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]", ""); }
}
