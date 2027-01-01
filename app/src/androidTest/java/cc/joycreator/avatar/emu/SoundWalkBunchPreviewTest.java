package cc.joycreator.avatar.emu;

import android.net.Uri;
import android.os.SystemClock;

import androidx.media3.common.C;
import androidx.media3.common.audio.BaseAudioProcessor;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.ui.faditor.audio.live.LaneMixer;
import com.fadcam.ui.faditor.audio.live.LiveLanesSetting;
import com.fadcam.ui.faditor.compositor.MasterPlaybackEngine;
import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.model.FaditorProject;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * STATE, STU-bunchcut: films whose recorder stamped their sound in bunches (before 2026-12-24: screen 8 pieces, cameras 32), cut at 40
 * places and played in the editor. Where does the playhead stand when a click comes out, against where it belongs? It measures only:
 * the film without bunches is the one that has to be right.
 */
@RunWith(AndroidJUnit4.class)
public final class SoundWalkBunchPreviewTest {
    private static final int PLACES = 40, LONG = 1200;
    private static final int RATE = SoundWalkHolesTest.RATE;

    private static final class Click {
        final int second;
        final double ms;
        Click(int second, double ms) { this.second = second; this.ms = ms; }
    }

    /** The player's sink, whose clock the picture and the playhead follow. */
    private static volatile Object sink;

    /** What the film's player gives to the phone, each buffer with the player's own clock at its first sample. */
    private static final class Tail extends BaseAudioProcessor {
        final List<short[]> sound = new ArrayList<>();
        final List<Double> clock = new ArrayList<>();
        int rate = RATE, sides = 1, lost;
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

        @Override protected void onFlush() { synchronized (this) { sound.clear(); clock.clear(); } }

        synchronized List<Click> clicks() {
            int n = 0;
            for (short[] s : sound) n += s.length;
            double[] x = new double[n];
            double[] ms = new double[n];
            int at = 0;
            for (int k = 0; k < sound.size(); k++) for (int i = 0; i < sound.get(k).length; i++, at++) {
                x[at] = sound.get(k)[i] / 32768.0;
                ms[at] = clock.get(k) + i * 1000.0 / rate;
            }
            List<Click> l = new ArrayList<>();
            for (int[] c : SoundWalkHolesTest.every(x, rate)) l.add(new Click(c[0], ms[c[1]]));
            return l;
        }
    }

    /** The places, not in their order: so no two clips near each other have the same click. */
    private static long place(int i) { return 600 + (i * 7 % PLACES) * 441L; }

    private static long[][] cuts() {
        long[][] l = new long[PLACES][];
        for (int i = 0; i < PLACES; i++) l[i] = new long[]{place(i), place(i) + LONG};
        return l;
    }

    /** Where the clicks belong in a film of these parts. */
    private static List<Click> belong(long[][] parts) {
        List<Click> l = new ArrayList<>();
        long at = 0;
        for (long[] p : parts) {
            for (int s = 1; s < SoundWalkHolesTest.SECONDS; s++) if (s * 1000L >= p[0] + 30 && s * 1000L <= p[1] - 50) l.add(new Click(s, at + s * 1000L - p[0]));
            at += p[1] - p[0];
        }
        return l;
    }

    /** How far each click came from its place, ms; NaN when it did not come. */
    private static double[] off(List<Click> belong, List<Click> came, double zero) {
        double[] off = new double[belong.size()];
        for (int i = 0; i < off.length; i++) {
            off[i] = Double.NaN;
            for (Click c : came) {
                double d = c.ms - zero - belong.get(i).ms;
                if (c.second == belong.get(i).second && Math.abs(d) < 2500 && !(Math.abs(d) >= Math.abs(off[i]))) off[i] = d;
            }
        }
        return off;
    }

    private static double middle(double[] off) {
        double[] x = Arrays.stream(off).filter(d -> !Double.isNaN(d)).sorted().toArray();
        return x.length == 0 ? Double.NaN : x[x.length / 2];
    }

    private static void told(SoundWalkRig w, String who, double[] off, boolean asked) {
        double most = 0, sum = 0;
        int came = 0, over = 0;
        StringBuilder each = new StringBuilder();
        for (double d : off) {
            each.append(Double.isNaN(d) ? " -" : String.format(Locale.US, " %+.0f", d));
            if (Double.isNaN(d)) continue;
            came++;
            sum += Math.abs(d);
            if (Math.abs(d) > 45) over++;
            if (Math.abs(d) > Math.abs(most)) most = d;
        }
        String s = String.format(Locale.US, "%s: %d of %d clicks; most %+.0f ms, %.0f on average, over 45 ms at %d", who, came, off.length, most, came == 0 ? 0 : sum / came, over);
        if (asked) w.check(came == off.length && Math.abs(most) <= SoundWalkHolesTest.MAY + 10, s);
        else w.say("MEASURED  " + s);
        w.say("INFO  " + who + ", each, ms:" + each);
    }

    private static void playTo(SoundWalkRig w, long ms) throws Exception {
        SoundWalkRig.ui(() -> w.a.findViewById(R.id.btn_play_pause).performClick());
        long end = SystemClock.uptimeMillis() + ms * 3 + 60_000;
        while (SystemClock.uptimeMillis() < end && SoundWalkRig.ui(() -> w.strip().getPlayheadPositionMs()) < ms - 300) SystemClock.sleep(200);
        long got = SoundWalkRig.ui(() -> w.strip().getPlayheadPositionMs());
        w.check(got >= ms - 300, "played to " + got + " of " + ms + " ms");
    }

