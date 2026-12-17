package com.fadcam.ui.faditor.audio;

/** VOX-1: DeepFilterNet3's networks over a run of frames (ONNX Runtime on the phone, a fake in tests). */
public interface DfnModel extends AutoCloseable {

    /** What the networks say about {@code frames} frames, output index k = frame k (see {@link DfnDsp#OUT_SHIFT}). */
    final class Out {
        /** [frames] local SNR estimate, dB. */
        public final float[] lsnr;
        /** [frames][32] band gains, frame-major. */
        public final float[] gains;
        /** [frames][96][5][2] deep-filter taps, frame-major. */
        public final float[] coefs;

        public Out(float[] lsnr, float[] gains, float[] coefs) {
            this.lsnr = lsnr;
            this.gains = gains;
            this.coefs = coefs;
        }
    }

    /**
     * @param featErb  [frames][32]
     * @param featSpec [2][frames][96]: all real parts, then all imaginary parts
     */
    Out run(float[] featErb, float[] featSpec, int frames) throws Exception;

    @Override
    void close();
}
