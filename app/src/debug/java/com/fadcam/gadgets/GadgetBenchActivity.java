package com.fadcam.gadgets;

import android.app.Activity;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaMetadataRetriever;
import android.os.Bundle;
import android.util.Log;

import androidx.annotation.NonNull;

import com.fadcam.Constants;
import com.fadcam.SharedPreferencesManager;

import java.io.File;
import java.io.FileOutputStream;
import java.util.Locale;

/**
 * DEBUG ONLY. P090 device check (tools/phone-queue/entries/gadgets-capture.ps1): switches the four capture gadgets
 * through {@link GadgetPrefs}, the same prefs the side menu writes, so a queued script can record with them on and
 * put the owner's choices back afterwards. Extras ({@code -e do ...}):
 * <ul>
 *   <li>{@code on} / {@code off}: every gadget on (or off). The first call remembers the values that were there
 *       (in its own prefs file), so a run that dies half way still restores the owner's real choices. Both also
 *       put the home tab in camera mode (the owner's recording mode is remembered the same way).</li>
 *   <li>{@code restore}: writes the remembered values back and forgets them.</li>
 *   <li>{@code probe -e file <mp4>}: counts the recording's video frames and its frame rate, and saves the frame at
 *       5 s (or the middle of a shorter file) as a PNG under the app's external files ({@code bench/}).</li>
 * </ul>
 * Logs to tag {@code GadgetBench}; every call ends with "done &lt;what&gt;".
 */
public class GadgetBenchActivity extends Activity {

    private static final String TAG = "GadgetBench";
    private static final String SAVED = "gadget_bench_saved";
    private static final String HELD = "held";
    /** The owner's recording mode (camera or screen), remembered with the gadgets. */
    private static final String MODE = "recording_mode";

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        String what = getIntent().getStringExtra("do");
        if (what == null) what = "";
        final String w = what;
        if ("probe".equals(w)) {
            final String file = getIntent().getStringExtra("file");
            new Thread(() -> {
                try {
                    probe(file);
                } catch (Throwable t) {
                    Log.e(TAG, "probe failed", t);
                }
                Log.i(TAG, "done probe");
                runOnUiThread(this::finish);
            }, "GadgetBench").start();
            return;
        }
        try {
            switch (w) {
                case "on": set(true); break;
                case "off": set(false); break;
                case "restore": restore(); break;
                default: Log.w(TAG, "unknown do=" + w); break;
            }
            Log.i(TAG, "state " + state());
        } catch (Throwable t) {
            Log.e(TAG, "failed " + w, t);
        }
        Log.i(TAG, "done " + w);
        finish();
    }

    private void set(boolean on) {
        SharedPreferences saved = getSharedPreferences(SAVED, MODE_PRIVATE);
        if (!saved.getBoolean(HELD, false)) {
            SharedPreferences.Editor e = saved.edit();
            for (String g : GadgetPrefs.ALL) e.putBoolean(g, GadgetPrefs.isOn(this, g));
            e.putString(MODE, SharedPreferencesManager.getInstance(this).getCurrentRecordingMode());
            e.putBoolean(HELD, true);
            e.commit();
            Log.i(TAG, "remembered " + state());
        }
        SharedPreferences.Editor e = GadgetPrefs.prefs(this).edit();
        for (String g : GadgetPrefs.ALL) e.putBoolean(GadgetPrefs.key(g), on);
        e.commit();
        // The gadgets ride on the CAMERA picture: the home tab must open in camera mode, not screen recording.
        SharedPreferencesManager.getInstance(this).setCurrentRecordingMode(Constants.MODE_FADCAM);
    }

    private void restore() {
        SharedPreferences saved = getSharedPreferences(SAVED, MODE_PRIVATE);
        if (!saved.getBoolean(HELD, false)) {
            Log.i(TAG, "restore: nothing remembered, gadgets left as they are");
            return;
        }
        SharedPreferences.Editor e = GadgetPrefs.prefs(this).edit();
        for (String g : GadgetPrefs.ALL) e.putBoolean(GadgetPrefs.key(g), saved.getBoolean(g, false));
        e.commit();
        String mode = saved.getString(MODE, null);
        if (mode != null) SharedPreferencesManager.getInstance(this).setCurrentRecordingMode(mode);
        saved.edit().clear().commit();
        Log.i(TAG, "restored");
    }

    @NonNull
    private String state() {
        StringBuilder s = new StringBuilder();
        for (String g : GadgetPrefs.ALL) s.append(g).append('=').append(GadgetPrefs.isOn(this, g)).append(' ');
        s.append("mode=").append(SharedPreferencesManager.getInstance(this).getCurrentRecordingMode());
        return s.toString();
    }

    private void probe(String path) throws Exception {
        if (path == null) {
            Log.w(TAG, "probe: no file extra");
            return;
        }
        File f = new File(path);
        if (!f.isFile()) {
            Log.w(TAG, "probe: no file at " + path);
            return;
        }
        MediaExtractor ex = new MediaExtractor();
        int frames = 0, w = 0, h = 0;
        long first = -1, last = -1;
        try {
            ex.setDataSource(f.getAbsolutePath());
            int track = -1;
            for (int i = 0; i < ex.getTrackCount(); i++) {
                String m = ex.getTrackFormat(i).getString(MediaFormat.KEY_MIME);
                if (m != null && m.startsWith("video/")) { track = i; break; }
            }
            if (track < 0) {
                Log.w(TAG, "probe: no video track in " + path);
                return;
            }
            MediaFormat fmt = ex.getTrackFormat(track);
            w = fmt.containsKey(MediaFormat.KEY_WIDTH) ? fmt.getInteger(MediaFormat.KEY_WIDTH) : 0;
            h = fmt.containsKey(MediaFormat.KEY_HEIGHT) ? fmt.getInteger(MediaFormat.KEY_HEIGHT) : 0;
            ex.selectTrack(track);
            while (true) {
                long t = ex.getSampleTime();
                if (t < 0) break;
                if (first < 0 || t < first) first = t;
                if (t > last) last = t;
                frames++;
                if (!ex.advance()) break;
            }
        } finally {
            ex.release();
        }
        double spanS = (last - first) / 1e6;
        double fps = frames > 1 && spanS > 0 ? (frames - 1) / spanS : 0;
        long atUs = Math.min(5_000_000L, Math.max(0L, (first + last) / 2));
        String saved = "none";
        MediaMetadataRetriever r = new MediaMetadataRetriever();
        try {
            r.setDataSource(f.getAbsolutePath());
            Bitmap bmp = r.getFrameAtTime(atUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
            if (bmp != null) {
                File dir = new File(getExternalFilesDir(null), "bench");
                //noinspection ResultOfMethodCallIgnored
                dir.mkdirs();
                File png = new File(dir, "gadget_frame.png");
                try (FileOutputStream o = new FileOutputStream(png)) {
                    bmp.compress(Bitmap.CompressFormat.PNG, 100, o);
                }
                bmp.recycle();
                saved = png.getAbsolutePath();
            }
        } finally {
            try { r.release(); } catch (Exception ignored) { }
        }
        Log.i(TAG, String.format(Locale.ROOT,
                "probe frames=%d spanMs=%d fps=%.1f size=%dx%d frameAtMs=%d png=%s",
                frames, Math.round(spanS * 1000), fps, w, h, atUs / 1000, saved));
    }
}
