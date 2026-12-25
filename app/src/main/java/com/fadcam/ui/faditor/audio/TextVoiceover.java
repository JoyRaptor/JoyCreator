package com.fadcam.ui.faditor.audio;

import android.content.Context;
import android.os.Bundle;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.ui.faditor.transcript.NamedTranscript;
import com.fadcam.ui.faditor.transcript.Transcript;
import com.fadcam.ui.faditor.transcript.TranscriptWord;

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
 * account or key. Long text is spoken in pieces ({@link SpeechChunks}) and joined into one file ({@link WavJoin}), which
 * keeps the words it was made from ({@link SpokenNote}); when each is heard comes along ({@link SpeechTimes}).
 *
 * <p>Blocks until the file is written: call it off the main thread (Joybot's tools already run on a worker; the
 * editor runs it on a background thread).</p>
 */
public final class TextVoiceover {

    private TextVoiceover() {}

    /** Longest wait for the speech engine to start, and for each piece. */
    private static final long START_MS = 10_000, PIECE_MS = 90_000;

    /** Short enough that "2 of 5" moves and Cancel is quick; pieces end at a sentence. */
    private static final int PIECE_CHARS = 900;

    /** Why making a voiceover failed, so a screen can say it in the person's language. */
    public enum Reason { NO_VOICE, NO_WORDS, FAILED, STOPPED }

    /** A failure with a plain English sentence (for Joybot) and a {@link Reason} (for screens). */
    public static final class Failed extends IOException {
        public final Reason reason;

        Failed(Reason reason, String plain) {
            super(plain);
            this.reason = reason;
        }
    }

    /** The made file, its exact length and when each word is heard (empty when the phone's voice does not say). */
    public static final class Made {
        public final File file;
        public final long durationMs;
        public final List<SpeechTimes.Word> words;

        public Made(File file, long durationMs, List<SpeechTimes.Word> words) {
            this.file = file;
            this.durationMs = durationMs;
            this.words = words;
        }

        /** The words as a transcript, for captions and for finding a place by its words; null when there are none. */
        @Nullable
        public NamedTranscript transcript(@NonNull String id, @NonNull String label) {
            if (words.isEmpty()) return null;
            Transcript t = new Transcript();
            for (SpeechTimes.Word w : words) t.words.add(new TranscriptWord(w.text, w.startMs, w.endMs));
            return new NamedTranscript(id, label, "import", t);   // brought along, not listened for
        }
    }

    /** A voice of this phone: its own name, and one a person can read. */
    public static final class Voice {
        public final String name, label;

        Voice(String name, String label) {
            this.name = name;
            this.label = label;
        }
    }

    /** How far it is, and whether to stop. Asked and told off the main thread. */
    public interface Watch {
        void piece(int now, int of);
        boolean stopped();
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
        return make(ctx, new SpokenNote(text, "", clamp(speed), clamp(pitch)), dir, null);
    }

    /** Speaks what {@code ask} says, with its voice where the phone (still) has it. */
    @NonNull
    public static Made make(@NonNull Context ctx, @NonNull SpokenNote ask, @NonNull File dir, @Nullable Watch watch)
            throws IOException {
        if (!dir.exists() && !dir.mkdirs()) throw new Failed(Reason.FAILED, "Couldn't make a place for the voiceover.");
        final CountDownLatch ready = new CountDownLatch(1);
        final AtomicBoolean ok = new AtomicBoolean(false);
        TextToSpeech tts = new TextToSpeech(ctx.getApplicationContext(), status -> {
            ok.set(status == TextToSpeech.SUCCESS);
            ready.countDown();
        });
        List<File> parts = new ArrayList<>();
        File out = null;
        boolean whole = false;
        try {
            if (!ready.await(START_MS, TimeUnit.MILLISECONDS) || !ok.get()) {
                throw new Failed(Reason.NO_VOICE, "This phone has no speech voice ready. Install one in Android's Settings ›"
                        + " Text-to-speech, then try again.");
            }
            pickOfflineVoice(tts, ask.voice);
            tts.setSpeechRate(clamp(ask.speed));
            tts.setPitch(clamp(ask.pitch));
            List<String> pieces = SpeechChunks.split(ask.text, Math.min(PIECE_CHARS, TextToSpeech.getMaxSpeechInputLength() - 100));
            if (pieces.isEmpty()) throw new Failed(Reason.NO_WORDS, "There are no words to speak.");
            String stamp = Long.toString(System.currentTimeMillis());
            List<SpeechTimes.Word> words = new ArrayList<>();
            boolean allSaid = true;
            long atMs = 0;
            for (int i = 0; i < pieces.size(); i++) {
                if (watch != null) watch.piece(i + 1, pieces.size());
                File part = new File(dir, "voiceover_" + stamp + "_part" + i + ".wav");
                parts.add(part);
                List<int[]> ranges = speakInto(tts, pieces.get(i), part, watch);
                WavJoin.Info info = WavJoin.read(part);
                List<SpeechTimes.Word> said = SpeechTimes.of(pieces.get(i), ranges, info.sampleRate, atMs, info.durationMs());
                allSaid &= !said.isEmpty();
                words.addAll(said);
                atMs += info.durationMs();
            }
            out = new File(dir, "voiceover_" + stamp + ".wav");
            WavJoin.Info info = WavJoin.join(parts, out);
            if (info.durationMs() <= 0) throw new Failed(Reason.FAILED, "The phone's voice made no sound.");
            ask.writeInto(out);
            whole = true;
            return new Made(out, info.durationMs(), allSaid ? words : new ArrayList<>());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new Failed(Reason.STOPPED, "Stopped before the voiceover was made.");
        } finally {
            for (File p : parts) p.delete();
            if (!whole && out != null) out.delete();
            try {
                tts.shutdown();
            } catch (RuntimeException ignored) {
            }
        }
    }

