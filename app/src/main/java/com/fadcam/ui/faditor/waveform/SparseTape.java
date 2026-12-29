package com.fadcam.ui.faditor.waveform;

import android.content.Context;
import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.net.Uri;

import androidx.annotation.NonNull;

import com.fadcam.FLog;
import com.fadcam.ui.faditor.model.BandedWaveformData;

import java.nio.ByteBuffer;

import cc.joycreator.film.PieceWindow;

/**
 * The four-band sound wave of a long film from a few hundred short listens spread over it (PLAY-g4). The full reading
 * ({@link BandWaveformExtractor}) of an hour takes every core for a minute while the film plays; this takes one, for a
 * few seconds, whatever the length. One frame of the result is one listen: draw it over its own {@link #lengthMs}.
 */
public final class SparseTape {

    private static final int LISTENS = 480;
    /** Each listen: the filters settle first, then this much is measured. */
    private static final int SETTLE_MS = 30, HEAR_MS = 60;
    /** A decoder let in halfway comes in from silence over its first two blocks (AAC: 1024 each). */
    private static final int START = 2048;
    /** Frames a second of the result (its time is the bar's, not the film's). */
    private static final float RATE = 25f;

    /** Nearer than this, the next listen is reached by reading on: a jump in the file costs more. */
    private static final long NEAR_US = 2_000_000L;

    private SparseTape() {}

    /** The time the result is drawn over. */
    public static long lengthMs(@NonNull BandedWaveformData d) { return Math.round(d.frameCount() * 1000.0 / RATE); }

    /** Reads {@code lengthMs} of the film from {@code fromMs}; call off the main thread. An interrupt stops it. */
    @NonNull
    public static BandedWaveformData read(@NonNull Context context, @NonNull Uri uri, long fromMs, long lengthMs,
                                           @NonNull TapeWaveformStyle st) throws Exception {
        long t0 = System.nanoTime();
        MediaExtractor x = new MediaExtractor();
        MediaCodec codec = null;
        Uri from = BandWaveformExtractor.resolveDecodeUri(context, uri);
        // Android reads a recording in pieces from its start only; this lets it in at any piece
        try (PieceWindow pieces = PieceWindow.of(context, from)) {
            x.setDataSource(context, from, null);
            MediaFormat fmt = pick(x);
            long fromUs = fromMs * 1000, lengthUs = lengthMs * 1000;
            DecodedSound sound = new DecodedSound(fmt);
            codec = MediaCodec.createDecoderByType(fmt.getString(MediaFormat.KEY_MIME));
            codec.configure(fmt, null, null, 0);
            codec.start();

            float[][] rms = new float[BandedWaveformData.BAND_COUNT][];
            for (int b = 0; b < rms.length; b++) if (b != 2 || st.presenceOn) rms[b] = new float[LISTENS];
            boolean walk = false;
            for (int i = 0; i < LISTENS; i++) {
                if (Thread.currentThread().isInterrupted()) throw new InterruptedException();
                long want = fromUs + lengthUs * i / LISTENS;
                long now = x.getSampleTime();
                boolean near = x.getSampleTrackIndex() >= 0 && now <= want && want - now <= NEAR_US;
                if (near) {
                    // read on, below
                } else if (pieces != null) {
                    x.release();
                    x = new MediaExtractor();
                    x.setDataSource(pieces.at(want));
                    pick(x);
                } else if (want > 0 && !walk) {
                    x.seekTo(want, MediaExtractor.SEEK_TO_PREVIOUS_SYNC);
                    walk = x.getSampleTrackIndex() >= 0 && x.getSampleTime() < want - 5_000_000L;   // no index: it goes back to its start
                }
                while (x.getSampleTrackIndex() >= 0 && x.getSampleTime() < want - 25_000 && x.advance()) { }   // no decoding on the way
                if (x.getSampleTrackIndex() < 0) { if (pieces != null) continue; break; }
                codec.flush();
                listen(x, codec, sound, st, rms, i);
            }
            FLog.d("SparseTape", LISTENS + " listens over " + lengthUs / 1_000_000 + " s took " + (System.nanoTime() - t0) / 1_000_000 + " ms");
            return new BandedWaveformData(rms, RATE, Math.round(LISTENS * 1000.0 / RATE), 0,
                    new int[]{st.lowHz, st.presHz, st.highHz}, st.presenceOn);
        } finally {
            if (codec != null) {
                try { codec.stop(); } catch (Exception ignored) { }
                try { codec.release(); } catch (Exception ignored) { }
            }
            try { x.release(); } catch (Exception ignored) { }
        }
    }

