package com.fadcam.ui.faditor.audio;

import java.nio.FloatBuffer;
import java.util.Collections;

import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtSession;

/**
 * VOX-2: LocalVQE v1.2 (Apache-2.0, LocalAI; {@code assets/localvqe/}) through ONNX Runtime. One input
 * {@code mic} [1, n] at 16 kHz, one output {@code enhanced} [1, n]; the model's own analysis/synthesis is
 * inside the graph and its echo-reference input is fed silence inside (the export's wrapper).
 */
public final class OrtEchoModel implements EchoModel {
    private final OrtEnvironment env = OrtEnvironment.getEnvironment();
    private final OrtSession session;

    public OrtEchoModel(byte[] onnx, int threads) throws Exception {
        OrtSession.SessionOptions o = new OrtSession.SessionOptions();
        o.setIntraOpNumThreads(Math.max(1, threads));
        o.setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT);
        // The arena stays on: without it the model ran 2.5x slower (harness, 12-17). Memory is held down by
        // RoomEcho's small chunks instead (the arena keeps one chunk's peak, and every chunk is the same size).
        session = env.createSession(onnx, o);
    }

    @Override
    public float[] run(float[] mic16k) throws Exception {
        try (OnnxTensor in = OnnxTensor.createTensor(env, FloatBuffer.wrap(mic16k), new long[]{1, mic16k.length});
             OrtSession.Result r = session.run(Collections.singletonMap("mic", in))) {
            FloatBuffer b = ((OnnxTensor) r.get(0)).getFloatBuffer();
            float[] out = new float[mic16k.length];
            b.get(out, 0, Math.min(out.length, b.remaining()));
            return out;
        }
    }

    @Override
    public void close() {
        try { session.close(); } catch (Exception ignored) { }
    }
}
