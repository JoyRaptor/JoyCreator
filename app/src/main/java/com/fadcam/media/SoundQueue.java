package com.fadcam.media;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.FLog;

import java.nio.ByteBuffer;
import java.util.ArrayDeque;
import java.util.function.BooleanSupplier;

/**
 * The sound of one take on its way from the microphone to the encoder (CAP-soundkeep). The microphone keeps one second and
 * throws the rest away, so whoever listens may not wait for an encoder that is busy: here each block waits, with the time it
 * was heard at, and a thread of its own hands them over in their order. Only when {@link #MOST_S} seconds wait is anything
 * lost, and then it is told. It takes room only for what waits, and none after the take. Plain Java (JVM harness
 * {@code tools/jvm-harness/run-taketimes.sh}).
 */
final class SoundQueue {
    static final int MOST_S = 30;
    private static final String TAG = "SoundQueue";

    private static final class Block {
        final byte[] pcm;
        final long heardAt;
        Block(byte[] pcm, long heardAt) { this.pcm = pcm; this.heardAt = heardAt; }
    }

    private final SoundFeed feed;
    private final int most, second;
    private final Thread hands = new Thread(this::run, "SoundToFilm");
    private final ArrayDeque<Block> blocks = new ArrayDeque<>();
    /** Bytes that wait, the block in hand among them; the most there ever were; and what found no room. */
    private int waiting, peak, dropped;
    private boolean over;
    @Nullable private Runnable last;
    @Nullable private BooleanSupplier lost;
    private volatile boolean enough, broken;

    SoundQueue(@NonNull SoundFeed feed, int rate, int channels) {
        this.feed = feed;
        second = rate * channels * 2;
        most = second * MOST_S;
        feed.waitsFor(Long.MAX_VALUE);      // how much may wait is said here, in seconds of sound
        hands.setPriority(Thread.MAX_PRIORITY);
    }

    /** Asked when sound is lost, until it says true: the person was told. On the thread that loses it. */
    void onLost(@Nullable BooleanSupplier tell) { lost = tell; }

    void start() { hands.start(); }

    /** Never waits. */
    void put(@NonNull byte[] pcm, int bytes, long heardAt) {
        synchronized (this) {
            if (over || broken) return;         // whoever empties the encoder has said that it broke
            if (waiting + bytes <= most) {
                byte[] own = new byte[bytes];
                System.arraycopy(pcm, 0, own, 0, bytes);
                blocks.add(new Block(own, heardAt));
                waiting += bytes;
                peak = Math.max(peak, waiting);
                notifyAll();
                return;
            }
            if (dropped == 0) FLog.w(TAG, "The encoder has taken nothing for " + MOST_S + " s: sound is lost from here on");
            dropped += bytes;
        }
        tellLost();
    }

    /** Nothing more comes. @param then done on the queue's thread when all is handed over; not after {@link #giveUp} */
    synchronized void over(@NonNull Runnable then) {
        if (over) return;
        over = true;
        last = then;
        notifyAll();
    }

    /** Whether all is handed over; waits for it no longer than this. */
    boolean done(long ms) { return EncoderOut.wait(hands, ms); }

    /** What still waits is lost, and told. */
    void giveUp() {
        int left;
        synchronized (this) {
            enough = true;
            over = true;
            left = waiting;
            blocks.clear();
            notifyAll();
        }
        if (left > 0 && !broken) {
            FLog.w(TAG, "The last " + ms(left) + " ms of sound are lost: the encoder did not take them in time");
            tellLost();
        }
        EncoderOut.wait(hands, 1000);
    }

    synchronized int waiting() { return waiting; }

    private long ms(int bytes) { return bytes * 1000L / second; }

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
        return blocks.poll();
    }

    private void run() {
        try {
            for (Block b; (b = next()) != null; ) {
                feed.feed(ByteBuffer.wrap(b.pcm), b.pcm.length, b.heardAt, () -> !enough);
                synchronized (this) {
                    waiting -= b.pcm.length;
                }
            }
            if (!enough && last != null) last.run();
        } catch (RuntimeException e) {
            broken = true;
            FLog.e(TAG, "The encoder takes no more", e);
        }
        synchronized (this) {
            blocks.clear();
            waiting = 0;
            if (peak > second || dropped > 0) FLog.i(TAG, "Up to " + ms(peak) + " ms of sound waited, " + ms(dropped) + " ms found no room");
        }
    }
}
