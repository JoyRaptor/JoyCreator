package com.fadcam.ui.faditor.export;

import android.media.MediaCodec;
import android.view.Surface;

import androidx.media3.common.C;
import androidx.media3.common.Format;
import androidx.media3.decoder.DecoderInputBuffer;
import androidx.media3.transformer.Codec;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

/**
 * AUD-late: an export's sound starts at 0 and is all there, whatever run-up the phone's encoder has. The encoder here is a
 * stand-in that behaves as the Note 9's was measured to (12-22): packets of 1024 samples, its own run-up in front stamped as
 * time 0, only whole packets, and nothing of the run-up's length left at the end. "Packets" are plain samples, so what a
 * player would hear can be read back. Driven the way media3's AudioSampleExporter drives it.
 */
public final class OnTimeAudioTest {
    static int pass, fail, stood;
    static void check(boolean ok, String what) { System.out.println((ok ? "PASS  " : "FAIL  ") + what); if (ok) pass++; else fail++; }

    static final class Phone implements Codec {
        final int delay, room, ch;
        final java.util.Random busy;
        final List<Short> line = new ArrayList<>();
        final ArrayDeque<ByteBuffer> out = new ArrayDeque<>();
        final ArrayDeque<Long> times = new ArrayDeque<>();
        ByteBuffer lent;
        boolean in, done;
        /** Media3's DefaultCodec: a packet is taken from the phone by the first question about it, and its bytes come only if that question was for them. */
        boolean taken, bytes;
        long given, lastUs = -1;
        final MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();

        Phone(int delay, int room, int ch, long seed) {
            stood = 0;
            this.delay = delay; this.room = room; this.ch = ch; busy = new java.util.Random(seed);
            for (int i = 0; i < delay * ch; i++) line.add((short) 7);   // the run-up is not silence: it must never be heard
        }
        @Override public boolean maybeDequeueInputBuffer(DecoderInputBuffer b) {
            if (in) return false;
            if (lent == null) {
                if (busy.nextInt(3) == 0) return false;
                lent = ByteBuffer.allocateDirect(room * ch * 2).order(ByteOrder.nativeOrder());
                b.data = lent;
                b.clear();
            }
            if (b.data == null) throw new IllegalStateException("another buffer than the one lent");
            return true;
        }
        @Override public void queueInputBuffer(DecoderInputBuffer b) {
            if (in || lent == null) throw new IllegalStateException("queued after the end, or without a buffer");
            // A real encoder stamps its packets from these: two stretches at one time gave a film's last packets no time (AUD-first).
            if (b.timeUs > 0 && b.timeUs == lastUs) stood++;
            lastUs = b.data.remaining() > 0 ? b.timeUs : -1;
            while (b.data.remaining() >= 2) line.add(b.data.getShort());
            if (b.isEndOfStream()) in = true;
            lent = null;
            b.data = null;
            while (line.size() >= 1024 * ch) {
                ByteBuffer p = ByteBuffer.allocate(1024 * ch * 2).order(ByteOrder.nativeOrder());
                for (int i = 0; i < 1024 * ch; i++) p.putShort(line.get(i));
                line.subList(0, 1024 * ch).clear();
                p.flip();
                out.add(p);
                times.add(given++ * 1024 * 1_000_000L / 48000);
            }
        }
        private boolean take(boolean withBytes) {
            if (taken) return true;
            if (out.isEmpty()) { done = in; return false; }
            taken = true;
            bytes = withBytes;
            return true;
        }
        @Override public ByteBuffer getOutputBuffer() { return take(true) && bytes ? out.peek() : null; }
        @Override public MediaCodec.BufferInfo getOutputBufferInfo() {
            if (!take(false)) return null;
            info.set(0, out.peek().remaining(), times.peek(), 1);
            return info;
        }
        @Override public void releaseOutputBuffer(boolean r) {
            if (!taken) throw new IllegalStateException("nothing to give back");
            taken = false;
            out.remove();
            times.remove();
        }
        @Override public void releaseOutputBuffer(long r) { releaseOutputBuffer(true); }
        @Override public boolean isEnded() { return done && !taken; }
        @Override public Format getConfigurationFormat() { return null; }
        @Override public String getName() { return "stand-in"; }
        @Override public Surface getInputSurface() { return null; }
        @Override public void signalEndOfInputStream() { }
        @Override public Format getInputFormat() { return null; }
        @Override public Format getOutputFormat() { return null; }
        @Override public void release() { }
    }

