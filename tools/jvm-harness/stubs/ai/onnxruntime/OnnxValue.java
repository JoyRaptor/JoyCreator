package ai.onnxruntime;

/** Harness stub (VOX-1): lets suites that compile BakedAudioCache by source path build without ONNX Runtime. */
public interface OnnxValue extends AutoCloseable {
    @Override void close();
}
