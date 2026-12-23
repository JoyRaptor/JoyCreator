package com.fadcam.ui.faditor.audio.live;

import java.util.ArrayDeque;
import java.util.ArrayList;

/**
 * One reader running on through a recording, and the pieces cut from it: a lane's pieces mostly carry on where the one before
 * ended, or a little further (a silence was cut out), so the file is opened once and not for every piece. Each piece gets
 * exactly what the export gives it: from the sample nearest its in-point, by the times in the file, and on from there.
 * One thread reads, another hands the pieces out: each call has it for itself.
 */
final class SourceRun {
    /** How much of a recording is read past rather than opened again. */
    static final long PASS_US = 3_000_000;

    interface Feed {
        /** Where in the recording it begins. */
        long fromUs();

        /** It wants no more. */
        boolean full();

        /** Whether so many bytes fit now. */
        boolean room(int bytes);

        /** What it will get; once, before the first {@link #take}. */
        void begins(int rate, int channels);

        /** @return how many frames it took of {@code frames} (fewer: it wants no more) */
        int take(byte[] pcm, int fromFrame, int frames);

        /** The recording is over, or cannot be read further ({@code trouble}). */
        void over(Exception trouble);
    }

    /**
     * How much of what was read is kept. A piece is read a quarter of a second past its end, for steps that look ahead, and the
     * next one begins at that end: without this every touching piece was too late for the reader and opened the file again, two
     * readers for each lane (2 GB emulator, 12-23: 1.4 s to open, and the lanes silent). A cut at the playhead asks for more:
     * the reader is a second ahead (FilePieceSound.KEEPS_MS), and the new clip begins 0.4 s ahead (LaneMixer.HAND_OVER);
     * and at a dissolve the preview's film goes back by the length of it, and the lanes with it.
     */
    static final int BACK_MS = 2_000;

    private static final class Packet {
        byte[] pcm = new byte[0];
        int frames;
        long us;
    }

    private final ArrayDeque<Feed> feeds = new ArrayDeque<>();
    private Feed begun;
    private int rate, channels;
    private long atUs;
    /** The last {@link #BACK_MS}, and where in it the feed that has begun is. */
    private final ArrayList<Packet> kept = new ArrayList<>();
    private int keptFrames, packet, done;
    private boolean over;
    private Exception trouble;

    /** @param fromUs where in the recording the reader starts */
    SourceRun(long fromUs) { atUs = fromUs; }

    synchronized void format(int rate, int channels) {
        this.rate = rate;
        this.channels = channels;
    }

    /** Nobody is waiting for more. */
    synchronized boolean idle() { tidy(); return feeds.isEmpty(); }

    synchronized boolean over() { return over; }

    synchronized long atUs() { return atUs; }

    /** Whether a piece that begins at {@code us} can be cut from what is kept or still to come. */
    synchronized boolean reaches(long us) { return !over && us >= (kept.isEmpty() ? atUs : kept.get(0).us) - 500 && us <= atUs + PASS_US; }

    synchronized void add(Feed f) {
        feeds.add(f);
        if (over) { f.over(trouble); return; }
        give();
    }

    synchronized void remove(Feed f) {
        feeds.remove(f);
        if (begun == f) begun = null;
    }

    private void tidy() {
        while (!feeds.isEmpty() && feeds.peek().full()) {
            if (begun == feeds.peek()) begun = null;
            feeds.remove();
        }
    }

    synchronized boolean room(int bytes) {
        tidy();
        Feed f = feeds.peek();
        return f != null && !over && (begun != f || f.room(bytes));
    }

    /** The next {@code frames} of the recording; the first is heard at {@code us}. */
    synchronized void sound(byte[] pcm, int frames, long us) {
        if (frames <= 0 || rate <= 0) return;
        Packet p = null;
        while (!kept.isEmpty() && (keptFrames - kept.get(0).frames) * 1000L >= (long) BACK_MS * rate && (begun == null || packet > 0)) {
            p = kept.remove(0);
            keptFrames -= p.frames;
            packet--;
        }
        if (p == null) p = new Packet();
        int bytes = frames * channels * 2;
        if (p.pcm.length < bytes) p.pcm = new byte[bytes];
        System.arraycopy(pcm, 0, p.pcm, 0, bytes);
        p.frames = frames;
        p.us = us;
        kept.add(p);
        keptFrames += frames;
        atUs = us + frames * 1_000_000L / rate;
        give();
    }

    /** Gives the pieces waiting all there is for them. */
    private void give() {
        for (Feed f; (f = feeds.peek()) != null; ) {
            if (begun != f) {
                if (!find(f.fromUs())) return;   // not there yet
                begun = f;
                f.begins(rate, channels);
            }
            while (packet < kept.size() && !f.full()) {
                Packet p = kept.get(packet);
                done += f.take(p.pcm, done, p.frames - done);
                if (done >= p.frames || !f.full()) { packet++; done = 0; }
            }
            if (!f.full()) return;
            feeds.remove();
            begun = null;
        }
    }

    /** The sample nearest {@code us}, by the times of what is kept. */
    private boolean find(long us) {
        for (packet = 0; packet < kept.size(); packet++) {
            Packet p = kept.get(packet);
            long before = Math.round((us - p.us) * (double) rate / 1_000_000);
            if (before >= p.frames) continue;
            done = (int) Math.max(0, before);
            return true;
        }
        return false;
    }

    synchronized void end(Exception why) {
        if (over) return;
        over = true;
        trouble = why;
        for (Feed f; (f = feeds.poll()) != null; ) f.over(why);
    }
}
