package cc.joycreator.portal;

import android.media.MediaCodec;
import android.media.MediaFormat;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.view.Surface;

import com.fadcam.FLog;

import java.nio.ByteBuffer;
import java.util.ArrayDeque;

/**
 * H.264 pictures straight to a surface, as fast as they come: each is shown the moment it is decoded. When it falls
 * behind or breaks, it drops what waits and asks for a picture it can start from.
 */
final class PortalDecoder {

    interface Lost {
        /** Ask the far side for a picture a decoder can start from. */
        void needKey();
    }

    private static final int MOST_WAITING = 6;

    private static final class Picture {
        final byte[] data;
        final long timeUs;

        Picture(byte[] data, long timeUs) {
            this.data = data;
            this.timeUs = timeUs;
        }
    }

    private final HandlerThread thread = new HandlerThread("portal-video");
    private final Handler on;
    private final Surface surface;
    private final Lost lost;
    private final ArrayDeque<Picture> waiting = new ArrayDeque<>();
    private final ArrayDeque<Integer> free = new ArrayDeque<>();
    private MediaCodec codec;
    private boolean needKey = true, closed;

    PortalDecoder(Surface surface, Lost lost) {
        this.surface = surface;
        this.lost = lost;
        thread.start();
        on = new Handler(thread.getLooper());
    }

    void size(int width, int height) {
        on.post(() -> open(width, height));
    }

    void picture(boolean key, long timeUs, byte[] data) {
        on.post(() -> {
            if (needKey && !key) return;
            if (waiting.size() >= MOST_WAITING) {          // behind: start again from a whole picture
                waiting.clear();
                needKey = true;
                if (!key) {
                    lost.needKey();
                    return;
                }
            }
            needKey = false;
            waiting.add(new Picture(data, timeUs));
            feed();
        });
    }

    void close() {
        on.post(() -> {
            closed = true;
            release();
            thread.quitSafely();
        });
    }

    private void open(int width, int height) {
        if (closed) return;
        release();
        try {
            MediaFormat format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, width, height);
            // The stream does not say: without these some phones guess, and the colours shift.
            format.setInteger(MediaFormat.KEY_COLOR_STANDARD, MediaFormat.COLOR_STANDARD_BT709);
            format.setInteger(MediaFormat.KEY_COLOR_RANGE, MediaFormat.COLOR_RANGE_LIMITED);
            format.setInteger(MediaFormat.KEY_COLOR_TRANSFER, MediaFormat.COLOR_TRANSFER_SDR_VIDEO);
            format.setInteger(MediaFormat.KEY_PRIORITY, 0);
            if (Build.VERSION.SDK_INT >= 30) format.setInteger(MediaFormat.KEY_LOW_LATENCY, 1);
            MediaCodec made = MediaCodec.createDecoderByType(MediaFormat.MIMETYPE_VIDEO_AVC);
            codec = made;
            made.setCallback(new MediaCodec.Callback() {
                @Override public void onInputBufferAvailable(MediaCodec c, int index) {
                    if (c != codec) return;
                    free.add(index);
                    feed();
                }

                @Override public void onOutputBufferAvailable(MediaCodec c, int index, MediaCodec.BufferInfo info) {
                    if (c == codec) c.releaseOutputBuffer(index, true);
                }

                @Override public void onError(MediaCodec c, MediaCodec.CodecException e) {
                    if (c != codec) return;
                    FLog.w("Portal", "the video decoder stopped: " + e.getDiagnosticInfo());
                    open(width, height);
                    lost.needKey();
                }

                @Override public void onOutputFormatChanged(MediaCodec c, MediaFormat f) { }
            }, on);
            made.configure(format, surface, null, 0);
            made.start();
        } catch (java.io.IOException | RuntimeException e) {
            FLog.e("Portal", "no video decoder", e);
            release();
        }
    }

    private void feed() {
        while (codec != null && !waiting.isEmpty() && !free.isEmpty()) {
            Picture p = waiting.poll();
            int index = free.poll();
            try {
                ByteBuffer in = codec.getInputBuffer(index);
                if (in == null || in.capacity() < p.data.length) {
                    free.addFirst(index);
                    needKey = true;
                    lost.needKey();
                    continue;
                }
                in.clear();
                in.put(p.data);
                codec.queueInputBuffer(index, 0, p.data.length, p.timeUs, 0);
            } catch (RuntimeException e) {
                FLog.w("Portal", "a picture was not decoded: " + e);
                needKey = true;
                lost.needKey();
            }
        }
    }

    private void release() {
        MediaCodec old = codec;
        codec = null;
        free.clear();
        waiting.clear();
        needKey = true;
        if (old == null) return;
        try {
            old.release();
        } catch (RuntimeException e) {
            FLog.w("Portal", "decoder release: " + e);
        }
    }
}
