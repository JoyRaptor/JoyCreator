package android.media;
public class MediaCodec {
    public static final int BUFFER_FLAG_END_OF_STREAM = 4, INFO_OUTPUT_FORMAT_CHANGED = -2, INFO_TRY_AGAIN_LATER = -1;
    public static final class BufferInfo { public int offset, size, flags; public long presentationTimeUs; }
    private final Tape t = Tape.now;
    private final java.nio.ByteBuffer in = java.nio.ByteBuffer.allocate(8);
    private final java.nio.ByteBuffer out = java.nio.ByteBuffer.allocate((t.rate / 1000 + 1) * Tape.PACKET_MS * t.channels * 4);
    private boolean told, full, end;
    private long us;
    public static MediaCodec createDecoderByType(String mime) { return new MediaCodec(); }
    public void configure(MediaFormat f, Object s, Object c, int flags) { }
    public void start() { }
    public int dequeueInputBuffer(long wait) { return full || end ? -1 : 0; }
    public java.nio.ByteBuffer getInputBuffer(int i) { return in; }
    public void queueInputBuffer(int i, int o, int n, long time, int flags) {
        if ((flags & BUFFER_FLAG_END_OF_STREAM) != 0) { end = true; return; }
        us = time;
        t.put(out, in.getLong(0));
        full = true;
    }
    public int dequeueOutputBuffer(BufferInfo b, long wait) {
        if (!told) { told = true; return INFO_OUTPUT_FORMAT_CHANGED; }
        b.offset = 0;
        b.flags = 0;
        if (full) { b.size = out.remaining(); b.presentationTimeUs = us; return 0; }
        if (!end) return INFO_TRY_AGAIN_LATER;
        b.size = 0;
        b.flags = BUFFER_FLAG_END_OF_STREAM;
        return 1;
    }
    public java.nio.ByteBuffer getOutputBuffer(int i) { return out; }
    public MediaFormat getOutputFormat() {
        return new MediaFormat().with("sample-rate", t.rate).with("channel-count", t.channels).with("pcm-encoding", t.encoding);
    }
    public void releaseOutputBuffer(int i, boolean show) { if (i == 0) full = false; }
    public void stop() { }
    public void release() { }
}
