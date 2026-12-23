package com.fadcam.ui.faditor.audio.fx;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * The audio effect card TYPES: what a card's {@code id} means, which params it has, their range
 * and default, and which processor runs it. The audio twin of the visual {@code FxRegistry}.
 *
 * <p>Data only, no processor in sight ({@link AudioFxRunners} makes those), so a model that holds cards (a clip, an
 * adjustment layer) can be read without the audio engine.</p>
 *
 * <p>Adding an effect = one entry in {@link #ALL} plus its processor. Nothing else in the card
 * model, the JSON or the chain needs to change. A card whose id is not listed here (a project
 * saved by a newer build) is KEPT in the stack and in the file, but skipped by the chain, so
 * opening a project in an older build never deletes the user's effect.</p>
 *
 * <p>Android-free: the JVM harness compiles this against stubs.</p>
 */
public final class AudioFxTypes {

    private AudioFxTypes() {}

    public static final String ECHO = "echo";
    public static final String REVERB = "reverb";
    public static final String EQ = "eq";
    public static final String TONE = "tone";
    public static final String QUIET = "quiet";
    public static final String CLEAN = "clean";
    public static final String STEP_BACK = "stepback";
    public static final String VOICES = "voices";
    /** How many waves a Tone card has (ToneProcessor names them). */
    static final int TONE_WAVES = 6;

    /** One knob on a card. Values are clamped into {@code [min, max]} on every write. */
    public static final class Param {
        @NonNull public final String name;
        public final float min, max, def;
        /** Can change over time with the card's keys (EQ-1b). */
        public boolean keyed;
        /** Between keys it moves by ratio, the way pitch is heard, not in equal steps. */
        public boolean ratio;

        Param keyed() { keyed = true; return this; }
        Param keyedByRatio() { keyed = ratio = true; return this; }

        Param(@NonNull String name, float min, float max, float def) {
            this.name = name;
            this.min = min;
            this.max = max;
            this.def = def;
        }

        public float clamp(float v) {
            if (Float.isNaN(v)) return def;
            return Math.max(min, Math.min(max, v));
        }
    }

    /** One effect type. */
    public static final class Type {
        @NonNull public final String id;
        @NonNull public final List<Param> params;

        Type(@NonNull String id, Param... params) {
            this.id = id;
            this.params = Collections.unmodifiableList(Arrays.asList(params));
        }

        @Nullable
        public Param param(@NonNull String name) {
            for (Param p : params) if (p.name.equals(name)) return p;
            return null;
        }
    }

    /** Echo: repeats of the sound, each quieter than the last. */
    public static final Type ECHO_TYPE = new Type(ECHO,
            new Param("delayMs", 20f, 2000f, 300f),
            new Param("feedback", 0f, 0.9f, 0.35f).keyed(),
            new Param("mix", 0f, 1f, 0.35f).keyed());

    /** Reverb (Freeverb-style): the sound in a room. */
    public static final Type REVERB_TYPE = new Type(REVERB,
            new Param("roomSize", 0f, 1f, 0.5f).keyed(),
            new Param("damping", 0f, 1f, 0.5f).keyed(),
            new Param("mix", 0f, 1f, 0.25f).keyed());

    /** EQ-1: up to eight points on a curve ({@link EqBand}), Natural or Linear phase. */
    public static final Type EQ_TYPE = new Type(EQ, EqBand.params());

    /** GEN-1: a sound made by the card itself ({@link ToneProcessor}); {@code cover} turns the clip down under it. */
    public static final Type TONE_TYPE = new Type(TONE,
            new Param("wave", 0f, TONE_WAVES - 1, 0f),
            new Param("hz", 20f, 20000f, 440f).keyedByRatio(),
            new Param("level", 0f, 1f, 0.3f).keyed(),
            new Param("cover", 0f, 1f, 0f).keyed(),
            new Param("bleep", 0f, 1f, 0f));   // made by bleeping words (Bleep)

    /** W1-P014: the sound turned down; {@code left} is how much of it stays. */
    public static final Type QUIET_TYPE = new Type(QUIET, new Param("left", 0f, 1f, 0f));

    /** W1-P014: a stretch with a cleaned copy of its own ({@link CleanPatchProcessor}); nothing to run in the chain. */
    public static final Type CLEAN_TYPE = new Type(CLEAN);

    /** W1-P014 (G1): music goes down to {@code under} while somebody talks; {@code auto} = it got the card by itself. */
    public static final Type STEP_BACK_TYPE = new Type(STEP_BACK, new Param("under", 0f, 1f, 0.25f), new Param("auto", 0f, 1f, 0f));

    /** W1-P014 (F3): quiet moments come up to the loud ones, and each named person has a volume of their own ({@link VoiceTurns}). */
    public static final Type VOICES_TYPE = new Type(VOICES, new Param("even", 0f, 1f, 0f));

    public static final List<Type> ALL =
            Collections.unmodifiableList(Arrays.asList(ECHO_TYPE, REVERB_TYPE, EQ_TYPE, TONE_TYPE, QUIET_TYPE, CLEAN_TYPE, STEP_BACK_TYPE, VOICES_TYPE));

    @Nullable
    public static Type get(@Nullable String id) {
        if (id == null) return null;
        for (Type t : ALL) if (t.id.equals(id)) return t;
        return null;
    }
}
