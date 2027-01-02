package com.fadcam.vislab.audio;

import android.content.Context;
import android.media.AudioFormat;
import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.os.SystemClock;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * The maps of the songs the room plays ({@link SongMap}): each heard to its end once, on a background thread, much faster
 * than it plays. The last few are kept, so a song played again is known from its first note. (Studio has its own, made
 * with the rest of what it finds in a sound: {@code studio/SoundHits}.)
 */
public final class SongMaps {

    private static final String TAG = "VisSongMaps";
    private static final int KEEP = 4;

    /** A whole song: its map, and how long one turn of it is. */
    public static final class Known {
        @NonNull public final SongMap map;
        public final double seconds;

        Known(@NonNull SongMap map, double seconds) {
            this.map = map;
            this.seconds = seconds;
        }
    }

    private static final Map<String, Known> known = new LinkedHashMap<>(8, 0.75f, true);
    private static final Set<String> failed = new HashSet<>();
    /** The song being heard, or waiting to be; another one asked for takes its place. */
    @Nullable private static volatile String wanted;
    private static final ExecutorService worker = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "vislab-song-map");
        t.setPriority(Thread.MIN_PRIORITY);   // never at the cost of the sound or the picture
        return t;
    });

    private SongMaps() {}

    /**
     * The song of {@code player} if it is known; asked for the first time, it starts listening to it. Cheap: call it
     * each frame.
     *
     * @param key what the song is called here: its address
     */
    @Nullable
    public static Known of(@NonNull Context c, @NonNull String key, @NonNull SongPlayer player) {
        synchronized (known) {
            Known k = known.get(key);
            if (k != null || key.equals(wanted) || failed.contains(key)) return k;
            wanted = key;
        }
        Context app = c.getApplicationContext();
        SongPlayer.Opener opener = player.opener();
        worker.execute(() -> find(app, key, opener));
        return null;
    }

    /** Nobody needs {@code key} any more: stop listening to it, if it is not known yet. */
    public static void drop(@NonNull String key) {
        synchronized (known) {
            if (key.equals(wanted)) wanted = null;
        }
    }

    private static void find(@NonNull Context app, @NonNull String key, @NonNull SongPlayer.Opener opener) {
        synchronized (known) {
            if (known.containsKey(key)) {     // asked for again while it was being heard
                if (key.equals(wanted)) wanted = null;
                return;
            }
        }
        Known k = null;
        boolean broke = false;
        long t0 = SystemClock.uptimeMillis();
        try {
            k = listen(app, key, opener);
        } catch (IOException | RuntimeException e) {
            broke = true;
            Log.w(TAG, "could not hear the song ahead; it is known as it plays", e);
        }
        synchronized (known) {
            if (k != null) {
                known.put(key, k);
                while (known.size() > KEEP) {
                    java.util.Iterator<String> i = known.keySet().iterator();
                    i.next();
                    i.remove();
                }
                Log.i(TAG, String.format(java.util.Locale.ROOT, "heard %.1f s in %d ms", k.seconds, SystemClock.uptimeMillis() - t0));
            }
            if (broke) failed.add(key);
            if (key.equals(wanted)) wanted = null;
        }
    }

    /** Decodes all of it as fast as it goes; null when it was not wanted to the end. */
    @Nullable
    private static Known listen(@NonNull Context app, @NonNull String key, @NonNull SongPlayer.Opener opener) throws IOException {
        MediaExtractor ex = new MediaExtractor();
        MediaCodec codec = null;
        try {
            opener.open(app, ex);
            MediaFormat fmt = null;
            for (int i = 0; i < ex.getTrackCount() && fmt == null; i++) {
                MediaFormat f = ex.getTrackFormat(i);
                String mime = f.getString(MediaFormat.KEY_MIME);
                if (mime == null || !mime.startsWith("audio/")) continue;
                ex.selectTrack(i);
                fmt = f;
            }
            if (fmt == null) throw new IOException("no audio track");
            codec = MediaCodec.createDecoderByType(fmt.getString(MediaFormat.KEY_MIME));
            codec.configure(fmt, null, null, 0);
            codec.start();
            int rate = fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE), channels = Math.max(1, fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT));
            int encoding = AudioFormat.ENCODING_PCM_16BIT;
            MapMaker maker = new MapMaker();
            maker.sourceRate(rate);
            double seconds = 0;
            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            short[] pcm = new short[0];
            boolean fed = false;
            while (true) {
                if (!key.equals(wanted)) return null;
                if (!fed) {
                    int in = codec.dequeueInputBuffer(5000);
                    if (in >= 0) {
                        ByteBuffer b = codec.getInputBuffer(in);
                        int n = b == null ? -1 : ex.readSampleData(b, 0);
                        codec.queueInputBuffer(in, 0, Math.max(0, n), n < 0 ? 0 : ex.getSampleTime(),
                                n < 0 ? MediaCodec.BUFFER_FLAG_END_OF_STREAM : 0);
                        if (n < 0) fed = true;
                        else ex.advance();
                    }
                }
                int out = codec.dequeueOutputBuffer(info, 5000);
                if (out == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    MediaFormat of = codec.getOutputFormat();
                    rate = of.getInteger(MediaFormat.KEY_SAMPLE_RATE);
                    channels = Math.max(1, of.getInteger(MediaFormat.KEY_CHANNEL_COUNT));
                    encoding = of.containsKey(MediaFormat.KEY_PCM_ENCODING) ? of.getInteger(MediaFormat.KEY_PCM_ENCODING)
                            : AudioFormat.ENCODING_PCM_16BIT;
                    maker.sourceRate(rate);
                } else if (out >= 0) {
                    ByteBuffer ob = codec.getOutputBuffer(out);
                    if (ob != null && info.size > 0) {
                        ob.position(info.offset);
                        ob.limit(info.offset + info.size);
                        int n = info.size / PcmShorts.bytes(encoding);
                        if (pcm.length < n) pcm = new short[n];
                        PcmShorts.read(ob.order(ByteOrder.nativeOrder()), encoding, pcm, n);
                        for (int i = 0; i + channels <= n; i += channels) {
                            int sum = 0;
                            for (int c = 0; c < channels; c++) sum += pcm[i + c];
                            maker.add(sum / (32768f * channels));
                        }
                        seconds += n / channels / (double) rate;
                    }
                    codec.releaseOutputBuffer(out, false);
                    if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break;
                }
            }
            if (seconds <= 0) throw new IOException("no sound in it");
            return new Known(maker.done(), seconds);
        } finally {
            if (codec != null) {
                try {
                    codec.stop();
                } catch (RuntimeException ignored) {
                    // already stopped
                }
                codec.release();
            }
            ex.release();
        }
    }
}
