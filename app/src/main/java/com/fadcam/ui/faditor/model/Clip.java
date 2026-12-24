package com.fadcam.ui.faditor.model;

import com.fadcam.ui.faditor.motion.MotionBlurItem;
import com.fadcam.ui.faditor.motion.MotionShutter;

import android.net.Uri;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.fadcam.ui.faditor.effects.EffectStack;

/**
 * Represents a single video segment in the editor timeline.
 * Maps directly to a Media3 MediaItem with ClippingConfiguration.
 *
 * <p>Immutable-style: use setters sparingly; prefer creating new instances
 * or using the Builder when scaling to multi-clip editing.</p>
 */
public class Clip implements AudioParams, MotionBlurItem {

    // §4.5 per-OBJECT visibility/lock (LANE_BADGES spec, built 2026-07-19). Only honored
    // for OVERLAY/PiP clips (isOverlayClip()) — master tape clips ignore both (hiding a
    // master clip is a delete/gap decision, not an eye). Tolerant storage: absent = false.
    private boolean hidden;
    private boolean locked;

    /**
     * Touch PASS-THROUGH: the object is still visible and still editable from its timeline row,
     * but taps on the canvas go straight past it to whatever is underneath.
     *
     * <p>Distinct from {@code locked}, and the difference matters. Locked means "do not let me
     * change this". Pass-through means "I am still working on this, but stop catching the taps
     * I am aiming at the thing behind it" — which is what a large object covering most of the
     * frame does to everything below it. Absent = false, so every existing project keeps
     * behaving exactly as it did.</p>
     */
    private boolean passThrough;

    public boolean isHiddenObject() { return hidden; }
    public void setHiddenObject(boolean hidden) { this.hidden = hidden; }
    public boolean isLockedObject() { return locked; }
    public void setLockedObject(boolean locked) { this.locked = locked; }
    public boolean isPassThrough() { return passThrough; }
    public void setPassThrough(boolean v) { this.passThrough = v; }

    @NonNull
    private final String id;

    @Nullable
    private String label;

    @NonNull
    private Uri sourceUri;

    /** Start position within the source video (milliseconds). */
    private long inPointMs;

    /** End position within the source video (milliseconds). */
    private long outPointMs;

    /** Original (un-trimmed) duration of the source video (milliseconds). */
    private long sourceDurationMs;

    /** Playback speed multiplier (0.1 – 10.0, default 1.0). */
    private float speedMultiplier = 1.0f;

    /** Whether pitch is kept constant when speed changes (default true). */
    private boolean pitchCompensation = true;

    /** Whether audio is muted for this clip. */
    private boolean audioMuted = false;

    /**
     * Per-clip opt-in to the real-time VOICE chain (see {@link AudioParams#isVoiceFxEnabled}).
     * Covers this clip's OWN audio wherever it plays — the master spine AND, when a PiP has
     * opted its audio in, the overlay lane. Tolerant storage: absent = false.
     */
    private boolean voiceFxEnabled = false;
    /** AUD-1b: this clip's sound pan, -1 (left) .. 1 (right); 0 = centre (as a sound clip's). */
    private float pan = 0f;
    /** AUD-1b: Both, Left, Right, Mono or Swap on the front pair ({@link PanShape}). */
    private int channelMode = PanShape.BOTH;
    /** AUD-1b: pan keys on the clip's own played clock (the volume curve's clock). */
    private final java.util.TreeMap<Long, Float> panKeys = new java.util.TreeMap<>();
    /**
     * AUD-1c: a clean-up copy of this clip's own sound (Studio Voice, Reduce noise, Fix audio, Normalize),
     * an audio file on the SOURCE's clock (file time T = source time T), played in place of the video
     * file's sound in preview and export. The picture still comes from {@link #getSourceUri()}; unlike a
     * sound clip's bake the source is never swapped. Null = the original sound.
     */
    @Nullable private String cleanSoundFile;
    /** AUD-1c: the clean copy while its card is Off (the original plays; On brings it back). */
    @Nullable private String parkedCleanSound;
    /** AUD-1c: what made the clean copy ("Reduce noise", ...), the card's title. */
    @Nullable private String cleanSoundKind;

    /** Audio effect cards ({@link AudioParams#getAudioFx}). Null until the first card. */
    @Nullable private com.fadcam.ui.faditor.audio.fx.AudioFxStack audioFx;

    /**
     * OVERLAY (PiP) clips only: whether this clip contributes its audio to preview/export.
     * Defaults to {@code false} — a PiP has always been pixels-only, and simply making every
     * PiP audible would change the output of every existing project that has one. Worse, for a
     * dual-stream pair (the same take recorded twice, the webcam riding as a PiP) it would
     * double the voice. So audio is OPT-IN per clip. Deliberately NOT folded into
     * {@link #audioMuted}, whose default ({@code false} = audible) means the opposite.
     * Meaningless on a master clip, which always contributes its audio.
     * See {@code tasks/SPEC_PIP_AUDIO.md}.
     */
    private boolean overlayAudioEnabled = false;

    /** Volume level (0.0 = silence, 1.0 = original, 2.0 = 200%). */
    private float volumeLevel = 1.0f;


    /** Punch-in zoom: 1.0 = no zoom, 2.0 = 2x centered. */
    private float zoomLevel = 1.0f;
    private float zoomCenterX = 0.5f;
    private float zoomCenterY = 0.5f;

    /** Rotation in degrees: 0, 90, 180, 270. */
    private int rotationDegrees = 0;

    /** Whether the video is flipped horizontally (mirror). */
    private boolean flipHorizontal = false;

    /** Whether the video is flipped vertically. */
    private boolean flipVertical = false;

    /**
     * Crop aspect ratio preset key.
     * Values: "none", "16:9", "9:16", "4:3", "3:4", "1:1", "21:9", "custom"
     */
    @NonNull
    private String cropPreset = "none";

    /**
     * Custom crop bounds (normalised 0.0 – 1.0).
     * Only used when {@link #cropPreset} is "custom".
     */
    private float cropLeft = 0f;
    private float cropTop = 0f;
    private float cropRight = 1f;
    private float cropBottom = 1f;

    /**
     * Whether this clip is a still image (not a video).
     * Image clips have a fixed playback duration (e.g. 5 seconds)
     * and display as a single still frame during preview/export.
     */
    private boolean imageClip = false;

    /**
     * Source-time spans (ms, each {start,end}) removed by transcript editing.
     * These are non-destructive: the preview player skips them, the timeline
     * draws them as dark regions, and export bakes them out (the clip is split
     * into the kept ranges). Stored in source time so they survive trim/move.
     */
    @NonNull
    private final List<long[]> removedSpans = new ArrayList<>();

    /**
     * Detected silence ranges (source ms) shown as yellow "candidates" on the
     * timeline. Transient (re-detected each session): tapping one moves it into
     * {@link #removedSpans} (turns black / will be cut).
     */
    @NonNull
    private final transient List<long[]> silenceCandidates = new ArrayList<>();

    /**
     * The clip's transcript versions (words + struck state). A clip can hold
     * several — e.g. a fast Vosk pass for edit-by-text and a Whisper pass for
     * captions — and {@link #activeTranscriptIndex} selects the one in use.
     * Persisted so reopening a project never re-runs speech recognition.
     */
    @NonNull
    private final List<com.fadcam.ui.faditor.transcript.NamedTranscript> transcripts =
            new ArrayList<>();

    /** Index into {@link #transcripts} of the active version, or -1 if none. */
    private int activeTranscriptIndex = -1;

    /** Display name to show when this clip's source is missing (for relink). */
    @Nullable
    private String displayName;

    /**
     * The person's own name for this clip ("Cat 1"), or null when they never gave it one.
     * NOT {@link #displayName}: that remembers the ORIGINAL FILE name for relinking and marks the
     * automatic "Blank (auto)" filler, so a user name must never be written there. Pure label:
     * nothing in preview or export reads it (tasks/joybot/NAMING_DESIGN_20261014.md).
     */
    @Nullable
    private String name;

    // ── Floating overlay-video placement (M-COMP-2, PLAN_LAYERS_V2 §3.3) ──

    /**
     * Non-null ⇒ this clip is a FLOATING overlay (PiP) living on that VIDEO/IMAGE
     * layer track, stored in {@code Timeline#overlayClips} — never in the master
     * {@code clips} list. {@code null} (the default) ⇒ an ordinary master clip;
     * every pre-existing serialization stays byte-identical.
     */
    @Nullable
    private String layerId;

    /**
     * Absolute timeline start (ms) of a floating overlay clip — the persisted home
     * of {@code TimedItem#timelineStartMs} for clip payloads (text/audio/sprite
     * payloads carry their own start; master clips derive theirs by summation).
     * Meaningless while {@link #layerId} is null.
     */
    private long overlayStartMs;

    /**
     * Free-transform envelope (X/Y/SCALE/ROTATION/OPACITY) for a floating overlay
     * clip — the persisted home of {@code TimedItem#transform}. Uses the same
     * {@code KeyframeSet} primitive text overlays animate with. Null = identity.
     */
    @Nullable
    private com.fadcam.ui.faditor.keyframe.KeyframeSet overlayTransform;

    /**
     * Compositing blend-mode NAME ({@code layers.BlendMode}) for a floating overlay
     * clip. Stored as a String so the model package doesn't depend on the layers
     * package; parse with {@code BlendMode.fromName}. Only NORMAL is honoured until
     * M-EXPORT-2 lands the blend {@code GlEffect}.
     */
    @NonNull
    private String overlayBlendMode = "NORMAL";

    /**
     * Dual-stream link (feature-dual-stream-recording-spec §3): when a screen +
     * webcam pair is recorded together, both resulting clips carry each other's
     * {@code id} here. Trim/split/delete mirror onto the linked partner at the
     * same clip-relative position by default; an explicit unlink clears it on
     * both. Null (the default) = an ordinary, unlinked clip. A fresh-id copy of a
     * clip is deliberately NOT linked (a duplicate/split-child is independent
     * until the operation re-links it); {@link #relinked} keeps the link since it
     * preserves the id.
     */
    @Nullable
    private String linkedClipId;

    /**
     * The take this clip belongs to when several phones filmed it together (FLD-e): set on every angle and on every
     * piece of film cut from them, so a copy or a split keeps it. Null (the default) = an ordinary clip. See
     * {@link cc.joycreator.angles.Angles}.
     */
    @Nullable
    private String takeId;

    /**
     * Per-item compositing spec — vector masks / chroma key / track matte
     * (FEEDBACK_20260702 §C, one additive family). Null (the default) = none;
     * pre-existing serialization stays byte-identical.
     */
    @Nullable
    private CompositingSpec compositing;

    /**
     * PER-OBJECT effects (SPEC_ADJUSTMENT_LAYERS_FX M7) — an {@code FxStack} that transforms
     * THIS clip's own pixels, before it is composited over what is beneath it.
     *
     * <p>The mirror image of an adjustment layer, and deliberately the SAME model: same
     * registry, same compiler, same panel, same keyframe convention. An adjustment layer
     * transforms everything below it; this transforms one object and nothing else. JoyRaptor asked
     * for both in the same breath — "stacked with a primitive that could be either put directly
     * onto a video image or text layer".</p>
     *
     * <p>Null until something is added, so every clip that predates per-object FX serializes
     * byte-identically.</p>
     */
    @Nullable
    private com.fadcam.ui.faditor.fx.FxStack fx;

    /** Whether animated on-screen captions are enabled for this clip. */
    private boolean captionsEnabled = false;

    /** Caption style preset id (see {@code CaptionStyle.presets()}). */
    @NonNull
    private String captionStyleId = "pop";

    /** Caption block centre X in normalised video-content coords [0,1]. */
    private float captionCenterX = 0.5f;

    /** Caption block centre Y in normalised video-content coords [0,1]. */
    private float captionCenterY = 0.82f;

    /** Caption text height as a fraction of the video height. */
    private float captionSizeFraction = 0.060f;

    // ── Caption bindings — up to 3 caption tracks per clip (SPEC_20260829_CAPTION_LAYERS) ──
    public static final int MAX_CAPTION_BINDINGS = 3;

    /** One rendered caption track: which transcript, styled how, placed where. */
    public static final class CaptionBinding {
        @NonNull public String transcriptId;
        @NonNull public String styleId;
        public boolean enabled;
        public float centerX, centerY;
        public float sizeFraction;
        @NonNull public String label;
        /** FADE_KNOBS §2.5: per-binding opacity fades (0 = none). Clamped to clipDur/2 by setter. */
        public long fadeInMs;
        public long fadeOutMs;
        /**
         * Caption BOX width as a fraction of the canvas width (0.3–1.0, default 0.9 = the
         * historical hard-coded look) — SPEC_20260831_CAPTION_SLIDES resizable bounding box.
         * Position-family like centerX/Y, so it lives on the binding, not the style.
         */
        public float boxWidthFraction = 0.9f;
        /**
         * Vertical growth anchor (SPEC_20260831_CAPTION_SLIDES): which part of the box sits at
         * centerY when the text height changes. 0=center grows both ways, 1=top pinned (grows
         * down), 2=bottom pinned (grows up).
         */
        public int anchor = 0;
        /** Text justification within the box: 0=center, 1=left, 2=right. */
        public int justify = 0;

        public CaptionBinding() {
            this.transcriptId = "";
            this.styleId = "pop";
            this.enabled = true;
            this.centerX = 0.5f;
            this.centerY = 0.82f;
            this.sizeFraction = 0.060f;
            this.label = "Captions";
            this.fadeInMs = 0;
            this.fadeOutMs = 0;
        }

        public CaptionBinding(@NonNull String transcriptId, @NonNull String styleId,
                              boolean enabled, float centerX, float centerY,
                              float sizeFraction, @NonNull String label) {
            this.transcriptId = transcriptId;
            this.styleId = styleId != null ? styleId : "pop";
            this.enabled = enabled;
            this.centerX = Math.max(0f, Math.min(1f, centerX));
            this.centerY = Math.max(0f, Math.min(1f, centerY));
            this.sizeFraction = Math.max(0.02f, Math.min(0.6f, sizeFraction));
            this.label = label != null ? label : "Captions";
            this.fadeInMs = 0;
            this.fadeOutMs = 0;
        }

        @NonNull
        public CaptionBinding copy() {
            CaptionBinding c = new CaptionBinding(transcriptId, styleId, enabled, centerX, centerY, sizeFraction, label);
            c.fadeInMs = fadeInMs;
            c.fadeOutMs = fadeOutMs;
            c.boxWidthFraction = boxWidthFraction;
            c.anchor = anchor;
            c.justify = justify;
            return c;
        }

