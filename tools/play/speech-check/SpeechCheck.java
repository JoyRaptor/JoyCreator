package cc.joycreator.speechcheck;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.net.Uri;
import android.os.Bundle;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * SH1-b: does offline speech-to-text work in the shrunk Play build? Runs in the installed app's own process and calls its
 * TranscriptionEngine (Fast timing), the code behind Studio's Transcript. No screen, no taps, no project is made.
 * The app's classes are reached by name, so the app under test is the Play APK exactly as built.
 * Other speech models: am instrument -e models ACCURATE,WHISPER_BASE_EN (names of TranscriptionEngine.ModelType).
 * Control: a silent clip must give none of the words, otherwise a pass means nothing.
 */
public class SpeechCheck extends Instrumentation {
    private static final String T = "com.fadcam.ui.faditor.transcript.";
    private static final String[] WORDS = {"purple", "elephant", "garden", "record", "voice", "movie", "paint"};
    private final StringBuilder out = new StringBuilder();
    private boolean failed;
    private String model = "FAST", models = "FAST";

    @Override public void onCreate(Bundle args) { super.onCreate(args); if (args != null && args.getString("models") != null) models = args.getString("models"); start(); }

    @Override public void onStart() {
        super.onStart();
        for (String m : models.split(",")) try {
            model = m;
            String said = transcribe("TEST_speech.mp4", 7500, 12);
            int n = found(said);
            say(n >= 3, "speech, " + m + ": " + n + " of 7 spoken words found; heard: \"" + said + "\"");
            String quiet = transcribe("TEST_silence.mp4", 4000, 3);
            int q = found(quiet);
            say(q == 0, "control, " + m + ": the silent clip gave " + q + " of the words; heard: \"" + quiet + "\"");
        } catch (Throwable e) {
            say(false, "speech, " + m + ": " + e);
        }
        Bundle b = new Bundle();
        b.putString(REPORT_KEY_STREAMRESULT, "\n" + out + (failed ? "RESULT FAIL\n" : "RESULT PASS\n"));
        finish(failed ? Activity.RESULT_CANCELED : Activity.RESULT_OK, b);
    }

    private String transcribe(String asset, long lengthMs, int minutes) throws Exception {
        final Context app = getTargetContext().getApplicationContext();
        File clip = new File(app.getCacheDir(), asset);
        try (InputStream in = getContext().getAssets().open(asset); OutputStream o = new FileOutputStream(clip)) {
            byte[] b = new byte[16384];
            for (int n; (n = in.read(b)) > 0; ) o.write(b, 0, n);
        }
        ClassLoader cl = app.getClassLoader();
        Class<?> engineClass = cl.loadClass(T + "TranscriptionEngine");
        Class<?> typeClass = cl.loadClass(T + "TranscriptionEngine$ModelType");
        Class<?> callbackClass = cl.loadClass(T + "TranscriptionEngine$Callback");
        final CountDownLatch done = new CountDownLatch(1);
        final Object[] result = new Object[1];
        final String[] error = new String[1];
        Object callback = Proxy.newProxyInstance(cl, new Class<?>[]{callbackClass}, (proxy, m, a) -> {
            switch (m.getName()) {
                case "onResult": result[0] = a[0]; done.countDown(); return null;
                case "onError": error[0] = String.valueOf(a[0]); done.countDown(); return null;
                case "hashCode": return System.identityHashCode(proxy);
                case "equals": return proxy == a[0];
                case "toString": return "SpeechCheck callback";
                default: return null;
            }
        });
        Object engine = engineClass.getConstructor(Context.class).newInstance(app);
        Method run = engineClass.getMethod("transcribe", Uri.class, long.class, long.class, typeClass, callbackClass);
        try {
            run.invoke(engine, Uri.fromFile(clip), 0L, lengthMs, typeClass.getField(model).get(null), callback);
            if (!done.await(minutes, TimeUnit.MINUTES)) throw new Exception(asset + ": no answer in " + minutes + " min");
        } finally {
            engineClass.getMethod("shutdown").invoke(engine);
            clip.delete();
        }
        if (error[0] != null) throw new Exception(asset + ": the app said: " + error[0]);
        StringBuilder text = new StringBuilder();
        for (Object w : (List<?>) result[0].getClass().getField("words").get(result[0])) {
            text.append(text.length() > 0 ? " " : "").append(w.getClass().getField("text").get(w));
        }
        return text.toString();
    }

    private static int found(String text) {
        String t = " " + text.toLowerCase(Locale.US).replaceAll("[^a-z]+", " ") + " ";
        int n = 0;
        for (String w : WORDS) if (t.contains(" " + w + " ")) n++;
        return n;
    }

    private void say(boolean ok, String line) {
        failed |= !ok;
        out.append(ok ? "PASS " : "FAIL ").append(line).append('\n');
        android.util.Log.i("SpeechCheck", (ok ? "PASS " : "FAIL ") + line);
    }
}
