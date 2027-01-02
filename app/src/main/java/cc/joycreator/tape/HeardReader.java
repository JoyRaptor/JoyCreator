package cc.joycreator.tape;

import android.content.Context;
import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.net.Uri;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.media3.common.audio.AudioProcessor;

import com.fadcam.ui.faditor.model.BandedWaveformData;
import com.fadcam.ui.faditor.waveform.Biquad;
import com.fadcam.ui.faditor.waveform.DecodedSound;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Collections;
import java.util.List;

/** Reads a stretch of a sound as it is heard through its cards, into the four bands of a tape. */
final class HeardReader {
    /** Samples in a frame, as the recording's own tape has them. */
    static final int HOP = 128;

    /** Told at each buffer of sound; true and the reading stops. It may also just take its time. */
    interface Stop { boolean now() throws InterruptedException; }

    /** The next {@code n} frames; {@code last} when no more come. */
    interface Into { void frames(float[][] bands, float[] peak, int n, boolean last); }

    private final Context context;
    private final Uri uri;
    private final HeardSound heard;
    private final int rate;
    private final int[] splits;
    private final boolean presence;

    HeardReader(@NonNull Context context, @NonNull Uri uri, @NonNull HeardSound heard, @NonNull BandedWaveformData like) {
        this.context = context;
        this.uri = uri;
        this.heard = heard;
        rate = Math.round(like.envRate * HOP);
        splits = like.crossoversHz;
        presence = like.presenceOn;
    }

    /** Whether a sound can be read from its middle on; the app's own raw recordings cannot. */
    static boolean opensInTheMiddle(@NonNull Context context, @NonNull Uri uri) throws IOException {
        MediaExtractor x = new MediaExtractor();
        try {
            x.setDataSource(context, uri, null);
            MediaFormat f = x.getTrackFormat(sound(x));
            long all = f.containsKey(MediaFormat.KEY_DURATION) ? f.getLong(MediaFormat.KEY_DURATION) : 0, half = all / 2;
            if (all <= 0) return false;
            x.seekTo(half, MediaExtractor.SEEK_TO_PREVIOUS_SYNC);
            return x.getSampleTime() >= 0 && Math.abs(x.getSampleTime() - half) < 10_000_000L;
        } finally {
            x.release();
        }
    }

    private static int sound(@NonNull MediaExtractor x) throws IOException {
        for (int i = 0; i < x.getTrackCount(); i++) {
            String mime = x.getTrackFormat(i).getString(MediaFormat.KEY_MIME);
            if (mime != null && mime.startsWith("audio/")) {
                x.selectTrack(i);
                return i;
            }
        }
        throw new IOException("no sound in it");
    }

    /**
     * Samples {@code from} up to {@code to} of the recording.
     *
     * @param some how many frames are told at a time
     * @return false when it was stopped
     */
    boolean read(long from, long to, int some, @NonNull Stop stop, @NonNull Into into) throws Exception {
        long begin = Math.max(Math.round(heard.beginMs() * (double) rate / 1000), from - heard.leadMs * rate / 1000);
        MediaExtractor x = new MediaExtractor();
        MediaCodec codec = null;
        try {
            x.setDataSource(context, uri, null);
            MediaFormat f = x.getTrackFormat(sound(x));
            if (begin > 0) x.seekTo(Math.max(0, Math.round(begin * 1_000_000.0 / rate) - 60_000), MediaExtractor.SEEK_TO_PREVIOUS_SYNC);
            codec = MediaCodec.createDecoderByType(f.getString(MediaFormat.KEY_MIME));
            codec.configure(f, null, null, 0);
            codec.start();
            DecodedSound sound = new DecodedSound(f).inTime(context, uri);
            Bands bands = new Bands(from, to, some, into);
            List<AudioProcessor> chain = null;
            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            ByteBuffer pcm = ByteBuffer.allocateDirect(1 << 14).order(ByteOrder.nativeOrder());
            long here = -1;
            int still = 0;
            for (boolean told = false, over = false; !over && !bands.full(); ) {
                if (stop.now() || Thread.currentThread().isInterrupted()) return false;
                int in = told ? -1 : codec.dequeueInputBuffer(10_000);
                if (in >= 0) {
                    ByteBuffer b = codec.getInputBuffer(in);
                    int n = b == null ? -1 : x.readSampleData(b, 0);
                    told = n < 0;
                    codec.queueInputBuffer(in, 0, Math.max(0, n), told ? 0 : x.getSampleTime(), told ? MediaCodec.BUFFER_FLAG_END_OF_STREAM : 0);
                    if (!told) x.advance();
                }
                int o = codec.dequeueOutputBuffer(info, 10_000);
                if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) sound.changed(codec.getOutputFormat());
                if (o < 0) {
                    if (told && ++still > 1500) throw new IOException("the decoder does not come to its end");
                    continue;
                }
                still = 0;
                over = (info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0;
                ByteBuffer raw = codec.getOutputBuffer(o);
                if (raw != null && info.size > 0) {
                    if (sound.rate != rate) throw new IOException("decodes at " + sound.rate + ", not " + rate);
                    if (here < 0) here = Math.round(info.presentationTimeUs * (rate / 1_000_000.0));
                    int n = sound.read(raw, info), ch = sound.channels, frames = n / ch, skip = (int) Math.max(0, Math.min(frames, begin - here));
                    here += frames;
                    if (frames > skip) {
                        if (chain == null) {
                            long first = here - frames + skip;
                            chain = heard.chain(rate, ch, first * 1000.0 / rate);
                            bands.begin(first, ch);
                        }
                        int bytes = (frames - skip) * ch * 2;
                        if (pcm.capacity() < bytes) pcm = ByteBuffer.allocateDirect(bytes).order(ByteOrder.nativeOrder());
                        pcm.clear();
                        pcm.asShortBuffer().put(sound.pcm, skip * ch, (frames - skip) * ch);
                        pcm.limit(bytes);
                        bands.add(through(chain, 0, pcm));
                    }
                }
                codec.releaseOutputBuffer(o, false);
            }
            if (chain != null && !bands.full()) for (int i = 0; i < chain.size(); i++) {   // what a card held back
                chain.get(i).queueEndOfStream();
                bands.add(through(chain, i + 1, chain.get(i).getOutput()));
            }
            bands.end();
            return true;
        } finally {
            if (codec != null) {
                try { codec.stop(); } catch (IllegalStateException ignored) { }
                codec.release();
            }
            x.release();
        }
    }

