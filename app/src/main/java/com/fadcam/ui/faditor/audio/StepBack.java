package com.fadcam.ui.faditor.audio;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.ui.faditor.audio.fx.AudioFxCard;
import com.fadcam.ui.faditor.audio.fx.AudioFxStack;
import com.fadcam.ui.faditor.audio.fx.AudioFxTypes;
import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.model.SpeedSpan;
import com.fadcam.ui.faditor.model.Timeline;
import com.fadcam.ui.faditor.model.VolumeKeyframe;
import com.fadcam.ui.faditor.transcript.TranscriptWord;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * W1-P014 (pick G1): music that steps back while somebody talks. The project knows when that is ({@link Timeline#getTalk});
 * a card on the music says how far it goes down. Nothing is written on the music itself, so a voice that is moved, cut or
 * muted later takes the music along ({@code StepBackListener} works the talk out again after every edit), and the preview
 * and the file read the same curve.
 */
public final class StepBack {
    private StepBack() {}

    /** Gentler than a one-off duck: a talk with music under it is listened to for an hour. */
    @NonNull
    static Ducker.Params params(float left) {
        Ducker.Params p = new Ducker.Params();
        p.duckMultiplier = left;
        p.attackMs = 250;
        p.holdMs = 350;
        p.releaseMs = 900;
        p.bridgeGapMs = 1600;   // it does not come up for a breath
        return p;
    }

    /** One sound that may be a voice, as it stands on the timeline. */
    public static final class Voice {
        final long startMs, inMs, outMs;
        final float speed;
        @Nullable final List<TranscriptWord> words;
        /** The parts of its file that are not quiet, in the file's time; null = not known. */
        @Nullable final List<long[]> heard;

        public Voice(long startMs, long inMs, long outMs, float speed, @Nullable List<TranscriptWord> words, @Nullable List<long[]> heard) {
            this.startMs = startMs;
            this.inMs = inMs;
            this.outMs = outMs;
            this.speed = speed > 0 ? speed : 1f;
            this.words = words == null || words.isEmpty() ? null : words;
            this.heard = heard;
        }
    }

    /** Whether a sound is people talking: it has words, or enough of it is quiet. Music and a street never stop. */
    public static boolean talks(@Nullable List<TranscriptWord> words, long inMs, long outMs, @Nullable List<long[]> heard) {
        if (words != null && !words.isEmpty()) return true;
        if (heard == null) return false;
        long sum = 0;
        for (long[] r : heard) sum += Math.max(0, Math.min(r[1], outMs) - Math.max(r[0], inMs));
        return sum > 0 && QuietTogether.quietEnough(outMs - inMs, sum);
    }

    /** When anybody talks, in the timeline's time: in order, and joined where the music would not come up between. */
    @NonNull
    public static List<long[]> talk(@NonNull List<Voice> voices) {
        List<long[]> all = new ArrayList<>();
        for (Voice v : voices) {
            if (!talks(v.words, v.inMs, v.outMs, v.heard)) continue;
            long end = v.startMs + SpeedSpan.editorRound(v.speed, v.outMs - v.inMs);
            if (v.words != null) {
                Ducker.addWords(all, v.words, v.startMs, v.inMs, v.speed, v.startMs, end);
                continue;
            }
            for (long[] r : v.heard) {
                long a = Math.max(r[0], v.inMs), b = Math.min(r[1], v.outMs);
                if (b > a) all.add(new long[]{v.startMs + SpeedSpan.editorRound(v.speed, a - v.inMs), v.startMs + SpeedSpan.editorRound(v.speed, b - v.inMs)});
            }
        }
        all.sort((a, b) -> Long.compare(a[0], b[0]));
        List<long[]> out = new ArrayList<>();
        for (long[] r : all) {
            long[] last = out.isEmpty() ? null : out.get(out.size() - 1);
            if (last != null && r[0] - last[1] <= params(0).bridgeGapMs) last[1] = Math.max(last[1], r[1]);
            else out.add(r.clone());
        }
        return out;
    }

    /** The clip's step-back card, or null. */
    @Nullable
    public static AudioFxCard card(@NonNull AudioClip a) {
        AudioFxStack s = a.getAudioFx();
        if (s != null) for (AudioFxCard c : s.cards()) if (AudioFxTypes.STEP_BACK.equals(c.id)) return c;
        return null;
    }

    /** Music that was just added gets the card by itself; one that turns out to be a voice loses it again. */
    public static void onMusic(@NonNull AudioClip a) {
        if (card(a) == null) a.getOrCreateAudioFx().add(AudioFxTypes.STEP_BACK).set("auto", 1);
    }

    /** Works the curves out from what the project knows. Returns the clips that sound different now. */
    @NonNull
    public static List<AudioClip> apply(@NonNull Timeline tl) {
        List<AudioClip> out = new ArrayList<>();
        for (AudioClip a : tl.getAudioClips()) {
            AudioFxCard c = card(a);
            if (c == null) continue;
            long[] t = null;
            float[] g = null;
            List<VolumeKeyframe> k = Ducker.curve(tl.getTalk(), a.getOffsetMs(), a.getTrimmedDurationMs(), params(c.get("under")));
            if (!k.isEmpty()) {
                t = new long[k.size()];
                g = new float[k.size()];
                for (int i = 0; i < t.length; i++) {
                    t[i] = k.get(i).timeMs;
                    g[i] = k.get(i).volume;
                }
            }
            if (Arrays.equals(t, c.curveMs) && Arrays.equals(g, c.curveGain)) continue;
            c.curveMs = t;
            c.curveGain = g;
            out.add(a);
        }
        return out;
    }
}
