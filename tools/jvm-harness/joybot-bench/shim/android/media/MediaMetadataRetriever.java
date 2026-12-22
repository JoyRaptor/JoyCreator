package android.media;

/**
 * Runtime shim: android.jar's retriever throws "Stub!" from its constructor, so code that builds one outside its
 * try (relink_missing's length check) failed outright on the bench. The bench reads no media: every setDataSource
 * throws IllegalArgumentException (a RuntimeException, as the stub's was, and what Android throws for a file it
 * can't open), so callers take their "length unknown" path. The other methods exist so no caller meets a missing one.
 */
public class MediaMetadataRetriever implements AutoCloseable {
    public static final int METADATA_KEY_DURATION = 9;

    public MediaMetadataRetriever() { }

    private static IllegalArgumentException none() { return new IllegalArgumentException("the bench reads no media"); }

    public void setDataSource(String path) { throw none(); }
    public void setDataSource(String uri, java.util.Map<String, String> headers) { throw none(); }
    public void setDataSource(java.io.FileDescriptor fd) { throw none(); }
    public void setDataSource(java.io.FileDescriptor fd, long offset, long length) { throw none(); }
    public void setDataSource(android.content.Context context, android.net.Uri uri) { throw none(); }
    public void setDataSource(MediaDataSource source) { throw none(); }

    public String extractMetadata(int keyCode) { return null; }
    public android.graphics.Bitmap getFrameAtTime() { return null; }
    public android.graphics.Bitmap getFrameAtTime(long timeUs) { return null; }
    public android.graphics.Bitmap getFrameAtTime(long timeUs, int option) { return null; }
    public android.graphics.Bitmap getScaledFrameAtTime(long timeUs, int option, int dstWidth, int dstHeight) { return null; }
    public android.graphics.Bitmap getFrameAtIndex(int frameIndex) { return null; }
    public byte[] getEmbeddedPicture() { return null; }

    public void release() { }
    @Override public void close() { }
}
