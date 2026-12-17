package com.fadcam.ui.faditor.audio;

import java.nio.FloatBuffer;
import java.util.HashMap;
import java.util.Map;

import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OnnxValue;
import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtSession;

/**
 * VOX-1: DeepFilterNet3's encoder, band-gain decoder and deep-filter decoder through ONNX Runtime
 * (the official ONNX export, {@code assets/deepfilternet3/}). The encoder's large outputs stay
 * native and go straight into the two decoders; only gains, taps and SNR come back to Java.
 * The same class runs in the JVM harness against the desktop ONNX Runtime jar.
 */
public final class OrtDfnModel implements DfnModel {
    private final OrtEnvironment env = OrtEnvironment.getEnvironment();
    private final OrtSession enc, erbDec, dfDec;

    public OrtDfnModel(byte[] encOnnx, byte[] erbDecOnnx, byte[] dfDecOnnx, int threads) throws Exception {
        OrtSession.SessionOptions o = new OrtSession.SessionOptions();
        o.setIntraOpNumThreads(Math.max(1, threads));
        o.setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT);
        enc = env.createSession(encOnnx, o);
        erbDec = env.createSession(erbDecOnnx, o);
        dfDec = env.createSession(dfDecOnnx, o);
    }

    @Override
    public Out run(float[] featErb, float[] featSpec, int frames) throws Exception {
        Map<String, OnnxTensor> in = new HashMap<>();
        try (OnnxTensor erb = OnnxTensor.createTensor(env, FloatBuffer.wrap(featErb), new long[]{1, 1, frames, DfnDsp.NB_ERB});
             OnnxTensor spec = OnnxTensor.createTensor(env, FloatBuffer.wrap(featSpec), new long[]{1, 2, frames, DfnDsp.NB_DF})) {
            in.put("feat_erb", erb);
            in.put("feat_spec", spec);
            try (OrtSession.Result e = enc.run(in)) {
                Map<String, OnnxTensor> d1 = new HashMap<>();
                for (String n : new String[]{"emb", "e3", "e2", "e1", "e0"}) d1.put(n, tensor(e, n));
                Map<String, OnnxTensor> d2 = new HashMap<>();
                d2.put("emb", tensor(e, "emb"));
                d2.put("c0", tensor(e, "c0"));
                float[] lsnr = floats(tensor(e, "lsnr"), frames);
                float[] gains, coefs;
                try (OrtSession.Result m = erbDec.run(d1)) { gains = floats((OnnxTensor) m.get(0), frames * DfnDsp.NB_ERB); }
                try (OrtSession.Result c = dfDec.run(d2, java.util.Collections.singleton("coefs"))) {
                    coefs = floats((OnnxTensor) c.get(0), frames * DfnDsp.NB_DF * DfnDsp.ORDER * 2);
                }
                return new Out(lsnr, gains, coefs);
            }
        }
    }

    private static OnnxTensor tensor(OrtSession.Result r, String name) {
        OnnxValue v = r.get(name).orElseThrow(() -> new IllegalStateException("no output " + name));
        return (OnnxTensor) v;
    }

    private static float[] floats(OnnxTensor t, int expected) {
        FloatBuffer b = t.getFloatBuffer();
        if (b.remaining() != expected) throw new IllegalStateException("network gave " + b.remaining() + " values, expected " + expected);
        float[] out = new float[expected];
        b.get(out);
        return out;
    }

    @Override
    public void close() {
        try { enc.close(); } catch (Exception ignored) { }
        try { erbDec.close(); } catch (Exception ignored) { }
        try { dfDec.close(); } catch (Exception ignored) { }
    }
}
