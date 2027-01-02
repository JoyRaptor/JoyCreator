package com.fadcam.services;

import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.os.SystemClock;
import android.util.Log;

import com.fadcam.media.MicReader;

import java.io.File;
import java.nio.ByteOrder;
import java.nio.ShortBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * CAP-soundafterhole: a soft hum in place of the microphone's sound, with a loud beep at each moment the test asks for. Like a
 * microphone it keeps one second and throws the rest away. {@link #in} says where Android's own reader and decoder find the beeps.
 */
final class Beeps implements MicReader.Feed {
    private static final int LOUD = 12_000, LONG_MS = 300;
    private final List<Long> beeps = new CopyOnWriteArrayList<>();
    private long t0, given;
    private byte[] soft, loud;

    private static byte[] second(int bytes, int frame, int high) {
        byte[] b = new byte[bytes];
        for (int i = 0; i < bytes; i += 2) {
            short s = (short) (Math.sin((i / frame) * 2 * Math.PI * 440 * frame / bytes) * high);
            b[i] = (byte) s;
            b[i + 1] = (byte) (s >> 8);
        }
        return b;
    }

    /** One begins this many milliseconds from now. Gives the moment, on {@code elapsedRealtime}. */
    long in(long ms) {
        long at = SystemClock.elapsedRealtime() + ms;
        beeps.add(at);
        return at;
    }

    @Override public synchronized int give(byte[] out, int at, int room, int bytesPerSecond, int frame) {
        long now = SystemClock.elapsedRealtime();
        if (t0 == 0) t0 = now;
        long due = (now - t0) * bytesPerSecond / 1000;
        if (due - given > bytesPerSecond) given = (due - bytesPerSecond / 10) / frame * frame;     // nobody was listening
        int n = (int) Math.min(room, due - given);
        n -= n % frame;
        int rate = bytesPerSecond / frame;
        if (soft == null || soft.length != bytesPerSecond) {
            soft = second(bytesPerSecond, frame, 200);
            loud = second(bytesPerSecond, frame, LOUD);
        }
        // Copied, 5 ms at a time: made one by one they cost the sound's own thread more time than it has
        for (int i = 0, step = rate / 200 * frame; i < n; ) {
            long ms = t0 + (given + i) / frame * 1000 / rate;
            boolean beep = false;
            for (long b : beeps) beep |= ms >= b && ms < b + LONG_MS;
            int from = (int) ((given + i) % bytesPerSecond), many = Math.min(Math.min(step, n - i), bytesPerSecond - from);
            System.arraycopy(beep ? loud : soft, from, out, at + i, many);
            i += many;
        }
        given += Math.max(0, n);
        return Math.max(0, n);
    }

    /** When each beep begins, in seconds of the film. */
    static List<Double> in(File film) throws Exception {
        List<Double> out = new ArrayList<>();
        MediaExtractor x = new MediaExtractor();
        MediaCodec c = null;
        double last = -10;
        try {
            x.setDataSource(film.getAbsolutePath());
            for (int i = 0; i < x.getTrackCount() && c == null; i++) {
                MediaFormat f = x.getTrackFormat(i);
                String mime = f.getString(MediaFormat.KEY_MIME);
                if (mime == null || !mime.startsWith("audio/")) continue;
                x.selectTrack(i);
                c = MediaCodec.createDecoderByType(mime);
                c.configure(f, null, null, 0);
                c.start();
            }
            if (c == null) return out;
            MediaCodec.BufferInfo b = new MediaCodec.BufferInfo();
            boolean all = false;
            long end = SystemClock.elapsedRealtime() + 60_000;
            while ((b.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) == 0 && SystemClock.elapsedRealtime() < end) {
                int in = all ? -1 : c.dequeueInputBuffer(10_000);
                if (in >= 0) {
                    int n = x.readSampleData(c.getInputBuffer(in), 0);
                    all = n < 0;
                    c.queueInputBuffer(in, 0, Math.max(0, n), Math.max(0, x.getSampleTime()), all ? MediaCodec.BUFFER_FLAG_END_OF_STREAM : 0);
                    x.advance();
                }
                int got = c.dequeueOutputBuffer(b, 10_000);
                if (got < 0) continue;
                ShortBuffer s = c.getOutputBuffer(got).order(ByteOrder.nativeOrder()).asShortBuffer();
                for (int i = b.offset / 2; i < (b.offset + b.size) / 2; i += 5) {
                    if (Math.abs((int) s.get(i)) < LOUD / 2) continue;
                    double at = b.presentationTimeUs / 1e6;      // a block is 0.02 s long: near enough
                    if (at - last > 0.5) out.add(at);
                    last = at;
                    break;
                }
                c.releaseOutputBuffer(got, false);
            }
        } finally {
            if (c != null) c.release();
            x.release();
        }
        Log.i("SoundHole", film.getName() + ": beeps at " + out);
        return out;
    }
}
