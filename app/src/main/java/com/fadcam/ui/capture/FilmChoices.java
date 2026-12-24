package com.fadcam.ui.capture;

import android.content.Context;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.params.StreamConfigurationMap;
import android.graphics.SurfaceTexture;
import android.media.MediaCodecInfo;
import android.media.MediaCodecList;
import android.os.Build;
import android.util.DisplayMetrics;
import android.util.Range;
import android.util.Size;
import android.view.WindowManager;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.Constants;
import com.fadcam.FLog;
import com.fadcam.SharedPreferencesManager;
import com.fadcam.Utils;
import com.fadcam.VideoCodec;
import com.fadcam.media.CameraSizes;
import com.fadcam.media.FilmShape;
import com.fadcam.media.FilmTurn;
import com.fadcam.opengl.PhoneHold;
import com.fadcam.utils.camera.HighSpeedCaptureHelper;

import java.util.ArrayList;
import java.util.List;

/**
 * What the chosen camera can really film on this phone, and what it is set to. A choice is only here when the camera
 * offers it and the phone can write it: the page shows nothing else.
 */
final class FilmChoices {
    private static final String TAG = "FilmChoices";
    private static final int[] RATES = {24, 30, 60, 90, 120};

    private final Context c;
    private final SharedPreferencesManager prefs;
    private final int screenW, screenH;
    private String readFor = "";
    @Nullable private String id;
    private List<int[]> sizes = new ArrayList<>();
    private List<MediaCodecInfo.VideoCapabilities> writers = new ArrayList<>();

    FilmChoices(@NonNull Context c) {
        this.c = c;
        prefs = SharedPreferencesManager.getInstance(c);
        DisplayMetrics m = new DisplayMetrics();
        ((WindowManager) c.getSystemService(Context.WINDOW_SERVICE)).getDefaultDisplay().getRealMetrics(m);
        screenW = m.widthPixels;
        screenH = m.heightPixels;
    }

    /** Asked again when the camera or the file type changes. */
    private void read() {
        String now = CameraSizes.id(c, prefs, CaptureCamera.big(c)) + "|" + codec() + upright();
        if (now.equals(readFor)) return;
        readFor = now;
        id = CameraSizes.id(c, prefs, CaptureCamera.big(c));
        writers = writers(codec().getMimeType());
        sizes = new ArrayList<>();
        for (int[] s : CameraSizes.offered(c, id)) if (writable(s[0], s[1], 0)) sizes.add(s);
        FLog.i(TAG, now + " screen " + screenW + "x" + screenH + ": " + shapes() + " now " + film());
    }

    private static List<MediaCodecInfo.VideoCapabilities> writers(String mime) {
        List<MediaCodecInfo.VideoCapabilities> out = new ArrayList<>();
        try {
            for (MediaCodecInfo i : new MediaCodecList(MediaCodecList.REGULAR_CODECS).getCodecInfos()) {
                if (!i.isEncoder()) continue;
                for (String t : i.getSupportedTypes()) {
                    if (t.equalsIgnoreCase(mime)) out.add(i.getCapabilitiesForType(t).getVideoCapabilities());
                }
            }
        } catch (Exception e) {
            FLog.w(TAG, "writer: " + e);
        }
        return out;
    }

    private boolean writable(int w, int h, int rate) {
        if (writers.isEmpty()) return true;
        // Some writers name only the wide way of a size and write the tall one just as well.
        for (MediaCodecInfo.VideoCapabilities v : writers) {
            for (int[] s : new int[][]{{w, h}, {h, w}}) {
                try {
                    if (v.isSizeSupported(s[0], s[1])
                            && (rate == 0 || v.getSupportedFrameRatesFor(s[0], s[1]).getUpper() >= rate - 1)) return true;
                } catch (IllegalArgumentException ignored) { }
            }
        }
        return false;
    }

    // ── as it stands: what the next take really films ───────────────────────────

    /** {long side, short side} as the camera names it. */
    @NonNull Size film() {
        read();
        return CameraSizes.film(c, prefs, id != null ? id : CameraSizes.id(c, prefs, CaptureCamera.big(c)));
    }

    boolean upright() {
        return !SharedPreferencesManager.ORIENTATION_LANDSCAPE.equals(prefs.getVideoOrientation());
    }

    /** {across, down} of the film as it is seen on the screen now: a sideways film lies turned while the screen stays upright. */
    @NonNull int[] seen(int screen) {
        Size f = film();
        int[] s = FilmShape.watched(f.getWidth(), f.getHeight(), upright());
        return turned(screen) % 180 == 0 ? s : new int[]{s[1], s[0]};
    }

    /** How far clockwise the film lies turned on the screen now. */
    int turned(int screen) {
        Size f = film();
        int[] s = FilmShape.watched(f.getWidth(), f.getHeight(), upright());
        return FilmTurn.shown(wide(), s[0] > s[1], PhoneHold.inUse(), screen);
    }

    /** {across, down} of all the camera sees, on the screen now, for a film of {@link #seen}; the film itself when it is all. */
    @NonNull int[] all(int screen) {
        int[] f = seen(screen);
        if (!showsAll()) return f;
        Size film = film(), z = CameraSizes.all(c, id, film);
        int[] s = FilmShape.watched(film.getWidth(), film.getHeight(), upright());
        float ratio = Math.max(z.getWidth(), z.getHeight()) / (float) Math.min(z.getWidth(), z.getHeight());
        float[] k = FilmTurn.keeps(ratio, wide(), s[0] / (float) s[1], PhoneHold.inUse());
        boolean lies = turned(screen) % 180 != 0;
        return new int[]{Math.round(f[0] / k[lies ? 1 : 0]), Math.round(f[1] / k[lies ? 0 : 1])};
    }

