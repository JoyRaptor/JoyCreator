package com.fadcam.media;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.FLog;

import java.nio.ByteBuffer;
import java.util.ArrayDeque;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/**
 * The sound of one take on its way from the microphone to the encoder (CAP-soundkeep). The microphone keeps one second and
 * throws the rest away, so whoever listens may not wait for an encoder that is busy: here each block waits, with the time it
 * was heard at, and a thread of its own hands them over in their order. Only when {@link #MOST_S} seconds wait is anything
 * lost, and then it is told: the oldest sound becomes silence of the same length in the same place, so what follows stays in
 * step. It takes room only for what waits, and none after the take. Plain Java (JVM harness
 * {@code tools/jvm-harness/run-taketimes.sh}).
 */
public final class SoundQueue {
    static final int MOST_S = 30;
    private static final String TAG = "SoundQueue";

    private static final class Block {
        final int bytes;
        final long heardAt;
        /** Null: it found no room, and is silence. */
        @Nullable byte[] pcm;
        final boolean muted;
        Block(byte[] pcm, long heardAt, boolean muted) { this.pcm = pcm; this.bytes = pcm.length; this.heardAt = heardAt; this.muted = muted; }
    }

    private final SoundFeed feed;
    private final int most, second;
    private final Thread hands = new Thread(this::run, "SoundToFilm");
    /** All that waits, and those of them that still have their sound: what was lost is always the oldest. */
    private final ArrayDeque<Block> blocks = new ArrayDeque<>(), heard = new ArrayDeque<>();
    /** Bytes of sound that wait, the block in hand among them; the most there ever were. */
    private int waiting, peak;
    private long dropped;
    private boolean over;
    @Nullable private Runnable last;
    @Nullable private BooleanSupplier lost;
    @Nullable private Consumer<RuntimeException> broke;
    private volatile boolean enough, broken;

    public SoundQueue(@NonNull SoundFeed feed, int rate, int channels) {
        this.feed = feed;
        second = rate * channels * 2;
        most = second * MOST_S;
        feed.waitsFor(Long.MAX_VALUE);      // how much may wait is said here, in seconds of sound
        hands.setPriority(Thread.MAX_PRIORITY);
    }

    /** Asked when sound is lost, until it says true: the person was told. On the thread that loses it. */
    public void onLost(@Nullable BooleanSupplier tell) { lost = tell; }

    /** Told once when the encoder breaks while it is given something, on the queue's thread. Before {@link #start}. */
    public void onBroke(@Nullable Consumer<RuntimeException> tell) { broke = tell; }

    public void start() { hands.start(); }

    void put(@NonNull byte[] pcm, int bytes, long heardAt) { put(ByteBuffer.wrap(pcm), bytes, heardAt, false); }

    /** Never waits. @param pcm copied from its beginning on; @param muted silence, as the person wants it: it cannot be missed */
    public void put(@NonNull ByteBuffer pcm, int bytes, long heardAt, boolean muted) {
        boolean full = false;
        synchronized (this) {
            if (broken) feed.never(bytes, heardAt, muted);      // whoever empties the encoder has said that it broke
            if (over || broken) return;
            while (waiting + bytes > most && !heard.isEmpty()) {
                Block oldest = heard.poll();
                oldest.pcm = null;
                waiting -= oldest.bytes;
                if (dropped == 0) FLog.w(TAG, "The encoder has taken nothing for " + MOST_S + " s: the oldest sound is lost from here on");
                dropped += oldest.bytes;
                full = true;
            }
            byte[] own = new byte[bytes];
            ByteBuffer from = pcm.duplicate();
            from.limit(bytes).position(0);
            from.get(own);
            Block b = new Block(own, heardAt, muted);
            blocks.add(b);
            heard.add(b);
            waiting += bytes;
            peak = Math.max(peak, waiting);
            notifyAll();
        }
        if (full) tellLost();
    }

    /** Nothing more comes. @param then done on the queue's thread when all is handed over; not after {@link #giveUp} */
    public synchronized void over(@NonNull Runnable then) {
        if (over) return;
        over = true;
        last = then;
        notifyAll();
    }

    /** Whether all is handed over; waits for it no longer than this. */
    public boolean done(long ms) { return EncoderOut.wait(hands, ms); }

    /** What still waits is lost, and told. */
    public void giveUp() {
        int left;
        synchronized (this) {
            enough = true;
            over = true;
            left = waiting;
            dropped += left;
            neverGiven();
            heard.clear();
            notifyAll();
        }
        if (left > 0 && !broken) {
            FLog.w(TAG, "The last " + ms(left) + " ms of sound are lost: the encoder did not take them in time");
            tellLost();
        }
        EncoderOut.wait(hands, 1000);
    }

    synchronized int waiting() { return waiting; }

    private void neverGiven() {
        for (Block b : blocks) feed.never(b.bytes, b.heardAt, b.muted);
        blocks.clear();
    }

    /** How much of what was put in did not get into the film. */
    public synchronized long lostMs() { return ms(dropped); }

    private long ms(long bytes) { return bytes * 1000L / second; }

    private void tellLost() {
        BooleanSupplier l = lost;
        if (l != null && l.getAsBoolean()) lost = null;
    }

    @Nullable private synchronized Block next() {
        while (blocks.isEmpty() && !over) {
            try {
                wait();
            } catch (InterruptedException e) {
                FLog.w(TAG, "It goes on");      // nobody ends it but over and giveUp
            }
        }
        Block b = blocks.poll();
        if (b != null && b == heard.peek()) heard.poll();
        return b;
    }

    private void run() {
        try {
            for (Block b; (b = next()) != null; ) {
                byte[] pcm = b.pcm;         // once in hand it is not taken away any more
                feed.feed(ByteBuffer.wrap(pcm == null ? new byte[b.bytes] : pcm), b.bytes, b.heardAt, b.muted, pcm == null, () -> !enough);
                if (pcm == null) continue;
                synchronized (this) {
                    waiting -= b.bytes;
                }
            }
            if (!enough && last != null) last.run();
        } catch (RuntimeException e) {
            broken = true;
            FLog.e(TAG, "The encoder takes no more", e);
            if (broke != null && !enough) broke.accept(e);
        }
        synchronized (this) {
            neverGiven();
            heard.clear();
            waiting = 0;
            if (peak > second || dropped > 0) FLog.i(TAG, "Up to " + ms(peak) + " ms of sound waited, " + ms(dropped) + " ms found no room");
        }
    }
}
