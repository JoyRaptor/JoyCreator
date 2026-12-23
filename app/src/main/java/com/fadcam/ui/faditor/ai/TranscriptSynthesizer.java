package com.fadcam.ui.faditor.ai;

import android.content.Context;
import android.net.Uri;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.FLog;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.project.ProjectStorage;
import com.fadcam.ui.faditor.transcript.NamedTranscript;
import com.fadcam.ui.faditor.transcript.Transcript;
import com.fadcam.ui.faditor.transcript.TwoListens;
import com.fadcam.ui.faditor.util.SilenceDetector;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Transcript Synthesis Engine.
 *
 * <p>Merges two transcript versions — typically Vosk (precise timing, messy
 * words) and Whisper (clean words, rough timing) — into a single "best of
 * both" transcript. Uses silence detection data to confirm filler-word gaps.</p>
 *
 * <p>How the two are put together, and how an um neither wrote down is found: {@link TwoListens}.</p>
 */
public class TranscriptSynthesizer {

    private static final String TAG = "TranscriptSynth";

    @NonNull private final Context context;
    @NonNull private final ProjectStorage storage;
    @NonNull private final String projectId;

    public TranscriptSynthesizer(@NonNull Context context, @NonNull String projectId) {
        this.context = context.getApplicationContext();
        this.storage = new com.fadcam.ui.faditor.ai.joybot.JoybotStorage(this.context);
        this.projectId = projectId;
    }

    /**
     * Result of a synthesis run.
     */
    public static class Result {
        public final boolean success;
        @Nullable public final String transcriptId;
        public final int wordCount;
        public final int fillersDetected;
        @Nullable public final String error;

        private Result(boolean success, @Nullable String id, int words, int fillers,
                       @Nullable String error) {
            this.success = success;
            this.transcriptId = id;
            this.wordCount = words;
            this.fillersDetected = fillers;
            this.error = error;
        }

        public static Result ok(@NonNull String id, int words, int fillers) {
            return new Result(true, id, words, fillers, null);
        }

        public static Result fail(@NonNull String error) {
            return new Result(false, null, 0, 0, error);
        }
    }

    /**
     * Run transcript synthesis on a clip.
     *
     * @param clipId       The clip to synthesize
     * @param voskLabel    Label fragment to identify the Vosk transcript (e.g. "vosk")
     * @param whisperLabel Label fragment to identify the Whisper transcript (e.g. "whisper")
     * @param runSilence   If true, run silence detection first to get gap data
     * @param sensitivity  Silence detection sensitivity (0..1)
     * @return Result with the new synthesized transcript
     */
    @NonNull
    public Result synthesize(@NonNull String clipId,
                             @NonNull String voskLabel,
                             @NonNull String whisperLabel,
                             boolean runSilence,
                             float sensitivity) {
        FaditorProject proj = storage.load(projectId);
        if (proj == null) return Result.fail("Project not found");

        Clip clip = null;
        for (int i = 0; i < proj.getTimeline().getClipCount(); i++) {
            if (proj.getTimeline().getClip(i).getId().equals(clipId)) {
                clip = proj.getTimeline().getClip(i);
                break;
            }
        }
        if (clip == null) return Result.fail("Clip not found: " + clipId);

        // Find the Vosk and Whisper transcripts
        NamedTranscript voskNt = null;
        NamedTranscript whisperNt = null;
        for (NamedTranscript nt : clip.getTranscripts()) {
            String label = (nt.engine + " " + nt.label).toLowerCase();
            if (label.contains(voskLabel.toLowerCase())) voskNt = nt;
            if (label.contains(whisperLabel.toLowerCase())) whisperNt = nt;
        }

        if (voskNt == null) return Result.fail("No Vosk transcript found. Generate one first.");
        if (whisperNt == null) return Result.fail("No Whisper transcript found. Generate one first.");

        Transcript vosk = voskNt.transcript;
        Transcript whisper = whisperNt.transcript;

        if (vosk.words.isEmpty()) return Result.fail("Vosk transcript is empty");
        if (whisper.words.isEmpty()) return Result.fail("Whisper transcript is empty");

        // The short pauses around an um, not the long gaps the silence tool cuts: a finer look of its own.
        List<long[]> pauses = null;
        if (runSilence) pauses = runSilenceDetection(clip, sensitivity);
        if (pauses == null) pauses = new ArrayList<>();

        TwoListens output = TwoListens.merge(vosk.words, whisper.words, pauses);
        Transcript synthesized = new Transcript();
        synthesized.words.addAll(output.words);

        // Listening for pauses takes a while on a long clip: add to the project as it is now, never save the old copy back
        // over what the person did meanwhile.
        if (runSilence) {
            FaditorProject fresh = storage.load(projectId);
            Clip now = null;
            for (int i = 0; fresh != null && i < fresh.getTimeline().getClipCount(); i++) {
                if (fresh.getTimeline().getClip(i).getId().equals(clipId)) now = fresh.getTimeline().getClip(i);
            }
            if (now == null || !java.util.Objects.equals(now.getSourceUri(), clip.getSourceUri())) {
                return Result.fail("That clip was removed or changed meanwhile");
            }
            proj = fresh;
            clip = now;
        }

        // Save as a new named transcript version
        String newId = "synth_" + System.currentTimeMillis();
        NamedTranscript newNt = new NamedTranscript(newId,
                "Synthesized (Vosk timing + Whisper words)", "synth", synthesized);
        clip.addTranscript(newNt);
        // Re-synthesis REPLACES a previous un-edited synth run instead of stacking.
        // NOTE the deliberate limitation: synthesis auto-strikes fillers, and an
        // auto-struck word is indistinguishable from a user strike after the fact,
        // so TranscriptDedup treats such runs as "edited" and keeps them (doubt ⇒
        // keep — a user-touched run is never silently dropped). Only genuinely
        // pristine older synth runs are collapsed.
        if (!synthesized.words.isEmpty()) {
            com.fadcam.ui.faditor.transcript.TranscriptDedup.dedupClip(clip, true);
        }

        storage.save(proj);
        AIChatState.signalModified(projectId);

        FLog.i(TAG, "Synthesis complete: " + synthesized.words.size() + " words, "
                + output.marked + " fillers detected");

        return Result.ok(newId, synthesized.words.size(), output.marked);
    }

