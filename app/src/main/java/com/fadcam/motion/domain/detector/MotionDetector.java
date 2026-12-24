package com.fadcam.motion.domain.detector;

import android.media.Image;

import java.nio.ByteBuffer;

public interface MotionDetector {
    /** How much moved since the picture before, 0 to 1. */
    default float detectScore(Image image) {
        if (image == null || image.getPlanes() == null || image.getPlanes().length == 0) return 0f;
        Image.Plane y = image.getPlanes()[0];
        ByteBuffer luma = y.getBuffer();
        if (luma == null || !luma.hasRemaining()) return 0f;
        return detectScore(luma, image.getWidth(), image.getHeight(), y.getRowStride(), y.getPixelStride());
    }

    /** The same from bare brightness, for a picture that did not come from the camera's own reader. */
    float detectScore(ByteBuffer luma, int width, int height, int rowStride, int pixelStride);
}
