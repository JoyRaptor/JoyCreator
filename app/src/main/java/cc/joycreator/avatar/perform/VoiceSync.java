package cc.joycreator.avatar.perform;

/**
 * Keeps a take's voice in step with the take's clock (P17: the room plays the voice with its take). Pure: each frame it says
 * what the sound should do given whether the take is playing, where its clock is, and where the sound is.
 *
 * <p>Playing starts the sound from the clock; a scrub (the clock moves while nothing plays) is silent and the sound stops;
 * the loop (the clock jumps back to the start) and any drift past {@link #DRIFT} re-start the sound from the clock.
 * While recording the old voice is silent: the Mic's own sound is being made.</p>
 *
 * <p>The sound is the clock while it plays ({@link #follow}): a frame's time is capped, so when frames drop (a slow phone, a busy
 * moment) the take's clock falls behind real time while the sound does not. Putting the sound back on the late clock restarted
 * it over and over (a stutter, and the voice never got far); instead the clock catches up with the sound.</p>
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

    /**
     * Where the take's clock should be, given the sound playing: the sound's place when the clock has fallen behind it (by less
     * than a second, inside the voice), else the clock as it is. The clock never goes back for the sound: a sound that runs
     * late is put back on the clock by {@link #decide}.
     *
     * @param ph       the take's clock after this frame's step
     * @param soundAt  where the sound is, seconds (NaN: not sounding)
     * @param voiceEnd the voice's length, seconds
     */
    public static double follow(double ph, double soundAt, double voiceEnd) {
        if (Double.isNaN(soundAt) || soundAt >= voiceEnd) return ph;
        return soundAt > ph && soundAt - ph < 1.0 ? soundAt : ph;
    }
}
