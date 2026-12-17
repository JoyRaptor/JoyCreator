package com.fadcam.ui.faditor.audio;

import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.FileChannel;

/**
 * VOX-1 "Remove background noise": DeepFilterNet3 over a raw 48 kHz mono float file, written to
 * another raw file of exactly the same length and on the same clock (no delay: libDF's STFT and
 * look-ahead delay is taken out frame by frame, see {@link DfnDsp}).
 *
 * <p>Long recordings go through in chunks of {@link #CHUNK} frames so memory stays flat for an
 * hour of narration. Each chunk starts the networks {@link #WARM} frames early, because their
 * recurrent state starts empty, and throws those frames away (one long run is the reference:
 * the chunked result matches it to 39 dB on the owner's recording, same noise floor). The running feature normalisation
 * is carried across chunks exactly (snapshotted where the next chunk's warm-up starts), so only
 * the networks' memory is restarted.</p>
 */
public final class DeepFilterNet {
    // 20 s enhanced per network run, after 10 s of warm-up. The networks adapt slowly: with 1.5 s of
    // warm-up the owner's room floor came out -69 dB against -80 for one long run; 10 s gives -80.3
    // (12-17, PC, his test recording). Overridable only so the harness can try other sizes.
    static final int CHUNK = Integer.getInteger("dfn.chunk", 2000);
    static final int WARM = Integer.getInteger("dfn.warm", 1000);
    static final int EXTRA = 8;     // frames after the chunk the look-ahead may read

    public interface Progress { void at(long framesDone, long framesTotal); }
    public interface Cancel { boolean cancelled(); }

    private DeepFilterNet() {}

    /** Enhances {@code in} (f32le mono 48 kHz) into {@code out}; same sample count. */
    public static void processFile(File in, File out, DfnModel model, boolean postFilter,
                                   Progress progress, Cancel cancel) throws Exception {
        long samples = in.length() / 4;
        long nFrames = (samples + DfnDsp.HOP - 1) / DfnDsp.HOP + 1;
        DfnDsp.Stft stft = new DfnDsp.Stft();
        DfnDsp.Norm norm = new DfnDsp.Norm();
        float[] carry = new float[DfnDsp.HOP];
        float[] y = new float[DfnDsp.FFT];
        float[] er = new float[DfnDsp.BINS], ei = new float[DfnDsp.BINS];
        long written = 0;
        try (RandomAccessFile raf = new RandomAccessFile(in, "r");
             FileChannel ch = raf.getChannel();
             OutputStream os = new BufferedOutputStream(new FileOutputStream(out), 1 << 16)) {
            ByteBuffer outBytes = ByteBuffer.allocate(DfnDsp.HOP * 4).order(ByteOrder.LITTLE_ENDIAN);
            for (long a = 0; a < nFrames; ) {
                if (cancel != null && cancel.cancelled()) throw new InterruptedException("cancelled");
                long b = Math.min(a + CHUNK, nFrames);
                long m0 = Math.max(0, a - WARM), m1 = b + EXTRA;
                int frames = (int) (m1 - m0);
                float[] x = read(ch, samples, (m0 - 1) * DfnDsp.HOP, (frames + 1) * DfnDsp.HOP);
                // Rows hold frames m0-2 .. m1-1; the two before m0 stay zero (only reached near the start).
                float[][] sr = new float[frames + 2][DfnDsp.BINS], si = new float[frames + 2][DfnDsp.BINS];
                float[] featErb = new float[frames * DfnDsp.NB_ERB];
                float[] featSpec = new float[2 * frames * DfnDsp.NB_DF];
                float[] frame = new float[DfnDsp.FFT];
                long nextM0 = Math.max(0, b - WARM);
                DfnDsp.Norm snapshot = null;
                for (int k = 0; k < frames; k++) {
                    if (m0 + k == nextM0) snapshot = norm.copy();
                    System.arraycopy(x, k * DfnDsp.HOP, frame, 0, DfnDsp.FFT);
                    stft.analyse(frame, sr[k + 2], si[k + 2]);
                    norm.features(sr[k + 2], si[k + 2], featErb, k * DfnDsp.NB_ERB,
                            featSpec, k * DfnDsp.NB_DF, (frames + k) * DfnDsp.NB_DF);
                }
                if (b < nFrames) {
                    if (snapshot == null) throw new IllegalStateException("no norm snapshot at " + nextM0);
                    norm = snapshot;
                }
                DfnModel.Out o = model.run(featErb, featSpec, frames);
                for (long t = a; t < b; t++) {
                    int k = (int) (t + DfnDsp.OUT_SHIFT - m0);
                    int row = (int) (t - m0) + 2;
                    DfnDsp.enhance(sr, si, row, o.lsnr[k], o.gains, k * DfnDsp.NB_ERB,
                            o.coefs, k * DfnDsp.NB_DF * DfnDsp.ORDER * 2, postFilter, er, ei);
                    stft.synthesise(er, ei, y);
                    // Frame t starts at (t-1)*480: its first half completes block t-1.
                    if (t >= 1 && written < samples) {
                        int n = (int) Math.min(DfnDsp.HOP, samples - written);
                        outBytes.clear();
                        for (int i = 0; i < n; i++) outBytes.putFloat(carry[i] + y[i]);
                        os.write(outBytes.array(), 0, n * 4);
                        written += n;
                    }
                    System.arraycopy(y, DfnDsp.HOP, carry, 0, DfnDsp.HOP);
                }
                if (progress != null) progress.at(b, nFrames);
                a = b;
            }
        }
        if (written != samples) throw new IOException("wrote " + written + " of " + samples + " samples");
    }

    /** {@code count} samples from sample index {@code from}, zeros outside the file. */
    private static float[] read(FileChannel ch, long samples, long from, int count) throws IOException {
        float[] x = new float[count];
        long lo = Math.max(0, from), hi = Math.min(samples, from + count);
        if (hi <= lo) return x;
        ByteBuffer bb = ByteBuffer.allocate((int) (hi - lo) * 4).order(ByteOrder.LITTLE_ENDIAN);
        long pos = lo * 4;
        while (bb.hasRemaining()) {
            int r = ch.read(bb, pos + bb.position());
            if (r < 0) throw new IOException("short read");
        }
        bb.flip();
        int off = (int) (lo - from);
        for (int i = 0; i < hi - lo; i++) x[off + i] = bb.getFloat();
        return x;
    }
}
