package android.media;

import android.content.Context;
import android.graphics.Bitmap;
import android.net.Uri;

import java.io.FileDescriptor;

/**
 * Bench stand-in: knows nothing about any file. Without it the class came from whichever android jar the Gradle cache listed
 * first: one whose methods answer null, or one whose constructor throws "Stub!", and owed-relink-missing failed (12-23).
 */
public class MediaMetadataRetriever implements AutoCloseable {
    public static final int METADATA_KEY_DURATION = 9;
    public static final int OPTION_CLOSEST_SYNC = 2;
    public static final int OPTION_CLOSEST = 3;

    public void setDataSource(String path) { }
    public void setDataSource(Context context, Uri uri) { }
    public void setDataSource(FileDescriptor fd) { }
    public void setDataSource(FileDescriptor fd, long offset, long length) { }
    public String extractMetadata(int key) { return null; }
    public Bitmap getFrameAtTime() { return null; }
    public Bitmap getFrameAtTime(long timeUs) { return null; }
    public Bitmap getFrameAtTime(long timeUs, int option) { return null; }
    public Bitmap getScaledFrameAtTime(long timeUs, int option, int width, int height) { return null; }
    public Bitmap getFrameAtIndex(int index) { return null; }
    public byte[] getEmbeddedPicture() { return null; }
    public void release() { }
    @Override public void close() { }
}