    // ── Core algorithm ──────────────────────────────────────────────

    /**
     * Run silence detection synchronously and return the silent spans.
     */
    @Nullable
    private List<long[]> runSilenceDetection(@NonNull Clip clip, float sensitivity) {
        AtomicReference<List<long[]>> resultRef = new AtomicReference<>(null);
        CountDownLatch latch = new CountDownLatch(1);

        SilenceDetector sd = new SilenceDetector(context);
        sd.detect(clip.getSourceUri(), clip.getInPointMs(), clip.getOutPointMs(),
                sensitivity, 120, 40, new SilenceDetector.Callback() {
                    @Override
                    public void onResult(@NonNull List<long[]> keepRangesMs,
                                         int gapsRemoved, long msSaved) {
                        // Convert keep ranges to silence gaps
                        List<long[]> silence = new ArrayList<>();
                        long cursor = clip.getInPointMs();
                        for (long[] keep : keepRangesMs) {
                            if (keep[0] > cursor) {
                                silence.add(new long[]{cursor, keep[0]});
                            }
                            cursor = Math.max(cursor, keep[1]);
                        }
                        if (cursor < clip.getOutPointMs()) {
                            silence.add(new long[]{cursor, clip.getOutPointMs()});
                        }
                        resultRef.set(silence);
                        latch.countDown();
                    }

                    @Override
                    public void onError(@NonNull Exception e) {
                        FLog.e(TAG, "Silence detection failed during synthesis", e);
                        latch.countDown();
                    }
                });

        try {
            latch.await(120, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            FLog.e(TAG, "Silence detection interrupted", e);
        }
        sd.shutdown();
        return resultRef.get();
    }

    /**
     * Build a human-readable summary of a synthesis result for the AI.
     */
    @NonNull
    public static String describeResult(@NonNull Result result) {
        if (!result.success) return "Synthesis failed: " + result.error;
        StringBuilder sb = new StringBuilder();
        sb.append("Transcript synthesis complete!\n");
        sb.append("  Words: ").append(result.wordCount).append("\n");
        sb.append("  Fillers detected and pre-marked for cutting: ")
                .append(result.fillersDetected).append("\n");
        sb.append("  Transcript ID: ").append(result.transcriptId).append("\n\n");
        sb.append("The synthesized transcript uses Whisper's clean words with ");
        sb.append("Vosk's precise timing. Filler words (um, uh, etc.) detected ");
        sb.append("via silence gap cross-checking are pre-marked as [CUT].\n\n");
        sb.append("You can now ask me to cut all filler words, or the user can ");
        sb.append("review them in the transcript panel.");
        return sb.toString();
    }
}
