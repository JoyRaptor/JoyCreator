package ai.onnxruntime;

/** Harness stub (VOX-1). The real classes come from onnxruntime-android; run-deepfilternet.sh uses the desktop jar. */
public class OnnxTensor implements OnnxValue {
    public static OnnxTensor createTensor(OrtEnvironment env, java.nio.FloatBuffer data, long[] shape) {
        throw new UnsupportedOperationException("ONNX Runtime stub");
    }
    public java.nio.FloatBuffer getFloatBuffer() { throw new UnsupportedOperationException("ONNX Runtime stub"); }
    @Override public void close() { }
}
