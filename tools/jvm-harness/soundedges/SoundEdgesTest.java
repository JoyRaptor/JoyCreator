import android.media.AudioFormat;
import android.media.Tape;
import android.net.Uri;

import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.model.Timeline;
import com.fadcam.ui.faditor.sound.StretchCut;
import com.fadcam.ui.faditor.transcript.NamedTranscript;
import com.fadcam.ui.faditor.transcript.Transcript;
import com.fadcam.ui.faditor.transcript.TranscriptWord;
import com.fadcam.ui.faditor.util.SilenceDetector;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.TimeUnit;

/**
 * W1-P014 edges: the app's own gap finder on sounds of every kind, with a stand-in for the phone's reader and decoder, and
 * the cut itself on a click and on three hours. See run-soundedges.sh.
 */
public class SoundEdgesTest {
    static int passes, fails;
    static void check(boolean ok, String what) { System.out.println((ok ? "  ok " : "FAIL ") + what); if (ok) passes++; else fails++; }

    /** What is kept, as "from-to from-to", rounded to 0.1 s; or "error". */
    static String heard(Tape t, long statedMs) throws Exception {
        Tape.now = t;
        ArrayBlockingQueue<String> got = new ArrayBlockingQueue<>(1);
        SilenceDetector d = new SilenceDetector(new android.content.Context());
        d.detect(new Uri(), 0, statedMs, 0.35f, new SilenceDetector.Callback() {
            @Override public void onResult(List<long[]> keep, int gaps, long saved) {
                StringBuilder b = new StringBuilder();
                for (long[] k : keep) b.append(b.length() > 0 ? " " : "").append(Math.round(k[0] / 100f) / 10f).append('-').append(Math.round(k[1] / 100f) / 10f);
                got.add(b.toString());
            }
            @Override public void onError(Exception e) { got.add("error " + e); }
        });
        String s = got.poll(120, TimeUnit.SECONDS);
        d.shutdown();
        return s == null ? "no answer" : s;
    }

    static AudioClip sound(long at, long ms, String lane) {
        AudioClip a = new AudioClip(null, ms);
        a.setOffsetMs(at);
        a.setLayerId(lane);
        return a;
    }

