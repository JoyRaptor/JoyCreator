package com.fadcam.ui.faditor.audio;

import android.content.Context;
import android.os.Bundle;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;

import androidx.annotation.NonNull;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * P073 VOICEOVER FROM TEXT: the phone's own speech voice reads typed words into a WAV file, on the phone, with no
 * account or key. Long text is spoken in pieces ({@link SpeechChunks}) and joined into one file ({@link WavJoin}).
 *
 * <p>Blocks until the file is written: call it off the main thread (Joybot's tools already run on a worker; the
 * editor runs it on a background thread).</p>
 */
public final class TextVoiceover {

    private TextVoiceover() {}

    /** Longest wait for the speech engine to start, and for each piece. */
    private static final long START_MS = 10_000, PIECE_MS = 90_000;

    /** Why making a voiceover failed, so a screen can say it in the person's language. */
    public enum Reason { NO_VOICE, NO_WORDS, FAILED }

    /** A failure with a plain English sentence (for Joybot) and a {@link Reason} (for screens). */
    public static final class Failed extends IOException {
        public final Reason reason;

        Failed(Reason reason, String plain) {
            super(plain);
            this.reason = reason;
        }
    }

    /** The made file and its exact length. */
    public static final class Made {
        public final File file;
        public final long durationMs;

        Made(File file, long durationMs) {
            this.file = file;
            this.durationMs = durationMs;
        }
    }

    /**
     * Speak {@code text} into a new WAV in {@code dir}.
     *
     * @param speed 0.5 slow … 1 normal … 2 fast
     * @param pitch 0.5 low … 1 normal … 2 high
     * @throws IOException with a plain sentence when the phone has no speech voice, or speaking failed
     */
    @NonNull
    public static Made make(@NonNull Context ctx, @NonNull String text, float speed, float pitch, @NonNull File dir)
            throws IOException {
        if (!dir.exists() && !dir.mkdirs()) throw new Failed(Reason.FAILED, "Couldn't make a place for the voiceover.");
        final CountDownLatch ready = new CountDownLatch(1);
        final AtomicBoolean ok = new AtomicBoolean(false);
        final TextToSpeech[] holder = new TextToSpeech[1];
        holder[0] = new TextToSpeech(ctx.getApplicationContext(), status -> {
            ok.set(status == TextToSpeech.SUCCESS);
            ready.countDown();
        });
        TextToSpeech tts = holder[0];
        List<File> parts = new ArrayList<>();
        try {
            if (!ready.await(START_MS, TimeUnit.MILLISECONDS) || !ok.get()) {
                throw new Failed(Reason.NO_VOICE, "This phone has no speech voice ready. Install one in Android's Settings ›"
                        + " Text-to-speech, then try again.");
            }
            pickOfflineVoice(tts);
            tts.setSpeechRate(clamp(speed));
            tts.setPitch(clamp(pitch));
            int max = Math.max(200, TextToSpeech.getMaxSpeechInputLength() - 100);
            List<String> pieces = SpeechChunks.split(text, max);
            if (pieces.isEmpty()) throw new Failed(Reason.NO_WORDS, "There are no words to speak.");
            String stamp = Long.toString(System.currentTimeMillis());
            for (int i = 0; i < pieces.size(); i++) {
                File part = new File(dir, "voiceover_" + stamp + "_part" + i + ".wav");
                speakInto(tts, pieces.get(i), part);
                parts.add(part);
            }
            File out = new File(dir, "voiceover_" + stamp + ".wav");
            WavJoin.Info info;
            if (parts.size() == 1) {
                if (!parts.get(0).renameTo(out)) throw new Failed(Reason.FAILED, "Couldn't keep the voiceover.");
                parts.clear();
                info = WavJoin.read(out);
            } else {
                info = WavJoin.join(parts, out);
            }
            if (info.durationMs() <= 0) throw new Failed(Reason.FAILED, "The phone's voice made no sound.");
            return new Made(out, info.durationMs());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new Failed(Reason.FAILED, "Stopped before the voiceover was made.");
        } finally {
            for (File p : parts) p.delete();
            try {
                tts.shutdown();
            } catch (RuntimeException ignored) {
            }
        }
    }

    /** Only an installed voice that needs no network: the person's words never leave the phone. */
    private static void pickOfflineVoice(TextToSpeech tts) throws Failed {
        java.util.Set<android.speech.tts.Voice> all = null;
        try {
            all = tts.getVoices();
        } catch (RuntimeException ignored) {
        }
        if (all == null || all.isEmpty()) {
            throw new Failed(Reason.NO_VOICE, "This phone has no speech voice ready. Install one in Android's Settings"
                    + " > Text-to-speech, then try again.");
        }
        List<android.speech.tts.Voice> voices = new ArrayList<>(all);
        java.util.Locale[] loc = new java.util.Locale[voices.size()];
        boolean[] net = new boolean[voices.size()];
        boolean[] inst = new boolean[voices.size()];
        for (int i = 0; i < voices.size(); i++) {
            android.speech.tts.Voice v = voices.get(i);
            loc[i] = v.getLocale();
            net[i] = v.isNetworkConnectionRequired();
            inst[i] = v.getFeatures() == null
                    || !v.getFeatures().contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED);
        }
        int best = SpeechChunks.bestOffline(java.util.Locale.getDefault(), loc, net, inst);
        if (best < 0) {
            throw new Failed(Reason.NO_VOICE, "This phone has no offline speech voice in its language. Install one in"
                    + " Android's Settings > Text-to-speech, then try again.");
        }
        if (tts.setVoice(voices.get(best)) != TextToSpeech.SUCCESS) {
            throw new Failed(Reason.NO_VOICE, "The phone's offline voice wouldn't start.");
        }
    }

    private static void speakInto(TextToSpeech tts, String words, File part) throws IOException, InterruptedException {
        final String id = UUID.randomUUID().toString();
        final CountDownLatch done = new CountDownLatch(1);
        final AtomicBoolean good = new AtomicBoolean(false);
        tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
            @Override public void onStart(String u) { }
            @Override public void onDone(String u) { if (id.equals(u)) { good.set(true); done.countDown(); } }
            @Override @SuppressWarnings("deprecation") public void onError(String u) { if (id.equals(u)) done.countDown(); }
            @Override public void onError(String u, int code) { if (id.equals(u)) done.countDown(); }
        });
        if (tts.synthesizeToFile(words, new Bundle(), part, id) != TextToSpeech.SUCCESS) {
            throw new Failed(Reason.FAILED, "The phone's voice refused those words.");
        }
        if (!done.await(PIECE_MS, TimeUnit.MILLISECONDS)) throw new Failed(Reason.FAILED, "The phone's voice took too long.");
        if (!good.get() || !part.exists() || part.length() <= 44) throw new Failed(Reason.FAILED, "The phone's voice failed.");
    }

    private static float clamp(float v) {
        return v <= 0 ? 1f : Math.max(0.5f, Math.min(2f, v));
    }
}
