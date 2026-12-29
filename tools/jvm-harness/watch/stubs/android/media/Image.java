package android.media;

import java.nio.ByteBuffer;

/** Only so that the old detector's interface compiles off a phone; no camera picture is ever made here. */
public abstract class Image {
    public abstract static class Plane {
        public abstract ByteBuffer getBuffer();
        public abstract int getRowStride();
        public abstract int getPixelStride();
    }
    public abstract Plane[] getPlanes();
    public abstract int getWidth();
    public abstract int getHeight();
}
