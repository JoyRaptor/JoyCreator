package com.fadcam.ui.faditor.audio.fx;

import androidx.media3.common.C;
import androidx.media3.common.audio.AudioProcessor;

import java.util.Arrays;
import java.util.Random;

/** W1-P014 (pick E1): a card on only a stretch of a sound: where it is heard, its melt, cuts, speed, saving. */
public final class StretchCardTest {
    static final int SR = 48000;
    static int pass, fail;
    static void check(boolean ok, String what) { System.out.println((ok ? "PASS  " : "FAIL  ") + what); if (ok) pass++; else fail++; }
    static String f(String s, Object... a) { return String.format(java.util.Locale.US, s, a); }

    static short[] noise(int n, int seed) {
        Random r = new Random(seed);
        short[] x = new short[n];
        for (int i = 0; i < n; i++) x[i] = (short) Math.max(-30000, Math.min(30000, r.nextGaussian() * 5000));
        return x;
    }

    static AudioFxCardChain chain(AudioFxStack s, int ch) throws Exception {
        AudioFxCardChain c = new AudioFxCardChain(s);
        c.configure(new AudioProcessor.AudioFormat(SR, ch, C.ENCODING_PCM_16BIT));
        c.flush();
        return c;
    }

    static short[] play(AudioFxStack s, short[] in, int ch) throws Exception { return EqCardTest.run(chain(s, ch), in, ch, null); }

    static AudioFxStack quiet(long from, long to) {
        AudioFxStack s = new AudioFxStack();
        s.add(AudioFxTypes.QUIET).setStretch(from, to);
        return s;
    }

    /** The first and last frame that is not as it came, or {-1, -1}. */
    static int[] touched(short[] in, short[] out, int ch) {
        int a = -1, b = -1;
        for (int i = 0; i < in.length; i++) if (in[i] != out[i]) { if (a < 0) a = i / ch; b = i / ch; }
        return new int[]{a, b};
    }

    static boolean silent(short[] x, double fromMs, double toMs, int ch) {
        for (int i = (int) Math.ceil(fromMs * 48) * ch; i < (int) (toMs * 48) * ch; i++) if (x[i] != 0) return false;
        return true;
    }

    /** A cleaned copy as the bake writes it: a WAV with a word of FFmpeg's before the sound. */
    static java.io.File copy(java.io.File dir, long fromMs, long toMs, java.util.function.LongToDoubleFunction at) throws Exception {
        java.io.File w = new java.io.File(dir, "s" + fromMs + "-voice_noise-0-" + toMs + "-0123456789abcdef.wav");
        int n = (int) ((toMs - fromMs) * 48);
        java.nio.ByteBuffer b = java.nio.ByteBuffer.allocate(44 + 8 + 27 + 1 + n * 2).order(java.nio.ByteOrder.LITTLE_ENDIAN);
        b.put("RIFF".getBytes()).putInt(b.capacity() - 8).put("WAVEfmt ".getBytes()).putInt(16).putShort((short) 1).putShort((short) 1)
                .putInt(48000).putInt(96000).putShort((short) 2).putShort((short) 16);
        b.put("LIST".getBytes()).putInt(27).put(new byte[28]).put("data".getBytes()).putInt(n * 2);
        for (int i = 0; i < n; i++) b.putShort((short) Math.round(at.applyAsDouble(fromMs * 48 + i)));
        java.nio.file.Files.write(w.toPath(), b.array());
        return w;
    }

    static com.fadcam.ui.faditor.model.AudioClip clip(long in, float speed, AudioFxStack s) {
        com.fadcam.ui.faditor.model.AudioClip a = new com.fadcam.ui.faditor.model.AudioClip(android.net.Uri.parse("file:///talk.wav"), 60_000);
        a.setInPointMs(in);
        a.setOutPointMs(20_000);
        a.setSpeed(speed);
        a.getOrCreateAudioFx().copyFrom(s);
        return a;
    }

    static short[] patched(CleanPatchProcessor p, short[] in, int rate, int ch) throws Exception {
        p.configure(new AudioProcessor.AudioFormat(rate, ch, C.ENCODING_PCM_16BIT));
        p.flush();
        return EqCardTest.run(p, in, ch, null);
    }

