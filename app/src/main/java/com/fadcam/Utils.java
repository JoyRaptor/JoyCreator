package com.fadcam;

import android.content.Context;
import android.media.MediaCodecInfo;
import android.media.MediaCodecList;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.util.Size;
import android.widget.Toast;

import androidx.annotation.Nullable;
import androidx.annotation.StringRes;

import java.io.File;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.Locale;

/** Small things many places ask for. */
public final class Utils {
    private static final String TAG = "Utils";
    private static final long MINUTE = 60_000, HOUR = 60 * MINUTE, DAY = 24 * HOUR;

    private Utils() { }

    /** "Just now", "5m ago", "2h ago", "3d ago", "1wk ago", "2mos ago", "1yr ago"; "" for no time. */
    public static String formatTimeAgo(long when) {
        if (when <= 0) return "";
        long gone = System.currentTimeMillis() - when;
        if (gone < MINUTE) return "Just now";
        if (gone < HOUR) return gone / MINUTE + "m ago";
        if (gone < DAY) return gone / HOUR + "h ago";
        long days = gone / DAY;
        return days < 7 ? days + "d ago" : days < 30 ? some(days / 7, "wk") : days < 365 ? some(days / 30, "mo") : some(days / 365, "yr");
    }

    private static String some(long n, String what) { return n + what + (n == 1 ? " ago" : "s ago"); }

    /** Less than a day old. */
    public static boolean isVideoConsideredNew(long when) { return when > 0 && System.currentTimeMillis() - when < DAY; }

    /** The time in an old take's name, "FadCam_20260102_030405.mp4", or -1. */
    public static long parseTimestampFromFilename(@Nullable String name) {
        String start = Constants.RECORDING_DIRECTORY + "_", end = "." + Constants.RECORDING_FILE_EXTENSION;
        if (name == null || !name.startsWith(start) || !name.endsWith(end)) return -1;
        try {
            return new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).parse(name.substring(start.length(), name.length() - end.length())).getTime();
        } catch (ParseException e) {
            return -1;
        }
    }

    /** Bits a second for a film of this size and rate: an eighth of a bit for each dot. */
    public static int estimateBitrate(Size size, int rate) { return size.getWidth() * size.getHeight() * rate / 8; }

    /** Whether the phone can write this kind of film or sound. */
    public static boolean isCodecSupported(String type) {
        for (MediaCodecInfo codec : new MediaCodecList(MediaCodecList.ALL_CODECS).getCodecInfos()) {
            if (!codec.isEncoder()) continue;
            for (String t : codec.getSupportedTypes()) if (t.equalsIgnoreCase(type)) return true;
        }
        return false;
    }

    /** A word on the screen for half a second. */
    public static void showQuickToast(Context c, @StringRes int words) { showQuickToast(c, c.getString(words)); }

    public static void showQuickToast(Context c, String words) {
        Toast t = Toast.makeText(c, words, Toast.LENGTH_SHORT);
        t.show();
        new Handler(Looper.getMainLooper()).postDelayed(t::cancel, 500);
    }

    /** Tells the phone's gallery that a file is there. */
    public static void scanFileWithMediaStore(Context c, String path) {
        if (c == null || path == null || path.isEmpty()) return;
        try {
            MediaScannerConnection.scanFile(c.getApplicationContext(), new String[]{path}, null,
                    (p, found) -> { if (found == null) FLog.w(TAG, "The gallery did not take a file"); });
        } catch (RuntimeException e) {
            FLog.w(TAG, "The gallery could not be told of a file", e);
        }
    }

    /** The file behind a file:// address; null for any other, which has none the app may open by path. */
    @Nullable public static File getFileFromSafUriIfPossible(Context c, @Nullable Uri at) {
        return at != null && "file".equals(at.getScheme()) && at.getPath() != null ? new File(at.getPath()) : null;
    }
}
