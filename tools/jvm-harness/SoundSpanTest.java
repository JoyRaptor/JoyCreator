package com.fadcam.ui.faditor.export;

import androidx.media3.common.C;
import androidx.media3.common.audio.AudioProcessor;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * AUD-late: a piece of sound plays at its own speed and ends where its place on the timeline ends, whatever packets it is
 * stored in; and a recording whose sound clock really runs fast is still brought back into step.
 */
public final class SoundSpanTest {
    static int pass, fail;
    static void check(boolean ok, String what) { System.out.println((ok ? "PASS  " : "FAIL  ") + what); if (ok) pass++; else fail++; }

    /** An ordinary file: packets one after the other, the first {@code early} samples before 0 (the encoder's run-up). */
    static long[] even(int packets, int rate, int early) {
        long[] p = new long[packets];
        for (int i = 0; i < packets; i++) p[i] = (i * 1024L - early) * 1_000_000L / rate;
        return p;
    }

    /** Feeds a piece in odd-sized buffers: everything is taken, and what comes out is the sound itself. */
    static void through(SpanEnd end, long held, int rate, int ch) throws Exception {
        end.configure(new AudioProcessor.AudioFormat(rate, ch, C.ENCODING_PCM_16BIT));
        end.flush();
        java.util.Random r = new java.util.Random(held);
        for (long at = 0; at < held; ) {
            int n = (int) Math.min(held - at, 1 + r.nextInt(5000));
            ByteBuffer b = ByteBuffer.allocateDirect(n * ch * 2).order(ByteOrder.nativeOrder());
            for (int i = 0; i < n * ch; i++) b.putShort((short) (at + i / ch));
            b.flip();
            end.queueInput(b);
            if (b.hasRemaining()) throw new IllegalStateException("left some behind");
            ByteBuffer o = end.getOutput();
            for (int i = 0; o.remaining() > 0; i++) if (o.getShort() != (short) (at + i / ch)) throw new IllegalStateException("changed the sound");
            at += n;
        }
    }

    static long frames(SpanEnd end, long held, int rate, int ch) throws Exception {
        end.configure(new AudioProcessor.AudioFormat(rate, ch, C.ENCODING_PCM_16BIT));
        end.flush();
        long out = 0;
        for (long at = 0; at < held; at += 1024) {
            ByteBuffer b = ByteBuffer.allocateDirect((int) Math.min(1024, held - at) * ch * 2).order(ByteOrder.nativeOrder());
            end.queueInput(b);
            out += end.getOutput().remaining() / (2 * ch);
        }
        return out;
    }

    public static void main(String[] args) throws Exception {
        // the film the phone showed it with: 12 s, the run-up FFmpeg writes, one packet over the end
        check(ClockFit.of(even(564, 48000, 1024), 48000, 0, 12_000) == 1f, "a whole ordinary film's sound is not sped up");
        // our old recorders stamped eight packets at once, 3 ms apart: the last stamp is not where the sound ends
        long[] eights = new long[2808];
        for (int i = 0; i < eights.length; i++) eights[i] = (i - i % 8) * 1024L * 1_000_000L / 48000 + i % 8 * 3000;
        float bunches = ClockFit.of(eights, 48000, 0, 60_000);
        check(Math.abs(bunches - 1) * 59_904 < 5, "a minute stamped eight at a time is not squeezed: " + Math.round((bunches - 1) * 59_904) + " ms");
        int sped = 0, tried = 0;
        java.util.Random r = new java.util.Random(7);
        for (int rate : new int[]{44100, 48000}) for (int early : new int[]{0, 1024, 2112}) {
            long[] p = even(rate * 600 / 1024, rate, early);
            for (int i = 0; i < 500; i++) {
                long in = r.nextInt(500_000), out = in + 300 + r.nextInt(60_000);
                tried++;
                if (ClockFit.of(p, rate, in, out) != 1f) sped++;
            }
        }
        check(sped == 0, "nor is any piece cut from one (" + sped + " of " + tried + " were)");
        // the 48-minute lecture: 3.1 s more sound than time, stamped eight packets at a time
        int n = 48 * 60 * 48000 / 1024;
        long[] lecture = new long[n];
        double true_ = 1024e6 / 48000 / (1 + 3.1 / (48 * 60));
        for (int i = 0; i < n; i++) lecture[i] = (long) (i / 8 * 8 * true_ + i % 8 * 21_333.0 * 0.9);
        float whole = ClockFit.of(lecture, 48000, 0, 47 * 60_000L), want = (float) (1 + 3.1 / (48 * 60));
        check(Math.abs(whole - want) < 2e-5, String.format(java.util.Locale.US, "a recording that really runs fast is still brought back (%.6f, needs %.6f)", whole, want));

        // the end of a piece
        through(new SpanEnd(1_234_000), 100_000, 48000, 2);
        check(frames(new SpanEnd(1_000_000), 48000 + 700, 48000, 2) == 48000, "a piece ends to the sample where its place ends");
        check(frames(new SpanEnd(1_000_000), 47000, 48000, 1) == 47000, "a short one is left as it is");
        check(frames(new SpanEnd(1_000_000), 44100 + 1152, 44100, 6) == 44100, "at other rates and with six channels too");
        SpanEnd again = new SpanEnd(500_000);
        check(frames(again, 30000, 48000, 2) == 24000 && frames(again, 30000, 48000, 2) == 24000, "and starts over after a flush");
        for (int packet : new int[]{1024, 1152, 4800}) {
            long late = 0, was = 0;
            for (int cut = 0; cut < 100; cut++) {
                long span = 537 + cut % 7, held = (span * 48 + packet - 1) / packet * packet;
                late += frames(new SpanEnd(span * 1000), held, 48000, 2) - span * 48;
                was += held - span * 48;
            }
            check(late == 0, String.format(java.util.Locale.US, "after 100 cuts in %d-sample packets the sound is on time (it was %.0f ms late)", packet, was / 48.0));
        }
        System.out.println("SoundSpanTest: " + pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}
