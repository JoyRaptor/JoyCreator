package cc.joycreator.watch;

import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.graphics.Bitmap;
import android.media.MediaMetadataRetriever;
import android.os.Bundle;
import android.util.Log;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.fadcam.motion.domain.detector.EfficientDetLite1Detector;
import com.fadcam.motion.domain.detector.FrameDiffMotionDetector;
import com.fadcam.motion.domain.detector.MotionDetector;
import com.fadcam.motion.domain.detector.OpenCvMog2MotionDetector;
import com.fadcam.motion.domain.state.MotionStateMachine.TransitionAction;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * The old watching and deciding as a phone really runs it (OpenCV's detector and the old person finder) beside ours, on the same
 * pictures (FR1-d3). The PC test (tools/jvm-harness/run-watcholdnew.sh) can only run the old fallback detector; this is the rest.
 * It reads films and changes nothing. What it found goes to the log and to the test's own output, each line beginning OLDNEW.
 *
 * <p>Run on a real phone: {@code adb shell am instrument -w -e class cc.joycreator.watch.OldNewPhoneTest
 * [-e films /sdcard/Download/still-films] <test package>/androidx.test.runner.AndroidJUnitRunner}. Without {@code films} it takes
 * up to eight of the camera films the app itself keeps on this phone.</p>
 */
// EMU-ARM-ONLY: OpenCV and both person finders are ARM code
@RunWith(AndroidJUnit4.class)
public class OldNewPhoneTest {
    private static final int EASILY = 80, LAST_MS = 220, TAIL_MS = 10000;

    private static void say(String f, Object... a) {
        String s = String.format(Locale.US, f, a);
        Log.i("OldNew", s);
        Bundle b = new Bundle();
        b.putString("stream", "OLDNEW " + s + "\n");
        InstrumentationRegistry.getInstrumentation().sendStatus(0, b);
    }

    /** The old detector this phone would use in a take: OpenCV's when it loads, else the frame difference. */
    private static MotionDetector oldDetector() {
        try {
            return new OpenCvMog2MotionDetector();
        } catch (Throwable none) {
            return new FrameDiffMotionDetector();
        }
    }

    /** The drawn scenes, whose right answer is known: the old one with OpenCV against ours. No finder: nobody real is in them. */
    @Test
    public void drawnScenes() {
        boolean openCv = oldDetector() instanceof OpenCvMog2MotionDetector;
        say("old detector on this phone: %s", openCv ? "OpenCV" : "frame difference (OpenCV did not load)");
        int oldRight = 0, newRight = 0, n = WatchScenes.ALL.length;
        for (int k = 0; k < n; k++) {
            WatchScenes scene = new WatchScenes(k, 1);
            OldGlue old = new OldGlue(oldDetector(), openCv, EASILY, LAST_MS, TAIL_MS);
            Movement movement = new Movement();
            Watcher ours = new Watcher();
            StringBuilder o = new StringBuilder(), w = new StringBuilder();
            float oPeak = 0, wPeak = 0;
            long oNs = 0, wNs = 0;
            int looks = 35 * WatchScenes.FPS;
            for (int i = 0; i < looks; i++) {
                byte[] p = scene.look(i);
                long now = 5000 + i * 1000L / WatchScenes.FPS, t0 = System.nanoTime();
                TransitionAction a = old.look(ByteBuffer.wrap(p), WatchScenes.W, WatchScenes.H, WatchScenes.W, 1, 0, now);
                long t1 = System.nanoTime();
                StartStop.Say s = ours.look(movement.look(ByteBuffer.wrap(p), WatchScenes.W, WatchScenes.H, WatchScenes.W, 1, now),
                        Collections.<Thing>emptyList(), now, EASILY, LAST_MS, TAIL_MS);
                wNs += System.nanoTime() - t1;
                oNs += t1 - t0;
                oPeak = Math.max(oPeak, old.score);
                wPeak = Math.max(wPeak, ours.level());
                String t = String.format(Locale.US, "%.1f", i / (float) WatchScenes.FPS);
                if (a != TransitionAction.NONE) o.append(a == TransitionAction.START_RECORDING ? " +" : " -").append(t);
                if (s != StartStop.Say.NOTHING) w.append(s == StartStop.Say.START ? " +" : " -").append(t);
            }
            boolean want = WatchScenes.ALL[k][1].equals("1");
            if (want == right(o.toString())) oldRight++;
            if (want == right(w.toString())) newRight++;
            say("scene %-38s %-5s | old%s (peak %.2f, %.2f ms a look) | ours%s (peak %.2f, %.2f ms a look)", WatchScenes.ALL[k][0],
                    want ? "film" : "leave", o.length() == 0 ? " no take" : o, oPeak, oNs / 1e6 / looks, w.length() == 0 ? " no take" : w, wPeak, wNs / 1e6 / looks);
        }
        say("scenes decided rightly (the thing is there from 10.0 to 20.0; in time is a take begun by 11.5): old %d, ours %d of %d", oldRight, newRight, n);
        assertTrue("ours decides fewer scenes rightly than the old one: " + newRight + " against " + oldRight, newRight >= oldRight);
    }

    /** A first take begun between 10.0 and 11.5. */
    private static boolean right(String takes) {
        if (!takes.startsWith(" +")) return false;
        int end = takes.indexOf(' ', 2);
        float at = Float.parseFloat(end < 0 ? takes.substring(2) : takes.substring(2, end));
        return at >= WatchScenes.FROM && at <= WatchScenes.FROM + 1.5f;
    }

    /** Real films: what each decides at the same pictures, the names each finds, and what a look costs. Numbers only. */
    @Test
    public void realFilms() throws Exception {
        Context c = InstrumentationRegistry.getInstrumentation().getTargetContext();
        String folder = InstrumentationRegistry.getArguments().getString("films");
        Names names = new Names(c);
        EfficientDetLite1Detector oldNames = new EfficientDetLite1Detector(c);
        boolean openCv = oldDetector() instanceof OpenCvMog2MotionDetector;
        say("on this phone: old detector %s, old finder %b, our finder %b", openCv ? "OpenCV" : "frame difference", oldNames.isAvailable(), names.works());
        List<File> films = new ArrayList<>();
        if (folder != null) collect(new File(folder), films, false);
        else for (File d : new File[]{c.getExternalFilesDir(null), c.getFilesDir()}) collect(d, films, true);
        Collections.sort(films);
        while (films.size() > 8 && folder == null) films.remove(films.size() / 2);
        say("%d films%s", films.size(), folder == null ? " of this app's camera folders" : " in " + folder);
        int num = 0;
        for (File f : films) {
            num++;
            MediaMetadataRetriever r = new MediaMetadataRetriever();
            try {
                r.setDataSource(f.getPath());
            } catch (RuntimeException broken) {
                say("film %d cannot be read", num);
                continue;
            }
            String length = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
            long ms = length == null ? 0 : Long.parseLong(length);
            OldGlue old = new OldGlue(oldDetector(), openCv, EASILY, LAST_MS, TAIL_MS);
            Movement movement = new Movement();
            Watcher ours = new Watcher();
            StringBuilder o = new StringBuilder(), w = new StringBuilder();
            int looks = 0, oFilms = 0, wFilms = 0, alike = 0, alls = 0, sameThing = 0, oldOnly = 0, oursOnly = 0, oPerson = 0, wPerson = 0;
            long oNs = 0, wNs = 0;
            for (long at = 0; at < Math.min(ms, 60000); at += 1000 / 6) {
                Bitmap whole = r.getScaledFrameAtTime(at * 1000, MediaMetadataRetriever.OPTION_CLOSEST, 1280, 1280);
                if (whole == null) continue;
                Bitmap picture = whole.getConfig() == Bitmap.Config.ARGB_8888 ? whole : whole.copy(Bitmap.Config.ARGB_8888, false);
                int pw = picture.getWidth(), ph = picture.getHeight();
                byte[] grey = grey(picture, pw, ph);
                long now = 5000 + at, t0 = System.nanoTime();
                List<EfficientDetLite1Detector.DetectionResult> oldSeen = oldNames.detect(picture);
                float person = oldNames.bestPersonConfidence(oldSeen);
                TransitionAction a = old.look(ByteBuffer.wrap(grey), pw, ph, pw, 1, person, now);
                long t1 = System.nanoTime();
                Movement.Look l = movement.look(ByteBuffer.wrap(grey), pw, ph, pw, 1, now);
                List<Thing> seen = names.in(picture);
                StartStop.Say s = ours.look(l, seen, now, EASILY, LAST_MS, TAIL_MS);
                wNs += System.nanoTime() - t1;
                oNs += t1 - t0;
                String t = String.format(Locale.US, "%.1f", at / 1000f);
                if (a != TransitionAction.NONE) o.append(a == TransitionAction.START_RECORDING ? " +" : " -").append(t);
                if (s != StartStop.Say.NOTHING) w.append(s == StartStop.Say.START ? " +" : " -").append(t);
                boolean of = old.films(), wf = ours.stage() == StartStop.Stage.FILMING || ours.stage() == StartStop.Stage.TAIL;
                if (of) oFilms++;
                if (wf) wFilms++;
                if (of == wf) alike++;
                if (l.all) alls++;
                if (person >= 0.6f) oPerson++;
                if (Thing.person(seen) >= 0.6f) wPerson++;
                EfficientDetLite1Detector.DetectionResult first = oldNames.choosePrimary(oldSeen);
                Thing ourFirst = Thing.first(seen);
                boolean o5 = first != null && first.confidence >= 0.5f, w5 = ourFirst != null && ourFirst.sure >= 0.5f;
                if (o5 && w5 && first.className.equals(ourFirst.name)) sameThing++;
                else if (o5) oldOnly++;
                else if (w5) oursOnly++;
                looks++;
                if (picture != whole) picture.recycle();
                whole.recycle();
            }
            r.release();
            int all = Math.max(1, looks);
            say("film %d (%.0f s, %d looks): old films %d%%, takes%s | ours %d%%, takes%s | alike in %d%% of looks; ours saw the whole picture"
                            + " move %d times | a person surely seen: old %d looks, ours %d | surest thing the same %d, only old %d, only ours %d"
                            + " | a look costs old %.0f ms, ours %.0f ms",
                    num, ms / 1000f, looks, 100 * oFilms / all, o.length() == 0 ? " none" : o, 100 * wFilms / all, w.length() == 0 ? " none" : w,
                    100 * alike / all, alls, oPerson, wPerson, sameThing, oldOnly, oursOnly, oNs / 1e6 / all, wNs / 1e6 / all);
        }
        names.close();
        oldNames.close();
    }

    private static void collect(File d, List<File> to, boolean cameraOnly) {
        File[] all = d == null ? null : d.listFiles();
        if (all == null) return;
        for (File f : all) {
            if (f.isDirectory()) collect(f, to, cameraOnly);
            else if (f.getName().endsWith(".mp4") && f.canRead() && (!cameraOnly || f.length() > 2_000_000 && f.getPath().contains("Camera"))) to.add(f);
        }
    }

    private static byte[] grey(Bitmap b, int w, int h) {
        int[] px = new int[w * h];
        b.getPixels(px, 0, w, 0, 0, w, h);
        byte[] out = new byte[w * h];
        for (int i = 0; i < px.length; i++) {
            int p = px[i];
            out[i] = (byte) Math.min(255, Math.round(0.299f * (p >> 16 & 255) + 0.587f * (p >> 8 & 255) + 0.114f * (p & 255)));
        }
        return out;
    }
}
