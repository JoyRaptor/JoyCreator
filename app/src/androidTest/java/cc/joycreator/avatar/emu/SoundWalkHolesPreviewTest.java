package cc.joycreator.avatar.emu;

import android.os.SystemClock;

import androidx.media3.common.C;
import androidx.media3.common.audio.BaseAudioProcessor;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.ui.faditor.compositor.MasterPlaybackEngine;
import com.fadcam.ui.faditor.model.Clip;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.TreeMap;
import java.util.concurrent.CopyOnWriteArrayList;

/** STATE: the films of {@link SoundWalkHolesTest} played in the editor. Its own class: one may take a quarter of an hour on the emulator. */
@RunWith(AndroidJUnit4.class)
public final class SoundWalkHolesPreviewTest {
    /** What the film's own player gives to the phone; a part begins wherever the player sets its clock anew. */
    private static final class Tail extends BaseAudioProcessor {
        final List<ByteArrayOutputStream> parts = new ArrayList<>();
        int rate = SoundWalkHolesTest.RATE, sides = 1;

        @Override protected AudioFormat onConfigure(AudioFormat in) {
            rate = in.sampleRate;
            sides = in.channelCount;
            return in.encoding == C.ENCODING_PCM_16BIT ? in : AudioFormat.NOT_SET;
        }

        @Override public void queueInput(ByteBuffer in) {
            byte[] x = new byte[in.remaining()];
            if (x.length == 0) return;
            in.get(x);
            replaceOutputBuffer(x.length).put(x).flip();
            synchronized (this) {
                if (parts.isEmpty()) parts.add(new ByteArrayOutputStream());
                parts.get(parts.size() - 1).write(x, 0, x.length);
            }
        }

        @Override protected void onFlush() { synchronized (this) { parts.add(new ByteArrayOutputStream()); } }

        synchronized List<double[]> heard() {
            List<double[]> l = new ArrayList<>();
            for (ByteArrayOutputStream p : parts) {
                java.nio.ShortBuffer b = ByteBuffer.wrap(p.toByteArray()).order(ByteOrder.nativeOrder()).asShortBuffer();
                double[] x = new double[b.remaining() / sides];
                for (int i = 0; i < x.length; i++) x[i] = b.get(i * sides) / 32768.0;
                l.add(x);
            }
            return l;
        }
    }

    /**
     * STU-exportholes, the preview beside it: where the playhead stands when a click comes out. The player's clock counts the sound
     * it gave, from the time of the piece a part began with; it begins a new part when the pieces' own times are more than 0.2 s away.
     * So: the click's place in its part, and the time of the part's first piece, both from what was really played.
     */
    @Test public void preview() throws Exception {
        SoundWalkRig w = new SoundWalkRig("holes-preview");
        w.step("played from the start", () -> {
            List<SoundWalkHolesTest.Made> all = SoundWalkHolesTest.films(w);
            double[] whole = new SoundWalkRig.Film(all.get(0).file, false).left;
            TreeMap<Integer, Integer> inFile = SoundWalkHolesTest.clicks(whole, SoundWalkHolesTest.RATE);
            w.check(inFile.size() == SoundWalkHolesTest.SECONDS - 1, "the whole sound has every click: " + inFile.size());
            for (SoundWalkHolesTest.Made m : all) {
                List<Tail> tails = new CopyOnWriteArrayList<>();
                MasterPlaybackEngine.debugTail = () -> {
                    Tail t = new Tail();
                    tails.add(t);
                    return t;
                };
                try {
                    // split at 10 s, nothing taken out: a film of one clip plays in another player, which has no place to listen at
                    w.open(SoundWalkHolesTest.project(w, m, 1f, new long[][]{{0, 10_000}, {10_000, SoundWalkHolesTest.SECONDS * 1000}}));
                    SoundWalkRig.ui(() -> w.a.findViewById(R.id.btn_play_pause).performClick());
                    long end = SystemClock.uptimeMillis() + 90_000;
                    while (SystemClock.uptimeMillis() < end && SoundWalkRig.ui(() -> w.strip().getPlayheadPositionMs()) < SoundWalkHolesTest.SECONDS * 1000 - 400) SystemClock.sleep(200);
                    long got = SoundWalkRig.ui(() -> w.strip().getPlayheadPositionMs());
                    w.check(got >= SoundWalkHolesTest.SECONDS * 1000 - 400, "preview, " + m.name + ": played to " + got + " ms");
                } finally {
                    MasterPlaybackEngine.debugTail = null;
                }
                TreeMap<Integer, Double> off = new TreeMap<>();
                int began = 0;
                for (Tail t : tails) for (double[] x : t.heard()) {
                    TreeMap<Integer, Integer> at = SoundWalkHolesTest.clicks(x, t.rate);
                    if (!at.isEmpty()) began++;
                    for (int s : at.keySet()) {
                        if (!inFile.containsKey(s)) continue;
                        int piece = inFile.get(s) / SoundWalkHolesTest.PIECE, here = m.piece.indexOf(piece);
                        int first = here - (int) Math.round((at.get(s) - inFile.get(s) % SoundWalkHolesTest.PIECE) / (double) SoundWalkHolesTest.PIECE);
                        if (here < 0 || first < 0) { w.say("INFO  " + m.name + ": the click of " + s + " s cannot be placed"); continue; }
                        double playhead = m.us.get(first) / 1000.0 + at.get(s) * 1000.0 / t.rate, right = piece * 1000.0 * SoundWalkHolesTest.PIECE / SoundWalkHolesTest.RATE + inFile.get(s) % SoundWalkHolesTest.PIECE * 1000.0 / SoundWalkHolesTest.RATE;
                        off.put(s, playhead - right);
                    }
                }
                // The player lets its clock run up to 0.2 s off before it sets it anew.
                SoundWalkHolesTest.told(w, "preview, " + m.name + " (the player set its clock " + began + " times)", off, SoundWalkHolesTest.SECONDS - 1, 200 + SoundWalkHolesTest.MAY);
                StringBuilder each = new StringBuilder();
                for (int s : off.keySet()) each.append(String.format(Locale.US, " %d:%+.0f", s, off.get(s)));
                w.say("INFO  preview, " + m.name + ", each click, s:ms" + each);
                SoundWalkRig.ui(() -> { w.a.finish(); return null; });
                Emu.sleep(1500);
            }
        });
        w.end();
    }
}