        /**
         * Put every field back from {@code o} (the same fields {@link #copy} carries), keeping
         * THIS object: undo steps hold bindings by reference, so a restore must not swap them.
         */
        public void setFrom(@NonNull CaptionBinding o) {
            transcriptId = o.transcriptId;
            styleId = o.styleId;
            enabled = o.enabled;
            centerX = o.centerX;
            centerY = o.centerY;
            sizeFraction = o.sizeFraction;
            label = o.label;
            fadeInMs = o.fadeInMs;
            fadeOutMs = o.fadeOutMs;
            boxWidthFraction = o.boxWidthFraction;
            anchor = o.anchor;
            justify = o.justify;
        }
    }

    @NonNull
    private final List<CaptionBinding> captionBindings = new ArrayList<>();

    // ── Caption text animation (SPEC_TEXT_ANIMATION, LEDGER §3g) ─────
    // Stored as enum NAMES rather than ordinals so reordering the enums cannot silently
    // re-point every existing project at a different preset, and so an unknown value from a
    // newer build degrades to the default instead of throwing. Defaults are the "off" state,
    // which keeps every project written before this feature rendering exactly as it did.

    /** {@code CaptionAnimator.Preset} name. {@code "NONE"} = no entrance/exit animation. */
    @NonNull
    private String captionAnimPreset = "NONE";

    /** {@code CaptionAnimator.Granularity} name — what animates as one unit. */
    @NonNull
    private String captionAnimGranularity = "WORD";

    /**
     * Entrance zone as a FRACTION OF EACH LINE's own display duration, 0…0.5. 0 is the natural
     * "off", which is why the animation needs no separate enable switch.
     *
     * <p><b>Not milliseconds.</b> See {@link #setCaptionAnimZones} for why the units were taken
     * away entirely rather than pinned down.</p>
     */
    private float captionAnimInPct = 0f;

    /** Exit zone as a fraction of each line's own display duration, 0…0.5. */
    private float captionAnimOutPct = 0f;

    // ── Loop / Ping-pong ─────────────────────────────────────────────

    /** Loop mode: 0=OFF, 1=LOOP (forward repeat), 2=PING_PONG (alternate), 3=STILL (freeze first/last frame). */
    public static final int LOOP_MODE_OFF = 0;
    public static final int LOOP_MODE_NORMAL = 1;
    public static final int LOOP_MODE_PING_PONG = 2;
    public static final int LOOP_MODE_STILL = 3;

    /**
     * PING-PONG PARKED (user decision 2026-07-02). True-reverse ping-pong (L2, baked reversed
     * segments) is DORMANT: it was buggy on-device (a reversed playlist item that failed to decode
     * blacked out the whole shared gapless player and the black spread across every clip; edge-drag
     * resize also fought the trim path). While this flag is true the entire L2 pipeline stays
     * PARKED but INTACT — no code deleted — behind these gates:
     *   • the loop drawer's ping-pong chip is disabled ("coming soon");
     *   • any clip that ALREADY has {@code loopMode == PING_PONG} (from a project saved before
     *     parking) DEGRADES GRACEFULLY to a plain forward NORMAL-loop wrap in BOTH preview and
     *     export — never black, never crash (see {@code MasterPlaybackEngine} eligibility gate via
     *     the resolver returning null, and {@code ExportManager.buildLoopExtensionItem}'s reverse
     *     gate);
     *   • NO reverse bake is ever kicked (incl. from resize) while parked.
     * Flip to {@code false} to un-park the L2 ping-pong path exactly as it was at 9d9539c.
     *
     * <p>UNPARKED (2026-07-03, tasks/PLAN_PINGPONG_UNPARK): the blackout amplifier is fixed —
     * MasterPlaybackEngine now has an onPlayerError that poisons a failing reversed URI and degrades
     * that clip to forward reps ONLY (scoped, no whole-timeline blackout), the reversed segments now
     * bake single-codec HEVC (hevc_mediacodec, hardened-libx264 fallback) so the playlist stays hvc1
     * end-to-end (no HEVC→AVC decoder swap at the seam), and the bake-complete auto-promote is gated
     * on a rebuild generation so a stale promote can't revert a resize. All 4 seams below reactivate.
     */
    public static final boolean PING_PONG_PARKED = false;

    private int loopMode = LOOP_MODE_OFF;

    /** Loop extension before the clip start (ms), rendered semi-transparent. */
    private long loopBeforeMs = 0;

    /** Loop extension after the clip end (ms), rendered semi-transparent. */
    private long loopAfterMs = 0;

    /** Tracks playback direction toggle for ping-pong (transient, not persisted). */
    private transient boolean pingPongForward = true;

    public int getLoopMode() { return loopMode; }
    public void setLoopMode(int mode) {
        this.loopMode = (mode == LOOP_MODE_NORMAL || mode == LOOP_MODE_PING_PONG || mode == LOOP_MODE_STILL) ? mode : LOOP_MODE_OFF;
        if (loopMode == LOOP_MODE_OFF) {
            loopBeforeMs = 0;
            loopAfterMs = 0;
        }
    }

    public long getLoopBeforeMs() { return loopBeforeMs; }
    public void setLoopBeforeMs(long ms) { this.loopBeforeMs = Math.max(0, ms); }

    public long getLoopAfterMs() { return loopAfterMs; }
    public void setLoopAfterMs(long ms) { this.loopAfterMs = Math.max(0, ms); }

    public boolean hasLoopExtension() {
        return loopMode != LOOP_MODE_OFF && (loopBeforeMs > 0 || loopAfterMs > 0);
    }

    public boolean isLoopModeLooping() {
        return loopMode == LOOP_MODE_NORMAL || loopMode == LOOP_MODE_PING_PONG;
    }

    /**
     * Total visual duration including loop extensions.
     */
    public long getVisualDurationMs() {
        return getTrimmedDurationMs() + loopBeforeMs + loopAfterMs;
    }

    /**
     * Map a timeline-visual position (0-based from clip start on the timeline)
     * to the corresponding absolute source position. Used for thumbnail rendering
     * in loop regions, playback seeking, and export frame mapping.
     *
     * @param visualMs position on the timeline relative to clip start
     * @return absolute source ms, or -1 if out of range
     */
    public long mapToSourceMs(long visualMs) {
        long trimmed = getTrimmedDurationMs();
        if (trimmed <= 0) return inPointMs;
        long visualDuration = getVisualDurationMs();
        if (visualMs < 0 || visualMs >= visualDuration) return -1;

        long posInBase = visualMs - loopBeforeMs;

        // Inside the base clip region
        if (posInBase >= 0 && posInBase < trimmed) {
            return inPointMs + (long) (posInBase * speedMultiplier);
        }

        // In loop extension
        if (loopMode == LOOP_MODE_OFF) {
            return posInBase < 0 ? inPointMs : outPointMs - 1;
        }

        // Still mode: freeze first frame backwards, last frame forwards
        if (loopMode == LOOP_MODE_STILL) {
            return posInBase < 0 ? inPointMs : outPointMs - 1;
        }

        // Compute which repetition and offset within it
        long absPos = posInBase < 0 ? -posInBase - 1 : posInBase - trimmed;
        long rep = absPos / trimmed;
        long offsetInRep = absPos % trimmed;

        if (loopMode == LOOP_MODE_NORMAL) {
            // Always forward
            return inPointMs + (long) (offsetInRep * speedMultiplier);
        } else {
            // Ping-pong: alternate direction each repetition
            if (rep % 2 == 0) {
                return inPointMs + (long) (offsetInRep * speedMultiplier);
            } else {
                return outPointMs - (long) (offsetInRep * speedMultiplier) - 1;
            }
        }
    }

    /** Toggle the ping-pong direction (called when playback wraps). */
    public void togglePingPongDirection() { pingPongForward = !pingPongForward; }
    public boolean isPingPongForward() { return pingPongForward; }

    /**
     * Opacity automation keyframes (the visual "fade" envelope on the clip).
     * Each keyframe is a (clip-local time in ms, opacity 0–1) point. Time is
     * measured from the START of this clip on the timeline (0 = clip start),
     * independent of trim so the envelope rides with the clip. Sorted ascending
     * by time. When non-empty, the interpolated opacity (see
     * {@link #opacityAtClipMs(long)}) overrides the default 1.0 on both preview
     * and export.
     */
    @NonNull
    private final List<OpacityKeyframe> opacityKeyframes = new ArrayList<>();

    /** A single point on the clip opacity envelope. */
    public static class OpacityKeyframe {
        /** Clip-local time in ms (0 = clip start on the timeline). */
        public long timeMs;
        /** Opacity 0.0–1.0 (0 = invisible, 1 = fully visible). */
        public float opacity;

        public OpacityKeyframe(long timeMs, float opacity) {
            this.timeMs = timeMs;
            this.opacity = opacity;
        }
    }

    @NonNull
    private final List<CaptionStyleKeyframe> captionStyleKeyframes = new ArrayList<>();

    /** A single keyframe in the caption style animation track. */
    public static class CaptionStyleKeyframe {
        /** Clip-local time in ms (0 = clip start on the timeline). */
        public long timeMs;
        /** CaptionStyle id (e.g. "pop", "zoom", "hidden"). */
        @NonNull public String styleId;

        public CaptionStyleKeyframe(long timeMs, @NonNull String styleId) {
            this.timeMs = timeMs;
            this.styleId = styleId;
        }
    }

    /** A single point on the clip volume envelope (for video clips that carry audio). */
    public static class VolumeKeyframe extends com.fadcam.ui.faditor.model.VolumeKeyframe {
        // DO NOT re-declare timeMs/volume here — they are INHERITED. This class did, and the
        // constructor assigns through super(...), so the shadowing copies stayed 0 while the
        // base copies held the real values. volumeAt() multiplies by the shadowed `volume`,
        // so the instant a video clip got a volume keyframe its audio went to zero and no
        // amount of raising the slider or un-muting could bring it back. Reported from the
        // device as "I could not get my voice back".
        //
        // Identical to the bug fixed in AudioClip.VolumeKeyframe — A7's carrier refactor
        // introduced it in BOTH subclasses. Field shadowing neither warns nor fails to
        // compile, so nothing but a behavioural check will ever catch it.

        /** @param timeMs clip-local ms. @param volume gain 0.0-2.0 (1 = original). */
        public VolumeKeyframe(long timeMs, float volume) {
            super(timeMs, volume);
        }
    }

    @NonNull
    private final List<VolumeKeyframe> volumeKeyframes = new ArrayList<>();

    private EffectStack effectStack = new EffectStack();

    /**
     * Present only when this clip is an AI-authored fullscreen slide. Carries the
     * authoring recipe (HTML + params); the rendered MP4 it points {@link #sourceUri}
     * at is a regenerable cache. Null for ordinary clips.
     */
    @Nullable
    private GeneratedSource generatedSource;

    /**
     * Create a new Clip from a video URI.
     *
     * @param sourceUri        URI of the source video file
     * @param sourceDurationMs total duration of the source video in ms
     */
    public Clip(@NonNull Uri sourceUri, long sourceDurationMs) {
        this.id = UUID.randomUUID().toString();
        this.sourceUri = sourceUri;
        this.inPointMs = 0;
        this.outPointMs = sourceDurationMs;
        this.sourceDurationMs = sourceDurationMs;
    }

    /**
     * Constructor for deserialization / cloning.
     */
    public Clip(@NonNull String id, @NonNull Uri sourceUri,
         long inPointMs, long outPointMs, long sourceDurationMs,
         float speedMultiplier, boolean audioMuted, float volumeLevel,
         int rotationDegrees, boolean flipHorizontal, boolean flipVertical,
         @NonNull String cropPreset,
         float cropLeft, float cropTop, float cropRight, float cropBottom) {
        this.id = id;
        this.sourceUri = sourceUri;
        this.inPointMs = inPointMs;
        this.outPointMs = outPointMs;
        this.sourceDurationMs = sourceDurationMs;
        this.speedMultiplier = speedMultiplier;
        this.audioMuted = audioMuted;
        this.volumeLevel = volumeLevel;
        this.rotationDegrees = rotationDegrees;
        this.flipHorizontal = flipHorizontal;
        this.flipVertical = flipVertical;
        this.cropPreset = cropPreset;
        this.cropLeft = cropLeft;
        this.cropTop = cropTop;
        this.cropRight = cropRight;
        this.cropBottom = cropBottom;
    }

    /**
     * Deep copy constructor. Creates a new clip with a fresh ID
     * but identical source, trim, and all effect settings.
     *
     * @param other the clip to copy
     */
    public Clip(@NonNull Clip other) {
        this(other, UUID.randomUUID().toString());
    }

