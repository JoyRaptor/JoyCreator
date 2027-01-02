package com.fadcam.media;

import android.media.MediaCodec;
import android.media.MediaFormat;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.FLog;
import com.fadcam.streaming.RemoteStreamManager;

import java.io.FileDescriptor;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.ArrayDeque;
import java.util.function.BooleanSupplier;

/**
 * The film of a take, in one file or several: pictures and sound go in, each from its own thread. It begins when both have
 * said what they are, and what comes before that waits; a full file is followed by the next at a whole picture, with nothing
 * left out between them.
 */
public final class TakeFilm {

    /** Opens the file a take goes on in; called on the files' thread when the one before is closed. */
    public interface Next { @NonNull FileOutputStream open(int number) throws IOException; }

    /** What the film has to say to whoever makes it. Called on the encoders' threads. */
    public interface Tell {
        /** The next file begins with this picture. */
        void cut(int number);
        /** A whole picture is needed soon. */
        void whole();
        /** No sound came, so the film goes on without. */
        void silent();
    }

    private static final String TAG = "TakeFilm";
    /** Sound is waited for as long as this much film; and what waits never takes more room than this. */
    private static final long SOUND_WAIT_US = 5_000_000L, MOST_WAITING = 48L << 20;

    private static final class Held {
        final boolean picture;
        final ByteBuffer data;
        final MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();

        Held(boolean picture, ByteBuffer from, MediaCodec.BufferInfo i) {
            this.picture = picture;
            data = ByteBuffer.allocateDirect(from.remaining());
            data.put(from.duplicate());
            data.flip();
            info.set(0, data.limit(), i.presentationTimeUs, i.flags);
        }
    }

    private final FileLine files = new FileLine();
    private final TakeZero.Shared zero;
    private final ArrayDeque<Held> waiting = new ArrayDeque<>();
    private final long most;
    private final Next next;
    private final Tell tell;
    private final boolean onRemote;
    @Nullable private final float[] place;

    @Nullable private FilmFile file;
    @Nullable private MediaFormat pictureIs, soundIs;
    private int pictureTrack = -1, soundTrack = -1, number;
    private boolean begun, sound, over;
    /** The file in hand takes no more: nothing is written until whoever films has begun another. */
    private boolean broken;
    private long bytes, waitingBytes, firstWaiting = -1;
    private final WholeDue due = new WholeDue();
    private final Object news = new Object();
    @Nullable private volatile BooleanSupplier waits;
    @Nullable private Runnable lost;
    private boolean isLost, toldLost;
    private volatile long pictures, sounds, lastPicture, lastSound;

    /**
     * @param sound there is a microphone, so the film waits for what it says
     * @param most  bytes a file may have before the next one follows; 0 for no end
     * @param place where it is filmed, or null
     * @param zero  gets the moment the film begins, for a second film of the same take
     */
    public TakeFilm(boolean sound, long most, int number, @Nullable float[] place, boolean onRemote,
                    @NonNull TakeZero.Shared zero, @NonNull Next next, @NonNull Tell tell) {
        this.sound = sound;
        this.most = most <= 0 ? Long.MAX_VALUE : most;
        this.number = number;
        this.place = place;
        this.onRemote = onRemote;
        this.zero = zero;
        this.next = next;
        this.tell = tell;
    }

    /** The first file. */
    public synchronized void open(@Nullable String path, @Nullable FileDescriptor fd) throws IOException {
        file = fd != null ? FilmFile.at(fd, files) : FilmFile.at(path, files);
        about(file);
    }

    private void about(FilmFile f) {
        if (onRemote) f.showOnRemote();
        f.leads(zero);
        f.soundWaits(() -> {
            BooleanSupplier w = waits;
            return w != null && w.getAsBoolean();
        });
        f.setWriteFailureListener(this::lose);
        if (place != null) f.setLocation(place[0], place[1]);
    }

    /**
     * Told once when a file can no longer be written, or would not begin; also when that happened before anybody listened.
     * It runs on the thread that found out and must only hand the news on.
     */
    public void onLost(@Nullable Runnable listener) {
        synchronized (news) {
            lost = listener;
        }
        tellLost();
    }

    private void lose() {
        synchronized (news) {
            isLost = true;
        }
        tellLost();
    }

    private void tellLost() {
        Runnable l;
        synchronized (news) {
            if (!isLost || toldLost || lost == null) return;
            toldLost = true;
            l = lost;
        }
        l.run();
    }

    /** The file in hand failed where a film is put together. The take goes on in another one, begun by whoever films. */
    private void broke(String what, RuntimeException why) {
        FLog.e(TAG, what, why);
        broken = true;
        lose();
    }

    public long pictures() { return pictures; }

    long lastPicture() { return lastPicture; }

    /** Asked: sound that was heard waits for its encoder. */
    void soundWaits(@NonNull BooleanSupplier w) { waits = w; }

