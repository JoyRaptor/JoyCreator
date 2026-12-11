import cc.joycreator.avatar.perform.TakeVoice;
import cc.joycreator.avatar.perform.VoiceCapture;
import cc.joycreator.avatar.perform.Wav;

import java.util.Arrays;

/** P17: what the microphone heard in a pass becomes the take's voice, in the pass's own time. Run: bash tools/jvm-harness/run-avatar-voice.sh */
public class VoiceCaptureTest {
    static int pass, fail;

    static void ok(boolean c, String what) {
        if (c) pass++;
        else {
            fail++;
            System.out.println("FAIL " + what);
        }
    }

    static void feed(VoiceCapture cap, double endSeconds, int n, short v) {
        short[] s = new short[n];
        Arrays.fill(s, v);
        cap.block(s, n, 16000, (long) (endSeconds * 1e9));
    }

    static double at(Wav.Pcm p, double t) {
        return p.d[(int) Math.round(t * p.rate)];
    }

    /** A 1.3 s take played with frames 0.15 s apart, the clock stepping min(0.1, 0.15); restarts after the first start. */
    static int restarts(boolean follow) {
        double real = 0, ph = 0, last = 0, startedAt = 0, startPh = 0, end = 1.3;
        boolean sounding = false;
        int n = 0;
        for (int f = 0; f < 8; f++) {
            real += 0.15;
            ph += 0.1;
            double at = sounding ? startPh + (real - startedAt) : Double.NaN;
            if (follow) ph = cc.joycreator.avatar.perform.VoiceSync.follow(ph, at, end);
            cc.joycreator.avatar.perform.VoiceSync.Act act = cc.joycreator.avatar.perform.VoiceSync.decide(true, sounding, ph, last, sounding ? at : 0, end);
            if (act == cc.joycreator.avatar.perform.VoiceSync.Act.PLAY_FROM) {
                if (sounding) n++;
                sounding = true;
                startedAt = real;
                startPh = ph;
            } else if (act == cc.joycreator.avatar.perform.VoiceSync.Act.STOP) sounding = false;
            last = ph;
        }
        return n;
    }

    public static void main(String[] a) {
        // a second of sound heard in tenths, the Mic on from 0.2 s to 0.8 s of the take, over an old quiet voice
        VoiceCapture cap = new VoiceCapture();
        cap.begin(0);
        float[] oldD = new float[(int) (1.5 * TakeVoice.RATE)];
        Arrays.fill(oldD, 0.1f);
        Wav.Pcm old = new Wav.Pcm(TakeVoice.RATE, oldD);
        cap.mic(false, 0.0, 0);
        for (int k = 1; k <= 10; k++) {
            feed(cap, k * 0.1, 1600, (short) 16384);
            if (k == 2) cap.mic(true, 0.2, (long) (0.2e9));
            if (k == 8) cap.mic(false, 0.8, (long) (0.8e9));
        }
        ok(cap.heardAnything(), "a pass with the Mic on heard something");
        Wav.Pcm v = cap.finish(1.5, old, 1.0);
        ok(v != null && v.d.length == (int) (1.5 * TakeVoice.RATE), "the voice is exactly as long as the take");
        ok(v != null && Math.abs(at(v, 0.5) - 0.5) < 0.02, "inside the stretch the voice is what was heard");
        ok(v != null && Math.abs(at(v, 0.1) - 0.1) < 0.02 && Math.abs(at(v, 1.2) - 0.1) < 0.02, "outside it the old voice stays");

        // the Mic switched on late: the sound lands where it was heard, the rest is silence
        cap = new VoiceCapture();
        cap.begin(0);
        cap.mic(false, 0.0, 0);
        cap.mic(true, 0.5, (long) (0.5e9));
        feed(cap, 0.6, 1600, (short) 16384);
        Wav.Pcm late = cap.finish(1.0, null, 0.6);
        ok(late != null && Math.abs(at(late, 0.55) - 0.5) < 0.02 && Math.abs(at(late, 0.2)) < 0.001, "a late start leaves silence before it and the sound at its own time");

        // a pass without the Mic leaves the voice alone
        cap = new VoiceCapture();
        cap.begin(0);
        cap.mic(false, 0.3, (long) 3e8);
        ok(!cap.heardAnything() && cap.finish(1.0, null, 1.0) == null, "a pass without the Mic keeps no voice");
        ok(!cap.active(), "and the capture is over");

        // the voice plays with its take: start from the clock, silent scrub, the loop and drift put it back, never while recording
        ok(cc.joycreator.avatar.perform.VoiceSync.decide(true, false, 1.0, 0.9, 0, 3) == cc.joycreator.avatar.perform.VoiceSync.Act.PLAY_FROM, "play starts the voice from the clock");
        ok(cc.joycreator.avatar.perform.VoiceSync.decide(true, true, 1.1, 1.0, 1.1, 3) == cc.joycreator.avatar.perform.VoiceSync.Act.NONE, "and leaves it be while it keeps up");
        ok(cc.joycreator.avatar.perform.VoiceSync.decide(false, true, 2.0, 1.0, 1.0, 3) == cc.joycreator.avatar.perform.VoiceSync.Act.STOP, "a scrub or a stop silences it");
        ok(cc.joycreator.avatar.perform.VoiceSync.decide(true, true, 0.02, 2.9, 2.95, 3) == cc.joycreator.avatar.perform.VoiceSync.Act.PLAY_FROM, "the loop coming round starts the voice again from the top");
        ok(cc.joycreator.avatar.perform.VoiceSync.decide(true, true, 1.0, 0.95, 1.5, 3) == cc.joycreator.avatar.perform.VoiceSync.Act.PLAY_FROM, "a voice that drifted is put back on the clock");
        ok(cc.joycreator.avatar.perform.VoiceSync.decide(true, true, 3.5, 3.4, 3.0, 3) == cc.joycreator.avatar.perform.VoiceSync.Act.STOP, "a take longer than its voice goes quiet past the voice's end");
        // dropped frames (each 0.15 s late, the room caps a frame's time at 0.1 s): the sound runs on real time, the clock does not
        ok(restarts(false) > 0, "without following the sound, a late clock keeps restarting the voice (" + restarts(false) + " restarts in 1.3 s)");
        ok(restarts(true) == 0, "the clock following the sound: the voice plays through once started (" + restarts(true) + " restarts)");
        ok(cc.joycreator.avatar.perform.VoiceSync.follow(1.0, 0.8, 3) == 1.0, "the clock never goes back for a late sound");
        ok(cc.joycreator.avatar.perform.VoiceSync.follow(1.0, Double.NaN, 3) == 1.0, "no sound: the clock is left alone");
        ok(cc.joycreator.avatar.perform.VoiceSync.follow(1.0, 2.5, 3) == 1.0, "a sound a second or more ahead is not believed");

        System.out.println((fail > 0 ? "FAILED " : "PASSED ") + pass + " checks, " + fail + " failures");
        System.exit(fail > 0 ? 1 : 0);
    }
}
