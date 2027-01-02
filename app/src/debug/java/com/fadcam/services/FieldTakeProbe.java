package com.fadcam.services;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.net.Uri;
import android.os.SystemClock;
import android.util.Log;

import androidx.core.content.ContextCompat;

import com.fadcam.CameraType;
import com.fadcam.Constants;
import com.fadcam.SharedPreferencesManager;
import com.fadcam.fadrec.MediaProjectionHelper;
import com.fadcam.fadrec.encoding.DualEncoderCapabilityChecker;
import com.fadcam.fadrec.ui.FloatingWebcamService;
import com.fadcam.fadrec.ui.TransparentPermissionActivity;
import com.fadcam.media.MicReader;
import com.fadcam.media.OldRecorder;
import com.fadcam.ui.faditor.markers.AutoMarkMapper;
import com.fadcam.ui.faditor.markers.LoudMoments;
import com.fadcam.ui.faditor.model.WaveformData;
import com.fadcam.ui.faditor.waveform.WaveformExtractor;

import org.json.JSONObject;

import cc.joycreator.record.CameraSession;

import java.io.File;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * DEBUG BUILDS ONLY. FLD-a / FLD-c / FLD-g on a real phone, silently and with nobody at the camera: the real recorders, with a
 * test sound given to them in place of the microphone's ({@link MicReader#feedForTest}). A script drives it step by step through
 * the room door ({@code -e room field-take --es do <step>}); every answer is a line "field: ..." (tag FieldTake), "field: ok <step>" last.
 *
 * <p>Steps: {@code begin --es what sound|motion|webcam [--ei split_mb N] [--ei post_ms N] [--ez folder true]
 * [--es recorder old|ours|session]} keeps the settings it is about to change and changes them (session: ours, and our own camera
 * work too; nothing said: the phone's own choice); {@code woke} says which recorder the last take woke; {@code feed --es file <raw 44.1 kHz mono 16-bit file in the app's files folder>} and
 * {@code unfeed}; {@code cam-on}, {@code cam-off}, {@code zoom --ef by N}, {@code torch}; {@code two-on}, {@code two-off} (both cameras); {@code webcam-on}, {@code webcam-off},
 * {@code screen-on}, {@code screen-off}; {@code films} says what is in the films made since begin; {@code end} stops everything, deletes
 * those films (they show whatever was in front of the camera, and are never copied anywhere) and puts the settings back.</p>
 */
public final class FieldTakeProbe {
    private static final String TAG = "FieldTake", KEPT = "field_take_probe";
    private static final String[] KEYS = {
            Constants.PREF_MOTION_MODE_ENABLED, "capture_sound_trigger", Constants.PREF_MOTION_POST_ROLL_MS, Constants.PREF_RECORD_AUDIO,
            Constants.PREF_MOTION_AUTO_TORCH_ENABLED, Constants.PREF_CAMERA_SELECTION, Constants.PREF_ZOOM_RATIO_BACK,
            Constants.PREF_ZOOM_RATIO_FRONT, Constants.PREF_SCREEN_RECORDING_AUDIO_SOURCE, Constants.PREF_SCREEN_RECORDING_MUTED,
            DualEncoderCapabilityChecker.PREF_DUAL_STREAM_WEBCAM, SharedPreferencesManager.PREF_STORAGE_MODE,
            SharedPreferencesManager.PREF_VIDEO_SPLITTING_ENABLED, SharedPreferencesManager.PREF_VIDEO_SPLIT_SIZE_MB,
            OldRecorder.KEY, CameraSession.OURS};

    private static Set<File> before;
    private static File folder;

    private FieldTakeProbe() { }

    public static void run(Context app, Intent in) {
        String what = String.valueOf(in.getStringExtra("do"));
        new Thread(() -> {
            synchronized (FieldTakeProbe.class) {
                try {
                    step(app, what, in);
                    say("ok " + what);
                } catch (Throwable t) {
                    Log.w(TAG, "field: failed " + what + ": " + t, t);
                }
            }
        }, "field-take").start();
    }

