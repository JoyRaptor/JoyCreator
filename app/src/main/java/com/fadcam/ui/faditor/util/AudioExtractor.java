package com.fadcam.ui.faditor.util;

import android.content.Context;
import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaMuxer;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.FLog;
import com.fadcam.ui.faditor.waveform.DecodedSound;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Takes the sound out of a film as a file of its own, and reads how loud a sound is from moment to moment for the line
 * that is drawn of it. One thing at a time, off the main thread; the answers come on the main thread.
 */
public class AudioExtractor {

    private static final String TAG = "AudioExtractor";

    /** How long each number of a line stands for. Time over this is its place, whatever length a file claims to have. */
    public static final int WAVEFORM_WINDOW_MS = 20;

    /** 2: songs that were once misread are read again. */
    private static final int WAVEFORM_CACHE_VERSION = 2;
    private static final long WAIT_US = 10_000;

    public interface ExtractionCallback {
        /** @param durationMs how long it is, 0 when the file does not say */
        void onSuccess(@NonNull File outputFile, long durationMs);
        void onError(@NonNull Exception error);
    }

    public interface WaveformCallback {
        /** The loudest of every {@link #WAVEFORM_WINDOW_MS}, 0 to 255; empty when the file has no sound. */
        void onWaveformReady(@NonNull int[] waveform);
        void onError(@NonNull Exception error);
    }

    /** The film has no sound to take. */
    public static final class NoSound extends IOException {
        NoSound() { super("no sound in this file"); }
    }

    private interface Work<T> { T get() throws Exception; }

    private interface Told<T> { void with(T result); }

    private final Context context;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService worker = Executors.newSingleThreadExecutor();

    public AudioExtractor(@NonNull Context context) { this.context = context.getApplicationContext(); }

    /** The sound of a film as an .m4a, sample for sample as it was recorded. */
    public void extractAudio(@NonNull Uri film, @NonNull ExtractionCallback callback) {
        long[] length = {0};
        run(() -> {
            File sound = takeOut(film);
            length[0] = lengthOf(sound);
            return sound;
        }, sound -> callback.onSuccess(sound, length[0]), callback::onError);
    }

    /** The line of a sound. A long one takes minutes to read, so it is kept and the next time comes at once. */
    public void generateWaveform(@NonNull Uri sound, @NonNull WaveformCallback callback) {
        run(() -> {
            int[] line = kept(sound);
            if (line == null) {
                line = read(sound);
                keep(sound, line);
            }
            return line;
        }, callback::onWaveformReady, callback::onError);
    }

    /** What was asked for and has not begun is dropped. */
    public void shutdown() { worker.shutdownNow(); }

    private <T> void run(Work<T> work, Told<T> done, Told<Exception> failed) {
        worker.execute(() -> {
            try {
                T result = work.get();
                main.post(() -> done.with(result));
            } catch (Throwable t) {   // a broken file can even run out of memory: it costs its line, never the app
                FLog.e(TAG, "This sound could not be read", t);
                Exception e = t instanceof Exception ? (Exception) t : new RuntimeException(t);
                main.post(() -> failed.with(e));
            }
        });
    }

    /** Opens {@code x} on the first sound of a file. @return what it is, or null when there is none */
    @Nullable
    private MediaFormat open(MediaExtractor x, Uri file) throws IOException {
        x.setDataSource(context, file, null);
        for (int i = 0; i < x.getTrackCount(); i++) {
            MediaFormat track = x.getTrackFormat(i);
            String kind = track.getString(MediaFormat.KEY_MIME);
            if (kind == null || !kind.startsWith("audio/")) continue;
            x.selectTrack(i);
            return track;
        }
        return null;
    }

    // ── taking it out ──