    /**
     * Deep copy with an explicit id. Used when splitting a clip into two children
     * whose ids must be known to a follow-up operation (e.g. {@code REORDER_CLIPS}).
     *
     * @param other the clip to copy
     * @param newId the id to assign the copy
     */
    public Clip(@NonNull Clip other, @NonNull String newId) {
        this.id = newId;
        this.sourceUri = other.sourceUri;
        this.inPointMs = other.inPointMs;
        this.outPointMs = other.outPointMs;
        this.sourceDurationMs = other.sourceDurationMs;
        // label and hidden travel with a copy. SPLIT builds both halves through this
        // constructor, so leaving them out meant cutting a clip in two silently threw away
        // its name and un-hid a hidden clip. Both are plain values with no aliasing risk,
        // unlike `fx` — see the copy lint's EXPECTED list for the ones still owed a ruling.
        this.label = other.label;
        this.hidden = other.hidden;
        this.takeId = other.takeId;
        // passThrough travels with a copy (copy-lint ruling 2026-08-24). Its whole purpose
        // is "keep behaving exactly as it did": the readers (hitsInPreview in
        // FaditorEditorActivity, OverlayVideoPreviewView's touch interception, the lane
        // badge in LayerRowRenderer) ask "stop catching taps aimed at what is behind me" —
        // a property of the OBJECT, not of its trim window. Cutting an object in two does
        // not stop it covering the thing behind it; both halves keep the premise, so both
        // halves keep the flag. splitLinkedPartnerAndRecord splits overlay pairs through
        // this constructor, so dropping it here un-pass-through'd half of every linked
        // pair that got cut. Plain boolean — no aliasing risk.
        this.passThrough = other.passThrough;
        // Visual effects travel with a copy, DEEP. `this.fx = other.fx` would alias the
        // stack so editing one half of a split edited the other; FxStack.copy() already
        // deep-copies every card and its keyframes, so the safe form was one line away the
        // whole time. Splitting a clip used to discard its effects entirely.
        this.fx = other.fx == null ? null : other.fx.copy();
        this.speedMultiplier = other.speedMultiplier;
        this.pitchCompensation = other.pitchCompensation;
        this.audioMuted = other.audioMuted;
        this.overlayAudioEnabled = other.overlayAudioEnabled;
        this.voiceFxEnabled = other.voiceFxEnabled;
        this.pan = other.pan;
        this.channelMode = other.channelMode;
        this.panKeys.putAll(other.panKeys);
        this.cleanSoundFile = other.cleanSoundFile;
        this.parkedCleanSound = other.parkedCleanSound;
        this.cleanSoundKind = other.cleanSoundKind;
        // Audio effect cards travel with a copy (split, duplicate), DEEP, for the fx reason above.
        this.audioFx = other.audioFx == null ? null : other.audioFx.copy();
        this.volumeLevel = other.volumeLevel;
        this.rotationDegrees = other.rotationDegrees;
        this.flipHorizontal = other.flipHorizontal;
        this.flipVertical = other.flipVertical;
        this.cropPreset = other.cropPreset;
        this.cropLeft = other.cropLeft;
        this.cropTop = other.cropTop;
        this.cropRight = other.cropRight;
        this.cropBottom = other.cropBottom;
        this.imageClip = other.imageClip;
        for (long[] s : other.removedSpans) {
            this.removedSpans.add(new long[]{s[0], s[1]});
        }
        for (long[] s : other.silenceCandidates) {
            this.silenceCandidates.add(new long[]{s[0], s[1]});
        }
        // SHARED, not deep-copied. Every caller here is making another clip of the SAME
        // source — a split half, a duplicate, an AI split — so they are all windows onto
        // one recording's words. Deep-copying forked the transcript per clip, so a break or
        // a struck word added from one clip was invisible from its own sibling, and the
        // forks then drifted apart with every edit. Legacy forks already on disk are healed
        // at load by TranscriptSharing; this stops new ones being made.
        this.transcripts.addAll(other.transcripts);
        this.activeTranscriptIndex = other.activeTranscriptIndex;
        this.displayName = other.displayName;
        this.name = other.name; // split halves and duplicates keep the name (owner ruling 10-14)
        this.captionsEnabled = other.captionsEnabled;
        this.captionStyleId = other.captionStyleId;
        this.captionCenterX = other.captionCenterX;
        this.captionCenterY = other.captionCenterY;
        this.captionSizeFraction = other.captionSizeFraction;
        for (CaptionBinding b : other.captionBindings) {
            this.captionBindings.add(b.copy());
        }
        this.captionAnimPreset = other.captionAnimPreset;
        this.captionAnimGranularity = other.captionAnimGranularity;
        this.captionAnimInPct = other.captionAnimInPct;
        this.captionAnimOutPct = other.captionAnimOutPct;
        this.effectStack = new EffectStack(other.effectStack);
        this.zoomLevel = other.zoomLevel;
        this.zoomCenterX = other.zoomCenterX;
        this.zoomCenterY = other.zoomCenterY;
        // Volume keyframes are copied like every other keyframe list. They were MISSING
        // here, so `new Clip(other)` silently dropped the envelope — and both halves of a
        // split are built with this constructor, which meant splitting (or duplicating) a
        // clip destroyed its volume automation with no warning and no undo of its own.
        for (VolumeKeyframe kf : other.volumeKeyframes) {
            this.volumeKeyframes.add(new VolumeKeyframe(kf.timeMs, kf.volume));
        }
        for (OpacityKeyframe kf : other.opacityKeyframes) {
            this.opacityKeyframes.add(new OpacityKeyframe(kf.timeMs, kf.opacity));
        }
        for (CaptionStyleKeyframe kf : other.captionStyleKeyframes) {
            this.captionStyleKeyframes.add(new CaptionStyleKeyframe(kf.timeMs, kf.styleId));
        }
        this.generatedSource = other.generatedSource != null
                ? other.generatedSource.copy() : null;
        this.loopMode = other.loopMode;
        this.loopBeforeMs = other.loopBeforeMs;
        this.loopAfterMs = other.loopAfterMs;
        // Floating overlay (PiP) identity/placement (M-COMP-2 review fix: a copy
        // of an overlay clip must stay an overlay clip; null/defaults for masters).
        this.layerId = other.layerId;
        this.overlayStartMs = other.overlayStartMs;
        this.keyClockMs = other.keyClockMs;
        this.overlayTransform = other.overlayTransform != null
                ? other.overlayTransform.copy() : null;
        this.overlayBlendMode = other.overlayBlendMode;
        this.compositing = other.compositing != null ? other.compositing.copy() : null;
        this.masterFadeInMs = other.masterFadeInMs;
        this.masterFadeOutMs = other.masterFadeOutMs;
        // SPINE_TRANSFORM: a split/duplicate of a placed clip must stay placed — the two halves
        // of a split are the same shot and jumping back to fit-centre at the cut would read as
        // the split having destroyed the framing. Keyframes are DEEP-copied; aliasing the set
        // would make dragging the copy drag the original.
        this.spineCenterX = other.spineCenterX;
        this.spineCenterY = other.spineCenterY;
        this.spineScale = other.spineScale;
        this.spineScaleX = other.spineScaleX;
        this.spineScaleY = other.spineScaleY;
        this.spineRotationDeg = other.spineRotationDeg;
        this.rigidMotionBlur = other.rigidMotionBlur;
        this.motionBlurOff = other.motionBlurOff;
        this.motionBlurExportOnly = other.motionBlurExportOnly;
        this.rigidMotionShutter = other.rigidMotionShutter;
        this.rigidMotionShutterKeys = other.rigidMotionShutterKeys;
        this.motionBorrow = other.motionBorrow;
        this.spineTransform = other.spineTransform != null
                ? other.spineTransform.copy() : null;
        // SPEC ZB: the warp rides along, DEEP — beside the spine pose, not inside it. The
        // eight offsets are array-copied (the array is final and never shared); the bend is
        // cloned, because aliasing one MeshWarpSpec would make bending the copy bend the
        // original — the trap the sprite copy's comment describes. Curve reinstalled so the
        // copy eases exactly like the original.
        System.arraycopy(other.cornerPin, 0, this.cornerPin, 0, CornerPin.SIZE);
        this.mesh = other.mesh == null ? null : other.mesh.copy();
        this.installMeshCurve();
        // P010 stage 2: the pin rig rides with the mesh it built, deep for the same reason.
        this.puppet = other.puppet == null ? null : other.puppet.copy();
    }

    /**
     * Returns a copy of this clip pointing at a NEW source URI but keeping every
     * edit (trim, speed, volume, crop, rotation, removed spans). Used to relink
     * a clip whose original source can no longer be accessed.
     */
    @NonNull
    public Clip relinked(@NonNull Uri newUri) {
        Clip c = new Clip(id, newUri, inPointMs, outPointMs, sourceDurationMs,
                speedMultiplier, audioMuted, volumeLevel, rotationDegrees,
                flipHorizontal, flipVertical, cropPreset,
                cropLeft, cropTop, cropRight, cropBottom);
        // The clip's own fade in/out (its knobs on the spine) were dropped too; the copy lint
        // (run-copy-lint.sh) caught it 11-13.
        c.masterFadeInMs = masterFadeInMs;
        c.masterFadeOutMs = masterFadeOutMs;
        // These five were dropped, and relinked()'s own javadoc promises to keep "every
        // edit". Relinking happens when media has moved or been restored — precisely when
        // the user is already worried about their work — so losing their clip's name, its
        // visibility, its touch behaviour, its voice-FX choice and its whole visual effect
        // stack is the worst possible moment to lose anything at all.
        //
        // fx is DEEP-copied: `c.fx = fx` would alias the stack, so editing the relinked
        // clip would edit the original that is still in the project.
        c.label = label;
        c.hidden = hidden;
        c.passThrough = passThrough;
        c.voiceFxEnabled = voiceFxEnabled;
        c.pan = pan;
        c.channelMode = channelMode;
        c.panKeys.putAll(panKeys);
        c.cleanSoundFile = cleanSoundFile;
        c.parkedCleanSound = parkedCleanSound;
        c.cleanSoundKind = cleanSoundKind;
        c.fx = fx == null ? null : fx.copy();
        c.audioFx = audioFx == null ? null : audioFx.copy();
        c.imageClip = imageClip;
        c.removedSpans.addAll(removedSpans);
        c.transcripts.addAll(transcripts); // shared, not forked — see the copy constructor
        c.activeTranscriptIndex = activeTranscriptIndex;
        c.displayName = displayName;
        c.name = name;
        c.captionsEnabled = captionsEnabled;
        c.captionStyleId = captionStyleId;
        c.captionCenterX = captionCenterX;
        c.captionCenterY = captionCenterY;
        c.captionSizeFraction = captionSizeFraction;
        for (CaptionBinding b : captionBindings) {
            c.captionBindings.add(b.copy());
        }
        c.captionAnimPreset = captionAnimPreset;
        c.captionAnimGranularity = captionAnimGranularity;
        c.captionAnimInPct = captionAnimInPct;
        c.captionAnimOutPct = captionAnimOutPct;
        c.effectStack = new EffectStack(effectStack);
        c.pitchCompensation = pitchCompensation;
        c.overlayAudioEnabled = overlayAudioEnabled;
        c.zoomLevel = zoomLevel;
        c.zoomCenterX = zoomCenterX;
        c.zoomCenterY = zoomCenterY;
        // Same omission as the copy constructor: relinking media must not silently discard
        // the clip's volume automation.
        for (VolumeKeyframe kf : volumeKeyframes) {
            c.volumeKeyframes.add(new VolumeKeyframe(kf.timeMs, kf.volume));
        }
        for (OpacityKeyframe kf : opacityKeyframes) {
            c.opacityKeyframes.add(new OpacityKeyframe(kf.timeMs, kf.opacity));
        }
        for (CaptionStyleKeyframe kf : captionStyleKeyframes) {
            c.captionStyleKeyframes.add(new CaptionStyleKeyframe(kf.timeMs, kf.styleId));
        }
        c.generatedSource = generatedSource != null ? generatedSource.copy() : null;
        c.loopMode = loopMode;
        c.loopBeforeMs = loopBeforeMs;
        c.loopAfterMs = loopAfterMs;
        // Floating overlay (PiP) identity/placement — a relinked PiP must remain
        // a PiP on its layer (M-COMP-2 review fix).
        c.layerId = layerId;
        c.overlayStartMs = overlayStartMs;
        c.overlayTransform = overlayTransform != null ? overlayTransform.copy() : null;
        c.overlayBlendMode = overlayBlendMode;
        c.compositing = compositing != null ? compositing.copy() : null;
        // Relink preserves the clip id, so its dual-stream partner link stays valid.
        c.linkedClipId = linkedClipId;
        c.takeId = takeId;
        // SPINE_TRANSFORM: relinked()'s own javadoc promises to keep "every edit", and the
        // placement of a clip on the canvas is one — losing it while the user is already
        // recovering from moved media is exactly the wrong moment.
        c.spineCenterX = spineCenterX;
        c.spineCenterY = spineCenterY;
        c.spineScale = spineScale;
        c.spineScaleX = spineScaleX;
        c.spineScaleY = spineScaleY;
        c.spineRotationDeg = spineRotationDeg;
        c.rigidMotionBlur = rigidMotionBlur;
        c.motionBlurOff = motionBlurOff;
        c.motionBlurExportOnly = motionBlurExportOnly;
        c.rigidMotionShutter = rigidMotionShutter;
        c.rigidMotionShutterKeys = rigidMotionShutterKeys;
        c.motionBorrow = motionBorrow;
        c.spineTransform = spineTransform != null ? spineTransform.copy() : null;
        // SPEC ZB: relinked()'s own javadoc promises to keep "every edit", and the warp is
        // one. Deep, like the copy constructor above, for the same aliasing reason.
        System.arraycopy(cornerPin, 0, c.cornerPin, 0, CornerPin.SIZE);
        c.mesh = mesh == null ? null : mesh.copy();
        if (c.mesh != null) c.installMeshCurve();
        c.puppet = puppet == null ? null : puppet.copy();
        return c;
    }

    // ── Getters ──────────────────────────────────────────────────────

    @NonNull
    public String getId() {
        return id;
    }

    @Nullable
    public String getLabel() {
        return label;
    }

    @Override
    public void setLabel(@Nullable String label) {
        this.label = label;
    }

    @NonNull
    public Uri getSourceUri() {
        return sourceUri;
    }

    @Override
    public void setSourceUri(@NonNull Uri uri) {
        sourceUri = uri;
    }

    /**
     * AudioParams conformance ONLY — a Clip has no stored timeline offset, and must not
     * grow one. A MASTER clip's position is DERIVED by summation at view-build time
     * ({@code Timeline#getMasterTrack} walks {@code clips} with a duration cursor,
     * Timeline.java) and an OVERLAY clip's position is {@link #overlayStartMs}; a stored
     * value here was never read by anything (every {@code getOffsetMs()} call site in the
     * tree receives an {@link AudioClip}), so the field existed only to silently hold
     * whatever a copy forgot to carry — the dead-state bug in another costume. Deleted
     * rather than copied (copy-lint ruling 2026-08-24).
     */
    @Override
    public long getOffsetMs() {
        return 0;
    }

    /**
     * No-op for the same reason as {@link #getOffsetMs()}: position is derived, never
     * stored. Kept as a silent no-op rather than deleted because {@link AudioParams}
     * requires it and generic {@code AudioParams} consumers may call it on either
     * implementation.
     */
    @Override
    public void setOffsetMs(long ms) {
        // deliberately empty — see getOffsetMs()
    }


    /**
     * Repoint a generated slide's source at a freshly baked render file.
     * Slides are the ONE case where a clip's source legitimately moves: the
     * render is a per-trim-state cache artifact, not user media. No-ops for
     * ordinary clips so nothing else can ever silently rewrite a source.
     */
    public void repointGeneratedSlideSource(@NonNull Uri uri) {
        if (generatedSource == null) return;
        this.sourceUri = uri;
    }

    /**
     * The SECOND sanctioned source rewrite: consolidation copied this clip's media into the
     * project's own directory, and the model must now point at the copy.
     *
     * <p>Deliberately a separate, explicitly-named method rather than a general
     * {@code setSourceUri}. The guard above exists so "nothing else can ever silently rewrite a
     * source", and that property is worth keeping — a generic setter would dissolve it for every
     * future caller. Two named doors, each with a stated reason, is the point.</p>
     *
     * <p>Safe by construction at the call site: {@link
     * com.fadcam.ui.faditor.project.ProjectConsolidator} only calls this AFTER the bytes are on
     * disk and verified, and it never deletes the original — so this can move the reference from a
     * good file to another good file, and nowhere else.</p>
     */
    public void repointConsolidatedSource(@NonNull Uri uri) {
        this.sourceUri = uri;
    }

    public long getInPointMs() {
        return inPointMs;
    }

    public long getOutPointMs() {
        return outPointMs;
    }

    public long getSourceDurationMs() {
        return sourceDurationMs;
    }

    @Override public float soundSpeed() { return getSpeedMultiplier(); }

    public float getSpeedMultiplier() {
        return speedMultiplier;
    }

    public boolean isPitchCompensationEnabled() {
        return pitchCompensation;
    }

    public void setPitchCompensationEnabled(boolean enabled) {
        this.pitchCompensation = enabled;
    }

    public boolean isAudioMuted() {
        return audioMuted;
    }

