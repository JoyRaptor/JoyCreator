package com.fadcam.ui.faditor.audio.fx;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.media3.common.audio.AudioProcessor;

import com.fadcam.ui.faditor.model.AudioParams;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * C1.E — single authority for the real-time FX chain. BOTH preview
 * ({@code MasterPlaybackEngine}'s audio sink) and export ({@code ExportManager}'s
 * per-clip {@code Effects}) build their processors HERE, so what the user hears while
 * editing is what lands in the file — the same one-authority rule the volume/pan
 * {@code VolumeAudioProcessor} wiring already follows.
 *
 * <p>This class imports NOTHING from the UI layer: it sits in {@code faditor/audio/fx/},
 * which the off-device harness ({@code run-audio-fx.sh}) compiles against stub classes.
 * Bypass and the GR-bar feed are INJECTED settings, not reads of screen state:
 *
 * <ul>
 *   <li><b>Bypass (C7)</b> — callers pass the flag in
 *       ({@link #addTo} / {@link #buildGlobal(boolean)});
 *       export snapshots it once per composition build (a service must never consult a
 *       UI static), preview's wiring layer flips it live on the mounted chain so A/B is
 *       audible without a rebuild.</li>
 *   <li><b>Gain reduction (C6)</b> — flows engine → caller via
 *       {@link FxChain#getGainReductionDb()}; the UI polls it from its own side.</li>
 * </ul>
 */
public final class AudioFxChainFactory {

    private AudioFxChainFactory() {}

    /** Back-compatible form: no voice chain, 48 kHz. See the five-argument form. */
    public static void addTo(@NonNull List<AudioProcessor> out, @Nullable AudioParams clip,
                             boolean bypassed) {
        addTo(out, clip, bypassed, false, 48000);
    }

    /**
     * Master-spine form, with the same opt-in the lane path uses.
     *
     * @param applyVoiceChain the user's "process my audio" intent. This path applied the voice
     *        chain UNCONDITIONALLY, exactly as the lane path did — so a video of music, a
     *        concert, or any ambient footage had a gate and a de-esser across it on every
     *        export, with no control but the A/B bypass. Fixing only the lane path would have
     *        left the video's own audio still being processed without being asked.
     * @param sampleRate the PROJECT rate. This was hardcoded to 48000, so in a 44.1 kHz project
     *        every filter in the chain sat about 9% off its intended frequency — the 60 Hz hum
     *        notch landing near 55 Hz, which is the difference between removing hum and not.
     */
    public static void addTo(@NonNull List<AudioProcessor> out, @Nullable AudioParams clip,
                             boolean bypassed, boolean applyVoiceChain, int sampleRate) {
        if (!applyVoiceChain) return;
        if (clip != null && clip.isMuted()) return;
        out.add(FxChain.createVoiceChain(sampleRate > 0 ? sampleRate : 48000, bypassed));
    }

    // ── Audio effect cards (echo, reverb, ...) ──────────────────────────────────────

    /**
     * Append the clip's effect cards, in card order, as ONE {@link AudioFxCardChain} — but only
     * when at least one card is switched on, so a clip without cards gets exactly the chain it
     * got before cards existed. Export's spine, PiP and loop-repeat paths call this.
     *
     * <p><b>Where callers put it: BEFORE the clip's {@code VolumeAudioProcessor}.</b> Volume,
     * pan, fades and the volume curve then shape the effected sound: a fade-out fades the echoes
     * and the room too, so the tail that is cut at the clip's end (see {@link EchoProcessor}) is
     * already quiet instead of stopping with a click, and a clip turned down turns its reverb
     * down with it. The voice clean-up, where a clip opted in, runs in front of the cards
     * ({@link #addPreVolumeTo}).</p>
     */
    public static void addCardsTo(@NonNull List<AudioProcessor> out, @Nullable AudioParams clip) {
        if (clip == null || clip.isMuted()) return;
        AudioFxStack s = cardsOf(clip);
        if (s != null && s.hasActive()) out.add(new AudioFxCardChain(s));
    }

    /** The clip's cards as its chain needs them: a stretch (W1-P014) is kept on the recording's clock and heard on the clip's. */
    @Nullable
    public static AudioFxStack cardsOf(@Nullable AudioParams clip) {
        AudioFxStack s = clip == null ? null : clip.getAudioFx();
        return s == null ? null : s.onClip(clip.getInPointMs(), clip.soundSpeed());
    }

    /** W1-P014: the clip's Clean cards, in front of everything {@code chain} holds; {@code sourceMs} is its first sample. */
    public static void addCleanTo(@NonNull List<AudioProcessor> chain, @NonNull AudioParams clip, long sourceMs) {
        if (!CleanPatchProcessor.wanted(clip)) return;
        CleanPatchProcessor p = new CleanPatchProcessor();
        p.setClip(clip);
        p.setStartMs(sourceMs);
        chain.add(0, p);
    }

    /** EQ-1b: this piece starts part-way into the clip: its cards' keys are read from there, as its volume curve is. */
    public static void startCardsAt(@NonNull List<AudioProcessor> chain, long clipLocalMs) {
        for (AudioProcessor p : chain) if (p instanceof AudioFxCardChain) ((AudioFxCardChain) p).setStartMs(clipLocalMs);
    }

    /**
     * EVERYTHING a clip's sound passes before its volume and fades, in the one order every path
     * uses (design ruling 12-10, SPEC_AUDIO_DRAWER_20261209): voice clean-up (where the clip
     * opted in), then the effect cards in the person's order. Volume, pan, fades and the volume
     * curve come after, added by the caller.
     *
     * <p>The voice chain used to run AFTER volume, so its gate listened to the faded sound and
     * chopped the quiet tail of a reverb card (and of every fade). Clean-up belongs to the raw
     * recording: it now hears the voice as recorded, the cards hear the cleaned voice, and the
     * fades shape the result. Export's spine, transition-free master items, loop repeats and PiP
     * call this; the lane chain ({@link #buildLaneChain}) and the preview sinks
     * ({@link #previewSinkChain}) keep the same order.</p>
     */
    public static void addPreVolumeTo(@NonNull List<AudioProcessor> out, @Nullable AudioParams clip,
                                      boolean bypassed, boolean applyVoiceChain, int sampleRate) {
        addTo(out, clip, bypassed, applyVoiceChain, sampleRate);
        addCardsTo(out, clip);
    }

    /**
     * A preview player's sink processors, in the order {@link #addPreVolumeTo} uses: the voice
     * chain (null when not mounted) then the card chain. The player's own volume, applied after
     * the sink's processors, plays the part of the export's volume step.
     */
    @NonNull
    public static AudioProcessor[] previewSinkChain(@Nullable AudioProcessor voice,
                                                    @NonNull AudioFxCardChain cards) {
        return voice == null ? new AudioProcessor[] {cards} : new AudioProcessor[] {voice, cards};
    }

    /**
     * AUD-1b: the same, then {@code pan} (the clip's pan at unity level), as the export's volume
     * step pans after the cards. The player's own volume still plays the level.
     */
    @NonNull
    public static AudioProcessor[] previewSinkChain(@Nullable AudioProcessor voice,
                                                    @NonNull AudioFxCardChain cards,
                                                    @NonNull AudioProcessor pan) {
        return voice == null ? new AudioProcessor[] {cards, pan} : new AudioProcessor[] {voice, cards, pan};
    }

    /** GEN-1: the same, then the adjustment layers above this sound ({@link SoundLayerChain}). */
    @NonNull
    public static AudioProcessor[] previewSinkChain(@Nullable AudioProcessor voice, @NonNull AudioFxCardChain cards,
                                                    @NonNull AudioProcessor pan, @NonNull SoundLayerChain layers) {
        return voice == null ? new AudioProcessor[] {cards, pan, layers} : new AudioProcessor[] {voice, cards, pan, layers};
    }

    /**
     * A card chain for a PREVIEW player, mounted even when the clip has no cards yet: a preview
     * chain is built once, and a card added later must still be heard (call
     * {@link AudioFxCardChain#setStack} after an edit). With no switched-on card it copies the
     * sound through unchanged.
     */
    @NonNull
    public static AudioFxCardChain buildPreviewCardChain(@Nullable AudioParams clip) {
        return new AudioFxCardChain(cardsOf(clip));
    }

    /**
     * Chain for a whole mix without a specific clip (the master-spine preview sink).
     * Same voice chain, so preview and export cannot disagree about what "the chain" is.
     */
    @NonNull
    public static List<AudioProcessor> buildGlobal(boolean bypassed) {
        return Collections.<AudioProcessor>singletonList(
                FxChain.createVoiceChain(48000, bypassed));
    }

    // ── A9: ONE authority for an AUDIO-LANE clip's full processing chain ────────────────

    /**
     * The COMPLETE per-clip lane chain — volume/envelope/pan AND the FX chain — built ONCE
     * here and consumed by BOTH sides:
     * <ul>
     *   <li>export: {@code ExportManager.buildLaneAudioSequence} puts these into the
     *       {@code EditedMediaItem Effects};</li>
     *   <li>preview: {@code AudioClipPreviewPlayer} mounts the same list into its
     *       ExoPlayer audio sink.</li>
     * </ul>
     * Before this method existed the two sides built their chains independently, which is
     * exactly how preview ignored pan entirely and approximated the envelope by polling
     * while export applied it sample-accurately.
     *
     * @param clip            live model — callers may call {@link #refreshLaneChain} after
     *                        edits to push fresh values into the returned processors
     * @param sourceSampleRate decoded rate of the clip's source ({@code <=0} = unknown, skip)
     * @param projectSampleRate the project rate everything must land on
     * @param bypassed        C7 snapshot / live flag
     */
    /**
     * Back-compatible overload: resample and gain only, NO voice processing.
     *
     * <p>This is the safe default on purpose. See the {@code applyVoiceChain} parameter on the
     * five-argument form for why leaving it on for everything was wrong.</p>
     */
    @NonNull
    public static List<AudioProcessor> buildLaneChain(@NonNull AudioParams clip,
                                                      int sourceSampleRate,
                                                      int projectSampleRate,
                                                      boolean bypassed) {
        return buildLaneChain(clip, sourceSampleRate, projectSampleRate, bypassed, false);
    }

    /**
     * @param applyVoiceChain run the speech processing chain (de-hum, low cut, gate, presence
     *        boost, compressor, de-esser, limiter) over this clip.
     *
     *        <p><b>Opt-in since 2026-08-24, and it must stay that way.</b> This chain used to be
     *        appended to EVERY audio clip in both preview and export, with no user control at
     *        all except the A/B bypass toggle. That is fine for a voice recording and actively
     *        destructive for anything else: the GATE chops quiet passages and reverb tails out
     *        of music, the DE-ESSER dulls cymbals and hi-hats, and the presence boost at 3 kHz
     *        is a vocal shape nobody asked to put on a song. Measured on a clean 800 Hz tone
     *        with no hum present, the chain alone took it to x0.605 — a 4.4 dB change to audio
     *        the user never asked to process.</p>
     *
     *        <p>Found by asking what the chain CONTAINS for a plain clip rather than whether
     *        each processor works: every processor was individually correct and the composition
     *        was wrong. Callers now pass the user's expressed intent — today that is the
     *        project's "Clean Audio" setting, the only control that means "process my audio".
     *        A per-clip FX toggle (§2's Clean/Tone/FX tabs) should replace it when it exists.</p>
     */
    @NonNull
    public static List<AudioProcessor> buildLaneChain(@NonNull AudioParams clip,
                                                      int sourceSampleRate,
                                                      int projectSampleRate,
                                                      boolean bypassed,
                                                      boolean applyVoiceChain) {
        if (clip.isMuted()) return new ArrayList<>();
        return build(clip, sourceSampleRate, projectSampleRate, bypassed, applyVoiceChain, false);
    }

    /**
     * The PREVIEW player's chain: {@link #buildLaneChain} without the mute short-cut.
     *
     * <p>Export drops a muted clip, so an empty chain is right there. The preview player builds
     * its chain once, when it is created, and can only refresh processors that are mounted, so
     * a clip muted at that moment kept an empty chain for good and unmuting it lost its level,
     * pan and fades (the same trap as the removed volume gate below). The preview mutes with its
     * player gate instead ({@code compositor.PreviewMuteGate}, R2-AUD-02).</p>
     */
    @NonNull
    public static List<AudioProcessor> buildPreviewLaneChain(@NonNull AudioParams clip,
                                                             int sourceSampleRate,
                                                             int projectSampleRate,
                                                             boolean bypassed,
                                                             boolean applyVoiceChain) {
        return build(clip, sourceSampleRate, projectSampleRate, bypassed, applyVoiceChain, true);
    }

    @NonNull
    private static List<AudioProcessor> build(@NonNull AudioParams clip,
                                              int sourceSampleRate,
                                              int projectSampleRate,
                                              boolean bypassed,
                                              boolean applyVoiceChain,
                                              boolean preview) {
        List<AudioProcessor> out = new ArrayList<>();
        // W1-P014: cleaned stretches, before anything else hears the recording. The export adds them itself, in front of
        // the clip's speed (addCleanTo); the preview's speed comes after this chain.
        if (preview) {
            CleanPatchProcessor clean = new CleanPatchProcessor();
            clean.setClip(clip);
            out.add(clean);
        }
        // A6: resample to project rate when the source differs (BEFORE gain math).
        if (sourceSampleRate > 0 && projectSampleRate > 0
                && sourceSampleRate != projectSampleRate) {
            out.add(new com.fadcam.ui.faditor.export.ResamplingAudioProcessor(
                    sourceSampleRate, projectSampleRate));
        }
        // Voice clean-up first (addPreVolumeTo says why), at the project rate.
        if (applyVoiceChain && !bypassed) {
            out.add(FxChain.createVoiceChain(
                    projectSampleRate > 0 ? projectSampleRate : 48000));
        }
        // Effect cards: after the resampler (they work at the project rate), BEFORE volume, so
        // the clip's level, pan and fades shape the echoes and the room (see addCardsTo). The
        // preview mounts the chain even with no cards, for the reason the volume gate below
        // spells out; export adds it only when a card is switched on.
        if (preview) {
            out.add(buildPreviewCardChain(clip));
        } else {
            addCardsTo(out, clip);
        }
        com.fadcam.ui.faditor.export.VolumeAudioProcessor vp =
                new com.fadcam.ui.faditor.export.VolumeAudioProcessor();
        vp.setPan(clip.getPan());
        applyPanShape(vp, clip);   // AUD-1 (E1): channel choice + pan keys
        vp.setHandOver(clip);
        boolean volumeAdjusted = false;
        if (clip.hasVolumeKeyframes()) {
            List<? extends com.fadcam.ui.faditor.model.VolumeKeyframe> kfs =
                    clip.getVolumeKeyframes();
            long[] times = new long[kfs.size()];
            float[] vols = new float[kfs.size()];
            for (int i = 0; i < kfs.size(); i++) {
                times[i] = kfs.get(i).timeMs;
                vols[i] = kfs.get(i).volume;
            }
            // B1.Q: multipliers need their base riding along.
            vp.setVolume(clip.getVolumeLevel());
            vp.setVolumeEnvelope(times, vols);
            volumeAdjusted = true;
        } else if (Math.abs(clip.getVolumeLevel() - 1.0f) >= 0.01f) {
            vp.setVolume(clip.getVolumeLevel());
            volumeAdjusted = true;
        }
        // THE GATE IS GONE, AND IT SHOULD NOT COME BACK.
        //
        // It has been wrong twice. First it read `volumeAdjusted` alone, so a PAN-ONLY clip
        // (unity volume, no envelope) dropped the whole processor and its pan vanished from
        // preview AND export — caught by LaneChainParityTest. Pan was added to the condition.
        //
        // JoyRaptor, 2026-09-13: "fade handles don't seem to be fading the audio." Same fault,
        // third channel. An audio fade IS a volume envelope (AudioClip.setFadeInMs writes the
        // keyframe pair), but the chain is built ONCE when the preview player is created, and
        // refreshLaneChain can only push new values into a processor that is already mounted.
        // So a clip that was at unity with no envelope when its player was built — his was, and
        // a second sat at 0.9958, inside the 0.01 dead-band — had no processor to refresh, and
        // every fade drawn on it afterwards was inaudible. Nothing in the model was wrong; there
        // was simply nothing listening.
        //
        // Each fix widened the condition by one channel and left the next one waiting. The
        // condition is the bug: it asks what the clip looks like NOW to decide what it may ever
        // become. At unity gain, no envelope and centre pan this processor is a multiply by one,
        // and it is the same object export mounts, so always mounting it changes no output —
        // only whether a later edit can be heard.
        out.add(vp);
        return out;
    }

    /** AUD-1 (E1): a clip's channel choice and pan keys onto its volume processor. */
    public static void applyPanShape(@NonNull com.fadcam.ui.faditor.export.VolumeAudioProcessor vp,
                                     @NonNull AudioParams clip) {
        vp.setPanShape(clip);
    }

    /**
     * Push fresh model values into a chain previously returned by {@link #buildLaneChain}.
     * Cheap; called whenever the user moves a handle mid-playback so preview tracks the
     * model without rebuilding decoders. No-op on foreign processor lists.
     *
     * @return true when the list was a lane chain and was refreshed.
     */
    public static boolean refreshLaneChain(@NonNull List<AudioProcessor> chain,
                                           @NonNull AudioParams clip) {
        // Cards first (the volume branch below returns): new knob values are tuned in place,
        // an added/removed/moved card rebuilds the card chain on the audio thread.
        for (AudioProcessor p : chain) {
            if (p instanceof AudioFxCardChain) ((AudioFxCardChain) p).setStack(cardsOf(clip));
            else if (p instanceof CleanPatchProcessor) ((CleanPatchProcessor) p).setClip(clip);
        }
        for (AudioProcessor p : chain) {
            if (p instanceof com.fadcam.ui.faditor.export.VolumeAudioProcessor) {
                com.fadcam.ui.faditor.export.VolumeAudioProcessor vp =
                        (com.fadcam.ui.faditor.export.VolumeAudioProcessor) p;
                vp.setPan(clip.getPan());
                applyPanShape(vp, clip);   // AUD-1 (E1): channel choice + pan keys
                vp.setHandOver(clip);
                if (clip.hasVolumeKeyframes()) {
                    List<? extends com.fadcam.ui.faditor.model.VolumeKeyframe> kfs =
                            clip.getVolumeKeyframes();
                    long[] times = new long[kfs.size()];
                    float[] vols = new float[kfs.size()];
                    for (int i = 0; i < kfs.size(); i++) {
                        times[i] = kfs.get(i).timeMs;
                        vols[i] = kfs.get(i).volume;
                    }
                    vp.setVolume(clip.getVolumeLevel());
                    vp.setVolumeEnvelope(times, vols);
                } else {
                    vp.setVolumeEnvelope(null, null);
                    vp.setVolume(clip.getVolumeLevel());
                }
                return true;
            }
        }
        return false;
    }
}
