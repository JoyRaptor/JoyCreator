package com.fadcam.ui.faditor.export;

import android.content.Context;
import android.content.SharedPreferences;
import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaFormat;
import android.os.Build;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;

import com.arthenica.ffmpegkit.FFmpegKit;
import com.arthenica.ffmpegkit.FFmpegSession;
import com.arthenica.ffmpegkit.ReturnCode;
import com.fadcam.FLog;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.util.concurrent.ConcurrentHashMap;

/**
 * How many samples of its own this phone's AAC encoder puts in front of a sound (AUD-late). Phones differ and few say, so a
 * short burst goes through the very encoder the export will use, FFmpeg plays it back, and where the burst comes out is the
 * answer. Done once for each encoder and layout, then remembered until the phone's software changes. 0 = could not tell: the
 * export then goes on as it always did.
 */
public final class EncoderDelay {
    private static final String TAG = "EncoderDelay";
    private static final ConcurrentHashMap<String, Integer> KNOWN = new ConcurrentHashMap<>();

    private EncoderDelay() {}

    /**
     * What is known already, without measuring: a recorder that is about to begin has no time for that. Android's own encoder
     * is the same on every phone; another one is known once an export measured it; else 0.
     */
    public static int known(@Nullable Context app, @NonNull String encoder, int rate, int channels) {
        if (encoder.contains(".android.aac") || encoder.contains(".google.aac")) return 2048;
        String key = encoder + "|" + rate + "|" + channels + "|" + Build.VERSION.INCREMENTAL;
        Integer had = KNOWN.get(key);
        return had != null ? had : app == null ? 0 : Math.max(0, app.getSharedPreferences("encoder_delay", Context.MODE_PRIVATE).getInt(key, 0));
    }

    @WorkerThread
    static synchronized int of(@NonNull Context app, @NonNull String encoder, int rate, int channels, int bitrate) {
        // An emulator on a PC chip cannot run our FFmpeg (ARM code): it does not fail there, it takes the whole export down
        // with it. Its encoder is Android's own, whose run-up is known (the Note 9 has the same one).
        if (Build.SUPPORTED_ABIS.length > 0 && Build.SUPPORTED_ABIS[0].startsWith("x86")) return encoder.contains(".android.aac") || encoder.contains(".google.aac") ? 2048 : 0;
        String key = encoder + "|" + rate + "|" + channels + "|" + Build.VERSION.INCREMENTAL;
        Integer had = KNOWN.get(key);
        if (had != null) return had;
        SharedPreferences kept = app.getSharedPreferences("encoder_delay", Context.MODE_PRIVATE);
        int d = kept.getInt(key, -1);
        if (d < 0) {
            long t = System.nanoTime();
            try {
                d = measure(app, encoder, rate, channels, bitrate);
            } catch (Throwable e) {   // FFmpegKit throws a bare Error where its library cannot load; no export may stop for this
                FLog.w(TAG, "could not measure " + key + ": " + e);
                d = 0;
            }
            FLog.i(TAG, key + ": " + d + " samples (" + (d * 1000L / rate) + " ms), found in " + (System.nanoTime() - t) / 1_000_000 + " ms");
            if (d > 0) kept.edit().putInt(key, d).apply();
        }
        KNOWN.put(key, d);
        return d;
    }

    private static int measure(Context app, String encoder, int rate, int channels, int bitrate) throws Exception {
        File aac = File.createTempFile("enc-delay-", ".aac", app.getCacheDir()), pcm = new File(aac.getPath() + ".pcm");
        try {
            short[] sent = RunUp.burst();
            try (FileOutputStream out = new FileOutputStream(aac)) { out.write(encode(encoder, sent, rate, channels, bitrate)); }
            FFmpegSession s = FFmpegKit.executeWithArguments(new String[]{"-nostdin", "-v", "error", "-y", "-f", "aac", "-i", aac.getPath(),
                    "-af", "pan=mono|c0=c0", "-f", "s16le", pcm.getPath()});
            if (!ReturnCode.isSuccess(s.getReturnCode())) throw new IllegalStateException("FFmpeg " + s.getReturnCode());
            short[] heard = new short[(int) (pcm.length() / 2)];
            ByteBuffer.wrap(Files.readAllBytes(pcm.toPath())).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(heard);
            return RunUp.find(sent, heard);
        } finally {
            aac.delete();
            pcm.delete();
        }
    }

    /** {@code mono} on every channel through the phone's encoder, as an ADTS stream (each packet with its own header). */
    private static byte[] encode(String encoder, short[] mono, int rate, int channels, int bitrate) throws Exception {
        MediaFormat f = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, rate, channels);
        f.setInteger(MediaFormat.KEY_BIT_RATE, bitrate);
        f.setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC);
        MediaCodec c = MediaCodec.createByCodecName(encoder);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try {
            c.configure(f, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
            c.start();
            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            int at = 0;
            boolean said = false;
            long until = System.nanoTime() + 3_000_000_000L;
            while (System.nanoTime() < until) {
                int in = said ? -1 : c.dequeueInputBuffer(5_000);
                if (in >= 0) {
                    ByteBuffer b = c.getInputBuffer(in);
                    b.clear();
                    int n = Math.min(b.remaining() / 2 / channels, mono.length - at);
                    b.order(ByteOrder.nativeOrder());
                    for (int i = 0; i < n; i++) for (int ch = 0; ch < channels; ch++) b.putShort(mono[at + i]);
                    said = n == 0;
                    c.queueInputBuffer(in, 0, n * 2 * channels, at * 1_000_000L / rate, said ? MediaCodec.BUFFER_FLAG_END_OF_STREAM : 0);
                    at += n;
                }
                int o = c.dequeueOutputBuffer(info, 5_000);
                if (o < 0) continue;
                if (info.size > 0 && (info.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                    byte[] p = new byte[info.size];
                    ByteBuffer b = c.getOutputBuffer(o);
                    b.position(info.offset);
                    b.get(p);
                    out.write(RunUp.adts(p.length, rate, channels));
                    out.write(p);
                }
                c.releaseOutputBuffer(o, false);
                if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break;
            }
            c.stop();
        } finally {
            c.release();
        }
        return out.toByteArray();
    }
}
