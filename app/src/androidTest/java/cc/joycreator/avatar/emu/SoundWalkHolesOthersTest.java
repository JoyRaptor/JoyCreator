package cc.joycreator.avatar.emu;

import android.media.MediaCodec;
import android.media.MediaFormat;
import android.media.MediaMuxer;
import android.net.Uri;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.TreeMap;

/** STATE: the other ways the sound of the films of {@link SoundWalkHolesTest} comes into an export, and how long a long film's index takes. */
@RunWith(AndroidJUnit4.class)
public final class SoundWalkHolesOthersTest {
    private static com.fadcam.ui.faditor.model.AudioClip lane(SoundWalkHolesTest.Made m, long at, long in, long out) {
        com.fadcam.ui.faditor.model.AudioClip a = new com.fadcam.ui.faditor.model.AudioClip(Uri.fromFile(m.file), SoundWalkHolesTest.SECONDS * 1000);
        a.setOutPointMs(out);
        a.setInPointMs(in);
        a.setLabel("taken out");
        a.setLayerId("voice");
        a.setOffsetMs(at);
        return a;
    }

    /** STU-exportholes: the other ways such a film's sound comes into an export. */
    @Test public void others() throws Exception {
        SoundWalkRig w = new SoundWalkRig("holes-others");
        w.step("every other way", () -> {
            List<SoundWalkHolesTest.Made> all = SoundWalkHolesTest.films(w).subList(0, 3);
            long end = SoundWalkHolesTest.SECONDS * 1000;
            long[][] whole = {{0, end}};
            SoundWalkHolesTest.beside(w, "sound taken out, its film muted", all, 19, false, m -> {
                FaditorProject p = SoundWalkHolesTest.project(w, m, 1f, whole);
                p.getTimeline().getClip(0).setAudioMuted(true);
                p.getTimeline().addAudioClip(lane(m, 0, 0, end), false);
                return p;
            });
            SoundWalkHolesTest.beside(w, "sound taken out, over its film, both heard", all, 19, false, m -> {
                FaditorProject p = SoundWalkHolesTest.project(w, m, 1f, whole);
                p.getTimeline().addAudioClip(lane(m, 0, 0, end), false);
                return p;
            });
            SoundWalkHolesTest.beside(w, "sound taken out, laid at 3 s, a long film's pass", all, 16, true, m -> {
                FaditorProject p = SoundWalkHolesTest.project(w, m, 1f, whole);
                p.getTimeline().getClip(0).setAudioMuted(true);
                p.getTimeline().addAudioClip(lane(m, 3000, 0, 17_000), false);
                return p;
            });
            SoundWalkHolesTest.beside(w, "a small film over a still one", all, 19, false, m -> {
                FaditorProject p = SoundWalkHolesTest.project(w, all.get(0), 1f, whole);
                p.getTimeline().getClip(0).setAudioMuted(true);
                Clip o = new Clip(Uri.fromFile(m.file), end);
                o.setOutPointMs(end);
                o.setLayerId("video");
                o.setOverlayStartMs(0);
                o.setOverlayAudioEnabled(true);
                o.setAudioMuted(false);
                p.getTimeline().addOverlayClip(o);
                return p;
            });
            SoundWalkHolesTest.beside(w, "four clips of one film", all, 17, false, m -> SoundWalkHolesTest.project(w, m, 1f, new long[][]{{10_500, 15_500}, {0, 4300}, {4300, 9500}, {16_500, end}}));
            // the large hole is 7.17 to 7.68 s: the first clip begins in it, and the second in the last small one
            SoundWalkHolesTest.beside(w, "clips that begin in a hole", all, 12, false, m -> SoundWalkHolesTest.project(w, m, 1f, new long[][]{{7400, 14_350}, {14_400, end}}));
            SoundWalkHolesTest.beside(w, "a blend of two clips", all, 18, false, m -> {
                FaditorProject p = SoundWalkHolesTest.project(w, m, 1f, new long[][]{{0, 9500}, {10_500, end}});
                p.getTimeline().addTransition(new com.fadcam.ui.faditor.model.Transition(com.fadcam.ui.faditor.model.Transition.Type.CROSS_DISSOLVE, 400, 0));
                return p;
            });
            SoundWalkHolesTest.beside(w, "an effect on it", all, 19, false, m -> {
                FaditorProject p = SoundWalkHolesTest.project(w, m, 1f, whole);
                p.getTimeline().getClip(0).getOrCreateAudioFx().add("echo");
                return p;
            });
        });
        w.step("reading the index of a film of 54 minutes", () -> {
            List<byte[]> pieces = new ArrayList<>();
            MediaFormat f = SoundWalkHolesTest.sound(pieces);
            File file = new File(w.app.getFilesDir(), "TEST_holes_long.mp4");
            MediaMuxer mux = new MediaMuxer(file.getPath(), MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
            int track = mux.addTrack(f);
            mux.start();
            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            int n = 0, lost = 0;
            for (int k = 0; k < 54 * 60 * SoundWalkHolesTest.RATE / SoundWalkHolesTest.PIECE; k++) {
                if ((k - k % 8) * (double) SoundWalkHolesTest.PIECE / SoundWalkHolesTest.RATE % 29 >= 7.3 && (k - k % 8) * (double) SoundWalkHolesTest.PIECE / SoundWalkHolesTest.RATE % 29 < 7.47) { lost++; continue; }
                byte[] a = pieces.get(k % pieces.size());
                info.set(0, a.length, k * (long) SoundWalkHolesTest.PIECE * 1_000_000L / SoundWalkHolesTest.RATE, MediaCodec.BUFFER_FLAG_KEY_FRAME);
                mux.writeSampleData(track, ByteBuffer.wrap(a), info);
                n++;
            }
            mux.stop();
            mux.release();
            Class<?> index = Class.forName("com.fadcam.ui.faditor.export.AacIndex");
            long t0 = System.nanoTime();
            index.getMethod("fit", android.content.Context.class, Uri.class, long.class, long.class).invoke(null, w.app, Uri.fromFile(file), 0L, 54 * 60_000L);
            long t1 = System.nanoTime();
            java.lang.reflect.Field read = index.getDeclaredField("READ");
            read.setAccessible(true);
            Object ix = ((java.util.Map<?, ?>) read.get(null)).get(Uri.fromFile(file).toString());
            java.lang.reflect.Method holes = index.getDeclaredMethod("holes");
            holes.setAccessible(true);
            Object found = holes.invoke(ix);
            long t2 = System.nanoTime();
            java.lang.reflect.Method count = found.getClass().getMethod("count"), us = found.getClass().getMethod("missingUs");
            long said = (Long) us.invoke(found) / 1000, real = Math.round(lost * 1000.0 * SoundWalkHolesTest.PIECE / SoundWalkHolesTest.RATE);
            w.check(Math.abs(said - real) < 20, String.format(Locale.US, "54 minutes, %d pieces, %d MB: the index read in %d ms, its holes found in %d ms: %d holes, %d ms of %d",
                    n, file.length() >> 20, (t1 - t0) / 1_000_000, (t2 - t1) / 1_000_000, (Integer) count.invoke(found), said, real));
            file.delete();
        });
        w.end();
    }
}
