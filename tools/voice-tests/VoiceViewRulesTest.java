import com.fadcam.ui.capture.voice.VoiceElapsed;
import com.fadcam.ui.capture.voice.VoiceLookKey;
import com.fadcam.ui.capture.voice.VoiceParts;
import com.fadcam.ui.capture.voice.VoiceRecording;
import com.fadcam.ui.capture.voice.VoiceReel;
import com.fadcam.ui.capture.voice.VoiceState;
import com.fadcam.ui.capture.voice.VoiceStore;
import com.fadcam.ui.capture.voice.VoiceStrip;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Collections;

/** REB-CAM step 4: the recording view's pure rules and the recording folder. */
public final class VoiceViewRulesTest {
    private static int run, failed;

    private static void check(boolean ok, String what) {
        run++;
        if (!ok) { failed++; System.out.println("FAIL " + what); }
    }

    public static void main(String[] a) throws IOException {
        elapsed();
        reel();
        lookKey();
        parts();
        strip();
        store();
        System.out.println((failed == 0 ? "PASS " : "FAIL ") + (run - failed) + "/" + run + " voice recording view");
        if (failed > 0) System.exit(1);
    }

    static void elapsed() {
        VoiceElapsed e = new VoiceElapsed();
        e.begin();
        check(e.elapsed(1500) == 1500, "the clock counts the part being recorded");
        e.partEnded(1500);
        check(e.elapsed(0) == 1500, "a pause keeps the time so far");
        check(e.elapsed(250) == 1750, "resuming carries on from the paused time");
        e.partEnded(-5);
        check(e.elapsed(0) == 1500, "a negative part never winds the clock back");
        e.begin();
        check(e.elapsed(0) == 0, "a new session starts at zero");
        check(VoiceElapsed.bigClock(13_240).equals("0:13.24"), "the big clock shows hundredths");
        check(VoiceElapsed.bigClock(3_723_050).equals("1:02:03.05"), "past an hour the big clock shows hours");
        check(VoiceElapsed.bigClock(-10).equals("0:00.00"), "the big clock is never negative");
    }

    static void reel() {
        check(VoiceReel.advance(10f, 1000, false, 1f) == 10f, "the reels stand still when not recording");
        check(Math.abs(VoiceReel.advance(0f, 100, true, 0f) - 3f) < 1e-4, "quiet: a slow 30 degrees a second");
        check(Math.abs(VoiceReel.advance(0f, 100, true, 1f) - 4.5f) < 1e-4, "loud: half as fast again");
        check(VoiceReel.advance(0f, 5000, true, 0f) == VoiceReel.advance(0f, 100, true, 0f), "a stalled frame never makes the reels jump");
        float w = VoiceReel.advance(359f, 100, true, 0f);
        check(w >= 0f && w < 360f && Math.abs(w - 2f) < 1e-3, "the angle wraps past a full turn");
        check(VoiceReel.advance(5f, 100, true, 7f) == VoiceReel.advance(5f, 100, true, 1f), "a level above 1 counts as 1");
        check(VoiceReel.tapeShare(0) == 0f, "the tape starts on the left reel");
        check(Math.abs(VoiceReel.tapeShare(VoiceReel.TAPE_MS / 2) - 0.5f) < 1e-4, "half way the reels are even");
        check(VoiceReel.tapeShare(VoiceReel.TAPE_MS) == 0f, "a full side starts the tape again");
        check(VoiceReel.tapeShare(-1) == 0f, "no negative tape");
    }

    static void lookKey() {
        check(VoiceLookKey.parse(null).kind == VoiceLookKey.Kind.BARS, "no saved look shows bars");
        check(VoiceLookKey.parse("nonsense").kind == VoiceLookKey.Kind.BARS, "an unreadable look shows bars");
        check(VoiceLookKey.parse("studio:").kind == VoiceLookKey.Kind.BARS, "a Studio key with no id shows bars");
        VoiceLookKey s = VoiceLookKey.parse(VoiceLookKey.studio("neon:pulse"));
        check(s.kind == VoiceLookKey.Kind.STUDIO && s.id.equals("neon:pulse"), "a Studio style id with a colon survives");
        VoiceLookKey v = VoiceLookKey.parse("vislab:halo-drop");
        check(v.kind == VoiceLookKey.Kind.VISLAB && v.id.equals("halo-drop"), "a VisLab look reads back");
        check(v.key().equals("vislab:halo-drop") && VoiceLookKey.parse(VoiceLookKey.BARS).key().equals("bars"), "keys round-trip");
    }

