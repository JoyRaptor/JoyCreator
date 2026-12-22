package com.fadcam.ui.livestrip;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;

import com.fadcam.FLog;
import com.fadcam.ui.faditor.ai.AIJobService;
import com.fadcam.ui.faditor.transcript.Transcript;
import com.fadcam.ui.faditor.transcript.TranscriptionEngine;

import java.io.File;

/**
 * DR2-e device proof: the live strip's TRANSCRIBE and AI pills, seen on the lobby while the job runs (the emulator runs no
 * speech model). Starts the jobs through the app's own entry points, so the pills come from the real reporting path:
 * <pre>
 * adb shell am broadcast -n com.fadcam.beta/com.fadcam.ui.livestrip.LiveJobProbe -e do transcribe -e file /sdcard/Download/TEST_x.mp4
 *     a real transcription (TranscriptionEngine.transcribe, as Studio's captions call it; an already downloaded model if
 *     there is one, else the small one, downloaded once). "LJ transcribe started model=..." then "LJ transcribe done
 *     words=N" or "LJ transcribe error ...".
 * adb shell am broadcast -n com.fadcam.beta/com.fadcam.ui.livestrip.LiveJobProbe -e do ai -e secs 25
 *     an AI job as the AI features report one (AIJobService.start / update / stop) that lasts SECS seconds: "LJ ai started",
 *     "LJ ai stopped". The job itself does nothing; what is under test is the strip.
 * </pre>
 * Results: {@code adb logcat -s LiveJobProbe}, every line starts "LJ ".
 */
public final class LiveJobProbe extends BroadcastReceiver {

    private static final String TAG = "LiveJobProbe";

    @Override
    public void onReceive(Context context, Intent intent) {
        final Context app = context.getApplicationContext();
        String what = intent.getStringExtra("do");
        if ("transcribe".equals(what)) transcribe(app, intent.getStringExtra("file"));
        else if ("ai".equals(what)) ai(app, parse(intent.getStringExtra("secs"), 25));
        else FLog.w(TAG, "LJ unknown do=" + what);
    }

    private static void transcribe(@NonNull Context app, String path) {
        if (path == null || !new File(path).isFile()) {
            FLog.i(TAG, "LJ transcribe error no such file: " + path);
            return;
        }
        long outMs = 0;
        MediaMetadataRetriever r = new MediaMetadataRetriever();
        try {
            r.setDataSource(path);
            String d = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
            outMs = d == null ? 0 : Long.parseLong(d);
        } catch (Exception e) {
            FLog.i(TAG, "LJ transcribe error unreadable file: " + e);
            return;
        } finally {
            try { r.release(); } catch (Exception ignored) { }
        }
        final TranscriptionEngine te = new TranscriptionEngine(app);
        TranscriptionEngine.ModelType type = te.anyReadyModel();
        if (type == null) type = TranscriptionEngine.ModelType.FAST;
        FLog.i(TAG, "LJ transcribe started model=" + type + " ms=" + outMs);
        te.transcribe(Uri.fromFile(new File(path)), 0, outMs, type, new TranscriptionEngine.Callback() {
            @Override public void onProgress(@NonNull String status, float fraction) { }
            @Override public void onResult(@NonNull Transcript t) {
                FLog.i(TAG, "LJ transcribe done words=" + t.words.size());
                te.shutdown();
            }
            @Override public void onError(@NonNull String message) {
                FLog.i(TAG, "LJ transcribe error " + message);
                te.shutdown();
            }
        });
    }

    private static void ai(@NonNull Context app, int secs) {
        AIJobService.start(app, "TEST live strip check");
        FLog.i(TAG, "LJ ai started secs=" + secs);
        final Handler h = new Handler(Looper.getMainLooper());
        for (int i = 1; i < secs; i++) {
            final int pct = i * 100 / secs;
            h.postDelayed(() -> AIJobService.update(app, "TEST live strip check", pct), i * 1000L);
        }
        h.postDelayed(() -> {
            AIJobService.stop(app);
            FLog.i(TAG, "LJ ai stopped");
        }, secs * 1000L);
    }

    private static int parse(String s, int fallback) {
        try { return s == null ? fallback : Integer.parseInt(s.trim()); } catch (NumberFormatException e) { return fallback; }
    }
}
