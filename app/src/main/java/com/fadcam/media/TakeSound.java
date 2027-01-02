package com.fadcam.media;

import android.content.Context;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaFormat;
import android.os.Build;
import android.os.Process;
import android.os.SystemClock;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.FLog;
import com.fadcam.ui.faditor.export.EncoderDelay;

import java.io.IOException;
import java.nio.ByteBuffer;

/**
 * The film's sound: one thread listens, another puts what the encoder made of it into the {@link TakeFilm}. Neither waits for
 * a picture. A word that was said before Stop is in the film, however late the microphone hands it over; and an encoder that
 * is busy for a while costs nothing, because what was heard waits in a {@link SoundQueue}.
 */
public final class TakeSound {

    public interface Mic { @NonNull AudioRecord open(boolean any) throws Exception; }

    /** Hears what the microphone hears. On the thread that listens. */
    public interface Ear {
        /** @param at when its first sample was heard, on {@code System.nanoTime} */
        void heard(@NonNull byte[] pcm, int bytes, boolean inPause, long at);
    }

    private static final String TAG = "TakeSound";
    private static final int SAMPLES = 1024;     // in one piece of AAC
    private static final long LATE_MS = 600, LAST_MS = 3_000;
    /** After Stop: how long the sound that waits may take to get into the film, when it is said that it does, and how long it has when Android wants the recorder gone. */
    private static final long SAVING_MS = 10_000, SAY_MS = 500, HURRY_MS = 2_000;

    private final Context context;
    private final int rate, channels, bits;
    private final Mic opener;
    @Nullable private final MicReader.Tell tell;
    private final Ear ear;
    private final TakeClock take;

    @Nullable private MediaCodec encoder;
    @Nullable private EncoderOut out;
    @Nullable private Thread listens;
    @Nullable private SoundQueue queue;
    @Nullable private volatile SoundFeed feed;
    @Nullable private TakeFilm film;
    /** The last picture is in the film, so it is known how long the sound must be. */
    private final java.util.concurrent.CountDownLatch pictured = new java.util.concurrent.CountDownLatch(1);
    @Nullable private volatile AudioRecord mic;
    private volatile boolean on, listensInPause, muted;
    /** The encoder broke: no more sound comes into this film. */
    private volatile boolean broke;
    private final java.util.concurrent.atomic.AtomicBoolean said = new java.util.concurrent.atomic.AtomicBoolean();
    private boolean once;
    private long later;
    /** The moment of Stop, on {@code System.nanoTime}; 0 = none yet. */
    private volatile long end;
    /** By when the sound that waits must be in the film, on {@code elapsedRealtime}. */
    private volatile long until = Long.MAX_VALUE;

    public TakeSound(@NonNull Context context, int rate, int channels, int bits, @NonNull Mic opener,
                     @Nullable MicReader.Tell tell, @NonNull Ear ear, @NonNull TakeClock take) {
        this.context = context;
        this.rate = rate;
        this.channels = channels;
        this.bits = bits;
        this.opener = opener;
        this.tell = tell;
        this.ear = ear;
        this.take = take;
    }

    /** Not a microphone but the phone's own sound: it cannot be opened a second time, and is heard so much later than it is given. */
    @NonNull public TakeSound phones(long laterNanos) {
        once = true;
        later = laterNanos;
        return this;
    }

    /** The film goes on with silence. */
    public void mute(boolean yes) {
        muted = yes;
        take.mute(yes);
        saySoundStopped();
    }

    /**
     * CAP-sounddies: once, not while it is muted, and not when the take is over anyway. Also when {@link #tell} is null: that is
     * the phone's own sound, which has no microphone to speak of, and its film loses it just the same. A take without sound has
     * no TakeSound.
     */
    private void saySoundStopped() {
        if (broke && !muted && until == Long.MAX_VALUE && said.compareAndSet(false, true)) RecorderSays.warn(context, com.fadcam.R.string.sound_stopped);
    }

