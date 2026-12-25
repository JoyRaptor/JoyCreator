package com.fadcam.media;

import android.content.Context;
import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaCodecList;
import android.media.MediaFormat;
import android.os.Build;
import android.os.Bundle;
import android.view.Surface;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.Constants;
import com.fadcam.FLog;
import com.fadcam.fadrec.RecordingGeometry;
import com.fadcam.fadrec.encoding.RecordingClock;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.function.LongUnaryOperator;

/** The film's pictures: what is drawn on {@link #surface} is made small and goes into the {@link TakeFilm}. */
public final class PictureMaker {
    private static final String TAG = "PictureMaker", AVC = MediaFormat.MIMETYPE_VIDEO_AVC;
    private static final String BETWEEN_WHOLE = "iframe_interval_s";
    private static final long LAST_MS = 10_000, NONE_CAME_MS = 1_500;
    /** A screen's film may be this much smaller when the phone cannot do better. */
    private static final float[] SMALLER = {1f, 0.9f, 0.8f, 0.7f, 0.6f, 0.5f};
    private static final int LEAST_SIDE = 320, LEAST_BITS = 500_000;

    /** The phone's own encoder would not make a film of this screen; it is not asked again while the app runs. */
    private static volatile boolean chipRefused;

    private final MediaCodec encoder;
    private final Surface surface;
    private final int w, h, fps, bits;
    @Nullable private EncoderOut out;
    private boolean gone;

    private PictureMaker(MediaCodec encoder, Surface surface, int w, int h, int fps, int bits) {
        this.encoder = encoder;
        this.surface = surface;
        this.w = w;
        this.h = h;
        this.fps = fps;
        this.bits = bits;
    }

    // ---- which encoder, and what is asked of it

    /**
     * For what a camera sees, in exactly this size.
     *
     * @param mime   what the person chose; a phone that cannot make it films in H.264
     * @param steady the same size every second, for a browser that is watching
     */
    @NonNull public static PictureMaker camera(@NonNull Context c, @NonNull String mime, int w, int h, int fps, int bits,
                                               boolean steady) throws IOException {
        for (String m : AVC.equals(mime) ? new String[]{AVC} : new String[]{mime, AVC}) {
            MediaFormat f = plain(c, m, w, h, fps, bits);
            f.setInteger(MediaFormat.KEY_BITRATE_MODE, steady ? MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_CBR
                    : MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_VBR);
            f.setFloat(MediaFormat.KEY_CAPTURE_RATE, fps);
            f.setInteger(MediaFormat.KEY_PRIORITY, 0);      // as it happens
            PictureMaker made = make(null, m, w, h, fps, bits, f);
            if (made != null) return made;
        }
        throw new IOException("This phone makes no film of " + w + " x " + h);
    }

    /** For what is on the screen: in its size if the phone can, else smaller in the same shape. {@link #width} tells. */
    @NonNull public static PictureMaker screen(@NonNull Context c, int w, int h, int fps, int bits) throws IOException {
        if (!chipRefused) {
            PictureMaker made = screen(c, null, w, h, 1f, fps, bits);
            if (made != null) return made;
            chipRefused = true;
        }
        String soft = soft();
        for (float part : SMALLER) {
            PictureMaker made = screen(c, soft, w, h, part, fps, bits);
            if (made != null) return made;
        }
        throw new IOException("This phone makes no film of a screen of " + w + " x " + h);
    }

    @Nullable private static PictureMaker screen(Context c, @Nullable String name, int w, int h, float part, int fps, int bits) {
        int across = side(w * part), down = side(h * part);
        int less = (int) Math.max(LEAST_BITS, (long) bits * across * down / Math.max(1L, (long) w * h));
        // The simplest kind of H.264, that everything plays. Android 11 and older refuse it said this way: then plainly.
        MediaFormat f = plain(c, AVC, across, down, fps, less);
        f.setInteger(MediaFormat.KEY_PROFILE, MediaCodecInfo.CodecProfileLevel.AVCProfileBaseline);
        f.setInteger(MediaFormat.KEY_BITRATE_MODE, MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_VBR);
        PictureMaker made = make(name, AVC, across, down, fps, less, f);
        return made != null ? made : make(name, AVC, across, down, fps, less, plain(c, AVC, across, down, fps, less));
    }

