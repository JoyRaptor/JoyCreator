package com.fadcam.ui.faditor.audio.live;

import android.content.Context;
import android.net.Uri;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Process;
import android.os.SystemClock;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.OptIn;
import androidx.media3.common.MediaItem;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.exoplayer.source.MediaSource;
import androidx.media3.transformer.PieceReader;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;

/** The readers of the preview's lanes: a piece is given to one that comes by its place anyway, or a new one is opened. */
@OptIn(markerClass = UnstableApi.class)
final class SourceReaders {
    /** A reader nobody needs is kept this long while it plays, the next piece may carry on; and all along while it rests. */
    private static final long KEPT_MS = 2_000;
    private static final int MOST = 8;
    private static final long SLEEP_MS = 2_500;

    private final Context context;
    private final MediaSource.Factory sources;
    private final Handler open, read;
    /**
     * The threads that decode, a lane each. Every step of a decoder is a question to Android and a wait for the answer: from one
     * thread the lanes waited for each other, and on a busy little phone none of them kept up (2 GB emulator, 12-23).
     */
    private final HandlerThread[] decode = new HandlerThread[4];
    private final List<Reader> readers = new ArrayList<>();   // the thread that hands out
    private volatile int count;
    private volatile boolean resting = true;
    /** How long opening takes here, from asking to the first sound. */
    private final OpeningTime opens = new OpeningTime();
    private int opened;

    /** @param open makes and releases readers; {@code read} hands the pieces out */
    SourceReaders(@NonNull Context context, @NonNull MediaSource.Factory sources, @NonNull Handler open, @NonNull Handler read) {
        this.context = context;
        this.sources = sources;
        this.open = open;
        this.read = read;
        for (int i = 0; i < decode.length; i++) (decode[i] = new HandlerThread("lane-read-" + i, Process.THREAD_PRIORITY_AUDIO)).start();
    }

    /** The thread with the fewest readers. */
    private int leastBusy() {
        int[] n = new int[decode.length];
        for (Reader r : readers) n[r.thread]++;
        int best = 0;
        for (int i = 1; i < n.length; i++) if (n[i] < n[best]) best = i;
        return best;
    }

    /** Nothing plays: what has been opened for the place the playhead rests at is kept for Play. */
    void rest(boolean now) {
        resting = now;
        read.removeCallbacks(sleep);
        if (now) read.postDelayed(sleep, SLEEP_MS);
        else read.post(() -> {
            for (Reader r : readers) {
                r.sleep(false);
                r.idleSince = 0;   // the time it was kept for this does not count against it
            }
            tidy();
        });
    }

    /** At rest and everything read: the readers sleep, or they would look for work a hundred times a second. */
    private final Runnable sleep = this::sleepWhenRead;

    private void sleepWhenRead() {
        boolean more = false;
        for (Reader r : readers) {
            if (!r.heard && !r.run.over() || r.run.room(16_384)) more = true;   // still reading
            else r.sleep(true);
        }
        if (more && resting) read.postDelayed(sleep, 1_000);
    }

    /** Decoders open now. */
    int count() { return count; }

    int opened() { return opened; }

    float opensInMs() { return opens.plain(); }

    /** What it takes to open {@code uri} at {@code atMs}, in ms. */
    float opensInMs(@NonNull Uri uri, long atMs) { return opens.of(uri.toString(), atMs); }

    void give(@NonNull Uri uri, @NonNull SourceRun.Feed feed) { read.post(() -> giveNow(uri, feed)); }

    void take(@NonNull SourceRun.Feed feed) { read.post(() -> { for (Reader r : readers) r.run.remove(feed); }); }

    private void giveNow(Uri uri, SourceRun.Feed feed) {
        if (feed.full()) return;
        Reader best = null;
        for (Reader r : readers) if (r.uri.equals(uri) && r.run.idle() && r.run.reaches(feed.fromUs()) && (best == null || r.run.reaches(feed.fromUs()))) best = r;
        if (best == null) best = new Reader(uri, feed.fromUs());
        best.idleSince = 0;
        best.run.add(feed);
        best.sleep(false);
        if (resting) {
            read.removeCallbacks(sleep);
            read.postDelayed(sleep, SLEEP_MS);
        }
        tidy();
    }