    static void parts() {
        check(VoiceParts.nextName(Collections.<String>emptyList()).equals("part-001.wav"), "the first part is part-001");
        check(VoiceParts.nextName(Arrays.asList("part-001.wav", "part-007.wav", "voice.json", "part-x.wav")).equals("part-008.wav"),
                "the next part follows the highest, ignoring other files");
        check(VoiceParts.wavMs(44 + 2 * 44100, 44100) == 1000, "a second of 44.1k mono is 1000 ms");
        check(VoiceParts.wavMs(10, 44100) == 0, "a header-only file is empty");
        check(VoiceParts.wavMs(1000, 0) == 0, "no rate, no length");
    }

    static void strip() {
        check(VoiceStrip.spanMs(2000) == VoiceStrip.MIN_SPAN_MS, "a short take still spans ten seconds");
        check(VoiceStrip.spanMs(60_000) == 60_000, "a long take spans itself");
        check(VoiceStrip.flagX(5000, 10_000, 10f, 100f) == 60f, "a flag half way sits half way");
        check(VoiceStrip.flagX(20_000, 10_000, 10f, 100f) == 110f, "a flag past the end sits at the end");
        check(VoiceStrip.flagX(-1, 10_000, 10f, 100f) == 10f, "a flag before the start sits at the start");
        float[] xs = {10f, 50f, 52f};
        check(VoiceStrip.hit(51f, xs, 8f) == 2, "a tap between two close flags picks the later one");
        check(VoiceStrip.hit(12f, xs, 8f) == 0, "a tap near a flag picks it");
        check(VoiceStrip.hit(30f, xs, 8f) == -1, "a tap away from flags picks none");
    }

    static void store() throws IOException {
        File base = Files.createTempDirectory("voice-store").toFile();
        try {
            File d1 = VoiceStore.freshDir(base, "Voice recording");
            check(d1.mkdirs(), "a fresh folder can be made");
            File d2 = VoiceStore.freshDir(base, "Voice recording");
            check(d2.getName().equals("Voice recording 2"), "a taken name gets a number");
            VoiceStore st = new VoiceStore(d1);
            check(st.load().equals(VoiceState.EMPTY), "a new folder loads as an empty recording");
            File rec = new File(base, "voiceover_1.wav");
            try (FileOutputStream o = new FileOutputStream(rec)) { o.write(new byte[44 + 2 * 44100]); }
            String n1 = st.adopt(rec);
            check(n1.equals("part-001.wav") && new File(d1, n1).length() == 44 + 2 * 44100 && !rec.exists(),
                    "a finished part moves into the folder under its part name");
            File rec2 = new File(base, "voiceover_2.wav");
            try (FileOutputStream o = new FileOutputStream(rec2)) { o.write(new byte[100]); }
            check(st.adopt(rec2).equals("part-002.wav"), "the second part gets the next name");
            VoiceRecording r = new VoiceRecording();
            r.append(n1, 1000);
            long id = r.drop(400);
            r.rename(id, "chorus");
            st.save(r.state());
            st.save(r.state());
            check(st.load().equals(r.state()), "saving twice and loading gives the recording back");
            check(!new File(d1, VoiceParts.JSON + ".tmp").exists(), "no temp file is left behind");
            check(st.resolve(n1).equals(new File(d1, n1)), "a part name resolves inside the folder");
            File abs = new File(base, "x.wav").getAbsoluteFile();
            check(st.resolve(abs.getPath()).equals(abs), "an absolute path resolves as itself");
            try (FileOutputStream o = new FileOutputStream(new File(d1, VoiceParts.JSON))) { o.write("{broken".getBytes()); }
            boolean refused;
            try { st.load(); refused = false; } catch (IOException e) { refused = true; }
            check(refused, "a broken save is reported, not read as empty");
        } finally {
            deleteAll(base);
        }
    }

    private static void deleteAll(File f) {
        File[] kids = f.listFiles();
        if (kids != null) for (File k : kids) deleteAll(k);
        f.delete();
    }
}
