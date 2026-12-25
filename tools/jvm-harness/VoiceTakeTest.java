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
        TakeNote.write(b, "film", 0, 120);
        Files.write(b.toPath(), cut);
        TakeNote.write(new File(dir, "voiceover_3.wav"), "film", 5, 0);   // its sound is gone
        List<TakeNote> left = TakeNote.left(dir, "film");
        check(left.size() == 2 && left.get(0).wav.equals(wav) && left.get(0).offsetMs == 2000 && left.get(1).inMs == 120, "a film finds its own takes, oldest first: " + left.size());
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

        TakeClock c = new TakeClock(3000);
        for (long t = 0; t < 1200; t += 16) c.heard(t, 3000 + Math.max(0, t - 420));
        check(Math.abs(c.apartMs() - 420) < 20 && Math.abs(c.offsetMs() - 2580) < 20 && c.inMs() == 0, "a film that starts 420 ms after the voice: the take begins that much earlier: " + c.offsetMs());
        c = new TakeClock(0);
        for (long t = 0; t < 1200; t += 16) c.heard(t, Math.max(0, t - 420));
        check(c.offsetMs() == 0 && Math.abs(c.inMs() - 420) < 20, "at the very front it is trimmed in: " + c.inMs());
        c = new TakeClock(1000);
        for (long t = 0; t < 1200; t += 16) c.heard(t, 1000 + t + 80);
        check(Math.abs(c.offsetMs() - 1080) < 20, "a film that ran before the microphone was open: later: " + c.offsetMs());
        c = new TakeClock(9000);
        for (long t = 0; t < 5000; t += 16) c.heard(t, 9000);
        check(c.offsetMs() == 9000 && c.inMs() == 0, "nothing plays: exactly where it was pressed");
        c = new TakeClock(5000);
        for (long t = 0; t < 1200; t += 16) c.heard(t, 100 + t);
        check(c.offsetMs() == 5000, "a loop that jumped back tells nothing");
        for (File x : dir.listFiles()) x.delete();
        dir.delete();
        System.out.println(pass + " passed, " + fail + " failed");
        System.exit(fail == 0 ? 0 : 1);
    }
}