    private static int side(float length) { return Math.max(LEAST_SIDE, RecordingGeometry.wholeBlocks(Math.max(16, Math.round(length)))); }

    private static MediaFormat plain(Context c, String mime, int w, int h, int fps, int bits) {
        int between = 2;
        try {
            between = c.getSharedPreferences(Constants.PREFS_NAME, Context.MODE_PRIVATE).getInt(BETWEEN_WHOLE, between);
        } catch (ClassCastException e) {
            FLog.w(TAG, "Seconds between whole pictures: not a number");
        }
        MediaFormat f = MediaFormat.createVideoFormat(mime, w, h);
        f.setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface);
        f.setInteger(MediaFormat.KEY_BIT_RATE, bits);
        f.setInteger(MediaFormat.KEY_FRAME_RATE, fps);
        f.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, Math.max(1, Math.min(10, between)));
        return f;
    }

    /** Null when this encoder will not. @param name a certain one, or null for the phone's first choice */
    @Nullable private static PictureMaker make(@Nullable String name, String mime, int w, int h, int fps, int bits, MediaFormat f) {
        MediaCodec c = null;
        try {
            c = name != null ? MediaCodec.createByCodecName(name) : MediaCodec.createEncoderByType(mime);
            c.configure(f, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
            PictureMaker made = new PictureMaker(c, c.createInputSurface(), w, h, fps, bits);
            FLog.i(TAG, "Pictures of " + w + " x " + h + " by " + c.getName());
            return made;
        } catch (IOException | RuntimeException e) {
            FLog.w(TAG, (name == null ? mime : name) + " makes no " + w + " x " + h + " as asked: " + e.getMessage());
            if (c != null) c.release();
            return null;
        }
    }

    /** An encoder that is a program and not a chip: slower, and it takes nearly any size. */
    private static String soft() {
        for (MediaCodecInfo i : new MediaCodecList(MediaCodecList.ALL_CODECS).getCodecInfos()) {
            if (!i.isEncoder()) continue;
            String name = i.getName();
            boolean soft = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q ? i.isSoftwareOnly()
                    : name.startsWith("OMX.google.") || name.startsWith("c2.android.");
            if (!soft) continue;
            for (String type : i.getSupportedTypes()) if (AVC.equalsIgnoreCase(type)) return name;
        }
        return "OMX.google.h264.encoder";
    }

    // ---- at work

    /** Where the film's pictures are drawn. */
    @NonNull public Surface surface() { return surface; }

    public int width() { return w; }

    public int height() { return h; }

    /** @param when the time in the film for the time a picture was drawn with, in microseconds; -1 leaves it out */
    public void start(@NonNull TakeFilm film, @NonNull LongUnaryOperator when) {
        encoder.start();
        out = new EncoderOut("FilmPictures", encoder, new EncoderOut.Into() {
            private boolean hole;

            @Override public void format(@NonNull MediaFormat f) {
                if (!f.containsKey(MediaFormat.KEY_FRAME_RATE)) f.setInteger(MediaFormat.KEY_FRAME_RATE, fps);
                if (!f.containsKey(MediaFormat.KEY_BIT_RATE)) f.setInteger(MediaFormat.KEY_BIT_RATE, bits);
                film.pictureIs(f);
            }

            @Override public void piece(@NonNull ByteBuffer data, @NonNull MediaCodec.BufferInfo info) {
                cc.joycreator.remote.WholePicture.serve(encoder);
                long at = when.applyAsLong(info.presentationTimeUs);
                boolean whole = (info.flags & MediaCodec.BUFFER_FLAG_KEY_FRAME) != 0;
                if (at < 0) {
                    hole = true;        // what follows can be shown only from a whole picture on
                } else if (hole && !whole) {
                    askWhole();
                } else {
                    hole = false;
                    info.presentationTimeUs = at;
                    film.add(true, data, info);
                }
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

    /** Takes no pictures for a while. For whoever cannot leave out drawing them. */
    public void rest(boolean on) { RecordingClock.rest(encoder, on); }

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

    /** Also wakes a thread that waits for the encoder to take its picture. */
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
