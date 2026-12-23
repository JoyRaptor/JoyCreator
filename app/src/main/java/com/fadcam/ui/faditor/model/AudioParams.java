package com.fadcam.ui.faditor.model;

import android.net.Uri;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.List;

/**
 * Shared audio parameters interface — implemented by both {@link Clip} and {@link AudioClip}.
 * This is the A7 shared carrier so a video clip's audio gets the identical drawer as a standalone audio clip.
 * The interface provides all audio parameters and operations needed by the audio drawer.
 */
public interface AudioParams {

    /** Clip-local time of the audio start within the source. */
    long getInPointMs();

    /** Clip-local time of the audio end within the source. */
    long getOutPointMs();

    /** Timeline position where this clip starts. */
    long getOffsetMs();

    /** Set timeline position where this clip starts. */
    void setOffsetMs(long ms);

    /** Duration of the source media. */
    long getSourceDurationMs();

    /** Duration of the visible/trimmed portion. */
    long getTrimmedDurationMs();

    /** How fast its sound plays: ms of the recording for each ms of the timeline. */
    default float soundSpeed() { return 1f; }

    /** Current volume level (0.0–2.0). */
    float getVolumeLevel();

    /** Set volume level (0.0–2.0). */
    void setVolumeLevel(float level);

    /** Whether the clip is muted. */
    boolean isMuted();

    /** Set muted state. */
    void setMuted(boolean muted);

    /** Get volume keyframes. */
    @NonNull List<? extends VolumeKeyframe> getVolumeKeyframes();

    /** Whether there are any volume keyframes. */
    boolean hasVolumeKeyframes();

    /** Set volume keyframes (replaces all). */
    void setVolumeKeyframes(@NonNull List<? extends VolumeKeyframe> kfs);

    /** Add or update a volume keyframe at the given clip-local time. */
    void addOrUpdateVolumeKeyframe(long timeMs, float volume);

    /** Clear all volume keyframes. */
    void clearVolumeKeyframes();

    /** Get the effective gain at a clip-local time (applies keyframes + volumeLevel). */
    float gainAtClipMs(long clipMs);

    /** Pan value (-1..1). Default 0 (center). */
    float getPan();

    /** Set pan value (-1..1). */
    void setPan(float pan);

    /** AUD-1 (E1): channel choice, a {@link PanShape} constant (Both by default). */
    default int getChannelMode() { return PanShape.BOTH; }

    default void setChannelMode(int mode) { }

    /** AUD-1 (E1): pan keys on the clip's own clock (ms to pan), sorted; empty when pan is flat. */
    @androidx.annotation.NonNull
    default java.util.SortedMap<Long, Float> getPanKeys() { return new java.util.TreeMap<>(); }

    default void setPanKeys(@androidx.annotation.NonNull java.util.Map<Long, Float> keys) { }

    default boolean hasPanKeys() { return !getPanKeys().isEmpty(); }

    /** The pan heard at a clip-local time: the keys when there are any, else the flat pan. */
    default float panAtClipMs(long clipMs) {
        java.util.SortedMap<Long, Float> k = getPanKeys();
        if (k.isEmpty()) return getPan();
        long[] t = new long[k.size()];
        float[] p = new float[k.size()];
        int i = 0;
        for (java.util.Map.Entry<Long, Float> e : k.entrySet()) { t[i] = e.getKey(); p[i] = e.getValue(); i++; }
        return PanShape.panAt(t, p, clipMs, getPan());
    }

    /**
     * Per-clip opt-in to the REAL-TIME VOICE CHAIN (de-hum, low cut, gate, presence boost,
     * compressor, de-esser, limiter) that {@code AudioFxChainFactory} builds for preview AND
     * export. Default {@code false}: the chain is tuned for speech and actively destructive
     * on music (the gate chops reverb tails, the de-esser dulls cymbals), so processing is
     * something a clip must ASK for — per clip, not project-wide.
     */
    boolean isVoiceFxEnabled();

    /** Set the per-clip voice-chain opt-in. */
    void setVoiceFxEnabled(boolean enabled);

    /**
     * The clip's audio effect cards (echo, reverb, ...), in the order the sound passes them, or
     * null when it never had any. Same on audio clips and video clips, spine and
     * picture-in-picture; {@code AudioFxChainFactory} runs them in preview and export alike.
     */
    @Nullable
    com.fadcam.ui.faditor.audio.fx.AudioFxStack getAudioFx();

    /** The cards, created empty on first ask: what the drawer edits. */
    @NonNull
    com.fadcam.ui.faditor.audio.fx.AudioFxStack getOrCreateAudioFx();

    /** Replace the cards (null or empty = none). The stack is held, not copied. */
    void setAudioFx(@Nullable com.fadcam.ui.faditor.audio.fx.AudioFxStack stack);

    /** Source URI of the media. */
    @NonNull Uri getSourceUri();

    /** Set source URI. */
    void setSourceUri(@NonNull Uri uri);

    /** Clip ID. */
    @NonNull String getId();

    /** Clip label/name. */
    @Nullable String getLabel();

    /** Set label. */
    void setLabel(@Nullable String label);

    /** Check if this clip has a baked source. */
    boolean isBakedSource();

    /** Get the original source URI before baking. */
    @Nullable String getBakedFromUri();

    /** Get the baked file path. */
    @Nullable String getBakedFromFile();

    /** Set baked source info. */
    void setBakedFrom(@Nullable String originalUri, @Nullable String bakedFilePath);

    /** Get clip-local time of a volume keyframe under (±66ms of) the playhead, or null. */
    @Nullable default Long volumeKeyUnderPlayhead(long absMs) {
        return null;
    }

    /** Remove the envelope keyframe at an exact clip-local ms. */
    default void removeVolumeKeyframeAt(long localMs) {
        // Default no-op
    }

    /** Seek to the nearest envelope key strictly before/after the playhead. */
    default void jumpToAdjacentVolumeKey(boolean forward) {
        // Default no-op for implementations that don't support this (e.g., Clip)
    }
}