    /** Chooses the sound. */
    private static MediaFormat pick(MediaExtractor x) {
        for (int i = 0; i < x.getTrackCount(); i++) {
            MediaFormat f = x.getTrackFormat(i);
            String m = f.getString(MediaFormat.KEY_MIME);
            if (m == null || !m.startsWith("audio/")) continue;
            x.selectTrack(i);
            return f;
        }
        throw new IllegalStateException("no audio track");
    }

    /** (A time below 0 is not the end: a film may start with sound that is not to be heard.) */
    private static void listen(MediaExtractor x, MediaCodec codec, DecodedSound sound, TapeWaveformStyle st, float[][] rms, int at) {
        Biquad[][] chains = null;
        double[] sum = new double[rms.length];
        int heard = 0, passed = 0, idle = 0;
        boolean fed = false;
        // no more than this listen needs: the next one starts close by
        long until = x.getSampleTime() + START * 1_000_000L / Math.max(8000, sound.rate) + (HEAR_MS + 40) * 1000L;
        MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
        while (idle < 60) {
            // all it takes at once, so that no waiting stands between one block and the next
            for (boolean more = idle > 8; !fed && (more || x.getSampleTime() < until); more = false) {
                int in = codec.dequeueInputBuffer(0);
                if (in < 0) break;
                ByteBuffer b = codec.getInputBuffer(in);
                int n = b == null ? -1 : x.readSampleData(b, 0);
                if (n < 0) { codec.queueInputBuffer(in, 0, 0, 0, 0); fed = true; }
                else { codec.queueInputBuffer(in, 0, n, x.getSampleTime(), 0); x.advance(); }
            }
            int out = codec.dequeueOutputBuffer(info, 5000);
            if (out == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) { sound.changed(codec.getOutputFormat()); chains = null; continue; }
            if (out < 0) { idle += fed ? 10 : 1; continue; }
            idle = 0;
            ByteBuffer b = codec.getOutputBuffer(out);
            int settle = Math.max(START, sound.rate * SETTLE_MS / 1000), enough = sound.rate * HEAR_MS / 1000;
            if (b != null && info.size > 0) {
                if (chains == null) {
                    chains = new Biquad[rms.length][];
                    for (int k = 0; k < rms.length; k++)
                        if (rms[k] != null) chains[k] = Biquad.bandChain(k, sound.rate, st.lowHz, st.presHz, st.highHz, st.midTopHz());
                }
                int ch = sound.channels, frames = sound.read(b, info) / ch, p = 0;
                float each = 1f / (ch * 32768f);
                for (int i = 0; i < frames && heard < enough; i++) {
                    float s = 0f;
                    for (int c = 0; c < ch; c++) s += sound.pcm[p++];
                    boolean count = ++passed > settle;
                    if (count) heard++;
                    for (int k = 0; k < rms.length; k++) {
                        if (chains[k] == null) continue;
                        float v = Biquad.processChain(chains[k], s * each);
                        if (count) sum[k] += (double) v * v;
                    }
                }
            }
            codec.releaseOutputBuffer(out, false);
            if (heard >= enough) break;
        }
        if (heard == 0) return;
        for (int k = 0; k < rms.length; k++) if (rms[k] != null) rms[k][at] = (float) Math.sqrt(sum[k] / heard);
    }
}
