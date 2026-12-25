package com.fadcam.media;

import android.media.MediaFormat;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.OptIn;
import androidx.annotation.VisibleForTesting;
import androidx.media3.common.C;
import androidx.media3.common.ColorInfo;
import androidx.media3.common.Format;
import androidx.media3.common.MimeTypes;
import androidx.media3.common.util.UnstableApi;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** What an encoder says of its track, in the words the film file is written with. */
@OptIn(markerClass = UnstableApi.class)
final class FilmFormats {

    private FilmFormats() { }

    static boolean isPicture(@NonNull MediaFormat f) {
        String mime = f.getString(MediaFormat.KEY_MIME);
        return mime != null && mime.startsWith("video/");
    }

    /** @param turn how a player turns the pictures; 0 leaves what the encoder says */
    @NonNull static Format of(@NonNull MediaFormat f, int turn) {
        String mime = f.getString(MediaFormat.KEY_MIME);
        Format.Builder to = new Format.Builder().setSampleMimeType(mime);
        if (f.containsKey(MediaFormat.KEY_BIT_RATE)) to.setAverageBitrate(f.getInteger(MediaFormat.KEY_BIT_RATE));
        return (isPicture(f) ? picture(f, mime, turn, to) : sound(f, mime, to)).build();
    }

    private static Format.Builder picture(MediaFormat f, String mime, int turn, Format.Builder to) {
        if (f.containsKey(MediaFormat.KEY_WIDTH)) to.setWidth(f.getInteger(MediaFormat.KEY_WIDTH));
        if (f.containsKey(MediaFormat.KEY_HEIGHT)) to.setHeight(f.getInteger(MediaFormat.KEY_HEIGHT));
        if (f.containsKey(MediaFormat.KEY_FRAME_RATE)) to.setFrameRate(rate(f));
        if (turn != 0) to.setRotationDegrees(turn);
        else if (f.containsKey(MediaFormat.KEY_ROTATION)) to.setRotationDegrees(f.getInteger(MediaFormat.KEY_ROTATION));
        ColorInfo colour = colour(f);
        if (colour != null) to.setColorInfo(colour);

        List<byte[]> setup = new ArrayList<>();
        for (String part : new String[]{"csd-0", "csd-1"}) {
            ByteBuffer b = f.containsKey(part) ? f.getByteBuffer(part) : null;
            if (b == null) continue;
            b = b.duplicate();
            byte[] bytes = new byte[b.remaining()];
            b.get(bytes);
            setup.add(bytes);
        }
        if (!setup.isEmpty()) to.setInitializationData(setup);

        // A film file must name its codec; what players really go by is the setup above.
        if (MimeTypes.VIDEO_H265.equals(mime)) to.setCodecs("hev1.1.6.L150.B0");
        else if (MimeTypes.VIDEO_H264.equals(mime)) to.setCodecs("avc1.42001E");
        return to;
    }

    /** An encoder may keep its rate as either kind of number. */
    private static float rate(MediaFormat f) {
        try {
            return f.getFloat(MediaFormat.KEY_FRAME_RATE);
        } catch (ClassCastException e) {
            return f.getInteger(MediaFormat.KEY_FRAME_RATE);
        }
    }

    /** Some players show a black picture, or the wrong colours, when a film does not say these. */
    @Nullable private static ColorInfo colour(MediaFormat f) {
        int space = whole(f, MediaFormat.KEY_COLOR_STANDARD), range = whole(f, MediaFormat.KEY_COLOR_RANGE),
                curve = whole(f, MediaFormat.KEY_COLOR_TRANSFER);
        if (space < 0 && range < 0 && curve < 0) return null;
        ColorInfo.Builder to = new ColorInfo.Builder();
        switch (space) {
            case MediaFormat.COLOR_STANDARD_BT709: to.setColorSpace(C.COLOR_SPACE_BT709); break;
            case MediaFormat.COLOR_STANDARD_BT601_PAL:
            case MediaFormat.COLOR_STANDARD_BT601_NTSC: to.setColorSpace(C.COLOR_SPACE_BT601); break;
            case MediaFormat.COLOR_STANDARD_BT2020: to.setColorSpace(C.COLOR_SPACE_BT2020); break;
            default: break;
        }
        if (range >= 0) to.setColorRange(range == MediaFormat.COLOR_RANGE_FULL ? C.COLOR_RANGE_FULL : C.COLOR_RANGE_LIMITED);
        switch (curve) {
            case MediaFormat.COLOR_TRANSFER_SDR_VIDEO: to.setColorTransfer(C.COLOR_TRANSFER_SDR); break;
            case MediaFormat.COLOR_TRANSFER_ST2084: to.setColorTransfer(C.COLOR_TRANSFER_ST2084); break;
            case MediaFormat.COLOR_TRANSFER_HLG: to.setColorTransfer(C.COLOR_TRANSFER_HLG); break;
            default: break;
        }
        return to.build();
    }

    private static int whole(MediaFormat f, String key) {
        return f.containsKey(key) ? f.getInteger(key) : -1;
    }

    private static Format.Builder sound(MediaFormat f, String mime, Format.Builder to) {
        int rate = 48_000, channels = 2;
        if (f.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) to.setChannelCount(channels = f.getInteger(MediaFormat.KEY_CHANNEL_COUNT));
        if (f.containsKey(MediaFormat.KEY_SAMPLE_RATE)) to.setSampleRate(rate = f.getInteger(MediaFormat.KEY_SAMPLE_RATE));
        if (MimeTypes.AUDIO_AAC.equals(mime)) {
            // Made here: some encoders' own setup has more in it than a player can read.
            to.setInitializationData(Collections.singletonList(aacSetup(rate, channels)));
            to.setCodecs("mp4a.40.2");
        }
        return to;
    }

    private static final int[] AAC_RATES =
            {96000, 88200, 64000, 48000, 44100, 32000, 24000, 22050, 16000, 12000, 11025, 8000, 7350};

    /** Five bits for the kind (2, plain AAC), four for the rate's place in the list, four for the channels. */
    @VisibleForTesting @NonNull static byte[] aacSetup(int rate, int channels) {
        int most = Math.min(channels, 2);
        for (int i = 0; i < AAC_RATES.length; i++) {
            if (AAC_RATES[i] == rate) {
                int bits = 2 << 11 | i << 7 | most << 3;
                return new byte[]{(byte) (bits >> 8), (byte) bits};
            }
        }
        long bits = 2L << 35 | 15L << 31 | (long) (rate & 0xFFFFFF) << 7 | most << 3;   // not in the list: spelled out
        byte[] out = new byte[5];
        for (int i = 0; i < 5; i++) out[i] = (byte) (bits >> 32 - 8 * i);
        return out;
    }
}
