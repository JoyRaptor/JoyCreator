import com.fadcam.motion.domain.state.MotionStateMachine.TransitionAction;
import com.fadcam.motion.domain.trigger.CaptureTrigger;
import com.fadcam.motion.domain.trigger.SoundTrigger;

/** Motion- or noise-triggered capture as a Capture choice (SHELL-51). */
public class CaptureTriggerTest {

    static int fails, passes;

    static void check(boolean ok, String what) {
        if (ok) passes++; else { fails++; System.out.println("FAIL " + what); }
    }

    /** 16-bit little-endian samples: a square wave of this amplitude (0..32767). */
    static byte[] sound(int amplitude) {
        byte[] b = new byte[4096];
        for (int i = 0; i < b.length; i += 2) {
            int v = (i / 2) % 2 == 0 ? amplitude : -amplitude;
            b[i] = (byte) v;
            b[i + 1] = (byte) (v >> 8);
        }
        return b;
    }

    /** Feeds 50 ms pieces from {@code from} to {@code to}; returns the first thing asked for, or NONE. */
    static TransitionAction feed(SoundTrigger t, byte[] pcm, long from, long to) {
        for (long now = from; now <= to; now += 50) {
            TransitionAction a = t.onPcm(pcm, pcm.length, now);
            if (a != TransitionAction.NONE) return a;
        }
        return TransitionAction.NONE;
    }

    public static void main(String[] args) {
        // ---- which choice is on, from the two stored switches
        check(CaptureTrigger.of(false, false) == CaptureTrigger.ALWAYS, "nothing on: always");
        check(CaptureTrigger.of(true, false) == CaptureTrigger.MOTION, "the old Motion Lab switch is On motion");
        check(CaptureTrigger.of(false, true) == CaptureTrigger.SOUND, "sound");
        check(CaptureTrigger.of(true, true) == CaptureTrigger.MOTION, "motion switched on elsewhere wins");
        check(CaptureTrigger.MOTION.motionSwitch() && !CaptureTrigger.MOTION.soundSwitch(), "motion stores");
        check(CaptureTrigger.SOUND.soundSwitch() && !CaptureTrigger.SOUND.motionSwitch(), "sound stores");
        check(!CaptureTrigger.ALWAYS.soundSwitch() && !CaptureTrigger.ALWAYS.motionSwitch(), "always stores");

        // ---- loudness
        check(SoundTrigger.loudness(sound(0), 4096) == 0f, "silence is 0");
        check(SoundTrigger.loudness(sound(32767), 4096) > 0.99f, "full scale is 1");
        float talk = SoundTrigger.loudness(sound(3000), 4096);
        check(talk > 0.6f && talk < 0.72f, "talking level (-21 dB) is about two thirds: " + talk);
        check(SoundTrigger.loudness(new byte[0], 0) == 0f, "an empty piece is silence");

        // ---- a quiet room never starts it; a sound does; quiet again stops it after the tail
        SoundTrigger t = new SoundTrigger(50, 2000);
        check(feed(t, sound(60), 0, 5000) == TransitionAction.NONE, "a quiet room starts nothing");
        check(feed(t, sound(6000), 6000, 7000) == TransitionAction.START_RECORDING, "a sound starts recording");
        check(feed(t, sound(6000), 7050, 9000) == TransitionAction.NONE, "and it carries on while it lasts");
        check(feed(t, sound(60), 9050, 10500) == TransitionAction.NONE, "a short quiet does not stop it");
        check(feed(t, sound(60), 10550, 15000) == TransitionAction.STOP_RECORDING, "a long quiet does");

        // ---- a single click is not enough
        SoundTrigger c = new SoundTrigger(50, 2000);
        check(c.onPcm(sound(20000), 4096, 100) == TransitionAction.NONE, "one click: nothing yet");
        check(feed(c, sound(60), 150, 3000) == TransitionAction.NONE, "and nothing after it");

        // ---- sensitivity: the same soft sound
        check(feed(new SoundTrigger(20, 2000), sound(600), 100, 2100) == TransitionAction.NONE, "low sensitivity ignores a soft sound");
        check(feed(new SoundTrigger(90, 2000), sound(600), 100, 2100) == TransitionAction.START_RECORDING, "high sensitivity hears it");

        System.out.println("CaptureTriggerTest: " + passes + " passed, " + fails + " failed");
        System.exit(fails > 0 ? 1 : 0);
    }
}
