package cc.joycreator.avatar.emu;

import android.media.MediaCodec;
import android.media.MediaFormat;
import android.media.MediaMuxer;
import android.net.Uri;

import androidx.annotation.NonNull;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.model.BandedWaveformData;
import com.fadcam.ui.faditor.model.WaveformData;
import com.fadcam.ui.faditor.waveform.BandWaveformExtractor;
import com.fadcam.ui.faditor.waveform.PcmSidecar;
import com.fadcam.ui.faditor.waveform.WaveformExtractor;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.IntToDoubleFunction;

/**
 * STATE: a film whose recorder lost blocks of its sound (STU-holesread): is a loud moment where the film has it in the wave, in the
 * tape and in the sound of scrubbing? 200 s of real AAC through Android's own decoder, a click each second, with 171 ms missing
 * every 2 s, against the same sound with nothing missing.
 */
@RunWith(AndroidJUnit4.class)
public final class SoundReadHolesTest {
    private static final int PIECES = 200 * SoundWalkHolesTest.RATE / SoundWalkHolesTest.PIECE;

    private static Uri film(SoundWalkRig w, String name, MediaFormat f, List<byte[]> pieces, boolean holes) throws Exception {
        File file = new File(w.app.getFilesDir(), "TEST_read_" + name + "_" + System.currentTimeMillis() + ".mp4");      // nothing kept of it from before
        MediaMuxer mux = new MediaMuxer(file.getPath(), MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
        int track = mux.addTrack(f);
        mux.start();
        MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
        for (int k = 0; k < PIECES; k++) {
            double s = (k - k % 8) * (double) SoundWalkHolesTest.PIECE / SoundWalkHolesTest.RATE % 2;
            if (holes && s >= 0.3 && s < 0.47) continue;
            byte[] a = pieces.get(k % pieces.size());
            info.set(0, a.length, k * (long) SoundWalkHolesTest.PIECE * 1_000_000L / SoundWalkHolesTest.RATE, MediaCodec.BUFFER_FLAG_KEY_FRAME);
            mux.writeSampleData(track, ByteBuffer.wrap(a), info);
        }
        mux.stop();
        mux.release();
        file.deleteOnExit();
        return Uri.fromFile(file);
    }

    /** When each loud moment begins, ms. */
    private static List<Double> loud(int n, IntToDoubleFunction level, IntToDoubleFunction ms) {
        double most = 0;
        for (int i = 0; i < n; i++) most = Math.max(most, level.applyAsDouble(i));
        List<Double> at = new ArrayList<>();
        double last = -1000;
        for (int i = 0; i < n; i++) {
            if (level.applyAsDouble(i) < most * 0.4) continue;
            double t = ms.applyAsDouble(i);
            if (t - last > 300) at.add(t);
            last = t;
        }
        return at;
    }

    private static void same(SoundWalkRig w, String what, List<Double> with, List<Double> without) {
        double worst = 0, end = 0;
        int n = Math.min(with.size(), without.size());
        for (int i = 0; i < n; i++) {
            end = with.get(i) - without.get(i);
            if (Math.abs(end) > Math.abs(worst)) worst = end;
        }
        w.check(n > 20 && with.size() == without.size() && Math.abs(worst) <= 20, String.format(Locale.US, "%s: %d loud moments of %d, off by at most %+.0f ms, the last by %+.0f",
                what, with.size(), without.size(), worst, end));
    }

    private static List<Double> wave(WaveformData d) { return loud(d.bucketCount(), i -> d.amplitudes[i], i -> d.startOffsetMs + i * d.bucketMs); }

    private static List<Double> tape(BandedWaveformData d) {
        return loud(d.frameCount(), i -> {
            double all = 0;
            for (int b = BandedWaveformData.BAND_VOICE; b < BandedWaveformData.BAND_COUNT; b++) if (d.band(b) != null) all += d.band(b)[i];
            return all;
        }, i -> d.startOffsetMs + i * 1000.0 / d.envRate);
    }

    private static List<Double> scrub(SoundWalkRig w, Uri u) throws Exception {
        CountDownLatch done = new CountDownLatch(1);
        String[] bad = new String[1];
        PcmSidecar.bakeAsync(w.app, u, new PcmSidecar.BakeCallback() {
            @Override public void onBaked(@NonNull File f) { done.countDown(); }
            @Override public void onFailed(@NonNull String why) { bad[0] = why; done.countDown(); }
        });
        if (!done.await(180, TimeUnit.SECONDS) || bad[0] != null) throw new AssertionError("the sound of scrubbing: " + bad[0]);
        PcmSidecar.Handle h = PcmSidecar.open(w.app, u);
        return loud(h.count(), i -> Math.abs(h.at(i)), i -> i * 1000.0 / PcmSidecar.RATE);
    }

    @Test public void read() throws Exception {
        SoundWalkRig w = new SoundWalkRig("holes-read");
        List<byte[]> pieces = new ArrayList<>();
        MediaFormat f = SoundWalkHolesTest.sound(pieces);
        Uri whole = film(w, "whole", f, pieces, false), holed = film(w, "holed", f, pieces, true);
        w.step("the wave", () -> {
            WaveformExtractor x = new WaveformExtractor(w.app);
            same(w, "the wave", wave(x.extractCached(holed, 1)), wave(x.extractCached(whole, 1)));
            same(w, "the wave, kept", wave(x.extractCached(holed, 1)), wave(x.extractCached(whole, 1)));
            same(w, "the wave, 90 to 150 s", wave(x.extractCachedSpan(holed, 1, 90_500, 150_000)), wave(x.extractCachedSpan(whole, 1, 90_500, 150_000)));
            x.shutdown();
        });
        w.step("the tape", () -> {
            BandWaveformExtractor x = new BandWaveformExtractor(w.app);
            int l = BandWaveformExtractor.DEFAULT_LOW, p = BandWaveformExtractor.DEFAULT_PRES, h = BandWaveformExtractor.DEFAULT_HIGH;
            same(w, "the tape, read in parts", tape(x.extract(holed, 0, 200_000, l, p, h, true, null)), tape(x.extract(whole, 0, 200_000, l, p, h, true, null)));
            same(w, "the tape, 90 to 130 s", tape(x.extract(holed, 90_500, 130_000, l, p, h, true, null)), tape(x.extract(whole, 90_500, 130_000, l, p, h, true, null)));
            x.shutdown();
        });
        w.step("the sound of scrubbing", () -> same(w, "the sound of scrubbing", scrub(w, holed), scrub(w, whole)));
        w.end();
    }
}
