import cc.joycreator.watch.StartStop.Say;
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
    static Say feed(SoundTrigger t, byte[] pcm, long from, long to) {
        for (long now = from; now <= to; now += 50) {
            Say a = t.onPcm(pcm, pcm.length, now);
            if (a != Say.NOTHING) return a;
        }
        return Say.NOTHING;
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
        check(feed(t, sound(60), 0, 5000) == Say.NOTHING, "a quiet room starts nothing");
        check(feed(t, sound(6000), 6000, 7000) == Say.START, "a sound starts recording");
        check(feed(t, sound(6000), 7050, 9000) == Say.NOTHING, "and it carries on while it lasts");
        check(feed(t, sound(60), 9050, 10500) == Say.NOTHING, "a short quiet does not stop it");
        check(feed(t, sound(60), 10550, 15000) == Say.STOP, "a long quiet does");

        // ---- a single click is not enough
        SoundTrigger c = new SoundTrigger(50, 2000);
        check(c.onPcm(sound(20000), 4096, 100) == Say.NOTHING, "one click: nothing yet");
        check(feed(c, sound(60), 150, 3000) == Say.NOTHING, "and nothing after it");

        // ---- sensitivity: the same soft sound
        SoundTrigger low = new SoundTrigger(20, 2000);
        feed(low, sound(60), 0, 2000);
        check(feed(low, sound(600), 2050, 4000) == Say.NOTHING, "low sensitivity ignores a soft sound");
        SoundTrigger high = new SoundTrigger(90, 2000);
        feed(high, sound(60), 0, 2000);
        check(feed(high, sound(600), 2050, 4000) == Say.START, "high sensitivity hears it");

        // ---- FLD-c (Note 9, 12-05): a living room hums at about -44 dB; at the default sensitivity 80 the old
        // fixed line heard that hum as sound, so a take started on nothing and never paused. It learns the room now.
        byte[] room = sound(206);            // -44 dB
        byte[] voice = sound(3000);          // -21 dB
        SoundTrigger home = new SoundTrigger(80, 2000);
        check(feed(home, room, 50, 6000) == Say.NOTHING, "a -44 dB room starts nothing at sensitivity 80");
        check(feed(home, voice, 6050, 7500) == Say.START, "talking over that room starts it");
        check(feed(home, room, 7550, 12000) == Say.STOP, "back to the room's hum stops it");
        check(feed(home, voice, 12050, 14000) == Say.START, "and the next word starts it again");

        // Pressed record while someone was already talking: that talk is taken as the room at first, then the
        // real quiet teaches it better, and the next sound is heard.
        SoundTrigger busy = new SoundTrigger(80, 2000);
        feed(busy, voice, 50, 2000);
        check(feed(busy, room, 2050, 5000) == Say.NOTHING, "the quiet after the first talk starts nothing");
        check(feed(busy, voice, 5050, 7000) == Say.START, "the next talk is heard");

        // A fan switched on while waiting becomes part of the room instead of a recording.
        SoundTrigger fan = new SoundTrigger(80, 2000);
        feed(fan, sound(60), 50, 3000);
        byte[] fanHum = sound(250);          // a soft steady hum, about -42 dB
        Say first = feed(fan, fanHum, 3050, 4000);
        long quietAfter = 0;
        for (long now = 4050; now <= 90000; now += 50) {
            if (fan.onPcm(fanHum, fanHum.length, now) == Say.STOP) quietAfter = now;
        }
        check(first == Say.NOTHING || quietAfter > 0, "a steady fan is learned as room within a minute and a half");

        System.out.println("CaptureTriggerTest: " + passes + " passed, " + fails + " failed");
        System.exit(fails > 0 ? 1 : 0);
    }
}
