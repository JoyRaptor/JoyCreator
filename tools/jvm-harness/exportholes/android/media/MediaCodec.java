package android.media;

/** Stand-in: android.jar's throws "Stub!" when Media3 makes an input buffer, which holds one of these and never uses it here. */
public final class MediaCodec {
    public static final class CryptoInfo {
        public int numSubSamples, mode;
        public int[] numBytesOfClearData, numBytesOfEncryptedData;
        public byte[] key, iv;
        public void setPattern(Pattern p) { }
        public static final class Pattern { public Pattern(int encrypt, int skip) { } public void set(int encrypt, int skip) { } }
    }
}