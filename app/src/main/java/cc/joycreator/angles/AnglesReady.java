package cc.joycreator.angles;

import android.content.Context;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;

import com.fadcam.FLog;
import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.model.Timeline;
import com.fadcam.ui.faditor.util.AudioExtractor;
import com.fadcam.ui.library.VideoLengths;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import cc.joycreator.fleet.SoundMatch;

/**
 * A take from several phones, ready for Studio: how long each recording is, when each phone began (from the clocks,
 * then exactly from the sound) and the sound to put under the film. All the slow work is done here, before Studio
 * opens, so Studio starts on a finished project.
 */
public final class AnglesReady {

    private static final String TAG = "AnglesReady";
    /** How far the sound may move a phone from where the clocks put it; far more when a clock said nothing. */
    private static final long CLOCK_OFF_MS = 5_000, NO_CLOCK_MS = 30_000;
    private static final long PATIENCE_MIN = 10;

    /** Told on the main thread. */
    public interface Listener {
        /**
         * @param ready  give this to Studio, or null when the recordings cannot be read
         * @param byEye  the phones whose sound did not settle where they belong: the clocks placed them
         */
        void onReady(@Nullable String ready, @NonNull List<String> byEye);
    }

    private final Context c;
    private final AudioExtractor sound;

    private AnglesReady(Context c) {
        this.c = c.getApplicationContext();
        sound = new AudioExtractor(this.c);
    }

    /** @param angles one line for each phone: {"name", "started" (0 unknown), "files": [uri, ...]} */
    public static void prepare(@NonNull Context c, @NonNull List<String> angles, @NonNull Listener l) {
        Handler main = new Handler(Looper.getMainLooper());
        new Thread(() -> {
            AnglesReady r = new AnglesReady(c);
            List<String> byEye = new ArrayList<>();
            String out = null;
            try {
                out = r.make(angles, byEye);
            } catch (Exception e) {
                FLog.e(TAG, "The angles could not be read", e);
            } finally {
                r.sound.shutdown();
            }
            String ready = out;
            main.post(() -> l.onReady(ready, byEye));
        }, "Angles").start();
    }

    @WorkerThread
    private String make(List<String> angles, List<String> byEye) throws JSONException, InterruptedException {
        List<Angles.Source> phones = new ArrayList<>();
        List<Boolean> clocked = new ArrayList<>();
        for (String line : angles) {
            JSONObject o = new JSONObject(line);
            Angles.Source s = new Angles.Source(o.getString("name"), o.optLong("started"));
            JSONArray files = o.getJSONArray("files");
            for (int i = 0; i < files.length(); i++) {
                Uri u = Uri.parse(files.getString(i));
                long ms = VideoLengths.probe(c, u);
                if (ms <= 0) ms = lastPictureAt(u);
                if (ms <= 0) continue;
                s.files.add(u);
                s.lengths.add(ms);
            }
            if (s.files.isEmpty()) continue;
            phones.add(s);
            clocked.add(s.startMs > 0);
        }
        if (phones.size() < 2) return null;

        Angles.Source first = phones.get(0);
        float[] a = loudness(first.files.get(0));
        for (int i = 1; i < phones.size(); i++) {
            Angles.Source p = phones.get(i);
            boolean clocks = clocked.get(0) && clocked.get(i);
            if (!clocks) p.startMs = first.startMs;
            float[] b = a == null ? null : loudness(p.files.get(0));
            SoundMatch.Result m = b == null ? null
                    : SoundMatch.find(a, b, first.startMs - p.startMs, clocks ? CLOCK_OFF_MS : NO_CLOCK_MS);
            if (m != null && m.sure) p.startMs = first.startMs - m.offsetMs;
            else byEye.add(p.name);
            FLog.i(TAG, "angle " + i + " by " + (m != null && m.sure ? "sound" : clocks ? "clock" : "nothing")
                    + ", score " + (m == null ? 0 : m.score) + ", starts " + (p.startMs - first.startMs) + " ms after the first");
        }

        // The sound of the recordings the film is made of. The film's plan is asked from the same code Studio will use.
        Map<Uri, String> sounds = new HashMap<>();
        for (Angles.Piece piece : Angles.lay(new Timeline(), "plan", phones)) {
            Uri u = piece.angle.getSourceUri();
            if (!sounds.containsKey(u)) sounds.put(u, soundOf(u));
        }
        JSONArray out = new JSONArray();
        for (Angles.Source p : phones) {
            JSONArray files = new JSONArray();
            for (int i = 0; i < p.files.size(); i++) {
                files.put(new JSONObject().put("uri", p.files.get(i).toString()).put("ms", p.lengths.get(i))
                        .putOpt("sound", sounds.get(p.files.get(i))));
            }
            out.put(new JSONObject().put("name", p.name).put("start", p.startMs).put("files", files));
        }
        return out.toString();
    }

