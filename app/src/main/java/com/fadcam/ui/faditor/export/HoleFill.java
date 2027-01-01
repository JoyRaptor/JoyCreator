package com.fadcam.ui.faditor.export;

import androidx.annotation.NonNull;
import androidx.media3.common.C;
import androidx.media3.common.audio.BaseAudioProcessor;

import java.nio.ByteBuffer;

/**
 * Lays the silence that is missing in a film's sound where it is missing ({@link SoundHoles}). The first step of a piece of sound,
 * before its speed: Media3 lays what it reads end to end and puts all that is missing at the end, where {@link SpanEnd} cuts it off.
 * The sound goes down before each silence and comes up after it within a few ms, so that neither clicks.
 */
final class HoleFill extends BaseAudioProcessor {
    private static final int FADE_MS = 3, MOST = 1 << 16;

    private final SoundHoles.Fill fill;
    private final float speed;
    /** Samples of silence before the first sound; less than 0 = so much sound is left out. */
    private long lead;
    /** In samples of the sound as it comes, which may have been brought to another rate before. */
    private long[] at = new long[0], length = at;
    private int fade;
    private long done, owed, out, came;
    private int next;

    HoleFill(@NonNull SoundHoles.Fill fill, float speed) {
        this.fill = fill;
        this.speed = speed;
        lead = fill.lead;
    }

    /**
     * For the first piece of a row: what is missing at its very start Media3 keeps by itself, and it must not come twice. But it keeps
     * it as long as it is in the file, whatever the speed. Slower, the rest of it is laid here; faster, the sound can start no sooner,
     * and what should have been heard by then is left out, so that all after it is on time.
     *
     * @return how long Media3 keeps, us
     */
    long firstOfRow() {
        lead = Math.round(fill.lead * (1.0 - speed));
        return fill.lead * C.MICROS_PER_SECOND / fill.rate;
    }

    @NonNull
    @Override protected AudioFormat onConfigure(@NonNull AudioFormat f) { return f; }

    @Override protected void onFlush() {
        int rate = inputAudioFormat.sampleRate;
        if (rate <= 0) return;
        int more = lead > 0 ? 1 : 0, n = fill.at.length + more;
        at = new long[n];
        length = new long[n];
        if (lead > 0) length[0] = scaled(lead, rate);
        long before = 0, laid = 0;      // rounded as a whole, so a long film does not run away sample by sample
        for (int i = 0; i < fill.at.length; i++) {
            at[i + more] = scaled(fill.at[i], rate);
            before += fill.length[i];
            length[i + more] = scaled(before, rate) - laid;
            laid += length[i + more];
        }
        fade = rate * FADE_MS / 1000;
        done = 0;
        owed = 0;
        next = 0;
        out = lead < 0 ? scaled(-lead, rate) : 0;
        came = Long.MIN_VALUE / 2;    // where the sound last came back
    }

    private long scaled(long samples, int rate) { return rate == fill.rate ? samples : Math.round(samples * (double) rate / fill.rate); }

    @Override public void queueInput(@NonNull ByteBuffer in) {
        int frame = inputAudioFormat.bytesPerFrame;
        if (!in.hasRemaining()) return;
        if (out > 0) {
            int n = (int) Math.min(out, in.remaining() / frame);
            in.position(in.position() + n * frame);
            out -= n;
            done += n;
            came = done;
            return;
        }
        if (owed == 0 && next < at.length && at[next] <= done) owed = length[next++];
        if (owed > 0) {     // some of the silence at a time; the sound waits
            came = done;
            int n = (int) Math.min(owed, MOST / frame);
            ByteBuffer quiet = replaceOutputBuffer(n * frame);
            for (int i = n * frame; i > 0; i--) quiet.put((byte) 0);
            quiet.flip();
            owed -= n;
            return;
        }
        int n = in.remaining() / frame;
        if (next < at.length) n = (int) Math.min(n, at[next] - done);
        ByteBuffer part = in.duplicate().order(in.order()), sound = replaceOutputBuffer(n * frame);
        part.limit(part.position() + n * frame);
        long after = done - came, until = next < at.length ? at[next] - done : Long.MAX_VALUE / 2;
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT || after >= fade && until - n >= fade) sound.put(part);
        else for (int i = 0; i < n; i++) {
            float g = Math.min(1f, Math.min(after + i + 1, until - i) / (float) (fade + 1));
            for (int c = 0; c < inputAudioFormat.channelCount; c++) sound.putShort((short) Math.round(part.getShort() * g));
        }
        sound.flip();
        in.position(in.position() + n * frame);
        done += n;
    }
}
