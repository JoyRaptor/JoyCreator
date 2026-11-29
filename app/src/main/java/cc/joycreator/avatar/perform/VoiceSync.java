package cc.joycreator.avatar.perform;

/**
 * Keeps a take's voice in step with the take's clock (P17: the room plays the voice with its take). Pure: each frame it says
 * what the sound should do given whether the take is playing, where its clock is, and where the sound is.
 *
 * <p>Playing starts the sound from the clock; a scrub (the clock moves while nothing plays) is silent and the sound stops;
 * the loop (the clock jumps back to the start) and any drift past {@link #DRIFT} re-start the sound from the clock.
 * While recording the old voice is silent: the Mic's own sound is being made.</p>
 */
public final class VoiceSync {
    public enum Act {NONE, PLAY_FROM, STOP}

    /** How far the sound may wander from the clock, in seconds, before it is put back. */
    public static final double DRIFT = 0.2;

    private VoiceSync() {
    }

    /**
     * @param playing   the take is playing (and not recording)
     * @param sounding  the sound is playing now
     * @param ph        the take's clock, seconds
     * @param lastPh    the clock at the last frame
     * @param soundAt   where the sound is, seconds (ignored when not sounding)
     * @param voiceEnd  the voice's length, seconds
     */
    public static Act decide(boolean playing, boolean sounding, double ph, double lastPh, double soundAt, double voiceEnd) {
        if (!playing || ph >= voiceEnd) return sounding ? Act.STOP : Act.NONE;
        if (!sounding) return Act.PLAY_FROM;
        if (ph < lastPh - 0.1) return Act.PLAY_FROM;                       // the loop came round
        if (Math.abs(soundAt - ph) > DRIFT) return Act.PLAY_FROM;           // drifted
        return Act.NONE;
    }
}