    /** Into the app's own files, not its cache: a project plays this file from now on, and Android empties caches. */
    private File takeOut(Uri film) throws IOException {
        MediaExtractor from = new MediaExtractor();
        File out = null;
        MediaMuxer into = null;
        boolean whole = false;
        try {
            MediaFormat track = open(from, film);
            if (track == null) throw new NoSound();
            File dir = new File(context.getFilesDir(), "faditor_audio");
            dir.mkdirs();
            out = new File(dir, "audio_" + System.currentTimeMillis() + ".m4a");
            into = new MediaMuxer(out.getAbsolutePath(), MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
            int to = into.addTrack(track);
            into.start();
            ByteBuffer some = ByteBuffer.allocate(1 << 20);
            MediaCodec.BufferInfo about = new MediaCodec.BufferInfo();
            for (int size; (size = from.readSampleData(some, 0)) >= 0; from.advance()) {
                about.set(0, size, from.getSampleTime(), from.getSampleFlags());
                into.writeSampleData(to, some, about);
            }
            into.stop();
            whole = true;
            return out;
        } finally {
            from.release();
            if (into != null) try { into.release(); } catch (RuntimeException ignored) { }
            if (!whole && out != null) out.delete();   // a cut-off file is of no use to anyone
        }
    }

    private long lengthOf(File sound) {
        MediaExtractor x = new MediaExtractor();
        try {
            MediaFormat track = open(x, Uri.fromFile(sound));
            return track != null && track.containsKey(MediaFormat.KEY_DURATION) ? track.getLong(MediaFormat.KEY_DURATION) / 1000 : 0;
        } catch (IOException | RuntimeException e) {
            FLog.w(TAG, "The sound does not say how long it is", e);
            return 0;
        } finally {
            x.release();
        }
    }

    // ── its line ──

    /** The loudest moment of every window, set down as they come. */
    private static final class Line {
        private int[] peaks = new int[1024];
        private int length;

        void add(int window, int loud) {
            if (window >= peaks.length) peaks = Arrays.copyOf(peaks, Math.max(peaks.length * 2, window + 1));
            peaks[window] = Math.max(peaks[window], Math.min(255, loud * 255 / 32768));
            length = Math.max(length, window + 1);
        }

        int[] whole() { return Arrays.copyOf(peaks, Math.max(1, length)); }
    }

    private int[] read(Uri sound) throws IOException {
        MediaExtractor from = new MediaExtractor();
        MediaCodec decoder = null;
        try {
            MediaFormat track = open(from, sound);
            if (track == null) return new int[0];
            decoder = MediaCodec.createDecoderByType(track.getString(MediaFormat.KEY_MIME));
            decoder.configure(track, null, null, 0);
            decoder.start();
            DecodedSound heard = new DecodedSound(track);
            Line line = new Line();
            MediaCodec.BufferInfo about = new MediaCodec.BufferInfo();
            boolean fed = false;
            while (true) {
                if (!fed) fed = feed(from, decoder);
                int at = decoder.dequeueOutputBuffer(about, WAIT_US);
                if (at == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) heard.changed(decoder.getOutputFormat());
                if (at < 0) continue;
                ByteBuffer some = decoder.getOutputBuffer(at);
                if (some != null && about.size > 0) listen(heard, heard.read(some, about), about.presentationTimeUs / 1000.0, line);
                decoder.releaseOutputBuffer(at, false);
                if ((about.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) return line.whole();
            }
        } finally {
            if (decoder != null) {
                try { decoder.stop(); } catch (RuntimeException ignored) { }
                try { decoder.release(); } catch (RuntimeException ignored) { }
            }
            from.release();
        }
    }

    /** Gives the decoder the next piece, when it has room for one. True after the last. */
    private static boolean feed(MediaExtractor from, MediaCodec decoder) {
        int at = decoder.dequeueInputBuffer(WAIT_US);
        ByteBuffer room = at < 0 ? null : decoder.getInputBuffer(at);
        if (room == null) return false;
        int size = from.readSampleData(room, 0);
        if (size < 0) {
            decoder.queueInputBuffer(at, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
            return true;
        }
        decoder.queueInputBuffer(at, 0, size, from.getSampleTime(), 0);
        from.advance();
        return false;
    }

    /**
     * {@code ms} is the time the decoder itself gives these samples, asked again for every piece: counted from zero, the
     * silence a decoder begins with would push the whole line off what is heard, and a long one would drift.
     */
    private static void listen(DecodedSound heard, int samples, double ms, Line line) {
        double each = 1000.0 / heard.rate;
        for (int frame = 0, at = 0; at + heard.channels <= samples; frame++) {
            int loud = 0;
            for (int c = 0; c < heard.channels; c++) loud = Math.max(loud, Math.abs(heard.pcm[at++]));
            line.add((int) Math.max(0, (ms + frame * each) / WAVEFORM_WINDOW_MS), loud);
        }
    }

    /** The same line in no more than {@code most} numbers, none of its loud moments lost. */
    @NonNull
    public static int[] atMost(@NonNull int[] line, int most) {
        if (line.length <= most) return line;
        int[] less = new int[most];
        for (int i = 0; i < line.length; i++) {
            int at = (int) ((long) i * most / line.length);
            less[at] = Math.max(less[at], line[i]);
        }
        return less;
    }

    // ── keeping it ──

    /** Goes by the file's own address, size and date: a file that is replaced under its name is read again. */
    @NonNull
    private File waveformCacheFile(@NonNull Uri uri) {
        File f = "file".equals(uri.getScheme()) && uri.getPath() != null ? new File(uri.getPath()) : null;
        return new File(DurableCache.dir(context, "waveform_legacy"), Integer.toHexString(uri.toString().hashCode())
                + "_" + (f == null ? 0 : f.length()) + "_" + Long.toHexString(f == null ? 0 : f.lastModified()) + ".bin");
    }

    @Nullable
    private int[] kept(Uri sound) {
        File f = waveformCacheFile(sound);
        if (!f.exists()) return null;
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(new FileInputStream(f)))) {
            if (!DecodedSound.stillHolds(context, sound, f, in.readInt(), WAVEFORM_CACHE_VERSION, 1)) return null;
            int n = in.readInt();
            if (n < 0 || n > 20_000_000) return null;   // over 100 hours: not one of ours
            int[] line = new int[n];
            for (int i = 0; i < n; i++) line[i] = in.readUnsignedByte();
            return line;
        } catch (IOException | RuntimeException e) {
            FLog.w(TAG, "A kept line cannot be read; the sound is read again", e);
            return null;
        }
    }

    private void keep(Uri sound, int[] line) {
        try (DataOutputStream out = new DataOutputStream(new BufferedOutputStream(new FileOutputStream(waveformCacheFile(sound))))) {
            out.writeInt(WAVEFORM_CACHE_VERSION);
            out.writeInt(line.length);
            for (int loud : line) out.writeByte(loud);
        } catch (IOException e) {
            FLog.w(TAG, "The line could not be kept", e);
        }
    }
}