    /** What a player hears from the file: each packet at its own time; and whether the times run on without a gap. */
    static short[] export(Codec c, short[] sound, int ch, long[] first, boolean[] even) throws Exception {
        DecoderInputBuffer b = new DecoderInputBuffer(DecoderInputBuffer.BUFFER_REPLACEMENT_MODE_DISABLED);
        java.io.ByteArrayOutputStream heard = new java.io.ByteArrayOutputStream();
        int at = 0;
        long want = -1;
        boolean said = false;
        even[0] = true;
        for (int turn = 0; !c.isEnded(); turn++) {
            if (turn > 2_000_000) throw new IllegalStateException("the export hangs: no packet comes out");
            if (c.maybeDequeueInputBuffer(b)) {
                if (said) throw new IllegalStateException("asked for more after the end");
                b.timeUs = at / ch * 1_000_000L / 48000;
                if (at == sound.length) {
                    b.addFlag(C.BUFFER_FLAG_END_OF_STREAM);
                    b.data.flip();
                    said = true;
                } else {
                    int n = Math.min(b.data.capacity() / 2, Math.min(sound.length - at, 3000 * ch));
                    n -= n % ch;
                    for (int i = 0; i < n; i++) b.data.putShort(sound[at++]);
                    b.data.flip();
                }
                c.queueInputBuffer(b);
            }
            ByteBuffer o = c.getOutputBuffer();
            if (o == null) continue;
            if (turn % 3 == 0) continue;   // the muxer waits for the picture to catch up: the same packet is asked for again
            long t = c.getOutputBufferInfo().presentationTimeUs;
            if (want < 0) first[0] = t; else if (Math.abs(t - want) > 1) even[0] = false;
            want = first[0] + (heard.size() / 2 / ch + 1024) * 1_000_000L / 48000;
            byte[] x = new byte[o.remaining()];
            o.duplicate().get(x);
            heard.write(x, 0, x.length);
            c.releaseOutputBuffer(false);
        }
        short[] y = new short[heard.size() / 2];
        ByteBuffer.wrap(heard.toByteArray()).order(ByteOrder.nativeOrder()).asShortBuffer().get(y);
        return y;
    }

    static void ffmpeg(String... a) throws Exception {
        List<String> cmd = new ArrayList<>(List.of("ffmpeg", "-nostdin", "-v", "error", "-y"));
        cmd.addAll(List.of(a));
        if (new ProcessBuilder(cmd).inheritIO().start().waitFor() != 0) throw new IllegalStateException("ffmpeg " + String.join(" ", a));
    }

    static boolean hasFfmpeg() {
        try { return new ProcessBuilder("ffmpeg", "-version").redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start().waitFor() == 0; }
        catch (java.io.IOException | InterruptedException e) { return false; }
    }

    /** Walks FFmpeg's ADTS file and makes each header again; the buffer fullness is the encoder's own business. */
    static boolean headers(java.io.File f, int ch) throws Exception {
        byte[] x = java.nio.file.Files.readAllBytes(f.toPath());
        for (int at = 0; at < x.length; ) {
            int n = (x[at + 3] & 3) << 11 | (x[at + 4] & 0xFF) << 3 | (x[at + 5] & 0xFF) >> 5;
            byte[] mine = RunUp.adts(n - 7, 48000, ch);
            for (int i = 0; i < 5; i++) if (mine[i] != x[at + i]) return false;
            if ((mine[5] & 0xE0) != (x[at + 5] & 0xE0)) return false;
            at += n;
        }
        return true;
    }

    static short[] sound(int frames, int ch) {
        short[] x = new short[frames * ch];
        java.util.Random r = new java.util.Random(frames);
        for (int i = 0; i < x.length; i++) x[i] = (short) (100 + r.nextInt(30000));   // never 0 or 7
        return x;
    }

