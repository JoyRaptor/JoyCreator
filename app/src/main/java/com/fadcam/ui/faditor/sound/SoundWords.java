package com.fadcam.ui.faditor.sound;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.model.SpeedSpan;
import com.fadcam.ui.faditor.transcript.Transcript;
import com.fadcam.ui.faditor.transcript.TranscriptParagraphs;
import com.fadcam.ui.faditor.transcript.TranscriptWord;

import java.util.ArrayList;
import java.util.List;

/**
 * The words of a recording where they are on the timeline now (W1-P014). A recording that was cut is several pieces that
 * each carry all its words; this reads them as one talk: which words still play and when, and which a cut took out.
 */
public final class SoundWords {

    public static final class Word {
        /** Its place in the recording's words. */
        public final int index;
        @NonNull public final String text;
        /** On the timeline. Where the cut is, when it is {@link #gone}. */
        public final long from, to;
        /** Cut out with a piece of the recording. */
        public final boolean gone;
        /** Struck in its piece: it is there and is skipped. */
        public final boolean struck;
        /** The name put on its paragraph, or null. */
        @Nullable public final String speaker;

        Word(int index, @NonNull String text, long from, long to, boolean gone, boolean struck, @Nullable String speaker) {
            this.index = index;
            this.text = text;
            this.from = from;
            this.to = to;
            this.gone = gone;
            this.struck = struck;
            this.speaker = speaker;
        }

        public boolean plays() { return !gone && !struck; }
    }

    /** No words. */
    static final SoundWords NONE = new SoundWords(new ArrayList<>(), new ArrayList<>());

    /** Every word of the recording, in order. */
    @NonNull public final List<Word> words;
    /** Everybody with a name, in the order they first talk. */
    @NonNull public final List<String> people = new ArrayList<>();
    /** The hesitations by index ({@link Transcript#findFillers} without the words said twice). */
    @NonNull final List<Integer> ums;

    private SoundWords(@NonNull List<Word> words, @NonNull List<Integer> ums) {
        this.words = words;
        for (Word w : words) if (w.speaker != null && !people.contains(w.speaker)) people.add(w.speaker);
        this.ums = ums;
    }

    /** The words of the recording {@code voice} is a piece of; empty when it has none. */
    @NonNull
    public static SoundWords of(@NonNull List<AudioClip> all, @NonNull AudioClip voice) {
        List<Word> out = new ArrayList<>();
        List<Integer> ums = new ArrayList<>();
        Transcript t = voice.getTranscript();
        if (t == null || t.isEmpty()) return new SoundWords(out, ums);
        List<AudioClip> pieces = pieces(all, voice);
        TranscriptParagraphs paras = TranscriptParagraphs.of(t);
        for (int i = 0; i < t.words.size(); i++) {
            TranscriptWord w = t.words.get(i);
            long mid = (w.startMs + w.endMs) / 2;
            AudioClip in = null;
            long at = pieces.get(0).getOffsetMs();
            for (AudioClip p : pieces) {
                if (mid >= p.getInPointMs() && mid < p.getOutPointMs()) { in = p; break; }
                if (p.getOutPointMs() <= mid) at = p.getEndOnTimelineMs();
            }
            String who = speaker(pieces, paras.paragraphOf(i));
            if (in == null) {
                out.add(new Word(i, w.text, at, at, true, false, who));
                continue;
            }
            Transcript own = in.getTranscript();
            boolean struck = own != null && own.words.size() == t.words.size() ? own.words.get(i).struck : w.struck;
            out.add(new Word(i, w.text, at(in, w.startMs), at(in, w.endMs), false, struck, who));
        }
        for (int i : t.findFillers()) if (!repeats(t.words, i)) ums.add(i);
        return new SoundWords(out, ums);
    }

    /** The pieces of {@code voice}'s recording on its lane, wherever they were moved, in the recording's order. */
    @NonNull
    static List<AudioClip> pieces(@NonNull List<AudioClip> all, @NonNull AudioClip voice) {
        List<AudioClip> out = new ArrayList<>();
        for (AudioClip a : Seams.lane(all, voice)) if (Seams.recording(a).equals(Seams.recording(voice))) out.add(a);
        if (out.isEmpty()) out.add(voice);
        out.sort(java.util.Comparator.comparingLong(AudioClip::getInPointMs));
        return out;
    }

    /** A moment of the recording on the timeline, kept inside the piece. */
    static long at(@NonNull AudioClip p, long sourceMs) {
        long s = Math.max(p.getInPointMs(), Math.min(p.getOutPointMs(), sourceMs));
        return p.getOffsetMs() + SpeedSpan.editorRound(p.getSpeed(), s - p.getInPointMs());
    }

    /** A name put on one piece's paragraph is the name in all of them. */
    @Nullable
    static String speaker(@NonNull List<AudioClip> pieces, int paragraph) {
        if (paragraph < 0) return null;
        for (AudioClip p : pieces) {
            Transcript t = p.getTranscript();
            String s = t == null ? null : t.getParagraphSpeaker(paragraph);
            if (s != null && !s.trim().isEmpty()) return s.trim();
        }
        return null;
    }

    private static boolean repeats(@NonNull List<TranscriptWord> words, int i) {
        String n = norm(words.get(i).text);
        for (int k = i - 1; k >= Math.max(0, i - 3); k--) if (norm(words.get(k).text).equals(n)) return !n.matches("u+[hm]+|e+r+m*|a+h+|h+m+|m+");
        return false;
    }

    @NonNull
    static String norm(@NonNull String w) { return NOT_LETTERS.matcher(w.toLowerCase(java.util.Locale.ROOT)).replaceAll(""); }

    private static final java.util.regex.Pattern NOT_LETTERS = java.util.regex.Pattern.compile("[^\\p{L}\\p{N}]");

    /** The word that plays at {@code ms}, or the nearest within {@code reachMs}; null when there is none. */
    @Nullable
    public Word playingAt(long ms, long reachMs) {
        Word best = null;
        long d = reachMs + 1;
        for (Word w : words) {
            if (!w.plays()) continue;
            long off = ms < w.from ? w.from - ms : ms > w.to ? ms - w.to : 0;
            if (off < d) { d = off; best = w; }
        }
        return best;
    }
}
