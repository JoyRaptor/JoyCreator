package ai.onnxruntime;

/** Harness stub (VOX-1). */
public class OrtSession implements AutoCloseable {
    public static class SessionOptions {
        public enum OptLevel { NO_OPT, BASIC_OPT, EXTENDED_OPT, ALL_OPT }
        public void setIntraOpNumThreads(int n) { }
        public void setOptimizationLevel(OptLevel l) { }
        public void setCPUArenaAllocator(boolean b) { }
        public void setMemoryPatternOptimization(boolean b) { }
    }
    public static class Result implements AutoCloseable {
        public java.util.Optional<OnnxValue> get(String name) { return java.util.Optional.empty(); }
        public OnnxValue get(int i) { throw new UnsupportedOperationException("ONNX Runtime stub"); }
        @Override public void close() { }
    }
    public Result run(java.util.Map<String, ? extends OnnxTensor> in) { throw new UnsupportedOperationException("ONNX Runtime stub"); }
    public Result run(java.util.Map<String, ? extends OnnxTensor> in, java.util.Set<String> out) { throw new UnsupportedOperationException("ONNX Runtime stub"); }
    @Override public void close() { }
}
