package cc.joycreator.watch;

import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.graphics.Bitmap;
import android.media.MediaMetadataRetriever;
import android.os.Bundle;
import android.util.Log;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.fadcam.motion.OldRule;
import com.fadcam.motion.domain.detector.EfficientDetLite1Detector;
import com.fadcam.motion.domain.state.MotionStateMachine.TransitionAction;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.nio.ByteBuffer;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/** Old and new on the same pictures. Numbers only; reads films, changes nothing. */
@RunWith(AndroidJUnit4.class)
public class OldNewTest {
    private static void say(String f, Object... a) {
        String s = String.format(Locale.US, f, a);
        Log.i("OldNew", s);
        Bundle b = new Bundle();
        b.putString("stream", "OLDNEW " + s + "\n");
        InstrumentationRegistry.getInstrumentation().sendStatus(0, b);
    }

    @Test
    public void drawnScenes() {
        int oldRight = 0, newRight = 0, all = 0;
        for (int k = 0; k < WatchScenes.ALL.length; k++) {
            WatchScenes scene = new WatchScenes(k, 1);
            OldRule old = new OldRule(80, null);
            Movement movement = new Movement();
            Watcher now = new Watcher();
            String o = "", n = "";
            float op = 0, np = 0;
            long ot = 0, nt = 0;
            int looks = 25 * WatchScenes.FPS;
            for (int i = 0; i < looks; i++) {
                byte[] p = scene.look(i);
                long at = 5000 + i * 1000L / WatchScenes.FPS, t0 = System.nanoTime();
                TransitionAction a = old.processMotionFrame(old.motionDetector.detectScore(ByteBuffer.wrap(p), 320, 180, 320, 1), null, at);
                long t1 = System.nanoTime();
                Movement.Look l = movement.look(ByteBuffer.wrap(p), 320, 180, 320, 1, at);
                StartStop.Say s = now.look(l, Collections.emptyList(), at, 80, 220, 10000);
                nt += System.nanoTime() - t1;
                ot += t1 - t0;
                op = Math.max(op, old.score);
                np = Math.max(np, now.level());
                if (a == TransitionAction.START_RECORDING) o += String.format(Locale.US, " %.1f", i / 6f);
                if (s == StartStop.Say.START) n += String.format(Locale.US, " %.1f", i / 6f);
            }
            boolean want = WatchScenes.ALL[k][1].equals("1");
            all++;
            if (want == !o.isEmpty()) oldRight++;
            if (want == !n.isEmpty()) newRight++;
            say("scene %-38s %s | old%s peak %.2f, %.2f ms | new%s peak %.2f, %.2f ms", WatchScenes.ALL[k][0], want ? "film" : "leave",
                    o.isEmpty() ? " no" : o, op, ot / 1e6 / looks, n.isEmpty() ? " no" : n, np, nt / 1e6 / looks);
        }
        say("scenes right: old %d, new %d of %d", oldRight, newRight, all);
        assertTrue("new is worse than old", newRight >= oldRight);
    }

