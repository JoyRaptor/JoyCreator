package com.fadcam.media;

import android.media.AudioRecord;
import android.media.AudioRecordingConfiguration;
import android.media.AudioTimestamp;
import android.os.Build;
import android.os.SystemClock;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.FLog;

import java.util.Arrays;

/**
 * How a recorder reads its microphone. One that gives nothing used to block the read for ever: the sound track never
 * began, the file waited for it, and film and sound were both lost without a word. Here a microphone that gives nothing
 * is replaced by silence, so the film goes on; it is opened again, and the person is told when that does not help.
 * "Nothing" is no samples at all, or Android saying it has switched this microphone off; a quiet room is neither.
 * Used from one thread, the recorder's sound thread; only {@link #muted} may be set from another.
 */
public final class MicReader {
    private static final String TAG = "MicReader";
    private static final long NOTHING_MS = 1500, REOPEN_MS = 3000, AGAIN_MS = 2000, LATER_MS = 10_000, SWITCHED_OFF_MS = 3000;

    /** Lets go of the old microphone and gives a new one, already listening; {@code any}: no longer only the chosen one. */
    public interface Opener { @Nullable AudioRecord open(boolean any) throws Exception; }

    /** Whether the recorder still wants sound; false ends a read. */
    public interface Go { boolean on(); }

    /** What the person hears about it. */
    public interface Tell {
        void nothing(boolean switchedOff);
        void back();
        /** False when Android no longer lets the app hear anything: then it gives zeros too, without saying so in the configuration. */
        default boolean allowed() { return true; }
    }

    public static final int NORMAL = 0, DEAD_UNTIL_REOPENED = 1, DEAD = 2;
    /** Tests only: what the microphone does. */
    public static volatile int forTest = NORMAL;
    /** Tests only: how often a microphone was opened again. */
    public static volatile int reopenedForTest;

    /** Tests only: a sound given in place of the microphone's, so a phone can be tried without a loudspeaker. */
    public interface Feed { int give(byte[] out, int at, int room, int bytesPerSecond, int frame); }

    /** Only debug builds look at it. */
    @Nullable public static volatile Feed feedForTest;

    @Nullable private AudioRecord mic;
    private final int bytesPerSecond, frame;
    @Nullable private final Opener opener;
    @Nullable private final Tell tell;
    /** The person switched the sound off: nothing to tell. */
    public volatile boolean muted;

    /** When the samples were heard (AUD-rec). */
    private final HeardClock clock;
    private final AudioTimestamp stamp = new AudioTimestamp();
    private long heardAt;

    private long lastHeard, silenceGiven, nextOpen, nextLook, offSince;
    private int opened;
    private boolean told;

    /** With no opener and no tell (the phone's own sound, which may well be silent) it only fills in the silence. */
    public MicReader(@Nullable AudioRecord mic, int sampleRate, int channels, @Nullable Opener opener, @Nullable Tell tell) {
        this.mic = mic;
        this.frame = channels * 2;
        this.bytesPerSecond = sampleRate * frame;
        this.clock = new HeardClock(sampleRate);
        this.opener = opener;
        this.tell = tell;
        rest();
    }

    /** When the first sample of the block {@link #read} gave last was heard, on {@code System.nanoTime}. */
    public long heardAt() { return heardAt; }

    /** The recording is paused: the time that passes now is not a microphone that gives nothing. */
    public void rest() {
        clock.restarted();
        lastHeard = SystemClock.elapsedRealtime();
        silenceGiven = 0;
        nextOpen = lastHeard + REOPEN_MS;
        opened = 0;
        offSince = 0;
    }

