package com.fadcam.looks;

import android.util.Log;

import androidx.annotation.NonNull;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.fadcam.ui.faditor.transcript.Transcript;
import com.fadcam.ui.faditor.transcript.TranscriptWord;
import com.fadcam.ui.faditor.transcript.TranscriptionEngine;
import com.fadcam.ui.faditor.transcript.WhisperNative;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.vosk.Model;
import org.vosk.Recognizer;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.zip.GZIPInputStream;

/**
 * A measurement, not for landing (STU-wordneighbour): which times the app's own recognisers give the words of a made voice whose true
 * times are known. Windows' voices, nobody's own. The sound is handed over ready, since the emulator has no ffmpeg; the model, the pieces
 * it is fed in and the reading of its answer are the app's. The words go to the log as WORDTIMES.
 */
@RunWith(AndroidJUnit4.class)
public final class WordTimesProbe {
    private static final TranscriptionEngine.Callback QUIET = new TranscriptionEngine.Callback() {
        @Override public void onProgress(@NonNull String status, float fraction) { }
        @Override public void onResult(@NonNull Transcript transcript) { }
        @Override public void onError(@NonNull String message) { }
    };

    private static byte[] sound(String voice) throws Exception {
        try (InputStream in = new GZIPInputStream(InstrumentationRegistry.getInstrumentation().getContext().getAssets().open("wordtimes/" + voice + ".pcmz"))) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] b = new byte[65536];
            for (int n; (n = in.read(b)) > 0; ) out.write(b, 0, n);
            return out.toByteArray();
        }
    }

    private static Object own(TranscriptionEngine e, String name, Object... a) throws Exception {
        for (Method m : TranscriptionEngine.class.getDeclaredMethods()) {
            if (!m.getName().equals(name) || m.getParameterCount() != a.length) continue;
            m.setAccessible(true);
            return m.invoke(e, a);
        }
        throw new AssertionError("no " + name);
    }

    private static void tell(String model, String voice, Transcript t) {
        for (TranscriptWord w : t.words) Log.i("WORDTIMES", model + "\t" + voice + "\t" + w.startMs + "\t" + w.endMs + "\t" + w.text);
        Log.i("WORDTIMES", model + "\t" + voice + "\tend\t" + t.words.size());
        if (t.words.size() < 40) throw new AssertionError(model + " heard only " + t.words.size() + " words of " + voice);
    }

    private static void vosk(TranscriptionEngine.ModelType type) throws Exception {
        TranscriptionEngine e = new TranscriptionEngine(Look.app());
        try (Model model = new Model(((File) own(e, "ensureModel", type, QUIET)).getAbsolutePath())) {
            for (String voice : new String[]{"david", "zira"}) {
                byte[] s = sound(voice);
                Transcript t = new Transcript();
                try (Recognizer r = new Recognizer(model, 16000f)) {
                    r.setWords(true);
                    for (int i = 0; i < s.length; i += 8192) {
                        byte[] b = Arrays.copyOfRange(s, i, Math.min(s.length, i + 8192));
                        if (r.acceptWaveForm(b, b.length)) own(e, "parseWords", r.getResult(), 0L, t);
                    }
                    own(e, "parseWords", r.getFinalResult(), 0L, t);
                }
                tell(type.name(), voice, t);
            }
        } finally { e.shutdown(); }
    }

    @Test public void fastTiming() throws Exception { vosk(TranscriptionEngine.ModelType.FAST); }

    @Test public void balanced() throws Exception { vosk(TranscriptionEngine.ModelType.ACCURATE); }

    @Test public void bestWording() throws Exception {
        TranscriptionEngine e = new TranscriptionEngine(Look.app());
        if (!WhisperNative.isAvailable()) throw new AssertionError("NOTHING PROVEN: no whisper on this emulator");
        long ctx = WhisperNative.initContext(((File) own(e, "ensureWhisperModel", TranscriptionEngine.ModelType.WHISPER_BASE_EN, QUIET)).getAbsolutePath());
        try {
            for (String voice : new String[]{"david", "zira"}) {
                byte[] s = sound(voice);
                Transcript t = new Transcript();
                int piece = 30 * 16000 * 2;
                for (int i = 0; i < s.length; i += piece) {
                    byte[] b = Arrays.copyOfRange(s, i, Math.min(s.length, i + piece));
                    if (WhisperNative.fullTranscribe(ctx, 4, (float[]) own(e, "pcmToFloat", b, b.length)) == 0) own(e, "appendWhisperWords", ctx, i / 32L, t);
                    Log.i("WORDTIMES", "WHISPER_BASE_EN\t" + voice + "\tpiece\t" + i / 32);
                }
                tell("WHISPER_BASE_EN", voice, t);
            }
        } finally { WhisperNative.freeContext(ctx); e.shutdown(); }
    }
}