    private static List<SoundWalkHolesTest.Made> films(SoundWalkRig w) throws Exception { return SoundWalkHolesTest.bunches(w, 1, 8, 32); }

    private static List<Click> played(SoundWalkRig w, SoundWalkHolesTest.Made m, long[][] parts) throws Exception {
        List<Tail> tails = new ArrayList<>();
        sink = null;
        MasterPlaybackEngine.debugTail = () -> {
            Tail t = new Tail();
            synchronized (tails) { tails.add(t); }
            return t;
        };
        long all = 0;
        for (long[] p : parts) all += p[1] - p[0];
        try {
            w.open(SoundWalkHolesTest.project(w, m, 1f, parts));
            Object engine = SoundWalkRig.get(SoundWalkRig.get(w.a, "playerManager"), "gaplessEngine");
            Object player = ((MasterPlaybackEngine) engine).getPlayer();
            Object s = null;
            for (Object r : (Object[]) SoundWalkRig.get(player, "renderers")) if (r instanceof androidx.media3.exoplayer.audio.MediaCodecAudioRenderer) s = SoundWalkRig.get(r, "audioSink");
            while (s instanceof androidx.media3.exoplayer.audio.ForwardingAudioSink) s = SoundWalkRig.get(s, "sink");
            if (s == null) throw new AssertionError("the player's sink was not found");
            sink = s;
            // what was made ready before is thrown away and comes again, now with its clock
            w.goTo(2);
            Emu.sleep(1000);
            w.goTo(0);
            Emu.sleep(2000);
            playTo(w, all);
        } finally {
            MasterPlaybackEngine.debugTail = null;
            sink = null;
        }
        List<Click> came = new ArrayList<>();
        for (Tail t : tails) {
            w.check(t.lost == 0, "the player's clock could be read");
            List<Click> l = t.clicks();
            if (l.size() > came.size()) came = l;
        }
        SoundWalkRig.ui(() -> { w.a.finish(); return null; });
        Emu.sleep(1500);
        return came;
    }

    /** The film's own player. */
    @Test public void film() throws Exception {
        SoundWalkRig w = new SoundWalkRig("bunch-preview");
        w.step("the film's own player", () -> {
            List<SoundWalkHolesTest.Made> all = films(w);
            long end = SoundWalkHolesTest.SECONDS * 1000;
            for (long[][] parts : new long[][][]{cuts(), {{0, 10_000}, {10_000, end}}}) {
                String how = parts.length == PLACES ? "cut at 40 places" : "played through";
                List<Click> belong = belong(parts);
                double zero = Double.NaN;
                for (SoundWalkHolesTest.Made m : all) {
                    List<Click> came = played(w, m, parts);
                    boolean first = Double.isNaN(zero);
                    if (first) {
                        // the player counts from a number of its own, the same for every film of these parts
                        double near = came.isEmpty() ? 0 : came.get(0).ms - belong.get(0).ms;
                        zero = near + middle(off(belong, came, near));
                        w.say("INFO  the player's clock begins at " + zero + " ms");
                    }
                    told(w, "preview, " + m.name + ", " + how, off(belong, came, zero), first);
                }
            }
        });
        w.end();
    }

    /** The same pieces as sounds of their own, in the one mix of the lanes. */
    @Test public void lanes() throws Exception {
        SoundWalkRig w = new SoundWalkRig("bunch-lanes");
        String mode = LiveLanesSetting.mode(w.app);
        LiveLanesSetting.setMode(w.app, "on");
        try {
            w.step("the sound lanes", () -> {
                List<SoundWalkHolesTest.Made> all = films(w);
                long end = SoundWalkHolesTest.SECONDS * 1000;
                long[][] cuts = cuts();
                for (SoundWalkHolesTest.Made m : all) {
                    FaditorProject p = SoundWalkHolesTest.project(w, all.get(0), 1f, new long[][]{{0, end}, {0, end}, {0, end}});
                    for (int i = 0; i < 3; i++) p.getTimeline().getClip(i).setAudioMuted(true);
                    for (int i = 0; i < PLACES; i++) {
                        AudioClip a = new AudioClip(Uri.fromFile(m.file), end);
                        a.setOutPointMs(cuts[i][1]);
                        a.setInPointMs(cuts[i][0]);
                        a.setLabel("piece " + i);
                        a.setLayerId("voice");
                        a.setOffsetMs(i * (long) LONG);
                        p.getTimeline().addAudioClip(a, false);
                    }
                    double[] x = new double[(PLACES * LONG / 1000 + 2) * LaneMixer.RATE];
                    w.open(p);
                    LaneMixer.debugTap = (from, stereo, frames) -> {
                        for (int i = 0; i < frames; i++) if (from + i >= 0 && from + i < x.length) x[(int) from + i] = stereo[i * 2];
                    };
                    try {
                        playTo(w, PLACES * (long) LONG);
                    } finally {
                        LaneMixer.debugTap = null;
                    }
                    List<Click> came = new ArrayList<>();
                    for (int[] c : SoundWalkHolesTest.every(x, LaneMixer.RATE)) came.add(new Click(c[0], c[1] * 1000.0 / LaneMixer.RATE));
                    told(w, "lanes, " + m.name + ", cut at 40 places", off(belong(cuts), came, 0), m == all.get(0));
                    SoundWalkRig.ui(() -> { w.a.finish(); return null; });
                    Emu.sleep(1500);
                }
            });
        } finally {
            LaneMixer.debugTap = null;
            LiveLanesSetting.setMode(w.app, mode);
        }
        w.end();
    }
}
