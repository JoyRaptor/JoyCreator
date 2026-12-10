package com.fadcam.ui.capture.prompter;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.media.MediaMetadataRetriever;
import android.util.Log;

import java.util.ArrayList;
import java.util.List;

/**
 * DEBUG ONLY (DOC-1d proof): how much of a picture is the teleprompter's colour. Given a recorded take (.mp4) it reads
 * frames through MediaMetadataRetriever; given a screenshot (.png) it reads that. For each picture it reports the share
 * of pixels within {@code tol} of {@code colour} over the whole picture and in its busiest of 4x4 tiles, so a column of
 * Paper-coloured words shows up plainly in a screenshot and must be absent from the recording.
 *
 * <pre>adb shell am broadcast -n com.fadcam.beta/com.fadcam.ui.capture.prompter.PrompterFrameProbe \
 *     -e path /sdcard/.../take.mp4 -e colour F6F1E7 --ei tol 10</pre>
 * Result: {@code adb logcat -s PrompterProbe}, one line per picture and a summary line "max tile=...".
 */
public final class PrompterFrameProbe extends BroadcastReceiver {

    private static final String TAG = "PrompterProbe";

    @Override
    public void onReceive(Context context, Intent intent) {
        final String path = intent.getStringExtra("path");
        final String hex = intent.getStringExtra("colour");
        final int tol = intent.getIntExtra("tol", 10);
        final PendingResult done = goAsync();
        new Thread(() -> {
            try {
                int colour = (int) Long.parseLong(hex == null ? "F6F1E7" : hex, 16);
                List<Bitmap> pics = new ArrayList<>();
                if (path != null && path.endsWith(".png")) {
                    Bitmap b = BitmapFactory.decodeFile(path);
                    if (b != null) pics.add(b);
                } else if (path != null) {
                    MediaMetadataRetriever r = new MediaMetadataRetriever();
                    try {
                        r.setDataSource(path);
                        String d = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
                        long ms = d == null ? 0 : Long.parseLong(d);
                        for (int i = 1; i <= 4; i++) {
                            Bitmap b = r.getFrameAtTime(ms * 1000L * i / 5, MediaMetadataRetriever.OPTION_CLOSEST);
                            if (b != null) pics.add(b);
                        }
                    } finally {
                        r.release();
                    }
                }
                float maxAll = 0f, maxTile = 0f;
                int n = 0;
                for (Bitmap b : pics) {
                    float[] f = share(b, colour, tol);
                    Log.i(TAG, "picture " + (n++) + " " + b.getWidth() + "x" + b.getHeight() + " all=" + f[0] + " tile=" + f[1]);
                    maxAll = Math.max(maxAll, f[0]);
                    maxTile = Math.max(maxTile, f[1]);
                    b.recycle();
                }
                Log.i(TAG, "done path=" + path + " pictures=" + n + " max all=" + maxAll + " max tile=" + maxTile);
            } catch (Throwable t) {
                Log.e(TAG, "failed " + path, t);
                Log.i(TAG, "done path=" + path + " pictures=0 error=" + t);
            } finally {
                done.finish();
            }
        }, "PrompterProbe").start();
    }

    /** {share of the whole picture, share of the busiest 4x4 tile}, sampling every 3rd pixel. */
    private static float[] share(Bitmap b, int colour, int tol) {
        int w = b.getWidth(), h = b.getHeight();
        int cr = (colour >> 16) & 0xFF, cg = (colour >> 8) & 0xFF, cb = colour & 0xFF;
        int[] hit = new int[16], all = new int[16];
        int[] row = new int[w];
        for (int y = 0; y < h; y += 3) {
            b.getPixels(row, 0, w, 0, y, w, 1);
            int ty = Math.min(3, y * 4 / h);
            for (int x = 0; x < w; x += 3) {
                int p = row[x], t = ty * 4 + Math.min(3, x * 4 / w);
                all[t]++;
                if (Math.abs(((p >> 16) & 0xFF) - cr) <= tol && Math.abs(((p >> 8) & 0xFF) - cg) <= tol
                        && Math.abs((p & 0xFF) - cb) <= tol) hit[t]++;
            }
        }
        int hits = 0, total = 0;
        float tile = 0f;
        for (int i = 0; i < 16; i++) {
            hits += hit[i];
            total += all[i];
            if (all[i] > 0) tile = Math.max(tile, hit[i] / (float) all[i]);
        }
        return new float[]{total == 0 ? 0f : hits / (float) total, tile};
    }
}