    public static void main(String[] args) throws Exception {
        // talk at 0-2 and 3-6 s, quiet between and after, 8 s in all; 90 ms of air stays at each side of a gap
        String want = "0.0-2.1 2.9-6.1";
        int[] rates = {8000, 11025, 22050, 37800, 44100, 48000, 96000, 192000};
        for (int rate : rates) for (int ch = 1; ch <= 2; ch++) {
            String got = heard(new Tape(rate, ch, AudioFormat.ENCODING_PCM_16BIT, 8000), 8000);
            check(got.equals(want), rate + " Hz, " + (ch == 1 ? "mono" : "stereo") + ": " + got);
        }
        check(heard(new Tape(48000, 6, AudioFormat.ENCODING_PCM_16BIT, 8000), 8000).equals(want), "six channels");
        int[][] kinds = {{AudioFormat.ENCODING_PCM_FLOAT, 0}, {21, 0}, {22, 0}, {AudioFormat.ENCODING_PCM_8BIT, 0}};
        String[] names = {"float", "24-bit", "32-bit", "8-bit"};
        for (int i = 0; i < kinds.length; i++) {
            String got = heard(new Tape(48000, 2, kinds[i][0], 8000), 8000);
            check(got.equals(want), names[i] + ": " + got);
        }
        // the stated length is wrong
        String got = heard(new Tape(44100, 1, AudioFormat.ENCODING_PCM_16BIT, 5000), 20_000);
        check(got.equals("0.0-2.1 2.9-5.1"), "said to be 20 s but ends, talking, at 5: " + got);
        got = heard(new Tape(44100, 1, AudioFormat.ENCODING_PCM_16BIT, 5000), 5100);
        check(got.equals("0.0-2.1 2.9-5.1"), "a rounding is no gap: " + got);
        // very short
        for (int ms : new int[]{1, 20, 40, 90}) {
            got = heard(new Tape(44100, 1, AudioFormat.ENCODING_PCM_16BIT, ms), ms);
            check(got.equals("0.0-" + Math.round(ms / 100f) / 10f), ms + " ms is kept whole: " + got);
        }
        for (long ms : new long[]{20, 40, 90}) {
            Timeline tl = new Timeline();
            AudioClip v = sound(1000, ms, "v"), later = sound(5000, 1000, "v");
            tl.addAudioClip(v, false);
            tl.addAudioClip(later, false);
            StretchCut c = StretchCut.cut(tl, v, Collections.singletonList(new long[]{1000, 1000 + ms / 2}), new ArrayList<>());
            long left = 0;
            for (AudioClip a : tl.getAudioClips()) left += a.getTrimmedDurationMs();
            check(c != null && c.savedMs == 1000 + ms - left, "half of " + ms + " ms cut: it says " + (c == null ? "nothing" : c.savedMs + " ms, and that is what went"));
            if (c != null) c.undo();
            check(tl.getAudioClips().size() == 2 && tl.getAudioClips().get(0).getTrimmedDurationMs() == ms, "and Undo brings it back");
        }
        // leaving while it listens to three hours: it stops
        Tape three = new Tape(8000, 1, AudioFormat.ENCODING_PCM_16BIT, 3 * 3600_000L);
        Tape.now = three;
        SilenceDetector d = new SilenceDetector(new android.content.Context());
        d.detect(new Uri(), 0, 3 * 3600_000L, 0.35f, new SilenceDetector.Callback() {
            @Override public void onResult(List<long[]> keep, int gaps, long saved) { }
            @Override public void onError(Exception e) { }
        });
        Thread.sleep(300);
        d.shutdown();
        Thread.sleep(700);
        long was = Tape.served.get();
        Thread.sleep(500);
        check(Tape.served.get() == was, "left while it listens: it stops listening");
        // three hours, with a pause every 4 s, two microphones and all their words
        long t0 = System.nanoTime();
        got = heard(new Tape(8000, 1, AudioFormat.ENCODING_PCM_16BIT, 3 * 3600_000L), 3 * 3600_000L);
        System.out.println("three hours listened to in " + (System.nanoTime() - t0) / 1_000_000 + " ms (no real decoding)");
        int pieces = got.split(" ").length;
        check(pieces == 2700, "three hours: every pause is found, " + pieces + " stretches of talk");
        Timeline tl = new Timeline();
        AudioClip a = sound(0, 3 * 3600_000L, "a"), b = sound(0, 3 * 3600_000L, "b");
        for (AudioClip s : new AudioClip[]{a, b}) {
            Transcript t = new Transcript();
            for (int i = 0; i < 27_000; i++) t.words.add(new TranscriptWord("word" + i, i * 400L, i * 400L + 300));
            s.addTranscript(new NamedTranscript("One", "vosk", t));
            tl.addAudioClip(s, false);
        }
        List<long[]> gaps = new ArrayList<>();
        for (int i = 0; i < 2700; i++) gaps.add(new long[]{i * 4000L + 2000, i * 4000L + 2500});
        t0 = System.nanoTime();
        StretchCut c = StretchCut.cut(tl, a, gaps, new ArrayList<>(Collections.singletonList(b)));
        long cutMs = (System.nanoTime() - t0) / 1_000_000;
        check(c != null && c.savedMs == 2700 * 500L && tl.getAudioClips().size() == 2 * 2701, "2700 pauses cut out of both");
        boolean step = true;
        List<AudioClip> as = new ArrayList<>(), bs = new ArrayList<>();
        for (AudioClip s : tl.getAudioClips()) ("a".equals(s.getLayerId()) ? as : bs).add(s);
        for (int i = 0; i < as.size() && i < bs.size(); i++) step &= as.get(i).getOffsetMs() == bs.get(i).getOffsetMs() && as.get(i).getInPointMs() == bs.get(i).getInPointMs();
        check(step && as.size() == bs.size(), "and they are in step to the end");
        t0 = System.nanoTime();
        if (c != null) c.undo();
        long undoMs = (System.nanoTime() - t0) / 1_000_000;
        check(tl.getAudioClips().size() == 2, "one Undo");
        System.out.println("three hours: cut in " + cutMs + " ms, undone in " + undoMs + " ms on this computer, 512 MB of memory");
        check(cutMs < 3000 && undoMs < 3000, "nobody waits long for it");
        System.out.println("SoundEdgesTest: " + passes + " passed, " + fails + " failed");
        System.exit(fails > 0 ? 1 : 0);
    }
}
