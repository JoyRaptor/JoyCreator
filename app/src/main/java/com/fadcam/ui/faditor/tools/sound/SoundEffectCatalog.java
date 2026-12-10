package com.fadcam.ui.faditor.tools.sound;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * AUD-1 (owner's pick C1): the "Add effect" picker for sound, sectioned by family the way picture
 * effects are. Pure Java (no Android), so the harness can check it.
 *
 * <p>Four kinds of entry:</p>
 * <ul>
 *   <li>{@link Kind#BAKE}: a clean-up that makes a processed copy (Studio Voice, Reduce noise,
 *       Fix audio, Normalize). Its card shows a progress ring while the copy is made; Off plays the
 *       original; x is Revert. One at a time per clip.</li>
 *   <li>{@link Kind#VOICE}: the live voice clean-up chain (gate, de-ess, compressor...), the clip's
 *       old "Enhance voice" switch, now a card at the top of the live cards.</li>
 *   <li>{@link Kind#LIVE}: an effect card on the clip's {@code AudioFxStack} ({@code ref} is its type id).</li>
 *   <li>{@link Kind#COMING}: not built yet. Shown faded with "coming"; a tap says so. Never a dead control.</li>
 * </ul>
 */
public final class SoundEffectCatalog {

    public enum Family { CLEAN_UP, TONE, SPACE, CHARACTER }

    public enum Kind { BAKE, VOICE, LIVE, COMING }

    /** Studio Voice is a bake that runs its own renderer, not a BakedAudioCache chain. */
    public static final String STUDIO_VOICE = "studioVoice";
    /** BakedAudioCache chain ids (kept as text here so this class stays plain Java). */
    public static final String CHAIN_DENOISE = "afftdn";
    public static final String CHAIN_FIX = "fix";
    public static final String CHAIN_LOUDNORM = "loudnorm2";

    public static final class Entry {
        /** Stable key; the drawer maps it to its words and hover label. */
        public final String key;
        public final Family family;
        public final Kind kind;
        /** BAKE: chain id or {@link #STUDIO_VOICE}; LIVE: the card type id; else null. */
        public final String ref;

        Entry(String key, Family family, Kind kind, String ref) {
            this.key = key;
            this.family = family;
            this.kind = kind;
            this.ref = ref;
        }

        public boolean available() { return kind != Kind.COMING; }
    }

    private static final List<Entry> ALL = Collections.unmodifiableList(Arrays.asList(
            new Entry("studio_voice", Family.CLEAN_UP, Kind.BAKE, STUDIO_VOICE),
            new Entry("reduce_noise", Family.CLEAN_UP, Kind.BAKE, CHAIN_DENOISE),
            new Entry("fix_audio", Family.CLEAN_UP, Kind.BAKE, CHAIN_FIX),
            new Entry("normalize", Family.CLEAN_UP, Kind.BAKE, CHAIN_LOUDNORM),
            new Entry("voice_cleanup", Family.CLEAN_UP, Kind.VOICE, null),
            new Entry("eq", Family.TONE, Kind.COMING, null),
            new Entry("low_high_cut", Family.TONE, Kind.COMING, null),
            new Entry("compressor", Family.TONE, Kind.COMING, null),
            new Entry("de_ess", Family.TONE, Kind.COMING, null),
            new Entry("reverb", Family.SPACE, Kind.LIVE, "reverb"),
            new Entry("echo", Family.SPACE, Kind.LIVE, "echo"),
            new Entry("pitch", Family.CHARACTER, Kind.COMING, null),
            new Entry("telephone", Family.CHARACTER, Kind.COMING, null),
            new Entry("megaphone", Family.CHARACTER, Kind.COMING, null),
            new Entry("voice_changer", Family.CHARACTER, Kind.COMING, null)));

    private SoundEffectCatalog() {}

    public static List<Entry> all() { return ALL; }

    /** The entries of one family, in picker order. */
    public static List<Entry> family(Family f) {
        List<Entry> out = new ArrayList<>();
        for (Entry e : ALL) if (e.family == f) out.add(e);
        return out;
    }

    /** The entry for a live card type id, or null. */
    public static Entry forCardType(String typeId) {
        for (Entry e : ALL) if (e.kind == Kind.LIVE && e.ref.equals(typeId)) return e;
        return null;
    }

    /**
     * The owner's empty-state rule: a clip with no clean-up, no voice clean-up and no cards shows
     * the picker sections straight away; anything added turns the tab into the card stack with
     * "+ Add effect" at the bottom.
     */
    public static boolean showPickerOnly(boolean hasCleanUp, boolean voiceOn, int liveCards) {
        return !hasCleanUp && !voiceOn && liveCards == 0;
    }

    /** A clean-up runs on the original sound, so a second one waits until the first is removed. */
    public static boolean canStartCleanUp(boolean hasCleanUp, boolean baking) {
        return !hasCleanUp && !baking;
    }
}