    private final Runnable tidy = this::tidy;

    /** Lets go of readers nobody has needed for a while, and of the ones at their end. */
    private void tidy() {
        read.removeCallbacks(tidy);
        long now = SystemClock.elapsedRealtime();
        boolean again = false;
        for (Reader r : new ArrayList<>(readers)) {
            if (!r.run.idle()) { r.idleSince = 0; again = true; continue; }
            if (r.idleSince == 0) r.idleSince = now;
            if (r.run.over() || (resting ? readers.size() > MOST : now - r.idleSince > KEPT_MS)) r.letGo();
            else again = true;
        }
        count = readers.size();
        if (again && !resting) read.postDelayed(tidy, 500);
    }

    /** For the log: what each reader has done. */
    void tell() {
        read.post(() -> {
            StringBuilder s = new StringBuilder();
            for (Reader r : readers) {
                PieceReader p = r.reader;
                s.append("\n  ").append(r.uri.getLastPathSegment()).append(r.run.idle() ? " idle" : " busy").append(r.asleep ? " asleep" : "").append(", from ").append(r.fromUs / 1000)
                        .append(" at ").append(r.run.atUs() / 1000).append(" ms, open ").append(SystemClock.elapsedRealtime() - r.askedAt).append(" ms; ").append(p == null ? "opening" : p.report());
            }
            com.fadcam.FLog.d("SourceReaders", "readers" + s);
        });
    }

    void close() {
        read.post(() -> {
            for (Reader r : new ArrayList<>(readers)) r.letGo();
            open.post(() -> { for (HandlerThread t : decode) t.quitSafely(); });   // after the last one is released
        });
    }

    private final class Reader implements PieceReader.Sink {
        final Uri uri;
        final long fromUs, askedAt = SystemClock.elapsedRealtime();
        final SourceRun run;
        final int thread;
        long idleSince;
        volatile boolean gone, heard;
        @Nullable private volatile PieceReader reader;   // opening thread
        private byte[] pcm = new byte[0];
        private int channels;

        Reader(Uri uri, long fromUs) {
            this.uri = uri;
            this.fromUs = fromUs;
            run = new SourceRun(fromUs);
            thread = leastBusy();
            readers.add(this);
            count = readers.size();
            opened++;
            open.post(() -> {
                if (gone) return;
                try {
                    MediaItem item = new MediaItem.Builder().setUri(uri).setClippingConfiguration(
                            new MediaItem.ClippingConfiguration.Builder().setStartPositionUs(fromUs)
                                    // an end, far beyond the file's: without one the decoder is told of the padding at the end of an MP3 and
                                    // holds back that much, and every sound of it was 12 or 20 ms late
                                    .setEndPositionUs(fromUs + 48L * 3_600_000_000L).build()).build();
                    reader = new PieceReader(context, item, sources, open.getLooper(), decode[thread].getLooper(), this);
                    if (asleep) reader.sleep(true);
                } catch (RuntimeException e) { end(e); }
            });
        }

        @Override public void format(int rate, int channels) {
            this.channels = channels;
            run.format(rate, channels);
        }

        @Override public boolean room(int bytes) { return !gone && run.room(bytes); }

        @Override public void sound(@NonNull ByteBuffer b, long us) {
            if (!heard) {
                heard = true;
                opens.took(uri.toString(), fromUs / 1000, SystemClock.elapsedRealtime() - askedAt);
            }
            int n = b.remaining();
            if (pcm.length < n) pcm = new byte[n];
            b.get(pcm, 0, n);
            run.sound(pcm, n / (channels * 2), fromUs + us);
        }

        @Override public void end(@Nullable Exception trouble) {
            run.end(trouble);
        }

        private volatile boolean asleep;

        void sleep(boolean now) {
            if (asleep == now) return;
            asleep = now;
            open.post(() -> { if (reader != null) reader.sleep(asleep); });
        }

        void letGo() {
            gone = true;
            readers.remove(this);
            run.end(null);
            open.post(() -> {
                if (reader != null) reader.release();
                reader = null;
            });
        }
    }
}
