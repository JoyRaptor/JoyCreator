package com.fadcam.ui.faditor.audio;

import android.content.Context;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.speech.tts.Voice;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * A voiceover made from typed words (P073), spoken by the phone's own text-to-speech voice into
 * a WAV beside the recorded voiceovers ({@code getFilesDir()/faditor_audio}).
 *
 * <p>On the phone only: it picks a voice that needs no network, and if the phone has none it
 * says so instead of sending the words anywhere. No paid service, no account.</p>
 *
 * <p>The choices are plain rules in {@link SpokenWords}, so the harness holds them without a speech engine.</p>
 */
public final class SpokenVoiceover {

    /** Words, or why there are none, on the main thread. */
    public interface Done {
        void onReady(@NonNull File wav);
        void onProblem(@NonNull String message);
    }

    /** Plain-word reasons; the caller turns them into its own strings. */
    public static final String NO_ENGINE = "no-engine";
    public static final String NO_OFFLINE_VOICE = "no-offline-voice";
    public static final String FAILED = "failed";

    /** Android's limit for one utterance (the rules live in {@link SpokenWords}). */
    public static final int MAX_CHARS = SpokenWords.MAX_CHARS;
    private static final long GIVE_UP_MS = 90_000L;

    private final Context context;
    private final Handler main = new Handler(Looper.getMainLooper());
    @Nullable private TextToSpeech tts;
    private boolean finished;

    public SpokenVoiceover(@NonNull Context context) {
        this.context = context.getApplicationContext();
    }

    @NonNull public static String clean(@Nullable String raw) { return SpokenWords.clean(raw); }

    @NonNull public static String label(@NonNull String words, int maxChars) { return SpokenWords.label(words, maxChars); }

    /** Speak {@code words} into a new WAV. One call per instance. */
    public void make(@NonNull String words, @NonNull Done done) {
        final String text = clean(words);
        final File out = newFile();
        if (text.isEmpty() || out == null) { finish(done, null, FAILED); return; }
        main.postDelayed(() -> finish(done, null, FAILED), GIVE_UP_MS);
        tts = new TextToSpeech(context, status -> {
            if (status != TextToSpeech.SUCCESS || tts == null) { finish(done, null, NO_ENGINE); return; }
            Voice v = pickVoice(tts);
            if (v == null) { finish(done, null, NO_OFFLINE_VOICE); return; }
            tts.setVoice(v);
            tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                @Override public void onStart(String id) { }
                @Override public void onDone(String id) {
                    main.post(() -> finish(done, out.length() > 44 ? out : null, FAILED));
                }
                @Override @Deprecated public void onError(String id) {
                    main.post(() -> finish(done, null, FAILED));
                }
                @Override public void onError(String id, int code) {
                    main.post(() -> finish(done, null, FAILED));
                }
            });
            int r = tts.synthesizeToFile(text, new Bundle(), out, "joy-spoken-" + System.nanoTime());
            if (r != TextToSpeech.SUCCESS) finish(done, null, FAILED);
        });
    }

    @Nullable
    private static Voice pickVoice(@NonNull TextToSpeech t) {
        Set<Voice> all;
        try { all = t.getVoices(); } catch (Exception e) { all = null; }
        Voice current = null;
        try { current = t.getVoice(); } catch (Exception ignored) { }
        if (current != null && !current.isNetworkConnectionRequired() && installed(current)) return current;
        if (all == null || all.isEmpty()) return null;
        List<Voice> list = new ArrayList<>(all);
        Locale[] locs = new Locale[list.size()];
        boolean[] net = new boolean[list.size()];
        boolean[] inst = new boolean[list.size()];
        for (int i = 0; i < list.size(); i++) {
            Voice v = list.get(i);
            locs[i] = v.getLocale();
            net[i] = v.isNetworkConnectionRequired();
            inst[i] = installed(v);
        }
        int i = SpokenWords.bestOffline(Locale.getDefault(), locs, net, inst);
        return i >= 0 ? list.get(i) : null;
    }

    private static boolean installed(@NonNull Voice v) {
        Set<String> f = v.getFeatures();
        return f == null || !f.contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED);
    }

    @Nullable
    private File newFile() {
        File dir = new File(context.getFilesDir(), "faditor_audio");
        if (!dir.exists() && !dir.mkdirs()) return null;
        return new File(dir, "spoken_" + System.currentTimeMillis() + ".wav");
    }

    private void finish(@NonNull Done done, @Nullable File wav, @NonNull String why) {
        if (finished) return;
        finished = true;
        main.removeCallbacksAndMessages(null);
        if (tts != null) {
            try { tts.stop(); tts.shutdown(); } catch (Exception ignored) { }
            tts = null;
        }
        if (wav != null) done.onReady(wav);
        else done.onProblem(why);
    }
}
