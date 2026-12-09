package cc.joycreator.avatar.studio;

/**
 * Automatic lip sync (W1-P003): one tap and a character's mouth follows the voice under it. This finds WHICH sound
 * that is and builds the acting plan for it; the reading itself is {@link ActingRun}'s sound step ({@link SoundLips},
 * the pilot's voice-to-mouth), and Keep as driver reads it again by itself whenever the voice or the character moves
 * or is trimmed.
 *
 * <p>Plain Java, no Android (JVM-harness tested: tools/jvm-harness/run-avatar-autolips.sh): the editor hands in each
 * sound's id, label, place and whether it is muted.</p>
 */
public final class AutoLips {
    private AutoLips() {}

    /** How a plan names a sound layer as a source ({@code sound:<id>}); {@link ActingRun#SOUND} is this. */
    public static final String SOUND = "sound:";

    /** One sound on the timeline, as the editor sees it. */
    public static final class Sound {
        public final String id, label;
        public final long startMs, lengthMs;
        public final boolean muted;

        public Sound(String id, String label, long startMs, long lengthMs, boolean muted) {
            this.id = id;
            this.label = label == null ? "" : label;
            this.startMs = startMs;
            this.lengthMs = Math.max(0, lengthMs);
            this.muted = muted;
        }
    }

    /**
     * The voice for a character on the timeline from {@code itemStartMs} to {@code itemEndMs}: the character's own
     * voice when one is there (its label is {@code ownVoiceLabel}, the name Studio gives a character's voice), else
     * the sound that plays longest under it. A muted sound, or one that never plays under the character, is never
     * picked. Null when there is none.
     */
    public static String pickVoice(Sound[] sounds, long itemStartMs, long itemEndMs, String ownVoiceLabel) {
        String best = null;
        long bestOverlap = 0;
        boolean bestOwn = false;
        for (Sound s : sounds) {
            if (s == null || s.muted) continue;
            long overlap = Math.min(itemEndMs, s.startMs + s.lengthMs) - Math.max(itemStartMs, s.startMs);
            if (overlap <= 0) continue;
            boolean own = ownVoiceLabel != null && !ownVoiceLabel.isEmpty() && ownVoiceLabel.equals(s.label);
            if (best == null || (own && !bestOwn) || (own == bestOwn && overlap > bestOverlap)) {
                best = s.id;
                bestOverlap = overlap;
                bestOwn = own;
            }
        }
        return best;
    }

    /**
     * The plan with the lips taken from sound {@code soundId} (and off every other source). Everything else the plan
     * already drives stays. It keeps following the voice by itself (Keep as driver) unless the plan still reads a video
     * once: switching that to Keep would hide and silence the video, which this tap must never do.
     */
    public static Acting.Plan lipsFrom(Acting.Plan current, String soundId) {
        Acting.Plan p = current == null ? new Acting.Plan() : current.copy();
        p.tick(SOUND + soundId, Acting.Listen.LIPS, true);
        p.source(SOUND + soundId).readAt = "";
        p.tidy();
        if (!p.keepAsDriver && soundsOnly(p)) p.keepAsDriver = true;
        return p;
    }

    /** True when every source the plan reads is a sound (no face to find, so the face model is not needed). */
    public static boolean soundsOnly(Acting.Plan p) {
        for (Acting.Source s : p.sources) {
            if (!s.listen.isEmpty() && !s.clipId.startsWith(SOUND)) return false;
        }
        return true;
    }
}
