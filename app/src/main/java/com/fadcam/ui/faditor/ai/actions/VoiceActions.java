package com.fadcam.ui.faditor.ai.actions;

import android.net.Uri;

import androidx.annotation.NonNull;

import com.fadcam.ui.faditor.audio.SpeechChunks;
import com.fadcam.ui.faditor.audio.TextVoiceover;
import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.project.ProjectStorage;

import java.io.File;
import java.io.IOException;
import java.util.Collections;

/**
 * P073: Joybot makes a spoken voiceover from typed words with the phone's own voice and puts it on the audio track
 * ({@link TextVoiceover}). Offline, no key; one undo step like any of his edits.
 */
final class VoiceActions {

    private VoiceActions() {}

    /** Studio's audio family, so the router sends it with the other sound tools. */
    private static final String FAMILY = "audio";
    /** Words longer than this are refused (a full lecture script would tie up the phone for minutes). */
    static final int MAX_CHARS = 20_000;

    static void register(@NonNull ActionRegistry<StudioCtx> r) {
        r.add(ActionSpec.of("make_voiceover", "Speak typed words into a voiceover")
                .help("Turn words into a spoken voiceover with the phone's own voice and put it on the audio track."
                        + " Works offline with no key. Use it when the person types or pastes words they want"
                        + " narrated. speed and pitch: 1 is normal (0.5 to 2).")
                .wing("STUDIO", FAMILY)
                .where("Studio › Add › Voiceover from text")
                .text("text", true, "The words to speak")
                .time("atMs", false, "Where it starts on the timeline. Default: the start.", 0.0, null)
                .number("speed", false, "How fast: 1 is normal, 0.5 slow, 2 fast", 0.5, 2.0)
                .number("pitch", false, "How high: 1 is normal, 0.5 low, 2 high", 0.5, 2.0)
                .build(), VoiceActions::makeVoiceover);
    }

    @NonNull
    private static ActionResult makeVoiceover(@NonNull StudioCtx ctx, @NonNull Args a) throws ActionError {
        String text = a.str("text");
        if (text == null || text.trim().isEmpty()) throw new ActionError("There are no words to speak.");
        if (text.length() > MAX_CHARS) {
            throw new ActionError("That's too many words for one voiceover (" + text.length() + " characters; up to "
                    + MAX_CHARS + "). Split it into parts.");
        }
        Long atArg = a.whole("atMs");
        Double speed = a.num("speed");
        Double pitch = a.num("pitch");
        File assets = new File(new ProjectStorage(ctx.app).projectDir(ctx.projectId), "assets");
        TextVoiceover.Made made;
        try {
            made = TextVoiceover.make(ctx.app, text, speed == null ? 1f : speed.floatValue(),
                    pitch == null ? 1f : pitch.floatValue(), assets);
        } catch (IOException e) {
            throw new ActionError(com.fadcam.ui.faditor.ai.joybot.PlainTrouble.why(e, "The phone's voice failed."));
        }
        long at = atArg == null ? 0L : Math.max(0L, atArg);
        AudioClip ac = new AudioClip(Uri.fromFile(made.file), made.durationMs);
        ac.setLabel("Voiceover: " + SpeechChunks.label(text, 32));
        ac.setOffsetMs(at);
        com.fadcam.ui.faditor.transcript.NamedTranscript words = made.transcript(java.util.UUID.randomUUID().toString(),
                ctx.app.getString(com.fadcam.R.string.voiceover_text_typed));
        if (words != null) ac.addTranscript(words);   // its captions are there to be turned on
        ctx.project.getTimeline().addAudioClip(ac);
        return ActionResult.changed("Added a voiceover (" + StudioCtx.clock(made.durationMs) + ") at "
                + StudioCtx.clock(at) + ".", Collections.singletonList(ac.getId()));
    }
}