    /** @throws IOException when this phone makes no sound for a film; a microphone that will not open is asked again later */
    public void open() throws IOException {
        MediaCodec c = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC);
        encoder = c;
        try {
            MediaFormat f = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, rate, channels);
            f.setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC);
            f.setInteger(MediaFormat.KEY_BIT_RATE, bits);
            f.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 1 << 18);
            f.setInteger(MediaFormat.KEY_PCM_ENCODING, AudioFormat.ENCODING_PCM_16BIT);
            f.setInteger("aac-sbr-mode", 0);        // plain AAC, whatever the bitrate
            c.configure(f, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
        } catch (RuntimeException e) {
            throw new IOException("No sound can be made", e);
        }
        try {
            mic = opener.open(false);
        } catch (Exception e) {
            if (once) throw new IOException("The phone's own sound cannot be had", e);
            FLog.e(TAG, "The microphone would not open", e);
        }
    }

    /** After {@link #open}, and after the clock was started. */
    public void start(@NonNull TakeFilm film) {
        MediaCodec c = encoder;
        if (c == null) throw new IllegalStateException("not open");
        c.start();
        // An encoder begins with a little silence of its own; what it says of the time is that much late.
        long runUp = EncoderDelay.known(context, c.getName(), rate, channels) * 1_000_000L / rate;
        out = new EncoderOut("FilmSound", c, new EncoderOut.Into() {
            @Override public void format(@NonNull MediaFormat f) { film.soundIs(f); }

            @Override public void piece(@NonNull ByteBuffer data, @NonNull MediaCodec.BufferInfo info) {
                info.presentationTimeUs = Math.max(0, info.presentationTimeUs - runUp);
                film.add(false, data, info);
            }
        }, () -> {
            broke = true;       // the pictures go on
            saySoundStopped();
        });
        out.start();

        this.film = film;
        SoundFeed feed = this.feed = new SoundFeed(c, rate, channels, take);
        film.soundFrom(feed);
        SoundQueue q = queue = new SoundQueue(feed, rate, channels);
        q.onLost(() -> {
            RecorderSays.warn(context, com.fadcam.R.string.sound_has_gaps);
            return true;
        });
        q.start();
        on = true;
        listens = new Thread(() -> listen(c, feed, q), "Microphone");
        listens.start();
    }

    /** Whether a microphone is open. */
    public boolean has() { return mic != null; }

    /** It is listened to in a pause too: for whoever waits for a sound to go on. Newer phones do it anyway, so the first word after is whole. */
    public void listenInPause(boolean yes) { listensInPause = yes; }

    private boolean staysOn() { return listensInPause || Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q; }

    /** After the clock was told. */
    public void pause() {
        AudioRecord m = mic;
        if (m == null || staysOn()) return;
        try {
            m.stop();
        } catch (IllegalStateException e) {
            FLog.w(TAG, "The microphone would not rest", e);
        }
    }

    public void resume() { begin(mic); }

    private static void begin(@Nullable AudioRecord m) {
        try {
            if (m != null && m.getRecordingState() != AudioRecord.RECORDSTATE_RECORDING) m.startRecording();
        } catch (IllegalStateException e) {     // the reader opens it again
            FLog.w(TAG, "The microphone would not start", e);
        }
    }

    private AudioRecord again(boolean any) throws Exception {
        AudioRecord old = mic;
        mic = null;
        if (old != null) old.release();
        AudioRecord fresh = opener.open(any);
        mic = fresh;
        if (!take.paused() || staysOn()) fresh.startRecording();
        return fresh;
    }

    // ---- listening

    private void listen(MediaCodec to, SoundFeed feed, SoundQueue q) {
        Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO);
        MicReader reader = new MicReader(mic, rate, channels, once ? null : this::again, tell);
        try {
            begin(mic);
            byte[] pcm = new byte[SAMPLES * channels * 2 * 2];
            while (on) {
                boolean paused = take.paused();
                if (paused && !staysOn()) {
                    reader.rest();
                    SystemClock.sleep(10);
                    continue;
                }
                reader.muted = paused || muted;      // a call that takes the microphone in a pause is nobody's trouble
                int n = reader.read(pcm, pcm.length, () -> on && take.paused() == paused);
                if (n <= 0) continue;
                if (muted) java.util.Arrays.fill(pcm, 0, n, (byte) 0);
                long at = reader.heardAt() + later;
                q.put(pcm, n, at);
                tell(pcm, n, paused, at);
            }
            late(reader, q, pcm);
            if (reader.endedInSilence() && tell != null && !muted) RecorderSays.warn(context, com.fadcam.R.string.mic_gave_nothing);
        } catch (RuntimeException e) {
            FLog.e(TAG, "Listening ended early", e);
        } finally {
            AudioRecord m = mic;
            mic = null;
            if (m != null) m.release();
            q.over(() -> {
                lastPicture();
                if (film != null) feed.over(film.lastPicture(), () -> !broke && SystemClock.elapsedRealtime() < until, null);
                sayItIsOver(to, feed);
            });
        }
        lastPicture();
        if (!q.done(SAY_MS)) RecorderSays.tell(context, com.fadcam.R.string.sound_still_saving);
    }

    private void lastPicture() {
        try {
            if (!pictured.await(LAST_MS, java.util.concurrent.TimeUnit.MILLISECONDS)) FLog.w(TAG, "The pictures do not end");
        } catch (InterruptedException e) {
            FLog.w(TAG, "The sound ends where it is", e);
        }
    }

    /** Whoever listens along may fail; the film's sound may not. */
    private void tell(byte[] pcm, int n, boolean paused, long at) {
        try {
            ear.heard(pcm, n, paused, at);
        } catch (RuntimeException e) {
            FLog.w(TAG, "Somebody who listens along failed", e);
        }
    }

    /** What was said before Stop is handed over after it. */
    private void late(MicReader reader, SoundQueue q, byte[] pcm) {
        if (end == 0) return;
        long most = SystemClock.elapsedRealtime() + LATE_MS;
        while (SystemClock.elapsedRealtime() < most) {
            int n = reader.read(pcm, pcm.length, () -> SystemClock.elapsedRealtime() < most);
            if (n <= 0) return;
            if (muted) java.util.Arrays.fill(pcm, 0, n, (byte) 0);
            long at = reader.heardAt() + later;
            q.put(pcm, n, at);
            if (at + n * 1_000_000_000L / (rate * channels * 2) >= end) return;
        }
    }

    private void sayItIsOver(MediaCodec to, SoundFeed feed) {
        long most = SystemClock.elapsedRealtime() + LAST_MS;
        try {
            while (SystemClock.elapsedRealtime() < most) {
                int i = to.dequeueInputBuffer(50_000);
                if (i < 0) continue;
                to.queueInputBuffer(i, 0, 0, feed.last(), MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                return;
            }
        } catch (IllegalStateException e) {
            FLog.w(TAG, "The sound's encoder was over already", e);
        }
    }

    // ---- the end

    /** No more is listened to after this moment. It does not wait. @param filming false in a pause: nothing is on its way */
    public void stopAt(long moment, boolean filming) {
        end = filming ? moment : 0;
        until = Math.min(until, SystemClock.elapsedRealtime() + SAVING_MS);
        if (feed != null) feed.ends(SAVING_MS / 2, SAVING_MS);
        on = false;
    }

    /** Android wants the recorder gone: what is in the file is whole already, and the sound that waits gets only the time that is surely left. Any thread. */
    public void hurry() {
        until = Math.min(until, SystemClock.elapsedRealtime() + HURRY_MS);
        SoundFeed f = feed;
        if (f != null) f.ends(HURRY_MS / 2, HURRY_MS);
    }

    /** After {@link #stopAt}, and after the last picture: all that was heard is in the film, unless the encoder takes nothing for longer than {@link #SAVING_MS}. */
    public void finish() {
        pictured.countDown();
        if (listens != null && !EncoderOut.wait(listens, LATE_MS + LAST_MS)) FLog.w(TAG, "The microphone's thread does not end");
        SoundQueue q = queue;
        queue = null;
        boolean all = true;
        if (q != null) {
            while (!(all = q.done(100)) && SystemClock.elapsedRealtime() < until) { }
            if (!all) q.giveUp();
            if (!broke && feed != null && film != null) feed.check(film.lastPicture());
        }
        if (out != null) out.finish(all ? LAST_MS : SAY_MS);
        AudioRecord m = mic;
        mic = null;
        if (m != null) m.release();        // it was never listened to
        MediaCodec c = encoder;
        encoder = null;
        if (c == null) return;
        try {
            if (out != null) c.stop();
        } catch (RuntimeException e) {
            FLog.w(TAG, "The sound's encoder would not stop", e);
        }
        c.release();
    }
}
