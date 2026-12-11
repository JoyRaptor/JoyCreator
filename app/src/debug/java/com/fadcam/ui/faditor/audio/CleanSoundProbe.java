package com.fadcam.ui.faditor.audio;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.media3.common.C;
import androidx.media3.common.Format;
import androidx.media3.common.MediaItem;
import androidx.media3.common.Player;
import androidx.media3.common.Tracks;
import androidx.media3.exoplayer.ExoPlayer;

import com.fadcam.FLog;
import com.fadcam.ui.faditor.model.Clip;

import java.io.File;

/**
 * AUD-1c device proof, the preview half (tools/cloud/emulator/scripts/aud1c_clean_video.sh): a video item marked with
 * a clean copy, prepared by an ExoPlayer built with {@link CleanSoundSource} (as the Studio preview's players are),
 * must take its picture from the video and its sound from the copy. The copy is made with a sample rate and channel
 * count the video's own sound does not have, so the player's audio format says which file it reads.
 * <pre>adb shell am broadcast -n com.fadcam.beta/com.fadcam.ui.faditor.audio.CleanSoundProbe
 *     -e video /data/local/tmp/x.mp4 -e copy /data/local/tmp/c.m4a --ei in 1000 --ei out 5000</pre>
 * Logs "PROBE cleansound CHECK ...: PASS|FAIL" lines and "PROBE cleansound done".
 */
public class CleanSoundProbe extends BroadcastReceiver {

    private static final String TAG = "CleanSoundProbe";

    @Override
    public void onReceive(Context context, Intent intent) {
        String video = intent.getStringExtra("video");
        String copy = intent.getStringExtra("copy");
        long in = intent.getIntExtra("in", 0);
        long out = intent.getIntExtra("out", 4000);
        Context app = context.getApplicationContext();
        PendingResult pending = goAsync();
        Handler main = new Handler(Looper.getMainLooper());
        main.post(() -> run(app, main, video, copy, in, out, () -> {
            FLog.i(TAG, "PROBE cleansound done");
            pending.finish();
        }));
    }

    private static void check(boolean ok, String what) {
        FLog.i(TAG, "PROBE cleansound CHECK " + what + ": " + (ok ? "PASS" : "FAIL"));
    }

    private static void run(Context app, Handler main, String video, String copy, long in, long out, Runnable done) {
        if (video == null || copy == null || !new File(video).isFile() || !new File(copy).isFile()) {
            FLog.i(TAG, "PROBE cleansound failed: missing video or copy");
            done.run();
            return;
        }
        Clip clip = new Clip(Uri.fromFile(new File(video)), Math.max(out, 1));
        clip.setCleanSoundFile(copy);
        MediaItem item = CleanSoundSource.mark(new MediaItem.Builder()
                .setUri(Uri.fromFile(new File(video)))
                .setClippingConfiguration(new MediaItem.ClippingConfiguration.Builder()
                        .setStartPositionMs(in).setEndPositionMs(out).build()), clip).build();
        check(copy.equals(CleanSoundSource.markOf(item)), "a clip with a clean copy marks its item with it");
        MediaItem plain = CleanSoundSource.mark(new MediaItem.Builder().setUri(Uri.fromFile(new File(video))),
                new Clip(Uri.fromFile(new File(video)), 1000)).build();
        check(CleanSoundSource.markOf(plain) == null, "a clip without one leaves its item unmarked");

        ExoPlayer withCopy = player(app);
        ExoPlayer without = player(app);
        withCopy.setMediaItem(item);
        without.setMediaItem(plain);
        withCopy.prepare();
        without.prepare();
        final int[] tries = {0};
        main.postDelayed(new Runnable() {
            @Override public void run() {
                Format a1 = selected(withCopy, C.TRACK_TYPE_AUDIO);
                Format v1 = selected(withCopy, C.TRACK_TYPE_VIDEO);
                Format a0 = selected(without, C.TRACK_TYPE_AUDIO);
                if ((a1 == null || v1 == null || a0 == null) && ++tries[0] < 40
                        && withCopy.getPlayerError() == null && without.getPlayerError() == null) {
                    main.postDelayed(this, 250);
                    return;
                }
                FLog.i(TAG, "PROBE cleansound formats: marked audio " + fmt(a1) + ", marked video " + fmt(v1)
                        + ", plain audio " + fmt(a0) + "; errors " + withCopy.getPlayerError() + " / " + without.getPlayerError());
                check(withCopy.getPlayerError() == null, "the marked item plays without an error");
                check(v1 != null && v1.width > 0, "the marked item still shows the video's picture");
                check(a1 != null && a0 != null && (a1.sampleRate != a0.sampleRate || a1.channelCount != a0.channelCount),
                        "the marked item's sound is not the video's own (" + fmt(a1) + " vs " + fmt(a0) + ")");
                check(a1 != null && a1.sampleRate == 22050 && a1.channelCount == 1,
                        "the marked item's sound is the clean copy (22050 Hz mono)");
                check(withCopy.getDuration() > 0 && Math.abs(withCopy.getDuration() - (out - in)) < 300,
                        "the marked item keeps the clip's in and out (" + withCopy.getDuration() + " ms)");
                // A copy that is gone plays the original rather than nothing
                ExoPlayer gone = player(app);
                Clip lost = new Clip(Uri.fromFile(new File(video)), 1000);
                lost.setCleanSoundFile(copy + ".missing");
                gone.setMediaItem(CleanSoundSource.mark(new MediaItem.Builder().setUri(Uri.fromFile(new File(video))), lost).build());
                gone.prepare();
                main.postDelayed(() -> {
                    Format ag = selected(gone, C.TRACK_TYPE_AUDIO);
                    check(gone.getPlayerError() == null && ag != null && a0 != null && ag.sampleRate == a0.sampleRate,
                            "a missing copy plays the video's own sound, no error");
                    withCopy.release();
                    without.release();
                    gone.release();
                    done.run();
                }, 3000);
            }
        }, 500);
    }

    @NonNull
    private static ExoPlayer player(Context app) {
        ExoPlayer p = new ExoPlayer.Builder(app).setMediaSourceFactory(CleanSoundSource.create(app)).build();
        p.setVolume(0f);
        p.addListener(new Player.Listener() { });
        return p;
    }

    private static Format selected(ExoPlayer p, int type) {
        for (Tracks.Group g : p.getCurrentTracks().getGroups()) {
            if (g.getType() != type) continue;
            for (int i = 0; i < g.length; i++) if (g.isTrackSelected(i)) return g.getTrackFormat(i);
        }
        return null;
    }

    private static String fmt(Format f) {
        if (f == null) return "none";
        return f.sampleMimeType + (f.sampleRate > 0 ? " " + f.sampleRate + " Hz x" + f.channelCount : "")
                + (f.width > 0 ? " " + f.width + "x" + f.height : "");
    }
}