    static void clean() throws Exception {
        java.io.File dir = java.nio.file.Files.createTempDirectory("stretch").toFile();
        // the recording is a 200 Hz tone with noise, the copy the tone alone
        java.util.function.LongToDoubleFunction tone = i -> 8000 * Math.sin(2 * Math.PI * 200 * i / 48000.0);
        java.io.File w = copy(dir, 1400, 2100, tone);
        AudioFxStack s = new AudioFxStack();
        AudioFxCard c = s.add(AudioFxTypes.CLEAN);
        c.setStretch(1500, 2000);
        c.file = w.getPath();
        for (int rate : new int[]{48000, 44100}) for (int ch = 1; ch <= 2; ch++) {
            int in0 = 1000;   // the clip begins a second into the recording
            short[] noise = noise(rate * 2, 3), rec = new short[rate * 2 * ch], pure = new short[rate * 2 * ch];
            for (int i = 0; i < rate * 2; i++) for (int k = 0; k < ch; k++) {
                double t = 8000 * Math.sin(2 * Math.PI * 200 * (in0 / 1000.0 + i / (double) rate));
                pure[i * ch + k] = (short) Math.round(t);
                rec[i * ch + k] = (short) Math.round(t + noise[i] * 0.2);
            }
            CleanPatchProcessor p = new CleanPatchProcessor();
            p.setClip(clip(in0, 1.5f, s));
            p.setStartMs(in0);
            short[] out = patched(p, rec, rate, ch);
            int worst = 0;
            for (int i = rate / 2 * ch; i < rate * ch; i++) worst = Math.max(worst, Math.abs(out[i] - pure[i]));
            int[] t = touched(rec, out, ch);
            check(worst <= 2, f("%d Hz, %d channel: the clean sound stands in its place to the sample (off by %d of 8000), whatever the clip's speed", rate, ch, worst));
            check(t[0] >= (500 - 41) * rate / 1000 && t[1] <= (1000 + 41) * rate / 1000, f("and the recording is itself off the stretch (%.0f to %.0f ms)", t[0] * 1e3 / rate, t[1] * 1e3 / rate));
        }
        short[] rec = noise(SR * 2, 4);
        CleanPatchProcessor p = new CleanPatchProcessor();
        final long[] at = {1_700_000};
        p.setStreamClock(new com.fadcam.ui.faditor.export.VolumeAudioProcessor.StreamClock() {
            @Override public long nextInputClipUs() { return at[0]; }
        });
        p.setClip(clip(0, 1, s));
        short[] out = patched(p, rec, SR, 1);
        check(Math.abs(out[4800] - tone.applyAsDouble(1800 * 48)) <= 1 && out[20000] == rec[20000], "the preview takes its place from the player after a seek");
        at[0] = 0;
        p.flush();
        out = EqCardTest.run(p, rec, 1, null);
        check(out[4800] == rec[4800] && Math.abs(out[1800 * 48] - tone.applyAsDouble(1800 * 48)) <= 1, "and again after the next one");
        com.fadcam.ui.faditor.model.AudioClip a = clip(0, 1, s);
        a.getAudioFx().setEnabled(0, false);
        p.setClip(a);
        p.flush();
        check(Arrays.equals(EqCardTest.run(p, rec, 1, null), rec), "switched off, the recording is as it was");

        AudioFxStack moved = s.copy();
        moved.get(0).file = "/gone/" + w.getName();
        CleanPatchProcessor q = new CleanPatchProcessor();
        q.setClip(clip(0, 1, moved));
        check(Arrays.equals(patched(q, rec, SR, 1), rec), "a copy that is not there leaves the recording alone");
        CleanPatchProcessor.home = dir;
        q.setClip(clip(0, 1, moved));
        q.flush();
        check(Math.abs(EqCardTest.run(q, rec, 1, null)[1800 * 48] - tone.applyAsDouble(1800 * 48)) <= 1, "one that moved with its project is found again");
        CleanPatchProcessor.home = null;
        java.util.List<AudioProcessor> chain = new java.util.ArrayList<>();
        AudioFxChainFactory.addCleanTo(chain, clip(0, 1, quiet(1, 2)), 0);
        check(chain.isEmpty(), "a clip without Clean cards gets no extra step in the file");
        AudioFxChainFactory.addCleanTo(chain, clip(0, 1, s), 0);
        check(chain.size() == 1, "one with them gets it");
        check(AudioFxStack.fromJson(s.toJson()).equals(s) && s.copy().equals(s), "its copy is saved with it");
        String log = play(s.onClip(0, 1), rec, 1).length + "";
        check(log.equals("" + rec.length), "the card chain passes a Clean card by");
    }

