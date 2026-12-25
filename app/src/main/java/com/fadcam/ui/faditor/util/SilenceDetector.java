package com.fadcam.ui.faditor.util;

import android.content.Context;
import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.net.Uri;

import androidx.annotation.NonNull;

import com.fadcam.FLog;
import com.fadcam.ui.faditor.audio.fx.VoiceTurns;
import com.fadcam.ui.faditor.waveform.DecodedSound;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Detects silent / dead-air spans in a clip's audio and returns the
 * "keep" ranges (the parts worth keeping) in source-time milliseconds.
 *
 * <p>Pure DSP — decodes PCM and thresholds amplitude. No ML. The editor turns
 * each keep range into a jump-cut clip, dropping the quiet gaps between them.</p>
 */
public class SilenceDetector {

    private static final String TAG = "SilenceDetector";

    /** Minimum quiet span (after padding) that we bother to cut, ms. */
    private static final long MIN_SILENCE_MS = 350;
    /** Air left on each side of a cut so speech doesn't get clipped, ms. */
    private static final long PAD_MS = 90;
    /** Drop keep ranges shorter than this (slivers), ms. */
    private static final long MIN_KEEP_MS = 120;
    /** How finely the loudness is read, ms: about one AAC frame. */
    private static final int STEP_MS = 24;
    /** A sound that ends this much before its stated end has nothing there; less is a decoder's own rounding. */
    private static final long MISSING_MS = 300;

    public interface Callback {
        /**
         * @param keepRangesMs ordered [startMs,endMs] spans to keep (source time)
         * @param gapsRemoved  number of silent gaps removed
         * @param msSaved       total duration removed, ms
         */
        void onResult(@NonNull List<long[]> keepRangesMs, int gapsRemoved, long msSaved);
        void onError(@NonNull Exception e);
    }

    private final Context context;
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    /** A part of a long recording is worth a decoder of its own from this length, ms. */
    private static final long PART_MS = 60_000;
    private static final int PARTS = 4;

    public SilenceDetector(@NonNull Context context) {
        this.context = context.getApplicationContext();
    }

    public void shutdown() {
        executor.shutdownNow();
    }

    /**
     * @param sensitivity 0..1 — higher removes more (treats louder audio as silence)
     */
    public void detect(@NonNull Uri uri, long inMs, long outMs,
                       float sensitivity, @NonNull Callback callback) {
        detect(uri, inMs, outMs, sensitivity, MIN_SILENCE_MS, PAD_MS, callback);
    }

    /** The same, for quiet spans of at least {@code minMs} once {@code padMs} of air is left on each side. */
    public void detect(@NonNull Uri uri, long inMs, long outMs, float sensitivity,
                       long minMs, long padMs, @NonNull Callback callback) {
        executor.execute(() -> {
            try {
                Result r = analyze(uri, inMs, outMs, sensitivity, minMs, padMs);
                runOnMain(() -> callback.onResult(r.keepRanges, r.gapsRemoved, r.msSaved));
            } catch (Exception e) {
                FLog.e(TAG, "Silence detection failed", e);
                runOnMain(() -> callback.onError(e));
            }
        });
    }

    public interface TurnsCallback {
        void onTurns(@NonNull List<VoiceTurns.Turn> turns);
        void onError(@NonNull Exception e);
    }

    /** The last file whose loudness was read, so other names on its words cost no second reading. */
    private Uri levelsOf;
    private float[] levels;

    /** Who talks when in the whole file, and how loud (W1-P014, F3); {@code people} = who has which part, empty without names. */
    public void turns(@NonNull Uri uri, long lengthMs, @NonNull List<VoiceTurns.Turn> people, @NonNull TurnsCallback callback) {
        executor.execute(() -> {
            try {
                if (!uri.equals(levelsOf)) {
                    levels = levels(decodeEnvelope(uri, 0, lengthMs));
                    levelsOf = uri;
                }
                List<VoiceTurns.Turn> t = VoiceTurns.listen(levels, people);
                runOnMain(() -> callback.onTurns(t));
            } catch (Exception e) {
                FLog.e(TAG, "Could not listen to who talks", e);
                runOnMain(() -> callback.onError(e));
            }
        });
    }

    /** The envelope as one loudness for each {@link VoiceTurns#STEP_MS}. */
    @NonNull
    private static float[] levels(@NonNull List<Env> envelope) {
        if (envelope.isEmpty()) return new float[0];
        int n = (int) (envelope.get(envelope.size() - 1).timeMs / VoiceTurns.STEP_MS) + 1;
        double[] sum = new double[n];
        int[] of = new int[n];
        for (Env e : envelope) {
            int i = (int) Math.max(0, Math.min(n - 1, e.timeMs / VoiceTurns.STEP_MS));
            sum[i] += e.power;
            of[i]++;
        }
        float[] out = new float[n];
        for (int i = 0; i < n; i++) out[i] = of[i] > 0 ? VoiceTurns.db(sum[i] / of[i]) : i > 0 ? out[i - 1] : VoiceTurns.db(0);
        return out;
    }

