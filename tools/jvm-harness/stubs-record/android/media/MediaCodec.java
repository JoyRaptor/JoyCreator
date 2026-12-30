package android.media;

/** JVM-harness stub: what a take's film needs of an encoder's piece. */
public class MediaCodec {
    public static final int BUFFER_FLAG_KEY_FRAME = 1;

    public static final class BufferInfo {
        public int offset, size, flags;
        public long presentationTimeUs;

        public void set(int offset, int size, long presentationTimeUs, int flags) {
            this.offset = offset;
            this.size = size;
            this.presentationTimeUs = presentationTimeUs;
            this.flags = flags;
        }
    }
}
