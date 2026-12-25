package com.fadcam.ui.faditor.model;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * A transition effect between two clips or at the start/end of the timeline.
 *
 * <p>Stored as data (not rendered in preview yet — but the schema is in place
 * for the AI to author and for the renderer to pick up later).</p>
 */
public class Transition {

    public enum Type {
        FADE_IN_FROM_BLACK,
        FADE_OUT_TO_BLACK,
        FADE_IN_FROM_WHITE,
        FADE_OUT_TO_WHITE,
        CROSS_DISSOLVE,
        /** Wipe from left to right. */
        WIPE_LEFT,
        /** Wipe from right to left. */
        WIPE_RIGHT,
        /** Wipe from top to bottom. */
        WIPE_DOWN,
        /** Wipe from bottom to top. */
        WIPE_UP,
        /** Push: new clip pushes old clip out to the left. */
        PUSH_LEFT,
        /** Push: new clip pushes old clip out to the right. */
        PUSH_RIGHT,
        /** Push: new clip pushes old clip out upward. */
        PUSH_UP,
        /** Push: new clip pushes old clip out downward. */
        PUSH_DOWN,
        /** Radial reveal/collapse transition. */
        RADIAL,
        /** Mirror wipe from a center line outward/inward. */
        LINEAR_MIRROR_WIPE,
        /** Fast RGB split, channel warp, and neon flicker glitch. */
        GLITCH,
        /** Old-TV channel change: white flash, static, and vertical re-sync. */
        TV_CHANNEL,
        /** A GL Transitions.org shader transition. */
        GL_SHADER,
    }

    public Type type;
    public long durationMs;
    public int clipIndex;
    /** Edge fuzziness 0..1 (0 = hard cut, 1 = very blurry). */
    public float fuzziness = 0.0f;

    @Nullable public String glTransitionId;

    @Nullable public java.util.Map<String, Float> paramOverrides;

    /**
     * Push and Wipe only (STU-1m, 12-16): true squeezes the whole picture into the moving strip (the original shaders,
     * "sampled to fill"); false slides the pictures (Push) or reveals the new one (Wipe) in place, at full size. A new
     * transition slides; a project saved before this choice existed loads with squeeze on, so it looks as it did
     * ({@code ProjectStorage}: no "squeeze" key means true). Selectable either way in the transition inspector.
     */
    public boolean squeeze = false;

    /** In a snapshot: the transition this was copied from, which a restore puts back ({@link TransitionIndex#restore}). */
    @Nullable transient Transition of;

    /**
     * Duration clamp: 50ms (a few frames) to 10s. The old 2s ceiling here silently
     * clobbered longer durations on every load round-trip — the "handles snap back"
     * bug (JoyRaptor 2026-07-16). Keep in sync with Timeline.setTransitionDuration.
     */
    public static long clampDurationMs(long durationMs) {
        return Math.max(50, Math.min(10_000, durationMs));
    }

    public Transition(@NonNull Type type, long durationMs, int clipIndex) {
        this.type = type;
        this.durationMs = clampDurationMs(durationMs);
        this.clipIndex = clipIndex;
    }

    public Transition(@NonNull Type type, long durationMs, int clipIndex, float fuzziness) {
        this.type = type;
        this.durationMs = clampDurationMs(durationMs);
        this.clipIndex = clipIndex;
        this.fuzziness = Math.max(0f, Math.min(1f, fuzziness));
    }

    /**
     * Deep copy — every field, including the mutable {@code paramOverrides} map. Used to
     * SNAPSHOT the transition list for undo: {@code clipIndex} is mutated in place by the
     * index-shifting helpers on {@code Timeline}, so a shallow copy of the list would alias
     * the very field the snapshot exists to preserve.
     */
    @NonNull
    public Transition copy() {
        Transition t = new Transition(type, durationMs, clipIndex, fuzziness);
        t.glTransitionId = glTransitionId;
        t.squeeze = squeeze;
        if (paramOverrides != null) t.paramOverrides = new java.util.HashMap<>(paramOverrides);
        return t;
    }

    /** Every value of {@code o}. */
    void take(@NonNull Transition o) {
        type = o.type;
        durationMs = o.durationMs;
        clipIndex = o.clipIndex;
        fuzziness = o.fuzziness;
        glTransitionId = o.glTransitionId;
        squeeze = o.squeeze;
        paramOverrides = o.paramOverrides == null ? null : new java.util.HashMap<>(o.paramOverrides);
    }

    /** True if this is a directional wipe/push transition. */
    public boolean isDirectional() {
        return type.name().startsWith("WIPE_") || type.name().startsWith("PUSH_");
    }

