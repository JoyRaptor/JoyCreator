package android.media;

/** For OnTimeAudioTest: android.jar's own throws "Stub!" on the PC. */
public final class MediaCodec {
    public static final int BUFFER_FLAG_KEY_FRAME = 1, BUFFER_FLAG_END_OF_STREAM = 4;

    public static final class BufferInfo {
        public int offset, size, flags;
        public long presentationTimeUs;
        public void set(int newOffset, int newSize, long newTimeUs, int newFlags) {
            offset = newOffset;
            size = newSize;
            presentationTimeUs = newTimeUs;
            flags = newFlags;
        }
    }

    public static final class CryptoInfo {
        public int numSubSamples, mode;
        public int[] numBytesOfClearData, numBytesOfEncryptedData;
        public byte[] key, iv;
        public void set(int n, int[] clear, int[] encrypted, byte[] newKey, byte[] newIv, int newMode) { }
        public void setPattern(Pattern p) { }

        public static final class Pattern {
            public Pattern(int encrypt, int skip) { }
            public void set(int encrypt, int skip) { }
        }
    }
}
