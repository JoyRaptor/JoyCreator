package cc.joycreator.watch;

import android.content.Context;
import android.graphics.Bitmap;
import android.media.MediaMetadataRetriever;
import android.util.Log;

import androidx.test.platform.app.InstrumentationRegistry;

import com.fadcam.motion.domain.detector.EfficientDetLite1Detector;

import org.junit.Test;

import java.io.File;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/** Does halving the picture first cost names? Old, ours halved and ours whole on the same looks. Numbers only. */
public class FindersTest {
    private static final String[] WHO = {"old", "halved", "whole"};

    @Test public void compare() throws Exception {
        Context c = InstrumentationRegistry.getInstrumentation().getTargetContext();
        Names names = new Names(c);
        EfficientDetLite1Detector old = new EfficientDetLite1Detector(c);
        List<File> films = new java.util.ArrayList<>();
        OldNewTest.films(c, films);
        int num = 0;
        for (File f : films) {
            if (++num > 12) break;
            MediaMetadataRetriever r = new MediaMetadataRetriever();
            try {
                r.setDataSource(f.getPath());
                String d = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
                long ms = d == null ? 0 : Long.parseLong(d);
                one(num, r, ms, names, old);
            } catch (RuntimeException e) {
                Log.i("OldNew", "finders film " + num + " cannot be read");
            }
            r.release();
        }
        Log.i("OldNew", "finders done, films " + films.size());
        names.close();
        old.close();
    }

    private static void one(int num, MediaMetadataRetriever r, long ms, Names names, EfficientDetLite1Detector old) {
        int looks = 0, namedDifferently = 0;
        int[] half = new int[3], fifth = new int[3], person = new int[3];
        double[] top = new double[3], nanos = new double[3];
        int[][] onlyThan = new int[3][3];
        for (long at = 0; at < Math.min(ms, 30000); at += 200) {
            Bitmap b = r.getScaledFrameAtTime(at * 1000, MediaMetadataRetriever.OPTION_CLOSEST, 1280, 1280);
            if (b == null) continue;
            int w = b.getWidth() & ~1, h = b.getHeight() & ~1;
            byte[] nv = OldNewTest.nv21(b, w, h);
            byte[] y = java.util.Arrays.copyOf(nv, w * h), u = new byte[w / 2 * (h / 2)], v = new byte[u.length];
            for (int i = 0; i < u.length; i++) {
                v[i] = nv[w * h + 2 * i];
                u[i] = nv[w * h + 2 * i + 1];
            }
            looks++;
            float[] sure = new float[3];
            String[] name = {"", "", ""};
            long t = System.nanoTime();
            List<EfficientDetLite1Detector.DetectionResult> o = old.detect(new EfficientDetLite1Detector.FramePacket(w, h, w, 1, w / 2, 1, y, u, v));
            nanos[0] += System.nanoTime() - t;
            EfficientDetLite1Detector.DetectionResult first = old.choosePrimary(o);
            if (first != null) {
                sure[0] = first.confidence;
                name[0] = first.className;
            }
            if (old.bestPersonConfidence(o) >= 0.4f) person[0]++;
            CameraPicture p = new CameraPicture(w, h, nv);
            for (int k = 1; k < 3; k++) {
                t = System.nanoTime();
                List<Thing> seen = names.in(p.bitmap(k == 1 ? 768 : 4096));
                nanos[k] += System.nanoTime() - t;
                Thing n = Thing.first(seen);
                if (n != null) {
                    sure[k] = n.sure;
                    name[k] = n.name;
                }
                if (Thing.person(seen) >= 0.4f) person[k]++;
            }
            for (int k = 0; k < 3; k++) {
                top[k] += sure[k];
                if (sure[k] >= 0.5f) half[k]++;
                if (sure[k] >= 0.2f) fifth[k]++;
                for (int j = 0; j < 3; j++) if (sure[k] >= 0.5f && sure[j] < 0.5f) onlyThan[k][j]++;
            }
            if (sure[0] >= 0.5f && sure[1] >= 0.5f && !name[0].equals(name[1])) namedDifferently++;
            b.recycle();
        }
        if (looks == 0) return;
        for (int k = 0; k < 3; k++) {
            Log.i("OldNew", String.format(Locale.US, "finders film %d (%d looks) %-6s: 50%% sure in %d, 20%% in %d, a person in %d, mean %.3f, over 50%% where old is not %d, old over where it is not %d, %.0f ms",
                    num, looks, WHO[k], half[k], fifth[k], person[k], top[k] / looks, onlyThan[k][0], onlyThan[0][k], nanos[k] / 1e6 / looks));
        }
        Log.i("OldNew", "finders film " + num + ": old and halved both over 50% but by another name in " + namedDifferently);
    }
}
