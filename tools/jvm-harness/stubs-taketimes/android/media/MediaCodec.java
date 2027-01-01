package android.media;

public class MediaCodec {
    public static final String PARAMETER_KEY_SUSPEND = "drop-input-frames";
    public static final int INFO_OUTPUT_FORMAT_CHANGED = -2, BUFFER_FLAG_CODEC_CONFIG = 2, BUFFER_FLAG_END_OF_STREAM = 4;
    public static final class BufferInfo { public int offset, size, flags; public long presentationTimeUs; }
    public static class CodecException extends IllegalStateException { public boolean isTransient() { return false; } }
    public void setParameters(android.os.Bundle b) { }
    public int dequeueInputBuffer(long us) { return -1; }
    public java.nio.ByteBuffer getInputBuffer(int i) { return null; }
    public void queueInputBuffer(int i, int o, int n, long us, int f) { }
    public int dequeueOutputBuffer(BufferInfo i, long us) { return -1; }
    public MediaFormat getOutputFormat() { return null; }
    public java.nio.ByteBuffer getOutputBuffer(int i) { return null; }
    public void releaseOutputBuffer(int i, boolean show) { }
}