    /** The voices to choose from, the phone's own language first; empty when it has none that works offline. */
    @NonNull
    public static List<Voice> voices(@NonNull TextToSpeech tts, @NonNull String home) {
        List<Voice> out = new ArrayList<>();
        Voices v = new Voices(tts);
        java.util.Locale want = java.util.Locale.getDefault();
        List<Integer> order = VoiceNames.order(want, v.locales, v.network, v.installed, v.names);
        List<String> labels = VoiceNames.names(want, v.locales, order, home);
        for (int i = 0; i < order.size(); i++) out.add(new Voice(v.names[order.get(i)], labels.get(i)));
        return out;
    }

    /** What the speech engine says about its voices. */
    private static final class Voices {
        final List<android.speech.tts.Voice> all = new ArrayList<>();
        final java.util.Locale[] locales;
        final boolean[] network, installed;
        final String[] names;

        Voices(TextToSpeech tts) {
            try {
                java.util.Set<android.speech.tts.Voice> has = tts.getVoices();
                if (has != null) all.addAll(has);
            } catch (RuntimeException ignored) {
            }
            int n = all.size();
            locales = new java.util.Locale[n];
            network = new boolean[n];
            installed = new boolean[n];
            names = new String[n];
            for (int i = 0; i < n; i++) {
                android.speech.tts.Voice v = all.get(i);
                names[i] = v.getName();
                locales[i] = v.getLocale();
                network[i] = v.isNetworkConnectionRequired();
                installed[i] = v.getFeatures() == null
                        || !v.getFeatures().contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED);
            }
        }
    }

    /** Only an installed voice that needs no network: the person's words never leave the phone. */
    public static void pickOfflineVoice(@NonNull TextToSpeech tts, @NonNull String wanted) throws Failed {
        Voices v = new Voices(tts);
        if (v.all.isEmpty()) {
            throw new Failed(Reason.NO_VOICE, "This phone has no speech voice ready. Install one in Android's Settings"
                    + " > Text-to-speech, then try again.");
        }
        int best = -1;
        for (int i = 0; i < v.names.length; i++) if (v.names[i].equals(wanted) && v.installed[i] && !v.network[i]) best = i;
        if (best < 0) best = SpeechChunks.bestOffline(java.util.Locale.getDefault(), v.locales, v.network, v.installed);
        if (best < 0) {
            throw new Failed(Reason.NO_VOICE, "This phone has no offline speech voice in its language. Install one in"
                    + " Android's Settings > Text-to-speech, then try again.");
        }
        if (tts.setVoice(v.all.get(best)) != TextToSpeech.SUCCESS) {
            throw new Failed(Reason.NO_VOICE, "The phone's offline voice wouldn't start.");
        }
    }

    /** @return which letters were spoken from which frame on, as far as the voice says */
    private static List<int[]> speakInto(TextToSpeech tts, String words, File part, @Nullable Watch watch)
            throws IOException, InterruptedException {
        final List<int[]> ranges = java.util.Collections.synchronizedList(new ArrayList<>());
        final String id = UUID.randomUUID().toString();
        final CountDownLatch done = new CountDownLatch(1);
        final AtomicBoolean good = new AtomicBoolean(false);
        tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
            @Override public void onStart(String u) { }
            @Override public void onRangeStart(String u, int start, int end, int frame) { if (id.equals(u)) ranges.add(new int[]{start, end, frame}); }
            @Override public void onDone(String u) { if (id.equals(u)) { good.set(true); done.countDown(); } }
            @Override @SuppressWarnings("deprecation") public void onError(String u) { if (id.equals(u)) done.countDown(); }
            @Override public void onError(String u, int code) { if (id.equals(u)) done.countDown(); }
        });
        if (tts.synthesizeToFile(words, new Bundle(), part, id) != TextToSpeech.SUCCESS) {
            throw new Failed(Reason.FAILED, "The phone's voice refused those words.");
        }
        for (long waited = 0; !done.await(150, TimeUnit.MILLISECONDS); waited += 150) {
            if (watch != null && watch.stopped()) { tts.stop(); throw new Failed(Reason.STOPPED, "Stopped before the voiceover was made."); }
            if (waited > PIECE_MS) throw new Failed(Reason.FAILED, "The phone's voice took too long.");
        }
        if (!good.get() || !part.exists() || part.length() <= 44) throw new Failed(Reason.FAILED, "The phone's voice failed.");
        return new ArrayList<>(ranges);
    }

    static float clamp(float v) {
        return v <= 0 ? 1f : Math.max(0.5f, Math.min(2f, v));
    }
}