    /** OVERLAY clips: does this PiP contribute audio? See {@link #overlayAudioEnabled}. */
    public boolean isOverlayAudioEnabled() {
        return overlayAudioEnabled;
    }

    public void setOverlayAudioEnabled(boolean enabled) {
        this.overlayAudioEnabled = enabled;
    }

    public float getVolumeLevel() {
        return volumeLevel;
    }

    public int getRotationDegrees() {
        return rotationDegrees;
    }

    public boolean isFlipHorizontal() {
        return flipHorizontal;
    }

    public boolean isFlipVertical() {
        return flipVertical;
    }

    @NonNull
    public String getCropPreset() {
        return cropPreset;
    }

    public float getCropLeft() { return cropLeft; }
    public float getCropTop() { return cropTop; }
    public float getCropRight() { return cropRight; }
    public float getCropBottom() { return cropBottom; }

    /**
     * Crop rectangle for a NAMED aspect preset, in NDC {@code {left, right, bottom, top}} —
     * the exact argument order {@code androidx.media3.effect.Crop} takes. Returns null for
     * "none"/"custom"/unknown.
     *
     * <p>This table lives here, rather than in the exporter, because BOTH the exporter and
     * the preview compositor have to agree about what a preset means; when they each had
     * their own idea, a preset-cropped clip blended uncropped through a transition and then
     * snapped to the cropped framing at the cut.</p>
     *
     * <p>The constants are written for a 16:9 source (which is why "1:1" and "16:9" are
     * no-ops). Do NOT "correct" them here: every consumer inherits whatever the Crop effect
     * actually does, and parity with the cut is the property that matters.</p>
     */
    @Nullable
    public static float[] cropRectNdc(@Nullable String preset) {
        if (preset == null) return null;
        switch (preset) {
            case "1:1":   return new float[]{-1f, 1f, -1f, 1f};
            case "16:9":  return new float[]{-1f, 1f, -1f, 1f};
            case "9:16":  return new float[]{-0.3125f, 0.3125f, -1f, 1f};
            case "4:3":   return new float[]{-0.833f, 0.833f, -1f, 1f};
            case "3:4":   return new float[]{-0.375f, 0.375f, -1f, 1f};
            case "21:9":  return new float[]{-1f, 1f, -0.643f, 0.643f};
            default:      return null;
        }
    }

    /**
     * The sub-rectangle of the source this clip actually shows, as image-space fractions
     * {@code {left, top, right, bottom}} with a TOP-LEFT origin, or null when the clip has no
     * effective crop (no preset, an unknown preset, a degenerate rect, or one so close to the
     * full frame that cropping is a no-op).
     *
     * <p>The single conversion every crop-aware path goes through, so the "custom" case and
     * the named-preset case cannot disagree. NDC y is bottom-up and image y is top-down,
     * which is why top/bottom swap in the mapping.</p>
     */
    @Nullable
    public float[] effectiveCropFractions() {
        float l, t, r, b;
        if ("custom".equals(cropPreset)) {
            l = cropLeft; t = cropTop; r = cropRight; b = cropBottom;
        } else {
            float[] ndc = cropRectNdc(cropPreset);
            if (ndc == null) return null;
            l = (ndc[0] + 1f) / 2f;   // NDC left  -> fraction from the left edge
            r = (ndc[1] + 1f) / 2f;   // NDC right
            t = (1f - ndc[3]) / 2f;   // NDC top    -> fraction from the TOP edge
            b = (1f - ndc[2]) / 2f;   // NDC bottom
        }
        float cw = r - l, ch = b - t;
        if (cw <= 0.01f || ch <= 0.01f || (cw >= 0.99f && ch >= 0.99f)) return null;
        return new float[]{l, t, r, b};
    }

    /**
     * This clip's crop in media3 {@code Crop} NDC order {@code {left, right, bottom, top}},
     * or null when the clip carries none — THE per-clip crop decision BOTH renderers call.
     *
     * <p>{@code ExportManager.assembleClipVideoEffects} builds its {@code Crop} effect from
     * this and nothing else; {@code FxLivePreviewController} hands the same clip's
     * {@link #effectiveCropFractions()} to the GL preview chain. Before this method existed,
     * the exporter owned its own inline copy of the "custom" conversion while the preview read
     * nothing at all — which is why a cropped clip exported cropped and previewed full-frame
     * (SPEC_20260825_PREVIEW_MATCHES_EXPORT §1). One method, two consumers, no third copy.</p>
     *
     * <p>Deliberately UNFILTERED, unlike {@link #effectiveCropFractions()}: a custom rect that
     * fractions would dismiss as a no-op still reaches the exporter exactly as the inline math
     * it replaces did, so switching the exporter onto this method cannot change exported bytes
     * (§4: any byte drift is a regression). The preview applies its own no-op filter by asking
     * THIS method's twin instead.</p>
     */
    @Nullable
    public float[] effectiveCropRectNdc() {
        if (cropPreset == null || "none".equals(cropPreset)) return null;
        if ("custom".equals(cropPreset)) {
            // Same arithmetic ExportManager carried inline at :2823-2826 — moved here, not
            // reimplemented, so the two renderers cannot drift apart again.
            return new float[]{
                    cropLeft * 2f - 1f,
                    cropRight * 2f - 1f,
                    1f - cropBottom * 2f,
                    1f - cropTop * 2f,
            };
        }
        return cropRectNdc(cropPreset);
    }

    /**
     * Whether this clip represents a still image rather than a video.
     */
    public boolean isImageClip() {
        return imageClip;
    }

    /**
     * Source-time removed spans (each {startMs,endMs}), mutate-in-place list.
     * Skipped in preview, drawn dark on the timeline, baked out on export.
     */
    @NonNull
    public List<long[]> getRemovedSpans() {
        return removedSpans;
    }

    public boolean hasRemovedSpans() {
        return !removedSpans.isEmpty();
    }

    /**
     * Replace all removed spans (kept as the same list object so views holding
     * a reference stay valid). Spans are clamped to the trim and merged.
     */
    public void setRemovedSpans(@NonNull List<long[]> spans) {
        removedSpans.clear();
        removedSpans.addAll(spans);
    }

    @NonNull
    public List<long[]> getSilenceCandidates() {
        return silenceCandidates;
    }

    public void setSilenceCandidates(@NonNull List<long[]> spans) {
        silenceCandidates.clear();
        silenceCandidates.addAll(spans);
    }

    /**
     * Effective (post-edit) trimmed duration in ms: the trimmed length minus
     * removed spans, divided by speed. This is what the clip contributes to the
     * exported video.
     */
    public long getEffectiveDurationMs() {
        long removed = 0;
        for (long[] s : removedSpans) {
            long a = Math.max(inPointMs, s[0]);
            long b = Math.min(outPointMs, s[1]);
            if (b > a) removed += b - a;
        }
        long raw = (outPointMs - inPointMs) - removed;
        return (long) (Math.max(0, raw) / speedMultiplier);
    }

    /**
     * Trimmed duration in milliseconds (respects speed multiplier).
     */
    public long getTrimmedDurationMs() {
        long raw = outPointMs - inPointMs;
        return (long) (raw / speedMultiplier);
    }

    // ── Setters (for trim handle updates) ────────────────────────────

    /**
     * Set the rotation in degrees (clamped to 0, 90, 180, 270).
     *
     * @param degrees rotation angle; rounded to nearest 90°
     */
    public void setRotationDegrees(int degrees) {
        this.rotationDegrees = ((degrees % 360) + 360) % 360;
        // Snap to nearest 90
        this.rotationDegrees = (Math.round(this.rotationDegrees / 90f) * 90) % 360;
    }

    public void setFlipHorizontal(boolean flip) {
        this.flipHorizontal = flip;
    }

    public void setFlipVertical(boolean flip) {
        this.flipVertical = flip;
    }

    /**
     * Set the crop preset.
     *
     * @param preset one of "none", "16:9", "9:16", "4:3", "3:4", "1:1", "21:9", "custom"
     */
    public void setCropPreset(@NonNull String preset) {
        this.cropPreset = preset;
    }

    /**
     * Set custom crop bounds (normalised 0.0 – 1.0).
     * Automatically sets cropPreset to "custom".
     */
    public void setCustomCropBounds(float left, float top, float right, float bottom) {
        this.cropPreset = "custom";
        this.cropLeft = Math.max(0f, Math.min(left, 1f));
        this.cropTop = Math.max(0f, Math.min(top, 1f));
        this.cropRight = Math.max(0f, Math.min(right, 1f));
        this.cropBottom = Math.max(0f, Math.min(bottom, 1f));
    }

    /**
     * Set the in-point (start trim position).
     *
     * @param ms milliseconds from start of source; clamped to [0, outPointMs)
     */
    public void setInPointMs(long ms) {
        this.inPointMs = Math.max(0, Math.min(ms, outPointMs - 1));
    }

    /**
     * Set the out-point (end trim position).
     *
     * @param ms milliseconds from start of source; clamped to (inPointMs, sourceDurationMs]
     */
    public void setOutPointMs(long ms) {
        this.outPointMs = Math.max(inPointMs + 1, Math.min(ms, sourceDurationMs));
    }

    public void setSpeedMultiplier(float speed) {
        this.speedMultiplier = Math.max(0.1f, Math.min(speed, 10.0f));
    }

    public void setAudioMuted(boolean muted) {
        this.audioMuted = muted;
    }

    public void setVolumeLevel(float level) {
        this.volumeLevel = Math.max(0f, Math.min(level, 2.0f));
    }


    public float getZoomLevel() { return zoomLevel; }
    public void setZoomLevel(float zoom) {
        this.zoomLevel = Math.max(1.0f, Math.min(zoom, 8.0f));
    }
    public float getZoomCenterX() { return zoomCenterX; }
    public float getZoomCenterY() { return zoomCenterY; }
    public void setZoomCenter(float x, float y) {
        this.zoomCenterX = Math.max(0f, Math.min(1f, x));
        this.zoomCenterY = Math.max(0f, Math.min(1f, y));
    }

    /**
     * Mark this clip as a still image clip (not video).
     *
     * @param imageClip true if this clip represents a still image
     */
    public void setImageClip(boolean imageClip) {
        this.imageClip = imageClip;
    }

    /**
     * Correct the source duration (e.g. after ExoPlayer reports the real duration
     * for fragmented MP4 files where MediaMetadataRetriever was inaccurate).
     *
     * @param ms corrected source duration in milliseconds
     */
    public void setSourceDurationMs(long ms) {
        this.sourceDurationMs = Math.max(1, ms);
    }

    @NonNull
    public EffectStack getEffectStack() {
        return effectStack;
    }

    /** AI-authored slide recipe, or null for an ordinary clip. */
    @Nullable
    public GeneratedSource getGeneratedSource() {
        return generatedSource;
    }

    public void setGeneratedSource(@Nullable GeneratedSource generatedSource) {
        this.generatedSource = generatedSource;
    }

    /** Whether this clip is an AI-authored animated slide. */
    public boolean isGeneratedSlide() {
        return generatedSource != null;
    }

    // ── Transcript & captions ────────────────────────────────────────

    /** All transcript versions for this clip (may be empty). */
    @NonNull
    public List<com.fadcam.ui.faditor.transcript.NamedTranscript> getTranscripts() {
        return transcripts;
    }

    public int getActiveTranscriptIndex() {
        return activeTranscriptIndex;
    }

    public void setActiveTranscriptIndex(int index) {
        this.activeTranscriptIndex = (index >= 0 && index < transcripts.size()) ? index : -1;
    }

    /**
     * The active transcript version, or null if none. Honors {@link #activeTranscriptIndex}
     * (the version chips / transcript panel set it) when valid; falls back to binding 0's
     * transcript so legacy single-caption readers keep working for freshly-bound clips.
     */
    @Nullable
    public com.fadcam.ui.faditor.transcript.NamedTranscript getActiveNamedTranscript() {
        if (activeTranscriptIndex >= 0 && activeTranscriptIndex < transcripts.size()) {
            return transcripts.get(activeTranscriptIndex);
        }
        if (!captionBindings.isEmpty()) {
            CaptionBinding b0 = captionBindings.get(0);
            int idx = indexOfTranscriptId(b0.transcriptId);
            if (idx >= 0) return transcripts.get(idx);
            return null;
        }
        return null;
    }

    /** The active transcript's words, or null if none — back-compat accessor. */
    @Nullable
    public com.fadcam.ui.faditor.transcript.Transcript getTranscript() {
        com.fadcam.ui.faditor.transcript.NamedTranscript nt = getActiveNamedTranscript();
        return nt == null ? null : nt.transcript;
    }

    /**
     * Add a transcript version and make it active. Returns the added version.
     */
    @NonNull
    public com.fadcam.ui.faditor.transcript.NamedTranscript addTranscript(
            @NonNull com.fadcam.ui.faditor.transcript.NamedTranscript named) {
        transcripts.add(named);
        activeTranscriptIndex = transcripts.size() - 1;
        return named;
    }

    /** Remove the version at index, fixing up the active selection and pruning bindings that pointed at it. */
    public void removeTranscript(int index) {
        if (index < 0 || index >= transcripts.size()) return;
        String removedId = transcripts.get(index).id;
        transcripts.remove(index);
        if (transcripts.isEmpty()) {
            activeTranscriptIndex = -1;
        } else if (activeTranscriptIndex >= transcripts.size()) {
            activeTranscriptIndex = transcripts.size() - 1;
        }
        // Prune bindings whose transcript no longer exists; binding wins over active index.
        captionBindings.removeIf(b -> removedId.equals(b.transcriptId));
        syncLegacyFromBindings();
    }

    public boolean hasTranscript() {
        com.fadcam.ui.faditor.transcript.Transcript t = getTranscript();
        return t != null && !t.isEmpty();
    }

    @Nullable
    public String getDisplayName() {
        return displayName;
    }

    public void setDisplayName(@Nullable String displayName) {
        this.displayName = displayName;
    }

    /** The person's own name for this clip, or null if none (see {@link #name}). */
    @Nullable
    public String getName() {
        return name;
    }

    /** Blank or null clears the name back to the automatic label. */
    public void setName(@Nullable String name) {
        this.name = (name == null || name.trim().isEmpty()) ? null : name.trim();
    }

    // ── Floating overlay-video accessors (M-COMP-2) ──────────────────

    /** @see #layerId */
    @Nullable
    public String getLayerId() {
        return layerId;
    }

    public void setLayerId(@Nullable String layerId) {
        this.layerId = layerId;
    }

    /** True when this clip is a floating overlay (PiP) rather than a master clip. */
    public boolean isOverlayClip() {
        return layerId != null;
    }

    /** @see #overlayStartMs */
    public long getOverlayStartMs() {
        return overlayStartMs;
    }

    public void setOverlayStartMs(long overlayStartMs) {
        this.overlayStartMs = Math.max(0, overlayStartMs);
    }

