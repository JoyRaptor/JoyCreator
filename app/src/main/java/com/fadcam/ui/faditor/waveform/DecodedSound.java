package com.fadcam.ui.faditor.waveform;

import android.content.Context;
import android.media.AudioFormat;
import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.net.Uri;

import androidx.annotation.NonNull;

import com.fadcam.FLog;
import com.fadcam.vislab.audio.PcmShorts;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * What a sound decoder gives, as 16-bit samples. Its own word counts, not the file's header: 24-bit and float recordings
 * come out as they are, and an HE-AAC song can come out at twice the rate its header names. Read as plain 16-bit at the
 * header's rate they were noise, or half as fast (12-24).
 */
public final class DecodedSound {
    public int rate, channels;
    private int encoding = AudioFormat.ENCODING_PCM_16BIT;
    /** The samples of the last {@link #read}, channel by channel. */
    @NonNull public short[] pcm = new short[4096];

    public DecodedSound(@NonNull MediaFormat track) {
        rate = track.getInteger(MediaFormat.KEY_SAMPLE_RATE);
        channels = track.containsKey(MediaFormat.KEY_CHANNEL_COUNT) ? Math.max(1, track.getInteger(MediaFormat.KEY_CHANNEL_COUNT)) : 1;
    }

    /** The decoder said what it gives ({@link MediaCodec#INFO_OUTPUT_FORMAT_CHANGED}). True when the rate is another. */
    public boolean changed(@NonNull MediaFormat out) {
        int was = rate;
        if (out.containsKey(MediaFormat.KEY_SAMPLE_RATE)) rate = out.getInteger(MediaFormat.KEY_SAMPLE_RATE);
        if (out.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) channels = Math.max(1, out.getInteger(MediaFormat.KEY_CHANNEL_COUNT));
        encoding = out.containsKey(MediaFormat.KEY_PCM_ENCODING) ? out.getInteger(MediaFormat.KEY_PCM_ENCODING) : AudioFormat.ENCODING_PCM_16BIT;
        return rate != was;
    }

    /** The buffer's samples into {@link #pcm}; how many. */
    public int read(@NonNull ByteBuffer b, @NonNull MediaCodec.BufferInfo info) {
        b.limit(info.offset + info.size);
        b.position(info.offset);
        int n = info.size / PcmShorts.bytes(encoding);
        if (pcm.length < n) pcm = new short[n];
        PcmShorts.read(b.order(ByteOrder.LITTLE_ENDIAN), encoding, pcm, n);
        return n;
    }

    /**
     * True for a sound the app may have read wrongly before 12-24 (as noise, or at another speed): what it kept of one is
     * made again. MP3, Ogg and AAC at a usual rate were always read right, and an hour of those is not read twice.
     */
    static boolean onceMisread(@NonNull MediaFormat track) {
        String mime = track.getString(MediaFormat.KEY_MIME);
        int rate = track.containsKey(MediaFormat.KEY_SAMPLE_RATE) ? track.getInteger(MediaFormat.KEY_SAMPLE_RATE) : 0;
        boolean plain = "audio/mpeg".equals(mime) || "audio/mp4a-latm".equals(mime) || "audio/opus".equals(mime) || "audio/vorbis".equals(mime);
        return !plain || rate <= 24000 || he(track);   // (an HE-AAC song may name half its rate, 24000 at most)
    }

    /** Whether an AAC sound says of itself that it is HE-AAC (its first five bits: 5, or 29 with one channel standing for two). */
    private static boolean he(@NonNull MediaFormat track) {
        ByteBuffer own = track.getByteBuffer("csd-0");
        if (!"audio/mp4a-latm".equals(track.getString(MediaFormat.KEY_MIME)) || own == null || own.remaining() == 0) return false;
        int kind = (own.get(own.position()) & 0xff) >> 3;
        return kind == 5 || kind == 29;
    }

    /** The same of the sound at {@code uri}. Throws when it cannot be opened. */
    static boolean onceMisread(@NonNull Context c, @NonNull Uri uri) throws IOException {
        MediaExtractor x = new MediaExtractor();
        try {
            x.setDataSource(c, uri, null);
            for (int i = 0; i < x.getTrackCount(); i++) {
                String mime = x.getTrackFormat(i).getString(MediaFormat.KEY_MIME);
                if (mime != null && mime.startsWith("audio/")) return onceMisread(x.getTrackFormat(i));
            }
            return false;
        } finally {
            x.release();
        }
    }

    /**
     * Whether what was kept of {@code uri} in {@code f} (its first number says which version made it) still holds. An earlier
     * version's is marked as this one's when the sound was one it read right, so that is asked once.
     */
    public static boolean stillHolds(@NonNull Context c, @NonNull Uri uri, @NonNull File f, int version, int now, int earlier) {
        if (version == now) return true;
        if (version != earlier) return false;
        try {
            if (onceMisread(c, uri)) return false;
            try (RandomAccessFile r = new RandomAccessFile(f, "rw")) { r.writeInt(now); }
        } catch (IOException | RuntimeException e) {
            FLog.w("DecodedSound", "the song cannot be looked at now; what was kept of it stays", e);
        }
        return true;
    }
}
