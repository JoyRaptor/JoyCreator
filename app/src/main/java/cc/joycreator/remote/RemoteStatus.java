package cc.joycreator.remote;

import android.app.ActivityManager;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.net.ConnectivityManager;
import android.net.NetworkCapabilities;
import android.os.BatteryManager;
import android.os.Environment;
import android.os.StatFs;
import android.os.SystemClock;
import android.preference.PreferenceManager;

import com.fadcam.CameraType;
import com.fadcam.Constants;
import com.fadcam.SharedPreferencesManager;
import com.fadcam.streaming.RemoteStreamManager;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.Locale;

/** What the Remote page is told about this phone, every two seconds: only what the page shows, nothing about who asks. */
public final class RemoteStatus {

    private static final double GB = 1024.0 * 1024 * 1024;

    private RemoteStatus() {}

    static String json(Context c) throws JSONException {
        RemoteStreamManager m = RemoteStreamManager.getInstance();
        SharedPreferencesManager p = SharedPreferencesManager.getInstance(c);
        CameraType cam = p.getCameraSelection();
        // The recorder's own word counts too: Remote may have come on in the middle of a take.
        boolean filming = m.isRecording() || p.isRecordingInProgress();
        long up = m.uptimeMs() / 1000;
        return new JSONObject()
                .put("isRecording", filming)
                .put("startWaits", com.fadcam.services.RecordingService.takeWaits())
                .put("isPaused", filming && m.isPaused())
                .put("batteryDetails", battery(c))
                .put("storage", used(storage()))
                .put("memoryUsage", used(memory(c)))
                .put("activeConnections", m.watchers.now(SystemClock.elapsedRealtime()))
                .put("totalDataTransferredMb", m.watchers.bytes() / (1024 * 1024))
                .put("uptime", String.format(Locale.US, "%d:%02d:%02d", up / 3600, up / 60 % 60, up % 60))
                .put("networkType", network(c))
                .put("torchState", torchOn(c))
                .put("zoomRatio", round(p.getSpecificZoomRatio(cam)))
                .put("quality", c.getSharedPreferences("FadCamPrefs", Context.MODE_PRIVATE).getString("quality_preset", "HIGH"))
                .put("zoomRatioMax", round(p.getMaxSupportedZoomRatio(cam)))
                .toString();
    }

    /** The recorder and the torch both keep it here. */
    @SuppressWarnings("deprecation")
    private static boolean torchOn(Context c) {
        return PreferenceManager.getDefaultSharedPreferences(c).getBoolean(Constants.PREF_TORCH_STATE, false);
    }

    private static JSONObject battery(Context c) throws JSONException {
        Intent i = c.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        int level = i == null ? -1 : i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
        int of = i == null ? 0 : i.getIntExtra(BatteryManager.EXTRA_SCALE, 0);
        int state = i == null ? -1 : i.getIntExtra(BatteryManager.EXTRA_STATUS, -1);
        return new JSONObject().put("percent", level < 0 || of <= 0 ? -1 : level * 100 / of)
                .put("status", state == BatteryManager.BATTERY_STATUS_CHARGING ? "Charging"
                        : state == BatteryManager.BATTERY_STATUS_FULL ? "Full" : "Discharging");
    }

    private static String network(Context c) {
        ConnectivityManager cm = c.getSystemService(ConnectivityManager.class);
        NetworkCapabilities n = cm == null ? null : cm.getNetworkCapabilities(cm.getActiveNetwork());
        if (n == null) return "none";
        if (n.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) return "Wi-Fi";
        if (n.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) return "cable";
        return n.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) ? "mobile" : "other";
    }

    // ---- how full, as {free, all} in bytes ----

    public static float storageFree() {
        return share(storage());
    }

    public static float memoryFree(Context c) {
        return share(memory(c));
    }

    private static long[] storage() {
        try {
            StatFs s = new StatFs(Environment.getExternalStorageDirectory().getPath());
            return new long[]{s.getAvailableBytes(), s.getTotalBytes()};
        } catch (IllegalArgumentException e) {
            return new long[]{0, 0};
        }
    }

    private static long[] memory(Context c) {
        ActivityManager am = c == null ? null : c.getSystemService(ActivityManager.class);
        if (am == null) return new long[]{0, 0};
        ActivityManager.MemoryInfo i = new ActivityManager.MemoryInfo();
        am.getMemoryInfo(i);
        return new long[]{i.availMem, i.totalMem};
    }

    private static float share(long[] v) {
        return v[1] <= 0 ? 0f : Math.max(0f, Math.min(1f, (float) v[0] / v[1]));
    }

    /** "61% (78.0/128.0 GB)", as trend.js reads it; empty when the phone would not say. */
    private static String used(long[] v) {
        if (v[1] <= 0) return "";
        return String.format(Locale.US, "%d%% (%.1f/%.1f GB)", Math.round((1f - share(v)) * 100),
                (v[1] - v[0]) / GB, v[1] / GB);
    }

    private static double round(float v) {
        return Math.round(v * 100) / 100.0;
    }
}