    /** Move the picture-in-picture: its motion, effect, mask and blur keys are on the project's clock and come along. */
    public void moveOverlayTo(long startMs) {
        final long before = overlayStartMs;
        setOverlayStartMs(startMs);
        KeyRide.by(overlayTransform, fx, compositing, this, overlayStartMs - before);
    }

    /**
     * Where on the timeline this film clip started when its project-clock keys (effects, masks, motion blur) were last
     * placed; -1 = not known yet. Not saved: {@link Timeline#syncFilmKeys} takes it from where the clip stands.
     */
    private transient long keyClockMs = -1L;

    long getKeyClockMs() { return keyClockMs; }

    void setKeyClockMs(long ms) { keyClockMs = ms; }

    /** This film clip now starts at {@code startMs}: its project-clock keys go there with it. */
    public void placeKeysAt(long startMs) {
        if (keyClockMs >= 0) KeyRide.by(overlayTransform, fx, compositing, this, startMs - keyClockMs);
        keyClockMs = startMs;
    }

    /**
     * The source position (ms) a floating overlay (PiP) shows at editor time {@code editorMs}: its
     * in-point plus the time since it started, times its speed. The ONE mapping every PiP picture
     * path uses (preview players and stills, both export frame readers), the same rate its sound
     * already used ({@code buildOverlayAudioSequence}). Each path used to add the time at 1x, so a
     * 2x PiP showed half-speed pictures over 2x sound and stopped halfway through its film (12-09).
     */
    public long overlaySourceMsAt(long editorMs) {
        long into = Math.max(0L, editorMs - overlayStartMs);
        return inPointMs + Math.round(into * (double) Math.max(0.1f, speedMultiplier));
    }

    /** @see #overlayTransform */
    @Nullable
    public com.fadcam.ui.faditor.keyframe.KeyframeSet getOverlayTransform() {
        return overlayTransform;
    }

    public void setOverlayTransform(
            @Nullable com.fadcam.ui.faditor.keyframe.KeyframeSet overlayTransform) {
        this.overlayTransform = overlayTransform;
    }

    /** @see #overlayBlendMode */
    @NonNull
    public String getOverlayBlendMode() {
        return overlayBlendMode;
    }

    /**
     * This object's own effect stack, created on first access.
     *
     * @see #fx
     */
    @NonNull
    public com.fadcam.ui.faditor.fx.FxStack getOrCreateFx() {
        if (fx == null) fx = new com.fadcam.ui.faditor.fx.FxStack();
        return fx;
    }

    /** This object's effect stack, or null when it has never had one. @see #fx */
    @Nullable
    public com.fadcam.ui.faditor.fx.FxStack getFx() { return fx; }

    public void setFx(@Nullable com.fadcam.ui.faditor.fx.FxStack v) {
        // ONCE ATTACHED, THE INSTANCE STAYS. This used to null an empty stack so an object that
        // briefly had an effect serialized as it did before — but ProjectStorage already skips
        // an empty stack when writing, so the file is identical either way, and nulling the
        // field had a real cost: the FX panel holds this exact object. Deleting the last card
        // detached it mid-edit, the next getOrCreateFx minted a SECOND stack, and a recorded
        // undo step then restored the first one onto a clip whose panel was bound to the other.
        // The card came back, the effect did not, and the next edit dropped it again.
        fx = v;
    }

    /** True when this clip's own effects would change any pixel. */
    public boolean hasActiveFx() {
        return fx != null && !fx.active().isEmpty();
    }

    /** @see #compositing */
    @Nullable
    public CompositingSpec getCompositing() {
        return compositing;
    }

    /** An empty spec normalizes to null so serialization stays omit-clean. */
    public void setCompositing(@Nullable CompositingSpec spec) {
        this.compositing = spec != null && spec.isEmpty() ? null : spec;
    }

    public void setOverlayBlendMode(@Nullable String overlayBlendMode) {
        this.overlayBlendMode = overlayBlendMode == null ? "NORMAL" : overlayBlendMode;
    }

    /** @see #takeId */
    @Nullable
    public String getTakeId() {
        return takeId;
    }

    /** @see #takeId */
    public void setTakeId(@Nullable String takeId) {
        this.takeId = takeId;
    }

    /** @see #linkedClipId */
    @Nullable
    public String getLinkedClipId() {
        return linkedClipId;
    }

    /** @see #linkedClipId — pass null to unlink. */
    public void setLinkedClipId(@Nullable String linkedClipId) {
        this.linkedClipId = linkedClipId;
    }

    /** True when this clip was recorded as a synced dual-stream pair with another. */
    public boolean isLinked() {
        return linkedClipId != null;
    }

    // ── CaptionBindings (SPEC_20260829_CAPTION_LAYERS) ─────────────────

    @NonNull
    public List<CaptionBinding> getCaptionBindings() { return captionBindings; }

    @NonNull
    public List<CaptionBinding> getEnabledCaptionBindings() {
        List<CaptionBinding> out = new ArrayList<>();
        for (CaptionBinding b : captionBindings) if (b.enabled) out.add(b);
        return out;
    }

    public boolean canAddCaptionBinding() { return captionBindings.size() < MAX_CAPTION_BINDINGS; }

    public boolean addCaptionBinding(@NonNull CaptionBinding binding) {
        if (captionBindings.size() >= MAX_CAPTION_BINDINGS) return false;
        captionBindings.add(binding);
        syncLegacyFromBindings();
        return true;
    }

    public void removeCaptionBinding(int index) {
        if (index < 0 || index >= captionBindings.size()) return;
        captionBindings.remove(index);
        syncLegacyFromBindings();
    }

    @Nullable
    public CaptionBinding findCaptionBinding(@NonNull String transcriptId) {
        for (CaptionBinding b : captionBindings) if (transcriptId.equals(b.transcriptId)) return b;
        return null;
    }

    /** Replace bindings wholesale (used by storage migration / undo). Enforces cap of 3. */
    public void setCaptionBindings(@NonNull List<CaptionBinding> bindings) {
        captionBindings.clear();
        int n = Math.min(bindings.size(), MAX_CAPTION_BINDINGS);
        for (int i = 0; i < n; i++) captionBindings.add(bindings.get(i).copy());
        syncLegacyFromBindings();
    }

    /** Keep legacy scalar fields mirroring binding 0 for one release (backward open). */
    public void syncLegacyFromBindings() {
        if (captionBindings.isEmpty()) {
            captionsEnabled = false;
            return;
        }
        CaptionBinding b0 = captionBindings.get(0);
        captionsEnabled = b0.enabled;
        captionStyleId = b0.styleId != null ? b0.styleId : "pop";
        captionCenterX = b0.centerX;
        captionCenterY = b0.centerY;
        captionSizeFraction = b0.sizeFraction;
        // Also keep activeTranscriptIndex pointing at b0's transcript for old readers of getTranscript().
        int idx = indexOfTranscriptId(b0.transcriptId);
        // Keep the legacy index pointing at b0 only while it is unset/stale — never override
        // a valid selection, or the transcript panel snaps back to b0 on every binding edit.
        if (idx >= 0 && (activeTranscriptIndex < 0 || activeTranscriptIndex >= transcripts.size())) {
            activeTranscriptIndex = idx;
        }
    }

    private int indexOfTranscriptId(@Nullable String id) {
        if (id == null) return -1;
        for (int i = 0; i < transcripts.size(); i++) {
            if (id.equals(transcripts.get(i).id)) return i;
        }
        return -1;
    }

    /** Resolve a binding's transcript, or null if its id no longer exists. */
    @Nullable
    public com.fadcam.ui.faditor.transcript.NamedTranscript transcriptForBinding(@NonNull CaptionBinding b) {
        int idx = indexOfTranscriptId(b.transcriptId);
        return idx >= 0 ? transcripts.get(idx) : null;
    }

    // Legacy alias — when bindings exist these mirror binding 0; otherwise they read/write the scalar.
    public boolean isCaptionsEnabled() {
        if (!captionBindings.isEmpty()) return captionBindings.get(0).enabled;
        return captionsEnabled;
    }

    public void setCaptionsEnabled(boolean enabled) {
        if (!captionBindings.isEmpty()) {
            captionBindings.get(0).enabled = enabled;
        }
        this.captionsEnabled = enabled;
    }

    @NonNull
    public String getCaptionStyleId() {
        if (!captionBindings.isEmpty()) return captionBindings.get(0).styleId;
        return captionStyleId;
    }

    public void setCaptionStyleId(@NonNull String id) {
        if (!captionBindings.isEmpty()) captionBindings.get(0).styleId = id;
        this.captionStyleId = id;
    }

    public float getCaptionCenterX() {
        if (!captionBindings.isEmpty()) return captionBindings.get(0).centerX;
        return captionCenterX;
    }

    public float getCaptionCenterY() {
        if (!captionBindings.isEmpty()) return captionBindings.get(0).centerY;
        return captionCenterY;
    }

    public void setCaptionCenter(float x, float y) {
        float cx = Math.max(0f, Math.min(1f, x));
        float cy = Math.max(0f, Math.min(1f, y));
        if (!captionBindings.isEmpty()) {
            captionBindings.get(0).centerX = cx;
            captionBindings.get(0).centerY = cy;
        }
        this.captionCenterX = cx;
        this.captionCenterY = cy;
    }

    public float getCaptionSizeFraction() {
        if (!captionBindings.isEmpty()) return captionBindings.get(0).sizeFraction;
        return captionSizeFraction;
    }

    public void setCaptionSizeFraction(float f) {
        float v = Math.max(0.02f, Math.min(0.6f, f));
        if (!captionBindings.isEmpty()) captionBindings.get(0).sizeFraction = v;
        this.captionSizeFraction = v;
    }

    // ── Caption text animation (SPEC_TEXT_ANIMATION) ─────────────────

    @NonNull
    public String getCaptionAnimPreset() { return captionAnimPreset; }

    public void setCaptionAnimPreset(@NonNull String presetName) {
        this.captionAnimPreset = presetName;
    }

    @NonNull
    public String getCaptionAnimGranularity() { return captionAnimGranularity; }

    public void setCaptionAnimGranularity(@NonNull String granularityName) {
        this.captionAnimGranularity = granularityName;
    }

    public float getCaptionAnimInPct() { return captionAnimInPct; }

    public float getCaptionAnimOutPct() { return captionAnimOutPct; }

    /**
     * Set both animation zones at once, each clamped to {@code [0, 0.5]}.
     *
     * <p>Both zones go through this ONE setter deliberately, so the range control, an AI edit and
     * a future text-box caret all inherit the clamp rather than each remembering it.</p>
     *
     * <p><b>These are FRACTIONS OF ONE LINE, not durations.</b> The previous form was source ms,
     * and had to be held in source ms by hand so a speed-adjusted clip would not animate over the
     * wrong span — the exact class of mistake LEDGER §3g originally was. A fraction has no units,
     * so it is correct in both bases by construction and there is nothing left to get wrong. It
     * is also the only form that can be authored once for a whole video: a duration means "most
     * of the line" on a short phrase and "a flicker" on a long one, whereas 50% means 50% at
     * every line length.</p>
     *
     * <p>The 0.5 cap is the model rather than a safety rail: at 0.5/0.5 the entrance ends exactly
     * where the exit begins, at every line length, which is the user's own description of full
     * travel. Because each is capped at 0.5 independently, their sum can never exceed 1 — so
     * unlike the ms form there is no cross-constraint and no excess to take off the exit.</p>
     */
    public void setCaptionAnimZones(float inPct, float outPct) {
        this.captionAnimInPct =
                com.fadcam.ui.faditor.transcript.CaptionAnimator.clampZonePct(inPct);
        this.captionAnimOutPct =
                com.fadcam.ui.faditor.transcript.CaptionAnimator.clampZonePct(outPct);
    }

    // ── Caption style keyframes ───────────────────────────────────────

    @NonNull
    public List<CaptionStyleKeyframe> getCaptionStyleKeyframes() { return captionStyleKeyframes; }

    public boolean hasCaptionStyleKeyframes() { return !captionStyleKeyframes.isEmpty(); }

    /** Tolerance (ms) used to snap a playhead position onto an existing keyframe. */
    public static final long CAPTION_STYLE_KEYFRAME_TOLERANCE_MS = 50;

    public void addOrUpdateCaptionStyleKeyframe(long timeMs, @NonNull String styleId) {
        timeMs = Math.max(0, timeMs);
        for (CaptionStyleKeyframe kf : captionStyleKeyframes) {
            if (Math.abs(kf.timeMs - timeMs) <= CAPTION_STYLE_KEYFRAME_TOLERANCE_MS) {
                kf.styleId = styleId;
                // Keep the scalar base style in sync with keyframe[0] so that the span
                // BEFORE the first keyframe (and the fallback used once all keyframes are
                // removed) always reflects the most recently chosen style, not whatever
                // captionStyleId happened to be when keyframe mode was first armed.
                sortCaptionStyleKeyframes();
                if (!captionStyleKeyframes.isEmpty() && captionStyleKeyframes.get(0) == kf) {
                    captionStyleId = styleId;
                }
                return;
            }
        }
        captionStyleKeyframes.add(new CaptionStyleKeyframe(timeMs, styleId));
        sortCaptionStyleKeyframes();
        if (captionStyleKeyframes.get(0).timeMs == timeMs) {
            // New keyframe became (or already was) the earliest one — same sync as above.
            captionStyleId = styleId;
        }
    }

    /** Remove the keyframe nearest to timeMs (within tolerance). */
    public void removeCaptionStyleKeyframe(long timeMs) {
        for (int i = 0; i < captionStyleKeyframes.size(); i++) {
            if (Math.abs(captionStyleKeyframes.get(i).timeMs - timeMs) <= CAPTION_STYLE_KEYFRAME_TOLERANCE_MS) {
                boolean wasFirst = (i == 0);
                captionStyleKeyframes.remove(i);
                if (wasFirst && !captionStyleKeyframes.isEmpty()) {
                    // The removed keyframe was the earliest one — the next remaining
                    // keyframe's style now governs the span from clip-start up to its own
                    // time, so it should "extend back" rather than reverting to a stale
                    // base style (spec: caption-style-keyframe UX point 4).
                    captionStyleId = captionStyleKeyframes.get(0).styleId;
                }
                return;
            }
        }
    }

    /** Remove the keyframe at the given list index. */
    public void removeCaptionStyleKeyframeAt(int index) {
        if (index >= 0 && index < captionStyleKeyframes.size()) {
            captionStyleKeyframes.remove(index);
        }
    }

    public void clearCaptionStyleKeyframes() { captionStyleKeyframes.clear(); }

