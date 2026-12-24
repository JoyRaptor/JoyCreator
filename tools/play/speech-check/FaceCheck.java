package cc.joycreator.speechcheck;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.os.Bundle;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;

/**
 * SH1-b: does the shrunk Play build find and follow a face? Runs in the installed app's own process and calls its FaceTracker (FFmpeg
 * and the MediaPipe face model, the ones behind Lock on my eyes, Follow my face and the Avatar room) on the project's drawn face
 * that drifts and tilts: nobody's likeness. Control: a black clip must give no face, otherwise a pass means nothing.
 * Not covered: a real person, and the live camera.
 */
public class FaceCheck extends Instrumentation {
    private static final String P = "com.fadcam.ui.player.edit.";
    private final StringBuilder out = new StringBuilder();
    private boolean failed;

    @Override public void onCreate(Bundle args) { super.onCreate(args); start(); }

    @Override public void onStart() {
        super.onStart();
        try {
            double[] f = look("synthetic-face.mp4", 8000, 960, 540, 30);
            say(f[0] > 0.9 && f[1] > 0.02, String.format(java.util.Locale.ROOT,
                    "face: found in %.0f%% of %d looks, and followed over %.0f%% of the picture's width", f[0] * 100, (int) f[2], f[1] * 100));
            double[] c = look("TEST_silence.mp4", 4000, 320, 240, 15);
            say(c[0] == 0 && c[2] > 20, String.format(java.util.Locale.ROOT, "control: a face in %.0f%% of %d looks at a black clip", c[0] * 100, (int) c[2]));
        } catch (Throwable e) {
            Throwable why = e.getCause() != null ? e.getCause() : e;
            say(false, "face: " + why);
            android.util.Log.w("SpeechCheck", why);
        }
        Bundle b = new Bundle();
        b.putString(REPORT_KEY_STREAMRESULT, "\n" + out + (failed ? "RESULT FAIL\n" : "RESULT PASS\n"));
        finish(failed ? Activity.RESULT_CANCELED : Activity.RESULT_OK, b);
    }

    /** {share of looks with a face, how far the eyes' middle went as a share of the width, how many looks} */
    private double[] look(String asset, long ms, int w, int h, double fps) throws Exception {
        Context app = getTargetContext().getApplicationContext();
        File clip = new File(app.getCacheDir(), asset);
        try (InputStream in = getContext().getAssets().open(asset); OutputStream o = new FileOutputStream(clip)) {
            byte[] b = new byte[16384];
            for (int n; (n = in.read(b)) > 0; ) o.write(b, 0, n);
        }
        try {
            ClassLoader cl = app.getClassLoader();
            Class<?> facts = cl.loadClass(P + "MediaFacts");
            Object f = facts.getConstructor(long.class, int.class, int.class, double.class, boolean.class, boolean.class, long.class, String.class,
                    long.class, String.class).newInstance(ms, w, h, fps, true, true, 0L, "aac", clip.length(), "mp4");
            double[] times = new double[(int) (ms * fps / 1000)];
            for (int i = 0; i < times.length; i++) times[i] = i / fps;
            Method track = null;
            for (Method m : cl.loadClass(P + "FaceTracker").getDeclaredMethods()) if (m.getName().equals("track")) track = m;
            if (track == null) throw new Exception("FaceTracker.track is gone");
            track.setAccessible(true);
            List<?> all = (List<?>) track.invoke(null, app, clip.getAbsolutePath(), f, times, null);
            int seen = 0;
            double lo = 1, hi = 0;
            for (Object s : all) {
                Field e = s.getClass().getDeclaredField("eyes");
                e.setAccessible(true);
                double[] eyes = (double[]) e.get(s);
                if (eyes == null) continue;
                seen++;
                double x = (eyes[0] + eyes[2]) / 2 / w;
                lo = Math.min(lo, x);
                hi = Math.max(hi, x);
            }
            return new double[]{all.isEmpty() ? 0 : (double) seen / all.size(), Math.max(0, hi - lo), all.size()};
        } finally {
            clip.delete();
        }
    }

    private void say(boolean ok, String line) {
        failed |= !ok;
        out.append(ok ? "PASS " : "FAIL ").append(line).append('\n');
        android.util.Log.i("SpeechCheck", (ok ? "PASS " : "FAIL ") + line);
    }
}