    /** Direction: "left", "right", "up", or "down" for directional types. */
    @NonNull
    public String getDirection() {
        String name = type.name();
        if (name.endsWith("_LEFT")) return "left";
        if (name.endsWith("_RIGHT")) return "right";
        if (name.endsWith("_UP")) return "up";
        if (name.endsWith("_DOWN")) return "down";
        return "none";
    }

    /** True if this is a push transition. */
    public boolean isPush() {
        return type.name().startsWith("PUSH_");
    }

    /** True if this is a wipe transition. */
    public boolean isWipe() {
        return type.name().startsWith("WIPE_");
    }

    /** True if this is a fade-to-color transition. */
    public boolean isFade() {
        return type.name().startsWith("FADE_");
    }

    /** True if this is the neon RGB glitch transition. */
    public boolean isGlitch() {
        return type == Type.GLITCH;
    }

    /** True if this is the old-TV channel-change transition. */
    public boolean isTvChannel() {
        return type == Transition.Type.TV_CHANNEL;
    }

    /**
     * Whether the editor draws this transition with the export's own shader (the live two-picture blend, the paused
     * shader view, the GL chain), as it does every GL Transitions.org pick. Push and Wipe too since STU-1m (12-16): a
     * slide moves the outgoing picture as well, which the one-picture overlay painter cannot draw, and the squeeze it
     * painted never matched the export's either. Every other type since 12-25, for the same reason: Radial, Mirror wipe,
     * Glitch, TV channel and the fades were painted here with something the film never showed. Only a plain dissolve is
     * still mixed without its shader, which is the same sum.
     */
    public boolean drawsWithShader() {
        return type != Type.CROSS_DISSOLVE || glTransitionId != null;
    }

    /** True if this transition uses a GL Transitions.org shader. */
    public boolean isGlShader() {
        return type == Transition.Type.GL_SHADER;
    }

    /**
     * Resolve the GL transition shader id for this transition. For
     * {@link Type#GL_SHADER} returns the user-set {@link #glTransitionId} (or
     * a sensible default if unset). For all other types returns a shader that
     * best approximates the named effect (e.g. PUSH_LEFT → "PushLeft",
     * GLITCH → "FadcamGlitch"). Returns null if the type is unknown — the
     * caller is then expected to fall back to a generic transition.
     */
    @Nullable
    public String resolveGlTransitionId() {
        return inPlace(baseGlTransitionId(), squeeze);
    }

    /** Whether this transition is a Push or a Wipe, so its Slide / Squeeze choice means something. */
    public boolean hasSqueezeChoice() {
        String base = baseGlTransitionId();
        return base != null && !base.equals(inPlace(base, false));
    }

    /**
     * The in-place shader for a Push or Wipe id when {@code squeeze} is off: "PushLeft" becomes "PushLeftSlide",
     * "WipeUp" becomes "WipeUpReveal". Every other id (and every id while squeezing) is returned as it is.
     */
    @Nullable
    public static String inPlace(@Nullable String id, boolean squeeze) {
        if (id == null || squeeze) return id;
        switch (id) {
            case "PushLeft": case "PushRight": case "PushUp": case "PushDown": return id + "Slide";
            case "WipeLeft": case "WipeRight": case "WipeUp": case "WipeDown": return id + "Reveal";
            default: return id;
        }
    }

    /** The shader id before the Slide / Squeeze choice (the squeeze shader for a Push or Wipe). */
    @Nullable
    public String baseGlTransitionId() {
        if (glTransitionId != null) return glTransitionId;
        switch (type) {
            case PUSH_LEFT:  return "PushLeft";
            case PUSH_RIGHT: return "PushRight";
            case PUSH_UP:    return "PushUp";
            case PUSH_DOWN:  return "PushDown";
            case WIPE_LEFT:  return "WipeLeft";
            case WIPE_RIGHT: return "WipeRight";
            case WIPE_UP:    return "WipeUp";
            case WIPE_DOWN:  return "WipeDown";
            case GLITCH:     return "FadcamGlitch";
            case RADIAL:     return "RadialReveal";          // a growing circle, as the tile shows (was the sweep Radial, 12-25)
            case CROSS_DISSOLVE: return "cross_dissolve";
            case FADE_IN_FROM_BLACK:
            case FADE_OUT_TO_BLACK: return "FadeBlack";      // a dip through black, as the tile shows (was HSVfade, 12-09)
            case FADE_IN_FROM_WHITE:
            case FADE_OUT_TO_WHITE: return "FadeWhite";      // a dip through white (was Overexposure)
            case LINEAR_MIRROR_WIPE: return "MirrorWipe";    // opens from the centre line (was StereoViewer, 12-25)
            case TV_CHANNEL: return "TvChannel";             // a channel change (was FilmBurn, 12-25)
            case GL_SHADER: return null;  // caller must set glTransitionId
            default:        return "CrossZoom";
        }
    }
}