    /**
     * The storage stands still for so long in the next camera take: from its Stop on, or from {@code after} ms into it. Nothing
     * in the app is changed for it: the line on which a take writes its file gets a step that only sleeps.
     */
    private static void slowStorage(Context app, int ms, int after) {
        SharedPreferencesManager p = SharedPreferencesManager.getInstance(app);
        new Thread(() -> {
            try {
                while (!p.isRecordingInProgress()) SystemClock.sleep(20);
                Object line = null;
                while (line == null) { SystemClock.sleep(100); line = lineOfTheTake(); }
                say("slow-storage: the take's line is found");
                while (after >= 0 && !filmBegan()) SystemClock.sleep(5);
                long began = SystemClock.elapsedRealtime();
                while (after < 0 ? p.isRecordingInProgress() : SystemClock.elapsedRealtime() - began < after) SystemClock.sleep(5);
                ((com.fadcam.media.FileLine) line).then(() -> SystemClock.sleep(ms));
                say("slow-storage: stands still for " + ms + " ms");
            } catch (Throwable t) {
                Log.w(TAG, "field: slow-storage did not work: " + t, t);
            }
        }, "slow-storage").start();
    }

    /** The same for the next take of the screen, with either recorder, from {@code after} ms after its film's line is there. */
    private static void slowScreen(Context app, int ms, int after) {
        new Thread(() -> {
            try {
                com.fadcam.media.FileLine line = null;
                while (line == null) {
                    SystemClock.sleep(100);
                    Class<?> at = Class.forName("android.app.ActivityThread");
                    Object services = of(at, at.getMethod("currentActivityThread").invoke(null), "mServices");
                    for (Object s : ((Map<?, ?>) services).values()) {
                        if (s instanceof com.fadcam.fadrec.services.ScreenRecordingService && SharedPreferencesManager.getInstance(app).isScreenRecordingInProgress()) {
                            line = lineIn(of(com.fadcam.fadrec.services.ScreenRecordingService.class, s, "work"), 6);
                        }
                    }
                }
                SystemClock.sleep(after);
                line.then(() -> {
                    say("slow-screen: stands still for " + ms + " ms");
                    SystemClock.sleep(ms);
                    say("slow-screen: goes on");
                });
                com.fadcam.media.FileLine its = line;
                while (!SharedPreferencesManager.getInstance(app).getScreenRecordingState().equals("NONE")) SystemClock.sleep(20);
                say("slow-screen: the recorder is done, all written " + com.fadcam.media.FileLine.allWritten());
                its.settle(120_000);
                say("slow-screen: written");
            } catch (Throwable t) {
                Log.w(TAG, "field: slow-screen did not work: " + t, t);
            }
        }, "slow-screen").start();
    }

    /** Each recorder keeps it somewhere else. */
    private static com.fadcam.media.FileLine lineIn(Object in, int deep) throws Exception {
        if (in instanceof com.fadcam.media.FileLine) return (com.fadcam.media.FileLine) in;
        if (in == null || deep == 0) return null;
        for (Class<?> c = in.getClass(); c != null && (c.getName().startsWith("com.fadcam") || c.getName().startsWith("cc.joycreator")); c = c.getSuperclass()) {
            for (java.lang.reflect.Field f : c.getDeclaredFields()) {
                if (f.getType().isPrimitive() || java.lang.reflect.Modifier.isStatic(f.getModifiers())) continue;
                f.setAccessible(true);
                com.fadcam.media.FileLine found = lineIn(f.get(in), deep - 1);
                if (found != null) return found;
            }
        }
        return null;
    }

    /** The file has its tracks: from here on film goes into it. */
    private static boolean filmBegan() throws Exception {
        Object file = fileOfTheTake();
        return file != null && (boolean) of(com.fadcam.media.FragmentedMp4MuxerWrapper.class, file, "started");
    }

    private static Object lineOfTheTake() throws Exception {
        Object file = fileOfTheTake();
        return file == null ? null : of(com.fadcam.media.FragmentedMp4MuxerWrapper.class, file, "line");
    }

    private static Object fileOfTheTake() throws Exception {
        Class<?> at = Class.forName("android.app.ActivityThread");
        Object services = of(at, at.getMethod("currentActivityThread").invoke(null), "mServices");
        for (Object s : ((Map<?, ?>) services).values()) {
            if (!(s instanceof RecordingService)) continue;
            Object work = of(RecordingService.class, s, "work");
            Object film = work == null ? null : of(OldCameraWork.class, work, "glRecordingPipeline");
            return film == null ? null : of(com.fadcam.opengl.GLRecordingPipeline.class, film, "mediaMuxer");
        }
        return null;
    }

    private static Object of(Class<?> c, Object o, String field) throws Exception {
        java.lang.reflect.Field f = c.getDeclaredField(field);
        f.setAccessible(true);
        return f.get(o);
    }

    private static void say(String s) { Log.i(TAG, "field: " + s); }