    /** Replace all caption-style keyframes (used by undo/redo). Deep-copies, clamps and sorts. */
    public void setCaptionStyleKeyframes(@NonNull List<CaptionStyleKeyframe> kfs) {
        captionStyleKeyframes.clear();
        for (CaptionStyleKeyframe kf : kfs) {
            captionStyleKeyframes.add(new CaptionStyleKeyframe(Math.max(0, kf.timeMs), kf.styleId));
        }
        sortCaptionStyleKeyframes();
        // Keep the scalar base style derived from keyframe[0] (see addOrUpdate/remove) so
        // undo/redo of a keyframe-list change is fully self-contained — restoring the list
        // alone reproduces the correct pre-first-keyframe span without a separate
        // captionStyleId snapshot in the undo action.
        if (!captionStyleKeyframes.isEmpty()) {
            captionStyleId = captionStyleKeyframes.get(0).styleId;
        }
    }

    private void sortCaptionStyleKeyframes() {
        java.util.Collections.sort(captionStyleKeyframes,
                java.util.Comparator.comparingLong(k -> k.timeMs));
    }

    /**
     * The effective caption style ID at a given clip-local time (ms).
     * Returns the clip's base {@link #captionStyleId} when there are no
     * keyframes, or when {@code clipMs} is before the first keyframe.
     * Otherwise flat-held from the preceding keyframe.
     */
    @NonNull
    public String captionStyleAtClipMs(long clipMs) {
        if (captionStyleKeyframes.isEmpty()) return captionStyleId;
        sortCaptionStyleKeyframes();
        if (clipMs < captionStyleKeyframes.get(0).timeMs) return captionStyleId;
        CaptionStyleKeyframe best = captionStyleKeyframes.get(0);
        for (CaptionStyleKeyframe kf : captionStyleKeyframes) {
            if (kf.timeMs <= clipMs) best = kf;
            else break;
        }
        return best.styleId;
    }

    // ── Volume keyframes (audio gain envelope for video clips) ───────

    /** The volume envelope keyframes (sorted ascending by time). */
    @NonNull
    public List<? extends VolumeKeyframe> getVolumeKeyframes() { return volumeKeyframes; }

    public boolean hasVolumeKeyframes() { return !volumeKeyframes.isEmpty(); }

    /**
     * Gain at {@code clipLocalMs}, honouring the envelope when there is one and falling back to
     * the flat {@link #getVolumeLevel()} when there is not.
     *
     * <p>Reads through {@link VolumeEnvelope}, the same curve the export's audio processor
     * runs, so a fade heard in the preview is the fade written to the file. The per-clip level
     * MULTIPLIES the envelope rather than replacing it — muting or ducking a clip must not
     * silently discard an authored fade, and that is also exactly how the export composes the
     * two.</p>
     */
    public float volumeAt(long clipLocalMs) {
        if (volumeKeyframes.isEmpty()) return volumeLevel;
        int n = volumeKeyframes.size();
        long[] times = new long[n];
        float[] vols = new float[n];
        for (int i = 0; i < n; i++) {
            times[i] = volumeKeyframes.get(i).timeMs;
            vols[i] = volumeKeyframes.get(i).volume * volumeLevel;
        }
        return VolumeEnvelope.gainAt(times, vols, clipLocalMs, volumeLevel);
    }

    /** Replace all keyframes (used on project load). Sorts and clamps. */
    @Override
    public void setVolumeKeyframes(@NonNull List<? extends com.fadcam.ui.faditor.model.VolumeKeyframe> kfs) {
        volumeKeyframes.clear();
        for (com.fadcam.ui.faditor.model.VolumeKeyframe kf : kfs) {
            volumeKeyframes.add(new VolumeKeyframe(
                    Math.max(0, kf.timeMs), Math.max(0f, Math.min(kf.volume, 2.0f))));
        }
        sortVolumeKeyframes();
    }

    /**
     * Add a keyframe at {@code timeMs} (clip-local), or update the volume of
     * an existing keyframe at (approximately) the same time.
     */
    public void addOrUpdateVolumeKeyframe(long timeMs, float volume) {
        timeMs = Math.max(0, timeMs);
        volume = Math.max(0f, Math.min(volume, 2.0f));
        for (VolumeKeyframe kf : volumeKeyframes) {
            if (Math.abs(kf.timeMs - timeMs) <= 60) {
                kf.volume = volume;
                sortVolumeKeyframes();
                return;
            }
        }
        volumeKeyframes.add(new VolumeKeyframe(timeMs, volume));
        sortVolumeKeyframes();
    }

    public void clearVolumeKeyframes() { volumeKeyframes.clear(); }

    private void sortVolumeKeyframes() {
        java.util.Collections.sort(volumeKeyframes,
                java.util.Comparator.comparingLong(k -> k.timeMs));
    }

    /**
     * Legacy alias for {@link #volumeAt(long)} — the FINAL gain at clip-local ms.
     *
     * <p>B1.Q: this used to be a SECOND, absolute interpolation over the raw stored values,
     * disagreeing with {@link #volumeAt} (which multiplies the envelope by
     * {@code volumeLevel}) whenever the level was not 100%. Two readers of one envelope is
     * how preview and export drift, so this now just forwards. No caller changed.</p>
     */
    /**
     * Write an envelope keyframe from a FINAL GAIN — the number the user sees on a slider and
     * hears from the speaker (0..2) — converting into the MULTIPLIER space the store has held
     * since B1.Q ("fades stack", JoyRaptor 2026-08-23).
     *
     * <p>This is the write-side twin of {@code gainAtClipMs}, which absorbs the multiply on the
     * read side. Both conversions live in the model for the same reason: every caller outside
     * it thinks in final gain, and a caller that divides for itself is a second definition of
     * what a keyframe means — which is exactly how the preview and the file drift apart.</p>
     *
     * <p>A level at or near zero cannot be divided by. The clip is silent at any multiplier in
     * that state, so the raw value is stored rather than producing an infinity; this mirrors the
     * guard the load-time migration uses.</p>
     */
    public void addOrUpdateFinalGainKeyframe(long timeMs, float finalGain) {
        float lvl = getVolumeLevel();
        addOrUpdateVolumeKeyframe(timeMs, lvl > 0.0001f ? finalGain / lvl : finalGain);
    }

    public float gainAtClipMs(long clipMs) {
        return volumeAt(clipMs);
    }

    // ── AudioParams interface implementation (A7 shared carrier) ───────

    @Override
    public boolean isMuted() {
        return audioMuted;
    }

    @Override
    public void setMuted(boolean muted) {
        audioMuted = muted;
    }

    @Override
    public boolean isVoiceFxEnabled() {
        return voiceFxEnabled;
    }

    @Override
    public void setVoiceFxEnabled(boolean enabled) {
        this.voiceFxEnabled = enabled;
    }

    @Override
    @Nullable
    public com.fadcam.ui.faditor.audio.fx.AudioFxStack getAudioFx() { return audioFx; }

    @Override
    @NonNull
    public com.fadcam.ui.faditor.audio.fx.AudioFxStack getOrCreateAudioFx() {
        if (audioFx == null) audioFx = new com.fadcam.ui.faditor.audio.fx.AudioFxStack();
        return audioFx;
    }

    @Override
    public void setAudioFx(@Nullable com.fadcam.ui.faditor.audio.fx.AudioFxStack stack) {
        audioFx = stack;
    }

    // ── A7 shared audio carrier ───────────────────────────────────────
    // A7 emitted these stubs THREE times over, which does not compile ("method is already
    // defined") and took the whole tree down. Deduped 2026-08-23. A Clip has no baked source
    // and no pan of its own — both belong to AudioClip — so these stay honest no-ops.

    @Override
    public boolean isBakedSource() {
        return false;
    }

    /** AUD-1c: the clean copy that plays instead of the file's own sound, or null (the original). */
    @Nullable
    public String getCleanSoundFile() {
        return cleanSoundFile;
    }

    public void setCleanSoundFile(@Nullable String path) {
        cleanSoundFile = path;
    }

    /** AUD-1c: the clean copy kept while the card is Off. */
    @Nullable
    public String getParkedCleanSound() {
        return parkedCleanSound;
    }

    public void setParkedCleanSound(@Nullable String path) {
        parkedCleanSound = path;
    }

    @Nullable
    public String getCleanSoundKind() {
        return cleanSoundKind;
    }

    public void setCleanSoundKind(@Nullable String kind) {
        cleanSoundKind = kind;
    }

    /** AUD-1c: the clip shows a clean-up card (On or Off). */
    public boolean hasCleanSound() {
        return cleanSoundFile != null || parkedCleanSound != null;
    }

    @Override
    public String getBakedFromUri() {
        return null;
    }

    @Override
    public String getBakedFromFile() {
        return null;
    }

    @Override
    public void setBakedFrom(@Nullable String originalUri, @Nullable String bakedFilePath) {
        // No-op for Clip.
    }

    @Override
    public float getPan() {
        return pan;
    }

    @Override
    public void setPan(float pan) {
        this.pan = Math.max(-1f, Math.min(1f, pan));
    }

    @Override public int getChannelMode() { return channelMode; }

    @Override public void setChannelMode(int mode) { this.channelMode = PanShape.clampMode(mode); }

    @Override public java.util.SortedMap<Long, Float> getPanKeys() { return java.util.Collections.unmodifiableSortedMap(panKeys); }

    @Override public void setPanKeys(@NonNull java.util.Map<Long, Float> keys) {
        panKeys.clear();
        for (java.util.Map.Entry<Long, Float> e : keys.entrySet()) {
            if (e.getKey() == null || e.getValue() == null) continue;
            panKeys.put(Math.max(0L, e.getKey()), Math.max(-1f, Math.min(1f, e.getValue())));
        }
    }

    // ── Spine canvas transform (SPINE_TRANSFORM) ─────────────────────
    //
    // WHERE THIS CLIP'S PICTURE SITS ON THE CANVAS, when it is a MASTER (spine) clip. Until this
    // existed a spine clip had exactly one placement — fit-centred — and the only way to reframe
    // it was the crop tool. JoyRaptor asked for left/right justification, free movement and rotation
    // "AS IF THEY WERE A LANE — but have them still take up the spine as a clip".
    //
    // THE DEFAULTS ARE TODAY'S BEHAVIOUR TO THE FLOAT: centre 0.5/0.5, every scale 1, zero
    // rotation is exactly the fit-centre step both renderers already do, and both of them gate
    // their new pass on SpineTransform.isIdentity(). A project that has never touched this
    // renders through the identical pass list it always did.
    //
    // The semantics of each number, the aspect handling, how it composes with crop and why it is
    // affine-only all live in SpineTransform — this is just the storage.

    private float spineCenterX = 0.5f;
    private float spineCenterY = 0.5f;
    private float spineScale = 1f;
    private float spineScaleX = 1f;
    private float spineScaleY = 1f;
    private float spineRotationDeg = 0f;
    private boolean rigidMotionBlur;
    private MotionShutter.Controls rigidMotionShutter = MotionShutter.Controls.NATURAL;
    private com.fadcam.ui.faditor.motion.ShutterKeys rigidMotionShutterKeys =
            com.fadcam.ui.faditor.motion.ShutterKeys.EMPTY;

    @NonNull public com.fadcam.ui.faditor.motion.ShutterKeys getRigidMotionShutterKeys() {
        return rigidMotionShutterKeys;
    }

    public void setRigidMotionShutterKeys(@NonNull com.fadcam.ui.faditor.motion.ShutterKeys keys) {
        rigidMotionShutterKeys = java.util.Objects.requireNonNull(keys);
    }

    @NonNull public MotionShutter.Controls getRigidMotionShutter() { return rigidMotionShutter; }

    public void setRigidMotionShutter(@NonNull MotionShutter.Controls controls) {
        rigidMotionShutter = java.util.Objects.requireNonNull(controls);
    }

    public boolean isRigidMotionBlurEnabled() { return rigidMotionBlur; }

    public void setRigidMotionBlurEnabled(boolean enabled) { rigidMotionBlur = enabled; }

    /** STU-7 §K.3: card kept, nothing drawn (see MotionBlurItem). */
    private boolean motionBlurOff;
    /** STU-7 §K.3: exported, never drawn in the editor. */
    private boolean motionBlurExportOnly;

    @Override public boolean isMotionBlurOff() { return motionBlurOff; }

    @Override public void setMotionBlurOff(boolean off) { motionBlurOff = off; }

    @Override public boolean isMotionBlurExportOnly() { return motionBlurExportOnly; }

    @Override public void setMotionBlurExportOnly(boolean exportOnly) { motionBlurExportOnly = exportOnly; }

    /** STU-7 step 3: the effect layer's blur, set by MotionLayers.resolve; never saved. */
    @Nullable private transient volatile com.fadcam.ui.faditor.motion.MotionBorrow motionBorrow;

    @Override @Nullable public com.fadcam.ui.faditor.motion.MotionBorrow getMotionBorrow() { return motionBorrow; }

    @Override public void setMotionBorrow(@Nullable com.fadcam.ui.faditor.motion.MotionBorrow borrow) { motionBorrow = borrow; }

    /**
     * Optional animation of the six numbers above, in CLIP-LOCAL milliseconds — the same time
     * base {@link #opacityAtClipMs} uses, so the exporter's {@code presentationTimeUs} minus the
     * item's timeline offset resolves it without a second convention.
     *
     * <p>Null (and empty) = "not armed": the statics are the pose. That is
     * {@code TextOverlayItem.isArmed}'s rule, restated for a clip.</p>
     */
    @Nullable
    private com.fadcam.ui.faditor.keyframe.KeyframeSet spineTransform;

    public float getSpineCenterX() { return spineCenterX; }
    public float getSpineCenterY() { return spineCenterY; }
    public float getSpineScale() { return spineScale; }
    public float getSpineScaleX() { return spineScaleX; }
    public float getSpineScaleY() { return spineScaleY; }
    public float getSpineRotationDeg() { return spineRotationDeg; }

    public void setSpineCenter(float cx, float cy) {
        this.spineCenterX = com.fadcam.ui.faditor.keyframe.KeyframeSet.clampPos(cx, 4f);
        this.spineCenterY = com.fadcam.ui.faditor.keyframe.KeyframeSet.clampPos(cy, 4f);
    }

    public void setSpineScale(float s) {
        this.spineScale = clampSpineScale(s);
    }

    public void setSpineScaleXY(float sx, float sy) {
        this.spineScaleX = clampSpineScale(sx);
        this.spineScaleY = clampSpineScale(sy);
    }

    public void setSpineRotationDeg(float deg) {
        this.spineRotationDeg = Float.isNaN(deg) || Float.isInfinite(deg) ? 0f : deg;
    }

    /**
     * Rail a scale into the drawable range, KEEPING ITS SIGN.
     *
     * <p>A negative scale is a mirror, and it is how the transform surface's flip is expressed —
     * one number, already carried by the shader's matrix, instead of a second boolean and a second
     * branch in two renderers. Taking the absolute value here would silently turn every flip into
     * a no-op.</p>
     */
    private static float clampSpineScale(float v) {
        if (Float.isNaN(v) || Float.isInfinite(v)) return 1f;
        float sign = v < 0f ? -1f : 1f;
        float a = Math.abs(v);
        if (a < SpineTransform.MIN_SCALE) a = SpineTransform.MIN_SCALE;
        if (a > SpineTransform.MAX_SCALE) a = SpineTransform.MAX_SCALE;
        return sign * a;
    }