    /** Real films of this phone: what each says at the same pictures, and the names each finds. */
    @Test
    public void realFilms() throws Exception {
        Context c = InstrumentationRegistry.getInstrumentation().getTargetContext();
        Names names = new Names(c);
        EfficientDetLite1Detector oldNames = new EfficientDetLite1Detector(c);
        say("names here: old %b, new %b", oldNames.isAvailable(), names.works());
        List<File> films = new java.util.ArrayList<>();
        for (File d : new File[]{c.getExternalFilesDir(null), c.getFilesDir()}) collect(d, films);
        say("%d camera films of 2 MB and more", films.size());
        films.sort((x, y) -> Long.compare(y.length(), x.length()));
        while (films.size() > 8) films.remove(films.size() - 1 - films.size() % 2 * (films.size() / 2));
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
            long ms = Long.parseLong(r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION));
            OldRule old = new OldRule(80, oldNames);
            Movement movement = new Movement();
            Watcher now = new Watcher();
            int looks = 0, both = 0, oldOnly = 0, newOnly = 0, oStarts = 0, nStarts = 0, oFilms = 0, nFilms = 0, alls = 0;
            long ot = 0, nt = 0;
            double apart = 0, move = 0;
            for (long at = 0; at < Math.min(ms, 30000); at += 200) {
                Bitmap whole = r.getScaledFrameAtTime(at * 1000, MediaMetadataRetriever.OPTION_CLOSEST, 1280, 1280);
                if (whole == null) continue;
                int w = whole.getWidth() & ~1, h = whole.getHeight() & ~1;
                byte[] nv = nv21(whole, w, h);
                byte[] u = new byte[w / 2 * (h / 2)], v = new byte[u.length], y = java.util.Arrays.copyOf(nv, w * h);
                for (int i = 0; i < u.length; i++) {
                    v[i] = nv[w * h + 2 * i];
                    u[i] = nv[w * h + 2 * i + 1];
                }
                looks++;
                long t0 = System.nanoTime();
                old.given = oldNames.detect(new EfficientDetLite1Detector.FramePacket(w, h, w, 1, w / 2, 1, y, u, v));
                TransitionAction a = old.processMotionFrame(old.motionDetector.detectScore(ByteBuffer.wrap(y), w, h, w, 1), null, 5000 + at);
                long t1 = System.nanoTime();
                Movement.Look l = movement.look(ByteBuffer.wrap(y), w, h, w, 1, 5000 + at);
                List<Thing> seen = names.in(new CameraPicture(w, h, nv));
                StartStop.Say s = now.look(l, seen, 5000 + at, 80, 220, 10000);
                nt += System.nanoTime() - t1;
                ot += t1 - t0;
                if (a == TransitionAction.START_RECORDING) oStarts++;
                if (s == StartStop.Say.START) nStarts++;
                if (old.state().equals("RECORDING") || old.state().equals("POST_ROLL")) oFilms++;
                if (now.stage() == StartStop.Stage.FILMING || now.stage() == StartStop.Stage.TAIL) nFilms++;
                if (l.all) alls++;
                move += l.level;
                EfficientDetLite1Detector.DetectionResult of = oldNames.choosePrimary(old.given);
                Thing nf = Thing.first(seen);
                boolean o5 = of != null && of.confidence >= 0.5f, n5 = nf != null && nf.sure >= 0.5f;
                if (o5 && n5 && of.className.equals(nf.name)) {
                    both++;
                    apart = Math.max(apart, Math.abs(of.centerX - nf.x) + Math.abs(of.centerY - nf.y));
                } else if (o5) oldOnly++;
                else if (n5) newOnly++;
                whole.recycle();
            }
            r.release();
            say("film %d (%.1f s, %d looks): old starts %d films %d | new starts %d films %d, whole picture moved %d, mean level %.2f"
                            + " | surest thing alike %d (at most %.3f apart), old only %d, new only %d | a look costs old %.0f ms, new %.0f ms",
                    num, ms / 1000f, looks, oStarts, oFilms, nStarts, nFilms, alls, move / Math.max(1, looks), both, apart, oldOnly, newOnly,
                    ot / 1e6 / Math.max(1, looks), nt / 1e6 / Math.max(1, looks));
        }
    }

    /** Up to twelve of this phone's camera films, spread over all there are. */
    static void films(Context c, List<File> to) {
        List<File> all = new java.util.ArrayList<>();
        for (File d : new File[]{c.getExternalFilesDir(null), c.getFilesDir()}) any(d, all);
        all.sort((x, y) -> x.getName().compareTo(y.getName()));
        for (int i = 0; i < 12 && i < all.size(); i++) to.add(all.get(all.size() <= 12 ? i : i * (all.size() - 1) / 11));
    }

    private static void any(File d, List<File> to) {
        File[] all = d == null ? null : d.listFiles();
        if (all == null) return;
        for (File f : all) {
            if (f.isDirectory()) any(f, to);
            else if (f.getName().endsWith(".mp4") && f.length() > 700_000 && f.getPath().contains("Camera") && f.canRead()) to.add(f);
        }
    }

    private static void collect(File d, List<File> to) {
        File[] all = d == null ? null : d.listFiles();
        if (all == null) return;
        for (File f : all) {
            if (f.isDirectory()) collect(f, to);
            else if (f.getName().endsWith(".mp4") && f.length() > 2_000_000 && f.getPath().contains("Camera") && f.canRead()) to.add(f);
        }
    }

    static byte[] nv21(Bitmap b, int w, int h) {
        int[] px = new int[w * h];
        b.getPixels(px, 0, w, 0, 0, w, h);
        byte[] out = new byte[w * h * 3 / 2];
        for (int i = 0; i < px.length; i++) {
            int r = px[i] >> 16 & 255, g = px[i] >> 8 & 255, bl = px[i] & 255, x = i % w, y = i / w;
            out[i] = c(0.299f * r + 0.587f * g + 0.114f * bl);
            if ((x & 1) == 0 && (y & 1) == 0) {
                int at = w * h + y / 2 * w + x;
                out[at] = c(128 + 0.5f * r - 0.418688f * g - 0.081312f * bl);
                out[at + 1] = c(128 - 0.168736f * r - 0.331264f * g + 0.5f * bl);
            }
        }
        return out;
    }

    private static byte c(float v) {
        return (byte) Math.max(0, Math.min(255, Math.round(v)));
    }
}
