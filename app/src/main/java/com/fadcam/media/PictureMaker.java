package com.fadcam.media;

import android.content.Context;
import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaFormat;
import android.os.Bundle;
import android.view.Surface;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.Constants;
import com.fadcam.FLog;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.function.BooleanSupplier;

/** The film's pictures: what is drawn on {@link #surface} is made small and goes into the {@link TakeFilm}. */
public final class PictureMaker {
    private static final String TAG = "PictureMaker";
    private static final String BETWEEN_WHOLE = "iframe_interval_s";
    private static final long LAST_MS = 10_000, NONE_CAME_MS = 1_500;

    private final MediaCodec encoder;
    private final Surface surface;
    private final int fps, bits;
    @Nullable private EncoderOut out;
    private boolean gone;

    /**
     * @param mime   what the person chose; a phone that cannot make it films in H.264
     * @param steady the same size every second, for a browser that is watching
     */
    public PictureMaker(@NonNull Context c, @NonNull String mime, int w, int h, int fps, int bits, boolean steady) throws IOException {
        this.fps = fps;
        this.bits = bits;
        int between = secondsBetweenWhole(c);
        MediaCodec made = null;
        try {
            made = make(mime, w, h, between, steady);
        } catch (IOException | RuntimeException e) {
            FLog.w(TAG, "No " + mime + " at " + w + " x " + h + " on this phone", e);
        }
        if (made == null) {
            try {
                made = make(MediaFormat.MIMETYPE_VIDEO_AVC, w, h, between, steady);
            } catch (RuntimeException e) {
                throw new IOException("This phone makes no film of " + w + " x " + h, e);
            }
        }
        encoder = made;
        try {
            surface = encoder.createInputSurface();
        } catch (RuntimeException e) {
            encoder.release();
            throw new IOException("Nothing to draw the film on", e);
        }
    }

    private static int secondsBetweenWhole(Context c) {
        try {
            return Math.max(1, Math.min(10, c.getSharedPreferences(Constants.PREFS_NAME, Context.MODE_PRIVATE).getInt(BETWEEN_WHOLE, 2)));
        } catch (ClassCastException e) {
            return 2;
        }
    }

    private MediaCodec make(String mime, int w, int h, int between, boolean steady) throws IOException {
        MediaCodec c = MediaCodec.createEncoderByType(mime);
        try {
            MediaFormat f = MediaFormat.createVideoFormat(mime, w, h);
            f.setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface);
            f.setInteger(MediaFormat.KEY_BIT_RATE, bits);
            f.setInteger(MediaFormat.KEY_FRAME_RATE, fps);
            f.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, between);
            f.setInteger(MediaFormat.KEY_BITRATE_MODE, steady ? MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_CBR
                    : MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_VBR);
            f.setFloat(MediaFormat.KEY_CAPTURE_RATE, fps);
            f.setInteger(MediaFormat.KEY_PRIORITY, 0);      // as it happens
            c.configure(f, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
            return c;
        } catch (RuntimeException e) {
            c.release();
            throw e;
        }
    }

    /** Where the film's pictures are drawn. */
    @NonNull public Surface surface() { return surface; }

    /** @param keep whether a picture goes into the film; a test may say no */
    public void start(@NonNull TakeFilm film, @NonNull BooleanSupplier keep) {
        encoder.start();
        out = new EncoderOut("FilmPictures", encoder, new EncoderOut.Into() {
            @Override public void format(@NonNull MediaFormat f) {
                if (!f.containsKey(MediaFormat.KEY_FRAME_RATE)) f.setInteger(MediaFormat.KEY_FRAME_RATE, fps);
                if (!f.containsKey(MediaFormat.KEY_BIT_RATE)) f.setInteger(MediaFormat.KEY_BIT_RATE, bits);
                film.pictureIs(f);
            }

            @Override public void piece(@NonNull ByteBuffer data, @NonNull MediaCodec.BufferInfo info) {
                cc.joycreator.remote.WholePicture.serve(encoder);
                if (keep.getAsBoolean()) film.add(true, data, info);
            }
        });
        out.start();
    }

    /** The next picture is to be a whole one: a film can only be cut, or shown again after a hole, at one of those. */
    public void askWhole() {
        try {
            Bundle ask = new Bundle();
            ask.putInt(MediaCodec.PARAMETER_KEY_REQUEST_SYNC_FRAME, 0);
            encoder.setParameters(ask);
        } catch (RuntimeException e) {
            FLog.w(TAG, "No whole picture for the asking; the next regular one will do", e);
        }
    }

    /** Nothing more is drawn: the last pictures go into the film. @param any whether there were some */
    public void finish(boolean any) {
        if (out == null) return;
        try {
            encoder.signalEndOfInputStream();
        } catch (RuntimeException e) {
            FLog.w(TAG, "The encoder was over already", e);
        }
        out.finish(any ? LAST_MS : NONE_CAME_MS);
    }

    public void release() {
        if (gone) return;
        gone = true;
        try {
            if (out != null) {
                if (out.isAlive()) out.finish(0);
                encoder.stop();
            }
        } catch (RuntimeException e) {
            FLog.w(TAG, "The encoder would not stop", e);
        }
        encoder.release();
        surface.release();
    }
}