    /** Studio's side: lay the take on the new project's empty timeline, sound included. */
    public static void lay(@NonNull Timeline tl, @NonNull String ready, @NonNull String soundLabel) throws JSONException {
        List<Angles.Source> phones = new ArrayList<>();
        Map<Uri, Uri> sounds = new HashMap<>();
        JSONArray all = new JSONArray(ready);
        for (int i = 0; i < all.length(); i++) {
            JSONObject o = all.getJSONObject(i);
            Angles.Source s = new Angles.Source(o.getString("name"), o.getLong("start"));
            JSONArray files = o.getJSONArray("files");
            for (int k = 0; k < files.length(); k++) {
                JSONObject f = files.getJSONObject(k);
                Uri u = Uri.parse(f.getString("uri"));
                s.files.add(u);
                s.lengths.add(f.getLong("ms"));
                if (f.has("sound")) sounds.put(u, Uri.parse(f.getString("sound")));
            }
            phones.add(s);
        }
        long at = 0;
        for (Angles.Piece p : Angles.lay(tl, UUID.randomUUID().toString(), phones)) {
            long length = p.toMs - p.fromMs;
            Uri u = sounds.get(p.angle.getSourceUri());
            if (u != null) {
                long in = p.fromMs - p.angle.getOverlayStartMs();
                AudioClip s = new AudioClip(u, p.angle.getSourceDurationMs());
                s.setInPointMs(in);
                s.setOutPointMs(in + length);
                s.setOffsetMs(at);
                s.setLabel(soundLabel);
                tl.addAudioClip(s);
            }
            at += length;
        }
    }

    /**
     * How long a recording is by walking to its last picture, for a phone where FFprobe cannot start. Our takes are written
     * in pieces, so Android's own quick answer may be the first piece's length only.
     */
    private long lastPictureAt(Uri u) {
        MediaExtractor x = new MediaExtractor();
        try {
            x.setDataSource(c, u, null);
            for (int i = 0; i < x.getTrackCount(); i++) {
                String mime = x.getTrackFormat(i).getString(MediaFormat.KEY_MIME);
                if (mime == null || !mime.startsWith("video/")) continue;
                x.selectTrack(i);
                long last = 0, before = 0;
                do {
                    long t = x.getSampleTime();
                    if (t > last) {
                        before = last;
                        last = t;
                    }
                } while (x.advance());
                return last <= 0 ? -1 : (last + (last - before)) / 1000;      // the last picture stays as long as the one before
            }
        } catch (IOException | RuntimeException e) {
            FLog.w(TAG, "No length for a recording: " + e);
        } finally {
            x.release();
        }
        return -1;
    }

    /** How loud a recording is, step by step, or null when it has no sound. */
    @Nullable
    private float[] loudness(Uri u) throws InterruptedException {
        CountDownLatch done = new CountDownLatch(1);
        float[][] out = new float[1][];
        sound.generateWaveform(u, new AudioExtractor.WaveformCallback() {
            @Override
            public void onWaveformReady(@NonNull int[] w) {
                float[] f = new float[w.length];
                for (int i = 0; i < w.length; i++) f[i] = (w[i] + 1) / 256f;
                out[0] = f;
                done.countDown();
            }

            @Override
            public void onError(@NonNull Exception e) {
                done.countDown();
            }
        });
        return done.await(PATIENCE_MIN, TimeUnit.MINUTES) ? out[0] : null;
    }

    @Nullable
    private String soundOf(Uri u) throws InterruptedException {
        CountDownLatch done = new CountDownLatch(1);
        String[] out = new String[1];
        sound.extractAudio(u, new AudioExtractor.ExtractionCallback() {
            @Override
            public void onSuccess(@NonNull File f, long ms) {
                out[0] = Uri.fromFile(f).toString();
                done.countDown();
            }

            @Override
            public void onError(@NonNull Exception e) {
                done.countDown();
            }
        });
        return done.await(PATIENCE_MIN, TimeUnit.MINUTES) ? out[0] : null;
    }
}
