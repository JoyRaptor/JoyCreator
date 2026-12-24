package com.fadcam.ui.faditor.audio;

import java.util.ArrayList;
import java.util.List;

/**
 * VOX-1: the voice clean-up bakes and what each one runs, as data. Named by the problem they
 * fix so the buttons and explainers can say exactly which steps a button runs.
 *
 * <ol>
 *   <li>{@link #NOISE} "Remove background noise": DeepFilterNet3 (fans, traffic, hiss, room tone).</li>
 *   <li>{@link #ECHO} "Remove room echo" (VOX-2): DeepFilterNet3 first, then LocalVQE's echo mask ({@link RoomEcho}).</li>
 *   <li>{@link #ROOM} "Cut hum &amp; room ring": finds mains hum and a ringing room note in this clip and notches them.</li>
 *   <li>{@link #MIC} "Make it sound like a good mic": the bake-off's mic polish (low cut, soft
 *       expander, warmth, less box, presence, air, de-esser, gentle compressor).</li>
 *   <li>{@link #WIND} "Windy outside" (owner, 12-22): a steep low cut takes the wind's rumble away before
 *       DeepFilterNet3 hears it, then even loudness. No echo step (there are no walls) and no hum step.</li>
 *   <li>{@link #ALL} "Do it all": noise, then room echo, then hum &amp; ring, then mic, then even loudness (-16 LUFS).</li>
 * </ol>
 * No Android types (the harness checks the chains).
 */
public final class VoiceCleanChains {
    public static final String NOISE = "voice_noise";
    public static final String ROOM = "voice_room";
    public static final String ECHO = "voice_echo";
    public static final String MIC = "voice_mic";
    public static final String WIND = "voice_wind";
    public static final String ALL = "voice_all";
    /** Bump when any of them changes, so an old bake is never served as the new sound. */
    public static final String VERSION = "vox2-v3";

    public enum Step { WIND_CUT, NOISE, ECHO, ROOM, MIC, LOUDNESS }

    /**
     * Before the de-esser, and only for what is over full scale (a loud recording is, once its highs are lifted): FFmpeg's
     * de-esser turns sound 1 dB over into one 35 dB over, and a little more into no sound at all (12-24). Pressed together
     * first, then cut, so that nothing whatever gets past; everything below comes through as it was.
     */
    static final String OVER_THE_TOP = ",acompressor=threshold=0.93:ratio=20:attack=0.01:release=50:detection=peak:knee=1"
            + ",asoftclip=type=hard:threshold=0.98";

    /**
     * Chain 23's "mic polish" from the 12-17 bake-off (it did not lift the background: the expander
     * runs first and the compressor is soft). Order: low cut, expander, warmth +1.5 dB at 150 Hz,
     * less box -3 dB at 320 Hz, presence +3 dB at 4 kHz, air +2.5 dB above 9 kHz, de-esser, compressor.
     */
    public static final String MIC_POLISH = "highpass=f=80"
            + ",agate=threshold=0.012:ratio=2:range=0.2:attack=5:release=200:knee=6"
            + ",equalizer=f=150:t=o:w=1:g=1.5"
            + ",equalizer=f=320:t=o:w=1.2:g=-3"
            + ",equalizer=f=4000:t=o:w=1.5:g=3"
            + ",highshelf=f=9000:g=2.5"
            + OVER_THE_TOP
            + ",deesser=i=0.4"
            + ",acompressor=threshold=-16dB:ratio=2:attack=10:release=150:knee=6";

    /**
     * The wind cut, before the noise model: two high-passes whose Qs make one 4th-order Butterworth at 100 Hz
     * (24 dB an octave). A 40 Hz buffet drops 32 dB; a deep voice's 120 Hz loses under 1 dB.
     */
    public static final String WIND_LOW_CUT = "highpass=f=100:t=q:w=0.5412,highpass=f=100:t=q:w=1.3066";

    private VoiceCleanChains() {}

    public static boolean handles(String chain) {
        return NOISE.equals(chain) || ECHO.equals(chain) || ROOM.equals(chain) || MIC.equals(chain)
                || WIND.equals(chain) || ALL.equals(chain);
    }

    /** The steps a chain runs, in order. */
    public static List<Step> steps(String chain) {
        List<Step> s = new ArrayList<>();
        if (WIND.equals(chain)) s.add(Step.WIND_CUT);
        // the echo model works on a voice with the noise already gone (bake-off 12-17), so it always follows NOISE
        if (WIND.equals(chain) || NOISE.equals(chain) || ECHO.equals(chain) || ALL.equals(chain)) s.add(Step.NOISE);
        if (ECHO.equals(chain) || ALL.equals(chain)) s.add(Step.ECHO);
        if (ROOM.equals(chain) || ALL.equals(chain)) s.add(Step.ROOM);
        if (MIC.equals(chain) || ALL.equals(chain)) s.add(Step.MIC);
        if (WIND.equals(chain) || ALL.equals(chain)) s.add(Step.LOUDNESS);
        if (s.isEmpty()) throw new IllegalArgumentException("not a voice clean-up chain: " + chain);
        return s;
    }

    /**
     * The FFmpeg filters run after the neural step: notches (as found), then the mic polish. Never
     * empty ("anull" when there is nothing), never with the loudness step (that is measured first).
     */
    public static String filters(String chain, String notches) {
        List<Step> steps = steps(chain);
        StringBuilder f = new StringBuilder();
        if (steps.contains(Step.ROOM) && notches != null && !notches.isEmpty()) f.append(notches);
        if (steps.contains(Step.MIC)) {
            if (f.length() > 0) f.append(',');
            f.append(MIC_POLISH);
        }
        return f.length() == 0 ? "anull" : f.toString();
    }
}
