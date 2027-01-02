package com.fadcam.ui.faditor.ai.actions;

import android.content.Context;
import android.net.Uri;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.ui.faditor.audio.BakedAudioCache;
import com.fadcam.ui.faditor.model.WaveformData;
import com.fadcam.ui.faditor.util.SilenceDetector;
import com.fadcam.ui.faditor.waveform.WaveformExtractor;

import java.io.File;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/**
 * What an action hears in a sound: how loud it is along the way, where it is quiet, a cleaned copy. That takes seconds
 * to minutes, and the person may go on editing meanwhile, so {@link StudioActions} runs the action again on the project
 * as it is by then: everything heard is kept here, and the second time round nothing is listened to twice.
 */
final class SoundEars {
    /** The levels' steps, this many a second. */
    static final int STEPS_PER_SEC = 100;
    private static final long WAIT_MIN = 5;

    /** The listening itself; a test puts its own in. */
    interface Hearing {
        /** Loudness of {@code from..to} of the recording, {@link #STEPS_PER_SEC} a second, 0..1000. */
        @NonNull int[] levels(@NonNull Uri sound, long from, long to) throws Exception;
        /** The stretches of {@code from..to} that are not quiet. */
        @NonNull List<long[]> notQuiet(@NonNull Uri sound, long from, long to, float sensitivity) throws Exception;
        /** True when the file holds no sound at all, as a screen recording without a microphone. */
        default boolean silent(@NonNull Uri file) throws Exception { return false; }
        /** A cleaned copy. */
        @NonNull Clean clean(@NonNull File projectDir, @NonNull Uri sound, long from, long to, @NonNull String chain) throws Exception;
        /** A cleaned copy of one stretch, to be heard among the rest as it was. */
        @NonNull default Clean cleanStretch(@NonNull File projectDir, @NonNull Uri sound, long from, long to) throws Exception {
            return clean(projectDir, sound, from, to, com.fadcam.ui.faditor.audio.VoiceCleanChains.NOISE);
        }
    }

    static final class Clean {
        @NonNull final File file;
        final boolean levelled;

        Clean(@NonNull File file, boolean levelled) { this.file = file; this.levelled = levelled; }
    }

    @Nullable static volatile Hearing forTests;

    private final Hearing hearing;
    private final Map<String, Object> heard = new HashMap<>();
    private boolean heardNew;

    SoundEars(@NonNull Context app) {
        Hearing h = forTests;
        hearing = h != null ? h : new Phone(app);
    }

    /** True once after something new was listened to: time went by, so the project may have changed. */
    boolean takeHeardNew() {
        boolean n = heardNew;
        heardNew = false;
        return n;
    }

    @NonNull
    int[] levels(@NonNull Uri sound, long from, long to) throws ActionError {
        return once("l|" + sound + "|" + from + "|" + to, () -> hearing.levels(sound, from, to));
    }

    @NonNull
    List<long[]> notQuiet(@NonNull Uri sound, long from, long to, float sensitivity) throws ActionError {
        return once("q|" + sound + "|" + from + "|" + to + "|" + sensitivity, () -> hearing.notQuiet(sound, from, to, sensitivity));
    }

    boolean silent(@NonNull Uri file) throws ActionError { return once("n|" + file, () -> hearing.silent(file)); }

    @NonNull
    Clean clean(@NonNull File projectDir, @NonNull Uri sound, long from, long to, @NonNull String chain) throws ActionError {
        return once("c|" + sound + "|" + from + "|" + to + "|" + chain, () -> hearing.clean(projectDir, sound, from, to, chain));
    }

    @NonNull
    Clean cleanStretch(@NonNull File projectDir, @NonNull Uri sound, long from, long to) throws ActionError {
        return once("s|" + sound + "|" + from + "|" + to, () -> hearing.cleanStretch(projectDir, sound, from, to));
    }

    private interface Listen<T> { @NonNull T now() throws Exception; }

