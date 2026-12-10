package com.fadcam.ui.capture.voice;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;

import com.fadcam.ui.faditor.audio.PcmBlocks;
import com.fadcam.ui.faditor.model.WaveformStyle;
import com.fadcam.visualizer.LiveVisualizer;

import java.nio.ByteBuffer;

/**
 * A Studio visualizer style, live: the same {@link LiveVisualizer} the screen recorder burns
 * into its video (only the cheap, live-eligible styles), drawn here as a bitmap each frame.
 */
final class VoiceStudioLook extends View implements VoiceLookSurface {
    private final LiveVisualizer viz;
    private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final RectF dst = new RectF();
    /** Recorder thread only. */
    private byte[] bytes = new byte[0];
    private ByteBuffer buffer = ByteBuffer.wrap(bytes);
    private boolean running;

    VoiceStudioLook(Context c, WaveformStyle style, int sampleRate) {
        super(c);
        viz = new LiveVisualizer(style, sampleRate);
    }

    @Override public View view() { return this; }

    @Override
    public void onPcm(short[] samples, int count, int rate) {
        if (bytes.length < count * 2) {
            bytes = new byte[count * 2];
            buffer = ByteBuffer.wrap(bytes);
        }
        PcmBlocks.toLittleEndian(samples, count, bytes);
        viz.onPcm(buffer, count * 2);
    }

    @Override
    public void setRunning(boolean on) {
        running = on;
        if (on) postInvalidateOnAnimation();
    }

    @Override public void release() { running = false; }

    @Override
    protected void onDraw(Canvas c) {
        Bitmap b = viz.renderFrame(getWidth(), getHeight(), getResources().getDisplayMetrics().density);
        if (b != null) {
            dst.set(0, 0, getWidth(), getHeight());
            c.drawBitmap(b, null, dst, paint);
        }
        if (running) postInvalidateOnAnimation();
    }
}