    @Nullable
    public com.fadcam.ui.faditor.keyframe.KeyframeSet getSpineTransform() {
        return spineTransform;
    }

    public void setSpineTransform(
            @Nullable com.fadcam.ui.faditor.keyframe.KeyframeSet ks) {
        this.spineTransform = ks;
    }

    @NonNull
    public com.fadcam.ui.faditor.keyframe.KeyframeSet getOrCreateSpineTransform() {
        if (spineTransform == null) {
            spineTransform = new com.fadcam.ui.faditor.keyframe.KeyframeSet();
        }
        return spineTransform;
    }

    /** "Armed" = at least one spine-transform keyframe exists. Same rule as every other object. */
    public boolean isSpineTransformArmed() {
        return spineTransform != null && !spineTransform.isEmpty();
    }

    /**
     * Resolve the pose at clip-local {@code clipMs} into {@code out} (length
     * {@link SpineTransform#POSE}).
     *
     * <p>THE ONE READER. The preview controller and {@code SpineTransformExportEffect} both call
     * this and nothing else, so an animated spine transform cannot be interpolated one way on
     * screen and another in the file.</p>
     */
    public void spinePoseAt(long clipMs, @NonNull float[] out) {
        spinePoseAt((double) clipMs, out);
    }

    /** Same spine pose mapping, sampled at an exact shutter instant. */
    public void spinePoseAt(double clipMs, @NonNull float[] out) {
        com.fadcam.ui.faditor.keyframe.KeyframeSet ks = spineTransform;
        double t = Math.max(0, clipMs);
        out[SpineTransform.CX] = ks == null ? spineCenterX
                : ks.valueAt(SpineTransform.X, t, spineCenterX);
        out[SpineTransform.CY] = ks == null ? spineCenterY
                : ks.valueAt(SpineTransform.Y, t, spineCenterY);
        out[SpineTransform.SC] = ks == null ? spineScale
                : ks.valueAt(SpineTransform.SCALE, t, spineScale);
        out[SpineTransform.SX] = ks == null ? spineScaleX
                : ks.valueAt(SpineTransform.SCALE_X, t, spineScaleX);
        out[SpineTransform.SY] = ks == null ? spineScaleY
                : ks.valueAt(SpineTransform.SCALE_Y, t, spineScaleY);
        out[SpineTransform.ROT] = ks == null ? spineRotationDeg
                : ks.valueAt(SpineTransform.ROTATION, t, spineRotationDeg);
    }

    /**
     * Does this clip carry a spine transform at all — statically or on any keyframe?
     *
     * <p>THE ROUTING / SERIALISATION GATE, and it must answer for the WHOLE clip rather than for
     * one instant: the live preview decides once per project whether to route the picture through
     * the GL chain, and the exporter decides once per clip whether to append the effect. Asking
     * "is it identity right now" instead would tear the decoder off its surface at every keyframe
     * that happened to pass through the identity pose.</p>
     */
    public boolean hasSpineTransform() {
        float[] p = new float[SpineTransform.POSE];
        p[SpineTransform.CX] = spineCenterX;
        p[SpineTransform.CY] = spineCenterY;
        p[SpineTransform.SC] = spineScale;
        p[SpineTransform.SX] = spineScaleX;
        p[SpineTransform.SY] = spineScaleY;
        p[SpineTransform.ROT] = spineRotationDeg;
        if (!SpineTransform.isIdentity(p)) return true;
        com.fadcam.ui.faditor.keyframe.KeyframeSet ks = spineTransform;
        return ks != null && !ks.isEmpty();
    }

    /** Back to plain fit-centre — statics AND every track, or the next tick puts it back. */
    public void clearSpineTransform() {
        spineCenterX = 0.5f;
        spineCenterY = 0.5f;
        spineScale = 1f;
        spineScaleX = 1f;
        spineScaleY = 1f;
        spineRotationDeg = 0f;
        spineTransform = null;
    }

    /** Everything {@link #hasSpineTransform} looks at, for a one-gesture-one-undo snapshot. */
    public static final class SpineSnapshot {
        final float cx, cy, sc, sx, sy, rot;
        @Nullable final com.fadcam.ui.faditor.keyframe.KeyframeSet keys;
        /**
         * SPEC ZB: the distortion rides the pose snapshot, so one undo returns it with the
         * framing it rode. The pin array is cloned (the live one is mutated in place) and
         * the bend is deep-copied — a snapshot holding the LIVE spec would move with the
         * object it exists to restore.
         */
        @NonNull final float[] cornerPin;
        @Nullable final com.fadcam.ui.faditor.transform.mesh.MeshWarpSpec mesh;

        SpineSnapshot(float cx, float cy, float sc, float sx, float sy, float rot,
                      @Nullable com.fadcam.ui.faditor.keyframe.KeyframeSet keys,
                      @NonNull float[] cornerPin,
                      @Nullable com.fadcam.ui.faditor.transform.mesh.MeshWarpSpec mesh) {
            this.cx = cx; this.cy = cy; this.sc = sc;
            this.sx = sx; this.sy = sy; this.rot = rot;
            this.keys = keys;
            this.cornerPin = cornerPin.clone();
            this.mesh = mesh == null ? null : mesh.copy();
        }

        /**
         * True when this snapshot is value-identical to {@code other}.
         *
         * <p><b>No production caller yet, and that is recorded, not accidental</b> (audit
         * 2026-09-13, ZB-1). The spine undo path — {@code commitSpineTransform} in
         * FaditorEditorActivity, a file this sheet does not own — records undo
         * UNCONDITIONALLY today. Wiring {@code matches} there (snapshot both ends, record
         * only when they differ, exactly as the text/sprite menus already do) is the
         * deliberate follow-up, and it belongs to whoever owns that file next (SPEC ZD /
         * the transform lane). Until then this is exercised by ClipWarpTest so the
         * comparison semantics cannot rot silently.
         */
        public boolean matches(@NonNull SpineSnapshot other) {
            return cx == other.cx && cy == other.cy
                    && sc == other.sc && sx == other.sx && sy == other.sy
                    && rot == other.rot
                    && java.util.Arrays.equals(cornerPin, other.cornerPin)
                    && meshEqual(mesh, other.mesh)
                    && keysEqual(keys, other.keys);
        }

        /**
         * Two bends are equal when they serialise the same. Comparing specs field by field
         * would be a second definition of "same bend" that could disagree with the one the
         * file format already uses — see SpriteOverlayItem.TransformSnapshot.meshEqual.
         */
        private static boolean meshEqual(
                @Nullable com.fadcam.ui.faditor.transform.mesh.MeshWarpSpec a,
                @Nullable com.fadcam.ui.faditor.transform.mesh.MeshWarpSpec b) {
            if (a == b) return true;
            boolean aWarp = a != null && a.hasWarp();
            boolean bWarp = b != null && b.hasWarp();
            if (!aWarp && !bWarp) return true;
            if (aWarp != bWarp) return false;
            try {
                com.google.gson.JsonObject ja = a.toJson();
                com.google.gson.JsonObject jb = b.toJson();
                return ja == null ? jb == null : ja.equals(jb);
            } catch (Exception ignored) {
                return false;   // cannot prove equal -> treat as changed, never as unchanged
            }
        }

        /**
         * Null and an empty set both mean "not armed" everywhere they are read
         * ({@link Clip#isSpineTransformArmed}, {@link Clip#hasSpineTransform}), so they
         * compare equal here for the same reason meshEqual treats null and identity alike.
         */
        private static boolean keysEqual(
                @Nullable com.fadcam.ui.faditor.keyframe.KeyframeSet a,
                @Nullable com.fadcam.ui.faditor.keyframe.KeyframeSet b) {
            boolean aEmpty = a == null || a.isEmpty();
            boolean bEmpty = b == null || b.isEmpty();
            if (aEmpty && bEmpty) return true;
            if (aEmpty != bEmpty) return false;
            java.util.List<com.fadcam.ui.faditor.keyframe.KeyframeTrack> ta = trackList(a);
            java.util.List<com.fadcam.ui.faditor.keyframe.KeyframeTrack> tb = trackList(b);
            if (ta.size() != tb.size()) return false;
            for (int i = 0; i < ta.size(); i++) {
                com.fadcam.ui.faditor.keyframe.KeyframeTrack x = ta.get(i), y = tb.get(i);
                if (!x.property.equals(y.property)) return false;
                if (x.keyframes.size() != y.keyframes.size()) return false;
                for (int j = 0; j < x.keyframes.size(); j++) {
                    com.fadcam.ui.faditor.keyframe.Keyframe kx = x.keyframes.get(j);
                    com.fadcam.ui.faditor.keyframe.Keyframe ky = y.keyframes.get(j);
                    if (kx.timeMs != ky.timeMs || kx.value != ky.value
                            || kx.easing != ky.easing) return false;
                }
            }
            return true;
        }

        private static java.util.List<com.fadcam.ui.faditor.keyframe.KeyframeTrack> trackList(
                @NonNull com.fadcam.ui.faditor.keyframe.KeyframeSet s) {
            java.util.List<com.fadcam.ui.faditor.keyframe.KeyframeTrack> out =
                    new java.util.ArrayList<>();
            for (com.fadcam.ui.faditor.keyframe.KeyframeTrack t : s.tracks()) out.add(t);
            return out;
        }
    }

    @NonNull
    public SpineSnapshot snapshotSpineTransform() {
        return new SpineSnapshot(spineCenterX, spineCenterY, spineScale,
                spineScaleX, spineScaleY, spineRotationDeg,
                spineTransform == null ? null : spineTransform.copy(),
                cornerPin, mesh);
    }

    public void restoreSpineTransform(@NonNull SpineSnapshot s) {
        spineCenterX = s.cx;
        spineCenterY = s.cy;
        spineScale = s.sc;
        spineScaleX = s.sx;
        spineScaleY = s.sy;
        spineRotationDeg = s.rot;
        spineTransform = s.keys == null ? null : s.keys.copy();
        // SPEC ZB: the distortion restores with the pose it rode (deep copy; the curve is
        // reinstalled for easing parity). Nothing authors a clip pin or bend yet, so both
        // snapshots around any live gesture carry identical values and this writes back
        // exactly what was there — no behaviour change until SPEC ZD reads these fields.
        System.arraycopy(s.cornerPin, 0, this.cornerPin, 0, CornerPin.SIZE);
        this.mesh = s.mesh == null ? null : s.mesh.copy();
        if (this.mesh != null) installMeshCurve();
    }

    // ── SPEC ZB: corner pin + mesh — this clip's own distortion ─────────────────────────
    //
    // A PiP clip and a spine clip are BOTH Clip — a PiP is a Clip with isOverlayClip(), the
    // spine is a Clip on getClips() — so ONE pair of fields serves both, and there is
    // deliberately no second set. Shaped EXACTLY like SpriteOverlayItem's, down to the units
    // (offsets are fractions of the clip's own untransformed size — CornerPin's class doc
    // explains why that unit and no other survives preview size vs export resolution) and
    // the accessor names, because two shapes is how two behaviours start. The warp sits
    // BESIDE the spine pose above, not inside it.
    //
    // TIME BASE: clip-local milliseconds, NOT timeline milliseconds. Every other animated
    // reader on this class (spinePoseAt, opacityAtClipMs, volumeAt, masterFadeFactorAt)
    // already speaks clip-local — the export subtracts the item's timeline offset from
    // presentationTimeUs and the preview does the same — so these do too. A Clip never knows
    // its own timeline offset (a master clip's position is DERIVED by summation, an overlay's
    // lives in overlayStartMs), so taking timeline time here would invent a second offset
    // convention for SPEC ZD to get wrong.
    //
    // TRACKS: the eight pin components animate in the two KeyframeSets this class already
    // owns — overlayTransform and spineTransform — through the same KeyframeCodec that
    // persists every other track, so animation needed no new persisted state and the tracks
    // round-trip with no serializer change at all. hasCornerPin reads those TRACKS rather
    // than sampling a time, so the answer cannot flicker between frames of one animation.
    //
    // NO RENDERER READS THIS YET — that is SPEC ZD's job. Nothing on screen can change
    // because of it, which is the acceptance test.
    private final float[] cornerPin = new float[CornerPin.SIZE];

    @Nullable
    private com.fadcam.ui.faditor.transform.mesh.MeshWarpSpec mesh;

    /** Index into {@link #cornerPin}, or -1 for a bad corner/axis. */
    private static int pinIndex(int corner, int axis) {
        if (corner < 0 || corner > CornerPin.BL) return -1;
        if (axis != CornerPin.DX && axis != CornerPin.DY) return -1;
        return corner * 2 + axis;
    }

    /** One corner component's STATIC value. See {@link CornerPin#TL}/{@link CornerPin#DX}. */
    public float getCornerPin(int corner, int axis) {
        int i = pinIndex(corner, axis);
        return i < 0 ? 0f : cornerPin[i];
    }

    /** Set one corner component, clamped to {@link CornerPin#MAX_OFFSET}. */
    public void setCornerPin(int corner, int axis, float value) {
        int i = pinIndex(corner, axis);
        if (i >= 0) cornerPin[i] = CornerPin.clamp(value);
    }

    /** Set all four corners at once from a packed array; shorter/null input is ignored. */
    public void setCornerPin(@Nullable float[] off8) {
        int n = CornerPin.SIZE;
        if (off8 == null || off8.length < n) return;
        for (int i = 0; i < n; i++) {
            cornerPin[i] = CornerPin.clamp(off8[i]);
        }
    }

    /** Copy the STATIC offsets into {@code out8}. */
    public void copyCornerPinInto(@NonNull float[] out8) {
        int n = CornerPin.SIZE;
        if (out8.length < n) return;
        System.arraycopy(cornerPin, 0, out8, 0, n);
    }

    /** Back to undistorted — the state every clip starts in. */
    public void clearCornerPin() {
        java.util.Arrays.fill(cornerPin, 0f);
    }

    /**
     * The envelope that owns one pin track, or null when neither names it. The overlay
     * envelope wins when BOTH do — in practice only one ever does, because each lane
     * authors into its own set and the other set's keys are inherited/stale from a lane
     * move (a promoted PiP keeps its overlay keys, a demoted spine keeps its spine keys).
     *
     * <p><b>The conservative edge a lane move leaves behind</b> (audit 2026-09-13, ZB-3): a
     * DEMOTED spine clip with stale NONZERO pin keys in {@code spineTransform} keeps
     * {@link #hasCornerPin} true even though the visible values come from the overlay
     * envelope that wins here — and through it ZD's {@code wantsGl()} would promote the clip
     * to GL. That is the conservative direction (never UNDER-promote a distorted clip), and
     * it is left as-is on purpose: pruning the loser's keys at promote/demote time would be
     * a behaviour change this sheet does not make. If ZD wants the promotion exact, the prune
     * belongs to the lane-move operation, not to this read.
     */
    @Nullable
    private com.fadcam.ui.faditor.keyframe.KeyframeSet pinOwner(@NonNull String property) {
        if (overlayTransform != null && overlayTransform.hasProperty(property)) {
            return overlayTransform;
        }
        if (spineTransform != null && spineTransform.hasProperty(property)) {
            return spineTransform;
        }
        return null;
    }