    static java.util.List<long[]> spans(long... v) {
        java.util.List<long[]> out = new java.util.ArrayList<>();
        for (int i = 0; i < v.length; i += 2) out.add(new long[]{v[i], v[i + 1]});
        return out;
    }

    static String show(java.util.List<long[]> l) {
        StringBuilder b = new StringBuilder();
        for (long[] r : l) b.append(r[0]).append('-').append(r[1]).append(' ');
        return b.toString().trim();
    }

    static double level(com.fadcam.ui.faditor.model.AudioClip m, long atTimelineMs) { return GainCurveProcessor.at(com.fadcam.ui.faditor.audio.StepBack.card(m), atTimelineMs - m.getOffsetMs()); }

    /** G1: music that goes down while somebody talks, and keeps to it when the voice moves. */
    static void stepBack() throws Exception {
        java.util.List<com.fadcam.ui.faditor.transcript.TranscriptWord> w = new java.util.ArrayList<>();
        w.add(new com.fadcam.ui.faditor.transcript.TranscriptWord("Hello", 1000, 1500));
        w.add(new com.fadcam.ui.faditor.transcript.TranscriptWord("there", 2500, 3000));
        w.add(new com.fadcam.ui.faditor.transcript.TranscriptWord("um", 6000, 6500));
        w.get(2).struck = true;
        w.add(new com.fadcam.ui.faditor.transcript.TranscriptWord("later", 9000, 9500));
        java.util.List<long[]> t = com.fadcam.ui.faditor.audio.StepBack.talk(Arrays.asList(new com.fadcam.ui.faditor.audio.StepBack.Voice(10_000, 0, 9200, 1, w, null)));
        check(show(t).equals("11000-13000 19000-19200"), "from the words: no pause for a breath, nothing under a struck word, nothing past the clip: " + show(t));
        t = com.fadcam.ui.faditor.audio.StepBack.talk(Arrays.asList(
                new com.fadcam.ui.faditor.audio.StepBack.Voice(0, 2000, 12_000, 2, null, spans(1000, 4000, 9000, 20_000)),
                new com.fadcam.ui.faditor.audio.StepBack.Voice(0, 0, 60_000, 1, null, spans(0, 59_900))));
        check(show(t).equals("0-1000 3500-5000"), "from listening, at double speed; a street or a song is nobody talking: " + show(t));

        com.fadcam.ui.faditor.model.Timeline tl = new com.fadcam.ui.faditor.model.Timeline();
        com.fadcam.ui.faditor.model.AudioClip music = clip(5000, 1, new AudioFxStack());
        music.setOffsetMs(2000);
        com.fadcam.ui.faditor.audio.StepBack.onMusic(music);
        com.fadcam.ui.faditor.audio.StepBack.onMusic(music);
        check(music.getAudioFx().size() == 1 && music.getAudioFx().get(0).get("under") == 0.25f, "added music has the card, once");
        tl.addAudioClip(music, false);
        check(com.fadcam.ui.faditor.audio.StepBack.apply(tl).isEmpty() && level(music, 6000) == 1, "nobody talks: as it was");
        tl.setTalk(spans(5000, 8000), "a");
        AudioFxStack before = music.getAudioFx().copy();
        check(com.fadcam.ui.faditor.audio.StepBack.apply(tl).size() == 1 && level(music, 6000) == 0.25 && level(music, 4700) == 1 && level(music, 5000) == 0.25
                && level(music, 8300) == 0.25 && level(music, 9300) == 1, "down by the first word, up again a little after the last");
        check(com.fadcam.ui.faditor.audio.StepBack.apply(tl).isEmpty(), "asked again, nothing is new");
        check(music.getAudioFx().equals(before) && !music.getAudioFx().toJson().toString().contains("curve"), "nothing is written on the music");
        tl.setTalk(spans(12_000, 13_000), "b");
        com.fadcam.ui.faditor.audio.StepBack.apply(tl);
        check(level(music, 6000) == 1 && level(music, 12_500) == 0.25, "the voice moved, and the music with it");
        music.getAudioFx().get(0).set("under", 1);
        com.fadcam.ui.faditor.audio.StepBack.apply(tl);
        check(level(music, 12_500) == 1, "all of it left is not stepping back");

        // what is heard
        music.getAudioFx().get(0).set("under", 0.25f);
        music.setOffsetMs(0);
        tl.setTalk(spans(500, 1000), "c");
        com.fadcam.ui.faditor.audio.StepBack.apply(tl);
        short[] flat = new short[SR * 5 / 2];
        Arrays.fill(flat, (short) 10000);
        AudioFxCardChain c = chain(music.getAudioFx(), 1);
        short[] x = EqCardTest.run(c, flat, 1, null);
        int jump = 0;
        for (int i = 1; i < x.length; i++) jump = Math.max(jump, Math.abs(x[i] - x[i - 1]));
        check(x[4800] == 10000 && Math.abs(x[800 * 48] - 2500) <= 1 && x[2400 * 48] == 10000, f("heard: %d, %d under the voice, %d", x[4800], x[800 * 48], x[2400 * 48]));
        check(jump <= 3, "smoothly (the biggest step is " + jump + " of 10000)");
        AudioFxCardChain live = chain(music.getAudioFx(), 1);
        EqCardTest.run(live, Arrays.copyOf(flat, 700 * 48), 1, null);
        tl.setTalk(spans(), "d");
        com.fadcam.ui.faditor.audio.StepBack.apply(tl);
        live.setStack(music.getAudioFx());
        short[] on = EqCardTest.run(live, Arrays.copyOf(flat, 200 * 48), 1, null);
        check(on[0] < 2600 && on[199 * 48] == 10000 && on[96] - on[0] < 2000, "the voice is taken away while it plays: it glides up");
        short[] song = noise(SR, 9);
        check(Arrays.equals(play(music.getAudioFx(), song, 1), song), "with nobody talking the music passes bit for bit");
    }