    @NonNull
    private static ByteBuffer through(@NonNull List<AudioProcessor> chain, int first, @NonNull ByteBuffer b) {
        for (AudioProcessor p : chain.subList(first, chain.size())) {
            if (!b.hasRemaining()) return b;
            p.queueInput(b);
            b = p.getOutput();
        }
        return b;
    }

    /** What comes out of the cards, split into bands; what is before the stretch only warms the filters. */
    private final class Bands {
        final Biquad[][] split = new Biquad[BandedWaveformData.BAND_COUNT][];
        final double[] sum = new double[split.length];
        final float[][] env = new float[split.length][];
        final float[] peak;
        final long from, to;
        final int some;
        final Into into;
        long at;
        int channels = 2, fill, top, n;
        short[] s = new short[0];

        Bands(long from, long to, int some, Into into) {
            this.from = from;
            this.to = to;
            this.some = some;
            this.into = into;
            at = from;
            peak = new float[some];
            for (int b = 0; b < split.length; b++) {
                if (b == BandedWaveformData.BAND_PRESENCE && !presence) continue;
                split[b] = Biquad.bandChain(b, rate, splits[0], splits[1], splits[2], presence ? splits[1] : splits[2]);
                env[b] = new float[some];
            }
        }

        boolean full() { return at >= to; }

        /** The first sample that comes is this one of the recording; what lies between the stretch's start and it is silence. */
        void begin(long first, int ch) {
            channels = ch;
            while (at < Math.min(first, to)) one(0, 0);
            at = first;
        }

        void add(@NonNull ByteBuffer b) {
            int many = b.remaining() / 2;
            if (s.length < many) s = new short[many];
            b.order(ByteOrder.nativeOrder()).asShortBuffer().get(s, 0, many);
            b.position(b.limit());
            float part = 1f / (channels * 32768f);
            for (int i = 0; i + channels <= many && at < to; ) {
                int all = 0, high = 0;
                for (int c = 0; c < channels; c++) {
                    int v = s[i++];
                    all += v;
                    high = Math.max(high, Math.abs(v));
                }
                one(all * part, high);
            }
        }

        private void one(float mono, int high) {
            boolean counts = at++ >= from;
            for (int b = 0; b < split.length; b++) {
                if (split[b] == null) continue;
                float v = Biquad.processChain(split[b], mono);
                if (counts) sum[b] += (double) v * v;
            }
            if (!counts) return;
            top = Math.max(top, high);
            if (++fill == HOP) frame();
        }

        private void frame() {
            for (int b = 0; b < split.length; b++) {
                if (split[b] == null) continue;
                env[b][n] = (float) Math.sqrt(sum[b] / fill);
                sum[b] = 0;
            }
            peak[n++] = top / 32768f;
            top = fill = 0;
            if (n == some && at < to) tell(false);
        }

        private void tell(boolean last) {
            into.frames(env, peak, n, last);
            n = 0;
        }

        void end() {
            if (fill > 0 && n < some) frame();
            tell(true);
        }
    }
}
