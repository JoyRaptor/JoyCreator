import com.fadcam.ui.faditor.audio.SpeechChunks;
import com.fadcam.ui.faditor.audio.WavJoin;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.List;

/** P073 voiceover from text: the REAL SpeechChunks and WavJoin. */
public class VoiceoverTest {
    static int pass, fail;

    static void check(String what, boolean ok, String detail) {
        if (ok) { pass++; System.out.println("PASS  " + what); }
        else { fail++; System.out.println("FAIL  " + what + "   " + detail); }
    }

    static File wav(File dir, String name, int ch, int rate, int bits, int bytes, boolean listChunk, byte fill) throws Exception {
        File f = new File(dir, name);
        try (FileOutputStream o = new FileOutputStream(f)) {
            byte[] h = WavJoin.header(ch, rate, bits, bytes);
            if (!listChunk) {
                o.write(h);
            } else {
                o.write(h, 0, 36);                                   // RIFF + fmt
                o.write(new byte[]{'L', 'I', 'S', 'T', 5, 0, 0, 0, 1, 2, 3, 4, 5, 0}); // odd chunk + pad byte
                o.write(h, 36, 8);                                   // data header
            }
            byte[] d = new byte[bytes];
            Arrays.fill(d, fill);
            o.write(d);
        }
        return f;
    }

    public static void main(String[] a) throws Exception {
        // ── chunks ──
        List<String> c = SpeechChunks.split("  Hello   there.\nHow are you?  ", 4000);
        check("short text is one tidy piece", c.size() == 1 && c.get(0).equals("Hello there. How are you?"), "" + c);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 60; i++) sb.append("This is sentence number ").append(i).append(" of the talk. ");
        c = SpeechChunks.split(sb.toString(), 400);
        boolean fits = true, ends = true;
        for (String p : c) { if (p.length() > 400) fits = false; if (!p.endsWith(".")) ends = false; }
        check("long text: every piece fits the limit", fits && c.size() > 1, "" + c.size());
        check("long text: pieces end at a sentence", ends, c.get(0));
        check("nothing is lost", String.join(" ", c).equals(sb.toString().trim()), "");
        c = SpeechChunks.split("word ".repeat(200), 100);
        boolean whole = true;
        for (String p : c) if (p.length() > 100 || p.endsWith("wor") || p.startsWith("d")) whole = false;
        check("no sentence: cut at a space, never in a word", whole, "" + c.get(0));
        check("empty text has no pieces", SpeechChunks.split("   ", 100).isEmpty() && SpeechChunks.split(null, 100).isEmpty(), "");
        check("label keeps short text", SpeechChunks.label("Hi there", 30).equals("Hi there"), "");
        String l = SpeechChunks.label("Welcome back to the channel, today we paint a dinosaur", 30);
        check("label cuts at a word with an ellipsis", l.length() <= 30 && l.endsWith("…") && !l.contains("chan…"), l);

        // ── voice choice: offline only ──
        java.util.Locale us = java.util.Locale.US, uk = java.util.Locale.UK, fr = java.util.Locale.FRANCE;
        java.util.Locale[] loc = {us, uk, fr, us};
        check("same language and country, offline and installed, wins",
                SpeechChunks.bestOffline(uk, loc, new boolean[]{false, false, false, false}, new boolean[]{true, true, true, true}) == 1, "");
        check("a network voice is never picked, even in the right country",
                SpeechChunks.bestOffline(us, loc, new boolean[]{true, false, false, true}, new boolean[]{true, true, true, true}) == 1, "");
        check("a voice not installed is never picked",
                SpeechChunks.bestOffline(us, loc, new boolean[]{false, false, false, false}, new boolean[]{false, true, true, true}) == 3, "");
        check("no offline voice in the language: -1, never an online one",
                SpeechChunks.bestOffline(java.util.Locale.GERMANY, loc, new boolean[]{false, false, false, false}, new boolean[]{true, true, true, true}) == -1
                && SpeechChunks.bestOffline(fr, loc, new boolean[]{false, false, true, false}, new boolean[]{true, true, true, true}) == -1, "");

        // ── wav ──
        File dir = Files.createTempDirectory("voiceover").toFile();
        try {
            File w1 = wav(dir, "a.wav", 1, 22050, 16, 44100, false, (byte) 1);   // 1 s at 22.05 kHz mono
            WavJoin.Info i1 = WavJoin.read(w1);
            check("reads a 22.05 kHz mono WAV", i1.sampleRate == 22050 && i1.channels == 1 && i1.bitsPerSample == 16, "");
            check("its length is exact (1000 ms)", i1.durationMs() == 1000, "" + i1.durationMs());
            File w2 = wav(dir, "b.wav", 1, 22050, 16, 22050, true, (byte) 2);    // 0.5 s, with a LIST chunk
            WavJoin.Info i2 = WavJoin.read(w2);
            check("skips extra chunks to the sound", i2.durationMs() == 500 && i2.dataStart == 58, i2.dataStart + "");
            File out = new File(dir, "joined.wav");
            WavJoin.Info j = WavJoin.join(Arrays.asList(w1, w2), out);
            check("joined length is the sum (1500 ms)", j.durationMs() == 1500 && WavJoin.read(out).durationMs() == 1500, "");
            byte[] all = Files.readAllBytes(out.toPath());
            check("joined file: header + both sounds in order", all.length == 44 + 66150 && all[44] == 1
                    && all[44 + 44099] == 1 && all[44 + 44100] == 2 && all[all.length - 1] == 2, "" + all.length);
            File stereo = wav(dir, "c.wav", 2, 22050, 16, 100, false, (byte) 0);
            boolean refused = false;
            try { WavJoin.join(Arrays.asList(w1, stereo), new File(dir, "x.wav")); } catch (java.io.IOException e) { refused = true; }
            check("pieces of different formats are refused", refused, "");
            File junk = new File(dir, "junk.wav");
            Files.write(junk.toPath(), "not a wav at all".getBytes());
            refused = false;
            try { WavJoin.read(junk); } catch (java.io.IOException e) { refused = true; }
            check("a file that isn't WAV is refused", refused, "");
            // a streaming writer that left the data size at 0
            File zero = new File(dir, "zero.wav");
            byte[] h = WavJoin.header(1, 16000, 16, 0);
            byte[] body = new byte[32000];
            byte[] z = new byte[44 + body.length];
            System.arraycopy(h, 0, z, 0, 44);
            Files.write(zero.toPath(), z);
            check("a size left at 0 reads from the file's length", WavJoin.read(zero).durationMs() == 1000, "");
        } finally {
            for (File f : dir.listFiles()) f.delete();
            dir.delete();
        }
        System.out.println(pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}
