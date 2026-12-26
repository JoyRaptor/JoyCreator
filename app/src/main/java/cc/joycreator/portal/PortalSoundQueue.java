package cc.joycreator.portal;

import java.util.ArrayDeque;

/** Pieces of sound waiting to be played. After running dry it gathers a few first, else every late piece would click. */
final class PortalSoundQueue {

    static final int FIRST = 8, MOST = 24;          // 40 ms, 120 ms
    private final ArrayDeque<byte[]> waiting = new ArrayDeque<>();
    private boolean gathering = true;

    synchronized void put(byte[] piece) {
        waiting.add(piece);
        if (waiting.size() > MOST) while (waiting.size() > FIRST) waiting.poll();
        if (gathering && waiting.size() < FIRST) return;
        gathering = false;
        notifyAll();
    }

    /** The next piece; waits for one. */
    synchronized byte[] take() throws InterruptedException {
        if (waiting.isEmpty()) gathering = true;
        while (gathering) wait();
        return waiting.poll();
    }

    synchronized void clear() {
        waiting.clear();
        gathering = true;
    }

    synchronized int size() {
        return waiting.size();
    }
}