    private static class Result {
        List<long[]> keepRanges = new ArrayList<>();
        int gapsRemoved;
        long msSaved;
    }

    /** One amplitude sample at a source timestamp. */
    private static class Env {
        final long timeMs;
        final float amp; // 0..1
        final double power; // mean square, full scale 1
        Env(long t, float a, double p) { timeMs = t; amp = a; power = p; }
    }

    @NonNull
    private Result analyze(@NonNull Uri uri, long inMs, long outMs, float sensitivity,
                           long minMs, long padMs) throws Exception {
        // Map sensitivity to a linear amplitude threshold (~-36 dB … -22 dB).
        float threshold = 0.015f + Math.max(0f, Math.min(1f, sensitivity)) * (0.080f - 0.015f);

        List<Env> envelope = decodeEnvelope(uri, inMs, outMs);

        Result result = new Result();
        if (envelope.isEmpty()) {
            // Could not read audio — keep everything.
            result.keepRanges.add(new long[]{inMs, outMs});
            return result;
        }

        // Find removable silent gaps (quiet for >= MIN_SILENCE_MS after padding).
        List<long[]> removeGaps = new ArrayList<>();
        boolean inSilence = false;
        long silenceStart = 0;
        long lastTime = inMs;
        for (Env e : envelope) {
            boolean quiet = e.amp < threshold;
            if (quiet && !inSilence) {
                inSilence = true;
                silenceStart = e.timeMs;
            } else if (!quiet && inSilence) {
                inSilence = false;
                addGapIfLongEnough(removeGaps, silenceStart, e.timeMs, minMs, padMs);
            }
            lastTime = e.timeMs;
        }
        if (!inSilence && outMs - lastTime > MISSING_MS) {   // the file says it is longer than its sound: nothing is heard there
            inSilence = true;
            silenceStart = lastTime + STEP_MS;
        }
        if (inSilence) {
            addGapIfLongEnough(removeGaps, silenceStart, Math.max(lastTime, outMs), minMs, padMs);
        }

        // Build keep ranges = [inMs,outMs] minus the removable gaps.
        long cursor = inMs;
        for (long[] gap : removeGaps) {
            if (gap[0] > cursor) {
                addKeep(result.keepRanges, cursor, gap[0]);
            }
            cursor = Math.max(cursor, gap[1]);
            result.gapsRemoved++;
            result.msSaved += gap[1] - gap[0];
        }
        if (cursor < outMs) {
            addKeep(result.keepRanges, cursor, outMs);
        }

        // Nothing meaningful kept (all silence?) — fall back to whole clip.
        if (result.keepRanges.isEmpty()) {
            result.keepRanges.add(new long[]{inMs, outMs});
            result.gapsRemoved = 0;
            result.msSaved = 0;
        }
        return result;
    }

    private void addGapIfLongEnough(@NonNull List<long[]> gaps, long start, long end, long minMs, long padMs) {
        long s = start + padMs;
        long e = end - padMs;
        if (e - s >= minMs) {
            gaps.add(new long[]{s, e});
        }
    }

    private void addKeep(@NonNull List<long[]> keeps, long start, long end) {
        if (end - start >= MIN_KEEP_MS) {
            keeps.add(new long[]{start, end});
        }
    }

    /** The whole range; a long one is listened to in parts at the same time (a 20 minute talk took over a minute in one). */
    @NonNull
    private List<Env> decodeEnvelope(@NonNull Uri uri, long inMs, long outMs) throws Exception {
        int n = (int) Math.min(PARTS, (outMs - inMs) / PART_MS);
        if (n < 2 || !seeks(uri, inMs + (outMs - inMs) / 2)) return decodePart(uri, inMs, outMs + 1);
        ExecutorService pool = Executors.newFixedThreadPool(n);
        try {
            List<java.util.concurrent.Future<List<Env>>> parts = new ArrayList<>();
            for (int i = 0; i < n; i++) {
                long from = inMs + (outMs - inMs) * i / n, to = i == n - 1 ? outMs + 1 : inMs + (outMs - inMs) * (i + 1) / n;
                parts.add(pool.submit(() -> decodePart(uri, from, to)));
            }
            List<Env> all = new ArrayList<>();
            for (java.util.concurrent.Future<List<Env>> p : parts) all.addAll(p.get());
            return all;
        } catch (java.util.concurrent.ExecutionException e) {
            FLog.w(TAG, "Listening in parts failed; once more in one go", e);
            return decodePart(uri, inMs, outMs + 1);
        } finally {
            pool.shutdownNow();
        }
    }

    /** Whether the file can be read from its middle; a recording without an index starts at its beginning whatever is asked. */
    private boolean seeks(@NonNull Uri uri, long ms) {
        MediaExtractor x = new MediaExtractor();
        try {
            x.setDataSource(context, uri, null);
            for (int i = 0; i < x.getTrackCount(); i++) {
                String m = x.getTrackFormat(i).getString(MediaFormat.KEY_MIME);
                if (m == null || !m.startsWith("audio/")) continue;
                x.selectTrack(i);
                x.seekTo(ms * 1000L, MediaExtractor.SEEK_TO_PREVIOUS_SYNC);
                long got = x.getSampleTime();
                return got >= 0 && Math.abs(got / 1000 - ms) < 10_000;
            }
            return false;
        } catch (Exception e) {
            return false;
        } finally {
            x.release();
        }
    }

