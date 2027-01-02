package cc.joycreator.avatar.emu;

import android.os.SystemClock;

import androidx.media3.common.C;
import androidx.media3.common.audio.BaseAudioProcessor;

import com.fadcam.R;
import com.fadcam.ui.faditor.compositor.MasterPlaybackEngine;
import com.fadcam.ui.faditor.model.FaditorProject;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeMap;

/** Plays a project in the editor and hears what the film's own player gives to the phone, each sample with the player's clock. */
final class SoundWalkPlayerEar {
    private SoundWalkPlayerEar() {}

    /** The player's sink, whose clock the picture and the playhead follow. */
    private static volatile Object sink;

    private static final class Tail extends BaseAudioProcessor {
        /** Null where the player began anew: it does so at every clip too, and what came before was heard all the same. */
        final List<short[]> sound = new ArrayList<>();
        final List<Double> clock = new ArrayList<>();
        int rate = 48000, sides = 1, lost;
        private Object of;
        private Field start;
        private Method frames;

        @Override protected AudioFormat onConfigure(AudioFormat in) {
            rate = in.sampleRate;
            sides = in.channelCount;
            return in.encoding == C.ENCODING_PCM_16BIT ? in : AudioFormat.NOT_SET;
        }

        @Override public void queueInput(ByteBuffer in) {
            int n = in.remaining() / 2 / sides;
            if (n == 0) return;
            short[] x = new short[n];
            ByteBuffer from = in.duplicate().order(ByteOrder.nativeOrder());
            for (int i = 0; i < n; i++) x[i] = from.getShort(from.position() + i * sides * 2);
            replaceOutputBuffer(in.remaining()).put(in).flip();
            Object s = sink;
            if (s == null) return;
            try {
                if (s != of) {
                    of = s;
                    start = s.getClass().getDeclaredField("startMediaTimeUs");
                    start.setAccessible(true);
                    frames = s.getClass().getDeclaredMethod("getSubmittedFrames");
                    frames.setAccessible(true);
                }
                double ms = start.getLong(s) / 1000.0 + ((Long) frames.invoke(s) - n) * 1000.0 / rate;
                synchronized (this) { sound.add(x); clock.add(ms); }
            } catch (ReflectiveOperationException e) {
                lost++;
            }
        }

        @Override protected void onFlush() { synchronized (this) { sound.add(null); clock.add(0.0); } }

        synchronized TreeMap<Integer, Double> clicks() {
            TreeMap<Integer, Double> l = new TreeMap<>();
            for (int from = 0, to; from < sound.size(); from = to + 1) {
                int n = 0;
                for (to = from; to < sound.size() && sound.get(to) != null; to++) n += sound.get(to).length;
                double[] x = new double[n], ms = new double[n];
                int at = 0;
                for (int k = from; k < to; k++) for (int i = 0; i < sound.get(k).length; i++, at++) {
                    x[at] = sound.get(k)[i] / 32768.0;
                    ms[at] = clock.get(k) + i * 1000.0 / rate;
                }
                // what was made ready before the film was played has its place by the same clock
                for (java.util.Map.Entry<Integer, Integer> c : SoundWalkHolesTest.clicks(x, rate).entrySet()) l.put(c.getKey(), ms[c.getValue()]);
            }
            return l;
        }
    }

    /** Where the player's clock stands at each click, ms, by the second whose pitch it has. */
    static TreeMap<Integer, Double> played(SoundWalkRig w, FaditorProject p, long lengthMs) throws Exception {
        List<Tail> tails = new ArrayList<>();
        sink = null;
        MasterPlaybackEngine.debugTail = () -> {
            Tail t = new Tail();
            synchronized (tails) { tails.add(t); }
            return t;
        };
        try {
            w.open(p);
            Object engine = SoundWalkRig.get(SoundWalkRig.get(w.a, "playerManager"), "gaplessEngine");
            Object player = ((MasterPlaybackEngine) engine).getPlayer(), s = null;
            for (Object r : (Object[]) SoundWalkRig.get(player, "renderers")) if (r instanceof androidx.media3.exoplayer.audio.MediaCodecAudioRenderer) s = SoundWalkRig.get(r, "audioSink");
            while (s instanceof androidx.media3.exoplayer.audio.ForwardingAudioSink) s = SoundWalkRig.get(s, "sink");
            if (s == null) throw new AssertionError("the player's sink was not found");
            sink = s;
            // what was made ready before is thrown away and comes again, now with its clock
            w.goTo(2);
            Emu.sleep(1000);
            w.goTo(0);
            Emu.sleep(2000);
            SoundWalkRig.ui(() -> w.a.findViewById(R.id.btn_play_pause).performClick());
            long end = SystemClock.uptimeMillis() + lengthMs * 3 + 60_000;
            while (SystemClock.uptimeMillis() < end && SoundWalkRig.ui(() -> w.strip().getPlayheadPositionMs()) < lengthMs - 300) SystemClock.sleep(200);
            long got = SoundWalkRig.ui(() -> w.strip().getPlayheadPositionMs());
            w.check(got >= lengthMs - 300, "played to " + got + " of " + lengthMs + " ms");
        } finally {
            MasterPlaybackEngine.debugTail = null;
            sink = null;
        }
        TreeMap<Integer, Double> came = new TreeMap<>();
        for (Tail t : tails) {
            w.check(t.lost == 0, "the player's clock could be read");
            TreeMap<Integer, Double> l = t.clicks();
            w.say("INFO  the player gave " + t.sound.size() + " pieces at " + t.rate + "; clicks by its clock, ms: " + l);
            if (l.size() > came.size()) came = l;
        }
        SoundWalkRig.ui(() -> { w.a.finish(); return null; });
        Emu.sleep(1500);
        return came;
    }
}