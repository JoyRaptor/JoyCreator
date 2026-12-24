package com.fadcam.fadrec.encoding;

import android.media.MediaCodec;

import androidx.annotation.NonNull;

import java.nio.ByteBuffer;
import java.util.ArrayDeque;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Who may write to a take's file: the pictures' thread, which also puts the next file in the old one's place (half a second on
 * a slow folder), and the sound's thread, which must never wait for that, or the microphone runs over and sound is lost
 * (AUD-rec). What the sound's thread cannot write now it writes with its next piece, into whichever file is there then.
 */
final class TakeFile {

    interface Write { void now(@NonNull ByteBuffer data, @NonNull MediaCodec.BufferInfo info); }

    /** Held by whoever writes, starts, ends or replaces the file. */
    final ReentrantLock lock = new ReentrantLock();

    private static final class Piece {
        final ByteBuffer data;
        final MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();

        Piece(ByteBuffer from, MediaCodec.BufferInfo i) {
            data = ByteBuffer.allocateDirect(i.size);
            data.put(from);
            data.flip();
            info.set(0, i.size, i.presentationTimeUs, i.flags);
        }
    }

    private final ArrayDeque<Piece> waiting = new ArrayDeque<>();

    /** A piece of sound, in its turn. */
    synchronized void sound(@NonNull ByteBuffer data, @NonNull MediaCodec.BufferInfo info, @NonNull Write write) {
        if (!lock.tryLock()) {
            waiting.add(new Piece(data, info));
            return;
        }
        try {
            rest(write);
            write.now(data, info);
        } finally {
            lock.unlock();
        }
    }

    /** What still waits, at the end of the take. */
    synchronized void end(@NonNull Write write) {
        lock.lock();
        try {
            rest(write);
        } finally {
            lock.unlock();
        }
    }

    private void rest(@NonNull Write write) {
        while (!waiting.isEmpty()) {
            Piece p = waiting.poll();
            write.now(p.data, p.info);
        }
    }
}