    /**
     * Decode the audio from {@code inMs} up to {@code endMs} into a coarse
     * amplitude envelope (one sample per decoded frame, ~20 ms resolution).
     */
    @NonNull
    private List<Env> decodePart(@NonNull Uri uri, long inMs, long endMs)
            throws Exception {
        List<Env> envelope = new ArrayList<>();
        MediaExtractor extractor = new MediaExtractor();
        MediaCodec codec = null;
        try {
            extractor.setDataSource(context, uri, null);

            int trackIndex = -1;
            MediaFormat inputFormat = null;
            for (int i = 0; i < extractor.getTrackCount(); i++) {
                MediaFormat format = extractor.getTrackFormat(i);
                String m = format.getString(MediaFormat.KEY_MIME);
                if (m != null && m.startsWith("audio/")) {
                    trackIndex = i;
                    inputFormat = format;
                    break;
                }
            }
            if (trackIndex < 0 || inputFormat == null) {
                return envelope; // no audio track
            }

            extractor.selectTrack(trackIndex);
            // A little early: a decoder that starts in the middle gives quiet first.
            extractor.seekTo(Math.max(0, inMs - 200) * 1000L, MediaExtractor.SEEK_TO_PREVIOUS_SYNC);

            String mime = inputFormat.getString(MediaFormat.KEY_MIME);
            if (mime == null) return envelope;

            codec = MediaCodec.createDecoderByType(mime);
            codec.configure(inputFormat, null, null, 0);
            codec.start();
            DecodedSound sound = new DecodedSound(inputFormat);   // 24-bit, float, another rate than the file says

            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            boolean inputDone = false;
            boolean outputDone = false;
            long timeoutUs = 10_000;

            while (!outputDone) {
                if (Thread.interrupted()) throw new InterruptedException("nobody waits for this any more");
                if (!inputDone) {
                    int inIdx = codec.dequeueInputBuffer(timeoutUs);
                    if (inIdx >= 0) {
                        ByteBuffer inBuf = codec.getInputBuffer(inIdx);
                        int size = inBuf == null ? -1 : extractor.readSampleData(inBuf, 0);
                        if (size < 0) {
                            codec.queueInputBuffer(inIdx, 0, 0, 0,
                                    MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                            inputDone = true;
                        } else {
                            long pts = extractor.getSampleTime();
                            codec.queueInputBuffer(inIdx, 0, size, pts, 0);
                            extractor.advance();
                            // Once we're past the range, stop feeding and flush EOS;
                            // the output-side break below ends the loop.
                            if (pts >= endMs * 1000L) {
                                int eosIdx = codec.dequeueInputBuffer(timeoutUs);
                                if (eosIdx >= 0) {
                                    codec.queueInputBuffer(eosIdx, 0, 0, 0,
                                            MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                                }
                                inputDone = true;
                            }
                        }
                    }
                }

                int outIdx = codec.dequeueOutputBuffer(info, timeoutUs);
                if (outIdx >= 0) {
                    if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                        outputDone = true;
                    }
                    long timeMs = info.presentationTimeUs / 1000L;
                    ByteBuffer outBuf = codec.getOutputBuffer(outIdx);
                    if (outBuf != null && info.size > 0 && timeMs < endMs) {
                        int shorts = sound.read(outBuf, info), step = Math.max(1, sound.rate * STEP_MS / 1000) * sound.channels;
                        // A WAV (every recording made in the app) arrives in pieces of up to a second: look at it in
                        // steps, or a gap is found half a second late, or not at all.
                        for (int at = 0; at < shorts; at += step) {
                            int peak = 0, n = Math.min(step, shorts - at);
                            long square = 0;
                            for (int i = at; i < at + n; i++) {
                                int v = sound.pcm[i];
                                peak = Math.max(peak, Math.abs(v));
                                square += v * v;
                            }
                            long t = timeMs + at / sound.channels * 1000L / sound.rate;
                            if (t >= inMs && t < endMs) {
                                envelope.add(new Env(t, peak / 32768f, square / (32768.0 * 32768.0) / n));
                            }
                        }
                    }
                    codec.releaseOutputBuffer(outIdx, false);
                    if (timeMs >= endMs) {
                        outputDone = true; // past the range — done
                    }
                } else if (outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    sound.changed(codec.getOutputFormat());
                }
            }
            return envelope;
        } finally {
            if (codec != null) {
                try { codec.stop(); } catch (Exception ignored) {}
                try { codec.release(); } catch (Exception ignored) {}
            }
            extractor.release();
        }
    }

    private void runOnMain(@NonNull Runnable r) {
        new android.os.Handler(android.os.Looper.getMainLooper()).post(r);
    }
}
