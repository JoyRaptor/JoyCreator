package com.fadcam.ui.faditor.audio;

import android.net.Uri;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.util.Consumer;

import com.fadcam.ui.faditor.audio.fx.AudioFxCard;
import com.fadcam.ui.faditor.audio.fx.AudioFxStack;
import com.fadcam.ui.faditor.compositor.LayerPreviewController;
import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.Timeline;
import com.fadcam.ui.faditor.transcript.Transcript;
import com.fadcam.ui.faditor.transcript.TranscriptWord;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Keeps the music under whoever talks (W1-P014, pick G1): after an edit it looks again who talks when. Main thread. */
public final class StepBackListener {

    public interface Host {
        @Nullable Timeline timeline();
        /** The parts of a file that are not quiet, on the main thread. */
        void hear(@NonNull Uri file, long lengthMs, @NonNull Consumer<List<long[]>> then, @NonNull Runnable failed);
        /** These clips step back at other places now, or no longer. */
        void changed(@NonNull List<AudioClip> music);
        /** The first time this music goes under a voice. */
        void steppedBack(@NonNull AudioClip music);
    }

    private static final long SETTLE_MS = 250;

    private final Host host;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable look = this::look;
    /** What is heard in a file; null inside = it cannot be read. */
    private final Map<Uri, List<long[]>> heard = new HashMap<>();
    private boolean listening;

    public StepBackListener(@NonNull Host host) { this.host = host; }

    /** Something was edited. Cheap: it looks once things have settled. */
    public void edited() {
        main.removeCallbacks(look);
        main.postDelayed(look, SETTLE_MS);
    }

    public void stop() { main.removeCallbacksAndMessages(null); }

    private void look() {
        Timeline tl = host.timeline();
        if (tl == null || listening) return;
        boolean any = false;
        for (AudioClip a : tl.getAudioClips()) {
            AudioFxCard c = StepBack.card(a);
            any |= c != null && c.enabled;
        }
        if (!any) return;
        // Is what came in as music really music?
        for (AudioClip a : tl.getAudioClips()) {
            AudioFxCard c = StepBack.card(a);
            if (c == null || c.get("auto") < 0.5f) continue;
            List<TranscriptWord> w = words(a.getTranscript());
            if (w == null && !known(a.getSourceUri(), a.getSourceDurationMs())) return;
            if (StepBack.talks(w, a.getInPointMs(), a.getOutPointMs(), heard.get(a.getSourceUri()))) {
                AudioFxStack s = a.getOrCreateAudioFx();
                s.remove(s.cards().indexOf(c));
            }
        }
        String now = who(tl);
        if (!now.equals(tl.getTalkOf())) {
            List<StepBack.Voice> voices = voices(tl);
            if (voices == null) return;   // it is listening; it looks again after
            tl.setTalk(StepBack.talk(voices), now);
        }
        List<AudioClip> other = StepBack.apply(tl);
        if (other.isEmpty()) return;
        host.changed(other);
        for (AudioClip a : other) {
            AudioFxCard c = StepBack.card(a);
            if (c == null || c.curveMs == null || c.get("auto") < 0.5f) continue;
            c.set("auto", 0);   // from here on it is the person's own card
            host.steppedBack(a);
            break;
        }
    }

    /** Whether it has been listened to; if not, that starts and {@link #look} comes back after it. */
    private boolean known(@NonNull Uri file, long lengthMs) {
        if (heard.containsKey(file)) return true;
        listening = true;
        host.hear(file, lengthMs, k -> came(file, k), () -> came(file, null));
        return false;
    }

    private void came(@NonNull Uri file, @Nullable List<long[]> k) {
        heard.put(file, k);
        listening = false;
        look();
    }

    @Nullable
    private static List<TranscriptWord> words(@Nullable Transcript t) { return t == null || t.words.isEmpty() ? null : t.words; }

    // ── who is there ──

    private interface Each { void voice(@NonNull Uri file, long length, long start, long in, long out, float speed, @Nullable List<TranscriptWord> words); }

    /** Every sound that is heard and does not itself step back. */
    private static void each(@NonNull Timeline tl, @NonNull Each e) {
        for (AudioClip a : tl.getAudioClips()) {
            if (StepBack.card(a) != null || LayerPreviewController.effectivePreviewVolume(tl, a) <= 0f) continue;
            e.voice(a.getSourceUri(), a.getSourceDurationMs(), a.getOffsetMs(), a.getInPointMs(), a.getOutPointMs(), a.getSpeed(), words(a.getTranscript()));
        }
        for (int i = 0; i < tl.getClipCount(); i++) {
            Clip c = tl.getClip(i);
            if (c == null || c.isImageClip() || LayerPreviewController.effectiveMasterVolume(tl, c) <= 0f) continue;
            e.voice(c.getSourceUri(), c.getSourceDurationMs(), tl.getClipStartMs(i), c.getInPointMs(), c.getOutPointMs(), c.getSpeedMultiplier(), words(c.getTranscript()));
        }
        for (Clip c : tl.getOverlayClips()) {
            if (c.isImageClip() || LayerPreviewController.effectiveOverlayVolume(tl, c) <= 0f) continue;
            e.voice(c.getSourceUri(), c.getSourceDurationMs(), c.getOverlayStartMs(), c.getInPointMs(), c.getOutPointMs(), c.getSpeedMultiplier(), words(c.getTranscript()));
        }
    }

    /** All that decides who talks when, so an edit that changes none of it costs nothing. */
    @NonNull
    private static String who(@NonNull Timeline tl) {
        StringBuilder b = new StringBuilder();
        each(tl, (file, length, start, in, out, speed, words) -> {
            int w = 0;
            if (words != null) for (TranscriptWord k : words) w = 31 * w + (k.struck ? 1 : 0) + 31 * (int) (k.startMs + k.endMs);
            b.append(file.hashCode()).append(' ').append(start).append(' ').append(in).append(' ').append(out).append(' ').append(speed).append(' ').append(w).append(';');
        });
        return b.toString();
    }

    /** Null while a file is still being listened to. */
    @Nullable
    private List<StepBack.Voice> voices(@NonNull Timeline tl) {
        List<StepBack.Voice> out = new ArrayList<>();
        boolean[] wait = {false};
        each(tl, (file, length, start, in, out2, speed, words) -> {
            if (wait[0]) return;
            if (words == null && !known(file, length)) { wait[0] = true; return; }
            out.add(new StepBack.Voice(start, in, out2, speed, words, heard.get(file)));
        });
        return wait[0] ? null : out;
    }
}