    static boolean same(short[] heard, short[] sound) {
        if (heard.length < sound.length) return false;
        for (int i = 0; i < sound.length; i++) if (heard[i] != sound[i]) return false;
        for (int i = sound.length; i < heard.length; i++) if (heard[i] != 0) return false;
        return true;
    }

    public static void main(String[] args) throws Exception {
        long[] first = new long[1];
        boolean[] even = new boolean[1];
        short[] s = sound(48000, 2);
        short[] bare = export(new Phone(2048, 4096, 2, 1), s, 2, first, even);
        check(bare[0] == 7 && bare[2048 * 2] == s[0] && bare.length < s.length + 2048 * 2, "control: the phone's encoder alone starts 2048 samples late and loses the end");
        int[] delays = {1, 1023, 1024, 1105, 1600, 2048, 2112, 3072}, rooms = {512, 1000, 4096, 16384}, lengths = {1, 1000, 1024, 10240, 48000, 50001};
        for (int d : delays) {
            boolean all = true, start = true, flow = true, tidy = true, still = true;
            for (int room : rooms) for (int n : lengths) for (int ch : new int[]{1, 2, 6}) {
                short[] x = sound(n, ch);
                short[] h = export(new OnTimeAudioEncoder(new Phone(d, room, ch, d * 31L + room + n), d, 48000, ch * 2, null), x, ch, first, even);
                still &= stood == 0;
                all &= same(h, x);
                start &= first[0] == 0;
                flow &= even[0];
                tidy &= h.length / ch < n + 1024;
            }
            check(all, "a run-up of " + d + ": the sound starts at once and every sample is there, to the last");
            check(start && flow, "  its times start at 0 and run on evenly");
            check(still, "  and every stretch of sound has a time of its own, the silence behind it too");
            check(tidy, "  and the file ends with the sound (less than a packet over)");
        }
        // finding the run-up, with a real AAC encoder (desktop FFmpeg's has 1024, and a second of its own put in front)
        boolean ffmpeg = hasFfmpeg();
        if (!ffmpeg) System.out.println("NOT CHECKED here: finding the run-up in a real AAC file, 18 checks (no ffmpeg on this machine)");
        for (int ch : ffmpeg ? new int[]{1, 2, 6} : new int[0]) for (int extra : new int[]{0, 1024, 700}) {
            short[] burst = RunUp.burst();
            java.io.File raw = java.io.File.createTempFile("burst", ".pcm"), aac = java.io.File.createTempFile("burst", ".aac"), back = java.io.File.createTempFile("back", ".pcm");
            ByteBuffer b = ByteBuffer.allocate((extra + burst.length) * ch * 2).order(ByteOrder.LITTLE_ENDIAN);
            b.position(extra * ch * 2);
            for (short v : burst) for (int i = 0; i < ch; i++) b.putShort(v);
            java.nio.file.Files.write(raw.toPath(), b.array());
            ffmpeg("-f", "s16le", "-ar", "48000", "-ac", "" + ch, "-i", raw.getPath(), "-c:a", "aac", "-b:a", 128 * ch + "k", "-f", "adts", aac.getPath());
            check(headers(aac, ch), ch + " channels: our packet header is the one FFmpeg writes");
            ffmpeg("-f", "aac", "-i", aac.getPath(), "-af", "pan=mono|c0=c0", "-f", "s16le", back.getPath());
            short[] heard = new short[(int) (back.length() / 2)];
            ByteBuffer.wrap(java.nio.file.Files.readAllBytes(back.toPath())).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(heard);
            int d = RunUp.find(burst, heard);
            check(Math.abs(d - 1024 - extra) <= 1, "  a run-up of " + (1024 + extra) + " is found (" + d + ")");
            raw.delete(); aac.delete(); back.delete();
        }
        short[] noise = new short[RunUp.LENGTH + 4000];
        java.util.Random r = new java.util.Random(5);
        for (int i = 0; i < noise.length; i++) noise[i] = (short) (3000 * r.nextGaussian());
        check(RunUp.find(RunUp.burst(), noise) == 0 && RunUp.find(RunUp.burst(), new short[RunUp.LENGTH]) == 0, "a sound the burst is not in says nothing, and the export goes on as before");
        System.out.println("OnTimeAudioTest: " + pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}
