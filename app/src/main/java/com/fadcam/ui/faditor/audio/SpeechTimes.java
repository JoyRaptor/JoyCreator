package com.fadcam.ui.faditor.audio;

import java.util.ArrayList;
import java.util.List;

/**
 * P073: when each typed word is spoken. The phone's voice says, while it writes the sound, which letters it is at and at
 * which frame; from that every word gets its place, so a voiceover comes with its captions and nobody has to listen for
 * them. Pure: tested by {@code tools/jvm-harness/run-voiceover.sh}.
 */
public final class SpeechTimes {
    private SpeechTimes() {}

    /** One word as typed (its comma or full stop with it) and when it is heard, ms from the start of the voiceover. */
    public static final class Word {
        public final String text;
        public final long startMs, endMs;

        public Word(String text, long startMs, long endMs) {
            this.text = text;
            this.startMs = startMs;
            this.endMs = endMs;
        }
    }

    /**
     * @param ranges {first letter, letter after the last, frame} as the voice reported them for this piece
     * @param rate   frames a second
     * @param fromMs where the piece begins in the voiceover, {@code ms} how long it is
     * @return the words in order, or none when the voice said nothing usable (many say nothing at all)
     */
    public static List<Word> of(String piece, List<int[]> ranges, int rate, long fromMs, long ms) {
        List<Word> out = new ArrayList<>();
        List<int[]> words = new ArrayList<>();
        for (int i = 0; i < piece.length(); ) {
            if (Character.isWhitespace(piece.charAt(i))) { i++; continue; }
            int from = i;
            while (i < piece.length() && !Character.isWhitespace(piece.charAt(i))) i++;
            words.add(new int[]{from, i});
        }
        int n = words.size();
        if (n == 0 || rate <= 0 || ms <= 0) return out;
        double[] at = new double[n];
        int known = 0;
        double last = -1;
        for (int w = 0; w < n; w++) {
            at[w] = -1;
            for (int[] r : ranges) {
                if (r[0] < words.get(w)[0] || r[0] >= words.get(w)[1]) continue;
                double t = r[2] * 1000.0 / rate;
                if (t < last || t > ms) return out;   // not frames, or not in order: no guessing
                at[w] = last = t;
                known++;
                break;
            }
        }
        if (known * 10 < n * 6 || n > 1 && last <= 0) return out;
        // a word the voice passed over ("-", a sign it does not say) lies between its neighbours, by its letters
        for (int w = 0; w < n; w++) {
            if (at[w] >= 0) continue;
            int next = w;
            while (next < n && at[next] < 0) next++;
            double a = w == 0 ? 0 : at[w - 1], b = next < n ? at[next] : ms;
            int from = w == 0 ? 0 : words.get(w - 1)[0], to = next < n ? words.get(next)[0] : piece.length();
            at[w] = a + (b - a) * (words.get(w)[0] - from) / Math.max(1, to - from);
        }
        for (int w = 0; w < n; w++) {
            String text = piece.substring(words.get(w)[0], words.get(w)[1]);
            double end = Math.min(w + 1 < n ? at[w + 1] : ms, at[w] + 300 + 130 * text.length());   // not over the pause after a sentence
            out.add(new Word(text, fromMs + Math.round(at[w]), fromMs + Math.round(Math.max(end, at[w]))));
        }
        return out;
    }
}