    /** One camera's picture can show more than is filmed; two at once are asked for no more than the film. */
    boolean showsAll() {
        return !prefs.getCameraSelection().isDual();
    }

    private boolean wide() {
        try {
            Integer sensor = CameraSizes.about(c, id).get(CameraCharacteristics.SENSOR_ORIENTATION);
            return sensor != null && sensor % 180 == 0;
        } catch (Exception e) {
            FLog.w(TAG, "sensor: " + e);
            return false;
        }
    }

    @Nullable FilmShape.Shape shape() {
        Size f = film();
        return FilmShape.of(f.getWidth(), f.getHeight(), screenW, screenH);
    }

    int side() {
        return Math.min(film().getWidth(), film().getHeight());
    }

    int rate() {
        int want = prefs.getSpecificVideoFrameRate(CaptureCamera.big(c)), best = 0;
        List<Integer> can = rates();
        for (int r : can) if (r <= want) best = r;
        return can.contains(want) ? want : best > 0 ? best : can.isEmpty() ? want : can.get(0);
    }

    VideoCodec codec() {
        VideoCodec v = prefs.getVideoCodec();
        return Utils.isCodecSupported(v.getMimeType()) ? v : VideoCodec.AVC;
    }

    /** How much of the camera's own picture the film keeps, 0..1; 1 when it does not say. */
    float kept() {
        read();
        int[] s = CameraSizes.sensor(c, id);
        Size f = film();
        float[] k = FilmShape.keeps(s[0], s[1], f.getWidth(), f.getHeight());
        return FilmShape.whole(s[0], s[1], f.getWidth(), f.getHeight()) ? 1f : k[0] * k[1];
    }

    // ── what there is to choose from ────────────────────────────────────────

    @NonNull List<FilmShape.Shape> shapes() {
        read();
        List<FilmShape.Shape> out = new ArrayList<>();
        for (FilmShape.Shape s : FilmShape.Shape.values()) {
            if (!FilmShape.sizes(sizes, s, screenW, screenH).isEmpty()) out.add(s);
        }
        return out;
    }

    /** The sizes in the shape now chosen, biggest first. */
    @NonNull List<int[]> qualities() {
        read();
        FilmShape.Shape s = shape();
        return FilmShape.sizes(sizes, s == null ? FilmShape.Shape.WIDE : s, screenW, screenH);
    }

    @NonNull List<Integer> rates() {
        read();
        List<Integer> out = new ArrayList<>();
        Size f = film();
        if (prefs.getCameraSelection().isDual()) {      // the recorder of two asks both cameras for the usual rate
            out.add(30);
            return out;
        }
        for (int r : RATES) if (runs(f, r) && writable(f.getWidth(), f.getHeight(), r)) out.add(r);
        if (out.isEmpty()) out.add(30);
        return out;
    }

    private boolean runs(Size f, int rate) {
        try {
            CameraCharacteristics about = CameraSizes.about(c, id);
            StreamConfigurationMap map = about.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP);
            long each = map == null ? 0 : map.getOutputMinFrameDuration(SurfaceTexture.class, f);
            Range<Integer>[] ranges = about.get(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES);
            boolean fast = each <= 0 || each <= 1_050_000_000L / rate;
            if (fast && ranges != null) for (Range<Integer> r : ranges) if (r.contains(rate)) return true;
            if (rate < 60 || "samsung".equalsIgnoreCase(Build.MANUFACTURER)) return false;   // the recorder's own rule
            Size quick = HighSpeedCaptureHelper.getBestHighSpeedSize(about, rate, f.getWidth(), f.getHeight());
            return f.equals(quick);
        } catch (Exception e) {
            FLog.w(TAG, "rate " + rate + ": " + e);
            return rate == 30;
        }
    }

    @NonNull List<VideoCodec> codecs() {
        List<VideoCodec> out = new ArrayList<>();
        for (VideoCodec v : new VideoCodec[]{VideoCodec.HEVC, VideoCodec.AVC}) {
            if (Utils.isCodecSupported(v.getMimeType())) out.add(v);
        }
        return out;
    }

    // ── choosing ────────────────────────────────────────────────────────

    void size(@Nullable int[] s) {
        if (s == null) return;
        prefs.sharedPreferences.edit().putInt(Constants.PREF_VIDEO_RESOLUTION_WIDTH, s[0])
                .putInt(Constants.PREF_VIDEO_RESOLUTION_HEIGHT, s[1]).apply();
    }

    /** A size or lens that cannot run at the old rate films at the nearest below, and the recorder is told so. */
    void settle() {
        if (prefs.getCameraSelection().isDual()) return;
        int r = rate();
        if (r != prefs.getSpecificVideoFrameRate(CaptureCamera.big(c))) prefs.setSpecificVideoFrameRate(CaptureCamera.big(c), r);
    }

    /** Another shape at the quality it has now, or the nearest. */
    void shape(@NonNull FilmShape.Shape s) {
        read();
        size(FilmShape.in(sizes, s, side(), screenW, screenH));
    }
}
