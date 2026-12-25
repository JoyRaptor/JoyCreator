import com.fadcam.ui.faditor.audio.TakeClock;
import com.fadcam.ui.faditor.audio.TakeNote;
import com.fadcam.ui.faditor.audio.VoiceWav;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.nio.file.Files;
import java.util.List;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;

/** A voice take on its way into a project: the file's head, the note beside it, and where it belongs on the timeline. */
public final class VoiceTakeTest {
    static int pass, fail;

    static void check(boolean ok, String what) {
        System.out.println((ok ? "PASS  " : "FAIL  ") + what);
        if (ok) pass++; else fail++;
    }

    static long[] clock(long start, long later, File wav) {
        TakeClock c = new TakeClock(start);
        for (long t = 0; t < 1400; t += 16) c.heard(t, start + Math.max(0, t - later));
        return TakeClock.place(wav, 44100, start, c.apartMs());
    }

    static boolean at(long[] got, long offset, long in) {
        boolean ok = Math.abs(got[0] - offset) < 20 && Math.abs(got[1] - in) < 20;
        if (!ok) System.out.println("      at " + got[0] + " in " + got[1]);
        return ok;
    }

    /** Two seconds of a quiet room with a voice from one moment to another. */
    static File said(File dir, String name, int fromMs, int toMs) throws Exception {
        byte[] b = new byte[44 + 88200 * 2];
        System.arraycopy(VoiceWav.head(b.length - 44, 44100), 0, b, 0, 44);
        java.util.Random r = new java.util.Random(4);
        for (int i = 0; i < 88200; i++) {
            long ms = i * 1000L / 44100;
            int v = (int) (r.nextGaussian() * 60 + (ms >= fromMs && ms < toMs ? 2500 * Math.sin(i * 0.03) : 0));
            b[44 + i * 2] = (byte) v;
            b[45 + i * 2] = (byte) (v >> 8);
        }
        File f = new File(dir, name);
        Files.write(f.toPath(), b);
        return f;
    }

    public static void main(String[] args) throws Exception {
        File dir = Files.createTempDirectory("takes").toFile(), wav = new File(dir, "voiceover_1.wav"), b = new File(dir, "voiceover_2.wav");
        byte[] cut = new byte[44 + 88201];   // killed in the middle of a sample
        System.arraycopy(VoiceWav.head(-1, 44100), 0, cut, 0, 44);
        Files.write(wav.toPath(), cut);
        check(VoiceWav.ms(wav, 44100) == 1000, "how long it is comes from the file's size: " + VoiceWav.ms(wav, 44100));
        check(AudioSystem.getAudioFileFormat(new ByteArrayInputStream(cut)).getFormat().getSampleRate() == 44100, "unmended its head can still be read");
        VoiceWav.mend(wav, 44100);
        AudioFormat f = AudioSystem.getAudioFileFormat(wav).getFormat();
        long frames = AudioSystem.getAudioFileFormat(wav).getFrameLength();
        check(frames == 44100 && f.getSampleRate() == 44100 && f.getChannels() == 1 && f.getSampleSizeInBits() == 16, "mended it is a true WAV of one second: " + frames);
        long two = 2L * 3600 * 44100 * 2;
        byte[] h = VoiceWav.head(two, 44100);
        check((((h[43] & 255L) << 24) | ((h[42] & 255) << 16) | ((h[41] & 255) << 8) | (h[40] & 255)) == two, "two hours fit in its head");

        TakeNote.write(wav, "film", 2000, 0);
        TakeNote.write(b, "film", 0, -120);
        Files.write(b.toPath(), cut);
        TakeNote.write(new File(dir, "voiceover_3.wav"), "film", 5, 0);   // its sound is gone
        List<TakeNote> left = TakeNote.left(dir, "film");
        check(left.size() == 2 && left.get(0).wav.equals(wav) && left.get(0).startMs == 2000 && left.get(1).apartMs == -120, "a film finds its own takes, oldest first: " + left.size());
        check(TakeNote.left(dir, "another").isEmpty(), "and nobody else's");
        check(!new File(dir, "voiceover_3.wav.take").exists(), "a note without a sound is thrown away");
        Files.write(new File(dir, "voiceover_2.wav.take").toPath(), "joy".getBytes());
        check(TakeNote.left(dir, "film").size() == 1, "a half-written note harms nobody");

        StringBuilder s = new StringBuilder();
        while (s.length() < 65530) s.append("0123456789");
        File saved = new File(dir, "project.json");
        Files.write(saved.toPath(), (s + "x/voiceover_1.wav\"").getBytes());   // across the reader's edge
        check(TakeNote.isIn(saved, wav), "a saved project that has the take is known");
        check(!TakeNote.isIn(saved, b) && !TakeNote.isIn(new File(dir, "none"), wav), "and one that has not");
        TakeNote.clear(wav);
        check(TakeNote.left(dir, "film").isEmpty(), "once it is saved the note goes");

        File spoken = said(dir, "voiceover_4.wav", 60, 400), click = said(dir, "voiceover_5.wav", 60, 90), late = said(dir, "voiceover_6.wav", 800, 1800);
        check(at(clock(3000, 420, late), 3000, 420), "a film that starts 420 ms after the voice, nobody spoke yet: it begins at the playhead, trimmed in");
        check(at(clock(0, 420, late), 0, 420), "the same at the very front");
        check(at(clock(3000, 420, click), 3000, 420), "the tap on the button is not a word");
        check(at(clock(3000, 420, spoken), 2580, 0), "a word said before the film moved is kept, that much earlier");
        check(at(clock(0, 420, spoken), 0, 0), "at the very front nothing can lie earlier: it begins with the film, no word cut");
        File soon = said(dir, "voiceover_7.wav", 300, 900);
        check(at(clock(3000, 420, soon), 2780, 200), "only the quiet before that word is trimmed");
        check(at(clock(0, 420, soon), 0, 200), "at the front too");
        check(at(clock(1000, -80, spoken), 1080, 0), "a film that ran before the microphone was open: later");
        TakeClock c = new TakeClock(9000);
        for (long t = 0; t < 5000; t += 16) c.heard(t, 9000);
        check(at(TakeClock.place(spoken, 44100, 9000, c.apartMs()), 9000, 0), "nothing plays: exactly where it was pressed");
        c = new TakeClock(3000);
        for (long t = 0; t < 6000; t += 16) c.heard(t, 3000 + Math.max(0, t - 3900));
        check(Math.abs(c.apartMs() - 3900) < 20, "a slow phone's film may take seconds to start: " + c.apartMs());
        c = new TakeClock(9000);
        for (long t = 0; t < 1200; t += 16) c.heard(t, 100 + t);
        check(c.apartMs() == 0, "a loop that jumped back tells nothing");
        for (File x : dir.listFiles()) x.delete();
        dir.delete();
        System.out.println(pass + " passed, " + fail + " failed");
        System.exit(fail == 0 ? 0 : 1);
    }
}