    @SuppressWarnings("unchecked")
    private <T> T once(@NonNull String key, @NonNull Listen<T> l) throws ActionError {
        Object known = heard.get(key);
        if (known != null) return (T) known;
        try {
            T t = l.now();
            heardNew = true;
            heard.put(key, t);
            return t;
        } catch (Exception e) {
            String plain = "Its file may be missing, or have no sound in it.", why = com.fadcam.ui.faditor.ai.joybot.PlainTrouble.why(e, plain);
            throw new ActionError("That sound couldn't be listened to, so nothing changed. " + (why.contains("extractor") ? plain : why));
        }
    }

    /** The phone's own: the parts behind the Studio's waveform, silence and clean-up tools. */
    private static final class Phone implements Hearing {
        private final Context app;

        Phone(@NonNull Context app) { this.app = app; }

        private static void there(@NonNull Uri sound) throws Exception {
            if ("file".equals(sound.getScheme()) && !new File(String.valueOf(sound.getPath())).exists()) throw new java.io.FileNotFoundException();
        }

        @Override public boolean silent(@NonNull Uri file) throws Exception {
            there(file);
            android.media.MediaExtractor x = new android.media.MediaExtractor();
            try {
                x.setDataSource(app, file, null);
                for (int i = 0; i < x.getTrackCount(); i++) {
                    String mime = x.getTrackFormat(i).getString(android.media.MediaFormat.KEY_MIME);
                    if (mime != null && mime.startsWith("audio/")) return false;
                }
                return true;
            } finally {
                x.release();
            }
        }

        @NonNull
        @Override public int[] levels(@NonNull Uri sound, long from, long to) throws Exception {
            there(sound);
            WaveformExtractor x = new WaveformExtractor(app);
            try {
                WaveformData w = x.extract(sound, 1, from, to, STEPS_PER_SEC, false, null);
                float max = 0;
                for (float a : w.amplitudes) max = Math.max(max, a);
                // Laid on the asked-for clock: a decoder may begin a little before "from".
                int[] out = new int[(int) Math.max(1, (to - from) * STEPS_PER_SEC / 1000)];
                for (int i = 0; max > 0 && i < out.length; i++) {
                    long at = from + i * 1000L / STEPS_PER_SEC - w.startOffsetMs;
                    int b = (int) (at / w.bucketMs);
                    if (at >= 0 && b < w.amplitudes.length) out[i] = Math.round(w.amplitudes[b] / max * 1000f);
                }
                return out;
            } finally {
                x.shutdown();
            }
        }

        @NonNull
        @Override public List<long[]> notQuiet(@NonNull Uri sound, long from, long to, float sensitivity) throws Exception {
            there(sound);
            SilenceDetector d = new SilenceDetector(app);
            AtomicReference<List<long[]>> keep = new AtomicReference<>();
            AtomicReference<Exception> bad = new AtomicReference<>();
            CountDownLatch done = new CountDownLatch(1);
            try {
                d.detect(sound, from, to, sensitivity, new SilenceDetector.Callback() {
                    @Override public void onResult(@NonNull List<long[]> k, int gaps, long saved) { keep.set(k); done.countDown(); }
                    @Override public void onError(@NonNull Exception e) { bad.set(e); done.countDown(); }
                });
                if (!done.await(WAIT_MIN, TimeUnit.MINUTES)) throw new java.io.IOException("Listening took too long.");
            } finally {
                d.shutdown();
            }
            if (bad.get() != null) throw bad.get();
            return keep.get();
        }

        @NonNull
        @Override public Clean clean(@NonNull File projectDir, @NonNull Uri sound, long from, long to, @NonNull String chain) throws Exception {
            return bake(projectDir, sound, new BakedAudioCache.Request(sound, from, to, chain));
        }

        @NonNull
        @Override public Clean cleanStretch(@NonNull File projectDir, @NonNull Uri sound, long from, long to) throws Exception {
            return bake(projectDir, sound, BakedAudioCache.stretch(sound, from, to));
        }

        @NonNull
        private Clean bake(@NonNull File projectDir, @NonNull Uri sound, @NonNull BakedAudioCache.Request what) throws Exception {
            there(sound);
            String[] err = new String[1];
            BakedAudioCache.Result r = new BakedAudioCache(app).bakeSync(projectDir, what, null, err);
            if (r == null) throw new java.io.IOException(err[0] == null ? "The clean-up didn't work." : err[0]);
            return new Clean(r.bakedFile, r.levelled);
        }
    }
}