    /** For the log: how much is in it, and until when. */
    @NonNull @Override public String toString() {
        return pictures + " pictures to " + lastPicture / 1000 + " ms, " + sounds + " sounds to " + lastSound / 1000 + " ms";
    }

    // ---- what goes in

    synchronized void pictureIs(@NonNull MediaFormat f) {
        if (pictureIs != null || over) return;      // the same encoder saying it again
        pictureIs = f;
        try {
            if (file != null) pictureTrack = file.addTrack(f);
        } catch (RuntimeException e) {      // thrown on, it would end the encoder's thread, and nobody would know for seconds
            broke("The file takes no pictures", e);
            return;
        }
        begin();
    }

    synchronized void soundIs(@NonNull MediaFormat f) {
        if (soundIs != null || over) return;
        soundIs = f;        // when the film has gone on without it, the next file has it again
        try {
            if (file != null && !begun) soundTrack = file.addTrack(f);
        } catch (RuntimeException e) {
            broke("The file takes no sound", e);
            return;
        }
        begin();
    }

    /** There will be no sound after all. */
    public synchronized void withoutSound() {
        sound = false;
        begin();
    }

    private void begin() {
        if (begun || over || broken || file == null || pictureTrack < 0 || sound && soundTrack < 0) return;
        try {
            file.start();
        } catch (RuntimeException e) {
            broke("The file did not begin", e);
            return;
        }
        begun = true;
        for (Held h; (h = waiting.poll()) != null; ) {
            if (!h.picture) due.sound(h.info.presentationTimeUs);
            else due.picture(h.info.presentationTimeUs, isWhole(h.info), false);
            write(h.picture, h.data, h.info);
        }
        waitingBytes = 0;
    }

    synchronized void add(boolean picture, @NonNull ByteBuffer data, @NonNull MediaCodec.BufferInfo info) {
        if (over || broken || file == null) return;
        if (!begun) {
            hold(picture, data, info);
            return;
        }
        boolean whole = picture && isWhole(info);
        if (whole && bytes >= most) {
            try {
                goOn();
            } catch (RuntimeException e) {
                broke("The next file of the take did not begin", e);
                return;
            }
        }
        if (!picture) due.sound(info.presentationTimeUs);
        else if (due.picture(info.presentationTimeUs, whole, bytes >= most)) tell.whole();
        write(picture, data, info);
    }

    private static boolean isWhole(MediaCodec.BufferInfo i) { return (i.flags & MediaCodec.BUFFER_FLAG_KEY_FRAME) != 0; }

    private void hold(boolean picture, ByteBuffer data, MediaCodec.BufferInfo info) {
        Held h = new Held(picture, data, info);
        waiting.add(h);
        waitingBytes += h.data.limit();
        if (picture && firstWaiting < 0) firstWaiting = info.presentationTimeUs;
        boolean enough = picture && info.presentationTimeUs - firstWaiting >= SOUND_WAIT_US || waitingBytes > MOST_WAITING;
        if (enough && pictureTrack >= 0) {
            FLog.w(TAG, "No sound has come; the film goes on without it");
            withoutSound();
            tell.silent();
        }
        while (!begun && waitingBytes > MOST_WAITING) {     // no picture came: only sound can be waiting
            Held old = waiting.poll();
            if (old == null) break;
            waitingBytes -= old.data.limit();
        }
    }

    private void write(boolean picture, ByteBuffer data, MediaCodec.BufferInfo info) {
        int track = picture ? pictureTrack : soundTrack;
        if (track < 0 || broken) return;
        bytes += info.size;     // sound too: without it a file grew past the size it may have
        try {
            file.writeSampleData(track, data, info);
        } catch (RuntimeException e) {
            broke("A piece could not be written", e);
            return;
        }
        if (onRemote) RemoteStreamManager.getInstance().onSample(track, data, info);
        if (picture) {
            if (pictures == 0) cc.joycreator.record.TakeTimes.mark("first picture in the file");
            pictures++;
            lastPicture = info.presentationTimeUs;
        } else {
            sounds++;
            lastSound = info.presentationTimeUs;
        }
    }

    /** The file is full: the next one begins with the picture in hand. */
    private void goOn() {
        final int to = ++number;
        FLog.i(TAG, "File " + to + " begins; so far " + this);
        tell.cut(to);
        file.releaseLater();
        file = FilmFile.next(files, () -> next.open(to));
        about(file);
        file.goesOn();
        bytes = 0;
        pictureTrack = file.addTrack(pictureIs);
        soundTrack = soundIs == null ? -1 : file.addTrack(soundIs);
        file.start();
    }

    // ---- the end

    /** All that came is in the file, and the file is closed. */
    public synchronized void end() {
        if (over) return;
        if (!begun && firstWaiting >= 0) withoutSound();       // pictures alone are a film too
        over = true;
        waiting.clear();
        if (file == null) return;
        file.stop();
        file.release();
        FLog.i(TAG, "The film has " + this);
    }
}