    public static void main(String[] args) throws Exception {
        for (int ch = 1; ch <= 2; ch++) {
            short[] in = noise(SR * 2 * ch, 1), out = play(quiet(500, 900).onClip(0, 1), in, ch);
            int[] t = touched(in, out, ch);
            check(out.length == in.length, "as long as it was");
            check(silent(out, 500, 900, ch), f("%d channel: silent on the whole stretch", ch));
            check(t[0] >= 493 * 48 && t[1] <= 907 * 48, f("as it came, bit for bit, off it (touched %.1f to %.1f ms)", t[0] / 48.0, t[1] / 48.0));
        }
        short[] flat = new short[SR * 2];
        Arrays.fill(flat, (short) 10000);
        short[] m = play(quiet(500, 900).onClip(0, 1), flat, 1);
        int jump = 0;
        for (int i = 1; i < m.length; i++) jump = Math.max(jump, Math.abs(m[i] - m[i - 1]));
        check(jump <= 40, f("it melts in and out, no step (the biggest is %d of 10000)", jump));
        AudioFxStack half = quiet(500, 900);
        half.get(0).set("left", 0.25f);
        check(Math.abs(play(half.onClip(0, 1), flat, 1)[33600] - 2500) <= 1, "a quarter left is a quarter");

        // the stretch belongs to the recording
        short[] in = noise(SR * 2, 2);
        short[] cut = play(quiet(1500, 1900).onClip(1000, 1), in, 1);
        check(silent(cut, 500, 900, 1) && touched(in, cut, 1)[0] >= 493 * 48, "a clip that begins a second in has it a second sooner");
        short[] fast = play(quiet(1000, 1800).onClip(0, 2), in, 1);
        check(silent(fast, 500, 900, 1) && touched(in, fast, 1)[1] <= 907 * 48, "at double speed it is half as far and half as long");
        AudioFxCardChain slow = chain(quiet(1000, 1400).onClip(0, 2), 1);   // the preview runs on the recording's samples, the speed comes after
        slow.setSourceRate(2);
        short[] pre = EqCardTest.run(slow, in, 1, null);
        check(silent(pre, 1000, 1400, 1) && touched(in, pre, 1)[0] >= 980 * 48, "the preview at double speed, on the recording's own samples, has it on the same sound");
        check(touched(in, play(quiet(5000, 6000).onClip(0, 1), in, 1), 1)[0] == -1, "a piece without the stretch is left alone");
        short[] tail = play(quiet(0, 300).onClip(200, 1), in, 1);
        check(silent(tail, 0, 100, 1) && touched(in, tail, 1)[1] <= 107 * 48, "a piece that begins inside it has the rest of it");
        AudioFxCardChain later = chain(quiet(1500, 1900).onClip(0, 1), 1);
        later.setStartMs(1000);
        check(silent(EqCardTest.run(later, in, 1, null), 500, 900, 1), "an exported part of a clip reads it from there");

        // bleep
        AudioFxStack b = new AudioFxStack();
        AudioFxCard beep = b.add(AudioFxTypes.TONE);
        beep.set("hz", 1000);
        beep.set("cover", 1);
        beep.setStretch(500, 900);
        short[] x = play(b.onClip(0, 1), in, 1);
        int turns = 0;
        for (int i = 24001; i < 43200; i++) if (x[i - 1] < 0 && x[i] >= 0) turns++;
        int[] t = touched(in, x, 1);
        check(Math.abs(turns - 400) <= 1, f("a bleep is a clean 1000 Hz on the stretch (%d turns in 0.4 s)", turns));
        check(t[0] >= 493 * 48 && t[1] <= 907 * 48, "and nothing off it");
        check(Bleep.card(b) == null, "the bleeped words keep a card of their own");

        // while it plays
        AudioFxStack q = quiet(500, 900);
        q.get(0).enabled = false;
        AudioFxCardChain live = chain(q.onClip(0, 1), 1);
        short[] one = EqCardTest.run(live, Arrays.copyOf(in, 24000 + 4800), 1, null);
        q.get(0).enabled = true;
        live.setStack(q.onClip(0, 1));
        short[] two = EqCardTest.run(live, Arrays.copyOfRange(in, 28800, 60000), 1, null);
        check(Arrays.equals(one, Arrays.copyOf(in, 28800)) && silent(two, 10, 300, 1) && two[(int) (320 * 48)] == in[28800 + 320 * 48],
                "switched on in the middle it knows where it is");
        AudioFxCardChain tick = chain(quiet(500, 900).onClip(0, 1), 1);   // the film's preview: only the playhead is known
        tick.tick(100);
        boolean before = Arrays.equals(EqCardTest.run(tick, Arrays.copyOf(flat, 4800), 1, null), Arrays.copyOf(flat, 4800));
        tick.tick(600);
        short[] at = EqCardTest.run(tick, Arrays.copyOf(flat, 4800), 1, null);
        check(before && at[4799] == 0 && at[0] > 9000, "told only the playhead, it still melts");

        // saving
        AudioFxStack back = AudioFxStack.fromJson(q.toJson());
        check(back.equals(q) && back.get(0).stretchFrom() == 500 && back.get(0).stretchTo() == 900, "saved and read again");
        AudioFxStack other = q.copy();
        check(other.equals(q), "a copy is the same");
        other.get(0).setStretch(500, 901);
        check(!other.equals(q), "another end is another card");
        check(!new AudioFxCard("echo", 0).toJson().has("s"), "a card on the whole clip is saved as before");
        check(q.onClip(0, 1) != q && new AudioFxStack().onClip(5, 1).isEmpty(), "the clip's own cards are not changed");
        clean();
        stepBack();
        System.out.println(pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}
