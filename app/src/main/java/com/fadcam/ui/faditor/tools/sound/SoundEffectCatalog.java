package com.fadcam.ui.faditor.tools.sound;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * AUD-1 (owner's pick C1): the "Add effect" picker for sound, sectioned by family the way picture
 * effects are. Pure Java (no Android), so the harness can check it.
 *
 * <p>VOX-1 (12-17): Clean up lists the fixes by the problem they solve (Do it all, Remove background
 * noise, Cut hum &amp; room ring, Make it sound like a good mic, Even out loudness, Live voice polish);
 * the earlier Studio Voice, Reduce noise and Fix audio stay selectable under {@link Family#OLDER}
 * (house rule: a reworked tool ships beside the old one). Keys never change, so saved work still opens.</p>
 *
 * <p>Four kinds of entry:</p>
 * <ul>
 *   <li>{@link Kind#BAKE}: a clean-up that makes a processed copy (the voice clean-ups, Even out
 *       loudness, the older ones). Its card shows a progress ring while the copy is made; Off plays the
 *       original; x is Revert. One at a time per clip.</li>
 *   <li>{@link Kind#VOICE}: the live voice clean-up chain (gate, de-ess, compressor...), the clip's
 *       old "Enhance voice" switch, now a card at the top of the live cards.</li>
 *   <li>{@link Kind#LIVE}: an effect card on the clip's {@code AudioFxStack} ({@code ref} is its type id).</li>
 *   <li>{@link Kind#COMING}: not built yet. Shown faded with "coming"; a tap says so. Never a dead control.</li>
 * </ul>
 */
public final class SoundEffectCatalog {

    public enum Family { CLEAN_UP, TONE, SPACE, CHARACTER, MAKE, OLDER }

    public enum Kind { BAKE, VOICE, LIVE, COMING }

    /** Studio Voice is a bake that runs its own renderer, not a BakedAudioCache chain. */
    public static final String STUDIO_VOICE = "studioVoice";
    /** BakedAudioCache chain ids (kept as text here so this class stays plain Java). */
    public static final String CHAIN_DENOISE = "afftdn";
    public static final String CHAIN_FIX = "fix";
    public static final String CHAIN_LOUDNORM = "loudnorm2";
    /** VOX-1 voice clean-up chains (audio/VoiceCleanChains). */
    public static final String VOICE_ALL = "voice_all";
    public static final String VOICE_NOISE = "voice_noise";
    public static final String VOICE_ROOM = "voice_room";
    public static final String VOICE_ECHO = "voice_echo";
    public static final String VOICE_MIC = "voice_mic";
    public static final String VOICE_WIND = "voice_wind";

    /** W1-P014: music under a voice. Only a sound clip has it: it looks at everything else in the project. */
    public static final String STEP_BACK = "stepback";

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
            new Entry("voice_all", Family.CLEAN_UP, Kind.BAKE, VOICE_ALL),
            new Entry("voice_noise", Family.CLEAN_UP, Kind.BAKE, VOICE_NOISE),
            new Entry("voice_wind", Family.CLEAN_UP, Kind.BAKE, VOICE_WIND),
            new Entry("voice_echo", Family.CLEAN_UP, Kind.BAKE, VOICE_ECHO),
            new Entry("voice_room", Family.CLEAN_UP, Kind.BAKE, VOICE_ROOM),
            new Entry("voice_mic", Family.CLEAN_UP, Kind.BAKE, VOICE_MIC),
            new Entry("normalize", Family.CLEAN_UP, Kind.BAKE, CHAIN_LOUDNORM),
            new Entry("voice_cleanup", Family.CLEAN_UP, Kind.VOICE, null),
            new Entry("step_back", Family.CLEAN_UP, Kind.LIVE, STEP_BACK),
            new Entry("eq", Family.TONE, Kind.LIVE, "eq"),
            new Entry("low_high_cut", Family.TONE, Kind.COMING, null),
            new Entry("compressor", Family.TONE, Kind.COMING, null),
            new Entry("de_ess", Family.TONE, Kind.COMING, null),
            new Entry("reverb", Family.SPACE, Kind.LIVE, "reverb"),
            new Entry("echo", Family.SPACE, Kind.LIVE, "echo"),
            new Entry("pitch", Family.CHARACTER, Kind.COMING, null),
            new Entry("telephone", Family.CHARACTER, Kind.COMING, null),
            new Entry("megaphone", Family.CHARACTER, Kind.COMING, null),
            new Entry("voice_changer", Family.CHARACTER, Kind.COMING, null),
            new Entry("tone", Family.MAKE, Kind.LIVE, "tone"),
            new Entry("studio_voice", Family.OLDER, Kind.BAKE, STUDIO_VOICE),
            new Entry("reduce_noise", Family.OLDER, Kind.BAKE, CHAIN_DENOISE),
            new Entry("fix_audio", Family.OLDER, Kind.BAKE, CHAIN_FIX)));

    private SoundEffectCatalog() {}

    public static List<Entry> all() { return ALL; }

    /** The entries of one family, in picker order. */
    public static List<Entry> family(Family f) {
        List<Entry> out = new ArrayList<>();
        for (Entry e : ALL) if (e.family == f) out.add(e);
        return out;
    }

    /** The entry with this key, or null. */
    public static Entry byKey(String key) {
        for (Entry e : ALL) if (e.key.equals(key)) return e;
        return null;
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

    /** Whether this entry only cleans a sound that is there: nothing for it to do on a film without one. */
    public static boolean cleans(Entry e) { return e.kind == Kind.BAKE || e.kind == Kind.VOICE; }

    /** A clean-up runs on the original sound, so a second one waits until the first is removed. */
    public static boolean canStartCleanUp(boolean hasCleanUp, boolean baking) {
        return !hasCleanUp && !baking;
    }
}
