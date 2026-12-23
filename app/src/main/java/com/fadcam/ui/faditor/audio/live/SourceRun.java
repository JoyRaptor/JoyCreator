package com.fadcam.ui.faditor.audio.live;

import java.util.ArrayDeque;

/**
 * One reader running on through a recording, and the pieces cut from it: a lane's pieces mostly carry on where the one before
 * ended, or a little further (a silence was cut out), so the file is opened once and not for every piece. Each piece gets
 * exactly what the export gives it: from the sample nearest its in-point, by the times in the file, and on from there.
 * All on the reading thread.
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

    private final ArrayDeque<Feed> feeds = new ArrayDeque<>();
    private Feed begun;
    private int rate, channels;
    private long atUs;
    private byte[] last = new byte[0];
    private int lastFrames;
    private long lastUs;
    private boolean over;
    private Exception trouble;

    /** @param fromUs where in the recording the reader starts */
    SourceRun(long fromUs) { atUs = fromUs; }

    void format(int rate, int channels) {
        this.rate = rate;
        this.channels = channels;
    }

    /** Nobody is waiting for more. */
    boolean idle() { tidy(); return feeds.isEmpty(); }

    boolean over() { return over; }

    /** Whether a piece that begins at {@code us} can be cut from what is still to come. */
    boolean reaches(long us) { return !over && us >= (lastFrames > 0 ? lastUs : atUs) - 500 && us <= atUs + PASS_US; }

    void add(Feed f) {
        feeds.add(f);
        if (over) { f.over(trouble); return; }
        if (feeds.size() == 1 && lastFrames > 0) give(last, lastFrames, lastUs);
    }

    void remove(Feed f) {
        feeds.remove(f);
        if (begun == f) begun = null;
    }

    private void tidy() {
        while (!feeds.isEmpty() && feeds.peek().full()) {
            if (begun == feeds.peek()) begun = null;
            feeds.remove();
        }
    }

    boolean room(int bytes) {
        tidy();
        Feed f = feeds.peek();
        return f != null && !over && (begun != f || f.room(bytes));
    }

    /** The next {@code frames} of the recording; the first is heard at {@code us}. */
    void sound(byte[] pcm, int frames, long us) {
        if (frames <= 0 || rate <= 0) return;
        int bytes = frames * channels * 2;
        if (last.length < bytes) last = new byte[bytes];
        if (pcm != last) System.arraycopy(pcm, 0, last, 0, bytes);
        lastFrames = frames;
        lastUs = us;
        atUs = us + frames * 1_000_000L / rate;
        give(last, frames, us);
    }

    private void give(byte[] pcm, int frames, long us) {
        int done = 0;
        for (Feed f; (f = feeds.peek()) != null; ) {
            if (begun != f) {
                long before = Math.round((f.fromUs() - us) * (double) rate / 1_000_000);
                if (before >= frames) return;   // not there yet
                done = (int) Math.max(0, before);
                begun = f;
                f.begins(rate, channels);
            }
            if (!f.full()) done += f.take(pcm, done, frames - done);
            if (!f.full()) return;
            feeds.remove();
            begun = null;
        }
    }

    void end(Exception why) {
        if (over) return;
        over = true;
        trouble = why;
        for (Feed f; (f = feeds.poll()) != null; ) f.over(why);
    }
}