    /** Fills {@code out} with {@code size} bytes of sound, fewer when the microphone falters; 0 or more once {@code go} ends. */
    public int read(@NonNull byte[] out, int size, @NonNull Go go) {
        int got = 0;
        boolean waited = false;
        while (go.on()) {
            int n = take(out, got, size - got);
            if (n > 0) {
                got += n;
                heard();
                if (got >= size) return heard(got, waited);
                continue;
            }
            long quiet = SystemClock.elapsedRealtime() - lastHeard;
            if (quiet >= NOTHING_MS) {
                if (got > 0) return heard(got, true);
                care();
                long owed = (SystemClock.elapsedRealtime() - lastHeard) * bytesPerSecond / 1000 - silenceGiven;
                if (owed >= bytesPerSecond / 10) {
                    int fill = (int) Math.min(owed, size);
                    fill -= fill % frame;
                    Arrays.fill(out, 0, fill, (byte) 0);
                    silenceGiven += fill;
                    heardAt = clock.silence(fill / frame, System.nanoTime());
                    return fill;
                }
            }
            waited = true;
            SystemClock.sleep(20);
        }
        return heard(got, false);
    }

    /** @param fresh the microphone had no more to give a moment ago */
    private int heard(int got, boolean fresh) {
        if (got <= 0) return got;
        long position = 0, when = 0;
        AudioRecord m = feedForTest != null && com.fadcam.BuildConfig.DEBUG ? null : mic;
        try {
            if (m != null && m.getTimestamp(stamp, AudioTimestamp.TIMEBASE_MONOTONIC) == AudioRecord.SUCCESS) {
                position = stamp.framePosition;
                when = stamp.nanoTime;
            }
        } catch (RuntimeException e) {      // let go of by the recorder that is stopping
            when = 0;
        }
        heardAt = clock.heard(got / frame, System.nanoTime(), fresh, position, when);
        return got;
    }

    /** At the end of the take: true when the person was told and no sound has come since. */
    public boolean endedInSilence() { return told; }

    private int take(byte[] out, int at, int room) {
        Feed f = com.fadcam.BuildConfig.DEBUG ? feedForTest : null;
        if (f != null) return f.give(out, at, room, bytesPerSecond, frame);
        AudioRecord m = mic;
        if (m == null || forTest != NORMAL) return 0;
        try {
            if (m.getRecordingState() != AudioRecord.RECORDSTATE_RECORDING) return 0;
            return m.read(out, at, room, AudioRecord.READ_NON_BLOCKING);
        } catch (RuntimeException e) {      // let go of by the recorder that is stopping
            return 0;
        }
    }

    private void heard() {
        lastHeard = SystemClock.elapsedRealtime();
        silenceGiven = 0;
        nextOpen = lastHeard + REOPEN_MS;
        opened = 0;
        if (tell == null || lastHeard < nextLook) return;
        nextLook = lastHeard + 1000;
        if (switchedOff()) {
            if (offSince == 0) offSince = lastHeard;
            else if (lastHeard - offSince >= SWITCHED_OFF_MS) say(true);
            return;
        }
        offSince = 0;
        if (told) {
            told = false;
            if (!muted) tell.back();
        }
    }

    /** Android hands out zeros, not an error, when a call or another app has the microphone or the phone's switch is off. */
    private boolean switchedOff() {
        AudioRecord m = mic;
        if (tell != null && !tell.allowed()) return true;
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q || m == null) return false;
        try {
            AudioRecordingConfiguration c = m.getActiveRecordingConfiguration();
            return c != null && c.isClientSilenced();
        } catch (RuntimeException e) {
            return false;
        }
    }

    private void care() {
        if (opener == null) return;
        long now = SystemClock.elapsedRealtime();
        if (now < nextOpen) return;
        if (opened >= 2) say(false);
        opened++;
        FLog.w(TAG, "the microphone has given nothing for " + (now - lastHeard) + " ms; opening it again, time " + opened);
        try {
            mic = opener.open(opened > 1);
            clock.reopened();
            reopenedForTest++;
            if (forTest == DEAD_UNTIL_REOPENED) forTest = NORMAL;
        } catch (Exception e) {
            mic = null;
            FLog.w(TAG, "the microphone will not open", e);
        }
        nextOpen = SystemClock.elapsedRealtime() + (opened < 3 ? AGAIN_MS : LATER_MS);
    }

    private void say(boolean off) {
        if (told || muted || tell == null) return;
        told = true;
        tell.nothing(off);
    }
}