    /**
     * The pin track for one corner component, or null when neither envelope names it —
     * the track form of {@link #pinOwner}, for the gate below.
     */
    @Nullable
    private com.fadcam.ui.faditor.keyframe.KeyframeTrack pinTrack(@NonNull String property) {
        com.fadcam.ui.faditor.keyframe.KeyframeSet owner = pinOwner(property);
        return owner == null ? null : owner.get(property);
    }

    /**
     * Is this clip distorted AT ALL — statically or by any keyframe?
     *
     * <p>The skip gate every future render path checks first, and it reads the TRACKS rather
     * than sampling a time, for the same reason the sprite and image ones do: the answer must
     * not flicker between frames of an animation, or the preview would swap how it draws the
     * clip mid-playback.
     *
     * <p><b>Cost, billed to SPEC ZD consciously</b> (audit 2026-09-13, ZB-2): the track half
     * walks all eight tracks × every keyframe each call, allocation-free. That is fine while
     * nothing reads it, and cheap per gesture — but a per-frame caller should gate ONCE per
     * clip (this answer cannot change without an edit, which is the flicker argument in
     * reverse) rather than every frame. {@link #wantsGl()} exists precisely to be that
     * once-per-object gate; do not call this per frame when {@code wantsGl()} already
     * answered.
     */
    public boolean hasCornerPin() {
        if (!CornerPin.isFlat(cornerPin)) return true;
        for (int c = 0; c < 4; c++) {
            for (int a = 0; a < 2; a++) {
                com.fadcam.ui.faditor.keyframe.KeyframeTrack t =
                        pinTrack(CornerPin.trackFor(c, a));
                if (t == null || t.isEmpty()) continue;
                for (com.fadcam.ui.faditor.keyframe.Keyframe k : t.keyframes) {
                    if (Math.abs(k.value) > CornerPin.EPSILON) return true;
                }
            }
        }
        return false;
    }

    /**
     * The offsets at clip-local {@code clipMs} — each of the eight tracks evaluated on this
     * clip's own local clock, falling back to the static value exactly like spinePoseAt.
     */
    public void animatedCornerPin(long clipMs, @NonNull float[] out8) {
        int n = CornerPin.SIZE;
        if (out8.length < n) return;
        long t = Math.max(0, clipMs);
        for (int c = 0; c < 4; c++) {
            for (int a = 0; a < 2; a++) {
                int i = c * 2 + a;
                com.fadcam.ui.faditor.keyframe.KeyframeSet owner =
                        pinOwner(CornerPin.trackFor(c, a));
                float v = cornerPin[i];
                if (owner != null) {
                    v = CornerPin.clamp(owner.valueAt(CornerPin.trackFor(c, a), t, cornerPin[i]));
                }
                out8[i] = v;
            }
        }
    }

    /**
     * The corner-pin matrix for this clip at clip-local {@code clipMs}, over the
     * untransformed drawn rect {@code (left, top, w, h)} in the CALLER's pixel space.
     *
     * <p>The ONE method the preview and the export both call, so the arithmetic has no second
     * transcription to drift from — the same discipline the sprite and image twins already
     * carry, and literally the same {@code CornerPin.buildMatrix} underneath.
     *
     * <p><b>Cost, billed to SPEC ZD consciously</b> (audit 2026-09-13, ZB-2): the gate +
     * evaluate here allocate one {@code float[8]} and re-evaluate all eight tracks per call —
     * parity with the twins, and free while nothing calls it. A per-frame ZD renderer that
     * already gated on {@link #wantsGl()} should call {@link #animatedCornerPin} into a
     * REUSED scratch array and {@code CornerPin.buildMatrix} directly instead, which is the
     * same maths with no per-frame allocation; this convenience stays for gesture-time and
     * one-off callers.
     *
     * @return true when {@code out} must be concat-ed; false when the clip is undistorted at
     *         this time and the caller should draw exactly as it always did
     */
    public boolean cornerPinMatrix(@NonNull android.graphics.Matrix out, long clipMs,
                                   float left, float top, float w, float h) {
        if (!hasCornerPin()) { out.reset(); return false; }
        float[] off = new float[CornerPin.SIZE];
        animatedCornerPin(clipMs, off);
        return CornerPin.buildMatrix(out, left, top, w, h, off);
    }

    /**
     * Must this clip be drawn by GL rather than by its current path?
     *
     * <p>The GL-promotion predicate SPEC ZD will read, mirroring the sprite's: a warped clip
     * cannot be composited correctly off-GL (no blend above it can sample it, no mask can cut
     * it). Checked BEFORE any GL object exists, so a project with no warped clip compiles no
     * program and allocates no framebuffer. Nothing calls it yet.
     */
    public boolean wantsGl() {
        return hasMesh() || hasCornerPin();
    }

    /** True when a bend is authored. Checked before any GL object exists, so no bend costs zero. */
    public boolean hasMesh() {
        return mesh != null && mesh.hasWarp();
    }

    /** The bend spec, or null. Renderers copy it per-frame; never hand the live one out. */
    @Nullable
    public com.fadcam.ui.faditor.transform.mesh.MeshWarpSpec getMesh() { return mesh; }

    /** Set/replace the bend (null clears). Installs the shared easing curve on its track. */
    public void setMesh(@Nullable com.fadcam.ui.faditor.transform.mesh.MeshWarpSpec m) {
        this.mesh = m;
        installMeshCurve();
    }

    /**
     * P010 stage 2: the PIN rig of a video PiP (pin names, types, bones, character settings),
     * the same {@code PuppetRig} a picture overlay carries. The pose and its keys live in
     * {@link #mesh} (a puppet topology), exactly as on a picture; this is only what the deformer
     * does not need. Null when the clip has never been rigged.
     */
    @Nullable
    private com.fadcam.ui.faditor.puppet.PuppetRig puppet;

    /** The pin rig, or null when this clip has never been rigged. */
    @Nullable
    public com.fadcam.ui.faditor.puppet.PuppetRig getPuppet() { return puppet; }

    public void setPuppet(@Nullable com.fadcam.ui.faditor.puppet.PuppetRig r) { this.puppet = r; }

    /** One easing authority for every warpable type — see {@code MeshCurves}. */
    public void installMeshCurve() {
        com.fadcam.ui.faditor.transform.mesh.MeshCurves.install(mesh);
    }

    /**
     * Mesh time base is clip-LOCAL, like every other animated property here. Callers already
     * hold clip-local time (see the block doc), so this is the identity apart from the floor
     * — kept so all four warpable types answer the same question with the same name.
     */
    public long meshLocalTime(long clipMs) {
        return Math.max(0, clipMs);
    }

    // ── Opacity keyframes (visual fade envelope) ─────────────────────

    /** FADE_KNOBS §2.5: master/overlay fade-from/to-black durations (0 = none). Twin of
     *  TextOverlayItem.imageFadeInMs/OutMs. Persisted tolerantly (absent = 0); the knob UI
     *  on the master strip and the preview/export opacity plumbing are scheduled follow-ups
     *  (spec §2.5 report: model+storage now, spine knob UI + compositing next). */
    private long masterFadeInMs = 0;
    private long masterFadeOutMs = 0;

    public long getMasterFadeInMs() { return masterFadeInMs; }
    public long getMasterFadeOutMs() { return masterFadeOutMs; }
    public void setMasterFadeInMs(long ms) { this.masterFadeInMs = Math.max(0, ms); }
    public void setMasterFadeOutMs(long ms) { this.masterFadeOutMs = Math.max(0, ms); }

    public boolean hasMasterFade() { return masterFadeInMs > 0 || masterFadeOutMs > 0; }

    /**
     * FADE_KNOBS §2.5: the fade-knob multiplier 0..1 at clip-local {@code clipMs}.
     *
     * <p>JoyRaptor's ruling: the spine's "opacity" is honest precisely because there is nothing
     * under it — alpha over black IS fade-to-black, so the knobs multiply into the SAME
     * alpha the Opacity-button envelope drives (preview playerView alpha + export
     * OpacityExportEffect), rather than getting a second compositing path. Stacks
     * multiplicatively with the keyframe envelope, like every other fade host.</p>
     */
    public float masterFadeFactorAt(long clipMs) {
        if (masterFadeInMs <= 0 && masterFadeOutMs <= 0) return 1f;
        // One ramp for the picture and the PiP's exported sound (W1-P015).
        return FadeRamp.factorAt(masterFadeInMs, masterFadeOutMs, getTrimmedDurationMs(), clipMs);
    }

    /** The opacity envelope keyframes (sorted ascending by time). */
    @NonNull
    public List<OpacityKeyframe> getOpacityKeyframes() { return opacityKeyframes; }

    public boolean hasOpacityKeyframes() { return !opacityKeyframes.isEmpty(); }

    /** Replace all keyframes (used on project load). Sorts and clamps. */
    public void setOpacityKeyframes(@NonNull List<OpacityKeyframe> kfs) {
        opacityKeyframes.clear();
        for (OpacityKeyframe kf : kfs) {
            opacityKeyframes.add(new OpacityKeyframe(
                    Math.max(0, kf.timeMs), Math.max(0f, Math.min(kf.opacity, 1.0f))));
        }
        sortOpacityKeyframes();
    }

    /**
     * Add a keyframe at {@code timeMs} (clip-local), or update the opacity of
     * an existing keyframe at (approximately) the same time.
     */
    public void addOrUpdateOpacityKeyframe(long timeMs, float opacity) {
        timeMs = Math.max(0, timeMs);
        opacity = Math.max(0f, Math.min(opacity, 1.0f));
        int at = opacityKeyframeIndexAt(timeMs);
        if (at >= 0) {
            opacityKeyframes.get(at).opacity = opacity;
            return;
        }
        opacityKeyframes.add(new OpacityKeyframe(timeMs, opacity));
        sortOpacityKeyframes();
    }

    /**
     * How close the playhead has to be to a keyframe to count as ON it.
     *
     * <p>ONE constant, because the bug it fixes was two answers to the same question. The
     * editor lit the keyframe indicator on one test and wrote through a different one, so a
     * keyframe could light up as "you are on this" and then editing would drop a SECOND
     * keyframe a few milliseconds beside it — JoyRaptor: "it'll put a keyframe right next to it,
     * which is a hassle and convoluted."
     *
     * <p>It also has to be wider than one frame. Jumping to a keyframe seeks the player, and
     * the position that comes back is rounded to a frame boundary — 33ms at 30fps, 42ms at
     * 24fps — so the old 40ms window could be missed by the editor's own jump button. 80ms
     * clears a frame with margin while still leaving three frames between keyframes that are
     * genuinely meant to be distinct.
     */
    public static final long KEYFRAME_SNAP_MS = 80L;

    /**
     * Index of the opacity keyframe the playhead is ON at {@code timeMs}, or -1.
     * NEAREST within {@link #KEYFRAME_SNAP_MS}, not merely the first found — with two
     * keyframes inside the window the first-match rule would edit the wrong one.
     */
    public int opacityKeyframeIndexAt(long timeMs) {
        long[] times = new long[opacityKeyframes.size()];
        for (int i = 0; i < times.length; i++) times[i] = opacityKeyframes.get(i).timeMs;
        return com.fadcam.ui.faditor.tools.SnapAuthority.nearestIndex(
                timeMs, times, times.length, KEYFRAME_SNAP_MS, true);
    }

    /**
     * {@code timeMs} snapped to the exact time of the keyframe it is on, or unchanged when it
     * is not on one. Callers that WRITE a keyframe should snap first, so re-editing an existing
     * keyframe lands on it exactly instead of walking it a few milliseconds per edit.
     */
    public long snapToOpacityKeyframeMs(long timeMs) {
        int at = opacityKeyframeIndexAt(timeMs);
        return at >= 0 ? opacityKeyframes.get(at).timeMs : timeMs;
    }

    /**
     * Remove the opacity keyframe the playhead is on, if any. Returns true if one went.
     *
     * <p>There was no way to remove one at all — keyframe mode could only add and update, so a
     * mistimed fade point was permanent short of clearing every keyframe on the clip. Uses the
     * same {@link #opacityKeyframeIndexAt} window as the write and the indicator, so the
     * keyframe the UI says you are standing on is the one that gets deleted.
     */
    public boolean removeOpacityKeyframeAt(long timeMs) {
        int at = opacityKeyframeIndexAt(timeMs);
        if (at < 0) return false;
        opacityKeyframes.remove(at);
        return true;
    }

    public void clearOpacityKeyframes() { opacityKeyframes.clear(); }

    private void sortOpacityKeyframes() {
        java.util.Collections.sort(opacityKeyframes,
                java.util.Comparator.comparingLong(k -> k.timeMs));
    }

    /**
     * The effective opacity at a given clip-local time (ms). When keyframes
     * exist, the opacity is linearly interpolated between the surrounding
     * keyframes (flat-held before the first / after the last). When none
     * exist, returns 1.0 (fully visible).
     */
    public float opacityAtClipMs(long clipMs) {
        if (opacityKeyframes.isEmpty()) return 1.0f;
        if (opacityKeyframes.size() == 1) return opacityKeyframes.get(0).opacity;
        OpacityKeyframe first = opacityKeyframes.get(0);
        if (clipMs <= first.timeMs) return first.opacity;
        OpacityKeyframe last = opacityKeyframes.get(opacityKeyframes.size() - 1);
        if (clipMs >= last.timeMs) return last.opacity;
        for (int i = 0; i < opacityKeyframes.size() - 1; i++) {
            OpacityKeyframe a = opacityKeyframes.get(i);
            OpacityKeyframe b = opacityKeyframes.get(i + 1);
            if (clipMs >= a.timeMs && clipMs <= b.timeMs) {
                long span = b.timeMs - a.timeMs;
                if (span <= 0) return b.opacity;
                float frac = (clipMs - a.timeMs) / (float) span;
                return a.opacity + (b.opacity - a.opacity) * frac;
            }
        }
        return last.opacity;
    }

    @NonNull
    @Override
    public String toString() {
        return "Clip{id=" + id
                + ", in=" + inPointMs
                + ", out=" + outPointMs
                + ", speed=" + speedMultiplier
                + ", muted=" + audioMuted
                + ", rot=" + rotationDegrees
                + ", flipH=" + flipHorizontal
                + ", flipV=" + flipVertical
                + ", crop=" + cropPreset
                + ", loop=" + loopMode + "(" + loopBeforeMs + "+" + loopAfterMs + ")"
                + "}";
    }}