    private static void step(Context app, String what, Intent in) throws Exception {
        SharedPreferences p = SharedPreferencesManager.getInstance(app).sharedPreferences;
        switch (what) {
            case "begin": begin(app, p, in); return;
            case "feed": feed(Files.readAllBytes(new File(app.getExternalFilesDir(null), in.getStringExtra("file")).toPath())); return;
            case "unfeed": MicReader.feedForTest = null; return;
            case "films": films(app); return;
            case "woke": say("woke " + OldRecorder.wokeForTest + ", camera work " + (!OldRecorder.camera() && CameraSession.chosen(app) ? "ours" : "old")); return;
            case "end": end(app, p); return;
            case "slow-screen": slowScreen(app, in.getIntExtra("ms", 0), in.getIntExtra("after_ms", 0)); return;
            case "slow-storage": slowStorage(app, in.getIntExtra("ms", 0), in.getIntExtra("after_ms", -1)); return;
            default: break;
        }
        if (before == null) throw new IllegalStateException("begin first");
        switch (what) {
            case "cam-on": ContextCompat.startForegroundService(app, camera(app, Constants.INTENT_ACTION_START_RECORDING)); return;
            case "cam-off": app.startService(camera(app, Constants.INTENT_ACTION_STOP_RECORDING)); return;
            case "zoom": app.startService(camera(app, Constants.INTENT_ACTION_SET_ZOOM_RATIO)
                    .putExtra(Constants.EXTRA_ZOOM_RATIO, in.getFloatExtra("by", 1f))
                    .putExtra(Constants.EXTRA_PAN_X, 0f).putExtra(Constants.EXTRA_PAN_Y, 0f)); return;
            case "torch": app.startService(camera(app, Constants.INTENT_ACTION_TOGGLE_RECORDING_TORCH)); return;
            case "two-on": ContextCompat.startForegroundService(app, two(app, Constants.INTENT_ACTION_START_DUAL_RECORDING)); return;
            case "two-off": app.startService(two(app, Constants.INTENT_ACTION_STOP_DUAL_RECORDING)); return;
            case "webcam-on": ContextCompat.startForegroundService(app, new Intent(app, FloatingWebcamService.class)); return;
            case "webcam-off": app.stopService(new Intent(app, FloatingWebcamService.class)); return;
            case "screen-on":
                say("two encoders " + DualEncoderCapabilityChecker.supportsDualHardwareEncode() + ", live camera in the bubble "
                        + FloatingWebcamService.isPlainWebcamActive() + " " + FloatingWebcamService.getActivePreviewSize());
                app.startActivity(new Intent(app, TransparentPermissionActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        .putExtra(TransparentPermissionActivity.EXTRA_START_HERE, true));
                return;
            case "screen-off": new MediaProjectionHelper(app).stopScreenRecording(); return;
            default: throw new IllegalArgumentException(what);
        }
    }

    private static Intent camera(Context app, String action) { return new Intent(app, RecordingService.class).setAction(action); }

    private static Intent two(Context app, String action) {
        return new Intent(app, com.fadcam.dualcam.service.DualCameraRecordingService.class).setAction(action);
    }

    private static void begin(Context app, SharedPreferences p, Intent in) throws Exception {
        SharedPreferences kept = app.getSharedPreferences(KEPT, 0);
        if (kept.contains("was")) throw new IllegalStateException("an earlier run never ended: end first");
        if (SharedPreferencesManager.getInstance(app).isRecordingInProgress()) throw new IllegalStateException("something is recording");
        JSONObject was = new JSONObject();
        Map<String, ?> all = p.getAll();
        for (String k : KEYS) {
            Object v = all.get(k);
            if (v != null) was.put(k, new JSONObject().put("is", v.getClass().getSimpleName()).put("v", String.valueOf(v)));
        }
        if (!kept.edit().putString("was", was.toString()).commit()) throw new IllegalStateException("could not keep the settings");
        String kind = String.valueOf(in.getStringExtra("what"));
        boolean toFolder = in.getBooleanExtra("folder", false);
        folder = toFolder ? new File(in.getStringExtra("dir")) : null;
        SharedPreferences.Editor e = p.edit()
                .putBoolean(Constants.PREF_MOTION_MODE_ENABLED, "motion".equals(kind))
                .putBoolean("capture_sound_trigger", "sound".equals(kind))
                .putInt(Constants.PREF_MOTION_POST_ROLL_MS, in.getIntExtra("post_ms", 4000))
                .putBoolean(Constants.PREF_MOTION_AUTO_TORCH_ENABLED, false)
                .putBoolean(Constants.PREF_RECORD_AUDIO, true)
                .putString(Constants.PREF_CAMERA_SELECTION, CameraType.BACK.toString())
                .putString(Constants.PREF_SCREEN_RECORDING_AUDIO_SOURCE, Constants.AUDIO_SOURCE_MIC)
                .putBoolean(Constants.PREF_SCREEN_RECORDING_MUTED, false)
                .putBoolean(DualEncoderCapabilityChecker.PREF_DUAL_STREAM_WEBCAM, "webcam".equals(kind))
                .putBoolean(SharedPreferencesManager.PREF_VIDEO_SPLITTING_ENABLED, in.hasExtra("split_mb"))
                .putInt(SharedPreferencesManager.PREF_VIDEO_SPLIT_SIZE_MB, in.getIntExtra("split_mb", 2048));
        // In the app's own files, where its films are easily told from everyone else's, unless the folder itself is what is tried.
        if (!toFolder) e.putString(SharedPreferencesManager.PREF_STORAGE_MODE, SharedPreferencesManager.STORAGE_MODE_INTERNAL);
        String recorder = in.getStringExtra("recorder");
        if (recorder != null) {
            if (!recorder.equals("old") && !recorder.equals("ours") && !recorder.equals("session")) throw new IllegalArgumentException("recorder " + recorder);
            e.putBoolean(OldRecorder.KEY, recorder.equals("old")).putBoolean(CameraSession.OURS, recorder.equals("session"));
        }
        OldRecorder.wokeForTest = null;
        e.commit();
        before = videos(app);
        say("begun " + kind + ", sensitivity " + SharedPreferencesManager.getInstance(app).getMotionSensitivity() + ", "
                + before.size() + " films there before, saving into " + SharedPreferencesManager.getInstance(app).getStorageMode());
    }

    private static void end(Context app, SharedPreferences p) throws Exception {
        app.startService(camera(app, Constants.INTENT_ACTION_STOP_RECORDING));
        new MediaProjectionHelper(app).stopScreenRecording();
        SystemClock.sleep(6000);
        app.stopService(new Intent(app, FloatingWebcamService.class));
        MicReader.feedForTest = null;
        SystemClock.sleep(2000);
        if (before == null) say("the app was closed since begin: films, if any, are left where they are");
        else for (File f : fresh(app)) say((f.delete() ? "deleted " : "COULD NOT DELETE ") + f.getName());
        SharedPreferences kept = app.getSharedPreferences(KEPT, 0);
        String s = kept.getString("was", null);
        if (s == null) { say("no settings to put back"); return; }
        JSONObject was = new JSONObject(s);
        SharedPreferences.Editor e = p.edit();
        for (String k : KEYS) {
            JSONObject o = was.optJSONObject(k);
            if (o == null) { e.remove(k); continue; }
            String v = o.getString("v");
            switch (o.getString("is")) {
                case "Boolean": e.putBoolean(k, Boolean.parseBoolean(v)); break;
                case "Integer": e.putInt(k, Integer.parseInt(v)); break;
                case "Long": e.putLong(k, Long.parseLong(v)); break;
                case "Float": e.putFloat(k, Float.parseFloat(v)); break;
                default: e.putString(k, v);
            }
        }
        e.commit();
        Map<String, ?> now = p.getAll();
        int wrong = 0;
        for (String k : KEYS) {
            JSONObject o = was.optJSONObject(k);
            if (!String.valueOf(now.get(k)).equals(o == null ? "null" : o.getString("v"))) { wrong++; say("NOT PUT BACK " + k); }
        }
        if (wrong == 0) { kept.edit().clear().commit(); say("settings put back"); }
        before = null;
    }

    /** What is in each new film, in numbers only. */
    private static void films(Context app) throws Exception {
        if (before == null) throw new IllegalStateException("begin first");
        List<File> all = new ArrayList<>(fresh(app));
        all.sort((a, b) -> a.getName().compareTo(b.getName()));
        for (File f : all) {
            double[] v = track(f, "video/"), a = track(f, "audio/");
            say(String.format(Locale.US, "film | %s | %d bytes | pictures %d from %.2f to %.2f s | sound %d from %.2f to %.2f s | dir %s", f.getName(),
                    f.length(), (int) v[0], v[1], v[2], (int) a[0], a[1], a[2], f.getParentFile().getName()));
            ffprobe(f);
            if (a[0] == 0) continue;
            WaveformData d = new WaveformExtractor(app).extractWithLevels(Uri.fromFile(f), 8);
            int loud = 0;
            for (float x : d.amplitudes) if (x > 0.05f) loud++;
            StringBuilder s = new StringBuilder();
            for (AutoMarkMapper.Moment m : LoudMoments.find(d.levels, d.bucketMs, d.startOffsetMs, 200, 2000L)) {
                s.append(String.format(Locale.US, " %.2f", m.startMs / 1000.0));
            }
            say(String.format(Locale.US, "heard | %s | %.2f s with something in it | loud marks at%s", f.getName(), loud * d.bucketMs / 1000.0,
                    s.length() == 0 ? " none" : s));
        }
        say("films " + all.size());
    }

    /** The same by ffprobe: Android 10's own reader can miss sound that is in the film (emulator, 12-24). Not on an x86 emulator. */
    private static void ffprobe(File f) {
        try {
            String all = com.arthenica.ffmpegkit.FFprobeKit.execute("-v error -show_entries packet=codec_type,pts_time -of csv=p=0 \""
                    + f.getAbsolutePath() + "\"").getOutput();
            int pics = 0, snd = 0;
            double picEnd = 0, sndEnd = 0;
            for (String l : all.split("\n")) {
                String[] c = l.trim().split(",");
                if (c.length < 2 || c[1].isEmpty() || c[1].equals("N/A")) continue;
                double t = Double.parseDouble(c[1]);
                if (c[0].equals("video")) { pics++; picEnd = Math.max(picEnd, t); }
                if (c[0].equals("audio")) { snd++; sndEnd = Math.max(sndEnd, t); }
            }
            say(String.format(Locale.US, "ffprobe | %s | pictures %d to %.2f s | sound %d to %.2f s", f.getName(), pics, picEnd, snd, sndEnd));
        } catch (Throwable e) {
            say("ffprobe cannot run here");
        }
    }

    /** {how many, when the first, when the last (s)}; all 0 when there is no such track. */
    private static double[] track(File f, String kind) throws Exception {
        MediaExtractor x = new MediaExtractor();
        try {
            x.setDataSource(f.getAbsolutePath());
            for (int i = 0; i < x.getTrackCount(); i++) {
                String mime = x.getTrackFormat(i).getString(MediaFormat.KEY_MIME);
                if (mime == null || !mime.startsWith(kind)) continue;
                x.selectTrack(i);
                int n = 0;
                long first = Long.MAX_VALUE, last = 0;
                do {
                    long t = x.getSampleTime();
                    if (t < 0) break;
                    n++;
                    first = Math.min(first, t);
                    last = Math.max(last, t);
                } while (x.advance());
                return new double[]{n, n == 0 ? 0 : first / 1e6, last / 1e6};
            }
            return new double[]{0, 0, 0};
        } finally {
            x.release();
        }
    }

    /** The test sound, given out at the speed a microphone would; nothing but silence after its end. */
    private static void feed(byte[] raw) {
        MicReader.feedForTest = new MicReader.Feed() {
            private long t0, given;

            @Override public synchronized int give(byte[] out, int at, int room, int bytesPerSecond, int frame) {
                long now = SystemClock.elapsedRealtime();
                if (t0 == 0) { t0 = now; say("the test sound begins"); }
                long due = (now - t0) * bytesPerSecond / 1000;
                if (due - given > bytesPerSecond) given = due - due % frame - bytesPerSecond / 10 / frame * frame;     // nobody was listening
                int n = (int) Math.min(room, due - given);
                n -= n % frame;
                int rate = bytesPerSecond / frame;
                for (int i = 0; i < n; i += frame) {
                    int from = (int) ((given + i) / frame * 44100 / rate) * 2;
                    for (int c = 0; c < frame; c += 2) {
                        out[at + i + c] = from + 1 < raw.length ? raw[from] : 0;
                        out[at + i + c + 1] = from + 1 < raw.length ? raw[from + 1] : 0;
                    }
                }
                given += n;
                return n;
            }
        };
    }

    private static Set<File> fresh(Context app) {
        Set<File> now = videos(app);
        now.removeAll(before);
        return now;
    }

    private static Set<File> videos(Context app) {
        Set<File> out = new HashSet<>();
        walk(app.getExternalFilesDir(null), out);
        walk(app.getFilesDir(), out);
        if (folder != null) walk(folder, out);
        return out;
    }

    private static void walk(File dir, Set<File> out) {
        File[] all = dir == null ? null : dir.listFiles();
        if (all == null) return;
        for (File f : all) {
            if (f.isDirectory()) walk(f, out);
            else if (f.getName().endsWith(".mp4")) out.add(f);
        }
    }
}
